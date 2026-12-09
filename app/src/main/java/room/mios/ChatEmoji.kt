package room.mios

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object ChatEmoji {
    val names = linkedMapOf(
        "😊" to "开心", "😂" to "笑哭", "🤣" to "笑翻", "🥹" to "感动", "😭" to "大哭",
        "🥺" to "委屈", "😅" to "尴尬笑", "😆" to "大笑", "😁" to "咧嘴笑", "😉" to "眨眼",
        "😍" to "心动", "🥰" to "喜爱", "😘" to "飞吻", "😋" to "馋嘴", "😎" to "得意",
        "🤔" to "思考", "🧐" to "仔细瞧", "🤨" to "怀疑", "🙄" to "翻白眼", "😏" to "坏笑",
        "😳" to "脸红", "🫣" to "偷看", "🤭" to "偷笑", "🤫" to "嘘", "🫢" to "捂嘴惊讶",
        "😮" to "惊讶", "😱" to "吓坏了", "😰" to "冒冷汗", "😨" to "害怕", "😵" to "晕头转向",
        "😢" to "流泪", "😔" to "失落", "😞" to "失望", "😩" to "心累", "😤" to "气鼓鼓",
        "😡" to "生气", "🤯" to "震惊", "😴" to "睡着了", "🥱" to "打哈欠", "🤤" to "流口水",
        "🤢" to "反胃", "🤒" to "生病", "🫠" to "融化", "🤡" to "小丑", "💀" to "骷髅",
        "👍" to "点赞", "👎" to "踩", "👏" to "鼓掌", "🙏" to "拜托", "🤝" to "握手",
        "👀" to "围观", "❤️" to "红心", "💔" to "心碎", "🫶" to "比心", "🎉" to "庆祝",
    )
    val instruction = "聊天表情词表。按语境理解消息中的表情，可以直接发送相应符号：" +
        names.entries.joinToString("、") { (symbol, name) -> symbol + name }
}

@Composable
internal fun ChatEmojiPicker(recent: List<String>, select: (String) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(58.dp), Modifier.fillMaxWidth().heightIn(max = 245.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
        fun LazyGridScope.section(title: String, symbols: List<String>) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(title, Modifier.padding(6.dp), color = Muted, fontSize = 12.sp) }
            items(symbols) { symbol ->
                Column(Modifier.heightIn(min = 56.dp).clickable { select(symbol) }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(symbol, fontSize = 23.sp)
                    Text(ChatEmoji.names.getValue(symbol), fontSize = 10.sp, color = Muted)
                }
            }
        }
        if (recent.isNotEmpty()) section("最近使用", recent)
        section("所有表情", ChatEmoji.names.keys.toList())
    }
}
