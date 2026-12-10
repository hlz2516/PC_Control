package com.example.bluetoothdemo.core;

import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;

import java.util.Comparator;

/** 扫描到的（或已配对的）蓝牙设备 */
public final class DeviceInfo {

    /** 电脑类 → 已配对 → 信号强 → 地址 */
    public static final Comparator<DeviceInfo> ORDER = (a, b) -> {
        if (a.computer != b.computer) {
            return a.computer ? -1 : 1;
        }
        if (a.paired != b.paired) {
            return a.paired ? -1 : 1;
        }
        if (a.rssi != b.rssi) {
            return Integer.compare(b.rssi, a.rssi);
        }
        return a.address.compareTo(b.address);
    };

    public final String address;
    public final BluetoothDevice device;
    public String name;
    public int majorClass = BluetoothClass.Device.Major.UNCATEGORIZED;
    public int rssi = Integer.MIN_VALUE;
    public boolean computer;
    public boolean paired;

    public DeviceInfo(String address, BluetoothDevice device) {
        this.address = address;
        this.device = device;
    }

    public String displayName() {
        if (name != null && !name.isEmpty()) {
            return name;
        }
        return address;
    }

    public String typeLabel() {
        switch (majorClass) {
            case BluetoothClass.Device.Major.COMPUTER:
                return "Computer";
            case BluetoothClass.Device.Major.PHONE:
                return "Phone";
            case BluetoothClass.Device.Major.AUDIO_VIDEO:
                return "Audio";
            case BluetoothClass.Device.Major.PERIPHERAL:
                return "Peripheral";
            case BluetoothClass.Device.Major.IMAGING:
                return "Imaging";
            case BluetoothClass.Device.Major.WEARABLE:
                return "Wearable";
            case BluetoothClass.Device.Major.HEALTH:
                return "Health";
            case BluetoothClass.Device.Major.NETWORKING:
                return "Networking";
            case BluetoothClass.Device.Major.TOY:
                return "Toy";
            case BluetoothClass.Device.Major.MISC:
                return "Misc";
            default:
                return "Unknown";
        }
    }

    public String rssiLabel() {
        return rssi == Integer.MIN_VALUE ? "RSSI n/a" : rssi + " dBm";
    }
}
