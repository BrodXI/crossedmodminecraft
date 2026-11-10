# Crossed Movement System — Beyond Vanilla (Proposal)

Status: **P1 base migration is deployed and live-accepted** (2026-10-04), and the later sprint-parkour/custom-climb movement slices are now deployed too. The 2026-10-07 pass hardened tagged physical climbing and added mapped-1.21.1 off-angle jump fidelity: normal takeoff now respects vanilla `MoveControl`'s 90-degree-per-tick body-yaw limit instead of assuming an instantaneous perfect turn.

## 1. Why

Current facts, verified in source on 2026-10-03:

- `Crossed extends HostileEntity` (`entity/Crossed.java`); all four archetypes derive from this Crossed-owned root. `AbstractCrossedEntity` no longer exists.
- The body is entirely vanilla: `MoveControl` steering, `JumpControl` with the default ~0.42 jump strength, `LivingEntity.travel` physics (takeoff-tick ground friction, then 0.02 air input and 0.91 air drag), ground `MobNavigation`, a vanilla physical step height of 0.6 blocks (with one-block path steps handled by jump control rather than a one-block physical step), climbing only on vanilla climbables (ladders, vines), and it never sprints.
- The renderer is `BipedEntityRenderer` with `CrossedEntityModel extends BipedEntityModel`, Crossed-owned main/armor model layers, held-item rendering, and armor rendering. It has no `ZombieEntityModel`, `AbstractZombieModel`, or zombie model-layer dependency.
- The brain is already strong: `CrossedTraversalGoal` (sole MOVE owner), `AutonomousParkourPlanner` (bounded multi-hop beam search), `ParkourRouteCommitment`, `PlayerParkourReplay`, and since 2026-10-03 a vanilla-faithful jump simulator (`CrossedTraversalGoal.simulateParkourJump`) proven against real touchdowns by six fidelity GameTests.

The 2026-10-02/03 parkour passes found that most remaining tree-chase failures come from the brain asking a vanilla humanoid body for movement it cannot yet do. A missed or impossible jump ends on the ground, and the only way back up is terrain construction (pillar/bridge). Further planner tuning has diminishing returns until the physical move set grows beyond current walking/parkour replay.

## 2. Goal

Named Crew Crossed pursue through trees and canopies with a **physical, peak-human move set**, and recover upward by *moving* (climb, mantle) instead of building whenever a physically valid movement exists.

Success, stated as a checkable outcome for the whole program:

- In the required canopy GameTests, and in a new benchmark of generated canopy chases, Named reaches the player's canopy level without placing blocks whenever a climbable or mantleable route exists within the move set's limits.
- Every new move is executed through `CrossedTraversalGoal` with real velocity, re-validated against the live world every tick, and its predicted motion matches the real in-game motion in a fidelity GameTest.
- All existing required GameTests and JUnit tests stay green without weakening any assertion.

## 3. P0 decisions

| # | Decision | Options | Resolved choice |
|---|---|---|---|
| D1 | Power level | peak-human (climb, mantle, sprint-jump) vs superhuman (double jump, wall-run) | **Peak-human.** Fits the Crossed (insane but human) and keeps chases escapable. |
| D2 | Who gets it | Named Crew only vs all Crossed archetypes | **Named Crew first**; widen only after live acceptance. |
| D3 | Trees stop being safe | accept, or add counterplay (climb slower than a sprinting player, audible climbing, cooldowns) | Accept, with a climb speed below player sprint so outrunning stays possible. |
| D5 | Base class | migrate off `ZombieEntity` entirely; choose `HostileEntity` vs `PathAwareEntity` and explicitly preserve/drop inherited zombie behavior | **Resolved and implemented: `Crossed extends HostileEntity`.** Crossed keeps its own archetype loadouts/enchantment pass and general loot pickup, while zombie-only goals, reinforcement/stat systems, conversion state, baby/jockey state, door-breaking state, seasonal equipment, fire-on-hit, zombie sounds, and other zombie-only mechanics are removed. |
| D6 | Climbable surfaces | logs + leaves only vs a data tag | **Use `crossed_nomad:crossed_climbable`**, defaulting to logs, wood, leaves, and vines, so the surface set is data-driven and testable. |

## 4. Move set (v1, in build order)

Numbers marked "vanilla" must be re-verified against Minecraft 1.21.1 before use, for example with `javap -c -p` on classes extracted from the Yarn-mapped jar under `.gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-*/`, or via Loom `genSources`.

P0 verified against the local Minecraft 1.21.1 Yarn build.3 mapped jar: default jump strength ~0.42, sprint jump impulse 0.2 along body yaw, sprint movement-speed modifier ~+30%, normal gravity 0.08, vertical damping 0.98, air movement input 0.02, ordinary block slipperiness 0.6 (ground friction ~0.546), custom-climb reference clamps X/Z to +/-0.15 and falling Y to >= -0.15 with a 0.2 upward seed on colliding/jumping climb, default physical step height 0.6, and `MoveControl.State.MOVE_TO` limits body-yaw correction to 90 degrees per tick. Crossed's registered body is 0.6 blocks wide by 1.95 high. Sprint/replay, custom-climb/top-out, and off-angle takeoff behavior now have required in-world GameTest coverage.

### M1 Sprint jump (smallest change)
- What: Named sprints during the final run-up and takes off sprinting.
- Physics: Minecraft 1.21.1 `LivingEntity.jump` adds a horizontal impulse of 0.2 along body yaw while sprinting, and the sprinting attribute modifier adds about 30% movement speed. Current parkour already seeds horizontal takeoff velocity at 0.20..0.48 b/t from `PlayerParkourReplay`; P2 must model one combined takeoff and must not blindly stack the vanilla +0.2 impulse on top of the existing maximum seed.
- Effect: extends reach toward player-level distance (target: level jumps of about 4 to 4.5 blocks).
- Planner: extends the jump envelope only where the shared motion model, with sprint state, heading, and the reconciled pre-jump velocity modelled, proves touchdown. The resulting envelope must stay inside the chosen peak-human move set.
- Risk: sprint state must be cleared on landing/abort so walking pursuit does not stay boosted.

### M2 Climb (biggest payoff for trees)
- What: Named climbs upward along explicit vertical columns in `crossed_nomad:crossed_climbable` and physically tops out onto a proven safe stand. The deployed default tag contains `#minecraft:logs`, `#minecraft:leaves`, and `minecraft:vine`. Custom down-climbing is not implemented yet.
- Physics: ladder-like and vanilla-shaped. In Minecraft 1.21.1 the vanilla climbing path clamps X/Z to +/-0.15, clamps downward Y to at least -0.15, calls landing logic that resets fall distance, and a colliding/jumping climber receives a 0.2 upward seed before normal gravity/damping. Treat 0.2 as a boost seed, not sustained climb speed. Custom CLIMB must deliberately handle the fall-distance reset rather than inheriting it accidentally. Any climbing hook is gated by CLIMB so merely touching a tagged wall never enables custom climbing.
- Uses: (a) **recovery**: after a miss or when below the player's canopy, climb a trunk instead of pillaring; (b) **route step**: climb a crown's side to reach a higher crown.
- Exit: top-out onto a safe stand (with a short mantle) or abort when the surface disappears or the target leaves.

### M3 Mantle / ledge grab
- What: from the ground or mid-air, grab a ledge whose top is within reach and pull up onto it.
- Uses: (a) **near-miss rescue**: a parkour jump that lands short catches the landing edge instead of falling; (b) climbing onto a stand 1 to 2 blocks above.
- Physics: HANG uses bounded velocity/acceleration to hold against a continuously validated grabbable ledge, then MANTLE pulls up over a fixed number of ticks along a collision-checked path. Do not set a persistent `noGravity` flag; HANG must end immediately when its ledge proof fails. No position snapping.

### M4 Controlled drop (optional, v2)
- What: lower over an edge, hang, drop to a stand further below than today's -2 limit while respecting the entity's live `getSafeFallDistance()` and fall-damage rules. `getMaximumPlannedDrop()` alone is not sufficient because Named can have a stricter effective safe-fall distance.

## 5. Architecture

- **Ownership unchanged:** `CrossedTraversalGoal` remains the sole MOVE owner. New moves are executed by a `CrossedMovementKit` state machine that the goal drives, the same way it drives `PlayerParkourReplay` today.
- **Goal lifecycle integration:** an active movement-kit phase participates in the same `canStart`/`shouldContinue`/`canStop`/top-of-`tick` ownership gates that protect active parkour replay today. `CrossedTraversalGoal.stop()` performs one centralized movement cleanup so sprint state, movement mode, MoveControl intent, and route state cannot leak when a goal stops or a move aborts. Higher-priority water handling may take over only after the movement mode has aborted cleanly.
- **One motion model, grown phase by phase:** `CrossedMotionModel` owns jump prediction, takeoff math, sprint-jump physics, shared stand resolution, and mapped `MoveControl` yaw stepping. `PlayerParkourReplay` still owns jump timing/decision state; `CrossedMovementKit` currently owns custom climb execution. Hang/mantle and any future executor unification remain later work. Planner validation, execution prediction, and fidelity GameTests must continue to share the same physical rules.
- **Entity hooks (minimal):** add only the server-side movement state needed by the phase being implemented. Do not add client synchronization until a client-visible consumer requires it. Any custom `isClimbing`/movement behavior must be active only in the explicit movement mode while preserving vanilla ladder/vine behavior outside that mode; normal walking remains vanilla. Entering CLIMB also excludes concurrent terrain execution so existing pillar logic cannot mistake movement-kit climbing for its own vanilla-climbable ascent.
- **Planner:** add SPRINT_JUMP, CLIMB, and MANTLE edges only in their owning phases. Represent them as typed movement edges rather than overloading `PlayerParkourTrail.Link`, which remains a jump-link record. New edge discovery and validation share hard per-plan edge/geometry/stand-probe budgets with the existing search, preserve frontier fairness across edge types, and use global movement-plan admission so many Named cannot run expensive searches at once. Admission denial is DEFERRED/UNKNOWN, never NO_ROUTE, so CPU backpressure cannot authorize building. Every climb/mantle geometry read expands the failed-plan geometry receipt/revision bounds so changed trunks or ledges invalidate cached failures.
- **Priority (Navigation V3 Phase 1A, Named player pursuit):** a complete, safe vanilla walking path is compared with a certified physically executable local parkour shortcut by expected total arrival time. Parkour must save at least 15% relative to walking; incomplete/uncertain parkour stays out of the comparison. Other archetypes and objectives retain the prior natural-traversal precedence. Both walking and certified jumping outrank unnecessary terrain construction/breach.
- **Phase 1B, Named player pursuit:** a complete, currently owned, safe and player-reachable walking route can preserve its probe cadence through short target jitter instead of restarting on each one-block sidestep. Frozen player/course and endpoint checks, bounded age/drift, live endpoint and geometry safety, and meaningful turn/target-change invalidation prevent stale pursuit. Existing parkour route retention and physically atomic jumps remain intact. This is route-commitment hysteresis, **not** the eventual unified Crossed-owned A* graph or custom ground controller.
- **Phase 1C, Named player pursuit:** safe complete walks remain viable but do not automatically beat an immediately reachable, physics-certified direct tagged-column climb ending at the live player's stand. The climb must be estimated to save more than 20% of walk ETA and pass supported stand/top-out, body-sized approach, loaded collision geometry and global planner admission. The existing single MOVE owner starts and ticks the physical `CrossedMovementKit` climb. Ordinary walks, uncertain/partial climbs, invalid or blocked columns, non-pursuit goals, other archetypes and actual unreachable scenarios keep existing path/parkour/terrain fallback policies. This is **not** a full mixed-edge path planner (Phase 2).
- **Abort contract:** reversible movement modes must clear immediately when their live surface/ledge proof fails, the target materially changes, the relevant chunk is unavailable, or damage/knockback invalidates the move. Mode-specific velocity/sprint state is cleared on every COMPLETE/ABORT/goal-stop path. Airborne committed jumps retain their existing bounded atomic behavior.
- **Execution convergence (future target):** if hang/mantle is added, evaluate whether `CrossedMovementKit` should become the single physical executor for jump/climb/hang/mantle so an airborne jump can transition directly into a validated HANG/MANTLE rescue. The deployed system intentionally still keeps jump execution in `PlayerParkourReplay` and climb execution in `CrossedMovementKit`, both driven by `CrossedTraversalGoal`.
- **Takeoff heading:** sprint-jump prediction and execution use the same explicit heading. Concurrent LOOK-only combat goals may keep looking/firing, but they must not silently rotate the body yaw used for the sprint impulse between prediction and takeoff.
- **Failure backoff:** a physically invalid or aborted natural edge receives a short edge/geometry-revision-aware cooldown so repeated failed climb/mantle probes cannot starve the construction fallback.
- **Client/presentation:** deferred from P0. P5 decides presentation independently after server physics are accepted; it must not change movement semantics.
- **Debug receipts:** a `MovementDebug` prefix (SPRINT_TAKEOFF, CLIMB_START/TOP/ABORT, GRAB, PULL, MANTLE_COMPLETE/ABORT) behind the existing `crossed_nomad.terrain_debug` tag.

## 6. Invariants (carried over, non-negotiable)

- No teleport, position snapping, or `setPosition`-based traversal; all motion is velocity plus vanilla collision.
- `CrossedTraversalGoal` is the sole purposeful MOVE owner.
- A complete safe vanilla path stays a valid and preferred fallback; in Navigation V3 Phase 1A Named player pursuit, a separately certified, substantially faster local parkour shortcut may preempt it.
- Live geometry is re-validated immediately before and during every move.
- Natural movement beats building; building stays the fallback.
- Existing safety rules and acceptance tests are never weakened to let a move through.

## 7. Validation plan

- **Fidelity GameTests** per move: predicted vs real position and tick, same pattern as the six jump fidelity tests.
- **Behavior GameTests:** miss then climb back up (no construction); short jump then mantle; sprint-jump reach; climb aborts when the trunk is broken mid-climb; no wall-sticking in walking mode; no clipping into blocks; a safe vanilla path wins when faster or when no complete jump can be certified, but a meaningfully faster certified shortcut wins in eligible Named pursuit.
- **Regression:** all existing required GameTests (293 at the P1 deployment gate) and JUnit (502) stay green.
- **Terrain fallback preservation:** every phase keeps all existing construction/breach GameTests green and includes a required guard proving terrain construction still engages when no valid natural movement option exists. Natural-movement work must never turn CPU/admission failure into a false `NO_ROUTE` or permanently starve the build/breach fallback.
- **Metric:** construction starts and falls per canopy chase must go down versus the pre-movement baseline, measured on the same fixtures.
- **Live:** CoS acceptance in the Prism instance with debug receipts and video.

## 8. Phases (each independently reviewable and deployable)

| Phase | Content | Exit gate |
|---|---|---|
| P0 | Decisions D1-D3 and D5-D6, design review, pre-mortem | Signed-off plan including the inherited-behavior keep/replace matrix |
| P1 | **COMPLETE / DEPLOYED:** `Crossed extends HostileEntity`, Crossed-owned renderer/model, legacy-save tolerance, no active zombie subsystem | Old-format saved Crossed NBT loads; renderer has no zombie type/model dependency; all required JUnit/GameTests and terrain fallbacks green; live same-world/client acceptance complete |
| P2 | Refactor simulator into `CrossedMotionModel` (no behavior change) | All tests green; fidelity tests unchanged |
| P3 | M1 sprint jump | Fidelity + reach GameTests; no regressions |
| P4 | M2 climb (recovery first, then route step) | Miss-recovery GameTest builds nothing; abort/safety tests |
| P5 | M3 mantle / ledge grab, near-miss rescue | Rescue and pull-up GameTests |
| P6 | Presentation and polish | Visual review in Prism |
| P7 | M4 controlled drop (optional) | Own fidelity + safety tests |

### Parallel ground-pursuit quality track

This track is RED-first and can be implemented independently of the move-set phases after the owning bug is reproduced. It must not be "fixed" by increasing global speed or adding extra jumps before the first wrong transition is known.

- **G1 excessive ground jumping / falling behind:** deterministic GameTest with Named pursuing a controlled moving player over open ground plus targeted partial-block variants. Measure distance-to-player over time, unintended airborne transitions, path replacements, and the exact node/MoveControl state immediately before each jump. Add a debug-tagged live recording of the same class of chase. Suspects such as MoveControl auto-jump, partial-block node height and repath churn remain hypotheses until the RED trace identifies the first wrong transition.
- **G2 one-block step-down circle:** deterministic GameTest where the target crosses a single one-block descent on an otherwise constrained straight pursuit lane. Capture path node sequence, current node index/target, actor heading/velocity, path replacement count and target-position revision. The regression must fail on the first unnecessary lateral/backward transition or bounded excess path length, not merely on total chase time. Add a debug-tagged live recording. Suspects include target-drift repath churn and post-step node overshoot, but the owner is chosen from the trace.
- **G1 RED fixture:** `namedGroundPursuitDoesNotWastePaceOnUnneededJumps` uses a wide straight runway and a deterministic moving Survival target 8-10 blocks ahead. Run it on full stone and a constant-height partial-support lane. Require a complete vanilla route and zero parkour/construction. After warmup, count only powered grounded->airborne takeoffs (not passive drop airtime), require bounded lateral deviation/no fall damage, and compare Named's steady horizontal pace/gap slope with the calibrated target pace.
- **G2 RED fixture:** `namedPursuitDoesNotCircleAfterOneBlockTargetStepDown` uses a wide upper runway followed by a floor exactly one block lower. A diagnostic variant has the target cross the edge then stop; the acceptance variant continues straight. Require a complete vanilla path and zero parkour/construction. The first RED transition is the first >90-degree heading reversal or sustained negative pursuit-progress segment after the drop; Named must cross the edge in a bounded window without an added powered jump or material lateral excursion.
- **Ground debug receipts:** add a `GroundPursuitDebug` stream behind `crossed_nomad.terrain_debug`: `PROBE` records target drift/reason, pre/post traversal request revision, live/fresh path identity, completion/end/length, node index and current/next node; `NAV_NODE` records path identity/revision, node index, navigation target and adjusted target Y; `MOVE_JUMP_ARM` records MoveControl target/state, actor Y, delta-Y, step height, nearby collision evidence and JumpControl activation; `TAKEOFF/LAND` classifies powered jump versus passive drop and records velocity/progress/gap; `TURN` records heading reversal plus node and direct-target directions. Request revision and path identity are both required so Crossed reissue churn can be distinguished from vanilla `recalculatePath`.
- **Owner rule:** if the fresh path itself points side/back, investigate vanilla node/path geometry; if the symptom starts exactly when Crossed reissues an otherwise-good route, fix `CrossedTraversalGoal`; if path identity changes under a stable Crossed request revision, investigate vanilla navigation recalc; if path/node is correct but advancement is wrong, investigate `EntityNavigation`; if adjusted target is correct but jump arms, investigate `MoveControl`; if adjusted target Y is wrong on partial support, investigate `adjustTargetY`/`LandPathNodeMaker`. No owner is chosen before the RED receipt proves the first wrong transition.
- **Sprint calibration:** do not use the existing canopy `0.12 b/t` fixture speed. Calibrate a real vanilla player's straight sprint on uniform stone, discard acceleration, and use the measured steady server-side horizontal b/t as the deterministic moving-target pace. Record Named's median b/t and chase-gap slope alongside it.
- **Ground-pursuit acceptance:** do not weaken safe-path or complete-vanilla-route authority. All parkour, construction and breach tests remain green. The user resolved the pace policy: **Hunter and Named only** must be able to keep pace with a continuously sprinting player on open ground; Pack and Scattered do not receive that requirement. The implementation is intentionally terrain-gated: only a real sprinting-player pursuit on broad supported, non-canopy ground gets the higher pace, while constricted passages, unsafe edges, active terrain work and canopy supports retain ordinary pursuit speed.
- **Current RED/GREEN evidence (2026-10-03):** `namedGroundPursuitDoesNotWastePaceOnUnneededJumps` initially failed only the chase-gap/pace contract: Named sustained about `0.2614 b/t` against the deterministic `0.28 b/t` sprint target, with zero counted powered jumps. A blanket pursuit-speed increase made the pace tests green but broke three terrain-safety GameTests, proving that global speed was the wrong policy owner. The scoped open-ground sprint policy plus Hunter coverage now passes the full **293/293** required GameTest gate. The deterministic one-block step-down fixture remains green and therefore does **not** yet reproduce the user's reported live circle; no speculative circle/pathfinding fix is authorized until a live/debug receipt reproduces the first wrong transition.

## 9. Does not count as done

- Movement achieved by teleporting, snapping, or setting position directly.
- Movement executed outside `CrossedTraversalGoal` ownership.
- Making every wall climbable or letting Named stick to walls outside CLIMB mode.
- Loosening existing validation, tolerances, or tests to get a move accepted.
- Animations without matching physics, or physics without a fidelity test.
- Tests that only check counters without asserting real position, height, and no construction.

## 10. P0 pre-mortem outcome

- **Mode leakage / competing control:** one centralized movement reset must restore NORMAL mode, sprint=false, MoveControl intent, route state, and any mode-local physics on COMPLETE, ABORT, target loss/change, death/removal, goal stop, geometry failure, and terrain/navigation handoff. Active movement phases use the same goal lifecycle gates as active parkour replay today.
- **Fall-distance abuse / wall sticking:** custom CLIMB or HANG requires a concrete reachable anchor face/ledge and cannot be admitted by incidental wall contact. Preserve/resolve pre-grab fall state deliberately; never use vanilla climbing's fall-distance reset as a free fall-damage eraser.
- **`isClimbing()` cross-talk:** normal mode preserves vanilla ladder/vine behavior; custom CLIMB is cleared before terrain work so the existing pillar executor cannot mistake movement-kit climbing for its own ascent condition.
- **Live geometry and chunk changes:** revalidate anchor shape, ledge/top stand, body corridor, and loaded-chunk state before every applied movement tick. Never force-load a route just to keep a move alive.
- **Damage / knockback:** reversible climb/hang/mantle aborts on damage or external knockback without overwriting the impulse; a short re-grab cooldown prevents immediate magnetic reattachment.
- **Prediction drift:** every move gets an in-world predicted-vs-real fidelity GameTest using Named's real bounding box and tick count, plus negative collision/safety controls.
- **Search/CPU blow-up:** all new edge discovery consumes shared hard budgets and global admission; budget denial defers rather than proving no route.
- **Construction starvation:** failed natural moves back off and eventually yield to terrain fallback; natural movement may preempt only reversible pending terrain work.
- **Escapability:** climb speed is an explicit movement-mode cap independent of Named's movement-speed attributes and is kept below a sprinting player's escape pace; live P3/P4 acceptance includes an actual sprint-away chase.

## 11. P1 base-migration inventory and resolved decisions

`HostileEntity` is the implemented direct base. `PathAwareEntity` would require rebuilding hostile sound category, Peaceful/despawn behavior, `Monster` semantics, spawn helpers, and other behavior Crossed already wants. The entity registry IDs remain unchanged.

The former `ZombieEntity` base contributed the following behavior. The user accepted the recommended keep/drop set, then explicitly tightened the result to: "entirely remove the zombie components and make it its own system." The implemented P1 result is:

| Behavior inherited from Zombie | Current effect | Recommendation |
|---|---|---|
| Crossed custom spawn loadouts + vanilla enchant pass | Zombie `initialize()` is currently what calls each Crossed archetype's overridden `initEquipment(...)` and then `updateEnchantments(...)` | **KEEP explicitly** in Crossed initialization; otherwise natural-spawn gear silently disappears |
| Random loot pickup admission | Zombie `initialize()` randomly enables `canPickUpLoot` from local difficulty | **KEEP explicitly** as Crossed scavenging behavior if exact gameplay preservation is desired |
| Random vanilla door breaking | Zombie spawn/load can call `setCanBreakDoors(true)`, add a priority-1 `BreakDoorGoal`, and alter MobNavigation door policy | **DROP**; Crossed already has `CrossedOpenDoorGoal`/breach and this can create a hidden competing MOVE owner |
| Zombie reinforcement system | Natural-spawn zombie modifiers can make the reinforcement attribute nonzero; on Hard, damage can spawn ordinary vanilla zombies | **DROP**; this is accidental zombie behavior and can spawn the wrong entity family |
| Zombie-only random spawn modifiers | Extra zombie knockback/follow-range/rare leader-health bonuses apply on top of the generic MobEntity spawn variance | **DROP** unless the user explicitly wants this extra zombie stat variance preserved |
| Baby/chicken-jockey path | Crossed forces adult, but ZombieData's baby branch can still attempt a chicken jockey before `setBaby(false)` finishes the contract | **DROP**; preserve always-adult Crossed without zombie baby tracker/jockey state |
| Halloween pumpkin head | Zombie initialization can equip a pumpkin/jack-o-lantern on Oct 31 when the head slot is empty | **DROP** unless the user wants the seasonal easter egg preserved |
| Fire-on-hit | An unarmed Crossed that is itself burning can ignite its melee victim using Zombie `tryAttack` | **DROP** unless explicitly desired |
| Zombie ambient/hurt/death/step sounds | Former Crossed audio came from the zombie base | **DROP** under the user's final own-system direction; Crossed no longer overrides zombie sound events |
| Charged-creeper zombie-head drop | Zombie `dropEquipment` can produce a zombie head | **DROP** unless explicitly desired |
| Zombie pickup exceptions | Zombie denies the baby-jockey egg case and refuses glow ink sacs; the rest delegates to Hostile | **DROP the zombie-specific exceptions** and use Hostile/Mob pickup semantics |
| Daylight burning / drowned conversion / vanilla villager zombification | Crossed already disables or replaces these with its own systems | **DROP zombie hooks**; intended Crossed behavior stays unchanged |
| Zombie NBT/tracked state | Saved keys `IsBaby`, `CanBreakDoors`, `InWaterTime`, `DrownedConversionTime`; runtime tracked BABY/ZOMBIE_TYPE/CONVERTING_IN_WATER | **LOAD-TOLERANT only**: old saves may contain them, but migrated Crossed ignores them and does not re-emit them |
| Zombie renderer type bound | `ZombieEntityModel<T>` requires `T extends ZombieEntity` | **REPLACED with `CrossedEntityModel<T extends Crossed> extends BipedEntityModel<T>`**, Crossed-owned model layers, and a directly owned `CrossbowPosing.meleeAttack(...)` pose |

P1 now has a registered save-compatibility GameTest suite for all four entity IDs. It loads old-format synthetic Crossed NBT through `EntityType.loadEntityWithPassengers`, verifies concrete entity type/registry ID plus representative Mob/Crossed state, health/equipment/persistence/attributes, ignores and does not re-emit obsolete `IsBaby`, `CanBreakDoors`, `InWaterTime`, and `DrownedConversionTime`, strips legacy zombie-only attribute residues while preserving MobEntity's generic `minecraft:random_spawn_bonus` on follow range, and completes a serialize/reload round trip. Live acceptance still includes a same-world smoke: save under the old JAR, load under the migrated JAR, verify UUID/type/state, save/quit, and load once more.

Construction fallback gets one new required invariant before P1 is accepted: `namedCrewBuildsWhenNoNaturalMovementOptionExists`. Its fixture uses non-climbable stone/bedrock geometry and a full-width gap beyond the move-set envelope. It first proves no complete safe natural route, then requires real support mutation, `constructionStarts > 0`, exact build-budget debit, legal-cell-only changes, retained target, and real forward progress. Escalation or merely pending construction cannot satisfy the test. This guard stays unchanged through P1-P7.

## 12. P2 Claude Code brief (motion-model extraction; held until P1 base migration is accepted)

**Objective:** After P1 base migration is live-accepted, extract the currently deployed jump prediction/takeoff math into a single `CrossedMotionModel` without changing gameplay behavior. This phase creates the physics ownership seam required by later sprint/climb/mantle phases; it does not add a move.

**Exact success predicate:**

- `CrossedMotionModel` owns the existing jump simulation, commanded-speed floor, takeoff horizontal seed/limits, and the immutable scalar inputs actually consumed to reproduce the current Named jump (body dimensions, gravity, derived movement speed, launch surface/friction data, jump velocity, and grounded state).
- `PlayerParkourReplay` retains bounded timing/decision state and takeoff-edge geometry, but no independent horizontal-physics formula that can diverge from the model.
- `CrossedTraversalGoal` uses the model for physical link validation and execution inputs with the same decisions/touchdowns as the pre-P1 code.
- The six existing simulator-vs-real GameTests keep their geometry and tolerances unchanged and remain green; the branch/no-construction behavior regression remains green.
- No sprint, climb, hang, mantle, controlled drop, planner-priority change, client tracking, animation, base-class work, or new movement authority is introduced.

**Does not count:** moving only `simulateParkourJump` while leaving `PlayerParkourReplay.takeoffVelocity` as a second physics owner; changing reach constants/tolerances; changing planner ordering/budgets; weakening or replacing the six fidelity fixtures; teleport/snapping/direct position changes; introducing future movement modes in P1.

**RED-first tests:**

- Fidelity: retarget the six existing simulator-vs-real fixtures to call the new motion-model API directly. Before production extraction they must be RED because that API does not exist; do not alter fixture geometry or tolerance.
- Behavior: add a direct-model clear-vs-blocked overhang case proving the extracted model accepts the currently valid branch-clear jump and rejects a collision-blocked twin without changing planner policy.
- Safety/purity: add a direct-model prediction test proving a prediction call does not move Named, toggle sprint, mutate blocks/build budget, alter navigation, or change entity movement state. It is prediction only.
- Keep `namedCrewTakesFourCellJumpUnderBranchAboveLandingEdge` unchanged as the integration/no-construction guard.

**Files in scope:**

- new `src/main/java/com/branrod/crossednomad/entity/ai/CrossedMotionModel.java`
- `src/main/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.java`
- `src/main/java/com/branrod/crossednomad/entity/ai/PlayerParkourReplay.java`
- focused tests in `src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java`
- optional focused JUnit under `src/test/java/com/branrod/crossednomad/entity/ai/` if needed for pure math contracts

No `AutonomousParkourPlanner`, `ParkourRouteCommitment`, entity/client/mixin/config changes are in P2 unless a compile dependency proves unavoidable; report that before expanding scope.

**Validation gate:** focused RED receipt for each new/retargeted test; focused GREEN; full JUnit (pre-P1 baseline 502 plus additions); all required GameTests (P1/ground-track gate currently **293/293**); Semgrep on every changed production file; `git diff --check`; final clean `build --no-daemon --console=plain`. Preserve the six existing fidelity tolerances and all pre-existing assertions. Claude reports test names, exact RED reason, GREEN counts, Semgrep receipt, diff-check receipt, and clean-build receipt. Claude does not deploy; CoS independently reviews the diff/evidence first.

### P2 status: COMPLETE / DEPLOYED (2026-10-04)

P2 satisfied the predicate above without adding a movement mode. `CrossedMotionModel` is now the single owner of the existing parkour jump prediction kernel, commanded-speed floor, horizontal takeoff seed/limits, horizontal reach envelope, and jump-velocity inputs. `CrossedTraversalGoal` remains the caller/movement authority, and `PlayerParkourReplay` retains replay timing/takeoff-edge/touchdown state without a second horizontal-physics formula.

Acceptance evidence on the deployed source: the RED-first direct-model retarget failed before `CrossedMotionModel` existed; all six simulator-vs-real fixtures retain their original geometry and tolerances; the direct clear-vs-blocked and strengthened prediction-purity tests are green; the unchanged branch/no-construction integration guard is green; JUnit is **502/502**; required GameTests are **295/295** on the standalone rerun and again in the final clean build; Semgrep 1.178.0 reports **0 findings** on all three changed production files; `git diff --check` is clean; final `clean build --no-daemon --console=plain --max-workers=2` exited 0. Independent CoS review found no numerical/order, prediction/execution, touchdown, duplicate-physics, planner-policy, or scope blocker.

Deployed artifact: `build/libs/crossed-nomad-0.1.0.jar`, 766,068 bytes, SHA-256 `AC47C676990AD7B65EB06F10BC27BFD53ED82943BECE7F8539D766FA031EE37E`, replacing P1 `459CC8CE7587E4186FE5FC7DC2626A103D75F7E2A5F87E5D625C87F7D2EC2C1F`. The previous JAR is retained in the timestamped deployment backup recorded in `HANDOFF.md`; installed hash and one-active-JAR count were verified after the swap. The real Prism client loaded Crossed/server and Crossed/client initialization successfully and was closed after the smoke. Player-visible behavior is intentionally unchanged; P2 exists to prevent prediction/execution physics drift before later movement phases.

### 2026-10-07 player-like momentum preservation

- Universal Modder reverse-engineering against the project's exact mapped Minecraft 1.21.1 sources established the takeoff rule used here: vanilla `LivingEntity.jump()` preserves existing horizontal X/Z velocity, replaces Y with jump velocity, and adds the sprint impulse when sprinting. Crossed's assisted parkour had instead replaced X/Z with a landing-directed seed on every takeoff.
- `CrossedMotionModel.selectTakeoff(...)` now evaluates the exact live incoming velocity from the actor's real takeoff pose. When that collision-aware prediction proves the committed landing, execution keeps the real X/Z momentum. If it does not prove the hop, execution retains the previously deployed assisted takeoff seed. This is a flow/fidelity improvement, not a reach buff.
- The selector is intentionally one-way: a failed momentum candidate never cancels a jump that the old proven system would have attempted. It only upgrades the takeoff when live momentum is proven safe.
- Low-ceiling investigation exposed a predictor false-positive on immediate takeoff head-bumps. `JumpPrediction` now distinguishes any later `headBump` from `takeoffHeadBump`. A collision on the first upward movement tick forces the old assisted seed; later overhang contact may still keep momentum when the trajectory completes. This preserves mixed-roof/bridge traversal while allowing natural momentum on clean and harmless-brush arcs.
- Property-style JUnit covers normal and sprint vanilla takeoff semantics across a matrix of incoming X/Z velocities. In-world model coverage checks safe forward momentum, unsafe backwards momentum, and the immediate low-ceiling fallback. Existing simulator-vs-real fixtures now predict the same takeoff choice that runtime execution uses.
- Final candidate validation before deployment: JUnit **522/522**, required Minecraft GameTests **311/311**, and `git diff --check` clean.
