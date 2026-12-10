package com.example.bluetoothdemo.core;

import android.app.Activity;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * 边缘到边显示（Edge-to-Edge）适配。
 *
 * targetSdk 35 在 Android 15 上强制 Edge-to-Edge，内容会一直绘制到
 * 状态栏/刘海下面；这里统一让内容避开系统栏与刘海。
 * 同时显式开启 Edge-to-Edge，保证各版本表现一致。
 */
public final class InsetsHelper {

    private InsetsHelper() {
    }

    public static void applySystemBarPadding(Activity activity, View root) {

        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);

        final int baseLeft = root.getPaddingLeft();
        final int baseTop = root.getPaddingTop();
        final int baseRight = root.getPaddingRight();
        final int baseBottom = root.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {

            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()
            );

            v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + bars.bottom
            );

            return insets;
        });
    }
}
