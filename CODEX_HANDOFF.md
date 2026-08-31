# CODEX_HANDOFF.md

## Task
**Navigation V2 — Phase 1 only: reproduce and isolate how mining/block breaking interferes
with vanilla `EntityNavigation`.** Phase 1 is complete. No later phase was started.

**Root cause found and fixed.** The canonical build is green and the jar is deployed.

## Proven root cause

**The "fresh" natural-path probe was never fresh, so mining was authorised by a probe that
never ran.**

`CrossedTerrainAccessGoal#canStart` escalates to the planner only after a stall, and guards
that escalation with what its own comment calls a recompute:

> "A path that just spent the complete grace window making no objective, node, or horizontal
> physical progress must not immediately prove itself usable from the cache (or by object
> identity). Recompute once under the shared probe budget and accept only a genuinely
> different immediate route."

That guard was inert. `probeNormalPath` called `mob.getNavigation().findPathTo(target, 1)`, and
`EntityNavigation#findPathToAny` begins with a short-circuit (verified by `javap -c` against the
mapped 1.21.1 jar, offsets 41–75):

```java
if (this.currentPath != null && !this.currentPath.isFinished() && positions.contains(this.currentTarget)) {
    return this.currentPath;                 // returns the LIVE path, no search performed
}
```

In precisely the situation the probe exists to adjudicate — a stalled pursuit where another
goal's path to the same target cell is still live and unfinished — vanilla handed back the very
`Path` object already recorded as `this.stallPath`. `repeatsStalledPath` then matched it by
construction (a path always repeats itself), `endpointValidatedPathIsUsable` returned false, the
result was `UNUSABLE`, and `canStart` proceeded to
`CrossedTerrainPlanner.findPlan(..., allowsBreaking = true, ...)`.

`force` only bypassed the goal's own 12-tick result cache. It never reached vanilla.

### Runtime evidence

Temporary instrumentation on `probeNormalPath` (since removed) recorded, over one full required
GameTest run:

| Observation | Count |
|---|---|
| Forced probes that returned the mob's own live `Path` object instead of recomputing | **55 of 55** |
| Of those, `canStart` stall-escalation probes (`rejectedStalledPath != null`) | **5** |
| Of those 5, probes that self-classified as `repeats = true` → guaranteed `UNUSABLE` | **5 of 5** (mobs 36, 152, 153) |
| `retireStalledMoveForNaturalPath` blocked by a pending mutation | 0 |

Not one forced probe in the entire suite performed a real search.

### Two further contract violations found by inspection

Both are real and now fixed, but neither was observed firing in the existing suite — stated
plainly because they rest on reading, not on a reproduction.

- **A future `BREAK` bought general movement ownership.** `shouldRetireStalledMove` refused to
  hand a stalled MOVE prefix back to vanilla whenever `hasPendingWorldModification()` was true,
  and that predicate scans the *entire remaining* plan. A plan `[MOVE, MOVE, BREAK]` could
  therefore never concede, so the goal held `Control.MOVE` (priority 3, above melee at 4) for the
  whole approach purely because mining appeared later in the route.
- **Conceding to vanilla destroyed the route that justified conceding.** Every retirement ends in
  `stop()`, which called `mob.getNavigation().stop()` unconditionally; `javap` confirms vanilla's
  `stop()` nulls `currentPath`.

### Side effect worth knowing about

On its computing branch `findPathToAny` also writes `currentTarget` / `currentDistance` and calls
`resetNode()`, which clears `lastNodePosition`, `currentNodeMs`, `currentNodeTimeout`, and
`nearPathStartPos` — the anchors vanilla uses in `checkTimeouts` to notice it is stuck. Every
probe (up to one per 12 ticks per mob) silently reset vanilla's own stuck detection. The new
probe restores all of it.

## Changed symbols

**New — `mixin/EntityNavigationAccessor`** (registered in `crossed_nomad.mixins.json`).
`@Accessor`-only interface for the seven fields `findPathToAny` reads or writes: `currentPath`,
`currentTarget`, `currentDistance`, `lastNodePosition`, `currentNodeMs`, `currentNodeTimeout`,
`nearPathStartPos`. Injects no behaviour. This is the project's second mixin.

**New — `util/CrossedNaturalPathProbe`** (~95 lines). `findFreshPathTo(MobEntity, LivingEntity,
int)` and `findFreshPathTo(MobEntity, BlockPos, int)`. Hides `currentPath` for the duration of the
vanilla call so the short-circuit cannot fire, then restores every field the call can touch in a
`finally`. It holds no routing logic — every answer is vanilla's. Falls back to a plain call if the
accessor is somehow absent.

**`entity/ai/CrossedTerrainAccessGoal`**
- `probeNormalPath(...)` — the two `getNavigation().findPathTo` calls now go through
  `CrossedNaturalPathProbe`. Records the verified route in the new `freshNaturalPath` field, and
  stamps `firstFailedNaturalPathProbeAt` on a genuinely recomputed `UNUSABLE` (cleared on `USABLE`;
  `UNKNOWN` never counts).
- `shouldRetireStalledMove(boolean, boolean, NormalPathProbeResult)` — second parameter renamed
  `pendingWorldModification` → `committedWorldModification`. Caller now passes the new
  `hasCommittedWorldModification()` (`!committedTerrainCells.isEmpty()`), which is populated only
  after a placement, break, or opening actually succeeds.
- New `retireForNaturalPath(String reason)` — installs the verified route via
  `startMovingAlong(handoff, MOVE_SPEED)` and sets `naturalPathHandoffPending`. Now used by
  `retireStalledMoveForNaturalPath`, `ensureActionClaim` (`contended-natural-path`),
  `deferClaimedWorldActionForNaturalPath` (`claimed-natural-path`), and `completeAction`
  (`completed-action-natural-path`).
- New `shouldPreserveNavigationOnStop(boolean)`; `stop()` skips `getNavigation().stop()` when a
  handoff is pending. `start()` clears the flag.
- New `breachEscalationConfirmed(long, long, long, int, int)` + `isBreachEscalationConfirmed(long)`,
  with `BREACH_PROBE_CONFIRMATION_GAP_TICKS = 10` and `BREACH_OBSTRUCTION_STALL_TICKS = 32`.
- `canStart()` — after planning, a plan containing a `BREAK` is discarded and deferred
  (`breach-unconfirmed`, no failure recorded) until confirmation accrues.
- `resetStallProbe` clears `firstFailedNaturalPathProbeAt`.

**`CrossedTerrainAccessGoalTest`** — seven new tests (299 → 306).

Nothing else in `src/main` changed. No existing test was modified, weakened, or quarantined; no
timeout or `required` flag was touched.

## Ownership contract as it now stands

- Vanilla is asked a **real** question. A forced probe always performs a genuine search and leaves
  the live navigator byte-for-byte unchanged. Observing a route never alters one.
- **Commitment, not intention, earns movement ownership.** A plan that has already placed or broken
  a block keeps its executor through a stall; a plan that has spent nothing yields the moment
  ordinary navigation can solve the objective, regardless of what it intended to do later.
- **Conceding hands over the route.** Retiring for a natural path installs that verified path and
  suppresses the navigation stop, so the actor is moving on the vanilla route in the same tick.
- **Mining is gated separately from the rest of terrain work.** Two genuinely recomputed failed
  probes ≥10 ticks apart, or 32 ticks of measured obstruction. Doors, detours, and construction
  keep their existing 16/10-tick window untouched.
- **Planner inputs are identical in every case.** The breach gate defers *when* a destructive route
  may start; it never changes what the planner is asked for. Route composition, breach tiers,
  apertures, recovery, gravity settlement, cooperation, and every
  `CrossedWorldModificationPolicy` gate are unchanged.

## Validation

- **JUnit: 306 tests, 0 failures** (299 baseline, all still passing, + 7 new).
- **Required GameTests: 57 of 57 pass.**
- **Optional GameTests: 10 failed — diffed name-for-name against a pre-change run in this same
  session; the sets are identical.** No new optional failures.
- **Original Phase 1 gate: BUILD SUCCESSFUL in 2m 23s**
  (`clean build --warning-mode all --no-daemon --console=plain`, Temurin 21).
- **Independent readiness rerun (2026-08-31): BUILD SUCCESSFUL in 1m 8s** with all 306 JUnit
  tests and all 57 required GameTests passing; the same 10 optional baseline tests failed.
- **Deployed** `build/libs/crossed-nomad-0.1.0.jar` (596002 bytes), SHA-256
  `4451002004561fb5e5f6d711429209d66a4fb9c2b1cce5ed6f895f30836927d4` on both sides. Exactly one
  Crossed Nomad jar is installed under the canonical filename; the previous
  `-smarter-build-up.jar` was removed.
- **Pre-change snapshot:** `../crossed-mod-backups/crossed-nomad-backup-20260830-phase1-pre.tar.gz`
  (176 files: `src`, the four gradle files, and the four docs). `.git/` is still empty.
- Instrumentation fully removed — `grep -rn "XTRACE\|TEMP-DIAG\|EXPERIMENT" src/` returns nothing.

### Regression coverage added

Mapped to the seven requested proofs, in `CrossedTerrainAccessGoalTest`:

1. `aUsableNaturalRouteNeverAuthorisesTerrainWork` — a `USABLE` route blocks a new plan, retires a
   verified plan, and retires a *claimed* world action.
2. `aStalledRouteCanNeverCertifyItselfAsAFreshAlternative` — pins the root cause: an identical path
   object always reads as a repeat, a repeat is never usable, and one failed probe or an unmeasured
   stall cannot authorise mining.
3. `anUncommittedFutureBreakDoesNotBuyMovementOwnership` — the defect-B regression.
4. `retiringForANaturalPathPreservesThatPath`.
5. `aSealedObstructionStillConfirmsItsBreach` — both confirmation routes, and non-expiry.
6. `waterExitAndConstructionOwnershipRulesAreUntouched` — the `WATER_EXIT` combat-readiness hold
   still applies to a started `WATER_EXIT` and to no other `ActionType`.
7. `aSaturatedProbeBudgetIsNeverPermission` — `UNKNOWN` is never permission on any of the three
   decision surfaces.

Behavioural coverage for 5, 6, and 7 remains the existing GameTests, unchanged and still required:
the three shoreline water tests, `hunterBridgesThenMinesOnlyRequiredWallOpening`,
`movingPartyRecoversFromDynamicWallWithOneExactBreach`, `targetRemovalCancelsQueuedBridgeActions`,
`targetDimensionChangeCancelsUncommittedBridgeAndReleasesRoute`,
`disabledMobGriefingPreservesTerrainAndBudgetThenResumes`,
`peacefulRemovesHunterBeforeAnyTerrainMutation`,
`sealedProtectedBarrierRejectsDamageAndFallbackConstruction`,
`adjacentWaterPreventsUnsafeFallingColumnBreach`, and
`hunterWaitsForFallingColumnAndCompletesBoundedBreach`.

## Concerns

- **The first attempt at the breach gate broke two required tests, and the reason generalises.**
  Gating the `allowsBreaking` argument to `findPlan` made
  `hunterBridgesThenMinesOnlyRequiredWallOpening` and
  `liveTargetRelocationFinishesOnlyTheCommittedBreak` fail: withholding breaking changes *which
  plan the planner returns*, so composite bridge→break routes silently lost their `BREAK`. A
  single-variable rerun confirmed the gate alone was responsible. The gate now runs after planning
  and discards the plan instead. **Anything in Phase 2+ that varies planner inputs will change
  route composition the same way.**
- **Defects B and C are fixed on the strength of code and bytecode reading, not a reproduction.**
  The instrumented run recorded zero `retireStalledMoveForNaturalPath` blocks, so no existing
  fixture exercises a plan that both stalls on a MOVE prefix and has a usable natural path with an
  uncommitted mutation pending. The unit tests pin the predicates; nothing pins the executor.
- **A second mixin now exists.** `EntityNavigationAccessor` is accessor-only, but it does touch a
  vanilla class no other mod-side code touches. If another mod overwrites `EntityNavigation`
  internals the probe degrades to the old non-fresh behaviour rather than failing loudly.
- **`isReadyForMelee` can be satisfied through a solid wall.** `hasBodySizedApproach` returns true
  unconditionally when the actor is within `BODY_APPROACH_STEP` of the target's column
  ("already touching the target's column: there is no corridor left to prove"). During the failed
  first attempt this produced a permanent `why=melee-ready` deadlock at ~0.48 blocks through an
  intact dirt wall. It is not reachable on the current code, but it is a live trap for Phase 2,
  which will change how close actors get before terrain work starts.
- **`CrossedTerrainAccessGoal` executor behaviour still has no headless coverage** — unchanged from
  the previous handoff. Only its pure helpers are unit-tested.
- Unrelated and still open: the 10 optional baseline failures.

## Phase 2 readiness — ready for development, not activation

Phase 1 is a sufficient foundation to begin Phase 2. The fresh-probe seam is isolated from
policy, the legacy engine remains the default, the pre-Phase-1 archive provides a usable diff
baseline, and the canonical gate is green. Phase 2 must remain behind the temporary engine
switch until its own focused and canonical gates pass; this verdict does not authorize enabling
V2 in the live build.

Before Phase 2 can pass its gate, it must explicitly resolve both known ownership traps:

- Fold `CrossedMeleeAttackGoal#requestTerrainHandoff` into the single traversal authority so
  melee and traversal do not retain competing stall detectors or independently stop navigation.
- Prevent `isReadyForMelee` / `hasBodySizedApproach` from treating close range through a solid
  wall as combat-ready when the new authority changes approach distance. Add a real executor or
  GameTest regression, not only a pure-predicate test.

## Next phase entrypoints — Phase 2: vanilla-first traversal/intent foundation

Begin here in the next Codex task; do not combine Phase 2 with construction or breach migration.

- **Start from the probe seam.** `CrossedNaturalPathProbe` is the intended foundation for the V2
  traversal authority's "does vanilla already solve this?" question. It is deliberately free of
  policy — keep it that way.
- **`breachEscalationConfirmed`** is the escalation predicate the contract asks for and is already
  unit-proven. Phase 2's traversal authority should own it rather than the legacy `canStart`.
  Preserve the current call-site invariant: the elapsed-time check is evaluated only on a fresh
  failed probe, so time passing after one failure cannot impersonate a second failure.
- **Objective providers** to split out of `CrossedTerrainAccessGoal#currentObjective` (line ~3249)
  and `AccessObjective` (line ~5159): pursuit, raid, hunt, search, investigation, group-rejoin.
- **The ownership boundary to break** is `AbstractCrossedEntity#initGoals` — legacy registers
  `CrossedTerrainAccessGoal` at priority 3 with `EnumSet.of(Control.MOVE, Control.LOOK)`
  (`terrainAccessControls()`, line ~220). The temporary engine switch belongs here, with legacy as
  the default until V2 passes its gates.
- **Melee's own escalation path** (`CrossedMeleeAttackGoal#requestTerrainHandoff`, line ~315) is a
  second, independent stall detector (`STALLED_CHASE_TICKS = 24`) that calls
  `getNavigation().stop()` to hand off. Phase 2 must reconcile it with the traversal authority
  rather than leaving two competing stall detectors.
