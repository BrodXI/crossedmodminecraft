package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.NamedCrewNames;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.HeadStakeBlock;
import com.branrod.crossednomad.marking.MarkDesign;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.mojang.authlib.GameProfile;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PaneBlock;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;

/** Chooses what one visit leaves behind and where: outside walls first, then trees and rock, then the ground. */
public final class MarkingPlan {
	/** Stages of a visit. The first is a single sign, the last an open threat. */
	static final int LAST_VISIT = 3;
	/** They came for the survivor and found an empty house. */
	static final int RAIDED = 4;
	/** Signs of being watched run from 1, a trace out by the trees, to this. */
	static final int CLOSEST_WATCH = 4;
	private static final int REACH = 12;
	private static final int DEPTH = 5;
	private static final int HEIGHT = 7;

	/** One mark, or a stake when {@code design} is null, and the outdoor place somebody has to stand to make it. */
	record Spot(MarkDesign design, String finish, BlockPos corner, Direction face, Direction up, BlockPos stand, UUID head) {
		boolean make(ServerWorld world) {
			if (this.design != null) {
				if (!BaseMarkings.hasRoom(world, this.corner, this.face, this.up, this.design)
						|| !BaseMarkings.paint(world, this.corner, this.face, this.up, this.design, this.finish)) { return false; }
				boolean scratch = this.design.finishes().contains("wood");
				world.playSound(null, this.corner, scratch ? SoundEvents.ITEM_AXE_STRIP : SoundEvents.BLOCK_SLIME_BLOCK_PLACE,
						SoundCategory.HOSTILE, 0.7F, scratch ? 0.7F : 0.8F);
				return true;
			}
			ProfileComponent owner = profile(world, this.head);
			return owner != null && HeadStakeBlock.plant(world, this.corner, this.face, HeadStakeBlock.Style.FRESH, owner);
		}
	}

	private enum Surface { BUILT, GLASS, TREE, ROCK }

	/** @param carved the finish a scratch takes here
	 * @param entrance beside a window or a door */
	private record Wall(BlockPos pos, Direction face, BlockPos stand, Surface surface, String carved, boolean entrance) {
	}

	private MarkingPlan() {
	}

	/** True once every chunk a visit there could touch is loaded. */
	static boolean loaded(ServerWorld world, int x, int z) {
		for (int cx = x - REACH - 4 >> 4; cx <= x + REACH + 4 >> 4; cx++) {
			for (int cz = z - REACH - 4 >> 4; cz <= z + REACH + 4 >> 4; cz++) {
				if (!world.isChunkLoaded(cx, cz)) { return false; }
			}
		}
		return true;
	}

	static List<Spot> choose(ServerWorld world, PendingMarks visit, boolean old, CrossedNomadConfig.Warnings settings) {
		Random random = world.getRandom();
		BlockPos centre = new BlockPos(visit.x(), visit.y(), visit.z());
		List<Wall> walls = walls(world, centre, random);
		if (visit.watching()) { return watch(world, visit, centre, walls, old ? "weathered" : "dried", random); }
		String finish = old ? "dried" : "fresh";
		List<Spot> spots = new ArrayList<>();
		MarkDesign signature = signature(visit);
		MarkDesign hand = visit.brute() ? MarkDesign.HANDPRINT_BRUTE : MarkDesign.HANDPRINT_PRESS;
		switch (visit.stage()) {
			case LAST_VISIT -> {
				add(world, spots, walls, finish, MarkDesign.CROSS_CIRCLED_FRENZIED, MarkDesign.CROSS_DOUBLE_BARRED, MarkDesign.CROSS_SINGLE_QUICK);
				add(world, spots, walls, finish, visit.brute() ? hand : pick(random, hand, MarkDesign.HANDPRINT_SLIDE_DOWN), hand);
				if (signature != null) { add(world, spots, walls, finish, signature); }
				if (random.nextDouble() < (visit.named() ? settings.namedStakeChance : settings.hunterStakeChance)
						&& world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
					stake(world, spots, walls, visit.subject());
				}
			}
			case RAIDED -> {
				add(world, spots, walls, finish, MarkDesign.CROSS_SINGLE_HEAVY, MarkDesign.CROSS_SINGLE_QUICK);
				add(world, spots, walls, finish, MarkDesign.HANDPRINT_SLIDE_DOWN, hand);
				boots(world, spots, centre, finish, random);
			}
			case 2 -> {
				add(world, spots, walls, finish, pick(random, MarkDesign.CROSS_DOUBLE_BARRED, MarkDesign.CROSS_SINGLE_HEAVY,
						MarkDesign.CROSS_DOUBLE_LARGE_SMALL), MarkDesign.CROSS_DOUBLE_BARRED);
				if (!scratch(world, spots, walls)) { boots(world, spots, centre, finish, random); }
			}
			default -> {
				// A cross in fresh blood is what tells a warning from somebody merely watching.
				add(world, spots, walls, finish, MarkDesign.CROSS_SINGLE_QUICK);
				if (random.nextInt(3) != 0 || !face(world, spots, walls, finish)) {
					add(world, spots, walls, finish, visit.brute() ? hand : pick(random, hand, MarkDesign.HANDPRINT_SLIDE_DOWN), hand);
				}
				if (random.nextInt(3) == 0) { boots(world, spots, centre, finish, random); }
			}
		}
		// Bare land, or a home that is all underground: at least their tracks are there.
		if (spots.isEmpty()) { boots(world, spots, centre, finish, random); }
		return spots;
	}

	private static MarkDesign signature(PendingMarks visit) {
		return visit.named() && visit.crew() != null ? MarkDesign.signature(NamedCrewNames.family(visit.crew())) : null;
	}

	/**
	 * Old blood and carvings, never a painted cross. First a single trace away from the house, then something beside a
	 * window or the door, then proof of how long and how closely they have looked. One crew always starts the same way.
	 */
	private static List<Spot> watch(ServerWorld world, PendingMarks visit, BlockPos centre, List<Wall> walls, String finish, Random random) {
		List<Spot> spots = new ArrayList<>();
		List<Wall> close = new ArrayList<>(walls);
		close.sort(Comparator.comparing(wall -> !wall.entrance()));
		MarkDesign signature = signature(visit);
		MarkDesign hand = visit.brute() ? MarkDesign.HANDPRINT_BRUTE : MarkDesign.HANDPRINT_PRESS;
		int habit = visit.crew() == null ? random.nextInt(3) : Math.floorMod(visit.crew().hashCode(), 3);
		switch (visit.stage()) {
			case 1 -> {
				List<Wall> outlying = new ArrayList<>(walls);
				outlying.removeIf(wall -> wall.surface() != Surface.TREE && wall.surface() != Surface.ROCK);
				if (habit == 0) { boots(world, spots, centre, finish, random); }
				if (habit == 1) { scratch(world, spots, outlying); }
				if (spots.isEmpty()) { add(world, spots, outlying, finish, hand); }
				if (spots.isEmpty()) { boots(world, spots, centre, finish, random); }
				if (spots.isEmpty()) { add(world, spots, close, finish, hand); }
			}
			case 2 -> {
				if (signature != null) { add(world, spots, close, finish, signature); }
				if (spots.isEmpty() && !face(world, spots, close, finish)) { add(world, spots, close, finish, MarkDesign.HANDPRINT_SLIDE_DOWN, hand); }
			}
			case 3 -> {
				carve(world, spots, close, MarkDesign.NIGHT_TALLY);
				if (!face(world, spots, close, finish)) { add(world, spots, close, finish, hand); }
			}
			default -> {
				add(world, spots, close, finish, pick(random, MarkDesign.FLOOR_PLAN, MarkDesign.HEADCOUNT), MarkDesign.HEADCOUNT);
				if (signature != null) { add(world, spots, close, finish, signature); } else { carve(world, spots, close, MarkDesign.NIGHT_TALLY); }
			}
		}
		if (spots.isEmpty()) { boots(world, spots, centre, finish, random); }
		return spots;
	}

	/** Debug: makes every mark of a visit at once. Returns how many. */
	public static int paintVisit(ServerWorld world, BlockPos centre, int stage, UUID subject, CrossedNomadConfig.Warnings settings) {
		return paint(world, new PendingMarks(centre.getX(), centre.getY(), centre.getZ(), stage, true, false, subject, 0L), settings);
	}

	/** Debug: the same for somebody who only watches, signed by this crew. */
	public static int paintWatch(ServerWorld world, BlockPos centre, int level, UUID crew, CrossedNomadConfig.Warnings settings) {
		return paint(world, new PendingMarks(centre.getX(), centre.getY(), centre.getZ(), level, true, false, null, 0L, true, crew), settings);
	}

	private static int paint(ServerWorld world, PendingMarks visit, CrossedNomadConfig.Warnings settings) {
		int made = 0;
		for (Spot spot : choose(world, visit, false, settings)) {
			if (spot.make(world)) { made++; }
		}
		return made;
	}

	private static MarkDesign pick(Random random, MarkDesign... designs) { return designs[random.nextInt(designs.length)]; }

	private static boolean taken(List<Spot> spots, BlockPos pos) {
		return spots.stream().anyMatch(spot -> spot.corner().getSquaredDistance(pos) < 9.0D);
	}

	/** The first of these designs that fits anywhere, on the best surface that has room for it. */
	private static void add(ServerWorld world, List<Spot> spots, List<Wall> walls, String finish, MarkDesign... designs) {
		for (MarkDesign design : designs) {
			for (Surface surface : new Surface[] {Surface.BUILT, Surface.TREE, Surface.ROCK}) {
				for (Wall wall : walls) {
					// Tall designs start at knee height, small ones at eye height.
					int above = wall.pos().getY() - wall.stand().getY();
					if (wall.surface() == surface && above == (design.height() > 1 ? 0 : 1) && !taken(spots, wall.pos())
							&& BaseMarkings.hasRoom(world, wall.pos(), wall.face(), Direction.UP, design)) {
						spots.add(new Spot(design, finish, wall.pos(), wall.face(), Direction.UP, wall.stand(), null));
						return;
					}
				}
			}
		}
	}

	private static boolean face(ServerWorld world, List<Spot> spots, List<Wall> walls, String finish) {
		for (Wall wall : walls) {
			if (wall.surface() == Surface.GLASS && wall.pos().getY() == wall.stand().getY() + 1
					&& BaseMarkings.hasRoom(world, wall.pos(), wall.face(), Direction.UP, MarkDesign.FACE_PRESS)) {
				return spots.add(new Spot(MarkDesign.FACE_PRESS, finish, wall.pos(), wall.face(), Direction.UP, wall.stand(), null));
			}
		}
		return false;
	}

	private static void carve(ServerWorld world, List<Spot> spots, List<Wall> walls, MarkDesign design) {
		for (Wall wall : walls) {
			if (wall.surface() != Surface.GLASS && wall.pos().getY() == wall.stand().getY() + 1 && !taken(spots, wall.pos())
					&& BaseMarkings.hasRoom(world, wall.pos(), wall.face(), Direction.UP, design)) {
				spots.add(new Spot(design, wall.carved(), wall.pos(), wall.face(), Direction.UP, wall.stand(), null));
				return;
			}
		}
	}

	private static boolean scratch(ServerWorld world, List<Spot> spots, List<Wall> walls) {
		for (Wall wall : walls) {
			if ((wall.surface() == Surface.TREE || wall.surface() == Surface.ROCK) && wall.pos().getY() == wall.stand().getY() + 1
					&& !taken(spots, wall.pos()) && BaseMarkings.hasRoom(world, wall.pos(), wall.face(), Direction.UP, MarkDesign.SCRATCH_RAKE)) {
				return spots.add(new Spot(MarkDesign.SCRATCH_RAKE, wall.surface() == Surface.TREE ? "wood" : "stone", wall.pos(),
						wall.face(), Direction.UP, wall.stand(), null));
			}
		}
		return false;
	}

	/** Tracks leading up to the house. */
	private static void boots(ServerWorld world, List<Spot> spots, BlockPos centre, String finish, Random random) {
		for (int attempt = 0; attempt < 40; attempt++) {
			int x = centre.getX() + random.nextBetween(-REACH, REACH);
			int z = centre.getZ() + random.nextBetween(-REACH, REACH);
			BlockPos feet = outdoorGround(world, x, centre.getY(), z);
			if (feet == null || taken(spots, feet)) { continue; }
			int dx = centre.getX() - x;
			int dz = centre.getZ() - z;
			Direction toward = Direction.getFacing(dx, 0.0D, dz);
			if (toward.getAxis().isVertical()) { continue; }
			if (BaseMarkings.hasRoom(world, feet.down(), Direction.UP, toward, MarkDesign.BOOT_PRINTS)) {
				spots.add(new Spot(MarkDesign.BOOT_PRINTS, finish, feet.down(), Direction.UP, toward, feet, null));
				return;
			}
		}
	}

	private static void stake(ServerWorld world, List<Spot> spots, List<Wall> walls, UUID head) {
		if (profile(world, head) == null) { return; }
		for (Wall wall : walls) {
			if (wall.surface() != Surface.BUILT) { continue; }
			BlockPos column = wall.stand().offset(wall.face(), 3);
			BlockPos feet = outdoorGround(world, column.getX(), wall.stand().getY(), column.getZ());
			BlockPos stand = feet == null ? null : outdoorGround(world, feet.getX() + wall.face().getOffsetX(), feet.getY(),
					feet.getZ() + wall.face().getOffsetZ());
			if (stand != null && HeadStakeBlock.hasRoom(world, feet)) {
				// It looks at the house.
				spots.add(new Spot(null, null, feet, wall.face().getOpposite(), Direction.UP, stand, head));
				return;
			}
		}
	}

	/** Only player heads go on stakes, and this one is the survivor's own. */
	private static ProfileComponent profile(ServerWorld world, UUID subject) {
		if (subject == null) { return null; }
		ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(subject);
		if (player != null) { return new ProfileComponent(player.getGameProfile()); }
		var cache = world.getServer().getUserCache();
		GameProfile known = cache == null ? null : cache.getByUuid(subject).orElse(null);
		return known == null ? null : new ProfileComponent(known);
	}

	private static BlockPos outdoorGround(ServerWorld world, int x, int y, int z) {
		for (int dy = 3; dy >= -DEPTH; dy--) {
			BlockPos feet = new BlockPos(x, y + dy, z);
			if (CrossedNavigationHelper.isValidGroundPos(world, feet)) { return open(world, feet) ? feet : null; }
		}
		return null;
	}

	/** Every outward face within arm's reach of somebody standing in the open, in random order. */
	private static List<Wall> walls(ServerWorld world, BlockPos centre, Random random) {
		List<Wall> walls = new ArrayList<>();
		for (BlockPos pos : BlockPos.iterate(centre.add(-REACH, -DEPTH, -REACH), centre.add(REACH, HEIGHT, REACH))) {
			BlockState state = world.getBlockState(pos);
			if (state.isAir() || state.isIn(BlockTags.LEAVES) || state.isIn(BlockTags.DIRT)) { continue; }
			for (Direction face : Direction.Type.HORIZONTAL) {
				if (!BaseMarkings.canHold(state, face)) { continue; }
				BlockPos front = pos.offset(face);
				if (!world.getBlockState(front).getCollisionShape(world, front).isEmpty()) { continue; }
				BlockPos stand = CrossedNavigationHelper.isValidGroundPos(world, front) ? front.toImmutable()
						: CrossedNavigationHelper.isValidGroundPos(world, front.down()) ? front.down().toImmutable() : null;
				if (stand == null || !outside(world, stand, face)) { continue; }
				walls.add(new Wall(pos.toImmutable(), face, stand, surface(state), state.isIn(BlockTags.AXE_MINEABLE) ? "wood" : "stone",
						besideEntrance(world, pos, face)));
			}
		}
		Collections.shuffle(walls, new java.util.Random(random.nextLong()));
		return walls;
	}

	private static boolean besideEntrance(ServerWorld world, BlockPos pos, Direction face) {
		Direction side = face.rotateYClockwise();
		for (int along = -2; along <= 2; along++) {
			BlockState state = world.getBlockState(pos.offset(side, along));
			if (state.isIn(BlockTags.DOORS) || state.isIn(BlockTags.IMPERMEABLE) || state.getBlock() instanceof PaneBlock) { return true; }
		}
		return false;
	}

	/** Under the open sky, or under eaves no deeper than two blocks. */
	private static boolean outside(ServerWorld world, BlockPos stand, Direction face) {
		for (int out = 0; out <= 2; out++) {
			BlockPos step = stand.offset(face, out);
			if (!world.getBlockState(step).getCollisionShape(world, step).isEmpty()) { return false; }
			if (open(world, step)) { return true; }
		}
		return false;
	}

	/** Nothing but leaves overhead. Sky light would say the same, but only after it has caught up with the last block change. */
	private static boolean open(ServerWorld world, BlockPos pos) {
		return world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) <= pos.getY();
	}

	private static Surface surface(BlockState state) {
		if (state.isIn(BlockTags.IMPERMEABLE)) { return Surface.GLASS; }
		if (state.isIn(BlockTags.LOGS)) { return Surface.TREE; }
		return state.isIn(BlockTags.BASE_STONE_OVERWORLD) || state.isIn(BlockTags.SAND) || state.isOf(Blocks.GRAVEL)
				|| state.isOf(Blocks.SANDSTONE) || state.isIn(BlockTags.TERRACOTTA) || state.isIn(BlockTags.SNOW)
				|| state.isIn(BlockTags.ICE) ? Surface.ROCK : Surface.BUILT;
	}
}
