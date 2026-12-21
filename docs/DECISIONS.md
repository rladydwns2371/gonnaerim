# 의사결정 기록

형식: ID · 날짜 · 결정 · 이유 · 대안

| ID | 날짜 | 결정 | 이유 | 검토한 대안 |
|---|---|---|---|---|
| D-001 | 2026-12-21 | 서비스명 **곧내림**, 패키지 `com.gonnaerim.app` | Play 검색상 충돌 없음, 알림에서 자연스럽게 읽힘, 버스·지하철 공통 | 다왔어, 졸아도돼, 내릴참, 타는중 (MARKET_RESEARCH) |
| D-002 | 2026-12-21 | Android 네이티브(Kotlin+Compose) | FGS·알림·Live Update가 핵심 | Flutter, React Native |
| D-003 | 2026-12-21 | 서버 없음, 지하철 데이터는 OSM에서 추출해 번들 | 운영비 0, 키 노출 없음, 오프라인 | ODsay(무료 30회/일, 캐싱 금지), TAGO/서울 API(키·트래픽 한도) |
| D-004 | 2026-12-21 | 백그라운드 위치·배터리 예외 직접 요청·전체화면 인텐트 미사용 | Play 정책 심사 리스크. 사용자 시작 FGS + while-in-use로 충분 | ACCESS_BACKGROUND_LOCATION 자동 탑승 감지(Rejected R2) |
| D-005 | 2026-12-21 | 도착 알람은 채널 소리 대신 앱이 USAGE_ALARM으로 직접 재생(최대 30초) | 무음·진동 모드에서도 깨우기 위해 | 채널 소리(무음 모드에서 묵음) |
| D-006 | 2026-12-21 | 급행·직통 계통 데이터 제외 | 완행 기준 "남은 역 수"의 정확성 우선 | 급행 포함(역 수 틀어짐) |
| D-007 | 2026-12-21 | 지하에서 위치 끊기면 시간 추정 + 60초 조기 알림 + "추정" 표시 + 사용자 보정 | 늦은 알림이 가장 큰 실패. 정직한 표시 | 실시간 열차 위치 API(키·프록시 필요 → P2) |
| D-008 | 2026-12-21 | 지도 화면 없음 | 핵심 가치("지도 앱을 다시 열 필요 없음"), 비용·정책 단순화 | MapLibre+OpenFreeMap(P2) |
| D-009 | 2026-12-21 | Skill은 마크다운만 프로젝트 범위로 설치(android-ninja, TDD, debugging, verification) | 훅·스크립트 자동 실행·권한 자동 승인 위험, 컨텍스트 절약 | OMC, Ralph, ECC, BMAD, UI/UX Pro Max (research/SKILLS_REVIEW.md) |
| D-010 | 2026-12-21 | 빌드는 subst G: 드라이브에서 | AGP가 비ASCII 경로 거부, junction은 실제 경로로 해석됨 | 폴더 이름 변경(사용자 폴더라 보류), android.overridePathCheck(빌드 실패 위험) |
| D-011 | 2026-12-21 | 브랜드 마크를 "하차 벨 버튼(원+아래 꺾쇠)"으로 변경 | 초기 "아래 화살표+바닥선"이 상태 표시줄에서 다운로드 아이콘으로 오인됨 | — |
| D-012 | 2026-12-21 | 의존성: play-services-location, datastore, serialization, lifecycle-service만 추가. Navigation/Hilt/Room 제외 | 화면 5개·단일 모듈 규모 | 템플릿의 Navigation3 |
| D-013 | 2026-12-21 | allowBackup=false | 개인정보처리방침의 "기기에만 저장"과 일치. 즐겨찾기 복원은 P2(사용자 동의 후) | Auto Backup(Google 계정에 저장) |
