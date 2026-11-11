# Native scratch measured-window audit (not a promotion)

Control `e53dbf9078b0233e351039a4990ddcfd6166abd0` W11 42926944937, artifact 13813824054; scratch `315844cb816168fa3d0720b00c8aafc941ca91a8` W11 42926948528, artifact 13814881428. Production SHA256 respectively `6973ceaf7aa76e6a1a90ba8b788477eaedb83216a94cb71a56b0bc535842c63d` (266) and `c7923e3c87a41e9d01009c0a8415efba59812dc18346df42573f6e03be504fdb` (268). JFR SHA256 `9ccd1cf333a0e8b2a5542601bf571daa1e68c5c04fb1cdc6579faf53f2d2d531` / `889237cec77d6357bee5939874a807f0a3dcc0cd02e5673eb5f95c6fe269c112`. Read-only cloud JFR audit 42930680904, jobs 130228341774 / 130228342352; exact first 480 CSV ticks, same epoch boundary calculation as W11 CPU metrics. Windows 23:54:36.036–23:55:11.430 UTC (270..749, 35.394s) and 23:55:00.538–23:55:46.257 UTC (318..797, 45.719s). Both measured fixture-qualified, 30,720 actor records, zero near10/upper; only control end-to-end shutdown qualified.

## Direct measurements

| Metric | Control | Scratch |
|---|---:|---:|
| Allocation bytes/tick | 17,446,292 | 12,891,916 |
| TPS | 13.562 | 10.499 |
| Mean MSPT | 71.104 | 91.236 |
| Median/P95/P99 MSPT | 49.697/192.191/329.997 | 63.765/248.922/445.773 |
| Mean/peak heap MB | 492.247/637.534 | 509.377/703.594 |
| Mean JVM CPU % | 93.628 | 94.946 |
| GC count/ms | 77/1125 | 61/1143 |
| Planner calls/admissions | 489/248 | 414/232 |
| Probe calls/units | 10799/7457 | 10863/7477 |
| Runner travel | 132.882 | 132.836 |

Server-thread execution samples 2073→2617; exclusive groups native probe 1195→1340, terrain planner 293→327, other Goal 151→258, other chunk 154→300, other 197→306, route 70→63, other vanilla path 7→16, telemetry 6→7. Of +544 samples, +145 probe, +399 outside probe. Scratch is per-maker fields, not ThreadLocal. Scratch-frame inclusive 167 samples (102 PalettedContainer.get, 21 VoxelShape.isEmpty, 12 SetN.probe, others); only 9 redirect leaf samples (8 node and 1 floor). Inclusive count is not guard overhead. Probe leaf PalettedContainer.get 63→581, IdentityHashMap.get 58→179, Fabric LandPathNodeTypesRegistry.getPathNodeType 439→0 visible in candidate top list, PathNodeTypeCache.compute 79→0 visible in candidate top list. Major leaf attribution redistribution is consistent with different JIT/inlining and workloads; no causal regression proven. Compile events 82→98, sum duration 14.250→22.920s (not wall time or CPU time); Worker-Main execution samples 1046→1401. JFR GC pause sum 1.125492→1.143678s, count 77→61; concurrent collection durations 12.647→14.313s are overlapping and not pauses. GC pauses cannot explain additional ~9.66s measured tick work.

## Weighted sampled allocation (not exact byte accounting)

| Class / scope | Control MB | Scratch MB |
|---|---:|---:|
| All server | 8554.545 | 6427.916 |
| Probe stacks | 4114.502 | 2022.233 |
| Probe BlockPos | 746.030 | 66.097 |
| Probe Mutable | 626.841 | 2.619 |
| Probe FractionalDoubleList | 465.707 | 3.530 |
| Probe PathNode | 328.685 | 306.907 |
| Probe LandPathNodeMaker lambda | 1396.672 | 1070.010 |
| Probe RegularEnumSet | 271.737 | 292.449 |

Original getPathNode Mutable 623.698MB, BlockPos.offset 686.991MB; neither site appears in candidate top allocation sites. Remaining candidate BlockPos is getSuccessors. Shape allocations may reflect compiler/workload variation, not direct removal by scratch alone. Allocation reductions corroborate exact counters; CPU regression remains unproven mechanistically.

## Shutdown

Scratch observer closes 524 frames and saves measured profile, stop command acknowledged at 23:55:51, last server lines Saving players / Saving worlds, then unchanged 240s process wait times out. Control closes 489 frames, saves all dimension chunks and exits successfully. Pre-close JFR cannot contain the later shutdown stack; no thread dump present. Do not infer deadlock or scratch causality from the last line. For a future independently authorized repeat, collect a bounded thread dump on timeout while preserving failure gate.

**Decision:** no production change, no promotion. One pair has similar probe counts but different starting ticks/grounding/trajectory, planner workload, JIT and background work. Scratch removes major allocation classes but not proven CPU overhead; shutdown failure remains independent evidence. The audit branch only adds cloud analysis tooling and documentation. No local Java/JFR/Minecraft.
