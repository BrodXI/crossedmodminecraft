package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.pressure.PressureSettings;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;

/** Coordinated tier leaders and roles, including ordinary wilderness spawn groups. */
public final class CrossedTierGroups {
	private CrossedTierGroups() {
	}

	public static EntityData onNaturalSpawn(Crossed crossed, SpawnReason reason, EntityData data) {
		if (reason != SpawnReason.NATURAL || crossed.getArchetype() == CrossedArchetype.NAMED_CREW
				|| !PressureSettings.areCrewRolesEnabled()) {
			return data;
		}
		CrossedArchetype tier = crossed.getArchetype();
		GroupSpawnData group = data instanceof GroupSpawnData previous && previous.tier == tier
				? previous : new GroupSpawnData(tier);
		assign(crossed, group.id, group.leaderUuid, group.membersAssigned);
		if (group.leaderUuid == null) {
			group.leaderUuid = crossed.getUuid();
		}
		group.membersAssigned++;
		return group;
	}

	/** Group each tier under its own leader so a Pack leader cannot replace a Scattered leader. */
	public static void assignOrganizedGroup(List<Crossed> members) {
		if (!PressureSettings.areCrewRolesEnabled()) {
			return;
		}
		Map<CrossedArchetype, List<Crossed>> byTier = new EnumMap<>(CrossedArchetype.class);
		for (Crossed member : members) {
			if (member.getArchetype() != CrossedArchetype.NAMED_CREW) {
				byTier.computeIfAbsent(member.getArchetype(), tier -> new ArrayList<>()).add(member);
			}
		}
		for (List<Crossed> tierMembers : byTier.values()) {
			Crossed leader = tierMembers.stream().filter(Crossed::isHuntLeader).findFirst().orElse(tierMembers.get(0));
			UUID groupId = UUID.randomUUID();
			leader.assignCrewRole(groupId, leader.getUuid(), CrewRole.LEADER);
			int index = 1;
			for (Crossed member : tierMembers) {
				if (member != leader) {
					assign(member, groupId, leader.getUuid(), index++);
				}
			}
		}
	}

	/**
	 * Gives a population member its place in its squad. Somebody seen for the first time gets the full role loadout;
	 * somebody returning keeps what it already carries and only has its membership restored.
	 */
	public static void joinSquad(Crossed crossed, UUID squadId, UUID leaderUuid, int memberIndex, boolean firstAppearance) {
		if (!PressureSettings.areCrewRolesEnabled()) {
			return;
		}
		boolean leads = crossed.getUuid().equals(leaderUuid);
		if (firstAppearance && crossed.getCrewId() == null) {
			if (crossed instanceof NamedCrewCrossedEntity named) {
				named.enterCrew(squadId, leaderUuid, memberIndex);
			} else {
				assign(crossed, squadId, leads ? null : leaderUuid, memberIndex);
			}
			return;
		}
		if (squadId.equals(crossed.getCrewId()) && leaderUuid.equals(crossed.getCrewLeaderUuid())
				&& leads == crossed.isCrewLeader()) {
			return;
		}
		if (leads && crossed instanceof NamedCrewCrossedEntity named) {
			named.succeedAsLeader(squadId);
			return;
		}
		CrewRole role = leads ? CrewRole.LEADER : crossed.getCrewRole() == CrewRole.LEADER || crossed.getCrewRole() == CrewRole.NORMAL
				? CrewRole.GUARD : crossed.getCrewRole();
		crossed.restoreCrewMembership(squadId, leaderUuid, role);
	}

	private static void assign(Crossed crossed, UUID groupId, UUID leaderUuid, int memberIndex) {
		if (leaderUuid == null) {
			crossed.assignCrewRole(groupId, crossed.getUuid(), CrewRole.LEADER);
		} else {
			crossed.assignCrewRole(groupId, leaderUuid, roleFor(crossed.getArchetype(), memberIndex));
		}
	}

	static CrewRole roleFor(CrossedArchetype tier, int memberIndex) {
		if (memberIndex <= 0) {
			return CrewRole.LEADER;
		}
		return switch (tier) {
			// Scattered never receive a bow or an upgraded melee weapon.
			case SCATTERED -> memberIndex % 3 == 1 ? CrewRole.SCOUT : CrewRole.NORMAL;
			case PACK -> memberIndex % 3 == 0 && PressureSettings.isRangedCrossedEnabled()
					? CrewRole.RANGED : memberIndex % 3 == 1 ? CrewRole.GUARD : CrewRole.SCOUT;
			case HUNTER -> memberIndex % 3 == 1 ? CrewRole.SCOUT
					: memberIndex % 3 == 2 && PressureSettings.isRangedCrossedEnabled() ? CrewRole.RANGED : CrewRole.GUARD;
			case NAMED_CREW -> CrewRole.NORMAL;
		};
	}

	private static final class GroupSpawnData implements EntityData {
		private final CrossedArchetype tier;
		private final UUID id = UUID.randomUUID();
		private UUID leaderUuid;
		private int membersAssigned;

		private GroupSpawnData(CrossedArchetype tier) {
			this.tier = tier;
		}
	}
}
