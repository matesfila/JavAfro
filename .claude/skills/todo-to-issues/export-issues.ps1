<#
.SYNOPSIS
  Exports chosen feat/sugg/bug entries from docs/tasks/TODO.md to GitHub issues and removes them from TODO.md.

.DESCRIPTION
  The plan is a JSON array, one item per task, in the order the issues should be created:
    [{ "line": 8, "text": "- [] feat: ...", "label": "enhancement", "title": "English title" }]
  "line" is 1-based, "text" is the exact current first line of the entry (checked before anything is done).
  The issue body is the text after the "feat: "/"sugg: "/"bug: " prefix plus the indented "  - " sub-bullets,
  taken verbatim from TODO.md.

.PARAMETER Preview
  Only print what would be created and flag existing issues with the same body. Changes nothing.

.PARAMETER NoGitHub
  Test only: skip GitHub and just remove the planned entries from the TODO file.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Plan,
    [switch]$Preview,
    [string]$TodoPath,
    [string]$Repo,
    [switch]$NoGitHub
)

$ErrorActionPreference = 'Stop'
$utf8 = New-Object System.Text.UTF8Encoding $false
$prefixLabels = @{ feat = 'enhancement'; sugg = 'suggestion'; bug = 'bug' }
$labelColors = @{ enhancement = 'a2eeef'; suggestion = 'c5def5'; bug = 'd73a4a' }
$taskPattern = '^- \[\] (feat|sugg|bug): (.*)$'
$subBulletPattern = '^\s+- '

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path
if (-not $TodoPath) { $TodoPath = Join-Path $repoRoot 'docs\tasks\TODO.md' }
$TodoPath = (Resolve-Path $TodoPath).Path

$previousOutputEncoding = [Console]::OutputEncoding
[Console]::OutputEncoding = $utf8

function Get-GhPath {
    $cmd = Get-Command gh -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $path = Join-Path $env:ProgramFiles 'GitHub CLI\gh.exe'
    if (Test-Path $path) { return $path }
    throw 'GitHub CLI (gh) was not found. Install it: winget install --id GitHub.cli -e'
}

function ConvertTo-NativeArg([string]$value) {
    # Windows PowerShell 5.1 does not escape embedded quotes for native commands; PowerShell 7.3+ does.
    if ($PSVersionTable.PSVersion -lt [version]'7.3') { return $value -replace '"', '\"' }
    return $value
}

function Get-NormalizedBody([string]$body) {
    if ($null -eq $body) { return '' }
    $lines = ($body -replace "`r`n", "`n") -split "`n" | ForEach-Object { $_.TrimEnd() }
    return ($lines -join "`n").Trim()
}

try {
    # --- Read TODO.md and the plan -------------------------------------------------------------
    $raw = [System.IO.File]::ReadAllText($TodoPath, $utf8)
    $newline = if ($raw.Contains("`r`n")) { "`r`n" } else { "`n" }
    $lines = $raw -split "`r?`n"

    $parsed = ConvertFrom-Json ([System.IO.File]::ReadAllText((Resolve-Path $Plan).Path, $utf8))
    $items = @($parsed | ForEach-Object { $_ })
    if ($items.Count -eq 0) { throw 'The plan is empty.' }

    # --- Validate every item before doing anything ----------------------------------------------
    $seen = @{}
    $tasks = foreach ($item in $items) {
        $lineNo = [int]$item.line
        if ($lineNo -lt 1 -or $lineNo -gt $lines.Count) { throw "Line $lineNo is outside $TodoPath." }
        if ($seen.ContainsKey($lineNo)) { throw "Line $lineNo is in the plan twice." }
        $seen[$lineNo] = $true
        $first = $lines[$lineNo - 1]
        if ($first -cne [string]$item.text) {
            throw "Line $lineNo changed since the plan was made.`n  plan: $($item.text)`n  file: $first"
        }
        if ($first -notmatch $taskPattern) { throw "Line $lineNo is not an open feat/sugg/bug task: $first" }
        $prefix = $Matches[1]
        $bodyLines = @($Matches[2])
        if ($prefixLabels[$prefix] -ne $item.label) {
            throw "Line ${lineNo}: prefix '$prefix' needs label '$($prefixLabels[$prefix])', the plan has '$($item.label)'."
        }
        if ([string]::IsNullOrWhiteSpace($item.title)) { throw "Line ${lineNo}: the title is empty." }
        $indices = @($lineNo - 1)
        $k = $lineNo
        while ($k -lt $lines.Count -and $lines[$k] -match $subBulletPattern) {
            $bodyLines += $lines[$k]
            $indices += $k
            $k++
        }
        [pscustomobject]@{
            Line    = $lineNo
            Label   = [string]$item.label
            Title   = ([string]$item.title).Trim()
            Body    = ($bodyLines -join "`n")
            Indices = $indices
        }
    }
    $tasks = @($tasks)

    $gh = $null
    if (-not $NoGitHub) {
        $gh = Get-GhPath
        Push-Location $repoRoot
        try {
            & $gh auth status *> $null
            if ($LASTEXITCODE -ne 0) { throw 'gh is not logged in. Run "gh auth login" in a terminal first.' }
            if (-not $Repo) { $Repo = (& $gh repo view --json nameWithOwner -q .nameWithOwner) }
        } finally { Pop-Location }
        if ($LASTEXITCODE -ne 0 -or -not $Repo) { throw 'Could not find the GitHub repository.' }
    }

    # --- Preview ---------------------------------------------------------------------------------
    if ($Preview) {
        $existing = @()
        if (-not $NoGitHub) {
            $json = & $gh issue list --repo $Repo --state all --limit 1000 --json number,title,body,state
            if ($LASTEXITCODE -ne 0) { throw 'gh issue list failed.' }
            $existing = @((ConvertFrom-Json ($json -join "`n")) | ForEach-Object { $_ })
        }
        "Repository: $(if ($Repo) { $Repo } else { '(GitHub skipped)' })"
        "TODO file:  $TodoPath"
        ''
        $n = 0
        foreach ($task in $tasks) {
            $n++
            "$n. [$($task.Label)] $($task.Title)   (TODO.md line $($task.Line))"
            foreach ($bodyLine in ($task.Body -split "`n")) { "     | $bodyLine" }
            $normalized = Get-NormalizedBody $task.Body
            foreach ($issue in $existing) {
                if ((Get-NormalizedBody $issue.body) -ceq $normalized) {
                    "     POSSIBLE DUPLICATE: #$($issue.number) ($($issue.state)) $($issue.title)"
                }
            }
            ''
        }
        return
    }

    # --- Create the issues -----------------------------------------------------------------------
    $exported = @()
    $failure = $null
    $tempDir = Join-Path ([System.IO.Path]::GetTempPath()) ('todo-to-issues-' + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $tempDir | Out-Null
    try {
        if (-not $NoGitHub) {
            $labelJson = & $gh label list --repo $Repo --limit 1000 --json name
            if ($LASTEXITCODE -ne 0) { throw 'gh label list failed.' }
            $haveLabels = @((ConvertFrom-Json ($labelJson -join "`n")) | ForEach-Object { $_.name })
            foreach ($label in ($tasks | ForEach-Object { $_.Label } | Select-Object -Unique)) {
                if ($haveLabels -notcontains $label) {
                    & $gh label create $label --repo $Repo --color $labelColors[$label] | Out-Null
                    if ($LASTEXITCODE -ne 0) { throw "Could not create the label '$label'." }
                }
            }
        }
        $n = 0
        foreach ($task in $tasks) {
            $n++
            if ($NoGitHub) {
                "$($task.Line)`t(GitHub skipped)`t$($task.Title)"
                $exported += $task
                continue
            }
            $bodyFile = Join-Path $tempDir ('{0:D3}.md' -f $n)
            [System.IO.File]::WriteAllText($bodyFile, $task.Body + "`n", $utf8)
            $url = & $gh issue create --repo $Repo --label $task.Label --title (ConvertTo-NativeArg $task.Title) --body-file $bodyFile
            if ($LASTEXITCODE -ne 0) {
                $failure = "gh issue create failed for TODO.md line $($task.Line) ($($task.Title))."
                break
            }
            "$($task.Line)`t$url`t$($task.Title)"
            $exported += $task
        }
    } finally {
        Remove-Item -Recurse -Force $tempDir -ErrorAction SilentlyContinue
    }

    # --- Remove the exported entries from TODO.md ------------------------------------------------
    if ($exported.Count -gt 0) {
        $remove = @{}
        foreach ($task in $exported) { foreach ($i in $task.Indices) { $remove[$i] = $true } }
        $kept = New-Object System.Collections.Generic.List[string]
        $lastKept = -1
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($remove.ContainsKey($i)) { continue }
            $removedBetween = $lastKept -ge 0 -and ($i - $lastKept) -gt 1
            $doubleBlank = $kept.Count -gt 0 -and $lines[$i].Trim() -eq '' -and $kept[$kept.Count - 1].Trim() -eq ''
            if ($removedBetween -and $doubleBlank) { $lastKept = $i; continue }
            $kept.Add($lines[$i])
            $lastKept = $i
        }
        [System.IO.File]::WriteAllText($TodoPath, ($kept -join $newline), $utf8)
        "Removed $($exported.Count) entries from $TodoPath."
    }
    if ($failure) { throw $failure }
} finally {
    [Console]::OutputEncoding = $previousOutputEncoding
}
