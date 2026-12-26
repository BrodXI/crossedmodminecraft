# usage: waitjob.sh <flagfile> ; returns as soon as the Blockbench job finishes or fails (max 55 s)
for k in $(seq 110); do [ -s "$1" ] && { cat "$1"; echo; rm "$1"; exit 0; }; sleep .5; done; echo "still running"; exit 1
