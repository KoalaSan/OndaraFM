"""Generate CycloneDX from Gradle's resolved debug runtime and bundled C libraries."""
import json
from pathlib import Path
from urllib.parse import quote

root = Path(__file__).resolve().parents[1]
apk_metadata = root / 'app/build/outputs/apk/debug/output-metadata.json'
app_version = json.loads(apk_metadata.read_text())['elements'][0]['versionName']
modules = (root / 'app/build/reports/runtime-components.txt').read_text().splitlines()
components = []
for item in modules:
    group, name, version = item.split(':')
    purl = f'pkg:maven/{quote(group)}/{quote(name)}@{quote(version)}'
    components.append({
        'type': 'library', 'group': group, 'name': name, 'version': version,
        'purl': purl, 'bom-ref': purl,
    })
for name, revision, license_id, url in [
    ('rtl-sdr', '797f8143266d983c56d8f35d2d442527529dd8a5', 'GPL-2.0-or-later', 'https://github.com/osmocom/rtl-sdr'),
    ('libusb', '1.0.29', 'LGPL-2.1-or-later', 'https://github.com/libusb/libusb'),
]:
    components.append({
        'type': 'library', 'name': name, 'version': revision, 'bom-ref': name,
        'licenses': [{'license': {'id': license_id}}],
        'externalReferences': [{'type': 'vcs', 'url': url}],
    })
sbom = {
    'bomFormat': 'CycloneDX', 'specVersion': '1.6', 'version': 1,
    'metadata': {'component': {'type': 'application', 'name': 'Ondara FM', 'version': app_version,
                               'purl': f'pkg:generic/ondara-fm@{app_version}', 'bom-ref': 'ondara-fm'}},
    'components': components,
    'dependencies': [{'ref': 'ondara-fm', 'dependsOn': [part['bom-ref'] for part in components]}],
}
(root / 'docs/ondara-fm.cdx.json').write_text(json.dumps(sbom, indent=2) + '\n')
print(f'{len(components)} components')
