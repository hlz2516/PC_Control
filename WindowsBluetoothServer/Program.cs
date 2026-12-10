using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading.Tasks;
using InTheHand.Net.Sockets;

namespace WindowsBluetoothServer
{
    internal static class Program
    {
        // 必须与 Android 端使用完全相同的 SPP UUID
        private static readonly Guid ServiceUUID =
            new Guid("00001101-0000-1000-8000-00805F9B34FB");

        private static readonly Encoding Utf8 = new UTF8Encoding(false);

        private const uint INPUT_KEYBOARD = 1;
        private const uint KEYEVENTF_KEYDOWN = 0x0000;
        private const uint KEYEVENTF_EXTENDEDKEY = 0x0001;
        private const uint KEYEVENTF_KEYUP = 0x0002;

        private const ushort VK_LEFT = 0x25;
        private const ushort VK_RIGHT = 0x27;
        private const ushort VK_SPACE = 0x20;
        private const ushort VK_VOLUME_UP = 0xAF;
        private const ushort VK_VOLUME_DOWN = 0xAE;

        private const uint ATTACH_PARENT_PROCESS = 0xFFFFFFFF;
        private const long MaxLogBytes = 5L * 1024 * 1024;

        private static readonly object LogLock = new object();

        // 日志固定放 exe 同目录下的 logs\server.log，
        // 不依赖启动时的工作目录（任务计划程序给的工作目录未必是 exe 目录）。
        private static readonly string LogDirectory =
            Path.Combine(AppContext.BaseDirectory, "logs");

        private static readonly string LogFile =
            Path.Combine(LogDirectory, "server.log");

        private static bool hasConsole;

        [StructLayout(LayoutKind.Sequential)]
        private struct KEYBDINPUT
        {
            public ushort wVk;
            public ushort wScan;
            public uint dwFlags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct MOUSEINPUT
        {
            public int dx;
            public int dy;
            public uint mouseData;
            public uint dwFlags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct HARDWAREINPUT
        {
            public uint uMsg;
            public ushort wParamL;
            public ushort wParamH;
        }

        [StructLayout(LayoutKind.Explicit)]
        private struct InputUnion
        {
            [FieldOffset(0)]
            public MOUSEINPUT mi;

            [FieldOffset(0)]
            public KEYBDINPUT ki;

            [FieldOffset(0)]
            public HARDWAREINPUT hi;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct INPUT
        {
            public uint type;
            public InputUnion u;
        }

        [DllImport("user32.dll", SetLastError = true)]
        private static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

        [DllImport("user32.dll")]
        private static extern IntPtr GetForegroundWindow();

        [DllImport("user32.dll", SetLastError = true)]
        private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);

        [DllImport("user32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern int GetWindowText(IntPtr hWnd, StringBuilder lpString, int nMaxCount);

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern bool AttachConsole(uint dwProcessId);

        [DllImport("kernel32.dll")]
        private static extern IntPtr GetConsoleWindow();

        private static async Task Main()
        {
            SetupConsole();

            Log("=================================");
            Log(" Windows Bluetooth RFCOMM Server");
            Log("=================================");
            Log("Log file: " + LogFile);

            var listener = new BluetoothListener(ServiceUUID);

            try
            {
                listener.Start();

                Log("Bluetooth service started.");
                Log("UUID: " + ServiceUUID);
                Log("Waiting for Android connection...");

                while (true)
                {
                    // 等待一个 Android 客户端接入
                    var client = await Task.Run(
                        () => listener.AcceptBluetoothClient()
                    );

                    Log("");
                    Log("Android connected!");
                    Log("Remote: " + GetDeviceText(client));

                    // 本 Demo 一次处理一个客户端。
                    // 客户端断开后，继续回到 Accept 等待下一次连接。
                    using (client)
                    using (var stream = client.GetStream())
                    using (var reader = new StreamReader(stream, Utf8))
                    using (var writer = new StreamWriter(stream, Utf8)
                    {
                        AutoFlush = true,
                        NewLine = "\n"
                    })
                    {
                        string? message;

                        while ((message = reader.ReadLine()) != null)
                        {
                            Log("Received: " + message);

                            if (message == "PING")
                            {
                                writer.WriteLine("PONG");
                                Log("Sent: PONG");
                            }
                            else if (message == "1")
                            {
                                writer.WriteLine("ACK");
                                Log("Sent: ACK");
                            }
                            else if (message == "left")
                            {
                                SendKeyToActiveWindow(VK_LEFT, "← (VK_LEFT)", extended: true);
                            }
                            else if (message == "right")
                            {
                                SendKeyToActiveWindow(VK_RIGHT, "→ (VK_RIGHT)", extended: true);
                            }
                            else if (message == "up")
                            {
                                ChangeSystemVolume(true);
                            }
                            else if (message == "down")
                            {
                                ChangeSystemVolume(false);
                            }
                            else if (message == "start" || message == "stop")
                            {
                                SendKeyToActiveWindow(VK_SPACE, "Space (VK_SPACE)", extended: false);
                            }
                            else
                            {
                                Log("Unknown command.");
                            }
                        }
                    }

                    Log("Android disconnected.");
                    Log("Waiting for next connection...");
                }
            }
            catch (System.Net.Sockets.SocketException ex)
            {
                Log("Server error: cannot publish RFCOMM service.");
                Log(ex.Message);
                Log("");
                Log("请检查：");
                Log("  1. Windows 蓝牙已打开（设置 > 蓝牙和设备）。");
                Log("  2. 蓝牙适配器支持 Bluetooth Classic (BR/EDR)，仅 BLE 适配器不支持。");
                Log("  3. 蓝牙驱动正常，设备管理器中无异常。");
            }
            catch (Exception ex)
            {
                Log("Server error:");
                Log(ex.ToString());
            }
            finally
            {
                try
                {
                    listener.Stop();
                }
                catch
                {
                    // 退出时忽略关闭异常
                }

                Log("Server stopped.");
            }
        }

        // ---------------------------------------------------------------- 日志

        /// <summary>
        /// WinExe 双击启动时没有控制台；从命令行/终端启动时挂到父进程控制台，
        /// 这样既不会弹黑框，调试时又能看到实时输出。
        /// </summary>
        private static void SetupConsole()
        {
            if (GetConsoleWindow() != IntPtr.Zero)
            {
                hasConsole = true;

                try
                {
                    Console.OutputEncoding = Utf8;
                }
                catch
                {
                    // 控制台不支持 UTF-8 时忽略，不影响服务运行
                }

                return;
            }

            if (!AttachConsole(ATTACH_PARENT_PROCESS))
            {
                return;
            }

            try
            {
                var stdout = Console.OpenStandardOutput();
                Console.SetOut(new StreamWriter(stdout, Utf8) { AutoFlush = true });
                Console.OutputEncoding = Utf8;
                hasConsole = true;
            }
            catch
            {
                hasConsole = false;
            }
        }

        private static void Log(string message)
        {
            string line = DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss.fff")
                          + "  " + message;

            if (hasConsole)
            {
                try
                {
                    Console.WriteLine(line);
                }
                catch
                {
                    // 控制台不可用时忽略
                }
            }

            lock (LogLock)
            {
                try
                {
                    Directory.CreateDirectory(LogDirectory);

                    var file = new FileInfo(LogFile);

                    // 超过 5MB 滚动一次，只保留一份备份
                    if (file.Exists && file.Length > MaxLogBytes)
                    {
                        string backup = LogFile + ".1";

                        if (File.Exists(backup))
                        {
                            File.Delete(backup);
                        }

                        File.Move(LogFile, backup);
                    }

                    File.AppendAllText(LogFile, line + Environment.NewLine, Utf8);
                }
                catch
                {
                    // 日志写失败绝不能影响蓝牙服务
                }
            }
        }

        // ---------------------------------------------------------------- 按键

        private static void SendKey(ushort vk, bool extended)
        {
            uint flags = KEYEVENTF_KEYDOWN;

            if (extended)
            {
                flags |= KEYEVENTF_EXTENDEDKEY;
            }

            var inputs = new[]
            {
                new INPUT
                {
                    type = INPUT_KEYBOARD,
                    u = new InputUnion
                    {
                        ki = new KEYBDINPUT { wVk = vk, dwFlags = flags }
                    }
                },
                new INPUT
                {
                    type = INPUT_KEYBOARD,
                    u = new InputUnion
                    {
                        ki = new KEYBDINPUT { wVk = vk, dwFlags = flags | KEYEVENTF_KEYUP }
                    }
                },
            };

            uint sent = SendInput((uint)inputs.Length, inputs, Marshal.SizeOf(typeof(INPUT)));

            if (sent == 0)
            {
                Log("SendInput failed: " + Marshal.GetLastWin32Error());
            }
        }

        private static void SendKeyToActiveWindow(ushort vk, string label, bool extended)
        {
            var hwnd = GetForegroundWindow();

            if (hwnd == IntPtr.Zero)
            {
                Log("No foreground window; ignored: " + label);
                return;
            }

            uint pid = 0;
            GetWindowThreadProcessId(hwnd, out pid);

            var title = new StringBuilder(256);
            GetWindowText(hwnd, title, title.Capacity);

            Log("Foreground window: \"" + title + "\" (PID " + pid + ")");

            SendKey(vk, extended);
            Log("Sent: " + label);
        }

        private static void ChangeSystemVolume(bool up)
        {
            // VK_VOLUME_UP / VK_VOLUME_DOWN 是系统媒体键，由系统音频服务直接处理，
            // 与前台窗口无关，任何焦点状态下都能改变系统音量。
            SendKey(up ? VK_VOLUME_UP : VK_VOLUME_DOWN, extended: true);
            Log("Sent: Volume " + (up ? "up" : "down"));
        }

        private static string GetDeviceText(BluetoothClient client)
        {
            try
            {
                var endPoint = client.Client?.RemoteEndPoint;
                return endPoint == null ? "<none>" : endPoint.ToString()!;
            }
            catch
            {
                return "<none>";
            }
        }
    }
}
