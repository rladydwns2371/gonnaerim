# 진행 상황

마지막 갱신: 2027-01-01

## 현재 상태
- **0.7.1(versionCode 12)이 비공개 테스트 심사 중**(2027-01-01 제출, 대한민국, 구글 그룹 테스터). 결과는 사용자 메일로 온다.
- **실기기 미검증**: 소리·진동, 저절로 켜기, 버스·환승은 0.7.1로 아직 확인하지 않았다. 에뮬레이터에서는 출발 감지부터 밀어서 끄기까지 통과(TEST_REPORT).
- 앱: 매일 알림을 정하면(지도 하나로 고르기, D-053) 출발할 때 저절로 켜지고(D-037), 내리기 전에 밀어서 끄는 알람 화면이 뜬다(D-043·D-048). 첫 저장 뒤 준비 화면에서 권한을 켠다(D-052). 단위 테스트 146개.
- 홈페이지 https://gonnaerim.web.app 공개(`site/`, 방침은 `/privacy.html`). 출시 전이라 메일 신청 폼이 보이고, 신청은 Firestore `testers`(서울)에 쌓인다. 배포: `npx firebase-tools deploy --only hosting --project gonnaerim`(매번 사용자 승인). 실제 휴대폰·iOS Safari·인스타그램 안 브라우저는 미검증.
- Play 신고 답변은 store/DATA_SAFETY.md, 스토어 문구는 store/LISTING.md. 정식 출시 조건은 테스터 12명 이상이 14일 연속 참여하는 것.
- 설치본 `dist/gonnaerim-0.7.1-personal.apk`, 제출본 `dist/gonnaerim-0.7.1-play.aab`(git 제외).
- 지난 진행 기록은 DEV_LOG.md "지난 진행".

**심사 중 주의**: 공개된 개인정보처리방침과 심사용 유튜브 영상(일부 공개, 주소는 저장소에 적지 않음)은 그대로 둔다. Play Console의 "변경사항 삭제"를 누르지 않는다.

## 사용자 결정/승인 대기
1. 업로드 키를 저장소 밖에 백업(했는지 미확인). 다음 업데이트도 같은 키로 서명해야 한다
2. 나이 기준 맞추기: 방침은 "만 14세 미만을 대상으로 하지 않습니다", Play 타겟은 만 13세 이상. 어느 쪽으로 맞출지 정하고, 심사가 끝난 뒤 고친다
3. 실시간 열차 정보(P2) 도입 여부 — 서울 열린데이터광장 키 발급 + 프록시(Cloudflare Workers) 필요
4. 사업 검증 도구(BUSINESS_KPI.md 4장): Analytics·AdMob 연동 승인, iOS 랜딩 공개

## 다음 작업(우선순위)
**▶ 지금: 심사 결과와 실기기 확인 대기 (2027-01-01)**
1. 사용자: FIELD_TEST.md "출시 전 마지막 확인"(0.7.1). 정확도 기록을 켜 두어야 실패해도 원인을 알 수 있다
2. 실패하면 `FIELD_FEEDBACK_2.md`로 정리 → 실패하는 테스트로 재현 → 수정 → versionCode 올려 다시 제출
3. 심사가 거절되면 메일 내용으로 원인 확인. 가능성이 있는 곳: 백그라운드 위치, 저절로 시작되는 포그라운드 서비스, 전체 화면 알림(대안은 RELEASE_CHECKLIST "정책")
4. 심사 통과 + 실기기 확인 뒤: SIR 앱 테스터 품앗이(https://sir.kr/apps)에서 모집. 위치가 보이는 화면은 비밀글로 받는다
5. **2027-01-27까지**: 정확한 위치 선언(문구는 DATA_SAFETY.md 3장)
6. 정식 출시 뒤: `site/index.html`의 `class="soon"`을 지우고 배포, 30일 안에 Firestore `testers` 삭제(방침의 약속)

**나중에**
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
