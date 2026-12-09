// Run with node scripts/test-tavern-bridge.cjs; no packages or browser required.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const source = fs.readFileSync('app/src/main/assets/tavern-bridge.js', 'utf8');
function load(plugins = {}, recentToasts = [], parent = null, relay = false, worldbook = undefined, characterData = undefined, browser = {}) {
  const calls = [], listeners = new Map(), windowListeners = new Map();
  const document = {
    addEventListener(name, fn, options) { const list = listeners.get(name) || []; list.push({ fn, once: options?.once }); listeners.set(name, list); },
    removeEventListener(name, fn) { listeners.set(name, (listeners.get(name) || []).filter(x => x.fn !== fn)); },
    dispatchEvent(e) { for (const item of [...(listeners.get(e.type) || [])]) { item.fn(e); if (item.once) this.removeEventListener(e.type, item.fn); } },
    getElementById() { return null; }, // Toast DOM creation falls back to the narrow native toast.
    createElement() { return { style: {}, appendChild() {}, addEventListener() {}, setAttribute() {}, id: '' }; },
    documentElement: { appendChild() {} },
  };
  const hostMethods = ['send', 'draft', 'regenerate', 'writeVariables', 'toast', 'injected', 'commands', 'previewWorkshop', 'selectGreeting'];
  if (relay) hostMethods.push('slash');
  const context = { ...browser, document, setTimeout: fn => fn(), CustomEvent: class { constructor(type, options) { this.type = type; this.detail = options.detail; } },
    __MIO__: { characterData, worldbook, plugins, recentToasts, variables: {}, messages: [{ message_id: 0, role: 'assistant', message: 'hello' }], user: 'Player', character: 'Mio', model: 'local-test' },
    MioHost: Object.fromEntries(hostMethods.map(key => [key, value => calls.push([key, value])])),
    addEventListener(name, fn) { const list = windowListeners.get(name) || []; list.push(fn); windowListeners.set(name, list); },
    dispatchEvent(event) { for (const fn of windowListeners.get(event.type) || []) fn(event); },
  };
  context.window = context;
  context.parent = parent || context;
  vm.createContext(context); vm.runInContext(source, context);
  return { w: context, calls };
}
module.exports = { load };
if (require.main === module) (async () => {
  const { w, calls } = load();
  const opening = load();
  opening.w.__MIO__.swipes = ['hello', 'first alternate', 'alternate'];
  await opening.w.setChatMessage('alternate', 0, {swipe_id:2});
  assert.deepEqual(opening.calls.at(-1), ['selectGreeting', 2]);
  const bookHost = load({}, [], null, false, { entries: [{ id: 42, enabled: false, extensions: { display_index: 7 }, content: 'lore' }, { uid: 42, content: 'second' }, { uid: 0 }, {}] }).w;
  const bookName = bookHost.getWorldbookNames()[0];
  for (const api of [bookHost.SillyTavern, bookHost.SillyTavern.getContext()]) {
    const book = await api.loadWorldInfo(bookName);
    assert.deepEqual(Object.keys(book.entries), ['0', '1', '3', '42']);
    assert.equal(book.entries[42].content, 'lore');
    assert.equal(book.entries[1].content, 'second');
    for (const [key, entry] of Object.entries(book.entries)) assert.equal(entry.uid, Number(key));
    const disabled = bookHost._(book.entries).values().sortBy('displayIndex').value().filter(entry => entry.disable);
    assert.equal(disabled[0].displayIndex, 7);
    assert.equal(disabled[0].uid, 42);
    book.entries[42].content = 'edited';
  }
  assert.equal(bookHost.getWorldbook(bookName).entries[0].content, 'lore');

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
  assert.equal(w.getOneCharacter().name, 'Mio');
  assert.equal(typeof w.eventMakeFirst, 'function');
  assert.equal(typeof w.SillyTavern.getContext().SlashCommandParser, 'function');
  assert.equal(typeof w.SillyTavern.getContext().SlashCommand.fromProps, 'function');
  w.SillyTavern.getContext().SlashCommandParser.addCommandObject({ name: 'public-command', callback: () => 'public-ok' });
  assert.equal(await w.triggerSlash('/public-command'), 'public-ok');
  assert.equal(w.getExtensionPrompt('missing'), undefined);
  w.setExtensionPrompt('state', 'enabled');
  assert.equal(w.getExtensionPrompt('state'), 'enabled');
  assert.equal(w.SillyTavern.getContext().extensionPrompts.state.content, 'enabled');
  w.initializeGlobal('WorkshopTestAPI', { ok: true });
  assert.equal(w.WorkshopTestAPI.ok, true);
  assert.equal(w.getCurrentCharacterId(), 'Mio');
  assert.equal(w.SillyTavern.getContext().characterId, w.getCurrentCharacterId());
  assert.equal(w.SillyTavern.getContext().this_chid, w.getCurrentCharacterId());
  assert.equal(w.SillyTavern.characters[w.getCurrentCharacterId()].name, 'Mio');
  // One character instance per session: `context.character` is `characters[this_chid]`, and the
  // same object survives repeated reads. Tooling pins it and later verifies the reference.
  const firstContext = w.SillyTavern.getContext();
  assert.equal(firstContext.character, firstContext.characters[0]);
  assert.equal(w.SillyTavern.getContext().character, firstContext.character);
  assert.equal(w.SillyTavern.getContext().characters, firstContext.characters);
  assert.equal(w.tavern_events.GENERATION_AFTER_COMMANDS, 'generation_after_commands');
  assert.equal(w.TavernHelper.tavern_events, w.tavern_events);
  assert.equal(typeof w.injectPrompts, 'function');
  assert.equal(typeof w.uninjectPrompts, 'function');
  assert.deepEqual(w.appendInexistentScriptButtons([{ name: '快照' }, { name: '快照' }]).length, 1);
  assert.equal(JSON.stringify(w.getCharWorldbookNames()), JSON.stringify({ primary: '', additional: [] }));
  assert.equal(typeof w.getWorldbookNames, 'function');
  w.replaceScriptTrees([{ name: 'Zod', content: 'z.object({})' }]);
  assert.equal(w.getScriptTrees()[0].name, 'Zod');
  assert.equal(w.getScriptTrees()[0].content, 'z.object({})');
  assert.ok(w.getScriptTrees()[0].id);
  const relay = load({}, [], null, true);
  assert.equal(await relay.w.triggerSlash('/dymod'), '');
  assert.deepEqual(relay.calls.filter(x => x[0] === 'slash').at(-1), ['slash', '/dymod']);
  const received = [];
  const handler = (...values) => received.push(values);
  const subscription = w.eventOn(w.Mvu.events.VARIABLE_UPDATE_ENDED, handler);
  await w.replaceVariables({ stat_data: { score: 9 } });
  assert.equal(received[0][0].stat_data.score, 9);
  w.eventRemoveListener(w.Mvu.events.VARIABLE_UPDATE_ENDED, handler);
  await w.replaceVariables({ stat_data: { score: 10 } });
  assert.equal(received.length, 1);
  subscription.stop();
  let once = 0;
  w.eventOnce('custom', (first, second) => { once++; assert.equal(first, false); assert.equal(second, 0); });
  w.eventEmit('custom', false, 0);
  w.eventEmit('custom', true, 1);
  assert.equal(once, 1);
  let dynamicArgs;
  w.registerSlashCommand({ name: 'dymod', aliases: ['dynamic-test'], callback: async (named, text) => { dynamicArgs = [named, text]; return 'registered'; } });
  assert.equal(await w.triggerSlash('/dynamic-test action=load "demo value"'), 'registered');
  assert.equal(dynamicArgs[0].action, 'load');
  assert.equal(dynamicArgs[1], 'demo value');
  assert.equal(await w.triggerSlash('/pass input | /dymod'), 'registered');
  assert.equal(dynamicArgs[1], 'input');
  assert.throws(() => w.registerSlashCommand({ name: 'missing-callback' }), /callback/);
  await assert.rejects(load().w.triggerSlash('/dymod'), /不支持/);
  const session = load();
  const events = [];
  const chatReference = session.w.SillyTavern.getContext().chat;
  session.w.eventOn(session.w.SillyTavern.eventTypes.MESSAGE_SENT, id => events.push(['sent', id]));
  session.w.eventOn(session.w.SillyTavern.eventTypes.MESSAGE_RECEIVED, id => events.push(['received', id]));
  const snapshot = { ...session.w.__MIO__, messageIndex: 1, variables: { score: 12 }, messages: [
    { message_id: 0, role: 'assistant', message: 'hello' },
    { message_id: 1, role: 'user', message: 'question' },
    { message_id: 2, role: 'assistant', message: 'answer' },
  ] };
  session.w.__mioUpdate(snapshot);
  assert.equal(session.w.SillyTavern.getContext().chat, chatReference);
  assert.equal(chatReference.length, 3);
  assert.equal(session.w.getVariables().score, 12);
  assert.deepEqual(events, [['sent', 1], ['received', 2]]);
  session.w.__mioUpdate({ ...snapshot, messageIndex: 0 });
  assert.equal(events.length, 2);
  session.w.__mioUpdate(snapshot, [{ type: 'received', messageId: 2 }]);
  assert.deepEqual(events.at(-1), ['received', 2]);
  assert.throws(() => session.w.__mioUpdate(snapshot, [{ type: 'bad', messageId: 0 }]), /无效/);
  const child = load({}, [], session.w).w;
  child.__MIO__.messageIndex = 2;
  assert.equal(child.getCurrentMessageId(), 2);
  assert.equal(child.TavernHelper.getCurrentMessageId(), 2);
  assert.equal(child.Mvu, session.w.Mvu);
  assert.equal(child.getVariables().score, 12);
  child.registerSlashCommand({ name: 'shared', callback: () => 'ok' });
  assert.equal(await session.w.triggerSlash('/shared'), 'ok');
  let childEvents = 0;
  child.eventOn('child-event', () => childEvents++);
  session.w.eventEmit('child-event');
  child.dispatchEvent({ type: 'unload' });
  session.w.eventEmit('child-event');
  assert.equal(childEvents, 1);
  assert.doesNotThrow(() => w.SillyTavern.getContext().saveSettingsDebounced());
  w.__MIO__.regexRules = [{placement:[3], findRegex:"/old/g", replaceString:"new"}];
  assert.equal(w.formatAsTavernRegexedString("old old", "slash_command", "raw"), "new new");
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

  // Prompt injections: a card publishes system turns before a generation and the host collects
  // them exactly once. A second request must not repeat a `once` injection.
  const inject = load();
  const collected = () => JSON.parse(inject.calls.filter(x => x[0] === 'injected').at(-1)[1]).prompts;
  assert.equal(inject.w.__mioGenerationStarted(), true);
  assert.deepEqual(collected(), []);
  inject.w.injectPrompts([{ id: 'format', position: 'in_chat', depth: 1, role: 'system', content: '保持格式', should_scan: true }], { once: true });
  inject.w.__mioGenerationStarted();
  assert.equal(collected().length, 1);
  assert.equal(collected()[0].content, '保持格式');
  assert.equal(collected()[0].depth, 1);
  inject.w.__mioGenerationStarted();
  assert.deepEqual(collected(), []);
  const persistent = inject.w.injectPrompts([{ id: 'always', content: '常驻' }]);
  inject.w.__mioGenerationStarted();
  assert.equal(collected()[0].id, 'always');
  inject.w.__mioGenerationStarted();
  assert.equal(collected().length, 1);
  persistent.uninject();
  inject.w.__mioGenerationStarted();
  assert.deepEqual(collected(), []);
  inject.w.injectPrompts([{ id: 'skip', position: 'none', content: '忽略' }]);
  inject.w.__mioGenerationStarted();
  assert.deepEqual(collected(), []);
  assert.throws(() => inject.w.injectPrompts([{ content: '没有 id' }]), /id/);
  assert.throws(() => inject.w.injectPrompts('not-an-array'), /数组/);
  // Card commands are reported to the shell so the reader can offer them without knowledge of
  // which command a card registers.
  inject.w.registerSlashCommand({ name: 'dymod', aliases: ['workshop'], helpString: '打开工坊', callback: () => 'ok' });
  const reported = JSON.parse(inject.calls.filter(x => x[0] === 'commands').at(-1)[1]);
  assert.equal(reported.find(row => row.name === 'dymod').help, '打开工坊');
  assert.deepEqual(reported.find(row => row.name === 'dymod').aliases, ['workshop']);
  // eventMakeFirst handlers run before ordinary ones.
  const order = [];
  inject.w.eventOn(inject.w.tavern_events.GENERATION_AFTER_COMMANDS, () => order.push('normal'));
  inject.w.eventMakeFirst(inject.w.tavern_events.GENERATION_AFTER_COMMANDS, () => order.push('first'));
  inject.w.__mioGenerationStarted();
  assert.deepEqual(order, ['first', 'normal']);
  inject.w.__mioGenerationEnded();
  assert.equal(collected().length, 0);
  console.log('Tavern bridge behavior checks passed (pipelines, variables, conditions, local edits, plugin gates, duplicate toasts, prompt injections, command registry).');
})().catch(error => { console.error(error); process.exitCode = 1; });
