# Crossed Nomad — shared agent instructions

This is the canonical repository for the Fabric Minecraft 1.21.1 mod. Explicit user instructions and current source, Git state, and verified runtime evidence take precedence over stale notes.

## Start and scope

- Check `git status --short --branch` and `git diff --stat` before meaningful work. Preserve unrelated dirty/untracked work; never use destructive cleanup, reset, checkout, stash, or overwrite to make the working tree tidy.
- Read the short [HANDOFF.md](HANDOFF.md) once for the current checkpoint. Retrieve **only relevant** historical entries from its linked archive, not the complete archive. Read the affected domain guide ([index](docs/README.md)), source, and tests.
- Load the [Crossed playbook](.claude/skills/crossed-nomad/SKILL.md) when editing, testing or deploying the mod. Consult [external skills](docs/AGENT_SKILLS.md) only as needed and verify actual tool access.
- Keep work in independently playable, authorized phases. Coordinate file ownership before using parallel workers. Respect CPU/resource restrictions and a single GameTest runner.

## Engineering and evidence

- Optimize for verified results per unit of usage: reuse findings, search targeted symbols/sections, batch reads and tests, keep routine summaries compact; spend more effort only where it materially reduces risk. Never omit necessary verification for savings.
- For consequential engine, AI, physics or parkour work, examine the exact Minecraft 1.21.1 mapped/decompiled implementation and relevant compiled behavior. Record exact methods, tools and findings; artifact inventory, static analysis, game tests and live gameplay are distinct evidence. See [AI workflow](docs/AI_WORKFLOW.md).
- `CrossedTraversalGoal` is the sole purposeful MOVE owner unless explicitly redesigned and regression-tested. Safe complete vanilla navigation remains authoritative. Use real physical player-like parkour, not teleportation. Revalidate live geometry before executing movement or terrain changes. Prefer natural traversal over building or breaking.
- Find the first wrong transition, reproduce it, add a focused RED regression, fix its owner, and verify GREEN plus neighboring behavior. Don't weaken safety or tests, or tune constants to mask a bug.
- Use the repository Gradle wrapper: focused tests first, relevant JUnit and required GameTests, then broad gate for gameplay-affecting traversal (`./gradlew build --no-daemon --console=plain` or `.\gradlew.bat build --no-daemon --console=plain`); `git diff --check` and review the actual diff. See [testing](docs/TESTING.md). Report exact completed counts and failures; interrupted runs are not passes.
- For animation changes follow [animation standards](docs/ANIMATION.md): reference actual game/model timing; bind limbs to real contacts, not independent loops; regression-test joint/contact error (under one pixel) and timing, and see that test fail without the change; film the real client before next to now, and next to the game's own version where there is one, from at least two angles, normal and slowed, and inspect it frame by frame; fix and film again. Do this for every new or changed animation without being asked. Report what was looked at and what was not, and attach the clip. No claim of live validation from source or tests alone.

## Cloud, local and delivery

- Cloud may use committed code, bounded implementation, architecture, unit/GameTests and review. It cannot assume local Prism, videos, logs, MCPs, uncommitted files or installed artifact access.
- Use local evidence for game play, installs and machine-only problems. See [Dot bridge](docs/DOT_BRIDGE.md) and [AI workflow](docs/AI_WORKFLOW.md). Authorization for testing does not authorize merging or source edits.
- For a genuinely deploy-ready mod change (required tests passing, blockers resolved, reviewed diff, remapped artifact), deploy locally as previously authorized under [deployment](docs/DEPLOYMENT.md): verified backup first; old/new SHA-256 recorded; replace old JAR; verify installed hash and exactly one Crossed JAR; never delete backups or redeploy identical bytes. Do not install exploratory, partial, docs-only or unverified changes.
- Report concise evidence, limits and relevant next steps. For deploy-ready changes describe player-visible behavior, important differences, limitations and playtest ideas.
- Commit portable source, tests, docs and project instructions. Exclude private/local settings, secrets, agent memory, build/Gradle/IDE caches, worlds, local logs, generated Graphify data and gameplay videos unless deliberately approved as sanitized evidence.

## Keep context optimization consistent

On every feature or fix, update the affected domain docs and `docs/README.md` routes (system, source entry points, tests), and refresh the bounded checkpoint only if state changed. Archive superseded detailed receipts; never reintroduce full-history startup reads, duplicate rules or sprawling always-loaded files. Review these limits before closing each PR.
