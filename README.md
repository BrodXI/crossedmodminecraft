# Crossed Nomad

Crossed Nomad is an unofficial Minecraft Fabric survival-horror mod inspired by the *Crossed* comic series created by Garth Ennis and Jacen Burrows.

The mod focuses on relentless human-like infected, player-tracking pressure, adaptive pursuit, bounded terrain traversal, breaching, construction, and survival gameplay where staying mobile matters.

> **Status:** Active development. The current baseline targets Minecraft Java 1.21.1 and uses the vanilla-first Navigation V2 pursuit system.

## Features

- Multiple Crossed archetypes with different intelligence and roles
- A persistent population that roams, migrates, talks, occupies villages, and raids only what its leaders have learned of
- Vanilla-first pursuit that prefers ordinary Minecraft navigation whenever a safe route exists
- Bounded construction and exact breaching for gaps, vertical access, and sealed obstructions
- Group coordination and shared route ownership
- Server-authoritative multiplayer behavior
- Extensive JUnit and Fabric GameTest coverage
- Debug tooling for reproducing difficult pursuit and terrain-navigation failures

## Requirements

- Minecraft Java Edition 1.21.1
- Fabric Loader 0.19.3 or newer
- Fabric API 0.116.12+1.21.1 or newer
- Java 21

## Building

On Windows PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot'
.\gradlew.bat clean build --warning-mode all --no-daemon --console=plain
```

The normal mod JAR is produced at:

```text
build/libs/crossed-nomad-0.1.0.jar
```

Do not use the `-sources.jar` as the playable mod.

## Testing

JUnit only:

```powershell
.\gradlew.bat test --rerun-tasks
```

Fabric GameTests:

```powershell
.\gradlew.bat runGameTest
```

Full canonical gate:

```powershell
.\gradlew.bat clean build --warning-mode all --no-daemon --console=plain
```

## Development notes

The navigation architecture follows a few core rules:

- Vanilla navigation stays authoritative whenever a safe complete route exists.
- Terrain modification is a bounded fallback, not the default movement system.
- Every world-changing action is revalidated immediately before it happens.
- Construction and breaching may not become competing general-purpose pathfinders.
- Navigation failures are reproduced and regression-tested before production behavior is changed.

## AI / agent project context

This repository also carries the portable project knowledge used by local and cloud coding agents:

- `CLAUDE.md` - repository entrypoint and project-wide AI instructions
- `HANDOFF.md` - current milestone, validation, deployment state, and active review targets
- `.claude/skills/crossed-nomad/SKILL.md` - Crossed-specific workflow and safety rules
- `docs/AGENT_SKILLS.md` - external agent skill packs useful for Crossed and how they fit the repository-native workflow
- `docs/` - durable architecture, testing, deployment, and AI-workflow documentation

Machine-specific agent settings, caches, runtime worlds/logs, Graphify output, gameplay videos, credentials, and personal memory remain local and are intentionally not committed.

## Disclaimer

This is an unofficial fan-made project. It is not affiliated with, sponsored by, or endorsed by the creators, publishers, or rights holders of *Crossed*, Minecraft, Mojang Studios, or Microsoft.

*Crossed* and related characters, names, and material belong to their respective rights holders. Minecraft is a trademark of Microsoft/Mojang Studios.

## License

No open-source license is granted for this repository at this time. The project metadata currently marks the mod as **All Rights Reserved**.

## Private GitHub cloud development (November 2026 migration)

The active cloud-development branch is `cloud/full-port-20261109`, created in a separate Git worktree so the original working directory, experimental worlds, installed Prism mod and normal Minecraft server are untouched.

- **Actions → Crossed build and JUnit** builds the Fabric mod and runs JUnit on source changes. A downloadable JAR and test reports appear in each workflow's artifact list.
- **Actions → Crossed Fabric GameTests (manual)** starts a headless Fabric GameTest runner only on explicit request to conserve private-repository compute. It accepts an optional archived experiment name from `research/EXPERIMENT_SNAPSHOT_MANIFEST.json`.
- **Code → Codespaces → Create codespace** creates a Linux/Java 21 development environment from `.devcontainer/` if Codespaces is enabled on the account.
- **Research archives** under `research/` preserve source-only snapshots of experiments and P43 structured evidence; inspect `research/README.md` and the manifest before restoring.

This Git migration does **not** deploy a mod, change the protected local Minecraft server, or establish that the latest experimental pursuit code passes its full physical release gate. It excludes worlds, local secrets and Gradle caches; selected P43 experiment logs are preserved in a separate research archive, not as loose files.
