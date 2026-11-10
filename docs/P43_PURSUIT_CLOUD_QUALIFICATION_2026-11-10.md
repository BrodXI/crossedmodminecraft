# P43 pursuit cloud qualification, 2026-11-10

Working branch: `cloud/p43-pursuit-combined-20261110`. This is an integrated
engineering candidate, not a release. All Java/Minecraft qualification in this
campaign ran on GitHub Actions; the original local workspace and installed mod
were not modified. The default GitHub branch was not changed.

## Exact-source receipts

| Source | JUnit | Required GameTests | Evidence |
| --- | ---: | ---: | --- |
| `7bdefe1` integrated A3 + cloud uphill protections | 652/652 | 487/488 | [build](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42915924647), [physical](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42915942998) |
| `1503dcd` A5 distant pillar/frontier recovery | 655/655 | 488/490 | [build](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42916132156), [physical](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42916131611) |
| `dec2fab` isolated swimming successor | 652/652 | 490/491 | [physical](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42917193517) |
| `7fd9a92` combined swimming, exact allocation and support changes | 658/658 | 492/494 | [build](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42917503860), [physical](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42917570498) |
| `727e3ee` isolated distant-step continuation | unit gate passed | 488/490 | [physical](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42918075202) |
| `85f92ea` combined distant-step continuation and hot cache lookups | 659/659 | not yet qualified | [build](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42918628121) |

All 494 combined GameTests remain registered. Three new moving Survival-player
water tests passed: depth descent/reascent, shore entry/exit, and submerged
bedrock-wall detour. Exact overlay and support geometry changes preserve
collision semantics; the water probe consumes the existing global probe budget
without supplying terrain-mutation evidence. Planner and probe caps remain 4
and 32 per server tick.

## Physical blockers

* `NamedCrewMixedPostStepOwnedDriftGameTests.physicalOffcentreStepTakesCompleteUpperRouteThroughLivePlayerDrift`: a real upper spur is owned at tick 62, the player drifts at 69, and the actor lands on the upper support at 72. A non-reaching first-down suffix ending at the same upper height subsequently discards the gained elevation; no required closing-distance witness by the deadline.
* `NamedCrewOwnedPartialContinuityGameTests.distantElevatedRunnerRetiresRepeatedLowerFrontierWithoutIllegalMutation`: three initial pillars, a lateral step placed at 70, then a descent from the narrow support. A5 only reaches the upper level at about tick 305; upper=18, near6=0, intercept=-1. Distant-step retention alone improved upper=26 but still fell to Y2 at tick 93, with near6=0 and intercept=-1. Keep the full original physical assertions; resolve actual movement and arrival before promotion.

## Performance: source-locked 64 Named

The initial exact-overlay pair used the same cliff fixture. Single-run
observed TPS 9.088 to 9.143; final-100-tick mean MSPT 107 to 102, P95 333.3
to 310.3, P99 600.2 to 574.4. These are descriptive, not a reproducibility
claim: [baseline](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42916283872),
[candidate](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42916279633).

The exact W11 observer on A5 recorded 480 consecutive real server ticks, all
64 original actors, and moving Survival runner. [Raw run](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42916862592):
8.294 TPS, mean 117.196 ms, median 82.326 ms, P95 339.445 ms,
P99 605.736 ms; mean/peak heap 454.6/653.6 MiB, server-thread allocation
21.14 MiB/tick, CPU 94.1%, 90 GC collections / 1469 ms GC. Zero of 30,720
actor-ticks were within 10 blocks. These are entire-server metrics with
instrumentation, not mod-only memory usage. Fixture qualification is not
pursuit qualification. The A5 terrace trial likewise observed 0/852 within
10, min 23.653 blocks, 8.381 TPS ([run](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42916135819)).

The combined W11 run at `5763775` had 483 ticks, all 64 identities, and raw
16.658 observed TPS, but failed the unchanged elevation safety gate.
Four actors went below Y76; the first was slot 21 at tick 591,
X=-10.884, Y=75.855, Z=-36.7, outside the constructed floor. Minimum Y74.
Zero within 10 in 30,912 actor records. Do not cite that TPS as a qualified
improvement. [Failed physical receipt](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42917693334).
The next source-locked replay is [42919076683](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42919076683).

Allocation samples attribute the largest weight to vanilla path searching
through `CrossedNaturalPathProbe`; terrain membership, sweep, support and
cell queries are secondary hot spots. The combined candidate removes boxed
small-set overlays, canonical full-cube decomposition/translated collision
boxes, and capturing callbacks on repeated local cell/body/stand cache
lookups. No cache lifetime or cross-world sharing changed. Additional gains
must be established with unchanged, independently qualifying repeated runs.

## Release conditions

1. Complete both unchanged physical vertical regressions and rerun every
   registered GameTest on the exact integrated source.
2. Qualify real moving-player stress without terrain safety failure. Track
   all 64 actors, proximity distribution, route/height progress, CPU,
   heap/allocations/GC and MSPT percentiles on comparable runs.
3. Demonstrate pursuit across feasible ground/water/canopy/cliff transitions;
   a 10-block target is a measured gameplay objective, not an unconditional
   invariant on impossible terrain or arbitrary starting distances.
4. Only then review, promote and deploy the remapped artifact. No currently
   recorded candidate establishes the full requested acceptance criteria.
