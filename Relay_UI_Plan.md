# Relay UI 设计实施方案

> 设计稿：<https://www.figma.com/design/7nuyprNZG9LzBA3P39Dt9E/Untitled?node-id=5-2>
>
> 图 1 = 主界面，图 2 = 设置界面，图 3 = 设备信息栏细节。
>
> 本文记录 UI 重构的功能方案与实施步骤，作为 `Android_Windows_Bluetooth_Demo.md`（通信方案）之后的界面层设计文档。

---

## 1. 已确认的决策

| 编号 | 决策点 | 结论 |
|---|---|---|
| D1 | UI 技术栈 | XML 布局 + **Material Components**（AppCompat + Material3），启用 viewBinding |
| D2 | 方向键文案与协议 | 保留 Figma 文案 `Previous / Next / Vol + / Vol −`，分别发送 `left / right / up / down` |
| D3 | Switch / Add PC | **底部弹窗 BottomSheetDialog**：打开即自动扫描周围设备 + 已配对置顶，点击未配对设备走系统常规配对流程 |
| D4 | PC 端 | **不改 `Program.cs` 逻辑**，APP 只负责把字符串发出去；PC 端未来再做媒体键控制 |
| D5 | 未连接时的控制键 | 控制区半透明禁用，点击弹 Toast「请先连接 PC」 |
| D6 | Delete PC | **不调用隐藏 API**，仅断开连接 + 从 APP 移除设备记录，系统配对保留 |
| D7 | 日志上限 | 只保留最近 **200** 条 |
| D8 | 配色 | 先用截图目测值实现，后续可替换为 Figma 精确色值 |

---

## 2. 主界面

参考图 1、图 3。

### 2.1 顶部栏

- 左侧：44dp 圆角方形 lime 图标（Relay 遥控器图标）。
- 标题 `Relay`（28sp bold）+ 副标题 `Bluetooth remote`（13sp，次要色）。
- 右上角：齿轮按钮（深色圆角方形，icon-only）→ 跳转 Settings。

### 2.2 设备信息栏（图 3）

lime 底、圆角 24dp 的卡片，内部三块：

- **左上**：蓝牙小图标 + `PAIRED DEVICE`（11sp，加字距，深色字）。
- **右上**：状态胶囊。
- **左侧**：PC 图标（半透明深色圆角方块）+ 设备名。
- **右侧**：`Switch >` 描边按钮 → 打开设备选择弹窗。

三种状态：

| 状态 | 胶囊 | 设备名 | 副标题 |
|---|---|---|---|
| 未连接（首次进入） | `Disconnected`，深灰底 + 灰点 | `N/A` | 无 |
| 连接中 | `Connecting…` | 上一次的蓝牙名称或 `N/A` | 无 |
| 已连接 | `Connected`，深底 + lime 点 | PC 的实际蓝牙名称（如 `HU`） | 无 |

> 按需求**删除了 `Windows 11` 那一行**，卡片只保留设备名一行。

### 2.3 Media controls 区

- 区块标题 `Media controls`（26sp bold）+ 说明 `Control playback and volume on your PC.`（14sp，次要色）。
- 深色圆角（28dp）容器内是控制键布局：

| 位置 | 图标 | 文案 | 发送 |
|---|---|---|---|
| 上 | ↑ | `Vol +` | `up` |
| 左 | ← | `Previous` | `left` |
| 中 | ▶ / ■ | 无 | `start` / `stop` |
| 右 | → | `Next` | `right` |
| 下 | ↓ | `Vol −` | `down` |

- 中心按钮为 lime 圆角方块：
  - 停止状态 → 黑色三角形，点击发 `start`，图标切为**红色正方形**；
  - 播放状态 → 红色正方形，点击发 `stop`，图标切回黑色三角形。
  - 播放状态保存在 `RelayManager` 单例中，进出设置页不丢失。
- 底部静态图例：`▶ Start · ■ Stop`。
- **未连接时控制区整体 alpha 0.45 且点击弹 Toast「请先连接 PC」**，避免刷出大量失败日志。

---

## 3. 设置界面

参考图 2。

### 3.1 顶部栏

- 圆形深色返回按钮 + `Settings`（28sp bold）+ `Bluetooth remote`。

### 3.2 Paired PCs

- 区块标题 `Paired PCs` + 说明 `Manage the PCs that can connect to Relay.`
- 卡片内容：
  - PC 图标 + 设备名（未连接显示 `N/A`）+ 右侧状态胶囊 `Connected` / `Disconnected`。
  - 分隔线。
  - `Delete PC` 行：红色垃圾桶图标 + 红色文字 + 右箭头。
  - 卡片下方 `+ Add PC` lime 大按钮（高 56dp，圆角 20dp）。

行为：

- `Delete PC` = 断开连接 + 清除本地保存的 PC（SharedPreferences）+ 写一条日志，确认弹窗二次确认。
- **不调用隐藏 API `removeBond()`**（D6）：系统层面的配对关系保留，设备仍会出现在系统蓝牙列表里。
- 副作用：删除后重新扫描，该设备仍带 `[PAIRED]` 标签，点击可直接重连、无需重新配对。
- `+ Add PC` → 设备选择弹窗。

### 3.3 Recent logs

- 区块标题 `Recent logs` + 说明 `Bluetooth activity between phone and PC.` + 右上 `View all >`。
- 卡片内按日期分组（`TODAY` / `YESTERDAY` / `2026-12-10`），设置页只显示**最近 6 条**。
- 每条日志：左侧圆形图标（发送 = 右上箭头 lime，接收 = 左下箭头，蓝牙事件 = 蓝牙图标）+ 标题 + 副标题 + 右侧 `HH:mm:ss`。

示例条目（对应图 2）：

```text
Volume up             Sent to Studio PC       09:40:52
Next track            Sent to Studio PC       09:40:36
Start playback        Sent to Studio PC       09:40:21
Bluetooth connected   Studio PC               09:40:02
Connection request    Received from Studio PC 09:40:01
Pairing completed     Studio PC               09:39:58
```

- `View all` → 独立的完整日志页（第三个 Activity），同样按日期分组、全量滚动。

---

## 4. 设备选择弹窗（Add PC）

`Switch` 与 `+ Add PC` 复用同一个弹窗。**打开即扫描周围设备，并走与系统一致的常规配对流程**。

### 4.1 结构

- 载体：`BottomSheetDialog`。
- 头部：标题 `Select PC` + 右侧 `Only PCs` 开关（默认开启：只显示电脑类设备与已配对设备）。
- 状态行：`正在扫描…` / `已发现 N 台设备` / `扫描结束`，旁边一个 `重新扫描` 文字按钮。
- 列表项三行：名称（带 `[PC]` / `[PAIRED]` 标签）、MAC 地址、设备类型 + RSSI。
- 排序规则：电脑类 → 已配对 → RSSI 强 → 地址（沿用现有实现）。
- 底部一行提示：`离得越近的设备，dBm 数值越接近 0。`

### 4.2 打开即扫描

1. 弹窗创建时先调 `getBondedDevices()` 把**已配对设备立刻列出来**（无需扫描即可见，可立即点击连接）。
2. 紧接着 `cancelDiscovery()` + `startDiscovery()` 自动开始扫描，状态行显示 `正在扫描…`。
3. `ACTION_FOUND` 每来一台就按 MAC 去重后追加一行（含 RSSI 与设备类别）。
4. `ACTION_DISCOVERY_FINISHED` → 状态行变 `扫描结束`，`Scan` 按钮恢复可点，可手动再扫。
5. 弹窗关闭时 `cancelDiscovery()`，避免扫描在后台继续耗电。

### 4.3 点击设备的流程（常规配对）

两种情况：

- **已配对**（`getBondState() == BOND_BONDED`）：直接进入 RFCOMM 连接。
- **未配对**：先 `cancelDiscovery()`，再 `createBond()` 发起配对 → 手机弹出系统蓝牙配对确认框（必要时 PC 侧也会弹确认）→ 用户在系统弹窗确认 → 收到 `ACTION_BOND_STATE_CHANGED = BOND_BONDED` → 自动继续建立 RFCOMM 连接。

连上之后统一执行 `PING` / `PONG` 握手（5 秒看门狗），成功后：

- 弹窗自动关闭；
- 主界面设备卡变 `Connected` + PC 的真实蓝牙名称；
- 写 3 条日志：`Pairing completed`（仅新配对时）、`Connection request`、`Bluetooth connected`。

异常处理：

| 情况 | 处理 |
|---|---|
| `createBond()` 返回 false | Toast「无法发起配对」，恢复扫描 |
| 配对被取消（`BOND_NONE`） | 日志 `Pairing failed or cancelled.`，恢复扫描，不弹连接 |
| 配对超时未响应 | 30 秒后提示「配对未完成」，恢复扫描 |
| 连接失败（UUID 不匹配 / PC 服务未启动） | 日志 `Connection failed: <原因>`，主界面回到 `Disconnected` |
| 权限被拒（`SecurityException`） | Toast 引导去设置页授权，弹窗置灰 |

### 4.4 权限前提

- Android 12+：`BLUETOOTH_SCAN` + `BLUETOOTH_CONNECT`（`neverForLocation` 已声明）。
- Android 6.0–11：需要 `ACCESS_FINE_LOCATION`，且部分机型要求系统定位服务处于开启状态，否则扫不到任何设备。

### 4.5 流程图

```mermaid
flowchart TD
    Open["打开底部弹窗"] --> Bonded["先列出已配对设备"]
    Bonded --> Scan["startDiscovery 自动扫描"]
    Scan --> Found["ACTION_FOUND 去重追加"]
    Found --> Tap["用户点击设备"]
    Tap --> IsBonded{"已配对?"}
    IsBonded -->|"是"| Connect["创建 RFCOMM Socket"]
    IsBonded -->|"否"| CreateBond["createBond 发起配对"]
    CreateBond --> SystemDlg["系统配对确认框"]
    SystemDlg -->|"用户确认 成功"| Connect
    SystemDlg -->|"取消 / 超时"| Resume["恢复扫描并提示"]
    Connect --> Handshake["PING / PONG 握手 5s"]
    Handshake -->|"PONG"| Close["关闭弹窗 + 设备卡变 Connected"]
    Handshake -->|"超时 / 异常"| Fail["记录失败日志 + 保持 Disconnected"]
```

---

## 5. 通信协议（新增部分）

保持原有帧格式（UTF-8 文本 + `\n`）与 `PING` / `PONG` 握手不变。

| 方向 | 消息 | 触发 |
|---|---|---|
| Android → PC | `PING\n` | 连接后握手 |
| PC → Android | `PONG\n` | 握手应答 |
| Android → PC | `up\n` | 点击 `Vol +` |
| Android → PC | `down\n` | 点击 `Vol −` |
| Android → PC | `left\n` | 点击 `Previous` |
| Android → PC | `right\n` | 点击 `Next` |
| Android → PC | `start\n` | 当前为停止态时点击播放键 |
| Android → PC | `stop\n` | 当前为播放态时点击播放键 |

- 按键命令**不等待 ACK**，发送即记日志（`Sent to <PC>`）。
- 旧命令 `1\n` 保留在 PC 端，但 APP 不再使用。
- 注意：`WindowsBluetoothServer/Program.cs` 未改，新命令在 PC 控制台会打印 `Received: left` 后跟一行 `Unknown command.`（不回复 ACK）。这符合 D4；如需消除该提示，可在 `Program.cs` 的 ACK 分支里补 6 个命令名。

---

## 6. 技术实现

### 6.1 依赖（`app/build.gradle`）

```gradle
android {
    buildFeatures { viewBinding true }
    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }
}

dependencies {
    implementation 'androidx.appcompat:appcompat:1.7.0'
    implementation 'com.google.android.material:material:1.12.0'
    implementation 'androidx.constraintlayout:constraintlayout:2.1.4'
    implementation 'androidx.recyclerview:recyclerview:1.3.2'
}
```

- `compileSdk 36` / `targetSdk 35` / `minSdk 23` 保持不变。
- Activity 基类由 `android.app.Activity` 改为 `AppCompatActivity`。
- 主题由 `@android:style/Theme.Material.Light.NoActionBar` 换为 Material3 深色主题。

### 6.2 配色（按截图估算，跑起来后可微调）

| 用途 | 色值 |
|---|---|
| 页面背景 | `#0B0F0C` |
| 卡片/控制区 | `#16211B` / `#0F1512` |
| 主强调色 lime | `#C8F86B` |
| 正文 | `#FFFFFF` |
| 次要文字 | `#8E9A92` |
| 停止红 | `#FF4D4F` |
| 胶囊底 | `#0F1A12`（已连接）/ `#242C27`（未连接） |

字体使用系统 Roboto（`sans-serif-medium` / `sans-serif-black`）近似 Figma 的几何无衬线字体，不额外打包字体文件。

### 6.3 文件结构

```text
AndroidBluetoothDemo/app/src/main/
├── java/com/example/bluetoothdemo/
│   ├── MainActivity.java              (重写：设备卡、方向键、播放切换、跳转设置)
│   ├── SettingsActivity.java          (新)
│   ├── LogsActivity.java              (新，View all)
│   ├── ui/
│   │   └── DevicePickerSheet.java     (新，BottomSheetDialog + 扫描/配对/连接)
│   └── core/
│       ├── RelayManager.java          (新，单例：adapter/配对/连接/握手/发送/状态回调)
│       ├── RelayState.java            (新，DISCONNECTED / CONNECTING / CONNECTED)
│       ├── LogEntry.java              (新，日志数据类 + JSON)
│       └── LogStore.java              (新，内存 + SharedPreferences 持久化、日期分组)
└── res/
    ├── layout/
    │   ├── activity_main.xml
    │   ├── activity_settings.xml
    │   ├── activity_logs.xml
    │   ├── sheet_devices.xml
    │   ├── item_device.xml
    │   ├── item_log.xml
    │   ├── item_log_header.xml
    │   └── item_paired_pc.xml
    ├── values/
    │   ├── colors.xml
    │   ├── themes.xml
    │   ├── strings.xml
    │   └── dimens.xml
    └── drawable/
        ├── bg_*.xml                   (卡片/胶囊/按钮 shape 与 ripple)
        └── ic_*.xml                   (bluetooth / pc / gear / back / arrows /
                                        play / stop / trash / chevron / plus /
                                        log_sent / log_received / relay)
```

### 6.4 状态与数据流

```mermaid
flowchart LR
    Main["MainActivity"] -->|"齿轮"| Settings["SettingsActivity"]
    Settings -->|"返回"| Main
    Main -->|"Switch"| Sheet["DevicePickerSheet"]
    Settings -->|"Add PC"| Sheet
    Settings -->|"View all"| Logs["LogsActivity"]
    Main --> RM["RelayManager 单例"]
    Settings --> RM
    Sheet --> RM
    RM --> LS["LogStore 单例"]
    Settings --> LS
    Logs --> LS
```

- `RelayManager`：持有 `BluetoothAdapter`、`BluetoothSocket`、读写流、连接状态、播放状态；对外提供 `connect(device)` / `disconnect()` / `sendCommand(cmd)` / `pairOrConnect(device)` / 设备发现回调 / 状态监听器。连接后的 `PING`/`PONG` 握手沿用现有 5 秒看门狗实现。
- `LogStore`：单例，内存列表 + `SharedPreferences` JSON 持久化，按日期分组，变更后回调刷新 UI。
- 未连接/连接中时 `RelayManager.sendCommand()` 直接抛错或忽略，UI 层先做禁用判断。

---

## 7. 已确认项与剩余约束

四项开放问题已确认，写入第 1 节决策表（D5–D8），落地要点：

- **未连接时的控制键**：整块控制区 `alpha 0.45` + `enabled=false`；外层套点击拦截，点任意键弹 Toast「请先连接 PC」，不会产生发送与日志。
- **Delete PC**：只做「断开 + 清本地记录」，不碰系统配对（不反射、不跳设置页）。`Delete PC` 前加一次 MaterialAlertDialog 二次确认。
- **日志上限 200**：`LogStore` 追加时若超过 200 条，丢弃最旧的；`View all` 展示的也是这最近 200 条。
- **配色**：先按第 6.2 节估算值实现，集中放在 `colors.xml`，后续替换一处即可全局生效。

仍需注意的客观约束：

- 首次构建需联网下载 Material / AndroidX 依赖（当前 Gradle 缓存中没有，约 10–20MB）。
- 因保留系统配对，`Delete PC` 后重新扫描该 PC 依然带 `[PAIRED]`，点击可直接重连——这是预期行为，不是 bug。
- 日志滚动到 200 条后更早的记录会被丢弃，属于设计取舍。
- 字体用系统 Roboto 近似，与设计稿的几何无衬线字体存在细微差异。

---

## 8. 实施步骤

1. `app/build.gradle` 增加依赖与 `viewBinding`；新建 `colors.xml` / `themes.xml` / `strings.xml` / `dimens.xml`。
2. 补齐 vector 图标与 shape / ripple drawable。
3. 实现 core 层：`RelayState`、`LogEntry`、`LogStore`、`RelayManager`（迁移现有蓝牙逻辑，命令改为 `left/right/up/down/start/stop`）。
4. 主界面 `activity_main.xml` + `MainActivity`。
5. 设备选择 `BottomSheetDialog` + `item_device.xml`（打开即扫描、已配对优先、点击走常规配对流程）。
6. 设置界面 `activity_settings.xml` + `SettingsActivity`。
7. 日志页 `activity_logs.xml` + `LogsActivity` + `item_log.xml`。
8. 更新 `AndroidManifest.xml`（注册两个新 Activity、应用新主题）与权限处理。
9. `gradlew assembleDebug` 构建 + `adb install -r` 安装验证。
10. 更新 `README.md` 的界面说明与命令协议表。

---

## 9. 验证清单

- [ ] `.\gradlew.bat assembleDebug` 通过，无新增编译错误。
- [ ] 首次进入主界面：设备卡 `N/A` + `Disconnected`，无 `Windows 11` 副标题，控制区半透明。
- [ ] 点 `Switch` / `Add PC` 打开弹窗，**无需手动点扫描**就会自动列出已配对设备并开始扫描周围设备。
- [ ] 扫描状态行能从「正在扫描…」变为「扫描结束」，`重新扫描` 可用；关闭弹窗后扫描确实停止。
- [ ] 未配对的设备点击后弹出系统配对确认框，确认后自动连接成功；取消配对则提示并恢复扫描。
- [ ] 弹窗能扫到 `HU / 28:D0:43:E1:07:0D`，点击后完成配对与连接。
- [ ] 连接成功：设备卡变 `Connected` + 实际蓝牙名称，控制区恢复可用。
- [ ] 点 `←` → PC 控制台打印 `Received: left`；其余三个方向键同理。
- [ ] 点播放键：发 `start`，图标变红方块；再点发 `stop`，图标变回三角形。
- [ ] 未连接时点任意控制键：只弹 Toast「请先连接 PC」，不发数据、不产生日志。
- [ ] 设置页：`Paired PCs` 状态正确；`Delete PC` 二次确认后回到 `N/A`/`Disconnected`，系统配对保留（重新扫描该 PC 仍带 `[PAIRED]` 且可直连）。
- [ ] `Recent logs` 显示最近 6 条且时间戳、分组正确；`View all` 打开完整日志页。
- [ ] 杀掉进程重进，日志仍在（持久化生效），且总量不超过 200 条。
