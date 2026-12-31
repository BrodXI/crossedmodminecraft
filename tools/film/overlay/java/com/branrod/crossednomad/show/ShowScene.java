package com.branrod.crossednomad.show;

import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.entity.Entity;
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
 * @param view what it looks at; when it goes along only the height counts, below 0 it is that far above the feet
 * @param camera from there to the camera
 * @param hunts whether the body is after the player from the start
 */
record ShowScene(String name, int ticks, Consumer<ServerWorld> stage, BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> cast,
		IntFunction<Vec3d> prey, boolean follows, Vec3d view, Vec3d camera, boolean hunts, Act act) {
	/** Something that happens in every tick of a take, after the player has been put in place. */
	interface Act { void at(ServerWorld world, ServerPlayerEntity player, Crossed body, int tick); }

	static final Act NOTHING = (world, player, body, tick) -> { };

	ShowScene(String name, int ticks, Consumer<ServerWorld> stage, BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> cast, IntFunction<Vec3d> prey, boolean follows, Vec3d view, Vec3d camera) {
		this(name, ticks, stage, cast, prey, follows, view, camera, true, NOTHING);
	}

	/** The take that is being filmed, and how many bodies it has so far. */
	static String take;
	static int people;

	/** Gives the next body of a take the same looks in every film of it. Before it is spawned. */
	static <T extends Entity> T same(T body) {
		body.setUuid(new UUID(0x5A17L + 0x1_0000_0000L * take.hashCode() + 77L * people, 0xC0A57L + 31L * people));
		people++;
		return body;
	}

	/** Writes down when something happened that both films are to be lined up by ("align" in scenes.json). */
	static void mark(String what, int tick) { System.out.println("CLIENTSHOW mark " + what + " " + tick); }

	/** Everything is built in the air above a flat world. */
	static final int FLOOR = 0;
}
