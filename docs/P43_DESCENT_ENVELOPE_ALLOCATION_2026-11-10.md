# P43 descent-envelope allocation experiment (isolated; not promoted)

Base `ac20d134ca970abe58dc58c9cfe24f925cfc8527`, candidate
`f910b93b76d9163f4db5df9e81d3ea62539b0505`, worker branch
`worker/p43-planner-envelope-20261110`. Production tree digests respectively
`6973ceaf7aa76e6a1a90ba8b788477eaedb83216a94cb71a56b0bc535842c63d` and
`fea72654a4f895854469dfc4cdc7cbd3555a02186c9dfb93ca6f8b04e5abf210` (266 files each).
No Goal, coordinator, native probe, route view, overlay representation, full-cube
collision shortcut, or existing capturing callback optimization changed.

Historical exact-source W11 run 42923293026, streaming JFR audit 42927268975:
37,030 total allocation samples, 11,257 execution samples across recording;
server-thread sampled allocation weight 17,833,814,216 bytes, planner stack
weight 2,782,930,480 bytes; 587 planner execution samples. Two descent sweep
BlockPos creation sites 134,587,880 and 27,396,400 bytes. Coordinate-first cache
reads in the candidate preserve virtual overlay precedence, all cell checks before
occupancy checks, short-circuit order, and original miss queries. Generic views
retain immutable positions; world-backed views only materialize positions on
misses. No cache lifetime, scope or planning limits changed.

Exact full 42927674677 artifact 13815605927: 663/663 JUnit in 65 XML suites,
no failures/errors/skips; 497/497 required GameTests, BUILD SUCCESSFUL. New
3000-case JUnit oracle compares decisions and query traces, real-world required
GameTest compares cold and warm coordinate/object reads and fresh-view invalidation.

Matched W11 control 42927702785 artifact 13814159646; candidate 42927678168
artifact 13814572646. Both fixture-qualified, 480 ticks, 30,720 actor records,
same 64 identities, same runner travel 132.83623078324405, near10=0/upper=0,
planner/probe peaks 4/32. Same actual fixture SHA256
`90e0191da32329c4d329cb6127e258d6cd42439272cf362233173836dd5c291a`, same
instrumentation and callsites. Control/candidate server JFR SHA256 respectively
`356b108f91228549b1d96405e123c13e774b113af470ad27ca416909b862330f` /
`6dff075a3b530159ee9942332c4c8b56b8c1ed5f0bbf9b0b0767fd9a7bad8ac4`.

| Metric | Control | Candidate |
|---|---:|---:|
| TPS | 10.1584 | 10.5796 |
| mean MSPT | 94.9648 | 91.3221 |
| median MSPT | 67.5460 | 70.2613 |
| P95 MSPT | 262.0238 | 223.7397 |
| P99 MSPT | 460.8823 | 360.7348 |
| allocated bytes/tick | 29,590,934.7 | 29,426,495.8 |
| mean heap bytes | 562,200,644 | 572,402,945 |
| peak heap bytes | 883,949,568 | 848,822,272 |
| mean JVM CPU | 94.3492% | 95.2184% |
| GC count/ms | 78/1497 | 76/1237 |

Streaming JFR stack audits 42928142538 (control), 42928099642 (candidate):
all allocation samples with an envelope frame 96,798,192 -> 1,047,384
weighted bytes. Control BlockPos 63,281,288 and occupancy callback 33,516,904;
candidate Cell 1,047,384 and no sampled BlockPos/callback. This is recording-wide
weighted allocation sampling, not exact allocated bytes or matched invocation
counts. The existing callback itself is unchanged: warm coordinate occupancy
reads avoid entering the legacy object-based cache method.

**Verdict:** exact local allocation-site reduction supported, full tests pass,
but not a robust whole-server gain: only 0.56% less allocated per tick, mean
heap +1.81%, median latency and CPU worsen, and pursuit unchanged. Single pair
cannot establish repeatability. Keep isolated; no merge, release or deployment.
All Java/JFR/Minecraft execution ran on GitHub-hosted runners; no local heavy tests.
