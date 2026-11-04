import { beforeEach, afterEach, it, expect, vi } from "vitest";
import { randomUUID } from "node:crypto";
import request from "supertest";
import { createDatabase, nowIso } from "../src/server/database.js";
import { createApp } from "../src/server/app.js";
import { createSession } from "../src/server/auth.js";
import { createAirpMemory } from "../src/server/airp-memory.js";
import {
  saveMemorySettings,
  getMemorySettings,
} from "../src/server/airp-memory-settings.js";
import { saveAiSettings } from "../src/server/ai-settings.js";
import { parseCredentials } from "../src/server/ai-proxy.js";
let db, memory, userId, characterId, sessionId;
const key = "test-only-vector-key";
const config = {
  embeddingKey: key,
  summaryKey: "test-only-summary-key",
  chunkChars: 800,
  retrievalTimeoutMs: 100,
};
function addMessage(content, role = "user", sid = sessionId) {
  const id = randomUUID();
  db.sqlite
    .prepare(
      "INSERT INTO airp_messages(id,session_id,role,content,status,created_at) VALUES(?,?,?,?,'complete',?)",
    )
    .run(id, sid, role, content, nowIso());
  return id;
}
function providers({ signal, url, body, stale, invalid = false }) {
  if (url.endsWith("/embeddings")) {
    const input = JSON.parse(body).input;
    return Promise.resolve(
      Response.json({
        data: input.map((_, index) => ({
          index,
          embedding: Array.from({ length: 512 }, (_, i) => (i === 0 ? 1 : 0)),
        })),
      }),
    );
  }
  const text = JSON.parse(body).messages.at(-1).content,
    source = text.match(/\[([^\]]+)\]/)[1];
  stale?.();
  return Promise.resolve(
    Response.json({
      choices: [
        {
          finish_reason: "stop",
          message: {
            content: JSON.stringify({
              title: "钟楼之约",
              summary: "玩家拿到蓝铜钥匙，约定明晚去钟楼。",
              events: [
                {
                  title: "交付钥匙",
                  content: "猫把蓝铜钥匙交给玩家。",
                  sourceIds: [source],
                },
              ],
              facts: [
                {
                  subject: "玩家",
                  predicate: "持有",
                  value: "蓝铜钥匙",
                  type: "state",
                  sourceId: source,
                  evidence: invalid ? "不存在的原文" : "蓝铜钥匙",
                },
              ],
            }),
          },
        },
      ],
    }),
  );
}
beforeEach(() => {
  db = createDatabase(":memory:");
  userId = randomUUID();
  characterId = randomUUID();
  sessionId = randomUUID();
  db.sqlite
    .prepare(
      "INSERT INTO users(id,username,display_name,password_hash,role,created_at) VALUES(?,?,?,'x','PL',?)",
    )
    .run(userId, userId, "测试", nowIso());
  db.sqlite
    .prepare("INSERT INTO airp_characters VALUES(?,?,?,NULL,?)")
    .run(
      characterId,
      userId,
      JSON.stringify({ name: "猫", description: "测试角色" }),
      nowIso(),
    );
  db.sqlite
    .prepare(
      "INSERT INTO airp_sessions(id,character_id,name,updated_at,memory_enabled) VALUES(?,?,'测试会话',?,1)",
    )
    .run(sessionId, characterId, nowIso());
  saveMemorySettings(db, userId, config, {});
});
afterEach(() => {
  vi.unstubAllGlobals();
  db.close();
});
function service(fetchImpl = (url, options) => providers({ url, ...options })) {
  memory = createAirpMemory({ db, fetchImpl });
  return memory;
}
it("encrypts credentials and never returns them through public settings", () => {
  const saved = getMemorySettings(db, userId);
  expect(saved.hasEmbeddingKey).toBe(true);
  expect(saved.embeddingKey).toBeUndefined();
  expect(
    JSON.stringify(
      db.sqlite.prepare("SELECT * FROM airp_memory_settings").get(),
    ),
  ).not.toContain(key);
  expect(getMemorySettings(db, userId, {}, true).embeddingKey).toBe(key);
});
it("archives losslessly, summarizes with evidence and persists normalized vectors", async () => {
  const original = "猫把蓝铜钥匙交给玩家，约定明晚去钟楼。";
  addMessage(original);
  const m = service();
  m.archive(sessionId, { force: true });
  const initial = m.overview(sessionId);
  expect(initial.archivedMessages).toBe(1);
  expect(initial.counts.raw).toBe(1);
  expect(initial.summarizedMessages).toBe(0);
  await m.pump();
  const result = m.overview(sessionId);
  expect(result.counts.fact).toBe(1);
  expect(result.counts.event).toBe(1);
  expect(result.summarizedMessages).toBe(1);
  expect(result.vectors).toBeGreaterThan(0);
  expect(m.rows(sessionId)[0].content).toBe(original);
  m.archive(sessionId, { force: true });
  expect(m.overview(sessionId).segments).toHaveLength(1);
});
it("rejects hallucinated evidence without discarding the raw archive", async () => {
  addMessage("猫把蓝铜钥匙交给玩家。");
  const m = service((url, options) =>
    providers({ url, ...options, invalid: true }),
  );
  m.archive(sessionId, { force: true });
  await m.pump();
  expect(m.overview(sessionId).counts.fact || 0).toBe(0);
  expect(m.overview(sessionId).counts.raw).toBe(1);
});
it("does not publish a summary whose source changed while the provider was running", async () => {
  const id = addMessage("蓝铜钥匙在玩家手上。");
  const m = service((url, options) =>
    providers({
      url,
      ...options,
      stale: () => {
        m.invalidate(sessionId, id);
        db.sqlite
          .prepare("UPDATE airp_messages SET content=? WHERE id=?")
          .run("钥匙已归还。", id);
      },
    }),
  );
  m.archive(sessionId, { force: true });
  await m.pump();
  expect(m.overview(sessionId).counts.summary || 0).toBe(0);
  expect(m.overview(sessionId).segments[0].status).toBe("stale");
});
it("invalidates summaries and vectors on edits and supports reverting to the original source", async () => {
  const id = addMessage("蓝铜钥匙在玩家手上。");
  const m = service();
  m.archive(sessionId, { force: true });
  await m.pump();
  m.invalidate(sessionId, id);
  db.sqlite
    .prepare("UPDATE airp_messages SET content=? WHERE id=?")
    .run("钥匙已归还。", id);
  expect(m.overview(sessionId).memories).toHaveLength(0);
  expect(m.overview(sessionId).vectors).toBe(0);
  db.sqlite
    .prepare("UPDATE airp_messages SET content=? WHERE id=?")
    .run("蓝铜钥匙在玩家手上。", id);
  m.archive(sessionId, { force: true });
  expect(m.overview(sessionId).counts.raw).toBe(1);
});
it("keeps raw coverage and retries after a provider failure", async () => {
  addMessage("蓝铜钥匙在玩家手上。");
  let fail = true;
  const m = service((url, options) => {
    if (fail) return Promise.resolve(new Response("", { status: 503 }));
    return providers({ url, ...options });
  });
  m.archive(sessionId, { force: true });
  await m.pump();
  expect(m.overview(sessionId).segments[0].status).toBe("error");
  expect(m.overview(sessionId).archivedMessages).toBe(1);
  fail = false;
  m.retry(sessionId);
  await m.pump();
  expect(m.overview(sessionId).segments[0].status).toBe("complete");
});
it("bounds vector wait time and falls back to session-scoped lexical retrieval", async () => {
  addMessage("蓝铜钥匙在玩家手上。");
  let hanging = false;
  const m = service((url, options) => {
    if (hanging && url.endsWith("/embeddings"))
      return new Promise((resolve, reject) =>
        options.signal.addEventListener(
          "abort",
          () => reject(Error("timeout")),
          { once: true },
        ),
      );
    return providers({ url, ...options });
  });
  m.archive(sessionId, { force: true });
  await m.pump();
  hanging = true;
  const start = performance.now();
  const result = await m.retrieve(sessionId, "蓝铜钥匙在哪里？");
  expect(performance.now() - start).toBeLessThan(600);
  expect(result.mode).toBe("keyword-timeout");
  expect(result.text).toContain("蓝铜钥匙");
  expect(
    result.recall.every((r) => r.sourceIds.includes(m.rows(sessionId)[0].id)),
  ).toBe(true);
});
it("preserves pin, disable and manual corrections through background processing", async () => {
  addMessage("蓝铜钥匙在玩家手上。");
  const m = service();
  m.archive(sessionId, { force: true });
  await m.pump();
  const fact = m.overview(sessionId).memories.find((r) => r.kind === "fact");
  m.updateMemory(sessionId, fact.id, {
    content: "用户修正：钥匙暂存在猫那里",
    pinned: true,
    disabled: true,
  });
  await m.pump();
  expect(
    m.overview(sessionId).memories.find((r) => r.id === fact.id),
  ).toMatchObject({
    manual: true,
    pinned: true,
    disabled: true,
    content: "用户修正：钥匙暂存在猫那里",
  });
  expect(
    (await m.retrieve(sessionId, "钥匙")).recall.some((r) => r.id === fact.id),
  ).toBe(false);
});
it("never retrieves another session and cascades session deletion", async () => {
  addMessage("蓝铜钥匙在玩家手上。");
  const other = randomUUID();
  db.sqlite
    .prepare(
      "INSERT INTO airp_sessions(id,character_id,name,updated_at,memory_enabled) VALUES(?,?,'另一个',?,1)",
    )
    .run(other, characterId, nowIso());
  addMessage("绝密红宝石位置在海底", "user", other);
  const m = service();
  m.archive(sessionId, { force: true });
  m.archive(other, { force: true });
  await m.pump();
  const result = await m.retrieve(sessionId, "绝密红宝石");
  expect(result.text).not.toContain("海底");
  db.sqlite.prepare("DELETE FROM airp_sessions WHERE id=?").run(sessionId);
  expect(
    db.sqlite
      .prepare("SELECT count(*) n FROM airp_memories WHERE session_id=?")
      .get(sessionId).n,
  ).toBe(0);
  expect(db.sqlite.pragma("foreign_key_check")).toHaveLength(0);
});
it("memory API rejects cross-account access and hides both secrets", async () => {
  const app = createApp({
    db,
    env: {
      NODE_ENV: "test",
      GM_USERNAME: "root",
      GM_PASSWORD: "test-password",
    },
  });
  const id = randomUUID();
  db.sqlite
    .prepare(
      "INSERT INTO users(id,username,display_name,password_hash,role,created_at) VALUES(?,?,?,'x','PL',?)",
    )
    .run(id, id, "其他玩家", nowIso());
  const cookie = `trpg_session=${createSession(db, id).id}`;
  for (const path of [
    `/api/airp/sessions/${sessionId}/memory`,
    `/api/airp/sessions/${sessionId}`,
  ])
    expect((await request(app).get(path).set("Cookie", cookie)).status).toBe(
      404,
    );
  const own = `trpg_session=${createSession(db, userId).id}`;
  const settings = await request(app)
    .get("/api/airp/memory/settings")
    .set("Cookie", own);
  expect(JSON.stringify(settings.body)).not.toContain(key);
});
it("returns 202 immediately while summary work is unresolved and records timings", async () => {
  const app = createApp({
    db,
    env: {
      NODE_ENV: "test",
      GM_USERNAME: "root",
      GM_PASSWORD: "test-password",
    },
  });
  saveAiSettings(
    db,
    userId,
    {
      provider: "deepseek",
      baseUrl: "https://api.deepseek.com",
      model: "deepseek-flash",
      maxOutputTokens: 512,
      contextTokens: 4096,
      apiKey: "test-chat-key",
    },
    {},
    parseCredentials,
  );
  addMessage("蓝铜钥匙在玩家手上。");
  app.locals.airpMemory.archive(sessionId, { force: true });
  let release;
  const blocked = new Promise((resolve) => {
    release = resolve;
  });
  vi.stubGlobal("fetch", async (url, options) => {
    if (!JSON.parse(options.body).stream) {
      await blocked;
      return providers({ url, ...options });
    }
    const body =
      "data: " +
      JSON.stringify({
        choices: [
          { delta: { content: "我记得，蓝铜钥匙。" }, finish_reason: null },
        ],
      }) +
      "\n\ndata: " +
      JSON.stringify({ choices: [{ delta: {}, finish_reason: "stop" }] }) +
      "\n\ndata: [DONE]\n\n";
    return new Response(body);
  });
  const job = app.locals.airpMemory.pump();
  const auth = `trpg_session=${createSession(db, userId).id}`;
  const start = performance.now();
  const accepted = await request(app)
    .post(`/api/airp/sessions/${sessionId}/messages`)
    .set("Cookie", auth)
    .send({ content: "你还记得钥匙吗？", clientKey: randomUUID() });
  expect(accepted.status).toBe(202);
  expect(performance.now() - start).toBeLessThan(500);
  for (let i = 0; i < 30; i++) {
    if (
      app.locals.airpMemory.overview(sessionId).runs[0]?.status === "complete"
    )
      break;
    await new Promise((r) => setTimeout(r, 20));
  }
  const run = app.locals.airpMemory.overview(sessionId).runs[0];
  expect(run.status).toBe("complete");
  expect(run.details.summaryAwaited).toBe(false);
  expect(run.first_token_ms).toBeGreaterThanOrEqual(0);
  release();
  await job;
});
it("does not create tiny summaries for every single reply", () => {
  const m = service();
  for (let i = 0; i < 10; i++) addMessage(`普通对话${i}`);
  m.archive(sessionId);
  expect(m.overview(sessionId).segments).toHaveLength(0);
  m.archive(sessionId, { force: true });
  expect(m.overview(sessionId).archivedMessages).toBe(10);
});
it("keeps chapters linked and rebuilds them after a manual summary correction", async () => {
  for (let i = 0; i < 5; i++)
    addMessage("蓝铜钥匙" + `第${i}段。` + "日常记录。".repeat(110));
  const m = service();
  m.archive(sessionId, { force: true });
  for (let i = 0; i < 8; i++) await m.pump();
  const first = m.overview(sessionId);
  expect(first.counts.chapter).toBeGreaterThan(0);
  const summary = first.memories.find((x) => x.kind === "summary");
  m.updateMemory(sessionId, summary.id, {
    content: "用户修正：钥匙已经归还，约定取消。",
  });
  const updated = m.overview(sessionId);
  expect(
    updated.memories
      .filter((x) => x.kind === "chapter")
      .some((x) => x.content.includes("约定取消")),
  ).toBe(true);
  const source = summary.sources[0].id;
  m.invalidate(sessionId, source);
  expect(
    m
      .overview(sessionId)
      .memories.some(
        (x) => x.kind === "chapter" && x.sources.some((s) => s.id === source),
      ),
  ).toBe(false);
});
it("never compares vectors from different model dimensions", async () => {
  addMessage("蓝铜钥匙归还给阿澜。");
  const m = service();
  m.archive(sessionId, { force: true });
  await m.pump();
  expect(m.overview(sessionId).vectors).toBeGreaterThan(0);
  saveMemorySettings(db, userId, { dimensions: 256 }, {});
  expect(m.overview(sessionId).vectors).toBe(0);
  const result = await m.retrieve(sessionId, "蓝铜钥匙");
  expect(result.mode).toBe("keyword");
  expect(result.text).toContain("蓝铜钥匙");
});
it("resumes interrupted summary jobs after a service restart", async () => {
  addMessage("蓝铜钥匙归还给阿澜。");
  const first = service();
  first.archive(sessionId, { force: true });
  db.sqlite.prepare("UPDATE airp_memory_segments SET status='running'").run();
  first.close();
  const next = service();
  expect(next.overview(sessionId).segments[0].status).toBe("pending");
  await next.pump();
  expect(next.overview(sessionId).segments[0].status).toBe("complete");
});
it("returns a small unchanged response for idle memory polling and changes version after edits", async () => {
  const app = createApp({
    db,
    env: {
      NODE_ENV: "test",
      GM_USERNAME: "root",
      GM_PASSWORD: "test-password",
    },
  });
  addMessage("蓝铜钥匙归还给阿澜。");
  app.locals.airpMemory.archive(sessionId, { force: true });
  const auth = `trpg_session=${createSession(db, userId).id}`,
    base = `/api/airp/sessions/${sessionId}/memory`;
  const first = await request(app).get(base).set("Cookie", auth);
  expect(first.body.version).toBeTruthy();
  const same = await request(app)
    .get(base)
    .query({ since: first.body.version })
    .set("Cookie", auth);
  expect(same.body).toEqual({ unchanged: true });
  const raw = first.body.memories[0];
  app.locals.airpMemory.updateMemory(sessionId, raw.id, { pinned: true });
  const changed = await request(app)
    .get(base)
    .query({ since: first.body.version })
    .set("Cookie", auth);
  expect(changed.body.version).not.toBe(first.body.version);
  expect(changed.body.memories[0].pinned).toBe(true);
});
it("shares saved account memory configuration across AIRP sessions without returning secrets", async () => {
  const app = createApp({
    db,
    env: {
      NODE_ENV: "test",
      GM_USERNAME: "root",
      GM_PASSWORD: "test-password",
    },
  });
  const sid = randomUUID();
  db.sqlite
    .prepare(
      "INSERT INTO airp_sessions(id,character_id,name,updated_at,memory_enabled) VALUES(?,?,'第二会话',?,1)",
    )
    .run(sid, characterId, nowIso());
  const auth = `trpg_session=${createSession(db, userId).id}`;
  const saved = await request(app)
    .put("/api/airp/memory/settings")
    .set("Cookie", auth)
    .send({
      embeddingProvider: "custom",
      embeddingUrl: "https://api.openai.com/v1/embeddings",
      embeddingModel: "test-embedding-model",
      dimensions: 3072,
      sendDimensions: false,
      embeddingKey: "custom-test-key",
    });
  expect(saved.status).toBe(200);
  expect(saved.body).toMatchObject({
    embeddingProvider: "custom",
    dimensions: 3072,
    sendDimensions: false,
    hasEmbeddingKey: true,
  });
  expect(saved.body.embeddingKey).toBeUndefined();
  for (const id of [sessionId, sid])
    expect(app.locals.airpMemory.settings(id)).toMatchObject({
      embeddingModel: "test-embedding-model",
      dimensions: 3072,
      embeddingKey: "custom-test-key",
    });
});
it("defaults new users to Zhipu with an empty user-supplied key", () => {
  const freshId = randomUUID();
  const settings = getMemorySettings(db, freshId);
  expect(settings).toMatchObject({
    embeddingProvider: "zhipu",
    embeddingModel: "embedding-3",
    dimensions: 512,
    configured: false,
    hasEmbeddingKey: false,
  });
  expect(settings.embeddingKey).toBeUndefined();
});
it("requires a fresh key when changing embedding providers", () => {
  expect(() =>
    saveMemorySettings(
      db,
      userId,
      {
        embeddingProvider: "custom",
        embeddingUrl: "https://api.openai.com/v1/embeddings",
        embeddingModel: "other",
      },
      {},
    ),
  ).toThrow("重新填写密钥");
  expect(() =>
    saveMemorySettings(
      db,
      userId,
      { embeddingUrl: "https://open.bigmodel.cn:444/api/paas/v4/embeddings" },
      {},
    ),
  ).toThrow("HTTPS");
});
it("supports fixed-dimension custom providers without sending the dimensions parameter", async () => {
  const { requestEmbeddings } =
    await import("../src/server/airp-memory-settings.js");
  const fetchImpl = vi.fn(async () =>
    Response.json({
      data: [
        {
          index: 0,
          embedding: Array.from({ length: 3072 }, (_, i) => (i === 0 ? 1 : 0)),
        },
      ],
    }),
  );
  const vectors = await requestEmbeddings(
    {
      embeddingUrl: "https://api.openai.com/v1/embeddings",
      embeddingKey: "test-key",
      embeddingModel: "custom",
      dimensions: 3072,
      sendDimensions: false,
    },
    ["记忆内容"],
    { fetchImpl },
  );
  expect(vectors[0]).toHaveLength(3072);
  expect(JSON.parse(fetchImpl.mock.calls[0][1].body)).not.toHaveProperty(
    "dimensions",
  );
});
