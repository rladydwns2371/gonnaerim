# 곧내림 (Gonnaerim)

[![Android CI](https://github.com/rladydwns2371/gonnaerim/actions/workflows/android-ci.yml/badge.svg)](https://github.com/rladydwns2371/gonnaerim/actions/workflows/android-ci.yml)
[![Secret Scan](https://github.com/rladydwns2371/gonnaerim/actions/workflows/secret-scan.yml/badge.svg)](https://github.com/rladydwns2371/gonnaerim/actions/workflows/secret-scan.yml)
[![CodeQL](https://github.com/rladydwns2371/gonnaerim/actions/workflows/codeql.yml/badge.svg)](https://github.com/rladydwns2371/gonnaerim/actions/workflows/codeql.yml)

한 번 정해 두면 매일 출발할 때 저절로 켜져, 지하철·버스에서 **내릴 곳까지 얼마나 남았는지** 알림창·상태 표시줄에 계속 보여 주고, **내리기 직전에 확실하게 깨워 주는** Android 앱입니다.
서버·계정 없이 동작하고, 위치 계산은 모두 기기 안에서 합니다. 밖으로 나가는 것은 내릴 곳을 고를 때뿐입니다: 지도를 열면 보고 있는 지역이 지도 서버(OpenFreeMap)로, 검색어는 주소를 찾기 위해 휴대폰의 지오코딩 서비스(Google)로 전달됩니다.

| 매일 알림 | 알림 정하기 | 이동 중 | 알림창 | 내릴 때(잠금 화면) |
|---|---|---|---|---|
| ![](docs/screenshots/50_home.png) | ![](docs/screenshots/51_edit.png) | ![](docs/screenshots/52_trip.png) | ![](docs/screenshots/53_shade.png) | ![](docs/screenshots/54_ring.png) |

> **지금 상태(0.7.1)**: Play 비공개 테스트 심사 중이며 실사용 테스트 중입니다. 스크린샷은 에뮬레이터 + 가짜 GPS이고, 저절로 켜기와 잠금 화면 알람은 아직 실제 폰에서 검증하지 못했습니다. 실사용에서 나온 문제와 고친 과정은 [FEEDBACK](docs/FEEDBACK.md)과 [FIELD_FEEDBACK_1](docs/FIELD_FEEDBACK_1.md)에 있습니다.

## 무엇을 하나요
- **매일 알림** — 알람 시계처럼 갈아타는 곳·도착지·요일만 정하면, 출발할 때 저절로 켜지고 하루 한 번 울림(자정에 다시 준비). 곳마다 지하철·버스를 고르고, 더 울리려면 복제. 시각은 정하지 않음.
- **저절로 켜기** — 지금 있는 곳 둘레 200m에 울타리(geofence)를 치고, 벗어나면 앱을 열지 않아도 이동 추적을 시작. 평소에는 위치를 계속 추적하지 않음.
- **오프라인 데이터** — 지하철 38개 노선·980역과 전국 버스정류장 약 20.6만 곳을 번들. 초성 검색, 지도에서 역·정류장·장소 고르기. 지하철 역 순서는 안에서 계산하고 길찾기 화면은 없음([D-038](docs/DECISIONS.md)).
- **진행 알림** — 남은 역·시간·진행률을 Android 16 Live Update(ProgressStyle)로, 이전 버전은 진행 막대로.
- **하차 알람** — 2역 전 짧은 진동 + 앞 역을 떠난 직후 끌 때까지 울림(무음 모드에서도). 잠금 화면이나 쓰던 앱 위에 뜨는 화면을 밀어서 끔.
- **지하 구간 추정** — GPS가 끊기면 마지막 기준점에서 시간으로 추정하고 "추정"이라고 표시, 불확실한 만큼 일찍 알림. 역을 눌러 바로잡을 수 있음.
- **지하철 + 버스·도보 이어 가기** — 지하철 구간은 역 기준, 버스·도보 구간은 좌표(직선거리) 기준으로 한 이동에 이어 붙임.
- **복구** — 프로세스가 죽어도 저장된 엔진 상태로 이어서 진행, 같은 알림을 두 번 보내지 않음.

## 기술
| | |
|---|---|
| 언어·UI | Kotlin, Jetpack Compose, Material 3 |
| SDK | min 26 / target 36 / compile 37 |
| 위치 | Fused Location → 없으면 LocationManager, Foreground Service(type=location). 출발은 geofence로 감지 |
| 저장 | DataStore(설정·매일 알림), AtomicFile JSON(진행 중 이동) |
| 지도 | MapLibre + OpenFreeMap(정류장을 고를 때만) |
| 테스트 | 순수 Kotlin `domain/` 단위 테스트 + 에뮬레이터 GPS 시뮬레이션([TEST_REPORT](docs/TEST_REPORT.md)) |

```
app/src/main/kotlin/com/gonnaerim/app/
├── domain/    순수 Kotlin(Android 의존 없음) — 노선망, 진행 엔진, 알림 정책, 매일 알림
├── alarm/     매일 알림: 울타리로 출발 감지, 자정·재부팅 처리
├── data/      DataStore, 진행 중 이동 저장
├── location/  위치 수신(적응형 간격)
├── service/   Foreground Service, 알림 버튼 처리
├── notify/    알림 채널·진행 알림·알람 재생
└── ui/        Compose 화면, ViewModel, 디자인 토큰
```
자세한 설계: [ARCHITECTURE](docs/ARCHITECTURE.md) · 결정 기록: [DECISIONS](docs/DECISIONS.md)

## 설계에서 고민한 것
- **Play 정책 안에서 "반드시 울리기"** — 배터리 최적화 예외를 직접 요청하지 않음([D-004](docs/DECISIONS.md)). 전체화면 인텐트는 내릴 때 알람에만 쓰고, 없으면 알림으로 끔([D-043](docs/DECISIONS.md)). "항상 허용" 위치는 매일 알림을 저절로 켜는 데만 쓰고, 허용하지 않아도 알림을 한 번 눌러 켤 수 있음([D-037](docs/DECISIONS.md)).
- **운영비 0원** — 유료 경로 API 대신 OSM 데이터를 오프라인 번들([D-003](docs/DECISIONS.md)). 규모별 비용 추정은 [PRODUCT](docs/PRODUCT.md).
- **정직한 표시** — 추정값은 추정이라고 표시하고, 늦게 울리느니 일찍 울림([D-007](docs/DECISIONS.md)).

## AI 도구와 함께 만든 방식
[Claude Code](https://claude.com/claude-code)로 개발했습니다. 에이전트가 같은 기준으로 일하도록 저장소 안에 작업 규칙과 기록을 둡니다.
- [CLAUDE.md](CLAUDE.md) — 작업 규칙(로직은 `domain/` + 테스트 먼저, 실행하지 않은 테스트를 성공으로 기록하지 않기, 금지 권한)
- [PROGRESS](docs/PROGRESS.md) · [FEEDBACK](docs/FEEDBACK.md)(실수와 재발 방지책) · [TEST_REPORT](docs/TEST_REPORT.md)(실측/시뮬레이션/미검증 구분) · [DEV_LOG](docs/DEV_LOG.md)
- `.claude/skills/` — 프로젝트 범위로만 설치한 마크다운 스킬(훅·자동 실행 스크립트 없음, [D-009](docs/DECISIONS.md))

AI가 코드를 만드는 만큼 **키가 섞여 들어가는 사고**를 CI에서 막습니다 → [보안](#보안--ci)

## 빌드
JDK 17, Android SDK 37이 필요합니다.
```
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
Windows + 비ASCII 경로에서는 `bash scripts/dev.sh ci`(가상 드라이브로 우회, [F-001](docs/FEEDBACK.md)).
지하철 데이터 갱신: `scripts/osm_extract_routes.py` → `scripts/build_subway_data.py`. 버스정류장: `scripts/build_bus_stops.py`.

## 보안 · CI
| | |
|---|---|
| Android CI | 단위 테스트 → lint → 디버그 APK(아티팩트) |
| Secret Scan | 모든 push·PR에서 gitleaks 전체 이력 스캔(AI 키 형식 추가 규칙) + 서명 키·`local.properties`·`.env` 금지 파일 검사 |
| CodeQL | Kotlin 정적 보안 분석(주간 재분석) |
| Dependency Review · Dependabot | PR이 들이는 취약 의존성 차단, 주간 버전 업데이트 |
| 저장소 설정 | Secret scanning push protection, main 강제 푸시 금지 |

자세히: [.github/workflows/README.md](.github/workflows/README.md) · [SECURITY.md](SECURITY.md)

## 데이터 출처
지하철 노선·역 데이터 © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/).
버스정류장: 국토교통부 전국 버스정류장 위치정보([공공데이터포털](https://www.data.go.kr/data/15067528/fileData.do)). 배경 지도 © [OpenFreeMap](https://openfreemap.org) © OpenMapTiles, 데이터 © OpenStreetMap contributors.

## 라이선스
© 2026 yongjun. All rights reserved. 코드는 포트폴리오 열람용으로 공개합니다. 오픈소스 라이선스를 부여하지 않으므로, 허락 없이 복제·수정·재배포(앱 재출시 포함)할 수 없습니다.
(위 지하철 데이터는 ODbL, `.claude/skills/` 안의 스킬은 각 폴더의 LICENSE를 따릅니다.)
