package com.branrod.crossednomad.marking;

import java.util.List;
import java.util.Locale;

import com.branrod.crossednomad.CrossedNomad;

import net.minecraft.util.Identifier;

/** The approved flat markings. Each is {@code width} by {@code height} blocks, one 16 px tile per block. */
public enum MarkDesign {
	HANDPRINT_PRESS(1, 1, Finish.BLOOD),
	HANDPRINT_SLIDE_DOWN(1, 2, Finish.BLOOD),
	HANDPRINT_BRUTE(1, 1, Finish.BLOOD),
	CROSS_SINGLE_QUICK(1, 1, Finish.BLOOD),
	CROSS_SINGLE_HEAVY(1, 2, Finish.BLOOD),
	CROSS_DOUBLE_BARRED(1, 1, Finish.BLOOD),
	CROSS_DOUBLE_LARGE_SMALL(2, 2, Finish.BLOOD),
	SCRATCH_RAKE(1, 1, Finish.SCRATCH),
	SCRATCH_DISTANCE(2, 1, Finish.SCRATCH),
	CROSS_CIRCLED_FRENZIED(2, 2, Finish.BLOOD),
	CLAIM_THREE_CREWS(2, 2, Finish.CLAIM),
	CLAIM_STRUCK_OUT(2, 2, Finish.CLAIM),
	FACE_PRESS(1, 1, Finish.BLOOD),
	BOOT_PRINTS(1, 2, Finish.BLOOD),
	NIGHT_TALLY(1, 1, Finish.SCRATCH),
	HEADCOUNT(2, 1, Finish.BLOOD),
	FLOOR_PLAN(2, 2, Finish.BLOOD),
	CREW_HOUNDS(2, 2, Finish.BLOOD),
	CREW_CROWS(2, 2, Finish.BLOOD),
	CREW_WATCHERS(2, 2, Finish.BLOOD),
	CREW_SERPENTS(2, 2, Finish.BLOOD),
	CREW_REAPERS(2, 2, Finish.BLOOD),
	CREW_BUTCHERS(2, 2, Finish.BLOOD),
	CREW_KNIVES(2, 2, Finish.BLOOD),
	CREW_FANGS(2, 2, Finish.BLOOD);

	private final int width;
	private final int height;
	private final List<String> finishes;

	MarkDesign(int width, int height, List<String> finishes) {
		this.width = width;
		this.height = height;
		this.finishes = finishes;
	}

	/** The signature of a crew with this family name, or null for crews that have none. */
	public static MarkDesign signature(String family) {
		String wanted = "crew_" + family;
		for (MarkDesign design : values()) {
			if (design.id().equals(wanted)) {
				return design;
			}
		}
		return null;
	}

	public int width() {
		return this.width;
	}

	public int height() {
		return this.height;
	}

	/** Texture variants, the newest first. */
	public List<String> finishes() {
		return this.finishes;
	}

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	/** The piece at a tile, counted from the top left of the design. */
	public MarkPiece piece(String finish, int column, int row, int turns) {
		if (!this.finishes.contains(finish) || column < 0 || column >= this.width || row < 0 || row >= this.height) {
			throw new IllegalArgumentException(this.id() + " has no tile " + finish + " " + column + "," + row);
		}
		return new MarkPiece(Identifier.of(CrossedNomad.MOD_ID, this.id() + "_" + finish + "_" + column + "_" + row), turns);
	}

	private static final class Finish {
		private static final List<String> BLOOD = List.of("fresh", "dried", "weathered");
		private static final List<String> SCRATCH = List.of("wood", "wood_weathered", "stone", "stone_weathered");
		private static final List<String> CLAIM = List.of("recent", "old");
	}
}
