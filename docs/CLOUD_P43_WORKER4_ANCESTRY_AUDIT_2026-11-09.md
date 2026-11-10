# Worker 4 independent cloud ancestry, fairness and cliff audit (2026-11-09)

**Scope:** Read-only source/manifest/archive inspection on private cloud commit
`6965490d6ebb0dbee59298b0d12828a61ca850ab`, in an isolated
`audit/cloud-p43-worker4-20261109` worktree. The source audit used Python's
`tarfile` and SHA-256, Git, and archived source-locked receipts. No Java,
Gradle, Minecraft, local server or original/prime worktree was modified.
The cloud branch is a portable repository snapshot, **not** a physically
qualified p36/p41/p43 candidate or the installed Prism JAR.

## Direct source ancestry and activation

- Cloud `CrossedTraversalGoal.java` SHA-256:
  `E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119`.
  Frozen p36 installed-source Goal:
  `21449CC2459BCE39D565AC0778FE22DEAC69D949579D140F175B68B67BD9D846`.
  Frozen p41/p43 measured-control Goal:
  `0E2B91199516BDF2CC8AFCA753DE8FD1EE314CAF2D05C99F86DA00614D60F6A9`.
  Frozen p43 fair Goal:
  `43F3A36B5A52CF167FD38517072C870841D91FE6CF6898DD50DA3F3C89DBD23C`.
  These are different behaviors. A green build of cloud HEAD cannot validate
  the installed provisional p36 behavior or any later frozen candidate.
- Cloud `CrossedTerrainPlanner.java` SHA-256
  `F9AF9D48955E4701F05EBD1570C4E5041BF087A06F588B8E32E9C571693CB5E5`
  is byte-identical to p36 and p41 but **not** the separate p43 primitive-overlay
  candidate (`68A496F5E39B1CD00F6F586979C1D660854D8CFAF980F3DD4B4EEF766419B563`).
- Compared cloud against both frozen archives via file-by-file hashing.
  Relative to p41, cloud differs in the Goal, `CrossedGroundMoveControl`,
  `EntityNavigationRequestMixin` and `CrossedNavigationRequest`. It lacks
  p41's native `EntityNavigation.recalculatePath` replacement-path witness and
  level-ground direct-bearing/sprint behavior; p36's protected post-step spur
  is also absent from cloud. The p41 archive has seven different common
  source files including two GameTest files and its manifest, plus 17 paths
  absent from cloud (some intentionally preserved backup files). Do not cherry-pick
  these features without their full exact-source safety tests and new acceptance.
- Parsed the actual Fabric GameTest entrypoint lists, resolved every class
  against its archive and counted only `@GameTest` annotations declaring
  `batchId`: cloud **31 classes / 400 annotations**, p36 **35 / 441**,
  p41 **39 / 477**, p43 reserve-one physical485 **40 / 481**. These are
  static annotation counts, not measured required-test pass totals. Cloud has
  the older 30-case ground/canopy pursuit suites, but lacks registered p36
  postcommit/fresh-probe/world-return/owned-partial safety suites and the
  p38 ground/vertical, p39 ground, p41 sprint and p43 real-actor fairness suites.
- Automatic `.github/workflows/crossed-build.yml` runs
  `./gradlew test remapJar` **without GameTests**. The distinct
  `crossed-gametest.yml` must be manually dispatched, optionally using
  `tools/restore_experimental_source.py` with a manifest-pinned archive.
  The cloud automatic check cannot substitute for a source-specific
  Fabric `runGameTest` receipt, even if its JUnit and remapJar succeed.

## Real fairness evidence and first-admission limitation

Cloud Goal's `tryAcquirePlannerSlot` (lines 5282-5301) is a synchronized,
server-time-reset first-arrival counter capped at four actual planner
admissions/server tick; it has no per-actor ticket or eligibility queue.
`planTerrain` (lines 1599-1652) consumes one slot for the first mutation
search and may consume a **second** for a permitted BREAK fallback, competing
with V3 and other planner users. A denial returns with no new terrain cooldown
deadline. This establishes absence of an admission fairness guarantee, not
continuous starvation by itself.

Existing archived p43 instrumented 64-Named cliff evidence reports **941
planner requests, 660 admitted, 281 denied**, three requesting actors never
admitted during the finite trial, and nine complete windows whose first/BREAK
failed-search timings sum to **11.417 seconds** of overlapping server-thread
instrumentation. The trial ran **9.011 TPS** with **0/180** sampled actors
within six blocks. Those are historical p43 experiment measurements, **not**
benchmarks of this cloud checkout. An identical-context no-result cache is
not established as safe or useful by those observations.

The separately archived reserve-one variant achieved **643/643 JUnit**
but its full physical 485 GameTests finished **484/485**: one required
`P43_FAIRNESS_RED`, actor **226** denied again after an earlier denial
while actor **210** actually gained two admissions. Verified directly from
`research/p43-research-logs-20261109.tar.gz` member
`p43-fair-reserve1-corrected-physical485-a1-full-minecraft-attempt1.log`,
SHA-256 `D0CF48E6BCB1DFE495EB874C1BD3700E94DC44BE7A198FA7B17DD782C8B72144`,
RED line 1281 and required-test failure line 7455. Its three other
source-support, foreign-owner and target/corridor physical boundaries passed,
but they do not prove actual fair scheduling or complete path adoption.
**Reject reserve-one as a fairness fix**; a RED from intermittent request
attempts also cannot by itself prove a continuously READY actor was skipped.

Minimal justified next scheduler test: instrument exact server tick, actor ID,
actual `tryAcquirePlannerSlot` entry, ticket age, readied/cancelled state,
real grants and cap. Deterministically replay **real contemporaneous callers**,
prove a previously waiting eligible caller eventually receives an actual grant
under sustained contention, prove absent/phantom callers do not reserve
unused slots, maintain max four actual grants each tick, and invalidate
priority on objective/UUID/dimension/lease/world changes. Only after that
test is physically RED on unchanged baseline should a small scheduler repair
be evaluated. Do not increase the four-plan or 32-probe caps to hide queue
behavior. Owner and scheduler changes require worker1/prime coordination.

## Cliff and vertical physical evidence

The archived worker7 source-approach 484 baseline GameTest log,
SHA `E22F3BD20F3D8D9D88489AA7A1F00407F20F5FE7003584F8C55AD73BB3AD0CF9`,
failed one required `P43_W7_PHYSICAL_ASCENT_RED`: mob had in fact reached
**grounded Y=9** within **1.15 blocks** of its target after six construction
starts, but the fixture reported zero new cobble. The independently
archived corrected placement484 run,
SHA `CD4A635119050734D04D79F286FE6E3800B5A046167CA3FE98488CDA1AD9D620`,
passed **all 484 required tests** (full-log line 7523, build success line
7537); newly placed cobble was witnessed at **(22,2,4), tick 55**.

**Root cause demonstrated by a full archive diff:** worker7 baseline source
`research/nested-experimental-sources/p43-worker7-p43-cliff-approach-testonly-20261109-b45ec173c50a.tar.gz`
and corrected
`.../p43-worker7-p43-cliff-placement-witness-v1-20261109-02bd6b881f87.tar.gz`
have byte-identical production Goal (`0E2B9119...`) and TerrainPlanner
(`F9AF9D48...`). They differ only in
`NamedCrewP43CliffSourceApproachGameTests.java`: the first fixture
counted cobble in x=14..17 while the mob built near x=22; the corrected
fixture snapshots existing cobble and scans x=1..30 for *new* cobble.
This is a justified **test witness repair**, not new AI behavior.
Its qualified seven-high **prepared arena** proves a narrow physical
upward pursuit success, not organic cliff load performance.

Separately, a 64-Named moving-player vertical terrace v3 trial did retain
all 64 actors through 485 real pursuit ticks, 60/60 full-UUID lifecycle
masks, 7-block runner Y span, 109.241-block X progress and **20.027 TPS**.
The source-locked strict receipt is
`research/p43-research-evidence-text-20261109.tar.gz` member
`p43-worker6-fixturev3-strict-audit-attempt1-20261109.json`,
SHA `FDA1D4F3A8AC01D852C0AB306228BA2DC93B182769A02664DE4001D4703235B6`.
This verified **retention**, but the 12 sampled actors made **0/660**
within-six observations, min gap 24.1047, max observed mob Y80.2522
below runner start Y84. It did not show successful upper-7Y pursuit
or interception. An earlier 61/64 failure in a separate fixture
had three inWall deaths due to uncleared natural spawn terrain; do
not transfer that cause to the earlier distinct terracefix2 missing-eight
trial without its own evidence.

The six natural dark/mountain/birch comparisons cannot establish a winner:
strict auditor SHA `B0AFAFC6E10FA633A5630C6DA09B9EC5DA6B939D847FB6EBF8E2DF98F69D3FFF`
explicitly produced `REFUSED_NO_NEAR6_CONCLUSION` because actor UUID,
eligible-mask denominators and exposure intervals were not aligned.
Likewise p43 search-reuse's three matched cliff TPS ratios
(1.181, 0.805, 1.768) were volatile, with 0/1068 near-six and one
unequal sampled-motion pair: no reliable pursuit/performance improvement.

## Recommendation and limits

Do **not** merge an exploratory scheduler or cliff change into cloud HEAD
as a claimed safe pursuit upgrade. Preserve the frozen controlled source
and bring any chosen candidate through its own manifest-activated full
physical tests and matched moving-Survival 64-Named campaigns.
Prioritize a deterministic actual-admission fairness RED (including real
READY status), then a safe supported 7Y route that actually closes distance,
and source-matched cliff TPS/MSPT plus UUID/time-aligned natural A/B.
The existing isolated corrected worker7 fixture is ready for prime to
review as a **test-only** change; this audit intentionally makes no
production edits, test rewrites, CI dispatches, pushes or deployments.

**Status:** Evidence-only independent review. No local validation executed
under the worker's explicit no-Java/Gradle/Minecraft constraint. Retain
provisional installed p36 as the release boundary; any cloud build would
be a different source, and this report is not deployment authorization.
