# Crossed Nomad resume acceptance ledger — 2026-12-04

## Scope and decision

This ledger records evidence available when resuming from exact source commit
[`9b4b2b6483fb8a07625708f61b94dbaf08dea59c`](https://github.com/BrodXI/crossedmodminecraft/commit/9b4b2b6483fb8a07625708f61b94dbaf08dea59c)
(November 19, immediate-support stair headroom veto). It does not certify later
experimental branches or claim a new gameplay result. **Release remains blocked.**
The November 20 original 64-infected run qualified as a benchmark but recorded
zero pursuit success. Passing controlled tests is necessary, not sufficient.

Evidence classifications:

- **Current-source verified:** exact source pin and observed test/benchmark output.
- **Historical verified:** an earlier source's documented or directly inspected
  receipt; retain it without transferring the result to the current source.
- **Open:** no adequate current-source evidence for the acceptance condition.
- **Invalid:** a fixture or lifecycle gate failed; retain its raw data for diagnosis
  only and exclude it from qualified performance comparisons.

The original roadmap does not define weighted project completion percentages.
Do not derive completion from test counts, workflow conclusions, or the number
of historical phases. Report measured fractions and explicit gate status;
mark a capability complete only when its applicable acceptance criteria pass.
Update this ledger with source SHA, run URL, scope, thresholds, observed values
and remaining limitations, including failed or invalid attempts.

## Exact current-source receipts

| Gate | Source / receipt | Observed result | Scope |
| --- | --- | --- | --- |
| Focused physical W11 subset | 9b4b2b6, [44461906730](https://github.com/BrodXI/crossedmodminecraft/actions/runs/44461906730), job 135350470134 | 3/3 required GameTests passed; Gradle test/build successful | Lower ring, blocked descending diagonal, crowded source. **Not the historical four-test focused gate.** |
| Full required physical suite | 9b4b2b6, [44461909774](https://github.com/BrodXI/crossedmodminecraft/actions/runs/44461909774), job 135351397876 | 525/525 required GameTests passed; Gradle test/build successful | Full registered suite, including lower ring, crowded source, blocked descending diagonal and autonomous staircase reuse; not a fresh 64-actor pursuit result. |
| Original W11 64×480 | 9b4b2b6, [44766023565](https://github.com/BrodXI/crossedmodminecraft/actions/runs/44766023565), job 136390748337 | Fixture and shutdown qualified, `pursuit_success_claim=false` | Original physical benchmark, not a GameTest run; pursuit **failed**. |

Both November 19 test logs explicitly identify the exact source and static
discovery of 46 GameTest classes, 525 registered GameTests, 676 JUnit
annotations. The Gradle JUnit task succeeded; 676 is a static annotation count,
not an independently verified JUnit XML pass total. The full run emits
`P43_W11_FOUR_PASS builder=211 followerA=312 followerB=363 paid=6 travel=20.02`
(rounded player travel) for the autonomous reusable staircase scenario, with
zero-material followers. This is separate from the four-Named live-pillar
body-vacancy fixture.

Original November 20 W11 measured results (same source pin; workflow head is
the ops branch, not the production source SHA):

| Metric | Observed |
| --- | ---: |
| Actual measured ticks × original actors | 480 × 64 |
| Actor-tick denominator | 30,720 |
| Near-six pairs | 0 |
| Near-ten pairs | 0 |
| Upper-ground pairs | 0 |
| Upper-ground near-six pairs | 0 |
| Runner travel / grounded ticks | 132.836 blocks / 479 |
| TPS | 20.022 |
| Mean / median MSPT | 41.686 / 34.496 |
| P95 / P99 MSPT | 89.104 / 109.199 |
| Mean / peak heap | 625.820 / 838.178 MB (decimal) |
| Mean server-thread allocation | 14.875 MB/tick (decimal) |
| GC collections / time delta | 30 / 172 ms |
| Planner / probe peaks | 4 / 32 |
| Ticket maximum age / admitted maximum age | 94 / 64 ticks |

Timing includes instrumentation/RCON exposure. All 64 identities and
consecutive measured ticks, physical fixture and clean shutdown qualified.
There is no matched A/B performance claim. Sustaining roughly 20 TPS while
nobody reaches the target does not establish efficient *successful* pursuit;
tail tick latency also exceeds the 50 ms tick interval.

## Focused W11 gates: retain the original assertions

The historical four-test campaign on November 16 is distinct from the
November 19 three-test subset above. On exact
`4edbd936f0dafb4f22f5f914d492348648a3ee96`,
[43918111815](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43918111815)
(job 133477706631), all four required physical tests passed. On exact
`b49f08dd2dfddf0975097bf67ca713c9f67d8ba3`,
[43965001211](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43965001211)
(job 133641996270), one failed: strict crowd ascent reached only 1/20,
first upper tick 720, 13 real supports and player travel 50.765 blocks.
The result is a regression despite many supports and the other three tests
passing.

| Required fixture | Acceptance to preserve |
| --- | --- |
| `w11_lower_ring_paid_ascent` | All 3 original Named reach the required upper deck through real legal paid ascent. |
| `w11_crowded_source_paid_ascent` (strict20) | At least 5/20 original Named reach the seven-high deck by tick 780, at least 5 real supports, moving player, existing physical and safety assertions. |
| `w11_blocked_descending_diagonal_body` | Negative control: no invalid descending/diagonal movement through blocked body geometry. |
| `w11_live_pillar_four_named_body_vacancy` | Claimed pillar clearance through real grounded body vacancy, without illegal placement, unsupported movement, or weakened ownership. |

Re-run the four exact focused fixtures together on each integrated candidate
before treating the four-test gate as freshly certified. Also retain the
separate autonomous staircase reuse regression, complete safe vanilla route
authority, and the original full required suite. Four-fixture success is not
the 64-actor benchmark.

## Original Navigation V3 roadmap

The 14 agreed sub-phases and historical implementation/deployment status are
documented in [CROSSED_NAVIGATION_V3_NEW_CHAT_HANDOFF.md](../CROSSED_NAVIGATION_V3_NEW_CHAT_HANDOFF.md)
and the [October 10 design](superpowers/specs/2026-10-10-crossed-navigation-v3-design.md).
Phases 1A–4C were historically reported validated and deployed by October 11;
these are implemented capabilities with controlled evidence, not a claim of
current universal pursuit reliability. The later [architecture](ARCHITECTURE.md)
and current task preserve complete safe vanilla authority; the earlier design's
broader route-choice aspiration is not permission to silently overturn it.

| Phase | Documented capability | Remaining acceptance |
| --- | --- | --- |
| 1A | Cost-aware safe route choice | Compare certified safe choices on applicable current policy, show lower real arrival time; no needless jumps or construction. |
| 1B | Stable route commitment | Promptly handle turns, route invalidation and drift without oscillation or stale commands. |
| 1C | Obstacle/construction decisions | Prefer viable natural routes; prove exact legal failure evidence, resource accounting and live geometry before mutation. |
| 2A | Ground A* | Bounded real route choices, direct open ground, necessary safe detours, no cycles. |
| 2B | Mixed jump/sprint-jump | Physically certified mixed chains; no pointless drops or duplicate sprint impulses. |
| 2C | Mixed climb/top-out | Real supported vertical transitions; stale anchor/headroom and invalid landing negatives. |
| 3A | Ground locomotion | Actual supported sprint, narrow approaches, bounded turning; no clipping, artificial jerks or regression. |
| 3B | Precision takeoff/momentum | Off-angle, lateral, low-headroom and long legal jumps with prediction/execution fidelity. |
| 3C | Air/landing transitions | Real airborne motion, grounded safe landings, correct abort/replan and exclusive MOVE control. |
| 4A | Continuous advanced parkour | Physically feasible irregular canopy chains, continued pursuit after landing, no invented powers. |
| 4B | Predictive interception | Straight runner, reversals, cutbacks and LOS reacquisition; quantify time-to-intercept and route efficiency. |
| 4C | Failed-parkour/route recovery | Changed geometry and near misses recover without repeated invalid attempts or endless construction. |
| 5A | Terrain caching, budgets, replanning efficiency | **Open:** revision-aware bounded cache, prefix reuse, bounded incremental search, staggered retries, UNKNOWN/DEFERRED for CPU denial, no unloaded reads, runaway cache or redundant expensive work. |
| 5B | Group performance, stress, final reliability | **Open:** group scheduling/coordination, duplicate-work reduction, telemetry, representative 1/10/25/50 Named comparisons against V2, 64-actor pursuit, no pathological latency, collision violation, world damage, desync, thrash or save incompatibility. |

Expansion of V3 to Hunter/Pack/Scattered remains contingent on accepted Named
behavior; preserve their existing behavior. Existing completed phase functionality
must remain covered by the current full regression suite. Earlier deployment
receipts are not confirmation of the current installed JAR.

## Broader gameplay and performance acceptance

The following exact historical figures are from
[P43 pursuit cloud qualification](P43_PURSUIT_CLOUD_QUALIFICATION_2026-11-10.md),
[HANDOFF](../HANDOFF.md), and the
[November 8 release assessment](PURSUIT_RELEASE_ASSESSMENT_2026-11-08.md).
They identify unfinished gates, not measured results on 9b4b2b6.

| Scenario | Historical evidence | Acceptance still open |
| --- | --- | --- |
| Flat 64 | Same-host BA [42936050051](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936050051), control c00cf35 → candidate 1cb9e7b: 15,826 → 19,255/30,720 near10 (51.52 → 62.68%); all 64 caught at least once; mean first catch 230.359 → 178.891 ticks; allocation 6.186 → 5.317 MB/tick. | Existing 80% full-window near10 goal (24,576/30,720), current source, replicated matched performance and per-actor fairness. |
| Original W11 cliff | 1cb9e7b [42935858362](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935858362): 128/30,720 near10; 244 upper-ground pairs; only one actor reached top. Current source subsequently zero on both metrics. | Meaningful positive group upper-ground and interception on immutable original fixture, with distinct actor counts. Define a positive pursuit threshold explicitly before declaring acceptance; no numerical release threshold is invented here. |
| Bounded terrace | Exact 1cb9e7b bounded-v1 [42939341432](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939341432): 0/30,720 near10/near6/upper, 136.216 blocks runner travel. Original unbounded [42936065075](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936065075) route qualification failed. | Real seven-high ascent and follow-through as player moves/reverses; keep original failed evidence and distinct qualified bounded fixture. |
| Open-bank water64 | Exact 1cb9e7b [42940050577](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940050577): 7,865/30,720 near10 (25.602%), 31/64 exits, all swam, ten never near10. | Sustain wet-to-dry pursuit, shore exit and reacquisition under occupancy, preserve safe route authority and wet witness validity. Focused candidate 1e3f612 [42939998489](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939998489) passed, but verify ancestry/full/group results before integration. |
| Natural mountain, birch, dark forest | Historical e3b0b1d production via cfeff23 harness: mountain 277/280 near10 [42923886487](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923886487); birch 523/523 [42923882451](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923882451); dark 257/257 [42923878509](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923878509). | Genuine single-Named results only. Repeat source-matched natural terrain and group runs across varied seeds, canopy gaps, cliffs and shoreline; align identities, time exposure and eligibility masks. |
| Parkour safety | Historical original30, novel safety and 693 trajectory observations in release assessment; later controlled GameTests passed. | Preserve physical takeoff, unsupported crossings, intended grounded landing, no illegal mutation or forbidden budget spend, continued valid hops; real natural playtest/route fidelity. |
| Large-group performance | Current W11 nominal TPS near 20 with zero pursuit; earlier isolated allocations/performance candidates did not reproduce a whole-server benefit. | Repeated same-host AB/BA comparisons after real pursuit improvement, matched fixture/player/actor exposure, report mean/median/P95/P99 MSPT, allocation, heap, GC, CPU and admissions/fairness; target 20 TPS and acceptable tail latency. |

All 64 original UUIDs, complete 480 consecutive actual tick frames, real moving
Survival runner, unchanged fixture geometry, safe elevation/route bounds,
bounded admissions, and clean shutdown are fixture qualification conditions.
Track unique actors reaching near6, near10 and upper ground separately from
actor-tick counts; first arrival/intercept ticks, sustained proximity,
per-actor stalls and route/height progress expose whether a few successful
actors hide the rest of the horde. A successful workflow or qualified fixture
cannot substitute for the pursuit acceptance verdict. Preserve raw evidence
and exact hashes.

## Implementation boundaries and next steps

1. Diagnose the first wrong transitions in original W11, then add focused
   physical RED-to-GREEN tests for owner-level changes. Prioritize shared
   paid staircase continuation, real grounded vacancy/claim coordination and
   congestion without indiscriminate follower vetoes. Do not assume the same
   cause across different failed scenarios.
2. Keep `CrossedTraversalGoal` the sole purposeful MOVE owner. Preserve
   physical execution, safe complete vanilla authority, live geometry,
   exact task/target/permission/lease authorization, resource accounting,
   unchanged 4 planner admissions and 32 probes per server tick. Budget
   denial is not proof of route failure. Do not move through bodies or
   mutate forbidden terrain; no teleports, position snaps, cap increases,
   artificial runner or fixture/test weakening.
3. Run unchanged four-focused W11 tests, meaningful focused regressions,
   full JUnit and required GameTests and reviewed remap/build on the exact
   integrated source. Retain previously accepted functionality and guard
   against changes to ordinary follower movement. Then run original W11,
   flat, qualified bounded terrace, water, and natural terrain qualification.
4. Verify wider project gameplay: preserve
   [encounter progression](ENCOUNTER_PROGRESSION_2026-10-25.md), spawn/raid
   tiers, combat, old saves, existing archetypes and multiplayer authority.
   The historical [Stage 4 assessment](STAGE4_ACCEPTANCE_2026-11-03.md)
   leaves two human network clients, live ranged impacts/friendly-unit
   interception, draw/attack visual quality, audible threat mix, lengthy
   multi-raid playthrough, long-duration soaks and subjective horror
   experience unverified. Treat these as scoped outstanding playtest checks,
   not automatically proven defects.
5. Review the exact intended integrated diff and provenance, promote only
   after applicable physical, regression and performance gates pass, and
   produce the playable remapped JAR (not sources). Follow
   [deployment](DEPLOYMENT.md): existing local JAR backup with verified hash,
   artifact/install hash equality, exactly one active Crossed JAR. A GitHub-only
   session cannot verify the local Prism installation or human playtesting;
   record that limitation. No release or local install is claimed here.

This is a documentation-only resume snapshot, created from the pinned
candidate. No production code, tests, fixtures, workflow, default branch,
release, local world or installed artifact is changed by this ledger.
