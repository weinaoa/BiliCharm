"""Package BiliCharm sources and build inputs without local/device test artifacts."""
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
if (root / '.git').exists():
    def git(*args):
        return subprocess.check_output(['git', *args], cwd=root, text=True).strip()

    if git('rev-parse', '--is-shallow-repository') != 'false':
        raise SystemExit('Run git fetch --unshallow before packaging sources.')
    version_hash = git('rev-parse', 'HEAD')
    version_code = git('rev-list', '--count', version_hash)
else:
    version_code = (root / 'version-code.txt').read_text().strip()
    version_hash = (root / 'version-hash.txt').read_text().strip()
version = re.search(r"versionName '([^']+)'", (root / 'app/build.gradle').read_text('utf-8')).group(1)
out = root / 'dist' / f'BiliCharm-{version}-source.zip'
out.parent.mkdir(exist_ok=True)
files = {
    Path(name) for name in [
        'AGENTS.md', 'settings.gradle', 'build.gradle', 'gradle.properties',
        'gradlew', 'gradlew.bat', '.gitignore', '.gitattributes', 'LICENSE',
        'README.md', 'README_EN.md', 'app/build.gradle',
        'app/proguard-rules.pro', 'app/lint.xml',
        'device-tests/build.gradle', 'device-tests/settings.gradle', 'device-tests/README.md',
    ]
}
for directory in ['app/src', 'app/libs', 'gradle', 'tools',
                  'third_party', 'device-tests/src']:
    files.update(p.relative_to(root) for p in (root / directory).rglob('*') if p.is_file()
                 and '__pycache__' not in p.parts
                 and p.suffix not in {'.pyc', '.apk', '.jks', '.keystore', '.log'})
with ZipFile(out, 'w', ZIP_DEFLATED) as archive:
    archive.writestr('BiliCharm/version-code.txt', version_code + '\n')
    archive.writestr('BiliCharm/version-hash.txt', version_hash + '\n')
    for file in sorted(files):
        archive.write(root / file, 'BiliCharm/' + file.as_posix())
print(out)
