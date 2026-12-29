package kr.danmuji.drivelog;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 좌표 → 이름. ① 등록 장소(반경 안) → ② 행정동 이름(오프라인) → ③ 좌표.
 *
 * 행정동 중심 좌표: admdongkor (vuski) 2026-10-01 행정동 경계에서 계산 (CC BY 4.0),
 * 원자료 통계청 SGIS 행정동 경계 (공공누리 제1유형 출처표시).
 */
public final class Where {
    private Where() {}

    private static String[] names;
    private static double[] lats, lons;

    private static synchronized void load(Context c) {
        if (names != null) return;
        List<String> n = new ArrayList<String>(); List<Double> la = new ArrayList<Double>(), lo = new ArrayList<Double>();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("dong.tsv"), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split("\t");
                if (f.length < 3) continue;
                n.add(f[0]); la.add(Double.valueOf(f[1])); lo.add(Double.valueOf(f[2]));
            }
            r.close();
        } catch (Exception ignored) {}
        names = n.toArray(new String[0]);
        lats = new double[la.size()]; lons = new double[lo.size()];
        for (int i = 0; i < lats.length; i++) { lats[i] = la.get(i); lons[i] = lo.get(i); }
    }

    /** 두 좌표 사이 거리 (m). */
    public static double meters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371000, p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    /** 자주 도착하는 곳 (등록 장소·거절한 곳이 아닌 200m 안에 3번 이상). 없으면 null. {lat, lon, 횟수} */
    public static double[] frequentSpot(List<Db.Trip> trips, List<Db.Place> places, String dismissed) {
        java.util.List<double[]> no = new java.util.ArrayList<double[]>();
        for (String s : dismissed.split(";")) { String[] a = s.split(","); if (a.length == 2) try { no.add(new double[] { Double.parseDouble(a[0]), Double.parseDouble(a[1]) }); } catch (NumberFormatException ignored) {} }
        java.util.List<double[]> pts = new java.util.ArrayList<double[]>();
        for (Db.Trip t : trips) if (!t.open && !Double.isNaN(t.endLat)) pts.add(new double[] { t.endLat, t.endLon });
        double[] best = null; int bestN = 2;
        for (double[] c : pts) {
            if (place(places, c[0], c[1]) != null) continue;
            boolean skip = false;
            for (double[] d : no) if (meters(c[0], c[1], d[0], d[1]) <= 300) { skip = true; break; }
            if (skip) continue;
            int n = 0; double sl = 0, so = 0;
            for (double[] o : pts) if (meters(c[0], c[1], o[0], o[1]) <= 200) { n++; sl += o[0]; so += o[1]; }
            if (n > bestN) { bestN = n; best = new double[] { sl / n, so / n, n }; }
        }
        return best;
    }

    /** 이 좌표의 등록 장소 이름, 없으면 null. */
    public static String place(List<Db.Place> places, double lat, double lon) {
        Db.Place best = null; double bd = Double.MAX_VALUE;
        for (Db.Place p : places) {
            double d = meters(lat, lon, p.lat, p.lon);
            if (d <= p.radius && d < bd) { bd = d; best = p; }
        }
        return best == null ? null : best.name;
    }

    /** 가장 가까운 행정동 «시군구 동» (시도 이름은 뺌). */
    public static String dong(Context c, double lat, double lon) {
        load(c);
        if (names.length == 0) return null;
        int bi = -1; double bd = Double.MAX_VALUE;
        double k = Math.cos(Math.toRadians(lat));
        for (int i = 0; i < names.length; i++) {
            double dy = lats[i] - lat, dx = (lons[i] - lon) * k;
            double d = dx * dx + dy * dy;
            if (d < bd) { bd = d; bi = i; }
        }
        if (bi < 0 || Math.sqrt(bd) > 0.3) return null;    // 30km 넘게 떨어지면 (바다·국외) 모름
        String n = names[bi];
        int sp = n.indexOf(' ');
        return sp > 0 ? n.substring(sp + 1) : n;
    }

    /** 화면·파일에 보일 이름. */
    public static String label(Context c, List<Db.Place> places, double lat, double lon) {
        if (Double.isNaN(lat)) return "";
        String p = place(places, lat, lon);
        if (p != null) return p;
        String d = dong(c, lat, lon);
        if (d != null) return d;
        return String.format(Locale.US, "%.4f, %.4f", lat, lon);
    }
}
