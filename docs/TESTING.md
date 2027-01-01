# Crossed Nomad Testing

## Test layers

### JUnit

Tests under `src/test` prove bounded decision logic and pure/helper behavior.

Use JUnit when Minecraft runtime physics are not required to prove the contract.

### GameTests

Tests under `src/gametest` prove behavior that depends on the actual Minecraft runtime, including:

- entity movement,
- airborne state and landing,
- collision,
- world geometry,
- navigation integration,
- block placement/breaking,
- construction budget,
- real goal/controller interaction.

Do not use a unit test as the only proof for a physical traversal claim.

## Regression workflow

1. Reproduce the issue.
2. Identify the first wrong transition.
3. Add the smallest focused regression and confirm it fails for the intended reason.
4. Fix the owning logic.
5. Run the focused test.
6. Run neighboring tests.
7. Run the full build.
8. Run `git diff --check`.

Never weaken a correct assertion merely because the implementation disagrees with it.

## Broad validation command

From repository root on Windows:

```powershell
.\gradlew.bat build --no-daemon --console=plain
git diff --check
```

The latest verified counts and exact build artifact hash belong in `HANDOFF.md`, because they change over time.

## Pursuit benchmark (opt-in)

`PursuitBenchmark` chases scripted runners over generated terrain and writes per-tick CSVs. It is not part of the required GameTests and asserts nothing; use it to compare two trees.

```bash
bash gradlew runGameTest -PpursuitBench=flat_run,forest_run -Pbench.replicas=6 -Pbench.seed=77000 -Pbench.out=/absolute/output/dir
```

```bash
python3 tools/pursuit_bench/analyze.py before=/dir/a after=/dir/b
```

`-Pbench.mob=hunter_crossed` (or `pack_crossed`, `scattered_crossed`) changes the pursuer. `tools/pursuit_bench/stalls.py DIR` lists long stalls. Use the same seed for both trees, and run crowd scenarios alone when comparing tick times. `-PgametestClasses=<class,...>` limits a normal GameTest run to selected classes.

`BandSkirmishBenchmark` lets six Crossed fight a player in iron who strikes back: `-PpursuitBench=line_pack,shore_hunter,lava_scattered` (scenes `line`, `shore`, `lava`; tiers `scattered`, `pack`, `hunter`). Each fight prints one `BAND,...` line: damage done, ticks with three or more at the player, ticks around the player, ticks on fire.

## Living population (opt-in checks)

`SurvivalBalanceTest` runs the shipped population rules for 100 days over several seeds and is part of the normal JUnit run. For the full table (it is a model of player behaviour, not gameplay evidence), run `SurvivalSimulation <seeds> <days>` from the test classpath.

`PopulationSoak` drives a real dedicated server with natural terrain and a scripted player. It asserts nothing in the build; read its `[Soak] RESULT` line.

```bash
bash gradlew runPopulationSoak -Psoak=raid -Psoak.ticks=9000 -Psoak.seed=11
```

Scenarios: `walk`, `villages`, `raid`, `construction` and `construction-live` (camps on natural land, `docs/CAMP_LIFE.md`), `tiers`, `tiers-build` and `tiers-far` (every kind of settlement on natural land, lived in and attacked, or built by hand, or left far behind and come back to; read the `[Soak] TIER` lines), `roam` (follows bands without a camp, or with `-Psoak.led` those behind a Hunter or Named, sent from place to place, `-Psoak.each` ticks each, and writes `roam.csv` for `tools/roam/measure.py`), `scenes` and `scenes-two` (every scene of the scene menu at place after place, `-Psoak.from=N` only the Nth, `-Psoak.at=x,z` hunts and raids on that one place from all eight directions, the latter with a second player beside the first; read the `[Soak] SCENE-RESULT` lines), and `off-walk` (population disabled, for tick-time comparison). On GitHub the manual GameTest workflow runs any of them (`soak`, `soak_options`), and chosen test classes repeatedly (`gametest_classes`, `repeat`). The run's world under `build/run/soak-<name>` is deleted and regenerated each time unless `-Psoak.keep` is given, which also makes it a restart check.

## Parkour acceptance evidence

When claiming a physical jump, use evidence appropriate to the scenario:

- actor becomes airborne,
- actor crosses the unsupported region,
- actor lands grounded on the intended stand/platform,
- no teleport is used,
- forbidden terrain remains unchanged,
- construction does not begin when parkour should win,
- build budget remains unchanged when construction is forbidden.

For consecutive parkour, landing the first jump must not prematurely end the contract. The next valid continuation must get a chance to be selected.

## Negative controls

Preferences that could become over-broad should have guard tests. For example:

- elevated continuation may beat a closer drop when a useful elevated continuation exists,
- an isolated high stand must not win merely because it preserves height,
- continuous walkable ground must not be invented into parkour,
- physically blocked landings must be rejected,
- a recently failed identical autonomous pair must not be retried immediately,
- a route that jumps away and lands back beside walkable ground already on the route is a loop, not progress,
- progress thresholds are real blocks, never squared distance,
- a run-up must stay on a continuously supported crown top,
- route search must stay inside its corridor-validation and safe-stand budgets on dense canopies.

## Several players

`python3 tools/multiplayer/run.py chase,seats,marks,boats` starts a dedicated server and two real games on this machine (about 4 minutes, needs `xvfb-run`), has them killed, thrown out and brought back in the middle of things, and compares what each game sees with what the server has. `run.py apart` puts six players without games far from each other in a natural world, `run.py chase --other-build` tries to join with another build. Logs and pictures: `build/run/multiplayer`.
