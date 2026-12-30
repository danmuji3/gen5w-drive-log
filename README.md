# Gen5W Drive Log · 운행기록부 (gen5w-drive-log)

[한국어](#한국어) · [English](#english)

![지금 운행 화면](docs/images/now.png)

---

## 한국어

현대·기아 5세대 인포테인먼트(Gen5W) 헤드유닛에서 **운행을 자동으로 기록**하고, 국세청
**「업무용승용차 운행기록부」** 양식으로 USB 에 내보내는 HMG-API 모드입니다.

- 시동을 걸면 기록을 시작하고, 끄면 저장합니다 — 시작·종료 일시, 계기판 거리(전·후), 주행거리,
  출발·도착 위치, 용도(일반 업무 / 출퇴근 / 비업무), 비고
- **지나간 경로는 기록하지 않습니다.** 위치는 출발·도착 두 점만 저장합니다
- 차량 명령은 보내지 않습니다. HMG-API 로 **읽기만** 합니다 (`odometer`, `power`, `hv.ready` 등)
- 기록은 차 안에만 저장되고, USB 로만 꺼낼 수 있습니다 (인터넷을 쓰지 않습니다)

### 앱 메뉴 아이콘

<img src="icon/icon_night.png" width="66"> <img src="icon/icon.png" width="66">  문서와 위치 핀 — 순정 앱 메뉴와 같은 그라데이션(주간·야간·비활성)

### 필요한 것

- NEMESIS 1.17 이상, **HMG-API 1.1.0 이상**
- 아이오닉 6 · 아이오닉 5 (국내)에 설치됩니다. **실차 테스트는 아이오닉 6 에서만 했습니다**

### 기록 규칙

| 항목 | 내용 (설정에서 변경) |
|---|---|
| 운행 시작·끝 | HMG-API `power` (없으면 `hv.ready`) 로 시동 켜짐·꺼짐 판단. HMG-API 로 못 읽으면 차 서비스에서 시동(EV ready)·계기판 거리를 직접 읽음 |
| 주행거리 | 계기판 누적 주행거리(`odometer`) 차이. 읽히지 않으면 GPS 로 잰 거리로 대신 (화면에 기준 표시) |
| 짧은 운행 | **0.5km 미만**은 기록하지 않음 (0.3 / 0.5 / 1km) |
| 잠깐 멈춤 | 시동 끈 뒤 **10분 안에** 다시 켜고 용도가 같으면 앞 운행에 이어 붙임 (5 / 10 / 15 / 30분) |
| 용도 자동 분류 | 주말 비업무(기본 꺼짐) → 평일 출퇴근 시간대(07:00–09:30, 17:30–20:00) → 기본 용도 |

운행 중에는 지도 위에 「● 업무 · 18.6 km」 같은 작은 표시가 뜹니다. 누르면 용도를 바로 바꾸고,
2초 꾹 누르면 옮길 수 있습니다.

**운행 기록**과 **지도 위 운행 표시**는 「지금 운행」 탭 아래와 설정에서 각각 켜고 끌 수 있고, 표시 크기는 작게(기본)·중간·크게 중에서 고릅니다.
기록을 끄면 시동·거리를 읽지 않고, 운행 중에 끄면 거기까지 저장합니다.

계기판 누적거리를 1km 단위로만 주는 차(아이오닉 6 확인)에서는 양식의 거리는 계기판 값으로 쓰고,
운행 중 표시와 짧은 운행 판단에는 GPS 거리도 함께 봅니다.

**연간 내보내기** — 「올해」·「지난해」를 고르면 1년치를 한 파일로 저장하고, 맨 아래에 연간 총주행거리·업무용 사용거리·업무사용비율을 적습니다.

**자주 가는 곳 제안** — 등록하지 않은 곳(반경 200m)에 3번 이상 도착하면, 앱을 열 때 「장소로 등록할까요?」를 묻습니다. 「묻지 않기」를 고르면 그곳은 다시 묻지 않습니다.

### 위치 이름

출발·도착 좌표는 다음 순서로 이름을 붙입니다.

1. **등록한 장소** — 「장소」 탭에서 지금 위치를 「집」·「회사」 등으로 저장 (반경 200 / 300 / 500m)
2. **행정동 이름** — 「성남시분당구 삼평동」 처럼. 전국 행정동 3,559곳의 중심 좌표를 앱에 넣어
   인터넷 없이 가장 가까운 동을 찾습니다. 동 경계 근처에서는 옆 동으로 나올 수 있습니다
3. **좌표** — 위 둘 다 없으면

> **행정동 이름은 대한민국 안의 좌표만 지원합니다.** 국외(또는 가장 가까운 동에서 30km 넘게 떨어진 곳)는
> 좌표로 표시됩니다.

![기록 화면](docs/images/log.png)

### 내보내기 · 백업

「내보내기」 탭에서 이번 달 · 지난달 · 올해 기록을 USB 의 `Gen5W-DriveLog` 폴더에 저장합니다
(엑셀에서 바로 열리는 CSV).

- `운행기록부_<기간>.csv` — 국세청 양식: 사용일자, 부서·성명, 주행 전·후 계기판 거리, 주행거리,
  출·퇴근용, 일반 업무용, 비고, 그리고 총주행거리 · 업무용 사용거리 · 업무사용비율.
  하루에 여러 번 운행하면 날짜별로 합칩니다
- `운행별기록_<기간>.csv` — 운행 하나하나 (시각, 출발·도착지와 좌표, 거리 기준, 용도, 비고)

| 설정 | 기본값 |
|---|---|
| 기록 보관 기간 | 5년 (5년 / 7년 / 지우지 않음) |
| USB 자동 백업 (운행이 끝날 때 USB 가 꽂혀 있으면) | 꺼짐 |
| 월초 내보내기 안내 | 꺼짐 |

백업 파일(`drivelog-backup.csv`)로 앱을 다시 깔았을 때 「백업에서 되살리기」 할 수 있습니다.
**앱을 지우거나 헤드유닛을 초기화하면 기록이 지워지니** 주기적으로 내보내 두세요.

> 국세청 양식과 보관 기준은 바뀔 수 있습니다. 세무 처리는 세무사와 확인하세요.

### 처음 설치했을 때

「차량 상태」 탭에서 `odometer`(누적 주행거리)와 `power`(시동 상태), GPS 좌표가 나오는지 확인하세요.
`odometer` 에 소수점이 보이면 0.1km 단위, 정수만 보이면 1km 단위로 기록됩니다.

### 빌드

`build.sh` 와 `.github/workflows/build.yml` 을 보세요. 저장소 비밀값(`APP_KEYSTORE_B64` · `APP_KEYSTORE_PASS` · `MOD_KEY_B64`)을
등록하면 Actions 탭 → **Build** → Run workflow 로 서명된 zip 을 만듭니다. 키는 저장소에 넣지 않습니다.

### 출처와 라이선스

- MIT License — `LICENSE`
- `Daemon.java` 는 [gen5w-basic-seats-comfort](https://github.com/DeFlight/gen5w-basic-seats-comfort) (DeFlight, MIT) 에서 옮김
- 행정동 중심 좌표: [admdongkor](https://github.com/vuski/admdongkor) (vuski) 2026-10-01 행정동 경계에서 계산, CC BY 4.0.
  원자료: 통계청 통계지리정보서비스(SGIS), 공공누리 제1유형(출처표시)

---

## English

An HMG-API mod for Hyundai/Kia Gen5W head units that **logs every drive automatically** and exports
it to USB in the format of Korea's National Tax Service **business-vehicle driving log**
(업무용승용차 운행기록부).

- Starts a trip when the car is switched on and saves it when switched off: start/end time,
  odometer before/after, distance, start/end location, purpose (business / commute / personal), note
- **No route is recorded** — only the start and end points
- Read-only: it sends no commands to the car; it only reads `odometer`, `power`, `hv.ready` etc. through HMG-API
- Records stay in the car and leave only by USB export (no internet use)

### Requirements

- NEMESIS 1.17+, **HMG-API 1.1.0+**
- Installs on Ioniq 6 and Ioniq 5 (Korean market). **Tested on a real car only on an Ioniq 6**

### Rules

- Trip start/end: HMG-API `power` (falls back to `hv.ready`). If HMG-API can't be read, EV ready and the odometer are read directly from the car service
- Distance: odometer difference; GPS distance is used only when `odometer` can't be read (shown on screen)
- Trips under **0.5 km** are dropped; restarting within **10 min** with the same purpose continues the previous trip
- Purpose: weekend = personal (off by default) → weekday commute hours → default purpose
- A small on-map chip shows the current trip; tap to change the purpose, hold 2 s to move it
- Trip recording and the on-map chip can each be turned on/off (bottom of «Now» and in Settings); chip size small (default) · medium · large
- Where the odometer comes in whole km (seen on Ioniq 6), the form uses the odometer, while the live chip
  and the short-trip check also use GPS distance

- Export this year or last year as one file, with the yearly business-use ratio at the bottom
- Places you arrive at 3+ times (within 200 m) are suggested as saved places when you open the app

### Place names

1. Saved places (home, office…) within a radius
2. **Administrative-dong names, offline** (3,559 centroids bundled)
3. Coordinates otherwise

> **Dong names are available for coordinates in South Korea only.** Outside Korea (or more than
> 30 km from any dong) the coordinates are shown instead.

### Export and backup

CSV files (UTF-8 with BOM, opens in Excel) in the USB folder `Gen5W-DriveLog`: the NTS form
(per day) and a per-trip list. Retention 5 years by default; **USB auto-backup and the monthly
export reminder are off by default**. Restore from `drivelog-backup.csv` after reinstalling.

### Credits and license

MIT License. `Daemon.java` adapted from gen5w-basic-seats-comfort (DeFlight, MIT).
Dong centroids derived from [admdongkor](https://github.com/vuski/admdongkor) ver20261001 (CC BY 4.0);
original boundaries © Statistics Korea SGIS, KOGL Type 1.
