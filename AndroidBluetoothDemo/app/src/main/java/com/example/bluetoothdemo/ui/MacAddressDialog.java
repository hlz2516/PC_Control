package com.example.bluetoothdemo.ui;

import android.app.Activity;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.appcompat.app.AlertDialog;

import com.example.bluetoothdemo.core.WakeOnLan;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** 输入并保存 PC 网卡 MAC 地址的弹窗 */
public final class MacAddressDialog {

    public interface Callback {
        void onSaved(String mac);
    }

    private MacAddressDialog() {
    }

    public static void show(Activity activity, Callback callback) {

        int gap = Math.round(20 * activity.getResources().getDisplayMetrics().density);

        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        input.setSingleLine(true);
        input.setHint("24-6A-0E-73-4E-34");
        input.setText(WakeOnLan.getMac(activity));

        FrameLayout container = new FrameLayout(activity);
        container.setPadding(gap, 0, gap, 0);
        container.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("网卡 MAC 地址")
                .setMessage("开机时需要用它构造 WoL 魔法数据包。")
                .setView(container)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String normalized = WakeOnLan.normalizeMac(
                            input.getText().toString()
                    );
                    if (normalized == null) {
                        input.setError("MAC 格式不正确，例如 24-6A-0E-73-4E-34");
                        return;
                    }
                    WakeOnLan.setMac(activity, normalized);
                    dialog.dismiss();
                    callback.onSaved(normalized);
                }));

        dialog.show();
    }
}
