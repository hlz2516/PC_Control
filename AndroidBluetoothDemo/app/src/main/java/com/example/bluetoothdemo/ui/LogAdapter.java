package com.example.bluetoothdemo.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.bluetoothdemo.R;
import com.example.bluetoothdemo.core.LogEntry;
import com.example.bluetoothdemo.databinding.ItemLogBinding;
import com.example.bluetoothdemo.databinding.ItemLogHeaderBinding;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 日志列表：按日期分组，组标题 + 条目交替 */
public class LogAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_ENTRY = 1;

    private static final SimpleDateFormat TIME_FORMAT =
            new SimpleDateFormat("HH:mm:ss", Locale.US);
    private static final SimpleDateFormat DATE_FORMAT =
            new SimpleDateFormat("yyyy-MM-dd", Locale.US);

    private final List<Object> rows = new ArrayList<>();

    public void submit(List<LogEntry> entries) {

        rows.clear();

        String lastLabel = null;

        for (LogEntry entry : entries) {
            String label = dateLabel(entry.time);
            if (!label.equals(lastLabel)) {
                rows.add(label);
                lastLabel = label;
            }
            rows.add(entry);
        }

        notifyDataSetChanged();
    }

    private static String dateLabel(long time) {

        Calendar today = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(time);

        if (sameDay(today, target)) {
            return "TODAY";
        }

        today.add(Calendar.DAY_OF_YEAR, -1);

        if (sameDay(today, target)) {
            return "YESTERDAY";
        }

        return DATE_FORMAT.format(new Date(time));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position) instanceof String ? TYPE_HEADER : TYPE_ENTRY;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderHolder(
                    ItemLogHeaderBinding.inflate(inflater, parent, false)
            );
        }
        return new EntryHolder(
                ItemLogBinding.inflate(inflater, parent, false)
        );
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {

        Object row = rows.get(position);

        if (holder instanceof HeaderHolder) {
            ((HeaderHolder) holder).binding.tvHeader.setText((String) row);
            return;
        }

        LogEntry entry = (LogEntry) row;
        ItemLogBinding binding = ((EntryHolder) holder).binding;

        binding.tvTitle.setText(entry.title);
        binding.tvSubtitle.setText(entry.subtitle);
        binding.tvTime.setText(TIME_FORMAT.format(new Date(entry.time)));

        switch (entry.kind) {
            case SENT:
                binding.ivIcon.setImageResource(R.drawable.ic_log_sent);
                binding.ivIcon.setImageTintList(
                        binding.getRoot().getContext()
                                .getColorStateList(R.color.relay_lime)
                );
                break;
            case RECEIVED:
                binding.ivIcon.setImageResource(R.drawable.ic_log_received);
                binding.ivIcon.setImageTintList(
                        binding.getRoot().getContext()
                                .getColorStateList(R.color.relay_text_secondary)
                );
                break;
            case BLUETOOTH:
            default:
                binding.ivIcon.setImageResource(R.drawable.ic_bluetooth);
                binding.ivIcon.setImageTintList(
                        binding.getRoot().getContext()
                                .getColorStateList(R.color.relay_lime)
                );
                break;
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static final class HeaderHolder extends RecyclerView.ViewHolder {
        final ItemLogHeaderBinding binding;

        HeaderHolder(ItemLogHeaderBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    static final class EntryHolder extends RecyclerView.ViewHolder {
        final ItemLogBinding binding;

        EntryHolder(ItemLogBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
