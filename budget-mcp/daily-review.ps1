# Evening budget review: Claude reads today's spending through the budget MCP server (read-only tools only),
# writes a short review to <OutputDir>\<date>.md and shows a Windows notification.
#
# Run by hand:      powershell -File daily-review.ps1
# Schedule daily:   powershell -File daily-review.ps1 -Register -At 21:00     (Windows Task Scheduler, current user)
# Remove schedule:  powershell -File daily-review.ps1 -Unregister
#
# Needs the Claude Code CLI ("claude") on PATH or passed with -ClaudePath, and the "budget" MCP server registered
# with Claude Code (see README.md in this folder).
param(
    [string] $OutputDir = (Join-Path $env:LOCALAPPDATA 'BudgetSync\reviews'),
    [string] $ClaudePath = '',
    [string] $Model = 'sonnet',
    [switch] $Register,
    [string] $At = '21:00',
    [switch] $Unregister
)

$taskName = 'BaseCamp budget daily review'
if ($Unregister) {
    Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
    Write-Host "Removed the scheduled task '$taskName'."
    return
}
if ($Register) {
    $ErrorActionPreference = 'Stop'   # so a failure below ends here instead of reporting success
    $script = $MyInvocation.MyCommand.Path
    $arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$script`" -OutputDir `"$OutputDir`" -Model $Model"
    if ($ClaudePath) { $arguments += " -ClaudePath `"$ClaudePath`"" }
    $action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument $arguments
    $trigger = New-ScheduledTaskTrigger -Daily -At $At
    $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable
    Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Settings $settings -Force | Out-Null
    Write-Host "Scheduled '$taskName' daily at $At. Reviews are written to $OutputDir."
    return
}

$ErrorActionPreference = 'Stop'
$dir = $OutputDir
New-Item -ItemType Directory -Force $dir | Out-Null
$today = Get-Date -Format 'yyyy-MM-dd'
$out = Join-Path $dir "$today.md"
$log = Join-Path $dir 'review.log'

# No double quotes in this prompt: Windows PowerShell 5.1 does not escape them when passing an argument to a
# native program, so a '"' here would split the prompt into several arguments.
$prompt = @'
You are writing the user's evening budget review. Call the budget tools daily_review (today) and budget_overview.
Then write a short Markdown review (max ~15 lines):
1. First line: a one-sentence headline under 120 characters (no Markdown) - e.g. 'Spent 640 EGP today, 140 over your safe daily amount; Dining is OVER.'
2. What was spent today: what, where, which account.
3. Money in or moved between accounts today, if any.
4. 'Watch your spending': categories at WATCH/OVER/at risk, and the safe amount per day for the rest of the month. If nothing, say so.
5. Account balances in one line.
If the data is stale (more than a day old), or daily_review has a NOTE that nothing from today has arrived, say so in the headline and never call that spending today's. Use only the tools' numbers; never estimate.
'@

try {
    $claude = $ClaudePath
    if (-not $claude) {
        $found = Get-Command claude -ErrorAction SilentlyContinue
        $claude = if ($found) { $found.Source } else { Join-Path $env:USERPROFILE '.local\bin\claude.exe' }
    }
    # Claude writes UTF-8; without this PowerShell 5.1 reads it in the console's code page and garbles arrows and Arabic.
    try { [Console]::OutputEncoding = New-Object Text.UTF8Encoding $false } catch { }
    # With 'Stop', PowerShell 5.1 turns any line claude writes to stderr (an update or deprecation notice) into a
    # terminating error and the review would be thrown away; judge the run by its exit code instead.
    $ErrorActionPreference = 'Continue'
    $review = & $claude -p $prompt --allowedTools 'mcp__budget__daily_review,mcp__budget__budget_overview' --model $Model 2>> $log
    $code = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($code -ne 0 -or -not $review) { throw "claude exited with $code" }
    $text = ($review -join "`n").Trim()
    Set-Content -Path $out -Value $text -Encoding utf8
    $headline = ($text -split "`n" | Where-Object { $_.Trim() } | Select-Object -First 1).Trim('#', ' ', '*')
    $failed = $false
} catch {
    Add-Content -Path $log -Value "$(Get-Date -Format s) failed: $_"
    $headline = "Couldn't write today's budget review. See $log"
    $failed = $true
}

# Windows toast notification (works on Windows PowerShell 5.1 without extra modules)
[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] | Out-Null
[Windows.Data.Xml.Dom.XmlDocument, Windows.Data.Xml.Dom.XmlDocument, ContentType = WindowsRuntime] | Out-Null
$esc = [Security.SecurityElement]::Escape($headline)
# On failure there is no review file to open, so the notification opens the log instead.
$uri = [Security.SecurityElement]::Escape(([Uri]$(if ($failed) { $log } else { $out })).AbsoluteUri)
$xml = New-Object Windows.Data.Xml.Dom.XmlDocument
$xml.LoadXml("<toast activationType=`"protocol`" launch=`"$uri`"><visual><binding template=`"ToastGeneric`"><text>Budget review</text><text>$esc</text><text>Click to read the full review</text></binding></visual></toast>")
$appId = '{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\WindowsPowerShell\v1.0\powershell.exe'
[Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier($appId).Show([Windows.UI.Notifications.ToastNotification]::new($xml))
# A failed review is reported to Task Scheduler as a failed run, not a success.
if ($failed) { exit 1 }
