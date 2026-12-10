package com.example.bluetoothdemo.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.bluetoothdemo.R;
import com.example.bluetoothdemo.core.DeviceInfo;
import com.example.bluetoothdemo.databinding.ItemDeviceBinding;

import java.util.ArrayList;
import java.util.List;

/** 设备选择弹窗里的列表 */
public class DeviceAdapter extends RecyclerView.Adapter<DeviceAdapter.Holder> {

    public interface OnDeviceClick {
        void onDeviceClick(DeviceInfo info);
    }

    private final List<DeviceInfo> items = new ArrayList<>();
    private final OnDeviceClick clickListener;

    public DeviceAdapter(OnDeviceClick clickListener) {
        this.clickListener = clickListener;
    }

    public void submit(List<DeviceInfo> devices) {
        items.clear();
        items.addAll(devices);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemDeviceBinding binding = ItemDeviceBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new Holder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        DeviceInfo info = items.get(position);
        ItemDeviceBinding binding = holder.binding;

        StringBuilder name = new StringBuilder(info.displayName());
        if (info.computer) {
            name.append("   [PC]");
        }
        if (info.paired) {
            name.append("   [PAIRED]");
        }

        binding.tvName.setText(name.toString());
        binding.tvAddress.setText(info.address);
        binding.tvMeta.setText(info.typeLabel() + " · " + info.rssiLabel());

        binding.ivType.setImageResource(
                info.computer ? R.drawable.ic_pc : R.drawable.ic_bluetooth
        );

        binding.getRoot().setOnClickListener(v -> {
            if (clickListener != null) {
                clickListener.onDeviceClick(info);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {

        final ItemDeviceBinding binding;

        Holder(ItemDeviceBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
