---
name: implement
description: "Implement one ticket (or a small spec) end to end: test-first, checked, reviewed, committed and opened as a PR."
disable-model-invocation: true
---

Implement the ticket or spec the user names, usually `projects/<name>/docs/tickets/<NN>-<slug>.md`. One ticket per session, per branch, per PR. Two small tickets of the same kind (e.g. two lists of new types) may share one session and PR when the user names both.

## Before starting

1. Read the ticket, the project's spec in `projects/<name>/docs/`, `projects/<name>/GLOSSARY.md`, and any `CLAUDE.md` in the project. The root `AGENTS.md` rules apply throughout.
2. Check every ticket in **Blocked by** has status `done`. If any doesn't, stop and tell the user.
3. Pick the branch:
   - If the prompt names a branch (`scripts/next-tickets.sh` does), use it. In a fresh worktree whose branch has no commits of its own (`git log origin/main..HEAD` is empty), rename that branch instead of making a new one: `git fetch origin && git branch -m <name> && git merge --ff-only origin/main`. Don't create a second branch and delete the worktree's one: `git branch -D` stops the session for approval. Outside such a worktree, create the named branch from `origin/main`.
   - Otherwise work on the branch the session gave you (cloud sessions and `claude -w` worktrees come with one).
   - If there isn't one, create `<project-name>/<NN>-<slug>` from `origin/main`.
   - Don't switch branches in a checkout another local session may be using: on the home server, a parallel ticket runs in its own worktree (`claude -w <project>-<NN>`).

## Build

- Use /tdd at the seams agreed in the spec.
- Stay inside the areas the ticket's **Touches** lists. If the work needs to change another area, stop and tell the user: a parallel session may be working there.
- Run type checks and single test files regularly, using the commands in the project README. Run the full lint, type check and test suite at the end. All must pass before you commit.
- If the hand-written diff grows well past ~500 changed lines, stop and suggest splitting the ticket: nobody can review a 2,000-line PR properly.

## Finish

1. Run /verify-done on each acceptance criterion.
2. In the ticket file, tick only the acceptance criteria whose proof passed. Set status to `done` when all of them pass; a criterion that fails its proof stays unticked and the ticket stays `ready`, with the reason in the PR body. Status is only `ready` or `done`. Steps only the owner can do (a run on the server, a GitHub setting) stay on the ticket's **Owner steps** line and are repeated in the PR body; they don't hold the status back.
3. Update the project README and `.env.example` if anything they describe changed.
4. Stage files by name and check `git diff --cached --stat`: only files the ticket needs, no build output, downloaded tools, archives or binaries you didn't make on purpose. Commit with the project prefix: `<project-name>: <imperative summary>`.
5. Review the committed work. Every ticket gets a fresh reviewer with an empty context: if the change is big (roughly 400+ changed lines, or it changes core rules), run `/review-diff main` (both Standards and Spec reviewers — that covers most full-size tickets, which aim for ~500 lines, on purpose). For smaller tickets, run `/review-diff main --spec-only` (the Spec reviewer alone: one extra agent, not two, checking the diff against the ticket's acceptance lines and reporting only findings proved with a file and line or a failing command). Don't chase judgement-call nits. Fix what it finds and commit the fixes on top, with the same prefix. Either way, note which review ran for the PR's `Review:` line.
6. If the project has something to look at or play (a web page, a game), build it and publish the build as a private Artifact, with its asset files passed as supporting `files`. Put `▶ Try this version: <link>` as the PR body's second line, so the user can try it before merging. Republish to the same link after later pushes. If a file is over the 15 MB Artifact limit, write `▶ No Artifact preview (<file> is <size>)` instead: the home server builds no PR (see "Previews" in `docs/workflow.md`). Skip this for projects with nothing visual.
7. Push and open the **ticket PR as a draft** with /pr and `gh pr create --draft`. Show the user the test output and the PR link. Before pushing to an existing ticket PR, return it to draft with `gh pr ready <number> --undo` if ready. Remove any old `app-tested` label. Stop if either operation fails. After every push, including conflict fixes, test again and apply the label again.
   - The timer cannot see the app run itself. It uses the creation time of GitHub’s earliest check suite for the head SHA as the push time. The `app-tested` label event must come strictly later. A CI rerun does not change that time. Remove the label before pushing even if the commit was previously pushed elsewhere.
   - Known limit: the gate reads the earliest check suite GitHub made for the head SHA, so a SHA already pushed before (on another branch or in a closed PR) keeps that older push time.
   - Drive **every check the ticket lists in the running app**. For Android, use /verify-ricknotes on the emulator. For web, serve the built page and run Playwright against it. For other projects run the actual program. Use test data. Record the tested commit, actions, expected and observed results and evidence for each check in the PR body. Preserve the preview line.
   - A failed or pending check keeps the PR in draft without `app-tested`. Fix failures and rerun. If you cannot drive a step, finish every other check, leave that step unticked and add a separate line `Needs owner: <step> — <why>` to the body. Apply `needs-owner` and confirm it with `gh pr view <number> --json labels`. Keep the draft open for the owner.
   - Only after **every listed check passes in the running app at this head** and the evidence is in the PR body, verify `gh pr view <number> --json headRefOid` matches the tested commit. Apply `app-tested` and confirm it before `gh pr ready <number>`. Stay in draft on any failure or head change.
   - Create missing labels with `gh label create <label>`. Apply a label with `gh api -X POST repos/{owner}/{repo}/issues/<number>/labels -f 'labels[]=<label>'`. Remove a stale one with `gh api -X DELETE repos/{owner}/{repo}/issues/<number>/labels/app-tested`. Adding an existing label again won't record a new application.
8. Get the PR green and mergeable: fix merge conflicts by merging `main` in (never force-push) and fix failing CI, including the `ci-gate` check. Never merge it yourself. The timer merges eligible ticket PRs. The owner reviews and merges the rest.
   - Local session: `gh pr checks <number> --watch --fail-fast` (one command that returns when CI finishes, not an event stream), and `gh pr view <number> --json mergeable` for conflicts. Once ready, green and mergeable, tell the user and stop; they resume the session for review comments.
   - Cloud session, big change (the step 5 threshold): watch with `subscribe_pr_activity` until it is merged or closed, and answer review comments.
   - Cloud session, small change: don't subscribe, since every GitHub event is re-read for the rest of the session. After step 7, tell the user the PR is open and stop; they resume the session if CI fails or they leave comments.
9. Deploy, if the project has `deploy/update-site.sh` and the user says the PR is merged: a local session on the home server runs it, then checks the live URL with `curl -I` as the project README says. A cloud session can't reach the server, so it tells the user to run it.

Never weaken, skip or delete a test to make it pass. If you can't get it green, say what's failing.
