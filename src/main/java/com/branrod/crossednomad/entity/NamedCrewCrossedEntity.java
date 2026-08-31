package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.ai.NamedCrewFollowLeaderGoal;
import com.branrod.crossednomad.entity.ai.NamedCrewRangedKeepDistanceGoal;
import com.branrod.crossednomad.entity.ai.NamedCrewScoutActivityGoal;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.item.Items;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public class NamedCrewCrossedEntity extends AbstractCrossedEntity {
	private static final CrewRole[] GROUP_ROLE_SEQUENCE = {
			CrewRole.SCOUT,
			CrewRole.BREACHER,
			CrewRole.RANGED,
			CrewRole.GUARD,
			CrewRole.NORMAL,
			CrewRole.BREACHER
	};

	private boolean crewRoleLoadoutApplied;

	public NamedCrewCrossedEntity(EntityType<? extends ZombieEntity> entityType, World world) {
		super(entityType, world, 16);
	}

	public static DefaultAttributeContainer.Builder createAttributes() {
		return createCrossedAttributes(32.0D, 7.0D, 0.30D, 6.0D, 48.0D);
	}

	@Override
	public CrossedArchetype getArchetype() {
		return CrossedArchetype.NAMED_CREW;
	}

	@Override
	protected void initGoals() {
		super.initGoals();
		if (PressureSettings.isRangedCrossedEnabled()) {
			this.goalSelector.add(4, new NamedCrewRangedKeepDistanceGoal(this));
		}

		if (PressureSettings.areCrewRolesEnabled()) {
			this.goalSelector.add(5, new NamedCrewFollowLeaderGoal(this));
			this.goalSelector.add(7, new NamedCrewScoutActivityGoal(this));
		}
	}

	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData) {
		EntityData initializedData = super.initialize(
				world,
				difficulty,
				spawnReason,
				entityData instanceof NamedCrewSpawnData ? null : entityData);

		if (spawnReason == SpawnReason.EVENT && !(entityData instanceof NamedCrewSpawnData)) {
			return initializedData;
		}

		if (!PressureSettings.areCrewRolesEnabled()) {
			return initializedData;
		}

		NamedCrewSpawnData crewData = entityData instanceof NamedCrewSpawnData namedCrewSpawnData
				? namedCrewSpawnData
				: new NamedCrewSpawnData(UUID.randomUUID());

		if (!PressureSettings.isCrewLeaderEnabled()) {
			assignCrewRole(crewData.crewId(), null, crewData.nextMemberRole());
		} else if (!crewData.hasLeader()) {
			makeCrewLeader(crewData.crewId());
			crewData.setLeader(this.getUuid());
		} else {
			assignCrewRole(crewData.crewId(), crewData.leaderUuid(), crewData.nextMemberRole());
		}

		crewData.incrementMembers();
		return crewData;
	}

	@Override
	protected double getMeleeSpeed() {
		return this.getCrewRole() == CrewRole.RANGED ? 1.02D : 1.16D;
	}

	@Override
	public double getHuntingPartyInvestigateSpeed() {
		return this.getCrewRole() == CrewRole.SCOUT ? 1.12D : 1.06D;
	}

	@Override
	protected int getPlayerTargetChance() {
		return 3;
	}

	@Override
	protected int getPassiveTargetChance() {
		return 3;
	}

	@Override
	public float getVillagerConversionChance() {
		return (float) (this.isHuntLeader()
				? PressureSettings.getVillagerConversionChanceHuntLeader()
				: PressureSettings.getVillagerConversionChanceNamedCrew());
	}

	@Override
	public int getLastKnownSearchRadius() {
		return 18;
	}

	@Override
	protected int getMinLastKnownSearchTicks() {
		return 1200;
	}

	@Override
	protected int getMaxLastKnownSearchTicks() {
		return 2400;
	}

	@Override
	public BreakTier getMaxBreakTier() {
		return BreakTier.STRONG;
	}

	@Override
	public int getBlockBreakTicks(BreakTier tier) {
		if (this.getCrewRole() == CrewRole.BREACHER || this.isCrewLeader()) {
			return switch (tier) {
				case WEAK -> 38;
				case STRONG -> 210;
				default -> 118;
			};
		}

		return switch (tier) {
			case WEAK -> 45;
			case STRONG -> 250;
			default -> 140;
		};
	}

	@Override
	public int getBlockBreakWarmupTicks() {
		if (this.getCrewRole() == CrewRole.BREACHER) {
			return 18;
		}

		if (this.isCrewLeader()) {
			return 22;
		}

		return 30;
	}

	@Override
	public int getUrgentBlockBreakWarmupTicks() {
		if (this.getCrewRole() == CrewRole.BREACHER) {
			return 6;
		}

		return 10;
	}

	@Override
	public float getBlockBreakAttemptChance() {
		return this.getCrewRole() == CrewRole.BREACHER ? 1.0F : 0.92F;
	}

	@Override
	public boolean canOpenCrossedDoors() {
		return true;
	}

	@Override
	public boolean canBuildToReach() {
		return true;
	}

	@Override
	public int getMaxBuildBlocks() {
		return this.getCrewRole() == CrewRole.BREACHER || this.isCrewLeader()
				? PressureSettings.getNamedCrewBreacherBuildBudget()
				: PressureSettings.getNamedCrewBuildBudget();
	}

	@Override
	public int getBuildBlockTicks() {
		return this.getCrewRole() == CrewRole.BREACHER || this.isCrewLeader() ? 2 : 4;
	}

	@Override
	public int getBreachScanSideRange() {
		return this.getCrewRole() == CrewRole.BREACHER || this.isCrewLeader() ? 3 : 2;
	}

	@Override
	public int getBreachScanForwardRange() {
		return this.getCrewRole() == CrewRole.BREACHER || this.isCrewLeader() ? 4 : 3;
	}

	@Override
	public int getBreachScanHeight() {
		return 4;
	}

	@Override
	public int getBreachCoordinationRange() {
		return this.getCrewRole() == CrewRole.BREACHER || this.isCrewLeader() ? 11 : 9;
	}

	@Override
	public float getBreachCoordinationChance() {
		return 0.95F;
	}

	@Override
	protected void initEquipment(Random random, LocalDifficulty localDifficulty) {
		equipMainHand(
				random,
				0.018F,
				gear(Items.IRON_SWORD, 0.28F),
				gear(Items.IRON_AXE, 0.56F),
				gear(Items.CROSSBOW, 0.80F),
				gear(Items.DIAMOND_SWORD, 0.85F),
				gear(Items.DIAMOND_AXE, 0.89F));
		equipOffHand(random, Items.SHIELD, 0.42F, 0.010F);
		equipIronArmor(random, 0.42F, 0.38F, 0.32F, 0.34F, 0.010F);
		equipDiamondArmor(random, 0.04F, 0.03F, 0.02F, 0.025F, 0.006F);
		equipArmorPiece(random, net.minecraft.entity.EquipmentSlot.HEAD, Items.GOLDEN_HELMET, 0.12F, 0.006F);
	}

	@Override
	protected void onCrewRoleAssigned(CrewRole role) {
		if (this.crewRoleLoadoutApplied) {
			return;
		}

		applyCrewRoleLoadout(role, this.getRandom());
		this.crewRoleLoadoutApplied = true;
	}

	public boolean isHoldingRangedCrewWeapon() {
		return this.isHoldingRangedWeapon();
	}

	public static void assignHuntingPartyCrewRoles(List<AbstractCrossedEntity> spawned, AbstractCrossedEntity partyLeader, Random random) {
		if (!PressureSettings.areCrewRolesEnabled()) {
			return;
		}

		List<NamedCrewCrossedEntity> namedCrew = new ArrayList<>();

		for (AbstractCrossedEntity member : spawned) {
			if (member instanceof NamedCrewCrossedEntity named) {
				namedCrew.add(named);
			}
		}

		if (namedCrew.isEmpty()) {
			return;
		}

		UUID crewId = UUID.randomUUID();

		if (!PressureSettings.isCrewLeaderEnabled()) {
			int roleIndex = 0;

			for (NamedCrewCrossedEntity member : namedCrew) {
				member.assignCrewRole(crewId, null, roleAt(roleIndex++));
			}

			return;
		}

		NamedCrewCrossedEntity crewLeader = namedCrew.stream()
				.filter(AbstractCrossedEntity::isHuntLeader)
				.findFirst()
				.orElse(namedCrew.size() > 1 || partyLeader == null ? namedCrew.get(0) : null);

		if (crewLeader == null) {
			NamedCrewCrossedEntity member = namedCrew.get(0);
			member.assignCrewRole(crewId, partyLeader.getUuid(), randomRoleForSingleNamedMember(random));
			return;
		}

		crewLeader.makeCrewLeader(crewId);
		int roleIndex = 0;

		for (NamedCrewCrossedEntity member : namedCrew) {
			if (member == crewLeader) {
				continue;
			}

			member.assignCrewRole(crewId, crewLeader.getUuid(), roleAt(roleIndex));
			roleIndex++;
		}
	}

	private void applyCrewRoleLoadout(CrewRole role, Random random) {
		switch (role) {
			case LEADER -> {
				if (!this.isHuntLeader()) {
					makeHuntLeader(random, true);
				}
			}
			case SCOUT -> {
				addAttributeBase(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.025D);
				equipMainHand(random, 0.008F, gear(Items.IRON_SWORD, 0.55F), gear(Items.IRON_AXE, 0.82F));
				equipLeatherArmor(random, 0.20F, 0.12F, 0.10F, 0.28F, 0.006F);
				equipArmorPiece(random, EquipmentSlot.FEET, Items.IRON_BOOTS, 0.18F, 0.004F);
			}
			case BREACHER -> {
				equipMainHand(random, 0.006F, gear(Items.IRON_AXE, 0.72F), gear(Items.DIAMOND_AXE, 0.82F), gear(Items.IRON_PICKAXE, 0.96F));
				equipOffHand(random, Items.SHIELD, 0.35F, 0.004F);
				equipIronArmor(random, 0.32F, 0.30F, 0.24F, 0.26F, 0.006F);
			}
			case RANGED -> {
				if (!PressureSettings.isRangedCrossedEnabled()) {
					applyCrewRoleLoadout(CrewRole.GUARD, random);
					return;
				}

				equipMainHand(random, 0.006F, gear(Items.CROSSBOW, 0.70F), gear(Items.BOW, 0.98F));
				equipOffHand(random, Items.SHIELD, 0.18F, 0.002F);
				equipChainArmor(random, 0.30F, 0.24F, 0.18F, 0.22F, 0.006F);
				setRangedShotsRemaining(random.nextBetween(16, 24));
			}
			case GUARD -> {
				equipMainHand(random, 0.006F, gear(Items.IRON_SWORD, 0.60F), gear(Items.IRON_AXE, 0.92F));
				this.equipStack(EquipmentSlot.OFFHAND, damagedStack(Items.SHIELD, random));
				this.setEquipmentDropChance(EquipmentSlot.OFFHAND, 0.002F);
				equipIronArmor(random, 0.42F, 0.40F, 0.34F, 0.36F, 0.006F);
			}
			case NORMAL -> {
				if (random.nextFloat() < 0.35F) {
					equipOffHand(random, Items.SHIELD, 0.30F, 0.004F);
				}
			}
		}
	}

	private static CrewRole randomRoleForSingleNamedMember(Random random) {
		float roll = random.nextFloat();

		if (roll < 0.35F) {
			return CrewRole.BREACHER;
		}

		if (roll < 0.65F) {
			return PressureSettings.isRangedCrossedEnabled() ? CrewRole.RANGED : CrewRole.GUARD;
		}

		return CrewRole.GUARD;
	}

	private static CrewRole roleAt(int roleIndex) {
		CrewRole role = GROUP_ROLE_SEQUENCE[roleIndex % GROUP_ROLE_SEQUENCE.length];
		return role == CrewRole.RANGED && !PressureSettings.isRangedCrossedEnabled() ? CrewRole.GUARD : role;
	}

	private void addAttributeBase(net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> attribute, double amount) {
		EntityAttributeInstance instance = this.getAttributeInstance(attribute);

		if (instance != null) {
			instance.setBaseValue(instance.getBaseValue() + amount);
		}
	}

	private static final class NamedCrewSpawnData implements EntityData {
		private final UUID crewId;
		private UUID leaderUuid;
		private int membersAssigned;

		private NamedCrewSpawnData(UUID crewId) {
			this.crewId = crewId;
		}

		private UUID crewId() {
			return this.crewId;
		}

		private UUID leaderUuid() {
			return this.leaderUuid;
		}

		private boolean hasLeader() {
			return this.leaderUuid != null;
		}

		private void setLeader(UUID leaderUuid) {
			this.leaderUuid = leaderUuid;
		}

		private CrewRole nextMemberRole() {
			int roleIndex = Math.max(0, this.membersAssigned - 1);
			return GROUP_ROLE_SEQUENCE[roleIndex % GROUP_ROLE_SEQUENCE.length];
		}

		private void incrementMembers() {
			this.membersAssigned++;
		}
	}
}
