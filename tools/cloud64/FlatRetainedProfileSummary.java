import java.nio.file.Path;
import java.util.*;
import jdk.jfr.consumer.*;

/** Streaming, bounded-memory read of an already recorded W11 JFR. */
public final class FlatRetainedProfileSummary {
    private static String normalize(String name) {
        return name.replaceAll("(?<=\\$\\$Lambda)\\.0x[0-9a-fA-F]+","._generated");
    }
    private static void add(Map<String,Long> target,String key,long amount) {
        target.merge(key,amount,Long::sum);
    }
    private static void print(String name,Map<String,Long> data,long denominator) {
        data.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()
            .thenComparing(Map.Entry.comparingByKey())).limit(40)
            .forEach(e->System.out.printf(Locale.ROOT,"%s\t%d\t%.3f%%\t%s%n",name,e.getValue(),
                denominator == 0 ? 0.0 : 100.0*e.getValue()/denominator,e.getKey()));
    }
    public static void main(String[] args) throws Exception {
        long first=Long.parseLong(args[1]),last=Long.parseLong(args[2]);
        long samples=0,weightTotal=0,allocationSamples=0;
        var inclusive=new HashMap<String,Long>();
        var leaf=new HashMap<String,Long>();
        var owners=new HashMap<String,Long>();
        var allocationOwners=new HashMap<String,Long>();
        var allocationTypes=new HashMap<String,Long>();
        var callbacks=new HashMap<String,Long>();
        var identityStacks=new HashMap<String,Long>();
        var categories=new HashMap<String,Long>();
        // Preserve original marginal counts and add independent class x stack
        // attribution. Normalize only generated JVM lambda identity suffixes.
        var typeStacks=new HashMap<String,Map<String,Long>>();
        var typeStackCounts=new HashMap<String,Map<String,Long>>();
        var nativeCpuStacks=new HashMap<String,Map<String,Long>>();
        var typeNativeWeights=new HashMap<String,Long>();
        var typeFreshWeights=new HashMap<String,Long>();
        try(var recording=new RecordingFile(Path.of(args[0]))) {
            while(recording.hasMoreEvents()) {
                var e=recording.readEvent();
                String type=e.getEventType().getName();
                boolean execution=type.equals("jdk.ExecutionSample");
                boolean allocation=type.equals("jdk.ObjectAllocationSample");
                if(!execution&&!allocation) continue;
                long millis=e.getStartTime().toEpochMilli();
                if(millis<first||millis>last) continue;
                RecordedThread thread=execution?e.getThread("sampledThread"):e.getThread("eventThread");
                if(thread==null||!"Server thread".equals(thread.getJavaName())) continue;
                RecordedStackTrace trace=e.getStackTrace();
                if(trace==null||trace.getFrames().isEmpty()) continue;
                List<String> names=new ArrayList<>();
                List<String> locations=new ArrayList<>();
                for(var frame:trace.getFrames()) {
                    var method=frame.getMethod();
                    if(method!=null&&method.getType()!=null) {
                        String name=method.getType().getName()+"."+method.getName();
                        names.add(name);
                        locations.add(normalize(name)+":"+frame.getLineNumber()+"@"+frame.getBytecodeIndex());
                    }
                }
                if(names.isEmpty())continue;
                String owner=names.stream().filter(n->n.startsWith("com.branrod.crossednomad.")).findFirst().orElse("other");
                if(execution){
                    samples++;
                    for(String name:new HashSet<>(names))add(inclusive,name,1);
                    add(leaf,names.getFirst(),1);
                    for (String site:List.of("PathNodeTypeCache.compute","LandPathNodeMaker.getFeetY",
                            "LandPathNodeMaker.getNodeType","VoxelShape.isEmpty",
                            "LandPathNodeMaker.method_57086")) {
                        if(names.stream().anyMatch(n->n.endsWith(site)))
                            add(nativeCpuStacks.computeIfAbsent(site,k->new HashMap<>()),
                                String.join(" <- ",locations.stream().limit(12).toList()),1);
                    }
                    if(names.getFirst().equals("java.util.IdentityHashMap.get"))add(identityStacks,String.join(" <- ",names.stream().limit(12).toList()),1);
                    add(owners,owner,1);
                    if(names.stream().anyMatch(n->n.contains("PathNodeNavigator")||n.contains("LandPathNodeMaker")))add(categories,"vanilla_path_search",1);
                    if(names.stream().anyMatch(n->n.contains("CrossedNaturalPathProbe")))add(categories,"fresh_natural_probe",1);
                    if(names.stream().anyMatch(n->n.contains("CrossedTerrainPlanner")))add(categories,"terrain_planner",1);
                    if(names.stream().anyMatch(n->n.contains("CrossedTraversalGoal")))add(categories,"traversal_goal",1);
                    if(names.stream().anyMatch(n->n.contains("CrossedTerrainCoordinator")))add(categories,"terrain_coordination",1);
                    if(names.stream().anyMatch(n->n.contains("CrossedMotionModel")))add(categories,"motion_model",1);
                }else{
                    long weight=e.getLong("weight");
                    if(weight<0)continue;
                    weightTotal+=weight;allocationSamples++;
                    add(allocationOwners,owner,weight);
                    RecordedClass cls=e.getClass("objectClass");
                    add(allocationTypes,cls==null?"unknown":cls.getName(),weight);
                    String allocType=cls==null?"unknown":normalize(cls.getName());
                    String stack=String.join(" <- ",locations.stream().limit(12).toList());
                    add(typeStacks.computeIfAbsent(allocType,k->new HashMap<>()),stack,weight);
                    add(typeStackCounts.computeIfAbsent(allocType,k->new HashMap<>()),stack,1);
                    if(names.stream().anyMatch(n->n.contains("PathNodeNavigator")||n.contains("LandPathNodeMaker")))
                        add(typeNativeWeights,allocType,weight);
                    if(names.stream().anyMatch(n->n.contains("CrossedNaturalPathProbe")))
                        add(typeFreshWeights,allocType,weight);
                    if(cls!=null&&cls.getName().endsWith("CallbackInfoReturnable"))add(callbacks,String.join(" <- ",names.stream().limit(12).toList()),weight);
                }
            }
        }
        if(samples==0)throw new IllegalStateException("No measured server execution samples");
        System.out.printf("JFR_WINDOW samples=%d allocation_samples=%d allocation_weight=%d first_ms=%d last_ms=%d%n",
            samples,allocationSamples,weightTotal,first,last);
        print("CATEGORY",categories,samples);
        print("INCLUSIVE",inclusive,samples);
        print("LEAF",leaf,samples);
        print("FIRST_MOD_FRAME",owners,samples);
        print("ALLOCATION_FIRST_MOD_FRAME",allocationOwners,weightTotal);
        print("ALLOCATION_TYPE",allocationTypes,weightTotal);
        print("CALLBACK_ALLOCATION_STACK",callbacks,weightTotal);
        print("IDENTITY_LOOKUP_STACK",identityStacks,samples);
        print("NATIVE_ALLOCATION_TYPE",typeNativeWeights,weightTotal);
        print("FRESH_ALLOCATION_TYPE",typeFreshWeights,weightTotal);
        final long total=weightTotal;
        // Complete weighted aggregation for the retained artifact, not only
        // the top types. Python retains full stdout and prints a bounded view.
        typeStacks.keySet().stream().sorted().forEach(type->{
            Map<String,Long> stacks=typeStacks.get(type);
            long subtotal=stacks.values().stream().mapToLong(Long::longValue).sum();
            System.out.printf(Locale.ROOT,"TYPE_TOTAL\t%s\t%d\t%d\t%d%n",type,subtotal,
                    typeNativeWeights.getOrDefault(type,0L),typeFreshWeights.getOrDefault(type,0L));
            stacks.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()
                    .thenComparing(Map.Entry.comparingByKey())).forEach(e->System.out.printf(Locale.ROOT,
                    "TYPE_STACK\t%s\t%d\t%d\t%.3f%%\t%.3f%%\t%s%n",type,e.getValue(),
                    typeStackCounts.get(type).get(e.getKey()),100.0*e.getValue()/subtotal,
                    total==0?0.0:100.0*e.getValue()/total,e.getKey()));
        });
        final long cpu=samples;
        nativeCpuStacks.forEach((site,stacks)->print("NATIVE_CPU_STACK "+site,stacks,cpu));
    }
}
