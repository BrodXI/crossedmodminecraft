"""Harness contracts only; real physical qualification requires the cloud run."""
import ast
import json
from pathlib import Path
import tempfile
import unittest

import run_terrace64 as t
import run_w11 as w
from test_w11 import make_evidence, write_csv


class TerraceContractTests(unittest.TestCase):
    def test_original_commands_and_geometry_are_untouched(self):
        source=t.original()
        staged=t.stage_fixture(source)
        def commands(s):
            return [ast.unparse(n) for n in ast.walk(ast.parse(s))
                    if isinstance(n,ast.Call) and isinstance(n.func,ast.Name) and n.func.id=="cmd"
                    and len(n.args)>1 and (isinstance(n.args[1],ast.JoinedStr) or
                         isinstance(n.args[1],ast.Constant) and n.args[1].value!="stop"
                         and "crossed_w11_perf_active" not in str(n.args[1].value))]
        self.assertCountEqual(commands(source),commands(staged))
        self.assertIn("jump once",staged)
        self.assertIn("carpet_jump_witness",staged)
        self.assertNotIn("NoAI",staged)
        self.assertEqual(staged.count("W11_OBSERVER_ARTIFACTS_COMPLETE"),1)
        with self.assertRaisesRegex(RuntimeError,"immutable"):
            t.stage_fixture(staged)

    def test_observer_passive_and_exact_cap(self):
        paths,sites=t.patches()
        source=paths[w.AI/"W11PerfTelemetry.java"]
        self.assertNotIn("setAiDisabled(",source)
        self.assertNotIn("carpet(server",source)
        self.assertNotIn("executeWithPrefix",source)
        self.assertIn("censusOriginalActors(server,p)",source)
        self.assertIn("frames >= MATCHED_TICKS",source)
        self.assertEqual(sites["frames_exact"],480)
        self.assertIn("recordings.get(0).dump(measuredProfile)",source)

    def test_physical_jump_and_territory_are_not_height_only(self):
        event={"sample_tick":10,"position":[58,77,.5],"grounded_response":"1b"}
        self.assertTrue(t.jump_verified([{"tick":12,"player_ground":"false","player_y":77.4}],event))
        self.assertFalse(t.jump_verified([{"tick":12,"player_ground":"true","player_y":77.4}],event))
        self.assertFalse(t.jump_verified([{"tick":31,"player_ground":"false","player_y":77.4}],event))
        self.assertEqual(t.phase(42,84,.5,True),"upper_ground")
        self.assertEqual(t.phase(44,83,.5,True),"stair_ground")
        self.assertEqual(t.phase(60,77,.5,True),"lower_ground")
        self.assertEqual(t.phase(141,77,.5,True),"outside_route")
        self.assertEqual(t.phase(42,84,.5,False),"other")

    def test_atomic_contract_rejects_out_of_route_without_losing_metrics(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); fixture=make_evidence(root)
            ticks,actors,ids=w.closed(root)
            for i,r in enumerate(ticks):
                x=30.5+i*.25
                y=84 if x<43 else 77
                if i==112: y=77.4; r["player_ground"]="false"
                r.update(player_x=x,player_y=y,player_z=.5)
            for r in actors:
                f=int(r["tick"])-1000
                x=float(ticks[f]["player_x"]); y=float(ticks[f]["player_y"])
                r.update(x=x+3,y=y,z=.5,dist=3)
            for n,rows in zip(w.NAMES,(ticks,actors,ids)):
                write_csv(root/n,list(rows[0]),rows)
            (root/w.NAMES[-1]).write_text("480,"+",".join(str((root/n).stat().st_size) for n in w.NAMES[:-1]))
            (fixture/"summary-unprofiled-post.json").write_text(json.dumps([
                {"case":t.CASE,"server_ticks":480,"player_vertical_span_blocks":7,"player_min_y":77,
                 "player_x_progress_blocks":119,"player_jump_once_sent":True},
                {"case":"all_64_final_check","all64_present":True,"all64_safe_y":True}]))
            (fixture/"samples-unprofiled-post.json").write_text(json.dumps([{"carpet_jump_witness":
                {"sample_tick":1110,"position":[58,77,.5],"grounded_response":"1b"}}]))
            (fixture/"64-uuid-endpoint-audit.json").write_text(json.dumps({"same_original_64_uuids":True,
                "initial":{"uuids":[f"0,0,0,{i+1}" for i in range(64)]}}))
            result=t.summarize(root,fixture)
            self.assertFalse(result["fixture_qualified"])
            self.assertFalse(result["physical_checks"]["runner_inside_constructed_route"])
            self.assertTrue(result["physical_checks"]["atomic_physical_jump"])
            self.assertEqual(result["near10_pairs"],30720)
            self.assertGreater(result["runner_phase_ticks"]["outside_route"],0)


if __name__=="__main__":
    unittest.main()
