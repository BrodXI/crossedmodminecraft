# Crossed Nomad research snapshots (private repository)

This directory preserves **source-only copies** of isolated experiment trees from the November 9, 2026 local engineering workspace, plus source-locked P43 evidence. See `EXPERIMENT_SNAPSHOT_MANIFEST.json` for exact archive hashes, original directory names and duplicate-source mappings. No entry here is an approved release by virtue of being archived.

## What is preserved

- Current development branch: top-level `src/`, Gradle build files, GameTests, JUnit, docs, agent instructions, and validation tooling.
- Experimental snapshots: every detected `build/*/src` isolated candidate that could compile independently; archives retain its `src` and Gradle configuration but **not** its disposable `build` output.
- The structured P43 research-evidence archive, containing source locks, reports, reproducer scripts and structured measurements where safe to include.

## What is deliberately not copied

User Minecraft worlds, Prism instances, protected production mod JAR, server files, RCON credentials, caches, Gradle-generated classes, and uncurated loose runtime logs. A separate P43 archive retains selected isolated experimental logs. Those remain where they were on the PC. The cloud is a development/testing copy, **not** a migration of the running Minecraft server or player data.

## How to test an experimental snapshot in the cloud

Open **Actions → Crossed Fabric GameTests (manual) → Run workflow**, enter an exact candidate name from the JSON manifest, and run. The workflow checks out a fresh ephemeral Linux runner, verifies the archive digest, replaces only that runner's temporary source tree and executes Gradle GameTests using Java 21. It cannot touch your PC or production server.

The script `tools/restore_experimental_source.py` deliberately refuses execution outside GitHub Actions. To inspect a snapshot without replacing the working code, download the corresponding `.tar.gz` and extract it into a separate empty directory.

## Release warning

Historical p43 results include real fairness REDs and unqualified vertical/interception campaigns; do not promote candidate snapshots to production without full physical safety and performance validation. The temporarily installed p36 mod remains separate from this migration. Preserving experiment evidence is not equivalent to proving that a candidate is safe, faster, or ready to deploy.
