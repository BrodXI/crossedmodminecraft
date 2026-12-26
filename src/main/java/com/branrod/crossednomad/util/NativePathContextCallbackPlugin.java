package com.branrod.crossednomad.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Pinned Fabric 0.116.12+1.21.1 neighbor callback container elimination.
 * The whole original target and handler must match the verified instruction
 * sequence. Unknown transforms are left entirely alone. No path/node/provider
 * result is cached; the same virtual reads, mutable cursor and registry call
 * are performed at the same point, before the unchanged native cache suffix.
 */
public final class NativePathContextCallbackPlugin implements IMixinConfigPlugin, Opcodes {
    private static final String CIR = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    private static final String REG = "net/fabricmc/fabric/api/registry/LandPathNodeTypesRegistry";
    private static final String FABRIC_MIXIN = "net.fabricmc.fabric.mixin.content.registry.PathContextMixin";
    private static final String OUR_MIXIN = "com.branrod.crossednomad.mixin.NativePathContextCallbackMixin";

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {}

    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {
        if (!OUR_MIXIN.equals(mixinClassName)) return;
        Match match;
        try {
            match = match(targetClass, FabricLoader.getInstance().getMappingResolver());
        } catch (RuntimeException unsupported) {
            System.out.println("W8_NATIVE_CALLBACK_CONTAINER_SKIPPED mapping or shape unavailable");
            return;
        }
        if (match == null) {
            System.out.println("W8_NATIVE_CALLBACK_CONTAINER_SKIPPED unexpected transformed bytecode");
            return;
        }
        // All validation finishes before the first instruction is changed.
        // Copy the original, already-mapped invocation instructions, not
        // substitute fields or reconstruct a different BlockPos.
        InsnList replacement = new InsnList();
        for (int i = 0; i <= 7; i++) {
            AbstractInsnNode original = match.handlerCode().get(i);
            if (original instanceof VarInsnNode var && var.var == 5) {
                replacement.add(new VarInsnNode(var.getOpcode(), 4));
            } else {
                replacement.add(original.clone(java.util.Map.of()));
            }
        }
        LabelNode noOverride = new LabelNode();
        replacement.add(new InsnNode(DUP));
        replacement.add(new JumpInsnNode(IFNULL, noOverride));
        replacement.add(new InsnNode(ARETURN));
        replacement.add(noOverride);
        replacement.add(new InsnNode(POP));
        match.method().instructions.insertBefore(match.code().get(7), replacement);
        for (int i = 7; i <= 26; i++) {
            match.method().instructions.remove(match.code().get(i));
        }
        // Mixin's pinned class writer recomputes frames and stack maxima.
        for (AbstractInsnNode n : match.method().instructions.toArray()) {
            if (n instanceof FrameNode) match.method().instructions.remove(n);
        }
        System.out.println("W8_NATIVE_CALLBACK_CONTAINER_APPLIED exact Fabric neighbor hook");
    }

    private record Match(MethodNode method, List<AbstractInsnNode> code,
                         List<AbstractInsnNode> handlerCode) {}

    private static String mapped(MappingResolver r, String id) {
        return r.mapClassName("intermediary", "net.minecraft." + id).replace('.', '/');
    }
    private static String method(MappingResolver r, String owner, String name, String desc) {
        return r.mapMethodName("intermediary", "net.minecraft." + owner, name, desc);
    }
    private static String field(MappingResolver r, String owner, String name, String desc) {
        return r.mapFieldName("intermediary", "net.minecraft." + owner, name, desc);
    }
    private static String obj(String owner) { return "L" + owner + ";"; }
    private static String v(int op, int slot) { return op + ":" + slot; }
    private static String f(int op, String owner, String name, String desc) {
        return op + ":" + owner + ":" + name + ":" + desc;
    }
    private static String m(int op, String owner, String name, String desc) {
        return f(op, owner, name, desc) + ":false";
    }
    private static String t(int op, String type) { return op + ":" + type; }
    private static String p(int op) { return Integer.toString(op); }
    private static List<AbstractInsnNode> code(MethodNode method) {
        List<AbstractInsnNode> result = new ArrayList<>();
        for (AbstractInsnNode n : method.instructions.toArray()) {
            if (n.getOpcode() >= 0) result.add(n);
        }
        return result;
    }
    private static List<String> shape(List<AbstractInsnNode> insns) {
        List<String> result = new ArrayList<>();
        for (AbstractInsnNode n : insns) {
            int op = n.getOpcode();
            if (n instanceof VarInsnNode a) result.add(v(op, a.var));
            else if (n instanceof FieldInsnNode a) result.add(f(op, a.owner, a.name, a.desc));
            else if (n instanceof MethodInsnNode a) result.add(f(op, a.owner, a.name, a.desc) + ":" + a.itf);
            else if (n instanceof TypeInsnNode a) result.add(t(op, a.desc));
            else if (n instanceof LdcInsnNode a && a.cst instanceof String s) result.add(op + ":" + s);
            else if (n instanceof JumpInsnNode a) {
                AbstractInsnNode target = a.label;
                while (target != null && target.getOpcode() < 0) target = target.getNext();
                result.add(v(op, insns.indexOf(target)));
            } else if (n instanceof InsnNode) result.add(p(op));
            else result.add("UNEXPECTED:" + n.getClass().getName());
        }
        return result;
    }
    private static boolean fabricOrigin(MethodNode method) {
        if (method.visibleAnnotations == null) return false;
        for (AnnotationNode annotation : method.visibleAnnotations) {
            if (!"Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;".equals(annotation.desc)
                    || annotation.values == null) continue;
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if ("mixin".equals(annotation.values.get(i))
                        && FABRIC_MIXIN.equals(annotation.values.get(i + 1))) return true;
            }
        }
        return false;
    }

    private static Match match(ClassNode target, MappingResolver r) {
        String context = mapped(r, "class_9316");
        String mutable = mapped(r, "class_2338$class_2339");
        String pos = mapped(r, "class_2338");
        String state = mapped(r, "class_2680");
        String collision = mapped(r, "class_1941");
        String view = mapped(r, "class_1922");
        String type = mapped(r, "class_7");
        String cache = mapped(r, "class_9315");
        String land = mapped(r, "class_14");
        if (!context.equals(target.name)) return null;
        String nodeMethod = method(r, "class_9316", "method_57622", "(III)Lnet/minecraft/class_7;");
        String stateMethod = method(r, "class_9316", "method_57623", "(Lnet/minecraft/class_2338;)Lnet/minecraft/class_2680;");
        String worldMethod = method(r, "class_9316", "method_57621", "()Lnet/minecraft/class_1941;");
        String setMethod = method(r, "class_2338$class_2339", "method_10103", "(III)Lnet/minecraft/class_2338$class_2339;");
        String commonMethod = method(r, "class_14", "method_58", "(Lnet/minecraft/class_1922;Lnet/minecraft/class_2338;)Lnet/minecraft/class_7;");
        String addMethod = method(r, "class_9315", "method_57618", "(Lnet/minecraft/class_1922;Lnet/minecraft/class_2338;)Lnet/minecraft/class_7;");
        String cursorField = field(r, "class_9316", "field_49424", "Lnet/minecraft/class_2338$class_2339;");
        String cacheField = field(r, "class_9316", "field_49422", "Lnet/minecraft/class_9315;");
        String worldField = field(r, "class_9316", "field_49421", "Lnet/minecraft/class_1941;");
        String registryDesc = "(" + obj(state) + obj(view) + obj(pos) + "Z)" + obj(type);
        String nativeDesc = "(" + obj(view) + obj(pos) + ")" + obj(type);
        String handlerDesc = "(III" + obj(CIR) + obj(pos) + ")V";
        var targetMethods = target.methods.stream().filter(a -> a.name.equals(nodeMethod)
                && a.desc.equals("(III)" + obj(type))).toList();
        var handlers = target.methods.stream().filter(a -> a.name.endsWith("$fabric-content-registries-v0$onGetNodeType")
                && a.desc.equals(handlerDesc) && fabricOrigin(a)).toList();
        if (targetMethods.size() != 1 || handlers.size() != 1) return null;
        MethodNode targetMethod = targetMethods.getFirst(), handler = handlers.getFirst();
        if (targetMethod.access != ACC_PUBLIC || (handler.access & ~(ACC_PRIVATE | ACC_SYNTHETIC)) != 0
                || (handler.access & ACC_PRIVATE) == 0
                || !targetMethod.tryCatchBlocks.isEmpty() || !handler.tryCatchBlocks.isEmpty()) return null;
        var original = code(targetMethod);
        var originalHandler = code(handler);
        if (original.size() != 42 || originalHandler.size() != 15) return null;
        String callbackId = original.get(9) instanceof LdcInsnNode a && a.cst instanceof String s ? s : "";
        if (!callbackId.equals(nodeMethod) && !callbackId.equals("getNodeType")) return null;
        var expected = List.of(
                v(ALOAD,0), f(GETFIELD,context,cursorField,obj(mutable)), v(ILOAD,1), v(ILOAD,2), v(ILOAD,3),
                m(INVOKEVIRTUAL,mutable,setMethod,"(III)"+obj(mutable)), v(ASTORE,4),
                t(NEW,CIR), p(DUP), LDC+":"+callbackId, p(ICONST_1),
                m(INVOKESPECIAL,CIR,"<init>","(Ljava/lang/String;Z)V"), v(ASTORE,5),
                v(ALOAD,0), v(ILOAD,1), v(ILOAD,2), v(ILOAD,3), v(ALOAD,5), v(ALOAD,4),
                m(INVOKESPECIAL,context,handler.name,handlerDesc), v(ALOAD,5),
                m(INVOKEVIRTUAL,CIR,"isCancelled","()Z"), v(IFEQ,27), v(ALOAD,5),
                m(INVOKEVIRTUAL,CIR,"getReturnValue","()Ljava/lang/Object;"), t(CHECKCAST,type), p(ARETURN),
                v(ALOAD,0), f(GETFIELD,context,cacheField,obj(cache)), v(IFNONNULL,35),
                v(ALOAD,0), f(GETFIELD,context,worldField,obj(collision)), v(ALOAD,4),
                m(INVOKESTATIC,land,commonMethod,nativeDesc), p(ARETURN),
                v(ALOAD,0), f(GETFIELD,context,cacheField,obj(cache)), v(ALOAD,0),
                f(GETFIELD,context,worldField,obj(collision)), v(ALOAD,4),
                m(INVOKEVIRTUAL,cache,addMethod,nativeDesc), p(ARETURN));
        var expectedHandler = List.of(
                v(ALOAD,0), v(ALOAD,5), m(INVOKEVIRTUAL,context,stateMethod,"("+obj(pos)+")"+obj(state)),
                v(ALOAD,0), m(INVOKEVIRTUAL,context,worldMethod,"()"+obj(collision)), v(ALOAD,5),
                p(ICONST_1), m(INVOKESTATIC,REG,"getPathNodeType",registryDesc), v(ASTORE,6),
                v(ALOAD,6), v(IFNULL,14), v(ALOAD,4), v(ALOAD,6),
                m(INVOKEVIRTUAL,CIR,"setReturnValue","(Ljava/lang/Object;)V"), p(RETURN));
        if (!shape(original).equals(expected) || !shape(originalHandler).equals(expectedHandler)) return null;
        return new Match(targetMethod, original, originalHandler);
    }
}
