package com.example.ipv4demo;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.ipv4demo.core.TcpManager;

/**
 * 监听整个 App 的前后台切换：
 * 进入后台时主动断开 TCP；回到前台且已设置主机 IP 时重新连接握手。
 */
public class RelayApp extends Application {

    private int startedActivities = 0;

    @Override
    public void onCreate() {
        super.onCreate();

        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
                if (startedActivities == 0) {
                    TcpManager tcp = TcpManager.get(RelayApp.this);
                    if (!tcp.isConnected() && !tcp.isConnecting() && tcp.getHost() != null) {
                        tcp.connect();
                    }
                }
                startedActivities++;
            }

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {
                startedActivities = Math.max(0, startedActivities - 1);
                if (startedActivities == 0) {
                    TcpManager.get(RelayApp.this).disconnect();
                }
            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {
            }
        });
    }
}
