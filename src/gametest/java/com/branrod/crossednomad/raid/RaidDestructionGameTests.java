package com.branrod.crossednomad.raid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.registry.ModBlocks;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameRules;

/** Real raiders at a real house: what they wreck, what they leave alone, and where it ends. */
public final class RaidDestructionGameTests implements FabricGameTest {
	private static final int HALF = 16;

	/** A wooden cabin with a door, windows, a fence, lights, a chest and a tree beside it, on grass with stone below. */
	private static final class Homestead {
		final TestContext context;
		final ServerWorld world;
		final BlockPos middle;
		final Map<BlockPos, BlockState> before = new HashMap<>();
		final List<Crossed> raiders = new ArrayList<>();
		final CrossedNomadConfig.RaidDestruction settings = ConfigManager.get().raidDestruction;
		final UUID raid = UUID.randomUUID();
		private final int radius = this.settings.boundaryRadius;
		private final double arson = this.settings.arsonChance;
		RaidOperation operation;

		Homestead(TestContext context) {
			this.context = context;
			this.world = context.getWorld();
			this.middle = context.getAbsolutePos(new BlockPos(4, 2, 4));
			this.settings.boundaryRadius = 9;
			keepLoaded(true);
			for (int x = -HALF; x <= HALF; x++) {
				for (int z = -HALF; z <= HALF; z++) {
					set(x, -2, z, Blocks.STONE.getDefaultState());
					set(x, -1, z, Blocks.GRASS_BLOCK.getDefaultState());
					for (int y = 0; y <= 6; y++) { set(x, y, z, Blocks.AIR.getDefaultState()); }
				}
			}
			for (int x = -3; x <= 3; x++) {
				for (int z = -3; z <= 3; z++) {
					for (int y = 0; y <= 2; y++) { if (Math.abs(x) == 3 || Math.abs(z) == 3) { set(x, y, z, Blocks.OAK_PLANKS.getDefaultState()); } }
					set(x, 3, z, Blocks.OAK_PLANKS.getDefaultState());
				}
			}
			for (int side : new int[] {-3, 3}) {
				set(side, 1, 0, Blocks.GLASS.getDefaultState());
				set(side, 1, 1, Blocks.GLASS.getDefaultState());
			}
			BlockState door = Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.NORTH);
			set(0, 0, 3, door.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
			set(0, 1, 3, door.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
			for (int x = -5; x <= 5; x++) { if (Math.abs(x) > 1) { set(x, 0, 6, Blocks.OAK_FENCE.getDefaultState()); } }
			set(2, 0, 5, Blocks.TORCH.getDefaultState());
			set(-2, 0, 5, Blocks.TORCH.getDefaultState());
			set(2, 0, -2, Blocks.CHEST.getDefaultState());
			((ChestBlockEntity) this.world.getBlockEntity(this.middle.add(2, 0, -2))).setStack(0, new ItemStack(Items.DIAMOND, 5));
			for (int y = 0; y <= 3; y++) { set(6, y, -6, Blocks.OAK_LOG.getDefaultState()); }
			set(6, 4, -6, Blocks.OAK_LEAVES.getDefaultState());
			// The same kind of fence, a few steps beyond the boundary.
			for (int x = -4; x <= 4; x++) { set(x, 0, -13, Blocks.OAK_FENCE.getDefaultState()); }
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, -2, -HALF), this.middle.add(HALF, 6, HALF))) { this.before.put(pos.toImmutable(), this.world.getBlockState(pos)); }
		}

		/** The plot of a test is smaller than a homestead, and nobody moves in chunks that do not tick. */
		private void keepLoaded(boolean loaded) {
			for (int x = this.middle.getX() - 32 >> 4; x <= this.middle.getX() + 32 >> 4; x++) {
				for (int z = this.middle.getZ() - 32 >> 4; z <= this.middle.getZ() + 32 >> 4; z++) { this.world.setChunkForced(x, z, loaded); }
			}
		}

		private void set(int x, int y, int z, BlockState state) { this.world.setBlockState(this.middle.add(x, y, z), state, 2 | 16); }

		void attack(int count) {
			for (int i = 0; i < count; i++) {
				Crossed mob = this.context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(4 + (i - count / 2) * 2, 2, 12));
				mob.setPersistent();
				this.raiders.add(mob);
			}
			CrossedRaidManager.begin(this.world, this.raid, this.middle.south(5), CrossedRaidTarget.Source.BASE, CrossedArchetype.HUNTER, this.raiders, this.raiders.getFirst(), count);
			this.operation = RaidDestruction.operation(this.raid);
		}

		/** Everything that is not as it was. */
		Map<BlockPos, BlockState> gone() {
			Map<BlockPos, BlockState> gone = new HashMap<>();
			this.before.forEach((pos, state) -> { if (this.world.getBlockState(pos).getBlock() != state.getBlock() && !state.isAir()) { gone.put(pos, state); } });
			return gone;
		}

		void assertOnlyWhatRaidersMayWreck() {
			for (Map.Entry<BlockPos, BlockState> entry : gone().entrySet()) {
				BlockState was = entry.getValue();
				boolean door = was.getBlock() instanceof DoorBlock;
				this.context.assertTrue(door || RaidDestruction.kind(was) != null, "they have no business with " + was + " at " + entry.getKey().subtract(this.middle));
				this.context.assertTrue(this.operation.inside(entry.getKey()), "outside of the place under attack: " + entry.getKey().subtract(this.middle));
			}
			ChestBlockEntity chest = this.world.getBlockEntity(this.middle.add(2, 0, -2)) instanceof ChestBlockEntity found ? found : null;
			this.context.assertTrue(chest != null && chest.getStack(0).getCount() == 5, "the chest and what is in it are left alone");
		}

		void done() {
			this.settings.boundaryRadius = this.radius;
			this.settings.arsonChance = this.arson;
			CrossedRaidManager.end(this.world, this.raid, "test over");
			for (Crossed raider : this.raiders) { raider.discard(); }
			for (BlockPos pos : this.before.keySet()) { this.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2 | 16); }
			this.world.getEntitiesByClass(ItemEntity.class, new Box(this.middle).expand(HALF), item -> true).forEach(Entity::discard);
			keepLoaded(false);
			this.context.complete();
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_destruction_wrecks", tickLimit = 2300)
	public void raidersWreckTheHouseAndNothingElseAndStopAtTheLimit(TestContext context) {
		Homestead home = new Homestead(context);
		home.settings.arsonChance = 0.0D;
		context.runAtTick(20, () -> home.attack(6));
		int[] atWork = {0};
		context.runAtEveryTick(() -> {
			if (home.operation == null) { return; }
			int now = (int) home.raiders.stream().filter(raider -> RaidDestruction.current(raider) != null).count();
			atWork[0] = Math.max(atWork[0], now);
			context.assertTrue(now <= home.operation.wreckers(6), "somebody has to go on looking for the owner");
		});
		context.runAtTick(2200, () -> {
			Map<BlockPos, BlockState> gone = home.gone();
			long openings = gone.values().stream().filter(state -> RaidDestruction.kind(state) == RaidOperation.Want.DOOR || RaidDestruction.kind(state) == RaidOperation.Want.WINDOW).count();
			System.out.println("[raid-destruction] broken " + home.operation.broken() + "/" + home.operation.maxBlocks() + " breached " + home.operation.breached() + " gone " + gone.size() + " openings " + openings
					+ " at work " + atWork[0]);
			home.assertOnlyWhatRaidersMayWreck();
			context.assertTrue(home.operation.broken() >= 8, "a raid leaves its mark: " + home.operation.broken());
			context.assertTrue(openings >= 2, "doors and windows go first: " + openings);
			context.assertTrue(atWork[0] >= 2, "more than one of them at a time");
			// The lower half of a door goes with the upper.
			context.assertTrue(gone.size() <= home.operation.broken() + 1 && home.operation.broken() <= home.operation.maxBlocks(), "never beyond the limit");
			home.done();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_destruction_fire", tickLimit = 2300)
	public void arsonBurnsALittleAndGoesOut(TestContext context) {
		Homestead home = new Homestead(context);
		home.settings.arsonChance = 1.0D;
		boolean rule = home.world.getGameRules().getBoolean(GameRules.DO_FIRE_TICK);
		home.world.getGameRules().get(GameRules.DO_FIRE_TICK).set(true, home.world.getServer());
		home.world.setWeather(12000, 0, false, false);
		context.runAtTick(20, () -> home.attack(6));
		int[] fires = {0};
		context.runAtEveryTick(() -> {
			if (context.getTick() % 10 != 0) { return; }
			int burning = 0;
			for (BlockPos pos : home.before.keySet()) { if (home.world.getBlockState(pos).isOf(ModBlocks.RAID_FIRE)) { burning++; } }
			fires[0] = Math.max(fires[0], burning);
		});
		context.runAtTick(1500, () -> CrossedRaidManager.end(home.world, home.raid, "test"));
		context.runAtTick(2250, () -> {
			System.out.println("[raid-destruction] lit " + home.operation.lit() + " burned " + home.operation.burned() + "/" + home.operation.maxBurned() + " most fires " + fires[0] + " gone " + home.gone().size());
			home.world.getGameRules().get(GameRules.DO_FIRE_TICK).set(rule, home.world.getServer());
			context.assertTrue(fires[0] > 0, "somebody lights a fire");
			context.assertTrue(home.operation.burned() > 0, "and it burns something");
			context.assertTrue(home.operation.burned() <= home.operation.maxBurned(), "burned " + home.operation.burned());
			for (BlockPos pos : home.before.keySet()) {
				context.assertTrue(!home.world.getBlockState(pos).isIn(net.minecraft.registry.tag.BlockTags.FIRE), "every fire has gone out");
			}
			home.assertOnlyWhatRaidersMayWreck();
			home.done();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_destruction_resumed", tickLimit = 200)
	public void aRaidThatComesBackHasNoFreshLimitAndNoFreeHand(TestContext context) {
		Homestead home = new Homestead(context);
		home.attack(4);
		while (home.operation.mayBreach()) { home.operation.recordBreach(); }
		int spent = home.operation.broken();
		CrossedRaidManager.end(home.world, home.raid, "players left area");
		CrossedRaidManager.begin(home.world, home.raid, home.middle.south(5), CrossedRaidTarget.Source.BASE, CrossedArchetype.HUNTER, home.raiders, home.raiders.getFirst(), 4);
		Crossed raider = home.raiders.getFirst();
		context.assertTrue(RaidDestruction.operation(home.raid) == home.operation && home.operation.broken() == spent, "the same limit, already spent");
		context.assertTrue(!RaidDestruction.mayBreach(raider, home.middle), "nobody digs any further into the place");
		context.assertTrue(RaidDestruction.mayBreach(raider, home.middle.add(200, 0, 0)), "elsewhere the usual rules apply");
		home.done();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_destruction_no_griefing", tickLimit = 900)
	public void withoutMobGriefingNothingIsTouched(TestContext context) {
		Homestead home = new Homestead(context);
		home.settings.arsonChance = 1.0D;
		home.world.getGameRules().get(GameRules.DO_MOB_GRIEFING).set(false, home.world.getServer());
		context.runAtTick(20, () -> home.attack(5));
		context.runAtTick(800, () -> {
			home.world.getGameRules().get(GameRules.DO_MOB_GRIEFING).set(true, home.world.getServer());
			Map<BlockPos, BlockState> gone = home.gone();
			context.assertTrue(home.raiders.stream().anyMatch(raider -> raider.getBlockPos().getSquaredDistance(home.middle.south(8)) > 9.0D || raider.age > 700), "they are alive and about");
			home.done();
			context.assertTrue(gone.isEmpty(), "gone: " + gone);
		});
	}
}
