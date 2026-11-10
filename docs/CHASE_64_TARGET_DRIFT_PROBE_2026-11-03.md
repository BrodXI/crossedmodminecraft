# 64 Named vs one moving player: target-drift trace (2026-11-03)

## Scope

Following the deployed two-fast-path release, an isolated **read-only production-source** chase used the prior patched snapshot at `build/dense-64-optimized-20261103` and its Fabric 1.21.1/Carpet test server. The snapshot matches the deployed release for **Named-vs-Named** push behavior and route-world-view memoization, although it predates the final Hunter-safe archetype restriction. There were **no edits to canonical gameplay source or Prism**, and this is not a new deployment.

A copied probe script (`run/stress64_one_target_drift_probe.py`) created a *new* disposable flat test world (`dense-target-drift-probe-world`), one moving fake Survival player and 64 independently summoned Named Crossed, all on a 148-block supported runway. Only two of the 64 received the existing `crossed_nomad.ground_pursuit_debug` tag. It logged real navigation probes/reissues during an 18-second chase; the server then shut down cleanly. The snapshot's original `server.properties` was backed up and restored with equal SHA-256 after shutdown; original seeded benchmark world and outputs remain intact.

## Measured trace

With the tagged debug logging active, `GroundPursuitDebug` lines recorded:

| Tracked mob ID | Fresh path probes | Reissued vanilla routes | Probe spacing | Target block drift |
|---|---:|---:|---|---|
| 2 | 55 | 53 | mean **6.98 ticks**; 46 intervals of exactly 7 ticks | 54/55 probe events |
| 18 | 54 | 53 | mean **7.08 ticks**; 46 intervals of exactly 7 ticks | 54/54 probe events |

All 109 observed fresh probes reported a complete **fresh** vanilla route in the debug receipt. The standard `PROBE_INTERVAL` is 10 ticks, but moving-target drift rejects some committed routes and resets `nextProbeAt=0`, admitting a new genuine search and often replacing the route sooner. This is **direct evidence of frequent live-target path recomputation** under a long, straight run, not merely speculation from the source. These two tagged entities are a sample, not proof of an exact rate for all 64.

The concurrent, non-JFR run measured 380 server ticks/18.085 seconds = **21.012 observed ticks/second**, which can exceed 20 during catch-up and is **not** a guaranteed steady-state TPS. The final 100-tick `/tick query` was **23.1 ms mean, P95 51.4 ms, P99 201.6 ms**; all 64 remained present and on supported Y=77. This was a single, trace-enabled, isolated *flat-world* run, not a matched baseline-vs-new-code benchmark. The user's original integrated-server warning of **114 ticks behind** was not reproduced in this run.

Evidence:
- `build/dense-64-optimized-20261103/run/target-drift-server-console.log`
- `build/dense-64-optimized-20261103/run/target-drift-probe-console.log`
- `build/dense-64-optimized-20261103/run/summary-target-drift-probe.json`
- `build/dense-64-optimized-20261103/run/samples-target-drift-probe.json`

## Interpretation and next engineering gate

The exact code sequence is `CrossedTraversalGoal.tick`: player BlockPos drift at lines 424–459; failed committed-walk retention; invalidation resets `nextProbeAt` at line 489; admission at lines 589–622 forces a true fresh vanilla path by temporarily hiding the active path in `CrossedNaturalPathProbe.probe`. The observed **~7 tick** probe spacing confirms that the 10-tick nominal probe cadence is bypassed in this scenario. It **does not establish** that this recomputation is the dominant cause of wall-clock stutter: the earlier JFR sample had more collision/block-state evidence than vanilla pathfinding samples, and the user has not retested the installed final JAR.

Do not blindly lower AI frequency, stop fresh safety probes or extend a committed route past the moving target without proving live collision validity, immediate sharp-turn reacquisition and terrain/action correctness. A candidate optimization must show substantial reduction in measured *server-thread* P95/P99 MSPT across repeated 16/32/64-one-player trials, while passing the complete GameTest suite (including dynamic door/detour, target reversal and Hunter bridge pacing) before a guarded Prism deployment. No new optimization was installed from this diagnostic.
