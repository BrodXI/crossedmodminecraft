package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.item.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public class NamedCrewCrossedEntity extends Crossed {
	private static final CrewRole[] GROUP_ROLE_SEQUENCE = {
			CrewRole.SCOUT,
			CrewRole.BREACHER,
			CrewRole.RANGED,
			CrewRole.GUARD,
			CrewRole.NORMAL,
			CrewRole.BREACHER
	};

	private boolean crewRoleLoadoutApplied;

	public NamedCrewCrossedEntity(EntityType<? extends Crossed> entityType, World world) {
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
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData) {
		EntityData initializedData = super.initialize(
				world,
				difficulty,
				spawnReason,
				entityData instanceof NamedCrewSpawnData ? null : entityData);

		// Spawn eggs and isolated event spawns are skilled Named individuals, not
		// one-person banner crews. Only an actual natural group assigns a leader.
		if (spawnReason != SpawnReason.NATURAL && !(entityData instanceof NamedCrewSpawnData)) {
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
	protected double getOpenGroundSprintPursuitSpeed() {
		// Both Named roles can pace a sustained sprint, while RANGED stays slightly
		// more measured than the other crew roles.
		return this.getCrewRole() == CrewRole.RANGED ? 1.25D : 1.27D;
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

	/**
	 * An active Named builder may borrow one cobblestone from a nearby idle
	 * member of its exact crew. The donor pays its own renewable budget; no
	 * material is duplicated, and no second actor gains terrain-action ownership.
	 * Do not drain a crewmate already executing terrain work.
	 */
	@Override
	protected Crossed findConstructionSupplyDonor() {
		UUID crew = getCrewId();
		if (crew == null || !this.isAlive() || !(getWorld() instanceof ServerWorld world)) {
			return null;
		}
		NamedCrewCrossedEntity best = null;
		for (NamedCrewCrossedEntity member : world.getEntitiesByClass(
				NamedCrewCrossedEntity.class,
				getBoundingBox().expand(6.0D, 3.0D, 6.0D),
				other -> other != this && other.isAlive() && !other.isRemoved()
						&& crew.equals(other.getCrewId()) && other.getBuildBlocksAvailable() > 0
						&& !other.isTerrainAccessActive())) {
			if (member.squaredDistanceTo(this) > 36.0D) {
				continue;
			}
			if (best == null
					|| member.getBuildBlocksAvailable() > best.getBuildBlocksAvailable()
					|| member.getBuildBlocksAvailable() == best.getBuildBlocksAvailable()
							&& member.getUuid().compareTo(best.getUuid()) < 0) {
				best = member;
			}
		}
		return best;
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
		if (!this.crewRoleLoadoutApplied) {
			applyCrewRoleLoadout(role, this.getRandom());
			this.crewRoleLoadoutApplied = true;
		}
		refreshNamedCrewIdentity();
	}

	/** A crew name belongs to every member, but only its leader wears a nameplate. */
	public String getNamedCrewName() {
		return NamedCrewNames.crew(this.getCrewId());
	}

	private void refreshNamedCrewIdentity() {
		if (this.isCrewLeader()) {
			if (this.getCustomName() == null) {
				this.setCustomName(Text.literal(NamedCrewNames.leader(this.getCrewId(), this.getUuid())));
			}
			this.setCustomNameVisible(true);
		} else if (this.getCrewId() != null) {
			// A promoted/demoted member must never keep another leader's marker.
			if (this.getEquippedStack(EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER)) {
				this.equipStack(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			}
			String generated = NamedCrewNames.leader(this.getCrewId(), this.getUuid());
			if (this.getCustomName() != null && generated.equals(this.getCustomName().getString())) {
				this.setCustomName(null);
				this.setCustomNameVisible(false);
			}
		}
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt) {
		super.readCustomDataFromNbt(nbt);
		refreshNamedCrewIdentity();
	}

	public boolean isHoldingRangedCrewWeapon() {
		return this.isHoldingRangedWeapon();
	}

	/** Players just reaching iron face iron-equipped Named rather than surprise diamond weapons. */
	public void limitEquipmentToIron() {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
				EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			var stack = this.getEquippedStack(slot);
			var item = stack.getItem();
			var replacement = switch (slot) {
				case MAINHAND, OFFHAND -> item == Items.DIAMOND_SWORD || item == Items.NETHERITE_SWORD
						? Items.IRON_SWORD : item == Items.DIAMOND_AXE || item == Items.NETHERITE_AXE
						? Items.IRON_AXE : item == Items.DIAMOND_PICKAXE || item == Items.NETHERITE_PICKAXE
						? Items.IRON_PICKAXE : null;
				case HEAD -> item == Items.DIAMOND_HELMET || item == Items.NETHERITE_HELMET ? Items.IRON_HELMET : null;
				case CHEST -> item == Items.DIAMOND_CHESTPLATE || item == Items.NETHERITE_CHESTPLATE ? Items.IRON_CHESTPLATE : null;
				case LEGS -> item == Items.DIAMOND_LEGGINGS || item == Items.NETHERITE_LEGGINGS ? Items.IRON_LEGGINGS : null;
				case FEET -> item == Items.DIAMOND_BOOTS || item == Items.NETHERITE_BOOTS ? Items.IRON_BOOTS : null;
				default -> null;
			};
			if (replacement != null) {
				this.equipStack(slot, damagedStack(replacement, this.getRandom()));
			}
		}
	}

	public static void assignHuntingPartyCrewRoles(List<Crossed> spawned, Crossed partyLeader, Random random) {
		if (!PressureSettings.areCrewRolesEnabled()) {
			return;
		}

		List<NamedCrewCrossedEntity> namedCrew = new ArrayList<>();

		for (Crossed member : spawned) {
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
				.filter(Crossed::isHuntLeader)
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
			int roleIndex = Math.max(0, this.membersAssigned - (this.hasLeader() ? 1 : 0));
			return roleAt(roleIndex);
		}

		private void incrementMembers() {
			this.membersAssigned++;
		}
	}
}
