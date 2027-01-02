# Crossed Nomad — Claude instructions

@AGENTS.md

The line above loads the shared rules ([AGENTS.md](AGENTS.md)) into every session; keep it an import, a plain link is not loaded. Read [HANDOFF.md](HANDOFF.md) for the current checkpoint. Open the relevant playbook/domain guide only when needed. Never load the whole historical handoff merely to start a chat.

## Models and usage

Before choosing a model or handing work to other agents, follow [model routing](docs/MODEL_ROUTING.md). Honor requested models and verify availability. Parallelize only independent tasks with clear ownership. Never weaken necessary tests or independent verification to save usage. Reuse known evidence; avoid redundant context, full log dumps and repeated research.

## Working with Dot

Dot is the user's external testing agent; use the [documented PR-comment bridge](docs/DOT_BRIDGE.md). Obtain the user's testing permission once per chat if not already granted; afterward request relevant testing without repeated confirmation, including during development. Always tell Dot the pinned commit and acceptance criteria. Computer use/live client, local logs and installs go to Dot when permitted; cloud must not invent local evidence. Testing permission does not authorize public disclosure, merges, deletes, sign-ins or private settings access.

For deployment and completion, use the shared rules. Docs-only work needs no mod rebuild or install.
