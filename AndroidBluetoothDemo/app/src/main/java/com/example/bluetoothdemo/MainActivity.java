package com.example.bluetoothdemo;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {

    private static final int REQUEST_PERMISSIONS = 100;
    private static final int REQUEST_ENABLE_BT = 101;

    // 必须与 Windows 端使用完全相同的 SPP UUID
    private static final UUID SPP_UUID =
            UUID.fromString(
                    "00001101-0000-1000-8000-00805F9B34FB"
            );

    private static final int HANDSHAKE_TIMEOUT_MS = 5000;

    /**
     * 可选：直接写死 PC 的蓝牙 MAC，界面上会出现 "CONNECT PC" 按钮，
     * 一键配对/连接，不必在扫描列表里找。留空字符串则隐藏该按钮。
     * 查询 PC 的蓝牙地址：PowerShell 执行
     * Get-NetAdapter | ? InterfaceDescription -match 'Bluetooth' | % MacAddress
     */
    private static final String TARGET_PC_ADDRESS =
            "28:D0:43:E1:07:0D";

    private BluetoothAdapter bluetoothAdapter;
    private volatile BluetoothSocket socket;
    private volatile OutputStream outputStream;
    private volatile BufferedReader reader;

    private LinearLayout deviceLayout;
    private TextView statusText;
    private TextView logText;
    private Button sendButton;
    private Button scanButton;
    private Button filterButton;
    private Button pcButton;

    private volatile boolean connected = false;
    private volatile boolean running = false;
    private volatile boolean connecting = false;

    /** 是否只显示电脑类 / 已配对设备；默认开启，避免一屏几十个耳机、手环 */
    private boolean onlyComputers = true;

    /** 扫描结果，按 MAC 去重 */
    private final Map<String, DeviceEntry> foundDevices =
            new LinkedHashMap<>();

    /** 排序：电脑类 > 已配对 > 信号强 > 地址 */
    private static final Comparator<DeviceEntry> DEVICE_ORDER =
            (a, b) -> {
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

    private static final class DeviceEntry {

        final String address;
        String name;
        int majorClass;
        int rssi = Integer.MIN_VALUE;
        boolean computer;
        boolean paired;

        DeviceEntry(String address) {
            this.address = address;
        }
    }

    private final BroadcastReceiver receiver =
            new BroadcastReceiver() {

                @Override
                public void onReceive(Context context, Intent intent) {

                    String action = intent.getAction();

                    if (BluetoothDevice.ACTION_FOUND.equals(action)) {

                        BluetoothDevice device = getDevice(intent);

                        if (device != null) {
                            short rssi = intent.getShortExtra(
                                    BluetoothDevice.EXTRA_RSSI,
                                    Short.MIN_VALUE
                            );
                            addDevice(device, rssi);
                        }
                        return;
                    }

                    if (BluetoothDevice.ACTION_BOND_STATE_CHANGED
                            .equals(action)) {

                        BluetoothDevice device = getDevice(intent);

                        if (device == null) {
                            return;
                        }

                        int state = device.getBondState();

                        if (state == BluetoothDevice.BOND_BONDED) {
                            markPaired(device);
                            log("Pairing successful: " + safeName(device));
                            connectDevice(device);
                        } else if (state == BluetoothDevice.BOND_NONE) {
                            log("Pairing failed or cancelled.");
                        }
                        return;
                    }

                    if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED
                            .equals(action)) {

                        log("Discovery finished. Tap a device to connect.");
                        scanButton.setEnabled(true);
                    }
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        createUI();

        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();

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
        root.setPadding(48, 48, 48, 48);

        statusText = new TextView(this);
        statusText.setText("Status: Disconnected");
        statusText.setTextSize(18);
        root.addView(statusText);

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);

        scanButton = new Button(this);
        scanButton.setText("SCAN DEVICES");
        buttonRow.addView(
                scanButton,
                new LinearLayout.LayoutParams(0, -2, 1)
        );

        filterButton = new Button(this);
        filterButton.setText("ONLY PC: ON");
        buttonRow.addView(
                filterButton,
                new LinearLayout.LayoutParams(0, -2, 1)
        );

        root.addView(buttonRow);

        pcButton = new Button(this);
        pcButton.setText("CONNECT PC " + TARGET_PC_ADDRESS);
        if (TARGET_PC_ADDRESS.isEmpty()) {
            pcButton.setVisibility(View.GONE);
        }
        root.addView(pcButton);

        TextView hint = new TextView(this);
        hint.setText("电脑类设备排在最前，dBm 越接近 0 信号越强（离得越近）。");
        hint.setTextSize(11);
        root.addView(hint);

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
        filterButton.setOnClickListener(v -> toggleFilter());
        pcButton.setOnClickListener(v -> connectTargetPc());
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

        } else {

            boolean locationGranted =
                    checkSelfPermission(
                            Manifest.permission.ACCESS_FINE_LOCATION)
                            == PackageManager.PERMISSION_GRANTED;

            if (!locationGranted) {
                requestPermissions(
                        new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION
                        },
                        REQUEST_PERMISSIONS
                );
            } else {
                checkBluetooth();
            }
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

        if (requestCode != REQUEST_PERMISSIONS) {
            return;
        }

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

    private void checkBluetooth() {

        if (bluetoothAdapter == null) {
            return;
        }

        try {
            if (!bluetoothAdapter.isEnabled()) {

                Intent intent =
                        new Intent(
                                BluetoothAdapter.ACTION_REQUEST_ENABLE
                        );

                startActivityForResult(intent, REQUEST_ENABLE_BT);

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

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_ENABLE_BT) {

            if (resultCode == RESULT_OK) {
                log("Bluetooth enabled.");
                loadPairedDevices();
            } else {
                log("Bluetooth is disabled.");
            }
        }
    }

    private void toggleFilter() {

        onlyComputers = !onlyComputers;

        filterButton.setText(onlyComputers
                ? "ONLY PC: ON"
                : "ONLY PC: OFF");

        renderDeviceList();
    }

    private void connectTargetPc() {

        if (TARGET_PC_ADDRESS.isEmpty()) {
            return;
        }

        if (bluetoothAdapter == null) {
            log("Bluetooth is not supported!");
            return;
        }

        try {
            BluetoothDevice device =
                    bluetoothAdapter.getRemoteDevice(TARGET_PC_ADDRESS);

            log("Target PC: " + safeName(device));
            pairOrConnect(device);

        } catch (Exception e) {
            log("Invalid PC address: " + describe(e));
        }
    }

    private void clearDeviceList() {
        foundDevices.clear();
        deviceLayout.removeAllViews();
    }

    private void loadPairedDevices() {

        try {
            Set<BluetoothDevice> devices =
                    bluetoothAdapter.getBondedDevices();

            clearDeviceList();

            for (BluetoothDevice device : devices) {
                addDevice(device, Short.MIN_VALUE);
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

            loadPairedDevices();

            scanButton.setEnabled(false);

            bluetoothAdapter.cancelDiscovery();

            boolean started = bluetoothAdapter.startDiscovery();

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

    private void addDevice(BluetoothDevice device, short rssi) {

        runOnUiThread(() -> {

            try {
                String address = device.getAddress();

                DeviceEntry entry = foundDevices.get(address);

                if (entry == null) {
                    entry = new DeviceEntry(address);
                    foundDevices.put(address, entry);
                }

                String name = device.getName();

                if (name != null && !name.isEmpty()) {
                    entry.name = name;
                }

                if (rssi != Short.MIN_VALUE) {
                    entry.rssi = rssi;
                }

                entry.majorClass = getMajorClass(device);
                entry.computer = entry.majorClass
                        == BluetoothClass.Device.Major.COMPUTER;
                entry.paired = device.getBondState()
                        == BluetoothDevice.BOND_BONDED;

                renderDeviceList();

            } catch (SecurityException e) {
                log("Permission error reading device.");
            }
        });
    }

    private void markPaired(BluetoothDevice device) {

        runOnUiThread(() -> {

            try {
                DeviceEntry entry =
                        foundDevices.get(device.getAddress());

                if (entry != null) {
                    entry.paired = true;
                    renderDeviceList();
                }
            } catch (SecurityException ignored) {
            }
        });
    }

    private void renderDeviceList() {

        List<DeviceEntry> visible = new ArrayList<>();

        for (DeviceEntry entry : foundDevices.values()) {
            if (!onlyComputers || entry.computer || entry.paired) {
                visible.add(entry);
            }
        }

        Collections.sort(visible, DEVICE_ORDER);

        deviceLayout.removeAllViews();

        if (visible.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(onlyComputers
                    ? "No computer found. Tap \"ONLY PC\" to show all devices."
                    : "No device found. Tap SCAN DEVICES.");
            empty.setTextSize(14);
            empty.setPadding(12, 24, 12, 24);
            deviceLayout.addView(empty);
            return;
        }

        for (DeviceEntry entry : visible) {
            deviceLayout.addView(createDeviceView(entry));
        }
    }

    private View createDeviceView(DeviceEntry entry) {

        TextView item = new TextView(this);

        StringBuilder text = new StringBuilder();

        text.append(entry.name == null ? "Unknown Device" : entry.name);

        if (entry.computer) {
            text.append("   [PC]");
        }
        if (entry.paired) {
            text.append("   [PAIRED]");
        }

        text.append('\n').append(entry.address);

        text.append('\n')
                .append(majorClassLabel(entry.majorClass))
                .append("  ")
                .append(rssiLabel(entry.rssi));

        item.setText(text.toString());
        item.setTextSize(15);
        item.setPadding(12, 16, 12, 16);

        item.setOnClickListener(v -> connectEntry(entry));

        return item;
    }

    private void connectEntry(DeviceEntry entry) {

        try {
            BluetoothDevice device =
                    bluetoothAdapter.getRemoteDevice(entry.address);

            pairOrConnect(device);

        } catch (Exception e) {
            log("Cannot open device: " + describe(e));
        }
    }

    private void pairOrConnect(BluetoothDevice device) {

        try {
            bluetoothAdapter.cancelDiscovery();

            if (device.getBondState() == BluetoothDevice.BOND_BONDED) {

                log("Device already paired.");
                connectDevice(device);

            } else {

                if (connecting) {
                    log("Connection already in progress.");
                    return;
                }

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

        if (connecting || connected) {
            return;
        }

        connecting = true;

        sendButton.setEnabled(false);
        statusText.setText("Status: Connecting...");

        new Thread(() -> {

            try {
                bluetoothAdapter.cancelDiscovery();

                socket = device.createRfcommSocketToServiceRecord(
                        SPP_UUID
                );

                final BluetoothSocket btSocket = socket;

                log("Connecting to "
                        + safeName(device)
                        + " (" + device.getAddress() + ")");

                btSocket.connect();

                outputStream = btSocket.getOutputStream();

                final BufferedReader btReader = new BufferedReader(
                        new InputStreamReader(
                                btSocket.getInputStream(),
                                StandardCharsets.UTF_8
                        )
                );

                reader = btReader;

                // Android 的 BluetoothSocket 没有 setSoTimeout，
                // 用看门狗线程在握手超时后关闭 Socket，让 readLine 抛异常退出。
                final AtomicBoolean handshakeDone =
                        new AtomicBoolean(false);

                Thread watchdog = startHandshakeWatchdog(
                        btSocket,
                        handshakeDone
                );

                try {
                    sendMessage("PING");
                    log("Sent: PING");

                    String response = btReader.readLine();

                    if (!"PONG".equals(response)) {
                        throw new Exception(
                                "Invalid handshake response: "
                                        + response
                        );
                    }

                    handshakeDone.set(true);

                } finally {
                    watchdog.interrupt();
                }

                connected = true;
                running = true;

                runOnUiThread(() -> {
                    statusText.setText("Status: Connected / READY");
                    sendButton.setEnabled(true);
                });

                log("Handshake successful: PONG");

                connecting = false;

                receiveLoop();

            } catch (Exception e) {
                log("Connection failed: " + describe(e));
                disconnect();

            } finally {
                connecting = false;
            }

        }).start();
    }

    /**
     * 握手看门狗：超过 {@link #HANDSHAKE_TIMEOUT_MS} 仍未完成握手就关闭 Socket，
     * 避免 UI 一直停在 Connecting。
     */
    private Thread startHandshakeWatchdog(
            BluetoothSocket btSocket,
            AtomicBoolean handshakeDone) {

        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(HANDSHAKE_TIMEOUT_MS);

                if (!handshakeDone.get() && !connected) {
                    closeQuietly(btSocket);
                }

            } catch (InterruptedException ignored) {
                // 握手已结束，正常退出
            }
        });

        watchdog.setDaemon(true);
        watchdog.start();

        return watchdog;
    }

    private void closeQuietly(BluetoothSocket btSocket) {
        try {
            btSocket.close();
        } catch (Exception ignored) {
        }
    }

    private synchronized void sendMessage(String message)
            throws Exception {

        if (outputStream == null
                || (!connected && !"PING".equals(message))) {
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
                log("Send failed: " + describe(e));
                disconnect();

            } finally {
                runOnUiThread(() -> sendButton.setEnabled(connected));
            }

        }).start();
    }

    private void receiveLoop() {

        BufferedReader current = reader;

        if (current == null) {
            return;
        }

        try {
            String message;

            while (running && (message = current.readLine()) != null) {

                log("Received from PC: " + message);

                if ("ACK".equals(message)) {
                    log("PC received command successfully.");
                }
            }

        } catch (Exception e) {

            if (running) {
                log("Receive error: " + describe(e));
            }

        } finally {
            disconnect();
        }
    }

    private void disconnect() {

        connected = false;
        running = false;
        connecting = false;

        BluetoothSocket current = socket;
        socket = null;
        reader = null;
        outputStream = null;

        if (current != null) {
            closeQuietly(current);
        }

        runOnUiThread(() -> {
            statusText.setText("Status: Disconnected");
            sendButton.setEnabled(false);
        });
    }

    private void log(String message) {

        runOnUiThread(() -> logText.append(message + "\n"));
    }

    private int getMajorClass(BluetoothDevice device) {

        BluetoothClass btClass = device.getBluetoothClass();

        return btClass == null
                ? BluetoothClass.Device.Major.UNCATEGORIZED
                : btClass.getMajorDeviceClass();
    }

    private static String majorClassLabel(int majorClass) {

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

    private static String rssiLabel(int rssi) {

        if (rssi == Integer.MIN_VALUE) {
            return "RSSI n/a";
        }

        return rssi + " dBm";
    }

    @SuppressWarnings("deprecation")
    private BluetoothDevice getDevice(Intent intent) {

        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(
                    BluetoothDevice.EXTRA_DEVICE,
                    BluetoothDevice.class
            );
        }

        return intent.getParcelableExtra(
                BluetoothDevice.EXTRA_DEVICE
        );
    }

    private String safeName(BluetoothDevice device) {

        try {
            String name = device.getName();
            return name == null ? device.getAddress() : name;
        } catch (SecurityException e) {
            return "unknown";
        }
    }

    private String describe(Exception e) {

        String message = e.getMessage();
        return message == null
                ? e.getClass().getSimpleName()
                : message;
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
