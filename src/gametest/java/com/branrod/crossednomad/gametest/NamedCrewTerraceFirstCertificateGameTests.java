package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Independent first-certificate / fresh-probe handoff witness.
 * No artificial planner consumption, path calls, claim injection or movement
 * of a Named after spawn. Observe only actual Goal events and native ownership.
 * Does not change the archived terrace or either original terrace control.
 */
public final class NamedCrewTerraceFirstCertificateGameTests implements FabricGameTest {
    private static final String ARENA="crossed_nomad_gametest:large_empty";

    @GameTest(templateName=ARENA,batchId="terrace_first_certificate_alone",tickLimit=640,required=true)
    public void localSevenRiseCertificateWithoutAdmissionCompetition(TestContext c) { run(c,false); }

    @GameTest(templateName=ARENA,batchId="terrace_first_certificate_real_pressure",tickLimit=640,required=true)
    public void localSevenRiseCertificateWithIndependentRealAdmissionPressure(TestContext c) { run(c,true); }

    private static final class Receipt {
        int first=-1, lost=-1, recert=-1, paid=-1, landed=-1, upper=-1;
        long firstWorld=-1, firstFailure=-1, lastFresh=-1, priorFailure=-1, lostWorld=-1;
        int nonnull=0, denied=0, nativeTicks=0, usefulFresh=0, completeFresh=0, pressureAdmitted=0, pressureDenied=0;
        boolean qualified=false, stable=true, sameStepPaid=false;
        BlockPos source, block, stand, originalTarget;
        Vec3d witnessPosition;
        Map<BlockPos,BlockState> snapshot=new HashMap<>();
    }

    private static void run(TestContext c,boolean pressure) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        // Reproduce the observed source-relative seven-rise face and six
        // tangent supports, not the archived workload or a raised source.
        // Open lower bypasses around both sides of this solid upper deck.
        for(int x=7;x<=30;x++) for(int z=3;z<=14;z++)
            for(int y=2;y<=8;y++) c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        // Independent real requesters are physically separated and target
        // another supported Survival player. Identical geometry in both arms.
        for(int z=1;z<=14;z++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(0,y,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(4,y,z),Blocks.BEDROCK);
        }
        for(int x=0;x<=4;x++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,1),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,y,14),Blocks.BEDROCK);
        }
        for(int x=0;x<=4;x++) for(int z=1;z<=14;z++)
            c.setBlockState(new BlockPos(x,8,z),Blocks.BEDROCK);

        PlayerEntity player=player(c,new Vec3d(29.5,9,11.5));
        NamedCrewCrossedEntity actor=spawn(c,new BlockPos(6,2,5),player);
        var goal=actor.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        actor.addCommandTag("crossed_nomad.ground_pursuit_debug");
        actor.addCommandTag("crossed_nomad.terrain_debug");
        PlayerEntity other=pressure?player(c,new Vec3d(2.5,9,7.5)):null;
        List<NamedCrewCrossedEntity> rivals=new ArrayList<>();
        if(pressure) for(int x:new int[]{1,3}) for(int z:new int[]{3,5,7,9,11,13}) {
            var rival=spawn(c,new BlockPos(x,2,z),other);
            rival.getTraversalGoal().p43EnableGameTestEvents();
            rivals.add(rival);
        }
        UUID actorId=actor.getUuid(), targetId=player.getUuid();
        int material=actor.getBuildBlocksAvailable();
        int upperY=c.getAbsolutePos(new BlockPos(7,9,5)).getY();
        BlockPos localSource=c.getAbsolutePos(new BlockPos(6,2,5));
        BlockPos localFirst=localSource.south();
        Object escalation=read(goal,"escalation");
        Receipt r=new Receipt();
        int[] direction={-1}; double[] travel={0};
        Vec3d[] previous={actor.getPos(),player.getPos()};
        Map<Long,Integer> admits=new HashMap<>();
        CrossedNomad.LOGGER.info("TERRACE_FIRST_ID pressure={} actor={} target={} source={} expectedFirst={} rivals={}",pressure,actorId,targetId,localSource,localFirst,rivals.size());

        c.runAtEveryTick(()->{
            int tick=(int)c.getTick(); long now=c.getWorld().getTime();
            double x=c.getRelative(player.getPos()).x;
            if(x<=25.5D) direction[0]=1;
            else if(x>=29.5D) direction[0]=-1;
            player.move(MovementType.SELF,new Vec3d(direction[0]*.275D,-.08D,0));
            if(other!=null) {
                double z=c.getRelative(other.getPos()).z;
                other.move(MovementType.SELF,new Vec3d(0,-.08D,z>8.1D?-.065D:z<6.9D?.065D:tick%40<20?.065D:-.065D));
                c.assertTrue(other.isAlive()&&other.isOnGround(),"INVALID_TERRACE_FIRST foreign target support");
            }
            double step=actor.getPos().distanceTo(previous[0]), runnerStep=player.getPos().distanceTo(previous[1]);
            travel[0]+=runnerStep;
            c.assertTrue(actor.isAlive()&&actor.getUuid().equals(actorId)&&actor.getTarget()==player
                    &&actor.isValidLiveTarget(player)&&player.isAlive()&&player.getUuid().equals(targetId)
                    &&player.isOnGround()&&runnerStep>=.27D&&runnerStep<=.276D&&step<=1.15D
                    &&!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,actor)
                    &&!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,player),
                    "INVALID_TERRACE_FIRST physical continuity tick="+tick+" pos="+actor.getPos());
            previous[0]=actor.getPos(); previous[1]=player.getPos();

            for(var rival:rivals) {
                c.assertTrue(rival.isAlive()&&rival.getTarget()==other
                        &&!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,rival),
                        "INVALID_TERRACE_FIRST independent requester lost identity");
                for(var e:rival.getTraversalGoal().p43DrainGameTestEvents()) {
                    if("ADMITTED".equals(e.get("type"))) {r.pressureAdmitted++; countAdmission(c,admits,e);}
                    if("DENIED".equals(e.get("type"))) r.pressureDenied++;
                }
            }
            long fresh=(Long)read(goal,"lastFreshProbeAt");
            long firstFailure=(Long)read(escalation,"firstFailure");
            boolean confirmed=(Boolean)read(escalation,"confirmed");
            String probe=String.valueOf(read(goal,"lastProbe"));
            var objective=goal.getObjective();
            Object pending=read(goal,"pendingAction");
            Object witness=read(goal,"frontWallWitnessStand");
            var path=actor.getNavigation().getCurrentPath();
            boolean owned=path!=null&&!path.isFinished()&&path==read(goal,"ownedPath")
                    &&actor.getNavigation() instanceof CrossedNavigationRequest req
                    &&req.crossedNomad$getRequestRevision()==(Long)read(goal,"ownedRequest");
            boolean partial=owned&&!path.reachesTarget()&&path.getEnd()!=null&&path.getEnd().y<upperY;
            if(owned) r.nativeTicks++;
            if(fresh!=r.lastFresh&&fresh>=0) {
                if("USABLE".equals(probe)) r.usefulFresh++;
                if(owned&&path.reachesTarget()) r.completeFresh++;
            }
            boolean actualLocal=false, denied=false;
            Map<String,Object> cert=null;
            for(var e:goal.p43DrainGameTestEvents()) {
                c.assertTrue(((Number)e.get("actorId")).intValue()==actor.getId(),"INVALID_TERRACE_FIRST actor event ownership");
                if("ADMITTED".equals(e.get("type"))) countAdmission(c,admits,e);
                if(!"FRONT_WALL".equals(e.get("site"))) continue;
                if("DENIED".equals(e.get("type"))) {r.denied++; denied=true;}
                if("RESULT".equals(e.get("type"))&&e.containsKey("firstType")) {
                    r.nonnull++;
                    actualLocal="PLACE_STEP".equals(e.get("firstType"))
                            &&localSource.toShortString().equals(e.get("firstSource"))
                            &&localFirst.toShortString().equals(e.get("firstBlock"))
                            &&localFirst.up().toShortString().equals(e.get("firstStand"));
                    if(actualLocal) cert=e;
                    CrossedNomad.LOGGER.info("TERRACE_FIRST_CERT pressure={} tick={} world={} local={} event={} fresh={} probe={} confirmed={} failure={} pending={} witness={} nativePartial={}",
                            pressure,tick,now,actualLocal,e,fresh,probe,confirmed,firstFailure,pending,witness,partial);
                }
            }
            boolean sameSource=actor.isOnGround()&&actor.getBlockPos().equals(localSource)
                    &&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)
                    &&CrossedNavigationHelper.isValidGroundPos(c.getWorld(),localSource);
            boolean sameTarget=objective!=null&&objective.target()==player
                    &&objective.position().getY()==upperY&&player.getBlockY()==upperY
                    &&CrossedNavigationHelper.isValidGroundPos(c.getWorld(),objective.position());
            if(r.first<0&&cert!=null&&sameSource&&sameTarget&&"FAILED".equals(probe)
                    &&fresh==((Number)cert.get("serverTick")).longValue()
                    &&pending==null&&localSource.equals(witness)&&firstFailure>=0&&!confirmed) {
                r.first=tick;r.firstWorld=fresh;r.firstFailure=firstFailure;r.source=localSource;r.block=localFirst;r.stand=localFirst.up();
                r.originalTarget=objective.position();r.witnessPosition=actor.getPos();
                for(BlockPos q:BlockPos.iterate(localSource.add(-1,-1,-1),localFirst.up(2).add(1,1,1)))
                    r.snapshot.put(q.toImmutable(),c.getWorld().getBlockState(q));
                CrossedNomad.LOGGER.info("TERRACE_FIRST_ARM pressure={} tick={} fresh={} firstFailure={} target={} source={} block={} stand={} snapshot={} material={}",
                        pressure,tick,fresh,firstFailure,r.originalTarget,r.source,r.block,r.stand,r.snapshot,material);
            }
            if(r.first>=0&&r.recert<0) {
                r.stable &= sameSource&&sameTarget&&actor.getPos().distanceTo(r.witnessPosition)<.20D
                        &&r.originalTarget.getSquaredDistance(objective.position())<=49D
                        &&actor.getBuildBlocksAvailable()==material
                        &&r.snapshot.entrySet().stream().allMatch(e->c.getWorld().getBlockState(e.getKey()).equals(e.getValue()));
                if(r.lost<0&&r.stable&&tick>r.first&&denied&&fresh>r.firstWorld&&"USABLE".equals(probe)
                        &&partial&&witness==null&&pending==null&&firstFailure<0) {
                    r.lost=tick;r.lostWorld=fresh;
                    CrossedNomad.LOGGER.info("TERRACE_FIRST_LOSS pressure={} tick={} world={} previousFailure={} resetFailure={} source={} target={} nativeRequest={} nativeEnd={} reaches={} step={}",
                            pressure,tick,fresh,r.priorFailure,firstFailure,actor.getBlockPos(),objective.position(),read(goal,"ownedRequest"),path.getEnd().getBlockPos(),path.reachesTarget(),step);
                }
                if(r.lost>=0&&r.stable&&cert!=null&&fresh-r.firstWorld>=10&&firstFailure>r.firstFailure
                        &&!confirmed&&pending==null&&"FAILED".equals(probe)&&localSource.equals(witness)) {
                    r.recert=tick;r.qualified=true;
                    CrossedNomad.LOGGER.info("TERRACE_FIRST_RECERT pressure={} tick={} fresh={} originalFailure={} newFailure={} exactSource={} target={} sameSnapshot=true",
                            pressure,tick,fresh,r.firstFailure,firstFailure,localSource,objective.position());
                }
            }
            if(r.paid<0&&actor.getBuildBlocksAvailable()<material) {
                r.paid=tick;
                r.sameStepPaid=actor.getBuildBlocksAvailable()==material-1
                        &&c.getWorld().getBlockState(localFirst).isOf(Blocks.COBBLESTONE);
                CrossedNomad.LOGGER.info("TERRACE_FIRST_PAID pressure={} tick={} exactFirst={} pos={} material={} pending={} fresh={} probe={}",
                        pressure,tick,r.sameStepPaid,actor.getPos(),actor.getBuildBlocksAvailable(),pending,fresh,probe);
            }
            if(r.landed<0&&r.sameStepPaid&&actor.isOnGround()&&actor.getBlockPos().equals(localFirst.up())
                    &&c.getWorld().getBlockState(localFirst).isOf(Blocks.COBBLESTONE)
                    &&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)) {
                r.landed=tick;CrossedNomad.LOGGER.info("TERRACE_FIRST_CONTACT pressure={} tick={} stand={} material={}",pressure,tick,actor.getBlockPos(),actor.getBuildBlocksAvailable());
            }
            if(r.upper<0&&actor.isOnGround()&&actor.getBlockY()>=upperY
                    &&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)) r.upper=tick;
            if(tick%20==0||denied||cert!=null) CrossedNomad.LOGGER.info(
                    "TERRACE_FIRST_TRACE pressure={} tick={} world={} pos={} target={} fresh={} probe={} firstFailure={} confirmed={} witness={} pending={} nativeOwned={} nativePartial={} nativeEnd={} material={} stable={} first={} lost={} recert={} paid={} contact={} upper={} pressureAdmits={} pressureDenies={}",
                    pressure,tick,now,actor.getPos(),player.getPos(),fresh,probe,firstFailure,confirmed,witness,pending,owned,partial,
                    path==null||path.getEnd()==null?null:path.getEnd().getBlockPos(),actor.getBuildBlocksAvailable(),r.stable,r.first,r.lost,r.recert,r.paid,r.landed,r.upper,r.pressureAdmitted,r.pressureDenied);
            r.lastFresh=fresh;r.priorFailure=firstFailure;
            if(tick>=600||r.upper>=0&&r.landed>=0&&tick>=r.upper+15) {
                c.assertTrue(travel[0]>8&&r.nonnull>0&&(!pressure||r.pressureAdmitted>0&&r.pressureDenied>0),
                        "INVALID_TERRACE_FIRST absent real nonnull certificate or real pressure");
                CrossedNomad.LOGGER.info("TERRACE_FIRST_SUMMARY pressure={} first={} lost={} recert={} stable={} causalCandidate={} sameStepPaid={} paid={} contact={} upper={} nonnull={} denied={} nativeTicks={} usefulFresh={} completeFresh={} pressureAdmitted={} pressureDenied={} runnerTravel={}",
                        pressure,r.first,r.lost,r.recert,r.stable,r.qualified,r.sameStepPaid,r.paid,r.landed,r.upper,r.nonnull,r.denied,r.nativeTicks,r.usefulFresh,r.completeFresh,r.pressureAdmitted,r.pressureDenied,travel[0]);
                // A loss receipt is only a candidate until the exact same step
                // is actually paid, landed, and leads to physical upper arrival.
                if(r.qualified&&r.sameStepPaid&&r.landed>=0&&r.upper>=0)
                    c.throwGameTestException("TERRACE_FIRST_CAUSAL_RED original failure="+r.firstFailure+" deniedAt="+r.lost+" recert="+r.recert+" exactPaid="+r.paid+" contact="+r.landed+" upper="+r.upper);
                actor.discard();player.discard();rivals.forEach(NamedCrewCrossedEntity::discard);
                if(other!=null)other.discard();c.complete();
            }
        });
    }

    private static void countAdmission(TestContext c,Map<Long,Integer> counts,Map<String,Object> event) {
        long tick=((Number)event.get("serverTick")).longValue();
        c.assertTrue(counts.merge(tick,1,Integer::sum)<=4,"TERRACE_FIRST_SAFETY_RED planner hard cap");
    }
    private static Object read(Object owner,String name) {
        try {var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static PlayerEntity player(TestContext c,Vec3d pos) {
        PlayerEntity p=c.createMockPlayer(GameMode.SURVIVAL);
        p.refreshPositionAndAngles(c.getAbsolute(pos),0,0);p.setInvulnerable(true);p.setOnGround(true);return p;
    }
    private static NamedCrewCrossedEntity spawn(TestContext c,BlockPos pos,PlayerEntity player) {
        NamedCrewCrossedEntity mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,pos);
        GameTestEntityAccess.restoreDefaultGoals(mob);GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(pos.getX()+.5D,pos.getY(),pos.getZ()+.5D)),-90,0);
        mob.setPersistent();mob.setOnGround(true);mob.refreshBuildBlockBudget();mob.setTarget(player);return mob;
    }
}
