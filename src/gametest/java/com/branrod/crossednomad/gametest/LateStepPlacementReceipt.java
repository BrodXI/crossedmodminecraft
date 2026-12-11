package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** GameTest-only receipt of the real placement-policy result before executor cancellation or payment.
 * No policy, planner, permit, coordinator acquisition, or clearance decision is re-evaluated. */
public final class LateStepPlacementReceipt {
    public static final String TAG = "crossed_nomad.late_step_receipt";
    private static final Map<UUID, Receipt> RECEIPTS = new HashMap<>();
    private static final ThreadLocal<StateCheck> STATE = new ThreadLocal<>();
    private LateStepPlacementReceipt() {}

    private record StateCheck(UUID actor, BlockPos cell, long tick, boolean allowed) {}
    public record Body(UUID id, String box, boolean named, boolean alive, boolean enabled,
                       boolean sameTarget, boolean grounded, boolean vehicle, boolean fluid,
                       boolean pending) {
        public boolean clearable() {
            return named && alive && enabled && sameTarget && grounded && !vehicle && !fluid && !pending;
        }
    }
    public record Receipt(long tick, UUID actor, UUID target, BlockPos cell, BlockPos source,
                          BlockPos stand, int generation, long routeSequence, long claimSequence,
                          boolean exactOwner, boolean initialized, boolean claimed, boolean freshFailed,
                          int progress, int duration, boolean stateAllowed, boolean finalAllowed,
                          boolean ownOverlap, int material, List<Body> bodies) {
        public boolean matches(UUID id, UUID token, BlockPos block, int gen, long sequence, int ticks) {
            return actor.equals(id) && token.equals(target) && cell.equals(block)
                    && generation==gen && routeSequence==sequence && exactOwner
                    && initialized && claimed && freshFailed && progress>=duration && duration==ticks;
        }
        public boolean clearableOnly(UUID follower) {
            return !ownOverlap && !bodies.isEmpty()
                    && bodies.stream().anyMatch(b -> b.id().equals(follower))
                    && bodies.stream().allMatch(Body::clearable);
        }
    }

    public static Receipt latest(UUID actor) { return RECEIPTS.get(actor); }
    public static void clear(UUID actor) { RECEIPTS.remove(actor); }
    private static boolean tagged(Entity entity) {
        return entity instanceof Crossed && entity.getCommandTags().contains(TAG);
    }

    public static void stateReturn(ServerWorld world, BlockPos pos, Entity actor, boolean allowed) {
        if (tagged(actor)) STATE.set(new StateCheck(actor.getUuid(),pos.toImmutable(),world.getTime(),allowed));
    }
    public static void placeReturn(ServerWorld world, BlockPos pos, Entity entity, boolean allowed) {
        if (!tagged(entity)) return;
        StateCheck state=STATE.get();
        STATE.remove();
        // Distinguish the actual executor call from every planning-only policy query.
        boolean executorCall=StackWalker.getInstance().walk(frames -> frames.anyMatch(f ->
                f.getClassName().equals("com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor")
                        && f.getMethodName().equals("tickPlace")));
        if (!executorCall) return;
        Crossed actor=(Crossed)entity;
        Object goal=actor.getTraversalGoal();
        Object executor=read(read(goal,"construction"),"executor");
        Object action=read(goal,"pendingAction");
        int index=(Integer)read(executor,"actionIndex");
        int progress=(Integer)read(executor,"actionTicks"), duration=(Integer)read(executor,"requiredActionTicks");
        boolean initialized=(Integer)read(executor,"initializedActionIndex")==index;
        if (action==null || !"PLACE_STEP".equals(String.valueOf(call(action,"type")))
                || !pos.equals(call(action,"blockPos")) || !initialized || duration<=0 || progress<duration) return;
        long now=world.getTime();
        if (state==null || !state.actor().equals(actor.getUuid()) || !state.cell().equals(pos) || state.tick()!=now)
            throw new AssertionError("Missing exact nested placement state-policy return");
        BlockPos source=(BlockPos)call(action,"sourcePos"), stand=(BlockPos)call(action,"standPos");
        UUID target=actor.getTarget()==null?null:actor.getTarget().getUuid();
        Object server=((Map<?,?>)readStatic(CrossedTerrainCoordinator.class,"SERVER_STATES")).get(world.getServer());
        Object dimension=server==null?null:call(server,"findDimension",
                new Class<?>[]{net.minecraft.registry.RegistryKey.class},world.getRegistryKey());
        Object route=dimension==null?null:call(dimension,"route",new Class<?>[]{UUID.class},actor.getUuid());
        Object claim=dimension==null?null:call(dimension,"claim",new Class<?>[]{UUID.class},actor.getUuid());
        boolean exact=owner(route,actor.getUuid(),target,pos,stand,now) && owner(claim,actor.getUuid(),target,pos,stand,now);
        Box box=new Box(pos);
        // Passive snapshot of the exact same cell and intersection flag used by
        // the existing preinitialization clearance predicate. No policy is called.
        List<Body> bodies=world.getOtherEntities(actor,box,e -> !e.isRemoved() && e.intersectionChecked)
                .stream().map(e -> {
                    Crossed other=e instanceof Crossed c?c:null;
                    return new Body(e.getUuid(),e.getBoundingBox().toString(),
                            other!=null && "NAMED_CREW".equals(other.getArchetype().name()),
                            e.isAlive(),other!=null && !other.isAiDisabled(),
                            other!=null && actor.getTarget()!=null && other.getTarget()==actor.getTarget(),
                            e.isOnGround(),e.hasVehicle(),e.isInFluid(),
                            other!=null && other.getTraversalGoal().hasPendingConstruction());
                }).toList();
        Receipt receipt=new Receipt(now,actor.getUuid(),target,pos.toImmutable(),source,stand,
                (Integer)read(executor,"actionStateGeneration"),
                route==null?-1:((Number)call(route,"sequence")).longValue(),
                claim==null?-1:((Number)call(claim,"sequence")).longValue(),exact,initialized,
                (Integer)read(executor,"claimedActionIndex")==index,
                (Long)read(goal,"lastFreshProbeAt")==now && (Long)read(executor,"lastTerrainTickAt")==now
                        && "FAILED".equals(String.valueOf(read(goal,"lastProbe"))),
                progress,duration,state.allowed(),allowed,actor.getBoundingBox().intersects(box),
                actor.getBuildBlocksAvailable(),bodies);
        RECEIPTS.put(actor.getUuid(),receipt);
        CrossedNomad.LOGGER.info("LATE_STEP_COMMIT_GATE {}",receipt);
    }

    private static boolean owner(Object value,UUID actor,UUID target,BlockPos cell,BlockPos stand,long now) {
        return value!=null && target!=null && actor.equals(call(value,"owner"))
                && target.equals(call(value,"objectiveToken")) && cell.equals(call(value,"actionBlock"))
                && stand.equals(call(value,"standCell"))
                && "PLACE_STEP".equalsIgnoreCase(String.valueOf(call(value,"actionType")))
                && ((Number)call(value,"expiresAt")).longValue()>=now;
    }
    private static Object readStatic(Class<?> type,String name) {
        try { var f=type.getDeclaredField(name);f.setAccessible(true);return f.get(null); }
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static Object read(Object owner,String name) {
        try { var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner); }
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static Object call(Object owner,String name) {return call(owner,name,new Class<?>[0]);}
    private static Object call(Object owner,String name,Class<?>[] types,Object... args) {
        try {var m=owner.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(owner,args);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
}
