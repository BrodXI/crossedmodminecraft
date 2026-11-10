#!/usr/bin/env python3
"""Archive nested P43 campaign source trees and standalone patches, read-only."""
import argparse
import hashlib
import json
import re
from pathlib import Path
from migrate_crossed_research import SECRET, EXCLUDED, input_files, write_tar, sha

PATCH_EXTENSIONS={'.java','.gradle','.snbt','.patch','.diff','.sh','.yml','.yaml'}

def main():
 p=argparse.ArgumentParser()
 p.add_argument('--source-root',required=True,type=Path)
 p.add_argument('--output-root',type=Path,default=Path('research'))
 a=p.parse_args()
 project=a.source_root.resolve()
 base=project/'build/p43-engineering-20261109'
 out=a.output_root.resolve()
 folder=out/'nested-experimental-sources'
 folder.mkdir(parents=True,exist_ok=True)
 manifest_path=out/'EXPERIMENT_SNAPSHOT_MANIFEST.json'
 manifest=json.loads(manifest_path.read_text('utf-8'))
 canonical={e['tree_sha256']:e for e in manifest['snapshots']}
 unique=[];aliases=[];candidate_count=0
 for src in sorted(base.rglob('src')):
  if not src.is_dir() or not ((src/'main').is_dir() or (src/'gametest').is_dir()):continue
  rel=src.relative_to(base)
  if set(rel.parts)&EXCLUDED:continue
  candidate=src.parent
  files=input_files(candidate)
  if not files:continue
  candidate_count+=1
  relname='p43-engineering-20261109/'+candidate.relative_to(base).as_posix()
  h=hashlib.sha256();byte_count=0
  for name,f in files:
   data=f.read_bytes()
   if any(p.search(data) for p in SECRET):raise RuntimeError('Secret-like content in source: '+relname+'/'+name)
   h.update(name.encode()+b'\0'+hashlib.sha256(data).digest())
   byte_count+=len(data)
  tree_sha=h.hexdigest()
  meta={'name':relname,'origin_relative':'build/'+relname,'tree_sha256':tree_sha,'source_files':len(files),'uncompressed_bytes':byte_count}
  if tree_sha in canonical:
   entry=canonical[tree_sha]
   meta['archive']=entry['archive']
   meta['duplicate_of']=entry['name']
   aliases.append(meta)
  else:
   name=re.sub(r'[^a-zA-Z0-9_-]+','-',candidate.name)[:56]
   suffix=hashlib.sha256(relname.encode()).hexdigest()[:12]
   archive='p43-'+name+'-'+suffix+'.tar.gz'
   dest=folder/archive
   write_tar(dest,files)
   meta['archive']='nested-experimental-sources/'+archive
   meta['archive_sha256']=sha(dest.read_bytes())
   meta['archive_bytes']=dest.stat().st_size
   canonical[tree_sha]=meta
   unique.append(meta)
 manifest['nested_snapshots']=unique
 manifest['nested_duplicates']=aliases
 # Preserve standalone source patches without duplicating full src trees.
 standalone=[];blocked=[]
 for f in sorted(base.rglob('*')):
  if not f.is_file() or f.is_symlink() or f.suffix.lower() not in PATCH_EXTENSIONS or f.stat().st_size>8_000_000:continue
  rel=f.relative_to(base)
  if set(rel.parts)&(EXCLUDED|{'src'}):continue
  data=f.read_bytes()
  if any(p.search(data) for p in SECRET):blocked.append(rel.as_posix());continue
  standalone.append((rel.as_posix(),f))
 if standalone:
  target=out/'p43-standalone-code-and-patches-20261109.tar.gz'
  write_tar(target,standalone)
  manifest['p43_standalone_code']={'archive':target.name,'archive_sha256':sha(target.read_bytes()),'files':len(standalone),'archive_bytes':target.stat().st_size,'excluded_secret_like':blocked}
 manifest_path.write_text(json.dumps(manifest,indent=2,sort_keys=True)+'\n',encoding='utf-8')
 print(json.dumps({'nested_source_trees':candidate_count,'unique_nested_archives':len(unique),'duplicate_of_existing':len(aliases),'nested_archive_bytes':sum(x['archive_bytes'] for x in unique),'standalone_code':manifest.get('p43_standalone_code')},indent=2))

if __name__=='__main__':main()
