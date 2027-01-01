# Population: who exists, where they go, how they appear

**Boundary:** who exists in the Overworld, what groups know and where they travel. The live part of a raid belongs to [raids](raids.md), movement to [navigation](navigation.md).

Design and rules: [Living population](../LIVING_POPULATION_2026-12-24.md). Food, world age and founded crews: [Survival systems](../SURVIVAL_SYSTEMS_2026-12-25.md). Camps: [Camp life](../CAMP_LIFE.md). Warnings, watching and takeover: [Base markings](../BASE_MARKINGS.md).

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Entry points

| Path | Role |
| --- | --- |
| `population/PopulationState.java` | The only record of who exists; saved as `crossed_nomad_population` |
| `population/PopulationEngine.java` | All rules, no Minecraft world access. Tests and simulations run this same code |
| `population/PopulationDirector.java` | Turns records into entities and back; `register()` has the event wiring, `tick()` and `pulse()` the rhythm |
| `population/Wayfaring.java` | How a band without a camp moves, hunts and rests once it is physical. No leader |
| `population/LooseOrder.java` | Who follows a leader on the road: everybody's own place beside and behind |
| `population/VillageWatcher.java` | Generated villages and who is really in them |
| `population/CampLife.java`, `camp/` | Camps, their construction and daily routine |
| `structure/` | What camps look like: designs, components, blocks. [Structures](../STRUCTURES.md) |
| `settlement/` | The three tiers: who settles, what they build, what they rather do. [Settlements](../SETTLEMENTS.md) |
| `population/CrewChronicle.java` | Founding, succession and end of Named crews |
| `population/RaidJudgement.java` | Whether a leader attacks, scouts, recruits, postpones or abandons |
| `pressure/VillagerConversionManager.java` | Delayed, saved queue that turns killed villagers into Crossed |

## Rules that are easy to break

- Bodies near players: at most `maxPhysicalPerPlayer` around one, at most `maxPhysicalTotal` in all. Players more than 208 blocks apart divide the total (`PopulationDirector.share`), those together share the same people.
- A record is simulated or physical, never both. `PopulationState.groupOf` decides who exists.
- Folding a body back into its record raises the generation. A copy that loads later from an old chunk has a lower one and is discarded.
- There is no natural biome spawning. Nothing but the director may create Crossed in the Overworld on its own initiative; eggs, commands and converted villagers are adopted when they load.
- The director only sets a roam destination. It never steers, builds or breaks.
- The population is kept for the Overworld only. Elsewhere Crossed are ordinary mobs.
- It pauses without players, in Peaceful, with `doMobSpawning` off or with spawning disabled in the config.
- There is no aggression score. What a group does comes from what its members know.

## Bands without a camp

Scattered and Packs that neither have a camp or crew nor are out on a raid, warning or errand for others (`PopulationEngine.wanders`).

- **Where to** is decided for the record, physical or not. `wander` draws the next errand, `pressOn` weighs twelve possible stretches by heading, distance from their ground, food and where they were lately (`PopulationGroup.trail`), `sights` adds cleared villages and deserted camps. Fresh survivor remains are left out on purpose: they drew bands to players and multiplied the encounters.
- **How** is `Wayfaring`. The place of the band is the middle of its people (median), not its leader. Each has a lane, a place along the way and a pace of their own; who falls too far back hurries, who gets too far ahead waits. The values that make a Pack closer than Scattered are in `Wayfaring.Bond`.
- **Stuck:** 45 seconds without getting nearer and they go round, then give the errand up and turn elsewhere.
- **Hunger:** short of food they look for animals on the way, a few go after one, and `Crossed.needsMeat` ends it when they have enough.
- **Arrived**, they go through the place for a minute or less, spread out: kneeling over what lies about, a few steps on, a look round (`CampLife.SEARCHING`). From afar that looks different from a break.
- **Breaks:** `halt` looks for dry, level ground, near logs or trees if there are any. People arrive, sit, eat (only if there is food), stand, stroll and leave each at their own time (`CampLife.takeBreak`).
- **Water:** nobody rests in it. Who roams through it without a target gets a temporary swimming bonus (`Crossed.tickCrossingWater`), because vanilla lets mobs swim at about 0.4 blocks a second.

Measure it on natural land with `runPopulationSoak -Psoak=roam` and `tools/roam/measure.py`.

## Lava in a camp

Every five seconds `PopulationDirector.lookForLava` looks at camps with one of their own people nearby. `CampLava` goes through the blocks of the camp's ground only where the chunk holds any lava. `PopulationEngine.lavaIn` then makes them leave with what they can carry: bands without anybody who plans go on the road, the others move their ground elsewhere and build again there. If one of them saw a survivor within 64 blocks of the camp in the last minute, about two groups in three go to that place first. A raid, warning or errand that is under way goes on.

The camp is marked `scorched` (saved). Nobody moves in, settles within 48 blocks or comes to look until its chunks are loaded and the lava is gone.

## Behind a leader

Everybody else on the road (bands of a Hunter, Named crews, bands with a camp, foraging parties, warnings, the march to a raid) goes through `PopulationDirector.walk`. The leader alone chooses the next stretch.

- **Places:** `LooseOrder` gives each follower a lane and a distance along the way, mostly behind the leader. Guards get the innermost lanes. Sneaking, evasive errands and searched routes have less room.
- **No room:** where a place is under water, over a drop or in a camp, they try a little farther along the lane, then closer lanes, and only then the leader's own stop. Who is held up for three seconds comes closer.
- **Not in step:** each takes notice of a new stretch up to two seconds later than the leader and walks at a pace of their own; who is behind their place hurries. Evasive groups all follow at once.
- **With the leader:** while they are within 30 blocks of the leader the objective `GROUP_REJOIN` stays out of it (`CampRole.wayfaring`), because it pulls everybody to the block the leader stands on. Farther off it brings them back.
- With a target none of this applies.

Measure it with `runPopulationSoak -Psoak=roam -Psoak.led`.

### A way round

On a raid, a hunt after somebody they have seen (`INVESTIGATE`), a retreat or an attack on a village the leader follows an `OverlandRoute` over the loaded surface.

- While the way is known, everybody keeps to it (`Crossed.isKnowingTheWay`), ahead of their own search for the player, which goes straight at the place. Near the place and on its level their own search takes over, and seeing the player always comes first.
- While the way is being looked for they stay where they are: straight on may be down into a pit.
- No way leads through leaves at head height (`LoadedSurface`).
- The next stretch is no longer than that leader can search on rough ground: the Scattered find paths up to 16 blocks only.
- Right above or below the place is not there yet: the way goes on to within 8 blocks of its height, if there is such a way.
- Whoever is under an overhang or in a cave comes out first.
- Nobody is set down where there is no way out on foot within 48 blocks (`OverlandRoute.shutIn`), by the menu or by `bringIn`. Homes and camps are exempt.

## Scene menu

For trying things out without waiting for days. **K** or the command `/scenes` opens it (`SceneScreen`). Opened by the command, its key control at the top right is marked: another key, or none (`menu.sceneMenuKeyEnabled` in `crossed_nomad.json`, also `/scenes key on|off`). `/scenes` belongs to the client and works either way. It has to be turned on once per world and needs operator rights. The normal population, its pace and its numbers stay as they are.

- `SceneMenu` only sets people down and gives them an errand they could also have come to by themselves; from then on they are an ordinary group. A crew passing by gets `MIGRATE`, since on `PATROL` without a camp it first pitches one where it stands.
- They start on about the player's level if possible. Down or up a mountain the way is long and some fall to their deaths.
- What can be chosen is a `SceneMenu.Wish`: how many, how far off, from which of eight directions, who leads them, or the very block they start on. Left as it is, the menu looks all round and farther out for a place. Once a direction or distance is chosen it keeps to that, or says no. It does not matter where anybody looks: they can appear in view. Left open, the menu tries behind the player first. Without an exact spot they keep at least 48 blocks from every player.
- **Exact spot** (a toggle; the same spot for every scene until it is turned off): a click or drag on the map, or the X and Z rows, pick the block. The first of them stands on it, the others on every second block around. It may be a roof, a pit or right beside the player. If nobody can stand there, a block up to 3 away is taken, else the scene is refused, also where the world does not tick. Camps and strongholds have their middle there, or up to 8 blocks over if it does not fit. `marks` has no exact spot, as its camp lies beyond the loaded land.
- The screen sends `/crossednomad scene <name> [size] [distance] [from] [leader]` (no distance for `marks` and `boats`) or `<name> <size> at <x> <z> [leader]`, `kit`, `heal`, `clear`, `enable`, and vanilla's `time set` and `tick freeze`. `scene disable` takes the scenes out of the world's commands again. What it shows depends on which of these the server offers (`SceneCommands`), so there are no network messages.
- After Start the screen waits for the answer in chat: a refusal (red) is shown over the map and it stays open, anything else closes it.
- `SceneMap` draws the chunks the client has with vanilla's map colors, once each time the menu opens, and every Crossed the client knows of as a dot.
- Whoever the menu brought is `PopulationMember.staged`, also after a save or after joining another group. `clear` takes exactly those away, and ends their raids without counting them as beaten.
- `marks` moves the clock to nightfall for everybody and gives one night of warning instead of the usual three; the raid follows at the next dusk, about 17 minutes later.

`SceneMenuGameTests` covers what starts, what is refused and what is cleared; `-Psoak=scenes` and `scenes-two` play every scene on natural land and print `[Soak] SCENE-RESULT` lines.

## Investigating apparent duplicates

Compare entity UUIDs first, then the generation stored on each body, then `/crossednomad population`. The same UUID twice means the generation check failed.

## Tests

- JUnit: `PopulationEngineTest`, `PopulationMemberTest`, `PopulationHeatTest`, `PopulationWarningTest`, `PopulationWatchTest`, `CampEngineTest`, `CampConstructionTest`, `OverlandRouteTest`, `EcosystemTest`, `SurvivalBalanceTest`, `VillagerConversionManagerTest`
- GameTests: `PopulationGameTests`, `CampLifeGameTests`, `StructureGameTests`, `CampEntryGameTests`, `CampConstructionGameTests`, `MarkingVisitGameTests`, `RetreatGameTests`, `GroupFactionGameTests`, `VillagerConversionGameTests`
- Lava in a camp: `CampEngineTest`, `EncampmentGameTests.lavaDrivesThemOutOfTheirCamp`
- Bands without a camp: `WanderingTest` (JUnit), `WayfaringGameTests`. Behind a leader: `LooseOrderTest` (JUnit), `LooseOrderGameTests`
- Real server: `PopulationSoak`, see [Testing](../TESTING.md)
