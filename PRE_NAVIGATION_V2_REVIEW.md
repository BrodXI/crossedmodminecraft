# Pre-Navigation V2 Review (Archived)

## Task
Review the slit-entry and break-tier implementation, fix real regressions, and validate the mod.

## Changed
- `src/main/java/com/branrod/crossednomad/entity/AbstractCrossedEntity.java` — restored the base archetype cap to `WEAK`; the previous base `MEDIUM` default unintentionally upgraded Pack Crossed.
- `src/main/java/com/branrod/crossednomad/entity/ScatteredCrossedEntity.java` — explicitly caps Scattered at `MEDIUM` as requested.
- `src/main/java/com/branrod/crossednomad/entity/HunterCrossedEntity.java` — explicitly preserves Hunter's `MEDIUM` cap.
- `src/gametest/java/com/branrod/crossednomad/gametest/CrossedTerrainGameTests.java` — added required real-server checks for archetype tier caps/classification and body-sized slit approach rejection/acceptance.
- Project guidance (now `AGENTS.md`) — updated the GameTest count from 52 to 54.

## Important Logic
- Intended caps are Pack/base `WEAK`, Scattered `MEDIUM`, Hunter `MEDIUM`, Named `STRONG`.
- The swept-body approach helper is now covered directly: the sill-blocked slit is rejected, and the same slit is accepted after the sill is removed.
- The ten quarantined GameTests remain optional. Do not treat optional status as proof that those behaviors are correct.

## Validation
- `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot .\gradlew.bat build --no-daemon --console=plain` — passed.
- JUnit: 293 tests, 0 failures.
- Fabric GameTests: 54 required tests passed; 10 optional tests failed with the same documented quarantined cases.
- Deployed `build/libs/crossed-nomad-0.1.0.jar` to the Prism `crossed` instance; exactly one Crossed Nomad jar is installed and its SHA-256 matches the build output.

## Concerns
- The ten optional failures still represent unverified or incorrect behavior: protected dead end, mixed protected roof, target dimension change, stale external support, attached wall torch fallback, objective-only hunt traversal, adjacent-water budget, deep powder-snow damage, raid-objective fixture/behavior, and unreachable-hunt expiry.
- The thin-barrier case that motivated swept-body checks still lacks a full planner/GameTest scenario.
- Hardness fallback (`<=1 WEAK`, `<=3 MEDIUM`, `<50 STRONG`) is intentionally broad and may classify modded blocks more permissively than tag-only logic.

## Historical Follow-up
Inspect the referenced implementation before editing; source and tests are authoritative. Review Codex's archetype-cap fix and the two new required GameTests. Then address the ten optional failures and missing thin-barrier integration coverage where they reflect intended behavior. Fix causes rather than weakening assertions or adding further quarantine, and rerun the canonical Java 21 build. You may replace the current approach if a simpler correct design is available.
