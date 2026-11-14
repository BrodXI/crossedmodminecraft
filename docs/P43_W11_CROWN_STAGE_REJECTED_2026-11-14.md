# P43 W11 Crown Stage: Rejected, 2026-11-14

## Requirements
The Named Crew must reach the real moving Survival player by fast physically valid paths. Preserve CrossedTraversalGoal as sole MOVE owner, the hard 4 planner/32 probe units per tick, independently revalidated real gravity, collision, supported building, occupied-player safety, and unaltered required Minecraft tests. Protect live server 25565 and frozen Prism playtest.

## Rationale and source
Branch research/p43-w11-crown-stage-20261114 descends from physics-safe e5cb6b7 through 811745f4. The W11 64-runner actor frequently arrives at stale lower terminal (33,77,-16) seven blocks below the player. The candidate projects a local upper wall crown only after independently confirmed failed natural probes, grounded live target and solid loaded support. The projection itself never grants MOVE; CrossedTerrainPlanner must certify complete paid physical climb and crown, and usual mutation/lease rules remain mandatory.
- 4da1389a5f30ff6990ad2391e06a2a6b6f858796: added staged crown and two positive/negative JUnit geometry tests.
- 81c6c2dab5e05452ca30a703c4a938b1db2ad86f: retained existing paid front-wall stair precedence and yielded to active same-target route BEFORE spending a new crown planner admission.

## Source-exact results
| Code | Actions run | Evidence |
| --- | --- | --- |
| Control 811745f | 43556420745 | Strict physical 20-original-Named: 3/20 upper, 9 real supports. Original three-Named and descending BLOCKED physical safety passed. Already RED (need >=5). |
| 4da1389 | 43560209621 | Java21 test and remapJar PASS. |
| 4da1389 | 43560436072 | Strict 20: 1/20 upper, 13 real supports. Three-Named: 2/3 upper. Descending BLOCKED negative PASS. Two required physical FAIL. |
| 81c6c2d | 43560749838 | Java21 JUnit PASS; strict 20: 1/20 upper, 7 real supports. Three-Named: 2/3 upper. Descending BLOCKED negative PASS. Two required physical FAIL. |

Both source-exact GameTests were focused on the original physical lower-ring class without weakened tests. The experimental implementation REGRESSED the required 20 test and previously green three-Named test. No full GameTests, 64x480 original W11, or paired performance run was justified for these candidates. No branch was merged and no JAR deployed.

## Diagnostic findings
- In run43560436072, one lower follower with 86 player probes had placed one actual pillar support and stood on it, yet never finished climbing. Several actors briefly reached the correct high Y but remained at z3 outside the required real deck (z>=4). More placed blocks therefore did not prove real upper pursuit.
- In run43560749838, lower actors report terrain-context-invalid cancellations, including one pending PILLAR_UP, and some continue recording around 100 failed or usable probes without achieving upper success. This code calls terrainContextValid, which compares a broad neighborhood snapshot. That is a hypothesis for over-invalidation, NOT a proven safe reason to relax it.
- The new stage does not retain a revalidated multi-action physical ascent reliably after each single exact mutation. Completing the first paid support often resets probe escalation while the moving target and incomplete vanilla path pull actors off the safe constructed route.
- Additional construction may compete with real same-target builders. Both results explicitly reject this research for promotion.

## Required next physical fix
First isolate the actual reason for pending action cancellation and post-pillar continuation loss in the existing strict test, including the precise changed world cell or lease/expiry check. Build a source-locked diagnostic witness, not an assertion workaround. Retain only independently real, paid supported climb steps and recertify each later physical action with loaded terrain, hard body/entity clearance and exact lease ownership. Prevent another crew actor from occupying required construction space without assuming every entity can move. Prove real same-height movement from the last outside-wall pillar to the fully supported upper crown instead of counting equal Y as success. Preserve safe complete vanilla route ETA precedence over terrain and never classify incomplete lower flanks as arrival.

Only after strict 20 >=5 and original three-Named recovery plus descending BLOCKED pass: run full unfiltered required GameTests, original source-locked 64x480 W11 with positive near10/near6 upper-ground arrivals and 4/32 budgets, and matched control/candidate TPS/MSPT P95/P99, heap/allocation, CPU/GC and fairness if and only if chase success improves.

## Safety and deployment
No release. Frozen known-good Prism source e5cb6b7 remains untouched, previously validated 524/524 required GameTests and installed SHA256 2991607F6EA833B9715EB23E5E81504A1D3E284C88D0CD7D224A7809671B0CFA. No local mod source, Prism, live server 25565, or world changes occurred in this research.