package com.branrod.crossednomad.command;

import com.branrod.crossednomad.population.SceneMenu;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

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
		scene.then(CommandManager.literal("enable").requires(source -> !SceneMenu.enabled()).executes(context -> enable(context.getSource())));
		for (SceneMenu.Scene one : SceneMenu.Scene.values()) {
			scene.then(CommandManager.literal(one.id()).requires(source -> SceneMenu.enabled())
					.executes(context -> start(context.getSource(), one, one.people()))
					.then(CommandManager.argument("size", IntegerArgumentType.integer(SceneMenu.FEWEST, SceneMenu.MOST))
							.executes(context -> start(context.getSource(), one, IntegerArgumentType.getInteger(context, "size")))));
		}
		scene.then(CommandManager.literal("kit").requires(source -> SceneMenu.enabled()).executes(context -> {
			SceneMenu.kit(context.getSource().getPlayerOrThrow());
			context.getSource().sendFeedback(() -> Text.literal("Here is gear for a fight."), true);
			return 1;
		}));
		scene.then(CommandManager.literal("clear").requires(source -> SceneMenu.enabled()).executes(context -> {
			int gone = SceneMenu.clear();
			context.getSource().sendFeedback(() -> Text.literal(gone == 0 ? "Nobody from a scene is left." : gone + " people from scenes are gone."), true);
			return gone;
		}));
		return scene;
	}

	private static int enable(ServerCommandSource source) {
		SceneMenu.enable();
		var players = source.getServer().getPlayerManager();
		players.getPlayerList().forEach(players::sendCommandTree);
		source.sendFeedback(() -> Text.literal("Scenes are on in this world."), true);
		return 1;
	}

	private static int start(ServerCommandSource source, SceneMenu.Scene scene, int people) throws CommandSyntaxException {
		SceneMenu.Outcome outcome = SceneMenu.start(source.getPlayerOrThrow(), scene, people);
		if (!outcome.started()) {
			source.sendError(Text.literal(outcome.text()));
			return 0;
		}
		source.sendFeedback(() -> Text.literal(outcome.text()), true);
		return people;
	}
}
