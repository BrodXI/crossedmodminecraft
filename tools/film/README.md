# Filming the Crossed

`film.py` starts the real Minecraft client on a software renderer, lets real Crossed play a scene, does so for an older and for the current version, and puts both next to each other as BEFORE and NOW. It works in a cloud container; no PC and no push needed. Nothing of it is part of the mod or of the normal build.

```sh
tools/film/film.py list
tools/film/film.py lava                                  # origin/main against the checkout as it is, uncommitted changes too
tools/film/film.py hills,climb-out --before 0e123ad7 --now origin/main
tools/film/film.py river --before none                   # one side only
```

- The clip and a small `-look.png` (two moments of every part) go to `/mnt/project-files/clips/`, or `--out`.
- Every film is kept in `/mnt/project-files/film-cache/`, named after the game's code (`src/main` and the build files) and the scene's. A version that was filmed before is not filmed again: what is NOW today is BEFORE tomorrow, also after a merge. `--fresh` films anyway. The folder can be deleted at any time.
- Both sides start with the same people, gear and dice, so differences come from the code. Where the game's own timing plays in, two films of one version can still differ.
- The first start on a new machine takes a few minutes longer. One `film.py` at a time in a container; a second one needs `FILM_WORK=/tmp/other`.

## What the checks say

They go by numbers from the game, for both sides. The body number is the same in both films as long as the scene puts the same people there.

| Line | Means |
| --- | --- |
| `PARTS OF THE BODY MISSING` | drawn with a part that has no place (`NaN`): legs without an upper body |
| `spins, up to N times round in 2 s` | turned twice or more within two seconds, to and fro counted together, and got less than 4 blocks away. The two spinners seen in a film on 2026-12-31 made 4.7 and 5; the same fights without the fault stayed below 1.6. Chasing round holes in shallow water gives 2 to 4, so look before calling that a fault |
| `stands still though it has a target` | six seconds on the spot, more than 4 blocks from the player, no bow or crossbow in hand. May be waiting on purpose |
| `vanishes` | gone without dying |
| `never in the picture` | nobody saw it: camera or stage |
| `ONE GAP OF N TICKS` | the renderer stuttered; `--rate 4` gives more pictures |

For what it finds on the NOW side it also makes a `-found.png` with the moments. The checks see neither an ugly movement nor a hand beside the block; for those look at the clip.

## A new scene

1. Add a `ShowScene` to the fitting file in `overlay/java/.../show/` (its parameters are explained in `ShowScene.java`). Bodies go through `ShowScene.same(...)` before they are spawned, so that both films show the same people. `ShowScene.mark("name", tick)` writes down a moment that both films can be lined up by.
2. Add a clip to `scenes.json`: `from` and `to` in ticks (20 a second), `slow: 4` for slow motion, `align` for a mark (then `from` and `to` count from it), `close: true` for one or two bodies close up.
3. A new file also goes under `files`, with the helpers it needs. Files with the same `run` share a world, so each of their scenes has to build its whole stage; give one that does not a `run` of its own.

Only the files a clip needs are compiled, so a scene that uses new code does not break filming older versions with the others. A scene that itself does not compile against the older version needs `--before none`.

Not covered: real graphics cards, shaders, Sodium, several players, play by hand.
