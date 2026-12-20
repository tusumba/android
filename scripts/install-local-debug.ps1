$ErrorActionPreference = 'Stop'

$projectRoot = Split-Path -Parent $PSScriptRoot
$localProperties = Join-Path $projectRoot 'local.properties'
$sdkFromProject = $null
if (Test-Path -LiteralPath $localProperties) {
    $sdkSetting = Select-String -LiteralPath $localProperties -Pattern '^\s*sdk\.dir\s*=\s*(.+)$' |
        Select-Object -First 1
    if ($sdkSetting) {
        $sdkFromProject = $sdkSetting.Matches[0].Groups[1].Value.Trim().Replace('\:', ':').Replace('\\', '\')
    }
}

$sdkRoots = @($sdkFromProject, $env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
if ($env:LOCALAPPDATA) {
    $sdkRoots += Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}

$adb = $sdkRoots | Where-Object { $_ } | ForEach-Object {
    Join-Path $_ 'platform-tools\adb.exe'
} | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $adb) {
    $adb = (Get-Command adb.exe -CommandType Application -ErrorAction SilentlyContinue |
        Select-Object -First 1).Source
}
if (-not $adb) {
    throw 'adb.exe not found. Install Android SDK Platform-Tools or set ANDROID_HOME.'
}

Push-Location -LiteralPath $projectRoot
try {
    # Force Kotlin to recompile constants inlined from BuildConfig after switching gateways.
    $gradleArgs = @(
        '-Pkotlin.incremental=false'
        '-PapiBaseUrl=http://127.0.0.1:8080/'
        ':app:compileDebugKotlin'
        '--rerun'
        ':app:assembleDebug'
    )
    & '.\gradlew.bat' @gradleArgs
    if ($LASTEXITCODE -ne 0) {
        throw "Debug APK build failed (exit code $LASTEXITCODE)."
    }

    & $adb -d reverse tcp:8080 tcp:8080
    if ($LASTEXITCODE -ne 0) {
        throw 'USB port forwarding failed. Connect one Android phone and authorize USB debugging.'
    }

    & $adb -d install -r 'app\build\outputs\apk\debug\app-debug.apk'
    if ($LASTEXITCODE -ne 0) {
        throw "APK installation failed (exit code $LASTEXITCODE)."
    }

    & $adb -d shell am start -W -n com.example.tusumba/.MainActivity
    if ($LASTEXITCODE -ne 0) {
        throw "Tusumba launch failed (exit code $LASTEXITCODE)."
    }
} finally {
    Pop-Location
}
