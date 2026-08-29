# Crossed Nomad - Design Document

## Project Target

* Minecraft Java: 1.21.1
* Mod loader: Fabric
* Language: Java 21
* Prototype version: 0.1.0
* Mod name: Crossed Nomad
* Mod ID: crossed_nomad

## Core Idea

Crossed Nomad is a harsh Minecraft survival-horror mod about staying mobile, staying quiet, and avoiding hostile roaming groups.

The player is not meant to build one safe base and live there forever. Beds, farms, chests, lights, villages, furnaces, roads, bridges, docks, Nether portals, and repeated activity all create signs that hostile groups can follow.

The horror should be systemic instead of graphic. The mod should feel disturbing because the world reacts to comfort, routine, settlement, noise, and signs of life.

## Main Survival Fantasy

The world is no longer safe to settle in.

If the player stays too long, makes too much noise, builds too much, uses too much light, sleeps too often, farms too openly, or leaves obvious signs of activity, the Crossed begin to notice.

Survival should become nomadic:

* Hidden camps
* Buried supplies
* False trails
* Quiet travel
* Careful movement
* Decoy bases
* Knowing when to abandon everything

The player should survive through choices, not just combat.

## Tone and Content Rules

The mod should be scary, harsh, and chaotic, but still Minecraft-friendly.

Rules:

* No extreme gore
* No sexual content
* No direct copying of comic storylines
* No real-world hateful symbols
* Keep visuals blocky and Minecraft-styled
* Horror should come from behavior, pressure, and danger systems

## Core Hostile Mob: The Crossed

The Crossed are hostile human-like mobs. They are not just stronger zombies. They are chaotic, destructive, sometimes organized, and dangerous because they make the world remember where the player has been.

General rules:

* They do not burn in daylight.
* They are hostile to players.
* They are hostile to villagers.
* They are hostile to wandering traders.
* They are hostile to iron golems and snow golems.
* They can attack animals.
* They can use weapons and armor.
* Their gear should usually be damaged.
* Farming Crossed should not become the best way to get loot.

## Crossed Archetypes

### 1. Scattered Crossed

The most common and weakest type.

Purpose:
Scattered Crossed make the world feel unsafe. They are dangerous early, but not meant to be smart.

Behavior:

* Wander around without long-term planning
* Chase noise, light, animals, villagers, and players
* Rush targets directly
* Bad at tracking
* Bad at coordination
* Easy to distract
* May break random weak blocks
* Does not use smart group tactics

Gear:

* Fists
* Sticks
* Wooden tools
* Stone tools
* Stone swords
* Stone axes
* Rare leather armor

Stats goal:

* Low health
* Low damage
* Slightly faster than a zombie
* Common spawn

### 2. Pack Crossed

Loose groups of Crossed.

Purpose:
Pack Crossed are dangerous because of numbers, not strategy.

Behavior:

* Spawn in small groups
* Swarm obvious targets
* Alert nearby Pack members
* Chase players, villagers, animals, lights, and noise
* Still not very smart
* Same basic intelligence as Scattered Crossed
* Slightly more dangerous because they move together

Gear:

* Stone tools
* Stone weapons
* Iron tools sometimes
* Leather armor
* Chain armor sometimes
* Occasional shields

Stats goal:

* Low to medium health
* Low to medium damage
* Small group sizes
* Common to uncommon spawn

### 3. Hunter Crossed

Rare smarter trackers.

Purpose:
Hunter Crossed should make the player feel hunted without using unfair magical GPS.

Behavior:

* Follow signs of player activity
* Investigate fires
* Investigate lights
* Investigate broken blocks
* Investigate placed blocks
* Investigate beds
* Investigate chests and barrels
* Investigate farms
* Investigate kills
* Investigate repeated travel routes
* Open doors
* Break weak blocks while chasing
* Retreat briefly if badly hurt
* Regroup with nearby Hunters
* Track recent player activity instead of exact player position

Gear:

* Iron swords
* Iron axes
* Crossbows
* Shields
* Chain armor
* Iron armor

Stats goal:

* Medium health
* Medium damage
* Better armor
* Bigger groups than Packs
* Rare spawn

### 4. Named Crews

Very rare leader-led groups.

Purpose:
Named Crews are the nightmare scenario. They should feel like roaming disasters.

Behavior:

* Organized group attacks
* Track players over time
* Raid intelligently
* Use scouts
* Use breachers
* Use ranged crossbow users
* Use shield users
* Use a leader
* Attack bases and villages
* Destroy important survival infrastructure
* Become long-term threats if not dealt with
* Collapse into chaos if the leader dies

Possible roles:

* Scout: looks for trails and signs of activity
* Breacher: breaks doors, weak walls, fences, and escape paths
* Ranged: uses bows or crossbows and hangs back
* Shield user: pushes forward and protects others
* Leader: keeps group focused and improves tracking

Gear:

* Iron weapons
* Iron axes
* Crossbows
* Shields
* Iron armor
* Rare diamond gear
* Distinctive leader gear

Stats goal:

* High health
* High damage
* Good armor
* Large group sizes
* Very rare spawn

## Trace, Heat, and Disturbance

The mod has three main danger systems.

### 1. Trace

Trace is personal to each player.

Meaning:
“How easy is this player to follow right now?”

Trace should rise when the player is loud, injured, careless, or repetitive.

Trace increases from:

* Sprinting
* Being injured
* Fighting
* Killing mobs
* Killing Crossed
* Mining
* Opening containers
* Moving carelessly
* Staying active in one region
* Repeatedly using the same routes

Trace decreases from:

* Rain
* Swimming or washing in water
* Sneaking
* Moving slowly
* Standing still
* Leaving the area
* Avoiding repeated routes

Important rule:
Trace must not give enemies magical GPS. It should make smarter Crossed investigate recent trails, last known areas, routes, and activity points.

### 2. Heat / Attention

Heat is local to chunks or areas.

Meaning:
“How unsafe has this place become?”

Heat rises when the player settles, builds, farms, stores items, lights areas, sleeps, or creates obvious signs of life.

Heat increases from:

* Beds
* Chests
* Barrels
* Furnaces
* Smokers
* Blast furnaces
* Bells
* Bright light
* Campfires
* Torches
* Lanterns
* Farms
* Villages
* Repeated sleeping
* Permanent bases
* Roads
* Bridges
* Boats
* Docks
* Nether portal hubs
* Block placing
* Block breaking
* Mob kills
* Villager deaths
* Iron golem fights

Heat decreases slowly when the area is abandoned.

### Heat Levels

#### Cold

Low or no danger.

Effects:

* Normal spawns
* No special tracking
* No hunting party

#### Noticed

The area has signs of life.

Effects:

* Slightly increased Crossed activity
* Scattered and Pack Crossed become more likely

#### Watched

The area is becoming unsafe.

Effects:

* Packs investigate the area
* Rare Hunter scouts can appear
* Crossed activity becomes more focused

#### Hunted

The area has become dangerous.

Effects:

* Hunter Crossed can move toward the area
* Crossed may attack weak walls, doors, fences, farms, and lights
* Hunting parties become possible

#### Marked

The area is a major danger zone.

Effects:

* Named Crews or large hunting parties can target the area
* Raids can happen near bases, farms, camps, villages, roads, docks, bridges, or portals
* Staying in the area should feel risky

### 3. Disturbance

Disturbance is a temporary loud event spike.

Meaning:
“Something chaotic happened here recently.”

Disturbance increases from:

* Explosions
* Large fights
* Village attacks
* Animal deaths
* Bells ringing
* Crossed raids
* Destroyed camps
* Many mobs dying in one area

Disturbance fades faster than Heat.

High Disturbance should attract nearby Crossed even if the player has low Trace.

## HUD

The player should have readable danger feedback.

Prototype HUD indicators:

* Trace
* Heat

Future HUD indicator:

* Disturbance, if needed

HUD colors:

* Gray = low danger
* Yellow = noticeable
* Orange = risky
* Red = hunters or crews may pick up the trail

The HUD should be small and subtle. It should help the player understand danger without filling the screen.

## Block Breaking

Crossed should be able to break blocks while chasing so the player cannot survive forever by hiding in a dirt hole.

### Weak Blocks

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

### Medium Blocks

Medium blocks take longer:

* Planks
* Fences
* Logs
* Cobblestone
* Bricks
* Terracotta

### Fortified Blocks

Fortified blocks take a long time or require special Crossed:

* Stone bricks
* Deepslate bricks
* Iron doors
* Custom reinforced barricades in future versions

### Archetype Block Breaking Rules

Scattered Crossed:

* Can break random weak blocks
* Bad at choosing useful blocks

Pack Crossed:

* Can break weak blocks while swarming
* Mostly breaks obvious obstacles

Hunter Crossed:

* Breaks useful weak blocks while chasing
* Can open doors
* Can target doors, trapdoors, fences, and glass

Named Crews:

* Use breachers
* Can destroy doors, weak walls, farms, lights, bridges, boats, ladders, and escape paths
* Should feel organized but not instantly delete bases

## Weapons and Gear

Crossed can use weapons and armor.

Gear should usually be damaged and unreliable.

Balance rule:
Farming Crossed should not become the best way to get strong loot.

### Gear by Archetype

Scattered Crossed:

* Fists
* Sticks
* Stone tools
* Stone swords
* Stone axes
* Rare leather armor

Pack Crossed:

* Stone tools
* Iron tools
* Leather armor
* Chain armor
* Occasional shields

Hunter Crossed:

* Iron swords
* Iron axes
* Crossbows
* Shields
* Chain armor
* Iron armor

Named Crews:

* Coordinated melee and ranged roles
* Crossbow users hang back
* Shield users push forward
* Axe users breach doors and weak walls
* Scouts look for trails
* Leaders carry distinctive gear

## Village and Structure Raids

Crossed should not only attack the player. They can attack the world.

Signature scene:
The player looks down from a hill and sees Crossed attacking a village, breaking doors, smashing crops, ringing bells, chasing villagers, killing livestock, and spreading chaos.

Potential raid targets:

* Villages
* Abandoned villages
* Pillager outposts
* Mineshafts
* Trail ruins
* Woodland mansions
* Desert temples
* Jungle temples
* Strongholds
* Ancient cities, carefully
* Ruined portals
* Player bases
* Farms
* Roads
* Docks
* Bridges
* Nether portal hubs

Possible structure states:

* Untouched
* Stalked
* Attacked
* Overrun
* Nesting
* Abandoned ruin

## Destruction Behavior

Crossed should sometimes destroy things even when it is not the smartest tactical move.

They may:

* Smash windows
* Break crops
* Tear down doors
* Ring bells
* Destroy beds
* Break workstations
* Kill animals
* Loot or wear stolen gear
* Ruin torches and campfires
* Linger in wrecked places
* Fight each other over loot or targets

Smart Crossed destroy more strategically:

* Beds
* Farms
* Food stores
* Torches
* Bridges
* Boats
* Ladders
* Chests
* Villager workstations
* Escape paths

## Pursuit Limits

Smart Crossed should not be magical GPS enemies.

They need limits:

* Stamina
* Hunger or supply state
* Exhaustion
* Injuries
* Lost scouts
* Weather disruption
* Terrain difficulty

Terrain and weather should matter:

* Deserts exhaust groups
* Mountains slow them down
* Rivers can break trails
* Storms can hide movement
* Snow and cold can hurt pursuit efficiency

Player strategy:
Do not just hide. Exhaust them, mislead them, cross bad terrain, move during storms, and force them to make mistakes.

## Group Cohesion

Unorganized Crossed groups should fall apart if exhausted, hungry, frustrated, leaderless, or stuck for too long.

Low cohesion can cause:

* Infighting
* Members wandering off
* Attacking animals instead of tracking
* Fighting over loot
* Abandoning injured members
* Splitting into smaller packs
* Killing one of their own

Smart leaders resist collapse longer.

Leader behavior:

* Keep the group focused
* Punish distracted members
* Kill or abandon weak members if the group is losing control
* Split the group if needed
* Stop the group from lingering when they should be tracking

If a leader dies:

* The crew may collapse into chaotic packs
* Members may scatter
* Tracking ability drops

## Player Counterplay

The player should survive through choices, not just combat.

Player tools and strategies:

* Move camps often
* Hide fires
* Use bedrolls instead of permanent beds if added
* Bury supplies
* Create hidden caches
* Use decoy camps
* Mask scent or Trace if items are added
* Travel in rain
* Cross rivers
* Avoid repeated routes
* Dismantle camps before leaving
* Fortify only when necessary
* Rescue or abandon villages
* Kill leaders to weaken crews
* Lead groups into harsh terrain

## Debug Commands

Prototype command:

```text
/crossednomad pressure
```

This should show:

* Player Trace
* Current chunk Heat
* Current chunk Disturbance
* Danger level
* Hunting party cooldown, if active

Future commands:

```text
/crossednomad heat get
/crossednomad heat set <amount>
/crossednomad heat add <amount>
/crossednomad heat clear
/crossednomad trace get
/crossednomad trace set <amount>
/crossednomad disturbance get
/crossednomad disturbance clear
```

## Data Storage

Trace:

* Stored per player
* Should persist through death if intended by config
* Should not reset randomly

Heat:

* Stored per chunk
* Should save with the world
* Should not reset after server restart

Disturbance:

* Stored per chunk
* Should save with the world
* Should decay faster than Heat

## Performance Rules

The mod should avoid expensive constant scanning.

Use events for:

* Block placing
* Block breaking
* Entity death
* Explosions
* Player ticks
* Sleeping
* Container use
* Entity damage

Rules:

* Do not scan huge areas every tick
* Decay Heat and Disturbance occasionally
* Process tracking logic in intervals
* Limit hunting party checks
* Make values configurable
* Prefer simple working systems before complex AI

## Prototype Priorities

Highest priority:

1. Make the mod compile cleanly.
2. Confirm Crossed spawn in a test world.
3. Confirm basic texture/model appears.
4. Confirm archetypes exist.
5. Confirm archetype-based weapons and armor work.
6. Confirm block breaking works.
7. Confirm Trace and Heat exist.
8. Confirm HUD appears.
9. Confirm `/crossednomad pressure` works.

Next feature steps:

1. Server-to-client sync for real Trace and Heat values.
2. Better natural spawning rules.
3. Hunter tracking based on player activity.
4. Village raid event.
5. Chunk-persistent Heat.
6. Group stamina.
7. Group cohesion and infighting.
8. Disturbance hotspots.
9. More Crossed textures and variants.
10. Named smart crews.

## Short Pitch

Crossed Nomad is Minecraft survival where settling down becomes dangerous.

The more the player behaves like a normal Minecraft player, the more evidence they leave behind.

The Crossed are not just stronger zombies. They are chaotic, destructive, sometimes organized, and dangerous because they make the world remember where the player has been.

## Milestone 16 - Final Polish Behavior

Milestone 16 is a stabilization pass over the existing systems. It does not add new archetypes, raids, pressure systems, or AI families.

Implemented final behavior:

* Player targets always have the best configured target priority. Revenge, villagers, golems, and animals cannot be normalized ahead of players.
* Investigations and searches require a fully reachable path before committing to it, retain that target through a bounded retry cooldown, and abandon unreachable work after bounded path failures or lack of progress instead of retrying every tick.
* Breaches stop after a configurable number of consecutive successful blocks and enter a recovery period even if the target moves along the same obstruction. Block entities, protected blocks, `mobGriefing`, and existing block-breaking restrictions still apply.
* One server-side weighted-A* terrain planner now composes ordinary walking, door opening, exact one-by-two mining, flat and turning bridges, rising/descending steps, and true vertical pillars. It prefers a safe loaded natural route and only modifies terrain when that route is stalled or unusable.
* `CrossedTerrainAccessGoal` is the only registered mining/construction goal. At priority `3` it owns `MOVE` and `LOOK` while executing a verified plan; melee, investigation, cohesion, and ranged-reposition goals cannot run those controls concurrently. Swimming retains `JUMP`, and the higher-priority door interaction is revalidated safely if it changes an entry before a terrain action commits.
* A bounded position-only natural pass runs before capability-rich mining/construction search. Pure-natural uphill stages may proceed when they make horizontal objective progress even if temporary altitude worsens the weighted score, and long contour routes are not crowded out by speculative virtual edits. Tight radius/node limits, loaded-only proof, closed-entry handling, and execution-time safety remain unchanged.
* All archetypes can bridge; Hunters and Named Crew members can also pillar. The renewable burst budget is Scattered `4`, Pack `8`, Hunter `16`, normal Named Crew `16`, and Named Crew Breacher/leader `24`. One block recovers every `600` ticks while grounded and out of water, and the remaining budget/recovery time persists in entity NBT.
* An overdue build-block recovery remains due until the entity reaches a grounded, dry tick. A wall jump or shove at the exact scheduled tick no longer postpones recovery by another full `600` ticks.
* Long work is staged only after a loaded-only continuation proof. Proofs cover turns, bounded wide detours, delayed rises under overhangs, descending bridges, descending tunnels, bridge-to-breach landings, bridge-to-pillar routes, and pillar-to-lateral roof access. A natural one-block island, protected future corner, unloaded continuation, or learned failed edge cannot authorize blind partial structure damage.
* Planner search, generated states, fallback candidates, continuation routes, and verification work all have explicit caps. Route generation truncates before allocation, including extreme saved coordinates, and at most four entities begin a planner call in one server tick.
* Every action is revalidated at execution time. Block clearing happens before a support is placed, an opened door can be removed before using its former cell as a pillar, placement requires source centering and an unoccupied future body, and stale/moved/disappeared targets cancel their destructive plan.
* Build and break plans survive configured resource recovery only while their exact objective remains valid. Failed actions are remembered for `1200` ticks, contention uses short server-only claims, and crew/party/raid members lease a shared modification corridor so they follow one useful opening instead of fighting over it. Same-group collision push suppression is limited to world-modifying actions; ordinary separation resumes during traversal so large groups drain through a completed choke instead of stacking indefinitely on its last support.
* Melee navigation validates the physical transition from the mob plus only the next six path nodes, with a ten-tick cache. Unsafe cliff drops are stopped before movement; permitted doors, water, water borders, waterlogged support, and safe partial paths remain usable. Strict three-dimensional melee endpoint checks prevent a path directly beneath an elevated target from suppressing terrain access.
* Non-live hunt, raid, rejoin, and search paths use the same immediate terrain-safety check. A safe route around a corner immediately hands control back to vanilla navigation, and builder yielding is disabled when terrain traversal or `mobGriefing` is disabled.
* Breaching clears only required body/access cells, honors the configurable three-block burst and recovery, and refuses block entities, protected blocks, hazardous fluids, unloaded chunks, world-border/build-limit violations, or zero-speed break tiers. Tall falling-block columns are consumed in bounded replanned stages rather than treated as permanently cleared virtual air.
* Construction may replace ordinary vanilla replaceable states and policy-approved `#minecraft:small_flowers`, but only after the same loaded-chunk, fluid, block-entity, attachment, protection, placement, Peaceful, and `mobGriefing` checks. This lets a forced pillar begin through harmless ground cover such as a dandelion without broadening replacement to solid terrain.
* Water-exit waypoints use a tighter arrival threshold than ordinary movement. An entity must enter the verified next water cell instead of completing a segment early and repeatedly replanning just outside the corridor.
* Hunting parties and raids are capped, respect cooldowns, use loaded chunks only, and reject generated-structure interiors and solid roofs when selecting event spawn positions.
* Ranged Crossed still require ammunition and line of sight. Losing sight clears the current ranged warmup.
* Delayed villager conversions are deduplicated and persisted. They do not run in Peaceful, with `doMobSpawning=false`, or through unloaded-chunk scans.
* Active raids, party identity, last-known searches, village investigations, ranged ammunition, and cohesion state use backward-compatible NBT or persistent-state defaults.
* Expired hunt, raid, search, breach, conversion, cohesion, cooldown, and activity state is cleaned without deliberately force-loading chunks.
* Malformed, missing, and partial configuration files fall back to validated values. Related limits such as spawn distance, target ordering, and raid pressure thresholds are normalized together.
* Common/server code has no client-only class dependency. Gameplay decisions and persistent state remain server authoritative.

### Configuration

The runtime configuration file is `config/crossed_nomad.json`. A missing or malformed file is replaced with validated defaults when the mod starts; a malformed file emits one concise recovery warning instead of a stack trace.

Important defaults:

* Player/villager/animal target priorities: `1`, `3`, `6`
* Maximum Heat and Disturbance: `1000`
* Hunting-party cooldown: `24000` ticks; spawn distance: `56` to `96` blocks
* Maximum active hunting parties: `3`
* Raid cooldown: `48000` ticks; maximum active raids: `2`
* Maximum consecutive breach blocks: `3`
* Breach recovery: `100` ticks
* Terrain plan radius/range: `12` horizontal, `8` vertical; expanded-node cap: `320`; action cap: `24`
* Renewable per-entity cobblestone burst budget: Scattered `4`, Pack `8`, Hunter `16`, normal Named Crew `16`, Named Crew Breacher/leader `24`
* Build-block recovery: one block every `600` ticks while grounded and out of water
* Terrain replan cooldown: `12` ticks; plan timeout: `240` ticks; maximum safe drop: `3`
* Named Crews enabled; ranged ammunition limits enabled; ranged leaders disabled
* HUD enabled for Trace, Heat, and Disturbance

Values outside their supported ranges, non-finite numeric values, missing objects, reversed hunt distances, target priorities that would outrank players, and raid thresholds above the configured pressure maxima are corrected during loading.

### Commands and Permissions

`/crossednomad pressure` is available to normal players and reports their Trace, current chunk Heat and Disturbance, hunt cooldown, and raid cooldown.

Permission level 2 is required for:

* `/crossednomad area`
* `/crossednomad cohesion`
* `/crossednomad debug on|off|toggle|status`
* `/crossednomad activity nearby`
* `/crossednomad hunt spawn|cooldown|clearcooldown`
* `/crossednomad raid start|status|stop`
* `/crossednomad heat get|set|add|clear`
* `/crossednomad disturbance get|set|add|clear`

### Short In-Game Test Checklist

* [x] Start a new integrated world and confirm all four archetypes render with distinct equipment and behavior roles.
* [x] Confirm the HUD and `/crossednomad pressure` display server values.
* [x] Save, leave, and reload the same chunk; confirm Heat and Disturbance remain.
* [x] Start the dedicated development server on `127.0.0.1`, run `save-all`, and stop it cleanly with no Crossed exception or DataFixer warning.
* [x] Start the dedicated server with missing, malformed, and partial `config/crossed_nomad.json` files; confirm defaults are recreated/merged, valid overrides survive a partial file, malformed input produces one concise warning, and the original config is restored after testing.
* [x] Confirm forced hunts stop at three active parties and forced raids stop at two active raids.
* [x] Confirm Peaceful and `doMobSpawning=false` reject forced raids.
* [x] Set `mobGriefing=false`, let a Crossed pursue through a glass enclosure, and confirm the glass remains.
* [x] Confirm an existing staircase is used without consuming build blocks, while a five-block tower still causes a Hunter to place a finite climb.
* [x] Move an elevated target during construction; confirm the Hunter retargets with a finite bridge/stair and leaves the old stair intact.
* [x] Confirm a sealed glass partition produces a feet-and-head opening without breaking the unnecessary third block or protected obsidian shell.
* [x] Confirm a Hunter routes through a side opening in a partition instead of breaking the nearer glass, without a repeated repath or exception in the log.
* [x] Confirm three Hunters coordinate on the same feet-and-head breach, then stop breaking when the opening becomes traversable.
* [x] Switch to spectator, change dimensions, die, respawn, and leave the world without a mod exception.
* [x] Run the Java 21 automated suite: `286` tests cover bounded search, executor state transitions, coordinator claims, turns, natural detours and uphill contour recovery, protected corners, learned failed actions, exact action/break limits, doors, water node families, bridges, stairs, pillars, deep and descending tunnels, falling-block envelopes, far coordinates, mixed bridge/breach/pillar routes, build-budget recovery, raid lifecycle persistence defaults, confirmed raid-member death persistence, villager-conversion policy/deduplication, active-party cleanup, and deterministic replay invariants.
* [x] Run the isolated Fabric GameTest source set from a clean build. Fifty server-authoritative entity tests verify shared bridging, target-loss and live-target invalidation cancellation, 16-actor same-party and four-party narrow-route serialization, finite vertical pillaring, zero-budget recovery, `mobGriefing` suppression/resumption, shallow/deep water escape, a two-level raised bank, irregular natural detours, dynamic shared breaching, staged sand/gravel settlement, refusal of fluid-unsafe falling columns, stale openable recovery, ordinary paired-door traversal, Peaceful removal before mutation, and sealed protected obstructions. Both 16-actor bridge fixtures track every member's passage monotonically across an open five-cell chasm, permit only the three-to-five shared-route supports actually required, reject off-route construction or escape pillars, and verify exact budget spending. The sealed shaft uses exactly three supports plus the existing ledge step, creates no branch or stair, and holds the upper route. The dynamic wall is inserted only after the party is moving and produces one exact body-height opening; the gravity fixture preserves a useful dirt step while consuming only the fallen head obstruction; the adjacent-water variant preserves every block and spends no construction budget. External gate/hatch changes during windup preserve the openables and resume safely, while ordinary navigation owns a usable door before terrain AI. An external stone support inserted during active bridge windup is preserved, completes that stale action for zero budget, and leaves only the other two exact supports for the Crossed to build. Dimension transfer plus spectator, creative, death, and server-side removal transitions during bridge windup cancel before mutation, clear the invalid target, and release the obsolete route. A same-party owner/follower fixture invalidates the elected builder's target while the follower is actively yielding, proves the shared route disappears before placement, and confirms both Hunters immediately accept a replacement pursuit. The Peaceful and protected fixtures perform no placement, spend no budget, and leave all protected terrain intact. Six final-polish regressions add unreachable hunt expiry, completed village-warning release, exact ranged-ammo exhaustion, line-of-sight warmup reset, live villager fear, and simultaneous cleanup of sixteen members across four raid assignments. GameTest classes/resources remain excluded from the production JAR.
* [x] In the isolated dedicated-server arena, verify a Hunter builds a controlled descending bridge, reaches the lower target, and leaves the side cells untouched.
* [x] Promote descending construction into the repeatable Fabric GameTest gate. The Hunter traverses a four-column multi-level descent, preserves both platforms, retains the live target, creates no side route or pillar, and spends exactly one build block per support.
* [x] In the isolated dedicated-server arena, acquire a target before it moves onto a broad protected roof; verify a Named Breacher keeps the target, bridges, pillars beside the roof, steps laterally onto it, and reaches melee range.
* [x] Promote mixed roof access into the repeatable Fabric GameTest gate. A Named Crew Breacher retains a server-side survival-player target, bridges to one owned staging column, pillars beside the protected facade, steps laterally onto the roof, preserves the entire structure, and spends exactly one budget unit per support.
* [x] Verify a safe river chase preserves the water, a permitted wooden door opens with zero build consumption, and `mobGriefing=false` leaves an otherwise required gap untouched while retaining the target.
* [x] Verify shallow-water escape, deep-water escape, a raised bank, and a sealed protected water barrier in one dedicated-server suite; all four actors must finish or remain blocked as intended.
* [x] Verify 16 same-party Hunters cross one narrow constructed bridge, 16 serialize through a narrow drop, and four independent parties share the same bridge without construction fights or abandoned actors.
* [x] Force vertical pillars through short grass, fern, dandelion, and snow; confirm all four ground-cover cells are replaced safely and all four actors reach the top route.
* [x] Start a forced pillar with zero build blocks under frozen server ticks; confirm no early mutation, one support after each configured recovery, retained objective state, and final escape after the second recovery.
* [x] Confirm `mobGriefing=false` prevents all forced construction and preserves budget, reenabling it resumes the same route, Peaceful removes the hostile actor without mutation, and a paired weak/protected tunnel breaks dirt while preserving reinforced deepslate.
* [x] Open a planned fence gate externally during its windup and confirm the stale action completes without a destructive retry; also confirm a normal gate opens, a slab/stair course remains intact, and a two-cell glass-pane obstruction is breached.
* [x] In paired underfoot trapdoor shafts, confirm a normally closed hatch and an externally opened hatch both produce a bounded three-block drop to the safe landing. Both Hunters reached the lower objective, retained all `16` build blocks, and left the hatches present and open; the `500`-tick paired replay averaged approximately `1.96 ms/tick`.
* [x] In generated stony-peaks terrain, give Scattered, Pack, Hunter, and Named Crew actors persistent coordinate objectives across four uneven lanes. All four reached their objectives across the preserved live replay; the regression case that previously exhausted all `320` planner nodes now advanced through a bounded natural contour instead.
* [x] Stress the final natural-first planner with 16 persistent Named Crew actors, four per generated mountain lane and sharing each lane's narrow route. All `16/16` reached their persistent coordinate objective without despawning or an abandoned actor; the exact `6000`-tick sprint averaged approximately `1.00 ms/tick`, and the dedicated-server log contained no exception, overload warning, repeated planner failure, or terrain-debug spam.
* [x] In four parallel controlled ravines, verify Scattered, Pack, Hunter, and Named Crew actors use the loaded bank detour before their available bridge shortcut. All four reached the far investigation area with their exact `4`, `8`, `16`, and `16` build budgets unchanged; a filtered scan found zero placed cobblestone, and the concurrent `2000`-tick replay averaged approximately `0.29 ms/tick`.
* [x] During a bridge-only live pursuit, remove the villager after the first of five bridge blocks is committed. After `200` additional exact ticks, the actor retained the single committed block and `15`-block budget without placing any stale continuation.
* [x] Run 16 simultaneous Hunter investigations against one loaded, fully protected obstruction. All `16/16` cleared their expired investigation coordinates and party identities, retained their full build budgets, and left the protected volume unchanged; the exact `5000`-tick run averaged approximately `2.41 ms/tick` with no exception, repeated warning, or debug spam.
* [x] Profile the final planner after the functional fixes with `40` persistent actors (`16` natural ravine routes, `8` shared bridge builders, and `16` protected unreachable routes). All `16/16` natural actors and `8/8` bridge actors reached their objectives, no protected actor falsely completed, all `150` protected blocks survived, and the shared bridge used only `6` cobblestone blocks. The `12000`-tick JFR replay averaged approximately `3.51 ms/tick`. Replacing boxed-long world-read caches with primitive-key caches and skipping empty overlay lookups reduced sampled `Long.valueOf` allocation pressure from `30.17%` to `6.28%`; total profiled GC pause time fell from `623 ms` across `69` pauses to `244 ms` across `40` pauses.
* [x] Save and restart four same-party Hunters during a shared terrain assignment. All four entities, the exact party UUID, investigation target, and deadline survived reload; all `4/4` completed one seven-block shared bridge at approximately `1.94 ms/tick`. After the deadline was forced expired, all four remained alive while both party identity and target coordinates cleared. Temporary actors, blocks, cloned verification blocks, and force-load tickets were removed afterward.
* [x] Restart the dedicated server, then run a protected-enclosure soak with four Scattered, four Pack, four Hunter, and four Named Crew actors. The cloned `41 x 12 x 41` comparison arena remained unchanged, the enclosed villager survived, all uniquely tagged `16/16` Crossed remained present, no breach-failure marker fired, and the server saved and stopped with exit code `0`.
* [ ] Repeat the ravine detour and mid-plan cancellation with an active player moving away and changing dimension, while observing client movement and animation synchronization.
* [ ] Repeat bounded unreachable-objective testing for scouts and activity/village investigations behind generated natural cliff or cave obstructions with an active client; the headless 16-Hunter protected-obstruction stress passes.
* [x] In controlled server-authoritative arenas, verify exact ranged ammunition exhaustion, refusal to fire through a wall, and a complete fresh warmup after line of sight returns.
* [x] In a controlled village lane, verify an adult villager creates meaningful separation from a nearby Crossed.
* [x] In a live controlled village, verify the death-to-spawn sequence produces delayed converted entities at the configured per-archetype chance, never an immediate conversion, and never a duplicate entity for one death. Conversion is deliberately probabilistic (`0.35` Scattered, `0.45` Pack, `0.60` Hunter, `0.75` Named Crew, `0.85` hunt leader), so a guaranteed conversion from every eligible death is not expected. The live dedicated-server flow produced seven delayed converted Scattered from ten Hunter-attributed deaths against the configured `0.60` Hunter chance, with zero immediate and zero duplicate conversions. Automated tests cover queue insertion, NBT-load deduplication, Peaceful, `doMobSpawning`, and expiry policy.
* [ ] Verify protected-block tags supplied by a third-party protection mod.
* [ ] Connect two independent clients to a dedicated server and verify HUD/party/raid synchronization for both.

### Remaining TODOs and Known Limitations

Verification update (2026-08-08): Java 21 now passes `286/286` JUnit tests and `50/50` server-authoritative Fabric GameTests. The new gate covers unreachable hunt cleanup, completed village-warning cleanup, ranged ammunition and visibility, live villager fear, conversion-policy/UUID deduplication, active-party pruning, confirmed raid-member death persistence, and simultaneous four-raid/16-member entity cleanup. A dedicated existing-world restart and protected-enclosure soak kept the full comparison arena unchanged, the villager alive, and all uniquely tagged `16/16` mixed-archetype Crossed present before a clean save/stop. A live client pass verified Video Settings stability, direct pursuit, exact weak and medium body-height breaches, bridging, pillaring, natural-route preference, protected bedrock, spectator and dimension transitions, and the complete delayed villager conversion flow. The only runtime warning was the machine-level invalid Cloudflare WARP library-path entry; no Crossed exception, repeated warning, DataFixer error, overload warning, or terrain-debug spam appeared. Client-observed animation/jitter, the post-fix full raid replay, player death/logout interaction, and true two-client synchronization remain TODOs, so the overall milestone is not marked complete.

Verification update (2026-08-27): Re-ran the full Java 21 gate on Temurin `21.0.11`. `./gradlew clean build` completes successfully with `286/286` JUnit tests and `50/50` server-authoritative Fabric GameTests. The rerun exposed two independent flakes in `completedVillageWarningSearchClearsLocalObjective`, both defects in the test fixture rather than in the warning-search behaviour it verifies; the production sources were byte-identical to the 2026-08-08 green baseline when the first failure appeared. The coordinate-only assertion failed about half of all runs because `TestContext.spawnMob` calls `MobEntity#clearGoalsAndTasks`, which clears the goal selector and the brain but never the target selector, leaving the Pack investigator's civilian target goals live at a `24`-block follow range and free to acquire villagers that neighbouring arenas left in the shared test world. The bounded-duration assertion then failed because the goal's `SEARCH_RADIUS` of `12` far exceeds the shared arena's `11x3` walkable interior, so most random search targets were unreachable, each miss recorded a path failure, and the `MAX_FAILED_PATH_ATTEMPTS` budget of `5` cleared the investigation before its `360`-tick duration elapsed. The first was fixed with a test-only `AbstractCrossedEntity#clearTargetGoalsForTesting` hook that production never calls; the second with a dedicated `prepareVillageWarningArena` fixture that widens into the `z` space the `8x8x8` `EMPTY_STRUCTURE` already owns and roofs the box, leaving the shared `prepareDynamicBreachArena` and the other forty-nine tests untouched. Ten consecutive suite runs passed afterwards with zero failures. No Crossed behaviour changed. Note that these arenas are drawn wider than the structure footprint they are placed on, so arenas overlap in `x` and entities from finished tests persist in the shared world; fixtures must not assume isolation. The only environment issue was a machine-level `JAVA_HOME` pointing at a deleted GraalVM directory, so the gate was run with `JAVA_HOME` overridden to the Temurin `21.0.11` install; the pre-existing invalid Cloudflare WARP library-path warning still appears and no Crossed exception, DataFixer error, overload warning, or terrain-debug spam was observed. The interactive client items above remain outstanding, so Milestone 16 is still not complete.

* TODO: Add a deterministic full death-to-delayed-conversion GameTest that can run without the suite's global Peaceful toggle interfering. The live dedicated-server flow passed with zero immediate conversions and seven delayed converted Scattered from ten Hunter-attributed deaths; queue insertion, NBT restore, UUID deduplication, and rule cancellation remain automated.
* TODO: Perform a true two-client multiplayer test. The current pass covers integrated single-player and headless dedicated-server startup only.
* TODO: Exercise compatibility with third-party claim/protection mods. Vanilla protected-block and `mobGriefing` paths are covered; external integrations are not claimed.
* The bounded post-fix profile covers `40` controlled actors and `12000` exact ticks, not a production-duration soak with naturally spawned groups. A longer real-play soak remains desirable before a public release, but the required post-functional performance profile is complete.
* The profile setup emitted one vanilla `Can't keep up` warning while synchronously force-loading `60` test chunks before actors were stepped. The warmup and measured `12000`-tick replay emitted no overload warning, exception, repeated planner failure, or terrain-debug spam.
* TODO: Visually confirm animation and movement smoothness for the now server-verified active-player bridge, pillar, weak breach, medium breach, and natural-route cases. The AFK client supplied a real target but no visual judgement.
* [x] Repeat a full manager-created raid across terrain after the confirmed-death fix is loaded. The corrected five-member raid passed the former one-minute failure point, retained `5/5` loaded members and its leader, advanced across natural terrain, transitioned from `APPROACHING` to `ATTACKING`, and then cleared all five raid IDs/objectives through `/crossednomad raid stop`.
* Resolved (2026-08-29): the retired breaching stack was removed. `CrossedBuildUpGoal`, `CrossedBreakBlockGoal`, `CrossedBreachPlanner`, and `CrossedBreachCoordinator` are deleted; runtime entities register only `CrossedTerrainAccessGoal`, and the one live helper (`isOpenEntrance`) moved to `CrossedBlockBreakHelper`. Verified by a clean Java 21 build with `286/286` JUnit tests and `50/50` GameTests after removal.
* One headless trapdoor setup emitted a single vanilla `Can't keep up` warning while new force-loaded chunks were generated synchronously before the exact actor replay. The measured replay and all actor ticks completed without an additional warning or exception; this line is a test-harness generation cost, not claimed as an AI tick result.
* The isolated Fabric GameTest runner can emit one vanilla `Can't keep up` line while the framework starts its first batch immediately after server/world setup. Tests are split into separate batches and actor execution produces no repeated overload warning; this startup line is retained in the report rather than hidden.
* A target hidden before any sighting is not acquired merely to make building succeed. Terrain access extends an already valid live target or an existing hunt/raid/search objective; it does not grant perfect knowledge through structures.
* The rolling proof horizon is deliberately loaded-only and capped at `128` horizontal or vertical steps. Extremely long routes continue through verified stages and renewable resources, but unloaded or unprovable continuations are abandoned rather than force-loaded or modified blindly.
* Very tall sand/gravel columns can require repeated top-down two-cell breach stages as gravity updates the live column. Recovery and learned-action bounds prevent a tight destruction loop, but this is slower than mining a stable wall.
* Event spawn safety rejects generated structures and nearby solid roofs, but no heuristic can identify every unusual player-built enclosure.
* Unloaded raid members are never force-loaded and no longer count as dead. Raids persist explicit member-death UUIDs and use the existing no-loaded-raider grace/timer paths when every surviving member is outside loaded chunks.

### Organized Acceptance Parts (2026-08-08)

1. **Client stability and visuals:** Video Settings no longer crashes with the compatible Sodium/Reese's/LambDynamicLights set. HUD appearance, hand animation, movement jitter, and two-client synchronization still need visual confirmation.
2. **Active-player pursuit:** Server-authoritative chase, target retention, target loss, spectator transition, and dimension change pass. Automated death/removal/creative transitions also pass; interactive logout and respawn remain.
3. **Construction and mining:** Live bridging, pillaring, weak dirt breach, medium cobblestone breach, construction-budget use/recovery, natural-route preference, and protected bedrock pass. Plain stone is intentionally not in the breakable tags and remains a documented limitation rather than an implicit mining target.
4. **Hunts and raids:** Complete. A command-created hunt completed and cleaned up. The corrected command-created raid retained all five members through natural-terrain approach, transitioned to attacking, and cleared every assignment when stopped.
5. **Conversion and persistence:** Live delayed villager conversion, spectator cleanup, and dimension transfer pass. Automated NBT/default/config/rule gates pass; interactive player death/logout remain.
6. **Final multiplayer/deployment:** True two-client HUD synchronization, third-party protection compatibility, legacy goal-source removal decision, final clean build, and Prism deployment remain.
