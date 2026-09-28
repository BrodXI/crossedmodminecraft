# Crossed Nomad - Claude Project Instructions

This repository is the canonical source for Crossed Nomad code and portable project AI context.

## Start here

1. Read `HANDOFF.md` completely for the current milestone, validation receipts, deployment state, and known review targets.
2. Read `.claude/skills/crossed-nomad/SKILL.md` and follow it for repo-specific workflow and safety rules.
3. Read the relevant source and tests before changing behavior.
4. Run `git status --short --branch` before meaningful work.

Current source/tests/runtime evidence outrank stale documentation. User instructions outrank all repository guidance.

## Core behavioral invariants

- `CrossedTraversalGoal` is the sole purposeful MOVE owner unless an explicit architecture change says otherwise and is covered by regressions.
- Complete safe vanilla navigation remains authoritative by default.
- Parkour is physical. Do not implement teleport traversal.
- Revalidate live geometry immediately before movement or terrain-changing commitment.
- Prefer natural traversal and parkour over unnecessary building or breaking.
- For bugs, identify the first wrong transition, add the smallest focused RED regression, then make the smallest owner-level fix.
- Do not weaken safety rules or acceptance tests to make a change pass.

## Validation

Use the Gradle wrapper in this repo. For gameplay-affecting traversal changes, the expected broad gate is:

```powershell
.\gradlew.bat build --no-daemon --console=plain
git diff --check
```

The build includes required GameTests. Keep focused unit/GameTest evidence for the specific behavior being changed.

See `docs/TESTING.md` for the test model and `HANDOFF.md` for the latest verified counts and hashes.

## Cloud versus local Claude

Claude Cloud can see what is committed to this repository. It cannot assume access to the user's local Prism instance, Minecraft worlds, gameplay videos, local `latest.log`, IDE state, MCP connections, or uncommitted files.

Use cloud work for source review, bounded code changes, architecture analysis, unit/GameTest work, and independent parallel review.

Use local work when the task requires Prism deployment, local logs/videos, a live Minecraft client, local MCP tools, or other machine-only evidence.

See `docs/AI_WORKFLOW.md`.

## Deployment

Do not deploy merely because code is ready. Deployment is a separate action and requires an explicit user request.

When deployment is authorized, follow `docs/DEPLOYMENT.md` and the project skill exactly: back up the active JAR, record hashes, install the new JAR, verify installed hash equality, and verify exactly one active Crossed JAR.

## Repository hygiene

Portable project context belongs in GitHub. Machine-specific/private state does not.

Tracked AI/project context includes:

- `CLAUDE.md`
- `HANDOFF.md`
- `.claude/skills/crossed-nomad/SKILL.md`
- durable docs under `docs/`

Do not commit:

- `.claude/settings.local.json`
- `.agents/`
- Gradle/build/IDE caches
- runtime worlds or logs
- Graphify generated output
- gameplay videos
- API keys, tokens, credentials, or personal memory stores
