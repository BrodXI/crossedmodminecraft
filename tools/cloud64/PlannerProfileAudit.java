import java.nio.file.Path;
import java.util.*;
import jdk.jfr.consumer.*;

/** Streaming JFR analysis, never launches Minecraft or Gradle. */
class PlannerProfileAudit {
    static void add(Map<String,Long> map,String key,long value) { map.merge(key,value,Long::sum); }
    static void print(String name, Map<String,Long> map) {
        System.out.println(name+" TOTAL "+map.values().stream().mapToLong(Long::longValue).sum());
        map.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(45)
            .forEach(e->System.out.println(e.getValue()+" | "+e.getKey()));
    }
    static String frame(RecordedFrame f) {
        RecordedMethod m=f.getMethod();return m.getType().getName()+"."+m.getName()+":"+f.getLineNumber();
    }
    public static void main(String[] args) throws Exception {
        Map<String,Long> totals=new HashMap<>(), allocation=new HashMap<>(), cpu=new HashMap<>(), nativeAlloc=new HashMap<>(), nativeCpu=new HashMap<>(), envelope=new HashMap<>();
        try (RecordingFile f=new RecordingFile(Path.of(args[0]))) {
            while(f.hasMoreEvents()) {
                RecordedEvent e=f.readEvent();String type=e.getEventType().getName();
                boolean isAlloc=type.equals("jdk.ObjectAllocationSample");
                if(!isAlloc&&!type.equals("jdk.ExecutionSample"))continue;
                RecordedThread t=isAlloc?e.getThread():e.getThread("sampledThread");
                if(t==null||!"Server thread".equals(t.getJavaName()))continue;
                long weight=isAlloc?e.getLong("weight"):1;add(totals,type,weight);
                if(e.getStackTrace()==null)continue;
                List<RecordedFrame> frames=e.getStackTrace().getFrames();if(frames.isEmpty())continue;
                String owner=null,excluded="none";boolean probe=false,descent=false;
                for(RecordedFrame fr:frames){String s=frame(fr);if(owner==null&&s.contains("CrossedTerrainPlanner"))owner=s;
                    if(s.contains("hasClearTransitionEnvelope")||s.contains("clearDescentEnvelope"))descent=true;
                    if(s.contains("CrossedNaturalPathProbe")){probe=true;excluded=s;}else if(excluded.equals("none")&&s.contains("CrossedRouteWorldView"))excluded=s;}
                if(owner==null)continue;
                String cls=isAlloc?e.getClass("objectClass").getName():"CPU";
                if(descent&&isAlloc)add(envelope,cls,weight);
                add(probe?(isAlloc?nativeAlloc:nativeCpu):(isAlloc?allocation:cpu),cls+" | "+frame(frames.getFirst())+" | "+owner+" | "+excluded,weight);
            }
        }
        print("SERVER",totals);print("PLANNER NONNATIVE ALLOCATION",allocation);print("PLANNER NONNATIVE CPU",cpu);print("PLANNER NATIVE ALLOCATION",nativeAlloc);print("PLANNER NATIVE CPU",nativeCpu);print("ENVELOPE ALLOCATION",envelope);
    }
}
