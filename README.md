# BaseCamp

The Windows home base for two phone apps, **ToDo** (`../ToDo`) and **Budget Tracker** (`../BudgetSync`). It receives your study progress and your spending over your home Wi-Fi, tells you whether you are on track, and keeps both phone apps updated.

BaseCamp was called **ToDoDesk** until October 2026. The first install under the new name moves the data from `%LOCALAPPDATA%\ToDoDesk` to `%LOCALAPPDATA%\BaseCamp`, including settings, pairing code, history, reviews and portfolio. It also replaces the old program and shortcuts. Nothing needs to change on the phones.

```
Phone (ToDo)  --Wi-Fi, one way-->  BaseCamp (Windows)  -->  Claude memory folder
```

## What it does

- **Home:** a welcome screen with a card per project (ToDo and Budget), today at a glance, and a merged "Needs attention" list. Each card opens that project's page.
- **Budget (BudgetSync):** Overview (left to spend, planned against actual, spending line with projection), Spending (6-month comparison, category share, weekday average, month-end decisions) and Transactions (searchable, read-only). The numbers are read straight from Budget.xlsx by this app, which is also the helper the Budget phone app syncs to (one port, one code for both phone apps). If the workbook is open in Excel or missing, the last data is shown with a banner.
- **Shortcuts:** Ctrl+1 to Ctrl+4 switch pages, F5 refreshes the budget data.
- **Progress dashboard:** on track / slightly behind / behind, hours done against planned, days to the exam, this week, every phase and milestone, overdue and next-up work. When you are behind it says how many weeks to shift on the phone and what the exam date becomes.
- **Weekly review:** a Thursday form (hours actually done, energy, what went well, blockers, what you learned, links, next focus), saved per week.
- **Portfolio tracker:** write-ups, projects, labs and certificates with status and links, seeded from the plan's "proof of work".
- **Charts (ToDo > Overview):** planned against done hours per week, the running total, overdue work over time, tasks completed per day, hours by kind.
- **Claude memory folder:** after every sync, review and portfolio change the app rewrites a folder of Markdown, JSON and CSV (`CLAUDE.md`, `progress.md`, `plan.md`, `reviews.md`, `portfolio.md`, `history.csv`) that Claude can read in later projects. Nothing is uploaded; you decide when Claude sees it. Settings has a button that copies a ready-made starter prompt.

## Pair the phone

1. Start BaseCamp and open **Settings**: it shows this PC's address, a port (default 8765) and an 8-character pairing code. **One address, port and code serve both phone apps**: ToDo (Plan screen, Laptop sync) and Budget Tracker (Settings). The ToDo app posts to `/api/todo/sync`, the Budget app to `/api/budget/...`; the old standalone BudgetSync helper is retired.
2. On the phone: Plan screen, **Laptop sync**, enter them and switch it on.
3. The phone pushes a few seconds after anything changes, every 30 minutes in the background, and on **Save and sync now**.

The server answers private-network addresses only, needs the pairing code on every request, and only accepts snapshots. It is plain HTTP on your own network. Windows may ask once to allow the app on private networks.

## Budget sync, version 2

The Budget phone app (1.13+) no longer writes to a workbook. It pushes its whole state as a version 2 snapshot to `POST /api/budget/sync` (contract: `BudgetSync/docs/sync-contract-v2.md`) so Claude can read the budget on this laptop.

- The request is signed like every other one (`X-BC-Time`, `X-BC-Nonce`, `X-BC-Sig` = HMAC-SHA256 over method, path, time, nonce and the SHA-256 of the body), so a changed body is refused with 401. Bodies are limited to 16 MB.
- BaseCamp reads `"version"` first. Version 2 never touches the workbook and works with no workbook or Excel. Version 1 still takes the old workbook path. Malformed JSON gives 400; a version above 2 gives 400 `Unsupported sync version`.
- Reply: `{"ok":true,"version":2,"receivedAt":<ms>}`. The Budget phone's last contact shows in Settings as before.
- Files written to `%LOCALAPPDATA%\BudgetSync\`:
  - `snapshot.json`: the last snapshot exactly as received (atomic write).
  - `sync-status.json`: `{"receivedAt","generatedAt","appVersion","version":2}`.
  - `briefs\budget.md`: a compact page for Claude (left to spend, safe per day, accounts, today's spending, category table, "Watch your spending", last 7 days).
  - `briefs\budget.json`: the same facts as structured data.

## Updating the phone apps

**Settings, Phone apps** has a card per phone app (ToDo and Budget Tracker). Each card shows the build on the phone, the build ready on this PC, when the app's source last changed, and one of these states: up to date, update available, or sent.

**Update phone** does it all in one click:

1. If the sources changed (or the phone already has the published build), it runs `gradlew publishUpdate` in the app's project folder (default `%USERPROFILE%\Projects\ToDo` and `...\BudgetSync`, changeable on the card). That builds the signed APK and writes `app.apk` and `version.json` to `%LOCALAPPDATA%\BaseCamp\update\todo` or `%LOCALAPPDATA%\BudgetSync\update`. The build log streams into the card.
2. It offers that build to the phone. The laptop cannot call the phone, so the offer rides on the answer to the phone's next sync (`update` in the reply). Open the app on the phone to sync at once.
3. The phone downloads the APK from `/api/<app>/app/apk`, checks that it is a newer build of itself, and installs it with Android's package installer, keeping all its data. On Android 12+ this needs no tap once the app has updated itself one time. Before that, Android shows its install dialog (or an "Update ready" notification when the app is not on screen). Right after the update the app syncs, and the card turns "Up to date".

Both apps set `versionCode` to the minutes since 2026-01-01 at build time, so every build is newer than the last, and the code tells when a build was made.

**First time only:** phone apps older than this feature do not report their version and ignore offers. Install the next build by hand once (`ToDo.apk` / `BudgetTracker.apk` in each project folder, or Budget's "Check for update"), and allow "Install unknown apps" for the app when Android asks. Builds need JDK 17 (`JAVA_HOME`) and the Android SDK on this PC.

## Install and update BaseCamp

**Install (once):** double-click `install.cmd` in the project folder. It builds the app and installs it for your user, no admin rights needed, in `%LOCALAPPDATA%\Programs\BaseCamp`. It adds a Start menu shortcut and a desktop shortcut, then starts the app. Your data stays in `%LOCALAPPDATA%\BaseCamp`, separate from the program.

**Update:** in **Settings → App updates**, the **BaseCamp (this PC)** card compares the running build with the project's sources. When they changed, **Update BaseCamp** runs `gradlew createDistributable`, closes the app, swaps in the new files and starts it again by itself. A running Windows program cannot replace its own files, so this restart is the only interruption. The copy you update must be the installed one: a copy started from the build folder is told to run `install.cmd` first. The install log is `%LOCALAPPDATA%\BaseCamp\install.log`.

**Uninstall:** `powershell -ExecutionPolicy Bypass -File src\main\resources\install.ps1 -Source . -Uninstall` removes the program and its shortcuts and keeps your data.

## Run and build

Needs JDK 17.

```
./gradlew run                    # run from source
./gradlew test                   # unit tests
./gradlew createDistributable    # app folder with BaseCamp.exe, no installer needed
```

The packaged app is written to `build/compose/binaries/main/app/BaseCamp/`. Data is kept in `%LOCALAPPDATA%\BaseCamp`.

## The contract with the phone app

The phone and this app agree on one JSON document (a task list plus the study plan). It is defined by two files that exist in both projects with the same package names:

| File | Role |
|---|---|
| `src/main/kotlin/com/bido/todo/sync/SyncModels.kt` | the snapshot the phone sends (`SyncSnapshot`, `SyncTask`, `SyncJson`) |
| `src/main/kotlin/com/bido/todo/data/PlanModels.kt` | the study-plan model embedded in the snapshot |

The phone's copies live in `../ToDo/app/src/main/java/com/bido/todo/`. **They are the source of truth: change them there first and copy the files here**, and bump `SyncSnapshot.VERSION` if the format changes in a way old readers cannot handle. `SyncJsonTest` guards the round trip.

## Layout

| Path | What |
|---|---|
| `src/main/kotlin/com/bido/basecamp/` | the app: `Main.kt`, screens, `AppState`, `SyncServer`, `Analysis`, `MemoryWriter`, `Storage` |
| `src/test/kotlin/` | tests for the analysis, the server's code check, saving, and the snapshot format |
| `icon.ico` | Windows icon |
