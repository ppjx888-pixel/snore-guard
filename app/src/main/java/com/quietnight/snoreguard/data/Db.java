package com.quietnight.snoreguard.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** 极简本地事件库：只存时间、类型、响度、持续时长、强度。 */
public class Db extends SQLiteOpenHelper {

    private static final String NAME = "snore_events.db";
    private static final int VERSION = 1;

    public Db(Context ctx) {
        super(ctx.getApplicationContext(), NAME, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE events ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "ts INTEGER NOT NULL,"
                + "type INTEGER NOT NULL,"
                + "dbfs REAL NOT NULL,"
                + "duration_ms INTEGER NOT NULL,"
                + "strength INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX idx_events_ts ON events(ts)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS events");
        onCreate(db);
    }

    public void insert(long ts, int type, float dbfs, int durationMs, int strength) {
        ContentValues cv = new ContentValues();
        cv.put("ts", ts);
        cv.put("type", type);
        cv.put("dbfs", dbfs);
        cv.put("duration_ms", durationMs);
        cv.put("strength", strength);
        getWritableDatabase().insert("events", null, cv);
    }

    public static class Event {
        public long ts;
        public int type;
        public float dbfs;
        public int durationMs;
        public int strength;
    }

    public List<Event> recent(int limit) {
        List<Event> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("events", null, null, null,
                null, null, "ts DESC", String.valueOf(limit));
        try {
            while (c.moveToNext()) {
                Event e = new Event();
                e.ts = c.getLong(c.getColumnIndexOrThrow("ts"));
                e.type = c.getInt(c.getColumnIndexOrThrow("type"));
                e.dbfs = c.getFloat(c.getColumnIndexOrThrow("dbfs"));
                e.durationMs = c.getInt(c.getColumnIndexOrThrow("duration_ms"));
                e.strength = c.getInt(c.getColumnIndexOrThrow("strength"));
                out.add(e);
            }
        } finally {
            c.close();
        }
        return out;
    }

    public int countSince(long since) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM events WHERE ts >= ?", new String[]{String.valueOf(since)});
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    /** 平均持续时间之和，用于统计"被打扰的时长"。 */
    public long totalDurationSince(long since) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT SUM(duration_ms) FROM events WHERE ts >= ?", new String[]{String.valueOf(since)});
        try {
            return c.moveToFirst() ? c.getLong(0) : 0L;
        } finally {
            c.close();
        }
    }

    public void deleteAll() {
        getWritableDatabase().delete("events", null, null);
    }
}
