---
name: crossed-nomad
description: Use when working in the Crossed Nomad Fabric 1.21.1 mod repository - editing, debugging, testing, committing, or deploying anything, especially Named Crew Crossed traversal, pathfinding, parkour, pursuit, terrain building/breaching, GameTests, latest.log debug receipts, gameplay testing videos, or the Prism instance JAR.
---

# Crossed Nomad Playbook

Operational rules for this repo. `HANDOFF.md` is the history/state reference; read it when project history, the current milestone, or deployed state matters. User messages override both.

**Source of truth:** `HANDOFF.md` records known state, but it can go stale. When it conflicts with the working tree, git state, source, test results, or live deployment evidence, investigate the discrepancy. Once verified, current evidence is authoritative.

## Standing quality-first / reverse-engineering requirement (2026-10-11)

- The user explicitly chose **maximum quality regardless of token consumption**. Do not cut analysis, decompilation, relevant agents/skills, code review or tests to save tokens. Use the depth that materially improves the result; avoid only redundant work that adds no evidence.
- Before significant physics, parkour, AI or Minecraft movement changes, proactively inspect the **exact installed-version mapped/decompiled vanilla implementation and relevant mod bytecode** when helpful, with Universal Modder, REA, `javap`, Vineflower or Ghidra as appropriate. Verify physics constants, call/tick order and existing execution/prediction parity rather than assuming.
- Differentiate (1) mapped source/decompilation, (2) bytecode/static reverse engineering, (3) artifact-integrity inspection, and (4) actual GameTest/live Minecraft outcomes. Do not claim a tool performed a deeper analysis than it did. Record useful evidence/method names in the durable docs and test the first wrong state transition.
- Do not weaken existing world-physics, safety, single MOVE owner, no duplicate GameTest runner, authorized sub-phase, saved-world or guarded backup/deployment requirements. Full policy: `docs/AI_WORKFLOW.md`; available external skills: `docs/AGENT_SKILLS.md`.

## Before meaningful edits

1. `git status --short --branch` and `git diff --stat`. Dirty and untracked files may be the user's in-progress work.
2. Deployed state can be ahead of committed state. Never assume HEAD equals what runs in Prism; compare against the SHA256 recorded in `HANDOFF.md`.
3. Never `git reset --hard`, `git clean`, `git checkout -- <path>`, `git stash`, or overwrite files you did not change. Leave unrelated dirty work exactly as found.

## Traversal invariants (non-negotiable)

- Complete safe vanilla navigation is the current authoritative default. Parkour and building are only for when no complete safe route exists. Never override this priority incidentally inside an unrelated fix. Changing it requires an explicit architectural decision or direct user instruction, plus focused regression coverage.
- `CrossedTraversalGoal` is the sole purposeful MOVE owner. Planners (`AutonomousParkourPlanner`, `CrossedTerrainPlanner`, …) decide; traversal moves.
- No teleport-based traversal. Movement is real velocity + `JumpControl`, executed through `PlayerParkourReplay`.
- Revalidate against the live world immediately before executing a link or modifying terrain (`isParkourLinkPhysicallyValid`, safe-stand checks).
- Prefer natural traversal (walk, jump, parkour) over placing or breaking blocks.
- Never weaken geometry/safety rules or acceptance GameTests to get a demo passing.
- Never tune planner constants to mask a bug. Find the owner of the wrong decision.

## Traversal regression workflow

1. Reproduce the problem.
2. Identify the **first** wrong transition; later symptoms are consequences.
3. Add the smallest focused regression and watch it fail (RED).
4. Fix the owner-level logic that made that transition.
5. Run the focused test.
6. `git diff --check`
7. Run the relevant JUnit tests, then the broader `:test`.
8. When traversal behavior changes, run the required GameTests (`:runGameTest`).
9. Read the full diff for unrelated or accidental changes (generated files, stray dirs, debug edits).
10. If the resulting mod-changing update is genuinely deploy-ready, deploy it automatically using the deployment procedure below. If it is not deploy-ready, do not install it.

## Evidence workflow

gameplay video + `latest.log` debug receipts → first wrong transition → focused regression → small fix.

- Videos: `TESTING VIDS\`. Analyze with gemini-video and pass `gemini-3.8-flash` explicitly.
- Log: `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\logs\latest.log`
- Enable debug: `/tag @e[type=crossed_nomad:named_crew_crossed,sort=nearest,limit=1] add crossed_nomad.terrain_debug`
- Prefixes: `ParkourTrailDebug` (recorded player jumps), `ParkourReplayDebug` (APPROACH/TAKEOFF/STEER/COMPLETE/ABORT), `AutonomousParkourDebug` (SELECTED with `source=PLANNED|RETAINED`, route, value, predicted target and check counts; COMPLETE/ABORT; REPLAN with reason), `NamedFallTrace` (GameTest fall tracing).
- Discard contaminated evidence: a player hitting Named (knockback), or stale Carpet fake-player state. Re-record cleanly instead.

## Testing discipline

- Use Gradle MCP: `gradle` with `:test --tests <FQN>` first, then query results with `query_build` (kind `TESTS` / `FAILURES`) rather than rerunning or reading console dumps.
- Targeted tests before full `:test`; full `:test` before `:runGameTest`.
- JUnit (`src/test`) proves planner logic. GameTests (`src/gametest`) prove in-world behavior. Say which one you ran.
- Interrupted, timed-out, or partially read runs are **not** passes. Report the exact count seen (e.g. `N/M passed`) or say it did not finish.

## Deployment

Auto-deploy a mod-changing system/update once it is genuinely deploy-ready: required validation for the change has completed, no known blocker remains, the intended diff has been reviewed, and a remapped JAR is ready. Do not auto-deploy exploratory, partial, source-only, docs-only, or otherwise incomplete work.

1. Build the remapped JAR with `:remapJar`. The artifact is `build\libs\crossednomad-<version>.jar`, not `-sources`.
2. Back up the active JAR from `...\instances\crossed\minecraft\mods\` to `...\instances\crossed\crossed-nomad-backups\<timestamp>-<name>.jar`.
3. Record the old SHA256 (`Get-FileHash -Algorithm SHA256`).
4. Verify the backup hash, remove the old JAR from `mods\`, then copy in the new JAR. The names can differ, so copying alone does not replace it.
5. Verify the installed SHA256 equals the build artifact's.
6. Verify exactly one Crossed JAR is active in `mods\`, counting both `crossednomad-*.jar` and the old name `crossed-nomad-*.jar` (used until 2026-12-27). Never leave both in place.
7. Never delete backups. Never redeploy an identical JAR. Report the old/new hashes and the backup path.

## Completion reporting

When finished work is not deploy-ready, tell the user:

- what changed, briefly
- what they should do next
- what is still needed to proceed
- recommendations, if any
- useful ideas discovered during implementation, if any

When a mod-changing update is deploy-ready, first give a descriptive explanation of what changed and what the player should expect in practice. Follow that explanation with clear bullet points covering the important new behaviors, visible differences, limitations, and anything the player should notice. Then deploy it without asking again and provide useful gameplay situations to test.

## HANDOFF.md maintenance

After a substantial **validated** milestone, update the affected factual parts of `HANDOFF.md`: architecture changes, regression fixes that change documented behavior, test counts, new validated live evidence, commits, deployments, and deployed JAR hashes. Write only what has been verified. Planned or speculative behavior is never written as existing. Keep history there, not in this skill.

## Tool routing

- JDTLS LSP and Serena: Java symbols, references, diagnostics and navigation when the tools are available. Activate the Crossed project in Serena before making project-specific symbol calls.
- IntelliJ MCP (`mcp__idea__*`): IDE inspections, call analysis, refactoring and debugger/run configurations when IntelliJ is open and its local MCP endpoint is reachable. An offline IDE endpoint is not a blocker for the other tools.
- Gradle MCP: builds, tests, and vanilla/Yarn sources (`read_dependency_sources`).
- Context7 `/websites/fabricmc_net_1_21_1` or `/fabricmc/fabric-api` for Fabric docs. Graphify for architecture and impact; run `graphify update .` if the code graph predates major source changes. See `docs/AGENT_SKILLS.md` for verified integrations and known limitations.
