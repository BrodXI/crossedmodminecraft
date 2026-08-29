# CLAUDE.md — Crossed Nomad

Fabric survival-horror mod for **Minecraft Java 1.21.1**. Hostile human-like mobs ("Crossed")
detect evidence of player activity and escalate pressure against permanent settlement.

`DESIGN.md` = behaviour spec, `CODEX_TASKS.md` = milestone log. **Code is the source of
truth**; both docs lag reality and have been wrong before.

## Toolchain (do not change unless asked)

MC `1.21.1` · **Yarn** mappings `1.21.1+build.3` · Loader `0.19.3` · Fabric API
`0.116.12+1.21.1` · Loom `1.17.11` · Gradle `9.5.0` · **Java 21**.
Declared in `gradle.properties` / `build.gradle`. Mod id `crossed_nomad`, group `com.branrod`.

**Yarn, not Mojang names**: `MobEntity`/`ServerWorld`/`VillagerEntity`, never
`Mob`/`ServerLevel`/`Villager`.

## Commands

```bash
./gradlew build          # compile + runGameTest + test + jars — the canonical gate
./gradlew test           # JUnit only (286); --rerun-tasks to force
./gradlew runGameTest    # 50 GameTests on a headless server
./gradlew runClient      # dev client
./gradlew runServer      # dev dedicated server
```

Two traps:
- `build` runs `runGameTest` (`fabricApi.configureTests`), and a GameTest failure **aborts
  before `:test`** — so a red `build` says nothing about JUnit. Check which task failed.
- If Gradle dies instantly with `JAVA_HOME is set to an invalid directory`, that is the
  machine's stale `JAVA_HOME`, not a build break. Prefix:
  `JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-21.0.11.10-hotspot" ./gradlew build`

## Layout

```
com/branrod/crossednomad/
  CrossedNomad / CrossedNomadClient   entrypoints (registration order is authoritative)
  client/  HUD, cached client state, renderer      cohesion/ crew morale
  command/ /crossednomad                           config/   ConfigManager + config POJO
  entity/  4 archetypes + AbstractCrossedEntity    entity/ai/ all Goals + terrain planner
  mixin/   VillagerEntityMixin (the only mixin)    network/  S2C payloads + sync loop
  pressure/ trace, heat, disturbance, hunts        raid/     raid lifecycle
  registry/ ModEntities, ModItems                  util/     coordinators, helpers, policy
  village/ bell warnings, village pressure
src/test/ JUnit (headless)   src/gametest/ Fabric GameTests (real server)
```

`entity/effect/`, `entity/item/`, `world/` are **empty placeholders** — no systems there.

## Where to look when modifying a feature

| Feature | Go to |
|---|---|
| Pathing, bridging, breaching, pillaring | `CrossedTerrainAccessGoal` (executes) + `CrossedTerrainPlanner` (bounded A\*, emits `TerrainAction`) |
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

**Entity/AI.** Four archetypes share `AbstractCrossedEntity`; they differ by attributes,
gear, and budget, not hierarchy. `initGoals` is the one registration point and the fastest
way to understand runtime behaviour. Priorities: Swim 1, OpenDoor 2, **TerrainAccess 3**,
Ranged/Melee 4, HuntLeaderSupport 5, SearchLastKnown 6, Investigate 7, VillageDisruption 8,
Wander 9, Look 10. Target priorities are **config-driven** via `PressureSettings`.

**Networking.** Server-authoritative, **S2C only, no C2S packets**. `ModNetworking`
registers `PressureSyncPayload`/`DebugOverlayPayload` on `PayloadTypeRegistry.playS2C()` in
`registerCommon()` (must precede `registerServer()`), then throttles sync: every 20 ticks,
sent only past a delta or every 100 ticks, per-player state cleared on disconnect. Always
guard with `ServerPlayNetworking.canSend(...)` so vanilla clients aren't sent payloads.

**Mixins.** Exactly one — `VillagerEntityMixin`, in `crossed_nomad.mixins.json`
(`JAVA_21`). Injects at `mobTick` HEAD to lazily add `VillagerFleeCrossedGoal` once per
villager (guarded by a `@Unique` flag) because goals can't be added at construction for
foreign entities. New mixins: register in the json, prefix members `crossedNomad$`, and
verify the target name against Yarn 1.21.1.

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
5. `CrossedTerrainAccessGoal` is the **only** registered terrain-modifying goal. Do not add
   a competing bridge/break/pillar goal.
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
- Complexity concentrates in `CrossedTerrainPlanner` (5832), `CrossedTerrainAccessGoal`
  (5125), `AbstractCrossedEntity` (2518), `CrossedTerrainCoordinator` (2232). Read the
  relevant region, never the whole file. Splitting them is high-risk and unjustified.
- **GameTest arenas overflow their `EMPTY_STRUCTURE` footprint** (declared 8×8×8; arenas
  span x=0..12, y=0..12), so neighbouring arenas overlap and entities from finished tests
  persist in the shared world. Fixtures must not assume isolation. Also,
  `TestContext.spawnMob` clears the goal selector and brain but **not** the target selector.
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
- **No large refactors unless explicitly requested.** Don't change gameplay, balance, or
  config defaults for tidiness; report bugs you find rather than silently fixing them.
- Fix warnings instead of suppressing them — `src/main` currently has zero
  `@SuppressWarnings`.
