#!/usr/bin/env python3
"""Verify native production APK package, version, launcher and unsigned state. Not a publisher."""
import hashlib
import pathlib
import re
import subprocess
import sys
import zipfile

apk, aapt, apksigner = map(pathlib.Path, sys.argv[1:])
source = (pathlib.Path(__file__).resolve().parents[1] / 'app/build.gradle.kts').read_text()
code, = re.findall(r'\bversionCode\s*=\s*(\d+)', source)
name, = re.findall(r'\bversionName\s*=\s*"(\d+\.\d+\.\d+)"', source)
text = subprocess.check_output([str(aapt), 'dump', 'badging', str(apk)], text=True)
assert f"package: name='com.buddyapps.ondarafm' versionCode='{code}' versionName='{name}'" in text
assert "sdkVersion:'28'" in text and "targetSdkVersion:'36'" in text
assert 'application-debuggable' not in text
assert "launchable-activity: name='com.buddyapps.ondarafm.MainActivity'" in text
assert 'android.permission.REQUEST_INSTALL_PACKAGES' in text
assert subprocess.run([str(apksigner), 'verify', str(apk)], capture_output=True).returncode != 0, 'Production validation must be unsigned'
with zipfile.ZipFile(apk) as archive:
    assert archive.testzip() is None
    for abi in ('arm64-v8a', 'x86_64'):
        for lib in ('libondara_usb.so', 'libondara_rtl.so'):
            assert f'lib/{abi}/{lib}' in archive.namelist(), f'missing {abi}/{lib}'
    assert not any(re.fullmatch(r'META-INF/[^/]+\.(?:SF|RSA|DSA|EC)', n, re.I) for n in archive.namelist())
with apk.open('rb') as f:
    print(f'unsigned production {name} ({code}) {apk.stat().st_size} bytes, SHA256 {hashlib.file_digest(f, "sha256").hexdigest()}')
