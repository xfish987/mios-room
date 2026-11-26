/* Local Tavern-compatible bridge for card UI panels. Native bridge exposes no network, files or secrets. HTTPS is controlled by the remote-assets plugin. */
(function () {
  "use strict";
  var D = window.__MIO__ || {};
  function enabled(id) { return !D.plugins || D.plugins[id] !== false; }
  var messages = Array.isArray(D.messages) ? D.messages : [];
  var variables = enabled("mvu") && D.variables && typeof D.variables === "object" ? D.variables : {};
  var currentId = typeof D.messageIndex === "number" ? D.messageIndex : 0;
  var dynamicCommands = Object.create(null);
  var EVENTS = {
    VARIABLE_UPDATE_STARTED: "mio:variable-update-started",
    VARIABLE_UPDATE_ENDED: "mio:variable-update-ended",
    MESSAGE_RECEIVED: "mio:message-received",
    MESSAGE_SENT: "mio:message-sent"
  };
  function clone(value) { try { return JSON.parse(JSON.stringify(value)); } catch (e) { return value; } }
  function host(method, value) {
    try { if (window.MioHost && typeof window.MioHost[method] === "function") window.MioHost[method](value); } catch (e) {}
  }
  function emit(name, detail) {
    try { document.dispatchEvent(new CustomEvent(name, { detail: detail || {}, bubbles: true })); } catch (e) {}
    try { window.dispatchEvent(new CustomEvent(name, { detail: detail || {} })); } catch (e) {}
  }
  function syncMessages() {
    messages.forEach(function (item) { item.data = { stat_data: clone(variables) }; });
  }
  function setVariables(value) {
    if (!enabled("mvu")) throw new Error("MVU 插件已关闭");
    var next = value && value.stat_data !== undefined ? value.stat_data : value;
    variables = next && typeof next === "object" ? clone(next) : {};
    syncMessages();
    host("writeVariables", JSON.stringify(variables));
    emit(EVENTS.VARIABLE_UPDATE_ENDED, { stat_data: clone(variables) });
    return Promise.resolve(clone(variables));
  }
  function wrap(item) {
    var swipes = item.message_id === 0 && Array.isArray(D.swipes) && D.swipes.length ? D.swipes.slice() : [item.message || ""];
    return {
      message_id: item.message_id,
      name: item.name || "",
      role: item.role || "assistant",
      is_hidden: !!item.is_hidden,
      message: item.message || "",
      data: { stat_data: clone(variables) },
      extra: {},
      swipes: swipes,
      swipe_id: 0
    };
  }
  function indexes(range) {
    function index(value) { var n = typeof value === "number" ? value : parseInt(value, 10); return isNaN(n) ? -1 : (n < 0 ? messages.length + n : n); }
    if (range === undefined || range === null) return messages.map(function (_, i) { return i; });
    if (typeof range === "number") return [index(range)];
    if (typeof range === "string") {
      if (range === "latest") return [messages.length - 1];
      if (range === "all") return messages.map(function (_, i) { return i; });
      var pair = range.match(/^\s*(-?\d+)\s*-\s*(-?\d+)\s*$/);
      if (pair) { var a = index(pair[1]), b = index(pair[2]); var out = []; for (var i = a; i <= b && i < messages.length; i++) if (i >= 0) out.push(i); return out; }
      return [index(range)];
    }
    if (Array.isArray(range)) return range.map(index).filter(function (i) { return i >= 0 && i < messages.length; });
    if (typeof range === "object") {
      var start = range.start !== undefined ? index(range.start) : 0;
      var end = range.end !== undefined ? index(range.end) : messages.length - 1;
      var result = [];
      for (var j = start; j <= end && j < messages.length; j++) if (j >= 0) result.push(j);
      return result;
    }
    return [];
  }

  window.getChatMessages = function (range) { return indexes(range).filter(function (i) { return !!messages[i]; }).map(function (i) { return wrap(messages[i]); }); };
  window.getCurrentMessageId = function () { return currentId; };
  window.getVariables = function () { return clone(variables); };
  window.replaceVariables = setVariables;
  window.setVariables = setVariables;
  window.insertOrAssignVariables = function (patch) {
    if (!enabled("mvu")) throw new Error("MVU 插件已关闭");
    if (patch && typeof patch === "object") Object.keys(patch).forEach(function (key) { if (safeKey(key)) variables[key] = clone(patch[key]); });
    return setVariables(variables);
  };
  window.deleteVariable = function (key) { if (!enabled("mvu")) throw new Error("MVU 插件已关闭"); if (key in variables) delete variables[key]; return setVariables(variables); };

  window.Mvu = {
    events: EVENTS,
    getMvuData: function () { return { stat_data: clone(variables) }; },
    replaceMvuData: function (data) { return setVariables(data); },
    setMvuData: function (data) { return setVariables(data); },
    isDuringExtraAnalysis: function () { return false; }
  };
  window.MioMvu = window.Mvu;

  window.eventOn = function (name, handler) { document.addEventListener(name, handler); return { stop: function () { document.removeEventListener(name, handler); } }; };
  window.eventOnce = function (name, handler) { document.addEventListener(name, handler, { once: true }); };
  window.eventEmit = function (name, detail) { emit(name, detail); };
  window.eventRemoveListener = function (name, handler) { document.removeEventListener(name, handler); };

  // One message per page means a page the reader returns to is a fresh JS context. The native
  // side passes the status lines this story already showed, so flipping pages stays quiet.
  var recentToasts = Array.isArray(D.recentToasts) ? D.recentToasts.slice(0, 64) : [];
  function toast(kind, message) {
    var text = String(message || "").slice(0, 300);
    if (!text || recentToasts.indexOf(text) >= 0) return;
    recentToasts.push(text);
    try {
      var box = document.getElementById("mio-toast-box");
      if (!box) { box = document.createElement("div"); box.id = "mio-toast-box"; box.style.cssText = "position:fixed;left:50%;bottom:18px;transform:translateX(-50%);z-index:2147483647;display:flex;flex-direction:column;gap:6px;max-width:86vw;pointer-events:none"; document.documentElement.appendChild(box); }
      var row = document.createElement("div");
      row.style.cssText = "font:13px/1.5 sans-serif;color:#fff;background:rgba(40,32,48,.9);padding:8px 14px;border-radius:12px;box-shadow:0 4px 18px rgba(0,0,0,.28)";
      row.textContent = text;
      box.appendChild(row);
      setTimeout(function () { row.remove(); }, 3200);
    } catch (e) {}
    host("toast", text);
  }
  window.toastr = { success: function (m) { toast("success", m); }, info: function (m) { toast("info", m); }, warning: function (m) { toast("warning", m); }, error: function (m) { toast("error", m); }, clear: function () {} };

  // Quote/bracket-aware pipeline parser. Both | and || are sequential separators.
  function pipeline(source) {
    var out = [], part = "", quote = "", depth = 0, escaped = false;
    for (var i = 0; i < source.length; i++) {
      var ch = source[i];
      if (escaped) { part += ch; escaped = false; continue; }
      if (ch === "\\") { part += ch; escaped = true; continue; }
      if (quote) { part += ch; if (ch === quote) quote = ""; continue; }
      if (ch === '"' || ch === "'") { quote = ch; part += ch; continue; }
      if (ch === "[" || ch === "{") depth++;
      if (ch === "]" || ch === "}") depth--;
      if (ch === "|" && depth === 0) { if (part.trim()) out.push(part.trim()); part = ""; if (source[i + 1] === "|") i++; }
      else part += ch;
    }
    if (quote || depth !== 0) throw new Error("STscript: 引号或括号未闭合");
    if (part.trim()) out.push(part.trim());
    if (out.length > 256) throw new Error("STscript: 管线最多 256 条命令");
    return out;
  }
  function unquote(text) {
    text = String(text).trim();
    if ((text[0] === '"' && text[text.length - 1] === '"') || (text[0] === "'" && text[text.length - 1] === "'")) return text.slice(1, -1).replace(/\\([\\"'])/g, "$1");
    return text.replace(/\\\|/g, "|");
  }
  function args(text) {
    var options = Object.create(null), rest = text.trim(), match;
    while ((match = /^([\w-]+)=("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[^\s]+)(?:\s+|$)/.exec(rest))) {
      options[match[1]] = unquote(match[2]); rest = rest.slice(match[0].length);
    }
    return { options: options, text: unquote(rest) };
  }
  function safeKey(key) { return !["__proto__", "prototype", "constructor"].includes(key); }
  function value(text) { try { return JSON.parse(text); } catch (_) { return text; } }
  function stringify(data) { return typeof data === "string" ? data : JSON.stringify(data === undefined ? "" : data); }
  function macro(text, pipe) {
    return String(text).replace(/\{\{getvar::([^{}]+)}}/gi, function (_, key) { return stringify(variables[key]); })
      .replace(/\{\{pipe}}/gi, stringify(pipe)).replace(/\{\{user}}/gi, D.user || "我").replace(/\{\{char}}/gi, D.character || "");
  }
  function truth(text) { return !["", "false", "0", "null", "undefined"].includes(String(text).toLowerCase()); }
  function condition(text) {
    var parsed = args(text), o = parsed.options;
    var expression = /^(.*?)\s*(===|!==|==|!=|>=|<=|>|<)\s*(.*?)$/.exec(parsed.text);
    var a = o.left !== undefined ? o.left : expression ? unquote(expression[1]) : parsed.text;
    var b = o.right !== undefined ? o.right : expression ? unquote(expression[3]) : "";
    var op = o.rule || (expression && expression[2]);
    if (!op) return truth(a);
    switch (op) {
      case "eq": case "==": case "===": return a === b;
      case "neq": case "!=": case "!==": return a !== b;
      case "gt": case ">": return Number(a) > Number(b);
      case "gte": case ">=": return Number(a) >= Number(b);
      case "lt": case "<": return Number(a) < Number(b);
      case "lte": case "<=": return Number(a) <= Number(b);
      case "in": return b.includes(a);
      default: throw new Error("STscript: 不支持条件规则 " + op);
    }
  }
  // Explicitly page-local: the native bridge intentionally has no chat-edit/delete method.
  function localEdit() { window.toastr.warning("消息修改仅在当前页面生效，不会改写会话历史"); }
  function reindex() { messages.forEach(function (m, i) { m.message_id = i; }); currentId = Math.min(currentId, Math.max(0, messages.length - 1)); }
  window.setChatMessage = function (patch, id) {
    var item = messages[indexes(id)[0]]; if (!item) throw new Error("消息不存在");
    ["message", "name", "role", "is_hidden"].forEach(function (key) { if (patch[key] !== undefined) item[key] = clone(patch[key]); });
    localEdit(); return Promise.resolve(wrap(item));
  };
  window.setChatMessages = async function (patches) {
    for (var patch of patches) await window.setChatMessage(patch, patch.message_id);
    return window.getChatMessages();
  };
  window.createChatMessages = function (items) {
    items.forEach(function (item) { messages.push({ message_id: messages.length, role: item.role || "assistant", name: item.name || D.character, message: item.message || "" }); });
    localEdit(); syncMessages(); return Promise.resolve(window.getChatMessages());
  };
  window.deleteChatMessages = function (range) {
    var ids = indexes(range); for (var i = messages.length - 1; i >= 0; i--) if (ids.includes(i)) messages.splice(i, 1);
    reindex(); localEdit(); return Promise.resolve(window.getChatMessages());
  };
  window.triggerSlash = async function (source) {
    var pipe = "", stack = [], sent = false;
    try {
      var commands = pipeline(String(source || ""));
      for (var raw of commands) {
        var match = /^\/([a-z]+)(?:\s+([\s\S]*))?$/i.exec(raw);
        if (!match) throw new Error("STscript: 无效命令 " + raw.slice(0, 40));
        var cmd = match[1].toLowerCase(), text = macro(match[2] || "", pipe);
        if (!enabled("stscript") && !["send", "setinput", "trigger"].includes(cmd)) throw new Error("STscript 插件已关闭：/" + cmd);
        var active = stack.every(function (frame) { return frame.active; });
        if (cmd === "if") { stack.push({ active: active && condition(text), parent: active, alternate: false }); continue; }
        if (cmd === "else") { var frame = stack[stack.length - 1]; if (!frame || frame.alternate) throw new Error("STscript: /else 没有匹配的 /if"); frame.active = frame.parent && !frame.active; frame.alternate = true; continue; }
        if (cmd === "endif") { if (!stack.length) throw new Error("STscript: /endif 没有匹配的 /if"); stack.pop(); continue; }
        if (!active) continue;
        var parsed = args(text), o = parsed.options, body = parsed.text, key, n;
        switch (cmd) {
          case "send":
            body = body || stringify(pipe); if (!body) throw new Error("/send 需要正文");
            host("send", body); sent = true; pipe = body; break;
          case "sendas": case "sys": case "comment":
            await window.createChatMessages([{ role: cmd === "sys" ? "system" : "assistant", name: o.name || (cmd === "comment" ? "注释" : D.character), message: body }]); pipe = body; break;
          case "trigger": case "gen": case "continue":
            if (cmd === "continue") window.toastr.warning("/continue 映射为重新生成，不保证前缀续写");
            if (cmd === "gen" && body) { host("send", body); sent = true; }
            else if (!sent) { host("regenerate"); sent = true; }
            pipe = ""; break;
          case "setinput": host("draft", body || stringify(pipe)); pipe = body || stringify(pipe); break;
          case "setvar": case "addvar": case "incvar": case "decvar":
            if (!enabled("mvu")) throw new Error("MVU 插件已关闭");
            key = o.key || (cmd === "setvar" && Object.keys(o).length ? Object.keys(o)[0] : body.split(/\s+/)[0]);
            if (!key || !safeKey(key)) throw new Error("无效变量名");
            var operand = o.key ? (o.value !== undefined ? o.value : body) : o[key] !== undefined ? o[key] : body.slice(key.length).trim();
            if (cmd === "setvar") variables[key] = value(operand || stringify(pipe));
            else { n = cmd === "incvar" ? 1 : cmd === "decvar" ? -1 : Number(operand || pipe || 0); var old = Number(variables[key] || 0); if (!Number.isFinite(n) || !Number.isFinite(old)) throw new Error("变量运算需要数字"); variables[key] = old + n; }
            pipe = stringify(variables[key]); await setVariables(variables); break;
          case "getvar": key = o.key || body; pipe = stringify(variables[key]); break;
          case "echo": pipe = body || stringify(pipe); window.toastr.info(pipe); break;
          case "pass": pipe = body || stringify(pipe); break;
          case "delay": n = Number(body); if (!Number.isFinite(n) || n < 0 || n > 10000) throw new Error("/delay 范围为 0–10000 毫秒"); await new Promise(function (resolve) { setTimeout(resolve, n); }); break;
          case "random":
            var bounds = body.split(/\s+/).filter(Boolean); var min = Number(o.min !== undefined ? o.min : bounds.length > 1 ? bounds[0] : 0), max = Number(o.max !== undefined ? o.max : bounds.length ? bounds[bounds.length - 1] : 100);
            min = Math.ceil(min); max = Math.floor(max); if (!Number.isFinite(min) || !Number.isFinite(max) || max < min) throw new Error("/random 范围无效"); pipe = String(min + Math.floor(Math.random() * (max - min + 1))); break;
          case "pick":
            var list = value(body || stringify(pipe)); if (!Array.isArray(list)) list = String(list).split("::"); if (!list.length) throw new Error("/pick 需要非空列表"); pipe = stringify(list[Math.floor(Math.random() * list.length)]); break;
          case "message": pipe = (window.getChatMessages(body || "latest")[0] || {}).message || ""; break;
          case "messages": pipe = JSON.stringify(window.getChatMessages(body || "all")); break;
          case "delete": await window.deleteChatMessages(body || "latest"); pipe = ""; break;
          case "hide": case "unhide":
            for (var id of indexes(body || "latest")) if (messages[id]) await window.setChatMessage({ is_hidden: cmd === "hide" }, id); break;
          default:
            var dynamicCommand = dynamicCommands[cmd];
            if (dynamicCommand && typeof dynamicCommand.callback === "function") { pipe = stringify(await dynamicCommand.callback(body, pipe)); break; }
            throw new Error("不支持的 STscript 命令：/" + cmd);
        }      }
      if (stack.length) throw new Error("STscript: 缺少 /endif");
      return stringify(pipe);
    } catch (error) { window.toastr.warning(error.message); throw error; }
  };

  function toPath(path) {
    if (Array.isArray(path)) return path.slice();
    return String(path || "").replace(/\[(\w+)\]/g, ".$1").split(".").filter(function (part) { return part !== ""; });
  }
  function at(object, path) {
    var parts = toPath(path), value = object;
    for (var i = 0; i < parts.length; i++) { if (value === null || value === undefined) return undefined; value = value[parts[i]]; }
    return value;
  }
  function put(object, path, value) {
    var parts = toPath(path), cursor = object;
    if (!parts.length || !parts.every(safeKey)) throw new Error("无效变量路径");
    for (var i = 0; i < parts.length - 1; i++) {
      var key = parts[i];
      if (cursor[key] === null || typeof cursor[key] !== "object") cursor[key] = /^\d+$/.test(parts[i + 1]) ? [] : {};
      cursor = cursor[key];
    }
    cursor[parts[parts.length - 1]] = value;
  }
  function lodash(value) {
    function chain(list) {
      return {
        value: function () { return list; },
        sortBy: function (fn) { return chain(list.slice().sort(function (a, b) { var x = typeof fn === "function" ? fn(a) : at(a, fn), y = typeof fn === "function" ? fn(b) : at(b, fn); return x < y ? -1 : x > y ? 1 : 0; })); },
        map: function (fn) { return chain(list.map(fn)); },
        filter: function (fn) { return chain(list.filter(fn)); },
        flatMap: function (fn) { return chain(list.flatMap(fn)); },
        last: function () { return list.length ? list[list.length - 1] : undefined; },
        join: function (sep) { return list.join(sep); },
        forEach: function (fn) { list.forEach(fn); return chain(list); }
      };
    }
    return chain(Array.isArray(value) ? value.slice() : []);
  }
  function deepEqual(a, b) { try { return JSON.stringify(a) === JSON.stringify(b); } catch (_) { return a === b; } }
  Object.assign(lodash, {
    get: function (object, path, fallback) { var value = at(object, path); return value === undefined ? fallback : value; },
    set: function (object, path, value) { put(object, path, value); return object; },
    has: function (object, path) { return at(object, path) !== undefined; },
    unset: function (object, path) { var parts = toPath(path), last = parts.pop(), parent = parts.length ? at(object, parts) : object; if (last !== undefined) { if (Array.isArray(parent)) parent.splice(Number(last), 1); else if (parent && typeof parent === "object") delete parent[last]; } return true; },
    update: function (object, path, fn) { var value = fn(at(object, path)); put(object, path, value); return object; },
    clamp: function (value, min, max) { return Math.min(max, Math.max(min, value)); },
    isObject: function (value) { return value !== null && typeof value === "object"; },
    isPlainObject: function (value) { return value !== null && typeof value === "object" && !Array.isArray(value); },
    isArray: Array.isArray,
    isNil: function (value) { return value === null || value === undefined; },
    isEqual: deepEqual,
    isEmpty: function (value) { return value === null || value === undefined || (typeof value === "object" && Object.keys(value).length === 0); },
    cloneDeep: clone,
    debounce: function (fn, wait) { var timer; return function () { var ctx = this, args = arguments; clearTimeout(timer); timer = setTimeout(function () { fn.apply(ctx, args); }, wait || 0); }; },
    throttle: function (fn, wait) { var last = 0, timer; return function () { var ctx = this, args = arguments, now = Date.now(); if (now - last >= (wait || 0)) { last = now; fn.apply(ctx, args); } else { clearTimeout(timer); timer = setTimeout(function () { last = Date.now(); fn.apply(ctx, args); }, (wait || 0) - (now - last)); } }; },
    merge: function (target) { for (var i = 1; i < arguments.length; i++) { var source = arguments[i] || {}; Object.keys(source).forEach(function (key) { target[key] = source[key]; }); } return target; },
    assign: function (target) { return Object.assign.apply(Object, arguments); },
    forEach: function (object, callback) { Object.keys(object || {}).forEach(function (key) { callback(object[key], key); }); },
    map: function (array, callback) { return (array || []).map(callback); },
    filter: function (array, callback) { return (array || []).filter(callback); },
    find: function (array, callback) { return (array || []).find(callback); },
    includes: function (array, value) { return (array || []).indexOf(value) >= 0; },
    pick: function (object, keys) { var out = {}; (keys || []).forEach(function (key) { if (object && key in object) out[key] = object[key]; }); return out; },
    toPath: toPath,
    last: function (array) { return array && array.length ? array[array.length - 1] : undefined; },
    dropRight: function (array, n) { return (array || []).slice(0, Math.max(0, (array || []).length - (n || 1))); },
    pullAt: function (array, index) { return (array || []).splice(index, 1); },
    sortBy: function (array, fn) { return lodash(array).sortBy(fn); }
  });
  window._ = lodash;
  window.lodash = lodash;

  window.substitudeMacros = function (text) { return macro(text, ""); };
  window.getLastMessageId = function () { return messages.length - 1; };
  window.getCharacter = function () { return clone(D.characterData || { name: D.character || "" }); };
  window.getWorldbook = function () { return clone(D.worldbook || {}); };
  window.getLorebookEntries = function () { return clone((D.worldbook || {}).entries || []); };
  window.formatAsTavernRegexedString = function () { throw new Error("不支持脚本内酒馆正则格式化；App 在展示阶段应用角色正则"); };
  window.getModel = function () { return D.model || ""; };
  window.sendMessage = function (text) { if (!String(text || "").trim()) throw new Error("消息不能为空"); host("send", String(text)); return Promise.resolve(); };
  var eventSource = { on: window.eventOn, once: window.eventOnce, emit: window.eventEmit, removeListener: window.eventRemoveListener };
  var extensionSettings = {}; // Page-local stub, never claims to persist ST extension settings.
  window.SillyTavern = {
    chat: messages,
    getContext: function () { return {
      chat: messages, characters: [window.getCharacter()], character: window.getCharacter(),
      name1: D.user || "我", name2: D.character || "", chatId: D.storyId || "", characterId: 0,
      eventSource: eventSource, eventTypes: EVENTS, extensionSettings: extensionSettings,
      SlashCommandParser: slashParser, SlashCommand: { parser: slashParser, fromProps: function (props) { return props; } },
      registerSlashCommand: window.registerSlashCommand, getButtonEvent: window.getButtonEvent, readButtonEvent: window.readButtonEvent,
      initializeGlobal: window.initializeGlobal, getTavernVersion: window.getTavernVersion, getTavernHelperVersion: window.getTavernHelperVersion,
      saveSettingsDebounced: function () {},
      messageFormatting: function (text) { return String(text).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/\n/g, "<br>"); }
    }; },
    eventSource: eventSource, eventTypes: EVENTS
  };
  window.registerSlashCommand = function (definition) {
    if (!definition || !definition.name) throw new Error("registerSlashCommand 需要 name");
    dynamicCommands[String(definition.name).toLowerCase()] = definition;
    return definition.name;
  };
  window.getButtonEvent = function (name) { return "mio:button:" + String(name || "default"); };
  window.readButtonEvent = function (name) { return "mio:button:" + String(name || "default"); };
  window.initializeGlobal = function () { return window; };
  window.getTavernVersion = function () { return "1.13.0"; };
  // Cards gate features on the Tavern Helper version. The MVU runtime (MagVarUpdate) refuses
  // anything below 3.4.17 with a "版本不兼容" toast, yet the API surface it uses is the one this
  // host already provides, so report the level the bridge is compatible with.
  window.getTavernHelperVersion = function () { return "3.4.17"; };
  window.getScriptId = function () { return "mio-card"; };
  var slashParser = {
    commands: dynamicCommands,
    addCommandObject: function (definition) { return window.registerSlashCommand(definition); },
    addCommand: function (name, callback, helpString) { return window.registerSlashCommand({ name: name, callback: callback, helpString: helpString }); },
    registerSlashCommand: function (definition) { return window.registerSlashCommand(definition); }
  };
  var helperNames = ["getChatMessages", "getCurrentMessageId", "setChatMessage", "setChatMessages", "createChatMessages", "deleteChatMessages", "getVariables", "replaceVariables", "insertOrAssignVariables", "substitudeMacros", "getLastMessageId", "getCharacter", "getWorldbook", "getLorebookEntries", "formatAsTavernRegexedString", "triggerSlash", "eventOn", "eventOnce", "eventEmit", "eventRemoveListener", "toastr", "getModel", "sendMessage", "registerSlashCommand", "getButtonEvent", "readButtonEvent", "initializeGlobal", "getTavernVersion", "getTavernHelperVersion"];
  window.TavernHelper = {};
  helperNames.forEach(function (name) { window.TavernHelper[name] = window[name]; });
  window.getvar = function (key) { return enabled("mvu") ? clone(variables[key]) : undefined; };
  window.setvar = function (key, value) { if (!enabled("mvu")) throw new Error("MVU 插件已关闭"); if (!safeKey(key)) throw new Error("无效变量名"); variables[key] = value; return setVariables(variables); };
  if (!enabled("mvu")) { delete window.Mvu; delete window.MioMvu; }
  if (!enabled("tavern-helper")) {
    delete window.TavernHelper; delete window.SillyTavern;
    // Keep independently enabled STscript and MVU APIs; helper methods fail explicitly.
    helperNames.filter(function (name) { return !["triggerSlash", "toastr", "getVariables", "replaceVariables", "insertOrAssignVariables"].includes(name); }).forEach(function (name) {
      window[name] = function () { throw new Error("Tavern Helper 插件已关闭"); };
    });
    return;
  }

  document.addEventListener("error", function (event) { var target = event.target; if (target && target.tagName === "IMG") target.style.visibility = "hidden"; }, true);
  document.addEventListener("DOMContentLoaded", function () {
    try {
      var area = document.createElement("textarea");
      area.id = "send_textarea";
      area.style.cssText = "position:absolute;left:-9999px;top:0;width:1px;height:1px;opacity:0";
      area.addEventListener("input", function () { host("draft", area.value); });
      document.body.appendChild(area);
      ["send_but", "user_avatar_image"].forEach(function (id) {
        var node = document.createElement(id === "send_but" ? "button" : "img");
        node.id = id;
        node.style.cssText = "position:absolute;left:-9999px;top:0;width:1px;height:1px;opacity:0";
        if (id === "send_but") node.addEventListener("click", function () { var text = area.value; if (text) { host("send", text); area.value = ""; } });
        document.body.appendChild(node);
      });
      emit(EVENTS.MESSAGE_RECEIVED, { message_id: currentId });
    } catch (e) {}
  });
})();
