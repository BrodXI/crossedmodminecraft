package com.branrod.crossednomad.debug;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.network.DebugOverlayPayload;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.pressure.HuntingPartyManager;
import com.branrod.crossednomad.pressure.TraceManager;
import com.branrod.crossednomad.raid.CrossedRaidManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

public final class CrossedDebugManager {
	private static final int SYNC_INTERVAL_TICKS = 20;
	private static final int NEARBY_CROSSED_RANGE = 96;
	private static final int NEARBY_CROSSED_VERTICAL_RANGE = 64;
	private static final int RAID_DEBUG_RANGE = 256;
	private static final int GROUP_DEBUG_RANGE = 128;
	private static final int MAX_EVENTS = 24;
	private static final int MAX_PAYLOAD_EVENTS = 6;
	private static final int MAX_PAYLOAD_LINES = 18;

	private static final Set<UUID> ENABLED_PLAYERS = new HashSet<>();
	private static final Deque<String> EVENTS = new ArrayDeque<>();
	private static boolean registered;

	private CrossedDebugManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(CrossedDebugManager::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ENABLED_PLAYERS.remove(handler.player.getUuid()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	public static void clear() {
		ENABLED_PLAYERS.clear();
		EVENTS.clear();
	}

	public static boolean enable(ServerPlayerEntity player) {
		boolean changed = ENABLED_PLAYERS.add(player.getUuid());
		syncPlayer(player);
		return changed;
	}

	public static boolean disable(ServerPlayerEntity player) {
		boolean changed = ENABLED_PLAYERS.remove(player.getUuid());
		sendDisabled(player);
		return changed;
	}

	public static boolean toggle(ServerPlayerEntity player) {
		if (isEnabled(player)) {
			disable(player);
			return false;
		}

		enable(player);
		return true;
	}

	public static boolean isEnabled(ServerPlayerEntity player) {
		return ENABLED_PLAYERS.contains(player.getUuid());
	}

	public static int getEnabledViewerCount() {
		return ENABLED_PLAYERS.size();
	}

	public static void announce(ServerWorld world, String message) {
		announce(world.getServer(), message);
	}

	public static void announce(MinecraftServer server, String message) {
		if (server == null || message == null || message.isBlank()) {
			return;
		}

		String event = "[" + formatTicks(server.getOverworld().getTime()) + "] " + message;
		EVENTS.addLast(event);

		while (EVENTS.size() > MAX_EVENTS) {
			EVENTS.removeFirst();
		}

		Text text = Text.literal("[Crossed Debug] " + message);

		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			if (isEnabled(player)) {
				player.sendMessage(text, false);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTicks() % SYNC_INTERVAL_TICKS != 0 || ENABLED_PLAYERS.isEmpty()) {
			return;
		}

		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			if (isEnabled(player)) {
				syncPlayer(player);
			}
		}
	}

	private static void syncPlayer(ServerPlayerEntity player) {
		if (!ServerPlayNetworking.canSend(player, DebugOverlayPayload.ID)) {
			return;
		}

		ServerPlayNetworking.send(player, new DebugOverlayPayload(true, buildLines(player), recentEvents()));
	}

	private static void sendDisabled(ServerPlayerEntity player) {
		if (ServerPlayNetworking.canSend(player, DebugOverlayPayload.ID)) {
			ServerPlayNetworking.send(player, new DebugOverlayPayload(false, List.of(), List.of()));
		}
	}

	private static List<String> buildLines(ServerPlayerEntity player) {
		List<String> lines = new ArrayList<>(MAX_PAYLOAD_LINES);

		lines.add("Crossed Debug");
		lines.add("Trace " + format(TraceManager.getTrace(player)) + " " + TraceManager.getDangerLevel(player)
				+ " | Heat " + format(HeatManager.getHeat(player)) + " " + HeatManager.getHeatLevel(player).getLabel()
				+ " | Dist " + format(DisturbanceManager.getDisturbance(player)) + " " + DisturbanceManager.getDisturbanceLevel(player).getLabel());
		lines.add("Cooldowns: hunt " + HuntingPartyManager.getCooldownText(player) + " | raid " + CrossedRaidManager.getCooldownText(player));
		List<AbstractCrossedEntity> nearbyCrossed = getNearbyCrossed(player);
		lines.add(buildNearbyCrossedLine(nearbyCrossed));
		lines.addAll(buildNearestTerrainLines(player, nearbyCrossed));
		lines.addAll(CrossedRaidManager.getNearestOverlayLines(player, RAID_DEBUG_RANGE));
		lines.addAll(HuntingPartyManager.getNearestOverlayLines(player, GROUP_DEBUG_RANGE));
		lines.addAll(CrewCohesionManager.getNearestOverlayLines(player, GROUP_DEBUG_RANGE));

		if (lines.size() > MAX_PAYLOAD_LINES) {
			return List.copyOf(lines.subList(0, MAX_PAYLOAD_LINES));
		}

		return lines;
	}

	private static String buildNearbyCrossedLine(List<AbstractCrossedEntity> crossed) {
		int withTarget = 0;
		int traveling = 0;
		int organized = 0;
		int broken = 0;

		for (AbstractCrossedEntity entity : crossed) {
			LivingEntity target = entity.getTarget();

			if (target != null && target.isAlive() && !(target instanceof AbstractCrossedEntity)) {
				withTarget++;
			}

			if (entity.isTravelingToHuntingGoal()) {
				traveling++;
			}

			if (entity.isOrganizedForCohesion()) {
				organized++;
			}

			if (entity.hasBrokenCohesion()) {
				broken++;
			}
		}

		return "Nearby Crossed: " + crossed.size() + " | targets " + withTarget + " | travel " + traveling + " | org " + organized + " | broken " + broken;
	}

	private static List<String> buildNearestTerrainLines(
			ServerPlayerEntity player,
			List<AbstractCrossedEntity> crossed) {
		return crossed.stream()
				.sorted((left, right) -> Double.compare(left.squaredDistanceTo(player), right.squaredDistanceTo(player)))
				.limit(3)
				.map(entity -> "#" + entity.getId() + " "
						+ entity.getArchetype().name().toLowerCase(Locale.ROOT) + " "
						+ entity.getTerrainDebugSummary())
				.toList();
	}

	private static List<AbstractCrossedEntity> getNearbyCrossed(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		BlockPos pos = player.getBlockPos();
		double range = NEARBY_CROSSED_RANGE;
		double vertical = NEARBY_CROSSED_VERTICAL_RANGE;
		Box box = new Box(
				pos.getX() - range,
				pos.getY() - vertical,
				pos.getZ() - range,
				pos.getX() + range,
				pos.getY() + vertical,
				pos.getZ() + range);
		return world.getEntitiesByClass(AbstractCrossedEntity.class, box, AbstractCrossedEntity::isAlive);
	}

	private static List<String> recentEvents() {
		List<String> events = new ArrayList<>(Math.min(EVENTS.size(), MAX_PAYLOAD_EVENTS));
		Iterator<String> iterator = EVENTS.descendingIterator();

		while (iterator.hasNext() && events.size() < MAX_PAYLOAD_EVENTS) {
			events.add(iterator.next());
		}

		return events;
	}

	private static String format(double value) {
		return String.format(Locale.ROOT, "%.0f", value);
	}

	private static String formatTicks(long ticks) {
		long seconds = Math.max(0L, ticks) / 20L;
		return (seconds / 60L) + "m" + (seconds % 60L) + "s";
	}
}
