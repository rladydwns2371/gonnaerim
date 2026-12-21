# 실험 기록 (블로그용)

주제: "Claude Code에 스타트업 팀 역할을 맡겨 하루 만에 Android MVP를 만들 수 있나"
기간: 2026-12-21 (1세션, 컨텍스트 요약 1회)

## 사람의 개입
| 시점 | 개입 | 이유 |
|---|---|---|
| 시작 | 프로젝트 지시문 1회 | — |
| 초반 | Android SDK 라이선스 동의(선택지 클릭) | 라이선스 수락은 사용자 권한 |
그 외 코드·설계·테스트 개입 없음. 출시 관련(키, 계정, 공개 URL)은 승인 대기로 남김.

## Skill 선택
- 설치(프로젝트 범위, 마크다운만): claude-android-ninja, superpowers의 test-driven-development / systematic-debugging / verification-before-completion
- 거절: oh-my-claudecode(권한 자동 승인 훅), ralph(`--dangerously-skip-permissions` 반복 실행), everything-claude-code·BMAD·ui-ux-pro-max(대량 스크립트·훅), build-android(우회 모드·라이선스 없음), mobile-app-skill(범용·중복)
- 기준: 실행 파일·훅이 있는가, 권한을 우회하는가, 이미 있는 기능과 겹치는가 (research/SKILLS_REVIEW.md)
- 체감: systematic-debugging의 "원인 단정 전 재현" 원칙이 F-013에서 실제로 오판(백그라운드 위치 제한)을 바로잡음.

## 에이전트 활용
- 병렬 서브에이전트: 시장·경쟁 조사, 기술 타당성·API·비용 조사, Skill 저장소 검토 → 각 문서로 산출
- 나머지(설계·구현·테스트)는 메인 세션에서 직접. 이유: 하나의 앱에 강하게 엮인 작업이라 나누면 맥락 손실이 큼

## 기술적 걸림돌과 해결
1. 프로젝트 경로의 한글 → AGP 빌드 거부. junction 실패 → `subst G:` 가상 드라이브(F-001)
2. Overpass API 과부하 → Geofabrik 덤프 + pyosmium 로컬 추출(F-003)
3. adb로 한글 입력 불가 → 디버그 전용 인텐트 extra(F-010)
4. Git Bash 경로 변환이 gradle·cmd를 망가뜨림 → 스크립트에서 명령별로 끄고 켬
5. **가짜 GPS 시뮬레이션이 실제 버그 2개를 잡음**: 지하에서 같은 좌표 반복 시 추정 미전환(F-011), 신호 복귀 위치를 '튐'으로 거부해 환승 알림 누락(F-012). 단위 테스트만으로는 못 잡았던 종류
6. 다크 모드 글자색(루트 Surface 없음) — 스크린샷 검수로 발견(F-014 인근)

## 숫자(실측만)
- 단위 테스트 34개, 에뮬레이터 시나리오 14개, 커밋 기능 단위
- 번들 데이터 110KB(38노선·980역), 디버그 APK 약 13.7MB, 릴리스 AAB 3.9MB
- 서버 비용 0원(서버 없음)

## 남은 질문(블로그 후속편)
- 실제 지하철에서 시간 추정이 몇 역 오차인가?
- 제조사 배터리 정책에서 30분 이상 살아남는가?
- 비공개 테스트 12명·14일 요건을 1인 개발자가 어떻게 채우나?
