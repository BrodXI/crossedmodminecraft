# How a raid proceeds

Applies to raids on bases and to attacks on villages. Code: `raid/RaidDestruction`, `raid/RaidOperation`. Limits, protected blocks and settings are those of `SURVIVAL_SYSTEMS_2026-12-25.md`, unchanged.

## What was wrong

A village attack spent five minutes on fences. Fences had the lowest "reluctance" of everything that can be wrecked (0; doors 1, walls 13), so the nearest fence always won, and the next one stood right beside it. Nothing else stopped it:

- Whether to fight or to wreck was decided by each raider alone. Whoever had no target of their own wrecked, whatever the others were up against.
- A fence was a goal in itself. Nobody asked whether there already was a way in.
- A raid did not know when it was done.

## Now

1. **Defenders first.** Players and golems at the place that a raider sees, is after, or was just hit by are everybody's business. This is looked at every half second; whoever is wrecking drops it. Nobody runs after a distant villager meanwhile. Hidden players stay hidden. This counts from the start of the raid: whoever they saw before its first five-second round used to be ignored, and if that defender was then out of sight they began to wreck after 8 seconds (`whoeverIsSeenOnTheWayInIsNotForgotten`).
2. **One way in.** Fences, walls and bars are never wrecked for their own sake. Only if what they want cannot be reached, and one cannot walk around, does one raider open one block. Nobody opens another within 4 blocks of a gap.
3. **Wrecking together** begins 5 seconds after the last sight of a defender. One raider per target, spread out, at most 60% at once as before; the others keep watch. Whoever gets no closer for 8 seconds, or cannot get there, takes something else. After two failures a target is left alone until there is a new way in.
4. **A defender nobody can get at:** after 30 seconds without a blow landed, those who would wreck anyway begin to; the others keep at the defender.
5. **Fire:** one torch at a time, the first after 10 seconds, 15 seconds and 5 blocks between them. It used to be chance.
6. **Leaving.** 45 seconds without anything wrecked or anybody hit and they go ("place wrecked"). After 3 minutes without a blow against somebody out of reach they give up as well. A raid that wrecked nothing searches as long as before. A group at a village retreats and remembers it as a failed attack; it used to stay for up to two days.

Unchanged: breaking speed, budgets, boundary, `mobGriefing` and `doFireTick`, who may raid, scouting, population records, `CrossedTraversalGoal` as only owner of movement. Furnaces, chests and everything else with a block entity stay protected; going for them is a separate proposal that has not been approved.

### Getting away again

Dot saw a Hunter stand on a fence for two minutes after a raid, and the band around it stay inside the closed fence.

- **On a fence:** the way down was found, but the safety check took its first point, half a block above the feet, for thin air. Whoever stands on a fence or wall now climbs down on the side that leads away.
- **Way over land:** retreating bands look for it as attacking ones do, and a fence no longer counts as something to step onto from the ground.
- **Shut in:** no nearer for 10 seconds and really no way out on foot, through a door or by water: one of them opens one fence, once per attack, within what the attack was allowed to break. With block breaking switched off they stay shut in.
- **Left behind:** more than 32 blocks after the leader, each finds their own way; nobody disappears in view.

## Measured

`RaidTacticsGameTests`: two cabins, 88 fences around them where fenced, Hunters, real server ticks (20 per second). Before is `c46a62f` with the same tests.

| | Before | After |
|---|---|---|
| Closed fence, 8 raiders: fences / rest of the place broken | 21 / 4 | 1 / 23 |
| Same: share of work spent on fences for their own sake | 90% | 0 |
| Same: left after | 188 s, "nobody found" | 105 s, "place wrecked" |
| Player at home, closed fence: fences broken | 19 | 1 |
| Golem turns up while they wreck: everybody has stopped after | 9 s to 55 s | under 0.6 s |
| Open place, fire on: fires / burned blocks | 3 of 3 / 3 of 12 | 2 of 3 / 2 to 10 of 12 |
| Village with a gap in the fence, 14 raiders, two hurt golems | not comparable | nothing broken before both golems were dead, then up to 8 at work, 0 fences |
| Player out of reach, 8 raiders | not measured | 5 wreck, 3 stay on them, from 33 s on |

One run each; several repeats of the "after" side gave 1 or 2 fences and similar times.

## Not good yet

- Ten Hunters against two healthy golems often lose six or more, and the older rule "most raiders dead" ends the raid before anything is wrecked. In one run all ten died without killing either.
- Fences that are not breakable for the raiders' tier still stop them.
- Not seen in a live world: a real village with many pens, several players, mixed tiers. The village ending is tested with one villager out of reach.
