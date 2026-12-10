package com.branrod.crossednomad.transform;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** A marker-only mixin avoids the per-call CallbackInfo allocation of @Inject. */
public final class NativeLandNodeCachePlugin implements IMixinConfigPlugin {
    private static final String MARKER = "com.branrod.crossednomad.mixin.NativeLandNodeCacheMarkerMixin";

    private static volatile boolean applied;
    public static boolean wasApplied() { return applied; }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass,
            String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass,
            String mixinClassName, IMixinInfo mixinInfo) {
        if (!MARKER.equals(mixinClassName)) return;
        MappingResolver m = FabricLoader.getInstance().getMappingResolver();
        var names = new NativeLandNodeCacheHit.Names(
                mapped(m, "net.minecraft.class_14"), mapped(m, "net.minecraft.class_7"),
                mapped(m, "net.minecraft.class_2338"),
                m.mapMethodName("intermediary", "net.minecraft.class_14", "method_31932", "(III)Lnet/minecraft/class_7;"),
                m.mapFieldName("intermediary", "net.minecraft.class_14", "field_49156",
                        "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;"),
                m.mapMethodName("intermediary", "net.minecraft.class_2338", "method_10064", "(III)J"));
        applied = NativeLandNodeCacheHit.apply(targetClass, names);
        var logger = LoggerFactory.getLogger("crossed_nomad");
        if (applied) logger.info("NATIVE_LAND_NODE_CACHE_HIT_APPLIED: exact native miss factory retained");
        else logger.warn("NATIVE_LAND_NODE_CACHE_HIT_DISABLED: unrecognized native method shape; vanilla unchanged");
    }
    private static String mapped(MappingResolver m, String name) {
        return m.mapClassName("intermediary", name).replace('.', '/');
    }
}
