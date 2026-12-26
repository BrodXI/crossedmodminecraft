# Swimming pursuit (2026-12-23)

Hunter and Named Crossed swim after players the way Drowned do. Scattered and Pack keep vanilla's paddling.

## What was wrong

The recorded cloud playthrough of `e2d8fe9` shows the first Named reach the bay at about 22 seconds and stand upright in
one-deep water for the remaining 12 while the others queue behind it. In water every Crossed moved at roughly 0.034
blocks per tick, bobbing on vanilla's random `SwimGoal` kicks, against 0.098 for a player merely treading water.

## What vanilla's Drowned do

Read from mapped, decompiled 1.21.1 (`DrownedEntity`, its move control, `DrownedEntityRenderer`, `DrownedEntityModel`):

- a second navigation searches through water, and is swapped in only while the Drowned is in it;
- the move control adds velocity toward the next node in three dimensions instead of walking and jumping;
- `travel` skips buoyancy and ordinary water drag;
- a swimming flag drives `leaningPitch`, which the renderer turns into a tilt and the model into the stroke.

## What Crossed do now

`CrossedTraversalGoal` still owns all movement. While a strong swimmer chasing a player is in water it asks
`CrossedSwimSteering` for a velocity, and the ground machinery rests until the first dry tick.

| Part | Role |
| --- | --- |
| `CrossedSwimMotion` | Pure math: pace, acceleration, interception, keeping arm's length |
| `CrossedSwimSteering` | Straight at the player when the water between is open (checked every 4 ticks with the real body size, lifted over ledges); otherwise vanilla's amphibious path, at most every 10-20 ticks inside the shared search budget; breathing; stall watch |
| `Crossed.travel` | Applies the velocity with normal collision, and vanilla's own push against a bank |
| `CrossedShoreRoute` | Surveys with a swimmer's real pace, so swimming is weighed fairly against running round |
| Client model and renderer | The Drowned stroke, laid out flat like a swimming player. Vanilla's Drowned lean only ten degrees |

Swimming pace is 0.70 of the same Crossed's running pace, about 0.18 blocks per tick. A sprint-swimming player does
about 0.196 and still gets away in open water; one treading water or turning does not. Nothing on land got faster.

They have a player's lungs: they surface in time and go back down, and turn round earlier the further they are under
a roof. Archers put the bow away once in the water, and go in after a submerged player. From the shore they still
shoot a swimmer they can see.

## Evidence

Bench, four pursuers per case, 45 seconds. Before, nobody reached the player in any water case.

| Case | Named: reached, mean ticks | Hunter: reached, mean ticks |
| --- | --- | --- |
| Player treading water | 4/4, 166 | 4/4, 227 |
| Player sprint-swimming, then stopping | 4/4, 570 | 4/4, 641 |
| Player on the bottom | 4/4, 210 | 4/4, 240 |
| Player zigzagging | 4/4, 275 | 4/4, 314 |
| Wall with one underwater gap | 4/4, 236 | 4/4, 270 |
| Across the water and up the bank | 4/4, 452 | 4/4, 520 |
| Player under an underwater roof | 4/4, 222 | 4/4, 252 |
| Ground only | 4/4, 418 (before: 418) | 4/4, 480 |

No health was lost to drowning. Pack gave the same results as before in every case, ground included (633 ticks).

Generated lakes of 18 to 39 blocks: Named 48/48 in 264 ticks on average, Hunter 48/48 in 305.

Server time, 48 Named at one lake, three alternating pairs, before / after: mean tick 9.5-10.3 / 3.3-4.0 ms, 95th
percentile 36.7-48.1 / 7.1-8.9 ms, worst 103-133 / 52-72 ms.

Real client: a generated bay 35 blocks wide and 28 deep (seed 11), four Named and two Hunters, scripted survival player
with real inputs. It covered a surface chase, a dive, a long underwater chase with turns, and a run up the far shore.
Failures found there and fixed:

- the vanilla lean looked half upright;
- stone above the player was taken for air, so pursuers drowned below overhangs;
- the crossbow member stopped to aim as soon as it could see its target, and trod water for the rest of the chase.

A server profile found a fourth: stepping off the shore could start a plan to leave the water, costing up to 120 ms
and a pause. That one has no GameTest of its own; the crowd benchmark covers it.

## Limits

- A chase that stays deep is interrupted while they surface for air, about 3 to 4 seconds each time.
- Several pursuers around one swimmer overlap, as they do on land.
- The client ran at 8 ticks per second on a software renderer and the recording is sped up to normal speed. It was not
  played by a person, on Prism or in multiplayer.
- The crossbow member holds its distance on land, so it usually enters the water last.

Since 2026-12-26 Hunters and Named swim this way on their travels too, not only in chases.
