package com.example.bluetoothdemo.core;

import org.json.JSONException;
import org.json.JSONObject;

/** 一条日志记录 */
public final class LogEntry {

    public enum Kind {
        /** 手机发往 PC */
        SENT,
        /** PC 发往手机 */
        RECEIVED,
        /** 蓝牙层的配对/连接事件 */
        BLUETOOTH
    }

    public final Kind kind;
    public final String title;
    public final String subtitle;
    public final long time;

    public LogEntry(Kind kind, String title, String subtitle, long time) {
        this.kind = kind;
        this.title = title;
        this.subtitle = subtitle;
        this.time = time;
    }

    JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("k", kind.name());
            json.put("t", title);
            json.put("s", subtitle);
            json.put("d", time);
        } catch (JSONException ignored) {
        }
        return json;
    }

    static LogEntry fromJson(JSONObject json) {
        Kind kind;
        try {
            kind = Kind.valueOf(json.optString("k", Kind.BLUETOOTH.name()));
        } catch (IllegalArgumentException e) {
            kind = Kind.BLUETOOTH;
        }
        return new LogEntry(
                kind,
                json.optString("t", ""),
                json.optString("s", ""),
                json.optLong("d", 0L)
        );
    }
}
