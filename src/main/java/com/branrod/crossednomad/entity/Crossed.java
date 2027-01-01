package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.branrod.crossednomad.population.PopulationDirector;
import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.camp.CampRole;
import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.boat.BoatCrossing;
import com.branrod.crossednomad.boat.BoatCrossings;
import com.branrod.crossednomad.cohesion.CohesionState;
import com.branrod.crossednomad.cohesion.CrewCohesionData;
import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.entity.ai.CrossedObjectiveProviders;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.entity.ai.CrossedTraversalMeleeGoal;
import com.branrod.crossednomad.entity.ai.CrossedOpenDoorGoal;
import com.branrod.crossednomad.entity.ai.CrossedPlayerTargetGoal;
import com.branrod.crossednomad.entity.ai.CrossedFireLane;
import com.branrod.crossednomad.entity.ai.CrossedRangedAttackGoal;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.branrod.crossednomad.raid.RaidDestruction;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.RangedAttackMob;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.WaterCreatureEntity;
import net.minecraft.entity.passive.GolemEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.ChestBoatEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.entity.ai.CrossedSwimMotion;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.MathHelper;

		public abstract class Crossed extends HostileEntity implements RangedAttackMob {
			private static final String TERRAIN_DEBUG_COMMAND_TAG = "crossed_nomad.terrain_debug";
		private static final Identifier LEGACY_ZOMBIE_RANDOM_SPAWN_BONUS_ID = Identifier.ofVanilla("zombie_random_spawn_bonus");
		private static final Identifier LEGACY_LEADER_ZOMBIE_BONUS_ID = Identifier.ofVanilla("leader_zombie_bonus");
		private static final Identifier LEGACY_RANDOM_SPAWN_BONUS_ID = Identifier.ofVanilla("random_spawn_bonus");
		private static final double HUNTING_GOAL_ENTITY_RADIUS_SQUARED = 196.0D;
	private static final double HUNTING_DIRECT_THREAT_DISTANCE_SQUARED = 25.0D;
	private static final double HUNTING_PATH_BLOCK_DISTANCE_SQUARED = 9.0D;
	private static final double HUNTING_PATH_BLOCK_WIDTH_SQUARED = 2.25D;
	private static final double GOLEM_RETALIATION_RADIUS = 18.0D;
	private static final double GOLEM_RETALIATION_RADIUS_SQUARED = GOLEM_RETALIATION_RADIUS * GOLEM_RETALIATION_RADIUS;
	private static final double LOST_TARGET_FORGET_DISTANCE_MULTIPLIER = 2.0D;
	/** How long somebody stands still, without a way to a player they do not see, before that pursuit is over. */
	private static final int PURSUIT_PATIENCE_TICKS = 1200;
	private static final double PURSUIT_STAND_RADIUS = 3.0D;
	/** How long nobody talks them back into a pursuit they have just given up. */
	private static final int PURSUIT_GIVEN_UP_TICKS = 2400;
	private static final int LAST_KNOWN_TARGET_MEMORY_INTERVAL_TICKS = 40;
	private static final int PRIORITY_TARGET_RECHECK_TICKS = 10;
	private static final int PRIORITY_PLAYER_PATH_RECHECK_TICKS = 40;
	private static final int THREAT_AUDIO_CHECK_TICKS = 20;
	private static final double THREAT_AUDIO_RADIUS_SQUARED = 144.0D;
	/** One sound per nearby player rather than one sound per Crossed in a large raiding party. */
	private static final CrossedThreatAudioGate<PlayerEntity> THREAT_AUDIO_GATE =
			new CrossedThreatAudioGate<>(110);
	private static final int GOLEM_THREAT_SCAN_RECHECK_TICKS = 40;
	private static final int PRIORITY_CIVILIAN_COMMITMENT_TICKS = 600;
	private static final int PRIORITY_CIVILIAN_UNSEEN_TICKS = 200;
	private static final double HUNTING_TRAVEL_PLAYER_NOTICE_RANGE = 18.0D;
	private static final double HUNTING_LEADER_TRAVEL_PLAYER_NOTICE_RANGE = 24.0D;
	private static final double SNEAKING_NOTICE_MULTIPLIER = 0.55D;
	private static final double WITHDRAWAL_FIGHT_DISTANCE_SQUARED = 4.0D * 4.0D;
	private static final int TERRAIN_CLAIM_WAIT_ALLOWANCE_TICKS = 400;
	private static final int TERRAIN_OBJECTIVE_TRANSITION_ALLOWANCE_TICKS = 40;
	private static final int TERRAIN_MAX_BREAK_ACTION_ALLOWANCE_TICKS = 4200;
	private static final int TERRAIN_NONCONSTRUCTION_HARD_CAP_TICKS = 4800;
	private static final int TERRAIN_CONSTRUCTION_HARD_CAP_TICKS = 48000;
	private static final String HUNTING_TERRAIN_WATCHDOG_NBT = "HuntingTerrainObjectiveWatchdog";
	private static final String LAST_KNOWN_TERRAIN_WATCHDOG_NBT = "LastKnownTerrainObjectiveWatchdog";
	private static final String VILLAGE_WARNING_TERRAIN_WATCHDOG_NBT = "VillageWarningTerrainObjectiveWatchdog";

	private CrossedRole crossedRole = CrossedRole.NORMAL;
	private UUID huntingPartyId;
	private UUID activeRaidId;
	private UUID huntingPartyPlayerTargetUuid;
	private UUID huntingPartyLeaderUuid;
	private BlockPos huntingPartyInvestigationTarget;
	private String coordinateObjectiveDimension;
	private long huntingPartyInvestigationUntil = -1L;
	private long huntingPartyInvestigationCopiedExpiryCap = -1L;
	private boolean huntingPartyInvestigationReached;
	private boolean huntLeaderStatsApplied;
	private long nextStrikeAt = Long.MIN_VALUE / 2L;
	private static final int PREY_PATIENCE_TICKS = 400;
	private static final int PREY_FORGONE_TICKS = 6000;
	private static final int STRIKE_APPROACH_TICKS = 6;
	private UUID rememberedPlayerTargetUuid;
	private long rememberedPlayerTargetRevision;
	private BlockPos lastKnownTargetPos;
	private UUID lastKnownTargetPlayerUuid;
	private long lastKnownTargetPlayerRevision = -1L;
	private long lastKnownTargetSeenAt = -1L;
	private long lastKnownTargetSearchUntil = -1L;
	private long lastKnownTargetSearchCopiedExpiryCap = -1L;
	private BlockPos villageWarningInvestigationTarget;
	private long villageWarningInvestigationUntil = -1L;
	private long villageWarningInvestigationCopiedExpiryCap = -1L;
	private UUID villageWarningInvestigationGeneration;
	private long villageWarningInvestigationRevision;
	private TerrainObjectiveWatchdog recoveryCreditOwner;
	private long recoveryCreditDeadline;
	private final TerrainObjectiveWatchdog huntingObjectiveWatchdog = new TerrainObjectiveWatchdog();
	private final TerrainObjectiveWatchdog lastKnownObjectiveWatchdog = new TerrainObjectiveWatchdog();
	private final TerrainObjectiveWatchdog villageWarningObjectiveWatchdog = new TerrainObjectiveWatchdog();
	private UUID priorityCivilianTargetUuid;
	private BlockPos priorityCivilianTargetPos;
	private long priorityCivilianTargetUntil = -1L;
	/** Which copy of its population record this body is, or -1 for a Crossed nobody keeps a record of. */
	private int populationGeneration = -1;
	/** Activity and posture in one, so that a client never sees one without the other. */
	private static final net.minecraft.entity.data.TrackedData<Integer> CAMP_POSE = net.minecraft.entity.data.DataTracker.registerData(
			Crossed.class, net.minecraft.entity.data.TrackedDataHandlerRegistry.INTEGER);
	/** Shown only: lets clients draw back an arm before the blow that is about to come. */
	private static final net.minecraft.entity.data.TrackedData<Boolean> WINDING_UP = net.minecraft.entity.data.DataTracker.registerData(
			Crossed.class, net.minecraft.entity.data.TrackedDataHandlerRegistry.BOOLEAN);
	/** Shown only, see {@link CrossedSignal}. */
	private static final net.minecraft.entity.data.TrackedData<Integer> SIGNAL = net.minecraft.entity.data.DataTracker.registerData(
			Crossed.class, net.minecraft.entity.data.TrackedDataHandlerRegistry.INTEGER);
	private final BodyLanguage bodyLanguage = new BodyLanguage(this);
	private final WindowPeek windowPeek = new WindowPeek(this);
	private final CampRole campRole = new CampRole(this);
	private BlockPos roamDestination;
	private UUID pursuedPlayerUuid;
	private Vec3d pursuitStand;
	private int pursuitStandSince;
	private UUID givenUpPlayerUuid;
	private int givenUpUntil;
	private double roamArrival = ROAM_ARRIVAL;
	private double roamSpeed = 1.0D;
	private boolean withdrawing;
	private boolean marching;
	private boolean knowingTheWay;
	private boolean settled;
	private UUID prey;
	private double preyClosest;
	private float preyHealth;
	private int preySince;
	/** Only meat-bearing, adult animals are candidates for a food hunt. */
	private static final TagKey<EntityType<?>> FOOD_PREY = TagKey.of(RegistryKeys.ENTITY_TYPE, Identifier.of(CrossedNomad.MOD_ID, "food_prey"));
	/** Animals out of reach, and until when they are left alone. */
	private final Map<UUID, Integer> forgonePrey = new HashMap<>();
	private UUID crewId;
	private UUID crewLeaderUuid;
	private CrewRole crewRole = CrewRole.NORMAL;
	private int buildBlocksAvailable;
	private long nextBuildBlockRecoveryTick = -1L;
	private long lastBuildBlockRecoveryTick = -1L;
	private long lastBuildBlockConsumeTick = -1L;
	private boolean lastBuildBlockRecoveryStableGround;
	private int terrainConsecutiveBreaks;
	private long terrainBreakRecoveryUntil = -1L;
	private long terrainBreakChainExpiresAt = -1L;
	private int rangedShotsRemaining;
	private static final int HELD_FIRE_FORGOTTEN_TICKS = 160;
	private UUID heldFireTargetUuid;
	private long heldFireSince;
	private long heldFireLastAt;
	private static final double BOW_ASIDE_WITHIN_SQUARED = 196.0D;
	private long bowAsideUntil = -1L;
	private int persistedCohesionValue = CrewCohesionData.MAX_COHESION;
	private long nextPriorityPlayerPathCheckTick;
	private UUID lastHiddenPlayerPathCandidateUuid;
	private UUID cachedThreateningGolemUuid;
	private boolean cachedThreateningGolemResult;
	private long nextGolemThreatScanTick;
		private String lastTerrainDebugStateKey;
	private long traversalEvidenceRevision;
	private long traversalTargetRevision;
	private long huntingPartyPlayerTargetRevision;
	private PlayerEntity assignedPlayerObservationPlayer;
	private UUID assignedPlayerObservationUuid;
	private World assignedPlayerObservationWorld;
	private long assignedPlayerObservationTick = Long.MIN_VALUE;
	private long assignedPlayerObservationRevision = Long.MIN_VALUE;
	private double assignedPlayerObservationMobX;
	private double assignedPlayerObservationMobY;
	private double assignedPlayerObservationMobZ;
	private double assignedPlayerObservationMobEyeY;
	private double assignedPlayerObservationPlayerX;
	private double assignedPlayerObservationPlayerY;
	private double assignedPlayerObservationPlayerZ;
	private double assignedPlayerObservationPlayerEyeY;
	private boolean assignedPlayerObservationResult;

	public long getTraversalEvidenceRevision() { return this.traversalEvidenceRevision; }
	public long getTraversalTargetRevision() { return this.traversalTargetRevision; }
	public long getVillageWarningInvestigationRevision() { return this.villageWarningInvestigationRevision; }
	private CrossedTraversalGoal traversalGoal;
	private static final double ROAM_ARRIVAL = 6.25D;
	private static final float WATER_PENALTY = 4.0F;
	private static final float WATER_BORDER_PENALTY = 6.0F;
	/** Fluid depth at the feet up to which a swimmer against a wall is climbing out rather than over a ledge. */
	private static final double BANK_DEPTH = 1.5D;
	private boolean swimsFreely;
	private static final Identifier CROSSING_WATER = Identifier.of(CrossedNomad.MOD_ID, "crossing_water");
	private boolean crossingWater;
	/** Folded up in their pack. At most one, since nobody carries two. */
	private ItemStack carriedBoat = ItemStack.EMPTY;
	/** It was somebody else's or lay about before, so it is not lost when they die. */
	private boolean boatTaken;
	private BoatCrossing boatCrossing;
	private int nextBoatLook;

		protected Crossed(EntityType<? extends Crossed> entityType, World world, int experiencePoints) {
			super(entityType, world);
		// Every archetype can run a certified straight chase; without one, all but Named fall through
		// to the unchanged vanilla controller.
		this.moveControl = new CrossedGroundMoveControl(this);
		this.coordinateObjectiveDimension = world.getRegistryKey().getValue().toString();
		this.experiencePoints = experiencePoints;
	}

	protected static DefaultAttributeContainer.Builder createCrossedAttributes(
			double maxHealth,
			double attackDamage,
			double movementSpeed,
			double armor,
			double followRange) {
			return HostileEntity.createHostileAttributes()
					.add(EntityAttributes.GENERIC_MAX_HEALTH, maxHealth)
					.add(EntityAttributes.GENERIC_ATTACK_DAMAGE, attackDamage)
					.add(EntityAttributes.GENERIC_MOVEMENT_SPEED, movementSpeed)
					.add(EntityAttributes.GENERIC_ARMOR, armor)
					.add(EntityAttributes.GENERIC_FOLLOW_RANGE, followRange);
		}

	@Override
	protected void initGoals() {
		configureNavigation();
		int playerPriority = PressureSettings.getPlayerTargetPriority();
		int villagerPriority = PressureSettings.getVillagerTargetPriority();

		this.goalSelector.add(1, new SwimGoal(this) {
			@Override
			public boolean canStart() {
				// Its random upward kicks are what make a swimming chase bob; steering keeps its own depth.
				return !Crossed.this.isSwimPursuing() && super.canStart();
			}
		});
		this.goalSelector.add(2, new CrossedOpenDoorGoal(this));
		this.traversalGoal = new CrossedTraversalGoal(this, CrossedObjectiveProviders.defaults());
		this.goalSelector.add(3, this.traversalGoal);
		this.goalSelector.add(4, new CrossedRangedAttackGoal(this));
		this.goalSelector.add(4, new CrossedTraversalMeleeGoal(this));
		this.goalSelector.add(9, new WanderAroundFarGoal(this, getWanderSpeed()) {
			// Somebody in hiding does not go for a stroll.
			@Override
			public boolean canStart() { return !isSneaking() && !windowPeek.busy() && !campRole.resident() && !campRole.wayfaring() && super.canStart(); }

			@Override
			public boolean shouldContinue() { return !isSneaking() && !windowPeek.busy() && !campRole.resident() && !campRole.wayfaring() && super.shouldContinue(); }
		});
		this.goalSelector.add(10, new LookAtEntityGoal(this, PlayerEntity.class, 8.0F) {
			@Override
			public boolean canStart() { return !busyInCamp() && super.canStart(); }
		});
		this.goalSelector.add(10, new LookAroundGoal(this) {
			@Override
			public boolean canStart() { return !busyInCamp() && super.canStart(); }

			@Override
			public boolean shouldContinue() { return !busyInCamp() && super.shouldContinue(); }
		});

		this.targetSelector.add(playerPriority, new CrossedPlayerTargetGoal(this, getPlayerTargetChance()));
		// A stray arrow from one of their own is no reason to kill him. It only hurts.
		this.targetSelector.add(playerPriority + 1, new RevengeGoal(this, Crossed.class));
		this.targetSelector.add(villagerPriority, new RememberingTargetGoal<>(
				this,
				VillagerEntity.class,
				10,
				this::canTargetInvestigationPriority,
				PRIORITY_CIVILIAN_UNSEEN_TICKS));
		this.targetSelector.add(villagerPriority + 1, new RememberingTargetGoal<>(
				this,
				WanderingTraderEntity.class,
				10,
				this::canTargetInvestigationPriority,
				PRIORITY_CIVILIAN_UNSEEN_TICKS));
		this.targetSelector.add(villagerPriority + 1, new ActiveTargetGoal<>(this, GolemEntity.class, 10, true, false, this::canTargetGolem));
		this.targetSelector.add(PressureSettings.getAnimalTargetPriority(), new ActiveTargetGoal<>(this, PassiveEntity.class, getPassiveTargetChance(), true, false, this::canTargetPassive));
	}

	public CrossedTraversalGoal getTraversalGoal() { return this.traversalGoal; }

	@Override
	public boolean damage(DamageSource source, float amount) {
		float healthBefore = this.getHealth();
		boolean applied = super.damage(source, amount);
		if (applied && this.getWorld() instanceof ServerWorld world) {
			if (this.isAlive() && source.isOf(DamageTypes.CAMPFIRE)
					&& this.getMoveControl() instanceof CrossedGroundMoveControl control) {
				control.noticeCampfireContact();
			}
			// Opt-in QA only: an overlapping bounding box alone does not establish what hurt an actor.
			if (this.getCommandTags().contains("crossed_damage_probe")) {
				CrossedNomad.LOGGER.info("[CrossedDamage] tick={} uuid={} source={} campfire={} hpBefore={} hpAfter={} pos={}",
						world.getTime(), this.getUuid(),
						source.getTypeRegistryEntry().getKey().map(key -> key.getValue().toString()).orElse(source.getName()),
						source.isOf(DamageTypes.CAMPFIRE), healthBefore, this.getHealth(), this.getPos());
			}
		}
		return applied;
	}

		@Override
		public void tick() {
		validateCoordinateObjectiveDimension();
		if (!this.getWorld().isClient()
				&& this.activeRaidId != null
				&& !CrossedRaidManager.isRaidAssignmentActive(
						this.activeRaidId,
						this.getUuid(),
						this.getWorld().getRegistryKey())) {
			finishRaidAssignment();
		}
		super.tick();
		// GoalSelector/terrain work may have changed LOS geometry during super.tick().
		// Never carry that admission into the post-super tracking phase; those calls
		// share one new exact observation for the remainder of this world tick.
		invalidateAssignedPlayerObservation();

		if (!this.getWorld().isClient()) {
			tickBuildBlockRecovery();
			tickAssignedHuntingPlayer();
			tickPlayerTargetMemory();
			tickPriorityTargeting();
			tickPrey();
			tickCrossingWater();
			BoatCrossings.consider(this);
				tickThreatAudio();
			tickTerrainDebugLogging();
		}
	}

	/**
	 * On their way somewhere they swim across like anybody who wants to get to the other side. By themselves the game's mobs
	 * manage less than half a block a second and look as if they meant to stay in there. A chase has its own way of swimming.
	 */
	private void tickCrossingWater() {
		boolean crossing = (this.roamDestination != null || this.boatCrossing != null && !this.boatCrossing.isChase()) && this.isTouchingWater() && getTarget() == null && !isSwimPursuing();
		if (crossing == this.crossingWater) { return; }
		this.crossingWater = crossing;
		EntityAttributeInstance efficiency = this.getAttributeInstance(EntityAttributes.GENERIC_WATER_MOVEMENT_EFFICIENCY);
		if (efficiency == null) { return; }
		efficiency.removeModifier(CROSSING_WATER);
		if (crossing) { efficiency.addTemporaryModifier(new net.minecraft.entity.attribute.EntityAttributeModifier(CROSSING_WATER, 0.7D, net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE)); }
	}

	/** Rare spatial cues accompany real, locally witnessed pursuit and last-known searches. */
	private void tickThreatAudio() {
		if (!(this.getWorld() instanceof ServerWorld world)
				|| Math.floorMod(this.age + this.getId(), THREAT_AUDIO_CHECK_TICKS) != 0) {
			return;
		}
		LivingEntity target = this.getTarget();
		boolean chasing = target instanceof PlayerEntity player
				&& isValidLiveTarget(player)
				&& this.squaredDistanceTo(player) <= THREAT_AUDIO_RADIUS_SQUARED
				// Assigned hunts have a strict one-observation-per-position/tick contract.
				// Calling visibilityCache directly here adds a second LOS admission on
				// sound ticks and can race the existing target/search transition.
				&& (requiresFreshAssignedPlayerObservation(player)
						? canObserveAssignedPlayer(player)
						: this.getVisibilityCache().canSee(player));
		PlayerEntity listener;
		if (chasing) {
			listener = (PlayerEntity) target;
		} else if (target == null && hasActiveLastKnownTargetSearch()) {
			// The Crossed is already searching the last witnessed position. A nearby
			// player may overhear its muttering, but cannot be discovered by this cue.
			listener = world.getClosestPlayer(this, Math.sqrt(THREAT_AUDIO_RADIUS_SQUARED));
			if (!isValidLiveTarget(listener)) { return; }
		} else {
			return;
		}
		long now = world.getServer().getOverworld().getTime();
		if (!THREAT_AUDIO_GATE.admit(listener, now)) { return; }
		this.playSound(chasing ? SoundEvents.ENTITY_VINDICATOR_AMBIENT : SoundEvents.ENTITY_PILLAGER_AMBIENT,
				chasing ? 0.85F : 0.55F,
				0.78F + this.getRandom().nextFloat() * 0.24F);
	}

		private void tickTerrainDebugLogging() {
			if (!PressureSettings.isDebugLoggingEnabled()
					|| !this.getCommandTags().contains(TERRAIN_DEBUG_COMMAND_TAG)) {
				this.lastTerrainDebugStateKey = null;
				return;
			}

			String stateKey = this.traversalGoal == null
					? "traversal unavailable"
					: this.traversalGoal.getDebugStateKey();
			if (stateKey.equals(this.lastTerrainDebugStateKey)) {
				return;
			}
			this.lastTerrainDebugStateKey = stateKey;

			BlockPos objective = getActiveBreachGoalPos();
			CrossedNomad.LOGGER.info(
					"[TerrainAccessDebug] mob={} id={} uuid={} tags={} tick={} pos={} objective={} velocity={} :: {}",
					this.getType().getUntranslatedName(),
					this.getId(),
					this.getUuid(),
					this.getCommandTags().stream().sorted().toList(),
					this.getWorld().getTime(),
					this.getBlockPos().toShortString(),
					objective == null ? "none" : objective.toShortString(),
				this.getVelocity(),
				getTerrainDebugSummary());
	}

	@Override
	public boolean isBaby() {
		return false;
	}

		@Override
		public void setBaby(boolean baby) {
			// Crossed are always adults. This is an explicit Crossed rule, not zombie state.
		}

		@Override
		public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData) {
			EntityData initializedData = super.initialize(world, difficulty, spawnReason, entityData);
			Random random = world.getRandom();
				// Scattered never upgrade past their wooden sword by picking up dropped gear.
				this.setCanPickUpLoot(getArchetype() != CrossedArchetype.SCATTERED
						&& random.nextFloat() < 0.55F * difficulty.getClampedLocalDifficulty());
			this.setBaby(false);
			this.initEquipment(random, difficulty);
			this.updateEnchantments(world, random, difficulty);
			refreshBuildBlockBudget();
			packBoat();
				return CrossedTierGroups.onNaturalSpawn(this, spawnReason, entityData == null ? initializedData : entityData);
		}

	protected double getMeleeSpeed() {
		return 1.05D;
	}

	/** V2 resolves this live so post-construction crew-role assignment can change pursuit speed. */
	public double getTraversalPursuitSpeed() {
		return getMeleeSpeed();
	}

	/**
	 * Live player-pursuit speed policy. The faster tier is deliberately narrow: it only applies
	 * while a player is actually sprinting across broad, supported ground. Chokepoints, unsafe
	 * edges and active terrain work keep the archetype's ordinary pursuit speed.
	 */
	public double getTraversalPursuitSpeed(LivingEntity target) {
		double ordinary = getTraversalPursuitSpeed();
		if (!(target instanceof PlayerEntity player)
				|| !player.isSprinting()
				|| !canUseOpenGroundSprintPace(target)) {
			return ordinary;
		}
		return Math.max(ordinary, getOpenGroundSprintPursuitSpeed());
	}

	/** Archetypes opt in explicitly; Pack/Scattered inherit their ordinary pursuit speed. */
	protected double getOpenGroundSprintPursuitSpeed() {
		return getTraversalPursuitSpeed();
	}

	/**
	 * Pace for a straight run whose whole ground has been swept. The sweep replaces the level-ground
	 * edge check, so the existing sprint tier also holds on slopes and survivable steps.
	 */
	public double getCertifiedCorridorPursuitSpeed(PlayerEntity player) {
		double ordinary = getTraversalPursuitSpeed();
		return player.isSprinting() ? Math.max(ordinary, getOpenGroundSprintPursuitSpeed()) : ordinary;
	}

	private boolean canUseOpenGroundSprintPace(LivingEntity target) {
		if (target == null || target.getWorld() != this.getWorld() || !(this.getWorld() instanceof ServerWorld world)
				|| isTerrainModificationRouteActive()
				|| isInConstrictedPassageToward(target)
				|| isNearUnsafeTerrainEdge()) {
			return false;
		}

		// A wide, continuously supported canopy is safe ground for running: rejecting
		// leaves/logs solely by material slows the chase even with room on all sides.
		// The loaded-neighbor support checks above still deny the boost on an edge,
		// narrow crown or incomplete bridge, where sprinting could cause a fall.
		return true;
	}

	/** Physical support/width gate reused by the Phase 3A fast-ground controller. */
	public boolean isPhase3ASafeFastGround(PlayerEntity player) {
		return this.getArchetype() == CrossedArchetype.NAMED_CREW
				&& player != null && this.getTarget() == player && this.isOnGround()
				&& !this.isInFluid() && !this.hasVehicle()
				&& canUseOpenGroundSprintPace(player);
	}

	protected double getWanderSpeed() {
		return 0.85D;
	}

	public double getHuntingPartyInvestigateSpeed() {
		return 1.02D;
	}

	protected int getPlayerTargetChance() {
		return 10;
	}

	protected int getPassiveTargetChance() {
		return 10;
	}

	/**
	 * The hardest tier this Crossed may remove. Keep the base conservative so a
	 * new archetype does not silently inherit stone-breaking; stronger archetypes
	 * opt in explicitly.
	 */
	public BreakTier getMaxBreakTier() {
		return BreakTier.WEAK;
	}

	public int getBlockBreakTicks(BreakTier tier) {
		return switch (tier) {
			case WEAK -> 90;
			case STRONG -> 320;
			default -> 180;
		};
	}

	public int getBlockBreakWarmupTicks() {
		return 70;
	}

	public int getUrgentBlockBreakWarmupTicks() {
		return Math.min(25, getBlockBreakWarmupTicks());
	}

	public float getBlockBreakAttemptChance() {
		return 1.0F;
	}

	public CrossedArchetype getArchetype() {
		return CrossedArchetype.SCATTERED;
	}

	public CrossedIntelligenceCapabilities getIntelligenceCapabilities() {
		return CrossedIntelligenceCapabilities.forMob(this);
	}

	public int getMaximumPlannedDrop() {
		return getIntelligenceCapabilities().maxSafeDrop(
				PressureSettings.getTerrainMaxSafeDrop(),
				PressureSettings.getTerrainVerticalPlanRange());
	}

	/** Vanilla's land node maker consults this before admitting a fall edge. */
	@Override
	public int getSafeFallDistance() {
		return getIntelligenceCapabilities().canTakeRecklessFalls()
				? getMaximumPlannedDrop()
				: Math.min(super.getSafeFallDistance(), getMaximumPlannedDrop());
	}

	public boolean canOpenCrossedDoors() {
		return this.isHuntLeader() || this.getArchetype() != CrossedArchetype.SCATTERED;
	}

	public int getBreachScanSideRange() {
		return 1;
	}

	public int getBreachScanForwardRange() {
		return 2;
	}

	public int getBreachScanHeight() {
		return 3;
	}

	public int getBreachCoordinationRange() {
		return 4;
	}

	public float getBreachCoordinationChance() {
		return 0.25F;
	}

	public int getEffectiveBlockBreakTicks(BreakTier tier) {
		int ticks = PressureSettings.applyBreakMultiplier(tier, getBlockBreakTicks(tier));

		return switch (getCohesionState()) {
			case STRAINED -> Math.round(ticks * 1.12F);
			case CHAOTIC -> Math.round(ticks * 1.35F);
			case BROKEN -> Math.round(ticks * 1.60F);
			default -> ticks;
		};
	}

	public int getEffectiveBlockBreakWarmupTicks(boolean urgent) {
		int ticks = urgent ? getUrgentBlockBreakWarmupTicks() : getBlockBreakWarmupTicks();

		return switch (getCohesionState()) {
			case STRAINED -> Math.round(ticks * 1.20F);
			case CHAOTIC -> Math.round(ticks * 1.70F);
			case BROKEN -> Math.round(ticks * 2.20F);
			default -> ticks;
		};
	}

	public float getEffectiveBlockBreakAttemptChance() {
		float chance = getBlockBreakAttemptChance();

		return switch (getCohesionState()) {
			case STRAINED -> chance * 0.85F;
			case CHAOTIC -> chance * 0.45F;
			case BROKEN -> chance * 0.25F;
			default -> chance;
		};
	}

	public int getEffectiveBreachCoordinationRange() {
		int range = Math.min(getBreachCoordinationRange(), PressureSettings.getMaxBreachScanRadius() * 3);

		return switch (getCohesionState()) {
			case STRAINED -> Math.max(1, range - 2);
			case CHAOTIC -> Math.max(1, range / 2);
			case BROKEN -> 1;
			default -> range;
		};
	}

	public float getEffectiveBreachCoordinationChance() {
		float chance = PressureSettings.isGroupBreachAssistEnabled() ? getBreachCoordinationChance() : 0.0F;

		return switch (getCohesionState()) {
			case STRAINED -> chance * 0.70F;
			case CHAOTIC -> chance * 0.25F;
			case BROKEN -> 0.0F;
			default -> chance;
		};
	}

	public double getEffectiveHuntingPartyInvestigateSpeed() {
		double speed = getHuntingPartyInvestigateSpeed();

		return switch (getCohesionState()) {
			case STRAINED -> speed * 0.92D;
			case CHAOTIC -> speed * 0.78D;
			case BROKEN -> speed * 0.70D;
			default -> speed;
		};
	}

	public int getEffectiveLastKnownSearchRadius() {
		int radius = getLastKnownSearchRadius();

		return switch (getCohesionState()) {
			case STRAINED -> Math.max(4, radius - 3);
			case CHAOTIC -> Math.max(4, radius / 2);
			case BROKEN -> 4;
			default -> radius;
		};
	}

	public int getEffectiveMaxLastKnownSearchPathFailures() {
		int failures = getMaxLastKnownSearchPathFailures();

		return switch (getCohesionState()) {
			case STRAINED -> Math.max(2, failures - 1);
			case CHAOTIC -> Math.max(1, failures / 2);
			case BROKEN -> 1;
			default -> failures;
		};
	}

	public float getVillagerConversionChance() {
		return (float) (this.isHuntLeader()
				? PressureSettings.getVillagerConversionChanceHuntLeader()
				: PressureSettings.getVillagerConversionChanceScattered());
	}

	public boolean canBuildToReach() {
		return true;
	}

	public boolean canPillarToReach() {
		return getIntelligenceCapabilities().canPillar();
	}

	public boolean canBridgeGaps() {
		return true;
	}

	public int getMaxBridgeBlocks() {
		return getMaxBuildBlocks();
	}

	public int getMaxBuildBlocks() {
		// The shared placement budget caps a burst of terrain work. Spent blocks
		// recover slowly through the configured traversal recovery interval so an
		// entity is not permanently disabled after its first obstacle.
		return switch (getArchetype()) {
			case SCATTERED -> PressureSettings.getScatteredBuildBudget();
			case PACK -> PressureSettings.getPackBuildBudget();
			case HUNTER -> PressureSettings.getHunterBuildBudget();
			case NAMED_CREW -> PressureSettings.getNamedCrewBuildBudget();
		};
	}

	public int getBuildBlockTicks() {
		return 5;
	}

	public int getBuildBlocksAvailable() {
		return this.buildBlocksAvailable;
	}

	public String getTerrainDebugSummary() {
		return this.traversalGoal == null ? "traversal unavailable" : this.traversalGoal.getDebugSummary();
	}

	public boolean isTerrainAccessActiveFor(LivingEntity target) {
		return isTerrainAccessActive() && this.traversalGoal.getObjective() != null
				&& this.traversalGoal.getObjective().target() == target;
	}

	public boolean isTerrainAccessActive() {
		return this.traversalGoal != null && this.traversalGoal.hasTerrainAccessPrivilege();
	}

	public boolean isTerrainModificationActive() {
		return this.traversalGoal != null
				&& (this.traversalGoal.isConstructionActive()
						|| this.traversalGoal.isBreachActive()
						|| this.traversalGoal.isOpeningActive());
	}

	public boolean isCrowdPassageYielding() {
		return this.traversalGoal != null && this.traversalGoal.isCrowdPassageYielding();
	}

	private boolean isTerrainModificationRouteActive() {
		return isTerrainAccessActive();
	}

	/**
	 * Vanilla scales off-ground input by a mob's small forward input, so every ledge or hop bleeds a
	 * running mob to a crawl. A steered chase holds its running pace instead, as a player's input does.
	 */
	@Override
	protected float getOffGroundSpeed() {
		return this.getMoveControl() instanceof CrossedGroundMoveControl control && control.getSteeredAirSpeed() > 0.0F
				? control.getSteeredAirSpeed() : super.getOffGroundSpeed();
	}

	public ItemStack getCarriedBoat() { return this.carriedBoat; }

	public void setCarriedBoat(ItemStack boat, boolean taken) {
		this.carriedBoat = boat;
		this.boatTaken = taken;
	}

	/** Folds up an empty boat and puts it away. The one in the world is gone then. */
	public boolean takeBoat(BoatEntity boat) {
		if (!this.carriedBoat.isEmpty() || boat.isRemoved() || boat instanceof ChestBoatEntity) { return false; }
		ItemStack stack = new ItemStack(boat.asItem());
		stack.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, boat.getCustomName());
		boat.discard();
		swingHand(Hand.MAIN_HAND);
		setCarriedBoat(stack, true);
		return true;
	}

	/** The better organised they are, the more of them have thought of one. */
	private void packBoat() {
		float chance = switch (getArchetype()) {
			case SCATTERED -> 0.25F;
			case PACK -> 0.5F;
			case HUNTER -> 0.6F;
			case NAMED_CREW -> 0.75F;
		};
		setCarriedBoat(getRandom().nextFloat() < chance ? new ItemStack(Items.OAK_BOAT) : ItemStack.EMPTY, false);
	}

	@Override
	protected void dropInventory() {
		super.dropInventory();
		// Their own is worth no more than the rest of their gear. A stolen one can always be got back.
		if (!this.carriedBoat.isEmpty() && (this.boatTaken || getRandom().nextFloat() < 0.085F)) { dropStack(this.carriedBoat); }
		setCarriedBoat(ItemStack.EMPTY, false);
	}

	public BoatCrossing getBoatCrossing() { return this.boatCrossing; }
	public void setBoatCrossing(BoatCrossing crossing) { this.boatCrossing = crossing; }
	public int getNextBoatLook() { return this.nextBoatLook; }
	public void lookForBoatsAgainIn(int ticks) { this.nextBoatLook = this.age + ticks; }

	/** A boat in the water gives way. They would stand on it, with no way down that their legs know of. */
	@Override
	public boolean collidesWith(Entity other) { return !(other instanceof BoatEntity && other.isTouchingWater()) && super.collidesWith(other); }

	/** The game puts any mob that touches an empty boat into it, and there it stays. They get into the one they mean to take. */
	@Override
	public boolean startRiding(Entity vehicle, boolean force) {
		if (!force && vehicle instanceof BoatEntity boat && (this.boatCrossing == null || !this.boatCrossing.expects(this, boat))) { return false; }
		return super.startRiding(vehicle, force);
	}

	/** Whoever pulls the oars sits square to them; only the head looks about. */
	@Override
	public void tickRiding() {
		super.tickRiding();
		if (this.getVehicle() instanceof BoatEntity boat && boat.getFirstPassenger() == this && (boat.isPaddleMoving(0) || boat.isPaddleMoving(1))) {
			this.bodyYaw = MathHelper.stepUnwrappedAngleTowards(this.prevBodyYaw, boat.getYaw(), 20.0F);
		}
	}

	/** Hunter tier and above chase through water; the lower tiers keep vanilla's paddling. */
	public boolean isStrongSwimmer() {
		return this.getArchetype() == CrossedArchetype.HUNTER || this.getArchetype() == CrossedArchetype.NAMED_CREW;
	}

	public boolean isSwimPursuing() { return this.traversalGoal != null && this.traversalGoal.isSwimPursuing(); }

	/** Route costs that match how fast this body swims; used only while chasing a player. */
	public void setSwimsFreely(boolean chasing) {
		boolean free = chasing && isStrongSwimmer();
		if (free == this.swimsFreely) { return; }
		this.swimsFreely = free;
		this.setPathfindingPenalty(PathNodeType.WATER, free ? 0.4F : WATER_PENALTY);
		this.setPathfindingPenalty(PathNodeType.WATER_BORDER, free ? 0.4F : WATER_BORDER_PENALTY);
	}

	/** Like Drowned, a swimming chase replaces buoyancy and drag with free motion; collision stays vanilla's. */
	@Override
	public void travel(Vec3d movementInput) {
		Vec3d wanted = this.isLogicalSideForUpdatingMovement() && !this.getWorld().isClient() && this.isTouchingWater()
				&& this.traversalGoal != null ? this.traversalGoal.getSwimVelocity() : null;
		if (wanted == null) {
			super.travel(movementInput);
			return;
		}
		Vec3d velocity = CrossedSwimMotion.accelerate(this.getVelocity(), wanted);
		this.setVelocity(velocity);
		this.move(MovementType.SELF, velocity);
		if (this.horizontalCollision && wanted.horizontalLengthSquared() > 0.0004D) {
			Vec3d ahead = wanted.multiply(1.0D, 0.0D, 1.0D).normalize().multiply(0.3D);
			if (this.getWorld().isBlockSpaceEmpty(this, this.getBoundingBox().offset(ahead.x, 1.05D, ahead.z))) {
				// The push vanilla gives any swimmer against a bank, but no higher than the bank is; gentler over a ledge below the surface.
				boolean bank = this.getFluidHeight(FluidTags.WATER) < BANK_DEPTH;
				Vec3d after = this.getVelocity();
				this.setVelocity(after.x, bank ? CrossedSwimMotion.leaveWater(riseOver(ahead)) : Math.max(after.y, 0.14D), after.z);
			}
		}
		float pitch = (float) -Math.toDegrees(Math.atan2(velocity.y, Math.max(0.05D, velocity.horizontalLength())));
		this.setPitch(MathHelper.clamp(pitch, this.getPitch() - 8.0F, this.getPitch() + 8.0F));
	}

	/** How far the ground just ahead stands above the feet. */
	private double riseOver(Vec3d ahead) {
		double top = Double.NEGATIVE_INFINITY;
		for (VoxelShape shape : this.getWorld().getBlockCollisions(this, this.getBoundingBox().offset(ahead.x, 0.0D, ahead.z))) {
			if (!shape.isEmpty()) { top = Math.max(top, shape.getMax(Direction.Axis.Y)); }
		}
		return top == Double.NEGATIVE_INFINITY ? 1.0D : top - this.getY();
	}

	@Override
	public void updateSwimming() {
		if (!isStrongSwimmer()) {
			super.updateSwimming();
		} else if (!this.getWorld().isClient()) {
			// Level out once there is depth to swim in; ankle-deep water is waded through upright.
			this.setSwimming(isSwimPursuing() && this.isTouchingWater()
					&& this.getFluidHeight(FluidTags.WATER) > (this.isSwimming() ? 0.95D : 1.05D));
		}
	}

	@Override
	public boolean isInSwimmingPose() {
		return isStrongSwimmer() ? this.isSwimming() : super.isInSwimmingPose();
	}

	@Override
	public boolean isPushedByFluids() { return !(isStrongSwimmer() && this.isSwimming()) && super.isPushedByFluids(); }

	/** Last physical fence for a grounded Named chasing a player beyond unsupported
	 * terrain. Vanilla travel can contain sideways impulses from several crewmates
	 * even after MoveControl has stopped its own outward command. A certified jump,
	 * climb or exact terrain edit remains owned by its normal executor. */
	@Override
	public void move(MovementType movementType, Vec3d movement) {
		if (movementType == MovementType.SELF && !this.campRole.climbing()
				&& this.getMoveControl() instanceof CrossedGroundMoveControl footwork) {
			movement = footwork.avoidCampfireStep(movement);
		}
		// Somebody on their way onto or off a ladder has looked at every rung of it, and whoever steps out of a corner or
		// out of the fire at every step to where they are going.
		if (movementType == MovementType.SELF && !this.campRole.climbing() && !this.campRole.steppingOut()
				&& this.getMoveControl() instanceof CrossedGroundMoveControl control
				&& control.mustBrakeUncertifiedPhysicalStep(movement)) {
			Vec3d velocity = this.getVelocity();
			this.setVelocity(0.0D, velocity.y, 0.0D);
			super.move(movementType, new Vec3d(0.0D, movement.y, 0.0D));
			return;
		}
		super.move(movementType, movement);
	}

	/** Whoever sits or lies there stays where they are. Those who come past give way. */
	@Override
	public boolean isPushable() { return !(busyInCamp() && getCampPosture() != CampPosture.STAND) && super.isPushable(); }

	@Override
	public void pushAwayFrom(Entity entity) {
		if (entity instanceof Crossed other) {
			// Protect the elected executor while it walks an unfinished route as well
			// as during the exact edit. Otherwise followers that are already near a
			// partial bridge can pin the owner before its next placement. This excludes
			// MOVE-only and completed plans, so ordinary separation still drains the
			// finished choke.
			boolean thisTerrainActive = this.isTerrainModificationRouteActive();
			boolean otherTerrainActive = other.isTerrainModificationRouteActive();
			boolean organizedTerrainWork = CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
					this.activeRaidId,
					this.huntingPartyId,
					this.crewId,
					thisTerrainActive,
					other.activeRaidId,
					other.huntingPartyId,
					other.crewId,
					otherTerrainActive);
			LivingEntity thisTarget = this.getTarget();
			LivingEntity otherTarget = other.getTarget();
			if (thisTarget != null && thisTarget == otherTarget) {
				// A finished partial can vanish from vanilla navigation while dense
				// neighbors keep adding velocity toward its unsupported last edge.
				// Reject only the outward impulse on a latched, cautious waiter.
				// Once a support or complete path exists, the latch retires and vanilla
				// separation still drains the completed one-wide bridge normally.
				double separationX = other.getX() - this.getX();
				double separationZ = other.getZ() - this.getZ();
				if (this.traversalGoal != null && this.traversalGoal.wouldPushThroughUnsafeTerminalEdge(
						thisTarget, -separationX, -separationZ)
						|| other.traversalGoal != null && other.traversalGoal.wouldPushThroughUnsafeTerminalEdge(
								thisTarget, separationX, separationZ)) {
					return;
				}
			}
			java.util.UUID thisObjectiveId = thisTarget == null ? null : thisTarget.getUuid();
			java.util.UUID otherObjectiveId = otherTarget == null ? null : otherTarget.getUuid();
			boolean thisYielding = this.isCrowdPassageYielding();
			boolean otherYielding = other.isCrowdPassageYielding();
			boolean possibleCrowdSuppression = CrossedTerrainCoordinator.couldSuppressCrowdPassagePush(
					thisObjectiveId, thisYielding, otherObjectiveId, otherYielding);
			// Limit this fast path to the Named-vs-Named workload that was profiled.
			// Hunters, Pack and Scattered retain their existing bridge/crowd query
			// sequencing, including the strict paced-construction regressions.
			boolean optimizedPair = this.getArchetype() == CrossedArchetype.NAMED_CREW
					&& other.getArchetype() == CrossedArchetype.NAMED_CREW;
				// The physically certified jump arc can be defeated by another pursuer's
				// vanilla lateral push midair, even though the terrain and takeoff remain
				// safe. Protect only the brief airborne commitment, not run-ups, safe
				// grounded lanes or collisions with the player. Both actors resume
				// ordinary separation immediately after touchdown.
				if (CrossedPursuitSafetyPolicy.shouldSuppressNamedAirborneParkourPush(optimizedPair,
						this.traversalGoal != null && this.traversalGoal.isCommittedParkourAirborne(),
						other.traversalGoal != null && other.traversalGoal.isCommittedParkourAirborne())) {
					return;
				}
				// A completed jump onto a safe canopy can still end in a fatal side
				// shove near the exposed perimeter. Vanilla separation would push
				// *both* actors, so reject this pair impulse only if a grounded
				// Named's projected outward cell has no safe support. Central
				// ground and inward pushes keep normal crowd separation. The
				// cheap fractional-cell filter avoids world scans for interior
				// pairs, unlike the old near-edge check on every collision.
				if (optimizedPair && (wouldNamedCrowdPushOffSupport(other)
						|| other.wouldNamedCrowdPushOffSupport(this))) {
					return;
				}
			// A packed set of independently spawned pursuers can collide in hundreds of
			// pairs per tick. When neither actor has an unfinished terrain action and
			// nobody is yielding in a shared objective, none of the downstream terrain
			// suppression rules can apply. Keep the unsafe-terminal-edge brake above,
			// but let ordinary collision separation proceed without block/chunk scans.
			if (optimizedPair && !thisTerrainActive && !otherTerrainActive && !possibleCrowdSuppression) {
				super.pushAwayFrom(entity);
				return;
			}
			boolean sharedObjectiveTerrainWork = CrossedTerrainCoordinator.shouldSuppressSharedObjectiveTerrainPush(
					thisObjectiveId, thisTerrainActive, otherObjectiveId, otherTerrainActive);
			if (optimizedPair && (organizedTerrainWork || sharedObjectiveTerrainWork)) {
				return;
			}
			boolean thisUnsafeEdge = this.isNearUnsafeTerrainEdge();
			boolean otherUnsafeEdge = other.isNearUnsafeTerrainEdge();
			boolean crowdPassageYield = (!optimizedPair || possibleCrowdSuppression)
					&& CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
					thisObjectiveId,
					thisTarget != null && this.isInConstrictedPassageToward(thisTarget),
					thisYielding,
					thisUnsafeEdge,
					otherObjectiveId,
					otherTarget != null && other.isInConstrictedPassageToward(otherTarget),
					otherYielding,
					otherUnsafeEdge);
			boolean unsafeEdgeDuringTerrainWork = (thisTerrainActive || otherTerrainActive)
					&& (thisUnsafeEdge || otherUnsafeEdge);
			if (organizedTerrainWork || crowdPassageYield
					|| sharedObjectiveTerrainWork || unsafeEdgeDuringTerrainWork) {
				// Organized members avoid construction fights only while their elected route
				// still has an unfinished mutation. Once it becomes pure traversal, vanilla separation
				// resumes so a large group can drain through the completed choke. A narrow
				// but fully supported passage must also retain vanilla separation; suppressing
				// it there stacks the whole group into one immovable collision cell. Edge
				// suppression is therefore scoped to unfinished world work; completed-route
				// traversal uses the deterministic passage queue plus ordinary separation.
				return;
			}
		}

		super.pushAwayFrom(entity);
	}

	private boolean wouldNamedCrowdPushOffSupport(Crossed other) {
		if (!this.isOnGround() || this.isInFluid()
				|| !(this.getWorld() instanceof ServerWorld world)) {
			return false;
		}
		double dx = this.getX() - other.getX();
		double dz = this.getZ() - other.getZ();
		double squared = dx * dx + dz * dz;
		if (squared < 1.0E-6D) {
			return false;
		}
		double probe = 0.52D / Math.sqrt(squared);
		BlockPos current = this.getBlockPos();
		BlockPos projected = BlockPos.ofFloored(
				this.getX() + dx * probe, this.getY(), this.getZ() + dz * probe);
		if (projected.getX() == current.getX() && projected.getZ() == current.getZ()) {
			// A grounded body can still touch a neighboring block after its
			// center is over air. A same-cell shove only needs a fresh check if
			// the projection vacates a column the body currently straddles.
			Box body = this.getBoundingBox();
			double sx = dx * probe;
			double sz = dz * probe;
			int x = current.getX();
			int z = current.getZ();
			if (!(body.minX < x && body.minX + sx >= x
					|| body.maxX > x + 1 && body.maxX + sx <= x + 1
					|| body.minZ < z && body.minZ + sz >= z
					|| body.maxZ > z + 1 && body.maxZ + sz <= z + 1)) {
				return false;
			}
			// The stepping block can be stale after a live edit. Probe the actual
			// feet plane (including half slabs), not the integer cell below it.
			BlockPos under = BlockPos.ofFloored(this.getX(), body.minY - 1.0E-6D, this.getZ());
			if (!world.isChunkLoaded(new ChunkPos(under).toLong())) {
				return true;
			}
			BlockState center = world.getBlockState(under);
			if (CrossedTerrainGeometry.isHazardous(center)) {
				return true;
			}
			if (Math.abs(body.minY - (under.getY() + 1.0D)) < 1.0E-6D && center.isFullCube(world, under)) {
				return false;
			}
			// A far bank can touch the projected box across a gap even though
			// the first real impulse would drop this body. Require a live contact
			// shared by both footprints, not just contact at the far endpoint.
			double minX = body.minX + Math.max(0.0D, sx);
			double maxX = body.maxX + Math.min(0.0D, sx);
			double minZ = body.minZ + Math.max(0.0D, sz);
			double maxZ = body.maxZ + Math.min(0.0D, sz);
			if (minX >= maxX || minZ >= maxZ) {
				return true;
			}
			Box contact = new Box(minX, body.minY - 1.0E-6D, minZ, maxX, body.minY, maxZ);
			// Include the block-collision iterator's one-cell padding. A Named
			// footprint centered in this cell reaches at most one cell either side.
			for (int cx = (x - 2) >> 4; cx <= (x + 2) >> 4; cx++) {
				for (int cz = (z - 2) >> 4; cz <= (z + 2) >> 4; cz++) {
					if (!world.isChunkLoaded(ChunkPos.toLong(cx, cz))) {
						return true;
					}
				}
			}
			return !world.getBlockCollisions(this, contact).iterator().hasNext();
		}
		BlockPos projectedFloor = projected.down();
		if (!world.isChunkLoaded(new ChunkPos(projectedFloor).toLong())) {
			return true;
		}
		BlockState floor = world.getBlockState(projectedFloor);
		return CrossedTerrainGeometry.isHazardous(floor)
				|| !CrossedTerrainGeometry.hasUsableSupport(world, projectedFloor, this.getWidth());
	}


	/**
	 * Returns whether the current one-block lane is physically pinched on both
	 * sides perpendicular to the target direction. This keeps doorway right-of-way
	 * handling out of open ground and broad-wall collisions, where vanilla lateral
	 * separation is useful.
	 */
	public boolean isInConstrictedPassageToward(LivingEntity target) {
		if (target == null || target.getWorld() != this.getWorld() || !(this.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		double targetDx = target.getX() - this.getX();
		double targetDz = target.getZ() - this.getZ();
		if (targetDx * targetDx + targetDz * targetDz < 0.01D) {
			return false;
		}

		BlockPos feet = this.getBlockPos();
		boolean xDominant = Math.abs(targetDx) >= Math.abs(targetDz);
		Direction firstSide = xDominant ? Direction.NORTH : Direction.WEST;
		Direction forward = xDominant
				? (targetDx >= 0.0D ? Direction.EAST : Direction.WEST)
				: (targetDz >= 0.0D ? Direction.SOUTH : Direction.NORTH);
		return isConstrictedPassageCell(world, feet, firstSide)
				|| isConstrictedPassageCell(world, feet.offset(forward), firstSide);
	}

	private static boolean isConstrictedPassageCell(
			ServerWorld world,
			BlockPos feet,
			Direction firstSide) {
		return isBlockingPassageSide(world, feet.offset(firstSide))
				&& isBlockingPassageSide(world, feet.offset(firstSide.getOpposite()));
	}

	private static boolean isBlockingPassageSide(ServerWorld world, BlockPos sideFeet) {
		if (!world.isChunkLoaded(new ChunkPos(sideFeet).toLong())) {
			return false;
		}

		// A one-wide bridge is just as constricted as a walled corridor. Treat a
		// side as a passage boundary when it cannot safely hold a Crossed body:
		// solid walls, missing support, hazards, and fluids all qualify. This lets
		// deterministic right-of-way drain a completed bridge without steering a
		// yielding mob sideways into the void.
		return !CrossedNavigationHelper.isValidGroundPos(world, sideFeet);
	}

	private boolean isNearUnsafeTerrainEdge() {
		if (!(this.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		BlockPos feet = this.getBlockPos();
		for (Direction direction : Direction.Type.HORIZONTAL) {
			BlockPos floor = feet.offset(direction).down();
			if (!world.isChunkLoaded(new ChunkPos(floor).toLong())) {
				return true;
			}

			BlockState state = world.getBlockState(floor);
			if (CrossedTerrainGeometry.isHazardous(state)
					|| !CrossedTerrainGeometry.hasUsableSupport(world, floor, this.getWidth())) {
				return true;
			}
		}

		return false;
	}

	public long getNextBuildBlockRecoveryTick() {
		if (this.buildBlocksAvailable > 0 || this.buildBlocksAvailable >= getMaxBuildBlocks()) {
			return this.getWorld().getTime();
		}

		return this.nextBuildBlockRecoveryTick >= 0L
				? this.nextBuildBlockRecoveryTick
				: this.getWorld().getTime() + PressureSettings.getTerrainBuildBudgetRecoveryTicks();
	}

	public boolean consumeBuildBlock() {
		if (getMaxBuildBlocks() <= 0 || this.buildBlocksAvailable <= 0) {
			return false;
		}

		this.buildBlocksAvailable--;
		this.lastBuildBlockConsumeTick = this.getWorld().getTime();
		if (this.nextBuildBlockRecoveryTick < 0L) {
			this.nextBuildBlockRecoveryTick = this.getWorld().getTime()
					+ PressureSettings.getTerrainBuildBudgetRecoveryTicks();
		}
		return true;
	}

	/** Called only after the debited material has actually been placed. */
	public void commitConstructionMaterial() {
		this.nextBuildBlockRecoveryTick = BuildBlockRecoveryState.afterCommittedPlacement(
				this.buildBlocksAvailable, this.nextBuildBlockRecoveryTick,
				this.getWorld().getTime(), PressureSettings.getTerrainBuildBudgetRecoveryTicks());
	}

	/**
	 * A terrain executor owns the action even if a nearby crewmate supplies its
	 * cobblestone. No world action is authorized by this availability check.
	 */
	public boolean hasConstructionMaterial() {
		return getMaxBuildBlocks() > 0
				&& (getBuildBlocksAvailable() > 0 || findConstructionSupplyDonor() != null);
	}

	/**
	 * Debits exactly one physical crew budget at the final validated placement.
	 * The returned actor owns that debit and must receive any failed-place refund.
	 */
	public Crossed consumeConstructionMaterial() {
		if (getMaxBuildBlocks() <= 0) {
			return null;
		}
		if (consumeBuildBlock()) {
			return this;
		}
		Crossed donor = findConstructionSupplyDonor();
		return donor != null && donor.consumeBuildBlock() ? donor : null;
	}

	/** Only archetypes with explicit supply coordination may borrow materials. */
	protected Crossed findConstructionSupplyDonor() {
		return null;
	}

	public void refundBuildBlock() {
		int maximum = Math.max(0, getMaxBuildBlocks());
		if (maximum <= 0) {
			this.buildBlocksAvailable = 0;
			this.nextBuildBlockRecoveryTick = -1L;
			return;
		}

		this.buildBlocksAvailable = Math.min(maximum, this.buildBlocksAvailable + 1);
		if (this.buildBlocksAvailable >= maximum) {
			this.nextBuildBlockRecoveryTick = -1L;
		}
	}

	public void refreshBuildBlockBudget() {
		this.buildBlocksAvailable = Math.max(0, getMaxBuildBlocks());
		this.nextBuildBlockRecoveryTick = -1L;
	}

	public String getBuildBlockBudgetDebugSummary() {
		return "world=" + this.getWorld().getTime()
				+ " budget=" + this.buildBlocksAvailable + "/" + Math.max(0, getMaxBuildBlocks())
				+ " next=" + this.nextBuildBlockRecoveryTick
				+ " recovered=" + this.lastBuildBlockRecoveryTick
				+ " consumed=" + this.lastBuildBlockConsumeTick
				+ " stable=" + this.lastBuildBlockRecoveryStableGround;
	}

	public int getTerrainConsecutiveBreaks() {
		decayTerrainBreakChain();
		return this.terrainConsecutiveBreaks;
	}

	public boolean isTerrainBreakRecoveryActive() {
		decayTerrainBreakChain();
		return currentTerrainBreakChainState().recoveryActive(
				this.getWorld().getTime(),
				PressureSettings.getMaxConsecutiveBreachBlocks());
	}

	public long getTerrainBreakRecoveryUntil() {
		decayTerrainBreakChain();
		return this.terrainBreakRecoveryUntil;
	}

	public void recordTerrainBreak() {
		this.recoveryCreditOwner = null;
		for (TerrainObjectiveWatchdog watchdog : List.of(this.huntingObjectiveWatchdog,
				this.lastKnownObjectiveWatchdog, this.villageWarningObjectiveWatchdog)) {
			if (terrainWorkBelongsTo(watchdog)) {
				this.recoveryCreditOwner = watchdog;
				this.recoveryCreditDeadline = objectiveDeadline(watchdog);
				break;
			}
		}
		applyTerrainBreakChainState(TerrainBreakChainState.recordBreak(
				currentTerrainBreakChainState(),
				this.getWorld().getTime(),
				PressureSettings.getMaxConsecutiveBreachBlocks(),
				PressureSettings.getBreachRecoveryTicks(),
				TERRAIN_MAX_BREAK_ACTION_ALLOWANCE_TICKS));
	}

	private void decayTerrainBreakChain() {
		long now = this.getWorld().getTime();
		TerrainBreakChainState.State state = currentTerrainBreakChainState();
		if (this.isTerrainAccessActive()) {
			// A retained, bounded terrain plan may spend the complete configured
			// break allowance on its next block. Keep a partial burst intact while
			// that verified work remains active; once the plan ends the same finite
			// allowance becomes an idle expiry instead of an indefinite counter.
			state = TerrainBreakChainState.retainThroughActiveTerrainWork(
					state,
					now,
					PressureSettings.getMaxConsecutiveBreachBlocks(),
					TERRAIN_MAX_BREAK_ACTION_ALLOWANCE_TICKS);
		}
		applyTerrainBreakChainState(TerrainBreakChainState.update(
				state,
				now,
				PressureSettings.getMaxConsecutiveBreachBlocks(),
				PressureSettings.getBreachRecoveryTicks(),
				TERRAIN_MAX_BREAK_ACTION_ALLOWANCE_TICKS));
	}

	private TerrainBreakChainState.State currentTerrainBreakChainState() {
		return new TerrainBreakChainState.State(
				this.terrainConsecutiveBreaks,
				this.terrainBreakRecoveryUntil,
				this.terrainBreakChainExpiresAt);
	}

	private void applyTerrainBreakChainState(TerrainBreakChainState.State state) {
		this.terrainConsecutiveBreaks = state.consecutiveBreaks();
		this.terrainBreakRecoveryUntil = state.recoveryUntil();
		this.terrainBreakChainExpiresAt = state.chainExpiresAt();
	}

	private void tickBuildBlockRecovery() {
		int maximum = Math.max(0, getMaxBuildBlocks());
		long now = this.getWorld().getTime();
		int previousAvailable = this.buildBlocksAvailable;
		this.lastBuildBlockRecoveryStableGround = this.isOnGround() && !this.isTouchingWater();
		BuildBlockRecoveryState.State recovery = BuildBlockRecoveryState.update(
				new BuildBlockRecoveryState.State(
						this.buildBlocksAvailable,
						this.nextBuildBlockRecoveryTick),
				now,
				maximum,
				PressureSettings.getTerrainBuildBudgetRecoveryTicks(),
				this.lastBuildBlockRecoveryStableGround);
		this.buildBlocksAvailable = recovery.availableBlocks();
		this.nextBuildBlockRecoveryTick = recovery.nextRecoveryTick();
		if (this.buildBlocksAvailable > previousAvailable) {
			this.lastBuildBlockRecoveryTick = now;
		}
	}

	public void assignCrewRole(UUID crewId, UUID leaderUuid, CrewRole role) {
		if (!java.util.Objects.equals(crewId, this.crewId) || !java.util.Objects.equals(leaderUuid, this.crewLeaderUuid)) { this.traversalEvidenceRevision++; }
		this.crewId = crewId;
		this.crewLeaderUuid = leaderUuid;
		this.crewRole = role == null ? CrewRole.NORMAL : role;
		onCrewRoleAssigned(this.crewRole);

		if (canBuildToReach()) {
			refreshBuildBlockBudget();
		}
	}

	public void makeCrewLeader(UUID crewId) {
		if (!java.util.Objects.equals(crewId, this.crewId) || !this.getUuid().equals(this.crewLeaderUuid)) { this.traversalEvidenceRevision++; }
		this.crewId = crewId;
		this.crewLeaderUuid = this.getUuid();
		this.crewRole = CrewRole.LEADER;

		if (!this.isHuntLeader()) {
			makeHuntLeader(this.getRandom(), true);
		} else {
			hideHuntLeaderName();
		}

		onCrewRoleAssigned(this.crewRole);

		if (canBuildToReach()) {
			refreshBuildBlockBudget();
		}
	}

	/**
	 * Puts an individual back into a crew it already belonged to, or moves it to another one, without the stats, healing
	 * and equipment a first assignment gives.
	 */
	public void restoreCrewMembership(UUID crewId, UUID leaderUuid, CrewRole role) {
		if (!java.util.Objects.equals(crewId, this.crewId) || !java.util.Objects.equals(leaderUuid, this.crewLeaderUuid)) { this.traversalEvidenceRevision++; }
		this.crewId = crewId;
		this.crewLeaderUuid = leaderUuid;
		this.crewRole = role == null ? CrewRole.NORMAL : role;
		onCrewMembershipRestored();
	}

	protected void onCrewMembershipRestored() {
	}

	public int getPopulationGeneration() {
		return this.populationGeneration;
	}

	public void setPopulationGeneration(int generation) {
		this.populationGeneration = generation;
	}

	@Override
	protected void playStepSound(BlockPos pos, net.minecraft.block.BlockState state) {
		if (!this.isSneaking()) { super.playStepSound(pos, state); }
	}

	@Override
	protected void initDataTracker(net.minecraft.entity.data.DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(CAMP_POSE, 0);
		builder.add(WINDING_UP, false);
		builder.add(SIGNAL, 0);
	}

	public int getSignal() { return this.dataTracker.get(SIGNAL); }

	/** Only for {@link BodyLanguage}. */
	void showSignal(CrossedSignal signal, float yaw, float pitch) { this.dataTracker.set(SIGNAL, signal.pack(getSignal(), yaw, pitch)); }

	BodyLanguage getBodyLanguage() { return this.bodyLanguage; }

	public WindowPeek getWindowPeek() { return this.windowPeek; }

	public boolean isWindingUp() { return this.dataTracker.get(WINDING_UP); }

	public void setWindingUp(boolean windingUp) { this.dataTracker.set(WINDING_UP, windingUp); }

	public CampRole getCampRole() { return this.campRole; }

	public CampActivity getCampActivity() { return CampActivity.read(this.dataTracker.get(CAMP_POSE) & 255); }

	public CampPosture getCampPosture() { return CampPosture.read(this.dataTracker.get(CAMP_POSE) >> 8); }

	/** Settled down to something, or at a window, with their own idea of what to look at. */
	boolean busyInCamp() {
		if (this.windowPeek.busy()) { return true; }
		CampActivity activity = getCampActivity();
		return activity != CampActivity.NONE && !activity.moves();
	}

	@Override
	public void playAmbientSound() {
		if (getCampActivity() != CampActivity.SLEEP) { super.playAmbientSound(); }
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!this.getWorld().isClient && reason.shouldDestroy()) { this.campRole.vacate(); }
		super.remove(reason);
	}

	/** Only for {@link CampRole}. */
	public void setCampPose(CampActivity activity, CampPosture posture) {
		this.dataTracker.set(CAMP_POSE, activity.ordinal() | posture.ordinal() << 8);
	}

	@Override
	protected void mobTick() {
		super.mobTick();
		this.campRole.tick();
		this.windowPeek.tick();
		this.bodyLanguage.tick();
		this.outcry.tick();
		this.bandTactics.tick();
	}

	/** Whoever sits, lies or leans keeps their body where it is and turns only their head. */
	@Override
	protected net.minecraft.entity.ai.control.BodyControl createBodyControl() {
		return new net.minecraft.entity.ai.control.BodyControl(this) {
			@Override
			public void tick() {
				CampActivity activity = Crossed.this.getCampActivity();
				if (activity == CampActivity.NONE || activity.moves()) {
					super.tick();
					return;
				}
				Crossed.this.bodyYaw = Crossed.this.getYaw();
				Crossed.this.headYaw = MathHelper.clampAngle(Crossed.this.headYaw, Crossed.this.bodyYaw, 75.0F);
			}
		};
	}

	/** Next waypoint of this individual's group, walked by the ordinary traversal goal when nothing else matters more. */
	public void setRoamDestination(BlockPos destination, double speed) { setRoamDestination(destination, speed, ROAM_ARRIVAL); }

	/** @param arrival squared distance at which they have got there */
	public void setRoamDestination(BlockPos destination, double speed, double arrival) {
		this.roamArrival = arrival;
		this.roamDestination = destination == null ? null : destination.toImmutable();
		this.roamSpeed = speed;
	}

	public BlockPos getRoamDestination() {
		return this.roamDestination;
	}

	public double getRoamArrival() { return this.roamArrival; }

	public double getRoamSpeed() {
		return this.roamSpeed;
	}

	/** Whether the next waypoint is on a way round whatever lies between here and the place they want to search. */
	public boolean isKnowingTheWay() { return this.knowingTheWay; }
	public void setKnowingTheWay(boolean knowing) { this.knowingTheWay = knowing; }

	boolean isMarching() { return this.marching; }

	public boolean isWithdrawing() {
		return this.withdrawing;
	}

	/**
	 * On the way to a raid that has not begun yet. As in the raid itself, nobody stops for an animal, and villagers and
	 * golems only matter up close. Whoever attacks them is still fought.
	 */
	public void setMarching(boolean marching) {
		this.marching = marching;
		LivingEntity prey = super.getTarget();
		if (marching && isAnimalTarget(prey) && !defendingAgainstAnimal(prey)) { super.setTarget(null); }
	}

	/**
	 * Some animal on a ledge or across a gorge. Whoever has got no nearer to it for a while, and it has not been hurt either,
	 * leaves it alone for some minutes. Players, villagers and golems are hunted as always.
	 */
	private void tickPrey() {
		LivingEntity prey = super.getTarget();
		if (!(prey instanceof PassiveEntity) || isPriorityCivilian(prey)) {
			this.prey = null;
			return;
		}
		if (this.age % 20 == 0 && isPrey(prey) && !defendingAgainstAnimal(prey) && !PopulationDirector.needsMeat(this)) {
			// Somebody else has brought down enough for all of them.
			this.prey = null;
			setTarget(null);
			return;
		}
		double distance = Math.sqrt(this.squaredDistanceTo(prey));
		boolean hurt = prey.getHealth() < this.preyHealth;
		this.preyHealth = prey.getHealth();
		if (!prey.getUuid().equals(this.prey) || hurt || distance < this.preyClosest - 1.0D) {
			this.prey = prey.getUuid();
			this.preyClosest = distance;
			this.preySince = this.age;
		} else if (this.age - this.preySince > PREY_PATIENCE_TICKS) {
			this.forgonePrey.values().removeIf(until -> until <= this.age);
			this.forgonePrey.put(this.prey, this.age + PREY_FORGONE_TICKS);
			this.prey = null;
			setTarget(null);
		}
	}

	public boolean isSettled() { return this.settled; }

	/** Has a camp to put up. Nobody leaves that for an animal; everybody else is met as always. */
	public void setSettled(boolean settled) {
		this.settled = settled;
		LivingEntity prey = super.getTarget();
		if (settled && isAnimalTarget(prey) && !defendingAgainstAnimal(prey)) { super.setTarget(null); }
	}

	/** Breaking contact or on an errand: only whoever has just hit them is a target. Nobody stops to hunt an animal. */
	public void setWithdrawing(boolean withdrawing) {
		if (withdrawing && !this.withdrawing) {
			clearLastKnownTargetSearch();
			this.rememberedPlayerTargetUuid = null;
		}
		this.withdrawing = withdrawing;
		if (withdrawing && super.getTarget() != null && !canTrackLiveTarget(super.getTarget())) {
			super.setTarget(null);
			this.traversalTargetRevision++;
			clearLastKnownTargetSearch();
		}
	}

	public boolean isCrewLeader() {
		return this.crewRole == CrewRole.LEADER && this.crewLeaderUuid != null && this.crewLeaderUuid.equals(this.getUuid());
	}

	public boolean isNamedCrewMember() {
		return this.getArchetype() == CrossedArchetype.NAMED_CREW && this.crewId != null;
	}

	public CrewRole getCrewRole() {
		return this.crewRole;
	}

	public UUID getCrewId() {
		return this.crewId;
	}

	public UUID getCrewLeaderUuid() {
		return this.crewLeaderUuid;
	}

	public Crossed getCrewLeader() {
		if (this.crewLeaderUuid == null || this.crewId == null) {
			return null;
		}

		if (this.crewLeaderUuid.equals(this.getUuid())) {
			return this.isCrewLeader() ? this : null;
		}

		if (!(this.getWorld() instanceof ServerWorld serverWorld)) {
			return null;
		}

		Entity entity = serverWorld.getEntity(this.crewLeaderUuid);
		return entity instanceof Crossed crossed
				&& crossed.isAlive() && !crossed.isRemoved() && crossed.getWorld() == this.getWorld()
				&& this.crewId.equals(crossed.crewId) && crossed.isCrewLeader()
				&& crossed.getUuid().equals(crossed.crewLeaderUuid) ? crossed : null;
	}

	protected void onCrewRoleAssigned(CrewRole role) {
	}

	/** Takes over an existing crew: same markers and authority as a leader, no stats, healing or new weapons. */
	protected void assumeCommand(UUID crewId) {
		this.traversalEvidenceRevision++;
		this.crewId = crewId;
		this.crewLeaderUuid = this.getUuid();
		this.crewRole = CrewRole.LEADER;
		this.crossedRole = CrossedRole.HUNT_LEADER;
		this.huntingPartyLeaderUuid = this.getUuid();
		equipHuntLeaderMarker(this.getRandom());
		onCrewRoleAssigned(this.crewRole);
	}

	public void noteStrike(long nextStrikeAt) {
		this.nextStrikeAt = nextStrikeAt;
	}

	/** Has swung recently enough that repositioning costs no attack. */
	public boolean isRecoveringFromStrike() {
		return this.nextStrikeAt - this.getWorld().getTime() > STRIKE_APPROACH_TICKS;
	}

	/** Ticks between melee swings. */
	public int getMeleeIntervalTicks() {
		return 20;
	}

	/** True while a coordinated attacker should let a crewmate's hit run out before swinging. */
	public boolean shouldHoldStrike(LivingEntity target) {
		return false;
	}

	/** World bearing, in radians around the target, this member was told to close in from; NaN for none. */
	public double getCrewApproachBearing(LivingEntity target) {
		return isUnderOrdersAgainst(target) ? this.crewOrder.approachBearing() : Double.NaN;
	}

	/** True while this member was told to wait a few steps short of the target for its crewmates. */
	public boolean isHoldingApproach(LivingEntity target) {
		return isUnderOrdersAgainst(target) && this.crewOrder.hold() && this.hurtTime == 0;
	}

	/** How far from the target they wait, in blocks. */
	public double getHoldDistance() { return BandTactics.RING; }

	/** What a leader or the others said last, or null. */
	private CrewCommand.Order crewOrder;

	void receiveOrder(CrewCommand.Order order) { this.crewOrder = order; }

	boolean isUnderOrdersAgainst(LivingEntity target) {
		return this.crewOrder != null && target != null && this.getWorld().getTime() <= this.crewOrder.until()
				&& target.getUuid().equals(this.crewOrder.targetUuid());
	}

	private final BandTactics bandTactics = new BandTactics(this);

	BandTactics getBandTactics() { return this.bandTactics; }

	private final Outcry outcry = new Outcry(this);

	public Outcry getOutcry() { return this.outcry; }

	/** Longest jump chain this individual plans ahead, within the planner's own hard cap. */
	public int getParkourPlanHops() {
		return Integer.MAX_VALUE;
	}

	/** How long an unchanged failed jump plan is accepted before another look. */
	public int getParkourReplanTicks() {
		return 10;
	}

	public void makeConvertedVillagerCrossed() {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			this.equipStack(slot, ItemStack.EMPTY);
			this.setEquipmentDropChance(slot, 0.0F);
		}

		setAttributeBaseAtMost(EntityAttributes.GENERIC_MAX_HEALTH, 12.0D);
		setAttributeBaseAtMost(EntityAttributes.GENERIC_ATTACK_DAMAGE, 2.25D);
		setAttributeBaseAtMost(EntityAttributes.GENERIC_ARMOR, 0.0D);
		setAttributeBaseAtMost(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.255D);
		this.setHealth((float) this.getAttributeValue(EntityAttributes.GENERIC_MAX_HEALTH));
	}

	/** Shared live-reference boundary for combat and leader propagation. */
	public boolean isValidLiveTarget(LivingEntity target) {
		return target != null && target != this && target.isAlive() && !target.isRemoved()
				&& target.getWorld() == this.getWorld()
				&& (!(target instanceof PlayerEntity player) || !player.isCreative() && !player.isSpectator());
	}

	/** Admission to live-coordinate tracking; assigned V2 hunts require a fresh observation. */
	public boolean canTrackLiveTarget(LivingEntity target) {
		if (!isValidLiveTarget(target)) {
			if (requiresFreshAssignedPlayerObservation(target)) {
				invalidateAssignedPlayerObservation();
			}
			return false;
		}
		if (isAnimalTarget(target) && !defendingAgainstAnimal(target) && !canHuntForFood(target)) { return false; }
		if (this.withdrawing && !isCorneredBy(target) || RaidDestruction.leftToOthers(this, target)) {
			return false;
		}
		if (this.traversalGoal != null && this.traversalGoal.isCertifiedConfinedBreachFor(target)) {
			return true;
		}
		return !(target instanceof PlayerEntity player) || this.activeRaidId != null
					|| this.huntingPartyPlayerTargetUuid == null
					|| !player.getUuid().equals(this.huntingPartyPlayerTargetUuid)
					|| canObserveAssignedPlayer(player);
	}

	/** Somebody leaving a fight only turns on whoever is right there and has just hit them. */
	private boolean isCorneredBy(LivingEntity target) {
		return this.squaredDistanceTo(target) <= WITHDRAWAL_FIGHT_DISTANCE_SQUARED
				&& this.getAttacker() == target && this.age - this.getLastAttackedTime() < 60;
	}

	/** True when V2 admission already proved fresh LOS for this exact assigned player reference. */
	public boolean requiresFreshAssignedPlayerObservation(LivingEntity target) {
		return target instanceof PlayerEntity player
				&& this.activeRaidId == null
				&& this.huntingPartyPlayerTargetUuid != null
				&& player.getUuid().equals(this.huntingPartyPlayerTargetUuid)
				// A retained confined break bypasses observation, so callers must measure
				// ranged visibility themselves instead of treating admission as LOS proof.
				&& (this.traversalGoal == null || !this.traversalGoal.isCertifiedConfinedBreachFor(player));
	}

	@Override
	public LivingEntity getTarget() {
		LivingEntity target = super.getTarget();
		if (target != null && !canTrackLiveTarget(target)) {
			this.traversalTargetRevision++;
			super.setTarget(null);
			if (isValidLiveTarget(target)) {
				if (!this.withdrawing) { startSearchFromRememberedPlayer(); }
				this.rememberedPlayerTargetUuid = null;
			}
			if (target instanceof PlayerEntity player && (player.isCreative() || player.isSpectator())) {
				this.rememberedPlayerTargetUuid = null;
				clearLastKnownTargetSearch();
			}
			return null;
		}
		return target;
	}

	@Override
	public void setTarget(LivingEntity target) {
		LivingEntity previous = super.getTarget();
		// A secondary food target (including crew propagation) must never interrupt an existing priority fight.
		if (isAnimalTarget(target) && !defendingAgainstAnimal(target)
				&& (previous instanceof PlayerEntity || previous instanceof GolemEntity || isPriorityCivilian(previous))
				&& canTrackLiveTarget(previous)) { return; }
		LivingEntity valid = canTrackLiveTarget(target) ? target : null;
		if (previous != valid) { this.traversalTargetRevision++; }
		// Stamp player identity at the same transition that changes the live target. If A's
		// remembered coordinate has not yet been refreshed for B, advancing the generation
		// makes A's evidence ineligible immediately instead of leaving a one-tick relabel race.
		if (valid instanceof PlayerEntity player
				&& (!(previous instanceof PlayerEntity previousPlayer)
						|| !previousPlayer.getUuid().equals(player.getUuid()))) {
			rememberPlayerTargetIdentity(player);
			if (this.lastKnownTargetSearchUntil >= 0L
					&& this.lastKnownTargetPlayerUuid != null
					&& !evidenceMatchesPlayerGeneration(player.getUuid(), this.rememberedPlayerTargetRevision,
							this.lastKnownTargetPos, this.lastKnownTargetPlayerUuid, this.lastKnownTargetPlayerRevision)) {
				deactivateLastKnownTargetSearch();
			}
		}
		super.setTarget(valid);
	}

	/** All coordinate assignments are created in the actor's current dimension. */
	private void validateCoordinateObjectiveDimension() {
		String current = this.getWorld().getRegistryKey().getValue().toString();
		if (!current.equals(this.coordinateObjectiveDimension)) {
			finishRaidAssignment();
			clearLastKnownTargetSearch();
			clearVillageWarningInvestigation();
			clearPriorityCivilianTarget();
			this.rememberedPlayerTargetUuid = null;
			this.coordinateObjectiveDimension = current;
		}
	}

	public BlockPos getLastKnownTargetPos() {
		validateCoordinateObjectiveDimension();
		return this.lastKnownTargetPos;
	}

	/** Only a recently witnessed player pursuit may justify construction during last-known search. */
	public boolean hasRecentDirectPlayerSearchEvidence(long maxAgeTicks) {
		if (maxAgeTicks < 0L || this.lastKnownTargetPlayerUuid == null
				|| this.lastKnownTargetPlayerRevision < 0L || this.lastKnownTargetSeenAt < 0L
				|| !hasActiveLastKnownTargetSearch()) {
			return false;
		}
		long age = this.getWorld().getTime() - this.lastKnownTargetSeenAt;
		return age >= 0L && age <= maxAgeTicks;
	}

	public BlockPos getActiveBreachGoalPos() {
		LivingEntity target = this.getTarget();

		if (target != null && target.isAlive()
				&& (!(target instanceof PlayerEntity player) || isValidDirectPlayerTarget(player))) {
			return target.getBlockPos();
		}

		if (this.hasActiveLastKnownTargetSearch()) {
			return this.lastKnownTargetPos;
		}

		if (this.hasActiveHuntingPartyInvestigation()) {
			return this.huntingPartyInvestigationTarget;
		}

		if (this.hasActiveVillageWarningInvestigation()) {
			return this.villageWarningInvestigationTarget;
		}

		return null;
	}

	public boolean hasActiveLastKnownTargetSearch() {
		validateCoordinateObjectiveDimension();
		if (this.lastKnownTargetPos == null || this.lastKnownTargetSearchUntil < 0L) {
			return false;
		}
		if (this.lastKnownTargetSearchCopiedExpiryCap >= 0L
				&& this.getWorld().getTime() > this.lastKnownTargetSearchCopiedExpiryCap) {
			this.clearLastKnownTargetSearch();
			return false;
		}

		TerrainObjectiveWatchdog.Decision deadline = updateTerrainObjectiveDeadline(
				this.lastKnownObjectiveWatchdog,
				this.lastKnownTargetSearchUntil,
				false);
		if (deadline.expired()) {
			this.clearLastKnownTargetSearch();
			return false;
		}

		return true;
	}

	public void startLastKnownTargetSearch(BlockPos pos) {
		startLastKnownTargetSearch(pos, false);
	}

	/**
	 * Copies already-observed search evidence without minting a new lifetime. A repeated
	 * leader copy may shorten a stale local copy to the source deadline, but it can never
	 * roll the follower beyond the source evidence.
	 */
	public void copyLastKnownTargetSearchFrom(Crossed source) {
		validateCoordinateObjectiveDimension();
		if (source == null || source == this || source.getWorld() != this.getWorld()
				|| source != this.getCrewLeader() && source != this.getHuntingPartyLeader()
				|| !source.hasActiveLastKnownTargetSearch()) {
			return;
		}

		BlockPos sourcePos = source.getLastKnownTargetPos();
		long now = this.getWorld().getTime();
		long sourceUntil = source.lastKnownTargetSearchUntil;
		long sourceExpiryCap = source.lastKnownTargetSearchCopiedExpiryCap >= 0L
				? Math.min(sourceUntil, source.lastKnownTargetSearchCopiedExpiryCap)
				: sourceUntil;
		if (sourcePos == null || sourceUntil <= now) {
			return;
		}

		boolean activeSameEvidence = this.hasActiveLastKnownTargetSearch()
				&& sourcePos.equals(this.lastKnownTargetPos);
		if (activeSameEvidence && this.lastKnownTargetSearchUntil <= sourceUntil) {
			this.lastKnownTargetSearchCopiedExpiryCap = this.lastKnownTargetSearchCopiedExpiryCap < 0L
					? sourceExpiryCap
					: Math.min(this.lastKnownTargetSearchCopiedExpiryCap, sourceExpiryCap);
			return;
		}

		boolean sameEvidence = sourcePos.equals(this.lastKnownTargetPos) && this.lastKnownTargetSearchUntil >= 0L;
		if (!sameEvidence) {
			this.traversalEvidenceRevision++;
		}
		this.lastKnownTargetPos = sourcePos.toImmutable();
		this.lastKnownTargetPlayerUuid = null;
		this.lastKnownTargetPlayerRevision = -1L;
		this.lastKnownTargetSearchUntil = sourceUntil;
		this.lastKnownTargetSearchCopiedExpiryCap = sameEvidence && this.lastKnownTargetSearchCopiedExpiryCap >= 0L
				? Math.min(this.lastKnownTargetSearchCopiedExpiryCap, sourceExpiryCap)
				: sourceExpiryCap;
		if (this.recoveryCreditOwner == this.lastKnownObjectiveWatchdog) { this.recoveryCreditOwner = null; }
		this.lastKnownObjectiveWatchdog.reset(
				now,
				this.lastKnownTargetSearchUntil,
				this.getX(),
				this.getY(),
				this.getZ());
	}

	private void startLastKnownTargetSearch(BlockPos pos, boolean preservePlayerBinding) {
		validateCoordinateObjectiveDimension();
		if (pos == null) {
			return;
		}

		if (!preservePlayerBinding) {
			this.lastKnownTargetPlayerUuid = null;
			this.lastKnownTargetPlayerRevision = -1L;
		}
		if (!pos.equals(this.lastKnownTargetPos) || this.lastKnownTargetSearchUntil < 0L) { this.traversalEvidenceRevision++; }
		long now = this.getWorld().getTime();
		this.lastKnownTargetPos = pos.toImmutable();
		this.lastKnownTargetSearchUntil = Math.max(this.lastKnownTargetSearchUntil, now + getLastKnownSearchDurationTicks());
		this.lastKnownTargetSearchCopiedExpiryCap = -1L;
		if (this.recoveryCreditOwner == this.lastKnownObjectiveWatchdog) { this.recoveryCreditOwner = null; }
		this.lastKnownObjectiveWatchdog.reset(
				now,
				this.lastKnownTargetSearchUntil,
				this.getX(),
				this.getY(),
				this.getZ());
	}

	/** Whom they are looking for, or null if that is not known or no longer in the world. */
	public PlayerEntity getSearchedPlayer() {
		return this.lastKnownTargetPlayerUuid == null ? null : this.getWorld().getPlayerByUuid(this.lastKnownTargetPlayerUuid);
	}

	public void clearLastKnownTargetSearch() {
		if (this.lastKnownTargetPos != null) { this.traversalEvidenceRevision++; }
		this.lastKnownTargetPos = null;
		this.lastKnownTargetPlayerUuid = null;
		this.lastKnownTargetPlayerRevision = -1L;
		this.lastKnownTargetSeenAt = -1L;
		this.lastKnownTargetSearchUntil = -1L;
		this.lastKnownTargetSearchCopiedExpiryCap = -1L;
		if (this.recoveryCreditOwner == this.lastKnownObjectiveWatchdog) { this.recoveryCreditOwner = null; }
		this.lastKnownObjectiveWatchdog.clear();
	}

	private void deactivateLastKnownTargetSearch() {
		this.lastKnownTargetSearchUntil = -1L;
		this.lastKnownTargetSearchCopiedExpiryCap = -1L;
	}

	public int getLastKnownSearchRadius() {
		return this.isHuntLeader() ? 18 : 8;
	}

	public int getMaxLastKnownSearchPathFailures() {
		return this.isHuntLeader() ? 8 : 5;
	}

	protected int getMinLastKnownSearchTicks() {
		return 200;
	}

	protected int getMaxLastKnownSearchTicks() {
		return 400;
	}

	public void makeHuntLeader(Random random, boolean extremePressure) {
		this.crossedRole = CrossedRole.HUNT_LEADER;
		this.huntingPartyLeaderUuid = this.getUuid();
		hideHuntLeaderName();
		applyHuntLeaderStats(extremePressure);
		equipHuntLeaderGear(random, extremePressure);
		this.rangedShotsRemaining = 0;
	}

	public boolean isHuntLeader() {
		return this.crossedRole == CrossedRole.HUNT_LEADER;
	}

	public boolean isInHuntingParty() {
		return this.huntingPartyId != null || this.isHuntLeader() || this.huntingPartyLeaderUuid != null || this.huntingPartyInvestigationTarget != null;
	}

	public boolean isOrganizedForCohesion() {
		return this.crewId != null || this.isHuntLeader() || this.huntingPartyLeaderUuid != null;
	}

	public void setHuntingPartyId(UUID huntingPartyId) {
		if (!java.util.Objects.equals(this.huntingPartyId, huntingPartyId)) {
			this.traversalEvidenceRevision++;
			resetHuntingObjectiveCreditForIdentityChange();
		}
		this.huntingPartyId = huntingPartyId;
	}

	/** Player this actor's hunting party was sent after, or null. */
	public UUID getHuntingPartyPlayerTargetUuid() {
		return this.huntingPartyPlayerTargetUuid;
	}

	public UUID getHuntingPartyId() {
		return this.huntingPartyId;
	}

	public void setActiveRaidId(UUID activeRaidId) {
		if (!java.util.Objects.equals(this.activeRaidId, activeRaidId)) {
			this.traversalEvidenceRevision++;
			resetHuntingObjectiveCreditForIdentityChange();
		}
		this.activeRaidId = activeRaidId;

		if (activeRaidId != null) {
			setHuntingPartyPlayerTargetUuid(null);
		}
	}

	private void resetHuntingObjectiveCreditForIdentityChange() {
		if (this.recoveryCreditOwner == this.huntingObjectiveWatchdog) {
			this.recoveryCreditOwner = null;
		}
		if (this.huntingPartyInvestigationTarget != null) {
			this.huntingObjectiveWatchdog.reset(
					this.getWorld().getTime(),
					this.huntingPartyInvestigationUntil,
					this.getX(),
					this.getY(),
					this.getZ());
		}
	}

	public UUID getActiveRaidId() {
		return this.activeRaidId;
	}

	public void assignHuntingPartyPlayerTarget(ServerPlayerEntity player) {
		if (player == null || this.activeRaidId != null) {
			return;
		}

		setHuntingPartyPlayerTargetUuid(player.getUuid());
		if (!canObserveAssignedPlayer(player)) { return; }
		rememberPlayerTargetIdentity(player);
		rememberLastKnownTarget(player);
		this.setTarget(player);
	}

	public boolean isTravelingToRaidGoal() {
		return this.activeRaidId != null && isTravelingToHuntingGoal();
	}

	public boolean canTargetPlayerDuringRaidApproach(PlayerEntity player) {
		if (!isTravelingToRaidGoal()) {
			return true;
		}

		return this.getAttacker() == player
				|| this.squaredDistanceTo(player) <= HUNTING_DIRECT_THREAT_DISTANCE_SQUARED
				|| RaidDestruction.defending(this, player)
				|| isDirectHuntingPathBlocker(player);
	}

	public int getPersistedCohesionValue() {
		return this.persistedCohesionValue;
	}

	public void setPersistedCohesionValue(int value) {
		this.persistedCohesionValue = Math.max(CrewCohesionData.MIN_COHESION, Math.min(CrewCohesionData.MAX_COHESION, value));
	}

	public CohesionState getCohesionState() {
		return CrewCohesionManager.getState(this);
	}

	public int getCohesionValue() {
		return CrewCohesionManager.getValue(this);
	}

	public boolean hasChaoticOrBrokenCohesion() {
		return getCohesionState().isChaoticOrWorse();
	}

	public boolean hasBrokenCohesion() {
		return getCohesionState().isBroken();
	}

	public int getRangedShotsRemaining() {
		return this.rangedShotsRemaining;
	}

	public void setRangedShotsRemaining(int shots) {
		this.rangedShotsRemaining = Math.max(0, shots);
	}

	public boolean canUseRangedAttack() {
		// Swimming takes both arms: stopping to aim left the marksman treading water for the whole chase.
		if (isStrongSwimmer() && this.isTouchingWater()) { return false; }
		if (hasPutTheBowAside()) { return false; }
		boolean hasAmmo = !PressureSettings.isRangedAmmoLimitEnabled() || this.rangedShotsRemaining > 0;
		boolean canUseLeaderSupport = this.isHuntLeader() && PressureSettings.isLeaderRangedSupportEnabled();
		boolean canUseCrewRanged = this.getCrewRole() == CrewRole.RANGED && PressureSettings.isRangedCrossedEnabled();

		return hasAmmo
				&& this.isHoldingRangedWeapon()
					&& (this.getArchetype() == CrossedArchetype.HUNTER || canUseCrewRanged || canUseLeaderSupport);
	}

	public boolean shouldUseRangedAttack(LivingEntity target) {
		return shouldUseRangedAttack(target, canShootRangedTarget(target));
	}

	/** V2 may reuse the visibility decision captured while resolving the current objective. */
	public boolean shouldUseRangedAttack(LivingEntity target, boolean canShootTarget) {
		if (!canShootTarget) {
			return false;
		}

		double distanceSquared = this.squaredDistanceTo(target);

		if (distanceSquared > getRangedAttackRangeSquared()) {
			return false;
		}

		if (!isDedicatedRangedRole()
				&& distanceSquared <= 9.0D
				&& target.getY() - this.getY() <= 2.0D) {
			return false;
		}

		return true;
	}

	public boolean canShootRangedTarget(LivingEntity target) {
		if (!canUseRangedAttack()
				|| target == null
				|| !target.isAlive()
				|| target.isRemoved()
				|| target instanceof Crossed) {
			return false;
		}
		// Arrows die within a few blocks of water, so go in after a diver instead.
		if (isStrongSwimmer() && target.isSubmergedInWater()) { return false; }

		if (target instanceof PlayerEntity player && (player.isSpectator() || player.isCreative())) {
			return false;
		}

		return this.getVisibilityCache().canSee(target);
	}

	public boolean isHoldingRangedWeapon() {
		return isRangedWeapon(this.getMainHandStack()) || isRangedWeapon(this.getOffHandStack());
	}

	public boolean isHoldingCrossbowWeapon() {
		return this.getMainHandStack().isOf(Items.CROSSBOW) || this.getOffHandStack().isOf(Items.CROSSBOW);
	}

	public boolean isDedicatedRangedRole() {
		return this.getCrewRole() == CrewRole.RANGED;
	}

	public int getRangedAttackWarmupTicks() {
		if (isHoldingCrossbowWeapon()) {
			if (isDedicatedRangedRole()) {
				return 25;
			}

			return 30;
		}

		return 22;
	}

	public int getRangedAttackCooldownTicks() {
		if (isHoldingCrossbowWeapon()) {
			if (isDedicatedRangedRole()) {
				return 38;
			}

			return 55;
		}

		if (isDedicatedRangedRole()) {
			return 32;
		}

		return 45;
	}

	public double getRangedAttackRangeSquared() {
		if (isDedicatedRangedRole()) {
			return 441.0D;
		}

		return 324.0D;
	}

	@Override
	public void shootAt(LivingEntity target, float pullProgress) {
		if (!canShootRangedTarget(target)) {
			return;
		}

		ItemStack weaponStack = getRangedWeaponStack();

		if (weaponStack.isEmpty()) {
			return;
		}

		ItemStack arrowStack = new ItemStack(Items.ARROW);
		PersistentProjectileEntity projectile = ProjectileUtil.createArrowProjectile(this, arrowStack, pullProgress, weaponStack);
		Vec3d aim = CrossedFireLane.aim(projectile.getPos(), target);
		projectile.setVelocity(aim.x, aim.y, aim.z, getArrowSpeed(), getRangedInaccuracy());

		if (this.getWorld().spawnEntity(projectile)) {
			consumeRangedShot();
			this.swingHand(getRangedWeaponHand());
			this.playSound(SoundEvents.ENTITY_SKELETON_SHOOT, 1.0F, 1.0F / (this.getRandom().nextFloat() * 0.4F + 0.8F));
		}
	}

	public float getArrowSpeed() { return getRangedWeaponStack().isOf(Items.CROSSBOW) ? 1.75F : 1.6F; }

	/** Ready to shoot, and a teammate is in the way. */
	public void holdFire(LivingEntity target) {
		long now = this.getWorld().getTime();
		if (!target.getUuid().equals(this.heldFireTargetUuid) || now - this.heldFireLastAt > HELD_FIRE_FORGOTTEN_TICKS) { this.heldFireSince = now; }
		this.heldFireTargetUuid = target.getUuid();
		this.heldFireLastAt = now;
	}

	public void stopHoldingFire() { this.heldFireTargetUuid = null; }

	/** For how long a teammate has been in the way of this target, or -1. */
	public long getHeldFireTicks(LivingEntity target) {
		long now = this.getWorld().getTime();
		return target != null && target.getUuid().equals(this.heldFireTargetUuid) && now - this.heldFireLastAt <= HELD_FIRE_FORGOTTEN_TICKS
				? now - this.heldFireSince : -1L;
	}

	/** No shot to be had for a long time: into the fight like somebody without arrows, until then or until their target gets away. */
	public void putTheBowAside(int ticks) { this.bowAsideUntil = this.getWorld().getTime() + ticks; }

	private boolean hasPutTheBowAside() {
		LivingEntity target = super.getTarget();
		return target != null && this.getWorld().getTime() < this.bowAsideUntil && this.squaredDistanceTo(target) <= BOW_ASIDE_WITHIN_SQUARED;
	}

	/** Whom they are after, without checking on it as {@link #getTarget()} does. */
	public LivingEntity peekTarget() { return super.getTarget(); }

	/** A hunting party goes for one player and nobody else. */
	public boolean isBoundToOnePlayer() { return this.huntingPartyPlayerTargetUuid != null; }

	public boolean mayAlsoShootAt(LivingEntity target) {
		return canTrackLiveTarget(target) && (!(target instanceof PlayerEntity player) || canTargetPlayerDuringRaidApproach(player));
	}

	public float getRangedInaccuracy() {
		if (isDedicatedRangedRole()) {
			return 10.0F;
		}

		return 13.0F;
	}

	private void consumeRangedShot() {
		if (!PressureSettings.isRangedAmmoLimitEnabled()) {
			return;
		}

		if (this.rangedShotsRemaining <= 0) {
			return;
		}

		this.rangedShotsRemaining--;
	}

	private ItemStack getRangedWeaponStack() {
		if (isRangedWeapon(this.getMainHandStack())) {
			return this.getMainHandStack();
		}

		if (isRangedWeapon(this.getOffHandStack())) {
			return this.getOffHandStack();
		}

		return ItemStack.EMPTY;
	}

	private Hand getRangedWeaponHand() {
		return isRangedWeapon(this.getMainHandStack()) ? Hand.MAIN_HAND : Hand.OFF_HAND;
	}

	public void setHuntingPartyLeader(Crossed leader) {
		if (!java.util.Objects.equals(this.huntingPartyLeaderUuid, leader == null ? null : leader.getUuid())) { this.traversalEvidenceRevision++; }
		this.huntingPartyLeaderUuid = leader == null ? null : leader.getUuid();
	}

	public UUID getHuntingPartyLeaderUuid() {
		return this.huntingPartyLeaderUuid;
	}

	public Crossed getHuntingPartyLeader() {
		if (this.huntingPartyLeaderUuid == null || !(this.getWorld() instanceof ServerWorld serverWorld)) {
			return null;
		}

		Entity entity = serverWorld.getEntity(this.huntingPartyLeaderUuid);
		return entity instanceof Crossed crossed
				&& crossed.isAlive() && !crossed.isRemoved() && crossed.getWorld() == this.getWorld()
				&& sharesCurrentOperationWith(crossed) && crossed.isHuntLeader()
				&& crossed.getUuid().equals(crossed.huntingPartyLeaderUuid) ? crossed : null;
	}

	private boolean sharesCurrentOperationWith(Crossed other) {
		if (other == null || other.getWorld() != this.getWorld()) {
			return false;
		}
		if (this.activeRaidId != null) {
			return this.activeRaidId.equals(other.activeRaidId);
		}
		return this.huntingPartyId != null && this.huntingPartyId.equals(other.huntingPartyId);
	}

	public void setHuntingPartyInvestigationTarget(BlockPos target, long durationTicks) {
		validateCoordinateObjectiveDimension();
		if (!target.equals(this.huntingPartyInvestigationTarget)) { this.traversalEvidenceRevision++; }
		this.huntingPartyInvestigationTarget = target.toImmutable();
		this.huntingPartyInvestigationUntil = this.getWorld().getTime() + durationTicks;
		this.huntingPartyInvestigationCopiedExpiryCap = -1L;
		this.huntingPartyInvestigationReached = false;
		if (this.recoveryCreditOwner == this.huntingObjectiveWatchdog) { this.recoveryCreditOwner = null; }
		this.huntingObjectiveWatchdog.reset(
				this.getWorld().getTime(),
				this.huntingPartyInvestigationUntil,
				this.getX(),
				this.getY(),
				this.getZ());
	}

	public BlockPos getHuntingPartyInvestigationTarget() {
		validateCoordinateObjectiveDimension();
		return this.huntingPartyInvestigationTarget;
	}

	public long getHuntingPartyInvestigationUntil() {
		return this.huntingPartyInvestigationUntil;
	}

	public boolean hasActiveHuntingPartyInvestigation() {
		validateCoordinateObjectiveDimension();
		if (this.huntingPartyInvestigationTarget == null) {
			return false;
		}
		if (this.huntingPartyInvestigationCopiedExpiryCap >= 0L
				&& this.getWorld().getTime() > this.huntingPartyInvestigationCopiedExpiryCap) {
			if (this.activeRaidId == null) {
				this.finishHuntingAssignment();
			} else {
				this.clearHuntingPartyInvestigation();
			}
			return false;
		}

		TerrainObjectiveWatchdog.Decision deadline = updateTerrainObjectiveDeadline(
				this.huntingObjectiveWatchdog,
				this.huntingPartyInvestigationUntil,
				true);
		if (deadline.expired()) {
			if (this.activeRaidId == null) {
				this.finishHuntingAssignment();
			} else {
				this.clearHuntingPartyInvestigation();
			}
			return false;
		}

		return true;
	}

	public boolean hasReachedHuntingPartyInvestigation() {
		if (!this.hasActiveHuntingPartyInvestigation()) {
			return false;
		}

		// Traversal marks arrival only after a body-clear approach.
		return this.huntingPartyInvestigationReached;
	}

	public boolean hasMarkedHuntingPartyInvestigationReached() {
		return this.huntingPartyInvestigationReached;
	}

	public boolean isTravelingToHuntingGoal() {
		return this.hasActiveHuntingPartyInvestigation() && !this.hasReachedHuntingPartyInvestigation();
	}

	public void markHuntingPartyInvestigationReached() {
		if (this.hasActiveHuntingPartyInvestigation() && !this.huntingPartyInvestigationReached) {
			this.huntingPartyInvestigationReached = true;
			CrewCohesionManager.reportObjectiveReached(this);
		}
	}

	public void clearHuntingPartyInvestigation() {
		if (this.huntingPartyInvestigationTarget != null) { this.traversalEvidenceRevision++; }
		this.huntingPartyInvestigationTarget = null;
		this.huntingPartyInvestigationUntil = -1L;
		this.huntingPartyInvestigationCopiedExpiryCap = -1L;
		this.huntingPartyInvestigationReached = false;
		if (this.recoveryCreditOwner == this.huntingObjectiveWatchdog) { this.recoveryCreditOwner = null; }
		this.huntingObjectiveWatchdog.clear();
	}

	public void finishHuntingAssignment() {
		clearHuntingPartyInvestigation();
		this.huntingPartyId = null;
		setHuntingPartyPlayerTargetUuid(null);
		this.huntingPartyLeaderUuid = null;

		if (this.crossedRole == CrossedRole.HUNT_LEADER) {
			this.crossedRole = CrossedRole.NORMAL;
		}
	}

	public void finishRaidAssignment() {
		this.activeRaidId = null;
		finishHuntingAssignment();
	}

	public void abandonHuntingObjective() {
		if (this.activeRaidId == null) {
			finishHuntingAssignment();
		} else {
			clearHuntingPartyInvestigation();
		}
	}

	public void collapseOrganizedCohesion() {
		this.crewId = null;
		this.crewLeaderUuid = null;
		this.crewRole = CrewRole.NORMAL;
		this.huntingPartyLeaderUuid = null;
		this.huntingPartyId = null;
		this.activeRaidId = null;
		this.crossedRole = CrossedRole.NORMAL;
		this.persistedCohesionValue = CrewCohesionData.MIN_COHESION;
		setHuntingPartyPlayerTargetUuid(null);
		this.rememberedPlayerTargetUuid = null;
		clearHuntingPartyInvestigation();
		clearLastKnownTargetSearch();
		clearVillageWarningInvestigation();
		clearPriorityCivilianTarget();
	}

	public void setVillageWarningInvestigationTarget(BlockPos target, long durationTicks) {
		validateCoordinateObjectiveDimension();
		if (target == null) {
			return;
		}

		this.villageWarningInvestigationRevision++;
		// A warning generation is traversal evidence even when it renews the same block.
		// Guidance search/lease state belongs to the generation, not only the coordinate.
		this.traversalEvidenceRevision++;
		this.villageWarningInvestigationTarget = target.toImmutable();
		this.villageWarningInvestigationUntil = this.getWorld().getTime() + durationTicks;
		this.villageWarningInvestigationCopiedExpiryCap = -1L;
		this.villageWarningInvestigationGeneration = UUID.randomUUID();
		if (this.recoveryCreditOwner == this.villageWarningObjectiveWatchdog) { this.recoveryCreditOwner = null; }
		this.villageWarningObjectiveWatchdog.reset(
				this.getWorld().getTime(),
				this.villageWarningInvestigationUntil,
				this.getX(),
				this.getY(),
				this.getZ());
	}

	public BlockPos getVillageWarningInvestigationTarget() {
		validateCoordinateObjectiveDimension();
		return this.villageWarningInvestigationTarget;
	}

	public boolean hasActiveVillageWarningInvestigation() {
		validateCoordinateObjectiveDimension();
		if (this.villageWarningInvestigationTarget == null) {
			return false;
		}
		if (this.villageWarningInvestigationCopiedExpiryCap >= 0L
				&& this.getWorld().getTime() > this.villageWarningInvestigationCopiedExpiryCap) {
			this.clearVillageWarningInvestigation();
			return false;
		}

		TerrainObjectiveWatchdog.Decision deadline = updateTerrainObjectiveDeadline(
				this.villageWarningObjectiveWatchdog,
				this.villageWarningInvestigationUntil,
				false);
		if (deadline.expired()) {
			this.clearVillageWarningInvestigation();
			return false;
		}

		return true;
	}

	public void clearVillageWarningInvestigation() {
		if (this.villageWarningInvestigationTarget != null) {
			this.villageWarningInvestigationRevision++;
			this.traversalEvidenceRevision++;
		}
		this.villageWarningInvestigationTarget = null;
		this.villageWarningInvestigationUntil = -1L;
		this.villageWarningInvestigationCopiedExpiryCap = -1L;
		this.villageWarningInvestigationGeneration = null;
		if (this.recoveryCreditOwner == this.villageWarningObjectiveWatchdog) { this.recoveryCreditOwner = null; }
		this.villageWarningObjectiveWatchdog.clear();
	}

	private long objectiveDeadline(TerrainObjectiveWatchdog watchdog) {
		return watchdog == this.huntingObjectiveWatchdog ? this.huntingPartyInvestigationUntil
				: watchdog == this.lastKnownObjectiveWatchdog ? this.lastKnownTargetSearchUntil
				: this.villageWarningInvestigationUntil;
	}

	private boolean terrainWorkBelongsTo(TerrainObjectiveWatchdog watchdog) {
		TraversalObjective work = this.traversalGoal == null ? null : this.traversalGoal.getTerrainWorkObjective();
		if (work == null || !work.dimension().equals(this.getWorld().getRegistryKey())) { return false; }
		if (watchdog == this.huntingObjectiveWatchdog) {
			return work.kind() == (this.activeRaidId == null ? TraversalObjective.Kind.HUNT : TraversalObjective.Kind.RAID)
					&& java.util.Objects.equals(work.token(), this.activeRaidId == null ? this.huntingPartyId : this.activeRaidId)
					&& work.position().equals(this.huntingPartyInvestigationTarget);
		}
		return watchdog == this.lastKnownObjectiveWatchdog
				? work.kind() == TraversalObjective.Kind.SEARCH && work.position().equals(this.lastKnownTargetPos)
				: work.kind() == TraversalObjective.Kind.INVESTIGATION && work.position().equals(this.villageWarningInvestigationTarget);
	}

	private TerrainObjectiveWatchdog.Decision updateTerrainObjectiveDeadline(
			TerrainObjectiveWatchdog watchdog,
			long deadline,
			boolean constructionObjective) {
		long now = this.getWorld().getTime();
		long continuation = getTerrainObjectiveContinuationTicks();
		long maximumNoProgress = getTerrainObjectiveMaximumNoProgressTicks(continuation);
		long totalTerrainLimit = getTerrainObjectiveHardLimitTicks(
				constructionObjective,
				continuation,
				maximumNoProgress);
		return watchdog.update(
				now,
				deadline,
				terrainWorkBelongsTo(watchdog) || this.recoveryCreditOwner == watchdog
						&& this.recoveryCreditDeadline == deadline && this.isTerrainBreakRecoveryActive(),
				this.getX(),
				this.getY(),
				this.getZ(),
				maximumNoProgress,
				continuation,
				totalTerrainLimit);
	}

	private long getTerrainObjectiveContinuationTicks() {
		long maximumRecovery = Math.max(
				TERRAIN_CLAIM_WAIT_ALLOWANCE_TICKS,
				Math.max(
						PressureSettings.getTerrainBuildBudgetRecoveryTicks(),
						PressureSettings.getBreachRecoveryTicks()));
		return maximumRecovery
				+ PressureSettings.getTerrainPlanTimeoutTicks()
				+ (long) PressureSettings.getTerrainReplanCooldownTicks() * 2L
				+ TERRAIN_OBJECTIVE_TRANSITION_ALLOWANCE_TICKS;
	}

	private static long getTerrainObjectiveMaximumNoProgressTicks(long continuation) {
		return Math.max(
				continuation + PressureSettings.getTerrainPlanTimeoutTicks(),
				TERRAIN_MAX_BREAK_ACTION_ALLOWANCE_TICKS);
	}

	private long getTerrainObjectiveHardLimitTicks(
			boolean constructionObjective,
			long continuation,
			long maximumNoProgress) {
		return constructionObjective
				? Math.min(
						TERRAIN_CONSTRUCTION_HARD_CAP_TICKS,
						Math.max(
								maximumNoProgress,
								Math.max(
										continuation,
										(long) PressureSettings.getTerrainBuildBudgetRecoveryTicks()
												* Math.max(1, this.getMaxBuildBlocks())
												+ PressureSettings.getTerrainPlanTimeoutTicks() * 2L)))
				: Math.min(
						TERRAIN_NONCONSTRUCTION_HARD_CAP_TICKS,
						Math.max(continuation, maximumNoProgress * 2L));
	}

	private void restoreTerrainObjectiveWatchdog(
			TerrainObjectiveWatchdog watchdog,
			NbtCompound nbt,
			String key,
			long naturalDeadline,
			boolean constructionObjective) {
		long continuation = getTerrainObjectiveContinuationTicks();
		long maximumNoProgress = getTerrainObjectiveMaximumNoProgressTicks(continuation);
		watchdog.readNbt(
				nbt,
				key,
				this.getWorld().getTime(),
				naturalDeadline,
				this.getX(),
				this.getY(),
				this.getZ(),
				getTerrainObjectiveHardLimitTicks(
						constructionObjective,
						continuation,
						maximumNoProgress));
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt) {
		validateCoordinateObjectiveDimension();
		super.writeCustomDataToNbt(nbt);
		nbt.putString("CoordinateObjectiveDimension", this.coordinateObjectiveDimension);
		if (this.recoveryCreditOwner != null && this.recoveryCreditDeadline == objectiveDeadline(this.recoveryCreditOwner)
				&& this.isTerrainBreakRecoveryActive()) {
			nbt.putString("TerrainRecoveryObjective", this.recoveryCreditOwner == this.huntingObjectiveWatchdog ? "HUNT"
					: this.recoveryCreditOwner == this.lastKnownObjectiveWatchdog ? "SEARCH" : "INVESTIGATION");
			nbt.putLong("TerrainRecoveryObjectiveDeadline", this.recoveryCreditDeadline);
		} else {
			nbt.remove("TerrainRecoveryObjective"); nbt.remove("TerrainRecoveryObjectiveDeadline");
		}
		decayTerrainBreakChain();
		this.campRole.writeNbt(nbt);
		nbt.put("CarriedBoat", this.carriedBoat.encodeAllowEmpty(getRegistryManager()));
		nbt.putBoolean("BoatTaken", this.boatTaken);
		nbt.putString("CrossedRole", this.crossedRole.name());
		nbt.putBoolean("HuntLeaderStatsApplied", this.huntLeaderStatsApplied);
		nbt.putInt("CohesionValue", this.persistedCohesionValue);
		if (this.populationGeneration >= 0) {
			nbt.putInt("PopulationGeneration", this.populationGeneration);
		}

		if (this.huntingPartyId != null) {
			nbt.putUuid("HuntingPartyId", this.huntingPartyId);
		}

		if (this.activeRaidId != null) {
			nbt.putUuid("ActiveRaidId", this.activeRaidId);
		}

		if (this.huntingPartyPlayerTargetUuid != null) {
			nbt.putUuid("HuntingPartyPlayerTarget", this.huntingPartyPlayerTargetUuid);
		}

		if (this.huntingPartyLeaderUuid != null) {
			nbt.putUuid("HuntingPartyLeader", this.huntingPartyLeaderUuid);
		}

		if (this.crewId != null) {
			nbt.putUuid("CrewId", this.crewId);
		}

		if (this.crewLeaderUuid != null) {
			nbt.putUuid("CrewLeader", this.crewLeaderUuid);
		}

		nbt.putString("CrewRole", this.crewRole.name());
		nbt.putInt("BuildBlocksAvailable", this.buildBlocksAvailable);
		if (this.nextBuildBlockRecoveryTick >= 0L) {
			nbt.putLong("NextBuildBlockRecoveryTick", this.nextBuildBlockRecoveryTick);
		}
		decayTerrainBreakChain();
		if (this.terrainConsecutiveBreaks > 0) {
			nbt.putInt("TerrainConsecutiveBreaks", this.terrainConsecutiveBreaks);
			if (this.terrainBreakRecoveryUntil >= 0L) {
				nbt.putLong("TerrainBreakRecoveryUntil", this.terrainBreakRecoveryUntil);
			}
			if (this.terrainBreakChainExpiresAt >= 0L) {
				nbt.putLong("TerrainBreakChainExpiresAt", this.terrainBreakChainExpiresAt);
			}
		}
		nbt.putInt("RangedShotsRemaining", this.rangedShotsRemaining);

		if (this.huntingPartyInvestigationTarget != null) {
			nbt.putInt("HuntingPartyTargetX", this.huntingPartyInvestigationTarget.getX());
			nbt.putInt("HuntingPartyTargetY", this.huntingPartyInvestigationTarget.getY());
			nbt.putInt("HuntingPartyTargetZ", this.huntingPartyInvestigationTarget.getZ());
			nbt.putLong("HuntingPartyInvestigationUntil", this.huntingPartyInvestigationUntil);
			if (this.huntingPartyInvestigationCopiedExpiryCap >= 0L) {
				nbt.putLong("HuntingPartyInvestigationCopiedExpiryCap", this.huntingPartyInvestigationCopiedExpiryCap);
			} else {
				nbt.remove("HuntingPartyInvestigationCopiedExpiryCap");
			}
			nbt.putBoolean("HuntingPartyInvestigationReached", this.huntingPartyInvestigationReached);
			this.huntingObjectiveWatchdog.writeNbt(nbt, HUNTING_TERRAIN_WATCHDOG_NBT);
		}

		if (this.lastKnownTargetPos != null) {
			nbt.putInt("LastKnownTargetX", this.lastKnownTargetPos.getX());
			nbt.putInt("LastKnownTargetY", this.lastKnownTargetPos.getY());
			nbt.putInt("LastKnownTargetZ", this.lastKnownTargetPos.getZ());
				nbt.putLong("LastKnownTargetSeenAt", this.lastKnownTargetSeenAt);
				nbt.putLong("LastKnownTargetSearchUntil", this.lastKnownTargetSearchUntil);
				if (this.lastKnownTargetSearchCopiedExpiryCap >= 0L) {
					nbt.putLong("LastKnownTargetSearchCopiedExpiryCap", this.lastKnownTargetSearchCopiedExpiryCap);
				}
				if (this.lastKnownTargetPlayerUuid != null && this.lastKnownTargetPlayerRevision >= 0L) {
				nbt.putUuid("LastKnownTargetPlayer", this.lastKnownTargetPlayerUuid);
				nbt.putLong("LastKnownTargetPlayerRevision", this.lastKnownTargetPlayerRevision);
			}
			if (this.lastKnownTargetSearchUntil >= 0L) {
				this.lastKnownObjectiveWatchdog.writeNbt(nbt, LAST_KNOWN_TERRAIN_WATCHDOG_NBT);
			}
		}

			if (this.villageWarningInvestigationTarget != null) {
				nbt.putInt("VillageWarningTargetX", this.villageWarningInvestigationTarget.getX());
				nbt.putInt("VillageWarningTargetY", this.villageWarningInvestigationTarget.getY());
				nbt.putInt("VillageWarningTargetZ", this.villageWarningInvestigationTarget.getZ());
				nbt.putLong("VillageWarningInvestigationUntil", this.villageWarningInvestigationUntil);
				if (this.villageWarningInvestigationGeneration != null) {
					nbt.putUuid("VillageWarningInvestigationGeneration", this.villageWarningInvestigationGeneration);
				} else {
					nbt.remove("VillageWarningInvestigationGeneration");
				}
				if (this.villageWarningInvestigationCopiedExpiryCap >= 0L) {
					nbt.putLong("VillageWarningInvestigationCopiedExpiryCap", this.villageWarningInvestigationCopiedExpiryCap);
			} else {
				nbt.remove("VillageWarningInvestigationCopiedExpiryCap");
			}
			this.villageWarningObjectiveWatchdog.writeNbt(nbt, VILLAGE_WARNING_TERRAIN_WATCHDOG_NBT);
		}
	}

		@Override
		public void readCustomDataFromNbt(NbtCompound nbt) {
			super.readCustomDataFromNbt(nbt);
			stripLegacyZombieAttributeModifiers();
			this.coordinateObjectiveDimension = this.getWorld().getRegistryKey().getValue().toString();
		this.recoveryCreditOwner = null; // Persisted watchdog grace remains; reload grants no new work credit.
		this.rememberedPlayerTargetUuid = null;
		boolean validCoordinateDimension = !nbt.contains("CoordinateObjectiveDimension")
				|| this.coordinateObjectiveDimension.equals(nbt.getString("CoordinateObjectiveDimension"));
		clearPriorityCivilianTarget();
		this.campRole.readNbt(nbt);
		if (nbt.contains("CarriedBoat")) {
			setCarriedBoat(ItemStack.fromNbtOrEmpty(getRegistryManager(), nbt.getCompound("CarriedBoat")), nbt.getBoolean("BoatTaken"));
		} else {
			// From before they had any.
			packBoat();
		}
		this.crossedRole = readRole(nbt.getString("CrossedRole"));
		this.huntLeaderStatsApplied = nbt.getBoolean("HuntLeaderStatsApplied");
		this.persistedCohesionValue = nbt.contains("CohesionValue")
				? Math.max(CrewCohesionData.MIN_COHESION, Math.min(CrewCohesionData.MAX_COHESION, nbt.getInt("CohesionValue")))
				: CrewCohesionData.MAX_COHESION;
		this.populationGeneration = nbt.contains("PopulationGeneration") ? nbt.getInt("PopulationGeneration") : -1;
		this.huntingPartyId = nbt.containsUuid("HuntingPartyId") ? nbt.getUuid("HuntingPartyId") : null;
		this.activeRaidId = nbt.containsUuid("ActiveRaidId") ? nbt.getUuid("ActiveRaidId") : null;
		setHuntingPartyPlayerTargetUuid(this.activeRaidId == null && nbt.containsUuid("HuntingPartyPlayerTarget")
				? nbt.getUuid("HuntingPartyPlayerTarget")
				: null);
		this.huntingPartyLeaderUuid = nbt.containsUuid("HuntingPartyLeader") ? nbt.getUuid("HuntingPartyLeader") : null;
		this.crewId = nbt.containsUuid("CrewId") ? nbt.getUuid("CrewId") : null;
		this.crewLeaderUuid = nbt.containsUuid("CrewLeader") ? nbt.getUuid("CrewLeader") : null;
		this.crewRole = readCrewRole(nbt.getString("CrewRole"));
		this.buildBlocksAvailable = nbt.contains("BuildBlocksAvailable")
				? Math.max(0, Math.min(getMaxBuildBlocks(), nbt.getInt("BuildBlocksAvailable")))
				: getMaxBuildBlocks();
		this.nextBuildBlockRecoveryTick = this.buildBlocksAvailable < getMaxBuildBlocks()
				? (nbt.contains("NextBuildBlockRecoveryTick")
						? Math.max(
								this.getWorld().getTime(),
								Math.min(
									nbt.getLong("NextBuildBlockRecoveryTick"),
									this.getWorld().getTime() + PressureSettings.getTerrainBuildBudgetRecoveryTicks()))
						: this.getWorld().getTime() + PressureSettings.getTerrainBuildBudgetRecoveryTicks())
				: -1L;
		this.terrainConsecutiveBreaks = nbt.contains("TerrainConsecutiveBreaks")
				? Math.max(
						0,
						Math.min(
								PressureSettings.getMaxConsecutiveBreachBlocks(),
								nbt.getInt("TerrainConsecutiveBreaks")))
				: 0;
		long terrainBreakReadNow = this.getWorld().getTime();
		int terrainBreakMaximum = PressureSettings.getMaxConsecutiveBreachBlocks();
		if (this.terrainConsecutiveBreaks <= 0) {
			this.terrainBreakRecoveryUntil = -1L;
			this.terrainBreakChainExpiresAt = -1L;
		} else if (this.terrainConsecutiveBreaks >= terrainBreakMaximum) {
			this.terrainBreakRecoveryUntil = nbt.contains("TerrainBreakRecoveryUntil")
					? Math.max(
							terrainBreakReadNow,
							Math.min(
								nbt.getLong("TerrainBreakRecoveryUntil"),
								TerrainBreakChainState.boundedFuture(
										terrainBreakReadNow,
										PressureSettings.getBreachRecoveryTicks())))
					: TerrainBreakChainState.boundedFuture(
							terrainBreakReadNow,
							PressureSettings.getBreachRecoveryTicks());
			this.terrainBreakChainExpiresAt = this.terrainBreakRecoveryUntil;
		} else {
			this.terrainBreakRecoveryUntil = -1L;
			long savedChainExpiry = nbt.contains("TerrainBreakChainExpiresAt")
					? nbt.getLong("TerrainBreakChainExpiresAt")
					: TerrainBreakChainState.boundedFuture(
									terrainBreakReadNow,
									TERRAIN_MAX_BREAK_ACTION_ALLOWANCE_TICKS);
			this.terrainBreakChainExpiresAt = Math.max(
					terrainBreakReadNow,
					Math.min(
							savedChainExpiry,
							TerrainBreakChainState.boundedFuture(
									terrainBreakReadNow,
									TERRAIN_MAX_BREAK_ACTION_ALLOWANCE_TICKS)));
		}

			this.rangedShotsRemaining = nbt.contains("RangedShotsRemaining") ? Math.max(0, nbt.getInt("RangedShotsRemaining")) : 0;

		if (this.isHuntLeader()) {
			hideHuntLeaderName();
		}

		if (validCoordinateDimension && nbt.contains("HuntingPartyTargetX") && nbt.contains("HuntingPartyTargetY") && nbt.contains("HuntingPartyTargetZ")) {
			this.huntingPartyInvestigationTarget = new BlockPos(
					nbt.getInt("HuntingPartyTargetX"),
					nbt.getInt("HuntingPartyTargetY"),
					nbt.getInt("HuntingPartyTargetZ"));
			this.huntingPartyInvestigationUntil = nbt.getLong("HuntingPartyInvestigationUntil");
			this.huntingPartyInvestigationCopiedExpiryCap = nbt.contains("HuntingPartyInvestigationCopiedExpiryCap", NbtElement.LONG_TYPE)
					? Math.min(this.huntingPartyInvestigationUntil, nbt.getLong("HuntingPartyInvestigationCopiedExpiryCap"))
					: -1L;
			this.huntingPartyInvestigationReached = nbt.getBoolean("HuntingPartyInvestigationReached");
		} else {
			// Missing target coordinates in older/partial NBT cannot describe a
			// functioning party or raid assignment. Clear the entire orphan identity
			// so it cannot leak into group route coordination forever.
			if (this.activeRaidId == null) {
				this.finishHuntingAssignment();
			} else {
				this.finishRaidAssignment();
			}
		}

		if (validCoordinateDimension && nbt.contains("LastKnownTargetX") && nbt.contains("LastKnownTargetY") && nbt.contains("LastKnownTargetZ")) {
			this.lastKnownTargetPos = new BlockPos(
					nbt.getInt("LastKnownTargetX"),
					nbt.getInt("LastKnownTargetY"),
					nbt.getInt("LastKnownTargetZ"));
			this.lastKnownTargetPlayerUuid = nbt.containsUuid("LastKnownTargetPlayer")
					? nbt.getUuid("LastKnownTargetPlayer") : null;
			this.lastKnownTargetPlayerRevision = this.lastKnownTargetPlayerUuid != null
					&& nbt.contains("LastKnownTargetPlayerRevision", NbtElement.LONG_TYPE)
					? nbt.getLong("LastKnownTargetPlayerRevision") : -1L;
			if (this.lastKnownTargetPlayerRevision >= 0L) {
				// A restored coordinate belongs to an older live-target generation. Any
				// subsequently acquired player advances beyond it and must refresh first.
				this.rememberedPlayerTargetRevision = Math.max(
						this.rememberedPlayerTargetRevision,
						this.lastKnownTargetPlayerRevision);
			}
				this.lastKnownTargetSeenAt = nbt.getLong("LastKnownTargetSeenAt");
				this.lastKnownTargetSearchUntil = nbt.getLong("LastKnownTargetSearchUntil");
				this.lastKnownTargetSearchCopiedExpiryCap = nbt.contains("LastKnownTargetSearchCopiedExpiryCap", NbtElement.LONG_TYPE)
						? Math.min(this.lastKnownTargetSearchUntil, nbt.getLong("LastKnownTargetSearchCopiedExpiryCap"))
						: -1L;
			} else {
				this.lastKnownTargetPos = null;
			this.lastKnownTargetPlayerUuid = null;
			this.lastKnownTargetPlayerRevision = -1L;
				this.lastKnownTargetSeenAt = -1L;
				this.lastKnownTargetSearchUntil = -1L;
				this.lastKnownTargetSearchCopiedExpiryCap = -1L;
			}

			if (validCoordinateDimension && nbt.contains("VillageWarningTargetX") && nbt.contains("VillageWarningTargetY") && nbt.contains("VillageWarningTargetZ")) {
				BlockPos loadedWarningTarget = new BlockPos(
						nbt.getInt("VillageWarningTargetX"),
						nbt.getInt("VillageWarningTargetY"),
						nbt.getInt("VillageWarningTargetZ"));
				UUID loadedWarningGeneration = nbt.containsUuid("VillageWarningInvestigationGeneration")
						? nbt.getUuid("VillageWarningInvestigationGeneration")
						: UUID.randomUUID();
				if (!loadedWarningTarget.equals(this.villageWarningInvestigationTarget)
						|| !java.util.Objects.equals(loadedWarningGeneration, this.villageWarningInvestigationGeneration)) {
					this.villageWarningInvestigationRevision++;
					this.traversalEvidenceRevision++;
				}
				this.villageWarningInvestigationTarget = loadedWarningTarget;
					this.villageWarningInvestigationUntil = nbt.getLong("VillageWarningInvestigationUntil");
					this.villageWarningInvestigationGeneration = loadedWarningGeneration;
				this.villageWarningInvestigationCopiedExpiryCap = nbt.contains("VillageWarningInvestigationCopiedExpiryCap", NbtElement.LONG_TYPE)
						? Math.min(this.villageWarningInvestigationUntil, nbt.getLong("VillageWarningInvestigationCopiedExpiryCap"))
					: -1L;
		} else {
			this.clearVillageWarningInvestigation();
		}

		if (this.huntingPartyInvestigationTarget != null && this.huntingPartyInvestigationUntil >= 0L) {
			restoreTerrainObjectiveWatchdog(
					this.huntingObjectiveWatchdog,
					nbt,
					HUNTING_TERRAIN_WATCHDOG_NBT,
					this.huntingPartyInvestigationUntil,
					true);
		} else {
			this.huntingObjectiveWatchdog.clear();
		}

		if (this.lastKnownTargetPos != null && this.lastKnownTargetSearchUntil >= 0L) {
			restoreTerrainObjectiveWatchdog(
					this.lastKnownObjectiveWatchdog,
					nbt,
					LAST_KNOWN_TERRAIN_WATCHDOG_NBT,
					this.lastKnownTargetSearchUntil,
					false);
		} else {
			this.lastKnownObjectiveWatchdog.clear();
		}

		if (this.villageWarningInvestigationTarget != null && this.villageWarningInvestigationUntil >= 0L) {
			restoreTerrainObjectiveWatchdog(
					this.villageWarningObjectiveWatchdog,
					nbt,
					VILLAGE_WARNING_TERRAIN_WATCHDOG_NBT,
					this.villageWarningInvestigationUntil,
					false);
		} else {
			this.villageWarningObjectiveWatchdog.clear();
		}
		// Legacy saves have no owner stamp: retain their saved watchdog grace without inventing ownership.
		TerrainObjectiveWatchdog recoveryOwner = switch (nbt.getString("TerrainRecoveryObjective")) {
			case "HUNT" -> this.huntingObjectiveWatchdog;
			case "SEARCH" -> this.lastKnownObjectiveWatchdog;
			case "INVESTIGATION" -> this.villageWarningObjectiveWatchdog;
			default -> null;
		};
		if (validCoordinateDimension && recoveryOwner != null && this.isTerrainBreakRecoveryActive()
				&& nbt.contains("TerrainRecoveryObjectiveDeadline", NbtElement.LONG_TYPE)
				&& objectiveDeadline(recoveryOwner) >= 0L
				&& nbt.getLong("TerrainRecoveryObjectiveDeadline") == objectiveDeadline(recoveryOwner)) {
			this.recoveryCreditOwner = recoveryOwner;
			this.recoveryCreditDeadline = objectiveDeadline(recoveryOwner);
			}

		}

		private void stripLegacyZombieAttributeModifiers() {
			EntityAttributeInstance followRange = this.getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE);
			if (followRange != null) {
				followRange.removeModifier(LEGACY_ZOMBIE_RANDOM_SPAWN_BONUS_ID);
			}

			EntityAttributeInstance maxHealth = this.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
			if (maxHealth != null) {
				maxHealth.removeModifier(LEGACY_LEADER_ZOMBIE_BONUS_ID);
			}

			EntityAttributeInstance knockback = this.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE);
			if (knockback != null) {
				knockback.removeModifier(LEGACY_RANDOM_SPAWN_BONUS_ID);
			}

			if (this.getHealth() > this.getMaxHealth()) {
				this.setHealth(this.getMaxHealth());
			}
		}

		private void hideHuntLeaderName() {
		this.setCustomName(null);
		this.setCustomNameVisible(false);
	}

	private void tickPlayerTargetMemory() {
		LivingEntity target = this.getTarget();

		if (target instanceof PlayerEntity player) {
			if (player.isSpectator() || player.isCreative()) {
				this.setTarget(null);
				this.rememberedPlayerTargetUuid = null;
				clearLastKnownTargetSearch();
				return;
			}

			if (!player.isAlive() || player.isRemoved() || player.getWorld() != this.getWorld()) {
				startSearchFromRememberedPlayer();
				this.setTarget(null);
				this.rememberedPlayerTargetUuid = null;
				return;
			}

			if (!canTargetPlayerDuringRaidApproach(player)) {
				this.setTarget(null);
				this.rememberedPlayerTargetUuid = null;
				clearLastKnownTargetSearch();
				return;
			}

			if (!isValidDirectPlayerTarget(player)) {
				startSearchFromRememberedPlayer();
				this.setTarget(null);
				this.rememberedPlayerTargetUuid = null;
				return;
			}

			rememberPlayerTargetIdentity(player);
			this.deactivateLastKnownTargetSearch();

				boolean observed = requiresFreshAssignedPlayerObservation(player)
						? canObserveAssignedPlayer(player)
						: this.getVisibilityCache().canSee(player);
				if (observed && shouldRefreshRememberedEvidenceFor(player)) {
					rememberLastKnownTarget(player);
				}
				if (observed) { this.bodyLanguage.sees(player); }

			if (hasLostPursuit(player, observed)) {
				startSearchFromRememberedPlayer();
				this.setTarget(null);
				this.rememberedPlayerTargetUuid = null;
				return;
			}

			if (!player.getUuid().equals(this.huntingPartyPlayerTargetUuid)
					&& isTooFarFromDirectPlayerTarget(player)
					&& (this.traversalGoal == null || !this.traversalGoal.isCertifiedConfinedBreachFor(player))) {
				startSearchFromRememberedPlayer();
				this.setTarget(null);
				this.rememberedPlayerTargetUuid = null;
			}
			return;
		}

		if (target == null && this.rememberedPlayerTargetUuid != null) {
			startSearchFromRememberedPlayer();
			this.rememberedPlayerTargetUuid = null;
		}

		if (target == null && !this.hasActiveLastKnownTargetSearch()) {
			copyLeaderLastKnownSearch();
		}
	}

	private void tickPriorityTargeting() {
		if (Math.floorMod(this.age + this.getId(), PRIORITY_TARGET_RECHECK_TICKS) != 0) {
			return;
		}

		PlayerEntity assignedHuntPlayer = findAssignedHuntingPlayer();

		if (assignedHuntPlayer != null && canObserveAssignedPlayer(assignedHuntPlayer)) {
			clearPriorityCivilianTarget();
			if (this.getTarget() != assignedHuntPlayer) {
				this.setTarget(assignedHuntPlayer);
			}
			return;
		}

		PlayerEntity player = findVisiblePriorityPlayer();

		if (player != null) {
			clearPriorityCivilianTarget();
			if (this.getTarget() != player) {
				this.setTarget(player);
			}
			return;
		}

		LivingEntity currentTarget = this.getTarget();

		if (currentTarget instanceof PlayerEntity) {
			return;
		}

		if (currentTarget instanceof GolemEntity && currentTarget.isAlive() && canTargetGolemRetaliation(currentTarget)) {
			return;
		}

		if (isPriorityCivilian(currentTarget)) {
			if (currentTarget.isAlive() && this.canTargetInvestigationPriority(currentTarget)) {
				commitPriorityCivilianTarget(currentTarget);
				return;
			}
		}

		LivingEntity committedCivilian = findCommittedPriorityCivilian();

		if (committedCivilian != null && this.canTargetInvestigationPriority(committedCivilian)) {
			if (this.getTarget() != committedCivilian) {
				this.setTarget(committedCivilian);
			}
			commitPriorityCivilianTarget(committedCivilian);
			return;
		}

		LivingEntity civilian = findClosestPriorityCivilian();

		if (civilian != null) {
			this.setTarget(civilian);
			commitPriorityCivilianTarget(civilian);
			return;
		}

		LivingEntity hostileGolem = findClosestHostileGolem();

		if (hostileGolem != null) {
			this.setTarget(hostileGolem);
		}
	}

	private PlayerEntity findVisiblePriorityPlayer() {
		double noticeRange = getPlayerNoticeRange();
		PlayerEntity closestVisible = null;
		double closestVisibleDistance = noticeRange * noticeRange;
		PlayerEntity closestRunning = null;
		double closestRunningDistance = Double.POSITIVE_INFINITY;
		List<PlayerEntity> hiddenPathCandidates = new ArrayList<>();

		for (PlayerEntity player : this.getWorld().getPlayers()) {
			if (!canTrackLiveTarget(player) || !canTargetPlayerDuringRaidApproach(player)) {
				continue;
			}

			double adjustedNoticeRange = player.isSneaking() ? noticeRange * SNEAKING_NOTICE_MULTIPLIER : noticeRange;
			double distance = this.squaredDistanceTo(player);

			if (distance > adjustedNoticeRange * adjustedNoticeRange) {
				continue;
			}

			if (this.getVisibilityCache().canSee(player)) {
				if (distance <= closestVisibleDistance) {
					closestVisible = player;
					closestVisibleDistance = distance;
				}
				continue;
			}

			// A skilled Named can hear a nearby, unsneaking runner even behind a
			// wall that vanilla cannot path through yet. Otherwise the hidden
			// candidate's COMPLETE-path admission denies the AI any pursuit
			// objective, so its certified dig/build/bridge recovery never starts.
			// Preserve visible priority and the old rotating path probe for quiet
				// players. A *nearby* standing canopy player can still rustle real
				// leaves despite LOS blocked by foliage; this cue does not grant
				// all-range vision through walls or change any terrain permissions.
			if (this.getArchetype() == CrossedArchetype.NAMED_CREW
						&& (CrossedPursuitSafetyPolicy.canHearHiddenNamedRunner(
								player.isSneaking(), player.isSprinting(), distance, noticeRange)
							|| CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
								player.isSneaking(),
								this.getWorld().getBlockState(player.getBlockPos().down()).isIn(BlockTags.LEAVES),
								player.getY() - this.getY(), distance, noticeRange))
						&& distance < closestRunningDistance) {
				closestRunning = player;
				closestRunningDistance = distance;
			}

			hiddenPathCandidates.add(player);
		}

		if (closestVisible != null) {
			return closestVisible;
		}
		if (closestRunning != null) {
			return closestRunning;
		}

		long worldTime = this.getWorld().getTime();

		if (!hiddenPathCandidates.isEmpty() && worldTime >= this.nextPriorityPlayerPathCheckTick) {
			this.nextPriorityPlayerPathCheckTick = worldTime + PRIORITY_PLAYER_PATH_RECHECK_TICKS + Math.floorMod(this.getId(), 20);
			// Start with the nearest candidate, then rotate by stable identity so
			// distance changes cannot repeatedly select the same unreachable player.
			PlayerEntity candidate;
			if (this.lastHiddenPlayerPathCandidateUuid == null) {
				candidate = hiddenPathCandidates.stream()
						.min(Comparator.comparingDouble((PlayerEntity player) -> this.squaredDistanceTo(player))
								.thenComparing(PlayerEntity::getUuid))
						.orElseThrow();
			} else {
				hiddenPathCandidates.sort(Comparator.comparing(PlayerEntity::getUuid));
				candidate = hiddenPathCandidates.get(0);
				for (PlayerEntity player : hiddenPathCandidates) {
					if (player.getUuid().compareTo(this.lastHiddenPlayerPathCandidateUuid) > 0) {
						candidate = player;
						break;
					}
				}
			}
			this.lastHiddenPlayerPathCandidateUuid = candidate.getUuid();
			return canPathTo(candidate) ? candidate : null;
		}

		return null;
	}


	private LivingEntity findClosestPriorityCivilian() {
		double range = this.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE);
		LivingEntity villager = findClosestPriorityTarget(VillagerEntity.class, range, this::canTargetInvestigationPriority);

		if (villager != null) {
			return villager;
		}

		return findClosestPriorityTarget(WanderingTraderEntity.class, range, this::canTargetInvestigationPriority);
	}

	private LivingEntity findClosestHostileGolem() {
		double range = Math.min(this.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE), GOLEM_RETALIATION_RADIUS);
		return findClosestPriorityTarget(GolemEntity.class, range, this::canTargetGolemRetaliation);
	}

	private <T extends LivingEntity> T findClosestPriorityTarget(Class<T> targetClass, double range, Predicate<T> predicate) {
		Box box = this.getBoundingBox().expand(range, 6.0D, range);
		T closest = null;
		double closestDistance = range * range;

		for (T candidate : this.getWorld().getEntitiesByClass(targetClass, box, predicate::test)) {
			if (!candidate.isAlive() || candidate instanceof Crossed) {
				continue;
			}

			double distance = this.squaredDistanceTo(candidate);

			if (distance <= closestDistance && (this.getVisibilityCache().canSee(candidate) || distance <= HUNTING_DIRECT_THREAT_DISTANCE_SQUARED)) {
				closest = candidate;
				closestDistance = distance;
			}
		}

		return closest;
	}

	/** Near enough and loud enough to be noticed by whoever has a clear sight of them. */
	boolean wouldNotice(PlayerEntity player) {
		double range = getPlayerNoticeRange() * (player.isSneaking() ? SNEAKING_NOTICE_MULTIPLIER : 1.0D);
		return this.squaredDistanceTo(player) <= range * range && canTrackLiveTarget(player) && canTargetPlayerDuringRaidApproach(player);
	}

	/** With their face against it they have seen that player in there: from now on it is like any other sighting. */
	void seeThroughWindow(PlayerEntity player) {
		rememberPlayerTargetIdentity(player);
		rememberLastKnownTarget(player);
		setTarget(player);
	}

	private double getPlayerNoticeRange() {
		double noticeRange = this.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE) * getCampActivity().attention();

		if (this.isTravelingToHuntingGoal()) {
			double huntingTravelRange = this.isHuntLeader() ? HUNTING_LEADER_TRAVEL_PLAYER_NOTICE_RANGE : HUNTING_TRAVEL_PLAYER_NOTICE_RANGE;
			noticeRange = Math.min(noticeRange, huntingTravelRange);
		}

		return noticeRange;
	}

	private boolean canPathTo(LivingEntity target) {
		var path = com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(this, target, 1);
		return CrossedNavigationHelper.isPathUsableForMelee(this, path, target);
	}

	private void rememberPlayerTargetIdentity(PlayerEntity player) {
		UUID uuid = player.getUuid();
		if (!uuid.equals(this.rememberedPlayerTargetUuid)) {
			this.rememberedPlayerTargetRevision++;
			this.rememberedPlayerTargetUuid = uuid;
		}
	}

	private boolean hasRememberedEvidenceFor(PlayerEntity player) {
		return evidenceMatchesPlayerGeneration(player.getUuid(), this.rememberedPlayerTargetRevision,
				this.lastKnownTargetPos, this.lastKnownTargetPlayerUuid, this.lastKnownTargetPlayerRevision);
	}

	private boolean shouldRefreshRememberedEvidenceFor(PlayerEntity player) {
		return shouldRefreshPlayerEvidence(this.age, player.getUuid(), this.rememberedPlayerTargetRevision,
				this.lastKnownTargetPos, this.lastKnownTargetPlayerUuid, this.lastKnownTargetPlayerRevision);
	}

	static boolean shouldRefreshPlayerEvidence(int age, UUID playerUuid, long playerRevision,
			BlockPos evidencePos, UUID evidencePlayerUuid, long evidencePlayerRevision) {
		return !evidenceMatchesPlayerGeneration(playerUuid, playerRevision, evidencePos,
				evidencePlayerUuid, evidencePlayerRevision)
				|| Math.floorMod(age, LAST_KNOWN_TARGET_MEMORY_INTERVAL_TICKS) == 0;
	}

	private static boolean evidenceMatchesPlayerGeneration(UUID playerUuid, long playerRevision,
			BlockPos evidencePos, UUID evidencePlayerUuid, long evidencePlayerRevision) {
		return evidencePos != null && playerUuid != null && playerUuid.equals(evidencePlayerUuid)
				&& evidencePlayerRevision == playerRevision;
	}

	private void rememberLastKnownTarget(PlayerEntity player) {
		validateCoordinateObjectiveDimension();
		this.lastKnownTargetPos = player.getBlockPos().toImmutable();
		this.lastKnownTargetPlayerUuid = player.getUuid();
		this.lastKnownTargetPlayerRevision = this.rememberedPlayerTargetRevision;
		this.lastKnownTargetSeenAt = this.getWorld().getTime();
	}

	private void tickAssignedHuntingPlayer() {
		PlayerEntity assigned = findAssignedHuntingPlayer();

		if (assigned == null) {
			return;
		}
		if (!canObserveAssignedPlayer(assigned)) {
			if (this.getTarget() == assigned
					&& (this.traversalGoal == null || !this.traversalGoal.isCertifiedConfinedBreachFor(assigned))) {
				this.setTarget(null);
				startSearchFromRememberedPlayer();
			}
			return;
		}

		if (this.getTarget() != assigned) {
			this.setTarget(assigned);
		}

		rememberPlayerTargetIdentity(assigned);

		if (shouldRefreshRememberedEvidenceFor(assigned)) {
			rememberLastKnownTarget(assigned);
		}
	}

	private PlayerEntity findAssignedHuntingPlayer() {
		if (this.huntingPartyPlayerTargetUuid == null
				|| this.activeRaidId != null
				|| !this.hasActiveHuntingPartyInvestigation()
				|| !(this.getWorld() instanceof ServerWorld serverWorld)) {
			return null;
		}

		Entity entity = serverWorld.getEntity(this.huntingPartyPlayerTargetUuid);
		return entity instanceof PlayerEntity player && isValidDirectPlayerTarget(player) ? player : null;
	}

	private boolean canObserveAssignedPlayer(PlayerEntity player) {
		UUID assignment = this.huntingPartyPlayerTargetUuid;
		if (this.activeRaidId != null
				|| assignment == null
				|| player == null
				|| !assignment.equals(player.getUuid())
				|| !isValidLiveTarget(player)) {
			invalidateAssignedPlayerObservation();
			return false;
		}

		World world = this.getWorld();
		long now = world.getTime();
		double mobX = this.getX();
		double mobY = this.getY();
		double mobZ = this.getZ();
		double mobEyeY = this.getEyeY();
		double playerX = player.getX();
		double playerY = player.getY();
		double playerZ = player.getZ();
		double playerEyeY = player.getEyeY();
		if (this.assignedPlayerObservationPlayer == player
				&& assignment.equals(this.assignedPlayerObservationUuid)
				&& this.assignedPlayerObservationWorld == world
				&& this.assignedPlayerObservationTick == now
				&& this.assignedPlayerObservationRevision == this.huntingPartyPlayerTargetRevision
				&& sameObservationCoordinate(this.assignedPlayerObservationMobX, mobX)
				&& sameObservationCoordinate(this.assignedPlayerObservationMobY, mobY)
				&& sameObservationCoordinate(this.assignedPlayerObservationMobZ, mobZ)
				&& sameObservationCoordinate(this.assignedPlayerObservationMobEyeY, mobEyeY)
				&& sameObservationCoordinate(this.assignedPlayerObservationPlayerX, playerX)
				&& sameObservationCoordinate(this.assignedPlayerObservationPlayerY, playerY)
				&& sameObservationCoordinate(this.assignedPlayerObservationPlayerZ, playerZ)
				&& sameObservationCoordinate(this.assignedPlayerObservationPlayerEyeY, playerEyeY)) {
			return this.assignedPlayerObservationResult;
		}

		boolean observed = this.squaredDistanceTo(player) <= HUNTING_DIRECT_THREAT_DISTANCE_SQUARED
				&& this.canSee(player);
		this.assignedPlayerObservationPlayer = player;
		this.assignedPlayerObservationUuid = assignment;
		this.assignedPlayerObservationWorld = world;
		this.assignedPlayerObservationTick = now;
		this.assignedPlayerObservationRevision = this.huntingPartyPlayerTargetRevision;
		this.assignedPlayerObservationMobX = mobX;
		this.assignedPlayerObservationMobY = mobY;
		this.assignedPlayerObservationMobZ = mobZ;
		this.assignedPlayerObservationMobEyeY = mobEyeY;
		this.assignedPlayerObservationPlayerX = playerX;
		this.assignedPlayerObservationPlayerY = playerY;
		this.assignedPlayerObservationPlayerZ = playerZ;
		this.assignedPlayerObservationPlayerEyeY = playerEyeY;
		this.assignedPlayerObservationResult = observed;
		return observed;
	}

	private void setHuntingPartyPlayerTargetUuid(UUID playerUuid) {
		if (java.util.Objects.equals(this.huntingPartyPlayerTargetUuid, playerUuid)) {
			return;
		}
		this.huntingPartyPlayerTargetUuid = playerUuid;
		this.huntingPartyPlayerTargetRevision++;
		invalidateAssignedPlayerObservation();
	}

	private void invalidateAssignedPlayerObservation() {
		this.assignedPlayerObservationPlayer = null;
		this.assignedPlayerObservationUuid = null;
		this.assignedPlayerObservationWorld = null;
		this.assignedPlayerObservationTick = Long.MIN_VALUE;
		this.assignedPlayerObservationRevision = Long.MIN_VALUE;
		this.assignedPlayerObservationResult = false;
	}

	private static boolean sameObservationCoordinate(double cached, double current) {
		return Double.doubleToLongBits(cached) == Double.doubleToLongBits(current);
	}

	private void startSearchFromRememberedPlayer() {
		if (this.lastKnownTargetPos != null && this.lastKnownTargetSeenAt >= 0L
				&& this.rememberedPlayerTargetUuid != null
				&& this.rememberedPlayerTargetUuid.equals(this.lastKnownTargetPlayerUuid)
				&& this.rememberedPlayerTargetRevision == this.lastKnownTargetPlayerRevision) {
			startLastKnownTargetSearch(this.lastKnownTargetPos, true);
		}
	}

	private void copyLeaderLastKnownSearch() {
		Crossed leader = this.getHuntingPartyLeader();

		if (leader != null && leader.hasActiveLastKnownTargetSearch() && leader.getLastKnownTargetPos() != null) {
			copyLastKnownTargetSearchFrom(leader);
		}
	}

	private boolean isValidDirectPlayerTarget(PlayerEntity player) {
		return isValidLiveTarget(player);
	}

	/** Out of sight, with no way there and nothing to do about it: after a while they go and look where they saw them last instead of standing there. */
	private boolean hasLostPursuit(PlayerEntity player, boolean observed) {
		if (observed || isTerrainAccessActive() || this.traversalGoal != null && this.traversalGoal.knowsWay() || !player.getUuid().equals(this.pursuedPlayerUuid)
				|| this.pursuitStand == null || !this.pursuitStand.isInRange(this.getPos(), PURSUIT_STAND_RADIUS)) {
			this.pursuedPlayerUuid = player.getUuid();
			this.pursuitStand = this.getPos();
			this.pursuitStandSince = this.age;
			return false;
		}
		if (this.age - this.pursuitStandSince < PURSUIT_PATIENCE_TICKS) { return false; }
		this.pursuitStand = null;
		this.givenUpPlayerUuid = player.getUuid();
		this.givenUpUntil = this.age + PURSUIT_GIVEN_UP_TICKS;
		return true;
	}

	/** Others may still see the player. Whoever has just given up takes them over again only once they see them too; own senses are not affected. */
	public boolean hasGivenUpOn(LivingEntity target) {
		return target != null && this.age < this.givenUpUntil && target.getUuid().equals(this.givenUpPlayerUuid)
				&& !this.getVisibilityCache().canSee(target);
	}

	private boolean isTooFarFromDirectPlayerTarget(PlayerEntity player) {
		double followRange = this.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE);
		double maxDistance = Math.max(followRange + 16.0D, followRange * LOST_TARGET_FORGET_DISTANCE_MULTIPLIER);
		return this.squaredDistanceTo(player) > maxDistance * maxDistance;
	}

	private int getLastKnownSearchDurationTicks() {
		if (this.isHuntLeader()) {
			return this.getRandom().nextBetween(1200, 2400);
		}

		int min = getMinLastKnownSearchTicks();
		int max = Math.max(min, getMaxLastKnownSearchTicks());
		return this.getRandom().nextBetween(min, max);
	}

	private void applyHuntLeaderStats(boolean extremePressure) {
		if (this.huntLeaderStatsApplied) {
			return;
		}

			boolean earlyLeader = this.getArchetype() == CrossedArchetype.SCATTERED;
			addAttributeBase(EntityAttributes.GENERIC_MAX_HEALTH, earlyLeader ? 4.0D : extremePressure ? 12.0D : 8.0D);
			addAttributeBase(EntityAttributes.GENERIC_ARMOR, earlyLeader ? 0.0D : extremePressure ? 3.0D : 2.0D);
		addAttributeBase(EntityAttributes.GENERIC_ARMOR_TOUGHNESS, extremePressure ? 1.5D : 1.0D);
		addAttributeBase(EntityAttributes.GENERIC_FOLLOW_RANGE, 8.0D);
		addAttributeBase(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, extremePressure ? 0.12D : 0.08D);
		this.setHealth((float) this.getAttributeValue(EntityAttributes.GENERIC_MAX_HEALTH));
		this.huntLeaderStatsApplied = true;
	}

	private void addAttributeBase(net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> attribute, double amount) {
		EntityAttributeInstance instance = this.getAttributeInstance(attribute);

		if (instance != null) {
			instance.setBaseValue(instance.getBaseValue() + amount);
		}
	}

	private void setAttributeBaseAtMost(net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> attribute, double value) {
		EntityAttributeInstance instance = this.getAttributeInstance(attribute);

		if (instance != null && instance.getBaseValue() > value) {
			instance.setBaseValue(value);
		}
	}

	private void equipHuntLeaderGear(Random random, boolean extremePressure) {
			if (this.getArchetype() == CrossedArchetype.SCATTERED) {
				this.equipStack(EquipmentSlot.MAINHAND, damagedStack(Items.WOODEN_SWORD, random));
				this.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0.02F);
				this.equipStack(EquipmentSlot.HEAD, damagedStack(Items.LEATHER_HELMET, random));
				this.setEquipmentDropChance(EquipmentSlot.HEAD, 0.02F);
				return;
			}
			if (this.getArchetype() == CrossedArchetype.PACK) {
				this.equipStack(EquipmentSlot.MAINHAND, damagedStack(Items.STONE_SWORD, random));
				this.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0.02F);
				this.equipStack(EquipmentSlot.HEAD, damagedStack(Items.LEATHER_HELMET, random));
				this.setEquipmentDropChance(EquipmentSlot.HEAD, 0.02F);
				return;
			}
			if (extremePressure && this.getArchetype() == CrossedArchetype.NAMED_CREW) {
			equipMainHand(
					random,
					0.012F,
					gear(Items.IRON_SWORD, 0.24F),
					gear(Items.IRON_AXE, 0.52F),
					gear(Items.DIAMOND_SWORD, 0.72F),
					gear(Items.DIAMOND_AXE, 0.92F));
			equipIronArmor(random, 0.78F, 0.72F, 0.62F, 0.66F, 0.008F);
			equipDiamondArmor(random, 0.10F, 0.08F, 0.06F, 0.07F, 0.005F);
		} else {
			equipMainHand(
					random,
					0.014F,
					gear(Items.IRON_SWORD, 0.36F),
					gear(Items.IRON_AXE, 0.90F));
			equipIronArmor(random, 0.64F, 0.56F, 0.46F, 0.50F, 0.010F);
			equipChainArmor(random, 0.20F, 0.16F, 0.14F, 0.16F, 0.012F);
		}

			equipHuntLeaderMarker(random);
	}

	protected boolean carriesLeaderBanner() {
		return true;
	}

	private void equipHuntLeaderMarker(Random random) {
		this.equipStack(EquipmentSlot.HEAD, damagedStack(Items.GOLDEN_HELMET, random));
		this.setEquipmentDropChance(EquipmentSlot.HEAD, 0.004F);

		if (carriesLeaderBanner()) {
			ItemStack banner = new ItemStack(Items.RED_BANNER);
			this.equipStack(EquipmentSlot.OFFHAND, banner);
			this.setEquipmentDropChance(EquipmentSlot.OFFHAND, 0.0F);
		}
		// TODO: Add a dedicated leader texture or decorated shield when the renderer gets more variants.
	}

	private static CrossedRole readRole(String value) {
		try {
			return value == null || value.isBlank() ? CrossedRole.NORMAL : CrossedRole.valueOf(value);
		} catch (IllegalArgumentException ignored) {
			return CrossedRole.NORMAL;
		}
	}

	private static CrewRole readCrewRole(String value) {
		try {
			return value == null || value.isBlank() ? CrewRole.NORMAL : CrewRole.valueOf(value);
		} catch (IllegalArgumentException ignored) {
			return CrewRole.NORMAL;
		}
	}

	private void configureNavigation() {
		EntityNavigation navigation = this.getNavigation();

		if (navigation instanceof MobNavigation mobNavigation) {
			mobNavigation.setCanPathThroughDoors(canOpenCrossedDoors() && PressureSettings.canOpenWoodDoors());
			mobNavigation.setCanEnterOpenDoors(true);
			mobNavigation.setCanSwim(true);
		}

		this.setPathfindingPenalty(PathNodeType.DOOR_OPEN, 0.0F);
		this.setPathfindingPenalty(PathNodeType.WALKABLE_DOOR, 0.0F);
		this.setPathfindingPenalty(
				PathNodeType.DOOR_WOOD_CLOSED,
				canOpenCrossedDoors() && PressureSettings.canOpenWoodDoors() ? 0.0F : -1.0F);
		this.setPathfindingPenalty(PathNodeType.WATER, WATER_PENALTY);
		this.setPathfindingPenalty(PathNodeType.WATER_BORDER, WATER_BORDER_PENALTY);
		this.setPathfindingPenalty(PathNodeType.DANGER_FIRE, 12.0F);
		this.setPathfindingPenalty(PathNodeType.DAMAGE_FIRE, 16.0F);
		this.setPathfindingPenalty(PathNodeType.DANGER_OTHER, 10.0F);
		this.setPathfindingPenalty(PathNodeType.DAMAGE_OTHER, 16.0F);
		this.setPathfindingPenalty(PathNodeType.DANGER_POWDER_SNOW, 10.0F);
		this.setPathfindingPenalty(PathNodeType.POWDER_SNOW, 12.0F);
		this.setPathfindingPenalty(PathNodeType.DANGER_TRAPDOOR, 8.0F);
	}

	private void commitPriorityCivilianTarget(LivingEntity target) {
		if (!isPriorityCivilian(target)) {
			return;
		}

		this.priorityCivilianTargetUuid = target.getUuid();
		this.priorityCivilianTargetPos = target.getBlockPos().toImmutable();
		this.priorityCivilianTargetUntil = this.getWorld().getTime() + PRIORITY_CIVILIAN_COMMITMENT_TICKS;
	}

	private LivingEntity findCommittedPriorityCivilian() {
		if (!hasActivePriorityCivilianCommitment() || !(this.getWorld() instanceof ServerWorld serverWorld)) {
			return null;
		}

		Entity entity = serverWorld.getEntity(this.priorityCivilianTargetUuid);

		if (entity instanceof LivingEntity livingEntity && isPriorityCivilian(livingEntity)) {
			if (!livingEntity.isAlive() || livingEntity.isRemoved()) {
				clearPriorityCivilianTarget();
				return null;
			}

			this.priorityCivilianTargetPos = livingEntity.getBlockPos().toImmutable();
			return livingEntity;
		}

		return null;
	}

	private boolean hasActivePriorityCivilianCommitment() {
		if (this.priorityCivilianTargetUuid == null || this.priorityCivilianTargetPos == null) {
			return false;
		}

		if (this.getWorld().getTime() > this.priorityCivilianTargetUntil
				|| this.squaredDistanceTo(
						this.priorityCivilianTargetPos.getX() + 0.5D,
						this.priorityCivilianTargetPos.getY(),
						this.priorityCivilianTargetPos.getZ() + 0.5D) > getPriorityCivilianCommitmentDistanceSquared()) {
			clearPriorityCivilianTarget();
			return false;
		}

		return true;
	}

	private double getPriorityCivilianCommitmentDistanceSquared() {
		double followRange = this.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE);
		double maxDistance = Math.max(followRange + 16.0D, followRange * 2.0D);
		return maxDistance * maxDistance;
	}

	private void clearPriorityCivilianTarget() {
		this.priorityCivilianTargetUuid = null;
		this.priorityCivilianTargetPos = null;
		this.priorityCivilianTargetUntil = -1L;
	}

	static boolean isPriorityCivilian(LivingEntity target) {
		return target instanceof VillagerEntity || target instanceof WanderingTraderEntity;
	}

	private boolean canTargetInvestigationPriority(LivingEntity target) {
		if (target instanceof Crossed) {
			return false;
		}

		if (this.hasActiveLastKnownTargetSearch()) {
			double distractedDistance = this.hasChaoticOrBrokenCohesion() ? 196.0D : HUNTING_DIRECT_THREAT_DISTANCE_SQUARED;
			return this.squaredDistanceTo(target) <= distractedDistance;
		}

		if (this.marching || RaidDestruction.fighting(this)) { return this.squaredDistanceTo(target) <= HUNTING_DIRECT_THREAT_DISTANCE_SQUARED; }

		if (!this.isTravelingToHuntingGoal()) {
			return true;
		}

		return this.isNearHuntingPartyInvestigationTarget(target, HUNTING_GOAL_ENTITY_RADIUS_SQUARED)
				|| this.isDirectHuntingPathBlocker(target)
				|| this.squaredDistanceTo(target) <= (this.hasChaoticOrBrokenCohesion() ? 196.0D : HUNTING_DIRECT_THREAT_DISTANCE_SQUARED);
	}

	private boolean canTargetGolem(LivingEntity target) {
		if (target instanceof Crossed) {
			return false;
		}

		if (canTargetGolemRetaliation(target)) {
			return true;
		}

		if (this.marching || this.hasActiveLastKnownTargetSearch()) {
			return false;
		}

		if (this.isTravelingToHuntingGoal()) {
			return this.isNearHuntingPartyInvestigationTarget(target, HUNTING_GOAL_ENTITY_RADIUS_SQUARED)
					|| this.isDirectHuntingPathBlocker(target);
		}

		return this.squaredDistanceTo(target) <= 144.0D;
	}

	private boolean canTargetGolemRetaliation(LivingEntity target) {
		return this.squaredDistanceTo(target) <= HUNTING_DIRECT_THREAT_DISTANCE_SQUARED
				|| this.getAttacker() == target
				|| target instanceof MobEntity mobTarget && mobTarget.getTarget() instanceof Crossed
				|| isGolemThreateningNearbyCrossedThrottled(target);
	}

	private boolean isGolemThreateningNearbyCrossedThrottled(LivingEntity target) {
		long worldTime = this.getWorld().getTime();
		UUID targetUuid = target.getUuid();

		if (targetUuid.equals(this.cachedThreateningGolemUuid) && worldTime < this.nextGolemThreatScanTick) {
			return this.cachedThreateningGolemResult;
		}

		if (worldTime < this.nextGolemThreatScanTick) {
			return false;
		}

		this.nextGolemThreatScanTick = worldTime + GOLEM_THREAT_SCAN_RECHECK_TICKS + Math.floorMod(this.getId(), 20);
		this.cachedThreateningGolemUuid = targetUuid;
		this.cachedThreateningGolemResult = isGolemThreateningNearbyCrossed(target);
		return this.cachedThreateningGolemResult;
	}

	private boolean isGolemThreateningNearbyCrossed(LivingEntity target) {
		Box box = target.getBoundingBox().expand(GOLEM_RETALIATION_RADIUS, 6.0D, GOLEM_RETALIATION_RADIUS);

		for (Crossed crossed : this.getWorld().getEntitiesByClass(Crossed.class, box, Crossed::isAlive)) {
			if (crossed == this) {
				continue;
			}

			if (crossed.squaredDistanceTo(target) <= GOLEM_RETALIATION_RADIUS_SQUARED
					&& (crossed.getAttacker() == target || target instanceof MobEntity mobTarget && mobTarget.getTarget() == crossed)) {
				return true;
			}
		}

		return false;
	}

	public static boolean isAnimalTarget(LivingEntity target) {
		return target instanceof PassiveEntity && !isPriorityCivilian(target)
				|| target instanceof WaterCreatureEntity;
	}

	boolean defendingAgainstAnimal(LivingEntity target) {
		return this.getAttacker() == target && this.age - this.getLastAttackedTime() < 100;
	}

	private boolean canHuntForFood(LivingEntity prey) {
		return !this.withdrawing && !this.marching && !this.settled && !busyInCamp() && this.activeRaidId == null
				&& !prey.isBaby() && prey.getType().isIn(FOOD_PREY)
				&& this.getWorld().getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_LOOT)
				&& PopulationDirector.needsMeat(this);
	}

	/** An animal worth hunting for its meat. */
	public static boolean isPrey(LivingEntity animal) { return animal.isAlive() && !animal.isBaby() && animal.getType().isIn(FOOD_PREY); }

	/** Has given up on this one for a while. */
	public boolean hasForgone(LivingEntity animal) { return this.forgonePrey.getOrDefault(animal.getUuid(), 0) > this.age; }

	/** A death invalidates getTarget(); only the raw target of the existing hunt can yield food. */
	public boolean isFoodKill(LivingEntity victim) {
		return super.getTarget() == victim && !defendingAgainstAnimal(victim) && canHuntForFood(victim);
	}

	private boolean canTargetPassive(LivingEntity target) {
		if (isAnimalTarget(target) && !canHuntForFood(target)) { return false; }
		LivingEntity currentTarget = this.getTarget();

		// Nobody gets up from the fire for a chicken.
		if (busyInCamp()
				|| this.marching
				|| this.settled
				|| currentTarget instanceof PlayerEntity
				|| currentTarget instanceof GolemEntity
				|| isPriorityCivilian(currentTarget)
				|| hasActivePriorityCivilianCommitment()
				|| this.forgonePrey.getOrDefault(target.getUuid(), 0) > this.age
				|| target instanceof Crossed) {
			return false;
		}

		if (this.hasActiveLastKnownTargetSearch() && !this.hasChaoticOrBrokenCohesion()) {
			return false;
		}

		if (!this.isTravelingToHuntingGoal()) {
			return true;
		}

		if (this.hasChaoticOrBrokenCohesion()) {
			return this.squaredDistanceTo(target) <= 196.0D;
		}

		return this.isDirectHuntingPathBlocker(target);
	}

	private boolean isNearHuntingPartyInvestigationTarget(LivingEntity entity, double distanceSquared) {
		if (this.huntingPartyInvestigationTarget == null) {
			return false;
		}

		double dx = entity.getX() - (this.huntingPartyInvestigationTarget.getX() + 0.5D);
		double dy = entity.getY() - this.huntingPartyInvestigationTarget.getY();
		double dz = entity.getZ() - (this.huntingPartyInvestigationTarget.getZ() + 0.5D);
		return dx * dx + dy * dy + dz * dz <= distanceSquared;
	}

	private boolean isDirectHuntingPathBlocker(LivingEntity target) {
		if (this.huntingPartyInvestigationTarget == null || this.squaredDistanceTo(target) > HUNTING_PATH_BLOCK_DISTANCE_SQUARED) {
			return false;
		}

		double goalDx = this.huntingPartyInvestigationTarget.getX() + 0.5D - this.getX();
		double goalDz = this.huntingPartyInvestigationTarget.getZ() + 0.5D - this.getZ();
		double goalLengthSquared = goalDx * goalDx + goalDz * goalDz;

		if (goalLengthSquared < 1.0D) {
			return true;
		}

		double targetDx = target.getX() - this.getX();
		double targetDz = target.getZ() - this.getZ();
		double projection = (targetDx * goalDx + targetDz * goalDz) / goalLengthSquared;

		if (projection < 0.0D || projection > 0.20D) {
			return false;
		}

		double closestX = goalDx * projection;
		double closestZ = goalDz * projection;
		double lateralDx = targetDx - closestX;
		double lateralDz = targetDz - closestZ;
		return lateralDx * lateralDx + lateralDz * lateralDz <= HUNTING_PATH_BLOCK_WIDTH_SQUARED;
	}

	protected void equipMainHand(Random random, WeightedGear... gear) {
		equipMainHand(random, 0.04F, gear);
	}

	protected void equipMainHand(Random random, float dropChance, WeightedGear... gear) {
		Item item = chooseGear(random, gear);

		if (item != null) {
			this.equipStack(EquipmentSlot.MAINHAND, damagedStack(item, random));
			this.setEquipmentDropChance(EquipmentSlot.MAINHAND, dropChance);
		}
	}

	protected void equipOffHand(Random random, Item item, float chance, float dropChance) {
		if (random.nextFloat() < chance) {
			this.equipStack(EquipmentSlot.OFFHAND, damagedStack(item, random));
			this.setEquipmentDropChance(EquipmentSlot.OFFHAND, dropChance);
		}
	}

	protected void equipArmorPiece(Random random, EquipmentSlot slot, Item item, float chance, float dropChance) {
		if (random.nextFloat() < chance) {
			this.equipStack(slot, damagedStack(item, random));
			this.setEquipmentDropChance(slot, dropChance);
		}
	}

	protected void equipRandomLeatherArmor(Random random, float chance) {
		equipRandomArmor(random, chance, Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS, 0.04F);
	}

	protected void equipRandomChainArmor(Random random, float chance) {
		equipRandomArmor(random, chance, Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS, 0.04F);
	}

	protected void equipRandomIronArmor(Random random, float chance) {
		equipRandomArmor(random, chance, Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, 0.035F);
	}

	protected void equipLeatherArmor(Random random, float helmetChance, float chestChance, float leggingsChance, float bootsChance, float dropChance) {
		equipArmorSet(random, helmetChance, chestChance, leggingsChance, bootsChance, dropChance,
				Items.LEATHER_HELMET,
				Items.LEATHER_CHESTPLATE,
				Items.LEATHER_LEGGINGS,
				Items.LEATHER_BOOTS);
	}

	protected void equipChainArmor(Random random, float helmetChance, float chestChance, float leggingsChance, float bootsChance, float dropChance) {
		equipArmorSet(random, helmetChance, chestChance, leggingsChance, bootsChance, dropChance,
				Items.CHAINMAIL_HELMET,
				Items.CHAINMAIL_CHESTPLATE,
				Items.CHAINMAIL_LEGGINGS,
				Items.CHAINMAIL_BOOTS);
	}

	protected void equipIronArmor(Random random, float helmetChance, float chestChance, float leggingsChance, float bootsChance, float dropChance) {
		equipArmorSet(random, helmetChance, chestChance, leggingsChance, bootsChance, dropChance,
				Items.IRON_HELMET,
				Items.IRON_CHESTPLATE,
				Items.IRON_LEGGINGS,
				Items.IRON_BOOTS);
	}

	protected void equipDiamondArmor(Random random, float helmetChance, float chestChance, float leggingsChance, float bootsChance, float dropChance) {
		equipArmorSet(random, helmetChance, chestChance, leggingsChance, bootsChance, dropChance,
				Items.DIAMOND_HELMET,
				Items.DIAMOND_CHESTPLATE,
				Items.DIAMOND_LEGGINGS,
				Items.DIAMOND_BOOTS);
	}

	private void equipRandomArmor(Random random, float chance, Item helmet, Item chestplate, Item leggings, Item boots, float dropChance) {
		if (random.nextFloat() >= chance) {
			return;
		}

		EquipmentSlot slot = switch (random.nextInt(4)) {
			case 0 -> EquipmentSlot.HEAD;
			case 1 -> EquipmentSlot.CHEST;
			case 2 -> EquipmentSlot.LEGS;
			default -> EquipmentSlot.FEET;
		};
		Item item = switch (slot) {
			case HEAD -> helmet;
			case CHEST -> chestplate;
			case LEGS -> leggings;
			case FEET -> boots;
			default -> helmet;
		};

		this.equipStack(slot, damagedStack(item, random));
		this.setEquipmentDropChance(slot, dropChance);
	}

	private void equipArmorSet(
			Random random,
			float helmetChance,
			float chestChance,
			float leggingsChance,
			float bootsChance,
			float dropChance,
			Item helmet,
			Item chestplate,
			Item leggings,
			Item boots) {
		equipArmorPiece(random, EquipmentSlot.HEAD, helmet, helmetChance, dropChance);
		equipArmorPiece(random, EquipmentSlot.CHEST, chestplate, chestChance, dropChance);
		equipArmorPiece(random, EquipmentSlot.LEGS, leggings, leggingsChance, dropChance);
		equipArmorPiece(random, EquipmentSlot.FEET, boots, bootsChance, dropChance);
	}

	protected static WeightedGear gear(Item item, float cumulativeChance) {
		return new WeightedGear(item, cumulativeChance);
	}

	protected static ItemStack damagedStack(Item item, Random random) {
		ItemStack stack = new ItemStack(item);

		if (stack.isDamageable()) {
			int maxDamage = stack.getMaxDamage();
			int minDamage = Math.max(1, maxDamage / 3);
			stack.setDamage(random.nextBetween(minDamage, maxDamage - 1));
		}

		return stack;
	}

	private static Item chooseGear(Random random, WeightedGear... gear) {
		float roll = random.nextFloat();

		for (WeightedGear weightedGear : gear) {
			if (roll < weightedGear.cumulativeChance()) {
				return weightedGear.item();
			}
		}

		return null;
	}

	private static boolean isRangedWeapon(ItemStack stack) {
		return stack.isOf(Items.BOW) || stack.isOf(Items.CROSSBOW);
	}

	/**
	 * Vanilla's short unseen-target timeout can expire while a legitimate terrain
	 * access plan is still opening, mining, or building its first few actions.
	 * Civilians remain a live target for the same bounded ten-second memory used
	 * by player pursuit, preventing target/terrain goals from replacing each other
	 * mid-action without granting permanent awareness through walls.
	 */
	private static final class RememberingTargetGoal<T extends LivingEntity> extends ActiveTargetGoal<T> {
		private final Crossed crossed;
		private LivingEntity startedTarget;
		private final com.branrod.crossednomad.entity.ai.WayAroundMemory wayAround = new com.branrod.crossednomad.entity.ai.WayAroundMemory();

		private RememberingTargetGoal(
				Crossed mob,
				Class<T> targetClass,
				int reciprocalChance,
				Predicate<LivingEntity> predicate,
				int unseenTicks) {
			super(mob, targetClass, reciprocalChance, true, false, predicate);
			this.crossed = mob;
			this.setMaxTimeWithoutVisibility(Math.max(1, unseenTicks));
		}

		@Override
		public void start() {
			super.start();
			this.wayAround.seen();
			this.startedTarget = this.crossed.getTarget();
		}

		@Override
		public boolean shouldContinue() {
			if (this.startedTarget != null
					&& this.crossed.getTarget() == this.startedTarget
					&& this.crossed.isTerrainAccessActiveFor(this.startedTarget)) { return true; }
			if (super.shouldContinue()) {
				this.wayAround.seen();
				return true;
			}
			return this.wayAround.goesOn(this.crossed, this.startedTarget);
		}

		@Override
		public void stop() {
			this.startedTarget = null;
			super.stop();
		}
	}

	protected record WeightedGear(Item item, float cumulativeChance) {
	}

	public enum CrossedRole {
		NORMAL,
		HUNT_LEADER
	}
}
