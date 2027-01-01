package com.gonnaerim.app

/**
 * 외부 연락 경로. 비어 있으면 설정 화면에 해당 줄을 숨긴다.
 * 값은 사용자가 정한다(공개 저장소라 누구나 볼 수 있다, docs/BUSINESS_KPI.md).
 */
object AppLinks {
    /** 의견 보내기 메일 주소(Play 개발자 연락처와 같은 주소 권장). */
    const val FEEDBACK_EMAIL = "gimyongjun796@gmail.com"
    const val HOMEPAGE_URL = "https://gonnaerim.web.app"
    /** 공개된 개인정보처리방침(site/privacy.html). Play Console에 내는 주소와 같아야 한다. */
    const val PRIVACY_URL = "$HOMEPAGE_URL/privacy.html"
    /** iOS 출시 알림 신청 페이지(docs/landing 공개 후 주소). */
    const val IOS_WAITLIST_URL = ""
}
