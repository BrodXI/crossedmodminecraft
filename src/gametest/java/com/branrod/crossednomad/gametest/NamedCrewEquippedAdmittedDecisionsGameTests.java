package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.ParkourTerrainRevision;
import net.minecraft.util.math.ChunkPos;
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

/** Corrected, distinct time-local decision contract. Both prior INVALID
 * tests and their acceptance assertions remain unchanged. The actual top
 * step's lease need only commit that exact top cell; independently prove all
 * five paid cells through the full ledger, live geometry and builder contacts.
 * No lease renewal or artificial movement. The natural 100-tick lease applies.
 * First actual admitted wrong choice anchors the window, which may close
 * only within that same lease's unextended natural 100-tick lifetime.
 * At least three consecutive eligible admitted lower decisions must each
 * have a contemporaneous charged proof (no skipped rejection/denial),
 * with >=24 elapsed ticks, identical lease and exit, unchanged geometry.
 * No artificial inter-proof clock cadence: actual admitted opportunities
 * are the sequence; no proof or elapsed-time prerequisite is inferred.
 * Require >=12 actual owned lower-motion ticks, >=3 blocks travel, no rise,
 * and no paid contact. The final proof closes the window, never a stale proof.
 * Later natural success still wins; failure at tick 600 is required for RED.
 */
public final class NamedCrewEquippedAdmittedDecisionsGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName=ARENA, batchId="equipped_admitted_decisions", tickLimit=650, required=true)
    public void equippedFollowerAdoptsViableStairAtConsecutiveAdmittedDecisions(TestContext c) {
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
        double[] travel={0}, lowerTravel={0}, frameFollowerTravel={0};
        int[] lowerTicks={0}, maxGroundY={Integer.MIN_VALUE}, lastGroundY={Integer.MIN_VALUE};
        int[] lastCommits={-1}, lastRecovery={-1};
        long[] windowStart={-1}, lastProof={-1}, windowRevision={-1}, qualifiedAt={-1};
        int[] proofCount={0}, windowLowerTicks={0}, lastDecision={0};
        double[] windowTravel={0}, startY={0};
        boolean[] windowBroken={false}, previousWindowOwnedLower={false};
        BlockPos[] windowExit={null};
        CrossedTerrainCoordinator.EquippedLeaseSnapshot[] windowLease={null}, lastLease={null};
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
                    frameFollowerTravel[0]=mob.getPos().distanceTo(previous[i]);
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
            // Observe exact coordinator lease identity without cleanup or new searches.
            var lease=CrossedTerrainCoordinator.equippedDiagnosticLease(builder);
            long now=c.getWorld().getTime();
            if((lease==null)!=(lastLease[0]==null)
                    ||lease!=null&&lastLease[0]!=null&&lease.identity()!=lastLease[0].identity()){
                CrossedNomad.LOGGER.info("EQUIPPED_LOCAL_LEASE_CHANGE fixture={} world={} previous={} current={}",tick,now,lastLease[0],lease);
                lastLease[0]=lease;
            }
            if(follower[0]!=null&&qualifiedAt[0]<0&&!windowBroken[0]){
                var mob=follower[0];
                var goal=mob.getTraversalGoal();
                long proof=goal.getEquippedStairLastWitnessTick();
                boolean newProof=proof>=0&&proof!=lastProof[0];
                int decision=goal.getEquippedEligibleDecisionCount();
                boolean newDecision=decision!=lastDecision[0];
                if(windowStart[0]<0&&newDecision){
                    // Any eligible decision without a contemporaneous successful
                    // proof is an invalid start, not a reason to cherry-pick.
                    if(!newProof||proof!=now||decision!=1){
                        windowBroken[0]=true;
                        CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_START_REJECT world={} decision={} proof={}",now,decision,proof);
                    }
                    windowStart[0]=now;
                    windowRevision[0]=ParkourTerrainRevision.revision(c.getWorld(),arenaMin,arenaMax);
                    windowLease[0]=lease;
                    windowExit[0]=goal.getEquippedLocalProofExit();
                    startY[0]=mob.getY();
                }
                if(windowStart[0]>=0&&!windowBroken[0]){
                    boolean loaded=true;
                    for(int cx=arenaMin.getX()>>4;cx<=arenaMax.getX()>>4;cx++)
                        for(int cz=arenaMin.getZ()>>4;cz<=arenaMax.getZ()>>4;cz++)
                            loaded &= c.getWorld().isChunkLoaded(new ChunkPos(cx,cz).toLong());
                    boolean prefix=builderPaid.equals(expectedPrefix)&&builderContacts.containsAll(expectedPrefix)
                            &&paidCells.containsAll(expectedPrefix)&&builder.getEquippedDiagnosticCommits()==5;
                    boolean sameLease=lease!=null&&windowLease[0]!=null&&lease.identity()==windowLease[0].identity()
                            &&lease.expiresAt()>now&&lease.type().equals("COMPLETED")&&lease.owner().equals(builderId)
                            &&playerId.equals(lease.token())&&builder.isOnGround()&&builder.getBlockY()>=yTop
                            &&lease.expiresAt()==windowLease[0].expiresAt()
                            &&lease.sequence()==windowLease[0].sequence()
                            &&now>=lease.expiresAt()-100
                            &&lease.support().equals(expectedTop)&&lease.committed().contains(expectedTop)
                            &&expectedExit.equals(windowExit[0]);
                    boolean geometry=loaded&&ParkourTerrainRevision.revision(c.getWorld(),arenaMin,arenaMax)==windowRevision[0]
                            &&prefix&&player.getBlockY()==yTop;
                    boolean physical=mob.getY()<=startY[0]+.15&&followerContacts.isEmpty()
                            &&mob.getBuildBlocksAvailable()>0;
                    if(!sameLease||!geometry||!physical
                            ||newDecision&&(!newProof||proof!=now||decision!=lastDecision[0]+1)
                            ||newProof&&!newDecision){
                        windowBroken[0]=true;
                        CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_WINDOW_BREAK tick={} now={} lease={} geometry={} physical={} previousProof={} elapsed={}",tick,now,sameLease,geometry,physical,lastProof[0],now-windowStart[0]);
                    }else{
                        boolean ownedLower=goal.isEquippedStairOwnedLower();
                        // Count a physical movement interval only when both samples
                        // own a lower route; exclude pre-window movement and idle frames.
                        if(now>windowStart[0]&&ownedLower&&previousWindowOwnedLower[0]&&frameFollowerTravel[0]>.001){
                            windowLowerTicks[0]++;
                            windowTravel[0]+=frameFollowerTravel[0];
                        }
                        previousWindowOwnedLower[0]=ownedLower;
                        CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_WINDOW_FRAME fixture={} world={} leaseIdentity={} sequence={} expires={} revision={} prefix={} loaded={} ownedLower={} step={} lowerTicks={} lowerTravel={} y={} material={}",
                                tick,now,System.identityHashCode(lease.identity()),lease.sequence(),lease.expiresAt(),windowRevision[0],prefix,loaded,ownedLower,frameFollowerTravel[0],windowLowerTicks[0],windowTravel[0],mob.getY(),mob.getBuildBlocksAvailable());
                        if(newProof){
                            var proofLease=goal.getEquippedLocalProofLease();
                            boolean exact=proof==now&&proofLease!=null&&proofLease.identity()==lease.identity()
                                    &&proofLease.support().equals(expectedTop)&&proofLease.committed().contains(expectedTop)
                                    &&proofLease.sequence()==lease.sequence()&&proofLease.expiresAt()==lease.expiresAt()
                                    &&expectedExit.equals(goal.getEquippedLocalProofExit())
                                    &&goal.isEquippedLocalProofInArena(arenaMin,arenaMax)
                                    &&newDecision&&decision==lastDecision[0]+1
                                    &&(lastProof[0]<0||proof>lastProof[0]);
                            if(!exact){
                                windowBroken[0]=true;
                                CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_PROOF_MISMATCH tick={} now={} proof={} selected={} live={}",tick,now,proof,proofLease,lease);
                            }else{
                                proofCount[0]++;lastProof[0]=proof;lastDecision[0]=decision;
                                CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_DECISION_MATCH world={} decision={} proof={} admittedPrimary={} attempts={}",now,decision,proof,goal.getEquippedCandidateAdmissionCount(),goal.getEquippedStairWitnessCount());
                                CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_WINDOW_PROOF fixture={} world={} count={} sequence={} expires={} revision={} lowerTicks={} travel={} height={}",tick,now,proofCount[0],lease.sequence(),lease.expiresAt(),windowRevision[0],windowLowerTicks[0],windowTravel[0],mob.getY());
                                if(proofCount[0]>=3&&now-windowStart[0]>=24&&windowLowerTicks[0]>=12&&windowTravel[0]>=3){
                                    qualifiedAt[0]=now;
                                    CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_WINDOW_QUALIFIED first={} last={} proofs={} owner={} seq={} expiry={} lowerTicks={} travel={} height={}",windowStart[0],now,proofCount[0],lease.owner(),lease.sequence(),lease.expiresAt(),windowLowerTicks[0],windowTravel[0],mob.getY());
                                }
                            }
                        }
                    }
                }
            }
            if(tick%20==0&&follower[0]!=null){
                var path=follower[0].getNavigation().getCurrentPath();
                CrossedNomad.LOGGER.info("EQUIPPED_STAIR_TRACE tick={} pos={} grounded={} material={} path={} reaches={} end={} witness={} goal={}",tick,follower[0].getPos(),follower[0].isOnGround(),follower[0].getBuildBlocksAvailable(),path==null?0:System.identityHashCode(path),path!=null&&path.reachesTarget(),path==null||path.getEnd()==null?null:path.getEnd().getBlockPos(),follower[0].getTraversalGoal().getEquippedStairWitnessTick(),follower[0].getTraversalGoal().getDebugStateKey());
            }
            if(upper[1]>=0){
                c.assertTrue(travel[0]>5,"moving runner travel missing");
                // Ordinary independent construction or complete player routes
                // are legitimate success, but do not qualify a stair-adoption fix.
                CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_SUCCESS_KIND reusedAllPaid={} independentCommits={}",
                        followerContacts.containsAll(expectedPrefix),follower[0].getEquippedDiagnosticCommits());
                CrossedNomad.LOGGER.info("EQUIPPED_ADMITTED_PASS builder={} follower={} spawned={} witness={} contacts={} material={} paid={}",upper[0],upper[1],spawned[0],follower[0].getTraversalGoal().getEquippedStairWitnessTick(),followerContacts,follower[0].getBuildBlocksAvailable(),paid[0]);
                builder.discard();follower[0].discard();player.discard();c.complete();return;
            }
            if(tick>=600){
                long witness=follower[0]==null?-1:follower[0].getTraversalGoal().getEquippedStairWitnessTick();
                long last=follower[0]==null?-1:follower[0].getTraversalGoal().getEquippedStairLastWitnessTick();
                int witnesses=follower[0]==null?0:follower[0].getTraversalGoal().getEquippedStairWitnessCount();
                boolean sustained=qualifiedAt[0]>=0&&lastGroundY[0]<yTop;
                String verdict=sustained?"EQUIPPED_ADMITTED_RED":"EQUIPPED_ADMITTED_INVALID";
                c.throwGameTestException(verdict+" builder="+upper[0]+" spawned="+spawned[0]+" firstWitness="+witness+" lastWitness="+last+" witnesses="+witnesses+" lowerTicks="+lowerTicks[0]+" lowerTravel="+lowerTravel[0]+" maxGroundY="+maxGroundY[0]+" lastGroundY="+lastGroundY[0]+" builderPaid="+builderPaid.size()+" contacts="+builderContacts.size()+" followerContacts="+followerContacts.size()+" paid="+paid[0]+" recovered="+recovered+" live="+paidCells.size()+" windowStart="+windowStart[0]+" windowEnd="+qualifiedAt[0]+" windowProofs="+proofCount[0]+" windowBroken="+windowBroken[0]+" windowTravel="+windowTravel[0]+" eligibleDecisions="+(follower[0]==null?0:follower[0].getTraversalGoal().getEquippedEligibleDecisionCount()));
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
