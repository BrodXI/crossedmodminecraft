package com.branrod.crossednomad.client;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

public final class CrossedNomadHud {
	private static final int HEADER_COLOR = 0xFFFFFF;
	private static final int LOW_COLOR = 0xB0B0B0;
	private static final int NOTICE_COLOR = 0xFFD75A;
	private static final int RISKY_COLOR = 0xFF9A3C;
	private static final int DANGER_COLOR = 0xFF4A4A;
	private static final int EVENT_COLOR = 0x8FDFFF;
	private static final int BACKGROUND_COLOR = 0x90000000;

	private CrossedNomadHud() {
	}

	public static void register() {
		HudRenderCallback.EVENT.register((drawContext, tickCounter) -> render(drawContext));
	}

	private static void render(DrawContext drawContext) {
		MinecraftClient client = MinecraftClient.getInstance();

		if (client.options.hudHidden
				|| client.currentScreen != null
				|| client.player == null
				|| client.getDebugHud().shouldShowDebugHud()) {
			return;
		}

		if (ClientDebugData.isEnabled()) {
			renderDebug(drawContext, client.textRenderer);
		}
	}

	private static void renderDebug(DrawContext drawContext, TextRenderer textRenderer) {
		int x = 8;
		int y = 8;
		int lineHeight = 10;
		int width = 0;
		int lineCount = ClientDebugData.getLines().size() + ClientDebugData.getEvents().size();

		for (String line : ClientDebugData.getLines()) {
			width = Math.max(width, textRenderer.getWidth(shorten(line)));
		}

		for (String event : ClientDebugData.getEvents()) {
			width = Math.max(width, textRenderer.getWidth(shorten(event)));
		}

		width = Math.min(Math.max(width + 10, 160), drawContext.getScaledWindowWidth() - 16);
		drawContext.fill(x - 4, y - 4, x + width, y + lineCount * lineHeight + 6, BACKGROUND_COLOR);

		int lineY = y;

		for (String line : ClientDebugData.getLines()) {
			drawContext.drawTextWithShadow(textRenderer, shorten(line), x, lineY, colorForDebugLine(line));
			lineY += lineHeight;
		}

		if (!ClientDebugData.getEvents().isEmpty()) {
			lineY += 2;
		}

		for (String event : ClientDebugData.getEvents()) {
			drawContext.drawTextWithShadow(textRenderer, shorten(event), x, lineY, EVENT_COLOR);
			lineY += lineHeight;
		}
	}

	private static int colorForDebugLine(String line) {
		if ("Crossed Debug".equals(line)) {
			return HEADER_COLOR;
		}

		if (line.contains("BROKEN") || line.contains("CHAOTIC") || line.contains("ATTACKING") || line.contains("LARGE")) {
			return DANGER_COLOR;
		}

		if (line.contains("STRAINED") || line.contains("SEARCHING") || line.contains("MEDIUM")) {
			return RISKY_COLOR;
		}

		if (line.contains("APPROACHING") || line.contains("ORGANIZED") || line.contains("SMALL")) {
			return NOTICE_COLOR;
		}

		return LOW_COLOR;
	}

	private static String shorten(String value) {
		if (value == null) {
			return "";
		}

		return value.length() <= 84 ? value : value.substring(0, 81) + "...";
	}
}
