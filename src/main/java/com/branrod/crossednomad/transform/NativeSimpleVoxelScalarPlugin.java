package com.branrod.crossednomad.transform;

import java.io.InputStream;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Marker-only mixin: no per-query hook or CallbackInfo is emitted. */
public final class NativeSimpleVoxelScalarPlugin implements IMixinConfigPlugin {
    private static final String MARKER="com.branrod.crossednomad.mixin.NativeSimpleVoxelScalarMarkerMixin";
    private static volatile boolean applied;
    public static boolean wasApplied(){return applied;}
    @Override public void onLoad(String mixinPackage){}
    @Override public String getRefMapperConfig(){return null;}
    @Override public boolean shouldApplyMixin(String targetClassName,String mixinClassName){return true;}
    @Override public void acceptTargets(Set<String> myTargets,Set<String> otherTargets){}
    @Override public List<String> getMixins(){return null;}
    @Override public void preApply(String targetClassName,ClassNode targetClass,String mixinClassName,IMixinInfo info){}
    @Override public void postApply(String targetClassName,ClassNode targetClass,String mixinClassName,IMixinInfo info){
        if(!MARKER.equals(mixinClassName))return;
        var logger=LoggerFactory.getLogger("crossed_nomad");
        try {
            MappingResolver m=FabricLoader.getInstance().getMappingResolver();
            var n=new NativeSimpleVoxelScalar.Names(mapped(m,"net.minecraft.class_249"),mapped(m,"net.minecraft.class_265"),
                mapped(m,"net.minecraft.class_246"),mapped(m,"net.minecraft.class_2350$class_2351"),mapped(m,"net.minecraft.class_251"),
                m.mapMethodName("intermediary","net.minecraft.class_265","method_1099","(Lnet/minecraft/class_2350$class_2351;I)D"),
                m.mapMethodName("intermediary","net.minecraft.class_265","method_1109","(Lnet/minecraft/class_2350$class_2351;)Lit/unimi/dsi/fastutil/doubles/DoubleList;"),
                m.mapMethodName("intermediary","net.minecraft.class_251","method_1051","(Lnet/minecraft/class_2350$class_2351;)I"),
                m.mapFieldName("intermediary","net.minecraft.class_265","field_1401","Lnet/minecraft/class_251;"));
            applied=NativeSimpleVoxelScalar.apply(targetClass,read(n.parent()),read(n.fractional()),n);
            if(applied)logger.info("NATIVE_SIMPLE_VOXEL_SCALAR_APPLIED: exact positive dimension division; native invalid dimension fallback");
            else logger.warn("NATIVE_SIMPLE_VOXEL_SCALAR_DISABLED: unrecognized native bytecode; vanilla unchanged");
        } catch(Exception ex) {
            logger.warn("NATIVE_SIMPLE_VOXEL_SCALAR_DISABLED: unavailable native class shape; vanilla unchanged",ex);
        }
    }
    private static String mapped(MappingResolver m,String name){return m.mapClassName("intermediary",name).replace('.','/');}
    private static ClassNode read(String owner)throws Exception{
        try(InputStream in=NativeSimpleVoxelScalarPlugin.class.getClassLoader().getResourceAsStream(owner+".class")){
            if(in==null)throw new IllegalStateException("Missing native class resource "+owner);
            ClassNode n=new ClassNode();new ClassReader(in).accept(n,0);return n;
        }
    }
}
