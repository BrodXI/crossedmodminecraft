import copy
import unittest
import uuid
from ready_audit_overlay import audit_scope, TRACE, SCOPE, CALL
SHA="b13a0de9ad53c8890dbb8ffe09b70a1e8c8ceeab"

def fixture(foreign_pre=True, foreign_post=True):
    ids=[{"slot":str(i),"uuid":str(uuid.UUID(int=i+1)),
          "requests":"0","admitted":"0","denied":"0","probe_calls":"0","probe_units":"0"} for i in range(64)]
    ticks=[{"tick":str(100+i),"named_count":"64","bad_identity":"0","survival":"true",
            "planner_calls":"0","planner_admits":"0","probe_calls":"0","probe_units":"0"} for i in range(480)]
    rows=[TRACE+"kind=START source="+SHA+" schema=1"]
    actor=ids[0]["uuid"]; foreign=str(uuid.UUID(int=99))
    order=0; calls=0; first=False
    def actual(u,tick,site,cost=0,admitted=True):
        nonlocal order,calls,first
        calls+=1
        slot=0 if u==actor else -1
        eid=1000 if slot==0 else 1099
        prov="ACTUAL_PROBE_ENTRY" if cost else "ACTUAL_PLANNER_ENTRY"
        meta=f"callOrder={calls} afterOrder={order} tick={tick} entityId={eid} uuid={u} site={site} provenance={prov} type=test_type javaClass=test_class named=true slot={slot} slotCount={int(slot>=0)} tagCount={int(slot>=0)} tagsTruncated=false tags={'V7M0' if slot>=0 else '-'}"
        rows.append(CALL+"kind=ACTUAL "+meta)
        if slot<0 and not first:
            first=True; rows.append(SCOPE+"kind=FIRST_FOREIGN "+meta)
        order+=1
        outcome=f"kind=PROBE auditOrder={order} tick={tick} entityId={eid} uuid={u} site={site} cost={cost} invalidated=false admitted={str(admitted).lower()}" if cost else f"kind=PLANNER auditOrder={order} tick={tick} entityId={eid} uuid={u} site={site} event=REAL_REQUEST_{'ADMITTED' if admitted else 'DENIED'}"
        rows.append(TRACE+outcome)
    if foreign_pre: actual(foreign,99,"V3")
    actual(actor,99,"SHARED_PROBE_BUDGET",1)
    rows.append(SCOPE+f"kind=WINDOW afterOrder={order} uuids="+",".join(r["uuid"] for r in ids))
    actual(actor,100,"SHARED_PROBE_BUDGET",2)
    actual(actor,100,"SHARED_PROBE_BUDGET",1,False)
    actual(actor,100,"V3")
    if foreign_post:
        actual(foreign,100,"CLIMB"); actual(foreign,100,"SHARED_PROBE_BUDGET",3)
    ticks[0].update(planner_calls=str(1+foreign_post),planner_admits=str(1+foreign_post),
                    probe_calls=str(2+foreign_post),probe_units=str(2+3*foreign_post))
    ids[0].update(requests="1",admitted="1",probe_calls="2",probe_units="2")
    for i,t in enumerate(ticks):
        rows.append(SCOPE+f"kind=FRAME index={i} tick={t['tick']} afterOrder={order}")
    rows.append(TRACE+f"kind=END source={SHA} events={order}")
    return rows,ticks,ids

class ScopeContracts(unittest.TestCase):
    def test_foreign_before_and_after_window_preserved(self):
        r=audit_scope(*fixture(),SHA)
        self.assertEqual(r["first_foreign"]["phase"],"PREWINDOW")
        self.assertEqual(r["prewindow_totals"]["planner_requests"],1)
        self.assertEqual(r["planner_requests"],1)
        self.assertEqual(r["global_measured_totals"]["planner_requests"],2)
        self.assertEqual(r["foreign_measured_totals"]["probe_units"],3)
        self.assertEqual(r["actual_entries"],7)
    def test_foreign_first_after_window(self):
        r=audit_scope(*fixture(False,True),SHA)
        self.assertEqual(r["first_foreign"]["phase"],"MEASURED")
        self.assertEqual(r["prewindow_totals"]["planner_requests"],0)
    def test_no_foreign(self):
        r=audit_scope(*fixture(False,False),SHA)
        self.assertIsNone(r["first_foreign"])
        self.assertEqual(r["global_measured_totals"]["planner_requests"],1)
    def test_foreign_only_prewindow(self):
        r=audit_scope(*fixture(True,False),SHA)
        self.assertEqual(r["first_foreign"]["phase"],"PREWINDOW")
        self.assertEqual(r["foreign_measured_totals"]["planner_requests"],0)
    def test_missing_entry_outcome_first_foreign_frame_end_rejected(self):
        rows,ticks,ids=fixture()
        for index in (1,2,3,-2,-1):
            bad=rows.copy();bad.pop(index)
            with self.assertRaises(RuntimeError): audit_scope(bad,ticks,ids,SHA)
    def test_observer_provenance_and_actor_id_mismatch_rejected(self):
        rows,ticks,ids=fixture()
        for new in ("provenance=ELIGIBILITY","entityId=1000","slot=0"):
            bad=rows.copy()
            key=new.split("=")[0]
            import re
            bad[1]=re.sub(r"\b"+key+r"=[^ ]+",new,bad[1])
            with self.assertRaises(RuntimeError): audit_scope(bad,ticks,ids,SHA)
    def test_global_original_scope_counts_independently_rejected(self):
        rows,ticks,ids=fixture()
        for key,val in (("probe_calls","2"),("planner_calls","1"),("bad_identity","1")):
            bad=copy.deepcopy(ticks);bad[0][key]=val
            with self.assertRaises(RuntimeError): audit_scope(rows,bad,ids,SHA)
        bad=copy.deepcopy(ids);bad[0]["requests"]="2"
        with self.assertRaises(RuntimeError): audit_scope(rows,ticks,bad,SHA)
        with self.assertRaises(RuntimeError): audit_scope(rows+[TRACE+"kind=INVALID reason=EVENT_CAP"],ticks,ids,SHA)

if __name__=="__main__": unittest.main()
