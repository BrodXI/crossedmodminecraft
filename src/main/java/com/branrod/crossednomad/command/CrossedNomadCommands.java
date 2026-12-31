package com.branrod.crossednomad.command;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.population.PopulationDirector;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.structure.Structures;
import net.minecraft.command.CommandSource;
import net.minecraft.util.math.Direction;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

public final class CrossedNomadCommands {
	private CrossedNomadCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> registerCommands(dispatcher));
	}

	private static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("crossednomad")
				.then(CommandManager.literal("population")
						.requires(source -> source.hasPermissionLevel(2))
						.executes(context -> executePopulation(context.getSource()))
						.then(CommandManager.literal("groups")
								.executes(context -> executePopulationGroups(context.getSource())))
						.then(CommandManager.literal("villages")
								.executes(context -> executePopulationVillages(context.getSource()))))
				.then(CommandManager.literal("cohesion")
						.requires(source -> source.hasPermissionLevel(2))
						.executes(context -> executeCohesion(context.getSource())))
				.then(CommandManager.literal("debug")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("on")
								.executes(context -> executeDebugOn(context.getSource())))
						.then(CommandManager.literal("off")
								.executes(context -> executeDebugOff(context.getSource())))
						.then(CommandManager.literal("toggle")
								.executes(context -> executeDebugToggle(context.getSource())))
						.then(CommandManager.literal("status")
								.executes(context -> executeDebugStatus(context.getSource()))))
				.then(CommandManager.literal("activity")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("nearby")
								.executes(context -> executeActivityNearby(context.getSource()))))
				.then(MarkCommands.create())
				.then(SceneCommands.create())
				.then(CommandManager.literal("crew")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("spawn")
								.executes(context -> executeCrewSpawn(context.getSource(), 5, false))
								.then(CommandManager.literal("brute")
										.executes(context -> executeCrewSpawn(context.getSource(), 5, true)))
								.then(CommandManager.argument("size", IntegerArgumentType.integer(2, 8))
										.executes(context -> executeCrewSpawn(context.getSource(),
												IntegerArgumentType.getInteger(context, "size"), false))))
						.then(CommandManager.literal("info")
								.executes(context -> executeCrewInfo(context.getSource())))
						.then(CommandManager.literal("list")
								.executes(context -> sendLines(context.getSource(), PopulationDirector.get() == null ? List.of() : PopulationDirector.get().crewLines()))))
				.then(CommandManager.literal("camp")
						.requires(source -> source.hasPermissionLevel(2))
						.then(campSpawn("spawn", false))
						.then(campSpawn("build", true))
						.then(CommandManager.literal("info")
								.executes(context -> executeCampInfo(context.getSource()))))
				.then(CommandManager.literal("structure")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("place")
								.then(CommandManager.argument("design", StringArgumentType.word())
										.suggests((context, builder) -> CommandSource.suggestMatching(Structures.all().keySet(), builder))
										.executes(context -> executeStructurePlace(context.getSource(), StringArgumentType.getString(context, "design"), context.getSource().getWorld().getRandom().nextInt(1 << 20)))
										.then(CommandManager.argument("seed", IntegerArgumentType.integer(0))
												.executes(context -> executeStructurePlace(context.getSource(), StringArgumentType.getString(context, "design"), IntegerArgumentType.getInteger(context, "seed")))))))
				.then(CommandManager.literal("raid")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("start")
								.executes(context -> executeRaidStart(context.getSource())))
						.then(CommandManager.literal("warn")
								.executes(context -> executeRaidWarn(context.getSource())))
						.then(CommandManager.literal("status")
								.executes(context -> executeRaidStatus(context.getSource())))
						.then(CommandManager.literal("stop")
								.executes(context -> executeRaidStop(context.getSource())))));
	}

	/** Whose settlement it is to be, by the name of the kind that leads them. A Hunter leads the ordinary base. */
	private static final Map<String, CrossedArchetype> SETTLERS = Map.of("scattered", CrossedArchetype.SCATTERED, "pack", CrossedArchetype.PACK,
			"base", CrossedArchetype.HUNTER, "stronghold", CrossedArchetype.NAMED_CREW);

	private static LiteralArgumentBuilder<ServerCommandSource> campSpawn(String name, boolean building) {
		var size = CommandManager.argument("size", IntegerArgumentType.integer(2, 16))
				.executes(context -> executeCampSpawn(context.getSource(), IntegerArgumentType.getInteger(context, "size"), building, CrossedArchetype.HUNTER));
		SETTLERS.forEach((kind, leader) -> size.then(CommandManager.literal(kind)
				.executes(context -> executeCampSpawn(context.getSource(), IntegerArgumentType.getInteger(context, "size"), building, leader))));
		return CommandManager.literal(name).executes(context -> executeCampSpawn(context.getSource(), 9, building, CrossedArchetype.HUNTER)).then(size);
	}

	private static int executePopulation(ServerCommandSource source) {
		return sendLines(source, PopulationDirector.get() == null ? List.of() : PopulationDirector.get().summary());
	}

	private static int executePopulationGroups(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		return sendLines(source, PopulationDirector.get() == null ? List.of() : PopulationDirector.get().describeNear(player, 8));
	}

	private static int executePopulationVillages(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		return sendLines(source, PopulationDirector.get() == null ? List.of() : PopulationDirector.get().villageLines(player, 8));
	}

	private static int sendLines(ServerCommandSource source, List<String> lines) {
		if (lines.isEmpty()) {
			source.sendFeedback(() -> Text.literal("Nobody is known here."), false);
			return 0;
		}
		lines.forEach(line -> source.sendFeedback(() -> Text.literal(line), false));
		return lines.size();
	}

	private static int executeCohesion(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		List<String> lines = CrewCohesionManager.getNearestDebugLines(player, 96);

		for (String line : lines) {
			source.sendFeedback(() -> Text.literal(line), false);
		}

		return 1;
	}

	/** Puts one full crew on the surface about twenty blocks in front of the player. */
	private static int executeCrewSpawn(ServerCommandSource source, int size, boolean brute) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		if (!PressureSettings.areDebugHuntCommandsEnabled()) {
			return commandDisabled(source, "Hunt debug commands");
		}
		ServerWorld world = player.getServerWorld();
		double yaw = Math.toRadians(player.getYaw());
		double centerX = player.getX() - Math.sin(yaw) * 20.0D;
		double centerZ = player.getZ() + Math.cos(yaw) * 20.0D;
		List<BlockPos> positions = new ArrayList<>();
		for (int index = 0; index < size; index++) {
			double angle = Math.PI * 2.0D * index / size;
			positions.add(world.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, BlockPos.ofFloored(
					centerX + Math.cos(angle) * 2.5D, player.getY(), centerZ + Math.sin(angle) * 2.5D)));
		}
		List<NamedCrewCrossedEntity> crew = NamedCrewCrossedEntity.spawnCrew(world, positions);
		if (brute) {
			crew.stream().filter(NamedCrewCrossedEntity::isCrewLeader).forEach(leader -> leader.setBrute(true));
		}
		source.sendFeedback(() -> Text.literal("Spawned a Named crew of " + crew.size()), true);
		crew.forEach(member -> sendCrewLine(source, member));
		return crew.size();
	}

	private static int executeCampSpawn(ServerCommandSource source, int size, boolean building, CrossedArchetype leader) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		if (!PressureSettings.areDebugHuntCommandsEnabled()) { return commandDisabled(source, "Hunt debug commands"); }
		BlockPos at = PopulationDirector.get() == null || player.getServerWorld() != player.getServer().getOverworld() ? null
				: PopulationDirector.get().settleInFrontOf(player, size, building, leader);
		source.sendFeedback(() -> Text.literal(at == null ? "No level natural ground for a camp ahead of you. Turn around or go on a little."
				: "A band of " + size + " camps at " + at.toShortString() + "."), at != null);
		return at == null ? 0 : size;
	}

	/** Empty, around where one stands, with the entrance on the side one is looking from. */
	private static int executeStructurePlace(ServerCommandSource source, String design, int seed) {
		if (!PressureSettings.areDebugHuntCommandsEnabled()) { return commandDisabled(source, "Hunt debug commands"); }
		if (Structures.get(design) == null) {
			source.sendError(Text.literal("There is no structure called " + design + "."));
			return 0;
		}
		CampSite.Place place = new CampSite.Place(BlockPos.ofFloored(source.getPosition()), Direction.fromRotation(source.getRotation().y).getOpposite());
		int missing = CampSite.raise(source.getWorld(), place, Structures.draw(design, seed));
		source.sendFeedback(() -> Text.literal("Put up " + design + " " + seed + " at " + place.middle().toShortString() + (missing == 0 ? "." : ", without " + missing + " parts something is in the way of.")), true);
		return 1;
	}

	private static int executeCampInfo(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		List<String> lines = PopulationDirector.get() == null ? List.of() : PopulationDirector.get().campLines(player, 6);
		if (lines.isEmpty()) {
			source.sendFeedback(() -> Text.literal("No camp is known."), false);
			return 0;
		}
		return sendLines(source, lines);
	}

	private static int executeCrewInfo(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		List<NamedCrewCrossedEntity> crew = player.getServerWorld().getEntitiesByClass(NamedCrewCrossedEntity.class,
				player.getBoundingBox().expand(64.0D), NamedCrewCrossedEntity::isAlive);
		if (crew.isEmpty()) {
			source.sendFeedback(() -> Text.literal("No Named Crossed within 64 blocks."), false);
			return 0;
		}
		crew.stream().sorted(Comparator.comparing((NamedCrewCrossedEntity member) -> String.valueOf(member.getCrewId()))
				.thenComparing(member -> !member.isCrewLeader())).forEach(member -> sendCrewLine(source, member));
		return crew.size();
	}

	private static void sendCrewLine(ServerCommandSource source, NamedCrewCrossedEntity member) {
		String crew = member.getCrewId() == null ? "no crew" : member.getNamedCrewName();
		source.sendFeedback(() -> Text.literal((member.isCrewLeader() ? "* " : "- ") + crew + " | " + member.getCrewRole()
				+ (member.isBrute() ? " (Horsecock)" : "")
				+ " | strength " + member.getCrewStrength().label() + " | intelligence " + member.getCrewIntelligence().label()
				+ " | health " + format(member.getHealth()) + "/" + format(member.getMaxHealth())), false);
	}

	private static int executeDebugOn(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		CrossedDebugManager.enable(player);
		source.sendFeedback(() -> Text.literal("Crossed debug overlay enabled."), false);
		return 1;
	}

	private static int executeDebugOff(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		CrossedDebugManager.disable(player);
		source.sendFeedback(() -> Text.literal("Crossed debug overlay disabled."), false);
		return 1;
	}

	private static int executeDebugToggle(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		boolean enabled = CrossedDebugManager.toggle(player);
		source.sendFeedback(() -> Text.literal("Crossed debug overlay " + (enabled ? "enabled." : "disabled.")), false);
		return 1;
	}

	private static int executeDebugStatus(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		boolean enabled = CrossedDebugManager.isEnabled(player);
		source.sendFeedback(() -> Text.literal("Crossed debug overlay is " + (enabled ? "enabled" : "disabled") + " for you."), false);
		source.sendFeedback(() -> Text.literal("Debug viewers online: " + CrossedDebugManager.getEnabledViewerCount()), false);
		return 1;
	}

	private static int executeActivityNearby(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugActivityCommandsEnabled()) {
			return commandDisabled(source, "Activity debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = player.getServerWorld();
		long worldTime = world.getTime();
		List<ActivitySign> signs = ActivitySignManager.getNearbySigns(world, player.getBlockPos(), 96, 8);

		source.sendFeedback(() -> Text.literal("Nearby Crossed activity signs"), false);

		if (signs.isEmpty()) {
			source.sendFeedback(() -> Text.literal("No nearby activity signs."), false);
			return 1;
		}

		for (ActivitySign sign : signs) {
			int distance = (int) Math.sqrt(sign.getPos().getSquaredDistance(player.getBlockPos()));
			source.sendFeedback(() -> Text.literal(
					sign.getType().getLabel()
							+ " at "
							+ sign.getPos().toShortString()
							+ " | strength "
							+ sign.getFormattedStrength(worldTime)
							+ " | age "
							+ formatTicks(sign.getAgeTicks(worldTime))
							+ " | distance "
							+ distance), false);
		}

		return 1;
	}

	private static int executeRaidWarn(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugRaidCommandsEnabled()) {
			return commandDisabled(source, "Raid debug commands");
		}
		int size = PopulationDirector.get() == null ? 0 : PopulationDirector.get().orderWarningOn(source.getPlayerOrThrow());
		source.sendFeedback(() -> Text.literal(size > 0 ? "The nearest organized group of " + size + " will camp nearby, mark this place at night and then attack."
				: "No existing group is able to organize a raid here right now."), size > 0);
		return size > 0 ? 1 : 0;
	}

	private static int executeRaidStart(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugRaidCommandsEnabled()) {
			return commandDisabled(source, "Raid debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		int spawned = PopulationDirector.get() == null ? 0 : PopulationDirector.get().orderRaidOn(player);

		if (spawned > 0) {
			source.sendFeedback(() -> Text.literal("The nearest organized group of " + spawned + " is on its way here on foot."), true);
		} else {
			source.sendFeedback(() -> Text.literal("No existing group is able to organize a raid right now."), false);
		}

		return spawned > 0 ? 1 : 0;
	}

	private static int executeRaidStatus(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugRaidCommandsEnabled()) {
			return commandDisabled(source, "Raid debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		List<String> lines = CrossedRaidManager.getNearestDebugLines(player, 256);

		for (String line : lines) {
			source.sendFeedback(() -> Text.literal(line), false);
		}

		return 1;
	}

	private static int executeRaidStop(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugRaidCommandsEnabled()) {
			return commandDisabled(source, "Raid debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		int stopped = CrossedRaidManager.stopNearestRaid(player);

		if (stopped > 0) {
			source.sendFeedback(() -> Text.literal("Stopped nearest active raid and cleared its raid objective."), true);
		} else {
			source.sendFeedback(() -> Text.literal("No active raid within 256 blocks."), false);
		}

		return stopped > 0 ? 1 : 0;
	}

	private static int commandDisabled(ServerCommandSource source, String label) {
		source.sendFeedback(() -> Text.literal(label + " are disabled in config/crossed_nomad.json."), false);
		return 0;
	}

	private static String format(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}

	private static String formatTicks(long ticks) {
		if (ticks <= 0L) {
			return "ready";
		}

		long seconds = (ticks + 19L) / 20L;
		return (seconds / 60L) + "m " + (seconds % 60L) + "s";
	}
}
