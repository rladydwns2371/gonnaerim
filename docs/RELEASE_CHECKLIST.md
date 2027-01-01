# 출시 체크리스트 (Google Play)

상태: ✅ 완료 · 🟡 초안/부분 · ⬜ 미착수 · 🔒 사용자 승인·계정 필요

## 빌드
- ✅ targetSdk 36 / compileSdk 37.2 / minSdk 26 (2026-08-31 이후 신규 앱 요구: 36)
- ✅ release: R8 minify + 리소스 shrink 설정
- 🟡 AAB 빌드 — `scripts/dev.sh release` (서명 없으면 업로드 불가, 아래 키 참조)
- ✅ 업로드 키 생성·서명 확인(2026-12-31), 백업은 사용자 — `scripts/make_upload_key.ps1`(저장소 밖 `~/gonnaerim-key`에 생성). 키 파일과 비밀번호를 따로 백업. Play App Signing 사용
- ⬜ versionCode 증가 규칙(빌드마다 +1)
- ⬜ 실기기 2종 이상(삼성 One UI, Pixel) 릴리스 빌드 스모크 테스트

## 정책
- ✅ 배터리 예외 직접 요청 미사용 (D-004)
- ⬜ 전체화면 인텐트 선언: Play Console에서 알람 앱으로 신고. 거절되면 권한을 빼고 알림으로 끄는 방식으로 출시 (D-043)
- ⬜ "다른 앱 위에 표시": 따로 내는 신고서는 찾지 못함(2026-12-29 Play 도움말 확인). 거절되면 권한을 빼고 위쪽 알림으로 (D-048)
- ⬜ 백그라운드 위치 선언서 + 시연 영상 제출, 거절 시 권한 제거판 준비 (D-037)
- 🟡 포그라운드 서비스(location) 선언 — 시연 영상 미제작 (store/DATA_SAFETY.md)
- ✅ 개인정보처리방침 — store/PRIVACY_POLICY.md(0.6.1에 맞춤), 공개 주소 https://gonnaerim.web.app/privacy.html (2027-01-01)
- ✅ 데이터 보안·권한 선언 답변 — store/DATA_SAFETY.md(대략적인 위치, 검색 기록을 "수집"으로 신고). 제출할 때 양식 문구와 다시 대조
- ⬜ 정확한 위치 선언(2027-01-27부터 의무) — 문구는 store/DATA_SAFETY.md 3장
- ⬜ 콘텐츠 등급 설문, 타겟 연령(만 14세 이상 권장), 광고 포함 여부(AdMob 연동 시 "있음"으로 변경)
- ✅ OSM ODbL 출처 표기(앱 설정 화면, 스토어 설명)

## 스토어
- ✅ 등록정보 문구·ASO — store/LISTING.md
- ✅ 홈페이지 https://gonnaerim.web.app 공개(2027-01-01). ⬜ **스토어 페이지가 열린 뒤** `index.html`의 `class="soon"`을 지우고 배포(신청 폼 → 받기 버튼과 QR). ⬜ 정식 출시 뒤 30일 안에 Firestore `testers` 삭제(방침에 적은 약속)
- 🟡 스크린샷 원본 — docs/screenshots (문구 오버레이 버전 ⬜)
- ✅ 그래픽 이미지 1024×500, 고해상도 아이콘 512×512 (`scripts/brand_assets.py` → docs/store/)
- 🔒 개발자 계정(25 USD, 신원 확인)

## 테스트 트랙
- 🔒 내부 테스트 → 🔒 비공개 테스트: 신규 개인 계정은 **테스터 12명 이상, 14일 연속 참여** 후 프로덕션 신청 가능
- ⬜ 실제 탑승 테스트 — FIELD_TEST.md 시나리오
- ⬜ Android vitals(ANR/크래시) 확인

## 사업 검증 (BUSINESS_KPI.md)
- ✅ KPI·판단 절차 문서, 이벤트 설계(ANALYTICS.md), 이벤트 입구·광고 배치 규칙 코드
- 🔒 Firebase 프로젝트(Analytics·Crashlytics) — 연동 시 방침·데이터 보안·끄기 스위치 함께
- ⚠ 광고 버전을 올리기 전에 Play "판매자 상태"를 다시 확인(주소·전화번호 공개됨) → BUSINESS_KPI.md 5장
- 🔒 AdMob 계정·앱 등록·UMP 동의, `AD_ID` 권한, app-ads.txt(개발자 웹사이트 필요)
- ✅ 의견 메일 주소(`AppLinks.FEEDBACK_EMAIL`)
- 🔒 iOS 랜딩 공개·신청 폼(`AppLinks.IOS_WAITLIST_URL`)

## 출시 후
- ⬜ 리뷰 응답 템플릿, 제조사별 배터리 안내 보강
