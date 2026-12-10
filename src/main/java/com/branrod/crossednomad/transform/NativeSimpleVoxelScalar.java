package com.branrod.crossednomad.transform;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Add a scalar override only to the exact final native simple shape.
 * All native list APIs, other shape subclasses and world/collision reads stay intact. */
public final class NativeSimpleVoxelScalar implements Opcodes {
    private static final String DOUBLE_LIST="it/unimi/dsi/fastutil/doubles/DoubleList";
    private static final String ABSTRACT_LIST="it/unimi/dsi/fastutil/doubles/AbstractDoubleList";
    private NativeSimpleVoxelScalar() {}

    public record Names(String simple,String parent,String fractional,String axis,String voxels,
                        String scalar,String positions,String size,String field) {
        public static Names named() {
            return new Names("net/minecraft/util/shape/SimpleVoxelShape","net/minecraft/util/shape/VoxelShape",
                "net/minecraft/util/shape/FractionalDoubleList","net/minecraft/util/math/Direction$Axis",
                "net/minecraft/util/shape/VoxelSet","getPointPosition","getPointPositions","getSize","voxels");
        }
        public String scalarDesc(){return "(L"+axis+";I)D";}
        public String positionsDesc(){return "(L"+axis+";)L"+DOUBLE_LIST+";";}
        String sizeDesc(){return "(L"+axis+";)I";}
    }
    public static boolean apply(ClassNode simple,ClassNode parent,ClassNode fractional,Names n) {
        if(!simple.name.equals(n.simple)||!parent.name.equals(n.parent)||!fractional.name.equals(n.fractional)
                ||!n.parent.equals(simple.superName)||(simple.access&ACC_FINAL)==0
                ||!ABSTRACT_LIST.equals(fractional.superName))return false;
        if(method(simple,n.scalar,n.scalarDesc())!=null)return false;
        MethodNode scalar=method(parent,n.scalar,n.scalarDesc()),positions=method(simple,n.positions,n.positionsDesc());
        MethodNode ctor=method(fractional,"<init>","(I)V"),get=method(fractional,"getDouble","(I)D");
        if(scalar==null||positions==null||ctor==null||get==null
                ||(scalar.access&(ACC_PROTECTED|ACC_FINAL|ACC_STATIC|ACC_ABSTRACT|ACC_NATIVE|ACC_SYNCHRONIZED))!=ACC_PROTECTED
                ||(positions.access&(ACC_PUBLIC|ACC_STATIC|ACC_ABSTRACT|ACC_NATIVE|ACC_SYNCHRONIZED))!=ACC_PUBLIC
                ||(get.access&(ACC_PUBLIC|ACC_STATIC|ACC_ABSTRACT|ACC_NATIVE|ACC_SYNCHRONIZED))!=ACC_PUBLIC
                ||!scalar.tryCatchBlocks.isEmpty()||!positions.tryCatchBlocks.isEmpty()
                ||!ctor.tryCatchBlocks.isEmpty()||!get.tryCatchBlocks.isEmpty())return false;
        if(parent.fields.stream().filter(f->f.name.equals(n.field)&&f.desc.equals("L"+n.voxels+";")
                &&(f.access&(ACC_PROTECTED|ACC_FINAL|ACC_STATIC))==(ACC_PROTECTED|ACC_FINAL)).count()!=1)return false;
        List<AbstractInsnNode> s=code(scalar),p=code(positions),c=code(ctor),g=code(get);
        if(!ops(s,ALOAD,ALOAD,INVOKEVIRTUAL,ILOAD,INVOKEINTERFACE,DRETURN)
                ||!var(s,0,0)||!var(s,1,1)||!var(s,3,2)
                ||!call(s.get(2),n.parent,n.positions,n.positionsDesc(),false)
                ||!call(s.get(4),DOUBLE_LIST,"getDouble","(I)D",true))return false;
        if(!ops(p,NEW,DUP,ALOAD,GETFIELD,ALOAD,INVOKEVIRTUAL,INVOKESPECIAL,ARETURN)
                ||!type(p.get(0),n.fractional)||!var(p,2,0)||!var(p,4,1)
                ||!(p.get(3) instanceof FieldInsnNode field)
                ||!(field.owner.equals(n.simple)||field.owner.equals(n.parent))
                ||!field.name.equals(n.field)||!field.desc.equals("L"+n.voxels+";")
                ||!call(p.get(5),n.voxels,n.size,n.sizeDesc(),false)
                ||!call(p.get(6),n.fractional,"<init>","(I)V",false))return false;
        if(!ops(g,ILOAD,I2D,ALOAD,GETFIELD,I2D,DDIV,DRETURN)||!var(g,0,1)||!var(g,2,0)
                ||!(g.get(3) instanceof FieldInsnNode sections)||!sections.owner.equals(n.fractional)||!sections.desc.equals("I")
                ||fractional.fields.stream().filter(f->f.name.equals(sections.name)&&f.desc.equals("I")
                    &&(f.access&(ACC_PRIVATE|ACC_FINAL|ACC_STATIC))==(ACC_PRIVATE|ACC_FINAL)).count()!=1)return false;
        if(!ops(c,ALOAD,INVOKESPECIAL,ILOAD,IFGT,NEW,DUP,LDC,INVOKESPECIAL,ATHROW,ALOAD,ILOAD,PUTFIELD,RETURN)
                ||!var(c,0,0)||!var(c,2,1)||!var(c,9,0)||!var(c,10,1)
                ||!call(c.get(1),ABSTRACT_LIST,"<init>","()V",false)
                ||!type(c.get(4),"java/lang/IllegalArgumentException")
                ||!(c.get(6) instanceof LdcInsnNode msg)||!"Need at least 1 part".equals(msg.cst)
                ||!call(c.get(7),"java/lang/IllegalArgumentException","<init>","(Ljava/lang/String;)V",false)
                ||!(c.get(11) instanceof FieldInsnNode put)||!put.owner.equals(sections.owner)
                ||!put.name.equals(sections.name)||!put.desc.equals(sections.desc)
                ||nextExecutable(((JumpInsnNode)c.get(3)).label)!=c.get(9))return false;

        // Read the same live dimension exactly once. On positive dimensions,
        // the native list's only scalar work is the identical double division.
        // For invalid dimensions execute the actual native constructor (same
        // exception and message), rather than inventing a fallback value.
        MethodNode m=new MethodNode(ACC_PROTECTED,n.scalar,n.scalarDesc(),null,null);
        LabelNode positive=new LabelNode();
        InsnList out=m.instructions;
        out.add(new VarInsnNode(ALOAD,0));
        out.add(new FieldInsnNode(GETFIELD,field.owner,field.name,field.desc));
        out.add(new VarInsnNode(ALOAD,1));
        out.add(new MethodInsnNode(INVOKEVIRTUAL,n.voxels,n.size,n.sizeDesc(),false));
        out.add(new VarInsnNode(ISTORE,3));
        out.add(new VarInsnNode(ILOAD,3));
        out.add(new JumpInsnNode(IFGT,positive));
        out.add(new TypeInsnNode(NEW,n.fractional));
        out.add(new InsnNode(DUP));
        out.add(new VarInsnNode(ILOAD,3));
        out.add(new MethodInsnNode(INVOKESPECIAL,n.fractional,"<init>","(I)V",false));
        out.add(new VarInsnNode(ILOAD,2));
        out.add(new MethodInsnNode(INVOKEVIRTUAL,n.fractional,"getDouble","(I)D",false));
        out.add(new InsnNode(DRETURN));
        out.add(positive);
        out.add(new FrameNode(F_NEW,4,new Object[]{n.simple,n.axis,INTEGER,INTEGER},0,null));
        out.add(new VarInsnNode(ILOAD,2));
        out.add(new InsnNode(I2D));
        out.add(new VarInsnNode(ILOAD,3));
        out.add(new InsnNode(I2D));
        out.add(new InsnNode(DDIV));
        out.add(new InsnNode(DRETURN));
        m.maxStack=4;m.maxLocals=4;
        simple.methods.add(m);
        return true;
    }
    static MethodNode method(ClassNode node,String name,String desc){
        List<MethodNode> found=node.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).toList();
        return found.size()==1?found.getFirst():null;
    }
    static List<AbstractInsnNode> code(MethodNode m){
        List<AbstractInsnNode> code=new ArrayList<>();
        for(AbstractInsnNode i:m.instructions)if(i.getOpcode()>=0)code.add(i);
        return code;
    }
    private static AbstractInsnNode nextExecutable(AbstractInsnNode i){
        while(i!=null&&i.getOpcode()<0)i=i.getNext();return i;
    }
    private static boolean ops(List<AbstractInsnNode> code,int... expected){
        if(code.size()!=expected.length)return false;
        for(int i=0;i<expected.length;i++)if(code.get(i).getOpcode()!=expected[i])return false;
        return true;
    }
    private static boolean var(List<AbstractInsnNode> code,int i,int v){return code.get(i) instanceof VarInsnNode a&&a.var==v;}
    private static boolean type(AbstractInsnNode i,String name){return i instanceof TypeInsnNode t&&t.desc.equals(name);}
    private static boolean call(AbstractInsnNode i,String owner,String name,String desc,boolean itf){
        return i instanceof MethodInsnNode m&&m.owner.equals(owner)&&m.name.equals(name)&&m.desc.equals(desc)&&m.itf==itf;
    }
}
