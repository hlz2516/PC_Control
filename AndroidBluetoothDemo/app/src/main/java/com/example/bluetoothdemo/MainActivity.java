package com.example.bluetoothdemo;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.bluetoothdemo.core.InsetsHelper;
import com.example.bluetoothdemo.core.RelayManager;
import com.example.bluetoothdemo.core.RelayState;
import com.example.bluetoothdemo.core.WakeOnLan;
import com.example.bluetoothdemo.databinding.ActivityMainBinding;
import com.example.bluetoothdemo.ui.DevicePickerSheet;
import com.example.bluetoothdemo.ui.MacAddressDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_PERMISSIONS = 100;
    private static final int REQ_ENABLE_BT = 101;

    private ActivityMainBinding binding;
    private RelayManager relay;
    private boolean powerTabSelected = false;

    private final RelayManager.Listener relayListener = new RelayManager.Listener() {

        @Override
        public void onStateChanged(RelayState state) {
            render();
        }

        @Override
        public void onAsk(int id, String kind, String text) {
            showAskDialog(id, kind, text);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        InsetsHelper.applySystemBarPadding(this, binding.getRoot());

        relay = RelayManager.get(this);

        binding.btnSettings.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class))
        );

        binding.btnSwitch.setOnClickListener(v -> showDevicePicker());

        binding.btnUp.setOnClickListener(v -> send("up", getString(R.string.log_volume_up)));
        binding.btnDown.setOnClickListener(v -> send("down", getString(R.string.log_volume_down)));
        binding.btnLeft.setOnClickListener(v -> send("left", getString(R.string.log_previous)));
        binding.btnRight.setOnClickListener(v -> send("right", getString(R.string.log_next)));
        binding.btnPlay.setOnClickListener(v -> togglePlayback());

        binding.controlCard.setOnClickListener(v -> toastNotConnected());

        binding.tabMedia.setOnClickListener(v -> selectTab(false));
        binding.tabPower.setOnClickListener(v -> selectTab(true));

        binding.btnPowerOn.setOnClickListener(v -> onPowerOn());
        binding.btnPowerOff.setOnClickListener(v -> onPowerOff());

        requestBluetoothPermissions();
    }

    @Override
    protected void onStart() {
        super.onStart();
        relay.addListener(relayListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        selectTab(powerTabSelected);
    }

    @Override
    protected void onStop() {
        relay.removeListener(relayListener);
        super.onStop();
    }

    // ------------------------------------------------------------ 界面渲染

    private void render() {

        RelayState state = relay.getState();
        boolean connected = state == RelayState.CONNECTED;

        if (connected) {
            applyPill(
                    getString(R.string.status_connected),
                    R.drawable.bg_pill_connected,
                    R.drawable.dot_connected
            );
            String name = relay.getDisplayName();
            binding.deviceName.setText(name == null ? "N/A" : name);
        } else if (state == RelayState.CONNECTING) {
            applyPill(
                    getString(R.string.status_connecting),
                    R.drawable.bg_pill_disconnected,
                    R.drawable.dot_off
            );
            String name = relay.getDisplayName();
            binding.deviceName.setText(name == null ? "N/A" : name);
        } else {
            applyPill(
                    getString(R.string.status_disconnected),
                    R.drawable.bg_pill_disconnected,
                    R.drawable.dot_off
            );
            binding.deviceName.setText("N/A");
        }

        binding.controlCard.setAlpha(connected ? 1f : 0.45f);
        setControlsEnabled(connected);

        updatePlayButton();
    }

    private void applyPill(String text, int backgroundRes, int dotRes) {
        binding.statusPill.setText(text);
        binding.statusPill.setBackgroundResource(backgroundRes);
        binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                dotRes, 0, 0, 0
        );
    }

    private void setControlsEnabled(boolean enabled) {
        binding.btnUp.setEnabled(enabled);
        binding.btnDown.setEnabled(enabled);
        binding.btnLeft.setEnabled(enabled);
        binding.btnRight.setEnabled(enabled);
        binding.btnPlay.setEnabled(enabled);
    }

    private void updatePlayButton() {

        boolean playing = relay.isPlaying();

        binding.btnPlay.setIconResource(
                playing ? R.drawable.ic_stop : R.drawable.ic_play
        );

        binding.btnPlay.setIconTint(ColorStateList.valueOf(
                ContextCompat.getColor(
                        this,
                        playing ? R.color.relay_red : R.color.relay_on_lime
                )
        ));
    }

    // ------------------------------------------------------------ 动作

    private void send(String command, String logTitle) {

        if (!relay.isConnected()) {
            toastNotConnected();
            return;
        }

        if (!relay.sendCommand(command, logTitle)) {
            toastNotConnected();
        }
    }

    private void togglePlayback() {

        if (!relay.isConnected()) {
            toastNotConnected();
            return;
        }

        boolean playing = relay.isPlaying();

        String command = playing ? "stop" : "start";
        String title = playing
                ? getString(R.string.log_stop)
                : getString(R.string.log_start);

        if (relay.sendCommand(command, title)) {
            relay.setPlaying(!playing);
            updatePlayButton();
        }
    }

    // ------------------------------------------------------------ 分页 / 电源

    private void selectTab(boolean power) {

        powerTabSelected = power;

        binding.pageMedia.setVisibility(power ? View.GONE : View.VISIBLE);
        binding.pagePower.setVisibility(power ? View.VISIBLE : View.GONE);

        binding.tabMedia.setBackgroundResource(power ? 0 : R.drawable.bg_tab_selected);
        binding.tabPower.setBackgroundResource(power ? R.drawable.bg_tab_selected : 0);

        binding.tabMedia.setTextColor(ContextCompat.getColor(
                this, power ? R.color.relay_text_secondary : R.color.relay_on_lime
        ));
        binding.tabPower.setTextColor(ContextCompat.getColor(
                this, power ? R.color.relay_on_lime : R.color.relay_text_secondary
        ));

        binding.tabMedia.setSelected(!power);
        binding.tabPower.setSelected(power);
    }

    private void onPowerOn() {

        String mac = WakeOnLan.getMac(this);

        if (mac == null) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("需要设置网卡 MAC 地址")
                    .setMessage("开机需要通过 Wi-Fi 广播 WoL 魔法数据包，"
                            + "请先设置目标 PC 的网卡 MAC 地址。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("去设置", (d, which) ->
                            MacAddressDialog.show(this, this::confirmPowerOn)
                    )
                    .show();
            return;
        }

        confirmPowerOn(mac);
    }

    private void confirmPowerOn(String mac) {

        new MaterialAlertDialogBuilder(this)
                .setTitle("确认开机？")
                .setMessage("将向网卡 " + mac + " 发送 WoL 魔法数据包。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开机", (d, which) -> sendWakeOnLan(mac))
                .show();
    }

    private void onPowerOff() {

        if (!relay.isConnected()) {
            toastNotConnected();
            return;
        }

        String name = relay.getDisplayName();

        new MaterialAlertDialogBuilder(this)
                .setTitle("确认关机？")
                .setMessage("将向 " + (name == null ? "PC" : name) + " 发送关机指令。")
                .setNegativeButton("取消", null)
                .setPositiveButton("关机", (d, which) -> {
                    if (relay.sendCommand("poweroff", "Shut down PC")) {
                        Toast.makeText(this, "已发送关机指令", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void sendWakeOnLan(String mac) {
        binding.btnPowerOn.setEnabled(false);

        Context appContext = getApplicationContext();

        new Thread(() -> {
            boolean success = true;
            String error = null;

            try {
                WakeOnLan.send(appContext, mac);
            } catch (Exception e) {
                success = false;
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }

            final boolean ok = success;
            final String message = error;

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                binding.btnPowerOn.setEnabled(true);
                Toast.makeText(
                        this,
                        ok ? "WoL 魔法数据包已发送" : "WoL 发送失败：" + message,
                        Toast.LENGTH_SHORT
                ).show();
            });
        }, "wol-send").start();
    }

    private void showDevicePicker() {
        new DevicePickerSheet()
                .show(getSupportFragmentManager(), "device-picker");
    }

    private void showAskDialog(int id, String kind, String text) {

        if (isFinishing() || isDestroyed()) {
            return;
        }

        boolean confirm = "confirm".equals(kind);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(confirm
                        ? getString(R.string.ask_title_confirm)
                        : getString(R.string.ask_title_notice))
                .setMessage(text)
                .setCancelable(false);

        if (confirm) {
            builder.setNegativeButton(R.string.ask_cancel, (d, which) ->
                    relay.sendAnswer(id, "N", getString(R.string.log_answer_no)));
            builder.setPositiveButton(R.string.ask_confirm, (d, which) ->
                    relay.sendAnswer(id, "Y", getString(R.string.log_answer_yes)));
        } else {
            builder.setPositiveButton(R.string.ask_ok, (d, which) ->
                    relay.sendAnswer(id, "", getString(R.string.log_answer_ok)));
        }

        builder.show();
    }

    private void toastNotConnected() {
        Toast.makeText(this, R.string.not_connected, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ 权限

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
        } else {
            Toast.makeText(
                    this,
                    "Bluetooth permission denied",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void ensureBluetoothEnabled() {

        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();

        if (adapter == null) {
            Toast.makeText(this, "Bluetooth not supported", Toast.LENGTH_LONG).show();
            return;
        }

        try {
            if (!adapter.isEnabled()) {
                startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            }
        } catch (SecurityException e) {
            Toast.makeText(
                    this,
                    "Missing Bluetooth permission",
                    Toast.LENGTH_LONG
            ).show();
        }
    }
}
