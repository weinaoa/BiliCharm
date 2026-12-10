"""Fast read-only DEX class inventory for player hook research."""
import re,struct,sys,zipfile
from pathlib import Path
def uint(data,at):return struct.unpack_from('<I',data,at)[0]
def uleb(data,p):
    while data[p]&128:p+=1
    return p+1
if len(sys.argv) not in (2, 3):
    raise SystemExit('Usage: python tools/inspect_player.py path/to/base.apk [output.txt]')
destination = Path(sys.argv[2]) if len(sys.argv) == 3 else Path(__file__).resolve().parents[1] / 'research' / 'analysis' / 'player-classes.txt'
with zipfile.ZipFile(sys.argv[1]) as apk:
    output=[]
    for name in apk.namelist():
        if not re.fullmatch(r'classes\d*\.dex',name):continue
        data=apk.read(name);size,off=struct.unpack_from('<II',data,56)
        strings=[]
        for i in range(size):
            at=uleb(data,uint(data,off+i*4));end=data.index(0,at);strings.append(data[at:end].decode('utf8',errors='replace'))
        count,off=struct.unpack_from('<II',data,64);types=[strings[uint(data,off+i*4)] for i in range(count)]
        count,off=struct.unpack_from('<II',data,96)
        for i in range(count):
            cls=types[uint(data,off+i*32)]
            if re.search(r'(gesture|fullscreen|orientation|screenmode|BackWidget|ControlContainerService)',cls,re.I) and re.search(r'(player|video)',cls,re.I):output.append(name+' '+cls)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text('\n'.join(output),encoding='utf8')
    print(len(output),'player-related classes')
