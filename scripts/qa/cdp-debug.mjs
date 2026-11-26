// Catch a thrown exception inside the session WebView (including its iframe contexts).
// usage: node .tmp/cdp-debug.mjs <triggerExpr>
const trigger = process.argv[2];
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const host = list.find(t => t.url.includes('/session'));
const ws = new WebSocket(host.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const paused = [];
function send(method, params) {
  const rid = ++id;
  return new Promise((resolve, reject) => {
    pending.set(rid, { resolve, reject });
    ws.send(JSON.stringify({ id: rid, method, params }));
  });
}
let chain = Promise.resolve();
ws.addEventListener('message', event => {
  const msg = JSON.parse(event.data);
  if (msg.id && pending.has(msg.id)) {
    const { resolve, reject } = pending.get(msg.id);
    pending.delete(msg.id);
    msg.error ? reject(new Error(JSON.stringify(msg.error))) : resolve(msg.result);
  } else if (msg.method === 'Debugger.paused') {
    const frames = msg.params.callFrames.slice(0, 12).map(f => `${f.functionName || '(anon)'} @ ${f.url}:${f.lineNumber + 1}:${f.columnNumber}`);
    const data = msg.params.data;
    paused.push({ reason: msg.params.reason, frames, text: data && (data.description || data.value) });
    chain = chain.then(() => send('Debugger.resume')).catch(() => {});
  }
});
await new Promise(r => ws.addEventListener('open', r));
await send('Debugger.enable', {});
await send('Debugger.setPauseOnExceptions', { state: 'all' });
await send('Runtime.evaluate', { expression: trigger, returnByValue: true, userGesture: true, awaitPromise: false });
await new Promise(r => setTimeout(r, 6000));
await send('Debugger.setPauseOnExceptions', { state: 'none' });
await chain;
for (const p of paused) {
  console.log('---', p.reason, p.text);
  p.frames.forEach(f => console.log('   ', f));
}
console.log('total', paused.length);
ws.close();
