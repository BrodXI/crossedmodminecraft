# Crossed Nomad - Codex Tasks

## Build Rules for Codex

Do not build the entire mod at once.

Work in milestones.

After every milestone:

1. Run:

```bash
./gradlew build
```

2. Fix all compile errors.
3. Do not claim the task is complete unless the build passes.
4. Explain what changed.
5. List files changed.
6. List what is still stubbed, fake, unfinished, or TODO.
7. Do not move to the next milestone until the current milestone compiles.

## Project Target

* Minecraft Java: 1.21.1
* Mod loader: Fabric
* Fabric API: required
* Java: 21
* Mod name: Crossed Nomad
* Mod ID: crossed_nomad
* Version: 0.1.0

## Important Restrictions

Do not use:

* Forge
* NeoForge
* Bukkit
* Spigot
* Paper plugins

Do use:

* Fabric
* Fabric API
* Java 21
* Gradle

Do not add extreme gore.
Do not add sexual content.
Keep the mod Minecraft-friendly.

## Main Design Source

Use `DESIGN.md` as the main design document.

If there is a conflict between this file and `DESIGN.md`, follow `DESIGN.md` unless the task specifically says otherwise.

## Milestone 1 - Project Setup

Goal:
Create a clean Fabric 1.21.1 Java 21 project that compiles.

Requirements:

* Correct Gradle setup
* Correct `fabric.mod.json`
* Main mod initializer
* Client initializer if needed
* Correct package structure
* No mobs yet
* No AI yet
* No HUD yet
* No Trace/Heat system yet

Suggested package structure:

```text
src/main/java/com/branrod/crossednomad/
├── CrossedNomad.java
├── CrossedNomadClient.java
├── registry/
├── entity/
├── entity/ai/
├── item/
├── effect/
├── pressure/
├── command/
├── config/
├── world/
├── client/
└── util/
```

After finishing:

* Run `./gradlew build`
* Fix all compile errors
* Report files changed

Completion requirement:
The mod must compile.

## Milestone 2 - Basic Crossed Entity

Goal:
Add one basic hostile mob: Scattered Crossed.

Requirements:

* Register the entity
* Register attributes
* Add spawn egg if useful for testing
* Add natural Overworld spawning
* Does not burn in daylight
* Hostile to players
* Hostile to villagers
* Hostile to wandering traders
* Hostile to iron golems
* Hostile to passive animals
* Basic melee AI
* Basic pathfinding
* Placeholder model or renderer
* Placeholder texture
* Can spawn in a test world

Do not add:

* Pack Crossed
* Hunter Crossed
* Named Crews
* Trace
* Heat
* Disturbance
* HUD
* Raids
* Smart tracking

After finishing:

* Run `./gradlew build`
* Fix all compile errors
* Explain how to test the mob in-game

Completion requirement:
Scattered Crossed must compile and spawn.

## Milestone 3 - Four Archetypes

Goal:
Expand the Crossed entity system into four archetypes.

Archetypes:

1. Scattered Crossed
2. Pack Crossed
3. Hunter Crossed
4. Named Crew Crossed

Requirements:

Each archetype should have:

* Different stats
* Different gear tables
* Different spawn weights
* Different group sizes
* Different basic AI goal setup
* Different behavior level

Basic behavior levels:

Scattered:

* Weak gear
* Low intelligence
* Mostly direct attacks
* Common

Pack:

* Small groups
* Weak to medium gear
* Same basic intelligence as Scattered
* Swarms obvious targets

Hunter:

* Bigger groups
* Better gear
* Smarter behavior
* Can investigate player activity later

Named Crew:

* Large groups
* Good gear
* Very smart
* Rare
* Leader-based behavior later

Do not add:

* Advanced tracking
* Raids
* HUD
* Full Heat system

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
All four archetypes must exist and compile.

## Milestone 4 - Archetype Gear

Goal:
Give each archetype proper damaged gear.

Requirements:

Scattered Crossed gear:

* Fists
* Sticks
* Wooden tools
* Stone tools
* Stone swords
* Stone axes
* Rare leather armor

Pack Crossed gear:

* Stone tools
* Iron tools sometimes
* Leather armor
* Chain armor sometimes
* Occasional shields

Hunter Crossed gear:

* Iron swords
* Iron axes
* Crossbows
* Shields
* Chain armor
* Iron armor

Named Crew gear:

* Iron weapons
* Axes
* Crossbows
* Shields
* Iron armor
* Rare diamond gear
* Distinctive leader gear

Balance rules:

* Gear should usually be damaged
* Gear drops should be unreliable
* Farming Crossed should not be the best way to get loot

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Gear must work in-game and compile.

## Milestone 5 - Basic Block Breaking

Goal:
Add block breaking behavior while chasing.

Requirements:

Weak blocks break quickly:

* Dirt
* Sand
* Gravel
* Glass
* Leaves
* Wool
* Doors
* Trapdoors
* Fence gates

Medium blocks take longer:

* Planks
* Fences
* Logs
* Cobblestone
* Bricks
* Terracotta

Archetype rules:

Scattered Crossed:

* Can break weak blocks badly or randomly

Pack Crossed:

* Can break weak blocks while swarming

Hunter Crossed:

* Can break useful weak blocks while chasing
* Can open doors

Named Crews:

* Can use breacher-style behavior
* Can break doors, weak walls, farms, lights, bridges, boats, ladders, and escape paths

Balance rules:

* Do not instantly destroy bases
* Use timers
* Use delay based on block type
* Do not break protected blocks
* Do not break bedrock, obsidian, command blocks, or other unbreakable blocks

After finishing:

* Run `./gradlew build`
* Fix all compile errors
* Explain how to test block breaking

Completion requirement:
Block breaking must compile and work in a basic chase test.

## Milestone 6 - Trace Backend

Goal:
Add the backend for player Trace.

Trace meaning:
“How easy is this player to follow right now?”

Requirements:

* Store Trace per player
* Increase Trace from sprinting
* Increase Trace from taking damage
* Increase Trace from fighting
* Increase Trace from killing mobs
* Increase Trace from mining
* Increase Trace from repeated activity in one region
* Decrease Trace from sneaking
* Decrease Trace from walking slowly
* Decrease Trace from swimming
* Decrease Trace during rain
* Decrease Trace from stillness
* Do not add magical GPS tracking

Useful classes:

```text
pressure/TraceManager.java
pressure/PlayerTraceData.java
```

Do not add:

* HUD
* Heat
* Disturbance
* Hunting parties

Add command support:

```text
/crossednomad pressure
```

For now, it should show:

* Player Trace

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Trace must update and `/crossednomad pressure` must show it.

## Milestone 7 - Heat Backend

Goal:
Add chunk-based Heat.

Heat meaning:
“How unsafe has this place become?”

Requirements:

* Store Heat per chunk
* Save Heat with the world
* Load Heat after restart
* Increase Heat from block placing
* Increase Heat from block breaking
* Increase Heat from beds
* Increase Heat from chests and barrels
* Increase Heat from furnaces
* Increase Heat from torches and bright light
* Increase Heat from farms
* Increase Heat from repeated sleeping
* Increase Heat from kills nearby
* Heat decays slowly when the area is abandoned

Useful classes:

```text
pressure/HeatManager.java
pressure/ChunkHeatData.java
```

Update command:

```text
/crossednomad pressure
```

It should now show:

* Player Trace
* Current chunk Heat

Add commands:

```text
/crossednomad heat get
/crossednomad heat set <amount>
/crossednomad heat add <amount>
/crossednomad heat clear
```

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Heat must save, load, decay, and show in the debug command.

## Milestone 8 - Server-to-Client Sync and HUD

Goal:
Add synced Trace and Heat HUD indicators.

Requirements:

* Sync player Trace from server to client
* Sync current chunk Heat from server to client
* Add subtle HUD indicators for Trace and Heat
* Keep HUD near normal survival HUD
* Do not make it too large

HUD colors:

* Gray = low danger
* Yellow = noticeable
* Orange = risky
* Red = dangerous

Files may include:

```text
client/CrossedNomadHud.java
network/PressureSyncPacket.java
```

After finishing:

* Run `./gradlew build`
* Fix all compile errors
* Explain how to test HUD updates

Completion requirement:
HUD must compile and show real synced values.

## Milestone 9 - Disturbance Backend

Goal:
Add Disturbance as a temporary local danger spike.

Disturbance meaning:
“Something loud or chaotic happened here recently.”

Requirements:

* Store Disturbance per chunk
* Save Disturbance with the world
* Decay faster than Heat
* Increase from explosions
* Increase from large fights
* Increase from animal deaths
* Increase from villager deaths
* Increase from bells ringing if possible
* Increase from raids later
* Increase from many mobs dying nearby

Useful classes:

```text
pressure/DisturbanceManager.java
pressure/ChunkDisturbanceData.java
```

Update command:

```text
/crossednomad pressure
```

It should show:

* Player Trace
* Current chunk Heat
* Current chunk Disturbance
* Danger level

Add commands:

```text
/crossednomad disturbance get
/crossednomad disturbance clear
```

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Disturbance must update, decay, save, and show in debug output.

## Milestone 10 - Heat-Based Hunting Parties

Goal:
Add hunting parties that respond to high Heat.

Requirements:

* Hunting parties spawn only when Heat is high enough
* Hunting parties have cooldowns
* Do not spawn directly inside the player’s base
* Do not spawn directly in front of the player
* Prefer spawning outside player view
* Spawn at a fair distance from the player
* Move toward high-Heat chunks
* Search before fully detecting the player
* Fully aggro only after seeing or hearing the player

Heat behavior:

Cold:

* No hunting party

Noticed:

* Small Scattered group

Watched:

* Pack group

Hunted:

* Hunter group

Marked:

* Named Crew or mixed group

After finishing:

* Run `./gradlew build`
* Fix all compile errors
* Explain how to test hunting parties

Completion requirement:
Hunting parties must spawn fairly and compile.

## Milestone 11 - Hunter Tracking

Goal:
Make Hunter Crossed investigate signs of player activity.

Requirements:

Hunters should investigate:

* High-Trace players
* High-Heat chunks
* Recent block placing
* Recent block breaking
* Recent kills
* Fires and lights
* Beds
* Chests and barrels
* Farms
* Repeated routes

Important rules:

* No magical GPS
* Hunters search areas and clues
* Hunters can lose the trail
* Rain and rivers should reduce tracking strength
* Mountains, deserts, snow, and bad terrain should affect pursuit

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Hunters must search based on activity, not exact player coordinates.

## Milestone 12 - Named Crew System

Goal:
Add early leader-led Named Crew behavior.

Requirements:

Named Crews should have:

* Leader
* Scouts
* Breachers
* Ranged users
* Shield users
* Group focus
* Better tracking
* Better raid behavior later

Leader behavior:

* Keeps group focused
* Reduces infighting
* Improves tracking
* Improves pursuit
* If leader dies, the crew may collapse into chaotic packs

Do not add full raids yet.

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Named Crew role system must compile and work in a basic test.

## Milestone 13 - Group Cohesion

Goal:
Add group cohesion and collapse behavior.

Requirements:

Groups can lose cohesion if:

* Exhausted
* Hungry or stuck for too long
* Frustrated
* Leaderless
* Injured
* Unable to reach target
* Weather or terrain disrupts pursuit

Low cohesion can cause:

* Infighting
* Members wandering off
* Attacking animals instead of tracking
* Fighting over loot
* Abandoning injured members
* Splitting into smaller packs

Leader effect:

* Leaders slow cohesion loss
* Leader death causes major cohesion loss

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Cohesion must affect group behavior and compile.

## Milestone 14 - Early Raid Events

Goal:
Add early raid behavior against villages and high-Heat player areas.

Potential targets:

* Villages
* Abandoned villages
* Player bases
* Farms
* Roads
* Docks
* Bridges
* Nether portal hubs

Raid behavior:

* Break doors
* Smash crops
* Ring bells
* Chase villagers
* Kill livestock
* Destroy beds
* Break workstations
* Ruin torches and campfires
* Linger in wrecked places

Rules:

* Keep raids rare
* Keep raids fair
* Do not delete entire bases instantly
* Use cooldowns
* Do not spawn raids constantly

After finishing:

* Run `./gradlew build`
* Fix all compile errors
* Explain how to test raids

Completion requirement:
Simple raids must work without destroying performance.

## Milestone 15 - Config System

Goal:
Make the mod configurable.

Config options:

* Crossed spawning enabled
* Spawn rates by archetype
* Max group size by archetype
* Block breaking enabled
* Door opening enabled
* Trace enabled
* Heat enabled
* Disturbance enabled
* Trace gain values
* Trace decay rates
* Heat gain values
* Heat decay rates
* Disturbance gain values
* Disturbance decay rates
* Hunting party enabled
* Hunting party cooldown
* Hunting party spawn distance
* Max hunting party size
* Raid events enabled
* HUD enabled

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Config must load, save, and affect gameplay.

## Milestone 16 - Polish and Testing

Goal:
Clean up the prototype.

Implemented final pass:

* Removed the project Gradle resource-processing deprecation warning and custom-entity data-fixer startup errors.
* Normalized target priority so players always outrank revenge, villagers, golems, and animals.
* Added bounded path-failure and no-progress handling for investigations, searches, breaches, and organized objectives.
* Limited consecutive breach damage and added a recovery delay while preserving protection checks.
* Replaced the independent legacy bridge/build/breach decisions with one bounded server-side weighted-A* terrain planner and executor that composes MOVE, OPEN, BREAK, PLACE_BRIDGE, PLACE_STEP, and true PILLAR_UP actions.
* Natural loaded navigation remains preferred. Immediate path safety checks use the actor-to-first-node transition plus a cached six-node horizon, allow permitted doors/water/waterlogged support, stop unsafe cliff drops before movement, and keep strict three-dimensional melee endpoint validation separate from route safety.
* Added exact action revalidation, source centering, dynamic-body checks, clear-before-place ordering, opened-door-to-pillar removal, learned failed edges, no-progress timeouts, renewable build/break recovery, server-only action claims, and group route leases.
* Added loaded-only staged continuation proofs for turns, wide detours, delayed rises, descending bridges, descending tunnels, bridge-to-breach landings, bridge-to-pillar routes, and pillar-to-lateral roof access. Protected corners, isolated islands, unloaded continuations, and known failed future actions cannot authorize partial modifications.
* Bounded A* expansions, generated states, fallback candidates, proof work, and route allocation. Even extreme persisted coordinates allocate at most the configured/capped horizon, and a shared server-tick gate permits at most four new terrain planner calls per tick.
* Changed placement budgets to renewable per-entity bursts: Scattered `4`, Pack `8`, Hunter `16`, Named Crew `16`, and Named Crew Breacher/leader `24`; one block recovers every `600` grounded, dry ticks and required budget/recovery state persists in NBT.
* Breaches retain the configurable consecutive-block recovery, clear only useful body/access cells, reject disabled zero-speed break tiers, and preserve all loaded-chunk, world-border, build-limit, `mobGriefing`, block-entity, protected-tag, and hazardous-fluid checks.
* Partial paths no longer count as successful investigations; warning/activity/search retries remain cooldown-gated; non-live hunt/raid/rejoin/search paths now share the immediate cliff-safety validation; and moved or vanished live targets cancel stale destructive work.
* Added loaded-chunk, generated-structure, and solid-roof rejection for hunt and raid event spawns.
* Persisted and cleaned raids, party identity, last-known searches, village investigations, villager conversions, ranged ammo, and cohesion state with old-world defaults.
* Enforced configurable active hunt and raid limits.
* Hardened malformed, missing, partial, non-finite, and cross-field config validation.
* Kept `/crossednomad pressure` player-accessible and restricted debug/mutation/event commands to permission level 2.
* Added missing spawn-egg item models and verified common/server startup has no client-only class failure.

Verified on 2026-07-01:

* Java 21 clean build, test task, and normal build pass without the previous project deprecation warning.
* Fresh dedicated world starts and stops cleanly.
* A copied existing Prism world starts, saves, and stops cleanly; the original world was not modified.
* Missing, malformed, and partial configs regenerate or normalize safely.
* Peaceful, Easy, Normal, Hard, `doMobSpawning=false`, and `mobGriefing=false` were exercised.
* Entity NBT, active raid state, Heat, and Disturbance survived save/reload checks.
* Integrated-client checks covered HUD/commands, distinct archetypes, active event caps, raid cleanup commands, spectator mode, dimension change, death/respawn, and logout.
* Focused build/break arenas verified zero block consumption on an existing staircase, finite construction against a five-block tower, a clean mid-build retarget bridge that preserved the old stair, and a two-block body breach without damage to the unnecessary third block.
* Sealed-partition chases verified that a Hunter used an available side opening without breaking the wall, `mobGriefing=false` prevented all breach damage, and protected obsidian remained intact.
* A three-Hunter breach verified shared feet/head claims, accelerated cooperation, and immediate chase handoff once the opening became traversable; the focused server log contained no mod errors or repeated exceptions.

Follow-up verified on 2026-07-09:

* Java 21 `clean build --warning-mode all` passed after the terrain, bridge, breach, search, and config-log follow-up changes. This historical note predates the current JUnit and Fabric GameTest suites described below.
* The dedicated development server started on `127.0.0.1:25565`, accepted permanent-day and `doMobSpawning=false` development gamerules, saved, and stopped cleanly with no Crossed exception or DataFixer warning.
* Missing config recreated the default file; a partial config filled all absent sections while retaining explicit overrides; malformed JSON recovered to defaults and emitted exactly one concise warning without a Gson stack trace. The original development config was restored byte-for-byte after the test.

Terrain/pathfinding follow-up verified on 2026-07-11 and 2026-07-12:

* The Java 21 test task now runs `61` real tests (`55` planner and `6` navigation) with zero failures. Coverage includes replay invariants, exact budgets, protection, unreachable and learned edges, natural detours, door/pillar action order, extreme coordinates, descending bridge/tunnel staging, mixed bridge/breach/pillar routes, and bounded path-safety helpers.
* Isolated dedicated-server arenas verified a four-block exact bridge, a nineteen-block renewable bridge, a useful one-by-two wall opening, staged deep tunneling, falling sand/gravel recovery, two-member same-crew bridge sharing, safe cliff bridging, target disappearance cleanup, protected bedrock refusal, Peaceful removal, and natural slabs/stairs/path/carpet/snow/hazard detours.
* New live arenas verified a controlled descending bridge, bridge-to-pillar-to-lateral access onto a three-wide protected roof after a known target moved, a preserved-water chase, permitted wooden-door traversal with no build consumption, and `mobGriefing=false` retaining the target without placing a block.
* The stressed composite arena remained below the server tick budget (the 200-tick planning/build sprint averaged `1.52 ms/tick`); ordinary water, door, and no-grief runs were below `0.5 ms/tick`. The isolated server log contained no Crossed exception, DataFixer error, repeated scan warning, or debug spam.
* Every isolated server run removed force-loaded chunks, saved all dimensions, and stopped cleanly. The temporary terrain-state probe used to diagnose target acquisition was removed before the passing source test run.

Mining/building follow-up verified on 2026-07-13:

* Fixed an early surface-water waypoint completion that could leave an actor just outside the next verified corridor cell and cause a deterministic replan loop. The four-case live water suite passed for shallow water, deep water, a raised bank, and a protected sealed barrier.
* Fixed construction through harmless small-flower ground cover without allowing arbitrary solid replacement. Forced one-cell shafts through short grass, fern, dandelion, and snow all replaced the starting cover and reached the top route.
* Fixed build-budget recovery being postponed for another full interval whenever an actor happened to be jumping at the exact recovery tick. A frozen-tick zero-budget arena proved no early mutation, two sequential `600`-tick recoveries, retained route state, and final escape.
* Dedicated-server safety checks passed for `mobGriefing=false`, reenabling construction, Peaceful removal without mutation, a breakable dirt control, and protected reinforced deepslate.
* Dedicated-server shape/state checks passed for an externally opened stale fence-gate plan, a normally opened gate, nondestructive slab/stair traversal, and an exact two-cell glass-pane breach.
* Contention checks passed with 16 same-party actors on a narrow bridge, 16 actors through a serialized drop, and four independent parties sharing one bridge. The stressed runs averaged approximately `1.05`, `0.45`, and `1.01 ms/tick` respectively.
* Generated stony-peaks replay exposed two bounded-planner regressions: altitude-weighted fallback rejection on long natural climbs, and capability-rich virtual edit branches exhausting the `320`-node cap before reaching a safe contour. Pure-natural horizontal progress is now accepted in bounded stages, and a position-only natural pass runs before mining/construction search without increasing the configured main-search cap.
* Scattered, Pack, Hunter, and Named Crew actors each reached persistent coordinate objectives across four generated mountain lanes. The final Named Crew replay completed `6000` exact ticks at approximately `0.44 ms/tick`; the restored test world was cleaned, un-force-loaded, saved, and stopped normally.
* The final-code contention replay placed 16 persistent Named Crew actors across the same four generated mountain lanes. All `16/16` retained their entities and reached their coordinate objective; the `6000`-tick sprint averaged approximately `1.00 ms/tick`, the log remained free of exceptions, overload warnings, repeated planner failures, and terrain-debug spam, and the world was restored, saved, and stopped normally.
* Added a direct ravine regression: even with a sufficient bridge budget and a shorter bridge shortcut, a fully loaded natural bank route reaches the objective with zero placements, breaks, or other world-modifying actions.
* Four parallel dedicated-server ravines verified Scattered, Pack, Hunter, and Named Crew actors all used the bank route while retaining their exact `4`, `8`, `16`, and `16` build budgets. The `2000`-tick concurrent run averaged approximately `0.29 ms/tick` and a filtered scan across all four gaps found zero cobblestone.
* A frozen-tick bridge-only pursuit committed one of five blocks before its villager target was removed. The next `200` exact ticks placed no stale continuation and left the budget at `15`.
* A loaded protected-obstruction stress ran 16 simultaneous Hunter investigations past their natural deadline. All `16/16` cleared investigation and party identity, preserved their full build budgets, and left the protected volume unchanged; the `5000`-tick run averaged approximately `2.41 ms/tick` and the server log remained clean.
* Goal-registration audit confirmed `CrossedTerrainAccessGoal` is the sole registered mining/construction authority. Its priority-3 `MOVE`/`LOOK` ownership prevents lower-priority melee, investigation, cohesion, and ranged-reposition goals from racing an active terrain plan; swimming retains `JUMP`, and higher-priority door changes are execution-time revalidated.
* Paired live underfoot trapdoor shafts passed for both a normally closed hatch and an externally opened hatch. Both Hunters performed the bounded three-block drop, reached the lower objective with all `16` build blocks, and preserved the open trapdoors; the exact `500`-tick replay averaged approximately `1.96 ms/tick`.
* The trapdoor setup produced one vanilla overload warning while synchronously generating newly force-loaded chunks before actor stepping. The exact replay produced no further warning or exception; the generation warning is retained in the report rather than attributed to AI performance.
* A post-functional JFR replay exercised `40` persistent actors for `12000` exact ticks: `16` natural ravine-route actors, `8` shared bridge builders, and `16` actors repeatedly evaluating a protected unreachable route. Natural and bridge objectives completed `16/16` and `8/8`; no protected route falsely completed, the `150`-block protected wall remained intact, and bridge contention produced one useful `6`-block shared crossing. The replay averaged approximately `3.51 ms/tick`.
* The profile traced the largest mod-controlled allocation source to boxed packed-block positions in per-plan world caches and empty virtual edit overlays. The cache keys now use fastutil primitive-long maps and empty overlays short-circuit before boxing. In the paired `40`-actor captures, sampled `Long.valueOf` allocation pressure fell from `30.17%` to `6.28%`, while total GC pause time fell from `623 ms`/`69` pauses to `244 ms`/`40` pauses. The remaining leading allocation and CPU sites are vanilla path-node, chunk scheduling, collision, and registry lookups; the residual non-empty overlay boxing was intentionally left alone because removing it requires a broad planner-state representation change.
* Profile setup emitted one vanilla overload warning while synchronously force-loading `60` chunks before actor stepping. Warmup and the measured replay produced no additional overload warning, exception, repeated planner failure, or terrain-debug spam; all temporary actors, blocks, and force-load tickets were removed before the server was saved and stopped.
* Java 21 automated testing passes with `257` tests, zero failures/errors/skips, and no project deprecation warning. New coverage includes uphill natural staging, contour recovery, construction-branch crowding, closed-entry preference, strict radius/expansion bounds, natural ravine preference over an available bridge shortcut, backward-compatible raid lifecycle clocks, clamped restored member counts, and rejection of terminal/memberless active-raid records.
* Older or partial raid NBT no longer interprets missing lifecycle clocks as tick zero. Missing state-start, progress, target-seen, nearby-player, and loaded-member clocks now conservatively use the saved raid start tick, while a missing alive count uses the saved membership size. This prevents valid old-world raids from ending immediately as unreachable or abandoned after reload.
* A live hunting-party persistence replay saved and restarted four Hunters during one shared terrain assignment. The exact party UUID, target, deadline, and all four entities survived; `4/4` then completed a single seven-block bridge at approximately `1.94 ms/tick`. Forced expiry removed both target and party identity from every surviving actor, and both server logs were free of exceptions, overload warnings, planner failures, and terrain-debug spam.
* Added an isolated Fabric GameTest source set to the normal `build` gate. Forty-four server-authoritative entity tests pass: shared bridging, target loss and live-target invalidation, 16-actor same-party and four-party serialization, finite vertical pillaring, zero-budget recovery, `mobGriefing` suppression/resumption, three real-`WATER_EXIT` cases, irregular slab/stair detour preference, dynamic shared breaching, staged falling-block recovery, fluid-unsafe gravity refusal, stale gate, trapdoor, and bridge-support recovery, ordinary paired-door traversal, Peaceful removal before mutation, and protected-obstruction refusal. The two large contention fixtures track all sixteen actors monotonically across an open five-cell chasm, verify one three-to-five-support route with no parallel construction or escape pillar, and account for every spent support; this caught and fixed same-party push suppression persisting into post-build movement. The finite-pillar fixture proves a sealed shaft exits with exactly three supports plus its existing ledge step, no off-column blocks, and exact budget use. The dynamic fixture inserts its wall only after three same-party Hunters are moving, then verifies one exact opening and complete party traversal. The sand/gravel fixture observes a falling block settle into the head cell, preserves the usable dirt step, clears the consequential obstruction in bounded replanned stages, and crosses without construction; its adjacent-water variant remains entirely unchanged for `700` ticks. A stone support inserted during active placement windup is preserved, completes the stale action without budget use, and leaves exactly two remaining supports for the Hunter. Dimension transfer plus spectator, creative, death, and server-side removal fixtures cancel uncommitted construction, clear the invalid target, release route ownership, and spend no budget. A same-party owner/follower fixture invalidates the elected builder while the follower is verifiably yielding, then confirms the obsolete route disappears and both immediately accept a new reachable target. Openable fixtures verify that external windup changes preserve gates and trapdoors, irreversible hatch descent lands safely, and vanilla door-aware navigation retains ownership when it can solve the route. Peaceful removes the hostile actor before terrain or budget changes, while a sealed reinforced-deepslate barrier survives `700` ticks without clipping or fallback construction.
* The GameTest fixtures use `spawnEntity` so production goals remain registered, explicitly seed the normal initialized build budget, and use a raised deep-gap arena that cannot be bypassed below the bridge. This avoids false idle, recovery-stall, and shallow-gap results from Minecraft's goal-clearing `spawnMob` test helper and the empty-template floor.
* The repeatable entity gate now includes a controlled four-column descending bridge. The Hunter must perform a real multi-level descent, retain its live target, preserve both platforms, create no side support or pillar, and spend exactly one build-budget unit per placed support.
* The repeatable entity gate now also composes bridge, pillar, and lateral roof access against a server-side survival-player target. A Named Crew Breacher uses one staging column beside an indestructible facade, reaches and holds the roof, preserves every source/facade/roof block, and accounts exactly for every support placed.
* Java 21 `clean build --warning-mode all` passes with `257/257` JUnit tests and `19/19` GameTests. Two additional independent `runGameTest` replays also passed `19/19` after the contention fixture and push-suppression fix. The clean GameTest runner generates its EULA and minimal server properties before startup; its final log is checked for mod errors, exceptions, DataFixer lines, and repeated debug spam. One vanilla startup `Can't keep up` line can occur while the framework begins its first isolated batch and is documented rather than hidden. GameTest classes and the test mod descriptor are absent from the production JAR.

Not claimed as verified:

* True two-client multiplayer behavior
* Third-party protection-mod compatibility
* A production-duration natural-spawn soak or comprehensive entity-level automated GameTest suite (forty-four entity GameTests now additionally cover shallow/deep water escape, a two-level raised bank, natural slab/stair detour preference, dynamic shared breaching, finite pillaring, same-party and cross-party 16-actor bridge contention, owner/follower invalidation handoff, external support completion, falling-block/fluid safety, door/gate/trapdoor execution, target dimension/mode/death/removal invalidation, Peaceful suppression, and protected-obstruction refusal; the controlled `40`-actor/`12000`-tick JFR profile passes)
* Client-observed visual confirmation of the server-verified bridge, pillar, weak/medium breach, and natural-terrain pursuit cases

The config file, defaults, command permissions, manual checklist, and remaining TODOs are documented in `DESIGN.md`.

Terrain/runtime follow-up verified on 2026-07-21:

* Traced intermittent bridge, budget, door, trapdoor, and detour freezes to the tiny `EMPTY_STRUCTURE` GameTest ticket footprint: actors stopped receiving entity ticks exactly at randomized 16-block boundaries. Test-only pursuit corridors now use bounded, reference-counted forced chunks and remove every ticket in the test finalizer; production AI does not force-load chunks.
* Three consecutive randomized `21/21` terrain runs passed after the fixture repair. Added a bounded direction-changing bridge between diagonal platforms, a bridge that composes into a monotonic two-level constructed ascent, a bridge-to-breach pursuit that spends exactly four supports and mines only the required two-block opening, live attachment protection, a six-break three-column natural tunnel crossing breach recovery, coordinate-only hunt and raid bridges, a loaded natural detour around a damaging magma field, and damage-free escape from a three-block-deep powder-snow bed without building or terrain damage. Two protected-future runtime cases prove that rolling feasibility rejects every earlier tunnel break and rejects blind bridging to a natural island when the loaded continuation is a sealed protected dead end; neither spends budget or changes terrain. A sixteen-Hunter combined contention fixture drains every actor to zero supports, then proves one shared route retains ownership across paced recovery, commits supports individually, and carries the whole party across without parallel construction. Live objective-drift fixtures move the same valid target to reachable terrain during placement and break windups: the bridge cancels before commit, while exactly one already-claimed break may finish before the remaining stale breach is discarded; both retain pursuit without budget loss or fallback construction. Dimension transfer plus spectator, creative, death, and server-side removal fixtures cancel uncommitted construction and release the obsolete route without moving the Hunter, modifying terrain, or consuming budget. A same-party invalidation fixture proves that a follower already yielding to an elected builder is released with that route and that both immediately accept a replacement pursuit. An external stone support inserted during a live placement windup is preserved and completes that action without budget use; the Hunter then builds only the two missing supports and crosses. Live breach and hunt/raid bridge runs also verify that mining and placement publish server hand-swing state. The `mobGriefing` regression revokes authorization during an active placement windup, proves that no block or budget is committed, and then completes after restoration; the current expanded runtime gate passes `50/50`.
* The Java 21 unit gate passes `286/286` tests with zero failures, errors, or skips. The expanded unit coverage includes villager-conversion rule cancellation and UUID deduplication, multi-party active-map cleanup, and persisted confirmed raid-member deaths that do not confuse unloaded entities with casualties.
* Existing-world and isolated fresh-world dedicated servers both reached `Done`, accepted `stop`, saved every dimension, and left no server process. The fresh test used `m16-fresh-runtime-20260721`; `run/server.properties` was restored to `level-name=world` afterward.
* A JFR-instrumented 23-test stress replay passed before the hunt/raid additions. No Crossed terrain planner/executor method appeared among sampled hot methods; one production Crossed sample was in crew cohesion. Startup/chunk serialization dominated allocation, and the server thread averaged about `2.9%` CPU over the whole capture.
* Client-observed movement/animation jitter and true two-client synchronization remain unverified and keep Milestone 16 open.

Final-polish category pass verified on 2026-08-08:

* `50/50` server-authoritative Fabric GameTests pass. The six added cases cover unreachable coordinate-hunt expiry and identity release, successful village-warning search release, exact one-shot ammunition exhaustion, full warmup reset after line-of-sight loss, live villager fear movement, and cleanup of sixteen members across four simultaneous raid assignments.
* Ranged tests prove a one-shot Crossed creates exactly one projectile, cannot fire after ammunition reaches zero, cannot fire through reinforced deepslate, and cannot reuse any pre-obstruction warmup progress.
* Villager conversion scheduling and NBT restoration use one tested UUID-deduplicating queue insertion function. Peaceful, `doMobSpawning=false`, exact expiry, post-expiry, duplicate UUID, and distinct UUID behavior are automated. The full dedicated-server death-to-spawn flow also passed: ten Hunter-attributed adult-villager deaths produced zero immediate conversions and seven delayed converted Scattered.
* Active hunting-party cleanup is tested across loaded, unloaded, expired, and eight simultaneous independent party IDs. A live sixteen-member/four-raid fixture proves raid IDs, party IDs, leader links, leader roles, coordinate objectives, and terrain plans all release without block or budget changes.
* A dedicated existing-world restart ran a mixed `16`-Crossed protected-enclosure soak. The cloned `41 x 12 x 41` arena comparison remained unchanged, the enclosed villager survived, the uniquely tagged count remained exactly `16/16`, no breach-failure marker fired, and the server saved and stopped with exit code `0`.
* Dedicated and GameTest logs contain no Crossed exception, DataFixer error, overload warning, repeated planner warning, or terrain-debug spam. The only warning is an external malformed Cloudflare WARP library-path entry in the host environment.
* An AFK-client dedicated-server pass verified Video Settings stability, command-created hunt cleanup, active-player pursuit, exact dirt and cobblestone body-height breaches, bridging, pillaring, ordinary-route preference, protected terrain, spectator cleanup, and an Overworld/Nether round trip.
* A command-created raid exposed an actual lifecycle bug: `ServerWorld#getEntity(UUID)` returns only loaded entities, so the old death threshold ended the raid as its members crossed simulation boundaries. Raids now persist explicit confirmed-death UUIDs from the server death event; unloads use the existing no-loaded-raider grace and never count as casualties. `286/286` unit tests and `50/50` GameTests pass after the fix. The corrected live replay also passed: five members and their leader survived natural-terrain approach beyond the former failure point, the raid transitioned from `APPROACHING` to `ATTACKING`, and the stop command cleared `5/5` raid IDs and objectives.

Organized remaining parts:

1. Client visuals: HUD, hand animation, jitter, and synchronization judgement.
2. Active-player transitions: interactive logout and death/respawn.
3. Terrain: server behavior passes; plain stone remains intentionally outside breakable tags.
4. Events: complete; post-fix hunt and raid approach/end/cleanup passed live.
5. Persistence: automated gates pass; verify the new raid death set across one live save/reload.
6. Final: true two-client test, third-party protection mod, legacy-source decision, clean build, and Prism JAR deployment.

After finishing:

* Run `./gradlew build`
* Fix all compile errors

Completion requirement:
Prototype 0.1.0 should be playable and testable.

## Codex Prompt Template for Each Milestone

Use this prompt format when asking Codex to work:

```text
Read DESIGN.md and CODEX_TASKS.md.

Implement only Milestone [NUMBER]: [MILESTONE NAME].

Rules:
- Do not implement future milestones.
- Keep the solution simple and working.
- Do not use Forge.
- Do not use NeoForge.
- Use Fabric 1.21.1 and Java 21.
- Run ./gradlew build.
- Fix all compile errors.
- Report changed files.
- Report anything stubbed or unfinished.
```

## Current Status Checklist

* [x] Milestone 1 - Project Setup
* [x] Milestone 2 - Basic Crossed Entity
* [x] Milestone 3 - Four Archetypes
* [x] Milestone 4 - Archetype Gear
* [x] Milestone 5 - Basic Block Breaking
* [x] Milestone 6 - Trace Backend
* [x] Milestone 7 - Heat Backend
* [x] Milestone 8 - Server-to-Client Sync and HUD
* [x] Milestone 9 - Disturbance Backend
* [x] Milestone 10 - Heat-Based Hunting Parties
* [x] Milestone 11 - Hunter Tracking
* [x] Milestone 12 - Named Crew System
* [x] Milestone 13 - Group Cohesion
* [x] Milestone 14 - Early Raid Events
* [x] Milestone 15 - Config System
* [ ] Milestone 16 - Polish and Testing (Java 21 build/deployment gate passes; client-visible jitter/animation and true multiplayer remain pending)
