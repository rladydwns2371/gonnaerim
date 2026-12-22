# 분석 이벤트 설계

목적: BUSINESS_KPI.md의 K5~K7·K9를 측정. **현재 상태: 이벤트 입구(`metrics/Telemetry`)만 연결, 기기 밖 전송 없음**(디버그 빌드는 logcat 태그 `GonnaerimEvent`).

## 이벤트
| 이벤트 | 언제 | 매개변수(허용 값) | KPI |
|---|---|---|---|
| `onboarding_complete` | 온보딩 끝 | 없음 | 활성화율 |
| `trip_start` | 이동 시작 | mode(subway/point/mixed), legs(1/2/3+, 환승 포함 구간 수), stops(1-3/4-7/8-15/16+), from(new/favorite/recent) | 핵심 기능 이용률 |
| `alert_fired` | 준비·하차·환승 알림 1회 | kind(prepare/arrive), target(transfer/destination), leg(rail/free), source(gps/estimated) | **K7**(arrive+destination), 추정 비율 |
| `trip_end` | 이동 종료 | reason(manual/auto_arrived/time_limit), duration(0-10/10-20/20-40/40-60/60+), reached(true/false) | 완주율, 중도 종료율 |
| `map_open` | 지도 앱에서 보기 | from(trip_screen/notification) | 기능 사용률 |
| `favorite_saved` | 즐겨찾기 추가 | 없음 | 재사용 의향 |
| `feedback_open` | 의견 보내기 누름 | 없음 | — |
| `ios_interest_open` | 아이폰 버전 소식 받기 누름 | 없음 | K8 보조 |

- MAU·D7 리텐션은 분석 도구의 기본 활성 사용자·리텐션 보고서를 쓴다(별도 이벤트 불필요).
- 보내지 않는 것: 좌표, 역·장소 이름, 검색어, 경로, 정확한 시각·분, 기기 식별자를 매개변수로 넣는 것.

## 안전장치
1. 타입: `AppEvent`는 enum·구간 문자열만 받는다(`domain/metrics/AppEvent.kt`).
2. 허용 목록: `EventPrivacy.ALLOWED` 밖의 이벤트·키·값은 `Telemetry.log`가 버린다.
3. 테스트: `MetricsTest` — 모든 이벤트 조합이 허용 목록 통과, 좌표·자유 문자열 거부, Firebase 길이 제한 이내.

## 분석 도구를 붙이는 방법(승인 후)
1. 사용자가 Firebase 프로젝트 생성 → `app/google-services.json`(저장소에 올리지 않음, .gitignore) 
2. Firebase BoM·analytics(·crashlytics) 의존성 추가, DECISIONS.md에 이유 기록
3. `EventSink` 구현 하나 추가 → `Telemetry.sink = FirebaseSink(...)`(설정 스위치가 꺼져 있으면 Noop)
4. 설정 화면 "사용 통계 보내기" 스위치, 개인정보처리방침·데이터 보안 갱신
5. 디버그 뷰로 이벤트 확인 후 TEST_REPORT에 기록
