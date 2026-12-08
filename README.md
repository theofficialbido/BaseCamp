# BaseCamp

**The Windows desktop hub for the BudgetSync and ToDo phone apps: your budget and your study progress on a big screen, synced privately over your own Wi-Fi.**

![Platform](https://img.shields.io/badge/platform-Windows%2010%2F11%20x64-blue)
![Companion apps](https://img.shields.io/badge/works%20with-BudgetSync%20%2B%20ToDo-brightgreen)
![Runtime](https://img.shields.io/badge/runtime-bundled%20(no%20Java%20needed)-lightgrey)

## Overview

BaseCamp is the desktop companion for the **BudgetSync** and **ToDo** Android apps. Your phone sends a snapshot of its data to BaseCamp over your home network, and BaseCamp turns it into dashboards you can read at a glance: where your money stands this month, whether your study plan is on track, and what needs attention today.

Everything stays on your own devices. There is no account, no cloud service and no subscription: the phone talks directly to your PC, the PC keeps the data in a local folder, and you decide whether any other tool (for example an AI assistant) ever sees it.

## Key features

**Budget dashboard (from BudgetSync)**
- A desktop view laid out like the phone app: month banner, left to spend, safe amount per day, account tiles, category progress and recent entries grouped by day.
- History and trends over six months, a searchable list of all entries with month, kind and account filters, and a page for every category and account.
- The phone's own numbers, quoted as sent, so the desktop and the phone always agree.
- Follows the phone's colour theme, or use one of the built-in themes, a custom accent and light, dark or system mode.

**Study and task dashboard (from ToDo)**
- On track, slightly behind or behind, with hours done against planned, days to the exam date, the current week, every phase and milestone, and overdue and next-up work.
- When you are behind, BaseCamp tells you how many weeks to shift the schedule and what the exam date becomes.
- Charts: planned against done hours per week, running total, overdue work over time, tasks completed per day and hours by kind.
- A weekly review form (hours done, energy, what went well, blockers, what you learned, next focus) and a portfolio tracker for write-ups, projects, labs and certificates.

**Automatic updates**
- BaseCamp checks the project's GitHub releases about once a day (switch it off in **Settings, Updates**, or press "Check now"). When a newer version is out, a banner offers **Update and restart**: it downloads the release zip from GitHub, checks it, replaces the app folder and restarts. The old folder is kept next to it as `BaseCamp.old` and put back automatically if the copy fails. Your data is not touched. Updating needs a copy started from `BaseCamp.exe` (not `gradlew run`).

**One-click phone updates (optional, for source builds)**
- If you build the phone apps from source, BaseCamp can build them, offer the new APK to the phone and let the phone install it on its next sync.

**Works with AI assistants (optional)**
- A **budget MCP server** (`budget-mcp/`) lets Claude Code or Claude Desktop read your budget, read-only, from files on your PC. See [budget-mcp/README.md](budget-mcp/README.md).
- A **progress notes folder** of plain Markdown, JSON and CSV files is rewritten after each sync so any tool can read your study progress. You choose the folder and can ignore it.
- An optional **daily review script** (`budget-mcp/daily-review.ps1`) asks Claude Code for a short evening budget review and shows a Windows notification.

**Everyday comfort**
- Ctrl+1 to Ctrl+4 switch pages, F5 refreshes the budget, Esc closes a category or account page.
- Home screen with a card per project, today at a glance and a merged "Needs attention" list.

## Screenshots

<p align="center"><img src="docs/screenshots/home.png" alt="Home dashboard" width="900"></p>

Shown with sample budget data.

## Download and install

1. Open the [latest release](../../releases/latest) and download **BaseCamp-windows-x64.zip**.
2. Extract the zip to a folder of your choice, for example `C:\Users\<you>\Apps`. It contains a `BaseCamp` folder with everything needed, including its own Java runtime.
3. Double-click `BaseCamp\BaseCamp.exe`. Pin it to the taskbar or create a shortcut if you like.
4. Windows asks once whether BaseCamp may talk on private networks. Allow it, or the phone cannot reach your PC.

To uninstall, close BaseCamp and delete the folder. Your data lives separately in `%LOCALAPPDATA%\BaseCamp` and `%LOCALAPPDATA%\BudgetSync`; delete those too if you want to remove everything.

Requirements: Windows 10 or 11, 64-bit. The phone and the PC must be on the same Wi-Fi network.

## Getting started

1. Start BaseCamp and open **Settings**. It shows this PC's address, a port (default 8765) and a pairing code. One address, port and code serve both phone apps.
2. In **ToDo**, open the Plan screen, **Laptop sync**, enter the address, port and code, and switch it on.
3. In **BudgetSync**, open Settings, Sync and updates, switch on "Send my budget to BaseCamp" and enter the same details.
4. Open each phone app once. The phones push their data a few seconds after every change, in the background about every 30 minutes to an hour, and on "Save and sync now". The dashboards fill in by themselves.
5. Optional: in Settings, choose the progress notes folder, pick a theme, or set up the AI assistant integration below.

## Privacy and permissions

- All data stays on your PC and your phone. There is no analytics. The only internet connection is the update check, which contacts `api.github.com` (and `github.com` and `githubusercontent.com` to download an update); it sends no personal data and can be switched off in Settings, Updates.
- Phones talk to BaseCamp over plain HTTP on your private network. Every request is signed with your pairing code (HMAC-SHA256 over the request with a timestamp), so the code itself never crosses the network and a changed request is refused. The server answers private-network addresses only and only accepts snapshots.
- BaseCamp announces itself on the local network (mDNS) so the phone can find it.

| What | Why |
|---|---|
| Listening on a local network port (default 8765) | Receives snapshots from the phone apps and serves app updates to the phone |
| Private-network access in Windows Firewall | Lets the phone reach the PC; public networks stay blocked |
| `%LOCALAPPDATA%\BaseCamp` | Settings, pairing code, history, reviews, portfolio, update files |
| `%LOCALAPPDATA%\BudgetSync` | The last budget snapshot and its status, plus short briefs for the MCP server |
| Progress notes folder (default `Documents\BaseCamp Notes`) | Optional Markdown, JSON and CSV copy of your study progress; change or delete it any time |

BaseCamp has no installer, writes nothing to the registry and needs no administrator rights.

## Works great with

- **BudgetSync**: sends your whole budget as a version 2 snapshot (see `docs/sync-contract-v2.md` in that project). BaseCamp shows it read-only; changes are made on the phone.
- **ToDo**: sends your tasks and study plan. BaseCamp analyses progress and keeps your reviews and portfolio.

## Use your budget with Claude (optional)

The `budget-mcp` folder in this repository is a small read-only MCP server that lets Claude Code or Claude Desktop answer questions such as "can I afford this?" from your real numbers. It needs Node.js 18 or newer. Setup steps, including the Claude Code and Claude Desktop configuration, are in [budget-mcp/README.md](budget-mcp/README.md).

## Roadmap

- Notifications on the desktop when a budget category goes over plan
- Export of budget history and study progress to CSV and PDF
- Currency choice instead of a single display currency
- Multiple phones paired to one PC
- A proper installer with auto-start with Windows
- Encrypted transport between phone and PC

## Build from source

Prerequisites: JDK 17 (`JAVA_HOME` set). No other tools are needed; Gradle is included.

```
./gradlew run                    # run from source
./gradlew test                   # unit tests
./gradlew createDistributable    # portable app folder with BaseCamp.exe
```

The portable build is written to `build/compose/binaries/main/app/BaseCamp/`. Zip that `BaseCamp` folder to share it. `install.cmd` builds and installs for the current user into `%LOCALAPPDATA%\Programs\BaseCamp` with Start menu and desktop shortcuts. A copy installed this way can also rebuild itself from its project folder under **Settings, App updates** (the GitHub updater above is the default).

The "Update phone" feature in **Settings, Phone apps** builds the Android projects from source (`gradlew publishUpdate` in each project folder, which needs the Android SDK) and offers the result to the phone. Set the project folders on each card.

### Project layout

| Path | What |
|---|---|
| `src/main/kotlin/app/basecamp/` | The app: screens, state, sync server, analysis, storage |
| `src/main/kotlin/app/basecamp/theme/` | The phone's theme engine, copied from BudgetSync |
| `src/main/kotlin/app/basecamp/budget/` | Budget data model and mapping from the phone's snapshot |
| `src/main/kotlin/app/todo/`, `app/budgetsync/` | Copies of the phone apps' sync contract files; change them in the phone projects first |
| `budget-mcp/` | The MCP server and the daily review script |

## Tech stack

Kotlin, Compose Multiplatform for Desktop (Material 3), the JDK's built-in HTTP server, JmDNS for discovery, Gradle. The MCP server is dependency-free Node.js.

## Support

Open a GitHub issue in this repository.
