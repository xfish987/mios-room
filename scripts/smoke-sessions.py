"""Verify per-character continue/new/switch/rename/delete flows on the isolated emulator."""
from pathlib import Path
exec((Path(__file__).parent/'smoke-experience.py').read_text(encoding='utf-8').split('\nresults=[]')[0])

results=[]
try:
    restart();press('联系人');press('继续会话')
    texts=[n.get('text') for n in tree().iter('node') if n.get('text')]
    base_title=texts[texts.index('Mio')+1]
    press('会话管理');capture('experience-session-manager');press('新建会话')
    root=tree();title=next(n.get('text') for n in root.iter('node') if n.get('text','').startswith('与 Mio 的故事 · '))
    field(0,'QA-Session-Draft');time.sleep(.5)
    press('会话管理');press(base_title)
    assert not any(n.get('text')=='QA-Session-Draft' for n in tree().iter('node'))
    press('会话管理');press(title)
    assert any(n.get('text')=='QA-Session-Draft' for n in tree().iter('node'))
    results.append('New session and switching preserve isolated drafts for the same character')
    press('会话管理');press('重命名会话 '+title);field(0,'QA-Session');press('保存');back();back()
    press('继续会话');find('QA-Session');capture('experience-continue-session')
    results.append('Contact continue resumes the last opened session without creating another story')
    press('会话管理');press('删除会话 QA-Session');press('删除');find(base_title)
    press('会话管理');assert not any(n.get('text')=='QA-Session' for n in tree().iter('node'));capture('experience-session-deleted');back()
    results.append('Renaming and deleting the active session work; deletion returns to another existing session')
finally:
    (OUT/'session-results.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(results,ensure_ascii=False))
