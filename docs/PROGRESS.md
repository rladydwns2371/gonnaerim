# 진행 상황

마지막 갱신: 2027-01-02

## 현재 상태
- **0.7.1(versionCode 12)이 비공개 테스트(Alpha)에 게시됨**(2027-01-01 23:20, 대한민국, 구글 그룹 테스터). 2027-01-02 Play Console에서 확인: 정책 문제 없음, 참여한 테스터 0명.
- **실기기 미검증**: 소리·진동, 저절로 켜기, 버스·환승은 0.7.1로 아직 확인하지 않았다. 에뮬레이터에서는 출발 감지부터 밀어서 끄기까지 통과(TEST_REPORT).
- 앱: 매일 알림을 정하면(지도 하나로 고르기, D-053) 출발할 때 저절로 켜지고(D-037), 내리기 전에 밀어서 끄는 알람 화면이 뜬다(D-043·D-048). 첫 저장 뒤 준비 화면에서 권한을 켠다(D-052). 단위 테스트 146개.
- 홈페이지 https://gonnaerim.web.app 공개(`site/`, 방침은 `/privacy.html`). 출시 전이라 메일 신청 폼이 보이고, 신청은 Firestore `testers`(서울)에 쌓인다. 배포: `npx firebase-tools deploy --only hosting --project gonnaerim`(매번 사용자 승인). 실제 휴대폰·iOS Safari·인스타그램 안 브라우저는 미검증.
- Play 신고 답변은 store/DATA_SAFETY.md, 스토어 문구는 store/LISTING.md. 정식 출시 조건은 테스터 12명 이상이 14일 연속 참여하는 것.
- 설치본 `dist/gonnaerim-0.7.1-personal.apk`, 제출본 `dist/gonnaerim-0.7.1-play.aab`(git 제외).
- 지난 진행 기록은 DEV_LOG.md "지난 진행".

**주의**: 심사용 유튜브 영상(일부 공개, 주소는 저장소에 적지 않음)은 다음 심사에도 쓰일 수 있으니 그대로 둔다.

## 사용자 결정/승인 대기
1. 업로드 키 파일은 백업함(2027-01-02, 사용자 확인). 비밀번호를 키와 다른 곳에 백업했는지는 미확인
2. 실시간 열차 정보(P2) 도입 여부 — 서울 열린데이터광장 키 발급 + 프록시(Cloudflare Workers) 필요
3. 사업 검증 도구(BUSINESS_KPI.md 4장): Analytics·AdMob 연동 승인, iOS 랜딩 공개

## 다음 작업(우선순위)
**▶ 지금: 실기기 확인과 테스터 모집 (2027-01-02)**
1. 사용자: FIELD_TEST.md "출시 전 마지막 확인"(0.7.1). 정확도 기록을 켜 두어야 실패해도 원인을 알 수 있다
2. 실패하면 `FIELD_FEEDBACK_2.md`로 정리 → 실패하는 테스트로 재현 → 수정 → versionCode 올려 다시 제출
3. 다음 버전 심사가 거절되면 메일 내용으로 원인 확인. 가능성이 있는 곳: 백그라운드 위치, 저절로 시작되는 포그라운드 서비스, 전체 화면 알림(대안은 RELEASE_CHECKLIST "정책")
4. 실기기 확인 뒤(심사는 통과): SIR 앱 테스터 품앗이(https://sir.kr/apps)에서 모집. 위치가 보이는 화면은 비밀글로 받는다
5. **2027-01-27까지**: 정확한 위치 선언(문구는 DATA_SAFETY.md 3장)
6. 정식 출시 뒤: `site/index.html`의 `class="soon"`을 지우고 배포, 30일 안에 Firestore `testers` 삭제(방침의 약속)

**나중에**
- AGP를 올릴 때 보안 제약(`libs.versions.toml`의 `fix…`, D-055)이 아직 필요한지 확인하고, 필요 없으면 지운다
- 안 쓰는 코드 정리: `TripSuggester`(앱에서 호출하지 않고 테스트에만 남음). `PrefsStore`의 저장한 길 함수는 쓰는 곳을 확인하고 지운다
- 실사용 결과로 추정 속도(D-022)와 알림 거리(D-023) 보정
- OSS 라이선스 화면(F#31)
- 데이터: 노선명 정리("인천국제공항철도"→"공항철도", "부산 동해선 광역전철"→"동해선"), 광주 2호선 개통 구간 확인
- P2: 버스 정류장 순서 데이터·실시간 열차 위치(키 필요, 승인 사항)

## 빠른 시작
```
bash scripts/dev.sh test        # 단위 테스트
bash scripts/dev.sh build       # 디버그 APK
bash scripts/dev.sh ci          # 테스트+lint+빌드(GitHub Actions와 동일)
bash scripts/dev.sh emu         # 에뮬레이터(pixel36)
bash scripts/dev.sh install && bash scripts/dev.sh run 강남
bash scripts/dev.sh sim "강남,역삼,선릉,삼성,종합운동장,잠실새내,잠실" 40 3 [끊김시작역:끊김끝역]
bash scripts/dev.sh sim "강남,역삼,선릉,@37.4992;127.0633" 20 3   # 좌표 지점(버스 구간) 포함
bash scripts/dev.sh release     # 서명된 AAB (keystore.properties가 없으면 미서명)
```
