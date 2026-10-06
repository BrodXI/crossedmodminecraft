# External Agent Skills for Crossed Nomad

This file records the external skill packs that are useful for Crossed development and how they should be used. It is portable project context, not proof that a particular machine or agent currently has every skill installed.

Before depending on one of these skills, verify that the current agent can actually discover/invoke it. Chat On Steroids currently uses repo-prefixed skill IDs so similarly named packages do not collide.

## Source repositories

- `https://github.com/rehan-remade/universal-modder`
- `https://github.com/abagames/agentic-gamedev-skills`
- `https://github.com/mike007jd/game-superpowers`
- `https://github.com/anthropics/skills`

## Current local Claude Code setup

The user's current local Claude Code environment was verified on 2026-10-02 from a fresh headless Crossed session. This section is a convenience snapshot and may become stale; verify discovery before depending on a skill.

Claude currently has these Crossed-relevant packs/skills available:

- `universal-modder:*` - all 10 Universal Modder skills.
- `gameplay-debugging-toolkit:*` - gameplay divergence, adversarial repair validation, coverage auditing, gameplay invariants, and turn-based verification.
- `agent-workflow-engineering:*` - semantic mutants, critique, dispatch, skill extraction, workflow gates, and workflow refinement.
- `context-compression`, `context-degradation`, `filesystem-context`, `long-horizon-prompting` - selected Context Engineering skills for long-running sessions.
- `pre-mortem`, `parallel-isolated-app-testing` - selected Carl Kibler skills for risky-change review and collision-safe parallel test execution.
- Existing Claude plugins such as Superpowers, JDTLS, Semgrep for Crossed, Context7, Code Review, PR Review Toolkit, Claude Security, Serena, Codex, and Memsearch remain available according to the local Claude configuration.

The fresh session discovered all 30 skills expected from the two external-skill setup passes and 97 skills total across Claude's full environment.

Game Superpowers (`gsp-*`) is deliberately **not installed in Claude Code**. Keep those audits/orchestration skills in Chat On Steroids; Claude's role is primary implementation work. Universal Modder's `fal` MCP is disabled only for the Crossed project while no `FAL_KEY` is configured.

Claude and CoS use different skill IDs for some of the same source material. Examples:

- CoS `/um-game-automation` -> Claude `universal-modder:game-automation`
- CoS `/agentic-localizing-game-state-divergence` -> Claude `gameplay-debugging-toolkit:localizing-game-state-divergence`
- CoS `/agentic-adversarially-validating-game-repairs` -> Claude `gameplay-debugging-toolkit:adversarially-validating-game-repairs`
- CoS `/agentic-auditing-gameplay-implementation-coverage` -> Claude `gameplay-debugging-toolkit:auditing-gameplay-implementation-coverage`
- CoS `/agentic-generating-semantic-game-mutants` -> Claude `agent-workflow-engineering:generating-semantic-game-mutants`

The local `CLAUDE.local.md` makes Claude the primary implementation worker while CoS owns high-level task intent, large-goal planning, video/log/live-Minecraft analysis, independent review, final live acceptance, and deployment unless a brief explicitly delegates one of those steps.

## Highest-value skills for Crossed

### Universal Modder (`um-*`)

All Universal Modder skills are useful enough to keep available, especially:

- `um-game-automation` - live Minecraft launch/input/screenshot/log automation and structured in-game agent bridges.
- `um-mod-any-game` - general mod-development workflow; use selectively because Crossed already has a mature Fabric/Gradle workflow.
- `um-game-recon` - environment/loader/version reconnaissance when runtime state is uncertain.
- `um-reverse-engineering` - decompilation/runtime inspection when ordinary source and mappings are insufficient.
- `um-mashup-mods` - cross-game integration patterns; usually reference-only for Crossed.
- `um-asset-pipeline`, `um-fal-assets`, `um-showcase-video`, `um-publish-mod`, `um-share-field-notes` - assets, demos, packaging, and durable field notes when those tasks arise.

For Crossed, `um-game-automation` should complement deterministic JUnit/GameTests, not replace them. Live-game evidence is strongest after a reproducible automated or deterministic regression exists.

### Agentic Gamedev (`agentic-*`)

Priority skills for traversal, parkour, pursuit, and other gameplay systems:

- `agentic-localizing-game-state-divergence` - find the first wrong gameplay state transition.
- `agentic-adversarially-validating-game-repairs` - attack a proposed fix with nearby edge cases.
- `agentic-auditing-gameplay-implementation-coverage` - find missing sibling scenarios and coverage gaps.
- `agentic-generating-semantic-game-mutants` - test whether regressions actually catch meaningful defects.
- `agentic-implementing-gameplay-invariants` - turn intended behavior into explicit invariants and tests.
- `agentic-evaluating-gameplay-balance` - telemetry-driven balance evaluation when the question is tuning rather than correctness.
- `agentic-maximizing-game-feel` - polish behavior after correctness is established.
- `agentic-stress-testing-game-concepts` - pressure-test mechanics against adversarial situations.
- `agentic-verifying-turn-based-games` - generally lower priority for Crossed, but useful as a verification-pattern reference.

Also available for workflow quality: `agentic-critiquing-own-response`, `agentic-dispatching-agent-work`, `agentic-exploring-game-design-space`, `agentic-extracting-agent-skills`, `agentic-extracting-spec-design-ladders`, `agentic-gating-by-blind-restoration`, `agentic-gating-expensive-batch-work`, `agentic-gating-intent-legibility`, and `agentic-refining-workflows-from-artifacts`.

### Game Superpowers (`gsp-*`)

Priority skills for broad audits, repair planning, and shipping confidence:

- `gsp-project-audit`
- `gsp-project-state-assessment`
- `gsp-repair-roadmap`
- `gsp-architecture-maintainability-audit`
- `gsp-mechanics-systems-audit`
- `gsp-mechanics-systems-design`
- `gsp-playability-verifier`
- `gsp-live-risk-audit`
- `gsp-production-readiness-audit`
- `gsp-scope-completeness-audit`
- `gsp-build-review`
- `gsp-build-strategy`
- `gsp-implementation-plan`
- `gsp-production-code`
- `gsp-production-feature`
- `gsp-live-patch`
- `gsp-rolling-supervisor`
- `gsp-spec-driven-planning`
- `gsp-subagent-build-loop`
- `gsp-orchestrator`
- `gsp-audit-scorecard`

Use these mainly for higher-level review and orchestration. They do not override Crossed's RED-first traversal workflow, ownership invariants, or deployment gates.

### Anthropic Agent Skills (`anthropic-*`)

The most relevant general-purpose skills are:

- `anthropic-skill-creator` - create or improve reusable project/agent skills.
- `anthropic-mcp-builder` - MCP integration work.
- `anthropic-claude-api` - Claude API integration/reference work.
- `anthropic-webapp-testing` - relevant when testing web tooling around the project, not Minecraft gameplay itself.

## Crossed usage order

For a gameplay defect, prefer this sequence:

1. Reproduce the real problem and identify the first wrong transition.
2. Add the smallest deterministic RED JUnit/GameTest regression.
3. Fix the owner-level logic without weakening an invariant.
4. Run focused validation, then the required broader gate.
5. Use adversarial/coverage skills to search for sibling failures.
6. Use live-game automation for Minecraft acceptance evidence when useful.
7. Use project/readiness audits before a large subsystem change or release-quality milestone.

The repository's own `AGENTS.md`, `CLAUDE.md`, `.claude/skills/crossed-nomad/SKILL.md`, current source/tests, and user instructions remain authoritative over generic external skill guidance.

## Availability note

Chat On Steroids and Claude Code have separate skill/plugin environments. A skill being available in CoS does not prove Claude Code has it, and vice versa. When CoS drafts a prompt for Claude that depends on one of these packages, it should explicitly tell Claude to verify discovery of that skill/plugin first or fall back to the repository-native workflow above.
