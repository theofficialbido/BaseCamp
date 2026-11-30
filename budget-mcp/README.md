# budget-mcp

A small, read-only, zero-dependency MCP server (stdio) that lets Claude Code and Claude Desktop read your personal budget. The phone pushes its state to BaseCamp, BaseCamp stores it on the laptop, and this server answers Claude from those files. It never writes anything and does not need BaseCamp to be running. See `BudgetSync\docs\sync-contract-v2.md` for the data format.

Requires Node.js 18+. Files are re-read on every tool call (no caching). Every result starts with a freshness line such as `Synced from the phone 2 h ago (Sun 30 Nov 14:32)`, plus a warning when the data is over 24 h old. Amounts are shown in EGP using the phone's own numbers.

## Tools

| Tool | What it does |
|---|---|
| `budget_overview` | Left to spend, safe per day, days left, projection vs plan, account balances (QNB = main hub) and total, spent today, category statuses, watch list. Call before any money advice. |
| `list_entries` | Entries newest first. Args: `from`, `to`, `kind` (EXPENSE/INCOME/TRANSFER/ALL), `category`, `account`, `search`, `limit` (default 50, max 500). |
| `spending_breakdown` | Expenses only, grouped by `category`/`place`/`account`/`day` with totals, count and share. Defaults to the current budget month. |
| `daily_review` | One day's spending and income vs the safe daily amount, troubled categories, one-line verdict. Arg: `date` (default today). |
| `can_afford` | Facts for a purchase: left to spend and safe per day before/after, category and account after. Args: `amount`, `category`, `account`. |

If the phone has not sent a version-2 sync yet (an old version-1 snapshot, or no files), the tools say so instead of failing.

## Register

Claude Code:

```
claude mcp add --scope user budget -- node "C:\\Users\\Abdul\\Projects\\ToDoDesk\\budget-mcp\\server.js"
```

Claude Desktop, in `claude_desktop_config.json`:

```json
{
  "mcpServers": {
    "budget": {
      "command": "node",
      "args": ["C:\\Users\\Abdul\\Projects\\ToDoDesk\\budget-mcp\\server.js"]
    }
  }
}
```

## Data files read

In `%LOCALAPPDATA%\BudgetSync\` (override with the `BUDGET_DATA_DIR` environment variable):

- `snapshot.json`: the phone's last full snapshot (version 2).
- `sync-status.json`: when BaseCamp received it (`receivedAt`), used for the freshness line.

## Test

```
node test.js
```
