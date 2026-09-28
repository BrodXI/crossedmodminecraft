# Crossed Nomad Architecture

## Scope

This document records durable architectural constraints. For the latest milestone and exact current behavior, read `HANDOFF.md` and verify against source/tests.

## Traversal ownership

`CrossedTraversalGoal` is the sole purposeful MOVE owner for Named traversal.

Planner/service classes decide what action is appropriate, but they do not create competing movement controllers. Any redesign of MOVE ownership is an explicit architecture change and requires regression coverage.

## Decision hierarchy

Complete safe vanilla navigation is the authoritative default. Parkour or terrain modification should not replace a valid complete route merely because another option looks more direct.

When normal navigation cannot provide a complete safe continuation, the traversal layer may use additional evidence and fallbacks such as:

1. demonstrated player parkour,
2. autonomous local parkour,
3. safe terrain/navigation recovery,
4. construction/breaching fallbacks when natural traversal is insufficient.

The exact current ordering must be verified in `CrossedTraversalGoal` before changing it.

## Parkour architecture

`PlayerParkourTrail` records short-lived evidence of real player jumps.

`PlayerParkourReplay` owns the bounded physical jump state machine. It uses real velocity and `JumpControl`; parkour is not teleportation.

`AutonomousParkourPlanner` selects one bounded local jump and returns only the first hop. Execution still goes through `PlayerParkourReplay`, so autonomous selection does not duplicate movement execution.

The intended loop is:

```text
observe geometry -> select one jump -> physically jump -> land -> replan
```

Current autonomous reasoning is intentionally local, not a global forest-wide route solver.

## Terrain modification

Building and breaking are fallbacks, not preferred substitutes for natural movement.

Terrain-changing work must be revalidated against the live world immediately before commitment. Preserve construction budgets, claims/leases, safety envelopes, and cancellation semantics when touching this area.

## Debugging principle

For behavioral regressions, locate the first wrong transition rather than repairing a later symptom. Add the smallest deterministic regression that proves the wrong choice, then fix the component that owns that decision.

## Current review hotspots

These are areas worth scrutiny, not automatic rewrite targets:

- autonomous candidate ordering and truncation,
- `startsAcrossGap(...)` geometry on irregular/diagonal leaf structures,
- two-hop scoring on canopy routes longer than the bounded lookahead,
- demonstrated-versus-autonomous parkour selection,
- autonomous retry suppression around equivalent failed jumps.

Do not change them from theory alone. Reproduce a concrete bad transition first.
