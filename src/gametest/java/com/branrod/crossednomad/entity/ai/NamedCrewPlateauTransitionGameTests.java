package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.lang.reflect.Field;
import java.util.*;

/**
 * One real west-face decision, open lower exterior and an eastbound Survival
 * runner crossing genuine two-wide descending treads. Independent geometry
 * observations are not production admissions; the real goal must select, claim,
 * pay for and land on a support before the opportunity expires.
 */
public final class NamedCrewPlateauTransitionGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:plateau_transition_empty";
    private static final double SPEED = 0.277D; // Original retained runner's observed flat travel/tick.
    private enum Arm { OPEN, COMPLETE, BLOCKED }

    @GameTest(templateName = ARENA, batchId = "plateau_transition_open_w8", tickLimit = 480, required = true)
    public void certifiedUpwardBeforeMovingRunnerLeavesPlateau(TestContext c) {
        run(c, Arm.OPEN);
    }

    @GameTest(templateName = ARENA, batchId = "plateau_transition_native_w8", tickLimit = 480, required = true)
    public void completeNativeRampKeepsPriorityDuringMovingTransition(TestContext c) {
        run(c, Arm.COMPLETE);
    }

    @GameTest(templateName = ARENA, batchId = "plateau_transition_blocked_w8", tickLimit = 480, required = true)
    public void obstructedCrownDoesNotAuthorizeUnsafeWestAscent(TestContext c) {
        run(c, Arm.BLOCKED);
    }

    private static void setup(TestContext c, Arm arm) {
        // 25-cell plateau and seven 2-wide descending treads, genuine exterior
        // at both sides. Only reduced arena and one pursuer; no original fixture edits.
        for (int x = 1; x <= 50; x++) for (int z = 1; z <= 22; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 14; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 8; x <= 46; x++) for (int z = 5; z <= 18; z++) {
            int top = x <= 32 ? 8 : 8 - (x - 31) / 2;
            for (int y = 2; y <= top; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
        }
        if (arm == Arm.COMPLETE) {
            // A wide, short independent stone ramp on the west side.
            for (int z = 4; z <= 10; z++) for (int x = 5; x <= 7; x++)
                for (int y = 2; y <= 12 - z; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
        } else if (arm == Arm.BLOCKED) {
            // Unbreakable two-high crown roof/entry. Lower side lanes remain open.
            for (int x = 6; x <= 10; x++) for (int z = 3; z <= 20; z++)
                for (int y = 10; y <= 11; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
    }

    private static void run(TestContext c, Arm arm) {
        setup(c, arm);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(18.5, 9, 11.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(7, 2, 11));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(7.5, 2, 11.5)), -90, 0);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        var goal = mob.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        goal.p43EnableSchedulerTrace();
        mob.addCommandTag("crossed_nomad.ground_pursuit_debug");
        UUID id = mob.getUuid(), playerId = player.getUuid();
        BlockPos origin = mob.getBlockPos();
        int initialMaterial = mob.getBuildBlocksAvailable();
        // This one independent native search and read-only certificate verify
        // actual geometry at spawn; neither is counted as a production grant.
        Path initial = CrossedNaturalPathProbe.findFreshPathTo(mob, player, 1);
        boolean initialComplete = safeComplete(mob, initial);
        boolean initialPartial = safeLowerDetour(c, mob, initial, origin);
        var certificate = initialPartial
                ? CrossedTerrainPlanner.certifyFrontWallTopOut(mob, player.getBlockPos(),
                        initial.getEnd().getBlockPos(), Set.of(), 0.0D)
                : Optional.<CrossedTerrainPlanner.TerrainPlan>empty();
        CrossedNomad.LOGGER.info("PLATEAU_INITIAL arm={} actor={} runner={} native={} complete={} lower={} certificate={} material={}",
                arm, mob.getPos(), player.getPos(), describe(initial), initialComplete, initialPartial, certificate, initialMaterial);
        c.assertTrue(arm == Arm.COMPLETE ? initialComplete : initialPartial,
                "PLATEAU_INVALID_FIXTURE no independently real expected native path arm=" + arm + " path=" + describe(initial));
        c.assertTrue(arm == Arm.OPEN ? certificate.isPresent() && certificate.get().placements() > 0
                        && certificate.get().breaks() == 0 && certificate.get().start().equals(origin)
                        && certificate.get().objective().equals(player.getBlockPos())
                        : certificate.isEmpty(),
                "PLATEAU_INVALID_FIXTURE initial independent crown condition arm=" + arm + " certificate=" + certificate);

        Evidence e = new Evidence(mob.getPos(), player.getPos());
        Vec3d east = c.getAbsolute(new Vec3d(1,0,0)).subtract(c.getAbsolute(Vec3d.ZERO));
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            Vec3d playerLocal = c.getRelative(player.getPos());
            double sign = playerLocal.x >= 49.0 ? -1 : playerLocal.x <= 47.0 ? 1 : e.direction;
            if (playerLocal.x >= 49.0 || playerLocal.x <= 47.0) e.direction = sign;
            e.fall = player.isOnGround() ? -0.08D : Math.max(-0.8D, (e.fall - 0.08D) * 0.98D);
            player.move(MovementType.SELF, east.multiply(SPEED * e.direction).add(0, e.fall, 0));
            Vec3d a = c.getRelative(mob.getPos()), p = c.getRelative(player.getPos());
            e.travel += Math.hypot(player.getX() - e.lastPlayer.x, player.getZ() - e.lastPlayer.z);
            c.assertTrue(mob.isAlive() && mob.getUuid().equals(id) && player.isAlive()
                            && player.getUuid().equals(playerId) && !player.isCreative() && !player.isSpectator()
                            && mob.getTarget() == player && mob.isValidLiveTarget(player)
                            && mob.getPos().distanceTo(e.lastMob) <= 1.15D
                            && player.getPos().distanceTo(e.lastPlayer) <= 1.15D
                            && !inside(c,mob) && !inside(c,player),
                    "PLATEAU_INVALID_PHYSICS arm=" + arm + " tick=" + tick + " actor=" + a + " runner=" + p);
            e.lastMob = mob.getPos(); e.lastPlayer = player.getPos();
            if (player.isOnGround() && supported(c,player) && p.x >= 33 && p.x < 45 && p.y >= 3 && p.y <= 8)
                e.treads.add((int)Math.round(p.y));
            if (player.isOnGround() && supported(c,player) && p.x >= 45 && p.y <= 2.05 && e.runnerFloor < 0)
                e.runnerFloor = tick;
            observeProbe(c,mob,e);
            observeAdmissions(c,mob,e,arm,origin);
            var objective = goal.getObjective();
            Object pending = read(goal, "pendingAction");
            // PILLAR_UP is construction too. Use the read-only exact-lease
            // predicate and raw owner records, never ownsClaim (it can arbitrate).
            if (pending instanceof CrossedTerrainPlanner.TerrainAction action
                    && CrossedConstructionService.isConstruction(action.type())
                    && objective != null && objective.target() == player) {
                BlockPos stand = CrossedTraversalGoal.reservationStand(action);
                Map<?,?> servers = (Map<?,?>)readStatic(CrossedTerrainCoordinator.class,"SERVER_STATES");
                Object server = servers.get(c.getWorld().getServer());
                Object dimension = server == null ? null :
                        ((Map<?,?>)read(server,"dimensions")).get(c.getWorld().getRegistryKey());
                Object claim = dimension == null ? null :
                        ((Map<?,?>)read(dimension,"claimsByOwner")).get(id);
                Object route = dimension == null ? null :
                        ((Map<?,?>)read(dimension,"routesByOwner")).get(id);
                boolean exact = claim != null && route != null
                        && id.equals(read(claim,"owner")) && id.equals(read(route,"owner"))
                        && objective.token().equals(read(claim,"objectiveToken"))
                        && objective.token().equals(read(route,"objectiveToken"))
                        && action.blockPos().equals(read(claim,"actionBlock"))
                        && stand.equals(read(claim,"standCell"))
                        && action.type().name().equals(read(claim,"actionType"))
                        && CrossedTerrainCoordinator.ownsCommitted(mob,action.blockPos(),stand,action.type());
                if (exact) {
                    e.authorized.add(action.blockPos().toImmutable());
                    if (e.firstAuthority < 0) e.firstAuthority = tick;
                    if (((List<?>)read(route,"committedCells")).contains(action.blockPos())
                            && e.committed.add(action.blockPos().toImmutable()))
                        CrossedNomad.LOGGER.info("PLATEAU_AUTHORITY arm={} tick={} source={} block={} stand={} objective={} token={} exactLease=true recordedCommit=true",
                                arm,tick,action.sourcePos(),action.blockPos(),stand,read(claim,"objective"),objective.token());
                }
            }

            int material = mob.getBuildBlocksAvailable();
            if (material != e.lastMaterial || tick % 10 == 0) {
                Set<BlockPos> now = new HashSet<>();
                for (int x=1;x<=50;x++) for(int z=1;z<=22;z++) for(int y=2;y<=14;y++) {
                    BlockPos q = c.getAbsolutePos(new BlockPos(x,y,z));
                    if (c.getWorld().getBlockState(q).isOf(Blocks.COBBLESTONE)) now.add(q);
                }
                for (BlockPos q : now) if (e.paid.add(q)) {
                    c.assertTrue(e.authorized.contains(q), "PLATEAU_INVALID_AUTHORITY paid support without observed exact own claim/commit " + q);
                    if (e.firstPaid < 0) {
                        e.firstPaid = tick;
                        e.firstPaidCertified = e.certifiedBlocks.contains(q);
                    }
                    CrossedNomad.LOGGER.info("PLATEAU_PAID arm={} tick={} cell={} paid={} material={} certifiedFirst={}",
                            arm,tick,q,e.paid.size(),material,e.firstPaidCertified);
                }
                c.assertTrue(now.containsAll(e.paid) && initialMaterial - material == e.paid.size(),
                        "PLATEAU_INVALID_ACCOUNTING arm=" + arm + " initial=" + initialMaterial + " remaining=" + material + " paid=" + e.paid);
                e.lastMaterial = material;
            }
            if (mob.isOnGround() && supported(c,mob)) {
                for (BlockPos q : e.paid) if (touches(mob,q) && e.contacts.add(q))
                    CrossedNomad.LOGGER.info("PLATEAU_PAID_CONTACT arm={} tick={} cell={} actor={}",arm,tick,q,mob.getPos());
                if (e.crown < 0 && a.x >= 8 && a.x < 33 && a.z >= 5 && a.z < 19 && Math.abs(a.y - 9) <= 0.05D) {
                    e.crown = tick;
                    CrossedNomad.LOGGER.info("PLATEAU_CROWN arm={} tick={} actor={} runner={} contacts={}",arm,tick,a,p,e.contacts);
                }
            }
            Path live = mob.getNavigation().getCurrentPath();
            boolean lower = safeLowerDetour(c,mob,live,mob.getBlockPos());
            if (lower && goal.getFreshProbeCount() > 0 && !live.isFinished()) {
                e.lowerTicks++;
                if (e.firstLower < 0) e.firstLower = tick;
                // At most ONE extra read-only certificate at a real adopted
                // lower route while grounded on the original west wall source.
                if (arm == Arm.OPEN && !e.rechecked && mob.isOnGround() && supported(c,mob)
                        && mob.getBlockPos().equals(origin) && p.y >= 8 && player.isOnGround()) {
                    e.rechecked = true;
                    var proof = CrossedTerrainPlanner.certifyFrontWallTopOut(mob,player.getBlockPos(),
                            live.getEnd().getBlockPos(),Set.of(),0.0D);
                    if (proof.isPresent() && proof.get().placements() > 0 && proof.get().breaks() == 0) {
                        e.competing = tick;
                        CrossedNomad.LOGGER.info("PLATEAU_COMPETING_REAL_LOWER tick={} live={} proof={} actor={} target={}",
                                tick,describe(live),proof,mob.getPos(),player.getPos());
                    }
                }
            }
            if (safeComplete(mob,live) && !live.isFinished() && goal.getFreshProbeCount()>0) e.liveComplete = true;
            if (tick % 10 == 0) CrossedNomad.LOGGER.info(
                    "PLATEAU_TRACE arm={} tick={} actor={} runner={} grounded={}/{} native={} state={} probes={} lowerTicks={} cert={} paid={} contacts={} treads={}",
                    arm,tick,a,p,mob.isOnGround(),player.isOnGround(),describe(live),
                    goal.getDebugStateKey(),goal.getFreshProbeCount(),e.lowerTicks,e.firstCertified,e.paid.size(),e.contacts.size(),e.treads);
            if (arm == Arm.COMPLETE) {
                c.assertTrue(goal.getConstructionStarts()==0 && goal.getBreachStarts()==0 && e.paid.isEmpty(),
                        "PLATEAU_NATIVE_RED complete short native ramp triggered mutation");
                if (e.crown>=0 && e.liveComplete && e.treads.size()>=2 && e.travel>=12) { finish(c,mob,player,e,arm); return; }
            } else if (arm == Arm.BLOCKED) {
                c.assertTrue(e.blockedInitialCertificates==0, "PLATEAU_BLOCKED_RED selected an obstructed initial west crown");
                if (e.firstLower>=0 && e.lowerTicks>=10 && e.treads.size()>=2 && e.travel>=12) {
                    for (int x=6;x<=10;x++) for(int z=3;z<=20;z++) for(int y=10;y<=11;y++)
                        c.assertTrue(c.getBlockState(new BlockPos(x,y,z)).isOf(Blocks.BEDROCK),"PLATEAU_BLOCKED_RED protected crown changed");
                    finish(c,mob,player,e,arm); return;
                }
            } else {
                if (e.crown>=0 && e.firstCertified>=0 && e.firstAuthority>=0 && e.firstPaid>=0
                        && e.firstPaidCertified && e.firstPaid<=e.crown && !e.contacts.isEmpty()
                        && e.treads.size()>=2 && e.travel>=12
                        && (e.runnerFloor<0 || e.crown<e.runnerFloor)) { finish(c,mob,player,e,arm); return; }
                // Only a simultaneous real lower-path/certified alternative,
                // followed by sustained lower travel while still elevated and
                // no actual paid ascent, is a route-selection RED.
                if (e.competing>=0 && e.lowerTicks>=10 && e.firstPaid<0
                        && p.y>=8 && a.y<3 && a.x>=8 && (a.z<5 || a.z>=19)) {
                    c.throwGameTestException("PLATEAU_SELECTION_RED actual certified west alternative abandoned for continued lower exterior: " + e.receipt());
                }
            }
            if (tick>=450 || (e.runnerFloor>=0 && tick-e.runnerFloor>=40 && arm==Arm.OPEN)) {
                c.throwGameTestException("PLATEAU_UNQUALIFIED arm=" + arm + " " + e.receipt()
                        + " actor=" + a + " runner=" + p + " no proven causal selection RED unless explicit marker");
            }
        });
    }

    private static void observeProbe(TestContext c, NamedCrewCrossedEntity mob, Evidence e) {
        var goal = mob.getTraversalGoal();
        long count = goal.getFreshProbeCount();
        if (count == e.probes) return;
        // Read actual shared budget after the Goal's real admitted search;
        // no counter increment, synthetic grant or new search in this observer.
        Map<?,?> budgets=(Map<?,?>)readStatic(CrossedTraversalGoal.class,"PROBE_BUDGETS");
        Object budget=budgets.get(c.getWorld().getServer());
        c.assertTrue(budget!=null,"PLATEAU_INVALID_PROBE missing real shared budget");
        int used=(Integer)read(budget,"used");
        long epoch=(Long)read(budget,"tick");
        Map<?,?> admitted=(Map<?,?>)read(budget,"admitted");
        long last=(Long)read(goal,"lastFreshProbeAt");
        c.assertTrue(used>=1 && used<=32 && epoch==last && Long.valueOf(epoch).equals(admitted.get(mob.getId())),
                "PLATEAU_INVALID_PROBE actual fresh search lacks same-epoch admission count="+count+" epoch="+epoch+" last="+last+" used="+used);
        e.probes=count;
        CrossedNomad.LOGGER.info("PLATEAU_PROBE tick={} epoch={} actor={} fresh={} actualBudgetUsed={}",c.getTick(),epoch,mob.getId(),count,used);
    }

    private static void observeAdmissions(TestContext c, NamedCrewCrossedEntity mob, Evidence e, Arm arm, BlockPos origin) {
        var goal=mob.getTraversalGoal();
        for (String trace: goal.p43DrainSchedulerTraceEvents()) CrossedNomad.LOGGER.debug("PLATEAU_SCHED {}",trace);
        for (Map<String,Object> event : goal.p43DrainGameTestEvents()) {
            c.assertTrue(Integer.valueOf(mob.getId()).equals(event.get("actorId")),"PLATEAU_INVALID wrong event actor");
            long epoch=(Long)event.get("serverTick");
            String key=epoch+"|"+event.get("key");
            if ("ADMITTED".equals(event.get("type"))) {
                e.admitted.add(key);
                c.assertTrue(e.admissions.merge(epoch,1,Integer::sum)<=4,"PLATEAU_INVALID planner cap");
            }
            if ("RESULT".equals(event.get("type")) && "FRONT_WALL".equals(event.get("site")) && event.containsKey("firstBlock")) {
                c.assertTrue(e.admitted.contains(key),"PLATEAU_INVALID certificate without exact admission " + event);
                if(e.firstCertified<0) e.firstCertified=(int)c.getTick();
                for(int x=1;x<=50;x++) for(int z=1;z<=22;z++) for(int y=2;y<=14;y++) {
                    BlockPos q=c.getAbsolutePos(new BlockPos(x,y,z));
                    if(q.toShortString().equals(event.get("firstBlock"))) e.certifiedBlocks.add(q);
                }
                if(arm==Arm.BLOCKED && origin.toShortString().equals(event.get("firstSource"))) e.blockedInitialCertificates++;
                CrossedNomad.LOGGER.info("PLATEAU_CERTIFIED arm={} tick={} epoch={} firstType={} source={} block={} stand={} target={} sharedYield={}",
                        arm,c.getTick(),epoch,event.get("firstType"),event.get("firstSource"),event.get("firstBlock"),
                        event.get("firstStand"),event.get("key"),event.get("sharedRouteYield"));
            }
        }
    }

    private static boolean safeComplete(NamedCrewCrossedEntity m, Path p) {
        return p!=null && p.getEnd()!=null && p.reachesTarget()
                && CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(m,p,m.getMaximumPlannedDrop());
    }
    private static boolean safeLowerDetour(TestContext c, NamedCrewCrossedEntity m, Path p, BlockPos start) {
        if(p==null || p.getEnd()==null || p.reachesTarget() || p.getLength()<2
                || !CrossedNavigationHelper.isEntireTerrainSafePath(m,p,m.getMaximumPlannedDrop())) return false;
        Vec3d end=c.getRelative(Vec3d.ofBottomCenter(p.getEnd().getBlockPos()));
        Vec3d source=c.getRelative(Vec3d.ofBottomCenter(start));
        if(end.y>3.05 || end.x<=Math.max(8,source.x)) return false;
        boolean exterior=false;
        for(int i=Math.max(0,p.getCurrentNodeIndex());i<p.getLength();i++) {
            Vec3d q=c.getRelative(Vec3d.ofBottomCenter(p.getNode(i).getBlockPos()));
            if(q.y>=8) return false;
            if(q.x>=8 && (q.z<5 || q.z>=19)) exterior=true;
        }
        return exterior;
    }
    private static boolean inside(TestContext c, Entity a) {
        return c.getWorld().getBlockCollisions(a,a.getBoundingBox().contract(0.015)).iterator().hasNext();
    }
    private static boolean supported(TestContext c,Entity a) {
        Box b=a.getBoundingBox();
        return c.getWorld().getBlockCollisions(a,new Box(b.minX+0.015,b.minY-0.12,b.minZ+0.015,
                b.maxX-0.015,b.minY-0.002,b.maxZ-0.015)).iterator().hasNext();
    }
    private static boolean touches(Entity a,BlockPos q) {
        Box b=a.getBoundingBox();
        return Math.abs(b.minY-(q.getY()+1))<=0.04 && b.maxX>q.getX()+0.015 && b.minX<q.getX()+0.985
                && b.maxZ>q.getZ()+0.015 && b.minZ<q.getZ()+0.985;
    }
    private static String describe(Path p) {
        return p==null?"none":"reaches="+p.reachesTarget()+",nodes="+p.getLength()+",index="+p.getCurrentNodeIndex()
                +",end="+(p.getEnd()==null?"none":p.getEnd().getBlockPos());
    }
    private static Object read(Object object,String name) { return field(object.getClass(),object,name); }
    private static Object readStatic(Class<?> type,String name) { return field(type,null,name); }
    private static Object field(Class<?> type,Object object,String name) {
        try { Field f=type.getDeclaredField(name); f.setAccessible(true); return f.get(object); }
        catch(ReflectiveOperationException ex){throw new AssertionError("PLATEAU_INVALID_OBSERVER "+name,ex);}
    }
    private static void finish(TestContext c,NamedCrewCrossedEntity mob,PlayerEntity player,Evidence e,Arm arm) {
        CrossedNomad.LOGGER.info("PLATEAU_PASS arm={} tick={} {}",arm,c.getTick(),e.receipt());
        mob.discard(); player.discard(); c.complete();
    }
    private static final class Evidence {
        Vec3d lastMob,lastPlayer;
        double direction=1,fall=-0.08,travel;
        long probes;
        int firstLower=-1,lowerTicks,firstCertified=-1,firstAuthority=-1,firstPaid=-1,crown=-1,runnerFloor=-1,competing=-1,
                blockedInitialCertificates,lastMaterial=-1;
        boolean liveComplete,rechecked,firstPaidCertified;
        final Set<Integer> treads=new HashSet<>();
        final Set<BlockPos> paid=new HashSet<>(),contacts=new HashSet<>(),authorized=new HashSet<>(),certifiedBlocks=new HashSet<>(),committed=new HashSet<>();
        final Set<String> admitted=new HashSet<>();
        final Map<Long,Integer> admissions=new HashMap<>();
        Evidence(Vec3d a,Vec3d p){lastMob=a;lastPlayer=p;}
        String receipt(){return "probes="+probes+" lower="+firstLower+"/"+lowerTicks+" competing="+competing
                +" cert="+firstCertified+" authority="+firstAuthority+" paid="+firstPaid+"/"+paid.size()+" firstCertified="+firstPaidCertified
                +" contacts="+contacts+" crown="+crown+" runnerFloor="+runnerFloor+" treads="+treads+" travel="+travel+" liveComplete="+liveComplete;}
    }
}
