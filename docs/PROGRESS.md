# 진행 상황

마지막 갱신: 2027-01-01

## 현재 상태
- MVP 기능(P0 15개 + P1 대부분) 구현, 단위 테스트 42개 통과, 에뮬레이터 시나리오 18개 수행(TEST_REPORT.md).
- 2026-12-22 추가: 지하철↔버스·도보 **이어 가기**(TripMode.MIXED, D-014), 이동 화면 **경로 약도** + **"지도 앱에서 보기"**(이동 화면·진행 알림·하차 알림, D-015).
- 릴리스 AAB 빌드 가능(미서명). 스토어 문서 초안 완료(docs/store/).
- 2026-12-22: GitHub public 저장소(rladydwns2371/gonnaerim) + Actions(Android CI·Secret Scan·CodeQL·Dependency Review·Dependabot, D-016). 로컬 `dev.sh ci` = CI와 같은 태스크.
- 2026-12-22: 사업 검증 체계 — BUSINESS_KPI.md(iOS 진출 기준), ANALYTICS.md(이벤트), 이벤트 입구 `Telemetry`(전송 없음, 디버그 logcat), 광고 배치 규칙 `AdPolicy`, iOS 랜딩 초안(docs/landing), domain 플랫폼 독립 테스트(D-017~020).
- 2026-12-23: **1차 실사용 테스트 → 전면 개선(0.2.0)**. 원인·선택·결과는 [FIELD_FEEDBACK_1.md](FIELD_FEEDBACK_1.md), 결정은 D-021~D-026. 단위 테스트 88개.
- 새 알림 로직은 **시뮬레이션으로만** 확인. 실제 지하·버스·실기기는 2차 테스트 필요(FIELD_TEST.md).
- 2026-12-23: **UI 개편**(D-027~030) — 카드를 없애고 노선도 중심으로 홈·경로·이동·하차 알림·설정을 다시 짬, "곧" 마크, 대비 개선. 전후 비교 `screenshots/40_…`, 상태별 `41_…`, 기준은 DESIGN_SYSTEM.md. 새 화면 설치본은 `dist/gonnaerim-0.2.0-redesign-personal.apk`(`0.2.0-personal`은 개편 전 화면). 스토어 스크린샷은 새 화면으로 다시 찍어야 함.
- 2026-12-26: **지도에서 정류장 고르기**(D-031~034) — OpenFreeMap 배경 지도 + 번들 정류장 20.6만 곳, 이름·번호 검색. 에뮬레이터에서만 확인(TEST_REPORT). 설치본 `dist/gonnaerim-0.2.0-map-personal.apk`. 처음으로 `INTERNET` 권한이 생겨 스토어 문서(개인정보·데이터 보안)를 고쳤고, 데이터 보안 답변은 제출 전에 다시 정해야 함.
- 2026-12-26: **버스에서 위치가 끊겨도 알림**(D-035) — 시간으로 추정해 울리고, 신호가 돌아오면 바로잡는다. 단위 테스트 112개, 에뮬레이터에서만 확인. 설치본 `dist/gonnaerim-0.2.0-bus-personal.apk`(지도 포함, 이전 설치본 대체).
- 2026-12-27: **매일 알림으로 전환(0.3.0)**(D-037~040): 길찾기 화면을 없애고, 횟수·내릴 곳·요일만 정하면 집·회사를 나설 때 저절로 켜진다. 코드는 `alarm/DailyAlarms.kt`, `domain/DailyAlarm.kt`. 에뮬레이터에서만 확인(TEST_REPORT). 설치본 `dist/gonnaerim-0.3.1-personal.apk`.
- 2026-12-27: **알림 하나 = 하루 한 번 + 복제(0.4.0)**(D-042): 갈 때/올 때 묶음을 없애고, 출발지(선택)·갈아타는 곳들·도착지를 정하며 곳마다 지하철/버스를 따로 고른다. 자정에 다시 준비. 예전 알림은 `LegacyAlarm`이 둘로 나눠 옮긴다. 설치본 `dist/gonnaerim-0.4.0-personal.apk`.
- 2026-12-28: **저절로 켜지지 않던 문제 수정 + 밀어서 끄는 알람 화면(0.5.0)**(D-043·D-044, F-044·F-045). 에뮬레이터에서 재현·확인, 실기기 미검증. 설치본 `dist/gonnaerim-0.5.0-personal.apk`.
- 2026-12-28: **브랜드 디자인 개편(0.6.0)**(D-045~047) — 화면 위쪽을 역 안내판으로(평상시 네이비 → 준비 노랑 → 하차 빨강), 빨강은 알람 전용, 새 워드마크·아이콘·스토어 이미지. 기능과 동작은 그대로. 에뮬레이터에서만 확인(TEST_REPORT). 설치본 `dist/gonnaerim-0.6.0-personal.apk`(0.5.0의 수정 포함).
- 2026-12-29: **밀어도 안 꺼지던 버그 수정 + 쓰던 앱 위로 알람 화면 띄우기(0.6.1)**(D-048, F-047·F-048). 에뮬레이터에서 재현·확인, 실기기 미검증. 브랜치 `fix/ring-over-apps`, 설치본 `dist/gonnaerim-0.6.1-personal.apk`.
- 2026-12-31: **출시 준비** — 업로드 키 생성·서명 확인, 의견 메일 등록, 스토어 문서 3종을 0.6.1에 맞춰 다시 씀, 홈페이지 `site/`(D-049·D-050). Play 개발자 계정은 본인 확인 검토 중.
- 2027-01-01: **홈페이지 공개** https://gonnaerim.web.app (방침: `/privacy.html`). 다시 올리기: `npx firebase-tools deploy --only hosting`(사용자 승인 후). 실제 휴대폰·iOS Safari·인스타그램 안 브라우저는 미검증.
- 2027-01-01: 홈페이지 개선(첫 문구, 메일 신청 폼, 출시 후 QR, 여백 축소, 방침 접근성; D-051) — **공개함**. Firestore(서울, `testers`)를 만들고 공개 페이지에서 신청이 저장되는 것과 읽기가 막히는 것을 확인. 신청 명단은 Firebase 콘솔에서 본다. 앱: 설정에 홈페이지·방침 링크, 위치 안내 문구를 데이터 보안 답변과 맞춤. 스토어 스크린샷 5장 완성.
- 2027-01-01: **준비 화면(0.6.2)**(D-052) — 첫 알림 저장 뒤 권한 다섯 가지를 차례로 켠다. 에뮬레이터에서만 확인(TEST_REPORT). 설치본 `dist/gonnaerim-0.6.2-personal.apk`, 스토어용 `dist/gonnaerim-0.6.2-play.aab`. Play 개발자 계정 인증 완료, "앱 만들기" 가능.
- 2027-01-01: **고르기 화면을 지도 하나로(0.7.0)**(D-053) — 역·정류장·장소를 같은 지도에서, 출발지는 지금 있는 곳부터. 에뮬레이터에서만 확인. 설치본 `dist/gonnaerim-0.7.0-personal.apk`, 스토어용 `dist/gonnaerim-0.7.0-play.aab`. 바뀐 개인정보처리방침(`site/privacy.html`)은 아직 공개본에 올리지 않음.

## 사용자 결정/승인 대기
1. 업로드 키 백업(생성은 완료, 저장소 밖에 사본 필요). Play App Signing을 쓰면 분실해도 Play Console에서 재설정을 요청할 수 있다
2. Play Console에 개인정보처리방침 주소 입력(https://gonnaerim.web.app/privacy.html)
3. 데이터 보안 답변 확인(store/DATA_SAFETY.md: 지도 지역과 검색어를 "수집"으로 신고)
4. 실시간 열차 정보(P2) 도입 여부 — 서울 열린데이터광장 키 발급 + 프록시(Cloudflare Workers) 필요
5. 사업 검증 도구(BUSINESS_KPI.md 4장): Firebase 프로젝트·AdMob 계정 생성과 SDK 연동 승인, iOS 랜딩 공개·신청 폼

## 다음 작업(우선순위)
**▶ 지금: 출시 전 마지막 확인 대기 (사용자, 2027-01-01)**
- FIELD_TEST.md "출시 전 마지막 확인"(0.7.0) 순서대로. 기록을 켜 두어야 실패해도 원인을 알 수 있다.
- 볼 것: 저절로 켜지는지와 얼마나 늦는지, 잘못 켜지거나 울리는지, 배터리, 제조사 절전 기능의 영향.
- 다음 세션: 정확도 기록과 의견을 `FIELD_FEEDBACK_2.md`로 정리 → 실패하는 테스트로 재현 → 수정.

0. 화면에서 안 쓰게 된 코드 정리: `TripSuggester`, `PrefsStore`의 저장한 길 함수
1. 2차 결과로 추정 속도(D-022)와 알림 거리(D-023) 보정
2. OSS 라이선스 화면(F#31)
3. 데이터: 노선명 정리("인천국제공항철도"→"공항철도", "부산 동해선 광역전철"→"동해선"), 광주 2호선 개통 구간 확인
4. 스토어 스크린샷(새 디자인으로 다시), FGS 시연 영상
5. P2: 버스 정류장 순서 데이터·실시간 열차 위치(키 필요, 승인 사항)

## 빠른 시작
```
bash scripts/dev.sh test        # 단위 테스트
bash scripts/dev.sh build       # 디버그 APK
bash scripts/dev.sh ci          # 테스트+lint+빌드(GitHub Actions와 동일)
bash scripts/dev.sh emu         # 에뮬레이터(pixel36)
bash scripts/dev.sh install && bash scripts/dev.sh run 강남
bash scripts/dev.sh sim "강남,역삼,선릉,삼성,종합운동장,잠실새내,잠실" 40 3 [끊김시작역:끊김끝역]
bash scripts/dev.sh sim "강남,역삼,선릉,@37.4992;127.0633" 20 3   # 좌표 지점(버스 구간) 포함
bash scripts/dev.sh release     # AAB (서명 설정 없으면 미서명)
```
