package kr.danmuji.drivelog;

import android.content.Context;
import android.content.SharedPreferences;

/** 설정. */
public final class Prefs {
    public static final String BIZ = "b", COMMUTE = "c", PERSONAL = "p";

    private final SharedPreferences p;
    public Prefs(Context c) { p = c.getSharedPreferences("drivelog", Context.MODE_PRIVATE); }

    private String s(String k, String d) { return p.getString(k, d); }
    private void ps(String k, String v) { p.edit().putString(k, v).apply(); }

    /** 「자주 가는 곳」 제안에서 «아니요» 한 좌표들 ("lat,lon;lat,lon"). */
    public String dismissedSpots()        { return s("spot_no", ""); }
    public void addDismissedSpot(String v){ ps("spot_no", dismissedSpots() + (dismissedSpots().length() > 0 ? ";" : "") + v); }
    private boolean b(String k, boolean d) { return p.getBoolean(k, d); }
    private void pb(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    private int i(String k, int d) { return p.getInt(k, d); }
    private void pi(String k, int v) { p.edit().putInt(k, v).apply(); }

    // 양식 정보
    public String dept()             { return s("dept", ""); }
    public void setDept(String v)    { ps("dept", v); }
    public String user()             { return s("user", ""); }
    public void setUser(String v)    { ps("user", v); }
    public String carNo()            { return s("car_no", ""); }
    public void setCarNo(String v)   { ps("car_no", v); }
    public String company()          { return s("company", ""); }
    public void setCompany(String v) { ps("company", v); }
    public String bizNo()            { return s("biz_no", ""); }
    public void setBizNo(String v)   { ps("biz_no", v); }

    // 기록 규칙
    public String defaultPurpose()          { return s("def_purpose", BIZ); }
    public void setDefaultPurpose(String v) { ps("def_purpose", v); }
    public boolean weekendPersonal()          { return b("weekend_p", false); }
    public void setWeekendPersonal(boolean v) { pb("weekend_p", v); }
    public boolean commuteAuto()          { return b("commute_auto", true); }
    public void setCommuteAuto(boolean v) { pb("commute_auto", v); }
    /** 출근·퇴근 시간대 (분 단위, 0~1439). */
    public int amFrom() { return i("am_from", 7 * 60); }      public void setAmFrom(int v) { pi("am_from", v); }
    public int amTo()   { return i("am_to", 9 * 60 + 30); }   public void setAmTo(int v)   { pi("am_to", v); }
    public int pmFrom() { return i("pm_from", 17 * 60 + 30); } public void setPmFrom(int v) { pi("pm_from", v); }
    public int pmTo()   { return i("pm_to", 20 * 60); }       public void setPmTo(int v)   { pi("pm_to", v); }
    /** 이 거리(0.1km 단위) 미만 운행은 기록 안 함. 기본 0.5km. */
    public int minDist10()          { return i("min_d10", 5); }
    public void setMinDist10(int v) { pi("min_d10", v); }
    /** 시동 끈 뒤 이 시간(분) 안에 다시 켜면 앞 운행에 이어 붙임. 기본 10분. */
    public int mergeMin()          { return i("merge_min", 10); }
    public void setMergeMin(int v) { pi("merge_min", v); }
    /** 운행 기록 자체를 켜고 끔. 끄면 시동·거리를 읽지 않고, 열려 있던 운행은 닫습니다. */
    public boolean recordOn()          { return b("rec_on", true); }
    public void setRecordOn(boolean v) { pb("rec_on", v); }
    public boolean locationOn()          { return b("loc_on", true); }
    public void setLocationOn(boolean v) { pb("loc_on", v); }

    // 화면
    public boolean overlayOn()          { return b("overlay", true); }
    public void setOverlayOn(boolean v) { pb("overlay", v); }
    /** 지도 위 표시 크기: "s" 작게(기본) · "m" 중간 · "l" 크게. */
    public String chipSize()          { return s("chip_size", "s"); }
    public void setChipSize(String v) { ps("chip_size", v); }
    public float chipScale() { String v = chipSize(); return "l".equals(v) ? 1.7f : "m".equals(v) ? 1.35f : 1f; }
    public int chipX() { return i("chip_x", 120); }
    public int chipY() { return i("chip_y", 14); }
    public void setChip(int x, int y) { p.edit().putInt("chip_x", x).putInt("chip_y", y).commit(); }

    // 보관·백업
    /** 기록 보관 연수. 0 이면 지우지 않음. */
    public int keepYears()          { return i("keep_y", 5); }
    public void setKeepYears(int v) { pi("keep_y", v); }
    public boolean autoBackup()          { return b("auto_backup", false); }
    public void setAutoBackup(boolean v) { pb("auto_backup", v); }
    public boolean monthReminder()          { return b("month_remind", false); }
    public void setMonthReminder(boolean v) { pb("month_remind", v); }
    public String lastRemindMonth()          { return s("remind_m", ""); }
    public void setLastRemindMonth(String v) { ps("remind_m", v); }
    public long lastCleanup()          { return p.getLong("cleanup", 0); }
    public void setLastCleanup(long v) { p.edit().putLong("cleanup", v).apply(); }
}
