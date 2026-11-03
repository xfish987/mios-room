"""Vendor Lucide SVG geometry as Android vectors. No runtime requests."""
from pathlib import Path
from urllib.request import urlopen
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor

root = Path(__file__).resolve().parents[1]
names = 'message-circle users settings-2 plus chevron-left chevron-right send square sliders-horizontal book-open brain sparkles leaf ellipsis arrow-up arrow-down check trash-2 download upload moon pencil x'.split()
def fetch(name):
    raw = urlopen(f'https://raw.githubusercontent.com/lucide-icons/lucide/0.468.0/icons/{name}.svg', timeout=40).read()
    svg = ET.fromstring(raw)
    paths = []
    for element in svg:
        tag = element.tag.split('}')[-1]; a = element.attrib
        if tag == 'path': d = a['d']
        elif tag == 'line': d = f"M{a['x1']},{a['y1']}L{a['x2']},{a['y2']}"
        elif tag in ('polyline', 'polygon'): d = 'M' + a['points'].strip().replace(' ', ' L') + ('Z' if tag == 'polygon' else '')
        elif tag == 'circle':
            x,y,r = [float(a[k]) for k in ('cx','cy','r')]
            d = f'M{x-r},{y}a{r},{r} 0,1 0,{r*2},0a{r},{r} 0,1 0,{-r*2},0'
        elif tag == 'rect':
            x,y,w,h = [float(a.get(k,0)) for k in ('x','y','width','height')]; r=float(a.get('rx',0))
            d=f'M{x+r},{y}h{w-2*r}q{r},0 {r},{r}v{h-2*r}q0,{r} {-r},{r}h{-w+2*r}q{-r},0 {-r},{-r}v{-h+2*r}q0,{-r} {r},{-r}z'
        else: continue
        paths.append(f'<path android:pathData="{d}" android:fillColor="@android:color/transparent" android:strokeColor="#48414E" android:strokeWidth="1.7" android:strokeLineCap="round" android:strokeLineJoin="round"/>')
    content='<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">'+''.join(paths)+'</vector>'
    (root/'app/src/main/res/drawable'/f'ic_{name.replace("-","_")}.xml').write_text(content, encoding='utf-8')
with ThreadPoolExecutor(max_workers=8) as pool: list(pool.map(fetch,names))
license_text=urlopen('https://raw.githubusercontent.com/lucide-icons/lucide/0.468.0/LICENSE',timeout=40).read().decode()
(root/'docs/LUCIDE-LICENSE.txt').write_text(license_text,encoding='utf-8')
print(f'Vendored {len(names)} Lucide icons.')
