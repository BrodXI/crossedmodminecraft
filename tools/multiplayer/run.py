#!/usr/bin/env python3
"""A dedicated server and two real games that join it: python3 tools/multiplayer/run.py chase,seats,marks,boats

`apart` (natural world, six players far from each other) needs no games and runs on its own: run.py apart --ticks 4000.
Prints what the server says and where the games saw something else than the server had. Logs and pictures: build/run/multiplayer.
"""
import argparse, collections, os, re, shutil, signal, subprocess, sys, time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RUN = ROOT / "build/run/multiplayer"
PORT = 25690
OPTIONS = ("version:3955\npauseOnLostFocus:false\nonboardAccessibility:false\ntutorialStep:none\nskipMultiplayerWarning:true\njoinedFirstServer:true\n"
           "renderDistance:6\nsimulationDistance:5\nmaxFps:20\nenableVsync:false\nsoundCategory_master:0.0\n")


def start(name, side, properties, arguments, classpath):
    where = RUN / name
    where.mkdir(parents=True)
    main = "KnotServer" if side == "server" else "KnotClient"
    command = ["java", "-Xmx3G" if side == "server" else "-Xmx2G", f"-Dfabric.dli.config={ROOT}/.gradle/loom-cache/launch.cfg", f"-Dfabric.dli.env={side}",
               f"-Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.{main}", f"-Dcrossed.multiplayer.out={RUN}/sight",
               *[f"-D{key}={value}" for key, value in properties.items()], "-cp", classpath, "net.fabricmc.devlaunchinjector.Main", *arguments]
    if side == "client":
        (where / "options.txt").write_text(OPTIONS)
        command = ["xvfb-run", "-a", "-s", "-screen 0 1280x720x24", *command]
    else:
        (where / "eula.txt").write_text("eula=true\n")
        flat = properties["crossed.multiplayer"] != "apart"
        (where / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={PORT}\nlevel-seed=1234\nmax-tick-time=-1\nspawn-protection=0\nview-distance=8\n"
                                                 + ("level-type=minecraft\\:flat\ngenerate-structures=false\n" if flat else ""))
    return subprocess.Popen(command, cwd=where, stdout=open(RUN / f"{name}.log", "w"), stderr=subprocess.STDOUT, env={**os.environ, "LIBGL_ALWAYS_SOFTWARE": "1"},
                            start_new_session=True)


def read(name):
    bodies, blocks, whole, scenes = collections.defaultdict(dict), collections.defaultdict(dict), set(), []
    for line in open(RUN / "sight" / f"{name}.tsv", encoding="utf-8"):
        part = line.rstrip("\n").split("\t")
        if part[2] == "SCENE": scenes.append((int(part[0]), part[3]))
        elif part[2] == "BLOCKS": whole.add((part[1], int(part[0])))
        elif part[2] == "E": bodies[part[1], part[3]][int(part[0])] = part[4:]
        elif part[2] == "B": blocks[part[1], int(part[0])][part[3]] = part[4:]
    return bodies, blocks, whole, scenes


def compare(name):
    """Both sides are only held against each other where the server's side stood still for half a second."""
    bodies, blocks, whole, scenes = read("server")
    seen, seen_blocks, seen_whole, _ = read(name)
    scene = lambda now: next((one for since, one in reversed(scenes) if since <= now), "?")
    wrong, checked, examples = collections.Counter(), collections.Counter(), {}
    for (player, body), track in bodies.items():
        if player != name: continue
        for now, there in track.items():
            around = [track.get(now + d) for d in range(-10, 11)]
            view = seen.get((player, body), {})
            # A game that lags skips ticks.
            here = next((view[now + d] for d in (0, 1, -1, 2, -2) if now + d in view), None)
            # Somebody away from the server or still loading sees nothing at all.
            if None in around or not any(now + d in SEEN_AT[name] for d in (-2, -1, 0, 1, 2)): continue
            checked[scene(now)] += 1
            faults = []
            if here is None: faults.append("not there")
            else:
                near = min(sum((float(here[i]) - float(at[i])) ** 2 for i in range(3)) ** 0.5 for at in around)
                if near > 1.0: faults.append("elsewhere")
                for field, label in ((3, "vehicle"), (4, "state"), (5, "equipment")):
                    if all(at[field] == there[field] for at in around) and here[field] != there[field]: faults.append(label)
            for fault in faults:
                wrong[scene(now), fault] += 1
                examples.setdefault((scene(now), fault), (now, body, there, here))
    for key in whole & seen_whole:
        if key[0] != name: continue
        both = blocks.get(key, {}), seen_blocks.get(key, {})
        checked[scene(key[1]) + " blocks"] += len(both[0])
        for pos in both[0].keys() | both[1].keys():
            if both[0].get(pos) != both[1].get(pos):
                wrong[scene(key[1]), "blocks"] += 1
                examples.setdefault((scene(key[1]), "blocks"), (key[1], pos, both[0].get(pos), both[1].get(pos)))
    print(f"\n{name}: compared {dict(checked)}")
    for key, count in wrong.most_common(): print(f"  {key[0]}: {key[1]} {count} times, first at {examples[key]}")


SEEN_AT = {}

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("scenes")
    parser.add_argument("--ticks", default="4000")
    parser.add_argument("--other-build", action="store_true", help="Ben has another build of the mod and has to be turned away")
    parser.add_argument("--built", action="store_true", help="nothing has changed since the last build")
    options = parser.parse_args()
    NAMES = () if options.scenes == "apart" else ("Anna", "Ben")
    if not options.built:
        subprocess.run(["sh", "./gradlew", "-I", "tools/multiplayer/launch.gradle", "writeLaunch", "--no-daemon", "--console=plain", "-q"], cwd=ROOT, check=True)
    classpath = (ROOT / "build/multiplayer-classpath.txt").read_text().strip()
    shutil.rmtree(RUN, ignore_errors=True)
    RUN.mkdir(parents=True)
    other = classpath
    if options.other_build:
        shutil.copytree(ROOT / "build/resources/main", RUN / "other")
        (RUN / "other/another-build.txt").write_text("one more file\n")
        other = classpath.replace(str(ROOT / "build/resources/main"), str(RUN / "other"))
    server = start("server", "server", {"crossed.multiplayer": options.scenes, "crossed.multiplayer.ticks": options.ticks}, ["nogui"], classpath)
    games = []
    try:
        while "Done (" not in (RUN / "server.log").read_text():
            if server.poll() is not None: sys.exit("the server did not start, see " + str(RUN / "server.log"))
            time.sleep(1)
        for name in NAMES:
            games.append(start(name, "client", {"crossed.multiplayer.join": f"127.0.0.1:{PORT}"},
                               ["--username", name, "--width", "854", "--height", "480"], other if name == "Ben" else classpath))
        if options.other_build:
            log = lambda name: (RUN / f"{name}.log").read_text()
            while "WITNESS disconnected" not in log("Ben") or "Anna joined the game" not in log("server"): time.sleep(1)
            print(*[line for line in log("Ben").splitlines() if "disconnected with reason" in line or line.startswith("Use the same")], sep="\n")
            print("Ben got in" if "Ben joined the game" in log("server") else "Ben stayed out, Anna got in")
            sys.exit()
        while server.poll() is None:
            for name, game in zip(NAMES, games):
                if game.poll() is not None and server.poll() is None and "DONE" not in (RUN / "server.log").read_text():
                    sys.exit(f"{name}'s game is gone, see {RUN / (name + '.log')}")
            time.sleep(2)
        for game in games: game.wait(60)
    finally:
        for one in [server, *games]:
            # The game itself is a child of xvfb-run, and one left over would join the next server.
            try: os.killpg(one.pid, signal.SIGKILL)
            except ProcessLookupError: pass
    for line in (RUN / "server.log").read_text().splitlines():
        if "[Multiplayer]" in line: print(line.split("[Multiplayer] ")[1])
    for name in ("server", *NAMES):
        trouble = [line for line in (RUN / f"{name}.log").read_text().splitlines() if re.search(r"/(ERROR|FATAL)\]|Exception|/WARN\].*crossed", line)]
        print(f"\n{name}: {len(trouble)} lines of trouble in the log", *collections.Counter(re.sub(r"^\[[^]]*\] ", "", line)[:220] for line in trouble).most_common(12), sep="\n  ")
    for name in NAMES:
        SEEN_AT[name] = {now for track in read(name)[0].values() for now in track}
        compare(name)
