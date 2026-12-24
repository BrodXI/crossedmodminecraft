package com.branrod.crossednomad.command;

import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.BlockMarks;
import com.branrod.crossednomad.marking.HeadStakeBlock;
import com.branrod.crossednomad.marking.MarkDesign;
import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.population.MarkingPlan;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** {@code /crossednomad mark}: puts markings and stakes where the player is looking, for testing. */
final class MarkCommands {
	private static final double REACH = 32.0D;
	private static final int DEFAULT_CLEAR_RADIUS = 8;

	private MarkCommands() {
	}

	static LiteralArgumentBuilder<ServerCommandSource> create() {
		LiteralArgumentBuilder<ServerCommandSource> place = CommandManager.literal("place");
		for (MarkDesign design : MarkDesign.values()) {
			LiteralArgumentBuilder<ServerCommandSource> node = CommandManager.literal(design.id())
					.executes(context -> place(context.getSource(), design, design.finishes().getFirst()));
			for (String finish : design.finishes()) {
				node.then(CommandManager.literal(finish).executes(context -> place(context.getSource(), design, finish)));
			}
			place.then(node);
		}
		LiteralArgumentBuilder<ServerCommandSource> stake = CommandManager.literal("stake")
				.executes(context -> stake(context.getSource(), HeadStakeBlock.Style.FRESH, null));
		for (HeadStakeBlock.Style style : HeadStakeBlock.Style.values()) {
			stake.then(CommandManager.literal(style.asString())
					.executes(context -> stake(context.getSource(), style, null))
					.then(CommandManager.argument("player", EntityArgumentType.player())
							.executes(context -> stake(context.getSource(), style,
									EntityArgumentType.getPlayer(context, "player")))));
		}
		return CommandManager.literal("mark")
				.requires(source -> source.hasPermissionLevel(2))
				.then(place)
				.then(stake)
				.then(CommandManager.literal("watch")
						.then(CommandManager.argument("level", IntegerArgumentType.integer(1, 4))
								.executes(context -> watch(context.getSource(), IntegerArgumentType.getInteger(context, "level")))))
				.then(CommandManager.literal("visit")
						.then(CommandManager.argument("stage", IntegerArgumentType.integer(1, 4))
								.executes(context -> visit(context.getSource(), IntegerArgumentType.getInteger(context, "stage")))))
				.then(CommandManager.literal("clear")
						.executes(context -> clear(context.getSource(), DEFAULT_CLEAR_RADIUS))
						.then(CommandManager.argument("radius", IntegerArgumentType.integer(0, 32))
								.executes(context -> clear(context.getSource(), IntegerArgumentType.getInteger(context, "radius")))));
	}

	private static BlockHitResult lookedAt(ServerPlayerEntity player) {
		HitResult hit = player.raycast(REACH, 1.0F, false);
		return hit.getType() == HitResult.Type.BLOCK ? (BlockHitResult) hit : null;
	}

	private static int place(ServerCommandSource source, MarkDesign design, String finish) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		BlockHitResult hit = lookedAt(player);
		if (hit == null) {
			source.sendError(Text.literal("Look at a block within " + (int) REACH + " blocks."));
			return 0;
		}
		if (!BaseMarkings.paint(source.getWorld(), hit.getBlockPos(), hit.getSide(), player.getHorizontalFacing(), design, finish)) {
			source.sendError(Text.literal(design.id() + " needs " + design.width() + "x" + design.height()
					+ " full, uncovered block faces. The block you look at is its bottom left corner."));
			return 0;
		}
		source.sendFeedback(() -> Text.literal("Marked with " + design.id() + " (" + finish + ")."), true);
		return 1;
	}

	private static int stake(ServerCommandSource source, HeadStakeBlock.Style style, ServerPlayerEntity owner)
			throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		BlockHitResult hit = lookedAt(player);
		Direction facing = player.getHorizontalFacing().getOpposite();
		ServerPlayerEntity head = owner == null ? player : owner;
		if (hit == null || !HeadStakeBlock.plant(source.getWorld(), hit.getBlockPos().offset(hit.getSide()), facing, style,
				new ProfileComponent(head.getGameProfile()))) {
			source.sendError(Text.literal("A stake needs a solid block below and two free blocks."));
			return 0;
		}
		source.sendFeedback(() -> Text.literal("Planted a stake with " + head.getName().getString() + "'s head."), true);
		return 1;
	}

	private static int watch(ServerCommandSource source, int level) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		int made = MarkingPlan.paintWatch(source.getWorld(), player.getBlockPos(), level, java.util.UUID.randomUUID(), ConfigManager.get().warnings);
		source.sendFeedback(() -> Text.literal("Somebody watching at level " + level + " left " + made + " signs around you."), true);
		return made;
	}

	private static int visit(ServerCommandSource source, int stage) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		int made = MarkingPlan.paintVisit(source.getWorld(), player.getBlockPos(), stage, player.getUuid(), ConfigManager.get().warnings);
		source.sendFeedback(() -> Text.literal("A visit of stage " + stage + " left " + made + " marks around you."), true);
		return made;
	}

	private static int clear(ServerCommandSource source, int radius) {
		ServerWorld world = source.getWorld();
		BlockPos center = BlockPos.ofFloored(source.getPosition());
		int cleared = 0;
		for (BlockPos pos : BlockPos.iterateOutwards(center, radius, radius, radius)) {
			if (world.isChunkLoaded(pos) && !BaseMarkings.get(world, pos).isEmpty()) {
				BaseMarkings.set(world, pos, BlockMarks.NONE);
				cleared++;
			}
		}
		int blocks = cleared;
		source.sendFeedback(() -> Text.literal("Cleaned " + blocks + " marked blocks."), true);
		return blocks;
	}
}
