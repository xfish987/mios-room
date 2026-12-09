package room.mios

internal data class SlashExample(val syntax: String, val purpose: String, val example: String)

internal val slashExamples = listOf(
    SlashExample("/dymod", "打开角色卡工坊；卡片可自定义同名动作。", "/dymod"),
    SlashExample("/setinput 文本", "把文字放进聊天草稿。", "/setinput 晚安"),
    SlashExample("/send 文本", "发送消息并请求回复。", "/send 晚安"),
    SlashExample("/sendas name=名字 正文", "以指定名字追加助手消息。", "/sendas name=店主 欢迎光临"),
    SlashExample("/sys 正文", "追加一条系统消息。", "/sys 门已关闭"),
    SlashExample("/comment 正文", "以注释名义追加一条消息。", "/comment 第一幕结束"),
    SlashExample("/trigger", "请求重新生成。", "/trigger"),
    SlashExample("/gen [文本]", "带文字时发送并生成；省略时重新生成。", "/gen 接下来呢"),
    SlashExample("/continue", "重新生成回复。", "/continue"),
    SlashExample("/message [序号]", "读取一条消息的正文，接 /echo 可查看。", "/message latest | /echo"),
    SlashExample("/messages [范围]", "读取消息列表，默认全部。", "/messages 0-1 | /echo"),
    SlashExample("/delete [范围]", "删除指定消息，默认最后一条。", "/delete latest"),
    SlashExample("/hide [范围]", "隐藏指定消息，默认最后一条。", "/hide latest"),
    SlashExample("/unhide [范围]", "恢复显示指定消息。", "/unhide latest"),
    SlashExample("/setvar key=变量名 值", "设置变量，需要开启 MVU。", "/setvar key=score 3"),
    SlashExample("/getvar 变量名", "读取变量值。", "/getvar score | /echo"),
    SlashExample("/addvar key=变量名 数字", "给变量加上指定数字，需要 MVU。", "/addvar key=score 2"),
    SlashExample("/incvar 变量名", "变量加一，需要 MVU。", "/incvar score"),
    SlashExample("/decvar 变量名", "变量减一，需要 MVU。", "/decvar score"),
    SlashExample("/echo [文本]", "弹出文字提示；省略文字时显示上一条命令的结果。", "/echo 你好"),
    SlashExample("/pass [文本]", "把文字传给下一条命令。", "/pass 你好 | /echo"),
    SlashExample("/delay 毫秒", "等待 0 到 10000 毫秒再继续。", "/delay 500 | /echo 到了"),
    SlashExample("/random [最小值 最大值]", "随机取整数，包含两端。", "/random 1 6 | /echo"),
    SlashExample("/pick 项目一::项目二", "从候选项中随机选择一个。", "/pick 晴天::雨天 | /echo"),
    SlashExample("/if 条件", "开始条件判断，必须用 /endif 收尾。", "/if 2 > 1 | /echo 成立 | /endif"),
    SlashExample("/else", "条件不成立时执行这一段。", "/if 1 > 2 | /echo 成立 | /else | /echo 不成立 | /endif"),
    SlashExample("/endif", "结束最近一层条件判断。", "/if 1 == 1 | /echo 相等 | /endif"),
)
