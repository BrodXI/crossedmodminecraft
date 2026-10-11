# Crossed Navigation V3: Crossed-Owned Pursuit and Parkour

Status: **Design proposal for user review; not implemented.**
Date: 2026-10-10
Target: Minecraft Java 1.21.1 / Fabric, Crossed Nomad, starting with Named Crew.

## 1. Goal and decisions

Crossed should pursue a moving player using the **fastest physically achievable route** it can reliably identify, rather than accepting Minecraft's first complete walking detour. It should run, jump, climb and recover on trees, change tactics when necessary, and avoid hesitation, loops, wasteful drops, unnecessary construction and frequent route switches.

Decisions confirmed in conversation:

- Own route planning **and** movement decisions/control, combining the unified multi-action planning of approach 2 with the independence of approach 3.
- Do **not** give a complete vanilla path automatic priority or preserve vanilla route choices for their own sake.
- Allow more direct parkour shortcuts and multi-action chains when physically feasible; do not encourage unsafe or impossible shortcuts.
- Retain Minecraft **gravity, collision, entity lifecycle and world interactions**. No teleport, clipping, gravity bypass, invented reach or position snaps.
- Keep the existing `Crossed extends HostileEntity` hierarchy. The class is already Crossed-owned, and changing its superclass offers no pathfinding advantage.
- Start with **Named Crew**; other archetypes retain their current behavior until V3 is independently validated.
- Optimize for realistic single-entity and group performance, then benchmark rather than assuming custom pathfinding is inherently slow.

Scope: navigation, pursuit-specific path selection, physical locomotion control, existing natural traversal integration and fallback arbitration. No new superhuman move abilities, renderer changes, entity IDs, unrelated combat/raid logic or gameplay balance overhaul in this redesign.

## 2. Current architecture and its limits

Source as inspected on 2026-10-10:

- `CrossedTraversalGoal` arbitrates movement, fresh probes, parkour, climbing and building; a complete safe live/fresh `MobNavigation` path can return early before parkour is considered.
- `AutonomousParkourPlanner` performs bounded multi-hop planning (four hops maximum) and prioritizes route progress over expected end-to-end arrival time.
- `PlayerParkourReplay` physically executes jumps; `ParkourRouteCommitment` retains multi-hop decisions; `CrossedMovementKit` handles custom climb/top-out; `CrossedMotionModel` supplies shared jump physics.
- `CrossedTerrainPlanner` and its coordinator provide building/breaching when movement fails; safety, live-world validation, reservations, admission controls and GameTests already exist.
- Vanilla `MobNavigation`, `MoveControl` and `JumpControl` still determine important parts of grounded movement.

These components are valuable implementation assets. V3 changes **who chooses paths and how motion is controlled**, not the Crossed entity type or Minecraft physics.

## 3. High-level architecture

```text
CrossedTraversalGoal (sole purposeful MOVE owner; objectives, lifecycle, emergency preemption)
    |
    +--> PursuitTargetPredictor (live and bounded future target positions)
    |
    +--> CrossedRoutePlanner (incremental, multi-modal A* over safe stands/actions)
    |       +--> CrossedWorldProbe (collision, support, clearance, revisions)
    |       +--> CrossedMotionModel (physical edge feasibility and estimated time)
    |       +--> CrossedRouteCost (time, turning, recovery, validated risks)
    |       +--> SearchAdmission / RouteCache (per-entity and global budgets)
    |
    +--> CrossedRouteCommitment (retention, invalidation, replan arbitration)
    |
    +--> CrossedMovementController (one active atomic action; steering/velocity)
    |       +--> WALK / SPRINT / TURN / JUMP / SPRINT_JUMP / CLIMB / TOP_OUT
    |       +--> existing PlayerParkourReplay / CrossedMovementKit as adapters
    |
    +--> CrossedTerrainPlanner + coordinator (construction/breach fallback)
```

Each component owns one responsibility. No planner or independent goal may move the mob directly. `CrossedTraversalGoal` remains the sole high-level MOVE owner and resets the controller on cancellation, entity removal, target invalidation or goal stop. The movement controller may call existing physics helpers but never competes with the goal selector as another MOVE owner.

V3 introduces explicit interfaces between planner and executor; it must **not** add another layer of competing navigation goals. No vanilla path object is required to represent a V3 route. Vanilla `MobNavigation` may be used for compatibility, diagnostics or a measured fallback while V3 is being rolled out, never as an automatic winner over a faster V3 plan.

## 4. Multi-modal route graph and search

**Nodes:** canonical, loaded, collision-free, fully supported or explicitly recoverable poses/stands with position, facing/velocity class and elevation. Different headings or run-up states are distinct only where they materially change physical feasibility; quantize to keep the graph bounded.

**Edges:** a typed, executable movement action with start conditions, geometry receipt, estimated tick cost, predicted end pose, and explicit abort/recovery behavior. First release admits:

- `WALK`, `SPRINT`, `TURN`: ordinary ground/canopy motion, corners and approaches to takeoff edges.
- `JUMP`, `SPRINT_JUMP`: existing physically proven motion, including run-up/heading constraints.
- `CLIMB`, `TOP_OUT`: existing `CrossedMovementKit` climb actions on `crossed_nomad:crossed_climbable`.
- `WAIT` is a bounded execution/recovery state, not a zero-cost graph shortcut.

Planned or future capabilities (e.g. `MANTLE`, controlled drop) become edges only after they have real execution and fidelity tests. Terrain `BUILD`/`BREACH` is a separately budgeted, world-mutating fallback at first, not freely expanded in the natural movement search. A later cost-aware terrain integration may compare certified construction routes after natural candidates and resource limits are understood.

**Search:** incremental A* on the main server thread with lazy edge generation and a bounded neighborhood of loaded terrain. The heuristic is an admissible optimistic travel-time lower bound (horizontal displacement and elevation change bounded by verified maximum action speed, accounting for possible simultaneous progress). Edge cost is measured/estimated elapsed ticks for alignment, approach, takeoff, airtime, landing, climb and reorientation. The planner may add a defensible recovery-time expectation for *physically valid but less reliable* edges; a genuinely unsafe/uncertifiable edge is rejected, never accepted merely for speed.

Selection uses minimum expected **time to intercept**, not maximum net Euclidean progress, fewest hops, or shortest horizontal distance. Avoid a route that goes directly toward the player into a dead end; preserve meaningful alternatives in the frontier and estimate continuation feasibility across mixed actions. A* operates under finite limits, so the first-stage behavior is receding-horizon planning; it must report whether its best route reaches the current target/interception region or merely reaches a promising verified frontier. Do not report a partial frontier route as a proven complete route.

**Candidate priorities:** verified direct natural route vs verified detour are compared by the same cost. Vertical canopy continuity is valuable because dropping and climbing back up costs real time, not because a hard rule rejects every descent. A descent is valid when end-to-end pursuit cost makes it the best safe option.

## 5. Player prediction and commitment

Use existing `PursuitTargetPredictor` data to propose a bounded interception target from recent velocity and target visibility. A prediction is **not** authority to chase an unreachable point: compare it to current/last-known target samples, cap extrapolation, and fall back immediately when target direction changes or the prediction is stale.

Once a candidate route is selected, retain it until:

1. live geometry/required chunks invalidate a remaining action;
2. the player materially moves off the planned interception corridor;
3. pursuit progress stalls or an action fails;
4. a newly proven plan has lower total expected remaining cost **including repositioning and switching cost**.

No constant repath-on-every-tick behavior, and no arbitrary Euclidean-progress rule that prefers a bad detour. Airborne jumps remain bounded atomic actions; emergency collision/environment safety can still abort correctly. A failure marks the exact edge and its terrain revision for short backoff, not the entire region as permanently impassable.

## 6. Crossed-owned movement controller

One `CrossedMovementController` translates accepted edges into target body yaw, acceleration, horizontal velocity, sprint state, run-up, jump phase, air steering, climb/top-out and recovery. It owns explicit `IDLE / APPROACH / TURN / TAKEOFF / AIRBORNE / LAND / CLIMB / TOP_OUT / ABORT` phases. The controller operates through vanilla entity motion/collision methods and validated motion-model math, not raw teleport/position updates.

The existing `PlayerParkourReplay` and `CrossedMovementKit` should initially be adapted behind typed edge executors rather than rewritten simultaneously. Introduce direct ground steering in a separate phase with side-by-side fidelity benchmarks before retiring `MobNavigation` from Named pursuit. Shared `CrossedMotionModel` remains the single mathematical source of truth for planner feasibility and execution; do not duplicate jump geometry equations in A*.

Body yaw, movement intention and takeoff velocity must agree under Minecraft 1.21.1's yaw stepping and ground/air physics. Never stack sprint jump velocity impulses twice. Do not continue a planned run-up after geometry changes, a ledge disappears, another entity blocks the critical footprint, or a chunk unloads.

## 7. Dynamic world, failure states and terrain fallback

- **LIVE VALIDATION:** check loaded chunks, stand support, head/body clearance, takeoff corridor, landing, exact climb face and collision before each actionable commitment; continue per-tick validation where the action requires it.
- **DYNAMIC CHANGES:** track bounded probed cell/geometry revisions for invalidating cached plans. Never read unloaded chunks as safe or load/generate chunks to answer a search.
- **BUDGET DENIAL:** return `DEFERRED`/`UNKNOWN`, not `UNREACHABLE`. Continue a still-valid route or brake safely, then resume search when admitted.
- **NO NATURAL PATH:** mark `FAILED_WITH_EVIDENCE` only after the relevant bounded search/feasibility checks truly fail. A horizon limit alone does not prove global inaccessibility.
- **FALLBACK:** use the existing coordinated terrain construction/breach admission only after the required fresh failure/escalation evidence. Never let a CPU-throttled natural search trigger destructive terrain work, nor let a failed parkour edge indefinitely starve building when genuinely needed.
- **ABORT:** stop stale MoveControl intentions, reset sprint/velocity mode and route ownership cleanly, preserve safety buffers, and replan from real landed/supported pose.

Maintain existing multiplayer coordination rules, world mutation budget, save compatibility, entity registry IDs, and Crossed hostility. Existing non-Named archetypes stay on V2 until explicitly moved.

## 8. CPU and scalability strategy

- Main-thread incremental searches consume explicit per-entity and global per-tick budgets for node expansions, block/collision probes and edge feasibility simulations.
- Lazy neighbors: check simple walking before expensive simulated jumps and climbs, but compare all admitted candidates fairly before selecting; do not allow edge-type priority to silently replace route scoring.
- Cache local support/clearance/edge checks using relevant region geometry revisions and world identity. Changed terrain invalidates only affected receipts.
- Reuse route prefixes across replans when still physically valid. Coalesce duplicate target updates and stagger heavy replans across a crowd of Crossed.
- No off-thread access to live `ServerWorld`; immutable snapshots may support future parallel computation only if their capture and validation are safe.
- Expose telemetry per entity and server: expansions, physics checks, cached-hit ratio, planning time, path switches, aborts, target-gap progress, building count and percentile server tick cost.
- Measure 1, 10, 25 and 50 Named pursuers in equivalent deterministic worlds. The new planner must not produce pathological tick spikes or unbounded memory growth. If a load gate fails, optimize or reduce admission work **without** weakening physical correctness.

## 9. Rollout, validation and acceptance

Every phase starts with a focused failing regression for the **first incorrect decision**, then unit tests, complete required JUnit/GameTests, live Prism testing and performance comparison. Existing tests that assert complete vanilla path priority must be replaced by **behavioral correctness** checks, not simply deleted or weakened: complete vanilla paths still win when they are actually fastest/safest, and construction still requires failure evidence.

**V3.1: Instrument and choose better routes**

- Baseline representative cases in GameTests: short jump vs very long detour; straight open ground; one-block step-down; a necessary obstacle detour; deceptive dead-end shortcut.
- Add route ETA, selected path and rejected-route reason debug receipts behind `crossed_nomad.terrain_debug`.
- Remove the complete-vanilla-path veto for Named only once the alternative can be evaluated safely. Test that a faster certified parkour path wins and a safe direct vanilla path still wins when quicker.

**V3.2: Unified natural-action A***

- Combine `WALK / SPRINT / TURN / JUMP / SPRINT_JUMP / CLIMB / TOP_OUT` in an incremental shared search using the one motion model.
- Prove canopy sequences that mix run-up, jump, climb and continuation without wasteful ground drops or construction.
- Prove no route cycles, invalid partial endpoints, unbounded probing or unsafe edge admission.

**V3.3: Crossed movement controller**

- Take over ground/run-up steering in phases; adapt existing jump and climb executors without changing their physical reach semantics.
- Add yaw/momentum/air-steer and mode-cancellation fidelity GameTests; validate safe landings, realistic pursuit pace and no duplicate impulses.
- Replace Named's remaining vanilla movement-execution dependency only after equivalence and improvement are demonstrated in live fixtures.

**V3.4: Pursuit refinement and scaling**

- Interception, route-commitment hysteresis, edge-failure recovery, group budgets/caching, and terrain-fallback coordination.
- Test player reversals and feints, broken trunk mid-climb, disappearing landing, entity crowding, large loaded terrain, and target disappearing.
- Benchmark all four mob-count levels and compare median/95th percentile tick cost against the V2 baseline.

**Player-facing acceptance criteria:**

1. Named chooses a verified, materially faster jump/climb shortcut over a long safe vanilla walking detour.
2. Named goes directly over safe open ground with no unneeded jumping, reversing or excessive repathing.
3. Named chains feasible canopy movement and stays elevated when its faster reachable continuation is above ground.
4. Named takes necessary detours when shortcuts are physically impossible; it never walks or jumps through blocks.
5. Named changes course promptly when the player changes course but doesn't visibly oscillate between valid routes.
6. When all natural methods fail, permitted existing construction/breach still happens, with evidence and appropriate budget checks.
7. All supported old-save, hostile spawning, combat, route-safety and non-Named behavior remain intact.
8. Required test suites pass, and load testing establishes bounded planning cost and no material server-tick regression at representative mob counts.

## 10. Explicitly deferred work

- New unrealistic parkour powers (double jumps, wall running, teleport rescue).
- Replacing the Minecraft collision solver, gravity, render/animation or entity superclass.
- New combat AI or targeting policies beyond pursuit interception.
- Widening V3 to Hunter/Pack/Scattered before Named is fully accepted.
- Fully integrating world mutations into A* before natural route search, mutation cost and coordinator semantics are validated.

## 11. Review and implementation gate

This document states the architectural **target**, not existing shipped behavior. Before coding, review this spec, then prepare a separate file-level implementation plan for **V3.1** with red/green fixtures, affected classes and rollout checkpoints. Each independently validated milestone can be deployed to Prism following the project's backup/hash rules; exploratory or failing work is never installed. Preserve the current dirty repository and all unrelated user files.
