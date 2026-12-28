package kr.danmuji.drivelog;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 시동 후 유닛이 올라오면 기록 서비스를 띄웁니다. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try { c.startService(new Intent(c, TripService.class)); } catch (Exception ignored) {}
    }
}
