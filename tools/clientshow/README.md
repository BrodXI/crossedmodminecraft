# Seeing it in the real client without a PC

`runClientShow` starts the real Minecraft client, builds a small stage in a flat world, lets a real Crossed play each scene and films it. A Mesa software renderer is enough, so it runs on a GitHub machine: `.github/workflows/crossed-clientshow.yml`, with the clips as its artifact. A branch without this workflow on the default branch cannot be started by hand; a push to a `claude/project-thread-**` branch that touches the scenes starts it.

- Scenes: `src/gametest/java/com/branrod/crossednomad/show/`. Add a list like `SwimScenes.all()` and put it into `ClientShow.SCENES`. `-Pshow=name,name` plays only those.
- The game is slowed to 4 ticks a second while filming, and `film.py` puts the pictures together at the normal 20. The movement is the game's own; only the watching is slow.
- `positions.txt` says where the body was in every tick.
- The player is the prey but is never drawn, because the camera is elsewhere.
- Not covered: real graphics cards, shaders, Sodium, several players, play by hand.

A push films the scenes named in `scenes.txt` (`all` for every one). A new push stops a recording that is still running on the same branch.
