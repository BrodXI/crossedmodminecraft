package com.branrod.crossednomad.population;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;

/**
 * Opt-in soak of the living population on a real dedicated server with generated terrain: {@code gradlew
 * runPopulationSoak -Psoak=<scenario> [-Psoak.ticks=N] [-Psoak.seed=N]}. Does nothing in any other run. Numbers come
 * from a scripted player without a client, so they show that the machinery works, not how it feels to play.
 */
public final class PopulationSoak implements ModInitializer {
	private static final String SCENARIO = System.getProperty("crossed.soak");
	private static final int TICKS = Integer.getInteger("crossed.soak.ticks", 24000);

	private ServerPlayerEntity player;
	private EmbeddedChannel channel;
	private int tick;
	private volatile long tickStarted;
	private volatile boolean ticking;
	private long busy;
	private long worst;
	private int maxBodies;
	private int appeared;
	private int appearedInSight;
	private double closest = Double.MAX_VALUE;
	private int startPopulation;
	private String fault;
	private BlockPos home;
	private int raidSize;
	private double raidStart;
	private double raidClosest = Double.MAX_VALUE;
	private final Set<UUID> raiders = new HashSet<>();
	private int visited;
	private volatile Approach approach;
	private final ConstructionSoak construction = new ConstructionSoak();
	private final TierSoak tiers = new TierSoak();
	private final RoamSoak roam = new RoamSoak();
	private final SceneSoak scenes = new SceneSoak();
	private final java.util.List<ServerPlayerEntity> players = new java.util.ArrayList<>();
	private EmbeddedChannel otherChannel;
	private int approaches = Math.max(0, Integer.getInteger("crossed.soak.from", -1));
	private int arrived;
	private boolean placed;
	private int approachTicks;
	/** "x,z,bearing in degrees[,least number of them]": one chosen place and the side they come from, instead of the row of places. */
	private static final String AT = System.getProperty("crossed.soak.at", "");
	private final java.util.Map<String, Integer> slowIn = new java.util.concurrent.ConcurrentHashMap<>();
	private final java.util.List<Long> slowTicks = new java.util.ArrayList<>();
	private final java.util.SplittableRandom places = new java.util.SplittableRandom(11L);

	/** One band on its way to one place, set down 190 blocks from it. */
	private static final class Approach {
		UUID raid;
		UUID group;
		int since;
		int entered;
		int vanished;
		int mapped;
		final java.util.Map<UUID, net.minecraft.util.math.Vec3d> bodies = new java.util.HashMap<>();
		double closest = Double.MAX_VALUE;
		String last = "";
	}

	@Override
	public void onInitialize() {
		if (SCENARIO == null) { return; }
		ServerLifecycleEvents.SERVER_STARTED.register(this::begin);
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			this.tickStarted = System.nanoTime();
			this.ticking = true;
		});
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Crossed crossed && this.player != null) {
				CrossedNomad.LOGGER.info("[Soak] tick {} {} died of {} at {} ({} blocks away){}", this.tick, crossed.getArchetype(), source.getName(),
						crossed.getBlockPos().toShortString(), (int) crossed.distanceTo(this.player), this.raiders.contains(crossed.getUuid()) ? " RAIDER" : "");
			}
		});
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity == this.player && source.getAttacker() instanceof Crossed by) { this.tiers.struck(by); }
			return true;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof Crossed crossed && this.player != null && crossed.age == 0) { sawAppear(crossed); }
		});
	}

	private void begin(MinecraftServer server) {
		ServerWorld world = server.getOverworld();
		server.setDifficulty(Difficulty.NORMAL, true);
		if (SCENARIO.startsWith("off")) { ConfigManager.get().spawning.crossedSpawningEnabled = false; }
		this.startPopulation = PopulationDirector.get().state().population();
		var client = ConnectedClientData.createDefault(new GameProfile(new UUID(5L, 5L), "soak"), false);
		this.player = new ServerPlayerEntity(server, world, client.gameProfile(), client.syncedOptions());
		var connection = new ClientConnection(NetworkSide.SERVERBOUND);
		this.channel = new EmbeddedChannel(connection);
		server.getPlayerManager().onPlayerConnect(connection, this.player, client);
		this.player.changeGameMode(GameMode.SURVIVAL);
		this.players.add(this.player);
		if (SCENARIO.contains("two")) {
			var second = ConnectedClientData.createDefault(new GameProfile(new UUID(5L, 6L), "soak-two"), false);
			var other = new ServerPlayerEntity(server, world, second.gameProfile(), second.syncedOptions());
			var wire = new ClientConnection(NetworkSide.SERVERBOUND);
			this.otherChannel = new EmbeddedChannel(wire);
			server.getPlayerManager().onPlayerConnect(wire, other, second);
			other.changeGameMode(GameMode.SURVIVAL);
			this.players.add(other);
		}
		BlockPos spawn = world.getSpawnPos();
		put(world, spawn.getX(), spawn.getZ());
		this.home = this.player.getBlockPos();
		if (SCENARIO.contains("raid")) { buildCamp(world); }
		// A new world has hardly a band able to raid.
		if (SCENARIO.contains("approach")) { ConfigManager.get().progression.worldAgeOffsetDays = 90.0D; }
		// Nor one of Packs.
		if (SCENARIO.contains("roam")) { ConfigManager.get().progression.worldAgeOffsetDays = 30.0D; }
		server.getTickManager().startSprint(TICKS + 200);
		if (SCENARIO.contains("approach")) { watchSlowTicks(server.getThread()); }
		CrossedNomad.LOGGER.info("[Soak] {} begins with population {}", SCENARIO, this.startPopulation);
	}

	/** Whether the player could have seen that: how far off, how far from where they look, and with nothing in between. */
	private void sight(String what, ServerWorld world, net.minecraft.util.math.Vec3d feet) {
		net.minecraft.util.math.Vec3d head = feet.add(0.0D, 1.8D, 0.0D);
		net.minecraft.util.math.Vec3d eyes = this.player.getEyePos();
		double angle = Math.toDegrees(Math.acos(Math.max(-1.0D, Math.min(1.0D, this.player.getRotationVec(1.0F).dotProduct(head.subtract(eyes).normalize())))));
		boolean clear = HiddenGround.clear(world, this.player, eyes, head);
		double distance = head.distanceTo(eyes);
		CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] SIGHT %s %.0f blocks off, %.0f degrees from the view, %s%s", what, distance, angle,
				clear ? "clear" : "covered", clear && distance < 128.0D && angle < 60.0D ? " IN VIEW" : ""));
	}

	/** The surface round somebody who is falling, ~ for water. */
	private static void map(ServerWorld world, BlockPos middle) {
		for (int dz = -8; dz <= 8; dz++) {
			StringBuilder row = new StringBuilder();
			for (int dx = -12; dx <= 12; dx++) {
				BlockPos top = world.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, middle.add(dx, 0, dz)).down();
				row.append(String.format(Locale.ROOT, "%4d%s", top.getY(), world.getFluidState(top).isEmpty() ? " " : "~"));
			}
			CrossedNomad.LOGGER.info("[Soak] MAP {} {}", middle.getZ() + dz, row);
		}
	}

	/** Looks at what the server is doing whenever a tick takes longer than it should. */
	private void watchSlowTicks(Thread server) {
		Thread watcher = new Thread(() -> {
			while (server.isAlive()) {
				try { Thread.sleep(3L); } catch (InterruptedException exception) { return; }
				if (!this.ticking || this.approach == null || this.approach.entered == 0 || System.nanoTime() - this.tickStarted < 30_000_000L) { continue; }
				StringBuilder where = new StringBuilder();
				int named = 0;
				for (StackTraceElement frame : server.getStackTrace()) {
					if (!frame.getClassName().startsWith("com.branrod") || named >= 5) { continue; }
					where.append(frame.getFileName().replace(".java", "")).append('.').append(frame.getMethodName()).append(':').append(frame.getLineNumber()).append(" < ");
					named++;
				}
				this.slowIn.merge(named == 0 ? "not ours" : where.toString(), 1, Integer::sum);
			}
		}, "soak-watcher");
		watcher.setDaemon(true);
		watcher.start();
	}

	private void buildCamp(ServerWorld world) {
		int[][] spots = {{2, 0}, {2, 1}, {2, 2}, {-2, 0}};
		net.minecraft.block.Block[] things = {Blocks.CHEST, Blocks.FURNACE, Blocks.CRAFTING_TABLE, Blocks.TORCH};
		for (int i = 0; i < spots.length; i++) {
			BlockPos at = world.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, this.home.add(spots[i][0], 0, spots[i][1]));
			world.setBlockState(at, things[i].getDefaultState());
		}
	}

	private void put(ServerWorld world, double x, double z) {
		world.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
		int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
		this.player.refreshPositionAndAngles(x, y, z, this.tick * 0.9F % 360.0F, 0.0F);
		world.getChunkManager().updatePosition(this.player);
	}

	private void sawAppear(Crossed crossed) {
		this.appeared++;
		double distance = Math.sqrt(crossed.squaredDistanceTo(this.player));
		this.closest = Math.min(this.closest, distance);
		Vec3d toward = crossed.getEyePos().subtract(this.player.getEyePos()).normalize();
		if (distance < 128.0D && this.player.canSee(crossed) && this.player.getRotationVec(1.0F).dotProduct(toward) > 0.35D) {
			this.appearedInSight++;
			CrossedNomad.LOGGER.warn("[Soak] {} appeared in sight at {} blocks", crossed.getArchetype(), (int) distance);
		}
	}

	private void tick(MinecraftServer server) {
		if (this.player == null) { return; }
		long took = System.nanoTime() - this.tickStarted;
		ServerWorld world = server.getOverworld();
		PopulationDirector director = PopulationDirector.get();
		this.tick++;
		this.ticking = false;
		if (this.approach != null && this.approach.entered > 0) { this.slowTicks.add(took); }
		if (this.tick > 400) {
			this.busy += took;
			this.worst = Math.max(this.worst, took);
		}
		// Sprinting outruns world generation; wait for it, as a real server would have had time to do.
		if (this.tick % 5 == 0) {
			for (int[] way : new int[][] {{112, 0}, {-112, 0}, {0, 112}, {0, -112}}) {
				if (!world.shouldTickEntity(this.player.getBlockPos().add(way[0], 0, way[1]))) {
					try { Thread.sleep(60L); } catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
				}
			}
		}
		Object message;
		while ((message = this.channel.readOutbound()) != null) { ReferenceCountUtil.release(message); }
		while (this.otherChannel != null && (message = this.otherChannel.readOutbound()) != null) { ReferenceCountUtil.release(message); }
		if (this.tick % 40 == 0) {
			for (ServerPlayerEntity one : this.players) {
				one.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 200, 4, true, false));
				one.setHealth(20.0F);
				one.getHungerManager().add(20, 1.0F);
			}
		}
		if (SCENARIO.contains("walk") && this.tick % 2 == 0) {
			double angle = this.tick * 0.12D / 700.0D;
			put(world, this.home.getX() + 700.0D * Math.cos(angle) - 700.0D, this.home.getZ() + 700.0D * Math.sin(angle));
		} else if (SCENARIO.contains("villages") && this.tick % 100 == 0) {
			visitNextVillage(world);
		}
		if (SCENARIO.contains("construction")) { this.construction.tick(world, director, this.player, this.tick); }
		if (SCENARIO.contains("tiers") && !this.tiers.tick(world, director, this.player, this.tick, took)) { this.tick = Math.max(this.tick, TICKS); }
		if (SCENARIO.contains("roam")) { this.roam.tick(world, director, this.player, this.tick); }
		if (SCENARIO.contains("scenes")) { this.scenes.tick(world, director, this.players, (x, z) -> put(world, x, z)); }
		if (SCENARIO.contains("raid")) { watchRaid(world, director); }
		if (SCENARIO.contains("approach") && this.tick > 400) { watchApproach(world, director); }
		this.maxBodies = Math.max(this.maxBodies, director.bodyCount());
		if (this.tick % 20 == 0 && this.fault == null) { this.fault = check(world, director); }
		if (SCENARIO.contains("raid") && this.tick % 100 == 0 && this.tick >= 1000) {
			PopulationGroup group = this.raiders.stream().map(director.state()::groupOf).filter(java.util.Objects::nonNull).findFirst().orElse(null);
			CrossedNomad.LOGGER.info("[Soak] raid group {} at {} physical {}/{}", group == null ? "gone" : group.objective(),
					group == null ? -1 : (int) Math.sqrt(group.distanceSquared(this.player.getX(), this.player.getZ())),
					group == null ? 0 : group.physicalCount(), group == null ? 0 : group.size());
			Crossed lead = group == null ? null : director.body(group.leaderId());
			if (lead != null) {
				CrossedNomad.LOGGER.info("[Soak] raid leader {} wet {} idle {} roam {} target {} raid {} broken {} objective {} | {}", lead.getBlockPos().toShortString(),
						lead.isTouchingWater(), lead.getNavigation().isIdle(), lead.getRoamDestination(), lead.getTarget() != null, lead.getActiveRaidId() != null,
						lead.hasBrokenCohesion(), lead.getTraversalGoal().getObjective(), lead.getTerrainDebugSummary());
			}
		}
		if (this.tick % 1000 == 0) {
			double nearest = director.state().groups().stream()
					.mapToDouble(group -> Math.sqrt(group.distanceSquared(this.player.getX(), this.player.getZ()))).min().orElse(-1.0D);
			CrossedNomad.LOGGER.info("[Soak] tick {} at {} nearest group {} bodies {} chunks {}", this.tick, this.player.getBlockPos().toShortString(),
					(int) nearest, director.bodyCount(), world.getChunkManager().getLoadedChunkCount());
		}
		if (this.tick >= TICKS) {
			report(world, director);
			this.player = null;
			server.stop(false);
		}
	}

	private static String check(ServerWorld world, PopulationDirector director) {
		String fault = director.checkConsistency();
		if (fault != null) { return fault; }
		Set<UUID> seen = new HashSet<>();
		for (Entity entity : world.iterateEntities()) {
			if (entity instanceof Crossed crossed && crossed.isAlive()) {
				if (!seen.add(crossed.getUuid())) { return "two bodies of " + crossed.getUuid(); }
				if (crossed.getPopulationGeneration() >= 0 && director.body(crossed.getUuid()) != crossed) { return "unlinked body " + crossed.getUuid(); }
			}
		}
		return null;
	}

	private void visitNextVillage(ServerWorld world) {
		// Count the villagers before leaving; they are not loaded any more once the player has gone.
		int villagers = world.getEntitiesByType(EntityType.VILLAGER, this.player.getBoundingBox().expand(100.0D), Entity::isAlive).size();
		int golems = world.getEntitiesByType(EntityType.IRON_GOLEM, this.player.getBoundingBox().expand(100.0D), Entity::isAlive).size();
		if (villagers + golems > 0) {
			CrossedNomad.LOGGER.info("[Soak] VISIT {} villagers {} golems {} crossed {}", this.player.getBlockPos().toShortString(), villagers, golems,
					world.getEntitiesByClass(Crossed.class, this.player.getBoundingBox().expand(100.0D), Entity::isAlive).size());
		}
		// Straight out along a spiral of the village grid, 34 chunks to a cell.
		int n = this.visited++;
		int side = (int) Math.ceil((Math.sqrt(n + 1) - 1) / 2);
		int first = (2 * side - 1) * (2 * side - 1);
		int offset = side == 0 ? 0 : (n - first) % (8 * side);
		int leg = side == 0 ? 0 : offset / (2 * side);
		int along = side == 0 ? 0 : offset % (2 * side);
		int[] cell = switch (leg) {
			case 0 -> new int[] {side, -side + 1 + along};
			case 1 -> new int[] {side - 1 - along, side};
			case 2 -> new int[] {-side, side - 1 - along};
			default -> new int[] {-side + 1 + along, -side};
		};
		BlockPos centre = new BlockPos(cell[0] * 544 + 272, 64, cell[1] * 544 + 272);
		BlockPos found = world.locateStructure(net.minecraft.registry.tag.StructureTags.VILLAGE, centre, 1, false);
		if (found != null) { put(world, found.getX() + 8.0D, found.getZ() + 8.0D); }
	}

	private void watchRaid(ServerWorld world, PopulationDirector director) {
		if (this.tick == 600) {
			this.raidSize = director.orderRaidOn(this.player);
			for (PopulationRaid raid : director.state().raids()) {
				PopulationGroup group = director.state().group(raid.group());
				group.members().forEach(member -> this.raiders.add(member.id()));
				this.raidStart = Math.sqrt(group.distanceSquared(this.player.getX(), this.player.getZ()));
			}
		}
		if (this.tick % 20 == 0) {
			for (UUID id : this.raiders) {
				Crossed body = director.body(id);
				if (body != null) { this.raidClosest = Math.min(this.raidClosest, Math.sqrt(body.squaredDistanceTo(this.player))); }
			}
		}
	}

	/** Bands sent one after another to places all over the land. Only the start is arranged: how they get there is up to them. */
	private void watchApproach(ServerWorld world, PopulationDirector director) {
		if (this.approach == null) {
			// The land has to be there before anybody sets out, as it would be round somebody who lives here.
			if (this.tick % 20 != 0) { return; }
			for (int way = 0; this.placed && way < 12; way++) {
				BlockPos edge = this.player.getBlockPos().add((int) (Math.cos(way * 0.5236D) * 155.0D), 0, (int) (Math.sin(way * 0.5236D) * 155.0D));
				if (!world.shouldTickEntity(edge)) { return; }
			}
			if (this.placed) {
				this.placed = false;
				this.approach = nextApproach(world, director);
			} else {
				this.placed = nextPlace(world);
			}
			return;
		}
		Approach now = this.approach;
		PopulationGroup group = director.state().group(now.group);
		int took = this.tick - now.since;
		boolean over = group == null || !now.raid.equals(group.raidId());
		if (!over) {
			double distance = Math.sqrt(group.distanceSquared(this.player.getX(), this.player.getZ()));
			now.closest = Math.min(now.closest, distance);
			Crossed lead = director.body(group.leaderId());
			// The way starts where they come in. How long the land takes to load is not their doing.
			if (now.entered == 0 && lead != null) { now.entered = took; }
			if (!AT.isEmpty()) {
				// They look the way the band comes from, all the time.
				this.player.setYaw(Float.parseFloat(AT.split(",")[2]) - 90.0F);
				this.player.setHeadYaw(this.player.getYaw());
			}
			for (PopulationMember member : group.members()) {
				Crossed body = director.body(member.id());
				if (body != null && !now.bodies.containsKey(member.id())) { sight("comes in", world, body.getPos()); }
				net.minecraft.util.math.Vec3d before = body == null ? now.bodies.remove(member.id()) : now.bodies.put(member.id(), body.getPos());
				if (body == null && before != null) {
					now.vanished++;
					sight("goes out", world, before);
					CrossedNomad.LOGGER.info("[Soak] band {} at {}: {} out of the world at {}", this.approaches, took, member.tier(), BlockPos.ofFloored(before).toShortString());
				}
				if (body != null && before != null && before.y - body.getY() > 0.6D) {
					if (now.mapped++ % 40 == 0) { map(world, body.getBlockPos()); }
					CrossedNomad.LOGGER.info("[Soak] band {} at {}: {} falls at {} water {}", this.approaches, took, member.tier(), body.getBlockPos().toShortString(), body.isTouchingWater());
				}
			}
			if (took % 100 == 0) {
				now.last += String.format(Locale.ROOT, " %d:%d%s", took, (int) distance, lead == null ? "r" : lead.isTouchingWater() ? "w" : "");
				if (lead != null && took >= 600 && took % 200 == 0) {
					java.util.List<Crossed> with = group.members().stream().map(member -> director.body(member.id())).filter(java.util.Objects::nonNull).toList();
					StringBuilder band = new StringBuilder();
					for (Crossed body : with) {
						band.append(' ').append((int) body.distanceTo(lead)).append(body.isTouchingWater() ? "w" : "").append('/').append(body.getPersistedCohesionValue())
								.append(body.getHealth() < body.getMaxHealth() * 0.6F ? "hurt" : "");
					}
					CrossedNomad.LOGGER.info("[Soak] band {} at {}: {}/{} blocks from the leader/cohesion{} | {}", this.approaches, took, with.size(), group.size(), band,
							com.branrod.crossednomad.cohesion.CrewCohesionManager.getNearestDebugLines(this.player, 200).stream().filter(line -> line.startsWith("Last change")).findFirst().orElse(""));
				}
				if (!AT.isEmpty() && lead != null) {
					var path = lead.getNavigation().getCurrentPath();
					CrossedNomad.LOGGER.info("[Soak] lead at {}: {} ground {} wet {} to {} path {} {} velocity {} | {}", took, lead.getPos(), lead.isOnGround(), lead.isTouchingWater(),
							lead.getRoamDestination(), path == null ? "none" : path.getCurrentNodeIndex() + "/" + path.getLength() + " to " + path.getEnd().getBlockPos().toShortString(),
							path != null && !path.isFinished() ? path.getCurrentNodePos().toShortString() : "", lead.getVelocity(), lead.getTerrainDebugSummary());
				}
				if (lead != null && took >= 800 && took % 400 == 0) {
					CrossedNomad.LOGGER.info("[Soak] slow approach {}: {} on {} to {} target {} idle {} | {}", this.approaches, lead.getBlockPos().toShortString(),
							world.getBlockState(lead.getBlockPos().down()).getBlock(), lead.getRoamDestination(), lead.getTarget() == null ? null : lead.getTarget().getType(),
							lead.getNavigation().isIdle(), lead.getTerrainDebugSummary());
				}
			}
		}
		boolean there = now.closest <= 20.0D;
		if (!there && !over && took < (now.entered == 0 ? 6000 : now.entered + 4000)) { return; }
		if (there) {
			this.arrived++;
			this.approachTicks += took - now.entered;
		}
		CrossedNomad.LOGGER.info("[Soak] APPROACH {} to {} {} after {} closest {} |{}", this.approaches, this.player.getBlockPos().toShortString(),
				there ? "arrived" : over ? "GAVE UP" : "TOO SLOW", took - now.entered, (int) now.closest, now.last);
		java.util.List<Long> times = this.slowTicks.stream().sorted().toList();
		if (!times.isEmpty()) {
			CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] WAY %d left the world %d members now %d ticks mean %.1f p99 %.1f worst %.1f ms over50 %d", this.approaches, now.vanished,
					group == null ? 0 : group.size(), times.stream().mapToLong(Long::longValue).average().orElse(0.0D) / 1.0e6D, times.get(times.size() * 99 / 100) / 1.0e6D,
					times.get(times.size() - 1) / 1.0e6D, times.stream().filter(time -> time > 50_000_000L).count()));
		}
		this.slowIn.entrySet().stream().sorted((one, other) -> other.getValue() - one.getValue()).limit(12)
				.forEach(entry -> CrossedNomad.LOGGER.info("[Soak] SLOW {} {}", entry.getValue(), entry.getKey()));
		this.slowIn.clear();
		this.slowTicks.clear();
		if (!over) { director.engine().finishRaid(now.raid, PopulationRaid.Outcome.ABORTED); }
		if (Integer.getInteger("crossed.soak.from", -1) >= 0) { this.tick = Math.max(this.tick, TICKS - 1); }
		this.approach = null;
	}

	private boolean nextPlace(ServerWorld world) {
		double angle = this.approaches * 2.4D;
		double out = 250.0D * Math.sqrt(this.approaches);
		double x = this.home.getX() + Math.cos(angle) * out;
		double z = this.home.getZ() + Math.sin(angle) * out;
		if (!AT.isEmpty()) {
			x = Double.parseDouble(AT.split(",")[0]);
			z = Double.parseDouble(AT.split(",")[1]);
		}
		this.approaches++;
		if (new OverworldTerrain(world).suitability((int) x, (int) z) <= 0.0D) { return false; }
		put(world, x, z);
		if (this.player.isTouchingWater() || !world.getFluidState(this.player.getBlockPos().down()).isEmpty()) { return false; }
		return true;
	}

	private Approach nextApproach(ServerWorld world, PopulationDirector director) {
		OverworldTerrain land = new OverworldTerrain(world);
		double x = this.player.getX();
		double z = this.player.getZ();
		PopulationGroup band = director.state().groups().stream().filter(group -> group.intelligent() && !group.physical() && group.raidId() == null
				&& !group.foraging() && group.size() >= (AT.split(",").length > 3 ? Integer.parseInt(AT.split(",")[3]) : 5) && group.size() <= 16).min(java.util.Comparator.comparing(PopulationGroup::id)).orElse(null);
		if (band == null) {
			CrossedNomad.LOGGER.info("[Soak] no band for this");
			return null;
		}
		for (int attempt = 0; attempt < (AT.isEmpty() ? 12 : 60); attempt++) {
			double from = AT.isEmpty() ? this.places.nextDouble() * Math.PI * 2.0D : Math.toRadians(Double.parseDouble(AT.split(",")[2]) + attempt * 3);
			int startX = (int) (x + Math.cos(from) * 190.0D);
			int startZ = (int) (z + Math.sin(from) * 190.0D);
			if (land.suitability(startX, startZ) <= 0.0D) { continue; }
			director.engine().setPhysicalPosition(band, startX, startZ);
			band.members().forEach(member -> member.setPosition(startX, 64.0D, startZ));
			BlockPos at = this.player.getBlockPos();
			PopulationRaid raid = director.engine().orderRaid(band, this.player.getUuid(), at.getX(), at.getY(), at.getZ());
			if (raid == null) { return null; }
			Approach next = new Approach();
			next.raid = raid.id();
			next.group = band.id();
			next.since = this.tick;
			return next;
		}
		return null;
	}

	private void report(ServerWorld world, PopulationDirector director) {
		PopulationState state = director.state();
		int measured = Math.max(1, this.tick - 400);
		StringBuilder counters = new StringBuilder();
		for (Metric metric : Metric.values()) {
			if (state.metric(metric) > 0) { counters.append(metric).append('=').append(state.metric(metric)).append(' '); }
		}
		CrossedNomad.LOGGER.info(String.format(Locale.ROOT,
				"[Soak] RESULT %s ticks=%d meanTick=%.2fms worst=%.0fms population %d->%d groups=%d bodies=%d maxBodies=%d appeared=%d inSight=%d closest=%.0f fault=%s",
				SCENARIO, this.tick, this.busy / 1.0e6D / measured, this.worst / 1.0e6D, this.startPopulation, state.population(),
				state.groups().size(), director.bodyCount(), this.maxBodies, this.appeared, this.appearedInSight,
				this.appeared == 0 ? -1.0D : this.closest, this.fault));
		CrossedNomad.LOGGER.info("[Soak] METRICS {}", counters);
		java.util.Map<String, Integer> camps = new java.util.TreeMap<>();
		for (PopulationCamp camp : state.camps()) { camps.merge((camp.plan == null ? "no plan" : camp.plan.design()) + (camp.built() ? " built" : "") + (camp.abandoned() ? " deserted" : ""), 1, Integer::sum); }
		CrossedNomad.LOGGER.info("[Soak] CAMPS {}", camps);
		if (SCENARIO.contains("approach")) {
			CrossedNomad.LOGGER.info("[Soak] APPROACHES arrived={} meanTicks={}", this.arrived, this.approachTicks / Math.max(1, this.arrived));
		}
		if (SCENARIO.contains("raid")) {
			CrossedNomad.LOGGER.info("[Soak] RAID size={} startedAt={} closest={} engaged={} stillKnown={}", this.raidSize, (int) this.raidStart,
					(int) this.raidClosest, state.metric(Metric.RAIDS_ENGAGED), this.raiders.stream().filter(id -> state.groupOf(id) != null).count());
		}
		for (PopulationVillage village : state.villages()) {
			Box box = new Box(village.x() - village.radius(), -64, village.z() - village.radius(), village.x() + village.radius(), 320, village.z() + village.radius());
			CrossedNomad.LOGGER.info("[Soak] VILLAGE {} predates={} houses={} residents={} villagersNow={} zombieVillagersNow={}", village.state(),
					village.predatesUpdate(), village.houses(),
					state.groups().stream().filter(group -> village.id().equals(group.homeVillage())).mapToInt(PopulationGroup::size).sum(),
					world.getEntitiesByType(EntityType.VILLAGER, box, Entity::isAlive).size(),
					world.getEntitiesByType(EntityType.ZOMBIE_VILLAGER, box, entity -> entity.isAlive() && entity.isPersistent()).size());
		}
	}
}
