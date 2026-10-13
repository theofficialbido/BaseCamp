# ToDoDesk

The Windows companion of the **ToDo** phone app (`../ToDo`). It receives your progress from the phone over your home Wi-Fi and tells you whether you are on track.

```
Phone (ToDo)  --Wi-Fi, one way-->  ToDoDesk (Windows)  -->  Claude memory folder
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

1. Start ToDoDesk and open **Settings**: it shows this PC's address, a port (default 8765) and an 8-character pairing code. **One address, port and code serve both phone apps**: ToDo (Plan screen, Laptop sync) and Budget Tracker (Settings). The ToDo app posts to `/api/todo/sync`, the Budget app to `/api/budget/...`; the old standalone BudgetSync helper is retired.
2. On the phone: Plan screen, **Laptop sync**, enter them and switch it on.
3. The phone pushes a few seconds after anything changes, every 30 minutes in the background, and on **Save and sync now**.

The server answers private-network addresses only, needs the pairing code on every request, and only accepts snapshots. It is plain HTTP on your own network. Windows may ask once to allow the app on private networks.

## Run and build

Needs JDK 17.

```
./gradlew run                    # run from source
./gradlew test                   # unit tests
./gradlew createDistributable    # app folder with ToDoDesk.exe, no installer needed
```

The packaged app is written to `build/compose/binaries/main/app/ToDoDesk/`. Data is kept in `%LOCALAPPDATA%\ToDoDesk`.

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
| `src/main/kotlin/com/bido/tododesk/` | the app: `Main.kt`, screens, `AppState`, `SyncServer`, `Analysis`, `MemoryWriter`, `Storage` |
| `src/test/kotlin/` | tests for the analysis, the server's code check, saving, and the snapshot format |
| `icon.ico` | Windows icon |
