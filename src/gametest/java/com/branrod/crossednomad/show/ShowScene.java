package com.branrod.crossednomad.show;

import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

/**
 * One take.
 *
 * @param ticks how long it runs
 * @param stage builds the place; everything of the last scene but its blocks is gone by then
 * @param cast puts the bodies there and returns the one the camera is for
 * @param prey where the player is held in every tick. They are never drawn: the camera is elsewhere
 * @param follows whether the camera goes along with the body or stays
 * @param view what it looks at; when it goes along only the height counts
 * @param camera from there to the camera
 */
record ShowScene(String name, int ticks, Consumer<ServerWorld> stage, BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> cast,
		IntFunction<Vec3d> prey, boolean follows, Vec3d view, Vec3d camera) {
	/** Everything is built in the air above a flat world. */
	static final int FLOOR = 0;
}
