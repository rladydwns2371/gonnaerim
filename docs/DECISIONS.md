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
| D-008 | 2026-12-21 | 지도 화면 없음 → **D-015로 일부 변경** | 핵심 가치("지도 앱을 다시 열 필요 없음"), 비용·정책 단순화 | MapLibre+OpenFreeMap(P2) |
| D-009 | 2026-12-21 | Skill은 마크다운만 프로젝트 범위로 설치(android-ninja, TDD, debugging, verification) | 훅·스크립트 자동 실행·권한 자동 승인 위험, 컨텍스트 절약 | OMC, Ralph, ECC, BMAD, UI/UX Pro Max (research/SKILLS_REVIEW.md) |
| D-010 | 2026-12-21 | 빌드는 subst G: 드라이브에서 | AGP가 비ASCII 경로 거부, junction은 실제 경로로 해석됨 | 폴더 이름 변경(사용자 폴더라 보류), android.overridePathCheck(빌드 실패 위험) |
| D-011 | 2026-12-21 | 브랜드 마크를 "하차 벨 버튼(원+아래 꺾쇠)"으로 변경 | 초기 "아래 화살표+바닥선"이 상태 표시줄에서 다운로드 아이콘으로 오인됨 | — |
| D-012 | 2026-12-21 | 의존성: play-services-location, datastore, serialization, lifecycle-service만 추가. Navigation/Hilt/Room 제외 | 화면 5개·단일 모듈 규모 | 템플릿의 Navigation3 |
| D-013 | 2026-12-21 | allowBackup=false | 개인정보처리방침의 "기기에만 저장"과 일치. 즐겨찾기 복원은 P2(사용자 동의 후) | Auto Backup(Google 계정에 저장) |
| D-014 | 2026-12-22 | 지하철·버스를 오가는 이동은 구간을 이어 붙인 한 이동(MIXED)으로 처리. 지하철 구간은 역 기준, 버스·도보 구간은 좌표(직선거리) 기준 | 사용자 지시: "버스는 정류장 단위로 맞출 필요 없이 좌표 기반 알람 목적에 맞추면 됨". 새 데이터·API·키 없이 구현 가능 | 버스 노선 데이터(OSM 버스 노선 / TAGO·서울 버스 API — 키·프록시 필요) |
| D-015 | 2026-12-22 | 지도: 앱 안에는 타일 없는 **경로 약도**(역·좌표만으로 그림) + "지도 앱에서 보기"(geo: 링크로 휴대폰 지도 앱에 현재 좌표 전달) | 사용자 요청 "알림 오면 바로 현재 위치를 볼 수 있게". 타일 SDK는 API 키·계정이 필요하고 보는 위치가 타일 서버로 나감(승인 사항). geo: 전달은 사용자가 누를 때만 | Google Maps SDK(키·Cloud 계정), MapLibre+공개 타일(위치 노출·타일 정책), 네이버·카카오 지도 SDK(개발자 등록). 2026-12-22 사용자 확인: 약도로 충분, 앱 안 실제 지도는 넣지 않음 |
| D-016 | 2026-12-22 | 개인 GitHub public 저장소로 관리 + Actions: Android CI(테스트·lint·APK), Secret Scan(gitleaks 전체 이력 + 금지 파일), CodeQL, Dependency Review, Dependabot. 저장소 설정: push protection, main 강제 푸시 금지 | 사용자 요청(포트폴리오·코드 관리). AI 도구 사용으로 키 유입 경로가 많아 비밀값 스캔을 모든 push·PR에 건다. 공개 전에 비공개로 먼저 올려 스캔 green 확인 | PR 필수 브랜치 보호(1인 개발이라 과함), gitleaks-action(조직 저장소는 유료 라이선스, 바이너리 직접 설치로 대체) |
| D-017 | 2026-12-22 | 사업 검증 KPI(BUSINESS_KPI.md)로 iOS 진출을 판단. 분석·광고·오류 수집은 **코드 입구만 먼저**(`Telemetry`/`EventSink`, `AdPolicy`) 두고 SDK 연동은 계정·승인 후 | 사용자 지시(초기부터 측정 고려). SDK·계정 없이도 이벤트 위치·개인정보 경계를 지금 확정해 두면 연동이 파일 하나로 끝남. 연동 전에는 "수집 없음"이 그대로 사실 | 지금 Firebase·AdMob 바로 연동(계정·google-services.json·동의 화면·방침 변경이 먼저 필요) |
| D-018 | 2026-12-22 | 분석 이벤트는 허용 목록 + 구간 값만. 좌표·역/장소 이름·검색어·정확한 시각 전송 금지 | 이동 기록 재구성 방지, 위치정보 관련 규제 부담 회피 | 역 이름 등 상세 이벤트(분석엔 유용하나 이동 경로 노출) |
| D-019 | 2026-12-22 | 광고는 이동 중이 아닐 때 홈·설정 배너만. 전면·앱 열기·보상형·알림 속 광고 없음 | 사용자 지시(하차 알림·긴급 상호작용 방해 금지), Live Update 정책(홍보 금지) | 전면 광고(수익↑, 핵심 경험 훼손) |
| D-020 | 2026-12-22 | domain은 플랫폼 독립(Kotlin Multiplatform 이전 가능) 유지, 테스트로 강제 | iOS 확장 시 엔진·정책 재사용 | 지금 KMP 모듈 분리(아직 iOS 결정 전이라 과함) |
| D-017 | 2026-12-22 | 의존성 일괄 업데이트(AGP 9.0.1→9.5.3, Gradle 9.1.0→9.9.4, Kotlin 2.3.20→2.5.0, Compose BOM 2026.12.00, core 1.20.0 등 — Dependabot PR #1~#4 내용) + **compileSdk 37.2**(`release(37) { minorApiLevel = 2 }`), targetSdk는 36 유지 | 빌드 도구 classpath 취약점 알림(netty·bouncycastle 등) 해소. 최신 androidx가 compileSdk 37.1 이상을 요구. compileSdk는 컴파일 API만 바꾸고 실행 동작(targetSdk)은 그대로. F-002의 "android-37.0 이름 문제"는 minor API DSL로 해결 | PR 4개를 따로 머지(서로 의존: androidx↔compileSdk, AGP↔Gradle이라 단독으로는 깨짐) |
