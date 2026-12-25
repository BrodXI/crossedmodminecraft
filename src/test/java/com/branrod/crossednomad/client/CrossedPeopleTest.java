package com.branrod.crossednomad.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Random;
import java.util.UUID;

import javax.imageio.ImageIO;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.client.model.ModelPart;
import org.junit.jupiter.api.Test;

class CrossedPeopleTest {
	@Test
	void everybodyHasABodyOnVanillaJointsAndATexture() throws Exception {
		assertEquals(6, CrossedPeople.ORDINARY.size());
		assertEquals(2, CrossedPeople.HUNTERS.size());
		assertEquals(2, CrossedPeople.NAMED.size());
		assertEquals(10, CrossedPeople.ALL.size());
		for (CrossedPeople.Person person : CrossedPeople.ALL) {
			ModelPart root = person.model().createModel();
			new CrossedPersonModel<>(root);
			assertPivot(root.getChild("head"), 0.0F, 0.0F);
			assertPivot(root.getChild("body"), 0.0F, 0.0F);
			assertPivot(root.getChild("right_arm"), -5.0F, 2.0F);
			assertPivot(root.getChild("left_arm"), 5.0F, 2.0F);
			assertPivot(root.getChild("right_leg"), -2.0F, 12.0F);
			assertPivot(root.getChild("left_leg"), 2.0F, 12.0F);
			try (InputStream stream = getClass().getResourceAsStream("/assets/crossed_nomad/" + person.texture().getPath())) {
				assertNotNull(stream, person.name());
				BufferedImage image = ImageIO.read(stream);
				assertEquals(256, image.getWidth());
				assertEquals(256, image.getHeight());
			}
			for (JsonElement element : person.cubes()) {
				JsonObject cube = element.getAsJsonObject();
				JsonArray uv = cube.getAsJsonArray("uv");
				JsonArray size = cube.getAsJsonArray("size");
				assertTrue(uv.get(0).getAsInt() + 2 * (size.get(0).getAsInt() + size.get(2).getAsInt()) <= 128, person.name());
				assertTrue(uv.get(1).getAsInt() + size.get(1).getAsInt() + size.get(2).getAsInt() <= 128, person.name());
			}
		}
	}

	@Test
	void aBodyStaysTheSamePersonAndACrowdIsMixed() {
		Random random = new Random(5L);
		int[] seen = new int[CrossedPeople.ORDINARY.size()];
		for (int i = 0; i < 6000; i++) {
			UUID id = new UUID(random.nextLong(), random.nextLong());
			int person = CrossedPeople.of(id, seen.length);
			assertEquals(person, CrossedPeople.of(UUID.fromString(id.toString()), seen.length));
			seen[person]++;
		}
		for (int count : seen) { assertTrue(count > 850 && count < 1150, "uneven: " + count); }
	}

	private static void assertPivot(ModelPart part, float x, float y) {
		assertEquals(x, part.pivotX, 0.001F);
		assertEquals(y, part.pivotY, 0.001F);
		assertEquals(0.0F, part.pivotZ, 0.001F);
	}
}
