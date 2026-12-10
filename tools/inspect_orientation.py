import sys, zipfile
from loguru import logger
logger.remove()
from androguard.core.dex import DEX
target='Ltv/danmaku/biliplayerv2/service/ScreenOrientationDelegate;'
if len(sys.argv) != 2:
 raise SystemExit('Usage: python tools/inspect_orientation.py path/to/base.apk')
with zipfile.ZipFile(sys.argv[1]) as apk:
 for name in apk.namelist():
  if not name.endswith('.dex'):continue
  data=apk.read(name)
  if target.encode() not in data:continue
  dex=DEX(data)
  for cls in dex.get_classes():
   if target in cls.get_interfaces():print('IMPLEMENTATION',cls.get_name(),flush=True)
   for method in cls.get_methods():
    ins=list(method.get_instructions())
    for i,inst in enumerate(ins):
     if inst.get_name().startswith('invoke-') and target in inst.get_output():
      print(cls.get_name(),method.get_name(),method.get_descriptor(),flush=True)
      for x in ins[max(0,i-6):i+1]:print(' ',x.get_name(),x.get_output(),flush=True)
