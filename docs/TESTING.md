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

## Focused commands (Linux/cloud)

`gradlew` is not executable in git, so call it through `bash`:

```bash
bash gradlew test --no-daemon --console=plain --tests '*CrossedRaidTest'
bash gradlew runGameTest --no-daemon --console=plain
python3 tools/verify_cloud_test_registration.py
```

`runGameTest` runs every registered GameTest on a headless server in `build/run/gameTest` (port 25672). Never run two at once. The registration check is static and fast: it finds GameTest classes missing from `src/gametest/resources/fabric.mod.json`, which would otherwise silently not run.

## CI and simulations

| Workflow | Trigger | Proves |
| --- | --- | --- |
| `.github/workflows/crossed-build.yml` | Push to `main`, `cloud/**`, `feature/**`; pull requests | JUnit and remapped JAR only, **no GameTests** |
| `.github/workflows/crossed-gametest.yml` | Manual | Registration check, JUnit, all GameTests |
| `.github/workflows/crossed-64-named.yml` | Manual | 64-Named server stress (`tools/cloud64/`) |

A green automatic build is not physical acceptance. The [2026-11-09 CI audit](CLOUD_CI_TEST_AUDIT_2026-11-09.md) recorded 399 of 400 GameTests passing; the failure was `physicalBuiltStandHasLowerFirstHigherPartialAndIndependentShortUpRoute` in `NamedCrewFirstLowerHigherPartialGameTests`. Check for a newer run before attributing that failure to your change.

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
