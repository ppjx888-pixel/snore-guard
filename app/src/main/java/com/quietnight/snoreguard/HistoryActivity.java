package com.quietnight.snoreguard;

import android.app.Activity;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;


import com.quietnight.snoreguard.data.Db;
import com.quietnight.snoreguard.util.Live;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HistoryActivity extends Activity {

    private Db db;
    private ListView listView;
    private TextView tvTonight, tvWeek, tvEmpty, tvReportTitle, tvReportBody;
    private MediaPlayer player;
    private final SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        db = new Db(this);
        listView = findViewById(R.id.listEvents);
        tvTonight = findViewById(R.id.tvTonight);
        tvWeek = findViewById(R.id.tvWeek);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvReportTitle = findViewById(R.id.tvReportTitle);
        tvReportBody = findViewById(R.id.tvReportBody);
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    @Override
    protected void onDestroy() {
        releasePlayer();
        super.onDestroy();
    }

    private void load() {
        long midnight = midnight();
        long weekAgo = midnight - 6L * 24 * 3600 * 1000;

        int tonight = db.countSince(midnight);
        int week = db.countSince(weekAgo);
        long weekMs = db.totalDurationSince(weekAgo);

        tvTonight.setText("今晚：" + tonight + " 次");
        tvWeek.setText(String.format(Locale.US, "最近 7 天：%d 次 · 累计 %d 分 %d 秒",
                week, weekMs / 60000, (weekMs / 1000) % 60));
        updateReport();

        List<Db.Event> events = db.recent(200);
        if (events.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            listView.setVisibility(View.GONE);
        } else {
            tvEmpty.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
            listView.setAdapter(new EventAdapter(events));
        }
    }

    private void updateReport() {
        Db.Session session = db.latestSession();
        if (session == null) {
            tvReportTitle.setText("最近一次守护报告");
            tvReportBody.setText("还没有守护报告。开始并结束一次守护后会在这里生成。");
            return;
        }
        long end = session.endTs > 0 ? session.endTs : System.currentTimeMillis();
        long durationMs = Math.max(0L, end - session.startTs);
        String endText = session.endTs > 0
                ? fmt.format(new Date(session.endTs))
                : (Live.running ? "进行中" : "未正常结束");
        String mode = session.mode == 1 ? "仅噪音"
                : (session.mode == 0 ? "仅鼾声" : "鼾声 + 噪音");
        String sensitivity = session.sensitivity == 0 ? "低"
                : (session.sensitivity == 2 ? "高" : "中");
        tvReportTitle.setText("最近一次守护报告 · "
                + fmt.format(new Date(session.startTs)));
        tvReportBody.setText(String.format(Locale.US,
                "%s 至 %s · 共 %d 分 %d 秒\n"
                        + "提醒 %d 次：鼾声 %d / 噪音 %d · 最大 %.0f dBFS\n"
                        + "保留录音 %d 段 · %s · 灵敏度%s",
                fmt.format(new Date(session.startTs)), endText,
                durationMs / 60000, (durationMs / 1000) % 60,
                session.eventCount, session.snoreCount, session.noiseCount,
                session.maxDbfs, session.clipCount, mode, sensitivity));
    }

    private void playClip(String path) {
        File file = new File(path);
        if (!file.isFile()) {
            Toast.makeText(this, "录音文件已被清理", Toast.LENGTH_SHORT).show();
            return;
        }
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setDataSource(file.getAbsolutePath());
            player.setOnCompletionListener(mp -> releasePlayer());
            player.prepare();
            player.start();
            Toast.makeText(this, "正在播放事件录音", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            releasePlayer();
            Toast.makeText(this, "无法播放录音", Toast.LENGTH_SHORT).show();
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.release();
            } catch (Throwable ignored) {
            }
            player = null;
        }
    }

    private long midnight() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private class EventAdapter extends BaseAdapter {
        private final List<Db.Event> data;

        EventAdapter(List<Db.Event> data) {
            this.data = data;
        }

        @Override
        public int getCount() {
            return data.size();
        }

        @Override
        public Object getItem(int position) {
            return data.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = LayoutInflater.from(HistoryActivity.this)
                        .inflate(R.layout.item_event, parent, false);
            }
            Db.Event e = data.get(position);

            TextView title = v.findViewById(R.id.tvTitle);
            TextView sub = v.findViewById(R.id.tvSub);
            TextView strength = v.findViewById(R.id.tvStrength);
            TextView play = v.findViewById(R.id.tvPlayClip);

            boolean snore = e.type == Live.EVENT_SNORE;
            title.setText(snore ? "鼾声" : "噪音");
            title.setTextColor(getColor(snore ? R.color.text : R.color.text_dim));

            sub.setText(String.format(Locale.US, "%s · %.0f dBFS · 持续 %d ms",
                    fmt.format(new Date(e.ts)), e.dbfs, e.durationMs));

            StringBuilder dots = new StringBuilder();
            for (int i = 0; i < Math.max(1, Math.min(3, e.strength)); i++) {
                dots.append("●");
            }
            strength.setText(dots.toString());

            if (e.clipPath != null && new File(e.clipPath).isFile()) {
                play.setVisibility(View.VISIBLE);
                play.setOnClickListener(click -> playClip(e.clipPath));
            } else {
                play.setVisibility(View.GONE);
                play.setOnClickListener(null);
            }
            return v;
        }
    }
}
