// Evaluate inside the cross-origin Workshop iframe by auto-attaching to its OOPIF target.
// usage: node .tmp/cdp-frame.mjs <urlSubstring> <expr>
const [match, expr] = process.argv.slice(2);
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const host = list.find(t => t.url.includes('/session'));
if (!host) { console.error('no host target'); process.exit(2); }
const ws = new WebSocket(host.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const sessions = [];
function send(method, params, sessionId) {
  const rid = ++id;
  return new Promise((resolve, reject) => {
    pending.set(rid, { resolve, reject });
    const msg = { id: rid, method, params };
    if (sessionId) msg.sessionId = sessionId;
    ws.send(JSON.stringify(msg));
  });
}
ws.addEventListener('message', event => {
  const msg = JSON.parse(event.data);
  if (msg.id && pending.has(msg.id)) {
    const { resolve, reject } = pending.get(msg.id);
    pending.delete(msg.id);
    msg.error ? reject(new Error(JSON.stringify(msg.error))) : resolve(msg.result);
  } else if (msg.method === 'Target.attachedToTarget') {
    sessions.push({ sessionId: msg.params.sessionId, url: msg.params.targetInfo.url, type: msg.params.targetInfo.type });
  }
});
await new Promise(r => ws.addEventListener('open', r));
await send('Target.setAutoAttach', { autoAttach: true, waitForDebuggerOnStart: false, flatten: true });
await new Promise(r => setTimeout(r, 2500));
const target = sessions.find(s => s.url.includes(match));
if (!target) { console.error('no matching frame; saw:', sessions.map(s => s.url)); process.exit(2); }
await send('Runtime.enable', {}, target.sessionId).catch(() => {});
const result = await send('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true, userGesture: true }, target.sessionId);
if (result.exceptionDetails) { console.error('EXCEPTION', JSON.stringify(result.exceptionDetails, null, 2)); process.exitCode = 1; }
else console.log(typeof result.result.value === 'string' ? result.result.value : JSON.stringify(result.result.value, null, 2));
ws.close();
