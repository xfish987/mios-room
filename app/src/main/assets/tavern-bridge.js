/* Local Tavern-compatible bridge for card UI panels. Native bridge exposes no network, files or secrets. HTTPS is controlled by the remote-assets plugin. */
(function () {
  "use strict";
  var D = window.__MIO__ || {};
  var sessionParent;
  try { if (window.parent !== window && window.parent.__MIO_SESSION__) sessionParent = window.parent; } catch (_) {}
  if (sessionParent) {
    var sharedNames = ["getChatMessages", "setChatMessage", "setChatMessages", "createChatMessages", "deleteChatMessages", "getVariables", "replaceVariables", "setVariables", "insertOrAssignVariables", "deleteVariable", "Mvu", "MioMvu", "toastr", "triggerSlash", "_", "lodash", "substitudeMacros", "getLastMessageId", "getCharacter", "getWorldbook", "getWorldbookNames", "loadWorldbook", "createOrReplaceWorldbook", "deleteWorldbook", "getLorebookEntries", "getCurrentCharacterId", "getCurrentCharacterName", "getCharWorldbookNames", "setCurrentCharLorebooks", "formatAsTavernRegexedString", "getModel", "sendMessage", "SillyTavern", "registerSlashCommand", "getButtonEvent", "readButtonEvent", "initializeGlobal", "getTavernVersion", "getTavernHelperVersion", "getScriptId", "getvar", "setvar", "eventEmit", "eventRemoveListener", "getCurrentChatId", "getOneCharacter", "getRequestHeaders", "getScriptTrees", "replaceScriptTrees", "getExtensionPrompt", "setExtensionPrompt", "injectPrompts", "uninjectPrompts", "tavern_events", "getScriptButtons", "setScriptButtons", "appendInexistentScriptButtons"];
    sharedNames.forEach(function (name) {
      Object.defineProperty(window, name, { configurable: true, get: function () { return sessionParent[name]; }, set: function (value) { sessionParent[name] = value; } });
    });
    window.getCurrentMessageId = function () {
      return typeof D.messageIndex === "number" ? D.messageIndex : 0;
    };
    window.__mioParentUpdate = function (data) {
      if (!data || typeof data !== "object") return;
      D = data;
      window.__MIO__ = data;
    };
    var subscriptions = [];
    ["eventOn", "eventOnce"].forEach(function (name) {
      window[name] = function () {
        var subscription = sessionParent[name].apply(sessionParent, arguments);
        if (subscription && typeof subscription.stop === "function") subscriptions.push(subscription);
        return subscription;
      };
    });
    window.eventMakeFirst = function () {
      var method = sessionParent.eventMakeFirst || sessionParent.eventOn;
      var subscription = method.apply(sessionParent, arguments);
      if (subscription && typeof subscription.stop === "function") subscriptions.push(subscription);
      return subscription;
    };
    window.addEventListener("unload", function () { subscriptions.forEach(function (subscription) { subscription.stop(); }); });
    if (sessionParent.TavernHelper) {
      window.TavernHelper = Object.create(sessionParent.TavernHelper);
      window.TavernHelper.getCurrentMessageId = window.getCurrentMessageId;
      window.TavernHelper.eventOn = window.eventOn;
      window.TavernHelper.eventOnce = window.eventOnce;
      window.TavernHelper.eventMakeFirst = window.eventMakeFirst;
    }
    return;
  }
  function enabled(id) { return !D.plugins || D.plugins[id] !== false; }
  var messages = Array.isArray(D.messages) ? D.messages : [];
  var variables = enabled("mvu") && D.variables && typeof D.variables === "object" ? D.variables : {};
  var worldbooks = Object.create(null);
  if (D.worldbook && typeof D.worldbook === "object") worldbooks["当前世界书"] = D.worldbook;
  var currentWorldbook = Object.keys(worldbooks)[0] || "";
  var currentId = typeof D.messageIndex === "number" ? D.messageIndex : 0;
  // SillyTavern clients locate a host by the chat DOM contract (`#chat`). Keep a hidden,
  // inert container so tools that look for the public parent-window marker can attach.
  try {
    if (!document.getElementById("chat")) {
      var chatRoot = document.createElement("div");
      chatRoot.id = "chat";
      chatRoot.style.cssText = "position:absolute;left:-9999px;top:0;width:1px;height:1px;overflow:hidden;opacity:0;pointer-events:none";
      (document.body || document.documentElement).appendChild(chatRoot);
    }
  } catch (_) {}
  var dynamicCommands = Object.create(null);
  var EVENTS = {
    VARIABLE_UPDATE_STARTED: "mio:variable-update-started",
    VARIABLE_UPDATE_ENDED: "mio:variable-update-ended",
    MESSAGE_RECEIVED: "message_received",
    MESSAGE_SENT: "message_sent"
  };
  // SillyTavern's public event names. Extensions read the constants from `tavern_events`, and
  // some compare them with the literals, so these must be the real values, not local ones.
  window.tavern_events = {
    APP_READY: "app_ready",
    GENERATION_STARTED: "generation_started",
    GENERATION_STOPPED: "generation_stopped",
    GENERATION_ENDED: "generation_ended",
    GENERATION_AFTER_COMMANDS: "generation_after_commands",
    MESSAGE_SENT: "message_sent",
    MESSAGE_RECEIVED: "message_received",
    USER_MESSAGE_RENDERED: "user_message_rendered",
    CHARACTER_MESSAGE_RENDERED: "character_message_rendered",
    MESSAGE_DELETED: "message_deleted",
    MESSAGE_UPDATED: "message_updated",
    MESSAGE_EDITED: "message_edited",
    MESSAGE_SWIPED: "message_swiped",
    CHAT_CHANGED: "chat_id_changed",
    CHAT_LOADED: "chat_loaded",
    SETTINGS_LOADED: "settings_loaded",
    VARIABLE_UPDATE_STARTED: EVENTS.VARIABLE_UPDATE_STARTED,
    VARIABLE_UPDATE_ENDED: EVENTS.VARIABLE_UPDATE_ENDED
  };
  function clone(value) { try { return JSON.parse(JSON.stringify(value)); } catch (e) { return value; } }
  function host(method, value) {
    try { if (window.MioHost && typeof window.MioHost[method] === "function") window.MioHost[method](value); } catch (e) {}
  }
  function emit(name, detail) {
    fire(name, detail);
    document.dispatchEvent(new CustomEvent(name, { detail: detail, bubbles: true }));
    window.dispatchEvent(new CustomEvent(name, { detail: detail }));
  }
  /**
   * Our own listener order, not the DOM's. An event dispatched at the document target runs its
   * listeners in registration order regardless of the capture flag, but cards need
   * `eventMakeFirst` handlers (prompt injection) to run before ordinary ones.
   */
  function fire(name, detail) {
    var args = detail && detail.__mioEventArgs === true ? detail.args : [detail];
    var matching = eventListeners.filter(function (entry) { return entry.name === name; });
    matching.filter(function (entry) { return entry.first; }).reverse()
      .concat(matching.filter(function (entry) { return !entry.first; }))
      .forEach(function (entry) {
        if (entry.once) removeListener(entry);
        try { entry.handler.apply(null, args); } catch (error) { if (window.console) console.error(error); }
      });
  }
  function syncMessages() {
    messages.forEach(function (item) {
      item.data = { stat_data: clone(variables) };
      // SillyTavern extensions read `chat[]` directly and expect its native field names.
      item.mes = item.message;
      item.is_user = item.role === "user";
      item.send_date = item.time;
    });
  }
  syncMessages();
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
    var swipes = Array.isArray(item.swipes) ? item.swipes.slice() : item.message_id === 0 && item.role !== "user" && !D.chatMode && Array.isArray(D.swipes) && D.swipes.length ? D.swipes.slice() : [item.message || ""];
    return {
      message_id: item.message_id,
      name: item.name || "",
      role: item.role || "assistant",
      is_hidden: !!item.is_hidden,
      message: item.message || "",
      data: { stat_data: clone(variables) },
      extra: {},
      swipes: swipes,
      swipe_id: item.swipe_id || 0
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

  // Tavern Helper exposes the card's script tree so tools can edit the Zod schema in place.
  // This host keeps the tree in the running session; edits are not written back to the card.
  var scriptTrees = Array.isArray(D.tavernScripts) ? clone(D.tavernScripts) : [];
  function normalizeTree(tree) {
    if (!tree || typeof tree !== "object") return null;
    var out = clone(tree);
    if (!out.id) out.id = "script-" + Math.random().toString(36).slice(2, 10);
    if (out.type !== "folder") out.type = "script";
    out.name = String(out.name || "");
    out.content = String(out.content || "");
    out.enabled = out.enabled !== false;
    return out;
  }
  scriptTrees = scriptTrees.map(normalizeTree).filter(Boolean);
  window.getScriptTrees = function (scope) { return scope && ["global", "preset"].includes(scope.type) ? [] : clone(scriptTrees); };
  window.getScriptTree = function (id) { return clone(scriptTrees.find(function (tree) { return tree.id === id; }) || null); };
  window.replaceScriptTrees = function (trees) {
    if (!Array.isArray(trees)) throw new TypeError("replaceScriptTrees 需要脚本数组");
    scriptTrees = trees.map(normalizeTree).filter(Boolean);
    host("scripts", JSON.stringify(scriptTrees));
    emit("mio:script-trees-changed", { scripts: clone(scriptTrees) });
    return true;
  };

  window.Mvu = {
    events: EVENTS,
    getMvuData: function () { return { stat_data: clone(variables) }; },
    replaceMvuData: function (data) { return setVariables(data); },
    setMvuData: function (data) { return setVariables(data); },
    isDuringExtraAnalysis: function () { return false; }
  };
  window.MioMvu = window.Mvu;

  var eventListeners = [];
  function subscribe(name, handler, once, first) {
    if (typeof handler !== "function") throw new TypeError("事件监听器必须是函数");
    var entry = { name: name, handler: handler, once: !!once, first: !!first };
    // `eventMakeFirst` handlers run before the ordinary ones, and the last first-handler
    // registered runs first; extensions rely on this to inject prompts before a generation.
    if (first) eventListeners.unshift(entry); else eventListeners.push(entry);
    return { stop: function () { removeListener(entry); } };
  }
  function removeListener(entry) {
    var index = eventListeners.indexOf(entry);
    if (index >= 0) eventListeners.splice(index, 1);
  }
  window.eventOn = function (name, handler) { return subscribe(name, handler, false, false); };
  window.eventOnce = function (name, handler) { return subscribe(name, handler, true, false); };
  window.eventMakeFirst = function (name, handler) { return subscribe(name, handler, false, true); };
  window.eventEmit = function (name) {
    var values = Array.prototype.slice.call(arguments, 1);
    emit(name, values.length <= 1 ? values[0] : { __mioEventArgs: true, args: values });
  };
  window.eventRemoveListener = function (name, handler) {
    eventListeners.slice().forEach(function (entry) { if (entry.name === name && entry.handler === handler) removeListener(entry); });
  };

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
    var out = String(text).replace(/\{\{getvar::([^{}]+)}}/gi, function (_, key) { return stringify(variables[key]); })
      .replace(/\{\{pipe}}/gi, stringify(pipe)).replace(/\{\{user}}/gi, D.user || "我").replace(/\{\{char}}/gi, D.character || "");
    Object.keys(macroRegistry).forEach(function (name) {
      var pattern = new RegExp("\\{\\{" + name.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "\\}\\}", "gi");
      out = out.replace(pattern, function () { try { return stringify(macroRegistry[name]()); } catch (_) { return ""; } });
    });
    return out;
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
  window.setChatMessage = function (patch, id, options) {
    var item = messages[indexes(id)[0]]; if (!item) throw new Error("消息不存在");
    if (typeof patch === "string") {
      var swipe = options && options.swipe_id;
      if (item.message_id === 0 && messages.length === 1 && Number.isInteger(swipe) && D.swipes && D.swipes[swipe] === patch) {
        host("selectGreeting", swipe);
        item.message = patch;
        item.swipe_id = swipe;
        return Promise.resolve(wrap(item));
      }
      patch = {message: patch};
    }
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
        var match = /^\/([\w-]+)(?:\s+([\s\S]*))?$/i.exec(raw);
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
            body = formatRegex(body, "slash_command", "raw");
            host("send", body); sent = true; pipe = body; break;
          case "sendas": case "sys": case "comment":
            body = formatRegex(body, "slash_command", "raw");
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
            if (dynamicCommand && typeof dynamicCommand.callback === "function") { pipe = stringify(await dynamicCommand.callback(o, body || stringify(pipe))); break; }
            // Card panels can invoke commands registered by the story-level runtime. The page
            // bridge cannot share JS globals with that runtime, so ask the native host to relay.
            if (window.MioHost && typeof window.MioHost.slash === "function") { host("slash", raw); pipe = ""; break; }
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
        values: function () { return chain(list.slice()); },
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
    return chain(value && typeof value === "object" ? Object.values(value) : []);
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
    mergeWith: function (target) {
      var customizer = typeof arguments[arguments.length - 1] === "function" ? arguments[arguments.length - 1] : null;
      var end = customizer ? arguments.length - 1 : arguments.length;
      function mergeInto(destination, source) {
        Object.keys(source || {}).forEach(function (key) {
          var next = source[key], current = destination[key];
          var decided = customizer ? customizer(current, next, key, destination, source) : undefined;
          if (decided !== undefined) destination[key] = decided;
          else if (current && next && typeof current === "object" && typeof next === "object" && !Array.isArray(current) && !Array.isArray(next)) mergeInto(current, next);
          else destination[key] = next;
        });
        return destination;
      }
      for (var i = 1; i < end; i++) mergeInto(target, arguments[i] || {});
      return target;
    },
    assign: function (target) { return Object.assign.apply(Object, arguments); },
    forEach: function (object, callback) { Object.keys(object || {}).forEach(function (key) { callback(object[key], key); }); },
    map: function (array, callback) { return (array || []).map(callback); },
    filter: function (array, callback) { return (array || []).filter(callback); },
    find: function (array, callback) { return (array || []).find(callback); },
    includes: function (array, value) { return (array || []).indexOf(value) >= 0; },
    pick: function (object, keys) { var out = {}; (keys || []).forEach(function (key) { if (object && key in object) out[key] = object[key]; }); return out; },
    omit: function (object, keys) { var list = Array.isArray(keys) ? keys : Array.prototype.slice.call(arguments, 1); var out = {}; Object.keys(object || {}).forEach(function (key) { if (!list.includes(key)) out[key] = object[key]; }); return out; },
    toPath: toPath,
    last: function (array) { return array && array.length ? array[array.length - 1] : undefined; },
    first: function (array) { return array && array.length ? array[0] : undefined; },
    head: function (array) { return array && array.length ? array[0] : undefined; },
    dropRight: function (array, n) { return (array || []).slice(0, Math.max(0, (array || []).length - (n || 1))); },
    pullAt: function (array, index) { return (array || []).splice(index, 1); },
    sortBy: function (array, fn) { return lodash(array).sortBy(fn); },
    add: function (a, b) { return (Number(a) || 0) + (Number(b) || 0); },
    concat: function (array) { var out = Array.isArray(array) ? array.slice() : (array === undefined || array === null ? [] : [array]); for (var i = 1; i < arguments.length; i++) out = out.concat(arguments[i]); return out; },
    range: function (start, end, step) { if (end === undefined) { end = start; start = 0; } step = step || (end < start ? -1 : 1); var out = []; for (var i = start; step > 0 ? i < end : i > end; i += step) out.push(i); return out; },
    size: function (value) { if (value === null || value === undefined) return 0; if (typeof value === "string" || Array.isArray(value)) return value.length; return Object.keys(value).length; },
    times: function (n, fn) { var out = []; for (var i = 0; i < (Number(n) || 0); i++) out.push(fn ? fn(i) : i); return out; },
    union: function () { var out = []; Array.prototype.forEach.call(arguments, function (list) { (list || []).forEach(function (item) { if (!out.includes(item)) out.push(item); }); }); return out; },
    intersectionBy: function () {
      var lists = Array.prototype.slice.call(arguments);
      var iteratee = typeof lists[lists.length - 1] === "function" ? lists.pop() : function (item) { return at(item, lists[lists.length - 1]); };
      var first = lists.shift() || [];
      var seen = first.map(function (item) { return iteratee(item); });
      return first.filter(function (item, index) {
        var key = seen[index];
        return lists.every(function (list) { return (list || []).some(function (other) { return deepEqual(iteratee(other), key); }); });
      });
    },
    remove: function (array, predicate) { var removed = []; for (var i = (array || []).length - 1; i >= 0; i--) { var keep = typeof predicate === "function" ? predicate(array[i], i, array) : deepEqual(array[i], predicate); if (keep) removed.unshift(array.splice(i, 1)[0]); } return removed; },
    escape: function (text) { return String(text === undefined || text === null ? "" : text).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;"); },
    isDate: function (value) { return Object.prototype.toString.call(value) === "[object Date]"; },
    isString: function (value) { return typeof value === "string"; },
    isNumber: function (value) { return typeof value === "number"; },
    isFunction: function (value) { return typeof value === "function"; },
    max: function (array) { return Array.isArray(array) && array.length ? Math.max.apply(Math, array.map(Number)) : undefined; },
    min: function (array) { return Array.isArray(array) && array.length ? Math.min.apply(Math, array.map(Number)) : undefined; },
    maxBy: function (array, fn) { return (array || []).reduce(function (best, item) { return best === undefined || (typeof fn === "function" ? fn(item) : at(item, fn)) > (typeof fn === "function" ? fn(best) : at(best, fn)) ? item : best; }, undefined); },
    minBy: function (array, fn) { return (array || []).reduce(function (best, item) { return best === undefined || (typeof fn === "function" ? fn(item) : at(item, fn)) < (typeof fn === "function" ? fn(best) : at(best, fn)) ? item : best; }, undefined); },
    uniqBy: function (array, fn) { var seen = []; return (array || []).filter(function (item) { var key = typeof fn === "function" ? fn(item) : at(item, fn); if (seen.some(function (known) { return deepEqual(known, key); })) return false; seen.push(key); return true; }); },
    groupBy: function (array, fn) { var out = {}; (array || []).forEach(function (item) { var key = String(typeof fn === "function" ? fn(item) : at(item, fn)); (out[key] = out[key] || []).push(item); }); return out; },
    keyBy: function (array, fn) { var out = {}; (array || []).forEach(function (item) { out[String(typeof fn === "function" ? fn(item) : at(item, fn))] = item; }); return out; },
    sumBy: function (array, fn) { return (array || []).reduce(function (total, item) { return total + (Number(typeof fn === "function" ? fn(item) : at(item, fn)) || 0); }, 0); },
    chunk: function (array, size) { var out = [], step = Math.max(1, Number(size) || 1); for (var i = 0; i < (array || []).length; i += step) out.push(array.slice(i, i + step)); return out; },
    compact: function (array) { return (array || []).filter(Boolean); },
    flatten: function (array) { return (array || []).reduce(function (out, item) { return out.concat(Array.isArray(item) ? item : [item]); }, []); },
    isUndefined: function (value) { return value === undefined; },
    isNull: function (value) { return value === null; },
    castArray: function (value) { return Array.isArray(value) ? value : (value === undefined ? [] : [value]); },
    trim: function (text) { return String(text === undefined || text === null ? "" : text).trim(); },
    sample: function (array) { return array && array.length ? array[Math.floor(Math.random() * array.length)] : undefined; },
    shuffle: function (array) { var list = (array || []).slice(); for (var i = list.length - 1; i > 0; i--) { var j = Math.floor(Math.random() * (i + 1)); var swap = list[i]; list[i] = list[j]; list[j] = swap; } return list; },
    startCase: function (text) { return String(text || "").replace(/([a-z])([A-Z])/g, "$1 $2").replace(/[_-]+/g, " ").replace(/\b\w/g, function (c) { return c.toUpperCase(); }); },
    toLower: function (text) { return String(text === undefined || text === null ? "" : text).toLowerCase(); },
    toUpper: function (text) { return String(text === undefined || text === null ? "" : text).toUpperCase(); }
  });
  window._ = lodash;
  window.lodash = lodash;

  window.substitudeMacros = function (text) { return macro(text, ""); };
  window.getLastMessageId = function () { return messages.length - 1; };
  function buildCharacter() {
    var data = clone(D.characterData || {});
    data.name = data.name || D.character || "";
    data.description = data.description || "";
    data.personality = data.personality || "";
    data.scenario = data.scenario || "";
    data.first_mes = data.first_mes || "";
    data.mes_example = data.mes_example || "";
    data.avatar = data.avatar || currentCharacterId();
    data.data = data.data && typeof data.data === "object" ? data.data : {};
    return data;
  }
  /*
   * SillyTavern keeps one character object per open chat: `context.character` is literally
   * `characters[this_chid]`, and repeated `getContext()` calls hand back the same instances.
   * Tooling that pins a character and later verifies it compares those references, so handing
   * out a fresh clone per call reads as "the character changed". Keep one shared instance and
   * only rebuild it when the session payload changes.
   */
  var sharedCharacter = null;
  var sharedCharacters = null;
  function characterObject() {
    if (!sharedCharacter) sharedCharacter = buildCharacter();
    return sharedCharacter;
  }
  function charactersList() {
    if (!sharedCharacters) {
      var list = [characterObject()];
      if (currentCharacterId() !== "0") Object.defineProperty(list, currentCharacterId(), { value: list[0], configurable: true });
      sharedCharacters = list;
    }
    return sharedCharacters;
  }
  function resetCharacterCaches() {
    sharedCharacter = null;
    sharedCharacters = null;
  }
  // Tavern Helper helpers hand out copies; cards are allowed to mutate what they got.
  function stCharacter() { return clone(characterObject()); }
  window.getCharacter = function () { return stCharacter(); };
  window.getOneCharacter = function () { return stCharacter(); };
  window.getCurrentChatId = function () { return D.storyId || ""; };
  window.getRequestHeaders = function () { return {}; };
  window.getWorldbook = function (name) { return clone(worldbooks[name] || D.worldbook || {}); };
  window.getWorldbookNames = function () { return Object.keys(worldbooks); };
  window.loadWorldbook = function (name) { return Promise.resolve(clone(worldbooks[name] || {})); };
  window.createOrReplaceWorldbook = function (name, data) { if (name) worldbooks[String(name)] = clone(data || {}); return Promise.resolve(true); };
  // One stable id for every character-identity surface: Studio/Workshop tooling compares
  // `SillyTavern.getContext().characterId` with `getCurrentCharacterId()`, so they must agree.
  function currentCharacterId() {
    var data = D.characterData && typeof D.characterData === "object" ? D.characterData : {};
    return String(data.id || D.character || "mio");
  }
  window.getCurrentCharacterId = function () { return currentCharacterId(); };
  window.getCurrentCharacterName = function () { return D.character || ""; };
  window.getCharWorldbookNames = function () { return { primary: Object.keys(worldbooks)[0] || "", additional: [] }; };
  window.setCurrentCharLorebooks = function (lorebooks) { if (lorebooks && lorebooks.primary) currentWorldbook = String(lorebooks.primary); return Promise.resolve(); };
  window.getLorebookEntries = function (name) {
    var book = worldbooks[name] || worldbooks[currentWorldbook] || D.worldbook || {};
    return clone(book.entries || []);
  };
  function formatRegex(text, source, destination, options) {
    var ids = { user_input: 1, ai_output: 2, slash_command: 3, world_info: 5, reasoning: 6 };
    var id = ids[source] || Number(source);
    var depth = options && options.depth;
    return (D.regexRules || []).reduce(function (value, rule) {
      if (rule.disabled || [].concat(rule.placement || []).map(Number).indexOf(id) === -1) return value;
      if (rule.markdownOnly || rule.promptOnly) {
        if (!(destination === "display" && rule.markdownOnly || destination === "prompt" && rule.promptOnly)) return value;
      }
      if (depth != null && (rule.minDepth != null && depth < rule.minDepth || rule.maxDepth >= 0 && rule.maxDepth != null && depth > rule.maxDepth)) return value;
      var find = String(rule.findRegex || "");
      if (!find) return value;
      if (Number(rule.substituteRegex)) find = find.replace(/\{\{[^{}]+\}\}/g, function (m) {
        var v = macro(m, ""); return Number(rule.substituteRegex) === 2 ? v.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") : v;
      });
      var end = find[0] === "/" ? find.lastIndexOf("/") : -1;
      var re;
      try { re = end > 0 ? new RegExp(find.slice(1, end), find.slice(end + 1)) : new RegExp(find); }
      catch (_) { return value; }
      return value.replace(re, function () {
        var args = Array.from(arguments);
        var groups = typeof args[args.length - 1] === "object" ? args.pop() : {};
        args.splice(-2);
        return macro(String(rule.replaceString || "").replace(/\{\{match\}\}|\$(\d+)|\$<([^>]+)>/gi, function (_, n, name) {
          var capture = name ? groups[name] : args[Number(n || 0)];
          return (rule.trimStrings || []).reduce(function (v, t) { return v.split(macro(t, "")).join(""); }, capture || "");
        }), "");
      });
    }, String(text || ""));
  };
  window.formatAsTavernRegexedString = formatRegex;
  window.getModel = function () { return D.model || ""; };
  window.sendMessage = function (text) { if (!String(text || "").trim()) throw new Error("消息不能为空"); host("send", String(text)); return Promise.resolve(); };
  var eventSource = { on: window.eventOn, once: window.eventOnce, emit: window.eventEmit, removeListener: window.eventRemoveListener };
  var extensionSettings = {}; // Page-local stub, never claims to persist ST extension settings.
  // SillyTavern prompt injections. A card asks the host to add system turns to the next
  // generation; the app collects them right before building the prompt, so a "once" injection
  // is used by exactly one request. `getExtensionPrompt`/`setExtensionPrompt` keep the older
  // Tavern Helper shape for cards that only manage one slot at a time.
  var extensionPrompts = {};
  var injectionOrder = 0;
  function normalizeInjection(prompt, once) {
    if (!prompt || typeof prompt !== "object") throw new TypeError("injectPrompts 需要提示词对象");
    var id = String(prompt.id || "").trim();
    if (!id || !safeKey(id)) throw new Error("无效的注入提示词 id");
    var position = String(prompt.position || "in_chat");
    var depth = Number(prompt.depth);
    return {
      id: id,
      position: position,
      depth: Number.isFinite(depth) && depth >= 0 ? Math.floor(depth) : 0,
      role: ["system", "user", "assistant"].includes(prompt.role) ? prompt.role : "system",
      content: String(prompt.content === undefined || prompt.content === null ? "" : prompt.content),
      should_scan: prompt.should_scan !== false,
      once: !!once,
      order: ++injectionOrder
    };
  }
  function applyInjection(entry) {
    if (entry.position === "none" || !entry.content.trim()) { extensionPrompts[entry.id] = entry; return; }
    extensionPrompts[entry.id] = entry;
  }
  window.injectPrompts = function (prompts, options) {
    if (!Array.isArray(prompts)) throw new TypeError("injectPrompts 需要提示词数组");
    var once = !!(options && options.once);
    var applied = prompts.map(function (prompt) { return normalizeInjection(prompt, once); });
    applied.forEach(applyInjection);
    return { uninject: function () { applied.forEach(function (entry) { delete extensionPrompts[entry.id]; }); } };
  };
  window.uninjectPrompts = function (ids) {
    if (!Array.isArray(ids)) return;
    ids.forEach(function (id) { delete extensionPrompts[String(id)]; });
  };
  function collectedPrompts(consumeOnce) {
    var out = [];
    Object.keys(extensionPrompts).forEach(function (id) {
      var entry = extensionPrompts[id];
      if (!entry || entry.position === "none" || !String(entry.content).trim()) return;
      out.push({ id: entry.id, position: entry.position, depth: entry.depth, role: entry.role, content: entry.content, should_scan: entry.should_scan, once: entry.once, order: entry.order });
      if (consumeOnce && entry.once) delete extensionPrompts[id];
    });
    return out.sort(function (a, b) { return a.order - b.order; });
  }
  window.getExtensionPrompt = function (key) { var entry = extensionPrompts[key]; return entry ? entry.content : undefined; };
  window.setExtensionPrompt = function (key, value) {
    if (!safeKey(String(key))) throw new Error("无效扩展提示词名");
    if (value === undefined || value === null || String(value).trim() === "") { delete extensionPrompts[key]; return value; }
    extensionPrompts[key] = normalizeInjection({ id: key, content: String(value) }, false);
    return value;
  };
  // Native starts a generation by asking the host to run its pre-generation hooks, then reads
  // the injections the hooks published. The reply travels back through MioHost.injected.
  window.__mioGenerationStarted = function (requestId) {
    var args = ["normal", {}, false];
    emit(window.tavern_events.GENERATION_STARTED, { __mioEventArgs: true, args: args });
    emit(window.tavern_events.GENERATION_AFTER_COMMANDS, { __mioEventArgs: true, args: args });
    setTimeout(function () {
      host("injected", JSON.stringify({ requestId: requestId, prompts: collectedPrompts(true) }));
    }, 0);
    return true;
  };
  function finishGeneration(name) {
    emit(name, { __mioEventArgs: true, args: ["normal", {}, false] });
  }
  window.__mioGenerationEnded = function () { finishGeneration(window.tavern_events.GENERATION_ENDED); return true; };
  window.__mioGenerationStopped = function () { finishGeneration(window.tavern_events.GENERATION_STOPPED); return true; };
  // STscript script buttons are a Tavern-side UI affordance; keep them page-local.
  var scriptButtons = [];
  window.getScriptButtons = function () { return clone(scriptButtons); };
  window.setScriptButtons = function (buttons) { scriptButtons = Array.isArray(buttons) ? clone(buttons) : []; return clone(scriptButtons); };
  window.appendInexistentScriptButtons = function (buttons) {
    (Array.isArray(buttons) ? buttons : []).forEach(function (button) {
      var name = String((button && button.name) || button || "");
      if (!name || scriptButtons.some(function (item) { return String(item && item.name) === name; })) return;
      scriptButtons.push(clone(button));
    });
    return clone(scriptButtons);
  };
  window.SillyTavern = {
    chat: messages,
    characters: [],
    SlashCommandParser: SlashCommandParser,
    SlashCommand: SlashCommand,
    getContext: function () { return {
      chat: messages, characters: charactersList(), character: characterObject(), getOneCharacter: window.getOneCharacter,
      name1: D.user || "我", name2: D.character || "", chatId: D.storyId || "", characterId: currentCharacterId(), this_chid: currentCharacterId(),
      getCurrentChatId: window.getCurrentChatId, getRequestHeaders: window.getRequestHeaders,
      eventSource: eventSource, eventTypes: EVENTS, extensionSettings: extensionSettings,
      chatMetadata: window.SillyTavern.chatMetadata,
      extensionPrompts: extensionPrompts, getExtensionPrompt: window.getExtensionPrompt, setExtensionPrompt: window.setExtensionPrompt,
      SlashCommandParser: SlashCommandParser, SlashCommand: SlashCommand,
      registerSlashCommand: window.registerSlashCommand, getButtonEvent: window.getButtonEvent, readButtonEvent: window.readButtonEvent,
      initializeGlobal: window.initializeGlobal, getTavernVersion: window.getTavernVersion, getTavernHelperVersion: window.getTavernHelperVersion,
      getScriptTrees: window.getScriptTrees, replaceScriptTrees: window.replaceScriptTrees,
      selectCharacterById: function () { return Promise.resolve(); },
      reloadCurrentChat: function () { return Promise.resolve(); },
      saveWorldInfo: function (name, book) { return window.SillyTavern.saveWorldInfo(name, book); },
      loadWorldInfo: function (name) { return window.SillyTavern.loadWorldInfo(name); },
      reloadWorldInfoEditor: function () { return Promise.resolve(); },
      updateWorldInfoList: function () { return Promise.resolve(); },
      saveSettingsDebounced: function () {},
      messageFormatting: function (text) { return String(text).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/\n/g, "<br>"); }
    }; },
    eventSource: eventSource, eventTypes: EVENTS
  };
  window.SillyTavern.characters = charactersList();
  // Extensions sometimes call these off the top-level object instead of `getContext()`.
  window.SillyTavern.getCurrentChatId = window.getCurrentChatId;
  window.SillyTavern.getCurrentCharacterId = function () { return currentCharacterId(); };
  window.SillyTavern.getCurrentCharacterName = window.getCurrentCharacterName;
  window.SillyTavern.getRequestHeaders = window.getRequestHeaders;
  window.SillyTavern.characterId = currentCharacterId();
  window.SillyTavern.extensionSettings = extensionSettings;
  window.SillyTavern.chatMetadata = {};

  var macroRegistry = Object.create(null);
  window.SillyTavern.registerMacro = function (name, fn) { if (typeof fn === "function") macroRegistry[String(name).toLowerCase()] = fn; };
  window.SillyTavern.unregisterMacro = function (name) { delete macroRegistry[String(name).toLowerCase()]; };
  window.SillyTavern.getCurrentLocale = function () { return "zh-CN"; };
  window.SillyTavern.getChatCompletionModel = function () { return D.model || ""; };
  window.SillyTavern.chatCompletionSettings = {};
  window.SillyTavern.loadWorldInfo = function (name) {
    var book = clone(worldbooks[name || currentWorldbook] || {});
    var entries = Object.create(null);
    function validUid(value) {
      var n = Number(value);
      return Number.isInteger(n) && n >= 0 && n <= 2147483647 && String(n) === String(value) ? n : null;
    }
    var rows = Object.entries(book.entries || {}).filter(function (row) {
      return row[1] && typeof row[1] === "object" && !Array.isArray(row[1]);
    }).map(function (row) {
      return { entry: row[1], preferred: validUid(row[1].uid) ?? validUid(row[1].id) ?? validUid(row[0]) };
    });
    var reserved = new Set(rows.map(function (row) { return row.preferred; }));
    var next = 0;
    rows.forEach(function (row) {
      var uid = row.preferred;
      if (uid === null || uid in entries) {
        while (reserved.has(next) || next in entries) next++;
        uid = next++;
      }
      row.entry.uid = uid;
      if (row.entry.disable == null && typeof row.entry.enabled === "boolean") row.entry.disable = !row.entry.enabled;
      if (row.entry.displayIndex == null) row.entry.displayIndex = row.entry.extensions?.display_index ?? uid;
      entries[uid] = row.entry;
    });
    book.entries = entries;
    return Promise.resolve(book);
  };
  window.SillyTavern.saveWorldInfo = function () { return Promise.resolve({}); };
  window.SillyTavern.saveChat = function () { return Promise.resolve(); };
  window.SillyTavern.updateWorldInfoList = function () { return Promise.resolve(); };
  window.SillyTavern.getCharacterCardFields = function () {
    return { name: D.character || "", description: (D.characterData && D.characterData.description) || "", personality: (D.characterData && D.characterData.personality) || "", scenario: (D.characterData && D.characterData.scenario) || "", mes_example: (D.characterData && D.characterData.mes_example) || "" };
  };
  window.SillyTavern.POPUP_TYPE = { TEXT: 1, CONFIRM: 2, INPUT: 3 };
  window.SillyTavern.POPUP_RESULT = { AFFIRMATIVE: 1, NEGATIVE: 0, CANCELLED: null };
  // Popups have no native surface here; behaving as "dismissed" keeps callers on their fallback path.
  window.SillyTavern.callGenericPopup = function () { return Promise.resolve(null); };
  window.SillyTavern.ToolManager = { registerFunctionTool: function () {}, unregisterFunctionTool: function () {}, hasTool: function () { return false; }, isToolCallSupported: function () { return false; } };
  window.SillyTavern.unregisterFunctionTool = function () {};
  window.SillyTavern.saveSettingsDebounced = function () {};
  window.SillyTavern.reloadCurrentChat = function () { return Promise.resolve(); };
  window.SillyTavern.selectCharacterById = function () { return Promise.resolve(); };
  window.SillyTavern.reloadWorldInfoEditor = function () { return Promise.resolve(); };
  // Some tools read the parser off the top-level SillyTavern object rather than getContext().
  window.SillyTavern.SlashCommandParser = SlashCommandParser;
  window.SillyTavern.SlashCommand = SlashCommand;
  function SlashCommandParser() {}
  function SlashCommand() {}
  SlashCommandParser.commands = Object.create(null);
  SlashCommandParser.addCommandObject = function (definition) { return window.registerSlashCommand(definition); };
  SlashCommandParser.addCommand = function (name, callback, helpString) { return window.registerSlashCommand({ name: name, callback: callback, helpString: helpString }); };
  SlashCommandParser.registerSlashCommand = function (definition) { return window.registerSlashCommand(definition); };
  SlashCommand.fromProps = function (props) {
    if (!props || typeof props !== "object") throw new TypeError("SlashCommand.fromProps 需要对象");
    return props;
  };
  SlashCommand.parser = SlashCommandParser;
  function commandList() {
    return Object.keys(dynamicCommands).map(function (key) {
      var definition = dynamicCommands[key] || {};
      return { name: String(definition.name || key), aliases: (definition.aliases || []).map(String), help: String(definition.helpString || definition.help || "") };
    });
  }
  window.__mioCommands = commandList;
  window.registerSlashCommand = function (definition) {
    if (!definition || !definition.name || typeof definition.callback !== "function") throw new Error("registerSlashCommand 需要 name 和 callback");
    var names = [definition.name].concat(definition.aliases || []);
    names.forEach(function (name) {
      if (!/^[\w-]+$/.test(String(name))) throw new Error("无效的斜杠命令名：" + name);
    });
    names.forEach(function (name) {
      var key = String(name).toLowerCase();
      dynamicCommands[key] = definition;
      SlashCommandParser.commands[key] = definition;
    });
    try { host("commands", JSON.stringify(commandList())); } catch (_) {}
    return definition.name;
  };
  window.getButtonEvent = function (name) { return "mio:button:" + String(name || "default"); };
  window.readButtonEvent = function (name) { return "mio:button:" + String(name || "default"); };
  window.initializeGlobal = function (name, value) {
    if (typeof name === "string" && name) window[name] = value;
    return window;
  };
  window.getTavernVersion = function () { return "1.13.0"; };
  // Cards gate features on the Tavern Helper version. The MVU runtime (MagVarUpdate) refuses
  // anything below 3.4.17 with a "版本不兼容" toast, yet the API surface it uses is the one this
  // host already provides, so report the level the bridge is compatible with.
  window.getTavernHelperVersion = function () { return "3.4.17"; };
  window.getScriptId = function () { return "mio-card"; };
  // Workshop operates on a draft. The native confirmation writes all changed sections together.
  var workshopPatch = Object.create(null);
  var primaryBook = currentWorldbook;
  var savedLibrary = D.characterData?.data?.extensions?.mios_workshop || {};
  var additionalBooks = (savedLibrary.additional || []).slice();
  Object.entries(savedLibrary.books || {}).forEach(function (pair) { worldbooks[pair[0]] = clone(pair[1]); });
  function changedWorkshop(key, value) {
    workshopPatch[key] = clone(value);
    var button = document.getElementById("mio-workshop-save");
    if (button) button.hidden = false;
    var editor = document.getElementById("character_json_data");
    if (editor) editor.value = JSON.stringify(characterObject().data);
  }
  function changedLibrary() {
    var books = Object.create(null);
    Object.keys(worldbooks).filter(name => name !== primaryBook).forEach(name => { books[name] = worldbooks[name]; });
    changedWorkshop("library", { books: books, additional: additionalBooks });
  }
  window.__mioPreviewWorkshop = function () {
    if (Object.keys(workshopPatch).length) host("previewWorkshop", JSON.stringify({ characterId: currentCharacterId(), patch: workshopPatch }));
  };
  window.getCharWorldbookNames = function () { return { primary: primaryBook, additional: additionalBooks.slice() }; };
  window.setCurrentCharLorebooks = async function (name, options) {
    var names = (options || name).additional;
    if (!Array.isArray(names) || names.some(n => n === primaryBook || !Object.hasOwn(worldbooks, n))) throw Error("无效世界书绑定");
    additionalBooks = Array.from(new Set(names));
    changedLibrary();
    window.eventEmit("settings_updated");
  };
  var pageReplaceScripts = window.replaceScriptTrees;
  window.replaceScriptTrees = function (trees) {
    var result = pageReplaceScripts(trees);
    changedWorkshop("scripts", trees);
    return result;
  };
  function checkedBook(name) {
    if (typeof name !== "string" || !name.length || !safeKey(name)) throw Error("无效世界书名");
  }
  window.SillyTavern.saveWorldInfo = async function (name, raw) {
    checkedBook(name);
    if (!raw?.entries || typeof raw.entries !== "object") throw Error("无效世界书");
    var book = clone(raw);
    if (name === primaryBook) {
      var entries = Object.values(book.entries).map(function (entry) {
        var value = clone(entry);
        if (typeof value.disable === "boolean") value.enabled = !value.disable;
        return value;
      });
      if (Array.isArray(D.worldbook?.entries)) book.entries = entries;
      else book.entries = Object.fromEntries(entries.map(e => [e.uid, e]));
      changedWorkshop("book", book);
    }
    worldbooks[name] = clone(raw);
    if (name !== primaryBook) changedLibrary();
    window.eventEmit("worldinfo_updated", name, await window.SillyTavern.loadWorldInfo(name));
  };
  function workshopEntry(e, index) {
    var strategy = e.strategy, pos = e.position, group = e.effect || {}, recursion = e.recursion || {};
    return { uid:e.uid, comment:e.name, disable:!e.enabled, displayIndex:index, content:e.content,
      constant:strategy.type === "constant", vectorized:strategy.type === "vectorized", key:strategy.keys,
      selective:true, keysecondary:strategy.keys_secondary.keys, selectiveLogic:["and_any","not_all","not_any","and_all"].indexOf(strategy.keys_secondary.logic),
      scanDepth:strategy.scan_depth === "same_as_global" ? null : strategy.scan_depth,
      position:["before_character_definition","after_character_definition","before_author_note","after_author_note","at_depth","before_example_messages","after_example_messages","outlet"].indexOf(pos.type),
      role:["system","user","assistant"].indexOf(pos.role), depth:pos.depth, order:pos.order,
      useProbability:true, probability:e.probability, excludeRecursion:recursion.prevent_incoming, preventRecursion:recursion.prevent_outgoing,
      delayUntilRecursion:recursion.delay_until, sticky:group.sticky, cooldown:group.cooldown, delay:group.delay,
      outletName:e.outletName, group:e.group, groupOverride:e.groupOverride, groupWeight:e.groupWeight, useGroupScoring:e.useGroupScoring,
      matchWholeWords:e.matchWholeWords, caseSensitive:e.caseSensitive, automationId:e.automationId,
      matchPersonaDescription:e.matchPersonaDescription, matchCharacterDescription:e.matchCharacterDescription,
      matchCharacterPersonality:e.matchCharacterPersonality, matchCharacterDepthPrompt:e.matchCharacterDepthPrompt,
      matchScenario:e.matchScenario, matchCreatorNotes:e.matchCreatorNotes, triggers:e.triggers, ignoreBudget:e.ignoreBudget, extra:e.extra };
  }
  window.createOrReplaceWorldbook = async function (name, data) {
    checkedBook(name);
    if (!Array.isArray(data)) return window.SillyTavern.saveWorldInfo(name, data);
    var entries = Object.create(null);
    data.forEach(function (row, index) {
      if (!Number.isSafeInteger(row.uid) || Object.hasOwn(entries, row.uid)) throw Error("世界书 UID 无效或重复");
      entries[row.uid] = workshopEntry(row, index);
    });
    await window.SillyTavern.saveWorldInfo(name, {name:name, entries:entries});
    return true;
  };
  window.deleteWorldbook = async function (name) {
    checkedBook(name);
    if (name === primaryBook || additionalBooks.includes(name)) throw Error("请先解除世界书绑定");
    delete worldbooks[name]; changedLibrary(); window.eventEmit("worldinfo_deleted", name);
  };
  if (typeof window.fetch === "function") {
    var originalFetch = window.fetch.bind(window);
    window.fetch = async function (input, init) {
      var url = new URL(typeof input === "string" ? input : input.url, window.location.href);
      var endpoints = ["/api/worldinfo/get","/api/characters/get","/api/characters/merge-attributes","/api/settings/get"];
      if (url.origin !== "https://mio.local" || !endpoints.includes(url.pathname) || init?.method !== "POST") return originalFetch(input, init);
      var body = JSON.parse(init.body || "{}"), data = characterObject();
      function response(value, status) { return new Response(JSON.stringify(value), {status:status || 200,headers:{"Content-Type":"application/json"}}); }
      if (url.pathname === endpoints[0]) return Object.hasOwn(worldbooks, body.name) ? response(await window.SillyTavern.loadWorldInfo(body.name)) : response({},404);
      if (url.pathname === endpoints[3]) return response({world_names:Object.keys(worldbooks),settings:JSON.stringify({world_info_settings:{world_info:{charLore:[{name:data.avatar.replace(/\.[^/.]+$/, ""),extraBooks:additionalBooks}]}}})});
      if ((body.avatar_url || body.avatar) !== data.avatar) return response({},404);
      var ext = data.data.extensions || (data.data.extensions = {});
      ext.world = primaryBook;
      if (url.pathname === endpoints[1]) return response(data);
      var change = body.data?.extensions || {};
      if (Array.isArray(change.regex_scripts)) {
        ext.regex_scripts = clone(change.regex_scripts); changedWorkshop("regex", ext.regex_scripts);
      } else if (Array.isArray(change.tavern_helper?.scripts)) {
        ext.tavern_helper = Object.assign({}, ext.tavern_helper, {scripts:clone(change.tavern_helper.scripts)});
        changedWorkshop("scripts", ext.tavern_helper.scripts);
      } else return response({},400);
      return response({});
    };
  }
  var helperNames = ["getChatMessages", "getCurrentMessageId", "setChatMessage", "setChatMessages", "createChatMessages", "deleteChatMessages", "getVariables", "replaceVariables", "insertOrAssignVariables", "substitudeMacros", "getLastMessageId", "getCharacter", "getOneCharacter", "getCurrentCharacterId", "getCurrentCharacterName", "getCharWorldbookNames", "setCurrentCharLorebooks", "getCurrentChatId", "getRequestHeaders", "getScriptTrees", "getScriptTree", "replaceScriptTrees", "getWorldbook", "getWorldbookNames", "loadWorldbook", "createOrReplaceWorldbook", "deleteWorldbook", "getLorebookEntries", "formatAsTavernRegexedString", "triggerSlash", "eventOn", "eventOnce", "eventMakeFirst", "eventEmit", "eventRemoveListener", "toastr", "getModel", "sendMessage", "registerSlashCommand", "getButtonEvent", "readButtonEvent", "initializeGlobal", "getTavernVersion", "getTavernHelperVersion", "injectPrompts", "uninjectPrompts", "getScriptButtons", "setScriptButtons", "appendInexistentScriptButtons"];
  window.TavernHelper = {};
  helperNames.forEach(function (name) { window.TavernHelper[name] = window[name]; });
  window.TavernHelper.tavern_events = window.tavern_events;
  window.TavernHelper.getExtensionPrompt = window.getExtensionPrompt;
  window.TavernHelper.setExtensionPrompt = window.setExtensionPrompt;
  window.getvar = function (key) { return enabled("mvu") ? clone(variables[key]) : undefined; };
  window.setvar = function (key, value) { if (!enabled("mvu")) throw new Error("MVU 插件已关闭"); if (!safeKey(key)) throw new Error("无效变量名"); variables[key] = value; return setVariables(variables); };
  window.__MIO_SESSION__ = true;
  window.__mioUpdate = function (data, events) {
    if (!data || typeof data !== "object") throw new TypeError("会话更新需要数据对象");
    if (Array.isArray(events)) events.forEach(function (event) {
      if (!event || (event.type !== "sent" && event.type !== "received") || !Number.isInteger(event.messageId)) throw new Error("无效的消息事件");
    });
    var previousCount = messages.length;
    var oldVariables = JSON.stringify(variables);
    var nextMessages = Array.isArray(data.messages) ? clone(data.messages) : [];
    D = data;
    window.__MIO__ = data;
    if (!Object.keys(workshopPatch).length) resetCharacterCaches();
    try {
      Array.prototype.forEach.call(document.querySelectorAll("iframe"), function (frame) {
        try { if (frame.contentWindow && typeof frame.contentWindow.__mioParentUpdate === "function") frame.contentWindow.__mioParentUpdate(data); } catch (_) {}
      });
    } catch (_) {}
    messages.splice(0, messages.length);
    nextMessages.forEach(function (message) { messages.push(message); });
    currentId = typeof data.messageIndex === "number" ? data.messageIndex : 0;
    variables = enabled("mvu") && data.variables && typeof data.variables === "object" ? clone(data.variables) : {};
    if (Array.isArray(data.tavernScripts)) scriptTrees = data.tavernScripts.map(normalizeTree).filter(Boolean);
    syncMessages();
    if (oldVariables !== JSON.stringify(variables) && enabled("mvu")) emit(EVENTS.VARIABLE_UPDATE_ENDED, { stat_data: clone(variables) });
    if (Array.isArray(events)) {
      events.forEach(function (event) {
        emit(event.type === "sent" ? EVENTS.MESSAGE_SENT : EVENTS.MESSAGE_RECEIVED, event.messageId);
      });
    } else {
      for (var index = previousCount; index < messages.length; index++) {
        if (messages[index].role === "user") emit(EVENTS.MESSAGE_SENT, index);
        else if (messages[index].role === "assistant") emit(EVENTS.MESSAGE_RECEIVED, index);
      }
    }
  };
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
    } catch (e) {}
  });
})();
