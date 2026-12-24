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
	private long tickStarted;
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

	@Override
	public void onInitialize() {
		if (SCENARIO == null) { return; }
		ServerLifecycleEvents.SERVER_STARTED.register(this::begin);
		ServerTickEvents.START_SERVER_TICK.register(server -> this.tickStarted = System.nanoTime());
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Crossed crossed && this.player != null) {
				CrossedNomad.LOGGER.info("[Soak] tick {} {} died of {} at {} ({} blocks away){}", this.tick, crossed.getArchetype(), source.getName(),
						crossed.getBlockPos().toShortString(), (int) crossed.distanceTo(this.player), this.raiders.contains(crossed.getUuid()) ? " RAIDER" : "");
			}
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
		BlockPos spawn = world.getSpawnPos();
		put(world, spawn.getX(), spawn.getZ());
		this.home = this.player.getBlockPos();
		if (SCENARIO.contains("raid")) { buildCamp(world); }
		server.getTickManager().startSprint(TICKS + 200);
		CrossedNomad.LOGGER.info("[Soak] {} begins with population {}", SCENARIO, this.startPopulation);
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
		if (this.tick % 40 == 0) {
			this.player.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 200, 4, true, false));
			this.player.setHealth(20.0F);
			this.player.getHungerManager().add(20, 1.0F);
		}
		if (SCENARIO.contains("walk") && this.tick % 2 == 0) {
			double angle = this.tick * 0.12D / 700.0D;
			put(world, this.home.getX() + 700.0D * Math.cos(angle) - 700.0D, this.home.getZ() + 700.0D * Math.sin(angle));
		} else if (SCENARIO.contains("villages") && this.tick % 100 == 0) {
			visitNextVillage(world);
		}
		if (SCENARIO.contains("raid")) { watchRaid(world, director); }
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
