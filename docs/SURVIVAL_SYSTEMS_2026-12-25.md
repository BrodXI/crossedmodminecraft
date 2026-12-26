# Raid destruction, food, world age, Named crews

Four systems on top of the living population (`LIVING_POPULATION_2026-12-24.md`) and the camps (`CAMP_LIFE.md`). Every group, camp, party, memory and raid is still the same record as before; nothing runs beside them.

## Raid destruction

Code: `raid/RaidOperation` (rules, no world), `raid/RaidDestruction` (live), `raid/RaidFireBlock`.

- **One operation per attack** holds the budget, the boundary, who is busy with what, and the fires. It is saved. A raid that pauses because nobody is near resumes with what is left. A village keeps its operation for three days, whoever attacks.
- **Order of a raid** (defenders, one way in, wrecking, leaving): `RAID_TACTICS_2026-12-26.md`.
- **What they go for:** doors, windows, lights, furnishings, crops, and last planks, wooden stairs and slabs. Distance counts too, and they avoid crowding. Fences, walls and bars are only opened to get through.
- **What they never touch:** ground, stone, trees, anything with a block entity (chests, furnaces, beds), blocks next to those, anything `CrossedWorldModificationPolicy` protects, anything outside the boundary.
- **How:** they walk there through `CrossedTraversalGoal`, swing, crack the block and break it. Broken parts drop, except crops, which feed the group. At most 60% wreck at once, the others keep hunting.
- **Budget:** (12 + 2.5 per raider) x temper, at most 56. Three quarters are for wrecking, walls at most 35%. The rest is kept for breaking through to somebody. Breaking through inside the boundary counts; outside it the older rules apply.
- **Fire:** 30% of average raids bring any: one per three raiders and one more, at most 5. Fires can spread, but lit and spread together never exceed twice what may be lit. `raid_fire` eats only what is on the list above, inside the boundary, at most 12 blocks, and dies within about a minute, in rain, or without `doFireTick` or `mobGriefing`. It never becomes vanilla fire. It does hurt whoever stands in it, raiders included.
- **Raids nobody is near to see destroy nothing.**

## Food and supplies

Code: `population/GroupEconomy`.

- The land is divided into 128-block patches that hold food and supplies and slowly grow back. Everything a group eats was taken from a patch, plundered or brought along. `checkConsistency` compares the books with the stores.
- Without a camp they live off the ground they are on. With a camp, parties walk out, take what is there, and only what they bring home counts. A party that dies loses its load. Poor patches are remembered and avoided.
- Shortage sends parties out sooner, then makes bands move on, split up and finally starve. Plenty lets them take in others and grow. A camp without supplies falls apart.
- Hunger adds at most 0.08 to a leader's resolve to attack a base they **already remember**. It never tells anybody where one is.
- Records only: a body in front of a player does not starve or vanish.

## World age

Code: `population/WorldProgression`.

- Until day 10 nearly everybody is Scattered, in many small bands. From there to day 80 the shares move smoothly to those of a mature world, about 54 / 42 / 3.5 / 0.5%.
- Most of it happens by hardening: those who have eaten and survived long enough move up one tier, slowly and up to a share. Nobody is added. Land first visited later is settled according to the age of the world.
- Worlds from before this update count from their own age, so an old world is a mature one. `worldAgeOffsetDays` moves that.

## Named crews

Code: `population/NamedCrew`, `population/CrewChronicle`.

- Crews are no longer placed. A seasoned Hunter with a fed band behind them founds one, about 3.5 in 100 days if a band is fit to, never more than 4, never more than 3 at once, none before day 12.
- A crew keeps its name, one of several temperaments (ruthless, patient, greedy, restless, fond of fire ...), everybody who rode or died with it, its leaders, grudges and trails.
- It takes in at most one band every two days, up to 18 people. A beaten crew leaves its survivors alone for eight days or more. The next in line takes over from a dead leader; with nobody left it is gone for good and its name is not used again.
- **Trails** come from memories of members, told sightings and bodies found where a player killed. They age. A crew looks at the old place, gives up after three empty visits, and needs new evidence to begin again. No code asks where a player is.

## Settings

`config/crossed_nomad.json`, sections `raidDestruction`, `economy`, `progression`, `namedCrews`. Each system has its own switch: `destructionEnabled`, `economyEnabled`, `progressionEnabled`, `rareCrewsEnabled`. Defaults are the numbers above; all fields are described in `CrossedNomadConfig`.

## Commands

`/crossednomad population` (tiers, age, food), `/crossednomad camp info` (food and supplies), `/crossednomad crew list`, `/crossednomad raid status` (damage, fires).

## Simulated: 100 days, 16 matched seeds

Accelerated runs of the shipped engine with a modelled survivor. No chunks, blocks or entities. Averages per world, survivor of ordinary habits unless noted.

| | Before | Economy | Age | Crews | All four |
|---|---|---|---|---|---|
| Population day 0 / 10 / 50 / 100 | 723 / 1097 / 1140 / 1156 | 723 / 1086 / 1128 / 1128 | 641 / 956 / 1074 / 1124 | 713 / 1102 / 1139 / 1149 | 641 / 981 / 1064 / 1116 |
| Tier 3 on day 10 / 50 / 100, % | 3.1 / 3.1 / 3.1 | 3.2 / 3.2 / 3.3 | 0 / 2.2 / 3.6 | 2.7 / 2.6 / 2.5 | 0 / 2.2 / 3.6 |
| Tier 4 on day 10 / 50 / 100, % | .83 / .84 / .83 | .78 / .79 / .85 | .02 / .02 / .06 | 0 / .22 / .38 | 0 / .08 / .44 |
| Groups of 10 or more, day 10 / 100 | 30 / 40 | 33 / 39 | 13 / 36 | 31 / 39 | 17 / 37 |
| Encounters a day, day 100 | 0.74 | 0.79 | 0.79 | 0.88 | 0.76 |
| Raids launched | 0.50 | 0.63 | 0.44 | 0.13 | 0.44 |
| Expeditions sent / worthwhile / lost | 1902 / all / 0.4 | 2510 / 49% / 0.6 | 554 / all / 0.3 | 1790 / all / 0.8 | 713 / 49% / 0.5 |
| Starved / split / moved from hunger | - | 21 / 45 / 429 | - | - | 16 / 23 / 242 |
| Crews founded / recruits / dead | placed: 2.3 alive on day 100 | same | 0.2 alive | 2.8 / 12 / 1.8 | 1.6 / 8.7 / 0.9 |

All four with other habits: exposed 1.50 raids (at most 9 in one world, 4.6 bases found), aggressive none, 1.4 crews each. Food books balanced in every run (`checkConsistency`).

- Raid numbers are small counts: differences below about 0.3 per world mean nothing with 16 seeds.
- Lost and regained trails are rare in 100 days (0.06 to 0.38 lost, 0 to 0.06 regained). `EcosystemTest` checks both directly.
- Tier 2 rises from 7% on day 10 to 29% on day 50 and 42% on day 80 and later.
- With all four switches off the results equal those of the version before, number for number (3 seeds, 60 days, all six habits).
- Raids seen by nobody destroy nothing, so damage is not part of these runs. `RaidOperationTest` plays 1000 seeded attacks on modelled houses: no target twice, nothing outside the boundary, no budget exceeded.

```
java -cp <test classpath> com.branrod.crossednomad.population.EcosystemSimulation <before|economy|progression|crews|all> 16 100 <ordinary|exposed|aggressive|...> [economy.landFood=20 ...]
java -cp <test classpath> com.branrod.crossednomad.population.SurvivalSimulation 3 60 [legacy]
```

## Server cost

`runPopulationSoak`, 24000 ticks, seed 1, alone on a 4-core cloud machine, one run each. Worst ticks are chunk generation.

| | Mean tick | Worst | Recorded | Most bodies | Arrivals in view |
|---|---|---|---|---|---|
| Before, walk | 3.31 ms | 916 ms | 949 | 18 | 0 of 32 |
| Now, walk, new world | 3.70 ms | 744 ms | 777 | 15 | 0 of 20 |
| Now, walk, day 90 | 3.45 ms | 778 ms | 984 | 5 | 0 of 11 |
| Before, raid | 3.51 ms | 631 ms | 451 | 16 | 0 of 246 |
| Now, raid, new world (no band big enough came) | 2.60 ms | 685 ms | 393 | 3 | 0 of 3 |
| Now, raid, day 90 | 3.25 ms | 661 ms | 409 | 24 | 0 of 53 |

One run each and different numbers of bodies: this shows no large cost, not an exact difference. The simulated engine takes about 0.3 ms per step of 100 ticks before and 0.5 ms now (three runs at once). Heap of one simulated world: 15 MB on day 1, 15.6 MB on days 25 to 75, the same with the systems on and off. The population file of a world with 1834 people is 87 kB.

## Seen in real Minecraft

Dedicated server and client in the cloud, software rendering, one creative player. Waiting was shortened with `/tick sprint`; what the pictures show ran at normal speed.

- **Raid** (flat world, `worldAgeOffsetDays` 90, `arsonChance` raised to 1.0, sent with `/crossednomad raid start`): an existing band of 16 walked in and broke 37 of 49 allowed blocks: fence, door, windows, a few wall planks, crops. 5 of 5 fires, 4 of 12 blocks burned, all fires out by themselves. House standing, ground untouched.

![before and after](images/survival/raid-before-after.jpg)

- **Scavenging:** eleven of a camp of 13 walked out of the gate at night, leader and lookout stayed (parties that large are an older rule, about one in five). On another day three people were 208 blocks away, walked home and went through the gate; the camp then counted 12 of 12.

![a party leaves, a party returns](images/survival/scavenging.jpg)

- **Named crew** (`crewsPer100Days` raised to 100 to shorten the wait): The Night Vultures formed by themselves after 12 days. After a server restart: the same crew, 1834 people, the same books, and one Talon.

![camp and crew](images/survival/camp-and-crew.jpg)

- **World age** (default settings, one world from day 0 to 106): tiers in % 94.7 / 5.3 / 0 / 0 on day 0, 88.8 / 10.7 / 0.5 on day 22, 75.0 / 23.4 / 1.6 on day 42, 65.6 / 31.9 / 2.5 on day 54, 54.7 / 41.9 / 3.4 on day 106. 645 people at the end, no crew formed. No consistency errors.

## Checked by Dot on a real graphics card

RTX 3070, natural ground, one player, commit `65de636`: request and result `survival-1` on pull request 2.

- Seven raiders walked to a house and damaged fence, gate and planks (5 of 32 blocks, all within 8 blocks of it). Chest, furnace, trees and ground were unharmed.
- An ordinary raid with fire: 6 of 12 blocks burned, everything out after 16 seconds.
- Restart in the middle of a raid: damage went on from 3 of 32, the same seven raiders, nobody twice.
- 30 frames a second throughout (capped at 30), ticks 3 to 6 ms on average.
- `survival-2`, commit `4da9e99`, flat world: 16 raiders attacked a village, 8 of 56 blocks, all within 22 blocks, houses intact, no digging.
- Four raids with arson at 100% never arrived, two of them on flat ground. Cause and repair below.
- The young world was watched for a tenth of a day only: 94.9% tier 1, no crew.
- `survival-3`, commit `c46a62f`, flat world, arson at 100%: four of four raids arrived. In the two valid fire runs 9 of 10 and 2 of 4 fires were lit or spread, 12 and 3 of 12 blocks burned, everything was out after 46 and 14 seconds.
- `survival-4`, commit `dfdccbf`, natural land, real client: four of four raids arrived, 83 to 190 seconds from about 170 blocks out, 5.1 to 6.1 ms per tick on average. Hunters were seen swimming. Not cleared: whether bodies come and go in view at a wide lake. Three members were lost there, one of them down a chasm.
- `survival-4b`, commit `1cd9540`, the same lake with the camera on it: PASS. Nine bodies came or went, all beyond 128 blocks and behind terrain; none of the five was lost or below y 61; there in 60 seconds. 4.9 ms per tick on average, 135 ms at worst.

## Raids that never arrived

A band on its way to a raid went after every sheep and villager it saw; only once the raid had begun, within 64 blocks, did it ignore them. On land full of animals it milled about 70 to 130 blocks out until the raid was called off. Raids did this before these systems too. Now the rule holds from the start (`Crossed.setMarching`); whoever attacks them is still fought.

Same flat world (seed 642031), three places: the way from 150 to 65 blocks took 3, 56 and 37 s before (animals in the way in two of them) and 9, 7 and 9 s after. Test: `onTheWayToARaidNobodyStopsForASheep`.

## Raids stopped by water and ravines

Three causes, all older than these systems:

- **Put back on the bank.** Whoever stepped into water on the way got the "leave the water" move of `CrossedTraversalGoal`, back to the bank they came from, over and over. It now stays out of the way while the last path search found a way on, as it already did in chases.
- **Too short a view.** A band looked at most about 20 blocks around itself. Raids and village attacks now plan a way over the loaded surface (`OverlandRoute`, `LoadedSurface`): round lakes, cliffs and ravines, swimming only where it is shorter, away from sheer edges, and round places that held them up before. Before anybody sets out for the next waypoint, a real path search has to reach it. It never loads a chunk, runs for one band at a time and looks at 500 places per tick at most. It only picks waypoints; the traversal goal still checks and walks every step.
- **The way dropped too soon.** At 64 blocks the raid took over and everybody went straight for the target. Down to 32 blocks they now stay on their way until somebody sees a player, the straight way is open, or they are held up.

Hunters and Named also use their proper swimming while travelling, not only in chases.

**Lost down a chasm.** Next to one way was a pit whose sides go down three blocks at a time, to y -11. The planner only kept away from sheer edges, and whoever was pushed tumbled to the bottom (seen here too: seed 20261, fall to y -9 at -131, 161). It now looks three blocks out, and nobody is sent to stand beside such a drop. Eight raids past that place and two lakes arrived without a loss. Test: `keepsAwayFromAChasmWithSteppedSides`.

**Slow ticks.** Single ticks of about 100 ms come up while a band travels. In samples of ticks over 30 ms the time went to the older terrain planner (46%), Minecraft itself (31%) and ordinary path searches (15%); the route search was under 1%.

`-Psoak.at=x,z,bearing[,least number]` with `-Psoak.from=0` runs one chosen place and logs falls, vanished bodies and what slow ticks were spent on. The player looks the way the band comes from, and every body that comes in or goes out is logged with its distance, its angle to that view and whether anything is in between.

Raids on natural land, same places for both versions, set down 190 blocks out, arrived = within 20 blocks inside 4000 ticks:

| 12 places in two worlds, two rounds | Arrived | Called off | Out of time |
|---|---:|---:|---:|
| Before (`c46a62f`) | 17 of 24 | 5 | 2 |
| After (`6d6de89`) | 23 of 24 | 0 | 1 |

The first round of "before" counted 32 blocks as arrived, which flatters it. The same place can go either way from run to run, so these are rates, not certainties.

`runPopulationSoak -Psoak=approach -Psoak.from=<0-5> -Psoak.ticks=9000 -Psoak.seed=<642031|20261>`; headless server, scripted player who takes no part. Tests: `aRiverOnTheWayIsSwumAcross`, `aRavineOnTheWayIsWalkedRound` (both fail on the version before) and `OverlandRouteTest`.

## Limits

- Raids over rough land can take minutes. One of 24 wandered between ways for the whole 200 seconds. Pack and Scattered still paddle slowly through water.
- Not seen live: a crew hunting a player over days, succession, elimination, starvation, a village being wrecked. These rest on JUnit, GameTests and simulation.
- Not checked: several players, a real graphics card, Sodium, shaders, hand play, the user's own worlds.
- Most crews do not raid within 100 days; few worlds see one lose and find a trail again.
