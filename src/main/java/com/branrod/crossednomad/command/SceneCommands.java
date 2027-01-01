package com.branrod.crossednomad.command;

import com.branrod.crossednomad.population.SceneMenu;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.command.argument.ColumnPosArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;

/**
 * {@code /crossednomad scene}: what the scene menu on the client sends. The client learns from the commands it is offered whether
 * it may use the menu and whether that is on in this world, so there are no messages of its own.
 */
final class SceneCommands {
	private SceneCommands() { }

	static LiteralArgumentBuilder<ServerCommandSource> create() {
		LiteralArgumentBuilder<ServerCommandSource> scene = CommandManager.literal("scene").requires(source -> source.hasPermissionLevel(2));
		scene.then(CommandManager.literal("enable").requires(source -> !SceneMenu.enabled()).executes(context -> enable(context.getSource(), true)));
		scene.then(CommandManager.literal("disable").requires(source -> SceneMenu.enabled()).executes(context -> enable(context.getSource(), false)));
		for (SceneMenu.Scene one : SceneMenu.Scene.values()) {
			scene.then(CommandManager.literal(one.id()).requires(source -> SceneMenu.enabled())
					.executes(context -> start(context.getSource(), SceneMenu.Wish.usual(one, one.people())))
					.then(size(one)));
		}
		scene.then(CommandManager.literal("kit").requires(source -> SceneMenu.enabled()).executes(context -> {
			SceneMenu.kit(context.getSource().getPlayerOrThrow());
			context.getSource().sendFeedback(() -> Text.literal("Here is gear for a fight."), true);
			return 1;
		}));
		scene.then(CommandManager.literal("heal").requires(source -> SceneMenu.enabled()).executes(context -> {
			SceneMenu.heal(context.getSource().getPlayerOrThrow());
			context.getSource().sendFeedback(() -> Text.literal("You are well and fed again."), true);
			return 1;
		}));
		scene.then(CommandManager.literal("clear").requires(source -> SceneMenu.enabled()).executes(context -> {
			int gone = SceneMenu.clear();
			context.getSource().sendFeedback(() -> Text.literal(gone == 0 ? "Nobody from a scene is left." : gone + " people from scenes are gone."), true);
			return gone;
		}));
		return scene;
	}

	/** {@code <size> [<distance>] [<from> [<leader>]]} or {@code <size> at <x> <z> [<leader>]}; the distance only for scenes that have one. */
	private static RequiredArgumentBuilder<ServerCommandSource, Integer> size(SceneMenu.Scene scene) {
		var size = CommandManager.argument("size", IntegerArgumentType.integer(SceneMenu.FEWEST, SceneMenu.MOST))
				.executes(context -> start(context.getSource(), SceneMenu.Wish.usual(scene, IntegerArgumentType.getInteger(context, "size"))));
		if (scene.takesSpot()) {
			var spot = CommandManager.argument("spot", ColumnPosArgumentType.columnPos()).executes(context -> startAt(context, scene, scene.leaders().getFirst()));
			for (CrossedArchetype leader : scene.leaders()) {
				spot.then(CommandManager.literal(leader.name().toLowerCase(java.util.Locale.ROOT)).executes(context -> startAt(context, scene, leader)));
			}
			size.then(CommandManager.literal("at").then(spot));
		}
		if (scene.distance() == 0) { return from(scene, size); }
		return size.then(from(scene, CommandManager.argument("distance", IntegerArgumentType.integer(SceneMenu.NEAREST, SceneMenu.FARTHEST))
				.executes(context -> start(context, scene, SceneMenu.From.ANYWHERE, scene.leaders().getFirst()))));
	}

	private static RequiredArgumentBuilder<ServerCommandSource, Integer> from(SceneMenu.Scene scene, RequiredArgumentBuilder<ServerCommandSource, Integer> before) {
		for (SceneMenu.From from : SceneMenu.From.values()) {
			var wind = CommandManager.literal(from.id()).executes(context -> start(context, scene, from, scene.leaders().getFirst()));
			for (CrossedArchetype leader : scene.leaders()) {
				wind.then(CommandManager.literal(leader.name().toLowerCase(java.util.Locale.ROOT)).executes(context -> start(context, scene, from, leader)));
			}
			before.then(wind);
		}
		return before;
	}

	private static int start(CommandContext<ServerCommandSource> context, SceneMenu.Scene scene, SceneMenu.From from, CrossedArchetype leader) throws CommandSyntaxException {
		int distance = scene.distance() == 0 ? 0 : IntegerArgumentType.getInteger(context, "distance");
		return start(context.getSource(), new SceneMenu.Wish(scene, IntegerArgumentType.getInteger(context, "size"), distance, from, leader));
	}

	private static int startAt(CommandContext<ServerCommandSource> context, SceneMenu.Scene scene, CrossedArchetype leader) throws CommandSyntaxException {
		return start(context.getSource(), new SceneMenu.Wish(scene, IntegerArgumentType.getInteger(context, "size"), scene.distance(), SceneMenu.From.ANYWHERE, leader,
				ColumnPosArgumentType.getColumnPos(context, "spot")));
	}

	private static int enable(ServerCommandSource source, boolean on) {
		SceneMenu.enable(on);
		var players = source.getServer().getPlayerManager();
		players.getPlayerList().forEach(players::sendCommandTree);
		source.sendFeedback(() -> Text.literal("Scenes are " + (on ? "on" : "off") + " in this world."), true);
		return 1;
	}

	private static int start(ServerCommandSource source, SceneMenu.Wish wish) throws CommandSyntaxException {
		SceneMenu.Outcome outcome = SceneMenu.start(source.getPlayerOrThrow(), wish);
		if (!outcome.started()) {
			source.sendError(Text.literal(outcome.text()));
			return 0;
		}
		source.sendFeedback(() -> Text.literal(outcome.text()), true);
		return wish.people();
	}
}
