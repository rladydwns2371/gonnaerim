# 곧내림 Play 업로드 키 만들기. 비밀번호는 직접 입력하며 화면에 보이지 않는다.
#   powershell -ExecutionPolicy Bypass -File scripts\make_upload_key.ps1
# 키는 저장소 밖(~/gonnaerim-key)에, 서명 설정은 keystore.properties(git 무시)에 만든다.
param(
  [string]$KeyDir = (Join-Path $env:USERPROFILE 'gonnaerim-key'),
  [string]$PropsPath = (Join-Path (Split-Path $PSScriptRoot -Parent) 'keystore.properties')
)
$ErrorActionPreference = 'Stop'
$jks = Join-Path $KeyDir 'gonnaerim-upload.jks'
foreach ($f in $jks, $PropsPath) {
  if (Test-Path -LiteralPath $f) { Write-Host "이미 있어서 멈췄어요(덮어쓰지 않아요): $f"; exit 1 }
}
$jdk = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { Join-Path $env:LOCALAPPDATA 'Programs\jdk-17.0.20.101' }
$keytool = Join-Path $jdk 'bin\keytool.exe'
if (-not (Test-Path -LiteralPath $keytool)) { Write-Host "keytool을 찾지 못했어요: $keytool"; exit 1 }

function ConvertTo-Plain($s) { (New-Object System.Net.NetworkCredential('', $s)).Password }
while ($true) {
  $pw = ConvertTo-Plain (Read-Host '비밀번호 (영문+숫자 12자 이상, 입력해도 안 보여요)' -AsSecureString)
  if ($pw -cnotmatch '^[A-Za-z0-9]{12,}$') { Write-Host '영문과 숫자만으로 12자 이상 입력해 주세요.'; continue }
  if ($pw -cne (ConvertTo-Plain (Read-Host '한 번 더' -AsSecureString))) { Write-Host '서로 달라요. 다시 입력해 주세요.'; continue }
  break
}
New-Item -ItemType Directory -Force -Path $KeyDir | Out-Null
$env:GONNAERIM_KEY_PW = $pw
try {
  # 이름에는 개인정보를 넣지 않는다(인증서는 누구나 볼 수 있음)
  $ErrorActionPreference = 'Continue'
  & $keytool -genkeypair -storetype PKCS12 -keystore $jks -alias upload -keyalg RSA -keysize 4096 -validity 10950 -dname 'CN=Gonnaerim' '-storepass:env' GONNAERIM_KEY_PW
  if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $jks)) { Write-Host '키를 만들지 못했어요.'; exit 1 }
} finally { Remove-Item Env:GONNAERIM_KEY_PW }
$props = "storeFile=$($jks.Replace('\','/'))`nstorePassword=$pw`nkeyAlias=upload`nkeyPassword=$pw`n"
[IO.File]::WriteAllText($PropsPath, $props, (New-Object System.Text.UTF8Encoding($false)))
Write-Host "`n다 됐어요."
Write-Host "키 파일: $jks"
Write-Host '이 파일은 USB나 개인 클라우드에, 비밀번호는 비밀번호 관리 앱에 따로 백업해 주세요.'
