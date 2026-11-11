package com.branrod.crossednomad.gametest;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** GameTest-only, bounded, passive engine-event trace for the original actor index 20. */
public final class CanopyActor20Probe {
	private static final Logger LOGGER = LoggerFactory.getLogger(CanopyActor20Probe.class);
	private static UUID focus;
	private static long worldTimeAtSpawn;

	private CanopyActor20Probe() { }

	public static void start(Entity entity) {
		focus = entity.getUuid();
		worldTimeAtSpawn = entity.getWorld().getTime();
		LOGGER.info("P43_CROWD_PROBE_START focus={} worldTime={}", focus, worldTimeAtSpawn);
	}

	public static void end() {
		focus = null;
	}

	public static boolean watches(Entity self, Entity other) {
		UUID id = focus;
		long elapsed = self.getWorld().getTime() - worldTimeAtSpawn;
		return id != null && elapsed >= 35 && elapsed <= 90
				&& (id.equals(self.getUuid()) || (other != null && id.equals(other.getUuid())));
	}

	public static long elapsed(Entity self) {
		return self.getWorld().getTime() - worldTimeAtSpawn;
	}

	public static void push(Entity self, Entity other, Vec3d beforeSelf, Vec3d beforeOther) {
		LOGGER.info("P43_CROWD_PROBE_PUSH elapsed={} self={} other={} selfPos={} otherPos={}"
				+ " selfBefore={} selfAfter={} selfImpulse={}"
				+ " otherBefore={} otherAfter={} otherImpulse={}",
				elapsed(self), self.getUuid(), other.getUuid(), self.getPos(), other.getPos(),
				beforeSelf, self.getVelocity(), self.getVelocity().subtract(beforeSelf),
				beforeOther, other.getVelocity(), other.getVelocity().subtract(beforeOther));
	}

	public static void movement(Entity self, Vec3d attempted, Vec3d beforePos, Vec3d beforeVel,
			String type) {
		LOGGER.info("P43_CROWD_PROBE_MOVE elapsed={} actor={} kind={} before={} request={}"
				+ " after={} actual={} vBefore={} vAfter={}",
				elapsed(self), self.getUuid(), type, beforePos, attempted, self.getPos(),
				self.getPos().subtract(beforePos), beforeVel, self.getVelocity());
	}
}
