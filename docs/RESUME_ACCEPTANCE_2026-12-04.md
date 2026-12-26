# December 4 resumption: acceptance ledger and candidate boundary

This is a development branch, not a release. Exact baseline: `9b4b2b6483fb8a07625708f61b94dbaf08dea59c`, 139 commits ahead of default `cloud/full-port-20261109` at `b3880e8`, zero behind. The older experimental physical vacancy candidate `4edbd93` diverges from this baseline at `811745f`; its test and implementation branches must be compared, not merged wholesale. The working base incorporates the November 19 shared stair/clearance improvements.

## Evidence carried forward

| Acceptance item | Exact recorded evidence | Status |
| --- | --- | --- |
| JUnit and required Fabric tests | [Nov 19 full workflow](https://github.com/BrodXI/crossedmodminecraft/actions/runs/44461909774): all 525 required GameTests passed on baseline | Historical pass; new source must rerun |
| W11 focused three | [Nov 19 focused run](https://github.com/BrodXI/crossedmodminecraft/actions/runs/44461906730), exact baseline, 3/3 | Historical pass; restore fourth focused fixture already present in full suite |
| W11 strict 20 | At least five distinct originals on grounded seven-high deck, at least five real paid supports, moving Survival runner by tick 780 | Must repeat, no reliable 100% claim |
| W11 64 x 480 | [Nov 20](https://github.com/BrodXI/crossedmodminecraft/actions/runs/44766023565): 0/30,720 within ten, 0/30,720 within six, 0 upper-ground observations; 132.836-block runner path | Behavioral failure despite qualified fixture |
| W11 performance | Same run: 20.022 TPS, 41.686 mean / 89.104 P95 / 109.199 P99 ms; planner max 4, probe max 32; mean heap 625.82 MB, peak 838.18 MB | Single observation; matched repeatability still required |
| Flat64 | Historical integrated 62.68% near10 full-window, all 64 caught; goal >=80% full-window near10 | Current candidate unverified |
| Water64 and terrace64 | Historical open bank 25.602% near10, 31/64 exits; historical terrace 0/30,720 near10/upper | Current candidate unverified |
| Natural ground/water/canopy/cliff | Historical individual passes are not current candidate/horde qualification | Exact repeated moving-player acceptance outstanding |
| Navigation V3 phases 1A–4C | Historical deployed work documented in `CROSSED_NAVIGATION_V3_NEW_CHAT_HANDOFF.md` | Preserve; require no regressions |
| Navigation V3 phase 5 | Caching, bounded planner/probe scheduling, replan efficiency, group reliability, load comparisons, live gameplay | Open |
| Release | No GitHub release; historical installed binary not verified in this GitHub-only session | Closed |

These are independent measurements, not percentages of project completion. Missing evidence is unknown, not 0%; a valid benchmark is not a successful chase. The earlier 100% individual acceptance metrics are retained as historical evidence only.

## First resumption changes

* The direct and multi-step clearance choices share one exclusive bounded reservation per follower. A foreign unexpired reservation cannot be stolen; renewal, switching, expiry and release preserve index consistency. The movement owner, collision proof, target/claim gate and time budgets remain unchanged. A directly chosen destination now checks other live claim columns.
* The bounded clearance search still examines queued certified exits after the step-proof budget is spent, never exceeds that budget, and preserves the shortest certified BFS depth. Synthetic boundary regression covers an already-certified three-step exit the old loop discarded.
* The original four-Named physical clearance witness is re-registered for the focused W11 suite without replacing its existing full-suite registration.
* W11 diagnostics now retain distinct original actor upper-deck, grounded near10/near6, first interception frame, distance and height evidence, late-window proximity, and requesting actors with zero planner admissions. The immutable fixture, telemetry assets and 480-tick window remain unchanged. The optional explicit gate requires declared positive distinct-actor thresholds and a clean receipt; a valid measurement or passing unit test cannot imply release acceptance. Old paired receipts can recompute new metrics from validated raw rows.

For a minimal behavioral witness (not release acceptance), analyze a complete evidence directory with:
```sh
python3 tools/cloud64/run_w11.py --analyze-only /path/to/artifact --require-upper-near10-actors 1 --require-upper-near6-actors 1
```
For stronger target acceptance, explicitly set the desired distinct-actor counts and optional full-window near10 fraction. Do not reinterpret 100% completion as 100% proximity over a window beginning with actors far from the runner. Keep fixture qualification, actual pursuit, matched performance and promotion separate.

## Next qualification sequence

1. Confirm every original W11 physical fixture on one source SHA: lower-ring 3/3, strict20 >=5/20 with paid supports and moving player, blocked descending negative, and original four-Named clearance. Repeat to detect flakiness.
2. Full exact-source JUnit and unfiltered Fabric suite. Independently audit required registrations, safety, original30 trajectory/proximity and build/remap.
3. Run immutable W11 64x480 and require positive upper-deck near6/near10 physical pursuit before evaluating further. Compare repeated matched candidates, not incomparable host runs; preserve identity, movement, support, permission, cap, shutdown, and resource evidence.
4. Reproduce and fix any remaining stair continuation, congestion, shore exit and mixed terrain wrong transitions with physical RED/green tests. Validate original flat, water, bounded terrace and natural dark/mountain/birch scenarios on exact source, including real moving runners.
5. Reconcile phase 5 performance, live multiplayer and encounter progression acceptance (including old-save compatibility, long soaks and combat/audio/raid playtests). Review intended diff and prepare remapped development JAR. No automatic promotion or installed-binary claim until required criteria pass.

## December 5 exact-source qualification and follow-up

[Run 47476756733](https://github.com/BrodXI/crossedmodminecraft/actions/runs/47476756733) on `668b64e039577fd02c845060eab7c643362a1957` passed all 526 required GameTests, JUnit and remapJar. Its independent W11 physical job failed the minimal interception gate: zero of 64 reached grounded upper deck or within six/ten blocks, zero of 30,720 actor-tick samples near six/ten, 132.836 runner travel, 7.743 TPS, mean/P95/P99 MSPT 126.112/312.419/502.195, seven requesting actors never admitted; planner/probe peaks 4/32. This is one observed run on an unmatched host, not a measured regression against the historical self-hosted run. Raw artifacts are retained in that run. The release gate remains closed.

The follow-up integrates the competing-proof paid-stair GameTest from `73218d702f0e92f4b16d1c142347fdfe9609eef8` without changing production movement, and adds read-only distinct-actor ascent milestones and never-admitted slot summaries to the immutable W11 analysis. These distinguish failure to reach the wall band from initial climb and later-height failure; they do not certify a route or change acceptance. New test and analysis validation remain pending until the new exact-source workflow finishes. No completion percentage has been increased.


## December 5 raw-evidence reconciliation and candidate

Run 47569593348 on `cc1159d` failed before W11 Minecraft at a synthetic exact floating-point comparison (2.999999999999993 vs 3); the assertion now uses numeric tolerance, not a changed physical acceptance threshold. Full GameTests completed 526/527, with the newly added pinned staircase proof observed and the existing `realMovingSurvivalPlayerRevealsActualStarvationOrDuplicateWork` failing `P43_INFRA_INVALID: unexpected actor death/identity/collision 14`. That gate remains required. Reanalysis of original run 47476756733 artifact 15914625335 (source 668b64e, first 480 consecutive frames 317–796) found 61/64 original grounded actors in the wall band and distinct grounded ascent counts at rises 1–7 of 21, 12, 1, 1, 0, 0, 0; closest distance 22.291578457875534. Seven slots requested planning but never received it (17, 27, 34, 52, 56, 57, 58). No interception or throughput gate has passed. Mixed shared stairs now permit an already existing loaded cobble rise when the ordinary transition independently certifies MOVE; the Goal parses the continuous mixed staircase and reserves only its first missing support, retaining source recertification. Completed paid stair recertification gets first choice against competing terrain shapes after normal natural/V3 and useful-continuation gates. Added a real-world mixed certificate fixture, a shape/membership regression, and exercised the actual competing selector in the existing paid-stair fixture. These are candidate changes pending exact-source validation; the raw trajectories do not prove either defect was the sole cause of the 64-actor failure. No cap or acceptance threshold has changed.


## Independent terrain-admission candidate (pending qualification)

The incomplete cc1159d real 56-actor planner trace (job 145829128601, stopped on existing actor identity/collision gate) recorded 808 V3 admissions, 2,148 V3 denials; 33 TERRAIN admissions, 143 TERRAIN denials; zero FRONT_WALL admissions, 71 denials. Twenty-four actor/tick pairs received V3 then were denied TERRAIN or FRONT_WALL, and 24 actors requesting TERRAIN never received that site in the retained trace. The candidate preserves one retry after real denied terrain demand at the same stand and authority within two probe intervals, only on independently incomplete/nonuseful fresh natural probes with confirmed escalation. Actual cap/admission and mutation gates still run. Reserved alternate-source FRONT_WALL demand can now report forecast readiness at the arrived source rather than unconditional dormancy caused by pendingAction. Added unit coverage of one-shot demand and unchanged hard cap, and retained the failed physical test with individual boolean/position diagnostics. This trace was incomplete and is not a representative W11 workload or proof of speedup; independent candidate requires full GameTests and immutable 64 pursuit before integration. No completion increase.
