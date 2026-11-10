package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * A single short-lived movement timeline for each actively pursued server player.
 *
 * <p>The recorder is informational: it never starts navigation, loads chunks, changes
 * the world or grants any mob sight of a player. Callers must check their own
 * observation evidence before consuming a frame or a completed movement event.
 */
public final class PlayerMovementRecorderService {
	static final int FRAME_CAPACITY = 256;
	static final int EVENT_CAPACITY = 64;
	static final long EVENT_TTL = 600L;
	private static final long INTEREST_TTL = 100L;
	private static final int MAX_AIRBORNE_TICKS = 35;
	private static final double MAX_TRAVEL_PER_TICK = 1.5D;
	private static final double MAX_JUMP_HORIZONTAL_DISTANCE_SQUARED = 25.0D;
	/** Server-thread-only generation shared across track recreation as well as resets. */
	private static long nextTrackEpoch = 1L;
	private static final Map<MinecraftServer, Map<UUID, Track>> TRACKS = new IdentityHashMap<>();
	private static boolean registered;

	private PlayerMovementRecorderService() {}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(PlayerMovementRecorderService::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(TRACKS::remove);
	}

	static void watch(ServerPlayerEntity player) {
		if (player == null || player.isRemoved() || player.isSpectator() || player.isCreative()) {
			return;
		}
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		long tick = player.getServerWorld().getTime();
		TRACKS.computeIfAbsent(server, ignored -> new HashMap<>())
				.computeIfAbsent(player.getUuid(), ignored -> new Track())
				.lastInterest = tick;
	}

	/** Returns null when no current, same-instance, same-dimension recording exists. */
	static Track track(ServerPlayerEntity player) {
		if (player == null || player.getServer() == null || player.isCreative() || player.isSpectator()) {
			return null;
		}
		Map<UUID, Track> entries = TRACKS.get(player.getServer());
		if (entries == null) {
			return null;
		}
		Track result = entries.get(player.getUuid());
		return result != null && result.player == player
				&& dimension(player).equals(result.dimension) ? result : null;
	}

	private static void tick(MinecraftServer server) {
		Map<UUID, Track> entries = TRACKS.get(server);
		if (entries == null || entries.isEmpty()) {
			return;
		}
		entries.entrySet().removeIf(entry -> {
			UUID uuid = entry.getKey();
			Track track = entry.getValue();
			ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
			if (player == null || player.isRemoved() || player.isSpectator() || player.isCreative()) {
				return true;
			}
			long tick = player.getServerWorld().getTime();
			if (tick - track.lastInterest > INTEREST_TTL || tick < track.lastInterest) {
				return true;
			}
			track.sample(player, tick);
			return false;
		});
	}

	private static String dimension(ServerPlayerEntity player) {
		return player.getServerWorld().getRegistryKey().getValue().toString();
	}

	enum Kind { POWERED_JUMP, SUPPORTED_DROP, UNSAFE_FALL, TURN, SPRINT_SEGMENT, CLIMB, DISCONTINUITY }

	record Frame(long tick, Vec3d pos, BlockPos feet, boolean onGround, boolean sprinting,
			boolean sneaking, boolean climbing, boolean swimming, boolean gliding,
			boolean riding, Vec3d velocity) { }

	record Event(Kind kind, long epoch, long startTick, long endTick,
			BlockPos launch, BlockPos landing, double peakY, double horizontalDistanceSquared,
			int verticalDelta) { }

	static final class Track {
		private final Frame[] frames = new Frame[FRAME_CAPACITY];
		private final Event[] events = new Event[EVENT_CAPACITY];
		private Object player;
		private String dimension;
		private long epoch = nextTrackEpoch++;
		private long lastInterest = Long.MIN_VALUE;
		private long lastTick = Long.MIN_VALUE;
		private int frameNext;
		private int frameCount;
		private int eventNext;
		private int eventCount;
		private int samples;
		private boolean airborne;
		private Frame launch;
		private double peakY;
		private long climbStart = Long.MIN_VALUE;
		private Frame climbLaunch;

		long epoch() { return this.epoch; }
		long lastTick() { return this.lastTick; }
		int frameCount() { return this.frameCount; }
		int eventCount() { return this.eventCount; }
		int sampleCount() { return this.samples; }
		String dimension() { return this.dimension; }

		Frame newestFrame() {
			return this.frameCount == 0 ? null
					: this.frames[(this.frameNext - 1 + FRAME_CAPACITY) % FRAME_CAPACITY];
		}

		/** Oldest and newest must be authorized separately by the consuming mob. */
		List<Frame> frames(long fromTick, long toTick, int limit) {
			int count = Math.min(Math.max(0, limit), FRAME_CAPACITY);
			if (count == 0) {
				return List.of();
			}
			List<Frame> result = new ArrayList<>(count);
			for (int offset = Math.min(this.frameCount, FRAME_CAPACITY) - 1; offset >= 0; offset--) {
				Frame frame = this.frames[(this.frameNext - 1 - offset + FRAME_CAPACITY) % FRAME_CAPACITY];
				if (frame != null && frame.tick() >= fromTick && frame.tick() <= toTick) {
					result.add(frame);
					if (result.size() >= count) {
						break;
					}
				}
			}
			return List.copyOf(result);
		}

		/** Newest qualifying events first. No read is permission to execute that event. */
		List<Event> events(long now, Kind kind, int limit) {
			int count = Math.min(Math.max(0, limit), EVENT_CAPACITY);
			List<Event> result = new ArrayList<>(count);
			if (count == 0) {
				return List.of();
			}
			for (int offset = 0; offset < this.eventCount && result.size() < count; offset++) {
				Event event = this.events[(this.eventNext - 1 - offset + EVENT_CAPACITY) % EVENT_CAPACITY];
				if (event != null && event.epoch() == this.epoch
						&& event.kind() == kind && now >= event.endTick()
						&& now - event.endTick() <= EVENT_TTL) {
					result.add(event);
				}
			}
			return List.copyOf(result);
		}

		void sample(ServerPlayerEntity player, long tick) {
			if (player == null) {
				return;
			}
			String newDimension = PlayerMovementRecorderService.dimension(player);
			Vec3d pos = player.getPos();
			Frame frame = new Frame(tick, pos, player.getBlockPos().toImmutable(),
					player.isOnGround(), player.isSprinting(), player.isSneaking(), player.isClimbing(),
					player.isSwimming(), player.isFallFlying(), player.hasVehicle(), player.getVelocity());
			accept(player, newDimension, frame);
		}

		/** Package-private pure input boundary for deterministic JUnit motion traces. */
		void accept(Object sourcePlayer, String newDimension, Frame frame) {
			if (frame == null || newDimension == null) {
				return;
			}
			// Same-tick duplicate is harmless only for the same player/session/dimension.
			// A tick clock rollback is a discontinuity, never proof of a prior jump.
			if (frame.tick() == this.lastTick
					&& sourcePlayer == this.player && newDimension.equals(this.dimension)) {
				return;
			}
			long tick = frame.tick();
			Vec3d pos = frame.pos();
			Frame previous = newestFrame();
			boolean discontinuity = (this.player != null && this.player != sourcePlayer)
					|| (this.dimension != null && !this.dimension.equals(newDimension))
					|| (this.lastTick != Long.MIN_VALUE && tick != this.lastTick + 1L)
					|| (previous != null && pos.squaredDistanceTo(previous.pos())
							> MAX_TRAVEL_PER_TICK * MAX_TRAVEL_PER_TICK);
			if (discontinuity) {
				resetTimeline();
				previous = null;
			}
			this.player = sourcePlayer;
			this.dimension = newDimension;
			if (previous != null) {
				classify(previous, frame);
			}
			this.frames[this.frameNext] = frame;
			this.frameNext = (this.frameNext + 1) % FRAME_CAPACITY;
			this.frameCount = Math.min(FRAME_CAPACITY, this.frameCount + 1);
			this.lastTick = tick;
			this.samples++;
		}

		private void classify(Frame previous, Frame current) {
			if (previous.riding() || current.riding() || previous.swimming() || current.swimming()
					|| previous.gliding() || current.gliding()) {
				this.airborne = false;
				this.launch = null;
				this.climbStart = Long.MIN_VALUE;
				this.climbLaunch = null;
				return;
			}
			if (previous.onGround() && !current.onGround() && !current.climbing()) {
				this.airborne = true;
				this.launch = previous;
				this.peakY = Math.max(previous.pos().y, current.pos().y);
			} else if (this.airborne && this.launch != null) {
				this.peakY = Math.max(this.peakY, current.pos().y);
				if (current.onGround()) {
					double dx = current.pos().x - this.launch.pos().x;
					double dz = current.pos().z - this.launch.pos().z;
					double horizontal = dx * dx + dz * dz;
					int vertical = current.feet().getY() - this.launch.feet().getY();
					boolean jumpLike = this.peakY - this.launch.pos().y >= 0.20D
								&& horizontal >= 0.75D * 0.75D
								&& horizontal <= MAX_JUMP_HORIZONTAL_DISTANCE_SQUARED
								&& current.tick() - this.launch.tick() <= 30L
								&& vertical >= -2 && vertical <= 1;
					Kind kind = jumpLike ? Kind.POWERED_JUMP
							: vertical < -2 ? Kind.UNSAFE_FALL
							: vertical < 0 ? Kind.SUPPORTED_DROP : null;
					if (kind != null) {
						add(new Event(kind, this.epoch, this.launch.tick(), current.tick(),
								this.launch.feet(), current.feet(), this.peakY, horizontal, vertical));
					}
					this.airborne = false;
					this.launch = null;
				} else if (current.tick() - this.launch.tick() > MAX_AIRBORNE_TICKS) {
					add(new Event(Kind.UNSAFE_FALL, this.epoch, this.launch.tick(), current.tick(),
							this.launch.feet(), current.feet(), this.peakY, 0.0D, 0));
					this.airborne = false;
					this.launch = null;
				}
			}
			if (previous.sprinting() != current.sprinting()) {
				add(new Event(Kind.SPRINT_SEGMENT, this.epoch, previous.tick(), current.tick(),
						previous.feet(), current.feet(), current.pos().y, 0.0D, 0));
			}
			Vec3d earlier = previous.velocity();
			Vec3d later = current.velocity();
			double priorHorizontal = Math.hypot(earlier.x, earlier.z);
			double nextHorizontal = Math.hypot(later.x, later.z);
			if (priorHorizontal >= 0.08D && nextHorizontal >= 0.08D
					&& (earlier.x * later.x + earlier.z * later.z) / (priorHorizontal * nextHorizontal) < 0.2D) {
				add(new Event(Kind.TURN, this.epoch, previous.tick(), current.tick(),
						previous.feet(), current.feet(), current.pos().y, 0.0D, 0));
			}
			if (!previous.climbing() && current.climbing()) {
				this.climbStart = current.tick();
				this.climbLaunch = current;
			} else if (previous.climbing() && !current.climbing()
					&& this.climbStart != Long.MIN_VALUE && this.climbLaunch != null) {
				add(new Event(Kind.CLIMB, this.epoch, this.climbStart, current.tick(),
						this.climbLaunch.feet(), current.feet(), current.pos().y, 0.0D,
						current.feet().getY() - this.climbLaunch.feet().getY()));
				this.climbStart = Long.MIN_VALUE;
				this.climbLaunch = null;
			}
		}

		private void add(Event event) {
			this.events[this.eventNext] = event;
			this.eventNext = (this.eventNext + 1) % EVENT_CAPACITY;
			this.eventCount = Math.min(EVENT_CAPACITY, this.eventCount + 1);
		}

		private void resetTimeline() {
			this.epoch = nextTrackEpoch++;
			java.util.Arrays.fill(this.frames, null);
			java.util.Arrays.fill(this.events, null);
			this.frameNext = this.frameCount = this.eventNext = this.eventCount = 0;
			this.airborne = false;
			this.launch = null;
			this.peakY = Double.NEGATIVE_INFINITY;
			this.climbStart = Long.MIN_VALUE;
			this.climbLaunch = null;
		}
	}
}
