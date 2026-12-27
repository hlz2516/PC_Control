package com.example.bluetoothdemo.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.Locale;

/**
 * Wake-on-LAN：构造 6 字节 0xFF 同步流 + 16 次重复 MAC 的魔法数据包，
 * 通过 UDP 广播发送。目标网卡 MAC 保存在本机配置里。
 */
public final class WakeOnLan {

    private static final String PREFS = "wol";
    private static final String KEY_MAC = "mac";

    private static final int WOL_PORT = 9;
    private static final String BROADCAST_ADDRESS = "255.255.255.255";

    private WakeOnLan() {
    }

    // ------------------------------------------------------------ MAC 配置

    /** 已保存的 MAC（形如 24-6A-0E-73-4E-34），未设置返回 null */
    public static String getMac(Context context) {
        return prefs(context).getString(KEY_MAC, null);
    }

    public static void setMac(Context context, String mac) {
        String normalized = normalizeMac(mac);
        if (normalized == null) {
            throw new IllegalArgumentException("Invalid MAC address: " + mac);
        }
        prefs(context).edit().putString(KEY_MAC, normalized).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * 校验并规范化为 "AA-BB-CC-DD-EE-FF"。
     * 接受 "-"、":" 或连续 12 位十六进制，非法返回 null。
     */
    public static String normalizeMac(String mac) {
        if (mac == null) {
            return null;
        }
        String hex = mac.trim().replace("-", "").replace(":", "").replace(" ", "");
        if (!hex.matches("(?i)[0-9a-f]{12}")) {
            return null;
        }
        hex = hex.toUpperCase(Locale.US);
        StringBuilder builder = new StringBuilder(17);
        for (int i = 0; i < 12; i += 2) {
            if (builder.length() > 0) {
                builder.append('-');
            }
            builder.append(hex, i, i + 2);
        }
        return builder.toString();
    }

    // ------------------------------------------------------------ 数据包

    public static byte[] buildMagicPacket(String mac) {
        byte[] macBytes = parseMac(mac);
        byte[] packet = new byte[6 + 16 * macBytes.length];

        for (int i = 0; i < 6; i++) {
            packet[i] = (byte) 0xFF;
        }

        for (int repeat = 0; repeat < 16; repeat++) {
            System.arraycopy(macBytes, 0, packet, 6 + repeat * macBytes.length, macBytes.length);
        }

        return packet;
    }

    public static void send(Context context, String mac) throws IOException {
        byte[] packet = buildMagicPacket(mac);

        WifiManager wifi = (WifiManager) context.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = null;

        if (wifi != null) {
            lock = wifi.createMulticastLock("wol");
            lock.setReferenceCounted(false);
            lock.acquire();
        }

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            InetAddress target = InetAddress.getByName(BROADCAST_ADDRESS);
            socket.send(new DatagramPacket(packet, packet.length, target, WOL_PORT));
        } finally {
            if (lock != null && lock.isHeld()) {
                lock.release();
            }
        }
    }

    private static byte[] parseMac(String mac) {
        String normalized = normalizeMac(mac);
        if (normalized == null) {
            throw new IllegalArgumentException("Invalid MAC address: " + mac);
        }

        String[] parts = normalized.split("-");
        byte[] result = new byte[6];

        for (int i = 0; i < 6; i++) {
            result[i] = (byte) Integer.parseInt(parts[i], 16);
        }

        return result;
    }
}
