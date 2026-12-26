package com.branrod.crossednomad.client;

import java.util.Map;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.BlockMarks;
import com.branrod.crossednomad.marking.ChunkMarks;
import com.branrod.crossednomad.marking.MarkPiece;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.TexturedRenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.WorldChunk;

/** Draws markings as a thin layer over the block's own faces, in the world and on items. */
public final class MarkingRenderer {
	private static final int MAX_CHUNK_RADIUS = 10;
	private static final float ITEM_LIFT = 0.004F;

	private MarkingRenderer() {
	}

	public static void register() {
		WorldRenderEvents.AFTER_ENTITIES.register(MarkingRenderer::renderWorld);
	}

	private static void renderWorld(WorldRenderContext context) {
		ClientWorld world = context.world();
		VertexConsumerProvider consumers = context.consumers();
		MatrixStack matrices = context.matrixStack();
		if (consumers == null || matrices == null) {
			return;
		}
		Vec3d camera = context.camera().getPos();
		ChunkPos center = new ChunkPos(BlockPos.ofFloored(camera));
		int radius = Math.min(MAX_CHUNK_RADIUS, MinecraftClient.getInstance().options.getClampedViewDistance());
		for (int x = center.x - radius; x <= center.x + radius; x++) {
			for (int z = center.z - radius; z <= center.z + radius; z++) {
				WorldChunk chunk = world.getChunkManager().getWorldChunk(x, z);
				ChunkMarks marks = chunk == null ? null : chunk.getAttached(BaseMarkings.CHUNK_MARKS);
				if (marks != null) {
					marks.forEach((pos, block) -> {
						if (context.frustum() == null || context.frustum().isVisible(new Box(pos))) {
							renderBlock(world, pos, block, camera, context, matrices, consumers);
						}
					});
				}
			}
		}
	}

	private static void renderBlock(ClientWorld world, BlockPos pos, BlockMarks marks, Vec3d camera,
			WorldRenderContext context, MatrixStack matrices, VertexConsumerProvider consumers) {
		BlockState state = world.getBlockState(pos);
		boolean moving = state.isOf(Blocks.MOVING_PISTON);
		double dx = pos.getX() - camera.x;
		double dy = pos.getY() - camera.y;
		double dz = pos.getZ() - camera.z;
		// Depth precision falls with distance, so the layer has to stand off a little further there.
		float lift = 0.001F + (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * 0.0004F;
		matrices.push();
		matrices.translate(dx, dy, dz);
		if (moving && world.getBlockEntity(pos) instanceof PistonBlockEntity piston) {
			float delta = context.tickCounter().getTickDelta(false);
			matrices.translate(piston.getRenderOffsetX(delta), piston.getRenderOffsetY(delta), piston.getRenderOffsetZ(delta));
		}
		for (Map.Entry<Direction, MarkPiece> entry : marks.faces().entrySet()) {
			Direction face = entry.getKey();
			BlockPos front = pos.offset(face);
			// The client can be a moment ahead of the server's marks, for example while breaking.
			if (!moving && !BaseMarkings.canHold(state, face)
					|| world.getBlockState(front).isOpaqueFullCube(world, front)) {
				continue;
			}
			float shade = world.getBrightness(face, true);
			quad(matrices.peek(), consumers.getBuffer(RenderLayer.getCutout()), face, entry.getValue(), lift, shade,
					WorldRenderer.getLightmapCoordinates(world, front), OverlayTexture.DEFAULT_UV);
		}
		matrices.pop();
	}

	public static void renderItem(BlockMarks marks, MatrixStack matrices, VertexConsumerProvider consumers, int light,
			int overlay) {
		VertexConsumer consumer = consumers.getBuffer(TexturedRenderLayers.getEntityCutout());
		marks.faces().forEach((face, piece) -> quad(matrices.peek(), consumer, face, piece, ITEM_LIFT, 1.0F, light, overlay));
	}

	private static void quad(MatrixStack.Entry entry, VertexConsumer consumer, Direction face, MarkPiece piece, float lift,
			float shade, int light, int overlay) {
		Sprite sprite = MinecraftClient.getInstance().getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE)
				.apply(piece.tile().withPrefixedPath("block/marking/"));
		boolean wall = face.getAxis().isHorizontal();
		Direction up = wall ? Direction.UP : piece.up();
		Direction right = wall ? face.rotateYCounterclockwise()
				: face == Direction.UP ? up.rotateYClockwise() : up.rotateYCounterclockwise();
		// Counter-clockwise from the bottom left, as seen from outside the block.
		corner(entry, consumer, face, up, right, -0.5F, -0.5F, lift, shade, sprite.getMinU(), sprite.getMaxV(), light, overlay);
		corner(entry, consumer, face, up, right, 0.5F, -0.5F, lift, shade, sprite.getMaxU(), sprite.getMaxV(), light, overlay);
		corner(entry, consumer, face, up, right, 0.5F, 0.5F, lift, shade, sprite.getMaxU(), sprite.getMinV(), light, overlay);
		corner(entry, consumer, face, up, right, -0.5F, 0.5F, lift, shade, sprite.getMinU(), sprite.getMinV(), light, overlay);
	}

	private static void corner(MatrixStack.Entry entry, VertexConsumer consumer, Direction face, Direction up,
			Direction right, float across, float along, float lift, float shade, float u, float v, int light, int overlay) {
		float out = 0.5F + lift;
		consumer.vertex(entry,
						0.5F + face.getOffsetX() * out + right.getOffsetX() * across + up.getOffsetX() * along,
						0.5F + face.getOffsetY() * out + right.getOffsetY() * across + up.getOffsetY() * along,
						0.5F + face.getOffsetZ() * out + right.getOffsetZ() * across + up.getOffsetZ() * along)
				.color(shade, shade, shade, 1.0F).texture(u, v).overlay(overlay).light(light)
				.normal(entry, face.getOffsetX(), face.getOffsetY(), face.getOffsetZ());
	}

	static Identifier texture(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, "textures/" + path + ".png");
	}
}
