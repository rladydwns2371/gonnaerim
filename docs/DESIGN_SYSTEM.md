# 디자인 시스템

**UI를 고치거나 화면을 새로 만들기 전에 이 문서를 먼저 읽는다.** 색·글자·모양의 값은 `ui/theme/Theme.kt`, 도형의 원본은 `scripts/brand_assets.py`에 있다. 전후 비교: [60_brand_before_after.png](screenshots/60_brand_before_after.png), 상태별: [61_brand_states.png](screenshots/61_brand_states.png).

## 브랜드: Urban Transit Signal
곧내림은 지도도 비서도 아니다. **내 자리로 옮겨 온 역 안내판**이다. 사용자가 이동 상황을 계속 확인하지 않아도 되게 한다.

지키는 가치: 신뢰, 정확함, 편안함, 바로 읽힘, 매일 쓰는 도구, 분명한 상태 전달.

그래픽 언어는 세 가지뿐이다.
1. **안내판**: 화면 위 끝까지 채운 색 면. 지금 상태 한 가지만 말한다.
2. **노선**: 선과 점. 안내판 아래의 띠, 세로 노선도, 홈의 이음표, 마크의 ㅗ가 모두 같은 그림이다.
3. **신호**: 안내판의 색이 네이비 → 노랑 → 빨강으로 바뀐다.

판단 기준: 서서 한 손으로, 흔들리는 차 안에서, 1초 안에.

## 신호 3단계
| 단계 | 언제 | 안내판 | 가장 크게 |
|---|---|---|---|
| 평상시 | 홈, 이동 중, 도착 | 네이비 `brand` | 남은 역·거리 |
| 준비 | 다음 역이거나 가까워짐 | 신호 노랑 `prepare` (위쪽만) | 내릴 역 이름 + 할 일 |
| 지금 | 알람이 울림 | 신호 빨강 `urgent` (화면 전체) | 역 이름(앱에서 가장 큰 글자) + 밀어서 끄기 |

- **빨강은 알람 화면(과 그 알림)에만 쓴다.** 버튼, 강조, "내려요" 표시, 삭제에 쓰지 않는다. 평소에 안 보이던 색이라야 졸다 깨도 알아챈다.
- 네이비와 빨강은 라이트·다크에서 같은 색이다. 신호는 밤에도 같아야 한다. 노랑만 다크에서 한 단계 낮춘다(눈부심).
- 탔는지 확인되지 않았으면 한 역 거리여도 준비로 넘어가지 않는다. 추정 중이면 "약", "아마"와 "시간으로 추정 중"을 함께 쓴다.

## 색 토큰 (`MaterialTheme.colors`)
| 토큰 | 라이트 | 다크 | 쓰는 곳 |
|---|---|---|---|
| brand / onBrand / onBrandMuted | #17283F / #FFFFFF / #B9C6D6 | 같음 | 안내판과 그 위 글자 |
| onBrandSuccess / onBrandEstimated | #6FDCAE / #FFC52E | 같음 | 안내판 위 위치 상태 |
| primaryAction / onPrimaryAction | #25476B / #FFFFFF | #3B6896 / #FFFFFF | 맨 아래 버튼 |
| actionText | #25476B | #A3C4EA | 글자·선으로만 된 행동("갈아타는 곳 추가"), 버스·도보 점선 |
| secondaryAction | #666A73 | #A9ADB6 | 복제, 바꾸기 |
| selection / onSelection | #25476B / #FFFFFF | #3B6896 / #FFFFFF | 요일, 지하철로·버스로, 스위치 |
| background / surface | #FFFFFF / #F2F4F7 | #101317 / #1E232B | 바탕 / 선택 막대·검색창 |
| text / muted | #15171C / #666A73 | #F0F2F5 / #A9ADB6 | 본문 / 보조 |
| border / fieldBorder / focus | #E0E4E9 / #8C95A3 / #25476B | #2C323B / #6B7483 / #A3C4EA | 구분선·지나온 노선 / 입력 테두리 / 커서 |
| success / estimated | #12805A / #9A6200 | #4CC28F / #F0B43C | 확인됨 / 추정·확인 필요 |
| prepare / onPrepare | #FFC52E / #15171C | #F0B429 / #15171C | 준비 단계 안내판 |
| urgent / onUrgent | #C22408 / #FFFFFF | 같음 | 알람 화면 |
| error | #B3123F | #FF8FA3 | 삭제, 지우기 |
| disabled / onDisabled | #E6E9EE / #5F646E | #262C35 / #A0A6B0 | 못 누르는 버튼(이유가 적히므로 읽혀야 한다) |

규칙
- **뜻으로 고른다.** 맞는 토큰이 없으면 색이 아니라 뜻부터 정하고 토큰을 추가한다. 화면 코드에 색 값이나 `colorScheme`을 직접 쓰지 않는다(`colorScheme`은 Material 부품에 같은 색을 전달하는 용도).
- 노선색은 데이터(OSM)에서 오며 브랜드 색과 섞지 않는다. 노선색은 **안내판 밖**, 바탕 위에만 그린다: 1호선 남색은 네이비 위에서 묻힌다. 노선색 위 글자는 `onLine(color)`.
- 버스·도보 구간은 번호를 모르므로 노선색 대신 `actionText` 점선. 시스템 알림 속에서는 바탕을 고를 수 없어 `Brand.Steel`.
- 대비와 "빨강은 하나"는 `ColorTokensTest`가 지킨다(글자 4.5:1, 준비 7:1, 알람 5.5:1, 입력 테두리 3:1 이상).

## 타이포그래피
시스템 서체만 쓴다(글꼴 파일 없음). 굵기는 역 이름 ExtraBold, 제목·숫자 Bold, 버튼·이름표 SemiBold, 나머지 보통.

| 스타일 | 크기 | 쓰는 곳 |
|---|---|---|
| displayMedium | 92sp, 단위는 36sp | 남은 역·거리. `BigNumber`가 숫자만 키우고 "약", "역", "km"는 작게 |
| displayLarge | 64sp | 역 이름. 다섯 글자가 넘으면 0.7배. 알람 화면에서 세 글자까지는 1.35배 |
| displaySmall | 32sp | 홈의 한 문장, 알람의 할 일 |
| headlineSmall / titleLarge | 24 / 20sp | 목록의 역 이름, "잠실까지" / 화면 제목, 다음 역 |
| titleMedium / labelLarge | 17 / 16sp | 버튼, 설정 항목 / 글자 버튼 |
| bodyLarge·Medium·Small | 16·15·13sp | 설명, 도착 시각, 보조 |

한 화면에 가장 큰 글자는 하나. 줄바꿈은 어절 단위(Android 13+).

## 모양과 간격
- 모서리 4/6/8/12dp. 안내판처럼 각을 살린다. 동그라미는 노선의 점, 요일, 알람 손잡이에만.
- **입력하는 자리는 테두리, 고르는 자리는 채움.** 정보는 상자에 담지 않고 여백과 가는 선으로 나눈다. 그림자·그라데이션 없음.
- 좌우 20dp. 주요 행동은 맨 아래 버튼 하나(60dp 이상), 밀어서 끄기 96dp, 터치 영역 48dp 이상. 글자 버튼도 왼쪽 줄을 맞춘다.

## 화면별 주인공
| 화면 | 안내판 | 아래 버튼 | 뒤로 물린 것 |
|---|---|---|---|
| 홈 | 워드마크, "오늘 2번 울려요" | 알림 추가 | 알림 목록, 복제, 설정 |
| 알림 편집 | 없음(입력 화면) | 저장(빠진 것이 있으면 그 말) | 삭제(`error`), 바꾸기 |
| 이동 중 | **다음에 내리거나 갈아탈 곳까지** 남은 역·거리, 노선 띠 | 없음 | 도착 시각, 위치 상태, 세로 노선도 |
| 알람 | 화면 전체가 빨강, 역 이름 | 밀어서 끄기 | "아직이에요", 볼륨 안내 |
| 도착 | 역 이름 + "도착했어요" | 이동 마치기 | - |
| 검색·지도·설정 | 없음 | 지도만 "여기서 울림" | 지도 자체의 색은 바꾸지 않는다 |

문구는 `TripFormat.hero/headline`이 정하고 화면과 알림이 함께 쓴다. 톤은 짧은 해요체, 전문 용어 금지(GPS → "위치").

## 컴포넌트
- `Board` + `boardColors(prepare)`: 안내판. 상태 표시줄 뒤까지 채우고, 시계 아이콘 색은 `AppRoot`가 맞춘다. 새 화면에 안내판을 쓰면 거기에도 추가한다.
- `BigNumber`, `RouteProgressBar`(노선 띠), `ConfidenceLabel`(채운 점 = 확인됨, 빈 점 = 추정).
- `Modifier.track` + `TrackLine`: 세로 노선도. `VehicleBadge`: 지금 위치(테두리만 = 추정). `VehicleTrack`(가로)과 `MiniMap`은 버스로만 가는 이동에서.
- `RouteLink`(홈): 울릴 곳 사이 이음표. 화면 읽기 기능은 "→"로 읽는다.
- `PrimaryButton`, `Segmented`, `AppSwitch`, `LineMark`, `SectionLabel`, `Tip`.

## 마크와 워드마크
- 마크는 글자 **"곧"**. ㅗ의 가로선이 노선, 점이 내 위치다. 앱 아이콘에서는 점만 신호 노랑, 단색 아이콘(테마·상태 표시줄)에서는 모두 한 색.
- 워드마크 "곧내림"은 같은 24칸 격자에 곧은 획으로 직접 그렸다. **네이비 위에서만** 쓴다(흰 글자 + 노란 점). 앱에서는 홈 한 곳.
- 앱 벡터와 스토어 이미지(`docs/store/icon_512.png`, `feature_1024x500.png`)는 `python scripts/brand_assets.py`가 함께 만든다. XML을 손으로 고치지 않는다.
- 지도 핀, 종, 시계, 열차 그림으로 바꾸지 않는다(F-006, F-027). 기능 아이콘은 글자보다 빠를 때만, 24dp 단색.

## 시스템 알림
- 아이콘 색: 평상시·미리 알림은 네이비, 내릴 때 알림만 빨강.
- 제목: "{환승역} 환승까지 N역 · 다음 {역}" 또는 "{목적지}까지 N역 · 다음 {역}". 상태 표시줄 칩은 7자 이하.

## 접근성
- 색만으로 알리지 않는다: 위치 상태는 색 + 글자 + 점 모양, 단계는 색 + 문구, 노선은 색 + 이름.
- 글자 200%, 360×640dp에서 잘리지 않게 한다. 확인한 화면은 TEST_REPORT.

## 하지 않는 것
- 베이지·살구 바탕, 오렌지·코랄 강조, 그라데이션, 그림자, 둥근 카드 나열, 뜻 없는 배지·아이콘·설명문
- 알람이 아닌 곳의 빨강, 준비가 아닌 곳의 노란 면
- 한 화면에 채운 버튼 둘 이상, Material 기본 색을 그대로 쓰는 새 부품

## 참고한 것과 가져온 원리
- [NYCTA Graphics Standards Manual](https://standardsmanual.com/products/nyctacompactedition)(Vignelli·Noorda): 서체 하나, 적은 색, 조립식 판 → 안내판과 노선 띠 구조
- [TfL design language basics](https://blog.tfl.gov.uk/2022/03/02/design-language-basics/): 글자색을 짙은 남색 계열 하나로 제한 → 글자를 강조색으로 물들이지 않음
- [서울 지하철 노선도 개편](https://mediahub.seoul.go.kr/archives/2014134): 노선색은 이용자가 이미 아는 언어 → 노선색을 브랜드 색으로 덮지 않음
- [Citymapper 화면 비평](https://ixd.prattsi.org/2026/02/design-critique-citymapper-ios-app/): 필요한 순간에 필요한 정보만 → 단계마다 주인공 하나
- [카카오맵 승하차 알림](https://www.i-boss.co.kr/ab-2877-2871): "정류장 N개 남았습니다" → 남은 수가 첫 정보
- [Android 알림 디자인](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications): 작은 아이콘은 단색
- 토스, 네이버 지도, Transit은 공개 자료에서 화면 규칙을 확인하지 못해 근거로 쓰지 않았다.
