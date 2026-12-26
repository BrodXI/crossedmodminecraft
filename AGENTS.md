# Crossed Nomad - Agent Project Instructions

This repository is the canonical source for Crossed Nomad code and portable project AI context.

## Start here

1. Find the affected domain in `docs/README.md` and read only the relevant document. `HANDOFF.md` is a very large history ledger: when milestone, validation or deployment state matters, list its headings and read the first, last and relevant sections instead of the whole file.
2. Read `.claude/skills/crossed-nomad/SKILL.md` and follow it for repo-specific workflow and safety rules.
3. Read `docs/AGENT_SKILLS.md` when using or prompting external agent skill packs such as Universal Modder, Agentic Gamedev Skills, Game Superpowers, or Anthropic Skills.
4. Read the relevant source and tests before changing behavior.
5. Run `git status --short --branch` before meaningful work.

Current source/tests/runtime evidence outrank stale documentation. User instructions outrank all repository guidance.

## Standing research and quality preference

**Quality is unconstrained by token usage.** Do not reduce research depth, reverse engineering, specialist-worker use, tests, or independent review merely to preserve tokens, model calls or context cost. Prioritize the best verified solution. For substantive engine/physics/parkour/AI changes, **proactively inspect and, when helpful, decompile or reverse engineer the exact relevant Minecraft 1.21.1 code** using mapped sources, compiled bytecode, Universal Modder, REA and suitable decompilers. Name the tools and exact engine methods examined; do not equate REA ZIP inventory with behavioral decompilation or live physics verification. Follow evidence with RED tests, complete JUnit/GameTests and meaningful in-game checks. Reuse valid research to avoid redundant work, preserve machine/safety constraints and keep the independently playable phase boundary. The detailed persistent policy is in `docs/AI_WORKFLOW.md`.

## Core behavioral invariants

- `CrossedTraversalGoal` is the sole purposeful MOVE owner unless an explicit architecture change says otherwise and is covered by regressions.
- Complete safe vanilla navigation remains authoritative by default.
- Parkour is physical. Do not implement teleport traversal.
- Revalidate live geometry immediately before movement or terrain-changing commitment.
- Prefer natural traversal and parkour over unnecessary building or breaking.
- For bugs, identify the first wrong transition, add the smallest focused RED regression, then make the smallest owner-level fix.
- Do not weaken safety rules or acceptance tests to make a change pass.
- Preserve unrelated local/dirty work. Never use destructive cleanup to make the repository look tidy.

## Validation

Use the Gradle wrapper in this repo. For gameplay-affecting traversal changes, the expected broad gate is:

```powershell
.\gradlew.bat build --no-daemon --console=plain
git diff --check
```

The build includes required GameTests. Keep focused unit/GameTest evidence for the specific behavior being changed.

See `docs/TESTING.md` for the test model and `HANDOFF.md` for the latest verified counts and hashes.

Avoid unnecessary repeated Java/Gradle/Minecraft runs. Batch validation where practical and use lighter source/log inspection first when it can answer the question.

## Cloud versus local agents

Cloud agents can see what is committed to this repository. They cannot assume access to the user's local Prism instance, Minecraft worlds, gameplay videos, local `latest.log`, IDE state, MCP connections, or uncommitted files.

Use cloud work for source review, bounded code changes, architecture analysis, unit/GameTest work, and independent parallel review.

Use local work when the task requires Prism deployment, local logs/videos, a live Minecraft client, local MCP tools, or other machine-only evidence.

See `docs/AI_WORKFLOW.md`.

## Completion reporting

When work finishes but is **not deploy-ready**, report:

- a short description of what changed
- what steps the user should do next
- what is still needed to proceed
- recommendations, when useful
- ideas discovered during coding, when useful

When a **mod-changing system/update is deploy-ready**:

- give a descriptive explanation of what changed and what the player should expect in practice; do not reduce this to a one-line summary
- follow that explanation with clear bullet points covering the important new behaviors, visible differences, limitations, and anything the player should notice
- deploy it locally without asking for another confirmation
- give concrete ideas or situations for testing the new behavior

## Deployment

For a mod-changing system/update that is genuinely deploy-ready, deploy it locally without asking for an additional confirmation.

"Deploy-ready" means:

- the required validation for that class of change has completed
- there are no known blocking regressions
- the intended diff has been reviewed
- the remapped JAR is ready to install

Do not auto-deploy exploratory, partial, source-only, documentation-only, or otherwise incomplete work.

When deploying, follow `docs/DEPLOYMENT.md` and the project skill exactly:

1. build the remapped JAR
2. back up the active Prism JAR
3. record the old SHA256
4. install the new JAR
5. verify the installed SHA256 equals the build artifact
6. verify exactly one active Crossed JAR
7. never delete backups or redeploy an identical JAR just to reconstruct history

## Repository hygiene

Portable project context belongs in GitHub. Machine-specific/private state does not.

Tracked AI/project context includes:

- `AGENTS.md`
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
