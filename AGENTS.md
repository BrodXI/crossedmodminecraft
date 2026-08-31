# AGENTS.md — Crossed Nomad

Fabric survival-horror mod for **Minecraft Java 1.21.1**. Hostile human-like mobs ("Crossed")
detect evidence of player activity and escalate pressure against permanent settlement.

`DESIGN.md` = behaviour spec, `CODEX_TASKS.md` = milestone log. **Code is the source of
truth**; both docs lag reality and have been wrong before.

## Active Project — Vanilla-first Navigation V2

This is an explicitly requested, phase-gated rebuild of the Crossed navigation/terrain
ownership boundary. It overrides the normal prohibition on large pathfinding refactors, but
does not authorize unrelated gameplay, balance, networking, persistence, or rendering work.

### Reported problem and intended result

The custom terrain systems — especially mining/block breaking — were interfering with
Minecraft's vanilla pathfinding by taking `MOVE` ownership, stopping navigation, or retaining
a terrain plan after ordinary navigation should have remained or become usable. The rebuild
must make vanilla `EntityNavigation` authoritative whenever it has a safe usable route.

`WATER_EXIT` currently works. Do not redesign, retune, or replace it; preserve it and use its
existing tests only as regression coverage. Construction also works well overall. Preserve its
bridge, step, pillar, centering, timing, claims, budgets, NBT, block selection, and safety
behaviour. Construction edge cases are follow-up work after navigation ownership is stable.

### Behaviour contract

- Try fresh vanilla navigation first. A safe complete path means no terrain modification and
  no custom system may stop, replace, or preempt that path.
- Terrain escalation requires either two fresh failed complete-path probes at least 10 ticks
  apart, or 32 ticks of measured forward obstruction without meaningful progress.
- Recheck vanilla navigation immediately before starting or resuming any uncommitted world
  action. Retire the terrain task without stopping the new path when that probe is usable.
- A route containing a future `BREAK` must not gain privileged movement ownership merely
  because mining appears later in the route.
- Mining receives an exact obstruction/aperture task. It may approach that exact work source,
  break, settle/revalidate, and return control; it must not select objectives or act as a
  general pathfinder.
- Replan after every changed block. Target drift/loss, dimension changes, changed terrain,
  unloading, expiry, or lost claims cancel uncommitted work immediately.
- Doors and existing openings outrank construction; natural detours outrank every mutation;
  construction solves gaps/vertical access; mining is the final solid-obstruction fallback.
- Preserve exact body-sized breaches, break tiers/timing, recovery, cooperative breaking,
  gravity settlement, and every `CrossedWorldModificationPolicy` gate.
- Never teleport, force-load chunks, hover, snap, or hide failure with unbounded retries or
  inflated timeouts.

### Target ownership split

- Objective providers describe pursuit, raid, hunt, search, investigation, group-rejoin, and
  structure-search destinations; they do not independently fight over navigation.
- One traversal authority owns purposeful movement. Idle wandering remains vanilla.
- Local recovery handles ordinary jumps and safe drops without editing blocks.
- Construction and breach executors are isolated bounded services. Neither may choose a target
  or own ordinary travel.
- Legacy and V2 movement/terrain authorities must never run simultaneously for one entity.
  Keep legacy as the default behind a temporary engine switch until V2 passes its gates.

Intelligence scales separately from material strength: Scattered use crude local reactions;
Pack members reuse leader routes; Hunters deliberately inspect nearby alternatives; Named Crew
plan and coordinate systematically. Leaders may publish corridors, workers, and search sectors,
but cannot grant followers abilities their archetype lacks. Searches use accessible entrances
by default; destructive entry requires a live target, raid, or strong non-expired evidence
inside the structure.

### Phase and usage discipline

Work on one phase per Codex task: (1) reproduce and isolate mining interference, (2) establish
the vanilla-first traversal/intent foundation, (3) adapt construction without changing its
behaviour, (4) reintegrate exact breaching, (5) add group coordination and bounded structure
searching, then (6) cut over and remove legacy code. Do not begin the next phase in the same task.

Search for symbols and read narrow ranges; never bulk-read either terrain monolith. During a
phase, run `compileJava` and focused tests first. Run the canonical Java 21 build once at the
phase gate, not repeatedly after unchanged passing work. Do not deploy an incomplete V2 as the
default. End every phase by updating `CODEX_HANDOFF.md` with the phase, exact changed symbols,
important ownership logic, validation, concerns, and the next phase's entrypoints.

Tests must prove that natural detours never break/place blocks, temporary path failures do not
trigger mining, future-break plans retire cleanly when a natural path appears, sealed legal
obstructions still get exact breaches, and construction behaviour is unchanged. Never weaken
assertions, quarantine new failures, or increase timeouts to mask a bad state transition.

**Phase 2 boundary.** Build only the objective-provider contracts, the single traversal
authority foundation, and the temporary legacy/V2 engine switch. Keep legacy selected by
default. Do not migrate construction or breach execution yet. Phase 2 is not complete until
tests prove engine exclusivity, fresh-probe-first routing, objective invalidation, one owner for
stall escalation (including melee), and no false combat readiness through a close solid wall.

## Toolchain (do not change unless asked)

MC `1.21.1` · **Yarn** mappings `1.21.1+build.3` · Loader `0.19.3` · Fabric API
`0.116.12+1.21.1` · Loom `1.17.11` · Gradle `9.5.0` · **Java 21**.
Declared in `gradle.properties` / `build.gradle`. Mod id `crossed_nomad`, group `com.branrod`.

**Yarn, not Mojang names**: `MobEntity`/`ServerWorld`/`VillagerEntity`, never
`Mob`/`ServerLevel`/`Villager`.

## Commands

```powershell
.\gradlew.bat clean build --warning-mode all --no-daemon --console=plain # canonical gate
.\gradlew.bat test --rerun-tasks                                         # JUnit only (306)
.\gradlew.bat runGameTest                                                # 57 required, 10 optional
.\gradlew.bat runClient
.\gradlew.bat runServer
```

Two traps:
- `build` runs `runGameTest` (`fabricApi.configureTests`), and a GameTest failure **aborts
  before `:test`** — so a red `build` says nothing about JUnit. Check which task failed.
- If Gradle dies instantly with `JAVA_HOME is set to an invalid directory`, that is the
  machine's stale `JAVA_HOME`, not a build break. Set
  `$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot'`
  in the current PowerShell session before running Gradle.

## Deploy (do this after every successful build)

The live test instance is PrismLauncher `crossed`. After `./gradlew build` passes, install
the jar there — this is expected as part of finishing a change, not a separate request:

```powershell
$mods = 'C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods'
Get-ChildItem -LiteralPath $mods -File |
    Where-Object Name -Match '^crossed-nomad-.*\.jar(?:\.disabled)?$' |
    Remove-Item -Force
Copy-Item -LiteralPath 'build\libs\crossed-nomad-0.1.0.jar' -Destination $mods
Get-ChildItem -LiteralPath $mods -File | Where-Object Name -Match '^crossed-nomad-.*\.jar$'
```

Rules: deploy `crossed-nomad-0.1.0.jar`, **never** the `-sources.jar`. **Remove every older
Crossed Nomad jar first** — two jars declaring mod id `crossed_nomad` make Fabric refuse to
launch with a duplicate-mod error, and past builds have been left there under custom names
like `crossed-nomad-0.1.0-smarter-build-up.jar`. Only deploy a build whose `build` task
actually passed; a red build must not reach the instance.

## Layout

```
com/branrod/crossednomad/
  CrossedNomad / CrossedNomadClient   entrypoints (registration order is authoritative)
  client/  HUD, cached client state, renderer      cohesion/ crew morale
  command/ /crossednomad                           config/   ConfigManager + config POJO
  entity/  4 archetypes + AbstractCrossedEntity    entity/ai/ all Goals + terrain planner
  mixin/   Villager mixin + navigation accessor    network/  S2C payloads + sync loop
  pressure/ trace, heat, disturbance, hunts        raid/     raid lifecycle
  registry/ ModEntities, ModItems                  util/     coordinators, helpers, policy
  village/ bell warnings, village pressure
src/test/ JUnit (headless)   src/gametest/ Fabric GameTests (real server)
```

`entity/effect/`, `entity/item/`, `world/` are **empty placeholders** — no systems there.

## Where to look when modifying a feature

| Feature | Go to |
|---|---|
| Legacy pathing, bridging, breaching, pillaring | `CrossedTerrainAccessGoal` (executes) + `CrossedTerrainPlanner` (bounded A\*, emits `TerrainAction`); replace only through the active V2 phases above |
| Group route conflicts / claims | `CrossedTerrainCoordinator` |
| "May I place/break/open this block?" | `CrossedWorldModificationPolicy` — the single gate |
| Targeting, build budget, entity NBT, goal wiring | `AbstractCrossedEntity#initGoals` |
| Archetype differences | `Scattered/Pack/Hunter/NamedCrewCrossedEntity` (attributes + flags only) |
| Player trace / chunk heat / spikes | `pressure/TraceManager`, `HeatManager`, `DisturbanceManager` |
| Hunting parties / raids | `pressure/HuntingPartyManager`, `raid/CrossedRaidManager` |
| Villager fear / conversion | `VillagerEntityMixin` + `VillagerFleeCrossedGoal`, `VillagerConversionManager` |
| HUD / pressure sync | `network/ModNetworking` → `ClientNetworking` → `client/CrossedNomadHud` |
| Config values | `PressureSettings` (read path) — not `ConfigManager` directly |

## Architecture essentials

**Entity/AI (legacy baseline until V2 cutover).** Four archetypes share `AbstractCrossedEntity`; they differ by attributes,
gear, and budget, not hierarchy. `initGoals` is the one registration point and the fastest
way to understand runtime behaviour. Priorities: Swim 1, OpenDoor 2, **TerrainAccess 3**,
Ranged/Melee 4, HuntLeaderSupport 5, SearchLastKnown 6, Investigate 7, VillageDisruption 8,
Wander 9, Look 10. Target priorities are **config-driven** via `PressureSettings`.

**Networking.** Server-authoritative, **S2C only, no C2S packets**. `ModNetworking`
registers `PressureSyncPayload`/`DebugOverlayPayload` on `PayloadTypeRegistry.playS2C()` in
`registerCommon()` (must precede `registerServer()`), then throttles sync: every 20 ticks,
sent only past a delta or every 100 ticks, per-player state cleared on disconnect. Always
guard with `ServerPlayNetworking.canSend(...)` so vanilla clients aren't sent payloads.

**Mixins.** Two are registered in `crossed_nomad.mixins.json` (`JAVA_21`).
`VillagerEntityMixin` injects at `mobTick` HEAD to lazily add `VillagerFleeCrossedGoal` once
per villager (guarded by a `@Unique` flag). `EntityNavigationAccessor` is accessor-only and
exists solely for side-effect-free fresh vanilla path probes. New mixins: register in the
json, prefix members `crossedNomad$`, and verify target names against Yarn 1.21.1.

**Persistence.** Vanilla `PersistentState` on the **overworld** state manager for pressure
and raids; per-entity state (budget, objectives, party id) in entity NBT.
`CrossedNomadConfig#validate` clamps every field; a malformed config logs one line and
falls back to defaults rather than throwing.

## Rules — do not violate

1. Players are always the highest-priority target.
2. Never teleport to hide a navigation failure; never force-load chunks. Unloaded terrain
   means abandon the plan.
3. All world edits go through `CrossedWorldModificationPolicy` (Peaceful, `mobGriefing`,
   border, build limits, block entities, protected tags, fluids, falling blocks).
4. Revalidate every planned action immediately before committing it — plans go stale.
5. Exactly one movement/terrain authority may be active for an engine. Legacy uses
   `CrossedTerrainAccessGoal`; V2 must use one traversal authority delegating to isolated
   construction/breach services. Never register legacy and V2 authorities together or add
   competing bridge/break/pillar goals.
6. World mutation is server-side. No `net.minecraft.client.*` outside `client/` and
   `CrossedNomadClient`.
7. Everything is bounded (search nodes, retries, cooldowns, budgets, breach chains). Keep
   the bounds — unbounded work here crashes servers.

## Dangerous areas

- The retired breaching stack (`CrossedBuildUpGoal`, `CrossedBreakBlockGoal`,
  `CrossedBreachPlanner`, `CrossedBreachCoordinator`) was **deleted 2026-08-29**. Breaking
  now lives in exactly one place: `CrossedTerrainPlanner` emits `BREAK` actions and
  `CrossedTerrainAccessGoal#tickBreak` executes them. If you find a reference to those
  classes in old notes, it is stale.
- Complexity concentrates in `CrossedTerrainPlanner` (5889), `CrossedTerrainAccessGoal`
  (5167), `AbstractCrossedEntity` (2518), `CrossedTerrainCoordinator` (2232). Read the
  relevant region, never the whole file. Splitting them is normally high-risk; the active
  Navigation V2 project explicitly authorizes only the bounded, phase-gated ownership split
  described above.
- **GameTest arenas overflow their `EMPTY_STRUCTURE` footprint** (declared 8×8×8; arenas
  span x=0..12, y=0..12), so neighbouring arenas overlap and entities from finished tests
  persist in the shared world. Fixtures must not assume isolation. Also,
  `TestContext.spawnMob` clears the goal selector and brain but **not** the target selector.
- **`TestContext#addInstantFinalTask` completes the test.** It calls `markFinalCause()` +
  `completeIfSuccessful()`, so registering cleanup with it discards every assertion queued
  by `runAtEveryTick`. Until 2026-08-29 the shared chunk helper did exactly that and the
  whole terrain suite passed at tick 1 without asserting anything. Chunks are now held by
  an expiring `ChunkTicketType` instead. Ten tests exposed by that fix are marked
  `required = false` with a QUARANTINED comment — they fail for pre-existing reasons.
- `DESIGN.md` / `CODEX_TASKS.md` have **mixed CRLF/LF**; a normal write reformats the whole
  file. Byte-patch them and confirm with `file` that they still report "CRLF, LF".
- **Not a git repo** (`.git/` is empty) — no history, no `git diff`. Snapshots are in
  `../crossed-mod-backups/*.tar.gz`; diff against the newest.

## 1.21.1 API sensitivity

Verify before using — these changed across 1.20.x → 1.21 → 1.21.1:
`CustomPayload`/`CustomPayload.Id`/`PacketCodec`/`PayloadTypeRegistry.playS2C()` (the old
`PacketByteBuf` registration is gone) · `Identifier.of(...)` (no `new Identifier`) ·
`EntityAttributes.GENERIC_*` + `FabricDefaultAttributeRegistry` · `SpawnRestriction.register`
with `SpawnLocationTypes` · `EntityType.Builder#build(null)` · data components instead of
item NBT.

Settle API questions from the mapped jar instead of memory (`javap -c` shows a method body,
enough to answer "does this also clear X?"):

```bash
javap -p -classpath ~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged/1.21.1-net.fabricmc.yarn.1_21_1.1.21.1+build.3-v2/minecraft-merged-*.jar net.minecraft.entity.mob.MobEntity
```

## Working practice

- **Search for the relevant implementation before reading directories.** Grep for the
  symbol; read the smallest number of files needed. These files are large — don't bulk-read.
- **Reuse existing systems.** Helpers already exist: `CrossedNavigationHelper`,
  `CrossedTerrainGeometry`, `CrossedBlockBreakHelper`, `CrossedSpawnHelper`,
  `CrossedWorldModificationPolicy`. The retired goals are what duplicating a system looks
  like.
- **Minimal targeted changes.** Reproduce, find the first wrong state transition, smallest
  robust fix, add regression coverage.
- **Never assume an API from another Minecraft version** — check the mappings above.
- **Preserve client/server separation** and multiplayer correctness.
- **Inspect mixin targets before editing them.**
- **Compile after meaningful changes**; distinguish a real error from a GameTest-red build.
- **No large refactors unless explicitly requested.** Navigation V2 is such a request, but
  only within its active phase. Don't change unrelated gameplay, balance, or config defaults
  for tidiness; report unrelated bugs rather than silently fixing them.
- Fix warnings instead of suppressing them — `src/main` currently has zero
  `@SuppressWarnings`.
