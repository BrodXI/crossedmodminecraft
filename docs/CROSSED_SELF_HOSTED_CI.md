# Crossed Nomad: isolated self-hosted Fabric GameTests

This setup uses the private BrodXI/crossedmodminecraft repository and a non-root Ubuntu 24.04 GitHub Actions runner running inside Docker Desktop on Windows. No local Minecraft, Prism, server, or dirty source folders are mounted into the container. It has no Docker socket or inbound ports.

- Runner: `crossed-nomad-isolated-docker`
- Custom scheduling label: `crossed-nomad-isolated-linux` (no default self-hosted labels)
- Docker container: `crossed-nomad-github-runner`
- Image: `crossed-nomad-actions-runner:2.338.2`
- Limits: 4 CPUs, 12 GiB memory; unprivileged UID 10001, no Linux capabilities, no-new-privileges
- Exact official runner version v2.338.2, SHA256 `baebf204307bac6193480852732f0aba2ae97b6c5597c244f4d5558390147c40`
- One-time registration secret removed from the Docker volume immediately after registration
- Only the **manual** `.github/workflows/crossed-gametest.yml` on this ops branch targets this runner. Other workflows and branches still use their original runners until explicitly changed.

## Run an exact research commit without GitHub-hosted minutes

Open Docker Desktop if it is not running. From an authenticated shell with `gh`:

```powershell
gh workflow run crossed-gametest.yml -R BrodXI/crossedmodminecraft --ref ops/crossed-self-hosted-runner-20261114 -f source_sha=<exact-lowercase-40-digit-git-sha> -f w11_focus=true
```

Omit `-f w11_focus=true` to run the complete required GameTest suite instead. The workflow validates the exact source SHA, forbids combining a source SHA with an archived source candidate, runs Java 21 JUnit first, and then Fabric physical GameTests. Do **not** infer actual pursuit success from an all-green infrastructure run; retain the distinct W11 20-Named and 64-Named real-player arrival tests and 4/32 limits.

```powershell
gh run list -R BrodXI/crossedmodminecraft --workflow crossed-gametest.yml --limit 5
gh run watch <run-id> -R BrodXI/crossedmodminecraft --interval 15 --exit-status
```

## Pause and resume

```powershell
docker stop crossed-nomad-github-runner
docker start crossed-nomad-github-runner
docker ps --filter name=crossed-nomad-github-runner
```

These commands only affect the dedicated runner container. If Docker Desktop is stopped or the computer is off, GitHub will queue matching manual jobs. **Do not remove** the runner container unless intentionally re-provisioning: removing it destroys the agent's saved GitHub registration. Leave GitHub Actions scheduled/push workflows unchanged unless carefully migrated; these may still consume hosted minutes.

## Security and reproducibility notes

This is a repository-scoped runner. Dispatch only reviewed commits from this private repository, because GitHub Actions executes their build scripts. Container isolation is a meaningful boundary, not a guarantee against every malicious dependency or container escape. Do not grant the runner Docker host access, privileged mode, Windows directory mounts, or server/world files.

The isolated runner uses Java 21 and forces TLS 1.2 for JVM HTTPS requests because the local network rejects the default Java TLS handshake against `libraries.minecraft.net`. This does **not** disable TLS certificate verification. The ordinary GitHub-hosted workflows are unaffected.