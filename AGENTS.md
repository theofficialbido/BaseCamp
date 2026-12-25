# BaseCamp

Windows desktop hub (Kotlin, Compose Multiplatform) for the BudgetSync and ToDo phone apps. It receives their data over
the local network, writes an Excel workbook for the older budget sync, updates itself from GitHub releases, and ships a
read-only budget MCP server (`budget-mcp/`, Node, no dependencies).

## Commands

| What | Command |
|---|---|
| Run | `./gradlew run` |
| Unit tests | `./gradlew test` |
| Packaged build | `./gradlew createDistributable` |
| MCP server tests | `node budget-mcp/test.js` |

CI (`.github/workflows/checks.yml`, "Checks") runs the last three plus a PowerShell syntax check. JDK 17; Node from `.nvmrc`.

## Do not touch real data

A running BaseCamp holds live data in `%LOCALAPPDATA%\BaseCamp`, `%LOCALAPPDATA%\BudgetSync` and the user's
`Budget.xlsx`. Tests use temporary folders. Never register the daily review's scheduled task from a test.

## Rules

- Money: do not add new floating-point money. Existing amounts are `Double` in the sync contract, the workbook code and
  the MCP server; moving to integer piastres needs a coordinated change with both phone apps.
- Never trust the phone, a file or a model for ownership or permission. The phone's figures are quoted as sent (it is the
  source of truth); everything else about a request is checked here.
- Validate input at the boundary: HTTP bodies (size, shape, dates), settings and data files, MCP tool arguments.
- Syncs can arrive twice: expenses are matched by id (`SyncLedger`), month closings by month, categories by name.
- Write files through `writeAtomic` (temp file, then one-step rename). Never write the workbook while Excel has it open.
- Every request is signed (`RequestSigner`, identical in all three apps) and nonces are single-use. Only private-network
  addresses are served. Updates come only from GitHub over HTTPS and are checked against the listed SHA-256.
- No pairing codes, tokens or personal data in logs, errors, fixtures or commits. The repository is public.
- Files under `app/todo/` and `app/budgetsync/sync/` are copies of the phone apps' contract: change them there first.
- No database. If a stored file's format changes, keep reading the old one.
- Behaviour changes come with tests, including the failure cases for sync and access.
- UI: icon buttons and state icons have labels; everything works with the keyboard.
- Check the installed version's documentation before using a library API.

## Working style

Branch and pull request, one purpose per change, say which checks ran. Put a "Needs attention" section at the top of a
pull request when somebody must act. Only the repository owner merges into `main`; never force-push it.
