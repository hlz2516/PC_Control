# Android 手机与 Windows PC 蓝牙点对点通信 Demo

> 技术方案：Cursor + Java / Android SDK + Gradle（手机客户端） / Windows 11 + C# / .NET（PC 服务端）\
> 通信方式：Bluetooth Classic（BR/EDR）+ RFCOMM/SPP\
> 目标：Android APP 点击按钮发送字符 `1`，Windows 控制台收到后打印
> `Received: 1`。

------------------------------------------------------------------------

## 当前已安装开发环境（截至 2026-12-10）

本节记录当前电脑已经确认安装或识别的开发环境。这里区分“已验证可用”和“已安装但尚未通过项目构建验证”，避免把尚未测试的能力误认为已经完成。

### Android 端

| 组件 | 当前环境 | 状态 |
|---|---|---|
| IDE | Cursor（已安装） | 已确认安装 |
| 开发语言 | Java | 项目采用 |
| JDK | Eclipse Temurin 17.0.21（x64） | `gradle -version` 已验证可用 |
| Gradle | 8.13 | `gradle -version` 已验证可用 |
| Android CLI | 1.1.17123800 | `android -V` / `android info` 已验证可用 |
| Android SDK 根目录 | `D:\Android` | CLI 已识别 |
| Android Platform | Android 16 / API 36 | 用户已确认安装 |
| Android Build Tools | 36.0.0 | 用户已确认安装 |
| Android Platform-Tools / ADB | ADB 37.0.3，位于 `D:\Android\platform-tools\adb.exe` | `adb version` 已验证可用 |
| Android 项目完整构建 | 尚未执行 | 待用本项目验证 APK 构建 |

Android SDK 环境变量当前已通过命令识别：`ANDROID_HOME=D:\Android`。项目中的 `local.properties` 应设置为 `sdk.dir=D:/Android`。

### Windows PC / .NET 端

| 组件 | 当前环境 | 状态 |
|---|---|---|
| 操作系统 | Windows 11 x64，版本号 `10.0.26300` | `dotnet --info` 已识别 |
| .NET SDK | 10.0.403 | 已安装，`dotnet --version` 输出此版本 |
| .NET SDK | 8.0.400 | 已安装 |
| .NET Runtime | 10.0.14、8.0.8、6.0.33、2.1.30 | 已安装 |
| ASP.NET Core Runtime | 10.0.14、8.0.8、6.0.33、2.1.30 | 已安装 |
| Windows Desktop Runtime | 10.0.14、8.0.8、6.0.33 | 已安装 |
| dotnet 命令路径 | `C:\Program Files\dotnet\dotnet.exe` | `where dotnet` 已验证可用 |
| PC 端项目构建 | 尚未执行 | 待创建服务端项目并验证 |

PC 端后续可使用 .NET 10（`net10.0-windows`）作为新项目目标框架；如果沿用本文现有 `net8.0-windows` 示例，当前已安装的 .NET 8 SDK 也可用于编译。新项目具体目标框架应在创建工程时统一，不需要为了本文重复安装 SDK。

### 尚待确认的系统能力

以下项目目前没有从已提供的检测结果中得到确认，不能仅凭 SDK 安装成功就视为通过：

- Windows SDK（Windows Kits）的具体安装情况。
- PC 蓝牙适配器是否支持 Bluetooth Classic（BR/EDR）。
- Windows 蓝牙服务及蓝牙适配器工作状态。
- Windows PC 是否能发布 RFCOMM/SPP 服务并接受 Android 连接。
- Android 项目是否能够完成首次 Gradle 构建并成功安装到手机。

### 当前项目工作目录

当前统一项目根目录为：

```text
D:\projects\PC_Control
```

后续 Android 与 Windows 端的工程文件均按用户在 Cursor 中的项目组织方式创建；不要再使用此前示例中的 `D:\AndroidProjects\BluetoothDemo` 路径。

------------------------------------------------------------------------

## 1. Demo 目标与功能

本 Demo 实现手机与 PC 之间的经典蓝牙点对点通信，包含：

1.  Windows PC 启动 RFCOMM 蓝牙服务端并等待连接。
2.  Android APP 检查蓝牙状态并申请运行时权限。
3.  Android 扫描附近蓝牙设备，显示设备名称和 MAC 地址。
4.  用户选择 PC；若尚未配对，则发起系统配对流程。
5.  Android 使用 RFCOMM Socket 连接 PC。
6.  Android 发送 `PING`，PC 回复 `PONG`，完成应用层连通性检测。
7.  握手成功后，APP 才允许用户点击 `SEND 1`。
8.  PC 收到 `1` 后打印 `Received: 1`，并回复 `ACK`。
9.  Android 收到 `ACK` 后在 APP 日志中显示确认信息。

### 1.1 技术选型

  模块                    技术
  ----------------------- --------------------------
  Android 客户端          Java + Android SDK
  PC 服务端               C# Console Application
  Windows 蓝牙 API 封装   32feet.NET / InTheHand
  蓝牙类型                Bluetooth Classic BR/EDR
  通信协议                RFCOMM / SPP
  设备识别                Bluetooth MAC Address
  服务识别                UUID
  应用层握手              PING / PONG
  业务消息                `1\n`
  接收确认                ACK

**重要：** 本方案使用 Bluetooth Classic RFCOMM，不是 BLE GATT。PC
蓝牙适配器必须支持 Bluetooth Classic（BR/EDR），仅支持 BLE
的适配器不能运行此 RFCOMM Demo。

------------------------------------------------------------------------

## 2. 通信架构

-   Android 手机：RFCOMM Client。
-   Windows PC：RFCOMM Server。
-   PC 端先启动并发布指定 UUID 的服务。
-   Android 扫描设备、配对并连接到该服务。

``` text
+--------------------------+          Bluetooth Classic          +--------------------------+
|      Android Phone       | <------ RFCOMM / SPP Socket -------> |       Windows PC         |
|                          |                                      |                          |
|  Android APP             |                                      |  C# Console Server       |
|  - Scan devices          |                                      |  - RFCOMM Listener       |
|  - Pair device           |                                      |  - Accept client         |
|  - Connect socket        |                                      |  - Read line messages     |
|  - PING / PONG           |                                      |  - PING -> PONG           |
|  - Click SEND 1          |                                      |  - Print Received: 1      |
+--------------------------+                                      +--------------------------+
```

### 2.1 统一 UUID

两端必须使用完全相同的 SPP UUID：

``` text
00001101-0000-1000-8000-00805F9B34FB
```

### 2.2 消息协议

消息采用 UTF-8 文本，并以换行符 `\n` 作为一条消息的结束标记。

  方向           消息       说明
  -------------- ---------- ----------------------
  Android → PC   `PING\n`   检测应用层连通性
  PC → Android   `PONG\n`   握手成功响应
  Android → PC   `1\n`      业务命令：发送数字 1
  PC → Android   `ACK\n`    PC 已收到命令的确认

这里发送的是 ASCII 字符 `'1'`，对应字节 `0x31`，不是单字节整数 `0x01`。

RFCOMM
是字节流协议，一次写入不保证对应对端一次读取。因此双方都应按换行符解析消息，不应假设每次
`read()` 都能获得一条完整消息。

------------------------------------------------------------------------

## 3. 工程目录

建议创建两个独立工程。

### 3.1 Windows 工程

``` text
WindowsBluetoothServer/
├── WindowsBluetoothServer.csproj
└── Program.cs
```

### 3.2 Android 工程

``` text
AndroidBluetoothDemo/
└── app/
    ├── build.gradle
    └── src/
        └── main/
            ├── AndroidManifest.xml
            └── java/
                └── com/
                    └── example/
                        └── bluetoothdemo/
                            └── MainActivity.java
```

------------------------------------------------------------------------

# 4. Windows PC 蓝牙服务端

## 4.1 环境准备

1.  安装 Windows 10/11。
2.  确认 PC 蓝牙适配器支持 Bluetooth Classic（BR/EDR）。
3.  打开 Windows 蓝牙。
4.  当前电脑已安装 .NET SDK 8.0.400 和 10.0.403；新工程建议统一使用 .NET 10。
5.  使用 Cursor 创建 C# Console Application。

下载地址：

-   .NET SDK：<https://dotnet.microsoft.com/download>
-   32feet.NET 项目：<https://github.com/inthehand/32feet>
-   32feet.NET 文档：<https://inthehand.github.io/>

## 4.2 创建工程

在 PowerShell 中执行：

``` powershell
mkdir WindowsBluetoothServer
cd WindowsBluetoothServer

dotnet new console
```

安装 InTheHand 蓝牙 NuGet 包：

``` powershell
dotnet add package InTheHand.Net.Bluetooth --version 4.2.5
```

> 如果指定版本在 NuGet 源中不可用，请查看 NuGet
> 上该包的可用版本，并将项目中的版本号改为实际可用版本。不同版本的 API
> 可能存在差异，应以安装版本的 API 文档为准。

## 4.3 WindowsBluetoothServer.csproj

``` xml
<Project Sdk="Microsoft.NET.Sdk">

  <PropertyGroup>
    <OutputType>Exe</OutputType>
    <TargetFramework>net8.0-windows</TargetFramework>
    <ImplicitUsings>enable</ImplicitUsings>
    <Nullable>enable</Nullable>
  </PropertyGroup>

  <ItemGroup>
    <PackageReference
      Include="InTheHand.Net.Bluetooth"
      Version="4.2.5" />
  </ItemGroup>

</Project>
```

## 4.4 Program.cs

``` csharp
using System;
using System.IO;
using System.Threading.Tasks;
using InTheHand.Net.Sockets;

class Program
{
    // 必须与 Android 端使用相同 UUID
    private static readonly Guid ServiceUUID =
        new Guid("00001101-0000-1000-8000-00805F9B34FB");

    static async Task Main()
    {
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

                // 本 Demo 一次处理一个客户端。
                // 客户端断开后，继续回到 Accept 等待下一次连接。
                using (client)
                using (var stream = client.GetStream())
                using (var reader = new StreamReader(stream))
                using (var writer = new StreamWriter(stream)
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
        catch (Exception ex)
        {
            Console.WriteLine("Server error:");
            Console.WriteLine(ex);
        }
        finally
        {
            listener.Stop();
        }
    }
}
```

## 4.5 启动 PC 服务端

在工程目录执行：

``` powershell
dotnet run
```

预期输出：

``` text
=================================
 Windows Bluetooth RFCOMM Server
=================================
Bluetooth service started.
UUID: 00001101-0000-1000-8000-00805f9b34fb
Waiting for Android connection...
```

PC 服务端启动后保持控制台窗口运行，再启动 Android APP。

### Windows 端注意事项

-   Windows 蓝牙已开启。
-   蓝牙适配器支持 Bluetooth Classic BR/EDR。
-   Windows 允许其他蓝牙设备发现此电脑。
-   首次配对时，按照 Windows 和手机上的系统提示确认。
-   如果系统弹出权限或访问提示，应按实际使用场景允许蓝牙访问。
-   本示例是单客户端、顺序处理模式；一个客户端断开后，服务端继续等待下一个客户端。

------------------------------------------------------------------------

# 5. Android APP 客户端

## 5.1 使用 Cursor 创建 Android Java 工程

创建新项目：

  配置项         设置
  -------------- ----------------------
  Project Name   AndroidBluetoothDemo
  Language       Java
  Minimum SDK    API 23 / Android 6.0
  Activity       Empty Views Activity

包名示例：

``` text
com.example.bluetoothdemo
```

## 5.2 AndroidManifest.xml

文件路径：

`app/src/main/AndroidManifest.xml`

``` xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <!-- Android 11 及以下 -->
    <uses-permission
        android:name="android.permission.BLUETOOTH"
        android:maxSdkVersion="30" />

    <uses-permission
        android:name="android.permission.BLUETOOTH_ADMIN"
        android:maxSdkVersion="30" />

    <uses-permission
        android:name="android.permission.ACCESS_FINE_LOCATION"
        android:maxSdkVersion="30" />

    <!-- Android 12 及以上 -->
    <uses-permission
        android:name="android.permission.BLUETOOTH_SCAN"
        android:usesPermissionFlags="neverForLocation" />

    <uses-permission
        android:name="android.permission.BLUETOOTH_CONNECT" />

    <uses-feature
        android:name="android.hardware.bluetooth"
        android:required="true" />

    <application
        android:allowBackup="true"
        android:label="Bluetooth Demo"
        android:theme="@android:style/Theme.Material.Light.NoActionBar">

        <activity
            android:name=".MainActivity"
            android:exported="true">

            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>

        </activity>

    </application>

</manifest>
```

### 权限说明

-   Android 12（API 31）及以上：运行时申请 `BLUETOOTH_SCAN` 和
    `BLUETOOTH_CONNECT`。
-   Android 6.0 至 Android
    11：扫描设备需要位置权限；部分系统还要求系统定位服务处于开启状态。
-   Android 12 及以上的 `neverForLocation` 声明表示 APP
    不使用扫描结果推断位置；如果实际业务需要位置推断，应调整权限声明。
-   用户拒绝权限后，APP 应提示用户并停止扫描或连接操作。

## 5.3 app/build.gradle

以下为 Groovy DSL 示例：

``` gradle
plugins {
    id 'com.android.application'
}

android {
    namespace 'com.example.bluetoothdemo'
    compileSdk 35

    defaultConfig {
        applicationId "com.example.bluetoothdemo"
        minSdk 23
        targetSdk 35
        versionCode 1
        versionName "1.0"
    }
}
```

如果本机没有安装 API 35，请安装对应 Android SDK Platform，或者将
`compileSdk` 调整为本机已安装且兼容的版本。

## 5.4 MainActivity.java

文件路径：

`app/src/main/java/com/example/bluetoothdemo/MainActivity.java`

``` java
package com.example.bluetoothdemo;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends Activity {

    private static final int REQUEST_PERMISSIONS = 100;
    private static final int REQUEST_ENABLE_BT = 101;

    private static final UUID SPP_UUID =
            UUID.fromString(
                "00001101-0000-1000-8000-00805F9B34FB"
            );

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothSocket socket;
    private OutputStream outputStream;
    private BufferedReader reader;

    private LinearLayout deviceLayout;
    private TextView statusText;
    private TextView logText;
    private Button sendButton;
    private Button scanButton;

    private volatile boolean connected = false;
    private volatile boolean running = false;

    private final BroadcastReceiver receiver =
            new BroadcastReceiver() {

        @Override
        public void onReceive(Context context, Intent intent) {

            String action = intent.getAction();

            if (BluetoothDevice.ACTION_FOUND.equals(action)) {

                BluetoothDevice device =
                        intent.getParcelableExtra(
                                BluetoothDevice.EXTRA_DEVICE
                        );

                if (device != null) {
                    addDevice(device);
                }
            }

            if (BluetoothDevice.ACTION_BOND_STATE_CHANGED
                    .equals(action)) {

                BluetoothDevice device =
                        intent.getParcelableExtra(
                                BluetoothDevice.EXTRA_DEVICE
                        );

                if (device == null) return;

                int state = device.getBondState();

                if (state == BluetoothDevice.BOND_BONDED) {
                    log("Pairing successful: " + device.getName());
                    connectDevice(device);
                } else if (state == BluetoothDevice.BOND_NONE) {
                    log("Pairing failed or cancelled.");
                }
            }

            if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED
                    .equals(action)) {

                log("Discovery finished.");
                scanButton.setEnabled(true);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        createUI();

        bluetoothAdapter =
                BluetoothAdapter.getDefaultAdapter();

        if (bluetoothAdapter == null) {
            log("Bluetooth is not supported!");
            scanButton.setEnabled(false);
            return;
        }

        registerBluetoothReceiver();
        requestBluetoothPermissions();
    }

    private void createUI() {

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        statusText = new TextView(this);
        statusText.setText("Status: Disconnected");
        statusText.setTextSize(18);
        root.addView(statusText);

        scanButton = new Button(this);
        scanButton.setText("SCAN DEVICES");
        root.addView(scanButton);

        deviceLayout = new LinearLayout(this);
        deviceLayout.setOrientation(LinearLayout.VERTICAL);

        ScrollView deviceScroll = new ScrollView(this);
        deviceScroll.addView(deviceLayout);

        root.addView(
                deviceScroll,
                new LinearLayout.LayoutParams(-1, 0, 1)
        );

        sendButton = new Button(this);
        sendButton.setText("SEND 1");
        sendButton.setEnabled(false);
        root.addView(sendButton);

        logText = new TextView(this);
        logText.setTextSize(13);

        ScrollView logScroll = new ScrollView(this);
        logScroll.addView(logText);

        root.addView(
                logScroll,
                new LinearLayout.LayoutParams(-1, 0, 1)
        );

        setContentView(root);

        scanButton.setOnClickListener(v -> startDiscovery());
        sendButton.setOnClickListener(v -> sendOne());
    }

    private void registerBluetoothReceiver() {

        IntentFilter filter = new IntentFilter();

        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                    receiver,
                    filter,
                    Context.RECEIVER_EXPORTED
            );
        } else {
            registerReceiver(receiver, filter);
        }
    }

    private void requestBluetoothPermissions() {

        if (Build.VERSION.SDK_INT >= 31) {

            String[] permissions = {
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
            };

            boolean scanGranted =
                    checkSelfPermission(permissions[0])
                    == PackageManager.PERMISSION_GRANTED;

            boolean connectGranted =
                    checkSelfPermission(permissions[1])
                    == PackageManager.PERMISSION_GRANTED;

            if (!scanGranted || !connectGranted) {
                requestPermissions(
                        permissions,
                        REQUEST_PERMISSIONS
                );
            } else {
                checkBluetooth();
            }

        } else if (Build.VERSION.SDK_INT >= 23) {

            if (checkSelfPermission(
                    Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {

                requestPermissions(
                        new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION
                        },
                        REQUEST_PERMISSIONS
                );

            } else {
                checkBluetooth();
            }

        } else {
            checkBluetooth();
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults
        );

        if (requestCode == REQUEST_PERMISSIONS) {

            boolean granted = grantResults.length > 0;

            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                }
            }

            if (granted) {
                checkBluetooth();
            } else {
                log("Bluetooth permission denied.");
            }
        }
    }

    private void checkBluetooth() {

        if (bluetoothAdapter == null) return;

        try {
            if (!bluetoothAdapter.isEnabled()) {

                Intent intent =
                        new Intent(
                            BluetoothAdapter.ACTION_REQUEST_ENABLE
                        );

                startActivityForResult(
                        intent,
                        REQUEST_ENABLE_BT
                );

            } else {
                log("Bluetooth enabled.");
                loadPairedDevices();
            }

        } catch (SecurityException e) {
            log("Bluetooth permission error.");
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {

        super.onActivityResult(
                requestCode, resultCode, data
        );

        if (requestCode == REQUEST_ENABLE_BT) {

            if (resultCode == RESULT_OK) {
                log("Bluetooth enabled.");
                loadPairedDevices();
            } else {
                log("Bluetooth is disabled.");
            }
        }
    }

    private void loadPairedDevices() {

        try {
            Set<BluetoothDevice> devices =
                    bluetoothAdapter.getBondedDevices();

            deviceLayout.removeAllViews();

            for (BluetoothDevice device : devices) {
                addDevice(device);
            }

            log("Paired devices: " + devices.size());

        } catch (SecurityException e) {
            log("Bluetooth permission error.");
        }
    }

    private void startDiscovery() {

        try {
            if (!bluetoothAdapter.isEnabled()) {
                log("Please enable Bluetooth first.");
                return;
            }

            deviceLayout.removeAllViews();
            loadPairedDevices();

            scanButton.setEnabled(false);

            bluetoothAdapter.cancelDiscovery();

            boolean started =
                    bluetoothAdapter.startDiscovery();

            log(started
                    ? "Scanning devices..."
                    : "Failed to start discovery.");

            if (!started) {
                scanButton.setEnabled(true);
            }

        } catch (SecurityException e) {
            log("Missing Bluetooth permission.");
            scanButton.setEnabled(true);
        }
    }

    private void addDevice(BluetoothDevice device) {

        runOnUiThread(() -> {

            try {
                String name = device.getName();

                if (name == null) {
                    name = "Unknown Device";
                }

                String address = device.getAddress();

                TextView item = new TextView(this);
                item.setText(name + "\n" + address);
                item.setTextSize(16);
                item.setPadding(12, 16, 12, 16);

                item.setOnClickListener(v ->
                        pairOrConnect(device)
                );

                deviceLayout.addView(item);

            } catch (SecurityException e) {
                log("Permission error reading device.");
            }
        });
    }

    private void pairOrConnect(BluetoothDevice device) {

        try {
            bluetoothAdapter.cancelDiscovery();

            if (device.getBondState() ==
                    BluetoothDevice.BOND_BONDED) {

                log("Device already paired.");
                connectDevice(device);

            } else {
                log("Starting pairing...");

                boolean result = device.createBond();

                if (!result) {
                    log("Could not start pairing.");
                }
            }

        } catch (SecurityException e) {
            log("Bluetooth permission error.");
        }
    }

    private void connectDevice(BluetoothDevice device) {

        sendButton.setEnabled(false);
        statusText.setText("Status: Connecting...");

        new Thread(() -> {

            try {
                bluetoothAdapter.cancelDiscovery();

                socket =
                        device.createRfcommSocketToServiceRecord(
                                SPP_UUID
                        );

                log("Connecting to " + device.getAddress());

                socket.connect();

                outputStream = socket.getOutputStream();

                reader = new BufferedReader(
                        new InputStreamReader(
                                socket.getInputStream(),
                                StandardCharsets.UTF_8
                        )
                );

                // 握手等待超时：5 秒
                socket.setSoTimeout(5000);

                sendMessage("PING");
                log("Sent: PING");

                String response = reader.readLine();

                if (!"PONG".equals(response)) {
                    throw new Exception(
                            "Invalid handshake response: " + response
                    );
                }

                socket.setSoTimeout(0);

                connected = true;
                running = true;

                runOnUiThread(() -> {
                    statusText.setText("Status: Connected / READY");
                    sendButton.setEnabled(true);
                });

                log("Handshake successful: PONG");

                receiveLoop();

            } catch (Exception e) {
                log("Connection failed: " + e.getMessage());
                disconnect();
            }

        }).start();
    }

    private synchronized void sendMessage(String message)
            throws Exception {

        if (outputStream == null ||
                (!connected && !"PING".equals(message))) {
            throw new Exception("Not connected.");
        }

        outputStream.write(
                (message + "\n").getBytes(StandardCharsets.UTF_8)
        );

        outputStream.flush();
    }

    private void sendOne() {

        if (!connected) {
            log("Please connect to PC first.");
            return;
        }

        sendButton.setEnabled(false);

        new Thread(() -> {

            try {
                sendMessage("1");
                log("Sent: 1");

            } catch (Exception e) {
                log("Send failed: " + e.getMessage());
                disconnect();

            } finally {
                runOnUiThread(() ->
                        sendButton.setEnabled(connected)
                );
            }

        }).start();
    }

    private void receiveLoop() {

        try {
            String message;

            while (running &&
                    (message = reader.readLine()) != null) {

                log("Received from PC: " + message);

                if ("ACK".equals(message)) {
                    log("PC received command successfully.");
                }
            }

        } catch (Exception e) {

            if (running) {
                log("Receive error: " + e.getMessage());
            }

        } finally {
            disconnect();
        }
    }

    private void disconnect() {

        connected = false;
        running = false;

        try {
            if (socket != null) {
                socket.close();
            }
        } catch (Exception ignored) {
        }

        socket = null;
        reader = null;
        outputStream = null;

        runOnUiThread(() -> {
            statusText.setText("Status: Disconnected");
            sendButton.setEnabled(false);
        });
    }

    private void log(String message) {

        runOnUiThread(() ->
                logText.append(message + "\n")
        );
    }

    @Override
    protected void onDestroy() {

        disconnect();

        try {
            unregisterReceiver(receiver);
        } catch (Exception ignored) {
        }

        super.onDestroy();
    }
}
```

### Android 代码说明与 Demo 限制

上面的代码用于演示主要通信流程。正式产品化前建议进一步完善：

1.  防止同一设备的配对广播重复触发多个连接线程。
2.  扫描结果去重，避免同一设备重复显示。
3.  增加权限永久拒绝后的设置页引导。
4.  增加连接超时、断线重连和心跳检测。
5.  增加线程安全的连接状态管理。
6.  在 Activity 销毁时停止扫描、关闭 Socket，并确保后台线程退出。
7.  如果需要严格验证每条业务命令是否成功，应为每条命令设置独立 ACK
    超时和命令序号。

本 Demo 中，`ACK` 表示 PC 已经读取到命令并完成接收确认，不代表 PC
已执行某个实际硬件动作。

------------------------------------------------------------------------

# 6. 设备发现、配对与连接流程

## 6.1 完整流程

``` text
Android APP 启动
       |
       v
检查蓝牙适配器
       |
       v
申请蓝牙权限
       |
       v
检查手机蓝牙是否开启
       |
       v
扫描附近设备
       |
       v
显示设备名称和 MAC 地址
       |
       v
用户选择 Windows PC
       |
       v
是否已经配对？
   /           \
  是            否
  |             |
  |        发起 createBond()
  |             |
  |        系统配对确认
  |             |
  +------ 配对成功
       |
       v
创建 RFCOMM Socket
       |
       v
连接 PC 的 SPP UUID 服务
       |
       v
发送 PING
       |
       v
PC 返回 PONG？
   /           \
  否            是
  |             |
断开连接      状态设为 READY
                |
                v
          用户点击 SEND 1
                |
                v
          发送 "1\n"
                |
                v
          PC 打印 Received: 1
                |
                v
          PC 返回 ACK
```

## 6.2 配对与连接的区别

配对和 RFCOMM 连接是两个不同阶段：

-   配对（Pairing）：建立设备之间的信任关系，可能需要用户确认 PIN
    或配对提示。
-   RFCOMM 连接（Connect）：建立实际的数据传输通道。
-   PING/PONG：验证应用层消息能够双向传递。

因此，不能仅仅因为手机显示"已配对"，就认为应用已经可以通信。

------------------------------------------------------------------------

# 7. 两端联调步骤

## 第一步：启动 Windows 服务端

1.  开启 Windows 蓝牙。
2.  确认 PC 支持 Bluetooth Classic。
3.  根据 Windows 版本打开蓝牙设备发现设置。
4.  启动 C# 控制台程序：

``` powershell
dotnet run
```

确认控制台显示：

``` text
Bluetooth service started.
Waiting for Android connection...
```

## 第二步：启动 Android APP

1.  使用 USB 或其他方式将 APP 安装到真实 Android 手机。
2.  打开手机蓝牙。
3.  启动 APP。
4.  授予附近设备权限。
5.  点击 `SCAN DEVICES`。
6.  找到 PC 设备名称和 MAC 地址。

建议第一次联调使用真实手机，不要优先使用 Android
Emulator，因为模拟器通常不能直接使用宿主机的蓝牙适配器进行这类 RFCOMM
联调。

## 第三步：配对

1.  点击 Windows PC 设备。
2.  如果设备尚未配对，手机调用 `createBond()`。
3.  按照手机和 Windows 的系统提示确认配对。
4.  配对成功后，APP 自动尝试 RFCOMM 连接。

## 第四步：PING/PONG 检测

Android 发送：

``` text
PING
```

PC 接收后回复：

``` text
PONG
```

Android 显示：

``` text
Status: Connected / READY
Handshake successful: PONG
```

如果没有收到正确的 PONG，APP 不应允许发送业务数据。

## 第五步：点击 SEND 1

点击 APP 上的 `SEND 1` 按钮。

Android 发送：

``` text
1
```

PC 控制台预期输出：

``` text
Android connected!
Received: PING
Sent: PONG
Received: 1
Sent: ACK
```

Android 日志预期输出：

``` text
Sent: PING
Handshake successful: PONG
Sent: 1
Received from PC: ACK
PC received command successfully.
```

------------------------------------------------------------------------

# 8. 常见问题排查

  -------------------------------------------------------------------------------------------------
  问题                    可能原因                 排查方法
  ----------------------- ------------------------ ------------------------------------------------
  Android 搜索不到 PC     PC 不可发现、蓝牙未开启  检查 Windows 蓝牙和发现设置

  搜索不到设备            手机权限不足             检查附近设备权限；旧系统检查定位权限和定位服务

  配对失败                系统确认未完成           检查手机和 Windows 配对弹窗

  Socket 连接失败         UUID                     确认双方 UUID 完全一致，先启动 PC 服务端
                          不一致或服务端未启动     

  PING 没有 PONG          PC 未收到消息或没有回复  检查 PC 控制台及服务端日志

  APP 一直显示 Connecting RFCOMM 连接未完成        检查 PC 蓝牙适配器、服务发布和配对状态

  PC 收不到数字 1         连接断开或数据没有发送   检查 APP 状态、Socket 和发送日志

  收到的数据不完整        将 RFCOMM                按换行符解析字节流
                          当作报文协议使用         

  PC 端提示找不到蓝牙设备 适配器驱动或硬件不支持   检查设备管理器和适配器能力
  -------------------------------------------------------------------------------------------------

------------------------------------------------------------------------

# 9. 测试检查清单

-   [ ] Windows 已安装 .NET SDK。
-   [ ] PC 蓝牙适配器支持 Bluetooth Classic。
-   [ ] Windows 蓝牙已开启。
-   [ ] Windows PC 可以被其他蓝牙设备发现。
-   [ ] PC 已成功启动 C# RFCOMM Server。
-   [ ] Android APP 已安装到真实手机。
-   [ ] Android 蓝牙权限已授权。
-   [ ] Android 已扫描到 PC。
-   [ ] Android 与 PC 已完成配对。
-   [ ] Android RFCOMM Socket 连接成功。
-   [ ] Android 发送 PING，PC 返回 PONG。
-   [ ] APP 状态变为 READY。
-   [ ] 点击 SEND 1 后，PC 打印 `Received: 1`。
-   [ ] Android 收到 PC 返回的 ACK。

------------------------------------------------------------------------

# 10. 后续扩展建议

完成单命令 Demo 后，可以扩展为通用控制协议。

  命令   示例用途
  ------ --------------
  `1`    启动设备
  `2`    停止设备
  `3`    查询设备状态
  `4`    执行复位
  `5`    获取运行数据

后续可增加：

-   自动重连。
-   周期性心跳检测。
-   多命令解析。
-   命令序号和 ACK 匹配。
-   PC 端执行结果反馈。
-   Android 端连接状态机。
-   数据包校验和协议版本。
-   设备身份认证与通信加密。

如果通信会控制真实设备或执行重要操作，应在业务协议中增加身份认证、权限校验、命令确认和安全机制，不应只依赖蓝牙配对。

------------------------------------------------------------------------

# 11. 官方参考资料

1.  Android Bluetooth
    开发文档：<https://developer.android.com/develop/connectivity/bluetooth>
2.  Windows Bluetooth
    开发文档：<https://learn.microsoft.com/en-us/windows/apps/develop/devices-sensors/bluetooth>
3.  32feet.NET GitHub：<https://github.com/inthehand/32feet>
4.  32feet.NET API 文档：<https://inthehand.github.io/>
5.  .NET SDK 下载：<https://dotnet.microsoft.com/download>

------------------------------------------------------------------------

## 12. 最终预期效果

**Android APP：**

``` text
Bluetooth Demo

Status: Connected / READY

[ SCAN DEVICES ]

Windows PC
XX:XX:XX:XX:XX:XX

[ SEND 1 ]

Sent: PING
Handshake successful: PONG
Sent: 1
Received from PC: ACK
PC received command successfully.
```

**Windows PC 控制台：**

``` text
Windows Bluetooth RFCOMM Server
Bluetooth service started.
Waiting for Android connection...

Android connected!
Received: PING
Sent: PONG
Received: 1
Sent: ACK
```

至此，Android 手机与 Windows PC 之间的蓝牙点对点通信 Demo 就完成了。
