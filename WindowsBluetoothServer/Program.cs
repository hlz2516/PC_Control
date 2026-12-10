using System;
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
