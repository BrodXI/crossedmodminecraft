package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

final class PlayerMovementRecorderServiceTest {
	private static final String WORLD = "minecraft:overworld";

	private static PlayerMovementRecorderService.Frame frame(
			long tick, double x, double y, boolean ground, boolean sprint) {
		Vec3d pos = new Vec3d(x, y, 0.5D);
		return new PlayerMovementRecorderService.Frame(
				tick, pos, BlockPos.ofFloored(pos), ground, sprint, false, false,
				false, false, false, new Vec3d(sprint ? 0.28D : 0.12D, 0.0D, 0.0D));
	}

	private static PlayerMovementRecorderService.Frame climbingFrame(long tick, double y, boolean climbing) {
		PlayerMovementRecorderService.Frame base = frame(tick, 0.5D, y, !climbing, false);
		return new PlayerMovementRecorderService.Frame(
				base.tick(), base.pos(), base.feet(), base.onGround(), base.sprinting(),
				base.sneaking(), climbing, base.swimming(), base.gliding(), base.riding(), base.velocity());
	}

	@Test
	void completedRealJumpRecordedOnceAndNoGroundWalkingIsInvented() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object player = new Object();
		track.accept(player, WORLD, frame(10, 0.5D, 8.0D, true, true));
		track.accept(player, WORLD, frame(11, 1.0D, 8.42D, false, true));
		track.accept(player, WORLD, frame(12, 1.7D, 8.66D, false, true));
		track.accept(player, WORLD, frame(13, 2.5D, 8.0D, true, true));
		List<PlayerMovementRecorderService.Event> jumps = track.events(
				13, PlayerMovementRecorderService.Kind.POWERED_JUMP, 8);
		assertEquals(1, jumps.size());
		assertEquals(new BlockPos(0, 8, 0), jumps.getFirst().launch());
		assertEquals(new BlockPos(2, 8, 0), jumps.getFirst().landing());
		assertEquals(10L, jumps.getFirst().startTick());
		assertEquals(13L, jumps.getFirst().endTick());
		track.accept(player, WORLD, frame(13, 2.5D, 8.0D, true, true));
		track.accept(player, WORLD, frame(14, 2.8D, 8.0D, true, true));
		assertEquals(1, track.events(14, PlayerMovementRecorderService.Kind.POWERED_JUMP, 8).size());
		assertEquals(5, track.sampleCount());
	}

	@Test
	void fallingOffEdgeCannotBecomePoweredJumpEvidence() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object p = new Object();
		track.accept(p, WORLD, frame(1, 0.5D, 80.0D, true, true));
		track.accept(p, WORLD, frame(2, 0.8D, 79.8D, false, true));
		track.accept(p, WORLD, frame(3, 1.1D, 79.1D, false, true));
		track.accept(p, WORLD, frame(4, 1.4D, 78.0D, false, true));
		track.accept(p, WORLD, frame(5, 1.6D, 76.7D, false, true));
		track.accept(p, WORLD, frame(6, 1.8D, 76.0D, true, true));
		assertTrue(track.events(6, PlayerMovementRecorderService.Kind.POWERED_JUMP, 8).isEmpty());
		assertTrue(track.events(6, PlayerMovementRecorderService.Kind.SUPPORTED_DROP, 8).isEmpty(),
					"a four-block drop must not be presented as a controlled supported descent");
		assertEquals(1, track.events(6, PlayerMovementRecorderService.Kind.UNSAFE_FALL, 8).size());
	}

	@Test
	void skippedTicksTeleportTargetSessionAndDimensionReset() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object p = new Object();
		track.accept(p, WORLD, frame(10, 0.5D, 8.0D, true, true));
		track.accept(p, WORLD, frame(11, 1.0D, 8.4D, false, true));
		long initial = track.epoch();
		track.accept(p, WORLD, frame(13, 2.0D, 8.0D, true, true));
		assertTrue(track.epoch() > initial);
		assertTrue(track.events(13, PlayerMovementRecorderService.Kind.POWERED_JUMP, 8).isEmpty());
		long second = track.epoch();
		track.accept(p, WORLD, frame(14, 100.0D, 8.0D, true, true));
		assertTrue(track.epoch() > second);
		long third = track.epoch();
		track.accept(new Object(), WORLD, frame(15, 100.2D, 8.0D, true, true));
		assertTrue(track.epoch() > third);
		long fourth = track.epoch();
		track.accept(new Object(), "minecraft:the_nether", frame(16, 100.4D, 8.0D, true, true));
		assertTrue(track.epoch() > fourth);
	}

	@Test
	void hugeFallIsNotPresentedAsSafeDropOrPoweredJump() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object p = new Object();
		track.accept(p, WORLD, frame(1, 0.5D, 80.0D, true, true));
		track.accept(p, WORLD, frame(2, 0.7D, 79.7D, false, true));
		track.accept(p, WORLD, frame(3, 0.9D, 79.0D, false, true));
		track.accept(p, WORLD, frame(4, 1.1D, 77.9D, false, true));
		track.accept(p, WORLD, frame(5, 1.3D, 76.5D, false, true));
		track.accept(p, WORLD, frame(6, 1.5D, 75.5D, true, true));
		assertTrue(track.events(6, PlayerMovementRecorderService.Kind.POWERED_JUMP, 8).isEmpty());
		assertTrue(track.events(6, PlayerMovementRecorderService.Kind.SUPPORTED_DROP, 8).isEmpty());
		assertEquals(1, track.events(6, PlayerMovementRecorderService.Kind.UNSAFE_FALL, 8).size());
	}

	@Test
	void reversedClockAndSameTickNewDimensionInvalidateEvidence() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object p = new Object();
		track.accept(p, WORLD, frame(100, 0.5D, 8.0D, true, true));
		track.accept(p, WORLD, frame(101, 0.9D, 8.3D, false, true));
		long epoch = track.epoch();
		track.accept(p, WORLD, frame(99, 1.0D, 8.0D, true, true));
		assertTrue(track.epoch() > epoch);
		assertTrue(track.events(99, PlayerMovementRecorderService.Kind.POWERED_JUMP, 8).isEmpty());
		long epoch2 = track.epoch();
		track.accept(p, "minecraft:the_nether", frame(99, 1.0D, 8.0D, true, true));
		assertTrue(track.epoch() > epoch2);
		assertEquals("minecraft:the_nether", track.dimension());
	}

	@Test
	void ringBuffersStayBoundedAndOldEventsExpire() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object p = new Object();
		for (int tick = 1; tick <= 600; tick++) {
			track.accept(p, WORLD, frame(tick, tick * 0.08D, 8.0D, true, tick % 2 == 0));
		}
		assertEquals(PlayerMovementRecorderService.FRAME_CAPACITY, track.frameCount());
		assertEquals(PlayerMovementRecorderService.EVENT_CAPACITY, track.eventCount());
		assertEquals(600, track.sampleCount());
		assertTrue(track.frames(1, 600, 0).isEmpty(), "a zero-budget history request must return nothing");
		assertEquals(8, track.frames(1, 600, 8).size());
		assertEquals(8, track.events(600, PlayerMovementRecorderService.Kind.SPRINT_SEGMENT, 8).size());
		assertTrue(track.events(1300, PlayerMovementRecorderService.Kind.SPRINT_SEGMENT, 8).isEmpty());
	}

	@Test
	void recreatedPlayerTrackDoesNotReusePreviousSessionEpoch() {
		PlayerMovementRecorderService.Track beforeDisconnect = new PlayerMovementRecorderService.Track();
		PlayerMovementRecorderService.Track afterReconnect = new PlayerMovementRecorderService.Track();
		assertNotEquals(beforeDisconnect.epoch(), afterReconnect.epoch(),
				"reconnecting with the same UUID cannot inherit an earlier observer's evidence authorization");
	}

	@Test
	void extendedAirborneDistanceIsNotMislabelledAsReplayableParkour() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object p = new Object();
		track.accept(p, WORLD, frame(1, 0.5D, 8.0D, true, true));
		track.accept(p, WORLD, frame(2, 1.0D, 8.42D, false, true));
		for (int tick = 3; tick <= 19; tick++) {
			track.accept(p, WORLD, frame(tick, 1.0D + (tick - 2) * 0.30D, 8.65D, false, true));
		}
		track.accept(p, WORLD, frame(20, 7.3D, 8.0D, true, true));
		assertTrue(track.events(20, PlayerMovementRecorderService.Kind.POWERED_JUMP, 8).isEmpty(),
					"a long airborne traverse cannot become a valid five-block physical jump");
	}

	@Test
	void climbEventRetainsActualStartAndFinishRatherThanLastClimbingFrame() {
		PlayerMovementRecorderService.Track track = new PlayerMovementRecorderService.Track();
		Object player = new Object();
		track.accept(player, WORLD, climbingFrame(10, 8.0D, false));
		track.accept(player, WORLD, climbingFrame(11, 8.5D, true));
		track.accept(player, WORLD, climbingFrame(12, 9.2D, true));
		track.accept(player, WORLD, climbingFrame(13, 10.0D, false));
		List<PlayerMovementRecorderService.Event> climbs = track.events(13,
				PlayerMovementRecorderService.Kind.CLIMB, 2);
		assertEquals(1, climbs.size());
		assertEquals(new BlockPos(0, 8, 0), climbs.getFirst().launch());
		assertEquals(new BlockPos(0, 10, 0), climbs.getFirst().landing());
		assertEquals(2, climbs.getFirst().verticalDelta());
	}
}
