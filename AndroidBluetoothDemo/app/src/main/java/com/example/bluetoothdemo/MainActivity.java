package com.example.bluetoothdemo;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.bluetoothdemo.core.InsetsHelper;
import com.example.bluetoothdemo.core.RelayManager;
import com.example.bluetoothdemo.core.RelayState;
import com.example.bluetoothdemo.databinding.ActivityMainBinding;
import com.example.bluetoothdemo.ui.DevicePickerSheet;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_PERMISSIONS = 100;
    private static final int REQ_ENABLE_BT = 101;

    private ActivityMainBinding binding;
    private RelayManager relay;

    private final RelayManager.Listener relayListener = new RelayManager.Listener() {

        @Override
        public void onStateChanged(RelayState state) {
            render();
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

    private void showDevicePicker() {
        new DevicePickerSheet()
                .show(getSupportFragmentManager(), "device-picker");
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
