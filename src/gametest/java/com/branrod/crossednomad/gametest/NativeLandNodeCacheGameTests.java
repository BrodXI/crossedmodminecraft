package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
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
        PathContext lastContext;
        PathNodeType lookup(BlockPos p) { return getNodeType(p.getX(),p.getY(),p.getZ()); }
        @Override public PathNodeType getNodeType(PathContext context,int x,int y,int z,MobEntity mob) {
            misses++;
            lastContext=context;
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
        assertExpectedTransform(c);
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
            assertExpectedTransform(c);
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
            CrossedNomad.LOGGER.info("NATIVE_PROVIDER_ORIGINAL_CONTROL variant={} first={} next={} firstCalls={} calls={} misses={} replacementRegistered={}",
                    System.getenv("NATIVE_CACHE_CONTROL_VARIANT"),first,next,before,direct[0],maker.misses,
                    LandPathNodeTypesRegistry.getPathNodeTypeProvider(block)==replacement);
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

    @GameTest(templateName=ARENA,batchId="native_land_node_cache_world_lifecycle_control",tickLimit=40,required=true)
    public void nativeWorldCacheLifecycleControl(TestContext c) {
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
            assertExpectedTransform(c);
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
            CrossedNomad.LOGGER.info("NATIVE_PROVIDER_ORIGINAL_CONTROL variant={} first={} next={} firstCalls={} calls={} misses={} replacementRegistered={}",
                    System.getenv("NATIVE_CACHE_CONTROL_VARIANT"),first,next,before,direct[0],maker.misses,
                    LandPathNodeTypesRegistry.getPathNodeTypeProvider(block)==replacement);
            c.assertTrue(LandPathNodeTypesRegistry.getPathNodeTypeProvider(block)==replacement,
                    "Replacement provider must actually be installed");
            c.assertTrue(maker.misses==2,"New search must dispatch actual virtual miss");
            var worldCache=c.getWorld().getPathNodeTypeCache();
            c.assertTrue(contextCache(maker.lastContext)==worldCache,
                    "Actual native PathContext must hold ServerWorld's existing cache object");
            int priorInvalidation=direct[0];
            c.assertTrue(next==first && priorInvalidation==before,
                    "NATIVE_WORLD_CACHE_NOT_STALE: expected original reproduced stale world cache, got "+next+" calls="+direct[0]);
            // Isolate the second cache: invalidating only its native entry does
            // not alter the current per-search map. No production change.
            worldCache.invalidate(p);
            c.assertTrue(maker.lookup(p)==next && maker.misses==2 && direct[0]==priorInvalidation,
                    "World-cache invalidation must NOT invalidate the still-active per-search map");
            maker.clear();
            initialized=false;
            maker.init(new ChunkCache(c.getWorld(),p.add(-8,-4,-8),p.add(8,6,8)),mob);
            initialized=true;
            PathNodeType refreshed=maker.lookup(p);
            c.assertTrue(maker.misses==3 && direct[0]>priorInvalidation && refreshed!=first,
                    "After ONLY native world-cache invalidation and a fresh search, replacement must be consulted: "
                    +first+" -> "+refreshed+" calls="+direct[0]);
            CrossedNomad.LOGGER.info("NATIVE_WORLD_CACHE_CONTROL_OK variant={} first={} beforeInvalidation={} afterInvalidation={} calls={} misses={} replacementRegistered=true contextWorldCacheIdentity=true activeSearchRetained=true",
                    System.getenv("NATIVE_CACHE_CONTROL_VARIANT"),first,next,refreshed,direct[0],maker.misses);
        } finally {
            try { if(initialized) maker.clear(); }
            finally {
                restoreProvider(block,previous);
                c.getWorld().getPathNodeTypeCache().invalidate(p);
                mob.discard();
            }
        }
        c.complete();
    }

    private static Object contextCache(PathContext context) {
        try {
            var fields=java.util.Arrays.stream(PathContext.class.getDeclaredFields())
                    .filter(f->f.getType()==net.minecraft.entity.ai.pathing.PathNodeTypeCache.class).toList();
            if(fields.size()!=1)throw new AssertionError("Ambiguous native context cache field");
            fields.getFirst().setAccessible(true);
            return fields.getFirst().get(context);
        } catch(ReflectiveOperationException ex){throw new AssertionError("Cannot inspect native context",ex);}
    }

    private static void assertExpectedTransform(TestContext c) {
        String variant=System.getenv("NATIVE_CACHE_CONTROL_VARIANT");
        if(!"base".equals(variant)&&!"candidate".equals(variant))throw new AssertionError("Unknown control variant "+variant);
        try {
            Class<?> plugin=Class.forName("com.branrod.crossednomad.transform.NativeLandNodeCachePlugin");
            c.assertTrue("candidate".equals(variant) && Boolean.TRUE.equals(plugin.getMethod("wasApplied").invoke(null)),
                    "Expected candidate transform must be applied; baseline must not contain it");
        } catch(ClassNotFoundException ex) {
            c.assertTrue("base".equals(variant),"Candidate transform class missing");
        } catch(ReflectiveOperationException ex) {throw new AssertionError("Cannot read candidate application marker",ex);}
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
