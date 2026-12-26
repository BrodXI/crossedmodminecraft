package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.registry.RegistryKey;
import java.util.Map;
import java.util.List;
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

/** Real equipped stair adoption regression, no counterfactual searches or production test APIs. */
public final class NamedCrewEquippedStairAdoptionGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName=ARENA, batchId="equipped_real_paid_stair_adoption", tickLimit=650, required=true)
    public void equippedFollowerPhysicallyReusesCompletedPaidStair(TestContext c) {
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
        double[] travel={0};
        int[] lastCommits={-1}, lastRecovery={-1};
        long[] adoptedAt={-1}, previousProbeCount={0};
        long[] leaseExpires={-1}, leaseSequence={-1};
        BlockPos arenaMin=c.getAbsolutePos(new BlockPos(0,0,0)), arenaMax=c.getAbsolutePos(new BlockPos(31,15,15));
        Set<BlockPos> expectedPrefix=new HashSet<>();
        for(int i=0;i<5;i++) expectedPrefix.add(c.getAbsolutePos(new BlockPos(5,3+i,8+i)));
        BlockPos expectedTop=c.getAbsolutePos(new BlockPos(5,7,12));
        BlockPos expectedExit=c.getAbsolutePos(new BlockPos(6,9,12));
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
            int commits=ledger(builder).crossedNomad$equippedCommitted()+(follower[0]==null?0:ledger(follower[0]).crossedNomad$equippedCommitted());
            int recovered=ledger(builder).crossedNomad$equippedRecovered()+(follower[0]==null?0:ledger(follower[0]).crossedNomad$equippedRecovered());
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
                CrossedNomad.LOGGER.info("EQUIPPED_STAIR_ACCOUNT tick={} initial={} available={} commits={} recovered={} live={} builderCommits={} followerCommits={}",tick,initial,available,commits,recovered,paidCells.size(),ledger(builder).crossedNomad$equippedCommitted(),follower[0]==null?0:ledger(follower[0]).crossedNomad$equippedCommitted());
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
                previousProbeCount[0]=follower[0].getTraversalGoal().getFreshProbeCount();
                c.assertTrue(builderPaid.equals(expectedPrefix)&&builderContacts.containsAll(expectedPrefix)
                        &&ledger(builder).crossedNomad$equippedCommitted()==5,"expected real five-step paid prefix");
                c.assertTrue(ledger(follower[0]).crossedNomad$equippedCommitted()==0,"follower started with a debit");
                CrossedNomad.LOGGER.info("EQUIPPED_STAIR_BUILDER tick={} paid={} contacts={} followerId={} material={} pos={}",tick,builderPaid,builderContacts,followerId[0],followerMaterial[0],follower[0].getPos());
            }
            if(follower[0]!=null){
                var mob=follower[0];
                var goal=mob.getTraversalGoal();
                long now=c.getWorld().getTime(), probes=goal.getFreshProbeCount();
                Object approach=read(goal,"completedStairApproach");
                if(adoptedAt[0]<0&&approach!=null){
                    var top=(CrossedTerrainCoordinator.CompletedStairTop)call(approach,"top");
                    var objective=(TraversalObjective)call(approach,"objective");
                    var path=(Path)call(approach,"path");
                    long request=(Long)call(approach,"request"), proof=(Long)call(approach,"proofAt");
                    Object lease=readLiveLease(c,builderId);
                    c.assertTrue(lease!=null,"actual completed top lease missing at adoption");
                    long expiry=(Long)call(lease,"expiresAt"), seq=(Long)call(lease,"sequence");
                    c.assertTrue("COMPLETED".equals(call(lease,"actionType"))&&builderId.equals(call(lease,"owner"))
                            &&playerId.equals(call(lease,"objectiveToken"))&&expectedTop.equals(call(lease,"actionBlock"))
                            &&((List<?>)call(lease,"committedCells")).contains(expectedTop)
                            &&expiry>now&&now>=expiry-100,"same live top-step lease missing");
                    c.assertTrue(builder.isOnGround()&&builder.getBlockY()>=yTop&&builderPaid.equals(expectedPrefix)
                            &&builderContacts.containsAll(expectedPrefix)&&paidCells.containsAll(expectedPrefix),
                            "real paid prefix/owner not live");
                    c.assertTrue(top.support().equals(expectedTop)&&top.stand().equals(expectedExit)
                            &&objective.target()==player&&objective.token().equals(playerId)
                            &&proof==now&&(Long)read(goal,"lastFreshProbeAt")==now
                            &&probes-previousProbeCount[0]>=2,"missing contemporaneous admitted native approach proof");
                    c.assertTrue(path!=null&&!path.isFinished()&&path.reachesTarget()
                            &&expectedExit.equals(path.getTarget())&&path.getEnd()!=null
                            &&expectedExit.equals(path.getEnd().getBlockPos())&&path.getLength()>=2
                            &&path.getNode(path.getLength()-2).getBlockPos().equals(expectedTop.up())
                            &&CrossedNavigationHelper.isEntireTerrainSafePath(mob,path,mob.getMaximumPlannedDrop())
                            &&read(goal,"ownedPath")==path&&((Long)read(goal,"ownedRequest"))==request
                            &&mob.getNavigation().getCurrentPath()==path
                            &&mob.getNavigation() instanceof CrossedNavigationRequest nav
                            &&nav.crossedNomad$getRequestRevision()==request,"actual certified owned route missing");
                    c.assertTrue(mob.getBuildBlocksAvailable()==followerMaterial[0]&&followerMaterial[0]>0,
                            "equipped adoption spent material");
                    adoptedAt[0]=now;leaseExpires[0]=expiry;leaseSequence[0]=seq;
                    CrossedNomad.LOGGER.info("EQUIPPED_STANDARD_ADOPT fixture={} world={} actor={} target={} material={} support={} exit={} nodes={} request={} seq={} expiry={} probes={}",
                            tick,now,mob.getUuid(),playerId,mob.getBuildBlocksAvailable(),top.support(),top.stand(),
                            path.getLength(),request,seq,expiry,probes-previousProbeCount[0]);
                }
                previousProbeCount[0]=probes;
            }
            if(upper[1]>=0){
                c.assertTrue(travel[0]>5&&adoptedAt[0]>=0&&adoptedAt[0]<leaseExpires[0],
                        "missing real timely equipped staircase adoption");
                c.assertTrue(followerContacts.containsAll(expectedPrefix)&&ledger(follower[0]).crossedNomad$equippedCommitted()==0
                        &&follower[0].getBuildBlocksAvailable()==followerMaterial[0]&&commits==5&&paidCells.equals(expectedPrefix),
                        "follower did not physically reuse every paid cell at zero cost");
                CrossedNomad.LOGGER.info("EQUIPPED_STANDARD_PASS builder={} follower={} adopted={} lease={} expiry={} contacts={} available={} recovered={} commits={} live={}",
                        upper[0],upper[1],adoptedAt[0],leaseSequence[0],leaseExpires[0],followerContacts,available,recovered,commits,paidCells.size());
                builder.discard();follower[0].discard();player.discard();c.complete();return;
            }
            if(tick>=600){
                c.throwGameTestException("EQUIPPED_STANDARD_FAILED builder="+upper[0]+" spawned="+spawned[0]
                        +" adopted="+adoptedAt[0]+" contacts="+followerContacts+" commits="+commits+" live="+paidCells.size());
            }
        });
    }

    private static EquippedStairLedgerAccess ledger(NamedCrewCrossedEntity actor) {
        return (EquippedStairLedgerAccess)(Object)actor;
    }

    // Read-only test-source reflection, on the server test thread. No cleanup,
    // path request, lease renewal or ownership mutation is performed.
    private static Object read(Object owner,String name) {
        try {
            Class<?> type=owner instanceof Class<?> cls?cls:owner.getClass();
            var field=type.getDeclaredField(name);field.setAccessible(true);
            return field.get(owner instanceof Class<?>?null:owner);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("test field "+name,ex);}
    }
    private static Object call(Object owner,String name) {
        return call(owner,name,new Class<?>[0]);
    }
    private static Object call(Object owner,String name,Class<?>[] types,Object... args) {
        try{
            var method=owner.getClass().getDeclaredMethod(name,types);method.setAccessible(true);
            return method.invoke(owner,args);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("test accessor "+name,ex);}
    }
    private static Object readLiveLease(TestContext c,UUID owner) {
        var servers=(Map<?,?>)read(CrossedTerrainCoordinator.class,"SERVER_STATES");
        Object server=servers.get(c.getWorld().getServer());
        Object dimension=server==null?null:call(server,"findDimension",new Class<?>[]{RegistryKey.class},c.getWorld().getRegistryKey());
        return dimension==null?null:call(dimension,"route",new Class<?>[]{UUID.class},owner);
    }

    private static NamedCrewCrossedEntity spawn(TestContext c,BlockPos pos,PlayerEntity player){
        NamedCrewCrossedEntity mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,pos);
        GameTestEntityAccess.restoreDefaultGoals(mob);GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(pos.getX()+.5,pos.getY(),pos.getZ()+.5)),-90,0);
        mob.setPersistent();mob.setOnGround(true);mob.refreshBuildBlockBudget();mob.setTarget(player);
        mob.addCommandTag("crossed_nomad.equipped_stair_accounting");return mob;
    }
}
