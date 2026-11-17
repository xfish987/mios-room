"""Offline emulator smoke checks. Run only against the isolated Mio test install."""
from pathlib import Path
import subprocess, time, re, json, xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ADB = Path.home()/'AppData/Local/Android/Sdk/platform-tools/adb.exe'
OUT = ROOT/'output/qa'
OUT.mkdir(parents=True, exist_ok=True)
def adb(*args):
    return subprocess.check_output([str(ADB), '-s', 'emulator-5554', *args], text=True, encoding='utf-8', errors='replace')
def tree(name='current'):
    for attempt in range(4):
        output=adb('shell','uiautomator','dump','/sdcard/mio-tree.xml')
        if 'dumped' in output: break
        time.sleep(1)
    else: raise RuntimeError('UI tree unavailable')
    raw=adb('shell','cat','/sdcard/mio-tree.xml')
    (OUT/f'{name}.xml').write_text(raw,encoding='utf-8')
    return ET.fromstring(raw)
def tap(label=None, edit=None):
    root=tree()
    if edit is not None: nodes=[n for n in root.iter('node') if n.get('class')=='android.widget.EditText']; node=nodes[edit]
    else:
        nodes=[n for n in root.iter('node') if n.get('text')==label or n.get('content-desc')==label]
        if not nodes: raise AssertionError(f'Node missing: {label}')
        node=nodes[0]
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)); time.sleep(.5)
def capture(name):
    tree(name)
    adb('shell','screencap','-p','/sdcard/mio-shot.png')
    adb('pull','/sdcard/mio-shot.png',str(OUT/f'{name}.png'))
def back(): adb('shell','input','keyevent','4'); time.sleep(.4)
def restart():
    adb('shell','input','keyevent','KEYCODE_WAKEUP'); adb('shell','wm','dismiss-keyguard')
    adb('shell','am','force-stop','room.mios.app')
    adb('shell','am','start','-n','room.mios.app/room.mios.MainActivity'); time.sleep(2)
results=[]
airplane=adb('shell','settings','get','global','airplane_mode_on').strip()
wifi=adb('shell','settings','get','global','wifi_on').strip()
try:
    adb('shell','cmd','connectivity','airplane-mode','enable'); adb('shell','svc','wifi','disable')
    restart(); capture('01-home-offline')
    home=tree()
    tap('继续故事' if any(n.get('text')=='继续故事' or n.get('content-desc')=='继续故事' for n in home.iter('node')) else '雨后的书店')
    reader=tree()
    assert any(n.get('text')=='雨后的书店' for n in reader.iter('node')), 'Reader title missing'
    assert any(n.get('content-desc')=='阅读目录' for n in reader.iter('node')), 'Reader controls missing'
    capture('02-reader-offline')
    tap('会话选项'); capture('03-options-offline')
    assert any(n.get('text', '').endswith(' · 会话选项') for n in tree().iter('node')), 'Options sheet title missing'
    # RONG replaces the old gentle preset: check its first style option instead of 推进剧情.
    # Verified in assets/presets/rong-rhea-v8.json; ChatScreen displays entry.optionName.
    tap('👻Rhea｜網文文風')
    root=tree('options-selected')
    results.append('Offline reader and prompt options open')
    tap('故事身份与预设'); capture('04-story-settings')
    back(); back()
    tap('联系人'); capture('05-contacts')
    tap('新建'); tap(edit=0); adb('shell','input','text','OfflineFriend'); back(); tap('保存')
    time.sleep(.5); restart(); tap('联系人')
    assert any(n.get('text')=='OfflineFriend' for n in tree('06-character-persisted').iter('node'))
    capture('06-character-persisted'); results.append('Character created offline and survived process restart')
    tap('设置'); capture('07-settings')
    tap('AI 连接'); capture('08-ai-settings'); back()
    tap('记忆模型'); capture('09-memory-settings'); back()
    # BundledPresets removes 细语 during migration; retain the unchanged-editor check on RONG.
    tap('提示词预设'); tap('RONG × Rhea｜緋墨書房 V8-1'); capture('10-preset-editor')
    tap('返回'); assert not any(n.get('text')=='有未保存的修改' for n in tree().iter('node'))
    results.append('Unmodified preset exits without false dirty warning')
    results.append('AI and embedding settings accessible offline')
finally:
    adb('shell','cmd','connectivity','airplane-mode','enable' if airplane=='1' else 'disable')
    adb('shell','svc','wifi','enable' if wifi=='1' else 'disable')
    (OUT/'smoke-results.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(results,ensure_ascii=False))
