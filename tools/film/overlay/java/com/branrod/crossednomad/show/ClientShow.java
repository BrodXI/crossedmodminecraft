package com.branrod.crossednomad.show;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.Crossed;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.RangedWeaponItem;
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
 * Films scenes in the real client. {@code tools/film/film.py} copies it into a checkout of its own, starts it and cuts the
 * pictures at the game's normal speed: the game runs slowed down here, so that a software renderer gets several out of every
 * tick. Next to the pictures it writes down where every Crossed is and how it is drawn, which the checks go by.
 */
public final class ClientShow implements ClientModInitializer {
	private static final String WANTED = System.getProperty("crossed.show", System.getenv("CROSSED_SHOW"));
	private static final Path OUT = Path.of(System.getProperty("crossed.show.out", "show"));
	/** Ticks for the world to settle between two scenes. */
	private static final int PAUSE = 30;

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
	/** How often each body was drawn since the last tick, and how often with a part that has no place. */
	private final Map<Integer, int[]> drawn = new HashMap<>();
	private PrintWriter bodies;
	/** The people of this scene, and those of earlier ones: whoever ran out of the loaded chunks comes back with them. */
	private final Set<UUID> here = new HashSet<>();
	private final Set<UUID> gone = new HashSet<>();

	@Override
	public void onInitializeClient() {
		if (WANTED == null) { return; }
		say("scenes: " + WANTED);
		List<String> names = Arrays.asList(WANTED.split(","));
		for (ShowScene scene : Stage.scenes()) {
			if (WANTED.isBlank() || WANTED.equals("all") || names.contains(scene.name())) { this.scenes.add(scene); }
		}
		try {
			Files.createDirectories(OUT);
			this.log = new PrintWriter(Files.newBufferedWriter(OUT.resolve("track.csv")));
			this.bodies = new PrintWriter(Files.newBufferedWriter(OUT.resolve("drawn.csv")));
		} catch (IOException exception) {
			throw new IllegalStateException(exception);
		}
		ConfigManager.get().spawning.crossedSpawningEnabled = false;
		ClientTickEvents.END_CLIENT_TICK.register(this::clientTick);
		ServerTickEvents.END_SERVER_TICK.register(this::serverTick);
		LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> { if (renderer.getModel() instanceof BipedEntityModel<?>) { helper.register(watcher(renderer)); } });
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
			server.getTickManager().setTickRate(Stage.rate(scene.name()));
			ShowScene.take = scene.name();
			ShowScene.people = 0;
			world.getRandom().setSeed(20261231L);
			MobEntity mob = scene.cast().apply(world, player);
			this.actor = mob.getId();
			this.running = true;
		}
		// Without this a stage far from the last one stays empty.
		world.getChunkManager().updatePosition(player);
		Vec3d spot = scene.prey().apply(at);
		player.networkHandler.requestTeleport(spot.x, spot.y, spot.z, -90.0F, 0.0F);
		if (!(world.getEntityById(this.actor) instanceof Crossed)) { scene.act().at(world, player, null, at); }
		if (world.getEntityById(this.actor) instanceof Crossed crossed) {
			if (scene.hunts() && crossed.getTarget() != player) { crossed.setTarget(player); }
			scene.act().at(world, player, crossed, at);
		}
		for (Entity entity : world.iterateEntities()) {
			if (entity == null || entity == player) { continue; }
			if (this.gone.contains(entity.getUuid())) {
				entity.discard();
				continue;
			}
			this.here.add(entity.getUuid());
			if (entity instanceof Crossed one) { track(scene.name(), at, one, spot); }
		}
		if (at >= scene.ticks()) {
			this.running = false;
			begin(server, world, player, this.current + 1);
		}
	}

	/** scene, tick, body, x, y, z, yaw of the body, health, distance to the player, marks: Target, Fire, Water, Ground, Search, Ranged weapon. */
	private void track(String scene, int tick, Crossed one, Vec3d prey) {
		this.log.printf(Locale.ROOT, "%s,%d,%d,%.2f,%.2f,%.2f,%.0f,%.1f,%.1f,%s%s%s%s%s%s%n", scene, tick, one.getId(), one.getX(), one.getY(), one.getZ(), one.bodyYaw, one.getHealth(),
				one.getPos().distanceTo(prey), one.getTarget() != null ? "T" : "", one.isOnFire() ? "F" : "", one.isTouchingWater() ? "W" : "", one.isOnGround() ? "G" : "",
				one.hasActiveLastKnownTargetSearch() ? "S" : "", one.getMainHandStack().getItem() instanceof RangedWeaponItem ? "R" : "");
	}

	/** Comes along with every body that is really drawn, after its model has been posed, and sees whether all of it has a place. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private FeatureRenderer watcher(LivingEntityRenderer<?, ?> renderer) {
		return new FeatureRenderer(renderer) {
			@Override
			public void render(MatrixStack matrices, VertexConsumerProvider vertices, int light, Entity entity, float limbAngle, float limbDistance, float tickDelta, float age, float headYaw, float headPitch) {
				if (!ClientShow.this.running || !(entity instanceof Crossed)) { return; }
				int[] seen = ClientShow.this.drawn.computeIfAbsent(entity.getId(), id -> new int[2]);
				seen[0]++;
				BipedEntityModel<?> model = (BipedEntityModel<?>) this.getContextModel();
				if (!matrices.peek().getPositionMatrix().isFinite() || Stream.of(model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg).flatMap(ModelPart::traverse)
						.anyMatch(part -> !Float.isFinite(part.pivotX + part.pivotY + part.pivotZ + part.pitch + part.yaw + part.roll + part.xScale + part.yScale + part.zScale))) { seen[1]++; }
			}
		};
	}

	private static void say(String text) { System.out.println("CLIENTSHOW " + text); }

	private void begin(MinecraftServer server, ServerWorld world, ServerPlayerEntity player, int next) {
		server.getTickManager().setTickRate(20.0F);
		this.gone.addAll(this.here);
		this.here.clear();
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
		String name = this.scenes.get(this.current).name();
		this.drawn.forEach((id, seen) -> this.bodies.printf("%s,%d,%d,%d,%d%n", name, this.clientTick, id, seen[0], seen[1]));
		this.drawn.clear();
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
		this.log.close();
		this.bodies.close();
		say("done");
		client.scheduleStop();
	}
}
