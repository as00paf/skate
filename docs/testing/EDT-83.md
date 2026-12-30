# EDT-83: Git "Merge into current" in the branch menu

Merge another branch into the current one from the branch button at the right of the status bar. You see what the merge will do before it runs, conflicts go to Resolve Conflicts, and **Abort Merge** puts everything back until the merge is committed. Everything is local: no remote is needed.

The steps add and edit plain text files in the project folder with your file explorer, because their content is easy to control. The scene part (D) uses the editor.

## Setup

1. Create a new project from the **Empty** template.
2. Click the branch button at the right end of the status bar (`Git: off`) › **Initialize Repository...** › **Initialize**. The button now reads `main`.
3. Click the button › **New Branch...**, type `feature`, keep **Switch to it** ticked, click **Create**. The button reads `feature`.
4. In your file explorer, create `notes.txt` in the project folder with one line, `feature notes`.
5. Press **Ctrl+K**. In the Commit dialog, `notes.txt` is ticked. Type the message `feature notes`, click **Commit**, then close the dialog.
6. Click the button › `main` in the list › **Checkout**. The button reads `main`, and `notes.txt` is gone from the folder.

## A. A fast-forward

1. Click the button, then hover `feature` in the list. Its submenu has **Checkout**, **Merge into main...**, **New Branch from 'feature'...** and **Delete...**. Hover **Merge into main...**: a tooltip explains it.
2. Click **Merge into main...**. The **Merge Branch** window reads "Merge feature into main", then:
   - "main has no commits of its own: it moves forward to feature, without a merge commit."
   - "1 commit(s) from feature, 1 file(s) changed."
3. Click **Merge**. The status bar shows "main fast-forwarded to feature". `notes.txt` is back in the folder.
4. Open the merge window again on `feature`: it reads "main already has every commit of feature: there is nothing to merge." Only **Close** is offered.

## B. A clean merge

1. Check out `feature`. Create `feature.txt` (any text) and commit it (Ctrl+K, message `feature file`).
2. Check out `main`. Create `main.txt` (any text) and commit it (message `main file`).
3. Click the button › `feature` › **Merge into main...**. The window lists "1 commit(s) from feature, 1 file(s) changed." and "No conflicts expected: the merge commit is made at once.", with a note that Abort Merge is possible until the merge is committed.
4. Click **Merge**. The toast reads "Merged feature into main (xxxxxxx)". Both `feature.txt` and `main.txt` are in the folder.
5. Open **History...** (the Version Control window). The newest commit, "Merge branch 'feature' into main", joins two lines in the graph.

## C. A conflicting merge, then Abort

1. Check out `feature`. Change `notes.txt` to `feature version` and commit it.
2. Check out `main`. Change `notes.txt` to `main version` and commit it.
3. Click **Merge into main...** on `feature`. The window warns "1 file(s) will conflict and need a choice:" and lists `notes.txt`.
4. Click **Merge**.
   - The toast reads "Merge has 1 conflict(s): choose a version for each file".
   - **Resolve Conflicts** opens by itself. Its top line reads "Merging feature into main".
   - The status bar button is red (`main · 1 conflict(s)`).
5. Click the button. The popup shows "Merging feature into main" under the search box, then **Resolve Conflicts...** and **Abort Merge...**. Hover `feature`: **Merge into main...** is greyed out, and its tooltip says a merge is in progress.
6. In Resolve Conflicts, click **Abort Merge...** at the bottom. A confirmation explains that the branch goes back to how it was before the merge. Click **Abort Merge**.
   - The toast reads "Merge aborted".
   - `notes.txt` reads `main version`.
   - The button reads `main` with no count.

## D. A conflicting merge, finished

1. Merge `feature` into `main` again, as in C3 and C4.
2. In Resolve Conflicts, select `notes.txt` and click **Take theirs**. The dialog reads "All conflicts resolved." with a **Commit...** button, and the button reads `main · merging` (yellow).
3. Open the Commit dialog (Ctrl+K).
   - A yellow banner reads "Merging feature into main: this commit completes the merge…", with **Abort Merge...** beside it.
   - The message box already holds "Merge branch 'feature' into main".
   - The file ticks are greyed out. Hover the **All** checkbox: the tooltip says Git commits every merged file.
   - **Discard** is greyed out.
4. Click **Commit**. The button reads `main`, `notes.txt` reads `feature version`, and the Git log shows the merge commit with two parents.

## E. Scenes and refusals

1. Check out `feature`. Open the main scene, move any object, save (**Ctrl+S**) and commit the scene. Check out `main`. Move the same object elsewhere, save and commit.
2. Merge `feature` into `main`. The preview lists the scene file as a conflict. Merge.
   - The project reloads and the scene opens normally, with **your** (main's) version: no conflict markers are loaded.
   - Take theirs on the scene file. The project reloads with feature's object position. Commit the merge.
3. **Uncommitted changes:** edit `notes.txt` without committing. In the popup, **Merge into** on any branch is greyed out, and the tooltip reads "Commit or discard your changes before merging." Discard the change in the Commit dialog.
4. **Unsaved scene:** move an object without saving. **Merge into** is greyed out, and the tooltip reads "Save your scenes, scripts and project settings first: this action rewrites project files." Save.
5. **A file in the way:**
   - Check out `feature`, create `extra.txt` with `theirs` and commit it.
   - Check out `main`, then create an untracked `extra.txt` with `mine` (do not commit it).
   - Merge `feature`. An error lists `extra.txt`. Nothing changed: `extra.txt` still reads `mine`, and the button shows no merge.

## Covered by tests

- `JGitMergeTest`, on real repositories:
  - a clean merge with two parents;
  - a fast-forward;
  - a conflicting merge, where the preview predicts the same conflicts and the scene keeps our version on disk;
  - abort restores HEAD, the status and every file, and keeps untracked files;
  - refusals change nothing: uncommitted changes, an untracked file in the way, merging a branch into itself, a detached HEAD, and Pull or Merge during a merge.
- `MergeFlowTest`:
  - the popup's refusal table, the Abort row, and Update refused during a merge;
  - the `merging` label on the branch button;
  - the session's merge preview;
  - the handler's toasts, project reloads and refusals.
- `MergeUiModelsTest`:
  - the confirmation text;
  - the locked Commit selection;
  - the merge message without Git's comment lines;
  - EN/FR strings.
