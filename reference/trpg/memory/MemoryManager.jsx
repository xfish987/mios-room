import MemoryModelSettings from "../MemoryModelSettings.jsx";
import React, { useEffect, useState, useRef } from "react";
import {
  BookOpen,
  Layers,
  Search,
  Pin,
  ChevronRight,
  ArrowLeft,
  Settings2,
  RefreshCw,
  Check,
  Clock3,
  EyeOff,
  FileText,
  Pencil,
  X,
} from "lucide-react";
import { Field, Sheet } from "./AirpUi.jsx";
import "./memory.css";
const tabs = [
  ["overview", "概览"],
  ["chapter", "章节"],
  ["event", "事件"],
  ["fact", "事实与说法"],
  ["raw", "归档原文"],
  ["recall", "本次召回"],
];
const kinds = {
  chapter: "章节",
  summary: "片段总结",
  event: "事件",
  fact: "事实与说法",
  raw: "归档原文",
};
const ms = (value) => (value == null ? "—" : `${(value / 1000).toFixed(2)} 秒`);
export default function MemoryManager({ api, session, onClose }) {
  const [data, setData] = useState(null),
    [tab, setTab] = useState("overview"),
    [query, setQuery] = useState(""),
    [error, setError] = useState(""),
    [loadError, setLoadError] = useState(""),
    [busy, setBusy] = useState(false),
    [configuration, setConfiguration] = useState(false),
    [sources, setSources] = useState(null),
    [edit, setEdit] = useState(null),
    [search, setSearch] = useState(null),
    [limit, setLimit] = useState(30),
    [notice, setNotice] = useState(""),
    [expanded, setExpanded] = useState({});
  const versionRef = useRef("");
  const base = `/api/airp/sessions/${session.id}/memory`;
  async function load() {
    const response = await api(base);
    versionRef.current = response.version;
    setData(response);
    return response;
  }
  useEffect(() => {
    let live = true;
    const refresh = () =>
      api(`${base}?since=${encodeURIComponent(versionRef.current)}`)
        .then((value) => {
          if (live) {
            if (!value.unchanged) {
              versionRef.current = value.version;
              setData(value);
            }
            setLoadError("");
          }
        })
        .catch(() => {
          if (live) setLoadError("暂时无法连接，正在重试。");
        });
    refresh();
    const timer = setInterval(refresh, 3000);
    return () => {
      live = false;
      clearInterval(timer);
    };
  }, [session.id]);
  async function act(fn) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await fn();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  const close = () => {
    if (edit) {
      setEdit(null);
      return;
    }
    if (sources) {
      setSources(null);
      return;
    }
    if (configuration) {
      setConfiguration(false);
      return;
    }
    onClose();
  };
  async function openSources(item) {
    await act(async () =>
      setSources({ item, ...(await api(`${base}/${item.id}/sources`)) }),
    );
  }
  const memories = data?.memories || [],
    filtered = memories.filter(
      (m) =>
        (tab === "overview" ? m.kind === "summary" : m.kind === tab) &&
        (!query || `${m.title} ${m.content}`.includes(query)),
    ),
    runs = data?.runs || [],
    latest = runs[0];
  const processing =
      data?.segments.filter((s) => ["pending", "running"].includes(s.status))
        .length || 0,
    failed = data?.segments.filter((s) => s.status === "error").length || 0;
  const progress = data?.totalMessages
    ? Math.round((data.summarizedMessages / data.totalMessages) * 100)
    : 0;
  function record(item) {
    const seqs = item.sources.map((s) => s.seq).sort((a, b) => a - b),
      sourceLabel =
        seqs.length > 1
          ? `${seqs[0]}—${seqs.at(-1)} · ${seqs.length} 条来源`
          : String(seqs[0] || "");
    return (
      <article
        key={item.id}
        className={`memory-record${item.disabled ? " is-disabled" : ""}${expanded[item.id] ? " is-expanded" : ""}`}
      >
        <div className="memory-record-meta">
          <span>
            {kinds[item.kind]} · 对话 {sourceLabel}
          </span>
          <div>
            {item.pinned ? <Pin size={14} /> : null}
            {item.manual ? <span>已修订</span> : null}
            {item.disabled ? <span>已停用</span> : null}
          </div>
        </div>
        <h3>{item.title}</h3>
        <p>{item.content}</p>
        {item.kind === "fact" ? (
          <div className="memory-evidence">
            <span>
              {{
                statement: "人物说法",
                event: "已发生",
                promise: "约定",
                state: "当时状态",
              }[item.metadata.type] || "记录"}
            </span>
            {item.metadata.evidence ? <q>{item.metadata.evidence}</q> : null}
          </div>
        ) : null}
        {item.content.length > 400 ? (
          <button
            className="memory-expand"
            aria-expanded={!!expanded[item.id]}
            onClick={() =>
              setExpanded((value) => ({ ...value, [item.id]: !value[item.id] }))
            }
          >
            {expanded[item.id] ? "收起全文" : "展开全文"}
          </button>
        ) : null}
        <div className="memory-record-actions">
          <button onClick={() => openSources(item)}>
            <FileText size={15} />
            查看来源
          </button>
          <button
            aria-label={`${item.pinned ? "取消置顶" : "置顶"}${item.title}`}
            disabled={busy}
            onClick={() =>
              act(async () => {
                await api(`${base}/${item.id}`, {
                  method: "PATCH",
                  body: { pinned: !item.pinned },
                });
                await load();
              })
            }
          >
            <Pin size={15} />
            {item.pinned ? "取消置顶" : "置顶"}
          </button>
          <button
            aria-label={`编辑${item.title}`}
            onClick={() => setEdit({ ...item })}
          >
            <Pencil size={15} />
          </button>
          <button
            aria-label={`${item.disabled ? "启用" : "停用"}${item.title}`}
            disabled={busy}
            onClick={() =>
              act(async () => {
                await api(`${base}/${item.id}`, {
                  method: "PATCH",
                  body: { disabled: !item.disabled },
                });
                await load();
              })
            }
          >
            <EyeOff size={15} />
            {item.disabled ? "启用" : "停用"}
          </button>
        </div>
      </article>
    );
  }
  return (
    <Sheet title="故事记忆" onClose={close}>
      <div className="memory-workspace">
        <div className="memory-masthead">
          <div>
            <span className="memory-eyebrow">SUPER MEMORY / 独立会话</span>
            <h2>{session.name || "你们的故事"}</h2>
            <p>每一段经历，都有迹可循。</p>
          </div>
          {data?.configured ? <button
            className="memory-settings-button"
            aria-label="记忆模型设置"
            onClick={() => setConfiguration(true)}
          >
            <Settings2 size={20} />
          </button> : null}
        </div>
        {error || loadError ? (
          <p className="airp-error" role="alert">
            {error || loadError}
          </p>
        ) : null}
        {notice ? (
          <p className="memory-notice" role="status">
            {notice}
          </p>
        ) : null}
        {!data ? (
          <div className="memory-empty" role="status">
            正在翻阅记忆…
          </div>
        ) : configuration ? (
          <section className="memory-configuration">
            <button
              className="memory-back"
              onClick={() => setConfiguration(false)}
            >
              <ArrowLeft size={16} />
              返回记忆
            </button>
            <h3>记忆模型设置</h3>
            <MemoryModelSettings
              api={api}
              onSaved={() => {
                setConfiguration(false);
                setNotice("模型设置已保存，已应用到当前账户的 AIRP 记忆。");
                load();
              }}
            />
          </section>
        ) : edit ? (
          <section className="memory-edit">
            <button className="memory-back" onClick={() => setEdit(null)}>
              <ArrowLeft size={16} />
              返回记忆
            </button>
            <h3>修订记忆</h3>
            <p className="memory-muted">
              修改会保留原始对话，并重新生成这条记忆的向量。
            </p>
            <Field
              label="标题"
              value={edit.title}
              onChange={(title) => setEdit({ ...edit, title })}
            />
            <Field
              large
              rows={10}
              label="记忆内容"
              value={edit.content}
              onChange={(content) => setEdit({ ...edit, content })}
            />
            <button
              className="primary-button"
              disabled={busy || !edit.title.trim() || !edit.content.trim()}
              onClick={() =>
                act(async () => {
                  await api(`${base}/${edit.id}`, {
                    method: "PATCH",
                    body: { title: edit.title, content: edit.content },
                  });
                  setEdit(null);
                  await load();
                })
              }
            >
              保存修订
            </button>
          </section>
        ) : sources ? (
          <section className="memory-source-view">
            <button className="memory-back" onClick={() => setSources(null)}>
              <ArrowLeft size={16} />
              返回记忆
            </button>
            <span className="memory-eyebrow">记忆的来处</span>
            <h3>{sources.item.title}</h3>
            {sources.messages.map((m) => (
              <article key={m.id} className="memory-source">
                <small>
                  {m.role === "user" ? m.speaker_name || "玩家" : "角色"} ·{" "}
                  {new Date(m.created_at).toLocaleString()}
                </small>
                <p>{m.content}</p>
              </article>
            ))}
          </section>
        ) : (
          <>
            <div className="memory-status-strip">
              <label className="memory-toggle">
                <input
                  type="checkbox"
                  checked={data.enabled}
                  disabled={busy}
                  onChange={(e) => {
                    const enabled = e.target.checked;
                    if (enabled && !data.configured) {
                      setConfiguration(true);
                      return;
                    }
                    act(async () => {
                      setData(
                        await api(base, { method: "PATCH", body: { enabled } }),
                      );
                    });
                  }}
                />
                <span>
                  <strong>超级记忆{data.enabled ? "已开启" : "未开启"}</strong>
                  <small>
                    {failed
                      ? `${failed} 段整理失败，原文已保留`
                      : processing
                        ? `${processing} 段正在后台整理`
                        : "原始对话始终保留"}
                  </small>
                </span>
              </label>
              {failed ? (
                <button
                  disabled={busy}
                  onClick={() =>
                    act(async () => {
                      await api(`${base}/retry`, { method: "POST" });
                      await load();
                    })
                  }
                >
                  <RefreshCw size={15} />
                  重试
                </button>
              ) : null}
            </div>
            {!data.configured ? <section className="memory-onboarding"><h3>为故事开启长期记忆</h3><p>聊天记录已保存。配置记忆模型后，可自动整理经历，并在后续对话中回想相关内容。</p><button className="primary-button" onClick={() => setConfiguration(true)}>配置记忆模型</button></section> : null}
            <div className="memory-coverage">
              <div>
                <span>
                  已总结 <strong>{data.summarizedMessages}</strong> /{" "}
                  {data.totalMessages} 条消息
                </span>

              </div>
              {data.enabled ? <progress max="100" value={progress} aria-label="对话总结进度" /> : null}
              <p>
                归档原文 {data.archivedMessages} 条 · 当前会话共 {data.totalMessages} 条消息，最近对话仍在聊天中
              </p>
            </div>
            <nav className="memory-tabs" aria-label="记忆层级">
              {tabs.map(([key, label]) => (
                <button
                  key={key}
                  aria-current={tab === key ? "page" : undefined}
                  onClick={() => {
                    setTab(key);
                    setQuery("");
                    setSearch(null);
                    setLimit(30);
                  }}
                >
                  {label}
                  {["chapter", "event", "fact"].includes(key) ? (
                    <span>{data.counts[key] || 0}</span>
                  ) : null}
                </button>
              ))}
            </nav>
            {tab === "overview" ? (
              <>
                <div className="memory-section-heading">
                  <div>
                    <span className="memory-eyebrow">一段段，连成故事</span>
                    <h3>至今的经历</h3>
                  </div>
                  <button
                    disabled={busy || !data.enabled}
                    onClick={() =>
                      act(async () => {
                        await api(`${base}/retry`, { method: "POST" });
                        await load();
                        setNotice("已将未整理的完整对话加入后台队列。");
                      })
                    }
                  >
                    <RefreshCw size={16} />
                    整理最新
                  </button>
                </div>
                <h4 className="memory-subheading">按时间翻阅片段</h4>
              </>
            ) : tab === "recall" ? (
              <>
                <div className="memory-section-heading">
                  <div>
                    <span className="memory-eyebrow">THIS TURN</span>
                    <h3>这次想起了什么</h3>
                  </div>
                </div>
                <p className="memory-muted">
                  查看实际用于回复的历史资料，或输入一句话测试召回。
                </p>
                <form
                  className="memory-search"
                  onSubmit={(e) => {
                    e.preventDefault();
                    if (query.trim())
                      act(async () =>
                        setSearch(
                          await api(`${base}/search`, {
                            method: "POST",
                            body: { query },
                          }),
                        ),
                      );
                  }}
                >
                  <Search size={18} />
                  <input
                    aria-label="测试记忆召回"
                    placeholder="例如：那把钥匙交给了谁？"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                  />
                  <button disabled={busy || !query.trim()}>检索</button>
                </form>
                <details className="memory-diagnostics"><summary>召回详情</summary><div className="memory-recall-metrics">
                  <span>{(search || latest)?.mode || "尚未检索"}</span>
                  <span>检索 {search?.ms ?? latest?.retrieval_ms ?? 0} ms</span>
                  <span>首字 {ms(latest?.first_token_ms)}</span>
                  <span>完整回复 {ms(latest?.total_ms)}</span>
                </div></details>
                {(search?.recall || latest?.recall || []).map((item) => (
                  <article className="memory-recall" key={item.id}>
                    <span className="memory-eyebrow">{kinds[item.kind]}</span>
                    <h3>{item.title}</h3>
                    <p>{item.content}</p>
                    <button onClick={() => openSources(item)}>
                      <FileText size={15} />
                      查看来源
                    </button>
                  </article>
                ))}
                {!(search?.recall || latest?.recall || []).length ? (
                  <div className="memory-empty">
                    <Search size={26} />
                    <h3>暂时没有召回记录</h3>
                    <p>开始聊天后，这里会显示回复用到的记忆。</p>
                  </div>
                ) : null}
              </>
            ) : (
              <>
                <div className="memory-section-heading">
                  <div>
                    <span className="memory-eyebrow">
                      {tab === "raw" ? "原始记录" : "会话记忆"}
                    </span>
                    <h3>{kinds[tab]}</h3>
                  </div>
                  <span className="memory-muted">{filtered.length} 条</span>
                </div>
                <label className="memory-search">
                  <Search size={18} />
                  <input
                    aria-label="搜索当前记忆"
                    placeholder="搜索人物、地点或经历"
                    value={query}
                    onChange={(e) => {
                      setQuery(e.target.value);
                      setLimit(30);
                    }}
                  />
                </label>
              </>
            )}
            {tab !== "recall" ? (
              <div className="memory-record-list">
                {filtered.slice(0, limit).map(record)}
                {filtered.length > limit ? (
                  <button
                    className="memory-load-more"
                    onClick={() => setLimit(limit + 30)}
                  >
                    再翻阅 30 条
                  </button>
                ) : null}
                {!filtered.length ? (
                  <div className="memory-empty">
                    <BookOpen size={28} />
                    <h3>{query ? "没有找到相关记忆" : "故事正在积累"}</h3>
                    <p>
                      {tab === "raw"
                        ? `这里仅显示已整理并归档的原文。当前会话的 ${data.totalMessages} 条消息仍可返回聊天查看。`
                        : tab === "chapter"
                        ? "每五段总结会连成一章，保留各段的来源。"
                        : data.enabled
                          ? "继续聊天，完整对话会在后台整理到这里。"
                          : "开启超级记忆后，会为这段会话独立整理记忆。"}
                    </p>

                  </div>
                ) : null}
              </div>
            ) : null}
            <details className="memory-diagnostics"><summary>运行详情</summary><p>{data.vectors} 条向量索引 · 记忆检索 {latest ? `${latest.retrieval_ms} ms` : "—"} · 最近回复首字 {ms(latest?.first_token_ms)}</p></details>
            {failed ? (
              <details className="memory-failures">
                <summary>{failed} 段需要重试</summary>
                {data.segments
                  .filter((s) => s.status === "error")
                  .map((s) => (
                    <p key={s.id}>
                      对话 {s.ordinal} 起：{s.error}
                    </p>
                  ))}
              </details>
            ) : null}
          </>
        )}
      </div>
    </Sheet>
  );
}
