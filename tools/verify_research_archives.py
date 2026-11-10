#!/usr/bin/env python3
"""Verify manifest hashes and contents of every archived Crossed source candidate."""
import hashlib
import json
import tarfile
from pathlib import Path


def sha(data):return hashlib.sha256(data).hexdigest()


def main():
 root=Path(__file__).resolve().parent.parent/'research'
 m=json.loads((root/'EXPERIMENT_SNAPSHOT_MANIFEST.json').read_text('utf-8'))
 for entry in m['snapshots']+m.get('nested_snapshots',[]):
  archive=root/entry['archive']
  assert sha(archive.read_bytes())==entry['archive_sha256'],archive
  digest=hashlib.sha256();num=0;size=0
  with tarfile.open(archive,'r:gz') as tf:
   for member in tf:
    assert member.isfile() and not member.name.startswith('/') and '..' not in Path(member.name).parts,member.name
    data=tf.extractfile(member).read()
    digest.update(member.name.encode()+b'\0'+hashlib.sha256(data).digest())
    num+=1;size+=len(data)
  assert digest.hexdigest()==entry['tree_sha256'],entry['name']
  assert num==entry['source_files'] and size==entry['uncompressed_bytes'],entry['name']
 for alias in m['duplicates']+m.get('nested_duplicates',[]):
  canonical=next(x for x in m['snapshots']+m.get('nested_snapshots',[]) if x['archive']==alias['archive'])
  assert canonical['tree_sha256']==alias['tree_sha256'],alias['name']
 for key in ('p43_evidence','p43_logs','p43_standalone_code'):
  info=m[key];f=root/info['archive']
  assert sha(f.read_bytes())==info['archive_sha256'],key
  with tarfile.open(f,'r:gz') as tf:
   names=[x.name for x in tf.getmembers() if x.isfile()]
  assert len(names)==info['files'],key
 print(f'VERIFIED: {len(m["snapshots"])+len(m.get("nested_snapshots",[]))} complete unique source archives, {len(m["duplicates"])+len(m.get("nested_duplicates",[]))} aliases, {m["p43_evidence"]["files"]} structured evidence files, and {m["p43_logs"]["files"]} retained experiment logs')

if __name__=='__main__':main()
