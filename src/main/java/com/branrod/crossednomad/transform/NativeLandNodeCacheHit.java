package com.branrod.crossednomad.transform;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/**
 * A shape-checked fast path for Yarn 1.21.1 LandPathNodeMaker#getNodeType(III).
 * The original method, including its invokedynamic miss factory, stays intact.
 * There is no new per-call callback, cache, boxing, world read, or provider call.
 * Only an existing non-null value in the native exact OpenHashMap can return early.
 */
public final class NativeLandNodeCacheHit implements Opcodes {
    private static final String MAP = "it/unimi/dsi/fastutil/longs/Long2ObjectMap";
    private static final String OPEN_MAP = "it/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap";
    private static final String FUNCTION = "it/unimi/dsi/fastutil/longs/Long2ObjectFunction";
    private static final String MAP_DESC = "L" + MAP + ";";
    private static final String COMPUTE_DESC = "(JL" + FUNCTION + ";)Ljava/lang/Object;";
    private static final String METAFACTORY_DESC =
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;"
            + "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)"
            + "Ljava/lang/invoke/CallSite;";

    private NativeLandNodeCacheHit() {}

    public record Names(String owner, String nodeType, String blockPos, String method, String field, String pack) {
        public static Names named() {
            return new Names("net/minecraft/entity/ai/pathing/LandPathNodeMaker",
                    "net/minecraft/entity/ai/pathing/PathNodeType",
                    "net/minecraft/util/math/BlockPos", "getNodeType", "nodeTypes", "asLong");
        }
        String result() { return "L" + nodeType + ";"; }
    }

    /** Return false without touching the class if any native shape check fails. */
    public static boolean apply(ClassNode owner, Names names) {
        if (!owner.name.equals(names.owner())) return false;
        List<FieldNode> fields = owner.fields.stream().filter(f -> f.name.equals(names.field())
                && f.desc.equals(MAP_DESC)).toList();
        if (fields.size() != 1 || (fields.get(0).access & (ACC_PRIVATE | ACC_FINAL | ACC_STATIC))
                != (ACC_PRIVATE | ACC_FINAL)) return false;
        List<MethodNode> methods = owner.methods.stream().filter(m -> m.name.equals(names.method())
                && m.desc.equals("(III)" + names.result())).toList();
        if (methods.size() != 1) return false;
        MethodNode method = methods.get(0);
        if ((method.access & (ACC_STATIC | ACC_ABSTRACT | ACC_NATIVE | ACC_SYNCHRONIZED)) != 0
                || !method.tryCatchBlocks.isEmpty()) return false;
        List<AbstractInsnNode> code = instructions(method);

        // Match the entire executable method, not a loose invocation substring.
        // Both inline packing and a javac long-local packing have the same
        // semantics, and all loads, descriptors and bootstrap operands are checked.
        int i;
        if (code.size() == 14 && var(code.get(0), ALOAD, 0) && field(code.get(1), names)
                && xyz(code, 2) && pack(code.get(5), names)) {
            i = 6;
        } else if (code.size() == 16 && xyz(code, 0) && pack(code.get(3), names)
                && var(code.get(4), LSTORE, 4) && var(code.get(5), ALOAD, 0)
                && field(code.get(6), names) && var(code.get(7), LLOAD, 4)) {
            i = 8;
        } else {
            return false;
        }
        if (!var(code.get(i), ALOAD, 0) || !xyz(code, i + 1)
                || !(code.get(i + 4) instanceof InvokeDynamicInsnNode indy)
                || !nativeFactory(owner, names, indy)
                || !call(code.get(i + 5), INVOKEINTERFACE, MAP, "computeIfAbsent", COMPUTE_DESC, true)
                || !(code.get(i + 6) instanceof TypeInsnNode cast)
                || cast.getOpcode() != CHECKCAST || !cast.desc.equals(names.nodeType())
                || code.get(i + 7).getOpcode() != ARETURN) return false;

        // One exact native map read and primitive lookup on hits. A foreign
        // map implementation, null value, or missing key goes to the untouched
        // original method; no assumptions about custom map overrides are made.
        // The same native map instance, key packing, and lifecycle remain.
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, names.owner(), names.field(), MAP_DESC));
        prefix.add(new InsnNode(DUP));
        prefix.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        prefix.add(new LdcInsnNode(Type.getObjectType(OPEN_MAP)));
        prefix.add(new JumpInsnNode(IF_ACMPNE, fallback));
        prefix.add(new VarInsnNode(ILOAD, 1));
        prefix.add(new VarInsnNode(ILOAD, 2));
        prefix.add(new VarInsnNode(ILOAD, 3));
        prefix.add(new MethodInsnNode(INVOKESTATIC, names.blockPos(), names.pack(), "(III)J", false));
        prefix.add(new InsnNode(ACONST_NULL));
        prefix.add(new MethodInsnNode(INVOKEINTERFACE, MAP, "getOrDefault", "(JLjava/lang/Object;)Ljava/lang/Object;", true));
        prefix.add(new InsnNode(DUP));
        prefix.add(new JumpInsnNode(IFNULL, fallback));
        prefix.add(new TypeInsnNode(CHECKCAST, names.nodeType()));
        prefix.add(new InsnNode(ARETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_NEW, 4, new Object[]{names.owner(), INTEGER, INTEGER, INTEGER},
                1, new Object[]{"java/lang/Object"}));
        prefix.add(new InsnNode(POP));
        method.instructions.insert(prefix);
        method.maxStack = Math.max(method.maxStack, 4);
        return true;
    }

    private static boolean nativeFactory(ClassNode owner, Names names, InvokeDynamicInsnNode indy) {
        Handle bsm = indy.bsm;
        if (!indy.name.equals("get") || !indy.desc.equals("(L" + names.owner() + ";III)L" + FUNCTION + ";")
                || bsm.getTag() != H_INVOKESTATIC || bsm.isInterface()
                || !bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
                || !bsm.getName().equals("metafactory") || !bsm.getDesc().equals(METAFACTORY_DESC)
                || indy.bsmArgs.length != 3
                || !Type.getMethodType("(J)Ljava/lang/Object;").equals(indy.bsmArgs[0])
                || !(indy.bsmArgs[1] instanceof Handle impl)
                || !Type.getMethodType("(J)" + names.result()).equals(indy.bsmArgs[2])
                || !impl.getOwner().equals(names.owner()) || !impl.getName().equals("method_57086")
                || !impl.getDesc().equals("(IIIJ)" + names.result()) || impl.isInterface()
                || (impl.getTag() != H_INVOKEVIRTUAL && impl.getTag() != H_INVOKESPECIAL)) return false;
        // Never replace the factory or its virtual provider invocation.
        return owner.methods.stream().filter(m -> m.name.equals(impl.getName()) && m.desc.equals(impl.getDesc())
                && (m.access & (ACC_PRIVATE | ACC_SYNTHETIC | ACC_STATIC)) == (ACC_PRIVATE | ACC_SYNTHETIC))
                .count() == 1;
    }

    static List<AbstractInsnNode> instructions(MethodNode method) {
        List<AbstractInsnNode> code = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) if (insn.getOpcode() >= 0) code.add(insn);
        return code;
    }
    private static boolean var(AbstractInsnNode insn, int opcode, int index) {
        return insn instanceof VarInsnNode v && v.getOpcode() == opcode && v.var == index;
    }
    private static boolean xyz(List<AbstractInsnNode> code, int i) {
        return var(code.get(i), ILOAD, 1) && var(code.get(i+1), ILOAD, 2) && var(code.get(i+2), ILOAD, 3);
    }
    private static boolean field(AbstractInsnNode insn, Names names) {
        return insn instanceof FieldInsnNode f && f.getOpcode() == GETFIELD
                && f.owner.equals(names.owner()) && f.name.equals(names.field()) && f.desc.equals(MAP_DESC);
    }
    private static boolean pack(AbstractInsnNode insn, Names names) {
        return call(insn, INVOKESTATIC, names.blockPos(), names.pack(), "(III)J", false);
    }
    private static boolean call(AbstractInsnNode insn, int opcode, String owner, String name, String desc, boolean itf) {
        return insn instanceof MethodInsnNode m && m.getOpcode() == opcode && m.owner.equals(owner)
                && m.name.equals(name) && m.desc.equals(desc) && m.itf == itf;
    }
}
