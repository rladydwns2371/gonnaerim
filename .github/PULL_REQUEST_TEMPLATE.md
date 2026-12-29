## 요약
<!-- 무엇을 왜 바꿨는지 한두 줄 -->

## 확인
- [ ] `bash scripts/dev.sh ci` 통과(단위 테스트·lint·디버그 빌드)
- [ ] 로직 변경이면 `domain/` 단위 테스트를 추가·갱신했다
- [ ] 에뮬레이터·실기기에서 본 것과 못 본 것을 구분해 적었다(TEST_REPORT: 실측/시뮬레이션/미검증)

## 정책·보안
- [ ] 새 권한 없음 — 있다면 이유를 적었다(`ACCESS_BACKGROUND_LOCATION`·`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 금지, `USE_FULL_SCREEN_INTENT`·`SYSTEM_ALERT_WINDOW`는 내릴 때 알람에만, D-004·D-043·D-048)
- [ ] 위치·검색어를 기기 밖으로 보내지 않는다 — 보낸다면 승인 받았다
- [ ] 키·토큰·서명 파일 없음(Secret Scan·Forbidden Files 체크 green)
- [ ] 새 의존성이면 DECISIONS.md 에 이유 한 줄

## 문서
- [ ] PROGRESS.md · FEATURES.md 갱신 (해당 시 DECISIONS · FEEDBACK)
