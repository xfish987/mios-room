const STOP = new Set([
  "我们",
  "你们",
  "什么",
  "哪里",
  "现在",
  "之前",
  "多少",
  "时候",
  "请用",
  "一句",
  "回答",
  "记录",
  "档案",
  "是否",
  "记得",
  "那个",
  "这个",
  "如何",
  "怎么",
  "是谁",
  "的是",
  "一下",
]);
export function memoryTerms(text) {
  const clean = String(text || "")
    .toLowerCase()
    .replace(/不超过\d+字|最多\d+字|请.{0,3}回答/g, "");
  const result = new Set(clean.match(/[a-z0-9_]{2,}/g) || []);
  for (const run of clean.match(/[\p{Script=Han}]+/gu) || []) {
    if (run.length === 1) result.add(run);
    for (let i = 0; i < run.length - 1; i++) {
      const term = run.slice(i, i + 2);
      if (!STOP.has(term)) result.add(term);
    }
  }
  return result;
}
export function expandMemoryQuery(query) {
  let value = query;
  for (const group of [
    ["口令", "暗号", "密语", "密码"],
    ["说好", "碰面", "见面", "约定", "相约"],
    ["过敏", "不能吃", "忌口"],
    ["保管", "持有", "归属", "交给", "归还"],
    ["编号", "号码"],
  ])
    if (group.some((word) => query.includes(word)))
      value += " " + group.join(" ");
  return value;
}
export function rankMemories({ rows, query, vector, limit = 40 }) {
  const terms = memoryTerms(expandMemoryQuery(query)),
    documents = rows.map((row) => ({
      ...row,
      text: `${row.title}\n${row.content}`.toLowerCase(),
    })),
    df = new Map();
  for (const term of terms)
    df.set(
      term,
      documents.reduce((n, row) => n + (row.text.includes(term) ? 1 : 0), 0),
    );
  const lex = [],
    semantic = [];
  for (const row of documents) {
    let score = 0;
    for (const term of terms)
      if (row.text.includes(term))
        score += Math.log(1 + (rows.length + 1) / (1 + df.get(term)));
    score /= 1 + Math.log(1 + row.text.length / 100);
    if (score > 0) lex.push({ id: row.id, score });
    if (vector && row.vector?.length === vector.length) {
      let dot = 0;
      for (let i = 0; i < vector.length; i++) dot += vector[i] * row.vector[i];
      if (dot > 0.28) semantic.push({ id: row.id, score: dot });
    }
  }
  lex.sort((a, b) => b.score - a.score);
  semantic.sort((a, b) => b.score - a.score);
  const scores = new Map();
  for (const list of [lex, semantic])
    for (const [i, item] of list.slice(0, 80).entries()) {
      const value = scores.get(item.id) || {
        id: item.id,
        score: 0,
        lexical: 0,
        similarity: 0,
      };
      value.score += (list === semantic ? 1.2 : 1) / (30 + i + 1);
      if (list === lex) value.lexical = item.score;
      else value.similarity = item.score;
      scores.set(item.id, value);
    }
  for (const row of rows) {
    const match = scores.get(row.id);
    if (match) {
      if (row.manual) match.score += 0.02;
      if (row.kind === "raw") match.score *= 0.85;
      if (row.kind === "chapter") match.score *= 0.7;
    }
    if (row.pinned) {
      const value = match || {
        id: row.id,
        score: 0,
        lexical: 0,
        similarity: 0,
      };
      value.score += 1;
      scores.set(row.id, value);
    }
  }
  return [...scores.values()].sort((a, b) => b.score - a.score).slice(0, limit);
}
