package canopydiag;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Optional bounded read-only capture; file written only at shutdown. */
public final class Receipt {
    static final String DEST=System.getProperty("crossed.canopy.receipt.path","");
    static final String RUNNER=System.getProperty("crossed.canopy.receipt.runner","");
    static final boolean ENABLED=!DEST.isEmpty()&&RUNNER.matches("FSC[235]Runner");
    static final Pattern COMMAND=Pattern.compile("player "+RUNNER+" (?:stop|move forward|look 0 [-+]?\\d+(?:\\.\\d+)?|jump|sprint)");
    static final int LIMIT=50000;
    static final ArrayList<String> rows=new ArrayList<>();
    static final Map<String,AccessibleObject> access=new HashMap<>();
    static Thread owner;
    static UUID identity;
    static long sequence,serial;
    static Object pending,activePack,motion;
    static String pendingCommand;
    static boolean invalid, rejectedReported, boundReported;
    static String gate="unentered", rawName="<unread>", member="<none>";
    // Exactly one first rejection, successful binding and fatal gate per process.
    // Never print command context, object toString(), arbitrary exception messages or secrets.
    static String safeName(Object value){
        return value instanceof String n && n.matches("[A-Za-z0-9_]{1,16}") ? n : "<not-a-player-name>";
    }
    static boolean reject(String reason){
        if(!rejectedReported){
            rejectedReported=true;
            System.err.println("CANOPY_RECEIPT_FIRST_REJECT gate="+reason+" raw_name="+rawName);
        }
        return false;
    }
    static void failed(Throwable error){
        StringBuilder chain=new StringBuilder();
        for(Throwable t=error;t!=null&&chain.length()<360; t=t.getCause()){
            if(chain.length()>0)chain.append("->");
            chain.append(t.getClass().getName());
            if(t.getCause()==t)break;
        }
        System.err.println("CANOPY_RECEIPT_FIRST_FAILURE gate="+gate+" raw_name="+rawName
            +" member="+member+" exception="+chain);
    }
    static int updates,motions;
    static {if(ENABLED)Runtime.getRuntime().addShutdownHook(new Thread(Receipt::flush,"canopy-receipt-close"));}
    static Object call(Object o,String...names)throws Exception {
        String key=o.getClass().getName()+":"+names[0]+"()";
        member=key;
        Method m=(Method)access.get(key);
        if(m==null){
            for(String n:names)try{m=o.getClass().getMethod(n);break;}catch(NoSuchMethodException ignored){}
            if(m==null)throw new NoSuchMethodException(key);
            m.setAccessible(true);access.put(key,m);
        }
        return m.invoke(o);
    }
    static Object field(Object o,String...names)throws Exception {
        String key=o.getClass().getName()+":"+names[0];
        member=key;
        Field f=(Field)access.get(key);
        if(f==null){
            outer:for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())for(String n:names)
                try{f=c.getDeclaredField(n);break outer;}catch(NoSuchFieldException ignored){}
            if(f==null)throw new NoSuchFieldException(key);
            f.setAccessible(true);access.put(key,f);
        }
        return f.get(o);
    }
    static Object player(Object pack)throws Exception{return field(pack,"player");}
    static boolean target(Object p)throws Exception {
        gate="fake_player_class";rawName="<unread>";
        if(!p.getClass().getName().equals("carpet.patches.EntityPlayerMPFake"))return reject(gate);
        gate="profile_name";
        Object name=call(call(p,"getGameProfile","method_7334"),"getName");
        rawName=safeName(name);
        if(!(name instanceof String actual)||!RUNNER.equalsIgnoreCase(actual))return reject(gate);
        gate="survival_mode";
        Object mode=call(field(p,"interactionManager","field_13974"),"getGameMode","method_14257");
        if(!(mode instanceof Enum<?> e)||!e.name().equals("SURVIVAL"))throw new IllegalStateException("runner not Survival");
        gate="exact_uuid";
        UUID id=(UUID)call(p,"getUuid","method_5667");
        if(id==null)throw new IllegalStateException("runner UUID missing");
        if(identity==null)identity=id;
        if(!identity.equals(id))throw new IllegalStateException("runner UUID changed");
        gate="server_thread";
        if(owner==null)owner=Thread.currentThread();
        if(owner!=Thread.currentThread())throw new IllegalStateException("server thread changed");
        if(!boundReported){
            boundReported=true;
            System.err.println("CANOPY_RECEIPT_IDENTITY_BOUND raw_name="+rawName+" uuid="+identity+" survival=true");
        }
        return true;
    }
    static String packState(Object pack)throws Exception {
        if(pack==null)return "-";
        Map<?,?> actions=(Map<?,?>)field(pack,"actions");
        boolean jump=actions.keySet().stream().anyMatch(k->k instanceof Enum<?> e&&e.name().equals("JUMP"));
        return field(pack,"forward")+"\t"+field(pack,"strafing")+"\t"+field(pack,"sprinting")+"\t"+field(pack,"sneaking")+"\t"+jump;
    }
    static String state(Object p)throws Exception {
        Object world=call(p,"getWorld","method_37908"),vel=call(p,"getVelocity","method_18798");
        return call(world,"getTime","method_8510")+"\t"+call(p,"getX","method_23317")+"\t"+call(p,"getY","method_23318")+"\t"+call(p,"getZ","method_23321")+"\t"
            +call(vel,"getX","method_10216")+"\t"+call(vel,"getY","method_10214")+"\t"+call(vel,"getZ","method_10215")+"\t"
            +call(p,"getYaw","method_36454")+"\t"+call(p,"getPitch","method_36455")+"\t"+call(p,"isOnGround","method_24828")+"\t"
            +field(p,"horizontalCollision","field_5976")+"\t"+field(p,"verticalCollision","field_5992")+"\t"
            +field(p,"forwardSpeed","field_6250")+"\t"+field(p,"sidewaysSpeed","field_6212");
    }
    static void row(String event,Object p,Object pack,String cmd)throws Exception {
        gate="row_"+event;member="<none>";
        if(rows.size()>=LIMIT)throw new IllegalStateException("receipt overflow");
        rows.add(sequence+++"\t"+serial+"\t"+identity+"\t"+event+"\t"+state(p)+"\t"+packState(pack)+"\t"+cmd);
    }
    interface Read{void run()throws Exception;}
    static void guarded(Read r){if(!ENABLED||invalid)return;gate="hook_entry";member="<none>";try{r.run();}catch(Exception|LinkageError e){invalid=true;failed(e);}}
    public static void commandEnter(Object pack,Object context){guarded(()->{
        Object p=player(pack);if(!target(p))return;
        gate="command_input";
        String cmd=(String)call(context,"getInput");
        if(!COMMAND.matcher(cmd).matches())return;
        if(pending!=null)throw new IllegalStateException("nested target command");
        pending=pack;pendingCommand=cmd;serial++;row("command_enter",p,pack,cmd);
    });}
    public static void commandExit(){guarded(()->{
        if(pending==null)return;
        Object p=player(pending);
        if(!target(p))throw new IllegalStateException("pending command runner identity lost");
        row("command_exit",p,pending,pendingCommand);pending=null;pendingCommand=null;
    });}
    public static void packEnter(Object pack){guarded(()->{
        Object p=player(pack);if(!target(p))return;
        if(activePack!=null)throw new IllegalStateException("nested update");
        activePack=pack;row("pack_enter",p,pack,"-");
    });}
    public static void packExit(Object pack){guarded(()->{
        Object p=player(pack);if(!target(p))return;
        if(activePack!=pack)throw new IllegalStateException("unpaired update");
        row("pack_exit",p,pack,"-");updates++;activePack=null;
    });}
    static void jump(String event,Object p){guarded(()->{
        if(!target(p))return;
        if(activePack==null||player(activePack)!=p)throw new IllegalStateException("jump outside update");
        row(event,p,activePack,"-");
    });}
    public static void jumpEnter(Object p){jump("jump_enter",p);}
    public static void jumpExit(Object p){jump("jump_exit",p);}
    public static void takeoffEnter(Object p){jump("takeoff_enter",p);}
    public static void takeoffExit(Object p){jump("takeoff_exit",p);}
    public static void motionEnter(Object p){guarded(()->{
        if(!target(p))return;if(motion!=null)throw new IllegalStateException("nested motion");
        motion=p;row("motion_enter",p,null,"-");
    });}
    public static void motionExit(Object p){guarded(()->{
        if(!target(p))return;if(motion!=p)throw new IllegalStateException("unpaired motion");
        row("motion_exit",p,null,"-");motions++;motion=null;
    });}
    static void flush(){
        boolean complete=!invalid&&identity!=null&&pending==null&&activePack==null&&motion==null&&serial>0&&updates>0&&motions>0;
        try{
            ArrayList<String> output=new ArrayList<>(rows.size()+2);
            output.add("CANOPY_SERVER_RECEIPT_V1\t"+RUNNER+"\t"+identity+"\t"+complete);
            output.addAll(rows);output.add("CLOSED\t"+rows.size()+"\t"+serial+"\t"+updates+"\t"+motions);
            Files.write(Path.of(DEST),output,StandardOpenOption.CREATE_NEW);
        }catch(Exception e){System.err.println("CANOPY_RECEIPT_INVALID flush failed: "+e.getClass().getSimpleName());}
    }
}
