package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Independent diagnostic: no forced path, no planted paid block, no disabled AI. */
public final class NamedCrewEquippedDistantStairGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName=ARENA, batchId="equipped_distant_paid_stair", tickLimit=650, required=true)
    public void equippedDistantFollowerUsesRealCompletedPaidStair(TestContext c) {
        // The complete 32x16x16 template is a physically bounded dry arena.
        // Retain the original interior, apron, deck and actor coordinates;
        // prevent the earlier off-template descent and unobservable placement.
        for(int x=0;x<32;x++) for(int z=0;z<16;z++) for(int y=0;y<16;y++) {
            boolean shell=x==0||x==31||z==0||z==15||y==0||y==15;
            c.setBlockState(new BlockPos(x,y,z), shell?Blocks.BEDROCK:y==1?Blocks.STONE:Blocks.AIR);
        }
        for(int z=4;z<=13;z++) c.setBlockState(new BlockPos(5,2,z), Blocks.STONE);
        for(int x=6;x<=30;x++) for(int z=4;z<=13;z++) for(int y=2;y<=8;y++)
            c.setBlockState(new BlockPos(x,y,z), Blocks.BEDROCK);
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(18.5,9,12.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(4,2,7),player);
        UUID builderId=builder.getUuid(), playerId=player.getUuid();
        int builderMaterial=builder.getBuildBlocksAvailable();
        NamedCrewCrossedEntity[] follower={null};
        UUID[] followerId={null};
        int[] followerMaterial={0}, spawned={-1}, upper={-1,-1}, direction={1}, paid={0};
        Vec3d[] previous={builder.getPos(),null,player.getPos()};
        Set<BlockPos> builderContacts=new HashSet<>(), paidCells=new HashSet<>(), builderPaid=new HashSet<>(), followerContacts=new HashSet<>();
        double[] travel={0}, lowerTravel={0};
        int[] lowerTicks={0}, maxGroundY={Integer.MIN_VALUE}, lastGroundY={Integer.MIN_VALUE};
        int[] lastCommits={-1}, lastRecovery={-1};
        BlockPos arenaMin=c.getAbsolutePos(new BlockPos(0,0,0)), arenaMax=c.getAbsolutePos(new BlockPos(31,15,15));
        int yTop=c.getAbsolutePos(new BlockPos(6,9,4)).getY();
        int xWall=c.getAbsolutePos(new BlockPos(6,9,4)).getX();
        int minZ=c.getAbsolutePos(new BlockPos(6,9,4)).getZ(),maxZ=c.getAbsolutePos(new BlockPos(6,9,13)).getZ();
        double minX=c.getAbsolute(new Vec3d(18.5,9,12.5)).x,maxX=c.getAbsolute(new Vec3d(29.25,9,12.5)).x;
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            if(player.getX()>=maxX) direction[0]=-1;
            else if(player.getX()<=minX) direction[0]=1;
            player.move(MovementType.SELF,new Vec3d(.275*direction[0],-.08,0));
            double step=player.getPos().distanceTo(previous[2]);
            c.assertTrue(player.isAlive()&&player.getUuid().equals(playerId)&&player.isOnGround()&&step>=.20&&step<=.276,"live supported moving runner lost");
            travel[0]+=step;previous[2]=player.getPos();
            int commits=builder.getEquippedDiagnosticCommits()+(follower[0]==null?0:follower[0].getEquippedDiagnosticCommits());
            int recovered=builder.getEquippedDiagnosticRecovered()+(follower[0]==null?0:follower[0].getEquippedDiagnosticRecovered());
            int initial=builderMaterial+(follower[0]==null?0:followerMaterial[0]);
            int available=builder.getBuildBlocksAvailable()+(follower[0]==null?0:follower[0].getBuildBlocksAvailable());
            // All successful debits and genuine recovery increments are read
            // from the actual commit/recovery transitions, not net loss.
            c.assertTrue(initial+recovered==available+commits,
                    "EQUIPPED_STAIR_INVALID stock conservation tick="+tick+" initial="+initial+" recovered="+recovered+" available="+available+" commits="+commits);
            paidCells.clear();
            for(int x=0;x<32;x++)for(int z=0;z<16;z++)for(int y=0;y<16;y++){
                BlockPos p=c.getAbsolutePos(new BlockPos(x,y,z));
                if(c.getWorld().getBlockState(p).isOf(Blocks.COBBLESTONE))paidCells.add(p);
            }
            c.assertTrue(paidCells.size()==commits,
                    "EQUIPPED_STAIR_INVALID cumulative debit/live support mismatch tick="+tick+" commits="+commits+" recovered="+recovered+" live="+paidCells.size()+" cells="+paidCells);
            c.assertTrue(paidCells.containsAll(builderPaid),"EQUIPPED_STAIR_INVALID completed paid prefix was removed");
            paid[0]=commits;
            if(follower[0]==null){builderPaid.clear();builderPaid.addAll(paidCells);}
            if(commits!=lastCommits[0]||recovered!=lastRecovery[0]||tick%20==0){
                CrossedNomad.LOGGER.info("EQUIPPED_STAIR_ACCOUNT tick={} initial={} available={} commits={} recovered={} live={} builderCommits={} followerCommits={}",tick,initial,available,commits,recovered,paidCells.size(),builder.getEquippedDiagnosticCommits(),follower[0]==null?0:follower[0].getEquippedDiagnosticCommits());
                lastCommits[0]=commits;lastRecovery[0]=recovered;
            }
            for(int i=0;i<2;i++){
                NamedCrewCrossedEntity mob=i==0?builder:follower[0];
                if(mob==null)continue;
                c.assertTrue(mob.isAlive()&&mob.getUuid().equals(i==0?builderId:followerId[0])&&mob.getTarget()==player,"actor identity/target lost");
                c.assertTrue(mob.getPos().distanceTo(previous[i])<=1.15,"nonphysical displacement");
                c.assertTrue(!c.getWorld().getBlockCollisions(mob,mob.getBoundingBox().contract(.015)).iterator().hasNext(),"actor collision");
                BlockPos cell=mob.getBlockPos();
                c.assertTrue(cell.getX()>arenaMin.getX()&&cell.getX()<arenaMax.getX()
                        &&cell.getY()>arenaMin.getY()&&cell.getY()<arenaMax.getY()
                        &&cell.getZ()>arenaMin.getZ()&&cell.getZ()<arenaMax.getZ(),
                        "EQUIPPED_STAIR_INVALID physical actor escaped bounded arena");
                if(i==1){
                    if(mob.isOnGround()){
                        lastGroundY[0]=mob.getBlockY();
                        maxGroundY[0]=Math.max(maxGroundY[0],lastGroundY[0]);
                    }
                    if(mob.getTraversalGoal().getEquippedStairWitnessTick()>=0
                            &&mob.getTraversalGoal().isEquippedStairOwnedLower()){
                        lowerTicks[0]++;lowerTravel[0]+=mob.getPos().distanceTo(previous[i]);
                    }
                }
                previous[i]=mob.getPos();
                BlockPos support=mob.getBlockPos().down();
                if(mob.isOnGround()&&builderPaid.contains(support)&&c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE)&&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob)){
                    Set<BlockPos> contacts=i==0?builderContacts:followerContacts;
                    if(contacts.add(support.toImmutable()))CrossedNomad.LOGGER.info("EQUIPPED_STAIR_CONTACT tick={} actor={} support={} material={}",tick,i,support,mob.getBuildBlocksAvailable());
                }
                if(upper[i]<0&&mob.isOnGround()&&mob.getBlockY()>=yTop&&mob.getBlockX()>=xWall&&mob.getBlockZ()>=minZ&&mob.getBlockZ()<=maxZ)upper[i]=tick;
            }
            if(follower[0]==null&&upper[0]>=0&&builderPaid.size()>=5&&builderContacts.containsAll(builderPaid)){
                BlockPos spawn=c.getAbsolutePos(new BlockPos(24,2,2));
                c.assertTrue(builderPaid.stream().allMatch(p->p.getSquaredDistance(spawn)>144),"distant fixture source too close to paid stair");
                follower[0]=spawn(c,new BlockPos(24,2,2),player);
                followerId[0]=follower[0].getUuid();followerMaterial[0]=follower[0].getBuildBlocksAvailable();
                c.assertTrue(followerMaterial[0]>0,"equipped follower must actually have material");
                previous[1]=follower[0].getPos();spawned[0]=tick;
                follower[0].addCommandTag("crossed_nomad.equipped_stair_witness");
                CrossedNomad.LOGGER.info("EQUIPPED_STAIR_BUILDER tick={} paid={} contacts={} followerId={} material={} pos={}",tick,builderPaid,builderContacts,followerId[0],followerMaterial[0],follower[0].getPos());
            }
            if(tick%20==0&&follower[0]!=null){
                var path=follower[0].getNavigation().getCurrentPath();
                CrossedNomad.LOGGER.info("EQUIPPED_STAIR_TRACE tick={} pos={} grounded={} material={} path={} reaches={} end={} witness={} goal={}",tick,follower[0].getPos(),follower[0].isOnGround(),follower[0].getBuildBlocksAvailable(),path==null?0:System.identityHashCode(path),path!=null&&path.reachesTarget(),path==null||path.getEnd()==null?null:path.getEnd().getBlockPos(),follower[0].getTraversalGoal().getEquippedStairWitnessTick(),follower[0].getTraversalGoal().getDebugStateKey());
            }
            if(upper[1]>=0){
                c.assertTrue(travel[0]>5,"moving runner travel missing");
                CrossedNomad.LOGGER.info("EQUIPPED_STAIR_PASS builder={} follower={} spawned={} witness={} contacts={} material={} paid={}",upper[0],upper[1],spawned[0],follower[0].getTraversalGoal().getEquippedStairWitnessTick(),followerContacts,follower[0].getBuildBlocksAvailable(),paid[0]);
                builder.discard();follower[0].discard();player.discard();c.complete();return;
            }
            if(tick>=600){
                long witness=follower[0]==null?-1:follower[0].getTraversalGoal().getEquippedStairWitnessTick();
                long last=follower[0]==null?-1:follower[0].getTraversalGoal().getEquippedStairLastWitnessTick();
                int witnesses=follower[0]==null?0:follower[0].getTraversalGoal().getEquippedStairWitnessCount();
                boolean sustained=witnesses>=2&&last-witness>=40&&lowerTicks[0]>=20&&lowerTravel[0]>=3
                        &&c.getWorld().getTime()-last<=100&&lastGroundY[0]<yTop;
                String verdict=sustained?"EQUIPPED_STAIR_RED":"EQUIPPED_STAIR_INVALID";
                c.throwGameTestException(verdict+" builder="+upper[0]+" spawned="+spawned[0]+" firstWitness="+witness+" lastWitness="+last+" witnesses="+witnesses+" lowerTicks="+lowerTicks[0]+" lowerTravel="+lowerTravel[0]+" maxGroundY="+maxGroundY[0]+" lastGroundY="+lastGroundY[0]+" builderPaid="+builderPaid.size()+" contacts="+builderContacts.size()+" followerContacts="+followerContacts.size()+" paid="+paid[0]+" recovered="+recovered+" live="+paidCells.size());
            }
        });
    }

    private static NamedCrewCrossedEntity spawn(TestContext c,BlockPos pos,PlayerEntity player){
        NamedCrewCrossedEntity mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,pos);
        GameTestEntityAccess.restoreDefaultGoals(mob);GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(pos.getX()+.5,pos.getY(),pos.getZ()+.5)),-90,0);
        mob.setPersistent();mob.setOnGround(true);mob.refreshBuildBlockBudget();mob.setTarget(player);
        mob.addCommandTag("crossed_nomad.equipped_stair_accounting");return mob;
    }
}
