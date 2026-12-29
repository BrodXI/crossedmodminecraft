package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.raid.RaidDestruction;
import com.branrod.crossednomad.raid.RaidOperation;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** A raid is over and they are leaving, from inside a fence they only got into by dropping over it from a slope. */
public final class RetreatGameTests implements FabricGameTest {
	private static final int HALF = 30;
	private static final int RING = 8;

	private static final class Yard {
		final TestContext context;
		final ServerWorld world;
		final BlockPos middle;
		final PopulationDirector director;
		final PopulationGroup group;
		final List<Crossed> bodies = new ArrayList<>();
		final Map<UUID, Vec3d> before = new HashMap<>();
		final Set<UUID> out = new HashSet<>();
		final Set<BlockPos> fences = new HashSet<>();
		final CampLifeGameTests.Guest watcher;
		int jumps;

		/** @param gap whether the west side is open somewhere */
		Yard(TestContext context, boolean gap) {
			this.context = context;
			this.world = context.getWorld();
			this.middle = context.getAbsolutePos(new BlockPos(4, 2, 4));
			load(true);
			for (int x = -HALF; x <= HALF; x++) {
				for (int z = -HALF; z <= HALF; z++) {
					// To the north a slope that is too steep to climb.
					int up = z >= -RING ? 0 : z == -RING - 1 ? 1 : 4;
					// Air as well: the test has walls of its own that nobody sees.
					for (int y = -2; y <= 12; y++) { set(x, y, z, (y < up ? Blocks.STONE : Blocks.AIR).getDefaultState()); }
				}
			}
			for (int at = -RING; at <= RING; at++) {
				for (int side : new int[] {-RING, RING}) {
					fence(at, side);
					if (!(gap && side == -RING && at >= 5 && at <= 6)) { fence(side, at); }
				}
			}
			SplittableRandom random = new SplittableRandom(this.middle.asLong());
			PopulationState state = new PopulationState();
			this.group = new PopulationGroup(PopulationSeeder.uuid(random), this.middle.getX(), this.middle.getZ(), 0L);
			for (int i = 0; i < 6; i++) { PopulationSeeder.add(this.group, CrossedArchetype.HUNTER, random); }
			state.add(this.group);
			this.director = new PopulationDirector(this.world, state, CrossedNomadConfig::new, 1L, true);
			// Somebody is watching from above, so nobody may simply be gone.
			this.watcher = CampLifeGameTests.Guest.join(this.world, Vec3d.ofBottomCenter(this.middle.up(16)), GameMode.CREATIVE);
		}

		void begin() {
			// Not before: a band nobody sees may split up at any time.
			PopulationDirector.attach(this.director);
			for (PopulationMember member : List.copyOf(this.group.members())) {
				int i = this.bodies.size();
				boolean last = i == 5;
				Crossed body = this.director.embody(this.group, member, this.middle.add(last ? 2 : -2 + i, 0, last ? -5 : 1));
				if (last) { body.refreshPositionAndAngles(this.middle.getX() + 2.29D, this.middle.getY() + 1.5D, this.middle.getZ() - RING + 0.63D, 0.0F, 0.0F); }
				this.bodies.add(body);
			}
			UUID raid = UUID.randomUUID();
			RaidDestruction.open(this.world, raid, this.middle, 6, RaidOperation.Temper.AVERAGE);
			RaidDestruction.attend(this.world, raid, this.bodies, true);
			RaidDestruction.close(this.world, raid);
			this.group.assign(GroupObjective.RETREAT, this.middle.getX() - 390.0D, this.middle.getZ() - 92.0D, 1_000_000L);
		}

		private void fence(int x, int z) {
			set(x, 0, z, Blocks.OAK_FENCE.getDefaultState());
			this.fences.add(this.middle.add(x, 0, z));
		}

		private void set(int x, int y, int z, BlockState state) { this.world.setBlockState(this.middle.add(x, y, z), state, 3); }

		private void load(boolean loaded) {
			for (int x = this.middle.getX() - HALF - 16 >> 4; x <= this.middle.getX() + HALF + 16 >> 4; x++) {
				for (int z = this.middle.getZ() - HALF - 16 >> 4; z <= this.middle.getZ() + HALF + 16 >> 4; z++) { this.world.setChunkForced(x, z, loaded); }
			}
		}

		void tick() {
			for (Crossed body : this.bodies) {
				if (body.isRemoved()) { continue; }
				Vec3d last = this.before.put(body.getUuid(), body.getPos());
				if (last != null && last.distanceTo(body.getPos()) > 3.0D) { this.jumps++; }
				if (Math.abs(body.getX() - this.middle.getX()) > RING + 3 || body.getZ() - this.middle.getZ() > RING + 3) { this.out.add(body.getUuid()); }
				// The land ends here.
				if (Math.abs(body.getX() - this.middle.getX()) > HALF - 3) { body.setAiDisabled(true); }
			}
			if (this.context.getTick() % 100L == 0L) {
				for (Crossed body : this.bodies) {
					CrossedNomad.LOGGER.info("[Retreat] {} {} at {} roam {} idle {} target {} {}", this.context.getTick(), body.getUuid().equals(this.group.leaderId()) ? "LEAD" : "",
							body.isRemoved() ? "gone" : body.getPos().subtract(Vec3d.of(this.middle)), body.getRoamDestination() == null ? null : body.getRoamDestination().subtract(this.middle),
							body.getNavigation().isIdle(), body.getTarget() == null ? null : body.getTarget().getType(), this.group.objective());
				}
			}
		}

		int broken() { return (int) this.fences.stream().filter(pos -> this.world.getBlockState(pos).isAir()).count(); }

		void close() {
			PopulationDirector.detach(this.director);
			this.watcher.leave();
			this.bodies.forEach(Crossed::discard);
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, -2, -HALF), this.middle.add(HALF, 12, HALF))) { this.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			load(false);
		}
	}

	private static void leave(TestContext context, boolean gap, int limit, int mostBroken) {
		Yard yard = new Yard(context, gap);
		context.runAtEveryTick(() -> {
			// The land takes a moment until anybody can move on it.
			if (context.getTick() < 60) { return; }
			if (context.getTick() == 60) { yard.begin(); }
			yard.tick();
			if (context.getTick() < limit && yard.out.size() < 6) { return; }
			int broken = yard.broken();
			int out = yard.out.size();
			CrossedNomad.LOGGER.info("[Retreat] gap {}: {} of 6 out after {} ticks, fences broken {}, jumps {}", gap, out, context.getTick(), broken, yard.jumps);
			yard.close();
			context.assertEquals(out, 6, "of those who left");
			context.assertTrue(broken <= mostBroken, "fences broken on the way out: " + broken);
			context.assertEquals(yard.jumps, 0, "steps nobody can take");
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "retreat_gap", tickLimit = 1300, required = true)
	public void whoeverIsLeftOnTheFenceFindsTheWayOut(TestContext context) { leave(context, true, 1200, 0); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "retreat_closed", tickLimit = 2100, required = true)
	public void thoseShutInOpenOneFenceAndLeave(TestContext context) { leave(context, false, 2000, 1); }

	/**
	 * Whoever wants out presses against the fence. Then the middle of the body is in the cell of the fence itself, and from the
	 * top of a fence both sides are in reach, so nobody was ever shut in and nobody opened anything.
	 */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "retreat_pressed", tickLimit = 200, required = true)
	public void whoeverIsPressedAgainstTheFenceStillOpensIt(TestContext context) {
		Yard yard = new Yard(context, false);
		context.runAtTick(60, yard::begin);
		context.runAtTick(70, () -> {
			Crossed one = yard.bodies.get(0);
			one.setAiDisabled(true);
			one.setTarget(null);
			// The director says so itself, but not at any particular moment.
			one.setWithdrawing(true);
			one.refreshPositionAndAngles(yard.middle.getX() - RING + 0.5D + 0.125D + one.getWidth() / 2.0D, yard.middle.getY(), yard.middle.getZ() - 3.8D, 0.0F, 0.0F);
			one.move(net.minecraft.entity.MovementType.SELF, new Vec3d(0.0D, -0.08D, 0.0D));
			boolean leaving = one.isWithdrawing() && one.isOnGround();
			boolean inFence = yard.fences.contains(one.getBlockPos());
			boolean opens = RaidDestruction.breakOut(yard.world, one, yard.middle.getX() - 390.0D, yard.middle.getZ() - 92.0D);
			yard.close();
			context.assertTrue(leaving && inFence, "stands leaving at the fence: withdrawing " + one.isWithdrawing() + " on ground " + one.isOnGround() + " in the fence " + inFence + " target " + one.getTarget() + " " + one.getPos().subtract(Vec3d.of(yard.middle)));
			context.assertTrue(opens, "sees that they are shut in and opens the fence");
			context.complete();
		});
	}
}
