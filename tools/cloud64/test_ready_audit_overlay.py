import copy
import unittest
import uuid
from ready_audit_overlay import audit_scope, TRACE, SCOPE

SHA="b13a0de9ad53c8890dbb8ffe09b70a1e8c8ceeab"

def fixture():
    ids=[{"slot":str(i),"uuid":str(uuid.UUID(int=i+1)),
          "requests":"0","admitted":"0","denied":"0","probe_calls":"0","probe_units":"0"} for i in range(64)]
    ticks=[{"tick":str(100+i),"named_count":"64","bad_identity":"0","survival":"true",
            "planner_calls":"0","planner_admits":"0","probe_calls":"0","probe_units":"0"} for i in range(480)]
    rows=[TRACE+"kind=START source="+SHA+" schema=1"]
    actor=ids[0]["uuid"]
    def probe(order,tick,cost,admitted):
        return TRACE+f"kind=PROBE auditOrder={order} tick={tick} entityId=1000 uuid={actor} site=SHARED_PROBE_BUDGET cost={cost} invalidated=false admitted={admitted}"
    # Retain actual pre-window activity without counting it in measured totals.
    rows.append(probe(1,99,1,"true"))
    rows.append(SCOPE+"kind=WINDOW afterOrder=1 uuids="+",".join(r["uuid"] for r in ids))
    rows.append(probe(2,100,2,"true"))
    rows.append(probe(3,100,1,"false"))
    rows.append(TRACE+f"kind=PLANNER auditOrder=4 tick=100 entityId=1000 uuid={actor} event=REAL_REQUEST_ADMITTED")
    ticks[0].update(planner_calls="1",planner_admits="1",probe_calls="2",probe_units="2")
    ids[0].update(requests="1",admitted="1",probe_calls="2",probe_units="2")
    for i,t in enumerate(ticks):
        rows.append(SCOPE+f"kind=FRAME index={i} tick={t['tick']} afterOrder=4")
    rows.append(TRACE+"kind=END source="+SHA+" events=4")
    return rows,ticks,ids

class ScopeContracts(unittest.TestCase):
    def test_prewindow_excluded_and_exact_frame_counts(self):
        rows,ticks,ids=fixture()
        result=audit_scope(rows,ticks,ids,SHA)
        self.assertEqual(result["prewindow_events"],1)
        self.assertEqual(result["planner_requests"],1)
        self.assertEqual(result["probe_requests"],2)
        self.assertEqual(result["probe_units"],2)
        self.assertEqual(result["frames"],480)

    def test_missing_trace_and_frame_and_seal_rejected(self):
        rows,ticks,ids=fixture()
        for index in (1,3,6,-1):
            broken=rows.copy(); broken.pop(index)
            with self.assertRaises(RuntimeError): audit_scope(broken,ticks,ids,SHA)

    def test_foreign_prewindow_and_reused_entity_id_rejected(self):
        rows,ticks,ids=fixture()
        for change in (str(uuid.UUID(int=99)),ids[1]["uuid"]):
            broken=rows.copy(); broken[1]=broken[1].replace(ids[0]["uuid"],change)
            with self.assertRaises(RuntimeError): audit_scope(broken,ticks,ids,SHA)

    def test_scope_and_independent_accounting_mismatch_rejected(self):
        rows,ticks,ids=fixture()
        bad=copy.deepcopy(ticks); bad[0]["probe_calls"]="1"
        with self.assertRaises(RuntimeError): audit_scope(rows,bad,ids,SHA)
        bad=copy.deepcopy(ids); bad[0]["requests"]="2"
        with self.assertRaises(RuntimeError): audit_scope(rows,ticks,bad,SHA)
        bad=copy.deepcopy(ticks); bad[1]["bad_identity"]="1"
        with self.assertRaises(RuntimeError): audit_scope(rows,bad,ids,SHA)
        broken=rows.copy(); broken[3]=broken[3].replace("tick=100","tick=99")
        with self.assertRaises(RuntimeError): audit_scope(broken,ticks,ids,SHA)
        with self.assertRaises(RuntimeError): audit_scope(rows+[TRACE+"kind=INVALID reason=EVENT_CAP"],ticks,ids,SHA)

if __name__=="__main__": unittest.main()
