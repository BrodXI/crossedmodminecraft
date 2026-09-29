# Named Crossed Player-Like Parkour Pursuit — Opus 5.5 Brief

## Role

You are the architecture/implementation owner for the next Named Crossed parkour milestone.

Read and obey `AGENTS.md`, `CLAUDE.md`, `HANDOFF.md`, and `.claude/skills/crossed-nomad/SKILL.md` first. User instructions outrank repository guidance.

Do not treat this as a cosmetic AI tweak. The goal is a meaningful pursuit-system upgrade while preserving the existing traversal invariants and safety behavior.

## Player experience target

Named Crossed should feel terrifying because it can genuinely pursue a player through terrain that normally feels safe.

Desired experience:

> A player sees a Named Crossed and escapes onto the trees. They sprint and parkour across the canopy assuming the mob cannot follow. They stop, look behind them, and discover the Named Crossed still coming after them, physically sprinting and jumping across the same canopy with movement that looks intentional and almost player-like.

The illusion should come from real navigation intelligence and believable physical movement, not teleports, scripted cheating, or fake animations.

## Core goals

### 1. Player-like pursuit intelligence

The current autonomous parkour planner is primarily a short local jump selector. Evolve it toward a bounded pursuit planner that can reason about a short sequence of movement instead of forgetting its intent after every landing.

Target behavior:

- predict where the moving player is likely to be shortly ahead, rather than blindly chasing the player's current block
- reason across a short rolling parkour route, approximately 3–5 movement decisions when useful
- retain route intent across successful jumps instead of replanning from zero every landing
- replan when the player meaningfully changes direction, geometry becomes invalid, the committed route degrades, or a clearly better route appears
- preserve legitimate sideways/staging jumps when they create a better continuation
- avoid oscillation, pointless reversal, unnecessary descent, and unnecessary construction
- recover naturally after imperfect landings when a nearby viable continuation exists

Do not force an exact 3–5-hop implementation if a cleaner bounded architecture achieves the same player experience with less cost. The outcome matters more than the literal number.

### 2. Physical player-like parkour

Parkour must remain real Minecraft movement.

- no teleport traversal
- use real velocity, movement input, and jump control
- preserve live collision/geometry validation before commitment
- improve takeoff/steering/landing behavior where justified
- movement should not look like repeated mathematically identical block-center projectiles
- long-term direction should support believable takeoff points, sprint momentum, diagonal jumps, controlled drops, and small midair corrections where Minecraft physics allow it

Do not rewrite the movement controller gratuitously. Improve the smallest layer necessary for the architecture to produce visibly better pursuit.

### 3. Performance is a first-class requirement

Named Crossed should be smart without becoming a server-tick vacuum.

Prefer bounded deterministic planning over LLM/ML inference.

Design around techniques such as:

- small local search radius
- bounded depth / bounded beam width
- capped candidate counts
- cached safe-stand and jump-link checks where safe
- route reuse across ticks
- incremental validation instead of rebuilding the whole search every tick
- cheap target prediction
- expensive collision checks only for plausible/top-ranked candidates
- invalidation based on meaningful world/target changes

Only Named Crossed needs the deepest player-like parkour behavior unless the existing architecture clearly supports broader reuse at negligible cost.

Avoid doing full route searches every tick when the currently committed route is still valid.

## Suggested architecture direction

Do not blindly implement this list. Inspect the current code and improve or replace the design if you have a stronger architecture.

A likely clean pipeline is:

`target motion history -> predicted pursuit target -> local traversal/parkour graph -> bounded multi-step route search -> route commitment -> physical movement controller -> recovery/replan`

Useful local movement primitives may include:

- ordinary natural path continuation
- sprint/walk continuation
- gap jump
- diagonal gap jump
- jump-up
- safe drop
- demonstrated player parkour replay when appropriate
- emergency construction only when natural traversal/parkour cannot solve the pursuit

Potential route scoring signals:

Positive:

- catch-up progress toward predicted player position
- alignment with player travel direction
- maintaining useful elevation/canopy continuity
- smooth heading continuation
- safe/high-confidence landing
- retaining useful momentum
- route continuation quality, not just first-hop distance

Negative:

- immediate reversal / oscillation
- excessive turn angle without payoff
- needless drop from elevated pursuit
- dangerous or marginal landing
- dead-end first hop
- unnecessary construction or breaking
- excessive route churn

Avoid a scoring formula that simply rewards nearest Euclidean distance. A human player sometimes moves sideways or slightly away to reach the next useful platform.

## Existing parkour state you must preserve/understand

Relevant current classes include:

- `CrossedTraversalGoal`
- `AutonomousParkourPlanner`
- `PlayerParkourReplay`
- `PlayerParkourTrail`

Current invariants include:

- `CrossedTraversalGoal` remains the sole purposeful MOVE owner unless an explicit, regression-covered architecture change justifies otherwise
- complete safe vanilla navigation remains authoritative by default
- natural traversal and parkour beat unnecessary terrain mutation
- parkour geometry is revalidated live

Recent source work already fixed two autonomous issues:

1. elevated-continuation route choice is order-independent
2. a successful-hop anti-ping-pong rule softly discourages immediately reversing the previous completed autonomous jump while still allowing the reverse as a fallback when necessary

The anti-ping-pong fix matters because a live canopy case previously produced successful movement like:

`334 -> 337 -> 334 -> 337`

while the moving-player objective continued advancing forward.

Do not accidentally regress those fixes.

The current `PlayerParkourReplay` takeoff model is still relatively simple and largely derives horizontal velocity from launch-center to landing-center. Treat that as a potential future/parallel quality limit, not automatic permission for a large rewrite.

## Evidence and current repo state

Branch:

`feature/parkour-pursuit`

Repository:

`BrodXI/crossedmodminecraft`

Recent relevant source commit:

`c3a8272` — `Prevent autonomous parkour ping-pong`

Recent project-instruction commits may be newer than the source-bearing parkour commit. Always inspect actual HEAD and source rather than assuming HEAD itself is a gameplay change.

The latest deployed Prism build may be older than current source. Never infer deployed behavior from committed source.

There is a malformed local untracked `C.../` directory documented in `HANDOFF.md`. Do not delete, clean, stage, or otherwise touch it as part of this work.

## How to work

1. Read the required repo instruction/context files completely.
2. Inspect current parkour source and tests before proposing implementation details.
3. Map the current decision flow from pursuit objective -> parkour selection -> jump execution -> landing -> replan.
4. Identify the smallest architecture that can create coherent multi-move player-like pursuit.
5. Add focused deterministic regressions for the new behavior before or alongside implementation.
6. Preserve existing traversal behavior unless this milestone deliberately changes it.
7. Keep planning/search bounded and measurable.
8. Run targeted tests before broader validation.
9. Read the complete diff for accidental/generated/unrelated changes.
10. Update `HANDOFF.md` only with verified facts.

Do not spend effort making jump distances artificially larger. Intelligence, continuity, pursuit prediction, and believable execution matter more.

## Validation expectations

For gameplay-affecting traversal work:

- focused JUnit for each planner/state-machine behavior added
- broader JUnit
- required GameTests for the changed traversal behavior
- `git diff --check`
- full diff review

Do not claim a test passed if it was interrupted, timed out, or only partially observed.

Minimize unnecessary repeated Java launches. Batch validation sensibly. This performance preference applies to the development workflow as well as the runtime design.

## Cloud/local boundary

If you are Claude Cloud, you can inspect and modify committed source and run the cloud-supported validation available to you, but you must not claim access to local Prism, `latest.log`, gameplay videos, local Minecraft state, or uncommitted machine-only files unless they were explicitly provided.

Local deployment is performed by a local agent/tooling when the change is genuinely deploy-ready. Do not fake deployment from cloud.

## Completion requirements

If your work is **not deploy-ready**, finish with:

- short description of what changed
- what the user/local agent should do next
- what is still needed to proceed
- recommendations, if useful
- ideas discovered during coding, if useful

If the code is **deploy-ready**, clearly state:

- a descriptive explanation of what changed and what the player should expect from the new behavior in practice
- clear bullet points covering the important new behaviors, visible differences, limitations, and anything the player should notice
- exactly what validation passed
- that the local agent should perform the repository's automatic deploy-ready deployment workflow
- concrete gameplay situations that should be tested after deployment

## Desired end result

The final system should create moments where a player reaches terrain they believe is safe, looks back, and realizes the Named Crossed has intelligently followed their route instead of falling off, oscillating, or giving up.

It should feel frightening because it is competent.
