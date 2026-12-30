#!/bin/bash
# All required GameTests in three groups at once, each in a scratch copy of the working tree. About eight minutes on four
# cores and 16 GB. Run nothing else beside it, and stop idle Gradle daemons first (gradlew --stop): three servers fill the memory.
#   tools/cloud_gametests.sh <scratch folder>                        everything
#   tools/cloud_gametests.sh <scratch folder> <Class[,Class]> ...    only these, one group per argument, three at most
set -u
REPO=$(cd "$(dirname "$0")/.." && pwd); OUT=${1:?scratch folder}; shift; mkdir -p "$OUT"
if [ $# -gt 0 ]; then groups=("$@"); else
	mapfile -t groups < "$REPO/tools/cloud_gametest_shards.txt"
	# A class that nobody has put into a group yet goes with the first one.
	for class in $(grep -o '"com\.branrod\.[A-Za-z0-9_.]*GameTests"' "$REPO/src/gametest/resources/fabric.mod.json" | tr -d '"'); do
		grep -q "$class\(,\|$\)" "$REPO/tools/cloud_gametest_shards.txt" || groups[0]="${groups[0]},$class"
	done
fi
i=0
for group in "${groups[@]}"; do
	i=$((i + 1)); copy="$OUT/copy$i"; mkdir -p "$copy"
	(rm -rf "$copy/src"; cd "$REPO" && tar cf - --exclude=.git --exclude=./build --exclude=./run --exclude=./research --exclude=./.gradle . | tar xf - -C "$copy"
	cd "$copy" && bash gradlew runGameTest -PgametestClasses="$group" --console=plain > "$OUT/group$i.log" 2>&1; echo "EXIT $?" >> "$OUT/group$i.log") &
done
wait
for n in $(seq $i); do echo "== group $n"; grep -h "error:\|failed at\|All [0-9]* required\|required tests failed\|^EXIT" "$OUT/group$n.log" | cut -c1-600; done
