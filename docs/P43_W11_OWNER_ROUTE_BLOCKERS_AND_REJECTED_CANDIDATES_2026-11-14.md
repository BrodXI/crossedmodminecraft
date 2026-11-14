# Crossed Nomad W11: b55 acceptance and owner-level physical blocker audit (2026-11-14)

## Exact b55 tests and original 64-actor acceptance
- GitHub run 43512108291: exact `b55a4d4e32ca90cebc1ebda24868b669cce84434`, unfiltered 523/523 required Fabric GameTests passed, Java 21 build green. This predates the added descending BLOCKED diagonal negative test.
- GitHub run 43512113429: exactly the same b55 source; source-lock commit verified; 64 original Named and 480 measured ticks, 30,720 actor-ticks, complete clean shutdown. All actor traces: **0 upper deck, 0 near-10, 0 near-6**. No actor reached upper Y84 (max actor Y=81.25220334). Closest actor/runner distance across the recorded tracks was 22.29157846 blocks. The real Survival runner moved 132.83623078 blocks. **fixture_qualified=true is not pursuit success**.
- Exact peak budget: 4 planner admissions/tick and 32 probe units/tick. Later collision-safe e5cb6b7d92ac0a3997922cae922c93c756d5c5d6 (direct descendant of d636) passed focused 2/2 (run43512947249) and **full 524/524 unfiltered Java21 required GameTests** (run43513339259), including original W11 three Named recovery and real BLOCKED descending lower-corner regression.
- b55 standalone metrics: TPS12.84988, mean MSPT75.176, P95 177.89, P99 349.39, mean heap583.0 MB, peak heap867.2 MB, server-thread allocation16.665 MB/tick, JVM CPU91.85%, 53 GC collections. Old baseline 43349247552 was a separate paired control and not an identical-host same-run b55 comparison; no performance victory can be declared while no actor reaches the player.

## Owner-level first causal blocker, independently reproduced
- Exact original staircase research source 811745f4af81d0a6f2acbba4c4ac37ca0f40d190 is a collision-safe descendant of e5, but still required 20-original-Named crowd **RED 3/20**, real supports9; original 3-Named and BLOCKED negative pass.
- Tagged executor validation (research source a79afac466cfcd8ca0e357cc0aab34e1d8888442, run43561793188) observed true `PILLAR_UP` at tick907 with `reason=obstruction-deadline`, `phase=CENTERING`, claim owned=true, deadline906, regular action/plan deadlines still valid, `physicallyOccupied=true`. Never weaken the hard placement/body occupancy rule.
- New read-only exact occupant diagnostic, branch research/p43-w11-blocker-identities-20261114 source6f57d3d257969bb4175f6b7e3d166ed64b257362, run43563906109, Java21 green, original 3-Named and BLOCKED negative green, 20-crowd RED 3/20 with 9 real supports. Two *first actual* obstruction events:
  - Tick928: live builder claimed index0 and tried a cobblestone base containing THREE distinct original same-target Named bodies; their traversal states were `action=none`, `constructionStarts=0`, fresh `probe=FAILED/USABLE`. They were idle or following routes, **not competing active builders**.
  - Tick996: another claimed builder's base contained one original same-target Named with `action=none`, previous cancellation `terrain-context-invalid`. Still physically occupies the cell.
  - This rejects the conjecture that the main cause is only colliding active builders' claims. The missing behavior is for non-building original followers to vacate exact live claimed construction cells via genuinely physically achievable, supported movement without hijacking unrelated MOVE ownership.

## New isolated owner-level candidates and strict results
None has release qualification. No source assertions were weakened; actor identities, natural Survival movement, no collision/teleport, paid real cobblestone, and 4/32 scheduler remain mandatory.

| Candidate | Exact source / run | Java 21 | Original 20 real upper | Real supports | Decision |
| --- | --- | --- | --- | --- | --- |
| Mixed real-cobble staircase transition permit | ead700e977fca52f0cd4ef2ba3005f532341c7a6 / 43563361876 | Passed | 0/20 | 0 | REJECT. MOVE-only over already-paid cobble cannot help the FIRST blocked placement; no full/64 test. |
| Relinquish uncommitted lower-priority pillar for other claimed builder | 7ee5b705b4aa8b594f17ef6fb876632f5bb726ed / 43563683325 | Passed | 0/20 | 0 | REJECT. Primary blockers in later exact trace are `action=none`, not active builders; no full/64 test. |
| Expand exact claim-only clearance to physically validated cardinal two-cell exits | e6ba33adf231968df3073846f2e1d794722cedd7 / 43564203864 | Passed | 2/20 | 11 | REJECT: below >=5 and below stronger 811 baseline 3/20. Unpaired randomized test instances, no statistical improvement claim. |
| Earlier claim-only 1-cell clearance | fab8446423a81b7eb40fea89c2d5019dc347f56a / 43562307126 | Passed | 1/20 | 9 | REJECT. |
| Earlier speculative planned-route + live-claim clearance | 4ed308711111dabce1a5e06125bf8b925dd798bf / earlier focused RED | Passed | 0/20 | not promoted | REJECT. |

All three new diagnostic/candidate focused GameTests executed the original three-Named physical recovery, strict 20-Named crowd, and descending BLOCKED negative. The strict 20-Named requires **at least 5 distinct original, grounded upper-deck arrivals by tick780** and at least five actually paid supports, while original 3 must physically recover. None of these candidates passed.

## Next owner-level fix and gate
1. Instrument the clearance function on original idle same-target followers for **why** it declines a live claim: unowned/stale active navigation, no clear cardinal exit, other entity occupancy at every candidate, or 45-tick lease hold after physically leaving the base. This is more useful than guessing or relaxing deadlines. Specifically validate the 3 occupied occupants from tick928 are reachable by the existing 1-2-cell clearance logic and inspect whether end-of-corridor entity occupancy or path-owner gate prevents them from moving.
2. Implement one safe claimed-cell local evacuation/coordination policy, bounded in query cost, that preserves real collisions, full dry supported body corridor, source-accurate lease ownership and player identity. Avoid false collision-free checks and any teleport/snap. Review possible queue/route arbitration so cleared actors do not immediately reoccupy paid-stair bases; do not cancel committed jumps/landings.
3. Focused Java21 JUnit and physical original W11 (>=5/20, all 3/3, descending BLOCKED negative). Only if GREEN: run the complete unfiltered 524+ required GameTests. Only when GREEN and clean: source-locked 64x480 with positive upper/near10/near6 and 4/32 checks. Only then matched TPS/MSPT P95/P99, CPU, heap, allocation and GC comparison on equal hosts.
4. Keep last verified safe e5 source and Prism playtest unchanged. This task is not done; these research branches must NOT be merged or installed merely because Java21 compiles. Keep user's local dirty tree, port25565, Prism and world untouched.

Every Actions ID above is a full URL `https://github.com/BrodXI/crossedmodminecraft/actions/runs/<id>`.