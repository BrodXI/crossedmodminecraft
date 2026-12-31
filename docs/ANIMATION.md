# How the Crossed should move

The user's standing wish for every animation (2026-12-30, on seeing the first hill clips): "all their animations never focuses on their limbs swinging to the back its always in the front, like their hunched over [...] make it feel more alive and realistic and smooth."

Read this before adding or changing any motion in `client/CrossedMotion`. `CrossedGaitTest` guards the rules with numbers.

## Rules

1. **Upright first.** The back is nearly straight. A lean means something (setting off, a blow, sneaking, a wound) and ends with it. Rough limits: standing and walking under 9 degrees, ready to fight under 14, a full run under 18. The game's running monster is scary because it is fast, not because it is bent.
2. **Limbs swing to the back as far as to the front.** Every arm movement needs its half behind the body: the elbow goes back past the ribs, the hand past the hip. When one arm reaches, strikes or points, the other goes back. No pose keeps both hands in front, unless both hold something.
3. **Legs push off behind.** The boot leaves the ground behind the hip, the heel comes up behind, then the knee leads to the front. The thigh never turns round the hip (`folded` limits how close a boot gets to it).
4. **Arms are a pendulum.** Equal time to the front and back (`beat` in `stride`), opposite to the legs, whatever share of the stride the boots stand. The hand drags behind the elbow, and the elbow opens behind the body and closes before it.
5. **Shoulders against hips.** When the hips turn one way the chest turns the other. The head stays level and looks where they go.
6. **Stand over the boots.** The hips are above the feet that carry them, with nearly straight legs. A crouch is a short moment, never the way they stand or walk. After a step up they stand up at once.
7. **Smooth.** No value jumps when a pose starts, ends or is cut off by another: blend from where the body is. Nothing stops dead, weight follows through (`follow`).
8. **Alive.** Bodies differ in rhythm, reach and habit, but a habit must keep rules 1 to 3. Special arm styles stay the minority.
9. **Feet have to explain the height.** When the game throws the body up, one boot pushes off the ground and its leg stays behind, long; the other knee goes up and the boot is set down on top, and the hips rise over it. Never both feet tucked under a body that hangs in the air. (User, 2026-12-30, on the second hill clips: "I dont like how his feet move to get on the blocks".)
10. **Down is a step too.** One leg reaches down in front, long, the other trails; the knee gives on landing and the arms and hips take it up. Nobody sits down at the edge or lands on two boots side by side. (User, 2026-12-30: "going downward needs to be fixed".)
11. **The hips are never still.** They tip, turn and drop to one side with every step, tuck in below a lifted knee and sink after a leg that reaches down, while the chest swings the other way. (User, 2026-12-30: "the lower torso is so static and still that it makes it feel unnatural".)
12. **Uneven ground is walked step by step.** Every step has its own foothold, picked before the edge is reached. The boot that stands does not move in the world, and the hips go from one support to the next: up by a leg that gets longer, down over a knee that gives. The game keeps a body at full height until 7 to 10 pixels past a lip and then drops it in 4 or 5 ticks, and throws it up a block at once. Whoever draws that as it is, draws people who float. (User, 2026-12-30: "floaty, stiff, and disconnected from the ground".)
13. **Shallow water is waded, not swum.** Where the bottom can be reached with the head above the surface they walk on it, however much the game bobs the hitbox. The arms go out over the water but still swing to the front and back. A bank low enough to step on from the bottom is stepped on; hands are for banks reached from deep water. There too nobody lies down or gets on all fours: the hands push on the edge, one boot goes on top, and they stand up over it. The palms lie flat on top of the block for as long as they push; the drawn body waits for the arms, not the other way round. (User, 2026-12-30: "they shouldnt be fully crouched down", "atleast make his hands have contact with the blocks".) (User, 2026-12-30: "smooth, anatomically consistent transitions between swimming, wading, walking, and running".)
14. **"None" must never get into a spring.** `NaN` means "no value" for edges and holds. If a pose that is still fading reads one, the part gets no angle and is not drawn, and a spring that has swallowed it never gives it back. Keep the last real value until the pose is gone.
15. **What is held leads the hand.** At the oars the hands go where the game draws the grips (`CrossedMotion.grip`, the same turns as `BoatEntityModel`), one stroke in 16 ticks as for a player, and the back goes forward and back with them. The game's oars are pushed: the blades are in the water while the grips go forward. An oar that stops or starts jumps, the hand catches up within a few ticks. Both hands taken means weapon and shield are put away. (User, 2026-12-31: "Crossed should row like actual Minecraft players, with realistic, deliberate paddle strokes".)
16. **Whoever is carried does not walk.** The ground a boat covers is not theirs. They once ran sitting down, at the pace of a sprint.

## Checking

- Look from the side at normal speed, old next to new, in the real client. `tools/film/film.py` makes such a clip with one command ([how](../tools/film/README.md)). A still picture hides stiffness.
- In a side view, freeze the widest moment of a stride: one hand and one boot must be clearly behind the body.
- Over uneven ground measure how long nobody has a boot down, how far a standing boot slides or hangs, and how fast the hips go up and down (`CrossedTerrainMotionTest`).
- Try it with missing pictures too: a slow computer, or a body that comes back into view. A step that is worked out in one go over several ticks throws the hips far past where they belong; this only showed in the film, never in tests at a steady rate.
- For water, use a ragged shore with several bodies that push each other in and out. Clean banks never showed the vanishing upper body. `noWayInOrOutOfTheWaterLosesAnybody` tries 400 random ways.
- Measure the hands against the shoulders and the thighs over time, not only the boots. A thigh that whirled round once in every running stride went unnoticed for a long time because only boots were measured.

## Where it stands (2026-12-30)

Gone through: standing, ready to fight, walking, running, hills, leaps, blows on land, vaults, taunts and idle gestures, noticing somebody, wading, treading water, climbing out of the water.

Both hands stay in front on purpose: the two-handed smash, aiming a crossbow, hands on a window or a bank, beating the chest, hugging themselves, holding a wound just hit.

Not gone through yet: the swimming strokes, climbing, camp poses, and the Brute's own clips.
