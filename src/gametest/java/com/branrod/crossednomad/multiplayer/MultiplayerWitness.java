package com.branrod.crossednomad.multiplayer;

import java.io.PrintWriter;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.Entity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** A real game that joins the server of {@code tools/multiplayer/run.py}, does as it is told and writes down what it sees. */
public final class MultiplayerWitness implements ClientModInitializer {
	private static final String SERVER = System.getProperty("crossed.multiplayer.join");
	private PrintWriter out;
	private long last = -1L;
	private int away;
	private int sneak;

	@Override
	public void onInitializeClient() {
		if (SERVER == null) { return; }
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ClientReceiveMessageEvents.GAME.register((text, overlay) -> {
			if (text.getString().startsWith("!")) { obey(MinecraftClient.getInstance(), text.getString().substring(1).split(" ")); }
		});
	}

	private void obey(MinecraftClient client, String[] words) {
		switch (words[0]) {
			case "use" -> {
				BlockPos pos = new BlockPos(Integer.parseInt(words[1]), Integer.parseInt(words[2]), Integer.parseInt(words[3]));
				say("use " + client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false)));
			}
			case "sneak" -> this.sneak = 10;
			case "shot" -> ScreenshotRecorder.saveScreenshot(client.runDirectory, words[1] + ".png", client.getFramebuffer(), text -> { });
			case "end" -> {
				this.out.close();
				client.scheduleStop();
			}
			default -> throw new IllegalArgumentException(words[0]);
		}
	}

	private void tick(MinecraftClient client) {
		client.options.sneakKey.setPressed(this.sneak-- > 0);
		if (client.world == null || client.player == null) {
			if (client.currentScreen instanceof DisconnectedScreen && this.away == 0) { say("disconnected"); }
			boolean out = client.currentScreen instanceof DisconnectedScreen || client.currentScreen instanceof TitleScreen;
			if (out && ++this.away >= 60) {
				this.away = 0;
				ConnectScreen.connect(new TitleScreen(), client, ServerAddress.parse(SERVER), new ServerInfo("test", SERVER, ServerInfo.ServerType.OTHER), false, null);
			}
			return;
		}
		if (client.currentScreen instanceof DeathScreen) {
			client.player.requestRespawn();
			client.setScreen(null);
		}
		if (this.out == null) { this.out = Sight.open(client.getSession().getUsername()); }
		long time = client.world.getTime();
		if (time == this.last) { return; }
		this.last = time;
		String name = client.getSession().getUsername();
		for (Entity entity : client.world.getEntities()) { Sight.body(this.out, time, name, entity); }
		if (time % 100L == 0L) { Sight.blocks(this.out, time, name, client.world, client.player.getBlockPos()); }
	}

	private static void say(String text) { System.out.println("WITNESS " + text); }
}
