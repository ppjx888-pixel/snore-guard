package com.quietnight.snoreguard.util;

/** 进程内共享的实时状态，Service 写入、UI 轮询读取。 */
public final class Live {

    public static final int EVENT_SNORE = 0;
    public static final int EVENT_NOISE = 1;

    public static volatile boolean running = false;
    public static volatile float dbfs = -100f;
    public static volatile float baseline = -100f;
    public static volatile float lowRatio = 0f;
    public static volatile float peakHz = 0f;
    public static volatile boolean candidate = false;
    public static volatile int alertCount = 0;
    public static volatile long lastAlertTs = 0L;
    public static volatile String lastMessage = "";
    public static volatile String error = "";

    private Live() {
    }

    public static void resetSession() {
        alertCount = 0;
        lastAlertTs = 0L;
        lastMessage = "";
        error = "";
    }
}
