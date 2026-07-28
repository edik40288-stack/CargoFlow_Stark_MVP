param(
    [ValidateSet("all","backend","build","install","diagnose","stop","reset")]
    [string]$Mode = "all"
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
Set-StrictMode -Version 2.0

$Root = Split-Path -Parent $PSScriptRoot
$JavaHome = "C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot"
$AndroidSdk = "C:\Users\edik4\Android\Sdk"
$PythonCandidates = @(
    "C:\Users\edik4\AppData\Local\Programs\Python\Python312\python.exe",
    "C:\Windows\py.exe",
    "python.exe"
)
$JavaExe = Join-Path $JavaHome "bin\java.exe"
$AdbExe = Join-Path $AndroidSdk "platform-tools\adb.exe"
$BackendDir = Join-Path $Root "backend"
$VenvDir = Join-Path $BackendDir ".venv"
$VenvPython = Join-Path $VenvDir "Scripts\python.exe"
$BackendPidFile = Join-Path $BackendDir "backend.pid"
$BackendOutLog = Join-Path $BackendDir "backend.stdout.log"
$BackendErrLog = Join-Path $BackendDir "backend.stderr.log"
$RequirementsFile = Join-Path $BackendDir "requirements.txt"
$RequirementsStamp = Join-Path $VenvDir ".requirements.sha256"
$GradleVersion = "8.9"
$ToolsDir = Join-Path $Root ".tools"
$GradleDir = Join-Path $ToolsDir "gradle-$GradleVersion"
$GradleZip = Join-Path $ToolsDir "gradle-$GradleVersion-bin.zip"
$GradleLauncher = Join-Path $GradleDir "lib\gradle-launcher-$GradleVersion.jar"

function Step([string]$Text) { Write-Host "`n>> $Text" -ForegroundColor Cyan }
function Ok([string]$Text) { Write-Host "[OK] $Text" -ForegroundColor Green }
function Info([string]$Text) { Write-Host "[INFO] $Text" -ForegroundColor DarkCyan }
function Fail([string]$Text) { throw $Text }

function Assert-LastExit([string]$Action) {
    if ($LASTEXITCODE -ne 0) { Fail "$Action failed with exit code $LASTEXITCODE" }
}

function Invoke-Native([string]$FilePath, [string[]]$ArgumentList, [string]$Action, [string]$WorkingDirectory = "") {
    $previousErrorActionPreference = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        if ($WorkingDirectory) { Push-Location $WorkingDirectory }
        try {
            & $FilePath @ArgumentList
            $nativeExitCode = $LASTEXITCODE
        } finally {
            if ($WorkingDirectory) { Pop-Location }
        }
    } finally {
        $ErrorActionPreference = $previousErrorActionPreference
    }
    if ($nativeExitCode -ne 0) { Fail "$Action failed with exit code $nativeExitCode" }
}

function Get-PythonExe {
    foreach ($candidate in $PythonCandidates) {
        if ($candidate -eq "python.exe") {
            $cmd = Get-Command python.exe -ErrorAction SilentlyContinue
            if ($cmd) { return $cmd.Source }
        } elseif (Test-Path $candidate) {
            if ($candidate.EndsWith("py.exe")) {
                & $candidate -3.12 -c "import sys; print(sys.executable)" *> $null
                if ($LASTEXITCODE -eq 0) { return $candidate }
            } else {
                return $candidate
            }
        }
    }
    Fail "Python 3.12 not found. Expected: C:\Users\edik4\AppData\Local\Programs\Python\Python312\python.exe"
}

function Invoke-Python([string]$PythonExe, [string[]]$PythonArguments, [string]$WorkingDirectory = $BackendDir) {
    if ($PythonExe.EndsWith("py.exe")) {
        $allArguments = @("-3.12") + $PythonArguments
        Invoke-Native $PythonExe $allArguments "Python command" $WorkingDirectory
    } else {
        Invoke-Native $PythonExe $PythonArguments "Python command" $WorkingDirectory
    }
}

function Test-Venv {
    if (!(Test-Path $VenvPython)) { return $false }
    & $VenvPython -c "import sys; assert sys.version_info[:2] == (3, 12); print(sys.executable)" *> $null
    return ($LASTEXITCODE -eq 0)
}

function Get-FileSha256([string]$Path) {
    return (Get-FileHash -Algorithm SHA256 -Path $Path).Hash.ToLowerInvariant()
}

function Ensure-Environment {
    Step "Checking verified environment"
    if (!(Test-Path $JavaExe)) { Fail "JDK 17 not found: $JavaExe" }
    if (!(Test-Path $AdbExe)) { Fail "ADB not found: $AdbExe" }
    if (!(Test-Path (Join-Path $AndroidSdk "platforms\android-35\android.jar"))) { Fail "Android platform 35 is missing" }
    if (!(Test-Path (Join-Path $AndroidSdk "build-tools\35.0.0\aapt2.exe"))) { Fail "Android Build Tools 35.0.0 are missing" }

    $env:JAVA_HOME = $JavaHome
    $env:ANDROID_HOME = $AndroidSdk
    $env:ANDROID_SDK_ROOT = $AndroidSdk
    "sdk.dir=C\:\\Users\\edik4\\Android\\Sdk" | Set-Content (Join-Path $Root "local.properties") -Encoding ASCII

    Info "Java executable: $JavaExe"
    Ok "Java 17 + Android SDK 35"
}

function Ensure-BackendDependencies {
    Step "Preparing backend"
    $systemPython = Get-PythonExe
    Info "System Python: $systemPython"

    if (!(Test-Venv)) {
        if (Test-Path $VenvDir) {
            Info "Removing incomplete virtual environment"
            Remove-Item $VenvDir -Recurse -Force
        }
        Info "Creating Python 3.12 virtual environment"
        Invoke-Python $systemPython @("-m", "venv", $VenvDir) $BackendDir
    }

    if (!(Test-Venv)) { Fail "Virtual environment was created but is not usable: $VenvPython" }
    Ok "Python virtual environment"

    $wantedHash = Get-FileSha256 $RequirementsFile
    $installedHash = if (Test-Path $RequirementsStamp) { (Get-Content $RequirementsStamp -Raw).Trim() } else { "" }

    if ($wantedHash -ne $installedHash) {
        Info "Installing backend dependencies (live output)"
        Invoke-Native $VenvPython @("-m","pip","install","--disable-pip-version-check","--no-input","--retries","3","--timeout","60","-r",$RequirementsFile) "Backend dependency installation" $BackendDir
        $wantedHash | Set-Content $RequirementsStamp -Encoding ASCII
    } else {
        Info "Backend dependencies are already current"
    }

    Invoke-Native $VenvPython @("-c","import fastapi, uvicorn, pydantic, dotenv; import app; print('BACKEND_IMPORT_OK')") "Backend import self-test" $BackendDir
    Invoke-Native $VenvPython @("-m","py_compile","app.py") "Backend syntax test" $BackendDir
    Ok "Backend dependencies and import self-test"
}

function Stop-Backend {
    if (Test-Path $BackendPidFile) {
        $backendProcessIdText = (Get-Content $BackendPidFile -Raw).Trim()
        if ($backendProcessIdText -match '^\d+$') {
            Stop-Process -Id ([int]$backendProcessIdText) -Force -ErrorAction SilentlyContinue
        }
        Remove-Item $BackendPidFile -Force -ErrorAction SilentlyContinue
    }
}

function Show-BackendLogs {
    if (Test-Path $BackendOutLog) {
        Write-Host "`n--- backend.stdout.log ---" -ForegroundColor Yellow
        Get-Content $BackendOutLog -Tail 80
    }
    if (Test-Path $BackendErrLog) {
        Write-Host "`n--- backend.stderr.log ---" -ForegroundColor Yellow
        Get-Content $BackendErrLog -Tail 80
    }
}

function Test-BackendHealth {
    try {
        $health = Invoke-RestMethod -Uri "http://127.0.0.1:8000/health" -TimeoutSec 2
        return ($health.ok -eq $true)
    } catch { return $false }
}

function Start-Backend {
    Ensure-BackendDependencies

    if (Test-BackendHealth) {
        Ok "Backend already running on http://127.0.0.1:8000"
        return
    }

    Stop-Backend
    Remove-Item $BackendOutLog, $BackendErrLog -Force -ErrorAction SilentlyContinue
    Step "Starting shared backend"

    $backendArguments = @("-m", "uvicorn", "app:app", "--host", "127.0.0.1", "--port", "8000", "--log-level", "info")
    $process = Start-Process -FilePath $VenvPython -ArgumentList $backendArguments -WorkingDirectory $BackendDir -WindowStyle Hidden -RedirectStandardOutput $BackendOutLog -RedirectStandardError $BackendErrLog -PassThru
    $process.Id | Set-Content $BackendPidFile -Encoding ASCII
    Info "Backend process ID: $($process.Id)"

    for ($attempt = 1; $attempt -le 40; $attempt++) {
        Start-Sleep -Milliseconds 500
        if ($process.HasExited) {
            Show-BackendLogs
            Fail "Backend process exited early with code $($process.ExitCode)"
        }
        if (Test-BackendHealth) {
            Ok "Backend + SQLite ready: http://127.0.0.1:8000"
            Info "Swagger: http://127.0.0.1:8000/docs"
            return
        }
        if (($attempt % 5) -eq 0) { Info "Waiting for backend health check... $($attempt / 2) s" }
    }

    Show-BackendLogs
    Fail "Backend did not become healthy within 20 seconds"
}

function Ensure-Gradle {
    if (Test-Path $GradleLauncher) { Ok "Gradle $GradleVersion cached"; return }
    Step "Preparing Gradle $GradleVersion"
    New-Item -ItemType Directory -Force -Path $ToolsDir | Out-Null
    Remove-Item $GradleZip -Force -ErrorAction SilentlyContinue
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $url = "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip"
    Info "Downloading $url"
    try {
        Invoke-WebRequest -Uri $url -OutFile $GradleZip -UseBasicParsing
    } catch {
        $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
        if (!$curl) { throw }
        Invoke-Native $curl.Source @("-L","--fail","--retry","3","--connect-timeout","30","-o",$GradleZip,$url) "Gradle download"
    }
    if (!(Test-Path $GradleZip) -or (Get-Item $GradleZip).Length -lt 1000000) { Fail "Gradle archive download is incomplete" }
    Remove-Item $GradleDir -Recurse -Force -ErrorAction SilentlyContinue
    Expand-Archive -Path $GradleZip -DestinationPath $ToolsDir -Force
    if (!(Test-Path $GradleLauncher)) { Fail "Gradle launcher missing after extraction: $GradleLauncher" }
    Ok "Gradle $GradleVersion ready"
}

function Ensure-Phone {
    Step "Checking Android phone and USB tunnel"
    Invoke-Native $AdbExe @("start-server") "ADB server"
    $deviceOutput = (& $AdbExe devices 2>&1 | Out-String)
    Write-Host $deviceOutput.TrimEnd()
    if ($deviceOutput -notmatch "(?m)^\S+\s+device\s*$") {
        if ($deviceOutput -match "unauthorized") { Fail "Phone is unauthorized. Unlock it and approve USB debugging" }
        Fail "No authorized Android phone found"
    }
    Invoke-Native $AdbExe @("reverse","tcp:8000","tcp:8000") "ADB reverse"
    Ok "Phone connected; backend tunnel tcp:8000 configured"
}

function Build-Apps {
    Ensure-Environment
    Ensure-Gradle
    Step "Building Client and Driver APK"
    Invoke-Native $JavaExe @("-cp",$GradleLauncher,"org.gradle.launcher.GradleMain","--no-daemon","--console=plain","--stacktrace","--warning-mode=all",":clientApp:assembleDebug",":driverApp:assembleDebug") "Gradle Android build" $Root

    $clientApk = Join-Path $Root "clientApp\build\outputs\apk\debug\clientApp-debug.apk"
    $driverApk = Join-Path $Root "driverApp\build\outputs\apk\debug\driverApp-debug.apk"
    if (!(Test-Path $clientApk)) { Fail "Client APK not found: $clientApk" }
    if (!(Test-Path $driverApk)) { Fail "Driver APK not found: $driverApk" }
    Ok "Client APK: $clientApk"
    Ok "Driver APK: $driverApk"
    return @($clientApk, $driverApk)
}

function Install-Apps {
    Start-Backend
    Ensure-Phone
    $apks = Build-Apps
    Step "Installing both Android applications"
    Invoke-Native $AdbExe @("install","-r","-d",$apks[0]) "Client APK installation"
    Invoke-Native $AdbExe @("install","-r","-d",$apks[1]) "Driver APK installation"
    Invoke-Native $AdbExe @("shell","am","force-stop","com.cargoflow.client") "Client force-stop"
    Invoke-Native $AdbExe @("shell","monkey","-p","com.cargoflow.client","-c","android.intent.category.LAUNCHER","1") "Client application launch"
    Ok "CargoFlow Client and CargoFlow Driver installed"
}

Ensure-Environment
switch ($Mode) {
    "all"      { Install-Apps }
    "backend"  { Start-Backend }
    "build"    { [void](Build-Apps) }
    "install"  { Install-Apps }
    "diagnose" { Ensure-BackendDependencies; Ensure-Gradle; Ensure-Phone; Ok "All diagnostics passed" }
    "stop"     { Stop-Backend; Ok "Backend stopped" }
    "reset"    {
        Stop-Backend
        $dbPath = Join-Path $BackendDir "data\cargoflow.db"
        Remove-Item $dbPath, "$dbPath-shm", "$dbPath-wal" -Force -ErrorAction SilentlyContinue
        Ok "Database reset"
    }
}
