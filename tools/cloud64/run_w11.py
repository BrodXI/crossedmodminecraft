#!/usr/bin/env python3
"""W11 480-tick observer, ephemeral cloud-only; no production source changes."""
import argparse
import csv
from datetime import datetime
import json
import math
import os
from pathlib import Path
import re
import shutil
import signal
import statistics
import struct
import subprocess
import sys
import time
import uuid

import run_cloud64 as cloud

ROOT = cloud.ROOT
ASSETS = Path(__file__).parent / "w11"
EVIDENCE = cloud.EVIDENCE
LOCKS = {
    "fixture.py": "17d909b7720ac025ab335617dd8306b5e4f19a683e6525a89ffc7c8f3f85ae43",
    "W11PerfTelemetry.java": "3fc5713e24dc14b39faaf20b4dfb57d3eefc2980dac197a39ab6516ff6b04007",
    "W11PerfTickMixin.java": "164d5fdcdfe01b281d2a46dab36ea7cff8746317541bbe7b8656c86ed7d68e49",
}
AI = ROOT / "src/main/java/com/branrod/crossednomad/entity/ai"
GOAL = AI / "CrossedTraversalGoal.java"
FAIR = AI / "CrossedFairPlannerBudget.java"
MIXINS = ROOT / "src/main/resources/crossed_nomad.mixins.json"
NAMES = ("w11-ticks.csv", "w11-actors.csv", "w11-identity.csv", "w11-closed.ack")
TICKS = 480
RECORDING = "CrossedW11"
JVM_PID_RECEIPT = "w11-jvm.pid"


def check(value, why):
    if not value:
        raise RuntimeError(why)


def verify_checked_out_source():
    """New immutable scenarios measure the exact clean dispatched commit."""
    check(not os.environ.get("CROSSED64_CANDIDATE", "").strip(),
          "This scenario requires an exact committed source, not an archive overlay")
    head = cloud.git_sha()
    if os.environ.get("GITHUB_ACTIONS") == "true":
        check(head == os.environ.get("GITHUB_SHA"), "Dispatched source commit mismatch")
    paths = ("src", "build.gradle", "settings.gradle", "gradle.properties", "gradle", "gradlew")
    subprocess.run(["git", "-c", "core.filemode=false", "diff", "--exit-code", "HEAD", "--", *paths],
                   cwd=ROOT, check=True)
    for options in (("--others", "--exclude-standard"), ("--others", "--ignored", "--exclude-standard")):
        extra = subprocess.check_output(["git", "ls-files", *options, "--", *paths], cwd=ROOT, text=True)
        check(not extra.strip(), "Uncommitted source/build files: " + extra)
    return {"commit": head, "git_trees": {p: subprocess.check_output(
        ["git", "rev-parse", "HEAD:" + p], cwd=ROOT, text=True).strip() for p in paths}}


def once(text, old, new):
    check(text.count(old) == 1, "Unexpected instrumentation anchor: " + old)
    return text.replace(old, new, 1)


def verify_assets():
    for name, digest in LOCKS.items():
        check(cloud.sha((ASSETS / name).read_bytes()) == digest, "W11 asset lock mismatch: " + name)


def stage_fixture(source):
    fixture = once(source, "import json\n", "import json\nimport os\n")
    fixture = once(fixture, "closed=wait_closed(HERE.parent)",
                   "closed=wait_closed(pathlib.Path(os.environ['CROSSED64_RUNTIME']))")
    # The driver dumps the recording after all final witnesses, before shutdown.
    return once(fixture, '        try:cmd(r,"stop")\n        except Exception as e:print("SERVER_STOP_WARNING",repr(e),flush=True)',
                '        print("W11_DRIVER_OWNS_SHUTDOWN",flush=True)')


def stage_telemetry(source):
    # Capture from the actual game JVM after all measured frames, not a Gradle
    # launcher or external attach process. The unchanged CSV ack follows dump.
    return once(source, '            Path pending = Path.of("w11-closed.ack.tmp");',
        '''            var recordings = jdk.jfr.FlightRecorder.getFlightRecorder().getRecordings().stream()
                    .filter(recording -> recording.getName().equals("CrossedW11")).toList();
            Path measuredProfile = Path.of("w11-measured.jfr");
            if (recordings.size() != 1 || Files.exists(measuredProfile))
                throw new IOException("Expected unique fresh W11 measurement recording");
            recordings.get(0).dump(measuredProfile);
            if (Files.size(measuredProfile) == 0) throw new IOException("Empty W11 measurement recording");
            Files.writeString(Path.of("w11-jvm.pid"), Long.toString(ProcessHandle.current().pid()),
                    java.nio.file.StandardOpenOption.CREATE_NEW);
            Path pending = Path.of("w11-closed.ack.tmp");''')


def server_jvm_identity(runtime, proc_root=Path("/proc"), readlink=os.readlink):
    """Use the measured JVM's own PID, not Gradle's process group or argv."""
    raw = (runtime/JVM_PID_RECEIPT).read_text(encoding="utf8").strip()
    check(raw.isdecimal() and int(raw) > 1, "Invalid measured JVM PID")
    pid = int(raw)
    entry = proc_root/str(pid)
    check(Path(readlink(entry/"cwd")).resolve() == runtime.resolve(), "Measured JVM runtime differs")
    check(Path(readlink(entry/"exe")).name == "java", "Measured PID is not a Java executable")
    # Linux proc(5): starttime is field 22. The parenthesized comm may contain spaces.
    fields = (entry/"stat").read_text(encoding="utf8").rsplit(")", 1)[1].split()
    check(len(fields) > 19 and fields[19].isdecimal(), "Invalid measured JVM start time")
    return pid, int(fields[19])


def capture_shutdown_threads(runtime, evidence, identity):
    """Best-effort post-measurement diagnostics; never convert a failed stop to success."""
    path = evidence / "shutdown-thread-dump.txt"
    try:
        check(identity is not None, "Measured JVM identity unavailable before shutdown")
        check(server_jvm_identity(runtime) == identity, "Measured JVM identity changed before attach")
        pid, starttime = identity
        result = subprocess.run(["jcmd", str(pid), "Thread.print", "-l"],
                                capture_output=True, text=True, timeout=20)
        path.write_text(f"server_pid={pid} starttime={starttime} exit={result.returncode}\n" +
                        result.stdout + result.stderr, encoding="utf8")
    except (OSError, RuntimeError, ValueError, IndexError, subprocess.TimeoutExpired) as exc:
        path.write_text(f"Shutdown diagnostic unavailable: {type(exc).__name__}: {exc}\n",
                        encoding="utf8")


def drain_shutdown_tickets(r, evidence, *, clock=time.monotonic, sleep=time.sleep):
    """Release the ephemeral runner and forced tickets AFTER the final witness.

    Vanilla 1.21.1 can repeatedly requeue a chunk unload during shutdown when
    its saving future is done but its generation references have not drained.
    Give ordinary server ticks a bounded opportunity to finish those tasks
    before requesting a normal save-and-stop. Never change measured gameplay.
    """
    check((evidence/"w11-measured-verdict.json").is_file(), "Teardown before measured verdict")
    receipt = {"minimum_drain_ticks":100, "complete":False, "commands":[]}
    def command(value):
        response = r.cmd(value)
        receipt["commands"].append({"command":value,"response":response})
        return response
    def game_tick():
        response = command("time query gametime")
        match = re.search(r"(?i)\btime is\s+(\d+)\b", response)
        check(match is not None, "Cannot verify post-measurement server tick")
        return int(match.group(1))
    try:
        command("player V7P0 stop")
        command("player V7P0 kill")
        command("forceload remove all")
        deadline = clock() + 120
        start = None
        while clock() < deadline:
            players = command("list")
            match = re.search(r"(?i)\bthere are\s+(\d+)\s+of a max of\s+\d+\s+players online", players)
            check(match is not None, "Cannot verify ephemeral runner disconnect")
            tick = game_tick()
            if int(match.group(1)) == 0:
                if start is None:
                    start = tick
                    receipt["drain_start_tick"] = tick
                check(tick >= start, "Post-measurement server time regressed")
                if tick-start >= receipt["minimum_drain_ticks"]:
                    receipt["drain_end_tick"] = tick
                    receipt["complete"] = True
                    break
            else:
                start = None
            sleep(1)
        check(receipt["complete"], "Post-measurement ticket drain did not finish")
    finally:
        (evidence/"shutdown-drain.json").write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf8")


def stop_server(proc, evidence):
    from rcon_client import Rcon
    r = Rcon()
    try:
        drain_shutdown_tickets(r,evidence)
        try: r.cmd("stop")
        except (OSError, ConnectionError): pass  # stop may close its socket
    finally:
        r.close()
    check(proc.wait(timeout=240)==0, "Server did not stop cleanly")


def patches():
    verify_assets()
    goal = GOAL.read_text(encoding="utf8")
    check(re.search(r"MAX_PLANS_PER_SERVER_TICK\s*=\s*4\s*;", goal) and
          re.search(r"MAX_PROBES_PER_SERVER_TICK\s*=\s*32\s*;", goal), "4/32 cap mismatch")
    plan = r"tryAcquirePlannerSlot\(world(?:,\s*PlannerSite\.[A-Z0-9_]+)?\)"
    probe = r"acquireProbe\(world,\s*now,\s*([A-Za-z0-9_]+|\d+),\s*(?:invalidated|false)\)"
    goal, np = re.subn(plan, lambda m: "W11PerfTelemetry.plan(this.mob, world.getServer().getOverworld().getTime(), " + m[0] + ")", goal)
    goal, nq = re.subn(probe, lambda m: "W11PerfTelemetry.probe(this.mob, " + m[1] + ", " + m[0] + ")", goal)
    check(np == len(re.findall(r"tryAcquirePlannerSlot\(world\b", goal)) and np >= 6 and
          nq == len(re.findall(r"acquireProbe\(world\b", goal)) and nq >= 2, "Unobserved Goal acquisition site")
    fair = FAIR.read_text(encoding="utf8")
    # firstDeniedTick is already final and marks actual ticket creation in a5.
    check("this.firstDeniedTick = lastRequestTick;" in fair, "Unexpected scheduler age semantics")
    fair = once(fair, "                Ticket ticket = entry.getValue();", "                Ticket ticket = entry.getValue();\n                W11PerfTelemetry.ticket(entry.getKey().uuid(), now - ticket.firstDeniedTick, false);")
    fair = once(fair, "        this.used++;\n        pending.remove(caller);", "        this.used++;\n        if (existing != null) W11PerfTelemetry.ticket(caller.uuid(), now - existing.firstDeniedTick, true);\n        pending.remove(caller);")
    mixins = json.loads(MIXINS.read_text(encoding="utf8"))
    check("W11PerfTickMixin" not in mixins["mixins"], "Observer already installed")
    mixins["mixins"].append("W11PerfTickMixin")
    gradle = (ROOT / "build.gradle").read_text(encoding="utf8")
    gradle += '\nloom { runs { server {\n    vmArg "-Dcrossed_nomad.w11_perf=true"\n    vmArg "-XX:StartFlightRecording=name='+RECORDING+',filename=server.jfr,settings=profile,dumponexit=true"\n} } }\n'
    paths = {GOAL: goal, FAIR: fair, MIXINS: json.dumps(mixins, indent=2) + "\n",
             ROOT / "build.gradle": gradle,
             AI / "W11PerfTelemetry.java": stage_telemetry((ASSETS / "W11PerfTelemetry.java").read_text(encoding="utf8")),
             ROOT / "src/main/java/com/branrod/crossednomad/mixin/W11PerfTickMixin.java": (ASSETS / "W11PerfTickMixin.java").read_text(encoding="utf8")}
    for p in paths:
        if p.name.startswith("W11Perf"):
            check(not p.exists(), "Existing staged observer: " + str(p))
    return paths, {"planner_callsites": np, "probe_callsites": nq}


def closed(runtime):
    ack = runtime / NAMES[-1]
    check(ack.is_file(), "Missing atomic post-close acknowledgment")
    sizes = [int(x) for x in ack.read_text(encoding="utf8").strip().split(",")]
    check(len(sizes) == 4 and sizes[0] >= TICKS and all(x > 0 for x in sizes[1:]), "Malformed close acknowledgment")
    paths = [runtime / n for n in NAMES[:-1]]
    check([p.stat().st_size for p in paths] == sizes[1:], "Closed CSV sizes differ")
    rows = []
    for path in paths:
        with path.open(encoding="utf8", newline="") as f:
            rows.append(list(csv.DictReader(f)))
    check([len(r) for r in rows] == [sizes[0], sizes[0]*64, 64], "Closed CSV row counts differ")
    return rows


def rcon_uuid(raw):
    parts = re.findall(r"-?\d+", raw)
    check(len(parts) == 4, "Malformed RCON UUID")
    return str(uuid.UUID(bytes=struct.pack(">iiii", *(int(p) for p in parts))))


def pct(values, p):
    return sorted(values)[max(0, math.ceil(len(values)*p)-1)]


def cpu_metrics(raw, first_ms, last_ms):
    """JFR sampled CPU-load fractions within the actual tick exposure."""
    events = raw["recording"]["events"]
    samples = []
    for event in events:
        if event["type"] != "jdk.CPULoad": continue
        v = event["values"]
        when = datetime.fromisoformat(v["startTime"].replace("Z", "+00:00")).timestamp()*1000
        if first_ms <= when <= last_ms:
            samples.append((float(v["jvmUser"])+float(v["jvmSystem"]),float(v["machineTotal"])))
    check(samples, "No JFR CPU load samples inside measured chase")
    return {"cpu_sample_count":len(samples),"mean_jvm_cpu_load_fraction":statistics.mean(s[0] for s in samples),"p95_jvm_cpu_load_fraction":pct([s[0] for s in samples],.95),"mean_machine_cpu_load_fraction":statistics.mean(s[1] for s in samples)}


def summarize(runtime, fixture_dir):
    ticks, actors, ids = closed(runtime)
    summary = {s["case"]: s for s in json.loads((fixture_dir / "summary-unprofiled-post.json").read_text(encoding="utf8"))}
    main = summary["cliffclear_fixed_sixty_four_named_ONE_player_pursuit"]
    final = summary["all_64_final_check"]
    witness = summary["w11_original_uuid_witness"]
    check(witness["initial"] == witness["final"] and len(set(witness["initial"])) == 64, "RCON original UUID lifecycle mismatch")
    check([r["uuid"] for r in ids] == [rcon_uuid(x) for x in witness["initial"]] and [int(r["slot"]) for r in ids] == list(range(64)), "Observer UUID mismatch")
    check(main["server_ticks"] >= TICKS and main["w7_long_player_path_length"] >= 48 and main["w7_long_player_reversals"] >= 1 and main["w7_long_uuid_masks_passed"] >= 10 and final["all64_present"] and final["all64_safe_y"], "RCON physical fixture failed")
    check(all(int(r["named_count"]) == 64 and int(r["bad_identity"]) == 0 and r["survival"] == "true" for r in ticks), "Per-tick original actors/Survival continuity failed")
    ix = [int(r["tick"]) for r in ticks]
    check(ix == list(range(ix[0], ix[0]+len(ix))), "Nonconsecutive tick frames")
    check(all(0 <= int(r["planner_admits"]) <= 4 and 0 <= int(r["probe_units"]) <= 32 for r in ticks), "Global budget violation")
    check(all(int(r["requests"]) == int(r["admitted"])+int(r["denied"]) for r in ids), "Actor admissions inconsistent")
    check(all(abs(float(r["initial_x"])-(0.5+(i%8)*1.1))<=.25 and abs(float(r["initial_y"])-77)<=.2 and abs(float(r["initial_z"])-(-4.5+(i//8)*1.1))<=.25 for i,r in enumerate(ids)), "Spawn positions changed")
    xyz = lambda r, pre="": tuple(float(r[pre+s]) for s in ("x","y","z"))
    t = ticks[:TICKS]
    players = [xyz(r, "player_") for r in t]
    travel = sum(math.dist(x,y) for x,y in zip(players,players[1:]))
    dx = [y[0]-x[0] for x,y in zip(players,players[1:])]
    grounded = sum(r["player_ground"] == "true" for r in t)
    check(all(29<=x<=110 and 83.5<=y<=86 and abs(z-.5)<=3 for x,y,z in players), "Runner left deck")
    check(travel>=48 and grounded>=math.ceil(.60*TICKS) and sum(v for v in dx if v>0)>=12 and sum(-v for v in dx if v<0)>=12 and int(t[-1]["runner_reversals"])>=1, "Insufficient actual runner motion")
    near6=near10=upper6=upper10=upper=0
    per_actor=[{"slot":i,"uuid":r["uuid"],"near6_ticks":0,"near10_ticks":0,
                "first_near6_tick":None,"first_near10_tick":None,
                "upper_ground_ticks":0,"first_upper_ground_tick":None,
                "upper_ground_near6_ticks":0,"upper_ground_near10_ticks":0,
                "first_upper_ground_near6_tick":None,"first_upper_ground_near10_tick":None,
                "first_observed_distance":None,"closest_distance":None,
                "last_observed_distance":None,"max_grounded_y":None,
                "first_wall_band_tick":None,"first_grounded_rise_ticks":[None]*7} for i,r in enumerate(ids)]
    per_tick=[{"tick":int(r["tick"]),"near6":0,"near10":0,"upper_ground":0,
               "upper_ground_near6":0,"upper_ground_near10":0} for r in t]
    for j,r in enumerate(actors):
        f,i=divmod(j,64)
        check(int(r["slot"])==i and int(r["tick"])==ix[f], "Missing/misordered actor frame")
        x,y,z=xyz(r); d=float(r["dist"])
        check(math.isfinite(d) and abs(math.dist((x,y,z),xyz(ticks[f],"player_"))-d)<1e-6 and y>=75, "Invalid actor distance/fall")
        if f>=TICKS: continue
        up=r["ground"]=="true" and y>=83.9 and 18<=x<=140 and -15<=z<=15
        upper+=up; upper6+=up and d<=6; upper10+=up and d<=10
        per_tick[f]["upper_ground"]+=up
        a=per_actor[i]
        if f==0: a["first_observed_distance"]=d
        a["last_observed_distance"]=d
        a["closest_distance"]=d if a["closest_distance"] is None else min(a["closest_distance"],d)
        if r["ground"]=="true":
            a["max_grounded_y"]=y if a["max_grounded_y"] is None else max(a["max_grounded_y"],y)
            # Original wall begins at x=18, base feet y=77, deck feet y=84.
            # This is a positional witness, not proof of a particular stair or plan.
            if x>=16 and -15<=z<=15:
                if a["first_wall_band_tick"] is None: a["first_wall_band_tick"]=f
                for rise in range(1,8):
                    if y>=77+rise-.1 and a["first_grounded_rise_ticks"][rise-1] is None:
                        a["first_grounded_rise_ticks"][rise-1]=f
        if up:
            a["upper_ground_ticks"]+=1
            if a["first_upper_ground_tick"] is None: a["first_upper_ground_tick"]=f
        for radius in (6,10):
            if d<=radius:
                per_tick[f][f"near{radius}"]+=1
                a[f"near{radius}_ticks"]+=1
                if a[f"first_near{radius}_tick"] is None: a[f"first_near{radius}_tick"]=f
                if up:
                    per_tick[f][f"upper_ground_near{radius}"]+=1
                    a[f"upper_ground_near{radius}_ticks"]+=1
                    key=f"first_upper_ground_near{radius}_tick"
                    if a[key] is None: a[key]=f
        near6+=d<=6; near10+=d<=10
    work=[int(r["work_ns"])/1e6 for r in t]; heap=[int(r["heap_used"]) for r in t]; alloc=[int(r["server_thread_alloc_bytes"]) for r in t]
    elapsed=int(t[-1]["elapsed_ns"])/1e9
    check(elapsed>0 and all(v>0 for v in work) and min(heap)>=0 and min(alloc)>=0, "Unavailable timing/heap/allocation measurements")
    ascent={"wall_band_distinct_actors":sum(a["first_wall_band_tick"] is not None for a in per_actor),
            "grounded_rise_distinct_actors":[sum(a["first_grounded_rise_ticks"][r] is not None for a in per_actor) for r in range(7)],
            "first_grounded_rise_frames":[min((a["first_grounded_rise_ticks"][r] for a in per_actor if a["first_grounded_rise_ticks"][r] is not None),default=None) for r in range(7)],
            "never_admitted_slots":[int(r["slot"]) for r in ids if int(r["requests"])>0 and int(r["admitted"])==0],
            "closest_actor_distance":min(a["closest_distance"] for a in per_actor),
            "scope":"Distinct original actors, first 480 frames; grounded heights in x>=16, -15<=z<=15; positional evidence only."}
    return {"fixture_qualified":True,"pursuit_success_claim":False,"ascent_diagnostics":ascent,"ticks":TICKS,"retained_frames":len(ticks),"actor_tick_denominator":64*TICKS,"near6_pairs":near6,"near10_pairs":near10,"near6_fraction":near6/(64*TICKS),"near10_fraction":near10/(64*TICKS),"upper_ground_pairs":upper,"upper_ground_near6_pairs":upper6,"upper_ground_near10_pairs":upper10,"actors_ever_near6":sum(a["near6_ticks"]>0 for a in per_actor),"actors_ever_near10":sum(a["near10_ticks"]>0 for a in per_actor),"actors_reached_upper_ground":sum(a["upper_ground_ticks"]>0 for a in per_actor),"actors_reached_upper_ground_near6":sum(a["upper_ground_near6_ticks"]>0 for a in per_actor),"actors_reached_upper_ground_near10":sum(a["upper_ground_near10_ticks"]>0 for a in per_actor),"last_120_near10_fraction":sum(r["near10"] for r in per_tick[-120:])/(64*120),"requesting_actors_without_planner_admission":sum(int(r["requests"])>0 and int(r["admitted"])==0 for r in ids),"per_actor":per_actor,"per_tick":per_tick,"runner_travel":travel,"runner_grounded_ticks":grounded,"elapsed_s":elapsed,"tps":TICKS/elapsed,"mean_mspt":statistics.mean(work),"median_mspt":statistics.median(work),"p95_mspt":pct(work,.95),"p99_mspt":pct(work,.99),"mean_heap_bytes":statistics.mean(heap),"peak_heap_bytes":max(heap),"p95_heap_bytes":pct(heap,.95),"mean_server_thread_alloc_bytes_per_tick":statistics.mean(alloc),"gc_count_delta":int(t[-1]["gc_count"])-int(t[0]["gc_count"]),"gc_ms_delta":int(t[-1]["gc_ms"])-int(t[0]["gc_ms"]),"planner_peak":max(int(r["planner_admits"]) for r in t),"probe_peak":max(int(r["probe_units"]) for r in t),"ticket_max_age":max(int(r["ticket_max_age"]) for r in t),"ticket_admit_max_age":max(int(r["ticket_admit_max_age"]) for r in t),"identity_census":ids,"timing_scope":"first 480 consecutive MinecraftServer.tick frames; observer and RCON exposure included; no matched A/B claim"}


def pursuit_gate(metrics, minimum_upper_near10, minimum_upper_near6, minimum_near10_fraction=None):
    """Explicit behavioral acceptance, separate from fixture integrity and performance."""
    check(type(minimum_upper_near10) is int and 1<=minimum_upper_near10<=64,
          "Upper near10 actor minimum must be 1..64")
    check(type(minimum_upper_near6) is int and 1<=minimum_upper_near6<=64,
          "Upper near6 actor minimum must be 1..64")
    check(minimum_near10_fraction is None or 0<minimum_near10_fraction<=1,
          "Optional near10 fraction must be greater than zero and at most one")
    observed={"upper_near10_actors":metrics["actors_reached_upper_ground_near10"],
              "upper_near6_actors":metrics["actors_reached_upper_ground_near6"],
              "near10_fraction":metrics["near10_fraction"]}
    required={"upper_near10_actors":minimum_upper_near10,
              "upper_near6_actors":minimum_upper_near6,
              "near10_fraction":minimum_near10_fraction}
    evidence_qualified=metrics.get("fixture_qualified") is True and metrics.get("shutdown_qualified") is True
    passed=evidence_qualified and all(observed[k]>=v for k,v in required.items() if v is not None)
    return {"pursuit_gate_passed":passed,"evidence_qualified":evidence_qualified,
            "required":required,"observed":observed,
            "scope":"Configured W11 behavioral thresholds only; not full release acceptance."}


def run(*, fixture_source=None, fixture_stage=stage_fixture, observer_patches=patches,
        summarizer=summarize, fixture_lock=None, source_verifier=None):
    # Reuse cloud helper guard before any source or world mutation.
    check(os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted" and sys.platform=="linux" and Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve()==ROOT.resolve(), "Cloud-only execution")
    check(not EVIDENCE.exists(), "Existing evidence directory")
    exact_source = source_verifier() if source_verifier is not None else None
    paths, sites = observer_patches()
    source=cloud.active_source_receipt(); source["commit"]=cloud.git_sha()
    EVIDENCE.mkdir(parents=True)
    fixture_dir=EVIDENCE/"fixture"; fixture_dir.mkdir()
    fixture=fixture_stage((ASSETS/"fixture.py").read_text(encoding="utf8") if fixture_source is None else fixture_source)
    fixture_path=fixture_dir/"fixture.py"; fixture_path.write_text(fixture,encoding="utf8")
    shutil.copy2(ROOT/"tools/cloud64/rcon_client.py",fixture_dir/"rcon_client.py")
    for path, data in paths.items(): path.write_text(data,encoding="utf8")
    receipt={"unmodified_source":source,"staged_source":cloud.active_source_receipt(),"asset_locks":LOCKS,"actual_fixture_sha256":cloud.sha(fixture_path.read_bytes()),"staged_files":{p.relative_to(ROOT).as_posix():cloud.sha(p.read_bytes()) for p in paths},**sites,"carpet_sha256":cloud.CARPET_SHA256}
    if fixture_lock is not None: receipt["original_fixture"] = fixture_lock
    if exact_source is not None: receipt["checked_out_source"] = exact_source
    (EVIDENCE/"source-lock.json").write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf8")
    runtime,password=cloud.setup_ephemeral_server()
    env=dict(os.environ,CROSSED64_RCON_HOST="127.0.0.1",CROSSED64_RCON_PORT="25673",CROSSED64_RCON_PASSWORD=password,CROSSED64_EVIDENCE_DIR=str(fixture_dir),CROSSED64_RUNTIME=str(runtime))
    proc=None
    with (EVIDENCE/"server-console.log").open("w",encoding="utf8") as log:
        try:
            proc=subprocess.Popen([str(ROOT/"gradlew"),"runServer","--no-daemon","--max-workers=2","--console=plain"],cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
            cloud.wait_for_rcon(proc,env)
            with (EVIDENCE/"fixture-console.log").open("w",encoding="utf8") as out:
                result=subprocess.run([sys.executable,"-u",str(fixture_path)],cwd=fixture_dir,env=env,stdout=out,stderr=subprocess.STDOUT,timeout=600)
            check(result.returncode==0,"W11 physical fixture failed; inspect fixture-console.log")
            check("W11_OBSERVER_ARTIFACTS_COMPLETE" in (EVIDENCE/"fixture-console.log").read_text(encoding="utf8"),"Missing fixture close witness")
            metrics=summarizer(runtime,fixture_dir)
            measured_profile=runtime/"w11-measured.jfr"
            check(measured_profile.is_file() and measured_profile.stat().st_size > 0, "Missing in-JVM measurement recording")
            shutil.copy2(measured_profile,EVIDENCE/"server.jfr")
            jfr=subprocess.run(["jfr","summary",str(EVIDENCE/"server.jfr")],capture_output=True,text=True,check=True)
            (EVIDENCE/"jfr-summary.txt").write_text(jfr.stdout,encoding="utf8")
            cpu=subprocess.run(["jfr","print","--json","--events","jdk.CPULoad",str(EVIDENCE/"server.jfr")],capture_output=True,text=True,check=True)
            (EVIDENCE/"jfr-cpu-load.json").write_text(cpu.stdout,encoding="utf8")
            with (runtime/"w11-ticks.csv").open(encoding="utf8",newline="") as f: window=list(csv.DictReader(f))[:TICKS]
            metrics.update(cpu_metrics(json.loads(cpu.stdout),int(window[0]["epoch_ms"])-round(int(window[0]["work_ns"])/1e6),int(window[-1]["epoch_ms"])))
            metrics["jfr_sha256"]=cloud.sha((EVIDENCE/"server.jfr").read_bytes())
            metrics["cpu_scope"]="JFR sampled JVM and machine CPU load fractions within exact tick window; raw execution samples retained; no matched CPU gain claim"
            metrics["raw_sha256"]={n:cloud.sha((runtime/n).read_bytes()) for n in NAMES}
            metrics["source_lock"]=receipt
            metrics["shutdown_qualified"]=False
            (EVIDENCE/"w11-measured-verdict.json").write_text(json.dumps(metrics,indent=2)+"\n",encoding="utf8")
            identity = None
            try:
                identity = server_jvm_identity(runtime)
                (EVIDENCE/"shutdown-jvm-identity.json").write_text(json.dumps({"pid":identity[0],"starttime":identity[1]})+"\n",encoding="utf8")
            except (OSError, RuntimeError, ValueError, IndexError) as exc:
                (EVIDENCE/"shutdown-jvm-identity.json").write_text(json.dumps({"unavailable":str(exc)})+"\n",encoding="utf8")
            try:
                stop_server(proc,EVIDENCE)
            except (subprocess.TimeoutExpired, OSError, RuntimeError):
                capture_shutdown_threads(runtime, EVIDENCE, identity)
                raise
            metrics["shutdown_qualified"]=True
            (EVIDENCE/"w11-verdict.json").write_text(json.dumps(metrics,indent=2)+"\n",encoding="utf8")
            check(metrics["fixture_qualified"], "Physical fixture unqualified; measured raw evidence retained")
            print("W11_CLOUD_QUALIFIED",json.dumps({k:v for k,v in metrics.items() if k not in ("per_actor","per_tick","identity_census","source_lock")}),flush=True)
            if "actors_reached_upper_ground_near10" in metrics:
                print("W11_PURSUIT_OBSERVED",json.dumps({
                    "upper_actors":metrics["actors_reached_upper_ground"],
                    "upper_near10_actors":metrics["actors_reached_upper_ground_near10"],
                    "upper_near6_actors":metrics["actors_reached_upper_ground_near6"],
                    "near10_fraction":metrics["near10_fraction"],
                    "pursuit_success_claim":False}),flush=True)
            return metrics
        finally:
            if proc and proc.poll() is None:
                os.killpg(proc.pid,signal.SIGTERM)
                try: proc.wait(timeout=25)
                except subprocess.TimeoutExpired: os.killpg(proc.pid,signal.SIGKILL); proc.wait()
            for n in (*NAMES,JVM_PID_RECEIPT):
                if (runtime/n).is_file(): shutil.copy2(runtime/n,EVIDENCE/n)
            for profile in ("w11-measured.jfr", "server.jfr"):
                if (runtime/profile).is_file() and (runtime/profile).stat().st_size > 0 and not (EVIDENCE/"server.jfr").exists():
                    shutil.copy2(runtime/profile,EVIDENCE/"server.jfr")


if __name__=="__main__":
    p=argparse.ArgumentParser()
    modes=p.add_mutually_exclusive_group()
    modes.add_argument("--verify-only",action="store_true")
    modes.add_argument("--analyze-only",type=Path,help="Read downloaded cloud artifact directory without launching Minecraft")
    p.add_argument("--require-upper-near10-actors",type=int)
    p.add_argument("--require-upper-near6-actors",type=int)
    p.add_argument("--require-near10-fraction",type=float)
    a=p.parse_args()
    strict=any(v is not None for v in (a.require_upper_near10_actors,a.require_upper_near6_actors,a.require_near10_fraction))
    if strict and (a.verify_only or a.require_upper_near10_actors is None or a.require_upper_near6_actors is None):
        p.error("Pursuit acceptance requires both distinct upper-actor thresholds and a measured run")
    if strict and (not 1<=a.require_upper_near10_actors<=64 or not 1<=a.require_upper_near6_actors<=64
                   or a.require_near10_fraction is not None and not 0<a.require_near10_fraction<=1):
        p.error("Actor thresholds must be 1..64; optional fraction must be in (0,1]")
    if a.verify_only:
        _,sites=patches(); print("W11_ASSETS_AND_SITES_OK",json.dumps(sites),cloud.git_sha())
    elif a.analyze_only:
        root=a.analyze_only.resolve()
        verdict=json.loads((root/"w11-verdict.json").read_text(encoding="utf8"))
        check(all(cloud.sha((root/n).read_bytes())==verdict["raw_sha256"][n] for n in NAMES),"Downloaded raw evidence hash mismatch")
        result=summarize(root,root/"fixture")
        if strict:
            measured=json.loads((root/"w11-measured-verdict.json").read_text(encoding="utf8"))
            check(measured.get("shutdown_qualified") is False and verdict==dict(measured,shutdown_qualified=True),
                  "Final verdict differs from measured receipt")
            check(cloud.sha((root/"server.jfr").read_bytes())==verdict["jfr_sha256"],"Downloaded JFR hash mismatch")
            result["shutdown_qualified"]=verdict["shutdown_qualified"]
        print(json.dumps(result,indent=2))
    else:
        result=run()
    if strict:
        acceptance=pursuit_gate(result,a.require_upper_near10_actors,a.require_upper_near6_actors,a.require_near10_fraction)
        if not a.analyze_only:
            (EVIDENCE/"w11-pursuit-acceptance.json").write_text(json.dumps(acceptance,indent=2)+"\n",encoding="utf8")
        print("W11_PURSUIT_GATE",json.dumps(acceptance),flush=True)
        check(acceptance["pursuit_gate_passed"],"W11 pursuit thresholds not met; physical evidence retained")
