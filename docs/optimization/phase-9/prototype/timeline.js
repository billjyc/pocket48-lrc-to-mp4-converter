const params = new URLSearchParams(location.search);
const TOTAL = 1230980;
const MINIMUM = 34;
const DENSITY = [4,6,11,8,22,8,4,1,4,0,3,11,4,17,14,7,7,6,3,0,1,10,5,7,0,13,11,2,1,2,2,2,15,6,7,7,5,5,6,4,5,3,3,5,19,3,1,2,5,6,6,6,3,14];
const ids = (id) => document.getElementById(id);
const icons = {
  back:'<path d="m15 18-6-6 6-6"/>',play:'<path d="m9 4 11 8-11 8z"/>',pause:'<path d="M9 5v14m6-14v14"/>',
  fullscreen:'<path d="M8 4H4v4m12-4h4v4M4 16v4h4m12-4v4h-4"/>',
  type:'<path d="M3 19 9 5l6 14M5 15h8m3-1c5-2 6 0 6 2v3m-1-3c-6-2-6 4 0 2"/>',
  layout:'<rect x="4" y="4" width="16" height="16" rx="2"/><path d="M10 4v16M10 12h10"/>',
  image:'<rect x="4" y="4" width="16" height="16" rx="2"/><path d="m4 16 5-5 4 4 3-3 4 4"/>',
  clock:'<circle cx="12" cy="12" r="8"/><path d="M12 7v5l3 2"/>',
  save:'<path d="M12 4v11m-4-4 4 4 4-4M5 17v3h14v-3"/>',
};
const svg = (name) => '<svg aria-hidden="true" viewBox="0 0 24 24">' + icons[name] + '</svg>';
document.querySelectorAll("[data-icon]").forEach((node) => { node.insertAdjacentHTML("afterbegin",svg(node.dataset.icon)); });
if (params.has("capture")) document.documentElement.classList.add("capture");
if (params.get("theme") === "light") document.documentElement.dataset.theme = "light";

let start = params.get("state") === "full" ? 0 : 400000;
let end = params.get("state") === "full" ? TOTAL : 705250;
let followEnd = params.get("state") === "full";
const atStart = ["no-context","context-start"].includes(params.get("state"));
let cursor = atStart ? start : 418250;
let segment = atStart || params.get("state") === "preview";
let playing = false;
let preserve = params.get("state") !== "no-context";
let editedEdge;
let timer, noticeTimer;

function time(ms, precision = true) {
  const units = [Math.floor(ms / 3600000), Math.floor(ms / 60000) % 60, Math.floor(ms / 1000) % 60];
  const main = units.map((value) => String(value).padStart(2,"0")).join(":");
  return precision ? main + "." + String(ms % 1000).padStart(3,"0") : (units[0] > 0 ? main : main.slice(3));
}
function readTime(value) {
  const m = /^(\d{2}):([0-5]\d):([0-5]\d)\.(\d{3})$/.exec(value.trim());
  if (!m) return null;
  return ((+m[1] * 60 + +m[2]) * 60 + +m[3]) * 1000 + +m[4];
}
function alertText(message) {
  ids("notice").textContent = message;
  clearTimeout(noticeTimer);
  noticeTimer = setTimeout(() => { ids("notice").textContent = ""; }, 2600);
}
function plot() {
  ids("ticks").innerHTML=[0,300000,600000,900000,TOTAL].map((at) => '<time style="--tick:'+(100*at/TOTAL)+'%">'+time(at,false)+'</time>').join("");
  DENSITY.forEach((count) => {
    const bar = document.createElement("i");
    bar.style.setProperty("--h", (count / Math.max(...DENSITY) * 91) + "%");
    ids("graph").append(bar);
  });
}
function renderPreview() {
  const comments = [
    [395600,"云野z","这段想留到剪辑里 ✨"], [397820,"七露","等下一首"], [401950,"DELULU","Hello，大家晚上好！"],
    [417480,"云野z","这一段 chorus 好听 🍋"], [421080,"七露","重播一次就好"],
  ];
  const visible = comments.filter(([at]) => at <= cursor && (!segment || preserve || at >= start)).slice(-3);
  ids("comments").innerHTML = visible.map(([,name,text]) => '<p><b>' + name + '：</b> ' + text + '</p>').join("");
}
function paint() {
  const full = start === 0 && end === TOTAL;
  const length = end - start;
  const max = segment ? length : TOTAL;
  const position = segment ? Math.max(0,cursor-start) : cursor;
  ids("start-value").textContent = time(start);
  ids("end-value").textContent = time(end);
  ids("cursor-value").textContent = time(cursor);
  ids("duration").textContent = time(length);
  ids("mode-chip").textContent = full ? "完整区间" : followEnd ? "至项目结束" : "自定义";
  ids("mode").textContent = segment ? "片段预览 · 输出时间" : "项目预览";
  ids("transport-time").textContent = time(position, false);
  ids("transport-end").textContent = time(max, false);
  ids("transport").max = max;
  ids("transport").value = position;
  ids("transport").setAttribute("aria-valuetext", time(position));
  ids("range").style.setProperty("--start", (100*start/TOTAL)+"%");
  ids("range").style.setProperty("--end", (100*end/TOTAL)+"%");
  ids("range").style.setProperty("--cursor", (100*cursor/TOTAL)+"%");
  for (const [id,value] of [["start-range",start],["end-range",end]]) {
    ids(id).max = TOTAL;
    ids(id).value = value;
    ids(id).setAttribute("aria-valuetext", time(value));
  }
  ids("range-preview").textContent = segment ? "返回项目预览" : "预览所选片段";
  ids("play").innerHTML = svg(playing ? "pause" : "play");
  ids("play").setAttribute("aria-label", playing ? "暂停" : "播放");
  ids("context").checked = preserve;
  renderPreview();
}
function setPlaying(value) {
  clearInterval(timer);
  playing = value;
  if (value) {
    const limit = segment ? end : TOTAL;
    if (cursor >= limit) cursor = segment ? start : 0;
    timer = setInterval(() => {
      cursor = Math.min(limit,cursor+125);
      if (cursor >= limit) setPlaying(false);
      paint();
    },125);
  }
  paint();
}
function validate(edge, value) {
  if (value === null) return "请输入完整时间，例如 00:11:45.250。";
  if (value < 0 || value > TOTAL) return "时间超出项目时长 00:20:30.980。";
  if (edge === "start" ? value > end-MINIMUM : value < start+MINIMUM) {
    return edge === "end" ? "终点需比起点至少晚 34 毫秒。" : "起点需比终点至少早 34 毫秒。";
  }
  return "";
}
function apply(edge,value) {
  const error = validate(edge,value);
  ids("range-error").textContent = error;
  ids("range-error").hidden = !error;
  if (error) return false;
  if (edge === "start") start = value;
  else { end = value; followEnd = false; }
  if (segment) cursor = Math.max(start,Math.min(cursor,end));
  setPlaying(false);
  return true;
}
function modal(title,body) {
  const dialog = ids("dialog");
  dialog.innerHTML = '<h2 id="dialog-title">'+title+'</h2>'+body;
  if (!dialog.open) dialog.showModal();
}
function edit(edge, invalid = false) {
  editedEdge = edge;
  const label = edge === "start" ? "起点" : "终点";
  modal("精确输入"+label,'<p>项目时长 00:20:30.980</p><label for="precise">项目时间（HH:mm:ss.SSS）</label><input id="precise" autocomplete="off" spellcheck="false" aria-describedby="precise-error" value="'+time(invalid ? start : (edge === "start" ? start : end))+'">'+(edge === "end" ? '<button class="text-action" data-action="follow">使用项目结束</button>' : "")+'<p id="precise-error" class="error" role="status"></p><div class="dialog-actions"><button class="secondary" data-action="close">取消</button><button id="save-time" class="primary" data-action="save-time">应用'+label+'</button></div>');
  updateValidation();
}
function updateValidation() {
  const message = validate(editedEdge,readTime(ids("precise").value));
  ids("precise-error").textContent=message;
  ids("precise").setAttribute("aria-invalid",String(Boolean(message)));
  ids("save-time").disabled=Boolean(message);
}
function confirmExport() {
  setPlaying(false);
  const full = start === 0 && end === TOTAL;
  modal(full ? "核对导出配置" : "核对片段导出",
    '<p>直播片段.lrc</p>'+
    [["项目起点",time(start)],["项目终点",time(end)],["输出时长",time(end-start)],["起点上下文",preserve?"保留可见留言":"从起点接收留言"],["输出规格","1280×480 · 30 FPS · 绿幕"]].map(([name,value]) => '<div class="summary-row"><span>'+name+'</span><strong>'+value+'</strong></div>').join("")+
    '<div class="dialog-actions"><button class="secondary" data-action="close">返回调整</button><button class="primary" data-action="submit">开始生成</button></div>');
}
const actions = {
  all: () => { start=0; end=TOTAL; followEnd=true; segment=false; ids("range-error").hidden=true; setPlaying(false); },
  play: () => setPlaying(!playing),
  preview: () => { segment=!segment; if (segment) cursor=start; setPlaying(segment); },
  "start-edit": () => edit("start"), "end-edit": () => edit("end"),
  "start-here": () => apply("start",cursor), "end-here": () => apply("end",cursor),
  "save-time": () => { if (apply(editedEdge,readTime(ids("precise").value))) ids("dialog").close(); },
  follow: () => { if (apply("end",TOTAL)) { followEnd=true; ids("dialog").close(); paint(); } },
  close: () => ids("dialog").close(),
  export: confirmExport,
  submit: () => { ids("dialog").close(); alertText("评审原型 · 实装后以该区间提交后台任务"); },
  back: () => alertText("实装沿用工作台返回，区间保存在草稿。"),
  fullscreen: () => alertText("实装沿用全屏监看和当前预览范围。"),
  theme: () => { document.documentElement.dataset.theme = document.documentElement.dataset.theme === "light" ? "dark" : "light"; },
};
document.addEventListener("click",(event) => {
  const button=event.target.closest("button");
  if (button && !button.disabled) actions[button.dataset.action]?.();
});
document.addEventListener("input",(event) => {
  const input=event.target;
  if (input.id==="precise") updateValidation();
  if (input.id==="transport") { cursor=(segment?start:0)+Number(input.value); setPlaying(false); }
  if (input.id==="start-range") apply("start",Math.min(Number(input.value),end-MINIMUM));
  if (input.id==="end-range") apply("end",Math.max(Number(input.value),start+MINIMUM));
  if (input.id==="context") { preserve=input.checked; paint(); }
});
plot();
paint();
if (params.get("state")==="precision") edit("end");
if (params.get("state")==="invalid") edit("end",true);
if (params.get("state")==="confirm") confirmExport();
