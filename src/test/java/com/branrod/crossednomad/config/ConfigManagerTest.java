package com.branrod.crossednomad.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ConfigManagerTest {
	@TempDir
	Path tempDir;

	@Test
	void existingValidConfigLoadsWithoutRewritingUnknownFields() throws Exception {
		Path configPath = this.tempDir.resolve("crossed_nomad.json");
		byte[] customized = ("{\n"
				+ "  \"spawning\": { \"scatteredSpawnWeight\": 99 },\n"
				+ "  \"futureSection\": { \"sentinel\": 123 }\n"
				+ "}\n").getBytes(StandardCharsets.UTF_8);
		Files.write(configPath, customized);

		ConfigManager.load(configPath);

		assertEquals(99, ConfigManager.get().spawning.scatteredSpawnWeight);
		assertEquals(19, ConfigManager.get().spawning.wildCrossedSpawnWeight);
		assertArrayEquals(customized, Files.readAllBytes(configPath));
	}

	@Test
	void missingConfigCreatesDefaults() throws Exception {
		Path configPath = this.tempDir.resolve("crossed_nomad.json");

		ConfigManager.load(configPath);

		assertEquals(42, ConfigManager.get().spawning.scatteredSpawnWeight);
		assertEquals(19, ConfigManager.get().spawning.wildCrossedSpawnWeight);
		assertTrue(Files.exists(configPath));
	}

	@Test
	void malformedConfigUsesDefaultsWithoutChangingUserBytes() throws Exception {
		Path configPath = this.tempDir.resolve("crossed_nomad.json");
		byte[] malformed = "{\n  \"spawning\": { \"scatteredSpawnWeight\": 99 },\n".getBytes(StandardCharsets.UTF_8);
		Files.write(configPath, malformed);

		ConfigManager.load(configPath);

		assertEquals(42, ConfigManager.get().spawning.scatteredSpawnWeight);
		assertArrayEquals(malformed, Files.readAllBytes(configPath));
	}
}
