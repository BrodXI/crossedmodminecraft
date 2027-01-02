---
name: crossed-nomad
description: "Use for repository work on Crossed Nomad Fabric 1.21.1: edits, debugging, tests, builds, deployment, traversal, pursuit, parkour, terrain changes, logs and gameplay."
---

# Crossed Nomad playbook

Follow [shared agent instructions](../../../AGENTS.md) and the compact [current checkpoint](../../../HANDOFF.md). Search only relevant historical receipts. Current Git, code, tests and verified installed/runtime evidence outrank the checkpoint. User instructions take precedence.

## Traversal and diagnosis

- Before significant physics, parkour, AI or movement changes, inspect the exact installed-version mapped/decompiled vanilla implementation and relevant mod bytecode when useful. Tools include Universal Modder, REA, `javap`, Vineflower and Ghidra. Validate physics constants, call/tick order, and execution/prediction parity; document exact evidence, not merely tool names.
- Real velocity + `JumpControl`, via `PlayerParkourReplay`; no teleport traversal. Planners (`AutonomousParkourPlanner`, `CrossedTerrainPlanner`) decide; `CrossedTraversalGoal` owns purposeful MOVE. Complete safe vanilla navigation is authoritative; parkour/building only when no complete safe route exists. Revalidate live geometry with `isParkourLinkPhysicallyValid` and safe-stand checks before committing. Do not tune constants to mask bugs or weaken safety.
- Reproduce → first wrong transition → focused RED regression → owner-level fix → GREEN → neighboring cases → diff review → required JUnit/GameTests → live acceptance when useful. Maintain single GameTest runner, preserve unrelated work and independently playable subphase.
- Use precise evidence: mapped/decompiled source is not live proof; REA ZIP/JAR inventory is not behavioral decompilation. Preserve necessary verification, but avoid duplicate full reads, repeated research, and verbose routine logs.

## Evidence and testing

- Local footage: `TESTING VIDS\`. If available, use gemini-video explicitly with `gemini-3.8-flash`; otherwise use suitable actual video analysis.
- Local log: `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\logs\latest.log`.
- Terrain debug: `/tag @e[type=crossed_nomad:named_crew_crossed,sort=nearest,limit=1] add crossed_nomad.terrain_debug`.
- Log prefixes: `ParkourTrailDebug` (recorded jumps), `ParkourReplayDebug` (APPROACH/TAKEOFF/STEER/COMPLETE/ABORT), `AutonomousParkourDebug` (SELECTED source=PLANNED|RETAINED, route/value/predicted target/checks, COMPLETE/ABORT, REPLAN reason), `NamedFallTrace` (GameTest falls). Discard contaminated movement evidence (player hits/knockback, stale Carpet fake-player state); re-record cleanly.
- If available use Gradle MCP `gradle` with `:test --tests <FQN>` and `query_build` TESTS/FAILURES rather than rerunning or dumping full consoles. Otherwise use the wrapper. Targeted tests → full `:test` → required `:runGameTest` when traversal changes. JUnit proves planner logic; GameTests prove in-world behavior. Incomplete or timed-out runs are not passes. Review diff for unrelated/debug/generated changes.
- Animation: follow [ANIMATION.md](../../../docs/ANIMATION.md), including timing reference, real contact and film-based review.

## Deployment

Use [DEPLOYMENT.md](../../../docs/DEPLOYMENT.md) and shared rules. Only deploy genuinely ready mod changes with required validation, reviewed diff and no blocking regressions. Never deploy exploratory, partial, docs-only or unverified work.
1. Build `:remapJar`; use `build\libs\crossednomad-<version>.jar`, not `-sources`.
2. Back up active Crossed JAR from `...\instances\crossed\minecraft\mods\` to `...\instances\crossed\crossed-nomad-backups\<timestamp>-<name>.jar`.
3. Record old SHA-256 (`Get-FileHash -Algorithm SHA256`); verify backup hash, remove the old active JAR, copy the new one.
4. Verify installed SHA-256 equals build artifact and exactly one Crossed JAR is active (both `crossednomad-*.jar` and old `crossed-nomad-*.jar` names count).
5. Never delete backups or redeploy identical bytes. Report old/new hashes and backup path. Do not assume HEAD equals installed state.

## Tool routing (on demand)

- JDTLS LSP / Serena: symbols, references, diagnostics; activate the Crossed project in Serena first. IntelliJ MCP (`mcp__idea__*`) if IDE endpoint is available.
- Gradle MCP: builds/tests and vanilla/Yarn sources (`read_dependency_sources`).
- Context7 `/websites/fabricmc_net_1_21_1` or `/fabricmc/fabric-api` for Fabric docs. Graphify for architecture/impact; update graph only if stale and needed. See [AGENT_SKILLS.md](../../../docs/AGENT_SKILLS.md).
- Use the [Dot bridge](../../../docs/DOT_BRIDGE.md) for local validation when authorized; no fabricated live evidence.

## Reporting and handoff

Report concise changes, exact completed evidence, limitations and concrete next steps. For deploy-ready work describe player-visible changes and offer practical test situations. Refresh only the verified current state in `HANDOFF.md`, archiving superseded detailed evidence rather than growing the startup file.
