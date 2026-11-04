import { parentPort } from "node:worker_threads";
import { rankMemories } from "../shared/airp-memory-ranking.js";
parentPort.on("message", ({ id, ...data }) => {
  try {
    parentPort.postMessage({ id, result: rankMemories(data) });
  } catch {
    parentPort.postMessage({ id, error: "记忆排序失败" });
  }
});
