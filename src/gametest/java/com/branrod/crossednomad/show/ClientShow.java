package com.branrod.crossednomad.show;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedSignal;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

/**
 * Films scenes in the real client, for looking at animations: {@code gradlew runClientShow -Pshow=<scene>[,<scene>]}, or all
 * of them. Does nothing in any other run. The game runs slowed down, so that a software renderer gets several pictures out of
 * every tick; {@code tools/clientshow/film.py} puts them together at the game's normal speed. See tools/clientshow/README.md.
 */
public final class ClientShow implements ClientModInitializer {
	private static final String WANTED = System.getProperty("crossed.show", System.getenv("CROSSED_SHOW"));
	private static final Path OUT = Path.of(System.getProperty("crossed.show.out", "show"));
	private static final float RATE = Float.parseFloat(System.getProperty("crossed.show.rate", "4"));
	/** Ticks for the world to settle between two scenes. */
	private static final int PAUSE = 30;

	static final List<ShowScene> SCENES = new ArrayList<>(SwimScenes.all());

	static { SCENES.addAll(LandScenes.all()); SCENES.addAll(TerrainScenes.all()); }

	private final List<ShowScene> scenes = new ArrayList<>();
	private final ExecutorService files = Executors.newFixedThreadPool(3);
	private volatile int current = -1;
	private volatile int serverTick;
	private volatile int actor = -1;
	private volatile boolean running;
	private volatile boolean over;
	private int clientTick;
	private int waited;
	private boolean asked;
	private ArmorStandEntity camera;
	private Vec3d focus;
	private PrintWriter log;

	@Override
	public void onInitializeClient() {
		if (WANTED == null) { return; }
		say("scenes: " + WANTED);
		List<String> names = Arrays.asList(WANTED.split(","));
		for (ShowScene scene : SCENES) {
			if (WANTED.isBlank() || WANTED.equals("all") || names.contains(scene.name())) { this.scenes.add(scene); }
		}
		try {
			Files.createDirectories(OUT);
			this.log = new PrintWriter(Files.newBufferedWriter(OUT.resolve("positions.txt")), true);
		} catch (IOException exception) {
			throw new IllegalStateException(exception);
		}
		ConfigManager.get().spawning.crossedSpawningEnabled = false;
		ClientTickEvents.END_CLIENT_TICK.register(this::clientTick);
		ServerTickEvents.END_SERVER_TICK.register(this::serverTick);
		WorldRenderEvents.LAST.register(context -> picture(context.tickCounter().getTickDelta(true)));
	}

	// ---------------------------------------------------------------- the server side

	private void serverTick(MinecraftServer server) {
		if (this.over || server.getPlayerManager().getPlayerList().isEmpty()) { return; }
		ServerPlayerEntity player = server.getPlayerManager().getPlayerList().getFirst();
		ServerWorld world = server.getOverworld();
		int tick = this.serverTick++;
		if (this.current < 0) {
			if (tick == 0) {
				world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
				world.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false, server);
				world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
				world.setTimeOfDay(5000L);
				player.changeGameMode(GameMode.SURVIVAL);
				player.setInvulnerable(true);
				player.networkHandler.requestTeleport(0.5D, ShowScene.FLOOR + 12.0D, 30.5D, 0.0F, 0.0F);
			}
			// The first pictures of a world are slow; nothing is filmed until its ground is there.
			if (tick < 120) { return; }
			begin(server, world, player, 0);
			return;
		}
		ShowScene scene = this.scenes.get(this.current);
		int at = tick - PAUSE;
		if (at < 0) {
			player.setVelocity(Vec3d.ZERO);
			return;
		}
		if (at == 0) {
			server.getTickManager().setTickRate(RATE);
			MobEntity mob = scene.cast().apply(world, player);
			this.actor = mob.getId();
			this.running = true;
		}
		Vec3d spot = scene.prey().apply(at);
		player.networkHandler.requestTeleport(spot.x, spot.y, spot.z, -90.0F, 0.0F);
		if (world.getEntityById(this.actor) instanceof Crossed crossed) {
			if (scene.hunts() && crossed.getTarget() != player) { crossed.setTarget(player); }
			scene.act().at(world, player, crossed, at);
			this.log.printf(Locale.ROOT, "%s tick=%d x=%.2f y=%.2f z=%.2f swimming=%b water=%b ground=%b swing=%d prey=%.2f,%.2f,%.2f signal=%s%n", scene.name(), at, crossed.getX(),
					crossed.getY(), crossed.getZ(), crossed.isSwimming(), crossed.isTouchingWater(), crossed.isOnGround(), crossed.handSwinging ? crossed.handSwingTicks : -1,
					spot.x, spot.y, spot.z, CrossedSignal.of(crossed.getSignal()));
		}
		if (at >= scene.ticks()) {
			this.running = false;
			begin(server, world, player, this.current + 1);
		}
	}

	private static void say(String text) { System.out.println("CLIENTSHOW " + text); }

	private void begin(MinecraftServer server, ServerWorld world, ServerPlayerEntity player, int next) {
		server.getTickManager().setTickRate(20.0F);
		for (Entity entity : world.iterateEntities()) {
			if (entity != player && entity != null) { entity.discard(); }
		}
		if (next >= this.scenes.size()) {
			this.over = true;
			return;
		}
		say("scene " + this.scenes.get(next).name());
		this.scenes.get(next).stage().accept(world);
		this.serverTick = 0;
		this.current = next;
	}

	// ---------------------------------------------------------------- the client side

	private void clientTick(MinecraftClient client) {
		if (client.world == null) {
			if (++this.waited % 40 == 0) { say("no world yet, screen " + client.currentScreen + ", overlay " + client.getOverlay()); }
			if (this.waited > 2400) { throw new IllegalStateException("never got into a world"); }
			// A first start may ask about accessibility instead.
			if (!this.asked && client.getOverlay() == null && this.waited > 40 && client.currentScreen != null) {
				this.asked = true;
				LevelInfo info = new LevelInfo("show", GameMode.SURVIVAL, false, Difficulty.HARD, true, new GameRules(), DataConfiguration.SAFE_MODE);
				client.createIntegratedServerLoader().createAndStart("show", info, new GeneratorOptions(7L, false, false),
						registries -> registries.get(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createDimensionsRegistryHolder(), new TitleScreen());
			}
			return;
		}
		client.options.hudHidden = true;
		if (client.currentScreen != null) { client.setScreen(null); }
		if (this.over) {
			finish(client);
			return;
		}
		if (!this.running || client.player == null) {
			this.clientTick = 0;
			this.focus = null;
			return;
		}
		this.clientTick++;
		Entity body = client.world.getEntityById(this.actor);
		if (body == null) { return; }
		ShowScene scene = this.scenes.get(this.current);
		// Follows gently, so that every hop of the body shows.
		Vec3d now = scene.follows() ? body.getPos() : scene.view();
		this.focus = this.focus == null ? now : this.focus.lerp(now, 0.25D);
		Vec3d target = scene.follows() ? new Vec3d(this.focus.x, scene.view().y < 0.0D ? this.focus.y - scene.view().y : scene.view().y, this.focus.z) : scene.view();
		Vec3d eye = target.add(scene.camera());
		boolean fresh = this.camera == null || this.camera.getWorld() != client.world || this.camera.getPos().distanceTo(eye) > 8.0D;
		if (fresh) { this.camera = new ArmorStandEntity(client.world, 0.0D, 0.0D, 0.0D); }
		Vec3d before = this.camera.getPos();
		Vec3d look = target.subtract(eye);
		float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(look.y, look.horizontalLength()));
		Vec3d feet = eye.subtract(0.0D, this.camera.getStandingEyeHeight(), 0.0D);
		this.camera.setPos(feet.x, feet.y, feet.z);
		Vec3d from = fresh ? feet : before;
		this.camera.prevX = this.camera.lastRenderX = from.x;
		this.camera.prevY = this.camera.lastRenderY = from.y;
		this.camera.prevZ = this.camera.lastRenderZ = from.z;
		this.camera.setYaw(yaw);
		this.camera.prevYaw = yaw;
		this.camera.setHeadYaw(yaw);
		this.camera.prevHeadYaw = yaw;
		this.camera.setPitch(pitch);
		this.camera.prevPitch = pitch;
		if (client.getCameraEntity() != this.camera) { client.setCameraEntity(this.camera); }
	}

	private void picture(float delta) {
		// The first ticks still show the camera and the body on their way to their places.
		if (!this.running || this.clientTick < 4) { return; }
		MinecraftClient client = MinecraftClient.getInstance();
		String name = this.scenes.get(this.current).name();
		int time = Math.round((this.clientTick + MathHelper.clamp(delta, 0.0F, 1.0F)) * 1000.0F);
		NativeImage image = ScreenshotRecorder.takeScreenshot(client.getFramebuffer());
		this.files.execute(() -> {
			try (image) {
				Path folder = Files.createDirectories(OUT.resolve(name));
				image.writeTo(folder.resolve(String.format(Locale.ROOT, "%08d.png", time)));
			} catch (IOException exception) {
				exception.printStackTrace();
			}
		});
	}

	private void finish(MinecraftClient client) {
		this.files.shutdown();
		try {
			this.files.awaitTermination(2L, TimeUnit.MINUTES);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
		}
		this.log.println("DONE");
		this.log.close();
		client.scheduleStop();
	}
}
