package com.branrod.crossednomad.population;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.settlement.Settlement;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;

/**
 * Follows bands without a camp on their everyday way, one after another, and writes down once a second where everybody is.
 * The onlooker is in creative mode, so nobody has a reason to do anything but what they would do anyway. The table goes
 * to {@code roam.csv} in the run directory; {@code tools/roam/measure.py} makes sense of it.
 */
final class RoamSoak {
	/** How long one band is followed. */
	private static final int EACH = Integer.getInteger("crossed.soak.each", 12000);
	/** The bands are filled up to so many. */
	private static final int PEOPLE = Integer.getInteger("crossed.soak.people", 3);
	/** Bands behind a Hunter or a Named, with a camp or without, sent from place to place, instead of those nobody leads. */
	private static final boolean LED = Boolean.getBoolean("crossed.soak.led");
	private static final double BEHIND = 40.0D;
	/** Nobody walks into the world close to somebody who might see it. */
	private static final double WAITING = 100.0D;
	private PrintWriter out;
	private UUID band;
	private int since;
	private final Set<UUID> done = new HashSet<>();

	void tick(ServerWorld world, PopulationDirector director, ServerPlayerEntity player, int tick) {
		if (tick % 20 != 0 || tick < 400) { return; }
		if (this.out == null) {
			try { this.out = new PrintWriter(Files.newBufferedWriter(Path.of("roam.csv"))); } catch (IOException exception) { throw new IllegalStateException(exception); }
			this.out.println("tick,group,size,objective,left,id,leader,x,y,z,wet,target,roamX,roamZ,kind,camp,tier,doing,food");
			player.changeGameMode(GameMode.CREATIVE);
		}
		PopulationGroup group = director.state().group(this.band);
		if (group == null || tick - this.since >= EACH) {
			group = director.state().groups().stream()
					.filter(one -> !this.done.contains(one.id()) && one.size() >= 3 && one.size() <= Math.max(9, PEOPLE) && !one.foraging() && one.parent() == null && one.homeVillage() == null && one.raidId() == null
							&& (LED ? one.settlement() != Settlement.ENCAMPMENT : one.settlement() == Settlement.ENCAMPMENT && director.engine().campOf(one) == null))
					.min(Comparator.comparingDouble(one -> one.distanceSquared(player.getX(), player.getZ()))).orElse(null);
			if (group == null) { return; }
			// So large a band is rare. The nearest one gets company.
			java.util.SplittableRandom random = new java.util.SplittableRandom(tick);
			while (group.size() < PEOPLE) { PopulationSeeder.add(group, group.highestTier(), random); }
			director.state().add(group);
			this.band = group.id();
			this.done.add(this.band);
			this.since = tick;
			// Every other band has just run out of food.
			if (this.done.size() % 2 == 0) {
				director.state().book(PopulationState.Flow.EATEN, group.food(), 0.0D);
				group.food = 0.0D;
			}
			CrossedNomad.LOGGER.info("[Soak] ROAM follows {} of {}{} at {}, {}", this.band, group.size(), group.food == 0.0D ? " without food" : "", (int) group.x(), (int) group.z());
			place(world, player, group.x() + WAITING, group.z());
		}
		if (LED && group.raidId() == null && (group.objective() != GroupObjective.MIGRATE || group.distanceSquared(group.targetX(), group.targetZ()) < 24.0D * 24.0D)) {
			double bearing = this.done.size() * 2.1D + (tick - this.since) / 3000.0D;
			group.assign(GroupObjective.MIGRATE, group.x() + Math.cos(bearing) * 160.0D, group.z() + Math.sin(bearing) * 160.0D, director.state().clock() + 100_000L);
		}
		Crossed lead = director.body(group.leaderId());
		double x = lead == null ? group.x() : lead.getX();
		double z = lead == null ? group.z() : lead.getZ();
		double away = Math.hypot(player.getX() - x, player.getZ() - z);
		double wanted = group.physicalCount() == 0 ? WAITING : BEHIND;
		if (away > 1.4D * wanted) { place(world, player, x + (player.getX() - x) / away * wanted, z + (player.getZ() - z) / away * wanted); }
		// Nobody comes in where somebody is looking.
		player.setYaw((float) Math.toDegrees(Math.atan2(-(player.getX() - x), player.getZ() - z)));
		if (group.physicalCount() == 0 && tick % 200 == 0) {
			CrossedNomad.LOGGER.info("[Soak] ROAM waits for {} at {}, {}: {} off, entities ticking there {}, objective {}", this.band, (int) x, (int) z, (int) away,
					world.shouldTickEntity(net.minecraft.util.math.BlockPos.ofFloored(x, 64.0D, z)), group.objective());
		}
		for (PopulationMember member : group.members()) {
			Crossed body = director.body(member.id());
			if (body == null) { continue; }
			var to = body.getRoamDestination();
			var doing = body.getTraversalGoal().getObjective();
			this.out.println(String.format(Locale.ROOT, "%d,%s,%d,%s,%d,%s,%d,%.2f,%.2f,%.2f,%d,%s,%s,%s,%s,%d,%s,%s,%.2f", tick, group.id().toString().substring(0, 8), group.size(), group.objective(),
					(int) Math.sqrt(group.distanceSquared(group.targetX(), group.targetZ())), body.getUuid().toString().substring(0, 8), member.id().equals(group.leaderId()) ? 1 : 0,
					body.getX(), body.getY(), body.getZ(), body.isTouchingWater() ? 1 : 0, body.getTarget() == null ? "" : body.getTarget().getType().getUntranslatedName(),
					to == null ? "" : to.getX(), to == null ? "" : to.getZ(), doing == null ? "" : doing.kind(), director.engine().campOf(group) == null ? 0 : 1,
					group.highestTier(), body.getCampRole().activity() == null ? "" : body.getCampActivity() == com.branrod.crossednomad.camp.CampActivity.NONE ? director.roadBusiness(body) : body.getCampActivity(), group.food()));
		}
		this.out.flush();
	}

	private static void place(ServerWorld world, ServerPlayerEntity player, double x, double z) {
		world.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
		player.refreshPositionAndAngles(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z)) + 12, z, 0.0F, 30.0F);
		player.getAbilities().flying = true;
		world.getChunkManager().updatePosition(player);
	}
}
