package com.branrod.crossednomad.camp;

/**
 * What a Crossed does with itself when nothing is going on.
 *
 * <p>Ordinals go over the network and into saved bodies: add new ones at the end.</p>
 */
public enum CampActivity {
	/** Nothing in particular, or on the way to something. */
	NONE(1.0F, 40, 200),
	SIT(0.6F, 500, 2600),
	EAT(0.5F, 260, 900),
	SHARPEN(0.55F, 400, 1600),
	/** Elbow-deep in a crate. */
	RUMMAGE(0.5F, 200, 800),
	/** Going through a heap on the ground, or through whatever somebody left out in the wild. */
	SORT(0.55F, 300, 1100),
	SLEEP(0.2F, 1500, 6500),
	/** Hanging around at the entrance or the fence. Nobody here has ever stood to attention. */
	SLOUCH(0.85F, 300, 1500),
	/** Standing dead still, looking at nothing. */
	STARE(0.7F, 160, 900),
	PACE(0.7F, 300, 1000),
	WANDER(0.85F, 200, 800),
	ARGUE(0.45F, 200, 600),
	BRAWL(0.35F, 120, 320),
	LAUGH(0.45F, 80, 260),
	WORSHIP(0.4F, 400, 1500),
	CARVE(0.5F, 300, 1000),
	KICK(0.55F, 100, 360),
	/** Tormenting what is left of somebody on a stake. */
	TORMENT(0.5F, 160, 600),
	DANCE(0.45F, 240, 1000),
	/** At the board with the plan of somebody's house. */
	PLAN(0.6F, 400, 1500),
	LISTEN(0.6F, 300, 1100),
	TEND_FIRE(0.6F, 100, 260),
	/** Putting what they brought home into a crate. */
	STASH(0.6F, 60, 140),
	/** Putting up a piece of the camp. How long it takes depends on the work, not on them. */
	BUILD(0.6F, 700, 700),
	/** Levelling the ground for it. */
	DIG(0.55F, 700, 700),
	/** Picking up what is needed for that. */
	FETCH(0.7F, 40, 90),
	/** On their feet by the fire, hands out over it. */
	WARM(0.65F, 160, 700),
	/** Another stroke on the tally. */
	MARK(0.6F, 90, 150),
	/** Looking out over the wall, or through the gate. The only time any of them pays attention. */
	WATCH(1.1F, 300, 1200),
	/** The same from up on the tower. */
	LOOKOUT(1.3F, 600, 2400),
	/** On a ladder, hand over hand. How long it takes depends on the ladder. */
	CLIMB(0.6F, 60, 60),
	/** Along the inside of the wall, all the way round. */
	PATROL(0.95F, 500, 1500);

	private static final CampActivity[] ALL = values();

	private final float attention;
	private final int shortest;
	private final int longest;

	CampActivity(float attention, int shortest, int longest) {
		this.attention = attention;
		this.shortest = shortest;
		this.longest = longest;
	}

	/** Share of the usual distance at which somebody this busy notices a survivor. */
	public float attention() { return this.attention; }
	public int shortest() { return this.shortest; }
	public int longest() { return this.longest; }

	/** They keep walking while they do it. */
	public boolean moves() { return this == PACE || this == WANDER || this == PATROL; }

	/** Takes two. */
	public boolean pairs() { return this == ARGUE || this == BRAWL; }

	public static CampActivity read(int ordinal) { return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : NONE; }
}
