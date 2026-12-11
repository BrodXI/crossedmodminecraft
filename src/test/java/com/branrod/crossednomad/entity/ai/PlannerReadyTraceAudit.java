package com.branrod.crossednomad.entity.ai;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Offline replay only. No Minecraft dependency or scheduler calls. */
public final class PlannerReadyTraceAudit {
    static final String MARK = "P43_READY_TRACE ";
    private static final Set<String> SITES = Set.of("V3", "TERRAIN", "TERRAIN_BREAK",
            "FRONT_WALL", "WATER", "CLIMB", "PARKOUR");
    record Actor(int id, UUID uuid) {}
    record TicketKey(Actor actor, long sequence) {}
    record Witness(TicketKey ticket, long tick, long fourthOrder, long denialOrder,
            String fourthSite, String deniedSite) {}
    record Report(long events, long requests, long admissions, long denials,
            long probeRequests, long probeAdmissions, long probeUnits,
            Map<Actor, Map<String, Long>> actorSites,
            Map<TicketKey, Long> consecutiveReadySnapshotTicks, List<Witness> violations) {}
    private static final class Ticket {
        final TicketKey key;
        final long first;
        final String authority;
        long lastRequest, lastReadyTick = Long.MIN_VALUE, run, max;
        String revision, site;
        Ticket(TicketKey key, long tick, String authority, String revision, String site) {
            this.key=key; first=tick; lastRequest=tick; this.authority=authority; this.revision=revision; this.site=site;
        }
        void observedTick(long tick) {
            run = lastReadyTick != Long.MIN_VALUE && tick == lastReadyTick + 1 ? run + 1 : 1;
            lastReadyTick=tick; max=Math.max(max,run);
        }
        void interrupt() { run=0; lastReadyTick=Long.MIN_VALUE; }
    }
    private record Fourth(long order, String site, Map<TicketKey, String> ready) {}
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("READY_AUDIT_INVALID: " + message);
    }
    private static Map<String,String> fields(String raw) {
        Map<String,String> f=new HashMap<>();
        for (String token:raw.strip().split(" +")) {
            int at=token.indexOf('=');
            require(at>0 && at<token.length()-1,"malformed field " + token);
            require(f.putIfAbsent(token.substring(0,at),token.substring(at+1))==null,"duplicate field " + token);
        }
        return f;
    }
    private static String get(Map<String,String> f,String key) {
        String s=f.get(key); require(s!=null,"missing "+key); return s;
    }
    private static long num(Map<String,String> f,String key) {
        try { return Long.parseLong(get(f,key)); }
        catch (NumberFormatException e) { throw new IllegalStateException("READY_AUDIT_INVALID: bad "+key,e); }
    }
    private static boolean bool(Map<String,String> f,String key) {
        String v=get(f,key); require(v.equals("true")||v.equals("false"),"bad boolean "+key);
        return Boolean.parseBoolean(v);
    }
    private static String decode(Map<String,String> f,String key) {
        return URLDecoder.decode(get(f,key),StandardCharsets.UTF_8);
    }
    private static String revision(Map<String,String> f) {
        Map<String,String> keys=new HashMap<>();
        for(String item:decode(f,"goalContext").split("\\|")) {
            int at=item.indexOf('=');
            if(at>0) require(keys.putIfAbsent(item.substring(0,at),item.substring(at+1))==null,"duplicate context");
        }
        return get(keys,"taskKind")+"|"+get(keys,"taskToken")+"|"+get(keys,"targetRevision")+"|"+get(keys,"evidenceRevision");
    }
    private static Actor actor(Map<String,String> f) {
        return new Actor(Math.toIntExact(num(f,"entityId")),UUID.fromString(get(f,"uuid")));
    }
    private final Map<Actor,Ticket> pending=new HashMap<>();
    private final Map<TicketKey,Ticket> history=new LinkedHashMap<>();
    private final Map<Actor,Map<String,Long>> sites=new LinkedHashMap<>();
    private final Set<TicketKey> readySnapshots=new HashSet<>();
    private final Set<TicketKey> protectedInitial=new HashSet<>();
    private final Set<TicketKey> allReadySnapshots=new HashSet<>();
    private final Map<TicketKey,String> fourthRechecks=new HashMap<>();
    private final List<Witness> violations=new ArrayList<>();
    private long tick=Long.MIN_VALUE, auditOrder, schedulerOrder, nextSequence;
    private long requests, admissions, denials, probes, probeAdmissions, totalProbeUnits;
    private int used, probeUnits, readyRank;
    private boolean started, ended, hadRequest, sawRecheck;
    private long lastSnapshotSequence=-1;
    private Ticket removedForAdmission;
    private Fourth fourth;

    private void nextTick(long now) {
        require(now>=tick,"time reset/reordered ticks");
        if(now==tick) return;
        require(removedForAdmission==null,"missing admission following removal");
        finishTick();
        tick=now; used=0; probeUnits=0; readyRank=0; hadRequest=false; sawRecheck=false; lastSnapshotSequence=-1; fourth=null;
        readySnapshots.clear(); protectedInitial.clear(); allReadySnapshots.clear(); fourthRechecks.clear();
    }
    private void finishTick() {
        for(Ticket ticket:pending.values()) {
            if(allReadySnapshots.contains(ticket.key)) ticket.observedTick(tick);
            else ticket.interrupt();
        }
    }
    private void clearReady(Ticket t) {
        readySnapshots.remove(t.key); allReadySnapshots.remove(t.key);
        fourthRechecks.remove(t.key); t.interrupt();
    }
    private Ticket existing(Actor a, Map<String,String> f) {
        Ticket t=pending.get(a);
        require(t!=null && t.key.sequence()==num(f,"ticketSequence")
                && t.first==num(f,"firstDenied") && t.authority.equals(decode(f,"authority")),
                "unknown or mismatched live ticket "+a);
        return t;
    }
    private void count(Actor a,String key) {
        sites.computeIfAbsent(a,unused->new TreeMap<>()).merge(key,1L,Long::sum);
    }
    private void observe(String raw,String source) {
        Map<String,String> f=fields(raw);
        String kind=get(f,"kind");
        require(!ended,"event after END");
        if(kind.equals("START")) {
            require(!started && source.equals(get(f,"source")) && num(f,"schema")==1,"wrong source/start/schema");
            started=true; return;
        }
        require(started,"missing START");
        if(kind.equals("END")) {
            require(source.equals(get(f,"source")) && num(f,"events")==auditOrder
                    && auditOrder>0 && removedForAdmission==null,"incomplete or mismatched END");
            finishTick(); ended=true; return;
        }
        require(!kind.equals("INVALID"),"capture marked INVALID");
        require(num(f,"auditOrder")==++auditOrder,"global trace gap or reorder");
        nextTick(num(f,"tick"));
        Actor a=actor(f);
        if(kind.equals("PROBE")) {
            require(removedForAdmission==null,"probe interleaved inside planner admission");
            require(get(f,"site").equals("SHARED_PROBE_BUDGET"),"unknown probe site");
            long cost=num(f,"cost"); require(cost>=1 && cost<=32,"bad probe cost");
            bool(f,"invalidated"); boolean admitted=bool(f,"admitted");
            probes++; count(a,admitted?"PROBE:ADMITTED":"PROBE:DENIED");
            if(admitted) { probeAdmissions++; totalProbeUnits+=cost; probeUnits+=(int)cost; }
            require(probeUnits<=32,"32-unit probe cap exceeded"); return;
        }
        require(kind.equals("PLANNER") && num(f,"order")==++schedulerOrder
                && num(f,"capacity")==4,"planner order gap or wrong capacity");
        String event=get(f,"event"), site=decode(f,"site"), authority=decode(f,"authority");
        require(removedForAdmission==null || event.equals("REAL_REQUEST_ADMITTED"),"missing admission after removal");
        switch(event) {
            case "TICKET_SNAPSHOT","PRIOR_TICKET_RECHECK" -> {
                Ticket t=existing(a,f);
                require(num(f,"lastRealRequest")==t.lastRequest,"ticket last request mismatch");
                require(t.revision.equals(revision(f)) && t.site.equals(site),"ticket context/site mismatch");
                String state=get(f,"observedReadiness");
                require(Set.of("READY","DORMANT","REVOKED").contains(state),"bad readiness");
                boolean snapshot=event.equals("TICKET_SNAPSHOT");
                if(snapshot) {
                    require(!hadRequest && !sawRecheck && num(f,"used")==0,"late initial snapshot");
                    require(t.key.sequence()>lastSnapshotSequence && num(f,"lastSnapshotTick")==tick,
                            "snapshot order/tick mismatch");
                    lastSnapshotSequence=t.key.sequence();
                    boolean protectedCandidate=state.equals("READY") && readyRank<16;
                    require(bool(f,"protectedCandidate")==protectedCandidate,"protected snapshot rank mismatch");
                    if(state.equals("READY")) {
                        readyRank++; require(allReadySnapshots.add(t.key),"duplicate READY snapshot");
                        if(protectedCandidate) { readySnapshots.add(t.key); protectedInitial.add(t.key); }
                    } else clearReady(t);
                } else {
                    sawRecheck=true;
                    require(protectedInitial.contains(t.key) && num(f,"used")==used,"recheck identity/used mismatch");
                    if(!state.equals("READY")) clearReady(t);
                    else if(used==3 && readySnapshots.contains(t.key)) fourthRechecks.put(t.key,t.revision);
                }
            }
            case "TICKET_REMOVED" -> {
                Ticket t=existing(a,f);
                String reason=get(f,"reason");
                require(Set.of("AUTHORITY_CHANGED","REVOKED_ON_RECHECK","GOAL_REVOKE",
                        "ADMITTED_BY_REAL_CALL","IDLE_EXPIRED","REVOKED_ON_SNAPSHOT").contains(reason),"invalid removal "+reason);
                clearReady(t); protectedInitial.remove(t.key); pending.remove(a);
                if(reason.equals("ADMITTED_BY_REAL_CALL")) removedForAdmission=t;
            }
            case "REAL_REQUEST_ADMITTED","REAL_REQUEST_DENIED" -> {
                require(SITES.contains(site),"unknown real site "+site);
                hadRequest=true; requests++;
                long before=num(f,"usedBefore"), after=num(f,"usedAfter"), prior=num(f,"priorTicketSequence");
                require(before==used && num(f,"used")==after,"planner accounting discontinuity");
                boolean granted=event.equals("REAL_REQUEST_ADMITTED");
                Ticket t=granted?removedForAdmission:pending.get(a);
                require((t==null && prior==-1) || (t!=null && t.key.actor().equals(a)
                        && t.key.sequence()==prior && t.authority.equals(authority)
                        && t.first==num(f,"priorFirstDenial")),"request prior ticket mismatch");
                String rev=revision(f);
                String reason=get(f,"reason");
                long holds=num(f,"priorityHolds");
                require(holds>=0 && holds<=1,"priority holds outside existing policy");
                if(granted) {
                    require(after==before+1 && after<=4 && reason.equals("ACTUAL_CALLER_CAP_AVAILABLE"),
                            "invalid planner grant");
                    admissions++; count(a,site+":ADMITTED");
                    if(after==4) {
                        Map<TicketKey,String> candidates=new HashMap<>();
                        for(var entry:fourthRechecks.entrySet()) {
                            TicketKey key=entry.getKey();
                            if(!key.actor().equals(a) && (prior<0 || key.sequence()<prior)
                                    && readySnapshots.contains(key)) candidates.put(key,entry.getValue());
                        }
                        fourth=new Fourth(auditOrder,site,Map.copyOf(candidates));
                    }
                    removedForAdmission=null;
                } else {
                    require(after==before && (reason.equals("HARD_CAP") && before==4 && holds==0
                            || reason.equals("PRIORITY_HOLD") && before==3 && holds==1),"invalid denial accounting");
                    denials++; count(a,site+":DENIED");
                    if(t!=null && reason.equals("HARD_CAP") && fourth!=null && readySnapshots.contains(t.key)
                            && rev.equals(fourth.ready().get(t.key))) {
                        violations.add(new Witness(t.key,tick,fourth.order(),auditOrder,fourth.site(),site));
                    }
                    long post=num(f,"postTicketSequence"), first=num(f,"postFirstDenied");
                    if(t==null) {
                        require(post==nextSequence++ && first==tick,"new ticket sequence/age mismatch");
                        t=new Ticket(new TicketKey(a,post),tick,authority,rev,site);
                        pending.put(a,t); history.put(t.key,t);
                    } else {
                        require(post==t.key.sequence() && first==t.first,"denial changed same ticket");
                        if(!rev.equals(t.revision) || !site.equals(t.site)) clearReady(t);
                        t.revision=rev; t.site=site; t.lastRequest=tick;
                    }
                }
                used=(int)after; fourthRechecks.clear();
            }
            default -> throw new IllegalStateException("READY_AUDIT_INVALID: unknown planner event "+event);
        }
    }
    static Report analyze(Iterable<String> lines,String source) {
        require(source.matches("[0-9a-f]{40}"),"expected exact SHA");
        PlannerReadyTraceAudit a=new PlannerReadyTraceAudit();
        for(String line:lines) {
            int at=line.indexOf(MARK);
            if(at>=0) a.observe(line.substring(at+MARK.length()),source);
        }
        require(a.started && a.ended && a.requests>0,"missing complete planner capture");
        Map<TicketKey,Long> streaks=new LinkedHashMap<>();
        a.history.forEach((k,v)->streaks.put(k,v.max));
        Map<Actor,Map<String,Long>> perActor=new LinkedHashMap<>();
        a.sites.forEach((k,v)->perActor.put(k,Map.copyOf(v)));
        return new Report(a.auditOrder,a.requests,a.admissions,a.denials,a.probes,a.probeAdmissions,
                a.totalProbeUnits,Map.copyOf(perActor),Map.copyOf(streaks),List.copyOf(a.violations));
    }
    public static void main(String[] args) throws Exception {
        require(args.length==2,"usage: java PlannerReadyTraceAudit.java SERVER_LOG EXPECTED_COMMIT_SHA");
        Report report=analyze(Files.readAllLines(Path.of(args[0]),StandardCharsets.UTF_8),args[1]);
        System.out.println(report);
        if(!report.violations().isEmpty()) throw new IllegalStateException("PROTECTED_READY_VIOLATION: "+report.violations());
    }
}
