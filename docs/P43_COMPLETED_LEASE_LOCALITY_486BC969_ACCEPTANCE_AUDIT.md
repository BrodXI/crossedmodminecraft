# P43 completed-lease locality: source-locked validation

## Source and regression

- Exact requested production commit: `486bc9693f221eab38b2f64f536acc60f858f5ff`.
- Java 21 JUnit + remapJar: [run 43510547141](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43510547141), **success**, compiled/remapped, source-exact artifact `crossed-build-112`; `CrossedTerrainCoordinatorIndexTest` XML has **37 tests, zero failures/errors/skips**.
- Commit `486bc969` changed only `CrossedTerrainCoordinator.java`: completed routes use `MIN_ROUTE_CORRIDOR_RADIUS` rather than the wide live builder radius for their retained footprint; `conflictCorridorRadius` keeps the full `max(routeRadius,candidateRadius)` for an *active* route.
- Subsequent branch commit `b55a4d4e32ca90cebc1ebda24868b669cce84434` changed **only** `CrossedTerrainCoordinatorIndexTest.java`: stronger boundary assertions, **identical production code**. Java21 JUnit/remapJar [run 43511809590](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43511809590) green.
- Explicit positive/negative coverage in the completed lease test: a follower at 4 or 6 blocks yields to the completed physically paid support; a follower at 7 or 16 blocks may independently plan; acquiring a competing near-support PILLAR_UP lease is denied, while remote PILLAR_UP can acquire after its independent fresh failed probe; owner remains bound to correct committed action. Active `PILLAR_UP` still blocks the same remote 16-block competing approach, preventing a second builder from overlapping. Independently certified side route may proceed, but an entering corridor or missing route proof must yield. The wider IndexTest suite tests retention, generation, exact ownership and route cleanup.

## Original complete required GameTests

- [Run 43512108291](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43512108291), exact `b55a4d4`, **523/523 unfiltered required Fabric GameTests passed** on Java21. This is production-identical to `486bc969`, with stricter IndexTest assertions. Do not duplicate this full CI merely because the branch head changed test code.

## Original moving Survival W11 64 Named x480 ticks

- [Run 43512113429](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43512113429), source `b55a4d4` (production identical to `486bc969`), artifact `crossed-64-w11-182` ID `14078398818`. Source tree SHA-256 `0d44866c587b59cd7333819517b37d1476a3c5ff365b049993ef042858a84a7c`; exact W11 fixture SHA-256 `afe2e45676f8e57f1162439219ceb7dd56dcc68d052e99872ec8e82ddf4df5bc`.
- `fixture_qualified=true`, `pursuit_success_claim=false`. Original **64/64 Named** individual near10/near6 ticks **zero**. Over 480 measured ticks = **30,720 actor-tick samples**, **0 within-10, 0 within-6, 0 grounded upper**. Original moving Survival runner traveled **132.8362 blocks** and remained physically grounded for **479/480 ticks**. No teleport or artificial chase success.
- Tick budget peaks: **4** planner and **32** probe; max inspected ticket age 95 ticks, admitted age 85; 2,735 total actor requests, 1,489 admissions, 1,246 denied. All 64 original actors made at least one planner admission, so observed failure is **not merely absolute queue starvation**.
- Resource observations: TPS **12.8499**; mean MSPT **75.1756 ms**, P95 **177.8900 ms**, P99 **349.3865 ms**; mean heap **583,010,588 B**, peak heap **867,172,352 B**; mean server-thread allocation/tick **16,664,529 B**; mean JVM CPU load fraction **0.91851**, 53 garbage collections / 855 ms GC. This was an *unpaired* Actions run; do not compare performance numerically to another runner as proof of gains.
- Shutdown qualified, `shutdown-drain.json.complete=true`, minimum 100 post-run drain ticks, actual 874..984, `w11-closed.ack` present, no live server involved.
- Since gameplay remains 0 upper/near10/near6, **do not launch matched A/B 59614de vs 486bc969** on the pretext of faster chase. User explicitly conditions pair on improvement.

## Subsequent safety regression: downward BLOCKED diagonal

**Do not promote or deploy bare `486bc969`.** It predates the necessary descending diagonal real-body safety fix in `CrossedNavigationHelper.isPhysicallyClearDryEdge`. Later source `e5cb6b7d92ac0a3997922cae922c93c756d5c5d6` adds loaded-world checks of both lower orthogonal collision columns for a downhill diagonal, including fluids/hazards, while preserving the physically safe empty-diagonal positive case. Its new required GameTest `blockedDescendingDiagonalCannotCertifySolidLowerCorners` uses genuine BLOCKED path nodes with individually supported dry endpoints and solid lower corners. The source-exact full unfiltered [run 43513339259](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43513339259) passed **524/524**, including this negative. The known installed safe Prism playtest is e5; **never overwrite Prism, worlds or server 25565 as part of this audit**.

## Disposition

**Lease-locality unit correctness green, headless world/GameTest correctness green, real crowded cliff pursuit RED. No candidate promotion.** The remaining root chase failure is repeatedly selecting incomplete far lower-frontier paths instead of a certified and reusable direct upper ascent with safe crowd construction/clearing. Newer 20-Named moving Survival seven-high required fixture under research still obtained only **3/20 upper against 5 required** in [run 43557722531](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43557722531); a newer unpaired original 64x480 stress also remained 0 upper/near10 in [run 43558030219](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43558030219). Further owner-level physical coordination, no test weakening, and full cross-terrain TPS/heap regression acceptance are still necessary.
