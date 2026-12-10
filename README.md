# PC_Control

使用安卓手机远程控制 PC（纯 Vibe Coding）。

技术方案：`Android_Windows_Bluetooth_Demo.md`（Bluetooth Classic BR/EDR + RFCOMM/SPP）。

按该方案生成的两个工程：

```text
D:\projects\PC_Control\
├── WindowsBluetoothServer\        # PC 端：C# 控制台 RFCOMM 服务端
│   ├── WindowsBluetoothServer.csproj
│   └── Program.cs
├── AndroidBluetoothDemo\          # 手机端：Java Android APP
│   ├── settings.gradle
│   ├── build.gradle
│   ├── gradle.properties
│   ├── local.properties           # sdk.dir=D:/Android
│   ├── gradlew / gradlew.bat
│   ├── gradle\wrapper\...
│   └── app\
│       ├── build.gradle
│       └── src\main\
│           ├── AndroidManifest.xml
│           └── java\com\example\bluetoothdemo\MainActivity.java
└── Android_Windows_Bluetooth_Demo.md
```

通信协议（两端完全一致，UTF-8 文本 + `\n` 分隔）：

| 方向 | 消息 | 说明 |
|---|---|---|
| Android → PC | `PING\n` | 应用层连通性检测 |
| PC → Android | `PONG\n` | 握手成功 |
| Android → PC | `1\n` | 业务命令（ASCII `0x31`） |
| PC → Android | `ACK\n` | 收到确认 |

SPP UUID：`00001101-0000-1000-8000-00805F9B34FB`

---

## 一、PC 端（WindowsBluetoothServer）

| 项 | 值 |
|---|---|
| 目标框架 | `net10.0-windows` |
| 包 | `InTheHand.Net.Bluetooth` 4.2.5 |
| 构建结果 | `dotnet build -c Release` 通过，0 警告 0 错误 |
| 产物 | `WindowsBluetoothServer\bin\Release\net10.0-windows\WindowsBluetoothServer.exe` |

```powershell
cd D:\projects\PC_Control\WindowsBluetoothServer
dotnet build -c Release
dotnet run -c Release
```

正常启动输出：

```text
=================================
 Windows Bluetooth RFCOMM Server
=================================
Bluetooth service started.
UUID: 00001101-0000-1000-8000-00805f9b34fb
Waiting for Android connection...
```

> 说明：方案原文使用 `net8.0-windows`。该目标框架下 NuGet 只会解析到
> `netstandard2.1` 版本的程序集，缺失 `BluetoothClient.RemoteEndPoint`
> 等 Windows 专用 API；改成 `net10.0-windows` 后解析到 `net10.0`
> 版本（内含 Win32 provider，运行栈可看到 `Win32BluetoothListener`）。
> 本机已安装 .NET 10 SDK/Runtime，无需额外安装。

### 当前本机实测情况（重要）

试运行时报：

```text
Server error: cannot publish RFCOMM service.
套接字操作遇到了一个已死的网络。   (SocketException 10050 / WSAENETDOWN)
   at InTheHand.Net.Sockets.Win32BluetoothListener.Start()
```

- 已确认硬件与驱动存在：`Get-PnpDevice -Class Bluetooth` → `Realtek Wireless Bluetooth Adapter`（Status OK）。
- 已确认蓝牙服务在运行：`bthserv` = Running。
- `SocketException 10050` 表示**蓝牙无线电当前未开启/不可用**（例如蓝牙开关关闭、飞行模式）。
  这不是代码问题：打开 Windows 蓝牙后重新 `dotnet run` 即可正常发布服务。
- 如果开启蓝牙后仍然出现该错误，需要进一步确认适配器是否支持 Bluetooth Classic (BR/EDR)。

---

## 二、Android 端（AndroidBluetoothDemo）

| 项 | 值 |
|---|---|
| 包名 | `com.example.bluetoothdemo` |
| minSdk / targetSdk / compileSdk | 23 / 35 / 36 |
| AGP / Gradle | 8.7.2 / 8.9（wrapper 已生成） |
| Build Tools | 36.0.0 |
| 构建结果 | `gradlew assembleDebug` 通过 |
| APK 产物 | `AndroidBluetoothDemo\app\build\outputs\apk\debug\app-debug.apk` |

```powershell
cd D:\projects\PC_Control\AndroidBluetoothDemo
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

`local.properties` 已写入 `sdk.dir=D:/Android`；
`gradle.properties` 中通过 `android.suppressUnsupportedCompileSdk=36`
屏蔽 AGP 8.7.2「最高测试到 compileSdk 35」的提示（本机只装了 android-36 平台）。

已用 `aapt2 dump badging` 校验 APK：

```text
package: name='com.example.bluetoothdemo' versionCode='1' versionName='1.0' compileSdkVersion='36'
minSdkVersion:'23'
targetSdkVersion:'35'
uses-permission: BLUETOOTH (maxSdk 30) / BLUETOOTH_ADMIN (maxSdk 30) / ACCESS_FINE_LOCATION (maxSdk 30)
uses-permission: BLUETOOTH_SCAN (neverForLocation) / BLUETOOTH_CONNECT
launchable-activity: com.example.bluetoothdemo.MainActivity
```

### 扫描列表里怎么认出自己的 PC

本机（PC 端）蓝牙标识：

| 项 | 值 |
|---|---|
| 计算机名（Windows 蓝牙默认名） | `HU` |
| 蓝牙适配器 MAC | `28:D0:43:E1:07:0D` |

APP 已据此做了四点改进，直接在列表里就能定位到 PC：

1. **`[PC]` 标记**：`BluetoothClass.Device.Major.COMPUTER` 的设备会标注 `[PC]`。
2. **排序**：电脑类 > 已配对 > 信号强（RSSI）> 地址，PC 永远在最上面。
3. **`ONLY PC: ON` 过滤**（默认开启）：只显示电脑类与已配对设备，其他耳机/手环/电视默认隐藏，点按钮可切到 `OFF` 看全部。
4. **`CONNECT PC 28:D0:43:E1:07:0D` 按钮**：直接按 MAC 连接，完全不用在列表里找。换电脑时改
   `MainActivity.java` 里的 `TARGET_PC_ADDRESS` 常量即可（留空则隐藏该按钮）。

每个设备项显示三行：名称（带 `[PC]` / `[PAIRED]` 标签）、MAC 地址、设备类型 + RSSI。
`dBm` 越接近 0 表示离得越近，可用来区分同名的多台电脑。

查任意一台 PC 的蓝牙地址：

```powershell
Get-NetAdapter | Where-Object InterfaceDescription -match 'Bluetooth' | Select-Object MacAddress
(Get-CimInstance Win32_ComputerSystem).Name
```

### 相对方案原文的代码修正

1. **`BluetoothSocket.setSoTimeout()` 不存在**（Android 的 `BluetoothSocket`
   没有该 API，方案原文那两行无法编译）。改为**握手看门狗线程**：超过 5 秒
   仍未完成 PING/PONG 就主动 `close()` Socket，让 `readLine()` 抛出异常并回到
   `Disconnected` 状态。
2. 设备列表按 MAC 去重（`shownAddresses`），避免扫描过程中同一设备反复叠加。
3. `connecting` / `connected` 状态互斥，避免配对广播重复触发多个连接线程。
4. 字段 `socket` / `outputStream` / `reader` 加 `volatile`，并在连接线程内使用
   局部引用，避免跨线程读到半初始化状态。
5. `onActivityResult` / `getParcelableExtra` 走 API 33+ 的类型安全重载，
   旧版本回退到原方法。
6. PC 连接成功时额外打印远端端点，便于排查连的是哪台设备。

`registerReceiver(..., Context.RECEIVER_EXPORTED)` 在 API 33+ 使用，
API 23–32 使用两参数重载；运行时权限按 API 31+（`BLUETOOTH_SCAN` /
`BLUETOOTH_CONNECT`）与 API 23–30（`ACCESS_FINE_LOCATION`）分支申请。

---

## 三、联调步骤

1. 打开 Windows 蓝牙，确认 PC 可被其他蓝牙设备发现。
2. `cd WindowsBluetoothServer` → `dotnet run -c Release`，看到
   `Waiting for Android connection...`。
3. 手机打开蓝牙，安装并启动 APP，授予「附近的设备」权限。
4. 点击 `SCAN DEVICES`，找到 PC 名称 + MAC 地址并点击。
5. 未配对时会走系统配对确认；配对成功后 APP 自动连接并发 `PING`。
6. 握手成功：APP 显示 `Status: Connected / READY`，`SEND 1` 变为可点。
7. 点击 `SEND 1`：
   - PC 控制台：`Received: 1` / `Sent: ACK`
   - APP 日志：`Sent: 1` / `Received from PC: ACK` / `PC received command successfully.`

> 不想在列表里找 PC，直接点 `CONNECT PC 28:D0:43:E1:07:0D` 按钮即可（未配对会自动走配对流程）。

预期 PC 控制台完整输出：

```text
Android connected!
Remote: XX:XX:XX:XX:XX:XX
Received: PING
Sent: PONG
Received: 1
Sent: ACK
```

## 四、常见问题

| 现象 | 处理 |
|---|---|
| `SocketException 10050` | Windows 蓝牙未开启，打开后重启服务端 |
| 手机搜不到 PC | 确认 PC 蓝牙可被发现；确认 APP 已获权限（旧系统还需打开定位服务） |
| `Connection failed: ...` | 先启动 PC 服务端；确认双方 UUID 一致；确认已完成配对 |
| 一直 `Status: Connecting...` | 5 秒看门狗会超时断开，检查 PC 是否真的发布了 SPP 服务 |
| Gradle 首次构建慢 | 需要下载 AGP/依赖，属于正常现象 |
| `SDK XML versions up to 3 ... version 4` 警告 | AGP 8.7.2 与新版 cmdline-tools 的兼容提示，不影响构建 |
