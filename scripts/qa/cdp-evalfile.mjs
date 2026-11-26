const [match, expr] = process.argv.slice(2);
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const host = list.find(t => t.url.includes('/session'));
const ws = new WebSocket(host.webSocketDebuggerUrl);
let id = 0; const pending = new Map();
function send(method, params) { const rid = ++id; return new Promise((resolve, reject) => { pending.set(rid, { resolve, reject }); ws.send(JSON.stringify({ id: rid, method, params })); }); }
ws.addEventListener('message', e => { const m = JSON.parse(e.data); if (m.id && pending.has(m.id)) { const p = pending.get(m.id); pending.delete(m.id); m.error ? p.reject(new Error(JSON.stringify(m.error))) : p.resolve(m.result); } });
await new Promise(r => ws.addEventListener('open', r));
await send('Runtime.enable', {});
const file = await import('node:fs').then(fs => fs.readFileSync(match, 'utf8'));
const wrapped = `(function(){${file}})()`;
const result = await send('Runtime.evaluate', { expression: match.endsWith('file') ? wrapped : `(function(){${file}})()`, returnByValue: true, awaitPromise: true });
if (result.exceptionDetails) { console.error('EXCEPTION', result.exceptionDetails.exception && result.exceptionDetails.exception.description); process.exitCode = 1; }
else console.log(typeof result.result.value === 'string' ? result.result.value : JSON.stringify(result.result.value, null, 2));
ws.close();
