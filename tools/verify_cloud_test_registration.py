#!/usr/bin/env python3
"""Fail-closed static discovery receipt for Crossed Java 21 cloud tests.

Pure Python, read-only relative to all source and Minecraft worlds. Designed to
run after optional immutable archive restoration but before Gradle. A green CI
cannot claim full coverage if annotated Fabric classes were never registered.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
GAME_ANNOTATION = re.compile(r"(?m)^\s*@GameTest\b")
UNIT_ANNOTATION = re.compile(r"(?m)^\s*@(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b")
SKIP_ANNOTATION = re.compile(r"(?m)^\s*@(?:Disabled|Ignore)\b")


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def inventory(root: Path, candidate: str | None = None) -> dict:
    root = root.resolve()
    gametest_root = root / "src/gametest/java"
    mod_json = root / "src/gametest/resources/fabric.mod.json"
    if not gametest_root.is_dir() or not mod_json.is_file():
        raise RuntimeError("Fabric test source and manifest must exist")
    manifest = json.loads(mod_json.read_text(encoding="utf-8-sig"))
    registered = manifest["entrypoints"]["fabric-gametest"]
    if not isinstance(registered, list) or not registered or len(set(registered)) != len(registered):
        raise RuntimeError("Empty or duplicate Fabric GameTest entrypoint classes")
    discovered: dict[str, int] = {}
    optional: dict[str, int] = {}
    annotated = 0
    for source in sorted(gametest_root.rglob("*.java")):
        raw = source.read_text(encoding="utf-8-sig")
        count = len(GAME_ANNOTATION.findall(raw))
        if not count:
            continue
        rel = source.relative_to(gametest_root).with_suffix("")
        class_name = ".".join(rel.parts)
        discovered[class_name] = count
        annotated += count
        optional_count = len(re.findall(r"@GameTest\s*\([^)]*\brequired\s*=\s*false", raw, re.S))
        if optional_count:
            optional[class_name] = optional_count
    missing = sorted(set(discovered) - set(registered))
    absent = sorted(set(registered) - set(discovered))
    registered_count = sum(discovered.get(name, 0) for name in registered)
    problems = []
    if missing or absent:
        problems.append(f"Unexecuted/unregistered Fabric classes: missing={missing}, absent={absent}")
    if optional:
        problems.append(f"Optional GameTests require explicit audit: {optional}")
    tests = list((root / "src/test/java").rglob("*.java"))
    unit_annotated = sum(len(UNIT_ANNOTATION.findall(f.read_text(encoding="utf-8-sig"))) for f in tests)
    disabled = [f.relative_to(root).as_posix() for f in tests
                if SKIP_ANNOTATION.search(f.read_text(encoding="utf-8-sig"))]
    if disabled:
        problems.append(f"Disabled/ignored JUnit cases require explicit audit: {disabled}")
    if not unit_annotated or not annotated:
        problems.append("Found zero JUnit or Fabric tests")
    source_files = sorted(f for f in (root / "src").rglob("*") if f.is_file())
    digest = hashlib.sha256()
    for file in source_files:
        rel = file.relative_to(root).as_posix()
        digest.update(rel.encode("utf-8") + b"\0" + hashlib.sha256(file.read_bytes()).digest())
    receipt = {
        "schema": 1,
        "status": "STATIC_DISCOVERY_PASS_NOT_A_TEST_RUN" if not problems else "STATIC_DISCOVERY_FAIL_NOT_ALL_TESTS_ENABLED",
        "problems": problems,
        "registered_gametest_class_count": len(registered),
        "registered_gametest_annotation_count": registered_count,
        "all_annotated_gametest_method_count": annotated,
        "unregistered_gametest_annotation_count": annotated - registered_count,
        "source_unit_annotation_count": unit_annotated,
        "unregistered_gametest_classes": missing,
        "registered_without_annotated_tests": absent,
        "optional_gametest_count": sum(optional.values()),
        "disabled_junit_files": disabled,
        "active_source_digest_sha256": digest.hexdigest(),
        "active_source_files": len(source_files),
        "candidate": candidate or None,
        "registered_gametest_classes": discovered,
    }
    return receipt


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--candidate", default=os.environ.get("CROSSED_CANDIDATE", ""))
    ap.add_argument("--receipt", default="build/ci-physical/test-discovery.json")
    args = ap.parse_args()
    receipt = inventory(ROOT, args.candidate)
    path = ROOT / args.receipt
    if not path.resolve().is_relative_to((ROOT / "build").resolve()):
        ap.error("Receipt may only be written under ignored build/ evidence")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(receipt, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"STATIC_GAMETEST_DISCOVERY_{'OK' if not receipt['problems'] else 'FAIL'} classes={receipt['registered_gametest_class_count']} annotated={receipt['registered_gametest_annotation_count']} JUnitAnnotations={receipt['source_unit_annotation_count']} sourceSHA={receipt['active_source_digest_sha256']} candidate={args.candidate!r} problems={receipt['problems']}")
    if receipt["problems"]:
        raise SystemExit(2)


if __name__ == "__main__":
    main()
