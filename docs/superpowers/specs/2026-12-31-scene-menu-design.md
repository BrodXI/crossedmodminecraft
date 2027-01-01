# Scene menu for playtesting

Status: approved by the user on 2026-12-31 with one change: a real, modern looking menu screen that a key opens and closes, instead of a list in chat. How it works now: [Population](../../domains/population.md#scene-menu).

Extended on 2027-01-01 at the user's request ("more control", "improve the UI and UX", "the command should bring a keybind toggle"): a live map, choices for each scene, `/scenes`, the key control. What follows is the first version.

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
| **Screen of its own, opened by a key (chosen by the user)** | Nice to look at, quick to use | Client screen and key |
| Clickable list in chat | Needs nothing on the client | Plain looks |
| Data pack or command blocks | No mod code | Cannot create real groups, raids or crossings |

The user picked the menu over a faster clock and over an automatic playtest session. The first draft had the chat list; the user asked for the screen. The screen sends the commands below, so there are no network messages.

## Use

- **K** (can be changed under Controls): opens and closes the menu. Clicking a scene closes it and starts the scene. The group size is chosen below; gear and clearing have buttons.
- `/crossednomad scene <name> [size]`: what the menu sends; works without it too.
- `/crossednomad scene kit`: iron armor, sword, bow, arrows, food, blocks, a boat, a lava bucket.
- `/crossednomad scene clear`: removes everybody the menu brought and ends their raids. Broken blocks stay broken.
- `/crossednomad scene enable`: needed once per world and saved with it, so that no scene starts in a real world by accident.

Operators only (permission level 2), like the other test commands. The server offers these commands only to them, and the scenes only once they are on, so the menu knows from the command tree which of its three views to show.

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

`boats` uses the boat crossings of pull request 21, which is merged.

## Checks

- GameTests: every scene starts in a world without any groups; it refuses with a reason; `clear` removes its own people and nobody else's; nothing starts before `enable`.
- Each scene once on natural land on a dedicated server, with the time until it is under way.
- One server run with two players.

## Left to the builder

Exact distances and default sizes, wording, looks, class names.
