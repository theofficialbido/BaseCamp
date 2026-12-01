# Evening budget review: Claude reads today's spending through the budget MCP server (read-only tools only),
# writes a short review to %LOCALAPPDATA%\BudgetSync\reviews\<date>.md and shows a Windows notification.
# Run by the "Budget daily review" scheduled task. Safe to run by hand: powershell -File daily-review.ps1

$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:LOCALAPPDATA 'BudgetSync\reviews'
New-Item -ItemType Directory -Force $dir | Out-Null
$today = Get-Date -Format 'yyyy-MM-dd'
$out = Join-Path $dir "$today.md"
$log = Join-Path $dir 'review.log'

# No double quotes in this prompt: Windows PowerShell 5.1 does not escape them when passing an argument to a
# native program, so a '"' here would split the prompt into several arguments.
$prompt = @'
You are writing my evening budget review. Call the budget tools daily_review (today) and budget_overview.
Then write a short Markdown review (max ~15 lines):
1. First line: a one-sentence headline under 120 characters (no Markdown) - e.g. 'Spent 640 EGP today, 140 over your safe daily amount; Going out is OVER.'
2. What I spent today: what, where, which account.
3. Money in or moved between accounts today, if any.
4. 'Watch your spending': categories at WATCH/OVER/at risk, and the safe amount per day for the rest of the month. If nothing, say so.
5. Account balances in one line.
If the data is stale (more than a day old), say so in the headline. Use only the tools' numbers; never estimate.
'@

try {
    $claude = Join-Path $env:USERPROFILE '.local\bin\claude.exe'
    # With 'Stop', PowerShell 5.1 turns any line claude writes to stderr (an update or deprecation notice) into a
    # terminating error and the review would be thrown away; judge the run by its exit code instead.
    $ErrorActionPreference = 'Continue'
    $review = & $claude -p $prompt --allowedTools 'mcp__budget__daily_review,mcp__budget__budget_overview' --model sonnet 2>> $log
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
