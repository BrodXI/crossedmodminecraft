package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.transform.NativeLandNodeCachePlugin;
import java.lang.reflect.Modifier;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.entity.ai.pathing.PathContext;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.ChunkCache;

public final class NativeLandNodeCacheGameTests implements FabricGameTest {
    private static final String ARENA="crossed_nomad_gametest:large_empty";

    /** A real subclass uses the inherited cached method and an overriding
     * native provider. The original miss must preserve virtual dispatch. */
    private static final class Maker extends LandPathNodeMaker {
        int misses;
        PathNodeType answer=PathNodeType.BLOCKED;
        boolean delegate;
        PathNodeType lookup(BlockPos p) { return getNodeType(p.getX(),p.getY(),p.getZ()); }
        @Override public PathNodeType getNodeType(PathContext context,int x,int y,int z,MobEntity mob) {
            misses++;
            return delegate ? super.getNodeType(context,x,y,z,mob) : answer;
        }
    }

    @GameTest(templateName=ARENA,batchId="native_land_node_cache_real_provider",tickLimit=40,required=true)
    public void nativeCachePreservesSubclassDispatchAndSearchLifetime(TestContext c) {
        NamedCrewCrossedEntity mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,new BlockPos(4,2,4));
        mob.setAiDisabled(true);
        BlockPos p=c.getAbsolutePos(new BlockPos(6,2,6)), q=p.east();
        ChunkCache chunks=new ChunkCache(c.getWorld(),p.add(-8,-4,-8),p.add(8,6,8));
        Maker maker=new Maker();
        c.assertTrue(NativeLandNodeCachePlugin.wasApplied(),"Native cache transformation did not apply in actual runtime");
        maker.init(chunks,mob);
        try {
            c.assertTrue(maker.lookup(p)==PathNodeType.BLOCKED && maker.misses==1,"Native first miss must dispatch to subclass");
            maker.answer=PathNodeType.WALKABLE;
            for (int i=0;i<64;i++) c.assertTrue(maker.lookup(p)==PathNodeType.BLOCKED,"Original within-search value must survive");
            c.assertTrue(maker.misses==1,"Repeated hit must not call virtual provider");
            c.assertTrue(maker.lookup(q)==PathNodeType.WALKABLE && maker.misses==2,"Different packed position must dispatch fresh");
        } finally { maker.clear(); }
        maker.init(chunks,mob);
        try {
            c.assertTrue(maker.lookup(p)==PathNodeType.WALKABLE && maker.misses==3,
                    "New native search must see changed subclass provider, never old hit");
        } finally { maker.clear(); mob.discard(); }
        CrossedNomad.LOGGER.info("NATIVE_CACHE_SUBCLASS_OK hits=64 misses=3 reset=true");
        c.complete();
    }

    @GameTest(templateName=ARENA,batchId="native_land_node_cache_dynamic_fabric_provider",tickLimit=40,required=true)
    public void nativeCachePreservesDynamicFabricProviderAcrossSearches(TestContext c) {
        NamedCrewCrossedEntity mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,new BlockPos(4,2,4));
        mob.setAiDisabled(true);
        Block block=Blocks.GOLD_BLOCK;
        BlockPos p=c.getAbsolutePos(new BlockPos(6,2,6));
        c.setBlockState(new BlockPos(6,1,6),Blocks.STONE);
        c.setBlockState(new BlockPos(6,2,6),block);
        c.setBlockState(new BlockPos(6,3,6),Blocks.AIR);
        var previous=LandPathNodeTypesRegistry.getPathNodeTypeProvider(block);
        int[] direct={0};
        PathNodeType[] value={PathNodeType.BLOCKED};
        LandPathNodeTypesRegistry.DynamicPathNodeTypeProvider provider=(state,world,pos,neighbor)-> {
            if (!neighbor && pos.equals(p)) { direct[0]++; return value[0]; }
            return null;
        };
        Maker maker=new Maker();
        maker.delegate=true;
        boolean initialized=false;
        try {
            LandPathNodeTypesRegistry.registerDynamic(block,provider);
            c.assertTrue(NativeLandNodeCachePlugin.wasApplied(),"Native cache transformation did not apply in actual runtime");
            maker.init(new ChunkCache(c.getWorld(),p.add(-8,-4,-8),p.add(8,6,8)),mob);
            initialized=true;
            PathNodeType first=maker.lookup(p);
            int before=direct[0];
            c.assertTrue(before>0,"Real first classification must consult Fabric dynamic provider");
            value[0]=PathNodeType.WALKABLE;
            for(int i=0;i<64;i++) c.assertTrue(maker.lookup(p)==first,"Same-search native cache must preserve first result");
            c.assertTrue(direct[0]==before && maker.misses==1,"Hit must not reconsult dynamic provider");
            maker.clear();
            initialized=false;
            // Replace the provider too, exercising Fabric's actual replacement registry.
            LandPathNodeTypesRegistry.DynamicPathNodeTypeProvider replacement=(state,world,pos,neighbor)-> {
                if(!neighbor && pos.equals(p)) {direct[0]++;return PathNodeType.WALKABLE;}
                return null;
            };
            LandPathNodeTypesRegistry.registerDynamic(block,replacement);
            maker.init(new ChunkCache(c.getWorld(),p.add(-8,-4,-8),p.add(8,6,8)),mob);
            initialized=true;
            PathNodeType next=maker.lookup(p);
            c.assertTrue(direct[0]>before && maker.misses==2 && next!=first,
                    "Fresh native search must consult replacement provider and observe changed classification: "
                    +first+" -> "+next+" calls="+direct[0]);
            CrossedNomad.LOGGER.info("NATIVE_CACHE_DYNAMIC_PROVIDER_OK hits=64 first={} next={} providerCalls={}",first,next,direct[0]);
        } finally {
            try { if(initialized) maker.clear(); }
            finally {
                restoreProvider(block,previous);
                mob.discard();
            }
        }
        c.complete();
    }

    /** Fabric 1.21.1 has no public unregister API. Restore the exact map entry
     * in a finally block, including the original absence, without leaking a
     * test-only registry mutation into any later GameTest. */
    @SuppressWarnings("unchecked")
    private static void restoreProvider(Block block,LandPathNodeTypesRegistry.PathNodeTypeProvider previous) {
        try {
            Object current=LandPathNodeTypesRegistry.getPathNodeTypeProvider(block);
            Map<Block,Object> found=null;
            for(var field:LandPathNodeTypesRegistry.class.getDeclaredFields()) {
                if(!Modifier.isStatic(field.getModifiers()) || !Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Map<Block,Object> map=(Map<Block,Object>)field.get(null);
                if(map!=null && current!=null && map.get(block)==current) {
                    if(found!=null) throw new AssertionError("Ambiguous Fabric registry map");
                    found=map;
                }
            }
            if(found==null) throw new AssertionError("Could not restore exact Fabric registry entry");
            if(previous==null) found.remove(block);
            else found.put(block,previous);
        } catch(ReflectiveOperationException ex) { throw new AssertionError("Cannot restore Fabric registry",ex); }
    }
}
