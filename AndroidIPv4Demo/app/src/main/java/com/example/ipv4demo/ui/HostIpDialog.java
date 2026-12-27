package com.example.ipv4demo.ui;

import android.app.Activity;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.appcompat.app.AlertDialog;

import com.example.ipv4demo.core.TcpManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** 输入并保存 PC 主机 IPv4 地址的弹窗 */
public final class HostIpDialog {

    public interface Callback {
        void onSaved(String ip);
    }

    private HostIpDialog() {
    }

    public static void show(Activity activity, Callback callback) {

        int gap = Math.round(20 * activity.getResources().getDisplayMetrics().density);

        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        input.setHint("192.168.1.100");
        input.setText(TcpManager.get(activity).getHost());

        FrameLayout container = new FrameLayout(activity);
        container.setPadding(gap, 0, gap, 0);
        container.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("主机 IP 地址")
                .setMessage("设置后会立即测试 TCP 连接到 PC（端口 " + TcpManager.PORT + "）。")
                .setView(container)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String ip = input.getText().toString().trim();
                    if (!TcpManager.isValidIPv4(ip)) {
                        input.setError("IP 格式不正确，例如 192.168.1.100");
                        return;
                    }
                    TcpManager.get(activity).disconnect();
                    TcpManager.get(activity).setHost(ip);
                    dialog.dismiss();
                    callback.onSaved(ip);
                }));

        dialog.show();
    }
}
