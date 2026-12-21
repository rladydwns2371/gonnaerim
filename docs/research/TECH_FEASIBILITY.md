# 기술 타당성 조사: 버스·지하철 탑승 추적과 하차·환승 알림 앱 (Android, 한국)

- 작성일: 2026-12-21 · 전제: 1인 개발, 무료 또는 저비용, MVP는 **백엔드 없음**
- 표기: ✅ 공식 문서에서 확인 · ⚠️ 미확인(2차 출처, 추정 또는 날짜가 지난 정보) · 💡 설계 제안
- 가격은 출처에 나온 숫자만 썼습니다. 출처가 없는 가격은 "미확인"으로 남겼습니다.

---

## 0. 결론 요약 (TL;DR)

| 항목 | 결정 |
|---|---|
| MVP 데이터 | **오프라인 번들**: 지하철 역 좌표·노선 순서(공공데이터, 이용 제한 없음) + 서울 버스 노선별 정류소 파일 → 기기에서 진행률 계산. **경로검색 API 없이 출발·도착 역/정류장을 사용자가 직접 고름** → 사용자 수와 관계없이 API 비용 0원 |
| 지도 | 없어도 MVP가 성립함. 필요하면 MapLibre Native + OpenFreeMap(키 없음, 무료) 또는 Google Maps SDK for Android(무제한 무료) |
| 2단계 | Cloudflare Workers 같은 얇은 프록시로 키를 숨김: 서울 실시간 열차 위치, Kakao 대중교통 경로 조회(일 1,000건 무료, 이후 건당 10원) |
| Android | `FOREGROUND_SERVICE_LOCATION` + 위치 FGS(앱이 화면에 보일 때 시작) + `ACCESS_FINE_LOCATION`(while-in-use). **`ACCESS_BACKGROUND_LOCATION` 불필요** |
| Live Update | Android 16(API 36)+ `ProgressStyle` + `setRequestPromotedOngoing` + `POST_PROMOTED_NOTIFICATIONS` → 상태바 칩에 "2역" 같은 짧은 텍스트 표시 가능. 35 이하에서는 일반 알림으로 대체됨 |
| target SDK | **36 필수**(신규 앱과 업데이트 모두 2026-08-31부터) |
| Play 출시 | 개인 계정은 **테스터 12명 이상이 14일 연속 참여한 비공개 테스트**를 마쳐야 프로덕션 신청 가능 |

---

## Part A. 한국 대중교통·지도 데이터와 API

### A1. ODsay LAB API
- 제공 기능 ✅: 대중교통 길찾기, 버스 노선·정류장 상세, 지하철 역 시간표·환승 정보, 반경 내 정류장 조회 등. 데이터는 전국 단위 ([lab.odsay.com](https://lab.odsay.com/))
- 요금 ✅ ([운영정책](https://lab.odsay.com/doc/totalPolicy)):
  - Basic(무료): **하루 30회**. 개인, 학생, 5인 이하 스타트업만 이용 가능
  - 후불 종량제(Flex): **호출 1건당 25원(VAT 별도)**, 하루 최대 100,000건
  - Standard: 하루 100,000건, 월 단위 계약. 단가는 공개되지 않음 ⚠️
- 키 ✅: 플랫폼별로 발급(URI, Server, Android, iOS). Android 키는 패키지명 1개에 묶임 ([가이드](https://lab.odsay.com/guide/guide)). 약관 6.3조는 키를 공개하지 말라고 요구함
- 캐싱 ✅: 약관 4.5.10조는 회사의 사전 동의 없이 결과 데이터를 "복제, 저장, 가공, 배포"하는 것을 제한 사유로 듦 → **결과를 캐시하거나 오프라인 DB로 쓰려면 별도 협의가 필요**
- 상업적 이용 ⚠️: 6.6조에 "비상업적 목적으로만"이라는 문구가 있지만 "유료 앱 서비스는 제한되지 않음"이라는 단서도 붙어 있어 서로 모순됨 → 출시 전에 ODsay에 확인 필요
- 출처 표기 ✅: 결과 화면에 "powered by www.ODsay.com"이나 로고를 표시해야 함. 앱 이름이나 아이콘에는 쓸 수 없음
- 평가: 무료 30회/일로는 실제 서비스가 불가능합니다. 건당 25원으로 비싸고 캐시도 막혀 있으므로 MVP에서는 쓰지 않는 것이 좋습니다.

### A2. 국토교통부 TAGO (공공데이터포털)
- 버스노선정보 ✅ ([15098529](https://www.data.go.kr/data/15098529/openapi.do)): 노선 정보, 노선번호 목록, **노선별 경유 정류소 목록(순서와 WGS84 좌표 포함)**, 도시코드 목록. 무료, 이용허락범위 "제한 없음"
- 버스위치정보 ✅ ([15098533](https://www.data.go.kr/data/15098533/openapi.do)): 노선별 버스 GPS 위치, 특정 정류소에 접근 중인 버스. 실시간, 무료, 제한 없음
- 정류소정보: 같은 TAGO 계열 서비스 ⚠️(상세 페이지는 직접 확인하지 못함)
- 커버리지 ⚠️: 전국을 도시코드 단위로 제공. **서울(그리고 경기 일부)이 포함되는지는 확인하지 못함**. 서울은 자체 API가 따로 있으므로 `getCtyCodeList` 응답으로 확인해야 함
- 트래픽 ⚠️: API마다 다름. 이용가이드 기준으로 개발계정은 하루 약 1,000건 수준, 운영계정은 활용사례를 등록하면 늘릴 수 있음(최대 하루 10만 건으로 안내됨) ([이용가이드](https://www.data.go.kr/ugs/selectPublicDataUseGuideView.do))
- 키 노출: serviceKey 하나를 모든 사용자가 같이 씀 → 앱에 넣으면 다른 사람이 키를 가져다 쓰거나 하루 한도를 다 써 버릴 위험이 있음. 프록시를 두는 편이 좋음
- 공공데이터포털 일반 ✅: 파일데이터는 **로그인 없이 다운로드 가능**(포털 안내 문구). 오픈 API는 회원가입과 활용신청이 필요. 한도를 넘으면 오류코드 22가 반환됨

### A3. 서울 열린데이터광장
- **지하철 실시간 열차 위치정보** ✅ ([OA-12601](https://data.seoul.go.kr/dataList/OA-12601/A/1/datasetView.do)): TOPIS 원천 데이터, 실시간(분 단위), 이용허락 "제한 없음", 과거 데이터는 제공하지 않음
  - 호출 형식(알려진 형식) ⚠️: `http://swopenapi.seoul.go.kr/api/subway/{KEY}/json/realtimePosition/0/100/{호선명}`. **호선 단위로 그 호선의 열차 전체를 반환**함
  - 응답 필드(알려진 필드) ⚠️: `trainNo`, `statnId/statnNm`(현재역), `statnTnm`(종착역), `updnLine`(상행·하행, 내선·외선), `trainSttus`(0 진입, 1 도착, 2 출발, 3 전역출발), `directAt`(급행), `recptnDt`
  - HTTPS 지원 여부 ⚠️: 이번 조사에서 HTTPS 접속은 타임아웃이 났음. HTTP만 된다면 Android에서 cleartext 예외 설정을 해야 함 → 프록시를 쓰는 또 하나의 이유
- 실시간 도착정보(realtimeStationArrival): 같은 키 체계를 씀. 일시 중단 공지가 있었던 적이 있음 ⚠️
- 실시간 지하철 인증키 ✅ ([이용안내](https://data.seoul.go.kr/together/guide/useGuide.do)): 일반 키와 따로 발급. **하루 1,000건 제한**, 한 번에 최대 1,000행. **활용사례(갤러리)에 등록하면 제한 없이 사용 가능**하다고 안내됨
- 서울 버스 API(ws.bus.go.kr 계열; 위치, 도착, 노선) ✅: 키는 공유자원포털(data.go.kr)에서 발급. 버스도착정보의 개발계정은 1,000건 ([15000314](https://www.data.go.kr/data/15000314/openapi.do))
  - ⚠️ **주의**: [OA-1095](https://data.seoul.go.kr/dataList/OA-1095/S/1/datasetView.do) 페이지에 "국가정보자원관리원 화재(25.9.26.)로 인해 신규 인증키 발급은 불가"라는 안내가 남아 있음. 발급이 재개됐는지는 확인하지 못함 → **새로 키를 받아야 하는 1인 개발자에게는 서울 버스 실시간 API가 막혀 있을 수 있음**
- **서울시 버스노선별 정류소 정보(파일)** ✅: 같은 OA-1095 페이지에서 csv/xlsx로 월별 스냅샷(2024~2026)을 받을 수 있음. 이용 제한 없음, 최종 갱신 2026-11-24. 좌표 열이 있는지는 컬럼정의 파일로 확인해야 함 ⚠️ → **오프라인 번들의 핵심 데이터**
- 서울시 역사마스터(좌표 포함) ⚠️: 다운로드하려면 보안각서와 담당자 승인이 필요하다는 안내가 있음 → 아래 전국 표준데이터를 쓰는 편이 쉬움

### A4. 전국도시철도역사정보표준데이터
- ✅ [data.go.kr/data/15013205](https://www.data.go.kr/data/15013205/standard.do): 제공 국가철도공단, XLSX, 연간 갱신(수정일 2026-11-20), **이용허락범위 "제한 없음", 무료**
- 항목(검색 결과 기준) ⚠️: 역번호, 역사명, 노선번호·노선명, 환승역 여부·환승 노선, **역 위도·경도**, 운영기관, 주소
- 로그인 ⚠️: 파일데이터는 일반적으로 로그인 없이 받을 수 있지만, 이 데이터는 "기관 자체에서 다운로드(제공 URL 기재)" 방식이라 외부 사이트로 연결될 수 있음. 직접 확인 필요
- 💡 **역 순서(노선 그래프)는 별도로 만들어야 함**: 역번호 순서만으로는 분기 노선(2호선 지선, 5호선 마천·하남 방면, 경의중앙선 등)을 표현할 수 없음 → 노선별 역 순서 JSON을 직접 만들고 OSM의 `route=subway` relation으로 교차 검증하는 방식 제안

### A5. 지도와 위치 검색 SDK·API

| 서비스 | 무료 한도 | 초과 단가 | 키·노출 | 비고 |
|---|---|---|---|---|
| **Kakao 지도 Android SDK** ✅ | 하루 300,000건 | 0.1원/건 | 네이티브 앱 키 + 패키지명·키해시 | [쿼터](https://developers.kakao.com/docs/ko/getting-started/quota) |
| Kakao 키워드 장소검색 / 주소↔좌표 ✅ | 하루 각 100,000건 | 2원 / 0.5원 | **REST 키**(제한 수단은 허용 IP뿐 → 앱에 넣으면 노출) | 위와 같음 |
| **Kakao 대중교통 경로 조회(2026-07-21 신규)** ✅ | 하루 1,000건 | **10원/건** | REST 키 | [공지](https://devtalk.kakao.com/t/api-notice-on-new-kakao-map-api-features-and-free-quota-policy/150222), [문서](https://developers.kakao.com/docs/ko/kakaomap/rest-api) |
| Kakao 공통 ✅ | **월 전체 3,000,000건**. 무료 쿼터는 계정당 처음 활성화한 앱 1개에만 적용 | — | — | 실시간 정보는 오픈 API로 제공하지 않음(운영진 답변 ⚠️) |
| Naver Maps (NCP) ⚠️ | 대표계정에 동적지도 월 6,000,000건 무료(상품 페이지 안내). Mobile Dynamic Map 무료 범위는 불명확 | 미확인 | Client ID | [가이드](https://guide.ncloud-docs.com/docs/maps-app) |
| TMAP 대중교통 API ⚠️ | 미확인 | 미확인(상품을 구매해야 appKey가 발급됨) | appKey | [이용절차](https://transit.tmapmobility.com/guide/procedure). 혼잡도, 칸별 하차비율 API도 있음 |
| **Google Maps SDK for Android** ✅ | **무제한 무료** | — | API 키 + SHA-1 제한 | [가격](https://developers.google.com/maps/billing-and-pricing/pricing) |
| Google Routes Compute Routes Essentials ✅ | 월 10,000건 | $5/1,000 | 서버 키 권장 | 한국 대중교통 커버리지는 ⚠️ 아래 참고 |
| Google Places Text Search Pro / Autocomplete ✅ | 월 5,000 / 월 10,000 | $32 / $2.83 (1,000건당) | — | Text Search IDs-only는 무료 |
| Google Geocoding ✅ | 월 10,000건 | $5/1,000 | — | — |

- Kakao 대중교통 경로 조회 응답 ✅: `routes[].steps[]`(BUS/SUBWAY/WALKING), 소요시간, 환승 횟수, 요금, `vehicles`(노선명), **`stops`(정류장·역 이름만 있고 좌표 없음)**, `path.points`(좌표 배열) → 정류장 순서는 이름으로 알 수 있고, 진행률은 경로 polyline으로 계산할 수 있음. 정류장 좌표는 오프라인 DB와 이름으로 맞춰야 함
- Google과 한국 ⚠️: 한국에서는 오래전부터 Google의 도보·자동차 길찾기가 제한되고 대중교통 위주로만 제공돼 왔음. 2026-02-27 정부가 1:5,000 지도 반출을 **조건부 허가**했고, 2026-11-13 조건 이행이 확인됨([보도](https://mobile.newsis.com/view/NISX20260227_0003529594)). Routes API의 한국 커버리지 표는 확인하지 못함([coverage](https://developers.google.com/maps/documentation/routes/coverage)) → 실제로 요청을 보내 테스트해야 함
- **OpenStreetMap**:
  - 타일 ✅⚠️: `tile.openstreetmap.org`는 고유한 User-Agent가 필요하고, **오프라인 사전 다운로드는 금지**됨. 대량 사용은 권장되지 않음([정책](https://operations.osmfoundation.org/policies/tiles/)). 상용 앱의 기본 타일로는 적합하지 않음
  - **OpenFreeMap** ✅: 키·가입·요청 한도가 없고 상업적 이용 가능. MapLibre Native에서 스타일 URL `https://tiles.openfreemap.org/styles/liberty`로 사용. 오프라인 다운로드는 3,000타일·50MB 이내, 동시 요청 4개 이하([quick start](https://openfreemap.org/quick_start/)). 서비스는 "있는 그대로" 제공됨 ⚠️
  - Overpass API ⚠️: 공개 서버는 하루 10,000쿼리·1GB 미만이 기준이고, 상용이라면 자체 호스팅을 권장함([wiki](https://wiki.openstreetmap.org/wiki/Overpass_API)) → **빌드할 때 한 번만 추출**하고, 앱 실행 중에는 호출하지 않음
  - ODbL 의무: "© OpenStreetMap contributors"를 표기해야 함. OSM에서 추출한 DB를 앱에 넣어 배포하면 파생 DB에 ODbL 공개 의무가 생길 수 있음 → **좌표 원본은 공공데이터(제한 없음)로 하고 OSM은 검증에만 쓰는 것을 권장**
- Android 내장 `Geocoder` ⚠️: 무료이고 키가 없음. `Geocoder.isPresent()`로 사용 가능 여부를 확인해야 하고, API 33+에서는 비동기 `GeocodeListener`를 씀([reference](https://developer.android.com/reference/android/location/Geocoder)). 내부적으로 Google 백엔드를 쓰며 쿼터와 SLA가 문서화돼 있지 않음. 한국어 POI("강남역 11번 출구") 검색 품질은 확인하지 못함 → **역·정류장 검색은 오프라인 DB의 이름 검색으로 처리**하고, Geocoder는 주소 보조용으로만 사용

### A6. 권장 데이터 전략

**MVP (백엔드 없음, 0원)** 💡
1. 앱에 SQLite나 Room으로 번들: 전국 도시철도 역(좌표, 환승) + 직접 만든 노선별 역 순서 그래프 + 역간 평균 소요시간 + 서울 버스 노선별 정류소(파일). 압축 크기는 미측정 ⚠️
2. 사용자 흐름: 노선·탑승역·하차역(또는 버스 노선과 정류장)을 선택 → 기기에서 경로와 환승 계산 → FGS로 GPS를 받아 경로 위에 투영하여 진행률 산출. 알림은 "N역/N정거장 전"과 거리 기준
3. 서울 외 버스: 노선 정류소 목록을 사용자가 처음 요청할 때 TAGO에서 받아 기기에 캐시(공공데이터는 제한 없음). 키가 노출되는 위험은 감수하거나 2단계로 미룸
4. 데이터 갱신: GitHub Releases나 정적 호스팅에 DB 파일을 올려 앱이 diff를 내려받게 함(서버 로직 없음, 정적 파일만)
5. 지도는 선택 사항: MapLibre + OpenFreeMap(키 없음) 또는 Google Maps SDK(무료)

**2단계 (얇은 프록시)** 💡
- Cloudflare Workers: Free는 하루 100,000요청. Paid는 **월 $5에 월 1,000만 요청 포함, 초과분은 100만 건당 $0.30** ✅ ([pricing](https://developers.cloudflare.com/workers/platform/pricing/))
- 프록시 역할: ① 서울 실시간 열차 위치를 **호선 단위로 15~30초 캐시**(원천 호출 수가 사용자 수와 무관하게 일정해지고 HTTPS 문제도 해결) ② Kakao 대중교통 경로·키워드 검색 키 숨김 ③ TAGO·서울 버스 키 숨김 ④ 사용자별 요청 제한

### A7. 월 비용 추정

**가정**: 사용자 = MAU, DAU 50%. 경로검색은 저장한 통근 경로를 재사용하므로 사용자당 **월 10회(낙관, A)** 또는 **월 44회(하루 2회 × 22일, 비관, B)**. 실시간 폴링은 30초 간격 × 탑승 30분 × 하루 2회 = DAU당 하루 120요청. 한 달은 30일로 계산. VAT와 환율은 제외.

| MAU | ① MVP 오프라인만 | ② + 프록시(Workers) 실시간 | ③ + Kakao 경로검색 (A) | ③ (B) | 참고: ODsay Flex (A) |
|---|---|---|---|---|---|
| 100 | 0원 | 6천 요청/일 → **$0** | 1천건/월 → **0원** | 4.4천 → 0원 | 약 2,500원 |
| 1,000 | 0원 | 6만/일 → **$0** (Free 범위 안) | 1만 → **0원** | 4.4만 → 1.4만건 초과 → **14만원** | 약 23만원 |
| 10,000 | 0원 | 60만/일 = 1,800만/월 → **약 $7.4** | 10만 → 7만건 초과 → **70만원** | 44만 → **410만원** | 약 248만원 |
| 100,000 | 0원 | 1.8억/월 → **약 $56** | 100만 → **970만원** | 440만 → **4,370만원** | 약 2,498만원 |

- 계산 근거: Kakao는 하루 1,000건(월 약 3만 건)을 빼고 남은 건수 × 10원. ODsay는 (월 호출 − 900) × 25원. Workers는 $5 + (월 요청 − 1,000만) × $0.30/100만
- 지도: Google Maps SDK는 0원. Kakao 지도 SDK는 하루 30만 건까지 무료지만 **월 전체 300만 건 공통 한도**가 있어, MAU 10만 명이 하루 2회 지도를 열면(월 600만) 초과 300만 × 0.1원 = **약 30만원**이 나옴 ⚠️(지도 로드를 어떻게 세는지는 확인하지 못함)
- 1회성 비용: Google Play 개발자 등록비 $25(Android Developer Console 안내 기준 ✅)
- 해석: **경로검색 API가 비용의 거의 전부를 차지**합니다. 저장 경로 재사용과 오프라인 경로 계산을 기본으로 하고, 경로검색은 "처음 설정할 때만" 쓰도록 설계해야 합니다.

---

## Part B. Android OS 제약 (developer.android.com)

### B1. 위치 포그라운드 서비스(FGS)
- ✅ [service-types](https://developer.android.com/develop/background-work/services/fgs/service-types): Android 14(API 34)+에서는 FGS 유형 선언이 필수
  - 매니페스트: `<service android:foregroundServiceType="location">` + `FOREGROUND_SERVICE` + **`FOREGROUND_SERVICE_LOCATION`**
  - `startForeground(id, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)`
  - 시작 전 조건: 위치 서비스가 켜져 있고 `ACCESS_COARSE_LOCATION` 또는 `ACCESS_FINE_LOCATION`이 허용돼 있어야 함(`PermissionChecker.checkSelfPermission` 권장)
- ✅ [restrictions-bg-start](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start): 위치는 while-in-use 권한이므로 "**앱에 보이는 Activity가 있을 때** `startForegroundService()`를 호출해야 함". 백그라운드에서 생성하면 `SecurityException`이 발생함(14+)
  - 예외: 알림이나 위젯과 상호작용해 시작한 경우 등. 이 경우 while-in-use 접근이 허용됨
- Android 15 ✅: `BOOT_COMPLETED`에서 일부 FGS 유형을 시작하지 못함. 위치는 원래 while-in-use 제약 때문에 부팅 직후 자동 시작이 불가 → "재부팅 후 자동 재개"는 하지 않는 것으로 설계. `SYSTEM_ALERT_WINDOW` 예외는 오버레이가 보이는 상태여야 함
- Android 16 ✅ ([behavior-changes-all](https://developer.android.com/about/versions/16/behavior-changes-all)): **FGS와 함께 실행되는 Job도 런타임 쿼터의 적용을 받음** → 추적 로직은 WorkManager가 아니라 FGS 안의 코루틴에서 직접 돌려야 함
- Android 17(API 37) ✅ ([behavior-changes-17](https://developer.android.com/about/versions/17/behavior-changes-17)): **백그라운드 오디오 강화**. API 37을 타깃으로 하면 백그라운드에서 소리를 내려면 FGS가 실행 중이어야 하고, 그 FGS가 while-in-use 권한을 가지고 있거나 앱이 정확한 알람 권한을 가지고 `USAGE_ALARM`을 써야 함 → **위치 FGS가 돌고 있으면 조건 충족**. 추적이 끝난 뒤 FGS를 멈추고 나서 알람을 울리면 안 됨
- Android 14부터 사용자가 FGS 알림을 스와이프로 지울 수 있음 ⚠️(서비스는 계속 실행됨) → `setDeleteIntent`로 감지해서 다시 표시

### B2. 위치 권한
- **`ACCESS_BACKGROUND_LOCATION`은 필요 없음** ✅ (검증 완료): 위치 FGS를 앱이 보이는 동안 시작하면, 이후 앱이 백그라운드로 가도 FGS가 실행되는 동안 while-in-use 권한으로 위치를 받을 수 있음. 백그라운드 권한은 "앱이 백그라운드에 있을 때 FGS를 **새로** 만드는" 경우에만 필요함(위 두 문서)
- 권장: `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION`을 함께 요청. 사용자가 대략적 위치만 허용하면 정확도가 떨어진 모드로 동작하도록 처리
- Fused Location: `Priority.PRIORITY_HIGH_ACCURACY`, 간격 2~5초. 남은 거리가 멀면 간격을 늘려 배터리 절약(💡 적응형)

### B3. 알림, 알람, 깨우기
- `POST_NOTIFICATIONS`(API 33+) 런타임 권한이 필요함. 거부되면 FGS는 돌아가지만 알림이 보이지 않음 → 추적을 시작하기 전에 반드시 요청
- **전체화면 인텐트** ✅ ([Play 도움말](https://support.google.com/googleplay/android-developer/answer/13392821)): API 34+를 타깃으로 하면 `USE_FULL_SCREEN_INTENT`는 **통화나 알람 기능이 있는 앱에만 기본 허용**되고, 나머지 앱은 사용자 허락이 필요함. Play Console에서 선언해야 함
  - 💡 이 앱은 "알람" 범주로 인정받기 어려울 수 있음 ⚠️ → `NotificationManager.canUseFullScreenIntent()`로 확인하고, 안 되면 `Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`로 안내. 기본 동작은 **IMPORTANCE_HIGH 헤드업 알림 + 알람 소리 + 진동**
- 정확한 알람은 **필요 없음** 💡: 트리거가 시간이 아니라 위치이고, FGS 안에서 계산함. Doze 중에도 FGS는 앱 대기 대상에서 빠짐 ✅ ([doze-standby](https://developer.android.com/training/monitoring-device-state/doze-standby))
- 화면이 꺼진 상태에서 울리게 하기 💡: 알림 채널 사운드에 `AudioAttributes.USAGE_ALARM`을 지정하거나 `MediaPlayer`/`Ringtone`(USAGE_ALARM)을 직접 재생 + `VibratorManager`의 `VibrationEffect` 패턴. 알람 스트림은 미디어 볼륨이 0이어도 울리고, 방해금지 모드에서도 "알람 허용"이 기본값인 경우가 많음 ⚠️(OEM마다 다름)
- 방해금지(DND) 우회: 채널의 `setBypassDnd(true)`는 사용자가 정책 접근(`ACCESS_NOTIFICATION_POLICY`)을 허락해야 하고 채널 설정도 사용자가 바꿀 수 있음 ⚠️ → 선택 기능으로만 제공

### B4. Android 16 Live Updates / ProgressStyle
- ✅ [live-update](https://developer.android.com/develop/ui/views/notifications/live-update), [progress-centric](https://developer.android.com/about/versions/16/features/progress-centric-notifications)
- API: **Android 16 (API 36)** 이상. `Notification.ProgressStyle`(segments, points, tracker icon, start/end icon)
- 승격(promoted) 조건:
  - Standard, BigText, Call, **ProgressStyle**, MetricStyle 중 하나
  - 매니페스트에 **`android.permission.POST_PROMOTED_NOTIFICATIONS`**(런타임 권한 아님)
  - `NotificationCompat.Builder#setRequestPromotedOngoing(true)` 또는 `EXTRA_REQUEST_PROMOTED_ONGOING`
  - `setOngoing(true)`, `contentTitle` 필수
  - custom RemoteViews 금지, 그룹 요약 금지, `setColorized(true)` 금지, 채널이 `IMPORTANCE_MIN`이면 안 됨
- 상태 확인: `NotificationManager.canPostPromotedNotifications()`(compat은 androidx.core 1.17.0+), `Notification.hasPromotableCharacteristics()`, `FLAG_PROMOTED_ONGOING`. 사용자가 끈 경우 `Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS`로 안내(`ActivityNotFoundException` 처리 필요)
- **상태바 칩**: 아이콘과 짧은 텍스트를 표시함. `setShortCriticalText("2역")` 또는 `setWhen` + chronometer 카운트다운("5min"). 칩 최대 너비는 96dp이고, **7자 미만이면 전체가 표시됨** → "3정거장", "2역", "환승" 같은 텍스트가 적합함
- 사용 기준: "진행 중, 사용자가 시작함, 시간에 민감함"이 핵심. 공식 예시에 내비게이션과 차량 호출 추적이 있으므로 **탑승 추적은 정책 취지에 맞음**. 사용자가 지운 알림은 다시 올리지 말 것(삭제 인텐트로 감지)
- NotificationCompat ✅ ([ProgressStyle compat](https://developer.android.com/reference/androidx/core/app/NotificationCompat.ProgressStyle)): `androidx.core:core:1.17.0`+. **API 36 미만에서는 기본 알림 스타일로 대체** → 35 이하에서는 `setProgress(max, cur, false)`와 "강남 → 역삼 (2역 남음)" 같은 텍스트로 직접 표현
- Samsung One UI ⚠️: One UI 8(Android 16)부터 Now Bar가 Live Updates를 통합했다는 보도가 있음([Android Authority](https://www.androidauthority.com/one-ui-8-live-updates-support-3573794)). 다만 초기에는 서드파티 앱 노출이 제한적이었고, One UI 8.5에서 "모든 앱의 라이브 알림" 설정이 생긴다는 내용은 사용자 주장 수준이며, One UI 9(Android 17)에서 지원 범위가 넓어진다는 보도도 있음([SamMobile](https://www.sammobile.com/news/now-bar-one-ui-9-support-three-more-types-third-party-apps/)) → **실제 갤럭시 기기에서 테스트해야 함**

### B5. 상태바 텍스트와 퍼센트
- 앱은 상태바에 임의의 텍스트를 쓸 수 없음. 알림의 small icon(흰색 실루엣)만 표시됨
- **동적 아이콘은 가능** 💡: `NotificationCompat.Builder.setSmallIcon(IconCompat.createWithBitmap(bitmap))`(플랫폼 `Icon`은 API 23+). 숫자 "3"이나 "75%"를 비트맵으로 그려 알림을 갱신할 때마다 바꿈. 알파 채널만 사용되고 크기가 매우 작으므로 1~2글자가 한계 ⚠️(OEM에 따라 단색 처리가 다름)
- Android 16+에서 승격된 알림이라면 **상태바 칩의 `setShortCriticalText`가 공식적인 텍스트 수단** → API 36+는 칩, 35 이하는 동적 small icon으로 처리

### B6. Doze, 대기 버킷, OEM 배터리 최적화
- FGS가 실행 중인 앱은 App Standby에서 idle로 분류되지 않음 ✅. Doze 중에는 네트워크, wakelock, Wi-Fi 스캔이 제한됨 ✅ → **위치 계산은 기기에서만 하고, 실시간 API는 보조 수단으로만 쓰도록** 설계
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` ✅: Play는 "앱의 핵심 기능이 손상되지 않는 한" 직접 면제 요청을 금지함. 허용 사례 표에는 안전, 작업 자동화, 메신저(FCM 불가) 등이 있음 → 💡 이 권한은 선언하지 말고, `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`(설정 화면으로 이동)로 안내
- Samsung("절전 예외 앱", "사용하지 않는 앱을 절전 상태로"), Xiaomi(자동 시작, 배터리 세이버 "제한 없음") 등은 제조사별 안내 화면을 만들어 대응 ⚠️ (참고: dontkillmyapp.com, 직접 확인하지 못함)
- 테스트: `adb shell dumpsys deviceidle force-idle`, `am set-standby-bucket`

### B7. 지하 구간 (지하철)
- 지하에서는 GPS를 쓸 수 없음. Fused Location은 Wi-Fi(역사와 열차 공공 Wi-Fi)나 기지국으로 대체되지만, **서울 지하철에서 정확도가 얼마나 나오는지에 대한 공개 수치는 찾지 못함** ⚠️. 학술 자료도 역사 내부 측위가 여전히 어렵다고 함([KoreaScience](https://koreascience.kr/article/JAKO201931663569043.pdf))
- 💡 하이브리드 추정(우선순위 순서):
  1. **시간 기반 추정**: 마지막으로 위치가 확정된 역 + 역간 평균 소요시간(번들 데이터) → 남은 역 수와 ETA 계산. 실패해도 동작하는 기본 방식
  2. **서울 실시간 열차 위치**(프록시): 사용자 방향과 시간대가 맞는 `trainNo` 후보를 추정해 `statnNm`과 `trainSttus`로 보정. 서울 지하철은 지하에서도 LTE/5G가 대체로 되지만 Doze 중 네트워크는 FGS 상태에 따라 달라짐 ⚠️
  3. **센서로 정차 감지**: 가속도계(`TYPE_LINEAR_ACCELERATION`)로 가속→정속→감속→정지 패턴을 세어 정차 횟수를 계산. 기압계는 장비가 있는 기기에서만 쓸 수 있고 지하철 정차 감지에 효과가 있는지 검증되지 않음 ⚠️. Activity Recognition(`ACTIVITY_RECOGNITION` 권한, IN_VEHICLE/STILL)으로 보조
  4. Wi-Fi/기지국 Fused 위치가 가까운 역과 맞으면 그 역으로 확정
- 경쟁 참고: 서울교통공사 '또타지하철'에 이미 하차 알림 기능이 있음([서울시 미디어허브](https://mediahub.seoul.go.kr/archives/2011633)) → 차별점은 버스와 지하철 통합, Live Update, 정확도

---

## Part C. Google Play 정책 (2026년 12월 기준)

| 항목 | 내용 |
|---|---|
| target API ✅ | 신규 앱과 업데이트 모두 **Android 16 (API 36)**, 2026-08-31부터. 연장은 2026-11-01까지였고 이미 지났음 ([도움말](https://support.google.com/googleplay/android-developer/answer/11926878)) |
| 위치 권한 ✅ | 앱이 열려 있고 보이는 동안의 접근 = 포그라운드(권장 방식). FGS는 **사용자가 앱 안에서 시작한 동작의 연장**이어야 하고 **목적을 마치면 즉시 종료**해야 함. FGS 위치 사용이 사실상 백그라운드 위치와 같다고 판단되면 백그라운드 요건이 적용됨 ([도움말](https://support.google.com/googleplay/android-developer/answer/9799150)) |
| 눈에 띄는 공개(prominent disclosure) | 백그라운드 위치를 요청할 때만 의무 ✅. 💡 그래도 권한 요청 전에 "앱을 닫아도 탑승 중에는 위치를 사용합니다"라는 안내 화면을 두는 것이 심사에 유리함 |
| FGS 선언 ✅ | Play Console → 앱 콘텐츠에서 유형별로 기능 설명, 지연·중단 시 영향, **기능을 보여 주는 영상 링크**, 사용 사례를 입력 ([도움말](https://support.google.com/googleplay/android-developer/answer/13392821)) |
| 전체화면 인텐트 ✅ | 사용한다면 선언 필수. 통화·알람 앱이 아니면 사용자 허락이 필요함 |
| Data safety ⚠️ | 위치를 기기 안에서만 처리하면 "수집"에 해당하지 않음. 하지만 경로검색이나 프록시에 좌표를 보내면 "정밀 위치 수집(앱 기능)"으로 신고해야 할 수 있음([도움말](https://support.google.com/googleplay/android-developer/answer/10787469), 이번에 세부 확인은 못 함). 💡 프록시에 좌표를 저장하지 않는 구조 권장 |
| 개인 개발자 계정 ✅ | 2023-11-13 이후에 만든 개인 계정은 **12명 이상의 테스터가 14일 연속 참여**한 비공개 테스트를 마쳐야 프로덕션 신청 가능. 신청할 때 테스트 모집 과정, 피드백, 변경 사항, 예상 설치 수 등을 답해야 함 ([도움말](https://support.google.com/googleplay/android-developer/answer/14151465)). 테스터가 중간에 빠지면 14일이 다시 시작된다는 사례가 있음 ⚠️ |
| 개발자 인증(사이드로딩) ✅ | 2026-09-30부터 인도네시아, 싱가포르, 태국(검색 결과에는 브라질도 포함 ⚠️)의 인증 기기에서 **미등록 개발자의 앱은 새로 설치할 수 없음**. 2027년에 전 세계로 확대 예정. Android Developer Console 계정은 $25. 제한 배포(학생·취미) 계정은 무료이고 최대 50대까지 배포 가능. 고급 사용자용 설치 경로와 ADB는 계속 쓸 수 있음 ([도움말](https://support.google.com/android-developer-console/answer/16561738)) → **한국은 2027년 확대 대상에 들어갈 가능성이 큼** ⚠️. APK를 직접 배포하더라도 등록이 필요해짐 |

---

## 권장 매니페스트와 의존성 (초안) 💡

```xml
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION"/>
<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
<uses-permission android:name="android.permission.POST_PROMOTED_NOTIFICATIONS"/>
<uses-permission android:name="android.permission.VIBRATE"/>
<uses-permission android:name="android.permission.INTERNET"/>
<!-- 선택: ACTIVITY_RECOGNITION (정차/탑승 감지), USE_FULL_SCREEN_INTENT (선언·심사 필요) -->
<!-- 선언하지 않음: ACCESS_BACKGROUND_LOCATION, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, SCHEDULE_EXACT_ALARM -->
<service android:name=".TripTrackingService" android:exported="false"
         android:foregroundServiceType="location"/>
```
- `compileSdk/targetSdk = 36`(37도 검토. 37로 올리면 백그라운드 오디오 규칙을 확인해야 함), `minSdk = 26` 정도 ⚠️(사용자 분포 미조사)
- `androidx.core:core-ktx >= 1.17.0`(ProgressStyle compat, `setRequestPromotedOngoing`, `setShortCriticalText`), `play-services-location`(Fused), 지도는 선택(`org.maplibre.gl:android-sdk` 또는 `play-services-maps`)

## 남은 검증 항목 (⚠️ 모음)
1. TAGO 도시코드에 서울과 경기가 포함되는지(`getCtyCodeList` 호출) / 각 API의 개발계정 트래픽 수치
2. 서울 버스 API 신규 키 발급이 재개됐는지 / swopenapi HTTPS 지원 여부 / realtimePosition의 현재 필드
3. 서울 버스노선별 정류소 CSV에 좌표 열이 있는지 / 전국 도시철도 표준데이터 다운로드 경로
4. ODsay 상업적 이용 조항 해석(약관 6.6조)
5. Kakao: REST 키를 앱에 넣는 것이 약관상 허용되는지, 결과 캐싱 조건, 지도 SDK 과금을 무엇 기준으로 세는지
6. Google Routes TRANSIT의 한국 커버리지(실제 요청으로 테스트)
7. One UI 8.x/9에서 서드파티 ProgressStyle 알림이 Now Bar와 상태바 칩에 실제로 표시되는지(갤럭시 실기기)
8. 서울 지하철 안에서 Fused 위치 정확도(실측), 가속도 기반 정차 감지 정확도(실측)
