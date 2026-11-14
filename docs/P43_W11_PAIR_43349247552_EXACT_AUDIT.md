# Exact W11 matched-pair audit: Actions 43349247552

This is a source-locked, same-host **one-pair** original 64 Named moving-Survival-runner W11 comparison. The GitHub Actions conclusion **success** means the harness/fixture qualified, **not** that pursuit succeeded.

## Source provenance

- Workflow: https://github.com/BrodXI/crossedmodminecraft/actions/runs/43349247552
- Artifact: crossed-w11-pair-180 (ID 14002957505), pair-summary.json, both arms' source-lock.json, w11-verdict.json, w11-measured-verdict.json, w11-actors.csv, w11-ticks.csv, JFR, shutdown-drain.json.
- Control commit: `4468e922af0bec14d8fb6ff21124b39f8063ca77`; source tree `fc671b446304eb48dc3c4b1614578fdfe6692c6b00746b6c02f4c1d11e26a940`.
- Candidate commit: `76a70c6978e5f2c2bad35b91e12dc2966645b9d2`; source tree `dd80a5e95be2efcf55b8d04a78912ef8072a3a66591beba30d6f135f6a394dd4`.
- Same fixture SHA-256: `afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc`, order AB; `pair_qualified=true` and each `fixture_qualified=true`. 480 measured ticks, 64 original AI Named identities, 30,720 actor-tick samples in both arms. Runner traveled 132.882 vs 132.836 blocks, grounded 480/480 vs 479/480.

## Exact gameplay and performance

| Metric | Control | Candidate | Candidate minus control |
| --- | ---: | ---: | ---: |
| Within 10 blocks, actor-ticks | 0 / 30,720 | 0 / 30,720 | 0 |
| Within 6 blocks, actor-ticks | 0 / 30,720 | 0 / 30,720 | 0 |
| Upper grounded actor-ticks | 0 | 0 | 0 |
| Actors with any within-10 tick | 0 / 64 | 0 / 64 | 0 |
| Actors with any within-6 tick | 0 / 64 | 0 / 64 | 0 |
| TPS | 12.24360 | 11.82514 | -0.41846 (-3.42%) |
| Mean MSPT | 78.8556 ms | 81.5849 ms | +2.7293 ms |
| Median MSPT | 59.8167 ms | 65.0098 ms | +5.1931 ms |
| P95 MSPT | 197.8028 ms | 195.3724 ms | -2.4304 ms |
| P99 MSPT | 315.7039 ms | 273.5353 ms | -42.1686 ms |
| Mean JVM heap | 590,000,062 B | 516,170,350 B | -73,829,712 B |
| Peak JVM heap | 990,735,872 B | 672,137,216 B | -318,598,656 B |
| Mean server-thread allocations/tick | 17,196,359 B | 18,914,546 B | +1,718,187 B (+10.0%) |
| JVM CPU fraction | 0.920194 | 0.923354 | +0.003160 |
| Machine CPU fraction | 0.949952 | 0.956717 | +0.006765 |
| GC collections | 56 | 75 | +19 |
| GC milliseconds | 952 | 1214 | +262 |
| Peak planner admissions/tick | 4 | 4 | both within bound |
| Peak probe units/tick | 32 | 32 | both within bound |
| Maximum inspected ticket age | 62 ticks | 99 ticks | +37 |
| Maximum admitted ticket age | 60 ticks | 75 ticks | +15 |
| Total planner requests (actor identity census) | 2,248 | 2,313 | +65 |
| Total planner admissions | 1,328 | 1,294 | -34 |
| Total planner denials | 920 | 1,019 | +99 |

Per-actor source-locked measured verdict lists exactly 64 actors on each side; every single actor had zero near6/near10 ticks, with no first-arrival tick. The runner stayed physically grounded essentially throughout. The output directory contains real individual source locks and source-lock-identical fixture. Both arms exited with code 0 and completed the requested 100+ tick post-fixture shutdown drain (control 816..918, candidate 851..963), with closed acknowledgments.

**Qualification:** physical fixture and shutdown yes; pursuit-success claim false. Candidate is not faster on average (lower TPS and higher mean MSPT), though P99 improved and peak heap fell. Allocation and GC worsened. These are outcomes of a **single** AB paired run, not an estimate of repeatable performance.

## Reconciliation and next acceptance gate

- Original full unfiltered Java21 required Fabric GameTests: https://github.com/BrodXI/crossedmodminecraft/actions/runs/43348925619, exact `76a70c6`, **523/523 passed**.
- Later independently certified safety source `e5cb6b7`: https://github.com/BrodXI/crossedmodminecraft/actions/runs/43513339259, **524/524 passed**, including descending BLOCKED diagonal body-collision negative GameTest. This source is the already-installed Prism playtest; **do not touch it or server 25565**.
- Crowd stress still open. Original six-actor tag-only diagnostic https://github.com/BrodXI/crossedmodminecraft/actions/runs/43514076861 found 831/880 incomplete fresh paths to the same far lower endpoint (33,77,-16); other original crew reserves exact pillars but gets crowded. Last physically strict 20-Named moving Survival seven-high required RED `811745f`, https://github.com/BrodXI/crossedmodminecraft/actions/runs/43556420745, **3/20** upper by tick780 against required 5; not promoted.
- Research frontier oscillation branch adds exact unit RED/negative for repeatedly moving around the same lower endpoint while physically not rising. Do not weaken any required test to claim 100%. Continue full required Fabric GameTests, 20-Named crowd, source-locked original 64x480, then same-host matched TPS/MSPT/CPU/heap/allocation once gameplay actually improves. Natural mountain/dark/birch/steep and water64/open-bank are distinct fixtures; never generalize another source's result to this candidate.
- User's updated priority: **shortest/quickest physically valid route with a straight line preferred when certified**; compare ETA of complete direct sprint/jump/climb/breach/build versus complete safe walk, while rejecting endless incomplete lower flanks and retaining all real-world physics and 4/32 limits.


## Follow-up source-locked screening and decision

The later research-only \`CrossedExhaustedFrontierWatch\` regression investigated original W11 actors circling the same unreachable lower endpoint. An added JUnit test reproduced an existing behavior failure as the only RED among 670 tests in run 43557290943. A minimal code change stopped discarding continuous physical no-ascent evidence solely because the actor moved more than four blocks around the same certified endpoint. It preserved the same exact endpoint, 80-tick span, live player identity, real ground observations, proximity, height and independently fresh FAILED-probe requirements; it **did not authorize any terrain action**. Correctly timed one-shot negative/positive tests and Java21 remapJar passed in run 43557568873 on code SHA \`707cd4eae493d14065d5365f856bb97a69bde82e\`.

However, the physically strict required 20-original-Named moving Survival player seven-high test **remained RED 3/20 upper** against five required in focused run 43557722531, HEAD \`70950b359c8338b2ff3630cf784ba651fa0a2b1e\`. Both original W11 safety tests passed.

The original untagged, unmodified real 64-Named x480-tick W11 screened on the same research HEAD in run https://github.com/BrodXI/crossedmodminecraft/actions/runs/43558030219 (artifact crossed-64-w11-186, ID 14099126105) was **fixture qualified, source locked and cleanly shut down**, but **pursuit failed again**: 0/30,720 near10, 0 near6 and 0 grounded upper. All 64 identities individually recorded zero close-pursuit ticks. Runner traveled 132.836 blocks, grounded 479/480. Planner peak 4, probe peak 32, 100+ tick drain completed with closed ack. Source lock HEAD \`70950b3\`, active source tree SHA-256 \`d254a792359f775efe221adb67f2b2b6811d4662a09815f9c6ab0e943ac66a3b\`, fixture SHA \`afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc\`.

The **unpaired** screening run also measured 6.8054 TPS, mean 142.183 MSPT, P95 335.343 MSPT, P99 477.741 MSPT, mean heap 544,004,471 B, peak heap 919,848,776 B, mean server-thread allocation 32,595,751 B per tick, JVM CPU fraction 0.9481, 108 collections / 1,985 ms GC, planner peak 4 and probe peak 32. Different GitHub Actions host/time means **these metrics are not controlled A/B evidence of a performance regression** against the 43349247552 pair. The chase acceptance is zero regardless; do **not** launch an expensive matched W11 pair for an unqualified candidate.

**Decision: REJECT FOR PROMOTION.** Keep this watch change and failed strict physical test isolated on the research branch. Do not merge into safe source \`e5cb6b7\`, alter the working Prism playtest, touch server 25565, or weaken the required 20-original-Named test. The root issue is selecting/continuing a *verified, physically reusable, direct ascent* (including crowd-cleared builder/support lanes) against a distant moving target instead of endlessly reissuing incomplete lower flanks. A new independently certified local crown waypoint may be needed when the actual runner is outside the bounded terrain planner horizon; this requires strict body-clearance, loaded-world, support, moving-target and full continuation checks and must not fabricate MOVE/goal success. Obtain >0 upper/near10 in original W11 and >=5 distinct original upper in strict 20-Named first; only then run full unfiltered required GameTests, matched same-host 64x480 TPS/RAM, natural forest/mountain and water64/open-bank acceptance.
