package com.example.bluetoothdemo.core;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 实验用的 ESP32 继电器蓝牙链路。
 *
 * 与 RelayManager 各自独立：自己的 socket、自己的配置（power_link），
 * 连接 ESP32 时不会挤掉电脑端连接，也不会改写已保存的 PC 记录。
 */
public final class PowerLink {

    public enum State {
        IDLE,
        CONNECTING,
        CONNECTED
    }

    public interface Listener {

        default void onStateChanged(State state) {
        }

        /** ESP32 发来的一行文本，如 "ACK On"、"STATE Off" */
        default void onLine(String line) {
        }

        default void onError(String message) {
        }
    }

    private static final UUID SPP_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private static final String PREFS = "power_link";
    private static final String KEY_NAME = "name";
    private static final String KEY_ADDRESS = "address";

    private static PowerLink instance;

    public static synchronized PowerLink get(Context context) {
        if (instance == null) {
            instance = new PowerLink(context.getApplicationContext());
        }
        return instance;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final LogStore logs;
    private final List<Listener> listeners = new ArrayList<>();
    private final Object lock = new Object();

    private volatile State state = State.IDLE;
    private volatile BluetoothSocket socket;
    private volatile OutputStream output;
    private volatile boolean running = false;
    private volatile String deviceName;

    private PowerLink(Context context) {
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.logs = LogStore.get(context);
    }

    // ---------------------------------------------------------------- 状态

    public State getState() {
        return state;
    }

    public boolean isConnected() {
        return state == State.CONNECTED;
    }

    public boolean isConnecting() {
        return state == State.CONNECTING;
    }

    public String getDeviceName() {
        if (deviceName != null) {
            return deviceName;
        }
        return prefs.getString(KEY_NAME, null);
    }

    public String getLastAddress() {
        return prefs.getString(KEY_ADDRESS, null);
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void setState(State newState) {
        synchronized (lock) {
            state = newState;
        }
        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onStateChanged(newState);
            }
        });
    }

    // ---------------------------------------------------------------- 配对设备

    /** 系统已配对的设备列表（ESP32 需先在系统蓝牙里配对一次） */
    public List<BluetoothDevice> bondedDevices() {

        List<BluetoothDevice> result = new ArrayList<>();

        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null && adapter.isEnabled()) {
                Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                if (bonded != null) {
                    result.addAll(bonded);
                }
            }
        } catch (SecurityException ignored) {
        }

        return result;
    }

    public BluetoothDevice findBonded(String address) {

        if (address == null) {
            return null;
        }

        for (BluetoothDevice device : bondedDevices()) {
            try {
                if (address.equals(device.getAddress())) {
                    return device;
                }
            } catch (SecurityException ignored) {
                return null;
            }
        }

        return null;
    }

    // ---------------------------------------------------------------- 连接

    public void connect(BluetoothDevice device) {

        if (device == null) {
            return;
        }

        synchronized (lock) {
            if (state != State.IDLE) {
                return;
            }
            state = State.CONNECTING;
        }

        setState(State.CONNECTING);

        new Thread(() -> {

            BluetoothSocket btSocket = null;

            try {
                btSocket = device.createRfcommSocketToServiceRecord(SPP_UUID);
                btSocket.connect();

                socket = btSocket;
                output = btSocket.getOutputStream();

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(
                                btSocket.getInputStream(),
                                StandardCharsets.UTF_8
                        )
                );

                deviceName = nameOf(device);
                saveLast(deviceName, device.getAddress());

                running = true;

                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "ESP32 connected",
                        deviceName
                );

                setState(State.CONNECTED);

                send("STATUS");
                readLoop(reader);

            } catch (Exception e) {

                running = false;

                closeQuietly(btSocket);
                socket = null;
                output = null;

                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "ESP32 connect failed",
                        describe(e)
                );

                if (state != State.IDLE) {
                    notifyError(describe(e));
                    setState(State.IDLE);
                }
            }

        }, "power-link").start();
    }

    private void readLoop(BufferedReader reader) {

        try {
            String line;
            while (running && (line = reader.readLine()) != null) {
                final String received = line;
                logs.add(LogEntry.Kind.RECEIVED, "ESP32: " + received, deviceName);
                main.post(() -> {
                    for (Listener listener : new ArrayList<>(listeners)) {
                        listener.onLine(received);
                    }
                });
            }
        } catch (Exception e) {
            if (running) {
                logs.add(LogEntry.Kind.BLUETOOTH, "ESP32 connection lost", describe(e));
            }
        } finally {
            if (running) {
                disconnect();
            }
        }
    }

    public void disconnect() {

        boolean wasConnected;

        synchronized (lock) {
            wasConnected = state == State.CONNECTED;
            state = State.IDLE;
        }

        running = false;

        BluetoothSocket current = socket;
        socket = null;
        output = null;

        if (current != null) {
            closeQuietly(current);
        }

        if (wasConnected) {
            logs.add(
                    LogEntry.Kind.BLUETOOTH,
                    "ESP32 disconnected",
                    deviceName
            );
        }

        setState(State.IDLE);
    }

    // ---------------------------------------------------------------- 命令

    /** 发送一行命令，自动补 \n。连接不可用时返回 false。 */
    public boolean send(String command) {

        OutputStream out = output;

        if (state != State.CONNECTED || out == null) {
            return false;
        }

        try {
            out.write((command + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();

            logs.add(
                    LogEntry.Kind.SENT,
                    "Power: " + command,
                    deviceName
            );

            return true;

        } catch (Exception e) {
            logs.add(LogEntry.Kind.BLUETOOTH, "ESP32 send failed", describe(e));
            disconnect();
            return false;
        }
    }

    // ---------------------------------------------------------------- 工具

    private void notifyError(String message) {
        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onError(message);
            }
        });
    }

    private void saveLast(String name, String address) {
        prefs.edit()
                .putString(KEY_NAME, name)
                .putString(KEY_ADDRESS, address)
                .apply();
    }

    private String nameOf(BluetoothDevice device) {
        try {
            String name = device.getName();
            return name == null || name.isEmpty() ? device.getAddress() : name;
        } catch (SecurityException e) {
            return device.getAddress();
        }
    }

    private static void closeQuietly(BluetoothSocket btSocket) {
        try {
            if (btSocket != null) {
                btSocket.close();
            }
        } catch (Exception ignored) {
        }
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        return message == null ? e.getClass().getSimpleName() : message;
    }
}
