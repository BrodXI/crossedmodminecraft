package com.branrod.crossednomad.marking;

import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.registry.ModBlocks;
import com.mojang.authlib.GameProfile;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.PistonBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.storage.StorageKey;

/** The user's rules for marked blocks and head stakes, run through the game's own break, place and use paths. */
public final class BaseMarkingGameTests implements FabricGameTest {
	private static final BlockPos CORNER = new BlockPos(4, 2, 4);
	private static final Direction FACE = Direction.NORTH;
	private static final GameProfile VICTIM = new GameProfile(
			UUID.fromString("6b1f5f0e-52c5-4a0c-9d53-0a4b6f3f7c11"), "Victim");

	/** Builds a wall two high and two wide and paints the frenzied ring over it. */
	private static List<BlockPos> ringWall(TestContext context, Block block) {
		List<BlockPos> wall = List.of(CORNER, CORNER.west(), CORNER.up(), CORNER.west().up());
		wall.forEach(pos -> context.setBlockState(pos, block));
		context.assertTrue(BaseMarkings.paint(context.getWorld(), context.getAbsolutePos(CORNER), FACE, Direction.UP,
				MarkDesign.CROSS_CIRCLED_FRENZIED, "fresh"), "the ring should fit the wall");
		return wall;
	}

	private static BlockMarks marks(TestContext context, BlockPos pos) {
		return BaseMarkings.get(context.getWorld(), context.getAbsolutePos(pos));
	}

	private static FakePlayer player(TestContext context, GameMode mode, Direction looking) {
		FakePlayer player = FakePlayer.get(context.getWorld(), new GameProfile(UUID.randomUUID(), "marking-tester"));
		Vec3d at = context.getAbsolute(new Vec3d(4.5D, 2.0D, 1.5D));
		player.refreshPositionAndAngles(at.x, at.y, at.z, looking.asRotation(), 0.0F);
		player.changeGameMode(mode);
		return player;
	}

	private static List<ItemStack> drops(TestContext context) {
		Box area = Box.enclosing(context.getAbsolutePos(BlockPos.ORIGIN), context.getAbsolutePos(new BlockPos(7, 7, 7)));
		return context.getWorld().getEntitiesByClass(ItemEntity.class, area, entity -> true).stream()
				.map(ItemEntity::getStack).toList();
	}

	private static int count(List<ItemStack> drops, Item item) {
		return drops.stream().filter(stack -> stack.isOf(item)).mapToInt(ItemStack::getCount).sum();
	}

	private static BlockHitResult hit(TestContext context, BlockPos pos, Direction side) {
		BlockPos absolute = context.getAbsolutePos(pos);
		return new BlockHitResult(Vec3d.ofCenter(absolute).offset(side, 0.5D), side, absolute, false);
	}

	private static ItemStack breakOne(TestContext context, BlockPos pos) {
		player(context, GameMode.SURVIVAL, Direction.SOUTH).interactionManager.tryBreakBlock(context.getAbsolutePos(pos));
		List<ItemStack> drops = drops(context);
		context.assertTrue(drops.size() == 1, "expected one drop, got " + drops);
		return drops.getFirst();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void breakingTakesOnlyThatPieceAndTheDropKeepsIt(TestContext context) {
		List<BlockPos> wall = ringWall(context, Blocks.OAK_PLANKS);
		MarkPiece piece = marks(context, CORNER.up()).faces().get(FACE);
		ItemStack drop = breakOne(context, CORNER.up());
		context.assertTrue(marks(context, CORNER.up()).isEmpty(), "the piece must leave the wall with its block");
		for (BlockPos other : wall) {
			context.assertTrue(other.equals(CORNER.up()) || !marks(context, other).isEmpty(), "other pieces must stay");
		}
		BlockMarks carried = drop.get(BaseMarkings.ITEM_MARKS);
		context.assertTrue(carried != null && carried.faces().containsValue(piece), "the drop must keep its piece: " + carried);
		context.setBlockState(CORNER.up(), Blocks.OAK_PLANKS);
		context.assertTrue(marks(context, CORNER.up()).isEmpty(), "a clean replacement must leave a gap");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void placingTurnsThePieceTowardsThePlayer(TestContext context) {
		ringWall(context, Blocks.OAK_PLANKS);
		MarkPiece piece = marks(context, CORNER).faces().get(FACE);
		ItemStack drop = breakOne(context, CORNER).copy();
		BlockPos floor = new BlockPos(2, 1, 2);
		context.setBlockState(floor, Blocks.STONE);
		FakePlayer placer = player(context, GameMode.SURVIVAL, Direction.EAST);
		placer.setStackInHand(Hand.MAIN_HAND, drop);
		placer.interactionManager.interactBlock(placer, context.getWorld(), drop, Hand.MAIN_HAND,
				hit(context, floor, Direction.UP));
		context.expectBlock(Blocks.OAK_PLANKS, floor.up());
		BlockMarks placed = marks(context, floor.up());
		context.assertTrue(placed.faces().size() == 1 && piece.equals(placed.faces().get(Direction.WEST)),
				"looking east, the piece belongs on the west side: " + placed);
		context.assertTrue(drop.isEmpty(), "placing must use up the item");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void markedBlocksStackOnlyWithTheSamePiece(TestContext context) {
		ringWall(context, Blocks.OAK_PLANKS);
		ItemStack marked = breakOne(context, CORNER);
		context.assertFalse(ItemStack.areItemsAndComponentsEqual(marked, new ItemStack(Items.OAK_PLANKS)),
				"marked and clean planks must not stack");
		BlockMarks north = BlockMarks.NONE.with(Direction.NORTH, MarkDesign.HANDPRINT_PRESS.piece("fresh", 0, 0, 0));
		BlockMarks east = BlockMarks.NONE.with(Direction.EAST, MarkDesign.HANDPRINT_PRESS.piece("fresh", 0, 0, 0));
		context.assertTrue(north.forItem().equals(east.forItem()), "the same piece from different walls must stack");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void blocksThatDropNothingLoseTheirPiece(TestContext context) {
		ringWall(context, Blocks.GLASS);
		player(context, GameMode.SURVIVAL, Direction.SOUTH).interactionManager.tryBreakBlock(context.getAbsolutePos(CORNER));
		context.assertTrue(drops(context).isEmpty(), "glass drops nothing");
		context.assertTrue(marks(context, CORNER).isEmpty(), "the piece must be gone");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void waterBucketWashesOneBlockAndStaysFull(TestContext context) {
		ringWall(context, Blocks.OAK_PLANKS);
		FakePlayer player = player(context, GameMode.SURVIVAL, Direction.SOUTH);
		ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
		player.setStackInHand(Hand.MAIN_HAND, bucket);
		boolean used = player.interactionManager.interactBlock(player, context.getWorld(), bucket, Hand.MAIN_HAND,
				hit(context, CORNER, FACE)).isAccepted();
		context.assertTrue(used, "washing must consume the click, or the game would also pour the water");
		context.assertTrue(marks(context, CORNER).isEmpty(), "the block must be clean");
		context.assertFalse(marks(context, CORNER.up()).isEmpty(), "the block above must stay marked");
		context.assertTrue(player.getMainHandStack().isOf(Items.WATER_BUCKET), "the bucket stays full");
		boolean again = player.interactionManager.interactBlock(player, context.getWorld(), bucket, Hand.MAIN_HAND,
				hit(context, CORNER, FACE)).isAccepted();
		context.assertFalse(again, "a clean block must leave the bucket to pour as usual");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void explosionDropsKeepTheirPiece(TestContext context) {
		context.setBlockState(CORNER, Blocks.WHITE_WOOL);
		context.assertTrue(BaseMarkings.paint(context.getWorld(), context.getAbsolutePos(CORNER), FACE, Direction.UP,
				MarkDesign.HANDPRINT_PRESS, "fresh"), "the handprint should fit");
		Vec3d blast = Vec3d.ofCenter(context.getAbsolutePos(CORNER)).add(0.0D, 0.0D, -0.8D);
		// Power 1 never destroys a drop by explosion decay.
		context.getWorld().createExplosion(null, blast.x, blast.y, blast.z, 1.0F, World.ExplosionSourceType.BLOCK);
		context.expectBlock(Blocks.AIR, CORNER);
		context.assertTrue(marks(context, CORNER).isEmpty(), "no mark may hang in the air");
		List<ItemStack> drops = drops(context);
		context.assertTrue(drops.size() == 1 && drops.getFirst().contains(BaseMarkings.ITEM_MARKS),
				"the blown off block keeps its piece: " + drops);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void crossedBreakingDestroysThePiece(TestContext context) {
		ringWall(context, Blocks.OAK_PLANKS);
		// The same call CrossedTerrainActionExecutor makes: no drops.
		context.getWorld().breakBlock(context.getAbsolutePos(CORNER), false, null, 512);
		context.assertTrue(marks(context, CORNER).isEmpty() && drops(context).isEmpty(), "block and piece are both gone");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void turningIntoAnotherBlockRemovesTheMark(TestContext context) {
		ringWall(context, Blocks.OAK_LOG);
		context.setBlockState(CORNER, Blocks.STRIPPED_OAK_LOG);
		context.assertTrue(marks(context, CORNER).isEmpty(), "stripping the log takes the mark off");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 60)
	public void pistonsCarryTheMarkOutAndBack(TestContext context) {
		BlockPos piston = new BlockPos(1, 2, 4);
		BlockPos start = piston.east();
		context.setBlockState(piston, Blocks.STICKY_PISTON.getDefaultState().with(PistonBlock.FACING, Direction.EAST));
		context.setBlockState(start, Blocks.OAK_PLANKS);
		context.setBlockState(start.east(), Blocks.STONE);
		context.assertTrue(BaseMarkings.paint(context.getWorld(), context.getAbsolutePos(start), FACE, Direction.UP,
				MarkDesign.HANDPRINT_PRESS, "fresh"), "paint planks");
		context.assertTrue(BaseMarkings.paint(context.getWorld(), context.getAbsolutePos(start.east()), FACE, Direction.UP,
				MarkDesign.HANDPRINT_BRUTE, "fresh"), "paint stone");
		BlockMarks planks = marks(context, start);
		BlockMarks stone = marks(context, start.east());
		context.setBlockState(piston.down(), Blocks.REDSTONE_BLOCK);
		context.runAtTick(12, () -> {
			context.expectBlock(Blocks.OAK_PLANKS, start.east());
			context.assertTrue(marks(context, start).isEmpty(), "nothing stays behind");
			context.assertTrue(marks(context, start.east()).equals(planks), "the planks keep their own mark");
			context.assertTrue(marks(context, start.east(2)).equals(stone), "the stone keeps its own mark");
			context.setBlockState(piston.down(), Blocks.AIR);
		});
		context.runAtTick(26, () -> {
			context.expectBlock(Blocks.OAK_PLANKS, start);
			context.assertTrue(marks(context, start).equals(planks), "pulled back with its mark");
			context.assertTrue(marks(context, start.east()).isEmpty(), "nothing stays behind");
			context.assertTrue(marks(context, start.east(2)).equals(stone), "the stone was not pulled");
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void aDesignThatDoesNotFitPaintsNothing(TestContext context) {
		context.setBlockState(CORNER, Blocks.OAK_PLANKS);
		context.setBlockState(CORNER.up(), Blocks.OAK_STAIRS);
		context.assertFalse(BaseMarkings.paint(context.getWorld(), context.getAbsolutePos(CORNER), FACE, Direction.UP,
				MarkDesign.HANDPRINT_SLIDE_DOWN, "fresh"), "stairs cannot hold a piece");
		context.assertTrue(marks(context, CORNER).isEmpty(), "no half painted design");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void marksSurviveSavingTheChunk(TestContext context) {
		ringWall(context, Blocks.OAK_PLANKS);
		ServerWorld world = context.getWorld();
		BlockPos pos = context.getAbsolutePos(CORNER);
		NbtCompound saved = ChunkSerializer.serialize(world, world.getWorldChunk(pos));
		Chunk loaded = ChunkSerializer.deserialize(world, world.getPointOfInterestStorage(),
				new StorageKey("marking_test", world.getRegistryKey(), "chunk"), new ChunkPos(pos), saved);
		ChunkMarks marks = loaded.getAttached(BaseMarkings.CHUNK_MARKS);
		context.assertTrue(marks != null && marks.get(pos).equals(marks(context, CORNER)),
				"a reloaded chunk must hold the same marks: " + marks);
		context.complete();
	}

	private static final BlockPos STAKE = new BlockPos(4, 2, 4);

	private static void plant(TestContext context) {
		context.setBlockState(STAKE.down(), Blocks.STONE);
		context.assertTrue(HeadStakeBlock.plant(context.getWorld(), context.getAbsolutePos(STAKE), Direction.NORTH,
				HeadStakeBlock.Style.FRESH, new ProfileComponent(VICTIM)), "the stake should stand");
		context.expectBlock(ModBlocks.HEAD_STAKE, STAKE);
		context.expectBlock(ModBlocks.HEAD_STAKE, STAKE.up());
	}

	private static void assertStakeGone(TestContext context, int sets) {
		context.expectBlock(Blocks.AIR, STAKE);
		context.expectBlock(Blocks.AIR, STAKE.up());
		List<ItemStack> drops = drops(context);
		boolean exact = count(drops, Items.PLAYER_HEAD) == sets && count(drops, Items.STICK) == 2 * sets
				&& count(drops, Items.STRING) == sets && count(drops, Items.COBBLESTONE) == sets
				&& drops.stream().mapToInt(ItemStack::getCount).sum() == 5 * sets;
		context.assertTrue(exact, "expected " + sets + " full set(s), got " + drops);
		drops.stream().filter(stack -> stack.isOf(Items.PLAYER_HEAD)).forEach(head -> {
			ProfileComponent owner = head.get(DataComponentTypes.PROFILE);
			context.assertTrue(owner != null && owner.gameProfile().getId().equals(VICTIM.getId()),
					"the head must be the one that was on the stake: " + owner);
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void breakingTheStakeDropsHeadAndMaterials(TestContext context) {
		plant(context);
		player(context, GameMode.SURVIVAL, Direction.SOUTH).interactionManager.tryBreakBlock(context.getAbsolutePos(STAKE));
		assertStakeGone(context, 1);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void breakingTheHeadHalfDropsOneSet(TestContext context) {
		plant(context);
		player(context, GameMode.SURVIVAL, Direction.SOUTH).interactionManager.tryBreakBlock(context.getAbsolutePos(STAKE.up()));
		assertStakeGone(context, 1);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void creativeBreakingDropsNothing(TestContext context) {
		plant(context);
		player(context, GameMode.CREATIVE, Direction.SOUTH).interactionManager.tryBreakBlock(context.getAbsolutePos(STAKE.up()));
		assertStakeGone(context, 0);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void aStakeFallsWithItsGround(TestContext context) {
		plant(context);
		context.setBlockState(STAKE.down(), Blocks.AIR);
		assertStakeGone(context, 1);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void anExplodedStakeDropsOneSet(TestContext context) {
		plant(context);
		Vec3d blast = Vec3d.ofCenter(context.getAbsolutePos(STAKE)).add(0.0D, 0.5D, -1.0D);
		context.getWorld().createExplosion(null, blast.x, blast.y, blast.z, 1.5F, World.ExplosionSourceType.TNT);
		assertStakeGone(context, 1);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 40)
	public void aPistonKnocksOverTheWholeStake(TestContext context) {
		pushStake(context, STAKE);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 40)
	public void aPistonAtHeadHeightKnocksOverTheWholeStake(TestContext context) {
		pushStake(context, STAKE.up());
	}

	private static void pushStake(TestContext context, BlockPos half) {
		plant(context);
		BlockPos piston = half.west();
		context.setBlockState(piston, Blocks.PISTON.getDefaultState().with(PistonBlock.FACING, Direction.EAST));
		context.setBlockState(piston.west(), Blocks.REDSTONE_BLOCK);
		context.runAtTick(12, () -> {
			context.setBlockState(piston.west(), Blocks.AIR);
		});
		context.runAtTick(24, () -> {
			assertStakeGone(context, 1);
			context.complete();
		});
	}
}
