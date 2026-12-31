package com.branrod.crossednomad.population;

import com.branrod.crossednomad.entity.CrossedArchetype;
import net.minecraft.nbt.NbtCompound;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopulationMemberTest {
	@Test
	void nobodyTurnsUpFartherAwayThanTheyCouldHaveWalked() {
		PopulationMember member = new PopulationMember(UUID.randomUUID(), CrossedArchetype.HUNTER);
		assertTrue(member.couldHaveReached(500.0D, 0.0D, 10L), "somebody nobody has met yet can be anywhere");
		member.setPosition(0.0D, 95.0D, 0.0D);
		member.fold(null, 1000L);
		assertTrue(member.couldHaveReached(8.0D, 0.0D, 1000L), "just round the corner");
		assertFalse(member.couldHaveReached(55.0D, 0.0D, 1020L), "not 55 blocks within a second");
		assertTrue(member.couldHaveReached(55.0D, 0.0D, 1400L), "twenty seconds later they have walked it");
	}

	@Test
	void whoeverIsOutOfSightIsStillWhereTheyWereAfterASave() {
		PopulationMember member = new PopulationMember(UUID.randomUUID(), CrossedArchetype.PACK);
		member.setPosition(3000.0D, 70.0D, -2000.0D);
		member.fold(new NbtCompound(), 1000L);
		PopulationMember back = PopulationMember.fromNbt(member.writeNbt());
		assertTrue(back.couldHaveReached(3005.0D, -2000.0D, 1001L), "still right beside their camp");
		assertFalse(back.couldHaveReached(0.0D, 0.0D, 1001L), "and not in the middle of the world");
	}

	@Test
	void nobodyFromAnOlderSaveIsTakenToBeInTheMiddleOfTheWorld() {
		PopulationMember member = new PopulationMember(UUID.randomUUID(), CrossedArchetype.PACK);
		member.setPosition(3000.0D, 70.0D, -2000.0D);
		member.fold(new NbtCompound(), 1000L);
		NbtCompound old = member.writeNbt();
		old.remove("X");
		old.remove("Y");
		old.remove("Z");
		assertTrue(PopulationMember.fromNbt(old).couldHaveReached(3000.0D, -2000.0D, 1001L), "nobody knows where they were, so they may be here");
	}

	@Test
	void whoTheSceneMenuBroughtIsStillKnownAfterASave() {
		PopulationMember member = new PopulationMember(UUID.randomUUID(), CrossedArchetype.PACK);
		assertFalse(PopulationMember.fromNbt(member.writeNbt()).staged, "nobody else is ever taken for one of them");
		member.staged = true;
		assertTrue(PopulationMember.fromNbt(member.writeNbt()).staged);
		PopulationState state = new PopulationState();
		assertFalse(PopulationState.fromNbt(state.writeNbt(new NbtCompound(), null), null).scenes, "off unless somebody turns it on");
		state.scenes = true;
		assertTrue(PopulationState.fromNbt(state.writeNbt(new NbtCompound(), null), null).scenes);
	}
}
