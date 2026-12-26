package com.branrod.crossednomad.marking;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.util.math.BlockPos;

/** Every marked block of one chunk. Immutable, because attachments sync and save on replacement. */
public record ChunkMarks(Map<BlockPos, BlockMarks> blocks) {
	private record Entry(BlockPos pos, BlockMarks marks) {
		private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
				BlockMarks.CODEC.fieldOf("faces").forGetter(Entry::marks)).apply(instance, Entry::new));
	}

	public static final ChunkMarks NONE = new ChunkMarks(Map.of());
	public static final Codec<ChunkMarks> CODEC = Entry.CODEC.listOf().xmap(ChunkMarks::fromEntries, ChunkMarks::entries);
	public static final PacketCodec<ByteBuf, ChunkMarks> PACKET_CODEC = PacketCodecs
			.<ByteBuf, BlockPos, BlockMarks, Map<BlockPos, BlockMarks>>map(
					HashMap::new, BlockPos.PACKET_CODEC, BlockMarks.PACKET_CODEC)
			.xmap(ChunkMarks::new, ChunkMarks::blocks);

	public ChunkMarks {
		blocks = Map.copyOf(blocks);
	}

	private static ChunkMarks fromEntries(List<Entry> entries) {
		Map<BlockPos, BlockMarks> blocks = new HashMap<>();
		entries.forEach(entry -> blocks.put(entry.pos().toImmutable(), entry.marks()));
		return new ChunkMarks(blocks);
	}

	private List<Entry> entries() {
		return this.blocks.entrySet().stream().map(entry -> new Entry(entry.getKey(), entry.getValue())).toList();
	}

	public BlockMarks get(BlockPos pos) {
		return this.blocks.getOrDefault(pos, BlockMarks.NONE);
	}

	ChunkMarks with(BlockPos pos, BlockMarks marks) {
		Map<BlockPos, BlockMarks> changed = new HashMap<>(this.blocks);
		if (marks.isEmpty()) {
			changed.remove(pos);
		} else {
			changed.put(pos.toImmutable(), marks);
		}
		return new ChunkMarks(changed);
	}

	public void forEach(BiConsumer<BlockPos, BlockMarks> action) {
		this.blocks.forEach(action);
	}
}
