"""Package BiliCharm sources and build inputs without local/device test artifacts."""
from pathlib import Path
import re
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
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
    for file in sorted(files):
        archive.write(root / file, 'BiliCharm/' + file.as_posix())
print(out)
