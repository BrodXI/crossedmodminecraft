# Crossed Nomad Architecture

## Scope

This document records durable architectural constraints. For the latest milestone and exact current behavior, read `HANDOFF.md` and verify against source/tests.

## Traversal ownership

`CrossedTraversalGoal` is the sole purposeful MOVE owner for Named traversal.

Planner/service classes decide what action is appropriate, but they do not create competing movement controllers. Any redesign of MOVE ownership is an explicit architecture change and requires regression coverage.

Named crew leaders issue orders through `CrewCommand`, but orders are not movement. Flank and hold orders only bend or pause a straight approach that `CrossedPursuitSteering` has already certified. See `CREW_HIERARCHY_2026-12-22.md`.

In a chase that involves water, `CrossedShoreRoute` may supply a waypoint along the quickest way past it. Vanilla still finds each path to that waypoint, `CrossedTraversalGoal` still certifies it, and a complete dry vanilla route is never replaced.

While a Hunter or Named chases a player through water, `CrossedSwimSteering` proposes a velocity, `CrossedTraversalGoal` decides whether it applies, and `Crossed.travel` moves the body with normal collision. It is not a second movement owner. See `SWIMMING_PURSUIT_2026-12-23.md`.

In a boat `CrossedTraversalGoal` stands down and `BoatCrossing` works the oars; on foot, a crossing only names the place to go to. See [Boats](domains/navigation.md#boats).

## Population ownership

`PopulationState` is the only record of who exists in the Overworld. `PopulationEngine` holds every population, knowledge and raid rule and has no Minecraft world access; `PopulationDirector` turns records into entities and back. Nothing else may create Crossed in the Overworld on its own initiative, and nothing may start a raid except the engine, from what a leader personally knows. There is no aggression score of any kind.

The population only proposes roaming destinations through `CrossedObjectiveProviders`; it never moves a body, builds or breaks. See `LIVING_POPULATION_2026-12-24.md`.

## Decision hierarchy

Complete safe vanilla navigation is the authoritative default. Parkour or terrain modification should not replace a valid complete route merely because another option looks more direct.

Ground pursuit has one explicit exception, for every Crossed type: `CrossedPursuitSteering` may run straight at the player, or string-pull a complete vanilla path, but only along a line `CrossedGroundCorridor` has certified against live collision geometry. It never leads on partial paths, during construction, or for 40 ticks after a stall. `CrossedTraversalGoal` still owns MOVE. See `docs/PURSUIT_DIRECT_STEERING_2026-12-22.md`.

Camp life has one more: `CampRole.shuffle` moves a body onto a seat or bed and off again with `Entity.move`, so collisions still apply. It covers 3.2 blocks at most, at 0.055 blocks a tick, and starts only where an ordinary walk owned by `CrossedTraversalGoal` has ended. See `docs/CAMP_LIFE.md`.

When normal navigation cannot provide a complete safe continuation, the traversal layer may use additional evidence and fallbacks such as:

1. demonstrated player parkour,
2. autonomous local parkour,
3. safe terrain/navigation recovery,
4. construction/breaching fallbacks when natural traversal is insufficient.

The exact current ordering must be verified in `CrossedTraversalGoal` before changing it.

## Parkour architecture

`PlayerParkourTrail` records short-lived evidence of real player jumps.

`PlayerParkourReplay` owns the bounded physical jump state machine. It uses real velocity and `JumpControl`; parkour is not teleportation.

`PursuitTargetPredictor` keeps a short motion history of the pursued player and predicts a nearby intercept point (lead capped at a few blocks, last grounded height). It only informs parkour route scoring; vanilla navigation and arrival keep using the live target.

`AutonomousParkourPlanner` runs a bounded beam search (up to `MAX_ROUTE_HOPS`, currently 5) over hops of the form *optional straight run-up across the current crown top to an edge, then one jump*. It scores routes by real (linear) pursuit progress toward the predicted target minus per-hop and heading-reversal costs, with a small bonus for stands the player demonstrably used. A route that lands back beside anywhere already walkable on the route is a loop and is never produced. When the target is at or above launch height, a first-hop descent is excluded whenever a bounded elevated continuation exists. Corridor validation and safe-stand probing have hard per-plan budgets.

`ParkourRouteCommitment` retains the chosen route across landings. Each later hop is rebuilt from Named's actual stand and revalidated live; the route is replanned when exhausted, idle, stale, off-route, when the player turns away, when the remainder no longer closes the gap, or when it would descend under an elevated target.

Execution still goes through `PlayerParkourReplay` (APPROACH run-up -> TAKEOFF at the takeoff cell's forward edge -> STEER -> COMPLETE/ABORT), so autonomous selection does not duplicate movement execution and `CrossedTraversalGoal` keeps MOVE ownership.

The intended loop is:

```text
player motion -> predicted target -> bounded route search -> route commitment
  -> run-up + physical jump -> land -> continue retained route or replan
```

Autonomous reasoning is intentionally local (a few hops within a small radius), not a global forest-wide route solver.

## Terrain modification

Building and breaking are fallbacks, not preferred substitutes for natural movement.

Terrain-changing work must be revalidated against the live world immediately before commitment. Preserve construction budgets, claims/leases, safety envelopes, and cancellation semantics when touching this area.

## Debugging principle

For behavioral regressions, locate the first wrong transition rather than repairing a later symptom. Add the smallest deterministic regression that proves the wrong choice, then fix the component that owns that decision.

## Current review hotspots

These are areas worth scrutiny, not automatic rewrite targets:

- autonomous candidate ranking, beam pruning and budget truncation,
- `startsAcrossGap(...)` and run-up support geometry on irregular/diagonal leaf structures,
- route scoring on canopy routes longer than the bounded lookahead,
- demonstrated-versus-autonomous parkour selection,
- autonomous retry suppression around equivalent failed jumps.

Do not change them from theory alone. Reproduce a concrete bad transition first.
