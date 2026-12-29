package kr.danmuji.drivelog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 운행기록부 화면.  [왼쪽 탭] 지금 운행 · 기록 · 내보내기 · 장소 · 설정 · 차량 상태
 */
public class MainActivity extends Activity {

    private Prefs prefs;
    private Db db;
    private LinearLayout root, rail;
    private ScrollView scroll;
    private String tab = "now";
    private int monthOffset = 0;
    private final Handler ui = new Handler();

    private static final int BG = 0xFF0F141A, RAIL = 0xFF0B0F14, CARD = 0xFF161D25, SEGBG = 0xFF0E141B,
            TXT = 0xFFE8EDF4, DIM = 0xFF8A97A8, ON = 0xFF24364A, LINE = 0xFF232C37, ACCENT = 0xFF2BB3FF, BIZ = 0xFF3DDC84;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        db = Db.get(this);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setBackgroundColor(BG);
        int w = getResources().getDisplayMetrics().widthPixels;
        rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setBackgroundColor(RAIL);
        rail.setPadding(dp(10), dp(16), dp(10), dp(16));
        outer.addView(rail, new LinearLayout.LayoutParams(Math.round(w * 0.11f), ViewGroup.LayoutParams.MATCH_PARENT));
        scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(18), dp(24), dp(24));
        scroll.addView(root);
        outer.addView(scroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        setContentView(outer);
        startService(new Intent(this, TripService.class));
        renderRail();
        render();
    }

    @Override protected void onResume() { super.onResume(); ui.post(live); suggestSpot(); }

    private boolean suggested;
    /** 앱을 열 때 한 번: 자주 도착하는 곳을 장소로 등록할지 묻습니다. */
    private void suggestSpot() {
        if (suggested) return;
        suggested = true;
        new Thread(new Runnable() { public void run() {
            final double[] s = Where.frequentSpot(db.between(0, Long.MAX_VALUE), db.places(), prefs.dismissedSpots());
            if (s == null) return;
            final String dong = Where.dong(MainActivity.this, s[0], s[1]);
            ui.post(new Runnable() { public void run() {
                if (isFinishing()) return;
                final String key = String.format(Locale.US, "%.5f,%.5f", s[0], s[1]);
                new AlertDialog.Builder(MainActivity.this, AlertDialog.THEME_HOLO_DARK)
                        .setTitle("자주 가는 곳")
                        .setMessage((dong == null ? key : dong) + " 에 " + (int) s[2] + "번 도착했습니다.\n장소로 등록하면 기록과 양식에 이 이름으로 나옵니다.")
                        .setPositiveButton("이름 붙이기", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                            ask("장소 이름 (예: 회사, ○○거래처)", "", InputType.TYPE_CLASS_TEXT, new Answer() { public void on(String name) {
                                if (name.length() == 0) return;
                                db.addPlace(name, s[0], s[1], 200); toast("「" + name + "」 등록"); render();
                            } });
                        } })
                        .setNegativeButton("묻지 않기", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { prefs.addDismissedSpot(key); } })
                        .setNeutralButton("나중에", null).show();
            } });
        } }).start();
    }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(live); }

    /** 「지금 운행」 탭은 5초마다 새로 그립니다. */
    private final Runnable live = new Runnable() {
        public void run() { if ("now".equals(tab)) render(); ui.postDelayed(this, 5000); }
    };

    private void refreshService() {
        Intent i = new Intent(this, TripService.class);
        i.setAction(TripService.ACTION_REFRESH);
        try { startService(i); } catch (Exception ignored) {}
    }

    // ── 탭 ──────────────────────────────────────────────────────────────────

    private void renderRail() {
        rail.removeAllViews();
        TextView n = text("운행기록부", 15, Color.WHITE, true);
        n.setPadding(dp(6), 0, 0, dp(14));
        rail.addView(n);
        railTab("now", "지금 운행");
        railTab("log", "기록");
        railTab("export", "내보내기");
        railTab("places", "장소");
        railTab("settings", "설정");
        rail.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        railTab("car", "차량 상태");
    }

    private void railTab(final String id, String label) {
        TextView t = text(label, 14, id.equals(tab) ? Color.WHITE : DIM, true);
        if (id.equals(tab)) t.setBackgroundDrawable(round(0xFF1B2734, 12, 0));
        t.setPadding(dp(12), dp(13), dp(8), dp(13));
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { tab = id; renderRail(); render(); scroll.scrollTo(0, 0); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(2));
        rail.addView(t, lp);
    }

    private void render() {
        root.removeAllViews();
        if ("now".equals(tab)) pageNow();
        else if ("log".equals(tab)) pageLog();
        else if ("export".equals(tab)) pageExport();
        else if ("places".equals(tab)) pagePlaces();
        else if ("settings".equals(tab)) pageSettings();
        else pageCar();
    }

    // ── 지금 운행 ───────────────────────────────────────────────────────────

    private static final SimpleDateFormat HM = new SimpleDateFormat("HH:mm", Locale.KOREA);
    private static final SimpleDateFormat MDHM = new SimpleDateFormat("MM-dd (E) HH:mm", Locale.KOREA);

    private void pageNow() {
        final Db.Trip t = db.openTrip();
        if (!prefs.recordOn()) {
            head("운행 기록이 꺼져 있습니다", "켜면 다음 시동부터 자동으로 기록합니다");
            quickSwitches();
            return;
        }
        if (t == null) {
            head("운행 중이 아닙니다", "시동을 걸면 자동으로 기록을 시작합니다");
            Db.Trip last = db.lastClosed();
            if (last != null) {
                LinearLayout c = card();
                row(c, "마지막 운행", MDHM.format(new Date(last.startTs)) + " – " + HM.format(new Date(last.endTs)), valueText(km(last)));
                row(c, "출발 → 도착", where(last.startLat, last.startLon) + " → " + where(last.endLat, last.endLon), tag(last.purpose));
            }
            quickSwitches();
            hint("기록이 시작되지 않으면 「차량 상태」 탭에서 시동 상태(power)와 누적 주행거리(odometer)가 읽히는지 확인하세요.");
            return;
        }
        head("지금 운행 중", "시동을 끄면 자동으로 저장합니다");
        LinearLayout g = hbox();
        g.addView(bigCard("출발", HM.format(new Date(t.startTs)), where(t.startLat, t.startLon) + (t.startOdo >= 0 ? " · 계기판 " + Usb.odo(t.startOdo) + " km" : "")),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        g.addView(bigCard("지금까지 주행", Usb.km1(t.movedKm()) + " km", ((t.endTs - t.startTs) / 60000) + "분 · " + (t.odoOk() ? "계기판 기준" : "GPS 기준")),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(g);
        group("이번 운행 용도");
        LinearLayout c = card();
        row(c, "용도", "도착 뒤에도 「기록」 탭에서 고칠 수 있어요", purposeSeg(t.purpose, new Pick() {
            public void on(String v) { Db.Trip o = db.openTrip(); if (o != null) { o.purpose = v; db.update(o); } }
        }));
        row(c, "비고", t.memo.length() == 0 ? "눌러서 적기 (예: 거래처 방문)" : t.memo, smallBtn("적기", new View.OnClickListener() {
            public void onClick(View v) {
                ask("비고", t.memo, InputType.TYPE_CLASS_TEXT, new Answer() {
                    public void on(String s) { Db.Trip o = db.openTrip(); if (o != null) { o.memo = s; db.update(o); } render(); }
                });
            }
        }));
        quickSwitches();
    }

    /** 「지금 운행」 탭 아래 켜고 끄기 두 개 (설정 탭과 같은 값). */
    private void quickSwitches() {
        group("켜고 끄기");
        LinearLayout c = card();
        recordRow(c);
        overlayRow(c);
    }
    private void recordRow(LinearLayout c) {
        row(c, "운행 기록", "끄면 기록하지 않습니다. 운행 중에 끄면 거기까지 저장합니다", toggle(prefs.recordOn(), new OnToggle() {
            public void on(boolean v) { prefs.setRecordOn(v); refreshService(); render(); } }));
    }
    private void overlayRow(LinearLayout c) {
        row(c, "지도 위 운행 표시", "운행 중 떠 있는 「● 업무 · 3.2 km」 표시", toggle(prefs.overlayOn(), new OnToggle() {
            public void on(boolean v) { prefs.setOverlayOn(v); refreshService(); } }));
        chipSizeRow(c);
    }
    private void chipSizeRow(LinearLayout c) {
        row(c, "표시 크기", null, seg(new String[] { "작게", "중간", "크게" }, new String[] { "s", "m", "l" }, prefs.chipSize(), new Pick() {
            public void on(String v) { prefs.setChipSize(v); refreshService(); } }));
    }

    private View bigCard(String label, String big, String sub) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundDrawable(round(CARD, 14, LINE));
        c.setPadding(dp(18), dp(14), dp(18), dp(14));
        c.addView(text(label, 12, DIM, true));
        c.addView(text(big, 34, Color.WHITE, true));
        c.addView(text(sub, 12, DIM, false));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, 0, dp(12), dp(12));
        wrap.addView(c, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    // ── 기록 ────────────────────────────────────────────────────────────────

    private void pageLog() {
        long[] m = Usb.month(monthOffset);
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(m[0]);
        String title = cal.get(Calendar.YEAR) + "년 " + (cal.get(Calendar.MONTH) + 1) + "월";
        List<Db.Trip> trips = db.between(m[0], m[1]);
        double total = 0, biz = 0, com = 0;
        for (Db.Trip t : trips) {
            double k = t.km(); total += k;
            if (Prefs.BIZ.equals(t.purpose)) biz += k; else if (Prefs.COMMUTE.equals(t.purpose)) com += k;
        }
        LinearLayout top = hbox();
        LinearLayout titles = new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text(title, 19, Color.WHITE, true));
        titles.addView(text("운행 " + trips.size() + "회 · 줄을 누르면 용도·비고를 고칩니다", 12, DIM, false));
        top.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(smallBtn("◀", new View.OnClickListener() { public void onClick(View v) { monthOffset--; render(); } }));
        top.addView(smallBtn("이번 달", new View.OnClickListener() { public void onClick(View v) { monthOffset = 0; render(); } }));
        top.addView(smallBtn("▶", new View.OnClickListener() { public void onClick(View v) { if (monthOffset < 0) monthOffset++; render(); } }));
        top.setPadding(0, 0, 0, dp(12));
        root.addView(top);

        LinearLayout sum = card();
        row(sum, "총 주행", null, valueText(Usb.km1(total) + " km"));
        row(sum, "업무용 (출퇴근 " + Usb.km1(com) + " + 일반 " + Usb.km1(biz) + ")", null, valueText(Usb.km1(com + biz) + " km"));
        row(sum, "업무 사용 비율", null, valueText(total > 0 ? String.format(Locale.US, "%.1f%%", (com + biz) * 100 / total) : "-"));

        LinearLayout list = card();
        if (trips.isEmpty()) row(list, "기록이 없습니다", null, null);
        for (int i = trips.size() - 1; i >= 0; i--) {
            final Db.Trip t = trips.get(i);
            LinearLayout r = row(list, MDHM.format(new Date(t.startTs)) + " – " + HM.format(new Date(t.endTs)) + (t.open ? "  (운행 중)" : ""),
                    where(t.startLat, t.startLon) + " → " + where(t.endLat, t.endLon)
                            + (t.startOdo >= 0 ? "   ·   " + Usb.odo(t.startOdo) + " → " + Usb.odo(t.endOdo) + " km" : "")
                            + (t.memo.length() > 0 ? "   ·   " + t.memo : ""), null);
            LinearLayout right = hbox();
            right.addView(valueText(km(t)));
            right.addView(tag(t.purpose));
            r.addView(right);
            r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { editTrip(t); } });
        }
    }

    private void editTrip(final Db.Trip t) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        final String[] chosen = { t.purpose };
        box.addView(purposeSeg(t.purpose, new Pick() { public void on(String v) { chosen[0] = v; } }));
        final EditText memo = new EditText(this);
        memo.setText(t.memo); memo.setHint("비고"); memo.setSingleLine(true);
        box.addView(memo);
        new AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK)
                .setTitle(MDHM.format(new Date(t.startTs)) + " · " + km(t))
                .setView(box)
                .setPositiveButton("저장", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { t.purpose = chosen[0]; t.memo = memo.getText().toString().trim(); db.update(t); render(); }
                })
                .setNeutralButton("이 운행 지우기", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { if (!t.open) { db.delete(t.id); render(); } }
                })
                .setNegativeButton("취소", null).show();
    }

    // ── 내보내기 ────────────────────────────────────────────────────────────

    private int exportRange = 0;   // 0 이번 달, -1 지난달, 1 올해
    private TextView exportStatus;

    private void pageExport() {
        head("내보내기", "국세청 「업무용승용차 운행기록부」 양식으로 USB 에 저장합니다");
        LinearLayout c = card();
        row(c, "기간", "올해·지난해는 1년치를 한 파일로, 맨 아래에 연간 업무사용비율", seg(new String[] { "이번 달", "지난달", "올해", "지난해" }, new String[] { "0", "-1", "1", "2" }, "" + exportRange, new Pick() {
            public void on(String v) { exportRange = Integer.parseInt(v); }
        }));
        row(c, "USB 로 저장", "USB 의 " + Usb.FOLDER + " 폴더에 양식 CSV 와 운행별 기록 CSV 를 씁니다 (엑셀에서 열림)", smallBtn("저장", new View.OnClickListener() {
            public void onClick(View v) { doExport(); }
        }));
        exportStatus = text("", 12, DIM, false);
        exportStatus.setPadding(dp(18), 0, dp(18), dp(12));
        c.addView(exportStatus);
        group("백업");
        LinearLayout b = card();
        row(b, "지금 백업", "전체 기록과 장소를 USB 에 " + Usb.BACKUP + " 로 저장", smallBtn("백업", new View.OnClickListener() {
            public void onClick(View v) { work("백업 중…", new Job() { public String run() throws Exception { return "저장함: " + Usb.backup(MainActivity.this).getPath(); } }); }
        }));
        row(b, "백업에서 되살리기", "USB 백업 파일에서 없는 기록만 되살립니다", smallBtn("되살리기", new View.OnClickListener() {
            public void onClick(View v) { work("되살리는 중…", new Job() { public String run() throws Exception { return "운행 " + Usb.restore(MainActivity.this) + "건을 되살렸습니다"; } }); }
        }));
        hint("하루에 여러 번 운행하면 양식에는 날짜별로 합쳐 적고, 운행별 기록은 별도 파일로 함께 저장합니다.");
    }

    private void doExport() {
        final long from, to; final String title;
        if (exportRange == 1 || exportRange == 2) {
            Calendar c = Calendar.getInstance(); int y = c.get(Calendar.YEAR) - (exportRange == 2 ? 1 : 0);
            c.clear(); c.set(y, 0, 1); from = c.getTimeInMillis(); c.set(y + 1, 0, 1); to = c.getTimeInMillis(); title = y + "년";
        } else {
            long[] m = Usb.month(exportRange); from = m[0]; to = m[1];
            Calendar c = Calendar.getInstance(); c.setTimeInMillis(from);
            title = String.format(Locale.US, "%d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1);
        }
        work("저장 중…", new Job() {
            public String run() throws Exception {
                StringBuilder b = new StringBuilder("저장함:");
                for (File f : Usb.export(MainActivity.this, from, to, title)) b.append("\n").append(f.getPath());
                return b.toString();
            }
        });
    }

    private interface Job { String run() throws Exception; }

    private void work(String doing, final Job job) {
        if (exportStatus != null) { exportStatus.setText(doing); exportStatus.setTextColor(DIM); }
        new Thread(new Runnable() { public void run() {
            String msg; boolean ok = true;
            try { msg = job.run(); } catch (Exception e) { msg = "실패: " + e.getMessage(); ok = false; }
            final String m = msg; final boolean fine = ok;
            ui.post(new Runnable() { public void run() {
                if (exportStatus != null) { exportStatus.setText(m); exportStatus.setTextColor(fine ? BIZ : 0xFFFF9E8C); }
            } });
        } }).start();
    }

    // ── 장소 ────────────────────────────────────────────────────────────────

    private int newRadius = 300;

    private void pagePlaces() {
        head("장소", "등록한 장소 반경 안이면 출발·도착지에 이름이 붙습니다 (없으면 행정동 이름)");
        LinearLayout c = card();
        row(c, "반경", null, seg(new String[] { "200m", "300m", "500m" }, new String[] { "200", "300", "500" }, "" + newRadius, new Pick() {
            public void on(String v) { newRadius = Integer.parseInt(v); }
        }));
        row(c, "지금 위치를 장소로 저장", "예) 집, 회사, 분당 센터", smallBtn("저장", new View.OnClickListener() {
            public void onClick(View v) {
                final Location l = lastLocation();
                if (l == null) { toast("GPS 위치가 아직 없습니다"); return; }
                ask("장소 이름", "", InputType.TYPE_CLASS_TEXT, new Answer() {
                    public void on(String s) { if (s.length() > 0) { db.addPlace(s, l.getLatitude(), l.getLongitude(), newRadius); render(); } }
                });
            }
        }));
        LinearLayout list = card();
        List<Db.Place> ps = db.places();
        if (ps.isEmpty()) row(list, "등록한 장소가 없습니다", null, null);
        for (final Db.Place p : ps) {
            row(list, p.name, String.format(Locale.US, "%.5f, %.5f · 반경 %dm · %s", p.lat, p.lon, p.radius,
                    nz(Where.dong(this, p.lat, p.lon))), smallBtn("지우기", new View.OnClickListener() {
                public void onClick(View v) { db.deletePlace(p.id); render(); }
            }));
        }
        hint("행정동 이름은 대한민국 안의 좌표만 지원합니다. 국외에서는 좌표로 표시됩니다.\n"
                + "행정동 데이터: admdongkor(vuski) 2026-10-01 행정동 경계(CC BY 4.0), 원자료 통계청 SGIS(공공누리 제1유형).");
    }

    private Location lastLocation() {
        try { return ((LocationManager) getSystemService(Context.LOCATION_SERVICE)).getLastKnownLocation(LocationManager.GPS_PROVIDER); }
        catch (Exception e) { return null; }
    }

    // ── 설정 ────────────────────────────────────────────────────────────────

    private void pageSettings() {
        head("설정", "양식에 들어갈 정보와 기록 규칙");
        group("양식 정보");
        LinearLayout a = card();
        inputRow(a, "법인명(상호)", prefs.company(), new Answer() { public void on(String s) { prefs.setCompany(s); } });
        inputRow(a, "사업자등록번호", prefs.bizNo(), new Answer() { public void on(String s) { prefs.setBizNo(s); } });
        inputRow(a, "부서", prefs.dept(), new Answer() { public void on(String s) { prefs.setDept(s); } });
        inputRow(a, "성명", prefs.user(), new Answer() { public void on(String s) { prefs.setUser(s); } });
        inputRow(a, "자동차등록번호", prefs.carNo(), new Answer() { public void on(String s) { prefs.setCarNo(s); } });

        group("기록 규칙");
        LinearLayout r = card();
        recordRow(r);
        row(r, "기본 용도", null, purposeSeg(prefs.defaultPurpose(), new Pick() { public void on(String v) { prefs.setDefaultPurpose(v); } }));
        row(r, "주말은 비업무로", null, toggle(prefs.weekendPersonal(), new OnToggle() { public void on(boolean v) { prefs.setWeekendPersonal(v); } }));
        row(r, "출퇴근 시간대 자동 분류", "평일 이 시간에 시작한 운행은 출·퇴근용", toggle(prefs.commuteAuto(), new OnToggle() { public void on(boolean v) { prefs.setCommuteAuto(v); } }));
        timeRow(r, "  출근", "am");
        timeRow(r, "  퇴근", "pm");
        row(r, "짧은 운행 버리기", "이 거리 미만은 기록하지 않음", seg(new String[] { "0.3km", "0.5km", "1km" }, new String[] { "3", "5", "10" }, "" + prefs.minDist10(), new Pick() {
            public void on(String v) { prefs.setMinDist10(Integer.parseInt(v)); } }));
        row(r, "이어 붙이기", "시동 끈 뒤 이 시간 안에 다시 켜면 같은 운행", seg(new String[] { "5분", "10분", "15분", "30분" }, new String[] { "5", "10", "15", "30" }, "" + prefs.mergeMin(), new Pick() {
            public void on(String v) { prefs.setMergeMin(Integer.parseInt(v)); } }));
        row(r, "출발·도착 시간과 위치 기록", "지나간 경로는 기록하지 않습니다", toggle(prefs.locationOn(), new OnToggle() {
            public void on(boolean v) { prefs.setLocationOn(v); refreshService(); } }));

        group("화면");
        LinearLayout s = card();
        row(s, "지도 위 운행 표시", "운행 중 작은 표시 (누르면 용도 변경, 2초 꾹 눌러 이동)", toggle(prefs.overlayOn(), new OnToggle() {
            public void on(boolean v) { prefs.setOverlayOn(v); refreshService(); } }));
        chipSizeRow(s);

        group("보관 · 백업");
        LinearLayout k = card();
        row(k, "기록 보관 기간", "지난 기록은 자동으로 지웁니다", seg(new String[] { "5년", "7년", "지우지 않음" }, new String[] { "5", "7", "0" }, "" + prefs.keepYears(), new Pick() {
            public void on(String v) { prefs.setKeepYears(Integer.parseInt(v)); } }));
        row(k, "USB 자동 백업", "운행이 끝날 때마다 USB 가 꽂혀 있으면 백업", toggle(prefs.autoBackup(), new OnToggle() { public void on(boolean v) { prefs.setAutoBackup(v); } }));
        row(k, "월초 내보내기 안내", "새 달 첫 운행에 한 번 알림", toggle(prefs.monthReminder(), new OnToggle() { public void on(boolean v) { prefs.setMonthReminder(v); } }));
    }

    private void timeRow(LinearLayout card, String label, final String key) {
        LinearLayout l = hbox();
        final TextView v = text(timeText(key), 14, TXT, true);
        v.setMinWidth(dp(120)); v.setGravity(Gravity.CENTER);
        l.addView(smallBtn("−", new View.OnClickListener() { public void onClick(View x) { shift(key, -30); v.setText(timeText(key)); } }));
        l.addView(v);
        l.addView(smallBtn("+", new View.OnClickListener() { public void onClick(View x) { shift(key, 30); v.setText(timeText(key)); } }));
        row(card, label, "시작 시각을 30분씩 옮깁니다", l);
    }

    private String timeText(String key) {
        int a = "am".equals(key) ? prefs.amFrom() : prefs.pmFrom(), b = "am".equals(key) ? prefs.amTo() : prefs.pmTo();
        return String.format(Locale.US, "%02d:%02d – %02d:%02d", a / 60, a % 60, b / 60, b % 60);
    }

    private void shift(String key, int d) {
        if ("am".equals(key)) {
            int len = prefs.amTo() - prefs.amFrom(); int f = Math.max(0, Math.min(1439 - len, prefs.amFrom() + d));
            prefs.setAmFrom(f); prefs.setAmTo(f + len);
        } else {
            int len = prefs.pmTo() - prefs.pmFrom(); int f = Math.max(0, Math.min(1439 - len, prefs.pmFrom() + d));
            prefs.setPmFrom(f); prefs.setPmTo(f + len);
        }
    }

    private void inputRow(LinearLayout card, final String label, String value, final Answer a) {
        row(card, label, value.length() == 0 ? "눌러서 입력" : value, null).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String cur = "법인명(상호)".equals(label) ? prefs.company() : "사업자등록번호".equals(label) ? prefs.bizNo()
                        : "부서".equals(label) ? prefs.dept() : "성명".equals(label) ? prefs.user() : prefs.carNo();
                ask(label, cur, InputType.TYPE_CLASS_TEXT, new Answer() { public void on(String s) { a.on(s); render(); } });
            }
        });
    }

    // ── 차량 상태 ───────────────────────────────────────────────────────────

    private TextView carText;

    private void pageCar() {
        head("차량 상태", "이 차에서 값이 읽히는지 확인합니다");
        LinearLayout c = card();
        row(c, "다시 읽기", "HMG-API 와 GPS 에서 지금 값을 읽습니다", smallBtn("읽기", new View.OnClickListener() {
            public void onClick(View v) { readCar(); } }));
        carText = text("읽는 중…", 13, TXT, false);
        carText.setLineSpacing(dp(4), 1f);
        carText.setPadding(dp(18), dp(6), dp(18), dp(14));
        c.addView(carText);
        hint("odometer 에 소수점이 보이면 0.1km 단위로, 정수만 보이면 1km 단위로 기록됩니다. odometer 가 「-」 이면 GPS 거리로 대신 기록합니다.");
        readCar();
    }

    private void readCar() {
        new Thread(new Runnable() { public void run() {
            final String raw = Car.raw();
            final String direct = DirectCar.test();
            final Location l = lastLocation();
            ui.post(new Runnable() { public void run() {
                if (carText == null) return;
                String gps = l == null ? "GPS = 아직 위치 없음"
                        : String.format(Locale.US, "GPS = %.5f, %.5f (±%.0fm) · %s", l.getLatitude(), l.getLongitude(), l.getAccuracy(),
                          nz(Where.label(MainActivity.this, db.places(), l.getLatitude(), l.getLongitude())));
                carText.setText(raw + "\n" + gps + "\n\n" + direct);
            } });
        } }).start();
    }

    // ── 공통 부품 ───────────────────────────────────────────────────────────

    private String where(double lat, double lon) {
        String s = Where.label(this, db.places(), lat, lon);
        return s.length() == 0 ? "위치 없음" : s;
    }
    private static String nz(String s) { return s == null ? "" : s; }
    private static String km(Db.Trip t) { return Usb.km1(t.km()) + " km"; }

    private void head(String title, String sub) {
        root.addView(text(title, 19, Color.WHITE, true));
        TextView s = text(sub, 12, DIM, false);
        s.setPadding(0, dp(2), 0, dp(14));
        root.addView(s);
    }
    private void group(String s) { TextView t = text(s, 12, DIM, true); t.setPadding(dp(4), dp(4), 0, dp(6)); root.addView(t); }
    private void hint(String s) { TextView t = text(s, 11, 0xFF647182, false); t.setPadding(dp(4), 0, dp(4), dp(12)); root.addView(t); }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundDrawable(round(CARD, 14, LINE));
        c.setPadding(0, dp(2), 0, dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(12));
        root.addView(c, lp);
        return c;
    }

    private LinearLayout row(LinearLayout card, String title, String desc, View control) {
        if (card.getChildCount() > 0) { View l = new View(this); l.setBackgroundColor(LINE); card.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)); }
        LinearLayout r = hbox();
        r.setMinimumHeight(dp(54));
        r.setPadding(dp(18), dp(10), dp(14), dp(10));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 14, TXT, true));
        if (desc != null) { TextView d = text(desc, 11, DIM, false); d.setPadding(0, dp(2), 0, 0); texts.addView(d); }
        r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (control != null) r.addView(control);
        card.addView(r);
        return r;
    }

    private LinearLayout hbox() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); if (bold) t.setTypeface(null, Typeface.BOLD); return t;
    }
    private TextView valueText(String s) { TextView t = text(s, 15, Color.WHITE, true); t.setPadding(dp(10), 0, dp(6), 0); return t; }

    private TextView tag(String purpose) {
        TextView t = text(TripService.purposeName(purpose), 12, TripService.purposeColor(purpose), true);
        t.setBackgroundDrawable(round(0xFF1F2832, 8, 0));
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        return t;
    }

    private GradientDrawable round(int color, int r, int stroke) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(dp(1), stroke); return g;
    }

    private TextView smallBtn(String label, View.OnClickListener l) {
        TextView b = text(label, 14, 0xFFCFD8E3, true);
        b.setGravity(Gravity.CENTER); b.setMinWidth(dp(40));
        b.setBackgroundDrawable(round(0xFF1F2832, 10, 0));
        b.setPadding(dp(12), dp(9), dp(12), dp(9));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), 0, 0, 0); b.setLayoutParams(lp);
        return b;
    }

    private interface Pick { void on(String v); }
    private interface Answer { void on(String s); }
    private interface OnToggle { void on(boolean v); }

    private LinearLayout seg(String[] labels, final String[] values, String current, final Pick pick) {
        LinearLayout l = hbox();
        l.setBackgroundDrawable(round(SEGBG, 10, 0));
        l.setPadding(dp(3), dp(3), dp(3), dp(3));
        final TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final String v = values[i];
            final TextView t = text(labels[i], 13, DIM, true);
            items[i] = t; t.setGravity(Gravity.CENTER);
            mark(t, v.equals(current));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { for (TextView o : items) mark(o, o == t); pick.on(v); } });
            l.addView(t);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, 0, 0); l.setLayoutParams(lp);
        return l;
    }
    private void mark(TextView t, boolean sel) {
        t.setTextColor(sel ? Color.WHITE : DIM);
        t.setBackgroundDrawable(sel ? round(ON, 8, 0) : null);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
    }
    private LinearLayout purposeSeg(String cur, Pick p) {
        return seg(new String[] { "일반 업무", "출퇴근", "비업무" }, new String[] { Prefs.BIZ, Prefs.COMMUTE, Prefs.PERSONAL }, cur, p);
    }

    private View toggle(boolean value, final OnToggle cb) {
        final Toggle t = new Toggle(this, value);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { t.set(!t.on); cb.on(t.on); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(52), dp(30));
        lp.setMargins(dp(10), 0, 0, 0); t.setLayoutParams(lp);
        return t;
    }

    private static final class Toggle extends View {
        boolean on; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF r = new RectF();
        Toggle(Context c, boolean on) { super(c); this.on = on; setClickable(true); }
        void set(boolean v) { on = v; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = h / 2f;
            p.setColor(on ? ACCENT : 0xFF3A4552); r.set(0, 0, w, h); c.drawRoundRect(r, rad, rad, p);
            p.setColor(Color.WHITE); c.drawCircle(on ? w - rad : rad, rad, rad - h * 0.1f, p);
        }
    }

    private void ask(String title, String value, int type, final Answer a) {
        final EditText e = new EditText(this);
        e.setText(value); e.setInputType(type); e.setSingleLine(true);
        new AlertDialog.Builder(this, AlertDialog.THEME_HOLO_DARK).setTitle(title).setView(e)
                .setPositiveButton("확인", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { a.on(e.getText().toString().trim()); } })
                .setNegativeButton("취소", null).show();
    }

    private void toast(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show(); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
