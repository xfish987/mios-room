"""Grant selected-image access through the system picker and verify local avatar persistence."""
from pathlib import Path
exec((Path(__file__).parent/'smoke-experience.py').read_text(encoding='utf-8').split('\nresults=[]')[0])

def select_test_photo():
    root=tree()
    photos=[n for n in root.iter('node') if n.get('content-desc','').startswith('Photo taken on Jan 1, 2030')]
    assert photos, 'Seed the test PNG in Pictures, set fixture mtime to Jan 1 2030, and scan it before this test'
    node=photos[0];x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(1)
    find('调整头像');capture('experience-avatar-cropper');press('旋转 90°')
    root=tree();node=next(n for n in root.iter('node') if n.get('class')=='android.widget.SeekBar')
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(.3)
    press('使用头像')

results=[]
try:
    restart();press('设置');press('用户角色');press('编辑 我');press('选择头像');capture('experience-avatar-permission-picker');select_test_photo();find('移除头像');capture('experience-user-avatar');press('保存')
    restart();press('设置');press('用户角色');press('编辑 我');find('移除头像');press('选择头像');back();find('移除头像');capture('experience-user-avatar-persisted');press('返回');back()
    results.append('Persona image selected through system URI permission, persisted after process restart; cancel keeps avatar')
    press('联系人');press('编辑 Mio');press('选择头像');select_test_photo();find('移除头像');capture('experience-character-avatar');press('保存')
    restart();press('联系人');press('编辑 Mio');find('移除头像');capture('experience-character-avatar-persisted');press('导出');capture('experience-character-export-with-avatar');press('返回')
    results.append('AI character avatar selected locally and persisted after restart; export supports the selected avatar')
finally:
    (OUT/'avatar-results.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(results,ensure_ascii=False))
