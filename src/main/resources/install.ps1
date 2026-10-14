# Installs or updates BaseCamp for the current user, no admin rights needed: copies the built app folder to
# %LOCALAPPDATA%\Programs\BaseCamp and adds a Start menu shortcut (and a desktop shortcut the first time).
#
# First install: install.cmd in the project folder runs this.
# Updates: the app runs it itself ("Update BaseCamp" in Settings) with -WaitPid and -Launch, so the app can close,
# be replaced, and come back on its own. Your data lives in %LOCALAPPDATA%\BaseCamp and is never touched.
param(
    [Parameter(Mandatory = $true)] [string] $Source,
    [string] $Target = (Join-Path $env:LOCALAPPDATA 'Programs\BaseCamp'),
    [int] $WaitPid = 0,
    [switch] $Launch,
    [switch] $Uninstall,
    [switch] $NoShortcuts
)
$ErrorActionPreference = 'Stop'
$logDir = Join-Path $env:LOCALAPPDATA 'BaseCamp'
# Earlier versions were called ToDoDesk. Move their data (settings, pairing code, history) over before anything creates
# the new folder; the app does the same on its first start in case this step could not.
$oldData = Join-Path $env:LOCALAPPDATA 'ToDoDesk'
if (-not $Uninstall -and -not (Test-Path $logDir) -and (Test-Path $oldData)) { Move-Item $oldData $logDir -ErrorAction SilentlyContinue }
New-Item -ItemType Directory -Force $logDir | Out-Null
$log = Join-Path $logDir 'install.log'
function Log($message) { "$(Get-Date -Format s)  $message" | Add-Content -Path $log }

$Target = [IO.Path]::GetFullPath($Target)
$exe = Join-Path $Target 'BaseCamp.exe'
$startMenu = Join-Path ([Environment]::GetFolderPath('Programs')) 'BaseCamp.lnk'
$desktop = Join-Path ([Environment]::GetFolderPath('Desktop')) 'BaseCamp.lnk'

# The folder is mirrored (files not in the new build are deleted), so only ever touch a folder named BaseCamp.
if ((Split-Path $Target -Leaf) -ne 'BaseCamp') { throw "Refusing to install into '$Target': the folder must be named BaseCamp." }

try {
    if ($WaitPid -gt 0) {
        Log "Waiting for BaseCamp (process $WaitPid) to close"
        Wait-Process -Id $WaitPid -Timeout 60 -ErrorAction SilentlyContinue
    }
    # The launcher and its Java process both run from the target; wait until nothing there is running.
    for ($i = 0; $i -lt 30; $i++) {
        $running = @(Get-Process -Name BaseCamp -ErrorAction SilentlyContinue | Where-Object { $_.Path -and $_.Path.StartsWith($Target.TrimEnd('\') + '\', 'OrdinalIgnoreCase') })
        if ($running.Count -eq 0) { break }
        Start-Sleep -Milliseconds 500
    }

    if ($Uninstall) {
        Remove-Item $startMenu, $desktop -ErrorAction SilentlyContinue
        if (Test-Path $Target) { Remove-Item $Target -Recurse -Force }
        Log "Uninstalled from $Target (data in $logDir kept)"
        return
    }

    $Source = [IO.Path]::GetFullPath($Source)
    if (-not (Test-Path (Join-Path $Source 'BaseCamp.exe'))) { throw "No BaseCamp.exe in $Source. Build it first (gradlew createDistributable)." }
    $first = -not (Test-Path $exe)

    $code = 16
    for ($i = 0; $i -lt 5; $i++) {
        robocopy $Source $Target /MIR /R:3 /W:1 /NFL /NDL /NJH /NJS /NP | Out-Null
        $code = $LASTEXITCODE
        if ($code -lt 8) { break }
        Start-Sleep -Seconds 2
    }
    if ($code -ge 8) { throw "Copying the new version failed (robocopy code $code)." }

    $shell = New-Object -ComObject WScript.Shell
    $links = @($startMenu)
    if ($first) { $links += $desktop }
    if ($NoShortcuts) { $links = @() }
    foreach ($path in $links) {
        $link = $shell.CreateShortcut($path)
        $link.TargetPath = $exe
        $link.WorkingDirectory = $Target
        $link.IconLocation = "$exe,0"
        $link.Description = 'BaseCamp - Projects Dashboard'
        $link.Save()
    }
    # Earlier versions were installed as ToDoDesk: remove that copy and its shortcuts, which this one replaces.
    if (-not $NoShortcuts) {
        $oldDir = Join-Path $env:LOCALAPPDATA 'Programs\ToDoDesk'
        Remove-Item (Join-Path ([Environment]::GetFolderPath('Programs')) 'ToDoDesk.lnk'), (Join-Path ([Environment]::GetFolderPath('Desktop')) 'ToDoDesk.lnk') -ErrorAction SilentlyContinue
        if (Test-Path (Join-Path $oldDir 'ToDoDesk.exe')) {
            Remove-Item $oldDir -Recurse -Force -ErrorAction SilentlyContinue
            Log "Removed the old ToDoDesk install in $oldDir"
        }
    }
    Log ($(if ($first) { 'Installed' } else { 'Updated' }) + " BaseCamp in $Target")
} catch {
    Log "Failed: $_"
    if ($Launch -and (Test-Path $exe)) { Start-Process $exe }   # bring back whatever is there, so the app never just vanishes
    throw
}
if ($Launch) { Start-Process $exe }
