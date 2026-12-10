import java.nio.file.Path;
import java.util.*;
import jdk.jfr.consumer.*;

public final class FlatCollisionSiteAudit {
    static String method(RecordedFrame frame) {
        return frame.getMethod().getType().getName()+"."+frame.getMethod().getName();
    }
    static String location(RecordedFrame frame) {
        return method(frame).replaceAll("(?<=\\$\\$Lambda)\\.0x[0-9a-fA-F]+","._generated")
            +":"+frame.getLineNumber()+"@"+frame.getBytecodeIndex();
    }
    static void add(Map<String,Long> map, String key, long amount) {
        map.merge(key,amount,Long::sum);
    }
    static void print(String label, Map<String,Long> map) {
        map.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()
            .thenComparing(Map.Entry.comparingByKey())).forEach(e->
                System.out.println(label+"\t"+e.getValue()+"\t"+e.getKey()));
    }
    public static void main(String[] args) throws Exception {
        long first=Long.parseLong(args[1]),last=Long.parseLong(args[2]);
        long samples=0,routeOwner=0,collisionLeaf=0;
        Map<String,Long> cpu=new HashMap<>(),allocation=new HashMap<>(),counts=new HashMap<>(),sites=new HashMap<>();
        final String route="com.branrod.crossednomad.entity.ai.CrossedRouteWorldView.checkWalkEdge";
        final String collision="net.minecraft.world.BlockCollisionSpliterator.computeNext";
        try(var recording=new RecordingFile(Path.of(args[0]))) {
            while(recording.hasMoreEvents()) {
                var event=recording.readEvent();
                String kind=event.getEventType().getName();
                boolean execution=kind.equals("jdk.ExecutionSample");
                if(!execution&&!kind.equals("jdk.ObjectAllocationSample")) continue;
                long millis=event.getStartTime().toEpochMilli();
                if(millis<first||millis>last)continue;
                var thread=execution?event.getThread("sampledThread"):event.getThread("eventThread");
                if(thread==null||!thread.getJavaName().equals("Server thread"))continue;
                var trace=event.getStackTrace();
                if(trace==null||trace.getFrames().isEmpty())continue;
                var frames=trace.getFrames().stream().filter(f->f.getMethod()!=null&&f.getMethod().getType()!=null).toList();
                if(frames.isEmpty())continue;
                var names=frames.stream().map(FlatCollisionSiteAudit::method).toList();
                String owner=names.stream().filter(n->n.startsWith("com.branrod.crossednomad.")).findFirst().orElse("other");
                boolean routeStack=names.contains(route);
                boolean collisionStack=names.contains(collision);
                boolean directStack=names.stream().anyMatch(n->n.endsWith("CrossedGroundMoveControl.directGroundBearing"));
                if(execution){
                    samples++;
                    if(owner.equals(route))routeOwner++;
                    if(names.getFirst().equals(collision))collisionLeaf++;
                }
                if(!routeStack&&!collisionStack&&!directStack)continue;
                String full=String.join(" <- ",frames.stream().map(FlatCollisionSiteAudit::location).toList());
                String leaf=location(frames.getFirst());
                String routeSite=frames.stream().filter(f->method(f).equals(route)).map(FlatCollisionSiteAudit::location).findFirst().orElse("none");
                String caller=frames.stream().filter(f->method(f).endsWith("CrossedRouteWorldView.neighbors")||method(f).endsWith("CrossedRouteWorldView.stillValid")||method(f).endsWith("CrossedGroundMoveControl.tick")).map(FlatCollisionSiteAudit::location).findFirst().orElse("none");
                if(execution){
                    add(cpu,owner+"\t"+full,1);
                    add(sites,"route="+routeSite+"\towner="+owner+"\tleaf="+leaf+"\tcaller="+caller,1);
                    if(routeStack)add(counts,"ROUTE_SITE "+routeSite,1);
                    if(routeStack&&collisionStack)add(counts,"ROUTE_COLLISION_SITE "+routeSite,1);
                    if(directStack)add(counts,"DIRECT_CALLER "+caller,1);
                    if(collisionStack)add(counts,"COLLISION_OWNER "+owner,1);
                }else{
                    long weight=event.getLong("weight");
                    if(weight<0)continue;
                    var type=event.getClass("objectClass");
                    add(allocation,(type==null?"unknown":type.getName())+"\t"+owner+"\t"+full,weight);
                }
            }
        }
        if(samples!=875||routeOwner!=141||collisionLeaf!=146)throw new IllegalStateException("Original sample census differs");
        System.out.println("FLAT_COLLISION_CENSUS samples="+samples+" routeOwner="+routeOwner+" collisionLeaf="+collisionLeaf);
        print("SITE_COUNT",counts);
        print("CPU_SITE",sites);
        print("CPU_STACK",cpu);
        print("ALLOCATION_CLASS_STACK",allocation);
    }
}
