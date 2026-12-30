package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;
import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.registry.StructureBlocks;
import com.branrod.crossednomad.structure.ActivitySpot;
import com.branrod.crossednomad.structure.BuildPiece;
import com.branrod.crossednomad.structure.Canvas;
import com.branrod.crossednomad.structure.Components;
import com.branrod.crossednomad.structure.Plot;
import com.branrod.crossednomad.structure.StructureDefinition;
import com.branrod.crossednomad.structure.Structures;
import com.branrod.crossednomad.structure.block.CotBlock;
import com.branrod.crossednomad.structure.block.PanelBlock;
import com.branrod.crossednomad.structure.block.TallyBoardBlock;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

/** Structures out of real blocks: that they stand, come apart in one piece, and are lived in. */
public final class StructureGameTests implements FabricGameTest {
	/** A complete one with its people in it. */
	static Site stand(TestContext context, String design, int seed, Direction facing, int people) {
		Site site = new Site(context, 0);
		site.gate = facing;
		site.inhabit(people, false);
		site.config.camps.expansionChancePerDay = 0.0D;
		site.camp.plan = CampPlan.whole(design, seed);
		site.camp.work = site.camp.plan.total();
		// Nobody stands where something is going to be.
		for (int i = 0; i < people; i++) { site.bodies.get(i).refreshPositionAndAngles(site.middle.add(CampLayout.turn(new BlockPos(-4 + i, 0, 17), facing)), 0.0F, 0.0F); }
		site.director.camps.found(site.camp, site.crew, new CampSite.Place(site.middle, facing), Structures.get(design).shape());
		List<CampPlan.Column> yard = site.camp.blueprint().yard().stream().filter(at -> site.camp.blueprint().expected(new BlockPos(at.x(), 0, at.z())) == null && Math.hypot(at.x() - site.camp.blueprint().fire().getX(), at.z() - site.camp.blueprint().fire().getZ()) > 1.6D)
				.sorted(java.util.Comparator.comparingDouble(at -> Math.hypot(at.x() - site.camp.blueprint().fire().getX(), at.z() - site.camp.blueprint().fire().getZ()))).toList();
		for (int i = 0; i < people; i++) { site.bodies.get(i).refreshPositionAndAngles(site.middle.add(CampLayout.turn(new BlockPos(yard.get(2 * i).x(), 0, yard.get(2 * i).z()), facing)), 0.0F, 0.0F); }
		return site;
	}

	private static BlockPos at(Site site, BlockPos plan) { return site.middle.add(CampLayout.turn(plan, site.gate)); }

	private static List<BlockPos> find(Site site, Predicate<BlockState> what) {
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos pos : BlockPos.iterate(site.middle.add(-13, 0, -13), site.middle.add(13, 12, 13))) { if (what.test(site.world.getBlockState(pos))) { found.add(pos.toImmutable()); } }
		return found;
	}

	private static int drops(ServerWorld world, BlockPos around, Item item) {
		int count = 0;
		for (ItemEntity drop : world.getEntitiesByClass(ItemEntity.class, new Box(around).expand(6.0D), drop -> drop.getStack().isOf(item))) {
			count += drop.getStack().getCount();
			drop.discard();
		}
		return count;
	}

	// ---------------------------------------------------------------- as blocks

	/** Twice as wide as anything the mod draws, only to see that a site may be larger than the first camp was. */
	private static final class WideYard implements StructureDefinition {
		@Override public String id() { return "gametest_wide_yard"; }
		@Override public int reach() { return 22; }

		@Override
		public void draw(Canvas canvas, java.util.random.RandomGenerator dice) {
			Plot plot = new Plot().add(-14, -14, 13, 13);
			plot.level(canvas);
			Components.gate(canvas.at(-2, 14, 0), dice);
			Components.leanTo(canvas.at(-12, -12, 0), 3, dice);
			Components.hearth(canvas.at(0, 1, 0), dice);
			Components.path(canvas, -1, 13, 0, 1);
			Components.palisade(canvas, plot, dice);
			Components.alongTheWall(canvas, plot, dice);
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_wide", tickLimit = 1200, required = true)
	public void aSiteMayBeLargerThanTheFirstCamp(TestContext context) {
		if (Structures.get("gametest_wide_yard") == null) { Structures.register(new WideYard()); }
		Site site = new Site(context, 0);
		for (BlockPos pos : BlockPos.iterate(site.middle.add(-26, -1, -26), site.middle.add(26, 9, 26))) { site.world.setBlockState(pos, pos.getY() < site.middle.getY() ? Blocks.GRASS_BLOCK.getDefaultState() : Blocks.AIR.getDefaultState()); }
		site.inhabit(4, false);
		for (Crossed body : site.bodies) { body.refreshPositionAndAngles(site.middle.add(0, 0, 24), 0.0F, 0.0F); }
		site.camp.plan = CampPlan.whole("gametest_wide_yard", 3);
		site.camp.work = site.camp.plan.total();
		site.director.camps.found(site.camp, site.crew, new CampSite.Place(site.middle, Direction.EAST), CampPlan.Shape.OPEN);
		int missing = 0;
		for (CampPlan.Step step : site.camp.plan.steps()) {
			for (BuildPiece piece : step.pieces()) {
				for (BuildPiece.Cell cell : piece.cells(Direction.EAST)) { if (!site.world.getBlockState(site.middle.add(CampLayout.turn(cell.at(), Direction.EAST))).isOf(cell.state().getBlock())) { missing++; } }
			}
		}
		context.assertTrue(missing == 0, missing + " blocks are not there");
		long trodden = BlockPos.stream(site.middle.add(-14, -1, -14), site.middle.add(14, -1, 14)).filter(pos -> Math.hypot(pos.getX() - site.middle.getX(), pos.getZ() - site.middle.getZ()) > 13.5D && !site.world.getBlockState(pos).isOf(Blocks.GRASS_BLOCK)).count();
		context.assertTrue(trodden > 20, "the ground far out is theirs as well: " + trodden);
		context.assertTrue(site.camp.inside(site.camp.x + 12.5D, site.camp.z - 12.5D) && site.camp.grounds(site.camp.x + 12.5D, site.camp.z - 12.5D), "and they know it");
		// In through the gate and to bed in the farthest corner.
		Crossed body = site.bodies.get(0);
		body.refreshPositionAndAngles(site.middle.add(CampLayout.turn(new BlockPos(-1, 0, 11), Direction.EAST)), 0.0F, 0.0F);
		site.world.setTimeOfDay(15000L);
		when(context, site, 1000L, tick -> {
			if (tick % 200 == 40 && body.getCampActivity() != CampActivity.SLEEP) { site.director.camps.send(site.camp, body, CampActivity.SLEEP); }
			return body.getCampActivity() == CampActivity.SLEEP;
		});
	}

	/** Whatever way it looks, every block is there and stays there when it is asked whether it may. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_facings", tickLimit = 200, required = true)
	public void everyFacingStandsAndHolds(TestContext context) {
		List<String> faults = new ArrayList<>();
		for (String design : List.of("raider_camp", "hillside_hideout", "scout_post")) {
			for (Direction facing : Direction.Type.HORIZONTAL) {
				Site site = stand(context, design, 40 + facing.getHorizontal(), facing, 1);
				int missing = 0;
				for (CampPlan.Step step : site.camp.plan.steps()) {
					if (!site.camp.placed.get(step.id())) { faults.add(design + " " + facing + ": a step of the " + step.part() + " is not there"); }
					for (BuildPiece piece : step.pieces()) {
						for (BuildPiece.Cell cell : piece.cells(facing)) {
							BlockPos pos = at(site, cell.at());
							BlockState there = site.world.getBlockState(pos);
							if (!there.isOf(cell.state().getBlock())) {
								if (missing++ < 3) { faults.add(design + " " + facing + ": " + there.getBlock() + " instead of " + cell.state().getBlock() + " at " + cell.at().toShortString()); }
							} else if (!there.canPlaceAt(site.world, pos) && !(there.getBlock() instanceof BedBlock)) {
								faults.add(design + " " + facing + ": nothing holds " + there + " at " + cell.at().toShortString());
							}
						}
					}
				}
				// Something next to each of them changes. Nothing may fall off.
				int before = find(site, state -> !state.isAir()).size();
				for (BlockPos pos : find(site, state -> !state.isAir())) { site.world.updateNeighbors(pos, site.world.getBlockState(pos).getBlock()); site.world.getBlockState(pos).updateNeighbors(site.world, pos, Block.NOTIFY_ALL); }
				int after = find(site, state -> !state.isAir()).size();
				if (before != after) { faults.add(design + " " + facing + ": " + (before - after) + " blocks fell off"); }
				site.clear();
			}
		}
		context.assertTrue(faults.isEmpty(), faults.size() + ": " + faults.stream().limit(8).toList());
		context.complete();
	}

	/** Beds, doors, banners and boards: whichever part is hit, all of it goes, one drops in Survival and none in Creative. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_linked", tickLimit = 200, required = true)
	public void whatBelongsTogetherComesApartTogether(TestContext context) {
		Site site = new Site(context, 0);
		ServerWorld world = site.world;
		BlockPos base = site.middle;
		Guest guest = Guest.join(world, Vec3d.ofBottomCenter(base.add(3, 0, 3)), GameMode.SURVIVAL);
		List<String> faults = new ArrayList<>();
		String[] ways = {"survival", "creative", "explosion", "replaced"};
		for (Direction facing : Direction.Type.HORIZONTAL) {
			for (Block block : List.of(StructureBlocks.BURLAP_COT, StructureBlocks.RAIDER_DOOR, StructureBlocks.RAIDER_BANNER, StructureBlocks.TALLY_BOARD)) {
				int parts = block instanceof PanelBlock ? 4 : 2;
				for (int part = 0; part < parts; part++) {
					for (String way : ways) {
						BlockPos[] cells = put(world, base, block, facing);
						guest.player().changeGameMode(way.equals("creative") ? GameMode.CREATIVE : GameMode.SURVIVAL);
						for (BlockPos cell : cells) { if (!world.getBlockState(cell).isOf(block)) { faults.add(block + " was not put up " + facing); } }
						switch (way) {
							case "explosion" -> world.createExplosion(null, cells[part].getX() + 0.5D, cells[part].getY() + 0.5D, cells[part].getZ() + 0.5D, 2.0F, World.ExplosionSourceType.TNT);
							case "replaced" -> world.setBlockState(cells[part], Blocks.STONE.getDefaultState());
							default -> guest.player().interactionManager.tryBreakBlock(cells[part]);
						}
						int left = 0;
						for (BlockPos cell : cells) { if (world.getBlockState(cell).isOf(block)) { left++; } }
						int dropped = drops(world, base, block.asItem());
						// Whatever is put in the place of the part that drops takes the drop with it, as with a door.
						boolean right = switch (way) {
							case "survival" -> dropped == 1;
							case "creative" -> dropped == 0;
							default -> dropped <= 1;
						};
						if (left > 0 || !right) { faults.add(block.getName().getString() + " " + facing + ", part " + part + ", " + way + ": " + left + " left, " + dropped + " dropped"); }
						for (BlockPos pos : BlockPos.iterate(base.add(-4, 0, -4), base.add(4, 4, 4))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
						for (BlockPos pos : BlockPos.iterate(base.add(-4, -1, -4), base.add(4, -1, 4))) { world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), 18); }
						for (BlockPos pos : BlockPos.iterate(base.add(-4, -4, -4), base.add(4, -2, 4))) { world.setBlockState(pos, Blocks.STONE.getDefaultState(), 18); }
						for (ItemEntity drop : world.getEntitiesByClass(ItemEntity.class, new Box(base).expand(8.0D), drop -> true)) { drop.discard(); }
					}
				}
			}
		}
		guest.leave();
		for (BlockPos pos : BlockPos.iterate(base.add(-4, -4, -4), base.add(4, -2, 4))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
		site.clear();
		context.assertTrue(faults.isEmpty(), faults.size() + ": " + faults.stream().limit(8).toList());
		context.complete();
	}

	private static BlockPos[] put(ServerWorld world, BlockPos base, Block block, Direction facing) {
		if (block instanceof PanelBlock) {
			BlockPos[] all = PanelBlock.quarters(base, facing);
			for (BlockPos cell : all) { world.setBlockState(cell.offset(facing.getOpposite()), Blocks.OAK_PLANKS.getDefaultState(), 18); }
			for (int i = 0; i < 4; i++) { world.setBlockState(all[i], block.getDefaultState().with(PanelBlock.FACING, facing).with(PanelBlock.QUARTER, i), 18); }
			return all;
		}
		if (block instanceof DoorBlock) {
			world.setBlockState(base, block.getDefaultState().with(DoorBlock.FACING, facing), 18);
			world.setBlockState(base.up(), block.getDefaultState().with(DoorBlock.FACING, facing).with(DoorBlock.HALF, DoubleBlockHalf.UPPER), 18);
			return new BlockPos[] {base, base.up()};
		}
		world.setBlockState(base, block.getDefaultState().with(BedBlock.FACING, facing).with(BedBlock.PART, BedPart.FOOT), 18);
		world.setBlockState(base.offset(facing), block.getDefaultState().with(BedBlock.FACING, facing).with(BedBlock.PART, BedPart.HEAD), 18);
		return new BlockPos[] {base, base.offset(facing)};
	}

	/** Shapes are where the wood is: a player can stand in the door, sit in no wall, and is stopped by a palisade. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_shapes", tickLimit = 100, required = true)
	public void whatLooksSolidIsSolid(TestContext context) {
		Site site = stand(context, "raider_camp", 9, Direction.EAST, 1);
		List<String> faults = new ArrayList<>();
		for (BlockPos door : find(site, state -> state.isOf(StructureBlocks.RAIDER_DOOR) && state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER)) {
			BlockState shut = site.world.getBlockState(door).with(DoorBlock.OPEN, false);
			BlockState open = shut.with(DoorBlock.OPEN, true);
			if (shut.getCollisionShape(site.world, door).equals(open.getCollisionShape(site.world, door))) { faults.add("an open door is as shut as before"); }
		}
		if (find(site, state -> state.isOf(StructureBlocks.RAIDER_DOOR)).isEmpty()) { faults.add("no door at all"); }
		for (BlockPos pos : find(site, state -> state.isOf(StructureBlocks.RAIDER_LOG) || state.isOf(StructureBlocks.CHARRED_LOG))) {
			if (!site.world.getBlockState(pos).isFullCube(site.world, pos)) { faults.add("a log one can walk into"); }
		}
		for (BlockPos pos : find(site, state -> state.isOf(StructureBlocks.LOG_BENCH) || state.getBlock() instanceof CotBlock)) {
			double top = site.world.getBlockState(pos).getCollisionShape(site.world, pos).getMax(Direction.Axis.Y);
			if (Math.abs(top - 0.5625D) > 0.001D) { faults.add("somebody would float or sink at " + top); }
		}
		for (BlockPos pos : find(site, state -> state.isOf(StructureBlocks.RAIDER_BANNER))) {
			if (!site.world.getBlockState(pos).getCollisionShape(site.world, pos).isEmpty()) { faults.add("cloth stops people"); }
			if (site.world.getBlockState(pos).getOutlineShape(site.world, pos).isEmpty()) { faults.add("cloth nobody can hit"); }
		}
		site.clear();
		context.assertTrue(faults.isEmpty(), "" + faults);
		context.complete();
	}

	// ---------------------------------------------------------------- a player at home in it

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_sleep", tickLimit = 300, required = true)
	public void aPlayerSleepsInTheirBed(TestContext context) {
		Site site = stand(context, "raider_camp", 5, Direction.NORTH, 1);
		site.bodies.forEach(Crossed::discard);
		PopulationDirector.detach(site.director);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		site.world.calculateAmbientDarkness();
		List<BlockPos> heads = find(site, state -> state.getBlock() instanceof CotBlock && state.get(BedBlock.PART) == BedPart.HEAD);
		BlockPos head = heads.get(0);
		BlockPos foot = head.offset(site.world.getBlockState(head).get(BedBlock.FACING).getOpposite());
		Guest guest = Guest.join(site.world, Vec3d.ofBottomCenter(foot.up()), GameMode.SURVIVAL);
		var byDay = guest.player().trySleep(head).left().orElse(null);
		site.world.setTimeOfDay(14000L);
		context.runAtTick(20, () -> {
			site.world.calculateAmbientDarkness();
			var refused = guest.player().trySleep(head).left().orElse(null);
			boolean sleeping = guest.player().isSleeping();
			BlockPos spawn = guest.player().getSpawnPointPosition();
			boolean both = site.world.getBlockState(head).get(BedBlock.OCCUPIED);
			boolean taken = CotBlock.occupied(site.world, head) && CotBlock.occupied(site.world, foot);
			guest.player().wakeUp(false, true);
			boolean free = !site.world.getBlockState(head).get(BedBlock.OCCUPIED);
			boolean room = site.world.isSpaceEmpty(guest.player());
			Vec3d stood = guest.player().getPos().subtract(Vec3d.of(site.middle));
			var respawn = guest.player().getRespawnTarget(false, net.minecraft.world.TeleportTarget.NO_OP);
			guest.leave();
			site.clear();
			site.world.setTimeOfDay(clock + 20);
			context.assertTrue(byDay == PlayerEntity.SleepFailureReason.NOT_POSSIBLE_NOW, "nobody sleeps by day: " + byDay);
			context.assertTrue(refused == null && sleeping, "by night they do: " + refused);
			context.assertTrue(head.equals(spawn), "and wake up here from now on: " + spawn);
			context.assertTrue(both && taken, "the bed is taken meanwhile");
			context.assertTrue(free && room, "and free afterwards, with them beside it: " + stood);
			context.assertTrue(!respawn.missingRespawnBlock() && respawn.pos().isInRange(Vec3d.of(head), 4.0D), "whoever dies comes back here");
			context.complete();
		});
	}

	// ---------------------------------------------------------------- and those who live there

	/** Waits until the first of them is at it, or says why nobody is. */
	private interface Then { boolean go(long tick); }

	private static void when(TestContext context, Site site, long limit, Then... stages) {
		long clock = site.world.getTimeOfDay();
		int[] stage = {0};
		long[] since = {0L};
		context.runAtEveryTick(() -> {
			if (stage[0] >= stages.length || context.getTick() < 2) { return; }
			// Some sheep that wanders by is something to hunt, and not what this is about.
			if (context.getTick() % 10 == 2) { site.world.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, new Box(site.middle).expand(64.0D, 24.0D, 64.0D), one -> !(one instanceof Crossed)).forEach(net.minecraft.entity.Entity::discard); }
			try {
				if (stages[stage[0]].go(context.getTick() - since[0])) {
					stage[0]++;
					since[0] = context.getTick();
				} else if (context.getTick() - since[0] > limit) {
					throw new net.minecraft.test.GameTestException("stage " + stage[0] + " takes too long: " + site.bodies.stream().map(body -> body.getCampActivity() + " at " + body.getPos().subtract(Vec3d.of(site.middle))).toList());
				}
			} catch (RuntimeException failure) {
				stage[0] = stages.length;
				site.clear();
				site.world.setTimeOfDay(clock);
				throw failure;
			}
			if (stage[0] == stages.length) {
				site.clear();
				site.world.setTimeOfDay(clock);
				context.complete();
			}
		});
	}

	/** Up the ladder rung by rung, onto the platform, and down again on their own feet. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_tower_south", tickLimit = 2400, required = true)
	public void somebodyClimbsTheTowerAndComesDown(TestContext context) { tower(context, Direction.SOUTH, 2); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_tower_west", tickLimit = 2400, required = true)
	public void somebodyClimbsTheTowerFacingWest(TestContext context) { tower(context, Direction.WEST, 11); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_tower_north", tickLimit = 2400, required = true)
	public void somebodyClimbsTheTowerFacingNorth(TestContext context) { tower(context, Direction.NORTH, 23); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_tower_east", tickLimit = 2400, required = true)
	public void somebodyClimbsTheTowerFacingEast(TestContext context) { tower(context, Direction.EAST, 31); }

	private static void tower(TestContext context, Direction facing, int seed) {
		Site site = stand(context, "raider_camp", seed, facing, 1);
		Guest watcher = watcher(site);
		Crossed body = site.bodies.get(0);
		Vec3d[] was = {body.getPos()};
		double[] fastest = {0.0D};
		int[] rungs = {0};
		double[] top = {0.0D};
		Runnable look = () -> {
			fastest[0] = Math.max(fastest[0], was[0].distanceTo(body.getPos()));
			was[0] = body.getPos();
			if (body.getCampActivity() == CampActivity.CLIMB && body.isClimbing()) { rungs[0]++; }
			top[0] = Math.max(top[0], body.getY() - site.middle.getY());
		};
		when(context, site, 700L,
				tick -> { look.run(); return tick % 40 == 0 && site.director.camps.send(site.camp, body, CampActivity.LOOKOUT); },
				tick -> { look.run(); return body.getCampActivity() == CampActivity.LOOKOUT; },
				tick -> {
					look.run();
					if (tick < 100) { return false; }
					context.assertTrue(top[0] >= 4.0D && body.isOnGround(), "up on the platform, at " + top[0]);
					context.assertTrue(rungs[0] > 25, "climbed, not lifted: " + rungs[0]);
					body.getCampRole().finish();
					return true;
				},
				tick -> { look.run(); return !body.getCampRole().aloft(); },
				tick -> {
					look.run();
					if (tick < 20) { return false; }
					CrossedNomad.LOGGER.info("[Structure] tower {}: up to {}, {} ticks on the ladder, fastest {}", facing, top[0], rungs[0], fastest[0]);
					context.assertTrue(body.getY() - site.middle.getY() < 1.0D && body.getHealth() >= body.getMaxHealth(), "down on the ground and unhurt");
					context.assertTrue(fastest[0] < 0.9D, "never faster than anybody moves: " + fastest[0]);
					watcher.leave();
					return true;
				});
	}

	private static Guest watcher(Site site) { return Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(20, 14, 0)), GameMode.CREATIVE); }

	/** An enemy ends the watch, and a ladder that is hacked away in the middle of it does not leave anybody hanging in the air. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_tower_alarm", tickLimit = 9000, required = true)
	public void nobodyHangsInTheAir(TestContext context) {
		Site site = stand(context, "raider_camp", 2, Direction.SOUTH, 1);
		Guest watcher = watcher(site);
		Crossed body = site.bodies.get(0);
		body.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 4));
		Guest[] enemy = {null};
		when(context, site, 3000L,
				tick -> tick % 40 == 0 && site.director.camps.send(site.camp, body, CampActivity.LOOKOUT),
				tick -> body.getCampActivity() == CampActivity.LOOKOUT,
				tick -> {
					enemy[0] = Guest.join(site.world, Vec3d.of(site.middle).add(CampLayout.turn(0.5D, 0.0D, 3.5D, site.gate)), GameMode.SURVIVAL);
					enemy[0].player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 4));
					body.setTarget(enemy[0].player());
					return true;
				},
				tick -> body.getY() - site.middle.getY() < 1.0D && !body.getCampRole().aloft() && body.getCampActivity() == CampActivity.NONE && body.squaredDistanceTo(enemy[0].player()) < 9.0D,
				tick -> {
					body.setTarget(null);
					enemy[0].leave();
					return true;
				},
				tick -> tick > 20 && tick % 40 == 0 && !body.getCampRole().alarmed() && !body.getCampRole().disturbed() && site.director.camps.send(site.camp, body, CampActivity.LOOKOUT),
				tick -> body.getCampActivity() == CampActivity.CLIMB && body.getY() - site.middle.getY() > 2.0D,
				tick -> {
					find(site, state -> state.getBlock() instanceof LadderBlock).forEach(rung -> site.world.breakBlock(rung, false));
					return true;
				},
				tick -> {
					if (!body.isOnGround() || body.getCampActivity() == CampActivity.CLIMB || body.getCampRole().aloft()) { return false; }
					context.assertTrue(!site.director.camps.send(site.camp, body, CampActivity.LOOKOUT), "nobody sets out for a ladder that is gone");
					watcher.leave();
					return true;
				});
	}

	/** They take a bed, one each, without the night taking any notice, and it is anybody's again afterwards. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_beds", tickLimit = 2400, required = true)
	public void theySleepInBedsOfTheirOwn(TestContext context) {
		Site site = stand(context, "raider_camp", 7, Direction.WEST, 3);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(15000L);
		Crossed body = site.bodies.get(0);
		Crossed other = site.bodies.get(1);
		BlockPos[] bed = {null};
		when(context, site, 900L,
				tick -> tick % 40 == 0 && site.director.camps.send(site.camp, body, CampActivity.SLEEP),
				tick -> {
					// Something that comes by in the night can startle anybody on the way to bed.
					if (tick % 200 == 199 && body.getCampActivity() != CampActivity.SLEEP) { site.director.camps.send(site.camp, body, CampActivity.SLEEP); }
					return body.getCampActivity() == CampActivity.SLEEP;
				},
				tick -> {
					if (tick < 10) { return false; }
					bed[0] = find(site, state -> state.getBlock() instanceof CotBlock && state.get(BedBlock.PART) == BedPart.HEAD && state.get(BedBlock.OCCUPIED)).stream()
							.min(java.util.Comparator.comparingDouble(pos -> body.squaredDistanceTo(Vec3d.ofCenter(pos)))).orElse(null);
					context.assertTrue(bed[0] != null && body.squaredDistanceTo(Vec3d.ofCenter(bed[0])) < 2.0D, "in a bed that is marked as taken: " + bed[0]);
					context.assertTrue(CotBlock.occupied(site.world, bed[0]) && !body.isSleeping(), "taken, and not asleep as the game means it");
					context.assertTrue(watcher.player().trySleep(bed[0]).left().isPresent() || !watcher.player().isSleeping(), "no player gets in beside them");
					site.director.camps.send(site.camp, other, CampActivity.SLEEP);
					return true;
				},
				tick -> {
					context.assertTrue(site.bodies.stream().filter(one -> one.getCampActivity() == CampActivity.SLEEP).map(Crossed::getBlockPos).distinct().count()
							== site.bodies.stream().filter(one -> one.getCampActivity() == CampActivity.SLEEP).count(), "never two in one bed");
					if (tick < 200) { return false; }
					// The bed goes, and so does the sleep.
					site.world.breakBlock(bed[0], true);
					return true;
				},
				tick -> {
					if (tick < 20) { return false; }
					context.assertTrue(body.getCampActivity() != CampActivity.SLEEP || !body.getBlockPos().isWithinDistance(bed[0], 1.5D), "nobody sleeps on in the air");
					context.assertTrue(find(site, state -> state.getBlock() instanceof CotBlock && state.get(BedBlock.OCCUPIED)).stream().allMatch(pos -> CotBlock.occupied(site.world, pos)), "no bed is taken by nobody");
					watcher.leave();
					return true;
				});
	}

	/** One stroke more, never more than there is room for, and the fire has people sitting and standing around it. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_board", tickLimit = 2400, required = true)
	public void theyKeepCountAndSitByTheFire(TestContext context) {
		Site site = stand(context, "raider_camp", 12, Direction.SOUTH, 4);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		BlockPos board = find(site, state -> state.isOf(StructureBlocks.TALLY_BOARD)).get(0);
		int before = site.world.getBlockState(board).get(TallyBoardBlock.MARKS);
		Crossed writer = site.bodies.get(0);
		Crossed sitter = site.bodies.get(1);
		Crossed stander = site.bodies.get(2);
		when(context, site, 900L,
				tick -> tick % 40 == 0 && site.director.camps.send(site.camp, writer, CampActivity.MARK),
				tick -> site.world.getBlockState(board).get(TallyBoardBlock.MARKS) == before + 1,
				tick -> {
					for (int i = 0; i < 12; i++) { TallyBoardBlock.mark(site.world, board); }
					context.assertEquals(site.world.getBlockState(board).get(TallyBoardBlock.MARKS), TallyBoardBlock.MOST, "strokes on a full board");
					context.assertTrue(!site.director.camps.send(site.camp, writer, CampActivity.MARK), "and nobody goes there any more");
					return true;
				},
				tick -> tick % 40 == 0 && site.director.camps.send(site.camp, sitter, CampActivity.SIT) && site.director.camps.send(site.camp, stander, CampActivity.WARM),
				tick -> sitter.getCampActivity() == CampActivity.SIT && stander.getCampActivity() == CampActivity.WARM,
				tick -> {
					if (tick < 20) { return false; }
					Vec3d fire = Vec3d.ofBottomCenter(at(site, site.camp.blueprint().fire()));
					for (Crossed one : List.of(sitter, stander)) {
						Vec3d to = fire.subtract(one.getPos()).normalize();
						Vec3d looks = Vec3d.fromPolar(0.0F, one.getBodyYaw());
						context.assertTrue(one.squaredDistanceTo(fire) < 16.0D && to.x * looks.x + to.z * looks.z > 0.4D, one.getCampActivity() + " looks at the fire: " + to + " " + looks);
					}
					watcher.leave();
					return true;
				});
	}

	/** Whatever they are in the middle of, a survivor among them ends it for everybody and leaves nothing behind. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_interrupt", tickLimit = 4000, required = true)
	public void aFightEndsWhateverTheyWereDoing(TestContext context) {
		Site site = stand(context, "raider_camp", 2, Direction.EAST, 6);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		List<CampActivity> wanted = List.of(CampActivity.SLEEP, CampActivity.SIT, CampActivity.WARM, CampActivity.MARK, CampActivity.WATCH, CampActivity.LOOKOUT);
		EnumSet<CampActivity> interrupted = EnumSet.noneOf(CampActivity.class);
		Guest[] enemy = {null};
		when(context, site, 3000L,
				tick -> {
					int at = 0;
					for (int i = 0; i < wanted.size(); i++) {
						Crossed body = site.bodies.get(i);
						if (body.getCampActivity() == wanted.get(i)) { at++; }
						// A stroke is soon made and the board soon full, so that one goes when the others are where they should be.
						else if (tick % 20 == 0 && !body.getCampRole().aloft() && !body.getCampRole().rising() && !site.director.camps.describe(body).startsWith(wanted.get(i).name()) && (wanted.get(i) != CampActivity.MARK || site.bodies.stream().filter(one -> one.getCampActivity() != CampActivity.NONE && one.getCampActivity() == wanted.get(site.bodies.indexOf(one))).count() >= wanted.size() - 1)) { site.director.camps.send(site.camp, body, wanted.get(i)); }
					}
					if (at < wanted.size()) { return false; }
					enemy[0] = Guest.join(site.world, Vec3d.of(site.middle).add(CampLayout.turn(0.5D, 0.0D, 3.5D, site.gate)), GameMode.SURVIVAL);
					enemy[0].player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 4));
					for (Crossed body : site.bodies) {
						interrupted.add(body.getCampActivity());
						body.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_AXE));
						body.setTarget(enemy[0].player());
					}
					return true;
				},
				tick -> {
					boolean over = true;
					for (Crossed body : site.bodies) { over &= body.getCampActivity() == CampActivity.NONE && body.getCampRole().place() == null && !body.getCampRole().aloft() && body.squaredDistanceTo(enemy[0].player()) < 16.0D; }
					context.assertTrue(over || tick < 400, "somebody goes on in a fight: " + site.bodies.stream().map(body -> body.getCampActivity() + " at " + body.getPos().subtract(Vec3d.of(site.middle))).toList());
					if (!over) { return false; }
					context.assertTrue(find(site, state -> state.getBlock() instanceof CotBlock && state.get(BedBlock.OCCUPIED)).isEmpty(), "a bed is still taken");
					context.assertEquals(interrupted.size(), wanted.size(), "kinds of things they were doing");
					enemy[0].leave();
					watcher.leave();
					return true;
				});
	}

	/** The chunk goes and comes back while one is asleep and one is on the ladder: the bed is still taken, and nobody is left hanging. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_reload", tickLimit = 2400, required = true)
	public void whoeverIsSavedInTheMiddleOfItComesBackInTheMiddleOfIt(TestContext context) {
		Site site = stand(context, "raider_camp", 2, Direction.WEST, 2);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		Crossed[] back = new Crossed[2];
		when(context, site, 1200L,
				tick -> {
					Crossed sleeper = site.bodies.get(0);
					Crossed climber = site.bodies.get(1);
					if (sleeper.getCampActivity() != CampActivity.SLEEP) {
						if (tick % 200 == 1) { site.director.camps.send(site.camp, sleeper, CampActivity.SLEEP); }
						return false;
					}
					if (!climber.getCampRole().climbing() || climber.getY() < site.middle.getY() + 2.0D) {
						// Up there already, while the other was still looking for a bed: down, and once more.
						if (climber.getCampRole().aloft()) {
							if (!climber.getCampRole().climbing()) { climber.getCampRole().finish(); }
						} else if (tick % 20 == 0 && !climber.getCampRole().rising() && !site.director.camps.describe(climber).startsWith("LOOKOUT")) {
							site.director.camps.send(site.camp, climber, CampActivity.LOOKOUT);
						}
						return false;
					}
					back[0] = reload(site.world, sleeper);
					back[1] = reload(site.world, climber);
					context.assertTrue(back[0].getCampActivity() == CampActivity.SLEEP, "still asleep: " + back[0].getCampActivity());
					context.assertTrue(back[1].getCampRole().aloft(), "still on the ladder");
					context.assertEquals(find(site, state -> state.getBlock() instanceof CotBlock && state.get(BedBlock.OCCUPIED)).size(), 2, "halves of beds taken");
					return true;
				},
				tick -> {
					if (back[1].getCampRole().aloft()) { return false; }
					context.assertTrue(back[1].getY() < site.middle.getY() + 0.6D, "down on the ground: " + back[1].getY());
					back[0].discard();
					context.assertTrue(find(site, state -> state.getBlock() instanceof CotBlock && state.get(BedBlock.OCCUPIED)).isEmpty(), "nobody has the bed any more");
					watcher.leave();
					return true;
				});
	}

	/** Saved on the platform, on the way back to the ladder: they still find the way down. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_reload_top", tickLimit = 2400, required = true)
	public void whoeverIsSavedOnThePlatformStillComesDown(TestContext context) {
		Site site = stand(context, "raider_camp", 2, Direction.WEST, 1);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		Crossed[] body = {site.bodies.get(0)};
		when(context, site, 1200L,
				tick -> {
					if (tick % 200 == 0 && !body[0].getCampRole().aloft()) { site.director.camps.send(site.camp, body[0], CampActivity.LOOKOUT); }
					return body[0].getCampActivity() == CampActivity.LOOKOUT;
				},
				tick -> {
					if (tick == 1) { body[0].getCampRole().finish(); }
					if (tick < 3) { return false; }
					context.assertTrue(body[0].getCampRole().climbing() && body[0].getY() > site.middle.getY() + 4.9D, "on the way back over the platform");
					body[0] = reload(site.world, body[0]);
					return true;
				},
				tick -> {
					if (body[0].getCampRole().aloft() && tick < 600) { return false; }
					context.assertTrue(body[0].getY() < site.middle.getY() + 0.6D, "left behind up there: " + body[0].getY());
					watcher.leave();
					return true;
				});
	}

	private static Crossed reload(ServerWorld world, Crossed body) {
		net.minecraft.nbt.NbtCompound saved = new net.minecraft.nbt.NbtCompound();
		body.saveSelfNbt(saved);
		body.remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
		Crossed again = (Crossed) net.minecraft.entity.EntityType.getEntityFromNbt(saved, world).orElseThrow();
		world.spawnEntity(again);
		return again;
	}

	/** One phase after the other, all of them, before a working day is over. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_phases", tickLimit = 12100, required = true)
	public void theyBuildInPhasesAndFinishEachOfThem(TestContext context) { build(context, false, false); }

	/** Eight times in vain, and still the tower comes before the fence: nobody leaves a phase half done. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_stubborn", tickLimit = 13000, required = true)
	public void whatWentWrongManyTimesIsStillFinishedFirst(TestContext context) { build(context, true, false); }

	/** The beam over the fire is late, and the pot that hangs on it waits for it instead of being forgotten. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "structure_late_beam", tickLimit = 13000, required = true)
	public void whatHangsOnSomethingWaitsForIt(TestContext context) { build(context, false, true); }

	/** What the books say is there and the world does not have. */
	private static List<String> missing(Site site, Part part) {
		List<String> missing = new ArrayList<>();
		for (CampPlan.Step step : site.camp.blueprint().steps(part)) {
			for (com.branrod.crossednomad.structure.BuildPiece piece : step.pieces()) {
				for (com.branrod.crossednomad.structure.BuildPiece.Cell cell : piece.cells(site.camp.facing)) {
					if (!site.world.getBlockState(site.middle.add(CampLayout.turn(cell.at(), site.camp.facing))).isOf(cell.state().getBlock())) { missing.add(part + " has no " + cell.state().getBlock() + " at " + cell.at().toShortString()); }
				}
			}
		}
		return missing;
	}

	private static void build(TestContext context, boolean unlucky, boolean late) {
		Site site = new Site(context, 0);
		site.inhabit(8, false);
		site.config.camps.expansionChancePerDay = 0.0D;
		site.camp.plan = new CampPlan("raider_camp", 21, CampPlan.Shape.OPEN, EnumSet.of(Part.SHELTER, Part.STORES, Part.FENCE, Part.BOARD, Part.TOWER));
		site.director.engine().economy().receive(site.crew, 60.0D, 40.0D, Flow.BROUGHT);
		site.director.camps.found(site.camp, site.crew, new CampSite.Place(site.middle, Direction.SOUTH), CampPlan.Shape.OPEN);
		if (unlucky) {
			Map<Integer, Integer> failed = new java.util.HashMap<>();
			site.camp.plan.steps().stream().filter(step -> step.part() == Part.SHELTER || step.part() == Part.TOWER).forEach(step -> failed.put(step.id(), 50));
			site.director.camps.failures.put(site.camp.owner, failed);
		}
		if (late) {
			Map<Integer, Long> later = new java.util.HashMap<>();
			site.camp.plan.steps().stream().filter(step -> step.part() == Part.HEARTH && step.pieces().stream().noneMatch(piece -> piece.attached()))
					.forEach(step -> later.put(step.id(), site.world.getTime() + 2600L));
			site.director.camps.later.put(site.camp.owner, later);
		}
		Guest watcher = watcher(site);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(500L);
		Map<Part, Long> done = new java.util.LinkedHashMap<>();
		List<String> faults = new ArrayList<>();
		List<Part> order = site.camp.plan.steps().stream().map(CampPlan.Step::part).distinct().toList();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick % 3000 == 2999) { site.hold(); }
			if (tick % 20 != 0) { return; }
			boolean before = true;
			for (Part part : order) {
				if (!before && site.camp.started(part) && faults.size() < 3) { faults.add(part + " was begun at " + tick + " before what comes first was done"); }
				boolean stands = site.camp.has(part);
				if (stands && done.putIfAbsent(part, tick) == null) { faults.addAll(missing(site, part)); }
				before &= stands;
			}
			if (done.size() < order.size() && tick < 12000) { return; }
			CrossedNomad.LOGGER.info("[Structure] phases {} of {}, supplies {}, labour {}, faults {}", done, order, site.camp.supplies, site.camp.labour, faults);
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(faults.isEmpty(), "" + faults);
			context.assertTrue(done.size() == order.size(), "everything stands by the evening: " + done);
			context.complete();
		});
	}
}
