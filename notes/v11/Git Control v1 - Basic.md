# Git Control v1 - Basic

## Scope

- **Features:** `git commit` and `git push` for ArkIV data
- **Target:** v11

## Assumptions

These apply to v11 only, because my local device already handles them. Future versions will handle them properly.

The user has already:

- installed git
- initialised a `.git` folder inside `assets/data`
- connected it to a remote (GitHub, GitLab, etc.) with the upstream branch set

> **Future:** ArkIV will create the `.git` in `assets/data` itself if it is missing.

## Activation

| Action      | Menu bar          | Key bind (same as IntelliJ) |
|-------------|-------------------|-----------------------------|
| Commit data | Git → Commit data | `Ctrl + K`                  |
| Push data   | Git → Push data   | `Ctrl + Shift + K`          |

## Flow

### Checks, in order

1. `assets/data/.git` exists. If not, stop, so git never falls back to a parent repo.
2. Save any unsaved data.
3. Check for uncommitted changes and unpushed commits.

### What happens

| Uncommitted | Unpushed | Commit data                    | Push data                 |
|-------------|----------|--------------------------------|---------------------------|
| No          | No       | Pop-up: *No changes to commit* | Pop-up: *Nothing to push* |
| Yes         | No       | **Commit** dialog              | **Commit & Push** dialog  |
| No          | Yes      | Pop-up: *No changes to commit* | **Push** dialog           |
| Yes         | Yes      | **Commit** dialog              | **Commit & Push** dialog  |

## Dialogs

| Dialog        | Buttons               | Contents                                                                       |
|---------------|-----------------------|--------------------------------------------------------------------------------|
| Commit        | Commit, Cancel        | Changed registers, editable message                                            |
| Commit & Push | Commit & Push, Cancel | Changed registers, editable message, any earlier unpushed messages (read-only) |
| Push          | Push, Cancel          | Unpushed commit messages (read-only)                                           |

- **Changed registers:** a read-only list.
- **Default message:** names the changed registers, e.g. `Update: Work, Ideas`.
- **Message box:** expandable, supports multiple lines. The action button is disabled if the message is empty.

## Success pop-ups

- *Data committed*
- *Data pushed to remote*
- *Data committed and pushed to remote*

## Errors

Errors appear in a pop-up terminal that looks native to ArkIV.

- Output only, with a **Close** button.
- Shows git's error message.
- If the commit succeeds but the push fails, say so: *Committed, push failed*.
- If the remote is ahead, pull manually. ArkIV never force pushes.

## While git is running

- The close button is disabled.
- Alt+F4, taskbar close and any Exit menu item are blocked too.
- A second commit or push cannot be started.
- A timeout kills a hung git process and re-enables closing.

## Implementation notes

- Run git off the EDT (`SwingWorker`).
- Stage with `git add -A`, so new and deleted registers are included.
- Pass the message through `git commit -F -`.
- Set `GIT_TERMINAL_PROMPT=0` and `GIT_SSH_COMMAND="ssh -o BatchMode=yes"` so nothing waits for input.
- Use `redirectErrorStream(true)`, read output while git runs, and judge success by exit code.
- A killed commit can leave `.git/index.lock`. Delete it once no git process is running.

## To verify

- [ ] Does ArkIV write the JSON on every change, or only on close?