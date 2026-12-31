#!/usr/bin/env python3
"""Films Crossed scenes in the real client and cuts before next to now. See README.md.

  tools/film/film.py list
  tools/film/film.py <clip>[,<clip>] [--before origin/main] [--now work] [--out DIR] [--rate N] [--fresh]

--before none films only one side. "work" is the checkout as it is, uncommitted changes included.
"""
import argparse, csv, fcntl, hashlib, json, math, os, pathlib, re, shutil, subprocess, sys, tempfile, time
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor

HERE = pathlib.Path(__file__).resolve().parent
REPO = HERE.parents[1]
WORK = pathlib.Path(os.environ.get("FILM_WORK", "/tmp/crossed-film"))
SHARED = pathlib.Path("/mnt/project-files")
CACHE = pathlib.Path(os.environ.get("FILM_CACHE", SHARED / "film-cache" if SHARED.is_dir() else WORK / "cache"))
CONFIG = json.loads((HERE / "scenes.json").read_text())
JAVA = HERE / "overlay/java/com/branrod/crossednomad"
TICKS = 20


def stop(text): sys.exit("film: " + text)


def git(*args, cwd=REPO, env=None):
    done = subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True, env=env)
    if done.returncode: stop(f"git {' '.join(args)}: {done.stderr.strip()}")
    return done.stdout.strip()


# ---------------------------------------------------------------- which version, and whether it was filmed already

def commit(name):
    if name != "work": return git("rev-parse", "--verify", name + "^{commit}")
    # The checkout as it is, new files included, without touching its index or its branch.
    WORK.mkdir(parents=True, exist_ok=True)
    env = dict(os.environ, GIT_INDEX_FILE=str(WORK / "index"))
    git("read-tree", "HEAD", env=env)
    git("add", "-A", env=env)
    tree = git("write-tree", env=env)
    if tree == git("rev-parse", "HEAD^{tree}"): return git("rev-parse", "HEAD")
    who = {k: "film" for k in ("GIT_AUTHOR_NAME", "GIT_COMMITTER_NAME", "GIT_AUTHOR_EMAIL", "GIT_COMMITTER_EMAIL")}
    return git("commit-tree", tree, "-p", "HEAD", "-m", "film", env=dict(os.environ, **who))


def digest(*parts): return hashlib.sha256("\0".join(parts).encode()).hexdigest()[:12]


def game(sha):
    """What the player gets: the same after a merge, or when only tests and docs changed."""
    return digest(git("ls-tree", "-r", sha, "--", "src/main", "build.gradle", "gradle.properties"))


def sources(file): return [JAVA / f"show/{file}.java"] + [JAVA / f"{other}.java" for other in CONFIG["files"][file].get("with", [])]


def place(sha, file, scene, rate):
    kit = [JAVA / "show/ClientShow.java", JAVA / "show/ShowScene.java", HERE / "overlay/show.gradle", *sources(file)]
    return CACHE / f"{scene}-{game(sha)}-{digest(str(rate), *(p.read_text() for p in kit))}"


# ---------------------------------------------------------------- filming

def checkout(side, sha):
    where = WORK / side
    if not (where / ".git").exists():
        git("worktree", "prune")
        git("worktree", "add", "--force", "--detach", str(where), sha)
    git("checkout", "--force", "--detach", sha, cwd=where)
    git("clean", "-fdq", cwd=where)
    return where


def gradle(where, log, *args, limit, display=None):
    command = ["sh", "./gradlew", *args, "--console=plain"]
    if display: command = ["xvfb-run", "-a", "-n", str(display), "-s", "-screen 0 1280x720x24", *command]
    for attempt in range(6):
        with open(log, "w") as out:
            try: code = subprocess.run(command, cwd=where, stdout=out, stderr=subprocess.STDOUT, timeout=limit, env=dict(os.environ, LIBGL_ALWAYS_SOFTWARE="1")).returncode
            except subprocess.TimeoutExpired: stop(f"gave up after {limit} s, see {log}")
        text = log.read_text(errors="replace")
        if code == 0: return text
        # Maven Central turns a new machine away for a moment when it asks for too much at once.
        if not re.search(r"status code (429|5\d\d)|Read timed out|Connection reset|Failed to download", text): break
        time.sleep(8)
    lines = [l for l in text.splitlines() if re.search(r"error:|Exception|went wrong|Could not", l)]
    stop(f"{' '.join(args[:1])} failed, see {log}\n" + "\n".join(lines[:12]))


def prepare(side, sha, files, scenes, rates):
    where = checkout(side, sha)
    base = where / "src/gametest/java/com/branrod/crossednomad"
    for source in [JAVA / "show/ClientShow.java", JAVA / "show/ShowScene.java", *(p for f in files for p in sources(f))]:
        target = base / source.relative_to(JAVA)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(source, target)
    # Only the scenes that are wanted, so that one that does not fit an older version cannot break the others.
    (base / "show/Stage.java").write_text("package com.branrod.crossednomad.show;\n\nimport java.util.ArrayList;\nimport java.util.List;\n\nfinal class Stage {\n\tprivate Stage() { }\n\n"
            "\tstatic List<ShowScene> scenes() {\n\t\tList<ShowScene> all = new ArrayList<>();\n" + "".join(f"\t\tall.addAll({f}.all());\n" for f in files) + "\t\treturn all;\n\t}\n\n"
            "\tstatic float rate(String scene) {\n\t\treturn switch (scene) {\n" + "".join(f'\t\t\tcase "{s}" -> {rates[s]}F;\n' for s in scenes) + "\t\t\tdefault -> 4.0F;\n\t\t};\n\t}\n}\n")
    with open(where / "build.gradle", "a") as out: out.write((HERE / "overlay/show.gradle").read_text())
    mod = where / "src/gametest/resources/fabric.mod.json"
    data = json.loads(mod.read_text())
    data["entrypoints"]["client"] = ["com.branrod.crossednomad.show.ClientShow"]
    mod.write_text(json.dumps(data, indent=2))
    return where


def film(side, sha, wanted, rates):
    """wanted: scene -> (file, where it is kept)"""
    runs = defaultdict(list)
    for scene, (file, _) in wanted.items(): runs[CONFIG["files"][file]["run"]].append(scene)
    for run, scenes in runs.items():
        started = time.time()
        where = prepare(side, sha, sorted({wanted[s][0] for s in scenes}), scenes, rates)
        log = WORK / f"{side}-{run}.log"
        text = gradle(where, log, "runClientShow", "-Pshow=" + ",".join(scenes), limit=1500, display=90 if side == "before" else 91)
        shots = where / "build/run/show/show"
        if "CLIENTSHOW done" not in text: stop(f"the game ended early, see {log}")
        for scene in scenes: keep(shots, scene, text, wanted[scene][1])
        shutil.rmtree(shots)
        print(f"  {side}: filmed {', '.join(scenes)} in {time.time() - started:.0f} s", flush=True)


def keep(shots, scene, text, target):
    pictures = sorted((shots / scene).glob("*.png"))
    if len(pictures) < 10: stop(f"{scene}: only {len(pictures)} pictures")
    times = [int(p.stem) / 1000 for p in pictures]
    marks = {}
    block = text.split(f"CLIENTSHOW scene {scene}\n")[1].split("CLIENTSHOW scene ")[0]
    for what, tick in re.findall(r"CLIENTSHOW mark (\S+) (\d+)", block): marks.setdefault(what, int(tick))
    with tempfile.TemporaryDirectory(dir=WORK) as folder:
        folder = pathlib.Path(folder)
        # Every picture with the time it was taken at, 1 tick = 1/20 s; slow motion then has all of them to go by.
        listing = folder / "list.txt"
        listing.write_text("".join(f"file '{p}'\nduration {(b - a) / TICKS:.6f}\n" for p, a, b in zip(pictures, times, times[1:])) + f"file '{pictures[-1]}'\n")
        ffmpeg("-f", "concat", "-safe", "0", "-i", listing, "-fps_mode", "vfr", "-c:v", "libx264", "-preset", "veryfast", "-crf", "14", "-g", "30", "-pix_fmt", "yuv420p", folder / "film.mkv")
        for name in ("track.csv", "drawn.csv"):
            (folder / name).write_text("".join(l + "\n" for l in (shots / name).read_text().splitlines() if l.startswith(scene + ",")))
        (folder / "info.json").write_text(json.dumps({"start": times[0], "end": times[-1], "pictures": len(times), "gap": round(max(b - a for a, b in zip(times, times[1:])), 2), "marks": marks}))
        target.mkdir(parents=True, exist_ok=True)
        seen = [{l.split(",")[2] for l in (folder / name).read_text().splitlines()} for name in ("track.csv", "drawn.csv")]
        # A stage that stayed empty must not be kept as somebody's BEFORE.
        if len(seen[0] & seen[1]) * 2 <= len(seen[0]) or not seen[0]: stop(f"{scene}: {len(seen[0] & seen[1])} of {len(seen[0])} Crossed ever came into the picture; not kept")
        # The note comes last: without it the folder does not count as filmed.
        for name in ("film.mkv", "track.csv", "drawn.csv", "info.json"): shutil.copyfile(folder / name, target / name)


def ffmpeg(*args): subprocess.run(["ffmpeg", "-v", "error", "-y", *map(str, args)], check=True)


# ---------------------------------------------------------------- checks

def spans(ticks):
    """Runs of ticks, as [first, last]."""
    out = []
    for t in sorted(ticks):
        if out and t - out[-1][1] <= 20: out[-1][1] = t
        else: out.append([t, t])
    return out


def check(folder):
    """What the numbers say went wrong: [(what, body, first tick, last tick)]."""
    found = []
    bodies = defaultdict(list)
    for _, tick, body, x, y, z, yaw, health, far, marks in csv.reader(open(folder / "track.csv")):
        bodies[int(body)].append((int(tick), float(x), float(y), float(z), float(yaw), float(health), float(far), marks))
    names = {body: number for number, body in enumerate(sorted(bodies), 1)}
    last = max((t[-1][0] for t in bodies.values()), default=0)
    if not bodies: return [("NO CROSSED AT ALL", 0, 0, 0)], names
    for body, track in bodies.items():
        turn = [0.0] + [abs((b[4] - a[4] + 180) % 360 - 180) for a, b in zip(track, track[1:])]
        spin, stuck, most = set(), set(), 0.0
        for i in range(len(track)):
            t = track[i]
            if t[5] <= 0: break
            if i >= 40:
                a = track[i - 40]
                # Twice round in two seconds, to and fro counted together, without getting anywhere. The two spinners that were
                # seen in a film made 4.7 and 5; an ordinary fight stays below 1.6.
                if sum(turn[i - 39:i + 1]) >= 720 and math.dist(a[1:4], t[1:4]) < 4: spin.update(range(a[0], t[0] + 1)); most = max(most, sum(turn[i - 39:i + 1]) / 360)
            if i >= 120:
                a = track[i - 120]
                part = track[i - 120:i + 1]
                if all("T" in p[7] and "R" not in p[7] and p[6] > 4 for p in part) and max(math.dist(a[1:4], p[1:4]) for p in part) < 0.75: stuck.update(range(a[0], t[0] + 1))
        for a, b in spans(spin): found.append((f"spins, up to {most:.1f} times round in 2 s", body, a, b))
        for a, b in spans(stuck): found.append(("stands still though it has a target", body, a, b))
        if track[-1][0] < last - 1 and track[-1][5] > 0: found.append(("vanishes", body, track[-1][0], last))
    broken, drawn = defaultdict(set), set()
    for _, tick, body, times, bad in csv.reader(open(folder / "drawn.csv")):
        drawn.add(int(body))
        if int(bad): broken[int(body)].add(int(tick))
    for body, ticks in broken.items():
        for a, b in spans(ticks): found.append(("PARTS OF THE BODY MISSING", body, a, b))
    for body in bodies.keys() - drawn: found.append(("never in the picture", body, 0, last))
    return found, names


def report(clip, side, scene, folder):
    info = json.loads((folder / "info.json").read_text())
    found, names = check(folder)
    lines = [f"{clip} {side} {scene}: {len(names)} Crossed, {info['pictures']} pictures for {info['end'] - info['start']:.0f} ticks"
             + (f", ONE GAP OF {info['gap']} TICKS" if info["gap"] > 2 else "") + (", nothing found" if not found else "")]
    lines += [f"    {what}: no. {names.get(body, 0)}, ticks {a} to {b}" for what, body, a, b in found[:8]]
    if len(found) > 8: lines.append(f"    and {len(found) - 8} more")
    return lines, found


# ---------------------------------------------------------------- the cut

def cut(clip, sides, out):
    """sides: [(label, {scene: folder})]"""
    setup = CONFIG["clips"][clip]
    close = setup.get("close", False)
    wide, high, fps = (896, 720, 60) if close else (960, 540, 30)
    with tempfile.TemporaryDirectory(dir=WORK) as folder:
        folder = pathlib.Path(folder)

        def one(number):
            part = setup["parts"][number]
            slow = part.get("slow", 1)
            inputs, chains = [], []
            for k, (label, films) in enumerate(sides):
                info = json.loads((films[part["scene"]] / "info.json").read_text())
                zero = 0
                if "align" in part:
                    if part["align"] in info["marks"]: zero = info["marks"][part["align"]]
                    else: print(f"  {label}: {part['scene']} never got to \"{part['align']}\", not lined up"); zero = -part["from"]
                begin = max(0.0, (zero + part["from"] - info["start"]) / TICKS)
                length = (part["to"] - part["from"]) / TICKS
                inputs += ["-ss", f"{begin:.3f}", "-t", f"{length:.3f}", "-i", films[part["scene"]] / "film.mkv"]
                crop = "crop=in_w*0.7:in_h:in_w*0.15:0," if close else ""
                name = f"drawtext=text='{label}':x=20:y=20:fontsize={40 if close else 34}:fontcolor=white:box=1:boxcolor=black@0.6:boxborderw=8" if len(sides) > 1 else "null"
                # Whichever is shorter holds its last picture, so that both sides always have the same length.
                chains.append(f"[{k}]{crop}scale={wide}:{high},setpts={slow}*(PTS-STARTPTS),fps={fps},tpad=stop_mode=clone:stop=-1,trim=duration={length * slow:.3f},{name}[s{k}]")
            joined = "".join(f"[s{k}]" for k in range(len(sides))) + (f"hstack=inputs={len(sides)}," if len(sides) > 1 else "null,")
            (folder / f"title{number}.txt").write_text(part["title"])
            chains.append(f"{joined}drawtext=textfile='{folder}/title{number}.txt':x=(w-tw)/2:y=h-56:fontsize=32:fontcolor=white:box=1:boxcolor=black@0.6:boxborderw=8")
            ffmpeg(*inputs, "-filter_complex", ";".join(chains), "-c:v", "libx264", "-crf", "21", "-pix_fmt", "yuv420p", folder / f"part{number}.mp4")

        with ThreadPoolExecutor(2) as pool: list(pool.map(one, range(len(setup["parts"]))))
        (folder / "parts.txt").write_text("".join(f"file 'part{n}.mp4'\n" for n in range(len(setup["parts"]))))
        ffmpeg("-f", "concat", "-safe", "0", "-i", folder / "parts.txt", "-c", "copy", "-movflags", "+faststart", folder / "clip.mp4")
        # Two moments of every part in one small picture, for a quick look.
        at, moments = 0.0, []
        for part in setup["parts"]:
            length = (part["to"] - part["from"]) / TICKS * part.get("slow", 1)
            moments += [at + length * 0.35, at + length * 0.75]
            at += length
        sheet([(folder / "clip.mp4", m) for m in moments], *((2, 640) if close else (1, 1280) if len(sides) > 1 else (2, 640)), folder, out / f"{clip}-look.png")
        name = clip + ("-before-vs-now" if len(sides) > 1 else "") + ".mp4"
        shutil.copyfile(folder / "clip.mp4", out / name)
    return out / name


def sheet(moments, columns, width, folder, target):
    pieces = pathlib.Path(tempfile.mkdtemp(dir=folder))
    for i, (film, at) in enumerate(moments): ffmpeg("-ss", f"{max(0.0, at):.3f}", "-i", film, "-frames:v", "1", "-vf", f"scale={width}:-2", pieces / f"{i:03d}.png")
    ffmpeg("-i", pieces / "%03d.png", "-vf", f"tile={columns}x{-(-len(moments) // columns)}", "-frames:v", "1", pieces / "sheet.png")
    shutil.copyfile(pieces / "sheet.png", target)


# ----------------------------------------------------------------

def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument("clips")
    ask.add_argument("--before", default="origin/main")
    ask.add_argument("--now", default="work")
    ask.add_argument("--out", type=pathlib.Path, default=SHARED / "clips" if SHARED.is_dir() else WORK / "clips")
    ask.add_argument("--rate", type=float, help="game ticks a second while filming; fewer give more pictures (default 4 close up, 8 from afar)")
    ask.add_argument("--fresh", action="store_true", help="film again even if this version was filmed before")
    args = ask.parse_args()
    if args.clips == "list":
        for name, clip in CONFIG["clips"].items(): print(f"{name:10} {clip['about']}")
        return
    clips = args.clips.split(",")
    for clip in clips:
        if clip not in CONFIG["clips"]: stop(f"no clip called {clip}; there are {', '.join(CONFIG['clips'])}")
    started = time.time()
    versions = [("BEFORE", "before", commit(args.before))] if args.before != "none" else []
    versions.append(("NOW", "now", commit(args.now)))
    if len(versions) > 1 and game(versions[0][2]) == game(versions[1][2]): stop(f"the game is the same in {args.before} and {args.now}; pass another --before, or --before none")
    WORK.mkdir(parents=True, exist_ok=True)
    args.out.mkdir(parents=True, exist_ok=True)
    lock = open(WORK / "lock", "w")
    try: fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError: stop(f"already filming in {WORK}; wait for it, or set FILM_WORK to another folder")
    rates, films, missing = {}, {}, {}
    for clip in clips:
        for part in CONFIG["clips"][clip]["parts"]: rates[part["scene"]] = args.rate or (4.0 if CONFIG["clips"][clip].get("close") else 8.0)
    for label, side, sha in versions:
        films[label], missing[side] = {}, {}
        for clip in clips:
            for part in CONFIG["clips"][clip]["parts"]:
                file, scene = CONFIG["clips"][clip]["file"], part["scene"]
                where = films[label][scene] = place(sha, file, scene, rates[scene])
                if args.fresh or not (where / "info.json").exists(): missing[side][scene] = (file, where)
        kept = [s for s in films[label] if s not in missing[side]]
        if kept: print(f"  {side}: already filmed, reused: {', '.join(kept)}", flush=True)
    todo = [(side, sha, missing[side], rates) for _, side, sha in versions if missing[side]]
    # The first start of all fetches the game's files; two at once would get in each other's way.
    if todo and not (WORK / "ready").exists():
        gradle(checkout(*todo[0][:2]), WORK / "assets.log", "downloadAssets", limit=900)
        (WORK / "ready").touch()
    with ThreadPoolExecutor(2) as pool: list(pool.map(lambda job: film(*job), todo))
    for clip in clips:
        scenes = list(dict.fromkeys(part["scene"] for part in CONFIG["clips"][clip]["parts"]))
        for label, side, _ in versions:
            for scene in scenes:
                lines, found = report(clip, side, scene, films[label][scene])
                print("\n".join(lines))
                shown = [f for f in found if f[2] or f[0].isupper()][:2]
                if side == "now" and shown:
                    info = json.loads((films[label][scene] / "info.json").read_text())
                    moments = [(films[label][scene] / "film.mkv", (min(a + step, info["end"] - 1) - info["start"]) / TICKS) for _, _, a, _ in shown for step in (0, 15, 30)]
                    with tempfile.TemporaryDirectory(dir=WORK) as folder: sheet(moments, 3, 480, pathlib.Path(folder), args.out / f"{clip}-{scene}-found.png")
                    print(f"    look: {args.out}/{clip}-{scene}-found.png")
        made = cut(clip, [(label, films[label]) for label, _, _ in versions], args.out)
        print(f"{clip}: {made}\n    look: {args.out}/{clip}-look.png")
    print(f"took {time.time() - started:.0f} s")


if __name__ == "__main__": main()
