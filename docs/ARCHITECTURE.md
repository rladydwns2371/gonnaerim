# 아키텍처

## 기술 선택
| 항목 | 선택 | 이유 |
|---|---|---|
| 플랫폼 | Android 네이티브(Kotlin, Compose, Material 3) | 핵심이 Foreground Service·알림·Live Update(ProgressStyle) 같은 플랫폼 API. Flutter/RN은 결국 네이티브 브리지가 필요하고 Android-only 출시라 이점 없음 |
| 최소/대상 SDK | min 26 / target 36 / compile 36 | 2026-08-31부터 신규 앱 target 36 필수. 26 미만은 점유율 미미 |
| 위치 | Fused Location(Play 서비스) → 없으면 LocationManager | 정확도·배터리 균형, GMS 없는 기기 대비 |
| 저장 | DataStore(설정·즐겨찾기), AtomicFile JSON(진행 중 이동) | 서비스가 동기적으로 복구해야 해서 이동 상태는 파일. Room은 과함 |
| 직렬화 | kotlinx.serialization | 도메인 모델 그대로 저장 |
| DI | 수동(Application 컨테이너) | 객체 5개 수준 |
| 지하철 데이터 | OSM 추출 → `assets/subway.json`(110KB, 38노선·980역) | 무료·오프라인·키 불필요. ODbL 표기 |
| 장소 검색 | 기기 Geocoder | 무료, 키 불필요. 정확도는 제한적(P2: Kakao Local via 프록시) |
| 지도 | 없음 | 핵심 가치가 "지도를 안 봐도 됨". 비용·정책 리스크 제거 |
| 서버 | 없음 | 운영비 0원. 실시간 API 도입 시 Cloudflare Workers 프록시(research/TECH_FEASIBILITY.md) |

## 구조
```
app/src/main/kotlin/com/gonnaerim/app/
├── domain/          순수 Kotlin. 단위 테스트 대상
│   ├── Geo.kt            거리·선분 투영
│   ├── Trip.kt           TripPlan/TripStop/AlertSettings (직렬화)
│   ├── SubwayNetwork.kt  노선망, 검색(초성), 다익스트라 경로(환승 비용)
│   ├── ProgressEngine.kt 위치/시간 → 진행률·남은 역·ETA·신뢰도, 상태 직렬화
│   └── AlertPolicy.kt    준비/도착 알림 시점, 중복 방지 키
├── data/            DataStore(PrefsStore), ActiveTripStore(AtomicFile)
├── location/        LocationTracker(Fused/플랫폼, 적응형 간격)
├── service/         TripService(FGS), TripActionReceiver(알림 버튼), TripStatusHolder(StateFlow)
├── notify/          채널, 진행 알림(ProgressStyle/Live Update), 알림 문구, AlertPlayer(알람음·진동·TTS)
└── ui/              AppViewModel, AppRoot(화면 전환·권한), screens/, theme/
```

## 핵심 흐름
1. 사용자가 목적지 선택 → `AppViewModel`이 현재 위치로 가까운 역 자동 선택 → `SubwayNetwork.route()` → `TripPlan`.
2. 출발: `TripService.start()`가 `ActiveTrip`을 파일에 저장 후 FGS 시작(화면이 보일 때만 → while-in-use 권한으로 충분).
3. 서비스: 위치 수신 시 `ProgressEngine.onFix`, 5초마다 `progressAt(now)` → `AlertPolicy.evaluate` → 알림/알람 → 상태 저장(15초 또는 알림 시) → 진행 알림 갱신(문구가 바뀔 때만).
4. 위치 간격: 남은 6분 또는 3km 이내 4초, 그 외 10초.
5. 종료: 사용자 종료, 도착 3분 후 자동, 4시간 초과 시 자동. 종료 시 위치 해제·상태 파일 삭제.

## 위치 추정 전략
- **지하철**: 역 사이 직선 구간에 GPS 투영(오차 300m 이하만, 경로 1.5km 이탈 시 무시, 앞쪽 구간만 탐색). 신호가 60초 이상 없으면 마지막 기준점에서 예상 소요 시간(거리/11m/s + 정차 30초, 환승 300초)으로 추정 → `ESTIMATED` 표시, 알림을 60초 일찍. 사용자가 역을 눌러 기준점 보정 가능.
- **지점(버스 등)**: 목적지까지 직선 거리. 속도 EMA로 ETA. 추정하지 않음(지상 구간 가정).
- **위치 튐**: 오차 범위를 넘는 50m/s 초과 이동 거부, 실측 기준점 대비 400m 초과 역행 거부.

## 복구
- `START_STICKY` + `ActiveTripStore`. 프로세스 재시작 시 저장된 엔진 상태·발송한 알림 키로 이어서 진행(중복 알림 없음).
- 백그라운드에서 재시작이 OS에 막히면 "앱을 열어 다시 시작" 알림.

## 알려진 한계
- 지하 구간 정확도는 시간 추정에 의존(실시간 열차 위치 API 미도입). 급행 미지원(완행 기준).
- 버스는 노선·정류장 순서 없이 거리 기반.
- OSM 데이터 품질에 의존(신규 개통 노선 반영 지연 가능).
