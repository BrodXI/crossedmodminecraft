# P43 pursuit cloud qualification, 2026-11-10

## Latest source: supported wall crown source 968bb06, exact cloud 518/518; 64-crowd still fails

Isolated GitHub branch `cloud/p43-crown-cert-retry-20261110`, exact
`968bb06978dc7414aa69bafdcdb0f5e2c4287b7e`, extends independently
qualified `98f5269` with ONLY a geometry-and-budget certified higher
front-wall crown for a player stepping one block down from the real top.
Full Java21/JUnit [42960103398](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42960103398)
SUCCESS, Minecraft [42960103453](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42960103453)
**518/518 required GameTests PASS**. Focused RED at original source
[42959173460](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42959173460)
proves original high crown exists, real Survival player moves to lower
grounded step, but old `certifyFrontWallTopOut` becomes empty; focused
corrected [42959807724](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42959807724)
2/2 PASS. Material-shortage and blocked-headroom negatives preserved.
Further test-only autonomous physically moving Survival [42961498158](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42961498158)
**5/5 PASS**: solo Named physically ascends with 7 paid supports at t112
when runner stays upper, and t115 when runner really drops y9→y8 at t35.
This is real solo movement, not shared group proof.

| Source-locked physical 64-Named scenario | Proximity | Upper access | Resource evidence |
| --- | --- | --- | --- |
| W11 [42961098702](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42961098702), 968bb06 | 144/30,720 (0.46875%) near10; 139 near6 | 266 actor-ticks, **all from the single slot39** | 10.745 TPS, mean/P95/P99 MSPT 90.209/200.660/293.770 ms, allocation 15,032,412 bytes/tick |
| Terrace64-bounded [42961094785](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42961094785), 968bb06 | **0/30,720 near10** | **0 upper** | 6.967 TPS, mean/P95/P99 140.153/374.225/536.951 ms, allocation 32,079,531 bytes/tick |
| Same-host terrace AB [42961102579](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42961102579), control98f→candidate968 | Both **0/30,720** | Both **0 upper** | TPS 8.909→8.504 worse; mean MSPT 109.306→114.924 worse; allocation 45,980,241→45,952,930 bytes/tick approximately flat |

W11 raw original 33,600 actor rows and JSON were independently checked:
**slot39 alone** supplied all 144 within10 and ~266 upper samples.
The presence of one climber cannot be generalized to 64-Named chase.
An additional read-only audit of the same source-locked
`crossed-64-w11-145` archive measured the unchanged fixture's 480 ticks:
at tick525, 22 lower (Y≤77.2) Named were within five **horizontal** blocks
of reference `(17.5,-4.5)` near the wall; at tick804, 24 remained nearby
and lower, while **only slot39** was upper. All other actors remained at
X≤17.7 outside the X18 stone face. Source-locked tick telemetry totals
1,585 planner requests, 1,091 admits; planner budget 4/4 reached on
151/480 ticks, probe budget 32/32 on 131/480. Nearby crowd presence and
budget pressure are measured; they do *not* establish that any specific
built support was reachable, or that a shared lease, occupancy, route
choice or planner scarcity caused this failure. Diagnose actual first wrong
transition before production changes. No extra Minecraft test was run.
All physical fixtures keep original identities, measured ticks, moving
Survival player and bounded 4/32 planner/probe caps. No JAR was installed.

An isolated test-only W11 crowd diagnosis `c49b923` retains exactly the
production `968bb06` source and original 64×480 moving-player geometry,
adding bounded source-locked nearby-actor Goal/navigation state and physical
x15..17 cobblestone observations. First cloud
[42969248417](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42969248417)
failed before Minecraft because a shallow Git checkout omitted the historical
commit; corrected verifier compares immutable Git `HEAD:src` tree with exact
historical `4c33601ee6f287b2e0bfbacaeabb0d32ee26bc6f`, and **43/43
lightweight tests** pass. Corrected cloud
[42969565504](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42969565504)
**SUCCESS**, original 480 consecutive measured ticks, 64 original moving
Survival actor identities, but 0/30,720 near10 and zero upper. It recorded
2,668 near-wall samples and 67 actual cobblestone observations at only
**two unique cells `(17,77,-11)` and `(17,77,-5)`**, both Y77; no six-step
staircase in the sample region. Stationary slots30/31 at wall X17.7 each
recorded 25/37 last `USABLE` probes while actual navigation idle/no current
path and no building, even as probeCount advanced 31→132. Other builders
repeatedly initiate `PILLAR_UP` then cancel after objective drift. Suspected
stale-useful partial/side-stair occupancy remains an **unproven cause**;
`docs/P43_W11_STAIR_DIAGNOSTIC_2026-11-11.md` documents bounds and the
needed physical RED. Observer overhead precludes resource A/B comparisons.

Tree canopy has a useful independent width control: wide eight-lane
single-gap 64-actor test-only
[42968185855](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42968185855)
passed the actual 1/1 Minecraft GameTest with every original Named crossing
real unsupported air and a 29.3-block moving Survival target. Narrow
three-wide leaf approach/two unsupported-gap test-only commit `4a96acb`
[42968614747](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42968614747)
fails a strict footprint assertion at tick44 for original actor20 after gap1
at local `(16.778,8,9.319)`, onGround true and AABB minZ≈9.018 beyond
the crown z9. Same-geometry passive diagnostic
[42969299257](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42969299257)
on isolated `904ca51` shows genuine overlapping mob push impulses but no
actual actor20 fall: after second airborne gap t70, real grounded support
at t80 and through t85. The first strict assertion instead triggers for
actor24 t43, AABB minX11.990825 overlapping last leaf x11 by 0.009175,
where the TEST helper's arbitrary 0.01 inset discards genuine contact.
**Production bug not proven; the stronger support test predicate needs
real 1.21.1 voxel-shape/box semantics** before labeling any future RED.

New independent hypothesis **test-only**, not a claimed fix: exact
`a62346e` on branch `cloud/p43-overshoot-stair-red-20261111` adds 3
required tests for a six-step staircase that slightly overshoots the target
by two lateral blocks and returns across certified real supported upper
ground; old source rejects when side projection is less than required steps.
Focused [42962288329](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42962288329)
failed, including a pillar preference rather than the desired first stair.
Follow-up focused [42963981828](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42963981828)
at experimental `b21d0b5` proved a distinct genuine **fifth-step continuity RED**.
Unlike test-only `a62346e`, this successor includes a **14-line production
planner overshoot change**, not yet qualified, relative to `968bb06`:
five ordered supports were built and physically touched by the solo actor;
at tick150, with the actual moving Survival player still live, fresh
`certifyFrontWallTopOut` returned a backward PLACE_STEP (local support
`(5,7,10)`) rather than the missing sixth forward support `(5,7,12)`.
The final real fixture contained six cobblestone blocks but only five
*ordered* supports, and the actor independently reached the player
(`arrived=true`); the required reusable staircase therefore correctly
failed. Keep this RED and distinguish physical solo catch from reusable
shared ascent. A direction/continuation owner-level correction requires
live revalidation, not a relaxed success threshold. No production change
is qualified or release result established by these isolated experiments.
**Release remains closed pending reproducible crowd ascent and resources.**

### Rejected experimental overshoot source and mixed terrain qualification

The later `cloud/p43-w11-four-overshoot-candidate-20261111` source `3800d6d`
adds a small bounded lateral overshoot planner check and paid-step headroom
certificate relative to `968bb06`. Focused
[42972627492](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972627492)
passed but the **unchanged existing full GameTest gate FAILED**
[42972962849](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972962849):
`namedsupportedfirstpillarclearsoriginalcrowd` never got a valid first
claimed pillar after five construction starts. Independently, both
unchanged original moving-Survival 64×480 stress runs succeeded as **valid
measurements but failed their gameplay goal**: W11
[42972966958](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972966958)
and bounded terrace
[42972970828](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972970828)
both gave **0/30,720 within10 and 0 upper actors**. W11 7.70 TPS,
mean MSPT 125.9ms, 15.19MiB/tick allocated; terrace 8.43 TPS,
mean MSPT 115.5ms, 30.18MiB/tick allocated. These are not same-host
matched AB/BA and do not prove a specific resource cause. Do not integrate
the candidate; its focused stair green does not override the full failure.

The new physically continuous eight-Named ground/pool/shore/oak canopy/
two-cell air gap/descending ridge **test-only** source `e798bd7` originally
failed before qualification on a strict player ground-support predicate
[42972600798](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972600798).
At t220 all eight entered real water, but by t660 only one reached shore,
crown, gap and far crown. This is promising causal coverage, not yet a
validated failure of the production pursuit objective. On source `a6e85c3`
the test records up to two transient vanilla onGround flag frames without
real contact, while retaining **the original eight-tick airborne limit**.
The same 8 original Named, moving Survival target, physical course and
acceptance counts remain unchanged. Focused cloud
[42973804664](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42973804664)
was dispatched; evaluate its real fixture/behavior result before any fix.

## Latest verified isolated integration (late 2026-11-10): 515/515 green; crowd cliff/terrace fail

The latest independently staged (not deployed) GitHub source is
`cloud/p43-verified-water-stair-20261110`, exact
`98f52698249b4d50cf0a885f0fd6702ca7edd015`, built upon prior combined
`6d99e47` with exact wet intermediate exit thrust/safety and independently
qualified front-wall stair admission/recertification/safety. The active source
and tests remain isolated from canonical staging, default branch and installed
Prism JAR. Full cloud Java build/JUnit
[42950212275](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950212275)
**SUCCESS**; full Minecraft
[42950215343](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950215343)
**515/515 required GameTests passed** with no test relaxation. An independent
read-only owner-authority review of the manual `CrossedGroundMoveControl`
merge found no blocking error. The unchanged 4/tick planner and 32/tick probe
limits were observed in 64-actor stress.

| Exact 98f5269 physical scenario | Within 10 actor-ticks/samples | Verdict |
| --- | ---: | --- |
| 64-water v2 [42950221789](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950221789) | 16,831/30,720 (54.79%) | Valid original 480 ticks; 64/64 physically enter, swim and exit |
| 64 flat same-host BA, control `60bc754` [42950547925](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950547925) | control 20,346/30,720 (66.23%) → 25,739/30,720 (83.79%) | Both valid; all 64 eventually catch |
| 64 water v2 same-host AB, control `6d99e47` [42950461324](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950461324) | control 12,158/30,720 (39.58%) → 15,561/30,720 (50.65%) | Both valid; all 64 exit |
| W11 unchanged [42950218635](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950218635) | 0/30,720 | Valid physical fixture, no upper actors, **pursuit blocker** |
| Terrace64-bounded unchanged [42950225399](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950225399) | 0/30,720 | Valid physical fixture, no upper actors, **pursuit blocker** |
| Natural dark [42950804517](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950804517) | 213/213 eligible | Single actual Named; fixture qualified |
| Natural birch [42950807882](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950807882) | 354/354 eligible | Single actual Named; fixture qualified |
| Natural mountain [42950810890](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950810890) | 235/235 eligible | Single actual Named; fixture qualified |
| Natural steep 11-block relief [42950813993](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42950813993) | 391/429 (91.14%) | Single actual Named; fixture qualified |

Read-only archival phase audit of the same qualified original water-v2
receipt `crossed-64-water64-open-bank-v2-120` (source `98f5269`) shows
the unresolved **shoreline long tail**, not absence of actual swimming:
approach 561/1,472 (38.11%) near10, water 4,588/7,744 (59.25%), shore
11,682/21,504 (54.32%). The genuine moving Survival runner reached dry
shore at relative measured tick144; actor first dry shore after water was
min154, median209, max314, or up to 170 ticks later. At absolute server
measurement tick300, 38/64 original Named were still physically wet and
only 5/64 within10; by tick400 all 64 were dry, with 35/64 within10, and
by tick550 55/64 were within10. Two actors never entered near10 despite
all 64 swimming and exiting. These values come from unchanged measured
`w11-actors.csv` and source-locked JSON; they identify the stage requiring
new first-wrong-transition analysis, not a proven cause or production fix.

The new required moving-Survival 20-Named dry-bank physical GameTest
`namedCrowdCannotKeepClimbingInAirAfterEnteringDryBank` exposed repeated
+0.025Y WATER_EXIT lift for eight ticks after actual dry/ungrounded
arrival ([42969343574](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42969343574),
test-only exact `98f5269` production). Three *unqualified* production
attempts tried to stop lift after real dry support, preserving original
wet-lip assistance and all route authority:
`b6028fd` [42970127732](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42970127732),
`a591af1` [42970472976](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42970472976),
and footprint-wide fresh support certification `04925455`
[42971346912](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42971346912)
all remain **RED on unchanged 20-actor physical test**, although focused
Java/JUnit and all eight older water cases passed. Passive unchanged-course
diagnostic [42970972548](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42970972548)
proved a body can span adjacent safe full-cube dry bank tiles, defeating
earlier single-cell guards; even the broader all-footprint certificate did
not resolve every dry-air upward thrust. Bounded no-behavior diagnostic
[42971725851](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42971725851)
has now established why this *newly written* test's dry-fluid predicate is
insufficient: actual mob25 airborne, `isTouchingWater=false`, with x-body
AABB `[6740082.924,6740083.524]` crossing **wet water floor at x6740082**
and real stone support at x6740083. Not touching water is not proof of
dry full-footprint collision support; stopping legitimate buoyant lift there
would risk falling back into water. These are three **unqualified candidate
failures**, not justification to relax or force-green the original fced
test. A *distinct* genuinely fully supported dry-landing GameTest is being
qualified on original source. **Do not integrate or rerun 64-water
performance on any failed RED candidate.**

Separately, the same source-locked terrace JFR
[42968884407](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42968884407)
identifies a narrower **mod-owned allocation hypothesis** without changing
which expensive fresh searches are admitted: per-search
`WorldTerrainView.occupied(BlockPos)` uses a `computeIfAbsent` lambda that
captures the local `feetPos`. 364 weighted source-attributed allocation
samples sum 492.203MB across 480 measured server ticks, **not a verified
savings prediction**. A manual one-key `Long`/nullable `Boolean` get then
compute then put could avoid the closure while caching both true and false
unchanged. Separate test-only deterministic baseline action/path ordering,
blocked/opened real geometry guard `c87cc3d`
[42971909676](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42971909676)
passed Java21 JUnit+remapJar, production source still exact `98f5269`.
Any implementation requires complete physical/safety and same-host 64
AB/BA, because earlier native scratch and packed-parkour optimizations
worsened MSPT or reversed their apparent allocation benefits.

An independent original-source-only eight-Named multi-modal GameTest was
added on isolated `worker/p43-mixedterrain-prime-20261111` at `e798bd7`.
It asks whether actual original mob AI pursues a moving Survival runner from
ground through a real deep pool, stone shore, physically stepped oak leaf
crown, unsupported two-cell gap and natural descending ridge, while logging
true block collisions/identity/proximity and never injecting mob motion.
Test-only manual focus cloud
[42972600798](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972600798)
dispatched; no GameTest pass, physical feasibility, or production bug should
be claimed before its real Minecraft receipts are reviewed.

The water matched AB changes allocation **6.250 → 5.464 MB/tick**, mean
heap **551.6 → 505.9 MB**, P95 MSPT **120.90 → 116.45 ms**, but P99
**189.31 → 225.95 ms (worse)** and mean MSPT 42.53 → 43.70 ms (worse).
The flat matched BA changes allocation **4.713 → 4.323 MB/tick**, mean MSPT
**50.28 → 45.46 ms**, P95 **121.53 → 95.38 ms**, P99 **201.99 → 159.77
ms**, mean heap **454.2 → 463.3 MB (worse)** and TPS **18.75 → 18.49
(worse)**. Each is one same-host pair, not a repeatability or universal TPS
claim. Additional exact matched W11
[42951111251](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951111251)
and terrace-bounded
[42951115424](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951115424)
were dispatched and require outcome recovery. The single-run terrace figure
6.305 TPS and mean 155.13 MSPT demonstrates a continuing severe bottleneck,
not an improvement. The four natural trials have exact same source SHA256
`5d6dbc187bd04792320ccad4df598785ed2ff9f86421225464b068d84e3fd204`.

**New paired status and adverse metric.** Original terrace AB
[42951115424](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951115424)
is fully qualified for both arms but within10/upper remain 0/30,720 and 0.
Control→candidate TPS **9.579→8.814**, mean MSPT **101.79→110.81ms**,
P95 **270.58→277.83ms**, P99 **388.78→411.32ms**, allocation
**37.939→46.451MB/tick**, mean heap **556.2→582.7MB**. This rejects any
claim of universal performance improvement; repeat BA
[42951972962](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951972962)
was dispatched for reproducibility. Original W11 AB
[42951111251](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951111251)
is **INVALID**, NOT an A/B result: the candidate's real Survival player left
the unchanged upper-deck z-bound at `(55.1083,84,4.2011)` (max 3.5) and
the physical driver correctly aborted; the control was qualified (109/30,720
near10, 204 upper). Keep the preserved failed artifact and exact bounds;
single source-identical BA retry
[42952120416](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42952120416)
is the only next W11 pair. Water BA repetition
[42951965684](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951965684)
and flat AB repetition
[42951969492](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951969492)
were dispatched but not yet concluded at this recording.

**Reverse-order reproducibility results:** water BA
[42951965684](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951965684)
QUALIFIED both arms, within10 **11,705→15,598 /30,720 (38.10%→50.77%)**,
allocation **8.423→5.498 MB/tick**, TPS **18.106→20.012**, MSPT
**51.259→46.569 ms**. Flat AB
[42951969492](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951969492)
QUALIFIED both arms, within10 **19,377→25,884 /30,720 (63.08%→84.26%)**,
allocation **4.910→4.506 MB/tick**, mean MSPT **37.809→34.051 ms**,
TPS both ~20.018. Thus both orderings support flat and water pursuit gains
and allocation reductions, not uniform per-metric improvements.

Terrace BA
[42951972962](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42951972962)
QUALIFIED both arms but both remain zero near10/upper; TPS **8.993→8.686**,
MSPT **108.177→112.365 ms**, allocation **29.739→32.490 MB/tick**.
Both AB and BA show *directionally worse* terrace TPS, average MSPT, and
allocation for `98f5269` versus `6d99e47`. From the exact archived 480-tick
per-arm `w11-ticks.csv`, control→candidate planner admissions rise **580→735**
in terrace AB and **609→713** in terrace BA; planner-active ticks **165→259**
and **179→220**, respectively. This correlates with allocation worsening,
but the source of those additional admissions must still be proven before a
performance fix. Do not promote this branch as a universal resource gain.

Independent offline audit of both source-locked AB/BA archives verified all
four full commit/tree locks and 16 raw data/ack hashes against 480 measured
ticks and the same 64 original identities. The candidate's extra admitted
plans (+155 AB, +104 BA) correlate with allocation increases of +8.512
MB/tick AB and +2.751 MB/tick BA, while admitted probe units change only
+35 AB and -74 BA. JFR hot methods include `CrossedTerrainPlanner`'s
`containsPacked`, `addTransition`, and `hasClearTransitionEnvelope`, but
their sampled cost changes reverse with AB/BA order. Seven production source
files changed between the candidates; per-site planner costs were not
recorded, so this evidence cannot assign a unique cause. Follow up with a
test-only, opt-in source-locked FRONT_WALL/TERRAIN_EXACT/TERRAIN_BREAK
per-admission time/allocation witness, with direct/adjacent front-wall
attempt/outcome/work counters. Do not relax the fixture or planner/probe
caps, and do not optimize on an untested causal guess.

**Follow-up instrumentation completed**, not a production change. Actual
per-site cost run
[42968884407](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42968884407)
and independent source-locked request fingerprint
[42970087383](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42970087383)
on exact unchanged `98f5269` production code both qualify original
64×480 physical terrace. The latter has `FRONT_WALL` 111 calls / 2 plans,
mean 1.051ms/0.052MB; `TERRAIN_EXACT` 336 / 0 plans, mean
36.220ms/15.376MB; `TERRAIN_BREAK` 336 / 0 plans, mean
42.981ms/18.680MB. All 672 EXACT/BREAK were preceded by fresh FAILED
probes; among 321 same-actor consecutive EXACT pairs, **zero** repeated
target foot cell and among all 336 EXACT calls **zero** repeated the full
actor/stand/UUID/target-foot/course fingerprint. The high resource cost is
real, but there is **no proven equivalent repeated calculation to cache**.
Block revision does not encode dynamic actor occupancy; player target revision
alone stayed constant while the target moved. A negative retry cache could
miss legitimate new routes. Audit and optimize actual mod-owned per-search
allocations without relaxing search caps or path order; details and raw
artifact receipts in `docs/P43_TERRACE_PLANNER_SITE_FINGERPRINT_2026-11-11.md`.

Finally, the one W11 BA retry
[42952120416](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42952120416)
also failed unchanged fixture safety: candidate first arm's real Survival
runner reached `(53.8964,84,4.3301)` beyond z≤3.5; no control arm was
started. Both AB and BA remain **invalid** and archived; no further retries
or post-hoc fixture boundary adjustment. Keep independent qualified W11
`98f5269` result 0 near10/upper as the release blocker.

Further causal work remains independent and **not integrated**: W11 actor38
six-step floor stair first two support cells were physically occupied by other
original Named for every one of 51 consecutive source samples; the existing
side-projection test separately rejects a geometrically supported overshoot
and return, so removing the projection gate alone cannot solve the crowd.
Terrace M55/M23/M47 show first admitted-but-empty terrain plan after the
front-wall face gate; `findFrontWallTopOut` appears to plan a y83 walk into a
solid y83 terrace block when a safe y84 crown is needed. Runtime voxel/native
route investigation and autonomous RED are required before modifying the
planner. A separate completed-stair follower-reuse candidate is still under
strict live geometry/revision validation. Do not merge rejected shared-wait
cadence candidate `cd652d0`, which severely worsens matched W11 allocation
and TPS despite logical tests passing. **No release or installation** is
authorized by these partial gains.

**Exact late-terrace independent runtime obstruction:** worker13 diagnostic
[42952409779](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42952409779)
QUALIFIED on tools-only `db75b659`, original production `1cb9e7b`, 480/480
unchanged measured frames, 64 original Named, post-window read-only actor
snapshot at tick863. M0 physically at `(33.70,77,-15.30)`, current body
unobstructed/supported, 12 overlapping other entities, `sharedConflict=false`
and no owned path; native player target and real stair-stand probes to
`(55,77,0)`, `(54,78,0)`, `(43,83,0)` all return the **same one-node partial
at `(33,77,-16)`**. World VoxelShape checks for all x34..56 and z−18,−17,−16
show actual full-cube stone/ore/dirt at actor-head y78; z−15 remains blocked
through x54. The apparent clear lower patch x55..56 is disconnected. Thus
there is no valid natural side approach, even in an observed actor without
shared lease conflict; **no staging/lease relaxation** is supported. This
late hillside issue is independent of earlier `FRONT_WALL` topout witness
loss at y84→83 when the moving player steps onto terrace stairs. Worker10's
lease run42951050616 ended before its intended logging ticks and does not
prove a lease owner, source or TTL. Future work must test physically legal
terrain traversal or certified crown ascent, not invent a route through rock.

**Independent physically usable completed-stair follower reuse, not a crowd
solution:** source `1c3f36257d7aacb3b6706fa1f2d1444ae2203fb9`, isolated
from production `98f5269`, adds bounded Goal-owned recognition of an existing
monotonic cobblestone staircase only when a fresh **complete safe vanilla**
path to its supported upper stand exists, retaining exactly owned request,
target and terrain region/revision and retiring at real touchdown. Focused
[42952336162](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42952336162)
2/2 autonomous physical tests passed, including two actual followers topout
at t546/t566 and a blocked-geometry revocation negative. Full
[42952638783](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42952638783)
**517/517 required GameTests pass**. Exact same-host terrace AB
[42953389277](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42953389277)
both arms valid, near10=0/30,720, upper=0 both; control98f→candidate1c3
TPS **7.859→8.503**, MSPT **124.279→114.632ms**, allocation
**35.032→28.303MB/tick**, mean heap **534.6→476.3MB** improved;
P95 **296.75→319.24ms** and P99 **438.49→498.90ms** worsened.
These are one paired sample and zero crowd ascent. Keep candidate isolated
while solving the actual entry obstruction. Initial attempt42953255123 was
invalid preflight from abbreviated SHA and ran no physical arm.

Working branch: `cloud/p43-exhausted-budget-cadence-20261110` (successor to
`cloud/p43-pursuit-combined-20261110`). This is an integrated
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

## 2026-11-10 evening continuation: physical corrections and natural canopy

The exact integrated source `3658193` passed cloud JUnit/build/remap
([42919360571](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42919360571))
but had three physical failures ([42919362000](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42919362000)).
These were the exhausted-Hunter bridge cadence, the exact first built-step
landing and the distant elevated-player interception. No acceptance tests
were weakened.

* `daf836f` starts a full recovery interval on successful placement of the
  last available build block. The bridge regression passes in
  [42921983113](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42921983113):
  actual placement intervals 606, 604, 606, 604 ticks, the same exhausted
  Hunter and consecutive cells. The two distant regressions still failed in
  that source. Failed placement refunds and nonempty recovery schedules stay
  unchanged.
* `1ce4a4f`, integrated as `8689d4c`, records a real upper-spur landing even
  when vanilla has already stopped its path. Its isolated full run was
  489/490 ([42919934736](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42919934736)),
  with the original mixed upper-spur regression passing and the separate
  distant interception remaining red. JUnit 656/656.
* `2a557230`, integrated as `e3b0b1d`, centers a grounded actor on the
  same owned, physically certified distant constructed step before allowing
  fresh partial-route selection. Its isolated run passed 490/491 required
  GameTests and 656/656 JUnit ([42922186542](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42922186542)).
  First placement tick 71, real grounded contact tick 87, owned stop and
  centering tick 88, test-qualified center tick 93; next legal step placed
  tick 99. The original frontier regression passed with first upper tick
  147, first intercept 191, 174 supported upper ticks and 143 upper-near-six
  ticks. Its only failed test was the separate mixed upper-spur test; that
  correction is already in the integration branch. Both proofs are
  independent until the combined full run completes.
* `1eed96b` adds a required 160-tick fast-reversing swimmer GameTest: a
  mock Survival runner physically moves at 0.24 blocks/tick, with at least
  two reversals, 32 blocks of travel, 80 active swim ticks, 144/160 near-ten
  samples and closest separation <=3. This adds a test, not a movement
  change or a substitute for live-player stress. All existing water tests
  are retained.

Exact integration `e3b0b1d` has 496 registered GameTest annotations and 662
JUnit annotations (static discovery; runtime totals must be verified).
Full combined [42923193151](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923193151)
and immutable W11 [42923293026](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923293026)
are the next exact-source gates, not completed receipts at this writing.

### Natural mountain physical result

Harness-only branch commit `2fe05584` uses production source `8689d4c`,
source tree SHA256 `c6986ced2367b8240f37cac140f523e0cc4d4a7c7c1dc274694f9488730e3c8f`
(266 files). Real natural mountain/canopy seed 424242, exact historical
route SHA256 `a65aa3e967a05b1e996da429232de091236ed70fe943bb5c4ff1cb792dccf1e0`.
[42922789644](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42922789644)
passed all nine fixture gates and preserved original actor/player UUIDs.
Player travel 188.11 blocks, actor travel 168.58, 1003 ticks, five natural
trunks/45 transitions, 5.25-block ascent, closest 0.21; near10 284/292
whole-chase samples (97.3%), near10 231/239 eligible leaf samples, near6
220/239 eligible leaf samples. This is a genuine single-Named canopy run,
not a natural cliff, 64-Named contention, or matched A/B improvement. The
optional historical Mobius Automata mod is absent in this cloud environment.

### 64-Named cliff performance and open qualification

Exact `3658193` W11 [42919864109](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42919864109)
passed fixture/identity/elevation qualification: 480 ticks, 30,720 actor-ticks,
13.141 TPS, mean 73.169 ms, median 50.702 ms, P95 197.895 ms, P99 318.880 ms,
mean heap 513,957,531 bytes, peak 766,796,000 bytes, 28,632,184 allocation
bytes/tick, 93 GC / 1370 ms, mean JVM CPU 94.12%. Yet near10=0 and upper=0.
Compared with the earlier A5 single run, TPS/tick latency improved but heap
and allocation increased. Do not claim a matched or overall performance win.
Independent `0e2bce0` W11 [42921752484](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42921752484)
also had zero near10/upper despite 14.959 TPS. Do not promote that planner
experiment as a pursuit improvement. Exact native path-probe allocation and
duplicate straight-corridor certification experiments are separate branches,
requiring their own physical/equivalence and measured performance evidence.

Release gate stays closed. Original installed mod and GitHub default branch
are untouched; no heavy local validation was run in this continuation.

## Verified integrated gate: 496/496 required GameTests

Exact source `e3b0b1d4c9dc130f865176e7fc06940bd0d74e3a` completed
[42923193151](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923193151)
with Java 21 JUnit success and the explicit Minecraft verdict
"All 496 required tests passed :)" (23:34:51 UTC), BUILD SUCCESSFUL.
The static registration check reports 42 classes, 496 GameTest annotations,
662 JUnit annotations; do not conflate annotations with JUnit XML totals.
The combined physical frontier result repeats first upper 147, first
intercept 191, supported upper 174 ticks, near6 143 ticks. The bridge
placement intervals are 606, 604, 607, 604 ticks. The new sustained swimming
test gives near10 160/160, active swim 159/160, closest 0.05333, maximum 6.51635,
runner travel 38.4, three reversals. All previous physical failures are green
on this exact integration, not just independent branches.

The same exact source's W11 stress
[42923293026](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923293026)
passed fixture qualification (480 ticks, all 64 identities, 30,720 records)
but yielded near10=0 and upper=0, TPS 8.013, mean/P95/P99 MSPT
121.343/358.741/639.885, mean heap 566.260 MB, allocated 29.724 MB/tick.
The diagnostic-only `639f7b1` [42923119486](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923119486)
shows the first actual placement blocker: 12 measured PILLAR_UP apex failures
coincide with three to five other original Named bodies intersecting the
reserved base; the executor's final world placement check rejects them.
65 terrain plans, 27 nonnull/reserved, 16 exact ends all incomplete. Keep
world placement safety; investigate mutation-specific occupancy/alternative
columns and transient contention, not permissive placing through entities.
BREAK target-drift cancellations are a distinct investigation. Do not promote
`76d7cc9` (no near10/upper, full test failure) or `0e2bce0` as fixes.

Native coordinate scratch `6a7157d` remains isolated. Its original exact
control/candidate pair [42922956759](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42922956759)
versus [42923151857](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923151857)
qualified both fixtures: allocation 13.566 to 11.842 MB/tick, TPS 7.884 to
9.259, mean heap 561.590 to 463.013 MB, P99 627.174 to 491.505 ms. Both
zero near10/upper; one pair is not repeatability. Its full physical run
[42923148151](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923148151)
failed only the two known distant-step cases on its older parent 8689d4c;
new native equivalence GameTest passed. Repeat pair 42923753811/42923757404
is not yet fully analyzed. Integrate only after review and fresh exact gate.

Flat64 harness baseline `a721fb5` [42923450692](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923450692)
qualified 480 ticks: all 64 actors reached near10 at least once, 17,350/30,720
near10 samples (56.48%), 15,015 near6 (48.88%), 18.451 TPS, mean/P95/P99 MSPT
50.661/118.422/162.680. It misses the harness's 80% sustained proximity gate.
Initial flat trials were invalid because the copied cliff lane bound rejected
legitimate crowd displacement within the actual flat floor; the replacement
uses the original floor footprint with safety margin and unchanged strict
identity/tick/travel gates. No release acceptance or deployment yet.

## Expanded physical qualification and integrated harnesses

The natural harness-only source `cfeff23` (production source identical to
`e3b0b1d`) passed the original fixture/identity gates in three worlds:

| Fixture | Whole-chase near10 | Player travel | Run |
| --- | --- | --- | --- |
| Mountain | 277/280 (98.93%) | 188.12 blocks | [42923886487](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923886487) |
| Birch | 523/523 (100%) | 196.85 blocks | [42923882451](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923882451) |
| Dark forest | 257/257 (100%) | 186.19 blocks | [42923878509](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923878509) |

These are actual single-Named natural canopy pursuit tests, not 64-actor
cliff qualification. The optional historical Mobius Automata is not present.
Exact natural harness blobs and corrected flat64 control harness blobs were
integrated in `11afe56d`, with no production or GameTest changes relative to
the verified `e3b0b1d` source. The 496/496 result therefore remains a receipt
for the exact production and test sources, not a newly executed run of the
harness-only commit.

The independent duplicate-corridor certification optimization `cdf7253`
was tested as flat64 candidate `203cf28`
([42923469229](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923469229))
against `a721fb5`: both retained all 64 identities and reached near10 at least
once per actor. Candidate near10=17113/30720 (55.71%) versus 17350 (56.48%),
TPS=18.481 versus 18.451, mean/P95/P99 MSPT=47.483/116.432/150.290 versus
50.661/118.422/162.680. Candidate allocation=5.085 versus 4.944 MB/tick,
mean heap=511.939 versus 439.839 MB. Both fail the 80% sustained proximity
gate; the small latency improvement in one hosted pair does not justify
promoting a candidate with higher allocation/heap and slightly worse pursuit.
Keep that optimization isolated.

The crowd-pillar occupancy candidate `a0361f4` adds mutation-specific
occupancy in planning and before committing a jump, checks the actual vanilla
placement shape against entities other than the jumping actor, and yields on
transient crowd contention without recording a permanent failed edge. Its new
required regression physically moves a blocking Named away and requires a real
legal support placement/landing with exactly one block spent. The final vanilla
placement and policy checks remain intact. Candidate full GameTests and W11
are [42925210178](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925210178);
not integrated or release-qualified at this writing. The CoS desktop tunnel
became unavailable during this continuation; GitHub direct access remained
functional and the exact-source cloud runs continued independently.

### Additional isolated candidates

The exact native-probe repeat control [42923753811](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923753811)
qualified at 9.887 TPS, allocation 29.065 MB/tick, heap 621.121 MB, and
zero near10/upper. Its candidate [42923757404](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923757404)
failed clean shutdown (Gradle runServer process did not exit within the
90-second timeout). This is not a second qualified A/B receipt; no production
promotion. The original matched pair remains evidence of a promising result,
not a repeatable improvement. Do not silently accept incomplete shutdown or
relax fixture qualification to get a performance win.

The separate bounded overhead-break drift candidate `31e35fc` preserves an
initialized exact overhead clearance only for the same elevated player, on
the same side of the source, same destination Y, displacement within four
blocks, exact source/stand geometry, live reservation and valid breach
context. A fresh failed-pursuit probe and all mutation policy checks remain
required. It adds a focused JUnit geometry test and a real headless GameTest
with a single-block elevated mock-player drift during the active break
windup. Exact-source verification: [42925328392](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925328392)
and [42925351373](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925351373).
Not integrated pending evidence.

The merged harness-only head `11afe56d` also passed cloud build/JUnit
[42925318684](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925318684).
The integration branch remains a development/qualification branch, with
release acceptance blocked by the physical W11 crowd-cliff pursuit result
and the flat64 sustained-proximity target, irrespective of passing GameTests.

## Verified natural steep-cliff and exact JUnit census

The original integrated build artifact from [42923193003](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42923193003)
was downloaded and its 65 JUnit XML suites independently summed: 662 tests,
0 failures, 0 errors, 0 skipped. The physical 496/496 receipt is unchanged.

The genuine natural steep-cliff harness from `90d55a7` (route JSON LF-only
normalization `89d5795`) has been integrated without production changes.
[42925900525](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925900525)
ran exact production tree SHA256 `6973ceaf7aa76e6a1a90ba8b788477eaedb83216a94cb71a56b0bc535842c63d`
(266 files). All nine qualification gates passed. Natural seed 424242,
36 connected waypoints Y103 to Y119 beside an exposed 11-block cliff;
50.105 s/1008 ticks, 198.098 player blocks, 178.548 Named blocks,
37 player jump inputs, 441/453 near10 (97.35%), 365/453 near6 (80.57%),
202 grounded Named samples at Y>=111, max grounded Named Y117. No terrain
alteration or post-spawn teleport. Single Named only, not a 64-actor result.

The exact flat diagonal endpoint-reuse candidate `4895778` passed 662/662
JUnit and 497/497 physical GameTests, including its new equivalence case
and the unchanged diagonal sampled-sweep test ([42925907083](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925907083)).
First matched control/candidate [42925847578](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925847578)
and [42925903060](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925903060):
allocation 4.901 to 4.448 MB/tick (-9.23%), TPS 18.38 to 19.97, mean MSPT
44.49 to 44.36, P95 106.35 to 100.87, P99 147.21 to 156.02, mean heap 436
to 472 MB. All actors caught up; post-catch near10 99.514% to 99.929%.
One pair alone is not a repeatable overall CPU/heap/latency win.

The continuous same-target overhead-clearance candidate `41c3c70`
passed all 498 required GameTests [42925976156](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925976156),
but W11 [42925979910](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42925979910)
again had zero upper/near10. Its diagnostic [42926075048](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42926075048)
showed 46 plans, 20 reservations, 13 exact ends, none completed. The mean
crowd position at measured tick 80 was x17.15/z-8.76, y77.26; at tick 200
x24.95/z-15.29; by tick 240 x26.18/z-15.54 and nearly all remained on the
lower side through the end. Later pillar attempts therefore do not solve
the earlier preference for incomplete lower detours. Treat this as a
separate route-choice problem and keep exact placement collision checks.

### Follow-up integration and rejected performance promotion

The separate `cloud/p43-combined-qualified-20261110` branch incorporates the
four overhead-retention commits. `git diff --exit-code 41c3c70 HEAD -- src`
verified identical production/test sources to the 498/498 green run. The
branch keeps the natural steep-cliff harness and prior qualification receipts.
It is a development candidate, not an installation or release.

The flat endpoint-reuse repeat control [42926690642](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42926690642)
allocated 5.518 MB/tick, with TPS 20.01 and mean MSPT 36.24. Candidate
[42926694582](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42926694582)
completed its physical fixture but stalled during world save; its retained
480-tick receipt showed 12.313 MB/tick, TPS 18.35, mean MSPT 49.54.
The same-source clean retry [42927309365](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42927309365)
showed 4.555 MB/tick, TPS 18.44, mean MSPT 47.90, peak heap 1021 MB,
near10 54.69%. The two clean pairs suggest lower allocation but do not
establish overall CPU/latency improvement; the adverse physical receipt is
not excluded. Keep `4895778` isolated.

The native probe scratch candidate `1048935` on the integrated source passed
497/497 required physical tests [42926338744](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42926338744).
The revised W11 harness captures a named JFR recording in the server JVM after
the unchanged measurement window and before acknowledgement. The clean control
[42926944937](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42926944937)
had TPS 13.562, mean MSPT 71.104, allocation 17.446 MB/tick, mean heap
492.247 MB. Candidate [42926948528](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42926948528)
retained a complete measured verdict and nonempty JFR: TPS 10.499,
mean MSPT 91.236, allocation 12.892 MB/tick, heap 509.377 MB, both
near10/upper 0. The subsequent 240-second world-save shutdown timed out.
This is a failed end-to-end run, not a performance qualification or evidence
of a clean server lifecycle. Keep native scratch isolated; do not promote
merely because allocations fell about 26%.

### Measured progress, strict hold on production promotion

The combined overhead source is 664/664 JUnit and 498/498 required GameTests
(`41c3c70`, same `src` as `590a154`). The harness-only follow-ups retain these
exact sources. Flat64 now dumps a nonempty measured JFR from the game JVM before
the atomic close acknowledgement (`ede549e`). A complete physical receipt is
retained separately from clean shutdown. The strict new flat endpoint pair
[42930355792](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930355792)
and [42930380772](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930380772)
both completed cleanly. Allocation 4.951 -> 5.091 MB/tick, mean/P95 MSPT
39.65/92.95 -> 35.66/80.65, mean heap 500.52 -> 554.56 MB, near10
54.52 -> 55.63%, all 64 caught the player. The target stack's sampled allocation
fell 32.95%, but total allocation rose and the earlier adverse run remains;
do not integrate the endpoint optimization on this mixed result.

The exact measured-window native JFR audit
[42930680904](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930680904)
confirms lower native-probe allocations but not a causal CPU win: server
execution samples 2073 -> 2617, probe samples 1195 -> 1340, and aggregate
compilation event duration 14.25 -> 22.92 seconds. These are confounded by
different runtime compilation and background workloads. A new same-host
sequential A/B workflow (`b63601e`, 11/11 synthetic contracts) locks identical
fixture/build inputs, uses independent fresh worlds, checks raw hashes and
requires both clean shutdowns. Its first exact control/candidate pair is
[42930821749](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930821749),
control `b63601e`, candidate `26a4943` (isolated native scratch). No result or
repeatability claim is made while that run is unfinished.

The front-wall detour discriminator `02ae987` preserves complete natural
routes and prefers a certified physical upper approach only over a witnessed
lower incomplete side detour. Its independent W11
[42930271197](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930271197)
still has zero upper/near10. Combined with the qualified overhead retention
source, `25aa4f4` produced the first recorded real upper-platform W11 pursuit:
143/30720 near10 and 294 grounded upper samples, ALL belonging to original
slot39. The actor climbed seven physical steps at x17 and reached the real
deck at measured tick 186; the first near10 was tick 337. The other 63 did not
reach the deck. The raw 507 closed frames were retained and independently
recomputed, but [42930354868](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930354868)
timed out during shutdown and was later cancelled. Empty exit JFR, no qualified
performance or release claim. The stricter test-only baseline
[42930539684](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930539684)
is RED solely for the first-front-placement discriminator (496/497); the
baseline first builds 13 blocks beyond the front at tick 72. Candidate full
gate and pre-close W11 requalification remain outstanding at this checkpoint.

The exact combined front-wall diagnostic
[42930714220](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930714220)
had 1570 certificate/veto events and 39 reservations/starts, but only one
exact completion and zero upper/near10. Earliest observed failed pillar
completion at actor330 tick375 leaves its action block AIR. Investigate exact
precommit executor occupancy/lease/invalidation rather than removing a safety
check. A single pillar is not a reusable group route. Existing PLACE_STEP
supports a six-material lateral stair and ordinary final top-out in the W11
geometry; a bounded certificate, physical builder/follower test and unchanged
crowd qualification are required before considering promotion.

The W11 shutdown audit at `a6f96d2`
[42930283344](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930283344)
retained complete measured files but stalled at Saving worlds. The diagnostic
could not identify a uniquely marked JVM by process group/command line.
Harness commit `988a5b5` instead records the actual measured game's PID before
close and checks Linux executable, runtime directory and process start time
before attaching after timeout. This is diagnostic-only; no change to the
fixture, physics, caps, timeout, or strict shutdown verdict. The updated
11/11 synthetic contracts passed; cloud lifecycle verification is outstanding.

The first strict same-host W11 A/B [42930821749](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930821749)
now completed both arms cleanly with matching fixture SHA and recomputed raw
metrics. Control `b63601e` -> native scratch `26a4943`: TPS 10.891 -> 10.764,
mean/P95/P99 MSPT 88.967/210.503/320.073 -> 89.500/212.320/333.314,
mean heap 568.716 -> 525.909 MB, peak heap 840.057 -> 858.055 MB, allocation
14.203 -> 23.195 MB/tick (+63.3%), GC 50/930ms -> 79/1287ms. Both zero
upper and near10. This contradicts the earlier cross-run allocation gain;
native scratch remains isolated, with no overall gain or release claim.

The front-wall combined nonstrict full suite at `25aa4f4`
[42930358828](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930358828)
passed 499/499 required tests. The stricter test-only baseline remains RED;
its candidate full suite is not yet complete. Combined strict-source W11
`7121ee9` [42931063797](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931063797)
retained 56 upper, zero near10, TPS 9.692, mean 100.213 MSPT, allocation
19.534 MB/tick, complete pre-close JFR, but failed 240-second shutdown.
The earlier single-actor upper result has not become repeatable group pursuit.

An independent flat64 real audit found an existing sprint-lease grant delay
of 35--70 ticks while exact owned complete routes and the existing full
20-block corridor certificate were already valid. Test-only `3f0a790`
[42931261413](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931261413)
is RED solely for the new prompt sprint discriminator (498/499), first
eligible tick8, failure tick11. Narrow candidate `0220483` grants the
existing bounded sprint lease from a certified owned walk, without changing
speed statistics or range. Actual independent control/candidate runs
[42931363373](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931363373)
and [42931342072](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931342072)
qualified 480x64: near10 17367 -> 19596 (+12.83%), mean first catch
208.48 -> 173.50 ticks, postcatch near10 99.942% -> 99.898%, allocation
6.265 -> 4.385 MB/tick, but mean MSPT 37.08 -> 42.12. Exact same-host flat
comparison [42931901308](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931901308)
uses the newly extended paired harness (`1cbb7a9`, 27/27 synthetic tests),
control `1cbb7a9`, candidate `cd62924` with identical source to `0220483`.
No production integration pending full physical and matched results.

Reusable staircase test-only `e328af3`
[42931599565](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931599565)
is RED: actual builder makes a pillar at tick24 instead of the first lateral
support. Planner-only `825d419` [42931769543](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931769543)
places the correct first lateral support at tick23, physically reaches its
stand by tick40, then abandons the certified route and starts a different
step at tick60 after detouring toward the side. It remains RED, prefix1 at
tick480; original followers were never released. The next discriminator is
the exact post-placement ownership/continuation transition, not looser
geometry or injected movement. No staircase production integration.

## Latest exact terrain staging and causal evidence

Strict front-wall source `32cd162` completed
[42930509926](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930509926):
664 JUnit and 499/499 required GameTests. The unchanged strict discriminator
first places at the original front stand on tick15, tops out on tick134 and
reaches near10 on tick151. The earlier baseline fails this exact test. This
source is integrated only into terrain staging `6c88373`, whose entire `src/`
tree is identical to `32cd162`; the separately qualified 498-test branch and
installed JAR remain unchanged. Harness preflight counts all seven planner
and three probe sites; 29/29 synthetic contracts pass.

Actual W11 collision diagnosis `8ce9bfe`
[42932212700](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932212700)
records 16/16 placement rejects with stateAllowed=true, vanillaPlace=false,
material available. Earliest actor345 at t365 clears its own base (feet78.1661,
required78.015) but four living Named intersect the base. Pinned Yarn 1.21.1
source confirms CollisionView.canPlace delegates to the exact voxel shape test
using !removed && intersectionChecked, while the existing transient predicate
uses isCollidable (false for these Named). Diagnostic fixture later fails
runner deck bounds; this is causal evidence, not a qualified W11 result.
Test-only `a5499f9` [42931788082](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931788082)
is a genuine supported crowd RED: 499/500, sole new test fails. At t11 the
original builder has a real committed jump/claim; three live same-target
Named enter the base, with three actual supported exits. At t15 the builder
loses the exact claim with POLICY_CHANGED, AIR and all16 material retained.
Others clear over t16--26 (one reenters at t23); original base never placed
by t131, although two other blocks are later built. Fix must cover blockers
arriving after commitment and preserve the final vanilla placement check,
real landing, exact bounded claim and permissions. No collision bypass.

Stair diagnostic `87c960f` [42932271266](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932271266)
confirms first paid step t23, complete local FOLLOW_BUILT_STEP t24, physically
grounded t36 and stable t40. At t42/46/55 new target paths are incomplete,
downhill-first and correctly not useful; the generic front-wall witness is
still anchored to the old stand and is erased. Generic terrain then selects
a remote PLACE_STEP t55 and the actor leaves paid support t58. The next
candidate must retain only a bounded exact staircase continuation across real
grounded landings and re-certify the live remaining geometry/material; complete
safe native/V3 paths remain authoritative. Both prior staircase arms RED.

Exact terrace baseline `590a154` [42931639153](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931639153)
qualifies its immutable physical fixture but has 0/924 near10 over 77 RCON
samples of 12 tagged actors, all64 final original safe, TPS9.175. Player moves
110.023 blocks down from y84 to y77; crowd ends x11.505..33.700 near south wall.
Diagnostic `cf53f21` [42932412353](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932412353)
confirms actual natural low-roof pocket near x34,z-16..-18 (Y77 air, Y78 stone,
north plateau). V7M0 physically finishes a partial at (33,77,-16) t577 then
reissues another to the same terminal t580 on same-target drift; V7M16 all68
observed probes USABLE despite repeated equivalent frontier. Same-level
target excludes elevated watch; endpoint history resets on coordinate drift.
Need bounded same-live-target stalled-terminal witness, retaining fresh FAILED
and safe natural/terrain authority, not forced excavation. No production fix yet.

Flat strict same-host pair [42931901308](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931901308)
qualified both arms: near10 16063/30720 -> 19274/30720, mean first catch
228.453 -> 178.188 ticks, near6 13775 -> 17012, TPS20.022 ->20.034,
mean/P95/P99 MSPT41.179/96.600/140.655 ->40.524/89.502/123.378,
allocation5.525 ->4.537 MB/tick, mean heap490.976 ->448.608 MB, peak
628.989 ->570.950 MB. Candidate `0220483` nevertheless fails its exact new
required sprint test in full [42931337827](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931337827)
(498/499, old tests green). Focused-only diagnostic `fb9c37c` passes 4/4,
different eligibility timing; not equivalent to full gate. Full short-circuit
diagnostic is required before any additional behavior correction. Keep isolated.

Same-host native-scratch JFR audit [42932070026](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932070026)
identifies a new dominant weighted allocation 6.252GB CallbackInfoReturnable
in Fabric's actual PathContext.getNodeType hook, absent among control's top
sites. The scratch savings are outweighed by this materialized callback;
different sampled inline frame boundaries are observed, not a proven compiler
causality. Do not bypass Fabric's live world/position-dependent provider hooks
or promote scratch. Prefer mod-owned, measured exact-equivalent improvements.

Shutdown diagnostic `988a5b5` [42931542759](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42931542759)
successfully attaches to the actual measured game JVM after timeout. Server
thread runnable in vanilla ServerChunkLoadingManager.tryUnloadChunk ->
unloadChunks -> MinecraftServer.shutdown, not Crossed planning. Pinned source
requeues when holder.isSavable() is false (nonzero reference count or incomplete
saving future). Harness-only `2939053` releases the ephemeral Carpet runner
and forced tickets after the measured verdict/final UUID witness, verifies
zero players and at least 100 normal game ticks, then requires normal stop
and process exit0 as before. 29/29 contracts; cloud lifecycle
[42932907846](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932907846)
completed SUCCESS: fixture and shutdown both qualified, actual zero players,
forced tickets unmarked, post-measure tick825 -> 961 (136 normal ticks),
normal process exit0. Control gameplay remained zero upper/near10; TPS11.567,
mean MSPT84.052, allocation14.851 MB/tick, runner132.836 blocks. No fixture,
measurement, or production behavior changes; this is one confirmed clean
lifecycle, not a claim that all future shutdowns are infallible.

The `a2ff4ee` early sprint successor is based on the exact failing full
diagnostic `35e8e1d` [42932662168](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932662168):
at test t10/11 exact owner, player, distance, broad ground and full live
corridor gates were all true, but `isComplete(ownedPath,objective)` false.
Old endpoint center lagged the moving player by >2.2 blocks, outside the
current 1.5-block melee endpoint bound. Direct bearing already requires
the exact live owned non-task path to reach its target. The candidate retains
`isSafe(ownedPath)` and full current <=20-block corridor rather than imposing
the obsolete endpoint check; no speed, range or route-selection change.
Unchanged full gate [42933475623](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933475623)
pending; no production integration until green.

Stair continuation `fc1773c` [42933237789](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933237789)
is still RED but advances the identical physical fixture from one paid
support to three (t23,58,86, materials16->13). At t100 a new probe becomes
USABLE, then actor falls lower t120 and starts unrelated pillar t142. Need
exact route-choice trace before further changes. No suppression of valid
complete paths or fixture weakening.

## Strict front staging physical baseline and stair handoff

Exact staging `3336bea` (same production as `32cd162`) W11
[42933456555](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933456555)
qualified its 480x64 atomic frames AND normal shutdown with original UUIDs.
Near10 130/30720, near6 121/30720, upper grounded 245, all successful
near samples from slot39 only. Runner travel131.715 blocks. TPS7.291,
mean/P95/P99 MSPT132.897/310.977/426.479, allocation15.633MB/tick,
mean/peak heap499.672/636.486MB, GC70/1312ms, planner/probe peaks4/32.
This confirms individual physical ascent, not multi-Named pursuit success.
Terrace [42933460562](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933460562)
also qualifies fixture and original identities, but 0/864 near10 (72 rows
of 12 tagged actors), closest23.702, final all64 ground at y77, runner
112.34 displacement and y84 to73. Observed13.612 TPS; rolling ending mean
18.9ms is not whole-campaign latency. Independent exact-source terrace
[42933755880](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933755880)
likewise 0/900 near10, closest23.804, TPS8.785. No meaningful recovery.

Stair `26d8926` diagnostic [42933588467](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933588467)
shows actual replay COMPLETE on paid step3 (grounded Y+3, footprint on Z10,
feet floored Z9), then same-tick wrong lower partial due to coordinate-only
landing check. Exact `5131942` retains only the matching paid support/replay
landing and request revision, brakes and centers via existing swept-safe
ground movement; no teleport, generic route veto, extra materials or changed
fixture. Focused [42933965802](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933965802)
GREEN: six correct paid placements at t23,58,86,123,158,187, budget16->10,
builder upper t211; original zero-material followers upper t305/329; moving
Survival player travel18.15. Full suite and unchanged W11 still required.

## Combined staging: qualified focused fixes, outstanding crowd pursuit

Exact stair candidate `5131942` full [42934252847](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934252847)
passed 664/664 JUnit and 500/500 required physical tests. Unchanged reusable
stair re-passed within the full suite (builder t211, zero-material followers
t306/317, six paid supports, runner17.49 blocks). Isolated W11 `443a5cf`
[42935419446](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935419446)
qualified both fixture and clean shutdown: near10 114/30720, near6 107,
upper226 (slot38 210, slot39 16), TPS14.465, mean/P95/P99 MSPT66.694/158.012/235.322,
allocation11.465MB/tick, heap483.243MB. Only slot38 caught. This is not a
group improvement. Diagnostic `ff4240d` [42935977667](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935977667)
records certificate/witness/action/actual drift reasons; no fixture changes.

Corrected sprint `a2ff4ee` full [42933475623](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933475623)
passed all 499 required physical tests and JUnit. Unchanged strict prompt-sprint
regression eligible t8, lease grant by t11, gap18.928, two sprint ticks.
Independent strict same-host BA [42934554514](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934554514)
control `1cbb7a9` -> `c8a9c2f` exact candidate source: near10 16471->18742,
near6 13871->17487, mean first catch221.734->187.156 ticks, max302->285,
postcatch99.649->100%, all64 catch. TPS20.0305->20.0301, mean/P95/P99
MSPT32.034/78.545/107.838 ->30.221/71.421/97.347; allocation6.091->5.172
MB/tick, mean heap488.238->467.727MB. Full-window 61.01% still below 80%.
No movement stat/range change. Sprint and stairs were integrated as `3ed2357`;
combined 501-test [42935434565](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935434565)
pending. Exact combined W11 [42935438620](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935438620)
clean qualified fixture but **0/30720 near10, 0 upper**; TPS11.385, mean84.726,
P95194.146ms, mean heap629.869MB, allocation35.598MB/tick. The two separate
sources differ only in sprint production code/test; this one cloud pair
does not prove causality. Allocation elevated in all five phase windows
29.00/37.46/36.95/37.66/34.56MB vs stair-only9.85/11.57/12.12/12.13/10.89,
despite similar actual probe units and planner admissions. Exact JFR audit
required before attributing to sprint, native hooks, or runtime compilation.

Pillar recovery `4d02fda` [42933452095](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933452095)
passed 500/500. Final bounded expiry successor `1c00dff`
[42934707457](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934707457)
passed 501/501 required and JUnit. Same supported positive fixture: t11
committed original jump/claim, t15 abort landing, t22 actual floor landing,
t23 centering, t24 all three blockers clear, t25 retry, t29 paid original
base (16->15), t33 grounded on it; no material lost on abort. Separate
negative original isolated-column fixture: t53 claim, t101 bounded release
while still occupied; no unsupported clearance, placement, or expenditure.
Both integrated in `1cb9e7b` (single Goal stop cleanup conflict resolved by
preserving both staircase and pillar cleanup). Static registration 503
required tests, 664 JUnit annotations; source/site checks pass. Exact final
combined full [42935854673](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935854673),
W11 [42935858362](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935858362),
isolated pillar W11 [42935818625](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935818625),
and same-host flat BA [42936050051](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936050051)
control `c00cf35` -> `1cb9e7b` pending at this checkpoint. No installed JAR
or default branch change, no release qualification claim.

Terrace `9d73f2e` [42934207545](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934207545)
is behavioral RED again (0/828 near10, closest23.937, maxX33.7/maxY80.252,
TPS8.035). Its focused baseline failed precondition, not intended assertion;
do not promote even if unit tests pass. Need trace witness start/clear and
actual planner result. New passive atomic terrace harness `adc1be5`
[42936065075](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936065075)
uses original SHA9857a6be archive, no changed geometry or player movement;
first control on `2939053` (498-test source, not current stage), full 480x64
observer and clean shutdown. Existing legacy fixture only samples12 actors.

Parkour allocation candidate `d1192c1` full
[42933570757](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933570757)
passed 668/668 JUnit and 498/498 GameTests. Independent original control
[42933708351](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933708351)
and candidate ordered oracle identical for four mixed/exhausted traces,
including exact 2048 stand budget. Same-host AB
[42934626543](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934626543)
control `2939053` vs `d1192c1`: TPS8.037->8.443, mean120.227->114.713ms,
allocation14.021->13.805MB/tick, heap478.337->453.087MB, peak848.298->574.620MB,
both zero proximity. Exact window JFR [42935525348](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935525348)
target coordinate allocation sampled weight212.592->56.036MB (-73.64%),
all parkour sampled511.887->363.194MB, no proven parkour CPU gain. BA
[42935565406](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935565406)
pending; isolated until repeatable and combined qualification.

Water64 separate fixture initial `863731c` failed setup (chmod mode-only
guard); `519b7ea` [42934536231](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934536231)
480x64 raw valid identity but no swimming-pose runner and out-of-bounds
lateral drift; `e1a4ed1` [42935128435](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935128435)
failed numeric Carpet heading argument mismatch, no water entry. Corrected
coordinate look `7f1a9e7` [42935514825](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935514825)
actual 119 wet ticks, 84 vanilla swim-pose ticks, max fluid height1.692,
far shore grounded t160, but knockback after reversal exits strict z bounds
at t429. No qualified water64 run yet; original geometry/failed raw retained.
Correct only legitimate input controls, or explicitly separate and lock a
physical lane variant without substituting its results for original fixture.

## Later exact receipts: 503 required physical tests green, release still blocked

The integrated source `1cb9e7b23b3c87e2b906f707fe28f4fab5afae74` passed
[42935854673](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935854673):
Java 21 JUnit BUILD SUCCESSFUL and **503/503 required Minecraft GameTests**,
including the independently qualified staircase, sprint and bounded pillar
collision recovery tests. Build/JUnit [42935856940](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935856940)
also succeeded. The exact preceding `3ed2357` combined full gate
[42935434565](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935434565)
and build/JUnit [42935434511](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935434511)
completed successfully. No installation or release promotion.

Exact `1cb9e7b` unchanged W11 [42935858362](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935858362)
qualified fixture, all 64 original UUIDs, 480 consecutive frames, caps 4/32,
and clean shutdown; 128/30720 near10, 124 near6, 244 upper-ground pairs.
TPS 8.639, mean/P95/P99 MSPT 112.362/259.369/379.977, allocation 15.677MB/tick,
mean/peak heap 510.996/967.705MB. One actor (slot36) reached the top. The
isolated final pillar safety source `1c00dff` exact qualified W11
[42936199149](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936199149)
had 169 near10, 164 near6, 410 upper-ground (two actors), TPS8.45,
mean/P95 MSPT114.81/266.35, allocation14.65MB/tick. Neither demonstrates
adequate group pursuit. The isolated pillar's preceding run42935818625
was runner-Z-invalid, not a qualified performance comparison.

Same-host exact integrated flat BA [42936050051](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936050051)
control `c00cf35` vs candidate `1cb9e7b`, identical fixture a746cd9e, both
qualified clean: near10 15826->19255/30720 (51.52->62.68%, +21.67%), near6
13307->17042, mean first catch230.359->178.891 ticks, max328->296,
postcatch99.05->99.92%, all64 catch. TPS20.031->20.018; mean MSPT32.848->35.521,
P95 79.745->75.613, P99 110.678->94.375; allocation6.186->5.317 MB/tick
(-14.04%), mean heap531.4->548.3MB, peak861.8->733.5MB, JVM CPU84.23->90.30%.
This confirms the integrated ground pursuit improvement and allocation reduction,
not an across-the-board performance gain or the 80% full-window goal.

Isolated parkour allocation `d1192c1` BA [42935565406](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935565406)
also qualified both arms, but allocation13.874->15.817MB/tick, TPS8.238->8.071,
mean117.275->119.857ms, P95 295.334->353.720, P99 404.291->573.086. The targeted
coordinate allocation fell 65.6% BA (73.6% AB), but whole-server benefit did
not reproduce. Hold isolated; do not merge. Exact JFR audit `8dcae6f` also
found Fabric PathContext.getNodeType CallbackInfoReturnable materialization
in combined `3ed2357` vs isolated `443a5cf`; separate runs cannot establish
sprint causality. No Fabric hook bypass. See worker audit
`docs/P43_W11_NATIVE_SCRATCH_ALLOCATION_AUDIT_2026-11-10.md` on its branch.

Worker water64 open-bank `b994e68` [42936109148](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936109148)
and separate lane `776ce9d` [42936173150](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936173150)
finally qualify real moving Survival and 480x64 original identities, genuine
swimming, dry far shore, caps and clean shutdown on exact production `c00cf35`.
Open-bank: near10 8417/30720=27.40%, approach25%, water57.66%, shore14.88%;
all64 actually wet and swimming, 35 exit, nine never near10. Actual player
entry23, shore158, wet121/swim84, travel139.06; TPS20.016, mean37.750ms,
allocation6.889MB/tick. At frame150 all64 wet but zero active swim, 39 outside
the existing 8-block exit radius; at frame240 59 wet and only three far-shore
grounded. Separate lane near10 26.243%, 32 exits; not a matched comparison.
Investigate exact same-target swim-to-shore continuity, then late occupancy.
No fixture relaxation, no forced movement, no production change yet.

Atomic original terrace [42936065075](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936065075)
on `2939053` produced 480x64 raw observations and clean exit but **FAILED**
strict player-route qualification: first x>=141 at frame398, 82/480 outside
the constructed route. Raw zero near10/upper is diagnostic only. Preserve
original geometry/receipt; a separately locked bounded runner path is needed
before qualifying the latest integrated source. Do not weaken original gate.

Isolated W11 probe reason diagnostic `dae18b3` branch
`cloud/p43-probe-reason-audit-20261110` keeps production `src/` identical to
`1cb9e7b`. It records admitted main probes' prior cadence deadline, last fresh
tick, actual path ownership/safety/completion/remaining nodes, target drift,
task and movement flags in bounded extra observer CSV. Static site verification
and 29 Python harness tests green; actual cloud diagnostic
[42939343022](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939343022)
completed successfully. Diagnostic timing is not a benchmark. The bounded
observer and read-only analyzer (`3420c27`) validate exact source/fixture,
raw hashes, identity, and all 480x64 frames. Actual main probe admissions
7670, 7465 (<10 ticks since the previous fresh probe), 3529 before prior
deadline, 3508 early target drift with no pending exact task, 3913 other early
no-task probes, only 44 early exact-task probes, 6398 stationary over the
preceding five measured frames, only 199 early drift with moving safe owned
unfinished partial of at least three nodes. Thus simply retaining partial
paths cannot address the majority of this cost; most are already stationary
with no live path. Exact staged W11 raw 42935858362 has Pearson probe-unit
vs per-tick allocated bytes r=0.941, probe units vs work time r=0.750. These
are associations, not causal performance claims. Do not defer exact mutation
authorization or change the 4/32 caps.

Independent shared-route diagnostic `5d6e905` [42939455822](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939455822)
records actual Goal branches during the same locked W11 fixture: 3476 useful
partial yields to active leases, 2332 to completed leases, 690 failed yields
to active, 318 to completed, in 480 measured ticks. All recorded fresh partial
endpoints are Y77; zero verified upper-route suppression. First actual useful
yield t475 actor slot34 at (12.647,77,-2.598), target x45/Y84, safe useful
path end(30,77,-16), another pillar lease at (17,77,1). The diagnostic leader's
first two rises occupy the same physical column, not a proven reusable
entrance. Do not remove shared yield indiscriminately. Separate physical
experiments must establish a completed walkable staircase/upper route and
safe independent approach outside the active exact work footprint.

Exact staircase admission diagnostic `67cadb33`
[42939479472](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939479472)
supersedes the older no-reservation trace for the current staging source:
slot42 has confirmed fresh FAILED and reserves exact PLACE_STEP (17,79,-8)
t611, pending t614/615, cleared t616. Runner x68.236->66.833, while actor
source x17: generic same-target construction drift (squared <=2) and nearby
lateral-step exception (source distance squared <=100) cannot retain it.
Candidate correction requires focused physical RED and exact live staircase
witness, reserved step and existing validity; no generic range relaxation.

Terrace bounded-v1 separate route fixture `4ae5704`
[42939341432](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939341432)
is the first exact `1cb9e7b` qualified all-tick bounded terrace result. Original
geometry/summons/jump; real Carpet runner reverses at x>=125 then x<=65,
480x64 original identities, zero outside route bounds, max x125.1263,
travel136.2164, east94.10/west38.08, grounded jump and clean shutdown. Actual
0/30720 near10/near6/upper, TPS6.9915, mean/P95/P99 MSPT139.893/349.346/499.182,
allocation33.0548MB/tick, caps4/32. Runner is elevated y>=81 only first 70
frames; actors reach wall x>=17 first around frame40. Diagnose initial climb
before player descends and subsequent low pursuit separately. Original
unbounded fixture failure remains recorded, not overwritten.

Exact current open-bank water baseline `7bcf211`
[42940050577](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940050577)
qualified production `1cb9e7b`, unchanged original open-bank fixture: 7865/30720
near10 (25.602%), approach37.432%, water55.882%, shore13.637%, all64 swim,
31 exit, ten never near10. Entry23 shore146, wet109/swim72, travel146.70;
TPS20.016 mean43.316 P95 110.545 P99 178.913, allocation7.139MB/tick, caps4/32.
Earlier unchanged trial42939599893 invalid runner z bounds; retain separately.
Focused exact water test-only `6d5600f` [42939551298](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939551298)
RED: dry t19 runner x23.03, Named x12.59; 40 dry ticks later actor x12.28,
wrong-bank movement. Candidate `1e3f612` [42939998489](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939998489)
same physical test GREEN, all five focused water tests and JUnit pass: actor
x13.167 at dry t19, x19.928 after 40 ticks (+6.761), grounded dry x26.217
by t180 then melee completion. Goal-owned last wet witness is bounded 100t,
live same target/permission/geometry and consecutive target motion, certified
4-block water slices only; independent complete navigation and existing active
exit remain authoritative. Full [42940267551](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940267551)
and exact unchanged candidate open-bank [42940352875](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940352875)
pending at this checkpoint; not yet integrated. Safety follow-up covers invalid
wet witness/target reversal, no stale commands.

## 20:54 EST: independent physical fixes and integrated qualification

* Wet continuation exact `1e3f612` full [42940267551](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940267551)
  **504/504 required physical and 664/664 JUnit**, unchanged real dry-transition
  RED/GREEN. Additional test `8fb800f` focused [42941068829](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941068829)
  6/6: actual wet cell (22,5,6) blocked t19, witness revoked and existing
  WATER_EXIT active t24. Original v1 candidate [42940352875](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940352875)
  raw 11173/30720 near10 (36.37%), all64 grounded far shore final, **invalid**
  player x100.018 at f445 then leaves real bank. Exact retry
  [42940666402](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940666402)
  raw12110/30720 (39.42%), all64 grounded far shore final, **invalid** player
  z3.51578 at f470. No matched improvement claim. Late bank read-only
  [42940240646](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940240646)
  on 1cb9e7b: 686/693 wet samples x>=42 active WATER_EXIT, only35 claim waits,
  zero hard obstacle waits, one-cell waypoint progress .0287-.0311 blocks/tick.
  Separate physical wet-waypoint speed experiment planned; no executor change yet.

* Rear sprint test-only `6f8f8b9` [42940133897](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940133897)
  503/505, both new tests intended RED at gap25.3458 with real straight
  owned complete path and four consecutive valid segment witnesses, no sprint.
  Candidate `917b206` full [42940279861](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940279861)
  **505/505 + JUnit**, actual t5 grant at gap25.2737 and immediate reversal/new
  wall revocation t6-8. Additional short-corner `863cc51` full
  [42940749524](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940749524)
  **506/506 + JUnit**, real runway4.8458, four witnesses zero sprint. Existing
  P41 tests unchanged. Uses exact live owned route segment, full swept safety,
  original speeds, bounded 10-20 block lookahead with stopping reserve and
  strict course/target/revision/geometry. Same-host flat64 BA
  [42941276627](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941276627)
  still pending at checkpoint.

* Exact reserved stair test-only `a26f418` [42940562924](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940562924)
  intended RED: t11 exact reserved PLACE_STEP, t14 runner crosses second X
  block, cancelled WINDUP3/4, 16/16 material. Goal-only `88c89b1` focused
  [42940878645](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940878645)
  2/2 + JUnit: t11 reserve, t27 paid and landed exact step, driftSquared25;
  original stair builder t211/followers t308/328, six supports. Retains only
  original live bounded stair witness/claim/source, unchanged mutation checks.
  Full [42941149663](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941149663)
  pending. Exact unchanged W11 [42941152791](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941152791)
  qualified, 122near10/112near6/230upper, only actor39; TPS11.45, allocation
  34.16MB/tick. Baseline128/124/244, no crowd-level improvement or matched
  performance claim. Actor39 rises in same pillar column y77->79 before
  lateral stair, 7 others remain grounded within3 blocks of base; inaccessible
  entrance distinct from reservation drift.

* Shared wait cadence test-only `9225b2c` [42940551440](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940551440)
  real RED: stationary supported material-empty follower, same actual shared
  lease/terrain/target, no task/path, repeated fresh probes at 3t and6t before
  original10t deadline. Independent actual opening test passes. Candidate
  `cd652d0` focused [42941462731](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941462731)
  2/2 + JUnit; 3 observed stable exact intervals 10t, zero early; actual ramp
  opening t35 and fresh complete owned path t36, same lease. Retains only
  cadence deadline, no probe/task authority; conservative live owner/lease,
  stand/course/permissions/geometry/region/chunk lifecycle revocation.
  Full [42941687654](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941687654)
  and matched W11 AB [42941690860](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941690860) pending.

* Completed reusable stair distant follower test-only `30ca419`
  [42940903136](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940903136)
  valid physical RED on unchanged1cb9e7b. Autonomous builder six paid grounded
  supports t23,58,86,123,158,187, upper t211. At t436 both original empty
  floor followers have fresh complete safe local upper paths9/10 nodes, but
  far moving Survival target x70.66 yields incomplete lower paths47/48 nodes.
  Actual lower path adoption t438/440, no shared lease, both remain floor
  through400t, no topout/construction. First attempt42940493169 invalidated
  by floor drop/natural recovery; retained. Narrow complete local top-out
  path selection with live completed geometry and full path authority is
  independent from shared yield. No production fix yet.

* Safe separate staging test-only `3902707` [42941462572](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941462572)
  valid physical RED: live actual other PLACE_STEP lease t20, safe native
  incomplete 14-node path with 10 separate lower nodes, same player/identity,
  5 active fresh probes,22 admitted idle useful partials,192 shared samples,
  zero follower motion, builder still six paid landings and topout211. Earlier
  unqualified attempts retained. Separated lane proves safe staging, not
  useful access to a completed stair; require actual W11 prefix evidence
  before code, preserve all mutation yield and builder clearance.

* Terrace all64 exact diagnostic `37a6891` [42940721363](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42940721363)
  qualified 0near10/upper; 1840 decisions,1823 geometric progress,14 same-cell,
  2 no-progress,1 missing; ZERO spent-terminal witness/reject. M55 t358/361
  certified pillar target x41/42 y84, FAILED unconfirmed; t365 x43 certificate
  null and ordinary useful USABLE. M23 t364 staircase and M47 t365 pillar,
  both t367 x43/y83 ordinary USABLE. Need exact budget vs geometry eligibility
  trace before correction; not evidence for same-level terminal watch.

* Canonical exact-source harness integration `9590f02`, 37 synthetic contracts
  then exact cloud bounded terrace [42941088645](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941088645)
  and v1 water [42941091968](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941091968)
  both qualified with production identical1cb9e7b. Terrace0near10/upper,
  TPS10.468/mean92.777/alloc30.540MB; water7190near10/28exits, TPS20.025/
  mean44.216/alloc7.529MB. New source verifier requires clean exact dispatched
  commit/build files and no archive overlay; original immutable fixture bytes
  and observer SHA preserved. New paired v1/terrace/v2 workflow `60bc754`,
  **40/40** Python tests. Separate v2 original pool/input, actual dry bank
  x50..200,z-32..32, pre-exit original bounds, post-exit strict physical
  x50..195,z±24,y76.9..80, no reentry, actor bounds, exact 480x64/caps/identity.
  Fixture SHA e3504891e03a254fe19f046f30b8bcddaa39d0d53f7b6c6f72048b37cc8cee49;
  same observer SHA07ecea717655431c77a927678ce96a7c680477cd06ac5742ccfe065adbaed8b0.
  Water-only `d5b7bd7` full [42941526937](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941526937)
  and v2 AB [42941523647](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941523647) pending.

* Next isolated combined `6d99e47` includes water, rear sprint and exact
  stair retention; expected 509 required, clean cherry-picks, no production
  merge into canonical staging yet. Full [42941715777](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941715777),
  W11 [42941788799](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941788799),
  bounded terrace [42941792010](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42941792010)
  pending. Release remains closed: actual population-level physical pursuit
  and stable resource results still insufficient.
