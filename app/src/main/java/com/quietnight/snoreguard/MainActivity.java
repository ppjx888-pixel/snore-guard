package com.quietnight.snoreguard;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;


import com.quietnight.snoreguard.data.Prefs;
import com.quietnight.snoreguard.schedule.ScheduleManager;
import com.quietnight.snoreguard.service.DetectService;
import com.quietnight.snoreguard.util.Live;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_START_PERMISSIONS = 101;

    private Prefs prefs;
    private Switch switchOn;
    private TextView tvState, tvDb, tvDetail, tvAlert, tvError, tvTip,
            tvQuickTitle, tvQuickSubtitle;
    private View quickSettingsCard;
    private ProgressBar barLevel;

    private boolean binding;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);

        switchOn = findViewById(R.id.switchOn);
        tvState = findViewById(R.id.tvState);
        tvDb = findViewById(R.id.tvDb);
        tvDetail = findViewById(R.id.tvDetail);
        tvAlert = findViewById(R.id.tvAlert);
        tvError = findViewById(R.id.tvError);
        tvTip = findViewById(R.id.tvTip);
        quickSettingsCard = findViewById(R.id.quickSettingsCard);
        tvQuickTitle = findViewById(R.id.tvQuickTitle);
        tvQuickSubtitle = findViewById(R.id.tvQuickSubtitle);
        barLevel = findViewById(R.id.barLevel);

        switchOn.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (binding) {
                return;
            }
            if (isChecked) {
                tryStart();
            } else {
                stopGuard();
            }
        });

        findViewById(R.id.btnHistory).setOnClickListener(v ->
                startActivity(new Intent(this, HistoryActivity.class)));
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        quickSettingsCard.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        tvTip.setOnClickListener(v -> requestIgnoreBattery());
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncSwitch();
        updateTip();
        updateQuickSettings();
        ScheduleManager.reschedule(this);
        ui.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(ticker);
    }

    // ---------------- 启停 ----------------

    private void tryStart() {
        List<String> missing = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), REQ_START_PERMISSIONS);
            return;
        }
        startGuard();
    }

    private void startGuard() {
        try {
            Intent i = new Intent(this, DetectService.class).setAction(DetectService.ACTION_START);
            startForegroundService(i);
            Live.error = "";
            prefs.setScheduleLastError("");
            Toast.makeText(this, "已开启，把手机放床头即可", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Live.error = "启动失败：" + t.getMessage();
        }
        syncSwitch();
    }

    private void stopGuard() {
        try {
            Intent i = new Intent(this, DetectService.class).setAction(DetectService.ACTION_STOP);
            startService(i);
            stopService(new Intent(this, DetectService.class));
        } catch (Throwable ignored) {
        }
        syncSwitch();
    }

    private void syncSwitch() {
        binding = true;
        switchOn.setChecked(Live.running);
        binding = false;
    }

    // ---------------- 权限回调 ----------------

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_START_PERMISSIONS) {
            boolean audioGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
            boolean notificationGranted = Build.VERSION.SDK_INT < 33
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;

            for (int i = 0; i < permissions.length && i < grantResults.length; i++) {
                boolean granted = grantResults[i] == PackageManager.PERMISSION_GRANTED;
                if (Manifest.permission.RECORD_AUDIO.equals(permissions[i])) {
                    audioGranted = granted;
                } else if (Build.VERSION.SDK_INT >= 33
                        && Manifest.permission.POST_NOTIFICATIONS.equals(permissions[i])) {
                    notificationGranted = granted;
                }
            }

            if (audioGranted) {
                startGuard();
                if (!notificationGranted) {
                    Toast.makeText(this,
                            "通知权限未授予：手环提醒会失效，可在设置页打开通知权限",
                            Toast.LENGTH_LONG).show();
                }
            } else {
                Toast.makeText(this, "需要麦克风权限才能检测鼾声", Toast.LENGTH_LONG).show();
                syncSwitch();
            }
        }
    }

    // ---------------- 界面刷新 ----------------

    private void refresh() {
        boolean running = Live.running;
        if (switchOn.isChecked() != running) {
            syncSwitch();
        }

        if (running) {
            tvState.setText("守护中 · 已持续监听");
            tvState.setTextColor(getColor(R.color.ok));
        } else {
            tvState.setText(R.string.label_state_off);
            tvState.setTextColor(getColor(R.color.text_dim));
        }

        if (running) {
            tvDb.setText(String.format(Locale.US, "%.0f", Live.dbfs));
            float pct = ((Live.dbfs + 85f) / 75f) * 100f;
            barLevel.setProgress(Math.max(0, Math.min(100, Math.round(pct))));
            tvDetail.setText(String.format(Locale.US,
                    "环境底噪 %.0f dB · 低频能量 %.0f%% · 主频 %.0f Hz",
                    Live.baseline, Live.lowRatio * 100f, Live.peakHz));
            tvDetail.setTextColor(getColor(Live.candidate ? R.color.brand : R.color.text_dim));
        } else {
            tvDb.setText("--");
            barLevel.setProgress(0);
            tvDetail.setText("开启后显示实时音量与环境底噪");
            tvDetail.setTextColor(getColor(R.color.text_dim));
        }

        String alertText = "本次守护已提醒 " + Live.alertCount + " 次";
        if (Live.lastAlertTs > 0 && Live.lastMessage != null && !Live.lastMessage.isEmpty()) {
            alertText += " · 最近：" + Live.lastMessage;
        }
        tvAlert.setText(alertText);

        String error = Live.error == null || Live.error.isEmpty()
                ? prefs.scheduleLastError() : Live.error;
        if (error != null && !error.isEmpty()) {
            tvError.setText(error);
            tvError.setVisibility(TextView.VISIBLE);
        } else {
            tvError.setVisibility(TextView.GONE);
        }
    }

    private void updateQuickSettings() {
        int vibrationMode = prefs.vibrationMode();
        String level = vibrationMode == Prefs.VIB_GENTLE ? "轻"
                : vibrationMode == Prefs.VIB_STRONG ? "强" : "标准";
        int wearableRounds = vibrationMode == Prefs.VIB_GENTLE ? 2
                : (vibrationMode == Prefs.VIB_STRONG ? 4 : 3);
        tvQuickTitle.setText(level + "提醒 · 手环 " + wearableRounds + " 轮");

        StringBuilder schedule = new StringBuilder();
        if (prefs.scheduleAutoStartEnabled()) {
            schedule.append("开 ")
                    .append(ScheduleManager.formatTime(prefs.scheduleStartMinute()));
        }
        if (prefs.scheduleAutoStopEnabled()) {
            if (schedule.length() > 0) {
                schedule.append(" · ");
            }
            schedule.append("关 ")
                    .append(ScheduleManager.formatTime(prefs.scheduleEndMinute()));
        }
        if (prefs.timerStopMinutes() > 0) {
            if (schedule.length() > 0) {
                schedule.append(" · ");
            }
            schedule.append("计时 ").append(prefs.timerStopMinutes()).append(" 分钟");
        }
        if (schedule.length() == 0) {
            tvQuickSubtitle.setText("自动启停与计时关闭未启用 · 点此调整");
        } else {
            tvQuickSubtitle.setText(schedule + " · 点此调整");
        }
    }

    private void updateTip() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        if (ignoring) {
            tvTip.setText("电池优化已关闭 ✓ 系统会更稳定地保持定时或手动守护。建议插上充电器。");
            tvTip.setTextColor(getColor(R.color.ok));
        } else {
            tvTip.setText("为了让定时或手动守护稳定运行，请允许本应用「忽略电池优化」。点此前往设置。");
            tvTip.setTextColor(getColor(R.color.text_dim));
        }
    }

    private void requestIgnoreBattery() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {
                Toast.makeText(this, "请手动到设置中关闭电池优化", Toast.LENGTH_LONG).show();
            }
        }
    }
}
