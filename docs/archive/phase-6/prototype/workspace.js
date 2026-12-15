const query = new URLSearchParams(location.search);
const byId = id => document.getElementById(id);
const workspace = byId('workspace');
const panel = byId('panel');
const picture = byId('picture');
const tools = ['style', 'layout', 'background', 'time', 'output'];
const modes = [['image', '图片', 'photo'], ['green', '绿幕', 'green'], ['blue', '蓝幕', 'blue'], ['solid', '纯色', 'solid']];
const palettes = [
  ['暖金奶油', '#FFD477', '#FFF3DE'], ['蜜桃暖橙', '#FFB78A', '#FFF5E6'],
  ['香槟金', '#EBD39B', '#F5E9D6'], ['樱花粉', '#FFB8CF', '#FFF4E8'],
  ['清新薄荷', '#A8E6CF', '#FFFFFF'], ['森林直播', '#C8DF78', '#E4E9E1'],
];
const sample = { tool: 'style', background: 'image', hasImage: true, solid: '#244255', size: '1280×720',
  solidSize: '1280×480', nick: '#FFD477', body: '#FFF3DE', font: 26, family: '无衬线',
  rows: 4, gap: 68, motion: 250, offset: 0, duration: 0, position: 8.4, advanced: false, layoutAdvanced: false, manualFont: false,
  actual: true, playing: false };
const state = { ...sample, tool: tools.includes(query.get('panel')) ? query.get('panel') : 'style',
  hasImage: query.get('state') !== 'empty', advanced: query.get('state') === 'advanced',
  manualFont: query.get('state') === 'advanced' };
const heights = ['collapsed', 'normal', 'full'];
workspace.dataset.height = heights.includes(query.get('height')) ? query.get('height') : 'normal';

const headings = { style: '样式', layout: '布局', background: '背景', time: '时间', output: '导出设置' };
const occupied = new Map();
const action = (label, value, end = '›') =>
  `<button type="button" class="action" data-action="${value}"><strong>${label}</strong><span class="end">${end}</span></button>`;
const segment = (group, values, current) => `<div class="segment">${values.map(([label, value]) =>
  `<button type="button" data-group="${group}" data-value="${value}" aria-pressed="${value === current}">${label}</button>`
).join('')}</div>`;
const slider = (id, label, value, min, max) => `<input type="range" data-slider="${id}" aria-label="${label}"
  value="${value}" min="${min}" max="${max}" style="--progress:${(value-min)/(max-min)*100}%">`;
const code = (value, field) => `<span class="mono secondary"${field ? ` data-display="${field}"` : ''}>${value}</span>`;
const mockNames = { choose: '系统图片选择器', library: '我的模板', region: '弹幕展示区域', save: '保存当前配置为模板', home: '返回创作台' };
const duration = () => state.duration || 24.6;
const stamp = seconds => {
  const total = Math.floor(seconds);
  return [Math.floor(total / 60), total % 60].map(n => String(n).padStart(2, '0')).join(':');
};
const displaySize = () => state.background === 'image' ? state.size : state.solidSize;
const validSize = value => {
  if (!/^\d{2,4}×\d{2,4}$/.test(value)) return false;
  const [w, h] = value.split('×').map(Number);
  return [w, h].every(n => n >= 16 && n <= 4096 && n % 2 === 0) && w*h <= 4096*2160;
};

function renderStyle() {
  const selected = palettes.findIndex(([, nick, body]) => nick === state.nick && body === state.body);
  const background = state.background === 'image' ? '#172d35' :
    state.background === 'solid' ? state.solid : 'var(--matte)';
  const swatches = palettes.map(([name, nick, body], index) => `
    <button type="button" class="swatch" data-palette="${index}" aria-pressed="${index === selected}">
      <div><span>${name}</span>${index === selected ? '<span aria-label="已选">✓</span>' : ''}</div>
      <span class="example" style="--sample:${background};color:${body}"><b style="color:${nick}">云野z：</b>直播太好看啦！</span>
    </button>`).join('');
  const font = [22, 26, 34].includes(state.font) ? state.font : 'custom';
  return `<div class="label"><h2>配色预设</h2><span class="secondary">${selected < 0 ? '自定义配色' : palettes[selected][0]}</span></div>
    <div class="colors">${swatches}</div>
    <div class="group"><div class="label"><h2>字号</h2>${code(state.font + ' px', 'font')}</div>
    ${segment('font', [['小', 22], ['标准', 26], ['大', 34], ['自定义', 'custom']], font)}
    ${state.manualFont ? slider('font', '精确字号', state.font, 18, 40) + '<p class="hint">参考尺寸 1280 px</p>' : ''}</div>
    <div class="expand">${action('自定义样式', 'advanced', state.advanced ? '⌃' : '⌄')}</div>
    ${state.advanced ? `
      <div class="field"><span>昵称颜色</span><label class="color-control">
        <input type="color" data-color="nick" value="${state.nick}" aria-label="昵称颜色">${code(state.nick)}
        <button type="button" data-action="hex-nick">HEX</button></label></div>
      <div class="field"><span>正文颜色</span><label class="color-control">
        <input type="color" data-color="body" value="${state.body}" aria-label="正文颜色">${code(state.body)}
        <button type="button" data-action="hex-body">HEX</button></label></div>
      <div class="group"><h2 class="label">字体</h2>${segment('family',
        ['无衬线','衬线','等宽'].map(v => [v,v]), state.family)}</div>` : ''}`;
}
function renderLayout() {
  return `<div class="option">${action('弹幕展示区域', 'region',
    state.background === 'image' && state.hasImage ? '已划定 · 编辑 ›' : '查看布局 ›')}</div>
    <div class="group"><div class="label"><h2>最大可见条数</h2>${code(state.rows + ' 条', 'rows')}</div>
    ${slider('rows','最大可见条数',state.rows,3,8)}
    <p class="hint">区域空间不足时，画面中的留言可能更少。</p></div>
    <div class="group"><div class="label"><h2>行距</h2>${code(state.gap + ' px', 'gap')}</div>
    ${segment('gap',[['紧凑',48],['舒适',68],['宽松',88]],state.gap)}</div>
    <div class="group"><div class="label"><h2>滚动速度</h2>${code((state.motion / 1000).toFixed(2) + ' 秒')}</div>
    ${segment('motion',[['柔和',500],['标准',250],['快速',150]],state.motion)}</div>
    <div class="expand">${action('精确布局设置', 'advanced',state.layoutAdvanced?'⌃':'⌄')}</div>
    ${state.layoutAdvanced ? `<div class="group"><div class="label"><h2>最小行高</h2>${code(state.gap+' px', 'gap')}</div>
      ${slider('gap','精确最小行高',state.gap,34,100)}<p class="hint">多行留言按实际文字高度排版。</p></div>
      <div class="group"><h2 class="label">动画时长</h2>
        ${segment('motion',[['0.15 秒',150],['0.25 秒',250],['0.50 秒',500]],state.motion)}</div>` : ''}`;
}
function renderBackground() {
  const kinds = modes.map(([id,label,swatch]) => `<button type="button" class="mode"
    data-group="background" data-value="${id}" aria-pressed="${state.background === id}">
    <span class="mode-swatch ${swatch}"></span><span>${state.background === id ? '✓ ' : ''}${label}</span></button>`).join('');
  let details = '';
  if (state.background === 'image') {
    details = state.hasImage ? `
      <div class="image-row"><div class="thumbnail"></div><div><strong>直播回顾底板</strong><p class="hint">模板 · 16:9</p></div></div>
      <div class="controls"><button type="button" class="outline" data-action="choose">更换图片</button>
        <button type="button" class="outline" data-action="library">我的模板</button></div>
      <div class="group">${action('编辑弹幕展示区域', 'region')}${action('保存当前配置为模板', 'save')}</div>` : `
      <div class="empty"><h2>添加背景图片</h2><p class="hint">从相册选图，随后划定弹幕展示区域。</p>
        <div class="controls"><button type="button" class="primary" data-action="choose">从相册选择</button>
        <button type="button" class="outline" data-action="library">我的模板</button></div></div>`;
  } else if (state.background === 'solid') {
    details = `<div class="field"><h2>背景色</h2><label class="color-control">
      <input type="color" data-color="solid" value="${state.solid}" aria-label="背景色">${code(state.solid)}
      <button type="button" data-action="hex-solid">HEX</button></label></div>`;
  } else {
    details = `<p class="hint">${state.background === 'green' ? '导出后可在剪辑软件中抠除绿幕。' : '导出后可在剪辑软件中抠除蓝幕。'}</p>`;
  }
  return `<div class="modes">${kinds}</div><div class="group">${details}</div>`;
}
function renderTime() {
  return `<div class="label"><h2>视频时长</h2>${code(stamp(duration()) + '.' + Math.round(duration()%1*1000).toString().padStart(3,'0'))}</div>
    ${segment('duration',[['自动时长',0],['自定义时长',state.duration || 24.6]],state.duration)}
    ${state.duration ? `<label class="field group">时长（秒）<input type="number" min=".001" max="14400" step=".001"
      data-number="duration" value="${state.duration}"></label>` : '<p class="hint">末条留言结束后保留 3 秒。</p>'}
    <div class="group"><label class="field"><strong>时间偏移（秒）</strong>
      <input type="number" step=".001" data-number="offset" value="${state.offset}"></label>
      <p class="hint">校正直播回放与留言的时间差。负数让留言提前，正数让留言延后。</p></div>
    <div class="expand">${action('从头播放检查同步', 'replay')}</div>`;
}
function renderOutput() {
  const sizes = state.background === 'image' ? [
    ['720p · 快速生成','1280×720'],['1080p · 高清画质','1920×1080'],['540p','960×540'],
  ] : [['小','960×360'],['标准','1280×480'],['大','1920×720']];
  return `<div class="label"><h2>分辨率</h2>${code(displaySize())}</div>
    ${sizes.map(([label, size]) => `<button type="button" class="option" data-group="size" data-value="${size}"
      aria-pressed="${displaySize() === size}"><span>${displaySize() === size ? '<span class="check">✓ </span>' : ''}${label}</span>${code(size)}</button>`).join('')}
    ${action('其他比例与自定义尺寸','other-size')}
    <dl class="stats"><div><dt>帧率</dt><dd class="mono">30 FPS</dd></div><div><dt>格式</dt><dd>MP4 · H.264</dd></div><div><dt>音轨</dt><dd>无音频</dd></div></dl>
    <p class="hint">可用尺寸以设备的编码器能力为准。</p>`;
}
const renderers = { style: renderStyle, layout: renderLayout, background: renderBackground, time: renderTime, output: renderOutput };

function render(restoreScroll = true) {
  const scroll = restoreScroll ? panel.scrollTop : 0;
  if (state.background === 'image') picture.dataset.background = state.hasImage ? 'image' : 'empty';
  else picture.dataset.background = state.actual ? state.background : 'image';
  const [width, height] = displaySize().split('×').map(Number);
  const ratio = width / height;
  [picture, workspace].forEach(el => el.style.setProperty('--ratio', ratio));
  workspace.style.setProperty('--solid', state.solid);
  picture.style.setProperty('--nick', state.nick);
  picture.style.setProperty('--body', state.body);
  picture.style.setProperty('--font-ratio', state.font / 26);
  const comments = byId('comments');
  const fitted = picture.dataset.background === 'image' && state.background === 'image';
  const w = fitted ? Math.min(1, (16 / 9) / ratio) : 1;
  const h = fitted ? Math.min(1, ratio / (16 / 9)) : 1;
  comments.style.left = 100 * ((1 - w) / 2 + (fitted ? .45 : .06) * w) + '%';
  comments.style.right = 100 * ((1 - w) / 2 + .05 * w) + '%';
  comments.style.top = 100 * ((1 - h) / 2 + (fitted ? .44 : 0) * h) + '%';
  comments.style.bottom = 100 * ((1 - h) / 2 + (fitted ? .14 : .04) * h) + '%';
  comments.style.fontFamily = { '无衬线': '', '衬线': 'serif', '等宽': 'monospace' }[state.family];
  comments.style.lineHeight = String(1.67 * state.gap / 68);
  [...comments.children].forEach((row, index) => row.hidden = index >= state.rows || state.position < 1 + index * 1.4 + state.offset);
  document.querySelectorAll('[data-tool]').forEach(button =>
    button.setAttribute('aria-selected', String(state.tool === button.dataset.tool)));
  const status = state.tool === 'layout' ? '展示与滚动' : state.tool === 'time' ? '播放与同步' :
    state.tool === 'background' && state.background === 'image' && !state.hasImage ? '等待选图' : '';
  panel.setAttribute('aria-label', headings[state.tool]);
  panel.innerHTML = `<div class="heading"><h1>${headings[state.tool]}</h1>${status ? `<span class="secondary">${status}</span>` : ''}</div>` + renderers[state.tool]();
  panel.scrollTop = scroll;
  byId('export').disabled = state.background === 'image' && !state.hasImage;
  updateTransport();
}
function updateTransport() {
  const seek = byId('seek');
  state.position = Math.min(state.position, duration());
  seek.max = duration();
  seek.value = state.position;
  seek.style.setProperty('--progress', 100 * state.position / duration() + '%');
  byId('current').textContent = stamp(state.position);
  byId('total').textContent = stamp(duration());
  byId('play').dataset.playing = state.playing;
  byId('play').setAttribute('aria-label', state.playing ? '暂停' : '播放');
  [...byId('comments').children].forEach((row, index) =>
    row.hidden = index >= state.rows || state.position < 1 + index * 1.4 + state.offset);
}
function navigate(tool) {
  occupied.set(state.tool, panel.scrollTop);
  state.tool = tool;
  if (workspace.dataset.height === 'collapsed') workspace.dataset.height = 'normal';
  render(false);
  panel.scrollTop = occupied.get(tool) || 0;
}
function change(group, value) {
  if (group === 'background') state.background = value;
  else if (group === 'family') state.family = value;
  else if (group === 'size') state[state.background === 'image' ? 'size' : 'solidSize'] = value;
  else if (group === 'font') {
    state.manualFont = value === 'custom';
    if (!state.manualFont) state.font = Number(value);
    else workspace.dataset.height = 'full';
  } else {
    state[group] = Number(value);
  }
  render();
}
const dialog = byId('dialog');
let onConfirm;
function showDialog(title, content, confirmLabel, handler) {
  byId('dialog-title').textContent = title;
  byId('dialog-content').innerHTML = content;
  byId('dialog-actions').innerHTML = '<button type="button" data-dialog-cancel>关闭</button>' +
    (handler ? `<button type="button" class="primary" data-dialog-apply>${confirmLabel}</button>` : '');
  onConfirm = handler;
  dialog.showModal();
}
function useDemoPicture() {
  state.hasImage = true;
  state.background = 'image';
  render();
}
function handle(actionName) {
  if (actionName === 'advanced') {
    const field = state.tool === 'layout' ? 'layoutAdvanced' : 'advanced';
    state[field] = !state[field];
    if (state[field]) workspace.dataset.height = 'full';
    render();
    if (state.tool === 'style' && state.advanced) panel.scrollTop = panel.scrollHeight;
  } else if (actionName === 'choose' || actionName === 'library') {
    showDialog(mockNames[actionName], '<p class="hint">原型使用示例图片，Android 页面将打开对应入口。</p>',
      '使用示例布局', useDemoPicture);
  } else if (actionName === 'other-size') {
    showDialog('自定义输出尺寸', `<label class="field">宽×高（像素）<input type="text" id="dialog-value" value="${displaySize()}"></label>`,
      '应用', () => { const value = byId('dialog-value').value; if (!validSize(value)) return false; change('size', value); });
  } else if (actionName.startsWith('hex-')) {
    const property = actionName.slice(4);
    const title = { nick: '昵称颜色', body: '正文颜色', solid: '背景颜色' }[property];
    showDialog(title, `<label class="field">HEX 色值<input type="text" id="dialog-value" value="${state[property]}"></label>`,
      '应用', () => {
        const value = byId('dialog-value').value.toUpperCase();
        if (!/^#[0-9A-F]{6}$/.test(value)) return false;
        state[property] = value;
        render();
      });
  } else if (actionName === 'replay') {
    state.position = 0;
    state.playing = true;
    updateTransport();
  } else {
    const messages = {
      region: state.background === 'image' && state.hasImage ? '此处进入现有矩形选区编辑器。返回后保留播放位置。' : '当前使用输出画布排列弹幕。选用图片后可自定义矩形。',
      save: '此处打开现有模板命名流程，并保存当前背景、区域、样式与输出尺寸。',
      home: '实际应用将返回创作台，项目设置随编辑保存。',
    };
    showDialog(mockNames[actionName], `<p class="hint">${messages[actionName]}</p>`);
  }
}
workspace.addEventListener('click', event => {
  const button = event.target.closest('button');
  if (!button) return;
  const data = button.dataset;
  if (data.tool) navigate(data.tool);
  if (data.group) change(data.group, data.value);
  if (data.palette !== undefined) {
    [, state.nick, state.body] = palettes[Number(data.palette)];
    render();
  }
  if (data.action) handle(data.action);
});
panel.addEventListener('input', event => {
  const input = event.target;
  if (input.dataset.slider) {
    state[input.dataset.slider] = Number(input.value);
    input.style.setProperty('--progress', 100 * (input.value - input.min) / (input.max - input.min) + '%');
    const field = input.dataset.slider;
    if (field === 'font') picture.style.setProperty('--font-ratio', state.font / 26);
    if (field === 'gap') byId('comments').style.lineHeight = String(1.67 * state.gap / 68);
    panel.querySelectorAll('[data-display="'+field+'"]').forEach(display => {
      display.textContent = input.value + (field === 'rows' ? ' 条' : ' px');
    });
    updateTransport();
  }
});
panel.addEventListener('change', event => {
  const input = event.target;
  if (input.dataset.color) state[input.dataset.color] = input.value.toUpperCase();
  if (input.dataset.number && input.checkValidity()) {
    const value = Number(input.value);
    if (Number.isFinite(value)) state[input.dataset.number] = value;
  }
  render();
});
byId('back').onclick = () => handle('home');
byId('export').onclick = () => showDialog('生成 MP4',
  `<p>${displaySize()} · 30 FPS · MP4/H.264</p><p class="hint">原型预览导出摘要。实际应用会启动现有生成任务。</p>`);
byId('more').onclick = () => showDialog('恢复项目默认设置',
  '<p>将恢复本项目的样式、布局、背景、时间与输出尺寸。已导入留言和已保存模板会保留。</p>', '恢复默认', () => {
    const { tool, position } = state;
    Object.assign(state, sample, { tool, position, background: 'green', nick: '#C8DF78', body: '#E4E9E1', rows: 6 });
    render();
  });
dialog.addEventListener('click', event => {
  if (event.target.matches('[data-dialog-cancel]')) dialog.close();
  if (event.target.matches('[data-dialog-apply]') && onConfirm?.() !== false) dialog.close();
});
byId('fullscreen').onclick = () => {
  const full = workspace.classList.toggle('fullscreen');
  byId('fullscreen').setAttribute('aria-label', full ? '退出全屏' : '全屏预览');
};
byId('play').onclick = () => {
  if (!state.playing && state.position >= duration()) state.position = 0;
  state.playing = !state.playing;
  updateTransport();
};
byId('seek').oninput = event => {
  state.playing = false;
  state.position = Number(event.target.value);
  updateTransport();
};
setInterval(() => {
  if (!state.playing) return;
  state.position += .1;
  if (state.position >= duration()) state.playing = false;
  updateTransport();
}, 100);
const grab = byId('grab');
let startY = null;
let suppressClick = false;
grab.onpointerdown = event => {
  startY = event.clientY;
  suppressClick = false;
  grab.setPointerCapture(event.pointerId);
};
grab.onpointerup = event => {
  if (startY === null) return;
  const distance = event.clientY - startY;
  startY = null;
  if (Math.abs(distance) < 18) return;
  suppressClick = true;
  const index = heights.indexOf(workspace.dataset.height);
  workspace.dataset.height = heights[Math.max(0, Math.min(2, index + (distance < 0 ? 1 : -1)))];
};
grab.onclick = () => {
  if (suppressClick) return;
  const index = heights.indexOf(workspace.dataset.height);
  workspace.dataset.height = heights[(index + 1) % 3];
};
render();
