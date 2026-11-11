# P43 W11 native scratch allocation audit (2026-11-10)

## Exact same-host evidence

W11 AB run [42930821749](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42930821749), artifact `crossed-w11-pair-52` (13815349604), compares control `b63601e9e8f026188a2a7d8e9b8df1054361f385` with native coordinate scratch `26a49433fef173f9b739e8e5fa0c60fd8ca961cc`. Both source/fixture locks and clean shutdown qualified. Fixture SHA256 `afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc`. Each arm has exactly 480 measured ticks and 30,720 actor ticks; neither has any near-10, near-6, or supported-upper samples.

| Metric | Control | Scratch |
|---|---:|---:|
| Measured ticks | 355..834 | 306..785 |
| Measured window duration (s) | 44.074 | 44.593 |
| TPS | 10.890704 | 10.764230 |
| Mean MSPT | 88.9665 | 89.5003 |
| Median MSPT | 69.4128 | 68.5337 |
| P95 MSPT | 210.5027 | 212.3203 |
| P99 MSPT | 320.0731 | 333.3142 |
| Server allocated bytes/tick | 14,203,060 | 23,194,520.75 |
| GC count / time (ms) | 50 / 930 | 79 / 1287 |
| Mean / peak heap (MB) | 568.716 / 840 | 525.909 / 858 |
| Planner calls / admitted | 115 / 75 | 222 / 78 |
| Probe calls / units | 11,265 / 7,649 | 10,969 / 7,500 |

Quarter allocation MB/tick: control 15.140 / 12.769 / 12.885 / 16.018; scratch 27.036 / 21.363 / 21.443 / 22.937. Quarter one has zero planner calls/admissions and near-matched probe calls/units (2509/1770 vs 2498/1763); the excess starts before late planner activity. Quarter four has 109/69 vs 220/76 planner calls/admissions. Final mean crowd x/z is 22.07/-14.31 vs 26.23/-15.58; 40 vs 54 actors have z < -14.5. Both remain around y=77.1 with no upper intercept.

## Measured-window JFR

Read-only cloud analyses [42932070026](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932070026) and [42932542422](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42932542422) succeeded against the exact raw recordings, with SHA256 control `34fdf1f8d5b37e33023a9549914954a55720b5b77a489f6e547031a41fe57144` and scratch `9e9e675dc4a43c658634f1951c8160ec1c2bd5b29a7dcd48e0df755cecd2b085`. JFR object-allocation sample weights are estimates, distinct from actual server-thread allocated bytes.

* All server sample weights 7.0123 -> 11.3366 GB; fresh native-probe weights 4.7860 -> 8.9342 GB.
* Scratch newly materializes 6,252,188,872 B weighted `CallbackInfoReturnable` in `PathContext.getNodeType`, in actual fresh probe stacks. The two largest stacks weigh 2.604 and 2.299 GB. The control has no such sampled probe allocation. Scratch removed large `BlockPos.offset`, `getPathNode` mutable-position and `FractionalDoubleList` sites, but the callback alone outweighs those reductions.
* Native-probe execution samples 2073 -> 2137. The control's Fabric registry leaf has 742 samples and `IdentityHashMap.get` 133; scratch has 897 `IdentityHashMap.get` and 123 `PathContext.getNodeType` samples.
* Detailed JFR frame types show the control's Fabric callback handler and registry method inlined inside JIT-compiled `PathContext.getNodeType`; scratch's `PathContext.getNodeType` is inlined into its caller but the Fabric callback handler is separately JIT compiled. This is consistent with a callback allocation surviving across the compiled handler boundary. The recording has no CompilerInlining/CompilerPhase events, so the exact compiler decision mechanism is not proven.

Pinned Fabric content registries `8.0.19+b559734419` source and classfiles confirm the cancellable `PathContextMixin.onGetNodeType` hook calls the registered dynamic provider with actual block state/world/position and `neighbor=true`, returning a non-null override only. A provider can return null or depend on live geometry. The pinned Yarn 1.21.1+build.3 mapped classfile and Loom decompiled source confirm the vanilla node-type cache is cleared per search. The remaining capturing lambda in `LandPathNodeMaker.getNodeType(III)` contributes 1.433 GB weighted control allocation, but a caller redirect may bypass third-party hooks and an ASM postApply patch is not worth the compatibility/order risk. No Fabric hook is removed or bypassed; reject scratch and vanilla lambda surgery.

## Mod-owned candidate

The control JFR attributes 153.37 MB weighted `BlockPos` allocation to `AutonomousParkourPlanner.Search.prepareExpansion` and 55.89 MB to `firstHorizontalStep`, versus approximately 164 and 133 MB in scratch. The source constructs each candidate landing before checking an existing packed exclusion set and recreates the same first-step position for many hypotheses. The approved independent candidate `d1192c199e6d6b09639b9b2cd587dba573d0a66c` atop `2939053f8b2b8979744cc39909d1f4f318ea3c56` defers landing construction until exclusion and gap checks pass and reuses at most eight immutable first-step coordinates per takeoff. It retains the existing stand-state call for each eligible hypothesis, UNKNOWN handling, ordering, candidate rank and all physical caps. No new world evidence cache or vanilla mixin is added.

Control-only exact test trace [42933708351](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933708351) succeeded; the initial run 42933614178 stopped at checkout because the action treated the abbreviated SHA as a branch/tag. The retry uses the full control commit and exactly the candidate trace-test file, with `git diff --exit-code -- src/main src/gametest`. Candidate full gate [42933570757](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42933570757) succeeded: 668/668 JUnit across 66 XML files, 0 failures/errors/skips, 498/498 required Minecraft GameTests. Artifact 13817333636 `crossed-gametest-64`. All four ordered callback/result/route trace SHA256 hashes match the control artifact 13817831433 exactly:

* Mixed origin (0,10,0): `dff3cca1a8dce8016e6ca696de16e45aff60e6c760239baf296b985c4fe79020`.
* Mixed negative origin (-300,-60,451): `ba3fc9765df2bd9801d2ae57d248fbe0b3c159bcd56982a38214f518fd79f738`.
* Mixed near world boundary (29999980,315,-29999980): `371223cec1495fd85a086158200ffbf446357d98be4428e56056da9d5a942ef3`.
* Exhausted stand budget: `67caf75ca233232699a8cc4d92f527641d870959f839fc0728697ef6d02f6906`.

The three translated mixed crowns each make 765 stand / 10 jump / 18 run-up / 3 preflight calls. The exhausted fixture makes 2048 / 89 / 108 / 23 and excludes the unsupported inference from UNKNOWN.

## Mod-owned candidate: qualified same-host AB

Exact same-host W11 [42934626543](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934626543), artifact `crossed-w11-pair-69` (13817069421), uses the identical latest `2939053` lifecycle harness on both arms. Both arms qualified (including clean shutdown). Control source tree is `58b48e3926091802d3c78a7ca0715b3be964fe6a4fe5976b190703bb32cba7a7`; candidate tree is `4efbb0ca03cad945b89db865bf948b2a3820ac82ff02f2e7da6462272fbe8abe`; fixture is the same `afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc`. First 480 measured ticks and 30,720 actor ticks per arm, not retained shutdown frames.

| Metric | Control | Candidate |
|---|---:|---:|
| Measured ticks | 312..791 | 328..807 |
| Window duration (s) | 59.726 | 56.850 |
| TPS | 8.036623 | 8.443215 |
| Mean MSPT | 120.226932 | 114.712480 |
| Median MSPT | 91.014523 | 86.526334 |
| P95 MSPT | 308.562197 | 296.362597 |
| P99 MSPT | 497.420027 | 488.849084 |
| Server allocated bytes/tick | 14,021,371.217 | 13,805,021.633 |
| GC count / time (ms) | 81 / 1404 | 81 / 1356 |
| Mean / peak heap (MB) | 478.337 / 848.298 | 453.087 / 574.620 |
| Planner calls / admitted | 126 / 77 | 208 / 88 |
| Probe calls / units | 11,223 / 7,629 | 11,194 / 7,618 |

All near-10, near-6 and supported-upper samples are zero. Quarter allocation MB/tick: control 15.409 / 13.480 / 11.620 / 15.576; candidate 14.538 / 12.620 / 11.458 / 16.605. Quarter mean MSPT 147.50 / 125.01 / 91.84 / 116.56 -> 134.61 / 113.82 / 84.44 / 125.98. Quarter four planner calls/admissions 120/71 -> 204/84. Runner quarter travel matches exactly (33.06/32.78/33.39/32.77 blocks, rounded). Final actor mean x/y/z 23.84/77.19/-14.67 -> 23.59/77.07/-14.60; 43 actors beyond z=-14.5 in each; max actor y=80.252 in both. The candidate does not cut probe work or produce an upper intercept.

Cloud JFR audit [42935525348](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935525348) analyzed exactly 00:53:55.865Z..00:54:55.591Z and 00:57:14.656Z..00:58:11.506Z, recording SHA256 `3c14278ff91ae2a27652e575e660a1c32b2e8511165dc17dbfe5a0eef1a9c0cd` and `ff1f69432b8e6a252a3f4a643cec05dd313f9467f090d160efc3689092edf4e1`. Weighted allocation (sample estimates, not actual allocated bytes):

* Target coordinate sites 212,592,248 -> 56,035,960 B (-73.64%): `prepareExpansion` BlockPos 138,228,840 -> 47,133,064; `firstHorizontalStep` BlockPos 74,363,408 -> `firstGapStep` BlockPos 7,855,512; candidate coordinate array 1,047,384.
* All parkour allocation 511,886,880 -> 363,193,800 B (-29.05%); all server 6,948,095,096 -> 6,811,636,328; native probe 4,627,877,592 -> 4,619,140,640.
* Server execution samples 3732 -> 3382; native-probe 2669 -> 2417; parkour 123 -> 127. These are wall-window sample counts, not proof of a parkour CPU gain. JVM/machine load fractions 0.9322/0.9725 -> 0.9362/0.9741.

AB establishes targeted reduction and favorable whole-server metrics in one qualified pair, not repeatability or promotion.

## Mod-owned candidate: qualified reverse BA, reject promotion

Reverse-order BA [42935565406](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935565406), artifact `crossed-w11-pair-76` (13818865908), uses exactly the same source trees and fixture as AB. Both qualified including clean shutdown, 480 measured ticks and 30,720 actor ticks per arm. The favorable whole-server result did not reproduce.

| Metric | Control | Candidate |
|---|---:|---:|
| Measured ticks | 316..795 | 321..800 |
| Window duration (s) | 58.267 | 59.472 |
| TPS | 8.237862 | 8.071052 |
| Mean MSPT | 117.275048 | 119.857397 |
| Median MSPT | 93.623100 | 85.201844 |
| P95 MSPT | 295.334180 | 353.719956 |
| P99 MSPT | 404.291108 | 573.086390 |
| Server allocated bytes/tick | 13,874,446.6 | 15,817,303.617 |
| GC count / time (ms) | 71 / 1312 | 75 / 1370 |
| Mean / peak heap (MB) | 486.197 / 656.409 | 495.217 / 945.593 |
| Planner calls / admitted | 178 / 76 | 391 / 204 |
| Probe calls / units | 11,255 / 7,662 | 10,885 / 7,480 |

All near-10, near-6 and supported-upper samples again zero. Quarter allocation MB/tick 15.060/12.767/11.806/15.866 -> 14.152/19.329/14.236/15.553; mean MSPT 146.42/114.20/88.46/120.02 -> 142.54/144.16/98.36/94.37. Planner quarter calls/admitted 0/0,2/2,0/0,176/74 -> 0/0,41/40,34/26,316/138. Candidate starts substantially more terrain work in quarters 2 and 3. Runner quarter distance matches AB and both arms; final actor mean xyz 23.64/77.14/-14.48 -> 26.25/77.07/-15.55, actors beyond z=-14.5 41 -> 52; max y=80.252 both. No new pursuit success.

Exact cloud JFR [42936542886](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936542886) succeeded; control SHA256 `6d42d8e44208b59658dbdd57ddb0a5beba2e26c9798cec1802d2908bfcc3b12d`, candidate `9d933282d454eb9391338e943106cb3a0cd62074c514b2a1385cdc9b347542ea`. Measured windows 01:05:00.885Z..01:05:59.152Z and 01:01:39.808Z..01:02:39.280Z. Weighted target coordinates reproduce the intended savings: 203,708,096 -> 70,069,152 B (-65.60%), landing 123,581,472 -> 59,071,504; first-step 80,126,624 -> 8,379,240; new array 2,618,408. All parkour allocation 451,736,768 -> 387,750,120 B (-14.16%). Total server weighted allocation 6,855,001,760 -> 7,779,342,840 B; native probe 4,652,097,936 -> 4,192,335,408; terrain planner 456,354,624 -> 1,791,977,448 (+1.336 GB), coinciding with admissions 76 -> 204. No `PathContext.getNodeType` callback materialization in either BA arm (only a 523,712 B common-node callback in candidate phase 2). Parkour CPU samples 123 -> 166, server 3608 -> 3599; no repeatable server CPU claim.

**Decision:** d1192c1 passes behavior equivalence and consistently reduces its targeted allocation sites, but AB/BA disagree on whole-server speed, allocation and heap. BA actual allocation +14.0%, P95 +19.8%, P99 +41.8%, with substantially different terrain workload. Do not promote/integrate based on these receipts. Preserve isolated commit and tests as evidence, not a deployed change. No production branch or installed mod was modified.

## Independent latest combined-source allocation regression

The prime requested read-only comparison of exact stair-only [42935419446](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935419446) (`443a5cff024471bcf06344f691cee8acd0ae522f`, artifact 13818232524) and combined sprint+stair [42935438620](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935438620) (`3ed2357574d656725928fe41dd475673fa7d40c3`, artifact 13817819681). Both qualified with identical strict fixture; separate runs, not a same-host pair. The only production source difference is `CrossedTraversalGoal.updateStraightSprint` and its lease bookkeeping. There is no native scratch patch or parkour allocation candidate in either arm.

| Metric | Stair-only | Combined |
|---|---:|---:|
| Exact measured ticks | 259..738 | 306..785 |
| Window duration (s) | 33.183 | 42.161 |
| TPS | 14.465149 | 11.384971 |
| Mean MSPT | 66.693910 | 84.725606 |
| P95 MSPT | 158.012424 | 194.146409 |
| Actual server allocated bytes/tick | 11,464,868.5 | 35,598,364.767 |
| Planner calls / admitted | 1736 / 1255 | 1933 / 1311 |
| Probe calls / units | 11,788 / 7751 | 12,118 / 7949 |
| Near10 / supported-upper pairs | 114 / 226 | 0 / 0 |

Cloud read-only JFR audits [42936079874](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936079874) and [42936266105](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936266105) succeeded against exact SHA256 recordings `60492eacd3b71cdb1cd91541a6f594e52fdd3c0bd75fa3e7074f98b0097d2821` and `fb86c34b1845538c3abdfea7f04866ed912493ad43a8b91baa1cd26a9e2f6931`.

* Server weighted allocation 5,712,080,264 -> 17,293,714,368 B; native fresh probe 4,219,151,632 -> 15,485,987,216 B. Native probe explains 11.267 GB of the 11.582 GB increase (97.3%). Other-goal rises by only 124 MB; terrain planner falls by 17 MB.
* Candidate native `PathContext.getNodeType` materializes 8,828,202,216 B of weighted `CallbackInfoReturnable` across the four measured 120-tick phases (1.912/2.430/2.542/1.945 GB). Stair has no sampled callback at that allocation site, only 523,712 B in phase zero at `LandPathNodeMaker.getCommonNodeType`. Native capturing lambda also rises from about 0.524 MB to 1.609 GB. Native probe counts/units increase only 2.8%/2.6%.
* Actual compiled stack frame types show stair `PathContext.getNodeType` JIT compiled with the Fabric handler inlined; combined `PathContext` inlined into its caller with the Fabric handler separately JIT compiled. This is the same materialization pattern previously observed in native scratch, now with unchanged native path source. It establishes the recurring mechanism, not a causal compiler decision tied to sprint source.
* Inclusive stack attribution to `updateStraightSprint`, `hasCertifiedLevelGroundCorridorTo`, `isPhase3ASafeFastGround` or `isPhase3ADirectPlayerBearingAllowed` yields weighted allocation 2,618,536 -> 0 B sampled and CPU samples 0 -> 2. The new sprint checks are not the dominant allocation mechanism in these recordings. Zero samples is not proof of zero allocations. Separate run/host conditions and compiler state preclude claiming sprint itself forced the compilation boundary.

Do not bypass the live Fabric provider hooks or promote the combined source based on these observations. A matched/reversed current-source comparison would be needed to establish causal repeatability; physical pursuit is independently unresolved. No production change was made for this audit.
