#!/usr/bin/env python3
"""Run source-locked P43 64-Named Carpet pursuits only in ephemeral GitHub Actions.

Local mode is strictly read-only --verify-only. Full execution refuses any non-GitHub
host and creates its world under Git-ignored run/ only on a fresh cloud checkout.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import tarfile
import time
import urllib.request
import signal

ROOT = Path(__file__).resolve().parents[2]
EVIDENCE = ROOT / "build" / "cloud64"
ARCHIVE = ROOT / "research" / "p43-research-evidence-text-20261109.tar.gz"
SCENARIOS = {
    "cliff": (
        "campaigns/p43-w7-sourceguard-clean-spawn-cliff-diag-v4-20261109/fixture/stress64_one_target_unprofiled_post.py",
        "2f3f8dfefda8b6a5e6e81ee3f5d2a492f90588461d622071ffc831436ef55a17",
        180,
        "cliffclear_fixed_sixty_four_named_ONE_player_pursuit",
    ),
    "terrace": (
        "p43-terrace-retention-fixturev3-worker6-20261109/stress64_terrace_fixture_v3.py",
        "9857a6be6548d501b8fdf14b54de857b496d399d6e114230cc2bd226550dc0bb",
        480,
        "verticalterraces_fixed_sixty_four_named_ONE_player_pursuit",
    ),
}
CARPET_URL = (
    "https://github.com/gnembon/fabric-carpet/releases/download/1.4.147/"
    "fabric-carpet-1.21-1.4.147%2Bv240613.jar"
)
CARPET_NAME = "fabric-carpet-1.21-1.4.147+v240613.jar"
CARPET_SHA256 = "079fc8a4e073eb24b010ffcc588e59f93b984143e17d8ef19fbb0b6aff0f19d9"


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def fixture_bytes(scenario: str) -> bytes:
    name, expected, _, _ = SCENARIOS[scenario]
    with tarfile.open(ARCHIVE, "r:gz") as tf:
        data = tf.extractfile(name).read()
    if sha(data) != expected:
        raise RuntimeError(f"Immutable {scenario} fixture hash mismatch")
    return data


def git_sha() -> str:
    return subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()


def active_source_receipt() -> dict:
    """Lock actual source bytes, including restored isolated candidate trees."""
    tree = hashlib.sha256()
    files = 0
    for path in sorted((ROOT / "src").rglob("*")):
        if not path.is_file() or path.is_symlink():
            continue
        rel = path.relative_to(ROOT).as_posix()
        tree.update(rel.encode("utf8") + b"\0" + hashlib.sha256(path.read_bytes()).digest())
        files += 1
    candidate = os.environ.get("CROSSED64_CANDIDATE", "").strip()
    details = {"active_source_tree_sha256": tree.hexdigest(), "active_source_files": files,
               "active_candidate_name": candidate or None}
    if candidate:
        manifest = json.loads((ROOT / "research" / "EXPERIMENT_SNAPSHOT_MANIFEST.json").read_text("utf8"))
        entries = manifest["snapshots"] + manifest["duplicates"] + manifest.get("nested_snapshots", []) + manifest.get("nested_duplicates", [])
        item = next((item for item in entries if item["name"] == candidate), None)
        if item is None:
            raise RuntimeError("Unknown source-locked candidate")
        canonical = next(v for v in (manifest["snapshots"] + manifest.get("nested_snapshots", [])) if v["archive"] == item["archive"])
        archive = ROOT / "research" / item["archive"]
        if sha(archive.read_bytes()) != canonical["archive_sha256"]:
            raise RuntimeError("Archive source SHA256 mismatch after restore")
        details["candidate_archive_sha256"] = canonical["archive_sha256"]
        details["candidate_source_tree_SHA256_archive_scheme"] = item["tree_sha256"]
    return details


def server_properties(password: str) -> str:
    # Server bound to localhost on an isolated GitHub-hosted runner. Not for user servers.
    props = {
        "server-ip": "127.0.0.1", "server-port": "25672",
        "enable-rcon": "true", "rcon.port": "25673", "rcon.password": password,
        "online-mode": "false", "enforce-secure-profile": "false",
        "level-name": "cloud64-world", "level-seed": "424242",
        "gamemode": "survival", "difficulty": "normal", "pvp": "false",
        "max-players": "2", "max-world-size": "1000", "spawn-protection": "0",
        "view-distance": "8", "simulation-distance": "8",
        "generate-structures": "false", "white-list": "false",
        "enable-command-block": "true", "motd": "Ephemeral Crossed CI 64-Named",
    }
    return "\n".join(f"{k}={v}" for k, v in props.items()) + "\n"


def setup_ephemeral_server() -> tuple[Path, str]:
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise RuntimeError("Refusing to run a Minecraft server outside GitHub Actions")
    if os.name != "posix" or sys.platform != "linux":
        raise RuntimeError("Only ephemeral GitHub-hosted Linux runners are supported")
    if os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
        raise RuntimeError("Self-hosted or unknown runner refused; use GitHub-hosted free-allowance runner")
    if Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve() != ROOT.resolve():
        raise RuntimeError("Checkout is not the GitHub Actions workspace")
    run = ROOT / "run"
    if run.exists():
        raise RuntimeError("Cloud server run/ already exists: refusing to overwrite any world")
    mods = run / "mods"
    mods.mkdir(parents=True)
    carpet = mods / CARPET_NAME
    with urllib.request.urlopen(urllib.request.Request(CARPET_URL, headers={"User-Agent": "Crossed-private-CI"}), timeout=60) as response:
        content = response.read()
    if sha(content) != CARPET_SHA256:
        raise RuntimeError("Verified official Fabric Carpet 1.4.147 checksum mismatch")
    carpet.write_bytes(content)
    password = secrets.token_hex(24)
    (run / "eula.txt").write_text("eula=true\n", encoding="utf8")
    (run / "server.properties").write_text(server_properties(password), encoding="utf8")
    return run, password


def wait_for_rcon(proc: subprocess.Popen, env: dict[str, str], timeout: int = 420):
    # Do not log the generated password. An unreachable server is infra failure, not green.
    sys.path.insert(0, str(ROOT / "tools" / "cloud64"))
    from rcon_client import Rcon
    stop = time.monotonic() + timeout
    last_error = "not connected"
    while time.monotonic() < stop:
        if proc.poll() is not None:
            raise RuntimeError(f"Fabric runServer exited early ({proc.returncode}); inspect server console log")
        try:
            os.environ.update({k: env[k] for k in env if k.startswith("CROSSED64_RCON_")})
            r = Rcon()
            out = r.cmd("list")
            r.close()
            if "player" in out.lower():
                return
            last_error = out[:100]
        except (OSError, RuntimeError, ConnectionError) as exc:
            last_error = type(exc).__name__
        time.sleep(3)
    raise RuntimeError(f"Timed out waiting for ephemeral Fabric RCON: {last_error}")


def parse_rolling_mspt(raw: str | None) -> dict | None:
    """Carpet `/tick query` exposes the most recent 100 server tick times.

    These quantiles are real server tick timings, but DO NOT represent every
    tick in a 180/480-tick campaign, nor a source-matched performance comparison.
    """
    if not raw:
        return None
    fields = {"mean_mspt": r"Average time per tick:\s*([0-9.]+)ms",
              "p50_mspt": r"P50:\s*([0-9.]+)ms",
              "p95_mspt": r"P95:\s*([0-9.]+)ms",
              "p99_mspt": r"P99:\s*([0-9.]+)ms"}
    values = {}
    for key, pattern in fields.items():
        found = re.search(pattern, raw)
        if not found:
            return None
        values[key] = float(found.group(1))
    sample = re.search(r"sample:\s*(\d+)", raw)
    if sample is None:
        return None
    values["server_tick_sample_count"] = int(sample.group(1))
    values["scope"] = "rolling ending server-tick window, NOT whole campaign"
    return values


def summarize_fixture(scenario: str, fixture_dir: Path, source: str):
    _, _, required_ticks, case_id = SCENARIOS[scenario]
    summary_file = fixture_dir / "summary-unprofiled-post.json"
    samples_file = fixture_dir / "samples-unprofiled-post.json"
    uuid_file = fixture_dir / "64-uuid-endpoint-audit.json"
    if not all(p.is_file() for p in (summary_file, samples_file, uuid_file)):
        raise RuntimeError("Incomplete fixture summary, actual position samples or 64-UUID audit")
    summaries = json.loads(summary_file.read_text("utf8"))
    samples = json.loads(samples_file.read_text("utf8"))
    uuids = json.loads(uuid_file.read_text("utf8"))
    perf = next((x for x in summaries if x.get("case") == case_id), None)
    last = next((x for x in summaries if x.get("case") == "all_64_final_check"), None)
    if not perf or not last:
        raise RuntimeError("No qualified 64-Named moving-player fixture record")
    assertions = {
        "server_ticks": perf.get("server_ticks", 0) >= required_ticks,
        "positive_measured_tps": perf.get("observed_tps", 0) > 0,
        "player_moved_physically": perf.get("player_displacement_blocks", 0) >= 10,
        "player_survival_present": bool(perf.get("fake_players_all_present")),
        "sampled_nameds_present": bool(perf.get("sampled_mobs_present")),
        "sampled_nameds_above_floor": bool(perf.get("sampled_mobs_never_fell")),
        "all64_final_present": bool(last.get("all64_present")),
        "all64_final_safe_y": bool(last.get("all64_safe_y")),
        "all64_original_uuids_stable_between_endpoints": bool(uuids.get("same_original_64_uuids")),
        "actual_position_samples_nonempty": len(samples) > 0,
    }
    if scenario == "terrace":
        assertions["real_vertical_span_3_blocks"] = perf.get("player_vertical_span_blocks", 0) >= 3.0
        assertions["runner_carpet_jump_issued"] = bool(perf.get("player_jump_once_sent"))
        assertions["runner_eastward_motion_50_blocks"] = perf.get("player_x_progress_blocks", 0) >= 50.0
    proof = {
        "schema": 1, "status": "PASS" if all(assertions.values()) else "FAILED_REAL_OR_INCOMPLETE",
        **active_source_receipt(),
        "github_source_commit_sha": source, "scenario": scenario,
        "minecraft_version": "1.21.1", "fabric_carpet_sha256": CARPET_SHA256,
        "fixture_sha256": SCENARIOS[scenario][1],
        "source_locked_archive_sha256": sha(ARCHIVE.read_bytes()),
        "assertions": assertions,
        "measured_tps": perf.get("observed_tps"),
        "reported_mspt_queries": [perf.get("start_tick_query"), perf.get("end_tick_query")],
        "rolling_start_mspt": parse_rolling_mspt(perf.get("start_tick_query")),
        "rolling_end_mspt": parse_rolling_mspt(perf.get("end_tick_query")),
        "whole_campaign_per_tick_mspt_p95_p99_qualified": False,
        "mspt_scope_note": "Carpet query provides genuine rolling last-100 tick mean/P50/P95/P99, not entire 180/480-tick distribution or matched A/B control.",
    }
    (EVIDENCE / "cloud64-verdict.json").write_text(json.dumps(proof, indent=2, sort_keys=True) + "\n", encoding="utf8")
    if not all(assertions.values()):
        raise AssertionError("64-Named cloud fixture did not pass strict reality checks: " + str([k for k,v in assertions.items() if not v]))
    print("CLOUD64_QUALIFIED", json.dumps(proof, sort_keys=True), flush=True)


def run_scenario(scenario: str):
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise RuntimeError("Cloud64 cannot execute Minecraft outside GitHub Actions")
    if EVIDENCE.exists():
        raise RuntimeError("Existing benchmark evidence found; refusing to overwrite it")
    EVIDENCE.mkdir(parents=True)
    fixture_dir = EVIDENCE / "fixture"
    fixture_dir.mkdir()
    source = git_sha()
    fixture_path = fixture_dir / "stress64_one_target_unprofiled_post.py"
    fixture_path.write_bytes(fixture_bytes(scenario))
    shutil.copy2(ROOT / "tools" / "cloud64" / "rcon_client.py", fixture_dir / "rcon_client.py")
    (EVIDENCE / "source-lock.json").write_text(json.dumps({"source_commit": source,
        **active_source_receipt(),
        "scenario": scenario, "fixture_path": SCENARIOS[scenario][0],
        "fixture_sha256": SCENARIOS[scenario][1], "carpet_sha256": CARPET_SHA256}, indent=2) + "\n", encoding="utf8")
    env = os.environ.copy()
    proc: subprocess.Popen | None = None
    server_log = (EVIDENCE / "server-console.log").open("w", encoding="utf8")
    try:
        _, password = setup_ephemeral_server()
        env["CROSSED64_RCON_HOST"] = "127.0.0.1"
        env["CROSSED64_RCON_PORT"] = "25673"
        env["CROSSED64_RCON_PASSWORD"] = password
        env["CROSSED64_EVIDENCE_DIR"] = str(fixture_dir)
        print("Starting isolated loopback Fabric server. Original PC Minecraft is not contacted.", flush=True)
        proc = subprocess.Popen([str(ROOT / "gradlew"), "runServer", "--no-daemon", "--max-workers=2", "--console=plain"],
            cwd=ROOT, env=env, stdout=server_log, stderr=subprocess.STDOUT, start_new_session=True)
        wait_for_rcon(proc, env)
        print("Ephemeral Minecraft RCON authenticated; starting source-locked 64-Named fixture.", flush=True)
        with (EVIDENCE / "fixture-console.log").open("w", encoding="utf8") as output:
            completed = subprocess.run([sys.executable, "-u", str(fixture_path)], cwd=fixture_dir, env=env,
                                       stdout=output, stderr=subprocess.STDOUT, timeout=300)
        if completed.returncode != 0:
            raise RuntimeError(f"Actual 64-Named fixture exited {completed.returncode}; inspect fixture-console.log")
        summarize_fixture(scenario, fixture_dir, source)
    finally:
        server_log.close()
        if proc and proc.poll() is None:
            try:
                if sys.platform == "linux":
                    os.killpg(proc.pid, signal.SIGTERM)
                else:
                    proc.terminate()
                proc.wait(timeout=25)
            except (OSError, subprocess.TimeoutExpired):
                if proc.poll() is None:
                    if sys.platform == "linux": os.killpg(proc.pid, signal.SIGKILL)
                    else: proc.kill()


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--scenario", choices=sorted(SCENARIOS), default="cliff")
    p.add_argument("--verify-only", action="store_true", help="Read-only fixture checksum check: no Minecraft or network")
    args = p.parse_args()
    data = fixture_bytes(args.scenario)
    print(f"FIXTURE_LOCK_OK scenario={args.scenario} sha256={sha(data)} source={git_sha()}")
    if not args.verify_only:
        run_scenario(args.scenario)


if __name__ == "__main__":
    main()
