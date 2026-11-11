# P43 W11 reusable side-stair qualification (2026-11-11)

**Disposition: experimental only. No production merge or installed JAR.** The
three-actor physical safety regression is solved, but the unchanged 64-Named
W11 and terrace population fixtures are still near zero. A 100% functional
test suite is necessary, not proof of crowd pursuit.

## Exact source and causal physical receipts

- Last fully green preceding source:
  `968bb06978dc7414aa69bafdcdb0f5e2c4287b7e`,
  [42960103453](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42960103453)
  **518/518 required GameTests**, original W11
  [42961098702](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42961098702)
  **144/30,720 near10**, **266 upper-ground actor-ticks from only slot39**.
- Earlier overshoot experiment `b21d0b5`,
  [42963981828](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42963981828),
  proved five southward paid supports, then a sixth NORTH at the fifth landed
  stand. The actor genuinely caught the moving Survival player by that
  shorter upper return. The assertion requiring the sixth specifically SOUTH
  rejected a successful alternate physical construction. Do not force a
  gratuitous sixth southward placement just to pass that test.
- New separate physical autonomous RED source
  `ff77d89bd3bd4c931dd8e07f13f68d10c0f5f990`,
  [42971362574](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42971362574):
  four-cell target-side projection, original live builder and two original
  material-exhausted Named followers, naturally moving Survival player.
  Planner chose private PILLAR_UP instead of an independently reusable climb.
- Broad two-cell overshoot `30b34bc` built six real paid supports and landed
  the builder but stranded both followers. In the independently tightened
  test-only physical RED `bcfe668`,
  [42972251530](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972251530),
  the sixth returning top-out support was actually placed into the headroom
  above the previous fourth stair support. The builder already passed, but
  that construction made the staircase untraversable by original followers.
  This is a true world-collision consequence, not a planner-only failure.
- Narrow `CrossedTerrainPlanner` guard source
  `3800d6d3c8e1b1b5dca865dcaf4f0c68c3b44404` rejected exactly that
  self-blocking paid return where live former cobblestone support was present.
  [42972627492](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972627492)
  **5/5 focused GREEN**, builder grounded on upper t211, zero-material
  followers grounded upper t312/t363, six actual paid supports, Survival
  traveled ~20 blocks physically, no injected movement/teleport.
- `3800d6d` complete suite
  [42972962849](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972962849)
  failed original mandatory `namedSupportedFirstPillarClearsOriginalCrowd`:
  new detour altered a lone builder's first exact PILLAR_UP claim. Keep this
  failure; do not edit the established negative or acceptance threshold.
- Group-demand successor `397b45ce588d17de5ca0829309dd6ebd83587317`
  only explores the extra two-cell side overrun when a real nearby other
  Named pursues the exact same target, or when the actor is continuing from
  its actual cobblestone stair stand. It preserves ordinary solo pillar
  behavior and checks same target identity. No speed, cap, fixture, collision,
  claim, material or authority widening.
  [42973873292](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42973873292)
  **5/5 focused PASS**;
  [42973876321](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42973876321)
  **520/520 complete required Minecraft GameTests PASS**, JUnit PASS.

## Source-locked 64-actor reality

| Exact source/run | Genuine near10 | Upper ground | Hardware/latency scope |
| --- | --- | --- | --- |
| `3800d6d`, [W11 42972966958](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972966958) | **0/30,720** | **0** | Valid fixture, TPS 7.698, mean/P95/P99 MSPT 125.947/281.223/395.196 ms, allocation 15.932 MB/tick |
| `3800d6d`, [bounded terrace 42972970828](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42972970828) | **0/30,720** | **0** | Valid fixture, TPS 8.433, mean/P95/P99 115.543/280.534/393.749 ms, allocation 31.646 MB/tick |
| `397b45c`, [W11 42974671629](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42974671629) | **123/30,720 (0.4004%)** | **230 actor-ticks, only original slot35** | Valid original 480 ticks/64 UUIDs, TPS 11.912, mean/P95/P99 80.885/195.226/258.811 ms, allocation 15.639 MB/tick |

The `397b45c` W11 archive contains extra warmup/retained CSV rows: count
**only the 480 measured tick denominator** from `W11_CLOUD_QUALIFIED`, not
all 496 retained CSV frames. Its `pursuit_success_claim` is false. The apparent
TPS/MSPT difference across runs is **not same-host matched performance**.
The full-green group gate has *not* solved 63 of 64 original Named climbing;
do not promote it as a completed group route solution or claim release.

## Outstanding first-wrong investigation

- In a separate `3800d6d` 64-actor trace, original slot34 physically rose
  through grounded y78,79,80,81,82 but then jumped toward y83 around
  t644-649, translated west to x16.2 and fell instead of gaining a safe
  supported top-out. CSV position alone cannot distinguish Goal steering,
  real collision impulse, action cancellation or recertification.
- Diagnostic-only `eabfd78`,
  [42974618863](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42974618863),
  correctly ran the unchanged W11 scenario, but its historic hard-coded
  tags `V7M34`/`V7M39` never entered the high window: zero trace lines.
  It observed 80/30,720, 152 upper-ground pairs, different actor/timing;
  observer overhead invalidates any performance comparison. It establishes
  **no** first-wrong cause.
- Improved independent source-only diagnostic `e2ba86b`,
  [42975135848](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42975135848),
  traces whichever original tagged actor actually enters high W11. Pending
  at this record's creation. It changes no pursuit physics or fixture but
  must not be used for resource qualification.
- The next production change requires a demonstrated first wrong movement/
  route/authority transition, required physical RED, focused GREEN, full
  JUnit/GameTest, source-locked original W11 and terrace, then matched
  resource evidence. Earlier flat64 84.26% and water64 50.77% remain
  qualified **only for source `98f5269`**, not this experimental source.

**Release gate remains closed.** No install, server touch, cap change,
artificial actor/player movement, weakened test, or false CPU gain claim.
