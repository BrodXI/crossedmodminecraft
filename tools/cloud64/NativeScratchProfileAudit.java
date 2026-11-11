import java.nio.file.*;
import java.time.*;
import java.util.*;
import jdk.jfr.consumer.*;

class NativeScratchProfileAudit {
    static void add(Map<String,Long> m,String k,long v){m.merge(k,v,Long::sum);}
    static void show(String n,Map<String,Long> m,int limit){System.out.println(n+" total="+m.values().stream().mapToLong(Long::longValue).sum());m.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(limit).forEach(e->System.out.println(e.getValue()+" | "+e.getKey()));}
    static String method(RecordedFrame f){return f.getMethod().getType().getName()+"."+f.getMethod().getName();}
    public static void main(String[] args)throws Exception{
        var rows=Files.readAllLines(Path.of(args[1]));String[] first=rows.get(1).split(","),last=rows.get(480).split(",");
        Instant start=Instant.ofEpochMilli(Long.parseLong(first[3])-Math.round(Long.parseLong(first[1])/1e6)),end=Instant.ofEpochMilli(Long.parseLong(last[3]));
        System.out.println("WINDOW "+start+" "+end+" duration_ms="+Duration.between(start,end).toMillis()+" ticks="+first[0]+".."+last[0]);
        Map<String,Long> totals=new TreeMap<>(),leaf=new HashMap<>(),nativeLeaf=new HashMap<>(),groups=new HashMap<>(),probeLeaf=new HashMap<>(),guardLeaf=new HashMap<>(),alloc=new HashMap<>(),probeAlloc=new HashMap<>(),allocSite=new HashMap<>(),gc=new HashMap<>(),threadCpu=new HashMap<>(),comp=new HashMap<>(),allocationGroups=new HashMap<>(),allocationSites=new HashMap<>(),nativeGroups=new HashMap<>(),phaseGroups=new HashMap<>(),phaseAllocationGroups=new HashMap<>(),focusAllocStacks=new HashMap<>(),focusCpuStacks=new HashMap<>(),focusCompilation=new HashMap<>(),focusDeopt=new HashMap<>(),parkourAlloc=new HashMap<>(),parkourCoordinates=new HashMap<>(),parkourCpu=new HashMap<>();
        Map<String,Long> sprintAlloc=new HashMap<>(),sprintCpu=new HashMap<>(),callbackPhase=new HashMap<>();
        try(var file=new RecordingFile(Path.of(args[0]))){while(file.hasMoreEvents()){
            var e=file.readEvent();if(e.getStartTime().isBefore(start)||e.getStartTime().isAfter(end))continue;
            String type=e.getEventType().getName();
            if(type.equals("jdk.GarbageCollection")||type.equals("jdk.GCPhasePause")){add(gc,type+" count",1);add(gc,type+" duration_us",e.getDuration().toNanos()/1000);continue;}
            if(type.equals("jdk.Compilation")||type.equals("jdk.Deoptimization")){
                if(type.equals("jdk.Compilation")){add(comp,"count",1);add(comp,"duration_us",e.getDuration().toNanos()/1000);}
                RecordedMethod m=e.getValue("method"); if(m!=null){String name=m.getType().getName()+"."+m.getName();if(name.contains("PathContext")||name.contains("LandPathNodeMaker")||name.contains("LandPathNodeTypesRegistry")){
                    if(type.equals("jdk.Compilation"))add(focusCompilation,name+" | level="+e.getValue("compileLevel")+" | compiler="+e.getValue("compiler"),1);
                    else add(focusDeopt,name+" | reason="+e.getValue("reason")+" | action="+e.getValue("action"),1);
                }}continue;
            }
            boolean a=type.equals("jdk.ObjectAllocationSample"),x=type.equals("jdk.ExecutionSample"),n=type.equals("jdk.NativeMethodSample");if(!a&&!x&&!n)continue;
            var t=a?e.getThread():e.getThread("sampledThread");if(t==null)continue;
            if(x||n)add(threadCpu,type+" "+t.getJavaName().replaceAll("[0-9]+","#"),1);
            if(!"Server thread".equals(t.getJavaName()))continue;
            long weight=a?e.getLong("weight"):1;add(totals,type,weight);
            if(e.getStackTrace()==null||e.getStackTrace().getFrames().isEmpty())continue;
            var fs=e.getStackTrace().getFrames();String top=method(fs.getFirst());boolean probe=false,guard=false,planner=false,route=false,path=false,goal=false,telemetry=false,chunk=false,parkour=false;String owner="none";
            for(var f:fs){String m=method(f);probe|=m.contains("CrossedNaturalPathProbe");guard|=m.contains("crossedNomad$")&&(m.contains("Scratch")||m.contains("Coordinate"));planner|=m.contains("CrossedTerrainPlanner");route|=m.contains("CrossedRouteWorldView")||m.contains("CrossedRoutePlanner");path|=m.contains("net.minecraft.entity.ai.pathing");goal|=m.contains("CrossedTraversalGoal");telemetry|=m.contains("W11Perf");chunk|=m.contains("Chunk")||m.contains("chunk");parkour|=m.contains("AutonomousParkourPlanner");if(owner.equals("none")&&m.contains("com.branrod.crossednomad"))owner=m;}
            String group=probe?"native probe":planner?"terrain planner":route?"route planner/view":path?"other vanilla path":telemetry?"telemetry":goal?"other goal":chunk?"other chunk":"other";
            long epoch=e.getStartTime().toEpochMilli(); int phase=0; for(int i=120;i<480;i+=120){if(epoch>Long.parseLong(rows.get(i).split(",")[3]))phase++;}
            boolean sprint=fs.stream().map(NativeScratchProfileAudit::method).anyMatch(m->m.endsWith(".updateStraightSprint")||m.endsWith(".hasCertifiedLevelGroundCorridorTo")||m.endsWith(".isPhase3ASafeFastGround")||m.endsWith(".isPhase3ADirectPlayerBearingAllowed"));
            if(sprint){if(a)add(sprintAlloc,e.getClass("objectClass").getName()+" | "+top+" | "+owner,weight);if(x)add(sprintCpu,top+" | "+owner,1);}
            if(a&&probe&&e.getClass("objectClass").getName().contains("CallbackInfoReturnable"))add(callbackPhase,phase+" | "+top,weight);
            String stack=fs.stream().limit(10).map(f->method(f)+":"+f.getLineNumber()+":"+f.getBytecodeIndex()+":"+f.getType()).reduce((u,v)->u+" <- "+v).orElse("");
            if(a){String cls=e.getClass("objectClass").getName();add(alloc,cls,weight);add(allocationGroups,group,weight);add(allocationSites,group+" | "+cls+" | "+top+" | "+owner,weight);add(phaseAllocationGroups,phase+" | "+group,weight);if(parkour){add(parkourAlloc,cls+" | "+top+" | "+owner,weight);if(cls.contains("BlockPos")&&(owner.contains("prepareExpansion")||owner.contains("firstHorizontalStep")||owner.contains("firstGapStep")))add(parkourCoordinates,cls+" | "+top+" | "+owner,weight);}if(probe){add(probeAlloc,cls,weight);add(allocSite,cls+" | "+top,weight);if(cls.contains("CallbackInfoReturnable")||cls.contains("LandPathNodeMaker$$Lambda"))add(focusAllocStacks,cls+" | "+stack,weight);}continue;}
            add(n?nativeLeaf:leaf,top,1);if(n){add(nativeGroups,group,1);continue;}
            add(groups,group,1);add(phaseGroups,phase+" | "+group,1);if(parkour)add(parkourCpu,top+" | "+owner,1);
            if(probe){add(probeLeaf,top,1);if(top.contains("PathContext")||top.contains("LandPathNodeTypesRegistry")||top.contains("IdentityHashMap"))add(focusCpuStacks,stack,1);}if(guard)add(guardLeaf,top,1);
        }}
        show("SERVER EVENT",totals,10);show("CPU GROUP EXCLUSIVE",groups,20);show("CPU LEAF",leaf,35);show("PROBE CPU LEAF",probeLeaf,35);show("SCRATCH FRAME INCLUSIVE CPU",guardLeaf,25);show("NATIVE LEAF",nativeLeaf,20);show("NATIVE GROUP",nativeGroups,20);show("ALL SERVER ALLOC CLASSES",alloc,30);show("PROBE ALLOC CLASSES",probeAlloc,25);show("PROBE ALLOC SITES",allocSite,25);show("ALLOCATION GROUP",allocationGroups,20);show("ALLOCATION SITES",allocationSites,50);show("PHASE EXECUTION GROUP",phaseGroups,50);show("PHASE ALLOCATION GROUP",phaseAllocationGroups,50);show("GC",gc,10);show("COMPILATION",comp,10);show("THREAD CPU",threadCpu,20);show("FOCUS ALLOCATION STACKS",focusAllocStacks,15);show("FOCUS CPU STACKS",focusCpuStacks,15);show("FOCUS COMPILATION",focusCompilation,35);show("FOCUS DEOPT",focusDeopt,35);
        show("PARKOUR ALLOCATION SITES",parkourAlloc,40);show("PARKOUR TARGET COORDINATE SITES",parkourCoordinates,30);show("PARKOUR CPU SITES",parkourCpu,30);
        show("SPRINT STACK INCLUSIVE ALLOCATION",sprintAlloc,30);show("SPRINT STACK INCLUSIVE CPU",sprintCpu,30);show("PROBE CALLBACK ALLOCATION BY PHASE",callbackPhase,30);
    }
}
