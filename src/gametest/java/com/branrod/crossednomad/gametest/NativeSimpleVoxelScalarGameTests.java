package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.transform.NativeSimpleVoxelScalarPlugin;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.Map;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.entity.ai.pathing.PathContext;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction.Axis;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.*;
import net.minecraft.world.GameMode;
import net.minecraft.world.chunk.ChunkCache;

public final class NativeSimpleVoxelScalarGameTests implements FabricGameTest {
    private static final String ARENA="crossed_nomad_gametest:large_empty";
    private static SimpleVoxelShape simple(VoxelSet set) {
        try {
            var ctor=SimpleVoxelShape.class.getDeclaredConstructor(VoxelSet.class);
            ctor.setAccessible(true);
            return ctor.newInstance(set);
        } catch(ReflectiveOperationException ex){throw new AssertionError("Cannot construct native simple shape",ex);}
    }
    private static double scalar(VoxelShape shape,Axis axis,int index) {
        try {
            var method=VoxelShape.class.getDeclaredMethod("getPointPosition",Axis.class,int.class);
            method.setAccessible(true);
            return (double)method.invoke(shape,axis,index);
        } catch(InvocationTargetException ex) {
            if(ex.getCause() instanceof RuntimeException cause)throw cause;
            throw new AssertionError(ex.getCause());
        } catch(ReflectiveOperationException ex){throw new AssertionError("Cannot call actual native virtual scalar",ex);}
    }
    private static void equal(TestContext c,double a,double b,String what) {
        c.assertTrue(Double.doubleToRawLongBits(a)==Double.doubleToRawLongBits(b),what+": "+a+" vs "+b);
    }
    private static final class CustomShape extends VoxelShape {
        int calls;
        CustomShape(VoxelSet set){super(set);}
        @Override public DoubleList getPointPositions(Axis axis){
            calls++;
            return DoubleArrayList.wrap(new double[]{-0.25,0.375,1.625});
        }
    }
    @GameTest(templateName=ARENA,batchId="native_voxel_scalar_real_shapes",tickLimit=40,required=true)
    public void exactNativeScalarBoundsAndSubclassDispatch(TestContext c) {
        BitSetVoxelSet set=BitSetVoxelSet.create(3,7,16,0,0,0,1,2,3);
        SimpleVoxelShape shape=simple(set);
        c.assertTrue(NativeSimpleVoxelScalarPlugin.wasApplied(),"Native voxel transform did not apply");
        for(Axis a:Axis.values()){
            var original=shape.getPointPositions(a);
            c.assertTrue(original!=shape.getPointPositions(a),"Public native list identity must remain fresh");
            for(int i:new int[]{Integer.MIN_VALUE,-1,0,1,2,set.getSize(a),Integer.MAX_VALUE})
                equal(c,scalar(shape,a,i),original.getDouble(i),"Raw scalar bits for "+a+" "+i);
            equal(c,shape.getMin(a),original.getDouble(set.getMin(a)),"Actual native minimum");
            equal(c,shape.getMax(a),original.getDouble(set.getMax(a)),"Actual native maximum");
        }
        set.set(2,6,15);
        equal(c,shape.getMax(Axis.Y),1.0D,"Real changed voxel occupancy must update maximum");
        SimpleVoxelShape zero=simple(new BitSetVoxelSet(0,1,1));
        String nativeMessage;
        try {zero.getPointPositions(Axis.X);throw new AssertionError("Expected native invalid dimension");}
        catch(IllegalArgumentException ex){nativeMessage=ex.getMessage();}
        try {scalar(zero,Axis.X,0);throw new AssertionError("Expected same native invalid dimension");}
        catch(IllegalArgumentException ex){c.assertTrue(nativeMessage.equals(ex.getMessage()),"Invalid dimension message differs");}
        CustomShape custom=new CustomShape(new BitSetVoxelSet(2,2,2));
        equal(c,scalar(custom,Axis.X,1),0.375,"Custom subclass dispatch must retain own list");
        c.assertTrue(custom.calls==1,"Custom subclass must be consulted exactly once");
        VoxelShape irregular=VoxelShapes.cuboid(0.13,0.17,0.21,0.82,0.67,0.91);
        VoxelShape shifted=shape.offset(0.13,0.17,0.21);
        for(VoxelShape other:new VoxelShape[]{irregular,shifted}){
            c.assertTrue(!(other instanceof SimpleVoxelShape),"Non-simple positive control required");
            for(Axis a:Axis.values())equal(c,scalar(other,a,1),other.getPointPositions(a).getDouble(1),"Non-simple shape virtual list");
        }
        CrossedNomad.LOGGER.info("NATIVE_VOXEL_SCALAR_SHAPES_OK axes=3 raw_bits=true invalid_size=true custom_dispatch=true public_lists_fresh=true live_voxels=true");
        c.complete();
    }

    @GameTest(templateName=ARENA,batchId="native_voxel_scalar_collision_and_path",tickLimit=60,required=true)
    public void realCollisionHeightsAndFreshRouteAfterOpening(TestContext c) {
        for(int x=1;x<=14;x++)for(int z=3;z<=9;z++){
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<=5;y++)c.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
        BlockPos local=new BlockPos(3,1,6),support=c.getAbsolutePos(local);
        int simpleCount=0;
        for(Block block:new Block[]{Blocks.STONE,Blocks.STONE_SLAB,Blocks.OAK_STAIRS,Blocks.OAK_FENCE,Blocks.WHITE_CARPET,Blocks.AIR}){
            c.setBlockState(local,block);
            var shape=c.getWorld().getBlockState(support).getCollisionShape(c.getWorld(),support);
            if(shape instanceof SimpleVoxelShape)simpleCount++;
            double expected=support.getY();
            if(!shape.isEmpty()){
                double max=shape.getBoundingBoxes().stream().mapToDouble(b->b.maxY).max().orElseThrow();
                expected+=max;
            }
            equal(c,LandPathNodeMaker.getFeetY(c.getWorld(),support.up()),expected,"Actual feet collision height "+block);
        }
        c.assertTrue(simpleCount>=1,"Physical shape test must exercise simple collision shapes");
        c.setBlockState(local,Blocks.STONE);
        for(int x=1;x<=14;x++){
            for(int y=2;y<=5;y++){c.setBlockState(new BlockPos(x,y,3),Blocks.BEDROCK);c.setBlockState(new BlockPos(x,y,9),Blocks.BEDROCK);}
            for(int z=3;z<=9;z++)c.setBlockState(new BlockPos(x,5,z),Blocks.BEDROCK);
        }
        for(int z=3;z<=9;z++)for(int y=2;y<=5;y++){
            c.setBlockState(new BlockPos(1,y,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(14,y,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(7,y,z),Blocks.BEDROCK);
        }
        NamedCrewCrossedEntity actor=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,new BlockPos(3,2,6));
        actor.setAiDisabled(true);actor.setPersistent();actor.setOnGround(true);
        PlayerEntity target=c.createMockPlayer(GameMode.SURVIVAL);
        target.refreshPositionAndAngles(Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(11,2,6))),0,0);
        target.setInvulnerable(true);target.setOnGround(true);actor.setTarget(target);
        c.runAtTick(3,()->{
            c.assertTrue(NativeSimpleVoxelScalarPlugin.wasApplied(),"Transform must be active in actual path search");
            Path before=CrossedNaturalPathProbe.findFreshPathTo(actor,target,0);
            c.assertTrue(before==null||!before.reachesTarget(),"Sealed native corridor must not produce complete route");
            for(int y=2;y<=4;y++)c.setBlockState(new BlockPos(7,y,6),Blocks.AIR);
            Path after=CrossedNaturalPathProbe.findFreshPathTo(actor,target,0);
            c.assertTrue(after!=null&&after.reachesTarget()&&CrossedNavigationHelper.isEntireTerrainSafePath(actor,after,actor.getMaximumPlannedDrop()),
                    "Actual newly opened corridor must yield fresh safe complete native route");
            CrossedNomad.LOGGER.info("NATIVE_VOXEL_SCALAR_PATH_OK sealed_incomplete=true open_complete=true safe=true");
            actor.discard();target.discard();c.complete();
        });
    }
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


    @GameTest(templateName=ARENA,batchId="native_voxel_dynamic_provider_lifecycle",tickLimit=40,required=true)
    public void nativeVoxelPreservesWorldCacheProviderLifecycle(TestContext c) {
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
            c.assertTrue(NativeSimpleVoxelScalarPlugin.wasApplied(),"Native voxel transform must be applied");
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
                    "scalar",first,next,before,direct[0],maker.misses,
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
                    "scalar",first,next,refreshed,direct[0],maker.misses);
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
