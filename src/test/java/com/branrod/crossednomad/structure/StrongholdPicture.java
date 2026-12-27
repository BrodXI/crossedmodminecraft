package com.branrod.crossednomad.structure;

import java.util.SplittableRandom;
import java.util.TreeMap;

import net.minecraft.util.math.BlockPos;

/** Not a test: prints what a few strongholds look like from above, a letter for each part, and how often a drawing fails. */
final class StrongholdPicture {
	private StrongholdPicture() {
	}

	public static void main(String[] arguments) {
		StructureDefinition definition = Structures.get(arguments[0]);
		TreeMap<String, Integer> why = new TreeMap<>();
		int good = 0;
		int all = 1500;
		long start = System.nanoTime();
		for (int seed = 0; seed < all; seed++) {
			var dice = new SplittableRandom(seed);
			Canvas canvas = new Canvas(dice.nextBoolean());
			try {
				definition.draw(canvas, dice);
				var problems = BlueprintCheck.problems(new DrawnBlueprint(definition, canvas));
				if (problems.isEmpty()) { good++; } else { why.merge(problems.get(0).replaceAll("-?\\d+(\\.\\d+)?", "#"), 1, Integer::sum); }
			} catch (Canvas.Conflict conflict) { why.merge(conflict.getMessage().replaceAll("at .*:", "") + (System.getenv("WHERE") == null ? "" : java.util.Arrays.stream(conflict.getStackTrace()).limit(9).map(at -> at.getMethodName() + at.getLineNumber()).toList()), 1, Integer::sum); }
		}
		System.out.println(good + " of " + all + " drawings work, " + (System.nanoTime() - start) / 1000L / all + " us each");
		why.entrySet().stream().sorted((one, two) -> two.getValue() - one.getValue()).limit(12).forEach(System.out::println);
		for (int i = 1; i < arguments.length; i++) {
			DrawnBlueprint print = Structures.draw(arguments[0], Integer.parseInt(arguments[i]));
			System.out.println(arguments[0] + " " + arguments[i] + ": " + print.cells().size() + " blocks, " + print.steps().size() + " steps, " + print.spots().size() + " spots, " + print.patrol().size() + " corners");
			for (int z = -print.reach(); z <= print.reach(); z++) {
				StringBuilder line = new StringBuilder();
				for (int x = -print.reach(); x <= print.reach(); x++) {
					StructurePiece piece = null;
					for (int y = 0; y < 3 && piece == null; y++) { piece = print.cells().get(new BlockPos(x, y, z)); }
					String id = piece == null ? "" : piece.specs().get(0).id();
					line.append(piece != null ? id.contains("cot") ? 'z' : id.contains("campfire") ? '*' : id.contains("ladder") ? '#' : id.contains("bench") ? '=' : switch (piece.part()) {
						case RAMPART -> 'W';
						case FENCE -> 'f';
						case HALL -> 'H';
						case QUARTERS -> 'Q';
						case SHELTER -> 's';
						case STORES -> 'c';
						case TOWER -> 'T';
						case WATCH -> 'N';
						case TROPHIES -> 'x';
						case CROSS -> '+';
						case BOARD -> 'B';
						default -> 'o';
					} : print.inside(x + 0.5D, z + 0.5D) ? '.' : ' ');
				}
				System.out.println(line);
			}
		}
	}
}
