# CLAUDE_HANDOFF.md

## Task
Fix the deterministic shoreline stall (footage 2:14–2:47): a Crossed in one-block-deep water
never completes the two-block raised-gravel-bank exit while the pursued player stands on the
bank edge. Keep the three shoreline GameTests required and unweakened.

**Fixed.** Root cause found by tracing the executor, not by reasoning about geometry. The
canonical build is green and the jar is deployed.

## Changed
Two production lines, one new pure helper, four JUnit tests.

- `entity/ai/CrossedTerrainAccessGoal.java`
  - new `static boolean holdsPlanThroughCombatReadiness(ActionType, boolean actionInitialized)`
    — true only for a *started* `WATER_EXIT`.
  - new `private ActionType currentActionType()` — null-safe read of the live action's type.
  - `shouldContinue()` computes `holdsThroughCombatReadiness` once and adds it as a negated
    conjunct to the `isReadyForMelee` branch and the `shouldDeferToRanged` branch. Nothing
    else in the method changed; ordering, `breakPhase`, and `isCommittedTerrainFall()` guards
    are untouched.
- `CrossedTerrainAccessGoalTest.java` — four tests: the hold applies to a started `WATER_EXIT`;
  it does *not* apply before initialization; it applies to no other `ActionType` (loops all
  values) nor to null; and a held, non-progressing exit still invalidates at
  `start + 41` via the real `waterExitProgressDecision`.
- `CLAUDE.md` — test counts refreshed to 299 JUnit / 57 required GameTests.
- Retained from the previous pass, unchanged: `TerrainView#targetOccupies` + its world-backed
  implementation, and the two water-exit planner tests. It is now exercised end to end — the
  traced plans all chose the lateral shore `z=1` while the player occupied `z=2`.

Nothing else in `src/main` changed. The three shoreline GameTests are byte-identical to the
failing versions; no threshold, tick limit, or `required` flag was touched.

## Important Logic
**Root cause: the terrain goal surrendered the plan at the apex of a lift it was itself
producing.**

`tickWaterExit`'s `ASCEND_AT_SOURCE` phase sets `velocity.y` to `max(0.08, min(0.12, vy))`
every tick. Out of water that exactly cancels gravity, so the actor climbs a steady ~0.08/tick
— this is how the raised-bank exit works at all. In the shoreline fixture the player stands on
the bank edge, so at roughly `y = waterY + 1.0` the rising actor's body enters
`getAttackBox()` range of the player two blocks above. `shouldContinue()` then hit

```java
&& isReadyForMelee(objective.target())) { finishPlan(); return false; }
```

`finishPlan()` drops the terrain goal, the lift stops, the actor falls back into the pool, the
melee goal cannot reach anything, the terrain goal restarts, replans, and lifts again.

Two consequences worth keeping in mind:

1. **This is also the answer to the "timeouts never fire" question.** They were never broken.
   Each cycle tore down the whole *plan*, so the next tick built a fresh action with fresh
   `actionExpiresAt` / `lastMoveProgressAt`. The action never lived longer than ~20 ticks
   against a 40-tick no-progress window and a 100-tick action timeout. Nothing was refreshing
   a stale action — the action was being replaced.
2. **The previous handoff's claims 1 and 2 were wrong and have been deleted.** The ascend→cross
   condition is *not* unsatisfiable (the forced lift clears it), and `isLiveWaterSweepSafe`
   never rejected anything here. Zero `REJ-*` events appeared in the traces; every one of the
   35 plan terminations was the melee handoff. Claim 3 was directionally right for the wrong
   reason: the inland fixture passes because its villager target is 4 blocks past the bank edge
   and so never becomes attack-ready mid-lift, not because of `probeNormalPath`.

The fix is narrow on purpose: only a `WATER_EXIT` that has already initialized holds the plan,
and it holds only against combat readiness. Every other release path in `shouldContinue`
(objective mismatch, drift, plan TTL, coordinator yield, arrival) is unchanged, and the held
action still ages into its own bounded timeouts — that is what the fourth JUnit test pins.

## Validation
- **JUnit: 299 tests, 0 failures.**
- **Required GameTests: 57 of 57 pass.** The three shoreline tests pass on their original
  assertions: the actor reaches the bank (`x ≥ bankX+0.1`, `y ≥ bankY−0.25`, out of water),
  holds it 40 consecutive ticks, retains the exact live player target throughout, consumes no
  build budget, and leaves the water and gravel unmodified.
- **Optional GameTests: 10 failed — the identical documented baseline**, verified name by name
  against a pre-fix run in the same session. No regressions.
- **Canonical build: BUILD SUCCESSFUL in 1m 33s**
  (`clean build --warning-mode all --no-daemon --console=plain`, Temurin 21).
- **Deployed** `build/libs/crossed-nomad-0.1.0.jar` (591988 bytes) to
  `.../instances/crossed/minecraft/mods/crossed-nomad-0.1.0-smarter-build-up.jar`.
  SHA-256 `25da4edd828b5b65a864cf99aeb1e186bf28b5cb9f3b2ae16836fb1bad198588` on both.
  Exactly one Crossed Nomad jar in the folder; all other mods untouched.

Method note: the diagnosis used temporary tick-level instrumentation (a ring buffer in the goal
dumped by the failing fixture). It has been fully removed — grep for `diag(`, `WATER_EXIT_TRACE`,
`XTRACE`, `TEMP-DIAG` returns nothing.

## Concerns
- **The guard also covers the ranged branch, which was never observed firing.** Applying it to
  `shouldDeferToRanged` is reasoning, not evidence: it is the same transient-position defect,
  but no test proves a ranged archetype would have hit it. Revert that one conjunct if you
  disagree; the melee conjunct alone is what the traces prove.
- **"Impossible exit does not cycle forever" is proven at unit level only.** The fourth test
  drives the real `waterExitProgressDecision` for 400 simulated ticks and shows invalidation at
  tick 41. No GameTest fixture exercises a genuinely unreachable shore end to end — building
  one that stays unreachable requires suppressing construction, and I judged a new fixture a
  worse risk than the gap. This is the weakest link in the validation.
- **`CrossedTerrainAccessGoal` executor behaviour has no headless coverage** — it needs a live
  world, so only its pure helpers are unit-tested. Every executor claim above rests on GameTest
  traces.
- The deploy filename follows the instruction given for this task, not `CLAUDE.md`'s
  `crossed-nomad-0.1.0.jar` convention. The duplicate-mod invariant is still satisfied.
- Unrelated and still open: the 10 optional baseline failures, and thin-barrier swept-body
  integration coverage from the slit-entry work.
