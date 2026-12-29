param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$GradleArgs
)

$ErrorActionPreference = 'Stop'

# Auto-detect JAVA_HOME if not already set
if (-not $env:JAVA_HOME -or -not (Test-Path $env:JAVA_HOME)) {
    $jdkCandidates = Get-ChildItem (Join-Path $env:USERPROFILE '.jdks') -Directory -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -match 'jbr-21|temurin-21|corretto-21|21' } |
        Sort-Object Name -Descending
    if ($jdkCandidates) {
        $env:JAVA_HOME = $jdkCandidates[0].FullName
    } elseif (Test-Path 'C:\Program Files\Android\Android Studio\jbr') {
        $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
    }
}

# Auto-detect ANDROID_HOME if not already set
if (-not $env:ANDROID_HOME -or -not (Test-Path $env:ANDROID_HOME)) {
    $defaultSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if (Test-Path $defaultSdk) {
        $env:ANDROID_HOME = $defaultSdk
    }
}
if ($env:ANDROID_HOME) {
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
}
if ($env:JAVA_HOME) {
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
}

$projectDir = Split-Path -Parent $MyInvocation.MyCommand.Path

# Locate gradle executable (wrapper -> cached Gradle dist -> PATH)
$gradleExe = $null
$localWrapper = Join-Path $projectDir 'gradlew.bat'
if (Test-Path $localWrapper) {
    $gradleExe = $localWrapper
} else {
    $distRoot = Join-Path $env:USERPROFILE '.gradle\wrapper\dists'
    if (Test-Path $distRoot) {
        $found = Get-ChildItem $distRoot -Filter 'gradle.bat' -Recurse -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending |
            Select-Object -First 1
        if ($found) { $gradleExe = $found.FullName }
    }
}
if (-not $gradleExe) {
    $cmd = Get-Command gradle -ErrorAction SilentlyContinue
    if ($cmd) { $gradleExe = $cmd.Source }
}
if (-not $gradleExe) {
    throw 'Không tìm thấy gradle.bat hoặc lệnh gradle. Vui lòng cài Gradle 8.x/9.x hoặc thêm gradlew.bat.'
}

$tasks = @()
$hasTask = $false
if ($GradleArgs) {
    foreach ($arg in $GradleArgs) {
        if (-not $arg.StartsWith('-')) {
            $hasTask = $true
            break
        }
    }
}

if (-not $hasTask) {
    $tasks += 'assembleDebug'
}
if ($GradleArgs) {
    $tasks += $GradleArgs
}

Push-Location $projectDir
try {
    & $gradleExe @tasks
    $exitCode = $LASTEXITCODE
} finally {
    Pop-Location
}

exit $exitCode
