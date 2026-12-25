package com.branrod.crossednomad.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;

/**
 * Who the ordinary Crossed used to be. Geometry and textures are written by {@code research/models/crossed_people/build.py};
 * everything hangs from the vanilla biped joints, so every Crossed animation drives it.
 */
public final class CrossedPeople {
	/** Pieces that make way for armor worn over them. */
	static final String HAIR = "hair";
	static final String COAT = "coat";
	static final String BOOT = "boot";
	private static final int ATLAS = 128;
	private static final String PATH = "/assets/crossed_nomad/crossed_people.json";
	static final List<Person> ALL = load();

	record Person(String name, EntityModelLayer layer, Identifier texture, JsonArray cubes) {
		TexturedModelData model() {
			ModelData data = new ModelData();
			ModelPartData root = data.getRoot();
			// BipedEntityModel requires a hat; these wear theirs on the head.
			root.addChild("hat", ModelPartBuilder.create(), ModelTransform.NONE);
			Map<String, ModelPartBuilder> builders = new HashMap<>();
			for (String part : List.of("head", "body", "right_arm", "left_arm", "right_leg", "left_leg")) {
				builders.put(part, ModelPartBuilder.create());
				for (String group : List.of(HAIR, COAT, BOOT)) { builders.put(part + "/" + group, ModelPartBuilder.create()); }
			}
			for (JsonElement element : this.cubes) {
				JsonObject cube = element.getAsJsonObject();
				if (!cube.has("rotation")) { box(builders.get(parent(cube)), cube); }
			}
			Map<String, ModelPartData> parts = new HashMap<>();
			joint(root, builders, parts, "head", 0.0F, 0.0F);
			joint(root, builders, parts, "body", 0.0F, 0.0F);
			joint(root, builders, parts, "right_arm", -5.0F, 2.0F);
			joint(root, builders, parts, "left_arm", 5.0F, 2.0F);
			joint(root, builders, parts, "right_leg", -1.9F, 12.0F);
			joint(root, builders, parts, "left_leg", 1.9F, 12.0F);
			for (int i = 0; i < this.cubes.size(); i++) {
				JsonObject cube = this.cubes.get(i).getAsJsonObject();
				if (!cube.has("rotation")) { continue; }
				JsonArray pivot = cube.getAsJsonArray("pivot");
				JsonArray turn = cube.getAsJsonArray("rotation");
				parts.get(parent(cube)).addChild("turned_" + i, box(ModelPartBuilder.create(), cube), ModelTransform.of(
						at(pivot, 0), at(pivot, 1), at(pivot, 2), at(turn, 0), at(turn, 1), at(turn, 2)));
			}
			return TexturedModelData.of(data, ATLAS, ATLAS);
		}

		private static void joint(ModelPartData root, Map<String, ModelPartBuilder> builders, Map<String, ModelPartData> parts,
				String name, float x, float y) {
			ModelPartData part = root.addChild(name, builders.get(name), ModelTransform.pivot(x, y, 0.0F));
			parts.put(name, part);
			for (String group : List.of(HAIR, COAT, BOOT)) {
				parts.put(name + "/" + group, part.addChild(group, builders.get(name + "/" + group), ModelTransform.NONE));
			}
		}

		/** Sleeves and beards stay on under armor, so they belong to the limb itself. */
		private static String parent(JsonObject cube) {
			String part = cube.get("part").getAsString();
			String group = cube.has("group") ? cube.get("group").getAsString() : "";
			return List.of(HAIR, COAT, BOOT).contains(group) ? part + "/" + group : part;
		}

		private static ModelPartBuilder box(ModelPartBuilder builder, JsonObject cube) {
			JsonArray uv = cube.getAsJsonArray("uv");
			JsonArray origin = cube.getAsJsonArray("origin");
			JsonArray size = cube.getAsJsonArray("size");
			return builder.uv(uv.get(0).getAsInt(), uv.get(1).getAsInt()).cuboid(at(origin, 0), at(origin, 1), at(origin, 2),
					at(size, 0), at(size, 1), at(size, 2), new Dilation(cube.get("inflate").getAsFloat()));
		}

		private static float at(JsonArray array, int index) { return array.get(index).getAsFloat(); }
	}

	private CrossedPeople() {
	}

	public static void registerLayers() {
		ALL.forEach(person -> EntityModelLayerRegistry.registerModelLayer(person.layer(), person::model));
	}

	/** The same body is the same person for good: the UUID survives saving, and the population gives it back to a returning member. */
	static int of(UUID id) {
		long bits = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
		bits = (bits ^ bits >>> 33) * 0xff51afd7ed558ccdL;
		bits ^= bits >>> 33;
		return (int) Math.floorMod(bits, (long) ALL.size());
	}

	private static List<Person> load() {
		try (InputStream stream = CrossedPeople.class.getResourceAsStream(PATH)) {
			if (stream == null) { throw new IllegalStateException("Missing " + PATH); }
			List<Person> people = new ArrayList<>();
			for (JsonElement element : JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonArray()) {
				JsonObject json = element.getAsJsonObject();
				String name = json.get("name").getAsString();
				people.add(new Person(name, new EntityModelLayer(Identifier.of(CrossedNomad.MOD_ID, "crossed_people/" + name), "main"),
						Identifier.of(CrossedNomad.MOD_ID, "textures/entity/crossed_people/" + name + ".png"), json.getAsJsonArray("cubes")));
			}
			return List.copyOf(people);
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}
}
