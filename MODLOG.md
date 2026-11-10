# Crossed Nomad Universal Modder field log

## 2026-10-08: Faster safe-canopy chase and accurate long-coordinate run-ups

- **Game/runtime:** Minecraft Java 1.21.1, Fabric/Loom, Windows 11, PrismLauncher instance `crossed`.
- **Toolchain:** Universal Modder CLI 0.2.0, `mod-any-game` skill, mapped Minecraft source/JDK 21, existing deterministic Fabric JUnit and GameTest suite. Universal Modder's generic Xbox Minecraft Launcher scan does **not** identify the separate Prism mod instance.
- **User evidence:** Subjective regression in chase speed after construction-search recovery; latest Prism log did not have terrain-debug tags, so no claim of live-world diagnosis. Automatic in-world scenario supplied the missing evidence instead.
- **RED:** Required `broad_canopy_sprint_pace` failed because current speed policy rejected leaves on otherwise fully safe wide crowns. `parkour_descending_runup_straddle` also failed due to collision/support interval rounding at large world coordinates.
- **Repairs:** Safe fully supported broad canopies participate in the existing target-sprinting speed policy while unsafe edges, narrow routes and active work keep conservative pace. Run-up collision test matches local support/obstacle clipping intervals using a precision budget derived from actual world-coordinate `Math.ulp`, not a fixed geometry clearance.
- **Physical acceptance:** Required `broad_canopy_live_chase_pace` GameTest moves a simulated Survival player at 0.28 blocks/tick on 5-wide leaves; a real Named mover must travel >=0.26 blocks/tick from samples at ticks 10-50 and not lose gap. It passed.
- **Validation:** Focused JUnit success; all 314 required Minecraft GameTests passed; complete build succeeded; UM `publish check` found 0 failures on 122 files, with one no-README warning because the scan target was `src/main` rather than the repository root.
- **World safety:** UM `backup create` saved the live `New World` under `~/.universal-modder/backups/crossed-prism-saves-20261008-pre-um-chase/20261008-181002.zip`; subsequent `um backup diff` was empty. GameTests use their separate sandbox world.
- **Deployment:** remapped JAR `crossed-nomad-0.1.0.jar`, SHA-256 `185C76D337B8A331A46835C46054A1658A8D39AA0F15C55796766A97F1CC826A`, installed in Prism after preserving the previous build in timestamped `crossed-nomad-backups` directory.
- **Remaining concern:** The new route system can still choose poor routes and fall out of canopies in situations that are not represented by the current tests. Do not claim general high-quality parkour from a speed benchmark alone.
