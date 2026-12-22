# Applies a downloaded BaseCamp release (started by the app itself, "Update and restart"):
# waits for BaseCamp to exit, moves the install folder aside as a backup, copies the new version in, and starts it.
# If anything fails the backup is moved back, so the old version always comes back. Your data lives in
# %LOCALAPPDATA%\BaseCamp and is never touched.
param(
    [Parameter(Mandatory = $true)] [string] $Source,
    [Parameter(Mandatory = $true)] [string] $Target,
    [int] $WaitPid = 0
)
$ErrorActionPreference = 'Stop'
$logDir = Join-Path $env:LOCALAPPDATA 'BaseCamp'
New-Item -ItemType Directory -Force $logDir | Out-Null
$log = Join-Path $logDir 'install.log'
function Log($message) { "$(Get-Date -Format s)  [update] $message" | Add-Content -Path $log }

$Target = [IO.Path]::GetFullPath($Target).TrimEnd('\')
$Source = [IO.Path]::GetFullPath($Source).TrimEnd('\')
$exe = Join-Path $Target 'BaseCamp.exe'
$backup = $Target + '.old'
$moved = $false

# This helper starts in the app's own current folder, usually the install folder, and Windows does not let a folder be
# moved while any process is in it. (Set-Location alone does not change the process's folder.)
Set-Location -LiteralPath $env:TEMP
[Environment]::CurrentDirectory = $env:TEMP

# Only ever replace a folder named BaseCamp.
if ((Split-Path $Target -Leaf) -ne 'BaseCamp') { Log "Refusing to update '$Target': the folder must be named BaseCamp."; exit 2 }
if (-not (Test-Path (Join-Path $Source 'BaseCamp.exe'))) { Log "No BaseCamp.exe in $Source"; if (Test-Path $exe) { Start-Process $exe -WorkingDirectory $Target }; exit 2 }

try {
    if ($WaitPid -gt 0) {
        Log "Waiting for BaseCamp (process $WaitPid) to close"
        Wait-Process -Id $WaitPid -Timeout 60 -ErrorAction SilentlyContinue
    }
    for ($i = 0; $i -lt 30; $i++) {
        $running = @(Get-Process -Name BaseCamp -ErrorAction SilentlyContinue | Where-Object { $_.Path -and $_.Path.StartsWith($Target + '\', 'OrdinalIgnoreCase') })
        if ($running.Count -eq 0) { break }
        Start-Sleep -Milliseconds 500
    }

    # Move the old install aside (keeps it as the backup). Retries, since antivirus or Explorer can hold files briefly.
    if (Test-Path $backup) { Remove-Item $backup -Recurse -Force }
    for ($i = 0; $i -lt 10; $i++) {
        try { Move-Item -LiteralPath $Target -Destination $backup -ErrorAction Stop; $moved = $true; break }
        catch { Start-Sleep -Seconds 1 }
    }
    if (-not $moved) { throw "Could not move the old version aside (a file in $Target is in use)." }

    $code = 16
    for ($i = 0; $i -lt 3; $i++) {
        robocopy $Source $Target /E /R:3 /W:1 /NFL /NDL /NJH /NJS /NP | Out-Null
        $code = $LASTEXITCODE
        if ($code -lt 8) { break }
        Start-Sleep -Seconds 2
    }
    if ($code -ge 8) { throw "Copying the new version failed (robocopy code $code)." }
    if (-not (Test-Path $exe)) { throw 'The copied folder has no BaseCamp.exe.' }
    Log "Updated BaseCamp in $Target (previous version kept in $backup)"
    $stage = if ((Split-Path $Source -Leaf) -eq 'staging') { $Source } else { Split-Path $Source -Parent }
    if ((Split-Path $stage -Leaf) -eq 'staging') { Remove-Item $stage -Recurse -Force -ErrorAction SilentlyContinue }
} catch {
    Log "Failed: $_"
    if ($moved) {
        # Roll back: put the old version back exactly as it was.
        try {
            if (Test-Path $Target) { Remove-Item $Target -Recurse -Force }
            Move-Item -LiteralPath $backup -Destination $Target
            Log 'Rolled back to the previous version'
        } catch { Log "Rollback failed: $_" }
    }
}
if (Test-Path $exe) { Start-Process $exe -WorkingDirectory $Target }
