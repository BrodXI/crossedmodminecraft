"""Synthetic contract checks; these are not physical Minecraft results."""
import csv
import json
import math
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch
import subprocess
import uuid

import run_flat64 as w11


def write_csv(path, fields, rows):
    with path.open("w", encoding="utf8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


def make_evidence(root, runner_z=7.0):
    fixture = root / "fixture"
    fixture.mkdir()
    ticks, actors, identities = [], [], []
    initial = [f"[I; 0, 0, 0, {i+1}]" for i in range(64)]
    for i in range(64):
        identities.append(dict(slot=i, uuid=str(uuid.UUID(int=i+1)), initial_x=.5+i%8*1.1,
            initial_y=77, initial_z=-4.5+i//8*1.1, requests=1, admitted=1, denied=0))
    for frame in range(480):
        # 64.5 east then 47 west, grounded throughout. Two deliberately near actors.
        x=30.5+64.5*frame/239 if frame<=239 else 95-47*(frame-239)/240
        tick=1000+frame
        ticks.append(dict(tick=tick, work_ns=10_000_000, elapsed_ns=(frame+1)*50_000_000,
            epoch_ms=10000+frame*50, heap_used=123456, server_thread_alloc_bytes=2048,
            gc_count=frame//100, gc_ms=frame//100*5, player_x=x, player_y=77, player_z=runner_z,
            player_ground="true", survival="true", runner_reversals=int(frame>=240),
            named_count=64, bad_identity=0, planner_admits=4, probe_units=32,
            ticket_max_age=2, ticket_admit_max_age=3))
        for i in range(64):
            p=(x+(3 if i==0 else 8 if i==1 else -15),77,runner_z)
            actors.append(dict(tick=tick,slot=i,x=p[0],y=p[1],z=p[2],ground="true",dist=math.dist(p,(x,77,runner_z))))
    for name, rows in zip(w11.NAMES, (ticks,actors,identities)):
        write_csv(root/name, list(rows[0]), rows)
    (root/w11.NAMES[-1]).write_text("480,"+",".join(str((root/n).stat().st_size) for n in w11.NAMES[:-1])+"\n",encoding="utf8")
    (fixture/"summary-unprofiled-post.json").write_text(json.dumps([
        {"case":"flat_fixed_sixty_four_named_ONE_player_pursuit","server_ticks":480,
         "w7_long_player_path_length":111,"w7_long_player_reversals":1,"w7_long_uuid_masks_passed":10},
        {"case":"all_64_final_check","all64_present":True,"all64_safe_y":True},
        {"case":"w11_original_uuid_witness","initial":initial,"final":initial}]),encoding="utf8")
    return fixture


class Flat64ContractTests(unittest.TestCase):
    def test_exact_assets_and_all_goal_sites(self):
        # The original seven admission sites remain mandatory. The completed
        # staircase proof adds exactly one FRONT_WALL admission; its optional
        # coordinate search is paid in the existing atomic probeCost.
        import re
        source=w11.GOAL.read_text(encoding="utf8")
        paths, sites=w11.patches()
        staged=paths[w11.GOAL]
        expected=["V3","CLIMB","WATER","FRONT_WALL","TERRAIN","TERRAIN_BREAK","PARKOUR"]
        if "private boolean tryCompletedStairApproach(" in source:
            expected.insert(6,"FRONT_WALL")
            self.assertEqual(source.count("+ (completedStairCandidate != null ? 1 : 0)"),1)
        plan=r"tryAcquirePlannerSlot\(world,\s*PlannerSite\.([A-Z0-9_]+)\)"
        probe=r"acquireProbe\(world,\s*now,\s*([A-Za-z0-9_]+|\d+),\s*(?:invalidated|false)\)"
        self.assertEqual(re.findall(plan,source),expected)
        self.assertEqual(re.findall(probe,source),["probeCost","1","1"])
        self.assertEqual(sites,{"planner_callsites":len(expected),"probe_callsites":3})
        self.assertEqual(staged.count("W11PerfTelemetry.plan(this.mob,"),len(expected))
        self.assertEqual(staged.count("W11PerfTelemetry.probe(this.mob,"),3)
        for name in expected:
            self.assertIn("tryAcquirePlannerSlot(world, PlannerSite."+name+"))",staged)
        self.assertIn("W11PerfTelemetry.probe(this.mob, probeCost, acquireProbe(world, now, probeCost, invalidated))",staged)

    def test_closed_ack_and_all_actor_metric_denominator(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); fixture=make_evidence(root)
            result=w11.summarize(root,fixture)
            self.assertEqual(result["actor_tick_denominator"],30720)
            self.assertEqual(result["near6_pairs"],480)
            self.assertEqual(result["near10_pairs"],960)
            self.assertEqual(result["tps"],20)
            self.assertEqual(result["median_mspt"],10)
            self.assertFalse(result["pursuit_success_claim"])
            self.assertEqual(result["per_actor"][0]["near6_ticks"],480)
            self.assertEqual(result["per_actor"][1]["near6_ticks"],0)
            (root/w11.NAMES[-1]).unlink()
            with self.assertRaisesRegex(RuntimeError,"Missing atomic"):
                w11.closed(root)

    def test_lateral_contact_remains_inside_historical_floor(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); fixture=make_evidence(root,runner_z=7.0)
            self.assertTrue(w11.summarize(root,fixture)["fixture_qualified"])
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); fixture=make_evidence(root,runner_z=42.1)
            with self.assertRaisesRegex(RuntimeError,"Runner left flat floor"):
                w11.summarize(root,fixture)

    def test_changed_csv_is_not_accepted_after_close(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); make_evidence(root)
            with (root/w11.NAMES[0]).open("a",encoding="utf8") as f: f.write("bad\n")
            with self.assertRaisesRegex(RuntimeError,"sizes differ"):
                w11.closed(root)

    def test_profile_snapshot_precedes_ack_and_preserves_observer(self):
        source=(w11.ASSETS/"W11PerfTelemetry.java").read_text(encoding="utf8")
        staged=w11.stage_telemetry(source)
        self.assertEqual(staged.count("recordings.get(0).dump(measuredProfile)"),1)
        self.assertLess(staged.index("recordings.get(0).dump(measuredProfile)"),
                        staged.index("Files.move(pending, ack,"))
        self.assertIn("recordings.size() != 1 || Files.exists(measuredProfile)",staged)
        self.assertEqual(source[:source.index("public static void dump()")],
                         staged[:staged.index("public static void dump()")])
        with self.assertRaisesRegex(RuntimeError,"Unexpected instrumentation anchor"):
            w11.stage_telemetry(staged.replace('Path pending = Path.of("w11-closed.ack.tmp");',''))

    def test_measured_profile_only_not_exit_recording(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); evidence=root/"evidence"; evidence.mkdir()
            (root/"server.jfr").write_bytes(b"exit recording")
            with self.assertRaisesRegex(RuntimeError,"Missing in-JVM"):
                w11.retain_measured_profile(root,evidence)
            (root/"w11-measured.jfr").write_bytes(b"measured recording")
            w11.retain_measured_profile(root,evidence)
            self.assertEqual((evidence/"server.jfr").read_bytes(),b"measured recording")

    def test_shutdown_timeout_remains_failure_and_requests_dump(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); proc=Mock()
            proc.wait.side_effect=subprocess.TimeoutExpired("server",90)
            with patch.object(w11,"teardown_dump") as dump:
                with self.assertRaises(subprocess.TimeoutExpired):
                    w11.require_clean_shutdown(proc,root)
                dump.assert_called_once_with(proc,root)
            self.assertEqual(json.loads((root/"shutdown-status.json").read_text()),
                             {"clean_shutdown":False,"reason":"timeout"})
            proc.wait.side_effect=None
            proc.wait.return_value=1
            with self.assertRaisesRegex(RuntimeError,"did not stop cleanly"):
                w11.require_clean_shutdown(proc,root)
            self.assertFalse(json.loads((root/"shutdown-status.json").read_text())["clean_shutdown"])
            proc.wait.return_value=0
            w11.require_clean_shutdown(proc,root)
            self.assertTrue(json.loads((root/"shutdown-status.json").read_text())["clean_shutdown"])

    def test_teardown_targets_only_unique_marked_private_jvm(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); groups={10:10,11:10,12:12,13:10}
            for pid,args in ((10,b"gradle"),(11,b"java\0"+w11.SERVER_MARKER),
                             (12,b"java\0"+w11.SERVER_MARKER),(13,b"java\0unmarked")):
                p=root/str(pid); p.mkdir(); (p/"cmdline").write_bytes(args+b"\0")
            self.assertEqual(w11.server_jvm_pid(10,root,groups.__getitem__),11)
            (root/"13"/"cmdline").write_bytes(w11.SERVER_MARKER+b"\0")
            with self.assertRaisesRegex(RuntimeError,"Expected one marked"):
                w11.server_jvm_pid(10,root,groups.__getitem__)

    def test_cpu_window_excludes_other_samples(self):
        def sample(time, user):
            return {"type":"jdk.CPULoad","values":{"startTime":time,"jvmUser":user,"jvmSystem":.1,"machineTotal":.8}}
        raw={"recording":{"events":[sample("2026-11-10T00:00:00Z",.9),sample("2026-11-10T00:00:01Z",.2),sample("2026-11-10T00:00:02Z",.4)]}}
        result=w11.cpu_metrics(raw,1794268801000,1794268802000)
        self.assertEqual(result["cpu_sample_count"],2)
        self.assertAlmostEqual(result["mean_jvm_cpu_load_fraction"],.4)
        with self.assertRaisesRegex(RuntimeError,"No JFR CPU"):
            w11.cpu_metrics(raw,0,1)


if __name__=="__main__":
    unittest.main()
