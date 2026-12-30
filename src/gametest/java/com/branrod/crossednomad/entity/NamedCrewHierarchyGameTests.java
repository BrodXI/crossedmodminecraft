package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Named crew chain of command: a superior leader, graded followers, short-lived orders and succession. */
public final class NamedCrewHierarchyGameTests implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET =
			ChunkTicketType.create("crossed_crew_hierarchy", Comparator.comparingLong(ChunkPos::toLong), 600);

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crew_hierarchy_grades", required = true)
	public void everySpawnedCrewHasOneLeaderNobodyOutclasses(TestContext context) {
		boolean varied = false;
		for (int round = 0; round < 12; round++) {
			List<NamedCrewCrossedEntity> crew = spawnCrew(context, 6);
			List<NamedCrewCrossedEntity> leaders = crew.stream().filter(Crossed::isCrewLeader).toList();
			context.assertEquals(leaders.size(), 1, "a crew has exactly one leader");
			NamedCrewCrossedEntity leader = leaders.get(0);
			CrewSkill firstStrength = null;
			for (NamedCrewCrossedEntity member : crew) {
				if (member == leader) {
					continue;
				}
				context.assertTrue(member.getCrewStrength().isRanked() && member.getCrewIntelligence().isRanked()
						&& member.getCrewStrength() != CrewSkill.LEADER && member.getCrewIntelligence() != CrewSkill.LEADER,
						"followers carry their own lower grades");
				context.assertTrue(leader.getMaxHealth() > member.getMaxHealth(), "leader must be toughest");
				context.assertTrue(bareDamage(leader) > bareDamage(member)
						&& leader.getMeleeIntervalTicks() < member.getMeleeIntervalTicks(), "leader must hit hardest and fastest");
				context.assertTrue(chasePace(leader) > chasePace(member), "no follower may outrun the leader: "
						+ member.getCrewRole() + " " + chasePace(member) + " >= " + chasePace(leader));
				context.assertTrue(leader.getParkourPlanHops() >= member.getParkourPlanHops()
						&& leader.getParkourReplanTicks() < member.getParkourReplanTicks(), "leader must plan jumps best");
				varied |= firstStrength != null && firstStrength != member.getCrewStrength();
				firstStrength = member.getCrewStrength();
			}
			crew.forEach(Crossed::discard);
		}
		context.assertTrue(varied, "followers are individuals, not one shared difficulty");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crew_hierarchy_save", required = true)
	public void gradesSurviveSavingWithoutStacking(TestContext context) {
		List<NamedCrewCrossedEntity> crew = spawnCrew(context, 4);
		for (NamedCrewCrossedEntity member : crew) {
			NbtCompound nbt = new NbtCompound();
			member.setHealth(member.getMaxHealth() * 0.5F);
			member.writeNbt(nbt);
			NamedCrewCrossedEntity loaded = ModEntities.NAMED_CREW_CROSSED.create(context.getWorld());
			for (int pass = 0; pass < 2; pass++) {
				loaded.readNbt(nbt);
				context.assertTrue(loaded.getCrewStrength() == member.getCrewStrength()
						&& loaded.getCrewIntelligence() == member.getCrewIntelligence(), "grades must persist");
				context.assertTrue(Math.abs(loaded.getMaxHealth() - member.getMaxHealth()) < 0.01F
						&& Math.abs(loaded.getHealth() - member.getHealth()) < 0.01F
						&& Math.abs(bareDamage(loaded) - bareDamage(member)) < 0.01D, "reloading must not rescale a member");
			}
			loaded.discard();
		}
		crew.forEach(Crossed::discard);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crew_brute", required = true)
	public void onlyARareCrewLeaderIsTheBrute(TestContext context) {
		double chance = ConfigManager.get().namedCrews.bruteLeaderChance;
		try {
			ConfigManager.get().namedCrews.bruteLeaderChance = 0.0D;
			List<NamedCrewCrossedEntity> ordinary = spawnCrew(context, 4);
			context.assertTrue(ordinary.stream().noneMatch(NamedCrewCrossedEntity::isBrute), "no brute at zero chance");
			ordinary.forEach(Crossed::discard);

			ConfigManager.get().namedCrews.bruteLeaderChance = 1.0D;
			List<NamedCrewCrossedEntity> crew = spawnCrew(context, 4);
			NamedCrewCrossedEntity brute = crew.get(0);
			context.assertTrue(brute.isCrewLeader() && brute.isBrute()
					&& crew.stream().skip(1).noneMatch(NamedCrewCrossedEntity::isBrute), "only the leader is the brute");
			context.assertTrue(brute.getEquippedStack(EquipmentSlot.OFFHAND).isEmpty(), "the brute must not carry the banner");
			brute.equipStack(EquipmentSlot.OFFHAND, new ItemStack(Items.RED_BANNER));
			NbtCompound nbt = new NbtCompound();
			brute.writeNbt(nbt);
			nbt.putBoolean("LeftHanded", true);
			String plate = "Horsecock";
			context.assertTrue(brute.getCustomName() != null && plate.equals(brute.getCustomName().getString()),
					"the brute must carry his own name: " + brute.getCustomName());
			NamedCrewCrossedEntity loaded = ModEntities.NAMED_CREW_CROSSED.create(context.getWorld());
			loaded.readNbt(nbt);
			context.assertTrue(loaded.isBrute(), "the brute must survive saving");
			context.assertTrue(loaded.getEquippedStack(EquipmentSlot.OFFHAND).isEmpty(), "an already saved brute must lose his banner");
			context.assertTrue(!loaded.isLeftHanded(), "a saved left-handed brute must swing the arm that holds the club");
			NamedCrewCrossedEntity leftHanded = ModEntities.NAMED_CREW_CROSSED.create(context.getWorld());
			leftHanded.setLeftHanded(true);
			leftHanded.makeCrewLeader(java.util.UUID.randomUUID());
			context.assertTrue(leftHanded.isBrute() && !leftHanded.isLeftHanded(), "a new brute must be right-handed");
			leftHanded.setCustomName(net.minecraft.text.Text.literal("Tagged"));
			leftHanded.setBrute(true);
			context.assertTrue("Tagged".equals(leftHanded.getCustomName().getString()), "a name tag must win");
			leftHanded.discard();
			NamedCrewCrossedEntity old = ModEntities.NAMED_CREW_CROSSED.create(context.getWorld());
			brute.setCustomName(net.minecraft.text.Text.literal(NamedCrewNames.leader(brute.getCrewId(), brute.getUuid())));
			NbtCompound oldNbt = new NbtCompound();
			brute.writeNbt(oldNbt);
			old.readNbt(oldNbt);
			context.assertTrue(plate.equals(old.getCustomName().getString()), "an already saved brute must get his name");
			old.discard();
			loaded.discard();
			NamedCrewCrossedEntity heir = NamedCrewCrossedEntity.promoteSuccessor(brute.getUuid(), crew.subList(1, 4));
			context.assertTrue(heir != null && heir.isCrewLeader() && !heir.isBrute(), "a successor keeps its own body");
			brute.collapseOrganizedCohesion();
			context.assertTrue(brute.isBrute(), "losing the crew must not change the brute's body");
			crew.forEach(Crossed::discard);
		} finally {
			ConfigManager.get().namedCrews.bruteLeaderChance = chance;
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crew_hierarchy_disabled", required = true)
	public void disablingHierarchyRestoresFlatCrews(TestContext context) {
		ConfigManager.get().namedCrews.crewHierarchyEnabled = false;
		try {
			List<NamedCrewCrossedEntity> crew = spawnCrew(context, 4);
			context.assertTrue(crew.stream().filter(Crossed::isCrewLeader).count() == 1
					&& crew.stream().noneMatch(member -> member.getCrewStrength().isRanked()
							|| member.getCrewIntelligence().isRanked()), "the old flat crew must remain available");
			crew.forEach(Crossed::discard);
		} finally {
			ConfigManager.get().namedCrews.crewHierarchyEnabled = true;
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crew_hierarchy_succession", tickLimit = 320, required = true)
	public void bestSurvivorTakesCommandAfterALeaderlessPause(TestContext context) {
		floor(context, 8);
		List<NamedCrewCrossedEntity> crew = spawnCrew(context, 4);
		NamedCrewCrossedEntity leader = crew.get(0);
		crew.forEach(member -> member.setAiDisabled(true));
		crew.get(1).setCrewSkills(CrewSkill.RECRUIT, CrewSkill.REGULAR);
		crew.get(2).setCrewSkills(CrewSkill.VETERAN, CrewSkill.REGULAR);
		crew.get(3).setCrewSkills(CrewSkill.RECRUIT, CrewSkill.RECRUIT);
		NamedCrewCrossedEntity heir = crew.get(2);
		UUID crewId = leader.getCrewId();
		long[] died = {-1L};
		context.runAtEveryTick(() -> {
			if (context.getTick() == 2L) {
				heir.setHealth(10.0F);
				leader.damage(context.getWorld().getDamageSources().genericKill(), Float.MAX_VALUE);
				died[0] = context.getTick();
			}
			if (died[0] < 0L) {
				return;
			}
			long leaderless = context.getTick() - died[0];
			boolean promoted = crew.stream().skip(1).anyMatch(Crossed::isCrewLeader);
			context.assertTrue(!promoted || leaderless >= 100L, "losing the leader must leave a real gap in command");
			if (promoted) {
				context.assertTrue(heir.isCrewLeader() && crewId.equals(heir.getCrewId()), "the best survivor must lead");
				context.assertTrue(heir.getCrewStrength() == CrewSkill.VETERAN
						&& heir.getCrewIntelligence() == CrewSkill.VETERAN && heir.getHealth() <= 10.01F,
						"a successor steps up but is neither healed nor a second full leader");
				context.assertTrue(heir.getEquippedStack(EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER)
						&& heir.isCustomNameVisible(), "the new leader must be recognisable");
				for (NamedCrewCrossedEntity follower : List.of(crew.get(1), crew.get(3))) {
					context.assertTrue(follower.getCrewLeader() == heir, "survivors must follow the new leader");
				}
				crew.forEach(Crossed::discard);
				context.complete();
			} else if (leaderless > 300L) {
				context.throwGameTestException("nobody took command");
			}
		});
	}

	/** Same fight, same start, orders on: the crew must end up around the player instead of in a clump. */
	@GameTest(templateName = ARENA, batchId = "crew_hierarchy_surround", tickLimit = 160, required = true)
	public void organizedCrewSurroundsAStandingPlayer(TestContext context) {
		surround(context, true);
	}

	/** Control: without a leader's orders the identical crew arrives from one side. */
	@GameTest(templateName = ARENA, batchId = "crew_hierarchy_no_orders", tickLimit = 160, required = true)
	public void sameCrewWithoutOrdersArrivesFromOneSide(TestContext context) {
		surround(context, false);
	}

	private static void surround(TestContext context, boolean ordered) {
		ConfigManager.get().namedCrews.crewHierarchyEnabled = ordered;
		floor(context, 31);
		PlayerEntity player = player(context, 19.5D, 15.5D);
		List<NamedCrewCrossedEntity> crew = new ArrayList<>();
		UUID crewId = UUID.randomUUID();
		for (int index = 0; index < 4; index++) {
			crew.add(fighter(context, 4.5D + index % 2, 13.0D + index * 1.6D, player));
		}
		crew.get(0).makeCrewLeader(crewId);
		for (int index = 1; index < 4; index++) {
			crew.get(index).assignCrewRole(crewId, crew.get(0).getUuid(), CrewRole.NORMAL);
			crew.get(index).setCrewSkills(CrewSkill.REGULAR, index == 3 ? CrewSkill.RECRUIT : CrewSkill.REGULAR);
		}
		context.runAtEveryTick(() -> {
			boolean arrived = crew.stream().allMatch(member -> member.squaredDistanceTo(player) < 10.0D);
			if (!arrived && context.getTick() < 150L) {
				return;
			}
			ConfigManager.get().namedCrews.crewHierarchyEnabled = true;
			context.assertTrue(arrived, "every member must still reach the player; "
					+ crew.stream().map(member -> member.distanceTo(player) + "").toList());
			double openSide = openSide(player, crew);
			int bent = crew.stream().mapToInt(member -> member.getTraversalGoal().getCrewFlankStarts()).sum();
			if (ordered) {
				context.assertTrue(openSide <= 200.0D && bent > 0, "crew left the player an open side of " + openSide);
				context.assertTrue(crew.get(3).getTraversalGoal().getCrewFlankStarts() == 0,
						"a dull recruit just charges");
			} else {
				context.assertTrue(openSide > 200.0D && bent == 0, "control crew should not encircle: " + openSide);
			}
			crew.forEach(Crossed::discard);
			player.discard();
			context.complete();
		});
	}

	@GameTest(templateName = ARENA, batchId = "crew_hierarchy_sighting", tickLimit = 40, required = true)
	public void leaderActsOnWhatAMemberSees(TestContext context) {
		floor(context, 24);
		PlayerEntity player = player(context, 18.5D, 8.5D);
		NamedCrewCrossedEntity leader = fighter(context, 4.5D, 8.5D, null);
		NamedCrewCrossedEntity scout = fighter(context, 8.5D, 8.5D, player);
		NamedCrewCrossedEntity stranger = fighter(context, 4.5D, 12.5D, null);
		UUID crewId = UUID.randomUUID();
		leader.makeCrewLeader(crewId);
		scout.assignCrewRole(crewId, leader.getUuid(), CrewRole.SCOUT);
		stranger.makeCrewLeader(UUID.randomUUID());
		context.runAtEveryTick(() -> {
			context.assertTrue(stranger.getTarget() == null, "another crew must not overhear the report");
			if (leader.getTarget() == player) {
				List.of(leader, scout, stranger).forEach(Crossed::discard);
				player.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = ARENA, batchId = "crew_hierarchy_rally", tickLimit = 20, required = true)
	public void crewAnswersWhenItsLeaderIsHit(TestContext context) {
		floor(context, 24);
		PlayerEntity player = player(context, 9.5D, 8.5D);
		IronGolemEntity golem = context.spawnEntity(EntityType.IRON_GOLEM, new BlockPos(18, 2, 8));
		golem.setAiDisabled(true);
		NamedCrewCrossedEntity leader = fighter(context, 6.5D, 8.5D, null);
		NamedCrewCrossedEntity idle = fighter(context, 6.5D, 12.5D, null);
		NamedCrewCrossedEntity engaged = fighter(context, 7.5D, 8.5D, player);
		UUID crewId = UUID.randomUUID();
		leader.makeCrewLeader(crewId);
		idle.assignCrewRole(crewId, leader.getUuid(), CrewRole.NORMAL);
		engaged.assignCrewRole(crewId, leader.getUuid(), CrewRole.GUARD);
		leader.damage(context.getWorld().getDamageSources().mobAttack(golem), 2.0F);
		context.assertTrue(idle.getTarget() == golem, "an idle member must answer the leader");
		context.assertTrue(engaged.getTarget() == player, "a member already in melee keeps its own fight");
		List.of(leader, idle, engaged).forEach(Crossed::discard);
		golem.discard();
		player.discard();
		context.complete();
	}

	@GameTest(templateName = ARENA, batchId = "crew_defends_wolf", tickLimit = 20, required = true)
	public void onlyRalliedMembersDefendAgainstTheSpecificAnimal(TestContext context) {
		floor(context, 24);
		var wolf = context.spawnEntity(EntityType.WOLF, new BlockPos(9, 2, 8));
		var otherWolf = context.spawnEntity(EntityType.WOLF, new BlockPos(9, 2, 9));
		NamedCrewCrossedEntity leader = fighter(context, 6.5D, 8.5D, null);
		NamedCrewCrossedEntity guard = fighter(context, 6.5D, 12.5D, null);
		NamedCrewCrossedEntity outsider = fighter(context, 7.5D, 9.5D, null);
		UUID crewId = UUID.randomUUID();
		leader.makeCrewLeader(crewId);
		guard.assignCrewRole(crewId, leader.getUuid(), CrewRole.GUARD);
		try {
			context.assertTrue(leader.damage(context.getWorld().getDamageSources().mobAttack(wolf), 2.0F), "leader was hit");
			context.assertTrue(guard.getTarget() == wolf, "nearby rallied guard defends its leader without food need");
			context.assertTrue(!guard.canTrackLiveTarget(otherWolf), "the rally grants no right to hunt other animals");
			outsider.setTarget(wolf);
			context.assertTrue(outsider.getTarget() == null, "a stranger cannot inherit the rally");
			leader.setAttacker(null);
			context.assertTrue(guard.getTarget() == null, "when the threat is gone the rally expires");
		} finally {
			List.of(leader, guard, outsider).forEach(Crossed::discard);
			wolf.discard(); otherWolf.discard();
		}
		context.complete();
	}

	@GameTest(templateName = ARENA, batchId = "crew_hierarchy_focus", required = true)
	public void leaderPicksTheWeakerPlayerWithoutFlickering(TestContext context) {
		floor(context, 24);
		PlayerEntity healthy = player(context, 12.5D, 6.5D);
		PlayerEntity hurt = player(context, 12.5D, 10.5D);
		NamedCrewCrossedEntity leader = fighter(context, 6.5D, 8.5D, healthy);
		context.assertTrue(CrewCommand.chooseFocus(leader, healthy, List.of(healthy, hurt)) == healthy,
				"equal opponents must not cause a switch");
		hurt.setHealth(6.0F);
		context.assertTrue(CrewCommand.chooseFocus(leader, healthy, List.of(healthy, hurt)) == hurt,
				"a clearly weaker player is the better kill");
		leader.discard();
		healthy.discard();
		hurt.discard();
		context.complete();
	}

	@GameTest(templateName = ARENA, batchId = "crew_hierarchy_turns", tickLimit = 40, required = true)
	public void onlyACoordinatedCrewTakesTurnsStriking(TestContext context) {
		floor(context, 24);
		PlayerEntity player = player(context, 12.5D, 8.5D);
		NamedCrewCrossedEntity leader = fighter(context, 6.5D, 8.5D, player);
		NamedCrewCrossedEntity member = fighter(context, 6.5D, 10.5D, player);
		NamedCrewCrossedEntity loner = fighter(context, 6.5D, 5.5D, player);
		UUID crewId = UUID.randomUUID();
		leader.makeCrewLeader(crewId);
		member.assignCrewRole(crewId, leader.getUuid(), CrewRole.NORMAL);
		context.runAtTick(15L, () -> {
			player.timeUntilRegen = 20;
			context.assertTrue(member.shouldHoldStrike(player) && !loner.shouldHoldStrike(player),
					"only a member under orders waits out a crewmate's hit");
			player.timeUntilRegen = 10;
			context.assertTrue(!member.shouldHoldStrike(player), "the next turn must open on time");
			List.of(leader, member, loner).forEach(Crossed::discard);
			player.discard();
			context.complete();
		});
	}

	/** Widest angle around the player with no attacker in it, in degrees. */
	private static double openSide(PlayerEntity player, List<NamedCrewCrossedEntity> crew) {
		double[] bearings = crew.stream().mapToDouble(member -> Math.toDegrees(
				Math.atan2(member.getZ() - player.getZ(), member.getX() - player.getX()))).sorted().toArray();
		double widest = bearings[0] + 360.0D - bearings[bearings.length - 1];
		for (int index = 1; index < bearings.length; index++) {
			widest = Math.max(widest, bearings[index] - bearings[index - 1]);
		}
		return widest;
	}

	/** Damage without the held weapon, which is random loadout rather than strength. */
	private static double bareDamage(NamedCrewCrossedEntity member) {
		return member.getAttributeBaseValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * member.getCrewStrength().damageFactor();
	}

	private static double chasePace(NamedCrewCrossedEntity member) {
		return member.getOpenGroundSprintPursuitSpeed() * member.getAttributeBaseValue(EntityAttributes.GENERIC_MOVEMENT_SPEED);
	}

	private static List<NamedCrewCrossedEntity> spawnCrew(TestContext context, int size) {
		List<BlockPos> positions = new ArrayList<>();
		for (int index = 0; index < size; index++) {
			positions.add(context.getAbsolutePos(new BlockPos(1 + index, 2, 2)));
		}
		List<NamedCrewCrossedEntity> crew = NamedCrewCrossedEntity.spawnCrew(context.getWorld(), positions);
		context.assertEquals(crew.size(), size, "the whole crew must spawn");
		crew.forEach(Crossed::setPersistent);
		return crew;
	}

	private static void floor(TestContext context, int size) {
		for (int x = 0; x <= size; x++) {
			for (int z = 0; z <= size; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
				for (int y = 2; y < 6; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= size; x += 15) {
			for (int z = 0; z <= size; z += 15) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	private static PlayerEntity player(TestContext context, double x, double z) {
		PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, 2.0D, z)), 0.0F, 0.0F);
		player.setOnGround(true);
		return player;
	}

	private static NamedCrewCrossedEntity fighter(TestContext context, double x, double z, PlayerEntity target) {
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos((int) x, 2, (int) z));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, 2.0D, z)), -90.0F, 0.0F);
		named.setOnGround(true);
		named.setPersistent();
		if (target != null) {
			named.setTarget(target);
		}
		return named;
	}
}
