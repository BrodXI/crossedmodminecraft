package com.branrod.crossednomad.command;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.pressure.HuntingPartyCooldowns;
import com.branrod.crossednomad.pressure.HuntingPartyManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.pressure.TraceManager;
import com.branrod.crossednomad.pressure.TraceResidueManager;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;

public final class CrossedNomadCommands {
	private CrossedNomadCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> registerCommands(dispatcher));
	}

	private static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("crossednomad")
				.then(CommandManager.literal("pressure")
						.executes(context -> executePressure(context.getSource())))
				.then(CommandManager.literal("area")
						.requires(source -> source.hasPermissionLevel(2))
						.executes(context -> executeArea(context.getSource())))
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
				.then(CommandManager.literal("hunt")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("spawn")
								.executes(context -> executeHuntSpawn(context.getSource())))
						.then(CommandManager.literal("cooldown")
								.executes(context -> executeHuntCooldown(context.getSource())))
						.then(CommandManager.literal("clearcooldown")
								.executes(context -> executeHuntClearCooldown(context.getSource()))))
				.then(MarkCommands.create())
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
								.executes(context -> executeCrewInfo(context.getSource()))))
				.then(CommandManager.literal("raid")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("start")
								.executes(context -> executeRaidStart(context.getSource())))
						.then(CommandManager.literal("status")
								.executes(context -> executeRaidStatus(context.getSource())))
						.then(CommandManager.literal("stop")
								.executes(context -> executeRaidStop(context.getSource()))))
				.then(CommandManager.literal("heat")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("get")
								.executes(context -> executeHeatGet(context.getSource())))
						.then(CommandManager.literal("set")
								.then(CommandManager.argument("amount", DoubleArgumentType.doubleArg(0.0D, PressureSettings.getMaxHeat()))
										.executes(context -> executeHeatSet(context.getSource(), DoubleArgumentType.getDouble(context, "amount")))))
						.then(CommandManager.literal("add")
								.then(CommandManager.argument("amount", DoubleArgumentType.doubleArg(0.0D, PressureSettings.getMaxHeat()))
										.executes(context -> executeHeatAdd(context.getSource(), DoubleArgumentType.getDouble(context, "amount")))))
						.then(CommandManager.literal("clear")
								.executes(context -> executeHeatClear(context.getSource()))))
				.then(CommandManager.literal("disturbance")
						.requires(source -> source.hasPermissionLevel(2))
						.then(CommandManager.literal("get")
								.executes(context -> executeDisturbanceGet(context.getSource())))
						.then(CommandManager.literal("set")
								.then(CommandManager.argument("amount", DoubleArgumentType.doubleArg(0.0D, PressureSettings.getMaxDisturbance()))
										.executes(context -> executeDisturbanceSet(context.getSource(), DoubleArgumentType.getDouble(context, "amount")))))
						.then(CommandManager.literal("add")
								.then(CommandManager.argument("amount", DoubleArgumentType.doubleArg(0.0D, PressureSettings.getMaxDisturbance()))
										.executes(context -> executeDisturbanceAdd(context.getSource(), DoubleArgumentType.getDouble(context, "amount")))))
						.then(CommandManager.literal("clear")
								.executes(context -> executeDisturbanceClear(context.getSource())))));
	}

	private static int executePressure(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		HuntingPartyCooldowns huntCooldowns = HuntingPartyManager.getCooldowns(player);

		source.sendFeedback(() -> Text.literal("Crossed Nomad Pressure"), false);
		source.sendFeedback(() -> Text.literal("Trace: " + format(TraceManager.getTrace(player)) + "/" + format(PressureSettings.getMaxTrace()) + " (" + TraceManager.getDangerLevel(player) + ")"), false);
		source.sendFeedback(() -> Text.literal("Current chunk Heat: " + format(HeatManager.getHeat(player)) + "/" + format(PressureSettings.getMaxHeat()) + " (" + HeatManager.getHeatLevel(player).getLabel() + ")"), false);
		source.sendFeedback(() -> Text.literal("Current chunk Disturbance: " + format(DisturbanceManager.getDisturbance(player)) + "/" + format(PressureSettings.getMaxDisturbance()) + " (" + DisturbanceManager.getDisturbanceLevel(player).getLabel() + ")"), false);
		source.sendFeedback(() -> Text.literal("Hunting party cooldown: " + huntCooldowns.getFormattedRemaining()), false);
		source.sendFeedback(() -> Text.literal("Raid cooldown: " + CrossedRaidManager.getCooldownText(player)), false);
		CrossedRaidManager.getNearbyRaidPressureLine(player)
				.ifPresent(line -> source.sendFeedback(() -> Text.literal(line), false));

		return 1;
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

	private static int executeArea(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = player.getServerWorld();
		ChunkPos center = player.getChunkPos();
		int radius = PressureSettings.getAreaDebugRadius();
		int shown = 0;

		source.sendFeedback(() -> Text.literal("Crossed Nomad Area around chunk [" + center.x + ", " + center.z + "] radius " + radius), false);

		for (int dz = -radius; dz <= radius; dz++) {
			for (int dx = -radius; dx <= radius; dx++) {
				ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);
				double heat = HeatManager.getHeat(world, chunk);
				double disturbance = DisturbanceManager.getDisturbance(world, chunk);
				double traceResidue = TraceResidueManager.getResidue(world, chunk);

				if ((dx != 0 || dz != 0) && heat < 0.05D && disturbance < 0.05D && traceResidue < 0.05D) {
					continue;
				}

				int offsetX = dx;
				int offsetZ = dz;
				double shownHeat = heat;
				double shownDisturbance = disturbance;
				double shownTraceResidue = traceResidue;
				shown++;
				source.sendFeedback(() -> Text.literal(
						"[" + signed(offsetX) + ", " + signed(offsetZ) + "] Heat "
								+ format(shownHeat)
								+ " | Disturbance "
								+ format(shownDisturbance)
								+ " | Trace residue "
								+ format(shownTraceResidue)), false);
			}
		}

		if (shown == 0) {
			source.sendFeedback(() -> Text.literal("No nearby pressure values."), false);
		}

		return 1;
	}

	private static int executeHuntSpawn(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugHuntCommandsEnabled()) {
			return commandDisabled(source, "Hunt debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		int spawned = HuntingPartyManager.spawnDebugParty(player);

		if (spawned > 0) {
			source.sendFeedback(() -> Text.literal("Spawned hunting party members: " + spawned), true);
		} else {
			source.sendFeedback(() -> Text.literal("No hunting party spawned. Check difficulty, mob spawning, cooldown, and nearby valid spawn space."), false);
		}

		return spawned > 0 ? 1 : 0;
	}

	private static int executeHuntCooldown(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugHuntCommandsEnabled()) {
			return commandDisabled(source, "Hunt debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		HuntingPartyCooldowns cooldowns = HuntingPartyManager.getCooldowns(player);

		source.sendFeedback(() -> Text.literal(
				"Hunting party cooldown: "
						+ cooldowns.getFormattedRemaining()
						+ " (area "
						+ formatTicks(cooldowns.getAreaRemainingTicks())
						+ ", player "
						+ formatTicks(cooldowns.getPlayerRemainingTicks())
						+ ")"), false);

		return 1;
	}

	private static int executeHuntClearCooldown(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugHuntCommandsEnabled()) {
			return commandDisabled(source, "Hunt debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		HuntingPartyManager.clearCooldown(player);

		source.sendFeedback(() -> Text.literal("Cleared hunting party cooldown for this player and nearby area."), true);

		return 1;
	}

	private static int executeRaidStart(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugRaidCommandsEnabled()) {
			return commandDisabled(source, "Raid debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		int spawned = CrossedRaidManager.spawnDebugRaid(player);

		if (spawned > 0) {
			source.sendFeedback(() -> Text.literal("Spawned raid members: " + spawned), true);
		} else {
			source.sendFeedback(() -> Text.literal("No raid spawned. Check difficulty, mob spawning, active raid limit, and nearby valid spawn space."), false);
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

	private static int executeHeatGet(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();

		source.sendFeedback(() -> Text.literal("Current chunk Heat: " + format(HeatManager.getHeat(player)) + "/" + format(PressureSettings.getMaxHeat()) + " (" + HeatManager.getHeatLevel(player).getLabel() + ")"), false);

		return 1;
	}

	private static int executeHeatSet(ServerCommandSource source, double amount) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		HeatManager.setHeat(player, amount);

		source.sendFeedback(() -> Text.literal("Set current chunk Heat to " + format(HeatManager.getHeat(player)) + "/" + format(PressureSettings.getMaxHeat()) + " (" + HeatManager.getHeatLevel(player).getLabel() + ")"), true);

		return 1;
	}

	private static int executeHeatAdd(ServerCommandSource source, double amount) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		HeatManager.addHeat(player, amount);

		source.sendFeedback(() -> Text.literal("Current chunk Heat: " + format(HeatManager.getHeat(player)) + "/" + format(PressureSettings.getMaxHeat()) + " (" + HeatManager.getHeatLevel(player).getLabel() + ")"), true);

		return 1;
	}

	private static int executeHeatClear(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		HeatManager.clearHeat(player);

		source.sendFeedback(() -> Text.literal("Cleared current chunk Heat."), true);

		return 1;
	}

	private static int executeDisturbanceGet(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();

		source.sendFeedback(() -> Text.literal("Current chunk Disturbance: " + format(DisturbanceManager.getDisturbance(player)) + "/" + format(PressureSettings.getMaxDisturbance()) + " (" + DisturbanceManager.getDisturbanceLevel(player).getLabel() + ")"), false);

		return 1;
	}

	private static int executeDisturbanceSet(ServerCommandSource source, double amount) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		DisturbanceManager.setDisturbance(player, amount);

		source.sendFeedback(() -> Text.literal("Set current chunk Disturbance to " + format(DisturbanceManager.getDisturbance(player)) + "/" + format(PressureSettings.getMaxDisturbance()) + " (" + DisturbanceManager.getDisturbanceLevel(player).getLabel() + ")"), true);

		return 1;
	}

	private static int executeDisturbanceAdd(ServerCommandSource source, double amount) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		DisturbanceManager.addDisturbance(player, amount);

		source.sendFeedback(() -> Text.literal("Current chunk Disturbance: " + format(DisturbanceManager.getDisturbance(player)) + "/" + format(PressureSettings.getMaxDisturbance()) + " (" + DisturbanceManager.getDisturbanceLevel(player).getLabel() + ")"), true);

		return 1;
	}

	private static int executeDisturbanceClear(ServerCommandSource source) throws CommandSyntaxException {
		if (!PressureSettings.areDebugPressureCommandsEnabled()) {
			return commandDisabled(source, "Pressure debug commands");
		}

		ServerPlayerEntity player = source.getPlayerOrThrow();
		DisturbanceManager.clearDisturbance(player);

		source.sendFeedback(() -> Text.literal("Cleared current chunk Disturbance."), true);

		return 1;
	}

	private static int commandDisabled(ServerCommandSource source, String label) {
		source.sendFeedback(() -> Text.literal(label + " are disabled in config/crossed_nomad.json."), false);
		return 0;
	}

	private static String signed(int value) {
		return value >= 0 ? "+" + value : Integer.toString(value);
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
