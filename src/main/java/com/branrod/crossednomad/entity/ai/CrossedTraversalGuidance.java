package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Bounded advisory state owned by one traversal, never a navigator or mutation authority. */
final class CrossedTraversalGuidance {
	static final int MAX_ROUTE_NODES = 64;
	static final int ROUTE_TICKS = 60;
	static final int SEARCH_TICKS = 200;
	static final int MAX_SAMPLES = 24;
	private final AbstractCrossedEntity mob;
	private Route route;
	private Search search;
	private Scope scope;
	private Key key;
	private long revision;
	private long sourceRevision = Long.MIN_VALUE;
	private int reusedRoutes;
	private int candidateProbes;
	private int completedInspections;
	private int routeSafetyScans;
	private int publishedGeometryReads;
	private int reuseGeometryReads;

	CrossedTraversalGuidance(AbstractCrossedEntity mob) { this.mob = mob; }

	TraversalObjective refresh(TraversalObjective raw) {
		Scope currentScope = scope(this.mob);
		Key currentKey = Key.of(raw);
		long currentRevision = this.mob.getTraversalEvidenceRevision();
		long currentSourceRevision = raw == null ? this.sourceRevision : sourceRevision(raw);
		boolean scopeChanged = !Objects.equals(this.scope, currentScope);
		boolean revisionChanged = this.revision != currentRevision;
		boolean sourceRevisionChanged = this.sourceRevision != currentSourceRevision;
		if (scopeChanged || !Objects.equals(this.key, currentKey) || revisionChanged || sourceRevisionChanged) {
			release(false);
			this.route = null;
			boolean temporarilyUnavailable = raw == null && !scopeChanged && !revisionChanged
					&& !sourceRevisionChanged && this.search != null;
			if (scopeChanged || revisionChanged || sourceRevisionChanged
					|| !temporarilyUnavailable && searchable(raw)
							&& !Objects.equals(this.search == null ? null : this.search.origin, currentKey)) {
				this.search = null;
			} else { finishCandidate(false); }
			this.scope = currentScope;
			this.key = currentKey;
			this.revision = currentRevision;
			this.sourceRevision = currentSourceRevision;
		}
		if (this.search != null && this.search.selected != null) {
			long now = this.mob.getWorld().getTime();
			if (now >= this.search.until || this.search.owner != null && now >= this.search.selectedUntil
					|| !candidateValid(this.search.selected, this.search.origin.kind(), this.search.arrivalDriven)
					|| !ownsSector(now)) { finishCandidate(false); }
		}
		return this.search == null || this.search.selected == null || !searchable(raw) ? raw
				: new TraversalObjective(TraversalObjective.Kind.STRUCTURE_SEARCH, raw.token(), raw.dimension(),
						this.search.selected, null, raw.speed(), 0.64D, false);
	}

	/** Caller certifies this exact path as complete and fully terrain-safe for {@code raw}. */
	void publish(TraversalObjective raw, Path path, boolean callerCertifiedCompleteSafe) {
		long now = this.mob.getWorld().getTime();
		Key routeKey = Key.of(raw);
		// Do not duplicate a route array every probe. Expired snapshots may be freshly certified.
		if (this.route != null && now < this.route.until && this.route.key.equals(routeKey)
				&& this.route.targetRevision == this.mob.getTraversalTargetRevision()) { return; }
		if (!callerCertifiedCompleteSafe || raw == null || this.mob.hasChaoticOrBrokenCohesion()
				|| leader(this.mob) != this.mob || raw.kind() == TraversalObjective.Kind.GROUP_REJOIN
				|| path == null || !path.reachesTarget() || path.getLength() > MAX_ROUTE_NODES) { return; }
		List<Node> nodes = new ArrayList<>();
		Map<BlockPos, BlockState> geometry = new HashMap<>();
		BlockPos previous = null;
		for (int i = path.getCurrentNodeIndex(); i < path.getLength(); i++) {
			PathNode node = path.getNode(i);
			BlockPos pos = node.getBlockPos();
			nodes.add(new Node(pos, node.type));
			if (!captureColumn(geometry, pos)) { return; }
			if (previous != null && previous.getX() != pos.getX() && previous.getZ() != pos.getZ()) {
				if (!captureColumn(geometry, new BlockPos(pos.getX(), previous.getY(), previous.getZ()))
						|| !captureColumn(geometry, new BlockPos(previous.getX(), previous.getY(), pos.getZ()))) { return; }
				if (previous.getY() != pos.getY()
						&& (!captureColumn(geometry, new BlockPos(pos.getX(), pos.getY(), previous.getZ()))
								|| !captureColumn(geometry, new BlockPos(previous.getX(), pos.getY(), pos.getZ())))) { return; }
			}
			previous = pos;
		}
		this.route = new Route(routeKey, scope(this.mob), this.mob.getTraversalEvidenceRevision(),
				this.mob.getTraversalTargetRevision(), List.copyOf(nodes), Map.copyOf(geometry), path.getTarget().toImmutable(), now + ROUTE_TICKS);
	}

	Path reuse(TraversalObjective raw) {
		if (!this.mob.getIntelligenceCapabilities().canReuseLeaderRoutes() || this.mob.hasChaoticOrBrokenCohesion()) { return null; }
		AbstractCrossedEntity leader = leader(this.mob);
		if (leader == null || leader == this.mob || leader.getTraversalGoal() == null) { return null; }
		CrossedTraversalGuidance owner = leader.getTraversalGoal().guidance();
		Route shared = owner.route;
		if (shared == null || this.mob.getWorld().getTime() >= shared.until
				|| !Objects.equals(shared.scope, scope(this.mob)) || !shared.key.equals(Key.of(raw))
				|| shared.revision != leader.getTraversalEvidenceRevision()
				|| shared.targetRevision != leader.getTraversalTargetRevision()
					|| !shared.key.equals(Key.of(leader.getTraversalGoal().guidanceRawObjective()))) { return null; }
		boolean nearbySuffix = false;
		for (int start = shared.nodes.size() - 1; start >= 0; start--) {
			if (shared.nodes.get(start).position.getSquaredDistance(this.mob.getBlockPos()) <= 2.0D) {
				nearbySuffix = true;
				break;
			}
		}
		if (!nearbySuffix) { return null; }
		for (var entry : shared.geometry.entrySet()) {
			this.reuseGeometryReads++;
			if (!loaded(entry.getKey()) || !this.mob.getWorld().getBlockState(entry.getKey()).equals(entry.getValue())) {
				owner.route = null;
				return null;
			}
		}
		// Only connect to an adjacent body-clear suffix. No teleport, nearest-node jump or A*.
		for (int start = shared.nodes.size() - 1; start >= 0; start--) {
			BlockPos join = shared.nodes.get(start).position;
			if (join.getSquaredDistance(this.mob.getBlockPos()) > 2.0D
					|| !CrossedNavigationHelper.hasBodySizedCoordinateApproach(this.mob, Vec3d.ofBottomCenter(join))) { continue; }
			List<PathNode> nodes = new ArrayList<>();
			for (int i = start; i < shared.nodes.size(); i++) {
				Node node = shared.nodes.get(i);
				PathNode copy = new PathNode(node.position.getX(), node.position.getY(), node.position.getZ());
				copy.type = node.type;
				nodes.add(copy);
			}
			Path path = new Path(nodes, shared.target, true);
			if (safe(path)) { this.reusedRoutes++; return path; }
		}
		return null;
	}

	boolean selectAlternative(TraversalObjective raw) {
		return selectAlternative(raw, false);
	}

	boolean selectArrivalAlternative(TraversalObjective raw) {
		if (raw == null) { return false; }
		boolean localWarning = raw.kind() == TraversalObjective.Kind.INVESTIGATION
				&& this.mob.hasActiveVillageWarningInvestigation()
				&& raw.position().equals(this.mob.getVillageWarningInvestigationTarget());
		return (raw.kind() == TraversalObjective.Kind.SEARCH || localWarning)
				&& selectAlternative(raw, true);
	}

	boolean isArrivalSearch() {
		return this.search != null && this.search.arrivalDriven;
	}

	boolean isArrivalSearchExhausted(TraversalObjective raw) {
		if (raw == null || this.search == null || !this.search.arrivalDriven
				|| this.search.selected != null || !Objects.equals(this.search.origin, Key.of(raw))) {
			return false;
		}
		long now = this.mob.getWorld().getTime();
		if (now >= this.search.until) {
			return true;
		}
		CrossedTraversalGuidance owner = sharedSectorOwner(raw);
		if (owner != null && owner.search != null && now >= owner.search.until) {
			return true;
		}
		List<BlockPos> candidates = owner != null && owner.search != null
				? owner.search.candidates
				: this.search.candidates;
		int count = Math.min(candidateLimit(raw), candidates.size());
		if (count <= 0) {
			return true;
		}
		for (int sector = 0; sector < count; sector++) {
			int bit = 1 << sector;
			if ((this.search.attempted & bit) != 0) { continue; }
			if (owner != null && owner.search != null && owner.search.sectors.isCompleted(sector)) { continue; }
			return false;
		}
		return true;
	}

	private CrossedTraversalGuidance sharedSectorOwner(TraversalObjective raw) {
		if (!this.mob.getIntelligenceCapabilities().canCoordinateSearchSectors()) { return null; }
		AbstractCrossedEntity electedLeader = leader(this.mob);
		if (electedLeader == null || electedLeader.getTraversalGoal() == null) { return null; }
		if (electedLeader == this.mob) { return this; }
		TraversalObjective leaderRaw = electedLeader.getTraversalGoal().guidanceRawObjective();
		if (!Objects.equals(Key.of(raw), Key.of(leaderRaw))) { return null; }
		CrossedTraversalGuidance owner = electedLeader.getTraversalGoal().guidance();
		owner.refresh(leaderRaw);
		return owner.search != null && owner.search.arrivalDriven == this.search.arrivalDriven
				&& Objects.equals(owner.search.origin, this.search.origin) ? owner : null;
	}

	private boolean selectAlternative(TraversalObjective raw, boolean arrivalDriven) {
		if (!searchable(raw) || this.mob.hasChaoticOrBrokenCohesion()) { return false; }
		long now = this.mob.getWorld().getTime();
		AbstractCrossedEntity electedLeader = leader(this.mob);
		CrossedTraversalGuidance owner = sectorOwner(raw, electedLeader, arrivalDriven);
		boolean unresolvedOrganizedNamedCrew = this.mob.getIntelligenceCapabilities().canCoordinateSearchSectors()
				&& (this.mob.getCrewId() != null || this.mob.getActiveRaidId() != null || this.mob.getHuntingPartyId() != null)
				&& owner == null;
		if (unresolvedOrganizedNamedCrew) { return false; }
		if (this.search == null || this.search.arrivalDriven != arrivalDriven) {
			this.search = new Search(Key.of(raw), owner == null ? discover(raw, arrivalDriven) : List.of(), now + SEARCH_TICKS, arrivalDriven);
		}
		if (now >= this.search.until) { return false; }
		int limit = candidateLimit(raw);
		List<BlockPos> candidates = owner == null ? this.search.candidates : owner.search.candidates;
		int count = Math.min(limit, candidates.size());
		if (count <= 0) { return false; }
		for (int scanned = 0; scanned < count; scanned++) {
			int sector = Math.floorMod(this.search.cursor + scanned, count);
			int bit = 1 << sector;
			if ((this.search.attempted & bit) != 0) { continue; }
			BlockPos candidate = candidates.get(sector);
			if (!candidateValid(candidate, raw.kind(), arrivalDriven)
					|| this.mob.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(candidate)) <= 0.64D) {
				this.search.attempted |= bit;
				continue;
			}
			// A live lease collision is temporary. Scan onward now, but leave this bit
			// unconsumed so a later release can make the sector eligible again.
			if (owner != null && !owner.search.sectors.claim(sector, this.mob.getUuid(), now, owner::validMember)) { continue; }
			this.search.cursor = (sector + 1) % count;
			this.search.sector = sector;
			this.search.owner = owner == null ? null : owner.mob.getUuid();
			this.search.selected = candidate;
			this.search.probed = false;
			this.search.selectedUntil = owner == null
					? this.search.until
					: Math.min(this.search.until, now + TraversalSectors.LEASE_TICKS);
			return true;
		}
		return false;
	}

	private CrossedTraversalGuidance sectorOwner(TraversalObjective raw, AbstractCrossedEntity leader, boolean arrivalDriven) {
		if (!this.mob.getIntelligenceCapabilities().canCoordinateSearchSectors()) { return null; }
		if (leader == null || leader.getTraversalGoal() == null
					|| !Key.of(raw).equals(Key.of(leader.getTraversalGoal().guidanceRawObjective()))) { return null; }
		CrossedTraversalGuidance owner = leader.getTraversalGoal().guidance();
		owner.refresh(leader.getTraversalGoal().guidanceRawObjective());
		if (owner.search == null || owner.search.arrivalDriven != arrivalDriven) {
			owner.search = new Search(Key.of(raw), owner.discover(raw, arrivalDriven),
					this.mob.getWorld().getTime() + SEARCH_TICKS, arrivalDriven);
		}
		return owner;
	}

	private boolean validMember(UUID id) {
		if (!(this.mob.getWorld() instanceof ServerWorld world)
				|| !(world.getEntity(id) instanceof AbstractCrossedEntity member) || !member.isAlive()
				|| member.getTraversalGoal() == null || leader(member) != this.mob
				|| !Objects.equals(scope(member), this.scope)) { return false; }
		CrossedTraversalGuidance guidance = member.getTraversalGoal().guidance();
		return this.key.equals(Key.of(member.getTraversalGoal().guidanceRawObjective()))
				&& guidance.revision == member.getTraversalEvidenceRevision();
	}

	private boolean ownsSector(long now) {
		if (this.search.owner == null) { return true; }
		CrossedTraversalGuidance owner = owner();
		return owner != null && owner.search != null && Objects.equals(owner.key, this.key)
				&& owner.revision == owner.mob.getTraversalEvidenceRevision()
				&& owner.key.equals(Key.of(owner.mob.getTraversalGoal().guidanceRawObjective()))
				&& owner.search.sectors.owns(this.search.sector, this.mob.getUuid(), now, owner::validMember);
	}

	private CrossedTraversalGuidance owner() {
		AbstractCrossedEntity leader = leader(this.mob);
		return this.search != null && leader != null && leader.getUuid().equals(this.search.owner)
				&& leader.getTraversalGoal() != null ? leader.getTraversalGoal().guidance() : null;
	}

	void finishCandidate(boolean complete) {
		if (complete && this.search != null && this.search.selected != null) { this.completedInspections++; }
		release(complete);
		if (this.search != null) { this.search.selected = null; this.search.owner = null; this.search.sector = -1; }
	}

	private void release(boolean complete) {
		CrossedTraversalGuidance owner = owner();
		if (owner != null && owner.search != null) { owner.search.sectors.release(this.mob.getUuid(), complete); }
	}

	void stop() { finishCandidate(false); this.route = null; }
	boolean reserveCandidateProbe() {
		if (this.search == null || this.search.selected == null || this.search.probed) { return false; }
		this.search.probed = true;
		if (this.search.sector >= 0 && this.search.sector < TraversalSectors.LIMIT) {
			this.search.attempted |= 1 << this.search.sector;
		}
		this.candidateProbes++;
		return true;
	}
	int reusedRoutes() { return this.reusedRoutes; }
	int candidateProbes() { return this.candidateProbes; }
	int completedInspections() { return this.completedInspections; }
	int routeSafetyScans() { return this.routeSafetyScans; }
	int publishedGeometryReads() { return this.publishedGeometryReads; }
	int reuseGeometryReads() { return this.reuseGeometryReads; }

	private int candidateLimit(TraversalObjective raw) {
		return boundedCandidateLimit(
				this.mob.getArchetype(),
				raw == null ? null : raw.kind(),
				this.mob.getEffectiveMaxLastKnownSearchPathFailures());
	}

	static int boundedCandidateLimit(CrossedArchetype archetype, TraversalObjective.Kind kind, int effectiveFailures) {
		if (kind == TraversalObjective.Kind.SEARCH) {
			// V2 deliberately translates the legacy consecutive-path-failure tuning into
			// a stricter per-generation candidate-probe ceiling. It remains archetype /
			// cohesion sensitive while the separate sector invariant stays <= 8 probes.
			return Math.max(1, Math.min(TraversalSectors.LIMIT, effectiveFailures));
		}
		return archetype == CrossedArchetype.HUNTER ? 3 : TraversalSectors.LIMIT;
	}

	private List<BlockPos> discover(TraversalObjective raw, boolean arrivalDriven) {
		BlockPos origin = raw.position();
		List<BlockPos> result = new ArrayList<>();
		// Exactly 24 coarse horizontal samples and no structure-volume/entity scan.
		// Arrival-driven sweeps normalize each sample to nearby loaded ground because
		// an evidence center can itself be elevated (for example, standing on a bell).
		int[][] directions = {{1,0},{1,1},{0,1},{-1,1},{-1,0},{-1,-1},{0,-1},{1,-1}};
		boolean tunedSearch = raw.kind() == TraversalObjective.Kind.SEARCH;
		if (tunedSearch) {
			int configuredRadius = this.mob.getEffectiveLastKnownSearchRadius();
			// Interleave the three legacy-tuned rings before the <=8 truncation. Because
			// 8 directions and 3 rings are coprime, the 24 samples still cover every pair
			// exactly once, while low failure budgets retain middle/outer-range probes.
			for (int sample = 0; sample < MAX_SAMPLES; sample++) {
				int[] direction = directions[sample % directions.length];
				int radius = boundedSearchSampleRadius(configuredRadius, sample);
				BlockPos candidate = groundedArrivalCandidate(
						origin.add(radius * direction[0], 0, radius * direction[1]), arrivalDriven);
				if (candidateValid(candidate, raw.kind(), arrivalDriven)) { result.add(candidate); }
			}
		} else {
			int[] radii = arrivalDriven && raw.kind() == TraversalObjective.Kind.INVESTIGATION
					? new int[]{4, 8, 12}
					: new int[]{2, 4, 6};
			for (int radius : radii) {
				for (int[] direction : directions) {
					BlockPos candidate = groundedArrivalCandidate(
							origin.add(radius * direction[0], 0, radius * direction[1]), arrivalDriven);
					if (candidateValid(candidate, raw.kind(), arrivalDriven)) { result.add(candidate); }
				}
			}
		}
		Comparator<BlockPos> ranking = Comparator.comparingInt(pos -> isOpening(pos) ? 0 : 1);
		if (!tunedSearch) {
			ranking = ranking.thenComparingDouble(pos -> pos.getSquaredDistance(this.mob.getBlockPos()));
		}
		result.sort(ranking);
		return List.copyOf(result.subList(0, Math.min(TraversalSectors.LIMIT, result.size())));
	}

	private BlockPos groundedArrivalCandidate(BlockPos candidate, boolean arrivalDriven) {
		if (!arrivalDriven) { return candidate; }
		return CrossedNavigationHelper.findNearestLoadedGroundPos(this.mob.getWorld(), candidate, 0, 4)
				.orElse(candidate);
	}

	static int[] boundedSearchRadii(int configuredRadius) {
		int outer = Math.max(4, configuredRadius);
		int middle = Math.max(3, outer / 2);
		return new int[]{2, middle, outer};
	}

	static int boundedSearchSampleRadius(int configuredRadius, int sample) {
		int[] radii = boundedSearchRadii(configuredRadius);
		return radii[Math.floorMod(sample, radii.length)];
	}

	private boolean candidateValid(BlockPos pos, TraversalObjective.Kind kind, boolean arrivalDriven) {
		if (!loaded(pos) || !CrossedNavigationHelper.isValidGroundPos(this.mob.getWorld(), pos)) { return false; }
		if (arrivalDriven && (kind == TraversalObjective.Kind.SEARCH || kind == TraversalObjective.Kind.INVESTIGATION)) {
			// Discovery only chooses bounded inspection stands. Requiring a straight
			// collision-free sweep from the actor to every stand rejects ordinary
			// detours around the evidence object itself (notably a bell). The traversal
			// probe that consumes the candidate is the authoritative reachability check.
			return true;
		}
		boolean wall = false;
		for (Direction direction : Direction.Type.HORIZONTAL) {
			BlockPos adjacent = pos.offset(direction);
			if (!loaded(adjacent)) { return false; }
			wall |= !this.mob.getWorld().getBlockState(adjacent).getCollisionShape(this.mob.getWorld(), adjacent).isEmpty();
		}
		// A wall-adjacent inspection stand is evidence-informed, not proof of an unseen occupant.
		return wall;
	}

	private boolean isOpening(BlockPos pos) {
		for (Direction direction : new Direction[]{Direction.NORTH, Direction.EAST}) {
			BlockPos a = pos.offset(direction);
			BlockPos b = pos.offset(direction.getOpposite());
			if (!this.mob.getWorld().getBlockState(a).getCollisionShape(this.mob.getWorld(), a).isEmpty()
					&& !this.mob.getWorld().getBlockState(b).getCollisionShape(this.mob.getWorld(), b).isEmpty()) { return true; }
		}
		return false;
	}

	private boolean loaded(BlockPos pos) {
		return this.mob.getWorld() instanceof ServerWorld world && world.isInBuildLimit(pos)
				&& world.getWorldBorder().contains(pos) && world.isChunkLoaded(new ChunkPos(pos).toLong());
	}

	private boolean captureColumn(Map<BlockPos, BlockState> geometry, BlockPos center) {
		for (int y = -1; y <= 1; y++) {
			BlockPos cell = center.up(y).toImmutable();
			if (!loaded(cell)) { return false; }
			this.publishedGeometryReads++;
			geometry.put(cell, this.mob.getWorld().getBlockState(cell));
		}
		return true;
	}

	private boolean safe(Path path) {
		this.routeSafetyScans++;
		return CrossedNavigationHelper.isEntireTerrainSafePath(this.mob, path, this.mob.getMaximumPlannedDrop());
	}

	private boolean searchable(TraversalObjective raw) {
		if (raw == null) { return false; }
		if (raw.kind() == TraversalObjective.Kind.SEARCH) {
			return this.mob.getIntelligenceCapabilities().canSearchLastKnown();
		}
		return this.mob.getIntelligenceCapabilities().canInspectAdvancedAlternatives()
						&& switch (raw.kind()) { case INVESTIGATION, ACTIVITY, HUNT, RAID -> true; default -> false; };
	}

	static AbstractCrossedEntity leader(AbstractCrossedEntity mob) {
		if (mob.hasBrokenCohesion()) { return null; }
		boolean operation = mob.getActiveRaidId() != null || mob.getHuntingPartyId() != null;
		AbstractCrossedEntity leader = operation ? mob.getHuntingPartyLeader() : mob.getCrewLeader();
		boolean crewFallback = false;
		if (operation && leader == null) {
			AbstractCrossedEntity candidate = mob.getCrewLeader();
			if (candidate != null && candidate.getArchetype() == CrossedArchetype.NAMED_CREW
					&& candidate.isCrewLeader() && Objects.equals(group(mob), group(candidate))) {
				leader = candidate;
				crewFallback = true;
			}
		}
		if (leader == null || !leader.isAlive() || leader.isRemoved() || leader.hasBrokenCohesion()
				|| leader.getWorld() != mob.getWorld() || !Objects.equals(group(mob), group(leader))) { return null; }
		UUID elected = operation && !crewFallback ? leader.getHuntingPartyLeaderUuid() : leader.getCrewLeaderUuid();
		return leader.getUuid().equals(elected) ? leader : null;
	}

	private static Group group(AbstractCrossedEntity mob) {
		if (mob.getActiveRaidId() != null) { return new Group("raid", mob.getActiveRaidId()); }
		if (mob.getHuntingPartyId() != null) { return new Group("hunt", mob.getHuntingPartyId()); }
		return new Group("crew", mob.getCrewId() == null ? mob.getUuid() : mob.getCrewId());
	}

	private static Scope scope(AbstractCrossedEntity mob) {
		AbstractCrossedEntity leader = leader(mob);
		return new Scope(group(mob), mob.getWorld().getRegistryKey(), leader == null ? null : leader.getUuid());
	}

	private long sourceRevision(TraversalObjective raw) {
		AbstractCrossedEntity source = leader(this.mob);
		if (source == null || source == this.mob || source.getTraversalGoal() == null) {
			return -1L;
		}
		TraversalObjective sourceRaw = source.getTraversalGoal().guidanceRawObjective();
		return Objects.equals(Key.of(raw), Key.of(sourceRaw)) ? source.getTraversalEvidenceRevision() : -1L;
	}

	private record Group(String kind, UUID id) { }
	private record Scope(Group group, RegistryKey<World> dimension, UUID leader) { }
	private record Key(TraversalObjective.Kind kind, UUID token, RegistryKey<World> dimension, BlockPos position, boolean destructive) {
		static Key of(TraversalObjective objective) {
			return objective == null ? null : new Key(objective.kind(), objective.token(), objective.dimension(), objective.position(), objective.destructiveEntryAllowed());
		}
	}
	private record Node(BlockPos position, PathNodeType type) { }
	private record Route(Key key, Scope scope, long revision, long targetRevision, List<Node> nodes, Map<BlockPos, BlockState> geometry, BlockPos target, long until) { }
	private static final class Search {
		final Key origin;
		final List<BlockPos> candidates;
		final long until;
		final TraversalSectors sectors;
		final boolean arrivalDriven;
		int cursor;
		int attempted;
		int sector = -1;
		UUID owner;
		BlockPos selected;
		long selectedUntil;
		boolean probed;
		Search(Key origin, List<BlockPos> candidates, long until, boolean arrivalDriven) {
			this.origin = origin; this.candidates = candidates; this.until = until;
			this.sectors = new TraversalSectors(until); this.arrivalDriven = arrivalDriven;
		}
	}
}
