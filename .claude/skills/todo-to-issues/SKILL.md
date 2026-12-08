---
name: todo-to-issues
description: Export open feat/sugg/bug tasks from docs/tasks/TODO.md to GitHub issues (English title, original Slovak text as the body) and remove them from TODO.md. Use when the user asks to export, move or push TODO.md tasks to GitHub issues.
---

# Export TODO.md tasks to GitHub issues

`docs/tasks/TODO.md` is for quick notes. Real tasks live in GitHub issues. This skill moves the open
`feat`, `sugg` and `bug` entries from TODO.md to GitHub issues. The helper script
`.claude/skills/todo-to-issues/export-issues.ps1` does all the exact text work, so the Slovak text is
never retyped by hand.

## Rules

- **Candidates** are the lines `- [] feat: …`, `- [] sugg: …` and `- [] bug: …`, plus the indented `  - …`
  sub-bullets right under them. Lines with other prefixes (`fix:` etc.), lines without a prefix, and
  `[x]` / `[?]` changelist items are notes: never export or change them.
- **Labels:** feat → `enhancement`, sugg → `suggestion`, bug → `bug`.
- **Title:** a short English title that translates the meaning of the task. Keep `???` when the task
  itself is unsure.
- **Body:** the original Slovak text after the prefix, plus the sub-bullets, unchanged. The script builds it.
- **Area:** propose one per task: `editor`, `sequencer`, `sampler`, `content` or `infrastructure` (build, CI,
  packaging, deploy, AI/dev tooling, licensing). Leave it empty when none fits. The script adds the issue to
  the GitHub Project "JavAfro Project" (number 2) and sets its single-select field `Area`.
- **Order:** all feat first, then all sugg, then all bug; inside each group, top to bottom as in TODO.md.
- Do not commit. The user commits when they ask.

## Steps

1. **Check gh.** Run `gh auth status` (if `gh` is not on PATH, use `& "C:\Program Files\GitHub CLI\gh.exe"`).
   If it is not logged in, ask the user to run `gh auth login --web` in their own terminal and stop.
   Setting the Area needs the `project` token scope. If it is missing, ask the user to run
   `gh auth refresh -h github.com -s project` and stop.
2. **Read** `docs/tasks/TODO.md` and find the candidates. If there are none, say so and stop.
3. **Write the plan** to a JSON file in the scratchpad (UTF-8), in the order above:
   ```json
   [
     { "line": 8, "text": "- [] feat: sys keyb moznost zavret krizikom vpravo hore",
       "label": "enhancement", "title": "Close the system keyboard with an X button",
       "area": "editor" }
   ]
   ```
   `line` is the 1-based line number of the entry's first line; `text` is that line copied exactly.
   `area` is optional; leave it out or empty for no area.
4. **Preview.** Run:
   ```powershell
   & ".claude\skills\todo-to-issues\export-issues.ps1" -Plan "<plan.json>" -Preview
   ```
   Show the user a table with the label, area, English title and Slovak body for each issue, plus any
   `POSSIBLE DUPLICATE` warnings. **Wait for the user's OK.** If they change titles or leave tasks out,
   update the JSON and preview again.
5. **Export.** Run the same command without `-Preview`. It creates the missing labels and the issues in
   plan order, sets the Area of each in the Project, then removes the exported entries (and any double
   blank lines this leaves) from TODO.md. If setting an Area fails, it only warns, and lists those issues
   at the end, so you can set them by hand.
   If one `gh issue create` fails, it stops, removes only the entries that were already exported, and
   reports the error.
6. **Report** the created issue numbers and links (the script prints `line → URL → title`) and what stayed
   in TODO.md.

## If the script stops

- `Line N changed since the plan was made`: TODO.md was edited after step 3. Read it again and rebuild the plan.
- `prefix … needs label …`: fix the label in the JSON.
- `area … is not one of …`: fix the area in the JSON.
- `Could not read Project …` / `has no 'Area' field`: check the token scope (step 1) and `-ProjectNumber`.
- For testing without GitHub, add `-NoGitHub` and `-TodoPath <copy of TODO.md>`: it only removes entries
  from that copy.
