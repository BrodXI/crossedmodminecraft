package com.branrod.crossednomad.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPieceBlock;
import com.branrod.crossednomad.registry.ModBlocks;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.Baker;
import net.minecraft.client.render.model.ModelBakeSettings;
import net.minecraft.client.render.model.UnbakedModel;
import net.minecraft.client.render.model.json.ModelOverrideList;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.SpriteIdentifier;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import org.joml.Vector3f;

/** Shows every block of the raider camp as the slice of the approved Blockbench model that fills it, odd angles included. */
public final class CampModels {
	private static final int PLAIN = 0;
	private static final int MARK = 1;
	private static final int FLAME = 2;

	private record Mesh(List<SpriteIdentifier> textures, Map<CampLayout.Kind, JsonArray> pieces) {
	}

	private CampModels() {
	}

	public static void register() {
		ModelLoadingPlugin.register(plugin -> {
			Mesh mesh = load();
			for (CampPieceBlock block : List.of(ModBlocks.CAMP_PART, ModBlocks.CAMP_CRATE, ModBlocks.CAMP_LADDER, ModBlocks.CAMP_FIRE)) {
				plugin.registerBlockStateResolver(block, context -> {
					Map<String, UnbakedModel> shared = new HashMap<>();
					for (BlockState state : block.getStateManager().getStates()) {
						CampLayout.Piece piece = block.piece(state);
						boolean marks = piece.marked() && !state.get(CampPieceBlock.CLEAN);
						boolean flames = piece.kind() == CampLayout.Kind.FIRE && state.get(CampPieceBlock.Fire.LIT);
						Direction facing = state.get(CampPieceBlock.FACING);
						context.setModel(state, shared.computeIfAbsent(piece.part() + " " + facing + marks + flames, ignored ->
								new Slice(mesh, mesh.pieces().get(piece.kind()).get(piece.part()).getAsJsonArray(), facing, marks, flames)));
					}
				});
			}
		});
	}

	private static Mesh load() {
		try (InputStream stream = CampModels.class.getResourceAsStream("/assets/crossed_nomad/camp/mesh.json")) {
			JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
			List<SpriteIdentifier> textures = new ArrayList<>();
			for (JsonElement name : root.getAsJsonArray("textures")) {
				textures.add(new SpriteIdentifier(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE,
						Identifier.of(CrossedNomad.MOD_ID, "block/camp/" + name.getAsString())));
			}
			Map<CampLayout.Kind, JsonArray> pieces = new HashMap<>();
			for (CampLayout.Kind kind : CampLayout.Kind.values()) { pieces.put(kind, root.getAsJsonArray(kind.name().toLowerCase(Locale.ROOT))); }
			return new Mesh(textures, pieces);
		} catch (IOException exception) {
			throw new IllegalStateException("The camp mesh is missing from this build", exception);
		}
	}

	private record Slice(Mesh mesh, JsonArray faces, Direction facing, boolean marks, boolean flames) implements UnbakedModel {
		@Override
		public Collection<Identifier> getModelDependencies() { return List.of(); }

		@Override
		public void setParents(Function<Identifier, UnbakedModel> modelLoader) {
		}

		@Override
		public BakedModel bake(Baker baker, Function<SpriteIdentifier, Sprite> textureGetter, ModelBakeSettings rotationContainer) {
			List<BakedQuad> quads = new ArrayList<>();
			Sprite particle = null;
			for (JsonElement element : this.faces) {
				JsonArray face = element.getAsJsonArray();
				int sort = face.get(1).getAsInt();
				Sprite sprite = textureGetter.apply(this.mesh.textures().get(face.get(0).getAsInt()));
				if (particle == null && sort == PLAIN) { particle = sprite; }
				if (sort == MARK && !this.marks || sort == FLAME && !this.flames) { continue; }
				quads.add(quad(face, sprite, sort != FLAME));
			}
			if (particle == null) { particle = textureGetter.apply(this.mesh.textures().getFirst()); }
			return new Baked(List.copyOf(quads), particle);
		}

		private BakedQuad quad(JsonArray face, Sprite sprite, boolean shaded) {
			Vector3f[] at = new Vector3f[4];
			for (int i = 0; i < 4; i++) {
				Vec3d turned = CampLayout.turn(face.get(2 + i * 5).getAsDouble() - 0.5D, face.get(3 + i * 5).getAsDouble(),
						face.get(4 + i * 5).getAsDouble() - 0.5D, this.facing);
				at[i] = new Vector3f((float) turned.x + 0.5F, (float) turned.y, (float) turned.z + 0.5F);
			}
			// The two diagonals also give the right direction for a face that is really a triangle.
			Vector3f normal = new Vector3f(at[2]).sub(at[0]).cross(new Vector3f(at[3]).sub(at[1])).normalize();
			int packed = (Math.round(normal.x * 127.0F) & 255) | (Math.round(normal.y * 127.0F) & 255) << 8 | (Math.round(normal.z * 127.0F) & 255) << 16;
			int[] data = new int[32];
			for (int i = 0; i < 4; i++) {
				data[i * 8] = Float.floatToRawIntBits(at[i].x);
				data[i * 8 + 1] = Float.floatToRawIntBits(at[i].y);
				data[i * 8 + 2] = Float.floatToRawIntBits(at[i].z);
				data[i * 8 + 3] = -1;
				data[i * 8 + 4] = Float.floatToRawIntBits(sprite.getFrameU(face.get(5 + i * 5).getAsFloat()));
				data[i * 8 + 5] = Float.floatToRawIntBits(sprite.getFrameV(face.get(6 + i * 5).getAsFloat()));
				data[i * 8 + 7] = packed;
			}
			return new BakedQuad(data, -1, Direction.getFacing(normal.x, normal.y, normal.z), sprite, shaded);
		}
	}

	private record Baked(List<BakedQuad> quads, Sprite particle) implements BakedModel {
		@Override
		public List<BakedQuad> getQuads(BlockState state, Direction face, Random random) { return face == null ? this.quads : List.of(); }

		@Override
		public boolean useAmbientOcclusion() { return false; }

		@Override
		public boolean hasDepth() { return false; }

		@Override
		public boolean isSideLit() { return true; }

		@Override
		public boolean isBuiltin() { return false; }

		@Override
		public Sprite getParticleSprite() { return this.particle; }

		@Override
		public ModelTransformation getTransformation() { return ModelTransformation.NONE; }

		@Override
		public ModelOverrideList getOverrides() { return ModelOverrideList.EMPTY; }
	}
}
