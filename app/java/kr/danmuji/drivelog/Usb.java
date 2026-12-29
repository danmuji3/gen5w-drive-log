package kr.danmuji.drivelog;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.SyncFailedException;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * USB 내보내기·백업.
 * USB 의 «Gen5W-DriveLog» 폴더는 HMG-API 가 알려 줍니다 (mod.json "usb"). 폴더가 아직 없으면 /storage/usbN 을 직접 찾아 만들고, 못 찾으면 null.
 * 파일은 엑셀에서 한글이 깨지지 않게 UTF-8 BOM 을 붙인 CSV 로 씁니다.
 */
public final class Usb {
    private Usb() {}

    public static final String FOLDER = "Gen5W-DriveLog";
    static final String BACKUP = "drivelog-backup.csv";

    /** HMG-API 가 알려 준 USB 폴더 (없으면 null). 블로킹. */
    public static File folder() {
        try {
            String[] r = Daemon.call("usb");
            for (String line : r[1].split("\n")) {
                String p = line.trim();
                if (p.startsWith("/") && p.endsWith(FOLDER)) {
                    File f = new File(p);
                    if (!f.exists()) f.mkdirs();
                    if (f.isDirectory()) return f;
                }
            }
            for (String line : r[1].split("\n")) {          // 폴더 이름이 다르게 와도 첫 경로를 씀
                String p = line.trim();
                if (p.startsWith("/")) { File f = new File(p); f.mkdirs(); if (f.isDirectory()) return f; }
            }
        } catch (Exception ignored) {}
        // HMG-API 는 USB 에 폴더가 이미 있을 때만 알려 줍니다. 없으면 꽂힌 USB 를 직접 찾아 폴더를 만들어 봅니다.
        for (String m : MOUNTS) {
            File root = new File(m);
            if (!root.isDirectory() || !mounted(m)) continue;     // 빈 자리(꽂힌 USB 없음)에는 만들지 않음
            File f = new File(root, FOLDER);
            if (!f.exists()) f.mkdirs();
            if (f.isDirectory()) return f;
        }
        return null;
    }

    static final String[] MOUNTS = { "/storage/usb0", "/storage/usb1", "/storage/usb2" };

    /** /proc/mounts 에 그 USB 자리(또는 /mnt/media_rw 쪽 같은 이름)가 있으면 꽂혀 있는 것. */
    static boolean mounted(String m) {
        String name = m.substring(m.lastIndexOf('/') + 1);
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream("/proc/mounts"), "UTF-8"));
            try {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.contains(" " + m + " ") || line.contains(" /mnt/media_rw/" + name + " ")) return true;
                }
            } finally { r.close(); }
        } catch (Exception ignored) {}
        return false;
    }

    /** USB 폴더를 못 찾았을 때 안내. */
    static String noUsb() {
        return "USB 가 꽂혀 있지 않거나 USB 에 폴더를 만들 수 없습니다. PC 에서 USB 맨 위에 " + FOLDER + " 폴더를 만들어 꽂아 주세요";
    }

    static String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    static String km1(double v) { return String.format(Locale.US, "%.1f", v); }
    static String odo(double v) { return v < 0 ? "" : (v == Math.floor(v) ? String.valueOf((long) v) : km1(v)); }

    private static Writer open(File f) throws Exception {
        final FileOutputStream o = new FileOutputStream(f);
        o.write(new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF });
        return new OutputStreamWriter(o, "UTF-8") {
            @Override public void close() throws IOException {
                // USB(FAT)는 쓴 내용을 메모리에 모아 두었다 나중에 씁니다. 닫을 때 바로 써 두어야
                // 저장 직후 USB 를 빼도 0바이트 파일이 되지 않습니다.
                try {
                    flush();
                    try { o.getFD().sync(); } catch (SyncFailedException ignored) {}
                } finally {
                    super.close();
                }
            }
        };
    }

    // ── 국세청 양식 ─────────────────────────────────────────────────────────

    /** [from,to) 기간을 국세청 업무용승용차 운행기록부 양식 + 운행별 원본으로 저장. 저장한 파일 이름들. */
    public static List<File> export(Context c, long from, long to, String title) throws Exception {
        File dir = folder();
        if (dir == null) throw new Exception(noUsb());
        Prefs p = new Prefs(c);
        List<Db.Trip> trips = Db.get(c).between(from, to);
        List<Db.Place> places = Db.get(c).places();
        List<File> out = new ArrayList<File>();

        // 1) 양식: 날짜별 한 줄
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd(E)", Locale.KOREA);
        Map<String, double[]> rows = new LinkedHashMap<String, double[]>();   // before, after, dist, commute, biz
        Map<String, StringBuilder> memos = new LinkedHashMap<String, StringBuilder>();
        double total = 0, totalBiz = 0;
        for (Db.Trip t : trips) {
            String d = day.format(new Date(t.startTs));
            double[] r = rows.get(d);
            if (r == null) { r = new double[] { -1, -1, 0, 0, 0 }; rows.put(d, r); memos.put(d, new StringBuilder()); }
            if (t.startOdo >= 0 && (r[0] < 0 || t.startOdo < r[0])) r[0] = t.startOdo;
            if (t.endOdo >= 0 && t.endOdo > r[1]) r[1] = t.endOdo;
            double k = t.km();
            r[2] += k;
            if (Prefs.COMMUTE.equals(t.purpose)) r[3] += k; else if (Prefs.BIZ.equals(t.purpose)) r[4] += k;
            if (t.memo != null && t.memo.length() > 0) {
                StringBuilder m = memos.get(d); if (m.length() > 0) m.append(" / "); m.append(t.memo);
            }
        }
        File form = new File(dir, "운행기록부_" + title + ".csv");
        Writer w = open(form);
        w.write("업무용승용차 운행기록부\n");
        w.write("기간," + csv(title) + "\n");
        w.write("법인명(상호)," + csv(p.company()) + ",사업자등록번호," + csv(p.bizNo()) + "\n");
        w.write("차종,,자동차등록번호," + csv(p.carNo()) + "\n\n");
        w.write("사용일자(요일),부서,성명,주행 전 계기판의 거리(km),주행 후 계기판의 거리(km),주행거리(km),출·퇴근용(km),일반 업무용(km),비고\n");
        for (Map.Entry<String, double[]> e : rows.entrySet()) {
            double[] r = e.getValue();
            double dist = (r[0] >= 0 && r[1] >= 0) ? r[1] - r[0] : r[2];    // 계기판이 있으면 계기판 차이
            total += dist; totalBiz += r[3] + r[4];
            w.write(csv(e.getKey()) + "," + csv(p.dept()) + "," + csv(p.user()) + "," + odo(r[0]) + "," + odo(r[1]) + ","
                    + km1(dist) + "," + (r[3] > 0 ? km1(r[3]) : "") + "," + (r[4] > 0 ? km1(r[4]) : "") + "," + csv(memos.get(e.getKey()).toString()) + "\n");
        }
        w.write("\n총주행거리(km)," + km1(total) + ",업무용 사용거리(km)," + km1(totalBiz) + ",업무사용비율(%),"
                + (total > 0 ? String.format(Locale.US, "%.1f", totalBiz * 100 / total) : "") + "\n");
        w.close();
        out.add(form);

        // 2) 운행별 원본
        File raw = new File(dir, "운행별기록_" + title + ".csv");
        writeTrips(c, raw, trips, places);
        out.add(raw);
        return out;
    }

    private static final SimpleDateFormat TS = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA);

    private static void writeTrips(Context c, File f, List<Db.Trip> trips, List<Db.Place> places) throws Exception {
        Writer w = open(f);
        w.write("시작,종료,주행 전 계기판(km),주행 후 계기판(km),주행거리(km),거리 기준,출발지,출발 좌표,도착지,도착 좌표,용도,비고\n");
        for (Db.Trip t : trips) {
            w.write(TS.format(new Date(t.startTs)) + "," + TS.format(new Date(t.endTs)) + "," + odo(t.startOdo) + "," + odo(t.endOdo) + ","
                    + km1(t.km()) + "," + (t.odoOk() ? "계기판" : "GPS") + ","
                    + csv(Where.label(c, places, t.startLat, t.startLon)) + "," + csv(coord(t.startLat, t.startLon)) + ","
                    + csv(Where.label(c, places, t.endLat, t.endLon)) + "," + csv(coord(t.endLat, t.endLon)) + ","
                    + TripService.purposeName(t.purpose) + "," + csv(t.memo) + "\n");
        }
        w.close();
    }

    static String coord(double lat, double lon) {
        return Double.isNaN(lat) ? "" : String.format(Locale.US, "%.5f %.5f", lat, lon);
    }

    // ── 백업 · 되살리기 ─────────────────────────────────────────────────────

    /** 전체 기록을 USB 백업 파일로 (기계가 다시 읽는 형식). 성공하면 파일. */
    public static File backup(Context c) throws Exception {
        File dir = folder();
        if (dir == null) throw new Exception(noUsb());
        File f = new File(dir, BACKUP);
        Writer w = open(f);
        w.write("#drivelog-backup v1\n");
        for (Db.Trip t : Db.get(c).between(0, Long.MAX_VALUE)) {
            w.write("T," + t.startTs + "," + t.endTs + "," + t.startOdo + "," + t.endOdo + "," + t.gpsKm + ","
                    + n(t.startLat) + "," + n(t.startLon) + "," + n(t.endLat) + "," + n(t.endLon) + "," + t.purpose + "," + csv(t.memo) + "\n");
        }
        for (Db.Place p : Db.get(c).places()) {
            w.write("P," + csv(p.name) + "," + p.lat + "," + p.lon + "," + p.radius + "\n");
        }
        w.close();
        return f;
    }

    static void backupQuietly(Context c) { try { backup(c); } catch (Exception ignored) {} }

    private static String n(double v) { return Double.isNaN(v) ? "" : String.valueOf(v); }
    private static double d(String s) { return s == null || s.length() == 0 ? Double.NaN : Double.parseDouble(s); }

    /** USB 백업 파일에서 없는 운행·장소만 되살립니다. 되살린 운행 수. */
    public static int restore(Context c) throws Exception {
        File dir = folder();
        if (dir == null) throw new Exception(noUsb());
        File f = new File(dir, BACKUP);
        if (!f.isFile()) throw new Exception("USB 의 " + FOLDER + " 폴더에 " + BACKUP + " 가 없습니다");
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        Db db = Db.get(c);
        List<String> placeNames = new ArrayList<String>();
        for (Db.Place p : db.places()) placeNames.add(p.name);
        int n = 0;
        String line;
        while ((line = r.readLine()) != null) {
            if (line.startsWith("\uFEFF")) line = line.substring(1);
            List<String> f2 = split(line);
            if (f2.isEmpty()) continue;
            if ("T".equals(f2.get(0)) && f2.size() >= 12) {
                Db.Trip t = new Db.Trip();
                t.startTs = Long.parseLong(f2.get(1)); t.endTs = Long.parseLong(f2.get(2));
                t.startOdo = Double.parseDouble(f2.get(3)); t.endOdo = Double.parseDouble(f2.get(4)); t.gpsKm = Double.parseDouble(f2.get(5));
                t.startLat = d(f2.get(6)); t.startLon = d(f2.get(7)); t.endLat = d(f2.get(8)); t.endLon = d(f2.get(9));
                t.purpose = f2.get(10); t.memo = f2.get(11);
                if (db.insertIfMissing(t)) n++;
            } else if ("P".equals(f2.get(0)) && f2.size() >= 5 && !placeNames.contains(f2.get(1))) {
                db.addPlace(f2.get(1), Double.parseDouble(f2.get(2)), Double.parseDouble(f2.get(3)), Integer.parseInt(f2.get(4)));
                placeNames.add(f2.get(1));
            }
        }
        r.close();
        return n;
    }

    /** 따옴표를 아는 간단한 CSV 한 줄 나누기. */
    static List<String> split(String s) {
        List<String> out = new ArrayList<String>();
        StringBuilder b = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (q) {
                if (ch == '"' && i + 1 < s.length() && s.charAt(i + 1) == '"') { b.append('"'); i++; }
                else if (ch == '"') q = false;
                else b.append(ch);
            } else if (ch == '"') q = true;
            else if (ch == ',') { out.add(b.toString()); b.setLength(0); }
            else b.append(ch);
        }
        out.add(b.toString());
        return out;
    }

    /** 이번 달 · 지난달 기간 [from, to) 과 제목. */
    public static long[] month(int offset) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.MONTH, offset);
        long from = c.getTimeInMillis();
        c.add(Calendar.MONTH, 1);
        return new long[] { from, c.getTimeInMillis() };
    }
}
