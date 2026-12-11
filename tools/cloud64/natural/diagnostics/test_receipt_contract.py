import unittest
from copy import deepcopy
from correlate_receipts import correlate
from canopy_input_receipt import BASE,SOURCE,CARPET,DRIVER,OBSERVER,HELPERS
IDENT="00000000-0000-0000-0000-000000000001"
COMMAND="player FSC2Runner move forward"
def sample():
    client={"label":"2","closed":True,"scope":"client_call_boundaries_only",
            "source_lock":{"base":BASE,"source":SOURCE,"driver":DRIVER,"observer":OBSERVER,"helpers":HELPERS,"carpet":CARPET},
            "rows":[{"sequence":i,"call_enter_ns":i*2,"call_exit_ns":i*2+1,"command":COMMAND,"reply":"","error_type":None} for i in range(2)]}
    obs={"closed":True,"survival":True,"player_uuid":"0,0,0,1","player_checks":1}
    events=[(1,"command_enter"),(1,"command_exit"),(2,"command_enter"),(2,"command_exit"),(2,"motion_enter"),(2,"pack_enter"),(2,"pack_exit"),(2,"motion_exit")]
    rows=["CANOPY_SERVER_RECEIPT_V1\tFSC2Runner\t"+IDENT+"\ttrue"]
    for n,(s,event) in enumerate(events):
        fields=[str(n),str(s),IDENT,event,"10"]+["0"]*8+["true","false","false","0","0"]
        fields+=["-"] if event.startswith("motion") else ["1","0","false","false","false"]
        fields +=[COMMAND if event.startswith("command") else "-"]
        rows.append("\t".join(fields))
    rows.append("CLOSED\t8\t2\t1\t1")
    return client,"\n".join(rows),obs
class Contract(unittest.TestCase):
    def test_repeated_identical_commands_keep_distinct_serials(self):
        c,s,o=sample();r=correlate(c,s,o)
        self.assertEqual([x["server_serial"] for x in r["commands"]],[1,2])
        self.assertEqual(r["serials_seen_at_pack_exit"],[2])
        self.assertFalse(r["causal_motion_attribution_proven"])
    def test_missing_identical_client_command_fails(self):
        c,s,o=sample();c["rows"].pop()
        with self.assertRaises(ValueError):correlate(c,s,o)
    def test_wrong_uuid_fails(self):
        c,s,o=sample();o["player_uuid"]="0,0,0,2"
        with self.assertRaises(ValueError):correlate(c,s,o)
    def test_wrong_order_fails(self):
        c,s,o=sample();s=s.replace("pack_exit","motion_exit",1)
        with self.assertRaises(ValueError):correlate(c,s,o)
    def test_incomplete_fails(self):
        c,s,o=sample();s=s.replace("CLOSED\t8","CLOSED\t9")
        with self.assertRaises(ValueError):correlate(c,s,o)
