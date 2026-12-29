package com.branrod.crossednomad.structure;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.branrod.crossednomad.camp.CampPlan.Column;

/** The ground of a structure before anything stands on it: some rectangles put together and some cut off again. */
public final class Plot {
	private static final Comparator<Column> ORDER = Comparator.comparingInt(Column::x).thenComparingInt(Column::z);
	private final Set<Column> cells = new TreeSet<>(ORDER);

	/** Both corners belong to it. */
	public Plot add(int x0, int z0, int x1, int z1) {
		for (int x = x0; x <= x1; x++) { for (int z = z0; z <= z1; z++) { this.cells.add(new Column(x, z)); } }
		return this;
	}

	public Plot cut(int x0, int z0, int x1, int z1) {
		this.cells.removeIf(at -> at.x() >= x0 && at.x() <= x1 && at.z() >= z0 && at.z() <= z1);
		return this;
	}

	public boolean has(int x, int z) { return this.cells.contains(new Column(x, z)); }

	public Set<Column> cells() { return this.cells; }

	/** Everything right around it, corners included: where a wall goes. */
	public List<Column> border() {
		Set<Column> border = new TreeSet<>(ORDER);
		for (Column at : this.cells) {
			for (int dx = -1; dx <= 1; dx++) { for (int dz = -1; dz <= 1; dz++) { if (!has(at.x() + dx, at.z() + dz)) { border.add(new Column(at.x() + dx, at.z() + dz)); } } }
		}
		return new ArrayList<>(border);
	}

	/** Levels all of it. */
	public void level(Canvas canvas) { this.cells.forEach(at -> canvas.yard(at.x(), at.z())); }
}
