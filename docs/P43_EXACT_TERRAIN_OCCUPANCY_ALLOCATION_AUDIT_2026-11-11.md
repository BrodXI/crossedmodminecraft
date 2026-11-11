# Exact terrain occupancy allocation audit (read-only production)

Source baseline: `98f52698249b4d50cf0a885f0fd6702ca7edd015`. All measurements below are from the existing locked, real 64-Named/480-tick terrace campaign. No production changes or deployment are included here.

## Physical and allocation receipts

- GitHub physical diagnostic [42968884407](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42968884407), test-only observer SHA `64064ec91ef712e2180751adb4862ccd17848759`; original production source is `98f5269`, fixture SHA256 `4f0b5d611c414bf00ac642ebfbeac24f62c6e4218c7ece9ce82a7b36e7efa5a2`. Qualified 480 measured frames, 64 original UUIDs, actual moving Survival runner, 4-planner/32-probe caps and clean shutdown.
- Measured JFR SHA256 `830262ff1bf91fbefff959e00e71bd353f4b52ce87aedbec22581bc2b9b6e2cb`. Offline JDK 21 `jdk.jfr.consumer.RecordingFile` analysis filtered `jdk.ObjectAllocationSample` events to the actual server-thread tick window, epoch milliseconds 1794376676811 through 1794376740079. 13,424 server-thread samples weighed 15,148.410 MB, of which 6,638 samples / 8,018.293 weighted MB had `CrossedTerrainPlanner.findExactMutationPlan` in the stack. Weighted samples are estimates, not exact byte totals or exclusive method costs.
- Within those stacks, `CrossedTerrainPlanner$WorldTerrainView$$Lambda` associated with `WorldTerrainView.occupied(BlockPos)` accounted for **364 samples / 492.203 weighted MB**. A separate `blockOccupied` lambda accounted for 80 samples / 152.908 weighted MB and is explicitly outside this narrow recommendation.
- Independent `ThreadMXBean` site timings in the physical trial report `TERRAIN_EXACT` 277 calls, 0 plans, 4,146,657,944 allocated bytes / 9.471684300 s; `TERRAIN_BREAK` 277 calls, 0 plans, 5,065,062,536 bytes / 11.713302889 s. The weighted occupied-lambda sample corresponds arithmetically to ~0.888 MB per combined EXACT/BREAK call, or 1.025 MB per measured tick, only as an *opportunity estimate*. It is not a measured saving.

## Specific mod-owned allocation

`src/main/java/com/branrod/crossednomad/entity/ai/CrossedTerrainPlanner.java`, `WorldTerrainView.occupied`, original lines 5729–5732:

```java
@Override
public boolean occupied(BlockPos feetPos) {
    return this.occupancyCache.computeIfAbsent(feetPos.asLong(), ignored -> computeOccupied(feetPos));
}
```

This builds a capturing callback while consulting a **per-search** `Long2ObjectOpenHashMap<Boolean>`. The existing `WorldTerrainView.cell` and `WorldTerrainView.bodyClear` already use manual `get` / compute / `put`. A similarly scoped manual `get` with a **nonnull** Boolean check, computing `computeOccupied(feetPos)` once only on a miss, then `put(key, Boolean.valueOf(result))`, would preserve cached `false` and the original entity-collision decision and order. It neither shares stale state across calls nor changes world mutation, planner caps, geometry checks, permissions or route ranking. It should remain a proposal until behavior and allocation validation; a tiny source diff does not prove the JVM will realize all sampled savings.

## Rejected alternatives and validation boundary

- Native coordinate scratch `315844c` reduced measured allocation 17.446 to 12.892 MB/tick in its W11 comparison, yet worsened mean MSPT 71.104 to 91.236 ms, P95 192.191 to 248.922 ms and did not cleanly shut down. Do not promote it or reinterpret these as performance gains.
- Packed parkour candidate `d1192c1` achieved verified ordered-route equivalence but failed same-host BA reproduction: allocation increased 13.874 to 15.817 MB/tick, TPS fell 8.238 to 8.071 and P95 rose 295.334 to 353.720 ms. It remains separate and rejected for release.
- Later fingerprint [42970087383](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42970087383) saw 336 EXACT and 336 BREAK calls after genuine fresh FAILED probes, **zero** full repeated target-foot/course fingerprints. No negative cadence, failed-plan cache or deferred fresh-search behavior is warranted.

The isolated JUnit guard `exactConstructionAndBreakingRetainOrderedActionsAcrossFreshChangedTerrain` checks original route/action ordering for construction and breaking and invalidates those plans when a support is filled, a sill becomes unbreakable or the aperture opens. It is a baseline equivalence regression guard, **not** a test that currently fails on the original production behavior. Future implementation would still require a live test of `WorldTerrainView` occupancy with physical entities/changed collision, candidate cloud JUnit and full GameTests, and matched 64-Named AB/BA plus real chase equivalence before promotion. None has been attempted by this read-only allocation audit.
