const params = new URLSearchParams(location.search);
const project = params.get("screen") === "project";
const title = project ? "工作台" : "默认弹幕样式";
const icons = {
  back: '<path d="m15 18-6-6 6-6"/>', check: '<path d="m5 12 4 4L19 6"/>',
  plus: '<path d="M12 5v14M5 12h14"/>', more: '<path d="M5 12h.01m6.99 0h.01m6.99 0h.01" stroke-width="4"/>',
  play: '<path d="m9 5 11 7-11 7z"/>', pause: '<path d="M9 5v14m6-14v14"/>',
  fullscreen: '<path d="M8 4H4v4m12-4h4v4M4 16v4h4m12-4v4h-4"/>',
  style: '<path d="M3 19 9 5l6 14M5 15h8m3-1c5-2 6 0 6 2v3m-1-3c-6-2-6 4 0 2"/>',
  layout: '<rect x="4" y="4" width="16" height="16" rx="2"/><path d="M10 4v16M10 12h10"/>',
  background: '<rect x="4" y="4" width="16" height="16" rx="2"/><path d="m4 16 5-5 4 4 3-3 4 4"/>',
  time: '<circle cx="12" cy="12" r="8"/><path d="M12 7v5l3 2"/>',
  export: '<path d="M12 4v11m-4-4 4 4 4-4M5 17v3h14v-3"/>',
};
const icon = (name) => '<svg aria-hidden="true" viewBox="0 0 24 24">' + icons[name] + '</svg>';
const $ = (id) => document.getElementById(id);
const palette = [
  ["暖金奶油", "#FFD477", "#FFF3DE"], ["蜜桃暖橙", "#FFB78A", "#FFF5E6"],
  ["香槟金", "#EBD39B", "#F5E9D6"], ["樱花粉", "#FFB8CF", "#FFF4E8"],
  ["清新薄荷", "#A8E6CF", "#FFFFFF"], ["森林直播", "#C8DF78", "#E4E9E1"],
];
const colors = ["#FFD477", "#FFB78A", "#C8DF78", "#81CDF4", "#FFB8CF", "#FFF3DE", "#FFFFFF", "#B9ADFF", "#A8E6CF"];
const backgrounds = [["暖棕", "#654223"], ["深色", "#1B2027"], ["绿幕", "#00FF00"], ["浅色", "#EFE0C6"]];
const formats = [["bold", "B", "加粗"], ["italic", "I", "斜体"], ["underline", "U", "下划线"]];
const fonts = [["sans", "无衬线"], ["serif", "衬线"], ["mono", "等宽"]];
const factory = { font: 26, face: "sans", colors: ["#C8DF78", "#E4E9E1"], text: [[true, false, false], [false, false, false]] };
const copy = (value) => structuredClone(value);
const storedDefaults = JSON.parse(sessionStorage.getItem("mu-ke-style-defaults") || "null");
const storedProject = JSON.parse(sessionStorage.getItem("mu-ke-style-project") || "null");
let saved = storedDefaults || copy(factory);
let style = copy(project ? (storedProject || factory) : saved);
if (project && !storedProject) style.text[1] = [false, true, true];
if (project ? !storedProject : !storedDefaults) style.colors = palette[4].slice(1);
let active = project ? 1 : 0;
let background = 0;
let recents = ["#A8E6CF", "#FFFFFF"];
let playing = false;
let timer;
let sheet;
let seconds = 32;
let messageTimeout;
const dirty = () => JSON.stringify(style) !== JSON.stringify(saved);
const label = () => active === 0 ? "昵称" : "正文";
const attrs = (on) => ' aria-pressed="' + Boolean(on) + '"';
const buttons = (items) => items.map(([label, action, primary = false]) =>
  '<button class="' + (primary ? "primary" : "secondary") + '" data-action="' + action + '">' + label + '</button>').join("");
const setColor = (value) => {
  style.colors[active] = value;
  recents = [value, ...recents.filter((color) => color !== value)].slice(0, 6);
  paint();
};
const updateFeedback = (message) => {
  $("feedback").textContent = message;
  clearTimeout(messageTimeout);
  messageTimeout = setTimeout(() => { $("feedback").textContent = ""; }, 2700);
};
function switchTheme() {
  document.documentElement.dataset.theme = document.documentElement.dataset.theme === "light" ? "dark" : "light";
}
function frame() {
  const navigator = project ? '<button class="icon" aria-label="项目样式操作" data-action="menu">' + icon("more") + '</button><button class="primary" data-action="export">导出</button>'
    : '<button class="text-button" data-action="factory">恢复出厂样式</button>';
  $("toolbar").innerHTML = '<div class="topbar"><button class="icon" aria-label="返回" data-action="leave">' + icon("back") + '</button><h1>' +
    (project ? '编辑弹幕<small>直播片段.lrc</small>' : title) + '</h1>' + navigator + '</div>' +
    (project ? "" : '<p class="scope">仅应用于以后新建的项目</p>');
  $("preview").innerHTML = project
    ? '<div class="canvas-wrap"><div id="clip" class="clip project-clip"></div><div class="monitor-meta"><span>实际输出 · 绿幕</span><span>1280 × 480 · 30 FPS</span></div></div>' +
      '<div class="transport"><button class="icon" id="play" aria-label="播放预览" data-action="play">' + icon("play") +
      '</button><span id="position"></span><input id="timeline" type="range" value="32" min="0" max="102" aria-label="预览播放位置"><span>01:42</span>' +
      '<button class="icon" aria-label="全屏预览" data-action="fullscreen">' + icon("fullscreen") + '</button></div><div class="panel-handle"><i></i></div>'
    : '<div class="preview-card"><div class="preview-head"><h2>示例留言</h2><button id="toggle-preview" class="text-button" data-action="toggle-preview" aria-expanded="false">展开预览</button><div id="backgrounds" class="test-backgrounds" aria-label="测试背景"></div></div>' +
      '<div id="clip" class="clip"></div><p class="preview-note">背景仅用于预览</p></div>';
  $("footer").innerHTML = project
    ? '<nav class="tools" aria-label="编辑工具">' + [["样式", "style"], ["布局", "layout"], ["背景", "background"], ["时间", "time"], ["导出", "export"]].map(([name, tool]) =>
      '<button data-action="tool-' + tool + '"' + attrs(tool === "style") + '>' + icon(tool) + name + '</button>').join("") + '</nav>'
    : '<div class="actions"><button class="secondary" data-action="leave">取消</button><button class="primary" id="save" data-action="save">保存默认样式</button></div>';
  $("style-editor").innerHTML = '<section class="section"><div class="section-head"><h2>配色方案</h2><span id="palette-name" class="value"></span></div><div id="palette" class="palettes"></div></section>' +
    '<section class="section"><h2 class="section-title">文字大小与字体</h2><div id="sizes" class="choices"></div>' +
    '<div class="size-line"><input id="font-size" type="range" min="18" max="40" aria-label="文字大小"><button id="font-value" class="utility px" data-action="precise"></button></div>' +
    '<div class="font-line"><label for="font-family">字体</label><select id="font-family">' + fonts.map(([value, name]) => '<option value="' + value + '">' + name + '</option>').join("") + '</select></div></section>' +
    '<section class="section"><h2 class="section-title">颜色与文字格式</h2><div id="targets" class="targets"></div>' +
    '<div class="color-caption"><span id="target-label"></span><span id="current-color"></span></div><div id="swatches" class="swatches"></div><div id="formats" class="formats"></div></section>';
}
function paintPreview() {
  const comments = project
    ? seconds < 25 ? [["云野z", "开场啦 ✨"], ["DELULU", "Hello，大家晚上好"]]
      : seconds < 70 ? [["山仔", "来了来了 🐯"], ["云野z", "Chorus！这一段好听"], ["小朱同学", "还想再听一遍 🍋"]]
      : [["七露", "下一首也好听"], ["DELULU", "See you next time!"]]
    : [["云野z", "今天唱歌好好听！ 🍋"], ["琦趣蛋日记", "Hello！这一段 chorus 太好听了。"], ["七露", "期待下一首歌 ✨"]];
  const clip = $("clip");
  clip.style.background = project ? "#00FF00" : backgrounds[background][1];
  clip.style.setProperty("--nickname", style.colors[0]);
  clip.style.setProperty("--message", style.colors[1]);
  clip.style.setProperty("--sample", (project ? style.font * .48 : style.font * .53) + "px");
  clip.style.setProperty("--video-font", {sans: "sans-serif", serif: "Georgia, serif", mono: "monospace"}[style.face]);
  const formatStyle = ([bold, italic, underline]) => 'font-weight:' + (bold ? 700 : 400) + ';font-style:' + (italic ? "italic" : "normal") +
    ';text-decoration:' + (underline ? "underline" : "none");
  clip.innerHTML = comments.map(([name, body]) => '<p><span class="sample-name" style="' + formatStyle(style.text[0]) + '">' + name +
    '：</span><span class="sample-body" style="' + formatStyle(style.text[1]) + '"> ' + body + '</span></p>').join("");
  if (project) {
    $("position").textContent = String(Math.floor(seconds / 60)).padStart(2, "0") + ":" + String(seconds % 60).padStart(2, "0");
    $("timeline").value = seconds;
  } else {
    $("backgrounds").innerHTML = backgrounds.map(([name, value], index) =>
      '<button class="swatch" aria-label="测试背景 · ' + name + '" data-index="' + index + '" data-action="background"' + attrs(index === background) +
      '><span class="dot" style="--swatch:' + value + '">' + (index === background ? icon("check") : "") + '</span></button>').join("");
  }
}
function paint() {
  paintPreview();
  const selected = palette.findIndex(([, nickname, body]) => nickname === style.colors[0] && body === style.colors[1]);
  $("palette-name").textContent = palette[selected]?.[0] || "自定义配色";
  $("palette").innerHTML = palette.map(([name, nickname, body], index) =>
    '<button class="palette" data-action="palette" data-index="' + index + '"' + attrs(index === selected) +
    ' style="--card-nick:' + nickname + ';--card-body:' + body + '"><span class="sample"><b>云野z</b>直播好听！</span><span class="label">' + name +
    '</span>' + (index === selected ? icon("check") : "") + '</button>').join("");
  $("sizes").innerHTML = [[22, "小"], [26, "标准"], [34, "大"]].map(([size, name]) =>
    '<button class="choice" data-action="font" data-index="' + size + '"' + attrs(size === style.font) + '>' + name + '</button>').join("");
  $("font-size").value = style.font;
  $("font-value").textContent = style.font + " px";
  $("font-value").setAttribute("aria-label", "精确字号，当前 " + style.font + " px");
  $("font-family").value = style.face;
  $("targets").innerHTML = ["昵称", "正文"].map((name, index) => {
    const summary = formats.filter((_, format) => style.text[index][format]).map((format) => format[2]).join(" · ") || "常规";
    return '<button class="target" data-action="target" data-index="' + index + '"' + attrs(index === active) +
      '><strong><i class="mini-dot" style="--swatch:' + style.colors[index] + '"></i>' + name + (index === active ? icon("check") : "") +
      '</strong><small>' + style.colors[index] + ' · ' + summary + '</small></button>';
  }).join("");
  $("target-label").textContent = "正在编辑" + label();
  $("current-color").textContent = style.colors[active] + (colors.includes(style.colors[active]) ? "" : " · 自定义");
  const swatches = [...new Set([...colors, ...recents, style.colors[active]])];
  $("swatches").innerHTML = swatches.map((color) =>
    '<button class="swatch" aria-label="颜色 ' + color + '" data-action="color" data-color="' + color + '"' + attrs(color === style.colors[active]) +
    '><span class="dot" style="--swatch:' + color + '; color:' + contrastInk(color) + '">' + (color === style.colors[active] ? icon("check") : "") + '</span></button>').join("") +
    '<button class="swatch plus" aria-label="自定义颜色" data-action="custom"><span class="dot">' + icon("plus") + '</span><small>自定义</small></button>';
  $("formats").innerHTML = formats.map(([key, char, name], index) =>
    '<button class="format" data-format="' + key + '" data-action="format" data-index="' + index + '"' + attrs(style.text[active][index]) +
    '><b aria-hidden="true">' + char + '</b>' + name + '</button>').join("");
  if (project) sessionStorage.setItem("mu-ke-style-project", JSON.stringify(style));
  else $("save").disabled = !dirty();
}
function contrastInk(hex) {
  const n = parseInt(hex.slice(1), 16);
  return ((n >> 16) * 299 + ((n >> 8) & 255) * 587 + (n & 255) * 114) / 1000 > 145 ? "#191c20" : "#ffffff";
}
function showDialog(name, content) {
  const dialog = $("dialog");
  dialog.setAttribute("aria-labelledby", "dialog-title");
  dialog.innerHTML = '<h2 class="dialog-title" id="dialog-title">' + name + '</h2>' + content;
  if (!dialog.open) dialog.showModal();
}
function confirm(name, details, yes, yesText) {
  sheet = yes;
  showDialog(name, '<p class="dialog-copy">' + details + '</p><div class="dialog-buttons">' +
    buttons([["取消", "close"], [yesText, "confirm", true]]) + '</div>');
}
function colorDialog() {
  showDialog("自定义" + label() + "颜色",
    '<div class="color-sample" id="custom-sample"></div>' +
    ["R", "G", "B"].map((channel, index) => '<label class="rgb">' + channel +
    '<input type="range" min="0" max="255" data-rgb="' + index + '" aria-label="' + channel + '">' +
    '<output id="channel-' + index + '"></output></label>').join("") +
    '<label for="custom-hex">HEX</label><input id="custom-hex" spellcheck="false" maxlength="7" autocomplete="off" value="' + style.colors[active] + '">' +
    '<p id="color-error" class="message" aria-live="polite"></p><p class="dialog-copy">最近使用</p><div class="swatches">' +
    recents.map((color) => '<button class="swatch" aria-label="最近使用 ' + color + '" data-action="recent" data-color="' + color +
    '"><span class="dot" style="--swatch:' + color + '"></span></button>').join("") +
    '</div><div class="dialog-buttons">' + buttons([["取消", "close"], ["应用颜色", "accept-color", true]]) + '</div>');
  validateColor();
}
function normalizedHex() {
  const raw = $("custom-hex").value.trim();
  return /^#?[0-9a-f]{6}$/i.test(raw) ? "#" + raw.replace(/^#/, "").toUpperCase() : null;
}
function validateColor() {
  const hex = normalizedHex();
  $("color-error").textContent = hex ? "" : "输入 6 位十六进制色值，例如 #A8E6CF。";
  $("custom-hex").setAttribute("aria-invalid", String(!hex));
  document.querySelector('[data-action="accept-color"]').disabled = !hex;
  if (!hex) return;
  $("custom-sample").style.background = hex;
  document.querySelectorAll("[data-rgb]").forEach((input, index) => {
    input.value = parseInt(hex.slice(2 * index + 1, 2 * index + 3), 16);
    $("channel-" + index).textContent = input.value;
  });
}
function save() {
  saved = copy(style);
  sessionStorage.setItem("mu-ke-style-defaults", JSON.stringify(saved));
  $("dialog").close();
  paint();
  updateFeedback("已保存默认样式");
}
const operations = {
  theme: switchTheme, custom: colorDialog, close: () => $("dialog").close(),
  confirm: () => { $("dialog").close(); sheet?.(); },
  palette: (index) => { style.colors = palette[index].slice(1); paint(); },
  background: (index) => { background = index; paintPreview(); },
  "toggle-preview": () => {
    const expanded = $("preview").classList.toggle("expanded");
    $("toggle-preview").setAttribute("aria-expanded", String(expanded));
    $("toggle-preview").textContent = expanded ? "收起预览" : "展开预览";
  },
  target: (index) => { active = index; paint(); },
  font: (index) => { style.font = index; paint(); },
  format: (index) => { style.text[active][index] = !style.text[active][index]; paint(); },
  color: (_, value) => setColor(value),
  recent: (_, value) => { $("custom-hex").value = value; validateColor(); },
  "accept-color": () => { const color = normalizedHex(); if (color) { $("dialog").close(); setColor(color); } },
  precise: () => {
    showDialog("精确字号", '<label for="exact-size">字号（18–40 px）</label><input id="exact-size" inputmode="numeric" value="' + style.font + '">' +
      '<p class="message" id="size-error"></p><div class="dialog-buttons">' + buttons([["取消", "close"], ["应用字号", "accept-size", true]]) + '</div>');
  },
  "accept-size": () => {
    const value = Number($("exact-size").value);
    if (!Number.isInteger(value) || value < 18 || value > 40) { $("size-error").textContent = "请输入 18–40 之间的整数。"; return; }
    $("dialog").close(); style.font = value; paint();
  },
  factory: () => confirm("恢复出厂样式？", "将恢复系统内置文字样式。保存后才会用于以后新建的项目。",
    () => { style = copy(factory); paint(); }, "恢复出厂样式"),
  leave: () => {
    if (project || !dirty()) { updateFeedback(project ? "样式已保存在当前草稿" : "没有未保存的更改"); return; }
    showDialog("保存默认样式？", '<p class="dialog-copy">更改只会应用于以后新建的项目。</p><div class="dialog-buttons">' +
      buttons([["继续编辑", "close"], ["放弃更改", "discard"], ["保存默认样式", "save", true]]) + '</div>');
  },
  discard: () => { $("dialog").close(); style = copy(saved); paint(); updateFeedback("已放弃未保存的更改"); },
  save,
  menu: () => showDialog("项目样式操作", '<div class="menu">' +
    [["应用默认样式", "use-default"], ["设为默认样式", "set-default"], ["保存为模板", "template"], ["恢复导入时的项目设置", "reset-project"]]
      .map(([name, action]) => '<button data-action="' + action + '">' + name + '</button>').join("") + '</div>'),
  "use-default": () => confirm("应用默认样式？", "替换当前项目的文字样式。背景、选区、分辨率和时间设置会保留。",
    () => { style = copy(saved); paint(); updateFeedback("已应用到当前项目"); }, "应用默认样式"),
  "set-default": () => confirm("设为默认样式？", "以后新建的项目将使用当前弹幕样式，已有项目和模板不会受到影响。",
    save, "设为默认样式"),
  template: () => showDialog("保存为模板", '<p class="dialog-copy">当前项目使用绿幕。选择背景图片后可保存图片、选区、文字样式和模板设置。</p>' +
    '<div class="dialog-buttons">' + buttons([["取消", "close"], ["选择背景图片", "choose-picture", true]]) + '</div>'),
  "choose-picture": () => { $("dialog").close(); updateFeedback("将打开现有模板编辑流程"); },
  "reset-project": () => confirm("恢复导入时的项目设置？", "恢复该项目导入时记录的设置。", () => { style = copy(factory); paint(); }, "恢复项目设置"),
  export: () => updateFeedback("沿用现有导出流程"),
  fullscreen: () => showDialog("项目预览", '<p class="dialog-copy">沿用现有全屏监看和播放位置。</p><div class="dialog-buttons">' + buttons([["关闭", "close"]]) + '</div>'),
  play: () => {
    playing = !playing;
    $("play").innerHTML = icon(playing ? "pause" : "play");
    $("play").setAttribute("aria-label", playing ? "暂停预览" : "播放预览");
    clearInterval(timer);
    if (playing) timer = setInterval(() => { seconds = seconds === 102 ? 0 : seconds + 1; paintPreview(); }, 1000);
  },
};
document.addEventListener("click", (event) => {
  const button = event.target.closest("[data-action]");
  if (!button || button.disabled) return;
  if (button.dataset.action.startsWith("tool-")) {
    if (button.dataset.action !== "tool-style") updateFeedback("此工具沿用现有页面");
    return;
  }
  const action = button.dataset.action;
  operations[action]?.(Number(button.dataset.index), button.dataset.color);
  if (!button.isConnected && action !== "play") {
    const matching = [...document.querySelectorAll("[data-action]")].find((candidate) =>
      candidate.dataset.action === action && candidate.dataset.index === button.dataset.index && candidate.dataset.color === button.dataset.color);
    matching?.focus({preventScroll: true});
  }
});
document.addEventListener("input", (event) => {
  const input = event.target;
  if (input.id === "font-size") { style.font = Number(input.value); paint(); }
  if (input.id === "font-family") { style.face = input.value; paint(); }
  if (input.id === "timeline") { seconds = Number(input.value); paintPreview(); }
  if (input.id === "custom-hex") validateColor();
  if (input.dataset.rgb !== undefined) {
    $("custom-hex").value = "#" + [...document.querySelectorAll("[data-rgb]")].map((field) =>
      Number(field.value).toString(16).padStart(2, "0")).join("").toUpperCase();
    validateColor();
  }
});
if (params.has("capture")) document.documentElement.classList.add("capture");
if (params.get("theme") === "light") switchTheme();
$(project ? "project-link" : "defaults-link").setAttribute("aria-current", "page");
frame();
paint();
const view = params.get("view");
if (view === "type" || view === "color") $("scroll").scrollTop = $("scroll").scrollHeight;
if (view === "color") colorDialog();
if (view === "menu") operations.menu();
