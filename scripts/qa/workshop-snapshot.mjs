// Offline regression using the cached Workshop release from the 0.5.3 handover.
// Run from the project root with node scripts/qa/workshop-snapshot.mjs.
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import bridgeTest from '../test-tavern-bridge.cjs';

const root = 'output/card-scripts/daoyuan-workshop';
const bootstrap = await readFile(root + '.min.js', 'utf8');
const controller = await readFile(root + '-controller.min.js', 'utf8');
const entry = bootstrap.lastIndexOf('_k({sourceWindow:window,moduleUrl:');
assert.ok(entry > 0, 'Cached bootstrap entry changed');
const importText = source => import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'));
Error.stackTraceLimit = 0; // Keep data URLs out of failure output.
const { lm: makeBridge } = await importText(bootstrap.slice(0, entry) + '\nexport {lm}');
const { GI: makeAdapter, qg: Controller } = await importText(controller + '\nexport {GI,qg}');
const { data } = JSON.parse(await readFile('app/src/main/assets/cards/v5.5.7.json', 'utf8'));
const id = 'card-daoyuan-5-5-7';
const { w, calls } = bridgeTest.load({}, [], null, false, data.character_book, { id, name: data.name, data, avatar: id }, {
  location: {href:'https://mio.local/session'}, URL, Response, structuredClone,
  fetch: async () => { throw Error('Unexpected network request'); }
});
const editor = {value: ''};
w.document.querySelector = selector => selector === '#character_json_data' ? editor : null;
w.document.getElementById = selector => selector === 'character_json_data' ? editor : null;
const bridge = makeBridge(w);
const options = { adapter: makeAdapter(bridge), channelId: 'channel_test', sessionNonce: 'nonce_test', releaseId: 'test-release', generation: 1 };
const session = new Controller(options);
for (const [type, expected] of [['handshake', 'ready'], ['capture-snapshot', 'snapshot']]) {
  let response;
  await session.handle({ ...options, type, actionId: 'action_' + type }, result => { response = result; });
  assert.equal(response?.type, expected, JSON.stringify(response?.diagnostic));
  if (expected === 'snapshot') assert.ok(response.snapshotBytes.byteLength > 0);
}
console.log('Workshop returned a snapshot for the bundled DaoYuan 5.5.7 card.');

const scope = bridge.createWorkshopReadScope();
const regexes = await scope.captureWorkshopCharacterRegexes();
scope.close();
const original = regexes.rawRegexes.find(row => row.id && row.scriptName);
assert.ok(original);
await bridge.mutateWorkshopCharacterRegexes({
  target: regexes.target, expectedRawRegexes: regexes.rawRegexes, removals: [], managedOrderIds: [],
  updates: [{id:original.id, scriptName:original.scriptName, expectedScriptName:original.scriptName,
    expected:original, mode:'merge', fields:{disabled:!original.disabled}}]
});
w.__mioPreviewWorkshop();
const draft = JSON.parse(calls.filter(call => call[0] === 'previewWorkshop').at(-1)[1]);
assert.equal(draft.patch.regex.find(row => row.id === original.id).disabled, !original.disabled);
console.log('Workshop regex edit reached the native confirmation boundary.');
const scripts = await bridge.captureWorkshopCharacterScripts();
const script = scripts.rawTrees.find(row => row.type === 'script');
assert.ok(script);
await bridge.mutateWorkshopCharacterScripts({target:scripts.target,expectedRawTrees:scripts.rawTrees,removals:[],
  updates:[{id:script.id, mode:'enabled', enabled:!script.enabled}]});
const name = '当前世界书';
const book = await w.SillyTavern.loadWorldInfo(name);
const bookEntry = Object.values(book.entries)[0];
await bridge.setWorkshopWorldbookEntriesEnabled(name,[{uid:bookEntry.uid, expectedEnabled:!bookEntry.disable, enabled:!!bookEntry.disable}]);
w.__mioPreviewWorkshop();
const combined = JSON.parse(calls.filter(call => call[0] === 'previewWorkshop').at(-1)[1]);
assert.equal(combined.patch.scripts.find(row => row.id === script.id).enabled, !script.enabled);
assert.equal(combined.patch.book.entries.find(row => row.uid === bookEntry.uid).enabled, !!bookEntry.disable);
console.log('Workshop script and primary worldbook edits reached native confirmation together.');
