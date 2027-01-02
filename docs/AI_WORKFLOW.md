# AI Workflow for Crossed Nomad

## Goal

The repository should contain enough portable context that a fresh coding agent can clone GitHub and understand the project without receiving a giant chat transcript.

## Quality and efficient usage policy (2027-01-02)

These are standing user preferences for **Crossed Nomad** and future Chat On Steroids / Claude / coding-agent handoffs. They change the **depth and resource-allocation workflow**, not the navigation architecture or authorization to start another phase.

- **Maximize verified results per unit of usage.** Correctness, runtime quality and honest verification take priority. Read targeted source and historical sections, reuse valid findings, defer tools/skills until relevant, batch reads/tests, and avoid repeated context and long routine summaries. Preserve necessary investigation and validation.
- **Use the strongest appropriate investigation and verification methods.** Inspect current source, relevant existing work, previous receipts, and the actual installed/deployed artifact. Deliberately invest in specialist workers, external skills, adversarial review, decompilation and reverse engineering where they can improve confidence or uncover root causes. Use one or two focused workers for routine tasks; expand only for independent work or material risk, and honor explicit user preferences.
- **Proactively reverse engineer and, where useful, decompile the exact relevant game/mod code before making consequential movement, AI, or engine-behavior changes.** Work from Minecraft 1.21.1 Yarn/mapped sources and relevant engine bytecode/decompilation (e.g. `javap`, Vineflower, Ghidra as appropriate), Universal Modder and Reverse Engineer Anything (REA), instead of guessing physics constants, event/tick order, movement ownership, collisions, sprint impulse, or hidden engine behavior. For simple changes, use focused evidence rather than a pointless whole-game decompile. If a tool is unavailable, use a documented alternative and be candid.
- **Differentiate evidence clearly:** reading mapped/decompiled source, Java bytecode analysis, static REA JAR/ZIP integrity inspection, and *empirically testing movement in Minecraft* are different activities. A ZIP inventory does not establish behavioral fidelity; mapped source alone does not prove live results. Record exact inspected methods, versions, tool invocations and findings.
- **Prove the change with tests and the running game.** Find the first wrong transition, add focused RED regression tests when practical, check safety/neighboring conditions, run the necessary JUnit and required Minecraft GameTests, independently review high-risk changes, then perform actual gameplay or automated in-game acceptance where useful. A pass cannot be claimed for an unfinished test run.
- **Quality does not mean redundant or unsafe work.** Reuse verified prior findings instead of repeating identical studies that add no evidence; honor machine/CPU constraints, single GameTest-runner discipline, user permissions, installed-game ownership and no-redistribution rules, and preserve all dirty files, saves, backups and deployment checks. The project's one-subphase-at-a-time playable release boundary remains in force.

Practical default for complex Crossed movement work: **inspect current behavior → inspect exact mapped/decompiled vanilla code and existing compiled behavior → construct an explicit shared physics/ownership model → add a reproducible RED regression → implement the smallest correct owner-level change → stress/independently review → full tests → real-game acceptance and safe deploy → document evidence and known limits**.

## Canonical portable context

Commit these when they change:

- complete project source under `src/`,
- Gradle wrapper/build/configuration,
- tests and GameTest fixtures,
- `README.md`,
- `CLAUDE.md`,
- `HANDOFF.md`,
- `.claude/skills/crossed-nomad/SKILL.md`,
- durable architecture/testing/deployment docs under `docs/`.

## Keep local

Do not commit machine-specific or private state merely to make an agent more capable:

- `.claude/settings.local.json`,
- `.agents/` runtime/helper copies,
- API tokens, credentials, `.env` secrets,
- local MCP authentication/configuration,
- `.gradle/`, `build/`, IDE caches,
- `run/` worlds and server state,
- local logs,
- Graphify generated databases/reports,
- JFR/profiling captures unless deliberately sanitized and promoted to a durable report,
- gameplay videos unless intentionally publishing a small reproducible fixture/evidence asset,
- personal memory stores.

## Claude Cloud

Good uses:

- independent code review,
- architecture review,
- bounded source changes,
- unit/GameTest additions,
- performance/static-analysis review based on repository evidence,
- multiple independent review jobs in parallel.

Cloud agents should begin with the compact `CLAUDE.md` and shared `AGENTS.md`, then `HANDOFF.md`. Load the project skill and relevant domain documentation for the task, not the entire historical archive. They must not claim to have inspected Prism, local gameplay videos, local logs, or uncommitted files unless those artifacts were deliberately provided.

### Shortened command output (RTK)

Cloud sessions run Bash commands through [RTK](https://github.com/rtk-ai/rtk), which shortens their output. `.claude/settings.json` installs a pinned, checksum-verified version when a session starts (`.claude/hooks/rtk-install.sh`) and rewrites commands (`git status` becomes `rtk git status`). Without `CLAUDE_CODE_REMOTE=true`, so on a PC, both hooks do nothing.

- Use `./gradlew`; `sh ./gradlew` is not shortened. Gradle has its own filter, `.claude/hooks/rtk-filters.toml`, because RTK's drops failed GameTests and compiler errors. Runs with `-PgametestClasses`, soaks and benchmarks are not filtered.
- Lines are missing? `rtk recall <id>` (the id is in the output, at most the first 10 MiB are kept) or `rtk bypass <command>`. Commands that write to a file or a pipe are mostly left alone.
- To update RTK, change the version and both checksums (`checksums.txt` of the release) in `rtk-install.sh`.
- Threads of a claude.ai project skip repository hooks. There, the setup script of the cloud environment puts the same two hooks into `~/.claude/settings.json`.

## Local Claude / local coding agents

Use local execution when work depends on:

- Prism deployment,
- live Minecraft client behavior,
- local `latest.log`,
- local testing videos,
- IntelliJ/Gradle/other MCP integrations,
- uncommitted working-tree state,
- machine-specific debugging.

## Handoff discipline

`HANDOFF.md` is a bounded current checkpoint (roughly 1500 words maximum), not an accumulating historical ledger. After a substantial validated milestone, replace stale state and record:

- what changed,
- concrete regression/root cause evidence,
- validation counts,
- current commit/branch state,
- current deployment state and hashes,
- remaining risks and next target.

Archive superseded detailed evidence in dated, indexed files; retrieve only relevant sections. Stable shared rules live in `AGENTS.md`, model routing in `docs/MODEL_ROUTING.md`, operational procedures in the playbook and design in durable domain docs.
