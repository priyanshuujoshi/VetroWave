param(
    [switch]$Release
)

$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $RepoRoot

$AndroidHome = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$NdkRoot = Join-Path $AndroidHome "ndk\27.3.13750724"
$ToolchainBin = Join-Path $NdkRoot "toolchains\llvm\prebuilt\windows-x86_64\bin"

if (-not (Test-Path $ToolchainBin)) {
    throw "Android NDK toolchain not found at $ToolchainBin"
}

$env:PATH = "$ToolchainBin;$env:USERPROFILE\.cargo\bin;$env:PATH"

$Targets = @(
    @{
        Triple = "aarch64-linux-android"
        Abi = "arm64-v8a"
        Cc = Join-Path $ToolchainBin "aarch64-linux-android26-clang.cmd"
        CargoLinkerEnv = "CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"
        CcEnv = "CC_aarch64_linux_android"
        ArEnv = "AR_aarch64_linux_android"
    },
    @{
        Triple = "armv7-linux-androideabi"
        Abi = "armeabi-v7a"
        Cc = Join-Path $ToolchainBin "armv7a-linux-androideabi26-clang.cmd"
        CargoLinkerEnv = "CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER"
        CcEnv = "CC_armv7_linux_androideabi"
        ArEnv = "AR_armv7_linux_androideabi"
    }
)

$ArExe = Join-Path $ToolchainBin "llvm-ar.exe"
$StripExe = Join-Path $ToolchainBin "llvm-strip.exe"
$ProfileDir = if ($Release) { "release" } else { "debug" }

foreach ($t in $Targets) {
    [Environment]::SetEnvironmentVariable($t.CargoLinkerEnv, $t.Cc, "Process")
    [Environment]::SetEnvironmentVariable($t.CcEnv, $t.Cc, "Process")
    [Environment]::SetEnvironmentVariable($t.ArEnv, $ArExe, "Process")

    Write-Host "==> Building ytm_android_jni for $($t.Triple) ($($t.Abi)) [$ProfileDir]"
    $CargoArgs = @("build", "--offline", "-p", "ytm_android_jni", "--target", $t.Triple)
    if ($Release) {
        $CargoArgs += "--release"
    }
    & cargo @CargoArgs
    if ($LASTEXITCODE -ne 0) {
        throw "cargo build failed for $($t.Triple)"
    }

    $SoSrc = Join-Path $RepoRoot "target\$($t.Triple)\$ProfileDir\libytm_android_jni.so"
    $JniOutDir = Join-Path $RepoRoot "android\app\src\main\jniLibs\$($t.Abi)"
    New-Item -ItemType Directory -Force -Path $JniOutDir | Out-Null
    $SoDst = Join-Path $JniOutDir "libytm_android_jni.so"
    Copy-Item -Force $SoSrc $SoDst
    if ($Release -and (Test-Path $StripExe)) {
        & $StripExe --strip-unneeded $SoDst
    }
    $SizeMb = [math]::Round((Get-Item $SoDst).Length / 1MB, 2)
    Write-Host "    Copied $SoDst ($SizeMb MB)"
}
