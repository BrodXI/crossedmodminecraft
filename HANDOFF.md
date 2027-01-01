# Crossed Nomad - Claude Handoff

## 2027-01-01 - SCENE MENU: EXACT SPOT, NO NEED TO LOOK AWAY, NOT MERGED, NOT INSTALLED

The user asked for precise choice of the spawn spot as a toggle, and for scenes to start whichever way one looks. How it works: [Population](docs/domains/population.md#scene-menu).

- **New:** "Exact spot" in the menu (map click or drag, X and Z by the block) and `/crossednomad scene <name> <size> at <x> <z> [leader]`. The check that nobody sees the place is gone from scenes only; the normal population still never appears in view.
- **Tests:** `SceneMenuGameTests` 13 of 13 (2 new). The one on directions now looks straight at the place and fails that way on main `d51761d6`.
- **Full runs on GitHub** (53187653813, two attempts): all JUnit passed; 884 and 883 of 885 GameTests. Three different tests failed once each and passed in the other run, all known to fail by chance on main too: `realMovingSurvivalPlayerRevealsActualStarvationOrDuplicateWork`, `aPackOnTheRoadKeepsTogetherWithoutWalkingInStep`, `theScatteredAreSpreadWiderAndStillArrive`.
- **Seen in the real client:** the toggle, a map click, X by one block, a hunt started 20 blocks in front of the player with one of them on the very block, Marks without the toggle.
- **Limits:** the spot is on the surface, not in caves. Not checked: play by hand, a second real client.

## 2027-01-01 - GROUPS THAT STOPPED ON STEEP GROUND, FIXED, NOT MERGED, NOT INSTALLED

Found while testing the scene menu; the user chose to have it fixed. How it works now: [Population](docs/domains/population.md#a-way-round).

- **Measured** with hunts and raids from all eight directions, a scripted player, at the two places (world 1234 at -1010 189, world 77 at -141 520; `-Psoak=scenes -Psoak.at=x,z`): main `e7843f0` 104 of 115 arrived, now 127 of 127. Median 33 s before, 37 s now; slowest 234 s.
- **Causes:** only raids looked for a way round, a hunt went straight at the place and stood before the cliff. Ways were checked over stretches longer than the Scattered can search (16 blocks), so good ones were given up. Ways led through the leaves of trees lower down. Groups were set down in a closed pit, or ran into it while the way was still being looked for. On a cliff right above the player they took themselves for arrived.
- **Tests:** `SceneMenuGameTests` (4 more) and `OverlandRouteTest` (2 more that fail without the change, 1 that keeps the old way to the foot of a tower).
- **Full runs on GitHub:** all JUnit passed; 881 of 882 GameTests (53088709403, before the last two causes were fixed) and 880 of 883 (53090133248, final code). Four different tests failed once each: `theyGetOutToWhoeverShowsUp` (8 of 8 passed in repeats, also on main), `hunterRecoversFromShorelineKnockbackIntoShallowWater` and `originalsThatPursuedJustBeyondTheRearWallActuallyComeBackInside` (4 of 4, also on main), `theScatteredAreSpreadWiderAndStillArrive` (known to fail by chance on main).
- **Limits:** where no way on foot exists they still stop. A roaming Pack that knows of nobody walks by other code and can still wander about on steep ground (world 2026, 82 blocks south of 0 0). Not checked: play by hand, server time.

## 2027-01-01 - SCENE MENU: MAP, MORE CONTROL, `/scenes`, NOT MERGED, NOT INSTALLED

The user asked for a command or setting that toggles the menu, more control, a better look and use, and then for the command to bring up the key's toggle. How it works: [Population](docs/domains/population.md#scene-menu).

- **New:** live map to click on; people, leader, direction, distance, time and "clear first" for each scene; heal and freeze; refusals in the menu; `/scenes` with the key control marked.
- **Seen in the real client:** the command, changing the key and turning it off, map click, refusal, a Named crew's raid, Enter to repeat, freeze, a 320 x 240 window without the map, keyboard focus.
- **Measured** on natural land with chosen directions, distances and every kind of leader (worlds 1234 and 77, scripted player): 20 of 23 hunts, raids and boat chases reached the player, after 13 to 112 s. Nobody appeared in view, `clear` was clean every time.
- **Limits:** three never arrived in five minutes, at two steep places (world 1234 at -1010 189, world 77 at -141 520): the leader stood still with `probe=FAILED` for a minute or two until the errand ran out. That is the walking, not the menu; fixed above. Not checked: play by hand, a second real client, other languages.

## 2026-12-31 - SCENE MENU FOR PLAYTESTING, MERGED, NOT INSTALLED

The user wanted to try any feature in about 20 minutes instead of 20 in-game days, with the pace for players left as it is; he picked a scene menu and asked for a modern screen on a key. How it works: [Population](docs/domains/population.md#scene-menu), design: [scene menu](docs/superpowers/specs/2026-12-31-scene-menu-design.md).

- **K** opens it: Pack, Hunt, Named crew, Raid, Marks, Camp, Stronghold, Boats, group size, gear, clear. Turned on once per world, operators only.
- **Measured** on natural land with a scripted player (`-Psoak=scenes`, `scenes-two`; three worlds, one run a place): first sight of a passing Pack 19 to 47 s, of a passing crew 9 to 95 s; a hunt reaches the player after 28 to 34 s, boats after 14 to 43 s, a raid after 39 to 156 s. Marks: at the place after 2.5 to 3 minutes, raid after 19 minutes. Nobody appeared in view, `clear` left nobody in any run.
- **Found by that:** a crew on `PATROL` without a camp pitched one where it stood and never came past (now `MIGRATE`). From a mountain top a hunt never arrived: three of five fell to their deaths. The start now prefers the player's own level; the same place then took 28 s or less.
- **Limits:** the raid took longer than two minutes once, with water in the way. A stronghold needs wide level land: found at once in 6 places of world 1234, only at the 7th in world 4242. Boats need water at least 14 blocks wide. On a peak with no level ground around it, people can still fall.
- **Tests:** `SceneMenuGameTests` (5), `PopulationMemberTest` (1 more). Seen in the real client: turning it on, choosing, gear, a raid arriving. Not checked: play by hand, a real second client, other languages.

## 2026-12-31 - SEVERAL PLAYERS, MERGED, NOT INSTALLED

The user: "entirely multiplayer compatible". Tested with a real dedicated server and two real games (`tools/multiplayer/run.py`, [Testing](docs/TESTING.md#several-players)).

- **Worked already:** a chase in which one is killed and one leaves and comes back; one log and one cot for two; marks, a stake and a camp seen by who was there, who came later and who joined later; a band in boats after two, one of whom leaves. Positions, poses, equipment, vehicles, blocks and marks were the same in both games as on the server.
- **Fixed:**
  - A raid was over as soon as one defender was killed, for everybody. Now it takes the last one; each counts once.
  - With more than 150 Crossed about, players who came later on the list got none: six far apart had 0 (ocean), 60, 60, 30, 0, 0. Now 25, 25, 25, 25, 23, 14. Alone or together nothing changes (60).
  - Games with another build of the mod could join, since the version is always 0.1.1. Now they are told to use the same file.
- **Server time** with six far apart and about 140 bodies on a cloud machine: 34 to 38 ms a tick (median) of the 50 there are, before and after alike.
- **Tests:** all JUnit tests passed. Two full GameTest runs on GitHub (53038832335, 53041910633) failed in 3 and 2 tests; only `theScatteredAreSpreadWiderAndStillArrive` failed in both (by chance: 3 of 30 repeats here, 3 of 30 on main). Three failed once each and never in repeats, neither here nor on main: `whoeverHasSeenSomebodyInsideComesOutAfterThem` and `arsonBurnsALittleAndGoesOut` (15 each), `theyKeepCountAndSitByTheFire` (30). Why is not known; none of them runs the changed code.
- **Limits:** not checked: a real raid from start to end with two games, a LAN world opened to others (singleplayer was), play over a real network with delay, more than two real games, mods beside Fabric API. A Crossed near a player in creative mode mutters for nobody else while it searches.

## 2026-12-31 - BOATS, MERGED, NOT INSTALLED

The user asked for groups that weigh boats against swimming, use as few as they need, take other people's boats first, leave together, chase and search at sea, fight from boats, survive losing one and take them along again. How it works: [Boats](docs/domains/navigation.md#boats).

- **Research:** `BoatEntity`, `VehicleEntity`, `Entity` and `LivingEntity` of 1.21.1, decompiled. With a mob in front the server moves the boat but never works the oars, so `BoatRowingMixin` presses the four keys. Any mob that touches an empty boat is put into it, so boats were traps for Crossed; that has ended.
- **Measured** (`BoatGameTests`, seven Packs, 80 blocks of water, 5 runs): all seven over in 531 to 648 ticks, in four boats. On main `2670cb51`, 4 runs: the first one over after 1852 to 2246 ticks, five or six of seven after 2400; in one run nobody. Never faster than 0.400 blocks a tick over a second. Chasing a swimmer: 5 or 6 strikes from the boats in about 390 ticks, boarding included. Server time of one crossing: 0.01 to 0.15 ms a tick on average; the decision 0.02 ms or less once warm.
- **Found by filming and measuring:** a carrier who stopped a block short of the bank never launched the last boat; boats stayed a little too far behind a swimmer and hardly ever struck. Both fixed, the test shore now has steps.
- **Who carries one:** Named 75 %, Hunters 60 %, Packs 50 %, Scattered 25 %; people from older saves get theirs when they are loaded. A stolen boat always drops when they die, their own in 8.5 % of cases.
- **Limits:** a player in a boat rows as fast as they do. One arrow can break a boat, also theirs. Boats with a chest are used but left behind. A route is searched over 5000 places at most, so a maze of islands can end on the wrong shore. Rivers under 12 blocks are swum. Not checked: play by hand, several players, currents and ice, a real ocean, more than one crossing at a time.
- **Tests on the final code:** 921 JUnit passed; 868 of 871 GameTests in the full run. The three others: two `DRY_SETTLE` tests of `NamedCrewWaterPursuitGameTests` (their setup fails when the machine is busy; 6 of 6 passed alone) and `WayfaringGameTests.theScatteredAreSpreadWiderAndStillArrive` (by chance: 1 of 6 repeats here, 1 of 6 on main).
- **Rowing** (after the user saw the first clip: "The current animation is significantly too fast"): the oars always turned at the game's own pace, but the bodies played their sprint while sitting, since the boat covers 6.4 px a tick. Now riders cover no ground, the hands hold the real grips, they sit as deep as a player (`vehicleAttachment`, they were 0.6 blocks too high), square to the oars, with weapons put away until they strike. Tests: `handsStayOnTheOars`, `nobodyRunsInABoat`.
- **Room for two** (the user: "the guy in the back needs to stop being so close with the front guy"): the rower sits 3.5 px farther forward, the one behind leans back on the stern with knees drawn up and hands by them. Heads stay over 3 px apart through every stroke (`theOneBehindKeepsClearOfTheRower`).
- **Two GameTests failed on `c27461f5`** (run 53025312642), both by what they measured: the seat depth was read in the one tick before the game moves a body onto its seat, and `LooseOrderGameTests` counted people boarding and sharing a boat as a heap when somebody happened to carry one (5 of 62 runs; the other 57 are as loose as main). Its groups now have no boats. While boarding, a dozen do stand close, about 1 block apart.
- **Film:** `tools/film/film.py boats`, `rowing` (close up, next to a player who rows).

## 2026-12-31 - BANDS THAT FIGHT TOGETHER, THE YELL, AND LAVA, NOT INSTALLED, NOT MERGED

The user, on four findings from his videos: bands trickle in one by one; one who spots a player goes alone; burning ones keep chasing. He asked for gathering, attacks from several sides, a yell, water for the burning, and camps that are given up when there is lava in them. How it works: [Targeting and combat](docs/domains/targeting-combat.md), [Population](docs/domains/population.md#lava-in-a-camp).

- **Causes:** only Named crews got orders to wait and surround; a target was private to whoever saw it; nothing reacted to burning, and nothing looked out for lava.
- **Now:** `BandTactics` (Scattered, Packs and Hunters wait about 7 blocks off for those close behind, 3.5 to 6.5 seconds at most, by tier, and not again for 12, then come from their own sides; a running player is chased at once). `Outcry` (whoever spots a player yells, heard by their own group within 32 blocks; each looks up after a moment; who sees the player joins, who does not goes to where the player was seen or shrugs it off). `WaterRun` (burning: water within 14 blocks first). `CampfireFootwork` also keeps them off lava and fire. `CampLava` and `PopulationEngine.lavaIn` (the camp is given up, for about two groups in three after a visit to where one of them saw a player just before; nobody moves back until the lava is gone).
- **In lava** a Crossed now wades as strongly as a player does; a vanilla mob has a third of that and burned up on the spot.
- **Measured** (`BandSkirmishBenchmark`, six against one player in iron who strikes back, 6 fights each, main `13bcfba` / now):

| | Damage done | Ticks with three or more at the player | Ticks around the player | Set on fire, of six |
| --- | --- | --- | --- | --- |
| Open ground, Scattered | 8.4 / 20.3 | 60 / 150 | 0 / 46 |  |
| Open ground, Pack | 25.5 / 57.4 | 47 / 156 | 0 / 39 |  |
| Open ground, Hunters | 85.1 / 70.3 | 130 / 120 | 0 / 20 |  |
| Out of water, Pack | 26.0 / 42.0 | 73 / 126 | 0 / 4 |  |
| Out of water, Hunters | 72.8 / 75.8 | 107 / 135 | 0 / 34 |  |
| Lava at the player, Scattered | 2.5 / 2.0 | 0 / 140 | 0 / 3 | 5.8 / 0.2 |
| Lava at the player, Pack | 4.3 / 4.5 | 11 / 124 | 0 / 7 | 5.0 / 0.2 |
| Lava at the player, Hunters | 13.2 / 29.9 | 7 / 134 | 0 / 20 | 3.8 / 0.2 |

- **Filmed** in the real client, before and now: the attack, the yell, lava poured onto two of them, lava in a camp. It showed two faults that are fixed: whoever burned kept stepping back from lava beside the pool instead of getting in, and climbed out of the water into lava. The scenes are not in the repository. Repeating the new tests then showed two more: they took settled lava for lava on its way and jittered beside it for ever (`lavaComing` now asks the fluid tick scheduler), and ran for water that lava had covered (`WaterRun.isWater`).
- **The spinning in the film** (user: "some spinning issues with the cross bow guy and some guy with the lava"): both turned on the server, only with this change (up to 1258 and 982 degrees in 40 ticks). The archer kept the heading of the straight run that brought it into range (`pursuitSteering` is now cleared when ranged movement takes over), so it went on, backed off and came again; it also chose places to shoot from right past the player (`CrossedFireLane.closest`) or a little too near. Whoever gave way to lava turned round for each short step and went at the lava again at once: short steps are now made facing the opponent (`sidestep`), and they wait while lava is still running towards their way (`waitsForLava`). A side effect: archers now really stay at their distance.
- **The archer that barely shot** (user, on the clip): `CrossedRangedAttackGoal` counts ticks, but the game ran it every other tick, so drawing and reloading took twice as long as they say, on main too (`shouldRunEveryTick`; this holds for every bow and crossbow). And since the spinning was fixed, archers stopped at the very edge of their range, where a step back by the player broke off the shot: they now come on to 17 blocks, for 2 seconds at most (`comesCloser`). In the pack benchmark, shots in the first 21 seconds: main 1.4, before this 2.1, with a trial of it 3.8. Damage before / after: Pack 49.9 / 42.8, Hunters 75.3 / 74.1, Hunters out of water 85.7 / 90.8, Pack at lava 5.3 / 7.5, within luck. Still true: they wait for teammates in the line, a Pack archer has 4 to 6 arrows, and one whose group falls apart loses the role and does not shoot again.
- **Sixteen against one** (user: "test the new combat with a group of 16"; same benchmark with 16, 6 fights per tier, main `70ece914` / now). Seconds from first contact until a player in iron would have taken 20 damage: Scattered 11.8 / 7.7, Pack 6.4 / 2.8, Hunters 3.1 / 2.0; how many the player had killed by then: 3.7 / 0.8, 1.0 / 0, 0 / 0. They take 4 to 5 seconds longer to arrive because they gather. Shots a fight of 45 seconds: Pack 1.3 / 11.8, Hunters 10 / 20. No jams; spinning 43 of 288 on main, 2 of 288 now. 96 of them in six fights took 1 to 4 ms of server time a tick. In a crowd the archers wait most of the time for a free line.
- **Pools and lava:** burning beside a pool they step straight in (`waterAt`); in it they swim away from lava that runs over it (`swimClear`, climbing out waits meanwhile). Before, they stood at the edge until it covered them.
- **Tests:** `BandGameTests` (18), `EncampmentGameTests.lavaDrivesThemOutOfTheirCamp`, `CampEngineTest` (2 more). Each fault above has a test that failed before its fix. The pull request names the run on the final code.
- **A trap in tests:** a wide arena needs chunk tickets of its own. Without them whoever crosses into the next chunk stands still, only where the arena happens to lie badly (`BandGameTests.floor`).
- **A test that fails by chance:** `LooseOrderGameTests.aNamedCrewKeepsItsDistanceOnTheRoad`, about one run in ten, on main too (25 repeats each: over the 15 % limit twice on main, three times here; again 24 each inside a full run: twice and three times). Another is `NamedCrewP43PlannerEvidenceGameTests.realMovingSurvivalPlayer...`: 56 bodies crowd below a tower, and vanilla crowding damage (more than 24 in one spot) now and then kills one: 5 of 80 repeats here, 3 of 38 on main. A third is `WayfaringGameTests.aPackOnTheRoadKeepsTogether...` (closer than 1.8 blocks): 11 of 104 repeats here, 10 of 104 on main.
- **Limits:** A Pack member notices a player within 24 blocks (Scattered 16) without seeing them, as before, so the yell mostly matters beyond that. Six fights a scene is little: the same scene gave Hunters at the lava between 11 and 32 on four versions, on open ground between 70 and 94. Scattered and Packs hurt a player who stands between lava no more than before. Scattered never crossed the water in the benchmark, before or now. Burning ones with no water near fight on. All who go to look still head for the same block. Lava poured right onto somebody can still kill them. Not checked: play by hand, several players, cost with large numbers.

## 2026-12-31 - LOOSE ORDER BEHIND A LEADER, NOT INSTALLED

The user, on a video with a dozen stacked in a river and fifteen wading in shoulder to shoulder; asked for loose spacing for every group with a leader or a camp. How it works: [Population](docs/domains/population.md#behind-a-leader).

- **Cause:** `PopulationDirector.walk` sent everybody to a ring of 1.5 to 5 blocks around the leader's next stop, all at once and at one pace; where that ring was under water, to the very same block. `GROUP_REJOIN` pulled whoever was more than 8 to 12 blocks off to the block the leader stood on.
- **Now:** `LooseOrder`. In the GameTest (100 blocks with a river 16 wide): a dozen behind a Hunter 3.0 to 3.5 blocks apart (2.0 before), a Named crew 3.2 to 3.7 (1.1 to 1.9 before); within 1.2 blocks of somebody 1 to 7 % of the time (13 to 51 % before); no slower.
- **On natural land** (`-Psoak=roam -Psoak.led`, filled up to twelve): before, three groups, 2.5 to 3.0 blocks apart, shoulder to shoulder 14 to 24 % of the time; now 4.4 and 9 % for the one group measured on the final code, 3.0 to 4.5 and 6 to 13 % for four on a version without the dropping back. Whether a run finds a group to follow is luck; some worlds gave none.
- **Filmed** in the real client, thirteen crossing a river, before and now. The scene (`RoadScenes`, `led-river`) is not in the repository.
- **Tests:** `LooseOrderTest`, `LooseOrderGameTests` (both fail on the code before). GitHub run 52891748001 on `d440e196`, before the dropping back: 842/842. PR 17 names the run on the final code.
- **Limits:** only on the way and without a target. Chases, searches for a lost player, standing about after arriving and life in camp are as before. Not checked: play by hand, several players.

## 2026-12-31 - SCATTERED AND PACKS ON THE ROAD, NOT INSTALLED, NOT MERGED

The user on three videos: groups wander, bunch up, stand about and turn round; they should roam far, loosely, without a leader, hunt when hungry and take breaks. How it works: [Population](docs/domains/population.md#bands-without-a-camp).

- **Causes, measured on natural land:** everybody walked to the leader's next waypoint, so they stood 1.4 to 1.7 blocks apart; 74 to 91 % of the starts in a Pack fell into the same second; they stood still about half the time; a new destination could lie in any direction; resting and strolling did not care about water, and roaming mobs swim at 0.4 blocks a second.
- **Now, same measurement (two worlds, 15 minutes each):** Packs 3.0 blocks apart, still 26 %, 30 % of starts together; Scattered 7.9 apart, still 28 %, 19 % together. No body appeared in sight. Longest swim 72 seconds, over 90 blocks of water. Bands filled up to twelve keep moving too (4.0 to 6.5 apart, still 17 to 39 %).
- **Where to and why:** the way they were going, away from where they were lately, towards more game (much more so when hungry), past cleared villages and deserted camps, bending back before they lose touch with their ground. Arrived, they spread out and search the place.
- **Balance, a change to know about** (`SurvivalSimulation`, ordinary survivor, 56 worlds of 100 days): meetings a day 0.76 before, 0.89 now; raids 0.25 ± 0.07 before, 0.66 ± 0.17 now. About as many worlds are raided at all (12 before, 19 now); the rest comes from a few worlds with a long feud. Exposed survivors (40 worlds) 1.25 before, 1.35 now; concealed ones the same. Longer breaks (65 % instead of 55 % of the halts, 75 to 285 seconds) and slower records brought meetings to 0.83 but not the raids down (0.70 ± 0.25), so they were left out. `SurvivalBalanceTest` averages 16 fixed worlds and is noisy: it failed once on the way (52869540852) and passes on this code.
- **Tests:** `WanderingTest` (4), `WayfaringGameTests` (8; pack road, scattered road, break and river fail on the code before). GitHub run 52873887075 on `b5e5a594`: all JUnit and GameTests green.
- **Filmed** in the real client: scattered, a Pack of eleven over a river, search, break, hunt. The scenes (`RoadScenes`, `RoadShow`) are not in the repository.
- **Limits:** Bands led by a Hunter, Named crews, raids and warnings: see the section above. Not checked: play by hand, several players.

## 2026-12-30 - WHOLE BODIES OUT OF THE WATER, AND WADING, NOT INSTALLED, NOT MERGED

The user, with three videos: "Investigate why their upper bodies disappear when transitioning from swimming back onto land. Ensure smooth, anatomically consistent transitions between swimming, wading, walking, and running." Drawing only (`CrossedMotion`): speed, paths, jumps and hitboxes are the same.

- **Cause of the missing upper body:** when a climb out of the water is called off (they touch the bottom beside a ragged shore, or drop into the water behind a narrow bank), the climbing pose was still fading while its bank edge had already become `NaN`, "no edge". The springs above the hips (`follow`) took that in and never got rid of it, so head, chest and arms were not drawn any more, on dry land too. It came with `8d1580a` and is in main. Not a rendering mod: it happens in a clean client with Fabric API only.
- **Fix:** `leave` keeps the last real edge until the pose has faded. As a safety net a spring that holds no number starts anew, so a lost body is whole again with the next picture.
- **Wading (`wade`, `wading`):** the game bobs everybody up and down in water, however shallow. They were drawn treading water in a pond one block deep, both hands in front, and lay down on its edge to get out. Whoever can reach the bottom with the head above the water is now drawn walking on it, with the step planning of dry land, and steps up a bank one block high. The drawing is then up to about a block and a half below the hitbox (at the top of the hop with which the game throws them out).
- **Treading water:** the hands sweep beside the body, one ahead while the other is behind.
- **Out of deep water over one block** (the user on the clips: "they shouldnt be fully crouched down"): they no longer lie across the edge and get up from all fours. The hands push on the edge, one boot goes on top with the knee high, and they stand up over it (`clambering`; at most 27 degrees forward, 91 before). The game hops higher than the bank and calls them landed before they are down; the boot stays on the bank all the same (`beyond`).
- **Hands on the block** (the user on that climb: "atleast make his hands have contact with the blocks"): the game throws the body up faster than straight arms are long, so the palms were off the block again after 3 ticks. Now `press` holds the drawn body back, up to 13 pixels below the hitbox, while it bears on its arms, and then lets it rise over the boot. Both palms lie on the block together for 7.4 ticks on average at a level bank (3.0 before) and 14.7 at one a block higher (11.7 before); 40 bodies each. A hand comes down from above the edge; on the higher bank it still brushes the corner of the block for a tick at most before it lies down.
- **Unchanged:** walking and running on land, the swimming strokes.
- **Tests:** `CrossedMotionTest`, seven new: `thePalmsRestOnTheBlockWhileTheyPushUp`, `whoeverDropsBackIntoTheWaterKeepsTheUpperBody`, `noWayInOrOutOfTheWaterLosesAnybody` (400 random bodies), `aLostUpperBodyComesBackOnLand`, `shallowWaterIsWadedThroughOnTheBottom`, `nobodyHopsOutOfShallowWater` and `theBootOnTheBankCarriesThem` (recorded ways out). All but the wading test were seen to fail before their fix. `theyClimbOutWhereverTheBankIs` used to demand a body bent over the edge (more than 35 degrees); by the user's wish it now demands less than 45 all in all, and hips more than 7 pixels up.
- **In the real client** (software rendering, four Crossed chasing on a ragged shore, 400 ticks): before, 3,038 of 5,052 drawn bodies had no upper body; now none of 9,255, counted over that scene and a walk in and out of shallow water. The filming code is not on the branch; it comes from `9a5b4f7`.
- **Checked, before the hands were changed:** GitHub run 52872408849 on `cfb6779`: JUnit green, GameTests 832/832. The run before it (52868617633, `00da07d`) had 831: `theyKeepCountAndSitByTheFire` ran out of time, a camp test on the server that waits for two people to sit and stand by the fire at the same moment.
- **Limits:** the Brute keeps his own clips and does not wade. A boot sets off up the bank a little faster than on dry land (up to 9 pixels in a quarter of a tick, 7 on land). Not checked: a real graphics card, several players, play by hand.

## 2026-12-30 - UNEVEN GROUND STEP BY STEP, NOT INSTALLED, NOT MERGED

The user asked for a rework of the lower body on uneven ground: "floaty, stiff, and disconnected from the ground". Drawing only (`CrossedMotion`): speed, paths, jumps and hitboxes are the same. It takes the place of `spring` and `descend` in the two sections below.

- **Diagnosis**, on movement recorded in the game: chasing over the hill they had no boot on the ground 41 % of the time, up to 15.8 ticks at once, and standing boots hung up to 15 pixels in the air. The game keeps a body at full height until 7 to 10 pixels past a lip, drops it late, and throws it up a block at once; the legs waited for that.
- **Now (`begin`, `survey`, `plan`, `pace`, `swing`, `touch`, `settle`):** near an edge the steps are planned one by one. `survey` finds the edges and treads ahead, `plan` picks the foothold and stretches or shortens the stride, `pace` moves the hips from one support to the next, `swing` takes the boot over the edge. On flat ground `settle` goes back to the common stride, which is unchanged. The height of the body is smoothed in the drawing only, so for some ticks it is drawn up to about a block above or below its hitbox.
- **Leaps, falls and vaults** keep their own poses.
- **Result**, same recordings, five bodies: off the ground 20 % of the time and 3.0 ticks at most in the chase, 2.5 or less walking, 4.7 in a chase over broken ground; no standing boot hangs; hip jerk down by about a third in the chase.
- **Found in the film:** with pictures missing (a stutter, or a body coming back into view) the body floated above the stairs. `advance` now goes through long gaps in pieces of half a tick, and after more than six ticks the boots are set down anew.
- **Tests:** `CrossedTerrainMotionTest` (11), three of them new.
- **Limits:** up to 17 rays a tick and the planning rays for each Crossed within 48 blocks; the cost with many in view is not measured. The Brute keeps his own clips. Not checked: a real graphics card, several players, play by hand.

## 2026-12-30 - DOWN A BLOCK, AND HIPS THAT WORK, NOT INSTALLED, NOT MERGED

The user on the block step clip: "definitely better but not perfect, and also going downward needs to be fixed. Maybe its because the lower torso is so static and still". Drawing only (`CrossedMotion`).

- **Hips, measured (40 bodies, peak to peak in degrees, walking):** forward and back 1.6 before, 10 now (20 in a chase); turning 18, now 31; side to side 9, now 17. Up a block they tuck in below the knee, down they sink after the leg (`slope`: `work` and `dip`). `CrossedGaitTest.hipsAreNeverStill`.
- **Down:** before, the hips sank to 5 pixels above the edge and both boots landed in front of the body. `steps` now sees the edge of a drop of 9 to 21 pixels and `descend` takes over: the standing boot stays on top and then trails, the other reaches down and lands in front, and `landing` makes the knees give. A fast one may land past the next edge, so the ground below the boot is looked at again every tick. `CrossedTerrainMotionTest.aBlockIsLeftWithOneLongStepDown`.
- Slabs and snow are stepped down as before, only with the new hips.

## 2026-12-30 - UP A BLOCK WITH A PUSH AND A KNEE, NOT INSTALLED, NOT MERGED

The user on the second hill clips: "it still feels weird and unnatural. I dont like how his feet move to get on the blocks". Drawing only (`CrossedMotion`).

- **Cause:** the game throws the body up a block at once, wherever the stride happens to be. The boots went on with a stride meant for level ground, so they hung beside the block with both feet below the body.
- **Now:** `spring` takes over from the moment they leave the ground for the top of a block of 9 to 21 pixels. The boot best placed for it pushes off and trails behind, long; the other goes up with the knee and lands on top; the hips rise evenly to the top and no higher. The stride goes on from there. Lower steps (slabs, snow) and the way down are as before.
- **Test:** `aBlockIsTakenWithAPushAndAKnee`. Getting up in one long stride: 60 of 60 bodies walking and running; with the code before 26 and 44.

## 2026-12-30 - UPRIGHT, AND LIMBS THAT SWING BACK, NOT INSTALLED, NOT MERGED

The user on the first hill clips: too weird, limbs always in front, hunched over. That was true of all gaits, so the rules are now in [docs/ANIMATION.md](docs/ANIMATION.md), guarded by `CrossedGaitTest` (all 4 fail on the code before).

- **Measured, 60 bodies:** a chaser leaned 34 degrees, now 13; ready to fight 22, now 10; walking 13, now 5. In a chase the hands get 7.4 pixels behind the shoulder (4.2 before) and 7.4 in front. Ready to fight, both hands were always in front; now one is drawn back.
- **Old fault found:** in a run the boot came so close to the hip that the thigh whirled right round once in every stride. `folded` limits it.
- **Hills:** the boot now comes below the body and the knee lifts it, they stand up at once on the step, and the hips stay over the boots. The hand on the ledge and on the knee is gone.
- A sign cut off by another now blends (`cut`) instead of snapping.
- **Blows, vaults, taunts:** the free arm now swings back when the other strikes, holds or reaches, and nobody doubles up over a blow (at most 32 degrees, 49 before). Only the two-handed smash keeps both hands in front.
- **Checked:** GitHub run 52797462306 on `f75ebda8`: JUnit green, GameTests 832/832. Filmed in the real client: runs 52794358110 (gaits, hills, bends) and 52797422562 (vaults, attacks); the filming code is in `1dc65b89`.
- **Not gone through yet:** swimming, climbing, camp poses, the Brute. Which land poses keep both hands in front on purpose is listed in `docs/ANIMATION.md`.

## 2026-12-30 - UP HILLS WITH THEIR LEGS, NOT INSTALLED, NOT MERGED

The user asked for a procedural feeling animation for going up blocks, hills and rough ground. Drawing only (`CrossedMotion`): speed, paths, jumps and hitboxes are the same.

- **How:** the client looks at the real ground (`Input.soil`, rays within 48 blocks of the camera). Along the way it makes a profile (`look`); every boot looks for its own foothold where it will come down (`seek`), and stays on it. The body follows the slope of the profile (`heave`, at most 9 pixels below or 6 above its real place) instead of the hop that the game makes. `slope` adds the lean, the push over the upper leg, and arms out going down.
- **Steps, leaps and falls:** `hop` decides when the feet leave the ground. A step up or down of about a block, with no gap before it, is walked; everything else keeps the pose in the air. A vault comes first. On level ground every value is the same as before (`levelGroundLooksAsBefore`).
- **Trap:** a client sees positions stretched over three ticks, and the ground flag ahead of them. The steady rise that gives looked like a ladder to the check for bodies without a mind, so that check now pauses during a step.
- **Tests:** `CrossedTerrainMotionTest` (6).
- **Measured** on movement recorded in the game (four scenes, three seeds each; offline tool, not in the repository): planted boots hanging in the air 12 to 23 % of the time before, 0 % now (2.5 % in one of the twelve); boots inside the ground 2 to 14 % before, 0.1 to 1.2 % now. The price: running, the hips move a little less evenly (mean 0.6 instead of 0.45 pixels a tick of change).
- **Seen in the real client** (GitHub, software rendering, run 52789829157, before and after): hill and broken ground, walking and running, plus vaults and bends, which look as before. The filming code is in `f968c406` and was taken out again.
- **Limits:** the Brute keeps his own clips and does not use this. Beyond 48 blocks they move as before. Not checked: the cost of the rays with many Crossed in view, a real graphics card, several players, play by hand.

## 2026-12-30 - HITS, BENDS, VAULTS, HAND SIGNALS, LAUGHTER, WINDOWS, NOT INSTALLED, NOT MERGED

Six animations the user picked. Pull requests 8 and 11 are in main and merged in here.

- **Drawing only (`CrossedMotion`):** `flinch` goes by the direction of a blow, by where it landed (head, chest, belly, leg, from the attacker's line of sight or the arrow's path) and by the life it cost. `corner` and `bend` lean a runner into a turn against the real sideways pull. `vault` puts a hand on a low, narrow obstacle that they really jump over; what they can jump has not changed, so a fence of ordinary height is still no vault.
- **Signs:** `CrossedSignal` in one tracked number, given by `BodyLanguage`. Whoever first sees a player points them out, once in ten seconds for a group; a crew's leader raises a hand while `CrewCommand` holds the crew back and lets it go. The client used to point at random by itself, which is gone.
- **Laughter:** rare, commoner while they search, likely after a kill, catching for up to three others; never while hiding, marching, fighting or retreating. It moves nobody.
- **Windows (`WindowPeek`), changes the game:** whoever searches beside a house goes up to a window near the place where the player was last seen and looks in for three to five seconds. Only from there do they see through glass, within 70 degrees to the side and the ordinary notice range (less when the player sneaks). A player seen that way is hunted like any other sighting. Nothing is built or broken to get there, one Crossed to a window, at most one window in thirty seconds for each. Not during raids.
- **Tests:** `CrossedGestureTest`, `BodyLanguageGameTests` (7). GitHub run 52672213283 on `493345a`: JUnit green, GameTests 721/721. The run before, 720/721, found that nobody ever pointed: `setTarget` already remembers the player, so the first sight was never news.
- **Seen in the real client, 2026-12-30** (filmed on GitHub with software rendering, runs 52684110430 and 52686127909, together with the camps and crossbow branch): all six, and the signs start by themselves. The first film showed an idle howl running on underneath the pointing; `State.meant` now quiets idle gestures and taunts during a sign (`nothingElseComesOverThemWhileTheyPoint`, seen failing first). GitHub run 52686069269 on `92d6de52` is green.
- **Not checked:** a real graphics card, shaders, sound, several players, play by hand. The Brute keeps his own running clips on land; signs, laughter and windows use the common animation while he stands.

## 2026-12-29 - CROSSBOWS NO LONGER SHOOT THROUGH TEAMMATES, NOT INSTALLED

Branch `claude/project-thread-yvqst0`, on top of the camp branch `claude/project-thread-uylqap`; the numbers here are from its state `3e7df2d`. How it works: [Targeting and combat](docs/domains/targeting-combat.md).

- **Cause:** whoever had a line of sight to the target shot. Nobody asked who else stood in the way, and the sight check looks through bodies. Friendly fire itself is unchanged: an arrow that hits a teammate still hurts.
- **Now** (`CrossedFireLane`): before each shot they reckon how likely the arrow, with its arc and spread, hits a teammate. If it is too likely they keep aiming, walk to a clear place around the target after half a second, go in closer if there is none, and after two and a half seconds shoot at somebody a teammate is fighting, if that way is free. Whom they are after stays the same. `CrossedTraversalGoal` still does all the walking.
- **With no shot at all** they fight: whoever finds no place, or none they can reach, walks in. Marksmen (ranged role) stop at ten blocks; after 10 seconds without a shot within twelve blocks they put the bow aside for 15 seconds, also when they kept moving about. At arm's length with others around nobody shoots.
- **Before and after**, two minutes each, nine Crossed of whom four have crossbows, before 4 repeats (`0c2297a`), after 8 (`7940758`):

  | scene | hits on teammates | arrows that got to the player | blows on the player |
  | --- | --- | --- | --- |
  | crowd, player running | 16-25 -> 1-6 | 5-11 -> 13-21 | 128-148 -> 206-247 |
  | crowd, player standing still | 25-34 -> 0 | 1-5 -> 0 | 120-208 -> 162-508 |
  | stronghold yard | 35-41 -> 0 | 0-1 -> 0 | 233-279 -> 234-294 |

  In the camp chase of `CampLifeGameTests` arrows of their own took 4.5 to 18.2 health in 6 repeats before, and none in 7 after (`3c349c8`) and in the full runs. With a free line they shoot as often as before (7 shots).
- **Cost:** 5 to 7 microseconds to look, 90 to 140 to find another place among 40 teammates, the latter about once a second per blocked shooter. No measurable change of the tick.
- **Faults of the first versions,** each found by a wider test or simulation and fixed:
  - They also walked round animals for a clear shot, and every step nearer started the patience with an animal out of reach again (440 -> up to 900 ticks). For animals they only hold fire now.
  - *Looked on from 7 to 12 blocks away for minutes* while the others stood round a survivor (simulation `tiers`, stronghold at -2262, -345: 2 of 3 repeats, never without the fix). Two causes: the better place could not be reached (`whoeverCannotReachABetterPlaceGoesInWithTheOthers`), and marksmen never went closer than ten blocks (`aMarksmanWithNoShotAtAllTakesToTheBlade`). Both tests failed first. A third case has no test of its own, only the simulation: on a hillside a marksman kept walking to and fro for over 2000 ticks and the bow was never put aside. In the 4 repeats after the fix (`e0e36f8`, Actions 52662781351) none did that any more.
  - Marksmen in the middle of the fight shot at arm's length, and more than one arrow in three went into a teammate (stronghold, 28 of 75). `aMarksmanInTheThickOfItDoesNotShoot` guards it; what failed in it before was that they struck no blow.
- **An older fault, fixed too:** a Hunter who had begun to shoot did nothing at all within three blocks. The ranged goal went on there without shooting and kept the melee goal, which has the same priority, from starting. `aCrowdOnASlopeGoesInFromBelowAndFromAbove` found it, 8 of 8 times (Actions 52673918646). That is why blows went up; crowds with crossbow Hunters are more dangerous than they were.
- **Tests:** fourteen in `CrossbowFriendlyFireGameTests`, 8 of 8 times on `7940758` (Actions 52674896790). On the slope every shooter struck within 350 ticks and no arrow was shot. Of the first nine, eight failed on the old code; the ninth guards the free line. Three criteria were changed after the first runs, because crossbows also miss by chance: two tests count shots instead of hits on the player, and on open ground one shot in three may hit a teammate (old code 13 to 16 of 17). Formula against simulated arrows: `CrossedFireLaneTest`. Full run on `7940758`: Actions 52674913445, JUnit and GameTests 822 of 822.
- **Limits:** Shooters cannot tell how fast a player is running, so about one arrow in seven still hits a teammate in a moving crowd. In that simulation one Hunter still spent about 1200 ticks 18 blocks away and out of sight, eight to eleven blocks further down, building a way up; not looked into.
- `namedCrewLeaderReachesRaisedGravelBankWithoutKnockback` failed once in a full run on an earlier version and passed 5 of 5 alone and in two later full runs. No teammate is in that test. Not explained.
- **Not checked:** a real client, several real players, the user's worlds.

## 2026-12-29 - THREE TIERS, CHECKED AND WITH DOT'S LATER FIXES, NOT INSTALLED

Branch `claude/project-thread-uylqap` = `claude/sharp-gates-c5lz4a` (93260dc) + `dot/camp-fixes` (bc7b10f) + what follows. What the tiers are is in the entry below.

- **From Dot:** footwork around a lit campfire (`CampfireFootwork`), out through the gate and home again after a chase, players can sit on a log bench, animals are hunted only while a band has food for less than two days.
- **Found by repeating the tests, each fixed after a test that failed first:**
  - *Burned at the edge of the hearth:* whoever was pressed against it crept in, because the check allowed a thousand times more than the game does (`CampfireFootwork.TOUCH`; `nobodyCreepsOntoTheEdgeOfTheHearth`).
  - *A shut-in band gave up instead of opening the fence:* this explains `thoseShutInOpenOneFenceAndLeave`. Pressed against a fence, the middle of the leader is over the fence, both sides counted as in reach, and so nobody was shut in (`RaidDestruction.footing`; `whoeverIsPressedAgainstTheFenceStillOpensIt`).
  - *A named crew member froze on a bench,* or in front of one, while searching for a lost survivor: the brake against stepping into a void did not know the top of a bench as ground (`CrossedGroundMoveControl.isUnsupportedPursuitStep`; `whoeverSearchesOnABenchWalksAlongItAndUpOntoIt`).
  - *Burned to death in the hearth of the first camp model:* the same brake held whoever was stepping out of the flames while still searching (`Crossed.move`; `whoeverStillSearchesGetsOutOfTheFireToo`).
- **Test setup changed, limits and assertions not:** `NamedCrewWaterPostExitObservationGameTests` waits for its chunk like its sister test; that was the random failure of `preservesNativePursuitOnSameDryBank`. Several tests say more when they fail.
- **Simulations on natural land** (`tiers`, `tiers-build`, see `docs/TESTING.md`; dedicated server, one scripted survivor who cannot be killed; Actions 52606154988, 52606161340, 52606167579 on `7f099cc`). A survivor inside, behind the camp, then running away:
  - All five kinds found a place, noticed the survivor, came out after them and stopped at the end. Twice a kind lost people: all four of a scattered band and four of eight in a base. Causes: explosions (4, probably creepers), a potion (2, probably a witch), arrows (2). Nobody burned.
  - A minute or three later most were back on their ground: pack 7 and 8 of 8, base 7 of 8, holdfast 5 and 4 of 5, stronghold 9 and 9 of 9. One scattered band was out of sight by the end and not followed further. The four who were left of the base stood outside it, about 155 blocks from the survivor.
  - Mean tick 2 to 6 ms while they lived and fought. While running through new land 4 to 22 ms, the worst single tick 409 ms, probably land being generated.
  - Built by hand: scattered 8685 ticks, pack 6246, base 9897, holdfast 22,162, all without a missing block. **The stronghold was not finished after 26,000 ticks** (187 of 294 steps; most of the time went into levelling uneven ground).
- **Fails now and then, not fixed here:**
  - `nineOriginalResidentsReachARearSurvivorOutsideBothWalls`, 13 of 73 repeats and the last full run: one of nine dies in the crowd around the survivor. Mostly arrows of their own hunters; the crossbow fix is on `claude/project-thread-yvqst0` (pull request 10).
  - `theOthersGoOnWithoutWhoeverIsTrapped` 4 of 271, `everybodyWalksOutOfEveryCornerThemselves` 2 of 271 (first camp model only), `aBandThatFindsItDesertedLivesThere` 1 of 24. Causes not found.
- **Tests:** full run on `adb0e8e` (Actions 52616778255): JUnit passed, GameTests 807 of 808; the one was `nineOriginalResidentsReachARearSurvivorOutsideBothWalls`. Before the four fixes, on `aa8ef59`, 803 of 803 (52595726330); it had fewer tests.
- **Not checked:** a real play session, two players over a real network, a real older save, the seat pose and sitting down in a real client.

## 2026-12-28 - THREE TIERS OF SETTLEMENT, NOT INSTALLED

Branch `claude/sharp-gates-c5lz4a`; `claude/named-stronghold` and `claude/scattered-encampment` are merged into it. Overview and measured comparison: [Settlements](docs/SETTLEMENTS.md).

- **Lower tier, new:** bands led by a Scattered or a Pack stop somewhere for a few days: [Encampments](docs/ENCAMPMENT.md). About one lived in per 1000 x 1000 blocks from the first day on; it can be switched off (`camps.encampmentsEnabled`).
- **Middle tier:** the camp as it was, for bands led by a Hunter. Not redesigned.
- **Upper tier, new:** Named crews live behind two walls: [Stronghold](docs/STRONGHOLD.md).
- **Who lives where** follows from who leads (`PopulationGroup.settlement()`) and is not saved. Camps that already stand stay what they are.
- `/crossednomad camp spawn|build <size> [scattered|pack|base|stronghold]`; without a kind it is a base behind a Hunter.
- **Faults found on the way, also in the middle tier**, each with a test that failed first:
  - *Stuck in the gateway:* with a survivor beside or behind the camp, those who came out were on the same side of the wall as the survivor and nobody told them to go round (`CampLife.between`, `along`).
  - *A head on a stake stopped them:* vanilla led walks through it and the check for a safe walk refused them all (`HeadStakeBlock.canPathfindThrough`).
  - *A party coming home* was sent back to the front out of a deep gate (`PopulationDirector.comeIn`).
  - *Burned to death on the edge of the campfire:* the check for standing in the fire looked at the middle of the body only, the game burns whoever touches it (`CampLife.burns`). It happened in 9 of 36 runs of an encampment with half of it broken, and in none of 36 since.
- **Dot, `tiers-1` on `c8b5efd`, FAIL:** looks, damage, building with a restart, a camp from `ac059c1` and tick times passed. Fixed since:
  - *Four of five stayed inside when the survivor was suddenly behind the wall.* They forgot whom they were after: ten seconds without seeing somebody is less than the way out takes, and for a Pack the far gate was also beyond the distance it follows. Whoever is really on the way around now goes on for up to 30 seconds more and 24 blocks farther (`WayAroundMemory`). The older tests gave them their target, which nobody ever forgets. With natural noticing and their own weapons 167 of 168 came out, in 24 camps of three kinds; before, about a quarter of those in strongholds did not.
  - *Work per camp in the world while chasing:* only camps nearby are asked for their plan now (`PopulationCamp.beside`).
  - Not reproduced: somebody standing in front of a holdfast for 127 seconds. In 15 camps over 8000 ticks nobody stood for more than 130 ticks, and 24 of 24 parties came home within 545.
  - Not finished by Dot: finding an encampment by exploring without commands.
- **Changed tests:** `CampConstructionTest` asks for steps only in the parts the first camp model has; the five parts of the stronghold must be empty there.
- **Known and left alone:** in `raider_camp` the foot of the tower ladder is in the way of a walk; designs that are out never change. Vanilla now and then calls a good cell blocked and that path is refused. A single failed path search during a chase around a camp takes up to 17 to 36 ms.
- **Tests:** JUnit 865/865. GameTests 781/782 in the last full run (cloud, three groups). Two rare failures were known, neither explained nor fixed (the first is explained and fixed in the entry above):
  - `thoseShutInOpenOneFenceAndLeave` failed in that run, and alone in 2 of 100 runs against 0 of 80 before the pursuit fix. There is no camp in that test, and without one the fix does nothing.
  - `everybodyWalksOutOfEveryCornerThemselves` at one bed of the first camp model, in the full run before; alone 1 of 40, and 1 of 20 before the stronghold fixes. New camps do not use that model.
- **Not checked:** a real play session, two players over a real network, a real older save.

## 2026-12-27 - CAMPS REBUILT ON A STRUCTURE FRAMEWORK, NOT INSTALLED

Branch `claude/sharp-gates-c5lz4a`. How it works and how to add a kind of base: `docs/STRUCTURES.md`; living and building in it: `docs/CAMP_LIFE.md`.

- **Why the old camp could not be used:** it was a Blockbench model cut into 544 pieces. Shapes did not match what was drawn, 42 pieces had no collision, linked things broke apart, and the ladder ended where one had to stand.
- **Now:** new camps are drawn from a seed out of real blocks (`structure/`), three designs, any direction. Camps in existing worlds keep their blocks and layout.
- **Building:** in phases that are finished before the next begins, and faster (`buildingDays` 0.25, `builders` 5 instead of `constructionDays` 2, `maxBuilders` 3; the old keys are ignored). Material for a phase is taken all at once.
- **Getting in to a player inside:** whoever finds no way walks round to the gate. Two older faults in shared walking code came up with it, each with a test in `CampEntryGameTests` that failed first:
  - *Named Crew froze in front of an open door.* The brake against stepping into a void took a doorway for one, because an open leaf leaves no room for a whole body in the middle of the cell (`CrossedGroundMoveControl.isUnsupportedPursuitStep`).
  - *Two at one narrow door blocked each other for good.* Whoever yielded stood still with a shoulder in the doorway. Now they give ground (`CrossedTraversalGoal.makeRoomFor`).
- **Changed test:** `PopulationWarningTest.aWorldWithoutNights...` uses seed 4 instead of 3. Its assertions are the same; over 60 seeds the old code missed it 7 times and the new code 3 times.
- **Dot, `structures-1` on `380a46a`, FAIL:** exploring, sleep, getting in, restart and a copied old world passed; a watched build of eight took 5:47 in order; 1.25 ms a tick without a camp, 1.42 with one. Found and fixed since:
  - *The fence was begun before the tower was done* (once in Dot's two test runs). A piece that had failed eight times was skipped, and with it the rest of its phase. Now the phase waits, and they look for a place to work from farther off. `whatWentWrongManyTimesIsStillFinishedFirst` failed first.
  - *Left behind on the tower:* whoever was saved on the platform, on the way to the ladder, came back without a way down. Found while repeating the tests. `whoeverIsSavedOnThePlatformStillComesDown` failed first.
  - Three tests only passed with luck: one sent a sleeper to bed once and never again (Dot's second failure, not reproduced here in 60 runs), one needed six short activities to overlap, one interrupted its own climber. 540 repeated runs passed afterwards.
  - *The pot drops in Creative when its support is broken:* left as it is, like a lantern in vanilla.
  - Not settled: with nobody told to, nobody marked the board in Dot's 12,000 ticks.
- **Dot, `structures-2` on `f6a1232`, FAIL:** phase order, a real save and reload on the platform, two clients on one machine (poses, taken beds, broken board) and three focused test runs passed. One of two watched camps of eight never got its cooking pot. Fixed since:
  - *What hangs on something was forgotten:* somebody hung up the pot while the beam was still being put up by somebody else. It did not fit, was left out and counted as built. The banners on the fence had the same fault. Now such a piece waits for what it hangs on (`CampPlan.Step.hangsOn`). `whatHangsOnSomethingWaitsForIt` failed first, and the building tests now compare every block of a finished phase with the plan. 42 repeated builds and 36 camps from different seeds were complete.
  - *Marking the board* is more likely now (weight 0.35 to 0.9, 0.9 to 1.6 when planning), because again nobody did it unasked in 12,000 ticks. Whether that is enough has not been measured.
  - Untested: two clients over a real network, and building on a hillside in the live game.
- **Dot, `structures-3` on `0e67c79`, PASS:** four watched camps complete in every block and in order (279 to 388 seconds); in ten minutes three of eight went out for supplies, came back and were still there after a restart, so a short roster can simply mean a party is out. Since then:
  - *Lost in the middle of the world after a save* (Dot's remark, confirmed): whoever was out of sight was saved without their position and came back as standing at 0/0. In a camp 3000 blocks from there nobody of them could turn up at home for some twelve minutes. The position is saved now; from older saves, where it is missing, they may turn up at once. Two tests in `PopulationMemberTest` failed first. Dot, `structures-4` on `ac059c1`, PASS: at x 3200 all eight were back home as fast with a restart as without one, nobody missing or there twice. A real older save was not tried.
  - *Marking the board:* Dot saw none again in 12,000 ticks. In 24 finished camps of eight in a GameTest world, 12,000 ticks each, all were marked, one to eight times. The difference is not explained.
- **Tests:** GameTests 733/733 in the cloud session (three groups), JUnit 834/834. `preservesNativePursuitOnSameDryBank` failed once in the full run before, while still setting up, and has passed every time since (Dot's run included); the cause is unknown.
- **Seen in a real client** (cloud, software rendering, one camp with nine people): sleeping, sitting, by the fire, on the tower. Not caught in a picture: climbing, marking the board.
- **Not checked:** several players, a camp in an old world in a real client, frame rate, the user's worlds.

## 2026-12-27 - CROSSED ANIMATIONS: STRIDES THAT FIT THE SPEED, BODIES THAT BEND, NOT INSTALLED

Reported: the animation does not match their speed and they feel too stiff. Client only; AI, combat, damage timing and hitboxes unchanged.

- **Cause, speed:** measured live, they wander at 1.2 to 2.25 px a tick and chase at 3.6 to 4.7. The walk covered that with 8 px steps, over two strides a second. Now a walking stride takes 10 to 20 ticks and a running one 8 to 15 (`stridesFitTheGround`).
- **Feet:** `CrossedMotion.tread` keeps every boot on its spot in the world until it steps, also while the body starts, turns, moves sideways or stops (`bootsHoldTheirSpotWhateverTheBodyDoes`).
- **Cause, stiffness:** the torso was one rigid box. It is now cut at the waist (people and armor), the hips turn against the shoulders, shoulders follow the arms, and the springs are softer except during a blow.
- **Brute:** keeps his authored run, whose stride already fits his speed.
- **Tests:** full build green in one unsharded run: JUnit 825/825 (2 new), GameTests 711/711. JAR `crossednomad-0.1.1.jar`, SHA-256 `32b07b726893e6fc1e640c557fefc2c0179394e25dbd7f7e7be5d4ec4c39c665`.
- **Seen in the client (software renderer):** walk, chase, idle, attack, hurt, death, jump, swim, climb, armor, camp.
- **Found in review, 2026-12-29, fixed:** on `ebaa196` a swimmer's arms no longer went with the speed, and now and then skipped half a stroke: whoever is off the ground does not stride, and the stride clock was set back every frame. It now runs on there (`swimmersStrokeAsFastAsTheySwim`, red before). The JAR hash above is from before this fix.
- **Swimming reworked, 2026-12-29 and 30:** strong swimmers do a crawl: an arm reaches and glides, pulls below the body with a bent elbow and comes back low over the water, elbow first (`CRAWL`, one round in 12 steps), with rolling shoulders, stretched legs and a flutter kick. An earlier version turned straight arms in whole circles and looked like a helicopter to the user. The strokes have their own clock (`State.stroke`), about 2.4 blocks a round at chase speed. Swimming speed is unchanged (0.70 of the running speed).
- **Blows in the water, 2026-12-30:** `WATER_SMASH`, `WATER_STAB`, `WATER_HOOK`, `WATER_GRAB` for whoever lies level; before, the blows from land went down into the depth and the Brute had none there. Drawing only: damage, timing and reach are as before. Seen in the real client (Actions 52681064491, 52682492602, software rendering). There a level swimmer's head was inside the victim, because it comes as close as on land but lies at full length; it is now drawn farther back near one (`Input.victim`, `State.back`; `swimmersStrikeWithoutTheirHeadInsideTheVictim`).
- **Climbing out of the water, 2026-12-30:** `State.leave`, drawing only; nothing about the real movement changed. No clip: each hand looks for the edge ahead of it (`feel`, rays once a tick), takes hold as soon as it is in reach and stays on that spot (`Rig.grab`, two-bone arm), the body leans as far as the bank leaves room, one knee comes up as the edge comes down to it, and above it they go on all fours and stand up, sooner when fast. Height, distance, angle and speed of the real way out shape it. `State.tilt` is now the one place that says how far a swimmer lies. Test: `theyClimbOutWhereverTheBankIs` (648 climbs). Seen in the real client on a low bank, a bank one block higher, at an angle and with a Brute (same runs). At a half slab bank a Named pressed against it first and got out about seven seconds after it started, 8 blocks to the side; that is movement, not drawing, and not changed here.
- **Swimmers at banks and walls, 2026-12-29:** both found by Dot, both older than this branch. (1) `Crossed.travel` pushed every swimmer up at 0.3 against a bank, 0.7 blocks too high for a level one; `CrossedSwimMotion.leaveWater` now takes the height of the bank, 0.3 stays the most. This is server movement, not only looks. The planned exit over a half block bank renewed its lift every tick and floated up to 0.87 over it; `shoreCrossingVelocity` holds it at 0.25 and lets it down near the middle of the landing (lower at the edge, it counts as landed there and stays). `CrossedGroundMoveControl` took slabs for a void and froze Named on them. (2) A swimmer drawn flat reached into a wall ahead; `CrossedMotion.room` looks for walls and `lying` stands the body up as far as it must. It never turns them head down there: the first version did and flipped near a wall (Dot, `ed8a916`). Drawing only, the hitbox is unchanged. Not yet seen in the real client.
- **Not checked:** real GPU, shaders, Sodium, several players, play by hand.

## 2026-12-27 - GIVING UP A CHASE HOLDS, NOT INSTALLED

- **Dot, `final-2` on `bcecb61`, FAIL:** retreat, controlled stale pursuit, pursuit in sight and cost passed. In an extra run a stuck Named gave the player up five times and had them back one tick later each time, while another Named was fighting the player.
- **Cause:** a follower takes over its leader's target whenever it picks an objective, and a leader takes over any player a member sees. Neither asked whether that person had just given up. Reproduced both ways in `StalledPursuitGameTests` (player back unseen for 458 of 458 ticks).
- **Fix:** `Crossed.hasGivenUpOn`: for two minutes the crew cannot hand the same player back (leader's target, shared sighting, change of focus, call for help) unless they see the player themselves. Their own senses are untouched, and nobody else's pursuit ends.
- **Left as it is:** raids assign defenders on their own terms (`RaidDestruction`) and end a stalemate themselves. After the two minutes the crew may hand the player over again. Why that Named had no way from (-17.4, 92, -54.6) is not known.
- **Tests on `81eab7b`:** JUnit 823/823, GameTests 711/711 in the cloud session (three shards) and green on GitHub (52046308688).
- **Dot, `final-3` on `81eab7b`, PASS:** real client, same Named: gave up after 60 s and stayed without the player for 110 s while its leader kept them in sight 19 blocks away; took them up again the moment it saw them. JAR SHA-256 `35dc9b67ceba69f6efddf04617e5279eb5b915c1f10acd25a603597a265e33c0`, built by Dot.
- **Not checked:** where somebody goes after giving up in open terrain (Dot's was caged), a whole escape from every pursuer, several players, the user's worlds.

## 2026-12-26 - EVERYTHING TOGETHER ON PULL REQUEST 6, NOT INSTALLED, NOT MERGED

Branch `claude/busy-ride-ypql9k`: pull requests 1, 2, 4, 5 and 7. The default branch is unchanged; merging waits for the user.

- **Put together by hand:** only this file and the place in `PopulationGameTests` where 4 and 5 both added tests. Camps and raid tactics were read side by side: builders are only bound to their camp while the group is at home, so a raid or a village attack frees them.
- **Fault found in the raid tactics, not from the camps:** `whileOneOutOfReachIsWatchedSomeOfThemTurnToThePlace` failed at random (18 of 90 runs, also without the camps). A raid only knew its members after its first five-second round, so a defender seen before that was ignored. `CrossedRaidManager.begin` now reports them at once: 0 of 60. The new test `whoeverIsSeenOnTheWayInIsNotForgotten` failed 16 of 16 without the fix and passed 16 of 16 with it.
- **Dot, all of it together (`final-1` on `8937a20`, FAIL):** defenders first, no fence or board broken, save and reload, attack on a half-built camp and cost passed. Two faults, both reproduced here and fixed, each with a test that failed first:
  - *A Hunter stood on a fence for two minutes after the raid, the band stayed inside it.* Climbing down was refused by the safety check, retreating bands had no way over land, and nobody opened a way out. Rules: `docs/RAID_TACTICS_2026-12-26.md`, "Getting away again". `RetreatGameTests`: 0 of 6 out after 2400 ticks before, all 6 out after 546 to 1031 now, one fence opened.
  - *A Named stood still for five minutes after a player it neither saw nor could reach.* Nothing ended a pursuit within twice the sight range. Now a minute of standing still (3 blocks) without sight, a usable way or terrain work ends it, and they look where they last saw the player. `StalledPursuitGameTests`; whoever is in sight is never given up.
  - Dot could not certify that every builder walks the whole way to a raid: four went on as records out of view.
- **Seen, not changed:** `RaidDestruction.wayAround` only looks at floors, so it takes a closed fence for passable and raiders open one later than intended. Raids passed Dot's test this way.
  - The first version of that rule (20 seconds, whether or not there was a way) was wrong: in a crowd, people waiting their turn gave up, and `NamedCrewP43PlannerEvidenceGameTests` caught it.
- **Known random failure:** `realMovingSurvivalPlayerRevealsActualStarvationOrDuplicateWork` failed once here and passed 9 of 9 afterwards; the cause is the entity cramming described further down.
- **Tests on `678b1c5`:** JUnit green, 709/709 GameTests in the cloud session (six shards). GitHub (52006370133) 708/709: in `defendersComeFirstAndOnlyThenIsThePlaceWrecked` the golems killed 5 of 14 and the raid broke up at tick 405. That fight alone, 30 times each on `8937a20` and `678b1c5`: never broke up early, 9 to 13 left on both. So it can happen, but nothing points to this change.
- **Old random failures seen again:** `everybodyWalksOutOfEveryCornerThemselves` once on GitHub, then 9 of 9; `whoeverSatByTheFireStillSitsThereAfterwards` once in 9.
- **Not checked:** all parts together in a real client, several players, the user's worlds.

## 2026-12-26 - RAIDS FIGHT FIRST, OPEN ONE WAY IN, WRECK TOGETHER, LEAVE; NOT INSTALLED

Reported: a village raid spent five minutes breaking fences one by one. Cause, rules, measurements: `docs/RAID_TACTICS_2026-12-26.md`.

- **Cause:** fences were the cheapest target in `RaidOperation.pick`, and nothing decided for the group whether to fight or to wreck.
- **Now:** defenders first, one opening, spread-out wrecking with guards, paced fire, a real ending for raids and village attacks.
- **Measured, same closed fence:** 21 fences and 4 other blocks before, 1 and 23 after.
- **Unchanged:** budgets, breaking speed, protected blocks, eligibility, population, scouting. Furnaces stay protected; targeting them awaits approval.
- **Tests:** JUnit 801/801, all 693 GameTests on the final code (six shards), 7 of them new. The village and closed-fence tests failed before the change.
- **Not checked:** live world, several players, real villages with many pens.
- **Known limit:** two healthy golems often beat ten Hunters.
- **Install:** not installed. JAR SHA-256 `7270d55cd61c9a91794cb0501a01fa42b23e350fb692978756c24919da4a3b0f`, built in the cloud.

## 2026-12-26 - HALF-BUILT CAMPS, NOT INSTALLED

Branch `claude/half-built-camps`, on top of `1cd9540` (pull request 4). Camps are put up bit by bit by the people who live in them. Rules, settings, numbers, picture: `docs/CAMP_LIFE.md`, "Building it".

- **Old saves:** camps from before stay complete. `camps.constructionEnabled=false` brings back the old way.
- **Finished at first sight:** 72% of 237 camps in the simulation (three habits, 24 worlds, 100 days each); 56 to 58% for somebody settled, 90% for a traveller. A model, not real play.
- **Tests:** `CampConstructionTest` (10) and `CampConstructionGameTests` (9), all new. The first 13 came after the code; to show that they catch something, five faults were put in on purpose (material for free, appearing in view, building over a chest, both limits on digging) and each turned a test red.
- **Full GameTests on GitHub:** green on `7666835` (run 51934700927). The run before, on `93b105a`, had `theyPutItUpWithTheirOwnHands` red.
- **What that test found:** builders stood on half-built walls or inside the shelter and were walled in; one place that could not be reached held up everything. They now work from outside and remember such places. Part of the red was the test itself: its chunks were only held for 6000 ticks. `Site.hold()` renews that; what the older camp tests check is unchanged.
- **Dot, RTX 3070 (`camps-1`, FAIL on `12c0f4b`):** save and reload, natural discovery and cost passed. The work stood still for over 3 minutes by day. Reproduced on the same seed and place. Cause: a band counted as at home only while its leader was within 40 blocks; the leader ran after a sheep, the camp stopped and the others followed. Two more: parties took up to seven of eight people, and people up on a hill claimed work they could not reach.
- **Fixed since,** with two tests that failed first (`neitherSheepNorAStrayLeaderStopTheWork`, `withMaterialThereHalfOfThemStayAndBuild`). At both of Dot's places the work then went on in every 1000 ticks watched. Because bands now stay with it, `constructionDays` went from 1.5 to 2 to keep the 70/30 mix.
- **Dot (`camps-1b` on `20aaea6`, FAIL only over time):** at the default pace the work went on, longest gap 27 s, planks untouched, 8.4 ms average. With `constructionDays` 0.12 the shelter took 14,200 ticks instead of the 6000 to 8000 expected. Returning parties were not fully watched.
- **Cause and fix:** hunters and scouts searched around the traces of old fights, their own included, ahead of any work; up to two of five people were off the site for thousands of ticks. While there is work only explosions and alarm bells count (`Crossed.isSettled`). Now 7000 to 7500 ticks at the same place, three runs, and about 9000 on seed 20261; nobody standing about there was without a way out for more than 60 ticks. Test that failed first: `onlyALoudNoiseDrawsBuildersAway`. In finished camps hunters still follow such traces, as before.
- **Coming home to walls:** `whoeverComesBackToAHalfBuiltCampIsNotWalledIn`, four people out and back while the fence goes up; nobody shut in.
- **Full GameTests on `20aaea6`:** green, one run (51947423317). On `69b05d1`: green, one run (51955831781).
- **Dot (`camps-1c` on `69b05d1`, PASS):** shelter 5830 ticks after setup, whole plan 113/113 after 19,650, 4.6 ms average. Nobody shut in: everybody who was at the camp and awake had a way out, the longest gap 5 s. Limits: four of the eight walked through the gate; the other four were out the whole time.
- **Dot's follow-up, reproduced and fixed:** that party of four never got home. Two faults. (1) Nobody ever gave up an animal out of reach; one stood still for 10,500 ticks, and a reload freed them because targets are not saved. (2) Below a steep river bank the party went up and down by eye for 10,000 ticks and more. Now they look for the way over land. Same river, seed 642031, last six runs: all home after 2400 to 4800 ticks; before, two of three not within 10,000.
- **What "home" means there:** the party counts as home 2400 ticks after the first are in. Somebody still outside then follows on their own.
- **Dot (`camps-1d` on `70792e6`, PASS):** a party of four, placed at the river bank by the test, walked back to the camp in 2671, 3113, 3305 and 6290 ticks, no reload, longest standing still 618 ticks, 5.3 ms average. Limits: one controlled trial; "back" means within 12 blocks of the middle, not through the gate. The slowest was still outside when the group merged and came in on its own.
- **The odd spot:** before the last changes one straggler stood 5000 ticks at -62, 63, 55 on that river; the cause was never found. Dot's slowest started there and got home.
- **Full GameTests on `70792e6`:** green, one run (51976598047). Nothing is open from Dot on PR #7.
- **Tests for it, both red first:** `anAnimalOutOfReachDoesNotKeepAPartyOut`, `aPartyFindsTheWayHomeRoundACliff`. `whoeverComesBackToAHalfBuiltCampIsNotWalledIn` counted sleepers as shut in and failed at random; now it looks at those on their feet, and in the end everybody has to find the gate. `aHiddenCampIsCutIntoTheHill` failed now and then because it looked before the entities of the chunks were loaded; it waits for them now.
- **Dot's open question:** every patch of ground that changes in view has somebody digging beside it (now checked every tick). Up to four level patches a second for each digger is intended; the last one ends the digging in the same tick.
- **By hand on natural land,** at a faster pace: from bare ground through shelter and stores into the fence, two places. Planks put where shelter and fence belong stayed, with no camp block touching them.
- **Natural land:** 14 hillside camps on two seeds, 153 to 347 blocks dug, nothing changed outside.
- **Client (Xvfb, software rendering, flat world):** one camp from bare ground to most of the fence; digging, hammering, fetching from close up. Found there: they dug with their sword, blade up.
- **Also changed:** held items of all but the Brute were drawn twice (once by vanilla, once by us); now once.
- **Not checked:** several players, hand play, the user's worlds, a camp finished by hand up to the tower, a raid on a half-built camp in a real client.
- **Known limits:** nobody climbs, tall parts are put up from the ground; by night it is slow.
- **Overlap:** pull request 6 changes the same population files. Merging will need care in `PopulationEngine`, `PopulationDirector` and `CampLife`.

## 2026-12-26 - RAID DAMAGE, FOOD, WORLD AGE, NAMED CREWS, NOT INSTALLED

Four systems on the existing population records. Rules, settings, measurements, pictures: `docs/SURVIVAL_SYSTEMS_2026-12-25.md`.

- **Raids** wreck fences, doors, windows and crops within one shared, saved budget and boundary, and may set fires that burn nothing else.
- **Groups eat.** What they eat was carried home from land that runs out. Shortage makes them forage, move, split and starve.
- **New worlds start mild.** Until day 10 almost only Scattered; the usual mix by day 80. Worlds from before are old ones.
- **Named crews are founded, not placed:** 1.6 per 100 simulated days, never more than 4.
- **Review:** an independent review found 12 faults, all fixed. The largest: a resumed raid could break without limit.
- **Switches off** equals the version before, number for number (simulation, six habits, 3 seeds, 60 days).
- **Tests:** JUnit 799/799 and the four raid GameTests on the final code. All GameTests green on GitHub for `a45010d` (run 51864710498).
- **Dot, RTX 3070 (`survival-1`, BLOCKED, no failure):** house raid, fire and restart in the middle of a raid worked. A village attack passed in `survival-2`; 100% arson was not reached. Found: spreading fire was counted as lit; now counted apart, same total limit.
- **Changed test setup:** in `CampLifeGameTests` the scripted party now really collects before walking home. What it checks is unchanged.
- **Real Minecraft (Xvfb, software rendering, dedicated server):** a raid with fire, a party leaving and one returning, a founded crew before and after a restart, one world from day 0 to 106.
- **Not checked:** several players, Sodium, shaders, hand play, the user's worlds. Crew hunts, succession, starvation and wrecked villages were not seen live.
- **Raids that never arrived, fixed:** bands on their way chased every animal until the raid was called off (found by Dot in `survival-2`). Older than these systems. Five of five raids arrived afterwards in a real server.
- **Raids stopped by water and ravines, fixed:** they were put back on the bank they came from, saw only 20 blocks ahead, and dropped their way at 64 blocks. 23 of 24 raids on natural land arrive, 17 of 24 before. RED-GREEN GameTests for a river and a ravine. JUnit 808/808 on `6d6de89`.
- **Known limit:** over rough land a raid can take minutes; one of 24 did not arrive within 200 seconds.
- **Dot, `survival-4`, on `dfdccbf`:** arrival and average cost PASS (4/4), coming and going in view at a wide lake not cleared. It lost members down a stepped chasm; fixed since, reproduced and tested here. JUnit 810/810, full GameTests green on `b6d0912` (run 51918861063).
- **Coming and going at the wide lake, checked headless:** seed 20261, player at -41, 198 looking across the lake, three raids: 67 bodies came or went, none within 128 blocks in view (nearest 129), nobody died, all arrived. Dot, `survival-4b`, on `1cd9540`, real client: PASS, 9 changes, none within 128 blocks, nobody lost, arrived in 60 seconds. That was a band of five; a crowded one was seen headless only.
- **Open:** single ticks of about 100 ms while a band travels, mostly the older terrain planner.
- **Random test, older than this:** `theOthersGoOnWithoutWhoeverIsTrapped` fails now and then (1 of 7 on `c46a62f`, 0 of 10 locally and once on GitHub on `6d6de89`). Cause not looked into. `whoeverSatByTheFireStillSitsThereAfterwards` failed once in 10. `everybodyWalksOutOfEveryCornerThemselves` failed once on GitHub on `8140483` (run 51912094660), as it had on `f38c71d` before passing there. The full GitHub run of the same code on `5c2f43a` (run 51913493948) is green; the two before it each had one of these camp tests red.
- **Dot, `survival-3`, PASS:** four of four raids arrived, fires at 100% arson stayed within the limits and went out.
- **Install:** not installed. JAR SHA-256 `552928da37c8815c6ac1040f94d71858b896d5984584887362055ccd918ec0d8`, built in the cloud.

## 2026-12-25 - PEOPLE, ANIMATIONS AND CAMPS IN ONE BUILD, NOT INSTALLED

Pull request 3 (jointed people and `CrossedMotion`) is merged into the camp branch as `63e9ccf`. No conflicts, nothing changed by hand.

- **Tests on `63e9ccf`:** GitHub GameTests run 51837578032 and build/JUnit run 51837585236, both green.
- **Client (Xvfb, software rendering):** all camp activities with the new people and with the Brute, and a populated camp by day and night with armor. Still pictures only.
- **Not a bug:** in a test scene with AI switched off and a spectator camera, a whole band can vanish. `PopulationDirector.goRound` folds a stuck band no player can see, and spectators do not count.
- **Not checked:** real graphics card, Sodium, shaders, several players, hand play.
- **Install:** not installed. JAR SHA-256 `a85ddfd83f50bb1dfb02c44a62f3a007ed956406383640a92e2c2f223cba4db6`, built in the cloud from `63e9ccf`.

## 2026-12-25 - LIVELIER CROSSED, NOT INSTALLED

The user found the first version of the animations too stiff. Still client only: AI, damage, hitboxes and damage timing unchanged.

- **Faces:** jaws that open, teeth, tongue, blinking (`research/models/crossed_people/README.md`). The Brute's jaw moves too.
- **Weight:** everything above the hips hangs on springs (`CrossedMotion.State.follow`), so it lags and swings past. Stiff while a blow lands, so that the contact pose stays on the damage tick. Feet are exact.
- **Behavior:** idle with real steps, quick glances and 13 gestures; feints, screams and beckoning between blows; three reactions to spotting prey; five ways of running; three of coming down from a jump. The Brute's held combat stance gets the same restlessness on top.
- **Crash fixed:** a Brute who went out of view during a wind-up and was striking when he came back crashed the client (`BruteAnimator`, in the branch since `52c4610`). RED test: `aBlowAfterTimeUnseenDoesNotCrash`.
- **Tests:** full build passed, JUnit 782/782, GameTests 680/680 (code of `5a1e91e`, cloud session).
- **Client (Xvfb, software rendering, dedicated server):** all eleven in idle, walk, sprint, attack, jump, hurt and death, 60 at once, faces of nine close up. Also swimming, climbing (lifted by command), armor, axe, bow, crossbow and a camp.
- **Not checked:** frame rate on a real graphics card, Sodium, shaders, several players, hand play.
- **Install:** not installed. JAR SHA-256 `a96b71b88096cf1f3e507da37a4420b21855fcb73a1e252d36583bdcb7c7dbf6`, built in the cloud.

## 2026-12-25 - EVERY CROSSED MOVES LIKE A PERSON, NOT INSTALLED

All Crossed have elbows, knees and ankles and one custom motion system (`client/CrossedMotion`) instead of the vanilla zombie animation. Hunter and Named got two modelled people each. Models and checks: `research/models/crossed_people/README.md`.

- **Gameplay:** AI, damage, hitboxes and damage timing unchanged. One new synced boolean, `Crossed.isWindingUp`, lets the client show the wind-up before the hit.
- **Models, two rounds:** `audit.py` found 11 to 19 pairs of flickering faces on each old model, now 0. Extreme poses of the ten people checked from several sides.
- **Final code:** build passed, JUnit 781/781, GameTests 680/680 (code of `ff61096`, cloud session).
- **Client (Xvfb, software rendering, dedicated server):** all eleven in idle, walk, sprint, attack, jump, hurt and death; swimming; climbing (lifted by command, nobody climbed a ladder on their own in that scene); armor, axe, bow, crossbow; camp seats and beds; 60 at once.
- **Cost:** 500 bodies posed in about 0.5 ms a frame (JUnit, CPU only, without drawing).
- **Drawn lower in deep water:** the body is drawn 14 px below its true place while treading, because vanilla floating holds it far out of the water. The hitbox does not move.
- **Not checked:** frame rate on a real graphics card, Sodium, shaders, several players, hand play, riding, the crawl stroke of strong swimmers.
- **Unused now:** `hunter_crossed.png`, `named_crew_crossed.png`; left in place.
- **Install:** not installed. JAR SHA-256 `6092f88caafdbc138ff83988a7d293af563b2a5b3bf96ffefd1409d083e1eb06`, built in the cloud.

## 2026-12-25 - SIX FACES FOR THE ORDINARY CROSSED, NOT INSTALLED

Scattered and Pack Crossed are now one of six modelled people, chosen by UUID, instead of the flat placeholder. Rules and how to rebuild: `research/models/crossed_people/README.md`. Client only; no AI, spawning, saving or networking changed.

- **Armor bug fixed on the way:** the armor layers of all Crossed were declared 64x64 although vanilla armor textures are 64x32, so armor was drawn garbled. This also changes how Hunter and Named look in armor.
- **JUnit:** 772/772, build passed. New: `CrossedPeopleTest` (2).
- **Client (Xvfb, software rendering, dedicated server):** all six from the front and back, with weapons, leather, chain and iron, and a group chasing a villager. The Blockbench projects open in the web version of Blockbench.
- **Not checked:** GameTests were not run; camp poses and swimming with the new models, Hunter and Named in armor, Sodium, shaders, hand play.
- **Install:** not installed.

## 2026-12-25 - CAMPS PEOPLE LIVE IN, NOT INSTALLED

Bands that live in one place put up the approved raider camp out of sight and go about their own business there. What they do, rules, settings, commands: `docs/CAMP_LIFE.md`.

- **Full suites on `2e6bf79`:** GameTests 680/680 (Actions 51786988840, and once in the cloud session). Build and JUnit passed on `4bbee40`, which only changes this file.
- **Full suites on `1105ac3`:** GameTests 679/679 (Actions 51779038256), build and JUnit passed (51779046109). A run in the cloud session failed only `fourIndependentPartiesShareOneNarrowBridgeWithoutConstructionFights`. That one is rare and older than the camps: 3 of 600 repetitions on the code before them, 1 of 300 now. Not fixed.
- **Full suites on `b41f350`:** GameTests 678/678 (Actions 51768082930, and twice in the cloud session), build and JUnit passed (51768090804). On `f38c71d` one of two runs left four people on the sleeping platform in `everybodyWalksOutOfEveryCornerThemselves` (Actions 51765951462). They had gone to bed right beside the spot they were put at, which the test took for being stuck; it now wakes them once and they have to walk out from there.
- **New tests:** `CampLifeGameTests` (11) and `CampEngineTest`. The 11 were repeated locally until 10 runs in a row passed.
- **Bugs found and fixed on the way:** people trapped between log and fire, one of them burning to death; parties running into the fence instead of using the gate; stragglers pulled back by the older formation rule and then standing still; companions killing each other over a stray arrow (`RevengeGoal` now ignores other Crossed); a crash when a party thought again after its home was gone.
- **Exception to the MOVE rule:** `CampRole.shuffle`, at most 3.2 blocks, collisions apply. See `docs/ARCHITECTURE.md`.
- **`namedPursuesFromActuallyDryBank`:** hit its own setup limit (360 ticks for a chunk) in every full run up to `981b9a6`, before testing anything, and once before there were camps (Actions 51719213043). `isChunkLoaded` there means that entities are loaded. A probe in a full run showed the chunk finished while the notice to the entity manager was still queued. The test now lets the server work off its queue while it waits; limit and assertions are unchanged. Pausing, releasing the camp tests' chunks and loading neighbours up front had not helped.
- **Live test `camp-1` (Dot, `3025344`):** passed variety, night, fire and reload; failed on seats, scavenging and jumps. Since then: whoever sits or lies cannot be shoved off their place; a person who went out of sight turns up elsewhere only after the time the walk takes (`PopulationMember.couldHaveReached`); stragglers try other ways and are counted as "on their way back"; a party that stands about tries another way after 3 seconds; everybody heading for a camp goes to its gate instead of its middle, which is a camp piece nobody can stand on.
- **Live test `camp-2` (Dot, `af82bc5`):** seats and log passed; lowering into a seat and lying down were not seen clearly. One person came back 3.5 blocks farther than the walk allows, because the rule measured to the middle of the group; it now measures to the very spot. Nobody shook off the pursuers by running 268 blocks in the open, so settling down after an escape is still unverified live. Pursuit itself was not changed.
- **Live test `camp-3` (Dot, `96a44d3`):** no jump beyond the walk any more. A scavenging party was counted as home on the far side of the camp; it now counts once everybody with a body has walked in through the gate (after two minutes at the latest, `PopulationDirector.cameIn`). Still unverified live: settling down after a real escape (they broke into or were already inside every shelter tried), and the lowering onto a seat or bedroll.
- **Live test `camp-4` (Dot, `d32a61a`): passed.** Home through the gate, and after a real escape four were busy again 46 seconds after the last one lost the player. Not seen: the lowering onto a seat. The party had turned back after 13 blocks, which led to the next point.
- **Live test `camp-5` (Dot, `4e00bd5`), the last of five rounds:** a party got 69 blocks out, nobody was lost without a cause, clean log. Failed: one who had come in strolled out again and was counted as home from 10.6 blocks away. Whoever goes out again now has to come in again before the party counts (2 of 18 before, 0 of 36 after); not tested live any more. The lowering onto seats and bedrolls was never seen clearly.
- `whoeverStumblesIntoTheFireGetsOut` failed once while its actor was still stepping out after 47 ticks, and not in 120 repetitions.
- **Scavenging on real ground:** in two natural worlds 5 of 7 parties gave up within 20 blocks of the gate. Whoever went out as the only one of their tier was still led by the crew at home (`GROUP_REJOIN`); points up to 28 blocks ahead were often out of reach; and a party that gave up stood about. Now a party holds itself together (`CampRole.foraging`), checks each stretch before walking it (`openWay`), changes its lead when the one in front is trapped, and looks elsewhere or goes home. The same check afterwards: five trips, 80 to 182 blocks out (two of them still on their way when the check ended).
- **Stuck in a corner, found by a full run:** one of a scavenging party stood in a corner of the camp for good. Three causes: the check for a straight way out ignored steps and headroom; it was happy to lead from one pocket into the next; and whoever already had an errand never looked for a way out. `everybodyWalksOutOfEveryCornerThemselves` puts them into every corner and they have to walk out.
- **Cost:** 0.03 to 0.08 ms a tick for a camp with 8 or 9 people; single ticks reached 21 ms. A 6000-tick walk with nothing else running averaged 6.5 ms.
- **Balance (simulation, 12 worlds, 3 seeds):** camps do not make raids more frequent. Exposed bases saw somewhat fewer; the numbers are noisy.
- **Client (Xvfb, scripted):** all poses for normal Crossed and the Brute, a camp of 11 by day and night on flat ground, one on a natural hilltop. Screenshots only, so the transitions between poses have not been judged in motion.
- **Not checked:** hand play, a party leaving and returning on natural terrain, multiplayer, Sodium, shaders.
- **Known:** Crossed do not climb the tower. After a survivor gets away it takes them about 1.5 to 2 minutes to settle down again.
- **Install:** not installed. JAR SHA-256 `07c7d6f67737eca974e133c10ff9465ee5a53ab31c390417455d68ce9fedad69`, built in the cloud.

## 2026-12-25 - HEAT AND THE TAKEOVER RULE, NOT INSTALLED

The user confirmed the takeover and asked that heat and attacks depend on how many the Crossed lose, meaning angrier, not frightened. Rules, numbers and simulation: "Heat and the takeover" in `docs/BASE_MARKINGS.md`.

- **Commit `a070c98`:** build and JUnit passed (Actions 51719219211). First full GameTest run 663/664 (51719213043): `namedPursuesFromActuallyDryBank` stopped at its own "chunk readiness limit" before it began; the same class passes 4/4 locally. Second full run (51720194526) 663/664: that test passed, `aHunterWhoComesUponAHomeWatchesAndLeaves` failed because every fixture used one fixed seed and so the same ids, and an earlier body was still loaded ("UUID of added entity already exists"). Test mistake, fixed with a seed per test; no mod code changed.
- **New tests:** `PopulationHeatTest` (9) and `onlyThoseAPlayerKilledAreHeldAgainstThem`.
- **Seen on the way:** a crew that failed twice used to forget a base for good, and a crew's rest outlasted its memory of the base, so a bare "after two raids" rule would hardly ever have applied.
- **Commit `9d9b51d`:** GameTests 664/664 (Actions 51721326960), build and JUnit passed (51721334256).
- **Live test by Dot, `grudge-1`, 6 of 6 in the first round:** 10 kills gave 39%, a `/kill` nobody caused added nothing, two raids survived gave one takeover and the beaten crew left in REPORT on foot, save and reload changed nothing, two deaths in a raid halved the dead and cleared the count. Five raids fought, no errors.
- **Not seen live:** the beaten crew arriving, and the stronger crew raiding afterwards. Both are covered by `afterTwoSurvivedRaidsTheNamedCrewTakesOver` only. How raids feel over many days of play is not checked either.
- **Install:** not installed. JAR SHA-256 `27fd6dbce607fd4da3b94f3c08df6aff1b983b491deb1acfcb64b57497a985b7`, built in the cloud.

## 2026-12-25 - SNEAKING PASSED LIVE TESTS BY DOT, NOT INSTALLED

Dot tests in a real client through draft PR #2; rules in `docs/DOT_BRIDGE.md`. Do not push this branch into `merge/parkour-swimming` while the bridge is in use: GitHub would mark the PR as merged and close it.

- **Tested commit `25ba64f`:** GameTests 663/663, build and JUnit passed (Actions 51710304367, 51710311927).
- **Round 1, `3e335bd`, 5 of 6 criteria:** 9 of 10 Hunters watched and left in a forest and 9 of 10 on plains, natural terrain, seed 642031. A watcher shot from 41 blocks stayed. Fixed in `e3b1cbf`.
- **Round 2, `e3b1cbf`, 3 of 6:** 4 of 5 shot Hunters left; two trials ended in REST beside the house and went back to watching. Fixed in `25ba64f`: land without a population region is now peopled at the next step instead of the next 1200-tick pass.
- **Round 3, `25ba64f`, 3 of 3:** six trials in fresh worlds, all REPORT, none watched again.
- **Why the regions were missing is inferred.** Dot prepared the site as a spectator, close to the spawn point. Spectators are not counted as survivors, so the first pass probably found nobody. A teleport into new land has the same effect.
- **Known, not changed:** a Hunter that reports may first walk past the house if its camp lies beyond it.
- **Not checked:** multiplayer, Sodium, shaders, and how it feels to the user.
- **Install:** not installed. JAR SHA-256 `85042cb7182598a4fdd7685f5083b067eca268a796f70953445c0a6317ec24e1`, built in the cloud from `25ba64f`; Dot's own build of that commit has another hash.

## 2026-12-24 - SILENT DISCOVERY AND SNEAKING, NOT INSTALLED

Groups led by a Hunter or Named that come upon a survivor at home now usually watch and slip away instead of attacking, and visitors crouch and keep to cover. Rules, settings and the raid table: `docs/BASE_MARKINGS.md`, "Staying unseen".

- **Full suites on `5b630d1`:** GameTests 661/661, build and JUnit passed (Actions 51682249872, 51682251973). Only documents changed after it.
- **Bug found on the way:** a hiding Crossed with no destination was moved by the vanilla wander goal in plain sight. The tightened `aScoutStaysDownWhileSomebodyLooks` failed 1 of 3 runs before the fix; the marking tests passed 8 of 8 after it.
- **Test corrected:** the overnight test applied the closed-hut check after tearing the hut down. With the hut standing, 800 random visits never marked the inside.
- **Client (Xvfb, scripted, flat world, before the wander fix):** a Hunter spawned about 50 blocks from a player at home, among placed trees and on open ground, watched, never targeted the player and left to report. The script gave the group its roam destination near the house.
- **Not checked:** hand play, natural terrain, multiplayer, Sodium, shaders. The Brute has no crouching pose.
- **Install:** not installed; the cloud session could not reach the user's PC. JAR SHA-256 `fbc9b3073f730746d318a28959579ed5dd5e2d954759978766d3626e8bfd1385`.

## 2026-12-24 - SIGNS OF BEING WATCHED, NOT INSTALLED

A leader who knows a base now sends a scout back every few days to leave old blood and carvings, without this leading to a raid. Raid warnings are unchanged except that every visit shows a cross in fresh blood and named crews may sign. Rules, settings, commands and the before/after table: `docs/BASE_MARKINGS.md`.

- **Full suites on `1aef9f8`:** GameTests 658/658, build and JUnit passed (Actions 51659000330, 51659003881). Only documents changed after it.
- **Bugs found on the way, each with a test that failed first:** a visit in person put the base's rest period on the scout's camp; a scout who met the survivor could send the group out searching beside the base.
- **Client (Xvfb, scripted, flat world, raids off):** two scouts walked about 230 blocks, marked by hand and left; the first got home and reported, the run ended before the second did. Marks were the same after two reloads. The four levels were also painted by the debug painter for pictures. This ran before the second bug fix.
- **Not checked:** hand play, natural terrain, multiplayer, Sodium, shaders.
- **Install:** not installed; the cloud session could not reach the user's PC. JAR SHA-256 `6d71f547fd1639203e46a671fadeb8276fe0156fcbe71e5b0470f13b19d3b71c`.
- **Next:** the takeover rule. Crew signatures are done for the eight crews with approved art.

## 2026-12-24 - BASE MARKINGS PHASE 2 ON THE LIVING POPULATION, NOT INSTALLED

The user chose the living population as the raid system. `claude/bold-curie-oimbnc` is merged, and a leader who decides to attack now usually marks the base on three nights first. Rules, settings, balance and commands: `docs/BASE_MARKINGS.md`.

- **Full suites:** GameTests 656/656, build and JUnit passed on `d961d89` (Actions 51646711122, 51646714037).
- **RED evidence:** with warnings, sleep handling and the outdoor check switched off, 2 JUnit tests and 3 GameTests fail. `somebodyOnAnErrandDoesNotHuntAnimals` failed before its fix.
- **Bugs found on the way:** the camp took its own markers back in as they left (JUnit); markers stopped for good over a sheep (client). Withdrawing Crossed now fight only whoever has just hit them.
- **Client (Xvfb, scripted, singleplayer, flat world):** camp, two Named walking about 230 blocks, marking by hand, return, leaving and rejoining between visits, two nights skipped by a time jump that stands in for sleeping, stake, raid setting out at dusk.
- **Balance is a model**, not play: raids stay as frequent as without warnings.
- **Not checked:** hand play, a real bed, the raid's arrival after a warning in the client, natural terrain, multiplayer, Sodium, shaders.
- **Install:** not installed; the cloud session could not reach the user's PC. JAR SHA-256 `0f4ad1fd2f462387f4bf0841d41e5ea84efdec3d1e147318bac5efd62390e7e9`.

## 2026-12-24 - BASE MARKINGS PHASE 1, NOT INSTALLED

Marked blocks and head stakes work: carry, place, wash, explode, push, drop. Design, rules and commands: `docs/BASE_MARKINGS.md`.

- **RED evidence:** 9 of the 18 `BaseMarkingGameTests` failed with the hooks off; all 18 pass with them on. `BlockMarksTest` 5/5.
- **Full suites:** GameTests 646/646 in one unfiltered run on `8205b71` (Actions 51639810561). JUnit passed in the same run and in 51639813486.
- **Client (Xvfb, software rendering, scripted, singleplayer):** wall, glass and floor marks, item icon, break, pick up, place back, wash, both stakes, night light, 35 blocks away, leaving and rejoining.
- **Not checked:** hand play, multiplayer, Sodium, shaders, a real downloaded skin on a stake (the offline test account has a default one).
- **Install:** not installed; the cloud session could not reach the user's PC. JAR SHA-256 `714d7a165e1bf3b6d8b12164a5a27037f7b91d83b6e31c78ac2ee2edba3621a6`.
- **Phase 2:** built on the living population, see above.

## 2026-12-24 - BRUTE'S FIRST FIVE ANIMATIONS: 628/628, SEEN IN A CLOUD CLIENT, NOT INSTALLED

Code at `e3710f1` on `merge/parkour-swimming` (`feature/brute-crew-leader` at `f548f1f`). Supersedes the animation and banner notes below.

- **JUnit:** 731/731. **GameTests:** 628/628 on `e3710f1`, six shards, three at a time.
- **Animations:** `BruteAnimator` plays combat idle, run, sprint, swing right and swing left from `brute_clips.json` over the vanilla pose. Bow, water, ladder, riding and death stay vanilla. The other 44 clips in `research/models/crossed_brute/animation/README.md` are not wired in.
- **Speeds (`ea6e444`):** measured in the client, he chases at 0.261 blocks a tick and wanders at 0.140. Both sat inside a blend; run now starts at 0.14 to 0.18 and sprint at 0.20 to 0.25. `speedChoosesStanceRunAndSprint` covers both.
- **Damage timing:** damage lands on the tick the swing starts, so the wind-up is mostly skipped and the club arrives about 3 ticks later. Showing the wind-up means delaying damage: ask the user first, it is a balance change.
- **Banner (`286e269`, `f548f1f`):** he no longer carries the red banner; saved Brutes lose it on load, other leaders keep theirs. `onlyARareCrewLeaderIsTheBrute` covers the server side. Telling nearby players when it comes off after he has joined was checked only in the client.
- **Fixtures (`286e269`):** `namedNaturalCrewHasOneVisibleNamedLeaderAndSmartUnbadgedMembers` and `namedRaidHasOnlyNamedAndItsOwnLeader` failed whenever their random crew rolled a Brute (25%). They now set `bruteLeaderChance` to 0; no assertion changed.
- **Client (Xvfb, software rendering, scripted, singleplayer):** idle, wander, run, sprint, swings standing and running, a fight, breaking a wall, shield, crossbow, jump, ladder, water, death, two Brutes at once, and an ordinary leader beside him. No joint gaps, no club or arm through head or body, no pose leaking. `/crossednomad crew spawn brute` was used. His fist can poke through a wall he is breaking.
- **Not checked:** hand play, multiplayer, a real GPU, riding, shader packs.

### The two failures on `4e61a1a` (Actions 51513581219: 622/624)

A second run on the same commit, 51514887833, passed 624/624.

1. `actualCrowdWorkerDoesNotInheritFollowerYield`: the known flake, fixed by `53473ac`, which that branch did not have yet.
2. `realMovingSurvivalPlayerRevealsActualStarvationOrDuplicateWork` (`P43_INFRA_INVALID`): vanilla entity cramming. The test packs 56 Named into one spot and the limit is 24. With damage logged, every hit was `cramming` for 6 with no attacker, and one actor died in one of 8 repeats on both `4e61a1a` and the merged code. Not caused by the animations. The test is unchanged, so it can still fail this way.

### Install

Not installed: the user's PC was not reachable from the cloud session. JAR built from `e3710f1`, SHA-256 `7b39a70edc307fc3b932091fd34e6263a37337de2fad0147ec8792514f55b0e7`. Follow `docs/DEPLOYMENT.md`.

## 2026-12-24 - BRUTE MERGED WITH THE PURSUIT FIXES: 628/628, NOT INSTALLED

`feature/brute-crew-leader` at `5ec0d53` is merged into `merge/parkour-swimming`.

- **JUnit:** 723/723. **GameTests:** 628/628 on the merged code, run in six shards, three at a time.
- **Fixed in `5ec0d53`:** the Brute drew the ordinary 0.5 shadow instead of its 0.8, because the dispatcher asks only the registered `NamedCrewRenderer`. About one Brute in twenty was left-handed and swung an empty arm; `setBrute(true)` now makes it right-handed, saved ones included.
- **Evidence:** `onlyARareCrewLeaderIsTheBrute` fails without the hand fix. A scripted cloud client (software rendering) reported shadow 0.8 for the Brute and 0.5 for an ordinary leader, and its screenshot looked right. No automated test covers the shadow.
- **Size (`527fb74`):** drawn 1.2 times larger, about 2.6 blocks tall, with shadow and nameplate to match; seen beside a player in the cloud client. The hitbox stays ordinary, so his head can clip through low ceilings and a hit on the very top of it misses.
- **Name (`c1379e6`):** "Horsecock", without the crew name since `9ccc041`. Already saved Brutes are renamed on load; a name tag wins. JUnit 723/723 and all 628 GameTests (six shards) passed before the crew name was dropped; after it, JUnit and `NamedCrewHierarchyGameTests` were rerun. The code, config and command still say `brute`.
- **Animations:** none of his own; he uses the shared Crossed ones.
- **By design:** worn armor protects the Brute but is not drawn.
- **Not done:** hand play, multiplayer, a real GPU, install.

## 2026-12-24 - PURSUIT STANDSTILLS AND CROWD COST: 627/627, NOT YET PLAYED LIVE

Branch `merge/parkour-swimming`, code at `3227c15`. Supersedes the counts, crowd-yield and crowd-measurement notes in the entry below.

- **JUnit:** 721/721. **GameTests:** 627/627 (4 new) in one unsharded `gradlew build` run on this code.
- **Existing tests:** one fixture's timing changed (`1b4f00a`), no assertion changed, skipped or loosened.
- **Not done:** no install, live-client play or multiplayer.

| Commit | Cause | Test |
| --- | --- | --- |
| `d41ec73` | A used-up route left a runner standing until the next scheduled search | `runsOnThroughADoorwayWhenThePlayerTurnsAway` |
| `51f8287` | A straight run was granted where the body itself could not follow | `runsOnPastTheCornerOfALedge` |
| `53473ac` | A Crossed that declined to break a block decided again without waiting. This was the crowd-yield flake: 180/180 repeats now pass | `aReluctantBreakerWaitsBeforeDecidingAgain` |
| `1b4f00a` | `namedCompletedStairWaypointPreservesForeignNavigation` depended on tick parity; 120/120 repeats now pass | fixture only |
| `f545477` | Every hop or step of the player set off a full parkour search | `walksToAHoppingPlayerWithoutPlanningJumps` |
| `3227c15` | The one-jump shortcut check searched multi-jump routes | measured, no new test |

### Measured

- **Doorways (`passages`):** time standing still 4.9% to 0.9% (12 chases) and 4.9% to 2.4% (6 others); catch 170 to 167 and 152 to 140 ticks. Measured at `f545477`.
- **64 Crossed on hills, four seeds:** merge before these fixes 11.0 ms per tick, now 7.0; swimming parent `4a71514` 5.6. Average slowest 1% of ticks 89, now 33; parent 21. Now catches in 181 ticks, parent 171.
- **One seed each:** 64 on flat 4.7 ms (parent 4.8). 96 in forest 14.0 ms (parent 18.9), 91% caught (parent 85%).
- **Crew fights at `f545477`, six each:** flat fights make contact at tick 53 (parent 66 to 69). Fights with ranks: 12.0 ms per tick, parent 10.6, run side by side.
- **Chase scores:** canopy 87.1, ground 87.3, vertical 88.8 (parkour `54e712b`: 86.9, 86.3, 88.1). The lower cases are the ones listed below, plus oak ascent 89 to 87.

### Still open

1. Crowds on hills cost about 24% more server time than the swimming parent. When profiled just before the last change, V3 route planning was the largest remaining part (13%).
2. `canopy_run` catches 33% of runners, the same before and after the hop fix.
3. Short stops of about 4 ticks on steep block steps are jump physics; the parent has them too.
4. Rechecking a refused straight line in the same tick was tried and dropped: no clear gain, slightly more doorway stops.
5. About 80 `isChunkLoaded(long)` terrain checks are still unreviewed.
6. `preservesNativePursuitOnSameDryBank` failed once in a loaded, sharded run, then passed 12/12 alone and in both full runs since.
7. Live play before any install.

## 2026-12-23 - BRUTE CREW LEADER: 624/624, SEEN IN A CLOUD CLIENT, NOT INSTALLED

Branch `feature/brute-crew-leader`, from `merge/parkour-swimming` at `8d696ab`. A rare Named crew is led by the Brute, a bulky body with its own model and texture.

- **Rarity:** `namedCrews.bruteLeaderChance` (default `0.25`) of Named crews, rolled from the crew id in `BruteCrew`, so no random draw is added.
- **State:** `NamedCrewCrossedEntity.isBrute()` is synced and saved. It survives a broken crew and never passes to a successor.
- **Client:** `NamedCrewRenderer` hands Brutes to `BruteRenderer`/`BruteModel`. Vanilla joints are kept, so existing animations drive it. The club replaces melee weapons; worn armor is not drawn. Hitbox, stats and AI are unchanged.
- **Source model:** `research/models/crossed_brute/crossed_brute.bbmodel`.
- **Test command:** `/crossednomad crew spawn brute`.
- **JUnit:** 723/723, code at `8e5bc8d` (Actions run 51482157817; the push build 51481274380 is also green).
- **GameTests:** 624/624 in one unsharded, unfiltered run of the same workflow on `8e5bc8d`. All 56 annotated classes are registered (624 methods) and 624 ran. `onlyARareCrewLeaderIsTheBrute` passes, after failing without the feature. The intermittent `actualCrowdWorkerDoesNotInheritFollowerYield` passed this time; its cause is still unknown.
- **Real client (cloud, Xvfb, software rendering, scripted, singleplayer):** looked right beside a normal leader, running, striking, swimming, with crossbow, shield and red banner, and with armor (not drawn). Still the Brute after leaving and rejoining; followers normal; after his death the successor kept its own body. No code change was needed.
- **Cosmetic, left alone:** the raised club overlaps his nameplate from some angles.
- **Not done:** hand play, a second client or dedicated server, shader packs or a real GPU, a naturally spawned Brute crew, install.
- **User rule:** do not run test suites or game clients on the user's PC; use GitHub or a cloud session.

## 2026-12-23 - PARKOUR + SWIMMING MERGE: 623/623, NOT YET PLAYED LIVE

Branch `merge/parkour-swimming`, code at `a29e1d5`. It merges `4a71514` (`claude/stoic-bell-a721p1`: swimming, straight-line pursuit, crew hierarchy) into `54e712b` (`parkour-2026-12-16`). Neither source branch was changed.

- **JUnit:** 721/721 (717 + 4 new).
- **GameTests:** 623/623 (620 + 3 new) in one unsharded `gradlew build --continue` run on `a29e1d5`, alone on the machine. BUILD SUCCESSFUL.
- **Tests changed:** five water tests were rewritten with the user's approval (below). No other existing test was edited, skipped or loosened.
- **Not done:** no install, live-client play, multiplayer, 64-Named crowd run or server tick-time measurement.

### Five water tests rewritten

These `NamedCrewWaterPursuitGameTests` read the retired bank-exit executor's debug text and private plan. `CrossedSwimSteering` swims to the bank and climbs out itself, so that plan never starts. They now check the body:

| Test | What it checks now |
| --- | --- |
| `namedTraversesOwnedWetExitWaypointAtSwimPace` | 0.60 blocks in 12 ticks, still swimming, ready to hit before tick 90 |
| `namedRevokesWetExitSteeringWhenOwnedWaypointBecomesBlocked` | never enters a pillar placed 2 cells ahead, never stalls 10 ticks, arrives before tick 110 |
| `namedRevokesDryContinuationWhenLastWetCellIsBlocked` | never enters the blocked cell, arrives before tick 140 |
| `namedOwnedDryExitConsumesChangedHeading` | never carried away from the runner for 5 ticks at the lip, full footing before tick 90 |
| `namedOwnedDryExitSettlesWithoutLiftInvalidation` | one clean landing on the exact bank level, no renewed lift, stays dry and keeps running |

Four of the five fail against the swim steering from before `7e9b21f` and `0a30ff6`. The third passes there too. They no longer check the old executor's own claims, which still serve claimed bank exits.

### Still intermittent, on the parkour baseline too

- `NamedCrewW11LowerRingRecoveryGameTests.actualCrowdWorkerDoesNotInheritFollowerYield`: 5 of 60 repeats on `54e712b`, 19 of 240 on the merge. It passed in the final run and can still fail a future one. Cause not found; it is not the chunk fault below.

### Fixed in this pass

| Commit | Cause | Tests |
| --- | --- | --- |
| `debfa40` | A steered shortcut only kept the body's centre over ground, not its edges | cliff switchback, second higher oak, `p38v05`, `p38v06` |
| `bd27035` | The merge granted the sprint without the evidence V3 asks for. Named was only further ahead, not unsafe | `g12`, `p38g04` |
| `a7a4540` | A straight run launched with only the body's edge on a step | the three W11 interruption cases |
| `b62bb0d`, `e375d7d` | Steering restarted a running body from rest. The first version broke the canopy chase; the second limits it | `p38n06` |
| `7e9b21f` | A swimmer aimed at the dry cell from afar, rose out of the water early and could turn back | new `climbsARampedBankWithoutTurningBack` |
| `77a6b90` | `isChunkLoaded(long)` asks whether a chunk's saved entities are loaded, not its blocks. A player entering such a chunk ended the chase for a tick | `observesRealSwimmerContentionAndBankPassage`: 14 of 120 repeats failed before, 0 of 120 after; new `keepsAPlayerWhoseChunkIsStillLoadingItsEntities` |
| `0a30ff6` | A block placed in a fresh swim route went unnoticed for about 22 ticks | new `swimsRoundAPillarPlacedInItsRoute` |

`equippedFollowerPhysicallyReusesCompletedPaidStair` and `namedTakesSupportedTerraceApproachTowardContinuouslyMovingRunner` passed in every run of this session; no separate cause was found for them.

### Chase scores (share of samples within 6 blocks of the player)

One baseline run against the final code, all 50 cases, including those that used to fail. Merge figures come from the final full run.

| Suite | Cases | Parkour `54e712b` | Merge |
| --- | --- | --- | --- |
| Treetops (canopy) | 15 | 86.9% | 87.2% |
| Ground (G01-G15 and G38) | 25 | 86.3% | 87.4% |
| Vertical matrix V38 | 10 | 88.1% | 88.8% |

- **Averages are no worse, but some cases are:** high crown reversal 93 to 89, `G38_01` 90 to 86, moving crown runner 91 to 88, `G03` 93 to 91, `G38_03` 94 to 92, `G13` 77 to 75, `G14` 90 to 89, `V38_01` 89 to 88.
- **Best gains:** steep hill 80 to 89, stairs up 83 to 88, destroyed support 82 to 86.
- **Trade-off:** long flat is 80 (baseline 78). The unfinished merge had 88, because it sprinted without evidence; that is what broke the inserted-wall tests.

### How the merge conflicts were resolved

- **Swimming:** `CrossedSwimSteering` owns every water chase; parkour's `tryNamedSwimPursuit` is gone. `CrossedSwimPursuit` keeps only shore entry and claimed bank exits.
- **Ground chase:** a clear line to the player is steered by `CrossedPursuitSteering`; otherwise parkour's distant sprint segment outranks following the path. The path's node index follows the body, never the aim.
- **Acceptance change to review:** `namedPhase4BPredictsVisibleRunningPlayerOnSupportedGround` accepts a direct intercept as well as a V3 one. That came from the swimming branch.

### Next

1. Find the crowd-yield cause.
2. About 80 other calls still use `isChunkLoaded(long)` for terrain. They fail safe, by refusing briefly. Review them separately.
3. 64-Named crowd run and live play before any install.

## 2026-12-23 01:00 EST - SWIMMING PURSUIT BUILD DEPLOYED TO PRISM (LOCAL)

Source `4a71514` on `claude/stoic-bell-a721p1`, built and installed locally at the user's request. This supersedes the "not deployed" status of the 2026-12-22/23 entries below.

- **Validation:** JUnit 655/655. GameTests 427/428 in one unsharded run; the only failure is the known `physicalBuiltStandHasLowerFirstHigherPartialAndIndependentShortUpRoute`.
- **Installed:** `crossed/minecraft/mods/crossed-nomad-0.1.0.jar`, 974,809 bytes, SHA256 `50E74BF964C4CF8B3BA20332D1864CC3EFDAEF9903BE0439C501223D74D8C447`, equal to the build artifact; one active Crossed JAR.
- **Replaced:** 1,041,550 bytes, SHA256 `1BCA68A29897ADFDADFEB2CAEDD5E8A8535E68FB02ADD9A96D2C3B0F33C70198`, dated 2026-12-17 and not previously recorded here. Backup, hash verified: `crossed/crossed-nomad-backups/20261223-010047262-crossed-nomad-0.1.0.jar`.
- **Diverged source:** the replaced JAR's top-level classes match `origin/parkour-2026-12-16`, which has 200 commits this branch lacks (merge base `b3880e8`). That work is not in the installed build.
- **Not done:** no client launch or live play with this build yet.
## 2026-12-24 - LIVING POPULATION REPLACES HEAT, TRACE, DISTURBANCE AND SCHEDULED RAIDS, CLOUD-VALIDATED, NOT DEPLOYED

Every Overworld Crossed is one persistent record that is either simulated or a loaded body. Groups roam, migrate, merge, split, occupy villages and tell each other what they saw. A raid starts only from what a leader personally knows, and only with people who already exist and walk there. Rules, tables and limits: `docs/LIVING_POPULATION_2026-12-24.md`.

- **GameTests:** 432/433 (144/145, 144/144, 144/144), same pre-existing failure as below.
- **JUnit:** 652/652.
- **Balance:** 24 seeds of 100 modelled days per survival style; table in the design doc. This is a model of player behaviour, not play.
- **Real server:** `runPopulationSoak` with natural terrain, a scripted player, a restart and ordered raids. No consistency faults. Rough mountain targets can make a raid turn back.
- **Removed:** hunting parties, player progression stages, wilderness spawn weights, the pressure HUD and their commands and saved data. Old saves load; the old data is ignored.
- **Not done:** hand play, multiplayer, real 100-day play, Prism deployment.
- **Next:** play a new world, then an old one. Judge encounter frequency (`population.groupsPerRegion`) first.

## 2026-12-23 - SWIMMING PURSUIT FOR HUNTER AND NAMED, CLOUD-VALIDATED, NOT DEPLOYED

Hunter and Named swim after players in three dimensions with a Drowned-style stroke, dive, surface for air, pass underwater gaps and climb out running. Pack and Scattered are unchanged. Design, numbers and limits: `docs/SWIMMING_PURSUIT_2026-12-23.md`.

- **GameTests:** 427/428 (134/134, 142/142, 151/152), same pre-existing failure as below. **JUnit:** 655/655.
- **RED evidence:** six of the eight first `CrossedSwimPursuitGameTests` fail on `e2d8fe9` (the breathing and lower-tier cases are guards); the archer case fails without its fix.
- **Real client:** checked in a generated bay with a scripted player at reduced tick rate, not by hand.
- **Not done:** hand play, multiplayer, Prism deployment.
- **Next:** play it in a bay and judge the swimming pace (`CrossedSwimMotion.SWIM_TO_RUN`).

## 2026-12-23 - SWIM OR WALK ROUND, CLOUD-VALIDATED, NOT DEPLOYED

Crossed compare swimming with running round the water and take the quicker way, and no longer turn back mid-lake because a route search was postponed. A Named freeze at diagonal steps near a floating player is fixed. See "Fourth pass" in `docs/PURSUIT_DIRECT_STEERING_2026-12-22.md`.

- **GameTests:** 418/419 (133/133, 134/134, 151/152), same pre-existing failure as below. **JUnit:** 649/649. Two new cases fail without the fix.
- **Watch:** 95th-percentile tick time rose from 31-36 to 39-49 ms with 48 Named at one lake, while the mean fell.
- **Not done:** live-client check, moving swimmer, multiplayer, Prism deployment.

## 2026-12-23 - SHORELINE STOP FIXED, CLOUD-VALIDATED, NOT DEPLOYED

Crossed no longer stop at a shore when the player is in or across water: Named treated water as a void, and any Crossed in water was ordered back out. See "Third pass: water" in `docs/PURSUIT_DIRECT_STEERING_2026-12-22.md`.

- **GameTests:** 416/417 (133/133, 134/134, 149/150), same pre-existing failure as below. **JUnit:** 643/643. Two new lake cases fail without the fix.
- **Not done:** live-client check, natural shoreline, Prism deployment. Swimming is slow by design choice still open.

## 2026-12-22 - NAMED CREW HIERARCHY, CLOUD-VALIDATED, NOT DEPLOYED

Branch `claude/stoic-bell-a721p1`. Every Named crew has a superior leader, followers with individual strength and intelligence grades, short-lived leader orders, and succession after the leader dies. Design, numbers, evidence and limits: `docs/CREW_HIERARCHY_2026-12-22.md`.

- **JUnit:** 643/643. **GameTests:** 414/415 in three shards (133/133, 134/134, 147/148), with the same pre-existing failure as below.
- **Switch:** `namedCrews.crewHierarchyEnabled=false` restores flat crews. `/crossednomad crew spawn` and `crew info` help local testing.
- **Not done:** live-client play, multiplayer, Prism deployment. Hills, forest and 8-crew server time were checked in the benchmark.
- **Next:** fight a spawned crew locally and judge the leader's strength and whether the surround reads well.

## 2026-12-22 - DIRECT PURSUIT STEERING, CLOUD-VALIDATED, NOT DEPLOYED

Branch `claude/stoic-bell-a721p1`. All Crossed types now run straight at the player along a certified corridor, or string-pull a complete vanilla path, and time jumps before reaching ledges. Design, before/after table, rejected experiments and limits: `docs/PURSUIT_DIRECT_STEERING_2026-12-22.md`.

- **JUnit:** 639/639.
- **GameTests:** 404/405, run as three shards (133/133, 134/134, 137/138). The one failure, `namedcrewfirstlowerhigherpartialgametests.physicalbuiltstandhaslowerfirsthigherpartialandindependentshortuproute`, also fails on the unmodified tree.
- **RED evidence:** four of the five new `NamedCrewDirectPursuitGameTests` fail on the unmodified tree; the wall case is a guard that already held.
- **Changed acceptance:** `namedPhase4BPredictsVisibleRunningPlayerOnSupportedGround` accepts a direct intercept as well as a V3 intercept. Review this.
- **Not done:** no Prism deployment, live-client acceptance, natural-world trial or real 64-Named server trial. This branch does not contain or supersede the p36/p43 candidates described below.
- **Open decision:** Pack and Scattered are slower than a walking player by base speed; changing that is a balance choice.
- **Next:** play it locally, watching descents, ledges, treetops and dense crowds, before any deployment decision.

## 2026-11-10 20:27 EST - GITHUB INTEGRATION 503 GREEN; GROUP PURSUIT STILL BLOCKED

Canonical private GitHub repository `BrodXI/crossedmodminecraft`, staging
`cloud/p43-terrain-integration-20261110`, exact production/test source
`1cb9e7b23b3c87e2b906f707fe28f4fab5afae74`. Use GitHub Actions for all heavy
Java/Gradle/Minecraft runs; do not develop from the old dirty local feature
branch or deploy this incomplete staging. See
`docs/P43_PURSUIT_CLOUD_QUALIFICATION_2026-11-10.md` for exact current receipts.

- Exact combined full [42935854673](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935854673): **503/503 required Minecraft GameTests**, Java21 JUnit success. Includes exhaustion cadence, upper landing, real swim, overhead break, strict front wall, early sprint, reusable stairs and bounded pillar collision retry.
- Actual integrated flat same-host BA [42936050051](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936050051): 51.52->62.68% near10, all64 catch, mean first catch230.36->178.89 ticks, allocation6.186->5.317MB/tick, ~20TPS both; mean MSPT and mean heap higher. Still below 80% full-window target.
- Exact integrated W11 [42935858362](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42935858362): physically qualified, clean exit, only128/30720 near10 and244 upper-ground pairs; group ascent unacceptable. Reusable stairs pass a real builder+two followers test but fail to generalize to W11. Isolated pillar recovery169 near10/410 upper, two actors reach top.
- Real single-Named natural dark/birch 100% near10, genuine steep mountain97.4%, sustained swimming160/160. Separate real 64-water open-bank on exact `c00cf35` [42936109148](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936109148) qualified but only27.4% near10 and35 exit; investigate wet-target-only swim loss and physical shoreline continuity.
- Original terrace atomic [42936065075](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42936065075) invalid route bounds despite full raw identity; retain original and qualify separate locked continuous bounded player fixture. Do not merge failed same-level terminal watch `9d73f2e`.
- Native scratch and isolated mod-owned parkour allocation candidates rejected for nonrepeatable/worse aggregate performance. Diagnostic-only `dae18b3` actual W11 [42939343022](https://github.com/BrodXI/crossedmodminecraft/actions/runs/42939343022) records probe causes without changing production.
- **Release closed.** Current work: focused autonomous shoreline RED and correction, staircase proof/admission, follower shared-route reuse, valid bounded terrace and exact probe cadence diagnosis. No installed JAR or default branch change. No test weakening, artificial movement, cap/stat increases or collision bypass.


## 2026-11-09 09:23 EST - P43 PRIMITIVE CANDIDATE FULL 481 GREEN, 64-NAMED MATCHED CLIFF BENCHMARK RUNNING

**New verified development gate, NOT a release:** exact-R4c-derived p43 immutable primitive overlay experiment at `build/pursuit43-r4c-primitive-overlays-20261109`, Goal **unchanged p41** SHA `0E2B91199516BDF2CC8AFCA753DE8FD1EE314CAF2D05C99F86DA00614D60F6A9`, changed `CrossedTerrainPlanner.java` SHA `68A496F5E39B1CD00F6F586979C1D660854D8CFAF980F3DD4B4EEF766419B563`, new isolated JUnit overlay test; **265/265 source files matched complete lock** `p43-primitive-source-lock-before-fulljunit-20261109.json` SHA `34C40F154F5B820EDF505262B074524FF79698A3071B952250BF75F20E7A1861`.

- **Source-specific full Minecraft GameTest:** `481/481 required` PASS, `BUILD SUCCESSFUL in 6m23s`, physical log `build/p43-engineering-20261109/p43-primitive-r4c-full481-a1-full-minecraft-attempt1.log` SHA `D7D9EC58AD83C5DE4F9161BBFF47CBD13C45166DC33A9C3BE5444BD68A1406EB`, independent preflight SHA `A3191EC6F8A02A50B68ABF3366405051DC548AFD738472EB04473E51CEC9B8AF`, verified verdict JSON `p43-primitive-r4c-full481-a1-verdict.json`. No Prism, normal server, earlier world or other isolated candidate changed.
- **Full pure JUnit:** **626/626** across 62 suites, no failures/errors/skips; frozen isolated primitive test receipt log SHA `84DA9E92E78F77A473088F56A84FB884658ACE04E96FD81576C74EA01B6C144D`. Separate fair scheduling candidate `build/pursuit43-r4c-fair-planner-20261109` full **637/637 JUnit** passed with 14 new focused tests; **fair has NOT passed full Minecraft or real 64-Named A/B**. Keep changes in separate independent trees until qualified.
- **Independent primitive full-481 acceptance audits:** 30/30 new p38 genuinely triggered, 31/31 new safety cases genuinely triggered, original 30/30 PASS, **693/693** trajectory distance/support/embedding observations hard-error-free; one known CLIFF_SWITCHBACK onGround/support transient warning at tick40 remains, which the per-tick physical test must guard. Original30 controlled near-six **ground 5553/6515, canopy 5824/6705, total 11377/13220**, exactly matched p41 with delta 0. Five non-overwriting audit scripts all returned exit0; `build/p43-engineering-20261109/p43-primitive-first-full481-audits/p43-acceptance-audit-verdict.json` SHA `62A6DF72862FFC1A016F459CC959166C87F926DE08BEBCD9DC62D40FA261233C`.
- **Performance experiment NOW IN PROGRESS:** Fresh full-tree SHA matched `build/p43-engineering-20261109/campaigns/p43primitive-abbaab-20261109` source manifest initial SHA `04AA9687F8DABB09470F75BFA723A5D0B040E7B219171B88A9E877E0FC28BAF3`; experimental optimized tree SHA `D46FDCEF16B59F139572825EEDAEFBCB639B81B4B0229A467563DD9D1727CC68` vs exact p41-equivalent control tree `83736C4B4D2326C01256B8854FEA144C19632B6B2113B76F00E479463CE299B6`. Six cliff ABBAAB genuine 64 Named moving Survival trials run sequentially with mutex, unique worlds, unchanged 4-plan/32-probe caps, log `build/p43-engineering-20261109/p43-primitive-cliff-abbaab-attempt1-20261109.log`. Do not overlap Minecraft or rerun completed trials. A positive result cannot be asserted before strict paired analysis.
- **Natural campaign staged but not yet run:** `build/p43-engineering-20261109/natural/sessions/p43primnat-20261109`, p41 exact control source digest `7B99EC2977BBA8DE9FDF30522B22BE2496A33EF0EC0ACF31843BEEEBF402FFA1`, primitive candidate `EFB2E04EE2CAF80CD4A9B8AF6369C38900003DE054AAB8E37EB3D0B22CA5BAD5`; corrected birch V4 helper pinned SHA `25B918AD4BA485AC21A6F5AB6D7CB70944541D629FF47F31602C8F508516832A`. Matched moving-Survival dark/mountain/birch results remain outstanding.
- **Vertical physical qualification caveat:** `p43-vertical-diagnostic-terracefix1` ran `STRESS_OK` mechanically but player vertical span was only **1.0 block**, so **INVALID** as a genuine vertical pursuit trial. Both original setup failure and this physically unqualified trial preserved separately; harness now has a physical y-span >=3, minY <=80.5, x-progress >=50 and genuine Carpet grounded jump requirement for future `--trial-suffix terracefix2`. This corrected fixture has NOT yet been game-verified.

**Release gate remains CLOSED:** p36 provisionally installed, p39 experimental, p43 candidates isolated. Full historical 481 GameTests and 626 JUnit proving logical invariants do not establish 64-Named FPS, cliffs/canopies, physical re-escape or natural-world effectiveness; require source-matched repeated TPS/P95/P99, actual near-six denominators, per-actor fairness and natural dark/mountain/birch before any candidate promotion. All source proof and measured causal rationale in `docs/PURSUIT_P43_2026-11-09.md` (created during this pass).

## 2026-11-09 09:04 EST - P43 EXACT-R4C CLONE AND REAL 64-NAMED CPU DIAGNOSTICS; OPTIMIZATION VALIDATION IN PROGRESS

**Do not mistake this for a validated release.** New isolated p43 measured control `build/pursuit43-r4c-measured-control-20261109` was independently constructed from the verified approved R4c **260-file** `src` plus the exact **ten individually SHA-verified p41 overlay paths** (six replaced, four added). All **264 p43 control source files SHA-match p41**; its Goal `0E2B91199516BDF2CC8AFCA753DE8FD1EE314CAF2D05C99F86DA00614D60F6A9`, full locked inventory `p43-ancestry-source-lock.json` SHA `0EFB8F91788F2B8680F3771E59041BCEF690E4C6BE5F653E47E4B583EE0C5661`, `compileJava` SUCCESS (`build/p43-control-compile-20261109-attempt1.log`). p42's unhelpful denied-slot retry change is NOT inherited.

An independent **diagnostic-only** p43 clone `build/pursuit43-r4c-instrumented-diag-20261109` replaces Goal/Planner and adds `CrossedP43PursuitDiagnostic.java` (265 files), opt-in `-Dcrossed_nomad.p43_diag=true`, complete static provenance `p43-diag-source-lock.json` SHA `EE5E8B793430E470821FE925A548CAAD6C49551ED9BE8EC41661FA9E3D7CB80B`. Its `compileJava` passed (`build/p43-diag-compile-20261109-attempt1.log`). p43 CPU measurements are **diagnostic-overhead-included**, not yet matched release performance. Immutable full-source campaign manifest at `build/p43-engineering-20261109/campaigns/p43diag-first-20261109/p43-campaign-source-manifest.json` initially SHA `9CE6349ABA655159777683B47A81712FA7C94450249040220309F8CE3013908A`.

**First genuine 64-Named moving-Survival diagnostics, distinct fresh worlds, both STRESS_OK:** cliff 194 server ticks in 21.53 real seconds, 9.011 TPS, true player travel 50.265 blocks, 64/64 final alive, sampled near-six **0/180**; flat 20.065 TPS, player travel 74.194 blocks, 64/64 alive, sampled near-six **45/528 (8.523%)**. Source/timing audit script `build/p43-engineering-20261109/p43_diag_analyze.py` emits immutable JSON receipts: `p43-cliff-independent-site-audit-attempt1-20261109.json` SHA `48D521C58A628B2527F21CAC21FF4D58D537D2CB24F133489243DBFDCD33DE14`, and `p43-flat-independent-site-audit-attempt1-20261109.json` SHA `DB675FF0A07D36C8C5ADDF2FDC36AA15CC29BBC12CB6864D6C5DAE97811F6B22`. In **nine complete 20-tick cliff diagnostic windows**, 186 no-plan first terrain searches took **5.705s**, and 175 no-plan BREAK re-searches **5.712s**, total **11.417s**; 2,492 fresh vanilla path partials cost **3.530s**, 129 successful water-search results **1.883s**. These synchronous overlapping method timings are summed CPU wall/nanos inside the server thread, NOT overall sampled tick-time, and exclude boundary windows. No 20-tick-window failed terrain search in 12 full flat windows. JFR cliff artifact is **nonempty (~8MB)**, with `CrossedTerrainPlanner.containsPacked(Set,long)` and `ImmutableCollections$SetN.probe` among CPU hot methods, supporting focused immutable primitive overlay optimization.

Per-actor cumulative cliff diagnostic over actual server life: 64 Named, planner 941 requests / 660 admitted / 281 denied; 3 actors requested slots yet **never admitted** (48, 41, 175 tick pending age), despite 4/tick global cap. Fresh probes 3,397 admitted / 1,304 denied. **Zero same-full-identity repeated no-action plans** detected (do NOT promote an identical-input negative cache as a proven fix). Flat 64 actor requests 641 / admitted 387 / denied 254 with six requesting actors never admitted, but those are often V3-gate requests and do not prove actual terrain starvation. No cap increase authorized; actor fairness and repeated null-search CPU are separate candidate problems. JFR plus measured route failure, not earlier guesswork, selected an experimental primitive immutable overlay optimization, while fair scheduling is separately under investigation.

**Vertical trial caveat:** `p43-vertical-diagnostic` returned `STRESS_EXIT_1` only because the generated terrace script rejected an honest `/fill` response `No blocks were filled` before spawning players. Original failed world/trial/logs preserved. Corrected harness supports suffix `--trial-suffix terracefix1` for a NEW world/receipt; retest not yet completed at this handoff. Never mark original as successful or overwrite its evidence.

**Current experimental candidates:** independent p43 immutable primitive overlay clone `build/pursuit43-r4c-primitive-overlays-20261109` and separate fair-admission clone `build/pursuit43-r4c-fair-planner-20261109`; these were under active source implementation at 09:04 EST, **not yet certified by physical RED→GREEN, full Minecraft, JUnit623, original30/30, p38 30 new+31 safety/693, controlled near-six, or 64-Named matched A/B**. Do not merge or install until measured improvement, safe 4-plan/32-probe caps, global owned-navigation/lease/task/permission invariants, full test gates, and matched natural dark/mountain/corrected V4 birch trials qualify. Original server PID 16480 port 25565 and Prism installed p36 must remain untouched; no p43 deployed.

## 2026-11-09 MORNING - P42 64-NAMED CAMPAIGN FINISHED; CLIFF PERFORMANCE REGRESSION, NO DEPLOYMENT

The previously active p41/p42 source-matched campaign actually **finished on 2026-11-08 at 23:58:57 EST**, with all nine distinct trials `STRESS_OK`. Strict independent analyzer `build/p39-independent-audit-20261108/tools/p42_source_matched_campaign_analyze_20261108.py` was run 2026-11-09, producing `build/p39-perf-arms-20261108/analysis/p42-p41-source-matched-64named-audit-attempt1-20261108.json`, SHA256 `8F8503A06D46BF742CD31A6950BE08D7BBFB7595BE9F368942C6948D8EEAA6D6`, plus the corresponding paired CSV. **Do not rerun these completed trials or overwrite receipts.** No isolated game processes remain; unrelated server on 25565/PID 16480 was still present.

- **Cliff ABBAAB, three matched pairs, real 64 Named / moving Survival player:** p41 mean TPS **8.5953**, mean/P95/P99 MSPT **119.9667/205.7667/226.7667 ms**; p42 TPS **7.3337**, mean/P95/P99 **150.9667/211.3667/228.4000 ms**. p42 minus p41 paired mean MSPT **+50.3, -15.4, +58.1 ms**. Sampled near-six was **0% in every cliff arm**. p42 is not a demonstrated improvement, and both versions have unacceptable heavy-cliff performance; reject p42 for installation or performance promotion.
- **Flat AB, one pair only:** p41 TPS **20.206**, mean/P95/P99 **11.6/25.0/32.1 ms**, sampled near-six **7.1705%**; p42 TPS **20.070**, mean/P95/P99 **10.7/20.6/30.5 ms**, near-six **11.3636%**. This one pair does not overcome the cliff regression or establish a repeatable gain.
- **p42 profiler cliff diagnostic:** 12 windows, planner `planTerrain` **711 admitted/470 denied**, `tryStartImmediateWaterExit` **105/124**, shared global probes **3,752 admitted/1,752 denied** out of 5,504 requests, **zero V3 plans**. These are one diagnostic arm's counters, not matched rate comparisons. Existing global caps remain unchanged. The p42 defer-on-planTerrain-denial patch passed its RED->GREEN safety test but did **not** reduce the observed cliff throughput problem.
- **Source boundary:** p42 original30 near-six **11,378/13,220** versus p41 **11,377/13,220**; both source-specific full tests/JUnit/audits already green in the section below. Keep approved R4c as ancestry and **provisional p36 installed** (JAR SHA256 `D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90`). Neither p41 nor p42 has passed matched natural dark/mountain/birch trials. Do not claim release-readiness from deterministic tests.

**Next engineering gate:** independently isolate the expensive `planTerrain`/immediate-water/real-global-probe work on cliff crowds, avoid raising shared caps, and demand repeatable 64-Named performance and genuine physical chase improvement before promoting a successor. Preserve p42 as verified negative performance evidence.

**Read-only source review, next diagnostic first:** `tryAcquirePlannerSlot` is a synchronized **first-arrival 4/tick global counter**, not a fair per-Named queue. `probeRetryAt` is only a short actor-ID stagger, and the separate 32/tick probe budget does not grant terrain-planner fairness. The existing 56-actor GameTest proving everyone moved does **not** establish that each actor received a terrain plan. An isolated *instrumentation-only* p41-derived diagnostic should time the first and optional BREAK `findExactMutationPlan` calls, water `findPlan`, and fresh vanilla probe; count per-actor admissions, denied slots, plan outcomes, identical-task repeats and objective/permission/geometry invalidations. Do not change production retry behavior until real 64-Named data proves redundant costly same-authority plans. If that evidence exists, test narrowly preserving cooldown across mere same-identity useful-partial reissues, but immediately re-enable planning on genuine target movement, changed geometry/support, new safe complete route, altered lease/permission or world, and construction/water recovery. Source-matched flat/cliff repeated runs plus physical RED->GREEN are required; no p43 code has been implemented in this continuation.

## 2026-11-08 LATE EVENING - P41 VALIDATED; P42 PLANNER-ADMISSION REGRESSION GREEN, PERFORMANCE GATE ACTIVE

**Current source/deployment boundary:** Prism `crossed` retains **provisional p36**, one `crossed-nomad-0.1.0.jar`, SHA256 `D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90`. User's unrelated server remains on **25565/PID 16480**. Never deploy a candidate without evidence that it is meaningfully better; leave worlds, backups, main dirty files, normal Prism and experimental Prism unchanged.

- **p41**: `build/pursuit41-r4c-straight-sprint-20261108`, Goal SHA256 `0E2B91199516BDF2CC8AFCA753DE8FD1EE314CAF2D05C99F86DA00614D60F6A9`, exact-R4c-based. Genuine p41 open-ground straight sprint and unsafe/wall veto tests, **481/481** GameTests and **623/623** JUnit. Original30 near-six **11,377/13,220 (86.06%)** vs p38 **11,396/13,220**: recovered 135 of 154 p39 lost samples but still 19 below p38. 30 new/31 safety/original30 and 693 trajectory audit PASS, existing one transient cliff-support warning. Separate finished p39-vs-p41 **12 source-locked 64-Named ABBAAB trials** plus 2 diagnostic trials: flat p39/p41 mean MSPT **14.37/10.90**, P95 **27.73/23.30**, near-six on sampled 12/64 actors **2.65%/7.63%**; cliff p39/p41 TPS **8.21/9.13**, mean MSPT **124.13/115.07**, P95 **204.67/206.67**, high variance. Cliff p41 instrumented sites: **terrain plan 321 admitted/59 denied**, **immediate water exit 130/97**, **V3 0**; **893 global probe denials**, so V3 changes cannot explain/fix cliff congestion. Receipt `build/p39-perf-arms-20261108/analysis/p41-p39-resumed-64named-audit-attempt1-20261108.json` SHA256 `ACBB648EFCAAC3E046C270CE7F05F26313AC6F6D3E5FF661304C927C1ABEA74B`; original interrupted third cliff preserved and recovered trials uniquely named.
- **p42**: `build/pursuit42-r4c-planner-admission-20261108`, EXACT approved 260-file R4c source Goal `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F` plus **exactly 10 separately SHA-proven p41 source overlays**, with one bounded additional production change in Goal: when `planTerrain` is denied the unchanged **4/tick global planner budget**, defer its next admission with existing bounded actor-staggered `probeRetryAt` rather than trying every following eligible tick. No permission, lease, construction-material, collision, probe or authorization bypass. Goal SHA256 `3B119F0FABE4FF5D2128C85E0EB70BD3792225D32D860AAB4856248C008678E1`; provenance `p42-ancestry.json`, source lock `build/p42-source-lock-before-full482-20261108.json`.
- **Actual physical RED→GREEN:** A new isolated 56-Named, genuinely moving Survival-player canopy GameTest registered once as `p42_planner_01_real_many_named_denials`. Deliberate no-defer RED recorded real global denial at tick110 vs already-expired next deadline89: `build/pursuit42-r4c-planner-admission-RED-20261108/build/p42-focused-1-real-denial-RED-MINECRAFT-preserved-attempt1-20261108.log` SHA256 `D5418CE6A2DE5867E241B4F77BB74B6E1D0A813948C3D5BDD431A4F66423BBC7`. Identical fixture GREEN with **15** real denials, all 56 Named physically moving, Survival player traveling **11.985 blocks**: `build/pursuit42-r4c-planner-admission-20261108/build/p42-focused-1-real-denial-GREEN-attempt1-20261108.log` SHA256 `64807BC6E2F8C031DCF7A9DB7936DBD1141C90138F94F5DA17B2D8B4597AECC5`.
- **p42 full and independent audits:** **482/482** required Minecraft GameTests, **623/623** JUnit across 61 suites, zero errors/skips; source-specific full log `build/pursuit42-r4c-planner-admission-20261108/build/p42-source-locked-full-482-minecraft-attempt1-20261108.log` SHA256 `86F301E1B0BC0C4B370C392012ABB05567AB47C7BD62D18595B128D509FC00F0`. Independent 30/30 new real physical, 31/31 safety, original30 30/30, 693/693 trajectories with *one existing CLIFF_SWITCHBACK transient-support warning*, unique 482 source registrations/batches and straight/wall/sprint regressions PASS. Controlled near-six **11,378/13,220 (86.0666%)** vs p41 **11,377** (+1 sample, effectively tied). p42 does **not** yet prove better real-world pursuit or cliff performance.
- **CURRENT GATE (read before running anything):** Source-matched p41/p42 cliff **ABBAAB (3 pairs)**, flat **AB (1 pair)**, and p42 cliff instrumented diagnostic were prepared under `build/p39-perf-arms-20261108`; campaign script `build/p39-independent-audit-20261108/tools/p42_perf_campaign_post_full_20261108.py`. The **first launch attempt failed safely before starting any server** because the completed Minecraft log was UTF-16LE, not UTF-8. Fixed by BOM detection. **Second launch `campaign-p42-vs-p41-attempt2-20261108.log` started at 23:47 EST**, first trial `v42-cliff-1-p41`. Before launching/resuming check actual process, logs, receipts, mutex, 25565, 25672/25673; do not overlap or overwrite existing results. Distinct fresh worlds and source lock `p42-arm-manifest-20261108.json` SHA256 `6C10D7677DDE71D2B9F6D6CD410E116127C03B306B44CBB74C3B6E162899C28C`. After campaign, run `p42_source_matched_campaign_analyze_20261108.py`, confirm profiler sites, qualified paired TPS/MSPT/near-six and decide whether p42 is worth keeping. Natural dark forest, mountain, birch A/B still **UNVERIFIED** for p41/p42; do not claim passing. Original 4-block-plus (~4.47 diagonal) sprint-jump physically tested and retained, not universally guaranteed for all four-block geometries.

## 2026-11-08 EVENING - P39 STRAIGHT-GROUND AND P40 EARLY V3 GATE AUDITED; NEITHER INSTALLED

Prism `crossed` remains provisional p36, JAR SHA256 `D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90`. Full receipts and tables: `docs/PURSUIT30_AUTONOMOUS_ACCEPTANCE_2026-11-07.md`, final section.

- **p39** (`build/pursuit39-r4c-straight-ground-20261108`, Goal `C926074B...659199`): open-ground heading alignment 0.8645 RED to 0.98852 GREEN against the 0.98 requirement. 478/478 GameTests, 623/623 JUnit, audits of 30 new, 31 safety, original 30 and 693 trajectory samples PASS (1 existing CLIFF_SWITCHBACK sampling warning).
- **Regression to resolve:** p39 near-six fell 11,396 to 11,242 of 13,220 (-154, noise floor 0), mostly reversal and canopy cases.
- **p40** (`build/pursuit40-r4c-early-v3-gate-20261108`, Goal `4750BE64...AB5FA1`): 9-line early gate in `CrossedTraversalGoal.tryStartV3Route()` skips V3 planning for certified level-ground walks. 481/481 GameTests, 623/623 JUnit, same audits PASS, focused RED/GREEN and a killed mutation. Near-six identical to p39.
- **64-Named p39 vs p40, 3 ABBAAB pairs:** flat mean MSPT 14.07 to 11.63, with P95/P99 worse in two of three pairs and near-six down 3.36% to 2.00%. Flat keep-straight V3 plans 232 to 28 and planner denials 267 to 26 (one instrumented run). Cliff 166.4 to 123.5 ms and 6.48 to 8.52 TPS is **not credited to the gate**: cliff recorded 0 V3 plans in both arms and trial spread is large.
- **Blocker:** cliff stays at about 6 to 9 TPS, with planner cap denials on about two thirds of requests from something other than V3.
- **Unverified:** natural dark forest, mountain and birch V4 trials were not run for p39 or p40.

**Next:** identify the p39 steering decision behind the near-six loss with a physical RED, then find what consumes the cliff planner budget.

## 2026-11-07 EVENING - EXTENDED PHYSICAL BUILT-STEP REGRESSION RED; UPPER-LOCAL PATH PROTOTYPE REJECTED

**Session resumed and actual state reconciled:** main dirty source preserved (NOT equal installed R4c), `git diff --check` clean, unrelated localhost server on port 25565/PID 16480 untouched, isolated ports 25672/25673 free after natural-world trials, original isolated `server.properties` SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90` restored. Installed Prism Crossed JAR still verified **R4c** SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`; one active JAR. Historical complete **394/394** required GameTests remain evidenced by `build/pursuit31-late-escape-first-gametest.log`, with 30 original individual receipts and 693 trajectories. Do not treat that as 395/395 after adding a new required test.

**New 32nd focused physical built-step GameTest (not yet passing):** `src/gametest/java/com/branrod/crossednomad/gametest/NamedCrewBuiltStepHeightRetentionGameTests.java` registered in `src/gametest/resources/fabric.mod.json`, additional separate required `named_real_built_step_no_early_lower_partial`, expected total **395**. First real full `build/pursuit31-built-step-first-red-gametest.log` completed **394/395**, one new required failure: at t51 actual Named chose PLACE_STEP, at t54 cobblestone was really placed with budget debit, at t61 real jump and grounded elevated stand were witnessed, then the fixture's `installAndVerifyUpperWalk` could not certify any of four candidate short complete upper walk routes. This **first RED is fixture setup**, not yet proof of a production early-descent bug. The other 394 required cases passed. Worker-8 is independently refining the new test's geometry/probe diagnostics without relaxing original acceptance. No change to the original 30 tests. Near-six remains separate.

**Another isolated upper-path hypothesis evaluated and NOT release-ready:** Created exact-R4c clone `build/pursuit31-upper-stand-choice-r4c-20261107` from R4c Goal original SHA `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`. Goal candidate SHA256 `03EE22506D7F71BF77FEC3C04A89DB25C41466A49AD13688D301D59FB645B4EA`, focused 3/3 JUnit green after one intentional RED. Attempts a one-shot atomic-budgeted complete vanilla short supported upper route only when fresh incomplete partial would first descend after an actual step. Valid 50s natural dark seed -90855147 `pursuit31UpperSafeDarkA1Nov07`: near-six **14/237=5.9%**, ascent **+4.05Y**, closest **5.19**, actor travel 184.32 blocks, 6.7 avg/P95 19.2/P99 24.3 MSPT, **zero `UPPER_SAFE_COMPLETE_STEP` events**. Worse than verified R4c dark **30.3%–45.8%, +8.25Y** and branch not exercised. **Reject**, do NOT merge or deploy; worker-7 noted unused optional probe reservations, partial navigator mutation rollback/owner concerns. Crucially offline Anvil + real t609 log confirms NO cardinal equal/higher neighboring support existed when R4c/A2 lost its stand, so this idea cannot fix that exact case. Existing safe downhill-to-Y67 detour must not be blanket vetoed.

**New separate hypothesis under test (NO RELEASE EVIDENCE YET):** Clone `build/pursuit31-airborne-hop-r4c-20261107` created from exact R4c source; attempts to preserve an already-issued/owned and live-safe physical upward vanilla *incomplete* path for at most 12 ticks of true airborne same-player small target drift, never creates path or modifies world. Based on genuine fresh R4c t82 path, t84 powered takeoff Y64->65, t90 small target drift prematurely retired request while actor airborne Y65.176; t92 actually landed Y65 despite path loss. This demonstrates avoidable route churn, **not proven causal dark-canopy failure or improvement**. New focused `CrossedAirbornePartialStepContinuityTest` source in clone. Wait for JUnit compilation and natural-world benchmarks before any claim. Preserve unchanged deployed R4c until a replicated, safe meaningful gain and full gates.

## 2026-11-07 17:23 EST - 30 AUTONOMOUS PURSUIT TESTS FULL GREEN; PRE-COMMIT ASCENT EXPERIMENT REJECTED

**Validated on current main worktree:** `build/pursuit30-fifth-traced-gametest.log` exits `BUILD SUCCESSFUL in 4m 41s`, **393/393 required Minecraft GameTests passed**, including **30/30 newly registered autonomous pursuit cases** (15 ground and 15 canopy). `build/pursuit30-evidence-fifth-traced/pursuit30-summary.json` independently reports 30 distinct PASS receipts, zero FAIL/UNKNOWN/invalid fixtures and 693 time-stamped physical trajectory snapshots (346 ground, 347 canopy). Fifth log SHA256 `F188C9DF2A72AC65B46F29AA1A03F1E75DBB828097A7B19924649C141D227D2F`. Earlier 627/627 JUnit result belongs to the main experimental worktree, **not** to the later isolated centering candidate. Fourth complete GameTest run had one unrelated intermittent legacy targeting-fixture failure despite all 30 new tests passing; it was not counted as a full green run.

**Independent acceptance audit:** All 30 fixtures use real Named actors and distinct evidence, but 12 ground cases end with legitimate stationary melee contact while the runner traverses a final ~3-block patrol. These cases do **not** prove a fresh late escape/reacquisition after contact is broken. Natural target acquisition and simultaneous target contention are also outside the 30 focused deterministic tests, and many canopy scenes have static targets. Do not equate 30/30 or time within six blocks with perfect or sustained real-world chasing; additional late escape/reacquisition coverage is in development. Durable report: `docs/PURSUIT30_AUTONOMOUS_ACCEPTANCE_2026-11-07.md`.

**Isolated R4c-based pre-commit PLACE_STEP centering retention:** four focused JUnit tests passed in `build/pursuit-optimization-live-20261105` but two valid dark forest seed `-90855147` 50-second runs reached only **0.0%** and **4.1%** of player-on-leaves samples within six blocks, ascent **+2.25/+3.25 Y**, vs valid verified R4c controls **30.3%** and **45.8%** near-six and **+8.25 Y**. Mountain seed `424242` produced **91.0%** candidate vs **90.8%** R4c (essentially tied). Birch seed `7451921` candidate yielded **16.6%** vs **77.9%** R4c, but **candidate omitted `-ChallengeGap` and ran 50 s versus 45 s**, so this is NOT a matched gap A/B. Dark A2 shows retained centering at ticks 587/588, physical jump and Y66 landing at tick 607, then a fresh incomplete vanilla partial at tick 609 directed first **down** (Y66 to Y65), with actual drop starting tick 616. This is a route-liveness investigation target, not proof that a blanket descent veto would help. Lease witness also lacks exact route action signature verification; four pure JUnit tests do not prove full integrated safety. **Reject this experiment as a release candidate. No production candidate deployment.**

**Installed Prism remains R4c:** `crossed/minecraft/mods/crossed-nomad-0.1.0.jar`, 905087 bytes, SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`, exactly one active Crossed JAR. Main `CrossedTraversalGoal.java` is NOT exact installed R4c and includes a separate unproven guard; the exact R4c source is preserved at `build/pursuit30-r4c-traversal-reference.java` (SHA256 `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`). Existing user worlds, local server, git dirty state, benchmark evidence and Prism backups must remain untouched. Continue safe evidence-led first-wrong-transition work and deploy **only** independently demonstrated improvement after full validation.

**Additional exact-R4c physical step-centering hypothesis tested and rejected:** New separate clone `build/pursuit30-step-centering-r4c-20261107` restored the exact R4c Goal and removed rejected precommit retention. Two focused physical center JUnit tests passed (0.35-block grounded stand-center gate); live dark `pursuit30CenterPhysicalDarkA2Nov07` **valid** run actually fired `FINISH_PHYSICAL_STEP_CENTER` five times, but achieved only **10/231 = 4.3% near-six, +4.25 Y, closest 5.39**, average 6.9 MSPT, vs R4c 30.3–45.8% and +8.25 Y. This narrow continuation change is **not deployed**; neither this JUnit result nor an executed branch proves worthwhile improved real pursuit. The new clone's first setup attempt lacked an isolated `eula.txt`, failed without a trial and restored its server.properties hash; fixed only within the new test directory before valid A2. The separate **31st** late real escape/reinterception required GameTest is now authored on the dirty main GameTest class, but must pass real Minecraft before any new full-suite count can be claimed. Details in durable pursuit30 report.

**Independent safety finding in rejected physical-center clone:** its new `onStandButOffCenter || completedStepStillUseful(...)` expression can bypass the original 40-tick expiry and local elevated-player distance/height checks for the off-center case. A stale stand path could be retained beyond intended bounded liveness. It was not observed to persist past expiry in the valid run and was **never deployed**. Do not merge this code without fixing all bound checks and adding negative controls.

**New late escape/reinterception acceptance fully validated: 394/394 required Minecraft GameTests PASS.** Worker-8 implemented an additional (31st) independent required real-physics GameTest `lateRunnerReEscapeMustProduceNewPhysicalInterception` in the existing ground class **without changing the original 30**. Initial real contact tick36, same Survival runner escaped physically tick72, temporary gate reopened tick131 at gap **10.35**, Named traversed reopened supported gate and physically reintercepted moving player tick174, with **13.84 blocks** Named travel since reopen. Separate logging records true escape/second contact, 56 post-escape within-six samples, target identity, stalls and zero terrain mutation. `build/pursuit31-late-escape-first-gametest.log` exited **BUILD SUCCESSFUL in 8m 11s**, reports **All 394 required tests passed**, SHA256 `3078578887B8247808C7A2EFEF1299D1101BA02D19F330598199B4CE21591FDB`; source ground test SHA `EA7EED9F057218CD516E679BC350B4F796A8FD938BD0CF29CF0C3840F6AA9EA4`. New `build/pursuit31-evidence-first-green/pursuit30-summary.json` independently verifies original 30/30, 0 failure/unknown/invalid and 693 movement traces. Thus the late-contact-only coverage gap now has one real late re-escape regression, though it does not prove every original 12 fixture independently reacquires a runner, nor cure organic canopy ascent. Rejected precommit/physical center clones not merged. Verified installed Prism R4c unchanged, and a worthwhile improved canopy release remains **unproven**.

**Independent first-wrong-route follow-up, not implemented:** On new isolated physical-center dark run first built step was only at tick364, while separate same-seed R4c control first built step at tick230; their player movement/AI ownership diverged *before* the experimental centering branch ever fired. A 4.3% near-six result is valid negative release evidence but cannot be exclusively attributed to this local change without paired controls. After an actual centered stand at tick377, a fresh Y65-leading partial again won and the Named dropped to Y65 by tick389. Worker-5 recommends only a future *one-shot*, physically certified same/higher supported **complete short-walk alternative** at the moment a new lower-first incomplete partial would replace a just-completed upward stand, and **only if an independently safe higher alternative actually exists**; fail open to original vanilla partial otherwise. Protect complete vanilla, exact target/task/world, V3/parkour owners, 40-tick bound, unloaded/mutated support and all cliff controls. No such improvement was proved, coded or shipped. A read-only Anvil cross-section near original dark t607 stand shows sparse upper support immediately above the cobble step, so a local upper continuation cannot be assumed feasible. Main `.\gradlew.bat test` after new GameTest returned `BUILD SUCCESSFUL in 13s`, JUnit task **UP-TO-DATE** (not a fresh 627-test execution). `git diff --check` clean. Isolated ports 25672/25673 clear, new clone server.properties restored by hash. **Remaining user priority: independently prove a genuinely better, safe dark-canopy ascent versus R4c; do not conflate test completion with chase improvement.**

## 2026-11-05 21:29 EST - NATURAL OAK TREE ASCENT FIX TESTED AND DEPLOYED

The user prioritized tree pursuit in continued development. A true Fabric 1.21.1 + Carpet oak-trunk/canopy chase found that the final physical ground edge brake treated a **real cardinal-adjacent, one-block-high cobblestone step** as a void when pursuing a player higher in a tree. In the isolated baseline the Named reached only **Y78** after two terrain actions and remained stalled for **50.15 seconds**, never reaching the Y84 player. A surgical exception in CrossedGroundMoveControl.isUnsupportedPursuitStep requires the adjacent feet cell to be a **loaded full solid cube** with a **body-clear safe stand immediately above it**; it does not permit gaps, diagonal skips, distant landing assumptions, unsafe cliffs or teleports. The otherwise identical fixed solo test physically reached the player's crown at **Y84.2** in a 43.26-second test, using normal construction and a certified CLIMB/WALK continuation. Rejected partial-stall and terrain-source-watch experiments stayed only in ignored isolated files.

**Validation:** New required tree-ascent and step/cliff fence GameTests; full BUILD SUCCESSFUL, **359/359 required Minecraft GameTests** and **602/602 JUnit tests across 60 suites**, 0 failures/errors/skips, git diff --check passed. The remapped build/libs/crossed-nomad-0.1.0.jar **897,356 bytes**, SHA256 **1DCFCEF9306649708262D05C39723E17E80B083CA33F5EF10681E2E5B29A48C9**, is installed and independently hash-verified in Prism crossed/minecraft/mods with **exactly one active Crossed JAR** and **no Minecraft game process at install**. Previous installed SHA256 **06ADC4FF2B5DFD386E6DA873718D5B662D8B14EE83DC6E79FA051C01A105D5DA** was backed up, SHA-verified at crossed/crossed-nomad-backups/20261105-212924961-crossed-nomad-0.1.0.jar. Existing worlds, other mods, earlier backups and unrelated dirty source/history preserved. No Git commit, push, reset, or stash.

**Unresolved:** 64 individually summoned Named against one oak tree still do not coordinate dense ascent well. The initial canopy-target test kept 64/64 present, only 1 had reached the crown by the last sample; the visible-ground-target-then-canopy-reposition test kept 64/64 present but 0 had reached the crown by t47.78, with temporary 50.0 MSPT / can't-keep-up. The latter is a harder group pursuit workload, not proof of improved 64-on-one performance. Treat dense-group tree approach/cohesion/CPU as the next major task, without compromising known cliff safety. Source and complete test/evidence details: docs/TREE_PURSUIT_SOLID_STEP_2026-11-05.md.

## 2026-11-05 20:29 EST - PLAYER-MEMORY CROWN EDGE FIX CARPET-VERIFIED AND DEPLOYED

The 16:16-installed pursuit release remains historical below; the **new current installed remapped JAR** is **897,211 bytes**, SHA256 `06ADC4FF2B5DFD386E6DA873718D5B662D8B14EE83DC6E79FA051C01A105D5DA`. Backed up the previous active `26C978CB533F3AFA32A0EBD852E6B8CF12B32F47A0566CDEC67CB64475955DAF` to `crossed/crossed-nomad-backups/20261105-202942529-crossed-nomad-0.1.0.jar`, verified hashes, deployed with exactly one active JAR and no running client/server. No user worlds, other mods, configs, dirty Git tree or history modified; no commit/push.

**Root cause/fix:** Physical 64-Named natural-gravity Carpet trials found 3–6 unsupported canopy-side falls despite controller and `Crossed.move(SELF,...)` protection. Isolated per-entity `[RimStep]` instrumentation conclusively showed that direct `target=player` often becomes `target=null` around tick 160, changing to `SEARCH`/`STRUCTURE_SEARCH`; previous physical brake incorrectly required a live PlayerEntity and allowed targetless search crowd momentum off the rim. The final `CrossedGroundMoveControl.isUnsupportedPursuitStep` now brakes unsafe actual ground steps either for live player pursuit or **active remembered-player last-known-target search**, while leaving village warnings, unrelated investigations, active certified parkour and terrain services intact. Near-lip player-direction prediction remains. Broad all-target safety candidate was **rejected** after several warning, roof, bridge, pillar and pace GameTest failures, and the near-lip-only candidate was rejected after 4/64 physical falls. Neither was deployed. Diagnostic logging stayed only in an isolated dev source and was removed before final source-identical tests.

**Release validation:** `build/pursuit-player-memory-only-full-20261105.log` `BUILD SUCCESSFUL`, **357/357 required Minecraft GameTests**, **602/602 JUnit (60 suites, zero failed/errors/skipped)**, clean `git diff --check`. On source-identical isolated Fabric 1.21.1 + Carpet with `maxEntityCramming=0`, one real Survival fake player and **64 naturally moving Named** (never teleported), fresh-world normal-gravity falling-player tests were **64/64 alive, 0 falls** over **15.217 sec** and a separate **40.288 sec / 766-tick** sustained trial. A fresh moving same-height target control lasted **46.049 sec / 934 ticks**, also **64/64 alive, 0 falls**. Terrain/gap/bridge/roof/parkour GameTest coverage preserved. The original failing and intermediate trials remain saved for audit.

**Remaining performance limitation:** Short load spike when 64 Named chase a player falling off the rim: 40-second natural-gravity run t8 rolling mean **58.9 MSPT, P95 206.9 ms** with a can't-keep-up warning; later t15–35 rolling means **8.5, 7.8, 7.1, 6.6, 6.8 MSPT**. 46-second same-height control t40 mean **13.7 MSPT, P95 66.7 ms**. Final JFR `build/pursuit-optimization-live-20261105/run/falling-rim-evidence-20261105-sustained/memory-falling-64-profile.jfr` contains **445 server-thread samples**, dominated by Minecraft/Fabric path-node processing (`PathContext.getNodeType` 141 inclusive, `LandPathNodeTypesRegistry.getPathNodeType` 136, `PathNodeNavigator.findPathToAny` 97). Do not claim pathfinding CPU is fully solved, universal safety, statistically guaranteed zero falls, or a paired optimization speedup; no risky path cache was added without source/failure/terrain freshness proof. Full report, exact trial JSON/console logs, JFR, rejected candidate logs, and deployed hashes: `docs/PURSUIT_ROUTE_CARPET_TERRAIN_2026-11-05.md`.

## 2026-11-05 16:16 EST - DEEP CARPET NAMED PURSUIT / ROUTE-ACTION FIX VERIFIED AND DEPLOYED

The user requested extensive **Carpet** testing for Named Crew pursuit across **ground and trees**, **one/three moving or reversing players**, and **1/16/64 Named**, plus **actual shortest-time usable routing** among walking, jumping, mining, building and bridging, with quantitative TPS/MSPT and physical trajectories. Tested the full pursuit matrix against Carpet fake Survival players, fixed an initially broken 1-Named/three-player ground acquisition of an obstructed sprinting player (audible non-sneaking sprint within capped 40-block notice range), and selectively prevented **Named-vs-Named committed-midair push** and **grounded unsupported-canopy-edge push**, without disabling all collisions. Earlier post-fix canopy retests reached **64/64 alive with normal collisions** against both one and three players. In fresh terrain-action trials, the ordinary wall detour reached within 3 blocks in **8.834 s** over **50.393 physically sampled travel blocks** with no mining; a seven-cell unsupported gap triggered **five real cobblestone placements**, a physical far-bank crossing, and first within-3 proximity at **10.832 s**. No Crossed teleporting was used.

A sealed four-high oak cage exposed a repeated false V3 `JUMP` plan through head-height solid wood; `CrossedRouteWorldView.jumpIntermediateHeadroom` now rejects these before physics probes, with a new required wall GameTest preserving real gap eligibility. After that correction the mob still stalled at the intact east wall; `crossed_nomad.terrain_debug` confirmed **fresh failed natural probing and terrain escalation**, but the mixed exact planner exhausted **768/768 nodes** on speculative construction branches, returning no route. A focused, permission-gated, same-level **BREAK-only route pass (at most 192 nodes)** for nearby objectives plus player-adjacent approach-goal interpretation produced a **complete 29-node `BREAK`, `BREAK`, `MOVE` route**. Real Carpet execution removed **both** oak blocks at east wall x=1813, opened a two-high doorway, the fake player escaped through it, and the Crossed resumed physical pursuit. A harness bug previously counted only the opposite west wall; corrected measurement independently confirms two missing east-side oak blocks and intact roof. A new required GameTest certifies exact two-block breach and read-only planning. All terrain mutations still require the existing live permissions, fresh failed-route evidence, source/stand certification and executor validation.

**Final validation:** `gradlew.bat build --no-daemon --console=plain --max-workers=2` yielded `BUILD SUCCESSFUL in 4m27s`, **353/353 required Minecraft GameTests**, **602/602 JUnit (60 suites, no failures/errors/skips)** and clean `git diff --check`. During the run one older corridor fixture twice failed because it had an open western endpoint but asserted inside-corridor z-bounds for every mob position. Sealed the west end with bedrock **without relaxing assertions**; full 353/353 passed thereafter. Fresh source-identical Carpet stress: 64 Named -> 3 players, trees **64/64 survived, 62/64 approached**, 19.970 observed TPS; 64 Named -> 1 player, ground **64/64 survived, 63/64 approached**, 19.988 TPS; 1 Named -> 3 players, ground **1/1 approached and reacquired after first player's removal**, 20.047 TPS. One 64-Named/single-player canopy case lost one mob when the **fake target ran off the leaf edge**, which the harness corrected too late; this is a genuine unsupported-edge pursuit limitation, not to be hidden. A fresh control re-centered only the fake player on **supported canopy** and verified **64/64 crossed all gaps, 64/64 approached, 0 falls**, final rolling MSPT 4.9 ms mean/P95 9.6/P99 39.4, normal collisions. No claim of globally fastest routes or proven paired CPU speedup.

**PRISM DEPLOYMENT COMPLETE:** New remapped `build/libs/crossed-nomad-0.1.0.jar` (896,322 bytes), SHA256 **`26C978CB533F3AFA32A0EBD852E6B8CF12B32F47A0566CDEC67CB64475955DAF`**, installed in `crossed/minecraft/mods/crossed-nomad-0.1.0.jar`; independently verified installed hash equal and **exactly one active Crossed JAR**. Previous installed SHA256 `CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825` backed up under `crossed/crossed-nomad-backups/20261105-161650932-crossed-nomad-0.1.0.jar` with equal old hash. No Minecraft client/test server was running during install; no worlds, unrelated mods, prior backups, preexisting dirty source or Git history changed. No commit/push. Full reproduction, observed failures, exact tests, route metrics, caveats and deployment receipt: **`docs/PURSUIT_ROUTE_CARPET_TERRAIN_2026-11-05.md`** and ignored evidence under `build/pursuit-optimization-live-20261105/run/`. Remaining work if requested: production-client testing at unsupported cliff edges and sustained paired 64-on-one server CPU profiling; neither should be claimed solved from these short trials.

## 2026-11-05 12:31 EST - CARPET PARKOUR COLLISION A/B: HIGH-DENSITY FALLS TRACED; NO NEW DEPLOYMENT

Following the user's request for **further testing**, ran a fresh isolated source-identical Fabric 1.21.1 + Carpet server under `build/carpet-parkour-deep-20261105` (239/239 source file hashes equal, loopback-only ports, other worlds untouched). Controlled normal `team collisionRule always` vs `never` for individually summoned Named crossing the same two unsupported canopy gaps after chasing one anchored fake Survival player; all Crossed physically moved (never teleported), only fake target was occasionally re-centered. **64 mob results, reversed trial order:** normal crowd collision **54/64 and 56/64 remained** with **10 and 8 physically sampled falls**, respectively; with mob-to-mob collision disabled **64/64 and 64/64 remained**, **0 falls**, all over both gaps. At 16 density, 2/2 normal and 2/2 no-collision runs were **16/16 safe**, so the earlier one-off 15/16 failure is intermittent. All measured runs near 20 observed TPS, **not** a proven lag cure or meaningful paired CPU speedup. Also passed a real 4-cell launch-to-landing sprint jump (three unsupported gap cells), max X=245.36, min Y77, airborne samples above gap. Source confirms routine Named push fast path delegates to vanilla `super.pushAwayFrom`; causal A/B evidence supports investigating midair crowd push interference, but exact per-tick impulse remains untraced. **Recommended priority:** instrument committed midair push + heading/velocity, add required crowd-jump regression, preserve grounded collision, rerun server stress. Full script/results/limits: `docs/PARKOUR_CARPET_COLLISION_AB_2026-11-05.md`. Test server stopped; no code changes, JAR replacement or Git commits. Prism JAR SHA256 `CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825`.

## 2026-11-05 09:16 EST - LIVE CARPET PARKOUR LOAD / CROWD SAFETY TESTED; NO SOURCE UPDATE OR NEW DEPLOYMENT

The user authorized real Carpet testing (and optional extra mods) of the morning's parkour probe-reuse release. Created an isolated Minecraft 1.21.1 Fabric/Carpet 1.4.147 + Mobius Automata server at `build/carpet-parkour-20261105/`, with 239/239 source files hash-identical to the main repo and no Prism/user-world modifications. **PASS**: one Named physically crossed five unsupported canopy gaps (16.0 s, min Y77, 20.031 observed TPS); a Named held safely when an intermediate landing was missing and resumed after its restoration (20.002 observed TPS); **8/8** Named completed a two-gap pursuit safely (20.182 observed TPS). **FAIL crowded jump survival**: **15/16** survived a two-gap anchored-target test (20.015 TPS), with one actual recorded missed jump at X=110.50 Y78.02 -> X=110.70 Y74.93 above the unsupported gap and continued fall. With **64** and an in-range moving/falling player, only **37/64** remained, 17.753 observed TPS and a 41-tick-behind warning; the falling target confounds the CPU/safety result. With the fake target position periodically restored to the canopy, **52/64** remained and completed both gaps, but **12 disappeared** despite 19.992 observed TPS and final rolling mean 2.4 ms/P95 4.1 ms, no catch-up warning. The earlier 64 idle-distance test was invalid because the player was outside Named's 48-block follow range. Exact methods, limitations, receipts and recommended next physical regression: `docs/PARKOUR_CARPET_ACCEPTANCE_2026-11-05.md`. **No production source modification, installation, or new JAR build** in this testing-only follow-up; installed Prism JAR SHA256 stays `CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825`. Do not claim crowded canopy safety or a proven paired CPU speedup yet.

## 2026-11-05 08:37 EST - PARKOUR PLANNER PROBE REUSE VERIFIED AND DEPLOYED

The user asked for smarter and more efficient parkour pathfinding and authorized extensive testing. In `AutonomousParkourPlanner`, one synchronous ordinary-first/sprint-fallback decision now reuses certified stand cells, jump corridors, root first-hop preflights, crown walkable areas and run-up takeoff lists instead of repeating equivalent physical checks. Already-visited crown adjacency is precomputed once as a precise 3x3x3 landing exclusion neighborhood, eliminating 27 lookups per candidate while preserving the same loop/safety rule. Probe counts shown in route debug now include both planning phases. These are per-decision optimizations, **not cross-tick cached physics**; the traversal still revalidates geometry at each physical jump commitment. Added two targeted JUnit regressions, including one that failed on the pre-fix duplicate checks and then passed.

**VALIDATION:** `gradlew.bat build --no-daemon --console=plain --max-workers=2` returned BUILD SUCCESSFUL in 2m 41s: **350/350 required Minecraft GameTests; 600/600 JUnit across 59 suites, zero failures/errors/skips**; `git diff --check` passed. **DEPLOYMENT:** Remapped `build/libs/crossed-nomad-0.1.0.jar` (893,813 bytes), SHA256 `CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825`, hash-verified installed to Prism `crossed/minecraft/mods/crossed-nomad-0.1.0.jar`, exactly one active Crossed JAR. Prior SHA256 `35DA1E85C8BA6329CA36FF5320F5DC3EB3A04B67BFE9E97D79BAA8CBCCE8D381` backed up with matching hash at `crossed/crossed-nomad-backups/20261105-083658331-crossed-nomad-0.1.0.jar`. No Minecraft process at installation; worlds, other mods, prior backups, unrelated dirty files and Git history preserved. No measured paired 64-on-one server TPS/MSPT improvement or organic canopy chase playtest yet; these remain acceptance work. Full change/safety/test description: `docs/PARKOUR_DECISION_PROBE_REUSE_2026-11-05.md`.

## 2026-11-03 19:45 EST - FOLLOW-UP 64-NAMED TARGET-DRIFT TRACE; NO NEW RELEASE

After deploying the Named-only collision fast path and V3 reverse-edge memo, a non-mutating isolated Fabric/Carpet 64-Named/one-moving-player trace sampled two tagged pursuers for 18 seconds. Actor IDs 2/18 each recomputed ~54-55 genuine fresh vanilla paths, **53 route reissues apiece**, and mean **6.98/7.08 tick** probe spacing despite `PROBE_INTERVAL=10`; almost all probes correlated with live target BlockPos drift. This confirms frequent target-drift-triggered replan, but does **not** prove it dominates wall-clock server lag. The 18-second trace-enabled run retained all 64 safely grounded, observed 380 ticks/18.085 seconds (catch-up >20 possible), final tick mean 23.1 ms/P95 51.4/P99 201.6; no matched new-code comparison or actual Prism 64-on-one retest. Canonical source and installed Prism JAR **unchanged** at SHA256 35DA1E85C8BA6329CA36FF5320F5DC3EB3A04B67BFE9E97D79BAA8CBCCE8D381. Snapshot `server.properties` restored with equal SHA after clean test shutdown. Exact artifacts and limits: `docs/CHASE_64_TARGET_DRIFT_PROBE_2026-11-03.md`. Next change must reduce proven P95/P99 server-thread work without weakening target reversals, vanilla safety or full GameTests; do not assert lag fixed on this trace alone.

## 2026-11-03 19:26 EST - 64-NAMED SINGLE-TARGET COLLISION FAST PATHS TESTED AND DEPLOYED; TPS GAIN NOT PROVEN

User explicitly requested a fix after reporting that 64 manually summoned Named Crossed chasing one Survival player visibly stutter while client FPS is fine. The Prism log reproduced actual server overload (41/41/114 ticks behind). The previous isolated 64/four-player test was insufficient; a real 64/one JFR trace and two nonprofiled seeded 64/one runs were collected. Implemented **two owner-local semantics-preserving optimizations**: (1) for **Named-vs-Named** collision pushes, after the original live unsafe-terminal-edge brake, avoid costly neighboring terrain checks when neither is working on terrain and no same-target crowd-yield suppression could apply; ordinary vanilla separation and all construction/unsafe-edge guards remain. All other archetype pairs follow original query sequencing. (2) `CrossedRouteWorldView.safeWalkEdge` now mirrors a certified or rejected **flat level-cardinal** corridor into the reverse edge's cache within the same synchronous world search, avoiding a redundant `getBlockCollisions` query while retaining new-view execution revalidation, diagonal/elevation checks and all physics guards. Added a JUnit truth-table test and required real Minecraft reverse-edge GameTest.

**Final validation:** initial broader all-archetype push fast path failed one unrelated Hunter bridge pacing GameTest by four ticks (576 versus >=580). To avoid modifying Hunter timing/test semantics, narrowed fast path to Named-vs-Named; a complete fresh `gradlew.bat build --no-daemon --console=plain --max-workers=2` then passed **350/350 required Minecraft GameTests**, **596/596 JUnit across 59 suites**, `BUILD SUCCESSFUL in 6m7s`, `git diff --check` 0. Two real 64-Named/one-player controlled flat seeded, nonprofiled 11-second runs both retained all 64 grounded, but **did NOT demonstrate whole-server speedup**: baseline 20.125 observed TPS, end mean 19.6 ms/P95 48.8; patched 20.047 observed TPS, end mean 20.1/P95 50.1. These single-run figures are comparable but noisy, and DO NOT establish that the user's severe integrated-server lag is solved. See `docs/CHASE_64_FASTPATH_2026-11-03.md` and original diagnosis `docs/CHASE_64_SINGLE_TARGET_DIAGNOSIS_2026-11-03.md` for methods, receipts and remaining profiling targets.

**DEPLOYED, hash verified:** final remapped `build/libs/crossed-nomad-0.1.0.jar` SHA256 **35DA1E85C8BA6329CA36FF5320F5DC3EB3A04B67BFE9E97D79BAA8CBCCE8D381** copied to Prism instance `crossed/minecraft/mods/crossed-nomad-0.1.0.jar`; the installed hash matched and exactly one active Crossed JAR remains; no target Minecraft process was running. Prior installed Stage 3 SHA256 **AA6BA3C55E4C89BAD07D9AC534C6F9D287FB2BD8415D698085BD78429A422E99** safely backed up (verified identical SHA) under `crossed/crossed-nomad-backups/20261103-192624302-crossed-nomad-0.1.0.jar`. User worlds, old backups, preexisting dirty files and Git history untouched; no commit, stash, reset, clean or push. Next most useful validation: have the player recreate the original 64-on-one scenario in Prism and collect an actual server-thread profile if the stutter remains, focusing forced fresh vanilla pathfinding and multi-Named target drift rather than hiding work behind slower reactions.

## 2026-11-03 - 64 MANUALLY SUMMONED NAMED CHASING ONE PLAYER: TICK LAG REPRODUCED; NO NEW JAR

After the Stage 3 release, user reported that **64 Named Crossed pursuing one player make the mobs' chase visibly lag even when client FPS is not the issue**. The actual Prism client `latest.log` confirms integrated-server tick overruns: 41, 41 and **114 ticks behind** (5709 ms) shortly after the 64-spawn, spread and Survival test. This is a **different workload** from the previous four separate 16-Named pursuit lanes. An isolated supported real Fabric/Carpet **64 Named vs one moving fake Survival player**, profiled with JFR using the untouched Stage 3 source snapshot, ran at **168 ticks / 11.063 seconds = 15.186 observed TPS** and ended with average **31.3 ms MSPT, P95 83.2, P99 136.4**; stress harness correctly flagged its 19-TPS floor violation, but the actors stayed present and safely grounded. JFR showed notable block-state/collision and route-world-view costs, but no single proven causal fix. Individual `/summon` entities are not an organized Named Crew with assigned leader. **No production code changed, no new JAR built/deployed; the current Stage 3 Prism artifact was left untouched.** Full evidence, reproduction paths and prioritized next profiling/fix targets: `docs/CHASE_64_SINGLE_TARGET_DIAGNOSIS_2026-11-03.md`. Do not cite Stage 3 64/four TPS as evidence 64/one should run smoothly.

## 2026-11-03 - STAGE 3 RESPONSIVENESS/FAIRNESS/PROFILE ACCEPTANCE: ONE VERIFIED COLLISION OPTIMIZATION, 349 GAMETESTS GREEN

User requested Stage 3: chase onset, continuity, search/reacquisition/disengagement, combat approach, horror fairness and multi-NPC AI profiling, followed by measured bottleneck optimization and retests. A real Fabric/Carpet 64-Named/four-moving-fake-player JFR investigation identified `CrossedRouteWorldView.checkWalkEdge` as the leading mod-specific CPU hotspot: **77 of 467** server-thread execution samples included that method. The six overlapping body-block collision scans on a **level cardinal WALK edge** now use one geometrically equivalent swept AABB (83.3% fewer block-collision queries on eligible edges); all original loaded-chunk guards, world-backed movement certification, diagonal/elevation samples and physical execution checks remain. Added three required `CrossedRouteCollisionGameTests`; an independent read-only review confirmed geometry equivalence and a separate deterministic property check passed **120,036 synthetic collision cases**. The initial live fixture longer than its artificial runway was corrected; under a non-profiled current-source real Carpet stress, **64 Named + four moving fake Survival players remained present and safely grounded with 20.003 observed TPS over 11.348 s**. JFR instrumented runs had <19 TPS and incomparable startup/background load, so **no measured whole-server CPU gain is claimed**. New build **349/349 required Minecraft GameTests**, fresh separate JUnit **595/595** across 59 suites, `git diff --check` 0. No new source-level regressions confirmed. Complete source, measurements and limitations: `docs/STAGE3_RESPONSIVENESS_PERFORMANCE_2026-11-03.md`.

**Current deployed binary independently verified:** main remapped JAR and installed Prism `crossed` JAR both SHA256 **AA6BA3C55E4C89BAD07D9AC534C6F9D287FB2BD8415D698085BD78429A422E99**, one active, target instance not running; it was already present during final guarded install check so no redundant overwrite. Stage 2 SHA256 **87FDB2DB28C8FF3CF71BE58F1AAD98E8931F3B235C83128053369EA6C68300D7** is preserved in backup `crossed-nomad-backups/20261103-152009975-crossed-nomad-0.1.0.jar` with matching SHA. Other ongoing auto-mcs and Modrinth game processes were left alone. Important remaining design caveat: normal/unassigned Crossed can track a hidden live player's current coordinates for up to 200 unseen ticks under the existing intentional vanilla-style target contract, potentially appearing unfair; not modified silently. No audible horror rating, paired old/new CPU benchmark, or live Stage 3 Prism playthrough. Dirty source, world saves and backups preserved; no commit/reset/stash/clean/push.

## 2026-11-03 - STAGE 4 END-TO-END ACCEPTANCE VERIFIED; CURRENT STAGE 2 JAR RETAINED

User requested Stage 4 final acceptance for pathfinding, detection, combat, animations, audio, multiplayer/gameplay compatibility, error logs and the original improvement goals. **Fresh Stage 4 evidence:** an actual Prism 1.21.1 client with 97 mods successfully loaded a new isolated test world; a summoned Named Crew Crossed detected and physically killed the Survival player twice with an observed sword/melee pose; client/server saved and exited normally. New main-repo full build passed **346/346 required Minecraft GameTests** in 4m15s. The JUnit task was cached in that build, so a separately forced fresh test run passed **595/595 JUnit across 59 suites** (zero failures/errors/skips) in 29s. An independently hash-identical 238-file source snapshot ran real Fabric 1.21.1 + Carpet with **four moving fake Survival players and 64 Named Crossed**: **19.995 TPS over 11.003 s/220 ticks**, whole-server 100-tick average 16.7 ms, P95 37.0 ms, P99 86.2 ms; **all 64 Crossed present, grounded at Y>=77 and moved >20 blocks**; all players present, RCON script exit 0, server shut down normally. Independent source review found no new confirmed blocking regression. Full receipts and scope: docs/STAGE4_ACCEPTANCE_2026-11-03.md.

**IMPORTANT LIMITS:** No two real human multiplayer clients, audible sound/mix quality measurement, live projectile-hit/friendly-fire visual verification, full bow-draw animation review, long organic raid soak, subjective terror comparison or paired old/new CPU benchmark. Nonfatal client-mod warnings and Mojang authlib fake-profile parsing exceptions occurred; the tested gameplay continued. No source fix was needed, and no new JAR was installed: main rebuilt artifact and installed Prism JAR still match SHA256 **87FDB2DB28C8FF3CF71BE58F1AAD98E8931F3B235C83128053369EA6C68300D7**. Large original dirty source, user worlds, Prism backups and Git history were preserved; no reset, clean, stash, commit or push.

## 2026-11-03 13:14 EST - STAGE 2 NAVIGATION RELIABILITY REGRESSIONS VERIFIED AND DEPLOYED

User requested Stage 2: verify straight pursuits, corners, narrow passages, doors, complex and changing obstacles, moving/reversing player positions, unreachable destinations, target loss/reacquisition and stuck recovery; fix failures and re-run acceptance. The prior Stage 1 navigation architecture is preserved. Added four required Minecraft 1.21.1 `CrossedNavigationReliabilityGameTests` fixtures: 180-degree reversal while actively chasing, a door opening in a one-block corridor, an obstacle inserted into a live pursuit with a valid outside detour, and a completely sealed bedrock chamber with an unreachable player. The original sealed-room test found **109 V3 complete-route attempts in 155 ticks**, without terrain work; a failed route's immediate retry caused repeated costly path searches. `CrossedTraversalGoal` now remembers a failed V3 **execution** for ten ticks, keyed to target identity and location, actor stand, nearby changed-block revision and loaded chunks, so unchanged bad attempts are throttled while player motion, world modification and actor movement permit prompt reconsideration. Valid paths, ordinary progress, physical movement and live geometry checks remain authoritative. Fixed a Stage 1 pursuit-audio regression by reusing `canObserveAssignedPlayer` instead of doing a second independent LOS query; strengthened `Phase5TargetingGameTests` to deliberately exercise audio and priority tracking on the same tick. Fixed search priority so a follower's own recent direct player evidence can override an older leader hunt waypoint; added direct-evidence GameTest while retaining leader SEARCH-over-HUNT precedence. See `docs/NAVIGATION_STAGE2_2026-11-03.md` for exact source-level findings, fixture design and caveats.

**FINAL GATE PASS:** Initial broad run correctly detected the audio and repeated-path regressions; source fixes and focused tests then passed **23/23 required GameTests**, and final full `gradlew.bat build --no-daemon --console=plain --max-workers=2` returned **BUILD SUCCESSFUL in 5m5s**, **346/346 required Minecraft GameTests**, **595/595 JUnit (59 suites, 0 failures/errors/skips)**. `git diff --check` exited 0. Other established routes, target transitions, melee, construction, door, parkour and 16-Crossed crowd tests passed. Fixed geometric GameTests are not a proof against every unreproduced world issue; user world manual verification, subjective horror quality and paired CPU benchmarking remain outstanding.

**DEPLOYMENT VERIFIED:** Remapped candidate `build/libs/crossed-nomad-0.1.0.jar` **889,031 bytes**, SHA256 **`87FDB2DB28C8FF3CF71BE58F1AAD98E8931F3B235C83128053369EA6C68300D7`**, installed at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`, hash checked equal; exactly one active Crossed JAR. Prior installed SHA256 `836A3D3E9D6A184B67B212A36DD5D9241EF0DA55314A19FF98122A5E2E945DA2` backed up with matching verified SHA to `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261103-131415087-crossed-nomad-0.1.0.jar`. No game Java process during install. Existing Prism worlds, mods, older backups, unrelated dirty source and Git history preserved; no reset/clean/stash or commit. **This is the current installed build; the earlier 12:38 EST Stage 1 entry below is historical.**

## 2026-11-03 12:38 EST - RESPONSIVE PURSUIT RECOVERY, COORDINATED SEARCH AND HORROR CUES VERIFIED AND DEPLOYED

User requested reliable, efficient, responsive and scarier pathfinding, a full navigation integration review, regression tests, a multiple-enemy performance run and local installation. The already advanced Navigation V3 architecture remains the sole purposeful MOVE owner. A **new bounded `CrossedPursuitStallWatch`** now detects 32 ticks of insufficient physical travel on an owned complete safe walking pursuit, re-probes no more often than every 40 ticks, and resets on progress, target switch, combat arrival or different movement ownership. On a genuinely stalled pursuit with a new certified complete route, `CrossedTraversalGoal` retires its old owned path first: actual Yarn 1.21.1 `EntityNavigation.startMovingAlong` inspection showed an equivalent new path otherwise retains the old stuck waypoint. Vanilla complete safe walking routes still win when advancing normally. Fixed `CrossedObjectiveProviders.leaderSupport` so hunting-party followers share the leader's *recent last-known player SEARCH* before an older HUNT waypoint. Added rare, spatially audible pursuit/search voice cues using vanilla vindicator/pillager sounds, with a shared 110-tick per-player group budget and no stealth-revealing tracking. Full details: `docs/PURSUIT_RELIABILITY_2026-11-03.md`.

**FINAL VALIDATION:** Focused RED/GREEN JUnit and two real game regressions (`complete_pursuit_stall_recovery`, `search_leader_priority`) completed. `gradlew.bat build --no-daemon --console=plain --max-workers=2` returned **BUILD SUCCESSFUL in 4m37s**, **341/341 required GameTests** and **595/595 JUnit over 59 suites, zero failures, errors or skips**. `git diff --check` zero. An isolated current-source Fabric 1.21.1 + Carpet 1.4.147 dedicated server replayed **64 Named chasing four moving fake Survival players** in four supported lanes: **223 ticks in 11.153 s, observed 19.995 TPS**, tick query **15.1 ms mean MSPT, P95 29.5 ms, P99 62.8 ms**, all 64 present and grounded at Y77, all fake players alive. Initial no-Crossed baseline measured 11.9 ms mean/26.3 ms P95 but experienced server/world startup settling; comparisons with the older 2026-10-12 6.8 ms mean snapshot are not a paired CPU delta. Native profiler start/stop ran but no per-method artifact was retained due immediate server stop. Server fully shut down. Human audio perception and the actual original Prism world were not manually playtested; no universal-pathfinding-perfection claim.

**DEPLOYMENT VERIFIED:** Final remapped `build/libs/crossed-nomad-0.1.0.jar` **888,269 bytes, SHA256 `836A3D3E9D6A184B67B212A36DD5D9241EF0DA55314A19FF98122A5E2E945DA2`**, installed and independently hash-verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`. Previous JAR SHA256 `52D78C7D2D5F512A57222B6403A67DF5C510D47C044BB3A1BDA6469E072B5AE5` backed up and hash-confirmed at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261103-123852627-crossed-nomad-0.1.0.jar`. No Minecraft Java game process at install; **one active Crossed JAR**. Existing worlds, mods, prior backups and unrelated dirty/untracked work preserved; no commit, push, reset, stash or clean. **This is now the current installed build**, superseding the 2026-10-26 entry below. Next: user may test corners/doors and threatening chase sounds in their real Prism world, providing video/log evidence for any newly observed failures.

## 2026-10-26 07:09 EDT - NAMED CREW COORDINATED BUILD SUPPLIES VERIFIED AND DEPLOYED

User requested: **enhance team building coordination**. Preserved existing CrossedTerrainCoordinator route reservations (single builder, corridor leases, no crowding, protected geometry and terrain policy) and addressed a tactical bottleneck: a Named bridge/step/pillar builder with an exhausted construction budget could wait for recovery while nearby idle crewmates still had full budgets. The acting Named builder may now borrow **one renewable construction-budget unit** from an idle **same-CrewId Named** within six blocks when its own supply is zero. Donor selection prefers higher available budget with deterministic UUID tie break. The acting builder remains the only authorized terrain action owner. The donor's own budget is debited immediately before the authorized world mutation, with a refund to the same donor if the placement fails. Other crews, distant members, and active terrain-route owners cannot supply blocks. Existing renewable recovery remains when supplies are exhausted. Only Named can borrow. Normal safe-route preference, mobGriefing, terrain reservations, build policy, save data, group identity, and roles remain unchanged. Source: Crossed.hasConstructionMaterial / consumeConstructionMaterial; NamedCrewCrossedEntity.findConstructionSupplyDonor; bridge, step, and pillar execution in CrossedTerrainActionExecutor. In-world test: NamedCrewNaturalRoleGameTests.namedBuildersBorrowOnlyRealNearbyCrewSupplies. Detailed description: docs/ENCOUNTER_PROGRESSION_2026-10-25.md.

**VALIDATION VERIFIED:** Gradle compileJava compileGametestJava test passed. Full Gradle build exited BUILD SUCCESSFUL in 4m 7s: **339/339 required Minecraft GameTests** and **588/588 JUnit across 57 suites, 0 failures/errors/skips**. git diff --check passed. Code review verified debit occurs only at the final valid placement, with the proper refund for both placement and pillar. Ordinary survival gameplay has not yet been observed.

**DEPLOYMENT VERIFIED:** New remapped build/libs/crossed-nomad-0.1.0.jar, **884,973 bytes**, SHA256 **52D78C7D2D5F512A57222B6403A67DF5C510D47C044BB3A1BDA6469E072B5AE5**, installed and hash-verified at %USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar. Prior JAR SHA256 **5DC296504F6936242D4B6B02E56AA6339BD8D9CD91724FBDBC790A5A49A61D7B**, backed up and independently hash-verified at %USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261026-070933390-crossed-nomad-0.1.0.jar. No Minecraft/Java game processes during guarded deployment; **exactly one Crossed JAR active** afterward. Existing backups, other mods, saves, unrelated dirty/untracked work and Git history untouched. No commit/push/reset/clean/stash. **This is the current installed build; the prior entry below is its preceding build.**

## 2026-10-25 21:51 EDT - NAMED CREW IDENTITY, ONE NAMED BANNER LEADER VERIFIED AND DEPLOYED

User requested that powerful **Named groups have names**, their **individual leaders have names and carry the banner**, while other Named followers remain as intelligent as leaders but have **no red banners**. Added `NamedCrewNames`, deterministic human-readable group names derived from each existing persisted `CrewId`, and personal leader names shown as `<leader> | <crew>` (for example `Rook | The Iron Crows`). The group name is consistent for every member, including after reload; no new mutable save schema is required. `NamedCrewCrossedEntity` refreshes its leader display on role assignment and NBT reload, keeps a sole leader's red offhand banner, strips any inherited leader banner from followers, and leaves followers as full Named Crew archetypes with unchanged advanced traversal, door use, tactical construction/breaching and assigned specialist roles. Standalone spawn eggs and solitary event members no longer accidentally turn into one-member banner groups. Natural Named crew and organized Named raid group paths are covered. The existing external-leader solitary-Named special case and group AI are preserved. Gameplay notes: `docs/ENCOUNTER_PROGRESSION_2026-10-25.md`.

**VALIDATION VERIFIED:** Focused `NamedCrewNamesTest` passed. A full `gradlew.bat build --no-daemon --console=plain --max-workers=2` run first encountered the **previously observed intermittent** unrelated `Phase5TargetingGameTests.naturallyAcquiredSurvivalPlayerStartsExactBreakAfterOakFunnelIsSealed` failure (actor moved from expected open-funnel source before its first assertion), but both new natural-crew checks and the updated Named raid check passed. No physics code or tests were changed or weakened. A clean full rerun then exited **BUILD SUCCESSFUL in 3m 10s**, with **338/338 required Minecraft GameTests passed** and **588/588 JUnit in 57 suites, zero failures/errors/skips**. `git diff --check` passed. Organic user-world playtesting not yet performed.

**DEPLOYMENT VERIFIED:** Remapped `build/libs/crossed-nomad-0.1.0.jar`, **884,033 bytes**, SHA256 **`5DC296504F6936242D4B6B02E56AA6339BD8D9CD91724FBDBC790A5A49A61D7B`**, installed and hash-confirmed at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`. Prior installed SHA256 **`62ED875840CA8884BF89761FA2429B768B260B49EA350E95EC46D15E2D63DA70`** backed up and hash-verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261025-215137077-crossed-nomad-0.1.0.jar`. No Java/Minecraft game processes running during guarded installation, **one active mod JAR** afterward; existing worlds, unrelated mods, prior backups, dirty/untracked movement work, and Git history left intact. No commit, push, reset or stash. **This is the current installed build; the 21:25 entry below is its previous build.**

## 2026-10-25 21:25 EDT - FOUR SINGLE-FACTION RAIDS VERIFIED AND DEPLOYED

The user requested Scattered, Pack, Hunter and higher-tier raids where **each raid contains only its own Crossed archetype and has a mandatory leader of that same archetype**. Added `RaidComposition` to choose the raid faction separately from the existing SMALL/MEDIUM/LARGE pressure tier. Scattered raids spawn 2-4, Pack 4-6, Hunter 5-8, and Named crews 4-6, subject to configured and player-progression size caps. EARLY players get only Scattered; STONE unlocks Pack; IRON unlocks Hunter and rare Named on LARGE raids; ADVANCED increases the chance of Named. Forced debug raids bypass stage gating. All followers adopt their own faction hunt leader; existing tier-specific crew roles, ranged specialists and ownership precedence are retained. Scattered weapons stay no stronger than wood; IRON-stage Named equipment is capped at iron. New `CrossedRaid.Faction` NBT persists the faction; pre-upgrade raids without that field still deserialize as `LEGACY_MIXED` without changing active memberships. Detailed design and default weights: `docs/ENCOUNTER_PROGRESSION_2026-10-25.md`.

**VALIDATION VERIFIED:** `gradlew.bat build --no-daemon --console=plain --max-workers=2` exited 0 with **336/336 required Minecraft GameTests passed**, including all four production-spawner faction/leader/weapon tests; JUnit XML verifies **586/586 tests across 56 suites, 0 failures/errors/skips**. `git diff --check` returned 0. Compiled `compileJava`, `compileGametestJava`, `remapJar`, full GameTests and all JUnit tests passed. In-world organic user playtesting is not yet performed.

**DEPLOYMENT VERIFIED:** remapped `build/libs/crossed-nomad-0.1.0.jar`, **881,800 bytes**, SHA256 **`62ED875840CA8884BF89761FA2429B768B260B49EA350E95EC46D15E2D63DA70`**, installed to `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`; installed hash matches candidate, **ACTIVE_COUNT=1**. Previous installed SHA256 **`5BA333AB251759659D0541A2ED6527D93C412E2B3CC168DB1D3DA131038FD7A1`** independently backed up and hash-confirmed at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261025-212547320-crossed-nomad-0.1.0.jar`. Minecraft/GameTest Java processes were absent at install; Prism launcher GUI was allowed to remain open. All existing saves, other mods, backups, unrelated dirty/untracked navigation source, and Git history were preserved. No commit/push/reset/stash or cleanup. **This is the current installed Crossed Nomad build; the 21:01 entry below is its prior version.**

## 2026-10-25 21:01 EDT - WILDERNESS CROSSED AND EQUIPMENT PROGRESSION VERIFIED AND DEPLOYED

User requested occasional zombie-style wild Crossed, roughly 90% Scattered with only empty hands/sticks/wooden swords, leaders for each Crossed tier and additional group roles, Named withheld until iron-armor level, and fairer player-progression tracking. Implemented lower wilderness spawn weight 19 with Scattered/Pack weights 18/1 (approximately 90% of natural Crossed *individuals* given default group sizes), vanilla darkness checks, removed natural Hunter/Named spawns in favor of pressure-triggered hunts/raids, and prevented Scattered from picking up upgraded loot. Scattered natural leaders remain wooden-tier and distinguishable; natural and organized groups receive tier-specific leader and follower roles; Pack bow specialists carry 4-6 shots. Named keep their legacy multi-member crew leadership and solitary Named external-leader semantics. New world-persistent per-player EARLY / STONE / IRON / ADVANCED stages are sampled every 20 ticks or when an encounter is selected, and cap hunt and raid tiers/group sizes; Named first enter automatic high-pressure encounters at IRON with diamond-tier equipment replaced by iron, with full high-end loadouts at ADVANCED. Debug hunts and raids bypass progression caps for tests. Exact implementation, balancing table and limits: `docs/ENCOUNTER_PROGRESSION_2026-10-25.md`.

**VALIDATION VERIFIED:** final corrected `gradlew.bat build --no-daemon --console=plain --max-workers=2` ran a Fabric 1.21.1 GameTest server; `build/run/gameTest/logs/latest.log` says **332/332 required Minecraft GameTests passed** (including three new natural Scattered/Pack/Hunter group cases). JUnit XML: **581/581 tests in 55 suites, zero failures/errors/skips**. `git diff --check` exited 0. The preceding run failed two pre-existing operation-identity GameTests because a solitary Named had been promoted under an external Pack leader; source logic was restored and both passed on the final full run. No unrelated movement source, tests or dirty/untracked files were reset or discarded.

**DEPLOYMENT VERIFIED:** final remapped `build/libs/crossed-nomad-0.1.0.jar`, **879,337 bytes**, SHA256 **`5BA333AB251759659D0541A2ED6527D93C412E2B3CC168DB1D3DA131038FD7A1`** equals independently checked installed `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`. Previous 862,049-byte installed JAR hash **`0C88306F834FCF81203406E61A7A99A7195E8C16222C162B01086B69BECA91C5`** backed up and hash-confirmed at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261025-210138650-crossed-nomad-0.1.0.jar`. No Java/Minecraft processes were running at deployment; **exactly one active Crossed JAR** afterward. Existing worlds, mods, other backups, dirty movement sources and Git history left untouched. Next step is normal user playtesting of wild darkness spawns, Scattered leader equipment, Pack ranged specialization, progression-stage thresholds and Named late-game raids; the complete fixed-fixture validation does not guarantee every organic player encounter. This is the current installed SHA; earlier entries below are historical.

## 2026-10-12 11:56 EDT - USER-REPORTED LOOP FIX VERIFIED AND DEPLOYED

Immediately after V2 release the user reported a Named Crew route loop. Live Prism log: mob49 ticks 6694-6745 jumping from (-519,73,193) to (-518,73,196), then (-517,73,195) to (-515,74,193), then back toward (-518,72,194) with stationary player (-530,75,187), repeatedly REPLAN elevation. Planner valued entire eventual route despite later descending continuation that ParkourRouteCommitment would automatically reject; immediate reversal discouragement could not detect a three-hop revisit. Added ParkourCycleGuard, recent physically completed stand history (18 cells, 80 ticks) blocking near-visited unproductive returns; permits measurable new best progress, reset on target change/movement, protects existing single MOVE owner and safe fallbacks. Added planner retainedHopsAdmissible to reject guaranteed unretainable later descents while permitting deliberate first-hop safe descent. New RED-to-GREEN JUnit coordinate tests.

FULL final build: 577/577 JUnit (53 suites), 329/329 required Minecraft GameTests, BUILD SUCCESSFUL 3m13s, git diff --check pass. Full report docs/PARKOUR_LOOP_FIX_2026-10-12.md and output build/parkour-cycle-20261012-final-full.log. Installed new 862049-byte Prism crossed mod JAR hash SHA256 0C88306F834FCF81203406E61A7A99A7195E8C16222C162B01086B69BECA91C5. Prior V2 858102-byte SHA256 1CE7C0E5B946AFB0328003C9B650E3B3B817422990D4880EA16090404F90C4EE backed up/hash-verified at %USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261012-115609086-crossed-nomad-0.1.0.jar. No Minecraft game running during deploy, one active JAR. Original user-world exact terrain NOT re-playtested post-fix; no guarantee of perfection. Do not describe previous 01:27 installed SHA as current.

## 2026-10-12 01:27 ET - RECORDER V2 FINAL CLIMB REGRESSION, STRONGER CARPET LOAD TEST AND VERIFIED DEPLOYMENT

**This entry supersedes the 01:09 V2 candidate below as the currently installed and fully validated release.** The later independent audit found a real climb-classifier regression: an event attributed the last climbing frame as its origin. Wrote a focused RED JUnit and fixed the source to retain the actual climb launch frame and full vertical delta; reran tests GREEN. Reconfirmed clock/player-session and dimension discontinuities, unsafe long fall/jump rejection, one-track-per-player resource caps, per-Named witnessed-LOS filters and independent physical route planning. Existing V3/4A-4C navigation, sole MOVE owner, live collision and previously fixed high edge remain unchanged. Full detailed report: **docs/PLAYER_MOVEMENT_RECORDER_V2_RELEASE_2026-10-12.md**.

Final source snapshot: **build/movement-v2-snapshot/** independently compiled with 203 source/resource SHA matches to the current dirty repo. **329/329 required real Minecraft GameTests, 572/572 JUnit tests (52 suites), zero failures/skips, BUILD SUCCESSFUL in 2m 5s**. Receipt: build/movement-v2-snapshot/snapshot-final-acceptance.log. Real fresh-world **Fabric 1.21.1 dedicated server + Carpet 1.4.147** replay, last complete five cases at build/movement-v2-snapshot/build/recorder-v2-final-round4/: sprint/90-degree turn/reversal 20.346 TPS; two true unsupported leaf-gap jumps plus repeated physical jumps 19.990 TPS, 19 V2 witnessed jump events, Named own physically completed hops; elevation/obstacle 19.987 TPS; dangerous high unsupported leaf edge 19.964 TPS, player Y=-60 while Named held Y77; 32 Named/1 fake player group chase 20.047 TPS, surviving and progressing. Additional wholly separate fresh Carpet stress build/movement-v2-snapshot/build/recorder-v2-stress64/: **64 Named / 4 moving fake Survival players, 20.044 TPS over 221 ticks**, mean **6.8 ms MSPT, P95 13.8 ms**, all 64 Named present and safely grounded at Y77; zero-Named/four-player baseline 20.067 TPS, mean 4.8 ms P95 7.3 ms. This does not isolate recorder-only cost against an old release. All dedicated test servers stopped; Prism saves and other mods untouched.

**Latest deployment SHA, not the older 01:09 SHA:** A 347-entry JAR comparison proved the previously installed 858,043-byte V2 SHA 80F740A8EDDDC2F71A6312BC30D6BCF84ECBEBADD3265762E7D01DC4F347FD25 differed from the fully tested candidate **only** in PlayerMovementRecorderService$Track.class (climb-start fix); javap reviewed. Backup hash verified at %USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261012-012701983-crossed-nomad-0.1.0.jar. Installed remapped JAR is **858,102 bytes, SHA256 1CE7C0E5B946AFB0328003C9B650E3B3B817422990D4880EA16090404F90C4EE**, source/tested candidate/installed hash matching, exactly ONE active Crossed JAR and no running Minecraft game at deployment. No reset/stash/cleanup. Next: user manual playtest in the original Prism world; do not promise literal perfection or general all-world safety. Navigation V3 Phase 5 not undertaken.

## 2026-10-12 01:09 ET - Shared Player Movement Recorder V2 IMPLEMENTED, CARPET-VERIFIED AND DEPLOYED

User authorized full implementation plus real dedicated Fabric 1.21.1 + Carpet moving fake-player pursuits and regression-driven fixes. V2 adds one transient, bounded movement history per active Survival player (**256 frames, 64 classified events, up to 600 ticks of event retention**), strict **per-Named continuous LOS and target-generation authorization**, 20Hz actual motion observations, physically meaningful jump/fall/turn/sprint/climb classification, and real-player autonomous route **planning from evidence rather than exact player-hop replay**. Existing `CrossedTraversalGoal` sole MOVE ownership, physical jump controller, cached route planner, real-world landing checks, construction/bridge fallback, and the previous high-edge brake remain. Final `build/movement-v2-validation-final-2.log`: **329/329 required Minecraft GameTests, 571/571 JUnit across 52 suites, 0 failures/0 skips, BUILD SUCCESSFUL in 2m 41s**; an additional post-deployment complete JUnit rerun `build/movement-v2-junit-final-postdeploy.log` passed **572/572** (latest test source count), `git diff --check` 0. Additional fresh isolated real Carpet dedicated server `build/recorder-v2-final-20261012/` plus supplemental controls exercised sprint/180-degree reversal/lateral turn, 13 consecutive observed jump events, elevation/wall recovery (Named reached player's same y=78 platform), high unsupported edge with one and eight Named (all supported; player fell to y=-60), and **32 live pursuing Named all surviving**, with target moving and 20.009 TPS, P95 MSPT 34.2 ms in that group case. Controlled individual pursuit P95 MSPT 3.8-4.0 ms. Earlier invalid unloaded or player-runoff fixtures were identified, corrected and not counted as clean positive evidence. Exact source/report/evidence paths, measured summaries, caveats and rollback are at `docs/PLAYER_MOVEMENT_RECORDER_V2_CARPET_RELEASE_2026-10-12.md`. **DEPLOYMENT VERIFIED:** New 858,043-byte Prism `crossed/minecraft/mods/crossed-nomad-0.1.0.jar` SHA-256 **`80F740A8EDDDC2F71A6312BC30D6BCF84ECBEBADD3265762E7D01DC4F347FD25`**, one active Crossed JAR, exactly matching tested remapped candidate. Old 843,898-byte SHA **`5E84C73A31183A9F8137B899864DF574C70FFB927ECB149A21E645AB2C668486`** backed up/hash-verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261012-010952105-crossed-nomad-0.1.0.jar`. Independent performance delta versus old JAR and every user-world corner case remain unproven, do not claim perfect behavior. Isolated servers stopped; existing worlds, backups, unrelated mods and dirty source preserved. **Next: user tests installed V2 in actual Prism world**, collects tagged logs/video for any newly observed issue. This standalone V2 work does not authorize Navigation V3 Phase 5.

## 2026-10-11 22:19 ET - LIVE CARPET HIGH-EDGE PURSUIT FIX VALIDATED AND DEPLOYED

User said **“go ahead”** authorizing a fix for the AFK Carpet test's unsupported elevated-edge fall. Same-target nonascending Named-Crew pursuit now retains its physics-validated terminal safety association across target-position drift; `CrossedGroundMoveControl` additionally brakes an uncertified horizontal ground MOVE_TO if the live target is far below safe drop and a short loaded-world forward probe has no safe stand. Real gravity and existing certified jumps/roof/bridge transitions remain authoritative, `CrossedTraversalGoal` is still sole MOVE goal. An overbroad intermediate partial-navigation stop caused two legacy tower/roof failures; that intervention was **reverted before final validation**. Original Carpet high-edge test replayed in isolated actual Fabric server: Named stopped safely at x30.069918, Y77 for 10.96s while player fell to Y=-60; server shut down. **Final stable** `build/carpet-edge-full-validation-final.log`: **329/329 required Minecraft GameTests, 558/558 JUnit (50 suites, no fails/skips), BUILD SUCCESSFUL in 4m 16s**, `git diff --check` passed. Built/installed remapped Prism `crossed` JAR **843898 bytes**, SHA256 **`5E84C73A31183A9F8137B899864DF574C70FFB927ECB149A21E645AB2C668486`**, one active Crossed JAR. Immediately prior Phase 3C/4A–4C release hash **`EDF200D08A04DA1DE8DCB4C24DEE7847938B401A04ACC94C594DAA411E0F20A1`** backed up and hash verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-221918156-crossed-nomad-0.1.0.jar`; older backups preserved. Full live observations, failure/recovery history, limitations and receipt: `docs/NAVIGATION_V3_CARPET_EDGE_SAFETY_FIX_2026-10-11.md`; previous raw report `docs/NAVIGATION_V3_CARPET_LIVE_TEST_2026-10-11.md`. No Minecraft worlds, unrelated mods or source changes overwritten. **Phase 5 remains unauthorized/not begun.** Older entry below documenting unsafe edge describes the pre-fix state.

## 2026-10-11 evening ET - LIVE CARPET SERVER QA: high-priority edge-pursuit fall found

At user's request to test with Carpet while AFK, ran an **isolated real Fabric 1.21.1 dedicated server** using Loom `runServer` (development classpath) with Carpet 1.4.147 and fake Survival players. Detailed report and raw sample paths: `docs/NAVIGATION_V3_CARPET_LIVE_TEST_2026-10-11.md`. Verified physical straight and reversal chase, five unsupported canopy gaps in an expanded final crown, active support removal/replacement, and eight pursuing Named mobs; 200 ticks in 9.95s (20.11 TPS) during a small local profiler sample. **New observed failure:** when the fake player sprinted off a high, unsupported leaf-platform edge, Named Crew continued beyond the safe edge and fell from Y=77 to Y=71.89; later entity query did not find it. This is a concrete live safety issue despite the earlier 328/328 GameTests. Reproduce as a targeted GameTest and inspect active/fallback pursuit around dropped targets before claiming fall safety; do not unilaterally patch or deploy based on the AFK testing-only instruction. Prism installed release hash remained `EDF200D08A04DA1DE8DCB4C24DEE7847938B401A04ACC94C594DAA411E0F20A1`. This live test did **not** start Phase 5.

## 2026-10-11 14:00 ET - Navigation V3 Phase 3C and Phase 4A-4C COMPLETE, VALIDATED AND DEPLOYED

The user explicitly directed **"finish all of phase 3 and 4 pls"**, superseding the earlier 3B-only/playtest stop. Phases **3C (physical air/landing transitions), 4A (five-hop certified parkour and shared CPU budget), 4B (bounded intercept with stop/reversal revalidation) and 4C (multiple failed-edge memory with live terrain revision recovery)** are implemented in the preserved dirty Windows repository. `CrossedTraversalGoal` remains the sole MOVE owner, and Minecraft collision/gravity stays authoritative. The stable final `build/phase34-validation-final.log` reports **328/328 required real Minecraft GameTests**, **558/558 JUnit across 50 suites** (no failures/errors/skips), and **BUILD SUCCESSFUL in 4m 7s**. Universal Modder exit 0 (132 files, zero failures, one subtree README warning), REA static artifact inventory exit 0 (`ev_1bac02a3caaacd551ddc841b72caa429ead8c6fa80d70a4a732800f9dbb39ff3`), and `git diff --check` exit 0. Neither static artifact inspection nor these fixed-fixture GameTests establishes perfect behavior in all user worlds.

**FINAL_RELEASE_VERIFIED:** Built **842,773-byte** remapped JAR and installed Prism `crossed/minecraft/mods/crossed-nomad-0.1.0.jar` match SHA-256 **`EDF200D08A04DA1DE8DCB4C24DEE7847938B401A04ACC94C594DAA411E0F20A1`**, exactly **one active Crossed JAR**. Phase 3B backup is present, hash-verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-124121433-crossed-nomad-0.1.0.jar`: 831,450 bytes, SHA-256 **`550D54F0633EE7425B1DAB4FDF7EB8402E90C82A35745A910307A7FC8356B5F0`**. At resume the correct new JAR and rollback already existed, so no redundant overwrite was performed. No worlds, unrelated mods, other instances, existing backups, git history or dirty/untracked sources were changed. Full release notes and actual fixture limitations: `docs/NAVIGATION_V3_PHASE3C_PHASE4_RELEASE.md`. **Next: user playtests the installed release; Phase 5 is not started.** All older statements below that 3C or Phase 4 were unauthorized or that 3B is the current release are historical and superseded by this entry.

## 2026-10-11 — User-updated research workflow: maximum quality, no token budget, proactive reverse engineering

The user explicitly changed prior token-efficiency advice: **"change that to not caring about tokens at ALL"**, then affirmed they want **decompilation and reverse engineering** for strong results and requested these preferences be saved in the information Markdown files. For subsequent Crossed sessions, **never sacrifice analysis, agent depth, targeted decompilation, independent review, testing or completeness to save tokens**. For significant Minecraft physics/movement/AI work, inspect the real mapped/decompiled Minecraft 1.21.1 methods and relevant compiled mod behavior using the appropriate available tools (Universal Modder, REA, `javap`, Vineflower, Ghidra) and validate observed behavior with physical GameTests/real gameplay. State precisely what tools truly did: REA ZIP inventory alone is not physics reverse engineering. Full stable policy is now in `docs/AI_WORKFLOW.md`, `docs/AGENT_SKILLS.md`, `AGENTS.md`, `CLAUDE.md` and the repository's project skill. This is **documentation-only**, not authorization to begin Phase 3C or redeploy code. Preserve previous 3B deployment receipt below.

## 2026-10-11 11:57 ET — Navigation V3 Phase 3B Precision Takeoff and Momentum DEPLOYED; STOP FOR PLAYTEST

After confirmed Phase 3A deployment, user explicitly said **"Yes continue phase 3"**. Under the previously agreed incremental 5-phase/14-sub-phase workflow, this authorized **3B only**, not 3C. Read mapped Minecraft Java 1.21.1 jump/MoveControl physics and the installed Universal Modder workflow before changing behavior. Existing `CrossedMotionModel.selectTakeoff` already preserved vanilla horizontal momentum only when its exact collision-aware prediction could land, otherwise falling back to the proven assisted seed without a double sprint impulse. Found one real remaining takeoff mismatch: normal jumps gated a >90-degree body heading error but sprint jumps could snap instantly to their ideal yaw through direct `setYaw`. Phase 3B now gates both on vanilla one-tick heading reach and removes that direct sprint yaw snap; grounded alignment uses vanilla `MoveControl`. No new MOVE owner, air-control/3C rewrite, physics bypass, or changed route/fall safety. Added required 4x2 sprint-gap / 180-degree disturbed-heading GameTest, and corrected sprint fidelity oracle to simulate the **actual momentum-or-assisted selection** from pre-takeoff live velocity without loosening collision/touchdown tolerances.

Final `build/phase3b-validation-final.log`: **324/324 Minecraft GameTests**, **545/545 JUnit in 47 suites** (0 failed, errors, skipped), **BUILD SUCCESSFUL in 3m 31s**, `git diff --check` 0. UM `publish check src/main`: 129 files/0 failures/1 isolated subtree README warning. REA artifact ZIP integrity evidence `ev_f5a5d826ccf9c20d91090a62de37801fef38152a0bf2f582a42496fb420bbdea`, not a physics benchmark.

**DEPLOYMENT_VERIFIED:** remapped candidate/installed Prism `crossed/minecraft/mods/crossed-nomad-0.1.0.jar` **831,450 bytes**, SHA-256 **`550D54F0633EE7425B1DAB4FDF7EB8402E90C82A35745A910307A7FC8356B5F0`**, exactly one active JAR. Previous known-good 3A `A4EC1F09AB8B97EFC33D249893408604FBDDC249F2D0C16213754F5AC3B1D810` hash-backed-up at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-115746578-crossed-nomad-0.1.0.jar`. No worlds, unrelated dirty source/untracked files, older backups, or git history touched. See `docs/NAVIGATION_V3_PHASE3B_PRECISION_TAKEOFF.md` for exact implementation/tests/limitations. **Next: user playtests 3B sprint off-angle, 4x2 canopy gap, low ceiling and normal/slab fallback. Do not begin Phase 3C before fresh feedback or authorization.** Historical 3A statement below that 3B was unauthorized is superseded by this entry.

## 2026-10-11 02:06 ET — Navigation V3 Phase 3A Custom Ground Locomotion DEPLOYED; STOP FOR PLAYTEST

The user authorized **Phase 3A only**, explicitly asking to continue the working tree after a Chat On Steroids restart/update to 2.1.33.2, rather than restart development or start another duplicate GameTest. Phases 1/2 route and sprint-certificate fixes remain. New `CrossedGroundPace` + `CrossedGroundMoveControl` provide Named-Crew-only ground acceleration, corner braking and bounded turn steps when `CrossedTraversalGoal` owns a valid grounded pursuit path. Vanilla physics/collision and existing parkour, climbing, construction, water and non-Named controllers remain authoritative. Fixed both short-straight-waypoint braking (stone/leaf chase pace) and interference on repeating slab runways via broad level-ground certification with conservative fallback.

The inherited `build/phase3a-validation-3.log` ended at 01:33 without a GameTest completion marker; its interactive process did **not** survive compaction/restart. The later existing `build/phase3a-validation-resume.log` **did finish successfully**: **323/323 Minecraft GameTests**, **545/545 JUnit in 47 suites**, zero failures/errors/skips, `git diff --check` 0, `BUILD SUCCESSFUL in 4m 27s` at 01:41 ET. Universal Modder publication check: 129 files, zero failures, one subtree README warning; REA artifact integrity evidence `ev_ae0f01b533457deaf3f82f2d9a56097bf9b4dda869728677653e8b0566fcc821`.

**DEPLOYMENT_VERIFIED:** new remapped JAR `build/libs/crossed-nomad-0.1.0.jar` 831,529 bytes, SHA-256 **`A4EC1F09AB8B97EFC33D249893408604FBDDC249F2D0C16213754F5AC3B1D810`** copied into the **existing** Prism `crossed/minecraft/mods/crossed-nomad-0.1.0.jar`. Guarded backup of previous installed hash **`5886F885D9C99D6462C9FA65536FC7E8E730F8F3A736F24294567C64868541CE`** verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-020621880-crossed-nomad-0.1.0.jar`. Post-copy installed SHA matched candidate, one active Crossed JAR, no running Minecraft. Older backups, dirty/untracked source, git history, and all worlds untouched; no commit/stash/reset/push. Full details in `docs/NAVIGATION_V3_PHASE3A_GROUND_LOCOMOTION.md`.

**Next: USER PLAYTEST** broad flat sprint, building corner/reversal, wide supported canopy, and slab/gap-jump legacy regression. Observe perceived pace and unnatural movement, gather terrain debug if needed. This is not yet empirical proof of feeling faster in a real playthrough. **Do not start 3B or 3C until user feedback/new authorization.** Historical statements below describing Phase 3A as unauthorised are superseded by this entry.

## 2026-10-11 00:00 ET — Phase 1/2 Universal Modder + REA pursuit audit; sprint-certification and search-probe optimization DEPLOYED

The user reported that Named still felt **"ehh and slow"** and expressly requested a maximum practical **REA + Universal Modder** review of Navigation V3 **Phases 1 and 2**, then clarified that Phases 1/2 might not be intended as the major physical parkour movement upgrade. Correct scope: keep existing Phase 1/2 safety and single MOVE ownership; fix proven bugs and do NOT implement unapproved Phase 3 controller or Phase 4 interception. Full audit with exact findings, commands, REA evidence ID, remaining limitations and false-positive UM Xbox-launcher scan is in `docs/NAVIGATION_V3_PHASE12_REA_UM_AUDIT.md`.

**Confirmed source/JVM-bytecode bug:** `CrossedRouteWorldView.neighbors` advertised two-cell `SPRINT` graph edges, but `stillValid` sent them to `safeWalkEdge`, which deliberately rejects motion over one cell, so an A* route containing those sprint edges could be rejected at first physical execution. Fixed with two consecutive one-cell safe loaded/collision-checked segments in `safeSprintEdge`; cached repeated body-collision and jump physics requests **within a single temporary world view only**, with fresh live checks on execution and changed terrain; suppressed sprint hops lacking certified run-up metadata. No teleport, unsafe shortcut, artificial speed, or physics changes. Phase 2's stationary-target preference, 26-tick moving-target stability window, capped local A*, and Phase 3/4 limitations remain.

**Review tools actually used:** `um` 0.2.0 knowledge search, scan, `publish check src/main --game 'Minecraft Java 1.21.1 Fabric'` (127 source files, zero failures, one subtree README warning); REA 6.3.0 `inspect-artifact` on prior installed and new built Prism JARs (old Evidence `ev_03f4201c3eb6b0d6429b50312c188403d89db1f549d271fe5796e4668dbc6165`, candidate Evidence `ev_f08e435acf8c2bb4ad284091073abb43cdf784888dd8ba43f22ec6e6b4348150`), and Java `javap -c -p` from prior deployed JAR. REA inventories authentic ZIP members but does not independently decompile or benchmark the Minecraft Java motion engine. Latest user Prism log did not contain tagged route-choice data, so real-user perceived-speed improvement is **not yet measured**.

**Full validation:** New required `v3_sprint_edge_execution_certificate` GameTest checks two-cell sprint selection remains physically executable, repeated search probes use the same-world-snapshot cache, and a new obstacle immediately invalidates that edge in a fresh view. A first RED fixture was too small and failed at fixture setup; fixed the fixture to `large_empty` with fully supported loaded runway. `gradlew.bat build runGameTest --no-daemon --console=plain --max-workers=2` final **BUILD SUCCESSFUL**, **322/322 required Minecraft GameTests**, **542/542 JUnit in 46 suites, zero fails/skips**. `git diff --check` exit 0. No existing safety assertion was weakened; source tree's unrelated dirty files and malformed untracked path were preserved.

**DEPLOYMENT_VERIFIED:** New remapped `build/libs/crossed-nomad-0.1.0.jar` **826,041 bytes**, SHA-256 **`5886F885D9C99D6462C9FA65536FC7E8E730F8F3A736F24294567C64868541CE`**. Prior Phase 2 SHA `7DF019AD6AC9F29768313F58D34CB2ECD8FEEF1AB04798B281ED28A973F70935` backed up and independently SHA-verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-000021271-crossed-nomad-0.1.0.jar`. Guarded deployment refused unknown running Java/Minecraft, verified exact original and candidate hashes and one active mod JAR, copied and verified installed SHA **equals the built artifact**, singleton active JAR count **1**. No world/save folder touched. No commit, push, stash, reset, source cleanup or additional phases.

**User playtest next:** Launch existing Prism `crossed` instance, run safe straight full-ground chase and mixed parkour pursuit. Look for fewer unnecessary stops/recalculations on supported corridors; advanced fluid parkour, launch momentum and airborne control still belong to Phase 3. Ask for real in-game route logs with `crossed_nomad.terrain_debug` before making stronger speed claims. The unrelated preexisting intermittent sealed-funnel fixture succeeded in the final run. Await user's feedback/authorization before further phase work.

## 2026-10-10 23:35 Navigation V3 Phase 2A/2B/2C: Custom Multimodal A* DEPLOYED (awaiting gameplay feedback)

The user explicitly said **"just work on all of phase 2 for now"**, authorizing all of **2A Ground A***, **2B integrated JUMP/SPRINT_JUMP**, and **2C integrated CLIMB/TOP_OUT**, superseding the Phase 1C hold. No Phase 3 work is authorized. Phase 2 was implemented as one tested release into the existing Prism `crossed` instance. It is **not** the Phase 3 fully custom physics/movement controller, nor the Phase 4 moving-player interception model.

New pure `entity/ai/CrossedRoutePlanner.java` defines bounded typed `WALK`, `SPRINT`, `TURN`, `JUMP`, `SPRINT_JUMP`, `CLIMB`, `TOP_OUT` actions with positive finite estimated tick costs, deterministic A* parent reconstruction, exact `COMPLETE`, and separate `PARTIAL`/`DEFERRED` (never equate budget denial to global unreachable). `CrossedRouteWorldView.java` supplies collision/loaded-chunk-aware supported ground corridors, diagonals with corner guards, straight-line supported sprint edges only when the full remaining corridor is proven clear, physically simulated JUMP candidates via the existing `CrossedMotionModel` and `AutonomousParkourPlanner`, tagged-climb `CrossedMovementKit.findClimb`, one-search geometry caching and live edge rechecks. Current search is a **bounded synchronous local search**, not yet a persistent cross-tick incremental A* frontier (larger cache/reuse/resumption remains Phase 5A). Bounds are 20 horizontal blocks, 9 vertical blocks, 200 expanded stands, 2,400 checked edges and 96 physical jump probes per world-backed view, subject also to global planner admission. `CLIMB` includes the safe `TOP_OUT` as a single atomic existing MovementKit action; no midair artificial top-out node. Extended sprint jumps remain safely delegated to the already validated legacy sprint replay when it can provide a physically proved complete run-up; mixed V3 plans may contain typed sprint jump edges only where existing physical execution validates them. Do not infer every theoretical mode is executable on arbitrary geometry.

`CrossedTraversalGoal` remains the **sole MOVE owner**. It may commit only a `COMPLETE` new route for `NAMED_CREW` pursuing a valid live player, after target/stand/cost checks, and performs physical edge execution using existing `MoveControl`, `commitAutonomousHop` and `startCertifiedCustomClimb`. Movement is governed by real Minecraft gravity, collision, live terrain checks, abort/replan on changed world/target and a bounded route age. A complete safe vanilla route remains a legitimate candidate: a custom route must save at least approximately 2% for ground-only movement, strictly more than 15% when including jumps, or more than 20% when including climbs; for moving targets with an already usable complete safe walk, the route change waits for a 26-tick stable target observation. Existing validated jumping, walking commitment, climbing, necessary construction and breaking remain. A deferred V3 probe **never suppresses independent proven terrain-action evidence**.

New pure `CrossedRoutePlannerTest` covers the 2A fastest ground route, 2B mixed walk plus two jumps, 2C walk+jump+climb+continuation, resource deferrals and invalid costs. Three new required in-world GameTest batches are `navigation_v3_phase_2a_ground_corners`, `navigation_v3_phase_2b_connected_jumps`, and `navigation_v3_phase_2c_jump_climb_continuation`; the latter two require a genuinely committed complete new mixed action route and real, safe physical landings/top-out, not accidental vanilla success. The 2A test asserts bounded custom ground A* was **evaluated** and the actor physically completes two real corners; it correctly permits a faster already-safe vanilla walk to remain executor. Prior blocked-jump negative fixture was sealed across all physical lateral takeoff lanes, as the new graph correctly discovered an otherwise unblocked side hop; prior moving-canopy fixture now permits skipping one intermediate crown **only with a certified complete mixed multi-jump route**, still requiring multiple real grounded crown landings, unchanged terrain and no teleport. These strengthen the actual behavior invariant rather than requiring old vanilla-only route selection.

**Validation:** Full `gradlew.bat build runGameTest --no-daemon --console=plain --max-workers=2` passed **321/321 GameTests**, **542/542 JUnit tests in 46 suites, zero failures/skips**, `git diff --check` exit 0. The successful final run is in `build/phase2-validation-6.log`, `BUILD SUCCESSFUL in 4m 5s`. Prior RED runs caught premature controller switches, unsafe/inexact V3 sprint-run-up takeover, insufficient initial blocked-arc fixture scope, and an overly permissive route-cost comparison; all relevant regressions were corrected. One preceding run with all three Phase 2 tests passing saw one **intermittent** unrelated `Phase5TargetingGameTests.naturallyAcquiredSurvivalPlayerStartsExactBreakAfterOakFunnelIsSealed` failure (`probe=USABLE` after sealing); the final run passed it without weakening that required test. Observe if it reappears; do not call it conclusively resolved.

**DEPLOYMENT_VERIFIED:** remapped `build/libs/crossed-nomad-0.1.0.jar`, **824,362 bytes**, SHA-256 **`7DF019AD6AC9F29768313F58D34CB2ECD8FEEF1AB04798B281ED28A973F70935`**. Previous active Phase 1C hash `B543A37C68BFE12E1D036CF2499F114D7F68C2B7A965E61608E7C6540D15CF43` backed up and independently verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261010-233530888-crossed-nomad-0.1.0.jar`. Guarded deployment confirmed candidate/old hashes, exactly one expected active JAR and no non-helper Java/Minecraft process, then verified installed SHA matched source and **ACTIVE_COUNT=1**. Existing dirty/tracked/untracked work, backups, malformed untracked directory, worlds and git history remain untouched. No commit, push, reset, stash or cleanup performed.

**Gameplay playtest next:** Named Crew chasing on (1) a small maze/hillside with safe walk corners; (2) two physical jumps with supported run-ups; (3) a gap, tagged oak climb and elevated canopy walk; (4) a genuinely blocked climb and a safely available natural bypass; (5) an unjumpable gap where permitted construction must still occur. Tag Named with `crossed_nomad.terrain_debug` to see `[CrossedRouteV3Debug] choice=CUSTOM_ASTAR actions=[...] eta=... expanded=... checks=...`; share log and actual first bad transition if something fails. **Do not start Phase 3A until explicit user authorization.**

## 2026-10-10 22:34 Navigation V3 Phase 1C: Obstacle and Construction Decisions DEPLOYED (awaiting user playtest)

The user explicitly requested **"Time for 1C"**, superseding the earlier Phase 1B hold. This is one bounded playable Navigation Foundation decision slice, **not** custom Crossed A* (Phase 2), custom locomotion (Phase 3), or a claim that every possible obstacle is solved. Stop before Phase 2A until the player tests this JAR or expressly directs further development.

**First wrong decision:** a certified *complete* vanilla walking path could return early even where Named stood directly beside a tagged column with a physically validated upward climb leading immediately to the elevated player's stand. Phase 1A already compared safe walking with certified local one-hop jumps; Phase 1C now lets **Named Crew pursuing a real live player** compare a complete, safe walking detour with **a complete, directly executable tagged-column CLIMB/TOP_OUT**. `CrossedObstacleRouteChoice` admits the climb only if its conservatively estimated arrival time is **strictly less than 80%** of the complete walking ETA, excluding marginal switches. The climb must be bounded within two horizontal cells, rise 2–8 blocks, have the top-out on the actual player's current stand, and pass existing world-backed `CrossedMovementKit.findClimb` safe stand, tagged column, collision/sweep and `CrossedNavigationHelper.hasBodySizedApproachFromEndpoint` checks. Traversal verifies live player identity/position and obtains a globally budgeted planner slot before starting; the **existing** single movement-kit executor takes control without another MOVE goal and rechecks geometry every active tick. Ordinary short safe walks, distant or partial climbs, unsafe top-outs, insufficient cost savings and planner denial all keep existing walking/partial route/parkour and construction/breach fallback logic. CPU-denied navigation never counts as a proven failure authorizing mutation. There is **no generalized A* multi-step combination yet**.

New `CrossedObstacleRouteChoiceTest` JUnit regressions prove a certified large time saving wins, a short/marginal walk still wins, and partial/nonfinite/unknown alternatives cannot displace complete walking. New required physical GameTest `navigation_v3_phase_1c_climb_detour` constructs a *truly connected*, body-clear long ground/ramp/roof detour and a nearby tagged log climb ending at the player; it proves an actual supported top-out with **zero** construction/breach or build-budget spend. The first in-world RED run found a faulty fixture with an **incomplete one-node** vanilla route because the ramp was outside useful search reach; the fixture was shortened/revalidated instead of loosening path/completion assertions. On the corrected final full run, `gradlew.bat build runGameTest --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL**, **318/318 GameTests**, **537/537 JUnit in 45 suites, zero failures/skips**, `git diff --check` exit 0. Existing short-gap, blocked-jump-detour, natural movement and necessary construction/breach tests remained passing.

**DEPLOYMENT_VERIFIED:** Built remapped `build/libs/crossed-nomad-0.1.0.jar`, **796,118 bytes**, SHA-256 **`B543A37C68BFE12E1D036CF2499F114D7F68C2B7A965E61608E7C6540D15CF43`**. Previous active Phase 1B SHA-256 `CEC4AD427F1A564FA7109DEF370A7F7AE3C8D43D4390CA2D3597349BC02A9C54` backed up and independently hash-verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261010-223429554-crossed-nomad-0.1.0.jar`. Guarded deployment checked there were no Minecraft/unknown Java processes (two allowed known Gradle MCP helper processes are unrelated), replaced the Prism `crossed` instance `minecraft/mods/crossed-nomad-0.1.0.jar`, verified installed SHA matches build, **exactly one active Crossed JAR**. Pre-existing dirty/untracked files, the malformed `C.../` path, source history and game worlds untouched. No commit/push/cleanup performed.

**Playtest next:** (1) elevated player directly above an adjacent climbable log/trunk with a long but actually reachable staircase/walkaround: Named should take the physical climb; (2) ordinary short stair/walk route beside a tagged column: prefer walking if genuinely quicker; (3) a blocked column or obstructed top-out with a safe walking bypass: do not climb/modify terrain; (4) an unjumpable, unclimbable gap: existing budgeted bridge/build remains possible; (5) verify Phase 1A's short gap jump and Phase 1B's zigzag consistency. Tag a Named with `crossed_nomad.terrain_debug` for `[CrossedRouteV3Debug] choice=CLIMB` and existing movement/terrain debug. Wait for user acceptance before Phase 2A.

## 2026-10-10 22:02 Navigation V3 Phase 1B: Stable Route Commitment DEPLOYED (awaiting user playtest)

The user explicitly requested **"Start 1B"** after learning what Phase 1A/1B do; this overrides the earlier Phase 1A handoff's pause before 1B. The 5-phase/14-sub-phase V3 plan remains unchanged. **Stop before Phase 1C** until the user has tested this release or explicitly directs further development.

Phase 1A already gave Named Crew a certified faster single-hop jump alternative to safe complete walking. Phase 1B now makes **eligible, owned, complete safe ground-pursuit routes** more stable during small same-player zigzags: `CrossedPursuitWalkCommitment` freezes the selected path endpoint, player identity, starting ray, and initial observed course, and evaluates target drift without world mutations. `CrossedTraversalGoal` retains the walking probe cadence instead of instantly invalidating a still-usable path on every one-block player sidestep. Retention is limited to 40 ticks per validated commitment, 2 horizontal blocks from the committed endpoint and 1 block of elevation; a changed player/token/dimension, speed, sharp heading reversal, elapsed commitment, stale/incomplete path, unusable live endpoint, goal/terrain-action takeover or unsafe geometry returns to normal fresh pathfinding. At admitted probes a still-complete safe path renews its commitment. Existing `ParkourRouteCommitment` handles multi-hop commitment, reversible run-up changes and target/course turns; active physical jumps remain atomic and use the original live physics/collision/landing checks. **There is no general V3 custom A* graph or new motion controller yet**; those remain Phase 2/3. Phase 1A's certified shortcut cost threshold is unchanged.

Test-first evidence: added four JUnit cases in `CrossedPursuitWalkCommitmentTest` covering harmless sidesteps, changed target/large deviation/age, hard reversal, and clearing. The focused RED build initially failed because the new owner did not exist, and the focused GREEN build passed. New required physical GameTest `navigation_v3_phase_1b_walk_commitment` (`namedPhase1BKeepsSafeGroundPathThroughSmallPlayerZigzags`) checks repeated player sidesteps preserve a low fresh-probe count, forward physical pursuit and zero gratuitous parkour or terrain modifications. Full `gradlew.bat build runGameTest --no-daemon --console=plain --max-workers=2`: **BUILD SUCCESSFUL**, **317/317 GameTests**, **534/534 JUnit tests in 44 suites, 0 failed/skipped**; `git diff --check` exit 0.

Deployment: the active Phase 1A Prism JAR SHA-256 `8ADE4CF731DFD0AF5F9652FDFAF19EDC0C9FDABB7214C0745AD61B6571DC8E00` was backed up and hash-verified to `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261010-220239141-crossed-nomad-0.1.0.jar`. Installed the new **794,579 byte** remapped `build/libs/crossed-nomad-0.1.0.jar` in the same Prism `crossed` instance; source and installed SHA-256 both **`CEC4AD427F1A564FA7109DEF370A7F7AE3C8D43D4390CA2D3597349BC02A9C54`**, exactly **one** active Crossed JAR, deployment reported `DEPLOYMENT_VERIFIED`. A first guard detected two Java processes and aborted without copying; those were conclusively identified as `dev.rnett.gradle.mcp.Application` helper processes, not Minecraft; the second guard excluded only those known helpers and checked for other Java/game processes before copying. All preexisting dirty/untracked source, including malformed `C.../` directory, preserved. No commits, pushes, resets, stashes or cleanup.

User playtest: chase on flat ground with **mild side-to-side zigzags**, then an **S-curve and sharp reversal**, then along **two connected tree crowns/platforms**; check that Named does not freeze/restart a valid run-up, but changes direction appropriately for genuine cutbacks. Recheck Phase 1A's short-gap jump and blocked-jump detour. Full live Prism gameplay acceptance has **not** yet been received. Logs with `crossed_nomad.terrain_debug` can show `[GroundPursuitDebug]`, `[AutonomousParkourDebug]`, and `[ParkourReplayDebug]`; record player/mob positions and first wrong transition for any regressions. Do not start Phase 1C without new user feedback/direction.

## 2026-10-10 21:32 Navigation V3 Phase 1A: Smarter Shortcuts DEPLOYED (awaiting user playtest)

The user-approved Navigation V3 roadmap is **5 phases / 14 independently playable sub-phases**; see `CROSSED_NAVIGATION_V3_NEW_CHAT_HANDOFF.md` for the full specification. **Phase 1A only is implemented and deployed; do not start Phase 1B until the user playtests and reports results.** The older V3 handoff's statement that gameplay implementation has not begun is superseded by this verified entry.

The first wrong route-choice owner was the `CrossedTraversalGoal` short circuit on a complete, safe vanilla path: Named never compared a physically feasible, faster jump with the long walking detour. For `NAMED_CREW` pursuing a real player, Phase 1A now also evaluates a **complete, directly executable one-hop parkour shortcut** within six blocks of the player. It keeps the original safe, complete walking path as a candidate. `CrossedPursuitRouteChoice` only selects the certified jump when predicted total travel time saves more than 15% versus the complete walk. It rejects partial, nonfinite or unsafe candidates. Route probing is read-only and globally budgeted, with shared world-backed stand, run-up and jump simulation; live target/geometry revalidation happens at the existing physical `commitAutonomousHop` execution boundary. Other archetypes/objectives and terrain construction/breach behavior remain on existing paths. Phase 1B still owns longer route retention and smarter moving-target replanning; Phase 2 owns mixed route graphs, so do not promise those yet.

Two new required GameTests in `CrossedTraversalGameTests` verify (1) a real two-cell gap with a long complete walkaround leads to a physical Named jump and landing without terrain modification, and (2) a jump blocked by a ceiling keeps the safe detour without jumps or construction. Unit tests cover certified-vs-partial route selection, time threshold and no selection on unknown candidates. The full build also exposed an existing RED `AutonomousParkourPlannerTest` showing sprint continuation incorrectly rejecting a direct one-hop landing onto the player's elevated tree when the ordinary route descended; the planner now admits one-hop sprint only when the landing is within 1.5 blocks of the target (or the existing 2+ hop elevated continuation rule applies). Focused **55/55** planner JUnit tests then passed.

Validation: `gradlew.bat build runGameTest --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** with **316/316 GameTests and 530/530 JUnit tests**; `git diff --check` clean. The resulting remapped JAR `build/libs/crossed-nomad-0.1.0.jar` SHA-256 is `8ADE4CF731DFD0AF5F9652FDFAF19EDC0C9FDABB7214C0745AD61B6571DC8E00`. The previous installed JAR SHA-256 `185C76D337B8A331A46835C46054A1658A8D39AA0F15C55796766A97F1CC826A` was backed up and hash-verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261010-213232996-crossed-nomad-0.1.0.jar`. New remapped JAR installed in Prism `instances/crossed/minecraft/mods/crossed-nomad-0.1.0.jar`, installed SHA matched new build and **exactly one active Crossed JAR** verified. The dirty/untracked preexisting source was preserved; no cleanup or commit performed.

Playtest before 1B: stand on the landing across a **short gap with a long walkaround**, allow Named Crew to chase without attacking/knocking it, and watch for genuine jump/run-up/touchdown; compare with a safe straight path and an obstructed jump with a safe bypass. For debug logs tag the nearest Named with `crossed_nomad.terrain_debug` and inspect `[CrossedRouteV3Debug]` choice, walkTicks, parkourTicks and proof. This initial slice requires a certified one-hop landing on the current player block, so longer mixed paths and switching hysteresis are still out of scope. Wait for user feedback before opening Phase 1B.

## Read this first

This is the durable handoff for continuing the Crossed Nomad Minecraft Fabric 1.21.1 project.

Immediate focus: Named Crew Crossed pursuit traversal, especially parkour during tree/canopy chases.

Do not redesign the whole navigation stack on arrival. Read this file, inspect the current working tree and diff, preserve the current traversal invariants, then continue from actual evidence.

## User intent

The user wants Crossed to actively pursue a player through difficult terrain instead of repeatedly giving up, falling to the floor, and building back up.

The original parkour system recorded player jumps and physically replayed them. It proved that real non-teleport parkour works, but the user correctly identified that exact replay alone is not enough for real tree chases.

The desired tree chase is:

- player runs and jumps across tree canopies
- Named Crossed follows behind
- Crossed should stay elevated when a safe canopy continuation exists
- Crossed should make its own reasonable parkour decisions even when the exact player jump was not recorded
- Crossed should not routinely drop to ground level and pillar/build back up if a viable canopy route exists

The user explicitly chose the autonomous/thinking parkour direction rather than relying only on copied player motion.

## Repository and environment

Repository:
%USERPROFILE%\Documents\crossed mod

GitHub:
BrodXI/crossedmodminecraft

Branch:
feature/parkour-pursuit

Latest committed source-bearing commit:
c8d4c2fbd7d7ba5a9bceada8904b11e79197c5ba

Short source commit:
c8d4c2f

Commit message:
Add predictive parkour pursuit routing

The predictive parkour source and tests up to c8d4c2f are committed and pushed to origin/feature/parkour-pursuit. Current branch HEAD is 6b20218 (Expand deploy-ready change reporting); the newer 2026-09-29/30 gameplay changes described below remain validated/deployed but uncommitted.

IMPORTANT (2026-09-28 evening): the pursuit route milestone described in "Pursuit route milestone" below is implemented, validated and deployed to Prism, but its source is still UNCOMMITTED in the local working tree on top of `95bcdd4` (`Add Opus parkour architecture brief`). Commit it before any branch switch or cleanup.

### 2026-10-08 18:17 Universal Modder canopy-pace + far-coordinate run-up repair

User reported that Named Crew were still slow and felt worse after the 17:17 construction recovery update, and was unavailable to record manual debug footage. Inspected the latest Prism log (17:57:45), which contained no tagged movement debug events; verified the currently installed JAR rather than inferring a live cause. Used the installed **Universal Modder 0.2.0** CLI (`um kb search Minecraft`, `um scan Minecraft`, `um win ps`, `um backup`, `um publish`) and the `/skills/mod-any-game/SKILL.md` recon/real-game acceptance workflow. Minecraft is Fabric 1.21.1 through the existing dedicated Prism instance, not the unrelated Xbox launcher detected by generic UM scanning.

First reproducible slowdown: `Crossed.canUseOpenGroundSprintPace()` refused the faster player-sprint-matching movement multiplier on **all** leaves/logs, even when every adjacent support footprint was loaded, safe and wide. Added required `broad_canopy_sprint_pace` GameTest with wide leaf crown and narrow ledge safety negative control: original code failed with `FIRST WRONG TRANSITION: a broad, fully supported leaf crown unnecessarily disables fast pursuit`; now pass. Removed only the block-material exclusion, preserving existing constricted-passage, adjacent support/edge, active terrain-work and sprinting-target gates. Added required `broad_canopy_live_chase_pace` GameTest moving an invulnerable Survival mock player at 0.28 blocks/tick over broad, fully supported leaf terrain; actual Named horizontal displacement over ticks 10-50 must be >=0.26 blocks/tick and the player gap must not grow. This GameTest passed.

Second reproducible parkour bug: the preexisting `parkour_descending_runup_straddle` required GameTest failed at a far world coordinate when a mathematically flush side top slab was treated as a body obstruction after local support-sweep event boundaries differed by floating-point rounding. Preserve precise Minkowski footprint and safe support proofs, but add a bounded world-coordinate-derived ULP tolerance **only when matching parametric support interval endpoints**, rather than applying a permissive fixed gap or relaxing obstacle height. Focused JUnit negative controls confirm that a real obstacle above floor and a real unsupported gap still block. Both formerly failing in-world tests passed afterward.

Validation: initial RED `runGameTest` had 2 failures (new `broad_canopy_sprint_pace` and previously intermittent `parkour_descending_runup_straddle`). Focused `CrossedTraversalGoalTest` JUnit suite passed after repair. First full `build` passed **313/313 required GameTests**. Added a stronger *physical chase* test, then final `build --no-daemon --console=plain --max-workers=2` passed **314/314 required GameTests** and JUnit. `git diff --check` clean. UM `publish check src/main --game "Minecraft Java 1.21.1 Fabric"` scanned 122 files, 0 failures, 1 scope-local README warning. UM backed up the player's one-world `saves` folder to `%USERPROFILE%\.universal-modder\backups\crossed-prism-saves-20261008-pre-um-chase\20261008-181002.zip` (43 files, ~35.4 MB); `um backup diff` returned no additions, removals or changes.

Installed remapped `build/libs/crossed-nomad-0.1.0.jar`, **786,295 bytes**, SHA-256 `185C76D337B8A331A46835C46054A1658A8D39AA0F15C55796766A97F1CC826A`, verified identical post-copy in `PrismLauncher/instances/crossed/minecraft/mods` with exactly **one** active Crossed JAR. Prior deployed SHA-256 `D29C524F715B63F9F441B9D9B2E310BA090F7461FE32552C7AB1319F601D1177` backed up at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261008-181721871-crossed-nomad-0.1.0.jar` with hash verified. All unrelated dirty source and the malformed untracked directory left untouched. This change improves *safe wide-crown running pace* and the run-up geometry false-negative; it does not solve every canopy fall, poor route or construction decision.

### 2026-10-08 17:17 recent-player SEARCH construction recovery deployment

Prism `latest.log` from 2026-10-08 16:56 captured Named Crew id 2044 beginning four construction actions during `PURSUIT`, then switching to `SEARCH` after losing its direct target. By tick 2211 it was stalled at `(19, 76, -49)` under its last-known player position `(19, 82, -47)` with repeated `FAILED` probes, `escalation=true`, and `action=null`. The original `CrossedTraversalGoal.allowsConstruction` did not authorize construction for `SEARCH`, so the existing exact terrain/pillar planner could not assist this recent pursuit recovery.

The new bounded exception permits construction during `SEARCH` **only for Named Crew** when the search position matches locally recorded, directly observed player evidence from the past 240 ticks and the search is still active. Copied/unbound/expired evidence, ordinary search coordinates, and other Crossed archetypes remain ineligible. It uses the existing `CrossedTerrainPlanner` exact construction and normal build budgets/world-policy protections; it does not authorize breaching or remove natural-path/parkour precedence. This fixes the post-target-loss construction dead zone, but does not claim to resolve earlier canopy drop/jump route quality.

Focused RED JUnit contract originally failed compilation before the new helper was introduced, then the complete `CrossedTraversalGoalTest` suite passed. New required in-world `recent_player_search_construction` regression proved a real bridge placement and exact budget debit during directly observed player SEARCH across an unjumpable gap. Final `build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL**, all **312/312 required GameTests passed**, JUnit `:test` passed, and `git diff --check` clean.

Deployment: remapped `build/libs/crossed-nomad-0.1.0.jar`, **786,270 bytes**, SHA-256 `D29C524F715B63F9F441B9D9B2E310BA090F7461FE32552C7AB1319F601D1177`. Previous Prism active SHA-256 `73391750B8459052739968665162630699E95807A3B438D561934413874B8426` backed up with matching hash at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261008-171706576-crossed-nomad-0.1.0.jar`. Installed JAR SHA-256 matches the build, exactly one active Crossed JAR remains; existing unrelated dirty work preserved.

### 2026-10-07 00:43 Universal Modder P4 climb + gap-fidelity deployment

Continued from the deployed P3 sprint-parkour baseline and used the installed Universal Modder reverse-engineering workflow against the local mapped Minecraft 1.21.1 implementation instead of inventing movement constants. This pass added/hardened a new physical custom-climb slice and improved jumping across gaps by closing a simulator/live steering mismatch:

- `CrossedMovementKit` provides a bounded Named-only physical climb/top-out mode driven by `CrossedTraversalGoal`; it does not add another Goal/MOVE owner and never teleports or snaps the mob
- climb discovery requires an adjacent `crossed_nomad:crossed_climbable` column, loaded/revalidated geometry, a collision-clear side corridor, and a proven safe top stand; the deployed default tag contains `#minecraft:logs`, `#minecraft:leaves`, and `minecraft:vine`
- live climb aborts on invalid geometry, fluid/vehicle/death/timeout, or damage/knockback without supplying replacement velocity, preserving external impulses; terrain work remains fallback and is preempted only when a valid reversible natural climb actually starts
- the positive pursuit regression `namedCrewClimbsTaggedTrunkBeforeBuilding` proves a tagged oak trunk beats pillar/build fallback without spending construction budget
- focused required safety GameTests prove an untagged stone wall does not become an anchor, blocked top-out headroom is rejected, a broken live anchor aborts without replacing external velocity, and damage abort preserves knockback velocity
- mapped Minecraft 1.21.1 `MoveControl.State.MOVE_TO` was verified to limit body-yaw correction to 90 degrees per tick; `CrossedMotionModel` now simulates that bounded yaw step rather than steering instantaneously toward the landing every airborne tick
- normal replay takeoff now holds the grounded footprint for additional alignment ticks when the landing is more than one vanilla yaw step away; sprint jumps retain their explicit takeoff-yaw path
- required `p4_gap_fidelity_off_angle` disturbs Named by 180 degrees at the final edge and proves takeoff waits for physically reproducible alignment before the predicted-vs-real touchdown comparison proceeds

Fresh release validation on the deployed source: JUnit **519/519** (0 failures/errors/skips), required GameTests **311/311**, Semgrep 1.178.0 on the five changed production AI files **0 findings** across 165 rules, `git diff --check` clean, and final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** with all 311 required GameTests passing again.

Deployment: remapped `build/libs/crossed-nomad-0.1.0.jar`, **783,630 bytes**, SHA-256 `850758A7B798E2B6DFC53F0F13490617E6EB7A3D6D2B465F82D45E58BC506CA9`. Replaced active P3 SHA-256 `6C176B7196215FEA001443169F3D3CB0DE433E9346165F9840D095F3C948D65B`; verified backup `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261007-004357033-crossed-nomad-0.1.0.jar` has that exact old hash. Installed hash equals the clean-build hash and exactly one active `crossed-nomad*.jar` remains. The malformed untracked `C.../` directory was not touched.

### 2026-09-30 23:42 parkour quality-pass deployment

The current dirty parkour tree received another focused quality pass and was deployed. New fixes in this pass:

- grounded autonomous run-up now replans before takeoff when the committed route no longer makes pursuit progress after the player closes inside it
- elevated route selection establishes the viable canopy pool before applying the soft recent-reverse preference, so that preference cannot erase the only elevated continuation and force a drop
- replay refreshes its grounded run-up floor before evaluating drop tolerance, allowing valid fractional-height support transitions to remain in approach instead of falsely aborting
- autonomous planner failure now emits a `NO_ROUTE` terrain-debug receipt, which made live physical-validation failures directly diagnosable
- the canopy-continuity GameTest fixture now clears the arena ceiling above the elevated route; the previous bedrock ceiling intersected the real jump arc at physics tick 3 and made the expected jump physically impossible

Focused regressions cover stale run-up progress, reverse-preference canopy preservation, fractional-height grounded run-up, and the three-hop canopy frontier. Final validation: JUnit 460/460, Semgrep production findings 0, `git diff --check` clean, all 266 required GameTests green, and final `clean build --no-daemon --console=plain --max-workers=2` exit 0. One unrelated `namedCrewRefusesTheSameDamagingFall` GameTest flaked once during the release sequence and passed unchanged on the immediate rerun and final clean build.

Deployment: built `build/libs/crossed-nomad-0.1.0.jar`, 731,537 bytes, SHA-256 `30E4DC5CDB5BB0AE21AB99F518C329133C5A129E1A56A84244B1252910811177`. Previous active SHA-256 was `8FB2F77770381BA9683414F0A6CC16659ECCC844697F4EFD4EF1432A0CCAA251`; backup is `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260930-234259771-crossed-nomad-0.1.0.jar`. Installed hash matches the build and exactly one active `crossed-nomad*.jar` is present.

### 2026-10-01 00:13 adversarial parkour quality-pass deployment

An autonomous deterministic adversarial pass continued from the 23:42 deployment instead of waiting for user gameplay. It reproduced and fixed additional first-wrong-transition failures across moving-target cutbacks, partial-height supports, deeper canopy search, and elevated-route retention:

- a grounded active run-up now replans with reason `elevation` if its active hop descends but the predicted player has risen to the current crown height or above before takeoff
- active-run-up reconsideration now uses the same normalized logical parkour stand as admission/run-up geometry, so slab/partial-height actor Y cannot hide that elevation invalidation
- `PursuitTargetPredictor` uses the minimum reliable recent window when a sustained cutback clearly opposes or cancels the ten-tick trend; a five-tick reversal can no longer disappear as zero motion while a reversible run-up continues along the old course
- replay launch/landing proximity now uses real world-backed stand surface heights rather than only discrete feet-cell Y, so valid carpet/snow-like thin supports are not falsely rejected
- those stand heights are refreshed during replay ticks after live geometry revalidation, so a still-safe support changing height while Named is approaching/airborne cannot leave replay comparing against a stale surface snapshot
- deeper beam search keeps route diversity without wasting spare beam slots on a hard two-siblings-per-first-hop ceiling; a third sibling can survive when it is the only branch that completes a four-hop route
- when pursuing a level/higher target, the fixed-width deeper beam preserves at least one all-elevated partial branch so closer lower prefixes cannot erase the only later canopy continuation before it becomes eligible
- once a bounded elevated continuation exists, final route selection now restricts the candidate route itself to landings at/above launch height, rather than merely requiring its first hop to be non-descending

Focused RED regressions were observed before the owner-level fixes for each new behavior. Final validation on the deployed source: focused neighboring parkour suites green; full JUnit **467/467** with 0 failures/errors; standalone required GameTests **266/266**; Semgrep 1.178.0 on the five changed production AI files **0 findings**; `git diff --check` clean; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m35s with all 266 required GameTests passing again.

Deployment: remapped JAR `build/libs/crossed-nomad-0.1.0.jar`, **732,991 bytes**, SHA-256 `78A801360F5FC97911931412CF731075D5F347E716A9BF7BBAF1DBA975BA4AE9`. Replaced active SHA-256 `30E4DC5CDB5BB0AE21AB99F518C329133C5A129E1A56A84244B1252910811177`; verified backup `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-001340473-crossed-nomad-0.1.0.jar` has that exact old hash. Installed hash equals the new build and exactly one active Crossed JAR remains.

One conservative planner limitation was identified but intentionally not changed in this release: `runUpClear` validates the full axis-aligned rectangle between a stand and diagonal takeoff, so an off-corridor crown hole can reject a physically plausible diagonal run-up. Replacing that with a swept-footprint corridor needs an explicit body-width safety proof; do not loosen it to a centerline-only check merely to gain routes.

### 2026-10-01 00:28 swept run-up corridor deployment

Continued autonomously from deployed SHA-256 `78A801360F5FC97911931412CF731075D5F347E716A9BF7BBAF1DBA975BA4AE9`, preserving the existing dirty tree and leaving the malformed untracked `C…/` directory untouched. The previously documented diagonal-run-up limitation is now resolved with an explicit support/body-width split rather than a centerline shortcut:

- planner run-up support uses exact 2-D voxel traversal through only the stand cells actually entered by the center path; irrelevant holes elsewhere in the old axis-aligned rectangle no longer erase a valid diagonal/sideways run-up
- planner `View.runUpClear` still receives the search-owned cached stand predicate, preserving the stand-check budget on dense crowns instead of bypassing the cache
- live run-up validation separately checks the mob's full body footprint, keeping unsupported-air policy distinct from collision clearance
- collision safety is exact rather than sample-only: each relevant collision-shape AABB is expanded horizontally by Named's half-width and the center segment is slab-tested against that Minkowski-expanded box, catching thin 1/16 shapes that can fit entirely between 0.20 pose samples
- sampled poses remain as a secondary live check, while exact collision geometry is the safety proof
- real support surface heights are tracked across the run-up and adjacent supports may differ only within the mob's actual step height; e.g. carpet-top `7.0625` -> full-block top `8.0` is no longer falsely treated as level ground, while slab `7.5` -> block `8.0` remains reachable
- execution-time APPROACH validation no longer assumes the normalized stand-cell center: it traces exact entered support cells and full-body collision from Named's actual current X/Z to `PlayerParkourReplay.takeoffEdge(link)`, closing the imperfect-landing/off-center corner-clip gap while nominal future-hop planning remains centered and bounded
- grounded player observations now feed `PursuitTargetPredictor` the same world-normalized logical parkour feet Y used by `PlayerParkourTrail`; fractional supports can no longer make a player appear one logical block too low and suppress elevated-route preservation or reversible run-up elevation replanning

New deterministic regressions cover the safe diagonal with an irrelevant bounding-box hole, a missing actually-entered stand, an irregular-crown route that depends on that diagonal run-up, adjacent body-width collision outside center cells, a 1/16 collision shape entirely between pose samples, unreachable carpet-to-block support height, and normalized fractional-support target prediction. Existing cutback/reversal, replay, imperfect landing, elevated multi-hop, and drop-vs-elevated suites remained green.

Final validation: full JUnit **473/473** with 0 failures/errors; required GameTests **266/266**; Semgrep on the three changed production AI files **0 findings**; `git diff --check` clean; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m47s with all **266/266** required GameTests passing again. One earlier intermediate GameTest invocation hit the existing timing-sensitive `sixteenExhaustedHuntersRetainOneRecoveringBridgeRoute` pacing assertion at a 579-tick gap versus its 600-tick cadence; the immediate final standalone gate and clean-build gate both passed all 266 tests, and no code in that subsystem was changed.

Deployment: remapped JAR `build/libs/crossed-nomad-0.1.0.jar`, **737,132 bytes**, SHA-256 `C9D88EE8477056066ED6D04C3CB1DC98D28AF46032A82AF5ED4DA33C09522343`. Replaced active SHA-256 `78A801360F5FC97911931412CF731075D5F347E716A9BF7BBAF1DBA975BA4AE9`; verified backup `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-002810886-crossed-nomad-0.1.0.jar` has that exact old hash. Installed hash equals the new build and exactly one active Crossed JAR remains.

Source files introduced or updated by that commit:

- .claude/skills/crossed-nomad/SKILL.md
- src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java
- src/main/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlanner.java
- src/main/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.java
- src/test/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlannerTest.java

The malformed memsearch-created `C.../` directory is still local and untracked. Do not reset, clean, checkout over, or otherwise destroy unrelated local state.

Environment:

- Minecraft 1.21.1
- Fabric Loader 0.19.3
- Fabric API 0.116.12+1.21.1
- Java 21
- Loom 1.17.11
- Carpet used for live tests: fabric-carpet-1.21-1.4.147+v240613.jar

## Core traversal invariants

Preserve these unless the user explicitly changes direction.

1. Complete safe vanilla navigation is authoritative.
If vanilla has a valid complete safe route, do not replace it with parkour/building just because a flashier alternative exists.

2. CrossedTraversalGoal remains the sole purposeful MOVE owner.
Planner/helper classes may decide what to do, but traversal applies movement.

3. No teleport parkour.
Parkour must use real Minecraft movement. Existing replay uses horizontal velocity plus real JumpControl activation.

4. Physical validation before commitment.
Recorded or synthetic links must be revalidated against the live world before execution.

5. Terrain modification is a fallback.
Natural movement, safe pathing, and parkour should beat unnecessary construction.

6. Do not speculative-tune unrelated planner constants.
For regressions, find the first wrong transition and fix the owner of that decision.

7. Do not hard-reset or discard unrelated dirty work.

8. Debug live regressions RED-first:
identify the first wrong transition, add a focused regression, make the smallest owner-level fix, then rerun broader validation.

## Existing demonstrated parkour architecture

### PlayerParkourTrail

File:
src/main/java/com/branrod/crossednomad/entity/ai/PlayerParkourTrail.java

Purpose:
Record short-lived semantic evidence of real player jumps.

Important current constants:

- LINK_TTL_TICKS = 100, about 5 seconds
- MAX_LINKS = 8
- MAX_AIRBORNE_TICKS = 30
- minimum horizontal distance = 0.75 blocks
- maximum horizontal distance = 5 blocks
- minimum jump rise = 0.20
- vertical delta = -2 through +1

It records launch feet, landing feet, launch/landing ticks, horizontal distance, and vertical delta after a real ground -> airborne -> grounded sequence.

### PlayerParkourReplay

File:
src/main/java/com/branrod/crossednomad/entity/ai/PlayerParkourReplay.java

Purpose:
Bounded state machine that physically executes one accepted parkour link while CrossedTraversalGoal keeps MOVE ownership.

Important limits:

- MAX_REPLAY_TICKS = 30
- maximum horizontal replay distance = 3.5 blocks
- launch radius = 0.85
- landing radius = 1.25
- maximum vertical error = 0.75
- vertical delta = -2 through +1
- takeoff speed = horizontal distance times 0.155, clamped to 0.20 through 0.48

Replay decisions:
NONE, TAKEOFF, STEER, COMPLETE, ABORT

Important behavior:

- no teleport
- traversal applies velocity and JumpControl
- once airborne, steering continues toward landing
- success requires becoming airborne and then physically landing near the expected landing cell

## Proven demonstrated replay

A dedicated Carpet test already proved real demonstrated replay across an unsupported gap.

Fixture:
launch platform through x=100, unsupported air at x=101 and x=102, landing platform at x=103.

Recorded link:
launch (100,100,0)
landing (103,100,0)
horizontalDistanceSq 8.270394061997047
verticalDelta 0

The Named produced a real TAKEOFF, real airborne motion, real landing, COMPLETE, constructionStarts=0, breachStarts=0, and the gap remained air.

The existing physical replay executor is therefore proven and should be reused rather than replaced.

## Known weakness of demonstrated-only parkour

Two concrete issues were already identified:

1. PlayerParkourTrail only retains links for about 5 seconds.
If Named falls behind, earlier parkour disappears before it reaches the launch.

2. Demonstrated links are filtered by whether the landing advances toward the player's current position.
That is poor for winding canopy routes because a correct tree jump may temporarily move sideways or slightly away from the target.

Do not assume merely increasing the TTL is the complete fix.

The project direction is now autonomous local parkour, while keeping demonstrated replay as useful evidence.

## Pursuit route milestone (2026-09-28, deployed, uncommitted)

Implemented from `PARKOUR_OPUS_BRIEF.md`. This supersedes the single-hop/two-hop planner description in the next section wherever they differ; that section is kept as history.

### Live evidence that drove it

Prism `latest.log` written 2026-09-28 20:18:38 (180897 bytes), from the then-deployed ED67DA56 JAR, Named id 17, uuid a43400b1-9c9e-4ca4-a601-8abc038d50f5:

- ticks 2365-2495: while the player escaped across a 5-block gap and ran east, Named oscillated on one crown for about 7 seconds, e.g. tick 2389 `347,87,24 -> 347,86,26` (backward), then `347,86,26 -> 347,87,23` (one block beside where it started); tick 2426 `350,88,21 -> 347,87,21` reversal; ended with ABORTs and a fall to y 82
- ticks 2205 and 2019: the same pattern (`350,88,44 -> 352,88,43 -> 349,88,43`; `362,88,29 -> 361,89,27 -> 362,88,30`)
- ticks 1561 and 1598: the identical hop `357,81,19 -> 359,80,17` twice, with vanilla walking Named back between them, under a player about 5 blocks higher

First wrong transition (reproduced exactly by JUnit against the old planner): route progress was compared in squared distance with a threshold of 1.0, so two-hop routes that return beside the launch, or a drop gaining half a block, counted as progress. Every such hop also reset escalation evidence, delaying the legitimate fallback.

Other evidence: with a moving player the traversal takes a fresh probe almost every tick, and the old planner ran a full search on each; the old planner validated a jump corridor for every candidate before truncation (640 corridor checks in a dense deterministic fixture).

### Architecture now in source

`player motion -> predicted target -> bounded route search -> route commitment -> run-up + physical jump -> land -> retained hop or replan`

- `PursuitTargetPredictor` (new): 16-sample player history, 10-tick velocity window, intercept horizon = gap / 0.25 blocks per tick capped at 15 ticks, lead capped at 4 blocks, last grounded height, teleport reset. Only parkour route scoring uses it; vanilla probes and arrival use the live target.
- `AutonomousParkourPlanner` (rewritten): beam search up to 4 hops. A hop is an optional straight run-up (same level, every cell of the spanned rectangle a safe stand, radius 3) to a crown edge, then one jump (existing geometry: 1.5-3.5 horizontal, -2..+1 vertical, first step must cross a gap). Value = real 3D distance gain toward the predicted target, minus 0.5 per extra hop, minus up to 1.0 for heading reversal between hops, plus 0.5 per hop landing on/beside a stand from the player's recorded trail (max 2). Eligible routes need value >= 1.0 real block. Landing beside any stand walkable from a node already on the route is a loop and is never generated. The elevated-continuation rule and the soft discouraged-first-hop fallback are preserved. Budgets per plan: at most 144 corridor validations and 2048 memoized safe-stand probes; 24 first-hop checks, 8 expanded first hops, beam 6, 6 checks per deeper node.
- `ParkourRouteCommitment` (new): keeps the chosen route. After a hop completes, the next hop is continued without a search when Named is within one block of the previous landing; it replans when exhausted, idle > 20 ticks, older than 100 ticks, off-route, the predicted target swings more than 75 degrees, the remainder no longer closes the gap, or the next hop would descend under a level/higher target.
- `PlayerParkourReplay`: new APPROACH state. A run-up (at most 24 ticks, 4.5 blocks) walks to the takeoff cell's forward edge and only takes off grounded and not more than 0.1 behind the launch center along the jump line; it aborts if Named drops 0.25 below the crown top or the run-up support disappears. Takeoff velocity now aims from Named's actual position to the landing center. Demonstrated replays keep their original standing-takeoff behaviour.
- `CrossedTraversalGoal`: still the sole MOVE owner; parkour is still attempted only after a fresh probe without a complete safe vanilla path, and demonstrated replay is still tried first. New: imperfect-landing launch resolution (`resolveParkourLaunch`), route retention, a 10-tick negative cache for a fruitless search from the same stand/target, counters (`getAutonomousParkourStarts/RoutePlans/RetainedHops/RunUps`), and richer debug receipts.

Debug receipts: `ParkourReplayDebug result=APPROACH|TAKEOFF|STEER|COMPLETE|ABORT`; `AutonomousParkourDebug result=SELECTED ... source=PLANNED route=[...] value=... predicted=... live=... checks=stand/jump` or `source=RETAINED remaining=N`; `result=REPLAN ... reason=...`.

### Tests added or changed

JUnit:

- `AutonomousParkourPlannerTest`: live loop topologies (ticks 2389 and 2205) and the tick-1561 squared-progress drop now yield no parkour; `boundedMultiHopSearchAvoidsTwoHopDeadEndBranch`; `denseCanopySearchStaysWithinJumpValidationBudget`; `denseWideCrownCanopyStaysWithinValidationBudgets`; `wideCrownRouteRunsUpToTheFarEdgeBeforeEachJump`; `runUpMustStayOnAContinuouslySupportedCrownTop`; `jumpingBackOntoACrownAlreadyOnTheRouteIsALoop`; `demonstratedPlayerStandBreaksRouteTieTowardPlayersPath`. The two anti-ping-pong tests keep their contract (soft avoid when an alternative exists; fallback when the reverse is the only route) but use a topology with genuine progress, because their old topology is now rejected outright as a loop.
- new `PursuitTargetPredictorTest` (9), new `ParkourRouteCommitmentTest` (11), `PlayerParkourReplayTest` (run-up, edge takeoff, flicker tolerance, actual-position aim), `CrossedTraversalGoalTest` (imperfect-landing launch).

Required GameTests (new):

- `namedCrewPursuesMovingPlayerAcrossCanopyWithRetainedRouteIntent`: a mock player moves along seven separated leaf crowns (one +1 step) 6 blocks above bedrock; Named must reach the far crowns by consecutive landings, never touch the floor, never teleport, never build/breach or alter the canopy, use at least one retained hop and one run-up, and keep route searches within `2 * starts + 4`.
- `namedCrewDoesNotFakeProgressWithLoopingHopsBeyondJumpRange`: mirror of the tick-2389 geometry; Named must make zero autonomous hops and the ordinary fallback (escalation/construction) must still engage.

GameTest evidence on the way: the first canopy run showed a run-up taking off up to 0.8 behind the edge, turning a 3.16-block rising jump into about 4 blocks that hit the 0.48 speed cap and fell to the floor; fixed by the forward-edge takeoff rule above.

### Validation (final gate, 2026-09-28 21:30-21:33)

- `.\gradlew.bat build --no-daemon --console=plain`: BUILD SUCCESSFUL in 2m 59s
- JUnit: 432 tests, 0 failures, 0 errors, 0 skipped
- Required GameTests: all 263 passed, 2.295 min
- `git diff --check`: clean
- artifact `build\libs\crossed-nomad-0.1.0.jar`, 721279 bytes, SHA256 42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D

### Deployment

Deployed to Prism at 2026-09-28 21:33:56 (see "Current Prism deployment"). No live gameplay with this build has been observed yet.

## Current autonomous parkour implementation (history: single-jump planner before the pursuit route milestone)

New file:
src/main/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlanner.java

Purpose:
Choose one safe local parkour jump when no complete safe vanilla route is available.

Execution is not duplicated. The planner creates a synthetic PlayerParkourTrail.Link and sends it through the existing PlayerParkourReplay and physical validation path.

Current planner bounds:

- minimum horizontal distance = 1.5 blocks
- maximum horizontal distance = 3.5 blocks
- vertical delta = -2 through +1
- minimum route progress squared = 1.0
- maximum first-hop candidates = 24
- maximum second-hop candidates = 16
- local dx range = -3 through 3
- local dz range = -3 through 3
- local dy range = -2 through +1

Candidate requirements:

- landing must be a safe stand
- first horizontal step must actually cross a gap
- jump corridor must pass world-backed physical validation
- a recently rejected autonomous pair is excluded

### Two-hop lookahead

The planner can choose either:

- a direct jump that improves pursuit distance, or
- a first jump whose second possible jump creates meaningful progress

This intentionally permits a sideways staging jump in a winding canopy route.

The planner only returns the first hop.

After that physical jump completes, normal traversal runs again and can choose another jump.

Intended loop:
look -> select one jump -> physically jump -> land -> think again

This is intentionally local reasoning, not a forest-wide route solver.

## CrossedTraversalGoal autonomous integration

Current committed integration:

- demonstrated player links are still tried first
- if no demonstrated replay starts, autonomous parkour is attempted
- autonomous planning lives inside the existing parkour handoff path
- complete vanilla priority therefore remains intact
- synthetic links still go through isParkourLinkPhysicallyValid
- physical execution still uses PlayerParkourReplay
- an autonomous ABORT records its launch/landing pair
- the same failed pair receives a 40-tick retry cooldown
- a successful autonomous COMPLETE remembers the last hop; on the next local replans, an immediate return to that hop's launch is treated as a soft preference to avoid, not a hard ban
- if avoiding that recent reverse leaves no viable route, the planner retries without the soft preference so a genuinely necessary reversal remains available
- autonomous debug log prefix is AutonomousParkourDebug

Autonomous debug results:
SELECTED, COMPLETE, ABORT

Existing relevant log prefixes:
ParkourTrailDebug
ParkourReplayDebug
NamedFallTrace

## Autonomous planner unit tests

File:
src/test/java/com/branrod/crossednomad/entity/ai/AutonomousParkourPlannerTest.java

Current cases:

- choosesSafeForwardGapWithoutAnyRecordedPlayerJump
- continuousWalkableGroundIsNotInventedIntoParkour
- twoJumpLookaheadMayTakeAStagingJumpAroundAWindingCanopy
- rejectedRecentJumpIsNotImmediatelyRetried
- physicallyBlockedLandingIsRejected
- sidewaysJumpWithoutUsefulContinuationIsRejected
- elevatedTargetPrefersSameHeightCanopyContinuationOverCloserDrop
- isolatedSameHeightHopDoesNotAutomaticallyBeatBetterProgressingDrop

The winding-route test is important because it permits:
launch -> sideways staging -> continuation

The first hop can be sideways when the sampled second hop creates genuine pursuit progress.

The elevation tests define the current canopy-continuity rule:

- when the live target is at or above the launch height, a bounded two-hop route may outrank a closer downward first hop when both sampled landings stay at or above the launch height
- merely being high is not enough; an isolated same-height hop does not automatically beat a better progressing drop

This is a route-continuity preference, not a blanket rule that Named may never descend.

## Required behavior-level GameTests

Modified file:
src/gametest/java/com/branrod/crossednomad/gametest/CrossedTraversalGameTests.java

Required autonomous gap test:
namedCrewSelfPlansAndPhysicallyJumpsGapWithoutPlayerDemonstration

Fixture:

- Survival mock player stands on the far side
- the player never demonstrates a jump
- Named Crew starts on the near side
- there is a real unsupported gap
- autonomous parkour must choose the jump itself

Success requires:

- Named physically becomes airborne
- Named lands grounded on the far platform
- no bridge block is placed
- gap cells stay untouched
- lava beneath stays untouched
- build budget stays unchanged
- constructionStarts remains zero

Do not weaken this acceptance test just to make future behavior changes pass.

Required canopy-continuity test:
namedCrewKeepsCanopyHeightAcrossConsecutiveAutonomousJumps

Fixture:

- Survival mock player remains elevated on the target stand
- Named starts on an elevated launch stand
- a tempting lower supported shortcut exists
- two separated same-height elevated landings form a bounded canopy continuation
- surrounding low floor is removed over lava so accidental descent cannot masquerade as canopy pursuit

Success requires:

- Named physically jumps to the first elevated staging stand
- after landing, traversal immediately selects the second elevated autonomous jump
- both sampled parkour landings stay at the launch elevation
- build budget remains unchanged
- constructionStarts remains zero

Final debug receipts show the first autonomous jump COMPLETE and the second autonomous jump SELECTED from that first landing on the same tick, at the same Y level.

## Current validation state

Latest validation after the canopy-continuity refinement, rerun immediately before the GitHub source sync:

Full Gradle build: BUILD SUCCESSFUL
JUnit: 387 tests, 0 failures, 0 skipped
Required GameTests: 261/261 passed
Required GameTest runtime: 1.759 min
git diff --check: clean

Final build artifact:
build\libs\crossed-nomad-0.1.0.jar

Final build artifact size:
692714 bytes

Final build artifact SHA256:
ED67DA561AA23D331EBFBCFC7325C01170916DB94CB46A3383BAC3088A4CEB6F

This final canopy-continuity build is now deployed to Prism and verified by SHA256.

### Post-review source update (not yet deployed)

Claude Opus 5.5 independently reviewed the pushed repository and found one confirmed autonomous-planner defect: route selection could depend on candidate iteration order because the elevated-continuation preference was only applied against the current running best.

The review fix was cherry-picked onto `feature/parkour-pursuit` as local commit `2e66ccc` (`Make autonomous parkour elevation choice order-independent`). The planner now ranks routes by one consistent distance/hops order and, when the target is at or above launch height, suppresses first-hop descent whenever any bounded elevated continuation exists.

Local focused validation after the cherry-pick, intentionally run with `--no-daemon --max-workers=2` to keep machine load low:

- `AutonomousParkourPlannerTest`: 11/11 passed
- `PlayerParkourTrailTest`: 4/4 passed
- `PlayerParkourReplayTest`: 6/6 passed
- `git diff --check`: clean

The previous full-build/GameTest receipts below still describe the last fully validated deployed JAR. The newer source, now including both the order-independence and anti-ping-pong fixes, has passed the full JUnit suite but has not run the required GameTests and has not been deployed to Prism.

### Live successful-hop ping-pong fix (source only; not yet deployed)

Newest local gameplay evidence is still the Prism `latest.log` written `2026-09-28 19:59:10 -04:00`, size `149115` bytes. It comes from the deployed ED67DA56... JAR, not from the newer source commits.

Named entity `1709`, UUID `a43400b1-9c9e-4ca4-a601-8abc038d50f5`, produced the first concrete successful-jump oscillation:

- tick 1072: autonomous SELECTED `334,85,28 -> 337,85,28`; objective `339,86,29`
- tick 1084: that hop COMPLETE, then the same tick SELECTED `336,85,28 -> 334,85,28`; objective had moved forward to `341,84,29`
- tick 1096: the reverse hop COMPLETE, then SELECTED `334,85,28 -> 337,85,28`; objective had moved farther forward to `342,85,29`

This is a real `334 -> 337 -> 334 -> 337` ping-pong while the player objective continues forward, not a failed-pair retry loop.

A deterministic JUnit topology now proves that the `2e66ccc` order-independence source still chooses the previous launch as the unfiltered first hop when that backward hop has an attractive hypothetical second-hop continuation. Therefore the Opus ordering fix alone does not solve this live-style regression.

Source fix commit:
`c3a82723361696e05337cf4e7128e17ed029f4df` (`Prevent autonomous parkour ping-pong`)

Fix behavior:

- `CrossedTraversalGoal` retains the last successfully completed autonomous link
- a candidate is recognized as the immediate reverse only when it lands exactly on that previous launch and its current launch cell is within one block on each axis of the previous nominal landing; this covers replay COMPLETE occurring one block before the nominal center, as in the live `337` landing / `336` next launch
- `AutonomousParkourPlanner` now supports a soft discouraged predicate: it first plans while excluding discouraged links, then falls back to ordinary planning only if no preferred route exists
- the existing winding-canopy sideways-staging behavior remains valid because non-progress first hops are not globally banned
- a necessary reversal remains available when it is the only viable route

Low-load validation after this fix, all with `--no-daemon --max-workers=2`:

- focused `AutonomousParkourPlannerTest`: 13/13 passed
- focused `CrossedTraversalGoalTest`: 22/22 passed
- focused `PlayerParkourTrailTest`: 4/4 passed
- focused `PlayerParkourReplayTest`: 6/6 passed
- focused total: 45/45 passed
- broader JUnit: 393/393 passed, 0 failures, 0 errors, 0 skipped
- `git diff --check`: clean before commit

No GameTest or Minecraft run was started for this source change because the user explicitly requested low CPU/GPU usage. This fix is not deployed to Prism.

## Current Prism deployment

Prism instance:
%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed

Active JAR:
%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar

Current build (pursuit route milestone, uncommitted source on top of 95bcdd4), deployed 2026-09-28 21:33:56:
size = 721279 bytes
SHA256 = 42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D

Installed hash was verified equal to the build artifact, and exactly one active Crossed JAR was verified after the copy. No Minecraft client was running during the swap.

Backup of the replaced canopy-continuity JAR (ED67DA56..., 692714 bytes), hash-verified before replacement:
%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260928-213356299-crossed-nomad-0.1.0.jar

Previous canopy-continuity build (now backed up above):
size = 692714 bytes
SHA256 = ED67DA561AA23D331EBFBCFC7325C01170916DB94CB46A3383BAC3088A4CEB6F

Earlier deployment backup created before the canopy-continuity build replaced it:
%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260928-184543498-crossed-nomad-0.1.0.jar

Backup SHA256:
E9AC89487285AB189072832AC6FF6C73A54413BDCCC8F389EE8A67F92A92C2A4

Previous demonstrated-replay JAR backup:
%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260927-214856854-crossed-nomad-0.1.0.jar

Previous JAR SHA256:
B5703E0A0A4A35C8B05E7212F28974220BE1D7CBC7F2232E47D8523773A02A42

Do not delete deployment backups.

## Manual live testing

Named Crew entity id:
crossed_nomad:named_crew_crossed

Summon command:
/summon crossed_nomad:named_crew_crossed ~ ~ ~

Enable terrain/parkour debug on nearest Named:
/tag @e[type=crossed_nomad:named_crew_crossed,sort=nearest,limit=1] add crossed_nomad.terrain_debug

Relevant output is in the Prism instance latest.log.

Search for:

- ParkourTrailDebug
- ParkourReplayDebug
- AutonomousParkourDebug
- NamedFallTrace

For autonomous parkour, useful receipts are:
AutonomousParkourDebug result=SELECTED
AutonomousParkourDebug result=COMPLETE
AutonomousParkourDebug result=ABORT

## Testing videos

Testing-video folder:
%USERPROFILE%\Documents\crossed mod\TESTING VIDS

Previously inspected tree-chase clip:
2026-09-27 11-27-28.mp4

Important interpretation:

The clearest canopy drop in that clip was not clean evidence of voluntary AI descent. The player hit Named several times, Named flashed red, and was knocked backward/off the canopy.

Do not rewrite descent/build logic solely from that event.

For clean evidence, avoid hitting Named, record player POV, enable terrain debug, pair the video with latest.log, and find the first wrong transition.

## Carpet testing notes

Prior dedicated Carpet harness:

- world: crossed-carpet-parkour
- port: 25566
- Carpet: 1.4.147+v240613

Under tick freeze, fake-player action-pack state could become confusing/stale.

Reliable sequence:

1. freeze/setup
2. unfreeze
3. use a fresh fake player for sprint/move/jump
4. let real ticks run briefly
5. stop fake-player movement
6. freeze again for inspection

Prefer fresh fake-player names for decisive evidence.

Do not treat stale Carpet bot state as proof of a mod regression.

## What the current (pursuit route) build should do

Everything in the list below still holds, plus:

- Named aims its parkour at where a running player is heading (short capped lead), not at the player's current block
- it plans up to 4 hops, including short run-ups across a crown to its far edge, and keeps that route across landings instead of searching from scratch at every stand
- it jumps from the forward edge of its takeoff block, aimed from where it actually stands
- it no longer makes "fake progress" hops that jump away and back beside walkable ground; when no real parkour progress exists it leaves the decision to vanilla partial paths and the existing escalation/construction fallback
- route searches are budgeted and a fruitless search from the same stand is not repeated for 10 ticks

Unchanged by that milestone:

- complete safe vanilla path still wins
- demonstrated jump replay still works
- when normal pathing cannot continue, Named can inspect nearby jump candidates itself
- it can choose a safe direct gap jump
- it can choose a sideways staging jump if limited lookahead finds a useful continuation
- in the validated source commit, an elevated two-hop continuation can beat a tempting downward first hop when the target remains elevated
- an isolated same-height stand receives no special priority merely for staying high
- jumps remain physical
- after landing, it replans
- this allows local parkour chaining across a canopy
- failed identical autonomous pairs get a short cooldown
- after a successful autonomous hop, an immediate jump back to the previous launch is softly avoided when another viable route exists, while necessary reversal remains a fallback
- safe parkour should beat unnecessary bridge construction at a jumpable gap

Deployment distinction:

- Prism now runs the pursuit route build with SHA256 42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D (source uncommitted in the local working tree)
- the canopy-continuity build ED67DA561AA23D331EBFBCFC7325C01170916DB94CB46A3383BAC3088A4CEB6F and the older E9AC89487285AB189072832AC6FF6C73A54413BDCCC8F389EE8A67F92A92C2A4 build are preserved in the timestamped backups recorded above

Do not overpromise:

- this is local autonomous reasoning
- it is not a global multi-tree route solver
- real jungle geometry can expose edge cases not covered by the clean acceptance fixture

## Performance expectations

The planner is intentionally bounded and does not scan an entire forest.

Expected cost for ordinary numbers of Named Crossed should be modest, but correctness tests are not performance profiling.

Potential stress case:

- many Named Crossed stuck at complex edges simultaneously
- repeated world-backed safety/corridor checks
- two-hop lookahead multiplying those checks

If real profiling shows a problem, prefer a short decision cache or per-mob replan cooldown before reducing parkour intelligence.

Do not prematurely optimize without measured evidence.

## Highest-value review targets

### Candidate ordering and truncation

AutonomousParkourPlanner.candidates sorts primarily by shorter horizontal distance before truncating to 24 first-hop and 16 second-hop candidates.

Check whether dense canopy geometry can cause a useful longer jump to be removed before route scoring sees it.

### startsAcrossGap geometry

Current logic checks only the first horizontal step at source Y.

Review diagonal, elevation, and irregular leaf geometry.

Look for concrete cases where it:

- labels a walkable diagonal as parkour
- rejects a valid elevated jump because a nearby stand exists at a different Y
- gets confused by leaf geometry

Do not change it from theory alone. Reproduce a wrong case first.

### Two-hop scoring

Current two-hop selection still uses squared Euclidean distance to the live target for ordinary ranking, but it now has one explicit elevated-continuity preference.

When the target is at or above launch height, a two-hop candidate whose sampled first and second landings both stay at or above launch height can beat a candidate whose first hop drops.

The clean regression now covers the previous concrete failure:

- a closer downward first hop no longer beats a verified same-height canopy continuation
- an isolated same-height first hop does not win merely because it stays high

Still review whether a locally safe route can be strategically bad:

- isolated leaf with fragile continuation
- landing that strands the actor
- a three-or-more-hop route where two-hop lookahead chooses the wrong branch
- dense geometry where candidate truncation hides the better continuation

The user specifically cares about remaining on the trees.

### Canopy continuity

The clean deterministic two-jump case is now covered and passing.

Validated behavior:

- after the first elevated autonomous landing, another valid elevated jump gets a chance immediately
- the second jump can be selected on the same traversal tick that the first jump reports COMPLETE
- no construction is used in the clean fixture

The next live-test target is irregular real tree geometry. Verify that:

- dense leaves or candidate truncation do not hide a viable elevated continuation
- demonstrated replay does not preempt a clearly better autonomous canopy route
- the mob does not oscillate between parkour and terrain fallback
- any voluntary descent is justified by the absence of a safe bounded elevated continuation

### Demonstrated versus autonomous selection

Demonstrated links are tried first.

Check whether a stale-but-technically-valid demonstrated link can suppress a clearly better autonomous choice.

Do not delete demonstrated replay. Improve evidence/selection policy if this becomes a concrete issue.

### Retry behavior

Autonomous abort suppression currently remembers one launch/landing pair for 40 ticks.

Check whether adjacent equivalent bad pairs can be spammed and whether target/world changes should influence cooldown.

### Pursuit route milestone review targets

Deterministic coverage exists, but no live gameplay with the 42C14B17 build has been observed. Scrutinise these first against live receipts:

- run-ups on irregular leaf tops: the run-up requires a fully supported rectangle, so diagonal crowns with notches fall back to vanilla walking; check that this does not leave Named idling at crown centers
- the loop rule rejects landings beside anything walkable from the route; crowns that touch diagonally are treated as one walkable area
- the predicted target leads a running player by up to 4 blocks; check that a zig-zagging player does not cause route churn (`REPLAN reason=target-turned` spam)
- routes are mostly short while Named is close behind the player, because the best stop is near the player; retention matters most when Named is several crowns behind
- `+1` rising jumps near 3.2 blocks are near the physical limit even from the edge
- demonstrated replay still preempts the autonomous route (unchanged policy)

## Likely next development milestone

Do not start by making jump distances larger.

The clean two-jump canopy-continuity milestone and the pursuit route milestone are complete in source and deployed (pursuit route source not yet committed).

The next important milestone is:

Use a clean real tree-canopy course to identify the first topology case not represented by the deterministic fixture, then encode that exact first wrong transition.

Recommended live-test loop:

1. build or find a reproducible tree-canopy course with several separated crowns
2. place player and Named on the canopy
3. player moves ahead without attacking Named
4. enable terrain/parkour debug
5. record video
6. inspect the first point where Named chooses a bad jump, voluntarily descends, or starts unnecessary building
7. add a focused RED regression for that first wrong transition
8. make the smallest owning-logic fix

Likely concrete suspects are candidate ordering/truncation, irregular startsAcrossGap geometry, or a stale demonstrated link preempting a better autonomous choice.

Avoid a giant speculative parkour rewrite without live evidence.

## Deployment discipline

For code changes:

1. add/adjust the focused regression first
2. run relevant unit tests
3. run git diff --check
4. run broader JUnit
5. run required GameTests
6. if the mod-changing update is genuinely deploy-ready after its required validation, deploy it automatically; otherwise report what remains before deployment
7. back up the active JAR before replacement
8. verify final active JAR count and SHA256

Do not claim interrupted tests completed.
Do not redeploy an identical JAR simply to reconstruct history.

## 2026-09-28 PRIME post-Opus parkour review and deployment

PRIME reviewed the predictive pursuit milestone with four independent Chat On Steroids workers covering architecture, pursuit intelligence, physical replay and performance, then independently reconciled their findings against source and required GameTests. The newest real Prism `latest.log` from the user did not contain the parkour debug prefixes, so it was used only for ordinary runtime-error inspection and not as proof of route decisions.

Confirmed first-wrong-transition fixes in the currently deployed working tree:

- autonomous run-up no longer declares the edge reached around the launch-cell center; it must reach the actual forward-edge target within 0.10 blocks longitudinally and 0.10 blocks cross-track before TAKEOFF
- replay admission now rejects both four-cell-center jumps hidden by shorter recorded player displacement and demonstrated standing takeoffs whose actor-to-landing distance is actually beyond the 3.5-block replay limit
- demonstrated player-route evidence can rank otherwise viable autonomous routes but cannot promote a route below the planner's minimum real pursuit-progress threshold
- committed routes are bound to the pursued player's UUID, preventing a replacement player from inheriting stale route intent
- active autonomous run-up is reconsidered while it is still grounded/reversible; a real target course turn or target replacement cancels the run-up before takeoff, while the airborne jump remains atomic
- target-turn detection uses the player's predicted motion course when available and an immutable planning-origin positional fallback, so route curvature and shrinking prediction lead do not look like false turns
- when predictor velocity is unavailable at plan time, the first reliable velocity sample seeds the course baseline instead of being treated as a turn
- adapted autonomous hops may rebuild their launch from Named's actual stand while retaining the committed landing intent
- canceling a grounded run-up neutralizes the stale MoveControl target and horizontal velocity rather than letting Named continue toward an abandoned takeoff edge
- starting parkour no longer discards already-confirmed traversal failure evidence; successful landing clears it, while an aborted run-up can reuse it after the required fresh probe instead of restarting the fallback gate

One required GameTest initially failed after the safer edge rule, but the first wrong transition was in the test observer, not production motion: it counted a transient `isOnGround=false` run-up flicker as jump airtime before any TAKEOFF occurred. The test now latches airborne state only after Named physically rises more than 0.15 blocks above canopy feet height, matching the existing single-gap physical-jump acceptance rule. The original 210-tick deadline and intended elevated landing assertions were not relaxed.

Final validation for this deployed working tree:

- `./gradlew.bat build --no-daemon --console=plain`: BUILD SUCCESSFUL in 1m 56s
- JUnit: 442/442 passed, 0 failures, 0 errors, 0 skipped
- required GameTests: 263/263 passed in 1.447 min
- `git diff --check`: clean
- static canopy continuity produced physical APPROACH -> TAKEOFF -> COMPLETE -> retained APPROACH -> TAKEOFF after the observer fix
- moving-canopy pursuit produced a 12-tick first run-up and a 6-tick retained run-up, both followed by physical TAKEOFF/COMPLETE transitions

Deployed artifact:

- path: `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`
- size: 723501 bytes
- SHA256: `82CA9B93B609EDFB4B815098BE52DD856C1C6239BC8B72FA6617C6B41055B413`
- deployed/verified: 2026-09-28 22:32 local time
- active Crossed JAR count after deployment: 1

Backup of the replaced predictive-pursuit artifact:

- `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260928-223216298-crossed-nomad-0.1.0.jar`
- SHA256: `42C14B17554F158B874D2AC8552E0B915D04748E1FF46F812250B4D3B90C9D5D`

Deferred review items are not established bugs and should not be changed without a concrete live/fixture first wrong transition: the axis-aligned run-up-support rectangle on irregular diagonal crowns, synthetic center-to-center arc validation versus the exact live actor launch point, near-limit rising `+1` jumps, and broader cross-Named planner admission/performance coordination.

## 2026-09-29 irregular-canopy alternate-takeoff fix and deployment

The user supplied `TESTING VIDS/test.mp4` plus two canopy screenshots showing Named choosing successful but irrational detours instead of an apparently better nearby jump. The clip's earliest visibly poor route choice is around 0:02-0:03. The matching Prism `latest.log` did not contain parkour debug receipts for that run, so the video was used as symptom evidence rather than as proof of an internal planner branch.

The concrete first wrong transition reproduced in JUnit was in `AutonomousParkourPlanner.Search.expand()`: candidates from different takeoff cells that reached the same landing were collapsed to one preferred source before source-dependent `jumpClear(source, landing)` validation. On an irregular crown, the preferred short-run-up arc could clip leaves or trunk while another edge had a clear arc to the same useful landing. The blocked preferred arc then erased the landing entirely and forced the planner toward a weaker detour.

Current fix:

- candidates are grouped by landing but same-landing takeoff alternatives survive until physical corridor validation
- each landing's candidates retain the existing `compareCandidates` order
- a shared priority queue keeps all unresolved landing groups in global candidate order
- if the preferred arc is blocked, only that landing's next non-rejected takeoff is reinserted into the global queue
- every actual `jumpClear` attempt still consumes the existing per-node check budget; rejected exact launch/landing pairs do not consume corridor budget
- once one takeoff succeeds for a landing, that landing produces one child and no further alternatives are queued
- complete vanilla-path authority, retained-route admission, and physical replay ownership are unchanged by this planner fix

Focused regression:

- `alternateClearTakeoffToSameLandingSurvivesBlockedPreferredArc`: preferred source -> direct landing is physically blocked, an alternate crown edge -> same direct landing is clear, and a weaker detour exists. The old planner chose the wrong source/detour path; the fixed planner selects the clear alternate takeoff to the direct landing.

Final validation on 2026-09-29:

- full JUnit: 443/443 passed, 0 failures, 0 errors, 0 skipped
- required GameTests: 263/263 passed in the clean no-daemon run
- `gradlew.bat build --no-daemon --console=plain`: BUILD SUCCESSFUL in 1m 42s; the build's required GameTest phase again reported all 263 required tests passed
- `git diff --check`: clean
- planner-specific suite: 25/25 passed, including dense-canopy validation-budget coverage and the new alternate-takeoff regression
- independent planner review found no blockers in validation-budget accounting, global candidate ranking, rejection semantics, or vanilla/retained-route integration

Deployed to Prism at 2026-09-29 18:34:13 local time:

- installed path: `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\crossed-nomad-0.1.0.jar`
- installed size: 725215 bytes
- installed/build SHA256: `F0766B2ACF09AF47E4FF96112C15BFBAEBF05ACE54DB412E39EF18DDCA2208ED`
- replaced SHA256: `82CA9B93B609EDFB4B815098BE52DD856C1C6239BC8B72FA6617C6B41055B413`
- backup: `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20260929-183413957-crossed-nomad-0.1.0.jar`
- backup SHA256: `82CA9B93B609EDFB4B815098BE52DD856C1C6239BC8B72FA6617C6B41055B413`
- active Crossed JAR count after deployment: 1

One separate code-path risk remains worth testing with live receipts rather than changing speculatively: a still-valid retained multi-hop route can preempt a newly available shortcut until a normal route invalidator fires. The 2026-09-29 source review proved that path exists, but the reported clip had no parkour debug receipts tying that behavior to this incident, so it was deliberately left unchanged.

## 2026-09-30 irregular-crown frontier/fairness hardening and live Prism validation

The user live-tested the F0766B2A...08ED deployment and reported that the visible canopy behavior was still effectively unchanged. The fresh Prism log materially changed the diagnosis: Named was completing the selected physical jump cleanly, then the planner had no useful continuation from the landing crown and later fallback movement/terrain behavior moved it away again. A temporary partial-vanilla rollback guard was RED/GREEN tested, but independent review correctly identified it as a symptom mask that could strand Named after a legitimate landing; that guard was removed before release.

The additional owning planner defects reproduced and fixed were:

- Irregular-crown takeoff preselection: MAX_TAKEOFFS_PER_NODE=8 kept the current stand plus only seven target-nearest edge cells before landing generation. A useful side edge ranked eighth could therefore be erased before the planner knew that the seven nearer edges had no usable jump. The cap was removed; every runUpClear edge inside the already bounded radius-3 crown reaches candidate generation.
- First-hop frontier truncation: depth-two lookahead previously expanded only the eight best immediate first hops. The planner now keeps all physically validated root first hops (root physical budget remains 24) so a lower-immediate-value staging branch can still reveal the best continuation.
- Static hop-two quotas: depth-two exploration now uses resumable per-branch Expansion state and a work-conserving round-robin. It spends at most 48 physical hop-two checks total and at most 6 per branch, one branch step per round, so unused checks naturally flow to branches that still have candidates.
- Stand-probe exhaustion semantics: the 2048-probe cap remains hard, but planning now distinguishes SAFE, UNSAFE, and UNKNOWN. Budget exhaustion returns UNKNOWN instead of pretending the unprobed cell is unsafe/air. Landing, walkable-area, and run-up admission require SAFE; isEdge and planning gap detection require explicit UNSAFE. Execution-side hopFrom keeps its raw live unbudgeted world checks.

The resulting physical-validation bound remains unchanged:

- root: at most 24 jumpClear checks
- hop two: at most 48 aggregate, at most 6 per first-hop branch
- depths three/four: beam 6 × 6 checks each
- global MAX_JUMP_CHECKS: 144
- global memoized stand probes: 2048

Focused regressions now include:

- irregularCrownKeepsUsefulSideTakeoffEvenWhenCloserEdgesHaveNoJump
- ninthRankedStagingHopStillReceivesDepthTwoLookahead
- wideFrontierReusesUnusedDepthTwoBudgetForViableBranch
- wideFirstHopFrontierDoesNotExhaustStandProbeBudgetDuringPreparation
- blockedLandingAlternatesCannotStarveUntriedClearLandingWithinBudget
- exhaustedStandBudgetCannotInventAGapOnAnActuallySupportedFirstStep

The stand-exhaustion fixture was explicitly observed RED before the tri-state change: after exactly 2048 real stand probes, old code physically validated a jump whose first step was actually supported because budget exhaustion had been treated as air. The same focused test is GREEN after the fix.

Final automated release gate on the exact deployed source:

- clean build: gradlew.bat clean build --no-daemon --console=plain -> BUILD SUCCESSFUL in 1m 37s
- JUnit: 449/449 passed, 0 failures, 0 errors, 0 skipped
- required GameTests: 264/264 passed during the final clean build
- git diff --check: clean
- Semgrep 1.178.0 on the four modified production AI files: 0 findings / 0 errors
- independent Chat On Steroids planner/full-diff reviews: no deployment blockers
- independent Claude Code/Opus read-only release review: NO BLOCKERS

Deployed to Prism at 2026-09-30 00:29:19 local time:

- installed/build size: 729027 bytes
- installed/build SHA256: 8FB2F77770381BA9683414F0A6CC16659ECCC844697F4EFD4EF1432A0CCAA251
- replaced SHA256: F0766B2ACF09AF47E4FF96112C15BFBAEBF05ACE54DB412E39EF18DDCA2208ED
- backup: %USERPROFILE%\\AppData\\Roaming\\PrismLauncher\\instances\\crossed\\crossed-nomad-backups\\20260930-002919494-crossed-nomad-0.1.0.jar
- backup SHA256: F0766B2ACF09AF47E4FF96112C15BFBAEBF05ACE54DB412E39EF18DDCA2208ED
- active Crossed JAR count after deployment: 1

Real Prism + Carpet + MCPFabric live validation was then run in the integrated MCP Test World against that exact installed SHA. The irregular-crown fixture was rebuilt at three separate coordinate anchors. All three runs independently selected the intended non-obvious side takeoff and completed a real physical jump:

- run 1: 1006,100,1008 -> 1008,100,1010, APPROACH -> TAKEOFF -> COMPLETE
- run 2: 1056,100,1058 -> 1058,100,1060, APPROACH -> TAKEOFF -> COMPLETE
- run 3: 1106,100,1108 -> 1108,100,1110, APPROACH -> TAKEOFF -> COMPLETE

Each selected route reported value about 1.19 and planning checks 311/1 (stand/jump). In every run the first terrain-construction receipt appeared only after the tested isolated landing had already completed and the one-hop route reported reason=exhausted. That later construction is an intentional consequence of the synthetic fixture having no elevated continuation between the isolated landing and target; it is not a failure of the side-takeoff acceptance. The original live failure mode -- losing the useful side edge before making the jump -- did not reproduce on the final build.

## Git preservation

The currently deployed build is the 2026-09-30 validated pursuit artifact 8FB2F777...AA251 recorded above. Its gameplay/test changes are validated and deployed but remain uncommitted. Current Git HEAD is 6b20218 (Expand deploy-ready change reporting); the latest committed source-bearing predictive-pursuit milestone remains c8d4c2f (Add predictive parkour pursuit routing).

Latest committed source-bearing commit:
c8d4c2f (`Add predictive parkour pursuit routing`)

GitHub verification:
- repository: `BrodXI/crossedmodminecraft`
- branch: `feature/parkour-pursuit`
- after the final handoff-sync push, `origin/feature/parkour-pursuit` should contain `c8d4c2f` and this deployment/history update; always verify the exact remote HEAD from git rather than relying on an older recorded hash

Local preservation note:
- the malformed untracked memsearch-created `C.../` directory remains local and was intentionally not staged or pushed
- do not delete, clean, or commit it as part of unrelated work

Therefore:

- inspect git diff before touching anything
- preserve the current autonomous-work files
- do not git reset --hard
- do not clean untracked files
- do not checkout over the working tree
- do not assume deployed state equals committed state

Before future commits, verify the intended files, all tests, no accidental generated artifacts, and no unrelated dirty changes.

## How Claude should continue

1. Read HANDOFF.md completely.
2. Run git status --short --branch.
3. Inspect the actual current diff and parkour source before making changes.
4. User messages override this handoff if the user changes direction.
5. For bugs, identify the first wrong transition.
6. Write the smallest regression that proves it.
7. Fix the owning logic instead of masking symptoms.
8. Preserve traversal invariants.
9. Keep the user updated with concrete findings.
10. Auto-deploy genuinely deploy-ready mod-changing updates; do not deploy partial/not-ready work.

## Immediate status at handoff

Branch:
feature/parkour-pursuit

Latest committed source-bearing commit:
c8d4c2fbd7d7ba5a9bceada8904b11e79197c5ba

Working tree:
PRIME-reviewed pursuit fixes, same-landing alternate handling, irregular-crown takeoff expansion, work-conserving multi-branch lookahead, stand-budget tri-state hardening, related regressions/GameTests, and this handoff update are validated and deployed but currently uncommitted; preserve them exactly, and preserve the unrelated malformed untracked C.../ directory

Deployed JAR SHA256:
8FB2F77770381BA9683414F0A6CC16659ECCC844697F4EFD4EF1432A0CCAA251 (729027 bytes, deployed/verified 2026-09-30 00:29 local time)

Active Crossed JAR count in Prism:
1

Latest full build:
successful (gradlew clean build --no-daemon --console=plain, 1m 37s)

Latest JUnit:
449/449 passed

Latest required GameTests:
264/264 passed

Latest required GameTest runtime:
1.074 min in the final clean build

Current next goal:
the final 8FB2F777...AA251 build has already passed three synthetic live Prism irregular-crown repetitions. The next meaningful gameplay evidence should come from the user's natural moving tree-canopy chase rather than more speculative planner changes. If a remaining failure appears, pair video time with the terrain/parkour debug log, identify the first wrong transition, then RED-first fix only that owner.

That is the state to continue from.

### 2026-10-01 00:51 planner/execution consistency and beam-diversity deployment

- Reconciled the pass from installed `C9D88EE8477056066ED6D04C3CB1DC98D28AF46032A82AF5ED4DA33C09522343` (737,132 bytes), exactly one active Crossed JAR. The intentionally dirty tree was preserved and the malformed untracked directory remained untouched. Runtime checks found no game; only the Gradle MCP helper Java process was present before heavy work.
- Proved the late-audit root mismatch RED: stand-center planning admitted an elevated first hop while Named's real off-center swept body path could not reach that takeoff, allowing the impossible elevated route to crowd out a clear lower alternative.
- Added `AutonomousParkourPlanner.View.firstHopExecutable(...)` and root-only world preflight inside the existing bounded candidate loop. The preflight mirrors live replay admission instead of loosening jump/collision/support rules, so a bad first-hop candidate is rejected before route policy can suppress its executable alternative.
- Found a sibling imperfect-landing contract mismatch: replay deliberately permits immediate TAKEOFF when run-up support is unavailable but the actor is already within launch radius, while the new preflight rejected every `runUpClear=false` case and commit validated from the unreachable takeoff edge. Added `parkourValidationOrigin(...)`; preflight now uses a temporary replay admission check, and both preflight/commit validate from the takeoff edge only for a real supported run-up, otherwise from Named's actual pose.
- Added deterministic regressions `offCenterBlockedElevatedRunUpCannotCrowdOutClearDropAlternative` and `blockedRunUpImmediateTakeoffValidatesFromActorsActualPosition`.
- Adversarial beam review found a separate first-wrong-transition: one dead-end elevated prefix could occupy the only elevation-preservation slot and prune the viable sideways multi-hop continuation, authorizing a closer drop. A stronger three-hypothesis fixture proved that a fixed quota of two was still insufficient.
- Final beam rule remains bounded at width 6 but preserves distinct all-elevated first-hop hypotheses up to `BEAM_WIDTH - 1`, explicitly reserving one fallback slot while maximizing elevated route diversity until the next bounded layer can reveal which sub-threshold prefix actually continues. Regressions: `deadEndElevatedPrefixCannotPruneOnlyViableElevatedContinuation` and `thirdElevatedHypothesisCanOwnOnlyBoundedContinuation`. Existing same-first-hop third-sibling coverage remained green and was not reworked.
- Existing adversarial suites for diagonal/sideways swept run-ups, irregular crowns, fractional supports, moving-target cutbacks/reversals, route commitment/replay, multi-hop elevated pursuit, and drop-vs-elevated choices remained green. No canopy/frontier work was reopened without new evidence.
- Final validation on the actual release source: focused planner/traversal/commitment/replay/predictor suites green; full JUnit `477/477`; Semgrep `0 findings` on the five production parkour AI files; `git diff --check` clean; standalone required GameTests `266/266`; final `clean build` successful in `1m44s` and again passed `266/266` GameTests.
- An intermediate artifact `7DC2616665623BE9273A7F98C924A31805AF86EC2EF0604F9296B845B88589AB` (738,275 bytes) was briefly deployed after the first complete gate. A late worker report then produced the stronger three-elevated-hypothesis RED, so that artifact was treated as intermediate, not final. Its backup before final replacement is `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-005125898-crossed-nomad-0.1.0.jar`, hash verified equal to `7DC26166...`.
- The original `C9D88EE8...` build was backed up before the intermediate deployment at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-004606753-crossed-nomad-0.1.0.jar`, hash verified equal to `C9D88EE8...`.
- Final deployed artifact: `17D0D29C2EF6BA682514D04C7BACB012925603C01B83F75BC3CED8C8408D5950`, 738,278 bytes. Build and installed hashes match and final active Crossed JAR count is exactly 1.

### 2026-10-01 01:44 live pursuit, thin-support admission, and elevated-beam diversity deployment

- Resumed from the installed `17D0D29C2EF6BA682514D04C7BACB012925603C01B83F75BC3CED8C8408D5950` artifact with exactly one active Crossed JAR. The intentional dirty pursuit tree was preserved and the malformed untracked `C.../` path remained completely untouched.
- Before changing the installed artifact, ran a fresh real Prism pursuit in `MCF Test World` on a three-crown unsupported-gap fixture. Named selected a two-hop planned route `3,100,-1 -> 6,100,-1 -> 12,100,1`, completed the first physical jump, retained the second hop, then completed the second physical jump. Fresh `latest.log` showed `APPROACH -> TAKEOFF -> COMPLETE` for both hops with no replay abort or construction before the tested route completed. A target cutback/teleport was also injected afterward; it produced no new consequential parkour failure.
- Fresh current-source adversarial audit found one new beam first-wrong-transition distinct from the resolved third-sibling case: a width-6 all-elevated beam could be saturated by redundant siblings from already-represented first hops and prune a lower-ranked distinct elevated first-hop hypothesis that owned the only good bounded continuation. Added deterministic regression `redundantElevatedSiblingsCannotCrowdOutDistinctElevatedFirstHop`. Owner fix keeps the beam width unchanged, preserves distinct elevated first-hop hypotheses up to `BEAM_WIDTH - 1`, evicts the worst redundant elevated sibling before sacrificing the fallback slot, and updates diversity counts only after a candidate is actually admitted. Adjacent five-distinct-first-hop saturation probing stayed green.
- Fresh replay audit found a separate fractional-support admission mismatch: supported run-up admission still used the legacy integer launch-cell Y for its 4.5-block locality gate, so a carpet-height actor at `7.0625` could be rejected despite world-backed run-up geometry proving the approach safe. Added regression `thinSupportRunUpAdmissionUsesWorldBackedSurfaceClearance`. Owner fix keeps the physical envelope and `MAX_VERTICAL_ERROR` unchanged; the run-up locality gate is now horizontal-only because `runUpClear` is already the world-backed support/body-path/step-height proof. Direct takeoff proximity remains surface-height-aware.
- Rechecks confirmed the earlier fractional target predictor, active-run-up normalization, imperfect thin-support landing, moving-target recent-course cutback, and blocked-run-up immediate-takeoff findings are already fixed in current source. No stale canopy/frontier or old third-sibling issue was reopened.
- Final validation after both new fixes: focused regressions green; full JUnit **482/482** with 0 failures/errors; Semgrep `--config auto` on the five production parkour AI files **0 findings**; `git diff --check` clean; standalone required GameTests **266/266** in 1.200 min; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m47s and again passed all **266/266** required GameTests.
- Final remapped JAR: `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B`, 739,448 bytes. It differs from `17D0D29C...`, so deployment was warranted. The old installed JAR was backed up to `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-014401462-crossed-nomad-0.1.0.jar`; backup SHA-256 was verified exactly `17D0D29C2EF6BA682514D04C7BACB012925603C01B83F75BC3CED8C8408D5950`. Installed SHA-256 now equals `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B`, and exactly one active Crossed JAR remains.
- Post-deploy runtime smoke verification launched the Prism `crossed` instance successfully. Fresh `latest.log` recorded `Initializing Crossed Nomad client` and loaded `crossed_nomad` in the resource manager; the game reached normal client startup without a mod-load failure, then was closed cleanly.

### 2026-10-01 02:15 cutback, imperfect-landing, run-up-step, and deep-beam deployment

- Resumed from installed `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B` (739,448 bytes), exactly one active Crossed JAR. The intentional dirty pursuit tree was preserved and the malformed untracked `C.../` path remained completely untouched.
- Fresh real Prism survival pursuit first stressed the newest runtime contracts. A debug Named continuously pursued through a sustained W -> A -> D course sequence, exercising a 90-degree cutback followed by a 180-degree reversal without losing the pursuit objective. A separate unsupported-gap fixture landed on a bottom-slab fractional support and logged `APPROACH -> TAKEOFF -> COMPLETE` with no replay abort. A broader irregular two-hop fixture then completed a raised leaves landing followed by a fractional slab landing; the retained second hop started immediately after the first `COMPLETE`, and both hops completed without construction/breach.
- RED-first replay audit found that nominal-link invalidation could preempt a physically safe neighboring imperfect touchdown after the actor had already been airborne. Added `imperfectNeighborLandingCompletesWhenNominalSupportDisappearsAtTouchdown`. `PlayerParkourReplay.tick` now keeps expiry and in-flight invalidation strict but allows a grounded, finite world-resolved actual stand to classify the touchdown before stale nominal support can force `ABORT`.
- RED-first predictor audit found a one-tick lateral velocity spike could age into a false >75-degree recent-course turn after two ticks back on the committed heading. Added `oneTickLateralNoiseCannotAgeIntoAFakeRecentTurn`. `recentVelocity` now requires the two latest motion segments to be individually reliable and directionally consistent at the existing 75-degree semantic threshold before exposing a reversible-course signal; smooth prediction remains unchanged.
- RED-first run-up geometry audit proved a reachable 0.5-block slab-to-full-block step was rejected because generic sampled body poses treated the next support riser as an obstruction. Added required GameTest `reachableSlabToBlockRunUpStepIsNotAFalseCollision`, which failed on the old behavior. Run-up validation now carries exact DDA support cells and real stand heights into the exact swept-body check, exempts only each traversed cell's proven support collision, and conservatively rejects other swept collisions. The old path-global support-height exemption was removed; jump physics, support safety, and body footprint were not loosened.
- RED-first deep-beam audit found depth >= 3 discarded unused per-layer validation budget: with one surviving beam node, six blocked closer candidates hid the seventh physical candidate that owned the only bounded elevated continuation, authorizing a lower drop. Added `deeperLayerReusesUnusedBeamBudgetForSeventhElevatedCandidate`. Deeper expansion is now work-conserving under the same fixed `BEAM_WIDTH * MAX_DEEP_CHECKS_PER_NODE` layer budget: every beam node receives its historical fair share first, then unused checks are reused round-robin. Beam width and `MAX_JUMP_CHECKS` remain bounded and unchanged.
- Adjacent audits found no new distinct beam-diversity/retention failure after excluding already-resolved third-sibling/diversity families. The old off-center root mismatch remained protected by root `firstHopExecutable` preflight and was not reopened.
- Final release validation on the resulting source: full JUnit **485/485** with 0 failures/errors/skips; Semgrep `--config auto` on the five production parkour AI files **0 findings**; `git diff --check` clean; standalone required GameTests **267/267** in 1.068 min; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m38s and again passed all **267/267** required GameTests.
- Final remapped JAR: `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC`, 739,865 bytes. It differs from `1AB69BD5...`, so deployment was warranted. The prior installed JAR was backed up to `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261001-021458638-crossed-nomad-0.1.0.jar`; backup SHA-256 was verified exactly `1AB69BD575A43752FA7AADF288AFD606D44D35DABB907CAA48282DABA40F603B`. Installed SHA-256 now equals `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC`, and exactly one active Crossed JAR remains.
- Post-deploy smoke launch at 02:15 loaded the new Prism `crossed` client successfully. Fresh `latest.log` recorded `Initializing Crossed Nomad client` and `crossed_nomad` in the resource manager; no Crossed mod-load failure occurred, then the smoke client was closed.

### 2026-10-02 broad parkour hardening and deployment

- Resumed from installed `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC` (739,865 bytes), exactly one active Crossed JAR. The intentional dirty pursuit tree was preserved throughout and the malformed untracked `C.../` path remained completely untouched.
- A broad parallel audit covered target prediction/cutbacks, replay touchdown semantics, retained-route replanning, bounded beam search, irregular run-up geometry, natural-vs-terrain priority, jump execution, and adversarial coverage. The resulting matrix exercised 33 parkour scenarios rather than reopening already-fixed historical cases without new evidence.
- Replay touchdown hardening now rejects a catastrophic miss that lands many blocks below the intended canopy even when X/Z is still inside the nominal landing radius. Valid one-cell-short, fractional-height, neighboring-safe-support, and nominal-support-disappears-after-takeoff touchdowns remain accepted.
- Retained autonomous routes now use the predictor's first reliable recent course signal for commitment/replan decisions. A sustained 90-degree cutback can therefore invalidate the next still-reversible retained hop as soon as the recent course is reliable instead of waiting an extra tick for the longer smoothed velocity window.
- Hop-two planner exploration is work-conserving under the existing fixed 48-check layer budget: each first-hop branch receives its fair initial share, then unused checks can reach candidate 7+ on surviving branches instead of being stranded behind an obsolete per-branch ceiling. Global route/jump budgets remain bounded.
- Grounded parkour stand resolution is now height-aware. On a mixed-height footprint, the resolver chooses the safe support whose real surface height matches the actor before using horizontal proximity, preventing a thin center support from overriding the neighboring full-height surface actually carrying Named.
- Newly viable natural parkour may preempt a pending *reversible* terrain task. The pending task is retained until parkour actually returns `APPROACH`/`TAKEOFF`; only then does the existing parkour commit path cancel it. The short failed-plan cache is bypassed while reversible terrain is pending so newly appeared geometry is not hidden. Atomic construction jump/landing, breach settlement, and committed opening-fall phases remain fenced by their existing top-of-tick returns.
- Required regression `newlyViableParkourRetiresPendingConstructionBeforeMutation` intercepts a live bridge `WINDUP`, opens a parkour-only canopy continuation, and checks the first admitted fresh probe. The final run logged `probe=FAILED`, `TraversalCancel reason=autonomous-parkour-start`, then parkour `APPROACH`/`SELECTED` on the same tick with the build budget unchanged.
- Run-up collision validation now keeps the exact 2-D Minkowski obstacle sweep but computes body Y from the real support shapes physically under Named's footprint at each path interval. This fixes reachable rising/descending half-block transitions without letting a stair's logical cell raise the body before its high tread is actually overlapped. RED receipts: the corrected rising local-height fixture produced exactly 1 required failure out of 269 tests before its owner fix; the descending diagonal straddle fixture produced exactly 1 required failure out of 270; the partial-shape stair fixture produced exactly 1 required failure out of 271. The final shape-aware implementation passes all three plus the earlier thin-obstacle and slab-to-block regressions.
- Independent support-interval review confirmed the final rule: exact horizontal obstacle clipping, support intervals derived only from collision boxes whose absolute top equals the resolved stand surface, and the maximum stand height among simultaneously overlapped real supports. No tolerance widening or safety relaxation was added.
- One intermediate required GameTest failure in the existing sealed-oak-funnel targeting fixture was investigated read-only. The run-up changes execute after vanilla fresh-path classification and could not cause its `probe=USABLE` first transition; the unchanged test passed repeated reruns, including both final release gates. No production change was made for that one-off fixture/timing result.
- Final validation on the exact deployed source: full JUnit **490/490** with 0 failures/errors/skips; Semgrep 1.178.0 `--config auto` on the five production parkour AI files **0 findings**; `git diff --check` clean; standalone required GameTests **271/271** (`BUILD SUCCESSFUL` in 1m53s); final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 2m15s and again passed all **271/271** required GameTests while rebuilding/remapping from scratch.
- Final remapped JAR: `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`, 742,765 bytes. The replaced installed SHA was `EF422A92EEFF715038A0258C5BB0F76334CF213823A9D6E90318BB51B2DEC5AC`. Backup: `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261002-161353622-crossed-nomad-0.1.0.jar`; its SHA-256 was verified exactly equal to the replaced artifact. Installed SHA-256 now equals `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`, installed size is 742,765 bytes, and exactly one active `crossed-nomad*.jar` remains.
- Post-deploy Prism smoke launched the `crossed` instance against that exact installed JAR. Fresh `latest.log` recorded `crossed_nomad 0.1.0`, `Initializing Crossed Nomad client`, and `crossed_nomad` in the resource manager. The only matching exception text was an unrelated Sodium-options class warning; there was no Crossed mod-load error. The smoke Minecraft and Prism processes were then closed cleanly.

### 2026-10-02 parkour quality pass (Claude Code; source/tests only, NOT deployed)

Worked on the existing dirty pursuit tree from installed `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`; nothing was reset/stashed and the malformed untracked `C.../` path was untouched. No JAR was built for deployment or installed; CoS owns review and deployment of this pass.

Four first-wrong-transition defects were reproduced RED, fixed at the owning logic, and proven GREEN:

- **Planner root/node budget starvation** (`AutonomousParkourPlanner.Search.Expansion`): in a layered canopy more than 24 closer lower landings consumed every root corridor check, so the only elevated staging hop was never validated and a 2-block drop was authorized under a level target (RED: route `(1,10,0)->(5,8,0)`, exactly 24 checks). The symmetric case (many blocked canopy landings) starved the only viable drop and returned no route. While the target is level/higher, non-descending and descending landing hypotheses now alternate for the same unchanged per-node check budget. Regressions: `denseLowerCanopyCannotStarveRootBudgetBeforeElevatedStagingIsValidated`, `blockedElevatedLandingsCannotStarveTheOnlyViableDropUnderALevelTarget`; inverse `lowerTargetDoesNotReserveRootChecksForElevatedLandings`.
- **Deliberate-descent run-up thrash** (`ParkourRouteCommitment.reconsiderActiveRunUp`): a descent the planner chose while the target was already level (no bounded elevated continuation) was invalidated with `REPLAN reason=elevation` on the first APPROACH tick, re-selected, and invalidated again every tick, so Named never took off. RED GameTest receipts: `SELECTED -> REPLAN elevation phase=APPROACH -> SELECTED` on consecutive ticks. The elevation reconsideration now fires only when the target has risen to the crown since the route was planned. Regressions: JUnit `plannedDescentUnderALevelTargetIsNotReinvalidatedDuringItsOwnRunUp`, required GameTest `namedCrewCommitsToDeliberateDescentUnderLevelTargetWithoutRunUpThrash`.
- **Run-up across a reachable half-block step-down aborted** (two consecutive transitions): (a) live `isParkourRunUpClear` seeded support cells only from the actor's center cell, so while the footprint still rested on the higher block behind, the exact sweep placed the body at slab height inside that block (ABORT 4 ticks into the run-up); (b) after (a), replay judged the 0.5 free fall against the last grounded floor (ABORT at the third fall tick, `vy=-0.304`). Fixes: live run-up validation also treats safe same-level stand cells under the current footprint (step-reachable from the path) as proven support; the goal now passes the lowest world-proven support of the remaining clear run-up to `PlayerParkourReplay.tick`, whose fall tolerance uses `min(grounded floor, proven support)`. Unproven callers keep the old contract. Regressions: required GameTest `namedCrewRunUpSurvivesReachableHalfBlockStepDown`; JUnit `airborneHalfBlockStepDownOntoProvenRunUpSupportIsNotAFall`, `fallBelowTheProvenRunUpSupportStillAborts`, `unprovenStepDownKeepsTheGroundedFloorTolerance`.
- **Thin-support run-up triggered a premature vanilla jump** (`CrossedTraversalGoal.steerParkourRunUp`): the run-up steered to the logical feet-cell Y; on carpet-height support that target sits ~0.94 above the real surface, so vanilla `MoveControl` jumped ~0.5 block before the takeoff edge with no replay TAKEOFF. The run-up now steers at the launch's real surface height (identical for full blocks). Regression: required GameTest `namedCrewRunUpOnThinSupportDoesNotTriggerPrematureVanillaJump`.

Validation on the final source: full JUnit **497/497** (0 failures/errors/skips); final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 1m50s with all **274/274** required GameTests (271 previous + 3 new); Semgrep 1.178.0 `--config auto` on the five production parkour AI files **0 findings / 0 errors**; `git diff --check` clean. Each new GameTest was observed RED in a full required run before its fix (exactly 1 required failure each); the planner and commitment JUnit regressions were observed RED before their fixes.

Recorded, intentionally not changed (need CoS/user decision or in-world evidence):

- while a reversible terrain task is pending, the failed-plan cache is bypassed and exact terrain work probes every tick, so a full bounded parkour search can run on every grounded tick of construction (deliberate earlier trade-off for immediate detection of newly viable parkour)
- `isParkourLinkPhysicallyValid` simulates constant 0.48 b/t horizontal speed that arrives early then drops vertically; vanilla 1.21.1 applies takeoff-tick ground friction (0.546 on leaves) and 0.91/tick air drag, so the validated swept volume differs from the real arc
- demonstrated player links still preempt a retained autonomous route and are not subject to the elevated-continuation rule (unchanged policy)

### 2026-10-03 00:06 parkour follow-up fixes and deployment (user-directed)

The user asked Claude Code to fix the four open items from the 2026-10-02 pass and then deploy. Each item was reproduced RED (in-world where relevant) before its owner-level fix:

- **Elevation re-plan baseline per hop** (`ParkourRouteCommitment`): the run-up elevation re-check now compares against the target height when the *active hop* was decided (route commit for the first hop, `onHopStarted(now, target)` for retained hops) instead of the route-level plan target. Regression: `targetRisingAfterARetainedDescentWasAcceptedReplansItsRunUp`.
- **Demonstrated jumps vs autonomous route intent** (`CrossedTraversalGoal.tryStartParkourReplay`): order is now retained autonomous hop (no fresh search) -> demonstrated jumps -> fresh planning -> deferred demonstrated descents. A demonstrated jump that descends while the predicted player is level/higher is deferred behind Named's own planning (same rule as autonomous routes). Required GameTests: `demonstratedDescentDoesNotPreemptElevatedContinuationUnderLevelTarget` (RED: replayed drop to the lower crown), `retainedAutonomousRouteContinuesBeforeUnrelatedDemonstratedLink` (RED: TAKEOFF onto a side crown with no SELECTED right after hop-1 COMPLETE). JUnit `demonstratedDescentIsDeferredOnlyWhileThePlayerIsLevelOrHigher`.
- **Search cost during construction**: new `util.ParkourTerrainRevision` records per-chunk-section block-change revisions via `ServerWorldParkourTerrainRevisionMixin` (HEAD of `ServerWorld.onBlockChanged`; entries dropped on chunk unload). A failed parkour search now remembers the revision and loaded-chunk count of the region it actually probed and is reused only while those are unchanged (plus the existing 10-tick/2-block keys). The pending-terrain cache bypass was removed. Required GameTests: `unchangedGeometryDoesNotRepeatParkourSearchEveryConstructionTick` (RED: 24 searches in a 60-tick construction window, allowed 14) and `serverBlockChangesAdvanceParkourTerrainRevisionOnlyWhereTheyHappen`; the existing `newlyViableParkourRetiresPendingConstructionBeforeMutation` contract stayed green. JUnit `ParkourTerrainRevisionTest` (3).
- **Jump validation uses vanilla-faithful motion** (`CrossedTraversalGoal.simulateParkourJump`, used by `isParkourLinkPhysicallyValid`): replaces the constant-speed arc with Named's real 1.21.1 order (replay velocity + MoveControl input, jump, 0.98 forward damping, ground input/friction on the takeoff tick, 0.02 air input and 0.91 drag after, vanilla block collision on Named's real box, head bump zeroes only vertical velocity, airborne side contact zeroes only that component). Acceptance mirrors replay COMPLETE (`PlayerParkourReplay.touchdownCompletes`). Six required sim-vs-reality GameTests compare predicted and real touchdown (level 3, level 4 run-up, -2 drop, +1 rise, diagonal, and a branch just past the crown edge) within 0.25 blocks / 1 tick. Required GameTest `namedCrewTakesFourCellJumpUnderBranchAboveLandingEdge` was RED on the old arc (rejected a clear jump; Named began PLACE_BRIDGE). An offline model's claim that the old arc approved a head-bump fall was disproven in-world (the real jump lands) and was not used as evidence.
- Consequence: two mixed-roof terrain fixtures now see Named bridge two cells and cross the last open cell under their feet+2 ceiling with a real head-bump hop (one fewer support). Their `supports >= 7` floor now also accepts exactly 6 only when that cell stayed open and Named made an autonomous parkour start; every structural support assertion is unchanged.
- Flake observed once: `descendingDiagonalRunUpKeepsHigherSupportUntilCleared` failed in one run with an unchanged code path and passed on every later run (arena-isolation flake class).

Validation on the deployed source: full JUnit **502/502**; final `clean build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL** in 4m10s with all **285/285** required GameTests; Semgrep 1.178.0 `--config auto` on the 8 changed production files **0 findings / 0 errors**; `git diff --check` clean.

Deployment: remapped JAR `build/libs/crossed-nomad-0.1.0.jar`, **753,284 bytes**, SHA-256 `43EE76866CC521CCA9118F2898C4FB1799B8D1CDA11297420C076718045D9E66`. Replaced active SHA-256 `B731F677D99D576F50DE07D1802E5D938BAA8A92708453A556C0348BD0276304`; backup `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261003-000609727-crossed-nomad-0.1.0.jar` verified equal to that hash. Installed hash equals the build and exactly one active `crossed-nomad*.jar` remains. No Minecraft client was running during the swap. No live gameplay with this build has been observed yet.

### 2026-10-04 live canopy acceptance of the 43EE7686 deployment

- Preserved and pushed the previously uncommitted milestone before live testing. Source/tests/resources are commit `8f32871` (`Preserve Crossed movement and parkour milestone`), movement/deployment documentation is `5034b8b`, and external-agent workflow documentation is `06bf2be`. The malformed untracked `C.../` path remains local and untouched.
- Verified the live Prism process was the `crossed` instance and that its installed JAR still matched SHA-256 `43EE76866CC521CCA9118F2898C4FB1799B8D1CDA11297420C076718045D9E66`, 753,284 bytes.
- Clean acceptance fixture: eight separate 7x5 persistent-oak-leaf crowns at one common height, each separated by one unsupported air column. The player started four crowns ahead, moved east across the remaining crowns without attacking, and stayed on the final crown. A single terrain-debug-tagged Named Crossed began on crown one and pursued across the full chain.
- The clean run showed no canopy defect. Named used physical autonomous parkour repeatedly, reached the player on the final crown, and never started construction or breach work. Representative receipts were: `SELECTED` tick 48413 -> `TAKEOFF` 48422 -> `COMPLETE` 48434; `SELECTED` 48444 -> `TAKEOFF` 48453 -> `COMPLETE` 48465; `SELECTED` 48475 -> `TAKEOFF` 48482 -> `COMPLETE` 48494; later hops likewise completed through the final `SELECTED` tick 48675 -> `TAKEOFF` 48684 -> `COMPLETE` 48696 at `1054,121,1002`. No `ABORT` was observed in the accepted route, and the terrain receipts remained `constructionStarts=0 breachStarts=0`.
- The player was still on the final canopy at the post-run position check, approximately `1054.986,121.0,1002.513`. Because the accepted run contained no wrong transition, no Claude Code defect brief was created.
- Local acceptance evidence is retained as `Crossed Nomad canopy acceptance FINAL2 2026-10-04 0216.mp4` (60.000 s, 235,438 bytes, SHA-256 `0A127727F3487A6D4869AD4E29B580B4779A6D0E2010DF6164C80480DDE1C205`) and a frozen copy of that run's `latest.log` (466,290 bytes, SHA-256 `90F94CED2C90711371613FCEB4C9D5DE3A66B3BEDCDC7D6F84BEC27C10155196`). Runtime videos/logs remain local and are not committed.
- Next useful live stress topology: irregular crowns with a diagonal cutback and thin/partial supports. If that remains clean, stress a stale demonstrated link against a still-valid autonomous continuation.
- Revisited the one-off `descendingDiagonalRunUpKeepsHigherSupportUntilCleared` flake. Current evidence does not justify fixture-isolation changes: it has a unique batch ID, is an immediate deterministic reflective geometry assertion with no tick timing, and its x/z footprint and collision sweep sit well inside the explicit-air 32x16x16 `large_empty` template. It failed once and passed every rerun. If it recurs, first instrument the exact unexpected collision block/state and sampled support map before changing the fixture or production behavior.

### 2026-10-04 P1 HostileEntity base migration deployment and same-world acceptance

- Promoted the already-reviewed P1 source from the final zombie-based `43EE7686...` deployment to the Crossed-owned base: `Crossed extends HostileEntity`, `AbstractCrossedEntity` is gone, and the client uses the Crossed-owned `BipedEntityModel`/model layers rather than zombie model types. Crossed explicitly retains its archetype equipment/enchantment initialization and loot-pickup policy while zombie-only door-breaking, reinforcement/stat modifiers, baby/jockey state, drowned conversion state, seasonal equipment, fire-on-hit, zombie sounds, and related zombie subsystem behavior are absent.
- Exact pre-deploy gate on the installed source candidate: `.\gradlew.bat clean build --no-daemon --console=plain --max-workers=2` -> **BUILD SUCCESSFUL in 3m28s**; JUnit **502/502** with 0 failures/errors/skips; required GameTests **293/293**; `git diff --check` clean. Remapped candidate `build/libs/crossed-nomad-0.1.0.jar` was **759,028 bytes**, SHA-256 `459CC8CE7587E4186FE5FC7DC2626A103D75F7E2A5F87E5D625C87F7D2EC2C1F`.
- Before replacement, launched the still-installed zombie-based `43EE76866CC521CCA9118F2898C4FB1799B8D1CDA11297420C076718045D9E66` build and created a real migration fixture in `New World (66)`: one persistent tagged Scattered/Pack/Hunter/Named Crossed with distinct health 11/12/13/14. Their old saved data visibly contained zombie-only `IsBaby`, `CanBreakDoors`, `InWaterTime`, and `DrownedConversionTime` fields.
- Replaced JAR backup: `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261004-124156107-crossed-nomad-0.1.0.jar`, SHA-256 verified equal to the replaced `43EE7686...` artifact. Installed/build SHA-256 now both equal `459CC8CE7587E4186FE5FC7DC2626A103D75F7E2A5F87E5D625C87F7D2EC2C1F`; installed size is 759,028 bytes and exactly one active `crossed-nomad*.jar` remains.
- First same-world load under the new base preserved every marker's exact UUID, archetype/tag, health, build budget and Crossed state. Scattered remained UUID `[-180150638,-671003319,-1838713648,-751870692]` / health 11; Pack `[1430461488,-169197539,-1336156969,1329790258]` / health 12; Hunter `[-1507708602,-1167899574,-1116285169,444217767]` / health 13; Named `[-1330560064,535316228,-1922064259,607215459]` / health 14. The zombie-only `IsBaby`, `CanBreakDoors`, `InWaterTime`, and `DrownedConversionTime` fields were absent from the new serialization.
- Saved and quit under the migrated build, reopened `New World (66)` a second time, and re-read all four marker UUIDs. Every UUID still matched the original old-JAR entity, proving the conversion survives a new-format save/reload cycle rather than only loading transiently. The new client/renderer loaded normally without a Crossed mod-load failure.
- Minecraft was cleanly saved and closed after acceptance. P1 is complete and deployed; P2 (`CrossedMotionModel` extraction with no intended gameplay change) is now unblocked.

### 2026-10-04 P2 CrossedMotionModel extraction and deployment

- P2 is complete as a behavior-neutral ownership extraction. New `CrossedMotionModel` now owns the deployed parkour jump simulator, commanded-speed floor, horizontal takeoff seed/limits, horizontal reach envelope, jump-velocity calculation, and the immutable scalar motion profile used by prediction. `CrossedTraversalGoal` remains the sole purposeful movement authority and calls the model for physical link validation and live takeoff inputs. `PlayerParkourReplay` retains its bounded replay/timing state, takeoff-edge geometry, and touchdown decision state, but no longer owns an independent horizontal takeoff/reach formula.
- No sprint jump, climb, hang, mantle, controlled drop, teleport/snapping, planner-priority/budget change, client tracking, animation work, or base-class work was introduced. `AutonomousParkourPlanner`, `ParkourRouteCommitment`, and `PursuitTargetPredictor` have no P2 diff. The six existing simulator-vs-real fixtures keep their original geometry and acceptance tolerances (XZ <= 0.25, Y <= 0.05, tick delta <= 1), and `namedCrewTakesFourCellJumpUnderBranchAboveLandingEdge` remains unchanged.
- RED-first receipt: before the production model existed, `compileGameTestJava` failed with 12 expected `cannot find symbol` errors for `CrossedMotionModel`. The direct model tests added for P2 are `motionModelAcceptsClearArcAndRejectsCollisionBlockedTwin` and `motionModelPredictionDoesNotMutateNamedOrWorld`; the purity fixture starts from live non-idle navigation/MoveControl state and verifies actor motion state, sprint/on-ground/yaw/pitch/movement speed, build budget, navigation path/target/request revision, MoveControl target/speed, and the fixture blocks are unchanged by prediction.
- Validation on the exact deployed source: full JUnit **502/502** with 0 failures/errors/skips; standalone required GameTests **295/295**; Semgrep 1.178.0 `--config auto --error` on the three changed production AI files **0 findings**; `git diff --check` clean; final `.\gradlew.bat clean build --no-daemon --console=plain --max-workers=2` exited 0 and again passed all **295/295** required GameTests. An earlier intermediate full GameTest invocation reproduced the previously recorded one-off `descendingDiagonalRunUpKeepsHigherSupportUntilCleared` arena/geometry flake as the only failure (294/295); diagnostic-only failure-description instrumentation was added without changing its assertion or production behavior, and both the immediate full rerun and final clean-build run passed it unchanged.
- Independent CoS review against `ee8f75a` found no P2 behavior-neutrality blocker: the simulator's numerical constants and update order remain equivalent, prediction and live execution share the model-owned horizontal takeoff seed and commanded-speed floor, touchdown resolution/acceptance is equivalent, no duplicate horizontal physics owner remains, and there is no planner-policy scope expansion.
- Deployment replaced P1 SHA-256 `459CC8CE7587E4186FE5FC7DC2626A103D75F7E2A5F87E5D625C87F7D2EC2C1F` with the exact tested remapped `build/libs/crossed-nomad-0.1.0.jar`, **766,068 bytes**, SHA-256 `AC47C676990AD7B65EB06F10BC27BFD53ED82943BECE7F8539D766FA031EE37E`. Backup `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261004-133829389-crossed-nomad-0.1.0.jar` was hash-verified equal to the replaced P1 artifact. Post-copy verification found exactly one active `crossed-nomad*.jar`, with installed hash equal to the tested candidate.
- Live client smoke launched the real Prism `crossed` instance under Fabric Loader 0.19.5. The deployed build logged both `Initializing Crossed Nomad` and `Initializing Crossed Nomad client`, completed resource/renderer startup, and reached the normal client state. A background Mod Menu update-checker `ConcurrentModificationException` was unrelated to Crossed and did not stop startup. Because another game was foreground, no controls were stolen to re-drive an in-world fixture; representative parkour, collision/touchdown fidelity, and the branch/no-construction behavior were instead exercised in both green 295-test runtime gates immediately before deployment. Minecraft was then closed cleanly (`Stopping!`) and the installed JAR remained SHA-256 `AC47C676...EE37E` with active count 1.
- Expected player-visible difference from the prior P1 build: **none**. Jumps, takeoff momentum, collision/touchdown decisions, and planner priorities are intended to feel identical. The practical change is architectural: prediction and execution now have one Crossed-owned physics source of truth so later movement phases can extend it without two formulas drifting apart.

### 2026-10-04 P2 post-deployment Claude review/polish candidate (validated, not deployed)

- Claude Opus 5.5 reviewed the deployed P2 extraction with bounded Sonnet 5.5 physics/test reviewers and produced a P2-only candidate. The candidate centralizes the duplicated parkour stand-resolution/safety helpers in `CrossedMotionModel`, removes unused `MotionProfile` fields (`commandedSpeed`, `headingX`, `headingZ`, `sprinting`), leaves prediction arithmetic/planner policy unchanged, and strengthens direct model/purity/collision regression coverage. `PlayerParkourReplay` has formatting-only production changes.
- Independent CoS validation on the uncommitted candidate: focused JUnit passed; full JUnit **507/507** with 0 failures/errors/skips; standalone required GameTests **295/295**; Semgrep 1.178.0 `--config auto --error` on the three changed production files reports **0 findings**; `git diff --check` is clean; final `.\gradlew.bat clean build --no-daemon --console=plain --max-workers=2` exited 0 in **4m31s** and again passed all **295/295** required GameTests.
- Final diff review found no numerical/update-order drift, no new movement/planner/construction policy, and no change to the six simulator-vs-real fixture tolerances or `namedCrewTakesFourCellJumpUnderBranchAboveLandingEdge`. The candidate is **not staged, committed, pushed, installed, or deployed**; the installed Prism artifact remains the previously deployed `c47aac0` P2 build until the user explicitly authorizes a new deployment.

### 2026-10-06 P3 sprint parkour hardening and deployment

- The previously validated P2 polish candidate is now included with P3 sprint parkour. P3 adds a physical `SPRINT` jump kind for level/drop links beyond the ordinary four-block envelope and up to the bounded 4.5-block envelope. Sprint reach requires a proven extended run-up. Prediction uses vanilla's sprint speed modifier and jump impulse without mutating the actor; live replay owns the actual sprint state only for the committed sprint link and clears the state on COMPLETE, ABORT, target loss, goal stop, or replay reset. Ordinary parkour remains preferred when it already supplies a good route.
- CoS found one planner-policy defect during this pass: `planRouteOrdinaryFirst` could accept a lower ordinary drop under a level/higher player before asking whether sprint reach exposed a bounded all-elevated continuation. RED JUnit `sprintContinuationPreservesCanopyHeightBeforeOrdinaryDropUnderLevelTarget` reproduced the first wrong transition: ordinary-only search selected the drop, sprint-enabled search found a two-hop same-height continuation, and the wrapper still returned the drop. The owner fix checks sprint reach before authorizing that descent and selects it only when the sprint route has at least two hops and every landing stays at/above launch height. Negative control `isolatedSprintLandingDoesNotReplaceOrdinaryDropUnderLevelTarget` keeps the ordinary drop when sprint reach offers only one isolated high landing.
- Required GameTest `sprintContinuationBeatsOrdinaryDropUnderLevelTarget` covers the same policy in-world: a physically valid ordinary lower fallback exists, but a 4x2 sprint edge plus a second same-height hop preserves the canopy. It requires the sprint landing as the first replay, no construction/breach or build-budget use, no grounded drop below crown height, and continuation onto the second elevated hop.
- Final validation on the deployed source: full JUnit **517/517** with 0 failures/errors/skips; standalone required GameTests **305/305**; Semgrep 1.178.0 `--config auto --error` on `AutonomousParkourPlanner`, `CrossedMotionModel`, `CrossedTraversalGoal`, and `PlayerParkourReplay` **0 findings**; `git diff --check` clean; final `.\gradlew.bat clean build --no-daemon --console=plain --max-workers=2` exited 0 in **2m38s** and again passed all **305/305** required GameTests. The malformed untracked `C.../` path remained untouched.
- Deployment used remapped `build/libs/crossed-nomad-0.1.0.jar`, **770,748 bytes**, SHA-256 `6C176B7196215FEA001443169F3D3CB0DE433E9346165F9840D095F3C948D65B`. It replaced installed P2 SHA-256 `AC47C676990AD7B65EB06F10BC27BFD53ED82943BECE7F8539D766FA031EE37E`. Backup `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261006-225125911-crossed-nomad-0.1.0.jar` was verified equal to the old hash. Post-copy installed SHA-256 equals the tested build and exactly one active `crossed-nomad*.jar` remains. No Minecraft client was running during the swap.

### 2026-10-07 momentum-preserving parkour flow + movement-kit deployment

- Continued the Universal-Modder-driven movement/parkour pass without resetting the intentionally dirty pursuit tree; the malformed untracked `C.../` path was left untouched.
- Parkour takeoff now preserves Named's real run-up momentum when the shared `CrossedMotionModel` proves that live velocity safely completes the committed landing. If that proof fails, execution keeps the previously proven assisted takeoff seed, so the change is an upgrade path rather than a replacement of the stable fallback.
- A full terrain A/B exposed a real low-ceiling regression: the simulator could certify about 0.16 blocks/tick of live horizontal momentum on a short mixed-roof hop even though the real mob immediately struck the ceiling and fell. `JumpPrediction` now records both any head bump and the narrower `takeoffHeadBump`; live momentum is rejected only for an immediate takeoff head bump. A harmless overhang brush later in an otherwise-valid arc may still preserve momentum.
- Required regression coverage now distinguishes the two cases in `motionModelAcceptsClearArcAndRejectsCollisionBlockedTwin`: a 0.44 eastbound run-up that lands after a later overhang brush keeps momentum, while the reproduced low-ceiling 0.163 hop must fall back to the established assisted seed. The two mixed-roof/tower terrain fixtures that initially regressed are green with this rule.
- Final validation on the deployed source: full JUnit **522/522** with 0 failures/errors/skips; Semgrep **0 findings / 0 errors**; `git diff --check` clean; required GameTests **311/311** in the standalone release gate and again **311/311** inside a from-scratch `clean build`; final clean build **BUILD SUCCESSFUL**.
- Final remapped JAR: `build/libs/crossed-nomad-0.1.0.jar`, **785,896 bytes**, SHA-256 `73391750B8459052739968665162630699E95807A3B438D561934413874B8426`.
- Deployment replaced installed SHA-256 `850758A7B798E2B6DFC53F0F13490617E6EB7A3D6D2B465F82D45E58BC506CA9`. Backup: `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\minecraft\mods\backups\20261007-120754147\crossed-nomad-0.1.0.jar`. Installed SHA-256 was verified byte-for-byte equal to the tested build.
- Post-deploy Prism smoke launched the real `crossed` instance. Fresh `latest.log` recorded `crossed_nomad 0.1.0`, `Initializing Crossed Nomad`, `Initializing Crossed Nomad client`, and normal resource/render startup. The Sodium options GUI ClassNotFound warning was unrelated and non-fatal. No Crossed crash, mixin failure, or mod-load failure occurred. The smoke Java/Prism processes were then closed.

### 2026-11-07 Named Crew elevated pursuit R4c and local deployment

- Starting evidence: `build/pursuit-optimization-live-20261105/run/forest-five-seeds-20261105/advanced-autonomous-20261107/RESULTS-AND-FAILURES.md`; original natural dark-forest sustained canopy runner had only **6.9%** samples within six blocks, mountain forest **86.0%**, and birch-gap forest **69.6%**. The central defect was a completed physical `PLACE_STEP`/`PILLAR_UP` followed immediately by a new incomplete downhill vanilla path despite the player remaining on the canopy. The initially strengthened required moving-canopy `PLACE_STEP` GameTest was repaired and retains exact construction, budget and physical step-stand arrival checks.
- R1 safely retained already initialized cardinal step windup across bounded same-live-player drift. R4/R4b added a **40-tick** short, still-safe, owned vanilla continuation toward the *exact already constructed stand*, verifying installed path ownership, loaded cobblestone support, unchanged target/objective and physical navigation; it also vetoes certain newly descending, non-reaching partial paths after a real ascent, without superseding complete safe vanilla paths. A later focused RED→GREEN regression caught a subtle first wrong transition: grounding at the newly built stand's **Y height but in the adjacent cell** prematurely retired the safe exact route. Final **R4c** retains it only while adjacent and within the bounded geometry/time, retiring when physically at the exact stand. No teleportation or relaxed terrain mutation authority.
- Controlled isolated 1 Named / 1 physically moving fake Survival player natural-world replays (all valid): R4c dark seed `-90855147` 50sec **30.3% near-six** (76/251 leaf observations), max ascent +8.25Y, nearest 0.50, 3 `FOLLOW_BUILT_STEP`; mountain seed `424242` 50sec **90.8% near-six** (228/251), max ascent +5.25Y; birch gap seed `7451921` 45sec **77.9% near-six** (314/403), max ascent +9.25Y. Birch trial reports 9 **runner** unsupported-gap crossings; this does **not** establish mob unsupported-gap jump capability. Natural routes varied slightly per run, so these are meaningful but not identical-run causal measurements. Original R4b dark replay was **36.1%** (84/233), and is also preserved; one replay cannot rank R4b against R4c universally. Current dark 30.3% still means ascent latency remains a substantial pursuit bottleneck.
- Disproved and reverted experimental variants without resetting unrelated dirty source: R2 lower partial hold dark **2.4%**, R3 blanket one-node rejection **0.0%**, R5b broader early-drop veto with adjacent-stand fix **16.2%** dark, R4d strict completed-step cardinal direction veto **1.2%** dark (0 completed-step follows, 163 `NO_ROUTE` events). The latter passed all 363 GameTests but failed live pursuit, proving why live terrain A/B was essential. Final main `CrossedTraversalGoal.java` SHA-256 `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F` matches `build/pursuit-optimization-live-20261105/source-backup-R4c-before-R4d-20261107/src/main/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.java` byte-for-byte. All old run logs, result.json, worlds and source snapshots are preserved under the ignored `build/` workspace.
- **Final exact-source validation**: `.\gradlew.bat build --no-daemon --console=plain --max-workers=2` **BUILD SUCCESSFUL in 3m32s**; **619/619 JUnit tests** (0 failures/errors/skips); **363/363 required Minecraft GameTests**; `git diff --check` clean. Full log `build/ascent-r4c-final-full.log`. No parallel user localhost server or unrelated workspace cleanup was performed.
- **Prism deployment**: deployed remapped `build/libs/crossed-nomad-0.1.0.jar`, **905,087 bytes**, SHA-256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`. Replaced prior active SHA-256 `B8D32350843FD012AC0ADBFED071A95BBC3292D1870B527651EAFD3BAB1A8EA0` (902,609 bytes), backed up with old hash verified at `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261107-131904140-crossed-nomad-0.1.0.jar`. Installed SHA-256 matches build artifact, exactly **one** `crossed-nomad*.jar` active in `crossed/minecraft/mods`. Prism `crossed` client process was not running during replacement. A post-deployment interactive-client smoke test was **not** performed; game server/GameTests and physical isolated natural-world trials passed before deployment.
- Follow-up priority if pursuit optimization continues: shorten time to first safe high crown stand and reduce repeated low partial path requests in the difficult dark forest, while retaining complete safe vanilla path priority, exact terrain/action permission checks and owner revisions; do not reintroduce R5b/R4d on JUnit evidence alone.

### 2026-11-07 evening continuation: 395 physical GameTests, no new production deployment

- Resumed the 30 distinct new autonomous Named pursuit GameTests (15 ground, 15 canopy, 693 timed physical observations), plus independent 31st late physical gate escape/reinterception case. Worker-8 finished the separate 32nd required **real built-step** GameTest in `src/gametest/java/com/branrod/crossednomad/gametest/NamedCrewBuiltStepHeightRetentionGameTests.java`, SHA256 `81709A5B192922ECDCCDEAAD5CCA430538AB33746841F4DFA44A822D86D5C219`. First two RED runs had invalid upper-route fixture coordinates; third RED unnecessarily required a non-existent lower-only natural partial. New genuine control permits safe complete down-up, but never mislabels a missing dark-style first-down/higher-terminal partial as covered.
- The **fourth full real Minecraft run** `build/pursuit31-built-step-fourth-physical-gametest.log` SHA256 `2DAE7ED4721A7FB31A24B7C673F45E8A6DAE52554ED1FF2A9D8334932854DB43`: **395/395 required PASS**, `BUILD SUCCESSFUL in 4m53s`, physical cobble placed t54, landed on new step t61, supported +2Y ascent t90, real grounded closing 5.055→2.968 blocks, separate complete down-up physical control PASS t127. `lowerFirstHigher=0` remains a **missing A2 t609 competition witness**, not an implicit victory. Parser `tools/pursuit30-evidence.ps1` produced `build/pursuit31-evidence-physical-fourth-green/`: original **30/30 PASS**, all 693 traces, separate per-case JSON/CSV, no UNKNOWN or invalid.
- Fresh `--rerun-tasks` JUnit: **627/627 pass, 0 failure/error/skip**, confirmed in 62 XML suites; log `build/pursuit31-full-junit-physical-green-nov07.log` SHA256 `509D489FA8DC9398ACE0D039EE48112505C365CAEC30744C7AEE8F0D2AF28107`. Added repeatable `tools/pursuit30-trajectory-audit.ps1` SHA256 `D10586CE731A65E7CAF639D4F6CC8DF7FE2EBEB4143315D549F028668EA81864`: independently checks all 693 trace coordinates/distances/order/support/identity in both fifth and fourth-green runs, **0 failures**; explicitly warns `CLIFF_SWITCHBACK` t40 grounded flag before foot-support shape during a bounded verified 1-block descent. Twelve ground cases end in valid stationary melee contact; only independent 31st proves late escape/reinterception. Latest audit `build/pursuit31-audit-693-full395.json` SHA256 `3E88ED220B4802BCB0BBFAD80D47541FD7222FF4328673517F05D23234E6DD67`.
- Finished exact-R4c upper-route candidate natural A1: dark seed -90855147 50sec **89/247=36.0%**, mountain seed 424242 50sec **213/245=86.9%**, birch-gap seed 7451921 45sec **256/394=65.0%** with genuine `-ChallengeGap` and seven **runner** air-gap crossings. Compared with R4c dark fresh 115/251 45.8% (older 76/251 30.3%), mountain 228/251 90.8%, birch challenge 314/403 77.9%. Critically new `UPPER_SAFE_COMPLETE_STEP` action triggered **zero** times in all three; no justified performance benefit. Current clone Goal source SHA256 `FD4909FE30BEA17AFBA0C8CF6EC2705AC066640CC364F0C3CA255ADF2AA8C89A` compiled before these trials; restored `run/server.properties` SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90` and ports 25672/25673 were free.
- Independent `javap` audit found the only valid airborne-hop A1 used the **older loose compiled boolean predicate**, not strict current source SHA256 `DD6FD4CCC9BAC56DC77B9DF580CD1D17040077C7400B64D577A956D3BE80BB88`. A1 near-six 89/249=35.7% and exactly matched the R4c first uphill hop landing pose/velocity despite extra owner-retention events. No claim that the strict source was ever physically tested; no performance advantage or provenance-safe JumpControl guarantee. Do not deploy it.
- **Release decision: remain on exact previously installed R4c.** Prism instance `crossed` has exactly one active `crossed-nomad-0.1.0.jar`, 905087 bytes SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`. Preserve dirty main Goal SHA256 `E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119`, separate certified R4c Goal source reference SHA256 `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`, and all unrelated dirty/untracked source, strange `C.../` folder, worlds, localhost user server at 25565 and backups. Neither candidate passed RED real t609, comparable replicated dark advantage, full exact-source safety/64-Named throughput, or final release gates, so **no new remap, install or Prism modifications**. See `docs/PURSUIT30_AUTONOMOUS_ACCEPTANCE_2026-11-07.md` for per-case receipts, benchmark table, and unresolved negative controls.
### 2026-11-07 late: exact-R4c strict RED and isolated mixed candidate (not released)

- The independently isolated exact-R4c reference `build/pursuit30-r4c-traversal-reference.java` (SHA256 `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`) reproduced the physical lower-FIRST/higher-TERMINAL strict A2 failure: 397/398 required GameTests passed, one strict real RED, in `build/pursuit31-r4c-fresh-paired-20261107/build/r4c-exact-398-physical-baseline-gametest.log`. This does not invalidate the original 30/30 pursuit cases.
- The experimental upper3d isolated candidate did exercise a complete supported upper route in the strict physical fixture and passed it; diagnostic reflection verified branch activation. However repeated dark-forest natural trials had 178/253 (70.4%) and 7/251 (2.8%) near-six samples, **zero** natural upper-route events with debug enabled. No proven reproducible causal advantage; no release.
- The exact-R4c-derived mixed down-up commitment candidate `build/pursuit31-mixed-downup-commit-r4c-20261108` Goal SHA256 `21E837B1D5843278CDC329C69645715CE11B9B76DA560E28982753F335591BD2` completed focused JUnit (`build/pursuit31-mixed-candidate-third-fresh-unit.log`, successful), but the first full real 398-case run `build/mixed-downup-first-real-398-gametest.log` still has the strict A2 physical RED at tick97 after genuine placed cobblestone and supported landing. An actual valid 50-second dark run (`mixedDarkA1Nov07`) recorded near-six **5/239=2.1%**, ascent +4.25Y, closest 5.67, average/P95/P99 MSPT 9.3/23.7/43.0ms and **zero mixed-commit events** in the enabled-debug server log. Neither source-only unit success nor this natural trial proves better pursuit. Known issue: `ownsSafeMixedPostStepPartial` still assumes absolute vanilla node0/node1 anchor/descent, while admission uses current cursor; investigate before interpreting nonactivation. Further physical fixture/negative controls pending.
- Worker-8 separately added an unexecuted real pre-placement headroom-invalidation negative GameTest to `NamedCrewBuiltStepHeightRetentionGameTests.java` (source SHA256 `06E0502666ACF353984C90C1B8BF8B1F9E1F43BF35B71F9A985FD490459A1891`). **Do not claim it passed** until a full Minecraft run includes it.
- **Release remains deployed R4c**, installed Prism JAR SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`, verified unchanged. Dirty main sources, all worlds, logs, backups, tests, localhost 25565 and isolated snapshots are preserved. No replacement has passed repeated natural benefit, 64-Named performance, full negative controls or release gates.
### 2026-11-07 final expanded physical evidence: 400 tests, no replacement released

- Source-only worker-9 added `NamedCrewMixedPostStepOwnedDriftGameTests.java`, a separately registered required real-world test. Its first run exposed a test-only mismatch between absolute world time and relative GameTest ticks; fixed without lowering physical criteria, current SHA256 `B7DD8E3450961045FC000C28D23DE4186F4CF2359419FF72B0F9DEDF5BFCCB64`. Both strict A2 and new mixed drift fixture now have test-only `crossed_nomad.ground_pursuit_debug` to prove actual candidate mechanism execution.
- Corrected full isolated `runGameTest` result: **400 required, 398 passed, 2 failed**, log `build/pursuit31-mixed-downup-commit-r4c-20261108/build/mixed-downup-third-corrected-400-gametest.log`, SHA256 `4188597B792D09F0545BE463552C103C3FC9380E6A327C59C21AB2A5D708CAC7`. Exact two REDs: `physicalBuiltStandHasLowerFirstHigherPartialAndIndependentShortUpRoute` (lost supported height after lower-FIRST higher-terminal owned route) and `physicalOffcenterStepMixedOwnerSurvivesOneBlockPlayerDrift` (`RED_MIXED_OWNER_REISSUED_ON_TARGET_DRIFT` after real off-center landing, step, exact owned route, target drift and fresh probe). These are **real regression failures**, not test fixture invalidity. Other 398 tests passed, including original 30.
- Newly required physical `blockedLiveStepHeadroomCancelsUncommittedMutationAndExactOwner` **PASS**: true PLACE_STEP WINDUP at tick51, placed bedrock blocking new stand's headroom; zero stale placement/debit, original exact owner released, target still live. Source `NamedCrewBuiltStepHeightRetentionGameTests.java` SHA256 `06E0502666ACF353984C90C1B8BF8B1F9E1F43BF35B71F9A985FD490459A1891`. The identity-switch negative also passed in this 400-case run.
- Mechanism proven to activate (`MIXED_POST_STEP_COMMIT`) but selects the genuinely safe **first descending** vanilla incomplete route at strict A2 tick62; actor physically drops by tick69. Independent source review found its six-tick progress timer only refreshes on `canRetainMixedPostStepPartial`, while normal probe cadence can exceed six ticks; extending retention **alone** would preserve the bad route and is not a sound ascent fix. A safe solution requires a fresh, budgeted, independently complete upward intermediate player-relevant route, prioritizing full complete-to-player vanilla/V3/parkour, and explicit safety/ownership checks. The earlier upper3d option only proved strict fixture success, not natural advantage.
- Final decision **NO DEPLOYMENT**. Installed Prism R4c SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C` preserved; no exploratory Goal promoted. Exact 400 GameTest suite does **not** pass because the two meaningful ascent/owner regressions remain RED. Future release requires real GREEN, repeated natural dark/mountain/challenge-birch advantage, 64-Named throughput and all normal remap, hash, backup and Prism gates.

### 2026-11-08 source-locked 401-case upper-bridge acceptance (NOT released)

- Reconciled exact-R4c 398-case baseline **397 PASS / 1 strict lower-FIRST/higher-TERMINAL physical RED**, rejected mixed-owner corrected 400-case **398 PASS / 2 real RED**, and mixed 401-case **399 PASS / 2 RED** with the new independently passing removed-source-support control. No omitted GameTest was counted as passing. Exact R4c Goal reference `build/pursuit30-r4c-traversal-reference.java` SHA256 `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`.
- Developed in NEW isolated clone `build/pursuit31-upper-bridge-r4c-20261108`, only production Goal changed from exact R4c, **+317/-2 lines**, frozen SHA256 `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7`. After genuinely completed PLACE_STEP and intact loaded cobblestone, grounded AABB support and exact live target UUID/token/world, one extra vanilla search may be atomically budgeted. If fresh complete-to-player vanilla, V3, parkour and climb are unavailable and the current actionable player-partial node descends, an independently certified **complete, <=4-node, all-safe supported +1Y intermediate** can take temporary owned MOVE priority. Its owned revision, player probes, 20-tick/6-stall bounds and fresh collision checks preserve real MOVE ownership. No blanket downhill veto, fake path, UNKNOWN-to-mutation permission or destructive Git operation. Diagnostic clone `build/pursuit31-upper-bridge-diagnostic-r4c-20261108` Goal SHA256 `589A2C47136E7E5271CBD8DE227E4B4E759664D04A942502931E9274ED1D1D22` adds debug-tag-only geometry counters, compiled, but never substituted for tested candidate.
- **Exact candidate JUnit 623/623 PASS** (61 suites, fresh `--rerun-tasks`, log `build/pursuit31-upper-bridge-r4c-20261108/build/upper-bridge-third-fresh-full-junit.log` SHA256 `F265EFD639A034CEC2B18A20F4B05C58F69006B89F3AECA9BF9615364101AB51`). **Full Minecraft 401/401 required PASS**, `BUILD SUCCESSFUL in 6m12s`, log `build/pursuit31-upper-bridge-r4c-20261108/build/upper-bridge-first-401-physical-gametest.log` SHA256 `D2181C2D4EFBA43890270F9531CAAC0F7568DFDB748043E4CBB33C934F2FBDBF`. This full run included 30/30 original autonomous pursuit cases, physical late runner re-escape/reinterception, true first-down/higher-end strict A2 RED-to-GREEN, real off-center built-step/one-block player drift RED-to-GREEN (both emitted UPPER_SAFE_COMPLETE_STEP and physically reached supported +1Y/closing), complete safe vanilla down/up priority, and *real* blocked-headroom, removed-source-support/fall/lease cleanup, and live target identity negatives. Frozen built-step class SHA256 `3CCF781633359BFEA6E624D8720DF8F0608A213E6F5A0FE24EC3983186287BA3`, strict A2 `5B5BFFA659003BC4052D1BEDCAFB4ABD34D9E57CD321F4489FADE6EB33C6A3F1`, upper-bridge offcenter `B475CF457DAD71C83141B14C81F620972AA31578554BEC8DD28256D97CEF4745`.
- Original 30 independent receipts `build/pursuit31-upper-bridge-401-evidence/`: 693 ordered traces; audit JSON SHA256 `A4FDEF63D38FA7ACAB664D7DD7F112EBD8E6D16D6F7BEBD1D18B133B7433071B`, 0 failures, 1 known bounded CLIFF_SWITCHBACK t40 support/ground transient. CSV SHA256 `EB5545D2907F7199E36708862AEC98BEC9F0912AC775E2D937DD800C04EEF08A` preserves per-test near-six NUMERATOR/DENOMINATOR: total ground 5561/6515 (85.36%), canopy 5835/6705 (87.02%). Test success is not guaranteed natural close pursuit.
- Natural dark seed -90855147, 50 seconds, frozen candidate **A1 163/243 (67.1%)**, +8.25Y; **A2 0/239**, +3.0Y. BOTH had ZERO natural UPPER_SAFE_COMPLETE_STEP activations. R4c A1 1/252; another high near-six R4c run had a largely stationary fake runner (24.35 total travel), so it is not evidence of sustained moving chase. New candidate mountain 424242 A1 was INVALID_FIXTURE after 5.12s (runner stalled); new birch-gap 7451921 A1 with -ChallengeGap was INVALID_FIXTURE after 9.87s (runner fell). Exclude both. Dark post-step harmful lower reissues still occurred A1 tick336 and A2 ticks308/598. Reproducible natural superiority and actual new mechanism engagement are NOT established.
- 64-Named/one-moving-Carpet-player isolated flat-world candidate A2: all 64 alive and footY>=77, final avg/P95/P99 MSPT 16.5/37.4/69.0ms, 237 ticks/11.012s measured, source Goal SHA795A70D. Valid exact-R4c A2 after longer startup wait: all 64 alive and footY>=77, final avg/P95/P99 MSPT **10.0/21.8/26.2ms**, 240 ticks/11.099s, source Goal SHAC322BC8. Candidate 64 result `build/pursuit31-upper-bridge-r4c-20261108/run/named64-upperBridge64A2Nov08/summary-unprofiled-post.json` SHA256 `74853CABD5ABC0BFF48BC7F93452D9848BEBC66743115CE450E2AC434F938481`; R4c result `build/pursuit31-r4c-fresh-paired-20261107/run/named64-r4c64A2Nov08/summary-unprofiled-post.json` SHA256 `E19B5790F3E6E5815D641DA5D6CF7144AD7089C8AFC75617FCA73A73569A49DC`. Single noisy short runs do NOT prove a causal regression or speedup; flat workload does not exercise 64 simultaneous uphill construction probes. Candidate matched longer-warmup repeat is underway.
- **Deployment decision: KEEP installed R4c unchanged.** Despite complete positive physically activated GameTests, NO proven repeated real-canopy benefit, no complete independent stale/foreign lease budget/permission negatives, no full replicated valid mountain/birch natural matrix, and potential 64-Named overhead. No candidate promotion into extensively dirty main (main Goal SHA256 `E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119`), no remapped release gate or Prism install. Prism `crossed/minecraft/mods` retains precisely one old R4c JAR SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`. Protect unrelated localhost 25565, isolated ports 25672/25673, server.properties, all worlds/logs/backups, untracked malformed `C.../` and other dirty Git changes. Full source/run/negative matrix and exact physical traces are in `docs/PURSUIT30_AUTONOMOUS_ACCEPTANCE_2026-11-07.md`.
### Additional read-only natural geometry evidence (2026-11-08 UTC)

- Two scripts inspect ONLY the saved isolated generated dark-forest Anvil regions without opening Minecraft or mutating worlds: `build/upper-bridge-offline-support-audit.py` SHA256 `9A909A9729D0788D7EAF5B1F760F4B119A117E4C08D9AD3F1B936610AA08B2B1`, and `build/upper-bridge-offline-lateral-audit.py` SHA256 `F2D1359E517D7403E7C645F12F9B585104907F59DFD6C9F5B3A0975517233BF8`. These inspect actual saved REAL completed PLACE_STEP cobblestone stands: A1 `(-300,66,-300)`, `(-301,68,-300)`; A2 `(-301,66,-300)`, `(-303,66,-296)`.
- All THREE Y66 gained stands had **zero solid supporting blocks among their 8 immediate +1Y neighbors**, and **zero among all 24 radius-2 cells**. The later Y68 stand had several supported neighbors, but **zero clear and true-3D closer upper intermediate cells** within radius 3. Offline voxel occupancy is a necessary geometric precondition, not proof of Minecraft collision safety or path completion. SAME-height support+headroom+target-closer scan also found **zero qualified neighboring cells within radius 3 at all four scenes**. Thus simply increasing a retained path TTL, a radius-1/2 upper lookup, or a same-height lateral shortcut would not address these actual natural drop scenes. A different safely authorized ascent/step placement choice is required; no blanket downhill veto or permission bypass is supported.
- Isolated diagnostic-only Goal fork `build/pursuit31-upper-bridge-diagnostic-r4c-20261108` SHA256 `589A2C47136E7E5271CBD8DE227E4B4E759664D04A942502931E9274ED1D1D22` adds DEBUG-TAG-only cheap geometry/owner-preflight logging, no new path probes or movement changes; `classes` BUILD SUCCESSFUL. Its first natural attempt was **INVALID** because a concurrent different seed `424242` Minecraft world occupied the dedicated RCON port; the harness detected the wrong world seed and aborted, server.properties restored to `C150D628...3F90`. Another attempt refused occupied ports before starting. Diagnostic fork has **no valid natural trajectory** and is not the frozen validated production candidate.
- A third noisy 64-Named flat stress trial of the frozen upper candidate exists: `run/named64-upperBridge64A3Nov08/summary-unprofiled-post.json` SHA256 `5662810987DCFF9395F091348C852567B1DBD97644AE50206F1D448C2BD9B9B1`, all 64 present/safe, 11.133s/231 ticks, last avg/P95/P99 MSPT **17.5/47.9/65.4ms**. R4c earlier valid A2 10.0/21.8/26.2ms; short separate runs and warmup do not establish causal overhead, but they certainly do not justify a performance improvement claim. No 64 concurrent uphill probe workload was proven safe at scale.
- **NO DEPLOYMENT:** the exact upper-bridge 401/401 physically GREEN code still has zero natural mechanism activation in both valid dark trials, unsupported natural intermediate geometry, invalid mountain/birch candidate fixtures, missing exhaustive Named stale/foreign lease controls and unproven repeated 64-MSPT parity. Keep exact installed R4c SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`. Do not merge failed/diagnostic Goal into the dirty main worktree.
**Later diagnostic correction (supersedes the earlier diagnostic-only no-valid-run sentence):** An independent **35.11-second** dark generated-world diagnostic D1 finished with valid runner route on seed `-90855147`, **4/168** near-six samples, +3.25Y and 143.05 blocks of real runner travel; it is **not** a 50-second release A/B trial and changed only debug logging. Server log `build/pursuit31-upper-bridge-diagnostic-r4c-20261108/run/forest-five-seeds-20261105/canopy-3-diagDarkD1Nov08-server.log` SHA256 `030851C5ECDD952A09C9A9FFBC8240AA0AD51107425688D00562E81C927D1C80`, trial `result.json` SHA256 `6CB1D7C342DAF3EB65AD4F8F539CF971985BA9A62819B46462B1C0DE48609F6E`. Actual live tagged Goal logged **24 `UpperBridgeDiagnostic/PREFLIGHT` records**, **12** real stand-footprint-overlap frames, **zero** loaded +1Y neighbor supports, **zero** qualifying nearer intermediates, **zero** UPPER_SAFE_COMPLETE_STEP events. This confirms the offline necessary-support failure with live Minecraft checks; it still establishes no safe natural replacement. Another separate radius-2 diagnostic fork may be in use; do not conflate its modified source/test files with frozen physically verified Goal SHA `795A70D0...D12B7`.
**Separate radius-2 diagnostic follow-up (NOT a release candidate):** cloned diagnostic Goal current SHA256 `7CB9EB05F6C02A48F093D5B101CFF011D14DE51FBD4F1ACAEFB0215FD7EA6306`; 35.13s generated dark trial `diagDarkRadius2D2Nov08`, result SHA256 `581E5942C7A3951C02AF53D0930EC56683B44D9C01AA4FB2D243D6CD1B319517`, classified **`invalid_canopy_fixture`** (route did not remain on the planned sustained crown course). It recorded **zero** `UPPER_SAFE_COMPLETE_STEP` events. Its partial 69/99 near-six samples cannot be used for 50s performance comparison. Dedicated server exited and its diagnostic `run/server.properties` SHA256 restored to `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`; user 25565 server untouched. Preserve all diagnostic logs and worlds; continue to reject deployment.
**Later valid mountain A2 correction (supersedes the earlier invalid A1 attempt as the only new candidate mountain datapoint):** On exact frozen upper-bridge Goal SHA256 `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B7544D6977D12B7`, seed `424242` natural mountain trial `upperBridgeMountainA2Nov08` was **valid for 50.11s**, with real moving runner **183.36 blocks**, 216/242 near-six (89.3%), supported ascent +5.25Y, closest 0.25, avg/P95/P99 MSPT **3.1/6.5/19.4ms**, **zero UPPER_SAFE_COMPLETE_STEP events** and zero FOLLOW_BUILT_STEP. Result `build/pursuit31-upper-bridge-r4c-20261108/run/forest-five-seeds-20261105/canopy-sustained-seed5-424242-upperBridgeMountainA2Nov08/result.json` SHA256 `CFEA563C32F637C7DD4444A7F13F564C2DE9C53413A2064E3339971D55BCF06A`. Historical valid R4c mountain 228/251 (90.8%) does not show a candidate advantage, and there is no new-route activation to claim causal benefit. The earlier mountain A1 remains invalid and excluded. Birch challenge still lacks a valid candidate run. No release or main integration.
**Fresh valid exact-R4c mountain A2 comparison:** The independently isolated exact-R4c Goal SHA256 `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F` completed valid natural mountain seed `424242`, **50.09s**, real runner travel **184.05 blocks**, near-six **210/245 (85.7%)**, ascent +5.18Y, average/P95/P99 MSPT **5.2/8.9/19.3ms**. Result `build/pursuit31-r4c-fresh-paired-20261107/run/forest-five-seeds-20261105/canopy-sustained-seed5-424242-r4cFreshMountainA2Nov08/result.json` SHA256 `E8179AFEBBAA8D9D0546CAC7B0A8C4ECA2E3AE60848D85B09FB5A24C76BD4D49`. Matched candidate mountain A2 was **216/242 (89.3%)**, +5.25Y, runner 183.36 blocks and ZERO new upper-bridge events. This ~3.6 percentage-point single-trial difference is not reproducible proof of causation or superiority; do NOT deploy, especially with zero new mechanism activation and dark A1/A2 variability. Isolated R4c server.properties restored to SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`.
**Second birch -ChallengeGap candidate attempt A2 (excluded):** `upperBridgeBirchGapA2Nov08` on seed `7451921`, despite correct gap-challenge setup, produced **`fixture_failure` after 5.34s**, with the physical fake player stalled before the first crown transition; only 6.01 blocks of runner travel and **zero** verified unsupported-air gap crossings. Its partial 46/50 near-six is **NOT** comparable to a valid 45-second challenge. Result SHA256 `06C14B9D3AB115703981FD2D898CF9758273CC26D53D52F023F20C8A39A80DB0`. The first A1 birch attempt likewise failed a real runner canopy route. Thus there is **still no valid upper-candidate birch challenge benchmark** and no 3-scenario release A/B gate; preserve old R4c. Harness server.properties restored SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`.
### 2026-11-08 continued exact-source natural and diagnostic reconciliation (NO RELEASE)

- Third 50-second valid dark-forest seed `-90855147` paired run has definitively finished: frozen upper bridge `upperBridgeDarkA3Nov08` 24/243 near-six (9.9%), +4.05Y, avg/P95/P99 MSPT 5.1/13.5/17.2ms; exact R4c `r4cFreshDarkA3Nov08` 14/243 (5.8%), +4.0Y, MSPT 5.8/16.1/38.4ms. Both moved along the canopy route (24 versus 34 trunk transitions), each with three `FOLLOW_BUILT_STEP` events. The candidate recorded **ZERO `UPPER_SAFE_COMPLETE_STEP` events** here too. This modest single-pair difference is not mechanism-driven proof. Candidate A1/A2/A3 now all have zero natural upper activation; retain installed R4c.
- Machine-readable 12-result reconciliation `build/pursuit31-natural-ab-reconciled-20261108.json`, SHA256 `DCD6EFCB28D7CDB673361007F3C4FEAF478D67C59A0D6E25AE95F80313D6EC93`, separates moving valid trials, invalid birch/mountain fixtures, no-mechanism candidate cases and historical `r4cMatchedDarkB2Nov07` with largely stationary player. Do not compare excluded partial samples.
- NEW diagnostic-only Goal SHA256 `1455DCC8B9CED80AF0D66EB54EC88B07C6B6AB425C552F5F9EC821B1A4FF79B8` adds 86 lines to frozen Goal, including one actual globally budgeted read-only terrain-plan scout per grounded completed step; `compileJava` succeeded. On a separate 40s valid dark seed `diagMutationScoutD3Nov08`, **two real planner outputs** were observed, zero scout budget denials. At t222 the first action was `PILLAR_UP` at source Y65 despite gained stand Y67, incomplete 11-action plan; at t771 first `PLACE_STEP` source Y66 despite gained stand Y67, incomplete six-action plan. Neither demonstrates a physically authorized upward continuation from the gained higher stand. The scout can consume planner budget and therefore this modified fork is NOT production A/B data, was NOT merged, and did not execute mutations. Server.properties restored and 25672/25673 vacated; user port 25565 undisturbed.
- Exact frozen upper production Goal remains SHA256 `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7`, original 401/401 Minecraft GameTests and 623/623 JUnit remain prior certified receipts; no new physical safety-negative count should be invented. Newly suggested built-step lease/permission/budget-specific negatives remain outstanding. The 64-Named cliff script is separate pending validation. No merge, remap, Prism replacement or release: installed R4c SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C` remains correct.

### Additional paired elevated-target 64-Named stress, 2026-11-08 (single pair only)

- Sequential isolated `-Scenario cliff` runs, identical generated seven-block stone plateau and 64 real Named below one moving Survival Carpet player. Each run reported all 64 still present/safe at Y>=77, no sampled falls, and 16 observation samples during roughly 11.3s. Player advanced from spawn X30.5 to X38.7 during measured window, so this is a **short elevated moving-target stress**, not sustained canopy ascent/interception proof or a world-representative 64-Named benchmark.
- Exact-R4c `r4c64CliffA1Nov08`: 187 ticks/11.361s, 16.460 observed TPS; end avg/P95/P99 **35.4/83.0/166.2ms**. Summary SHA256 `BA8DCF256DC80B257E2C20229F8BC2D45D92CB932F7352CFFD1AA2E110B527FB`.
- Frozen upper candidate `upperBridge64CliffA1Nov08`: 186 ticks/11.291s, 16.473 observed TPS; end avg/P95/P99 **36.0/129.9/215.2ms**. Summary SHA256 `71E2D4FD093984BEDD5CA565469C039DEB87C460C8A8C6037749F5A3EF9AC04F`.
- Tail latency here favors R4c, but the single short pair is not enough to conclude a causal regression. Neither throughput nor natural causal activation gate passes; no release. Both isolated servers stopped and server.properties restored SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`; ports 25672/25673 free, unrelated 25565 still PID16480. No production Goal, Prism JAR or persistent user world was modified.

### 2026-11-08 continued 404-case safety and strict A/B checkpoint (NOT RELEASED)

- Source-locked exact-R4c-derived frozen upper-bridge Goal SHA256 `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7` was copied WITHOUT production change into a fresh test-only clone `build/pursuit31-safety-matrix-upper-r4c-20261108`. There, test-only `NamedCrewBuiltStepHeightRetentionGameTests.java` SHA256 `57FF6B47FE30FF0E8DA812983F58224BCC4F6405D54EBC9CED21E2CFE721257D` adds **three actual Minecraft required negatives**: (1) external exact coordinator route lease RELEASE during real selected PLACE_STEP WINDUP, (2) live server `DO_MOB_GRIEFING` permission withdrawal during real windup with batch/failure cleanup, and (3) withdrawing actual live pursuit task while original Survival player remains alive. All three observe original selected pending action/source/mutation/stand/target/token/lease and independently verify no stale cobblestone placement/debit, old owner cleanup, and live actor/player. No synthetic Path, mutation permit, route claim or forced movement. Complete changed unit tests were NOT inserted in frozen 401 clone; this is a separately compiled and tested exact-Goal test fork.
- First full 402/402 GameTests passed, original 30/693 audited. New 404 first run was **403 PASS/1 RED** solely because the permission negative incorrectly required coordinator cleanup only two ticks after denied permission, before normal physical placement boundary; every-tick no-mutation/no-budget checks found NO unauthorized action. Corrected same test waits through original tick51->54 placement boundary and requires owner cleanup by +8, while preserving every-tick checks and restored gamerule. Final **404/404 REQUIRED Minecraft GameTests PASS** in `build/pursuit31-safety-matrix-upper-r4c-20261108/build/safety-matrix-third-404-gametest.log`, SHA256 `D85174BEFA01CDCC772CB37EABC1B49BDFAB5BFCFF07308596E850B521F2D328`, BUILD SUCCESSFUL 5m49s. Fresh full compatible `--rerun-tasks` JUnit **623/623 PASS** in 61 suites, log `build/pursuit31-safety-matrix-upper-r4c-20261108/build/safety-matrix-fourth-full-junit.log` SHA256 `509D489FA8DC9398ACE0D039EE48112505C365CAEC30744C7AEE8F0D2AF28107`. No test silently omitted.
- New exact-404 receipts `build/pursuit31-safety-matrix-404-evidence/`: all original 30 distinct per-scene PASS and independent near-six numerator/denominator; 693 ordered physical observations audited, zero failures and one pre-existing bounded `CLIFF_SWITCHBACK` tick40 onGround/support sampling transient, `build/pursuit31-safety-matrix-404-trajectory-audit.json` SHA256 `1407894EC0A1B945DBA0C55B2A0BADEFC11C8CB13EBFE2F64553F436201139C3`; per-case CSV SHA256 `EB5545D2907F7199E36708862AEC98BEC9F0912AC775E2D937DD800C04EEF08A`: ground **5561/6515**, canopy **5835/6705**. These are controlled-course measurements, NOT live natural canopy success. All earlier late re-escape, genuine built-step support/headroom/identity and strict A2/offcenter drift tests remain green in the same full 404 run.
- Real frozen upper-bridge dark A2 first wrong movement evidence preserved as 18 separate original log lines in `build/pursuit31-dark-a2-first-wrong-trace-20261108.json` SHA256 `C2D8B3B5CB8648735711D916E9F5D54DA79C3F8B8374F7D91295F5A9BF5642DD`: FOLLOW 587, powered takeoff592, supported Y66 LAND596, fresh unsafe-to-height lower-FIRST incomplete reissue598, first actionable Y65 at599, physical drop604, lower Y65 LAND608. In THIS frozen upper A2 specific incomplete route, terminal ends Y66 (do NOT conflate separate earlier prototype terminal Y67 observation). Candidate UPPER_SAFE_COMPLETE_STEP=0 in all three valid dark A1/A2/A3; R4c A3 valid moving was 14/243 versus candidate A3 24/243, no mechanistic benefit. Diagnostic scout on separate fork found first construction source BELOW gained stand; not a safe direct continuation.
- New elevated-player 64 Named `cliffclear` actual-world stress A2, fixed 7-high stone plateau with body/head clearing and all64 real Named: R4c 70 server ticks in 11.892s, observed 5.886 TPS, avg/P95/P99 MSPT **122/341.8/693.2ms**, 15.749 blocks player motion, 59/64 physically OnGround; candidate 49 ticks/11.808s, 4.150TPS, MSPT **129.3/455.8/782.9ms**, 10.843 blocks player motion, 52/64 OnGround. Both 64 still present/safely at Y>=77, but **both INVALID as sustained moving fixtures** (under 20-block physical motion requirement due overloaded server), so do not call this valid pursuit performance A/B or claim causal overhead from a single pair. Both show real `PILLAR_UP` planning, NO_ROUTE, exact-source-approach-unusable cancellation; no completed upper-route mechanism. Machine readout `build/pursuit31-cliffclear-a2-audit.json` and both per-revision JSON/logs retain all counters. Actual total shared planner slot use not observed (global nominal cap four planners / 32 probes per server tick), so no manufactured budget usage. New `cliffclear_fixed` copied Python validated byte-for-byte equal SHA256 `3DE6F4AB4AD54F2200CC41CACDDC6DB70EEFFA3EC8107ACBCA0FD4EDE8E0CD7B` for R4c/candidate, 180 *actual* server ticks with bounded 110s wall and physical moving/on-ground checks. This new exact-duration comparison is NOT YET executed as of this note.
- `-ChallengeGap` birch seed7451921 new versioned `gapv2` identical Python across both sources SHA256 `46E62F5F26B507735122BABBE1F2145F8338F42E2887C34C4511B6BB7AC15EE8`, required >=1 **actual unsupported-air gap crossing** in addition to full physical moving 45s, crown transitions, leaf/support checks, >=20 blocks. Two valid PHYSICAL gap crossing events were observed independently in V2 R4c and candidate but both runs subsequently had **INVALID_FIXTURE falls**, at 5.20s and 11.18s respectively. V3 exact identical source SHA256 `C7F6181D14A0D61FCE6F1FA9876A5371D984E4C7141663C3FECC6931ABF88231` corrects reverse-path gap waypoint; V3 R4c and candidate also both **INVALID_FIXTURE** after ~4s, not mob pursuit results. A V4 matched source/harness is separately under investigation/running; do not count as valid until actual completion. Never relax unsupported-air crossing, survival support and full 45s to produce a green score.
- Release decision remains **NO DEPLOYMENT/NO DIRTY MAIN MERGE**: candidate has 404 strong exact-source Minecraft physical safety coverage and 623 JUnit but no natural dark actual route activation nor replicated meaningful 64 throughput or valid birch A/B. Installed Prism R4c JAR SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C` remains unchanged. New Named-specific foreign/replaced lease, dimension change, failed-probe budget UNKNOWN denial still not exhaustively physically proven. Protect port25565, all existing worlds/logs/backups/dirty source and `server.properties`. Distinguish test GREEN from production improvement evidence.
### Strict challenged-birch 45-second real moving-player A/B is now VALID (2026-11-08 UTC)

- Versioned V4 Carpet runner at **both** exact source clones has identical Python SHA256 `25B918AD4BA485AC21A6F5AB6D7CB70944541D629FF47F31602C8F508516832A`; this version corrects the path's reverse landing-index jump, uses a real grounded-leaf takeoff with a bounded input cooldown, and retains all original Survival physics, actual unsupported-air crossing, full 45s, real actor support/landing, crown transitions, leaf fraction and distance criteria. It does NOT fake teleportation, lower validity thresholds or construct Path objects. Early V2/V3 and interrupted V4 A5 runs are INVALID_FIXTURE and excluded. The independently repeated V4 A6 pair is valid with seven verified unsupported-air gaps on each arm.
- Exact R4c `r4cFreshBirchGapV4A6Nov08`: seed `7451921`/45.04s with actual `-ChallengeGap`; **286/397 (72.04%)** near-six during leaf occupancy, +9.25Y ascent, 28 crown transitions, 7 physical air gap crossings, real player travel **196.85 blocks**. Avg/P95/P99 MSPT **2.7/5.3/6.6ms**. Three `FOLLOW_BUILT_STEP` actions, 80 route reissues, 55 NO_ROUTE; no upper events (not an R4c feature).
- Frozen upper candidate `upperBridgeBirchGapV4A6Nov08`: 45.03s, **282/400 (70.50%)**, +9.25Y ascent, 27 crown transitions, 7 physical gap crossings, real player travel **197.66 blocks**. Avg/P95/P99 MSPT **2.9/5.7/8.9ms**. Two `FOLLOW_BUILT_STEP`, 77 reissues, 54 NO_ROUTE, **ZERO `UPPER_SAFE_COMPLETE_STEP`**. One valid pair is not enough to declare a causal regression; it also provides no evidence of better pursuit. Complete source, n/d, 45s validity, first-party action counters and SHA256 receipts in `build/pursuit31-birch-gapv4-verified-ab-20261108.json` SHA256 `625A1DB66F98BD239671A1D939068F4EA0F0F0040C0FC24B964FF62F1A8150F7`.
- This closes the missing **valid challenged birch fixture** in one matched pair. Still no repeated candidate natural advantage across dark/mountain/birch, no natural candidate-specific mechanism activation, and the severe 64-Named elevated-player scaling concern remains; **NO DEPLOYMENT**, old Prism R4c retained. The R4c and candidate isolated `server.properties` were restored to known SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`, with no processes on 25672/25673 after each finished birch run.

### 2026-11-08 independently audited two 64-Named fixed-tick cliff pairs (NO RELEASE)

- Frozen Goal SHA256 `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7`, exact R4c Goal SHA256 `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`. The independent read-only `build/pursuit31-cliffclear-fixed64-audit.py` (SHA256 `3DC6E97237C55A90DF261856E6698435370111F5D421A20A770BF3B05D7D1678`) correctly decodes actual PowerShell 5.1 UTF-16 server logs instead of treating their missing UTF-8 search hits as absent worlds/events. It verified world identities, goal source hashes, all four JSON/log/trace files and their hashes, >=180 live Minecraft ticks, >=20 blocks real Survival player motion, all 64 Named alive/safe, and 64 recorded final `OnGround` flags per arm. Audit: `build/pursuit31-cliffclear-fixed64-audit.json` SHA256 `4D064C0F8265F2BD61865061896CA03CD312CF31BFDC069A2E9256788C739F7F`, `matched_valid_pairs=2`.

| Pair/run order | Revision | Server ticks | Player travel (blocks) | OnGround/64 | TPS | Avg/P95/P99 MSPT (ms) |
|---|---|---:|---:|---:|---:|---|
| T1 first | Exact R4c | 194 | 50.504 | 50 | 4.899 | 215.8 / 277.7 / 342.7 |
| T1 second | Frozen upper | 188 | 48.490 | 59 | 5.906 | 172.2 / 296.5 / 389.0 |
| T2 first (reversed) | Frozen upper | 187 | 49.332 | 60 | 8.897 | 93.4 / 283.3 / 293.2 |
| T2 second | Exact R4c | 181 | 48.209 | 54 | 4.076 | 266.2 / 360.5 / 380.3 |

- Candidate minus R4c: T1 mean -43.6ms, P95 +18.8ms, P99 +46.3ms; T2 mean -172.8ms, P95 -77.2ms, P99 -87.1ms. The reversed-order result is better for candidate, but the tails reverse direction across pairs; both sources severely underperform 20 TPS and their end-state grounded counts differ. Fixed-tick validity does not confer causal or throughput parity. The configured shared server-global nominal caps are four planner admissions and 32 probe units per tick; ACTUAL admissions/denials were NOT instrumented, and debug events are not valid substitutes. Final OnGround is a snapshot, not proof that every airborne mob lacked physical support.
- Both T2 server runs exited, `server.properties` restored byte-identically SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`, no isolated JVMs/ports 25672/25673 remain; unrelated user 25565 server preserved. Source and natural-world release gates still fail: no frozen-branch activation in dark A1/A2/A3, mountain A2 or fully valid `-ChallengeGap` birch V4 A6 (R4c 286/397 near-six vs frozen 282/400, seven real air crossings each). The real dark A2 supported Y66 stand at tick596 fell onto a fresh lower-first incomplete route tick598-608, but the mutation scout found no authorized supported higher next action. Do not widen mutation rights, override complete safe downhill-uphill routes, merge the frozen Goal or replace installed R4c.

### 2026-11-08 final exact-source 407 safety / 623 JUnit certification and release rejection

- **Full Minecraft GREEN 407/407:** `build/pursuit31-safety-matrix-upper-r4c-20261108/build/safety-matrix-fifth-407-real-player-gametest.log` SHA256 `AB2985C0DB2A4E9C495248A04AB529C1BFEBDE9C89DE2C157360A57EF0374AB1`, `407 GAME TESTS COMPLETE IN 4.144 min`, `All 407 required tests passed :)`, `BUILD SUCCESSFUL in 4m 40s`. Exact frozen candidate production Goal SHA256 **795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7** is unchanged; compiled Goal `.class` SHA256 `C3F4BA3E6C079571D1C78CFA670B481C8F803E706D6F48E089E5D7043607B519`. Only test-source-only changed class `NamedCrewBuiltStepHeightRetentionGameTests.java` SHA256 **33AC46458676DB7B3DC074816C9D81586E4AAA753DE343404EA46B62C1AF3D1D**, compiled class SHA256 `5504D5F01F322F7EB205C939B390B69E4797FB0B35AF424067C89A7A11089722`.
- **Three new physical negatives GREEN in the complete suite:** real OBSIDIAN headroom obstruction during true pending PLACE_STEP prevents block/debit and releases old coordinator route; a genuinely live replacement Survival target cannot inherit original player's exact pending construction/lease; and a registered live Survival `ServerPlayerEntity` genuinely transfers to the Minecraft Nether during a selected precommit step, preventing stale original-world mutation, construction budget debit and lease retention while the Named stays in Overworld. The **first** 407-run was **406 PASS / one INVALID FIXTURE**: lightweight GameTest mock player's real `teleportTo` returned null. Historical failing log `build/safety-matrix-fourth-407-gametest.log` SHA256 `FB03ED5394EDD8CC0B93EBD0F758423F2E9CB2DF2240ED057A5BF096D713AB28`; not a production regression. Isolated test fixture repaired using the existing real connected player/network/player-manager pattern with actual Nether chunk, NOT fake path/UUID/dimension or weakened safety checks. Recompiled **entire** 407 suite passed. Historical revoked-real-lease, real `DO_MOB_GRIEFING` permission withdrawal, task withdrawal, removed support, late re-escape/reinterception, controlled upper route and offcentre live target drift all passed again.
- **Independent original 30 pursuit cases:** `build/pursuit31-safety-matrix-407-evidence/pursuit30-summary.json` SHA256 `C33A84E75D2DF44180AA84D3CB1CB8208B151647BDFD52C3CF3EBB3319B312D7`: 15 ground + 15 canopy, **30 PASS**, zero FAIL/UNKNOWN/invalid, **693 ordered real trajectory observations**. `build/pursuit31-safety-matrix-407-trajectory-audit.json` SHA256 `5300D94018BADDEF4B33C77345A368AC035C75E769BBE705C87D2CFAC2A35671`: `verified=true`, zero failures, one unchanged **CLIFF_SWITCHBACK tick40** onGround/support sample transient, bounded by existing real lower-landing regression; not hidden. Individual near-six numerator/denominator `build/pursuit31-safety-matrix-407-evidence/per-case-near6-summary.csv` SHA256 `B964BF7CD77329F9633F7F229D9650D170058A1109CC35A3F531FF37F524B134`: ground **5551/6515 = 85.20%** with 346 traces; canopy **5835/6705 = 87.02%** with 347 traces. Controlled GameTest scores are not natural forest success evidence. Main and isolated 30-case test sources matched byte-for-byte.
- **Fresh JUnit GREEN:** `build/pursuit31-safety-matrix-upper-r4c-20261108/build/safety-matrix-sixth-full-junit-407-source.log` SHA256 `BCEAF71FF7A5D9BCB7E1E262014C630C45D19969AA715317994C9619D57C334A`; actual XML **61 suites, 623/623 tests, zero failures/errors/skips**, `--rerun-tasks`, Gradle `BUILD SUCCESSFUL in 30s`. Historical 404/623 receipts remain preserved. Machine-readable source/compiled/test/installed/properties provenance `build/pursuit31-final-407-no-release-audit.json` SHA256 `E949BA57CE881BFEEF408BDA7906AA076E56143E803E7387E9537A1B96B78E72`. Audited two reversed-order fixed 180+-tick 64-Named elevated comparisons in immediately preceding section; real global planner slot admissions/denials NOT instrumented, severe below-20 TPS on both revisions.
- **NO RELEASE, NO MERGE, NO REMAP/PRISM INSTALL:** the upper-bridge candidate has **zero observed mechanism activation** in valid dark A1/A2/A3, mountain A2 and strict `-ChallengeGap` birch V4 A6. In valid birch, R4c **286/397** near-six vs candidate **282/400**, both with seven actual unsupported-air crossings. Dark Y66 supported landing followed by a harmful first-down incomplete path at ticks596-608 remains a real vertical ascent weakness, but diagnostic mutation scout has not found a physically supported, authorized upward construction route from that gained stand. Do NOT speculate, weaken exact fresh `FAILED` versus budget-denied `UNKNOWN`, discard legitimate complete down-up routes or supersede safe vanilla/V3/parkour. Missing Named-specific foreign/replaced lease and exact real global budget-denial physical coverage is still a limitation, not a falsely passing control. Installed Prism exactly one old R4c JAR **905087 bytes SHA256 ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C**, dirty main Goal SHA256 **E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119**, both unchanged. Both isolated benchmark `server.properties` exact SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`; preserve user port25565, all worlds/logs/backups and dirty files.


### 2026-11-08 separately isolated manual playtest deployment (NOT PRODUCTION)

At explicit user request to playtest during continued development, built `remapJar` from the existing byte-frozen `build/pursuit31-safety-matrix-upper-r4c-20261108` source Goal SHA256 `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7`. Historical 407/407 required full Minecraft GameTests and 623/623 full JUnit are green on this exact source; there are no newly proven natural performance improvements. `remapJar` logged `BUILD SUCCESSFUL in 12s` in clone `build/upperbridge-playtest-remapjar-20261108.log`. Exact remapped `build/libs/crossed-nomad-0.1.0.jar` 908861 bytes SHA256 `C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D`.

Prepared **new** Prism instance `%USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed-upperbridge-playtest-20261108` with GUI name `Crossed Upper Bridge Test (Experimental)` by copying the original instance's matching Minecraft/Fabric component manifest, mods, config, options, and one independent copy of `New World (5)`; verified exactly one active Crossed JAR SHA256 `C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D`, all dependencies present, copied save's `level.dat` and dedicated `PLAYTEST_README.txt`. This is **not an approved production release** and may be used only for independent hands-on singleplayer/integrated-server testing. The unrelated dedicated server on 25565 still runs approved R4c. Existing `crossed` Prism retained its only original Crossed JAR 905087 bytes SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`; no original saves or unrelated candidate instances were modified. Do not infer server-side AI behavior of this candidate by joining existing R4c 25565 server.

A separate `build/pursuit31-safety-expansion-upper-r4c-20261108` clone is the **only** current further-development source, not installed in any Prism instance. Its newly authored tests are unverified until full Minecraft execution and independent audit. Protect this deliberate separation and do not promote unproven changes to production.


### 2026-11-08 isolated seven-new-case 414 Minecraft / 623 JUnit safety expansion verified

**Actual result: 7 distinct NEW fully validated physical GameTests, not 30.** The user requested 30 new meaningful controls. We implemented and independently validated seven in new isolated `build/pursuit31-safety-expansion-upper-r4c-20261108`, preserving the original 407 tests and unchanged frozen experimental Goal SHA256 `795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7`. No old tests were deleted/replaced. All seven observe an authentic AI-selected `PLACE_STEP/WINDUP` with live expected player/actor/task, exact action/cell, original coordinator lease, intact physical support, construction budget, and irreversible mutation window **before** applying stimulus. All seven produce a new `NEW_STEP_SAFETY_TRIGGER` and matching `NEW_STEP_SAFETY_RESULT pass=true` with exact checks preventing stale placed cobblestone, budget debit and old lease survival.

| New independently registered required GameTest | Distinct real physical/lifecycle stimulus | Fixture valid? | Actual Minecraft result |
|---|---|---|---|
| `named_live_step_action_cell_occupied` | Real external bedrock occupies original mutation block | YES, selected windup at tick51 | **PASS** |
| `named_live_step_stand_cell_occupied` | Solid collision occupies future feet/body stand, without clipping current Named | YES, tick51 | **PASS** |
| `named_live_step_target_dies_during_windup` | Original live Survival target genuinely killed during pending step | YES, tick51 | **PASS** |
| `named_live_step_player_gamemode_creative` | Connected real Survival `ServerPlayerEntity` changes authoritatively to Creative | YES, tick51 | **PASS** |
| `named_live_step_player_gamemode_spectator` | Connected real Survival `ServerPlayerEntity` changes authoritatively to Spectator | YES, tick51 | **PASS** |
| `named_live_step_builder_killed_precommit` | Genuine selected Named builder dies while holding its exact route | YES, tick51 | **PASS** |
| `named_live_step_builder_nether_transfer_precommit` | Genuine Named entity transfers to real loaded Nether, same UUID, original world construction must not occur | YES, tick51 | **PASS** |

**Independent seven-case receipt:** `build/pursuit31-safety-expansion-414-newcases-audit.json` SHA256 `99D1D7EFD1C114B7378AF62B0D615430383B783ADF1D585FCFC8FEC4AFE4E35B` (`verified=true`, seven unique registration batches, each one precondition and one independently passing result). Read-only auditor `build/pursuit31-safety-expansion-audit-20261108.py`. Full new compiled source GameTest log: `build/pursuit31-safety-expansion-upper-r4c-20261108/build/safety-expansion-first-414-full-gametest.log` SHA256 `5DD476B84AC943F6F55D5C79DC7630748FF667830EDD967D843F2815BD7F44DF`, reports `414 GAME TESTS COMPLETE IN 5.899 min`, **414/414 required passed**, Gradle `BUILD SUCCESSFUL in 6m 28s`. Expanded test source SHA256 **D01D6D81AF68FDE37D6E3283ABEDD31EF731BD1FBFEBF11796903459ABAE9976**, compiled test `.class` SHA256 **C6CEFF49C3D73C5C184250758B19133E03532E973D08A669EC9065F2E331E729**. Frozen unchanged production Goal compiled `.class` SHA256 **C3F4BA3E6C079571D1C78CFA670B481C8F803E706D6F48E089E5D7043607B519**. All edits remained in ignored isolated clone, not the dirty production main or Prism candidate.

**Fresh JUnit:** exact isolated clone `build/safety-expansion-414-fresh-full-junit.log` SHA256 `BCEAF71FF7A5D9BCB7E1E262014C630C45D19969AA715317994C9619D57C334A`, `--rerun-tasks`, 61 actual XML suites, **623 tests, zero errors/failures/skips**, Gradle `BUILD SUCCESSFUL in 30s`. **Original autonomous pursuit:** new non-overwriting `build/pursuit31-safety-expansion-414-evidence/pursuit30-summary.json`: 15 ground + 15 canopy, **30/30 PASS**, no invalid or unknown fixtures; individual near-six numerator/denominator in `build/pursuit31-safety-expansion-414-evidence/per-case-near6-summary.csv` SHA256 `3809744D5B5B03F3365317E5320C84850C0E45D329EE06ADFD425F01E0279BCF`, aggregate ground **5561/6515 = 85.36%**, canopy **5835/6705 = 87.02%**. Independent `build/pursuit31-safety-expansion-414-trajectory-audit.json` SHA256 `3FA18D08530ED3AF985001F1A3B32568D16FD7CE9FD98A7812E49A5D218F671E`: **693 ordered trajectories verified**, zero failures, existing bounded `CLIFF_SWITCHBACK` tick40 grounded/support transient warning retained and not waived. Existing physical re-escape/reinterception, built-step ascent/height retention, strict upper positives and old negatives all passed within the 414 complete suite.

**Exact full manifest:** `build/pursuit31-safety-expansion-414-final-audit.json` SHA256 `E4195BD346FA72E0B7B6EADA420613DB0E17C598B192855DFC4F2E55841A876F`, includes all test/source/compiled/hash proofs and independent Prism SHA checks. Previously independently audited T1/T2 reversed-order 180+-actual-tick 64-Named performance pairs, dark supported Y66/lower-first partial and diagnostic mutation scout remain unchanged; no new natural source optimization was implemented or proven. Verified natural dark/mountain/birch upper-bridge branch events **zero**, birch exact R4c 286/397 vs frozen candidate 282/400 near-six, and severe variable 64 mob MSPT. Actual server-global budget admissions and denied slots are **not** instrumented and no inferred event counts are claimed to measure them.

**DEPLOYMENT DECISION: NO PRODUCTION PROMOTION.** User-authorized manual upper-bridge **separate** Prism test instance remains available with remapped SHA256 `C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D`, not running on dedicated user server. Approved regular Prism `crossed` remains exact R4c SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`; dirty main Goal remains original SHA256 `E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119`, all worlds/backups/untracked files preserved. **Limitations:** 23 other distinct new tests still required to reach the target 30; foreign/replaced leases, exact `FAILED`/budget-denied `UNKNOWN` live instrumentation and some adverse cliff/route-priority cases are not claimed new passes. Do not extrapolate controlled 414 green to natural-world improvement or silently install this expansion into Prism.

## 2026-11-08 final: 31 genuinely new, distinct physical-safety GameTests

This section supersedes the earlier **7/30 still in progress** count without overwriting historical receipts. The exact isolated final source is build/pursuit31-safety-observed-aba-r4c-20261108. No production Goal change was merged.

- **Full real Minecraft GameTests: 438/438 REQUIRED PASS**, 0 failures. The final execution is build/pursuit31-safety-observed-aba-r4c-20261108/build/observed-aba-first-438-full-gametest.log, SHA256 **2113E1F1AE7DA7A116E3052D94DB05723D198CF771365B81E50685BCD8389841**.
- **New physical-safety matrix: 31/31 independently registered/physically triggered/PASS**, with no duplicates or invalid fixtures. Independent per-case auditor build/pursuit31-new-safety-audit-20261108.ps1 generated build/pursuit31-observed-aba-final-438-novel-audit.json, SHA256 **FBFBCAC7A7B4FC75D924D4C037BE48BA39BE8ED5AA58CF17DDE786E2CA4A458D**.
- **Fresh complete JUnit: 623/623 PASS**, 61 suites, no failures/errors/skips.
- **Original autonomous pursuit scenes: 30/30 PASS**, 0 invalid/unknown; original 30 cases retain independent batch/PASS/FAIL receipts, grounded physical traces and near-six numerators/denominators. Evidence: build/pursuit31-observed-aba-final-438-evidence/pursuit30-summary.json, per-case-near6-summary.csv and the 30 individual JSON/CSV/trace sets.
- **Independent trajectory audit: 693/693 ordered observations verified**, zero failures, one retained bounded CLIFF_SWITCHBACK onGround/support tick-40 sampling warning. Audit: build/pursuit31-observed-aba-final-438-trajectory-audit.json, SHA256 **48EDACE527A971F642065967DDB5FA2DB3EF088C90BAA8C5D4EC31DA824EB857**.
- Original 15 ground cases near-six **5545/6515 (85.111%)**; 15 canopy cases **5835/6705 (87.025%)**, computed directly from each physical scene's own real numerator and denominator. Neither ratio proves continuous close chase between snapshots.
- Frozen experimental upper Goal source SHA256 **795A70D07EB84BA115BFFAA1EC34984CDE41AF26D71B3E0283B754D6977D12B7**, compiled Goal class SHA256 **C3F4BA3E6C079571D1C78CFA670B481C8F803E706D6F48E089E5D7043607B519**, unchanged through every expansion. Main dirty Goal SHA256 **E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119** remains unchanged.
- Full provenance and deployment protection: build/pursuit31-observed-aba-final-438-manifest.json, SHA256 **12D7301FDEB7A0AE532C7EDFA35F70F75D1138811C1C0A496FAD9D28784A9C2B**.
- Historical exploration preserved (never counted as GREEN): the preceding first 438 trial was 437/438; its additional same-tick Nether-and-back case incorrectly demanded detecting a transient world change that vanished before any Goal tick. Its original failure log remains untouched. A new, independently registered real connected-player round-trip instead held the player in Nether for **five actual server ticks**, proved the original genuine coordinator lease was released **before return**, then checked that any later resource debit would require fresh real authorization. It passed in the 438/438 final suite. The same-tick limitation was not claimed fixed.
- Repaired invalid physical fixture assumptions without synthetic paths, claims or movement: a real wide supported staircase produced a native **13-node complete safe vanilla path** that correctly beat an old step; actual landing support removal yielded real powered takeoff, cobblestone placement/debit, an actual **two-block** descent to verified lower bedrock and grounded physical recovery. A second legitimately authorized placement after solid collision was counted against its own real world block rather than mislabeled an erroneous debit.
- **Production and manual test deployment remain unchanged**. Original Prism crossed has exactly one active Crossed JAR SHA256 **ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C**. The separate Crossed Upper Bridge Test (Experimental) Prism playtest has exactly one test JAR SHA256 **C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D**. Original saves untouched. Unrelated Fabric server listens on port **25565**, and no isolated Java JVM / 25672/25673 listener remains.
- **NOT production-release eligible.** Frozen upper bridge still has zero verified natural upper-branch activations in required natural dark, mountain and birch comparisons, with valid birch V4 favoring exact R4c (286/397 near-six versus 282/400). Preserved two reversed-order 64-Named stress pairs have low/noisy TPS and unacceptable latency. Full GREEN controlled tests alone do not prove stronger natural pursuit or 20 TPS. Do not merge or deploy until a fresh exact-R4c candidate has real RED-to-GREEN branch execution, physical negatives, replicated valid natural improvements, acceptable 64-Named throughput, and every deployment gate.

## 2026-11-08 final natural-world release gate and actual 64-Named budget diagnostic

No experimental code was promoted. The completed 438/438 real Minecraft suite, 623/623 frozen-upper JUnit, 31/31 new physically verified safety cases, original 30/30 pursuit scenarios and 693/693 ordered trajectories remain certified. The frozen upper-bridge branch still activated zero times in valid dark/mountain/birch natural trials, and valid birch V4 favored approved R4c. A fresh **non-installed exact-R4c-derived** 64-Named diagnostic stress physically passed 181 server ticks with 49.332 blocks of real moving-player displacement but only 5.984 TPS, 162.0ms mean, 359.9ms P95 and 468.3ms P99. Actual shared-budget ownership sites measured **395 planner admissions out of 451 requests with 56 hard-cap denials** and **2389 probe acquisitions out of 3394 attempts with 1005 nonnecessarily-cap rejections** across 160 completely enclosed actual chase ticks. This is not a justification for loosening caps. No new safe supported upward route exists within the bounded checked radii in the observed dark Y66 problematic scenes. The diagnostic mod was never installed; the protected regular R4c and independent upper-bridge playtest JAR hashes remain unchanged. Exact rationale, invalid fixture attempts, source and output hashes, and next qualification gates are in $report SHA256 $sha. Production release remains **BLOCKED** by natural causal-benefit and 64-Named latency evidence.
## 2026-11-08 continuation: exact-R4c independent physical validation, clean baseline and repeatability limitation

**Scope and source lock.** Resumed interrupted CoS GameTest session 3884, preserved all prior evidence and protected processes, and worked only in isolated build/pursuit32-owned-path-reissue-r4c-20261108. The isolated runtime Goal remains **byte-identical approved exact R4c** SHA256 **C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F**. No behavioral Goal, planner, permission, budget, movement ownership or production-mod change was made. Main dirty Goal remains SHA256 **E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119**. Current isolated source manifest SHA256 **BD1615C212EED604EF9135C6B817C482E682230DE618E94CCD41FBA4B77BE114** registers **34 compatible GameTest classes**, including the two newly added physical tests. Two frozen-upper-only source classes containing three tests remain preserved but excluded from *exact R4c* execution because one attempted to reflect a nonexistent upper-only field and the other demanded a frozen-upper behavior not present in R4c. They are NOT silently counted as exact-R4c passes. The original independent frozen-upper **438/438**, **31 new**, **623 JUnit** receipts remain immutable.

**New real physical test evidence.** Added independently registered NamedCrewOwnedPartialContinuityGameTests.java (SHA256 **B30AD4788367979E3231D0048C2C9048EFCCC5A12B6EFFE010619E5B017C9FB1**), two different required batches for a real Survival moving zigzag runner and an early vertical-jump runner. Both exercise production goal-owned unfinished vanilla navigation against a real collision-certified stone/bedrock barrier, genuine per-tick player movement, exact request revisions, identical Java Path identity and separately identical node topology. The vertical variant uses a real Minecraft jump impulse, entity collision and ballistic descent/landing rather than fake teleport or forced midair grounding. The first supported-floor version exposed an invalid falling-out-of-fixture edge and was corrected with physical perimeter blocks, not relaxed criteria. Final source-locked first full run logs **127 owned partial / 107 stable path frames** and 21.69 blocks physical player travel for zigzag; **75 owned partial / 62 stable path frames**, 76 airborne frames and max relative Y **3.252** for vertical variant. Both independently **PASS**, with **zero** same-object or equal-node-topology re-command bumps. The original dark A2 tick600 resend of an identical Path is genuine evidence but the harmful lower-first route was adopted at tick598; the new physical fixtures did NOT reproduce it, so no speculative Goal patch or natural improvement is claimed.

**New exact-R4c full source-locked GREEN.** The independent Minecraft log **build/pursuit32-owned-path-reissue-r4c-20261108/build/owned-reissue-exact-r4c-full-compatible-437-2case-gametest.log**, SHA256 **9C3F152392A3FBB6FA02DA04CFDE9AF868AD397D088540B0E789C60E5BE626FD**, reports **437/437 required PASS, zero failures**. A strict adapted per-case auditor (build/pursuit32-r4c-compatible-safety-audit-20261108.ps1, SHA256 **EB7569311A25FE3F2A610C8FA8B5BFF13065E50BE5B80A6CD5DFED3C472D62FA**) independently checked **31/31** genuinely NEW physical-safety registration methods/batches beyond its 10-case baseline, observed physical trigger and one individual PASS each, no synthetic grants or weakened assertions. Its output **build/pursuit32-r4c-compat-437-novel31-audit.json** SHA256 **B67AA2B860EB920C96D1FAB6ACAEC1371AC5754705628A866516E1607C94A038**. Original 15 ground + 15 canopy **30/30 PASS**, 0 invalid/unknown; new evidence build/pursuit32-r4c-compatible-437-evidence and individual per-case CSV + JSON retain **numerator/denominator**. Ground near-six **5551/6515 = 85.203%**, canopy **5835/6705 = 87.025%**. Per-case CSV SHA256 **9C43633EE16185D87D501598529B0AE21E04D95D6B1B442D0FF7BB5A04DA43B9**. Independent trajectory audit **693/693** ordered geometric/identity/support observations, zero failures, retained one bounded **CLIFF_SWITCHBACK tick40** onGround/support sampling warning, SHA256 **623816678C501339F99B57BC2912C97FFC369DFF325B757CB1DE9DBC634B1E3E**. These are physical observations and independent GameTest checkers, not proof of uninterrupted per-tick chase. Exact-R4c independent JUnit also **623/623 PASS** in **61 suites**, zero errors/failures/skips: build/pursuit32-owned-path-reissue-r4c-20261108/build/r4c-owned-continuity-candidate-junit-source-locked.log SHA256 **B1CD75D10DFAC6A5182883EB144E2441A6B8967F4127289B0FA22C7DA4CCB379**.

**Repeat build is NOT all green.** An additional isolated remapped Gradle build unexpectedly also invoked a second full 437-GameTest run. It produced the remapped crossed-nomad-0.1.0.jar with SHA256 **ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C**, byte-identical to the previously approved production JAR, but **the build exited failure**, because the repeated GameTest run was **436/437**. The only failed case was the *pre-existing* ActivityProviderGameTests.namedNullSweepRetriesWithoutYieldingToWarning at initialization: it unexpectedly did not retain the ACTIVITY objective after a genuinely null search. This test passed the first independent 437 run; its intermittent precondition/selection reason has NOT been diagnosed, so it is a real unresolved repeatability gate, not something to hide or blame on the two newly added pursuit tests. The extra build log **build/pursuit32-owned-path-reissue-r4c-20261108/build/r4c-source-locked-remapped-build-20261108.log**, SHA256 **226AD8E8D204E86D6D3634C4163C5F88D0846F18C5B92E604342841AD08BEAF3**, retains the exact failure. Do not claim global build green or deploy its redundant binary.

**Natural performance / release.** Previous valid moving-player dark forest (-90855147, 50s), mountain (424242, 50s) and corrected challenged birch-gap V4 (7451921, 45s) did not demonstrate frozen upper-route activation. Birch exact R4c 286/397 near-six versus frozen upper 282/400. Real natural dark tick586 placed a step, tick596 supported Y66 landing, tick598 harmful down-first path chosen, tick608 Y65 grounded descent; checked higher safe supports absent within supported bounded radii. Prior 64-Named valid 181 actual chase ticks, 49.332 physical player blocks, only **5.984 TPS** (mean162/P95 359.9/P99 468.3 MSPT); true planner hard denials **56/451**, probes **2389/3394 admitted**, mixed rejection not necessarily cap exhaustion. No new Goal code means no scientifically meaningful new candidate natural or multiplayer A/B. Do not raise budget caps, apply blanket route vetoes or claim improvement. **NO PRODUCTION RELEASE.**

**Protected state and handoff.** Exactly one approved Crossed JAR in normal Prism crossed SHA256 **ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C**, and exactly one separate experimental playtest JAR SHA256 **C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D**. Both untouched. Unrelated live 25565 server PID **16480** untouched; 25672/25673 listeners cleared; no isolated candidate JVM; clone run/server.properties preserved SHA256 **C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90**, original worlds/saves/backups preserved; git diff --check passed. Consolidated source/artifact/evidence/release manifest **build/pursuit32-r4c-compatible-final-audit-20261108.json** SHA256 **597CA20F55EF62537DB1E7731D68477772EC35AA1EF4B10A3ACDA0B7D5A04B1C**. Next genuine engineering tasks: isolate the same-source Named activity retry inconsistency using factual fixture/provider diagnostics without relaxing assertions; produce an actual supported natural candidate addressing harmful dark tick598 *before* changing code, then prove with real strict paired dark/mountain/birch A/B and acceptable independently timed 64-Named MSPT; only then consider deployment requirements in docs/DEPLOYMENT.md.

## 2026-11-08 R4c-derived p33 continuity validation and release decision

**Final decision: DO NOT DEPLOY.** This is a source-locked closeout for the **disposable, isolated exact-R4c-derived** candidate `build/pursuit33-r4c-standcenter-20261108`, **not** a promotion into the dirty main tree or either Prism installation. It addresses one demonstrated identical-owned-path command reissue after a real built step, but the real dark forest's **first harmful lower-first route choice and subsequent loss of attained altitude remain unresolved**. A successful full suite does not imply a natural pursuit improvement. The candidate Goal SHA256 is `78A3556DF364089687BC4DDE3F36B99A26456CE9D0B35046F9AE4686D2B45614`; exact approved R4c Goal is `C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F`. The dirty main Goal remains `E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119`.

### Recovered complete validation, no repeated 439 run

The previously interrupted CoS session **98939** was recovered using its existing session handle, **not restarted**. The original log `build/pursuit33-r4c-standcenter-20261108/build/p33-source-locked-full-439-r4c-continuity-20261108.log` SHA256 `85B7F74AF259CD8FCB2B544B7B5A69EBE51A40D96C1029305197A7CA0CB4697B` records **439/439 required Minecraft GameTests PASS**, `BUILD SUCCESSFUL`, and exit 0. This comprises 437 R4c-compatible baseline requirements and two separately registered physical tests. The new class SHA256 is `27330FBD514E557C62E0F4DC5D40629B8FFB3CA3347481013A8ECBADB26970AD`; the full 35-entrypoint GameTest manifest SHA256 is `674440EB9EF7AAD8875762E719B71E0D40181E8F0AF79C8C174A11F6E1808FD0`. Upper-only tests requiring absent R4c fields were excluded from this compatible suite without deleting their original sources; do not attribute frozen upper-only regressions to R4c.

A **fresh, post-recovery compatible JUnit execution** completed **623/623 PASS**, 61 XML suites, 0 failures/errors/skips, `BUILD SUCCESSFUL`: `build/pursuit33-r4c-standcenter-20261108/build/p33-source-locked-junit-full-20261108.log`, SHA256 `1F8DB34AD856E370A9D67E85A26EFB16BC9FEAF93CB8D461BFB09941A2D2746E`. Source/test/manifest hashes were checked unchanged before and after.

The independent physical-safety auditor compared **10 prior registration methods with 41 current methods**, finding **31 genuinely new, independently registered, physically triggered and individually passing safety GameTests** with no duplicated batches. Output `build/pursuit33-r4c-standcenter-20261108/build/p33-independent-31-physical-safety-audit-20261108.json` SHA256 `F1B879AC117D8B0D5E8A1D2B78B1EA99A1CAE5C8FC202C89C20BD6D84817546B`. The original pursuit parser found **30/30 independently PASS**, 0 unknown/invalid, 15 ground and 15 canopy, and produced new nonoverwriting individual CSV/JSON/trace evidence at `build/pursuit33-r4c-standcenter-20261108/build/p33-source-locked-original30-evidence-20261108/`. The independent geometry, support, embed, ordered-tick and target-identity audit verified **693/693 trajectory observations**, 0 hard failures, with one **preserved** bounded `CLIFF_SWITCHBACK` tick-40 onGround/support sampling warning. It does not certify unseen intermediate ticks; the original per-tick physics GameTest checks these. Audit SHA256 `91FC4875BD795B54944F3506EC95F5677E4A2502FFEA30BFCD733C592515703A`.

### Actual deployment chronology and controlled percentages

The **last two binaries actually installed in the normal Prism `crossed` instance** were the saved predecessor SHA256 `B8D32350843FD012AC0ADBFED071A95BBC3292D1870B527651EAFD3BAB1A8EA0` (Nov 6 pillar-approach R3 **manual test** build, 902,609 bytes, later backed up as `20261107-131904140-crossed-nomad-0.1.0.jar`) and the current approved R4c SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C` (905,087 bytes). The earlier installed `1DCFCEF9...` preceded B8; `06ADC4...` preceded 1DCF. The B8 binary does **not** have a verified like-for-like 30-case dataset. **Never assign independent experimental R4b source percentages to the B8 production history** or represent missing prior data as zero.

| Controlled 30-case near-six | Last previous installed B8 | Approved exact R4c (437 PASS) | Separate frozen upper (438 PASS) | Uninstalled p33 (439 PASS) |
| --- | ---: | ---: | ---: | ---: |
| Ground | N/A (no matched binary data) | **5,551/6,515 = 85.2034%** | 5,545/6,515 = 85.1113% | **5,545/6,515 = 85.1113%** |
| Canopy | N/A | **5,835/6,705 = 87.0246%** | 5,835/6,705 = 87.0246% | **5,835/6,705 = 87.0246%** |
| Overall | N/A | **11,386/13,220 = 86.1271%** | 11,380/13,220 = 86.0817% | **11,380/13,220 = 86.0817%** |

**Visual percentage chart (common scale, approximately one solid block per five percentage points; N/A is not 0):**

```text
Ground   R4c    █████████████████   85.20%    frozen upper 85.11%  | p33 85.11%
Canopy   R4c    █████████████████▍  87.02%    frozen upper 87.02%  | p33 87.02%
Overall  R4c    █████████████████▏  86.13%    frozen upper 86.08%  | p33 86.08%
Prior installed B8: N/A, no source/binary-locked comparable percentage.
```

All 30 physical p33 case numerators/denominators are saved separately in `build/pursuit33-r4c-standcenter-20261108/build/p33-per-case-near6-source-locked-20261108.csv` SHA256 `650322F430B62751857C3ED565FB8543C683B66EE2C243205554B2784E0CAFBF`. Six fewer near-six ticks than exact R4c are localized to `G02_ZIGZAG`: p33 351/391 versus R4c 357/391. These are distinct controlled executions, not a statistical confidence interval or natural matched A/B. The frozen upper remains a distinct experimental Prism installation, and its historical **438/438**, **623/623**, **31/31**, **30/30**, **693/693** receipts are preserved rather than reassigned to p33.

### Physical cause, narrow repair and missing route regression

Real exact-R4c physical RED in `build/pursuit33-r4c-standcenter-20261108/build/p33-exact-r4c-3case-real-route-reissue-red-20261108.log` SHA256 `56B4DB0A555EB5EB09C1EE1BAC9C90FB3869BBC710485505B1FF9D70CD113A7B` proves a still-owned real incomplete same-Path two-node route was redundantly issued with navigation revision **17 to 18**. p33 applies a **bounded exact-owner no-op** only to genuinely live, safe, incomplete and byte-equivalent route topology, after actual supported cobblestone construction, with matching live player UUID, objective/task/token/dimension, time, ownership revision, live path object, safe loaded supports and no competing active higher-priority route; all changed route commands still proceed. The **focused real physical 2/2 green** log `build/pursuit33-r4c-standcenter-20261108/build/p33-real-equivalent-partial-2case-green-and-topology-negative-20261108.log` SHA256 `5D58386597ED6B2053FACE1ACDE4FF3DDAA821134B5B22A3B23417E4114BAA5D` contains an actual `KEEP_EQUIVALENT_OWNED_PARTIAL` event at world tick **246** retaining revision **17** while distinct changed-topology reissues remain possible. The **439-case full run has ZERO such KEEP events**; its independent probe witness is not itself a new Goal admission. Thus the strong causal RED→GREEN proof is **narrow focused movement-command continuity**, not height retention or natural chasing.

The **unregistered strict physical height-recovery test remains genuinely RED on exact R4c and on p33** and must not be counted green. In its separate real-world fixture, the Named physically places cobblestone and debits budget, launches, lands grounded on attained Y66, and adopts a safe incomplete lower-FIRST/higher-TERMINAL route although a separate genuinely supported complete +1Y walking route exists. It descends and does not regain the higher stand within the test's bounded 36 ticks. In the actual dark-forest log, tick **598** first selects a changed lower-first partial after Y66 landing, tick **600** redundantly reissues it, tick **604** begins the physical descent and tick **608** grounds at Y65; skipping the *later* duplicate cannot correct the *earlier* route selection. Natural dark stand geometry additionally has no equally certified nearby safe higher walking route, so the strict controlled fork does not establish an available natural upward remedy. Do not invent supports, claim a `USABLE`/`UNKNOWN` probe as `FAILED`, veto all descents or preempt safe complete vanilla/V3/parkour.

Remaining potential guard validation gaps include post-step physical proximity to the retained stand, stalled partial timeout, current target-block drift and explicit foreign lease/owner boundary negatives; the surrounding code mitigates some conditions but no new GameTest proves every one. There is no verified 64-Named improvement or permission to raise per-tick planner/probe caps.

### Actual natural-world gate, resource cleanup, next work

A first unique p33 dark trial was **invalid harness**, not AI failure: the clone missed the prior R4c `pursuit_matrix.py` Python helper. Its logs/world were preserved, the byte-identical helper was copied from isolated R4c (SHA256 `7E637C244CC3F1DF21FA60C02CAAF9FF542FB7CCDB8C672F16AD438563AE9CEC`), and the test-only PowerShell wrapper's lingering-child cleanup was reinforced before a separately named retry.

The corrected `-90855147` natural dark **50.04s valid** p33 moving-Survival-player chase, revision `p33ContinuityDarkA2Nov08`, observed **189/250 = 75.6%** near-six when the runner was on leaves, runner **199.84 physical blocks** and **32 crown transitions**, leaf occupancy **82.5%**, Named **+9.17Y physical ascent** and closest gap **0.01**, with average/P95/P99 MSPT **3.4/5.6/6.0ms**. Result JSON SHA256 `6E3CC88408780FC27FBF526C07A0B7639AB5801C9D35FF904BF3A7C71617ECB3`, raw server log SHA256 `90E7994725EE1658846AFCB31FC240C59E39F3DA5644CFE2E89167DEB66CAF18`. Crucially **zero `KEEP_EQUIVALENT_OWNED_PARTIAL` guard activations**. This attractive single result **cannot be caused by the new guard** and cannot establish superiority over variable historical valid R4c dark runs (e.g. 1/252 or 14/243 fresh moving-player controls, versus older 76/251 or 115/251 controls). Exclude largely stationary historical runs from causal comparisons.

Since the required causal natural trigger failed, **no candidate mountain or strict V4 `-ChallengeGap` birch trials and no new 64-Named candidate benchmark were warranted**; label them unverified, not passing or failing. The existing separate real 64-Named exact-R4c-derived *diagnostic* measured **181 real ticks**, a moving runner with 49.332 physical blocks, all 64 Named alive, only **5.984 TPS**, mean/P95/P99 MSPT **162.0/359.9/468.3ms**, and genuine global planner **395/451** admissions / probe **2,389/3,394** admissions across eight 20-tick windows; this is not p33 performance, and real throughput still blocks promotion.

The complete nonoverwriting machine-readable p33 release manifest is `build/pursuit33-r4c-standcenter-20261108/build/p33-source-locked-final-audit-20261108.json`, SHA256 `38A278D3C039AA76F67ABC25E6A8EB24A3A00A460CC4BCD5B04132A9B69876A2`. Historical logs, worlds, user saves, source/prototype clones and original dirty changes remain preserved. Normal Prism `crossed` still has one active approved R4c JAR SHA256 `ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C`; separate `crossed-upperbridge-playtest-20261108` retains its isolated experimental JAR SHA256 `C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D`. Neither was edited. Unrelated user server on `25565` was never touched; test `25672/25673` listeners stopped, candidate `run/server.properties` restored SHA256 `C150D628ADA0F3E4E3E52351CE10C87A8AB7EFE5A745DEE251CC476857FE3F90`.

**Engineering next target:** a *new bounded exact-R4c-derived* fix for the **first harmful post-step owner handoff**, with collision-complete certified terrain, true leases and fresh same-tick `FAILED` authority where mutation is involved; strict physical altitude RED→GREEN and negative controls before matched repeated natural dark, mountain, strict V4 birch and actual high-load MSPT/plan/probe acquisition gates. This p33 no-op continuity experiment stays uninstalled and is not a substitute.

## 2026-11-08 p35 stabilized R4c-derived post-step candidate: independently audited no-release checkpoint

Scope and authority: this section is the source-locked p35 experimental checkpoint only. It does not replace approved R4c, merge into the dirty main tree, supersede earlier experimental evidence or authorize deployment. The exact R4c Goal used for ancestry has SHA256 C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F; p35 Goal SHA256 9CD8A74D3D21825C42BE7E0D803961AC81DC1EF5A5023CE656D7C49E229D74F1; p35 new physical fixture SHA256 DA3C5EF382BB3F8453A47B9E5BE9225D9E9A6253C1C25C19AE654AD5F8819D53; full 35-entrypoint manifest SHA256 674440EB9EF7AAD8875762E719B71E0D40181E8F0AF79C8C174A11F6E1808FD0. The exact compiled p35 Goal class SHA256 is 3E32E226C13F9A74D4B58D9AF77821A68384E9F7842D582A5CC2A819D5BE22F7.

Physical compatibility receipts: full source-locked Minecraft GameTests 443/443 PASS (log build/p35-source-locked-full-443-minecraft-attempt1-20261108.log, SHA256 53F930B6152CFD535EFB18518F810F96654755B31F64D69DB7CAAE7CE9DF708E); fresh compatible JUnit 623/623 PASS in 61 suites, zero skips/errors/failures (log build/p35-source-locked-full-623-junit-20261108.log, SHA256 C78A555805BC695E489F35C02C5369456C45D23AAAA3435FE9E48CBAABB7D31C); six additional registered post-step physical tests 6/6 PASS (log build/p35-focus-six-no-wasted-probe-final-20261108.log, SHA256 7B40BF8E8E11ABF7EC992B2955B181E426B44FB8A64E33E656BA6F29D3D47FE7). The six demand real PLACE_STEP, cobblestone and -1 budget, takeoff/grounded landing, native two-route competition, supported +1 height recovery, real support removal (both original cobble and separate upper stone), distinct same-position live Survival-player replacement, 14-node newly complete player-route takeover, and a separate true complete downhill/uphill negative. The route preemption case demonstrates new certified complete adoption and physical progress, NOT traversal of all 14 nodes.

Independent source/log auditor: 31 genuinely new GameTests individually registered, physically triggered and passed, not merely annotated (build/p35-source-locked-31-safety-443-20261108.json SHA256 6DE211333C8F4C0C3549D3905881080DC00EB18334A7429A2CCCBDB72A450EE2). All original 30 pursuit cases separately PASS; audit 693/693 physical trajectory observations, zero hard violations and exactly one bounded CLIFF_SWITCHBACK tick40 onGround/support sampling warning (build/p35-source-locked-693-audit-443-20261108.json SHA256 043FDAFB96E0137F1AF29616FA680D7D3A8CDB453FDD0BBFB6617E1193D9D9C8). Preserve that warning, rather than silently counting it as zero warnings.

### Last two *actual* production installations versus isolated experiments

Previous normal Prism installed manual pillar binary SHA256 B8D32350843FD012AC0ADBFED071A95BBC3292D1870B527651EAFD3BAB1A8EA0 has NO binary-matched controlled 30-case near-six counts, so its percentages are N/A, NOT 0. The approved/current normal Prism R4c JAR SHA256 ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C is the only current production baseline. Frozen upper, p33, p34, p35 and p36 are experiments, NOT the earlier installed production binary. The separate upperbridge playtest Prism JAR stays frozen SHA256 C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D.

| Source / installation | Ground within 6 | Canopy within 6 | Overall within 6 | Status |
|---|---:|---:|---:|---|
| Previous normal Prism B8 production | N/A | N/A | N/A | Historical installed, no compatible measurement |
| Approved/current normal Prism R4c | 5,551/6,515 = 85.2034% | 5,835/6,705 = 87.0246% | 11,386/13,220 = 86.1271% | Only approved baseline |
| Frozen upper R4c-derived experiment | 5,545/6,515 = 85.1113% | 5,835/6,705 = 87.0246% | 11,380/13,220 = 86.0817% | Unqualified experiment |
| p33 owned-path continuity experiment | 5,545/6,515 = 85.1113% | 5,835/6,705 = 87.0246% | 11,380/13,220 = 86.0817% | Uninstalled experiment |
| p35 stabilized post-step experiment | 5,545/6,515 = 85.1113% | 5,835/6,705 = 87.0246% | 11,380/13,220 = 86.0817% | Uninstalled experiment |

Readable percentage comparison chart (precise labels authoritative, bars are visual only; horizontal scale starts at 80%, each # roughly 0.5 percentage point):

~~~text
GROUND   R4c  ##########     85.2034%
         p35  ##########     85.1113%   -0.0921 percentage point
CANOPY   R4c  ############## 87.0246%
         p35  ############## 87.0246%    0.0000
OVERALL  R4c  ############   86.1271%
         p35  ############   86.0817%   -0.0454 percentage point
~~~

P35 is six near-six ticks WORSE than exact R4c in this controlled suite, with unchanged canopy. Individual source-locked p35 CSV build/p35-original30-per-case-near6-443-20261108.csv SHA256 B3A09608BE4AAECF904CA850147D619ED019F11EC2AF83CA16BC0FC3C9ADF527 (actual independently parsed 30 distinct JSON receipts). Neither this tiny difference nor a single independent natural run establishes real-world superiority or general inferiority with statistical confidence.

### Each original pursuit case, source-locked near-six numerator and denominator

| Case | Terrain | PASS/FAIL | Near-six / observations | Within 6 % |
|---|---|---|---:|---:|
| CLIFF_SWITCHBACK | canopy | PASS | 407/481 | 84.615385% |
| DESCENDING_RIDGE | canopy | PASS | 317/381 | 83.2021% |
| DESTROYED_SUPPORT | canopy | PASS | 382/461 | 82.863341% |
| DIAGONAL_GAP | canopy | PASS | 357/391 | 91.304348% |
| FOLIAGE_DETOUR | canopy | PASS | 354/431 | 82.134571% |
| HIGH_CROWN_REVERSAL | canopy | PASS | 374/401 | 93.266833% |
| INTERRUPTED_BUILD | canopy | PASS | 511/561 | 91.087344% |
| LATERAL_CUTBACK | canopy | PASS | 365/411 | 88.807786% |
| MOVING_CROWN_RUNNER | canopy | PASS | 319/351 | 90.883191% |
| OAK_ASCENT | canopy | PASS | 482/541 | 89.09427% |
| STRAIGHT_GAP | canopy | PASS | 283/321 | 88.161994% |
| THREE_CROWNS | canopy | PASS | 422/471 | 89.596603% |
| TRUNK_DETOUR | canopy | PASS | 330/401 | 82.294264% |
| TWIN_TREE_ASCENT | canopy | PASS | 512/601 | 85.191348% |
| ZIGZAG_CROWNS | canopy | PASS | 420/501 | 83.832335% |
| G01_LONG_FLAT | ground | PASS | 185/236 | 78.389831% |
| G02_ZIGZAG | ground | PASS | 351/391 | 89.769821% |
| G03_DOUBLE_REVERSAL | ground | PASS | 409/441 | 92.743764% |
| G04_STAIRS_UP | ground | PASS | 364/441 | 82.539683% |
| G05_STEEP_HILL | ground | PASS | 382/476 | 80.252101% |
| G06_JAGGED_STEPS | ground | PASS | 332/411 | 80.778589% |
| G07_TERRACED_DESCENT | ground | PASS | 364/426 | 85.446009% |
| G08_SHARP_CORNER | ground | PASS | 355/426 | 83.333333% |
| G09_SLALOM_WALLS | ground | PASS | 421/501 | 84.031936% |
| G10_LOW_CEILING | ground | PASS | 351/406 | 86.453202% |
| G11_LATERAL_CUT | ground | PASS | 390/451 | 86.474501% |
| G12_DYNAMIC_WALL | ground | PASS | 374/451 | 82.926829% |
| G13_OPENING_GATE | ground | PASS | 363/476 | 76.260504% |
| G14_ELEVATED_GAP | ground | PASS | 422/471 | 89.596603% |
| G15_SUSTAINED_COURSE | ground | PASS | 482/511 | 94.324853% |

### Each of 31 genuinely new independent physical safety registrations

Each row below is independently registered and the 31/31 physical-trigger auditor verifies matching physical receipts, not just source annotation.

| Batch | Required GameTest method | File |
|---|---|---|
| named_live_step_action_cell_occupied | externalSolidBlockAtActionCellRejectsSelectedStep | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_live_step_stand_cell_occupied | externalSolidBodyCollisionAtStandRejectsSelectedStep | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_live_step_target_dies_during_windup | realTargetDeathInvalidatesLiveReservedStep | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_live_step_player_gamemode_creative | realSurvivalPlayerBecomingCreativeCancelsSelectedStep | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_live_step_player_gamemode_spectator | realSurvivalPlayerBecomingSpectatorCancelsSelectedStep | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_live_step_builder_killed_precommit | namedOwnerDeathReleasesItsUncommittedConstruction | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_live_step_builder_nether_transfer_precommit | namedOwnerDimensionTransferReleasesItsOldWorldConstruction | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_live_step_foreign_route_release_isolated | foreignActorCleanupCannotRevokeOtherBuildersRealLease | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_two_owned_routes_foreign_release_isolated | foreignActiveRealConstructionLeaseCannotEvictOtherOwner | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_connected_survival_logout_precommit | realConnectedPlayerLogoutCancelsItsUncommittedBuild | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_same_uuid_new_live_player_entity_precommit | reconnectedSameUuidMustNotInheritFormerPlayerEntityLease | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_committed_step_target_dies_after_debit | targetDiesAfterIrreversibleRealStepKeepsSupportAndExactDebit | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_committed_step_builder_dies_after_debit | builderDiesAfterIrreversibleRealStepKeepsSupportAndExactDebit | NamedCrewBuiltStepHeightRetentionGameTests.java |
| named_postcommit_player_becomes_creative | creativeTargetRevocationAfterActualMaterialDebit | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_connected_player_nether_transfer | connectedTargetLeavesDimensionAfterMaterialCommit | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_builder_nether_transfer | actualNamedBuilderLeavesDimensionAfterMaterialCommit | NamedCrewPostcommitSafetyGameTests.java |
| named_actual_committed_step_gamerule_revoked | revokeWorldModificationPermissionOnlyAfterRealPlacement | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_external_landing_solid_collision | externalLandingCollisionAfterIrreversibleStep | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_real_connected_player_logout | connectedPlayerLogsOutOnlyAfterActualCommittedSupport | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_exact_same_uuid_player_rejoin | sameUuidPlayerRejoinsOnCommittedSupportButCannotRepeatOldStep | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_spectator_noncolliding_target | actualConnectedTargetBecomesIntangibleSpectatorAfterCommit | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_connected_player_nether_overworld_aba | connectedPlayerLeavesAndReturnsToSameDimensionAfterCommit | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_builder_nether_overworld_aba | actualBuilderLeavesAndReturnsToSameWorldAfterCommittedDebit | NamedCrewPostcommitSafetyGameTests.java |
| named_postcommit_destroy_occupied_built_step_support | physicallyLandedNamedFallsAfterItsBuiltSupportIsDestroyed | NamedCrewPostcommitSafetyGameTests.java |
| named_actual_fresh_same_tick_failed_on_committed_step | immutablePhysicalCommitRequiresActualFreshSameTickFailedProbe | NamedCrewFreshProbeSafetyGameTests.java |
| named_live_water_flows_into_action_cell_precommit | liveFluidOccupancyCancelsSelectedStepUnlikeSolidObstruction | NamedCrewFreshProbeSafetyGameTests.java |
| named_real_complete_safe_staircase_opens_during_windup | newlyOpenedEntirelySafeVanillaRoutePreemptsOldConstruction | NamedCrewFreshProbeSafetyGameTests.java |
| named_foreign_cleanup_while_real_completed_corridor_retained | foreignRouteReleaseCannotDestroyActualCompletedConstructionCorridor | NamedCrewFreshProbeSafetyGameTests.java |
| named_live_noncolliding_cobweb_stand_precommit | passableCobwebStandObstructionCancelsRealStepWithoutDebit | NamedCrewFreshProbeSafetyGameTests.java |
| named_world_permission_reenabled_fresh_authorized_step | restoredGriefingPermissionRequiresNewFreshRealStepAuthority | NamedCrewFreshProbeSafetyGameTests.java |
| named_real_connected_target_nether_observed_and_back_precommit_aba | realConnectedSurvivalTargetReturnsFromNetherDuringOldWindup | NamedCrewWorldReturnSafetyGameTests.java |

### p35 real moving-Survival dark-forest natural result and causal limitation

Unique isolated p35 revision p35StabilizedDarkA1Nov08, dark-forest seed -90855147, valid 50.08s/1,011 ticks, actual moving Survival player 202.66 blocks, 30 verified trunk transitions, 80.3% leaf occupancy. Near-six while runner physically on leaves was **43/237 = 18.1435%**; Named moved 193.51 physical blocks, maximum physical ascent +5.25Y, closest gap 4.86. Mean/P95/P99 MSPT 6.7/19.2/27.3ms. Result run/forest-five-seeds-20261105/canopy-sustained-seed3--90855147-p35StabilizedDarkA1Nov08/result.json SHA256 5905F3C530BA112093427AD7C15CA94C3472508774D3ABBA854C88A8496DFFAE; source-locked natural server log run/forest-five-seeds-20261105/canopy-3-p35StabilizedDarkA1Nov08-server.log SHA256 D1F2E1320C84F1D2709F06C8F979D371C6C2FD47503B4EDDD29A588805D058A5; trial log SHA256 84DC6A4220015EB207A613ADBF21CCADCA735DCFF5DFBBD9AFF87894D606DA81. The source was compiled before the run and Fabric dev classpath loaded crossed_nomad 0.1.0 on Minecraft 1.21.1; no experimental JAR was installed.

Critically, the tag produced 18 diagnostic POST_STEP_SPUR_CHECK records but **zero POST_STEP_SUPPORTED_UPWARD_SPUR activations**. Three successful real built steps landed t337 at Y67, t506 at Y68 and t533 at Y69. At t341 and t507 a budgeted upper-stand candidate scan returned chosen=null: no temporally existing supported, collision-clear, closer +1 adjacent stand was demonstrated (later-built cobble cannot count retroactively). At t534, after Y69 supported landing, the player was 11 horizontal blocks away (121 squared > short-spur 100 cap), and the first real useful incomplete lower-first player partial was issued request103->104, reissued at t536 and physically dropped starting t541 to Y66 at t549. No safe +1 supported adjacent or radius4 equivalent was demonstrated in persisted Anvil data. A new source cannot invent a missing support, blanket-ban necessary descent, or transmute USABLE/UNKNOWN probes into FAILED mutation authority. No controlled matched natural R4c/p35 A/B yet, no p35 mountain 424242 or strict birch V4 7451921, and no p35 source-specific 64-Named performance qualification; the earlier 5.984 TPS high-load diagnostic belongs to a different source and is unacceptable release proof.

### Independent authority audit and release decision

The p35 complete-route successor stopping bug is fixed: central rememberOwnedPath clears stale spur metadata on successful new route installation, and old spur cleanup stops only exact original owned Path+revision, never a newer certified complete route. The previous wasted second planner/probe admission when liveComplete exists is fixed by !liveComplete; an unused genuinely pre-reserved unit when a fresh probe later changes classification is conservative consumption, not a cap bypass.

Remaining meaningful gaps: (1) same real moving player's small diagonal block drift can trigger generic early objective invalidation before the otherwise valid postStepSpur's exact owner/support check, prematurely stopping safe MOVE; (2) native EntityNavigation.recalculatePath replaces a Path without incrementing its issued navigation command revision, potentially leaving stale ownership metadata and missing original support safety rechecks; these require true physical active-spur negative tests, not mere source speculation about unsafe world movement; (3) foreign active task, genuine active second Named lease, connected Nether/Overworld ABA, same-revision recalc plus original support removal, midair removal and long short-path support negatives are not all proven on an active postStepSpur. Existing 31 generic safety cases do NOT prove these changed-feature-specific permutations. R4c remains sole baseline; p35 is a non-releasing experimental candidate with verified narrow controlled recovery, NOT demonstrated general natural advantage.

Do not deploy p35. Preserve all original p35/p34/p33 and frozen upper logs, worlds, builds, backups and unmodified dirty main. The normal Prism approved JAR and upper playtest JAR hashes remain as listed above, unrelated Minecraft PID16480 port25565 was preserved, ports25672/25673 were clear after p35 natural trial and run/server.properties restored SHA256 C150D628ADA0F3E4E3E52351CE10C87AAB7EFE5A745DEE251CC476857FE3F90. Source-specific corrective R4c-derived p36 experiments must be recorded separately, with their own RED/GREEN, fresh full compatibility, natural and performance gates, before considering any release.

## 2026-11-08 p36 provisional installation: user-authorized and verified

At the user's explicit later request, p36 was provisionally deployed to the normal Prism crossed instance with full SHA verification and a rollback backup. This updates the install status stated in earlier p35 NO-RELEASE sections, not the historical evidence they describe. The upperbridge playtest instance remains frozen, p35 is NOT installed, and any subsequent source candidate remains separate.

Exact R4c baseline Goal SHA256 C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F. P36 was independently assembled from exact approved R4c source (260 files) plus the explicitly selected three-file p35 overlay, then one small guarded Goal correction. Source-specific p36 Goal SHA256 21449CC2459BCE39D565AC0778FE22DEAC69D949579D140F175B68B67BD9D846; post-step physical fixture SHA256 64B5BA39D8DF63475AFDCC6FF34D43A9D9D80E95312BB1DF42C0ED319B09EBDE; full 35-entrypoint GameTest manifest SHA256 674440EB9EF7AAD8875762E719B71E0D40181E8F0AF79C8C174A11F6E1808FD0.

The genuine physical same-Survival-player diagonal-drift ownership bug was reproduced RED against pre-fix p35-equivalent code (6 pass, 1 required RED); RED log SHA256 4B13724329EB33FF4F7CC83BC52584F1AA244AFCEBEF741EB11E8C3B6825223E. After p36's only Goal hunk, seven focused physical tests PASS, including real PLACE_STEP, actual cobble/material debit and takeoff/grounded landing, live player diagonal X/Z movement on supported leaves, exact navigation request15 preserved at t66 and t67, and real supported +1Y recovery by t72 with travel0.86847 and 3D gap closure0.83020. GREEN focused log SHA256 2F6B78D53E86D7C925692B8AC7DDCA44D9F7EA7F4D2C6D00936D2A1F448D3193. Separate source+physical RED/GREEN auditor SHA256 0B7649A9F0865D5178DF88393B7332E73EA7BB321437C2DD927015724E96DED9.

P36 full source-locked Minecraft **444/444** PASS, log SHA256 0E76F1A19DC825EB6370D3730CDEEDE0D74FBC90D9DD8DE1985EAB3B615866A8. Fresh JUnit **623/623**, 61 suites and zero skips/errors/failures, log SHA256 C5BDEB737070295F1D903135543735561090411BC88774096C2C6699BAF36078. Independent 31 newly added physically triggered distinct safety registrations PASS 31/31, audit SHA256 D561FCCACBD7D5524A1437346116BEB8FF3E03D9352A49DAFF266475EB8B84CC. Original pursuit 30/30 PASS, physical trajectory observations 693/693 with zero hard failures and one bounded CLIFF_SWITCHBACK tick-40 support-sampling warning, audit SHA256 78EEB075F8D5093AB832EBE0EA10B17F6137A8DF25B47628F9ECA0A624B3FE51. All individual new-safety method names/physical receipt families are already explicitly enumerated in the preceding p35 section and independently reverified from the p36 full 444-log. P36 original30 evidence directory build/p36-source-locked-original30-444-evidence and per-case CSV SHA256 E91578CD2EC3DBC40E7B4929BDDCCFB995C7B7D16F07102B22EE1FEB879F828C.

### Actual installations, candidates, and near-six controlled measurements

| Build | Ground | Canopy | Overall | State |
|---|---:|---:|---:|---|
| Earlier installed B8 manual pillar binary | N/A | N/A | N/A | Historical, no binary-matched controlled 30-case evidence |
| Former approved R4c | 5551/6515 = 85.2034% | 5835/6705 = 87.0246% | 11386/13220 = 86.1271% | Backed up |
| Frozen upper experimental | 5545/6515 = 85.1113% | 5835/6705 = 87.0246% | 11380/13220 = 86.0817% | Separate upper playtest, not normal installation |
| p33 experimental | 5545/6515 = 85.1113% | 5835/6705 = 87.0246% | 11380/13220 = 86.0817% | Uninstalled |
| p35 experimental | 5545/6515 = 85.1113% | 5835/6705 = 87.0246% | 11380/13220 = 86.0817% | Uninstalled |
| p36 R4c-derived candidate | 5551/6515 = 85.2034% | 5835/6705 = 87.0246% | 11386/13220 = 86.1271% | NOW installed provisionally |

The restored six within-six ground observations come entirely from G02_ZIGZAG 351/391 in p35 to 357/391 p36. Do not claim that this proves a diagonal-spur safety guard improved unrelated flat-ground speed. The other 29 per-case counts match p35 and exact approved R4c aggregate. Earlier B8 historical production percentage is unknown, not zero.

### Source-locked original 30 individual pursuit receipts

| Case | Terrain | PASS/FAIL | Near6 / measured samples | Near6 percentage |
|---|---|---|---:|---:|
| CLIFF_SWITCHBACK | canopy | PASS | 407/481 | 84.615385% |
| DESCENDING_RIDGE | canopy | PASS | 317/381 | 83.2021% |
| DESTROYED_SUPPORT | canopy | PASS | 382/461 | 82.863341% |
| DIAGONAL_GAP | canopy | PASS | 357/391 | 91.304348% |
| FOLIAGE_DETOUR | canopy | PASS | 354/431 | 82.134571% |
| HIGH_CROWN_REVERSAL | canopy | PASS | 374/401 | 93.266833% |
| INTERRUPTED_BUILD | canopy | PASS | 511/561 | 91.087344% |
| LATERAL_CUTBACK | canopy | PASS | 365/411 | 88.807786% |
| MOVING_CROWN_RUNNER | canopy | PASS | 319/351 | 90.883191% |
| OAK_ASCENT | canopy | PASS | 482/541 | 89.09427% |
| STRAIGHT_GAP | canopy | PASS | 283/321 | 88.161994% |
| THREE_CROWNS | canopy | PASS | 422/471 | 89.596603% |
| TRUNK_DETOUR | canopy | PASS | 330/401 | 82.294264% |
| TWIN_TREE_ASCENT | canopy | PASS | 512/601 | 85.191348% |
| ZIGZAG_CROWNS | canopy | PASS | 420/501 | 83.832335% |
| G01_LONG_FLAT | ground | PASS | 185/236 | 78.389831% |
| G02_ZIGZAG | ground | PASS | 357/391 | 91.304348% |
| G03_DOUBLE_REVERSAL | ground | PASS | 409/441 | 92.743764% |
| G04_STAIRS_UP | ground | PASS | 364/441 | 82.539683% |
| G05_STEEP_HILL | ground | PASS | 382/476 | 80.252101% |
| G06_JAGGED_STEPS | ground | PASS | 332/411 | 80.778589% |
| G07_TERRACED_DESCENT | ground | PASS | 364/426 | 85.446009% |
| G08_SHARP_CORNER | ground | PASS | 355/426 | 83.333333% |
| G09_SLALOM_WALLS | ground | PASS | 421/501 | 84.031936% |
| G10_LOW_CEILING | ground | PASS | 351/406 | 86.453202% |
| G11_LATERAL_CUT | ground | PASS | 390/451 | 86.474501% |
| G12_DYNAMIC_WALL | ground | PASS | 374/451 | 82.926829% |
| G13_OPENING_GATE | ground | PASS | 363/476 | 76.260504% |
| G14_ELEVATED_GAP | ground | PASS | 422/471 | 89.596603% |
| G15_SUSTAINED_COURSE | ground | PASS | 482/511 | 94.324853% |

### Actual reversible deployment

RemapJar from final frozen p36 source succeeded; log SHA256 C0DC802A9A6B1910BF1D44B7967D368DDA568A87B2F65518A38D5E86CB37757F. Actual remapped artifact at build/pursuit36-r4c-owned-spur-continuity-20261108/build/libs/crossed-nomad-0.1.0.jar SHA256 D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90, verified real CrossedTraversalGoal.class and fabric.mod.json inside and no gametest class. A first attempted atomic File.Replace failed before altering installed bytes on Windows. Prior installed R4c was rechecked unchanged and verified timestamped backup stored; the later controlled staged copy succeeded.

Normal Prism instance crossed has exactly ONE active Crossed mod JAR at minecraft/mods/crossed-nomad-0.1.0.jar, SHA256 D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90, identical to remapped artifact. Previous R4c installed SHA256 ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C has exact backup %USERPROFILE%\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261108-162236928-crossed-nomad-0.1.0.jar, SHA matching old R4c. Deployment receipt build/pursuit36-r4c-owned-spur-continuity-20261108/build/p36-provisional-deployment-receipt-20261108.json SHA256 D9AFC3899C734ECE7FCEAAB5607E4663F3BE9A0950D883E6965100D74AF240A2. Frozen separate upperbridge-playtest JAR SHA256 C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D untouched; unrelated live Minecraft server PID16480 listened on 25565 throughout; test ports 25672/25673 clear after tests; dirty original main Goal SHA256 E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119 untouched.

LIMITATIONS: This was an explicit user-requested reversible pilot, not satisfaction of full release gates. No p36 moving-Survival matched dark -90855147 / mountain 424242 / corrected birch V4 7451921 natural source-specific trials, no current source-specific actual 64-Named TPS/MSPT benchmark, and real native same-request EntityNavigation.recalculatePath active upward-spur plus foreign task/lease/dimension ABA negatives are unproven. P35 natural dark had zero new short upper spur activation on actually unsupported canopy geometry; p36 does not invent upper supports or authorize mutation from usable or UNKNOWN probes. Isolated exact-R4c-derived p37 pursues the native path-recalc safety regression. DO NOT install unvalidated p37 or overwrite this backed-up p36 without its own fresh source-specific gates. Complete-route priority, task/lease/UUID/token/dimension, permissions, real collision/support and bounded global probe budget remain mandatory.

## 2026-11-08 p37 native recalculation: verified isolated source, NOT deployed

**Authority and ancestry.** The user-approved provisional normal Prism installation is p36, SHA256 D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90, not p37. The isolated p37 root is build/pursuit37-r4c-native-recalc-command-20261108, assembled from exact approved R4c 260-file source (Goal C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F) with precisely the three explicit p36 source overlays. Ancestry JSON SHA256 7CB133BB15002C01DF59E6C40825D10C1037EC38B43A25AD97B76FD1B656A601. The dirty original main and installed Prism files remain untouched.

**Genuine physically triggered RED.** In an active post-PLACE_STEP +1Y supported upward route, Minecraft EntityNavigation.recalculatePath replaced original Path object 1820796930 with new Path 1902213157 at tick62 on the SAME issued MOVE revision15. The new route remained safe and active at tick63, but p36 Goal lost exact Path ownership metadata. The null-safe nine-case run on unchanged p36 Goal produced 8 PASS, one required RED_NATIVE_SAFE_RECALC_LOST_OWNER. This proves **stale ownership metadata**, not that the mob physically stopped. RED log SHA256 EDF92608B1B8121B5C15A1FB84BE4C29A2D75A6927A11E5E17EC1AECB8F08123. Earlier test-only null-pointer failure is not claimed as a genuine RED. A separate physical recalc then real original-cobble removal test was already GREEN against p36; preserve this fact.

**Conservative p37 source fix.** Final Goal SHA256 9FB28B7A4B23130E306BE47083A085BC371067D2573CAF74A6650AC258FD58C4; navigator request mixin SHA256 211D2D0058442C576FABE38118117072C4E6F74DC1BA41733C467FAC31B082C0; request interface SHA256 F8A5FCE199D273662EA89BC3322C80E14E15BD459D4F17FDBBB6AAB18CC79F78; physical fixture SHA256 0606C600172D8C2ACB50C1C8427E3B9161DFA6861E028F388633472FE6693D8D. The navigator records actual native original/replacement Path identity for an unchanged request revision, invalidated by a new MOVE/stop. Goal rebinds both Path ownership snapshots BEFORE generic target-drift invalidation only for that witnessed native recalculation, exact Goal-issued request/destination, same live player and objective/token/dimension/permissions/lease, no foreign task/V3/parkour reservation, <=20-tick TTL, <=7-tick stall, and real loaded collision-safe fully supported short complete 2-4-node non-descending Path. Original built cobble must remain when still occupied. No synthetic Path, injected MOVE, new probe/cap exemption, fake support or construction permission relaxation.

**Physical GREEN and full validation.** Final provenance-aware focused run 9/9 PASS, with same revision15, genuine grounded higher arrival at tick73, physical travel0.8681 and player gap closing0.7513. After native recalc and actual original cobble removal, unsafe request15 stopped to revision16/path null at t63. Final focused log SHA256 B6BFE649CB48AF58441C01612950F775D2A76611CD5724534CD866549E408F37; independent source-and-physics RED/GREEN audit SHA256 3326E56E9F9CB7CDC192EBFDFFBFC54D8088FF2C998DDB251A4B32F362C97F39. Full 35-entrypoint manifest SHA256 674440EB9EF7AAD8875762E719B71E0D40181E8F0AF79C8C174A11F6E1808FD0. Fresh source-locked Minecraft GameTests **446/446 PASS**, log SHA256 8A64A655D66B61F781635874EBD01D259A75626588145ECD2C239057D7090CED. Fresh JUnit **623/623** in 61 suites, zero skips/errors/failures, log SHA256 3CE1FC88F3D80DD7680A5F187E35DA1CFDE59F5EB2D2F57E00914260E673819A. Distinct new physical safety **31/31** registered/triggered/PASS, audit SHA256 D990569D9609D86DF7CF3C187B9A5490C298541BC7F6271038BC1341BA98E03E. Original pursuit **30/30 PASS**, 693 physical trajectories, zero hard violations, exactly one known bounded CLIFF_SWITCHBACK grounded/support tick40 sampling warning; trajectory audit SHA256 A6EFAD1F6B14A84FC85188EE819AAF681A4D523B51E511E4DD48E6D02FCF4FF9.

**Controlled 30-case near-six comparison.** p36 installed: Ground 5551/6515 (85.2034%), Canopy 5835/6705 (87.0246%), Overall 11386/13220 (86.1271%). p37 candidate: Ground 5561/6515 (85.3569%), Canopy 5835/6705 (87.0246%), Overall 11396/13220 (86.2027%). Individual per-case CSV SHA256 84C1772C1A71AF9EC1E3A3C04C252AA360756E5B3521EBBC12DA7A21778ADB6B. All +10 near-six observations came ONLY from G02_ZIGZAG (357/391 to 367/391); other 29 unchanged. This small difference is **not** evidence of general chase-speed causality or source-specific natural advantage.

**Installation and release limits.** Complete p37 source/evidence receipt SHA256 A83F180CFB349E9F2FF086F46FCB59839D6F38FB2DA75EF08DD296DFF5E2F163. p37 remains UNINSTALLED, no p37 remapped release binary. Normal Prism has exactly one p36 Crossed JAR SHA D3026BFA..., preserved prior approved R4c backup SHA ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C, frozen upper playtest JAR SHA C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D. The unrelated 127.0.0.1:25565 Minecraft server PID16480 remains live, isolated ports 25672/25673 free, original dirty main Goal SHA E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119 unchanged. Missing release gates: matched real moving-Survival dark forest -90855147, mountain 424242 and corrected V4 birch 7451921, actual source-specific 64-Named TPS/MSPT/probe measurements, and combined active-spur native recalc with foreign lease/task/permission/dimension ABA negatives. The historic p35 dark run saw ZERO real upper spur activations where support did not exist; p37 cannot invent that geometry or blanket-veto useful downhill routes. Preserve provisional p36 and continue further isolated development before any p37 promotion.

## 2026-11-08 p38: 30 NEW required physical GameTests, full 476/476 GREEN, UNINSTALLED

**Exact source/deployment ancestry.** A fresh 260-file approved R4c source snapshot was copied FIRST, then the seven explicitly hashed p37/p36-derived source overlays. Two new p38 physical GameTest classes were added; the ten native-safety adversaries joined the existing active post-step fixture. All 30 cases are genuinely additional to the ORIGINAL 30, existing 31 new safety, and two p37 native recalc cases. p38 Goal SHA256 9FB28B7A4B23130E306BE47083A085BC371067D2573CAF74A6650AC258FD58C4 is byte-identical to the already validated p37 Goal, not a new p38 Goal behavior change. Approved exact R4c Goal SHA256 C322BC886930DF9611048AAEFAE299C210AF6E3997A8C5D91876C825E209866F; dirty original main Goal SHA256 E7011DE111729F44D0AA76E2492EE394C7491610E7573CC57F96686E50DC8119 remained untouched. Full 37-class manifest SHA256 37F428EAA061BB98B19FE0D0B0374E6274B8C7ED06842A3F33795F3407F558DE. New ground test SHA256 80B945796B304034EA1A1174D6777EC50AC82ED7D49EC522152318721B8F5C28, new canopy test SHA256 CB139DEB8FF7E0180F73D9C2DBA575F3AC0FB680CE4DC8E37268F4AF4452AE80, native fixture SHA256 EA3B0044F8AA30A2008C046D5FD75634FA64EBC3BAA3456BC94BE1AEA699FC72.

**Physically witnessed evidence:** 10/10 new ground focused (log SHA256 E84B7879525FA7206B20D0C58B0D413C514C76FC35D442AE62C2F25DEED4D8C0), 10/10 new canopy/elevation focused (SHA256 A1665011BBC159F6E9C0B25E65F93D801EFE19BDC9D2BE719DABA9C5890197A4), 19/19 native focused including ten new adversaries and nine previous cases (SHA256 A3FF87294C28B8C68263DCA20448C64C7BC243D650765FB3BD4CE1DE0B5F8D04), and combined 39/39 focused (SHA256 9688BF9FD12985DEBE671F56F782B6752AE2A6EBC8CDE3AAE0C3429E94C6BC40). Full source-locked Minecraft run: **476/476 required GREEN**, log SHA256 366C3CD880088D5B64FC2606217C65A722B3B732EC775A75ED55D85381C23F61. Exactly 30/30 *independently triggered and passed* in full suite, audit SHA256 BB81508AD5B6F01EEDBBE5C47BDBAE25DC8C26189B2B768727F1F5A148D99D74. JUnit **623/623**, 61 XML suites, 0 fail/errors/skips, XML audit SHA256 334FD651A27D3F3B31CE56FFC829BB4BD4B9D87A531286C2E8E54F4E58061520. Existing **31/31 real safety** audits SHA256 1CB57162DA18EA0FBF762250EFA31B39668BE8CFD8EBB0C3CC80B5E3EA9A55CC. Original 30/30 autonomous cases independently PASS with 693/693 trajectory snapshots, zero hard violations and one preserved CLIFF_SWITCHBACK tick40 support/onGround sampling warning, audit SHA256 66C2E17A768BF68EEC7EDE531AC9579F2DF9223220DBDDCD4CB8D2D70473072E.

### Full 476 suite: each genuinely new p38 test separately triggered and passed

Every row comes from the independently parsed full GameTest log: 1 physical trigger and 1 matching PASS per unique required test ID.

| ID | Distinct physical GameTest batch | Result | Trigger / pass |
|---|---|---|---|
| G38_01 | p38_ground_01_fast_live_runner | PASS | 1 / 1 |
| G38_02 | p38_ground_02_lateral_switchbacks | PASS | 1 / 1 |
| G38_03 | p38_ground_03_triple_hard_reversal | PASS | 1 / 1 |
| G38_04 | p38_ground_04_new_wall_while_running | PASS | 1 / 1 |
| G38_05 | p38_ground_05_reopened_offset_gate | PASS | 1 / 1 |
| G38_06 | p38_ground_06_low_roof_turnaround | PASS | 1 / 1 |
| G38_07 | p38_ground_07_downup_real_terraces | PASS | 1 / 1 |
| G38_08 | p38_ground_08_elevated_gap_with_reversal | PASS | 1 / 1 |
| G38_09 | p38_ground_09_three_staggered_walls | PASS | 1 / 1 |
| G38_10 | p38_ground_10_extended_moving_loop | PASS | 1 / 1 |
| N38_01 | p38_native_01_safe_lateral_drift | PASS | 1 / 1 |
| N38_02 | p38_native_02_safe_diagonal_drift | PASS | 1 / 1 |
| N38_03 | p38_native_03_upper_support_removed | PASS | 1 / 1 |
| N38_04 | p38_native_04_upper_headroom_blocked | PASS | 1 / 1 |
| N38_05 | p38_native_05_different_live_uuid | PASS | 1 / 1 |
| N38_06 | p38_native_06_complete_route_preempts | PASS | 1 / 1 |
| N38_07 | p38_native_07_foreign_move_revision | PASS | 1 / 1 |
| N38_08 | p38_native_08_permission_revoked | PASS | 1 / 1 |
| N38_09 | p38_native_09_task_replaced_after_recalc | PASS | 1 / 1 |
| N38_10 | p38_native_10_global_probe_contention | PASS | 1 / 1 |
| V38_01 | p38_vertical_01_sustained_oak_crown | PASS | 1 / 1 |
| V38_02 | p38_vertical_02_crown_lateral_switches | PASS | 1 / 1 |
| V38_03 | p38_vertical_03_connected_leaf_stairrise | PASS | 1 / 1 |
| V38_04 | p38_vertical_04_connected_leaf_descent | PASS | 1 / 1 |
| V38_05 | p38_vertical_05_broken_leaf_north_detour | PASS | 1 / 1 |
| V38_06 | p38_vertical_06_real_oak_log_trunk_detour | PASS | 1 / 1 |
| V38_07 | p38_vertical_07_leaf_roof_low_headroom | PASS | 1 / 1 |
| V38_08 | p38_vertical_08_removed_leaf_behind_chase | PASS | 1 / 1 |
| V38_09 | p38_vertical_09_narrow_connected_leaf_bridge | PASS | 1 / 1 |
| V38_10 | p38_vertical_10_two_separate_voids | PASS | 1 / 1 |

### Controlled original 30 scene comparison (same denominators)

| Terrain | Approved R4c / provisionally installed p36 | p38 (same behavior as p37 Goal) | Difference |
|---|---:|---:|---:|
| Ground | 5,551/6,515 = 85.2034% | 5,561/6,515 = 85.3569% | +10 samples |
| Canopy | 5,835/6,705 = 87.0246% | 5,835/6,705 = 87.0246% | 0 |
| Overall | 11,386/13,220 = 86.1271% | 11,396/13,220 = 86.2027% | +10/13,220 |

The sole per-case difference is G02_ZIGZAG, p36 357/391 vs p38 367/391. Source-locked original30 per-case CSV SHA256 AC1233C4C50743F0A08AC02E380FD9547C62D4ACF1D0BB441D216B53260A9A0C. p38 test additions cannot themselves be credited for this behavior: its Goal is byte-identical to p37. No stronger natural performance causality is established by this controlled 0.0756-percentage-point total difference.

**Contention safety, not production throughput:** New physical N38_10 spawned 56 real Named production AI and one moving Survival mock player. Logged 56 moving Named, player travel 8.585 blocks, 736 actual global-probe admissions with a maximum 32 on any server tick and 344 deferred/retry frames. This proves the bounded shared-probe ceiling inside its short fixture; it does not prove true isolated 64-Named server 20 TPS or MSPT percentiles. Source-specific matched natural moving-Survival dark-forest seed -90855147 (50 s), mountain 424242 (50 s), birch V4 7451921 with -ChallengeGap (45 s) and 64-Named performance remain unqualified for p38. Existing historic diagnostics cannot be substituted for source-matched comparisons.

**Release:** p38 UNINSTALLED. The normal Prism crossed instance remains user-authorized provisional p36 JAR SHA256 D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90. Exact approved R4c installation backup SHA256 ABE27D26C822C2873877121249F849F68BE4E2D5BABA54087E5E0D3D5F68C75C. Frozen upperbridge JAR SHA256 C2EAE331CB8C683E78E5729DBC140E23D6F4B003D29414DCD8C0E1D9F456E27D. Unrelated 127.0.0.1:25565 Minecraft remains protected; no old logs/worlds/candidates were overwritten by p38 audit.

## 2026-11-09 after 09:23 EST: p43 interim validation and source-specific blockers (NOT a release)

This later checkpoint supplements the earlier p43 milestones without changing the historical rows above. Full receipts, limitations and source-specific hashes appear in `docs/PURSUIT_P43_2026-11-09.md`, **2026-11-09 after 09:23 EST** addendum. As of this handoff, the prime is serially running the corrected baseline physical 485 GameTest gate. No successful corrected physical comparison has been accepted.

- **Primitive planner overlays:** full frozen-source **481/481 Minecraft GameTests**, **626/626 JUnit**, 30/30 new physical, 31/31 safety, original30/30 and **693/693 trajectory checks** (zero hard failures, one preexisting cliff transient); near-six **11,377/13,220**, exactly p41. Source Planner SHA `68A496F5E39B1CD00F6F586979C1D660854D8CFAF980F3DD4B4EEF766419B563`, log `build/p43-engineering-20261109/p43-primitive-r4c-full481-a1-full-minecraft-attempt1.log` SHA `D7D9EC58AD83C5DE4F9161BBFF47CBD13C45166DC33A9C3BE5444BD68A1406EB`, acceptance audit SHA `62A6DF72862FFC1A016F459CC959166C87F926DE08BEBCD9DC62D40FA261233C`. First source-matched 64-Named cliff control 9.083 TPS versus primitive 6.628 TPS (second primitive 7.709 TPS); fourth control 6.392 TPS had status **`STRESS_OK_FORCED_STOP`**. Only **four of six** cliff ABBAAB receipts exist; no reliable throughput benefit. Source `build/p43-engineering-20261109/campaigns/p43primitive-abbaab-20261109/results/p43-cliff-compare-{1-control,2-optimized,3-optimized,4-control}/` and attempt1 campaign log SHA `97E7C2FCCF5D8C6C07208853BC65FC99876B49444DE52AA32656E638DEBD04AA`.
- **Fair planner:** independent source-specific **481/481 GameTests**, **637/637 JUnit**, 30/30 new, 31/31 safety, original30/30 and **693/693 trajectories** (zero failures, same transient warning). Near-six remains **5,553/6,515 ground + 5,824/6,705 canopy = 11,377/13,220**, exactly p41. Fair Goal SHA `43F3A36B5A52CF167FD38517072C870841D91FE6CF6898DD50DA3F3C89DBD23C`; full Minecraft log SHA `27A1B739E02CBF6B28C063ED8AF3BBE409196DDB3E81CDE370E0DC7BEA32BB5B`, `build/p43-engineering-20261109/p43-fair-audits-attempt2/p43-acceptance-audit-verdict.json` SHA `E3A70F276874AB2535B2031DFF6AB237D26227662394980102D48934F340DB8A`. Functional GREEN does not establish scheduler fairness or production performance.
- **Real 64-Named fair profiler:** all 64 present in a moving Survival cliff fixture (49.499 blocks traveled), 0/180 near-six, observed 9.696 TPS. Of 35 actors that actually requested a planner slot, **seven received zero admissions** versus 3/30 in the earlier profiler baseline; **90 slots reported unused** across 231 aggregated tick summaries (834 admissions/1,407 requests). Twenty denied actors were eventually admitted, but a denial's age is not continuous eligibility. The aggregate log cannot independently verify the hard max-four-per-tick constraint or absence of slot waste. Profiler fair versus earlier baseline 9.696 vs 9.011 TPS is **not a matched uninstrumented A/B**, and the original trial receipt did not cryptographically include `trial.log`. Read `build/p43-engineering-20261109/p43-fair-profile-audit-attempt1-20261109.json` SHA `CB527509DCF88B9A525CCE937645CEAC9D6ECBA3679E05A8414F5BB1F3FBF5C0`, fair profiler source-tree SHA `7CE9FD5E7D67EFB1961C627941ABC789D5181C98BD060B6009A126276DE8F165`.
- **Physical fairness RED versus invalid support RED:** first p41-derived baseline 485 GameTest run finished **nonzero**, with actual repeated denied actor **196** while actor **176** was admitted twice, `P43_FAIRNESS_RED` (log line 1286). The original support-change fixture passed world-absolute `sourcePos()` into test-relative `TestContext.setBlockState/getBlockState`; its `P43_WORLD_CHANGE_RED` (line 1944) **does not prove an actual stale-support production mutation**. Source log `build/p43-engineering-20261109/p43-physical-gate-baseline485-a1-full-minecraft-attempt1.log` SHA `EA6442828C3D5EDC955983077E86334A7AEA19DE7479EBB7709D85ADD8CEFDB5`; original baseline preflight SHA `62DE1973CA41C71A40F6582ADA0623925D95D274898D9D5BF41A5A3958FE2233`. Isolated corrected test-only control lock `build/pursuit43-r4c-physical-gate-support-absolute-fix-20261109/p43-testfix-source-lock.json` SHA `13E07971D501A68F01892D9AC031019D8AA3058BC860794B1ABC1C3D5A01B43A`; independently copied fair correction lock `build/pursuit43-r4c-fair-physical-gate-support-absolute-fix-20261109/p43-fair-physical-support-absolute-fix-source-lock.json` SHA `DF4FB26A0E3CDA3E54B845A80709580582A96ED1E6359E37C8205D27E0E57E36`. Both corrected real-world 485 gates remain **unverified** at this interim point; leave running trials and frozen clone sources alone.
- **Search read reuse:** isolated `build/pursuit43-r4c-search-reuse-20261109` shows **626/626 JUnit**, zero failures/errors/skips across 62 XML suites, source lock SHA `1692D7F6E4DBF4A26A8DA90961970B0AF465B70244D43DDCACC99AF5B3872031`. This is **not measured** for 64-Named throughput, player pursuit or Minecraft physical safety. No performance mechanism should be promoted from the source hypothesis alone.
- **Still required:** prime must complete, independently audit and compare corrected-control and corrected-fair physical support/fairness GameTests; finish matched 64-Named uninstrumented AB with real physical/trial cleanup checks; verify source-locked natural **dark seed -90855147 50 s**, **mountain 424242 50 s**, **corrected birch V4 7451921 45 s with genuine `--challenge-gap`**, and actual **3+ Y-span** moving Survival vertical trial (prior terracefix1 only moved one Y). No natural or 3+Y performance/physics pass yet. **No release, no integration, no Prism install.** Installed provisional p36 SHA remains `D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90`; protect live 25565/PID16480, frozen clones, user worlds and all logs.

## 2026-11-09 after 10:13 EST: verified p43 continuation (append-only; NOT release acceptance)

This is a later checkpoint, not a rewrite of the older 09:23/10:13 interim or historical dirty work above. Completed gates below supersede only those earlier *pending* statements; all earlier failed attempts, source locks, worlds and their warnings remain preserved.

- **Corrected physical fairness, both full485 runs:** Corrected-control build/p43-engineering-20261109/p43-physical-gate-support-absolute-baseline485-a1-full-minecraft-attempt1.log and corrected-fair build/p43-engineering-20261109/p43-fair-physical-support-absolute485-a1-full-minecraft-attempt1.log each completed exactly **485** required Minecraft GameTests with **one P43_FAIRNESS_RED**, not GREEN. Their other three p43 boundary tests passed (actual removed source support, changed safe corridor, foreign release), and the other 481 tests passed by the complete-run summary. Both run the byte-identical corrected GameTest SHA256 **368D3FADC5F82FE62FCA29E77928862BF3AFCF99B30420B880EEEB36640264B1**. Independent receipt and per-file source-lock audit: build/p43-engineering-20261109/p43-corrected-support-absolute-full485-independent-audit-20261109.json SHA256 **4C0156850CC8E2F36EB36C0EB0FE4345E51868C25D3AF86A4282821677C31810**. Control RED actor 222 vs peer 176 over server ticks 13386?13635; fair RED actor 210 vs peer 207 over 13452?13477. PENDING marks real episodic reattempts, **not continuously READY eligibility**; neither test is a fairness RED-to-GREEN. The legacy foreign actor lacks its own active lease, and corridor PASS does not prove Goal adoption of the safe path. Do not infer more than the physical test actually asserts.
- **Search-reuse source-specific functional checks:** Frozen experimental source build/pursuit43-r4c-search-reuse-20261109 passed **626/626 JUnit** (62 suites), full **481/481** Minecraft GameTests and a separately source-locked **483/483** GameTest with two real-world planner-oracle cases: an actual **bedrock-to-dirt** change permits a legal BREAK consideration, and a **slab** has correct **standY + 0.5** planner parity. These verify planning legality/parity, **not autonomous action execution**. Full-run receipts: build/p43-engineering-20261109/p43-searchreuse-full481-a1-verdict.json (full log SHA256 8A938D3A337F44F74CA5D6EB283CFD1B60A91CDD5B057EC857D08418EDB06655) and p43-searchreuse-real-world483-a1-verdict.json (full log SHA256 3EA15EBD70B64D88639EC7F9C1A8A7A30388641D5F0931F858D5A9217AA72FDC). These are isolated validation, not an install or a proof of speed.
- **Six source-matched 64-Named cliff ABBAAB (A-B-B-A-A-B):** All six trial-meta receipts are **STRESS_OK**, 64/64 Named initially summoned and present/safe at final checks; one Carpet Survival player sprinted/moved forward, seed **424242** independently decoded from all six saved level.dat files, fixed source/properties and identical generated stress fixtures. Exact trials: build/p43-engineering-20261109/campaigns/p43reuse-abbaab-20261109/results/p43-cliff-compare-{1-control,2-optimized,3-optimized,4-control,5-control,6-optimized}/. Control mean **8.665 TPS**, reuse mean **10.213 TPS**, but paired ratios are **1.181, 0.805, 1.768** (optimized/control); descriptive geometric ratio 1.189 with very wide illustrative 95% interval **0.45?3.16**. One control trial had only 4/12 sampled Named moving versus 10/12 in its optimized pair. **0/1068** sampled Named-player Euclidean distances were <=6 blocks, player Y-span zero; this is an imperfect load test, NOT proven improved pursuit, closeness, or material TPS benefit. Actual per-trial MSPT mean/P95/P99, exact near6 denominators, evidence hashes and limitations: build/p43-engineering-20261109/p43reuse-cliff-sixtrial-independent-20261109.json SHA256 **2C1EEB6B5D03FBAC8AAAB112AB3111D3039520F04A8B0E9C9D6A70E405042116**. No forced-stop signatures were detected in these six runs; stop/debug commands were intentional.
- **Six matched flat ABBAAB trials:** Six source-locked **STRESS_OK**; mean TPS control **20.127**, reuse **20.141** (both near tick-rate ceiling), paired TPS differences **-0.012, +0.013, +0.042**, and near6 actor samples vary in both directions (control **26/516, 29/516, 34/516**; reuse **29/516, 19/516, 39/516** in trial order). This is negligible/mixed, not a demonstrated material benefit. Parent measured receipt build/p43-engineering-20261109/campaigns/p43reuse-abbaab-20261109/analysis/p43-compare-flat-independent-audit.json SHA256 **46B33A09B63DF70888A0BFDC3CE955522638831E1A285A529E26E77ED1F316A0**.
- **Terracefix2 vertical physics:** Preserved build/p43-engineering-20261109/campaigns/p43diag-first-20261109/results/p43-vertical-diagnostic-terracefix2/summary-unprofiled-post.json independently records true **7.0-block** Y-span (both preflight and loaded 64-Named chase), chase X travel 109.887 and a real Carpet grounded jump. But trial-meta is **STRESS_EXIT_1**, not STRESS_OK: **8/64 Named no longer present at final qualification**. The saved-world/tag investigation of V7M8 (source-only script build/p43-engineering-20261109/p43_terracefix2_v7m8_readonly_audit_20261109.py) found it absent by tag/UUID while V7M0 survived in the SAME forced chunk (0,-1). **Death versus unload/removal cause UNPROVEN**; do not assert chunk unload. Read-only saved-world audit was referenced with SHA256 prefix **30AD...** in the handoff, but its complete digest was not independently located in a persisted audit report in this workspace. A distinct source-only lifecycle probe exists at build/p43-engineering-20261109/p43-terrace-retention-worker6-20261109/WORKER6_HANDOFF.md; its instrumentation is not physically validated. This is a genuine physical descent but **NOT a 64/64-safe vertical PASS**.
- **Fairness research:** Real fair-profiler evidence remains **90 reported unused planner slots** over 231 aggregate request-tick summaries and **7 requesting actors with zero admissions** (including repeated callers); denominator, dormant ticket cadence and causality are not equivalent to continuous starvation or definitely avoidable wasted work. See build/p43-engineering-20261109/p43-fair-profile-audit-attempt1-20261109.json and p43-fair-endtick-queue-feasibility-worker3-20261109.md. New tick trace verification tool p43_fair_ticktrace_verify.py and speculative **reserve-one** research are **source-only/not physically validated**; do not call a fairness correction accepted.
- **Strict natural V4 A/B newly started; still pending:** Target scenarios remain dark forest seed -90855147 (50s), mountain seed 424242 (50s), birch V4 seed 7451921 (45s with genuine challenge-gap), with exact source/world/physical qualifications still required. Session sources: build/p43-engineering-20261109/natural/sessions/p43reusenat-20261109/ and build/p43-engineering-20261109/natural/p43_natural_ab_protected_chain_v2.py SHA256 **497BDABC7FED112E02D9C28D06CA78C647E8D910A0ABF06974C9EC4700E63F77**; host-guard correction is a NEW v2, while original v1 SHA256 **0433198A29C2626C3574716182D1311C75C94C824FCD085D0BD5B55AF3242AFD** remains unchanged, per natural/p43-natural-protected-chain-v2-source-lock.json. Running or partial receipts are **not a qualified strict natural campaign**. Await independent natural audit.

**Release guard:** Nothing above authorizes release, integration, replacement of the provisional protected Prism p36 JAR SHA256 **D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90**, or touching the user's protected Minecraft server **25565/PID 16480**. No Java/Gradle/Minecraft were run during this documentation-only continuation.

## 2026-11-09 post-10:14 EST: natural strict audit, search-reuse acceptance, and separate lifecycle (NOT a release)

This is an APPEND-ONLY continuation after the earlier p43 interim; every earlier source and historical dirty line is preserved. Prior pending statements describe their earlier checkpoint, not the latest status.

- **Source-locked natural V4 AB, six individually `PYTHON_OK`:** `build/p43-engineering-20261109/natural/sessions/p43reusenat-20261109/` holds the six control/candidate receipts with the same pinned route and spawn inputs. Eligible leaf near6 is **birch 198/416 control vs 314/411 candidate**, **mountain 226/248 vs 220/251**, and **dark 24/255 vs 53/252**. These fractions MUST NOT be called a valid near6 winner: strict independent auditor `build/p43-engineering-20261109/natural/p43reusenat-strict-attempt1-20261109.json` SHA256 **B0AFAFC6E10FA633A5630C6DA09B9EC5DA6B939D847FB6EBF8E2DF98F69D3FFF** returns **`REFUSED_NO_NEAR6_CONCLUSION`**, `winner:null`, from mismatched time-exposure bins, eligible leaf denominators/masks and missing persistent actor UUID continuity evidence (plus unequal dark/mountain sample counts). Individual `PYTHON_OK` is not global strict campaign qualification; use `natural/sessions/p43reusenat-20261109/results/{birch,mountain,dark}-0{1-control,2-candidate}/` and that session's source-lock/route plan for original evidence.

- **Search-reuse full acceptance completed:** `build/p43-engineering-20261109/p43-searchreuse-first-full481-audits/p43-acceptance-audit-verdict.json` SHA256 **60CF035EE44DF0BDB63320A8DB5DC095AFDEDF4C022871F2F5DBD167D8476723** records six independent audit commands each exit **0**: **new30/30**, **safety31/31**, **original30/30**, **693/693** trajectories with **one existing `CLIFF_SWITCHBACK` tick40 onGround/support transient warning**, exact near6, and **five moving-player straightness checks PASS**. The separately completed full **481/481** Minecraft log is `build/p43-engineering-20261109/p43-searchreuse-full481-a1-full-minecraft-attempt1.log` SHA256 **8A938D3A337F44F74CA5D6EB283CFD1B60A91CDD5B057EC857D08418EDB06655**; source manifest lock SHA256 **1692D7F6E4DBF4A26A8DA90961970B0AF465B70244D43DDCACC99AF5B3872031**. Overall near6 **11,386/13,220 vs source-matched p41 11,377/13,220**, difference only **+9 in G02_ZIGZAG** (ground **5,562/6,515 vs 5,553/6,515**; canopy **5,824/6,705 unchanged**). Straightness audit acknowledges S41_03's runner moved vertically out of the corridor; no new wall was inserted. These functional/safety passes are **not** a convincing performance or pursuit gain and do not authorize release.

- **Independent new terrace lifecycle run failed:** Source-only isolated `build/p43-engineering-20261109/p43-terrace-retention-worker6-20261109/` later compiled successfully (receipt `build/p43-engineering-20261109/p43-worker6-lifecycle-compile-attempt1.log`: `BUILD SUCCESSFUL`) and executed a separate 480-tick moving-Survival trial `results/p43-worker6-terrace-lifecycle-a1/`, status **`STRESS_EXIT_1`**, with **61/64** surviving Named. New `server.log` **lines 907?909** proves *this run's* `AFTER_DEATH cause=inWall`: **V7M8** tick577 at (0.5,77,-3.4), **V7M38** tick578 at (7.1,77,-0.1), **V7M39** tick578 at (8.2,77,-0.1); **lines 929?931** prove `UNLOAD reason=KILLED` ticks596/597. Evidence lock `results/p43-worker6-terrace-lifecycle-a1/worker6-trial-evidence-lock.json` SHA256 **194083D5E4783ECA4446A9D4951CA0CF53C24871579C3B2EB451D5F339431826**. Standalone read-only audit `build/p43-engineering-20261109/p43-worker6-lifecycle-a1-audit-console-20261109.log` reports **`qualified:false`** due incomplete summary/observations. The separate earlier **terracefix2** missing-8 incident does NOT thereby acquire a proven cause; never conflate the two tests/worlds. Original terracefix2 death versus unload cause remains **UNPROVEN**.

**Acceptance/release guard:** Search reuse remains experimental. Neither the +9 G02 sample difference, the unqualified natural comparison, nor the failed 61/64 lifecycle authorizes promotion. Still required: fully matched natural actor-UUID, eligibility-mask and time exposure; safe 64/64 genuine vertical; verified scheduler fairness RED-to-GREEN and reproducible performance benefit. Keep existing provisional **p36** Prism JAR SHA256 **D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90** installed and protect user server **25565/PID16480**. This is documentation-only, no Java/Gradle/Minecraft, release install or frozen-source edits.

## 2026-11-09 source-locked reserve-one rejection and v3 vertical retention (APPEND-ONLY; NOT release)

This is later evidence, not a rewrite of any earlier pending status or dirty history.

- **Reserve-one REJECTED despite JUnit GREEN.** Frozen build/pursuit43-r4c-fair-reserve1-20261109 source lock SHA256 **CD3AA37A8A4A0FDBC527CC419430D255A6E023B455212A10E5C4E78E5F2C8F0A** has **62 JUnit XML suites / 643 of 643 tests, zero failures, errors or skips**. Corrected support-absolute 485 physical clone build/pursuit43-r4c-fair-reserve1-physical485-20261109 source lock SHA256 **75A56F0BCC2464760528C7F42936A4643FA20615B24B433929CE9B1BD472A4D5** completed **485 required GameTests, 484 passing, one real required P43_FAIRNESS_RED**: actor **226** was denied again at server tick **13482** following first denial at **13348**, while peer **210** was actually admitted twice. The three other p43 physical boundaries **SOURCE_SUPPORT_REMOVED**, **FOREIGN_RELEASE**, and **TARGET_AND_SAFE_CORRIDOR** emitted PASS. Full log build/p43-engineering-20261109/p43-fair-reserve1-corrected-physical485-a1-full-minecraft-attempt1.log SHA256 **D0CF48E6BCB1DFE495EB874C1BD3700E94DC44BE7A198FA7B17DD782C8B72144** (RED line **1281**, boundary PASS lines **1939/4795/6831**, completion/failure **7454-7455**); verdict SHA256 **FD29C4A33241D88DBBB604ACD91B5704F9083FCF05DE68DFB15449EE93505500** (success:false). Corrected physical GameTest source SHA256 **368D3FADC5F82FE62FCA29E77928862BF3AFCF99B30420B880EEEB36640264B1**. Scheduler cap remains **4 actual plans/server tick, 32 probes/server tick and 1 speculative reservation**. **Reject reserve-one; no fairness RED-to-GREEN.**

- **Separate worker6 A1 deaths are proven inWall, not chunk unloading.** build/p43-engineering-20261109/p43-terrace-retention-worker6-20261109/results/p43-worker6-terrace-lifecycle-a1/ ended **STRESS_EXIT_1 with 61/64 Named**. **V7M8** died tick **577** at (0.5,77,-3.4) inside saved **coal_ore/moss_block**; **V7M38** and **V7M39** died tick **578** at (7.1,77,-0.1) and (8.2,77,-0.1) inside **clay**. Server events explicitly report **AFTER_DEATH cause=inWall** followed by **UNLOAD reason=KILLED** at ticks **596/597**, in forced chunks. The original script built a Y76 stone floor but omitted Y77+ spawn-grid clearing. High-confidence read-only A1 causal source: build/p43-engineering-20261109/p43_worker6_apron_causal_audit_20261109.json SHA256 **902CD838169969DEA890B5A7168608CCC098382FB777920497F570254CBD4C24**. **Do not transfer this cause to the earlier terracefix2 missing eight:** its death-versus-unload mechanism remains unproven.

- **V3 is a single pre-summon fixture correction, not changed pursuit AI.** build/p43-engineering-20261109/p43-terrace-retention-fixturev3-worker6-20261109/fixturev3-source-runtime-lock.json SHA256 **3A1B268A2F6677B1357323F33AC839BE558CD6894161E05AB96829117FC2F901**; exact one-command fixture diff SHA256 **C133AC589FA36B890377573AC6CEF16D38DDF29AD5BDFB3B360EDED6D1EDB9D8**. The added checked air clearance spans **x=-8..17, y=77..90, z=-42..42**, **before** 64 summons. Original 7Y terrace geometry/runner, movement physics, Goal/planner source, **hard 4-plan** and **32-probe** budgets are intact.

- **V3 retention GREEN does not qualify AI ascent.** Real run build/p43-engineering-20261109/p43-terrace-retention-fixturev3-worker6-20261109/results/p43-worker6-terrace-fixturev3-a1/ has **STRESS_OK**, **485 real pursuit server ticks**, **20.027 TPS**, true moving Survival runner **Y-span 7.0 and X-progress 109.241**, **64/64 final Named alive/present and no deaths**, **60/60 every-eight-tick full-UUID lifecycle masks retaining all 64**. Strict retention receipt build/p43-engineering-20261109/p43-worker6-fixturev3-strict-audit-attempt1-20261109.json SHA256 **FDA1D4F3A8AC01D852C0AB306228BA2DC93B182769A02664DE4001D4703235B6**, qualified:true. However genuine sparse observations **12 actors x 55 frames = 660** yielded **0/660 within six blocks**, minimum gap **24.1047**, maximum sampled mob **Y80.2522 below runner initial Y84**. The other 52 Named have lifecycle retention evidence, not detailed interception traces. **No verified Named upper-7Y ascent, landing or interception; release remains blocked.**

- **Search-reuse stronger v2 GameTest passes a narrower planner gate.** build/pursuit43-r4c-search-reuse-gametest-observable-v2-20261109/p43-searchreuse-v2-source-lock-20261109.json SHA256 **0B2AE729EE2A2CEA14B448825F2F28D99CD556380F7B42B94C33F29B235ECFD4**; actual run preflight SHA256 **347C1BD795CBD3FA455D7D7278754B1A0E6D90D00878F5186EB1797EBBCF5557**; full log build/p43-engineering-20261109/p43-searchreuse-real-world-v2-483-a1-full-minecraft-attempt1.log SHA256 **8BCF8801B21AAD04208037B00E6DE313E95F503ABE18549472ED7CBAC9C6A189** completed **483/483 required PASS**. It observed genuine overlapping FIRST/BREAK geometry reads, policy-legal dirt-gate BREAK planning and changing slab/full/unsupported support. This proves selected **world-backed planner safety/parity**, not autonomous world modification, interception or speed improvement.

- **Natural strict refusal; worker7 484 still pending.** Strict build/p43-engineering-20261109/natural/p43reusenat-strict-attempt1-20261109.json SHA256 **B0AFAFC6E10FA633A5630C6DA09B9EC5DA6B939D847FB6EBF8E2DF98F69D3FFF** explicitly returned **REFUSED_NO_NEAR6_CONCLUSION** despite six individual PYTHON_OK results, because actor UUID continuity, time exposures and eligibility masks are not matched. Prime's source-locked **worker7 484 baseline cliff GameTests are still pending** at this documentation checkpoint: **no 484/484 pass is claimed**. Keep provisional installed **p36 Prism Crossed JAR SHA256 D3026BFA6DBC3347227A299BF82951E6252C9A0A5EB13FB22654D4219EF9AB90**; protect Minecraft user server **25565**, dirty main, all old worlds, source locks and frozen clones. **NO release/merge/install. This edit is documentation-only: no Java, Gradle or Minecraft launched.**
