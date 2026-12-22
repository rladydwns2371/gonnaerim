# 진행 상황

마지막 갱신: 2026-12-22

## 현재 상태
- MVP 기능(P0 15개 + P1 대부분) 구현, 단위 테스트 42개 통과, 에뮬레이터 시나리오 18개 수행(TEST_REPORT.md).
- 2026-12-22 추가: 지하철↔버스·도보 **이어 가기**(TripMode.MIXED, D-014), 이동 화면 **경로 약도** + **"지도 앱에서 보기"**(이동 화면·진행 알림·하차 알림, D-015).
- 릴리스 AAB 빌드 가능(미서명). 스토어 문서 초안 완료(docs/store/).
- 2026-12-22: GitHub public 저장소(rladydwns2371/gonnaerim) + Actions(Android CI·Secret Scan·CodeQL·Dependency Review·Dependabot, D-016). 로컬 `dev.sh ci` = CI와 같은 태스크.
- **실기기·실제 탑승 테스트는 아직 없음.** 출시 전 필수(FIELD_TEST.md).

## 사용자 결정/승인 대기
1. 업로드 키(keystore) 생성·보관 위치 — 분실 시 복구 불가
2. Play 개발자 계정($25)·개인정보처리방침 공개 URL(외부 공개)
3. 장소 검색어가 OS Geocoder(Google)로 전달되는 점을 그대로 둘지(데이터 보안 답변 영향)
4. 실시간 열차 정보(P2) 도입 여부 — 서울 열린데이터광장 키 발급 + 프록시(Cloudflare Workers) 필요

## 다음 작업(우선순위)
0. (저장소) Dependabot 첫 PR 4개(androidx·kotlin·AGP 9.0.1→9.5.3·기타) 검토 — 일부는 공개 전·gradlew 수정 전에 열려 CI·Dependency Review가 실패로 떠 있음. `@dependabot rebase` 후 CI green이면 머지(AGP는 에뮬레이터 확인 후)
1. 실제 탑승 테스트 결과 반영(추정 속도 상수 `30 + m/11`초 보정, 조기 알림 여유, 버스 구간 넘김 반경 150m·지하 진입 판정 500m)
2. 알림 "다시 알림(1역 뒤)" 액션(F#20), OSS 라이선스 화면(F#31)
3. 데이터: 노선명 정리("인천국제공항철도"→"공항철도", "부산 동해선 광역전철"→"동해선"), 광주 2호선 개통 구간 확인
4. 스토어 스크린샷 오버레이·그래픽 이미지, FGS 시연 영상
5. P2: 홈 위젯, App Shortcuts, Quick Settings 타일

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
