package com.quietnight.snoreguard.audio;

import com.quietnight.snoreguard.data.Prefs;

/**
 * 鼾声 / 噪音判定核心。
 *
 * 每 100ms 处理一帧 8kHz 单声道 PCM：
 *  1) 时域 RMS → dBFS（相对满刻度，负值）
 *  2) 先按响度筛选，仅对可能触发的帧执行 Hann 窗 + 1024 点 FFT
 *  3) 过零率 ZCR → 区分鼾声（低频周期性）与说话/摩擦/电视声（高频宽带）
 *  4) 与自适应底噪基线比较，连续 3 帧（300ms）满足才判定，触发后进入冷却期
 *
 * 判定为"鼾声"的三个条件：响度明显高于底噪、能量集中在低频、过零率低。
 */
public class SnoreDetector {

    public static final int SAMPLE_RATE = 8000;
    /** 每帧样本数 = 100ms */
    public static final int FRAME = 800;
    private static final int FFT_N = 1024;
    private static final float BIN_HZ = (float) SAMPLE_RATE / FFT_N; // 7.8125

    private static final int LOW_BIN_FROM = 5;    // ~39Hz
    private static final int LOW_BIN_TO = 38;     // ~297Hz 低频能量统计范围
    private static final int PEAK_BIN_TO = 48;    // ~375Hz 主频搜索上限
    private static final int HIGH_BIN_TO = 448;   // ~3.5kHz

    /** 判定结果回调 */
    public interface Listener {
        void onFrame(Frame f);
    }

    public static class Frame {
        public float dbfs;
        public float baselineDb;
        public float excessDb;
        public float lowRatio;
        public float zcr;
        public float peakHz;
        public boolean snoreCandidate;
        public boolean noiseHit;
        /** 本帧应当触发提醒（已过冷却判断） */
        public boolean trigger;
        /** 0 = 未触发, 1 = 鼾声, 2 = 噪音 */
        public int triggerType;
        public int strength;
        public int durationMs;
    }

    private final Prefs prefs;
    private final double[] re = new double[FFT_N];
    private final double[] im = new double[FFT_N];
    private final double[] window = new double[FRAME];

    private float baseline;
    private boolean baselineLearned;

    private int candidateRun;      // 连续候选帧数
    private int noiseRun;          // 连续噪音帧数
    private int frameIndex;
    private long cooldownUntil;

    public SnoreDetector(Prefs prefs) {
        this.prefs = prefs;
        for (int i = 0; i < FRAME; i++) {
            window[i] = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (FRAME - 1));
        }
        this.baseline = prefs.baselineDb();
        this.baselineLearned = baseline > -95f;
        if (!baselineLearned) {
            baseline = -80f;
        }
    }

    public void resetBaseline() {
        baselineLearned = false;
        baseline = -80f;
    }

    /**
     * 处理一帧。
     *
     * @param pcm   长度必须 >= FRAME
     * @param count 实际有效样本数
     * @param now   当前时间戳（ms）
     */
    public Frame process(short[] pcm, int count, long now) {
        frameIndex++;
        Frame f = new Frame();

        int n = Math.min(count, FRAME);

        // ---------- 1. RMS / dBFS ----------
        double sumSq = 0;
        int crossings = 0;
        int prev = 0;
        for (int i = 0; i < n; i++) {
            int v = pcm[i];
            sumSq += (double) v * v;
            if (i > 0 && ((v >= 0) != (prev >= 0))) {
                crossings++;
            }
            prev = v;
        }
        double rms = Math.sqrt(sumSq / Math.max(1, n));
        float dbfs = (float) (20.0 * Math.log10(Math.max(rms, 1e-6) / 32768.0));
        f.dbfs = dbfs;
        f.zcr = (float) crossings / Math.max(1, n);

        // ---------- 2. 自适应底噪与节能预筛选 ----------
        if (!baselineLearned) {
            baseline = dbfs;
            baselineLearned = true;
        } else if (dbfs < baseline) {
            baseline += (dbfs - baseline) * 0.20f;   // 快速下探
        } else {
            baseline += (dbfs - baseline) * 0.002f;  // 缓慢上浮，避免把持续噪音当底噪
        }
        baseline = Math.max(-95f, Math.min(-15f, baseline));
        f.baselineDb = baseline;
        f.excessDb = dbfs - baseline;

        if (frameIndex % 300 == 0) {
            prefs.setBaselineDb(baseline);
        }

        float excessThr = prefs.excessThreshold();
        int snoreConfirmFrames = Math.max(3, prefs.snoreConfirmMs() / 100);
        int noiseConfirmFrames = Math.max(3, prefs.noiseConfirmMs() / 100);
        int mode = prefs.mode();
        boolean snoreEnabled = mode != Prefs.MODE_NOISE;
        boolean noiseEnabled = mode != Prefs.MODE_SNORE;
        float triggerFloor = snoreEnabled && noiseEnabled
                ? Math.min(excessThr, prefs.noiseThreshold())
                : (snoreEnabled ? excessThr : prefs.noiseThreshold());

        // 安静帧无需做 FFT，这是整夜耗电最大的一项。
        if (f.excessDb < triggerFloor - 1.5f) {
            candidateRun = 0;
            noiseRun = 0;
            f.snoreCandidate = false;
            f.noiseHit = false;
            return f;
        }

        // ---------- 3. 频谱 ----------
        int copy = Math.min(n, FFT_N);
        for (int i = 0; i < FFT_N; i++) {
            if (i < copy) {
                re[i] = pcm[i] * (i < FRAME ? window[i] : 0.0);
                im[i] = 0;
            } else {
                re[i] = 0;
                im[i] = 0;
            }
        }
        Fft.transform(re, im);

        double lowE = 0, highE = 0;
        double bestMag = -1;
        int bestBin = 0;
        for (int b = 1; b < FFT_N / 2; b++) {
            double mag = re[b] * re[b] + im[b] * im[b];
            if (b >= LOW_BIN_FROM && b <= PEAK_BIN_TO && mag > bestMag) {
                bestMag = mag;
                bestBin = b;
            }
            if (b >= LOW_BIN_FROM && b <= LOW_BIN_TO) {
                lowE += mag;
            }
            if (b <= HIGH_BIN_TO) {
                highE += mag;
            }
        }
        f.lowRatio = highE > 0 ? (float) (lowE / highE) : 0f;
        // 数值噪声可能让"主频"落在毫无能量的 bin 上，加个相对门限
        f.peakHz = (bestMag > highE * 1e-4) ? bestBin * BIN_HZ : 0f;

        // ---------- 4. 判定 ----------
        boolean loud = f.excessDb >= excessThr;
        boolean lowFreq = f.lowRatio >= 0.50f && f.peakHz >= 35f && f.peakHz <= 380f;
        boolean lowZcr = f.zcr <= 0.18f;

        boolean snoreCandidate = loud && lowFreq && lowZcr;
        f.snoreCandidate = snoreCandidate && snoreEnabled;

        if (f.snoreCandidate) {
            candidateRun++;
        } else {
            candidateRun = 0;
        }

        // 噪音模式：只认响度，不要求低频
        f.noiseHit = noiseEnabled && f.excessDb >= prefs.noiseThreshold();
        if (f.noiseHit) {
            noiseRun++;
        } else {
            noiseRun = 0;
        }

        long cooldownMs = prefs.cooldownSec() * 1000L;
        boolean ready = now >= cooldownUntil;

        if (snoreEnabled && candidateRun >= snoreConfirmFrames && ready) {
            f.trigger = true;
            f.triggerType = 1;
            f.durationMs = candidateRun * 100;
            f.strength = candidateRun >= snoreConfirmFrames + 7 ? 3
                    : (candidateRun >= snoreConfirmFrames + 3 ? 2 : 1);
            cooldownUntil = now + cooldownMs;
            candidateRun = 0;
            noiseRun = 0;
        } else if (!snoreEnabled && noiseEnabled && noiseRun >= noiseConfirmFrames && ready) {
            f.trigger = true;
            f.triggerType = 2;
            f.durationMs = noiseRun * 100;
            f.strength = f.excessDb >= excessThr + 12 ? 3 : 2;
            cooldownUntil = now + cooldownMs;
            noiseRun = 0;
        } else if (snoreEnabled && noiseEnabled && !f.snoreCandidate
                && noiseRun >= noiseConfirmFrames && ready) {
            // 又响又不是鼾声（比如说话、电视）→ 也提醒，但强度低一档
            f.trigger = true;
            f.triggerType = 2;
            f.durationMs = noiseRun * 100;
            f.strength = 1;
            cooldownUntil = now + cooldownMs;
            noiseRun = 0;
        }

        return f;
    }
}
