# Named crew hierarchy (2026-12-22)

Every Named crew that spawns naturally, in a hunting party or in a raid has one leader. The leader is the best fighter and pursuer in the crew, and followers are individuals with their own grades.

## Grades

Each follower carries a **strength** and an **intelligence** grade, rolled separately when the crew forms and saved with the entity (`CrewSkill`).

| Grade | Health | Melee damage | Swing every | Chase input | Jumps planned ahead | Retry a failed jump plan |
| --- | --- | --- | --- | --- | --- | --- |
| Recruit | 75% | 75% | 26 ticks | 95% | 3 | 30 ticks |
| Regular | 87.5% | 87% | 23 ticks | 97.5% | 4 | 20 ticks |
| Veteran | 100% | 100% | 20 ticks | 99% | 5 | 10 ticks |
| Leader | 100% plus the existing leader bonus | 115% | 16 ticks | 100% | 5 | 4 ticks |

- 100% is the Named baseline from before this change. Nobody was made faster: the leader is the best pursuer because followers give up a little pace.
- Strength sets health, damage and swing rate. Intelligence sets chase pace, jump planning, search time, ranged cooldown and spread, and whether the member can follow flank and focus orders.
- Breachers and guards roll strength twice and keep the better. Scouts and ranged members do the same for intelligence. A scout is never below Regular intelligence, so each crew with a follower has someone who can carry out orders.
- A scout keeps its faster legs for travel, but no follower outruns the leader in a chase.
- Lone Named Crossed (spawn eggs, a single Named under another type's leader) are Unranked and unchanged. A follower from an older save also stays Unranked; its leader is upgraded on load.

## Orders

`CrewCommand` runs on the leader every 10 ticks. Orders expire after 25 ticks, so a dead, distant or disorganized leader leaves members acting for themselves.

- **Shared sightings:** a leader without a target takes up a player that a crew member can see. Existing code already passed the leader's target to the crew.
- **Focus:** with several players in sight, the leader picks the clearly easier kill. Smart members who are not yet in melee follow.
- **Surround:** smart melee members get sides spread evenly around the target. Recruits charge straight in.
- **Hold:** the front of the crew may stop about five blocks out for up to 50 ticks while flankers get into place. Contact, damage or a retreating target ends it.
- **Turns:** a member under orders does not swing at a victim that is still immune from the last hit.
- **Rally:** when the leader is hurt, idle members and guards who are not in close combat take on the attacker.

Orders never move anybody. Flanking and holding only bend a straight approach that `CrossedPursuitSteering` has already certified, and the detour is swept the same way. `CrossedTraversalGoal` remains the only MOVE owner.

## Losing the leader

The existing cohesion loss still applies. After at least 120 ticks without a leader, the most capable survivor takes command if the crew has not broken. They step up to Veteran in both grades, but are not healed and never become a second full leader. A leader lost to chunk unloading or a restart does not trigger succession.

## Settings and commands

- `namedCrews.crewHierarchyEnabled` (default `true`) turns grades, orders and succession off.
- `/crossednomad crew spawn [2-8]` spawns a complete crew about 20 blocks ahead. `/crossednomad crew info` lists nearby members and grades. Both need operator permission.

## Evidence

- **JUnit:** 643/643. **GameTests:** 414/415 in three shards; the one failure is the pre-existing `physicalbuiltstandhaslowerfirsthigherpartialandindependentshortuproute`.
- `NamedCrewHierarchyGameTests` (10 tests) covers grades, saving, the off switch, succession, surround with a no-orders control, sightings, rally, focus and turns.

**Chase** (`-Pbench.skill=LEADER` or `RECRUIT`, flat ground, 4 runs each, 10-block head start):

| Runner | Leader | Recruit |
| --- | --- | --- |
| Sprinting player | caught in 102 ticks | caught in 174 ticks |
| Sprint-jumping player, 330 ticks | not caught, gap closed from 10.3 to 6.5 blocks | not caught, gap grew to 17.8 blocks |

**Fights** (`CrewSkirmishBenchmark`, 5-member crew against a connected Survival player in iron, 40 seconds, 10 fights per row). The player stands until approached, then walks in and swings an iron sword. Their health is refilled every tick, so damage continues past the first would-be death.

| Player goes for | Crew | Damage taken | From the leader | First 20 damage after contact | Tightest open side | Ticks surrounded |
| --- | --- | --- | --- | --- | --- | --- |
| Nearest member | Old flat crew | 377 | 39% | 32 ticks | 255 degrees | 0 |
| Nearest member | Hierarchy | 488 | 56% | 32 ticks | 162 degrees | 13.5 |
| Leader first | Old flat crew | 400 | 18% | 34 ticks | 258 degrees | 0 |
| Leader first | Hierarchy | 417 | 17% | 33 ticks | 152 degrees | 14.7 |

"Surrounded" means at least three members within four blocks and no gap wider than 200 degrees. Loadouts and grades are random, so single fights vary widely.

```bash
bash gradlew runGameTest -PpursuitBench=fight_flat,fight_hierarchy,assassin_flat,assassin_hierarchy -Pbench.replicas=5
```

**Rough ground** (same fight, 5 per row, generated terrain):

| Terrain | Crew | Damage taken | From the leader | Tightest open side | Ticks surrounded |
| --- | --- | --- | --- | --- | --- |
| Hills | Old flat crew | 362 | 33% | 211 degrees | 8.2 |
| Hills | Hierarchy | 478 | 54% | 178 degrees | 40.6 |
| Forest | Old flat crew | 359 | 46% | 244 degrees | 0 |
| Forest | Hierarchy | 507 | 55% | 195 degrees | 20.4 |

At least four of the five members got within four blocks of the player in every fight; ranged members often stay further out.

**Server time with several crews** (one player, flat ground, each run alone in a fresh server, 3 runs per row):

| Crews | Old flat crews, mean / 95th percentile | Hierarchy, mean / 95th percentile |
| --- | --- | --- |
| 4 (20 Named) | 4.2 / 12.3 ms | 4.5 / 10.7 ms |
| 8 (40 Named) | 6.2 / 17.7 ms | 5.3 / 14.8 ms |

Differences are within run-to-run noise. This is server time on a cloud machine, not client frame rate.

## Limits

- The surround is an opening move. Knockback carries the player away from it and the crew then chases from one side again.
- The scripted player does not dodge, block or retreat. No live client, Prism or multiplayer trial was run, and focus fire was only tested on the decision itself.
- There is no planned attack order, reserve or swapping out of hurt members.
- Server time was measured on flat ground only. A leader does one 32-block crew lookup every 10 ticks.
