package canopydiag;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import jdk.internal.org.objectweb.asm.*;

/** Derive a diagnostic copy of the exact intermediary jar; never edit the input. */
public final class Overlay implements Opcodes {
    static final String PACK="carpet/helpers/EntityPlayerActionPack", CMD="carpet/commands/PlayerCommand",
        JUMP=PACK+"$ActionType$3", FAKE="carpet/patches/EntityPlayerMPFake", REC="canopydiag/Receipt";
    static final String OBJ="(Ljava/lang/Object;)V", TWO="(Ljava/lang/Object;Ljava/lang/Object;)V";
    static final Map<String,Integer> counts=new TreeMap<>();
    static final Set<String> TARGETS=Set.of(PACK,CMD,JUMP,FAKE);
    static byte[] transform(String owner,byte[] bytes) {
        ClassReader reader=new ClassReader(bytes);
        ClassWriter writer=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(ASM8,writer) {
            @Override public MethodVisitor visitMethod(int access,String name,String desc,String sig,String[] exceptions) {
                MethodVisitor mv=super.visitMethod(access,name,desc,sig,exceptions);
                boolean command=owner.equals(CMD)&&name.equals("manipulate")&&desc.equals("(Lcom/mojang/brigadier/context/CommandContext;Ljava/util/function/Consumer;)I");
                boolean update=owner.equals(PACK)&&name.equals("onUpdate")&&desc.equals("()V");
                boolean jump=owner.equals(JUMP)&&name.equals("execute")&&desc.equals("(Lnet/minecraft/class_3222;Lcarpet/helpers/EntityPlayerActionPack$Action;)Z");
                boolean motion=owner.equals(FAKE)&&name.equals("method_5773")&&desc.equals("()V");
                if(!(command||update||jump||motion))return mv;
                return new MethodVisitor(ASM8,mv) {
                    void hook(String method,String descriptor) {
                        super.visitMethodInsn(INVOKESTATIC,REC,method,descriptor,false);
                        counts.merge(method,1,Integer::sum);
                    }
                    void one(String method,int local) {super.visitVarInsn(ALOAD,local);hook(method,OBJ);}
                    @Override public void visitCode() {
                        super.visitCode();
                        if(update)one("packEnter",0);
                        if(jump)one("jumpEnter",1);
                        if(motion)one("motionEnter",0);
                    }
                    @Override public void visitMethodInsn(int op,String o,String n,String d,boolean itf) {
                        boolean accept=command&&op==INVOKEINTERFACE&&o.equals("java/util/function/Consumer")&&n.equals("accept")&&d.equals("(Ljava/lang/Object;)V");
                        boolean takeoff=jump&&op==INVOKEVIRTUAL&&o.equals("net/minecraft/class_3222")&&n.equals("method_6043")&&d.equals("()V");
                        // Keep original [consumer, pack] operands and command context.
                        if(accept){super.visitInsn(DUP);super.visitVarInsn(ALOAD,0);hook("commandEnter",TWO);}
                        if(takeoff)one("takeoffEnter",1);
                        super.visitMethodInsn(op,o,n,d,itf);
                        if(accept)hook("commandExit","()V");
                        if(takeoff)one("takeoffExit",1);
                    }
                    @Override public void visitInsn(int op) {
                        if(op==RETURN&&update)one("packExit",0);
                        if(op==IRETURN&&jump)one("jumpExit",1);
                        if(op==RETURN&&motion)one("motionExit",0);
                        super.visitInsn(op);
                    }
                };
            }
        },0);
        return writer.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        Path input=Path.of(args[0]),output=Path.of(args[1]),classes=Path.of(args[2]);
        String expected="079fc8a4e073eb24b010ffcc588e59f93b984143e17d8ef19fbb0b6aff0f19d9";
        String digest=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input)));
        if(!expected.equals(digest))throw new IllegalArgumentException("Carpet hash mismatch");
        Set<String> found=new HashSet<>();
        try(ZipFile zip=new ZipFile(input.toFile());ZipOutputStream out=new ZipOutputStream(Files.newOutputStream(output,StandardOpenOption.CREATE_NEW))) {
            for(var entries=zip.entries();entries.hasMoreElements();) {
                ZipEntry e=entries.nextElement();String name=e.getName();
                if(name.startsWith("canopydiag/"))throw new IllegalStateException("existing diagnostic class");
                byte[] data=zip.getInputStream(e).readAllBytes();
                String owner=name.endsWith(".class")?name.substring(0,name.length()-6):"";
                if(TARGETS.contains(owner)){if(!found.add(owner))throw new IllegalStateException("duplicate class");data=transform(owner,data);}
                out.putNextEntry(new ZipEntry(name));out.write(data);out.closeEntry();
            }
            if(!found.equals(TARGETS))throw new IllegalStateException("missing target classes");
            for(String n:List.of("commandEnter","commandExit","packEnter","packExit","jumpEnter","jumpExit","takeoffEnter","takeoffExit","motionEnter","motionExit"))
                if(counts.getOrDefault(n,0)!=1)throw new IllegalStateException("unexpected hook count: "+n+" "+counts);
            try(var paths=Files.list(classes.resolve("canopydiag"))) {
                for(Path c:paths.filter(x->x.getFileName().toString().startsWith("Receipt")&&x.toString().endsWith(".class")).toList()){
                    out.putNextEntry(new ZipEntry("canopydiag/"+c.getFileName()));out.write(Files.readAllBytes(c));out.closeEntry();
                }
            }
        }
        System.out.println("EXACT_CARPET_OVERLAY_HOOKS "+counts);
    }
}
