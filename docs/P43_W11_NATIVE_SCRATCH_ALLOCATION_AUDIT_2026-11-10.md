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

The three translated mixed crowns each make 765 stand / 10 jump / 18 run-up / 3 preflight calls. The exhausted fixture makes 2048 / 89 / 108 / 23 and excludes the unsupported inference from UNKNOWN. Exact same-host AB W11 [42934626543](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42934626543) uses the identical latest `2939053` lifecycle harness on both arms; performance qualification remains pending.
