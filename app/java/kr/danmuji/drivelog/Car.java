package kr.danmuji.drivelog;

/** HMG-API 에서 읽는 차량 값 (못 읽으면 차 서비스에서 직접). 호출이 블로킹이라 작업 스레드에서만 씁니다. */
public final class Car {
    private Car() {}

    public static final class State {
        public String power;            // on, logic_on, preparing_off, off … (모르면 null)
        public String hvReady;          // "1" / "0" / null
        public double odo = -1;         // km, 모르면 -1
        public String odoRaw;
        public double speed = -1;
        public String error;            // HMG-API 를 못 읽었을 때

        /** 시동이 켜져 있는지. power 가 있으면 그걸로, 없으면 hv.ready 로. */
        public boolean on() {
            if (power != null) return "on".equals(power);
            return "1".equals(hvReady);
        }
        /** 판단할 값이 하나도 없음. */
        public boolean unknown() { return power == null && hvReady == null; }
    }

    public static State read() {
        State s = new State();
        try {
            s.power = Daemon.vehicle("power");
            s.hvReady = Daemon.vehicle("hv.ready");
            s.odoRaw = Daemon.vehicle("odometer");
            if (s.odoRaw != null) try { s.odo = Double.parseDouble(s.odoRaw.trim()); } catch (NumberFormatException ignored) {}
            String sp = Daemon.vehicle("speed");
            if (sp != null) try { s.speed = Double.parseDouble(sp.trim()); } catch (NumberFormatException ignored) {}
        } catch (Exception e) {
            s.error = e.getMessage();
        }
        if (s.error != null || s.unknown() || s.odo < 0) direct(s);
        return s;
    }

    /** HMG-API 로 못 읽은 시동·계기판 값을 직접 읽기로 채웁니다. 하나라도 채우면 오류를 지웁니다. */
    private static void direct(State s) {
        DirectCar.Values d = DirectCar.read();
        if (d == null) return;
        boolean filled = false;
        if (s.unknown() && d.ready >= 0) { s.hvReady = String.valueOf(d.ready); filled = true; }
        if (s.odo < 0 && d.odo >= 0) { s.odo = d.odo / 10.0; s.odoRaw = String.valueOf(s.odo); filled = true; }
        if (filled) s.error = null;
    }

    /** 차량 상태 탭용 원본 값 한 줄씩. */
    public static String raw() {
        StringBuilder b = new StringBuilder();
        for (String n : new String[] { "odometer", "power", "hv.ready", "gear.park", "parked", "speed", "moving" }) {
            String v;
            try { v = Daemon.vehicle(n); if (v == null) v = "-"; } catch (Exception e) { v = "읽기 실패: " + e.getMessage(); }
            b.append(n).append(" = ").append(v).append('\n');
        }
        return b.toString().trim();
    }
}
