package com.example.ipv4demo.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 全局 IPv4 TCP 控制器：连接 PC 的 12321 端口，PING/PONG 握手验证连通性，
 * 之后按行发送字符串指令。进程级单例。
 */
public final class TcpManager {

    public static final int PORT = 12321;

    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int HANDSHAKE_TIMEOUT_MS = 4000;

    private static final String PREFS = "ipv4_host";
    private static final String KEY_HOST = "host";

    public enum State {
        DISCONNECTED,
        CONNECTING,
        CONNECTED
    }

    @FunctionalInterface
    public interface Listener {
        void onStateChanged(State state);

        /** 服务端推送的确认请求：ASK|id|kind|text，kind 为 confirm 或 enter */
        default void onAsk(int id, String kind, String text) {
        }
    }

    private static TcpManager instance;

    public static synchronized TcpManager get(Context context) {
        if (instance == null) {
            instance = new TcpManager(context.getApplicationContext());
        }
        return instance;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final LogStore logs;
    private final List<Listener> listeners = new ArrayList<>();
    /** 发送指令放到后台单线程，避免主线程网络操作抛 NetworkOnMainThreadException */
    private final ExecutorService sender = Executors.newSingleThreadExecutor();

    private volatile State state = State.DISCONNECTED;
    private volatile Socket socket;
    private volatile OutputStream outputStream;
    private volatile BufferedReader reader;
    private volatile boolean running = false;
    private volatile boolean connecting = false;
    private volatile boolean playing = false;

    private TcpManager(Context context) {
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.logs = LogStore.get(context);
    }

    // ---------------------------------------------------------------- 状态 / 配置

    public State getState() {
        return state;
    }

    public boolean isConnected() {
        return state == State.CONNECTED;
    }

    public boolean isConnecting() {
        return state == State.CONNECTING;
    }

    public boolean isPlaying() {
        return playing;
    }

    public void setPlaying(boolean playing) {
        this.playing = playing;
    }

    public String getHost() {
        return prefs.getString(KEY_HOST, null);
    }

    public void setHost(String host) {
        String normalized = host == null ? null : host.trim();
        prefs.edit().putString(KEY_HOST, normalized).apply();
    }

    /** 简单 IPv4 点分十进制校验 */
    public static boolean isValidIPv4(String ip) {
        if (ip == null) {
            return false;
        }
        String[] parts = ip.trim().split("\\.");
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) {
                return false;
            }
            try {
                int value = Integer.parseInt(part);
                if (value < 0 || value > 255) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void setState(State newState) {
        state = newState;
        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onStateChanged(newState);
            }
        });
    }

    // ---------------------------------------------------------------- 连接

    /** 根据已保存的主机 IP 建立 TCP 连接并做 PING/PONG 握手 */
    public void connect() {

        if (connecting || isConnected()) {
            return;
        }

        final String host = getHost();

        if (host == null || host.isEmpty()) {
            logs.add(LogEntry.Kind.NETWORK, "Connection skipped", "Host IP not set");
            return;
        }

        connecting = true;
        setState(State.CONNECTING);

        new Thread(() -> {

            Socket s = null;

            try {
                s = new Socket();
                s.connect(new InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS);
                s.setSoTimeout(HANDSHAKE_TIMEOUT_MS);

                OutputStream out = s.getOutputStream();
                BufferedReader in = new BufferedReader(new InputStreamReader(
                        s.getInputStream(),
                        StandardCharsets.UTF_8
                ));

                out.write("PING\n".getBytes(StandardCharsets.UTF_8));
                out.flush();

                String response = in.readLine();

                if (!"PONG".equals(response)) {
                    throw new Exception("Handshake failed");
                }

                s.setSoTimeout(0);

                socket = s;
                outputStream = out;
                reader = in;

                running = true;
                connecting = false;

                logs.add(
                        LogEntry.Kind.NETWORK,
                        "TCP connected",
                        host + ":" + PORT
                );

                setState(State.CONNECTED);

                receiveLoop(in);

            } catch (Exception e) {
                connecting = false;

                if (s != null) {
                    try {
                        s.close();
                    } catch (Exception ignored) {
                    }
                }

                logs.add(
                        LogEntry.Kind.NETWORK,
                        "Connection failed",
                        describe(e)
                );

                cleanup();
                setState(State.DISCONNECTED);
            }

        }, "tcp-connect").start();
    }

    private void receiveLoop(BufferedReader current) {

        try {
            String message;

            while (running && (message = current.readLine()) != null) {
                final String received = message;

                if (received.startsWith("ASK|")) {
                    dispatchAsk(received);
                    continue;
                }

                logs.add(
                        LogEntry.Kind.RECEIVED,
                        "PONG".equals(received) ? "Ping reply" : "ACK".equals(received)
                                ? "Command acknowledged"
                                : "Message from PC",
                        received
                );
            }

        } catch (Exception e) {
            if (running) {
                logs.add(
                        LogEntry.Kind.NETWORK,
                        "Connection lost",
                        describe(e)
                );
            }
        } finally {
            if (running) {
                disconnect();
            }
        }
    }

    public void disconnect() {

        boolean wasConnected = state == State.CONNECTED;

        running = false;
        connecting = false;

        cleanup();

        if (wasConnected) {
            logs.add(LogEntry.Kind.NETWORK, "TCP disconnected", "");
        }

        setState(State.DISCONNECTED);
    }

    private void cleanup() {

        Socket current = socket;

        socket = null;
        reader = null;
        outputStream = null;

        if (current != null) {
            try {
                current.close();
            } catch (Exception ignored) {
            }
        }
    }

    // ---------------------------------------------------------------- 命令

    private void dispatchAsk(String message) {
        String[] parts = message.split("\\|", 4);
        if (parts.length < 4) {
            return;
        }
        int id;
        try {
            id = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return;
        }
        final int askId = id;
        final String kind = parts[2];
        final String text = parts[3].replace("\\n", "\n");

        logs.add(LogEntry.Kind.RECEIVED, "Confirmation request", text);

        main.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onAsk(askId, kind, text);
            }
        });
    }

    /** 回复服务端的 ASK 确认请求，value 为 Y / N / 空字符串（Enter） */
    public void sendAnswer(int id, String value, String logTitle) {
        sendCommand("ANSWER|" + id + "|" + value, logTitle);
    }

    /**
     * 发送一条命令（自动补换行）。
     *
     * @param command  left / right / up / down / start / stop / poweroff
     * @param logTitle 日志里显示的名字，如 "Volume up"
     */
    public boolean sendCommand(final String command, final String logTitle) {

        final OutputStream out = outputStream;

        if (state != State.CONNECTED || out == null) {
            return false;
        }

        sender.execute(() -> {
            try {
                out.write((command + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();

                logs.add(
                        LogEntry.Kind.SENT,
                        logTitle,
                        "Sent to " + (getHost() == null ? "PC" : getHost())
                );

            } catch (Exception e) {
                logs.add(LogEntry.Kind.NETWORK, "Send failed", describe(e));
                disconnect();
            }
        });

        return true;
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        return message == null ? e.getClass().getSimpleName() : message;
    }
}
