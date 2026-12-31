package com.branrod.crossednomad.network;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import com.branrod.crossednomad.CrossedNomad;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Both sides need the very same build: the version number stays while blocks and bodies change, and then a game shows wrong
 * blocks or stops. A game announces the channels it knows when it joins, so a channel named after the build says it all.
 */
public record SameBuild() implements CustomPayload {
	public static final CustomPayload.Id<SameBuild> ID = new CustomPayload.Id<>(Identifier.of(CrossedNomad.MOD_ID, "build/" + fingerprint()));

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }

	static void register() {
		PayloadTypeRegistry.configurationS2C().register(ID, PacketCodec.<PacketByteBuf, SameBuild>unit(new SameBuild()));
		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
			if (ServerConfigurationNetworking.canSend(handler, ID)) { return; }
			CrossedNomad.LOGGER.info("Turned somebody away whose game does not have this build of Crossed Nomad");
			// Not translated: the other game may not know the words.
			handler.disconnect(Text.literal("This server runs another build of Crossed Nomad than your game.\nUse the same mod file as the server."));
		});
	}

	/** Names and contents of everything in the mod, whether it is a file or, while developing, folders. */
	private static String fingerprint() {
		CRC32 sum = new CRC32();
		for (Path root : FabricLoader.getInstance().getModContainer(CrossedNomad.MOD_ID).orElseThrow().getRootPaths()) {
			try (Stream<Path> found = Files.walk(root)) {
				List<Path> files = found.filter(Files::isRegularFile).sorted((one, other) -> root.relativize(one).toString().replace('\\', '/').compareTo(root.relativize(other).toString().replace('\\', '/'))).toList();
				for (Path file : files) {
					sum.update(root.relativize(file).toString().replace('\\', '/').getBytes(java.nio.charset.StandardCharsets.UTF_8));
					sum.update(Files.readAllBytes(file));
				}
			} catch (IOException exception) {
				throw new UncheckedIOException(exception);
			}
		}
		return Long.toHexString(sum.getValue());
	}
}
