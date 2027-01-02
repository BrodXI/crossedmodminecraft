package com.branrod.crossednomad.client;

import java.util.function.Consumer;
import java.util.function.Supplier;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.SceneMenu;
import com.branrod.crossednomad.population.SceneMenu.From;
import com.branrod.crossednomad.population.SceneMenu.Scene;
import com.branrod.crossednomad.population.SceneMenu.Wish;

import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ColumnPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.world.Heightmap;

/** The land around the player as a map would show it, north up, with what a scene would do on it. A click says where they come from, or the very block. */
final class SceneMap extends ClickableWidget {
	static final int SIZE = 132;
	static final int REACH = 128;
	private static final int EDGE = 2;
	private static final Identifier PAPER = Identifier.ofVanilla("textures/map/map_background.png"), PLAYER = Identifier.ofVanilla("textures/map/decorations/player.png");
	private static final int RED = 0xFFC2281E, DARK = 0xFF2B1512, WHITE = 0xFFFFFFFF;

	private final Supplier<Wish> wish;
	private final Consumer<Wish> chosen;
	private final Identifier land;

	SceneMap(int x, int y, Identifier land, Supplier<Wish> wish, Consumer<Wish> chosen) {
		super(x, y, SIZE, SIZE, Text.translatable("screen.crossed_nomad.scenes.map"));
		this.land = land;
		this.wish = wish;
		this.chosen = chosen;
	}

	/** One pixel for a block. What the client does not know stays empty. */
	static Identifier draw(MinecraftClient client) {
		NativeImage image = new NativeImage(2 * REACH, 2 * REACH, true);
		ClientWorld world = client.world;
		BlockPos middle = client.player.getBlockPos();
		BlockPos.Mutable at = new BlockPos.Mutable();
		for (int i = 0; i < 2 * REACH; i++) {
			int x = middle.getX() - REACH + i;
			int before = Integer.MIN_VALUE;
			for (int j = -1; j < 2 * REACH; j++) {
				int z = middle.getZ() - REACH + j;
				if (!world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
					before = Integer.MIN_VALUE;
					continue;
				}
				int top = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1;
				BlockState state = world.getBlockState(at.set(x, top, z));
				MapColor colour = state.getMapColor(world, at);
				// Glass, torches and the like.
				while (colour == MapColor.CLEAR && at.getY() > world.getBottomY()) { colour = world.getBlockState(at.move(0, -1, 0)).getMapColor(world, at); }
				if (j >= 0) {
					image.setColor(i, j, colour.getRenderColor(before == Integer.MIN_VALUE || before == top ? MapColor.Brightness.NORMAL : top > before ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW));
				}
				before = top;
			}
		}
		return client.getTextureManager().registerDynamicTexture("crossed_nomad_scene_map", new NativeImageBackedTexture(image));
	}

	static int near(MinecraftClient client) {
		int near = 0;
		for (Entity entity : client.world.getEntities()) { if (entity instanceof Crossed && entity.isAlive()) { near++; } }
		return near;
	}

	/** The block that the plan of this wish is drawn on. */
	static ColumnPos planned(MinecraftClient client, Wish wish) {
		double angle = wish.angle(client.player.getYaw());
		double away = away(wish);
		return new ColumnPos(MathHelper.floor(client.player.getX() + Math.cos(angle) * away), MathHelper.floor(client.player.getZ() + Math.sin(angle) * away));
	}

	/** Marks are made from a camp beyond the map, and boats set out wherever the other bank is. */
	private static int away(Wish wish) { return wish.scene() == Scene.MARKS ? REACH - 10 : wish.scene() == Scene.BOATS ? 90 : wish.distance(); }

	private void pick(Wish now, double mouseX, double mouseY) {
		BlockPos middle = MinecraftClient.getInstance().player.getBlockPos();
		int x = MathHelper.clamp(MathHelper.floor(2.0D * (mouseX - getX() - EDGE)), 0, 2 * REACH - 1) - REACH;
		int z = MathHelper.clamp(MathHelper.floor(2.0D * (mouseY - getY() - EDGE)), 0, 2 * REACH - 1) - REACH;
		this.chosen.accept(now.at(new ColumnPos(middle.getX() + x, middle.getZ() + z)));
	}

	@Override
	protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
		Wish now = this.wish.get();
		if (now.spot() != null) { pick(now, mouseX, mouseY); }
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		Wish now = this.wish.get();
		if (now.spot() != null) {
			pick(now, mouseX, mouseY);
			return;
		}
		double x = 2.0D * (mouseX - getX() - SIZE / 2.0D);
		double z = 2.0D * (mouseY - getY() - SIZE / 2.0D);
		double away = Math.hypot(x, z);
		Scene scene = now.scene();
		// On the player themselves: as it was at first.
		if (away < 16.0D) {
			this.chosen.accept(new Wish(scene, now.people(), scene.distance(), From.ANYWHERE, now.leader()));
			return;
		}
		int distance = scene.distance() == 0 ? 0 : MathHelper.clamp((int) Math.round(away / 4.0D) * 4, SceneMenu.NEAREST, SceneMenu.FARTHEST);
		this.chosen.accept(new Wish(scene, now.people(), distance, From.of(x, z), now.leader()));
	}

	@Override
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		MinecraftClient client = MinecraftClient.getInstance();
		context.drawTexture(PAPER, getX(), getY(), SIZE, SIZE, 0.0F, 0.0F, 64, 64, 64, 64);
		int inner = SIZE - 2 * EDGE;
		context.drawTexture(this.land, getX() + EDGE, getY() + EDGE, inner, inner, 0.0F, 0.0F, 2 * REACH, 2 * REACH, 2 * REACH, 2 * REACH);
		context.enableScissor(getX() + EDGE, getY() + EDGE, getX() + SIZE - EDGE, getY() + SIZE - EDGE);
		int middleX = getX() + SIZE / 2;
		int middleY = getY() + SIZE / 2;
		plan(context, client, middleX, middleY);
		for (Entity entity : client.world.getEntities()) {
			if (!(entity instanceof Crossed) || !entity.isAlive()) { continue; }
			dot(context, middleX + (int) Math.round((entity.getX() - client.player.getX()) / 2.0D), middleY + (int) Math.round((entity.getZ() - client.player.getZ()) / 2.0D), WHITE);
		}
		context.getMatrices().push();
		context.getMatrices().translate(middleX, middleY, 0.0F);
		context.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(client.player.getYaw() + 180.0F));
		context.drawTexture(PLAYER, -4, -4, 0.0F, 0.0F, 8, 8, 8, 8);
		context.getMatrices().pop();
		context.disableScissor();
		Text north = Text.translatable("screen.crossed_nomad.scenes.north");
		context.drawText(client.textRenderer, north, middleX - client.textRenderer.getWidth(north) / 2, getY() + 4, WHITE, true);
		if (isFocused() && client.getNavigationType().isKeyboard()) { context.drawBorder(getX(), getY(), SIZE, SIZE, WHITE); }
	}

	private void plan(DrawContext context, MinecraftClient client, int middleX, int middleY) {
		Wish now = this.wish.get();
		Scene scene = now.scene();
		ColumnPos spot = now.spot();
		boolean round = now.from() == From.ANYWHERE;
		// Nobody knows yet which bank it will be.
		if (scene == Scene.BOATS && round && spot == null) { return; }
		double spotX = spot == null ? 0.0D : (spot.x() - client.player.getBlockX()) / 2.0D;
		double spotY = spot == null ? 0.0D : (spot.z() - client.player.getBlockZ()) / 2.0D;
		double angle = spot == null ? now.angle(client.player.getYaw()) : Math.atan2(spotY, spotX);
		double away = spot == null ? away(now) / 2.0D : Math.hypot(spotX, spotY);
		double half = round ? Math.PI : Math.PI / 8.0D;
		int marks = spot == null ? (int) (half * away / 2.0D) : -1;
		for (int i = -marks; i <= marks; i++) {
			double to = angle + half * i / marks;
			int x = middleX + (int) Math.round(Math.cos(to) * away);
			int y = middleY + (int) Math.round(Math.sin(to) * away);
			context.fill(x, y, x + 1, y + 1, round ? 0x90FFFFFF : WHITE);
		}
		double fromX = Math.cos(angle) * away;
		double fromY = Math.sin(angle) * away;
		if (scene != Scene.CAMP && scene != Scene.STRONGHOLD) {
			boolean passing = scene == Scene.PACK || scene == Scene.CREW;
			// Those who pass keep 40 blocks to one side and go as far again.
			double toX = passing ? 2.0D * Math.sin(angle) * 20.0D - fromX : 0.0D;
			double toY = passing ? -2.0D * Math.cos(angle) * 20.0D - fromY : 0.0D;
			double way = Math.hypot(toX - fromX, toY - fromY);
			for (double gone = 8.0D + Util.getMeasuringTimeMs() % 1200L / 1200.0D * 5.0D; gone < way - 5.0D; gone += 5.0D) {
				int x = middleX + (int) Math.round(fromX + (toX - fromX) * gone / way);
				int y = middleY + (int) Math.round(fromY + (toY - fromY) * gone / way);
				context.fill(x, y, x + 2, y + 1, DARK);
				context.fill(x, y, x + 1, y + 1, WHITE);
			}
		}
		for (int i = now.people() - 1; i >= 0; i--) {
			double out = 2.4D * Math.sqrt(i);
			dot(context, middleX + (int) Math.round(fromX + Math.cos(i * 2.4D) * out), middleY + (int) Math.round(fromY + Math.sin(i * 2.4D) * out), DARK);
		}
		if (spot != null) {
			int x = middleX + MathHelper.floor(spotX);
			int y = middleY + MathHelper.floor(spotY);
			// Crosshairs, open in the middle.
			for (int side = -1; side <= 1; side += 2) {
				context.fill(x + side * 7 - 3, y - 1, x + side * 7 + 4, y + 2, DARK);
				context.fill(x - 1, y + side * 7 - 3, x + 2, y + side * 7 + 4, DARK);
				context.fill(x + side * 7 - 2, y, x + side * 7 + 3, y + 1, WHITE);
				context.fill(x, y + side * 7 - 2, x + 1, y + side * 7 + 3, WHITE);
			}
		}
	}

	/** Somebody: with a white edge if they are really there, with a dark one if they would be. */
	private static void dot(DrawContext context, int x, int y, int edge) {
		context.fill(x - 2, y - 1, x + 2, y + 1, edge);
		context.fill(x - 1, y - 2, x + 1, y + 2, edge);
		context.fill(x - 1, y - 1, x + 1, y + 1, RED);
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
}
