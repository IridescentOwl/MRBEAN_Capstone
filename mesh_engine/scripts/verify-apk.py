"""Ensure lab private keys and host-only database libraries are excluded from the APK."""
from pathlib import Path
import hashlib
import zipfile

root=Path(__file__).resolve().parent.parent
apk=root/'artifacts/mrbean-foundations-debug.apk'
private_keys=list((root/'.tooling/lab-authority').glob('*-private.der'))
if len(private_keys)!=3:
    raise SystemExit('Expected isolated issuer/recipient/ingest lab key files for the exclusion check')
with zipfile.ZipFile(apk) as archive:
    names=archive.namelist()
    assert 'assets/lab/issuer-public.der' in names
    assert 'assets/lab/recipient-public.der' in names
    assert 'assets/lab/ingest-public.der' in names
    assert not any('private.der' in name or 'sqlite-jdbc' in name or name.endswith('.dll') for name in names)
    secrets=[key.read_bytes() for key in private_keys]
    for name in names:
        data=archive.read(name)
        assert not any(secret in data for secret in secrets), f'Private key leaked into {name}'
        if name.endswith('.dex'):
            assert b'Lorg/sqlite/' not in data, 'Host-only JDBC classes leaked into APK'
print('PASS: debug APK contains public lab trust assets only; no issuer/recipient/ingest private keys or host JDBC library')
print('APK SHA256:',hashlib.sha256(apk.read_bytes()).hexdigest())
