"""Synthetic contract checks; these are not physical Minecraft results."""
import csv
import json
import math
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import uuid

import run_w11 as w11


def write_csv(path, fields, rows):
    with path.open("w", encoding="utf8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


def make_evidence(root, lower_near_actor=False):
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
            gc_count=frame//100, gc_ms=frame//100*5, player_x=x, player_y=84, player_z=.5,
            player_ground="true", survival="true", runner_reversals=int(frame>=240),
            named_count=64, bad_identity=0, planner_admits=4, probe_units=32,
            ticket_max_age=2, ticket_admit_max_age=3))
        for i in range(64):
            p=(x+(3 if i==0 else 8 if i==1 else -15),84,.5)
            if lower_near_actor and i==1: p=(x+1,77,.5)
            actors.append(dict(tick=tick,slot=i,x=p[0],y=p[1],z=p[2],ground="true",dist=math.dist(p,(x,84,.5))))
    for name, rows in zip(w11.NAMES, (ticks,actors,identities)):
        write_csv(root/name, list(rows[0]), rows)
    (root/w11.NAMES[-1]).write_text("480,"+",".join(str((root/n).stat().st_size) for n in w11.NAMES[:-1])+"\n",encoding="utf8")
    (fixture/"summary-unprofiled-post.json").write_text(json.dumps([
        {"case":"cliffclear_fixed_sixty_four_named_ONE_player_pursuit","server_ticks":480,
         "w7_long_player_path_length":111,"w7_long_player_reversals":1,"w7_long_uuid_masks_passed":10},
        {"case":"all_64_final_check","all64_present":True,"all64_safe_y":True},
        {"case":"w11_original_uuid_witness","initial":initial,"final":initial}]),encoding="utf8")
    return fixture


class W11ContractTests(unittest.TestCase):
    def test_post_measurement_shutdown_drains_actual_ticks_after_runner_disconnect(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d)
            (root/"w11-measured-verdict.json").write_text("{}")
            calls=[]; ticks=iter((100,101,150,201)); players=iter((1,0,0,0))
            class FakeRcon:
                def cmd(self, value):
                    calls.append(value)
                    if value == "list": return f"There are {next(players)} of a max of 20 players online:"
                    if value == "time query gametime": return f"The time is {next(ticks)}"
                    return "OK"
            now=[0]
            w11.drain_shutdown_tickets(FakeRcon(),root,clock=lambda:now[0],sleep=lambda n:now.__setitem__(0,now[0]+n))
            receipt=json.loads((root/"shutdown-drain.json").read_text())
            self.assertEqual(calls[:3],["player V7P0 stop","player V7P0 kill","forceload remove all"])
            self.assertTrue(receipt["complete"])
            self.assertEqual((receipt["drain_start_tick"],receipt["drain_end_tick"]),(101,201))
            self.assertNotIn("stop",calls)

    def test_shutdown_drain_requires_measured_verdict_and_bounded_progress(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); r=unittest.mock.Mock()
            with self.assertRaisesRegex(RuntimeError,"before measured verdict"):
                w11.drain_shutdown_tickets(r,root)
            r.cmd.assert_not_called()
            (root/"w11-measured-verdict.json").write_text("{}")
            r.cmd.side_effect=lambda value: "There are 0 of a max of 20 players online:" if value=="list" else "The time is 100"
            now=[0]
            with self.assertRaisesRegex(RuntimeError,"did not finish"):
                w11.drain_shutdown_tickets(r,root,clock=lambda:now[0],sleep=lambda n:now.__setitem__(0,now[0]+60))
            self.assertFalse(json.loads((root/"shutdown-drain.json").read_text())["complete"])

    def test_staging_moves_only_teardown_to_driver(self):
        source=(w11.ASSETS/"fixture.py").read_text(encoding="utf8")
        staged=w11.stage_fixture(source)
        self.assertIn('W11_DRIVER_OWNS_SHUTDOWN',staged)
        self.assertNotIn('try:cmd(r,"stop")',staged)
        self.assertIn('W11_OBSERVER_ARTIFACTS_COMPLETE',staged)
        self.assertIn('w11_original_uuid_witness',staged)
        compile(staged.encode("utf8"),"staged_fixture.py","exec")
        with self.assertRaisesRegex(RuntimeError,"Unexpected instrumentation anchor"):
            w11.stage_fixture(staged)

    def test_measurement_recording_precedes_atomic_ack(self):
        source=(w11.ASSETS/"W11PerfTelemetry.java").read_text(encoding="utf8")
        staged=w11.stage_telemetry(source)
        self.assertEqual(staged.count('recordings.get(0).dump(measuredProfile)'),1)
        self.assertLess(staged.index('recordings.get(0).dump(measuredProfile)'),
                        staged.index('Files.move(pending, ack,'))
        self.assertLess(staged.index('ProcessHandle.current().pid()'), staged.index('Files.move(pending, ack,'))
        self.assertIn('recordings.size() != 1 || Files.exists(measuredProfile)',staged)
        self.assertEqual(source[:source.index('public static void dump()')],
                         staged[:staged.index('public static void dump()')])

    def test_shutdown_diagnostic_uses_measured_jvm_pid_and_starttime(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d)
            runtime=root/"run"; runtime.mkdir()
            (runtime/w11.JVM_PID_RECEIPT).write_text("10")
            entry=root/"10"; entry.mkdir()
            (entry/"stat").write_text("10 (java) S " + "0 "*18 + "12345 0")
            links={entry/"cwd":str(runtime),entry/"exe":str(root/"bin"/"java")}
            self.assertEqual(w11.server_jvm_identity(runtime,root,links.__getitem__),(10,12345))
            links[entry/"cwd"]=str(root)
            with self.assertRaisesRegex(RuntimeError,"runtime differs"):
                w11.server_jvm_identity(runtime,root,links.__getitem__)

    def test_shutdown_diagnostic_failure_is_retained(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d)
            with patch.object(w11,"server_jvm_identity",return_value=(10,12346)), patch.object(w11.subprocess,"run") as attach:
                w11.capture_shutdown_threads(root,root,(10,12345))
                attach.assert_not_called()
            self.assertIn("identity changed",(root/"shutdown-thread-dump.txt").read_text(encoding="utf8"))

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
            self.assertEqual(result["actors_reached_upper_ground"],64)
            self.assertEqual(result["actors_reached_upper_ground_near10"],2)
            self.assertEqual(result["actors_reached_upper_ground_near6"],1)
            self.assertEqual(result["upper_ground_near10_pairs"],960)
            self.assertEqual(result["per_actor"][0]["first_upper_ground_near6_tick"],0)
            self.assertIsNone(result["per_actor"][1]["first_upper_ground_near6_tick"])
            self.assertEqual(result["per_actor"][0]["max_grounded_y"],84)
            self.assertEqual(result["ascent_diagnostics"]["grounded_rise_distinct_actors"],[64]*7)
            self.assertEqual(result["ascent_diagnostics"]["first_grounded_rise_frames"],[0]*7)
            self.assertEqual(result["ascent_diagnostics"]["never_admitted_slots"],[])
            self.assertAlmostEqual(result["ascent_diagnostics"]["closest_actor_distance"],3,places=9)
            self.assertAlmostEqual(result["last_120_near10_fraction"],2/64)
            (root/w11.NAMES[-1]).unlink()
            with self.assertRaisesRegex(RuntimeError,"Missing atomic"):
                w11.closed(root)

    def test_pursuit_gate_counts_distinct_grounded_interceptions_not_repeated_samples(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); fixture=make_evidence(root,lower_near_actor=True)
            result=w11.summarize(root,fixture)
            self.assertEqual(result["near10_pairs"],960)
            self.assertEqual(result["actors_ever_near10"],2)
            self.assertEqual(result["actors_reached_upper_ground_near10"],1)
            self.assertEqual(result["ascent_diagnostics"]["grounded_rise_distinct_actors"],[63]*7)
            self.assertEqual(result["per_actor"][1]["first_grounded_rise_ticks"],[None]*7)
            self.assertEqual(result["actors_reached_upper_ground_near6"],1)
            self.assertEqual(result["upper_ground_near10_pairs"],480)
            self.assertIsNone(result["per_actor"][1]["first_upper_ground_near10_tick"])
            self.assertFalse(w11.pursuit_gate(result,1,1)["pursuit_gate_passed"],"no clean shutdown receipt")
            result["shutdown_qualified"]=True
            self.assertTrue(w11.pursuit_gate(result,1,1)["pursuit_gate_passed"])
            self.assertFalse(w11.pursuit_gate(result,2,1)["pursuit_gate_passed"])
            self.assertFalse(w11.pursuit_gate(result,1,2)["pursuit_gate_passed"])
            self.assertFalse(w11.pursuit_gate(result,1,1,.8)["pursuit_gate_passed"])
            self.assertFalse(result["pursuit_success_claim"],"diagnostic execution never claims release")
            with self.assertRaisesRegex(RuntimeError,"1..64"):
                w11.pursuit_gate(result,0,1)

    def test_changed_csv_is_not_accepted_after_close(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); make_evidence(root)
            with (root/w11.NAMES[0]).open("a",encoding="utf8") as f: f.write("bad\n")
            with self.assertRaisesRegex(RuntimeError,"sizes differ"):
                w11.closed(root)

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
