# Carpet physical parkour: collision A/B and sprint reach, 2026-11-05

## Goal and setup

Follow-up to the user's request for further testing after `docs/PARKOUR_CARPET_ACCEPTANCE_2026-11-05.md` found that some crowded Named Crossed fell short of a canopy gap. **Testing and diagnosis only**, with no gameplay code modification or new deployment.

- Fresh disposable **Minecraft 1.21.1 Fabric server**, Fabric Carpet **1.4.147** and Mobius Automata; no additional mods needed. Root: `build/carpet-parkour-deep-20261105/`; localhost-only ports **25660/25661**, isolated `collision-controls-world`. **239/239 source files were SHA256-identical** to the current project at completion.
- The same three 2-block-unsupported leaf gaps (support at X=100–108, 111–119, 122–135 and 138–180, Y=76), 16 or 64 individually summoned persistent Named, one fake Survival player near **X=130.5,Y=77**, inside the **48-block follow range**. Each run sampled every Named via RCON, captured falls below Y=75, counted physically completed crossings, gametime/real-time TPS, final 100-tick tick-query percentiles and anchoring interventions.
- **Independent variable**: all mobs are joined to a single scoreboard team with `team modify <team> collisionRule always` vs `... never`; only mob-to-mob team collisions change, and the player **is not in the team**. Named still move/jump under real physics, never teleported. The fake player is repositioned if shoved >0.65 blocks off the target anchor to prevent the target falling and turning the workload into a different pursuit task. `mobGriefing=false` and ambient spawning off.
- For 64 mobs, conducted **two pairs in opposite orders** (normal then no-collision; no-collision then normal). For 16, two runs per treatment. Fresh physical source-classpath run, not a separate installed-JAR launch.

## Results: controlled physical jump safety

| Trial | Team collision rule | Final present, safely on canopy and past both gaps | Ever observed below safe Y=75 | Observed TPS | Fake-player repositions |
| --- | --- | --- | --- | --- | --- |
| 16 / run 1 | always (normal) | **16/16** | 0 | 20.025 | 10 |
| 16 / run 1 | never (mob collisions off) | **16/16** | 0 | 20.011 | 1 |
| 16 / run 2 | always | **16/16** | 0 | 20.026 | 9 |
| 16 / run 2 | never | **16/16** | 0 | 20.064 | 0 |
| 64 / run 1 | always | **54/64** | **10** | 20.020 | 14 |
| 64 / run 1 | never | **64/64** | **0** | 20.020 | 1 |
| 64 / run 2 (reverse order) | never | **64/64** | **0** | 20.212 | 0 |
| 64 / run 2 | always | **56/64** | **8** | 19.996 | 15 |

**Physical failure is reproducible at 64 density.** Across the two normal-collision 64-mob trials, **18 falls / 128 attempts** were directly observed, while both 64-mob no-collision runs had **zero falls / 128 attempts**. In normal collision run 1, first failing sampled positions included **X=109.34,Y=72.60**, **X=109.44,Y=73.44**, **X=110.09,Y=71.69**, over the first unsupported gap. In normal collision run 2, failures recurred near **X=110.46,Y=74.93** (first gap) and **X=121.33,Y=74.22** (second gap). No-collision mobs crossed both gaps under their own movement. The earlier one-off 15/16 failure is not deterministic in this fixture: both new 16-mob normal trials happened to pass.

This is **strong causal A/B evidence that ordinary entity separation contributes to missed jumps at high density**, not proof of the exact method or impulse at the first wrong tick: collision-rule changes can also alter local formation and interference. The source's `Crossed.pushAwayFrom` Named-vs-Named fast path currently delegates to vanilla `super.pushAwayFrom(entity)` during routine pursuit after its unsafe-terminal and terrain-work checks. A targeted engineering investigation should instrument that push impulse **during a committed parkour replay**, capture heading/momentum before/after and add a deterministic 16+/64-mob GameTest. **Do not simply set all Crossed permanently non-colliding**, since crowd passage behavior, melee obstruction, stacking and group appearance may be harmed.

## Performance interpretation

All eight density runs were approximately 20 observed TPS. The two 64 normal runs' end-of-window tick means were **2.2 and 2.4 ms**, vs **1.5 ms** in the first no-collision run (the end-of-window query is a rolling 100-tick sample). No server `Can't keep up` warnings in either dedicated-server log. These numbers **do not** establish a statistically significant server-speed improvement: treatment order, local formation and fake-player reposition frequency all vary. **Do not claim the prior user's 64-on-one moving chase lag is fixed.**

## Separate sprint reach test

On the same live Fabric+Carpet server, made a supported Y=76 leaf takeoff platform through **X=228**, three unsupported X positions **229–231**, and a supported landing starting **X=232** (a **four-cell launch-to-landing displacement**). A single Named at X=223.5 pursued a fake Survival player at X=246.5. Over 13.006 s, it physically crossed to **X=245.36**, min Y=77.0, with **three sampled airborne frames** and three frames directly over the gap (minimum gap Y=77.495, max jump Y=78.252). Observed TPS 19.991. **PASS**: the longer sprint-capable gap can be executed live, not just predicted in JUnit/GameTest. This test does **not** claim four wholly empty blocks were cleared; the physical displacement was four block centers and the unsupported interval three blocks.

## Reproduction artifacts and disposition

Scripts: `build/carpet-parkour-deep-20261105/run/deep_collision.py`, `deep_repeat_and_sprint.py`, with original `rcon_client.py`. Full per-Named position/timing series: `run/deep-collision-results.json` and `run/repeat64/deep-collision-results.json`; sprint samples `run/four-cell-sprint-live.json`. Logs `run/deep-collision-console.log`, `run/deep-repeat-and-sprint-console.log`, `run/deep-server.log`, `run/deep-server-repeat.log`. The isolated test server is **stopped**, and the Prism `crossed` JAR hash remains **`CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825`**. No user save, client mods, unrelated Git changes, or main Java files changed; no build/test weakening, commit, push, or deployment performed.

**Suggested next actual fix** (not implemented here): preserve normal ground-level collision separation, but protect midair committed Named parkour jump horizontal momentum from crowd pushes, without bypassing live geometry, fall, ownership or terrain safety. Verify by creating a failing-before/passing-after required Minecraft GameTest and rerunning the exact 64-normal A/B, plus an actual target-in-motion MSPT profile.
