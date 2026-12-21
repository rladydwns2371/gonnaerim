# 출시 체크리스트 (Google Play)

상태: ✅ 완료 · 🟡 초안/부분 · ⬜ 미착수 · 🔒 사용자 승인·계정 필요

## 빌드
- ✅ targetSdk 36 / compileSdk 36 / minSdk 26 (2026-08-31 이후 신규 앱 요구: 36)
- ✅ release: R8 minify + 리소스 shrink 설정
- 🟡 AAB 빌드 — `scripts/dev.sh release` (서명 없으면 업로드 불가, 아래 키 참조)
- 🔒 업로드 키 생성(keystore) — 분실 시 복구 불가하므로 사용자가 보관 위치 결정. Play App Signing 사용 권장
- ⬜ versionCode 증가 규칙(빌드마다 +1)
- ⬜ 실기기 2종 이상(삼성 One UI, Pixel) 릴리스 빌드 스모크 테스트

## 정책
- ✅ 백그라운드 위치·배터리 예외 요청·전체화면 인텐트 미사용 (D-004)
- 🟡 포그라운드 서비스(location) 선언 — 시연 영상 미제작 (store/DATA_SAFETY.md)
- 🟡 개인정보처리방침 — store/PRIVACY_POLICY.md 초안. 🔒 공개 URL 필요(GitHub Pages 등 = 외부 공개)
- 🟡 데이터 보안 양식 — store/DATA_SAFETY.md 초안 (Geocoder 항목 결정 필요)
- ⬜ 콘텐츠 등급 설문, 타겟 연령(만 14세 이상 권장), 광고 포함 여부(없음)
- ✅ OSM ODbL 출처 표기(앱 설정 화면, 스토어 설명)

## 스토어
- 🟡 등록정보 문구·ASO — store/LISTING.md
- 🟡 스크린샷 원본 — docs/screenshots (문구 오버레이 버전 ⬜)
- ⬜ 그래픽 이미지 1024×500, 고해상도 아이콘 512×512 (벡터 마크에서 export)
- 🔒 개발자 계정(25 USD, 신원 확인)

## 테스트 트랙
- 🔒 내부 테스트 → 🔒 비공개 테스트: 신규 개인 계정은 **테스터 12명 이상, 14일 연속 참여** 후 프로덕션 신청 가능
- ⬜ 실제 탑승 테스트 — FIELD_TEST.md 시나리오
- ⬜ Android vitals(ANR/크래시) 확인

## 출시 후
- ⬜ 리뷰 응답 템플릿, 제조사별 배터리 안내 보강
