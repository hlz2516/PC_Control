using System;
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

        private static async Task Main()
        {
            try
            {
                Console.OutputEncoding = Utf8;
            }
            catch
            {
                // 控制台不支持 UTF-8 编码时忽略，不影响服务运行
            }

            var listener = new BluetoothListener(ServiceUUID);

            try
            {
                listener.Start();

                Console.WriteLine("=================================");
                Console.WriteLine(" Windows Bluetooth RFCOMM Server");
                Console.WriteLine("=================================");
                Console.WriteLine("Bluetooth service started.");
                Console.WriteLine("UUID: " + ServiceUUID);
                Console.WriteLine("Waiting for Android connection...");

                while (true)
                {
                    // 等待一个 Android 客户端接入
                    var client = await Task.Run(
                        () => listener.AcceptBluetoothClient()
                    );

                    Console.WriteLine();
                    Console.WriteLine("Android connected!");

                    Console.WriteLine("Remote: " + GetDeviceText(client));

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
                            Console.WriteLine("Received: " + message);

                            if (message == "PING")
                            {
                                writer.WriteLine("PONG");
                                Console.WriteLine("Sent: PONG");
                            }
                            else if (message == "1")
                            {
                                writer.WriteLine("ACK");
                                Console.WriteLine("Sent: ACK");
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
                                Console.WriteLine("Unknown command.");
                            }
                        }
                    }

                    Console.WriteLine("Android disconnected.");
                    Console.WriteLine("Waiting for next connection...");
                }
            }
            catch (System.Net.Sockets.SocketException ex)
            {
                Console.WriteLine("Server error: cannot publish RFCOMM service.");
                Console.WriteLine(ex.Message);
                Console.WriteLine();
                Console.WriteLine("请检查：");
                Console.WriteLine("  1. Windows 蓝牙已打开（设置 > 蓝牙和设备）。");
                Console.WriteLine("  2. 蓝牙适配器支持 Bluetooth Classic (BR/EDR)，仅 BLE 适配器不支持。");
                Console.WriteLine("  3. 蓝牙驱动正常，设备管理器中无异常。");
            }
            catch (Exception ex)
            {
                Console.WriteLine("Server error:");
                Console.WriteLine(ex);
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
            }
        }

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
                Console.WriteLine("SendInput failed: " + Marshal.GetLastWin32Error());
            }
        }

        private static void SendKeyToActiveWindow(ushort vk, string label, bool extended)
        {
            var hwnd = GetForegroundWindow();

            if (hwnd == IntPtr.Zero)
            {
                Console.WriteLine("No foreground window; ignored: " + label);
                return;
            }

            uint pid = 0;
            GetWindowThreadProcessId(hwnd, out pid);

            var title = new StringBuilder(256);
            GetWindowText(hwnd, title, title.Capacity);

            Console.WriteLine("Foreground window: \"" + title + "\" (PID " + pid + ")");

            SendKey(vk, extended);
            Console.WriteLine("Sent: " + label);
        }

        private static void ChangeSystemVolume(bool up)
        {
            // VK_VOLUME_UP / VK_VOLUME_DOWN 是系统媒体键，由系统音频服务直接处理，
            // 与前台窗口无关，任何焦点状态下都能改变系统音量。
            SendKey(up ? VK_VOLUME_UP : VK_VOLUME_DOWN, extended: true);
            Console.WriteLine("Sent: Volume " + (up ? "up" : "down"));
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
