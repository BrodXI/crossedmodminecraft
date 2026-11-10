#!/usr/bin/env python3
"""Restore an archived exact experimental Crossed Nomad source tree in ephemeral CI.

Intentionally refuses to replace sources outside GitHub Actions. Existing installed
Minecraft worlds and the user's local mod working tree must never be touched.
"""
import argparse
import hashlib
import json
import os
import shutil
import tarfile
from pathlib import Path


def main():
    p=argparse.ArgumentParser()
    p.add_argument('candidate',help='One exact snapshot name from research/EXPERIMENT_SNAPSHOT_MANIFEST.json')
    p.add_argument('--ci',action='store_true',help='Required opt-in for CI-only source replacement')
    args=p.parse_args()
    if not args.ci or os.environ.get('GITHUB_ACTIONS')!='true':
        p.error('Refusing to replace sources outside GitHub Actions CI')
    root=Path(__file__).resolve().parent.parent
    if not (root/'.git').exists(): p.error('Expected checked-out Git repository')
    manifest=json.loads((root/'research/EXPERIMENT_SNAPSHOT_MANIFEST.json').read_text('utf-8'))
    choices=manifest['snapshots']+manifest['duplicates']+manifest.get('nested_snapshots',[])+manifest.get('nested_duplicates',[])
    item=next((x for x in choices if x['name']==args.candidate),None)
    if item is None: p.error('Unknown candidate name; see research manifest')
    archive=root/'research'/item['archive']
    if not archive.resolve().is_relative_to((root/'research').resolve()): p.error('Invalid archive path')
    archive_sha=hashlib.sha256(archive.read_bytes()).hexdigest()
    original=next(x for x in manifest['snapshots']+manifest.get('nested_snapshots',[]) if x['archive']==item['archive'])
    if archive_sha!=original['archive_sha256']: p.error('Archive checksum mismatch')
    with tarfile.open(archive,mode='r:gz') as tf:
        members=tf.getmembers()
        for m in members:
            pp=Path(m.name)
            if not m.isfile() or pp.is_absolute() or '..' in pp.parts or m.name.startswith(('/', '\\')):
                p.error('Invalid tar member')
            if not (pp.parts[0]=='src' or m.name in ('build.gradle','settings.gradle','gradle.properties','gradle/wrapper/gradle-wrapper.properties')):
                p.error('Unexpected archive member')
        shutil.rmtree(root/'src')
        for m in members:
            target=(root/m.name).resolve()
            if not target.is_relative_to(root.resolve()): p.error('Tar path escaped checkout')
            target.parent.mkdir(parents=True,exist_ok=True)
            with tf.extractfile(m) as src, target.open('wb') as dst:
                shutil.copyfileobj(src,dst)
    print('Restored candidate '+args.candidate+' from verified archive '+item['archive']+'; source-only.')


if __name__=='__main__':main()
