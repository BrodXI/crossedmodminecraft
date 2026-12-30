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

## Regression risks

- Extra visibility checks can break the one-observation-per-tick contract for assigned hunts.
- Target identity and evidence revisions stop one player's last position being used for another. Keep them paired in `setTarget`.
- Changing dimension clears raid, search and warning objectives.

## Tests

- JUnit: `CrossedPursuitSafetyPolicyTest`, `TerrainObjectiveWatchdogTest`, `CrossedIntelligenceCapabilitiesTest`
- GameTests: `Phase5TargetingGameTests`, `HiddenPlayerPriorityGameTests`, `StalledPursuitGameTests`, `CrossedSearchPriorityGameTests`, `OperationIdentityPrecedenceGameTests`, `ActivityProviderGameTests`, `RangedV2IntegrationGameTests`
