package com.quietnight.snoreguard;

import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;


import com.quietnight.snoreguard.data.Db;
import com.quietnight.snoreguard.util.Live;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HistoryActivity extends Activity {

    private Db db;
    private ListView listView;
    private TextView tvTonight, tvWeek, tvEmpty;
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
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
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
            return v;
        }
    }
}
