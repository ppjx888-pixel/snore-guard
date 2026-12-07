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
    private static final int VERSION = 2;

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
                + "strength INTEGER NOT NULL,"
                + "session_id INTEGER NOT NULL DEFAULT 0,"
                + "clip_path TEXT)");
        db.execSQL("CREATE INDEX idx_events_ts ON events(ts)");
        createSessionsTable(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE events ADD COLUMN session_id INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE events ADD COLUMN clip_path TEXT");
            createSessionsTable(db);
        }
    }

    private void createSessionsTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS sessions ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "start_ts INTEGER NOT NULL,"
                + "end_ts INTEGER NOT NULL DEFAULT 0,"
                + "event_count INTEGER NOT NULL DEFAULT 0,"
                + "snore_count INTEGER NOT NULL DEFAULT 0,"
                + "noise_count INTEGER NOT NULL DEFAULT 0,"
                + "max_dbfs REAL NOT NULL DEFAULT -100,"
                + "clip_count INTEGER NOT NULL DEFAULT 0,"
                + "mode INTEGER NOT NULL DEFAULT 2,"
                + "sensitivity INTEGER NOT NULL DEFAULT 1)");
    }

    public long startSession(long ts, int mode, int sensitivity) {
        ContentValues cv = new ContentValues();
        cv.put("start_ts", ts);
        cv.put("mode", mode);
        cv.put("sensitivity", sensitivity);
        return getWritableDatabase().insert("sessions", null, cv);
    }

    public void finishSession(long sessionId, long endTs, int eventCount, int snoreCount,
                              int noiseCount, float maxDbfs, int clipCount) {
        if (sessionId <= 0) {
            return;
        }
        ContentValues cv = new ContentValues();
        cv.put("end_ts", endTs);
        cv.put("event_count", eventCount);
        cv.put("snore_count", snoreCount);
        cv.put("noise_count", noiseCount);
        cv.put("max_dbfs", maxDbfs);
        cv.put("clip_count", clipCount);
        getWritableDatabase().update("sessions", cv, "_id=?",
                new String[]{String.valueOf(sessionId)});
    }

    public void updateSessionProgress(long sessionId, int eventCount, int snoreCount,
                                      int noiseCount, float maxDbfs, int clipCount) {
        if (sessionId <= 0) {
            return;
        }
        ContentValues cv = new ContentValues();
        cv.put("event_count", eventCount);
        cv.put("snore_count", snoreCount);
        cv.put("noise_count", noiseCount);
        cv.put("max_dbfs", maxDbfs);
        cv.put("clip_count", clipCount);
        getWritableDatabase().update("sessions", cv, "_id=?",
                new String[]{String.valueOf(sessionId)});
    }

    public void insert(long ts, int type, float dbfs, int durationMs, int strength,
                       long sessionId, String clipPath) {
        ContentValues cv = new ContentValues();
        cv.put("ts", ts);
        cv.put("type", type);
        cv.put("dbfs", dbfs);
        cv.put("duration_ms", durationMs);
        cv.put("strength", strength);
        cv.put("session_id", sessionId);
        cv.put("clip_path", clipPath);
        getWritableDatabase().insert("events", null, cv);
    }

    public static class Event {
        public long ts;
        public int type;
        public float dbfs;
        public int durationMs;
        public int strength;
        public long sessionId;
        public String clipPath;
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
                e.sessionId = c.getLong(c.getColumnIndexOrThrow("session_id"));
                int clipIndex = c.getColumnIndexOrThrow("clip_path");
                e.clipPath = c.isNull(clipIndex) ? null : c.getString(clipIndex);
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

    public static class Session {
        public long id;
        public long startTs;
        public long endTs;
        public int eventCount;
        public int snoreCount;
        public int noiseCount;
        public float maxDbfs;
        public int clipCount;
        public int mode;
        public int sensitivity;
    }

    public Session latestSession() {
        Cursor c = getReadableDatabase().query("sessions", null, null, null,
                null, null, "start_ts DESC", "1");
        try {
            if (!c.moveToFirst()) {
                return null;
            }
            Session s = new Session();
            s.id = c.getLong(c.getColumnIndexOrThrow("_id"));
            s.startTs = c.getLong(c.getColumnIndexOrThrow("start_ts"));
            s.endTs = c.getLong(c.getColumnIndexOrThrow("end_ts"));
            s.eventCount = c.getInt(c.getColumnIndexOrThrow("event_count"));
            s.snoreCount = c.getInt(c.getColumnIndexOrThrow("snore_count"));
            s.noiseCount = c.getInt(c.getColumnIndexOrThrow("noise_count"));
            s.maxDbfs = c.getFloat(c.getColumnIndexOrThrow("max_dbfs"));
            s.clipCount = c.getInt(c.getColumnIndexOrThrow("clip_count"));
            s.mode = c.getInt(c.getColumnIndexOrThrow("mode"));
            s.sensitivity = c.getInt(c.getColumnIndexOrThrow("sensitivity"));
            return s;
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
        SQLiteDatabase db = getWritableDatabase();
        db.delete("events", null, null);
        db.delete("sessions", null, null);
    }
}
