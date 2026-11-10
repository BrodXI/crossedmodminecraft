# Crossed cloud CI and test-discovery audit (2026-11-09 EST)

## Scope and verified verdict

This is a **read-only source/runtime-evidence audit** of private `BrodXI/crossedmodminecraft`, `cloud/full-port-20261109`, commit `6965490d6ebb0dbee59298b0d12828a61ca850ab`. Counts below apply **only** to this commit's top-level source tree. No local Java, Gradle, Minecraft, source restoration, or server was executed; evidence came from static Java/Gradle/manifest inspection, GitHub Actions metadata/logs, and downloaded test reports in ignored `build/` directories of an isolated worktree.

**The automatic check is green, but physical acceptance is RED.** The Java 21 automatic build [42736494382](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42736494382) completed `test remapJar` successfully with **627 JUnit tests / 62 XML suites, zero failures, zero errors, zero skipped**. The separate manual Java 21 GameTest run [42737801965](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42737801965) at the **same commit** ran **all 400 GameTests: 399 passed, one required test failed**. It correctly returned a failing GitHub job. The older initial-build run [42735423983](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42735423983) independently failed the **same physical test** when `build` still invoked GameTests. Thus, do not treat the downloadable green-build JAR as physically qualified for release.

The required failure is:

`namedcrewfirstlowerhigherpartialgametests.physicalbuiltstandhaslowerfirsthigherpartialandindependentshortuproute`

Location: `src/gametest/java/com/branrod/crossednomad/gametest/NamedCrewFirstLowerHigherPartialGameTests.java:87-89,221-227`. The fixture produced a real placed step, landing at tick 61, a witnessed first-lower/higher-terminal partial route, and an independent complete supported upper route. Its bounded real chase then failed to regain the +1Y elevation by tick 97: `RED_FIRST_WRONG_TRANSITION: fresh step's height not recovered through a supported +1Y route within the bounded chase`. The cloud log has `physicallyReachedHigher=false` and `highestGroundedY=-56.0` despite subsequent movement. This is a demonstrated physical acceptance failure, but the first defective production transition requires a separate owner-level investigation. Two reproductions do **not** establish a flaky test.

## What actually runs

| Entry point | Trigger and actual task | Scope | Evidence |
|---|---|---|---|
| `.github/workflows/crossed-build.yml` | `push` on `main`, `cloud/**`, `feature/**` with the listed path filters; all `pull_request` events; `workflow_dispatch`. Runs `./gradlew test remapJar` | Java 21 JUnit + remapped mod JAR; **no Minecraft GameTests** | Run 42736494382: success, 627/627 JUnit; JAR artifact `crossed-build-2` |
| `.github/workflows/crossed-gametest.yml` | **Manual** `workflow_dispatch`. Runs `./gradlew runGameTest` | Java 21 headless Minecraft GameTests; `candidate` can restore one checksum-verified archived source tree before running | Run 42737801965: 400 completed, 399 pass, one required failure |
| `build.gradle` `test` | `useJUnitPlatform()`; JUnit 5.11.4 BOM and platform launcher | `src/test/java`; does not exercise Minecraft world physics | `build.gradle:18-20,58-60` |
| `build.gradle` `fabricApi.configureTests` | `createSourceSet=true`, `enableGameTests=true`, `enableClientGameTests=false`, `eula=true`; `runGameTest` writes isolated `build/run/gameTest` EULA and server properties | `src/gametest/java` and `src/gametest/resources/fabric.mod.json` | `build.gradle:23-43` |
| `./gradlew build` | Broad local/build task path **can invoke** `runGameTest` through Fabric's task graph | Its exact execution must be checked in each invocation | Initial CI run 42735423983 executed `:runGameTest` and failed; the corrected fast workflow now explicitly uses `test remapJar` |

The automatically uploaded `crossed-nomad-0.1.0.jar` was **906,033 bytes** in the 42736494382 artifact. Its production behavior is not certified by JUnit/remapping. The manual workflow does **not** run a preceding `test` task for an optionally restored candidate; the automatic JUnit check instead validates the top-level branch source, so its green status must not be borrowed as a candidate-specific JUnit certificate.

The manual candidate restoration is restricted to GitHub Actions by `tools/restore_experimental_source.py` and checks archive SHA256 against `research/EXPERIMENT_SNAPSHOT_MANIFEST.json`. This establishes source-archive integrity, not runtime correctness or release eligibility. No workflow presently performs real 64-Named moving-Survival-player TPS/MSPT and natural-cliff/canopy performance acceptance.

## Exact top-level GameTest discovery inventory

`src/gametest/resources/fabric.mod.json` registers **31** `fabric-gametest` entrypoint classes. Static inspection found **31** classes with `@GameTest` annotations and **400** annotated methods; no annotated class was omitted from the manifest, and no declared entrypoint was missing from source. There are **39** `.java` files under `src/gametest/java` in total; the remaining eight contain shared helper/mixin utilities. The full headless server log independently confirms **400 GAME TESTS COMPLETE**, and its final progress status has **399 `+` and one `X`**.

| Registered GameTest class (package omitted) | Methods |
|---|---:|
| ActivityProviderGameTests | 18 |
| CrossedMovementKitGameTests | 5 |
| CrossedRouteCollisionGameTests | 4 |
| CrossedSearchPriorityGameTests | 2 |
| NamedSectorLeadershipGameTests | 10 |
| OperationIdentityPrecedenceGameTests | 4 |
| Phase4RepairGameTests | 11 |
| Phase5GameTests | 30 |
| Phase5TargetingGameTests | 18 |
| TraversalIssues789GameTests | 4 |
| VillageDisruptionGameTests | 3 |
| CrossedEncounterGameTests | 3 |
| NamedCrewNaturalRoleGameTests | 5 |
| CrossedBaseMigrationSaveCompatGameTests | 4 |
| CrossedNavigationReliabilityGameTests | 4 |
| CrossedTerrainGameTests | 78 |
| CrossedTierDropGameTests | 3 |
| CrossedTraversalGameTests | 110 |
| CrossedTraversalParityGameTests | 20 |
| CrossedWorldModificationPolicyGameTests | 1 |
| HiddenPlayerPriorityGameTests | 2 |
| NamedCrewBuiltStepHeightRetentionGameTests | 4 |
| NamedCrewCanopyPursuit30GameTests | 15 |
| NamedCrewFirstLowerHigherPartialGameTests | 2 |
| NamedCrewGroundPursuit30GameTests | 16 |
| PrePhase6LifecycleGameTests | 7 |
| RangedV2IntegrationGameTests | 5 |
| VillagePressureGameTests | 3 |
| VillagerConversionGameTests | 3 |
| RaidFactionGameTests | 4 |
| RaidLeaderDeathOrganizationGameTests | 2 |
| **Total (31 registered classes)** | **400** |

Required/optional/skipped status: **147** annotations explicitly say `required=true`; **253** use the GameTest annotation's default required status; **zero** specify `required=false`. No source annotations set `maxAttempts`, `requiredSuccesses`, or a disabled/skip flag. The real 400-test server run included every annotation and reported **one required failure**; no skipped/optional test was observed. **397** unique batch IDs run as **397** batches, with the following three batch IDs intentionally grouping two methods each: `phase5_assigned_tick_observation`, `villager_fear`, and `v2_named_provider_lifecycle`. Shared batch IDs are **not** duplicate test identities or silently omitted methods.

JUnit source inventory: **62** Java test files, **627** `@Test` methods, no `@Disabled`, `@Ignore`, `@ParameterizedTest`, `@RepeatedTest`, or `@TestFactory` methods detected. Independent GitHub Actions XML results: **62 test suites, 627 tests, zero skipped/errors/failures**. No Java/JUnit test discovery gap is apparent in this branch's successful run. A single green run cannot establish cross-platform determinism, but there is no source-level flakiness quarantine or CI retry policy concealing failures.

## Why historical 485-test receipts differ

The preserved **experimental** `research/experimental-sources/pursuit43-r4c-fair-reserve1-physical485-20261109.tar.gz` (manifest SHA256 `2602b2f0948566ab64a70a68752e215142362a793c19629df3242fac2f551295`) was inspected **without restoring or running it**. It contains **40** registered GameTest classes and **485** annotated methods in registered classes. A **486th** annotated method exists in unregistered `NamedCrewMixedPostStepOwnedDriftGameTests` and is **not discovered** by that archive's Fabric manifest. There are **85 more registered physical tests** than the top-level cloud branch's 400, which is expected for a separate experimental source snapshot and must not be presented as top-level coverage.

The archived 485-test candidate additionally registers nine classes relative to the top-level branch; its additional registered tests include the p38 ground/vertical matrices, native-recalculation/adversarial physical safety tests, owner-lease and builder-death boundaries, p39/p41 movement controls, and p43 scheduler evidence. Its JUnit source tree has **643** `@Test` annotations across 62 Java files versus top-level **627**. Those are *source counts*, not proof of a new GitHub Actions JUnit run for the archive. If the unregistered mixed-post-step fixture is intended to be a required physical regression, its entrypoint requires an explicit source review and manifest registration in a future candidate. Do not register it just to increase the count without understanding its expected RED/GREEN status.

## Recommended gates and CI improvements

1. **Treat physical failure as the release blocker.** Investigate and fix the first wrong owned-navigation/elevation transition behind `physicalBuiltStandHasLowerFirstHigherPartialAndIndependentShortUpRoute`, preserve the fixture, then require same-source RED-to-GREEN and full physical/JUnit gates. Existing source-level checks do not justify installing this build.
2. **Record the exact source SHA, candidate archive, JUnit XML totals, full GameTest completed/passed/failed counts, and runner exit status** in every candidate acceptance report. A JUnit success badge can coexist with a physical red run, as this commit demonstrates. A physical test log that stopped or lacks the final count is not a pass.
3. **For archived candidates, run JUnit on the restored source inside the same manual job before `runGameTest`** (for example `./gradlew test runGameTest ...` with separate output receipts). The existing automatic workflow tests a different tree. A single combined manual job avoids introducing a second paid Actions run; keep GameTests manually dispatched to limit spending.
4. **Add a cheap manifest/source-discovery audit when CI is next edited:** count annotated methods and registered entrypoints, flag newly unregistered test classes, and compare completed GameTest count to the selected source inventory. This would detect the unregistered archived one-method fixture and prevent mistaking previous 485-test receipts for the current 400-test tree.
5. **Keep JUnit and physical checks visibly distinct in branch/release policy.** The automatic workflow's check can guard ordinary commits; the manual GameTest receipt should be a documented explicit release gate tied to an exact SHA/candidate. Do not make an untriggered manual workflow a universally required PR check, which would leave ordinary PRs perpetually pending.

This audit adds no CI workflow or production changes because the existing manual GameTest lane already exposes the real failing regression, and another workflow would add paid runner time without additional detection. GitHub run links and the original `src`, manifest, Gradle and workflow files remain the authoritative evidence. All measurements above refer to source and completed cloud runs; they are not local runtime, performance or deployment claims.
