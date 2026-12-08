# EDT-83: Git "Merge into current" in the branch menu

Status: **approved 2026-12-07** (recommended answers to every question, below) · Owner: skate-editor · Priority: P2 · Deps: EDT-79 (done), EDT-60 phase 2 (pull, done)

## Decisions (human, 2026-12-07)

| Q | Decision |
|---|---|
| 1 | (a) **Fast-forward when possible**, as plain `git merge`. |
| 2 | (a) **Clean merges commit by themselves**, like Pull. |
| 3 | (a) **No Undo merge** in this task; Abort covers the time before the commit. |
| 4 | (a) **Abort Merge is also offered for a conflicting Update Project** (pull): it is the same Git state. |

## In short

In the status-bar branch popup, each other branch's submenu gets **Merge into current** ("Merge feature/rails into
main"). Its job is to bring another branch's work into the current one, the way IntelliJ does, without ever losing
work.

- **Before anything changes:** a confirmation modal says what will happen. It names the incoming commits, the files
  they change, whether it is a fast-forward, and which files **will conflict**. The conflicts are worked out in memory
  and nothing on disk is touched.
- **Clean merge:** Git makes the merge commit (or fast-forwards), the project reloads, and a toast reports it.
- **Conflicting merge:**
  - The merge stays in progress, and EDT-79's Conflicts dialog opens by itself.
  - Scenes, prefabs, `.meta` and project files keep our version on disk until resolved, so nothing loads conflict
    markers.
  - Once every file is resolved, the Commit dialog makes the merge commit with Git's prepared message.
- **New: Abort Merge.** At any point before that commit, it puts everything back exactly as it was before the merge.
  Today a conflicting pull has no way back except resolving every file, so this also fixes that gap.

Most of the Git work exists already: `JGitVcsService.pull()` merges `origin/<branch>` with the same rules. The merge
part is shared, not copied.

## 1. Where work could be lost, and what prevents it

This is the review the task asks for. Each row is a way a merge can destroy or hide work, and the guard against it.

| # | Risk | Guard | Test |
|---|---|---|---|
| R1 | Uncommitted edits mixed into the merge, then lost on Abort | **Refused** while tracked files have uncommitted changes (`vcs.error.uncommitted_changes_merge`), as Pull and Checkout already are. Untracked files are allowed. | service: refused, nothing changed |
| R2 | Unsaved scene edits in memory overwritten by the reload after the merge | **Refused** while a scene has unsaved edits (`run(changesFiles = true)`, same as Pull) | handler |
| R3 | An untracked file at a path the other branch adds is overwritten | JGit refuses the merge with failing paths. Reported as `vcs.error.merge_blocked` with the paths; nothing changes. | service: untracked `notes.txt` on both sides, file content intact |
| R4 | Conflict markers written into a scene, prefab or `.meta`, then loaded and saved over | `keepOursOnDisk` (EDT-60 §7.2, already used by Pull): structured files keep our version on disk while conflicted, and `ConflictMarkers` still refuses to load a marked file | service: conflicting `.scene` holds ours, still CONFLICTING in Git |
| R5 | No way back from a merge you regret before committing it | **Abort Merge**: hard reset to the pre-merge commit and clear the merge state. This is safe because of R1, where the tree was clean before the merge. A DANGER confirmation says that resolutions and edits made since the merge started are dropped. | service: abort after conflicts gives the same HEAD, status and files as before |
| R6 | Committing a merge while thinking some files are left out | During a merge, `commit()` commits Git's whole index whatever is ticked, so today's checkboxes are misleading (this already affects conflicting pulls). During a merge, the Commit dialog shows a banner, ticks every file and locks the ticks. | commit-dialog selection model |
| R7 | Discard during a merge reverts merged-in work file by file | **Discard is disabled** during a merge, with the tooltip "Abort the merge instead". Discard of a conflicted file is already refused. | popup/dialog rules |
| R8 | Merging into the wrong branch | The menu item and the modal name both branches ("Merge feature/rails into main") | model |
| R9 | Starting a second merge, a checkout or a pull on top of a merge in progress | Merge and Pull are refused while merging (`vcs.error.merge_in_progress`). Checkout is already refused (staged merge changes count as uncommitted). | service + model |
| R10 | Detached HEAD: the merge commit lands on no branch and is easy to lose | **Refused** (`vcs.error.detached`), as Push is | model |
| R11 | Play mode running while files change underneath | Refused during Play (`vcs.error.playing`, existing rule) | handler |

**What is not guarded (by design):** a completed merge commit is ordinary history. Git actions are execute-only
(listed in `UndoCoverageGuardTest`), so Ctrl+Z does not undo it. See Q3 for an "Undo merge" follow-up.

## 2. The flow

### 2.1 Menu

In the branch popup (EDT-79 §3), the submenu of every branch other than the current one becomes:

```
feature/rails  ▸ │ ⎇ Checkout
                 │ ⤵ Merge into main…          ← new
                 │ ＋ New Branch from "feature/rails"…
                 │ ──────
                 │ 🗑 Delete…
```

- The label names the current branch (`vcs.popup.merge_into`, "Merge into %s…").
- When disabled, the tooltip gives the reason from `BranchPopupModel.mergeRefusal(state, branch, playing, unsaved)`:
  busy, Play, unsaved scenes, detached HEAD, no commits, uncommitted changes, merge already in progress.
- While a merge is in progress, the popup's action rows get **Abort Merge…** after *Resolve Conflicts…*. The popup
  also shows a line "Merging feature/rails into main" under the search box. The status-bar button label gets a
  ` · merging` suffix, so the state is visible without opening anything.

### 2.2 Confirmation modal (the preview)

An `EditorModal` (`vcs.merge.title`), opened by the menu item. It asks the session for a preview, which is a
read-only background job:

```
┌ Merge feature/rails into main ─────────────────────────────┐
│ 3 commits from feature/rails, 7 files changed.             │
│ ⚠ 2 files will conflict and need a choice:                 │
│     Scenes/MainScene.scene                                 │
│     Assets/rail.png.meta                                   │
│ You can abort the merge until you commit it.               │
│                                        [Cancel]  [Merge]   │
└────────────────────────────────────────────────────────────┘
```

| Preview | Text | Main button |
|---|---|---|
| Already merged | "main already has every commit of feature/rails." | none (Close only) |
| Fast-forward | "main has no commits of its own: it moves forward to feature/rails (no merge commit)." | Merge |
| Clean | "N commits, M files changed. No conflicts expected." | Merge (PRIMARY) |
| Conflicts | the list of files that will conflict (up to 10, then "and N more") | Merge (the button is labelled with the conflict count) |
| Loading | "Checking…" spinner | disabled |
| Read failed | the error text | Close only |

The conflicts are predicted with an **in-memory merge**: JGit's `ResolveMerger` with `inCore = true` on HEAD and
the branch tip. It writes nothing, neither the index nor the working tree. A refusal (R1, R9, R10) is shown in the
modal in place of the preview, so the user sees why before clicking.

### 2.3 Running it

`VcsAction.Merge(branch)` goes to `VcsActionHandler`, which runs `MergeBranchCommand` (execute-only, like the other
Git commands) with `run(changesFiles = true)`. In the background, `vcs.merge(branch, author)`:

1. Checks R1, R9 and R10 again, since the state may have changed since the preview.
2. Runs `git merge <branch>` with no auto-commit and fast-forward allowed. The message is "Merge branch
   'feature/rails' into main".
3. Acts on the outcome:

   | Outcome | What happens | Toast |
   |---|---|---|
   | Up to date | nothing | "main already has feature/rails" |
   | Fast-forward | HEAD moves; the project reloads | "main fast-forwarded to feature/rails" |
   | Merged | merge commit with the user's author; the project reloads | "Merged feature/rails into main (a1b2c3d)" |
   | Conflicts | merge in progress, structured files keep ours (R4); the project reloads; the Conflicts dialog opens by itself (existing `ConflictPrompt`) | "Merge has N conflicts: choose a version for each file" |
   | Blocked (R3) or failed | nothing changed | `EditorError` with the paths |

### 2.4 Finishing a conflicting merge

- **Conflicts dialog** (EDT-79 §4.3): unchanged *Keep mine* / *Take theirs*. Its header names the merge: "Merging
  feature/rails into main". Its footer gains **Abort Merge…** (SECONDARY; the confirmation is DANGER). When the last
  conflict is resolved, it already offers to open the Commit dialog.
- **Commit dialog** while merging:
  - a banner "Merging feature/rails into main: this commit completes the merge";
  - the message is pre-filled from Git's `MERGE_MSG` when empty;
  - every file is ticked and the ticks are locked (R6);
  - Discard is disabled (R7);
  - an **Abort Merge…** button sits in the banner.

  Committing works as today: `commit()` already makes a two-parent commit while merging.
- **Abort Merge** (`VcsAction.AbortMerge` → `AbortMergeCommand`): a confirmation modal, "Abort the merge? main goes
  back to how it was before merging feature/rails. Choices made in Resolve Conflicts are dropped." (DANGER *Abort*).
  It is refused during Play and with unsaved scenes, then runs a hard reset to HEAD, clears `MERGE_HEAD`/`MERGE_MSG`,
  and reloads the project.

## 3. Code

### 3.1 Service (`VcsService`, `JGitVcsService`)

| Call | Notes |
|---|---|
| `mergePreview(branch): MergePreview` | `MergePreview(incoming: Int, files: List<String>, conflicts: List<String>, fastForward: Boolean, upToDate: Boolean)`. Uses a `RevWalk` for commits reachable from the branch and not from HEAD, a tree diff from the merge base to the tip for files, and an in-core `ResolveMerger` for conflicts. Read-only. |
| `merge(branch, author): MergeOutcome` | The shared private `mergeRef(g, ref, message, author)` is extracted from `pull()`, which then calls it too (no behaviour change for Pull). `MergeOutcome` is today's `PullOutcome` renamed, with a typealias kept for Pull. |
| `abortMerge()` | Refused when not merging (`vcs.error.not_merging`). `reset --hard HEAD` plus clearing the merge heads and message. |
| `mergeInProgress(): VcsMerge?` | `VcsMerge(theirs: String /* branch name from MERGE_MSG, else short id */, message: String)`. Null when `repositoryState` is SAFE. |

`pull()` also gains the R9 refusal (no pull while merging).

### 3.2 Session, models, UI

- **`VcsSession.State.merging: VcsMerge?`** is read with every refresh. The button label, popup, Conflicts dialog and
  Commit dialog read it.
- **`VcsSession.previewMerge(branch, done)`** is one background read. Like `DiffSlot`, a late result for another branch
  is ignored.
- **`BranchPopupModel`:**
  - `mergeRefusal(...)`;
  - a new `Action.ABORT_MERGE` entry;
  - `BranchButtonModel` adds the merging suffix.
- **`ChangeSelection`** gains a locked "all" mode used while merging (R6).
- **Events:** `VcsAction.Merge(branch)` and `VcsAction.AbortMerge`. The commands are `MergeBranchCommand` and
  `AbortMergeCommand` in `commands/vcs/VcsCommands.kt`, both execute-only.
- **UI:** `BranchStatusButton` adds the submenu item and the Abort row. `VcsModals` gets `confirmMerge(branch)` with
  the preview and `confirmAbortMerge()`. `ConflictsDialog` and `CommitDialog` get the merge banner and Abort. All of
  them only publish events (UI-mutation guard).
- **Strings:** `vcs.properties` / `vcs_fr.properties`, where the EDT-79 strings live (`vcs.popup.merge_into`,
  `vcs.merge.*`, `vcs.toast.merge_*`, `vcs.error.merge_*`, `vcs.error.not_merging`). The help articles `version_control`,
  `vcs_conflicts` and `vcs_commit` are updated in EN and FR.

**Assumption:** `vcs.properties` is editor-owned, since it holds only EDT-60/79 editor strings, even though my owned
paths list only `core*.properties`. If the lead says otherwise, the keys go into `core*.properties`.

**Cross-domain:** none. `architecture/UndoCoverageGuardTest` exempts the whole `vcs/VcsCommands.kt` file as
execute-only, so the two new commands go there and need no guard change.

## 4. Slices

| Slice | Content | Tests |
|---|---|---|
| 1 | Service: `mergeRef` extracted from `pull` (existing pull tests stay green); `merge`, `mergePreview`, `abortMerge`, `mergeInProgress`; R9 on pull | `JGitVcsServiceTest` on real temp repos: clean merge commit with two parents, fast-forward, up to date, conflict (scene keeps ours on disk, still conflicted), R1 refusal, R3 untracked file intact, R10 detached, preview predicts the same conflicts the real merge gets and leaves `status()` and files unchanged, abort restores HEAD, files and status exactly |
| 2 | Session `merging`, `previewMerge`; popup model rules; commands and handler (refusals, reload, toasts) | `BranchPopupModelTest` (merge refusals, Abort row), `VcsActionHandlerTest` (Merge and AbortMerge paths, unsaved and Play refusals, reload only when files changed), command tests |
| 3 | UI: submenu item, preview modal, Abort modal, Conflicts/Commit dialog banners, locked selection, Discard disabled; strings EN/FR; help | `ChangeSelection` locked mode, string presence, guards (UI-mutation, stable IDs, tooltips) |

**Done when** (backlog): a clean merge and a conflicting merge both work from the popup, plus tests.
`docs/testing/EDT-83.md` covers:
- a clean merge;
- a fast-forward;
- a conflicting scene merge, resolved then committed;
- a conflicting merge aborted;
- the refusals (dirty tree, unsaved scene).

## 5. Out of scope

- Merging remote-tracking branches (`origin/x`). Update Project (pull) already merges the current branch's own remote
  branch. Others come if remote branches are ever listed in the popup.
- Rebase, squash and `--no-ff`. Line-level (three-way) conflict editing: resolution stays whole-file (EDT-60 human
  decision).
- Undoing a completed merge (Q3).

## Questions for the human

1. **Fast-forward when possible?**
   - **(a, recommended)** Yes, as plain `git merge` does. No merge commit when the current branch has nothing of its
     own.
   - (b) Always make a merge commit (`--no-ff`), so every merge shows in the Git log graph.
2. **Clean merges commit by themselves?**
   - **(a, recommended)** Yes, like IntelliJ and today's Pull. The preview modal already showed what comes in, and
     a mistake is one revert away.
   - (b) Stop before committing, so you can look at the result first and finish from the Commit dialog.
3. **"Undo merge" after the merge commit is made?**
   - **(a, recommended)** Not in this task. Abort covers everything before the commit. Undoing a commit moves the
     branch back (a reset), which is the kind of history rewrite that loses work once the branch is pushed.
   - (b) Add an "Undo Last Merge" popup entry, offered only while the merge commit is the newest commit and not yet
     pushed.
4. **Should Abort Merge also be offered for a conflicting Update Project (pull)?**
   - **(a, recommended)** Yes. The state is the same Git merge, and today the only way out of a bad pull is to resolve
     every file.
   - (b) Only for merges started from the menu.
