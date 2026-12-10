package com.example.bluetoothdemo;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.bluetoothdemo.core.InsetsHelper;
import com.example.bluetoothdemo.core.LogEntry;
import com.example.bluetoothdemo.core.LogStore;
import com.example.bluetoothdemo.core.RelayManager;
import com.example.bluetoothdemo.core.RelayState;
import com.example.bluetoothdemo.databinding.ActivitySettingsBinding;
import com.example.bluetoothdemo.ui.DevicePickerSheet;
import com.example.bluetoothdemo.ui.LogAdapter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

public class SettingsActivity extends AppCompatActivity {

    private static final int RECENT_LOG_COUNT = 6;

    private ActivitySettingsBinding binding;
    private RelayManager relay;
    private LogStore logs;
    private LogAdapter logAdapter;

    private final RelayManager.Listener relayListener = new RelayManager.Listener() {

        @Override
        public void onStateChanged(RelayState state) {
            render();
        }
    };

    private final LogStore.Listener logListener = this::renderLogs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        InsetsHelper.applySystemBarPadding(this, binding.getRoot());

        relay = RelayManager.get(this);
        logs = LogStore.get(this);

        logAdapter = new LogAdapter();
        binding.rvRecentLogs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvRecentLogs.setAdapter(logAdapter);

        binding.btnBack.setOnClickListener(v -> finish());

        binding.btnAddPc.setOnClickListener(v ->
                new DevicePickerSheet()
                        .show(getSupportFragmentManager(), "device-picker")
        );

        binding.btnViewAll.setOnClickListener(v ->
                startActivity(new Intent(this, LogsActivity.class))
        );

        binding.rowDelete.setOnClickListener(v -> confirmDelete());

        render();
        renderLogs();
    }

    @Override
    protected void onStart() {
        super.onStart();
        relay.addListener(relayListener);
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
        relay.removeListener(relayListener);
        logs.removeListener(logListener);
        super.onStop();
    }

    private void render() {

        RelayState state = relay.getState();

        String name = relay.getDisplayName();
        if (name == null) {
            name = relay.getSavedName();
        }
        binding.pcName.setText(name == null ? "N/A" : name);

        if (state == RelayState.CONNECTED) {
            binding.statusPill.setText(R.string.status_connected);
            binding.statusPill.setBackgroundResource(R.drawable.bg_pill_connected);
            binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.dot_connected, 0, 0, 0
            );
        } else {
            binding.statusPill.setText(
                    state == RelayState.CONNECTING
                            ? R.string.status_connecting
                            : R.string.status_disconnected
            );
            binding.statusPill.setBackgroundResource(R.drawable.bg_pill_disconnected);
            binding.statusPill.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.dot_off, 0, 0, 0
            );
        }
    }

    private void renderLogs() {

        List<LogEntry> recent = logs.recent(RECENT_LOG_COUNT);

        logAdapter.submit(recent);

        boolean empty = recent.isEmpty();

        binding.emptyLogs.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.rvRecentLogs.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void confirmDelete() {

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Delete PC")
                .setMessage(
                        "Disconnect and remove this PC from Relay?\n"
                                + "The system pairing will be kept."
                )
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, which) -> {
                    relay.forgetPc();
                    render();
                    renderLogs();
                })
                .create();

        dialog.setOnShowListener(d -> {
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                        ContextCompat.getColor(this, R.color.relay_red)
                );
            }
        });

        dialog.show();
    }
}
