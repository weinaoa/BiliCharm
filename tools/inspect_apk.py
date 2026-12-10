"""Read-only evidence for the actual target APK; requires androguard."""
import sys, zipfile
from loguru import logger
logger.remove()
from androguard.core.dex import DEX
target = 'Lcom/bapis/bilibili/community/service/dm/v1/DmSegMobileReply;'
with zipfile.ZipFile(sys.argv[1]) as apk:
    for name in apk.namelist():
        if not (name.startswith('classes') and name.endswith('.dex')): continue
        data = apk.read(name)
        if target.encode() not in data: continue
        dex = DEX(data)
        print('DEX', name, flush=True)
        for cls in dex.get_classes():
            if cls.get_name() == target: continue
            for method in cls.get_methods():
                hits = []
                for ins in method.get_instructions():
                    if not ins.get_name().startswith('invoke-'): continue
                    out = ins.get_output()
                    if target in out: hits.append(out)
                if hits:
                    print(cls.get_name(), method.get_name(), method.get_descriptor(), *hits, sep='\n  ', flush=True)
