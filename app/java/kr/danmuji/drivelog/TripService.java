package kr.danmuji.drivelog;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;

/**
 * 운행 자동 기록.
 *
 *  - 10초마다 HMG-API 로 시동(power, 없으면 hv.ready)과 누적 주행거리(odometer)를 읽습니다.
 *    HMG-API 로 못 읽으면 차 서비스에서 직접 읽습니다 (DirectCar).
 *  - 시동이 켜지면 운행을 열고, 꺼지면 닫습니다. 열려 있는 동안 끝 값(시각·계기판·위치)을 계속 덮어써
 *    갑자기 전원이 끊겨도 마지막 값이 남습니다.
 *  - 시동 끈 뒤 «이어 붙이기» 분 안에 다시 켜고 용도가 같으면 앞 운행에 이어 붙입니다.
 *  - 끝났을 때 «최소 거리» 미만이면 버립니다 (이어 붙인 운행은 버리지 않음).
 *  - GPS 는 마지막 위치 하나만 들고 있고, 계기판 값이 없을 때를 위해 거리만 더해 둡니다 (경로는 저장 안 함).
 */
public class TripService extends Service implements LocationListener {

    public static final String ACTION_REFRESH = "kr.danmuji.drivelog.REFRESH";
    static final long TICK_MS = 10000;

    private Prefs prefs;
    private Db db;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread worker;
    private Handler bg;
    private LocationManager lm;

    private volatile Location last;          // 마지막 GPS 위치
    private Location lastForDist;            // 거리 더하기용 직전 위치
    private volatile double pendingGpsKm;    // 아직 운행에 안 더한 GPS 거리
    private boolean mergedThisTrip;

    // 지도 위 표시
    private WindowManager wm;
    private DragPanel chipPanel;
    private TextView chip;
    private LinearLayout pick;
    private static volatile Db.Trip current;  // 화면 표시용 (작업 스레드가 갱신)

    static Db.Trip current() { return current; }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        db = Db.get(this);
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        worker = new HandlerThread("drivelog-rec"); worker.start();
        bg = new Handler(worker.getLooper());
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        startGps();
        bg.post(tick);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            ui.post(new Runnable() { public void run() { startGps(); hideChip(); updateChip(); } });   // 크기 바뀌면 새로 그림
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        bg.removeCallbacksAndMessages(null);
        ui.removeCallbacksAndMessages(null);
        try { lm.removeUpdates(this); } catch (Exception ignored) {}
        hideChip();
        worker.quit();
        super.onDestroy();
    }

    // ── GPS ─────────────────────────────────────────────────────────────────

    private void startGps() {
        try { lm.removeUpdates(this); } catch (Exception ignored) {}
        if (!prefs.locationOn() || !prefs.recordOn()) { last = null; return; }
        try {
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l != null && last == null) last = l;
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 15000, 0, this);
        } catch (Exception ignored) {}
    }

    @Override public void onLocationChanged(Location l) {
        last = l;
        if (current == null) { lastForDist = null; return; }
        if (l.hasAccuracy() && l.getAccuracy() > 50) return;      // 흐린 값은 거리에 안 넣음
        if (lastForDist != null) {
            double m = Where.meters(lastForDist.getLatitude(), lastForDist.getLongitude(), l.getLatitude(), l.getLongitude());
            if (m >= 15 && m < 5000) pendingGpsKm += m / 1000.0;   // 제자리 흔들림·튐은 버림
        }
        lastForDist = l;
    }
    @Override public void onStatusChanged(String p, int s, Bundle e) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}

    // ── 기록 ────────────────────────────────────────────────────────────────

    private final Runnable tick = new Runnable() {
        public void run() {
            try { step(); } catch (Exception ignored) {}
            ui.post(new Runnable() { public void run() { updateChip(); } });
            bg.postDelayed(this, TICK_MS);
        }
    };

    private void step() {
        long now = System.currentTimeMillis();
        cleanupDaily(now);
        if (!prefs.recordOn()) {                              // 기록 끔: 열린 운행만 닫고 아무것도 안 읽음
            Db.Trip o = db.openTrip();
            if (o != null) finish(o, true);
            current = null;
            return;
        }
        Car.State s = Car.read();
        if (s.error != null || s.unknown()) return;          // HMG-API·직접 읽기 모두 못 읽으면 아무것도 안 함

        Db.Trip open = db.openTrip();
        long gap = prefs.mergeMin() * 60000L;

        // 서비스가 멈춰 있던 사이 시동이 꺼졌던 운행: 마지막 갱신이 오래됐으면 닫습니다
        if (open != null && now - open.endTs > gap + 2 * TICK_MS) { finish(open, false); open = null; }

        if (s.on()) {
            if (open == null) open = start(s, now);
            Location l = last;
            open.endTs = now;
            if (s.odo >= 0) { open.endOdo = s.odo; if (open.startOdo < 0) open.startOdo = s.odo; }
            if (l != null && prefs.locationOn()) {
                open.endLat = l.getLatitude(); open.endLon = l.getLongitude();
                if (Double.isNaN(open.startLat)) { open.startLat = open.endLat; open.startLon = open.endLon; }
            }
            double add = pendingGpsKm; pendingGpsKm = 0; open.gpsKm += add;
            db.update(open);
            current = open;
        } else if (open != null) {
            finish(open, true);
        }
    }

    private Db.Trip start(Car.State s, long now) {
        String purpose = classify(now);
        Db.Trip prev = db.lastClosed();
        mergedThisTrip = false;
        if (prev != null && now - prev.endTs <= prefs.mergeMin() * 60000L && purpose.equals(prev.purpose)) {
            prev.open = true;                 // 잠깐 멈췄다 다시 출발: 이어 붙임
            db.update(prev);
            mergedThisTrip = true;
            return prev;
        }
        Db.Trip t = new Db.Trip();
        t.startTs = now; t.endTs = now; t.open = true; t.purpose = purpose;
        if (s.odo >= 0) { t.startOdo = s.odo; t.endOdo = s.odo; }
        Location l = last;
        if (l != null && prefs.locationOn()) { t.startLat = t.endLat = l.getLatitude(); t.startLon = t.endLon = l.getLongitude(); }
        db.insert(t);
        lastForDist = null; pendingGpsKm = 0;
        remindMonth(now);
        return t;
    }

    private void finish(Db.Trip t, boolean normal) {
        t.open = false;
        current = null;
        lastForDist = null;
        if (!mergedThisTrip && t.movedKm() * 10 < prefs.minDist10()) { db.delete(t.id); return; }   // 거의 안 움직임
        db.update(t);
        mergedThisTrip = false;
        if (prefs.autoBackup()) Usb.backupQuietly(this);
    }

    /** 시작 시각으로 용도 정하기: 주말 비업무 → 출퇴근 시간대 → 기본 용도. */
    String classify(long ts) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ts);
        int dow = c.get(Calendar.DAY_OF_WEEK);
        boolean weekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;
        if (weekend && prefs.weekendPersonal()) return Prefs.PERSONAL;
        int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        if (!weekend && prefs.commuteAuto()
                && ((m >= prefs.amFrom() && m < prefs.amTo()) || (m >= prefs.pmFrom() && m < prefs.pmTo()))) return Prefs.COMMUTE;
        return prefs.defaultPurpose();
    }

    private void remindMonth(long now) {
        if (!prefs.monthReminder()) return;
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(now);
        final String ym = c.get(Calendar.YEAR) + "-" + c.get(Calendar.MONTH);
        if (ym.equals(prefs.lastRemindMonth())) return;
        prefs.setLastRemindMonth(ym);
        ui.post(new Runnable() { public void run() {
            Toast.makeText(TripService.this, "운행기록부: 새 달이 시작됐습니다. 지난달 기록을 USB 로 내보내세요.", Toast.LENGTH_LONG).show();
        } });
    }

    private void cleanupDaily(long now) {
        if (now - prefs.lastCleanup() < 24 * 3600000L) return;
        prefs.setLastCleanup(now);
        int y = prefs.keepYears();
        if (y <= 0) return;
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(now); c.add(Calendar.YEAR, -y);
        db.deleteBefore(c.getTimeInMillis());
    }

    // ── 지도 위 작은 표시 ───────────────────────────────────────────────────

    static String purposeName(String p) {
        return Prefs.COMMUTE.equals(p) ? "출퇴근" : Prefs.PERSONAL.equals(p) ? "비업무" : "업무";
    }
    static int purposeColor(String p) {
        return Prefs.COMMUTE.equals(p) ? 0xFFFFB020 : Prefs.PERSONAL.equals(p) ? 0xFF9AA5B5 : 0xFF3DDC84;
    }

    private float unit() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.min(m.widthPixels, m.heightPixels) / 720f;
    }
    private int u(float v) { return Math.round(v * unit()); }

    private void updateChip() {
        Db.Trip t = current;
        if (t == null || !prefs.overlayOn()) { hideChip(); return; }
        if (chipPanel == null) showChip();
        if (chip == null) return;
        chip.setText(String.format(java.util.Locale.US, "●  %s · %.1f km", purposeName(t.purpose), t.movedKm()));
        chip.setTextColor(Color.WHITE);
        android.text.SpannableString sp = new android.text.SpannableString(chip.getText());
        sp.setSpan(new android.text.style.ForegroundColorSpan(purposeColor(t.purpose)), 0, 1, 0);
        chip.setText(sp);
    }

    private void showChip() {
        chipPanel = new DragPanel(this);
        chipPanel.setOrientation(LinearLayout.VERTICAL);
        chipPanel.setUnit(unit());
        float k = prefs.chipScale();                     // 작게 1 · 중간 1.35 · 크게 1.7 (용도 선택칸은 그대로)
        chip = new TextView(this);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(15 * k));
        chip.setTypeface(null, Typeface.BOLD);
        chip.setPadding(u(14 * k), u(8 * k), u(14 * k), u(8 * k));
        chip.setBackgroundDrawable(round(0xE611161C, 12 * k));
        chip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pick.setVisibility(pick.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); scheduleHide(); }
        });
        chipPanel.addView(chip);

        pick = new LinearLayout(this);
        pick.setOrientation(LinearLayout.HORIZONTAL);
        pick.setBackgroundDrawable(round(0xF211161C, 14));
        pick.setPadding(u(6), u(6), u(6), u(6));
        for (final String p : new String[] { Prefs.BIZ, Prefs.COMMUTE, Prefs.PERSONAL }) {
            TextView b = new TextView(this);
            b.setText(purposeName(p));
            b.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(16));
            b.setTypeface(null, Typeface.BOLD);
            b.setTextColor(purposeColor(p));
            b.setGravity(Gravity.CENTER);
            b.setPadding(u(18), u(12), u(18), u(12));
            b.setBackgroundDrawable(round(0xFF1F2832, 10));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { setPurpose(p); pick.setVisibility(View.GONE); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(u(3), 0, u(3), 0);
            pick.addView(b, lp);
        }
        pick.setVisibility(View.GONE);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.setMargins(0, u(6), 0, 0);
        chipPanel.addView(pick, plp);

        final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26 ? 2038 : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.LEFT | Gravity.TOP;
        lp.x = u(prefs.chipX()); lp.y = u(prefs.chipY());
        try { wm.addView(chipPanel, lp); } catch (Exception e) { chipPanel = null; chip = null; return; }
        final int[] start = { Integer.MIN_VALUE, 0 };
        chipPanel.setOnDrag(new DragPanel.OnDrag() {
            public void onDrag(int dx, int dy, boolean done) {
                if (start[0] == Integer.MIN_VALUE) { start[0] = lp.x; start[1] = lp.y; }
                lp.x = start[0] + dx; lp.y = start[1] + dy;
                try { wm.updateViewLayout(chipPanel, lp); } catch (Exception ignored) {}
                if (done) { prefs.setChip(Math.round(lp.x / unit()), Math.round(lp.y / unit())); start[0] = Integer.MIN_VALUE; }
            }
        });
    }

    private final Runnable hidePick = new Runnable() { public void run() { if (pick != null) pick.setVisibility(View.GONE); } };
    private void scheduleHide() { ui.removeCallbacks(hidePick); ui.postDelayed(hidePick, 5000); }

    private void setPurpose(final String p) {
        bg.post(new Runnable() { public void run() {
            Db.Trip t = db.openTrip();
            if (t == null) return;
            t.purpose = p; db.update(t); current = t;
            ui.post(new Runnable() { public void run() { updateChip(); } });
        } });
    }

    private void hideChip() {
        if (chipPanel != null) { try { wm.removeView(chipPanel); } catch (Exception ignored) {} }
        chipPanel = null; chip = null; pick = null;
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(u(r)); g.setStroke(Math.max(1, u(1)), 0x22FFFFFF);
        return g;
    }
}
