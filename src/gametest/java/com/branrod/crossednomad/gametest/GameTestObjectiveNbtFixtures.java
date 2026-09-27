package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;

import net.minecraft.nbt.NbtCompound;

/** Test-only persisted coordinate-objective fixtures; production has no copy hooks. */
public final class GameTestObjectiveNbtFixtures {
	private GameTestObjectiveNbtFixtures() {
	}

	public static void loadCopiedHuntingPartyInvestigation(AbstractCrossedEntity receiver, AbstractCrossedEntity source) {
		NbtCompound receiverState = receiverState(receiver);
		NbtCompound sourceState = sourceState(source);
		copyPositionAndDeadline(receiverState, sourceState, "HuntingPartyTarget", "HuntingPartyInvestigationUntil");
		receiverState.putLong("HuntingPartyInvestigationCopiedExpiryCap", sourceState.getLong("HuntingPartyInvestigationUntil"));
		receiverState.putBoolean("HuntingPartyInvestigationReached", sourceState.getBoolean("HuntingPartyInvestigationReached"));
		receiver.readCustomDataFromNbt(receiverState);
	}

	public static void loadCopiedVillageWarning(AbstractCrossedEntity receiver, AbstractCrossedEntity source) {
		NbtCompound receiverState = receiverState(receiver);
		NbtCompound sourceState = sourceState(source);
		copyPositionAndDeadline(receiverState, sourceState, "VillageWarningTarget", "VillageWarningInvestigationUntil");
		receiverState.putLong("VillageWarningInvestigationCopiedExpiryCap", sourceState.getLong("VillageWarningInvestigationUntil"));
		receiverState.putUuid("VillageWarningInvestigationGeneration", sourceState.getUuid("VillageWarningInvestigationGeneration"));
		receiver.readCustomDataFromNbt(receiverState);
	}

	private static NbtCompound receiverState(AbstractCrossedEntity receiver) {
		NbtCompound state = new NbtCompound();
		receiver.writeCustomDataToNbt(state);
		return state;
	}

	private static NbtCompound sourceState(AbstractCrossedEntity source) {
		NbtCompound state = new NbtCompound();
		source.writeCustomDataToNbt(state);
		return state;
	}

	private static void copyPositionAndDeadline(NbtCompound receiver, NbtCompound source, String positionPrefix, String deadlineKey) {
		receiver.putInt(positionPrefix + "X", source.getInt(positionPrefix + "X"));
		receiver.putInt(positionPrefix + "Y", source.getInt(positionPrefix + "Y"));
		receiver.putInt(positionPrefix + "Z", source.getInt(positionPrefix + "Z"));
		receiver.putLong(deadlineKey, source.getLong(deadlineKey));
	}
}
