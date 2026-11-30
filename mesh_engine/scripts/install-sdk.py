"""Verified Python download fallback for hosts where sdkmanager HTTPS stalls.

Uses Google repository metadata, validates archive checksums, and writes native SDK
localPackage metadata. Android SDK licenses must already have been accepted.
"""
import copy
import hashlib
import pathlib
import shutil
import sys
import urllib.request
import xml.etree.ElementTree as ET
import zipfile
from concurrent.futures import ThreadPoolExecutor

ROOT = pathlib.Path(__file__).resolve().parent.parent
SDK = ROOT / '.tooling' / 'sdk'
DOWNLOADS = ROOT / '.tooling' / 'downloads'
MAIN = 'https://dl.google.com/android/repository/'
IMAGES = 'https://dl.google.com/android/repository/sys-img/android/'

def local_name(tag):
    return tag.split('}')[-1]

def child(node, name):
    return next((n for n in node if local_name(n.tag) == name), None)

def fetch(url):
    return urllib.request.urlopen(url, timeout=60)

def download_large(url, downloaded, size):
    """Fetch bounded verified ranges concurrently; retain partial work for retries."""
    offset = downloaded.stat().st_size if downloaded.exists() else 0
    ranges = [(start, min(start + 20 * 1024 * 1024, size) - 1)
              for start in range(offset, size, 20 * 1024 * 1024)]
    def download_range(bounds):
        start, end = bounds
        chunk = downloaded.with_name(f'{downloaded.name}.{start}-{end}.chunk')
        if chunk.exists() and chunk.stat().st_size == end - start + 1:
            return chunk
        partial = chunk.with_suffix('.part')
        request = urllib.request.Request(url, headers={'Range': f'bytes={start}-{end}'})
        with fetch(request) as response, partial.open('wb') as output:
            if response.status != 206 or response.headers.get('Content-Range') != f'bytes {start}-{end}/{size}':
                raise RuntimeError('Server did not honor bounded range request')
            shutil.copyfileobj(response, output)
        if partial.stat().st_size != end - start + 1:
            raise RuntimeError('Incomplete SDK range')
        partial.replace(chunk)
        print(f'Range {start // 1024 // 1024}-{end // 1024 // 1024} MB ready', flush=True)
        return chunk
    with ThreadPoolExecutor(max_workers=8) as pool:
        chunks = list(pool.map(download_range, ranges))
    with downloaded.open('ab') as output:
        for chunk in chunks:
            with chunk.open('rb') as source:
                shutil.copyfileobj(source, output)

def install(name):
    is_image = name.startswith('system-images;')
    base = (IMAGES if ';default;' in name else 'https://dl.google.com/android/repository/sys-img/google_apis/') if is_image else MAIN
    index = 'sys-img2-3.xml' if is_image else 'repository2-3.xml'
    metadata = fetch(base + index).read()
    # Preserve xsi:type namespace prefixes used in Android package metadata.
    import io
    for _, pair in ET.iterparse(io.BytesIO(metadata), events=('start-ns',)):
        if pair[0] != '':
            ET.register_namespace(*pair)
    repository = ET.fromstring(metadata)
    package = next(n for n in repository if local_name(n.tag) == 'remotePackage' and n.attrib['path'] == name)
    archives = child(package, 'archives')
    archive = next(a for a in archives if child(a, 'host-os') is None or child(a, 'host-os').text == 'windows')
    complete = child(archive, 'complete')
    url = child(complete, 'url').text
    url = url if url.startswith('https://') else base + url
    destination = SDK.joinpath(*name.split(';'))
    downloaded = DOWNLOADS / url.rsplit('/', 1)[-1]
    size = int(child(complete, 'size').text)
    checksum = child(complete, 'checksum')
    algorithm = checksum.get('type', 'sha1')
    print(f'{name}: {size // 1024 // 1024} MB from {url}', flush=True)
    if size > 100 * 1024 * 1024 and (not downloaded.exists() or downloaded.stat().st_size != size):
        download_large(url, downloaded, size)
    elif not downloaded.exists() or downloaded.stat().st_size != size:
        offset = downloaded.stat().st_size if downloaded.exists() else 0
        request = urllib.request.Request(url, headers={'Range': f'bytes={offset}-'} if offset else {})
        response = fetch(request)
        if response.status != 206:
            offset = 0
        with response, downloaded.open('ab' if offset else 'wb') as output:
            transferred = offset
            while block := response.read(64 * 1024):
                output.write(block)
                transferred += len(block)
                if transferred % (20 * 1024 * 1024) == 0:
                    print(f'{name}: {transferred // 1024 // 1024} MB', flush=True)
    with downloaded.open('rb') as downloaded_file:
        actual = hashlib.file_digest(downloaded_file, algorithm).hexdigest()
    if downloaded.stat().st_size != size or actual != checksum.text:
        raise RuntimeError(f'Checksum/size mismatch for {name}')
    destination.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(downloaded) as archive_file:
        for member in archive_file.infolist():
            relative = pathlib.PurePosixPath(member.filename)
            if len(relative.parts) < 2:
                continue
            relative = pathlib.Path(*relative.parts[1:])
            target = (destination / relative).resolve()
            if not target.is_relative_to(destination.resolve()):
                raise RuntimeError('Unsafe archive member')
            if member.is_dir():
                target.mkdir(parents=True, exist_ok=True)
            else:
                target.parent.mkdir(parents=True, exist_ok=True)
                with archive_file.open(member) as source, target.open('wb') as output:
                    shutil.copyfileobj(source, output)
    local = copy.deepcopy(package)
    local.tag = 'localPackage'
    for item in list(local):
        if local_name(item.tag) in ('archives', 'channelRef'):
            local.remove(item)
    root = ET.Element(repository.tag, {k: v for k, v in repository.attrib.items()})
    # ElementTree omits namespaces used only inside xsi:type attribute values.
    license_id = child(local, 'uses-license').get('ref') if child(local, 'uses-license') is not None else None
    for item in repository:
        if local_name(item.tag) == 'license' and item.get('id') == license_id:
            root.append(copy.deepcopy(item))
    root.append(local)
    used_namespaces = set()
    for element in root.iter():
        for qualified_name in (element.tag, *element.attrib.keys()):
            if qualified_name.startswith('{'):
                used_namespaces.add(qualified_name[1:].split('}')[0])
    for _, (key, value) in ET.iterparse(io.BytesIO(metadata), events=('start-ns',)):
        if key and value not in used_namespaces:
            root.set('xmlns:' + key, value)
    ET.ElementTree(root).write(destination / 'package.xml', encoding='utf-8', xml_declaration=True)
    with (ROOT / 'docs' / 'evidence' / 'phase-00-sdk-packages.txt').open('a') as evidence:
        evidence.write(f'{name} | {url} | {algorithm}:{actual} | {size} bytes\n')
    print(f'{name}: verified and installed', flush=True)

if __name__ == '__main__':
    if not (SDK / 'licenses' / 'android-sdk-license').exists():
        raise SystemExit('First review/accept SDK licenses with sdkmanager --licenses')
    for requested in sys.argv[1:]:
        install(requested)
