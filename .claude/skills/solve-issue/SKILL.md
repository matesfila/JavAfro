---
name: solve-issue
description: Solve a GitHub issue of this repo - fix a bug or implement a feature, test-first where it makes sense. Fixes the issue title's English, finds the cause (bug) or designs the change (feature), writes a failing test, makes it pass, reruns all tests, and after the user's OK commits as "#N - title" and explains the change in an English issue comment. Use when the user asks to solve, fix or implement GitHub issue #N.
---

# Solve a GitHub issue test-first

The user gives an issue number. The issue is a **bug** (fix it) or a **feature** (implement it). Shared
steps apply to both; items marked **Bug:** / **Feature:** apply to that type only. Work **test-first**: a
test must fail on the current code before the change is written, and pass after it (for features, see
the exception in step 5).

## Rules

- `gh` may not be on PATH: use `"/c/Program Files/GitHub CLI/gh.exe"` (Bash) or
  `& "C:\Program Files\GitHub CLI\gh.exe"` (PowerShell), always with `--repo matesfila/JavAfro`.
- Do only what you are sure about. When the issue leaves a behavior open (for example "should this other
  way to trigger it change too?"), ask with AskUserQuestion before coding it.
- Change only what the issue needs. Follow CLAUDE.md: a change to the rhythm format, note syntax, manifest
  or timing goes to **both** Java and web, with tests on both sides.
- **Language: English** for everything you write: code, comments, test names, commit messages and issue
  comments. Use Slovak only to edit a document or UI that is already in Slovak (for example
  `docs/TECHNICKA_DOKUMENTACIA.md`, `README.md`, UI strings): keep the language of what you edit.
- Never commit, push or comment on the issue before the user asks (step 8).

## Steps

1. **Read the issue:** `gh issue view N --json number,title,body,labels,comments,state`. The body may be
   in Slovak. Note everything that helps to reproduce or specify it: the steps, the cases where it
   happens and where it does not, and any data (code blocks, files, links, screenshots).
   **Decide the type** from the labels: `bug` → bug; `enhancement` or `suggestion` → feature (the labels
   that `todo-to-issues` sets). With no label, or when the text does not match the label, ask the user.
2. **Fix the title's English** with minimal changes (grammar, articles, word order), keeping its meaning:
   `gh issue edit N --title "..."`. Tell the user the old and the new title. Skip it if it is already correct.
3. **Understand it.**
   - **Bug: find the cause.** Read the code involved and explain the cause in a few sentences: why it
     happens, and why only in the cases the issue names (what do the failing cases have in common that
     the others do not?).
   - **Feature: design it.** Find the existing code to extend, decide whether Java, web or both need it
     (CLAUDE.md rules), and list the open decisions: behavior, UI, texts, config keys.
4. **Plan, and ask.** Present the cause (bug) or the design (feature), the planned change and the planned
   tests. Ask about every open decision before coding (see Rules).
5. **Red: write a failing test.**
   - **Bug:** reproduce the bug. Build the test from what the issue gives: follow its steps, and when it
     has data, use it unchanged (trim it to the part that matters, keeping details that may cause the
     bug, such as blank lines or a missing trailing newline). Otherwise build the smallest input that
     shows the problem. The test must fail **for the reason of the issue**.
   - **Feature:** test-first when the behavior can be stated exactly (parser, timing, note mapping,
     config validation, editor commands, playback rules): the test describes the new behavior and fails
     because it does not exist yet. For visual or exploratory UI work (layout, look, icons, a design that
     is still open), implement first, then add tests for the behavior before step 7. Tell the user
     which way you used and why.
   - Put the test next to the existing tests of that code: web `web/src/*.test.ts` (unit tests on
     `EditorState` / pure functions first, `App.test.ts` in jsdom for UI behavior), Java
     `src/test/java/...` (JUnit 4).
   - Run only that test and **show the user the failure output**:
     `cd web; npx vitest run src/<file>.test.ts -t "<name>"` or `mvn test -Dtest=<Class>#<method>`.
   - A failure from a typo, a wrong import or a setup error does not count: fix the test and run it again.
   - If it cannot be tested (for example it needs a real touch device), say why, and agree with the
     user on what to test instead before going on.
6. **Green: make the change,** then rerun the test from step 5: it must pass now.
7. **Run everything:**
   - web: `cd web; npm test` and `npm run build`;
   - Java (only if Java changed): `mvn test` (`JAVA_HOME` must point to JDK 25).

   Report the results honestly. If a test fails once and passes on rerun, say it is flaky and name it.
   Update the docs in the language of each document:
   - **Bug:** `docs/TECHNICKA_DOKUMENTACIA.md` when the architecture or behavior changes.
   - **Feature:** also the user docs: `README.md`, and `web/README.md` or
     `docs/NAVOD_PRE_ZACIATOCNIKOV.md` when they describe that area.

   Then report to the user: the cause or design, the changes, the red → green test run, the full test
   results, and what still needs a manual check (for example on the phone). **Wait.**
8. **Commit, push and comment** only when the user asks:
   - `git add` only the files of this change, then commit on `master` (no branch, no PR):
     ```
     #N - <issue title>

     <2-5 lines: only HOW it was done (functions, files, tests). More lines only for big tasks.>

     Co-Authored-By: <the attribution line from the system reminder>
     ```
   - `git push origin master`.
   - Post an issue comment **in English** (write the text to a UTF-8 file in the scratchpad, then
     `gh issue comment N --body-file <file>`):
     - **Bug:** **Cause:** the cause; **Fix** (`<short hash>`): what changed and where, the tests;
       what still needs a manual check.
     - **Feature:** **What was added** (`<short hash>`): what changed and where, the tests;
       **How to use it:** short user steps; what still needs a manual check.
   - Do not close the issue: the user closes it after their own check.
