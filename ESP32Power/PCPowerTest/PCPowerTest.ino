/*
  PCPowerTest — ESP32-WROOM-32D 蓝牙继电器实验

  用途：手机通过经典蓝牙（SPP）连接本开发板，发送 On / Off，
        控制 GPIO26 驱动外部继电器，模拟“按一下开机键”的动作。
        本实验只验证控制链路，不涉及电脑主板。

  硬件要求：
    - ESP32-WROOM-32D（原始 ESP32，带经典蓝牙；ESP32-C3/C6/S3 不行）
    - GPIO26 接 MOSFET 或三极管驱动电路的输入端
    - 强烈建议先接一个 LED + 电阻做空载测试，再接继电器

  协议：UTF-8 文本，每行一条命令，行尾 \n，大小写不敏感
    手机 → 板：On         板回复：ACK On （闭合 300ms 后自动释放，模拟点按）
    手机 → 板：Off        板回复：ACK Off（仅回复，不操作 GPIO26）
    手机 → 板：STATUS     板回复：STATE On 或 STATE Off
    手机 → 板：PING       板回复：PONG（兼容现有 APP 握手）
    其他命令              板回复：ERROR unknown command: xxx

  安全行为：
    - 上电默认 GPIO26 = 低电平，继电器保持释放
    - On 只在 300ms 内吸合，超时自动释放，不会一直吸合
    - 蓝牙断开时自动把 GPIO26 拉低，避免离线后一直吸合
    - USB 串口也能输入同样的命令，方便台架调试

  烧录要点：
    - 开发板选 "ESP32 Dev Module"，分区表保持默认即可
    - 手机先在系统蓝牙里配对 "PC-Power"，再打开 APP 实验页连接
*/

#include "BluetoothSerial.h"

#if !defined(CONFIG_BT_ENABLED) || !defined(CONFIG_BLUEDROID_ENABLED)
#error "当前开发板没有启用蓝牙：请选择 ESP32-WROOM-32D 等经典蓝牙型号。"
#endif

#if !defined(CONFIG_BT_SPP_ENABLED)
#error "当前开发板不支持 SPP：只有原始 ESP32 支持经典蓝牙串口。"
#endif

namespace {

constexpr uint8_t RELAY_PIN = 26;       // 驱动脚，接 MOSFET 栅极 / 三极管基极电阻
constexpr uint32_t SERIAL_BAUD = 115200;
constexpr size_t MAX_LINE = 64;
constexpr uint32_t PULSE_MS = 300;      // 点按时长：闭合 300ms 后释放

const char* DEVICE_NAME = "PC-Power";   // 手机蓝牙列表里显示的名字

bool relayOn = false;                   // 当前输出状态
bool wasConnected = false;              // 用于检测蓝牙连接状态变化

bool pulsing = false;                   // 是否处于点按脉冲中
uint32_t pulseStartMs = 0;              // 脉冲开始时间

}  // namespace

BluetoothSerial SerialBT;

// 把串口字节流拼成一行，不阻塞 loop()
class LineReader {
 public:
  explicit LineReader(Stream& stream) : stream_(stream) {}

  bool poll(String& line) {
    while (stream_.available() > 0) {
      const char c = static_cast<char>(stream_.read());
      if (c == '\n' || c == '\r') {
        if (buffer_.length() > 0) {
          line = buffer_;
          buffer_ = "";
          return true;
        }
      } else if (buffer_.length() < MAX_LINE) {
        buffer_ += c;
      }
    }
    return false;
  }

 private:
  Stream& stream_;
  String buffer_;
};

LineReader btReader(SerialBT);
LineReader usbReader(Serial);

void setRelay(bool on) {
  relayOn = on;
  pulsing = false;               // 显式设置状态时，取消任何未完成的脉冲
  digitalWrite(RELAY_PIN, on ? HIGH : LOW);
  Serial.print("[relay] GPIO");
  Serial.print(RELAY_PIN);
  Serial.println(on ? " = HIGH (On)" : " = LOW (Off)");
}

// 点按：吸合 RELAY_PIN，PULSE_MS 后由 loop() 自动释放，不阻塞
void startPulse() {
  relayOn = true;
  pulsing = true;
  pulseStartMs = millis();
  digitalWrite(RELAY_PIN, HIGH);
  Serial.print("[relay] GPIO");
  Serial.print(RELAY_PIN);
  Serial.print(" = HIGH，点按 ");
  Serial.print(PULSE_MS);
  Serial.println(" ms");
}

void handleCommand(String command, Print& reply) {
  command.trim();
  if (command.isEmpty()) {
    return;
  }

  String key = command;
  key.toLowerCase();

  if (key == "on") {
    startPulse();
    reply.println("ACK On");
  } else if (key == "off") {
    reply.println("ACK Off");
  } else if (key == "status") {
    reply.println(relayOn ? "STATE On" : "STATE Off");
  } else if (key == "ping") {
    reply.println("PONG");
  } else {
    reply.print("ERROR unknown command: ");
    reply.println(command);
  }
}

void setup() {
  // 先把输出拉低，再初始化蓝牙，避免上电瞬间误动作
  pinMode(RELAY_PIN, OUTPUT);
  digitalWrite(RELAY_PIN, LOW);

  Serial.begin(SERIAL_BAUD);
  Serial.println();
  Serial.println("PCPowerTest 启动");
  Serial.print("蓝牙名称: ");
  Serial.println(DEVICE_NAME);
  Serial.println("命令: On / Off / STATUS / PING");

  SerialBT.begin(DEVICE_NAME);

  // 手机蓝牙列表里可能同时出现好几个设备，用这个地址识别本板
  Serial.print("蓝牙地址: ");
  Serial.println(SerialBT.getBtAddressString());
  Serial.println("等待手机配对并连接…");
}

void loop() {
  // 点按脉冲到时就自动释放，模拟松手
  if (pulsing && (millis() - pulseStartMs >= PULSE_MS)) {
    setRelay(false);
  }

  const bool connected = SerialBT.hasClient();

  if (connected != wasConnected) {
    wasConnected = connected;
    if (connected) {
      Serial.println("[bt] 手机已连接");
    } else {
      Serial.println("[bt] 手机断开，自动关闭输出");
      setRelay(false);
    }
  }

  String line;

  if (btReader.poll(line)) {
    Serial.print("[bt] RX: ");
    Serial.println(line);
    handleCommand(line, SerialBT);
  }

  if (usbReader.poll(line)) {
    Serial.print("[usb] RX: ");
    Serial.println(line);
    handleCommand(line, Serial);
  }
}
