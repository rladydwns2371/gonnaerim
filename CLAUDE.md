# 곧내림 (Gonnaerim) — 대중교통 하차 알림 Android 앱

한 번 정해 두면 매일 출발할 때 저절로 켜져, 이동 중 진행 상황을 알림에 띄우고 갈아타는 곳·도착지 직전에 울린다. 길찾기는 하지 않는다(D-038). 서버 없음, 위치는 기기 안에서만(예외: 고르는 화면의 지도에서 보는 지역이 지도 서버로 전달, D-031·D-053).

## 시작할 때
1. `docs/PROGRESS.md`(현재 상태·다음 작업)를 먼저 읽는다. 필요한 문서만 그때 연다.
2. 빌드/테스트는 반드시 `scripts/dev.sh` 사용(경로에 한글 → 가상 드라이브 우회, 워크트리마다 따로 연결됨). `bash scripts/dev.sh test` / `build` / `ci`(테스트+lint+빌드, GitHub Actions와 동일) / `install`.

## 규칙
- 핵심 로직은 `app/src/main/kotlin/.../domain`(순수 Kotlin, Android 의존 금지) + 단위 테스트. 로직 변경 시 테스트 먼저/함께.
- "완료" 주장 전 `dev.sh test` 통과 + 실제 빌드 확인. 실행하지 않은 테스트를 성공으로 기록하지 않는다(TEST_REPORT는 실측/시뮬레이션/미검증 구분).
- 위치: Foreground Service(type=location)와 매일 알림의 울타리에서만. `ACCESS_BACKGROUND_LOCATION`은 매일 알림을 저절로 켜는 데만 쓰고, 없어도 눌러서 켤 수 있어야 한다(D-037). `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 추가 금지(Play 정책, D-004). `USE_FULL_SCREEN_INTENT`는 내릴 때 알람 화면(`RingActivity`)에만 쓰고, 없어도 알림으로 끌 수 있어야 한다(D-043). `SYSTEM_ALERT_WINDOW`도 폰을 쓰는 중에 `RingActivity`를 여는 데만 쓴다(D-048).
- 위치·검색어를 외부로 전송하는 기능, 계정, 유료 API, 외부 배포·Play 제출·git push는 사용자 승인 필요.
- 저장소는 public(github.com/rladydwns2371/gonnaerim). 키·토큰·서명 파일·개인정보를 커밋하지 않는다(Secret Scan이 막음, `.github/workflows/README.md`).
- 추정값은 추정이라고 표시한다(Confidence). 잘못된 정보를 확정적으로 보여주지 않는다.
- **UI 작업(화면·알림·아이콘·색·문구) 전에는 `docs/DESIGN_SYSTEM.md`를 반드시 읽고 따른다.** 색은 뜻 이름(`MaterialTheme.colors`)으로만 쓰고, 빨강(`urgent`)은 하차 알람 전용이다. 규칙을 바꿔야 하면 문서와 DECISIONS.md를 함께 고친다. 화면은 라이트·다크 모두 에뮬레이터 캡처로 확인한다.
- UI 문구는 짧은 해요체. 아이콘·워드마크는 `scripts/brand_assets.py`로 만든다.
- 의존성 추가는 이유를 DECISIONS.md에 한 줄로 남긴다. DI 프레임워크·Room은 쓰지 않는다(규모 대비 과함).
- 데이터 갱신: `scripts/osm_extract_routes.py` → `scripts/build_subway_data.py` (ODbL 출처 표기 유지). 버스정류장은 `scripts/build_bus_stops.py`(연 1회).

## 기록
- 작업 끝: PROGRESS.md 갱신, 의미 있는 결정은 DECISIONS.md, 실수·피드백은 FEEDBACK.md(재발 방지책 포함), 기능 상태는 FEATURES.md.
- 커밋은 기능 단위. 메시지 끝에 Co-Authored-By 줄.

## 문서 지도
PRODUCT · MARKET_RESEARCH · FEATURES · ARCHITECTURE · DESIGN_SYSTEM · DECISIONS · PROGRESS · FEEDBACK · TEST_REPORT · FIELD_TEST · FIELD_FEEDBACK_<회차>(실사용 피드백 기록 틀) · RELEASE_CHECKLIST · DEV_LOG (모두 docs/)
