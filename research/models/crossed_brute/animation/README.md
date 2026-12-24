# Brute animation set

`crossed_brute_animated.blend` holds the rig and every clip as its own Action; `crossed_brute_showcase.mp4` plays them all.

- 30 fps, 16 model px = 1 block. Clips are in place: the game moves and turns the entity.
- Frames are Action-local. `HIT` markers are impact frames (also `impact_frames` / `impact_seconds` custom properties).
- Clips whose speed changes carry `root_travel_blocks` (left, forward pairs per frame) and `root_yaw_degrees`. Feet only stay planted if the entity follows them.
- One-shots start and end on the ready pose, except where the note says otherwise. Legs use IK; bake before exporting.
- Rebuild from this folder: `blender -b --factory-startup -P build.py -- <out dir> --save ../crossed_brute_animated.blend`

| Action | Type | Frames | Markers | Movement | Notes |
|---|---|---|---|---|---|
| `Brute_Backpedal` | loop | 24 |  | -0.862 fwd blocks/s | Backs off with guard up, toes land first |
| `Brute_Combo_Triple` | once | 72 | HIT 13, HIT 23, HIT 39 |  | Forehand, backhand, overhead; every follow-through winds up the next blow |
| `Brute_Death_Back` | once | 62 | GROUND 31 |  | Reels, then goes over backwards like a tree; holds the last frame |
| `Brute_Death_Forward` | once | 74 | KNEES 25, GROUND 49 |  | Clutches his gut, drops to his knees, sways, falls on his face; holds the last frame |
| `Brute_Death_Slump` | once | 70 | GROUND 32 |  | Extra: spun by the blow, sits down hard, looks up once, slumps; holds the last frame |
| `Brute_Down_Loop` | loop | 48 |  |  | Winded on his back |
| `Brute_Fall` | loop | 20 |  |  | Arms windmill for balance |
| `Brute_Get_Up` | once | 56 |  |  | Rocks up off his pack, over one knee, shoves upright; starts on Down_Loop frame 0 |
| `Brute_Headbutt` | once | 32 | HIT 15 |  | Extra: grabs and butts |
| `Brute_Hit_Back` | once | 22 |  |  | Flinch, struck from the back; catches himself with one step |
| `Brute_Hit_Front` | once | 22 |  |  | Flinch, struck from the front; catches himself with one step |
| `Brute_Hit_Left` | once | 22 |  |  | Flinch, struck from the left; catches himself with one step |
| `Brute_Hit_Right` | once | 22 |  |  | Flinch, struck from the right; catches himself with one step |
| `Brute_Idle_Breathe` | loop | 96 |  |  | Slow breath, weight rolls from foot to foot, club taps |
| `Brute_Idle_Combat` | loop | 44 |  |  | Restless bounce, club cocked, grabbing hand open |
| `Brute_Idle_Search` | loop | 120 |  |  | Sweeps right then left, then sniffs the air twice |
| `Brute_Jump_Start` | once | 18 | TAKEOFF 12 |  | Crouch and spring; the game lifts him from TAKEOFF. Ends on Fall frame 0 |
| `Brute_Knockdown` | once | 34 | GROUND 16 |  | Feet leave the floor, lands on his pack, small bounce; ends on Down_Loop frame 0 |
| `Brute_Land` | once | 26 | TOUCHDOWN 2 |  | Starts on Fall frame 0, knees soak up the drop |
| `Brute_Land_Heavy` | once | 48 | TOUCHDOWN 2 |  | High fall: drops to a hand, shakes it off, stands |
| `Brute_Laugh` | once | 88 |  |  | Belly laugh, free hand on his gut |
| `Brute_Lunge` | once | 46 | HIT 20 | travels 0.88 blocks | Coils and drives the club head forward; travels 0.875 block |
| `Brute_Punch` | once | 28 | HIT 12 |  | Quick left cross |
| `Brute_Ready_Up` | once | 20 |  |  | Relaxed idle to combat ready |
| `Brute_Run` | loop | 18 | STEP_L 1, STEP_R 10 | 3.328 fwd blocks/s | Aggressive charge, club pumped beside the head |
| `Brute_Run_Start` | once | 18 |  | travels 0.78 blocks | Drops, drives off both legs; ends on Run frame 0 |
| `Brute_Run_Stop` | once | 36 |  | travels 0.89 blocks | Heel-brake skid, weight rocks back then settles; starts on Run frame 0, right foot skids about 2 px on purpose |
| `Brute_Run_Swing` | once | 36 | HIT 19 | 3.328 fwd blocks/s | Forehand on the run: two full Run strides, starts and ends on Run frame 0 |
| `Brute_Run_Turn_Left` | loop | 18 |  | 3.328 fwd blocks/s | Run banked into a sharp corner; same timing as Run, so blend freely |
| `Brute_Run_Turn_Right` | loop | 18 |  | 3.328 fwd blocks/s | Run banked into a sharp corner; same timing as Run, so blend freely |
| `Brute_Shove` | once | 32 | HIT 14 |  | Open-palm shove with the free hand |
| `Brute_Smash_Overhead` | once | 52 | HIT 27 |  | Two-beat wind-up onto the toes, whole body drops behind the club |
| `Brute_Spot_Player` | once | 54 |  |  | Head snaps round, delighted, then a full-body roar into ready |
| `Brute_Sprint` | loop | 14 | STEP_L 1, STEP_R 8 | 5.012 fwd blocks/s | Flat-out chase, left hand clawing for the player, club trailing |
| `Brute_Stagger_Heavy` | once | 58 |  |  | Rocked back three steps, doubles over, shakes his head clear |
| `Brute_Stand_Down` | once | 26 |  |  | Combat ready back to relaxed idle |
| `Brute_Step_Over` | once | 46 |  | travels 1.25 blocks | Clears a knee-high (5 px) obstacle centred 7.5 px ahead; travels 1.25 blocks |
| `Brute_Strafe_Left` | loop | 20 |  | 0 fwd, 0.871 left blocks/s | Wide shuffle facing the target, feet never cross |
| `Brute_Strafe_Right` | loop | 20 |  | 0 fwd, -0.871 left blocks/s | Wide shuffle facing the target, feet never cross |
| `Brute_Swing_Diagonal_Down` | once | 40 | HIT 21 |  | High right to low left |
| `Brute_Swing_Diagonal_Up` | once | 40 | HIT 20 |  | Low right to high left, rising out of a crouch |
| `Brute_Swing_Left` | once | 36 | HIT 19 |  | Backhand sweep, left to right, off the rear foot |
| `Brute_Swing_Miss` | once | 62 | HIT 20 |  | Same opening as Swing_Right; branch here after frame 22 when nothing was hit. Club drags him into a stumble |
| `Brute_Swing_Right` | once | 38 | HIT 20 |  | Forehand sweep, right to left, stepping in |
| `Brute_Taunt` | once | 92 |  |  | Points at the victim, pats the club in his palm, opens his arms |
| `Brute_Turn_Left_90` | once | 24 |  | turns 90° | Head leads, feet step round; the game turns the body along root_yaw_degrees |
| `Brute_Turn_Right_90` | once | 24 |  | turns -90° | Head leads, feet step round; the game turns the body along root_yaw_degrees |
| `Brute_Walk` | loop | 30 | STEP_L 1, STEP_R 16 | 0.896 fwd blocks/s | Heavy waddle, shoulders rolling, club hanging |
| `Brute_Walk_Combat` | loop | 28 |  | 0.821 fwd blocks/s | Low advance with the club cocked |
