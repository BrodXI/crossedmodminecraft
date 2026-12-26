# Crossed Nomad

Fabric survival-horror mod for Minecraft Java 1.21.1 (Yarn mappings, Java 21): human-like infected ("Crossed") that track, hunt, raid and physically pursue players. Server-authoritative. This repo is the canonical source for code and portable AI context.

User instructions outrank repo guidance. Source, tests and runtime evidence outrank documentation.

## Working convention

1. Run `git status --short --branch`. Dirty files may be the user's work; never discard them.
2. Pick the affected domain below and read only that document.
3. Inspect the actual implementation and its tests. Confirm a documented claim in source before relying on it.
4. Open connected domains only when the evidence leads there.
5. Run the most relevant checks (`docs/TESTING.md`).

For code changes, debugging, testing or deployment, follow the `crossed-nomad` skill (`.claude/skills/crossed-nomad/SKILL.md`). Small tasks need no formal plan.

## Domain index

Code root: `src/main/java/com/branrod/crossednomad/`. Startup wiring: `CrossedNomad.java`, `CrossedNomadClient.java`.

| Working on | Read |
| --- | --- |
| Pursuit movement, pathfinding, parkour, climbing, swimming | `docs/domains/navigation.md` |
| Building, breaching, doors, block-change safety, route claims | `docs/domains/terrain.md` |
| Who is attacked, senses, memory, objectives, melee/ranged | `docs/domains/targeting-combat.md` |
| Spawning, hunting parties, progression, conversion, duplicates | `docs/domains/population.md` |
| Raid target choice, lifecycle, composition | `docs/domains/raids.md` |
| Trace, heat, disturbance, activity signs | `docs/domains/pressure.md` |
| Crew roles, leaders, cohesion, villages, villager flight | `docs/domains/groups-villages.md` |
| Saved data, config, networking, commands, rendering | `docs/domains/platform.md` |
| Tests, CI, simulations | `docs/TESTING.md` |

Everything else, including which systems do **not** exist: `docs/README.md`.

`HANDOFF.md` is a very large history ledger (about 390 KB). Do not read it whole by default. When milestone, validation or deployment state matters, list headings with `grep -n '^## ' HANDOFF.md`, then read the first and last `##` sections (new entries were added at both ends) and any relevant one.

## Critical invariants

- `CrossedTraversalGoal` is the sole purposeful MOVE owner. Changing that is an explicit architecture decision with regression coverage.
- Complete safe vanilla navigation is authoritative by default. Parkour is physical, never teleportation.
- Revalidate live geometry immediately before movement or terrain-changing commitment.
- Prefer natural traversal and parkour over building or breaking.
- For bugs: find the first wrong transition, add the smallest RED regression, then make the smallest owner-level fix.
- Never weaken safety rules or acceptance tests to make a change pass.

## Build and test

Linux/cloud (`gradlew` is not executable in git; call it through `bash`):

```bash
bash gradlew test --no-daemon --console=plain --tests '*CrossedRaidTest'   # focused JUnit
bash gradlew test --no-daemon --console=plain                              # all JUnit
bash gradlew runGameTest --no-daemon --console=plain                       # in-world GameTests (slow)
```

Broad gate for gameplay-affecting traversal changes, including GameTests (Windows):

```powershell
.\gradlew.bat build --no-daemon --console=plain
git diff --check
```

JUnit proves decision logic only. Physical behavior needs GameTests; report incomplete runs as incomplete.

## Standing policies

- **Quality over tokens.** Do not trim research, review or verification to save tokens; selective reading is for removing irrelevant context, not evidence. For consequential movement, parkour or AI work, proactively examine the real mapped/decompiled Minecraft 1.21.1 behavior. Policy: `docs/AI_WORKFLOW.md`.
- **Delegation and model choice:** `docs/MODEL_ROUTING.md`. External skill packs: `docs/AGENT_SKILLS.md`; verify a skill is available before depending on it.
- **Cloud limits.** Cloud sessions see only committed files: no Prism instance, worlds, videos, local `latest.log` or local MCP tools. Never claim that evidence.
- **Deployment.** Deploy a genuinely deploy-ready mod change locally without asking again, following `docs/DEPLOYMENT.md`. Never deploy partial, exploratory or docs-only work.
- **Completion reports** follow the format in the `crossed-nomad` skill.
- **Never commit** `.claude/settings.local.json`, `.agents/`, build/IDE caches, worlds, logs, Graphify output, gameplay videos, credentials or personal memory stores.

## Keeping docs current

Update the affected domain document in the same change when architecture, entry points, ownership, critical behavior or test procedures materially change. Skip it for ordinary bug fixes. Correct stale statements when you find them. Keep one home per fact, and keep session logs, progress notes and planned features out of domain docs.
