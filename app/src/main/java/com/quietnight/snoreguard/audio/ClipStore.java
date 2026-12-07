package com.quietnight.snoreguard.audio;

import android.content.Context;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;

/** 应用私有目录中的短录音管理，不申请外部存储权限。 */
public final class ClipStore {

    private static final long MAX_BYTES = 200L * 1024 * 1024;

    private ClipStore() {
    }

    public static File newClip(Context context, long timestamp, String type) {
        File dir = directory(context);
        prune(dir);
        return new File(dir, "event_" + timestamp + "_" + type + ".wav");
    }

    public static void deleteAll(Context context) {
        File[] files = directory(context).listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    public static int count(Context context) {
        File[] files = directory(context).listFiles();
        return files == null ? 0 : files.length;
    }

    private static File directory(Context context) {
        File dir = new File(context.getFilesDir(), "event_clips");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private static void prune(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            return;
        }
        long total = 0L;
        for (File file : files) {
            if (file.isFile()) {
                total += file.length();
            }
        }
        if (total <= MAX_BYTES) {
            return;
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (File file : files) {
            if (total <= MAX_BYTES) {
                break;
            }
            long size = file.length();
            if (file.isFile() && file.delete()) {
                total -= size;
            }
        }
    }
}
