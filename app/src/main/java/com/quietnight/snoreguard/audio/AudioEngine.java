package com.quietnight.snoreguard.audio;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Process;

import com.quietnight.snoreguard.data.Prefs;

/**
 * 麦克风采集线程：固定 16kHz / 单声道 / 16bit，每 100ms 交一帧给检测器。
 */
public class AudioEngine {

    public interface Callback {
        void onFrame(SnoreDetector.Frame frame);

        void onError(String message);
    }

    private final Prefs prefs;
    private final Callback callback;
    private final SnoreDetector detector;

    private volatile boolean running;
    private volatile long muteUntil;
    private AudioRecord record;
    private Thread thread;

    public AudioEngine(Prefs prefs, Callback callback) {
        this.prefs = prefs;
        this.callback = callback;
        this.detector = new SnoreDetector(prefs);
    }

    public void resetBaseline() {
        detector.resetBaseline();
    }

    /** 播放提示音期间静音采集，避免自己的提示音被当成鼾声形成自激。 */
    public void muteFor(long ms) {
        muteUntil = System.currentTimeMillis() + ms;
    }

    @SuppressLint("MissingPermission")
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;

        thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            int minBuf = AudioRecord.getMinBufferSize(SnoreDetector.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufBytes = Math.max(minBuf, SnoreDetector.FRAME * 2 * 8);

            try {
                int source = MediaRecorder.AudioSource.UNPROCESSED;
                record = build(source, bufBytes);
                if (record == null) {
                    record = build(MediaRecorder.AudioSource.MIC, bufBytes);
                }
                if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                    callback.onError("麦克风初始化失败，请检查录音权限是否被拒绝");
                    running = false;
                    return;
                }

                record.startRecording();
                short[] buf = new short[SnoreDetector.FRAME];

                while (running) {
                    int n = record.read(buf, 0, buf.length);
                    if (n <= 0) {
                        if (n == AudioRecord.ERROR_INVALID_OPERATION || n == AudioRecord.ERROR_BAD_VALUE) {
                            callback.onError("录音读取失败(错误码 " + n + ")");
                            break;
                        }
                        continue;
                    }
                    long now = System.currentTimeMillis();
                    if (now < muteUntil) {
                        continue;
                    }
                    SnoreDetector.Frame f = detector.process(buf, n, now);
                    callback.onFrame(f);
                }
            } catch (SecurityException se) {
                callback.onError("没有录音权限");
            } catch (Throwable t) {
                callback.onError("采集异常: " + t.getClass().getSimpleName() + " " + t.getMessage());
            } finally {
                release();
                running = false;
            }
        }, "snore-audio");
        thread.start();
    }

    @SuppressLint("MissingPermission")
    private AudioRecord build(int source, int bufBytes) {
        try {
            return new AudioRecord.Builder()
                    .setAudioSource(source)
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SnoreDetector.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build())
                    .setBufferSizeInBytes(bufBytes)
                    .build();
        } catch (Throwable t) {
            return null;
        }
    }

    public synchronized void stop() {
        running = false;
        Thread t = thread;
        if (t != null) {
            try {
                t.join(1500);
            } catch (InterruptedException ignored) {
            }
        }
        release();
    }

    private synchronized void release() {
        AudioRecord r = record;
        record = null;
        if (r != null) {
            try {
                if (r.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    r.stop();
                }
            } catch (Throwable ignored) {
            }
            try {
                r.release();
            } catch (Throwable ignored) {
            }
        }
    }
}
