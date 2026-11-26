# Build the app-native bundled Meowssiah preset from the SillyTavern SPreset.
# Output: app/src/main/assets/presets/meowssiah-2.1.7.json
import json, re, io, os, sys

SRC = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\admin\Downloads\Meowssiah-2.1.7.json"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "presets", "meowssiah-2.1.7.json")

d = json.load(open(SRC, encoding="utf-8"))
prompts = {p["identifier"]: p for p in d["prompts"]}
order = [o for g in d["prompt_order"] if g.get("character_id") == 100001 for o in g["order"]]
order_enabled = {o["identifier"]: o.get("enabled", True) for o in order}


def resolve(sid):
    if sid in prompts:
        return sid
    matches = [i for i in prompts if i.startswith(sid + "-")]
    if len(matches) != 1:
        raise SystemExit(f"cannot resolve prompt id {sid}: {matches}")
    return matches[0]


def drop_balanced_macros(text):
    """Remove {{// ... }} comment blocks with nested braces, mirroring TavernMacros."""
    out = []
    at = 0
    while at < len(text):
        start = text.find("{{", at)
        if start < 0:
            out.append(text[at:])
            break
        out.append(text[at:start])
        end = start + 2
        depth = 1
        while end < len(text) - 1 and depth > 0:
            pair = text[end:end + 2]
            if pair == "{{":
                depth += 1
                end += 2
            elif pair == "}}":
                depth -= 1
                if depth > 0:
                    end += 2
            else:
                end += 1
        if depth != 0:
            out.append(text[start:])
            break
        raw = text[start + 2:end].strip()
        # Keep ordinary macros ({{user}} etc.); drop comments only.
        if not raw.startswith("//"):
            out.append(text[start:end + 2])
        at = end + 2
    return "".join(out)


def clean(text):
    text = drop_balanced_macros(text)
    # SPreset UI/control directives are not part of the prompt the model should read.
    text = re.sub(r"<<<\|catgodml\|[^\n]*?>>>", "", text)
    text = text.replace("<|sep|>", "").replace("<|merge|>", "").replace("<run_tool_replacement>", "")
    text = text.replace("{{trim}}", "")
    # Normalize blank lines and trailing spaces left behind by the removals.
    text = "\n".join(line.rstrip() for line in text.splitlines())
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()


# id, name, optionName, group, exclusive, enabled, depth, marker, transform
SPEC = [
    # (source id, new id, option label, group, exclusive, enabled override, depth, marker)
    ("9c015364-9395-46a6-b6dc-fca5637e9f06", "meow-user-role", "", "", False, None, -1, False),
    ("enhanceDefinitions", "meow-summoning", "", "", False, None, -1, False),
    ("personaDescription", "personaDescription", "", "", False, None, -1, True),
    ("7a077e05", "meow-user-tag-close", "", "", False, None, -1, False),
    ("worldInfoBefore", "worldInfoBefore", "", "", False, None, -1, True),
    ("ab29af7b", "meow-char-tag-open", "", "", False, None, -1, False),
    ("charDescription", "charDescription", "", "", False, None, -1, True),
    ("charPersonality", "charPersonality", "", "", False, None, -1, True),
    ("34aca678", "meow-char-tag-close", "", "", False, None, -1, False),
    ("scenario", "scenario", "", "", False, None, -1, True),
    ("worldInfoAfter", "worldInfoAfter-MARKER", "", "", False, None, -1, True),
    ("nsfw", "meow-history-bridge", "", "", False, None, -1, False),
    ("dialogueExamples", "dialogueExamples", "", "", False, None, -1, True),
    ("chatHistory", "chatHistory", "", "", False, None, -1, True),
    ("jailbreak", "meow-after-history", "", "", False, None, -1, False),
    ("2cb59685", "meow-heading-character", "", "", False, None, -1, False),
    ("3682cbc5", "meow-emotion-calm", "😸情绪别太激烈", "角色控制", False, None, -1, False),
    ("37fc5f95", "meow-lifelike", "😸活人感加强", "角色控制", False, None, -1, False),
    ("b614d087", "meow-heading-nsfw", "", "", False, None, -1, False),
    ("18e1bcb1", "meow-nsfw-off", "⛔️关闭NSFW", "涩涩控制", False, False, -1, False),
    ("0fb9ef19", "meow-nsfw-restraint", "❤️防发情（明示才进）", "涩涩控制", False, None, -1, False),
    ("9f6fb39c", "meow-nsfw-intense", "❤️色色拉满（直白激烈）", "涩涩风格", True, False, -1, False),
    ("d6fa9105", "meow-nsfw-normal", "❤️正常温柔（重细节）", "涩涩风格", True, None, -1, False),
    ("b0930f00", "meow-nsfw-gentle", "❤️更加舒缓（弱化生理）", "涩涩风格", True, False, -1, False),
    ("80aa69d4", "meow-asmr", "❤️ASMR声效对话", "涩涩控制", False, None, -1, False),
    ("968c1caa", "meow-heading-style", "", "", False, None, -1, False),
    ("eda5ebe9", "meow-style-main", "📝s喵特调一（电影运镜）", "主文风选择", True, None, -1, False),
    ("1fd196ce", "meow-style-senses", "📝纯五感写实", "主文风选择", True, False, -1, False),
    ("ee33ae12", "meow-style-persona", "📝第二人称控制", "文风细节", False, False, -1, False),
    ("b9c29eab", "meow-style-anti-formula", "📝防公式化开头", "文风细节", False, False, -1, False),
    ("9fcf4beb", "meow-word-count", "📝字数要求（1000字+）", "文风细节", False, None, -1, False),
    ("c0db6fd9", "meow-heading-extra", "", "", False, None, -1, False),
    ("9ac6be6e", "meow-retell-on", "要转述（扩写玩家行动）", "玩家输入转述", True, False, -1, False),
    ("ed3b6119", "meow-retell-off", "不要转述（直接往后接）", "玩家输入转述", True, False, -1, False),
    ("5e89beb6", "meow-not-protagonist", "⚙️我不是主角", "额外设定", False, False, -1, False),
    ("630b20d3", "meow-no-speaking-for-user", "⚙️严禁抢话/代写行动", "额外设定", False, False, -1, False),
    ("a4dafc41", "meow-limited-knowledge", "", "", False, None, -1, False),
    ("ef48b167", "meow-background-npc", "⚙️背景NPC独立发展", "额外设定", False, False, -1, False),
    ("b568bd80", "meow-multi-pov-smart", "⚙️多视角（智能切换）", "多视角模式", True, False, -1, False),
    ("7733f4e2", "meow-multi-pov-global", "⚙️多视角（全局上帝）", "多视角模式", True, False, -1, False),
    ("eb65ec28", "meow-inner-voice", "⚙️穿插角色内心话", "额外设定", False, False, -1, False),
    ("42303fec", "meow-history-review", "🧪强制历史设定回顾", "额外设定", False, None, -1, False),
    ("456c5c49", "meow-heading-format", "", "", False, None, -1, False),
    ("f65144f0", "meow-game-wrapper", "📏<game>正文包裹", "输出格式模块", False, None, -1, False),
    ("046af93d", "meow-action-options", "📏<w2g>行动选项", "输出格式模块", False, None, -1, False),
    ("3867af9e", "meow-summary-card", "📏<summary>高密度场记卡", "输出格式模块", False, None, -1, False),
    ("48863da8", "meow-cat-comment", "📏<comment>猫猫悄悄话", "输出格式模块", False, None, -1, False),
]

# Section headers and markers keep their original Chinese names.
NAME_OVERRIDES = {
    "meow-user-tag-close": "（不要关）用户标签结束",
    "meow-char-tag-open": "（不要关）角色标签开始",
    "meow-char-tag-close": "（不要关）角色标签结束",
    "meow-history-bridge": "（不要关）上下文构造-衔接",
    "meow-after-history": "继续游戏",
    "meow-heading-character": "----角色控制----",
    "meow-heading-nsfw": "----涩涩内容----",
    "meow-heading-style": "----文风要求----",
    "meow-heading-extra": "----额外设定----",
    "meow-heading-format": "----格式要求----",
    "meow-limited-knowledge": "⚙️防全知",
}

entries = []
used_ids = set()
# worldInf appears twice in the ST preset (before/after marker); our SPEC keeps a placeholder.
for source_id, new_id, label, group, exclusive, enabled_override, depth, marker in SPEC:
    source_id = resolve(source_id)
    if new_id == "worldInfoAfter-MARKER":
        new_id = "worldInfoAfter"
    if new_id in used_ids:
        raise SystemExit(f"duplicate id {new_id}")
    used_ids.add(new_id)
    p = prompts[source_id]
    text = clean(p.get("content", ""))

    if source_id == "enhanceDefinitions":
        text = text.replace(
            "决定了喵：本喵给他们的聊天偷偷加个`soliumbra_reply`工具，然后在content里面先用 `<think_nya>...</think_nya>` 好好想想怎么回复。",
            "决定了喵：本喵会先在心里把回复仔细想清楚，再好好写出来。",
        )
        text = text.replace(
            "或者你想小猫之神按你给出的故事走向继续剧情",
            "或者你想小猫之神按你给出的故事走向继续剧情",
        )
    if new_id == "meow-action-options":
        text = """在剧情结束后给出 3 个符合以下要求的行动选项：
- 紧密衔接前文剧情，选项需自然合理，推动后续剧情。
- 选项应简洁、细节精炼，引导不同走向。
- 风格多样化，贴合当前剧情的创意风格。比如在性场景中可包含：温柔、主动、被动、玩闹、利用环境、轻度支配、情趣玩法、高潮冲刺等。
- 避免重复动作/语言/事件。
- 可加入 {{user}} 的语言。
- 选项前加 emoji（如 😏、😈、🥺、😂、🥵 等）表达 {{user}} 的意图或情绪。
- 最多包含一个负面/强制性选项。
每条选项单独一行，写在 <w2g></w2g> 标签内，不要使用 <options>/<option> 标签。
格式：
<w2g>
😏 选项1
🥺 选项2
😈 选项3
</w2g>"""
    if new_id == "meow-limited-knowledge":
        # Strip the SPreset thinking-step registration line, keep the instruction.
        text = "\n".join(line for line in text.splitlines() if "catgodml" not in line and "registerThinkingStep" not in line).strip()

    name = NAME_OVERRIDES.get(new_id, p.get("name", new_id))
    enabled = order_enabled.get(source_id, p.get("enabled", True))
    if enabled_override is not None:
        enabled = enabled_override

    entry = {
        "id": new_id,
        "name": name,
        "content": text,
    }
    if not enabled:
        entry["enabled"] = False
    if marker:
        entry["marker"] = True
    if label:
        entry["optionName"] = label
    if group:
        entry["group"] = group
    if exclusive:
        entry["exclusive"] = True
    if depth >= 0:
        entry["depth"] = depth
    entries.append(entry)

# 古风写作模式: reuse the app's own classical/Jinjiang wording, without Rong's setvar wrapper.
rong = json.load(open(os.path.join(ROOT, "app", "src", "main", "assets", "presets", "rong-rhea-v8.json"), encoding="utf-8"))
rong_prompts = {p["identifier"]: p for p in rong["prompts"]}
classical = rong_prompts["mio-classical-style-v1"]["content"]
# Remove the {{setvar::...:: ... }} wrapper but keep the body.
classical = re.sub(r"^\{\{setvar::[^:]+::\s*", "", classical)
classical = re.sub(r"\s*\}\}\s*$", "", classical).strip()
jinjiang = {
    "id": "meow-jinjiang-style",
    "name": "🏮古风写作模式（晋江古风·仙侠笔调）",
    "content": classical,
    "enabled": False,
    "optionName": "古风写作模式",
    "group": "主文风选择",
    "exclusive": True,
}
history_index = next(i for i, e in enumerate(entries) if e["id"] == "meow-history-review")
entries.insert(history_index, jinjiang)

CHAT = """【聊天模式 · 社交网络私信】
现在你和 {{user}} 是在社交网络上互相发私信，只能用手机打字，见不到面，也不是在写小说。
本轮不要写旁白、动作描写、场景描写、心理分析或任何叙述性段落，只发聊天消息。
输出规则：
- 每条消息占一行，行首写故事内的时间，格式必须是 [MM-DD HH:MM]，例如 [11-26 20:15]。
- 一次回复发 1 到 5 条，多数情况 1 到 3 条；每条不超过四十五个字，像真人在手机上打字。
- 消息之间直接换行，不编号、不用 Markdown、不加引号，不写“（沉默）”之类的舞台提示。
- 可以连发、补一句、说半句、只回一个表情或“……”；情绪激动时可以多几条，平静时一两条。
- 不要输出 <game>、<options>、<w2g>、<summary>、<comment>、<think_nya> 等任何标签，也不要在消息外解释或总结。
- 以 {{char}} 本人的身份发消息，不要以小猫之神、DM、作者或旁白者的口吻说话，也不要提及游戏、选项或预设。
- 日期按故事内时间连续推算；{{user}} 看不到日期，只会看到时间。
- 参考当前日期 {{date}} 与时间 {{time}}；这是你们认识的第 {{chat_day}} 天，距上次聊天 {{chat_gap}} 天（0 表示今天已经聊过）。
- 角色仍按设定说话，但这是社交网络上的文字消息，不是小说正文。"""
entries.append({
    "id": "meow-chat-format",
    "name": "💬聊天模式（社交网络私信）",
    "content": CHAT,
    "enabled": False,
    "optionName": "聊天模式",
    "group": "聊天模式",
    "depth": 0,
})

# Attribution that the original author asked to keep. Disabled: it must never be sent to the model.
DISCLAIMER = """Meowssiah 2.1.7 原作者：SoliUmbra
唯一发布地址：Discord 类脑OΔYΣΣEIA（不提供邀请链接）
允许私下免费传播，前提是保留此声明。
预设仅作为研究 AI 伦理与安全的实验项目，请勿用于违法用途。
Mio's room 内置适配版：已移除 SPreset 工具协议、远程脚本与外部上传，只保留提示词与本地正则；新增「聊天模式」与「古风写作模式」选项。"""
entries.insert(0, {
    "id": "meow-attribution",
    "name": "（声明·不发送）Meowssiah 原作者与许可",
    "content": DISCLAIMER,
    "enabled": False,
})


def rule(rid, name, find, replace, markdown, prompt, min_depth=None):
    return {
        "id": rid,
        "scriptName": name,
        "disabled": False,
        "runOnEdit": True,
        "findRegex": find,
        "trimStrings": [],
        "replaceString": replace,
        "placement": [2],
        "substituteRegex": 0,
        "minDepth": min_depth,
        "maxDepth": None,
        "markdownOnly": markdown,
        "promptOnly": prompt,
    }


DETAIL_STYLE = 'margin:14px 0;padding:8px 14px;border:1px solid rgba(166,141,189,.32);border-radius:14px;background:rgba(252,249,255,.72)'
SUMMARY_STYLE = 'cursor:pointer;color:#5E4A66;font-weight:600'
BODY_STYLE = 'margin-top:8px;white-space:pre-wrap;line-height:1.7;color:#4A3D52'

regexes = [
    rule("meow-thought-outbound", "小猫之神 · 发送前隐藏思考标签",
         r"/<(?:think_nya|report_nya|think)\b[^>]*>[\s\S]*?<\/(?:think_nya|report_nya|think)>/gi", "",
         markdown=False, prompt=True),
    rule("meow-thought-display", "小猫之神 · 思考标签不显示",
         r"/<(?:think_nya|report_nya|think)\b[^>]*>[\s\S]*?<\/(?:think_nya|report_nya|think)>/gi", "",
         markdown=True, prompt=False),
    rule("meow-background", "小猫之神 · 背景剧情折叠",
         r"/<background>([\s\S]*?)<\/background>/gi",
         '<details style="' + DETAIL_STYLE + '"><summary style="' + SUMMARY_STYLE + '">背景剧情</summary><div style="' + BODY_STYLE + '">$1</div></details>',
         markdown=True, prompt=False),
    rule("meow-inner-voice", "小猫之神 · 内心话折叠",
         r"/<(thought|os)\b[^>]*>([\s\S]*?)<\/(?:thought|os)>/gi",
         '<details style="' + DETAIL_STYLE + '"><summary style="' + SUMMARY_STYLE + '">内心</summary><div style="' + BODY_STYLE + '">$2</div></details>',
         markdown=True, prompt=False),
    rule("meow-summary-display", "小猫之神 · 场记卡折叠",
         r"/(?<!<details>)<summary>([\s\S]*?)<\/summary>/gi",
         '<details style="' + DETAIL_STYLE + '"><summary style="' + SUMMARY_STYLE + '">剧情场记</summary><div style="' + BODY_STYLE + '">$1</div></details>',
         markdown=True, prompt=False),
    rule("meow-comment-display", "小猫之神 · 猫猫留言卡片",
         r"/<comment\b[^>]*>([\s\S]*?)<\/comment>/gi",
         '<blockquote style="margin:14px 0;padding:10px 14px;border-left:3px solid #A68DBD;border-radius:0 12px 12px 0;background:rgba(166,141,189,.10);color:#5E4A66">🐾 $1</blockquote>',
         markdown=True, prompt=False),
    rule("meow-options-display", "小猫之神 · 行动选项列表",
         r"/<options\b[^>]*>([\s\S]*?)<\/options>/gi",
         '<ul style="margin:14px 0;padding-left:22px;line-height:1.8">$1</ul>',
         markdown=True, prompt=False),
    rule("meow-option-display", "小猫之神 · 单个选项",
         r"/<option\b[^>]*>([\s\S]*?)<\/option>/gi", "<li>$1</li>",
         markdown=True, prompt=False),
    rule("meow-w2g-display", "小猫之神 · 行动选项不重复显示",
         r"/<w2g>[\s\S]*?<\/w2g>/gi", "",
         markdown=True, prompt=False),
]

preset = {
    "id": "meowssiah-2-1-7",
    "name": "小猫之神 · Meowssiah 2.1.7",
    "entries": entries,
    "regexScripts": regexes,
    "source": {
        "name": "小猫之神 · Meowssiah 2.1.7",
        "adaptedFrom": "Meowssiah-2.1.7.json",
        "temperature": 1.09,
        "top_p": 0.98,
        "top_k": 64,
        "squash_system_messages": False,
        "use_sysprompt": False,
    },
}

os.makedirs(os.path.dirname(OUT), exist_ok=True)
with open(OUT, "w", encoding="utf-8") as f:
    json.dump(preset, f, ensure_ascii=False, indent=2)

# Report
print("entries", len(entries), "regex", len(regexes), "bytes", os.path.getsize(OUT))
print("ids:", ",".join(e["id"] for e in entries))
print("leftover catgodml:", sum(1 for e in entries if "catgodml" in e["content"]))
print("leftover comments:", sum(1 for e in entries if "{{//" in e["content"]))


