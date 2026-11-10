#!/usr/bin/env python3
"""Copy read-only P43 isolated experiment logs into private cloud research evidence."""
import argparse
import hashlib
import io
import json
import re
import tarfile
from pathlib import Path

EXCLUDED={'.git','.gradle','run','world','world_nether','world_the_end','cache','__pycache__','region','playerdata'}
TOKEN=re.compile(rb'ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|glpat-[A-Za-z0-9_\-]{16,}|-----BEGIN (?:RSA|EC|OPENSSH|PRIVATE) PRIVATE KEY-----|(?:rcon\.password|rcon_password)\s*[=:]\s*[^\s"\x27]{6,}', re.I)

def sha(f):return hashlib.sha256(f.read_bytes()).hexdigest()

def main():
 p=argparse.ArgumentParser()
 p.add_argument('--source-root',required=True,type=Path)
 p.add_argument('--output-root',type=Path,default=Path('research'))
 a=p.parse_args()
 base=a.source_root.resolve()/'build/p43-engineering-20261109'
 out=a.output_root.resolve()
 files=[]; blocked=[]
 for f in base.rglob('*.log'):
  if not f.is_file() or f.is_symlink() or f.stat().st_size>20_000_000:continue
  rel=f.relative_to(base)
  if set(rel.parts)&EXCLUDED:continue
  data=f.read_bytes()
  if TOKEN.search(data):blocked.append(rel.as_posix());continue
  files.append((rel.as_posix(),f))
 files.sort()
 archive=out/'p43-research-logs-20261109.tar.gz'
 with tarfile.open(archive,'w:gz',compresslevel=6) as tf:
  for rel,f in files:
   data=f.read_bytes()
   ti=tarfile.TarInfo(rel);ti.size=len(data);ti.mtime=0;ti.uid=ti.gid=0;ti.mode=0o644
   tf.addfile(ti,io.BytesIO(data))
 mf=out/'EXPERIMENT_SNAPSHOT_MANIFEST.json'
 d=json.loads(mf.read_text('utf-8'))
 d['p43_logs']={'archive':archive.name,'archive_sha256':sha(archive),'files':len(files),'archive_bytes':archive.stat().st_size,'excluded_secret_like':blocked}
 mf.write_text(json.dumps(d,indent=2,sort_keys=True)+'\n',encoding='utf-8')
 print(json.dumps(d['p43_logs'],indent=2))

if __name__=='__main__':main()
