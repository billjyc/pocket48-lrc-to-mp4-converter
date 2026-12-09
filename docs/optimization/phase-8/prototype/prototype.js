(() => {
"use strict";
const path = {
  link: '<path d="M9 15l6-6m-7 4-2 2a4 4 0 0 0 6 6l4-4m-8-2 4-4m0-4 2-2a4 4 0 0 1 6 6l-4 4"/>',
  file: '<path d="M6 3h8l4 4v14H6zm8 0v5h4M9 13h6m-6 4h6"/>',
  home: '<path d="M3 10.5 12 3l9 7.5V21h-6v-7H9v7H3Z"/>',
  works: '<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m10 9 5 3-5 3Z"/>',
  settings: '<path d="M3 6h18M3 12h18M3 18h18M8 4v4m8 2v4m-6 2v4"/>',
  history: '<path d="M4 11a8 8 0 1 1 2 7M4 7v5h5m3-4v5l3 2"/>',
  next: '<path d="m9 5 7 7-7 7"/>',
  back: '<path d="m15 5-7 7 7 7"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-8h.01"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  play: '<path d="m8 5 11 7-11 7Z" fill="currentColor" stroke="none"/>',
  picture: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="m4 17 6-6 5 4 2-2 4 4m-5-9h.01"/>',
  check: '<path d="m5 12 4 4L19 6"/>',
  time: '<circle cx="12" cy="12" r="8"/><path d="M12 7v5l3 2"/>',
  more: '<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>',
  warn: '<circle cx="12" cy="12" r="9"/><path d="M12 7v6m0 3h.01"/>',
  theme: '<path d="M20 15a8 8 0 0 1-11-11A8 8 0 1 0 20 15Z"/>',
  storage: '<path d="M5 4h14l2 12v4H3v-4zm-2 12h18m-4 2h.01"/>',
  share: '<path d="M12 16V3m-4 4 4-4 4 4m-12 6v8h16v-8"/>',
  close: '<path d="m6 6 12 12M18 6 6 18"/>'
};
const icon = name => `<svg class="glyph" aria-hidden="true" viewBox="0 0 24 24">${path[name]}</svg>`;
const esc = value => String(value).replace(/[&<>"']/g, char => ({
  "&":"&amp;", "<":"&lt;", ">":"&gt;", '"':"&quot;", "'":"&#39;"
})[char]);
const button = (label, action, type = "", glyph = "", extra = "") =>
  `<button class="btn ${type}" data-act="${action}" ${extra}>${glyph ? icon(glyph) : ""}${label}</button>`;
const iconButton = (label, action, glyph) =>
  `<button class="icon" data-act="${action}" aria-label="${label}">${icon(glyph)}</button>`;
const row = (label, detail, action, glyph = "") =>
  `<button class="row" data-act="${action}">${glyph ? icon(glyph) : ""}<span class="item"><span>${label}</span>${detail ? `<small class="meta">${detail}</small>` : ""}</span>${icon("next")}</button>`;
const group = (label, content) => `<section class="settings-group"><h3>${label}</h3>${content}</section>`;
const sectionTitle = (name, action = "") => `<div class="section-title"><h3>${name}</h3>${action}</div>`;
const plain = (label, action) => `<button class="plain" data-act="${action}">${label}</button>`;
const title = value => `<h2 class="page-title">${value}</h2>`;
const note = (text, error = false) => `<p class="notice helper${error ? " error" : ""}">${text}</p>`;
const specs = entries => `<dl class="specs">${entries.map(([name, value]) => `<div><dt>${name}</dt><dd class="number">${value}</dd></div>`).join("")}</dl>`;
const foot = content => `<footer class="toolbar"><div class="actions">${content}</div></footer>`;
const cover = (kind, label, action = "") => {
  const body = kind === "missing" ? icon("picture") : `<img src="media/${kind}-frame.webp" alt="">${action ? `<span class="playglyph">${icon("play")}</span>` : ""}`;
  const css = "cover" + (kind === "missing" ? " blank" : "");
  return action ? `<button class="${css}" data-act="${action}" aria-label="${label}">${body}</button>` : `<div class="${css}" role="img" aria-label="${label}">${body}</div>`;
};

const entries = [
  { key: "picture", date: "12月9日 17:53", size: "1280×720", weight: "712 KB", name: "直播留言精选" },
  { key: "green", date: "12月9日 18:25", size: "1280×480", weight: "544 KB", name: "直播留言 · 绿幕" },
  { key: "missing", date: "12月8日", size: "", weight: "", name: "上次直播留言" }
];
const boards = {
  home: ["创作首页", [["home-draft","有草稿 · 393 dp"],["home-empty","首次创作 · 360 dp"],["home-run","后台生成 · 393 dp"]]],
  works: ["作品管理", [["works","已导出与缺失文件"],["works-empty","空作品 · 360 dp"],["works-run","生成中"],["works-fail","最近任务失败"]]],
  settings: ["设置与配置", [["settings","设置首页"],["style","默认弹幕样式 · 360 dp"],["picture","默认画面 · 360 dp"],["output","默认导出设置"]]],
  support: ["模板与支持", [["templates","统一模板库"],["storage","存储管理 · 360 dp"],["guide","按背景查看使用教程"],["about","关于幕刻"]]],
  result: ["导出与任务", [["result","导出完成"],["task","后台任务详情 · 360 dp"],["task-fail","失败与恢复"],["confirm","导出参数确认"]]],
  variants: ["浅色与小屏", [["home-light","浅色 · 360 dp"],["works-light","浅色 · 393 dp"],["settings-light","浅色 · 360 dp"],["style-large","字体 1.3× · 360 dp"]]],
  flows: ["关键操作", [["import-form","粘贴链接"],["import-error","失败重试"],["import-running","加载与取消"],["save-default","设为默认的确认"]]],
  guard: ["确认与缺失状态", [["theme","立即保存主题"],["apply-review","模板覆盖范围"],["cancel-review","取消运行任务"],["missing-review","相册文件不可用"]]]
};
const names = Object.fromEntries(Object.values(boards).flatMap(board => board[1]));
const query = new URLSearchParams(location.search);
const boardKey = query.get("board");
const state = {
  route: query.get("view") || "home-draft", light: query.get("theme") === "light", width: query.get("width") || "393",
  font: query.get("font") || "1", draft: true, job: "idle", workFilter: "all", search: "", selected: "picture",
  aliases: {}, removed: new Set(), sheet: "", link: "", formMode: "", templateFrom: "home-draft",
  playing: false, settingsDraft: { palette: "暖金", font: "26", background: "绿幕", size: "1280×480" },
  settingsSaved: { palette: "暖金", font: "26", background: "绿幕", size: "1280×480" }, appearance: "深色",
  guideMode: "自定义图片", toast: "", terminal: "failed"
};
const savedScroll = new Map();

function top(brand, heading, back, action) {
  return `<header class="top">${back ? iconButton("返回", back, "back") : ""}${brand
    ? '<div class="brand"><img src="media/muke.svg" alt=""><span><b>幕刻</b><small>Danmu Studio</small></span></div>'
    : `<h2>${heading}</h2>`}${action || ""}</header>`;
}
function nav(active) {
  return `<nav class="nav" aria-label="主导航">${["home","works","settings"].map((key, i) =>
    `<button data-act="nav:${key}" ${key === active ? 'aria-current="page"' : ""}><span class="nav-glyph">${icon(key)}</span>${["创作","作品","设置"][i]}</button>`).join("")}</nav>`;
}
const status = '<div class="status" aria-hidden="true"><span>9:41</span><svg viewBox="0 0 43 13"><path d="M0 11 10 1v10ZM14 4q5-6 10 0l-5 7ZM30 2h10v9H30zM41 5h2v3h-2z" fill="currentColor"/></svg></div>';
function frame({ header, body, footer = "", overlay = "", light = false, width = 393, font = 1 }) {
  return `<section class="phone${light ? " light" : ""}" style="--screen-height:${width == 360 ? 780 : 852}px;--app-font:${16 * font}px">${status}${header}<div class="scroll">${body}</div>${footer || "<div></div>"}<div class="gesture" aria-hidden="true"></div>${overlay}</section>`;
}
function taskCard(failed = false) {
  return `<div class="task${failed ? " fail" : ""}"><button data-act="go:${failed ? "task-fail" : "task"}">${icon(failed ? "warn" : "time")}<span class="info"><strong>${failed ? "上次生成失败" : "正在生成 · 直播留言精选"}</strong><span class="meta">${failed ? "可用空间不足 · 查看原因" : "写入 MP4 · 已用时 00:41"}</span></span><span class="right number">${failed ? "" : "42%"}</span>${icon("next")}</button>${failed ? "" : '<progress value="42" max="100" aria-label="示例生成进度 42%"></progress>'}</div>`;
}
function home(mode) {
  const isEmpty = mode === "home-empty";
  const working = mode === "home-run";
  const body = title("开始新创作") + `<div class="actions after-title">${button("粘贴链接","show:import","primary","link",working ? "disabled" : "")}${button("本地文件","show:local","","file",working ? "disabled" : "")}</div>`
    + (working ? '<section class="section">' + taskCard() + '<p class="meta">生成结束后可导入新素材。</p></section>' : "")
    + (!isEmpty ? `<section class="section">${sectionTitle("继续创作")}
        <article class="project"><div class="project-head">${cover("picture","当前项目的代表性留言画面")}
        <div><strong>直播留言精选</strong><p class="meta">5 条留言 · <span class="number">00:06.20</span></p><p class="meta number">1280×720 · 图片背景</p></div></div>
        <div class="actions">${button("继续编辑","show:editor","outline")}${button(working ? "生成中" : "生成视频","go:confirm","primary","",working ? "disabled" : "")}</div></article></section>`
      : '<p class="helper after-title">从直播留言文件开始，导入后即可调整弹幕样式并生成视频。</p>')
    + `<section class="section">${sectionTitle("我的模板",plain("查看全部","go:templates"))}<div class="templates">${isEmpty
      ? `<button class="compact" data-act="show:new-template">${icon("plus")}新建模板</button>`
      : '<button class="compact" data-act="show:apply-template"><img class="sample" src="media/template.webp" alt="">直播版式</button>' + `<button class="compact" data-act="show:new-template">${icon("plus")}新建模板</button>`}</div></section>`
    + (!isEmpty ? `<section class="section">${sectionTitle("最近导入")}${(working ? '<p class="helper">直播留言.lrc · 本地文件</p>' : row("直播留言.lrc","本地文件","show:recent","history"))}</section>` : "");
  return { header: top(true, "", "", iconButton("帮助","go:guide","info")), body, footer: nav("home") };
}
function works(mode, board) {
  const running = mode === "works-run";
  const filtering = running ? "active" : board ? "all" : state.workFilter;
  const tabs = [["all","全部"],["active","生成中"],["done","已完成"]].map(([key,label]) =>
    `<button class="tab" data-act="filter:${key}" aria-pressed="${key === filtering}">${key === filtering ? icon("check") : ""}${label}</button>`).join("");
  let list;
  if (running || filtering === "active") {
    list = running || state.job === "working" ? taskCard()
      : '<div class="empty"><h3>当前没有生成任务</h3><p class="helper">生成视频后可在这里查看进度。</p></div>';
  } else if (mode === "works-empty") {
    list = `<div class="empty">${icon("works")}<h3>还没有作品</h3><p class="helper">生成并保存的视频会出现在这里。</p>${button("开始创作","nav:home","primary")}</div>`;
  } else {
    const visible = entries.filter(item => board || (!state.removed.has(item.key) && (state.aliases[item.key] || item.name).includes(state.search)));
    list = (mode === "works-fail" && filtering === "all" ? taskCard(true) : "")
      + `<div class="list">${visible.map(item => {
          const missing = item.key === "missing";
          const name = esc(board ? item.name : state.aliases[item.key] || item.name);
          return `<article class="work">${cover(item.key,missing ? "封面不可用" : "播放 " + name,missing ? "" : "play:" + item.key)}
            <div class="info"><span class="work-title">${name}</span><p class="meta number">${item.date}${missing ? " · 文件不可用" : " · 00:06.20"}</p>${missing ? "" : `<p class="meta number">${item.size} · ${item.weight}</p>`}</div>
            ${iconButton(name + " 的更多操作","menu:" + item.key,"more")}</article>`;
        }).join("") || "<p class='helper'>没有匹配的作品。</p>"}</div>`;
  }
  return { header: top(false,"作品"), body: `<label class="field search"><span>搜索作品</span><input id="search" type="search" placeholder="输入作品名称" value="${esc(board ? "" : state.search)}"></label><div class="tabs" aria-label="作品筛选">${tabs}</div><section id="work-list" aria-label="作品列表">${list}</section>`, footer: nav("works") };
}
function settings(appearance = state.appearance) {
  const body = group("外观",row("主题模式",appearance,"go:theme","theme"))
    + group("创作偏好",row("默认弹幕样式",esc(state.settingsSaved.font + " px · " + state.settingsSaved.palette),"go:style","settings")
      + row("默认画面",esc(state.settingsSaved.background + " · " + state.settingsSaved.size),"go:picture","picture") + row("模板管理","管理背景与弹幕区域","go:templates","works"))
    + group("输出与存储",row("默认导出设置","H.264 · 30 FPS","go:output","works")
      + row("存储管理","Movies/直播弹幕","go:storage","storage"))
    + group("支持与关于",row("使用教程","按背景查看剪映操作","go:guide","info") + row("关于幕刻","版本 1.0","go:about","info"));
  return { header: top(false,"设置"), body, footer: nav("settings") };
}
const guides = {
  "绿幕":"将弹幕视频作为画中画加入剪映，选择绿色做色度抠图，再调整位置并对齐直播时间轴。",
  "蓝幕":"将弹幕视频作为画中画加入剪映，选择蓝色做色度抠图，再对齐时间轴。",
  "纯色":"将视频作为素材导入剪映，按需要调整布局、裁剪并对齐时间轴。",
  "自定义图片":"导入背景弹幕视频，再叠加直播画面、对齐时间轴。需要语音字幕时，可在剪映使用智能字幕。"
};
function guideBody(mode) {
  return `<div class="tabs" aria-label="背景模式">${Object.keys(guides).map(name =>
    `<button class="tab" data-act="guide:${name}" aria-pressed="${mode === name}">${mode === name ? icon("check") : ""}${name}</button>`).join("")}</div>
    <p class="helper">${guides[mode]}</p>`;
}
function detail(route, board) {
  const e = route === "missing-review" ? entries[2] : board ? entries[0] : (entries.find(item => item.key === state.selected) || entries[0]);
  const selected = e.key === "green" ? "绿幕" : "自定义图片";
  const back = route === "play" ? "nav:works" : "nav:home";
  if (e.key === "missing") return { header: top(false,"作品详情","nav:works"),
    body: `<div class="empty">${icon("warn")}<h3>视频已不可用</h3><p class="helper">相册文件可能已被移除。</p>${button("移除记录","show:remove","outline")}</div>` };
  const media = state.playing && !board
    ? `<video class="media" controls autoplay playsinline src="media/${e.key}-sample.mp4" aria-label="播放已导出的视频"></video>`
    : cover(e.key,"播放真实 MP4","start-play").replace('class="cover"','class="cover media"');
  return { header: top(false,route === "result" ? "导出完成" : "作品详情",back,iconButton("更多操作","menu:" + e.key,"more")),
    body: (route === "result" ? `<div class="success">${icon("check")}<div>${title("已保存到相册")}<p class="helper">Movies/直播弹幕</p></div></div>` : "")
      + media + `<h3 class="subhead">${esc(state.aliases[e.key] || e.name)}</h3>`
      + specs([["时长","00:06.20"],["分辨率",e.size],["帧率","30 FPS"],["大小",e.weight]])
      + `<section class="section">${sectionTitle("在剪映中使用")}<p class="helper">${guides[selected]}</p></section>`,
    footer: foot(button("继续创作","nav:home","outline")+button("分享视频","show:share","primary","share")) };
}
function task(failed, board) {
  const cancelled = !board && state.terminal === "cancelled";
  const stateName = failed ? cancelled ? "已取消" : "生成失败" : "正在渲染并写入 MP4";
  return { header: top(false,"生成任务","nav:works"),
    body: `${title(stateName)}<p class="helper after-title">直播留言精选</p>`
      + (failed ? note(cancelled ? "任务已取消。你可以在当前草稿重新提交。" : "设备可用空间不足。清理空间后，用保留的项目重新提交。", !cancelled)
        : '<div class="task-stat number">42<small>%</small></div><progress value="42" max="100" aria-label="示例生成进度 42%"></progress><p class="helper stage-line">已用时 00:41</p>')
      + specs([["输出规格","1280×720"],["视频时长","00:06.20"],["背景","直播版式"],["帧率","30 FPS"]])
      + (!failed ? '<p class="helper after-title">可返回创作或切到其他应用。通知可用于查看进度。</p>' : ""),
    footer: foot(button(failed ? "返回作品" : "返回创作",failed ? "nav:works" : "nav:home","outline")
      + button(failed ? "核对并重新提交" : "取消生成",failed ? "go:confirm" : "show:cancel",failed ? "primary" : "danger")) };
}
function secondary(route, board) {
  const config = board ? { palette:"薄荷",font:"30",background:"绿幕",size:"1280×480" } : state.settingsDraft;
  const head = (label, back = "nav:settings", action = "") => top(false,label,back,action);
  const settingsContext = '<p class="helper settings-context">应用于下次新建项目。当前草稿与正在生成的作品使用各自的配置。</p>';
  const isStyle = route === "style" || route === "style-large";
  const finish = foot(button("取消","discard:settings","outline") + button("保存默认值","save:settings","primary","", (board ? !isStyle : !isDirty()) ? "disabled" : ""));
  if (isStyle || route === "picture") {
    const options = (values, field) => `<div class="swatches">${values.map(([label,color]) =>
      `<button class="tab" data-act="set:${field}:${label}" aria-pressed="${config[field] === label}">${config[field] === label ? icon("check") : ""}${color ? `<i style="background:${color}" aria-hidden="true"></i>` : ""}${label}</button>`).join("")}</div>`;
    const forms = isStyle
      ? `<section class="setting-block"><h3>配色预设</h3>${options([["暖金","#ffd477"],["薄荷","#a8e6cf"],["樱花","#ffb8cf"]],"palette")}</section>
        <section class="setting-block"><h3>字号</h3><label class="field">字号（px）<input id="font-size" type="number" min="18" max="40" value="${esc(config.font)}"></label></section>`
      : `<section class="setting-block"><h3>默认背景</h3>${options([["绿幕","#00ff00"],["蓝幕","#0000ff"],["纯色","#324354"]],"background")}</section>
        <section class="setting-block"><h3>输出尺寸</h3><label class="field">分辨率<select id="picture-size" class="setting-select">${["1280×480","1920×720","1280×720"].map(v => `<option${config.size === v ? " selected" : ""}>${v}</option>`).join("")}</select></label></section>`;
    return { header: head(isStyle ? "默认弹幕样式" : "默认画面","back:settings"), body: settingsContext + forms
        + '<p class="helper">调整后「保存默认值」可用。</p>', footer: finish };
  }
  if (route === "theme") return { header: head("主题模式"), body: group("切换后即时保存",["跟随系统","浅色","深色"].map(v => row(v,v === state.appearance ? "当前主题" : "", "appearance:" + v,"theme")).join("")) };
  if (route === "output") return { header: head("默认导出设置"), body: '<p class="helper settings-context">这些参数由当前编码配置决定。分辨率可在默认画面设置中调整。</p>' + specs([["格式","MP4 · H.264"],["输出帧率","30 FPS"],["音轨","无音频"],["默认分辨率",config.size]]) };
  if (route === "storage") return { header: head("存储管理"), body: group("输出文件", '<p class="notice helper">相册 · Movies/直播弹幕</p>')
    + group("可清理缓存",'<p class="helper">仅清除可重新生成的封面缓存。作品、草稿、模板和正在生成的资源都保留。</p>'+plain("清理封面缓存","show:cache")) };
  if (route === "guide") return { header: head("使用教程","source-back"), body: '<h3 class="subhead">将成片用于剪映</h3><div class="after-title">' + guideBody(state.guideMode) + '</div>' };
  if (route === "about") return { header: head("关于幕刻"), body: '<div class="brand"><img src="media/muke.svg" alt=""><span><b>幕刻</b><small>Danmu Studio · 版本 1.0</small></span></div><p class="helper after-title">让每一条留言，成为画面的一部分。</p><p class="helper after-title">幕刻是一款专注于直播留言整理与弹幕视频创作的移动端工具，支持 LRC 导入、弹幕样式编辑、自定义背景模板、可视化区域调整及 MP4 导出。</p>' };
  return { header: head("我的模板","source-back",iconButton("新建模板","show:new-template","plus")),
    body: '<article class="project"><div class="project-head"><img class="full" src="media/template.webp" alt="直播版式背景"><div><strong>直播版式</strong><p class="meta">16:9 · 图片背景</p></div></div>'
      + `<div class="actions">${button("编辑模板","show:template-editor","outline")}${button("应用到项目","show:apply-template","primary")}</div></article>` };
}
function confirm() {
  return { header: top(false,"核对导出配置","nav:home"),
    body: title("直播留言精选") + '<p class="helper after-title">本次导出会使用下列配置。之后编辑项目或模板时，运行中的任务仍使用这份快照。</p>' + specs([["背景","直播版式"],["分辨率","1280×720"],["总时长","00:06.20"],["输出","H.264 · 30 FPS"]]),
    footer: foot(button("返回","nav:home","outline") + button("开始生成","start-export","primary")) };
}

function isDirty() {
  return JSON.stringify(state.settingsDraft) !== JSON.stringify(state.settingsSaved);
}
function sheets(which, board) {
  const reset = button("取消","close","outline");
  let heading, body = "", actions = "";
  switch (which) {
    case "import":
    case "import-error":
    case "import-running": {
      heading = "从链接导入";
      const mode = which === "import" ? state.formMode : which === "import-running" ? "loading" : "failed";
      body = `<p class="helper">粘贴 LRC 文件直链。也可从本地文件开始。</p>
        <label class="field">LRC 链接<input id="link" type="url" placeholder="https://" value="${esc(board ? "https://example.com/live.lrc" : state.link)}" ${mode === "loading" ? "readonly" : ""}></label>`;
      if (mode === "loading") body += '<p class="notice helper">正在读取和解析留言…</p>';
      if (mode === "failed") body += note("读取失败。请检查链接或改选本地 LRC。",true);
      actions = button("取消",mode === "loading" ? "import-cancel" : "close","outline")
        + button(mode === "failed" ? "重试" : "读取链接","read-link","primary","", mode === "loading" ? "disabled" : "");
      break;
    }
    case "local":
      heading = "选择本地 LRC";
      body = '<p class="helper">此处模拟 Android 文件选择器。</p>';
      actions = reset + button("选择示例 LRC","import-selected","primary");
      break;
    case "recent":
      heading = "打开最近导入";
      body = '<p class="helper">将重新读取「直播留言.lrc」。读取失败时可继续使用当前草稿。</p>';
      actions = reset + button("读取素材","import-selected","primary");
      break;
    case "replace":
      heading = "替换当前项目？";
      body = '<p class="helper">只有在新素材成功读入后才替换当前草稿。取消可继续原项目。</p>';
      actions = reset + button("继续导入","import-commit","primary");
      break;
    case "editor":
      heading = "继续编辑";
      body = '<p class="helper">在 Android 应用中进入现有视频编辑工作台，保留项目与播放位置。</p>';
      actions = button("返回创作","close","outline") + button("设为默认","show:save-default","primary");
      break;
    case "new-template":
    case "template-editor":
      heading = which === "new-template" ? "新建模板" : "编辑模板";
      body = '<p class="helper">在 Android 应用中使用系统相册选择图片，再进入现有矩形选区编辑器。</p>';
      actions = button("返回","close","outline") + button("查看模板库","go:templates","primary");
      break;
    case "apply-template":
      heading = "应用「直播版式」";
      body = '<p class="helper">复制图片背景、选区和文字样式到当前项目。保留当前同步偏移与自定义总时长。</p>';
      actions = reset + button("应用模板","apply-template","primary");
      break;
    case "save-default":
      heading = "将项目样式设为默认";
      body = '<p class="helper">保存字号、配色、行距、可见条数和滚动速度。默认画面可单独设置。新默认值仅用于之后新建的项目。</p><p class="notice meta">当前项目与正在生成的任务仍使用各自的配置。</p>';
      actions = reset + button("保存为默认","save-from-project","primary");
      break;
    case "cancel":
      heading = "取消正在生成的视频？";
      body = '<p class="helper">未完成的输出会清理，草稿可继续编辑。</p>';
      actions = button("继续生成","close","outline") + button("取消生成","cancel-job","danger");
      break;
    case "discard":
      heading = "放弃本次修改？";
      body = '<p class="helper">已保存的默认配置会保留。</p>';
      actions = button("继续编辑","close","outline") + button("放弃修改","discard:confirm","danger");
      break;
    case "work-menu": {
      const missing = state.selected === "missing";
      heading = "作品操作";
      body = (missing ? "" : row("分享视频","","show:share","share")+row("重命名显示名","相册原文件名保持原样","show:rename","file")+row("用其他播放器打开","","show:external","play"))
        + row("移除记录","保留相册文件","show:remove","file")
        + (missing ? "" : row("删除视频","从相册删除真实文件","show:delete","warn"));
      actions = button("关闭","close","outline");
      break;
    }
    case "rename":
      heading = "重命名显示名";
      body = `<label class="field">作品名称<input id="rename" maxlength="80" value="${esc(state.aliases[state.selected] || entries.find(v=>v.key===state.selected).name)}"></label>`;
      actions = reset + button("保存名称","rename","primary");
      break;
    case "remove":
    case "delete":
      heading = which === "delete" ? "从相册删除视频？" : "从作品移除记录？";
      body = `<p class="helper">${which === "delete" ? "相册中的视频将被删除，操作无法撤销。Android 可能要求再次确认。" : "真实视频文件会保留在相册。"}</p>`;
      actions = reset + button(which === "delete" ? "删除视频" : "移除记录","remove",which === "delete" ? "danger" : "primary");
      break;
    case "share":
    case "external":
      heading = which === "share" ? "系统分享" : "选择播放器";
      body = '<p class="helper">Android 应用将通过系统选择器打开支持 MP4 的应用。此原型只演示交接。</p>';
      actions = button("返回","close","outline");
      break;
    case "cache":
      heading = "清理封面缓存？";
      body = '<p class="helper">清理后，封面会在下次查看时重新从视频取帧。</p>';
      actions = reset + button("清理封面","clear:cache","primary");
      break;
    default: return "";
  }
  return `<div class="shade"><section class="sheet" role="dialog" aria-modal="true" aria-label="${heading}"><h3>${heading}</h3>${body}${actions ? '<div class="actions">'+actions+'</div>' : ""}</section></div>`;
}
function screen(view, board = false) {
  let route = view;
  let overlay = "";
  if (route === "save-default" || route.startsWith("import-")) {
    overlay = sheets(route === "import-form" ? "import" : route, board);
    route = "home-draft";
  }
  if (route === "apply-review") { overlay = sheets("apply-template",board); route = "home-draft"; }
  if (route === "cancel-review") { overlay = sheets("cancel",board); route = "task"; }
  if (route === "home-light") route = "home-draft";
  if (route === "works-light") route = "works";
  if (route === "settings-light") route = "settings";
  const page = route.startsWith("home-") ? home(route) : route.startsWith("works") ? works(route,board)
    : route === "settings" ? settings(board && view.endsWith("-light") ? "浅色" : state.appearance)
    : ["result","play","missing-review"].includes(route) ? detail(route,board)
    : route === "confirm" ? confirm()
    : route === "task" || route === "task-fail" ? task(route.endsWith("fail"),board)
    : secondary(route,board);
  if (!board && state.toast) page.body = '<p class="notice helper" role="status">' + esc(state.toast) + '</p>' + page.body;
  const width = board ? names[view]?.includes("360 dp") ? 360 : 393 : Number(state.width);
  return frame({ ...page, overlay: overlay || (!board ? sheets(state.sheet,false) : ""), width,
    light: board ? view.endsWith("-light") : state.light,
    font: board ? view === "style-large" ? 1.3 : 1 : Number(state.font) });
}
const menu = Object.entries(boards).map(([key, value]) => `<a href="?board=${key}" ${boardKey === key ? 'aria-current="page"' : ""}>${value[0]}</a>`).join("");
const specification = boardKey && boards[boardKey];
const root = document.querySelector("#review");
if (specification) {
  root.className = "review";
  root.innerHTML = `<header class="review-head"><div><h1>${specification[0]}</h1><p>幕刻 Phase 8 · 高保真概念稿。封面取自真实样片，任务与操作状态用于评审。</p></div><div class="review-links"><a href="./">交互演示</a>${menu}</div></header>
    <div class="board">${specification[1].map(([view,name]) => `<figure style="--screen-width:${name.includes("360 dp") ? 360 : 393}px">${screen(view,true)}<figcaption>${name}</figcaption></figure>`).join("")}</div>`;
}
function render(focus) {
  root.className = "review";
  root.innerHTML = `<header class="review-head"><div><h1>幕刻 · 全局体验</h1><p>可点击设计原型。封面和播放使用真实测试短片，表单与任务为设计演示。</p></div><div class="review-links">${menu}</div></header>
    <div class="layout"><aside class="controls"><h2>评审预览</h2>
      <p>可直接切换状态，也可从底栏和页面操作进入。</p>
      <label>页面与状态<select id="view"><option selected value="">当前交互</option>${Object.entries(names).map(([key,label])=>`<option value="${key}">${boards[Object.keys(boards).find(group=>boards[group][1].some(([keyInGroup])=>keyInGroup===key))][0]} · ${label}</option>`).join("")}</select></label>
      <label>主题<select id="theme"><option value="dark"${!state.light ? " selected" : ""}>深色</option><option value="light"${state.light ? " selected" : ""}>浅色</option></select></label>
      <label>显示宽度<select id="width"><option value="393"${state.width === "393" ? " selected":""}>393 dp</option><option value="360"${state.width === "360" ? " selected":""}>360 dp</option></select></label>
      <label>字体比例<select id="font"><option value="1"${state.font === "1" ? " selected":""}>1.0×</option><option value="1.3"${state.font === "1.3" ? " selected":""}>1.3×</option></select></label>
      ${state.job === "working" ? button("演示任务完成","finish-demo","outline") : ""}
    </aside><div class="device" style="--screen-width:${state.width}px">${screen(state.route)}</div></div>`;
  const scroll = root.querySelector(".scroll");
  scroll.scrollTop = savedScroll.get(state.route) || 0;
  scroll.addEventListener("scroll", () => savedScroll.set(state.route, scroll.scrollTop), {passive:true});
  const modal = root.querySelector(".shade");
  if (modal) {
    for (const element of modal.parentElement.children) {
      if (element !== modal) element.inert = true;
    }
  }
  if (focus) root.querySelector(focus)?.focus();
}
function setRoute(route) {
  state.sheet = "";
  state.toast = "";
  state.playing = false;
  state.route = route;
}
function navigate(key) {
  setRoute(key === "home" ? state.job === "working" ? "home-run" : state.draft ? "home-draft" : "home-empty"
    : key === "works" ? state.job === "working" ? "works-run" : state.job === "failed" ? "works-fail" : "works" : "settings");
}
function selectView(view) {
  setRoute(view);
  state.draft = view !== "home-empty";
  state.job = ["home-run","works-run","task"].includes(view) ? "working" : view.endsWith("fail") ? "failed" : "idle";
  state.terminal = "failed";
  state.workFilter = "all";
  state.selected = view === "missing-review" ? "missing" : "picture";
  if (view.endsWith("-light")) state.light = true;
  if (view === "style-large") { state.width = "360"; state.font = "1.3"; }
}
function act(action) {
  const [event,key,value] = action.split(":");
  let focus = "";
  switch (event) {
    case "nav": navigate(key); break;
    case "go": state.templateFrom = state.route; setRoute(key); break;
    case "back": state.sheet = isDirty() ? "discard" : ""; if (!isDirty()) navigate("settings"); break;
    case "source-back": setRoute(state.templateFrom); break;
    case "show": state.sheet = key; if (key === "import") state.formMode = ""; break;
    case "close": state.sheet = ""; break;
    case "filter": if (state.route === "works-run") state.route = "works"; state.workFilter = key; break;
    case "play": state.selected = key; setRoute("play"); state.playing = true; break;
    case "start-play": state.playing = true; break;
    case "menu": state.selected = key; state.sheet = "work-menu"; break;
    case "rename": {
      const name = root.querySelector("#rename").value.trim();
      if (name) { state.aliases[state.selected] = name; state.sheet = ""; }
      break;
    }
    case "remove": state.removed.add(state.selected); navigate("works"); state.toast = "操作已完成"; break;
    case "read-link":
      if (!/^https?:\/\//i.test(state.link) || /error/i.test(state.link)) {
        state.formMode = "failed";
      } else {
        state.formMode = "loading";
        window.setTimeout(() => {
          if (state.sheet === "import" && state.formMode === "loading") {
            state.sheet = state.draft ? "replace" : "";
            if (!state.draft) { state.draft = true; navigate("home"); state.sheet = "editor"; }
            render(state.sheet ? ".sheet button" : "");
          }
        }, 1400);
      }
      break;
    case "import-cancel": state.formMode = ""; state.sheet = ""; break;
    case "import-selected": if (state.draft) { state.sheet = "replace"; break; } // falls through for a new project
    case "import-commit": state.draft = true; navigate("home"); state.sheet = "editor"; break;
    case "start-export": state.job = "working"; state.selected = "picture"; setRoute("task"); break;
    case "cancel-job": state.job = "failed"; state.terminal = "cancelled"; setRoute("task-fail"); break;
    case "finish-demo": state.job = "done"; setRoute("result"); break;
    case "apply-template": navigate("home"); state.toast = "模板已应用，时间同步设置已保留。"; break;
    case "save-from-project": state.sheet = ""; state.toast = "已保存为新项目的默认样式。"; break;
    case "guide": state.guideMode = key; break;
    case "appearance": state.appearance = key; state.light = key === "浅色"; navigate("settings"); break;
    case "set": state.settingsDraft[key] = value; break;
    case "save": state.settingsSaved = {...state.settingsDraft}; navigate("settings"); state.toast = "默认值已保存。"; break;
    case "discard": if (key === "confirm" || !isDirty()) { state.settingsDraft = {...state.settingsSaved}; navigate("settings"); } else { state.sheet = "discard"; } break;
    case "clear": state.sheet = ""; state.toast = "封面缓存已清理。"; break;
  }
  if (state.sheet) focus = state.sheet === "import" && state.formMode !== "loading" ? "#link" : ".sheet button";
  render(focus);
}
if (!specification) {
  render();
  root.addEventListener("click", e => {
    const control = e.target.closest("button[data-act]");
    if (control && !control.disabled) act(control.dataset.act);
  });
  root.addEventListener("change", e => {
    const {id,value} = e.target;
    if (id === "view" && value) selectView(value);
    if (id === "theme") state.light = value === "light";
    if (id === "width") state.width = value;
    if (id === "font") state.font = value;
    if (id === "picture-size") state.settingsDraft.size = value;
    if (id === "font-size") state.settingsDraft.font = value;
    render("#"+id);
  });
  root.addEventListener("input", e => {
    if (e.target.id === "link") state.link = e.target.value;
    if (e.target.id === "search") {
      state.search = e.target.value;
      const preview = document.createElement("div");
      preview.innerHTML = works(state.route,false).body;
      root.querySelector("#work-list").innerHTML = preview.querySelector("#work-list").innerHTML;
    }
  });
  root.addEventListener("keydown", event => {
    if (event.key === "Escape" && root.querySelector(".sheet")) {
      if (state.sheet) act(state.formMode === "loading" ? "import-cancel" : "close");
      else navigate("home"), render();
    }
    if (event.key === "Tab" && root.querySelector(".sheet")) {
      const controls = [...root.querySelectorAll(".sheet button:not(:disabled), .sheet input:not([readonly])")];
      const current = controls.indexOf(document.activeElement);
      const outside = current < 0 || (event.shiftKey ? current === 0 : current === controls.length - 1);
      if (outside && controls.length) {
        event.preventDefault();
        controls[event.shiftKey ? controls.length - 1 : 0].focus();
      }
    }
    if (event.key === "Enter" && event.target.id === "link" && state.formMode !== "loading") act("read-link");
  });
}

})();
