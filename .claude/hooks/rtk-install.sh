#!/bin/bash
# SessionStart: installs RTK (https://github.com/rtk-ai/rtk), which shortens command output, in cloud sessions.
# Never keeps a session from starting: without RTK, commands run as usual. See docs/AI_WORKFLOW.md.
[ "${CLAUDE_CODE_REMOTE:-}" = true ] || exit 0

version=1.4.0
case "$(uname -m)" in
	x86_64) target=x86_64 sum=de84bd34266d0bcf78b7a33c94e603611ad29df3eacf8cc24cec411466d141c9 ;;
	aarch64) target=aarch64 sum=ecea6d948997175637c118f5a083353276cd7f5e9e83b14bf687083121473167 ;;
	*) exit 0 ;;
esac

bin="$HOME/.local/bin"
if [ "$("$bin/rtk" --version 2>/dev/null)" != "rtk $version" ]; then
	tmp=$(mktemp -d) || exit 0
	trap 'rm -rf "$tmp"' EXIT
	if ! { curl -fsSL --retry 1 --max-time 25 -o "$tmp/rtk.tar.gz" \
			"https://github.com/rtk-ai/rtk/releases/download/v$version/rtk-$target-unknown-linux-musl.tar.gz" \
			&& echo "$sum  $tmp/rtk.tar.gz" | sha256sum --check --status \
			&& tar -xzf "$tmp/rtk.tar.gz" -C "$tmp" rtk \
			&& mkdir -p "$bin" && mv -f "$tmp/rtk" "$bin/rtk"; }; then
		echo "RTK $version could not be installed; command output is not shortened in this session."
		exit 0
	fi
fi

mkdir -p "$HOME/.config/rtk" && cp "$(dirname "$0")/rtk-filters.toml" "$HOME/.config/rtk/filters.toml" \
	&& (cd "$HOME" && "$bin/rtk" trust --yes) >/dev/null 2>&1

if [ -n "${CLAUDE_ENV_FILE:-}" ]; then
	echo "export PATH=\"$bin:\$PATH\" RTK_SUPPRESS_HOOK_WARNING=1 RTK_TELEMETRY_DISABLED=1" >> "$CLAUDE_ENV_FILE"
fi
echo "RTK is on: Bash output may be shortened. '[full output: rtk recall <id>]' gives the rest; 'rtk bypass <command>' runs a command unshortened."
