"""Additional emulator checks using bounds from the live accessibility tree."""
from pathlib import Path
exec((Path(__file__).parent/'smoke-android.py').read_text(encoding='utf-8').split('results=[]')[0])

def checked(label):
    root=tree()
    candidates=[n for n in root.iter('node') if any(x.get('text')==label for x in n.iter('node')) and any(x.get('class')=='android.widget.RadioButton' for x in n.iter('node'))]
    node=min(candidates,key=lambda n: len(list(n.iter('node'))))
    radio=next(x for x in node.iter('node') if x.get('class')=='android.widget.RadioButton')
    return radio.get('checked')=='true' or radio.get('selected')=='true'

results=[]
size=adb('shell','wm','size'); density=adb('shell','wm','density')
original_size=re.search(r'Override size: (\d+x\d+)',size)
original_density=re.search(r'Override density: (\d+)',density)
try:
    restart(); tap('雨后的书店'); tap('会话选项'); tap('推进剧情')
    assert checked('推进剧情') and not checked('慢节奏')
    restart(); tap('雨后的书店'); tap('会话选项')
    assert checked('推进剧情') and not checked('慢节奏')
    results.append('Exclusive prompt option toggles by label and persists across process restart')
    tap('慢节奏'); tap('会话选项'); back()
    for width,height in [(360,740),(412,820)]:
        adb('shell','wm','size',f'{width*3}x{height*3}'); adb('shell','wm','density','480')
        restart(); capture(f'final-home-{width}')
        tap('雨后的书店'); capture(f'final-reader-{width}'); back()
        tap('设置'); capture(f'final-settings-{width}')
    results.append('Home, reader, settings rendered at 360 and 412 dp')
finally:
    adb('shell','wm','size',original_size.group(1) if original_size else 'reset')
    adb('shell','wm','density',original_density.group(1) if original_density else 'reset')
    (OUT/'layout-results.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(results,ensure_ascii=False))
