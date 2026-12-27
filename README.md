# PC_Control

使用安卓手机远程控制 PC（纯 Vibe Coding）：媒体控制（音量、方向键、播放/暂停）、开机（Wake-on-LAN）与远程安全关机。

根据 PC 是否支持蓝牙，有两种使用方式：

| PC 条件 | 手机 App | 连接方式 | APK 文件 |
|---|---|---|---|
| 支持蓝牙（Bluetooth Classic BR/EDR） | `AndroidBluetoothDemo`（Relay） | 蓝牙 RFCOMM/SPP | `Relay-Bluetooth-*.apk` |
| 不支持蓝牙 / 不想用蓝牙 | `AndroidIPv4Demo`（Relay IPv4） | 局域网 TCP（端口 12321） | `Relay-IPv4-*.apk` |

APK 下载地址（GitHub Releases）：

```text
https://github.com/hlz2516/PC_Control/releases/latest
```

> 两种方式都需要在 PC 上运行 `WindowsBluetoothServer`（它同时提供蓝牙和 IPv4 TCP 两个服务）。
> 开机（WoL）在两种 App 里都通过 Wi-Fi 发送魔法数据包实现，需要设置网卡 MAC 地址并开启 BIOS/系统 WoL。

---

## 一、检测 PC 是否支持蓝牙

依次尝试下面的方法，任意一个能确认有可用蓝牙适配器即可：

**方法 1：Windows 设置**

打开 `设置 -> 蓝牙和其他设备`，如果页面上有蓝牙开关且可以正常打开，说明蓝牙可用。

**方法 2：设备管理器 / PowerShell**

```powershell
# 查看蓝牙设备（电源管理里应有 "Bluetooth" 设备）
Get-PnpDevice -Class Bluetooth | Format-Table Status, Class, FriendlyName

# 查看蓝牙适配器 MAC 地址
Get-NetAdapter | Where-Object InterfaceDescription -match 'Bluetooth' |
    Select-Object Name, InterfaceDescription, MacAddress, Status
```

**判断标准**

- 有 `Bluetooth` 设备且 `Status` 为 `OK`、蓝牙开关能打开 -> 可用蓝牙模式（`AndroidBluetoothDemo`）。
- 没有蓝牙硬件、台式机未装蓝牙适配器、蓝牙开关打不开、或只有 BLE-only 适配器（不支持 Classic BR/EDR / SPP） -> 使用 IPv4 模式（`AndroidIPv4Demo`）。

> 台式机如果只有无线网卡带 "Bluetooth" 的板载组合模块，一般支持 Classic；很多 USB 蓝牙适配器也支持 Classic。
> 如果服务端日志报 `SocketException 10050` 或 `cannot publish RFCOMM service`，也建议改用 IPv4 模式。

---

## 二、不支持蓝牙 -> 使用 AndroidIPv4Demo

### 1. 下载并安装

1. 打开 `https://github.com/hlz2516/PC_Control/releases/latest`。
2. 下载 **`Relay-IPv4-*.apk`**。
3. 在手机上安装（允许“安装未知应用”）。
4. 手机与 PC 连接同一个 Wi-Fi/局域网。

### 2. 启动 PC 服务端

见 [四、注册 WindowsBluetoothServer](#四注册-windowsbluetoothserver自启)。服务启动后日志中应有：

```text
IPv4 TCP service started on 0.0.0.0:12321
```

如果 Windows 防火墙弹窗，请允许“专用网络”和“公用网络”访问，否则手机连不上 12321 端口。

### 3. 查看 PC 的主机 IP 和网卡 MAC

PC 的局域网 IPv4 地址：

```powershell
ipconfig
# 找到当前使用的网卡（WLAN 或以太网），记录 "IPv4 地址"
```

或者：

```powershell
Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object InterfaceAlias -notmatch 'Loopback' |
    Select-Object InterfaceAlias, IPAddress
```

开机（WoL）用的网卡 MAC 地址（有线网卡才支持 WoL，记录其物理地址，例如 `AA-BB-CC-DD-EE-FF`）：

```powershell
ipconfig /all
# 或
Get-NetAdapter | Where-Object PhysicalMediaType -eq '802.3' |
    Select-Object Name, InterfaceDescription, MacAddress, Status
```

### 4. 在 App 中配置主机 IP

1. 打开 App，点右上角齿轮进入 **Settings**。
2. 在 **Host** 卡片中点击 **设置主机 IP**。
3. 输入 PC 的局域网 IPv4（如 `192.168.1.100`），点 **保存**。
4. App 会立刻发起 TCP 连接（端口 `12321`）并做 `PING/PONG` 握手：
   - 成功：弹出提示 **TCP 已连接（PING/PONG 通过）**，状态标签变为 **Connected**，主界面显示主机 IP。
   - 失败：提示未连接，状态显示 **Disconnected**；请确认 PC 服务端已启动、IP 正确、防火墙已放行 12321。
5. 失败后可点 **重新连接** 重试；修改 IP 也会重新握手。

> App 每次回到前台会自动重新连接并握手；进入后台或被杀时会自动断开 TCP。
> 未连接时媒体控制盘和 **Shut down** 按钮不可用（半透明），**Power on** 仍可用。

### 5. 设置网卡 MAC（用于远程开机 WoL）

1. 同一个 Settings 页面，找到 **Wake-on-LAN -> 网卡 MAC 地址**。
2. 点击输入 PC 有线网卡的 MAC（冒号或横线分隔均可），保存。
3. 主界面切到 **PC power** 分页，点 **Power on**，确认后通过 Wi-Fi 广播 WoL 魔法数据包。

### 6. 如何验证已连接

- App 主界面：状态标签显示 **Connected**，下方显示主机 IP，媒体控制区从半透明变为可点。
- 点一下 `Vol +` / `Vol -`，PC 音量应变化；PC 服务端日志出现 `Received: up` / `Sent: Volume up`。
- Settings 的日志区可以看到发送记录（`Sent to <IP>`）和连接记录。

---

## 三、支持蓝牙 -> 使用 AndroidBluetoothDemo

### 1. 下载并安装

1. 打开 `https://github.com/hlz2516/PC_Control/releases/latest`。
2. 下载 **`Relay-Bluetooth-*.apk`**。
3. 在手机上安装并打开，按提示授予“附近的设备”权限（Android 11 及以下还会申请定位权限，系统要求开启定位才能扫描蓝牙）。

### 2. 启动 PC 服务端

见 [四、注册 WindowsBluetoothServer](#四注册-windowsbluetoothserver自启)。服务启动后日志中应有：

```text
Bluetooth service started.
UUID: 00001101-0000-1000-8000-00805f9b34fb
Waiting for Android connection...
```

并确认：

- Windows `设置 -> 蓝牙和其他设备` 中蓝牙已打开。
- 允许其他设备发现此 PC（“蓝牙和其他设备 -> 可发现性”设为“高级/始终可发现”）。

### 3. 找到主机的蓝牙设备名称

在 PC 上查蓝牙名称（默认通常是计算机名）：

```powershell
(Get-CimInstance Win32_ComputerSystem).Name
```

查看蓝牙适配器地址：

```powershell
Get-NetAdapter | Where-Object InterfaceDescription -match 'Bluetooth' |
    Select-Object Name, MacAddress, Status
```

在手机 App 里：

1. 主界面点设备卡上的 **Switch**（或设置页的 **+ Add PC**）打开设备弹窗。
2. 弹窗会自动列出已配对设备并扫描周围设备，默认开启 **Only PCs**。
3. 带 **`[PC]`** 标签的是电脑类设备，排在最上面；**`[PAIRED]`** 表示已配对。
4. 每项显示：设备名、MAC 地址、类型和 RSSI（dBm 越接近 0 越近）。对照 PC 的计算机名/蓝牙 MAC 点击对应设备。
5. 若没看到 PC：关闭 **Only PCs** 开关或确认 PC 蓝牙处于可发现状态。

### 4. 配对并连接

1. 点击 PC 设备后，未配对会弹出系统配对确认，PC 上也要点“配对/是”。
2. 配对成功后 App 自动连接并发送 `PING` 握手。

### 5. 设置网卡 MAC（用于远程开机 WoL）

与 IPv4 版相同：Settings -> **Wake-on-LAN -> 网卡 MAC 地址**，填写 PC 有线网卡的 MAC 地址。

### 6. 如何验证已连接

- App 主界面：设备卡显示 **Connected** + PC 的蓝牙名称（如 `HU`），控制区从半透明变为可点。
- Settings 的 Recent logs 中出现连接/PING-PONG 记录。
- PC 服务端日志出现：

```text
Android connected!
Remote: XX:XX:XX:XX:XX:XX
Received: PING
Sent: PONG
```

- 点 `Vol +`，PC 音量变化，日志出现 `Received: up` / `Sent: Volume up`。

---

## 四、注册 WindowsBluetoothServer（自启）

服务端是 C# WinExe，同时提供：

- 蓝牙 RFCOMM/SPP 服务（UUID `00001101-0000-1000-8000-00805f9b34fb`）
- IPv4 TCP 服务（监听 `0.0.0.0:12321`）
- 收到 `poweroff` 时自动调用 `SafeShutdown.ps1` 执行安全关机，并把确认弹窗推送到 App

### 1. 编译

```powershell
cd D:\projects\PC_Control\WindowsBluetoothServer
dotnet build -c Release
```

产物目录：`bin\Release\net10.0-windows\`（编译时会自动把 `..\SafeShutdown.ps1` 复制进去）。

### 2. 临时手动启动

```powershell
.\bin\Release\net10.0-windows\WindowsBluetoothServer.exe
```

> 从命令行启动会挂接控制台显示实时日志；双击或计划任务启动时不弹黑框。
> 所有日志同时写入 exe 同目录的 `logs\server.log`（超过 5MB 自动轮转 `server.log.1`）。

### 3. 注册开机自启（计划任务，推荐）

以**管理员身份**打开 PowerShell：

```powershell
cd D:\projects\PC_Control\WindowsBluetoothServer
powershell -ExecutionPolicy Bypass -File .\install-autostart.ps1
```

脚本会注册名为 **`Relay Bluetooth Server`** 的计划任务：

- 触发条件：当前用户登录时
- 运行身份：当前用户，最高权限（`RunLevel = Highest`，模拟按键不会被 UIPI 拦截，也不弹 UAC）
- 不限运行时长、忽略重复实例、用电池时也运行

> 为什么不用 Windows 服务：服务运行在 Session 0，拿不到用户桌面窗口，`SendInput` 按键会全部失效，所以用交互会话的计划任务。

### 4. 立即启动 / 验证 / 取消

```powershell
schtasks /run   /tn "Relay Bluetooth Server"                 # 立即启动
schtasks /query /tn "Relay Bluetooth Server" /v /fo list     # 查看状态
Get-Content .\bin\Release\net10.0-windows\logs\server.log -Tail 20 -Encoding UTF8
powershell -ExecutionPolicy Bypass -File .\uninstall-autostart.ps1   # 取消自启（管理员）
```

日志显示下面两行即表示两个服务都起来了：

```text
IPv4 TCP service started on 0.0.0.0:12321
Bluetooth service started.
```

### 5. 重新安装 / 升级服务

```powershell
# 结束旧实例（计划任务实例需要管理员权限）
Stop-Process -Name WindowsBluetoothServer -Force
# 或： schtasks /end /tn "Relay Bluetooth Server"

cd D:\projects\PC_Control\WindowsBluetoothServer
dotnet build -c Release
powershell -ExecutionPolicy Bypass -File .\install-autostart.ps1   # 管理员，-Force 覆盖旧任务
schtasks /run /tn "Relay Bluetooth Server"
```

> 注意同一时间只能运行一个实例，否则新实例的 12321 端口会报 `SocketException 10048`。
> 不要放到 `C:\Program Files` 下运行（日志写入需要权限）。

---

## 五、BIOS 与 Windows 开启 Wake-on-LAN

WoL 只对**有线网卡**有效（手机与 PC 同一局域网，App 通过 Wi-Fi 发 UDP 广播）。

### 1. BIOS / UEFI 设置

开机按 `Del` / `F2` 进入 BIOS，不同主板名称略有差异，按关键词查找并开启：

| 设置项（示例） | 建议值 |
|---|---|
| Wake on LAN / Wake on PCI-E / Power On By Onboard LAN | Enabled |
| Power On By PCI(E) Device / PCIE Wake Up | Enabled |
| ErP Ready / Deep Sleep / EuP | Disabled（启用会切断待机供电导致无法唤醒） |
| ACPI S4/S5 Wake / Wake from S5 | Enabled（如存在） |
| Resume by Alarm / RTC Wake | 与 WoL 无关，可不管 |

保存后重启进入 Windows。

### 2. Windows 网卡设置

1. 打开 `设备管理器 -> 网络适配器`，右键有线网卡 -> **属性**。
2. **电源管理** 选项卡：
   - 勾选“允许此设备唤醒计算机”
   - 勾选“只允许幻数据包唤醒计算机”
3. **高级** 选项卡，找到并设置（名称随驱动不同）：
   - `Wake on Magic Packet` / `魔术封包唤醒` -> 已启用
   - `Shutdown Wake-On-Lan` / `关机 Wake on LAN`（如有） -> 已启用
   - `Energy Efficient Ethernet` / `节能以太网` -> 可关闭以提高成功率（可选）
4. `控制面板 -> 电源选项 -> 选择电源按钮的功能 -> 更改当前不可用的设置`，取消勾选 **启用快速启动**（Fast Startup），避免 S5 混合关机影响 WoL。

### 3. 验证与获取 MAC

```powershell
# 查看支持唤醒的设备
powercfg /devicequery wake_armed

# 如果没有列出网卡，手动启用（名称用网卡在设备管理器里的名字）
powercfg /deviceenablewake "Realtek PCIe GbE Family Controller"

# 查看有线网卡 MAC（填到 App 的 Wake-on-LAN 设置里）
Get-NetAdapter | Where-Object PhysicalMediaType -eq '802.3' |
    Select-Object Name, InterfaceDescription, MacAddress, Status
```

把上面得到的 `MacAddress`（如 `AA:BB:CC:DD:EE:FF`）填入 App 的 Settings -> Wake-on-LAN -> 网卡 MAC 地址。

### 4. 测试

1. 关闭 PC（关机或睡眠，建议先测试睡眠）。
2. 手机连接同一 Wi-Fi，打开 App -> 切到 **PC power** -> 点 **Power on**。
3. 确认弹窗后 App 提示“WoL 魔法数据包已发送”；几秒后 PC 应自动开机。
4. 若无效：检查 BIOS 中 ErP/Deep Sleep 是否已关、网卡是否接在板载有线网口、Windows 快速启动是否关闭、Windows 防火墙是否影响（WoL 走二层广播不受防火墙影响，但需保证手机与 PC 同一子网/VLAN）。

---

## 六、功能与协议

### 媒体控制

| 手机操作 | 发送指令 | PC 动作 |
|---|---|---|
| Vol + | `up` | 系统音量 + |
| Vol - | `down` | 系统音量 − |
| Previous | `left` | 前台窗口 ← |
| Next | `right` | 前台窗口 → |
| Play / Stop | `start` / `stop` | 前台窗口空格键 |

### 电源控制

- **Power on**：App 通过 Wi-Fi UDP 广播 WoL 魔法数据包（不经过 server，要求已设置 MAC 并开启 WoL）。
- **Shut down**：App 发送 `poweroff` -> server 隐藏启动 `SafeShutdown.ps1`：
  1. App 弹窗列出当前所有桌面程序，用户点击“确认/取消”（回车类提示点“确定”）。
  2. 确认后对 Word / Excel / KiCad / FreeCAD / Inkscape 发送 Ctrl+S 保存。
  3. 立即向系统注册 30 秒关机倒计时（`shutdown /s /t 30`）。
  4. 调用系统 API（TerminateProcess）强制结束所有目标程序。
  5. 若 5 分钟内 App 无响应，确认类提示默认按取消处理，不会关机。

### 协议

UTF-8 文本，一行一条，`\n` 结尾：

| 方向 | 消息 | 说明 |
|---|---|---|
| App -> PC | `PING` | 连通性检测 |
| PC -> App | `PONG` | 握手成功 |
| PC -> App | `ACK` | 命令确认（兼容保留） |
| App -> PC | `up` / `down` / `left` / `right` / `start` / `stop` | 媒体控制 |
| App -> PC | `poweroff` | 触发安全关机流程 |
| PC -> App | `ASK|id|kind|text` | 要求用户确认（kind: `confirm` / `enter`，多行用 `\n` 转义） |
| App -> PC | `ANSWER|id|value` | 回复确认（`Y` / `N` / 空回车） |

蓝牙 SPP UUID：`00001101-0000-1000-8000-00805F9B34FB`；IPv4 TCP 端口：`12321`。

---

## 七、项目结构

```text
PC_Control/
├── WindowsBluetoothServer/        # PC 端：蓝牙 + IPv4 TCP 服务（WinExe）
│   ├── Program.cs
│   ├── install-autostart.ps1      # 注册/更新开机自启计划任务
│   ├── uninstall-autostart.ps1
│   └── WindowsBluetoothServer.csproj
├── SafeShutdown.ps1               # 安全关机脚本（server 自动拉起，也可手动运行）
├── AndroidBluetoothDemo/          # 蓝牙版 Android App（Relay）
├── AndroidIPv4Demo/               # IPv4 版 Android App（Relay IPv4，无需蓝牙）
├── Android_Windows_Bluetooth_Demo.md
└── Relay_UI_Plan.md
```

---

## 八、常见问题

| 现象 | 处理 |
|---|---|
| IPv4 版一直 Disconnected | 确认 server 日志有 `IPv4 TCP service started`；确认 IP 正确、手机与 PC 同网段、防火墙放行 12321 |
| IPv4 版一点按钮就断开 | 已修复（网络写操作移出主线程）；若仍出现请升级到最新 APK/服务端 |
| 蓝牙版 `SocketException 10050` | Windows 蓝牙未打开或适配器不可用；打开蓝牙后重启 server |
| 蓝牙版搜不到 PC | 确认 PC 蓝牙可发现、App 权限已授予、设备弹窗关闭 `Only PCs` 再找 |
| 蓝牙版 `Delete PC` 后仍能连 | 只清 App 本地记录，系统配对保留，属正常设计 |
| `schtasks /end` 或 `Stop-Process` 拒绝访问 | 计划任务以最高权限运行，需用管理员终端操作 |
| 关机流程中 App 没弹确认弹窗 | 确认 App 在前台且状态为 Connected；server 日志应有 `Sent: ASK|...` |
| WoL 无效 | 检查 BIOS ErP/Deep Sleep、网卡电源管理、快速启动、是否插入板载有线网口 |
| 关机脚本在 PowerShell 5.1 无法运行 | 文件需保存为 UTF-8 with BOM；用 `powershell -ExecutionPolicy Bypass -File .\SafeShutdown.ps1` 运行 |
