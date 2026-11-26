// Evaluate JS in the app's WebView over CDP.
// usage: node .tmp/cdp.mjs <match> <expr> [--await] [--json]
// match: substring of target url/title, or "host" for mio.local/session, or "page" for the message page.
const [match, expr, ...flags] = process.argv.slice(2);
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const target = list.find(t => match === 'host' ? t.url.includes('/session') : match === 'page' ? !t.url.includes('/session') : (t.url + ' ' + t.title).includes(match));
if (!target) { console.error('no target', list.map(t => t.url)); process.exit(2); }
const ws = new WebSocket(target.webSocketDebuggerUrl);
let id = 0;
const pending = new Map();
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
  }
});
await new Promise(resolve => ws.addEventListener('open', resolve));
await send('Runtime.enable', {}).catch(() => {});
const options = { expression: expr, awaitPromise: flags.includes('--await'), returnByValue: !flags.includes('--raw'), userGesture: true };
const result = await send('Runtime.evaluate', options);
if (result.exceptionDetails) {
  console.error('EXCEPTION', JSON.stringify(result.exceptionDetails, null, 2));
  process.exitCode = 1;
} else {
  const value = result.result.value;
  console.log(typeof value === 'string' ? value : JSON.stringify(value, null, 2));
}
ws.close();
