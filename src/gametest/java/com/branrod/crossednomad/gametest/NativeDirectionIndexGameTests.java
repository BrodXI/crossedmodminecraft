package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.transform.NativeDirectionIndexPlugin;
import com.branrod.crossednomad.mixin.NativeDirectionArrayAccess;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.chunk.ChunkCache;

public final class NativeDirectionIndexGameTests implements FabricGameTest {
    private static final String ARENA="crossed_nomad_gametest:large_empty";
    private static String xyz(int x,int y,int z){return x+","+y+","+z;}
    private static String xyz(PathNode n){return xyz(n.x,n.y,n.z);}
    private static String path(int x,int y,int z,Direction d){return "path:"+xyz(x,y,z)+":"+d.name();}
    private static String adjacent(PathNode n){return "adjacent:"+xyz(n);}
    private static String diagonal(PathNode a,PathNode b){return "diagonal:"+xyz(a)+":"+xyz(b);}
    private static String accepted(PathNode n){return "diagonal-node:"+xyz(n);}
    private static PathNode offset(PathNode origin,Direction a,Direction b){
        return new PathNode(origin.x+a.getOffsetX()+(b==null?0:b.getOffsetX()),origin.y,
            origin.z+a.getOffsetZ()+(b==null?0:b.getOffsetZ()));
    }
    private static final class RecordingMaker extends LandPathNodeMaker {
        final List<String> trace=new ArrayList<>();
        final String rejected;
        RecordingMaker(String rejected){this.rejected=rejected;}
        @Override protected PathNode getPathNode(int x,int y,int z,int maxYStep,double feetY,Direction direction,PathNodeType type){
            trace.add(path(x,y,z,direction));
            return new PathNode(x,y,z);
        }
        @Override protected boolean isValidAdjacentSuccessor(PathNode candidate,PathNode origin){
            trace.add(adjacent(candidate));return !xyz(candidate).equals(rejected);
        }
        @Override protected boolean isValidDiagonalSuccessor(PathNode origin,PathNode a,PathNode b){
            trace.add(diagonal(a,b));return !xyz(a).equals(rejected);
        }
        @Override protected boolean isValidDiagonalSuccessor(PathNode node){
            trace.add(accepted(node));return true;
        }
    }
    @GameTest(templateName=ARENA,batchId="native_direction_index_callback_order",tickLimit=40,required=true)
    public void nativeSuccessorCallbacksAndOutputPreserveIteratorOrder(TestContext c){
        for(int x=1;x<=10;x++)for(int z=1;z<=10;z++){
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            c.setBlockState(new BlockPos(x,2,z),Blocks.AIR);
            c.setBlockState(new BlockPos(x,3,z),Blocks.AIR);
        }
        NamedCrewCrossedEntity actor=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,new BlockPos(5,2,5));
        actor.setAiDisabled(true);actor.setOnGround(true);
        BlockPos p=c.getAbsolutePos(new BlockPos(5,2,5));
        PathNode origin=new PathNode(p.getX(),p.getY(),p.getZ());
        List<Direction> nativeOrder=new ArrayList<>();
        for(Direction d:Direction.Type.HORIZONTAL)nativeOrder.add(d);
        Direction[] array=((NativeDirectionArrayAccess)(Object)Direction.Type.HORIZONTAL).crossed$getNativeFacingArray();
        c.assertTrue(nativeOrder.equals(Arrays.asList(array))&&nativeOrder.size()==4,"Actual backing array order differs from native iterator");
        c.assertTrue(((NativeDirectionArrayAccess)(Object)Direction.Type.HORIZONTAL).crossed$getNativeFacingArray()==array,"Must not copy direction array");
        String rejected=xyz(offset(origin,nativeOrder.getFirst(),null));
        RecordingMaker maker=new RecordingMaker(rejected);
        maker.init(new ChunkCache(c.getWorld(),p.add(-5,-2,-5),p.add(5,5,5)),actor);
        try{
            c.assertTrue(NativeDirectionIndexPlugin.wasApplied(),"Exact native direction transform did not apply");
            List<String> expectedCalls=new ArrayList<>(),expectedNodes=new ArrayList<>();
            for(Direction d:nativeOrder){
                PathNode a=offset(origin,d,null);expectedCalls.add(path(a.x,a.y,a.z,d));expectedCalls.add(adjacent(a));
                if(!xyz(a).equals(rejected))expectedNodes.add(xyz(a));
            }
            for(Direction d:nativeOrder){
                Direction b=d.rotateYClockwise();
                PathNode a=offset(origin,d,null),other=offset(origin,b,null);
                expectedCalls.add(diagonal(a,other));
                if(!xyz(a).equals(rejected)){
                    PathNode n=offset(origin,d,b);
                    expectedCalls.add(path(n.x,n.y,n.z,d));expectedCalls.add(accepted(n));expectedNodes.add(xyz(n));
                }
            }
            PathNode[] output=new PathNode[16];
            int count=maker.getSuccessors(output,origin);
            List<String> actualNodes=Arrays.stream(output).limit(count).map(NativeDirectionIndexGameTests::xyz).toList();
            c.assertTrue(count==6&&actualNodes.equals(expectedNodes),"Native output order or skipped successor differs: "+actualNodes);
            c.assertTrue(maker.trace.equals(expectedCalls),"Native virtual callback sequence differs: "+maker.trace);
            CrossedNomad.LOGGER.info("NATIVE_DIRECTION_INDEX_CALLBACKS_OK count={} callbacks={} rejected_adjacent=true rejected_diagonal=true native_array_identity=true",count,maker.trace.size());
        }finally{maker.clear();actor.discard();}
        c.complete();
    }

    @GameTest(templateName=ARENA,batchId="native_direction_index_physical_path",tickLimit=60,required=true)
    public void realNativeRouteRespectsSealedAndOpenedCollision(TestContext c){
        for(int x=1;x<=14;x++)for(int z=3;z<=9;z++){
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<=5;y++)c.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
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
            try{
                c.assertTrue(NativeDirectionIndexPlugin.wasApplied(),"Native loop transform must be active");
                Path before=CrossedNaturalPathProbe.findFreshPathTo(actor,target,0);
                c.assertTrue(before==null||!before.reachesTarget(),"Sealed native corridor must not produce complete route");
                for(int y=2;y<=4;y++)c.setBlockState(new BlockPos(7,y,6),Blocks.AIR);
                Path after=CrossedNaturalPathProbe.findFreshPathTo(actor,target,0);
                c.assertTrue(after!=null&&after.reachesTarget()&&CrossedNavigationHelper.isEntireTerrainSafePath(actor,after,actor.getMaximumPlannedDrop()),
                    "Opened corridor must yield fresh safe complete native route");
                CrossedNomad.LOGGER.info("NATIVE_DIRECTION_INDEX_PATH_OK sealed_incomplete=true opened_complete=true safe=true");
                c.complete();
            }finally{actor.discard();target.discard();}
        });
    }
}
