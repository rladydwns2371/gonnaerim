# GitHub Actions

| 워크플로 | 언제 | 하는 일 | 실패하면 |
|---|---|---|---|
| [android-ci.yml](android-ci.yml) | push·PR(main), 문서만 바뀐 변경은 제외 | 단위 테스트 → lint → 디버그 APK, 리포트·APK 아티팩트(14일). main push·수동 실행 시 Gradle 의존성 그래프 제출 | 로컬에서 `bash scripts/dev.sh ci` 로 재현 |
| [secret-scan.yml](secret-scan.yml) | **모든** push·PR(main), 매주 월 09:00 KST | gitleaks 로 전체 git 이력 스캔(체크섬 검증한 바이너리, `.gitleaks.toml` 규칙) + 서명 키·`local.properties`·`.env` 같은 금지 파일 검사 | 키를 **먼저 폐기(rotate)** 한 뒤 이력에서 제거. 이력에 남은 키는 지워도 이미 노출된 것으로 본다 |
| [codeql.yml](codeql.yml) | push·PR(main), 매주 월 10:00 KST | Kotlin 정적 보안 분석(security-and-quality) → Security 탭. CodeQL 이 앱의 Kotlin 버전을 아직 지원하지 않으면 이 잡 안에서만 지원 버전(`KOTLIN_MAX`)으로 내려 분석 | Security › Code scanning 에서 확인. "Kotlin version … too recent" 면 `KOTLIN_MAX` 확인 |
| [dependency-review.yml](dependency-review.yml) | PR(main) | PR 이 새로 들이는 의존성의 취약점(moderate 이상)·GPL/AGPL 라이선스 차단 | PR 코멘트 참고 |
| [../dependabot.yml](../dependabot.yml) | 매주 월 09:00 KST | Gradle·Actions 버전 업데이트 PR(묶음) | — |

## 원칙
- 권한은 `contents: read` 가 기본, 필요한 잡만 더 연다(`security-events: write` 등).
- 같은 브랜치의 이전 실행은 `concurrency` 로 취소한다.
- 외부 바이너리는 SHA-256 을 대조한 뒤에만 실행한다(gitleaks).
- code scanning(CodeQL·gitleaks SARIF)·의존성 그래프 제출은 public 저장소에서만 돈다(비공개면 건너뜀).

## 저장소 설정(코드 밖)
- Secret scanning + **Push protection**: 알려진 형식의 키는 push 단계에서 GitHub 가 거부한다. (비공급자 패턴 탐지는 개인 저장소에서 켤 수 없어 gitleaks 규칙이 그 역할을 한다.)
- Dependabot alerts / security updates, Private vulnerability reporting 켬.
- main 룰셋: 강제 푸시·삭제 금지(1인 개발이라 PR 필수는 걸지 않음).
- 머지된 브랜치 자동 삭제.

## 로컬 조기 경보(선택)
```
pip install pre-commit
pre-commit install          # 커밋마다 gitleaks·개인키·큰 파일 검사
pre-commit run --all-files
```
