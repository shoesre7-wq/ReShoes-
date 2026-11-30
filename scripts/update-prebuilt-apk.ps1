param(
    [string]$SourceApk = ""
)

$ErrorActionPreference = "Stop"

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$ApkDir = Join-Path $RepoRoot "apk-distribution"
$ApkFilename = "app-debug.apk"
$ShaFilename = "app-debug.apk.sha256"
$DestApk = Join-Path $ApkDir $ApkFilename
$DestSha = Join-Path $ApkDir $ShaFilename

if ([string]::IsNullOrWhiteSpace($SourceApk)) {
    $DefaultGradleApk = Join-Path $RepoRoot "app\build\outputs\apk\debug\app-debug.apk"
    $FallbackApk = Join-Path $RepoRoot ".build-outputs\app-debug.apk"
    if (Test-Path -LiteralPath $DefaultGradleApk) {
        $SourceApk = $DefaultGradleApk
    } elseif (Test-Path -LiteralPath $FallbackApk) {
        $SourceApk = $FallbackApk
    } else {
        throw "Source APK not found. Build first ('gradle :app:assembleDebug') or pass -SourceApk <path>."
    }
}

if (-not (Test-Path -LiteralPath $SourceApk) -or (Get-Item -LiteralPath $SourceApk).Length -le 0) {
    throw "Source APK does not exist or is empty: $SourceApk"
}

function Test-ApkZipIntegrity {
    param([string]$Path)
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        if ($archive.Entries.Count -eq 0) {
            throw "APK ZIP archive contains no entries: $Path"
        }
        $hasManifest = $false
        foreach ($entry in $archive.Entries) {
            if ($entry.FullName -eq "AndroidManifest.xml") {
                $hasManifest = $true
            }
            $stream = $entry.Open()
            try {
                $buffer = New-Object byte[] 8192
                while ($stream.Read($buffer, 0, $buffer.Length) -gt 0) { }
            } finally {
                $stream.Dispose()
            }
        }
        if (-not $hasManifest) {
            throw "APK archive is missing AndroidManifest.xml: $Path"
        }
    } finally {
        $archive.Dispose()
    }
}

Write-Host "[1/4] Verifying source APK archive integrity: $SourceApk"
Test-ApkZipIntegrity -Path $SourceApk

if (-not (Test-Path -LiteralPath $ApkDir)) {
    New-Item -ItemType Directory -Path $ApkDir | Out-Null
}

$TmpApk = Join-Path $ApkDir ".$ApkFilename.tmp.$PID"
$TmpSha = Join-Path $ApkDir ".$ShaFilename.tmp.$PID"

try {
    Write-Host "[2/4] Copying APK and generating GNU SHA-256 checksum (UTF-8 no BOM, LF)..."
    Copy-Item -LiteralPath $SourceApk -Destination $TmpApk -Force
    $Hash = (Get-FileHash -LiteralPath $TmpApk -Algorithm SHA256).Hash.ToLowerInvariant()
    $Line = "$Hash  $ApkFilename`n"
    $Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($TmpSha, $Line, $Utf8NoBom)

    Write-Host "[3/4] Atomically promoting staged APK and checksum into $ApkDir..."
    Move-Item -LiteralPath $TmpApk -Destination $DestApk -Force
    Move-Item -LiteralPath $TmpSha -Destination $DestSha -Force

    Write-Host "[4/4] Running final verification (ZIP archive + SHA-256 parity)..."
    Test-ApkZipIntegrity -Path $DestApk
    $FinalHash = (Get-FileHash -LiteralPath $DestApk -Algorithm SHA256).Hash.ToLowerInvariant()
    $Recorded = ([System.IO.File]::ReadAllText($DestSha, $Utf8NoBom)).TrimEnd("`n")
    if ($Recorded -ne "$FinalHash  $ApkFilename") {
        throw "Final SHA-256 verification failed! Recorded='$Recorded', Expected='$FinalHash  $ApkFilename'"
    }

    $Bytes = (Get-Item -LiteralPath $DestApk).Length
    Write-Host "SUCCESS: Synced $DestApk ($Bytes bytes)"
    Write-Host "app-debug.apk: OK ($FinalHash)"
} finally {
    if (Test-Path -LiteralPath $TmpApk) { Remove-Item -LiteralPath $TmpApk -Force -ErrorAction SilentlyContinue }
    if (Test-Path -LiteralPath $TmpSha) { Remove-Item -LiteralPath $TmpSha -Force -ErrorAction SilentlyContinue }
}
