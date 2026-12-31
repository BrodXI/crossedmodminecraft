# Scene menu for playtesting

Status: draft, waiting for the user's OK. Nothing is built.

## Why

The user wants to try any feature of the mod in a session of about 20 minutes instead of playing for 20 in-game days. The normal pace is right for players and must not change. They picked the scene menu ("I can test what I want and how it would work").

## Goals

- One click or command starts the chosen situation near the player. What happens from then on is the mod's own behavior at its own speed.
- Works in a brand new world, where no group can lead a raid yet.
- Works on a dedicated server, with other players around.

## Not included

- No faster clock, no automatic playlist of scenes, no change to AI, balance or the normal population.
- No proof of how often things happen, how a base is found, or how groups grow and starve. The population simulations answer those.

## Approaches

| | For | Against |
| --- | --- | --- |
| **Clickable list in chat over commands (chosen)** | Extends `/crossednomad`, works on servers, needs nothing on the client | Plain looks |
| Screen of its own, opened by a key | Nicer to look at | Client screen, key and network messages for the same result |
| Data pack or command blocks | No mod code | Cannot create real groups, raids or crossings |

The user picked the menu over a faster clock and over an automatic playtest session. The chat list as its form is Claude's call.

## Use

- `/crossednomad scene`: the list; clicking a line starts that scene.
- `/crossednomad scene <name> [size]`: the same without the list.
- `/crossednomad scene kit`: iron armor, sword, bow, arrows, food, blocks, a boat, a lava bucket.
- `/crossednomad scene clear`: removes everybody the menu brought and ends their raids. Broken blocks stay broken.
- `/crossednomad scene enable`: needed once per world and saved with it, so that no scene starts in a real world by accident.

Operators only (permission level 2), like the other test commands.

## Scenes

| Name | What starts |
| --- | --- |
| `pack` | A Pack without a camp comes past on its way and has not noticed anybody |
| `hunt` | A Pack that has just seen the player |
| `crew` | A Named crew in the open |
| `raid` | A Hunter's band sets out for where the player stands |
| `marks` | Night falls; a band camps near and somebody sneaks up to mark the place. Their raid follows at the next dusk |
| `camp` | A Hunter's base with people living in it |
| `stronghold` | A Named crew's stronghold |
| `boats` | A band across the nearest water, with boats, after the player |

Target, to be measured: everything but `marks` is under way within two minutes. Raids set down about 170 blocks out took 83 to 190 seconds before, so `raid` starts nearer.

## Rules

- Scenes create ordinary groups through the population, as `settleInFrontOf` does, and hand them to the existing raid, warning, camp and boat code. No second AI and no scripted fights.
- People are set down out of sight of every player and never in water or on somebody's build.
- A scene that cannot start says why: no water near, no level ground, another raid within 256 blocks, Peaceful, the Nether or the End.
- The scene is about whoever ran the command. Other players near by are part of it as in normal play. `marks` changes the time for everybody on the server.
- What the menu brought is remembered in the save, so `clear` still works after a restart.
- With `enable` never used, a world behaves exactly as without the menu.

`boats` needs the boat crossings of pull request 21 and is built after that is merged.

## Checks

- GameTests: every scene starts in a world without any groups; it refuses with a reason; `clear` removes its own people and nobody else's; nothing starts before `enable`.
- Each scene once on natural land on a dedicated server, with the time until it is under way.
- One server run with two players.

## Left to the builder

Exact distances and default sizes, wording of the list, class names.
