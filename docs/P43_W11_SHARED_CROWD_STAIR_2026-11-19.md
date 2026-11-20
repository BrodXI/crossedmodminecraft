# P43 W11: physical crowd clearance and one walkable shared wall stair (2026-11-19)

## Status

**Strict W11 GREEN. Not deployed, not merged.** The original 64x480 moving-runner
benchmark still has **0 upper / 0 near10 / 0 near6** (unchanged from every prior
source); that is a separate, still-open pursuit problem described below.

- Branch: `research/p43-w11-blocker-identities-20261114` (fast-forward of the prior
  diagnostic tip `6f57d3d`).
- `df30e6a` reverts the two passive blocker-identity diagnostic commits; its tree is
  byte-identical to research baseline `811745f`.
- Candidate commits: `52f89ca` (main change), `dc6e4b9` (drop paid-entry veto),
  `4607301` (seal veto at search root only), `9b4b2b6` (headroom veto at search root
  only). Latest candidate: `9b4b2b6483fb8a07625708f61b94dbaf08dea59c`.

## First wrong transitions (traced, not assumed)

Evidence came from a local-only diagnostic copy of the unchanged strict W11 scene
(8 instances per run, same arena, same 20 original Named, same moving mock Survival
runner, tiny spawn jitter between instances; never committed). Each finding below was
observed directly in per-tick actor state, executor debug and planner rejection
counters before any fix.

1. **Idle followers inside a claimed construction column never moved.** At `811745f`
   almost every ground `PILLAR_UP` sat in CENTERING for the full 45-tick obstruction
   window with 5-8 Named within 0.7 blocks, then yielded. The occupants found the live
   claim but the existing one-cell cardinal clearance had no certified empty exit
   (wall on one side, crowd bodies on the others) and returned without moving.
2. **No ground-level shared stair could be planned.** The reusable stair finder
   rejected every rise-7 start: the moving runner is laterally level with the crowd
   (progress rule), and Named bodies made the first support "unbuildable" (vanilla
   `World.canPlace`). Note `CrossedTerrainGeometry.isHardTransientTerrainObstacle` is
   `entity.isCollidable()`, i.e. false for living mobs, so planner occupancy never sees
   Named; only `canPlace` does. Builders therefore pillared twice and left an
   unwalkable +2 entry.
3. **Shared stairs were sealed.** In-place pillars stacked on a paid step and the top
   step placed in an earlier stand's head cell made +2 rises / head collisions; the
   builder still topped out but no follower could use the stair.
4. **Claimed/admitted stair steps were cancelled by runner drift** (every block the
   runner moved, `objective-changed-or-target-drift`), and **builders walked down lower
   partial paths off their own paid height.**

## Change (owner-level, all physical)

- `CrossedPillarClearanceSearch` + goal `ClearanceGrid`: bounded (3 cardinal steps,
  25 nodes) same-level search for a body-free stand outside every live claimed column;
  each step proves full support, no hazards/fluids, border/build limit and swept block
  collision; endpoints reserved for 20 ticks in the coordinator. The follower walks one
  waypoint at a time through its own MoveControl (no teleport/snap; crowd push stays
  vanilla). Clearance leases also cover a claimed rising `PLACE_STEP` support.
- Executor: a claimed `PLACE_STEP` whose cell is occupied only by idle, AI-enabled,
  grounded, same-target Named holds position up to 45 ticks for clearance; any other
  body keeps the original outcome. The full `canPlace`, policy, material and collision
  checks still run at commit.
- Planner, only under live same-target crowd demand: a fresh natural-ground stair may
  overrun the runner laterally (non-negative progress; complete crown route still
  proven); sides tried in order of progress; a support blocked only by clearable crew
  is plannable; the actor's own immediate pillar on a paid step and immediate support
  into a paid stand's head cell are vetoed.
- Goal: bounded drift retention for a claimed wall-side stair step while the same
  runner stays on the deck level; 20-tick reservation-to-approach grace; 100-tick
  paid-ascent hold (own cobble support, target >=2 above, partial ends lower);
  followers stop idle-yielding to a COMPLETED lease whose owner has topped out.
- Unchanged: `CrossedTraversalGoal` sole MOVE owner, 4 planner admissions/tick,
  32 probe units/tick, gravity, entity collision, construction material and terrain
  permission checks. No test assertion was changed.

## Validation

| Gate | Source | Result |
| --- | --- | --- |
| Local W11 diagnostic, 811745f | `811745f` | 1/16 instances >=5 (0,0,0,0, 0,1,0,1, 0,1,8,1, 1,0,1,0) |
| Local W11 diagnostic, root-only vetoes | `4607301` / `9b4b2b6` | 15/16 and 8/8 instances >=5; typical 10-20/20 upper arrivals, 9-12 real supports |
| Strict W11 class (local) | `52f89ca` | 3/3 required |
| Self-hosted W11 focus | `52f89ca` run 44454992254 | All 3 required passed |
| Self-hosted full suite | `52f89ca` run 44455002899 | JUnit green; **525/525 required GameTests** (6.487 min) |
| Self-hosted W11 focus / full | `4607301` runs 44458848208 / 44458851459 | success / success |
| Local JUnit / full GameTests | `9b4b2b6` | 676/676; 525/525 required |

Crowd safety in the diagnostic: no deaths; falls off the 1-wide stair up to 6.4 blocks,
minimum health 26/32.

## 64 Named x 480 ticks (original source-locked fixture, unchanged)

All qualified runs: **0 upper, 0 near10, 0 near6** for both baseline and candidate;
4/32 caps held; runner travel 132.84 identical. Ascent timeline (feet Y first reached):
baseline 79@129, 80@476; candidate 79@92, 80@320, 82@377 (deck stand needs 84).

Local container (4 CPU, same host, alternating; n=3 each; observer included):

| metric (mean) | `df30e6a` (=811745f tree) | `4607301` |
| --- | --- | --- |
| TPS | 17.10 | 15.67 |
| mean / median / P95 / P99 MSPT | 57.1 / 46.4 / 116.2 / 158.5 | 62.7 / 48.3 / 140.1 / 209.6 |
| server-thread alloc/tick | 13.6 MB | 22.2 MB (one 33 MB outlier) |
| mean / peak heap | 696 / 963 MB | 716 / 1028 MB |
| GC count / ms | 24.7 / 304 | 33.7 / 390 |

Self-hosted runner, one qualified sample each (same isolated Docker host):

| metric | `df30e6a` run 44458872141 | `9b4b2b6` run 44766023565 |
| --- | --- | --- |
| upper / near10 / near6 | 0 / 0 / 0 | 0 / 0 / 0 |
| TPS | 19.87 | 20.02 |
| mean / median / P95 / P99 MSPT | 47.8 / 38.5 / 97.0 / 168.6 | 41.7 / 34.5 / 89.1 / 109.2 |
| server-thread alloc/tick | 15.4 MB | 14.9 MB |
| mean / peak heap | 697 / 983 MB | 626 / 838 MB |
| planner / probe peak | 4 / 32 | 4 / 32 |

n=1 per arm on the runner; no performance gain is claimed from it. Runner candidate stress run 44458868171 (`4607301`) was
**unqualified**: the observer's ">=10 RCON identity masks" check failed with no identity
mismatch at 19.98 TPS (480 fast ticks leave too little wall time for 10 scans). The
same observer failure also happened once locally (`pair-cand-2`).

JFR (server thread): ~60-66% of samples are vanilla `MobNavigation.findPathTo` reached
via `CrossedNaturalPathProbe` in every arm. The new code itself is <1%
(`crowdClearableStep` ~0.5%, clearance <=0.35%). Applying the seal veto at every A*
node drove `findExactMutationPlan` from ~4.5% to 14-18% (searches hitting their work
bound plus fallback verification); restricting it to the search root (`4607301`)
brought one sample back to baseline cost (TPS 17.47, MSPT 55.9). Remaining candidate
samples are bimodal: same probe-call count (~11k) but up to 3.4x more allocation
inside vanilla path searches. This cost is measured, attributed to emergent scene
state, and **not resolved**.

## Open problem: 64x480 lower-floor shadowing

In the 64 scene the runner sprints east on a 7-high, 122-block plateau while the crowd
runs along the open lower floor beside it, with the runner 20-55 blocks ahead.
Partial vanilla paths stay "useful" and few actors escalate. Two hypotheses were tested
and **rejected** as the main limiter (diagnostic builds only, never committed):

- widening the elevated-partial stall window from 8 to 48 blocks: still 0 upper
  (feet 82 first at tick 423);
- doubling planner capacity to 8/tick: still 0 upper (feet 81 first at tick 398), even
  though ticket ages reach ~100 ticks at 4/tick.

A later event trace (diagnostic build) showed the 64 crowd reaching the west face at
~60 ticks, first stair steps sitting in `PLACE_STEP/CLAIMED` for 14-40 ticks because
their support cells are inside a dense 64-body blob, then being cancelled by runner
drift without placing. Widening step retention to 48 blocks and the clearance search
to 5 steps / 60 nodes did not help (0 upper): local clearance cannot free cells deep
inside the blob. A crowd-level change is needed (stair starts at the crowd edge, or
spreading followers along the face).

The consistent symptom is a ~250-tick stall after the first paid step (feet 79 by tick
~90, feet 80 only at tick 320-470). Next step: trace those first-step builders in the
real 64 fixture (tagged debug actors) to find the first wrong transition of the second
step, before any further design change. Do not deploy until this benchmark shows
genuine upper/near arrivals.
