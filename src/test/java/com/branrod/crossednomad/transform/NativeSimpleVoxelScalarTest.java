package com.branrod.crossednomad.transform;

import static org.junit.jupiter.api.Assertions.*;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import net.minecraft.util.shape.FractionalDoubleList;

final class NativeSimpleVoxelScalarTest implements Opcodes {
    private static final NativeSimpleVoxelScalar.Names N=NativeSimpleVoxelScalar.Names.named();
    private static ClassNode nativeClass(String name)throws Exception{
        try(InputStream in=NativeSimpleVoxelScalarTest.class.getClassLoader().getResourceAsStream(name+".class")){
            assertNotNull(in,"Pinned native class missing: "+name);
            ClassNode n=new ClassNode();new ClassReader(in).accept(n,0);return n;
        }
    }
    @Test void exactPinnedNativeShapeAndAllocationFreePositiveBranch()throws Exception{
        ClassNode simple=nativeClass(N.simple()),parent=nativeClass(N.parent()),fractional=nativeClass(N.fractional());
        MethodNode list=NativeSimpleVoxelScalar.method(simple,N.positions(),N.positionsDesc());
        List<AbstractInsnNode> original=NativeSimpleVoxelScalar.code(list);
        assertTrue(NativeSimpleVoxelScalar.apply(simple,parent,fractional,N),"Pinned native scalar shape mismatch");
        assertEquals(original,NativeSimpleVoxelScalar.code(list),"Public list method must not change");
        MethodNode added=NativeSimpleVoxelScalar.method(simple,N.scalar(),N.scalarDesc());
        assertNotNull(added);
        List<AbstractInsnNode> code=NativeSimpleVoxelScalar.code(added);
        JumpInsnNode branch=(JumpInsnNode)code.get(6);
        assertEquals(IFGT,branch.getOpcode());
        List<Integer> positive=new java.util.ArrayList<>();
        for(AbstractInsnNode i=branch.label;i!=null;i=i.getNext())if(i.getOpcode()>=0)positive.add(i.getOpcode());
        assertEquals(List.of(ILOAD,I2D,ILOAD,I2D,DDIV,DRETURN),positive);
        assertEquals(1,code.stream().filter(i->i instanceof MethodInsnNode m&&m.name.equals(N.size())).count());
        assertEquals(0,code.stream().filter(i->i.getOpcode()==INVOKEDYNAMIC).count());
        assertEquals(1,code.stream().filter(i->i.getOpcode()==NEW).count(),"Allocation only on invalid dimension branch");
        assertFalse(NativeSimpleVoxelScalar.apply(simple,parent,fractional,N),"Do not double-transform");
    }
    @Test void exactNativeConstructorAndDivisionBoundaryContract() {
        for(int sections:new int[]{1,2,3,7,16,31,1024,Integer.MAX_VALUE}){
            var list=new FractionalDoubleList(sections);
            for(int index:new int[]{Integer.MIN_VALUE,-1,0,1,sections-1,sections,Integer.MAX_VALUE}){
                assertEquals(Double.doubleToRawLongBits((double)index/(double)sections),
                    Double.doubleToRawLongBits(list.getDouble(index)));
            }
        }
        for(int size:new int[]{0,-1,Integer.MIN_VALUE})
            assertEquals("Need at least 1 part",assertThrows(IllegalArgumentException.class,()->new FractionalDoubleList(size)).getMessage());
    }
    @Test void changedNativeDivisionOrVirtualDispatchFailsClosed()throws Exception{
        ClassNode simple=nativeClass(N.simple()),parent=nativeClass(N.parent()),fractional=nativeClass(N.fractional());
        int before=simple.methods.size();
        NativeSimpleVoxelScalar.method(fractional,"getDouble","(I)D").instructions.insert(new InsnNode(NOP));
        assertFalse(NativeSimpleVoxelScalar.apply(simple,parent,fractional,N));
        assertEquals(before,simple.methods.size());
        fractional=nativeClass(N.fractional());
        NativeSimpleVoxelScalar.method(parent,N.scalar(),N.scalarDesc()).instructions.insert(new InsnNode(NOP));
        assertFalse(NativeSimpleVoxelScalar.apply(simple,parent,fractional,N));
        assertEquals(before,simple.methods.size());
    }
}
