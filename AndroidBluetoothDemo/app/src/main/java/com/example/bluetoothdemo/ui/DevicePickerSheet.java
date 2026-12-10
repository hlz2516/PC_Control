package com.example.bluetoothdemo.ui;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.bluetoothdemo.R;
import com.example.bluetoothdemo.core.DeviceInfo;
import com.example.bluetoothdemo.core.RelayManager;
import com.example.bluetoothdemo.core.RelayState;
import com.example.bluetoothdemo.databinding.SheetDevicesBinding;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.List;

/**
 * 选择 PC 的底部弹窗：打开即列出已配对设备并自动扫描，
 * 点击未配对设备会走系统配对流程，配对成功后再连接。
 */
public class DevicePickerSheet extends DialogFragment {

    private SheetDevicesBinding binding;
    private DeviceAdapter adapter;
    private RelayManager relay;

    private final List<DeviceInfo> allDevices = new ArrayList<>();

    private boolean onlyPc = true;
    private boolean scanning = false;
    private String pendingMessage = null;

    private final RelayManager.Listener relayListener = new RelayManager.Listener() {

        @Override
        public void onDevicesChanged(List<DeviceInfo> devices) {
            allDevices.clear();
            allDevices.addAll(devices);
            render();
        }

        @Override
        public void onDiscoveryFinished() {
            scanning = false;
            render();
        }

        @Override
        public void onStateChanged(RelayState state) {
            if (state == RelayState.CONNECTED && isAdded()) {
                Toast.makeText(requireContext(), "Connected", Toast.LENGTH_SHORT).show();
                dismissAllowingStateLoss();
            }
        }

        @Override
        public void onPairingFailed(String reason) {
            if (!isAdded()) {
                return;
            }
            Toast.makeText(requireContext(), reason, Toast.LENGTH_SHORT).show();
            startScan();
        }
    };

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        return new BottomSheetDialog(requireContext());
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = SheetDevicesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        relay = RelayManager.get(requireContext());

        adapter = new DeviceAdapter(this::onDeviceTapped);

        binding.rvDevices.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvDevices.setAdapter(adapter);

        binding.switchOnlyPc.setChecked(onlyPc);
        binding.switchOnlyPc.setOnCheckedChangeListener((button, checked) -> {
            onlyPc = checked;
            render();
        });

        binding.btnRescan.setOnClickListener(v -> startScan());

        relay.addListener(relayListener);
        startScan();
    }

    private void startScan() {
        scanning = true;
        pendingMessage = null;
        binding.tvScanStatus.setText(R.string.scanning);
        allDevices.clear();
        render();
        relay.startDiscovery();
    }

    private void onDeviceTapped(DeviceInfo info) {

        if (relay.isConnected() || relay.isConnecting()) {
            Toast.makeText(requireContext(), "Already connecting", Toast.LENGTH_SHORT).show();
            return;
        }

        scanning = false;
        pendingMessage = getString(
                info.paired ? R.string.connecting : R.string.pairing,
                info.displayName()
        );
        binding.tvScanStatus.setText(pendingMessage);

        relay.pairOrConnect(info);
    }

    private void render() {

        if (binding == null) {
            return;
        }

        List<DeviceInfo> visible = new ArrayList<>();

        for (DeviceInfo info : allDevices) {
            if (!onlyPc || info.computer || info.paired) {
                visible.add(info);
            }
        }

        adapter.submit(visible);

        binding.tvEmpty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
        binding.rvDevices.setVisibility(visible.isEmpty() ? View.GONE : View.VISIBLE);

        if (pendingMessage != null) {
            binding.tvScanStatus.setText(pendingMessage);
        } else if (scanning) {
            binding.tvScanStatus.setText(getString(R.string.scanning_count, visible.size()));
        } else {
            binding.tvScanStatus.setText(getString(R.string.scan_finished, visible.size()));
        }
    }

    @Override
    public void onDestroyView() {
        if (relay != null) {
            relay.removeListener(relayListener);
            relay.stopDiscovery();
        }
        binding = null;
        super.onDestroyView();
    }
}
