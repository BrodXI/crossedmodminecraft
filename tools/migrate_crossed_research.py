#!/usr/bin/env python3
"""Archive isolated Crossed Nomad source trees and source-locked research evidence.

Reads source only. Does not modify local mod, tests, Minecraft instances, worlds, or logs.
Run from the repository: python tools/migrate_crossed_research.py --source-root <local-root>
"""
import argparse
import hashlib
import io
import json
import re
import tarfile
from pathlib import Path

SECRET = [re.compile(p, re.I) for p in [
    rb'ghp_[A-Za-z0-9]{20,}', rb'github_pat_[A-Za-z0-9_]{20,}',
    rb'glpat-[A-Za-z0-9_\-]{16,}', rb'-----BEGIN (?:RSA|EC|OPENSSH|PRIVATE) PRIVATE KEY-----',
    rb'(?:sk-proj|sk-test|sk-live)-[A-Za-z0-9_\-]{20,}',
    rb'(?:rcon.password|rcon_password)\s*[=:]\s*[^\s"\x27]{6,}'
]]
EXCLUDED = {'.git', '.gradle', '__pycache__', 'build', 'run', 'world', 'world_nether',
            'world_the_end', 'logs', 'mods', 'crash-reports', 'region', 'stats', 'advancements',
            'playerdata', 'cache', 'server', 'node_modules'}
SETTINGS = ('build.gradle', 'settings.gradle', 'gradle.properties', 'gradle/wrapper/gradle-wrapper.properties')
EVIDENCE_SUFFIXES = {'.json', '.md', '.py', '.ps1', '.txt', '.csv', '.tsv'}


def sha(data): return hashlib.sha256(data).hexdigest()

def secure_regular(file): return file.is_file() and not file.is_symlink()

def input_files(candidate):
    result=[]
    for sub in SETTINGS:
        f=candidate/sub
        if secure_regular(f): result.append((sub, f))
    for f in (candidate/'src').rglob('*'):
        if secure_regular(f) and not set(f.relative_to(candidate).parts) & EXCLUDED:
            result.append((f.relative_to(candidate).as_posix(), f))
    return sorted(result)

def write_tar(out, members):
    with tarfile.open(out, 'w:gz', compresslevel=6, format=tarfile.PAX_FORMAT) as tf:
        for arc, f in members:
            data=f.read_bytes()
            info=tarfile.TarInfo(arc)
            info.size=len(data)
            info.mode=0o644
            info.mtime=0
            info.uid=info.gid=0
            info.uname=info.gname=''
            tf.addfile(info, io.BytesIO(data))

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--source-root', required=True, type=Path)
    ap.add_argument('--output-root', type=Path, default=Path('research'))
    args=ap.parse_args()
    source=args.source_root.resolve()
    out=args.output_root.resolve()
    snapshots=out/'experimental-sources'
    snapshots.mkdir(parents=True, exist_ok=True)
    manifest={'schema':1,'description':'Exact source-only snapshots from isolated research candidate directories. No caches, worlds, binaries, server configs or installed JARs. Not release-qualified.', 'snapshots':[], 'duplicates':[], 'excluded_secret_like_evidence':[]}
    seen={}
    candidates=[d for d in (source/'build').iterdir() if d.is_dir() and ((d/'src/main').is_dir() or (d/'src/gametest').is_dir())]
    for candidate in sorted(candidates):
        members=input_files(candidate)
        if not members: continue
        h=hashlib.sha256()
        total=0
        for path,f in members:
            data=f.read_bytes()
            if any(p.search(data) for p in SECRET):
                raise RuntimeError(f'Secret-like content in candidate source: {candidate.name}/{path}')
            h.update(path.encode('utf-8')+b'\0'+hashlib.sha256(data).digest())
            total+=len(data)
        tree_sha=h.hexdigest()
        meta={'name':candidate.name,'origin_relative':'build/'+candidate.name,'tree_sha256':tree_sha,'source_files':len(members),'uncompressed_bytes':total}
        if tree_sha in seen:
            meta['archive']=seen[tree_sha]['archive']
            meta['duplicate_of']=seen[tree_sha]['name']
            manifest['duplicates'].append(meta)
        else:
            archive=candidate.name+'.tar.gz'
            dest=snapshots/archive
            write_tar(dest,members)
            meta['archive']='experimental-sources/'+archive
            meta['archive_sha256']=sha(dest.read_bytes())
            meta['archive_bytes']=dest.stat().st_size
            seen[tree_sha]=meta
            manifest['snapshots'].append(meta)
    # Source-locked experiment reports, receipts and reproducibility scripts, without Minecraft worlds.
    engineering=source/'build/p43-engineering-20261109'
    evidence=[]
    excluded=[]
    for f in engineering.rglob('*'):
        if not secure_regular(f) or f.suffix.lower() not in EVIDENCE_SUFFIXES or f.stat().st_size>8_000_000: continue
        rel=f.relative_to(engineering)
        if set(rel.parts) & EXCLUDED: continue
        data=f.read_bytes()
        if any(p.search(data) for p in SECRET):
            excluded.append(rel.as_posix()); continue
        evidence.append((rel.as_posix(),f))
    evidence=sorted(evidence)
    if evidence:
        ev_archive=out/'p43-research-evidence-text-20261109.tar.gz'
        write_tar(ev_archive,evidence)
        manifest['p43_evidence']={'archive':ev_archive.name,'archive_sha256':sha(ev_archive.read_bytes()),'files':len(evidence),'archive_bytes':ev_archive.stat().st_size,'excluded_secret_like':excluded}
    manifest['excluded_secret_like_evidence']=excluded
    path=out/'EXPERIMENT_SNAPSHOT_MANIFEST.json'
    path.write_text(json.dumps(manifest,indent=2,sort_keys=True)+'\n',encoding='utf-8')
    print(json.dumps({'snapshot_dirs':len(candidates),'unique_source_archives':len(manifest['snapshots']),'duplicates':len(manifest['duplicates']),'snapshot_archive_bytes':sum(x['archive_bytes'] for x in manifest['snapshots']),'p43_evidence':manifest.get('p43_evidence'),'excluded_secret_like_count':len(excluded)},indent=2))

if __name__=='__main__': main()
