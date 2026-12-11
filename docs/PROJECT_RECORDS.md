# Project records: where things live

LeafStudio uses two tools, each for what it does best:

- **GitHub (this repo)** holds the *work*: code, CAD, scripts, build docs, and the exact history of every change.
- **Notion** (hub page "LeafDoc & LeafStudio") holds the *story*: status, decisions, test results with plots, the task list, and anything written for customers or the professor.

Each piece of information has **one home**. The other tool links to it; it never keeps a second copy.

## 1. One home per kind of information

| Information | Home | The other tool |
| --- | --- | --- |
| App code, `tools/` scripts, build config | GitHub | Notion links to the folder or commit |
| CAD (`.f3d`), print-ready STLs, `parts_list.txt` | GitHub `hardware/` (exported at milestones) | Notion's hardware page summarises specs and links here |
| How to build / run / develop | GitHub READMEs | Not repeated in Notion |
| What changed in one commit, and why | Commit message | Notion's design-history table gets one line per meaningful change |
| Project status, goals, deadlines | Notion hub "Status at a glance" | README states the current hardware state only |
| Decisions and their reasons | Notion (design history, section pages) | |
| Test results (method, numbers, plots, conclusions) | Notion page under the relevant section | Scripts that produced them live in `tools/` |
| Tasks and to-dos | **Notion Tasks database only** | No GitHub Issues, no TODO lists in READMEs |
| Raw data (photos, DNGs, test captures) | Cloud drive folder, never Git | Notion results page links the folder |
| Customer/user documentation | User manual (Claude Doc) | Linked from the Notion hub |

## 2. Versions

- **Commits** go straight to `main` (single developer). Messages say what changed and why, in plain language.
- **Tags mark every version that leaves the bench:**
  - Shipping hardware to a customer: `proto1-ship-YYYY-MM-DD` (e.g. `proto1-ship-2026-12-18`), on the commit whose app, CAD and STLs match what was shipped.
  - App releases given to users: `app-vX.Y` matching `versionName` in `app/build.gradle.kts`.

  ```powershell
  git tag -a proto1-ship-2026-12-18 -m "Two Proto 1 units shipped: app <versionName>, CAD as of this commit"
  git push origin proto1-ship-2026-12-18
  ```

  Then record the tag on the Notion hub (and on the customer's row if there is one), so "which version does customer X have?" is one lookup.
- **CAD:** Fusion's own version history is the fine-grained record. Export `hardware/cad/*.f3d` and the changed STLs to Git at milestones (a print you will test, a design you will ship), with a commit message naming each part changed, and add the change to `hardware/print/parts_list.txt`.

## 3. Data stays out of Git

- Never commit raw photos, DNGs or bulk test captures. Store them in the cloud drive under `LeafStudio data/<YYYY-MM-DD> <test name>/` and link that folder from the Notion results page.
- Commit only the **scripts** that collect or analyse data (`tools/`). Small summaries (a metrics CSV or a plot under ~1 MB) go on the Notion results page as attachments.
- Enforced automatically (section 5): `*.dng` and other camera raw files are git-ignored, and the pre-commit hook rejects raw files and any file over 25 MB.

## 4. Keeping Notion current

Update Notion whenever one of these happens. Mark edits "(by Claude)" with the date when Claude makes them.

| Event | Notion update |
| --- | --- |
| A test or measurement finishes | New page under the right section (method, results, plot, conclusion, data link); one line in the section's design history |
| A design or naming decision | Design-history row on the section page; hub status if it changes the plan |
| Work on a task starts or finishes | Task status in the Tasks database |
| Something is shipped or tagged | Hub status + the tag name |
| A new problem or follow-up is found | New task in the Tasks database (not a list in a README) |
| Project status changes | Hub "Status at a glance" |

## 5. Automatic guards

- **`.gitignore`** ignores camera raw formats (`*.dng`, `*.cr2`, `*.nef`, `*.arw`) and the `data/` folder.
- **`.githooks/pre-commit`** blocks a commit that stages a camera raw file or any file over 25 MB, and says why. Turn it on once per clone:

  ```powershell
  git config core.hooksPath .githooks
  ```

  It needs Git for Windows (bash is bundled). Bypass with `--no-verify` only on purpose.

## 6. Checklist when a piece of work is done

1. Commit with a clear message and push to `main`.
2. If it shipped or was handed to someone: tag it (section 2).
3. Raw data in the cloud drive, linked from Notion.
4. Notion updated (section 4): results page, design history, task status, hub status.
5. If user-visible behaviour changed: README and user manual updated.
