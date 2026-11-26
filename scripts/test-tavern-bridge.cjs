// Run with node scripts/test-tavern-bridge.cjs; no packages or browser required.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const source = fs.readFileSync('app/src/main/assets/tavern-bridge.js', 'utf8');
function load(plugins = {}, recentToasts = []) {
  const calls = [], listeners = new Map();
  const document = {
    addEventListener(name, fn, options) { const list = listeners.get(name) || []; list.push({ fn, once: options?.once }); listeners.set(name, list); },
    removeEventListener(name, fn) { listeners.set(name, (listeners.get(name) || []).filter(x => x.fn !== fn)); },
    dispatchEvent(e) { for (const item of [...(listeners.get(e.type) || [])]) { item.fn(e); if (item.once) this.removeEventListener(e.type, item.fn); } },
    getElementById() { return null; }, // Toast DOM creation falls back to the narrow native toast.
  };
  const context = { document, setTimeout: fn => fn(), CustomEvent: class { constructor(type, options) { this.type = type; this.detail = options.detail; } },
    __MIO__: { plugins, recentToasts, variables: {}, messages: [{ message_id: 0, role: 'assistant', message: 'hello' }], user: 'Player', character: 'Mio', model: 'local-test' },
    MioHost: Object.fromEntries(['send', 'draft', 'regenerate', 'writeVariables', 'toast'].map(key => [key, value => calls.push([key, value])])),
    dispatchEvent() {},
  };
  context.window = context;
  vm.createContext(context); vm.runInContext(source, context);
  return { w: context, calls };
}
(async () => {
  const { w, calls } = load();
  assert.equal(await w.triggerSlash('/setvar score=2 | /addvar score 3 | /incvar score | /decvar score | /getvar score'), '5');
  assert.equal(JSON.parse(calls.filter(x => x[0] === 'writeVariables').at(-1)[1]).score, 5);
  assert.equal(await w.triggerSlash('/if {{getvar::score}} >= 5 | /pass "yes | good" | /else | /pass no | /endif'), 'yes | good');
  assert.equal(await w.triggerSlash('/if false | /if true | /send skipped | /else | /send skipped | /endif | /else | /pass outer | /endif'), 'outer');
  assert.equal(await w.triggerSlash('/setvar key=label "with spaces" || /getvar label'), 'with spaces');
  await w.triggerSlash('/send hello || /trigger');
  assert.equal(calls.filter(x => x[0] === 'send').length, 1);
  assert.equal(calls.filter(x => x[0] === 'regenerate').length, 0);
  await w.triggerSlash('/setinput "a | b"');
  assert.deepEqual(calls.at(-1), ['draft', 'a | b']);
  assert.equal(await w.triggerSlash('/pass ["only"] | /pick'), 'only');
  assert.equal(await w.triggerSlash('/random min=7 max=7'), '7');
  await w.triggerSlash('/delay 0');
  assert.equal(await w.triggerSlash('/message 0'), 'hello');
  await w.triggerSlash('/hide 0'); assert.equal(w.getChatMessages(0)[0].is_hidden, true);
  await w.triggerSlash('/unhide 0'); assert.equal(w.getChatMessages(0)[0].is_hidden, false);
  await w.triggerSlash('/sendas name="Guest" hi | /sys rule | /comment note');
  assert.equal(JSON.parse(await w.triggerSlash('/messages')).length, 4);
  await w.triggerSlash('/delete 1-3'); assert.equal(w.getLastMessageId(), 0);
  assert.equal(w.getChatMessages(99).length, 0);
  await assert.rejects(w.triggerSlash('/unsupported'), /不支持/);
  await assert.rejects(w.triggerSlash('/else'), /没有匹配/);
  await assert.rejects(w.triggerSlash('/setvar __proto__=bad'), /无效/);
  assert.equal(w.getModel(), 'local-test');
  assert.equal(w.SillyTavern.getContext().characters[0].name, 'Mio');
  assert.doesNotThrow(() => w.SillyTavern.getContext().saveSettingsDebounced());
  assert.throws(() => w.formatAsTavernRegexedString('text'), /不支持/);
  const disabled = load({ mvu: false, stscript: false, 'tavern-helper': false }).w;
  assert.equal(disabled.Mvu, undefined); assert.equal(disabled.TavernHelper, undefined);
  assert.equal(JSON.stringify(disabled.getVariables()), '{}');
  await assert.rejects(disabled.triggerSlash('/setvar x=1'), /已关闭/);
  await disabled.triggerSlash('/send allowed | /setinput draft | /trigger');
  const noMvu = load({ mvu: false }).w;
  await assert.rejects(noMvu.triggerSlash('/incvar x'), /已关闭/);
  assert.throws(() => noMvu.insertOrAssignVariables({ x: 1 }), /已关闭/);
  assert.equal(JSON.stringify(noMvu.getVariables()), '{}');

  // A fresh page receives the story's already-shown lines; a repeat must stay silent.
  const quiet = load({}, ['引擎挂载完成']);
  quiet.w.toastr.success('引擎挂载完成');
  assert.equal(quiet.calls.filter(x => x[0] === 'toast').length, 0);
  quiet.w.toastr.success('新的提示');
  quiet.w.toastr.success('新的提示');
  assert.deepEqual(quiet.calls.filter(x => x[0] === 'toast'), [['toast', '新的提示']]);
  assert.equal(quiet.w.getTavernHelperVersion(), '3.4.17');
  console.log('Tavern bridge behavior checks passed (pipelines, variables, conditions, local edits, plugin gates, duplicate toasts).');
})().catch(error => { console.error(error); process.exitCode = 1; });
