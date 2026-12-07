package com.quietnight.snoreguard.audio;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Process;

import com.quietnight.snoreguard.data.Prefs;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 麦克风采集线程：固定 8kHz / 单声道 / 16bit，每 100ms 交一帧给检测器。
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
    private final Object clipLock = new Object();
    private final List<Capture> captures = new ArrayList<>();
    private final short[] preRoll = new short[SnoreDetector.SAMPLE_RATE * 3];
    private int preRollPosition;
    private int preRollCount;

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

    /** 从当前帧开始保留一段事件录音。 */
    public boolean startClip(File file, int durationMs) {
        int dataBytes = durationMs * SnoreDetector.SAMPLE_RATE / 1000 * 2;
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            RandomAccessFile raf = new RandomAccessFile(file, "rw");
            raf.setLength(0);
            writeWavHeader(raf, dataBytes);
            Capture capture = new Capture(file, raf, dataBytes);
            short[] history = preRollSnapshot();
            if (history.length > 0 && !capture.write(history, history.length)) {
                capture.close();
                return capture.written() > 0;
            }
            synchronized (clipLock) {
                if (!capture.complete()) {
                    captures.add(capture);
                }
            }
            return true;
        } catch (Throwable t) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            return false;
        }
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
                    updatePreRoll(buf, n);
                    appendToCaptures(buf, n);
                    if (now >= muteUntil) {
                        SnoreDetector.Frame f = detector.process(buf, n, now);
                        callback.onFrame(f);
                    }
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
        finishCaptures();
    }

    private void appendToCaptures(short[] buffer, int count) {
        synchronized (clipLock) {
            Iterator<Capture> iterator = captures.iterator();
            while (iterator.hasNext()) {
                Capture capture = iterator.next();
                if (!capture.write(buffer, count)) {
                    capture.close();
                    iterator.remove();
                }
            }
        }
    }

    private void updatePreRoll(short[] buffer, int count) {
        if (!prefs.keepClips()) {
            preRollCount = 0;
            preRollPosition = 0;
            return;
        }
        for (int i = 0; i < count; i++) {
            preRoll[preRollPosition] = buffer[i];
            preRollPosition = (preRollPosition + 1) % preRoll.length;
            if (preRollCount < preRoll.length) {
                preRollCount++;
            }
        }
    }

    private short[] preRollSnapshot() {
        if (preRollCount <= 0) {
            return new short[0];
        }
        short[] result = new short[preRollCount];
        int start = (preRollPosition - preRollCount + preRoll.length) % preRoll.length;
        for (int i = 0; i < preRollCount; i++) {
            result[i] = preRoll[(start + i) % preRoll.length];
        }
        return result;
    }

    private void finishCaptures() {
        synchronized (clipLock) {
            for (Capture capture : captures) {
                capture.close();
            }
            captures.clear();
        }
    }

    private static void writeWavHeader(RandomAccessFile file, int dataBytes) throws Exception {
        file.writeBytes("RIFF");
        writeIntLe(file, 36 + dataBytes);
        file.writeBytes("WAVEfmt ");
        writeIntLe(file, 16);
        writeShortLe(file, 1);
        writeShortLe(file, 1);
        writeIntLe(file, SnoreDetector.SAMPLE_RATE);
        writeIntLe(file, SnoreDetector.SAMPLE_RATE * 2);
        writeShortLe(file, 2);
        writeShortLe(file, 16);
        file.writeBytes("data");
        writeIntLe(file, dataBytes);
    }

    private static void writeIntLe(RandomAccessFile file, int value) throws Exception {
        file.write(value & 0xff);
        file.write((value >>> 8) & 0xff);
        file.write((value >>> 16) & 0xff);
        file.write((value >>> 24) & 0xff);
    }

    private static void writeShortLe(RandomAccessFile file, int value) throws Exception {
        file.write(value & 0xff);
        file.write((value >>> 8) & 0xff);
    }

    private static final class Capture {
        private final File file;
        private final RandomAccessFile output;
        private int remainingBytes;
        private int writtenBytes;
        private boolean closed;

        Capture(File file, RandomAccessFile output, int dataBytes) {
            this.file = file;
            this.output = output;
            this.remainingBytes = dataBytes;
        }

        boolean write(short[] buffer, int count) {
            return write(buffer, 0, count);
        }

        boolean write(short[] buffer, int offset, int count) {
            if (closed) {
                return false;
            }
            int samples = Math.min(count, remainingBytes / 2);
            if (samples <= 0) {
                return false;
            }
            byte[] bytes = new byte[samples * 2];
            for (int i = 0; i < samples; i++) {
                short value = buffer[offset + i];
                bytes[i * 2] = (byte) (value & 0xff);
                bytes[i * 2 + 1] = (byte) ((value >>> 8) & 0xff);
            }
            try {
                output.write(bytes);
                remainingBytes -= bytes.length;
                writtenBytes += bytes.length;
                return remainingBytes > 0;
            } catch (Throwable t) {
                return false;
            }
        }

        boolean complete() {
            return remainingBytes <= 0;
        }

        int written() {
            return writtenBytes;
        }

        void close() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                if (writtenBytes > 0) {
                    output.seek(4);
                    writeIntLe(output, 36 + writtenBytes);
                    output.seek(40);
                    writeIntLe(output, writtenBytes);
                }
            } catch (Throwable ignored) {
            }
            try {
                output.close();
            } catch (Throwable ignored) {
            }
            if (writtenBytes <= 0) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}
