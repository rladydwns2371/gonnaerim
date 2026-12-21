# Claude Code 스킬/플러그인 저장소 검토 (하차 알림 앱용)

- 검토일: 2026-12-21 · 방법: `gh api`로 각 저장소의 현재 HEAD 트리/파일을 직접 읽음 (설치·클론·스크립트 실행 없음)
- 검토용 다운로드 위치: `C:\Users\USER\AppData\Local\Temp\claude\skillreview\<repo>\` (마크다운만 받음)
- 대상 프로젝트: Kotlin + Jetpack Compose, 위치 기반 하차 알림(포그라운드 서비스·위치 권한·알림·정확 알람이 핵심)

## 1. 한눈에 보기

| # | 저장소 | 라이선스 | 마지막 커밋 | ★ | 구성 | 실행 코드/훅 | 판정 |
|---|---|---|---|---|---|---|---|
| 1 | obra/superpowers | MIT | 2026-12-12 (`522986d`, v7.1.0) | 341.6k | 스킬 15개 + 플러그인 매니페스트 | SessionStart 훅(using-superpowers 전문을 매 세션 주입), brainstorming 로컬 웹서버(node), executing-plans/SDD bash 스크립트 | **일부 채택 (스킬 3개, 마크다운만)** |
| 2 | Yeachan-Heo/oh-my-claudecode | MIT | 2026-12-21 (`60ad965`, v5.28.0) | 41.4k | 파일 9,731개, 스킬 100개, 에이전트 19개, dist/ 6천여 파일 | 훅 10종(UserPromptSubmit·SessionStart·PreToolUse·**PermissionRequest** 등, 모두 node), npm `postinstall`, `omc-setup`이 기본값으로 `~/.claude/CLAUDE.md` **덮어씀** | 거부 |
| 3 | snarktank/ralph | MIT | 2026-02-02 (`6c53cb0`) | 22.5k | `ralph.sh` 루프 + 스킬 2개(prd, ralph) | `claude --dangerously-skip-permissions` 무한 반복 실행 | 거부 |
| 4 | affaan-m/everything-claude-code | MIT | 2026-12-21 (`8e117c8`) | 326.0k | 파일 5,262개, 스킬 329개, 에이전트 72개, rules, 명령 99개 | 훅 7종(전부 `node -e` 인라인), `npx ecc-universal setup`, install.ps1/sh | 거부 |
| 5 | bmad-code-org/BMAD-METHOD | MIT | 2026-12-13 (`466d382`) | 57.1k | 스킬 57개(method/core-tools/toolsmith/creative/founder) | `npx bmad-method` 설치기, uv/Python 스크립트 66개(스킬 내부), tools/hooks | 거부 |
| 6 | nextlevelbuilder/ui-ux-pro-max-skill | MIT | 2026-12-21 (`3e3f09b`) | 166.3k | 디자인 스킬 7개, CSV/JSON 데이터 약 3MB | 핵심 워크플로가 `python scripts/search.py` 실행 전제, CLI(npm) | 거부 |
| 7 | rcosteira79/android-skills | MIT | 2026-11-10 (`fa39ae2`) | 196 | 스킬 21개(Android/KMP, 순수 마크다운) | 스킬 내 실행 코드 없음(저장소 루트 `scripts/upstream-drift.sh`는 관리용) | 우수하지만 #8과 중복 → **대안** |
| 8 | Drjacky/claude-android-ninja | Apache-2.0 | 2026-09-29 (`5d40f86`) | 152 | 스킬 1개 + references 40개(약 2MB) + assets(Gradle 템플릿) | `scripts/validate_translations.py/.sh`(선택 도구, 제외 가능), `.github/scripts`(CI용) | **채택 (Android 코어)** |
| 9 | zshnarz/build-android | 없음 | 2026-03-14 (`173b248`) | 3 | SKILL.md 1개(1,422줄, 51KB) | "BYPASS MODE — never asks questions", 셸 명령·`curl`로 gradle-wrapper.jar 다운로드 지시 | 거부 |
| 10 | crgeee/google-playstore-toolkit | MIT | 2026-02-21 (`888c2e1`) | 5 | 에이전트 8개 + 명령 1개 + 스킬 1개(마크다운만) | 없음 | 보류 (출시 단계에서 재검토) |
| 11 | deonmenezes/mobile-app-skill | MIT | 2026-10-08 (`e037b5f`) | 9 | 스킬 약 40개(대부분 iOS/RN/Expo) + 타 저장소 재배포본 | Python/bash 스크립트(ASC 업로드 등) | 거부 |
| + | android/skills (Google 공식) | Apache-2.0 | 2026-12-17 (`8e780ad`) | 11.1k | 스킬 44개(마크다운 위주) | 일부 스킬에 Python/바이너리(r8-analyzer, play-policy-insights, android-profiler의 `trace_processor`) | 선택적 (아래 참조) |

> 별 수·날짜는 2026-12-21 기준 `gh repo view` / `commits?per_page=1` 결과. 라이선스는 GitHub이 NOASSERTION으로 표시한 OMC·BMAD·deonmenezes도 LICENSE 파일 본문은 MIT.

## 2. 저장소별 상세

### 1) obra/superpowers
- 내용: TDD, systematic-debugging, verification-before-completion, writing-plans, executing-plans, subagent-driven-development, brainstorming, git-worktrees, code-review 등 개발 방법론 스킬.
- 설치: `/plugin marketplace add` → 플러그인. 플러그인으로 깔면 `hooks/hooks.json`의 **SessionStart 훅**이 startup/clear/compact마다 `using-superpowers/SKILL.md`(3.2KB)를 컨텍스트에 주입하고 "어떤 응답 전에도 스킬 호출"을 강제 → 상시 비용 + 과잉 트리거.
- 실행 코드: brainstorming은 시각 보조용 로컬 서버(`server.cjs`, `start-server.sh`), executing-plans/SDD는 `scripts/task-start`, `task-done`, `sdd-workspace` 등 bash 스크립트를 필수로 호출. systematic-debugging에는 `find-polluter.sh`(선택, JS 테스트용).
- 품질: 스킬 단위 지침은 간결하고 검증된 편. TDD/디버깅/완료 전 검증 3종은 스크립트 없이 독립적으로 동작.
- 결론: 플러그인 설치는 하지 않고 **스크립트가 필요 없는 3개 폴더의 마크다운만 복사**.

### 2) Yeachan-Heo/oh-my-claudecode (OMC)
- 멀티 에이전트 오케스트레이션(autopilot, ralph, team, tmux 워커, 외부 CLI 위임).
- **보안 우려**: `PermissionRequest` 훅(`permission-handler.mjs`)이 "안전"하다고 판단한 Bash 명령을 자동 승인(`behavior: 'allow'`). UserPromptSubmit 훅(keyword-detector, skill-injector)이 매 프롬프트마다 node 실행·컨텍스트 주입. `omc-setup`은 기본적으로 `~/.claude/CLAUDE.md`를 덮어쓰고, README는 `~/.claude/settings.json` 수정을 안내. npm 패키지 `postinstall` 존재.
- 토큰: 스킬 100개 설명 + 훅 주입 + 대형 CLAUDE.md → 상시 비용 큼.
- 결론: 거부.

### 3) snarktank/ralph
- PRD(JSON)를 다 끝낼 때까지 에이전트를 반복 실행하는 루프. Claude 모드에서 `claude --dangerously-skip-permissions --print`를 반복 호출 → 권한 우회가 설계의 일부.
- 스킬 2개(prd, ralph)는 PRD 작성·변환용 마크다운이나 루프 스크립트 전제. 결론: 거부.

### 4) affaan-m/everything-claude-code (ECC)
- 스킬 329개·에이전트 72개·rules(상시 로드 표준)·메모리/학습 훅. 훅 7종(SessionStart, UserPromptSubmit, Pre/PostToolUse, PreCompact, Stop, SessionEnd)이 전부 `node -e` 인라인 코드.
- Kotlin/Android 관련 스킬(android-clean-architecture, kotlin-coroutines-flows, kotlin-testing 등)은 마크다운이지만 #8과 중복이고 깊이가 얕음.
- 트리 기준 명시적 텔레메트리 모듈은 확인되지 않음. 결론: 거부(규모·훅·중복).

### 5) bmad-code-org/BMAD-METHOD
- 애자일 역할(PM/아키텍트/개발자 등) 기반 워크플로. v7은 `npx bmad-method` 또는 `npx skills add` 설치, uv·Node 22 필요, 스킬 내부에 Python 스크립트 다수.
- 1인 Android 앱에는 과한 프로세스이며, 오케스트레이션은 superpowers 3종 하나로 제한. 결론: 거부.

### 6) nextlevelbuilder/ui-ux-pro-max-skill
- 핵심이 `python scripts/search.py`로 CSV DB(스타일·색·폰트, 약 3MB)를 검색하는 구조 → 코드 실행 필요. 웹 스택 중심이며 `jetpack-compose.csv`(12KB) 하나만 관련.
- 결론: 거부. Compose UI/M3 가이드는 #8의 theming/accessibility/compose-patterns 레퍼런스로 충분.

### 7) rcosteira79/android-skills
- 21개의 작은 스킬(android-dev, compose + references 18개, kotlin-coroutines, kotlin-flows, android-testing, android-data-layer, datastore, android-debugging, android-ux 등). 순수 마크다운, 최신(Nav3, 2026-11).
- 주의: 스킬 간 라우팅이 `android-skills:compose`처럼 **플러그인 네임스페이스 이름**을 쓴다. 프로젝트에 폴더만 복사하면 이름이 `compose`가 되어 참조가 어긋남.
- 위치/포그라운드 서비스/알림/정확 알람 주제가 없음 → 이 앱의 핵심 영역을 못 다룸.
- 결론: #8과 범위가 거의 같아 둘 중 하나만. #8 채택, 이것은 대안.

### 8) Drjacky/claude-android-ninja
- 단일 스킬 + "context ladder": SKILL.md(120줄, 약 20KB)는 라우팅 표와 규칙만 담고, `references/*-quick.md`(약 40줄) → 전체 레퍼런스의 **해당 섹션만** 읽도록 명시("전체 레퍼런스 통째 로드 금지").
- 이 앱에 직접 필요한 내용: `android-notifications.md`(채널, 포그라운드 서비스 알림, API 36+ Live Updates/ProgressStyle), `android-permissions.md`(위치 런타임 권한, **Android 17/API 37 위치 개인정보 변경**, 백그라운드 위치는 별도 단계, 지속 위치는 FGS type `location`), architecture/Hilt/Room 3/DataStore/Navigation3/coroutines/testing/edge-to-edge.
- `workflows.md`가 Android CLI 사용 시 "명시적 요청 없이 `android init` 실행·설치 금지", 실기기 데이터 변경 금지 등 안전 규칙을 포함.
- 실행 코드: `scripts/validate_translations.*`(번역 검증 도구)만 있고 SKILL.md는 이를 참조하지 않음 → 복사에서 제외.
- 결론: **Android 코어로 채택**.

### 9) zshnarz/build-android
- 1,422줄짜리 자율 빌더. "BYPASS MODE — never asks questions, makes all decisions", 필요 시 `curl`로 gradle-wrapper.jar를 master 브랜치에서 받으라고 지시, 라이선스 없음, ★3. 결론: 거부.

### 10) crgeee/google-playstore-toolkit
- Play 심사 대비 리뷰 에이전트 8개(manifest, privacy, security, billing 등) + `playstore-requirements` 스킬(마크다운). 실행 코드 없음. 백그라운드 위치·`USE_EXACT_ALARM` 등 언급 있음.
- 마지막 갱신 2026-02 → 정책 최신성 의문, ★5. 출시 직전에 Google 공식 정책 문서와 대조 후 재검토(지금은 보류).

### 11) deonmenezes/mobile-app-skill
- 대부분 iOS/SwiftUI/React Native/Expo 스킬이고, Android 쪽은 Google `android/skills`(navigation-3, testing-setup, r8-analyzer, play-policy-insights 등)의 **재배포 사본**. App Store 업로드용 Python/bash 스크립트 포함. 결론: 거부(원본을 쓰면 됨).

### + Google 공식 Android CLI / android/skills
- 로컬: `C:\Users\USER\Android\Sdk\cmdline-tools\latest\bin\android.exe` (v1.1.17205650). `android help`로 확인한 명령: create, build, run, install, emulator, device, screen, layout, input, preview(Compose @Preview → PNG), docs(공식 지식베이스 검색), studio, sdk, analyze, profiler, **signals**(Crashlytics 필드 텔레메트리 조회), auth(Google 로그인), skills, update, init.
- `android init`: "환경 초기화, 설정·디렉터리·**기본 스킬** 설치". README에 따르면 기본 스킬은 `android-cli` 하나이고, `--project`를 주지 않으면 **감지된 모든 에이전트의 사용자(전역) 스킬 폴더**에 설치(에이전트 폴더가 없으면 `~/.gemini/antigravity/skills`). 프로젝트 범위는 `android skills add <id> --project=<경로>`. → `init`은 전역 변경이므로 실행하지 않는 것을 권장.
- `devtools/android-cli/SKILL.md`(726줄, 37KB): 대부분 `android help` 출력의 복사본이며, "PATH에 없으면 `curl ... | bash`/`install.cmd`로 설치"하라는 지시가 있음. 현재 `android.exe`가 PATH에 없을 가능성이 높아 불필요한 설치 시도를 유발할 수 있음 → 스킬 대신 CLAUDE.md에 경로 한 줄을 적는 편이 토큰·안전 면에서 유리.
- 그 밖의 공식 스킬 중 관련 있는 것: `security/android-permissions-security`(30KB), `system/edge-to-edge`(14KB), `navigation/navigation-3`, `testing/testing-setup`. 모두 #8과 주제가 겹치므로 지금은 넣지 않고, #8에서 부족한 점이 확인되면 그때 하나씩 추가.

## 3. 비교 포인트

- **상시 컨텍스트 비용**: 프로젝트 스킬은 이름+description(스킬당 약 100~150토큰)만 상시 로드되고 본문은 트리거될 때 로드. 문제는 훅 주입(superpowers 플러그인, OMC, ECC)과 상시 rules/CLAUDE.md(OMC, ECC). 폴더 복사 방식은 훅이 없으므로 이 비용이 0.
- **코드 실행**: OMC·ECC·BMAD·ui-ux-pro-max·ralph·deonmenezes는 node/python/bash 실행이 설계의 일부. superpowers도 플러그인 설치 시 훅이 셸을 실행.
- **권한 우회**: OMC(PermissionRequest 자동 승인), ralph(`--dangerously-skip-permissions`), build-android("never asks").
- **중복**: Android 지식은 #4(ECC kotlin/android), #7, #8, Google 공식, #11(재배포)이 겹침 → #8 하나. 오케스트레이션/방법론은 #1, #2, #3, #4, #5가 겹침 → #1의 3개 스킬만.

## 4. 추천 설치 목록 (프로젝트 범위, 폴더 복사만)

대상: `C:\Users\USER\Desktop\좌표기반 알람 시스템(app)\.claude\skills\`
원칙: 마크다운/레퍼런스/템플릿 텍스트만 복사. 훅·스크립트·플러그인 매니페스트·이미지 제외. 각 폴더에 원 저장소 LICENSE를 함께 둠(Apache-2.0/MIT 고지 의무).

### A. Android 코어 — Drjacky/claude-android-ninja @ `5d40f862493a5e43daffa2cfaf5619a013b8f114`
대상 폴더: `.claude/skills/claude-android-ninja/`

| 원본 경로 | 복사 | 비고 |
|---|---|---|
| `SKILL.md` | O | 진입점, 라우팅 |
| `references/` (40개 .md, 약 2MB) | O | 필요한 섹션만 읽도록 설계, 디스크에만 존재 |
| `assets/` (33개, 약 108KB: convention plugin .kt, `*.template`, QUICK_REFERENCE.md) | O | 코드 템플릿(텍스트), 실행되지 않음 |
| `LICENSE.md` | O | Apache-2.0 고지 |
| `scripts/`, `.github/`, `README.md`, `claude-android-ninja.png` | X | 실행 코드/불필요 |

### B. 개발 방법론(오케스트레이션 1개) — obra/superpowers @ `522986dabe61efd8bee711a6ffe30df679cf6195`

| 원본 경로 | 대상 폴더 | 제외 |
|---|---|---|
| `skills/test-driven-development/` (`SKILL.md`, `writing-good-tests.md`) | `.claude/skills/test-driven-development/` | 없음 |
| `skills/systematic-debugging/` 중 `SKILL.md`, `root-cause-tracing.md`, `defense-in-depth.md`, `condition-based-waiting.md` | `.claude/skills/systematic-debugging/` | `find-polluter.sh`, `condition-based-waiting-example.ts` |
| `skills/verification-before-completion/SKILL.md` | `.claude/skills/verification-before-completion/` | 없음 |
| 루트 `LICENSE` | 각 폴더에 사본 | — |

- 스킬 본문 안의 `superpowers:test-driven-development` 같은 참조는 복사 후 이름이 `test-driven-development`가 되지만 의미상 그대로 연결됨(원하면 접두어만 지워도 됨).
- 제외 이유: `using-superpowers`(모든 응답 전 스킬 호출 강제), `brainstorming`(17KB, 로컬 웹서버 전제, 과잉 트리거), `executing-plans`/`subagent-driven-development`(bash 스크립트 필수), `writing-plans`(위 두 스킬을 필수 하위 스킬로 요구 — Claude Code 기본 plan 모드로 대체), `using-git-worktrees`/`finishing-a-development-branch`(프로젝트가 아직 git 저장소 아님).

### 예상 토큰 비용
- 상시: 스킬 4개 description ≈ 500~700토큰. 훅/CLAUDE.md 주입 없음.
- 트리거 시: claude-android-ninja SKILL.md ≈ 5~6k, quick 레퍼런스 ≈ 1k, 섹션 ≈ 2~5k / TDD ≈ 2.5k(+테스트 레퍼런스 2k) / 디버깅 ≈ 2.5k / 검증 ≈ 1k.

### 스킬 대신 CLAUDE.md에 둘 한 줄 (권장)
- `Android CLI: C:\Users\USER\Android\Sdk\cmdline-tools\latest\bin\android.exe (설치됨, 재설치·android init 금지). 명령 목록은 android.exe help.`

## 5. 보류/나중에

- 출시 단계: crgeee `skills/playstore-requirements/`(@`888c2e1453d0eb4c0202c889e94ed017592d5202`) — 백그라운드 위치·FGS 선언·Data Safety 점검용. 최신 Play 정책과 대조 후 도입 판단.
- #8로 부족할 때만: Google `android/skills` @`8e780adf75c24cefcd8d0f239c4b9cd0a4227724`의 `security/android-permissions-security/` 또는 `system/edge-to-edge/` (마크다운만, 실행 파일 없음).
- 대안 코어: #8 대신 rcosteira79 `plugins/android-skills/skills/{android-dev,compose,kotlin-coroutines,kotlin-flows,android-testing,android-data-layer,datastore}` (@`fa39ae26f224fac45b32280f66ac839ae57b4c64`) — 단, `android-skills:` 접두어 참조를 수정해야 하고 위치/FGS/알림 주제가 없음. 두 세트를 동시에 넣지 말 것.
