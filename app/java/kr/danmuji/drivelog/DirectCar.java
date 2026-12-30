package kr.danmuji.drivelog;

import android.os.IBinder;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * HMG-API 없이 차 서비스에서 직접 읽습니다 (읽기만, 명령 없음).
 * read() 는 HMG-API 로 못 읽을 때 기록용으로, test() 는 차량 상태 탭 진단용으로 씁니다.
 * HMG-API 가 쓰는 것과 같은 곳: com.hkmc.Service.HEV_SERVICE 의 IHEVService.getHEVStatus(HEVFlag)
 *  - ODOMETER: 0.1 km 단위, 0xffff 는 «값 없음»
 *  - EV_RDY  : EV ready
 * 단계마다 결과를 적어, 어디서 막히는지 차량 상태 탭에서 보이게 합니다. 블로킹, 작업 스레드에서만.
 */
final class DirectCar {
    private DirectCar() {}

    /** 기록용 값. 못 읽은 항목은 -1. */
    static final class Values {
        int odo = -1;       // 0.1 km 단위 원본
        int ready = -1;     // EV ready: 1 / 0
    }

    /** 직접 읽기. 서비스에 닿지 못하면 null. */
    static Values read() {
        try {
            String name = (String) Class.forName("com.hkmc.Service").getField("HEV_SERVICE").get(null);
            IBinder bind = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name);
            if (bind == null) return null;
            Object hev = Class.forName("com.hkmc.hev.IHEVService$Stub").getMethod("asInterface", IBinder.class).invoke(null, bind);
            Method get = Class.forName("com.hkmc.hev.IHEVService").getMethod("getHEVStatus", int.class);
            Class<?> flag = Class.forName("com.hkmc.hev.HEVManager$HEVFlag");
            Values v = new Values();
            int odo = num(get.invoke(hev, flag.getField("ODOMETER").getInt(null)));
            if (odo >= 0 && odo != 0xffff) v.odo = odo;
            int rdy = num(get.invoke(hev, flag.getField("EV_RDY").getInt(null)));
            if (rdy == 0 || rdy == 1) v.ready = rdy;
            return v;
        } catch (Throwable e) {
            return null;
        }
    }

    static String test() {
        StringBuilder b = new StringBuilder("[직접 읽기 시험 · HMG-API 없이]\n");
        String step = "서비스 이름";
        try {
            String name = (String) Class.forName("com.hkmc.Service").getField("HEV_SERVICE").get(null);
            b.append("서비스 이름 = ").append(name).append('\n');
            step = "서비스 연결";
            IBinder bind = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name);
            if (bind == null) return b.append("서비스 연결 = 실패 (서비스가 없음)").toString();
            step = "인터페이스";
            Object hev = Class.forName("com.hkmc.hev.IHEVService$Stub").getMethod("asInterface", IBinder.class).invoke(null, bind);
            Method get = Class.forName("com.hkmc.hev.IHEVService").getMethod("getHEVStatus", int.class);
            Class<?> flag = Class.forName("com.hkmc.hev.HEVManager$HEVFlag");
            step = "계기판 거리";
            int odo = num(get.invoke(hev, flag.getField("ODOMETER").getInt(null)));
            b.append("odometer = ").append(odo < 0 || odo == 0xffff ? "값 없음 (" + odo + ")" : (odo / 10.0) + " km  (원본 " + odo + ")").append('\n');
            step = "EV ready";
            int rdy = num(get.invoke(hev, flag.getField("EV_RDY").getInt(null)));
            b.append("hv.ready = ").append(rdy == 0xffff ? "값 없음" : String.valueOf(rdy)).append('\n');
            b.append("→ 위 odometer·hv.ready 가 HMG-API 값과 같으면 HMG-API 없이도 읽힙니다");
        } catch (Throwable e) {
            Throwable t = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            b.append(step).append(" = 실패: ").append(t.getClass().getSimpleName()).append(t.getMessage() == null ? "" : " · " + t.getMessage());
        }
        return b.toString();
    }

    private static int num(Object o) { return o instanceof Number ? ((Number) o).intValue() : -1; }
}
