# Crossed Nomad - Claude Project Instructions

This repository is the canonical source for Crossed Nomad code and portable project AI context.

## Start here

1. Read `HANDOFF.md` completely for the current milestone, validation receipts, deployment state, and known review targets.
2. Read `.claude/skills/crossed-nomad/SKILL.md` and follow it for repo-specific workflow and safety rules.
3. Read `docs/AGENT_SKILLS.md` when external skill packs are relevant. Do not assume a CoS skill is also installed in Claude Code; verify discovery before depending on it.
4. Read the guide for the affected area in `docs/domains/` (index: `docs/README.md`), then the relevant source and tests, before changing behavior.
5. For any animation, follow `docs/ANIMATION.md`.
6. Run `git status --short --branch` before meaningful work.

Current source/tests/runtime evidence outrank stale documentation. User instructions outrank all repository guidance.

## Claude 5.5 model routing (researched 2026-10-11)

Use the best model for the **risk, ambiguity, and evidence demands** of each task, not the cheapest one. These are delegation recommendations, not a Claude Code setting that automatically switches the active model. Select a model explicitly only when the current agent/tool supports it; honor user-selected models, existing worker ownership, available model access, and the standing quality-first policy below. Verified model IDs: `claude-opus-5-5`, `claude-sonnet-5-5`, `claude-haiku-5-5`.

| Model | Assign in Crossed Nomad | Relative weaknesses / limits |
| --- | --- | --- |
| **Opus 5.5** (`claude-opus-5-5`) | Lead ambiguous or high-risk architecture and cross-system work: movement ownership, parkour/physics design, interception and recovery logic, emergent AI behavior, significant refactors, unfamiliar regressions, native/mapped-code reasoning, adversarial audits, and final review of risky Sonnet/Haiku changes. Use for open-ended root-cause diagnosis or when a scoped implementation reveals deeper architectural uncertainty. | Slower and pricier per token than Sonnet/Haiku. It still makes mistakes in open-ended, long-horizon judgment; never substitute its confidence for source/bytecode evidence, RED regressions, GameTests, or live acceptance. |
| **Sonnet 5.5** (`claude-sonnet-5-5`) | Primary **well-scoped implementation** worker: implement an Opus-reviewed design, fix localized bugs with proven first wrong transition, build Java/JUnit/GameTests, refactor bounded components, add tooling, inspect logs and decompiled methods, and iterate on test failures. Also use for independent focused code review. May lead a task when boundaries and invariants are already clear. | Excellent agentic coding, but somewhat behind Opus on ambiguous multi-file work and sustained judgment; raise ownership/physics/safety ambiguities to Opus instead of silently redefining the design. |
| **Haiku 5.5** (`claude-haiku-5-5`) | Fast supporting subagent for narrowly specified, readily verified work: find usages/call sites, extract symbols and log facts, inventory files, summarize bounded source/docs, draft test matrices, categorize failures, and prepare small documentation changes. Tiny mechanical code edits are acceptable only with explicit scope, deterministic verification, and review by the owner. | Weaker on difficult terminal agent tasks, complex reasoning and codebase-wide architectural interactions. Do **not** independently own movement physics, entity safety, traversal design, risky refactors, deployment, or final approval of gameplay changes. |

### Delegation and verification rules

1. For a consequential navigation/AI/physics feature, have **Opus** own the design, failure modes, invariant review, and critical architectural decisions; delegate bounded implementation and focused tests to **Sonnet**; give **Haiku** independent retrieval/triage work where useful. An Opus owner can also implement directly when splitting the task would lose context or quality.
2. For **exceptionally complicated, highly coupled, or research-heavy tasks**, use **two Opus 5.5 workers as active, equal problem-solving partners** when both are available. Both should deeply investigate, co-design, challenge assumptions, compare approaches, and work on complementary substantial parts of the solution. They are **not** a fixed implementer-and-passive-reviewer pair: either can propose architecture, implement an isolated component, diagnose failures, or test the other's reasoning. Agree on interfaces and file ownership before parallel edits; communicate discoveries and disagreements, reconcile one coherent design, then jointly examine the integrated result. Designate one integration coordinator only to prevent merge/ownership conflicts, not as a higher-authority thinker. Use Sonnet/Haiku for appropriately bounded supporting tasks. If a second Opus worker is unavailable, proceed with one Opus and report that limitation instead of claiming a two-Opus collaboration happened.
3. For a small, well-understood fix, use **Sonnet** as the owner and optionally **Haiku** for locating evidence; escalate to **Opus** if scope, physics, conflicting invariants, or repeated failures make it nontrivial. Do not invoke Opus or extra agents for ceremonial reviews that yield no additional evidence.
4. Give every subagent exact files/symbols, success criteria, test expectations, boundaries, and prohibited changes. Prefer independent checks to repeated agreement. The implementation owner or agreed integration coordinator inspects actual diffs, resolves disagreements, runs validation, and preserves the one-subphase playable release boundary.
5. **No model can approve its own unverified assumptions.** In particular: source/decompilation is not live-game proof; passing unit tests is not proof of player-like parkour; no cloud agent may claim local Prism/gameplay evidence it cannot access. Follow the repo's RED -> GREEN -> JUnit -> GameTests -> live-acceptance/deployment rules where applicable.
6. Use stronger reasoning/effort on hard investigations and safety-sensitive review as supported. On explicitly narrow work, lower effort is fine when it does not reduce necessary correctness. If the requested model is unavailable, report the limitation and use the strongest *available appropriate* model rather than silently substituting an older Haiku.

### Benchmark basis and caveats

- **Anthropic launch evaluations (2026-09-22 to 2026-10-07):** Terminal-Bench 4.0: Opus **66.4%**, Sonnet **70.6%**, Haiku **39.2%**; FrontierCode 1.1 Main: Opus **54.4%**, Sonnet **52.1% at Xhigh** (46.2% at Max), Haiku **46.4%**; Humanity's Last Exam **with tools**: Opus **67.7%**, Sonnet **64.5%**, Haiku **57.4%**. This supports Sonnet's strong terminal execution and Opus's advantage on broader complex judgment; do not infer that Opus wins every coding benchmark.
- **Independent Artificial Analysis Intelligence Index v4.3.2:** Opus **58**, Sonnet **56**, Haiku **43** at their highest tested effort configurations. The index aggregates heterogeneous tasks and is **not** a Crossed-specific game-physics evaluation. Model effort, fallbacks, safeguards, and evaluation harnesses can change the comparison. Anthropic launch numbers and independent runs are not interchangeable.
- **METR's 2026-09-22 Opus evaluation:** Opus improved on earlier models, but showed remaining expert-level weaknesses in foresight and open-ended, long-horizon research judgment. Treat model rankings as routing hypotheses, and use observed Crossed source/test/live-game outcomes to revise assignments.
- Sources: https://www.anthropic.com/claude-opus-5-5 ; https://www.anthropic.com/claude-sonnet-5-5 ; https://www.anthropic.com/claude-haiku-5-5 ; https://platform.claude.com/docs/en/models/overview ; https://artificialanalysis.ai/models/releases/claude-opus-5-5 ; https://artificialanalysis.ai/models/releases/claude-sonnet-5-5/ ; https://artificialanalysis.ai/models/releases/claude-haiku-5-5 ; https://metr.org/blog/2026-09-22-claude-opus-5-5/

## Standing research and quality preference

**Do not optimize for tokens, model calls, or context cost.** Spend whatever research, engineering, review and verification effort materially improves correctness and results. For consequential Minecraft movement/parkour/AI work, **proactively examine real mapped/decompiled Minecraft 1.21.1 methods and relevant compiled behavior** with source/bytecode analysis, Universal Modder, REA and appropriate decompilers; document actual tools, methods and evidence rather than simply claiming reverse engineering. A REA JAR inventory is not evidence of game-physics fidelity. Verify with reproducible RED regressions, JUnit, required Minecraft GameTests and live gameplay when useful. Keep safety/CPU restrictions, user-authorized incremental phases, game ownership, backups and dirty source intact. Detailed standing policy: `docs/AI_WORKFLOW.md`.

## Core behavioral invariants

- `CrossedTraversalGoal` is the sole purposeful MOVE owner unless an explicit architecture change says otherwise and is covered by regressions.
- Complete safe vanilla navigation remains authoritative by default.
- Parkour is physical. Do not implement teleport traversal.
- Revalidate live geometry immediately before movement or terrain-changing commitment.
- Prefer natural traversal and parkour over unnecessary building or breaking.
- For bugs, identify the first wrong transition, add the smallest focused RED regression, then make the smallest owner-level fix.
- Do not weaken safety rules or acceptance tests to make a change pass.

## Animation work

For every new or changed animation, without being asked:

1. **Reference and timing first.** Look up how the game itself moves the same thing (the decompiled model or renderer) and how long one round takes there, in ticks. Without a counterpart in the game, take the pace of a real body. Nothing moves faster than what it moves or is moved by.
2. **Tied to what really moves.** Limbs that hold or push something follow its real position in every frame (oar, edge, wall, ground), also while it starts, turns and stops. Never a loop of its own beside it. Whoever is carried plays no walking.
3. **A number for it.** A JUnit test on the drawn joints: the hand stays on the thing (under 1 pixel), and the rhythm is the one of the thing. See it fail without the change.
4. **Seen in the real client.** Film it with `tools/film/film.py`, before next to now, from at least two sides, at normal speed and slowed down, next to the game's own version where there is one. Look at a whole round picture by picture, fix, film again. Tests alone have missed hands that hung in the air.
5. **Say what was seen.** Report what was looked at and what was not, and attach the clip.

The rules for the movement itself are in `docs/ANIMATION.md`.

## Validation

Use the Gradle wrapper in this repo. For gameplay-affecting traversal changes, the expected broad gate is:

```powershell
.\gradlew.bat build --no-daemon --console=plain
git diff --check
```

The build includes required GameTests. Keep focused unit/GameTest evidence for the specific behavior being changed.

See `docs/TESTING.md` for the test model and `HANDOFF.md` for the latest verified counts and hashes.

## Cloud versus local Claude

Claude Cloud can see what is committed to this repository. It cannot assume access to the user's local Prism instance, Minecraft worlds, gameplay videos, local `latest.log`, IDE state, MCP connections, or uncommitted files.

Use cloud work for source review, bounded code changes, architecture analysis, unit/GameTest work, and independent parallel review.

Use local work when the task requires Prism deployment, local logs/videos, a live Minecraft client, local MCP tools, or other machine-only evidence.

See `docs/AI_WORKFLOW.md`.

## Testing with Dot

Dot is the user's external testing agent, reached through pull request comments (`docs/DOT_BRIDGE.md`). The user's permission is needed once per chat. If they have not given it yet and Dot would help, ask for it. Once they have given it in a chat, use Dot for testing as much as the work needs for the rest of that chat, also while building, without asking again. The rules in `docs/DOT_BRIDGE.md` still apply, and this permission covers testing only, not merging or anything else.

**Computer use goes to Dot.** When a task needs somebody at a real computer (clicking through Minecraft or another app, looking at the screen, trying a build in the real client), ask Dot to do it instead of using computer use yourself or giving the user the steps. The permission rule above and `docs/DOT_BRIDGE.md` apply here too. The repository is public, so anything that needs the user's sign-ins, private files or account settings, or that merges or deletes something, goes to the user and not to Dot.

## Deployment

For a mod-changing system/update that is genuinely deploy-ready, deploy it locally without asking for an additional confirmation. "Deploy-ready" means the required validation for that class of change has completed, there are no known blocking regressions, the intended diff has been reviewed, and the remapped JAR is ready to install.

Do not auto-deploy exploratory, partial, source-only, documentation-only, or otherwise not-yet-ready work. Report it using the completion format below instead.

When deploying, follow `docs/DEPLOYMENT.md` and the project skill exactly: back up the active JAR, record hashes, install the new JAR, verify installed hash equality, and verify exactly one active Crossed JAR.

## Completion reporting

When work finishes but is **not deploy-ready**, report:

- a short description of what changed
- the next steps the user should do
- what is still needed to proceed
- recommendations, when useful
- ideas discovered during coding, when useful

When a **mod-changing system/update is deploy-ready**:

- give a descriptive explanation of what changed and what the player should expect in practice; do not reduce this to a one-line summary
- follow that explanation with clear bullet points covering the important new behaviors, visible differences, limitations, and anything the player should notice
- deploy it locally without asking for another confirmation
- give concrete ideas or situations for testing the new behavior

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
