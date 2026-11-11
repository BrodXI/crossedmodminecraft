#!/usr/bin/env python3
"""Diagnostic-only observer on the unchanged open-bank water64 fixture."""
import argparse
import json

import run_water64 as water

w = water.w
original_patches = w.patches

def telemetry(source):
    s = water.stage_telemetry(source)
    s = w.once(s, "    private static final double[][] DEPTH = new double[MAX][N];",
               "    private static final double[][] DEPTH = new double[MAX][N];\n"
               "    private static final String[][] EXIT_DIAG = new String[MAX][N];")
    s = w.once(s, "            double dx = X[f][i] - PX[f]",
               """            if (f >= 120 && f % 4 == 0) {
                String value = named.getTraversalGoal().water64ExitDiagnostic();
                EXIT_DIAG[f][i] = java.util.Base64.getEncoder().encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            double dx = X[f][i] - PX[f]""")
    s = w.once(s, 'ground,dist,wet,swim,fluid_height\\n");',
               'ground,dist,wet,swim,fluid_height,exit_diagnostic_base64\\n");')
    s = w.once(s, '+DEPTH[f][i]+"\\n");',
               '+DEPTH[f][i]+","+(EXIT_DIAG[f][i]==null?"":EXIT_DIAG[f][i])+"\\n");')
    return s

def patches():
    paths, sites = original_patches()
    paths[w.GOAL] = w.once(paths[w.GOAL],
        "public boolean isWaterExitActive() { return this.waterExit.isActive(); }",
        """public boolean isWaterExitActive() { return this.waterExit.isActive(); }
    String water64ExitDiagnostic() {
        return "active=" + this.waterExit.isActive()
                + "|nextPlan=" + this.nextTerrainPlanAt
                + "|now=" + this.mob.getWorld().getTime()
                + "|waterSource=" + this.waterExit.isAtWaterSource()
                + "|" + this.waterExit.water64Diagnostic();
    }""")
    service = w.AI / "CrossedWaterExitService.java"
    paths[service] = w.once(service.read_text(encoding="utf8"),
        "String debug() { return this.executor.debug(); }",
        "String debug() { return this.executor.debug(); }\n"
        "    String water64Diagnostic() { return this.executor.water64Diagnostic(); }")
    executor = w.AI / "CrossedTerrainActionExecutor.java"
    paths[executor] = w.once(executor.read_text(encoding="utf8"), "\tString debug() {",
        """    String water64Diagnostic() {
        long now = this.mob.getWorld().getTime();
        String route = this.plan == null || this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()
                ? "none" : this.plan.actions().get(this.actionIndex).sourcePos().toShortString()
                    + "->" + this.plan.actions().get(this.actionIndex).standPos().toShortString();
        return debug() + "|route=" + route
                + "|claimWait=" + (this.claimWaitExpiresAt > now)
                + "|obstacleWait=" + (this.dynamicObstacleWaitExpiresAt > now)
                + "|claimed=" + this.claimedActionIndex
                + "|initialized=" + this.initializedActionIndex
                + "|progressAt=" + this.lastMoveProgressAt;
    }

\tString debug() {""")
    return paths, sites

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    w.stage_fixture = water.stage_fixture
    w.stage_telemetry = telemetry
    w.summarize = water.summarize
    w.patches = patches
    if args.verify_only:
        water.verify_source()
        _, sites = patches()
        print("WATER64_DIAGNOSTIC_LOCKS_OK", json.dumps(sites), w.cloud.git_sha())
    else:
        w.run()
