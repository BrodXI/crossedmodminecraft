# Targeting and combat

**Boundary:** decides whom a Crossed fights and what it wants to reach. [Navigation](navigation.md) decides how to get there.

Paths are relative to `src/main/java/com/branrod/crossednomad/`.

## Entry points

- `entity/Crossed.java`: `initGoals`, `getTarget`/`setTarget`, `canTrackLiveTarget`, `tickPriorityTargeting`, `tickAssignedHuntingPlayer`, `tickPlayerTargetMemory`
- `entity/ai/CrossedPlayerTargetGoal.java`: ordinary player noticing (sneak and hunt-travel ranges)
- `entity/ai/CrossedObjectiveProviders.java`: ordered intent sources; `entity/ai/TraversalObjective.java`: objective kinds
- `entity/ai/CrossedTraversalMeleeGoal.java`, `entity/ai/CrossedRangedAttackGoal.java`: attacks
- `entity/CrossedPursuitSafetyPolicy.java`: Named hearing of hidden runners and canopy players

## How targets are chosen

Two mechanisms write the target: vanilla target goals, and the periodic `tickPriorityTargeting` override. Check both. The override order is assigned hunt player, visible or heard player, committed civilian, nearest villager/trader, hostile golem.

`getTarget()` is not a plain getter: it revalidates, can clear the target and can start a last-known search.

A hunting-party member needs a fresh line-of-sight observation of its *assigned* player each tick. Other targets do not. `activeRaidId` disables that rule, and `setActiveRaidId` clears the assignment.

## Objective order

`CrossedObjectiveProviders.defaults()`, first non-null wins: pursuit, formation, raid wrecking, withdrawal, leader support, own search, warning/activity, hunt or raid operation, village disruption, roaming. Whoever has something to wreck is excused from formation. A live target therefore overrides raid travel, and a personal search overrides the operation. Providers must not steer or edit terrain.

A player who is out of sight, not reachable and has kept somebody standing still for a minute is given up (`Crossed.hasLostPursuit`); they then search where they last saw them.

While somebody searches on their own account, `entity/WindowPeek.java` may give that search one more place to go: a window near the last sighting. Only against the glass do they see through it; a player seen there becomes the target.

## Combat

Melee and ranged goals hold LOOK only; movement stays with traversal. Range and visibility are rechecked at firing. Ranged specialists have limited shots, stored on the entity.

Before the shot `entity/ai/CrossedFireLane.java` weighs how likely the arrow hits a teammate (arc, spread, where they are going) against how likely it hits the target. If a teammate is in the way they keep aiming. After half a second `CrossedTraversalGoal.moveToClearFireLane` walks to a better place around the target. After about 50 ticks they may shoot at somebody a teammate is fighting; their own target, memory and movement stay as they are. With no place at all, or none they can reach, for 60 ticks they walk in on foot. Whoever has the ranged role stops at ten blocks; after 200 ticks without a shot within twelve blocks, standing or moving about, they put the bow aside for 300 ticks (`Crossed.putTheBowAside`) and fight like somebody without arrows. At arm's length with others around nobody shoots. Damage between Crossed is not switched off. Shooting and striking are two goals of the same priority, so `CrossedRangedAttackGoal` has to end by itself once somebody is close enough to strike.

For animals they only hold fire. Walking nearer would start the patience with prey out of reach (`Crossed.tickPrey`) again.

## Regression risks

- Extra visibility checks can break the one-observation-per-tick contract for assigned hunts.
- Target identity and evidence revisions stop one player's last position being used for another. Keep them paired in `setTarget`.
- An arrow strays by up to 10 to 13 degrees, so a line between two points says little about who is hit. Closer is safer.
- Around a player in a closed ring of melee there is no safe shot from anywhere. Not shooting there is right.
- Changing dimension clears raid, search and warning objectives.

## Tests

- JUnit: `CrossedFireLaneTest`, `CrossedPursuitSafetyPolicyTest`, `TerrainObjectiveWatchdogTest`, `CrossedIntelligenceCapabilitiesTest`
- GameTests: `Phase5TargetingGameTests`, `HiddenPlayerPriorityGameTests`, `StalledPursuitGameTests`, `CrossedSearchPriorityGameTests`, `OperationIdentityPrecedenceGameTests`, `ActivityProviderGameTests`, `RangedV2IntegrationGameTests`, `CrossbowFriendlyFireGameTests`
