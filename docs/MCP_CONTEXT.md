# MCP context use in Claude Code

Audited 2026-12-27 from a cloud session, Claude Code 2.1.358. The local Windows configuration was not reachable and has not been audited.

## Result

A fresh cloud session, first request, identical one-word prompt:

| | Input tokens | Runs |
| --- | --- | --- |
| Before (`main`) | 82,270 | 3 of 3 identical |
| After (`.claude/settings.json`) | 71,537 and 71,539 | 2 |
| **Measured saving** | **about 10,730** | |

A third "after" run read 72,836, but it had one more server connected (`ccd_session`), so it is not comparable.

These sessions had 10 fewer upfront tools. The session that was audited had all 12 upfront. Its saving in `/context` units is an **estimate**: about 14.1K of 45.8K, leaving about 31.7K.

## What loads, and why

Tool search is on and working. It already keeps the 96 deferred tools' definitions out of context, so disabling those saves only their names.

The 55 upfront tools come from servers that Claude's cloud host passes in. None are configured by the user, by a plugin or by this repository. A probe server showed how each setting treats a tool its author marked `anthropic/alwaysLoad`:

| Setting | Effect on that tool |
| --- | --- |
| default, or `ENABLE_TOOL_SEARCH=true` | still upfront |
| `"alwaysLoad": false` on the server entry | deferred, but only possible for servers you configure yourself |
| `permissions.deny` with the tool's name | removed from context, and unavailable |

So hosted tools cannot be deferred by a documented setting; they can only be removed.

## Changes

Token figures are estimates in `/context` units (definition length, scaled to the reported totals).

| Tool | Before | After | Saving | Reason |
| --- | --- | --- | --- | --- |
| `create_environment` | upfront | removed | ~4,470 | one environment is already set up; edit it in the app |
| `update_environment` | upfront | removed | ~3,510 | same |
| `get_environment` | upfront | removed | ~1,540 | mainly serves the two above |
| `publish_version` (Artifacts) | upfront | removed | ~1,430 | `publish_files` and `edit_version` cover it |
| `switch_environment` | upfront | removed | ~920 | same as the environment tools |
| `offer_new_repository` | upfront | removed | ~510 | this project has its repository |
| `watch_url`, `unwatch_url` | upfront | removed | ~490 | artifact webhooks, unused |
| `resolve_project_session` | upfront | removed | ~460 | unused |
| `get_trigger` | upfront | removed | ~350 | `list_triggers` returns the same entry |
| `set_session_tags` | upfront | removed | ~260 | unused |
| `get_event` | upfront | removed | ~200 | `list_events` covers most uses |
| Gmail, Drive, other deferred tools | deferred | unchanged | 0 | definitions were never loaded |

Kept: sessions, scheduled tasks, pull request activity (used by the Dot bridge), repositories, credentials, computer folders, memory, Docs, and the other Artifact tools. These are the remaining overhead.

## Roll back

Delete a line from `permissions.deny` in `.claude/settings.json` to restore that tool, or delete the file to restore all. A local settings file cannot override a deny. The file did not exist before, so there is no backup. Sessions read it from the branch they start on.

## Local sessions

The terminal CLI does not receive the cloud host's servers. A clean CLI in this repository, with no servers configured, showed 22.3K total and no MCP tools in `/context`. That was measured in the cloud container, not on the PC.

To audit the PC, run `/context` and `/mcp` in a local session in this project, then:

- Leave Blockbench, IntelliJ, Context7, Engram, Graphify and Gradle on. Tool search defers them.
- Turn off Roblox, Unity, Figma, Foundry and other unrelated servers in `/mcp`. The choice is stored for this project only.
- Turn off unrelated plugins with `enabledPlugins` in `.claude/settings.local.json`.
- Leave Blender, Windows MCP, Computer Use, browser and media servers on if they show as deferred.
- If a server you configured loads upfront, set `"alwaysLoad": false` on its entry. Check that `ENABLE_TOOL_SEARCH` is not `false` or `auto`.
- Servers in `claude_desktop_config.json` load in the desktop app's local sessions but not in the CLI.

Sources: [MCP](https://code.claude.com/docs/en/mcp), [permissions](https://code.claude.com/docs/en/permissions), [desktop](https://code.claude.com/docs/en/desktop).
