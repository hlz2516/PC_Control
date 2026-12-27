package com.example.bluetoothdemo;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.bluetoothdemo.core.InsetsHelper;
import com.example.bluetoothdemo.core.PowerLink;
import com.example.bluetoothdemo.databinding.ActivityPowerTestBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * 台架实验页：手机 → ESP32 → GPIO26 → 继电器。
 * 与主界面的电脑控制互不影响，使用的是独立的 PowerLink 连接。
 */
public class PowerTestActivity extends AppCompatActivity {

    private static final int REQ_PERMISSIONS = 200;
    private static final int MAX_EVENT_LINES = 6;

    private ActivityPowerTestBinding binding;
    private PowerLink power;

    private final List<String> events = new ArrayList<>();
    private boolean autoConnectTried = false;

    private final PowerLink.Listener powerListener = new PowerLink.Listener() {

        @Override
        public void onStateChanged(PowerLink.State state) {
            render();
        }

        @Override
        public void onLine(String line) {
            handleLine(line);
        }

        @Override
        public void onError(String message) {
            Toast.makeText(PowerTestActivity.this, message, Toast.LENGTH_LONG).show();
            addEvent("错误：" + message);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityPowerTestBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        InsetsHelper.applySystemBarPadding(this, binding.getRoot());

        power = PowerLink.get(this);

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnPickPower.setOnClickListener(v -> showDevicePicker());
        binding.rowDisconnect.setOnClickListener(v -> power.disconnect());

        binding.btnRelayOn.setOnClickListener(v -> sendRelay(true));
        binding.btnRelayOff.setOnClickListener(v -> sendRelay(false));

        requestBluetoothPermissions();
    }

    @Override
    protected void onStart() {
        super.onStart();
        power.addListener(powerListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        maybeAutoConnect();
    }

    @Override
    protected void onStop() {
        power.removeListener(powerListener);
        super.onStop();
    }

    // ------------------------------------------------------------ 连接

    private void maybeAutoConnect() {

        if (autoConnectTried || power.getState() != PowerLink.State.IDLE) {
            return;
        }

        if (!hasBluetoothPermission()) {
            return;
        }

        BluetoothDevice saved = power.findBonded(power.getLastAddress());

        if (saved == null) {
            return;
        }

        autoConnectTried = true;
        addEvent("正在连接上次的设备…");
        power.connect(saved);
    }

    private void showDevicePicker() {

        if (!hasBluetoothPermission()) {
            Toast.makeText(this, "缺少蓝牙权限", Toast.LENGTH_SHORT).show();
            requestBluetoothPermissions();
            return;
        }

        List<BluetoothDevice> bonded = power.bondedDevices();

        if (bonded.isEmpty()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("没有已配对的设备")
                    .setMessage("请先在系统蓝牙设置里配对 ESP32（设备名 PC-Power），再回到这里连接。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("打开蓝牙设置", (d, which) ->
                            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    )
                    .show();
            return;
        }

        String[] names = new String[bonded.size()];

        for (int i = 0; i < bonded.size(); i++) {
            BluetoothDevice device = bonded.get(i);
            names[i] = displayName(device) + "\n" + addressOf(device);
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle("选择 ESP32")
                .setItems(names, (dialog, which) -> {
                    addEvent("正在连接 " + names[which] + "…");
                    power.connect(bonded.get(which));
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ------------------------------------------------------------ 命令

    private void sendRelay(boolean on) {

        if (!power.isConnected()) {
            Toast.makeText(this, "请先连接 ESP32", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean sent = power.send(on ? "On" : "Off");

        addEvent((on ? "发送 On" : "发送 Off") + (sent ? "" : "（失败）"));
    }

    private void handleLine(String line) {

        addEvent("ESP32: " + line);

        String key = line.trim().toLowerCase();

        if (key.equals("ack on") || key.equals("state on")) {
            setRelayLabel(true);
        } else if (key.equals("ack off") || key.equals("state off")) {
            setRelayLabel(false);
        }
    }

    // ------------------------------------------------------------ 渲染

    private void render() {

        PowerLink.State state = power.getState();

        String name = power.getDeviceName();
        binding.powerDevice.setText(name == null ? "未选择设备" : name);

        if (state == PowerLink.State.CONNECTED) {
            binding.statusPill.setText(R.string.status_connected);
            binding.statusPill.setBackgroundResource(R.drawable.bg_pill_connected);
            binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.dot_connected, 0, 0, 0
            );
        } else if (state == PowerLink.State.CONNECTING) {
            binding.statusPill.setText(R.string.status_connecting);
            binding.statusPill.setBackgroundResource(R.drawable.bg_pill_disconnected);
            binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.dot_off, 0, 0, 0
            );
        } else {
            binding.statusPill.setText(R.string.status_disconnected);
            binding.statusPill.setBackgroundResource(R.drawable.bg_pill_disconnected);
            binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.dot_off, 0, 0, 0
            );
        }

        boolean connected = state == PowerLink.State.CONNECTED;

        binding.btnRelayOn.setEnabled(connected);
        binding.btnRelayOff.setEnabled(connected);

        binding.btnRelayOn.setAlpha(connected ? 1f : 0.4f);
        binding.btnRelayOff.setAlpha(connected ? 1f : 0.4f);

        if (!connected) {
            binding.tvRelayState.setText("未连接");
            binding.tvRelayState.setTextColor(
                    ContextCompat.getColor(this, R.color.relay_text_secondary)
            );
        }
    }

    private void setRelayLabel(boolean on) {
        binding.tvRelayState.setText(on ? "吸合 (On)" : "释放 (Off)");
        binding.tvRelayState.setTextColor(
                ContextCompat.getColor(this, on ? R.color.relay_lime : R.color.relay_text_secondary)
        );
    }

    private void addEvent(String text) {

        events.add(0, text);

        while (events.size() > MAX_EVENT_LINES) {
            events.remove(events.size() - 1);
        }

        StringBuilder builder = new StringBuilder();

        for (String event : events) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(event);
        }

        binding.tvEvents.setText(builder);
    }

    // ------------------------------------------------------------ 权限

    private boolean hasBluetoothPermission() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }

        return true;
    }

    private void requestBluetoothPermissions() {

        List<String> missing = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            addIfMissing(missing, Manifest.permission.BLUETOOTH_SCAN);
            addIfMissing(missing, Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            addIfMissing(missing, Manifest.permission.ACCESS_FINE_LOCATION);
        }

        if (!missing.isEmpty()) {
            ActivityCompat.requestPermissions(
                    this,
                    missing.toArray(new String[0]),
                    REQ_PERMISSIONS
            );
        } else {
            ensureBluetoothEnabled();
        }
    }

    private void addIfMissing(List<String> target, String permission) {
        if (ContextCompat.checkSelfPermission(this, permission)
                != PackageManager.PERMISSION_GRANTED) {
            target.add(permission);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults) {

        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode != REQ_PERMISSIONS) {
            return;
        }

        boolean granted = grantResults.length > 0;

        for (int result : grantResults) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                granted = false;
            }
        }

        if (granted) {
            ensureBluetoothEnabled();
            maybeAutoConnect();
        } else {
            Toast.makeText(this, "蓝牙权限被拒绝", Toast.LENGTH_LONG).show();
        }
    }

    private void ensureBluetoothEnabled() {

        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();

        if (adapter == null) {
            Toast.makeText(this, "此设备不支持蓝牙", Toast.LENGTH_LONG).show();
            return;
        }

        try {
            if (!adapter.isEnabled()) {
                startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            }
        } catch (SecurityException e) {
            Toast.makeText(this, "缺少蓝牙权限", Toast.LENGTH_LONG).show();
        }
    }

    private String displayName(BluetoothDevice device) {
        try {
            String name = device.getName();
            return name == null || name.isEmpty() ? addressOf(device) : name;
        } catch (SecurityException e) {
            return addressOf(device);
        }
    }

    private String addressOf(BluetoothDevice device) {
        try {
            return device.getAddress();
        } catch (SecurityException e) {
            return "未知地址";
        }
    }
}
