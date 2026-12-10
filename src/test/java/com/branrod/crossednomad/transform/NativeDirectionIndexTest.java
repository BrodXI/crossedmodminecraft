package com.branrod.crossednomad.transform;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import com.google.common.collect.Iterators;

final class NativeDirectionIndexTest implements Opcodes {
    private static final NativeDirectionIndex.Names N=NativeDirectionIndex.Names.named();
    private static ClassNode read(String owner)throws Exception{return NativeDirectionIndexPlugin.read(owner);}
    private static MethodNode method(ClassNode c){return NativeDirectionIndex.method(c,N.successors(),N.desc());}
    @Test void actualPinnedGuavaAndDirectionLoopsAreEquivalent()throws Exception{
        String root="com/google/common/collect/";
        assertTrue(NativeDirectionIndex.guavaMatches(read(root+"Iterators"),read(root+"Iterators$ArrayItr"),
            read(root+"AbstractIndexedListIterator")),"Actual pinned Guava iterator bytecode mismatch");
        assertTrue(NativeDirectionIndexPlugin.actualArrayContract(),"Actual array cursor contract mismatch");
        ClassNode maker=read(N.maker()),type=read(N.type());
        MethodNode m=method(maker);
        List<AbstractInsnNode> before=NativeDirectionIndex.code(m);
        List<MethodInsnNode> originalCalls=before.stream().filter(MethodInsnNode.class::isInstance)
            .map(MethodInsnNode.class::cast).filter(i->!i.name.equals("iterator")&&!i.owner.equals("java/util/Iterator")).toList();
        long reads=before.stream().filter(i->i.getOpcode()==AALOAD).count();
        long alloc=before.stream().filter(i->i.getOpcode()==NEW||i.getOpcode()==ANEWARRAY||i.getOpcode()==NEWARRAY).count();
        assertTrue(NativeDirectionIndex.apply(maker,type,N),"Actual native successor loop shape mismatch");
        List<AbstractInsnNode> after=NativeDirectionIndex.code(m);
        List<MethodInsnNode> kept=after.stream().filter(MethodInsnNode.class::isInstance).map(MethodInsnNode.class::cast)
            .filter(i->!i.owner.equals(NativeDirectionIndex.ACCESS)).toList();
        assertEquals(originalCalls,kept,"Every original native body callback must retain identical instruction identity and order");
        assertEquals(2,after.stream().filter(i->i instanceof MethodInsnNode call&&call.owner.equals(NativeDirectionIndex.ACCESS)
            &&call.name.equals(NativeDirectionIndex.GET)).count());
        assertEquals(reads+2,after.stream().filter(i->i.getOpcode()==AALOAD).count());
        assertEquals(2,after.stream().filter(i->i instanceof IincInsnNode inc&&inc.var==13&&inc.incr==1).count());
        assertEquals(alloc,after.stream().filter(i->i.getOpcode()==NEW||i.getOpcode()==ANEWARRAY||i.getOpcode()==NEWARRAY).count());
        assertTrue(after.stream().noneMatch(i->i instanceof MethodInsnNode call&&call.owner.equals("java/util/Iterator")));
        new Analyzer<>(new BasicVerifier()).analyze(maker.name,m);
        assertFalse(NativeDirectionIndex.apply(maker,type,N),"Do not transform twice");
        System.out.println("NATIVE_DIRECTION_INDEX_SHAPE_OK native_callbacks_unchanged="+kept.size()+" loops=2 no_iterator=true");
    }
    @Test void changedNativeLoopOrDirectionDispatchFailsClosed()throws Exception{
        ClassNode maker=read(N.maker()),type=read(N.type());MethodNode m=method(maker);
        MethodNode iter=NativeDirectionIndex.method(type,"iterator","()Ljava/util/Iterator;");
        iter.instructions.insert(new InsnNode(NOP));
        List<AbstractInsnNode> before=NativeDirectionIndex.code(m);
        assertFalse(NativeDirectionIndex.apply(maker,type,N));
        assertEquals(before,NativeDirectionIndex.code(m));
        type=read(N.type());
        MethodInsnNode next=(MethodInsnNode)before.stream().filter(i->i instanceof MethodInsnNode call
            &&call.owner.equals("java/util/Iterator")&&call.name.equals("next")).findFirst().orElseThrow();
        m.instructions.insertBefore(next,new InsnNode(NOP));
        before=NativeDirectionIndex.code(m);
        assertFalse(NativeDirectionIndex.apply(maker,type,N));
        assertEquals(before,NativeDirectionIndex.code(m));
    }
    @Test void originalArrayIteratorObservesLiveElementsAndIndependentCursors(){
        for(int size:new int[]{0,1,2,4,8}){
            String[] array=new String[size];var original=Iterators.forArray(array);var other=Iterators.forArray(array);
            for(int i=0;i<size;i++){
                array[i]="value"+i;
                assertTrue(original.hasNext());assertSame(array[i],original.next());
                if(i>0){assertTrue(other.hasNext());assertSame(array[i-1],other.next());}
            }
            assertFalse(original.hasNext());
            if(size>0){assertTrue(other.hasNext());assertSame(array[size-1],other.next());}
            assertFalse(other.hasNext());
        }
    }
}
