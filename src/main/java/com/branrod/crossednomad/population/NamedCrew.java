package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.NamedCrewNames;

/**
 * One Named crew and its history. The people are ordinary {@link PopulationMember}s in ordinary groups; this is what makes
 * them the same crew after a leader falls, a party comes home to an empty camp or the server restarts. Its {@link #id}
 * is also what its name is derived from, so the name never changes and never belongs to a second crew.
 */
public final class NamedCrew {
	public enum Status {
		ACTIVE,
		/** Nobody is fit to lead them right now. What is left either finds somebody in time or falls apart. */
		LEADERLESS,
		/** Everybody who rode with them is dead. */
		ELIMINATED,
		/** Those left went their own ways. */
		DISBANDED;

		public boolean over() { return this == ELIMINATED || this == DISBANDED; }
	}

	/** What a crew is known for. It shifts what they are inclined to do and forbids nothing. */
	public enum Temper {
		/** Watches long before it strikes and keeps a trail twice as long. */
		PATIENT,
		/** Attacks on less than others would. */
		RUTHLESS,
		/** Out for supplies more often and in larger parties. */
		GREEDY,
		/** Never stays anywhere for long. */
		RESTLESS,
		/** Burns what it cannot carry off. */
		FIREBRAND;

		static Temper of(UUID id) { return values()[Math.floorMod(Long.rotateLeft(id.getMostSignificantBits(), 21) ^ id.getLeastSignificantBits() >>> 7, values().length)]; }
	}

	/** Somebody who rides, or rode, with them. */
	public static final class Rider {
		public enum Fate { RIDING, DIED, LEFT }

		final UUID id;
		CrossedArchetype tier;
		final long joined;
		long until;
		Fate fate = Fate.RIDING;

		Rider(UUID id, CrossedArchetype tier, long joined) {
			this.id = id;
			this.tier = tier;
			this.joined = joined;
		}

		public UUID id() { return this.id; }
		public CrossedArchetype tier() { return this.tier; }
		public long joined() { return this.joined; }
		public long until() { return this.until; }
		public Fate fate() { return this.fate; }
	}

	/** One leader's time. {@code until} is -1 for whoever leads now. */
	public record Reign(UUID leader, long since, long until, boolean died) {
	}

	/**
	 * Where a survivor was, according to somebody who saw them there or to what they left behind. It says nothing about where
	 * they are now, and nothing refreshes it but another look.
	 */
	public static final class Lead {
		public enum Source { SEEN, HOME, EVIDENCE }

		final UUID subject;
		Source source;
		int x;
		int y;
		int z;
		long at;
		/** Searches that led nowhere. */
		int tries;
		long nextSearchAt;

		Lead(UUID subject, Source source, int x, int y, int z, long at) {
			this.subject = subject;
			this.source = source;
			this.x = x;
			this.y = y;
			this.z = z;
			this.at = at;
		}

		public UUID subject() { return this.subject; }
		public Source source() { return this.source; }
		public int x() { return this.x; }
		public int z() { return this.z; }
		public long at() { return this.at; }
		public int tries() { return this.tries; }
	}

	private static final int MAX_ROSTER = 64;

	private final UUID id;
	final long founded;
	Status status = Status.ACTIVE;
	Temper temper;
	/** The group that is the crew right now. Parties and scouts are elsewhere and still belong. */
	UUID group;
	long leaderlessSince;
	long ended = -1L;
	final Map<UUID, Rider> roster = new LinkedHashMap<>();
	final List<Reign> reigns = new ArrayList<>();
	final List<Lead> leads = new ArrayList<>();
	/** Survivors whose trail they had and lost, and when. */
	final Map<UUID, Long> lost = new LinkedHashMap<>();
	/** Their dead, by who killed them. */
	final Map<UUID, Integer> grudges = new LinkedHashMap<>();
	/** Other crews they have run into, and how often. */
	final Map<UUID, Integer> rivals = new LinkedHashMap<>();
	int recruited;
	int casualties;
	int raids;
	int searches;
	int trailsLost;
	int trailsRegained;
	int largest;
	long nextRecruitAt;
	/** Not before they have licked their wounds. */
	long nextRaidAt;
	long nextInitiationAt;

	NamedCrew(UUID id, UUID group, long founded) {
		this.id = id;
		this.group = group;
		this.founded = founded;
		this.temper = Temper.of(id);
	}

	public UUID id() { return this.id; }
	public String name() { return NamedCrewNames.crew(this.id); }
	public long founded() { return this.founded; }
	public Status status() { return this.status; }
	public Temper temper() { return this.temper; }
	public UUID group() { return this.group; }
	public long ended() { return this.ended; }
	public Collection<Rider> roster() { return this.roster.values(); }
	public List<Reign> reigns() { return this.reigns; }
	public List<Lead> leads() { return this.leads; }
	public Map<UUID, Integer> grudges() { return this.grudges; }
	public Map<UUID, Integer> rivals() { return this.rivals; }
	public int recruited() { return this.recruited; }
	public int casualties() { return this.casualties; }
	public int raids() { return this.raids; }
	public int searches() { return this.searches; }
	public int trailsLost() { return this.trailsLost; }
	public int trailsRegained() { return this.trailsRegained; }
	public int largest() { return this.largest; }

	public UUID leader() { return this.reigns.isEmpty() || this.reigns.getLast().until() >= 0L ? null : this.reigns.getLast().leader(); }

	public int riding() {
		int count = 0;
		for (Rider rider : this.roster.values()) { if (rider.fate == Rider.Fate.RIDING) { count++; } }
		return count;
	}

	void crown(UUID leader, long now) {
		endReign(now, false);
		this.reigns.add(new Reign(leader, now, -1L, false));
		if (this.reigns.size() > 24) { this.reigns.remove(1); }
	}

	void endReign(long now, boolean died) {
		if (this.reigns.isEmpty() || this.reigns.getLast().until() >= 0L) { return; }
		Reign last = this.reigns.removeLast();
		this.reigns.add(new Reign(last.leader(), last.since(), now, died));
	}

	Rider enlist(UUID member, CrossedArchetype tier, long now) {
		Rider rider = new Rider(member, tier, now);
		this.roster.put(member, rider);
		if (this.roster.size() > MAX_ROSTER) {
			// The oldest names are forgotten first, never those of the living.
			for (Rider old : this.roster.values()) {
				if (old.fate != Rider.Fate.RIDING) {
					this.roster.remove(old.id);
					break;
				}
			}
		}
		return rider;
	}

	Lead lead(UUID subject) {
		for (Lead lead : this.leads) { if (lead.subject.equals(subject)) { return lead; } }
		return null;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.id);
		nbt.putUuid("Group", this.group);
		nbt.putLong("Founded", this.founded);
		nbt.putString("Status", this.status.name());
		nbt.putString("Temper", this.temper.name());
		nbt.putLong("LeaderlessSince", this.leaderlessSince);
		nbt.putLong("Ended", this.ended);
		nbt.putIntArray("Counts", new int[] {this.recruited, this.casualties, this.raids, this.searches, this.trailsLost, this.trailsRegained, this.largest});
		nbt.putLong("NextRaid", this.nextRaidAt);
		nbt.putLong("NextRecruit", this.nextRecruitAt);
		nbt.putLong("NextInitiation", this.nextInitiationAt);
		NbtList riders = new NbtList();
		for (Rider rider : this.roster.values()) {
			NbtCompound entry = new NbtCompound();
			entry.putUuid("Id", rider.id);
			entry.putByte("Tier", (byte) rider.tier.ordinal());
			entry.putLong("Joined", rider.joined);
			entry.putLong("Until", rider.until);
			entry.putByte("Fate", (byte) rider.fate.ordinal());
			riders.add(entry);
		}
		nbt.put("Roster", riders);
		NbtList leaders = new NbtList();
		for (Reign reign : this.reigns) {
			NbtCompound entry = new NbtCompound();
			entry.putUuid("Leader", reign.leader());
			entry.putLong("Since", reign.since());
			entry.putLong("Until", reign.until());
			entry.putBoolean("Died", reign.died());
			leaders.add(entry);
		}
		nbt.put("Reigns", leaders);
		NbtList trails = new NbtList();
		for (Lead lead : this.leads) {
			NbtCompound entry = new NbtCompound();
			entry.putUuid("Subject", lead.subject);
			entry.putString("Source", lead.source.name());
			entry.putIntArray("Pos", new int[] {lead.x, lead.y, lead.z, lead.tries});
			entry.putLong("At", lead.at);
			entry.putLong("NextSearch", lead.nextSearchAt);
			trails.add(entry);
		}
		nbt.put("Leads", trails);
		NbtList lostList = new NbtList();
		this.lost.forEach((who, when) -> {
			NbtCompound entry = new NbtCompound();
			entry.putUuid("Id", who);
			entry.putLong("At", when);
			lostList.add(entry);
		});
		nbt.put("Lost", lostList);
		nbt.put("Grudges", write(this.grudges));
		nbt.put("Rivals", write(this.rivals));
		return nbt;
	}

	private static NbtList write(Map<UUID, Integer> counts) {
		NbtList list = new NbtList();
		counts.forEach((who, count) -> {
			NbtCompound entry = new NbtCompound();
			entry.putUuid("Id", who);
			entry.putInt("Count", count);
			list.add(entry);
		});
		return list;
	}

	private static void read(NbtList list, Map<UUID, Integer> into) {
		for (int i = 0; i < list.size(); i++) {
			if (list.getCompound(i).containsUuid("Id")) { into.put(list.getCompound(i).getUuid("Id"), list.getCompound(i).getInt("Count")); }
		}
	}

	private static <E extends Enum<E>> E read(Class<E> type, String name, E fallback) {
		try {
			return Enum.valueOf(type, name);
		} catch (IllegalArgumentException exception) {
			return fallback;
		}
	}

	static NamedCrew fromNbt(NbtCompound nbt) {
		if (!nbt.containsUuid("Id") || !nbt.containsUuid("Group")) { return null; }
		NamedCrew crew = new NamedCrew(nbt.getUuid("Id"), nbt.getUuid("Group"), nbt.getLong("Founded"));
		crew.status = read(Status.class, nbt.getString("Status"), Status.ACTIVE);
		crew.temper = read(Temper.class, nbt.getString("Temper"), crew.temper);
		crew.leaderlessSince = nbt.getLong("LeaderlessSince");
		crew.ended = nbt.getLong("Ended");
		int[] counts = nbt.getIntArray("Counts");
		if (counts.length == 7) {
			crew.recruited = counts[0];
			crew.casualties = counts[1];
			crew.raids = counts[2];
			crew.searches = counts[3];
			crew.trailsLost = counts[4];
			crew.trailsRegained = counts[5];
			crew.largest = counts[6];
		}
		crew.nextRaidAt = nbt.getLong("NextRaid");
		crew.nextRecruitAt = nbt.getLong("NextRecruit");
		crew.nextInitiationAt = nbt.getLong("NextInitiation");
		NbtList riders = nbt.getList("Roster", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < riders.size(); i++) {
			NbtCompound entry = riders.getCompound(i);
			int tier = entry.getByte("Tier");
			int fate = entry.getByte("Fate");
			if (!entry.containsUuid("Id") || tier < 0 || tier >= CrossedArchetype.values().length || fate < 0 || fate >= Rider.Fate.values().length) { continue; }
			Rider rider = new Rider(entry.getUuid("Id"), CrossedArchetype.values()[tier], entry.getLong("Joined"));
			rider.until = entry.getLong("Until");
			rider.fate = Rider.Fate.values()[fate];
			crew.roster.put(rider.id, rider);
		}
		NbtList leaders = nbt.getList("Reigns", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < leaders.size(); i++) {
			NbtCompound entry = leaders.getCompound(i);
			if (entry.containsUuid("Leader")) {
				crew.reigns.add(new Reign(entry.getUuid("Leader"), entry.getLong("Since"), entry.getLong("Until"), entry.getBoolean("Died")));
			}
		}
		NbtList trails = nbt.getList("Leads", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < trails.size(); i++) {
			NbtCompound entry = trails.getCompound(i);
			int[] pos = entry.getIntArray("Pos");
			if (!entry.containsUuid("Subject") || pos.length != 4) { continue; }
			Lead lead = new Lead(entry.getUuid("Subject"), read(Lead.Source.class, entry.getString("Source"), Lead.Source.SEEN), pos[0], pos[1], pos[2], entry.getLong("At"));
			lead.tries = pos[3];
			lead.nextSearchAt = entry.getLong("NextSearch");
			crew.leads.add(lead);
		}
		NbtList lostList = nbt.getList("Lost", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < lostList.size(); i++) {
			if (lostList.getCompound(i).containsUuid("Id")) { crew.lost.put(lostList.getCompound(i).getUuid("Id"), lostList.getCompound(i).getLong("At")); }
		}
		read(nbt.getList("Grudges", NbtElement.COMPOUND_TYPE), crew.grudges);
		read(nbt.getList("Rivals", NbtElement.COMPOUND_TYPE), crew.rivals);
		return crew;
	}
}
