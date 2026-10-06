# AI Workflow for Crossed Nomad

## Goal

The repository should contain enough portable context that a fresh coding agent can clone GitHub and understand the project without receiving a giant chat transcript.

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

Cloud agents should begin with `CLAUDE.md`, `HANDOFF.md`, and the project skill. They must not claim to have inspected Prism, local gameplay videos, local logs, or uncommitted files unless those artifacts were deliberately provided.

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

`HANDOFF.md` is the changing state ledger, not a dumping ground for every durable rule. After a substantial validated milestone, record:

- what changed,
- concrete regression/root cause evidence,
- validation counts,
- current commit/branch state,
- current deployment state and hashes,
- remaining risks and next target.

Stable rules should live in `CLAUDE.md`, the project skill, or the durable docs instead.
