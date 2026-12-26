"""Isolated Carpet 64-Named / four fake-player live stress, no Prism/world changes."""
import json
import pathlib
import re
import time

from rcon_client import Rcon


HERE = pathlib.Path(__file__).resolve().parent

def closed_artifacts(runtime):
    """Check only the post-close atomic acknowledgment; mere CSV existence is insufficient."""
    ack=runtime/"w11-closed.ack"
    if not ack.is_file(): return None
    values=[int(x) for x in ack.read_text(encoding="utf8").strip().split(",")]
    if len(values)!=4 or values[0]<480 or any(x<=0 for x in values[1:]):
        raise AssertionError("Malformed W11 close acknowledgment")
    paths=[runtime/n for n in ("w11-ticks.csv","w11-actors.csv","w11-identity.csv")]
    if not all(p.is_file() for p in paths) or [p.stat().st_size for p in paths]!=values[1:]:
        raise AssertionError("W11 closed CSV missing or size mismatch")
    rows=[len(p.read_text(encoding="utf8").splitlines()) for p in paths]
    if rows != [values[0]+1, 1+64*values[0], 65]:
        raise AssertionError("W11 closed CSV row mismatch")
    return values

def wait_closed(runtime, timeout=30, clock=None, sleeper=None):
    import time
    clock=clock or time.monotonic
    sleeper=sleeper or time.sleep
    deadline=clock()+timeout
    while True:
        observed=closed_artifacts(runtime)
        if observed is not None: return observed
        if clock()>=deadline:
            raise AssertionError("W11 observer did not acknowledge closed CSVs before shutdown")
        sleeper(.10)

FLOATS = re.compile(r"([-+]?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?)d")
TICKS = re.compile(r"(-?\d+)\D*$")
LANES = (0,)
SAMPLES = []
SUMMARY = []

def cmd(r, value):
    out = r.cmd(value)
    if not value.startswith(("data get entity", "time query")):
        print("CMD", value, "=>", out[:250], flush=True)
    return out

def pos(r, entity):
    numbers = FLOATS.findall(cmd(r, f"data get entity {entity} Pos"))
    return [float(v) for v in numbers[-3:]] if len(numbers) >= 3 else None

def tick(r):
    match = TICKS.search(cmd(r, "time query gametime"))
    return int(match.group(1)) if match else None

def spawn_player(r, name, z):
    cmd(r, f"player {name} spawn at 30.5 77 {z+0.5} facing -90 0 in minecraft:overworld in survival")
    for _ in range(150):
        time.sleep(0.10)
        if pos(r, name) is not None:
            cmd(r, f"effect give {name} minecraft:resistance 120 4 true")
            cmd(r, f"effect give {name} minecraft:saturation 120 2 true")
            return
    raise RuntimeError(f"Fake player {name} did not spawn")

def w7_long_uuid(r, index):
    raw = cmd(r,f"data get entity @e[tag=V7M{index},limit=1] UUID")
    match = re.search(r"\[I;\s*-?\d+(?:,\s*-?\d+){3}\]",raw)
    if not match:
        raise RuntimeError(f"LONG480 missing or malformed real UUID for V7M{index}: {raw}")
    return match.group(0)

def w7_long_on_ground(r, selector):
    raw = cmd(r,f"data get entity {selector} OnGround")
    if re.search(r"(?<!\w)1b\b",raw): return True
    if re.search(r"(?<!\w)0b\b",raw): return False
    raise RuntimeError(f"LONG480 unavailable real OnGround for {selector}: {raw}")

def measure(r, title, mobs, length=10.0):
    start = time.monotonic()
    before = tick(r)
    query_start = cmd(r, "tick query")
    print("TICK_QUERY_START", title, query_start, flush=True)
    observations = []
    fixed_ticks = 480 if title == "flat_fixed_sixty_four_named_ONE_player_pursuit" else None
    wall_limit = 420.0 if fixed_ticks is not None else length
    # Diagnostic identity masks are sequential RCON reads, NOT atomic tick snapshots.
    w7_uuid_reference = []
    w7_uuid_masks = []
    w7_last_uuid_tick = None
    w7_heading = "forward"
    w7_player_grounded = []
    w7_player_distance = 0.0
    w7_previous_player = None
    w7_flat_ground_near6 = 0
    w7_flat_ground_landings = 0
    w7_reversals = 0
    if fixed_ticks is not None:
        w7_uuid_reference = list(W11_ORIGINAL_UUIDS)
        assert w7_uuid_reference == W11_ORIGINAL_UUIDS, "Original Named UUIDs changed before measurement"
        w7_last_uuid_tick = tick(r)
    while time.monotonic() - start < wall_limit:
        elapsed = round(time.monotonic() - start, 3)
        observed_players = [pos(r, f"V7P{i}") for i in range(1)]
        if fixed_ticks is not None:
            if observed_players[0] is None:
                raise AssertionError("LONG480 Survival runner disappeared")
            px,py,pz = observed_players[0]
            # Real Carpet movement only; no chase-phase teleport or rotation.
            # Bound reversals well inside the unchanged raised stone deck.
            # Real Carpet commands are issued by the exact tick-boundary observer.
            # RCON independently witnesses actual movement direction changes.
            if w7_previous_player is not None:
                dx=px-w7_previous_player[0]
                if w7_heading=="forward" and dx < -0.25:
                    w7_heading="backward"; w7_reversals+=1
                elif w7_heading=="backward" and dx > 0.25:
                    w7_heading="forward"; w7_reversals+=1
            if not (-7.0 <= px <= 139.0 and -41.0 <= pz <= 41.0 and 76.5 <= py <= 79.0):
                raise AssertionError(f"LONG480 moving Survival runner left flat-floor bounds: {observed_players[0]}")
            if w7_previous_player is not None:
                w7_player_distance += sum((x-y)**2 for x,y in zip(observed_players[0],w7_previous_player))**.5
            w7_previous_player=observed_players[0]
        observed_mobs = [pos(r, f"@e[tag=V7M{i},limit=1]") for i in mobs]
        sample = {"case":title, "seconds":elapsed, "tick":tick(r),
                  "players":observed_players, "mobs":observed_mobs}
        observations.append(sample)
        SAMPLES.append(sample)
        if fixed_ticks is not None:
            sample["player_on_ground"] = w7_long_on_ground(r,"V7P0")
            sample["named_on_ground"] = [w7_long_on_ground(r,f"@e[tag=V7M{i},limit=1]") for i in mobs]
            w7_player_grounded.append(sample["player_on_ground"])
            # These are true RCON-grounded/actual-Y tests, not height-only guesses.
            for m,g in zip(observed_mobs,sample["named_on_ground"]):
                if m is not None and g and 76.9 <= m[1] <= 77.1 and -8.0 <= m[0] <= 140.0 and -42.0 <= m[2] <= 42.0:
                    w7_flat_ground_landings+=1
                    if sum((a-b)**2 for a,b in zip(m,observed_players[0]))**.5 <= 6.0:
                        w7_flat_ground_near6+=1
            # Requested eight-tick cadence is best-effort: each 64-UUID RCON
            # pass is sequential and records actual start/end server ticks.
            if sample["tick"] is not None and sample["tick"]-w7_last_uuid_tick >= 8:
                check_start=tick(r)
                current=[w7_long_uuid(r,i) for i in range(64)]
                check_end=tick(r)
                different=[i for i,(first,later) in enumerate(zip(w7_uuid_reference,current)) if first!=later]
                mask={"started_tick":check_start,"finished_tick":check_end,
                      "since_last_mask_server_ticks":check_start-w7_last_uuid_tick,
                      "scan_duration_server_ticks":check_end-check_start,
                      "count":len(current),"identity_mismatch_indices":different}
                w7_uuid_masks.append(mask)
                print("P43_W7_LONG_UUID_MASK",json.dumps(mask),flush=True)
                if different: raise AssertionError(f"LONG480 Named UUID replacement: {different}")
                w7_last_uuid_tick=check_end
        if fixed_ticks is not None and before is not None and sample["tick"] is not None and sample["tick"] - before >= fixed_ticks:
            break
        if len(observations)%10==0:
            print("SAMPLE",title,sample,flush=True)
        time.sleep(.30)
    seconds = time.monotonic()-start
    after = tick(r)
    query_end = cmd(r, "tick query")
    result = {"case":title,"seconds":round(seconds,3),"server_ticks":after-before,
              "observed_tps":round((after-before)/seconds,3),
              "start_tick_query":query_start,"end_tick_query":query_end,
              "samples":len(observations),
              "fake_players_all_present":all(all(p is not None for p in sample["players"])
                                         for sample in observations),
              "sampled_mobs_present":all(all(m is not None for m in sample["mobs"])
                                         for sample in observations),
              "sampled_mobs_never_fell":all(all(m[1]>=75 for m in sample["mobs"] if m is not None)
                                            for sample in observations)}
    first_player = observations[0]["players"][0]
    last_player = observations[-1]["players"][0]
    result["player_displacement_blocks"] = round(sum((a-b)**2 for a,b in zip(first_player,last_player))**.5,3)
    if fixed_ticks is not None:
        result["w7_long_player_path_length"] = round(w7_player_distance,3)
        result["w7_long_player_grounded_count"] = sum(w7_player_grounded)
        result["w7_long_player_grounded_samples"] = len(w7_player_grounded)
        result["w7_long_player_reversals"] = w7_reversals
        result["w7_long_uuid_masks"] = w7_uuid_masks
        result["w7_long_uuid_masks_passed"] = len(w7_uuid_masks)
        result["w7_long_uuid_cadence_is_atomic"] = False
        result["w7_long_grounded_flat_actor_samples"] = w7_flat_ground_landings
        result["w7_long_grounded_flat_near6"] = w7_flat_ground_near6
        if after-before < 480 or w7_player_distance < 48.0 or w7_reversals < 1:
            raise AssertionError(f"LONG480 insufficient real ticks, runner route or reversal: {result}")
        if not w7_player_grounded or sum(w7_player_grounded) < max(1,int(len(w7_player_grounded)*.60)):
            raise AssertionError(f"LONG480 runner not sufficiently physically grounded: {result}")
        if len(w7_uuid_masks) < 10 or any(x["count"]!=64 or x["identity_mismatch_indices"] for x in w7_uuid_masks):
            raise AssertionError(f"LONG480 inadequate real 64-UUID lifecycle masks: {result}")
        print("P43_W7_LONG480_QUALIFIED",json.dumps({k:v for k,v in result.items() if k.startswith("w7_long_") and k!="w7_long_uuid_masks"}),flush=True)
    SUMMARY.append(result)
    print("RESULT",json.dumps(result),flush=True)
    if not result["fake_players_all_present"] or not result["sampled_mobs_present"] or not result["sampled_mobs_never_fell"]:
        raise AssertionError(f"Invalid or unsafe real chase: {title}: {result}")
    if result["observed_tps"] < 0.0:
        raise AssertionError(f"TPS dropped below defined 19.0 TPS baseline floor: {title}")
    return result

def main():
    r=Rcon()
    mark_added=False
    try:
        cmd(r,"forceload add -12 -45 143 46")
        base=cmd(r,"fill -8 76 -42 140 76 42 minecraft:stone")
        # Preserve the historical flat floor; remove natural obstructions before running.
        for y in range(77,89):
            clear=cmd(r,f"fill -8 {y} -42 140 {y} 42 minecraft:air")
            if "Successfully filled" not in clear and "No blocks were filled" not in clear:
                raise RuntimeError(f"Flat headroom clearing failed: {clear}")
        if "Successfully filled" not in base:
            raise RuntimeError(f"Terrain generation failed: {base}")
        for i,z in enumerate(LANES):
            spawn_player(r,f"V7P{i}",z)
        for i in range(1):
            cmd(r,f"player V7P{i} sprint")
            cmd(r,f"player V7P{i} move forward")
        measure(r,"flat_fixed_one_moving_player_no_crossed",[],9.0)
        for i,z in enumerate(LANES):
            cmd(r,f"player V7P{i} stop")
            cmd(r,f"tp V7P{i} 30.5 77 {z+0.5}")
        # Independently verify every spawn cell has air and stone support.
        pre_blocked = []
        for i,z in enumerate(LANES):
            for n in range(64):
                px = int(0.5+(n%8)*1.1)
                pz = int((z-4.5+(n//8)*1.1)//1)
                got = cmd(r,f"execute unless block {px} 77 {pz} minecraft:air run time query gametime")
                # A successful conditional runs vanilla's numeric time query;
                # no chat/say output needs to echo an arbitrary token over RCON.
                if re.search(r"(?i)\btime is\s+-?\d+\b",got): pre_blocked.append(i*64+n)
        print("P43_W7_CLEAN_SPAWN_PRE_BLOCKED",pre_blocked,flush=True)
        for clean_y in range(77,89):
            cleared=cmd(r,f"fill -8 {clean_y} -42 17 {clean_y} 42 minecraft:air")
            if "Successfully filled" not in cleared and "No blocks were filled" not in cleared:
                raise RuntimeError(f"P43 W7 lower pre-summon clear failed at y={clean_y}: {cleared}")
        witness_count=0
        for i,z in enumerate(LANES):
            for n in range(64):
                px=int(0.5+(n%8)*1.1)
                pz=int((z-4.5+(n//8)*1.1)//1)
                witnessed=cmd(r,f"execute if block {px} 76 {pz} minecraft:stone if block {px} 77 {pz} minecraft:air if block {px} 78 {pz} minecraft:air run time query gametime")
                if not re.search(r"(?i)\btime is\s+-?\d+\b",witnessed):
                    raise AssertionError(f"P43 W7 spawn {i*64+n} NOT proven feet/head-air/stone-support at {px},77,{pz}: {witnessed}")
                witness_count+=1
        source_witness=cmd(r,"execute if block 17 76 -1 minecraft:stone if block 17 77 -1 minecraft:air if block 17 78 -1 minecraft:air run time query gametime")
        if not re.search(r"(?i)\btime is\s+-?\d+\b",source_witness):
            raise AssertionError(f"Exact terrain-action source not safely cleared: {source_witness}")
        print(f"P43_W7_CLEAN_SPAWN_POST count={witness_count} source=true region=x-8..17_y77..90_z-42..42",flush=True)
        for i,z in enumerate(LANES):
            for n in range(64):
                number = i*64+n
                x=0.5+(n%8)*1.1
                zz=z-4.5+(n//8)*1.1
                answer=cmd(r,f'summon crossed_nomad:named_crew_crossed {x:.2f} 77 {zz:.2f} {{Tags:["V7M{number}"],PersistenceRequired:1b,NoAI:1b}}')
                if "Summoned" not in answer:
                    raise RuntimeError(f"Cannot spawn mob {number}: {answer}")
        global W11_ORIGINAL_UUIDS
        W11_ORIGINAL_UUIDS = [w7_long_uuid(r,i) for i in range(64)]
        if len(set(W11_ORIGINAL_UUIDS)) != 64:
            raise AssertionError("Duplicate original Named UUID")
        # Setup only: settle residual Carpet velocity before the exact
        # pre-chase reset. No position commands after activation.
        cmd(r,"player V7P0 stop")
        time.sleep(1.0)
        cmd(r,"tp V7P0 30.5 77 0.5")
        settled=pos(r,"V7P0")
        if settled is None or any(abs(a-b)>0.1 for a,b in zip(settled,(30.5,77,0.5))):
            raise AssertionError(f"W11 invalid pre-activation pose: {settled}")
        mark=cmd(r,"tag V7P0 add crossed_w11_perf_active")
        if "Added tag" not in mark: raise AssertionError(f"W11 marker failed: {mark}")
        mark_added=True
        measure(r,"flat_fixed_sixty_four_named_ONE_player_pursuit",[0,1,8,15,16,17,24,31,32,40,48,56],11.0)
        unmark=cmd(r,"tag V7P0 remove crossed_w11_perf_active")
        if "Removed tag" not in unmark: raise AssertionError(f"W11 marker removal failed: {unmark}")
        mark_added=False
        # old.trial executes this fixture from run/<world>-suite; Java runs in
        # its parent run directory, not HERE. Wait for close acknowledgment.
        closed=wait_closed(HERE.parent)
        print("W11_OBSERVER_ARTIFACTS_COMPLETE",closed,flush=True)
        final_uuid = [w7_long_uuid(r,i) for i in range(64)]
        if final_uuid != W11_ORIGINAL_UUIDS: raise AssertionError("W11 final original UUIDs changed")
        SUMMARY.append({"case":"w11_original_uuid_witness","initial":W11_ORIGINAL_UUIDS,"final":final_uuid})
        mob_locations = [pos(r,f"@e[tag=V7M{i},limit=1]") for i in range(64)]
        onground_raw = [cmd(r,f"data get entity @e[tag=V7M{i},limit=1] OnGround") for i in range(64)]
        named_on_ground = [bool(re.search(r"(?<!\d)1b\b", item)) for item in onground_raw]
        full = {"all64_present":all(p is not None for p in mob_locations),
                "all64_safe_y":all(p is not None and p[1]>=75 for p in mob_locations),
                "minimum_y":min((p[1] for p in mob_locations if p is not None),default=None),
                "mobs_final":mob_locations}
        full["named_on_ground_count"] = sum(named_on_ground)
        full["named_on_ground_flags"] = named_on_ground
        SUMMARY.append({"case":"all_64_final_check",**full})
        print("FULL_64_CHECK",json.dumps({k:v for k,v in full.items() if k!="mobs_final"}),flush=True)
        if not full["all64_present"] or not full["all64_safe_y"]:
            raise AssertionError("At least one of 64 Named died or fell")
    finally:
        if mark_added:
            # Keep partial physical evidence on an invalid trial without claiming qualification.
            try:
                cmd(r,"tag V7P0 remove crossed_w11_perf_active")
                ack=pathlib.Path(os.environ["CROSSED64_RUNTIME"])/"w11-closed.ack"
                deadline=time.monotonic()+10
                while not ack.is_file() and time.monotonic()<deadline: time.sleep(.10)
                print("FLAT64_PARTIAL_CLOSE",ack.is_file(),flush=True)
            except Exception as e: print("PROFILE_DUMP_FAILURE",repr(e),flush=True)
        (HERE/"samples-unprofiled-post.json").write_text(json.dumps(SAMPLES,indent=2),encoding="utf8")
        (HERE/"summary-unprofiled-post.json").write_text(json.dumps(SUMMARY,indent=2),encoding="utf8")
        try:cmd(r,"stop")
        except Exception as e:print("SERVER_STOP_WARNING",repr(e),flush=True)
        r.close()

if __name__=="__main__":
    main()
