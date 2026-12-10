# PC_Control

使用安卓手机远程控制 PC（纯 Vibe Coding）。

技术方案：`Android_Windows_Bluetooth_Demo.md`（Bluetooth Classic BR/EDR + RFCOMM/SPP）。

按该方案生成的两个工程：

```text
D:\projects\PC_Control\
├── WindowsBluetoothServer\        # PC 端：C# 控制台 RFCOMM 服务端
│   ├── WindowsBluetoothServer.csproj
│   └── Program.cs
├── AndroidBluetoothDemo\          # 手机端：Java Android APP（Relay）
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
│           ├── java\com\example\bluetoothdemo\
│           │   ├── MainActivity.java          # 主界面
│           │   ├── SettingsActivity.java      # 设置界面
│           │   ├── LogsActivity.java          # 全部日志
│           │   ├── core\                      # RelayManager / LogStore / DeviceInfo ...
│           │   └── ui\                        # DevicePickerSheet / DeviceAdapter / LogAdapter
│           └── res\layout, res\drawable, res\values
├── Android_Windows_Bluetooth_Demo.md
└── Relay_UI_Plan.md               # 界面设计与功能方案（Figma 对应实现）
```

通信协议（两端完全一致，UTF-8 文本 + `\n` 分隔）：

| 方向 | 消息 | 说明 |
|---|---|---|
| Android → PC | `PING\n` | 应用层连通性检测 |
| PC → Android | `PONG\n` | 握手成功 |
| Android → PC | `up\n` / `down\n` | 系统音量 + / −（媒体键） |
| Android → PC | `left\n` / `right\n` | 前台窗口 ← / → |
| Android → PC | `start\n` / `stop\n` | 前台窗口空格键（播放/暂停） |
| PC → Android | `ACK\n` | 收到确认（仅 PC 端已支持的命令） |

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

### 界面结构与交互（Relay）

设计稿见 `Relay_UI_Plan.md`，两个界面 + 一个底部弹窗 + 一个日志页：

- **主界面 `MainActivity`**
  - 顶部 `Relay / Bluetooth remote` + 齿轮进入设置。
  - 设备卡：未连接显示 `Disconnected` + `N/A`；已连接显示 `Connected` + PC 的实际蓝牙名。
    连接中显示 `Connecting…`。`Switch` 打开设备弹窗。
  - `Media controls`：`Vol +`→`up`、`Previous`→`left`、`Next`→`right`、`Vol -`→`down`；
    中间播放键在「黑色三角（发 `start`）」与「红色方块（发 `stop`）」之间切换。
  - 未连接时控制区半透明且不可点，点击弹「Please connect to your PC first」。
- **设置界面 `SettingsActivity`**
  - `Paired PCs` 卡片 + `Delete PC`（只断开并清本地记录，**不解绑系统配对**）。
  - `+ Add PC` 打开同一个设备弹窗。
  - `Recent logs` 显示最近 6 条，`View all` 进入完整日志页（最多 200 条）。
- **设备弹窗 `DevicePickerSheet`**：打开即列出已配对设备并自动扫描；
  点击未配对设备走系统配对，`BOND_BONDED` 后自动连接并握手。

状态与数据都放在进程级单例里，跨界面一致：

- `core/RelayManager`：扫描 / 配对 / 连接 / PING-PONG 握手 / 发送命令 / 播放状态。
- `core/LogStore`：日志持久化（SharedPreferences，最多 200 条）。

### 扫描列表里怎么认出自己的 PC

本机（PC 端）蓝牙标识：

| 项 | 值 |
|---|---|
| 计算机名（Windows 蓝牙默认名） | `HU` |
| 蓝牙适配器 MAC | `28:D0:43:E1:07:0D` |

APP 在设备弹窗里做了三点提示，方便定位 PC：

1. **`[PC]` 标记**：`BluetoothClass.Device.Major.COMPUTER` 的设备会标注 `[PC]`。
2. **`[PAIRED]` 标记 + 排序**：电脑类 > 已配对 > 信号强（RSSI）> 地址，PC 永远在最上面。
3. **`Only PCs` 开关**（默认开启）：只显示电脑类与已配对设备，其他耳机/手环/电视默认隐藏，关掉可看全部。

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
2. 扫描结果用 `Map<address, DeviceInfo>` 去重，避免同一设备在扫描过程中反复叠加。
3. `connecting` / `connected` 状态互斥，避免配对广播重复触发多个连接线程。
4. 字段 `socket` / `outputStream` / `reader` 加 `volatile`，避免跨线程读到半初始化状态。
5. `Intent.getParcelableExtra` 走带类型参数的 API 33+ 重载（旧系统回退到 `@SuppressWarnings("deprecation")` 的写法）。
6. PC 连接成功时额外打印远端端点，便于排查连的是哪台设备。
7. 广播注册改用 `ContextCompat.registerReceiver(..., RECEIVER_EXPORTED)`，一套代码兼容 API 23–35；
   运行时权限按 API 31+（`BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT`）与 API 23–30（`ACCESS_FINE_LOCATION`）分支申请。
8. 蓝牙相关代码从 `MainActivity` 抽到 `core/RelayManager` 单例，界面只负责渲染和转发点击，
   因此设置页、设备弹窗看到的连接状态与主界面完全一致。

---

## 三、联调步骤

1. 打开 Windows 蓝牙，确认 PC 可被其他蓝牙设备发现。
2. `cd WindowsBluetoothServer` → `dotnet run -c Release`，看到
   `Waiting for Android connection...`。
3. 手机打开蓝牙，安装并启动 Relay，授予「附近的设备」权限。
4. 点主界面设备卡上的 `Switch`（或设置页的 `+ Add PC`）打开设备弹窗，
   会自动列出已配对设备并开始扫描；找到 `HU` + `28:D0:43:E1:07:0D` 点击。
5. 未配对时会走系统配对确认；配对成功后 APP 自动连接并发 `PING`。
6. 握手成功：设备卡变成 `Connected` + `HU`，控制区从半透明变为可点。
7. 点方向键 / 播放键：PC 控制台打印 `Received: up|down|left|right|start|stop`，
   APP 日志区出现对应的 `Sent to HU` 记录。

预期 PC 控制台输出：

```text
Android connected!
Remote: XX:XX:XX:XX:XX:XX
Received: PING
Sent: PONG
Received: left
Foreground window: "Untitled - Notepad" (PID 12345)
Sent: ← (VK_LEFT)
Received: up
Sent: Volume up
```

### PC 端命令映射

`WindowsBluetoothServer` 收到指令后的实际动作：

| 指令 | 动作 | 目标 |
|---|---|---|
| `left` | 发送 `VK_LEFT`（按下 + 抬起） | 当前前台窗口 |
| `right` | 发送 `VK_RIGHT`（按下 + 抬起） | 当前前台窗口 |
| `start` / `stop` | 发送 `VK_SPACE`（按下 + 抬起） | 当前前台窗口 |
| `up` | 发送 `VK_VOLUME_UP` | 系统音量 + |
| `down` | 发送 `VK_VOLUME_DOWN` | 系统音量 − |
| `PING` | 回复 `PONG` | 握手 |
| `1` | 回复 `ACK` | 旧命令，保留兼容 |

实现要点：

- 键盘事件统一用 `user32.SendInput`（`INPUT_KEYBOARD`）模拟硬件输入，按下后立即抬起，
  不会残留按键状态；方向键带 `KEYEVENTF_EXTENDEDKEY`，避免被当成小键盘方向键。
- `left/right/start/stop` 会先 `GetForegroundWindow()` 取当前活跃窗口并打印标题与 PID，
  再发送按键；没有前台窗口时打印提示并跳过，服务不中断。
- `up/down` 走系统媒体键 `VK_VOLUME_UP` / `VK_VOLUME_DOWN`，**与前台窗口无关**，
  任何焦点状态下都能改变系统音量。
- 目标窗口若以管理员权限运行，普通权限的控制台可能因 UIPI 无法向其注入输入，
  此时请以管理员身份运行服务端。

### PC 端开机自启（计划任务）

需求是「开机后自动可用」。这里**不用 Windows 服务**，而是用计划任务，原因很关键：

> Windows 服务运行在 **Session 0**（非交互会话），`GetForegroundWindow()` 看不到用户桌面的窗口，
> `SendInput` 发出的按键也进不了用户会话 —— 方向键、空格、音量键会全部失效。
> 计划任务以当前用户身份运行在交互会话里，键盘模拟才能正常工作。

同时 `sc create` 也不能直接注册本程序：它是普通控制台/WinExe 应用，没有实现
Service Control Handler，启动会报 `1053 服务没有及时响应启动或控制请求`。

**安装自启（管理员 PowerShell）：**

```powershell
cd D:\projects\PC_Control\WindowsBluetoothServer
powershell -ExecutionPolicy Bypass -File .\install-autostart.ps1
```

脚本会创建一个名为 `Relay Bluetooth Server` 的计划任务：

- 触发条件：当前用户登录时
- 运行身份：当前用户，`RunLevel = Highest`（最高权限，顺带解决 UIPI 拦截问题，不弹 UAC）
- 不限运行时长、忽略重复实例、使用电池时也运行

**验证与运维：**

```powershell
schtasks /run   /tn "Relay Bluetooth Server"          # 立即启动一次
schtasks /query /tn "Relay Bluetooth Server" /v /fo list   # 查看状态
Get-Content .\bin\Release\net10.0-windows\logs\server.log -Tail 20   # 看日志
powershell -ExecutionPolicy Bypass -File .\uninstall-autostart.ps1   # 取消自启
```

**关于日志和窗口：**

- 项目已改为 `WinExe`，双击或开机自启时**不会弹出控制台窗口**；
  从终端启动时会自动挂接父进程控制台，仍能实时看到输出。
- 所有输出同时写入 `logs\server.log`（exe 同目录），超过 5MB 自动滚动为 `server.log.1`。
- 因此**不要把 Release 目录放在 `C:\Program Files` 下**，否则普通用户可能没有写日志的权限；
  放到用户目录或 `C:\Tools\` 之类的位置更稳妥。

## 四、常见问题

| 现象 | 处理 |
|---|---|
| `SocketException 10050` | Windows 蓝牙未开启，打开后重启服务端 |
| 手机搜不到 PC | 确认 PC 蓝牙可被发现；确认 APP 已获权限（旧系统还需打开定位服务） |
| 弹窗里一台设备都没有 | 检查是否开了「Only PCs」而周围没有电脑类设备；关掉开关再看全部 |
| `Connection failed: ...` | 先启动 PC 服务端；确认双方 UUID 一致；确认已完成配对 |
| 一直显示 `Connecting…` | 5 秒看门狗会超时断开，检查 PC 是否真的发布了 SPP 服务 |
| 控制键是灰的点不动 | 未连接时的设计行为，先连上 PC |
| `Delete PC` 后还能直接点回来 | 只清 APP 本地记录，系统配对保留（设计决策 D6） |
| Gradle 首次构建慢 | 需要下载 AGP/Material 依赖，属于正常现象 |
| `SDK XML versions up to 3 ... version 4` 警告 | AGP 8.7.2 与新版 cmdline-tools 的兼容提示，不影响构建 |
