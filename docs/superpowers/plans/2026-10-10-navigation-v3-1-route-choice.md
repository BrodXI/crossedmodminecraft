# Navigation V3.1: Verified Shortcut Route Choice Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let Named Crew compare complete, safe walking paths with physically certified parkour shortcuts and choose the substantially faster pursuit route, without turning incomplete parkour plans or denied searches into unsafe navigation or construction.

**Architecture:** Retain `Crossed extends HostileEntity` and `CrossedTraversalGoal` as the sole MOVE owner. Add a small, pure route-decision component, separate parkour **planning** from parkour **commitment**, then arbitrate candidates before the complete-vanilla-path early return for Named player pursuit only. Retain the current executors, probe admission, geometry safety and world-mutation rules. This is the first deployable phase, **not** the V3.2 unified A* graph.

**Tech Stack:** Java 21, Minecraft 1.21.1 (Yarn build.3), Fabric, Gradle, JUnit 5, in-world Fabric GameTests, local Prism Launcher.

**Spec:** `docs/superpowers/specs/2026-10-10-crossed-navigation-v3-design.md`

## Global Constraints

- Keep `Crossed extends HostileEntity`, Minecraft gravity/collision and all registered entity IDs unchanged.
- Named Crew player pursuit alone opts into new arbitration; Hunter, Pack, Scattered and non-pursuit objectives remain unchanged.
- A complete safe vanilla route does not receive automatic *priority*; it still wins when substantially better or when alternate completion is not certified.
- Existing parkour reach, live physical collision checks, jump/run-up fidelity, stance safety and abort behavior are authoritative; no teleport or extra jump impulse.
- Construction/breach is permitted only after genuine failure evidence, never because an alternate planner was throttled.
- Preserve all current dirty/untracked files. Inspect `git status` before edits; stage only intended files and do not reset/stash/clean.
- Run required JUnit/GameTests and Prism acceptance before declaring a gameplay change deploy-ready. Back up and hash-verify the active remapped JAR on deployment.
- Every phase includes a bounded performance receipt; do not defer all CPU work to V3.4.

## Review Focus

1. **Moving player during an admitted probe:** don't commit a shortcut targeting a stale stand after a direction reversal. Pin in Task 4.
2. **Four-hop parkour plan ends short of target:** a promising frontier is not equivalent to a proven complete route. Pin in Task 2 and Task 4.
3. **Safe walking path becomes unsafe after a terrain edit:** never retain stale certification to win route arbitration. Pin in Task 4.
4. **Global probe/planner admission denied:** return `UNKNOWN`/keep the safe owned path; don't authorize construction. Pin in Task 4.
5. **Queued terrain mutation or active jump/climb:** don't preempt an atomic action with a second movement command or leak an old reservation. Pin in Task 4.

---

## File Map

- Create `src/main/java/com/branrod/crossednomad/entity/ai/CrossedPursuitRouteChoice.java`: pure candidate and winner selection; never interacts with a world or commits movement.
- Create `src/test/java/com/branrod/crossednomad/entity/ai/CrossedPursuitRouteChoiceTest.java`: pure ETA/completeness/tie/unknown/hysteresis tests.
- Modify `src/main/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.java`: gather already-admitted candidate data, preserve route/controller ownership and execute **one** selected route.
- Modify `src/test/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoalTest.java`: existing ownership and safety decisions; ensure scope applies only to Named pursuit.
- Modify `src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java`: RED-first physical shortcut vs detour, necessary detour, straight run, changing target and fallback tests.
- Modify `docs/MOVEMENT_SYSTEM.md` and `HANDOFF.md` **only after** code is fully validated: factual V3.1 status, recorded receipts and revised priority semantics.

## Task 1: Baseline actual detours and define RED behavior

**Files:** `CrossedTraversalGameTests.java` (existing cases near `openEndedQuartzTroughUsesCompleteVanillaDetourForMovingSurvivalPlayer`, `ground_pursuit_unneeded_jumps`, and `autonomous_parkour_canopy_continuity`).

**Interfaces:** Produces in-world acceptance fixtures; no runtime API.

- [ ] **Step 1: Read the current fixture helpers and relevant tests.** Note the actual pre-change path length, first wrong transition, movement outcome, construction count, total probe count and elapsed server ticks. Preserve unrelated existing test edits.
- [ ] **Step 2: Write a required in-world failing test** `namedV31PrefersCertifiedGapShortcutToLongCompleteDetour` using an elevated/ground gap with a **verified physically executable landing immediately within melee/arrival range of a stationary mock Survival player** and a much longer complete safe walking route around a bridge. Use `GameTestEntityAccess.restoreDefaultGoals(named)` and the actual Named traversal goal. Require the initial vanilla route to be complete, and assert the first committed action is the safe shortcut instead of the detour; require touchdown, pursuit progress and no block mutations.
- [ ] **Step 3: Prove RED.** Run focused required GameTest with unchanged production code. Expected failure: Named follows the complete vanilla path even though the jump shortcut is certified. Record actual geometry, path/collision receipts and elapsed ticks.
- [ ] **Step 4: Add negative-control fixture** `namedV31KeepsDetourWhenShortcutFailsPhysicalClearance` with an obstructed or unsupported landing. It must follow the safe detour, avoid clipping and avoid construction; assert `getConstructionStarts() == 0` and `getBreachStarts() == 0`.
- [ ] **Step 5: Commit only these intended RED fixtures** in a checkpoint commit, with a clear `RED` label in the message. Do not deploy a knowingly failing build.

## Task 2: Pure complete-route time comparison

**Files:** Create `CrossedPursuitRouteChoice.java`, create `CrossedPursuitRouteChoiceTest.java`.

**Interfaces:** Owns `enum Mode { WALK, PARKOUR, UNKNOWN }`; `record Candidate(Mode mode, double expectedTicks, boolean certifiedComplete)`; `static Mode choose(Candidate walk, Candidate parkour)`. Candidate times come from the caller's already validated route, never from speculative missing segments. Unknown/invalid time is not a candidate.

- [ ] **Step 1: Write JUnit RED cases** for a 110-tick complete walking route vs a 38-tick complete shortcut, a 25-tick direct walk vs a 35-tick jump, equal ETA, non-finite/negative ETA, unverified landing, a parkour frontier that does not reach the target, and both routes unknown.

```java
assertEquals(CrossedPursuitRouteChoice.Mode.PARKOUR,
    CrossedPursuitRouteChoice.choose(
        new Candidate(Mode.WALK, 110.0, true),
        new Candidate(Mode.PARKOUR, 38.0, true)));
assertEquals(Mode.WALK, CrossedPursuitRouteChoice.choose(
    new Candidate(Mode.WALK, 25.0, true),
    new Candidate(Mode.PARKOUR, 35.0, true)));
assertEquals(Mode.WALK, CrossedPursuitRouteChoice.choose(
    new Candidate(Mode.WALK, 110.0, true),
    new Candidate(Mode.PARKOUR, 38.0, false)));
```

- [ ] **Step 2: Run JUnit and confirm RED** with the missing `CrossedPursuitRouteChoice` component.
- [ ] **Step 3: Implement the smallest deterministic chooser**: ignore candidates that are null, incomplete or have invalid ETA; when both are valid, use a meaningful improvement threshold (initially `parkour.expectedTicks() <= walk.expectedTicks() * 0.85`), preferring WALK on ties. A return of UNKNOWN must not signal a failed natural route. Keep the heuristic/switch margin independently named and testable.

```java
static boolean comparable(Candidate c) {
    return c != null && c.certifiedComplete()
        && Double.isFinite(c.expectedTicks()) && c.expectedTicks() > 0.0;
}
static Mode choose(Candidate walk, Candidate parkour) {
    boolean w = comparable(walk), p = comparable(parkour);
    if (!w && !p) return Mode.UNKNOWN;
    if (!w) return Mode.PARKOUR;
    if (!p) return Mode.WALK;
    return parkour.expectedTicks() <= walk.expectedTicks() * 0.85
        ? Mode.PARKOUR : Mode.WALK;
}
```

- [ ] **Step 4: Run focused JUnit GREEN**, then commit the tested chooser in isolation.

## Task 3: Non-mutating route candidate discovery and ETA

**Files:** `CrossedTraversalGoal.java`, `CrossedTraversalGoalTest.java`.

**Interfaces:** A local immutable `ParkourCandidate` carries `AutonomousParkourPlanner.Route`, target identity/position, first-hop launch and preflight status. `probeAutonomousParkourCandidate(ServerWorld, TraversalObjective, long)` may calculate/propose a candidate under the **existing** planner admission, failed-plan cache and world geometry budget; it must not call `commitAutonomousHop`, `parkourRoute.commit`, `stopOwnedPath` or world mutation. `tryCommitParkourCandidate(...)` remains the sole execution side effect.

- [ ] **Step 1: Add unit assertions** that a failed/denied candidate probe cannot start parkour, change an owned path, change a terrain task or turn `TraversalEscalation.Probe.UNKNOWN` into FAILED. A mockable pure decision boundary or package-private helper is preferable to constructing an entire Minecraft world in JUnit.
- [ ] **Step 2: RED test** against the current `planRouteOrdinaryFirst`-then-`commitAutonomousHop` coupling in `tryStartAutonomousParkour`.
- [ ] **Step 3: Extract one candidate-producing path** using the existing `AutonomousParkourPlanner.View` (`safeStand`, `jumpClear`, `runUpClear`, `firstHopExecutable`) and existing negative-cache/revision rules. The planner still uses its current capped 4-hop/stand/jump limits. Do not introduce a second full search for the same probe or bypass `MAX_PLANS_PER_SERVER_TICK`. Existing demo-replay preference for non-V3 contexts stays unchanged.
- [ ] **Step 4: Add certified ETA estimates**. WALK uses remaining safe `Path` node distances with the live `TraversalObjective.speed()` and calibrated movement attribute, with heading cost where measurable; PARKOUR sums safe approach-to-takeoff, validated jump flight and landing time using `CrossedMotionModel`'s currently mapped physics. Mark PARKOUR `certifiedComplete=true` **only** when the planned landing or chain ends within the pursuit objective's actual arrival/melee radius; never equate a 4-hop progress frontier to a complete intercept. If a reliable ETA cannot be computed, mark unknown, keep walking and log that reason.
- [ ] **Step 5: GREEN focused tests**, including candidate completeness and side-effect-free probing; commit.

## Task 4: Select one movement action without breaking V2 ownership

**Files:** `CrossedTraversalGoal.java`, `CrossedTraversalGoalTest.java`, `CrossedTraversalGameTests.java`.

**Interfaces:** Only `CrossedArchetype.NAMED_CREW` with a valid `PURSUIT` objective targeting a `PlayerEntity` opts in. The chooser is called **before** the `liveComplete` early return (around original lines 622-629), and before adopting fresh complete paths (original lines 739-748). It must never interrupt an active atomic jump/climb or a safely retained world-mutation transaction.

- [ ] **Step 1: Add RED unit and GameTest guards** for (a) Named fast shortcut overrides a complete detour, (b) Hunter/non-player objectives remain V2, (c) target reversal invalidates the candidate, (d) unsafe/changed landing selects walking, (e) search admission denial doesn't cause construction, and (f) active movement doesn't get two commands on the same tick.
- [ ] **Step 2: Move the Named arbitration decision earlier** than both complete-route returns. When certified PARKOUR wins, revalidate current stand, loaded region, target revision and first-hop corridor **again at commit time**, then stop only the owned walking path and begin exactly one real hop via `commitAutonomousHop`. If validation fails, retain a safe existing path and retry through normal budgets. When WALK wins, follow/retain safe vanilla path unchanged. When UNKNOWN, do not synthesize failed evidence or auto-authorize mutation.

```java
// Integration sketch: eligibility and probe budgets are checked outside this block.
Mode chosen = CrossedPursuitRouteChoice.choose(completeWalk, certifiedParkour);
if (chosen == Mode.PARKOUR && candidateStillValidNow()) {
    if (commitExactlyOneParkourHop()) {
        return; // Never issue a walking movement command in this tick.
    }
}
// Continue the existing safe-live/fresh-path logic with unchanged safety checks.
```

- [ ] **Step 3: Keep committed `ParkourRouteCommitment` hops authoritative** until their existing retention/abort rules require a replan; do not re-arbitrate every tick while a hop is airborne. Preserve terrain reservations, water exits, ranged reposition, target invalidation and shared-route ownership.
- [ ] **Step 4: GREEN focused JUnit/GameTests**. Update only tests whose **priority assumption** changed; retain stronger physical safety, construction and collision assertions. Do not delete the quartz-trough test or force a parkour jump in a topology that has no faster certified jump.
- [ ] **Step 5: Commit the integrated owner-level behavior change**, after reviewing exact diff.

## Task 5: Diagnostics, performance gate and deployment

**Files:** `CrossedTraversalGoal.java`, `CrossedTraversalGameTests.java`, `docs/MOVEMENT_SYSTEM.md`, `HANDOFF.md` after validation.

**Interfaces:** `[CrossedRouteV3Debug]` behind `crossed_nomad.terrain_debug`, with `targetRevision`, `walkTicks`, `parkourTicks`, `completeWalk`, `completeParkour`, `choice`, `rejectionReason`, `planChecks` and `commitResult`. A debug stream must not itself trigger planning.

- [ ] **Step 1: Add debug-tagged route-decision receipts** for the baseline, selected shortcut and rejected shortcut. Log only on actual admitted arbitration/changed selection, not every server tick.
- [ ] **Step 2: Add a regression** that repeatedly updates the target during pursuit and measures plan searches/replans. Existing per-server `MAX_PLANS_PER_SERVER_TICK`, `TraversalProbeBudget`, probe retry and geometry cache must remain enforced. The exact budget limits cannot grow without explicit benchmarks.
- [ ] **Step 3: Run targeted JUnit first**, including `CrossedPursuitRouteChoiceTest`, `CrossedTraversalGoalTest` and relevant `AutonomousParkourPlannerTest`; then `.\gradlew.bat test --no-daemon --console=plain --max-workers=2`; then required `.\gradlew.bat build --no-daemon --console=plain --max-workers=2` and `git diff --check`. A timed-out or partial run is not success.
- [ ] **Step 4: Check the real Prism instance** in shortcut, detour, canopy and moving-player chase scenarios, with `latest.log` debug evidence. Measure pursuit time, unnecessary distance, falls, construction starts, probe count and server tick cost. Test 1 and 10 Named immediately; record baseline at 25 and 50 where practical before wider V3 expansion. Do not declare a performance gain without paired runs.
- [ ] **Step 5: Only if fully validated,** update factual documentation, create the remapped JAR via `:remapJar`, back up the active Prism mod JAR, hash-verify installed bytes and exactly one active Crossed JAR, and report results. Preserve backups and all unrelated dirty sources.
- [ ] **Step 6: Commit intended runtime/tests/docs changes** in focused commits after passing acceptance. Record implemented V3.1 limits: it proves short, certifiably complete shortcuts; long mixed-mode/canopy-to-ground route ranking belongs to V3.2.

## Completion gate

V3.1 is accepted only when a formerly failing, physically complete shortcut-versus-long-detour GameTest passes; unsafe and incomplete shortcuts do not override viable paths; construction and fallback suites remain green; no duplicate MOVE ownership exists; load measurements are recorded; and a single, backed-up and verified Prism JAR is installed.

The next implementation plan after V3.1 should target **V3.2 unified multi-modal A***, reusing the chooser's ETA/completeness contract rather than accumulating another independent parkour selector.
