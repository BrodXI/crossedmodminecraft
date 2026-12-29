package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import com.mojang.datafixers.util.Pair;
import net.minecraft.network.packet.s2c.play.EntityEquipmentUpdateS2CPacket;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.item.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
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

	private static final Identifier STRENGTH_HEALTH_ID = Identifier.of("crossed_nomad", "crew_strength_health");
	private static final Identifier STRENGTH_DAMAGE_ID = Identifier.of("crossed_nomad", "crew_strength_damage");
	private static final double BASE_MOVEMENT_SPEED = 0.30D;
	/** Vanilla ignores an equal hit while a victim's regeneration timer is above this. */
	private static final int HIT_IMMUNITY_TICKS = 10;

	/** Synced because crew state is server-only and the client picks the body from it. */
	private static final TrackedData<Boolean> BRUTE = DataTracker.registerData(
			NamedCrewCrossedEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	private boolean crewRoleLoadoutApplied;
	private CrewSkill crewStrength = CrewSkill.UNRANKED;
	private CrewSkill crewIntelligence = CrewSkill.UNRANKED;
	private CrewCommand.Order crewOrder;
	long nextFocusReviewTick;
	long holdUntil;
	long nextHoldTick;

	public NamedCrewCrossedEntity(EntityType<? extends Crossed> entityType, World world) {
		super(entityType, world, 16);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(BRUTE, false);
	}

	/** The rare crew boss. It is a body, not a rank: it outlives a broken crew and never passes to a successor. */
	public boolean isBrute() {
		return this.dataTracker.get(BRUTE);
	}

	private void dropLeaderBanner() {
		if (!this.getEquippedStack(EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER)) {
			return;
		}
		this.equipStack(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		if (this.getWorld() instanceof ServerWorld world) {
			// A mob that has just joined already showed the banner to nearby players, and its first tick
			// compares against an empty hand, so vanilla would never tell them that it is gone.
			world.getChunkManager().sendToNearbyPlayers(this, new EntityEquipmentUpdateS2CPacket(
					this.getId(), List.of(Pair.of(EquipmentSlot.OFFHAND, ItemStack.EMPTY))));
		}
	}

	@Override
	protected boolean carriesLeaderBanner() {
		return !this.isBrute();
	}

	public void setBrute(boolean brute) {
		this.dataTracker.set(BRUTE, brute);
		if (brute) {
			// The club is part of the right arm; vanilla makes one mob in twenty left-handed.
			this.setLeftHanded(false);
			dropLeaderBanner();
			// Replaces only the generated name, never a name tag.
			if (this.getCustomName() != null && NamedCrewNames.leader(this.getCrewId(), this.getUuid())
					.equals(this.getCustomName().getString())) {
				this.setCustomName(Text.literal(NamedCrewNames.BRUTE));
			}
		}
	}

	@Override
	public void makeCrewLeader(UUID crewId) {
		super.makeCrewLeader(crewId);
		if (BruteCrew.rolls(crewId, PressureSettings.getBruteLeaderChance())) {
			setBrute(true);
		}
	}

	public static DefaultAttributeContainer.Builder createAttributes() {
		return createCrossedAttributes(32.0D, 7.0D, BASE_MOVEMENT_SPEED, 6.0D, 48.0D);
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
			rollCrewSkills(this.getRandom());
		}

		crewData.incrementMembers();
		return crewData;
	}

	@Override
	protected double getMeleeSpeed() {
		return crewPursuitSpeed(this.getCrewRole() == CrewRole.RANGED ? 1.02D : 1.16D);
	}

	@Override
	protected double getOpenGroundSprintPursuitSpeed() {
		// Both Named roles can pace a sustained sprint, while RANGED stays slightly
		// more measured than the other crew roles.
		return crewPursuitSpeed(this.getCrewRole() == CrewRole.RANGED ? 1.25D : 1.27D);
	}

	/**
	 * Ranked followers give up a little pace so the leader stays the best pursuer. A scout keeps its
	 * faster legs for travelling, but in a chase no follower outruns the leader.
	 */
	private double crewPursuitSpeed(double speed) {
		if (!this.crewIntelligence.isRanked() || this.isCrewLeader()) {
			return speed;
		}
		double legs = this.getAttributeBaseValue(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		double leaderSpeed = legs > BASE_MOVEMENT_SPEED ? speed * BASE_MOVEMENT_SPEED / legs : speed;
		return leaderSpeed * (this.getCrewRole() == CrewRole.SCOUT
				? CrewSkill.VETERAN.pursuitFactor() : this.crewIntelligence.pursuitFactor());
	}

	public CrewSkill getCrewStrength() {
		return this.crewStrength;
	}

	public CrewSkill getCrewIntelligence() {
		return this.crewIntelligence;
	}

	/** Sets both grades. Safe to repeat: the strength modifiers replace, never stack. */
	public void setCrewSkills(CrewSkill strength, CrewSkill intelligence) {
		float healthShare = this.getHealth() / this.getMaxHealth();
		this.crewStrength = strength;
		this.crewIntelligence = intelligence;
		applyStrength(EntityAttributes.GENERIC_MAX_HEALTH, STRENGTH_HEALTH_ID, strength.healthFactor());
		applyStrength(EntityAttributes.GENERIC_ATTACK_DAMAGE, STRENGTH_DAMAGE_ID, strength.damageFactor());
		if (this.isAlive()) {
			this.setHealth(this.getMaxHealth() * healthShare);
		}
	}

	private void applyStrength(net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> attribute,
			Identifier id, double factor) {
		EntityAttributeInstance instance = this.getAttributeInstance(attribute);
		if (instance == null) {
			return;
		}
		instance.removeModifier(id);
		if (factor != 1.0D) {
			instance.addPersistentModifier(new EntityAttributeModifier(
					id, factor - 1.0D, EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}

	private void rollCrewSkills(Random random) {
		if (!PressureSettings.isCrewHierarchyEnabled()) {
			return;
		}
		CrewRole role = this.getCrewRole();
		CrewSkill strength = CrewSkill.roll(random, role == CrewRole.BREACHER || role == CrewRole.GUARD);
		CrewSkill intelligence = CrewSkill.roll(random, role == CrewRole.SCOUT || role == CrewRole.RANGED);
		if (role == CrewRole.SCOUT && !intelligence.tactical()) {
			// The first follower is always sharp enough to carry out orders, so no crew is leader plus rabble.
			intelligence = CrewSkill.REGULAR;
		}
		setCrewSkills(strength, intelligence);
	}

	@Override
	public int getMeleeIntervalTicks() {
		return this.crewStrength.attackIntervalTicks();
	}

	@Override
	public int getParkourPlanHops() {
		return this.crewIntelligence.parkourHops();
	}

	@Override
	public int getParkourReplanTicks() {
		return this.crewIntelligence.parkourReplanTicks();
	}

	@Override
	public int getRangedAttackCooldownTicks() {
		return (int) Math.round(super.getRangedAttackCooldownTicks() * this.crewIntelligence.rangedFactor());
	}

	@Override
	protected float getRangedInaccuracy() {
		return (float) (super.getRangedInaccuracy() * this.crewIntelligence.rangedFactor());
	}

	@Override
	protected void mobTick() {
		super.mobTick();
		if (this.isCrewLeader() && this.getWorld() instanceof ServerWorld world
				&& (world.getTime() + this.getId()) % CrewCommand.ORDER_INTERVAL_TICKS == 0L
				&& PressureSettings.isCrewHierarchyEnabled() && !this.hasChaoticOrBrokenCohesion()) {
			CrewCommand.issue(this, world);
		}
	}

	@Override
	public boolean damage(DamageSource source, float amount) {
		boolean hurt = super.damage(source, amount);
		if (hurt && this.isAlive() && this.isCrewLeader() && this.getWorld() instanceof ServerWorld world
				&& source.getAttacker() instanceof LivingEntity attacker && !(attacker instanceof Crossed)
				&& PressureSettings.isCrewHierarchyEnabled() && !this.hasChaoticOrBrokenCohesion()) {
			CrewCommand.rally(this, attacker, world);
		}
		return hurt;
	}

	/** A real, local order, deliberately transient: it may never outlive the issuer or become a food hunt. */
	private UUID rallyAnimal;
	private UUID rallyIssuer;
	private int rallySince;

	void answerRally(NamedCrewCrossedEntity leader, LivingEntity attacker) {
		if (isAnimalTarget(attacker)) {
			this.rallyAnimal = attacker.getUuid();
			this.rallyIssuer = leader.getUuid();
			this.rallySince = this.age;
		}
		if (canTrackLiveTarget(attacker)) {
			setTarget(attacker);
		} else if (isAnimalTarget(attacker)) {
			this.rallyAnimal = null;
		}
	}

	@Override
	boolean defendingAgainstAnimal(LivingEntity target) {
		if (super.defendingAgainstAnimal(target)) { return true; }
		if (!target.getUuid().equals(this.rallyAnimal) || this.age - this.rallySince >= 100
				|| !this.rallyIssuer.equals(getCrewLeaderUuid()) || hasBrokenCohesion()) { return false; }
		Crossed leader = getCrewLeader();
		return leader != null && leader.getAttacker() == target && leader.age - leader.getLastAttackedTime() < 100;
	}

	void receiveOrder(CrewCommand.Order order) {
		this.crewOrder = order;
	}

	private boolean isUnderOrdersAgainst(LivingEntity target) {
		return this.crewOrder != null && target != null && this.getWorld().getTime() <= this.crewOrder.until()
				&& target.getUuid().equals(this.crewOrder.targetUuid());
	}

	@Override
	public double getCrewApproachBearing(LivingEntity target) {
		return isUnderOrdersAgainst(target) ? this.crewOrder.approachBearing() : Double.NaN;
	}

	@Override
	public boolean isHoldingApproach(LivingEntity target) {
		return isUnderOrdersAgainst(target) && this.crewOrder.hold() && this.hurtTime == 0;
	}

	/** A coordinated crew takes turns: nobody wastes a swing on a victim still shrugging off the last hit. */
	@Override
	public boolean shouldHoldStrike(LivingEntity target) {
		return isUnderOrdersAgainst(target) && target.timeUntilRegen > HIT_IMMUNITY_TICKS;
	}

	/**
	 * After a crew leader's confirmed death, hands command to the most capable survivor. They step up to
	 * veteran grade but never become a second full leader, so killing the original still weakens the crew.
	 */
	public static NamedCrewCrossedEntity promoteSuccessor(UUID fallenLeader, List<? extends Crossed> group) {
		if (!PressureSettings.isCrewHierarchyEnabled() || fallenLeader == null) {
			return null;
		}
		List<NamedCrewCrossedEntity> survivors = new ArrayList<>();
		for (Crossed member : group) {
			if (member instanceof NamedCrewCrossedEntity named && named.isAlive() && named.getCrewId() != null
					&& fallenLeader.equals(named.getCrewLeaderUuid())) {
				survivors.add(named);
			}
		}
		NamedCrewCrossedEntity successor = CrewCommand.chooseSuccessor(survivors);
		if (successor == null) {
			return null;
		}
		boolean ranged = successor.isDedicatedRangedRole();
		successor.crewRoleLoadoutApplied = true;
		successor.setCrewSkills(stepUp(successor.crewStrength), stepUp(successor.crewIntelligence));
		successor.assumeCommand(successor.getCrewId());
		if (ranged) {
			successor.equipStack(EquipmentSlot.MAINHAND, damagedStack(Items.IRON_SWORD, successor.getRandom()));
		}
		for (Crossed member : group) {
			if (member == successor) {
				continue;
			}
			if (member instanceof NamedCrewCrossedEntity named && survivors.contains(named)) {
				named.crewRoleLoadoutApplied = true;
				named.assignCrewRole(successor.getCrewId(), successor.getUuid(), named.getCrewRole());
			}
			if (fallenLeader.equals(member.getHuntingPartyLeaderUuid())) {
				member.setHuntingPartyLeader(successor);
			}
		}
		return successor;
	}

	private static CrewSkill stepUp(CrewSkill skill) {
		return skill.isRanked() && skill.compareTo(CrewSkill.VETERAN) < 0 ? CrewSkill.VETERAN : skill;
	}

	/** Spawns one complete crew the way natural generation does; used by the test command. */
	public static List<NamedCrewCrossedEntity> spawnCrew(ServerWorld world, List<BlockPos> positions) {
		List<NamedCrewCrossedEntity> crew = new ArrayList<>();
		EntityData data = new NamedCrewSpawnData(UUID.randomUUID());
		for (BlockPos position : positions) {
			NamedCrewCrossedEntity member = com.branrod.crossednomad.registry.ModEntities.NAMED_CREW_CROSSED.create(world);
			if (member == null) {
				continue;
			}
			member.refreshPositionAndAngles(position, world.getRandom().nextFloat() * 360.0F, 0.0F);
			data = member.initialize(world, world.getLocalDifficulty(position), SpawnReason.COMMAND, data);
			if (world.spawnEntity(member)) {
				crew.add(member);
			}
		}
		return crew;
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
		return (int) Math.round(1200 * this.crewIntelligence.searchFactor());
	}

	@Override
	protected int getMaxLastKnownSearchTicks() {
		return (int) Math.round(2400 * this.crewIntelligence.searchFactor());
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
		if (this.isCrewLeader() && !this.crewStrength.isRanked() && PressureSettings.isCrewHierarchyEnabled()) {
			setCrewSkills(CrewSkill.LEADER, CrewSkill.LEADER);
		}
		refreshNamedCrewIdentity();
	}

	@Override
	protected void onCrewMembershipRestored() {
		refreshNamedCrewIdentity();
	}

	/** First assignment of an individual that has never been out in the world before. */
	void enterCrew(UUID crewId, UUID leaderUuid, int index) {
		if (leaderUuid == null || leaderUuid.equals(this.getUuid())) {
			makeCrewLeader(crewId);
		} else {
			assignCrewRole(crewId, leaderUuid, roleAt(Math.max(0, index - 1)));
			rollCrewSkills(this.getRandom());
		}
	}

	/** Command of the crew has passed to this one while nobody was watching. */
	void succeedAsLeader(UUID crewId) {
		assumeCommand(crewId);
	}

	/** A crew name belongs to every member, but only its leader wears a nameplate. */
	public String getNamedCrewName() {
		return NamedCrewNames.crew(this.getCrewId());
	}

	private String generatedName() {
		return this.isBrute() ? NamedCrewNames.BRUTE
				: NamedCrewNames.leader(this.getCrewId(), this.getUuid());
	}

	private void refreshNamedCrewIdentity() {
		if (this.isCrewLeader()) {
			if (this.getCustomName() == null) {
				this.setCustomName(Text.literal(generatedName()));
			}
			this.setCustomNameVisible(true);
		} else if (this.getCrewId() != null) {
			// A promoted/demoted member must never keep another leader's marker.
			dropLeaderBanner();
			String generated = generatedName();
			if (this.getCustomName() != null && generated.equals(this.getCustomName().getString())) {
				this.setCustomName(null);
				this.setCustomNameVisible(false);
			}
		}
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt) {
		super.writeCustomDataToNbt(nbt);
		nbt.putString("CrewStrength", this.crewStrength.name());
		nbt.putString("CrewIntelligence", this.crewIntelligence.name());
		nbt.putBoolean("CrewRoleLoadoutApplied", this.crewRoleLoadoutApplied);
		nbt.putBoolean("Brute", this.isBrute());
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt) {
		super.readCustomDataFromNbt(nbt);
		// Saves from before crew grades: a member with a crew already received its one role loadout.
		this.crewRoleLoadoutApplied = nbt.contains("CrewRoleLoadoutApplied")
				? nbt.getBoolean("CrewRoleLoadoutApplied") : this.getCrewId() != null;
		setBrute(nbt.getBoolean("Brute"));
		// The matching attribute modifiers were restored with the vanilla attributes above.
		this.crewStrength = CrewSkill.read(nbt.getString("CrewStrength"));
		this.crewIntelligence = CrewSkill.read(nbt.getString("CrewIntelligence"));
		if (this.isCrewLeader() && !this.crewStrength.isRanked() && PressureSettings.isCrewHierarchyEnabled()) {
			setCrewSkills(CrewSkill.LEADER, CrewSkill.LEADER);
		}
		refreshNamedCrewIdentity();
	}

	public boolean isHoldingRangedCrewWeapon() {
		return this.isHoldingRangedWeapon();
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
			member.rollCrewSkills(random);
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
