package com.branrod.crossednomad.structure;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import com.branrod.crossednomad.structure.design.Encampment;
import com.branrod.crossednomad.structure.design.HillsideHideout;
import com.branrod.crossednomad.structure.design.NamedStronghold;
import com.branrod.crossednomad.structure.design.RaiderCamp;
import com.branrod.crossednomad.structure.design.ScoutPost;

/** All kinds of structure there are, and the drawings of those in use. */
public final class Structures {
	private static final int REMEMBERED = 64;
	/** A drawing that does not work out is thrown away for the next one. Which one that is follows from the seed as well. */
	private static final int ATTEMPTS = 64;

	private record Key(String design, int seed) {
	}

	private static final Map<String, StructureDefinition> ALL = new LinkedHashMap<>();
	private static final Map<Key, DrawnBlueprint> DRAWN = new LinkedHashMap<>(16, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Key, DrawnBlueprint> eldest) { return size() > REMEMBERED; }
	};

	static {
		register(new RaiderCamp());
		register(new HillsideHideout());
		register(new ScoutPost());
		register(new NamedStronghold(true));
		register(new NamedStronghold(false));
		register(Encampment.scattered());
		register(Encampment.pack());
	}

	private Structures() {
	}

	public static void register(StructureDefinition definition) {
		if (ALL.putIfAbsent(definition.id(), definition) != null) { throw new IllegalArgumentException("twice: " + definition.id()); }
	}

	public static Map<String, StructureDefinition> all() { return Collections.unmodifiableMap(ALL); }

	public static StructureDefinition get(String id) { return ALL.get(id); }

	/** The drawing for this seed. The same every time, on every machine. */
	public static synchronized DrawnBlueprint draw(String design, int seed) { return DRAWN.computeIfAbsent(new Key(design, seed), key -> drawAnew(ALL.get(design), seed)); }

	static DrawnBlueprint drawAnew(StructureDefinition definition, int seed) {
		String last = "";
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			var dice = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + attempt);
			Canvas canvas = new Canvas(dice.nextBoolean());
			try {
				definition.draw(canvas, dice);
			} catch (Canvas.Conflict conflict) {
				last = conflict.getMessage();
				continue;
			}
			DrawnBlueprint blueprint = new DrawnBlueprint(definition, canvas);
			List<String> problems = BlueprintCheck.problems(blueprint);
			if (problems.isEmpty()) { return blueprint; }
			last = problems.toString();
		}
		throw new IllegalStateException(definition.id() + " cannot be drawn from " + seed + ": " + last);
	}
}
