# Crossed Nomad Deployment

Deployment is local-machine work. Cloud agents cannot assume access to the user's Prism installation.

## Authorization

For a mod-changing system/update that is genuinely deploy-ready, deploy automatically without asking for an additional confirmation. Deploy-ready means the required validation for that change is complete, there are no known blocking regressions, the intended diff has been reviewed, and the remapped JAR is ready. Do not auto-deploy exploratory, partial, source-only, documentation-only, or otherwise incomplete work.

## Target

Prism instance:

```text
C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed
```

Active mod directory:

```text
...\crossed\minecraft\mods\
```

Backups directory:

```text
...\crossed\crossed-nomad-backups\
```

## Procedure

1. Validate/build the intended source state.
2. Use the remapped artifact from `build\libs\crossed-nomad-<version>.jar`, never a sources JAR.
3. Verify the current active Crossed JAR count and current SHA-256.
4. Copy the active JAR to the backups directory with a timestamped filename.
5. Verify the backup hash matches the old active JAR hash.
6. Replace the active JAR with the new artifact.
7. Verify installed SHA-256 equals the build artifact SHA-256.
8. Verify exactly one `crossed-nomad*.jar` is active in `mods\`.
9. Record the new deployment, old/new hashes, and backup path in `HANDOFF.md`.

Never delete deployment backups. Never claim deployment succeeded without the post-copy hash and active-count checks.

Do not redeploy an identical JAR merely to reconstruct history.
