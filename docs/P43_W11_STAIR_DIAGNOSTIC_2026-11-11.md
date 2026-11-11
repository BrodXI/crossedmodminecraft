# W11 physical stair diagnostic, 2026-11-11 (no release)

## Exact provenance

This is a read-only investigation, **not** a terrain planner change, chase
success, performance improvement, or release qualification.

- Canonical source: GitHub `BrodXI/crossedmodminecraft`, existing isolated
  production source commit `968bb06978dc7414aa69bafdcdb0f5e2c4287b7e`.
- Source tree: exact Git SHA `4c33601ee6f287b2e0bfbacaeabb0d32ee26bc6f`.
- Read-only observer branch `worker/p43-w11-stairdiag-prime-20261111`, commit
  `c49b9239902748cd2ba1a8eb8904bcf2e8303bf5`.
- [Cloud run 42969565504](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42969565504),
  `crossed-64-w11-149`, `source-locked-64-named` **SUCCESS**, original 480
  measured Minecraft ticks, 64 original actors, moving Survival runner,
  identical world fixture and existing 4/32 planner/probe caps.
- Observer file: `build/cloud64/fixture/w11-stair-diagnostic.csv`; original
  immutable fixture/source-lock, measured tick and actor CSV still produced.
- First source-lock-only attempt
  [42969248417](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42969248417)
  failed in GitHub's **shallow checkout preflight**, before Minecraft.
  The corrected verifier matches `HEAD:src` directly to the historical
  content-addressed Git tree hash, so old commit objects need not be fetched.
  Local verify-only and **43/43** lightweight Python harness tests passed.

## Physical result and first actionable observation

The instrumented source has **0/30,720 within-10 actor-ticks and 0 upper
actor-ticks**. Do **not** compare diagnostic TPS/allocations to clean
historical source: the additional observer has overhead and its live crowd
timing is not identical. The older unchanged source run
[42961098702](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42961098702)
had 144/30,720 near10 and only slot39 reach the upper deck.

From the new valid bounded observer, 2,668 original near-wall actor samples
(every tenth measured server tick, all 64 identities represented), and 67
observed real cobblestone samples resolve to exactly **two unique placed
support cells**: `(17,77,-11)` and `(17,77,-5)`. The sampler covered
`x=15..17`, `y=77..83`, `z=-15..15`, and did not observe any cobblestone
above Y77 in this approach region. No six-step monotonically rising
reusable staircase exists in that observed area during these frames.

Examples, unchanged original actors and path state:

| Actor | Measured ticks sampled | True physical condition | Probe & navigation state |
| --- | --- | --- | --- |
| slot30 | 426..786, 37 samples | X17.7, Y77, Z≈-8; no construction starts or material expenditure | 25 of 37 *last recorded* probes `USABLE` while `navigation.isIdle=true` and `getCurrentPath()==null` in **all 37**; probe count grows 31→132 |
| slot31 | 426..786, 37 samples | X17.7, Y77, Z≈-7; no construction starts | Same 25 `USABLE` / idle / no owned path; probe count 31→132 |
| slot7 | 426..786, 37 samples | X17.7, Y77, Z≈-8.7; 1 construction start, 16 materials still available | 32 `FAILED` idle/no path and persistent `objective-changed-or-target-drift` cancellation |
| slot15 | 426..786, 37 samples | Paid one support (16→15), briefly rises to Y78.25, then returns to lower ground | `exact-service-finished-or-invalidated`, no completed staircase |
| slot39 | 426..786, 37 samples | Repeated partial pillar attempts; after 5 construction starts only 1 material spent, no upper access | Multiple objective-drift cancels and `PILLAR_UP` reissues |

At tick406, snapshot of slot15 actually attempting `PILLAR_UP` from
`(17,77,-11)` to stand `(17,78,-11)` while other live actors crowd the
same X17 wall approach; at tick656, slot21 attempts `PILLAR_UP` from
`(17,77,-10)`; neither constitutes the six-step shared staircase. These
are actual Goal states, not inferred mutation success.

## Evidence-bound causal hypotheses, not fixes

1. **Non-reaching partial can masquerade as useful progress.** The current
   `CrossedTraversalGoal.isUsefulPartial` considers a path useful when its
   endpoint is displaced and closer to the distant target, even if the
   actor's current navigation is idle and its physical position has stalled.
   In this fixture the runner moves east at Y84 (e.g. X55.55 at tick406),
   while dozens of actors remain at X17.7/Y77 against wall X18. The
   `lastProbe=USABLE` snapshots are suggestive, not proof a particular
   fresh admitted partial was incorrectly selected at that tick.
2. **Different safety watchers have disjoint geometry gates.** The lower
   `CrossedElevatedPartialStallWatch` only considers actor/player horizontal
   separation up to **8 blocks** and nearby short partials, whereas many
   real W11 actors are far beyond this limit. The independent
   `CrossedExhaustedFrontierWatch` requires actor near an actual repeatedly
   certified terminal, continuous real stagnation and target stability.
   Neither watch alone authorizes terrain edits. Do not bypass gates until
   actual current path end, live target, and watch state identify a first
   wrong decision.
3. **Repeated pillar starts do not establish a reusable route.** Some
   builders return `PILLAR_UP`, then cancel after moving-player target drift
   or service invalidation. Crowding may make the side-stair support cells
   illegal under exact vanilla entity placement, but source geometry and
   occupancy at the *first candidate action* are not yet fully captured.

## Next focused physical test

At one stationary original actor on the unchanged W11 wall, capture a
bounded **fresh admitted** natural path: exact start/end, `reachesTarget`,
node count/height and live/current navigation owner, plus exact player
UUID/target course, last failure/watch state, terrain revision and legal
side-stair support occupancy. The hypothesis becomes a production fix only
if this proves a specific pointless lower partial or premature action
cancellation despite a physically safe legal alternative. Use an unchanged
moving Survival target and original collision/permissions/material budgets,
then first write a minimal required autonomous RED. Preserve vanilla
complete paths, current 4/32 caps and no teleport/forced motion. Do not
increase search budgets or classify all partials as FAILED.

**Status: unresolved, release closed. No production Java or installed JAR
modified by this diagnostic.**
