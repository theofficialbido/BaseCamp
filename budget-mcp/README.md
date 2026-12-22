# budget-mcp

A small, read-only, zero-dependency MCP server (stdio) that lets Claude Code and Claude Desktop read your budget. The phone pushes its state to BaseCamp, BaseCamp stores it on your PC, and this server answers Claude from those files. It never writes anything and does not need BaseCamp to be running. The data format is the BudgetSync sync contract, version 2 (`docs/sync-contract-v2.md` in the BudgetSync project).

Requires Node.js 18 or newer. Files are re-read on every tool call (no caching). Every result starts with a freshness line such as `Synced from the phone 2 h ago (Sun 30 Nov 14:32)`, plus a warning when the data is over 24 h old. Amounts are shown in EGP using the phone's own numbers.

## Tools

| Tool | What it does |
|---|---|
| `budget_overview` | Left to spend, safe per day, days left, projection vs plan, account balances (the main hub account is marked) and total, spent today, category statuses, watch list. |
| `list_entries` | Entries newest first. Args: `from`, `to`, `kind` (EXPENSE/INCOME/TRANSFER/ALL), `category`, `account`, `search`, `limit` (default 50, max 500). |
| `spending_breakdown` | Expenses only, grouped by `category`/`place`/`account`/`day` with totals, count and share. Defaults to the current budget month. |
| `daily_review` | One day's spending and income vs the safe daily amount, troubled categories, one-line verdict. Arg: `date` (default today). |
| `can_afford` | Facts for a purchase: left to spend and safe per day before/after, category and account after. Args: `amount`, `category`, `account`. |

If the phone has not sent a version-2 sync yet (an old version-1 snapshot, or no files), the tools say so instead of failing.

## Setup

1. Install [Node.js](https://nodejs.org) 18 or newer and check `node --version`.
2. Pair your phone with BaseCamp and let it sync once, so `%LOCALAPPDATA%\BudgetSync\snapshot.json` exists.
3. Note the full path to `server.js` in this folder. Below, `C:\path\to\BaseCamp\budget-mcp\server.js` is a placeholder: use your own path.
4. Register the server with your Claude client.

### Claude Code

```
claude mcp add --scope user budget -- node "C:\path\to\BaseCamp\budget-mcp\server.js"
```

Check it with `claude mcp list`. Claude Code can then call the tools `mcp__budget__budget_overview` and friends.

### Claude Desktop

Open the Claude Desktop config file `%APPDATA%\Claude\claude_desktop_config.json` (in Claude Desktop: Settings, Developer, Edit Config) and add the server, keeping any servers already there:

```json
{
  "mcpServers": {
    "budget": {
      "command": "node",
      "args": ["C:\\path\\to\\BaseCamp\\budget-mcp\\server.js"]
    }
  }
}
```

Use double backslashes in JSON. Restart Claude Desktop after saving.

### Optional: use a different data folder

By default the server reads `%LOCALAPPDATA%\BudgetSync\`. To read another folder, set the `BUDGET_DATA_DIR` environment variable, for example in Claude Code:

```
claude mcp add --scope user budget -e BUDGET_DATA_DIR="D:\path\to\data" -- node "C:\path\to\BaseCamp\budget-mcp\server.js"
```

## Data files read

In `%LOCALAPPDATA%\BudgetSync\` (or `BUDGET_DATA_DIR`):

- `snapshot.json`: the phone's last full snapshot (version 2).
- `sync-status.json`: when BaseCamp received it (`receivedAt`), used for the freshness line.

## Daily evening review (optional)

`daily-review.ps1` asks Claude Code (the `claude` command-line tool, with the server above registered) for a short review of today's spending, saves it as `<date>.md` and shows a Windows notification.

```
# try it once
powershell -ExecutionPolicy Bypass -File daily-review.ps1

# run it every day at 21:00 (creates a Task Scheduler task for the current user)
powershell -ExecutionPolicy Bypass -File daily-review.ps1 -Register -At 21:00

# remove the task again
powershell -ExecutionPolicy Bypass -File daily-review.ps1 -Unregister
```

Parameters: `-OutputDir` (default `%LOCALAPPDATA%\BudgetSync\reviews`), `-ClaudePath` (default: `claude` from PATH, then `%USERPROFILE%\.local\bin\claude.exe`), `-Model` (default `sonnet`). Only the read-only `daily_review` and `budget_overview` tools are allowed in that run. If the review fails, the notification opens `review.log` in the output folder.

## Test

```
node test.js
```
