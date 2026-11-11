# Terrace64 exact planner-site and request-fingerprint audit

**Decision:** no negative-cache or shared retry-cadence production patch. The
measured failed planner searches are expensive, but their required live
inputs changed; identical repeated calculations were **not demonstrated**.

## Exact source, tests, and fixture

- Canonical **production** `src` is unchanged from
  `98f52698249b4d50cf0a885f0fd6702ca7edd015` throughout both isolated
  test-only instrumentation branches, no JAR installed.
- Per-site allocation/timing instrumentation `64064ec`, cloud build/JUnit
  [42968700814](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42968700814):
  **664/664 JUnit + remapJar passed**. Physical site run
  [42968884407](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42968884407):
  original 64 actors, actual moving Survival player, exactly 480 original
  measured ticks and original wall, 4 planner / 32 probe caps unchanged,
  `0/30,720 near10`, 0 upper.
- Request-fingerprint successor branch
  `worker/p43-terrain-fingerprint-worker2-20261111`, exact `28bd0d5b89e7c70a26e47d8ee944b9620d964bb1`.
  Focused cloud Java/JUnit
  [42969857973](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42969857973)
  **PASS**; sole physical source-locked original terrace
  [42970087383](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42970087383)
  **SUCCESS**, all 480 ticks/64 UUIDs/actor identity/one real runner reversal,
  30,720 actor-ticks, 0 near10 and no upper, clean shutdown; fixture lock
  `4f0b5d61...`, all original SHA checks retained. Artifact
  `crossed-64-terrace64-fingerprint-150`, ID `13833252371`, ZIP digest
  `sha256:5f3953bc58cae9c4e9983dc14de5ccbbdcd4fe0ceaa3d4538cb1cbacf59460f9`,
  request CSV SHA256 `1880b627cefdeeca1bfb704305b16bf2ac58dd01937e3900c65ff834a1c5d9c3`.
- Instrumentation adds read-only counters and bounded 1,920-record CSV to
  the GitHub-hosted fixture; **the diagnostic's own TPS/allocation cannot
  serve as an uninstrumented A/B improvement**.

## Actual per-admission costs

| Planner site | Calls | Actual plans | Mean time | Mean allocation |
| --- | ---: | ---: | ---: | ---: |
| `FRONT_WALL` | 111 | 2 | 1.051 ms | 0.052 MB |
| `TERRAIN_EXACT` | 336 | 0 | 36.220 ms | 15.376 MB |
| `TERRAIN_BREAK` | 336 | 0 | 42.981 ms | 18.680 MB |

The prior independently source-locked site run had 277/277 EXACT and BREAK
zero-plan calls, jointly costing 21.185s and **9.212GB allocated**, 61.4%
of 15.013GB measured instrumented server-thread allocation. However, this
is attribution to failed searches, not proof that a search could have been
omitted safely.

## Why a simple retry cache would be incorrect

All **672** EXACT/BREAK calls in the fingerprint fixture followed an
independently admitted **fresh `FAILED` natural probe**. All 336 paired
EXACT/BREAK calls within the same tick share their actual actor and target,
but deliberately differ in their break permissions.

Among 321 consecutive same-actor EXACT request comparisons:

| Same input component | Pairs |
| --- | ---: |
| Actor stand | 315 |
| Player course | 313 |
| Target UUID, material, previous failed set and target revision | 321 |
| Loaded-section hash | 293 |
| Terrain/world revision | 47 |
| Nearby-entity occupancy hash | 6 |
| **Exact target foot cell** | **0** |
| **Complete request fingerprint** | **0** |

Across all 336 EXACT requests, there were **zero** repeats of the combined
`(actor, stand, target UUID, target foot cell, player course)` fingerprint
and zero complete identical fingerprints. Ninety-four repeats of the actor,
stand, UUID and target foot cell appeared only when the player's travel
**course changed** after reversal. The target revision remained at `1`
while the player physically moved, so target revision alone cannot
distinguish valid fresh inputs. Terrain-block revision also does not encode
moving Named entity occupancy; newly vacated or occupied supports can
change legal route authority with no block change.

The correct performance direction is to reduce **per-search allocation** or
route-search work without changing actual admission, permissions, geometry,
target course or search limits, and prove ordered-action/path equivalence
plus physical safety and matched AB/BA performance. `CrossedTerrainPlanner`
temporary search structures are being audited, but no improvement is yet
qualified. The old shared-wait cadence optimization and native scratch were
rejected independently; do not reintroduce them.

**No production code was changed by this experiment; no deployment.**
