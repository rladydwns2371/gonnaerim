# kotlinx.serialization 규칙은 라이브러리에 포함되어 있다.
# @Serializable 도메인 모델은 JSON 저장/복원에 쓰이므로 이름을 유지한다.
-keep,includedescriptorclasses class com.gonnaerim.app.domain.**$$serializer { *; }
-keepclassmembers class com.gonnaerim.app.domain.** {
    *** Companion;
}
