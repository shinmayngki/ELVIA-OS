#!/usr/bin/env python3
"""Reconstruct and SHA-256 verify the ELVIA OS Design2 Stage56 ZIP.

Run from any working directory: python3 tools/restore_stage56.py
"""
import hashlib
import json
import pathlib
import sys
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
DIRECTORY = ROOT / 'releases' / 'stage56'
MANIFEST = json.loads((DIRECTORY / 'manifest.json').read_text(encoding='utf-8'))
OUT = DIRECTORY / MANIFEST['archive']
SHA = hashlib.sha256()
with OUT.open('wb') as result:
    for item in MANIFEST['parts']:
        part = DIRECTORY / item['file']
        data = part.read_bytes()
        if len(data) != item['size_bytes'] or hashlib.sha256(data).hexdigest() != item['sha256']:
            sys.exit('Part corrupted or incomplete: ' + str(part))
        result.write(data)
        SHA.update(data)
if OUT.stat().st_size != MANIFEST['archive_size_bytes'] or SHA.hexdigest() != MANIFEST['archive_sha256']:
    OUT.unlink(missing_ok=True)
    sys.exit('Reconstructed ZIP checksum mismatch')
with zipfile.ZipFile(OUT) as archive:
    if archive.testzip() is not None or len(archive.namelist()) != MANIFEST['archive_members']:
        OUT.unlink(missing_ok=True)
        sys.exit('ZIP member integrity mismatch')
print('Verified', OUT, 'SHA-256', SHA.hexdigest())