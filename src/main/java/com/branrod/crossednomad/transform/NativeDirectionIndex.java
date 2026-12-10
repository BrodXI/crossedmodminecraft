package com.branrod.crossednomad.transform;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Replace only the two non-escaping native horizontal iterator loop headers.
 * The original native array is captured separately by each loop; no copies,
 * shared cursor, direction constants, or callback/body changes. */
public final class NativeDirectionIndex implements Opcodes {
    static final String ACCESS="com/branrod/crossednomad/mixin/NativeDirectionArrayAccess";
    static final String GET="crossed$getNativeFacingArray";
    private NativeDirectionIndex(){}
    public record Names(String maker,String node,String type,String direction,String successors,String horizontal,String facing) {
        public static Names named(){return new Names("net/minecraft/entity/ai/pathing/LandPathNodeMaker",
            "net/minecraft/entity/ai/pathing/PathNode","net/minecraft/util/math/Direction$Type",
            "net/minecraft/util/math/Direction","getSuccessors","HORIZONTAL","facingArray");}
        String array(){return "[L"+direction+";";}
        String desc(){return "([L"+node+";L"+node+";)I";}
    }
    static List<AbstractInsnNode> code(MethodNode m){
        List<AbstractInsnNode> a=new ArrayList<>();for(AbstractInsnNode i:m.instructions)if(i.getOpcode()>=0)a.add(i);return a;
    }
    static MethodNode method(ClassNode c,String name,String desc){
        var a=c.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).toList();
        return a.size()==1?a.getFirst():null;
    }
    static AbstractInsnNode nextCode(AbstractInsnNode i){while(i!=null&&i.getOpcode()<0)i=i.getNext();return i;}
    private static boolean call(AbstractInsnNode i,int op,String owner,String name,String desc,boolean itf){
        return i instanceof MethodInsnNode m&&m.getOpcode()==op&&m.owner.equals(owner)&&m.name.equals(name)&&m.desc.equals(desc)&&m.itf==itf;
    }
    private static boolean var(AbstractInsnNode i,int op,int index){return i instanceof VarInsnNode v&&v.getOpcode()==op&&v.var==index;}
    private static boolean field(AbstractInsnNode i,int op,String owner,String name,String desc){
        return i instanceof FieldInsnNode f&&f.getOpcode()==op&&f.owner.equals(owner)&&f.name.equals(name)&&f.desc.equals(desc);
    }
    public static boolean nativeTypeMatches(ClassNode type,Names n){
        if(!type.name.equals(n.type)||(type.access&(ACC_FINAL|ACC_ENUM))!=(ACC_FINAL|ACC_ENUM))return false;
        if(type.fields.stream().filter(f->f.name.equals(n.facing)&&f.desc.equals(n.array())
                &&(f.access&(ACC_PRIVATE|ACC_FINAL|ACC_STATIC))==(ACC_PRIVATE|ACC_FINAL)).count()!=1)return false;
        if(type.fields.stream().filter(f->f.name.equals(n.horizontal)&&f.desc.equals("L"+n.type+";")
                &&(f.access&(ACC_PUBLIC|ACC_STATIC|ACC_FINAL))==(ACC_PUBLIC|ACC_STATIC|ACC_FINAL)).count()!=1)return false;
        MethodNode m=method(type,"iterator","()Ljava/util/Iterator;");
        if(m==null||!m.tryCatchBlocks.isEmpty()||(m.access&(ACC_PUBLIC|ACC_STATIC|ACC_SYNCHRONIZED|ACC_NATIVE|ACC_ABSTRACT))!=ACC_PUBLIC)return false;
        var c=code(m);
        return c.size()==4&&var(c.get(0),ALOAD,0)&&field(c.get(1),GETFIELD,n.type,n.facing,n.array())
                &&call(c.get(2),INVOKESTATIC,"com/google/common/collect/Iterators","forArray",
                    "([Ljava/lang/Object;)Lcom/google/common/collect/UnmodifiableIterator;",false)&&c.get(3).getOpcode()==ARETURN;
    }
    // The pinned Guava iterator delegates to a zero-offset, full-array
    // ArrayItr. Validate its actual bytecode before changing the native caller.
    public static boolean guavaMatches(ClassNode factory,ClassNode arrayItr,ClassNode indexed){
        String root="com/google/common/collect/", arrayClass=root+"Iterators$ArrayItr", indexedClass=root+"AbstractIndexedListIterator";
        if(!factory.name.equals(root+"Iterators")||!arrayItr.name.equals(arrayClass)
                ||!indexed.name.equals(indexedClass)||!indexedClass.equals(arrayItr.superName)
                ||(arrayItr.access&ACC_FINAL)==0)return false;
        MethodNode f=method(factory,"forArray","([Ljava/lang/Object;)L"+root+"UnmodifiableIterator;");
        MethodNode range=method(factory,"forArray","([Ljava/lang/Object;III)L"+root+"UnmodifiableListIterator;");
        MethodNode get=method(arrayItr,"get","(I)Ljava/lang/Object;");
        MethodNode has=method(indexed,"hasNext","()Z");
        MethodNode next=method(indexed,"next","()Ljava/lang/Object;");
        if(f==null||range==null||get==null||has==null||next==null
                ||!f.tryCatchBlocks.isEmpty()||!range.tryCatchBlocks.isEmpty()||!get.tryCatchBlocks.isEmpty()
                ||!has.tryCatchBlocks.isEmpty()||!next.tryCatchBlocks.isEmpty()
                ||(has.access&ACC_FINAL)==0||(next.access&ACC_FINAL)==0)return false;
        var a=code(f);var g=code(get);var h=code(has);
        if(a.size()!=7||!var(a.get(0),ALOAD,0)||a.get(1).getOpcode()!=ICONST_0
                ||!var(a.get(2),ALOAD,0)||a.get(3).getOpcode()!=ARRAYLENGTH||a.get(4).getOpcode()!=ICONST_0
                ||!call(a.get(5),INVOKESTATIC,factory.name,"forArray",range.desc,false)
                ||a.get(6).getOpcode()!=ARETURN)return false;
        if(g.size()!=8||!var(g.get(0),ALOAD,0)||!field(g.get(1),GETFIELD,arrayClass,"array","[Ljava/lang/Object;")
                ||!var(g.get(2),ALOAD,0)||!field(g.get(3),GETFIELD,arrayClass,"offset","I")
                ||!var(g.get(4),ILOAD,1)||g.get(5).getOpcode()!=IADD||g.get(6).getOpcode()!=AALOAD
                ||g.get(7).getOpcode()!=ARETURN)return false;
        if(h.size()!=9||!var(h.get(0),ALOAD,0)||!field(h.get(1),GETFIELD,indexedClass,"position","I")
                ||!var(h.get(2),ALOAD,0)||!field(h.get(3),GETFIELD,indexedClass,"size","I")
                ||!(h.get(4) instanceof JumpInsnNode exhausted)||exhausted.getOpcode()!=IF_ICMPGE
                ||nextCode(exhausted.label)!=h.get(7)||h.get(5).getOpcode()!=ICONST_1
                ||!(h.get(6) instanceof JumpInsnNode done)||done.getOpcode()!=GOTO||nextCode(done.label)!=h.get(8)
                ||h.get(7).getOpcode()!=ICONST_0||h.get(8).getOpcode()!=IRETURN)return false;
        var x=code(next);
        if(x.size()!=17||!var(x.get(0),ALOAD,0)||!call(x.get(1),INVOKEVIRTUAL,indexedClass,"hasNext","()Z",false)
                ||!(x.get(2) instanceof JumpInsnNode available)||available.getOpcode()!=IFNE
                ||nextCode(available.label)!=x.get(7)
                ||!(x.get(3) instanceof TypeInsnNode fail)||fail.getOpcode()!=NEW||!fail.desc.equals("java/util/NoSuchElementException")
                ||x.get(4).getOpcode()!=DUP||!call(x.get(5),INVOKESPECIAL,"java/util/NoSuchElementException","<init>","()V",false)
                ||x.get(6).getOpcode()!=ATHROW||!var(x.get(7),ALOAD,0)||!var(x.get(8),ALOAD,0)
                ||x.get(9).getOpcode()!=DUP||!field(x.get(10),GETFIELD,indexedClass,"position","I")
                ||x.get(11).getOpcode()!=DUP_X1||x.get(12).getOpcode()!=ICONST_1||x.get(13).getOpcode()!=IADD
                ||!field(x.get(14),PUTFIELD,indexedClass,"position","I")
                ||!call(x.get(15),INVOKEVIRTUAL,indexedClass,"get","(I)Ljava/lang/Object;",false)
                ||x.get(16).getOpcode()!=ARETURN)return false;
        return true;
    }
    private record Loop(int start,int exit,JumpInsnNode branch,JumpInsnNode back){}
    public static boolean apply(ClassNode maker,ClassNode type,Names n){
        if(!maker.name.equals(n.maker)||!nativeTypeMatches(type,n))return false;
        MethodNode m=method(maker,n.successors,n.desc());
        if(m==null||!m.tryCatchBlocks.isEmpty()||m.maxLocals!=13
                ||(m.access&(ACC_PUBLIC|ACC_STATIC|ACC_NATIVE|ACC_ABSTRACT|ACC_SYNCHRONIZED))!=ACC_PUBLIC)return false;
        var c=code(m);var loops=new ArrayList<Loop>();
        // Match exactly both original loop headers and backward edges before
        // changing anything. Local 9 is used solely by these two iterators.
        for(int i=0;i<c.size();i++){
            if(!field(c.get(i),GETSTATIC,n.type,n.horizontal,"L"+n.type+";"))continue;
            if(i+9>=c.size()||!call(c.get(i+1),INVOKEVIRTUAL,n.type,"iterator","()Ljava/util/Iterator;",false)
                ||!var(c.get(i+2),ASTORE,9)||!var(c.get(i+3),ALOAD,9)
                ||!call(c.get(i+4),INVOKEINTERFACE,"java/util/Iterator","hasNext","()Z",true)
                ||!(c.get(i+5) instanceof JumpInsnNode branch)||branch.getOpcode()!=IFEQ
                ||!var(c.get(i+6),ALOAD,9)
                ||!call(c.get(i+7),INVOKEINTERFACE,"java/util/Iterator","next","()Ljava/lang/Object;",true)
                ||!(c.get(i+8) instanceof TypeInsnNode cast)||cast.getOpcode()!=CHECKCAST||!cast.desc.equals(n.direction)
                ||!var(c.get(i+9),ASTORE,10))return false;
            int end=c.indexOf(nextCode(branch.label));
            if(end<=i+10||!(c.get(end-1) instanceof JumpInsnNode back)||back.getOpcode()!=GOTO
                ||nextCode(back.label)!=c.get(i+3))return false;
            loops.add(new Loop(i,end,branch,back));
        }
        if(loops.size()!=2||loops.get(0).exit!=loops.get(1).start)return false;
        Loop last=loops.get(1);
        if(last.exit+2!=c.size()||!var(c.get(last.exit),ILOAD,3)||c.get(last.exit+1).getOpcode()!=IRETURN)return false;
        long local9=c.stream().filter(i->i instanceof VarInsnNode v&&v.var==9||i instanceof IincInsnNode inc&&inc.var==9).count();
        if(local9!=6)return false;
        for(Loop loop:loops){
            // Ensure no extra control-flow entry into the replaced header,
            // and no unexpected use of the old iterator anywhere.
            for(AbstractInsnNode insn:c){
                if(insn instanceof JumpInsnNode j){
                    int target=c.indexOf(nextCode(j.label));
                    if(target>loop.start&&target<=loop.start+9&&j!=loop.back)return false;
                }else if(insn instanceof TableSwitchInsnNode||insn instanceof LookupSwitchInsnNode)return false;
            }
        }

        for(Loop loop:loops){
            int i=loop.start;
            InsnList init=new InsnList();
            init.add(new TypeInsnNode(CHECKCAST,ACCESS));
            init.add(new MethodInsnNode(INVOKEINTERFACE,ACCESS,GET,"()"+n.array(),true));
            m.instructions.insertBefore(c.get(i+1),init);m.instructions.remove(c.get(i+1));
            InsnList reset=new InsnList();reset.add(new InsnNode(ICONST_0));reset.add(new VarInsnNode(ISTORE,13));
            m.instructions.insert(c.get(i+2),reset);
            InsnList condition=new InsnList();condition.add(new VarInsnNode(ILOAD,13));
            condition.add(new VarInsnNode(ALOAD,9));condition.add(new InsnNode(ARRAYLENGTH));
            m.instructions.insertBefore(c.get(i+3),condition);
            m.instructions.remove(c.get(i+3));m.instructions.remove(c.get(i+4));
            loop.branch.setOpcode(IF_ICMPGE);
            InsnList next=new InsnList();next.add(new VarInsnNode(ALOAD,9));next.add(new VarInsnNode(ILOAD,13));
            next.add(new IincInsnNode(13,1));next.add(new InsnNode(AALOAD));
            m.instructions.insertBefore(c.get(i+6),next);
            for(int k=6;k<=8;k++)m.instructions.remove(c.get(i+k));
        }
        // Mixin TreeTransformer writes COMPUTE_MAXS | COMPUTE_FRAMES.
        // Old iterator-typed stack frames must not survive the new array local.
        for(AbstractInsnNode i:m.instructions.toArray())if(i instanceof FrameNode)m.instructions.remove(i);
        if(m.localVariables!=null)m.localVariables.removeIf(v->v.index==9);
        m.maxLocals=14;m.maxStack=Math.max(m.maxStack,3);
        return true;
    }
}
