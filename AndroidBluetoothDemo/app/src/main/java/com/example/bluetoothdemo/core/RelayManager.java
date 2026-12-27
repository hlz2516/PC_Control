package com.example.bluetoothdemo.core;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 全局蓝牙控制器：扫描、配对、连接、PING/PONG 握手、发送命令。
 * 进程级单例，Activities 与底部弹窗共用同一份连接状态。
 */
public final class RelayManager {

    private static final UUID SPP_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private static final int HANDSHAKE_TIMEOUT_MS = 5000;
    private static final int PAIR_TIMEOUT_MS = 30000;

    private static final String PREFS = "relay_pc";
    private static final String KEY_NAME = "name";
    private static final String KEY_ADDRESS = "address";

    /** 供 UI 监听的回调，全部有默认空实现，按需覆盖 */
    public interface Listener {
        default void onStateChanged(RelayState state) {
        }

        default void onDevicesChanged(List<DeviceInfo> devices) {
        }

        default void onDiscoveryFinished() {
        }

        default void onPairingFailed(String reason) {
        }

        /** 服务端推送的确认请求：ASK|id|kind|text，kind 为 confirm 或 enter */
        default void onAsk(int id, String kind, String text) {
        }
    }

    private static RelayManager instance;

    public static synchronized RelayManager get(Context context) {
        if (instance == null) {
            instance = new RelayManager(context.getApplicationContext());
        }
        return instance;
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final LogStore logs;

    private final BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
    private final List<Listener> listeners = new ArrayList<>();
    private final Map<String, DeviceInfo> discovered = new LinkedHashMap<>();

    private volatile RelayState state = RelayState.DISCONNECTED;
    private volatile BluetoothSocket socket;
    private volatile OutputStream outputStream;
    private volatile BufferedReader reader;
    private volatile boolean running = false;
    private volatile boolean connecting = false;
    private volatile boolean playing = false;

    private String currentName;
    private String pendingBondAddress;
    private Runnable pairTimeoutTask;
    private BroadcastReceiver receiver;

    private RelayManager(Context context) {
        this.context = context;
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.logs = LogStore.get(context);
    }

    // ---------------------------------------------------------------- 状态

    public RelayState getState() {
        return state;
    }

    public boolean isConnected() {
        return state == RelayState.CONNECTED;
    }

    public boolean isConnecting() {
        return state == RelayState.CONNECTING;
    }

    public boolean isPlaying() {
        return playing;
    }

    public void setPlaying(boolean playing) {
        this.playing = playing;
    }

    /** 已连接设备名 → 上次保存的设备名 → null */
    public String getDisplayName() {
        if (state == RelayState.CONNECTED && currentName != null) {
            return currentName;
        }
        return prefs.getString(KEY_NAME, null);
    }

    public String getSavedName() {
        return prefs.getString(KEY_NAME, null);
    }

    public String getSavedAddress() {
        return prefs.getString(KEY_ADDRESS, null);
    }

    public boolean isBluetoothReady() {
        try {
            return adapter != null && adapter.isEnabled();
        } catch (SecurityException e) {
            return false;
        }
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void setState(RelayState newState) {
        state = newState;
        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onStateChanged(newState);
            }
        });
    }

    // ---------------------------------------------------------------- 扫描

    public List<DeviceInfo> getDiscoveredDevices() {
        List<DeviceInfo> list = new ArrayList<>(discovered.values());
        Collections.sort(list, DeviceInfo.ORDER);
        return list;
    }

    public void startDiscovery() {
        ensureReceiver();

        if (adapter == null) {
            notifyDiscoveryFinished();
            return;
        }

        try {
            if (!adapter.isEnabled()) {
                notifyDiscoveryFinished();
                return;
            }

            loadBondedDevices();
            adapter.cancelDiscovery();
            adapter.startDiscovery();

        } catch (SecurityException e) {
            notifyDiscoveryFinished();
        }
    }

    public void stopDiscovery() {
        try {
            if (adapter != null) {
                adapter.cancelDiscovery();
            }
        } catch (SecurityException ignored) {
        }
    }

    private void loadBondedDevices() {

        try {
            for (BluetoothDevice device : adapter.getBondedDevices()) {
                mergeDevice(device, Short.MIN_VALUE);
            }
        } catch (SecurityException ignored) {
        }

        notifyDevices();
    }

    private void mergeDevice(BluetoothDevice device, short rssi) {

        try {
            String address = device.getAddress();

            DeviceInfo info = discovered.get(address);

            if (info == null) {
                info = new DeviceInfo(address, device);
                discovered.put(address, info);
            }

            String name = device.getName();
            if (name != null && !name.isEmpty()) {
                info.name = name;
            }

            if (rssi != Short.MIN_VALUE) {
                info.rssi = rssi;
            }

            BluetoothClass btClass = device.getBluetoothClass();

            if (btClass != null) {
                info.majorClass = btClass.getMajorDeviceClass();
            }

            info.computer =
                    info.majorClass == BluetoothClass.Device.Major.COMPUTER;

            info.paired =
                    device.getBondState() == BluetoothDevice.BOND_BONDED;

        } catch (SecurityException ignored) {
        }
    }

    private void notifyDevices() {
        final List<DeviceInfo> snapshot = getDiscoveredDevices();
        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onDevicesChanged(snapshot);
            }
        });
    }

    private void notifyDiscoveryFinished() {
        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onDiscoveryFinished();
            }
        });
    }

    private void notifyPairingFailed(String reason) {
        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onPairingFailed(reason);
            }
        });
    }

    // ---------------------------------------------------------------- 广播

    private void ensureReceiver() {

        if (receiver != null) {
            return;
        }

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);

        receiver = new BroadcastReceiver() {

            @Override
            public void onReceive(Context ctx, Intent intent) {

                String action = intent.getAction();

                if (BluetoothDevice.ACTION_FOUND.equals(action)) {

                    BluetoothDevice device = getDevice(intent);

                    if (device != null) {
                        short rssi = intent.getShortExtra(
                                BluetoothDevice.EXTRA_RSSI,
                                Short.MIN_VALUE
                        );
                        mergeDevice(device, rssi);
                        notifyDevices();
                    }
                    return;
                }

                if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                    handleBondState(getDevice(intent));
                    return;
                }

                if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                    notifyDiscoveryFinished();
                }
            }
        };

        ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
        );
    }

    private void handleBondState(BluetoothDevice device) {

        if (device == null) {
            return;
        }

        try {
            int bondState = device.getBondState();

            if (bondState == BluetoothDevice.BOND_BONDED) {
                cancelPairTimeout();
                pendingBondAddress = null;
                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "Pairing completed",
                        nameOf(device)
                );
                mergeDevice(device, Short.MIN_VALUE);
                notifyDevices();
                connect(device);

            } else if (bondState == BluetoothDevice.BOND_NONE
                    && device.getAddress().equals(pendingBondAddress)) {

                cancelPairTimeout();
                pendingBondAddress = null;
                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "Pairing failed or cancelled",
                        nameOf(device)
                );
                notifyPairingFailed("Pairing cancelled");
            }

        } catch (SecurityException ignored) {
        }
    }

    // ---------------------------------------------------------------- 配对 / 连接

    public void pairOrConnect(DeviceInfo info) {

        if (info == null) {
            return;
        }

        if (info.device != null) {
            pairOrConnect(info.device);
            return;
        }

        try {
            pairOrConnect(adapter.getRemoteDevice(info.address));
        } catch (Exception e) {
            notifyPairingFailed("Invalid address");
        }
    }

    public void pairOrConnect(BluetoothDevice device) {

        if (device == null || adapter == null) {
            return;
        }

        if (isConnected() || connecting) {
            return;
        }

        try {
            adapter.cancelDiscovery();

            if (device.getBondState() == BluetoothDevice.BOND_BONDED) {
                connect(device);
                return;
            }

            boolean started = device.createBond();

            if (!started) {
                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "Pairing failed to start",
                        nameOf(device)
                );
                notifyPairingFailed("Could not start pairing");
                return;
            }

            pendingBondAddress = device.getAddress();

            pairTimeoutTask = () -> {
                pendingBondAddress = null;
                notifyPairingFailed("Pairing timed out");
            };

            main.postDelayed(pairTimeoutTask, PAIR_TIMEOUT_MS);

        } catch (SecurityException e) {
            notifyPairingFailed("Bluetooth permission denied");
        }
    }

    private void cancelPairTimeout() {
        if (pairTimeoutTask != null) {
            main.removeCallbacks(pairTimeoutTask);
            pairTimeoutTask = null;
        }
    }

    public void connect(BluetoothDevice device) {

        if (device == null || connecting) {
            return;
        }

        if (isConnected()) {
            disconnect();
        }

        connecting = true;
        setState(RelayState.CONNECTING);

        new Thread(() -> {

            boolean handshakeOk = false;

            try {
                BluetoothSocket btSocket =
                        device.createRfcommSocketToServiceRecord(SPP_UUID);

                socket = btSocket;

                btSocket.connect();

                outputStream = btSocket.getOutputStream();

                BufferedReader btReader = new BufferedReader(
                        new InputStreamReader(
                                btSocket.getInputStream(),
                                StandardCharsets.UTF_8
                        )
                );

                reader = btReader;

                logs.add(
                        LogEntry.Kind.RECEIVED,
                        "Connection request",
                        "Received from " + nameOf(device)
                );

                handshakeOk = performHandshake(
                        btSocket,
                        btReader
                );

                if (!handshakeOk) {
                    throw new Exception("Handshake failed");
                }

                currentName = nameOf(device);
                savePc(currentName, device.getAddress());

                running = true;
                connecting = false;

                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "Bluetooth connected",
                        currentName
                );

                setState(RelayState.CONNECTED);

                receiveLoop(btReader);

            } catch (Exception e) {
                connecting = false;

                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "Connection failed",
                        describe(e)
                );

                cleanup();
                setState(RelayState.DISCONNECTED);
            }

        }).start();
    }

    /** 发送 PING 并等待 PONG，带 5 秒看门狗 */
    private boolean performHandshake(
            BluetoothSocket btSocket,
            BufferedReader btReader) throws Exception {

        AtomicBoolean done = new AtomicBoolean(false);

        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(HANDSHAKE_TIMEOUT_MS);
                if (!done.get()) {
                    closeQuietly(btSocket);
                }
            } catch (InterruptedException ignored) {
            }
        });

        watchdog.setDaemon(true);
        watchdog.start();

        try {
            outputStream.write("PING\n".getBytes(StandardCharsets.UTF_8));
            outputStream.flush();

            String response = btReader.readLine();

            if (!"PONG".equals(response)) {
                done.set(true);
                return false;
            }

            done.set(true);
            return true;

        } finally {
            watchdog.interrupt();
        }
    }

    private void receiveLoop(BufferedReader current) {

        try {
            String message;

            while (running && (message = current.readLine()) != null) {

                final String received = message;

                if (received.startsWith("ASK|")) {
                    dispatchAsk(received);
                    continue;
                }

                logs.add(
                        LogEntry.Kind.RECEIVED,
                        "ACK".equals(received) ? "Command acknowledged" : "Message from PC",
                        received
                );
            }

        } catch (Exception e) {
            if (running) {
                logs.add(
                        LogEntry.Kind.BLUETOOTH,
                        "Connection lost",
                        describe(e)
                );
            }
        } finally {
            if (running) {
                disconnect();
            }
        }
    }

    public void disconnect() {

        boolean wasConnected = state == RelayState.CONNECTED;

        running = false;
        connecting = false;

        String name = currentName;

        cleanup();

        if (wasConnected) {
            logs.add(
                    LogEntry.Kind.BLUETOOTH,
                    "Bluetooth disconnected",
                    name == null ? "" : name
            );
        }

        setState(RelayState.DISCONNECTED);
    }

    private void cleanup() {

        BluetoothSocket current = socket;

        socket = null;
        reader = null;
        outputStream = null;

        if (current != null) {
            closeQuietly(current);
        }
    }

    private static void closeQuietly(BluetoothSocket btSocket) {
        try {
            btSocket.close();
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- 命令

    private void dispatchAsk(String message) {

        String[] parts = message.split("\\|", 4);
        if (parts.length < 4) {
            return;
        }

        int id;
        try {
            id = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return;
        }

        final int askId = id;
        final String kind = parts[2];
        final String text = parts[3].replace("\\n", "\n");

        logs.add(LogEntry.Kind.RECEIVED, "Confirmation request", text);

        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onAsk(askId, kind, text);
            }
        });
    }

    /** 回复服务端的 ASK 确认请求，value 为 Y / N / 空字符串（Enter） */
    public void sendAnswer(int id, String value, String logTitle) {
        sendCommand("ANSWER|" + id + "|" + value, logTitle);
    }

    /**
     * 发送一条命令（自动补换行）。
     *
     * @param command  left / right / up / down / start / stop
     * @param logTitle 日志里显示的名字，如 "Volume up"
     */
    public boolean sendCommand(String command, String logTitle) {

        OutputStream out = outputStream;

        if (state != RelayState.CONNECTED || out == null) {
            return false;
        }

        try {
            out.write((command + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();

            logs.add(
                    LogEntry.Kind.SENT,
                    logTitle,
                    "Sent to " + (currentName == null ? "PC" : currentName)
            );

            return true;

        } catch (Exception e) {
            logs.add(
                    LogEntry.Kind.BLUETOOTH,
                    "Send failed",
                    describe(e)
            );
            disconnect();
            return false;
        }
    }

    // ---------------------------------------------------------------- 保存的 PC

    private void savePc(String name, String address) {
        prefs.edit()
                .putString(KEY_NAME, name)
                .putString(KEY_ADDRESS, address)
                .apply();
    }

    /** Delete PC：只断开并清掉本地记录，不动系统配对 */
    public void forgetPc() {

        String name = getDisplayName();

        disconnect();

        prefs.edit().clear().apply();

        if (name != null) {
            logs.add(
                    LogEntry.Kind.BLUETOOTH,
                    "PC removed",
                    name
            );
        }
    }

    // ---------------------------------------------------------------- 工具

    private String nameOf(BluetoothDevice device) {
        try {
            String name = device.getName();
            return name == null || name.isEmpty()
                    ? device.getAddress()
                    : name;
        } catch (SecurityException e) {
            return device.getAddress();
        }
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        return message == null ? e.getClass().getSimpleName() : message;
    }

    @SuppressWarnings("deprecation")
    private static BluetoothDevice getDevice(Intent intent) {
        return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
    }
}
