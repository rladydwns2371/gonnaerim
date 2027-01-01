#!/usr/bin/env bash
# 곧내림 개발 명령 모음 (Windows Git Bash 기준)
# 프로젝트 경로에 한글이 있어 AGP가 빌드를 거부하므로 가상 드라이브(subst, 보통 G:)로 빌드한다. (docs/FEEDBACK.md F-001)
#   scripts/dev.sh test | build | lint | ci | release | release-smoke | install | run [검색어] | tap "텍스트" | shot 이름 | sim "역1,역2,..." [m/s] [초] [끊김시작:끊김끝] | emu
set -euo pipefail
export MSYS_NO_PATHCONV=1
PROJ_WIN="$(cd "$(dirname "$0")/.." && pwd -W)"
export JAVA_HOME="${JAVA_HOME:-C:/Users/USER/AppData/Local/Programs/jdk-17.0.20.101}"
SDK="${ANDROID_SDK_ROOT:-C:/Users/USER/Android/Sdk}"
export ANDROID_HOME="$SDK"
ADB="$SDK/platform-tools/adb.exe"
DRIVE=""

# 이 폴더에 연결된 드라이브를 찾고, 없으면 빈 드라이브를 새로 연결한다.
# 워크트리마다 드라이브가 달라야 한다: 글자만 보고 G:를 쓰면 다른 폴더의 코드가 빌드된다(F-033).
ensure_drive() {
  local want="${PROJ_WIN//\//\\}" d
  # subst 출력은 코드페이지(CP949)라 한글 경로와 글자로 비교하지 않고, 같은 파일인지로 확인한다
  for d in G H I J K L M; do
    [ "/${d,,}/scripts/dev.sh" -ef "$PROJ_WIN/scripts/dev.sh" ] && DRIVE="$d:" && return
  done
  for d in G H I J K L M; do
    [ -e "/${d,,}/" ] && continue
    # cmd.exe 를 거치면 따옴표가 \" 로 넘어가 경로가 깨진다 → subst.exe 직접 호출
    subst.exe "$d:" "$want" && DRIVE="$d:" && return
  done
  echo "빈 드라이브 글자가 없어요(G~M)" >&2; exit 1
}
gradle() { ensure_drive; (cd "/$(echo "${DRIVE%:}" | tr A-Z a-z)/" && env -u MSYS_NO_PATHCONV ./gradlew -q "$@"); }

case "${1:-help}" in
  test)    gradle :app:testDebugUnitTest && echo "unit tests OK" ;;
  build)   gradle :app:assembleDebug && echo "APK: app/build/outputs/apk/debug/app-debug.apk" ;;
  lint)    gradle :app:lintDebug && echo "lint OK (report: app/build/reports/lint-results-debug.html)" ;;
  ci)      gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug && echo "ci OK (GitHub Actions android-ci 와 같은 태스크)" ;;
  release) gradle :app:bundleRelease && echo "AAB: app/build/outputs/bundle/release/app-release.aab" ;;
  release-smoke) # R8 결과 확인용: 릴리스 APK를 로컬 디버그 키로 서명해 설치(업로드용 아님)
           gradle :app:assembleRelease
           BT=$(ls -d "$SDK"/build-tools/* | tail -1)
           APK="$PROJ_WIN/app/build/outputs/apk/release/app-release-unsigned.apk" # 업로드 키를 만든 뒤에는 이름이 app-release.apk
           [ -f "$PROJ_WIN/keystore.properties" ] && APK="$PROJ_WIN/app/build/outputs/apk/release/app-release.apk"
           "$BT/apksigner.bat" sign --ks "$USERPROFILE/.android/debug.keystore" --ks-pass pass:android --key-pass pass:android \
             --out "$PROJ_WIN/app/build/release-smoke.apk" "$APK"
           "$ADB" install -r "$PROJ_WIN/app/build/release-smoke.apk" ;;
  install) gradle :app:assembleDebug # 빌드 없이 설치하면 옛 앱을 시험하게 된다(F-038)
           "$ADB" install -r "$PROJ_WIN/app/build/outputs/apk/debug/app-debug.apk" ;;
  run)     if [ -n "${2:-}" ]; then "$ADB" shell am start -n com.gonnaerim.app/.MainActivity -e q "$2"; else "$ADB" shell am start -n com.gonnaerim.app/.MainActivity; fi ;;
  tap)     c=$("$ADB" shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; "$ADB" shell cat /sdcard/u.xml | python -I -X utf8 "$PROJ_WIN/scripts/emu/ui_find.py" "$2" ${3:-})
           [ -n "$c" ] && "$ADB" shell input tap $c && echo "tapped $2" || { echo "NOT FOUND: $2"; exit 1; } ;;
  shot)    mkdir -p "$PROJ_WIN/docs/screenshots"; "$ADB" exec-out screencap -p > "$PROJ_WIN/docs/screenshots/$2.png"; echo "docs/screenshots/$2.png" ;;
  sim)     python -I -X utf8 "$PROJ_WIN/scripts/emu/sim_route.py" "$PROJ_WIN/app/src/main/assets/subway.json" "$2" "${3:-40}" "${4:-3}" ${5:-} ;;
  emu)     ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-C:/Users/USER/Android/avd}" "$SDK/emulator/emulator.exe" -avd "${2:-pixel36}" -no-snapshot-save -no-audio -gpu swiftshader_indirect -no-boot-anim & ;;
  *)       sed -n '2,6p' "$0" ;;
esac
