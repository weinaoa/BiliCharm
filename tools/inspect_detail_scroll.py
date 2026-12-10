"""Read-only inspection of the target APK's Opus scroll parent (requires androguard)."""
import sys
from zipfile import ZipFile
from loguru import logger
from androguard.core.dex import DEX

logger.remove()
target = 'Lcom/bilibili/bplus/followinglist/page/opus/OpusNestedScrollParent;'
with ZipFile(sys.argv[1]) as apk:
    for name in apk.namelist():
        if not name.endswith('.dex'):
            continue
        data = apk.read(name)
        if target.encode() not in data:
            continue
        dex = DEX(data)
        for cls in dex.get_classes():
            if cls.get_name() != target:
                continue
            print(name, cls.get_name(), 'extends', cls.get_superclassname())
            for method in cls.get_methods():
                print('METHOD', method.get_name(), method.get_descriptor())
                for ins in method.get_instructions():
                    output = ins.get_output()
                    if any(term in output for term in ['scrollTo(', 'scrollBy(', 'onScrollChanged(', 'getScrollY(', 'setTranslationY(']):
                        print(' ', ins.get_name(), output)
