package com.branrod.crossednomad.raid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.raid.RaidOperation.Temper;
import com.branrod.crossednomad.raid.RaidOperation.Want;

import net.minecraft.util.math.BlockPos;

/** The rules every raid shares, played through on modelled houses many times over. */
final class RaidOperationTest {
	private static final BlockPos MIDDLE = new BlockPos(100, 64, -40);

	private static final class House implements RaidOperation.Site {
		final Map<BlockPos, Want> blocks = new HashMap<>();
		boolean weak;

		House(int half) {
			for (int x = -half; x <= half; x++) {
				for (int z = -half; z <= half; z++) {
					for (int y = 0; y < 3; y++) {
						if (Math.abs(x) == half || Math.abs(z) == half) { this.blocks.put(MIDDLE.add(x, y, z), y == 1 && (x + z) % 3 == 0 ? Want.WINDOW : Want.WALL); }
					}
				}
			}
			this.blocks.put(MIDDLE.add(0, 1, half), Want.DOOR);
			for (int x = -40; x <= 40; x++) { this.blocks.put(MIDDLE.add(x, 0, half + 4), Want.BARRICADE); }
			for (int x = -9; x <= 9; x++) { this.blocks.put(MIDDLE.add(x, 0, half + 2), Want.CROPS); }
		}

		@Override
		public Want want(BlockPos pos) { return this.blocks.get(pos); }

		@Override
		public boolean able(BlockPos pos) { return this.blocks.get(pos) != Want.WALL || !this.weak; }
	}

	@Test
	void aThousandRaidsStayWithinTheirLimits() {
		CrossedNomadConfig.RaidDestruction config = new CrossedNomadConfig.RaidDestruction();
		SplittableRandom random = new SplittableRandom(4L);
		int most = 0;
		int fires = 0;
		for (int raid = 0; raid < 1000; raid++) {
			House house = new House(4 + random.nextInt(6));
			int standing = house.blocks.size();
			int raiders = 1 + random.nextInt(24);
			RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, raiders, new Temper(0.5D + random.nextDouble(), random.nextDouble() * 2.5D), config, 0L, random);
			house.blocks.forEach(operation::found);
			UUID[] who = new UUID[raiders];
			for (int i = 0; i < raiders; i++) { who[i] = new UUID(raid, i); }
			Set<BlockPos> gone = new HashSet<>();
			for (long now = 0; now < 6000L; now += 100L) {
				Set<BlockPos> claimed = new HashSet<>();
				for (UUID raider : who) {
					BlockPos target = operation.pick(raider, MIDDLE.getX(), 64.0D, MIDDLE.getZ() + 12.0D, house, now);
					if (target == null) { continue; }
					assertTrue(claimed.add(target), "two of them at the same block");
					assertTrue(house.want(target) != Want.BARRICADE, "a fence is not what they came for");
					assertTrue(operation.mayBreak(raider, target, now));
				}
				for (UUID raider : who) {
					for (BlockPos target : claimed) {
						if (!operation.claimedBy(raider, target, now) || !operation.mayBreak(raider, target, now)) { continue; }
						operation.wrecked(raider, target, house.blocks.remove(target));
						assertTrue(gone.add(target));
						break;
					}
				}
			}
			for (BlockPos pos : gone) { assertTrue(operation.inside(pos)); }
			assertEquals(gone.size(), standing - house.blocks.size());
			assertTrue(gone.size() <= config.maxBlocks * 0.75D + 1.0D && operation.broken() <= operation.maxBlocks());
			assertTrue(operation.walls <= Math.round(operation.maxBlocks() * 0.35D));
			assertTrue(operation.mayBreach() || operation.maxBlocks() < 2, "some is left for getting through a wall");
			most = Math.max(most, gone.size());
			if (operation.maxFires() > 0) { fires++; }
		}
		assertTrue(most >= 30 && most <= 42, "most " + most);
		assertTrue(fires > 200 && fires < 600, "fires " + fires);
	}

	@Test
	void biggerAngrierRaidsWreckMoreAndSwitchedOffTheyWreckNothing() {
		CrossedNomadConfig.RaidDestruction config = new CrossedNomadConfig.RaidDestruction();
		SplittableRandom random = new SplittableRandom(1L);
		int few = new RaidOperation(UUID.randomUUID(), MIDDLE, 3, Temper.AVERAGE, config, 0L, random).maxBlocks();
		int many = new RaidOperation(UUID.randomUUID(), MIDDLE, 12, Temper.AVERAGE, config, 0L, random).maxBlocks();
		int angry = new RaidOperation(UUID.randomUUID(), MIDDLE, 12, new Temper(1.3D, 1.0D), config, 0L, random).maxBlocks();
		assertTrue(few < many && many < angry && angry <= config.maxBlocks);
		config.destructionEnabled = false;
		RaidOperation none = new RaidOperation(UUID.randomUUID(), MIDDLE, 12, new Temper(1.3D, 5.0D), config, 0L, random);
		assertTrue(!none.wrecking() && !none.mayLight());
	}

	@Test
	void doorsComeBeforeWallsAndARestartBuysNoSecondHelping() {
		CrossedNomadConfig.RaidDestruction config = new CrossedNomadConfig.RaidDestruction();
		RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, 6, Temper.AVERAGE, config, 0L, new SplittableRandom(2L));
		House house = new House(5);
		house.blocks.values().removeIf(want -> want == Want.BARRICADE);
		house.blocks.forEach(operation::found);
		UUID who = new UUID(1L, 1L);
		BlockPos first = operation.pick(who, MIDDLE.getX(), 64.0D, MIDDLE.getZ() + 9.0D, house, 0L);
		assertEquals(Want.DOOR, house.want(first));
		operation.wrecked(who, first, Want.DOOR);
		operation.recordBreach();
		RaidOperation loaded = RaidOperation.fromNbt(operation.writeNbt());
		assertEquals(operation.writeNbt(), loaded.writeNbt());
		assertEquals(2, loaded.broken());
		loaded.close(10L);
		assertNull(loaded.pick(who, 0.0D, 64.0D, 0.0D, house, 20L));
	}

	@Test
	void whatOneOfThemCannotBreakIsLeftForTheOthers() {
		RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, 6, Temper.AVERAGE, new CrossedNomadConfig.RaidDestruction(), 0L, new SplittableRandom(2L));
		House house = new House(5);
		house.blocks.values().removeIf(want -> want != Want.WALL);
		house.blocks.forEach(operation::found);
		house.weak = true;
		assertNull(operation.pick(new UUID(1L, 1L), MIDDLE.getX(), 64.0D, MIDDLE.getZ(), house, 0L));
		house.weak = false;
		assertEquals(Want.WALL, house.want(operation.pick(new UUID(1L, 2L), MIDDLE.getX(), 64.0D, MIDDLE.getZ(), house, 0L)));
	}

	@Test
	void comingBackAfterABreakGoesOnWithWhatIsLeft() {
		RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, 6, Temper.AVERAGE, new CrossedNomadConfig.RaidDestruction(), 0L, new SplittableRandom(2L));
		while (operation.mayBreach()) { operation.recordBreach(); }
		int spent = operation.broken();
		operation.close(5L);
		operation.resume();
		assertEquals(spent, operation.broken());
		assertTrue(!operation.mayBreach() && !operation.wrecking());
	}

	@Test
	void fireThatSpreadsIsNotCountedAsLit() {
		CrossedNomadConfig.RaidDestruction config = new CrossedNomadConfig.RaidDestruction();
		RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, 6, new Temper(1.0D, 100.0D), config, 0L, new SplittableRandom(2L));
		assertEquals(3, operation.maxFires());
		operation.recordFire();
		operation.recordSpread();
		operation.recordSpread();
		assertEquals(1, operation.lit());
		operation = RaidOperation.fromNbt(operation.writeNbt());
		assertEquals(2, operation.spread());
		while (operation.mayLight()) { operation.recordFire(); }
		while (operation.maySpread(MIDDLE)) { operation.recordSpread(); }
		assertEquals(operation.maxFires(), operation.lit());
		assertEquals(operation.maxFires() * 2, operation.lit() + operation.spread());

		// Spreading first leaves less to light.
		RaidOperation other = new RaidOperation(UUID.randomUUID(), MIDDLE, 6, new Temper(1.0D, 100.0D), config, 0L, new SplittableRandom(2L));
		while (other.maySpread(MIDDLE)) { other.recordSpread(); }
		assertTrue(!other.mayLight());
	}

	@Test
	void aFenceIsOpenedByOneOfThemAndNeverNextToAGap() {
		RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, 8, Temper.AVERAGE, new CrossedNomadConfig.RaidDestruction(), 0L, new SplittableRandom(2L));
		House house = new House(5);
		house.blocks.forEach(operation::found);
		UUID one = new UUID(1L, 1L);
		UUID other = new UUID(1L, 2L);
		BlockPos fence = MIDDLE.add(0, 0, 9);
		assertTrue(!operation.mayOpen(one, fence, 0L), "not without having said so");
		assertTrue(operation.claimBreach(one, fence, house, 0L) && operation.breaching(0L));
		assertTrue(!operation.claimBreach(other, MIDDLE.add(12, 0, 9), house, 0L), "one at a time");
		assertTrue(operation.mayOpen(one, fence, 10L) && !operation.mayOpen(other, fence, 10L));
		house.blocks.remove(fence);
		operation.release(one);
		operation.opened(fence, true);
		assertTrue(!operation.claimBreach(other, MIDDLE.add(1, 0, 9), house, 20L), "there is a gap right beside it");
		assertTrue(operation.claimBreach(other, MIDDLE.add(12, 0, 9), house, 20L));
		operation.release(other);
		house.blocks.put(fence, Want.BARRICADE);
		assertTrue(operation.claimBreach(other, MIDDLE.add(1, 0, 9), house, 30L), "somebody has closed it again");
	}

	@Test
	void whatNobodyReachesIsLeftUntilThereIsANewWayIn() {
		RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, 8, Temper.AVERAGE, new CrossedNomadConfig.RaidDestruction(), 0L, new SplittableRandom(2L));
		House house = new House(5);
		house.blocks.values().removeIf(want -> want != Want.DOOR);
		house.blocks.forEach(operation::found);
		UUID who = new UUID(1L, 1L);
		for (int attempt = 0; attempt < 2; attempt++) {
			BlockPos door = operation.pick(who, MIDDLE.getX(), 64.0D, MIDDLE.getZ() + 9.0D, house, 0L);
			assertEquals(Want.DOOR, house.want(door));
			operation.giveUp(who, door);
			assertNull(operation.pick(who, MIDDLE.getX(), 64.0D, MIDDLE.getZ() + 9.0D, house, 0L));
			operation.reconsider();
			house.blocks.forEach(operation::found);
		}
		assertNull(operation.pick(who, MIDDLE.getX(), 64.0D, MIDDLE.getZ() + 9.0D, house, 0L));
		operation.opened(MIDDLE.add(0, 0, 9), true);
		house.blocks.forEach(operation::found);
		assertEquals(Want.DOOR, house.want(operation.pick(who, MIDDLE.getX(), 64.0D, MIDDLE.getZ() + 9.0D, house, 0L)));
	}

	@Test
	void thoseLeavingOpenOneFenceAndNoMore() {
		House house = new House(5);
		RaidOperation operation = new RaidOperation(UUID.randomUUID(), MIDDLE, 8, Temper.AVERAGE, new CrossedNomadConfig.RaidDestruction(), 0L, new SplittableRandom(1L));
		UUID one = new UUID(1L, 1L);
		UUID other = new UUID(1L, 2L);
		BlockPos fence = MIDDLE.add(0, 0, 9);
		assertTrue(!operation.claimExit(one, fence, 0L), "while it lasts nobody is leaving");
		operation.close(10L);
		assertTrue(!operation.claimBreach(one, fence, house, 20L), "the attack itself is over");
		assertTrue(operation.claimExit(one, fence, 20L) && operation.mayOpen(one, fence, 30L));
		assertTrue(!operation.claimExit(other, MIDDLE.add(12, 0, 9), 30L), "one at a time");
		operation.release(one);
		operation.opened(fence, true);
		assertTrue(!RaidOperation.fromNbt(operation.writeNbt()).claimExit(other, MIDDLE.add(12, 0, 9), 40L), "one is enough, after a restart too");
		assertEquals(operation.broken(), 1, "counted like everything else");
	}
}
