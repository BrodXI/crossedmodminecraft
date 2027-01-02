# Crossed Nomad — Claude instructions

Read [AGENTS.md](AGENTS.md) once for shared rules and [HANDOFF.md](HANDOFF.md) for the current checkpoint. Open the relevant playbook/domain guide only when needed. Never load the whole historical handoff merely to start a chat.

## Usage-aware model routing

For routine development, use Sonnet 5.6 Medium when selectable; reserve Opus 5.6 and stronger effort for ambiguous architecture, hard debugging, coupled physics/AI changes, or critical review. Use one or two focused threads by default; parallelize only genuinely independent tasks with clear ownership. Honor requested models and verify availability. Never weaken necessary tests or independent verification to save usage. Reuse known evidence; avoid redundant context, full log dumps and repeated research.

## Working with Dot

Dot is Brandon's external testing agent; use the [documented PR-comment bridge](docs/DOT_BRIDGE.md). Obtain the user's testing permission once per chat if not already granted; afterward request relevant testing without repeated confirmation, including during development. Always tell Dot the pinned commit and acceptance criteria. Computer use/live client, local logs and installs go to Dot when permitted; cloud must not invent local evidence. Testing permission does not authorize public disclosure, merges, deletes, sign-ins or private settings access.

For deployment and completion, use the shared rules. Docs-only work needs no mod rebuild or install.
