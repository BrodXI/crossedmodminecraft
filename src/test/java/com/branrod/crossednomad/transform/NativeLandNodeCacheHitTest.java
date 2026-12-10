package com.branrod.crossednomad.transform;

import static org.junit.jupiter.api.Assertions.*;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

final class NativeLandNodeCacheHitTest implements Opcodes {
    private static final NativeLandNodeCacheHit.Names NAMES = NativeLandNodeCacheHit.Names.named();

    private static ClassNode nativeClass() throws Exception {
        // Read the actual pinned Loom Minecraft class bytes without initializing
        // Minecraft or manufacturing a bytecode fixture that can match by accident.
        try (InputStream in = NativeLandNodeCacheHitTest.class.getClassLoader()
                .getResourceAsStream(NAMES.owner() + ".class")) {
            assertNotNull(in, "Pinned native class not on JUnit classpath");
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static MethodNode cacheMethod(ClassNode owner) {
        return owner.methods.stream().filter(m -> m.name.equals(NAMES.method())
                && m.desc.equals("(III)" + NAMES.result())).findFirst().orElseThrow();
    }

    @Test void exactPinnedNativeShapeIsPatchedBeforeTheCapturingFactory() throws Exception {
        ClassNode owner = nativeClass();
        MethodNode method = cacheMethod(owner);
        List<AbstractInsnNode> original = NativeLandNodeCacheHit.instructions(method);
        assertEquals(1, original.stream().filter(i -> i.getOpcode() == INVOKEDYNAMIC).count());
        assertTrue(NativeLandNodeCacheHit.apply(owner, NAMES),
                "Pinned Yarn native method shape no longer matches: " + describe(original));
        List<AbstractInsnNode> patched = NativeLandNodeCacheHit.instructions(method);
        int prefixSize = patched.size() - original.size();
        assertTrue(prefixSize > 0);
        for (int i=0; i<original.size(); i++) assertSame(original.get(i), patched.get(i+prefixSize),
                "Miss must execute the identical original instruction objects");
        List<AbstractInsnNode> hitPrefix=patched.subList(0,prefixSize);
        assertTrue(hitPrefix.stream().noneMatch(i -> i.getOpcode()==NEW || i.getOpcode()==ANEWARRAY
                || i.getOpcode()==NEWARRAY || i.getOpcode()==MULTIANEWARRAY || i.getOpcode()==INVOKEDYNAMIC));
        List<MethodInsnNode> calls=hitPrefix.stream().filter(MethodInsnNode.class::isInstance)
                .map(MethodInsnNode.class::cast).toList();
        assertEquals(List.of("getClass", "asLong", "getOrDefault"), calls.stream().map(i->i.name).toList());
        assertEquals("(JLjava/lang/Object;)Ljava/lang/Object;", calls.get(2).desc,
                "Cache hit must use primitive long key with no boxing or CallbackInfo");
        assertEquals(1, hitPrefix.stream().filter(i->i.getOpcode()==ARETURN).count());
        assertFalse(NativeLandNodeCacheHit.apply(owner,NAMES),"Do not double-transform");
        System.out.println("NATIVE_CACHE_SHAPE_OK original="+original.size()+" prefix="+prefixSize
                +" missFactoryUnchanged=true callbackAllocationOnHit=false");
    }

    @Test void changedNativeShapeIsLeftByteForByteUntouched() throws Exception {
        ClassNode owner=nativeClass();
        MethodNode method=cacheMethod(owner);
        method.instructions.insert(new InsnNode(NOP));
        List<AbstractInsnNode> before=NativeLandNodeCacheHit.instructions(method);
        assertFalse(NativeLandNodeCacheHit.apply(owner,NAMES));
        assertEquals(before,NativeLandNodeCacheHit.instructions(method));
    }

    @Test void changedFactoryHandleIsNotAccepted() throws Exception {
        ClassNode owner=nativeClass();
        MethodNode method=cacheMethod(owner);
        InvokeDynamicInsnNode factory=(InvokeDynamicInsnNode)NativeLandNodeCacheHit.instructions(method)
                .stream().filter(i->i.getOpcode()==INVOKEDYNAMIC).findFirst().orElseThrow();
        factory.bsmArgs[1]=new org.objectweb.asm.Handle(H_INVOKESTATIC,NAMES.owner(),"unrelated",
                "(IIIJ)"+NAMES.result(),false);
        List<AbstractInsnNode> before=NativeLandNodeCacheHit.instructions(method);
        assertFalse(NativeLandNodeCacheHit.apply(owner,NAMES));
        assertEquals(before,NativeLandNodeCacheHit.instructions(method));
    }

    private static String describe(List<AbstractInsnNode> code) {
        return code.stream().map(i -> {
            String detail = i instanceof MethodInsnNode m ? m.owner+"."+m.name+m.desc
                    : i instanceof FieldInsnNode f ? f.owner+"."+f.name+f.desc
                    : i instanceof VarInsnNode v ? Integer.toString(v.var)
                    : i instanceof InvokeDynamicInsnNode d ? d.name+d.desc+" "+d.bsm+" "
                            +java.util.Arrays.toString(d.bsmArgs)
                    : i instanceof TypeInsnNode t ? t.desc : "";
            return i.getOpcode()+":"+detail;
        }).toList().toString();
    }
}
