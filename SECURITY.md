# 보안 정책

## 취약점 제보
공개 이슈 대신 GitHub의 **Security › Report a vulnerability**(비공개 제보)로 알려 주세요. 확인 후 답변드려요.

## 이 앱이 다루는 데이터
- 이동 중 위치는 Foreground Service에서 받아 **기기 안에서만** 처리합니다. 매일 알림을 저절로 켜려고 앱이 닫혀 있을 때도 울타리(geofence)로 출발을 감지합니다("항상 허용"을 켠 경우). 앱 서버·계정이 없습니다.
- 출발지나 내릴 곳을 고르는 지도를 열면 보고 있는 지역이 지도 서버(OpenFreeMap)로 전달됩니다.
- 장소 검색어는 기기의 Geocoder(OS 제공)로 전달됩니다.
- 홈페이지에서 출시 소식을 신청하면 메일 주소를 Firestore에 저장합니다(앱과 별개).
- "지도 앱에서 보기"를 누르면 그때의 좌표가 사용자가 고른 지도 앱으로 전달됩니다.
- 자동 백업은 꺼져 있습니다(`allowBackup=false`).

자세한 내용: [docs/store/PRIVACY_POLICY.md](docs/store/PRIVACY_POLICY.md), [docs/store/DATA_SAFETY.md](docs/store/DATA_SAFETY.md)

## 저장소 보안 장치
- **비밀값 스캔**: 모든 push·PR에서 gitleaks로 전체 이력 검사 + GitHub Secret scanning push protection. AI 도구 사용 중 흔한 키 형식(Anthropic·OpenAI 호환·xAI·Google)을 추가 규칙으로 잡습니다([.gitleaks.toml](.gitleaks.toml)).
- **금지 파일 검사**: 서명 키(`*.jks`, `*.keystore`), `keystore.properties`, `local.properties`, `google-services.json`, `.env` 는 추적되면 CI가 실패합니다. 서명 정보는 저장소 밖 `keystore.properties`(git 무시)에 둡니다.
- **정적 분석**: CodeQL(Kotlin), **의존성**: Dependabot alerts·업데이트, PR Dependency Review.

## 키가 커밋됐다면
1. 해당 키를 즉시 폐기·재발급합니다(이력에서 지워도 이미 노출된 것으로 봅니다).
2. 그다음 이력에서 제거합니다(`git filter-repo` 등) — 강제 푸시가 필요하면 main 룰셋을 잠시 풀고 다시 켭니다.
