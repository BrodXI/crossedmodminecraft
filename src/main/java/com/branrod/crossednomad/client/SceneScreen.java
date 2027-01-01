package com.branrod.crossednomad.client;

import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.SceneMenu;
import com.branrod.crossednomad.population.SceneMenu.From;
import com.branrod.crossednomad.population.SceneMenu.Scene;
import com.branrod.crossednomad.population.SceneMenu.Wish;
import com.mojang.brigadier.tree.CommandNode;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.command.CommandSource;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.MutableText;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.ColorHelper;
import net.minecraft.util.math.ColumnPos;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

/** The scene menu. It only sends commands, nearly all of them {@code /crossednomad scene}; the server decides what comes of them. */
public final class SceneScreen extends Screen {
	private static final KeyBinding KEY = new KeyBinding("key.crossed_nomad.scene_menu", GLFW.GLFW_KEY_K, "key.categories.crossed_nomad");
	private static final Map<Scene, Item> ICONS = Map.of(Scene.PACK, Items.LEATHER_BOOTS, Scene.HUNT, Items.SPYGLASS, Scene.CREW, Items.RED_BANNER, Scene.RAID, Items.IRON_AXE,
			Scene.MARKS, Items.RED_DYE, Scene.CAMP, Items.CAMPFIRE, Scene.STRONGHOLD, Items.IRON_BARS, Scene.BOATS, Items.OAK_BOAT);
	// Scorched wood and map paper. Red is for the Crossed and for what sends them.
	private static final int PANEL = 0xF21C1815, WOOD = 0xFF2C2621, WOOD_LIT = 0xFF413830, PAPER = 0xFFD9C39A, INK = 0xFF2A2018, BRIGHT = 0xFFF3E9D6, SOFT = 0xFFB7A98F, FAINT = 0xFF847862,
			BLOOD = 0xFF9E2A20, BLOOD_LIT = 0xFFBF3528;
	private static final int EDGE = 10, HEADER = 26, BODY = 176, FOOTER = 32, LIST = 100, GAP = 8, BUTTON = 18, ROW = 17, VALUE = 86;
	private static final long OPENING = 160L, PATIENCE = 1500L;
	private static final int STEP = 8;

	private enum Access { NONE, OFF, ON }

	private enum Hour {
		NOW(-1), MORNING(1000), NOON(6000), DUSK(13000), MIDNIGHT(18000);

		private final int time;

		Hour(int time) { this.time = time; }
	}

	// Kept while the game runs, as most people try the same thing several times.
	private static final Map<Scene, Wish> WISHES = new EnumMap<>(Scene.class);
	private static Scene scene = Scene.PACK;
	private static Hour hour = Hour.NOW;
	private static boolean clearFirst = true;
	/** The very block they start on, for every scene that takes one, or null while only distance and direction count. */
	private static ColumnPos spot;

	private final long openedAt = Util.getMeasuringTimeMs();
	private Access access;
	private int left, top, across, down, options;
	private SceneMap map;
	private Identifier land;
	/** Answers still to come from the server before the scene has begun, and since when they are waited for. */
	private int answers;
	private long askedAt;
	private Text refusal;

	/** Waiting for the key that is to open the menu from now on. */
	private boolean listening;
	private int keyAt;
	private final boolean byCommand;
	private final Row[] roughly = new Row[2], exactly = new Row[2];

	private SceneScreen(boolean byCommand) {
		super(Text.translatable("screen.crossed_nomad.scenes"));
		this.byCommand = byCommand;
	}

	public static void register() {
		KeyBindingHelper.registerKeyBinding(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (KEY.wasPressed()) { if (ConfigManager.get().menu.sceneMenuKeyEnabled && client.currentScreen == null && client.player != null) { client.setScreen(new SceneScreen(false)); } }
		});
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> { if (!overlay && MinecraftClient.getInstance().currentScreen instanceof SceneScreen open) { open.heard(message); } });
		// Not below /crossednomad: a command of the client would hide the server's of the same name.
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registries) -> dispatcher.register(ClientCommandManager.literal("scenes")
				.executes(context -> {
					MinecraftClient client = context.getSource().getClient();
					// The chat closes itself after the command, and would close this with it.
					client.send(() -> client.setScreen(new SceneScreen(true)));
					return 1;
				})
				.then(ClientCommandManager.literal("key")
						.then(ClientCommandManager.literal("on").executes(context -> key(context.getSource()::sendFeedback, true)))
						.then(ClientCommandManager.literal("off").executes(context -> key(context.getSource()::sendFeedback, false))))));
	}

	private static int key(java.util.function.Consumer<Text> tell, boolean on) {
		boolean kept = ConfigManager.setSceneMenuKey(on);
		tell.accept(Text.translatable("screen.crossed_nomad.scenes.key." + (on ? "on" : "off") + ".done", KEY.getBoundKeyLocalizedText()));
		if (!kept) { tell.accept(Text.translatable("screen.crossed_nomad.scenes.key.unsaved")); }
		return 1;
	}

	/** The server only offers the commands that this player may use here. */
	private static Access access(MinecraftClient client) {
		CommandNode<CommandSource> mod = offered(client, "crossednomad");
		CommandNode<CommandSource> scenes = mod == null ? null : mod.getChild("scene");
		return scenes == null ? Access.NONE : scenes.getChild(Scene.RAID.id()) == null ? Access.OFF : Access.ON;
	}

	private static CommandNode<CommandSource> offered(MinecraftClient client, String command) {
		return client.getNetworkHandler() == null ? null : client.getNetworkHandler().getCommandDispatcher().getRoot().getChild(command);
	}

	private static Wish wish() { return WISHES.computeIfAbsent(scene, one -> Wish.usual(one, one.people())).at(spot); }

	private void wish(Wish wish) {
		if (wish.spot() != null) { spot = wish.spot(); }
		WISHES.put(wish.scene(), wish);
		this.refusal = null;
	}

	@Override
	protected void init() {
		this.access = access(this.client);
		boolean on = this.access == Access.ON;
		this.across = Math.min(this.width - 12, on ? 440 : 300);
		this.down = on ? HEADER + BODY + FOOTER : HEADER + 84;
		this.left = (this.width - this.across) / 2;
		this.top = (this.height - this.down) / 2;
		this.map = null;
		int right = this.left + this.across - EDGE;
		keys(right);
		if (this.access == Access.OFF) {
			addDrawableChild(new Button(this.left + EDGE, this.top + this.down - BUTTON - EDGE, this.across - 2 * EDGE, () -> Text.translatable("screen.crossed_nomad.scenes.enable"), true, () -> send("enable")));
		}
		if (on) { choices(right); }
	}

	/** Whether the block is on the map, which shows the land as it lies around the player now. */
	private boolean near(ColumnPos at) { return Math.abs(at.x() - this.client.player.getBlockX()) < SceneMap.REACH && Math.abs(at.z() - this.client.player.getBlockZ()) < SceneMap.REACH; }

	private void move(int x, int z) {
		int by = hasShiftDown() ? STEP : 1;
		ColumnPos to = new ColumnPos(spot.x() + x * by, spot.z() + z * by);
		if (near(to)) { wish(wish().at(to)); }
	}

	/** Distance and direction, or the block itself. */
	private void exact() {
		boolean exact = wish().spot() != null;
		for (int i = 0; i < 2; i++) {
			this.roughly[i].visible = !exact;
			this.exactly[i].visible = exact;
		}
	}

	/** Which key opens the menu, and whether it does. */
	private void keys(int right) {
		int toggle = Math.max(this.textRenderer.getWidth(ScreenTexts.ON), this.textRenderer.getWidth(ScreenTexts.OFF)) + 12;
		Supplier<Text> name = () -> this.listening ? Text.translatable("screen.crossed_nomad.scenes.key.press") : KEY.getBoundKeyLocalizedText();
		int wide = Math.max(28, Math.max(this.textRenderer.getWidth(Text.translatable("screen.crossed_nomad.scenes.key.press")), this.textRenderer.getWidth(KEY.getBoundKeyLocalizedText())) + 12);
		this.keyAt = right - toggle - 3 - wide;
		Button key = addDrawableChild(new Button(this.keyAt, this.top + 5, wide, name, false, () -> this.listening = true));
		key.setHeight(16);
		help(key, Text.translatable("screen.crossed_nomad.scenes.key.change"));
		Button on = addDrawableChild(new Button(right - toggle, this.top + 5, toggle, () -> ScreenTexts.onOrOff(ConfigManager.get().menu.sceneMenuKeyEnabled), false,
				() -> ConfigManager.setSceneMenuKey(!ConfigManager.get().menu.sceneMenuKeyEnabled)));
		on.setHeight(16);
		help(on, Text.translatable("screen.crossed_nomad.scenes.key.about"));
	}

	private void bind(InputUtil.Key key) {
		this.listening = false;
		this.refusal = null;
		KEY.setBoundKey(key);
		KeyBinding.updateKeysByCode();
		this.client.options.write();
		clearAndInit();
		for (KeyBinding other : this.client.options.allKeys) {
			if (other != KEY && other.equals(KEY)) {
				this.refusal = Text.translatable("screen.crossed_nomad.scenes.key.shared", KEY.getBoundKeyLocalizedText(), Text.translatable(other.getTranslationKey()));
			}
		}
	}

	private void choices(int right) {
		// From somewhere else, or from another world.
		if (spot != null && !near(spot)) { spot = SceneMap.planned(this.client, wish()); }
		int y = this.top + HEADER;
		for (Scene one : Scene.values()) { addDrawableChild(new Entry(this.left + EDGE, y + one.ordinal() * 20, one)); }
		this.options = this.left + EDGE + LIST + GAP;
		// On a small window the land is left out; everything on it can be chosen beside it too.
		if (right - this.options - SceneMap.SIZE - GAP >= 138) {
			if (this.land == null) { this.land = SceneMap.draw(this.client); }
			this.map = addDrawableChild(new SceneMap(this.options, y, this.land, SceneScreen::wish, this::wish));
			help(this.map, Text.translatable("screen.crossed_nomad.scenes.map.about"));
			this.options += SceneMap.SIZE + GAP;
		}
		int row = y + 34;
		int wide = right - this.options;
		addDrawableChild(new Row(row, wide, "people", () -> Text.literal(String.valueOf(wish().people())), () -> true, step -> {
			Wish now = wish();
			wish(new Wish(scene, MathHelper.clamp(now.people() + step, SceneMenu.FEWEST, SceneMenu.MOST), now.distance(), now.from(), now.leader()));
		}));
		addDrawableChild(new Row(row + ROW, wide, "leader", () -> Text.translatable("scene.crossed_nomad.leader." + wish().leader().name().toLowerCase(Locale.ROOT)), () -> scene.leaders().size() > 1, step -> {
			Wish now = wish();
			List<CrossedArchetype> all = scene.leaders();
			wish(new Wish(scene, now.people(), now.distance(), now.from(), all.get(Math.floorMod(all.indexOf(now.leader()) + step, all.size()))));
		}));
		addDrawableChild(new Row(row + 2 * ROW, wide, "exact", () -> ScreenTexts.onOrOff(wish().spot() != null), () -> scene.takesSpot(), step -> {
			spot = spot == null ? SceneMap.planned(this.client, wish()) : null;
			this.refusal = null;
			exact();
		}));
		this.exactly[0] = addDrawableChild(new Row(row + 3 * ROW, wide, "x", () -> Text.literal(String.valueOf(spot.x())), () -> true, step -> move(step, 0)));
		this.exactly[1] = addDrawableChild(new Row(row + 4 * ROW, wide, "z", () -> Text.literal(String.valueOf(spot.z())), () -> true, step -> move(0, step)));
		this.roughly[0] = addDrawableChild(new Row(row + 3 * ROW, wide, "from", () -> Text.translatable("scene.crossed_nomad.from." + wish().from().id()), () -> true, step -> {
			Wish now = wish();
			wish(new Wish(scene, now.people(), now.distance(), From.values()[Math.floorMod(now.from().ordinal() + step, From.values().length)], now.leader()));
		}));
		this.roughly[1] = addDrawableChild(new Row(row + 4 * ROW, wide, "distance", () -> scene.distance() == 0 ? Text.translatable("scene.crossed_nomad.distance." + scene.id())
				: Text.translatable("scene.crossed_nomad.distance", wish().distance()), () -> scene.distance() != 0, step -> {
			Wish now = wish();
			wish(new Wish(scene, now.people(), MathHelper.clamp(now.distance() + step * STEP, SceneMenu.NEAREST, SceneMenu.FARTHEST), now.from(), now.leader()));
		}));
		addDrawableChild(new Row(row + 5 * ROW, wide, "time", () -> Text.translatable("scene.crossed_nomad.time." + (scene == Scene.MARKS ? Hour.DUSK : hour).name().toLowerCase(Locale.ROOT)), () -> scene != Scene.MARKS,
				step -> hour = Hour.values()[Math.floorMod(hour.ordinal() + step, Hour.values().length)]));
		addDrawableChild(new Row(row + 6 * ROW, wide, "clear_first", () -> Text.translatable(clearFirst ? "options.on" : "options.off"), () -> true, step -> clearFirst = !clearFirst));
		addDrawableChild(new Button(this.options, y + BODY - 20, wide, () -> Text.translatable("screen.crossed_nomad.scenes.start"), true, this::start)).setHeight(20);

		exact();

		int low = y + BODY + 8;
		int at = this.left + EDGE;
		at = low(at, low, "kit", () -> Text.translatable("screen.crossed_nomad.scenes.kit"), () -> send("kit"));
		at = low(at, low, "heal", () -> Text.translatable("screen.crossed_nomad.scenes.heal"), () -> send("heal"));
		if (offered(this.client, "tick") != null) {
			low(at, low, "freeze", () -> Text.translatable("screen.crossed_nomad.scenes." + (this.client.world.getTickManager().isFrozen() ? "unfreeze" : "freeze")),
					() -> this.client.getNetworkHandler().sendCommand(this.client.world.getTickManager().isFrozen() ? "tick unfreeze" : "tick freeze"));
		}
		int clear = this.textRenderer.getWidth(Text.translatable("screen.crossed_nomad.scenes.clear")) + 14;
		help(addDrawableChild(new Button(right - clear, low, clear, () -> Text.translatable("screen.crossed_nomad.scenes.clear"), false, () -> send("clear"))), Text.translatable("screen.crossed_nomad.scenes.clear.about"));
	}

	private int low(int x, int y, String name, Supplier<Text> text, Runnable action) {
		int wide = this.textRenderer.getWidth(text.get()) + 14;
		if (name.equals("freeze")) { wide = Math.max(this.textRenderer.getWidth(Text.translatable("screen.crossed_nomad.scenes.freeze")), this.textRenderer.getWidth(Text.translatable("screen.crossed_nomad.scenes.unfreeze"))) + 14; }
		help(addDrawableChild(new Button(x, y, wide, text, false, action)), Text.translatable("screen.crossed_nomad.scenes." + name + ".about"));
		return x + wide + 4;
	}

	/** Only for those who stop to look, as it covers what is beside it. */
	private static void help(ClickableWidget widget, Text text) {
		widget.setTooltip(Tooltip.of(text));
		widget.setTooltipDelay(Duration.ofMillis(600L));
	}

	private void send(String what) {
		if (this.client.getNetworkHandler() != null) { this.client.getNetworkHandler().sendCommand("crossednomad scene " + what); }
	}

	private void start() {
		if (this.answers > 0) { return; }
		this.refusal = null;
		this.answers = 1;
		this.askedAt = Util.getMeasuringTimeMs();
		if (clearFirst) {
			this.answers = 2;
			send("clear");
		}
		this.client.getNetworkHandler().sendCommand(wish().command());
	}

	/** Stays open when nobody can come, with the reason where something can be done about it. */
	private void heard(Text message) {
		if (this.answers == 0) { return; }
		if (TextColor.fromFormatting(Formatting.RED).equals(message.getStyle().getColor())) {
			this.answers = 0;
			this.refusal = message.copyContentOnly().append(message.getSiblings().isEmpty() ? Text.empty() : message.getSiblings().getFirst());
			this.client.getNarratorManager().narrate(this.refusal);
		} else if (--this.answers == 0) {
			begun();
		}
	}

	private void begun() {
		this.answers = 0;
		if (hour != Hour.NOW && scene != Scene.MARKS) { this.client.getNetworkHandler().sendCommand("time set " + hour.time); }
		close();
	}

	@Override
	public void tick() {
		// Turned on, or made an operator, while it was open.
		if (access(this.client) != this.access) { clearAndInit(); }
		// Where commands give no answers.
		if (this.answers > 0 && Util.getMeasuringTimeMs() - this.askedAt > PATIENCE) { begun(); }
	}

	@Override
	public void removed() {
		if (this.land != null) { this.client.getTextureManager().destroyTexture(this.land); }
		this.land = null;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.listening) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) { this.listening = false; } else { bind(InputUtil.fromKeyCode(keyCode, scanCode)); }
			return true;
		}
		if (KEY.matchesKey(keyCode, scanCode)) {
			close();
			return true;
		}
		// What was clicked last still has the focus, but Enter only goes to it once the keyboard has moved there.
		if (this.access == Access.ON && !this.client.getNavigationType().isKeyboard() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
			start();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.listening) {
			// The usual click only calls it off: it has to stay free for everything else here.
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) { this.listening = false; } else { bind(InputUtil.Type.MOUSE.createFromCode(button)); }
			return true;
		}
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
		context.getMatrices().translate(0.0F, Math.round(10.0F * (1.0F - open) * (1.0F - open)), 0.0F);
		super.render(context, mouseX, mouseY, delta);
		int y = this.top + HEADER;
		context.drawText(this.textRenderer, this.title.copy().styled(style -> style.withBold(true)), this.left + EDGE, this.top + 9, BRIGHT, false);
		Text key = Text.translatable("screen.crossed_nomad.scenes.key");
		int keyText = this.keyAt - 6 - this.textRenderer.getWidth(key);
		context.drawText(this.textRenderer, key, keyText, this.top + 9, this.byCommand ? PAPER : SOFT, false);
		// Whoever types the command may well have come for this.
		if (this.byCommand) { context.drawBorder(keyText - 6, this.top + 3, this.left + this.across - EDGE + 2 - keyText + 6, 20, PAPER); }
		if (this.access != Access.ON) {
			String what = this.access == Access.OFF ? "screen.crossed_nomad.scenes.off" : "screen.crossed_nomad.scenes.denied";
			context.drawText(this.textRenderer, Text.translatable(what), this.left + EDGE, y + 2, BRIGHT, false);
			lines(context, Text.translatable(what + ".about"), this.left + EDGE, y + 14, this.across - 2 * EDGE, 3, SOFT);
		} else {
			context.drawText(this.textRenderer, Text.translatable("scene.crossed_nomad." + scene.id()).styled(style -> style.withBold(true)), this.options, y + 1, BRIGHT, false);
			lines(context, Text.translatable("scene.crossed_nomad." + scene.id() + ".about"), this.options, y + 12, this.left + this.across - EDGE - this.options, 2, SOFT);
			if (this.map != null) {
				int near = SceneMap.near(this.client);
				context.drawText(this.textRenderer, Text.translatable("screen.crossed_nomad.scenes.near", near), this.map.getX(), y + SceneMap.SIZE + 5, near == 0 ? SOFT : BRIGHT, false);
				ColumnPos at = wish().spot();
				Text hint = at == null ? Text.translatable("screen.crossed_nomad.scenes.map.hint")
						: Text.translatable("screen.crossed_nomad.scenes.map.spot", Math.round(Math.hypot(at.x() + 0.5D - this.client.player.getX(), at.z() + 0.5D - this.client.player.getZ())));
				context.drawText(this.textRenderer, hint, this.map.getX(), y + SceneMap.SIZE + 16, FAINT, false);
			}
			if (this.refusal != null) { refusal(context); }
		}
		context.getMatrices().pop();
	}

	/** Over the lower part of the map, or of the whole menu where there is none. */
	private void refusal(DrawContext context) {
		int x = this.map == null ? this.left + EDGE : this.map.getX();
		int wide = this.map == null ? this.across - 2 * EDGE : SceneMap.SIZE;
		int end = this.top + HEADER + (this.map == null ? BODY + FOOTER - 6 : BODY);
		int high = this.textRenderer.wrapLines(this.refusal, wide - 12).size() * 10 + 10;
		context.getMatrices().push();
		// Items and their icons are drawn nearer than anything else.
		context.getMatrices().translate(0.0F, 0.0F, 200.0F);
		plate(context, x, end - high, wide, high, PAPER);
		context.fill(x + 1, end - high, x + wide - 1, end - high + 2, BLOOD);
		lines(context, this.refusal, x + 6, end - high + 6, wide - 12, 12, INK);
		context.getMatrices().pop();
	}

	private void lines(DrawContext context, Text text, int x, int y, int wide, int most, int colour) {
		for (OrderedText line : this.textRenderer.wrapLines(text, wide).stream().limit(most).toList()) {
			context.drawText(this.textRenderer, line, x, y, colour, false);
			y += 10;
		}
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		super.renderBackground(context, mouseX, mouseY, delta);
		plate(context, this.left, this.top, this.across, this.down, PANEL);
	}

	/** A filled box without its four corner pixels. */
	private static void plate(DrawContext context, int x, int y, int wide, int high, int colour) {
		context.fill(RenderLayer.getGui(), x + 1, y, x + wide - 1, y + high, colour);
		context.fill(RenderLayer.getGui(), x, y + 1, x + 1, y + high - 1, colour);
		context.fill(RenderLayer.getGui(), x + wide - 1, y + 1, x + wide, y + high - 1, colour);
	}

	/** Lights up softly under the mouse, and has an edge where the keyboard is. */
	private abstract static class Lit extends PressableWidget {
		private float light;
		private long at = Util.getMeasuringTimeMs();

		Lit(int x, int y, int wide, int high, Text text) { super(x, y, wide, high, text); }

		/** What was clicked last keeps the focus, but only the keyboard needs to see where that is. */
		boolean marked() { return isFocused() && MinecraftClient.getInstance().getNavigationType().isKeyboard(); }

		float light() {
			long now = Util.getMeasuringTimeMs();
			this.light = MathHelper.clamp(this.light + (this.active && (isHovered() || marked()) ? 1.0F : -1.0F) * (now - this.at) / 120.0F, 0.0F, 1.0F);
			this.at = now;
			return this.light;
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
	}

	/** One scene in the list. */
	private final class Entry extends Lit {
		private final Scene one;

		Entry(int x, int y, Scene one) {
			super(x, y, LIST, 19, Text.translatable("scene.crossed_nomad." + one.id()));
			this.one = one;
		}

		@Override
		public void onPress() {
			scene = this.one;
			SceneScreen.this.refusal = null;
			exact();
		}

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			boolean chosen = scene == this.one;
			float light = light();
			if (chosen || light > 0.0F) { plate(context, getX(), getY(), this.width, this.height, chosen ? PAPER : ColorHelper.Argb.lerp(light, WOOD & 0xFFFFFF, WOOD_LIT)); }
			if (marked()) { context.drawBorder(getX(), getY(), this.width, this.height, BRIGHT); }
			context.drawItem(new ItemStack(ICONS.get(this.one)), getX() + 4, getY() + 1);
			context.drawText(SceneScreen.this.textRenderer, getMessage(), getX() + 25, getY() + 6, chosen ? INK : BRIGHT, false);
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) {
			super.appendClickableNarrations(builder);
			builder.put(NarrationPart.HINT, Text.translatable("scene.crossed_nomad." + this.one.id() + ".about"));
		}
	}

	/** Something to choose, by its arrows, the wheel or the arrow keys. */
	private final class Row extends Lit {
		private final Supplier<Text> value;
		private final Supplier<Boolean> free;
		private final IntConsumer step;

		Row(int y, int wide, String name, Supplier<Text> value, Supplier<Boolean> free, IntConsumer step) {
			super(SceneScreen.this.options, y, wide, ROW - 1, Text.translatable("screen.crossed_nomad.scenes." + name));
			this.value = value;
			this.free = free;
			this.step = step;
			help(this, Text.translatable("screen.crossed_nomad.scenes." + name + ".about"));
		}

		private void step(int by) { if (this.free.get()) { this.step.accept(by); } }

		@Override
		public void onPress() { step(1); }

		@Override
		public void onClick(double mouseX, double mouseY) { step(mouseX < getX() + this.width - VALUE / 2.0D ? -1 : 1); }

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
			if (vertical != 0.0D) { step(vertical > 0.0D ? 1 : -1); }
			return true;
		}

		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
				step(keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1);
				return true;
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}

		@Override
		protected MutableText getNarrationMessage() { return Text.translatable("options.generic_value", getMessage(), this.value.get()); }

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			boolean open = this.free.get();
			float light = light();
			int box = getX() + this.width - VALUE;
			context.drawText(SceneScreen.this.textRenderer, getMessage(), getX(), getY() + 4, SOFT, false);
			if (open) {
				plate(context, box, getY(), VALUE, this.height, WOOD);
				boolean back = isHovered() && mouseX < box + VALUE / 2;
				if (isHovered()) { plate(context, back ? box : box + VALUE - 13, getY(), 13, this.height, ColorHelper.Argb.lerp(light, WOOD, WOOD_LIT)); }
				arrow(context, box + 4, getY() + 4, true, isHovered() && back ? PAPER : SOFT);
				arrow(context, box + VALUE - 8, getY() + 4, false, isHovered() && !back ? PAPER : SOFT);
			}
			if (marked()) { context.drawBorder(box, getY(), VALUE, this.height, BRIGHT); }
			Text text = this.value.get();
			context.drawText(SceneScreen.this.textRenderer, text, box + (VALUE - SceneScreen.this.textRenderer.getWidth(text)) / 2, getY() + 4, open ? BRIGHT : SOFT, false);
		}

		private static void arrow(DrawContext context, int x, int y, boolean back, int colour) {
			for (int i = 0; i < 4; i++) { context.fill(back ? x + i : x + 3 - i, y + 3 - i, back ? x + i + 1 : x + 4 - i, y + 5 + i, colour); }
		}
	}

	private final class Button extends Lit {
		private final Supplier<Text> text;
		private final boolean main;
		private final Runnable action;

		Button(int x, int y, int wide, Supplier<Text> text, boolean main, Runnable action) {
			super(x, y, wide, BUTTON, text.get());
			this.text = text;
			this.main = main;
			this.action = action;
		}

		@Override
		public Text getMessage() { return this.text == null ? super.getMessage() : this.text.get(); }

		@Override
		public void onPress() { this.action.run(); }

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			float light = light();
			plate(context, getX(), getY(), this.width, this.height, ColorHelper.Argb.lerp(light, this.main ? BLOOD : WOOD, this.main ? BLOOD_LIT : WOOD_LIT));
			if (marked()) { context.drawBorder(getX(), getY(), this.width, this.height, BRIGHT); }
			context.drawText(SceneScreen.this.textRenderer, getMessage(), getX() + (this.width - SceneScreen.this.textRenderer.getWidth(getMessage())) / 2, getY() + (this.height - 8) / 2, BRIGHT, false);
		}
	}
}
