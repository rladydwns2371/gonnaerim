# 아키텍처

## 기술 선택
| 항목 | 선택 | 이유 |
|---|---|---|
| 플랫폼 | Android 네이티브(Kotlin, Compose, Material 3) | 핵심이 Foreground Service·알림·Live Update(ProgressStyle) 같은 플랫폼 API. Flutter/RN은 결국 네이티브 브리지가 필요하고 Android-only 출시라 이점 없음 |
| 최소/대상 SDK | min 26 / target 36 / compile 37.2 | 2026-08-31부터 신규 앱 target 36 필수. 26 미만은 점유율 미미. compile은 최신 androidx 요구로 37.2(D-017) |
| 위치 | Fused Location(Play 서비스) → 없으면 LocationManager | 정확도·배터리 균형, GMS 없는 기기 대비 |
| 저장 | DataStore(설정·즐겨찾기), AtomicFile JSON(진행 중 이동) | 서비스가 동기적으로 복구해야 해서 이동 상태는 파일. Room은 과함 |
| 직렬화 | kotlinx.serialization | 도메인 모델 그대로 저장 |
| DI | 수동(Application 컨테이너) | 객체 5개 수준 |
| 지하철 데이터 | OSM 추출 → `assets/subway.json`(110KB, 38노선·980역) | 무료·오프라인·키 불필요. ODbL 표기 |
| 장소 검색 | 기기 Geocoder | 무료, 키 불필요. 정확도는 제한적(P2: Kakao Local via 프록시) |
| 버스정류장 데이터 | 국토교통부 CSV → `assets/busstops.bin`(약 20.6만 곳) | 무료·오프라인. 검색 화면을 열 때만 읽는다(D-032) |
| 지도 | 내릴 곳 고르기: MapLibre + OpenFreeMap. 이동 화면: 타일 없는 경로 약도 + 지도 앱 연결(geo:) | 키·비용 없음. 인터넷은 고를 때만 쓰고 이동 중에는 쓰지 않음(D-015·D-031) |
| 서버 | 없음 | 운영비 0원. 실시간 API 도입 시 Cloudflare Workers 프록시(research/TECH_FEASIBILITY.md) |

## 구조
```
app/src/main/kotlin/com/gonnaerim/app/
├── domain/          순수 Kotlin. 단위 테스트 대상
│   ├── Geo.kt            거리·선분 투영
│   ├── Trip.kt           TripPlan/TripStop/AlertSettings (직렬화)
│   ├── SubwayNetwork.kt  노선망, 검색(초성), 다익스트라 경로(환승 비용)
│   ├── BusStops.kt       번들 정류장: 이름·번호 검색(길 양쪽 묶기), 화면 안/가까운 정류장
│   ├── JourneyPlanner.kt 출발지·목적지 → 경로 후보(지하철·버스·섞어서)
│   ├── DailyAlarm.kt     매일 알림: 오늘 할 것, 울타리 칠 곳(FencePlan)
│   ├── SetupStep.kt      준비 화면에서 켤 권한의 순서
│   ├── TripSuggester.kt  (지금은 쓰지 않음, 정리 예정)
│   ├── ProgressEngine.kt 위치/시간 → 진행률·남은 역·ETA·신뢰도, 상태 직렬화
│   ├── AlertPolicy.kt    미리/내릴 때 알림 시점, 중복 방지, 되돌리기, 지나침 감지
│   └── metrics/          분석 이벤트(AppEvent)·허용 목록(EventPrivacy)·광고 배치(AdPolicy)
├── metrics/         Telemetry: 이벤트 단일 입구(현재 기기 밖 전송 없음)
├── alarm/           DailyAlarms: 울타리·자정 다시 준비, AlarmReceiver
├── data/            DataStore(PrefsStore), ActiveTripStore(AtomicFile)
├── location/        LocationTracker(Fused/플랫폼, 적응형 간격)
├── service/         TripService(FGS), TripActionReceiver(알림 버튼), TripStatusHolder(StateFlow)
├── notify/          채널, 진행 알림(ProgressStyle/Live Update), 알림 문구, AlertPlayer(알람음·진동·TTS)
└── ui/              AppViewModel, AppRoot(화면 전환·권한), StopMap(역·정류장·장소 지도), screens/, theme/
```

## 핵심 흐름
1. 매일 알림(`domain/DailyAlarm`)을 저장하면 `alarm/DailyAlarms.sync()`가 지금 있는 곳과 알림의 출발지·도착지에 울타리를 친다(어디에 칠지는 `FencePlan`, 오늘 것이 끝났으면 내일 것 기준) → 벗어나면 `AlarmReceiver` → `TripService.leave()` → `AlarmDay.heading()`으로 켤 알림을 고르고 `AlarmPlanner.plan()`(안에서 `JourneyPlanner` 사용) → `TripPlan`. "항상 허용"이 없거나 울타리를 못 치면 아침 알림을 눌러 `TripService.watch()`로 나서기를 기다린다.
2. 출발: `TripService.start()`가 `ActiveTrip`을 파일에 저장 후 FGS 시작(화면이 보일 때만 → while-in-use 권한으로 충분).
3. 서비스: 위치 수신 시 `ProgressEngine.onFix`, 5초마다 `progressAt(now)` → `AlertPolicy.evaluate` → 알림/알람 → 상태 저장(15초 또는 알림 시) → 진행 알림 갱신(문구가 바뀔 때만).
4. 위치 간격: 남은 6분 또는 3km 이내 4초, 그 외 10초.
5. 알람: `AlertPlayer`(소리·진동·볼륨 버튼) + 전체 화면 알림(`RingActivity`, 잠금 화면 위). 폰을 쓰는 중이면 `RingActivity.openOverApps`가 직접 연다("다른 앱 위에 표시"를 켰을 때, D-048). 끄기는 밀기(`RingScreen`, 앱 화면에서도 같음)와 알림 버튼. 볼륨 버튼·시간 초과는 소리만 멈추고 화면은 남긴다(`Ringing.muted`).
6. 종료: 사용자 종료, 위치로 도착 확인된 뒤 자동, 4시간 초과 시 자동. 종료 시 위치 해제·상태 파일 삭제.

## 위치 추정 전략
- **지하철**: 역 사이 직선 구간에 GPS 투영(오차 300m 이하만, 경로 1.5km 이탈 시 무시, 앞쪽 구간만 탐색). 신호가 끊기면 달리던 대로 이어 보다가 60초 뒤부터 `ESTIMATED`로 표시하고, 불확실한 만큼 일찍 알린다(D-022·D-023). 첫 역에서는 걷고 기다리는 시간을 더하고, 기지국 위치는 추정 범위를 좁히는 데만 쓴다. 사용자가 역을 눌러 기준점 보정 가능.
- **지점(버스 등)**: 목적지까지 직선 거리. 속도 EMA로 ETA. 차를 타고 움직이던 중에 신호가 끊기면 최근 몇 분의 평균 접근 속도로 추정하고(12초 뒤부터 이어 보기, 60초 뒤부터 `ESTIMATED`), 불확실한 만큼 일찍 알린다. 움직임을 본 적이 없으면 추정하지 않고 `WAITING`(D-035). 추정만으로 도착 처리하지 않는다.
- **위치 튐**: 오차 범위를 넘는 65m/s 초과 이동과 400m 초과 역행은 거부. 단, 거부한 위치들이 서로 이어지면 다시 믿는다(F-012·F-025).

## 복구
- `START_STICKY` + `ActiveTripStore`. 프로세스 재시작 시 저장된 엔진 상태·발송한 알림 키로 이어서 진행(중복 알림 없음).
- 백그라운드에서 재시작이 OS에 막히면 "앱을 열어 다시 시작" 알림.

## 알려진 한계
- 지하 구간 정확도는 시간 추정에 의존(실시간 열차 위치 API 미도입). 급행 미지원(완행 기준).
- 버스는 노선·정류장 순서 없이 거리 기반.
- OSM 데이터 품질에 의존(신규 개통 노선 반영 지연 가능).

## 사업 검증 계측 (BUSINESS_KPI.md, ANALYTICS.md)
- 화면·서비스는 `Telemetry.log(AppEvent.…)`만 부른다. 분석 도구는 `EventSink` 구현 하나로 갈아 끼운다(SDK 의존을 한 파일에 가둠).
- 광고는 `AdPolicy.bannerAllowed(screen, tripActive)`가 허락한 곳에만. 이동 중·알림·출발 직전에는 없음.

## iOS 확장 대비
- **공유 가능한 것**: `domain/`(진행 엔진, 알림 정책, 노선망·경로, 이어 가기, 이벤트 정의) + `assets/subway.json`. Android·JVM API를 쓰지 않도록 테스트가 막는다(`MetricsTest.domainIsPlatformFree`: android/java import, `Math.`, `System.` 금지 → 2026-12-22 `java.util.PriorityQueue`·`Math.toRadians`를 순수 Kotlin으로 교체).
- **경로**: iOS 진출이 결정되면 `domain`을 Kotlin Multiplatform `shared` 모듈로 옮기고(kotlinx.serialization은 KMP 지원), iOS는 Swift 앱에서 이 모듈을 프레임워크로 쓴다. 시간은 지금처럼 `nowMs: Long`을 인자로 받는다(플랫폼 시계에 의존하지 않음).
- **플랫폼별로 새로 만들 것**: 위치(CoreLocation, 백그라운드 위치는 iOS 정책상 "사용 중" 권한 + 백그라운드 모드 필요), 진행 표시(Live Activity/Dynamic Island ↔ Android ProgressStyle), 알람음·진동(iOS는 무음 모드에서 소리 제약 — 시장 조사 참고), 저장(UserDefaults/파일), 지오코딩(CLGeocoder), 지도 연결(Apple 지도 URL).
- **주의**: iOS는 백그라운드 실행 제약이 Android와 달라 지하 구간 시간 추정·알림 타이밍을 iOS에서 따로 실측해야 한다.
