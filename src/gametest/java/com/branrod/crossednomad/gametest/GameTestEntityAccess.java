package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.GoalSelector;
import net.minecraft.entity.ai.goal.PrioritizedGoal;
import net.minecraft.entity.mob.MobEntity;

/** Test-source-only access to internals that must not become production APIs. */
public final class GameTestEntityAccess {
	private static final Method INIT_GOALS = method(AbstractCrossedEntity.class, "initGoals");
	private static final Method CLEAR_PRIORITY_CIVILIAN_TARGET = method(
			AbstractCrossedEntity.class,
			"clearPriorityCivilianTarget");
	private static final Field TRAVERSAL_GOAL = field(AbstractCrossedEntity.class, "traversalGoal");
	private static final Field GOAL_SELECTOR = field(MobEntity.class, "goalSelector");
	private static final Field TARGET_SELECTOR = field(MobEntity.class, "targetSelector");

	private GameTestEntityAccess() {
	}

	/** Restores clean production registration after TestContext#spawnMob cleared only the goal selector. */
	public static void restoreDefaultGoals(AbstractCrossedEntity mob) {
		try {
			goalSelector(mob).clear(goal -> true);
			((GoalSelector) TARGET_SELECTOR.get(mob)).clear(goal -> true);
			INIT_GOALS.invoke(mob);
		} catch (IllegalAccessException | InvocationTargetException exception) {
			throw new IllegalStateException("Unable to restore production goals for a GameTest fixture", exception);
		}
	}

	public static List<Goal> configuredGoals(AbstractCrossedEntity mob) {
		return goalSelector(mob).getGoals().stream().map(PrioritizedGoal::getGoal).toList();
	}

	public static List<Goal> runningMoveGoals(AbstractCrossedEntity mob) {
		return goalSelector(mob).getGoals().stream()
				.filter(PrioritizedGoal::isRunning)
				.map(PrioritizedGoal::getGoal)
				.filter(goal -> goal.getControls().contains(Goal.Control.MOVE))
				.toList();
	}

	public static void replaceGoals(AbstractCrossedEntity mob, int priority, Goal goal) {
		GoalSelector selector = goalSelector(mob);
		selector.clear(existing -> true);
		selector.add(priority, goal);
	}

	public static void tickGoalSelector(AbstractCrossedEntity mob) {
		goalSelector(mob).tick();
	}

	public static void removeGoal(AbstractCrossedEntity mob, Goal goal) {
		goalSelector(mob).clear(existing -> existing == goal);
	}

	public static void replaceTraversalGoal(AbstractCrossedEntity mob, Goal goal) {
		try {
			TRAVERSAL_GOAL.set(mob, goal);
		} catch (IllegalAccessException exception) {
			throw new IllegalStateException("Unable to replace the GameTest traversal goal", exception);
		}
	}

	public static void clearTargetGoals(AbstractCrossedEntity mob) {
		try {
			((GoalSelector) TARGET_SELECTOR.get(mob)).clear(goal -> true);
			((GameTestTargetIsolation) mob).crossedNomad$setTargetIsolation(true);
			CLEAR_PRIORITY_CIVILIAN_TARGET.invoke(mob);
			mob.setTarget(null);
		} catch (IllegalAccessException | InvocationTargetException exception) {
			throw new IllegalStateException("Unable to isolate target selection for a GameTest fixture", exception);
		}
	}

	private static GoalSelector goalSelector(AbstractCrossedEntity mob) {
		try {
			return (GoalSelector) GOAL_SELECTOR.get(mob);
		} catch (IllegalAccessException exception) {
			throw new IllegalStateException("Unable to inspect the GameTest fixture goal selector", exception);
		}
	}

	private static Field field(Class<?> owner, String name) {
		try {
			Field field = owner.getDeclaredField(name);
			field.setAccessible(true);
			return field;
		} catch (ReflectiveOperationException exception) {
			throw new ExceptionInInitializerError(exception);
		}
	}

	private static Method method(Class<?> owner, String name, Class<?>... parameterTypes) {
		try {
			Method method = owner.getDeclaredMethod(name, parameterTypes);
			method.setAccessible(true);
			return method;
		} catch (ReflectiveOperationException exception) {
			throw new ExceptionInInitializerError(exception);
		}
	}
}
