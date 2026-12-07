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
import com.quietnight.snoreguard.data.Db;
import com.quietnight.snoreguard.data.Prefs;
import com.quietnight.snoreguard.schedule.ScheduleManager;

import java.util.Locale;

public class SettingsActivity extends Activity {

    private static final int REQ_NOTIF = 201;

    private Prefs prefs;
    private Db db;
    private boolean binding;
    private boolean waitingForExactAlarm;

    private RadioGroup rgSens, rgMode, rgVibration;
    private SeekBar sbNoise, sbCooldown;
    private TextView tvNoiseLabel, tvCooldownLabel, btnScheduleStart, btnScheduleEnd,
            tvScheduleSummary;
    private Switch swVibrate, swTone, swWearable, swWearableSilent, swSchedule;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        prefs = new Prefs(this);
        db = new Db(this);

        rgSens = findViewById(R.id.rgSens);
        rgMode = findViewById(R.id.rgMode);
        rgVibration = findViewById(R.id.rgVibration);
        sbNoise = findViewById(R.id.sbNoise);
        sbCooldown = findViewById(R.id.sbCooldown);
        tvNoiseLabel = findViewById(R.id.tvNoiseLabel);
        tvCooldownLabel = findViewById(R.id.tvCooldownLabel);
        swVibrate = findViewById(R.id.swVibrate);
        swTone = findViewById(R.id.swTone);
        swWearable = findViewById(R.id.swWearable);
        swWearableSilent = findViewById(R.id.swWearableSilent);
        swSchedule = findViewById(R.id.swSchedule);
        btnScheduleStart = findViewById(R.id.btnScheduleStart);
        btnScheduleEnd = findViewById(R.id.btnScheduleEnd);
        tvScheduleSummary = findViewById(R.id.tvScheduleSummary);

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
                swSchedule.setChecked(true);
                binding = false;
                prefs.setScheduleEnabled(true);
                ScheduleManager.onScheduleChanged(this);
                Toast.makeText(this, "“闹钟和提醒”权限已开启，定时守护已启用",
                        Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "未获得“闹钟和提醒”权限，定时守护未启用",
                        Toast.LENGTH_LONG).show();
            }
        }
        updateScheduleLabels();
        if (prefs.scheduleEnabled()) {
            ScheduleManager.reschedule(this);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF) {
            boolean granted = Build.VERSION.SDK_INT < 33
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                WearableBeacon.test(this, prefs.wearableSilent());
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

        swVibrate.setChecked(prefs.vibrate());
        swTone.setChecked(prefs.tone());
        swWearable.setChecked(prefs.wearable());
        swWearableSilent.setChecked(prefs.wearableSilent());
        swSchedule.setChecked(prefs.scheduleEnabled());

        updateNoiseLabel();
        updateCooldownLabel();
        updateScheduleLabels();

        binding = false;
    }

    private void bindListeners() {
        rgSens.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            int sens = checkedId == R.id.rbSensLow ? Prefs.SENS_LOW
                    : checkedId == R.id.rbSensHigh ? Prefs.SENS_HIGH : Prefs.SENS_MED;
            prefs.setSensitivity(sens);
        });

        rgMode.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            int mode = checkedId == R.id.rbModeSnore ? Prefs.MODE_SNORE
                    : checkedId == R.id.rbModeNoise ? Prefs.MODE_NOISE : Prefs.MODE_BOTH;
            prefs.setMode(mode);
        });

        rgVibration.setOnCheckedChangeListener((group, checkedId) -> {
            if (binding) {
                return;
            }
            int mode = checkedId == R.id.rbVibGentle ? Prefs.VIB_GENTLE
                    : checkedId == R.id.rbVibStrong ? Prefs.VIB_STRONG : Prefs.VIB_STANDARD;
            prefs.setVibrationMode(mode);
        });

        sbNoise.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                prefs.setNoiseThreshold(progress + 6);
                updateNoiseLabel();
            }
        });

        sbCooldown.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                prefs.setCooldownSec(progress + 5);
                updateCooldownLabel();
            }
        });

        swVibrate.setOnCheckedChangeListener((b, checked) -> prefs.setVibrate(checked));
        swTone.setOnCheckedChangeListener((b, checked) -> prefs.setTone(checked));
        swWearable.setOnCheckedChangeListener((b, checked) -> prefs.setWearable(checked));
        swWearableSilent.setOnCheckedChangeListener((b, checked) -> prefs.setWearableSilent(checked));

        findViewById(R.id.btnTestVibrationMode).setOnClickListener(v ->
                AlertPlayer.testVibration(this, prefs.vibrationMode()));

        swSchedule.setOnCheckedChangeListener((button, checked) -> {
            if (binding) {
                return;
            }
            if (checked && !ScheduleManager.canScheduleExact(this)) {
                binding = true;
                button.setChecked(false);
                binding = false;
                prefs.setScheduleEnabled(false);
                Toast.makeText(this,
                        "请先允许本应用使用“闹钟和提醒”，再重新开启定时守护",
                        Toast.LENGTH_LONG).show();
                waitingForExactAlarm = true;
                requestExactAlarmPermission();
                return;
            }
            prefs.setScheduleEnabled(checked);
            ScheduleManager.onScheduleChanged(this);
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
            WearableBeacon.test(this, prefs.wearableSilent());
            Toast.makeText(this, "已发送测试通知，看手腕是否振动", Toast.LENGTH_LONG).show();
        });

        findViewById(R.id.btnMiFitness).setOnClickListener(v ->
                openApp("com.mi.health", "com.xiaomi.hm.health"));
        findViewById(R.id.btnHuaweiHealth).setOnClickListener(v ->
                openApp("com.huawei.health", "com.huawei.health.wear"));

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
                        .setMessage("本地的鼾声记录会被删除，设置不受影响。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("清空", (d, w) -> {
                            db.deleteAll();
                            Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                        })
                        .show());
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
            if (prefs.scheduleEnabled()) {
                ScheduleManager.onScheduleChanged(this);
            }
        }, current / 60, current % 60, true).show();
    }

    private void updateScheduleLabels() {
        String start = ScheduleManager.formatTime(prefs.scheduleStartMinute());
        String end = ScheduleManager.formatTime(prefs.scheduleEndMinute());
        btnScheduleStart.setText("开启 " + start);
        btnScheduleEnd.setText("关闭 " + end);
        if (prefs.scheduleEnabled()) {
            if (!ScheduleManager.canScheduleExact(this)) {
                tvScheduleSummary.setText("定时守护需要“闹钟和提醒”权限。请关闭后重新开启定时守护，并按提示授权。");
                tvScheduleSummary.setTextColor(getColor(R.color.warn));
                return;
            }
            boolean crossesMidnight = prefs.scheduleEndMinute() < prefs.scheduleStartMinute();
            tvScheduleSummary.setText("每天 " + start + " 自动开启，" + end + " 自动关闭"
                    + (crossesMidnight ? "（跨午夜）" : "")
                    + "。需要更轻的提醒时可选择上方“轻”。");
            tvScheduleSummary.setTextColor(getColor(R.color.ok));
        } else {
            tvScheduleSummary.setText("定时守护未启用。设置后只会在指定时段自动开启和关闭。");
            tvScheduleSummary.setTextColor(getColor(R.color.text_dim));
        }
    }

    private void updateNoiseLabel() {
        tvNoiseLabel.setText(String.format(Locale.US,
                "噪音阈值：高于环境底噪 %d dB", prefs.noiseThreshold()));
    }

    private void updateCooldownLabel() {
        tvCooldownLabel.setText(String.format(Locale.US,
                "两次提醒最短间隔：%d 秒", prefs.cooldownSec()));
    }

    private void openApp(String... packages) {
        for (String pkg : packages) {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                startActivity(i);
                return;
            }
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://search?q=小米运动健康")));
        } catch (Throwable t) {
            Toast.makeText(this, "未找到应用，请手动打开官方 App 配置通知转发", Toast.LENGTH_LONG).show();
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
