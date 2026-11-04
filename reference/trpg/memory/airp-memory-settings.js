import { z } from "zod";
import { getAiSettings, sealAiSecret, openAiSecret } from "./ai-settings.js";
import { parseCredentials } from "./ai-proxy.js";
import {
  MEMORY_DEFAULTS,
  ZHIPU_EMBEDDING_URL,
} from "../shared/airp-memory-config.js";
export { MEMORY_DEFAULTS };
const schema = z
  .object({
    embeddingProvider: z.enum(["zhipu", "custom"]),
    sendDimensions: z.boolean(),
    embeddingUrl: z.string().url().max(300),
    embeddingModel: z.string().min(1).max(100),
    dimensions: z.number().int().min(32).max(8192),
    summaryUrl: z.string().url().max(300),
    summaryModel: z.string().min(1).max(100),
    chunkChars: z.number().int().min(800).max(4000),
    retrievalTimeoutMs: z.number().int().min(100).max(1500),
    memoryTokens: z.number().int().min(512).max(8000),
    embeddingKey: z.string().trim().max(300).optional(),
    summaryKey: z.string().trim().max(300).optional(),
  })
  .strict()
  .superRefine((config, ctx) => {
    if (
      config.embeddingProvider === "zhipu" &&
      (config.dimensions < 256 || config.dimensions > 2048)
    )
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ["dimensions"],
        message: "智谱向量维度需在 256 到 2048 之间",
      });
  });
export function getMemorySettings(db, userId, env = {}, secret = false) {
  const row = db.sqlite
    .prepare("SELECT * FROM airp_memory_settings WHERE user_id=?")
    .get(userId);
  const stored = row ? JSON.parse(row.config_json) : {};
  const config = {
    ...MEMORY_DEFAULTS,
    ...stored,
    embeddingProvider:
      stored.embeddingProvider ||
      (stored.embeddingUrl && stored.embeddingUrl !== ZHIPU_EMBEDDING_URL
        ? "custom"
        : "zhipu"),
  };
  let keys = {};
  if (row)
    keys = JSON.parse(
      openAiSecret(db, env, `memory:${userId}`, row.encrypted_key),
    );
  return {
    ...config,
    configured: !!keys.embeddingKey,
    hasEmbeddingKey: !!keys.embeddingKey,
    hasSummaryKey: !!keys.summaryKey,
    ...(secret ? keys : {}),
  };
}
export function saveMemorySettings(db, userId, body, env = {}) {
  const previous = getMemorySettings(db, userId, env, true);
  const parsed = schema.parse({
    ...Object.fromEntries(
      Object.keys(MEMORY_DEFAULTS).map((k) => [k, previous[k]]),
    ),
    ...body,
    embeddingProvider:
      body.embeddingProvider ||
      (body.embeddingUrl
        ? body.embeddingUrl === ZHIPU_EMBEDDING_URL
          ? "zhipu"
          : "custom"
        : previous.embeddingProvider),
  });
  const { embeddingKey, summaryKey, ...config } = parsed;
  const embedUrl = new URL(config.embeddingUrl);
  const allowed = new Set([
    "open.bigmodel.cn",
    "api.openai.com",
    "api.siliconflow.cn",
    "api.siliconflow.com",
    "dashscope.aliyuncs.com",
    "dashscope-intl.aliyuncs.com",
    "api.mistral.ai",
    ...(env.AI_PROXY_ALLOWED_HOSTS || "").split(",").map((x) => x.trim()),
  ]);
  if (
    embedUrl.protocol !== "https:" ||
    !allowed.has(embedUrl.hostname) ||
    (embedUrl.port && embedUrl.port !== "443") ||
    embedUrl.username ||
    embedUrl.password ||
    embedUrl.search ||
    embedUrl.hash
  )
    throw Object.assign(Error("向量接口需使用受支持的 HTTPS 服务地址"), {
      status: 400,
    });
  const keys = {
    embeddingKey: embeddingKey || previous.embeddingKey || "",
    summaryKey: summaryKey || previous.summaryKey || "",
  };
  if (!keys.embeddingKey)
    throw Object.assign(Error("请填写向量模型 API Key"), { status: 400 });
  if (config.embeddingUrl !== previous.embeddingUrl && !embeddingKey)
    throw Object.assign(Error("更换向量服务时请重新填写密钥"), { status: 400 });
  if (config.summaryUrl !== previous.summaryUrl && !summaryKey)
    throw Object.assign(Error("更换总结服务时请重新填写密钥"), { status: 400 });
  parseCredentials(
    {
      baseUrl: config.summaryUrl,
      apiKey:
        keys.summaryKey ||
        getAiSettings(db, userId, env, true).apiKey ||
        "not-configured",
    },
    env,
  );
  const encrypted = sealAiSecret(
    db,
    env,
    `memory:${userId}`,
    JSON.stringify(keys),
  );
  db.sqlite
    .prepare(
      "INSERT INTO airp_memory_settings VALUES(?,?,?,?) ON CONFLICT(user_id) DO UPDATE SET config_json=excluded.config_json,encrypted_key=excluded.encrypted_key,updated_at=excluded.updated_at",
    )
    .run(userId, JSON.stringify(config), encrypted, new Date().toISOString());
  return getMemorySettings(db, userId, env);
}
export const memoryModelKey = (config) =>
  `${config.embeddingUrl}|${config.embeddingModel}|${config.dimensions}|v1`;
export async function requestEmbeddings(
  config,
  input,
  { signal, fetchImpl = fetch } = {},
) {
  const response = await fetchImpl(config.embeddingUrl, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${config.embeddingKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      model: config.embeddingModel,
      input,
      ...(config.sendDimensions !== false
        ? { dimensions: config.dimensions }
        : {}),
    }),
    signal: signal || AbortSignal.timeout(20000),
    redirect: "error",
  });
  if (!response.ok) throw Error(`向量服务暂不可用（${response.status}）`);
  const result = await response.json();
  const values = [...(result.data || [])].sort((a, b) => a.index - b.index);
  if (values.length !== input.length) throw Error("向量服务返回的条目数不一致");
  return values.map((value, i) => {
    if (
      value.index !== i ||
      !Array.isArray(value.embedding) ||
      value.embedding.length !== config.dimensions ||
      value.embedding.some((v) => !Number.isFinite(v))
    )
      throw Error("向量维度或内容不正确");
    const v = Float32Array.from(value.embedding),
      norm = Math.sqrt(v.reduce((n, x) => n + x * x, 0));
    if (!norm) throw Error("向量内容为空");
    return Float32Array.from(v, (x) => x / norm);
  });
}
