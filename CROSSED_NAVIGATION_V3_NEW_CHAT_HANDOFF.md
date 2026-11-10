# Crossed Nomad: Navigation V3 | COMPLETE NEW-CHAT HANDOFF

> **LATEST INSTALLED RELEASE (2026-10-11 22:19 ET): Carpet elevated-edge safety fix VERIFIED AND DEPLOYED on top of completed Navigation V3 Phase 3C/4A–4C.** At the user's “go ahead,” repaired Named Crew's unsafe pursuit of a player falling beyond the canopy's safe drop. The narrowly scoped terminal-hold identity rule and `CrossedGroundMoveControl` low-target physical-support gate preserve legitimate construction, real jumps and sole `CrossedTraversalGoal` MOVE ownership. An isolated **real Fabric + Carpet dedicated server** replayed the previously failing edge: Named stopped at x=30.069918/Y77 and stayed safely grounded as the player fell to Y=-60. Final `build/carpet-edge-full-validation-final.log` reports **329/329 required Minecraft GameTests**, **558/558 JUnit**, **BUILD SUCCESSFUL in 4m 16s**. Built and installed Prism `crossed` JAR: **843,898 bytes, SHA256 `5E84C73A31183A9F8137B899864DF574C70FFB927ECB149A21E645AB2C668486`**, exactly one active Crossed JAR. Old verified 842,773-byte release SHA256 `EDF200D08A04DA1DE8DCB4C24DEE7847938B401A04ACC94C594DAA411E0F20A1` backed up at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-221918156-crossed-nomad-0.1.0.jar`, hash verified. Preserve prior backups, dirty sources and worlds. Detailed receipt and limitations: `docs/NAVIGATION_V3_CARPET_EDGE_SAFETY_FIX_2026-10-11.md`; top `HANDOFF.md`. **Phase 5 NOT authorized.** All earlier “CURRENT RELEASE” or “wait before Phase 3C” claims below are historical and superseded.

> **CURRENT RELEASE (2026-10-11 14:00 ET): Phases 1A-3C and 4A-4C are COMPLETE, validated and DEPLOYED; Phase 5 has NOT started.** The user's latest direction **"finish all of phase 3 and 4 pls"** superseded the old Phase 3B playtest stop and 3C/Phase 4 authorization restrictions. The installed Prism `crossed` JAR is **842,773 bytes**, SHA-256 **`EDF200D08A04DA1DE8DCB4C24DEE7847938B401A04ACC94C594DAA411E0F20A1`**, matching the tested build; there is exactly one active Crossed JAR. The hash-verified Phase 3B backup is `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-124121433-crossed-nomad-0.1.0.jar` (SHA-256 `550D54F0633EE7425B1DAB4FDF7EB8402E90C82A35745A910307A7FC8356B5F0`). Final stable full validation: **328/328 Minecraft GameTests**, **558/558 JUnit**, Gradle build successful. Release design, physics tests, limitations and verification: `docs/NAVIGATION_V3_PHASE3C_PHASE4_RELEASE.md`, with concise status in newest `HANDOFF.md` entry. The tested release and backup were already present at handoff resumption and independently verified, not overwritten again. Do not undo existing dirty tracked/untracked work. **Next: user-world playtesting, not Phase 5.** All preparation/"LATEST" entries below are preserved as *historical*, not current authorization or installed-state evidence.

> **Standing user workflow update (2026-10-11): Maximum quality regardless of tokens.** Do not trim analysis, code research, targeted decompilation/reverse engineering, relevant specialists, testing or independent review to save tokens or model calls. For meaningful Minecraft movement/AI changes, inspect exact mapped/decompiled Minecraft 1.21.1 code/bytecode, use available Universal Modder/REA/suitable RE tools as appropriate, and verify actual movement in physical Minecraft GameTests. Document evidence honestly: artifact inventory is not physical-behavior decompilation or testing. See `docs/AI_WORKFLOW.md`, `docs/AGENT_SKILLS.md` and agent playbook. This policy update **does not authorize Phase 3C**, and all existing safety, single MOVE owner and deployment rules still apply.

> **LATEST (2026-10-11 11:57 ET): Navigation V3 Phase 3B Precision Takeoff and Momentum DEPLOYED to existing Prism `crossed`; STOP FOR USER PLAYTEST BEFORE 3C.** User said "Yes continue phase 3" after the separately verified 3A deployment, authorizing the next bounded, independently playable slice 3B only. Verified actual mapped Minecraft 1.21.1 physics and the existing collision-aware preserved-horizontal-momentum/assisted-seed fallback. Fixed a concrete sprint takeoff mismatch: a body >90 degrees off its committed jump yaw now spends a supported bounded vanilla `MoveControl` alignment tick rather than directly snapping `setYaw` across 180 degrees; all grounded parkour jumps use the same gate. Added required 4x2 disturbed-heading physical GameTest and reconciled the sprint flight oracle to model the actual momentum-or-fallback selection. **324/324 Minecraft GameTests, 545/545 JUnit (47 suites), BUILD SUCCESSFUL in 3m 31s, `git diff --check` 0.** Installed **831,450-byte** JAR SHA-256 **`550D54F0633EE7425B1DAB4FDF7EB8402E90C82A35745A910307A7FC8356B5F0`**, one active JAR; Phase 3A JAR `A4EC1F09...` backed up and verified at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-115746578-crossed-nomad-0.1.0.jar`. Detailed implementation, UM/REA verification and playtest instructions: `docs/NAVIGATION_V3_PHASE3B_PRECISION_TAKEOFF.md`, plus newest `HANDOFF.md` entry. All earlier instructions saying 3B is not authorized are **historical and superseded**. The next phase **3C is NOT authorized**.

> **LATEST (2026-10-11 02:06 ET): Navigation V3 Phase 3A Custom Ground Locomotion is DEPLOYED to the existing Prism `crossed` instance, and development must STOP for user playtesting before Phase 3B.** Named Crew-only bounded acceleration, turning and level-ground pursuit shaping now uses a single `CrossedGroundMoveControl` integrated with original `CrossedTraversalGoal` and Minecraft collisions/physics; short waypoint sprint pacing and repeating slab-runway performance regressions were fixed without loosening existing safety tests. **323/323 Minecraft GameTests, 545/545 JUnit (47 suites), BUILD SUCCESSFUL, `git diff --check` 0.** New installed SHA-256 `A4EC1F09AB8B97EFC33D249893408604FBDDC249F2D0C16213754F5AC3B1D810`, 831,529 bytes, **one active JAR**; previous deployed `5886F885...` SHA backed up and verified at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-020621880-crossed-nomad-0.1.0.jar`. See newest `HANDOFF.md` entry and `docs/NAVIGATION_V3_PHASE3A_GROUND_LOCOMOTION.md` for exact results, REA/Universal Modder evidence and playtest instructions. Earlier headings describing Phase 3A as unstarted or unauthorized are historical and **superseded**. 3B/3C/Phase 4 are **not** authorized by this work.

> **Implementation update (2026-10-11 00:00 ET): A user-requested REA + Universal Modder audit of deployed Phases 1/2 found and fixed an actual two-cell SPRINT-edge execution-validation defect, removed unexecutable no-run-up sprint-jump graph suggestions, and reused per-search collision/jump physics checks while retaining fresh world revalidation.** Full `build runGameTest` passed **322/322 GameTests and 542/542 JUnit**; guarded Prism `crossed` deploy SHA-256 **`5886F885D9C99D6462C9FA65536FC7E8E730F8F3A736F24294567C64868541CE`**, one active JAR, prior Phase 2 hash-backed up at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-000021271-crossed-nomad-0.1.0.jar`. READ `HANDOFF.md` newest entry and `docs/NAVIGATION_V3_PHASE12_REA_UM_AUDIT.md` for full evidence, REAL remaining latency/movement limitations and regression controls. This is **not** the Phase 3 parkour controller or Phase 4 interception; user playtest needed before such claims. The historical Phase 2 release hash below is superseded.

> **Implementation update (2026-10-10, 23:35 ET): ALL of Navigation V3 Phase 2 (2A Ground A*, 2B mixed JUMP/SPRINT_JUMP, 2C mixed CLIMB/TOP_OUT) is implemented, full-suite validated and deployed.** The user expressly requested all Phase 2 in one work period, superseding the previous instruction to pause before 2A. **321/321 required Minecraft GameTests**, **542/542 JUnit tests in 46 suites**, full Gradle build and whitespace validation passed. Active Prism `crossed` JAR SHA-256 `7DF019AD6AC9F29768313F58D34CB2ECD8FEEF1AB04798B281ED28A973F70935`, size 824,362 bytes; exactly one active JAR; prior Phase 1C backed up and hash-verified at `C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261010-233530888-crossed-nomad-0.1.0.jar`. **Read the new top entry in `HANDOFF.md` before making any further change** for exact APIs, bounded synchronous A*, tested physical guards, conservative ground/jump/climb thresholds, known limitations and an intermittent prior unrelated fixture failure that passed the final run. Preserve all existing dirty/untracked source and game data. **Next: user playtests Phase 2; Phase 3A has not been authorized and must not be started just by resuming this handoff.** The historical preparation language below is superseded by this deployed state.

> **Implementation update (2026-10-10, 22:34 ET): Phase 1C Obstacle and Construction Decisions is implemented, validated (318/318 GameTests, 537/537 JUnit), backed up and deployed to Prism.** This incremental release adds **cost-aware, certified direct climbs versus long complete safe walking detours** while retaining Phase 1A jump arbitration, 1B walking commitment, existing partial fallback and necessary budgeted construction/breach. It is not the Phase 2 full custom A* and it does not yet mix arbitrary route actions. Current installed JAR SHA-256: `B543A37C68BFE12E1D036CF2499F114D7F68C2B7A965E61608E7C6540D15CF43`; the exact backup and tests are at the top of `HANDOFF.md`. **Next action: user playtests 1C; do not start Phase 2A until new user feedback or explicit instruction.** Earlier status and preparation below are historical and superseded.

> **Implementation update (2026-10-10, 22:02 ET): Phase 1B Stable Route Commitment is now implemented, validated (317/317 GameTests, 534/534 JUnit), backed up and deployed to Prism.** The user explicitly requested starting 1B, superseding the earlier hold below. Current installed SHA-256: `CEC4AD427F1A564FA7109DEF370A7F7AE3C8D43D4390CA2D3597349BC02A9C54`. Read the newest `HANDOFF.md` entry for source/tests/deployment proof. **Next action is the user's Phase 1B playtest, stop before Phase 1C.** The preparation-language sections below are historical baseline, not current implementation status.

> **Implementation update (2026-10-10, 21:32 ET): Phase 1A is now implemented, validated (316/316 GameTests, 530/530 JUnit), backed up and deployed to Prism.** Its details and the verified new JAR hash are in the newest entry at the top of `HANDOFF.md`. The phase descriptions and original preparation status below describe the **pre-implementation planning baseline**. **Next action is the user's personal Phase 1A playtest; stop before Phase 1B until the user provides feedback.**

**Prepared:** 2026-10-10 (America/New_York)
**Status at original preparation (historical, superseded):** Final architecture and 5-phase / 14-sub-phase roadmap agreed; implementation had not started **at that time**.
**Immediate next work at original preparation (historical):** Phase 1A. **Current next action: playtest the fully validated Phase 3C/4 release with the Carpet elevated-edge safety fix. Phase 5 is not authorized.**
**Audience:** A new ChatGPT / Chat On Steroids (CoS) coding agent who has none of the previous conversation.

> ## START HERE: instruction to the next agent
>
> Continue **the existing Crossed Nomad project**, without redesigning it, switching repositories, wiping the dirty working tree, or asking the user to re-explain the architecture. Read this entire file and its referenced source/docs. The user has explicitly agreed to a **custom Crossed-owned route planner and movement controller**, built in **5 phases with 14 small, independently playable sub-phases**. The user's most important workflow requirement is to **test the game frequently**, so finish, validate, back up and deploy **one sub-phase at a time**, provide concrete playtest instructions, and give the user a chance to report gameplay feedback before moving on. The first unit of work is **Phase 1A**, NOT all of Phase 1 or an entire V3 rewrite.
>
> CoS Core was explicitly chosen by the user. Use its **real-PC filesystem/terminal tools** for this repository; do not assume an isolated Linux container sees the same files. Start by running `git status --short --branch` and `git diff --stat`, and comparing the running Prism JAR with the source before editing.

---

## 1. Absolute user intent and the finalized decisions

The user is building **Crossed Nomad**, a Minecraft Fabric mod whose humanoid Crossed actively pursue players through hostile environments. The immediate pain point is **stupid, unnecessarily long pursuit detours**, especially when a competent human could reach the player by a short jump, sprint-jump or climb. Falling from trees is a related parkour issue, **not** the explanation for every routing failure. Do not substitute generic fall prevention for route-selection improvements.

These are **explicit user decisions**, in chronological order:

1. The original demand to preserve vanilla pathfinding was **ONLY because vanilla/zombie-controller conflicts had previously broken Crossed**. That historical reason is no longer a design constraint.
2. User: **“I dont care at all for preserving vanilla. I dont want detours to be often.”** End-to-end efficient pursuit is more important than adhering to vanilla route choices. **Safe, necessary detours are still allowed.**
3. Crossed should retain its own identity. Its mod-owned Java class is already **`Crossed`**; `HostileEntity` is simply a built-in Minecraft superclass, **not** an entity rename, a zombie controller or the in-game entity ID.
4. The user explicitly delegated the superclass decision after learning this distinction. We inspected Minecraft 1.21.1 source and **kept `Crossed extends HostileEntity`**. This is correct and does **not** limit custom navigation. A brief proposed migration to `PathAwareEntity` was reverted completely; no class migration is wanted.
5. We compared (1) tune V2 heuristics, (2) unified custom multi-modal routing while retaining movement primitives, and (3) total custom route + motion control. The user prefers **a combination of approaches 2 and 3**.
6. User: **“it wouldnt be bad to have full control and thats how we are gonna optimize and improve the parkour.”** Give Crossed **full control of navigation decisions, steering and parkour sequencing**, but retain **Minecraft's real gravity and collision**. Never teleport or snap a body through terrain.
7. The user approved the resulting V3 architecture in principle: **Crossed-owned A* route planner, physical multi-action edges (run/jump/climb/etc.), Crossed-owned movement controller, predictive pursuit, route commitment and optimized search budgets**.
8. The user rejected the confusing product numbering `V3.1 / V3.2 / V3.3 / V3.4` as the main release organization. Instead, the final program is **Navigation V3 with Phase 1 through Phase 5**.
9. The user **explicitly requested sub-phases** so development is not one long stretch without gameplay testing. The latest accepted recommendation is **5 phases and 14 sub-phases** (3+3+3+3+2), each separately playable/deployable.
10. The user has now asked for **“the .md with all the information a new chat would need EVERYTHING”**. This document is the response and the single new-chat starting point.

**When information conflicts:** this section and the newer V3 specification override older project documentation that says `complete safe vanilla path > all parkour`. The old rule is **accurate for the currently deployed V2** but is **intentionally being replaced for Named pursuit in V3**. Preserve the safety tests and contracts, not the old unconditional priority.

### Gameplay vision

- Chase the **player's reachable trajectory**, not continually a past coordinate or the closest block.
- Prefer the fastest **physically feasible**, **complete or meaningful** route; compare realistic arrival times, not squared distance or the sheer number of hops.
- Use short jumps instead of huge detours; use an ordinary straight run if it is genuinely best.
- Mix **walking, sprinting, turning, jumping, sprint-jumping, climbing, top-out**, and later mantle/controlled descent when those actions have proven implementations.
- Preserve vertical continuity when advantageous, but **do not hard-ban descents** if descending really reaches the player sooner.
- Prevent oscillation, repeated restart/reversal, unnecessary construction, and “run to dead end, turn back, repeat.”
- Handle changing player direction and terrain without “thinking pauses” or unsafe guesses.
- Keep movement peak-human/credible, naturally animated through physics; do not introduce superhero abilities.
- Support groups of Crossed with bounded server-tick CPU and sensible search sharing.

---

## 2. FINAL development roadmap (the next agent must honor this organization)

**Historical baseline:** All V3 sub-phases below were pending *when this file was first prepared*. **Current completion:** 1A-1C, 2A-2C, 3A-3C, 4A-4C are implemented/validated/deployed; **5A/5B have not begun**. Earlier *historic* P1-P4 were separate movement work, see Section 8.

The workflow for **EVERY** sub-phase:

1. Read the current source, logs and relevant tests; identify the first wrong behavior.
2. Add focused RED unit and **real in-world GameTest** regression before implementation wherever practical.
3. Implement only that sub-phase's limited vertical slice, with hard safety and CPU budgets.
4. Run the focused tests, neighboring JUnit/GameTests and required complete build; inspect the exact diff; compare performance to the prior deployed JAR.
5. When genuinely deploy-ready, **automatically back up and deploy** the new remapped JAR into the existing Prism instance, and verify its SHA-256 and exactly one active JAR.
6. Report plainly **what the player should expect** and **2–4 specific Minecraft scenarios to test**, including known limitations.
7. **Original incremental-playtest policy (historical):** Stop at a playtest boundary unless the user authorizes multiple phases together. The user subsequently authorized completion of **all remaining Phase 3 and 4** in one release. **Do not infer authorization for Phase 5.**

Do not promise specific hours or deadlines. Complexity can be subdivided again if a sub-phase turns out too big to be playable on its own.

### PHASE 1: Navigation Foundation

**1A: Smarter Shortcuts (FIRST TASK)**

- **Build:** Compare a *certified complete safe vanilla/walking path* against physically feasible *parkour shortcut* candidates based on estimated **total pursuit time**. Complete vanilla is a valid candidate, **not** an automatic winner. Separate candidate probing from motion commitment; never start the selected jump while merely evaluating it.
- **Protect:** Existing complete-path and safety checks, prospective landed-state verification, plan budgets, one MOVE owner, active jump/climb, objective/target revision and construction/breach fallback. Do not treat an unfinished 4-hop search frontier as a guaranteed intercept; if candidate completion cannot be proven, explicitly mark it partial/unknown and avoid an unsafe replacement.
- **Acceptance:** Short, safe gap shortcut beats a long complete walking detour; safe straight walking beats gratuitous jumping; a blocked jump selects the available detour; candidate evaluation cannot mutate motion/world; no construction or impossible airborne movement. Named Crew only.
- **User playtest:** Stand across a short jumpable gap that also has a long walkaround; watch Named choose the jump, land and continue the chase. Compare to a flat open-ground chase.
- **Reference plan:** `docs/superpowers/plans/2026-10-10-navigation-v3-1-route-choice.md`. **This older file names the work “V3.1.” Under the final naming, it is a *technical reference* for Phase 1A; tasks about commitment and fallback can be deferred to 1B/1C rather than inflating 1A.** Do not simply execute the whole older plan as one giant release.

**1B: Stable Route Commitment**

- **Build:** Retain a good selected route and its movement phase, replan when geometry/target trajectory meaningfully changes or a verified faster route exists, rather than every target-block movement. Explicit hysteresis/switching cost and safe abort logic. Preserve atomic jumps and validated run-ups.
- **Acceptance:** A moving player makes mild zigzags without Crossed repeatedly stopping, changing direction, discarding verified hops or wasting planning work. Hard reversals trigger appropriate replans. No unsafe stale target.
- **User playtest:** Run an S-curve, then sharply double back, first on open terrain and then over two canopy platforms.

**1C: Obstacle and Construction Decisions**

- **Build:** Improve arbitration among direct route, necessary detour, usable partial natural route, climb, safe jump and coordinated build/breach fallback. Stop treating a complete *very long* safe walk as moral authority, but do not break/mutate blocks when it isn't justified. Distinguish CPU-denied/unknown from truly failed navigation.
- **Acceptance:** Reasonable detours remain, no futile repeatedly probed blocked shortcut, and true sealed/unreachable scenarios still use terrain actions with existing budget/permission rules.
- **User playtest:** Closed fence/wall with an adjacent jumpable opening; truly unjumpable gap requiring legal construction; open-mouth structure with a safe way around.

### PHASE 2: Custom A* Pathfinding

**2A: Crossed-Owned Ground A***

- **Build:** A new bounded, incremental walking/sprinting path graph and search. Actual collision-clear, supported navigation nodes; loaded-world only; no “vanilla path must win” policy. Use existing Minecraft movement/collision as the executor temporarily.
- **Acceptance:** Flat ground, corners, hazards and ordinary doors yield sensible, short safe routes; no exponential/tick runaway. Relative travel-time performance is measured.
- **User playtest:** Chases around a small village, uneven hillside and simple maze.

**2B: Jumping Integrated Into A***

- **Build:** Typed `JUMP` and `SPRINT_JUMP` edges in the **same** route graph with walk/sprint/turn edges, using `CrossedMotionModel` for physically realistic takeoff, run-up, airtime, yaw and touchdown.
- **Acceptance:** One route can mix running and multiple jumps without oscillating between independent vanilla and parkour brains. No infeasible gap edges, skipped physics or cliff-edge launches.
- **User playtest:** Short parkour course with two gaps and several run-ups; compare with a long ground bypass.

**2C: Climbing and Elevation Integrated Into A***

- **Build:** Add `CLIMB`/`TOP_OUT` to the same graph using existing `CrossedMovementKit` and `crossed_nomad:crossed_climbable` tag. Model ascent/descent timing and safe elevation changes.
- **Acceptance:** Crossed plans run → jump → climb → continue along elevated ground as **one route**, with no pointless dive down to build back up. Stop on destroyed/invalid anchors.
- **User playtest:** Tree trunks and crowns at staggered heights, then a descent that really is shorter.

### PHASE 3: Custom Movement Controller

**3A: Custom Ground Locomotion**

- **Build:** Crossed-owned ground steering, walking/sprinting acceleration, slowdown and bounded turn behavior. A plan action owns the movement state; Minecraft handles actual collision/gravity.
- **Acceptance:** Cornering, sprinting, narrow approaches and direction changes feel intentional and do not cause sliding, clipping, artificial jerks or a performance regression.
- **User playtest:** Follow Crossed sprinting and cornering around buildings and on broad canopies.

**3B: Precision Takeoff and Momentum**

- **Build:** Precise acceleration/run-up alignment, takeoff timing and momentum preservation. One reconciled physics source shared by planner and executor, no double sprint impulse.
- **Acceptance:** Off-angle, lateral, low-ceiling and four-cell/extended jumps land within existing motion-fidelity tolerances; known safely assisted seed remains a recovery path if real momentum won't land.
- **User playtest:** Sideways crown takeoffs, long sprint jumps and low overhanging branches.

**3C: Air Control, Landings and Transitions (COMPLETE, DEPLOYED)**

- **Build:** In-air steering, grounded transitions, landing recovery and successive actions through a unified movement state machine. Retire remaining vanilla navigation-motion dependencies for Named pursuit only after parity tests.
- **Acceptance:** Smooth chained transitions, no double MOVE owners, no persistent sprint state after abort, physical falls/collisions honored.
- **User playtest:** Continuous jumps with quick turns, narrow landings, and interruptions mid-move.

### PHASE 4: Advanced Parkour and Pursuit

**4A: Continuous Advanced Parkour (COMPLETE, DEPLOYED)**

- **Build:** Longer physically proved mixed-move chains, better lookahead and route continuation; adopt mantle/recovery moves **only after** their physics executor and GameTests exist. Do not add magical jumps.
- **Acceptance:** One planned traversal crosses irregular canopies without a pointless reset between run, jump, climb, top-out and continued sprint.
- **User playtest:** Randomized trees with irregular crowns, partial blocks and gaps.

**4B: Predictive Player Interception (COMPLETE, DEPLOYED)**

- **Build:** Better capped movement prediction and interception-point evaluation; prevent chasing stale extrapolation. Make pursuers cut the player off when feasible rather than simply follow footprints.
- **Acceptance:** Straight running, gentle turns, sudden cutbacks, hidden targets and reacquisition are handled without overshooting or oscillating.
- **User playtest:** Zigzag/radical cutback at a tree line, then break line of sight briefly.

**4C: Failed-Parkour and Route Recovery (COMPLETE, DEPLOYED)**

- **Build:** Physical missed-jump recovery, alternate landing, climb/top-out or mantle where previously implemented, safe escape after changed terrain and intelligent selection of fallback actions.
- **Acceptance:** A failed hop does not cause repeated attempts at the same invalid link or endless construction/replanning. The recovery is physically possible and measurable.
- **User playtest:** Remove a landing/anchor mid-chase, force a near miss, then watch a safe recovery without infinite retries.

### PHASE 5: Optimization and Polish

**5A: Terrain Caching, Budgets and Replanning Efficiency**

- **Build:** Terrain/geometry-revision-aware cache, route prefix reuse, bounded incremental A* expansions and expensive physics checks, staggered replanning, unknown/deferred budget outcomes.
- **Acceptance:** No unloaded-chunk reads, runaway cache size, repeated expensive identical searches, or tick spikes from large candidate pools. Build/breach admission remains distinct from CPU backpressure.
- **User playtest:** Long pursuit through mixed forest/village terrain while generating ordinary server activity.

**5B: Group Performance, Stress and Final Reliability**

- **Build:** Group scheduling/coordination, duplicate-work reduction, telemetry and remaining behavioral polish. Measure 1, 10, 25 and 50 active Named Crew in representative fixtures; decide whether to expand to Hunter/Pack/Scattered only after proven stable.
- **Acceptance:** Expected improvement in route efficiency without pathological TPS loss, incorrect collision, world damage, desync or persistent route thrashing. GameTests/JUnit and save compatibility still green.
- **User playtest:** Group chase on multiple terrains and hardware-representative loads; identify whether individual Crossed behave differently under crowd pressure.

**There are precisely 14 agreed sub-phases:** 1A/1B/1C, 2A/2B/2C, 3A/3B/3C, 4A/4B/4C, 5A/5B. **DO NOT call them V3.1–V3.14 in user-visible progress reports.** Report “Navigation V3, Phase 1A” etc.

---

## 3. Existing V2/P1–P4 code architecture: what is already real

**Do not rebuild features that exist!** Inspect current source and improve it. The paths below are under `src/main/java/com/branrod/crossednomad/`.

| Component | Current job / important interface |
| --- | --- |
| `entity/Crossed.java` | **Abstract mod-owned Crossed base**, extends Minecraft `HostileEntity`, implements ranged interface, all four Crossed archetypes inherit here. Creates traversal goal and configures vanilla `MobNavigation`. |
| `entity/NamedCrewCrossedEntity.java` etc. | Concrete Named, Hunter, Pack and Scattered archetypes. Registered IDs remain unchanged. |
| `registry/ModEntities.java` | `crossed_nomad:scattered_crossed`, `pack_crossed`, `hunter_crossed`, `named_crew_crossed`, all `SpawnGroup.MONSTER`. |
| `entity/ai/CrossedTraversalGoal.java` | **Sole purposeful MOVE owner**, ~3804 lines at design. Owns objective, live paths, fresh probes, parkour decisions, climb execution, construction/breach, water handling, cancellations and debug. Main arbitration site. |
| `entity/ai/AutonomousParkourPlanner.java` | Bounded multi-hop parkour beam search; `MAX_ROUTE_HOPS=4`, `BEAM_WIDTH=6`, `MAX_FIRST_HOP_CHECKS=24`, `MAX_STAND_CHECKS=2048`, hard jump-check budget. `planRouteOrdinaryFirst` currently favors ordinary route with canopy-continuity exception. Scores pursuit distance progress rather than total arrival time. |
| `entity/ai/CrossedMotionModel.java` | Source of truth for physical jump prediction, sprint takeoff, yaw stepping, reach, support and collision fidelity. Extend rather than write a second physics model. |
| `entity/ai/PlayerParkourReplay.java` | Existing physical parkour executor: APPROACH, TAKEOFF, AIRBORNE, STEER, COMPLETE/ABORT behavior; velocity and live geometry checks. |
| `entity/ai/PlayerParkourTrail.java` | Observes and records actual player jump links; still useful evidence, not sufficient as the only route source. |
| `entity/ai/ParkourRouteCommitment.java` | Holds a sequence of successful autonomous hops, retains across minor target movement with validation. |
| `entity/ai/CrossedMovementKit.java` | **Existing untracked local source** from earlier P4: real custom climbing on tagged columns, safe top-out, emergency abort. Inspect before editing; do not accidentally lose it. |
| `entity/ai/PursuitTargetPredictor.java` | Capped player motion prediction and reversal handling; reuse in interception phases. |
| `entity/ai/CrossedTerrainPlanner.java` and exact action services | Separate building, pillar, bridge, breach and construction fallback under budget, safety evidence, shared coordination and block-policy restrictions. Not the first option on a viable natural path. |
| `util/CrossedNaturalPathProbe.java` | **Actual package is util, not entity.ai.** Fresh vanilla path probing that V2 uses. |
| `util/CrossedNavigationHelper.java` | Navigation geometry/path safety, partial route and support helpers. |
| `entity/ai/TraversalProbeBudget.java` | Shared probe admission and CPU backpressure; denial means unknown, not failed. |
| `mixin/EntityNavigationRequestMixin.java` | Tracks ownership/revision of vanilla navigation commands. Preserve no-competing-MOVE ownership. |
| `entity/ai/CrossedTraversalGuidance.java` | Route reuse, objective guidance, shared cached paths; cannot silently supersede V3 winner. |

**Verified V2 chokepoints in `CrossedTraversalGoal.java`:**

- Near original **lines 458–467**, the live vanilla path is safety-checked; `liveComplete` is calculated.
- Near **lines 622–629**, an active complete safe vanilla path causes an **early return**, preventing any chance to compare against a potentially much faster parkour shortcut.
- Near **lines 668–749**, even a freshly complete vanilla route is immediately adopted; parkour attempts are gated to useful partial or failed cases.
- `shouldAttemptParkourReplay(completeVanilla, usefulPartial, probe)` (near **line 3123**) explicitly returns false for complete vanilla paths.
- `tryStartParkourReplay` (near **line 1982**) and `tryStartAutonomousParkour` (near **line 2031**) currently **combine planning and movement commitment**; in 1A, create candidate evaluation that cannot itself move anything.
- `AutonomousParkourPlanner.planRouteOrdinaryFirst` around line **119** is an older policy. Separate “ordinary jump vs sprint jump” candidate merit from the new “walking vs parkour” decision; avoid stacking two unconditional preference systems.
- Main goal constants at original **lines 53–85** include `PROBE_INTERVAL=10`, `MAX_PLANS_PER_SERVER_TICK=4`, `MAX_PROBES_PER_SERVER_TICK=32`. Preserve/measure global admission, negative caches, revisions and exact geometry checks rather than increasing budgets blindly.
- Current planner considers only up to **4 parkour hops** and often identifies a **useful partial** rather than a complete target route. A short forward partial cannot be scored as a certified end-to-end intercept just because Euclidean distance improved.

**Scope separation:** Phase 1A changes high-level choice with **existing movement executors**. Phase 2 builds a unified graph. Phase 3 owns more of actual velocity/steering. Phase 4 extends ability quality and interception. Phase 5 polishes scaling. Do not perform these all simultaneously.

---

## 4. Critical hard rules, including which older rule was superseded

### KEEP unchanged unless a deliberate later V3 phase has proven an alternative

- `CrossedTraversalGoal` is one high-level MOVE owner. No extra competing goal or pathfinder may command the same entity simultaneously.
- `Crossed extends HostileEntity`, registered entity type IDs, hostile spawns, AI-targeting/combat and old save compatibility.
- Physical parkour with normal Minecraft collision/gravity, jump/takeoff steering and body-width support. **No teleport, setPosition snapping, noclip, or magically enlarged reach.**
- Game-world geometry and chunk existence validated **at action commit** and during movement as needed.
- Tested support safety on thin blocks, slabs, leaves, diagonal/offset approach, low roofs, real body clearance, turning, and knocked-back jumps. Preserve negative-control tests.
- Natural walking/parkour/climbing before world mutation *when they are viable*. Construction/breach must use actual failure evidence and its existing reservations, world policy, resource/build budgets and fairness.
- Never mistake **budget denial**, unloaded chunks or capped search depth for proof that a complete natural route does not exist. Such outcomes mean `UNKNOWN`/`DEFERRED`.
- Keep other archetypes on existing behavior until Named is stable.
- No stale path replay after target identity/dimension/objective changes; respect water, knockback, active terrain work and movement abort.
- No unnecessary destructive repo commands, arbitrary changes outside current sub-phase, deletion of in-world saves or removal of old JAR backups.

### INTENTIONALLY CHANGE in V3

- Historical `AGENTS.md`, `.claude/skills/crossed-nomad/SKILL.md` and `docs/MOVEMENT_SYSTEM.md` say “a complete safe vanilla route remains authoritative.” That is **not a permanent invariant anymore**. The user **expressly revoked it**. Phase 1A must replace it **for eligible Named pursuit** with cost-aware, safety-verified comparison.
- Older GameTests that insist on “must use vanilla route” because one exists should become **behavioral tests**: choose the faster genuinely safe route; never break/build unnecessarily; remain physically legal. **Do not simply delete or weaken physical assertions.** This change is now explicitly authorized, and future docs should be updated as each slice lands.
- Vanilla walking path generation/execution may temporarily remain a candidate in Phase 1 while new A* and custom motion are built. This is an engineering bridge, **not user demand to preserve vanilla**.

---

## 5. Full project file references to read next

Read in this order, in addition to this handoff:

1. `AGENTS.md`: conventions, owner invariants, testing/deploy workflow (**old default vanilla priority is superseded as above**).
2. `.claude/skills/crossed-nomad/SKILL.md`: project-specific real-PC testing, debug and deployment instructions.
3. `HANDOFF.md`: **1181 lines** of prior historic changelogs, actual bug reproductions, test receipts, Prism backups and movement architecture. Beware internally stale “immediate status” and HEAD sections near 950–1035. Its latest dated verified deployment note is around the **2026-10-08 18:17** entry near the beginning.
4. `docs/superpowers/specs/2026-10-10-crossed-navigation-v3-design.md`: **171-line agreed architecture**. It was authored before the user renamed releases to phases; technical architecture is still applicable, but map its old `V3.1–V3.4` headings to the final roadmap here.
5. `docs/superpowers/plans/2026-10-10-navigation-v3-1-route-choice.md`: **149-line RED-first route-choice implementation reference for 1A**. It was created before the final 14-sub-phase cadence; split its broader work into 1A/1B/1C if appropriate.
6. `docs/MOVEMENT_SYSTEM.md`: previous P1–P4 physical move-set research, current checks and old V2 priority. It also discusses **future mantle/hang**, not already deployed.
7. `docs/TESTING.md`, `docs/DEPLOYMENT.md`, `docs/AI_WORKFLOW.md`, `docs/AGENT_SKILLS.md`: verification, backups, source preservation, optional Universal Modder/other skills.
8. Key source/tests in Section 3 and `src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java`; `src/test/java/com/branrod/crossednomad/entity/ai/{CrossedTraversalGoalTest,AutonomousParkourPlannerTest,CrossedMotionModelTest,PlayerParkourReplayTest}.java`.

**Core repo:** `C:\Users\Brandon\Documents\crossed mod` (CoS workdir `/crossed-mod`).
**GitHub repo:** `BrodXI/crossedmodminecraft`.
**Branch:** `feature/parkour-pursuit`.
**Language/game:** Java 21, Fabric Minecraft Java **1.21.1**, Yarn mappings `1.21.1+build.3`, mod version `0.1.0`.

### Design documents and Git history

- `535f38e`: “Design Crossed Navigation V3 pursuit architecture”; spec committed.
- `196b94e`: “Plan phased V3.1 route-choice implementation”; **current HEAD before this handoff**.
- `c47aac0`: earlier “Extract Crossed motion model” committed code baseline, **NOT equal to all current dirty/deployed source**.
- Git branch was **ahead of origin by 2 commits** before this new handoff (design and first technical plan). Do not assume pushed. Verify with `git status`/`git log` on opening.

### Dirty/untracked working tree at handoff creation

These **pre-existed** this handoff. They are important real P3/P4 and further fixes, **not clutter to reset**:

Modified:

```text
HANDOFF.md
docs/AGENT_SKILLS.md
docs/MOVEMENT_SYSTEM.md
src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java
src/gametest/java/com/branrod/crossednomad/gametest/GameTestEntityAccess.java
src/gametest/resources/fabric.mod.json
src/main/java/com/branrod/crossednomad/entity/Crossed.java
src/main/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlanner.java
src/main/java/com/branrod/crossednomad/entity/ai/CrossedMotionModel.java
src/main/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.java
src/main/java/com/branrod/crossednomad/entity/ai/PlayerParkourReplay.java
src/test/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlannerTest.java
src/test/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoalTest.java
src/test/java/com/branrod/crossednomad/entity/ai/PlayerParkourReplayTest.java
```

Untracked:

```text
malformed C.../ directory (old accident; NEVER touch)
MODLOG.md
src/gametest/java/com/branrod/crossednomad/entity/ai/CrossedMovementKitGameTests.java
src/main/java/com/branrod/crossednomad/entity/ai/CrossedMovementKit.java
src/main/resources/data/crossed_nomad/tags/block/crossed_climbable.json
src/test/java/com/branrod/crossednomad/entity/ai/CrossedMotionModelTest.java
```

**Important:** Don't reset/stash/clean, checkout over user files or casually stage `git add -A`. Stage only intended paths; check `git diff --cached --name-only` before each commit. A later agent may choose to reconcile old dirty source into a separate verified baseline commit, but **do not overwrite it** just to get a clean Git tree.

---

## 6. Latest available tested/deployed state and how to confirm it

**Latest recorded actual deployment**, per the historic `HANDOFF.md` entry dated **2026-10-08 18:17**:

- Remapped candidate: `build/libs/crossed-nomad-0.1.0.jar`.
- Size: **786,295 bytes**.
- SHA-256: **`185C76D337B8A331A46835C46054A1658A8D39AA0F15C55796766A97F1CC826A`**.
- Reported in that receipt: final **314/314 required GameTests** and JUnit successful; `git diff --check` clean. This receipt covered wide canopy sprinting and world-coordinate ULP support correction, **not Navigation V3**.
- The previous JAR hash `D29C524F715B63F9F441B9D9B2E310BA090F7461FE32552C7AB1319F601D1177` was backed up. The receipt records exactly **one active Crossed JAR** afterward.
- **This is a historic receipt, not live verification on 2026-10-10.** Recheck installed hash and source before a new build. A previously generated JAR in `build/libs` may represent a different local working-tree state than HEAD.
- **No Navigation V3 gameplay code or V3 build/JAR has been completed or deployed.** Creating design documents is not a release.

Prism instance:

```text
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\logs\latest.log
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups
```

The user runs this specific Prism **`crossed`** instance, not an unrelated Minecraft installation. Verify the exact mods/backups location on disk before copying anything; historic logs describe some backups under `mods/backups`. Do not overwrite a running game DLL/JAR or disrupt a currently active game. Preserve Minecraft worlds and saves. The app has previously used CPU-conscious builds when other games are running.

**Basic real-PC checks:**

```powershell
Set-Location 'C:\Users\Brandon\Documents\crossed mod'
git status --short --branch
git diff --stat
git log -3 --oneline
Get-ChildItem 'C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods' -Filter 'crossed-nomad*.jar' |
  Select-Object Name,Length,LastWriteTime
Get-FileHash 'C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar' -Algorithm SHA256
```

If any path is missing, **investigate before concluding the mod disappeared**. The case above has been verified historically, not necessarily during this handoff tool call.

---

## 7. Testing, live debugging and deployment checklist

### RED → GREEN rules

For every behavior change, write a focused case proving the **first wrong decision**. The single best Phase 1A RED case is “a **physically executable**, complete shortcut must outrank a truly long, complete vanilla detour.” Keep a negative control where the shortcut landing is obstructed or the direct route is already the fastest.

The existing `CrossedTraversalGameTests.java` is a **large, already-dirty** file (about 5347 lines during architecture review). Useful test neighborhoods:

- `openEndedQuartzTroughUsesCompleteVanillaDetourForMovingSurvivalPlayer` around lines 458+: **a genuinely connected walkaround** and no world mutation. Do not force this to jump through quartz.
- `naturalDetourChasesWithoutBreakingOrBuilding`: valid detours remain acceptable.
- `ground_pursuit_unneeded_jumps`, `ground_pursuit_one_block_step_down`: open-ground running vs gratuitous jumps.
- `autonomous_parkour_canopy_continuity`, `autonomous_parkour_moving_canopy_pursuit`: multi-hop/canopy behavior and moving player.
- `p4_custom_climb`: climb and top-out, rather than construction, when physically feasible.
- `namedCrewBuildsWhenNoNaturalMovementOptionExists`: **required terrain fallback guard**, must stay strong and passing.
- `CrossedBaseMigrationSaveCompatGameTests`: old ZombieEntity save data loads through the current HostileEntity-root Crossed with same IDs/state.

**Verification commands** from repo root:

```powershell
.\gradlew.bat test --no-daemon --console=plain --max-workers=2
.\gradlew.bat build --no-daemon --console=plain --max-workers=2
git diff --check
```

The required `build` runs integrated required GameTests on this project. Use a focused test first, then the complete gate. A timed-out, half-read, red or unrun test is **not a passing receipt**. Report real fresh counts, do not reuse 314/314 as a new V3 test result.

**Actual physics fidelity matters**. Check airborne impulse, takeoff heading/yaw limitations, body clearance, landing, supported run-up, no teleport, no construction budget spent unless required, correct fall/abort after terrain changes. Unit-only “math looks plausible” is insufficient for a newly claimed playable movement behavior.

### Logging

Tag nearest Named:

```minecraft
/tag @e[type=crossed_nomad:named_crew_crossed,sort=nearest,limit=1] add crossed_nomad.terrain_debug
```

Other existing debugging: `crossed_nomad.ground_pursuit_debug`. Log prefixes include `[AutonomousParkourDebug]`, `[ParkourReplayDebug]`, `[GroundPursuitDebug]` and construction/terrain receipts. The earlier Phase 1A technical plan proposes new `[CrossedRouteV3Debug]` choice/ETA/plan-budget receipts when coded. **This prefix is not implemented yet**.

Capture video + `latest.log` around the same tick and distinguish genuine navigation faults from a player accidentally knocking Crossed, contaminated mock-player fixtures or invalid test geometry.

### Auto-deployment once a sub-phase is fully ready

1. Confirm an intended, reviewed diff, green required GameTests/JUnit, physically meaningful acceptance and no known blockers.
2. Build/locate **remapped** `build/libs/crossed-nomad-0.1.0.jar` with `remapJar`; do **not** deploy `-sources` or a development/unremapped JAR.
3. Identify exactly the currently active Prism Crossed JAR; record full SHA-256 and save a timestamped backup (never delete backups).
4. Copy the new JAR to the **same Prism instance**, then verify installed SHA-256 equals the tested remapped artifact.
5. Confirm exactly **one active `crossed-nomad*.jar`** in `mods`.
6. If Minecraft was closed for the swap, perform normal startup/load smoke checks. Provide what changed, exact validation evidence and **practical playtest scenarios**.
7. **Allow user playtest feedback before advancing to the next sub-phase**, unless the user explicitly changes this workflow.

**Do not ask another “may I deploy?”** after a fully validated gameplay sub-phase: the existing project instructions authorize automatic deployment. **Do not deploy docs-only changes or failing exploratory code.**

---

## 8. Historic movement milestones (not the new five V3 phases)

These were previous **P1–P4** projects, and exist so a new chat doesn't confuse them with V3's Phase 1A onward:

| Prior milestone | Actual completed capability |
| --- | --- |
| **P1** | Migrated from `ZombieEntity` to `Crossed extends HostileEntity`; eliminated accidental zombie-specific goals and state; maintained existing Crossed entity IDs and old-save compatibility. |
| **P2** | Extracted shared `CrossedMotionModel` with physics prediction/execution consistency tests. |
| **P3** | Physical sprint-jumping, extended run-ups, level canopy continuity and reliable yaw/takeoff physics. |
| **P4** | Physical tagged-trunk/leaf climbing with safe top-out and abort, plus realistic off-angle jump fidelity, implemented through `CrossedMovementKit` under the sole traversal MOVE owner. |
| **Later Oct 8 repairs** | Reopened restricted construction during direct-player-evidence SEARCH; fixed slow sprinting on broad supported leaf canopies; refined world-coordinate rounding in run-up geometry; historical latest recorded 314/314 GameTests. |

The user knows these existing capabilities and wants **a new architecture for choosing efficient pursuit routes and eventually controlling locomotion**, not another patch that only prevents falls.

---

## 9. Immediate Phase 1A work order: no additional design meeting required

The user has already approved **full custom Crossed navigation**, **5 phases**, **14 playable sub-phases** and the old/new hierarchy choice. Proceed with technical implementation when requested or when the fresh conversation is expressly to “continue this handoff.” Don't restart a debate over vanilla vs HostileEntity or rename Crossed to a superclass name.

1. Read this file; inspect current `git status`, working diff, `HANDOFF.md`, V3 spec, Phase 1A technical reference, `CrossedTraversalGoal.java`, `AutonomousParkourPlanner.java`, motion model, physics executor and tests.
2. Verify the installed Prism JAR and compare to current source. Existing P3/P4 code may be **uncommitted but deployed**. Never discard it.
3. Scope **only Phase 1A**. Begin with a small physically sound test of Named Crew with a complete walking detour and a strictly better certified safe parkour intercept.
4. Prove **RED before the fix**: currently the complete safe live path returns without considering parkour. Capture first wrong tick/route selection.
5. Extract side-effect-free **candidate search** and a pure cost/completeness selector. Don't let a candidate search itself call `commitAutonomousHop` or stop an owned path. Use current planner admission. Choose a shortcut only when the executable chain provides enough certified arrival evidence to justify it. Compare real expected ticks, not blind progress.
6. Integrate arbitration **ahead of the complete-path early return** for `NAMED_CREW` + `PURSUIT` + valid `PlayerEntity`. Keep one motion commitment, physical revalidation, existing retentions/abort, and non-Named compatibility.
7. Keep 1A small: long-horizon partial shortcut scoring, sophisticated hysteresis and terrain fallback arbitration can land in **1B/1C**; custom ground A* starts only in **2A**. Do not confuse 1A with the complete historic “V3.1” file.
8. Run RED/GREEN unit tests, real GameTests, full required build, `git diff --check`; review CPU evidence and regressions.
9. Once complete, **back up and deploy Phase 1A**, report hash/count/tests, and provide a jump-vs-detour scenario for the user's personal playtest. Stop before 1B; honor their feedback.

**Recommended top-level successor task:** “Continue Crossed Navigation V3 from `CROSSED_NAVIGATION_V3_NEW_CHAT_HANDOFF.md`. Start **Phase 1A** only. Preserve the dirty repo, follow the design/technical plan with RED-first GameTests, validate, auto-deploy when ready, then let me playtest before 1B.”

---

## 10. What was completed in the chat that created this handoff

- The user and assistant jointly selected the V3 architecture and refined it to **5 named phases, 14 sub-phases** for rapid gameplay feedback.
- Minecraft 1.21.1 Yarn source was inspected and **`HostileEntity` correctly retained**. The temporary `PathAwareEntity` migration attempt was reverted; no gameplay inheritance migration was shipped.
- The design specification was saved and committed at `535f38e`.
- A technical shortcut-selection plan was saved and committed at `196b94e`.
- This handoff was generated from the active CoS real-PC repository, not guessed from a stale conversation summary.
- **No Navigation V3 gameplay code, RED 1A test, V3 JAR or V3 deployment has yet been completed.** All new sub-phases begin as **pending**, with **1A next**.

### End-of-handoff checklist for the future agent

- [ ] User's last decision is **5 phases / 14 sub-phases / short playable deployments**.
- [ ] Goal is **direct intelligent pursuit, minimal unnecessary detours**, not solely tree fall recovery.
- [ ] Own custom A* and control eventually; **keep Minecraft collision/gravity and HostileEntity superclass**.
- [ ] Override **old unconditional vanilla route priority** for V3 Named pursuit, with physical and behavioral regressions.
- [ ] Reuse the real existing physics/executor/planner rather than starting over.
- [ ] Preserve all current dirty tracked/untracked work; inspect exact live JAR SHA.
- [ ] **Start 1A**, not 1B, Phase 2, a complete rewrite, or an unrelated CoS/app task.
- [ ] Follow RED → GREEN → full build → auto-deploy → user playtest after **each** sub-phase.
- [ ] Update factual handoffs/plan progress after each completed deploy, recording real counts/hashes and any user-requested change to the roadmap.

**This handoff is intentionally comprehensive, but the 1181-line `HANDOFF.md`, V3 design and 1A technical plan remain complementary, authoritative evidence for fine-grained historic implementation details. Read the actual current code and live receipts before changing them.**
