package com.example.bluetoothdemo;

import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.bluetoothdemo.core.InsetsHelper;
import com.example.bluetoothdemo.core.LogEntry;
import com.example.bluetoothdemo.core.LogStore;
import com.example.bluetoothdemo.databinding.ActivityLogsBinding;
import com.example.bluetoothdemo.ui.LogAdapter;

import java.util.List;

public class LogsActivity extends AppCompatActivity {

    private ActivityLogsBinding binding;
    private LogStore logs;
    private LogAdapter logAdapter;

    private final LogStore.Listener logListener = this::renderLogs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityLogsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        InsetsHelper.applySystemBarPadding(this, binding.getRoot());

        logs = LogStore.get(this);

        logAdapter = new LogAdapter();
        binding.rvLogs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvLogs.setAdapter(logAdapter);

        binding.btnBack.setOnClickListener(v -> finish());

        renderLogs();
    }

    @Override
    protected void onStart() {
        super.onStart();
        logs.addListener(logListener);
    }

    @Override
    protected void onStop() {
        logs.removeListener(logListener);
        super.onStop();
    }

    private void renderLogs() {

        List<LogEntry> entries = logs.all();

        logAdapter.submit(entries);

        boolean empty = entries.isEmpty();

        binding.emptyLogs.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.rvLogs.setVisibility(empty ? View.GONE : View.VISIBLE);

        binding.logCount.setText(
                entries.size() >= 200
                        ? "Latest 200 entries"
                        : entries.size() + " entries"
        );
    }
}
