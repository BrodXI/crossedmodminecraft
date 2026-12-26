package com.branrod.crossednomad.marking;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.branrod.crossednomad.CrossedNomad;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.ComponentType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Markings on ordinary blocks: painting, washing, and following the block when it is broken,
 * carried, placed or pushed. Marks live on the chunk, so any block can hold one unchanged.
 */
public final class BaseMarkings {
	public static final AttachmentType<ChunkMarks> CHUNK_MARKS = AttachmentRegistry.<ChunkMarks>builder()
			.persistent(ChunkMarks.CODEC)
			.syncWith(ChunkMarks.PACKET_CODEC, AttachmentSyncPredicate.all())
			.buildAndRegister(id("base_markings"));
	/** The piece a broken block carries. Its presence keeps marked and clean blocks in separate stacks. */
	public static final ComponentType<BlockMarks> ITEM_MARKS = Registry.register(Registries.DATA_COMPONENT_TYPE,
			id("base_markings"), ComponentType.<BlockMarks>builder()
					.codec(BlockMarks.CODEC).packetCodec(BlockMarks.PACKET_CODEC).cache().build());

	/**
	 * Marks of blocks removed this tick. Players and Crossed remove a block before its drops are
	 * rolled, so the piece has to outlive the block until then. Server thread only.
	 */
	private static final Map<GlobalPos, Removed> REMOVED_THIS_TICK = new HashMap<>();

	private record Removed(Block block, BlockMarks marks) {
	}

	private BaseMarkings() {
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!player.getStackInHand(hand).isOf(Items.WATER_BUCKET) || player.isSpectator()
					|| get(world, hit.getBlockPos()).isEmpty() || !mayWash(player, world, hit.getBlockPos())) {
				return ActionResult.PASS;
			}
			if (world instanceof ServerWorld serverWorld) {
				wash(serverWorld, hit.getBlockPos());
			}
			return ActionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> REMOVED_THIS_TICK.clear());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> REMOVED_THIS_TICK.clear());
	}

	private static boolean mayWash(PlayerEntity player, World world, BlockPos pos) {
		return player.getAbilities().allowModifyWorld && world.canPlayerModifyAt(player, pos);
	}

	public static BlockMarks get(World world, BlockPos pos) {
		ChunkMarks marks = world.getWorldChunk(pos).getAttached(CHUNK_MARKS);
		return marks == null ? BlockMarks.NONE : marks.get(pos);
	}

	/** Replaces every mark on a block. Faces that cannot hold one are dropped. */
	public static void set(ServerWorld world, BlockPos pos, BlockMarks marks) {
		BlockState state = world.getBlockState(pos);
		BlockMarks fitting = BlockMarks.NONE;
		for (Map.Entry<Direction, MarkPiece> face : marks.faces().entrySet()) {
			if (state.isOf(Blocks.MOVING_PISTON) || canHold(state, face.getKey())) {
				fitting = fitting.with(face.getKey(), face.getValue());
			}
		}
		store(world.getWorldChunk(pos), pos, fitting);
	}

	private static void store(WorldChunk chunk, BlockPos pos, BlockMarks marks) {
		ChunkMarks before = chunk.getAttachedOrElse(CHUNK_MARKS, ChunkMarks.NONE);
		if (before.get(pos).equals(marks)) {
			return;
		}
		ChunkMarks after = before.with(pos, marks);
		chunk.setAttached(CHUNK_MARKS, after.blocks().isEmpty() ? null : after);
	}

	/** Full, flat faces only, on blocks whose own item is a full block and so can carry the piece. */
	public static boolean canHold(BlockState state, Direction face) {
		return isFullBlock(state.getBlock()) && state.isSideSolidFullSquare(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, face);
	}

	private static boolean isFullBlock(Block block) {
		return block.getDefaultState().isFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
	}

	/**
	 * Paints a whole design, or nothing if any block it needs cannot hold it.
	 *
	 * @param corner the bottom left block, as seen by someone facing the surface
	 * @param up     on floors and ceilings, where the top of the picture points; ignored on walls
	 */
	public static boolean paint(ServerWorld world, BlockPos corner, Direction face, Direction up, MarkDesign design,
			String finish) {
		Map<BlockPos, MarkPiece> pieces = pieces(world, corner, face, up, design, finish);
		pieces.forEach((pos, piece) -> store(world.getWorldChunk(pos), pos, get(world, pos).with(face, piece)));
		return !pieces.isEmpty();
	}

	/** True when the whole design fits here and would not cover another mark. */
	public static boolean hasRoom(ServerWorld world, BlockPos corner, Direction face, Direction up, MarkDesign design) {
		Map<BlockPos, MarkPiece> pieces = pieces(world, corner, face, up, design, design.finishes().getFirst());
		return !pieces.isEmpty() && pieces.keySet().stream().noneMatch(pos -> get(world, pos).faces().containsKey(face));
	}

	/** Every tile of the design by block, or nothing if any block it needs cannot hold it. */
	private static Map<BlockPos, MarkPiece> pieces(ServerWorld world, BlockPos corner, Direction face, Direction up,
			MarkDesign design, String finish) {
		boolean wall = face.getAxis().isHorizontal();
		Direction top = wall ? Direction.UP : up;
		Direction right = wall ? face.rotateYCounterclockwise()
				: face == Direction.UP ? up.rotateYClockwise() : up.rotateYCounterclockwise();
		Map<BlockPos, MarkPiece> pieces = new HashMap<>();
		for (int column = 0; column < design.width(); column++) {
			for (int row = 0; row < design.height(); row++) {
				BlockPos pos = corner.offset(right, column).offset(top, design.height() - 1 - row);
				BlockPos front = pos.offset(face);
				if (!canHold(world.getBlockState(pos), face)
						|| world.getBlockState(front).isSideSolidFullSquare(world, front, face.getOpposite())) {
					return Map.of();
				}
				pieces.put(pos, design.piece(finish, column, row, wall ? 0 : MarkPiece.turnsTo(up)));
			}
		}
		return pieces;
	}

	/** Cleans every face of one block. */
	public static void wash(ServerWorld world, BlockPos pos) {
		store(world.getWorldChunk(pos), pos, BlockMarks.NONE);
		world.playSound(null, pos, SoundEvents.ITEM_BUCKET_EMPTY, SoundCategory.BLOCKS, 0.8F, 1.1F);
		world.spawnParticles(ParticleTypes.SPLASH, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
				30, 0.45D, 0.45D, 0.45D, 0.1D);
	}

	/** Called after any block change on the server. */
	public static void onBlockReplaced(ServerWorld world, WorldChunk chunk, BlockPos pos, BlockState before, BlockState after) {
		if (before.isOf(after.getBlock())) {
			return;
		}
		ChunkMarks chunkMarks = chunk.getAttached(CHUNK_MARKS);
		BlockMarks marks = chunkMarks == null ? BlockMarks.NONE : chunkMarks.get(pos);
		if (marks.isEmpty()) {
			return;
		}
		if (before.isOf(Blocks.MOVING_PISTON) && !after.isAir()) {
			set(world, pos, marks);
			return;
		}
		REMOVED_THIS_TICK.put(key(world.getRegistryKey(), pos), new Removed(before.getBlock(), marks));
		store(chunk, pos, BlockMarks.NONE);
	}

	/** Puts the piece of the marking onto the block's own drop. Blocks that drop nothing lose it. */
	public static List<ItemStack> markDrops(ServerWorld world, BlockPos pos, BlockState state, List<ItemStack> drops) {
		BlockMarks marks = world.isChunkLoaded(pos) ? get(world, pos) : BlockMarks.NONE;
		if (marks.isEmpty()) {
			Removed removed = REMOVED_THIS_TICK.get(key(world.getRegistryKey(), pos));
			if (removed == null || removed.block() != state.getBlock()) {
				return drops;
			}
			marks = removed.marks();
		}
		if (drops.stream().anyMatch(stack -> stack.contains(ITEM_MARKS))) {
			return drops;
		}
		List<ItemStack> marked = new ArrayList<>(drops);
		for (int i = 0; i < marked.size(); i++) {
			if (marked.get(i).getItem() instanceof BlockItem item && isFullBlock(item.getBlock())) {
				ItemStack rest = marked.get(i).copy();
				ItemStack carrier = rest.split(1);
				carrier.set(ITEM_MARKS, marks.forItem());
				marked.set(i, carrier);
				if (!rest.isEmpty()) {
					marked.add(rest);
				}
				return marked;
			}
		}
		return drops;
	}

	/** Called when an item has just become a block. */
	public static void onPlaced(ServerWorld world, BlockPos pos, PlayerEntity player, ItemStack stack) {
		BlockMarks marks = stack.get(ITEM_MARKS);
		if (marks != null) {
			set(world, pos, marks.placedBy(player == null ? Direction.SOUTH : player.getHorizontalFacing()));
		}
	}

	private static GlobalPos key(RegistryKey<World> dimension, BlockPos pos) {
		return GlobalPos.create(dimension, pos.toImmutable());
	}

	private static Identifier id(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, path);
	}
}
