# Crossed Nomad — current checkpoint

Updated 2027-01-02. Read this short file at task start; verify HEAD and active work before relying on it. Historical receipts (including previous models, tests, benchmarks and deployments) are preserved exactly in [HANDOFF-ARCHIVE-2027-01-01.md](HANDOFF-ARCHIVE-2027-01-01.md) (original Git blob `3e760aa1ef67d7f9f89265d81971420a47b2060e`, source commit `66f42c75edeb4d6921296559719f9c5823fd7a7d`). Search its headings/keywords and read only the matching section; e.g. `rg -n -i 'scene menu|water|parkour' HANDOFF-ARCHIVE-2027-01-01.md` then read selected lines. Historical status labels such as NOT MERGED/INSTALLED are snapshots, not current state.

## Verified source state at this documentation checkpoint

- Canonical branch: `main`; inspected commit [66f42c7](https://github.com/BrodXI/crossedmodminecraft/commit/66f42c75edeb4d6921296559719f9c5823fd7a7d), merge of [PR #26](https://github.com/BrodXI/crossedmodminecraft/pull/26). Recheck current HEAD before starting work.
- Scene menu: **Exact spot**, clicked/dragged map coordinate, `/crossednomad scene <name> <size> at <x> <z> [leader]`; scene spawning is no longer gated by view direction. Normal population still never appears in view. Scene placement is on the surface, not in caves. See [population](docs/domains/population.md#scene-menu).
- Prior steep-ground fix recorded 127/127 scripted arrivals vs 104/115 on its comparison main; terrain with no foot route and roaming packs remain limitations. See the historical January 1 section and [population](docs/domains/population.md#a-way-round).
- PR #26 historical evidence (not a new run): `SceneMenuGameTests` 13/13; GitHub run [53187653813](https://github.com/BrodXI/crossedmodminecraft/actions/runs/53187653813), two attempts, JUnit passed; 884/885 and 883/885 GameTests with three reported intermittent failures across attempts. Do not describe that as an all-green suite. Real-client toggle/map/direction checks were reported; manual play and a second real client remain unverified.
- Current Prism install/hash: **not independently verified for this checkpoint**. Never assume it equals HEAD. Check installed SHA-256 and backup receipts locally before installing; do not repeat deployment just to reconstruct history.

## Where to work

- Architecture/domains: [docs index](docs/README.md); [testing](docs/TESTING.md); [animation](docs/ANIMATION.md); [AI workflow](docs/AI_WORKFLOW.md); [deployment](docs/DEPLOYMENT.md); [Dot bridge](docs/DOT_BRIDGE.md).
- Read the current user request and active work first. No new feature is authorized merely by this checkpoint. Preserve ongoing changes and use targeted evidence.

## Maintain this checkpoint

Keep this file under roughly 1500 words. Replace stale state with current verified commit, active milestone, concise test results, deployed SHA-256 when actually checked, blockers and next target. Keep durable design in domain docs; move superseded detailed receipts into dated archives (prefer monthly files under `docs/handoff/` with corrected relative links) and index them here. Do not append unlimited history, repeat standing rules or claim planned work as verified. Never require a full archive read at startup.
