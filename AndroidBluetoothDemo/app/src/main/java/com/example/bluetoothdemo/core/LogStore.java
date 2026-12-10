package com.example.bluetoothdemo.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 日志仓库：内存列表 + SharedPreferences 持久化，最多保留 200 条 */
public final class LogStore {

    private static final String PREFS = "relay_logs";
    private static final String KEY = "entries";
    private static final int MAX_ENTRIES = 200;

    public interface Listener {
        void onLogsChanged();
    }

    private static LogStore instance;

    public static synchronized LogStore get(Context context) {
        if (instance == null) {
            instance = new LogStore(context.getApplicationContext());
        }
        return instance;
    }

    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** 最新的在最前面 */
    private final List<LogEntry> entries = new ArrayList<>();
    private final List<Listener> listeners = new ArrayList<>();

    private LogStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        load();
    }

    public synchronized void add(LogEntry.Kind kind, String title, String subtitle) {
        entries.add(0, new LogEntry(kind, title, subtitle, System.currentTimeMillis()));
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(entries.size() - 1);
        }
        save();
        notifyListeners();
    }

    public synchronized List<LogEntry> all() {
        return new ArrayList<>(entries);
    }

    public synchronized List<LogEntry> recent(int count) {
        List<LogEntry> result = new ArrayList<>();
        for (int i = 0; i < entries.size() && i < count; i++) {
            result.add(entries.get(i));
        }
        return result;
    }

    public synchronized boolean isEmpty() {
        return entries.isEmpty();
    }

    public synchronized void clear() {
        entries.clear();
        save();
        notifyListeners();
    }

    public synchronized void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public synchronized void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        Runnable dispatch = () -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onLogsChanged();
            }
        };

        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatch.run();
        } else {
            main.post(dispatch);
        }
    }

    private void load() {
        String raw = prefs.getString(KEY, null);
        if (raw == null) {
            return;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length() && i < MAX_ENTRIES; i++) {
                JSONObject json = array.optJSONObject(i);
                if (json != null) {
                    entries.add(LogEntry.fromJson(json));
                }
            }
        } catch (JSONException ignored) {
        }
    }

    private synchronized void save() {
        JSONArray array = new JSONArray();
        for (LogEntry entry : entries) {
            array.put(entry.toJson());
        }
        prefs.edit().putString(KEY, array.toString()).apply();
    }
}
