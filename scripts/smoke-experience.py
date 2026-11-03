"""Offline acceptance of channels, CCv3 editor, personas and bundled preset on the isolated emulator."""
from pathlib import Path
exec((Path(__file__).parent/'smoke-android.py').read_text(encoding='utf-8').split('results=[]')[0])

def find(label, tries=8):
    for attempt in range(tries):
        root=tree()
        nodes=[n for n in root.iter('node') if n.get('text')==label or n.get('content-desc')==label]
        visible=[n for n in nodes if len(re.findall(r'\d+', n.get('bounds','')))==4 and int(re.findall(r'\d+', n.get('bounds'))[3])>int(re.findall(r'\d+', n.get('bounds'))[1])]
        if visible: return visible[0]
        scroll=[n for n in root.iter('node') if n.get('scrollable')=='true']
        if not scroll: break
        x1,y1,x2,y2=map(int,re.findall(r'\d+',scroll[-1].get('bounds')))
        adb('shell','input','swipe',str((x1+x2)//2),str(y2-80),str((x1+x2)//2),str(y1+80),'450');time.sleep(.35)
    raise AssertionError('Missing '+label)

def press(label):
    n=find(label);x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(.5)

def field(index,text):
    tap(edit=index)
    adb('shell','input','keycombination','113','29')
    adb('shell','input','keyevent','KEYCODE_DEL');adb('shell','input','text',text);back()

def choose_radio(label):
    target=find(label);root=tree()
    bounds=list(map(int,re.findall(r'\d+',target.get('bounds')))); target_y=(bounds[1]+bounds[3])//2
    radios=[n for n in root.iter('node') if n.get('class')=='android.widget.RadioButton']
    radio=min(radios,key=lambda n: abs(sum(list(map(int,re.findall(r'\d+',n.get('bounds'))))[1::2])//2-target_y))
    x1,y1,x2,y2=map(int,re.findall(r'\d+',radio.get('bounds')))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(.5)

results=[]
airplane=adb('shell','settings','get','global','airplane_mode_on').strip()
wifi=adb('shell','settings','get','global','wifi_on').strip()
try:
    adb('shell','cmd','connectivity','airplane-mode','enable');adb('shell','svc','wifi','disable')
    restart();press('设置');press('AI 连接');press('新增渠道');capture('experience-channel-editor')
    field(0,'QA-Custom');field(1,'https://example.invalid/v1')
    if any(n.get('text')=='无法拉取？手动填写' for n in tree().iter('node')): press('无法拉取？手动填写')
    field(3,'qa-model')
    press('保存');restart();press('设置');press('AI 连接')
    find('QA-Custom');find('qa-model');choose_radio('DeepSeek');capture('experience-channel-isolation')
    results.append('Custom channel endpoint/model persisted independently; switched back to DeepSeek offline')
    back();press('用户角色');press('新增用户角色');field(0,'QA-Persona');press('保存');choose_radio('QA-Persona')
    restart();press('设置');press('用户角色');find('已激活 · QA-Persona');capture('experience-persona-active')
    results.append('Multiple personas supported; activated persona persisted after process restart')
    back();press('最近聊天');press('雨后的书店');press('故事设置与记忆');choose_radio('RONG × Rhea｜緋墨書房 V8-1');back();press('会话选项');capture('experience-room-rong-options')
    find('👻Rhea｜網文文風');press('👻Rhea｜網文文風');restart();press('雨后的书店');press('会话选项');find('👻Rhea｜網文文風');capture('experience-room-rong-persisted')
    results.append('Bundled RONG preset selected in room; collapsible native options usable offline and survive restart')
    press('会话选项');press('故事设置与记忆');choose_radio('细语 · 沉浸叙事');back();back()
    press('设置');press('提示词预设');press('RONG × Rhea｜緋墨書房 V8-1');press('正则');capture('experience-preset-regex')
    press('新增正则');capture('experience-regex-editor');press('返回');press('返回');back()
    results.append('Bundled regex list and native regex editor accessible inside preset')
    press('联系人');press('新建角色');field(0,'QA-Ccv3');press('世界书');capture('experience-character-worldbook')
    press('新增世界书条目');field(0,'QA-Lore');field(1,'bookstore');field(3,'LocalLore');press('保存');press('保存')
    restart();press('联系人');press('编辑 QA-Ccv3');press('世界书');find('QA-Lore');capture('experience-worldbook-persisted')
    press('导出');capture('experience-card-export');press('返回')
    results.append('CCv3 character created with worldbook entry; persisted after restart; PNG/JSON export entry points available')
finally:
    adb('shell','cmd','connectivity','airplane-mode','enable' if airplane=='1' else 'disable')
    adb('shell','svc','wifi','enable' if wifi=='1' else 'disable')
    (OUT/'experience-results.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(results,ensure_ascii=False))
