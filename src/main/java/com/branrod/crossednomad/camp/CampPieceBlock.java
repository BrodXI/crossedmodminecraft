package com.branrod.crossednomad.camp;

import java.util.List;

import com.branrod.crossednomad.population.PopulationDirector;
import com.branrod.crossednomad.registry.ModBlocks;

import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.ItemActionResult;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** One block of a raider camp. What it looks like, what it collides with and what it is good for come from {@link CampLayout}. */
public abstract class CampPieceBlock extends Block {
	public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
	/** The blood has been washed off. */
	public static final BooleanProperty CLEAN = BooleanProperty.of("clean");
	/** Somebody 0.6 blocks wide in the middle of the block. */
	private static final VoxelShape MIDDLE = Block.createCuboidShape(3.2D, 0.0D, 3.2D, 12.8D, 16.0D, 12.8D);

	private final CampLayout.Kind kind;
	private final VoxelShape[][] collision;
	private final VoxelShape[][] outline;
	private final boolean[] passable;

	private CampPieceBlock(CampLayout.Kind kind, Settings settings) {
		super(settings);
		this.kind = kind;
		int count = CampLayout.count(kind);
		this.collision = new VoxelShape[count][4];
		this.outline = new VoxelShape[count][4];
		this.passable = new boolean[count];
		for (int part = 0; part < count; part++) {
			CampLayout.Piece piece = CampLayout.piece(kind, part);
			for (Direction facing : Direction.Type.HORIZONTAL) {
				VoxelShape shape = CampLayout.shape(piece.boxes(), facing);
				this.collision[part][facing.getHorizontal()] = shape;
				this.outline[part][facing.getHorizontal()] = piece.outline() == null ? shape : CampLayout.shape(List.of(piece.outline()), facing);
			}
			this.passable[part] = !VoxelShapes.matchesAnywhere(this.collision[part][0], MIDDLE, net.minecraft.util.function.BooleanBiFunction.AND);
		}
		this.setDefaultState(this.getStateManager().getDefaultState().with(FACING, Direction.SOUTH).with(CLEAN, false));
	}

	/** The block's own static property, because a block's states are laid out before its fields exist. */
	protected abstract IntProperty part();

	public CampLayout.Piece piece(BlockState state) { return CampLayout.piece(this.kind, state.get(part())); }

	/** Where the camp that this block belongs to has its middle. */
	public BlockPos origin(BlockPos pos, BlockState state) {
		return pos.subtract(CampLayout.turn(piece(state).at(), state.get(FACING)));
	}

	static BlockState stateOf(CampLayout.Piece piece, Direction facing) {
		CampPieceBlock block = switch (piece.kind()) {
			case PART -> ModBlocks.CAMP_PART;
			case CRATE -> ModBlocks.CAMP_CRATE;
			case LADDER -> ModBlocks.CAMP_LADDER;
			case FIRE -> ModBlocks.CAMP_FIRE;
		};
		return block.getDefaultState().with(block.part(), piece.part()).with(FACING, facing);
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) { builder.add(FACING, CLEAN, part()); }

	@Override
	protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return this.outline[state.get(part())][state.get(FACING).getHorizontal()];
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return this.collision[state.get(part())][state.get(FACING).getHorizontal()];
	}

	@Override
	protected VoxelShape getCullingShape(BlockState state, BlockView world, BlockPos pos) { return VoxelShapes.empty(); }

	/** Whether a body in the middle of this block touches nothing. */
	public boolean leavesRoom(BlockState state) { return this.passable[state.get(part())]; }

	/** A post at the edge of a block does not keep anybody from walking past it. */
	@Override
	protected boolean canPathfindThrough(BlockState state, NavigationType type) { return this.passable[state.get(part())]; }

	@Override
	protected float getAmbientOcclusionLightLevel(BlockState state, BlockView world, BlockPos pos) { return 1.0F; }

	@Override
	protected BlockSoundGroup getSoundGroup(BlockState state) {
		return switch (piece(state).material()) {
			case "stone" -> BlockSoundGroup.STONE;
			case "cloth" -> BlockSoundGroup.WOOL;
			default -> BlockSoundGroup.WOOD;
		};
	}

	@Override
	protected List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
		String drop = piece(state).drop();
		return drop.isEmpty() ? List.of() : List.of(new ItemStack(Registries.ITEM.get(Identifier.of(drop))));
	}

	@Override
	protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos, PlayerEntity player,
			Hand hand, BlockHitResult hit) {
		if (!stack.isOf(Items.WATER_BUCKET) || !piece(state).marked() || state.get(CLEAN)
				|| !player.getAbilities().allowModifyWorld || !world.canPlayerModifyAt(player, pos)) {
			return ItemActionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (world instanceof ServerWorld serverWorld) {
			world.setBlockState(pos, state.with(CLEAN, true));
			splash(serverWorld, pos);
		}
		return ItemActionResult.success(world.isClient);
	}

	static void splash(ServerWorld world, BlockPos pos) {
		world.playSound(null, pos, SoundEvents.ITEM_BUCKET_EMPTY, SoundCategory.BLOCKS, 0.8F, 1.1F);
		world.spawnParticles(ParticleTypes.SPLASH, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, 30, 0.45D, 0.45D, 0.45D, 0.1D);
	}

	@Override
	protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
		CampLayout.Piece piece = piece(state);
		if (piece.opens() != null) {
			BlockPos crate = origin(pos, state).add(CampLayout.turn(piece.opens(), state.get(FACING)));
			if (!(world.getBlockEntity(crate) instanceof CampCrateBlockEntity inventory)) { return ActionResult.PASS; }
			if (!world.isClient) { player.openHandledScreen(inventory); }
			return ActionResult.success(world.isClient);
		}
		if (piece.board()) {
			if (!world.isClient) {
				PopulationDirector director = PopulationDirector.get();
				List<Text> plan = director == null ? List.of() : director.readBoard(origin(pos, state), player);
				if (plan.isEmpty()) { plan = List.of(Text.translatable("block.crossed_nomad.camp_board.idle")); }
				plan.forEach(line -> player.sendMessage(line, false));
			}
			return ActionResult.success(world.isClient);
		}
		return ActionResult.PASS;
	}

	public static final class Part extends CampPieceBlock {
		private static final IntProperty PART = IntProperty.of("part", 0, CampLayout.count(CampLayout.Kind.PART) - 1);

		public Part(Settings settings) { super(CampLayout.Kind.PART, settings); }

		@Override
		protected IntProperty part() { return PART; }
	}

	public static final class Ladder extends CampPieceBlock {
		private static final IntProperty PART = IntProperty.of("part", 0, CampLayout.count(CampLayout.Kind.LADDER) - 1);

		public Ladder(Settings settings) { super(CampLayout.Kind.LADDER, settings); }

		@Override
		protected IntProperty part() { return PART; }
	}

	public static final class Crate extends CampPieceBlock implements BlockEntityProvider {
		private static final IntProperty PART = IntProperty.of("part", 0, CampLayout.count(CampLayout.Kind.CRATE) - 1);

		public Crate(Settings settings) { super(CampLayout.Kind.CRATE, settings); }

		@Override
		protected IntProperty part() { return PART; }

		@Override
		public BlockEntity createBlockEntity(BlockPos pos, BlockState state) { return new CampCrateBlockEntity(pos, state); }

		@Override
		protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
			ItemScatterer.onStateReplaced(state, newState, world, pos);
			super.onStateReplaced(state, world, pos, newState, moved);
		}
	}

	/** The campfire: it burns whoever steps into it, a bucket puts it out, and whoever lives here lights it again. */
	public static final class Fire extends CampPieceBlock {
		private static final IntProperty PART = IntProperty.of("part", 0, CampLayout.count(CampLayout.Kind.FIRE) - 1);
		public static final BooleanProperty LIT = Properties.LIT;

		public Fire(Settings settings) {
			super(CampLayout.Kind.FIRE, settings);
			this.setDefaultState(this.getDefaultState().with(LIT, true));
		}

		@Override
		protected IntProperty part() { return PART; }

		@Override
		protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
			super.appendProperties(builder);
			builder.add(LIT);
		}

		@Override
		protected boolean canPathfindThrough(BlockState state, NavigationType type) { return false; }

		/** The whole fire at once: it is spread over several blocks. */
		public void setLit(World world, BlockPos pos, BlockState state, boolean lit) {
			BlockPos origin = origin(pos, state);
			for (int part = 0; part < CampLayout.count(CampLayout.Kind.FIRE); part++) {
				BlockPos at = origin.add(CampLayout.turn(CampLayout.piece(CampLayout.Kind.FIRE, part).at(), state.get(FACING)));
				BlockState there = world.getBlockState(at);
				if (there.isOf(this) && there.get(LIT) != lit) { world.setBlockState(at, there.with(LIT, lit)); }
			}
		}

		@Override
		protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos, PlayerEntity player,
				Hand hand, BlockHitResult hit) {
			boolean quench = state.get(LIT) && stack.isOf(Items.WATER_BUCKET);
			boolean light = !state.get(LIT) && (stack.isOf(Items.FLINT_AND_STEEL) || stack.isOf(Items.FIRE_CHARGE));
			if (!quench && !light || !player.getAbilities().allowModifyWorld || !world.canPlayerModifyAt(player, pos)) {
				return super.onUseWithItem(stack, state, world, pos, player, hand, hit);
			}
			if (world instanceof ServerWorld serverWorld) {
				setLit(world, pos, state, light);
				if (quench) {
					splash(serverWorld, pos);
					world.playSound(null, pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.8F, 1.0F);
					serverWorld.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.getX() + 0.5D, pos.getY() + 0.6D, pos.getZ() + 0.5D,
							12, 0.5D, 0.2D, 0.5D, 0.01D);
				} else {
					world.playSound(null, pos, SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.BLOCKS, 1.0F, 1.0F);
					if (stack.isOf(Items.FIRE_CHARGE)) { stack.decrementUnlessCreative(1, player); } else { stack.damage(1, player, LivingEntity.getSlotForHand(hand)); }
				}
			}
			return ItemActionResult.success(world.isClient);
		}

		@Override
		protected void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity) {
			if (state.get(LIT) && entity instanceof LivingEntity && entity.getY() < pos.getY() + 0.9D && inFlames(state, pos, entity.getX(), entity.getZ())) {
				entity.damage(world.getDamageSources().campfire(), 1.0F);
			}
			super.onEntityCollision(state, world, pos, entity);
		}

		/** Whether standing here means standing in the flames. */
		public static boolean burnsAt(World world, net.minecraft.util.math.Vec3d at) {
			BlockPos pos = BlockPos.ofFloored(at);
			BlockState state = world.getBlockState(pos);
			// This one is a campfire too as far as the tags go, but only its middle burns.
			if (state.getBlock() instanceof Fire fire) { return state.get(LIT) && fire.inFlames(state, pos, at.x, at.z); }
			return net.minecraft.block.CampfireBlock.isLitCampfire(state);
		}

		/** The stones around it are only warm. */
		private boolean inFlames(BlockState state, BlockPos pos, double x, double z) {
			net.minecraft.util.math.Vec3d fire = CampLayout.turn(CampSpots.FIRE_X, 0.0D, CampSpots.FIRE_Z, state.get(FACING)).add(net.minecraft.util.math.Vec3d.of(origin(pos, state)));
			double dx = x - fire.x;
			double dz = z - fire.z;
			return dx * dx + dz * dz < 0.85D * 0.85D;
		}

		@Override
		public void randomDisplayTick(BlockState state, World world, BlockPos pos, Random random) {
			if (!state.get(LIT)) { return; }
			if (random.nextInt(12) == 0) {
				world.playSound(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, SoundEvents.BLOCK_CAMPFIRE_CRACKLE,
						SoundCategory.BLOCKS, 0.6F + random.nextFloat() * 0.5F, 0.6F + random.nextFloat() * 0.7F, false);
			}
			if (random.nextInt(3) == 0) {
				BlockPos origin = origin(pos, state);
				net.minecraft.util.math.Vec3d fire = CampLayout.turn(0.0D, 0.0D, 0.625D, state.get(FACING));
				double x = origin.getX() + fire.x + (random.nextDouble() - 0.5D) * 0.5D;
				double z = origin.getZ() + fire.z + (random.nextDouble() - 0.5D) * 0.5D;
				world.addParticle(random.nextInt(4) == 0 ? ParticleTypes.LAVA : ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, origin.getY() + 1.1D, z,
						0.0D, 0.05D, 0.0D);
			}
		}
	}
}
