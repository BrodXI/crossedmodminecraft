# P43 W11: original Named Crew occupied-pillar evidence (2026-11-14)

## Status

**UNRESOLVED. No production promotion or Prism/server deployment authorized or performed.**

- Canonical repository: `BrodXI/crossedmodminecraft`; all modifications were remote research branches, not the dirty local Crossed project.
- Physics-safe production reference source: `e5cb6b7d92ac0a3997922cae922c93c756d5c5d6`; prior [run 43513339259](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43513339259) passed **524/524 required Fabric GameTests**, Java21 JUnit/build.
- Partially successful, not accepted, crowd research baseline: `811745f4af81d0a6f2acbba4c4ac37ca0f40d190`, prior [run 43556420745](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43556420745): **3/20** original Named reached seven-high upper deck by tick780, **9** real cobblestone supports, less than required **5/20**.
- Original 64?480 pursuit on earlier `b55a4d4e32ca90cebc1ebda24868b669cce84434`, [run 43512113429](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43512113429), recorded **0 upper, 0 near10, 0 near6**. Workflow success alone is not gameplay success.

## Exact new self-hosted experiments

Every run below checked out the displayed source exact SHA on Docker runner `crossed-nomad-isolated-docker` through the manual **ops** workflow; no `ubuntu-latest` hosted job was dispatched. Java21 JUnit passed for each run. The strict real-moving-Survival-player 20-Named physical test failed for every candidate, while the other two focused original physical tests passed. No candidate is accepted.

| GitHub run | Exact source | Investigation | Strict upper arrivals / 20 | Real supports | Outcome |
| --- | --- | --- | ---: | ---: | --- |
| [43622947275](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43622947275) | `5c84540158e8e0674ccf2a6a53152664b73009aa` | Passive blocker/clearance gates, starts from earlier trace branch | 1 | 8 | Diagnostic-only, RED |
| [43623327546](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43623327546) | `7309b31c432268484c86226d51a7d96975f70574` | Fractional body-offset escapes, strict swept/endpoint checks | 0 | 7 | Rejected, RED |
| [43623615183](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43623615183) | `df4a1b13868775d648c8fcc82c1e19ae694ebf60` | Passive per-clause exit rejection reasons | 1 | 9 | Diagnostic-only, RED |
| [43623903427](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43623903427) | `1d7201259f737f02051c933108c03ba288038ecf` | Outer-ring clearance activated by real obstruction | 0 | 6 | Rejected, RED |
| [43624767272](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43624767272) | `3f298b035a6c198c7509e8db7a85dfc28215521b` | Bounded radial outward clearance from each real actor cell | 0 | 1 | Rejected, RED |

**Do not interpret run-to-run changes in the counts as a causal speedup/regression:** these are distinct physical GameTest scenes with differing world coordinates/entity UUIDs and are not matched-seed or matched-host A/B evidence. Every candidate independently fails the unchanged strict requirement.

## Proven cause, not a conjecture

The physical builder action uses `PILLAR_UP`. Placement is correctly vetoed when another real entity's AABB occupies the reserved support block. Never remove `pillarPlacementOccupied`, increase obstruction timeouts as a substitute for clearance, turn off entity collisions, fake supports, or teleport.

1. Original blocker identities ([run 43563906109](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43563906109)) included same-player original Named with `action=none`, often `probe=FAILED` or `USABLE`, standing in the exact builder placement cell. Only clearing competing active construction owners is insufficient.
2. New gate trace [43622947275](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43622947275) observed several such blockers **eligible** to yield: `grounded=true`, `pending=false`, `pathGate=false`, `pathDone=true`, no v3/parkour/water/ranged/other movement owner, live exact claim found. They nevertheless returned `P43ClearanceNoExit`.
3. Clause trace [43623615183](https://github.com/BrodXI/crossedmodminecraft/actions/runs/43623615183) showed **45** `final-check` exit certificate events, predominantly `block=false entity=true` because an adjacent real entity occupied the intended endpoint; some `block=true entity=false` from real solid geometry. **Four** other `unsupported` floor events appeared. Full-block support checks may be unnecessarily strict on noncubic but supported terrain, but this specific crowded fixture is dominated by real entity endpoint saturation.
4. The current `CrossedTerrainCoordinator.findPillarClearance` correctly finds an indexed live exact claim in these traces. Changing the claim lookup alone cannot create physical free space.

## Next minimally sound algorithm: vacancy-chain coordination

Do **not** promote any experimental local steering candidate listed above. Implement and test a **bounded staged, owner-certified vacancy chain**, rather than issuing generic movement orders to every same-target mob near the claim:

1. Start only after an already initialized `PILLAR_UP` owner has actually detected a placement obstruction. Verify same world, live target object/token, exact block, claim sequence, TTL, modification policy and actor state. Confirm the inner actor's real body intersects the placement cube.
2. Find one **specific, initially physically blocked** cardinal inner exit. Identify the other original Named occupant whose real AABB blocks its destination, only if that outer actor is grounded and idle, same target, with no committed construction, parkour, water or other movement task. Non-Named, wrong-target and active-action entities are hard obstacles.
3. Search a small same-height loaded-world graph outward (e.g. max three or four cardinal edges) until a **truly empty** physically certified staging cell exists. Require real support across the actual swept footprint, world-border/build-limit approval, no hazards or fluids, vanilla block collision safety, and no entity overlap at the next destination. Do not cheat through occupied cells.
4. Record a short-lived coordinator reservation keyed by `(owner UUID, exact claim sequence, obstructing actor UUID, source cell, destination cell)`. Reserve staging destinations so unrelated movers cannot select the same empty spot. Execute **in reverse vacancy order**: outer occupant moves normally to empty stand, then after its AABB physically clears, the next occupant may take that newly vacant space, and eventually the inner blocker vacates the claimed base. Each bystander's own `CrossedTraversalGoal` remains its only MOVE owner.
5. Recheck exact claim/target/action, moving actor state, loaded geometry, swept collision, endpoint occupancy and reservation every tick. Cancel/replan on drift. Bound route radius, attempts, destination leases, memory, retries and per-tick CPU. Do not weaken global **4 planner admissions/tick** or **32 terrain probe units/tick**.
6. Fix the latent 45-tick local clearance lease issue: `CrossedTraversalGoal.tickPillarClearance` currently can return false after timeout without clearing a still-live cached clearance; replace with bounded invalidation/progress-aware lease handling. This was not the primary blocker in the traces.

## Required RED-to-GREEN gates

- First add a **new required physical GameTest** with 3?4 actual same-target Named positioned in a one-cell claimed-pillar queue and one real empty exit at the far end, proving outer-to-inner serial vacancy, physical placement, no entity overlap, real collision and gravity. Add negatives: wrong-target/non-Named/active-action blockers, sealed walls, fluids, unsupported/unloaded cells, expired/changed claim, and no vacant outer cell.
- Preserve original `NamedCrewW11LowerRingRecoveryGameTests` assertions: 3-Named physical lower-ring recovery, descending BLOCKED diagonal collision negative, and original strict 20-Named moving Survival player **>=5 distinct grounded upper arrivals by tick780** with >=5 real paid supports. No fixture downgrades.
- Only after focused physical green: unfiltered full Fabric GameTests (prior safe source had 524 required), Java21 JUnit and build on exact source SHA.
- Only after full green: original source-locked 64 Named ? 480 ticks requiring genuine upper/near10/near6 behavior. Then matched same-host TPS, MSPT P95/P99, CPU, RAM/heap, allocation and GC comparison. The first time a physically green result is seen, rerun for robustness before promotion; these scenes have stochastic initialization.
- The manual self-hosted runner workflow resides on `ops/crossed-self-hosted-runner-20261114` and accepts `-f source_sha=<lowercase40> -f w11_focus=true`. Leave focus flag absent for full unfiltered tests. Do not dispatch older `ubuntu-latest` workflows while hosted quota is exhausted.

## Preservation

Runner remains self-hosted and no hosted-minutes budget is required for focused validation; source is always the canonical remote GitHub repository. Preserve the known-good playtest JAR, dirty local project, active worlds, Prism, real Minecraft instances and production port **25565**. All five new research branches are unmerged and should remain uninstalled.
