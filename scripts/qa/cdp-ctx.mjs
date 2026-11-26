// Evaluate inside any execution context of the session WebView (including cross-origin iframes
// that share the renderer). usage: node .tmp/cdp-ctx.mjs <originSubstring> <expr>
const [match, expr] = process.argv.slice(2);
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const host = list.find(t => t.url.includes('/session'));
const ws = new WebSocket(host.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
const contexts = [];
function send(method, params) {
  const rid = ++id;
  return new Promise((resolve, reject) => {
    pending.set(rid, { resolve, reject });
    ws.send(JSON.stringify({ id: rid, method, params }));
  });
}
ws.addEventListener('message', event => {
  const msg = JSON.parse(event.data);
  if (msg.id && pending.has(msg.id)) {
    const { resolve, reject } = pending.get(msg.id);
    pending.delete(msg.id);
    msg.error ? reject(new Error(JSON.stringify(msg.error))) : resolve(msg.result);
  } else if (msg.method === 'Runtime.executionContextCreated') {
    contexts.push(msg.params.context);
  }
});
await new Promise(r => ws.addEventListener('open', r));
await send('Runtime.enable', {});
await new Promise(r => setTimeout(r, 1200));
const target = contexts.find(c => (c.origin || '').includes(match) || (c.name || '').includes(match));
if (!target) { console.error('no context; saw:', contexts.map(c => c.origin + '|' + c.name)); process.exit(2); }
const result = await send('Runtime.evaluate', { contextId: target.id, expression: expr, awaitPromise: true, returnByValue: true, userGesture: true });
if (result.exceptionDetails) { console.error('EXCEPTION', JSON.stringify(result.exceptionDetails, null, 2)); process.exitCode = 1; }
else console.log(typeof result.result.value === 'string' ? result.result.value : JSON.stringify(result.result.value, null, 2));
ws.close();
