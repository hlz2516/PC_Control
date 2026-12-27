package com.example.ipv4demo;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.ipv4demo.core.InsetsHelper;
import com.example.ipv4demo.core.TcpManager;
import com.example.ipv4demo.core.WakeOnLan;
import com.example.ipv4demo.databinding.ActivityMainBinding;
import com.example.ipv4demo.ui.MacAddressDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private TcpManager tcp;
    private boolean powerTabSelected = false;

    private final TcpManager.Listener tcpListener = new TcpManager.Listener() {
        @Override
        public void onStateChanged(TcpManager.State state) {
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

        tcp = TcpManager.get(this);

        binding.btnSettings.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class))
        );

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

        render();
    }

    @Override
    protected void onStart() {
        super.onStart();
        tcp.addListener(tcpListener);
        // Handshake (PING/PONG) is performed whenever the host IP is set
        if (!tcp.isConnected() && !tcp.isConnecting() && tcp.getHost() != null) {
            tcp.connect();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onStop() {
        tcp.removeListener(tcpListener);
        super.onStop();
    }


    private void render() {

        TcpManager.State state = tcp.getState();
        boolean connected = state == TcpManager.State.CONNECTED;

        if (connected) {
            applyPill(
                    getString(R.string.status_connected),
                    R.drawable.bg_pill_connected,
                    R.drawable.dot_connected
            );
        } else if (state == TcpManager.State.CONNECTING) {
            applyPill(
                    getString(R.string.status_connecting),
                    R.drawable.bg_pill_disconnected,
                    R.drawable.dot_off
            );
        } else {
            applyPill(
                    getString(R.string.status_disconnected),
                    R.drawable.bg_pill_disconnected,
                    R.drawable.dot_off
            );
        }

        String host = tcp.getHost();
        binding.deviceName.setText(host == null ? "N/A" : host);

        binding.controlCard.setAlpha(connected ? 1f : 0.45f);
        setControlsEnabled(connected);

        binding.btnPowerOff.setEnabled(connected);
        binding.btnPowerOff.setAlpha(connected ? 1f : 0.45f);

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

        boolean playing = tcp.isConnected() && tcp.isPlaying();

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


    private void send(String command, String logTitle) {

        if (!tcp.isConnected()) {
            toastNotConnected();
            return;
        }

        if (!tcp.sendCommand(command, logTitle)) {
            toastNotConnected();
        }
    }

    private void togglePlayback() {

        if (!tcp.isConnected()) {
            toastNotConnected();
            return;
        }

        boolean playing = tcp.isPlaying();

        String command = playing ? "stop" : "start";
        String title = playing
                ? getString(R.string.log_stop)
                : getString(R.string.log_start);

        if (tcp.sendCommand(command, title)) {
            tcp.setPlaying(!playing);
            updatePlayButton();
        }
    }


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
                    .setTitle("NIC MAC address required")
                    .setMessage("Power on sends a WoL magic packet over Wi-Fi. " 
                            + "Please set the target PC NIC MAC address first.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Set", (d, which) ->
                            MacAddressDialog.show(this, this::confirmPowerOn)
                    )
                    .show();
            return;
        }

        confirmPowerOn(mac);
    }

    private void confirmPowerOn(String mac) {

        new MaterialAlertDialogBuilder(this)
                .setTitle("Confirm power on?")
                .setMessage("A WoL magic packet will be sent to " + mac + ".")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Set", (d, which) -> sendWakeOnLan(mac))
                .show();
    }

    private void onPowerOff() {

        if (!tcp.isConnected()) {
            toastNotConnected();
            return;
        }

        String host = tcp.getHost();

        new MaterialAlertDialogBuilder(this)
                .setTitle("Confirm power on?")
                .setMessage("Power off will be sent to " + (host == null ? "PC" : host) + ".")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Set", (d, which) -> {
                    if (tcp.sendCommand("poweroff", "Shut down PC")) {
                        Toast.makeText(this, "Power off sent", Toast.LENGTH_SHORT).show();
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
                        ok ? "WoL magic packet sent" : "WoL failed: " + message,
                        Toast.LENGTH_SHORT
                ).show();
            });
        }, "wol-send").start();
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
                    tcp.sendAnswer(id, "N", getString(R.string.log_answer_no)));
            builder.setPositiveButton(R.string.ask_confirm, (d, which) ->
                    tcp.sendAnswer(id, "Y", getString(R.string.log_answer_yes)));
        } else {
            builder.setPositiveButton(R.string.ask_ok, (d, which) ->
                    tcp.sendAnswer(id, "", getString(R.string.log_answer_ok)));
        }

        builder.show();
    }

    private void toastNotConnected() {
        Toast.makeText(this, R.string.not_connected, Toast.LENGTH_SHORT).show();
    }
}
