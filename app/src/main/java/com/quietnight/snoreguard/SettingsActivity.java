package com.quietnight.snoreguard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;



import com.quietnight.snoreguard.alert.AlertPlayer;
import com.quietnight.snoreguard.alert.WearableBeacon;
import com.quietnight.snoreguard.audio.ClipStore;
import com.quietnight.snoreguard.data.Db;
import com.quietnight.snoreguard.data.DetectionPreset;
import com.quietnight.snoreguard.data.Prefs;
import com.quietnight.snoreguard.data.PresetStore;
import com.quietnight.snoreguard.schedule.ScheduleManager;
import com.quietnight.snoreguard.util.Live;

import java.util.Locale;

public class SettingsActivity extends Activity {

    private static final int REQ_NOTIF = 201;

    private Prefs prefs;
    private Db db;
    private PresetStore presetStore;
    private boolean binding;
    private boolean waitingForExactAlarm;
    private String currentPresetLabel = "自定义参数";

    private RadioGroup rgSens, rgMode, rgVibration, rgTimerStop, rgClipLength;
    private SeekBar sbNoise, sbCooldown, sbSnoreConfirm, sbNoiseConfirm;
    private TextView tvNoiseLabel, tvCooldownLabel, tvSnoreConfirmLabel, tvNoiseConfirmLabel,
            btnScheduleStart, btnScheduleEnd, tvScheduleSummary, tvPresetSummary;
    private Switch swVibrate, swTone, swWearable, swWearableSilent, swWearableLong,
            swAutoStart, swAutoStop, swKeepClips;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        prefs = new Prefs(this);
        db = new Db(this);
        presetStore = new PresetStore(this);

        rgSens = findViewById(R.id.rgSens);
        rgMode = findViewById(R.id.rgMode);
        rgVibration = findViewById(R.id.rgVibration);
        rgTimerStop = findViewById(R.id.rgTimerStop);
        rgClipLength = findViewById(R.id.rgClipLength);
        sbNoise = findViewById(R.id.sbNoise);
        sbCooldown = findViewById(R.id.sbCooldown);
        sbSnoreConfirm = findViewById(R.id.sbSnoreConfirm);
        sbNoiseConfirm = findViewById(R.id.sbNoiseConfirm);
        tvNoiseLabel = findViewById(R.id.tvNoiseLabel);
        tvCooldownLabel = findViewById(R.id.tvCooldownLabel);
        tvSnoreConfirmLabel = findViewById(R.id.tvSnoreConfirmLabel);
        tvNoiseConfirmLabel = findViewById(R.id.tvNoiseConfirmLabel);
        swVibrate = findViewById(R.id.swVibrate);
        swTone = findViewById(R.id.swTone);
        swWearable = findViewById(R.id.swWearable);
        swWearableSilent = findViewById(R.id.swWearableSilent);
        swWearableLong = findViewById(R.id.swWearableLong);
        swAutoStart = findViewById(R.id.swAutoStart);
        swAutoStop = findViewById(R.id.swAutoStop);
        swKeepClips = findViewById(R.id.swKeepClips);
        btnScheduleStart = findViewById(R.id.btnScheduleStart);
        btnScheduleEnd = findViewById(R.id.btnScheduleEnd);
        tvScheduleSummary = findViewById(R.id.tvScheduleSummary);
        tvPresetSummary = findViewById(R.id.tvPresetSummary);

        bindValues();
        bindListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForExactAlarm) {
            waitingForExactAlarm = false;
            if (ScheduleManager.canScheduleExact(this)) {
                binding = true;
                swAutoStart.setChecked(true);
                binding = false;
                prefs.setScheduleAutoStartEnabled(true);
                ScheduleManager.onScheduleChanged(this);
                Toast.makeText(this, "“闹钟和提醒”权限已开启，每日自动启动已启用",
                        Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "未获得“闹钟和提醒”权限，每日自动启动未启用",
                        Toast.LENGTH_LONG).show();
            }
        }
        updateScheduleLabels();
        ScheduleManager.reschedule(this);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF) {
            boolean granted = Build.VERSION.SDK_INT < 33
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                WearableBeacon.test(this, prefs.wearableSilent(),
                        prefs.wearableLongBuzz(), prefs.vibrationMode());
                Toast.makeText(this, "通知权限已开启，测试通知已发送", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "没有通知权限，手环无法收到提醒", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void bindValues() {
        binding = true;

        int sens = prefs.sensitivity();
        rgSens.check(sens == Prefs.SENS_LOW ? R.id.rbSensLow
                : sens == Prefs.SENS_HIGH ? R.id.rbSensHigh : R.id.rbSensMed);

        int mode = prefs.mode();
        rgMode.check(mode == Prefs.MODE_SNORE ? R.id.rbModeSnore
                : mode == Prefs.MODE_NOISE ? R.id.rbModeNoise : R.id.rbModeBoth);

        int vibration = prefs.vibrationMode();
        rgVibration.check(vibration == Prefs.VIB_GENTLE ? R.id.rbVibGentle
                : vibration == Prefs.VIB_STRONG ? R.id.rbVibStrong : R.id.rbVibStandard);

        sbNoise.setProgress(prefs.noiseThreshold() - 6);
        sbCooldown.setProgress(prefs.cooldownSec() - 5);
        sbSnoreConfirm.setProgress(prefs.snoreConfirmMs() / 100 - 3);
        sbNoiseConfirm.setProgress(prefs.noiseConfirmMs() / 100 - 3);

        swVibrate.setChecked(prefs.vibrate());
        swTone.setChecked(prefs.tone());
        swWearable.setChecked(prefs.wearable());
        swWearableSilent.setChecked(prefs.wearableSilent());
        swWearableLong.setChecked(prefs.wearableLongBuzz());
        swAutoStart.setChecked(prefs.scheduleAutoStartEnabled());
        swAutoStop.setChecked(prefs.scheduleAutoStopEnabled());
        swKeepClips.setChecked(prefs.keepClips());
        int clipSeconds = prefs.clipSeconds();
        rgClipLength.check(clipSeconds == 5 ? R.id.rbClip5
                : clipSeconds == 20 ? R.id.rbClip20 : R.id.rbClip10);

        int timerMinutes = prefs.timerStopMinutes();
        rgTimerStop.check(timerMinutes == 30 ? R.id.rbTimer30
                : timerMinutes == 60 ? R.id.rbTimer60
                : timerMinutes == 90 ? R.id.rbTimer90
                : timerMinutes == 120 ? R.id.rbTimer120
                : timerMinutes == 180 ? R.id.rbTimer180 : R.id.rbTimerOff);

        updateNoiseLabel();
        updateCooldownLabel();
        updateConfirmLabels();
        updatePresetSummary();
        updateScheduleLabels();

        binding = false;
    }

    private void bindListeners() {
        findViewById(R.id.btnBuiltInPresets).setOnClickListener(v -> showBuiltInPresets());
        findViewById(R.id.btnMyPresets).setOnClickListener(v -> showCustomPresets());
        findViewById(R.id.btnSavePreset).setOnClickListener(v -> showSavePreset());
        findViewById(R.id.btnResetPreset).setOnClickListener(v -> {
            applyPreset(presetStore.builtIn(PresetStore.BALANCED), "标准");
        });

        rgSens.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            int sens = checkedId == R.id.rbSensLow ? Prefs.SENS_LOW
                    : checkedId == R.id.rbSensHigh ? Prefs.SENS_HIGH : Prefs.SENS_MED;
            prefs.setSensitivity(sens);
            markCustom();
        });

        rgMode.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            int mode = checkedId == R.id.rbModeSnore ? Prefs.MODE_SNORE
                    : checkedId == R.id.rbModeNoise ? Prefs.MODE_NOISE : Prefs.MODE_BOTH;
            prefs.setMode(mode);
            markCustom();
        });

        rgVibration.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            int mode = checkedId == R.id.rbVibGentle ? Prefs.VIB_GENTLE
                    : checkedId == R.id.rbVibStrong ? Prefs.VIB_STRONG : Prefs.VIB_STANDARD;
            prefs.setVibrationMode(mode);
            markCustom();
        });

        sbNoise.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (binding) {
                    return;
                }
                prefs.setNoiseThreshold(progress + 6);
                updateNoiseLabel();
                markCustom();
            }
        });

        sbCooldown.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (binding) {
                    return;
                }
                prefs.setCooldownSec(progress + 5);
                updateCooldownLabel();
                markCustom();
            }
        });

        sbSnoreConfirm.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (binding) {
                    return;
                }
                prefs.setSnoreConfirmMs((progress + 3) * 100);
                updateConfirmLabels();
                markCustom();
            }
        });

        sbNoiseConfirm.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (binding) {
                    return;
                }
                prefs.setNoiseConfirmMs((progress + 3) * 100);
                updateConfirmLabels();
                markCustom();
            }
        });

        swVibrate.setOnCheckedChangeListener((b, checked) -> prefs.setVibrate(checked));
        swTone.setOnCheckedChangeListener((b, checked) -> prefs.setTone(checked));
        swWearable.setOnCheckedChangeListener((b, checked) -> prefs.setWearable(checked));
        swWearableSilent.setOnCheckedChangeListener((b, checked) -> prefs.setWearableSilent(checked));
        swWearableLong.setOnCheckedChangeListener((b, checked) -> prefs.setWearableLongBuzz(checked));
        swKeepClips.setOnCheckedChangeListener((b, checked) -> prefs.setKeepClips(checked));
        rgClipLength.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            prefs.setClipSeconds(checkedId == R.id.rbClip5 ? 5
                    : checkedId == R.id.rbClip20 ? 20 : 10);
        });

        findViewById(R.id.btnTestVibrationMode).setOnClickListener(v ->
                AlertPlayer.testVibration(this, prefs.vibrationMode()));

        swAutoStart.setOnCheckedChangeListener((button, checked) -> {
            if (binding) {
                return;
            }
            if (checked && !ScheduleManager.canScheduleExact(this)) {
                binding = true;
                button.setChecked(false);
                binding = false;
                prefs.setScheduleAutoStartEnabled(false);
                Toast.makeText(this,
                        "请先允许本应用使用“闹钟和提醒”，再重新开启每日自动启动",
                        Toast.LENGTH_LONG).show();
                waitingForExactAlarm = true;
                requestExactAlarmPermission();
                return;
            }
            prefs.setScheduleAutoStartEnabled(checked);
            ScheduleManager.onScheduleChanged(this);
            updateScheduleLabels();
        });

        swAutoStop.setOnCheckedChangeListener((button, checked) -> {
            if (binding) {
                return;
            }
            prefs.setScheduleAutoStopEnabled(checked);
            ScheduleManager.onScheduleChanged(this);
            updateScheduleLabels();
        });

        rgTimerStop.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            prefs.setTimerStopMinutes(timerMinutesFor(checkedId));
            if (Live.running) {
                ScheduleManager.onGuardStarted(this, true);
            }
            updateScheduleLabels();
        });

        btnScheduleStart.setOnClickListener(v -> showTimePicker(true));
        btnScheduleEnd.setOnClickListener(v -> showTimePicker(false));

        findViewById(R.id.btnTestBand).setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                Toast.makeText(this, "请先允许通知，再点一次测试", Toast.LENGTH_LONG).show();
                return;
            }
            WearableBeacon.test(this, prefs.wearableSilent(),
                    prefs.wearableLongBuzz(), prefs.vibrationMode());
            Toast.makeText(this, "已发送测试通知，看手腕是否振动", Toast.LENGTH_LONG).show();
        });

        findViewById(R.id.btnMiFitness).setOnClickListener(v ->
                openApp("小米运动健康", "com.mi.health", "com.xiaomi.hm.health"));
        findViewById(R.id.btnHuaweiHealth).setOnClickListener(v ->
                openApp("华为运动健康", "com.huawei.health", "com.huawei.health.wear"));

        findViewById(R.id.btnNotificationSettings).setOnClickListener(v ->
                openNotificationSettings());

        findViewById(R.id.btnBattery).setOnClickListener(v -> requestIgnoreBattery());

        findViewById(R.id.btnResetBaseline).setOnClickListener(v -> {
            prefs.resetBaseline();
            Toast.makeText(this, "已重置，下次开启会重新学习环境底噪", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btnClearData).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle("清空全部记录？")
                        .setMessage("本地的守护报告、事件记录和保留录音都会被删除，设置不受影响。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("清空", (d, w) -> {
                            db.deleteAll();
                            ClipStore.deleteAll(this);
                            Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                        })
                        .show());
    }

    private void showBuiltInPresets() {
        String[] items = {
                "防误触：鼾声 1.6 秒，适合容易误报的环境",
                "标准：鼾声 0.8 秒，日常推荐",
                "高灵敏：鼾声 0.5 秒，适合轻微鼾声"
        };
        new AlertDialog.Builder(this)
                .setTitle("切换内置检测预设")
                .setItems(items, (dialog, which) -> {
                    int id = which == 0 ? PresetStore.LOW_FALSE_POSITIVE
                            : (which == 2 ? PresetStore.SENSITIVE : PresetStore.BALANCED);
                    applyPreset(presetStore.builtIn(id), presetStore.builtInName(id));
                })
                .show();
    }

    private void showCustomPresets() {
        String[] items = new String[PresetStore.CUSTOM_COUNT];
        for (int i = 0; i < items.length; i++) {
            items[i] = presetStore.customName(i)
                    + (presetStore.hasCustom(i) ? "" : "（未保存）");
        }
        new AlertDialog.Builder(this)
                .setTitle("应用我的检测预设")
                .setItems(items, (dialog, which) -> {
                    DetectionPreset preset = presetStore.custom(which);
                    if (preset == null) {
                        Toast.makeText(this, "该预设尚未保存", Toast.LENGTH_SHORT).show();
                    } else {
                        applyPreset(preset, presetStore.customName(which));
                    }
                })
                .show();
    }

    private void showSavePreset() {
        String[] items = new String[PresetStore.CUSTOM_COUNT];
        for (int i = 0; i < items.length; i++) {
            items[i] = "保存到 " + presetStore.customName(i)
                    + (presetStore.hasCustom(i) ? "（覆盖已有预设）" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("保存当前检测参数")
                .setItems(items, (dialog, which) -> {
                    presetStore.saveCustom(which);
                    Toast.makeText(this, "已保存到 " + presetStore.customName(which),
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void applyPreset(DetectionPreset preset, String label) {
        currentPresetLabel = label;
        preset.apply(prefs);
        bindValues();
        Toast.makeText(this, "已应用预设：" + label, Toast.LENGTH_SHORT).show();
    }

    private void markCustom() {
        currentPresetLabel = "自定义参数（未保存）";
        updatePresetSummary();
    }

    private void updatePresetSummary() {
        tvPresetSummary.setText("当前：" + currentPresetLabel);
    }

    private void showTimePicker(boolean start) {
        int current = start ? prefs.scheduleStartMinute() : prefs.scheduleEndMinute();
        new TimePickerDialog(this, (view, hour, minute) -> {
            int value = hour * 60 + minute;
            int other = start ? prefs.scheduleEndMinute() : prefs.scheduleStartMinute();
            if (value == other) {
                Toast.makeText(this, "开启时间和关闭时间不能相同", Toast.LENGTH_LONG).show();
                return;
            }
            if (start) {
                prefs.setScheduleStartMinute(value);
            } else {
                prefs.setScheduleEndMinute(value);
            }
            updateScheduleLabels();
            ScheduleManager.onScheduleChanged(this);
        }, current / 60, current % 60, true).show();
    }

    private void updateScheduleLabels() {
        String start = ScheduleManager.formatTime(prefs.scheduleStartMinute());
        String end = ScheduleManager.formatTime(prefs.scheduleEndMinute());
        btnScheduleStart.setText("每天 " + start + " 自动开启");
        btnScheduleEnd.setText("每天 " + end + " 自动关闭");

        boolean autoStart = prefs.scheduleAutoStartEnabled();
        boolean autoStop = prefs.scheduleAutoStopEnabled();
        int timerMinutes = prefs.timerStopMinutes();
        if (autoStart && !ScheduleManager.canScheduleExact(this)) {
            tvScheduleSummary.setText("每日自动启动需要“闹钟和提醒”权限，请重新开启自动启动并按提示授权。");
            tvScheduleSummary.setTextColor(getColor(R.color.warn));
            return;
        }

        StringBuilder summary = new StringBuilder();
        if (autoStart) {
            summary.append("每日 ").append(start).append(" 自动开启");
        }
        if (autoStop) {
            if (summary.length() > 0) {
                summary.append("；");
            }
            summary.append("每日 ").append(end).append(" 自动关闭");
        }
        if (timerMinutes > 0) {
            if (summary.length() > 0) {
                summary.append("；");
            }
            summary.append("每次运行 ").append(timerMinutes).append(" 分钟后关闭");
        }
        if (summary.length() == 0) {
            tvScheduleSummary.setText("自动开启、自动关闭和计时关闭均未启用。");
            tvScheduleSummary.setTextColor(getColor(R.color.text_dim));
        } else {
            boolean approximate = !ScheduleManager.canScheduleExact(this)
                    && (autoStop || timerMinutes > 0);
            tvScheduleSummary.setText(summary + "。手动开启时，自动关闭和计时关闭同样有效。"
                    + (approximate ? " 未授予“闹钟和提醒”权限，执行时间可能延迟。" : ""));
            tvScheduleSummary.setTextColor(getColor(
                    approximate ? R.color.warn : R.color.ok));
        }
    }

    private int timerMinutesFor(int checkedId) {
        if (checkedId == R.id.rbTimer30) {
            return 30;
        }
        if (checkedId == R.id.rbTimer60) {
            return 60;
        }
        if (checkedId == R.id.rbTimer90) {
            return 90;
        }
        if (checkedId == R.id.rbTimer120) {
            return 120;
        }
        if (checkedId == R.id.rbTimer180) {
            return 180;
        }
        return 0;
    }

    private void updateNoiseLabel() {
        tvNoiseLabel.setText(String.format(Locale.US,
                "噪音阈值：高于环境底噪 %d dB", prefs.noiseThreshold()));
    }

    private void updateCooldownLabel() {
        tvCooldownLabel.setText(String.format(Locale.US,
                "两次提醒最短间隔：%d 秒", prefs.cooldownSec()));
    }

    private void updateConfirmLabels() {
        tvSnoreConfirmLabel.setText("鼾声最短持续：" + prefs.snoreConfirmMs() + " ms");
        tvNoiseConfirmLabel.setText("噪音最短持续：" + prefs.noiseConfirmMs() + " ms");
    }

    private void openApp(String displayName, String... packages) {
        for (String pkg : packages) {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                startActivity(i);
                return;
            }
        }
        try {
            Toast.makeText(this, "未安装本机应用，正在浏览器搜索官方下载",
                    Toast.LENGTH_LONG).show();
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.bing.com/search?q="
                            + Uri.encode(displayName + " 官方下载"))));
        } catch (Throwable t) {
            Toast.makeText(this, "未找到应用，请手动搜索该品牌的官方运动健康 App",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void requestIgnoreBattery() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "已经是关闭状态，无需再设置", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {
                Toast.makeText(this, "请手动在系统设置中关闭电池优化", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openNotificationSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Throwable ignored) {
                Toast.makeText(this, "请手动到系统设置中开启本应用通知", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT < 31) {
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Throwable ignored) {
                Toast.makeText(this, "请手动在系统设置中允许“闹钟和提醒”", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** SeekBar 只关心进度变化的简化实现 */
    private abstract static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }
}
