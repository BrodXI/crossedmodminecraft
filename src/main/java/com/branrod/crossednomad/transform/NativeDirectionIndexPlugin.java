package com.branrod.crossednomad.transform;

import java.io.InputStream;
import java.util.List;
import java.util.Set;
import com.google.common.collect.Iterators;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class NativeDirectionIndexPlugin implements IMixinConfigPlugin {
    private static final String MARKER="com.branrod.crossednomad.mixin.NativeDirectionIndexMarkerMixin";
    private static volatile boolean applied;
    public static boolean wasApplied(){return applied;}
    @Override public void onLoad(String p){}
    @Override public String getRefMapperConfig(){return null;}
    @Override public boolean shouldApplyMixin(String t,String m){return true;}
    @Override public void acceptTargets(Set<String> a,Set<String> b){}
    @Override public List<String> getMixins(){return null;}
    @Override public void preApply(String t,ClassNode c,String m,IMixinInfo i){}
    @Override public void postApply(String t,ClassNode c,String mixin,IMixinInfo info){
        if(!MARKER.equals(mixin))return;
        var logger=LoggerFactory.getLogger("crossed_nomad");
        try{
            MappingResolver m=FabricLoader.getInstance().getMappingResolver();
            var names=new NativeDirectionIndex.Names(mapped(m,"net.minecraft.class_14"),mapped(m,"net.minecraft.class_9"),
                mapped(m,"net.minecraft.class_2350$class_2353"),mapped(m,"net.minecraft.class_2350"),
                m.mapMethodName("intermediary","net.minecraft.class_8","method_18","([Lnet/minecraft/class_9;Lnet/minecraft/class_9;)I"),
                m.mapFieldName("intermediary","net.minecraft.class_2350$class_2353","field_11062","Lnet/minecraft/class_2350$class_2353;"),
                m.mapFieldName("intermediary","net.minecraft.class_2350$class_2353","field_11061","[Lnet/minecraft/class_2350;"));
            String guava="com/google/common/collect/";
            applied=NativeDirectionIndex.guavaMatches(read(guava+"Iterators"),read(guava+"Iterators$ArrayItr"),
                read(guava+"AbstractIndexedListIterator"))&&actualArrayContract()&&NativeDirectionIndex.apply(c,read(names.type()),names);
            if(applied)logger.info("NATIVE_DIRECTION_INDEX_APPLIED: two native horizontal loops retain actual backing array and callback bodies");
            else logger.warn("NATIVE_DIRECTION_INDEX_DISABLED: unrecognized pinned direction/iterator shape; vanilla loops unchanged");
        }catch(Exception ex){logger.warn("NATIVE_DIRECTION_INDEX_DISABLED: native bytecode unavailable; vanilla loops unchanged",ex);}
    }
    // One-time guard on actual loaded Guava factory; never run per search.
    static boolean actualArrayContract(){
        Object a=new Object(),b=new Object(),d=new Object();
        Object[] values={a,b,null};
        var first=Iterators.forArray(values);var second=Iterators.forArray(values);
        if(!first.hasNext()||first.next()!=a)return false;
        values[1]=d;
        if(!second.hasNext()||second.next()!=a||!first.hasNext()||first.next()!=d
                ||!second.hasNext()||second.next()!=d||!first.hasNext()||first.next()!=null
                ||first.hasNext()||!second.hasNext()||second.next()!=null||second.hasNext())return false;
        return !Iterators.forArray(new Object[0]).hasNext();
    }
    private static String mapped(MappingResolver m,String n){return m.mapClassName("intermediary",n).replace('.','/');}
    static ClassNode read(String owner)throws Exception{
        try(InputStream in=NativeDirectionIndexPlugin.class.getClassLoader().getResourceAsStream(owner+".class")){
            if(in==null)throw new IllegalStateException("Missing class "+owner);
            var n=new ClassNode();new ClassReader(in).accept(n,0);return n;
        }
    }
}
