export const ZHIPU_EMBEDDING_URL =
  "https://open.bigmodel.cn/api/paas/v4/embeddings";
export const MEMORY_DEFAULTS = {
  embeddingProvider: "zhipu",
  embeddingUrl: ZHIPU_EMBEDDING_URL,
  embeddingModel: "embedding-3",
  dimensions: 512,
  sendDimensions: true,
  summaryUrl: "https://api.deepseek.com",
  summaryModel: "deepseek-flash",
  chunkChars: 2200,
  retrievalTimeoutMs: 650,
  memoryTokens: 4000,
};
export function memorySettingsBody(config) {
  return Object.fromEntries(
    [...Object.keys(MEMORY_DEFAULTS), "embeddingKey", "summaryKey"].map(
      (key) => [key, config[key]],
    ),
  );
}
