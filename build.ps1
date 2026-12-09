<#
.SYNOPSIS
  Build, test or install the app with this machine's Java quirks handled.

.EXAMPLE
  .\build.ps1                 # run unit tests and build the debug APK
  .\build.ps1 install         # build and install on the USB-connected phone
  .\build.ps1 test            # unit tests only
  .\build.ps1 :app:lintDebug  # any other Gradle task(s)

.NOTES
  Works around two things seen on the dev PC:
  1. ~/.gradle/gradle.properties may pin org.gradle.java.home to an old JDK (11);
     AGP 9 needs JDK 17+, so we pass a newer JDK explicitly.
  2. Java 16+ on Windows can fail with "Unable to establish loopback connection"
     when the temp folder path contains a space; we point its socket temp dir at
     a git-ignored folder inside the project instead.
#>
param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Tasks)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

function Get-JavaMajor([string]$javaHome) {
    $release = Join-Path $javaHome 'release'
    if (-not (Test-Path $release)) { return 0 }
    $line = Select-String -Path $release -Pattern '^JAVA_VERSION="(\d+)' | Select-Object -First 1
    if ($line) { return [int]$line.Matches[0].Groups[1].Value } else { return 0 }
}

# --- Pick a JDK (17+). Prefer Android Studio's bundled JBR, then JAVA_HOME, then installed JDKs.
$candidates = @()
foreach ($p in @("$env:ProgramFiles\Android\Android Studio\jbr", "$env:LOCALAPPDATA\Programs\Android Studio\jbr", 'D:\Android\Android Studio\jbr')) { $candidates += $p }
if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
foreach ($dir in @("$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Java", "$env:ProgramFiles\Eclipse Adoptium")) {
    if (Test-Path $dir) { Get-ChildItem $dir -Directory -Filter 'jdk*' | Sort-Object Name -Descending | ForEach-Object { $candidates += $_.FullName } }
}
$javaHome = $candidates | Where-Object { (Test-Path "$_\bin\java.exe") -and (Get-JavaMajor $_) -ge 17 } | Select-Object -First 1
if (-not $javaHome) { throw 'No JDK 17+ found. Install Android Studio or a JDK 21, or set JAVA_HOME.' }
# A trailing backslash would escape the closing quote when passed to gradlew.bat.
$javaHome = $javaHome.TrimEnd('\')
$env:JAVA_HOME = $javaHome

# --- Unix-domain socket temp dir without spaces (see note 2).
$ux = Join-Path $root '.gradle\ux'
if ($ux -notmatch ' ') {
    New-Item -ItemType Directory -Force $ux | Out-Null
    $env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$($ux -replace '\\','/')"
}

# --- Android SDK location.
if (-not $env:ANDROID_HOME) {
    foreach ($p in @('D:\Android\Sdk', "$env:LOCALAPPDATA\Android\Sdk")) { if (Test-Path $p) { $env:ANDROID_HOME = $p; break } }
}
if (-not $env:ANDROID_HOME) { throw 'Android SDK not found. Set ANDROID_HOME.' }

# --- Tasks.
switch -Regex ($Tasks -join ' ') {
    '^$'        { $Tasks = @(':app:testDebugUnitTest', ':app:assembleDebug') }
    '^test$'    { $Tasks = @(':app:testDebugUnitTest') }
    '^install$' { $Tasks = @(':app:installDebug') }
}

Write-Host "JDK: $javaHome"
Write-Host "SDK: $env:ANDROID_HOME"
& "$root\gradlew.bat" "-Dorg.gradle.java.home=$javaHome" --console=plain @Tasks
$code = $LASTEXITCODE
if ($code -eq 0 -and ($Tasks -contains ':app:assembleDebug')) {
    Write-Host "`nAPK: $root\app\build\outputs\apk\debug\app-debug.apk"
}
exit $code
