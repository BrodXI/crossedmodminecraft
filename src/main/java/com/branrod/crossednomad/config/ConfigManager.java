package com.branrod.crossednomad.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.branrod.crossednomad.CrossedNomad;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.fabricmc.loader.api.FabricLoader;

public final class ConfigManager {
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();
	private static final String FILE_NAME = "crossed_nomad.json";
	private static CrossedNomadConfig config = CrossedNomadConfig.createDefault();

	private ConfigManager() {
	}

	public static synchronized void load() {
		Path path = getConfigPath();
		CrossedNomadConfig loaded = null;

		try {
			Files.createDirectories(path.getParent());

			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
					loaded = GSON.fromJson(reader, CrossedNomadConfig.class);
				}
			}

			if (loaded == null) {
				loaded = CrossedNomadConfig.createDefault();
			}

			loaded.validate();
			config = loaded;
			save();
		} catch (Exception exception) {
			// A malformed hand-edited config is recoverable and should not flood the
			// server log with a Gson stack trace on every startup. Keep one concise,
			// actionable line while still making it clear that defaults replaced it.
			CrossedNomad.LOGGER.warn("Failed to load {}; replaced with safe defaults ({})", path, describeLoadFailure(exception));
			config = CrossedNomadConfig.createDefault();
			try {
				save();
			} catch (RuntimeException saveException) {
				CrossedNomad.LOGGER.warn("Failed to write default {}", path, saveException);
			}
		}
	}

	private static String describeLoadFailure(Exception exception) {
		String message = exception.getMessage();

		if (message == null || message.isBlank()) {
			return exception.getClass().getSimpleName();
		}

		String singleLine = message.replace('\r', ' ').replace('\n', ' ').trim();
		return singleLine.length() <= 180 ? singleLine : singleLine.substring(0, 177) + "...";
	}

	public static synchronized CrossedNomadConfig get() {
		return config;
	}

	public static Path getConfigPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
	}

	private static void save() {
		Path path = getConfigPath();

		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(config, writer);
			}
		} catch (IOException exception) {
			throw new IllegalStateException("Unable to write Crossed Nomad config", exception);
		}
	}
}
