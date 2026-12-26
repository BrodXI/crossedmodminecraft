package com.branrod.crossednomad.population;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.mixin.SinglePoolElementAccessor;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.StructureTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.PoolStructurePiece;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.structure.pool.SinglePoolElement;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.village.VillagerType;
import net.minecraft.world.chunk.WorldChunk;

/** Keeps the village records in step with the villages that are really there. */
final class VillageWatcher {
	private static final int VERTICAL_REACH = 40;

	private record Found(StructureStart start, boolean generatedNow) {
	}

	private final ServerWorld world;
	private final PopulationEngine engine;
	private final Deque<Found> found = new ArrayDeque<>();

	VillageWatcher(ServerWorld world, PopulationEngine engine) {
		this.world = world;
		this.engine = engine;
	}

	void chunkArrived(WorldChunk chunk, boolean generatedNow) {
		if (chunk.getStructureStarts().isEmpty()) { return; }
		var structures = this.world.getRegistryManager().get(RegistryKeys.STRUCTURE);
		chunk.getStructureStarts().forEach((structure, start) -> {
			if (start.hasChildren() && structures.getEntry(structure).isIn(StructureTags.VILLAGE)) {
				this.found.add(new Found(start, generatedNow));
			}
		});
	}

	void registerFound() {
		// A new chunk is announced both as generated and as loaded, in either order.
		Set<ChunkPos> fresh = new HashSet<>();
		for (Found next : this.found) {
			if (next.generatedNow()) { fresh.add(next.start().getPos()); }
		}
		Found next;
		while ((next = this.found.poll()) != null) { register(next.start(), fresh.contains(next.start().getPos())); }
	}

	PopulationVillage register(StructureStart start, boolean generatedNow) {
		ChunkPos chunk = start.getPos();
		UUID id = UUID.nameUUIDFromBytes(("village:" + chunk.x + ":" + chunk.z).getBytes(java.nio.charset.StandardCharsets.UTF_8));
		PopulationVillage known = this.engine.state().village(id);
		if (known != null) { return known; }
		BlockPos centre = start.getChildren().get(0).getBoundingBox().getCenter();
		BlockBox box = start.getBoundingBox();
		int radius = Math.max(24, Math.min(112, Math.max(Math.max(box.getMaxX() - centre.getX(), centre.getX() - box.getMinX()),
				Math.max(box.getMaxZ() - centre.getZ(), centre.getZ() - box.getMinZ()))));
		return this.engine.registerVillage(id, centre.getX(), centre.getY(), centre.getZ(), radius, houses(start),
				isAbandoned(start), !generatedNow);
	}

	static int houses(StructureStart start) {
		int houses = 0;
		for (StructurePiece piece : start.getChildren()) {
			if (path(piece).contains("/houses/")) { houses++; }
		}
		return houses;
	}

	static boolean isAbandoned(StructureStart start) {
		return path(start.getChildren().get(0)).contains("/zombie/");
	}

	private static String path(StructurePiece piece) {
		return piece instanceof PoolStructurePiece pool && pool.getPoolElement() instanceof SinglePoolElement element
				? ((SinglePoolElementAccessor) element).crossednomad$getLocation().left().map(id -> id.getPath()).orElse("") : "";
	}

	/** Chunks whose villagers fell while nobody was there are emptied as soon as they load again. */
	void clearFallen() {
		for (PopulationVillage village : this.engine.state().villages()) {
			if (village.fallenChunks().isEmpty()) { continue; }
			village.fallenChunks().removeIf(key -> {
				if (!this.world.isChunkLoaded(key)) { return false; }
				ChunkPos chunk = new ChunkPos(key);
				Box box = new Box(chunk.getStartX(), this.world.getBottomY(), chunk.getStartZ(),
						chunk.getEndX() + 1.0D, this.world.getTopY(), chunk.getEndZ() + 1.0D);
				for (LivingEntity lost : this.world.getEntitiesByClass(LivingEntity.class, box, entity -> !entity.hasCustomName()
						&& (entity instanceof VillagerEntity || entity instanceof IronGolemEntity golem && !golem.isPlayerCreated()))) {
					lost.discard();
				}
				return true;
			});
		}
	}

	void census() {
		for (PopulationVillage village : new ArrayList<>(this.engine.state().villages())) {
			if (!fullyLoaded(village)) { continue; }
			Box box = new Box(village.x() - village.radius(), village.y() - VERTICAL_REACH, village.z() - village.radius(),
					village.x() + village.radius(), village.y() + VERTICAL_REACH, village.z() + village.radius());
			if (village.settlersPending() > 0) { settle(village); }
			this.engine.census(village,
					this.world.getEntitiesByClass(VillagerEntity.class, box, LivingEntity::isAlive).size() + village.settlersPending(),
					this.world.getEntitiesByClass(IronGolemEntity.class, box, LivingEntity::isAlive).size(),
					this.world.getEntitiesByClass(Crossed.class, box, LivingEntity::isAlive).size());
		}
	}

	/** Counting half a village would look like half of it had died. */
	private boolean fullyLoaded(PopulationVillage village) {
		if (!this.world.shouldTickEntity(new BlockPos(village.x(), village.y(), village.z()))) { return false; }
		for (int cx = village.x() - village.radius() >> 4; cx <= village.x() + village.radius() >> 4; cx++) {
			for (int cz = village.z() - village.radius() >> 4; cz <= village.z() + village.radius() >> 4; cz++) {
				if (!this.world.isChunkLoaded(ChunkPos.toLong(cx, cz))) { return false; }
			}
		}
		return true;
	}

	/** Refugees who moved in while the village was unwatched. */
	private void settle(PopulationVillage village) {
		List<BlockPos> spots = new ArrayList<>();
		for (int attempt = 0; attempt < 60 && spots.size() < village.settlersPending(); attempt++) {
			int reach = Math.max(8, village.radius() / 2);
			BlockPos spot = HiddenGround.at(this.world, village.x() + this.world.getRandom().nextBetween(-reach, reach),
					village.z() + this.world.getRandom().nextBetween(-reach, reach));
			if (spot != null && HiddenGround.unseen(this.world, spot, 24.0D)) { spots.add(spot); }
		}
		if (spots.size() < village.settlersPending()) { return; }
		for (BlockPos spot : spots) {
			VillagerEntity settler = EntityType.VILLAGER.create(this.world);
			if (settler == null) { continue; }
			settler.refreshPositionAndAngles(spot, 0.0F, 0.0F);
			settler.initialize(this.world, this.world.getLocalDifficulty(spot), SpawnReason.EVENT, null);
			settler.setVillagerData(settler.getVillagerData().withType(VillagerType.forBiome(this.world.getBiome(spot))));
			this.world.spawnEntity(settler);
		}
		this.engine.settlersArrived(village);
	}
}
