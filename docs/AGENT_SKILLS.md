# External Agent Skills for Crossed Nomad

This file records the external skill packs that are useful for Crossed development and how they should be used. It is portable project context, not proof that a particular machine or agent currently has every skill installed.

Before depending on one of these skills, verify that the current agent can actually discover/invoke it. Chat On Steroids currently uses repo-prefixed skill IDs so similarly named packages do not collide.

## Source repositories

- `https://github.com/rehan-remade/universal-modder`
- `https://github.com/abagames/agentic-gamedev-skills`
- `https://github.com/mike007jd/game-superpowers`
- `https://github.com/anthropics/skills`

## Verified local Claude Code setup (2026-11-07)

- Claude Code `2.1.319` was confirmed current by `claude update`. The official marketplace and 15 other configured marketplaces were refreshed.
- For Crossed, project-local overrides enable `serena`, `context7`, `jdtls-lsp`, and `semgrep` even where the user-wide defaults disable them. `claude plugin list` confirms they are enabled.
- Project-local review plugins: `code-review` 1.0.1, `pr-review-toolkit` 1.0.1, `gameplay-debugging-toolkit` 0.1.2, `agent-workflow-engineering` 0.1.1, and `codex` 1.0.6. User-level `superpowers` was updated to 7.0.2; `universal-modder` and `claude-security` remain available.
- `graphifyy[mcp]` 0.9.103 and its Claude skill are installed. `graphify update .` indexed the current dirty working tree into `graphify-out/graph.json` (5,902 nodes, 24,276 edges, 209 communities). Rebuild after substantial source changes; 61 auto-named communities may need optional relabeling, and Groovy extraction reported a `build.gradle` syntax warning. Graphify is a guide to code relationships, not a substitute for reading source.
- `claude mcp list` confirms Graphify, Gradle, Gemini Video, Serena, Context7, Semgrep and the other active project MCP integrations connect. IntelliJ MCP is unavailable if the IDE's `127.0.0.1:64342` endpoint is not running; JDTLS and Serena are available for code navigation without it. Universal Modder's `fal` MCP remains intentionally disabled until configured.
- A fresh headless Claude Code session successfully called Graphify `graph_stats` and returned 5,902 nodes / 24,276 edges after project-local permission rules were added for Graphify's read-only inspection commands. `git diff --check` passed; no gameplay source was changed as part of this tool setup.
- Claude's October skill inventory below is historical. In particular, the old `context-compression`/Carl Kibler entries and Memsearch should not be presumed installed today. Check the live plugin/skill list before invoking them. Claude Code and Chat On Steroids maintain separate plugin environments.
- Four locally available skills have also been installed into Claude's own skill directory: `context-compression`, `filesystem-context`, `long-horizon-prompting`, and `parallel-isolated-app-testing`. The old `context-degradation` and `pre-mortem` names are not currently installed, so `CLAUDE.local.md` uses directly available review practices instead.

## Historical local Claude Code setup (2026-10-02)

The following inventory was verified on 2026-10-02 from a fresh headless Crossed session. It is kept as a historical snapshot; verify discovery before depending on any entry.

That session reported these Crossed-relevant packs/skills:

- `universal-modder:*` - all 10 Universal Modder skills.
- `gameplay-debugging-toolkit:*` - gameplay divergence, adversarial repair validation, coverage auditing, gameplay invariants, and turn-based verification.
- `agent-workflow-engineering:*` - semantic mutants, critique, dispatch, skill extraction, workflow gates, and workflow refinement.
- `context-compression`, `context-degradation`, `filesystem-context`, `long-horizon-prompting` - selected Context Engineering skills for long-running sessions.
- `pre-mortem`, `parallel-isolated-app-testing` - selected Carl Kibler skills for risky-change review and collision-safe parallel test execution.
- That session also reported Superpowers, JDTLS, Semgrep for Crossed, Context7, Code Review, PR Review Toolkit, Claude Security, Serena, Codex, and Memsearch. Some were subsequently removed or disabled and have since been restored selectively as recorded above.

The 2026-10-02 session discovered 30 skills from the two external-skill setup passes and 97 total skills. These counts are not a claim about the current environment.

Game Superpowers (`gsp-*`) is deliberately **not installed in Claude Code**. Keep those audits/orchestration skills in Chat On Steroids; Claude's role is primary implementation work. Universal Modder's `fal` MCP is disabled only for the Crossed project while no `FAL_KEY` is configured.

Claude and CoS use different skill IDs for some of the same source material. Examples:

- CoS `/um-game-automation` -> Claude `universal-modder:game-automation`
- CoS `/agentic-localizing-game-state-divergence` -> Claude `gameplay-debugging-toolkit:localizing-game-state-divergence`
- CoS `/agentic-adversarially-validating-game-repairs` -> Claude `gameplay-debugging-toolkit:adversarially-validating-game-repairs`
- CoS `/agentic-auditing-gameplay-implementation-coverage` -> Claude `gameplay-debugging-toolkit:auditing-gameplay-implementation-coverage`
- CoS `/agentic-generating-semantic-game-mutants` -> Claude `agent-workflow-engineering:generating-semantic-game-mutants`

The local `CLAUDE.local.md` makes Claude the primary implementation worker while CoS owns high-level task intent, large-goal planning, video/log/live-Minecraft analysis, independent review, final live acceptance, and deployment unless a brief explicitly delegates one of those steps.

## Standing orchestration preference

**User update (2026-10-11): Do not care about token consumption when deciding depth of analysis or agent/tool usage.** Quality, root-cause confidence, completeness and verification come first. Proactively use relevant installed skills and specialist agents when they materially improve correctness, diagnosis, implementation quality or validation. Do not wait for the user to name a skill that is already clearly applicable. Use as many justified reviews and tools as needed; avoid meaningless duplication but never reject worthwhile work because it consumes tokens.

**Reverse engineering and decompilation are now proactive quality checks for consequential Minecraft motion, engine, AI and modding changes**, not just emergency fallbacks. Check the exact version's mapped vanilla source and bytecode; use local decompilers (e.g. `javap`, Vineflower, Ghidra), REA's actual supported analysis and Universal Modder's relevant workflows as appropriate. Independently compare game semantics to Crossed execution/simulation and prove behavior in JUnit/physical GameTests. Label each kind of evidence truthfully; static JAR inspection is not game-physics decompilation. See `docs/AI_WORKFLOW.md`.

Two external coding workers are explicitly approved for selective use through Chat On Steroids when available:

- **GPT-6.1 Sol via native Codex CLI** - use for bounded implementation work, independent repo-wide analysis, refactors, test generation, and adversarial code review where a second strong coding path adds value.
- **Claude Opus 5.5 via Claude Code CLI** - use for difficult design/reasoning reviews, adversarial analysis, alternate implementations, and complex debugging where its perspective is likely to improve the result.

Do **not** impose a token, context-cost or model-call budget on work quality. Invoke Codex, Opus or CoS workers whenever their expected review value justifies it. Avoid duplicate work that produces no new evidence, but not because tokens are scarce. For high-risk or high-complexity gameplay changes, use independent review before final deployment when practical.

## Highest-value skills for Crossed

### Universal Modder (`um-*`)

All Universal Modder skills are useful enough to keep available, especially:

- `um-game-automation` - live Minecraft launch/input/screenshot/log automation and structured in-game agent bridges.
- `um-mod-any-game` - general mod-development workflow; use selectively because Crossed already has a mature Fabric/Gradle workflow.
- `um-game-recon` - environment/loader/version reconnaissance when runtime state is uncertain.
- `um-reverse-engineering` - proactively inspect exact engine implementation/bytecode and runtime behavior when it improves substantive modding or movement fidelity; do not stop at guesses or superficial ZIP inventory.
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
