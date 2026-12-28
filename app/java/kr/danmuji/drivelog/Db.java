package kr.danmuji.drivelog;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * 기록 저장. 운행(trips) 과 등록 장소(places).
 * 경로는 저장하지 않습니다: 운행마다 시작·끝 값만 둡니다.
 */
public final class Db extends SQLiteOpenHelper {

    public static final class Trip {
        public long id, startTs, endTs;
        public double startOdo = -1, endOdo = -1, gpsKm;
        public double startLat = Double.NaN, startLon = Double.NaN, endLat = Double.NaN, endLon = Double.NaN;
        public String purpose = Prefs.BIZ, memo = "";
        public boolean open;

        /** 주행거리 km: 계기판 값이 있으면 계기판 차이, 없으면 GPS 누적. */
        public double km() { return odoOk() ? Math.max(0, endOdo - startOdo) : gpsKm; }
        /** 계기판과 GPS 중 큰 값. 계기판이 1km 단위(정수)로 오는 차에서 짧은 운행·운행 중 거리를 보기 위해. */
        public double movedKm() { return Math.max(km(), gpsKm); }
        public boolean odoOk() { return startOdo >= 0 && endOdo >= 0; }
    }

    public static final class Place {
        public long id; public String name; public double lat, lon; public int radius = 300;
    }

    private static Db inst;
    public static synchronized Db get(Context c) { if (inst == null) inst = new Db(c.getApplicationContext()); return inst; }

    private Db(Context c) { super(c, "drivelog.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE trips (id INTEGER PRIMARY KEY AUTOINCREMENT, start_ts INTEGER NOT NULL, end_ts INTEGER NOT NULL,"
                + " start_odo REAL, end_odo REAL, gps_km REAL DEFAULT 0, start_lat REAL, start_lon REAL, end_lat REAL, end_lon REAL,"
                + " purpose TEXT NOT NULL, memo TEXT DEFAULT '', open INTEGER DEFAULT 0)");
        d.execSQL("CREATE UNIQUE INDEX trips_start ON trips(start_ts)");
        d.execSQL("CREATE TABLE places (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, lat REAL, lon REAL, radius INTEGER DEFAULT 300)");
    }
    @Override public void onUpgrade(SQLiteDatabase d, int o, int n) {}

    // ── 운행 ────────────────────────────────────────────────────────────────

    private static Double nn(double v) { return Double.isNaN(v) ? null : v; }

    private ContentValues cv(Trip t) {
        ContentValues v = new ContentValues();
        v.put("start_ts", t.startTs); v.put("end_ts", t.endTs);
        v.put("start_odo", t.startOdo < 0 ? null : t.startOdo); v.put("end_odo", t.endOdo < 0 ? null : t.endOdo);
        v.put("gps_km", t.gpsKm);
        v.put("start_lat", nn(t.startLat)); v.put("start_lon", nn(t.startLon));
        v.put("end_lat", nn(t.endLat)); v.put("end_lon", nn(t.endLon));
        v.put("purpose", t.purpose); v.put("memo", t.memo == null ? "" : t.memo);
        v.put("open", t.open ? 1 : 0);
        return v;
    }

    private static Trip trip(Cursor c) {
        Trip t = new Trip();
        t.id = c.getLong(0); t.startTs = c.getLong(1); t.endTs = c.getLong(2);
        t.startOdo = c.isNull(3) ? -1 : c.getDouble(3); t.endOdo = c.isNull(4) ? -1 : c.getDouble(4);
        t.gpsKm = c.getDouble(5);
        t.startLat = c.isNull(6) ? Double.NaN : c.getDouble(6); t.startLon = c.isNull(7) ? Double.NaN : c.getDouble(7);
        t.endLat = c.isNull(8) ? Double.NaN : c.getDouble(8); t.endLon = c.isNull(9) ? Double.NaN : c.getDouble(9);
        t.purpose = c.getString(10); t.memo = c.getString(11); t.open = c.getInt(12) == 1;
        return t;
    }

    private static final String COLS = "id,start_ts,end_ts,start_odo,end_odo,gps_km,start_lat,start_lon,end_lat,end_lon,purpose,memo,open";

    public synchronized long insert(Trip t) { t.id = getWritableDatabase().insert("trips", null, cv(t)); return t.id; }
    public synchronized void update(Trip t) { getWritableDatabase().update("trips", cv(t), "id=?", new String[] { "" + t.id }); }
    public synchronized void delete(long id) { getWritableDatabase().delete("trips", "id=?", new String[] { "" + id }); }

    public synchronized Trip openTrip() {
        Cursor c = getReadableDatabase().rawQuery("SELECT " + COLS + " FROM trips WHERE open=1 ORDER BY start_ts DESC LIMIT 1", null);
        try { return c.moveToFirst() ? trip(c) : null; } finally { c.close(); }
    }

    public synchronized Trip lastClosed() {
        Cursor c = getReadableDatabase().rawQuery("SELECT " + COLS + " FROM trips WHERE open=0 ORDER BY end_ts DESC LIMIT 1", null);
        try { return c.moveToFirst() ? trip(c) : null; } finally { c.close(); }
    }

    /** [from, to) 시작 기준, 오래된 순. */
    public synchronized List<Trip> between(long from, long to) {
        List<Trip> out = new ArrayList<Trip>();
        Cursor c = getReadableDatabase().rawQuery("SELECT " + COLS + " FROM trips WHERE start_ts>=? AND start_ts<? ORDER BY start_ts",
                new String[] { "" + from, "" + to });
        try { while (c.moveToNext()) out.add(trip(c)); } finally { c.close(); }
        return out;
    }

    public synchronized int deleteBefore(long ts) {
        return getWritableDatabase().delete("trips", "end_ts<? AND open=0", new String[] { "" + ts });
    }

    /** 백업에서 되살리기: 같은 시작 시각이 없을 때만 넣습니다. */
    public synchronized boolean insertIfMissing(Trip t) {
        Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM trips WHERE start_ts=?", new String[] { "" + t.startTs });
        try { if (c.moveToFirst()) return false; } finally { c.close(); }
        t.open = false; insert(t); return true;
    }

    // ── 장소 ────────────────────────────────────────────────────────────────

    public synchronized List<Place> places() {
        List<Place> out = new ArrayList<Place>();
        Cursor c = getReadableDatabase().rawQuery("SELECT id,name,lat,lon,radius FROM places ORDER BY name", null);
        try {
            while (c.moveToNext()) {
                Place p = new Place(); p.id = c.getLong(0); p.name = c.getString(1);
                p.lat = c.getDouble(2); p.lon = c.getDouble(3); p.radius = c.getInt(4); out.add(p);
            }
        } finally { c.close(); }
        return out;
    }

    public synchronized void addPlace(String name, double lat, double lon, int radius) {
        ContentValues v = new ContentValues();
        v.put("name", name); v.put("lat", lat); v.put("lon", lon); v.put("radius", radius);
        getWritableDatabase().insert("places", null, v);
    }

    public synchronized void deletePlace(long id) { getWritableDatabase().delete("places", "id=?", new String[] { "" + id }); }
}
