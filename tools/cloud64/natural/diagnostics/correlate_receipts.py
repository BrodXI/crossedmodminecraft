"""Validate closed client, server and existing observer receipts. No trial launcher."""
import math
import re
import uuid
from canopy_input_receipt import BASE, SOURCE, CARPET, DRIVER, OBSERVER, HELPERS

def require(condition, reason):
    if not condition: raise ValueError("CANOPY_RECEIPT_INVALID "+reason)

def correlate(client, server, observer):
    label=client.get("label")
    require(label in ("2","3","5"),"label")
    runner="FSC"+label+"Runner"
    require(client.get("closed") is True and client.get("scope")=="client_call_boundaries_only","client close/scope")
    require(client.get("source_lock")=={"base":BASE,"source":SOURCE,"driver":DRIVER,"observer":OBSERVER,"helpers":HELPERS,"carpet":CARPET},"source lock")
    require(observer.get("closed") is True and observer.get("survival") is True and observer.get("player_checks",0)>0,"original observer")
    parts=observer["player_uuid"].split(",")
    require(len(parts)==4 and all(-(2**31)<=int(v)<2**31 for v in parts),"observer UUID")
    ident=str(uuid.UUID(bytes=b"".join((int(v)&0xffffffff).to_bytes(4,"big") for v in parts)))
    cmd_pattern=re.compile(r"player "+runner+r" (?:stop|move forward|look 0 [-+]?\d+(?:\.\d+)?|jump|sprint)")
    client_cmd=[]
    last_time=-1
    for n,r in enumerate(client["rows"]):
        require(r["sequence"]==n and last_time<=r["call_enter_ns"]<=r["call_exit_ns"],"client ordering")
        last_time=r["call_exit_ns"]
        if r["command"] and cmd_pattern.fullmatch(r["command"]):
            require(r["error_type"] is None and isinstance(r["reply"],str),"client command failed")
            client_cmd.append((n,r["command"]))
    require(bool(client_cmd),"no target command")
    lines=server.splitlines()
    require(len(lines)>2 and lines[0].split("\t")==["CANOPY_SERVER_RECEIPT_V1",runner,ident,"true"],"server header/UUID")
    require(lines[-1].startswith("CLOSED\t"),"server close")
    end=lines[-1].split("\t")
    require(len(end)==5 and int(end[1])==len(lines)-2,"server census")
    serial=0; tick=-1; open_cmd=None; pack=None; motion=None; jump=False; takeoff=False
    commands=[]; ticks=[]; jumps=[]; active_serials=set()
    for n,line in enumerate(lines[1:-1]):
        a=line.split("\t")
        require(len(a) in (20,24),"server row shape")
        seq,s,uid,event,t=a[:5]
        require(int(seq)==n and uid==ident and int(t)>=tick,"server sequence/UUID/tick")
        tick=int(t)
        state=[float(v) for v in a[5:13]]
        require(all(math.isfinite(v) for v in state) and all(v in ("true","false") for v in a[13:16]),"server state")
        require(all(math.isfinite(float(v)) for v in a[16:18]),"actual input")
        # Packed rows carry five pack fields, motion rows a single '-' placeholder.
        if len(a)==24:
            require(all(math.isfinite(float(v)) for v in a[18:20]) and all(v in ("true","false") for v in a[20:23]),"pack state")
        else:require(a[18]=="-","motion state")
        if event=="command_enter":
            require(open_cmd is None and pack is None and motion is None and int(s)==serial+1 and cmd_pattern.fullmatch(a[-1]),"command enter")
            serial+=1;open_cmd=(a[-1],tick,n)
        else:require(int(s)==serial,"server serial continuity")
        if event=="command_exit":
            require(open_cmd is not None and open_cmd[:2]==(a[-1],tick),"command exit")
            commands.append((serial,a[-1],open_cmd[2],n,tick));open_cmd=None
        elif event=="motion_enter":
            require(motion is None and pack is None and open_cmd is None and len(a)==20,"motion enter");motion=(tick,serial,n)
        elif event=="pack_enter":
            require(motion is not None and pack is None and motion[:2]==(tick,serial) and len(a)==24,"pack enter");pack=(tick,serial,n)
        elif event=="jump_enter":
            require(pack is not None and not jump and not takeoff and len(a)==24,"jump enter");jump=True
        elif event=="takeoff_enter":
            require(jump and not takeoff and a[13]=="true","takeoff not grounded");takeoff=True
        elif event=="takeoff_exit":
            require(takeoff,"takeoff exit");takeoff=False;jumps.append((serial,tick,n))
        elif event=="jump_exit":
            require(jump and not takeoff,"jump exit");jump=False
        elif event=="pack_exit":
            require(pack is not None and not jump and not takeoff and pack[:2]==(tick,serial),"pack exit")
            active_serials.add(serial);pack=None
        elif event=="motion_exit":
            require(motion is not None and pack is None and motion[:2]==(tick,serial),"motion exit")
            ticks.append((tick,serial,motion[2],n));motion=None
        elif event!="command_enter":raise ValueError("CANOPY_RECEIPT_INVALID unknown event "+event)
    require(open_cmd is None and pack is None and motion is None and not jump and not takeoff,"unfinished event")
    require(len(commands)==serial==int(end[2]) and len(ticks)==int(end[3])==int(end[4]) and bool(ticks),"server counts")
    require([c[1] for c in commands]==[c[1] for c in client_cmd],"missing/ambiguous command ordinal")
    return {"scope":"observed_server_application_boundaries","runner_uuid":ident,
            "commands":[{"client_sequence":c[0],"server_serial":s[0],"command":s[1],"server_tick":s[4],"enter_row":s[2],"exit_row":s[3]} for c,s in zip(client_cmd,commands)],
            "motion_intervals":ticks,"grounded_takeoff_call_exits":jumps,
            "serials_seen_at_pack_exit":sorted(active_serials),
            "acceptance_qualified":False,"causal_motion_attribution_proven":False}
