#!/usr/bin/env python3
"""Prepare update.json from an externally authorized, persistently signed Ondara FM production APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('apk', type=Path)
p.add_argument('--aapt', required=True)
p.add_argument('--apksigner', required=True)
p.add_argument('--expected-cert-sha256', required=True)
p.add_argument('--output', type=Path, default=Path('update.json'))
a = p.parse_args()
expected = a.expected_cert_sha256.replace(':', '').lower()
if not re.fullmatch(r'[0-9a-f]{64}', expected): raise SystemExit('Invalid authorized certificate fingerprint')
if not re.fullmatch(r'[A-Za-z0-9._-]+\.apk', a.apk.name): raise SystemExit('Invalid APK asset name')
cert = subprocess.check_output([a.apksigner, 'verify', '--print-certs', str(a.apk)], text=True)
assert re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)', cert) == [expected], 'Signer mismatch'
badging = subprocess.check_output([a.aapt, 'dump', 'badging', str(a.apk)], text=True)
m = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
assert m and m[1] == 'com.buddyapps.ondarafm' and int(m[2]) > 27 and re.fullmatch(r'\d+\.\d+\.\d+', m[3]), 'Not a valid Ondara FM production identity/version'
assert 'application-debuggable' not in badging, 'Do not publish debug builds'
with a.apk.open('rb') as f:
    sha = hashlib.file_digest(f, 'sha256').hexdigest()
a.output.write_text(json.dumps(dict(packageName=m[1], versionCode=int(m[2]), versionName=m[3], apkName=a.apk.name, sha256=sha), indent=2)+'\n')
print('Verified production identity, signer and digest; wrote update.json. Nothing published.')
