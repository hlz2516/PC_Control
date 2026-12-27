package com.example.ipv4demo;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.ipv4demo.core.InsetsHelper;
import com.example.ipv4demo.core.LogEntry;
import com.example.ipv4demo.core.LogStore;
import com.example.ipv4demo.core.TcpManager;
import com.example.ipv4demo.core.WakeOnLan;
import com.example.ipv4demo.databinding.ActivitySettingsBinding;
import com.example.ipv4demo.ui.HostIpDialog;
import com.example.ipv4demo.ui.LogAdapter;
import com.example.ipv4demo.ui.MacAddressDialog;

import java.util.List;

public class SettingsActivity extends AppCompatActivity {

    private static final int RECENT_LOG_COUNT = 6;

    private ActivitySettingsBinding binding;
    private TcpManager tcp;
    private LogStore logs;
    private LogAdapter logAdapter;

    private final TcpManager.Listener tcpListener = state -> {
        render();
        if (state == TcpManager.State.CONNECTED) {
            Toast.makeText(this, R.string.tcp_connected_toast, Toast.LENGTH_SHORT).show();
        } else if (state == TcpManager.State.DISCONNECTED) {
            Toast.makeText(this, R.string.tcp_failed_toast, Toast.LENGTH_SHORT).show();
        }
    };

    private final LogStore.Listener logListener = this::renderLogs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        InsetsHelper.applySystemBarPadding(this, binding.getRoot());

        tcp = TcpManager.get(this);
        logs = LogStore.get(this);

        logAdapter = new LogAdapter();
        binding.rvRecentLogs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvRecentLogs.setAdapter(logAdapter);

        binding.btnBack.setOnClickListener(v -> finish());

        binding.rowHostIp.setOnClickListener(v ->
                HostIpDialog.show(this, ip -> tcp.connect())
        );

        binding.rowReconnect.setOnClickListener(v -> {
            tcp.disconnect();
            tcp.connect();
        });

        binding.rowMac.setOnClickListener(v ->
                MacAddressDialog.show(this, mac -> render())
        );

        binding.btnViewAll.setOnClickListener(v ->
                startActivity(new Intent(this, LogsActivity.class))
        );

        render();
        renderLogs();
    }

    @Override
    protected void onStart() {
        super.onStart();
        tcp.addListener(tcpListener);
        logs.addListener(logListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        renderLogs();
    }

    @Override
    protected void onStop() {
        tcp.removeListener(tcpListener);
        logs.removeListener(logListener);
        super.onStop();
    }

    private void render() {

        String host = tcp.getHost();
        binding.tvHostIp.setText(host == null ? getString(R.string.not_set) : host);

        if (tcp.isConnected()) {
            binding.statusPill.setText(R.string.status_connected);
            binding.statusPill.setBackgroundResource(R.drawable.bg_pill_connected);
            binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.dot_connected, 0, 0, 0
            );
        } else {
            binding.statusPill.setText(
                    tcp.isConnecting()
                            ? R.string.status_connecting
                            : R.string.status_disconnected
            );
            binding.statusPill.setBackgroundResource(R.drawable.bg_pill_disconnected);
            binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.dot_off, 0, 0, 0
            );
        }

        String mac = WakeOnLan.getMac(this);
        binding.tvMacValue.setText(mac == null ? getString(R.string.not_set) : mac);
    }

    private void renderLogs() {

        List<LogEntry> recent = logs.recent(RECENT_LOG_COUNT);

        logAdapter.submit(recent);

        boolean empty = recent.isEmpty();

        binding.emptyLogs.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.rvRecentLogs.setVisibility(empty ? View.GONE : View.VISIBLE);
    }
}
