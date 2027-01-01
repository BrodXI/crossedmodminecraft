package com.branrod.crossednomad.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.branrod.crossednomad.CrossedNomad;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

import net.fabricmc.loader.api.FabricLoader;

public final class ConfigManager {
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();
	private static final String FILE_NAME = "crossed_nomad.json";
	private static volatile CrossedNomadConfig config = CrossedNomadConfig.createDefault();

	private ConfigManager() {
	}

	public static synchronized void load() {
		load(getConfigPath());
	}

	static synchronized void load(Path path) {
		CrossedNomadConfig loaded = null;
		boolean shouldSave = false;

		try {
			Files.createDirectories(path.getParent());
			boolean exists = Files.exists(path);
			if (exists) {
				try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
					loaded = GSON.fromJson(reader, CrossedNomadConfig.class);
				}
			} else {
				shouldSave = true;
			}

			if (loaded == null) {
				loaded = CrossedNomadConfig.createDefault();
			}

			loaded.validate();
		} catch (Exception exception) {
			// A malformed hand-edited config is recoverable and should not flood the
			// server log with a Gson stack trace on every startup. Use defaults only in
			// memory; never destroy the bytes the user may need to repair.
			CrossedNomad.LOGGER.warn("Failed to load {}; using safe in-memory defaults and leaving the file unchanged ({})", path, describeLoadFailure(exception));
			loaded = CrossedNomadConfig.createDefault();
			shouldSave = false;
		}

		config = loaded;
		if (!shouldSave) {
			return;
		}

		try {
			save(path, config);
		} catch (RuntimeException saveException) {
			// A read-only or temporarily unwritable config directory must not discard a
			// successfully loaded configuration for the rest of this server session.
			CrossedNomad.LOGGER.warn("Using in-memory config; failed to write {} ({})", path, describeLoadFailure(saveException));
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

	public static CrossedNomadConfig get() {
		return config;
	}

	public static Path getConfigPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
	}

	/** Sets this one line of the file and leaves the rest as it was written. @return whether it will still be so after a restart */
	public static synchronized boolean setSceneMenuKey(boolean enabled) { return setSceneMenuKey(getConfigPath(), enabled); }

	static synchronized boolean setSceneMenuKey(Path path, boolean enabled) {
		config.menu.sceneMenuKeyEnabled = enabled;
		try {
			JsonObject written;
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { written = GSON.fromJson(reader, JsonObject.class); }
			if (!written.has("menu")) { written.add("menu", new JsonObject()); }
			written.getAsJsonObject("menu").addProperty("sceneMenuKeyEnabled", enabled);
			save(path, written);
			return true;
		} catch (Exception exception) {
			CrossedNomad.LOGGER.warn("The scene menu's key is only set until the game closes; failed to write {} ({})", path, describeLoadFailure(exception));
			return false;
		}
	}

	private static void save(Path path, Object what) {
		Path temporary = path.resolveSibling(FILE_NAME + ".tmp");

		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				GSON.toJson(what, writer);
			}
			try {
				Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException exception) {
				Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException exception) {
			throw new IllegalStateException("Unable to write Crossed Nomad config", exception);
		} finally {
			try {
				Files.deleteIfExists(temporary);
			} catch (IOException ignored) {
				// A failed cleanup cannot invalidate an already written config.
			}
		}
	}
}
