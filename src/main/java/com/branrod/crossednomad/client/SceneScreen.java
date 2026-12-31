package com.branrod.crossednomad.client;

import java.util.Map;

import com.branrod.crossednomad.population.SceneMenu;
import com.branrod.crossednomad.population.SceneMenu.Scene;
import com.mojang.brigadier.tree.CommandNode;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.command.CommandSource;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.ColorHelper;
import net.minecraft.util.math.MathHelper;

/** The scene menu. It only sends {@code /crossednomad scene} commands; the server decides what comes of them. */
public final class SceneScreen extends Screen {
	private static final KeyBinding KEY = new KeyBinding("key.crossed_nomad.scene_menu", org.lwjgl.glfw.GLFW.GLFW_KEY_K, "key.categories.crossed_nomad");
	private static final Map<Scene, Item> ICONS = Map.of(Scene.PACK, Items.LEATHER_BOOTS, Scene.HUNT, Items.SPYGLASS, Scene.CREW, Items.RED_BANNER, Scene.RAID, Items.IRON_AXE,
			Scene.MARKS, Items.RED_DYE, Scene.CAMP, Items.CAMPFIRE, Scene.STRONGHOLD, Items.IRON_BARS, Scene.BOATS, Items.OAK_BOAT);
	private static final int PANEL = 0xE6121316, LINE = 0xFF2A2C31, CARD = 0xFF1D1F23, CARD_LIT = 0xFF2B2224, BLOOD = 0xFFC2352B, BRIGHT = 0xFFF2F0EC, SOFT = 0xFFA3A5AB;
	private static final int GAP = 5, EDGE = 12, HEADER = 34, FOOTER = 32, BUTTON = 20;
	private static final long OPENING = 160L;

	private enum Access { NONE, OFF, ON }

	/** Kept while the game runs, as most people try the same thing several times. 0 is as many as the scene usually has. */
	private static int people;

	private final long openedAt = Util.getMeasuringTimeMs();
	private Access access;
	private int left, top, across, down;

	private SceneScreen() { super(Text.translatable("screen.crossed_nomad.scenes")); }

	public static void register() {
		KeyBindingHelper.registerKeyBinding(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (KEY.wasPressed()) { if (client.currentScreen == null && client.player != null) { client.setScreen(new SceneScreen()); } }
		});
	}

	/** The server only offers the commands that this player may use here. */
	private static Access access(MinecraftClient client) {
		if (client.getNetworkHandler() == null) { return Access.NONE; }
		CommandNode<CommandSource> mod = client.getNetworkHandler().getCommandDispatcher().getRoot().getChild("crossednomad");
		CommandNode<CommandSource> scene = mod == null ? null : mod.getChild("scene");
		return scene == null ? Access.NONE : scene.getChild(Scene.RAID.id()) == null ? Access.OFF : Access.ON;
	}

	@Override
	protected void init() {
		this.access = access(this.client);
		boolean on = this.access == Access.ON;
		this.across = Math.min(this.width - 16, on ? 420 : 300);
		int rows = Scene.values().length / 2;
		int card = MathHelper.clamp((this.height - 16 - HEADER - FOOTER) / rows - GAP, 24, 34);
		this.down = on ? HEADER + rows * (card + GAP) + FOOTER : HEADER + 80;
		this.left = (this.width - this.across) / 2;
		this.top = (this.height - this.down) / 2;
		if (this.access == Access.OFF) {
			addDrawableChild(new Button(this.left + EDGE, this.top + this.down - BUTTON - 10, this.across - 2 * EDGE, Text.translatable("screen.crossed_nomad.scenes.enable"), true, () -> send("enable")));
		}
		if (!on) { return; }
		int wide = (this.across - 2 * EDGE - GAP) / 2;
		for (Scene scene : Scene.values()) {
			addDrawableChild(new Card(this.left + EDGE + scene.ordinal() % 2 * (wide + GAP), this.top + HEADER + scene.ordinal() / 2 * (card + GAP), wide, card, scene));
		}
		int low = this.top + this.down - FOOTER + 4;
		int label = this.textRenderer.getWidth(Text.translatable("screen.crossed_nomad.scenes.size"));
		int at = this.left + EDGE + label + 6;
		addDrawableChild(new Button(at, low, BUTTON, Text.literal("-"), false, () -> size(-1)).named("fewer"));
		addDrawableChild(new Button(at + BUTTON + 36, low, BUTTON, Text.literal("+"), false, () -> size(1)).named("more"));
		int right = this.left + this.across - EDGE;
		int clear = this.textRenderer.getWidth(Text.translatable("screen.crossed_nomad.scenes.clear")) + 16;
		int kit = this.textRenderer.getWidth(Text.translatable("screen.crossed_nomad.scenes.kit")) + 16;
		addDrawableChild(new Button(right - clear - GAP - kit, low, kit, Text.translatable("screen.crossed_nomad.scenes.kit"), false, () -> send("kit")));
		addDrawableChild(new Button(right - clear, low, clear, Text.translatable("screen.crossed_nomad.scenes.clear"), false, () -> send("clear")));
	}

	private void size(int step) {
		int next = people + step;
		people = step > 0 ? Math.min(SceneMenu.MOST, Math.max(SceneMenu.FEWEST, next)) : next < SceneMenu.FEWEST ? 0 : next;
	}

	private void send(String what) {
		if (this.client.getNetworkHandler() != null) { this.client.getNetworkHandler().sendCommand("crossednomad scene " + what); }
	}

	@Override
	public void tick() {
		// Turned on, or made an operator, while it was open.
		if (access(this.client) != this.access) { clearAndInit(); }
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (KEY.matchesKey(keyCode, scanCode)) {
			close();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (KEY.matchesMouse(button)) {
			close();
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean shouldPause() { return false; }

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		float open = MathHelper.clamp((Util.getMeasuringTimeMs() - this.openedAt) / (float) OPENING, 0.0F, 1.0F);
		context.getMatrices().push();
		// It comes up the last few pixels and slows down on the way.
		context.getMatrices().translate(0.0F, 10.0F * (1.0F - open) * (1.0F - open), 0.0F);
		super.render(context, mouseX, mouseY, delta);
		int right = this.left + this.across;
		context.drawText(this.textRenderer, this.title.copy().styled(style -> style.withBold(true)), this.left + EDGE, this.top + 8, BRIGHT, false);
		context.drawText(this.textRenderer, Text.translatable("screen.crossed_nomad.scenes.about"), this.left + EDGE, this.top + 20, SOFT, false);
		Text close = Text.translatable("screen.crossed_nomad.scenes.close", KEY.getBoundKeyLocalizedText());
		context.drawText(this.textRenderer, close, right - EDGE - this.textRenderer.getWidth(close), this.top + 8, SOFT, false);
		if (this.access == Access.ON) {
			int low = this.top + this.down - FOOTER + 10;
			Text label = Text.translatable("screen.crossed_nomad.scenes.size");
			context.drawText(this.textRenderer, label, this.left + EDGE, low, SOFT, false);
			Text many = people == 0 ? Text.translatable("screen.crossed_nomad.scenes.size.usual") : Text.literal(String.valueOf(people));
			context.drawText(this.textRenderer, many, this.left + EDGE + this.textRenderer.getWidth(label) + 6 + BUTTON + 18 - this.textRenderer.getWidth(many) / 2, low, BRIGHT, false);
		} else {
			String what = this.access == Access.OFF ? "screen.crossed_nomad.scenes.off" : "screen.crossed_nomad.scenes.denied";
			int y = this.top + HEADER + 6;
			context.drawText(this.textRenderer, Text.translatable(what), this.left + EDGE, y, BRIGHT, false);
			for (OrderedText line : this.textRenderer.wrapLines(Text.translatable(what + ".about"), this.across - 2 * EDGE)) { context.drawText(this.textRenderer, line, this.left + EDGE, y += 11, SOFT, false); }
		}
		context.getMatrices().pop();
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		super.renderBackground(context, mouseX, mouseY, delta);
		plate(context, this.left, this.top, this.across, this.down, PANEL);
		context.fill(this.left + EDGE, this.top, this.left + EDGE + 24, this.top + 2, BLOOD);
	}

	/** A filled box without its four corner pixels. */
	private static void plate(DrawContext context, int x, int y, int wide, int high, int colour) {
		context.fill(RenderLayer.getGui(), x + 1, y, x + wide - 1, y + high, colour);
		context.fill(RenderLayer.getGui(), x, y + 1, x + 1, y + high - 1, colour);
		context.fill(RenderLayer.getGui(), x + wide - 1, y + 1, x + wide, y + high - 1, colour);
	}

	/** Lights up softly under the mouse or the keyboard. */
	private abstract static class Lit extends PressableWidget {
		private float light;
		private long at = Util.getMeasuringTimeMs();

		Lit(int x, int y, int wide, int high, Text text) { super(x, y, wide, high, text); }

		float light() {
			long now = Util.getMeasuringTimeMs();
			// What was clicked last keeps the focus, but only the keyboard needs to see where that is.
			boolean lit = isHovered() || isFocused() && MinecraftClient.getInstance().getNavigationType().isKeyboard();
			this.light = MathHelper.clamp(this.light + (lit ? 1.0F : -1.0F) * (now - this.at) / 120.0F, 0.0F, 1.0F);
			this.at = now;
			return this.light;
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
	}

	private final class Card extends Lit {
		private final Scene scene;
		private final Text about;

		Card(int x, int y, int wide, int high, Scene scene) {
			super(x, y, wide, high, Text.translatable("scene.crossed_nomad." + scene.id()));
			this.scene = scene;
			this.about = Text.translatable("scene.crossed_nomad." + scene.id() + ".about");
		}

		@Override
		public void onPress() {
			send(this.scene.id() + (people == 0 ? "" : " " + people));
			close();
		}

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			float light = light();
			plate(context, getX(), getY(), this.width, this.height, ColorHelper.Argb.lerp(light, CARD, CARD_LIT));
			context.fill(getX(), getY() + 1, getX() + 2, getY() + this.height - 1, ColorHelper.Argb.lerp(light, LINE, BLOOD));
			context.drawItem(new ItemStack(ICONS.get(this.scene)), getX() + 9, getY() + (this.height - 16) / 2);
			int x = getX() + 32;
			int room = getX() + this.width - x - 4;
			int y = getY() + this.height / 2 - 10;
			context.drawText(SceneScreen.this.textRenderer, getMessage(), x, y, BRIGHT, false);
			String line = this.about.getString();
			if (SceneScreen.this.textRenderer.getWidth(line) > room) { line = SceneScreen.this.textRenderer.trimToWidth(line, room - 6) + "..."; }
			context.drawText(SceneScreen.this.textRenderer, line, x, y + 11, SOFT, false);
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) {
			super.appendClickableNarrations(builder);
			builder.put(NarrationPart.HINT, this.about);
		}
	}

	private final class Button extends Lit {
		private final boolean main;
		private final Runnable action;
		private Text spoken;

		Button(int x, int y, int wide, Text text, boolean main, Runnable action) {
			super(x, y, wide, BUTTON, text);
			this.main = main;
			this.action = action;
		}

		/** What is read out for a button that shows only a sign. */
		Button named(String key) {
			this.spoken = Text.translatable("screen.crossed_nomad.scenes." + key);
			return this;
		}

		@Override
		public void onPress() { this.action.run(); }

		@Override
		protected net.minecraft.text.MutableText getNarrationMessage() { return this.spoken == null ? super.getNarrationMessage() : getNarrationMessage(this.spoken); }

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			float light = light();
			plate(context, getX(), getY(), this.width, this.height, ColorHelper.Argb.lerp(light, this.main ? 0xFF8E2620 : CARD, this.main ? BLOOD : 0xFF3A2A2B));
			context.drawText(SceneScreen.this.textRenderer, getMessage(), getX() + (this.width - SceneScreen.this.textRenderer.getWidth(getMessage())) / 2, getY() + (this.height - 8) / 2, BRIGHT, false);
		}
	}
}
