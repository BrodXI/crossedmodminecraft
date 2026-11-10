# Crossed Nomad: Shared Player Movement Recorder V2

**Status:** Historical approved architecture; V2 implementation, independent player-route planning, full validation and guarded Prism deployment completed 2026-10-12. Actual delivered scope, test evidence, hashes and known limitations: `docs/PLAYER_MOVEMENT_RECORDER_V2_CARPET_RELEASE_2026-10-12.md`. This design alone did not authorize deployment; the user subsequently explicitly requested full implementation and live verification.
**Date:** 2026-10-12
**Target:** Minecraft Java 1.21.1 / Fabric; Named Crew first.
**Requested outcome:** Record more useful player motion at low server cost, so Crossed recognizes jumps, sprinting, landings, reversals and other traversal while **planning its own physically achievable routes, not repeating the player's exact path**.

## 1. Established behavior and design assumptions

The user wants:

- A substantial improvement to player movement recording, including more jumps and a richer movement history.
- Better prediction and parkour choices without appreciable server lag, including with multiple pursuing Named Crew.
- Crossed to recognize what the player *could* traverse, but choose its **own** route, including shortcuts, rather than replaying an exact sequence of the player's inputs or waypoints.
- Preservation of Minecraft gravity, collision, navigation ownership, genuine observed-target information, and safety near unsupported edges.
- An independently testable, incrementally deployable migration using actual Minecraft GameTests and Carpet dedicated-server scenarios.

Design decisions proposed for review: one bounded, transient server-side recorder per *actively tracked* player (not per pursuer); per-mob visibility/observation authorization; classification of completed movement events; separately queried bounded prediction and terrain-backed parkour evidence; preserve the existing physical executors and route planners.

**Explicit exclusions:** no client keylogging; no client mod/network protocol changes; no raw movement input replay; no teleport movement; no saved movement recordings in world NBT; no autonomous route-planner rewrite, new archetype behaviors, Phase 5, new sensory abilities, or globally visible hindsight. This proposal does not automatically authorize deployment.

## 2. Evidence from the current codebase

- `PlayerParkourTrail` is currently owned by each `CrossedTraversalGoal`. It retains eight recent `Link` records for 100 ticks, only for qualifying airborne launch-to-landing trajectories. The observed player UUID is part of its instance state.
- `PursuitTargetPredictor` is another per-goal object, with 16 recent position samples, a recent velocity estimate and an intercept capped at four blocks of lead. Its own observation chronology is independent from `PlayerParkourTrail`.
- `CrossedTraversalGoal.observeParkourPlayer` samples position/grounding inside pursuit AI execution and feeds both structures. It may be called in several movement paths, with the trail already guarding same-tick duplicate samples. AI tick visibility is not equivalent to a centralized end-of-server-tick recording sequence.
- `CrossedTraversalGoal` currently consumes trail links in `tryStartParkourReplay` and `demonstratedParkourStands`, while predictions feed V3 A*, autonomous parkour, 4B interception, route retention and run-up reversal. Converting the recorder therefore touches interfaces shared by several existing features.
- `AutonomousParkourPlanner`, `PlayerParkourReplay`, `CrossedRouteWorldView` and many tests construct or accept `PlayerParkourTrail.Link` directly, including **synthetic autonomous** links. Do not globally replace this type during recorder migration. Use an adapter at the observed-evidence boundary; preserve other consumers and the existing route executor.
- `TraceManager` already demonstrates this repo's server-tick lifecycle and multiplayer player iteration pattern. Actual event ordering relative to player physics/mob AI must be verified with exact mapped Minecraft 1.21.1 code and focused GameTests before choosing the registration point; stale-but-consistent one-tick snapshots are preferable to mixing incomplete ticks.
- The prior Carpet edge test established that following a player off a tall, unsupported runway is dangerous. The later narrow edge fence and certified safe descent behavior are required **regression invariants**, not mere suggestions.

## 3. Considered architectures

| Architecture | Advantages | Problems | Decision |
|---|---|---|---|
| Enlarge existing per-mob trail and predictor buffers | Low initial change, less risk | Duplicates all history per mob; still separate, incomplete timelines | Reject as long-term architecture |
| Per-mob full-fidelity continuous movement recording | Simple observer isolation | Processing, memory and classification multiply with pursuer count | Reject |
| **Shared per-player snapshots and classified events plus per-mob evidence permissions** | Single authoritative timeline per tracked player, O(players) capture, event reuse, bounded per-mob decisions | Requires careful observation isolation and migration adapters | **Choose** |

## 4. Component boundaries

```text
ServerPlayerEntity state, sampled once at a known server-tick boundary
    |
    v
PlayerMovementRecorderService (per-MinecraftServer transient registry)
    +-- PlayerMovementTrack: 256-frame ring, 64-event ring
    +-- PlayerMovementClassifier: pure state machine, one pass per new frame
    +-- Lifetime/cache control: active targets, server/dimension identity, TTL
    |
    v
MovementHistoryView (read-only, limited, age/identity/epoch checked)
    |
    +-- PursuitMovementObservation (per Named Crew):
    |     maintains already-authorized sight/target intervals and cursors
    |     permits only witnessed motion; never reads unobserved history
    |
    +-- PursuitTargetPredictor adapter:
    |     estimates current course / turning / bounded future intercept
    |
    +-- ObservedParkourLinkAdapter:
          converts verified witnessed jump events into existing
          PlayerParkourTrail.Link values when relevant
          |
          v
 Existing CrossedTraversalGoal (only purposeful MOVE owner)
    +-- CrossedRoutePlanner / AutonomousParkourPlanner
    +-- PlayerParkourReplay / CrossedMovementKit
    +-- live collision, support, terrain and landing revalidation
```

Interfaces stay **pull-based**: the recorder publishes immutable evidence; it cannot call `navigation.startMoving`, steer a mob, trigger construction, or supply an automatically executable path. Consumers request a small bounded window at existing route-decision points, not once per mob every world tick.

### 4.1 Recorder service and sampling

- Register a server-thread-only transient service at one deterministic server tick callback with a single registration guard; clear state on server stop. Verify sample ordering against Minecraft physics before choosing `END_SERVER_TICK` versus another eligible event. Never read or mutate recording structures off-thread.
- Create a track only when a valid player becomes a potentially observed pursuit target (or explicitly enabled diagnostics). A newly tracked player starts **without backfilled historic events**.
- Deduplicate by player UUID, server/dimension identity and monotonically increasing tick. Sample only online, loaded, non-spectator entities; reject invalid references. Stop/expire capture when nobody has a legitimate tracking interest. A bounded inactive retention can keep data for a brief reacquisition, but per-mob observation permissions still apply.
- Capture world/dimension key, server tick, exact position/velocity, yaw or travel heading, normalized supported feet pose, on-ground, sprinting, crouching, jumping/rising state, fluid/swimming, climbing, gliding, riding, and relevant collision flags. Derive velocity from verified successive samples when the engine's velocity isn't a reliable proxy; do not infer pressed keys.
- Use fixed-capacity array-backed rings with reusable slots or primitive fields to keep allocation low. `MAX_FRAMES=256`, `MAX_EVENTS=64`, and `EVENT_TTL=600 ticks`. With 20 TPS, 256 consecutive frames cover 12.8 seconds, **not 30 seconds**. The 30-second history applies only to compact completed events.
- Strictly reject or split segments on nonconsecutive ticks, teleport/respawn, world or dimension change, death/removal, vehicle attachment, impossible velocity, or any discontinuity. No interpolated jump may cross such a reset. Prune expired records and inactive tracks without retaining player/entity references beyond active use.

### 4.2 Pure movement classifier

State machine: `GROUNDED` -> `AIRBORNE` -> `LANDED`, plus explicit `DISCONTINUITY` / unsupported movement classification.

Compact event types:

- `POWERED_JUMP`: grounded departure plus verified upward impulse / airborne rise and later grounded landing, with start/end stand, ticks, peak, horizontal displacement, measured speed/direction. Require actual jump-like motion, not an elevated edge walk-off.
- `CONTROLLED_STEP_OR_DROP`: supported step-down with valid landing and bounded drop; not mislabelled as a powered jump.
- `UNSAFE_FALL`: no safe verified landing, excessive drop, or unresolved airborne episode. Such events **never** create a replayable jump link.
- `TURN_OR_REVERSAL` and `SPRINT_SEGMENT`: state transitions and sustained movement, kept for prediction; not mandatory separate per-tick allocations.
- `CLIMB_SEGMENT`: ladder/vine/scaffold-style actual ascent with reliable collision/attachment evidence; it is information, **not** authorization for arbitrary climb geometry.
- `UNCLASSIFIED` / `INTERRUPTED`: teleport, swimming, gliding, riding, damage launch or insufficient evidence; exclude from executable demonstrations.

Each compact event has immutable target identity, dimension, start/end tick, monotonic per-player event sequence number, origin and landing coordinates, and observation/certainty flags. Classification does **not** call terrain A* or scan new chunks. Real world validation occurs only if an authorized pursuer later considers using an event.

### 4.3 Observation authorization: shared information, non-shared knowledge

Centralized capture is not proof that every mob saw the player. Preserve the existing `Crossed.canTrackLiveTarget`/assigned-player visibility and target-generation rules.

- Each Named Crew owns a lightweight **observation cursor** referencing target UUID, dimension, target generation, last visibly observed tick, and contiguous visibility intervals. Do not duplicate the 256-frame history or 64-event archive.
- An event is eligible as a *demonstrated traversal* only if that specific mob had sufficiently fresh evidence covering the launch and landing and the intervening observation span. Losing sight breaks the witnessed span; seeing the player after landing is **not** retroactive visibility. Reacquisition starts a new epoch.
- Current-position pursuit and ordinary reacquisition still use the existing target/search policy. Prediction must not expose unseen samples from the shared recorder beyond the last authorized observation; under insufficient evidence, return `unknown` and fall back to the current safe search/navigation behavior.
- Keep the existing explicit, bounded game-authorized target handoff/raid exceptions **only** where existing logic already permits them; do not add broader permission just because the recorder is shared.
- On target change, generation change, player removal, dimension transition or observation expiry, revoke the cursor and any derived demonstrated-link access immediately. Event IDs/epochs must prevent stale A->B relabeling.

An authorized mob may use a **verified witnessed jump** as one candidate, but never inherit all of another mob's memories. Sharing reduces capture cost, not awareness constraints.

### 4.4 Consumers and compatibility

- **Prediction:** use recent authorized frames (constant-bounded window) to estimate reliable horizontal course, turn and intercept; honor 4B's short-horizon bounds and sharp-reversal invalidation. Do not lead players off unsupported edges or into unloaded/unsafe targets. Future points are scored hints, never navigation permissions.
- **Parkour evidence:** consume at most eight recent, goal-relevant witnessed jump events per *planning decision*, not 64 every tick. Convert only events verified to be actual powered jumps to existing `PlayerParkourTrail.Link` via a narrow adapter, then use current `commitParkourReplay` world-backed checks. The player's exact trajectory is never replayed.
- **Autonomous planning:** retain `AutonomousParkourPlanner`, `CrossedRoutePlanner`, `ParkourRouteCommitment`, 3C physical execution, 4A five-hop routes, 4B intercept and 4C recovery. Previous jump evidence may improve stand ranking but cannot override a better certified independently planned route.
- **Legacy compatibility:** during shadow mode, leave old per-mob trail/predictor feeding production decisions while the new recorder collects and emits debug-only decisions. Migrate one consumer at a time behind a local feature flag; retire old per-mob buffers only after parity/safety/performance acceptance. Keep `PlayerParkourTrail.Link` for planner-generated synthetic hops until a separate refactoring phase.

## 5. Resource and safety budgets

Initial tunable defaults, not performance results:

| Budget | Proposed limit |
|---|---|
 Snapshots per tracked player | 256 frames |
 Completed motion events per tracked player | 64 |
 Event retention | 600 server ticks (~30 seconds at 20 TPS) |
 Snapshot history | 256 ticks (~12.8 seconds at 20 TPS) |
 Samples | Once per player per server tick, no per-Named copying |
 Candidate witnessed events examined per route-decision request | At most 8 |
 World reads during capture/classification | Limited to already loaded immediate player support/collision information; no chunk loads |
 Records for untracked/offline player | Evict after short bounded grace period; never persist |
 Performance acceptance | Recorder+adapters add <=0.5 ms to p95 tick time in the specified 32-Named/4-fake-player paired Carpet benchmark (target, **not measured**) |

Monitor tick latency, maximum memory retention, transient allocation/GC, per-player record count, eligible-event scan count, number of simultaneous Named consumers and target-switch behavior. Dynamic degradation under load may lower classification detail and event-query frequency, **not** relax world safety checks or create fake observations.

No recorded route may command an unsupported jump, freefall, modified gravity, unloaded landing, automatic climb, or construction. The already deployed high-edge fix and genuine one-/two-block supported construction descents remain mandatory.

## 6. Build and migration slices (separate independently reviewable work)

**Slice A: capture + classification.** Implement registry/rings/classifier and unit tests. Add an opt-in diagnostic counter; the production AI behaves identically to the currently deployed release. Validate server tick ordering with mapped 1.21.1 code; no new gameplay branch.

**Slice B: observation gates and shadow parity.** Add the per-mob observation cursor and read-only filtered query interface. Run old and new views concurrently *without affecting motion*. Compare witnessed jump classification, prediction velocity, reversals, lost LOS, reacquisition and target switches in unit/GameTests, then an isolated real Carpet server. Fix recording discrepancies before migration.

**Slice C: prediction migration.** Feed V3/4B predictors from authorized samples, leaving current planner/executor intact. Required RED regressions: runner reversing, 90-degree turn, stopped player, out-of-sight target, teleport, falling/off-edge target, burst pursuit group and no retroactive tracking. Full build + required GameTests + real Carpet replay before any release.

**Slice D: parkour-evidence migration.** Feed bounded witnessed jump links to the existing replay and autonomous planner, but keep synthetic planner edges separate. Test stair/slab false positives, real repeated crown jumps, supported descent, fall vs powered jump, aborted jump, run-up/head bump, terrain removal/restoration, ownership of MOVE, construction/roof passage and no phantom observations. Full required suite and live Carpet.

**Slice E: retire and profile.** Remove redundant old per-mob recording *only after* equivalence and physical-behavior receipts. Run controlled baseline/new benchmarks with 1, 8, 32 and 64 Named, 1-4 fake players, movement and stationary controls, paired world seed/tick settings, p50/p95 MSPT, heap/GC and movement correctness. Record artifact hashes and save results; guarded rollback-ready Prism deployment only when final acceptance is green.

This ordering intentionally does **not** start by adding a second movement executor, replacing the AI's path graph, adding new mobility powers, or shipping an unproven full rewrite.

## 7. Acceptance and failure criteria

Functional checks:

1. One physical player generates one capture/parse pass per server tick regardless of pursuing Named count.
2. A newly acquiring Named cannot access historical movement recorded before its permitted observation period.
3. Target switch, dimension change and teleport retire incompatible evidence without generating a fake leap or continued tracking.
4. Sprint-jump, directional reversal, real landing and supported descent are classified correctly in controlled physics tests. Falling, knockback, gliding and teleports do not generate replayable jumps.
5. Named may take a **different** shorter safe path to the player. Recording is evidence, not deterministic player-route playback.
6. One real Named falling off the high Carpet runway due to recorded-player pursuit is a blocking failure. Equally blocking: regressions in proven bridge/roof access, 4A hop chain, 4B cutback, 4C recovery, sole MOVE owner or collision safety.
7. A performance regression beyond the paired p95 latency budget, uncontrolled allocation, stale/cross-player data leak, or failure of the existing required GameTest suite blocks release.

Before any gameplay-affecting slice ships, run targeted RED->GREEN JUnit/GameTests, the complete repo-required build and all Minecraft GameTests, `git diff --check`, and at least one matching **real Fabric + Carpet dedicated-server** recording. Use rollback backups, confirm installed-JAR SHA-256 equals tested release, and exactly one active Crossed JAR. Preserve current uncommitted work, worlds, instances, older backups and unrelated files.

## 8. User review checkpoint

This spec formalizes the design discussed with the user. Its key choices to approve or correct: **one shared recorder per tracked player, 256 frame samples, 64 compact events, 30-second event lifetime, strict per-mob witnessed evidence, no exact player replay, staged migration and Carpet validation**.

After the user reviews and approves this **written** spec, create the detailed implementation plan via the Superpowers `writing-plans` skill. Review that plan and its execution method before implementing product code. This document itself makes no gameplay changes.
