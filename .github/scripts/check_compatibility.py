"""Compare public APK identities; never forward the GitHub token to artifact storage."""
import io
import os
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


tools = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0'
apk = Path('app/build/outputs/apk/debug/app-debug.apk')


def identity(path):
    certs = subprocess.check_output([str(tools / 'apksigner'), 'verify', '--print-certs', str(path)], text=True)
    certificate = re.search(r'Signer #1 certificate SHA-256 digest: (\w+)', certs).group(1)
    badging = subprocess.check_output([str(tools / 'aapt'), 'dump', 'badging', str(path)], text=True)
    package = re.search(r"package: name='([^']+)' versionCode='(\d+)'", badging)
    return certificate, package.group(1), int(package.group(2))


current = identity(apk)
lines = [f'Package: {current[1]}; versionCode: {current[2]}', 'Signing source: persistent repository test key (explicit Gradle path)']
if current[1] == 'com.krabz.rallyrun.next':
    migration = 'RallyRun Next installs separately from Preview/debug5; existing Preview data is untouched and is not auto-migrated.'
    lines.append(migration)
    print(f'::notice title=Separate Next install::{migration}', flush=True)
opener = urllib.request.build_opener(NoRedirect)
incompatible_next = False
for artifact, name in [(16677212370, 'privacy-v0.25.0-debug35'), (16669710086, 'walking-v0.24.0-debug33'), (16669026151, 'keyboard-v0.23.0-debug32'), (16665754153, 'deletion-v0.22.0-debug31'), (16665432531, 'profiles-v0.21.0-debug30'), (16663403890, 'updater-v0.20.0-debug29'), (16661344539, 'cards-v0.19.0-debug28'), (16661255335, 'recovery-v0.18.0-debug27'), (16660751079, 'friends-v0.17.0-debug26'), (16657789714, 'updater-v0.16.0-debug24'), (16657805968, 'my-ring-v0.15.0-debug23'), (16626244847, 'main-v0.13.0-debug19'), (16625158125, 'main-v0.12.0-debug17'), (16624009721, 'debug15'), (16622573866, 'main-v0.10.0-debug14'), (16620489348, 'debug13'), (16620233278, 'debug12'), (16619591734, 'debug11'), (16619086620, 'debug10'), (16617547859, 'debug9'), (16616728473, 'debug8'), (16615936603, 'debug7'), (16613633707, 'debug4'), (16614402416, 'debug5')]:
    try:
        request = urllib.request.Request(
            f'https://api.github.com/repos/{os.environ["GITHUB_REPOSITORY"]}/actions/artifacts/{artifact}/zip',
            headers={'Authorization': 'Bearer ' + os.environ['GH_TOKEN'], 'Accept': 'application/vnd.github+json'})
        try:
            opener.open(request, timeout=30)
            raise ValueError('Expected artifact redirect')
        except urllib.error.HTTPError as error:
            if error.code != 302:
                raise
            location = error.headers['Location']
        parsed = urllib.parse.urlparse(location)
        if parsed.scheme != 'https' or not (parsed.hostname.endswith('.blob.core.windows.net') or parsed.hostname.endswith('.actions.githubusercontent.com')):
            raise ValueError('Unexpected artifact storage host')
        # No Authorization header is attached to the signed storage request.
        with urllib.request.urlopen(location, timeout=60) as response:
            archive = response.read(100_000_001)
        if len(archive) > 100_000_000:
            raise ValueError('Artifact too large')
        with zipfile.ZipFile(io.BytesIO(archive)) as bundle:
            member = next(item for item in bundle.infolist() if item.filename.endswith('app-debug.apk'))
            if member.file_size > 100_000_000:
                raise ValueError('APK too large')
            previous = Path(os.environ['RUNNER_TEMP']) / f'rallyrun-previous-{artifact}.apk'
            previous.write_bytes(bundle.read(member))
        old = identity(previous)
        same_key = current[0] == old[0]
        same_package = current[1] == old[1]
        newer = current[2] > old[2]
        line = f'{name}: signing_key_matches={same_key}; package_matches={same_package}; newer_version={newer}; update_compatible={same_key and same_package and newer}'
        print(f'::notice title=APK upgrade compatibility::{line}', flush=True)
        lines.append(line)
        if name not in ('debug4', 'debug5') and current[1] == 'com.krabz.rallyrun.next' and not (same_key and same_package and newer):
            incompatible_next = True
    except Exception as error:
        line = f'{name}: comparison unavailable ({type(error).__name__}); no compatibility claim'
        print(f'::warning title=APK upgrade compatibility::{line}', flush=True)
        lines.append(line)

report = apk.parent / 'build-compatibility.txt'
report.write_text('\n'.join(lines) + '\n')
with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as summary:
    summary.write('### APK update compatibility\n```text\n' + '\n'.join(lines) + '\n```\n')
if incompatible_next:
    raise SystemExit('Refusing to publish a Next APK that cannot update a checked Next baseline.')