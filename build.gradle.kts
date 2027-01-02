// 빌드 도구(AGP)가 끌어오는 옛 라이브러리를 보안 수정판 이상으로 올린다. AGP가 따라오면 지운다(D-055)
buildscript {
  dependencies {
    constraints {
      listOf(
        libs.fix.bcpkix, libs.fix.bcprov, libs.fix.bcutil, libs.fix.commons.lang3,
        libs.fix.guava, libs.fix.httpclient, libs.fix.jdom2, libs.fix.jose4j,
      ).forEach { add("classpath", it) }
    }
  }
}

plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.kotlin.serialization) apply false
}
