package com.branrod.crossednomad.multiplayer;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.marking.BaseMarkings;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** What there is to see around one player, written down the same way by the server and by that player's game. */
public final class Sight {
	private static final int AROUND = 20;

	private Sight() { }

	public static PrintWriter open(String side) {
		try {
			Path file = Path.of(System.getProperty("crossed.multiplayer.out", "sight")).resolve(side + ".tsv");
			Files.createDirectories(file.getParent());
			return new PrintWriter(Files.newBufferedWriter(file));
		} catch (IOException exception) {
			throw new IllegalStateException(exception);
		}
	}

	/** time, player, E, body, x, y, z, vehicle, everything the game keeps in step, equipment. */
	public static void body(PrintWriter out, long time, String player, Entity one) {
		if (!(one instanceof Crossed) && !(one instanceof BoatEntity)) { return; }
		StringBuilder worn = new StringBuilder();
		if (one instanceof Crossed crossed) { for (EquipmentSlot slot : EquipmentSlot.values()) { worn.append(crossed.getEquippedStack(slot).getItem()).append(' '); } }
		StringBuilder kept = new StringBuilder();
		List<DataTracker.SerializedEntry<?>> entries = one.getDataTracker().getChangedEntries();
		if (entries != null) { for (DataTracker.SerializedEntry<?> entry : entries) { kept.append(entry.id()).append('=').append(entry.value()).append(';'); } }
		out.printf(Locale.ROOT, "%d\t%s\tE\t%s\t%.3f\t%.3f\t%.3f\t%s\t%s\t%s%n", time, player, one.getUuid(), one.getX(), one.getY(), one.getZ(),
				one.getVehicle() == null ? "-" : one.getVehicle().getUuid(), kept, worn);
	}

	/** time, player, B, place, block, marks: the mod's own blocks and every mark nearby. */
	public static void blocks(PrintWriter out, long time, String player, World world, BlockPos middle) {
		for (BlockPos pos : BlockPos.iterate(middle.add(-AROUND, -4, -AROUND), middle.add(AROUND, 8, AROUND))) {
			BlockState state = world.getBlockState(pos);
			if (state.isAir()) { continue; }
			var marks = BaseMarkings.get(world, pos);
			boolean ours = Registries.BLOCK.getId(state.getBlock()).getNamespace().equals("crossed_nomad");
			if (!ours && marks.isEmpty()) { continue; }
			out.printf("%d\t%s\tB\t%s\t%s\t%s%n", time, player, pos.toShortString(), state, marks);
		}
		out.printf("%d\t%s\tBLOCKS%n", time, player);
	}
}
