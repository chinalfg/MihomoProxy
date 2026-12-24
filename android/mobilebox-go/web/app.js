(function () {
  "use strict";

  const $ = (sel, root) => (root || document).querySelector(sel);
  const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));

  const ICONS = {
    home: '<path d="M3 10.5 12 3l9 7.5"/><path d="M5.5 9.5V21h13V9.5"/><path d="M9.5 21v-6h5v6"/>',
    proxy: '<circle cx="6" cy="12" r="2.4"/><circle cx="18" cy="5.5" r="2.4"/><circle cx="18" cy="18.5" r="2.4"/><path d="m8.2 10.9 7.6-4.1M8.2 13.1l7.6 4.1"/>',
    config: '<path d="M4 7h7M17 7h3M4 12h3M11 12h9M4 17h7M17 17h3"/><circle cx="15" cy="7" r="2"/><circle cx="9" cy="12" r="2"/><circle cx="15" cy="17" r="2"/>',
    tools: '<path d="M14.7 6.3a4 4 0 0 0-5.4 5.4L4 17v3h3l5.3-5.3a4 4 0 0 0 5.4-5.4l-2.6 2.6-2-2 2.6-2.6z"/>',
    doc: '<path d="M6 3h8l4 4v14H6z"/><path d="M14 3v5h4M9 13h6M9 17h6"/>',
    gear: '<path d="M14.7 6.3a4.5 4.5 0 0 0-6 6L3 18l3 3 5.7-5.7a4.5 4.5 0 0 0 6-6L14 13l-3-3 3.7-3.7z"/>',
    moon: '<path d="M21 12.8A8.5 8.5 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/>',
    refresh: '<path d="M20 11a8 8 0 0 0-14.9-3M4 4.5V8h3.5M4 13a8 8 0 0 0 14.9 3M20 19.5V16h-3.5"/>',
    check: '<path d="m5 12 5 5L20 7"/>',
    trash: '<path d="M4 7h16M9 7V4h6v3M6.5 7l1 13h9l1-13"/>',
    edit: '<path d="M4 20h4L19 9l-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
    bolt: '<path d="M13 2 4 14h7l-1 8 9-12h-7z"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    power: '<path d="M12 3v9"/><path d="M6.3 6.3a8 8 0 1 0 11.4 0"/>',
    play: '<path d="M8 5.5v13l11-6.5z" fill="currentColor" stroke="none"/>',
    pause: '<rect x="7" y="5" width="3.6" height="14" rx="1.2" fill="currentColor" stroke="none"/><rect x="13.4" y="5" width="3.6" height="14" rx="1.2" fill="currentColor" stroke="none"/>',
    resource: '<rect x="3" y="6" width="18" height="14" rx="3"/><path d="M3 10h18M8 14h8"/>',
    rules: '<path d="M4 6h16M4 12h16M4 18h9"/>',
    code: '<path d="m8 8-4 4 4 4M16 8l4 4-4 4M13.5 5.5l-3 13"/>',
    globe: '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3.2 3.2 3.2 14.8 0 18M12 3c-3.2 3.2-3.2 14.8 0 18"/>',
    providers: '<rect x="3" y="5" width="18" height="6" rx="2"/><rect x="3" y="13" width="18" height="6" rx="2"/><path d="M7 8h2M7 16h2"/>',
    filter: '<path d="M4 6h16l-6.2 7.2V20l-3.6-2v-4.8z"/>',
    image: '<rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="8.5" cy="9.5" r="1.5"/><path d="m21 16-5-5-9 9"/>',
    back: '<path d="M14.5 5 7.5 12l7 7"/>',
    chev: '<path d="m9 6 6 6-6 6"/>',
    more: '<circle cx="12" cy="12" r="9"/><path d="M8 12h.01M12 12h.01M16 12h.01"/>',
    copy: '<rect x="9" y="9" width="11" height="11" rx="2.5"/><path d="M5 15V6a2 2 0 0 1 2-2h9"/>',
    info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5h.01"/>',
    preset: '<rect x="3.5" y="4.5" width="17" height="15" rx="3.5"/><path d="M7.5 9h9M7.5 12.5h9M7.5 16h5"/>',
    updown: '<path d="m8 9.5 4-4 4 4M8 14.5l4 4 4-4"/>',
    down: '<path d="m6 9 6 6 6-6"/>',
    tune: '<path d="M4 6h9M17 6h3M4 12h3M11 12h9M4 18h11M19 18h1"/><circle cx="15" cy="6" r="2"/><circle cx="9" cy="12" r="2"/><circle cx="17" cy="18" r="2"/>',
    eyeoff: '<path d="m3 3 18 18"/><path d="M10.6 6.2A9.8 9.8 0 0 1 12 6c5 0 8.4 4.4 9.4 6a15 15 0 0 1-3 3.7M6.4 7.4A15 15 0 0 0 2.6 12c1 1.6 4.4 6 9.4 6 1.4 0 2.7-.3 3.9-.9"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
    text: '<path d="M5 6h14M12 6v13M9 19h6"/>',
    chip: '<rect x="7" y="7" width="10" height="10" rx="2"/><path d="M10 3v2M14 3v2M10 19v2M14 19v2M3 10h2M3 14h2M19 10h2M19 14h2"/>',
    upload: '<path d="M12 16V4M7.5 8.5 12 4l4.5 4.5M4 16v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3"/>',
    link: '<path d="M10 13.5a4.5 4.5 0 0 0 6.4 0l2.1-2.1a4.5 4.5 0 0 0-6.4-6.4L11 6.1"/><path d="M14 10.5a4.5 4.5 0 0 0-6.4 0l-2.1 2.1a4.5 4.5 0 0 0 6.4 6.4L13 17.9"/>',
    clipboard: '<rect x="6" y="4" width="12" height="17" rx="2.5"/><path d="M9 4V2.8h6V4M9 10h6M9 14h6M9 18h4"/>',
    fresh: '<path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1"/><circle cx="12" cy="12" r="3"/>',
  };

  function svg(name, cls) {
    return '<svg class="' + (cls || '') + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">' + ICONS[name] + '</svg>';
  }

  function esc(value) {
    return String(value == null ? '' : value)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function readTextFile(file) {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result || ''));
      reader.onerror = () => reject(new Error('读取文件失败'));
      reader.readAsText(file, 'utf-8');
    });
  }

  function fileStem(name) {
    return String(name || '').replace(/\.[^.]+$/, '').trim();
  }

  function uniqueName(base, names) {
    const clean = base || '未命名';
    if (names.indexOf(clean) < 0) return clean;
    let n = 2;
    while (names.indexOf(clean + ' (' + n + ')') >= 0) n++;
    return clean + ' (' + n + ')';
  }

  async function importProfile(payload) {
    await api('/api/profiles/import', { method: 'POST', body: JSON.stringify(payload) });
  }

  const state = {
    tab: 'home',
    theme: localStorage.getItem('mihomo-theme') || 'light',
    overview: null,
    egress: null,
    egressLoading: false,
    quota: null,
    quotaLoading: false,
    hostOverride: null,
    hostLoaded: false,
    speeds: { down: 0, up: 0, last: null },
    proxies: null,
    latency: {},
    profiles: null,
    toolsTab: 'rules',
    homeConnsOpen: localStorage.getItem('mihomo-home-conns-open') !== '0',
    homeEdit: false,
    homeOrder: (function () {
      try {
        const v = JSON.parse(localStorage.getItem('mihomo-home-order') || 'null');
        return Array.isArray(v) ? v : null;
      } catch (e) { return null; }
    })(),
    homeAcc: (function () {
      const base = { egress: true, quota: false, conns: localStorage.getItem('mihomo-home-conns-open') !== '0' };
      try { return Object.assign(base, JSON.parse(localStorage.getItem('mihomo-home-acc') || '{}')); }
      catch (e) { return base; }
    })(),
    profileOpen: null,
    speedHist: [],
    tools: { connections: null, rules: null },
    logs: [],
    logsLoaded: false,
    proxyGroups: [],
    subpage: null,
    subpageParent: null,
    subpageStack: [],
    resources: null,
    resProfile: '',
    extendProfile: '',
    globalRules: null,
    proxyRes: null,
    proxyFilter: '',
    proxyView: (function () {
      const base = { style: 'card', sort: 'default', layout: 'grid2', size: 'md', icons: 'on', hideTimeout: false };
      try { return Object.assign(base, JSON.parse(localStorage.getItem('mihomo-proxy-view') || '{}')); }
      catch (e) { return base; }
    })(),
    unfold: new Set(),
    iconCache: {},
    menu: null,
    tunStack: null,
    kernelSettings: null,
    memMode: null,
    cores: null,
    unicom: null,
    unicomOverlay: null,
    textScale: localStorage.getItem('mihomo-text-scale') || 'md',
    pureBlack: localStorage.getItem('mihomo-pure-black') === '1',
    accent: (function () {
      try {
        const v = localStorage.getItem('mihomo-accent');
        // 旧版默认蓝迁移为 Bettbox 默认青绿；用户主动选过其它色则保留。
        if (!v || v.toLowerCase() === '#2f6bff') return '#00897b';
        return v;
      } catch (e) { return '#00897b'; }
    })(),
    themeMode: (function () {
      const stored = localStorage.getItem('mihomo-theme-mode');
      if (stored === 'auto' || stored === 'light' || stored === 'dark') return stored;
      return localStorage.getItem('mihomo-theme') === 'dark' ? 'dark' : 'light';
    })(),
    egressHidden: localStorage.getItem('mihomo-egress-hidden') === '1',
    homeLogPaused: false,
  };

  async function api(path, options) {
    const opts = Object.assign({ headers: { 'Content-Type': 'application/json' } }, options || {});
    const ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => ctrl.abort(), 20000) : null;
    try {
      if (ctrl) opts.signal = ctrl.signal;
      const res = await fetch(path, opts);
      const text = await res.text();
      let data = null;
      try { data = text ? JSON.parse(text) : null; } catch (e) { data = text; }
      if (!res.ok) {
        const detail = data && data.detail ? (typeof data.detail === 'string' ? data.detail : JSON.stringify(data.detail)) : null;
        throw new Error(detail || ('请求失败 (' + res.status + ')'));
      }
      return data;
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  function fmtBytes(n) {
    n = Number(n) || 0;
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    let i = 0;
    while (n >= 1024 && i < units.length - 1) { n /= 1024; i += 1; }
    const digits = i === 0 ? 0 : (n >= 100 ? 1 : 2);
    return n.toFixed(digits) + ' ' + units[i];
  }

  function fmtSpeed(n) { return fmtBytes(n) + '/s'; }

  function fmtUptime(sec) {
    sec = Math.max(0, Math.floor(Number(sec) || 0));
    const h = Math.floor(sec / 3600);
    const m = Math.floor((sec % 3600) / 60);
    const s = sec % 60;
    return [h, m, s].map((v) => String(v).padStart(2, '0')).join(':');
  }

  function modeLabel(mode) {
    return { rule: '规则', global: '全局', direct: '直连' }[mode] || (mode || '—');
  }

  let toastTimer = null;
  function toast(msg) {
    const el = $('#toast');
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 2400);
  }

  const ACCENTS = [
    { name: '青绿', hex: '#00897b' },
    { name: '湖蓝', hex: '#2f6bff' },
    { name: '靛蓝', hex: '#4f46e5' },
    { name: '紫罗兰', hex: '#7c5cff' },
    { name: '玫红', hex: '#e5488f' },
    { name: '赤红', hex: '#e5484d' },
    { name: '暖橙', hex: '#f08a24' },
    { name: '翠绿', hex: '#22a06b' },
    { name: '石墨', hex: '#5b6478' },
  ];
  const TEXT_SCALES = [['sm', '小', 0.92], ['md', '标准', 1], ['lg', '大', 1.08]];
  const THEME_MODES = [['auto', '自动'], ['light', '浅色'], ['dark', '深色']];
  const DARK_MEDIA = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;

  function themeModeLabel(mode) {
    const hit = THEME_MODES.find((m) => m[0] === mode);
    return hit ? hit[1] : '浅色';
  }

  function accentName(hex) {
    const hit = ACCENTS.find((a) => a.hex === hex);
    return hit ? hit.name : '自定义';
  }

  function hexToRgb(hex) {
    const h = String(hex || '').replace('#', '');
    const full = h.length === 3 ? h.split('').map((c) => c + c).join('') : h;
    const n = parseInt(full || '00897b', 16);
    return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
  }

  function tintColor(rgb, ratio) {
    const mix = rgb.map((v) => Math.round(v + (255 - v) * ratio));
    return 'rgb(' + mix.join(', ') + ')';
  }

  function applyAccent() {
    const root = document.documentElement;
    const rgb = hexToRgb(state.accent);
    const dark = state.theme === 'dark';
    // Material 3 深色主题的主色是提亮后的色调，保证深底上的对比度。
    const primary = dark ? tintColor(rgb, .42) : state.accent;
    root.style.setProperty('--blue', primary);
    root.style.setProperty('--a', primary);
    root.style.setProperty('--b', primary);
    root.style.setProperty('--blue-soft', 'rgba(' + rgb.join(', ') + ',' + (dark ? '.20' : '.14') + ')');
    root.style.setProperty('--blue-tint', dark ? tintColor(rgb, .58) : state.accent);
  }

  // 把主题色（#hex / rgb()）转为带透明度的颜色，供 canvas 绘图使用。
  function withAlpha(color, a) {
    const c = String(color || '').trim();
    if (c.charAt(0) === '#') { const rgb = hexToRgb(c); return 'rgba(' + rgb.join(', ') + ',' + a + ')'; }
    if (c.indexOf('rgba(') === 0) return c;
    if (c.indexOf('rgb(') === 0) return c.replace('rgb(', 'rgba(').replace(')', ', ' + a + ')');
    return c;
  }

  function resolveTheme() {
    if (state.themeMode === 'auto') {
      return DARK_MEDIA && DARK_MEDIA.matches ? 'dark' : 'light';
    }
    return state.themeMode === 'dark' ? 'dark' : 'light';
  }

  function applyTheme() {
    state.theme = resolveTheme();
    const root = document.documentElement;
    root.setAttribute('data-theme', state.theme);
    root.setAttribute('data-black', state.pureBlack ? '1' : '0');
    const scale = (TEXT_SCALES.find((s) => s[0] === state.textScale) || TEXT_SCALES[1])[2];
    root.style.setProperty('--ui-scale', String(scale));
    applyAccent();
    try {
      localStorage.setItem('mihomo-theme', state.theme);
      localStorage.setItem('mihomo-theme-mode', state.themeMode);
      localStorage.setItem('mihomo-accent', state.accent);
      localStorage.setItem('mihomo-pure-black', state.pureBlack ? '1' : '0');
      localStorage.setItem('mihomo-text-scale', state.textScale);
    } catch (e) { /* ignore */ }
  }

  function setTheme(theme) {
    state.themeMode = theme === 'dark' ? 'dark' : 'light';
    applyTheme();
  }

  function renderTheme(box) {
    const resolved = state.theme === 'dark' ? '深色' : '浅色';
    let html = '<div class="stack">' +
      '<section class="card"><div class="card-head"><h2 class="card-title">主题模式</h2>' +
      '<span class="pill blue">' + resolved + '</span></div>' +
      '<div class="card-note">自动：跟随系统外观在浅色和深色之间切换。</div>' +
      '<div class="segmented pill-seg mt-14">' +
      THEME_MODES.map((m) => '<button data-theme-mode="' + m[0] + '" class="' + (state.themeMode === m[0] ? 'active' : '') + '">' + m[1] + '</button>').join('') +
      '</div></section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">主题色彩</h2>' +
      '<span class="card-note" style="margin-top:0">' + esc(accentName(state.accent)) + '</span></div>' +
      '<div class="swatch-grid">' +
      ACCENTS.map((a) => {
        const on = a.hex.toLowerCase() === String(state.accent).toLowerCase();
        return '<button class="swatch' + (on ? ' on' : '') + '" data-accent="' + a.hex + '" title="' + a.name + '">' +
          '<span class="swatch-dot" style="background:' + a.hex + '">' + (on ? svg('check') : '') + '</span>' +
          '<span class="swatch-name">' + a.name + '</span></button>';
      }).join('') +
      '</div></section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">纯黑模式</h2>' +
      '<button class="switch' + (state.pureBlack ? ' on' : '') + '" data-pure-black role="switch" aria-checked="' + (state.pureBlack ? 'true' : 'false') + '"><i></i></button></div>' +
      '<div class="card-note">深色模式下使用纯黑背景，OLED 屏更省电。</div></section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">文本缩放</h2></div>' +
      '<div class="segmented pill-seg mt-14">' +
      TEXT_SCALES.map((t) => '<button data-text-scale="' + t[0] + '" class="' + (state.textScale === t[0] ? 'active' : '') + '">' + t[1] + '</button>').join('') +
      '</div></section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">全局背景图</h2></div>' +
      '<div class="card-note">选一张图片作全局背景，卡片会变半透明。图片只存本机。</div>' +
      '<div class="row gap-10 mt-14"><input type="file" id="bgFile" accept="image/*" style="display:none">' +
      '<label class="btn primary" for="bgFile">选择图片</label>' +
      '<button class="btn" id="bgClear">清除背景</button></div>' +
      '<div class="card-note mt-14">卡片透明度</div>' +
      '<input type="range" id="bgOpacity" min="20" max="100" value="' + (localStorage.getItem('mihomo-bg-opacity') || 78) + '" style="width:100%"></section></div>';
    box.innerHTML = html;
    const bgInput = el('bgFile');
    if (bgInput) bgInput.addEventListener('change', () => {
      const f = bgInput.files && bgInput.files[0]; if (!f) return;
      const img = new Image();
      img.onload = () => {
        const c = document.createElement('canvas');
        const scale = Math.min(1, 1080 / img.width);
        c.width = img.width * scale; c.height = img.height * scale;
        c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
        try { localStorage.setItem('mihomo-bg', c.toDataURL('image/jpeg', 0.82)); applyBg(); toast('背景已设置'); }
        catch (e) { toast('图片太大，存不下'); }
      };
      img.src = URL.createObjectURL(f);
    });
    const bgOp = el('bgOpacity');
    if (bgOp) bgOp.addEventListener('input', () => { localStorage.setItem('mihomo-bg-opacity', bgOp.value); applyBg(); });
    const bgClear = el('bgClear');
    if (bgClear) bgClear.addEventListener('click', () => { localStorage.removeItem('mihomo-bg'); applyBg(); toast('背景已清除'); });
  }

  function applyBg() {
    let bg = '';
    try { bg = localStorage.getItem('mihomo-bg') || ''; } catch (e) { /* ignore */ }
    document.body.classList.toggle('has-bg', !!bg);
    document.body.style.backgroundImage = bg ? 'url(' + bg + ')' : '';
    const op = (localStorage.getItem('mihomo-bg-opacity') || 78) / 100;
    document.documentElement.style.setProperty('--card-alpha', String(Math.round(parseFloat(op) * 50) / 100));
  }

  const TABS = [
    { id: 'home', label: '首页', icon: 'home' },
    { id: 'proxies', label: '代理', icon: 'proxy' },
    { id: 'profiles', label: '订阅', icon: 'config' },
    { id: 'tools', label: '设置', icon: 'gear' },
  ];

  function accHead(icon, title, summary, open, attr) {
    return '<div class="acc-head" data-acc="' + attr + '" role="button">' +
      '<span class="acc-ic">' + icon + '</span>' +
      '<span class="acc-title">' + title + '</span>' +
      '<span class="acc-sub">' + summary + '</span>' +
      '<span class="acc-caret">' + (open ? '▾' : '▸') + '</span></div>';
  }

  function renderTabbar() {
    $('#tabbar').innerHTML = TABS.map((t) =>
      '<button class="tab-item ' + (state.tab === t.id ? 'active' : '') + '" data-tab="' + t.id + '">' +
      svg(t.icon) + '<span>' + t.label + '</span></button>'
    ).join('');
  }

  const SUBPAGES = {
    resources: ['配置资源', '基础与进阶配置资源'],
    extend: ['扩展', '脚本与附加规则'],
    'res-rules': ['附加规则', '插入到当前配置的规则列表'],
    'res-scripts': ['配置脚本', '用 JS 函数改写配置'],
    'res-globalrules': ['编辑全局规则', '控制当前配置启用的全局附加规则'],
    'res-proxies': ['代理', '自定义节点与代理组'],
    'res-providers': ['规则集', '自定义 rule-providers'],
    'res-filters': ['筛选', '代理列表快捷筛选标签'],
    'res-icons': ['图标集', '给代理节点匹配图标'],
  };

  // 顶部副标题跟随当前选中的内核变化，不再固定写死为 alpha-smart。
  function coreStatusText(ov) {
    ov = ov || {};
    const core = ov.core || {};
    const raw = String(ov.version || '').trim();
    let name = core.builtin ? 'alpha-smart 内核'
      : core.name ? String(core.name)
      : (core.id && core.id !== 'builtin' ? '外部内核' : 'alpha-smart 内核');
    if (/Dance RS/i.test(name)) name = 'Dance RS';
    else if (/Clash RS/i.test(name)) name = 'Clash RS';
    let ver = raw.replace(/^alpha-smart-/, '').replace(/^(dance-rs|clash-rs|Mihomo Meta|mihomo)\s+/i, '').trim();
    return ver && ver !== '—' ? name + ' ' + ver : name;
  }

  function headerSubText() { return ''; }

  function updateHeaderSub() {
    const sub = headerSubText();
    const p = document.querySelector('#pageHead .page-sub');
    if (sub !== null && p && p.textContent !== sub) p.textContent = sub;
  }

  function renderHeader() {
    if (state.subpage) {
      const sub = SUBPAGES[state.subpage] || ['', ''];
      let subTitle = sub[1];
      if (state.subpage === 'resources' && state.resProfile) subTitle = '当前配置 · ' + state.resProfile;
      if (state.subpage === 'extend' && state.resProfile) subTitle = '配置 · ' + state.resProfile;
      $('#pageHead').innerHTML =
        '<div class="head-with-back">' +
          '<button class="round-btn" data-head="back" title="返回">' + svg('back') + '</button>' +
          '<div><h1 class="page-title small">' + sub[0] + '</h1><p class="page-sub">' + esc(subTitle) + '</p></div>' +
        '</div>';
      return;
    }
    const APP_TITLE = 'Mihomo Proxy';
    const APP_LOGO = 'data:image/jpeg;base64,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';
    const titles = { home: APP_TITLE, proxies: '代理', profiles: '订阅', tools: '设置', unicom: '流量监控' };
    let actions = '';
    if (state.tab === 'profiles') {
      actions += '<button class="round-btn" data-head="addprofile" title="导入订阅">' + svg('plus') + '</button>';
      actions += '<button class="round-btn" data-head="resources" title="配置资源">' + svg('resource') + '</button>';
    }
    if (state.tab === 'home') {
      actions += '<button class="round-btn' + (state.homeEdit ? ' active' : '') + '" data-head="layout" title="' + (state.homeEdit ? '完成编辑' : '编辑首页布局') + '">' + (state.homeEdit ? svg('check') : svg('tune')) + '</button>';
    }
    if (state.tab === 'proxies') {
      actions += '<button class="round-btn" data-head="custom" title="自定义">' + svg('tune') + '</button>';
    }
    if (state.tab === 'tools') {
      actions += '<button class="round-btn" data-head="theme" title="切换深浅色">' + svg('moon') + '</button>';
    }
    $('#pageHead').innerHTML =
      '<div class="bb-title-wrap">' + (state.tab === 'home' ? '<img class="ag-logo" src="' + APP_LOGO + '" alt="">' : '') + '<h1 class="page-title' + (state.tab === 'home' ? ' bb-pkg' : '') + '">' + (titles[state.tab] || APP_TITLE) + '</h1>' +
      (state.tab === 'home' ? '<span class="bb-badge">PRE</span>' : '') + '</div>' +
      '<div class="head-actions">' + actions + '</div>';
  }

  function tunStackCard() {
    const cur = state.tunStack || 'gvisor';
    return '<div class="tun-stack">' +
      '<div class="tun-stack-head"><h4>TUN 栈</h4>' +
      '<span class="pill blue">' + (cur === 'mips' ? 'Mips' : 'gVisor') + '</span></div>' +
      '<p class="tun-stack-note">gVisor 兼容稳定；Mips 是内核默认的高性能栈，内存占用更低、吞吐更高。切换后会自动重启内核生效。</p>' +
      '<div class="segmented pill-seg">' +
      '<button data-tun-stack="gvisor" class="' + (cur === 'gvisor' ? 'active' : '') + '">gVisor</button>' +
      '<button data-tun-stack="mips" class="' + (cur === 'mips' ? 'active' : '') + '">Mips</button>' +
      '</div></div>';
  }

  function sRow(icon, color, name, desc, right) {
    return '<div class="s-row"><span class="s-ic" style="background:' + color + '">' + icon + '</span>' +
      '<span class="s-main"><span class="s-name">' + name + '</span>' +
      (desc ? '<span class="s-desc">' + desc + '</span>' : '') + '</span>' +
      '<span class="s-right">' + (right || '') + '</span></div>';
  }

  function sRow(icon, color, name, desc, right) {
    return '<div class="s-row"><span class="s-ic" style="background:' + color + '">' + icon + '</span>' +
      '<span class="s-main"><span class="s-name">' + name + '</span>' +
      (desc ? '<span class="s-desc">' + desc + '</span>' : '') + '</span>' +
      '<span class="s-right">' + (right || '') + '</span></div>';
  }

  function moreHtml() {
    const acc = state.homeAcc;
    return '<div class="mk-sec">更多</div>' +

      '<div class="s-sec"><div class="s-sec-t">快捷</div><div class="s-group">' +
        '<div class="s-row" data-quick="restart"><span class="s-ic" style="background:#ff9500">↻</span><span class="s-main"><span class="s-name">重启内核</span></span><span class="s-chev">›</span></div>' +
        '<div class="s-row" data-quick="validate"><span class="s-ic" style="background:#5856d6">✓</span><span class="s-main"><span class="s-name">校验配置</span></span><span class="s-chev">›</span></div>' +
        '<div class="s-row" data-quick="refresh-sub"><span class="s-ic" style="background:#007aff">↓</span><span class="s-main"><span class="s-name">更新订阅</span></span><span class="s-chev">›</span></div>' +
        '<div class="s-row" id="coreSwitchBtn"><span class="s-ic" style="background:#34c759">▣</span><span class="s-main"><span class="s-name">内核管理</span><span class="s-desc">导入 / 切换 mihomo 内核</span></span><span class="s-chev">›</span></div>' +
      '</div></div>' +
      '<div class="s-sec"><div class="s-sec-t">会话</div>' +
      '<div class="s-group" style="margin-top:12px">' +
        '<div class="s-row" id="connToggle"><span class="s-ic" style="background:#ff9500">▤</span>' +
          '<span class="s-main"><span class="s-name">实时会话</span><span class="s-desc">累计流量 <span id="tileTotal">0 B</span></span></span>' +
          '<span class="s-val">连接 <span id="tileConns">0</span></span><span class="s-chev">' + (acc.conns ? '▾' : '›') + '</span></div>' +
        (acc.conns ?
          '<div class="traffic-conns s-conns"><div class="card-note" id="sessionNote">当前配置：—</div>' +
          '<div id="homeConns" class="home-conns"><div class="empty">正在读取会话…</div></div>' +
          '<div class="acc-actions"><button class="btn sm" id="homeConnsAll">' + (state.homeConnsAll ? '收起' : '查看全部') + '</button></div></div>' : '') +
      '</div></div>' +


      '<div class="s-sec"><div class="s-sec-t s-log-toggle" id="homeLogToggle"><span><span class="s-ic" style="background:#8e8e93;display:inline-flex;vertical-align:-8px;margin-right:10px">≡</span>mihomo 输出</span> <span class="acc-caret">' + (state.homeLogOpen === false ? '▸' : '▾') + '</span></div>' +
        (state.homeLogOpen === false ? '' : '<div class="s-group s-logcard">' +
        '<div class="log-head"><span></span><span class="log-acts">' +
          '<button class="btn sm" id="homeLogCopy">复制</button>' +
          '<button class="btn sm" id="homeLogPause">' + (state.homeLogPaused ? '继续' : '暂停') + '</button>' +
          '<button class="btn sm" id="homeLogClear">清空</button>' +
        '</span></div>' +
        '<div class="home-logs" id="homeLogs"><div class="empty">暂无日志</div></div>' +
      '</div>') + '</div>' +
    '</div>';;
  }

  const HOME_CARDS = ['quota', 'host', 'mem', 'conns'];

  function homeOrderList() {
    const out = [];
    (Array.isArray(state.homeOrder) ? state.homeOrder : []).forEach((id) => {
      if (HOME_CARDS.indexOf(id) >= 0 && out.indexOf(id) < 0) out.push(id);
    });
    HOME_CARDS.forEach((id) => { if (out.indexOf(id) < 0) out.push(id); });
    return out;
  }

  function saveHomeLayout() {
    const grid = document.querySelector('.bb-grid');
    if (!grid) return;
    const ids = Array.from(grid.querySelectorAll(':scope > [data-home-card]')).map((n) => n.dataset.homeCard);
    if (!ids.length) return;
    state.homeOrder = ids;
    try { localStorage.setItem('mihomo-home-order', JSON.stringify(ids)); } catch (e) { /* ignore */ }
  }

  function toggleHomeEdit() {
    if (state.homeEdit) {
      saveHomeLayout();
      state.homeEdit = false;
      toast('首页布局已保存');
    } else {
      state.homeEdit = true;
    }
    render();
  }

  function resetHomeLayout() {
    state.homeOrder = HOME_CARDS.slice();
    try { localStorage.removeItem('mihomo-home-order'); } catch (e) { /* ignore */ }
    state.homeEdit = false;
    render();
    toast('已恢复默认布局');
  }

  function renderHome() {
    const ov = state.overview || {};
    const cfg = ov.configs || {};
    const mode = cfg.mode || 'rule';
    const acc = state.homeAcc;
    const tun = cfg.tun && typeof cfg.tun === 'object' ? cfg.tun : {};
    const stackLabel = state.tunStack ? (state.tunStack === 'mips' ? 'Mips' : 'gVisor') : (tun.stack || 'TUN');
    const mem = ov.running ? (ov.mem_mib || 0) + ' MB' : '—';
    const shortcuts = [
      ['unicom', '流量监控', 'globe', 'c-blue'],
      ['core', '内核管理', 'chip', 'c-purple'],
      ['warnings', '配置校验', 'check', 'c-green'],
      ['logs', '日志', 'rules', 'c-amber'],
    ];
    const shortcutBtn = (it) => {
      const attr = it[0] === 'unicom' ? 'data-go="unicom"' : it[0] === 'core' ? 'id="coreSwitchBtn"' : it[0] === 'warnings' ? 'id="homeWarningsShortcut"' : 'id="toolLogBtn"';
      return '<button class="bb-shortcut" ' + attr + '>' +
        '<span class="bb-s-ic ' + it[3] + '">' + svg(it[2]) + '</span><b>' + it[1] + '</b></button>';
    };
    return '<div class="bb-dash' + (state.homeEdit ? ' home-edit' : '') + '">' +
      (state.homeEdit ?
        '<div class="home-edit-bar"><span>按住卡片拖动调整顺序</span>' +
        '<button class="btn sm" id="homeLayoutReset">恢复默认</button></div>' : '') +
      '<section class="ag-hero">' +
        '<div class="ag-globe-wrap"><canvas id="agGlobe" width="660" height="520"></canvas>' +
        '<button class="ag-power" id="agPower" title="启动/停止内核">' + svg('power') + '</button></div>' +
        '<button class="ag-netcheck" id="refreshNet"><span class="ag-ncdot"></span>网络检测<span class="ag-nchev">›</span></button>' +
        '<div class="ag-dual"><span>国内 <b id="egressDirect">—</b></span><span class="ag-sep"></span><span>国外 <b id="egressProxied">—</b></span></div>' +
      '</section>' +
      '<section class="bb-card bb-mode-card">' +
        '<div class="bb-card-head">' +
          '<span class="bb-ic">' + svg('updown') + '</span>' +
          '<span class="bb-card-title">运行模式</span>' +
          '<span class="bb-flex"></span>' +
          '<span class="bb-chip" id="tunChip">' + (tun.enable ? 'TUN' : 'TUN 关') + '</span>' +
          '<span class="bb-chip accent" id="modeChip">' + modeLabel(mode) + '</span>' +
        '</div>' +
        '<div class="bb-seg" id="modeSeg">' +
          [['rule', '规则'], ['global', '全局'], ['direct', '直连']].map((m) =>
            '<button data-mode="' + m[0] + '" class="' + (mode === m[0] ? 'on' : '') + '">' + m[1] + '</button>').join('') +
        '</div>' +
        '<div class="bb-mode-foot">' +
          '<span class="bb-status" id="coreStatusPill"><i></i><span id="coreStatusText">连接中</span></span>' +
          '<span class="bb-note" id="coreChipText">—</span>' +
          '<span class="bb-flex"></span>' +
          '<button class="bb-icon-btn" data-quick="restart" title="重启内核">' + svg('refresh') + '</button>' +
          '<button class="bb-pill-btn" id="coreToggle">停止</button>' +
        '</div>' +
      '</section>' +

      (() => {
        const cards = {
          quota:
            '<section class="bb-card bb-mini bb-clickable" id="homeQuotaCard" data-home-card="quota" role="button">' +
              '<div class="bb-card-head"><span class="bb-ic">' + svg('updown') + '</span><span class="bb-card-title">通用流量</span>' +
                '<span class="bb-flex"></span><span class="bb-chev">›</span></div>' +
              '<div class="bb-big" id="homeQuotaUsed">—</div>' +
              '<div class="bb-sub bb-ellipsis" id="homeQuotaSub">套餐流量</div>' +
            '</section>',
          host:
            '<section class="bb-card bb-mini bb-clickable bb-host-card" id="homeHostCard" data-home-card="host" role="button">' +
              '<div class="bb-card-head"><span class="bb-ic">' + svg('globe') + '</span><span class="bb-card-title">自定义 Host</span></div>' +
              '<div class="home-host-line">' +
                '<span class="host-ic">' + svg('bolt') + '</span>' +
                '<span class="home-host-state" id="homeHostState">普通模式</span>' +
                '<button class="host-switch" id="homeHostSwitch" role="switch" aria-checked="false" aria-label="切换自定义 Host"><i></i></button>' +
              '</div>' +
              '<button class="host-pill" id="homeHostPill"><span class="host-pill-txt">Host: <span id="homeHostVal">未设置</span></span><span class="host-gear">⚙</span></button>' +
            '</section>',
          speed:
            '<section class="bb-card bb-stat bb-speed-card bb-wide" data-home-card="speed">' +
              '<div class="bb-card-head"><span class="bb-ic">' + svg('bolt') + '</span><span class="bb-card-title">网络速度</span></div>' +
              '<div class="bb-speed-lines">' +
                '<div class="bb-speed-line"><span class="bb-arrow down">↓</span><b id="tileDownSpeed">0</b><small id="tileDownUnit">B/s</small></div>' +
                '<div class="bb-speed-line"><span class="bb-arrow up">↑</span><b id="tileUpSpeed">0</b><small id="tileUpUnit">B/s</small></div>' +
              '</div>' +
              '<canvas id="spark" class="bb-spark"></canvas>' +
            '</section>',
          mem:
            '<section class="bb-card bb-mini" data-home-card="mem">' +
              '<div class="bb-card-head"><span class="bb-ic">' + svg('chip') + '</span><span class="bb-card-title">内存信息</span></div>' +
              '<div class="bb-big" id="tileMem">' + esc(mem) + '</div>' +
              '<div class="bb-sub">CPU <span id="tileCpu">—</span> · PID <span id="tilePid">—</span></div>' +
            '</section>',
          conns:
            '<section class="bb-card bb-mini bb-clickable" id="activeConnsCard" data-home-card="conns" role="button">' +
              '<div class="bb-card-head"><span class="bb-ic">' + svg('globe') + '</span><span class="bb-card-title">活跃连接</span>' +
                '<span class="bb-flex"></span><span class="bb-chev">›</span></div>' +
              '<div class="bb-big" id="tileConns">0</div>' +
              '<div class="bb-sub bb-ellipsis" id="heroNodeLine">—</div>' +
            '</section>',
          egress:
            '<section class="bb-card bb-mini" data-home-card="egress">' +
              '<div class="bb-card-head"><span class="bb-ic">' + svg('eyeoff') + '</span><span class="bb-card-title">网络检测</span>' +
                '<span class="bb-flex"></span><button class="bb-tiny-btn" id="refreshNet" title="刷新出口">' + svg('refresh') + '</button></div>' +
              '<div class="bb-eg"><span>直连</span><b id="egressDirect">—</b></div>' +
              '<div class="bb-eg"><span>代理</span><b id="egressProxied">—</b></div>' +
            '</section>',
          uptime:
            '<section class="bb-card bb-mini bb-uptime-card" data-home-card="uptime">' +
              '<div class="bb-card-head"><span class="bb-ic">' + svg('power') + '</span><span class="bb-card-title">启动时间</span></div>' +
              '<div class="bb-big" id="tileUptime">—</div>' +
              '<div class="bb-sub"><span class="bb-chip sm" id="tileModeChip">' + modeLabel(mode) + '</span> <span class="bb-chip sm" id="tileStack">' + esc(String(stackLabel).toUpperCase()) + '</span></div>' +
            '</section>',
        };
        return '<div class="bb-grid' + (state.homeEdit ? ' home-edit' : '') + '">' +
          homeOrderList().map((id) => cards[id]).join('') +
          '</div>';
      })() +

      '<div class="bb-sec-title">快捷入口</div>' +
      '<div class="bb-shortcuts">' + shortcuts.map(shortcutBtn).join('') + '</div>' +
    '</div>';
  }

  function el(id) { return document.getElementById(id); }

  function currentNodeName() {
    const data = state.proxies;
    if (data && data.proxies) {
      const groups = Object.values(data.proxies)
        .filter((g) => g && Array.isArray(g.all) && g.all.length && g.now);
      const sel = groups.find((g) => g.type === 'Selector') || groups[0];
      if (sel) return sel.now;
    }
    const ov = state.overview || {};
    return ov.active || '未选择';
  }


  let globeRot = -105;
  function drawGlobe() {
    const cv = el('agGlobe');
    if (!cv || !cv.getContext) return;
    const ctx = cv.getContext('2d');
    const W = cv.width, H = cv.height, cx = W / 2, cy = H / 2, R = 210;
    const dark = document.documentElement.dataset.theme === 'dark';
    ctx.clearRect(0, 0, W, H);
    const g = ctx.createRadialGradient(cx - 60, cy - 70, 40, cx, cy, R);
    g.addColorStop(0, dark ? '#2b4a3e' : '#cfe8d8');
    g.addColorStop(1, dark ? '#12241c' : '#8fc7a8');
    ctx.beginPath(); ctx.arc(cx, cy, R, 0, 7); ctx.fillStyle = g; ctx.fill();
    globeRot += 0.15;
    const pts = [];
    for (let lat = -60; lat <= 75; lat += 7.5) {
      for (let lon = -180; lon < 180; lon += 7.5) {
        const la = lat * Math.PI / 180, lo = (lon + globeRot) * Math.PI / 180;
        const x = Math.cos(la) * Math.sin(lo), y = Math.sin(la), z = Math.cos(la) * Math.cos(lo);
        if (z > 0.12) pts.push([cx + x * R, cy - y * R, z]);
      }
    }
    ctx.fillStyle = dark ? 'rgba(160,220,190,.55)' : 'rgba(30,110,70,.45)';
    pts.forEach((pt) => { ctx.beginPath(); ctx.arc(pt[0], pt[1], 2.1, 0, 7); ctx.fill(); });
    const proj = (lat, lon) => {
      const la = lat * Math.PI / 180, lo = (lon + globeRot) * Math.PI / 180;
      return [cx + Math.cos(la) * Math.sin(lo) * R, cy - Math.sin(la) * R, Math.cos(la) * Math.cos(lo)];
    };
    const home = proj(32, 118.8), node = proj(22.3, 114.2);
    const targets = [[35.7, 139.7], [1.35, 103.8], [34, -118.2], [50.1, 8.7], [-33.9, 151.2]];
    ctx.strokeStyle = 'rgba(110,190,255,.85)'; ctx.lineWidth = 2.4;
    const arc = (a, b) => {
      if (a[2] < 0 || b[2] < 0) return;
      const mx = (a[0] + b[0]) / 2, my = (a[1] + b[1]) / 2 - 70;
      ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.quadraticCurveTo(mx, my, b[0], b[1]); ctx.stroke();
    };
    arc(home, node);
    targets.forEach((t) => arc(node, proj(t[0], t[1])));
    [[home, '#fff'], [node, '#7dd3fc']].forEach((m) => {
      if (m[0][2] < 0) return;
      ctx.beginPath(); ctx.arc(m[0][0], m[0][1], 6, 0, 7); ctx.fillStyle = m[1]; ctx.fill();
      ctx.beginPath(); ctx.arc(m[0][0], m[0][1], 11, 0, 7); ctx.strokeStyle = m[1]; ctx.lineWidth = 2; ctx.stroke();
    });
  }

  function drawSpark() {
    const cv = el('spark');
    if (!cv || !cv.getContext) return;
    const w = cv.width = (cv.offsetWidth || 300) * 2;
    const h = cv.height = 96;
    let ctx = null;
    try { ctx = cv.getContext('2d'); } catch (e) { return; }
    if (!ctx) return;
    const data = state.speedHist.length > 1 ? state.speedHist : [0, 0];
    const max = Math.max.apply(null, data.concat([1024]));
    const css = getComputedStyle(document.documentElement);
    const primary = (css.getPropertyValue('--blue') || '#00897b').trim();
    ctx.clearRect(0, 0, w, h);
    ctx.beginPath();
    data.forEach((v, i) => {
      const x = i / (data.length - 1) * w;
      const y = h - (v / max) * h * 0.8 - 6;
      if (i) ctx.lineTo(x, y); else ctx.moveTo(x, y);
    });
    ctx.strokeStyle = primary;
    ctx.lineWidth = 3.4;
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';
    ctx.stroke();
    ctx.lineTo(w, h);
    ctx.lineTo(0, h);
    ctx.closePath();
    const g = ctx.createLinearGradient(0, 0, 0, h);
    g.addColorStop(0, withAlpha(primary, .26));
    g.addColorStop(1, withAlpha(primary, 0));
    ctx.fillStyle = g;
    ctx.fill();
  }

  function splitSpeed(n) {
    const text = fmtBytes(n);
    const parts = text.split(' ');
    return { num: parts[0], unit: (parts[1] || 'B') + '/s' };
  }

  function updateHome() {
    const ov = state.overview;
    if (!ov || state.tab !== 'home') return;
    const running = !!ov.running;
    const cfg = ov.configs || {};
    const set = (id, text) => { const n = el(id); if (n) n.textContent = text; };
    const pill = el('coreStatusPill');
    if (pill) pill.classList.toggle('off', !running);
    set('coreStatusText', running ? '运行中' : '已停止');
    set('coreChipText', coreStatusText(ov));
    const toggle = el('coreToggle');
    if (toggle) { toggle.textContent = running ? '停止' : '启动'; toggle.classList.toggle('off', !running); }
    set('tilePid', String(ov.pid || '—'));
    set('tileCpu', running ? (ov.cpu || 0).toFixed(1) + '%' : '—');
    set('tileMem', running ? (ov.mem_mib || 0) + ' MB' : '—');
    set('tileUptime', fmtUptime(ov.uptime));
    set('tilePort', String(cfg['mixed-port'] || cfg.port || '—'));
    const tun = cfg.tun && typeof cfg.tun === 'object' ? cfg.tun : {};
    const stack = state.tunStack ? (state.tunStack === 'mips' ? 'Mips' : 'gVisor') : (tun.stack || 'TUN');
    set('tileStack', String(stack).toUpperCase());
    set('tileModeChip', modeLabel(cfg.mode || 'rule'));
    set('modeChip', modeLabel(cfg.mode || 'rule'));
    const tunChip = el('tunChip'); if (tunChip) tunChip.textContent = tun.enable ? 'TUN' : 'TUN 关';
    set('heroNodeLine', currentNodeName());
    const ds = splitSpeed(state.speeds.down);
    const us = splitSpeed(state.speeds.up);
    set('tileDownSpeed', ds.num); set('tileDownUnit', ds.unit);
    set('tileUpSpeed', us.num); set('tileUpUnit', us.unit);
    const total = (ov.downloadTotal || 0) + (ov.uploadTotal || 0);
    set('tileTotal', fmtBytes(total));
    set('tileDownTotal', fmtBytes(ov.downloadTotal));
    set('tileUpTotal', fmtBytes(ov.uploadTotal));
    set('tileConns', String(ov.connections || 0));
    set('tileConns2', String(ov.connections || 0));
    set('sessionNote', '当前配置：' + (ov.active || '—'));
    const ring = el('trafficRing');
    if (ring) {
      const down = ov.downloadTotal || 0;
      const pct = total > 0 ? Math.max(6, Math.min(94, Math.round(down / total * 100))) : 50;
      ring.style.setProperty('--p', pct + '%');
    }
    set('trafficRingText', fmtBytes(total));
    $$('#modeSeg button').forEach((b) => b.classList.toggle('on', b.dataset.mode === (cfg.mode || 'rule')));
    drawSpark();
    drawGlobe();
  }

  // 首页「活跃连接」卡片点击后，在底部弹层里展示实时会话列表。
  function openConnsModal() {
    openModal('活跃连接',
      '<div class="bb-note" id="sessionNote">当前配置：—</div>' +
      '<div id="homeConns" class="home-conns"><div class="empty">正在读取会话…</div></div>' +
      '<div class="bb-btn-row"><button class="bb-pill-btn sm" id="homeConnsAll">' + (state.homeConnsAll ? '收起' : '查看全部') + '</button></div>'
    );
    loadHomeConns();
  }

  async function loadHomeConns() {
    if (state.tab !== 'home' && state.tab !== 'tools') return;
    const box = el('homeConns');
    if (!box) return;
    try {
      const data = await api('/api/mihomo/connections');
      const list = ((data && data.connections) || []).slice()
        .sort((a, b) => (b.download || 0) - (a.download || 0));
      if (el('tileConns')) el('tileConns').textContent = String(list.length);
      if (el('tileConns2')) el('tileConns2').textContent = String(list.length);
      if (!list.length) { box.innerHTML = '<div class="empty">当前没有活动连接</div>'; return; }
      const shown = state.homeConnsAll ? list : list.slice(0, 8);
      box.innerHTML = shown.map((c) => {
        const meta = c.metadata || {};
        const host = (meta.host || meta.destinationIP || '—') + (meta.destinationPort ? ':' + meta.destinationPort : '');
        const chain = (c.chains || []).slice().reverse().join(' › ');
        let html = '<div class="home-conn" data-home-conn="' + esc(c.id) + '">' +
          '<div class="home-conn-main"><div class="conn-host">' + esc(host) + '</div>' +
          '<div class="conn-sub"><span class="pill blue">' + esc(meta.network || 'tcp') + '</span>' +
          '<span>' + esc(c.rule || '') + (c.rulePayload ? ' ' + esc(c.rulePayload) : '') + '</span>' +
          (meta.dnsMode ? '<span>DNS ' + esc(meta.dnsMode) + '</span>' : '') + '</div>' +
          (chain ? '<div class="conn-chain">' + esc(chain) + '</div>' : '') + '</div>' +
          '<div class="home-conn-traffic">↓' + fmtBytes(c.download) + '<br>↑' + fmtBytes(c.upload) + '</div></div>';
        if (state.expandedConn === c.id) {
          const rows = [
            ['链接', host],
            ['域名', meta.host || '—'],
            ['目标 IP', (meta.destinationIP || '—') + (meta.destinationPort ? ':' + meta.destinationPort : '')],
            ['远程目标', meta.remoteDestination || '—'],
            ['来源', (meta.sourceIP || '—') + (meta.sourcePort ? ':' + meta.sourcePort : '')],
            ['入站', [meta.inboundName, meta.type].filter(Boolean).join(' · ') || '—'],
            ['DNS 模式', meta.dnsMode || '—'],
            ['嗅探域名', meta.sniffHost || '—'],
            ['进程', meta.process || meta.processPath || '—'],
            ['规则', (c.rule || '—') + (c.rulePayload ? ' ' + c.rulePayload : '')],
            ['链路', chain || '—'],
            ['流量', '↓' + fmtBytes(c.download) + ' ↑' + fmtBytes(c.upload)],
            ['开始', c.start ? new Date(c.start).toLocaleString() : '—'],
          ];
          html += '<div class="conn-detail">' + rows.map((r) =>
            '<div class="tool-row"><span class="k">' + r[0] + '</span>' +
            '<span class="mono" style="word-break:break-all;text-align:right">' + esc(String(r[1])) + '</span></div>'
          ).join('') +
          '<div class="row gap-10 mt-14">' +
          '<button class="btn sm" data-conn-copy="' + esc(host) + '">复制链接</button>' +
          '<button class="btn sm danger" data-conn-close="' + esc(c.id) + '">关闭此会话</button>' +
          '</div></div>';
        }
        return html;
      }).join('') + (!state.homeConnsAll && list.length > 8 ? '<div class="card-note">还有 ' + (list.length - 8) + ' 个，点「查看全部」</div>' : '');
    } catch (e) {
      box.innerHTML = '<div class="empty">会话读取失败</div>';
    }
  }

  function updateSpeeds(ov) {
    const total = (ov.downloadTotal || 0) + (ov.uploadTotal || 0);
    const now = Date.now();
    if (state.speeds.last) {
      const dt = (now - state.speeds.last.time) / 1000;
      if (dt > 0.2) {
        state.speeds.down = Math.max(0, (ov.downloadTotal - state.speeds.last.down) / dt);
        state.speeds.up = Math.max(0, (ov.uploadTotal - state.speeds.last.up) / dt);
        state.speeds.last = { time: now, down: ov.downloadTotal || 0, up: ov.uploadTotal || 0, total: total };
      }
    } else {
      state.speeds.last = { time: now, down: ov.downloadTotal || 0, up: ov.uploadTotal || 0, total: total };
    }
    state.speedHist.push(state.speeds.down + state.speeds.up);
    if (state.speedHist.length > 48) state.speedHist = state.speedHist.slice(-48);
  }

  let overviewBusy = false;
  async function refreshOverview() {
    if (overviewBusy) return;
    overviewBusy = true;
    try {
      const ov = await api('/api/overview');
      updateSpeeds(ov);
      state.overview = ov;
      updateHeaderSub();
      if (!state.memLoaded) { state.memLoaded = true; api('/api/memory-mode').then((ms) => { state.memMode = ms && ms.mode ? ms.mode : null; if (state.tab === 'home') render(); }).catch(() => {}); }
      if (state.tab === 'home') {
        updateHome();
        renderHeader();
      }
    } catch (e) {
      // 忽略轮询中的临时错误
    } finally {
      overviewBusy = false;
    }
  }

  function renderEgress() {
    if (state.tab !== 'home') return;
    const data = state.egress;
    const direct = el('egressDirect');
    const proxied = el('egressProxied');
    if (!direct || !proxied) return;
    if (!data) {
      direct.textContent = state.egressHidden ? '已隐藏' : '正在获取…';
      proxied.textContent = state.egressHidden ? '已隐藏' : '正在获取…';
      return;
    }
    const fill = (node, item) => {
      if (!item) { node.textContent = '未获取到出口信息'; return; }
      const ip = state.egressHidden ? '***.***.***.***' : (item.ip || '—');
      node.textContent = (item.label || '未知位置') + ' (' + ip + ')';
      node.title = node.textContent;
    };
    fill(direct, data.direct);
    fill(proxied, data.proxied);
  }

  function fmtDate(ts) {
    const d = new Date(ts * 1000);
    if (isNaN(d.getTime())) return '—';
    const pad = (n) => String(n).padStart(2, '0');
    return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
  }

  function updateQuota() {
    if (state.tab !== 'home' && state.tab !== 'tools') return;
    updateHomeQuota();
    updateHomeHost();
    const q = state.quota;
    const summary = el('quotaSummary');
    if (summary) {
      summary.textContent = q && q.available && q.total
        ? fmtBytes(q.used) + ' / ' + fmtBytes(q.total) : '—';
    }
    const text = el('quotaText');
    if (!text) return;
    if (!q) { text.textContent = '—'; return; }
    if (!q.available || !q.total) {
      text.textContent = '—';
      el('quotaTotal').textContent = '';
      el('quotaBar').style.width = '0%';
      el('quotaLeft').textContent = '未获取到配额';
      el('quotaExpire').textContent = '';
      el('quotaNote').textContent = q.source_url
        ? '点右上角刷新可从订阅读取流量信息，或点编辑手动设置配额'
        : '当前配置没有订阅链接，可手动设置配额，或导入带 subscription-userinfo 的订阅';
      return;
    }
    const pct = Math.min(100, Math.max(0, q.used / q.total * 100));
    text.textContent = fmtBytes(q.used);
    el('quotaTotal').textContent = '/ ' + fmtBytes(q.total);
    const bar = el('quotaBar');
    bar.style.width = pct.toFixed(1) + '%';
    bar.classList.toggle('warn', pct >= 85);
    const remain = Math.max(0, q.total - q.used);
    el('quotaLeft').textContent = '已用 ' + pct.toFixed(1) + '% · 剩余 ' + fmtBytes(remain);
    el('quotaExpire').textContent = q.expire ? '到期 ' + fmtDate(q.expire) : '';
    const labels = { manual: '手动设置', subscription: '订阅流量信息', provider: '内核 Provider' };
    el('quotaNote').textContent = '来源：' + (labels[q.from] || '未知') + (q.updated_at ? ' · 更新于 ' + q.updated_at : '');
  }

  function updateHomeQuota() {
    const usedEl = el('homeQuotaUsed');
    if (!usedEl) return;
    const sub = el('homeQuotaSub');
    const q = state.quota;
    if (!q || !q.available || !q.total) {
      usedEl.textContent = '—';
      if (sub) sub.textContent = q && q.source_url ? '未获取到配额' : '未设置配额';
      return;
    }
    const pct = Math.min(100, Math.max(0, q.used / q.total * 100));
    const remain = Math.max(0, q.total - q.used);
    usedEl.textContent = fmtBytes(q.used);
    if (sub) sub.textContent = '/ ' + fmtBytes(q.total) + ' · 剩 ' + fmtBytes(remain);
  }

  function updateHomeHost() {
    const stEl = el('homeHostState');
    if (!stEl) return;
    const h = state.hostOverride || {};
    const cur = h.host || '';
    const on = !!(h.enabled && cur);
    stEl.textContent = on ? '自定义 Host' : '普通模式';
    const sw = el('homeHostSwitch');
    if (sw) {
      sw.classList.toggle('on', on);
      sw.setAttribute('aria-checked', on ? 'true' : 'false');
    }
    const val = el('homeHostVal');
    if (val) {
      val.textContent = cur || '未设置';
      val.classList.toggle('on', on);
    }
  }
  function loadHostOverride() {
    if (state.hostLoaded) return Promise.resolve(state.hostOverride);
    state.hostLoaded = true;
    return api('/api/host-override').then((d) => {
      state.hostOverride = d;
      updateHomeHost();
      return d;
    }).catch(() => state.hostOverride);
  }

  async function loadQuota(force) {
    if (state.quotaLoading) return;
    state.quotaLoading = true;
    const btn = el('quotaRefresh');
    if (btn) btn.classList.add('spin');
    try {
      if (force) await api('/api/quota/refresh', { method: 'POST' });
      state.quota = await api('/api/quota');
      updateQuota();
    } catch (e) {
      if (force) toast(e.message);
      try { state.quota = await api('/api/quota'); updateQuota(); } catch (err) { /* 忽略 */ }
    } finally {
      state.quotaLoading = false;
      if (btn) btn.classList.remove('spin');
    }
  }

  async function loadEgress(force) {
    if (state.egressLoading) return;
    state.egressLoading = true;
    const btn = el('refreshNet');
    if (btn) btn.classList.add('spin');
    try {
      const data = await api('/api/egress' + (force ? '?refresh=1' : ''));
      state.egress = data;
      renderEgress();
    } catch (e) {
      renderEgress();
    } finally {
      state.egressLoading = false;
      if (btn) btn.classList.remove('spin');
    }
  }

  function iconForNode(name) {
    const sets = (state.proxyRes && state.proxyRes.icon_sets) || [];
    if (!sets.length) return '';
    if (Object.prototype.hasOwnProperty.call(state.iconCache, name)) return state.iconCache[name];
    const compact = (v) => String(v || '').toLowerCase().replace(/[^a-z0-9]/g, '');
    const target = compact(name);
    let best = '';
    let bestLen = 0;
    if (target) {
      for (const set of sets) {
        for (const ic of (set.icons || [])) {
          const key = compact(ic.name);
          if (!key || !/^https?:\/\//.test(ic.url || '')) continue;
          if (key === target) { best = ic.url; bestLen = 999; break; }
          if (key.length >= 2 && target.indexOf(key) >= 0 && key.length > bestLen) { best = ic.url; bestLen = key.length; }
          else if (target.length >= 2 && key.indexOf(target) >= 0 && target.length > bestLen) { best = ic.url; bestLen = target.length; }
        }
        if (bestLen === 999) break;
      }
    }
    state.iconCache[name] = best;
    return best;
  }

  async function loadProxyRes() {
    try {
      const data = await api('/api/resources');
      state.proxyRes = data.resources || {};
    } catch (e) {
      state.proxyRes = { filters: [], icon_sets: [] };
    }
    state.iconCache = {};
    if (state.tab === 'proxies' && !state.subpage) renderProxies();
  }

  function saveUnfold() {
    try {
      localStorage.setItem('mihomo-unfold', JSON.stringify(Array.from(state.unfold)));
    } catch (e) { /* ignore */ }
  }

  function latencyPillHtml(lat) {
    if (typeof lat !== 'number') return '';
    if (lat === -1) return '<span class="pill">测试中</span>';
    if (lat === 0) return '<span class="pill red">超时</span>';
    if (lat < 200) return '<span class="pill green">' + lat + ' ms</span>';
    if (lat < 500) return '<span class="pill amber">' + lat + ' ms</span>';
    return '<span class="pill red">' + lat + ' ms</span>';
  }

  // 测速过程中只更新对应节点的延迟标签，避免整页 innerHTML 重建造成闪屏。
  function updateLatencyCell(node, delay) {
    const view = el('view');
    if (!view || state.tab !== 'proxies' || state.subpage) return;
    const nowText = typeof delay === 'number' && delay > 0 ? ' · ' + delay + 'ms' : '';
    view.querySelectorAll('[data-latency-now]').forEach((sp) => {
      if (sp.dataset.latencyNow === node) sp.textContent = nowText;
    });
    view.querySelectorAll('[data-latency-node]').forEach((host) => {
      if (host.dataset.latencyNode !== node) return;
      const pill = host.querySelector('[data-latency-pill]');
      if (pill) pill.innerHTML = latencyPillHtml(delay);
      const row = host.closest('.node-row');
      if (row && state.proxyView && state.proxyView.hideTimeout) {
        row.style.display = (delay === 0 && !row.classList.contains('selected')) ? 'none' : '';
      }
    });
  }

  function renderProxies() {
    if (state.tab !== 'proxies' || state.subpage) return;
    const view = el('view');
    if (!state.proxies) {
      view.innerHTML = '<div class="bb-card bb-empty-card"><div class="empty">正在加载代理组…</div></div>';
      return;
    }
    const data = state.proxies;
    const groups = Object.entries(data.proxies || {})
      .filter(([, p]) => Array.isArray(p.all) && p.all.length > 0)
      .filter(([, p]) => ['Selector', 'URLTest', 'Fallback', 'LoadBalance', 'Smart', 'Relay'].includes(p.type));
    state.proxyGroups = groups.map(([name, p]) => ({ name: name, now: p.now || '', type: p.type, all: p.all.slice() }));
    const mode = (state.overview && state.overview.configs && state.overview.configs.mode) || data.mode || 'rule';
    const filters = (state.proxyRes && state.proxyRes.filters) || [];
    let activeFilter = null;
    if (filters.length && state.proxyFilter !== '') {
      const f = filters[Number(state.proxyFilter)];
      if (f) {
        try { activeFilter = new RegExp(f.regex, 'i'); } catch (e) { activeFilter = null; }
      }
    }
    const pv = state.proxyView;
    const viewCls = [
      'proxy-view',
      'style-' + (pv.style === 'flat' ? 'flat' : 'card'),
      'layout-' + (pv.layout === 'grid1' ? 'grid1' : 'grid2'),
      'size-' + (['sm', 'md', 'lg'].includes(pv.size) ? pv.size : 'md'),
      pv.icons === 'off' ? 'no-icons' : '',
    ].filter(Boolean).join(' ');
    let html = '<div class="bb-page bb-proxies ' + viewCls + '">';
    if (filters.length) {
      html += '<div class="bb-filter-bar">' +
        '<button class="filter-chip ' + (state.proxyFilter === '' ? 'active' : '') + '" data-proxy-filter="">全部</button>' +
        filters.map((f, i) =>
          '<button class="filter-chip ' + (state.proxyFilter === String(i) ? 'active' : '') + '" data-proxy-filter="' + i + '">' +
          esc(f.label) + '</button>'
        ).join('') +
        '</div>';
    }
    if (!state.proxyGroups.length) {
      html += '<div class="bb-card bb-empty-card"><div class="empty">当前配置没有代理组，导入包含节点的订阅后即可在这里切换。</div></div>';
    }
    state.proxyGroups.forEach((g, gi) => {
      const expanded = activeFilter || state.unfold.has(g.name);
      const rows = [];
      if (expanded) {
        g.all.forEach((node, ni) => {
          if (activeFilter && !activeFilter.test(node)) return;
          if (pv.hideTimeout && g.now !== node && state.latency[node] === 0) return;
          rows.push({ node: node, ni: ni });
        });
        sortProxyRows(rows, pv.sort);
      }
      const nowLat = state.latency[g.now];
      const delayPill = typeof nowLat === 'number'
        ? (nowLat > 0
            ? '<span class="bb-delay">' + nowLat + ' ms</span>'
            : (nowLat < 0 ? '<span class="bb-delay idle">测试中</span>' : '<span class="bb-delay bad">超时</span>'))
        : '<span class="bb-delay idle">—</span>';
      const dots = g.all.map((n) => {
        const l = state.latency[n];
        const cls = typeof l === 'number' && l > 0 ? (l < 500 ? ' ok' : ' warn') : '';
        return '<span class="mk-dot' + cls + (g.now === n ? ' sel' : '') + '"></span>';
      }).join('');
      html += '<section class="bb-card bb-group' + (expanded ? ' open' : '') + '" data-group="' + gi + '">' +
        '<div class="bb-group-head" data-group-toggle="' + gi + '" role="button">' +
          '<span class="bb-group-ic">' + esc(g.name.slice(0, 1)) + '</span>' +
          '<span class="bb-group-main">' +
            '<span class="bb-group-name">' + esc(g.name) + '</span>' +
            '<span class="bb-group-sub">' + esc(String(g.type).toUpperCase()) + ' · ' + g.all.length + ' 个节点</span>' +
          '</span>' +
          delayPill +
          '<button class="bb-pill-btn sm bb-test-btn" data-test-group="' + gi + '">' + svg('bolt') + '测速</button>' +
          '<span class="bb-chev">' + (expanded ? '▾' : '›') + '</span>' +
        '</div>' +
        (expanded ? '' :
          '<div class="bb-group-current">' +
            '<span class="bb-cur-dot"></span>' +
            '<span class="bb-cur-name">' + esc(g.now || '未选择') + '</span>' +
            '<span class="bb-dots">' + dots + '</span>' +
          '</div>');
      if (expanded) {
        html += '<div class="bb-node-list">';
        if (!rows.length) {
          html += '<div class="empty">没有匹配的节点</div>';
        }
        rows.forEach((row) => {
          const node = row.node;
          const ni = row.ni;
          const lat = state.latency[node];
          const latHtml = '<span class="bb-node-lat" data-latency-node="' + esc(node) + '"><span data-latency-pill>' + latencyPillHtml(lat) + '</span></span>';
          const hideRow = pv.hideTimeout && g.now !== node && lat === 0;
          html += '<button class="node-row bb-node ' + (g.now === node ? 'selected' : '') + '" data-node="' + gi + ':' + ni + '"' +
            (hideRow ? ' style="display:none"' : '') + '>' +
            '<span class="bb-node-dot"></span>' +
            '<span class="node-name">' + esc(node) + '</span>' + latHtml +
            (g.now === node ? svg('check', 'check') : '') +
            '</button>';
        });
        html += '</div>';
      }
      html += '</section>';
    });
    html += '</div>';
    view.innerHTML = html;
  }

  async function loadProxies() {
    try {
      const data = await api('/api/mihomo/proxies');
      state.proxies = data;
      if (state.tab === 'proxies') renderProxies();
      if (state.tab === 'home') updateHome();
    } catch (e) {
      if (state.tab === 'proxies') {
        el('view').innerHTML = '<div class="card"><div class="empty">' + esc(e.message) + '</div></div>';
      }
    }
  }

  async function selectNode(gi, ni) {
    const g = state.proxyGroups[gi];
    if (!g) return;
    const node = g.all[ni];
    try {
      await api('/api/mihomo/proxies/' + encodeURIComponent(g.name), {
        method: 'PUT',
        body: JSON.stringify({ name: node }),
      });
      toast('已切换到 ' + node);
      await loadProxies();
    } catch (e) {
      toast(e.message);
    }
  }

  async function testGroup(gi) {
    const g = state.proxyGroups[gi];
    if (!g || state.testingGroup) return;
    const skip = ['DIRECT', 'REJECT', 'REJECT-DROP', 'PASS', 'COMPATIBLE'];
    const nodes = g.all.filter((n) => !skip.includes(n));
    if (!nodes.length) { toast('没有可测试的节点'); return; }
    state.testingGroup = true;
    nodes.forEach((n) => { state.latency[n] = -1; });
    renderProxies();
    const btn = el('view').querySelector('[data-test-group="' + gi + '"]');
    if (btn) {
      btn.disabled = true;
      btn.textContent = '测速中…';
    }
    const queue = nodes.slice();
    const worker = async () => {
      while (queue.length) {
        const node = queue.shift();
        let delay = 0;
        try {
          let timeoutMs = 5000;
          try { timeoutMs = Number(localStorage.getItem('mihomo-delay-timeout')) || 5000; } catch (e) {}
          const url = '/api/mihomo/proxies/' + encodeURIComponent(node) +
            '/delay?timeout=' + timeoutMs + '&url=' + encodeURIComponent('http://www.gstatic.com/generate_204');
          const out = await api(url);
          delay = out && out.delay ? out.delay : 0;
        } catch (e) {
          delay = 0;
        }
        state.latency[node] = delay;
        updateLatencyCell(node, delay);
      }
    };
    try {
      await Promise.all([worker(), worker(), worker(), worker()]);
      // 仅在按延迟排序时结束时重排一次，过程中不重建 DOM，避免闪屏。
      const sort = state.proxyView && state.proxyView.sort;
      if (sort === 'lat-asc' || sort === 'lat-desc') renderProxies();
      toast('测速完成');
    } finally {
      state.testingGroup = false;
      // 测速结束后重绘一次，更新组头的延迟胶囊与点阵。
      if (state.tab === 'proxies' && !state.subpage) renderProxies();
    }
  }

  async function setMode(mode) {
    try {
      await api('/api/mihomo/configs', { method: 'PATCH', body: JSON.stringify({ mode: mode }) });
      if (state.overview && state.overview.configs) state.overview.configs.mode = mode;
      toast('代理模式已切换为 ' + modeLabel(mode)); closeModal(); if (state.tab === 'home') render();
      renderProxies();
      updateHome();
    } catch (e) {
      toast(e.message);
    }
  }

  function renderProfiles() {
    if (state.tab !== 'profiles') return;
    const view = el('view');
    if (!state.profiles) {
      view.innerHTML = '<div class="bb-card bb-empty-card"><div class="empty">正在加载配置…</div></div>';
      return;
    }
    const items = state.profiles.profiles || [];
    let html = '<div class="bb-page bb-profiles">';
    html += '<button class="bb-pill-btn primary block" id="importBtn">' + svg('plus') + '导入订阅</button>';
    if (!items.length) {
      html += '<div class="bb-card bb-empty-card"><div class="empty">还没有订阅，支持文件、链接、剪贴板或空白配置导入。</div></div>';
    }
    items.forEach((p, i) => {
      const open = state.profileOpen === p.name || (state.profileOpen === null && p.active);
      html += '<section class="bb-card bb-profile profile-card' + (open ? ' open' : '') + '" data-profile-index="' + i + '">' +
        '<div class="bb-profile-head" data-acc="profile-' + i + '" role="button">' +
          '<span class="bb-profile-ic">' + svg('doc') + '</span>' +
          '<span class="bb-profile-main">' +
            '<span class="bb-profile-name">' + esc(p.name) + '</span>' +
            '<span class="bb-profile-sub">' + (p.active ? '<em class="bb-tag">使用中</em>' : '') + esc(fmtBytes(p.size)) + '</span>' +
          '</span>' +
          '<span class="bb-chev">' + (open ? '▾' : '›') + '</span>' +
        '</div>';
      if (open) {
        html += '<div class="bb-profile-body">' +
          '<div class="bb-info">' +
            '<div class="bb-info-row"><span>来源</span><b class="mono">' + esc(p.source_url || '本地文件') + '</b></div>' +
            '<div class="bb-info-row"><span>大小</span><b class="mono">' + fmtBytes(p.size) + '</b></div>' +
            '<div class="bb-info-row"><span>更新于</span><b>' + esc(p.updated_at || '—') + '</b></div>' +
            '<div class="bb-info-row"><span>状态</span><b>' + (p.active ? '使用中' : '未启用') + '</b></div>' +
          '</div>' +
          '<div class="bb-btn-row">' +
            (p.active ? '' : '<button class="bb-pill-btn primary" data-profile-act="activate" data-index="' + i + '">启用</button>') +
            (p.source_url ? '<button class="bb-pill-btn" data-profile-act="refresh" data-index="' + i + '">更新订阅</button>' : '') +
            '<button class="bb-pill-btn" data-profile-act="extend" data-index="' + i + '">' + svg('code') + '覆写 / 脚本</button>' +
            '<button class="bb-pill-btn" data-profile-act="edit" data-index="' + i + '">' + svg('edit') + '编辑 YAML</button>' +
            (p.active ? '' : '<button class="bb-pill-btn danger" data-profile-act="delete" data-index="' + i + '">' + svg('trash') + '删除</button>') +
          '</div>' +
        '</div>';
      }
      html += '</section>';
    });
    html += '</div>';
    view.innerHTML = html;
    const importBtn = el('importBtn');
    if (importBtn) importBtn.addEventListener('click', openImportModal);
  }

  async function loadProfiles() {
    try {
      state.profiles = await api('/api/profiles');
      renderProfiles();
    } catch (e) {
      el('view').innerHTML = '<div class="card"><div class="empty">' + esc(e.message) + '</div></div>';
    }
  }

  function openModal(title, html) {
    $('#modalTitle').textContent = title;
    $('#modalBody').innerHTML = html;
    $('#modal').classList.add('show');
  }

  function closeModal() {
    const active = document.activeElement;
    if (active && active !== document.body && typeof active.blur === 'function') {
      active.blur();
    }
    $('#modal').classList.remove('show');
    $('#modalBody').innerHTML = '';
    window.scrollTo(0, 0);
  }

  function choiceRow(id, icon, title, desc) {
    return '<button class="import-choice" data-import-choice="' + id + '">' +
      '<span class="import-choice-ic">' + svg(icon) + '</span>' +
      '<span class="import-choice-main"><span class="import-choice-title">' + title + '</span>' +
      '<span class="import-choice-desc">' + desc + '</span></span>' +
      svg('chev', 'chev') + '</button>';
  }

  function openImportModal() {
    openModal('导入订阅',
      '<div class="card import-choices">' +
        choiceRow('file', 'upload', '从文件导入', '选择 .yaml / .yml / .txt 配置或订阅文件') +
        choiceRow('link', 'link', '从链接导入', '支持一次粘贴多条订阅链接，批量导入') +
        choiceRow('clipboard', 'clipboard', '从剪贴板导入', '自动识别订阅链接或 YAML 内容') +
        choiceRow('blank', 'fresh', '新建空白配置', '从最小 YAML 开始自己编写') +
      '</div>' +
      '<div class="modal-actions"><button class="btn" id="importCancel">取消</button></div>'
    );
    $('#importCancel').addEventListener('click', closeModal);
    $$('[data-import-choice]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const kind = btn.dataset.importChoice;
        if (kind === 'file') pickProfileFile();
        else if (kind === 'link') openImportLinkModal();
        else if (kind === 'clipboard') importProfileFromClipboard();
        else if (kind === 'blank') importBlankProfile();
      });
    });
  }

  function isHttpUrl(text) {
    return /^https?:\/\/\S+$/i.test(String(text || '').trim());
  }

  async function finishProfileImport(msg) {
    closeModal();
    toast(msg);
    await loadProfiles();
    await refreshOverview();
  }

  async function importProfileFromFile(file) {
    if (!file) return;
    const text = await readTextFile(file);
    if (!text.trim()) { toast('文件内容为空'); return; }
    const name = fileStem(file.name);
    const trimmed = text.trim();
    const payload = isHttpUrl(trimmed)
      ? { name: name || null, url: trimmed, content: null }
      : { name: name || null, url: null, content: text };
    await importProfile(payload);
    await finishProfileImport('已从文件导入「' + (name || '配置') + '」');
  }

  function pickProfileFile() {
    let input = document.getElementById('profileFileInput');
    if (!input) {
      input = document.createElement('input');
      input.type = 'file';
      input.id = 'profileFileInput';
      input.accept = '.yaml,.yml,.txt,.conf,text/plain,application/yaml';
      input.style.display = 'none';
      document.body.appendChild(input);
      input.addEventListener('change', async () => {
        const file = input.files && input.files[0];
        input.value = '';
        if (!file) return;
        try { await importProfileFromFile(file); }
        catch (e) { toast('导入失败：' + e.message); }
      });
    }
    input.click();
  }

  function openImportLinkModal() {
    openModal('从链接导入订阅',
      '<div class="field"><label class="field-label">订阅链接（每行一条，可批量）</label>' +
      '<textarea class="textarea" id="importLinks" spellcheck="false" placeholder="https://example.com/sub/1&#10;https://example.com/sub/2"></textarea></div>' +
      '<div class="modal-actions"><button class="btn" id="importLinkCancel">取消</button>' +
      '<button class="btn primary" id="importLinkSubmit">导入</button></div>'
    );
    $('#importLinkCancel').addEventListener('click', closeModal);
    $('#importLinkSubmit').addEventListener('click', async () => {
      const lines = ($('#importLinks').value || '').split(/\r?\n/)
        .map((s) => s.trim()).filter((s) => s && !s.startsWith('#'));
      if (!lines.length) { toast('请输入至少一条订阅链接'); return; }
      const btn = $('#importLinkSubmit');
      btn.disabled = true;
      btn.textContent = '导入中…';
      let ok = 0;
      const errs = [];
      const existing = (state.profiles && state.profiles.profiles || []).map((p) => p.name);
      for (const line of lines) {
        try {
          const name = uniqueName(fileStem(line.split('?')[0].split('/').pop()) || '订阅', existing);
          await importProfile({ name: isHttpUrl(line) ? name : null, url: isHttpUrl(line) ? line : null, content: isHttpUrl(line) ? null : line });
          existing.push(name);
          ok++;
        } catch (e) {
          errs.push(e.message);
        }
      }
      btn.disabled = false;
      btn.textContent = '导入';
      await finishProfileImport('已导入 ' + ok + ' 条订阅' + (errs.length ? '，失败 ' + errs.length + ' 条：' + errs[0] : ''));
    });
  }

  async function importProfileFromClipboard() {
    try {
      let text = '';
      if (window.OverlayBridge && OverlayBridge.readClipboard) {
        text = (OverlayBridge.readClipboard() || '').trim();
      } else if (navigator.clipboard && navigator.clipboard.readText) {
        text = (await navigator.clipboard.readText() || '').trim();
      } else {
        throw new Error('当前环境不支持读取剪贴板，请用「从链接导入」手动粘贴');
      }
      if (!text) { toast('剪贴板为空'); return; }
      const lines = text.split(/\r?\n/).map((s) => s.trim()).filter((s) => s && !s.startsWith('#'));
      if (lines.length > 1 && lines.every(isHttpUrl)) {
        openModal('从链接导入订阅',
          '<div class="field"><label class="field-label">检测到 ' + lines.length + ' 条订阅链接</label>' +
          '<textarea class="textarea" id="importLinks" spellcheck="false">' + esc(text) + '</textarea></div>' +
          '<div class="modal-actions"><button class="btn" id="importLinkCancel">取消</button>' +
          '<button class="btn primary" id="importLinkSubmit">批量导入</button></div>'
        );
        $('#importLinkCancel').addEventListener('click', closeModal);
        $('#importLinkSubmit').addEventListener('click', async () => {
          const btn = $('#importLinkSubmit');
          btn.disabled = true;
          let ok = 0;
          for (const line of lines) {
            try { await importProfile({ url: line, content: null }); ok++; }
            catch (e) { /* skip */ }
          }
          await finishProfileImport('已导入 ' + ok + ' 条订阅');
        });
        return;
      }
      await importProfile({ url: isHttpUrl(text) ? text : null, content: isHttpUrl(text) ? null : text });
      await finishProfileImport('已从剪贴板导入');
    } catch (e) {
      toast(e.message);
    }
  }

  async function importBlankProfile() {
    const existing = (state.profiles && state.profiles.profiles || []).map((p) => p.name);
    const name = uniqueName('空白配置', existing);
    const content = 'mixed-port: 7890\nmode: rule\nproxies: []\nproxy-groups: []\nrules:\n  - MATCH,DIRECT\n';
    try {
      await importProfile({ name: name, url: null, content: content });
      await finishProfileImport('已新建「' + name + '」');
    } catch (e) {
      toast(e.message);
    }
  }

  async function openEditModal(name) {
    try {
      const data = await api('/api/profiles/' + encodeURIComponent(name) + '/raw');
      openModal('编辑配置 · ' + name,
        '<div class="field"><textarea class="textarea" id="editYaml" spellcheck="false"></textarea></div>' +
        '<div class="modal-actions"><button class="btn" id="editCancel">取消</button>' +
        '<button class="btn primary" id="editSave">保存并应用</button></div>'
      );
      $('#editYaml').value = data.content || '';
      $('#editCancel').addEventListener('click', closeModal);
      $('#editSave').addEventListener('click', async () => {
        const btn = $('#editSave');
        btn.disabled = true;
        btn.textContent = '保存中…';
        try {
          const out = await api('/api/profiles/' + encodeURIComponent(name) + '/raw', {
            method: 'PUT',
            body: JSON.stringify({ content: $('#editYaml').value }),
          });
          closeModal();
          toast(out && out.restarted ? '已保存并重启内核' : '已保存');
          await loadProfiles();
          await refreshOverview();
        } catch (e) {
          toast(e.message);
          btn.disabled = false;
          btn.textContent = '保存并应用';
        }
      });
    } catch (e) {
      toast(e.message);
    }
  }

  function coreLabel(ov) {
    const c = (ov && ov.core) || null;
    return (c && c.name) || 'Dance RS+Smart+钉钉直连';
  }

  function coreRow(id, name, meta, active, removable) {
    return '<div class="core-row' + (active ? ' active' : '') + '">' +
      '<button class="core-pick" data-core-pick="' + esc(id) + '">' +
        '<span class="core-row-main">' +
          '<span class="core-name">' + esc(name) + '</span>' +
          '<span class="core-meta">' + esc(meta) + '</span>' +
        '</span>' +
        (active ? svg('check', 'pick-check') : '') +
      '</button>' +
      (removable ? '<button class="core-del" data-core-del="' + esc(id) + '" title="删除">' + svg('trash') + '</button>' : '') +
      '</div>';
  }

  function renderCoreModal() {
    const d = state.cores || {};
    const list = d.cores || [];
    const cur = d.current || (list[0] && list[0].id) || '';
    const curEntry = list.find((c) => c.id === cur);
    const curName = (curEntry && curEntry.name) || 'Dance RS+Smart+钉钉直连';
    let html = '<div class="core-modal">' +
      '<div class="core-summary">当前内核：<b>' + esc(curName) + '</b></div>' +
      '<div class="core-list">' +
      list.map((c) => coreRow(
        c.id,
        c.name || '未命名内核',
        [c.version || '版本未知', c.arch || '—', fmtBytes(c.size)].filter(Boolean).join(' · '),
        cur === c.id,
        !c.preset
      )).join('') +
      '</div>' +
      '<div class="core-import">' +
        '<input type="file" id="coreFile" class="core-file" accept="*/*">' +
        '<label class="btn primary core-import-btn" for="coreFile" id="coreImportBtn">' + svg('plus') + '导入内核文件</label>' +
      '</div>' +
      '<div class="core-import"><div class="card-head"><h2 class="card-title">内核更新</h2>' +
      '<span class="pill blue">' + esc((state.overview && state.overview.version) || '—') + '</span></div>' +
      '<div class="row gap-10 mt-14"><button class="btn primary" id="kernelUpdateBtn">检查更新</button>' +
      '<span class="card-note" id="kernelUpdateNote" style="margin-top:0"></span></div></div>' +
      '</div>';
    openModal('内核管理', html);
    const input = el('coreFile');
    if (input) input.addEventListener('change', () => uploadCore(input));
  }

  async function openCoreModal() {
    const hadCache = !!state.cores;
    // 有缓存时先立即渲染，避免每次点击内核管理都空白等待。
    if (hadCache) renderCoreModal();
    try {
      const data = await api('/api/cores');
      const same = state.cores && JSON.stringify(state.cores) === JSON.stringify(data);
      state.cores = data;
      const modalOpen = !!document.querySelector('#modal.show [data-core-pick]');
      // 首次点击必须打开弹窗；已有缓存时只在数据变化且弹窗仍打开时刷新，避免闪烁。
      if (!hadCache || (modalOpen && !same)) renderCoreModal();
    } catch (e) {
      if (!hadCache) toast(e.message || '当前环境不支持导入内核');
    }
  }

  async function uploadCore(input) {
    const file = input.files && input.files[0];
    if (!file) return;
    if (file.size > 160 * 1024 * 1024) {
      toast('文件过大（上限 160 MB）');
      input.value = '';
      return;
    }
    const label = el('coreImportBtn');
    if (label) {
      label.textContent = '导入中…';
      label.classList.add('disabled');
    }
    try {
      const res = await fetch('/api/cores/import?name=' + encodeURIComponent(file.name || 'core'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/octet-stream' },
        body: file,
      });
      const text = await res.text();
      let data = null;
      try { data = text ? JSON.parse(text) : null; } catch (e) { data = null; }
      if (!res.ok) throw new Error((data && data.detail) || ('导入失败 (' + res.status + ')'));
      toast('内核已导入：' + ((data && data.core && data.core.name) || file.name || 'core'));
      await openCoreModal();
    } catch (e) {
      toast(e.message);
      if (label) {
        label.classList.remove('disabled');
        label.innerHTML = svg('plus') + '导入内核文件';
      }
      input.value = '';
    }
  }

  function openQuotaModal() {
    const q = state.quota || {};
    const GB = 1073741824;
    let expireVal = '';
    if (q.expire) {
      const d = new Date(q.expire * 1000);
      if (!isNaN(d.getTime())) expireVal = d.toISOString().slice(0, 10);
    }
    openModal('设置通用流量配额',
      '<div class="field"><label class="field-label">已用流量（GB）</label>' +
      '<input class="input" id="quotaUsed" type="number" min="0" step="0.01" placeholder="例如 7.42"></div>' +
      '<div class="field"><label class="field-label">总流量（GB）</label>' +
      '<input class="input" id="quotaTotalInput" type="number" min="0" step="0.01" placeholder="例如 10"></div>' +
      '<div class="field"><label class="field-label">到期日期（可选）</label>' +
      '<input class="input" id="quotaExpireInput" type="date"></div>' +
      '<div class="modal-actions">' +
      (q.from === 'manual' ? '<button class="btn danger" id="quotaClear">清除手动配额</button>' : '') +
      '<button class="btn" id="quotaCancel">取消</button>' +
      '<button class="btn primary" id="quotaSave">保存</button></div>'
    );
    if (q.from === 'manual') {
      $('#quotaUsed').value = ((q.used || 0) / GB).toFixed(2);
      $('#quotaTotalInput').value = ((q.total || 0) / GB).toFixed(2);
    }
    $('#quotaExpireInput').value = expireVal;
    $('#quotaCancel').addEventListener('click', closeModal);
    const clearBtn = $('#quotaClear');
    if (clearBtn) clearBtn.addEventListener('click', async () => {
      try {
        await api('/api/quota/manual', { method: 'POST', body: JSON.stringify({ clear: true }) });
        closeModal();
        toast('已清除手动配额');
        await loadQuota(false);
      } catch (e) { toast(e.message); }
    });
    $('#quotaSave').addEventListener('click', async () => {
      const usedGb = parseFloat($('#quotaUsed').value) || 0;
      const totalGb = parseFloat($('#quotaTotalInput').value) || 0;
      if (totalGb <= 0) { toast('总流量必须大于 0'); return; }
      const dateVal = $('#quotaExpireInput').value;
      const expire = dateVal ? Math.floor(new Date(dateVal + 'T23:59:59').getTime() / 1000) : 0;
      const btn = $('#quotaSave');
      btn.disabled = true;
      try {
        await api('/api/quota/manual', {
          method: 'POST',
          body: JSON.stringify({
            used: Math.round(usedGb * GB),
            total: Math.round(totalGb * GB),
            expire: expire,
          }),
        });
        closeModal();
        toast('配额已保存');
        await loadQuota(false);
      } catch (e) {
        toast(e.message);
        btn.disabled = false;
      }
    });
  }

  function fillHomeQuotaModal() {
    const q = state.quota;
    const set = (id, t) => { const n = el(id); if (n) n.textContent = t; };
    const bar = el('hmQuotaBar');
    if (!q || !q.available || !q.total) {
      set('hmQuotaUsed', '—');
      set('hmQuotaTotal', '');
      if (bar) { bar.style.width = '0%'; bar.classList.remove('warn'); }
      set('hmQuotaLeft', '未获取到配额');
      set('hmQuotaExpire', '');
      set('hmQuotaNote', q && q.source_url
        ? '可从订阅读取流量信息，或点下方「设置配额」手动填写'
        : '当前配置没有订阅链接，可手动设置配额，或导入带 subscription-userinfo 的订阅');
      return;
    }
    const pct = Math.min(100, Math.max(0, q.used / q.total * 100));
    const remain = Math.max(0, q.total - q.used);
    set('hmQuotaUsed', fmtBytes(q.used));
    set('hmQuotaTotal', '/ ' + fmtBytes(q.total));
    if (bar) { bar.style.width = pct.toFixed(1) + '%'; bar.classList.toggle('warn', pct >= 85); }
    set('hmQuotaLeft', '已用 ' + pct.toFixed(1) + '% · 剩余 ' + fmtBytes(remain));
    set('hmQuotaExpire', q.expire ? '到期 ' + fmtDate(q.expire) : '');
    const labels = { manual: '手动设置', subscription: '订阅流量信息', provider: '内核 Provider' };
    set('hmQuotaNote', '来源：' + (labels[q.from] || '未知') + (q.updated_at ? ' · 更新于 ' + q.updated_at : ''));
  }

  function openHomeQuotaModal() {
    openModal('通用流量',
      '<div class="quota-card home-quota-modal">' +
        '<div class="quota-line"><span class="quota-used" id="hmQuotaUsed">—</span>' +
          '<span class="quota-total" id="hmQuotaTotal"></span></div>' +
        '<div class="bar"><i id="hmQuotaBar" style="width:0%"></i></div>' +
        '<div class="bar-foot"><span id="hmQuotaLeft">—</span><span id="hmQuotaExpire"></span></div>' +
        '<div class="card-note" id="hmQuotaNote">正在读取配额…</div>' +
      '</div>' +
      '<div class="modal-actions">' +
        '<button class="btn" id="hmQuotaRefresh">' + svg('refresh') + '刷新</button>' +
        '<button class="btn primary" id="hmQuotaEdit">' + svg('edit') + '设置配额</button>' +
      '</div>'
    );
    fillHomeQuotaModal();
    $('#hmQuotaRefresh').addEventListener('click', async () => {
      const btn = $('#hmQuotaRefresh');
      btn.disabled = true;
      try {
        await api('/api/quota/refresh', { method: 'POST' });
        state.quota = await api('/api/quota');
        toast('配额已刷新');
      } catch (e) {
        toast(e.message);
      }
      btn.disabled = false;
      fillHomeQuotaModal();
      updateHomeQuota();
    });
    $('#hmQuotaEdit').addEventListener('click', () => { openQuotaModal(); });
  }

  async function toggleHomeHost() {
    const h = state.hostOverride || {};
    const cur = h.host || '';
    const on = !!(h.enabled && cur);
    if (!cur) { openHomeHostModal(); return; }
    try {
      state.hostOverride = await api('/api/host-override', {
        method: 'PUT',
        body: JSON.stringify({ host: cur, enabled: !on, sync_sni: h.sync_sni !== false }),
      });
      updateHomeHost();
      toast(on ? '已恢复普通模式，内核重启中' : '自定义 Host 已启用，内核重启中');
    } catch (e) {
      toast(e.message);
    }
  }

  function openHomeHostModal() {
    const h = state.hostOverride || {};
    const cur = h.host || '';
    const on = !!(h.enabled && cur);
    const sync = h.sync_sni !== false;
    openModal('自定义 Host',
      '<div class="card-note">开启后同时替换订阅中 VMess WS 与 HTTP 伪装（http-opts）节点的 Host；勾选「同步 TLS SNI」会同时替换 TLS 握手中的 SNI。保存后内核自动重启。</div>' +
      '<div class="field" style="margin-top:12px"><label class="field-label">Host</label>' +
      '<input class="input" id="hmHostInput" placeholder="example.com" autocomplete="off" value="' + esc(cur) + '"></div>' +
      '<label class="check-line"><input type="checkbox" id="hmHostSync"' + (sync ? ' checked' : '') + '>同步 TLS SNI</label>' +
      '<div class="modal-actions">' +
        (on || cur ? '<button class="btn" id="hmHostOff">' + (on ? '恢复普通模式' : '清空 Host') + '</button>' : '') +
        '<button class="btn primary" id="hmHostSave">' + (on ? '保存' : '保存并启用') + '</button>' +
      '</div>'
    );
    const submit = async (payload, msg) => {
      const btn = $('#hmHostSave');
      if (btn) btn.disabled = true;
      try {
        state.hostOverride = await api('/api/host-override', { method: 'PUT', body: JSON.stringify(payload) });
        closeModal();
        updateHomeHost();
          toast(msg);
      } catch (e) {
        toast(e.message);
        if (btn) btn.disabled = false;
      }
    };
    $('#hmHostSave').addEventListener('click', () => {
      const v = $('#hmHostInput').value.trim();
      if (!v) { toast('请填写 Host'); return; }
      submit({ host: v, enabled: true, sync_sni: $('#hmHostSync').checked }, 'Host 已设为 ' + v + '，内核重启中');
    });
    const off = $('#hmHostOff');
    if (off) off.addEventListener('click', () => {
      if (on) submit({ host: cur, enabled: false, sync_sni: sync }, '已恢复普通模式，内核重启中');
      else submit({ host: '', enabled: false, sync_sni: sync }, '已清空 Host，内核重启中');
    });
  }

  async function openWarningsModal() {
    openModal('配置校验', '<div class="empty">正在读取配置校验结果…</div>');
    const show = (d, err) => {
      let html = err
        ? '<div class="empty">读取失败：' + esc(err) + '</div>'
        : '<div class="card-note" style="margin-top:0">当前配置中可直接使用与被跳过的项目，来自内核启动时的解析结果。</div>' +
          '<div class="row" style="margin-top:12px;gap:8px">' +
            '<span class="bb-chip accent">可用节点 ' + esc(d && d.usableProxies != null ? d.usableProxies : '—') + ' / ' + esc(d && d.totalProxies != null ? d.totalProxies : '—') + '</span>' +
            '<span class="bb-chip">代理组 ' + esc(d && d.proxyGroups != null ? d.proxyGroups : '—') + '</span>' +
            '<span class="bb-chip">规则 ' + esc(d && d.rules != null ? d.rules : '—') + '（未知 ' + esc(d && d.unknownRules != null ? d.unknownRules : 0) + '）</span>' +
          '</div>';
      if (!err) {
        const bad = Array.isArray(d.unsupportedProxies) ? d.unsupportedProxies : [];
        const list = Array.isArray(d.warnings) ? d.warnings : [];
        if (bad.length) {
          html += '<div class="bb-sec-title" style="margin-top:14px">跳过的节点</div><div class="tool-list">' +
            bad.map((x) => '<div class="rule-item"><span class="rule-type">跳过</span><span class="rule-payload">' + esc(x) + '</span></div>').join('') + '</div>';
        }
        if (list.length) {
          html += '<div class="bb-sec-title" style="margin-top:14px">校验警告</div><div class="tool-list">' +
            list.map((x) => '<div class="rule-item"><span class="rule-payload">' + esc(x) + '</span></div>').join('') + '</div>';
        }
        if (!bad.length && !list.length) {
          html += '<div class="empty" style="margin-top:14px">全部节点与规则均已识别，无警告</div>';
        }
      }
      html += '<div class="modal-actions"><button class="btn" id="warningsRefresh">' + (err ? '重试' : '刷新') + '</button></div>';
      $('#modalBody').innerHTML = html;
      const rf = $('#warningsRefresh');
      if (rf) rf.addEventListener('click', openWarningsModal);
    };
    try {
      show(await api('/api/mihomo/config/warnings'), null);
    } catch (e) {
      show(null, e.message || String(e));
    }
  }

  async function handleProfileAction(act, index) {
    const p = state.profiles && state.profiles.profiles ? state.profiles.profiles[index] : null;
    if (!p) return;
    try {
      if (act === 'activate') {
        await api('/api/profiles/' + encodeURIComponent(p.name) + '/activate', { method: 'POST' });
        toast('已启用 ' + p.name);
        await loadProfiles();
        await refreshOverview();
      } else if (act === 'refresh') {
        await api('/api/profiles/' + encodeURIComponent(p.name) + '/refresh', { method: 'POST' });
        toast('订阅已更新');
        await loadProfiles();
        await refreshOverview();
      } else if (act === 'edit') {
        openEditModal(p.name);
      } else if (act === 'extend') {
        openExtend(p.name);
      } else if (act === 'delete') {
        if (!confirm('确定删除配置「' + p.name + '」吗？')) return;
        await api('/api/profiles/' + encodeURIComponent(p.name), { method: 'DELETE' });
        toast('已删除');
        await loadProfiles();
      }
    } catch (e) {
      toast(e.message);
    }
  }

  /* ---- profiles long-press menu ---- */

  let lpTimer = null;
  let lpStart = null;
  let lpFired = false;
  let suppressClick = false;

  function profileCardIndex(target) {
    if (!target || !target.closest) return -1;
    if (target.closest('button, input, textarea, select, a')) return -1;
    const card = target.closest('.profile-card');
    if (!card) return -1;
    const idx = Number(card.dataset.profileIndex);
    return isNaN(idx) ? -1 : idx;
  }

  function clearLongPress() {
    if (lpTimer) { clearTimeout(lpTimer); lpTimer = null; }
    lpStart = null;
    $$('.profile-card.pressing').forEach((c) => c.classList.remove('pressing'));
  }

  document.addEventListener('touchstart', (ev) => {
    if (ev.touches.length !== 1) { clearLongPress(); return; }
    if (ev.target.closest && ev.target.closest('#toolExtraBtn')) {
      const t1 = ev.touches[0];
      lpFired = false;
      lpStart = { x: t1.clientX, y: t1.clientY, idx: -3 };
      lpTimer = setTimeout(() => {
        lpTimer = null;
        if (!lpStart) return;
        lpFired = true;
        if (navigator.vibrate) { try { navigator.vibrate(12); } catch (e) { /* ignore */ } }
        openModal('连接', '<div class="card-note" id="sessionNote">当前配置：—</div>' +
          '<div id="homeConns" class="home-conns"><div class="empty">正在读取会话…</div></div>' +
          '<div class="acc-actions"><button class="btn sm" id="homeConnsAll">' + (state.homeConnsAll ? '收起' : '查看全部') + '</button></div>');
        loadHomeConns();
      }, 460);
      return;
    }
    if (ev.target.closest && ev.target.closest('.mk-run')) {
      const t0 = ev.touches[0];
      lpFired = false;
      lpStart = { x: t0.clientX, y: t0.clientY, idx: -2 };
      lpTimer = setTimeout(() => {
        lpTimer = null;
        if (!lpStart) return;
        lpFired = true;
        if (navigator.vibrate) { try { navigator.vibrate(12); } catch (e) { /* ignore */ } }
        openCoreModal();
      }, 460);
      return;
    }
    const idx = profileCardIndex(ev.target);
    if (idx < 0) { clearLongPress(); return; }
    const t = ev.touches[0];
    lpFired = false;
    lpStart = { x: t.clientX, y: t.clientY, idx: idx };
    const card = ev.target.closest('.profile-card');
    if (card) card.classList.add('pressing');
    lpTimer = setTimeout(() => {
      lpTimer = null;
      if (!lpStart) return;
      lpFired = true;
      if (card) card.classList.remove('pressing');
      if (navigator.vibrate) { try { navigator.vibrate(12); } catch (e) { /* ignore */ } }
      openProfileMenu(lpStart.idx, lpStart.x, lpStart.y);
    }, 460);
  }, { passive: true });

  document.addEventListener('touchmove', (ev) => {
    if (!lpStart) return;
    const t = ev.touches[0];
    if (!t) return;
    if (Math.abs(t.clientX - lpStart.x) > 10 || Math.abs(t.clientY - lpStart.y) > 10) clearLongPress();
  }, { passive: true });

  document.addEventListener('touchend', () => {
    if (lpFired) {
      lpFired = false;
      suppressClick = true;
      setTimeout(() => { suppressClick = false; }, 350);
    }
    clearLongPress();
  }, { passive: true });
  document.addEventListener('touchcancel', () => { lpFired = false; clearLongPress(); }, { passive: true });

  document.addEventListener('contextmenu', (ev) => {
    if (!ev.target || !ev.target.closest) return;
    const card = ev.target.closest('.profile-card');
    if (!card) return;
    ev.preventDefault();
    const idx = Number(card.dataset.profileIndex);
    if (!isNaN(idx)) openProfileMenu(idx, ev.clientX, ev.clientY);
  });

  function openProfileMenu(index, x, y) {
    const list = state.profiles && state.profiles.profiles ? state.profiles.profiles : [];
    if (!list[index]) return;
    closeProfileMenu();
    state.menu = { index: index, view: 'main', x: x, y: y, at: Date.now() };
    renderProfileMenu();
  }

  function closeProfileMenu() {
    if (!state.menu) return;
    state.menu = null;
    const menu = el('ctxMenu');
    const mask = el('ctxMask');
    if (menu) { menu.classList.remove('show', 'ctx-tr'); menu.innerHTML = ''; }
    if (mask) mask.classList.remove('show');
  }

  const PROXY_VIEW_DEFS = [
    { key: 'style', label: '风格', icon: 'rules', options: [['card', '卡片'], ['flat', '列表']] },
    { key: 'sort', label: '排序', icon: 'updown', options: [['default', '默认'], ['lat-asc', '延迟从低到高'], ['lat-desc', '延迟从高到低'], ['name', '按名称']] },
    { key: 'layout', label: '布局', icon: 'config', options: [['grid2', '双列'], ['grid1', '单列']] },
    { key: 'size', label: '尺寸', icon: 'text', options: [['sm', '小'], ['md', '标准'], ['lg', '大']] },
    { key: 'icons', label: '图标样式', icon: 'image', options: [['on', '显示'], ['off', '隐藏']] },
  ];

  function proxyViewOptionLabel(def, value) {
    const hit = def.options.find((o) => o[0] === value);
    return hit ? hit[1] : value;
  }

  function saveProxyView() {
    try { localStorage.setItem('mihomo-proxy-view', JSON.stringify(state.proxyView)); } catch (e) { /* ignore */ }
  }

  function sortProxyRows(rows, sort) {
    if (!sort || sort === 'default') return rows;
    const rank = (n) => {
      const lat = state.latency[n];
      if (typeof lat === 'number' && lat > 0) return lat;
      if (lat === 0) return 2000000;
      if (lat === -1) return 1999999;
      return 1999998;
    };
    if (sort === 'lat-asc') {
      rows.sort((a, b) => rank(a.node) - rank(b.node));
    } else if (sort === 'lat-desc') {
      const has = (n) => { const l = state.latency[n]; return typeof l === 'number' && l > 0; };
      rows.sort((a, b) => {
        const ha = has(a.node), hb = has(b.node);
        if (ha && hb) return state.latency[b.node] - state.latency[a.node];
        if (ha !== hb) return ha ? -1 : 1;
        return 0;
      });
    } else if (sort === 'name') {
      rows.sort((a, b) => a.node.localeCompare(b.node, 'zh-Hans-CN'));
    }
    return rows;
  }

  function openProxyMenu() {
    closeProfileMenu();
    state.menu = { kind: 'proxy', view: 'main', at: Date.now() };
    renderProxyMenu();
  }

  function renderProxyMenu() {
    const m = state.menu;
    if (!m || m.kind !== 'proxy') return;
    const menu = el('ctxMenu');
    const mask = el('ctxMask');
    const pv = state.proxyView;
    if (!menu || !mask) { closeProfileMenu(); return; }
    let html = '';
    if (m.view === 'main') {
      PROXY_VIEW_DEFS.forEach((def) => {
        html += '<button class="ctx-item" data-px="view:' + def.key + '">' +
          svg(def.icon) + '<span>' + def.label + '</span>' +
          '<span class="ctx-val">' + esc(proxyViewOptionLabel(def, pv[def.key])) + '</span>' +
          svg('chev', 'ctx-chev') + '</button>';
      });
      html += '<div class="ctx-sep"></div>';
      html += '<button class="ctx-item" data-px="toggle:hideTimeout">' + svg('eyeoff') +
        '<span>隐藏超时代理</span><span class="ctx-val">' + (pv.hideTimeout ? '开' : '关') + '</span></button>';
    } else {
      const def = PROXY_VIEW_DEFS.find((d) => d.key === m.view);
      if (!def) { m.view = 'main'; renderProxyMenu(); return; }
      html += '<button class="ctx-item muted" data-px="back">' + svg('back') + '<span>' + def.label + '</span></button>';
      def.options.forEach((o) => {
        const active = pv[def.key] === o[0];
        html += '<button class="ctx-item" data-px="set:' + def.key + ':' + o[0] + '">' +
          '<span>' + o[1] + '</span>' + (active ? svg('check', 'ctx-chev') : '') + '</button>';
      });
    }
    menu.innerHTML = html;
    menu.classList.add('show', 'ctx-tr');
    mask.classList.add('show');
    menu.style.left = '';
    menu.style.top = '';
  }

  function handleProxyMenu(act) {
    const m = state.menu;
    if (!m || m.kind !== 'proxy') return;
    if (act === 'back') { m.view = 'main'; renderProxyMenu(); return; }
    const parts = act.split(':');
    if (parts[0] === 'view') { m.view = parts[1]; renderProxyMenu(); return; }
    if (parts[0] === 'set') {
      state.proxyView[parts[1]] = parts[2];
      saveProxyView();
      m.view = 'main';
      if (state.tab === 'proxies' && !state.subpage) renderProxies();
      renderProxyMenu();
      return;
    }
    if (parts[0] === 'toggle' && parts[1] === 'hideTimeout') {
      state.proxyView.hideTimeout = !state.proxyView.hideTimeout;
      saveProxyView();
      if (state.tab === 'proxies' && !state.subpage) renderProxies();
      renderProxyMenu();
      return;
    }
  }

  function profileMenuItem(act, icon, label, opts) {
    const o = opts || {};
    return '<button class="ctx-item' + (o.cls ? ' ' + o.cls : '') + '" data-pmenu="' + act + '"' +
      (o.disabled ? ' disabled' : '') + '>' +
      svg(icon) + '<span>' + label + '</span>' +
      (o.chev ? svg(o.chev, 'ctx-chev') : '') + '</button>';
  }

  function renderProfileMenu() {
    const m = state.menu;
    if (!m) return;
    const list = state.profiles && state.profiles.profiles ? state.profiles.profiles : [];
    const p = list[m.index];
    const menu = el('ctxMenu');
    const mask = el('ctxMask');
    if (!p || !menu || !mask) { closeProfileMenu(); return; }

    let html = '';
    if (m.view === 'main') {
      html += profileMenuItem('edit', 'edit', '编辑');
      html += profileMenuItem('extend', 'resource', '扩展');
      html += profileMenuItem('sync', 'refresh', '同步');
      html += profileMenuItem('more', 'more', '更多', { chev: 'chev' });
      html += profileMenuItem('delete', 'trash', '删除', { cls: 'danger' });
    } else {
      html += profileMenuItem('back', 'back', '返回', { cls: 'muted' });
      if (!p.active) html += profileMenuItem('activate', 'power', '设为当前配置');
      html += profileMenuItem('yaml', 'code', '编辑 YAML');
      html += profileMenuItem('copy', 'copy', '复制订阅链接', { disabled: !p.source_url });
      html += profileMenuItem('info', 'info', '配置详情');
    }

    menu.innerHTML = html;
    menu.classList.add('show');
    mask.classList.add('show');

    const w = menu.offsetWidth;
    const h = menu.offsetHeight;
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    let left = m.x - w / 2;
    left = Math.max(12, Math.min(left, vw - w - 12));
    let top = m.y + 12;
    if (top + h > vh - 12) top = Math.max(12, m.y - h - 12);
    menu.style.left = Math.round(left) + 'px';
    menu.style.top = Math.round(top) + 'px';
  }

  async function handleProfileMenu(act) {
    const m = state.menu;
    if (!m) return;
    const list = state.profiles && state.profiles.profiles ? state.profiles.profiles : [];
    const p = list[m.index];
    if (!p) { closeProfileMenu(); return; }
    const idx = m.index;
    if (act === 'edit') { closeProfileMenu(); openProfileEditModal(idx); return; }
    if (act === 'extend') { closeProfileMenu(); openExtend(p.name); return; }
    if (act === 'sync') { closeProfileMenu(); handleProfileAction('refresh', idx); return; }
    if (act === 'delete') { closeProfileMenu(); handleProfileAction('delete', idx); return; }
    if (act === 'activate') { closeProfileMenu(); handleProfileAction('activate', idx); return; }
    if (act === 'yaml') { closeProfileMenu(); openEditModal(p.name); return; }
    if (act === 'copy') { closeProfileMenu(); copyText(p.source_url || ''); return; }
    if (act === 'info') { closeProfileMenu(); openProfileInfoModal(idx); return; }
  }

  function copyText(text) {
    if (!text) return;
    if (window.OverlayBridge && OverlayBridge.writeClipboard && OverlayBridge.writeClipboard(text)) {
      toast('已复制订阅链接');
      return;
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text)
        .then(() => toast('已复制订阅链接'))
        .catch(() => fallbackCopy(text));
      return;
    }
    fallbackCopy(text);
  }

  function fallbackCopy(text) {
    try {
      const ta = document.createElement('textarea');
      ta.value = text;
      ta.setAttribute('readonly', '');
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      const ok = document.execCommand('copy');
      document.body.removeChild(ta);
      toast(ok ? '已复制订阅链接' : '复制失败');
    } catch (e) {
      toast('复制失败');
    }
  }

  function openProfileEditModal(index) {
    const list = state.profiles && state.profiles.profiles ? state.profiles.profiles : [];
    const p = list[index];
    if (!p) return;
    openModal('编辑配置',
      '<div class="field"><label class="field-label">配置名称</label>' +
      '<input class="input" id="peName" spellcheck="false" placeholder="配置名称"></div>' +
      '<div class="field"><label class="field-label">订阅链接（URL，留空表示手动配置）</label>' +
      '<input class="input" id="peUrl" spellcheck="false" placeholder="https://example.com/subscription"></div>' +
      '<div class="field"><label class="field-label">YAML 内容</label>' +
      '<button class="btn block" id="peYaml">' + svg('code') + '编辑 YAML 内容</button></div>' +
      '<div class="modal-actions"><button class="btn" id="peCancel">取消</button>' +
      '<button class="btn primary" id="peSave">保存</button></div>'
    );
    $('#peName').value = p.name || '';
    $('#peUrl').value = p.source_url || '';
    $('#peCancel').addEventListener('click', closeModal);
    $('#peYaml').addEventListener('click', () => { closeModal(); openEditModal(p.name); });
    $('#peSave').addEventListener('click', async () => {
      const name = $('#peName').value.trim();
      const url = $('#peUrl').value.trim();
      if (!name) { toast('配置名称不能为空'); return; }
      const payload = {};
      if (name !== p.name) payload.name = name;
      if (url !== (p.source_url || '')) payload.source_url = url;
      if (!Object.keys(payload).length) { closeModal(); return; }
      const btn = $('#peSave');
      btn.disabled = true;
      btn.textContent = '保存中…';
      try {
        const out = await api('/api/profiles/' + encodeURIComponent(p.name), {
          method: 'PATCH',
          body: JSON.stringify(payload),
        });
        closeModal();
        toast(out && out.restarted ? '已保存并重启内核' : '已保存');
        await loadProfiles();
        await refreshOverview();
      } catch (e) {
        toast(e.message);
        btn.disabled = false;
        btn.textContent = '保存';
      }
    });
  }

  function openProfileInfoModal(index) {
    const list = state.profiles && state.profiles.profiles ? state.profiles.profiles : [];
    const p = list[index];
    if (!p) return;
    const rows = [
      ['配置名称', p.name],
      ['状态', p.active ? '使用中' : '未启用'],
      ['大小', fmtBytes(p.size)],
      ['更新时间', p.updated_at || '—'],
      ['订阅链接', p.source_url || '手动配置'],
    ];
    let html = '<div class="tool-list">';
    html += '</div><div class="modal-actions"><button class="btn" id="piOk">关闭</button></div>';
    openModal('配置详情', html);
    $('#piOk').addEventListener('click', closeModal);
  }

  const TOOL_SECTIONS = [
    { id: 'rules', label: '规则', icon: '▦' },
    { id: 'logs', label: '日志', icon: '☰' },
    { id: 'params', label: '运行参数', icon: '▤' },
    { id: 'theme', label: '主题', icon: '◐' },
    { id: 'about', label: '关于', icon: 'ⓘ' },
  ];

  function renderTools() {
    if (state.tab !== 'tools') return;
    const row = (id, title, desc, icon) => {
      const open = state.toolsTab === id;
      return '<div class="bb-tool-row' + (open ? ' open' : '') + '" data-acc="tools-' + id + '" role="button">' +
        '<span class="bb-tool-ic">' + svg(icon) + '</span>' +
        '<span class="bb-tool-main"><span class="bb-tool-name">' + title + '</span>' +
        '<span class="bb-tool-desc">' + desc + '</span></span>' +
        '<span class="bb-chev">' + (open ? '▾' : '›') + '</span></div>' +
        (open ? '<div class="bb-tool-body" id="toolsBody"></div>' : '');
    };
    el('view').innerHTML = '<div class="bb-page bb-settings">' +
      '<div class="bb-sec-title">网络</div>' +
      '<div class="bb-card bb-tool-group">' +
        row('params', '运行参数', '端口、局域网、IPv6、日志与 TUN 栈', 'tune') +
        row('dns', 'DNS 设置', 'Fake-IP、上游 DNS、域名策略', 'globe') +
        row('sniffer', '域名嗅探', '从连接中嗅探 TLS / HTTP / QUIC 域名', 'filter') +
      '</div>' +
      '<div class="bb-sec-title">通用</div>' +
      '<div class="bb-card bb-tool-group">' +
        row('theme', '主题', '背景图、透明度、深浅色', 'moon') +
        row('about', '关于', '版本与免责声明', 'info') +
      '</div>' +
    '</div>';
    renderToolsBody();
  }

  function renderToolsBody() {
    const box = el('toolsBody');
    if (!box) return;
    if (state.toolsTab === 'dns' || state.toolsTab === 'sniffer') {
      renderKernelPanel(box, state.toolsTab);
      return;
    }
    if (state.toolsTab === 'more') {
      box.innerHTML = moreHtml();
      loadHomeConns(); renderHomeLogs();
      return;
    }
    if (state.toolsTab === 'rules') {
      const rules = state.tools.rules || [];
      let html = '<div class="tool-list">';
      if (!rules.length) html += '<div class="empty">没有规则数据</div>';
      rules.forEach((r) => {
        html += '<div class="rule-item"><span class="rule-type">' + esc(r.type) + '</span>' +
          '<span class="rule-payload">' + esc(r.payload || '') + '</span>' +
          '<span class="rule-proxy">' + esc(r.proxy || '') + '</span></div>';
      });
      html += '</div>';
      box.innerHTML = html;
    } else if (state.toolsTab === 'logs') {
      box.innerHTML = '<div class="row between"><span class="card-note" style="margin-top:0">内核日志 · 实时刷新</span>' +
        '<button class="btn sm" id="clearLogView">清空视图</button></div>' +
        '<div class="log-list" id="logList"></div>';
      renderLogs();
      const btn = el('clearLogView');
      if (btn) btn.addEventListener('click', () => { state.logs = []; renderLogs(); });
    } else if (state.toolsTab === 'unicom') {
      renderUnicom(box);
    } else if (state.toolsTab === 'params') {
      renderParams(box);
    } else if (false) {
    } else if (state.toolsTab === 'theme') {
      renderTheme(box);
    } else if (state.toolsTab === 'about') {
      renderAbout(box);
    } else {
      renderSettings(box);
    }
  }

  function renderAbout(box) {
    const ov = state.overview || {};
    box.innerHTML = '<div class="stack">' +
      '<section class="card about-hero">' +
      '<img class="about-avatar" src="data:image/jpeg;base64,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" alt="Mihomo Proxy">' +
      '<h2 class="about-name">Mihomo Proxy</h2>' +
      '<div class="about-pills"><span class="pill blue">' + esc(ov.version || '—') + '</span>' +
      '<span class="pill">专属客户端</span></div>' +
      '<p class="about-desc">基于 alpha-smart 内核的多平台代理客户端，简单易用，开源无广告。</p>' +
      '<button class="btn about-update" id="aboutUpdateBtn">↻ 检查更新</button>' +
      '<div class="card-note" id="aboutUpdateNote"></div>' +
      '</section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">免责声明</h2></div>' +
      '<div class="about-text">' +
      '<p>本软件仅为本地代理内核的图形控制工具，本身不提供任何代理节点、订阅或网络服务，节点与订阅由用户自行添加和管理。项目开源，源码与更新见 GitHub：chinalfg/mihomobox。</p>' +
      '<p>1. 本软件按「现状」提供，不作任何明示或暗示的担保，包括但不限于适销性、特定用途适用性及不侵权担保。</p>' +
      '<p>2. 使用本软件所产生的全部风险由使用者自行承担。因使用或无法使用本软件导致的任何直接或间接损失（包括数据丢失、网络中断、账号或服务受限等），作者不承担责任。</p>' +
      '<p>3. 使用者应遵守所在国家和地区的法律法规，不得将本软件用于任何违法用途。因使用者行为产生的法律责任由使用者自行承担，与作者无关。</p>' +
      '<p>4. 本软件内置的第三方组件（mihomo 内核等）遵循其各自的开源许可证，相关权利归原作者所有。</p>' +
      '<p>5. 作者保留随时修改、更新或停止维护本软件的权利，恕不另行通知。继续使用即视为接受本声明。</p>' +
      '</div></section></div>';
    const btn = el('aboutUpdateBtn');
    if (btn) btn.addEventListener('click', async () => {
      const note = el('aboutUpdateNote');
      btn.disabled = true;
      if (note) note.textContent = '正在检查…';
      try {
        const res = await fetch('https://api.github.com/repos/chinalfg/mihomobox/releases/latest');
        if (!res.ok) throw new Error('检查失败 (' + res.status + ')');
        const rel = await res.json();
        const apk = (rel.assets || []).find((a) => /\.apk$/i.test(a.name));
        if (note) {
          note.innerHTML = '最新版 ' + esc(rel.tag_name || '') +
            (apk ? ' · <a href="' + esc(apk.browser_download_url) + '" target="_blank" rel="noopener">下载 APK</a>' : ' · 无 APK 附件');
        }
      } catch (e) {
        if (note) note.textContent = e.message;
      } finally {
        btn.disabled = false;
      }
    });
  }


  function renderParams(box) {
    const ov = state.overview || {};
    const cfg = ov.configs || {};
    const tun = cfg.tun && typeof cfg.tun === 'object' ? cfg.tun : {};
    const rows = [
      [svg('updown'), '混合端口', cfg['mixed-port'] != null ? cfg['mixed-port'] : '—', 'mixed-port'],
      [svg('updown'), 'SOCKS 端口', cfg['socks-port'] != null ? cfg['socks-port'] : '—', 'socks-port'],
      [svg('updown'), 'HTTP 端口', cfg['port'] != null ? cfg['port'] : '—', 'port'],
      [svg('globe'), '允许局域网', cfg['allow-lan'] ? '开启' : '关闭', 'allow-lan'],
      [svg('globe'), 'IPv6', cfg['ipv6'] ? '开启' : '关闭', 'ipv6'],
      [svg('rules'), '日志等级', cfg['log-level'] || '—', 'log-level'],
      [svg('chip'), 'TUN 模式', tun.enable ? '开启' : '关闭', ''],
      [svg('doc'), 'TUN 栈', state.tunStack ? (state.tunStack === 'mips' ? 'Mips' : 'gVisor') : (tun.stack || '—'), 'tun-stack'],
    ];
    let html = '<div class="bb-param-list">';
    rows.forEach((r) => {
      html += '<div class="bb-param-row"' + (r[3] ? ' data-cfg="' + r[3] + '"' : '') + ' role="button">' +
        '<span class="bb-param-ic">' + r[0] + '</span>' +
        '<span class="bb-param-name">' + r[1] + '</span>' +
        '<span class="bb-param-val">' + esc(String(r[2])) + (r[3] ? ' ›' : '') + '</span></div>';
    });
    html += '<div class="bb-param-row" data-pref="delay-timeout" role="button">' +
      '<span class="bb-param-ic">' + svg('bolt') + '</span>' +
      '<span class="bb-param-name">延迟测试超时</span>' +
      '<span class="bb-param-val">' + esc(String(Number((() => { try { return localStorage.getItem('mihomo-delay-timeout'); } catch (e) { return ''; } })()) || 3000)) + ' ms ›</span></div>';
    html += '</div><div class="bb-note" style="padding:8px 2px 0">点每行可修改，保存后自动重启内核。</div>';
    box.innerHTML = html;
  }

  async function loadKernelSettings(force) {
    if (state.kernelSettings && !force) return state.kernelSettings;
    state.kernelSettings = await api('/api/kernel-settings');
    return state.kernelSettings;
  }

  function renderKernelPanel(box, kind) {
    if (!state.kernelSettings) {
      box.innerHTML = '<div class="card-note" style="margin-top:0">正在读取设置…</div>';
      loadKernelSettings().then(() => {
        if (state.tab === 'tools' && state.toolsTab === kind) renderTools();
      }).catch((e) => {
        box.innerHTML = '<div class="card-note" style="margin-top:0">' + esc(e.message) + '</div>';
      });
      return;
    }
    const ks = state.kernelSettings;
    const listVal = (v) => (Array.isArray(v) ? v.join('\n') : '');
    const policyText = Object.entries(ks.nameserver_policy || {}).map(([k, v]) => {
      const srv = Array.isArray(v) ? v.join(',') : String(v || '');
      return k + '=' + srv;
    }).join('\n');
    let html = '';
    if (kind === 'dns') {
      html += '<div class="card-note" style="margin-top:0">覆盖当前配置的 dns 段，保存后重启内核生效。</div>' +
        '<label class="row gap-10" style="margin:10px 0"><input type="checkbox" id="ksDnsEnable"' + (ks.dns_enable ? ' checked' : '') + '> 启用内置 DNS</label>' +
        '<div class="field"><label class="field-label">DNS 模式</label><select class="input" id="ksDnsMode">' +
          '<option value="fake-ip"' + (ks.dns_mode !== 'redir-host' ? ' selected' : '') + '>fake-ip</option>' +
          '<option value="redir-host"' + (ks.dns_mode === 'redir-host' ? ' selected' : '') + '>redir-host</option></select></div>' +
        '<div class="field"><label class="field-label">Fake-IP 网段（IPv4）</label><input class="input" id="ksRange4" value="' + esc(ks.fake_ip_range || '') + '"></div>' +
        '<div class="field"><label class="field-label">Fake-IP 网段（IPv6）</label><input class="input" id="ksRange6" value="' + esc(ks.fake_ip_range6 || '') + '"></div>' +
        '<div class="field"><label class="field-label">上游 DNS（每行一个，支持 IP / tls:// / https://）</label><textarea class="input" id="ksNS" rows="3">' + esc(listVal(ks.nameserver)) + '</textarea></div>' +
        '<div class="field"><label class="field-label">备用 DNS（失败时使用）</label><textarea class="input" id="ksFB" rows="2">' + esc(listVal(ks.fallback)) + '</textarea></div>' +
        '<div class="field"><label class="field-label">不走 Fake-IP 的域名（每行一个）</label><textarea class="input" id="ksFilter" rows="2">' + esc(listVal(ks.fake_ip_filter)) + '</textarea></div>' +
        '<div class="field"><label class="field-label">域名指定上游（每行：+.example.com=1.1.1.1）</label><textarea class="input" id="ksPolicy" rows="2" placeholder="+.cn=223.5.5.5">' + esc(policyText) + '</textarea></div>' +
        '<label class="row gap-10" style="margin:8px 0"><input type="checkbox" id="ksRespect"' + (ks.respect_rules ? ' checked' : '') + '> DNS 查询按规则分流（respect-rules）</label>';
    } else {
      html += '<div class="card-note" style="margin-top:0">对 IP 直连的连接嗅探域名，让规则和代理按域名生效。</div>' +
        '<label class="row gap-10" style="margin:10px 0"><input type="checkbox" id="ksSnEnable"' + (ks.sniffer_enable ? ' checked' : '') + '> 启用域名嗅探</label>' +
        '<label class="row gap-10" style="margin:8px 0"><input type="checkbox" id="ksSnOverride"' + (ks.sniffer_override ? ' checked' : '') + '> 嗅探结果覆盖目标地址</label>' +
        '<div class="field"><label class="field-label">嗅探协议</label>' +
        '<label class="row gap-10"><input type="checkbox" id="ksSnTls"' + (ks.sniff_tls ? ' checked' : '') + '> TLS (443)</label>' +
        '<label class="row gap-10"><input type="checkbox" id="ksSnHttp"' + (ks.sniff_http ? ' checked' : '') + '> HTTP (80)</label>' +
        '<label class="row gap-10"><input type="checkbox" id="ksSnQuic"' + (ks.sniff_quic ? ' checked' : '') + '> QUIC (443)</label></div>';
    }
    html += '<div class="row gap-10" style="margin-top:12px"><button class="btn primary sm" id="ksSave">保存并重启</button><button class="btn sm" id="ksReset">跟随配置</button></div>';
    box.innerHTML = html;
    bindKernelPanel(box, kind);
  }

  function bindKernelPanel(box, kind) {
    const q = (sel) => box.querySelector(sel);
    const saveBtn = q('#ksSave');
    const resetBtn = q('#ksReset');
    if (saveBtn) saveBtn.addEventListener('click', async () => {
      const lines = (sel) => {
        const t = q(sel);
        return t ? t.value.split('\n').map((x) => x.trim()).filter(Boolean) : [];
      };
      const chk = (sel) => !!(q(sel) && q(sel).checked);
      let payload;
      if (kind === 'dns') {
        const policy = {};
        const raw = q('#ksPolicy') ? q('#ksPolicy').value : '';
        raw.split('\n').forEach((line) => {
          const i = line.indexOf('=');
          if (i <= 0) return;
          const k = line.slice(0, i).trim();
          const v = line.slice(i + 1).split(',').map((x) => x.trim()).filter(Boolean);
          if (k && v.length) policy[k] = v;
        });
        payload = Object.assign({}, state.kernelSettings, {
          dns_enable: chk('#ksDnsEnable'),
          dns_mode: q('#ksDnsMode').value,
          fake_ip_range: q('#ksRange4').value.trim(),
          fake_ip_range6: q('#ksRange6').value.trim(),
          nameserver: lines('#ksNS'),
          fallback: lines('#ksFB'),
          fake_ip_filter: lines('#ksFilter'),
          respect_rules: chk('#ksRespect'),
          nameserver_policy: policy,
        });
      } else {
        payload = Object.assign({}, state.kernelSettings, {
          sniffer_enable: chk('#ksSnEnable'),
          sniffer_override: chk('#ksSnOverride'),
          sniff_tls: chk('#ksSnTls'),
          sniff_http: chk('#ksSnHttp'),
          sniff_quic: chk('#ksSnQuic'),
        });
      }
      payload.configured = true;
      saveBtn.disabled = true;
      saveBtn.textContent = '保存中…';
      try {
        const res = await api('/api/kernel-settings', { method: 'PUT', body: JSON.stringify(payload) });
        state.kernelSettings = payload;
        toast(res && res.restarted ? '已保存，内核重启中' : '已保存');
        setTimeout(async () => { await refreshOverview(); if (state.tab === 'tools') renderTools(); }, 2200);
      } catch (e) {
        toast(e.message);
        saveBtn.disabled = false;
        saveBtn.textContent = '保存并重启';
      }
    });
    if (resetBtn) resetBtn.addEventListener('click', async () => {
      resetBtn.disabled = true;
      try {
        const res = await api('/api/kernel-settings', { method: 'PUT', body: JSON.stringify({ reset: true }) });
        state.kernelSettings = null;
        toast(res && res.restarted ? '已恢复跟随配置，内核重启中' : '已恢复跟随配置');
        if (state.tab === 'tools') renderTools();
      } catch (e) {
        toast(e.message);
        resetBtn.disabled = false;
      }
    });
  }

  // ===== 联通流量监控 =====
  const UC_MB = 1048576;
  function ucFmt(mb) {
    const v = Math.max(0, Number(mb) || 0);
    return fmtBytes(Math.round(v * UC_MB));
  }
  function ucTime(ts) {
    if (!ts) return '';
    const d = new Date(ts * 1000);
    if (isNaN(d.getTime())) return '';
    const p = (n) => String(n).padStart(2, '0');
    return p(d.getMonth() + 1) + '-' + p(d.getDate()) + ' ' + p(d.getHours()) + ':' + p(d.getMinutes());
  }
  function ucDeltaText(cur, base, label) {
    if (!cur || !base) return '<div class="uc-diff empty">暂无数据</div>';
    const g = Math.max(0, (cur.general_used || 0) - (base.general_used || 0));
    const f = Math.max(0, (cur.free_used || 0) - (base.free_used || 0));
    return '<div class="uc-diff"><span>通用 <b>' + ucFmt(g) + '</b></span>' +
      '<span>定向 <b>' + ucFmt(f) + '</b></span></div>';
  }
  function overlayCardHtml() {
    const ov = state.unicomOverlay || { enabled: false, font_size: 8, template: '时: t2\\n剩: g1\\n耗: c\\n免: f', padding: 5, radius: 5, bg_color: '#0B1B3A', fg_color: '#35D07F', interval_min: 5 };
    const hasBridge = typeof window.OverlayBridge !== 'undefined' && window.OverlayBridge;
    const running = hasBridge ? !!window.OverlayBridge.running() : false;
    const hasPerm = hasBridge ? !!window.OverlayBridge.hasPermission() : true;
    const show = !!ov.enabled || running;
    let html = '<section class="card uc-overlay"><div class="card-head">' +
      '<h2 class="card-title">联通流量悬浮窗</h2>' +
      '<span class="pill ' + (show ? 'green' : '') + '">' + (show ? '运行中' : '未启动') + '</span></div>';
    if (!hasPerm) {
      html += '<div class="uc-err">悬浮窗权限未授予，点击「启动」后将引导你到系统设置开启「显示在其他应用上层」。</div>';
    }
    html += '<div class="uc-ov-grid">' +
      '<div class="field"><label class="field-label">字体大小（sp）</label>' +
      '<input class="input" id="ovFont" type="number" step="0.5" min="4" max="40" value="' + esc(ov.font_size) + '"></div>' +
      '<div class="field"><label class="field-label">统一边距（dp）</label>' +
      '<input class="input" id="ovPad" type="number" step="1" min="0" max="60" value="' + esc(ov.padding) + '"></div>' +
      '<div class="field"><label class="field-label">边角弧度（dp）</label>' +
      '<input class="input" id="ovRadius" type="number" step="1" min="0" max="60" value="' + esc(ov.radius) + '"></div>' +
      '<div class="field"><label class="field-label">查询间隔（分钟）</label>' +
      '<input class="input" id="ovInterval" type="number" step="1" min="1" max="1440" value="' + esc(ov.interval_min) + '"></div>' +
      '<div class="field"><label class="field-label">背景颜色</label>' +
      '<div class="uc-ov-color"><input type="color" id="ovBg" value="' + esc(ov.bg_color) + '"><code id="ovBgTxt">' + esc(ov.bg_color) + '</code></div></div>' +
      '<div class="field"><label class="field-label">字体颜色</label>' +
      '<div class="uc-ov-color"><input type="color" id="ovFg" value="' + esc(ov.fg_color) + '"><code id="ovFgTxt">' + esc(ov.fg_color) + '</code></div></div>' +
      '</div>' +
      '<div class="field"><label class="field-label">显示内容模板</label>' +
      '<textarea class="input uc-ov-tpl" id="ovTpl" rows="3" spellcheck="false">' + esc(ov.template) + '</textarea>' +
      '<div class="card-note">占位符：<code>t1</code>日期 <code>t2</code>时间 <code>g1</code>通用剩余 <code>g2</code>通用总量 <code>c</code>通用已用 <code>f</code>定向已用 <code>f2</code>定向总量 <code>m</code>余额 <code>p</code>套餐名；<code>\\n</code> 换行。</div></div>';
    html += '<div class="row gap-10">' +
      '<button class="btn sm" id="ovSave">保存</button>' +
      '<button class="btn sm primary" id="ovToggle">' + (show ? '停止' : '启动') + '</button>' +
      '</div>' +
      '<div class="card-note">启动后可在任何界面显示一个可拖动的悬浮窗，实时显示套餐流量；点击悬浮窗回到 Mihomo Proxy。查询仍走本机 Go 后端，不会额外上传凭据。</div>' +
      '</section>';
    return html;
  }

  function renderUnicom(box) {
    const d = state.unicom;
    if (!d) {
      box.innerHTML = '<div class="empty">正在读取…</div>';
      loadUnicom();
      return;
    }
    const cur = d.current || null;
    const queried = ucTime(d.queried_at);
    let html = '<div class="stack">' +
      '<section class="card"><div class="card-head uc-head">' +
        '<div class="uc-head-main"><h2 class="card-title">联通流量监控</h2>' +
        '<div class="card-note" style="margin-top:2px">' +
          (queried ? '上次查询 ' + esc(queried) : '尚未查询') +
          (d.package ? ' · ' + esc(d.package) : '') +
        '</div></div>' +
        '<div class="row gap-10">' +
          '<button class="btn sm primary" id="ucQuery">查询</button>' +
          '<button class="btn sm" id="ucReset">重置</button>' +
        '</div>' +
      '</div>' +
      (d.error ? '<div class="uc-err">' + esc(d.error) + '</div>' : '') +
      '</section>';

    const genSub = cur
      ? (cur.general_total > 0
          ? '总量 ' + ucFmt(cur.general_total) + ' · 剩余 ' + ucFmt(Math.max(0, cur.general_total - cur.general_used))
          : '总量 —')
      : '';
    const freeSub = cur
      ? (cur.free_unlimited ? '定向免流包（不限量）' : (cur.free_total > 0 ? '总量 ' + ucFmt(cur.free_total) : ''))
      : '';
    html += '<div class="uc-grid">' +
      '<section class="card uc-tile"><div class="uc-label">已用通用流量</div>' +
        '<div class="uc-value">' + (cur ? ucFmt(cur.general_used) : '—') + '</div>' +
        '<div class="uc-sub">' + esc(genSub || '暂无数据') + '</div></section>' +
      '<section class="card uc-tile"><div class="uc-label">已用定向流量</div>' +
        '<div class="uc-value">' + (cur ? ucFmt(cur.free_used) : '—') + '</div>' +
        '<div class="uc-sub">' + esc(freeSub || '暂无数据') + '</div></section>' +
      '</div>';

    html += '<section class="card"><div class="card-head"><h2 class="card-title">流量监控</h2>' +
      '<span class="pill">' + (queried ? '运行 · ' + esc(queried) : '运行 —') + '</span></div>' +
      '<div class="uc-block"><div class="uc-block-title">本次查询的流量</div>' + ucDeltaText(cur, d.prev) + '</div>' +
      '<div class="uc-block"><div class="uc-block-title">首次查询流量</div>' + ucDeltaText(cur, d.first) + '</div>' +
      (d.balance ? '<div class="uc-balance">可用余额：<b>¥' + esc(d.balance) + '</b></div>' : '') +
      '<div class="card-note">「本次查询的流量」为与上一次查询的差值，「首次查询流量」为与首次查询（或点「重置」后）的差值；运营商接口有几分钟延迟，手动查询即可。</div>' +
      '</section>';

    html += '<section class="card"><div class="card-head" id="ucOnlineToggle" style="cursor:pointer"><h2 class="card-title">在线获取 Cookie</h2>' +
      '<span class="pill ' + (d.has_cookie ? 'green' : '') + '">' + (d.has_cookie ? '已登录' : '未登录') + '</span><span class="acc-caret">' + (state.ucOnlineOpen ? '▾' : '▸') + '</span></div>' +
      (state.ucOnlineOpen ? '' : '<div style="display:none">') +
      '<div class="card-note">填写联通手机号与短信验证码，由 <b>get-cookie.mxzu.net</b> 代为完成联通登录并返回 Cookie（仅在本机使用，手机号与验证码会发送给该第三方服务）。验证码在「中国联通」App 的登录页获取；AppID 点「生成」自动取。</div>' +
      '<div class="field"><label class="field-label">手机号</label>' +
      '<input class="input" id="ucOnlineMobile" inputmode="numeric" maxlength="11" placeholder="11 位联通手机号" autocomplete="off"></div>' +
      '<div class="field"><label class="field-label">验证码</label>' +
      '<input class="input" id="ucOnlineCode" inputmode="numeric" maxlength="8" placeholder="联通 App 获取的短信验证码" autocomplete="off"></div>' +
      '<div class="field"><label class="field-label">AppID</label>' +
      '<div class="uc-appid-row"><input class="input" id="ucOnlineAppId" placeholder="点右侧生成" autocomplete="off">' +
      '<button class="btn sm" id="ucGenAppId">生成</button></div></div>' +
      '<div class="row gap-10"><button class="btn primary" id="ucOnlineLogin">登录并查询</button></div>' +
      '</section>' + (state.ucOnlineOpen ? '' : '</div>');


    html += '<section class="card"><div class="card-head" id="ucCredToggle" style="cursor:pointer"><h2 class="card-title">查询凭据</h2>' +
      '<span class="pill ' + (d.configured ? 'green' : '') + '">' + (d.configured ? '已配置' : '未配置') + '</span><span class="acc-caret">' + (state.ucCredOpen ? '▾' : '▸') + '</span></div>' +
      (state.ucCredOpen ? '' : '<div style="display:none">') +
      '<div class="card-note">在联通 App 登录后，从手机里 <b>Unicom/appid</b> 文件或抓包中取出 AppID 与 token_online 填入（仅保存在本机，不会上传）。Cookie 失效或约 2 小时后会自动用这份凭据重新登录；token_online 过期后需重新获取一次。</div>' +
      '<div class="field"><label class="field-label">AppID' + (d.has_token ? '（已保存 ' + esc(d.appid) + '，留空不修改）' : '') + '</label>' +
      '<input class="input" id="ucAppId" placeholder="联通 App 的 appId" autocomplete="off"></div>' +
      '<div class="field"><label class="field-label">token_online' + (d.has_token ? '（已保存，留空不修改）' : '') + '</label>' +
      '<input class="input" id="ucToken" type="password" placeholder="登录 token" autocomplete="off"></div>' +
      '<div class="field"><label class="field-label">手机号（可选，共享套餐按号码统计）' + (d.phone ? '（当前 ' + esc(d.phone) + '）' : '') + '</label>' +
      '<input class="input" id="ucPhone" inputmode="numeric" placeholder="11 位手机号" autocomplete="off"></div>' +
      '<div class="row gap-10"><button class="btn primary" id="ucSave">保存并查询</button>' +
      '<span class="card-note" style="margin-top:0">' + (d.cookie_fresh ? '登录态有效' : (d.has_token ? '下次查询会自动登录' : '')) + '</span></div>' +
      "</section>" +
      '<button id="ucFab" title="悬浮窗设置" style="position:fixed;right:18px;bottom:110px;width:58px;height:58px;border:none;border-radius:18px;background:var(--blue);color:#fff;font-size:26px;box-shadow:0 10px 28px rgba(0,137,123,.38);z-index:60;cursor:pointer">⚙</button></div>';
    box.innerHTML = html;

    const ot = el('ucOnlineToggle'); if (ot) ot.addEventListener('click', () => { state.ucOnlineOpen = !state.ucOnlineOpen; render(); });
    const ct = el('ucCredToggle'); if (ct) ct.addEventListener('click', () => { state.ucCredOpen = !state.ucCredOpen; render(); });
    const fab = el('ucFab'); if (fab) fab.addEventListener('click', () => { openModal('联通流量悬浮窗', overlayCardHtml()); bindOverlayControls(); });
    const queryBtn = el('ucQuery');
    if (queryBtn) queryBtn.addEventListener('click', () => runUnicomQuery(queryBtn));
    const genBtn = el('ucGenAppId');
    if (genBtn) genBtn.addEventListener('click', async () => {
      genBtn.disabled = true;
      genBtn.textContent = '获取中…';
      try {
        const res = await api('/api/unicom/online/appid', { method: 'POST' });
        const inp = el('ucOnlineAppId');
        if (inp) inp.value = (res && res.appid) || '';
        toast('已生成 AppID');
      } catch (e) {
        toast(e.message);
      } finally {
        genBtn.disabled = false;
        genBtn.textContent = '生成';
      }
    });
    const onlineBtn = el('ucOnlineLogin');
    if (onlineBtn) onlineBtn.addEventListener('click', async () => {
      const mobile = ((el('ucOnlineMobile') || {}).value || '').trim();
      const code = ((el('ucOnlineCode') || {}).value || '').trim();
      const appid = ((el('ucOnlineAppId') || {}).value || '').trim();
      if (!mobile || !code || !appid) { toast('请填写手机号、验证码，并先生成 AppID'); return; }
      onlineBtn.disabled = true;
      onlineBtn.textContent = '登录中…';
      try {
        state.unicom = await api('/api/unicom/online/login', {
          method: 'POST',
          body: JSON.stringify({ mobile: mobile, code: code, appid: appid }),
        });
        toast('登录成功，正在查询');
        await runUnicomQuery(onlineBtn);
      } catch (e) {
        toast(e.message);
        onlineBtn.disabled = false;
        onlineBtn.textContent = '登录并查询';
      }
    });
    const resetBtn = el('ucReset');
    if (resetBtn) resetBtn.addEventListener('click', async () => {
      if (!confirm('重置后「本次 / 首次查询的流量」基准会清空，确定吗？')) return;
      try {
        state.unicom = await api('/api/unicom/reset', { method: 'POST' });
        renderTools();
        toast('已重置流量基准');
      } catch (e) { toast(e.message); }
    });
    const saveBtn = el('ucSave');
    if (saveBtn) saveBtn.addEventListener('click', async () => {
      const body = {};
      const appid = (el('ucAppId') || {}).value || '';
      const token = (el('ucToken') || {}).value || '';
      const phone = (el('ucPhone') || {}).value || '';
      if (appid.trim()) body.appid = appid.trim();
      if (token.trim()) body.token_online = token.trim();
      if (phone.trim()) body.phone = phone.trim();
      if (!body.appid && !body.token_online && !body.phone) { toast('请填写 AppID 或 token_online'); return; }
      saveBtn.disabled = true;
      saveBtn.textContent = '保存中…';
      try {
        state.unicom = await api('/api/unicom', { method: 'PUT', body: JSON.stringify(body) });
        toast('凭据已保存');
        await runUnicomQuery(saveBtn);
      } catch (e) {
        toast(e.message);
        saveBtn.disabled = false;
        saveBtn.textContent = '保存并查询';
      }
    });

  }

  function overlayFormValues() {
    const num = (id) => {
      const v = parseFloat((el(id) || {}).value);
      return isNaN(v) ? null : v;
    };
    return {
      font_size: num('ovFont'),
      padding: num('ovPad'),
      radius: num('ovRadius'),
      interval_min: num('ovInterval'),
      bg_color: ((el('ovBg') || {}).value || '').trim(),
      fg_color: ((el('ovFg') || {}).value || '').trim(),
      template: ((el('ovTpl') || {}).value || ''),
    };
  }

  async function saveOverlaySettings(showToast) {
    const v = overlayFormValues();
    const body = {};
    if (v.font_size != null) body.font_size = v.font_size;
    if (v.padding != null) body.padding = v.padding;
    if (v.radius != null) body.radius = v.radius;
    if (v.interval_min != null) body.interval_min = v.interval_min;
    if (v.bg_color) body.bg_color = v.bg_color;
    if (v.fg_color) body.fg_color = v.fg_color;
    if (v.template) body.template = v.template;
    state.unicomOverlay = await api('/api/unicom/overlay', { method: 'PUT', body: JSON.stringify(body) });
    if (showToast) toast('悬浮窗设置已保存');
    return state.unicomOverlay;
  }

  function bindOverlayControls() {
    const syncColor = (inpId, txtId) => {
      const inp = el(inpId), txt = el(txtId);
      if (!inp || !txt) return;
      inp.addEventListener('input', () => { txt.textContent = inp.value; });
    };
    syncColor('ovBg', 'ovBgTxt');
    syncColor('ovFg', 'ovFgTxt');

    const saveBtn = el('ovSave');
    if (saveBtn) saveBtn.addEventListener('click', async () => {
      saveBtn.disabled = true;
      try {
        await saveOverlaySettings(true);
      } catch (e) {
        toast(e.message);
      } finally {
        saveBtn.disabled = false;
      }
    });

    const toggleBtn = el('ovToggle');
    if (toggleBtn) toggleBtn.addEventListener('click', async () => {
      const hasBridge = typeof window.OverlayBridge !== 'undefined' && window.OverlayBridge;
      const running = hasBridge ? !!window.OverlayBridge.running() : false;
      toggleBtn.disabled = true;
      try {
        if (running) {
          // stopping
          try { window.OverlayBridge.stop(); } catch (e) {}
          try { await api('/api/unicom/overlay/toggle', { method: 'POST', body: JSON.stringify({ enabled: false }) }); } catch (e) {}
          await loadUnicomOverlay();
          toast('悬浮窗已停止');
        } else {
          // starting
          await saveOverlaySettings(false);
          if (hasBridge && !window.OverlayBridge.hasPermission()) {
            window.OverlayBridge.openPermission();
            toast('请先在系统设置中开启「显示在其他应用上层」，再回来点启动');
            toggleBtn.disabled = false;
            return;
          }
          try { await api('/api/unicom/overlay/toggle', { method: 'POST', body: JSON.stringify({ enabled: true }) }); } catch (e) {}
          let ok = false;
          if (hasBridge) {
            ok = window.OverlayBridge.start();
          }
          await loadUnicomOverlay();
          if (!hasBridge || !ok) {
            toast('悬浮窗服务启动失败，请检查悬浮窗权限');
          } else {
            toast('悬浮窗已启动，拖动可移动位置');
          }
        }
        if (state.tab === 'unicom') render();
      } catch (e) {
        toast(e.message);
        toggleBtn.disabled = false;
      }
    });
  }

  async function runUnicomQuery(btn) {
    if (btn) { btn.disabled = true; btn.textContent = '查询中…'; }
    try {
      state.unicom = await api('/api/unicom/query', { method: 'POST' });
      toast('查询完成');
    } catch (e) {
      toast(e.message);
      try { state.unicom = await api('/api/unicom'); } catch (err) {}
    }
    if (state.tab === 'unicom') render();
  }

  async function loadUnicom() {
    try {
      state.unicom = await api('/api/unicom');
    } catch (e) {
      state.unicom = { configured: false };
    }
    loadUnicomOverlay();
    if (state.tab === 'unicom') render();
  }

  async function loadUnicomOverlay() {
    try {
      state.unicomOverlay = await api('/api/unicom/overlay');
    } catch (e) {
      state.unicomOverlay = null;
    }
  }

  function renderSettings(box) {
    const ov = state.overview || {};
    const cfg = ov.configs || {};
    const tun = cfg.tun && typeof cfg.tun === 'object' ? cfg.tun : {};
    const running = !!ov.running;
    const rows = [
      ['混合端口', cfg['mixed-port'] != null ? cfg['mixed-port'] : '—', 'mixed-port'],
      ['SOCKS 端口', cfg['socks-port'] != null ? cfg['socks-port'] : '—', 'socks-port'],
      ['HTTP 端口', cfg['port'] != null ? cfg['port'] : '—', 'port'],
      ['允许局域网', cfg['allow-lan'] ? '开启' : '关闭', 'allow-lan'],
      ['IPv6', cfg['ipv6'] ? '开启' : '关闭', 'ipv6'],
      ['日志等级', cfg['log-level'] || '—', 'log-level'],
      ['TUN 模式', tun.enable ? '开启' : '关闭', ''],
      ['TUN 栈', state.tunStack ? (state.tunStack === 'mips' ? 'Mips' : 'gVisor') : (tun.stack || '—'), 'tun-stack'],
    ];
    let html = '<div class="stack">';
    html += '<div class="empty">暂无设置项</div></div>';
    box.innerHTML = html;
  }

  function renderLogs() {
    const box = el('logList');
    if (!box) return;
    if (!state.logs.length) { box.innerHTML = '<div class="empty">暂无日志</div>'; return; }
    box.innerHTML = state.logs.slice(-300).map((l) => {
      const lv = ['debug', 'info', 'warning', 'error'].includes(l.level) ? l.level : 'info';
      return '<div class="log-line"><span class="log-time">' + esc(l.time) + '</span>' +
        '<span class="log-level ' + lv + '">' + esc(lv.toUpperCase()) + '</span>' +
        '<span class="log-msg">' + esc(l.msg) + '</span></div>';
    }).join('');
    box.scrollTop = box.scrollHeight;
  }

  async function loadLogs(append) {
    try {
      const lastId = state.logs.length ? state.logs[state.logs.length - 1].id : 0;
      const data = await api('/api/logs?after=' + (append ? lastId : 0));
      const items = (data && data.logs) || [];
      if (append) {
        const known = new Set(state.logs.map((l) => l.id));
        items.forEach((l) => { if (!known.has(l.id)) state.logs.push(l); });
        if (state.logs.length > 500) state.logs = state.logs.slice(-500);
      } else {
        state.logs = items;
      }
      if (el('logList')) renderLogs();
      if (state.tab === 'home' && !state.homeLogPaused) renderHomeLogs();
    } catch (e) {
      // 忽略
    }
  }

  function renderHomeLogs() {
    const box = el('homeLogs');
    if (!box) return;
    if (!state.logs.length) { box.innerHTML = '<div class="empty">暂无日志</div>'; return; }
    box.innerHTML = state.logs.slice(-80).map((l) => {
      const lv = ['debug', 'info', 'warning', 'error'].includes(l.level) ? l.level : 'info';
      return '<div class="log-line"><span class="log-time">' + esc(l.time) + '</span>' +
        '<span class="log-level ' + lv + '">' + esc(lv.toUpperCase()) + '</span>' +
        '<span class="log-msg">' + esc(l.msg) + '</span></div>';
    }).join('');
    box.scrollTop = box.scrollHeight;
  }

  async function loadTunStack() {
    try {
      const ts = await api('/api/tun-stack');
      state.tunStack = ts && ts.stack === 'mips' ? 'mips' : (ts && ts.stack ? 'gvisor' : null);
    } catch (e) {
      state.tunStack = null;
    }
    if (state.tab === 'home') { render(); }
  }

  async function checkKernelUpdate() {
    const note = el('kernelUpdateNote');
    const btn = el('kernelUpdateBtn');
    if (btn) btn.disabled = true;
    if (note) note.textContent = '正在检查…';
    try {
      const res = await fetch('https://api.github.com/repos/chinalfg/mihomobox/releases/latest');
      if (!res.ok) throw new Error('检查失败 (' + res.status + ')');
      const rel = await res.json();
      const apk = (rel.assets || []).find((a) => /\.apk$/i.test(a.name));
      if (note) {
        note.innerHTML = '最新版 ' + esc(rel.tag_name || '') +
          (apk ? ' · <a href="' + esc(apk.browser_download_url) + '" target="_blank" rel="noopener">下载 APK</a>' : ' · 无 APK 附件');
      }
    } catch (e) {
      if (note) note.textContent = e.message;
    } finally {
      if (btn) btn.disabled = false;
    }
  }

  function renderLogs() {
    const box = el('logList');
    if (!box) return;
    if (!state.logs.length) { box.innerHTML = '<div class="empty">暂无日志</div>'; return; }
    box.innerHTML = state.logs.slice(-300).map((l) => {
      const lv = ['debug', 'info', 'warning', 'error'].includes(l.level) ? l.level : 'info';
      return '<div class="log-line"><span class="log-time">' + esc(l.time) + '</span>' +
        '<span class="log-level ' + lv + '">' + esc(lv.toUpperCase()) + '</span>' +
        '<span class="log-msg">' + esc(l.msg) + '</span></div>';
    }).join('');
    box.scrollTop = box.scrollHeight;
  }

  async function loadLogs(append) {
    try {
      const lastId = state.logs.length ? state.logs[state.logs.length - 1].id : 0;
      const data = await api('/api/logs?after=' + (append ? lastId : 0));
      const items = (data && data.logs) || [];
      if (append) {
        const known = new Set(state.logs.map((l) => l.id));
        items.forEach((l) => { if (!known.has(l.id)) state.logs.push(l); });
        if (state.logs.length > 500) state.logs = state.logs.slice(-500);
      } else {
        state.logs = items;
      }
      if (el('logList')) renderLogs();
      if (state.tab === 'home' && !state.homeLogPaused) renderHomeLogs();
    } catch (e) {
      // 忽略
    }
  }

  function renderHomeLogs() {
    const box = el('homeLogs');
    if (!box) return;
    if (!state.logs.length) { box.innerHTML = '<div class="empty">暂无日志</div>'; return; }
    box.innerHTML = state.logs.slice(-80).map((l) => {
      const lv = ['debug', 'info', 'warning', 'error'].includes(l.level) ? l.level : 'info';
      return '<div class="log-line"><span class="log-time">' + esc(l.time) + '</span>' +
        '<span class="log-level ' + lv + '">' + esc(lv.toUpperCase()) + '</span>' +
        '<span class="log-msg">' + esc(l.msg) + '</span></div>';
    }).join('');
    box.scrollTop = box.scrollHeight;
  }

  async function loadTunStack() {
    try {
      const ts = await api('/api/tun-stack');
      state.tunStack = ts && ts.stack === 'mips' ? 'mips' : (ts && ts.stack ? 'gvisor' : null);
    } catch (e) {
      state.tunStack = null;
    }
    if (state.tab === 'home') { render(); }
  }

  async function checkKernelUpdate() {
    const note = el('kernelUpdateNote');
    const btn = el('kernelUpdateBtn');
    if (btn) btn.disabled = true;
    if (note) note.textContent = '正在检查…';
    try {
      const res = await fetch('https://api.github.com/repos/chinalfg/mihomobox/releases/latest');
      if (!res.ok) throw new Error('检查失败 (' + res.status + ')');
      const rel = await res.json();
      const apk = (rel.assets || []).find((a) => /\.apk$/i.test(a.name));
      if (note) {
        note.innerHTML = '最新版 ' + esc(rel.tag_name || '') +
          (apk ? ' · <a href="' + esc(apk.browser_download_url) + '" target="_blank" rel="noopener">下载 APK</a>' : ' · 无 APK 附件');
      }
    } catch (e) {
      if (note) note.textContent = e.message;
    } finally {
      if (btn) btn.disabled = false;
    }
  }

  async function loadToolsData() {
    const tab = state.toolsTab;
    try {
      if (tab === 'rules') {
        const data = await api('/api/mihomo/rules');
        state.tools.rules = (data && data.rules) || [];
      } else if (tab === 'logs') {
        await loadLogs(false);
      } else if (tab === 'theme') {
        // 主题设置全部保存在本地
      } else {
        await refreshOverview();
        try {
          const ts = await api('/api/tun-stack');
          state.tunStack = ts && ts.stack === 'mips' ? 'mips' : (ts && ts.stack ? 'gvisor' : null);
        } catch (e) {
          state.tunStack = null;
        }
        try {
          const ms = await api('/api/memory-mode');
          state.memMode = ms && ms.mode ? ms.mode : null;
        } catch (e) {
          state.memMode = null;
        }
      }
    } catch (e) {
      if (tab === 'rules') state.tools.rules = [];
      if (tab !== 'logs' && tab !== 'settings') toast(e.message);
    }
    if (state.tab === 'tools' && state.toolsTab === tab) renderTools();
  }

  function render() {
    renderTabbar();
    renderHeader();
    if (state.subpage) { renderSubpage(); return; }
    if (state.tab === 'home') {
      el('view').innerHTML = renderHome();
      updateHome();
      loadHomeConns();
      renderEgress();
      updateQuota();
      loadHostOverride();
      renderHomeLogs();
    } else if (state.tab === 'proxies') {
      renderProxies();
    } else if (state.tab === 'profiles') {
      renderProfiles();
    } else if (state.tab === 'unicom') {
      renderUnicom(el('view'));
    } else if (state.tab === 'tools') {
      renderTools();
    }
  }

  function go(tab) {
    closeProfileMenu();
    if (state.homeEdit && tab !== 'home') {
      saveHomeLayout();
      state.homeEdit = false;
    }
    state.tab = tab;
    state.subpage = null;
    state.subpageParent = null;
    state.subpageStack = [];
    window.scrollTo(0, 0);
    applyBg();
  render();
    if (tab === 'home') {
      refreshOverview();
      loadProxies();
      if (!state.egress) loadEgress(false);
      loadQuota(false);
      loadTunStack();
      loadLogs(false);
    } else if (tab === 'proxies') {
      refreshOverview();
      loadProxyRes();
      loadProxies();
    } else if (tab === 'profiles') {
      loadProfiles();
    } else if (tab === 'tools') {
      loadToolsData();
    } else if (tab === 'unicom') {
      loadUnicom();
    }
  }

  document.addEventListener('change', async (ev) => {
    const cb = ev.target && ev.target.closest ? ev.target.closest('[data-grule-toggle]') : null;
    if (!cb) return;
    const idx = Number(cb.dataset.gruleToggle);
    const res = state.resources || (state.resources = {});
    const disabled = (res.disabled_global_rules || []).map(Number);
    const pos = disabled.indexOf(idx);
    if (cb.checked) {
      if (pos >= 0) disabled.splice(pos, 1);
    } else if (pos < 0) {
      disabled.push(idx);
    }
    disabled.sort((a, b) => a - b);
    res.disabled_global_rules = disabled;
    if (state.globalRules) state.globalRules.disabled = disabled;
    await saveResources();
  });

  document.addEventListener('click', async (ev) => {
    const target = ev.target;
    if (suppressClick) {
      suppressClick = false;
      ev.preventDefault();
      ev.stopPropagation();
      return;
    }

    if (state.homeEdit) {
      if (target && target.closest('#homeLayoutReset')) { resetHomeLayout(); return; }
      if (!(target && (target.closest('[data-head="layout"]') || target.closest('[data-tab]')))) return;
    }

    if (target && target.id === 'ctxMask') { closeProfileMenu(); return; }

    const pxBtn = target.closest('[data-px]');
    if (pxBtn) { handleProxyMenu(pxBtn.dataset.px); return; }

    const pmenuBtn = target.closest('[data-pmenu]');
    if (pmenuBtn) {
      const act = pmenuBtn.dataset.pmenu;
      if (act === 'more') {
        if (state.menu) { state.menu.view = 'more'; renderProfileMenu(); }
        return;
      }
      if (act === 'back') {
        if (state.menu) { state.menu.view = 'main'; renderProfileMenu(); }
        return;
      }
      handleProfileMenu(act);
      return;
    }

    const tunBtn = target.closest('[data-tun-stack]');
    if (tunBtn) {
      const next = tunBtn.dataset.tunStack;
      if (next === state.tunStack || tunBtn.disabled) return;
      tunBtn.disabled = true;
      try {
        const res = await api('/api/tun-stack', { method: 'PUT', body: JSON.stringify({ stack: next }) });
        state.tunStack = res && res.stack ? res.stack : next;
        const suffix = res && res.restarted ? '，内核重启中' : '';
        toast('TUN 栈已切换为 ' + (state.tunStack === 'mips' ? 'Mips' : 'gVisor') + suffix);
        await refreshOverview();
        if (state.tab === 'home') render();
        else if (state.tab === 'tools' && state.toolsTab === 'settings') renderTools();
        else renderHeader();
      } catch (e) {
        toast(e.message);
        tunBtn.disabled = false;
      }
      return;
    }

    const memBtn = target.closest('[data-mem-mode]');
    if (memBtn) {
      const next = memBtn.dataset.memMode;
      if (next === state.memMode || memBtn.disabled) return;
      memBtn.disabled = true;
      try {
        const res = await api('/api/memory-mode', { method: 'PUT', body: JSON.stringify({ mode: next }) });
        state.memMode = res && res.mode ? res.mode : next;
        const lbl = { off: '关闭', balanced: '均衡', low: '省内存' }[state.memMode] || state.memMode;
        toast('内存模式已切换为 ' + lbl);
        await refreshOverview();
        if (state.tab === 'tools' && state.toolsTab === 'settings') renderTools();
        else renderHeader();
      } catch (e) {
        toast(e.message);
        memBtn.disabled = false;
      }
      return;
    }

    const memRelease = target.closest('[data-mem-release]');
    if (memRelease) {
      if (memRelease.disabled) return;
      memRelease.disabled = true;
      const prevText = memRelease.textContent;
      memRelease.textContent = '释放中…';
      try {
        const res = await api('/api/memory/release', { method: 'POST' });
        const note = el('memNote');
        if (note) note.textContent = '已释放，当前 ' + (res && res.rss_mib != null ? res.rss_mib + ' MiB' : '完成');
        toast('已释放空闲内存');
        await refreshOverview();
      } catch (e) {
        toast(e.message);
      } finally {
        memRelease.disabled = false;
        memRelease.textContent = prevText;
      }
      return;
    }

    const themeModeBtn = target.closest('[data-theme-mode]');
    if (themeModeBtn) {
      state.themeMode = themeModeBtn.dataset.themeMode;
      applyTheme();
      if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      return;
    }

    const accentBtn = target.closest('[data-accent]');
    if (accentBtn) {
      state.accent = accentBtn.dataset.accent;
      applyTheme();
      if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      return;
    }

    if (target.closest('[data-pure-black]')) {
      state.pureBlack = !state.pureBlack;
      applyTheme();
      if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      return;
    }

    const scaleBtn = target.closest('[data-text-scale]');
    if (scaleBtn) {
      state.textScale = scaleBtn.dataset.textScale;
      applyTheme();
      if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      return;
    }

    if (target.closest('#coreSwitchBtn')) { openCoreModal(); return; }

    const coreDel = target.closest('[data-core-del]');
    if (coreDel) {
      const id = coreDel.dataset.coreDel;
      if (!confirm('确定删除这个内核文件吗？')) return;
      coreDel.disabled = true;
      try {
        await api('/api/cores/' + encodeURIComponent(id), { method: 'DELETE' });
        toast('已删除内核');
        await refreshOverview();
        await openCoreModal();
      } catch (e) {
        toast(e.message);
        coreDel.disabled = false;
      }
      return;
    }

    const corePick = target.closest('[data-core-pick]');
    if (corePick) {
      const id = corePick.dataset.corePick;
      const cur = (state.cores && state.cores.current) || '';
      if (id === cur || corePick.disabled || state.coreSwitching) return;
      const prevOverview = state.overview;
      state.coreSwitching = true;
      // 乐观更新选中态与顶部内核状态，后端重启内核在后台执行，页面立即响应。
      if (state.cores) {
        state.cores = Object.assign({}, state.cores, { current: id });
        renderCoreModal();
      }
      const picked = ((state.cores && state.cores.cores) || []).find((c) => c.id === id);
      state.overview = Object.assign({}, state.overview, {
        core: { id: id, name: (picked && picked.name) || 'Dance RS+Smart+钉钉直连', builtin: false },
        version: ''
      });
      updateHeaderSub();
      try {
        const res = await api('/api/cores/current', { method: 'PUT', body: JSON.stringify({ id: id }) });
        toast(res && res.restarting ? '已切换内核，正在重启…' : '已切换内核');
        state.coreSwitching = false;
        setTimeout(() => { refreshOverview(); openCoreModal(); }, 1800);
      } catch (e) {
        toast(e.message);
        if (state.cores) {
          state.cores = Object.assign({}, state.cores, { current: cur });
          renderCoreModal();
        }
        state.overview = prevOverview;
        updateHeaderSub();
        state.coreSwitching = false;
      }
      return;
    }

    const tabBtn = target.closest('[data-tab]');
    if (tabBtn) { closeProfileMenu(); go(tabBtn.dataset.tab); return; }

    const headBtn = target.closest('[data-head]');
    if (headBtn) {
      const act = headBtn.dataset.head;
      if (act === 'theme') {
        setTheme(state.theme === 'dark' ? 'light' : 'dark');
        if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
        if (state.tab === 'home') updateHome();
        return;
      }
      if (act === 'logs') { state.toolsTab = 'logs'; go('tools'); return; }
      if (act === 'settings') { state.toolsTab = 'settings'; go('tools'); return; }
      if (act === 'resources') { openResources(); return; }
      if (act === 'addprofile') { openImportModal(); return; }
      if (act === 'custom') { openProxyMenu(); return; }
      if (act === 'layout') { toggleHomeEdit(); return; }
      if (act === 'back') {
        if (state.subpageStack && state.subpageStack.length) {
          state.subpage = state.subpageStack.pop();
          state.subpageParent = null;
        } else {
          state.subpage = null;
          state.subpageParent = null;
          state.resProfile = '';
          state.extendProfile = '';
          state.globalRules = null;
        }
        window.scrollTo(0, 0);
        render();
        if (state.subpage === 'extend' || state.subpage === 'res-globalrules') loadGlobalRules();
        return;
      }
    }

    const subBtn = target.closest('[data-subpage]');
    if (subBtn) {
      if (state.subpage) state.subpageStack.push(state.subpage);
      state.subpage = subBtn.dataset.subpage;
      window.scrollTo(0, 0);
      render();
      if (state.subpage === 'extend' || state.subpage === 'res-globalrules') loadGlobalRules();
      return;
    }

    const addBtn = target.closest('[data-res-add]');
    if (addBtn) {
      const kind = addBtn.dataset.resAdd;
      if (kind === 'rule') openRuleModal(-1);
      else if (kind === 'grule') openGlobalRuleModal(-1);
      else if (kind === 'script') openScriptModal(-1);
      else if (kind === 'script-file') importScriptFromFile();
      else if (kind === 'script-url') openImportScriptUrlModal();
      else if (kind === 'provider') openProviderModal(-1);
      else if (kind === 'filter') openFilterModal(-1);
      else if (kind === 'icon') openIconModal();
      return;
    }

    const scriptToggle = target.closest('[data-script-toggle]');
    if (scriptToggle) {
      const idx = Number(scriptToggle.dataset.scriptToggle);
      const list = scriptList();
      if (list[idx]) {
        list[idx].enabled = scriptToggle.checked;
        await saveResources();
      }
      return;
    }

    const scriptMove = target.closest('[data-script-move]');
    if (scriptMove) {
      const idx = Number(scriptMove.dataset.scriptMove);
      const list = scriptList();
      if (idx > 0 && list[idx]) {
        const tmp = list[idx - 1];
        list[idx - 1] = list[idx];
        list[idx] = tmp;
        await saveResources();
      }
      return;
    }

    const scriptDel = target.closest('[data-script-del]');
    if (scriptDel) {
      const idx = Number(scriptDel.dataset.scriptDel);
      const list = scriptList();
      if (list[idx] && confirm('确定删除脚本「' + (list[idx].name || '未命名') + '」吗？')) {
        list.splice(idx, 1);
        await saveResources();
      }
      return;
    }

    const scriptSync = target.closest('[data-script-sync]');
    if (scriptSync) {
      await syncScript(Number(scriptSync.dataset.scriptSync));
      return;
    }

    const extScriptBtn = target.closest('[data-ext-script]');
    if (extScriptBtn) { openExtendScriptPicker(); return; }

    const extPresetBtn = target.closest('[data-ext-preset]');
    if (extPresetBtn) { openPresetModal(); return; }

    const gdelBtn = target.closest('[data-grule-del]');
    if (gdelBtn) {
      const idx = Number(gdelBtn.dataset.gruleDel);
      if (!confirm('确定删除这条全局规则吗？')) return;
      const list = ((state.globalRules && state.globalRules.rules) || []).slice();
      if (idx < 0 || idx >= list.length) return;
      list.splice(idx, 1);
      const previous = ((state.globalRules.disabled || []).map(Number))
        .filter((d) => d !== idx).map((d) => (d > idx ? d - 1 : d));
      await saveGlobalRules(list, previous);
      return;
    }

    const editBtn = target.closest('[data-res-edit]');
    if (editBtn) {
      const kind = editBtn.dataset.resEdit;
      const index = Number(editBtn.dataset.index);
      if (kind === 'rule') openRuleModal(index);
      else if (kind === 'grule') openGlobalRuleModal(index);
      else if (kind === 'script') openScriptModal(index);
      else if (kind === 'provider') openProviderModal(index);
      else if (kind === 'filter') openFilterModal(index);
      return;
    }

    const delIconBtn = target.closest('[data-res-del]');
    if (delIconBtn) {
      if (delIconBtn.dataset.resDel === 'icon') {
        const idx = Number(delIconBtn.dataset.index);
        if (!confirm('确定删除这个图标集吗？')) return;
        (state.resources.icon_sets || []).splice(idx, 1);
        saveResources();
      }
      return;
    }

    const proxyFilterBtn = target.closest('[data-proxy-filter]');
    if (proxyFilterBtn) {
      state.proxyFilter = proxyFilterBtn.dataset.proxyFilter;
      renderProxies();
      return;
    }

    if (target.closest('#toolLogBtn')) {
      openModal('日志', '<div class="row between"><span class="card-note" style="margin-top:0">内核日志 · 实时刷新</span>' +
        '<button class="btn sm" id="clearLogView">清空视图</button></div>' +
        '<div class="log-list" id="logList"></div>');
      renderLogs();
      const cb = el('clearLogView');
      if (cb) cb.addEventListener('click', () => { state.logs = []; renderLogs(); });
      return;
    }
    const goBtn = target.closest('[data-go]');
    if (goBtn) { go(goBtn.dataset.go); return; }
    if (target.closest('#mkModeCard')) {
      openModal('切换代理模式', '<div class="mk-sheet">' +
        [['rule','Rule'],['global','Global'],['direct','Direct']].map((m) =>
          '<button class="mk-sheet-row" data-mode="' + m[0] + '">' + m[1] + '</button>').join('') +
        '</div><button class="mk-sheet-cancel" id="mkSheetCancel">取消</button>');
      return;
    }
    if (target.closest('#mkTunCard')) {
      openModal('切换 TUN Stack', '<div class="mk-sheet">' +
        '<button class="mk-sheet-row" data-tun-stack="gvisor">gVisor</button>' +
        '<button class="mk-sheet-row" data-tun-stack="mips">MIPS</button>' +
        '</div><button class="mk-sheet-cancel" id="mkSheetCancel">取消</button>');
      return;
    }
    if (target.closest('#mkSheetCancel')) { closeModal(); return; }
    const quickBtn = target.closest('[data-quick]');
    if (quickBtn) {
      const act = quickBtn.dataset.quick;
      quickBtn.disabled = true;
      try {
        if (act === 'restart') {
          await api('/api/core/restart', { method: 'POST' });
          toast('内核已重启');
          await refreshOverview();
        } else if (act === 'validate') {
          const data = await api('/api/profiles');
          const list = (data && data.profiles) || [];
          const active = list.find((x) => x.active) || list[0];
          if (!active) throw new Error('还没有配置可校验');
          const raw = await api('/api/profiles/' + encodeURIComponent(active.name) + '/raw');
          const content = raw && (raw.content != null ? raw.content : raw);
          if (!content || !String(content).trim()) throw new Error('配置「' + active.name + '」内容为空');
          await refreshOverview();
          toast('配置「' + active.name + '」校验通过');
        } else if (act === 'refresh-sub') {
          const data = await api('/api/profiles');
          const list = (data && data.profiles) || [];
          const active = list.find((x) => x.active) || list[0];
          if (!active) throw new Error('还没有配置');
          if (!active.source_url) throw new Error('当前配置没有订阅链接');
          await api('/api/profiles/' + encodeURIComponent(active.name) + '/refresh', { method: 'POST' });
          toast('订阅已更新');
          await refreshOverview();
          loadQuota(false);
        }
      } catch (e) {
        toast(e.message);
      } finally {
        quickBtn.disabled = false;
      }
      return;
    }

    if (target.closest('#egressToggle')) {
      state.egressHidden = !state.egressHidden;
      try { localStorage.setItem('mihomo-egress-hidden', state.egressHidden ? '1' : '0'); } catch (e) { /* ignore */ }
      renderEgress();
      toast(state.egressHidden ? '出口已隐藏' : '出口已显示');
      return;
    }

    if (target.closest('#homeLogToggle')) { state.homeLogOpen = state.homeLogOpen === false ? true : false; render(); return; }
    if (target.closest('#homeLogCopy')) {
      const text = state.logs.slice(-80).map((l) => (l.time || '') + ' [' + (l.level || 'info') + '] ' + (l.msg || '')).join('\n');
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(() => toast('日志已复制')).catch(() => toast('复制失败'));
      } else { toast('复制失败'); }
      return;
    }
    if (target.closest('#homeLogPause')) {
      state.homeLogPaused = !state.homeLogPaused;
      const btn = el('homeLogPause');
      if (btn) btn.textContent = state.homeLogPaused ? '继续' : '暂停';
      if (!state.homeLogPaused) loadLogs(true);
      return;
    }
    if (target.closest('#homeLogClear')) {
      state.logs = [];
      renderHomeLogs();
      return;
    }

    if (target.closest('#agPower')) { const t = el('coreToggle'); if (t) t.click(); return; }
    if (target.closest('#coreToggle')) {
      const running = !!(state.overview && state.overview.running);
      try {
        await api('/api/core/' + (running ? 'stop' : 'start'), { method: 'POST' });
        toast(running ? '内核已停止' : '内核已启动');
        await refreshOverview();
        renderHeader();
      } catch (e) {
        toast(e.message);
      }
      return;
    }

    if (target.closest('#refreshNet')) {
      loadEgress(true);
      refreshOverview();
      toast('已刷新');
      return;
    }

    if (target.closest('#quotaEdit')) { openQuotaModal(); return; }
    if (target.closest('#quotaRefresh')) { loadQuota(true); return; }

    const modeBtn = target.closest('[data-mode]');
    if (modeBtn) { setMode(modeBtn.dataset.mode); return; }

    if (target.closest('#kernelUpdateBtn')) { checkKernelUpdate(); return; }

    if (target.closest('#activeConnsCard')) { openConnsModal(); return; }
    if (target.closest('#homeQuotaCard')) { openHomeQuotaModal(); return; }
    if (target.closest('#homeWarningsShortcut')) { openWarningsModal(); return; }
    if (target.closest('#homeHostSwitch')) { toggleHomeHost(); return; }
    if (target.closest('#homeHostCard')) { openHomeHostModal(); return; }

    if (target.closest('#connToggle')) {
      state.homeAcc.conns = !state.homeAcc.conns;
      state.homeConnsOpen = !!state.homeAcc.conns;
      try {
        localStorage.setItem('mihomo-home-acc', JSON.stringify(state.homeAcc));
        localStorage.setItem('mihomo-home-conns-open', state.homeConnsOpen ? '1' : '0');
      } catch (e) { /* ignore */ }
      render();
      return;
    }

    if (target.closest('#homeConnsAll')) {
      state.homeConnsAll = !state.homeConnsAll;
      const b = el('homeConnsAll');
      if (b) b.textContent = state.homeConnsAll ? '收起' : '查看全部';
      loadHomeConns();
      return;
    }

    const homeConn = target.closest('[data-home-conn]');
    if (homeConn && !target.closest('[data-conn-copy]') && !target.closest('[data-conn-close]')) {
      const id = homeConn.dataset.homeConn;
      state.expandedConn = state.expandedConn === id ? null : id;
      loadHomeConns();
      return;
    }

    if (target.closest('#paramsToggle')) { state.paramsOpen = state.paramsOpen === false ? true : false; renderTools(); return; }
    const prefRow = target.closest('[data-pref]');
    if (prefRow) {
      if (prefRow.dataset.pref === 'delay-timeout') {
        let cur = 3000;
        try { cur = Number(localStorage.getItem('mihomo-delay-timeout')) || 5000; } catch (e) {}
        const input = prompt('延迟测试超时（毫秒，1000-15000）', String(cur));
        if (input === null) return;
        const v = Number(input);
        if (!Number.isFinite(v) || v < 1000 || v > 15000) { toast('超时需在 1000-15000 毫秒之间'); return; }
        try { localStorage.setItem('mihomo-delay-timeout', String(Math.round(v))); } catch (e) {}
        toast('延迟测试超时已设为 ' + Math.round(v) + ' ms');
        renderTools();
      }
      return;
    }
    const cfgRow = target.closest('[data-cfg]');
    if (cfgRow) {
      const key = cfgRow.dataset.cfg;
      const cfg = (state.overview && state.overview.configs) || {};
      let val;
      if (key === 'allow-lan' || key === 'ipv6') val = !cfg[key];
      else if (key === 'log-level') { const lv = ['debug','info','warning','error','silent']; val = lv[(lv.indexOf(cfg[key] || 'info') + 1) % lv.length]; }
      else if (key === 'tun-stack') { const next = state.tunStack === 'mips' ? 'gvisor' : 'mips'; try { await api('/api/tun-stack', { method: 'PUT', body: JSON.stringify({ stack: next }) }); state.tunStack = next; toast('TUN 栈已切换，内核重启中'); renderTools(); } catch (e) { toast(e.message); } return; }
      else { const input = prompt('输入新端口（0-65535，保存后重启内核）', String(cfg[key] || '')); if (input === null) return; val = Number(input); if (!Number.isInteger(val) || val < 0 || val > 65535) { toast('端口无效'); return; } }
      try { await api('/api/mihomo/configs', { method: 'PATCH', body: JSON.stringify({ [key]: val }) }); toast('已保存，内核重启中'); setTimeout(async () => { await refreshOverview(); renderTools(); }, 2500); } catch (e) { toast(e.message); }
      return;
    }
    const accBtn = target.closest('[data-acc]');
    if (accBtn && !target.closest('button')) {
      const key = accBtn.dataset.acc;
      if (key.indexOf('home-') === 0) {
        const name = key.slice(5);
        state.homeAcc[name] = !state.homeAcc[name];
        state.homeConnsOpen = !!state.homeAcc.conns;
        try {
          localStorage.setItem('mihomo-home-acc', JSON.stringify(state.homeAcc));
          localStorage.setItem('mihomo-home-conns-open', state.homeConnsOpen ? '1' : '0');
        } catch (e) { /* ignore */ }
        render();
        return;
      }
      if (key.indexOf('tools-') === 0) {
        state.toolsTab = state.toolsTab === key.slice(6) ? '' : key.slice(6);
        renderTools();
        loadToolsData();
        return;
      }
      if (key.indexOf('profile-') === 0) {
        const idx = Number(key.slice(8));
        const item = state.profiles && (state.profiles.profiles || [])[idx];
        if (item) {
          const wasOpen = state.profileOpen === item.name || (state.profileOpen === null && item.active);
          state.profileOpen = wasOpen ? '' : item.name;
          renderProfiles();
        }
        return;
      }
    }

    const connCopy = target.closest('[data-conn-copy]');
    if (connCopy) {
      const text = connCopy.dataset.connCopy;
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(() => toast('已复制 ' + text)).catch(() => toast(text));
      } else { toast(text); }
      return;
    }

    const connClose = target.closest('[data-conn-close]');
    if (connClose) {
      try {
        await api('/api/mihomo/connections/' + encodeURIComponent(connClose.dataset.connClose), { method: 'DELETE' });
        toast('已关闭此会话');
        state.expandedConn = null;
        await loadHomeConns();
      } catch (e) { toast(e.message); }
      return;
    }

    const testBtn = target.closest('[data-test-group]');
    if (testBtn) { testGroup(Number(testBtn.dataset.testGroup)); return; }

    const groupToggle = target.closest('[data-group-toggle]');
    if (groupToggle) {
      const g = state.proxyGroups[Number(groupToggle.dataset.groupToggle)];
      if (!g) return;
      if (state.unfold.has(g.name)) state.unfold.delete(g.name);
      else state.unfold.add(g.name);
      saveUnfold();
      renderProxies();
      return;
    }

    const nodeBtn = target.closest('[data-node]');
    if (nodeBtn) {
      const parts = nodeBtn.dataset.node.split(':');
      selectNode(Number(parts[0]), Number(parts[1]));
      return;
    }

    const profileBtn = target.closest('[data-profile-act]');
    if (profileBtn) {
      handleProfileAction(profileBtn.dataset.profileAct, Number(profileBtn.dataset.index));
      return;
    }

    const coreBtn = target.closest('[data-core-action]');
    if (coreBtn) {
      const act = coreBtn.dataset.coreAction;
      if (act === 'refresh') { loadToolsData(); return; }
      coreBtn.disabled = true;
      try {
        await api('/api/core/' + act, { method: 'POST' });
        toast(act === 'restart' ? '内核已重启' : (act === 'stop' ? '内核已停止' : '内核已启动'));
        await refreshOverview();
        renderHeader();
        loadToolsData();
      } catch (e) {
        toast(e.message);
        coreBtn.disabled = false;
      }
      return;
    }
  });

  async function openResources(profile) {
    closeProfileMenu();
    state.subpage = 'resources';
    state.subpageStack = [];
    state.resProfile = profile || '';
    state.resources = null;
    window.scrollTo(0, 0);
    render();
    await loadResources();
  }

  async function loadResources() {
    try {
      const q = state.resProfile ? '?profile=' + encodeURIComponent(state.resProfile) : '';
      const data = await api('/api/resources' + q);
      state.resources = data.resources || {};
      if (data.profile) state.resProfile = data.profile;
      if (state.subpage) { renderHeader(); renderSubpage(); }
    } catch (e) {
      toast(e.message);
      state.subpage = null;
      render();
    }
  }

  function renderSubpage() {
    if (!state.resources) {
      el('view').innerHTML = '<div class="card"><div class="empty">正在加载配置资源…</div></div>';
      return;
    }
    if (state.subpage === 'resources') return renderResources();
    if (state.subpage === 'extend') return renderExtend();
    if (state.subpage === 'res-globalrules') return renderResGlobalRules();
    if (state.subpage === 'res-rules') return renderResRules();
    if (state.subpage === 'res-scripts') return renderResScripts();
    if (state.subpage === 'res-proxies') return renderResProxies();
    if (state.subpage === 'res-providers') return renderResProviders();
    if (state.subpage === 'res-filters') return renderResFilters();
    if (state.subpage === 'res-icons') return renderResIcons();
  }

  function resMenuRow(key, icon, label, count) {
    return '<button class="res-item" data-subpage="res-' + key + '">' +
      '<span class="res-icon">' + svg(icon) + '</span>' +
      '<span class="res-label">' + label + '</span>' +
      (count != null ? '<span class="res-count">' + count + '</span>' : '') +
      svg('chev', 'chev') +
      '</button>';
  }

  function renderResources() {
    const r = state.resources || {};
    const count = (list) => (Array.isArray(list) ? list.length : 0);
    let html = '<div class="stack">';
    html += '<div class="res-note">仅作用于当前配置「' + esc(state.resProfile || '—') + '」，保存后会自动重新生成配置并重启内核。</div>';
    html += '<div class="res-section-title">基础</div>' +
      '<div class="card res-menu">' +
      resMenuRow('rules', 'rules', '附加规则', count(r.added_rules)) +
      resMenuRow('scripts', 'code', '脚本', count(r.scripts)) +
      '</div>';
    html += '<div class="res-section-title">进阶</div>' +
      '<div class="card res-menu">' +
      resMenuRow('proxies', 'globe', '代理', null) +
      resMenuRow('providers', 'providers', '规则集', count(r.rule_providers)) +
      resMenuRow('filters', 'filter', '筛选', count(r.filters)) +
      resMenuRow('icons', 'image', '图标集', count(r.icon_sets)) +
      '</div>';
    html += '<div class="res-note">这些资源作为覆盖层合并在订阅配置之上，不会改写原始 YAML；「编辑 YAML」里看到的仍是订阅原文。</div>';
    html += '</div>';
    el('view').innerHTML = html;
  }

  async function openExtend(profile) {
    closeProfileMenu();
    state.subpage = 'extend';
    state.subpageParent = null;
    state.subpageStack = [];
    state.resProfile = profile || '';
    state.resources = null;
    state.globalRules = null;
    window.scrollTo(0, 0);
    render();
    await loadResources();
    await loadGlobalRules();
  }

  async function loadGlobalRules() {
    try {
      const q = state.resProfile ? '?profile=' + encodeURIComponent(state.resProfile) : '';
      const data = await api('/api/global-rules' + q);
      state.globalRules = data || { rules: [], disabled: [] };
      if (!state.resProfile && data && data.profile) state.resProfile = data.profile;
      if (state.subpage === 'extend' || state.subpage === 'res-globalrules') {
        renderHeader();
        renderSubpage();
      }
    } catch (e) {
      toast(e.message);
    }
  }

  function enabledScriptInfo() {
    const list = (state.resources && state.resources.scripts) || [];
    const enabled = list.filter((s) => s.enabled);
    if (!enabled.length) return null;
    return { first: enabled[0], count: enabled.length };
  }

  function ruleRow(r, i) {
    return '<button class="res-row" data-res-edit="rule" data-index="' + i + '">' +
      '<span class="res-row-main">' +
        '<span class="res-row-title"><span class="rule-type">' + esc(r.type) + '</span>' +
        '<span class="res-row-value">' + esc(r.value) + '</span></span>' +
        '<span class="res-row-sub">→ ' + esc(r.target) +
        (r.no_resolve ? ' · no-resolve' : '') +
        ' · ' + (r.position === 'append' ? '后置' : '前置') + '</span>' +
      '</span>' + svg('edit', 'res-row-edit') +
      '</button>';
  }

  function renderExtend() {
    if (!state.resources) {
      el('view').innerHTML = '<div class="card"><div class="empty">正在加载扩展配置…</div></div>';
      return;
    }
    const r = state.resources;
    const rules = r.added_rules || [];
    const script = enabledScriptInfo();
    const scriptLabel = !script ? '无' : (script.count > 1 ? script.count + ' 个脚本' : (script.first.name || '未命名脚本'));
    let html = '<div class="stack">';
    html += '<div class="res-section-title">脚本</div>' +
      '<div class="card res-menu">' +
        '<button class="res-item" data-ext-script>' +
          '<span class="res-label">扩展脚本</span>' +
          '<span class="ext-value">' + esc(scriptLabel) + '</span>' + svg('updown', 'ext-updown') +
        '</button>' +
        '<button class="res-item" data-subpage="res-scripts">' +
          '<span class="res-label">前往配置脚本</span>' + svg('chev', 'chev') +
        '</button>' +
      '</div>';
    html += '<div class="ext-section-head">' +
        '<div class="ext-head-text"><div class="ext-title">附加规则</div>' +
        '<div class="ext-sub">在脚本之后插入，排在配置规则前面</div></div>' +
        '<button class="icon-btn plain" data-ext-preset title="规则预设">' + svg('preset') + '</button>' +
        '<button class="icon-btn plain" data-res-add="rule" title="添加规则">' + svg('plus') + '</button>' +
      '</div>';
    if (!rules.length) {
      html += '<div class="card"><div class="empty">还没有附加规则。点击右上角 + 添加单条规则，或使用预设快速添加。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">' + rules.map(ruleRow).join('') + '</div></section>';
    }
    const g = state.globalRules;
    const total = g && Array.isArray(g.rules) ? g.rules.length : 0;
    const disabled = g && Array.isArray(g.disabled) ? g.disabled.map(Number) : [];
    const enabledCount = total ? g.rules.filter((_, idx) => disabled.indexOf(idx) < 0).length : 0;
    html += '<div class="card res-menu">' +
      '<button class="res-item" data-subpage="res-globalrules">' +
        '<span class="res-label">控制全局附加规则</span>' +
        (total ? '<span class="res-count">' + enabledCount + '/' + total + '</span>' : '') +
        svg('chev', 'chev') +
      '</button></div>';
    html += '</div>';
    el('view').innerHTML = html;
  }

  function openExtendScriptPicker() {
    const scripts = state.resources.scripts || (state.resources.scripts = []);
    const current = scripts.findIndex((s) => s.enabled);
    let html = '<div class="pick-list">' +
      '<button class="pick-row' + (current < 0 ? ' active' : '') + '" data-pick-script="-1">' +
        '<span class="pick-name">无</span>' + (current < 0 ? svg('check', 'pick-check') : '') + '</button>';
    scripts.forEach((s, i) => {
      html += '<button class="pick-row' + (i === current ? ' active' : '') + '" data-pick-script="' + i + '">' +
        '<span class="pick-name">' + esc(s.name || ('脚本 ' + (i + 1))) + '</span>' +
        (i === current ? svg('check', 'pick-check') : '') + '</button>';
    });
    html += '</div>' +
      '<div class="modal-actions"><button class="btn" id="pickCancel">取消</button>' +
      '<button class="btn" id="pickImport">' + svg('upload') + '导入文件</button>' +
      '<button class="btn primary" id="pickManage">管理脚本</button></div>';
    openModal('扩展脚本', html);
    el('pickCancel').addEventListener('click', closeModal);
    el('pickImport').addEventListener('click', () => {
      closeModal();
      scriptUploadInput(async (file, content) => {
        if (!content.trim()) { toast('文件内容为空'); return; }
        await api('/api/resources/script/check', { method: 'POST', body: JSON.stringify({ content: content }) });
        const list = scriptList();
        list.forEach((s) => { s.enabled = false; });
        const name = uniqueName(fileStem(file.name), list.map((s) => s.name || ''));
        list.push({ name: name, enabled: true, content: content, url: '' });
        await saveResources();
        toast('已导入并启用「' + name + '」');
      });
    });
    el('pickManage').addEventListener('click', () => {
      closeModal();
      state.subpageStack.push('extend');
      state.subpage = 'res-scripts';
      window.scrollTo(0, 0);
      render();
    });
    $$('[data-pick-script]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const idx = Number(btn.dataset.pickScript);
        scripts.forEach((s, i) => { s.enabled = (i === idx); });
        closeModal();
        await saveResources();
      });
    });
  }

  const RULE_PRESETS = [
    { name: '屏蔽 QUIC', rules: ['AND,((NETWORK,UDP),(DST-PORT,443)),REJECT-DROP'] },
    { name: '屏蔽 STUN', rules: ['AND,((NETWORK,UDP),(DST-PORT,3478/19302)),REJECT-DROP'] },
    { name: '屏蔽 DNS over TLS', rules: ['DST-PORT,853,REJECT'] },
    { name: '防止代理回环', rules: [
      'IP-CIDR,127.0.0.0/8,REJECT,no-resolve',
      'IP-CIDR,0.0.0.0/32,REJECT,no-resolve',
      'IP-CIDR6,::1/128,REJECT,no-resolve',
      'IP-CIDR6,::/128,REJECT,no-resolve',
      'AND,((IN-TYPE,TUN),(DST-PORT,853)),REJECT',
    ] },
    { name: '局域网直连', rules: ['GEOSITE,private,DIRECT', 'GEOIP,LAN,DIRECT,no-resolve'] },
    { name: 'Apple 与 Microsoft 直连', rules: ['GEOSITE,apple,DIRECT', 'GEOSITE,microsoft,DIRECT'] },
    { name: 'BT 下载直连', rules: [
      'GEOSITE,category-public-tracker,DIRECT',
      'GEOSITE,category-pt,DIRECT',
      'PROCESS-NAME-REGEX,(?i)^(qbittorrent|transmission.*|deluge.*|aria2c|motrix|utorrent|bitcomet)(\\.exe)?$,DIRECT',
    ] },
  ];

  function parseRuleLine(line) {
    const parts = String(line).split(',');
    const type = (parts.shift() || '').trim();
    let noResolve = false;
    if (parts.length && parts[parts.length - 1].trim() === 'no-resolve') {
      noResolve = true;
      parts.pop();
    }
    const target = (parts.pop() || '').trim();
    const value = parts.join(',').trim();
    return { type: type, value: value, target: target, no_resolve: noResolve, position: 'prepend' };
  }

  function openPresetModal() {
    let html = '<div class="pick-list">';
    RULE_PRESETS.forEach((p, i) => {
      html += '<label class="preset-row">' +
        '<input type="checkbox" class="preset-check" data-preset="' + i + '">' +
        '<span class="preset-main"><span class="preset-name">' + esc(p.name) + '</span>' +
        '<span class="preset-rules">' + p.rules.map((x) => esc(x)).join('<br>') + '</span>' +
        '</span></label>';
    });
    html += '</div>' +
      '<div class="modal-actions"><button class="btn" id="presetCancel">取消</button>' +
      '<button class="btn primary" id="presetSave">添加所选</button></div>';
    openModal('规则预设', html);
    el('presetCancel').addEventListener('click', closeModal);
    el('presetSave').addEventListener('click', async () => {
      const picked = $$('[data-preset]').filter((x) => x.checked).map((x) => Number(x.dataset.preset));
      if (!picked.length) { toast('请选择至少一个预设'); return; }
      const list = state.resources.added_rules || (state.resources.added_rules = []);
      picked.forEach((i) => {
        RULE_PRESETS[i].rules.forEach((line) => list.push(parseRuleLine(line)));
      });
      closeModal();
      await saveResources();
    });
  }

  function renderResGlobalRules() {
    const g = state.globalRules;
    if (!g) {
      el('view').innerHTML = '<div class="card"><div class="empty">正在加载全局规则…</div></div>';
      return;
    }
    const rules = g.rules || [];
    const disabledSet = new Set((g.disabled || []).map(Number));
    let html = '<div class="stack">';
    html += '<section class="card res-menu">' +
      '<button class="res-item" data-subpage="res-rules" data-parent="res-globalrules">' +
        '<span class="res-label">前往配置附加规则</span>' + svg('chev', 'chev') +
      '</button></section>';
    html += '<div class="res-section-title">全局附加规则</div>' +
      '<button class="btn primary block" data-res-add="grule">' + svg('plus') + '添加全局规则</button>';
    if (!rules.length) {
      html += '<div class="card"><div class="empty">还没有全局附加规则。全局规则对所有配置生效，可在这里为当前配置单独开关。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">';
      rules.forEach((r, i) => {
        const on = !disabledSet.has(i);
        html += '<div class="grule-row">' +
          '<input class="grule-check" type="checkbox" data-grule-toggle="' + i + '"' + (on ? ' checked' : '') + ' title="对当前配置启用">' +
          '<button class="grule-main" data-res-edit="grule" data-index="' + i + '">' +
            '<span class="res-row-title"><span class="rule-type">' + esc(r.type) + '</span>' +
            '<span class="res-row-value">' + esc(r.value) + '</span></span>' +
            '<span class="res-row-sub">→ ' + esc(r.target) + (r.no_resolve ? ' · no-resolve' : '') + '</span>' +
          '</button>' +
          '<button class="icon-btn" data-grule-del="' + i + '" title="删除">' + svg('trash') + '</button>' +
          '</div>';
      });
      html += '</div></section>';
    }
    html += '<div class="res-note">全局附加规则插在所有配置的脚本之后、配置规则之前；开关只影响当前配置「' + esc(state.resProfile || '—') + '」。</div></div>';
    el('view').innerHTML = html;
  }

  async function saveGlobalRules(rules, disabled) {
    try {
      const out = await api('/api/global-rules', {
        method: 'PUT',
        body: JSON.stringify({ profile: state.resProfile, rules: rules }),
      });
      const nextDisabled = disabled || (state.globalRules && state.globalRules.disabled) || [];
      state.globalRules = {
        profile: (out && out.profile) || state.resProfile,
        rules: (out && out.rules) || rules,
        disabled: nextDisabled,
      };
      if (disabled) {
        if (!state.resources) state.resources = {};
        state.resources.disabled_global_rules = disabled;
        const saved = await api('/api/resources', {
          method: 'PUT',
          body: JSON.stringify({ profile: state.resProfile, resources: state.resources }),
        });
        state.resources = saved.resources || state.resources;
      }
      if (out && out.warnings && out.warnings.length) toast(out.warnings.join('；'));
      else toast(out && out.restarted ? '已保存并重启内核' : '已保存');
      renderHeader();
      renderSubpage();
      return true;
    } catch (e) {
      toast(e.message);
      return false;
    }
  }

  function openGlobalRuleModal(index) {
    const g = state.globalRules || (state.globalRules = { rules: [], disabled: [] });
    const rules = g.rules || [];
    const editing = index >= 0 && rules[index] ? rules[index] : null;
    const current = editing || { type: 'DOMAIN-SUFFIX', value: '', target: 'DIRECT', no_resolve: false };
    const typeList = RULE_TYPES.indexOf(current.type) >= 0 ? RULE_TYPES : [current.type].concat(RULE_TYPES);
    const typeOptions = typeList.map((t) =>
      '<option value="' + t + '"' + (t === current.type ? ' selected' : '') + '>' + t + '</option>').join('');
    openModal(editing ? '编辑全局规则' : '添加全局规则',
      '<div class="field"><label class="field-label">规则类型</label><select class="input" id="gruleType">' + typeOptions + '</select></div>' +
      '<div class="field"><label class="field-label">匹配内容</label>' +
      '<input class="input" id="gruleValue" placeholder="example.com" value="' + esc(current.value) + '"></div>' +
      '<div class="field"><label class="field-label">目标策略</label>' +
      '<input class="input" id="gruleTarget" placeholder="DIRECT / REJECT / 代理组名" value="' + esc(current.target) + '"></div>' +
      '<label class="check-line"><input type="checkbox" id="gruleNoResolve"' + (current.no_resolve ? ' checked' : '') + '>no-resolve（用于 IP-CIDR / GEOIP / RULE-SET 等）</label>' +
      '<div class="modal-actions">' +
      (editing ? '<button class="btn danger" id="gruleDelete">删除</button>' : '<button class="btn" id="gruleCancel">取消</button>') +
      '<button class="btn primary" id="gruleSave">保存</button></div>'
    );
    const cancelBtn = el('gruleCancel');
    if (cancelBtn) cancelBtn.addEventListener('click', closeModal);
    const delBtn = el('gruleDelete');
    if (delBtn) delBtn.addEventListener('click', async () => {
      const next = rules.slice();
      next.splice(index, 1);
      const previous = ((g.disabled || []).map(Number)).filter((d) => d !== index).map((d) => (d > index ? d - 1 : d));
      closeModal();
      await saveGlobalRules(next, previous);
    });
    el('gruleSave').addEventListener('click', async () => {
      const value = el('gruleValue').value.trim();
      const target = el('gruleTarget').value.trim();
      if (!value || !target) { toast('请填写匹配内容和目标策略'); return; }
      const item = {
        type: el('gruleType').value,
        value: value,
        target: target,
        no_resolve: el('gruleNoResolve').checked,
        position: 'prepend',
      };
      const next = rules.slice();
      if (editing) next[index] = item; else next.push(item);
      closeModal();
      await saveGlobalRules(next);
    });
  }

  async function saveResources() {
    try {
      const out = await api('/api/resources', {
        method: 'PUT',
        body: JSON.stringify({ profile: state.resProfile, resources: state.resources }),
      });
      state.resources = out.resources || state.resources;
      state.proxyRes = state.resources;
      state.iconCache = {};
      if (out.warnings && out.warnings.length) toast(out.warnings.join('；'));
      else toast(out.restarted ? '已保存并重启内核' : '已保存');
      renderSubpage();
      return true;
    } catch (e) {
      toast(e.message);
      return false;
    }
  }

  const RULE_TYPES = ['DOMAIN', 'DOMAIN-SUFFIX', 'DOMAIN-KEYWORD', 'DOMAIN-REGEX', 'DOMAIN-WILDCARD', 'IP-CIDR', 'IP-CIDR6', 'GEOIP', 'GEOSITE', 'IP-ASN', 'DST-PORT', 'SRC-PORT', 'IN-TYPE', 'NETWORK', 'PROCESS-NAME', 'PROCESS-NAME-REGEX', 'RULE-SET', 'AND', 'OR', 'NOT'];

  function renderResRules() {
    const list = state.resources.added_rules || [];
    let html = '<div class="stack">' +
      '<button class="btn primary block" data-res-add="rule">' + svg('plus') + '添加规则</button>';
    if (!list.length) {
      html += '<div class="card"><div class="empty">还没有附加规则。前置规则插在订阅规则最前面，后置规则追加到最后。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">';
      list.forEach((r, i) => {
        html += '<button class="res-row" data-res-edit="rule" data-index="' + i + '">' +
          '<span class="res-row-main">' +
            '<span class="res-row-title"><span class="rule-type">' + esc(r.type) + '</span>' +
            '<span class="res-row-value">' + esc(r.value) + '</span></span>' +
            '<span class="res-row-sub">→ ' + esc(r.target) +
            (r.no_resolve ? ' · no-resolve' : '') +
            ' · ' + (r.position === 'append' ? '后置' : '前置') + '</span>' +
          '</span>' + svg('edit', 'res-row-edit') +
          '</button>';
      });
      html += '</div></section>';
    }
    html += '<div class="res-note">规则格式为「类型,内容,目标」，例如 DOMAIN-SUFFIX,ads.example.com,REJECT。</div></div>';
    el('view').innerHTML = html;
  }

  function openRuleModal(index) {
    const list = state.resources.added_rules || (state.resources.added_rules = []);
    const editing = index >= 0 && list[index] ? list[index] : null;
    const current = editing || { type: 'DOMAIN-SUFFIX', value: '', target: 'DIRECT', no_resolve: false, position: 'prepend' };
    const typeList = RULE_TYPES.indexOf(current.type) >= 0 ? RULE_TYPES : [current.type].concat(RULE_TYPES);
    const typeOptions = typeList.map((t) =>
      '<option value="' + t + '"' + (t === current.type ? ' selected' : '') + '>' + t + '</option>').join('');
    openModal(editing ? '编辑附加规则' : '添加附加规则',
      '<div class="field"><label class="field-label">规则类型</label><select class="input" id="ruleType">' + typeOptions + '</select></div>' +
      '<div class="field"><label class="field-label">匹配内容</label>' +
      '<input class="input" id="ruleValue" placeholder="example.com" value="' + esc(current.value) + '"></div>' +
      '<div class="field"><label class="field-label">目标策略</label>' +
      '<input class="input" id="ruleTarget" placeholder="DIRECT / REJECT / 代理组名" value="' + esc(current.target) + '"></div>' +
      '<div class="field"><label class="field-label">插入位置</label><select class="input" id="rulePos">' +
      '<option value="prepend"' + (current.position !== 'append' ? ' selected' : '') + '>前置（在订阅规则之前）</option>' +
      '<option value="append"' + (current.position === 'append' ? ' selected' : '') + '>后置（在订阅规则之后）</option></select></div>' +
      '<label class="check-line"><input type="checkbox" id="ruleNoResolve"' + (current.no_resolve ? ' checked' : '') + '>no-resolve（用于 IP-CIDR / GEOIP / RULE-SET 等）</label>' +
      '<div class="modal-actions">' +
      (editing ? '<button class="btn danger" id="ruleDelete">删除</button>' : '<button class="btn" id="ruleCancel">取消</button>') +
      '<button class="btn primary" id="ruleSave">保存</button></div>'
    );
    const cancelBtn = el('ruleCancel');
    if (cancelBtn) cancelBtn.addEventListener('click', closeModal);
    const delBtn = el('ruleDelete');
    if (delBtn) delBtn.addEventListener('click', async () => {
      list.splice(index, 1);
      closeModal();
      await saveResources();
    });
    el('ruleSave').addEventListener('click', async () => {
      const value = el('ruleValue').value.trim();
      const target = el('ruleTarget').value.trim();
      if (!value || !target) { toast('请填写匹配内容和目标策略'); return; }
      const item = {
        type: el('ruleType').value,
        value: value,
        target: target,
        no_resolve: el('ruleNoResolve').checked,
        position: el('rulePos').value,
      };
      if (editing) list[index] = item; else list.push(item);
      closeModal();
      await saveResources();
    });
  }

  function scriptList() {
    return state.resources.scripts || (state.resources.scripts = []);
  }

  function renderResScripts() {
    const list = scriptList();
    let html = '<div class="stack">' +
      '<div class="btn-grid-3">' +
        '<button class="btn primary" data-res-add="script-file">' + svg('upload') + '导入文件</button>' +
        '<button class="btn" data-res-add="script-url">' + svg('link') + '从链接导入</button>' +
        '<button class="btn" data-res-add="script">' + svg('plus') + '新建脚本</button>' +
      '</div>';
    if (!list.length) {
      html += '<div class="card"><div class="empty">还没有覆写脚本。支持上传 .js 文件、从链接导入或手写 JS，避免手动复制导致格式错乱。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">';
      list.forEach((sc, i) => {
        html += '<div class="script-item' + (sc.enabled ? '' : ' off') + '">' +
          '<label class="script-switch" title="启用/停用">' +
            '<input type="checkbox" data-script-toggle="' + i + '"' + (sc.enabled ? ' checked' : '') + '>' +
            '<span class="switch-track"></span>' +
          '</label>' +
          '<button class="res-row script-main" data-res-edit="script" data-index="' + i + '">' +
            '<span class="res-row-main">' +
              '<span class="res-row-title">' + esc(sc.name || ('脚本 ' + (i + 1))) +
              '<em class="script-src">' + (sc.url ? '远程' : '本地') + '</em></span>' +
              '<span class="res-row-sub">' + (sc.enabled ? '已启用' : '未启用') + ' · ' + ((sc.content || '').length) + ' 字符</span>' +
            '</span>' +
          '</button>' +
          '<div class="script-actions">' +
            (sc.url ? '<button class="icon-btn plain" data-script-sync="' + i + '" title="同步远程脚本">' + svg('refresh') + '</button>' : '') +
            '<button class="icon-btn plain" data-script-move="' + i + '" title="上移"' + (i === 0 ? ' disabled' : '') + '>' + svg('updown') + '</button>' +
            '<button class="icon-btn plain danger" data-script-del="' + i + '" title="删除">' + svg('trash') + '</button>' +
          '</div>' +
        '</div>';
      });
      html += '</div></section>';
    }
    html += '<div class="res-note">启用的脚本按从上到下顺序执行 main(config)，停用的脚本不参与合成。上传 .js 文件可完整保留缩进与换行。</div></div>';
    el('view').innerHTML = html;
  }

  async function addScriptContent(name, content, url) {
    const list = scriptList();
    const finalName = uniqueName((name || '').trim() || '脚本', list.map((s) => s.name || ''));
    await api('/api/resources/script/check', { method: 'POST', body: JSON.stringify({ content: content }) });
    list.push({ name: finalName, enabled: true, content: content, url: url || '' });
    closeModal();
    await saveResources();
  }

  function scriptUploadInput(handler) {
    let input = document.getElementById('scriptFileInput');
    if (!input) {
      input = document.createElement('input');
      input.type = 'file';
      input.id = 'scriptFileInput';
      input.accept = '.js,.mjs,.txt,text/javascript,application/javascript,text/plain';
      input.style.display = 'none';
      document.body.appendChild(input);
    }
    input.onchange = async () => {
      const file = input.files && input.files[0];
      input.value = '';
      if (!file) return;
      try { await handler(file, await readTextFile(file)); }
      catch (e) { toast(e.message); }
    };
    input.click();
  }

  function importScriptFromFile() {
    scriptUploadInput(async (file, content) => {
      if (!content.trim()) { toast('文件内容为空'); return; }
      await addScriptContent(fileStem(file.name), content, '');
      toast('已导入脚本「' + fileStem(file.name) + '」');
    });
  }

  async function fetchRemoteScript(rawURL) {
    const data = await api('/api/resources/script/fetch', {
      method: 'POST', body: JSON.stringify({ url: rawURL }),
    });
    return { content: data.content || '', name: (data.name || '').trim() };
  }

  function openImportScriptUrlModal() {
    openModal('从链接导入脚本',
      '<div class="field"><label class="field-label">脚本 URL（.js 文件地址）</label>' +
      '<input class="input" id="scriptUrlInput" placeholder="https://example.com/override.js"></div>' +
      '<div class="modal-actions"><button class="btn" id="scriptUrlCancel">取消</button>' +
      '<button class="btn primary" id="scriptUrlSubmit">导入</button></div>'
    );
    $('#scriptUrlCancel').addEventListener('click', closeModal);
    $('#scriptUrlSubmit').addEventListener('click', async () => {
      const url = ($('#scriptUrlInput').value || '').trim();
      if (!url) { toast('请填写脚本链接'); return; }
      const btn = $('#scriptUrlSubmit');
      btn.disabled = true;
      btn.textContent = '下载中…';
      try {
        const res = await fetchRemoteScript(url);
        await addScriptContent(res.name || fileStem(url.split('?')[0].split('/').pop()), res.content, url);
        toast('已从链接导入脚本');
      } catch (e) {
        toast(e.message);
        btn.disabled = false;
        btn.textContent = '导入';
      }
    });
  }

  async function syncScript(index) {
    const list = scriptList();
    const sc = list[index];
    if (!sc || !sc.url) return;
    try {
      const res = await fetchRemoteScript(sc.url);
      await api('/api/resources/script/check', { method: 'POST', body: JSON.stringify({ content: res.content }) });
      sc.content = res.content;
      await saveResources();
      toast('脚本已同步');
    } catch (e) {
      toast(e.message);
    }
  }

  function openScriptModal(index) {
    const list = scriptList();
    const editing = index >= 0 && list[index] ? list[index] : null;
    const current = editing || { name: '', enabled: true, content: '', url: '' };
    openModal(editing ? '编辑脚本' : '新建脚本',
      '<div class="field"><label class="field-label">名称</label>' +
      '<input class="input" id="scriptName" placeholder="例如：Dance RS 覆写" value="' + esc(current.name) + '"></div>' +
      '<label class="check-line"><input type="checkbox" id="scriptEnabled"' + (current.enabled ? ' checked' : '') + '>启用</label>' +
      '<div class="field"><label class="field-label">来源链接（可选，用于同步更新）</label>' +
      '<input class="input" id="scriptUrl" placeholder="https://example.com/override.js" value="' + esc(current.url || '') + '"></div>' +
      '<div class="field"><label class="field-label">脚本内容（JS）</label>' +
      '<div class="field-head-right"><button class="btn sm" id="scriptPickFile">' + svg('upload') + '从文件读取</button></div>' +
      '<textarea class="textarea script-editor" id="scriptContent" spellcheck="false" placeholder="function main(config) { return config; }"></textarea></div>' +
      '<div class="modal-actions">' +
      (editing ? '<button class="btn danger" id="scriptDelete">删除</button>' : '<button class="btn" id="scriptCancel">取消</button>') +
      '<button class="btn primary" id="scriptSave">保存</button></div>'
    );
    el('scriptContent').value = current.content || '';
    const cancelBtn = el('scriptCancel');
    if (cancelBtn) cancelBtn.addEventListener('click', closeModal);
    el('scriptPickFile').addEventListener('click', () => {
      scriptUploadInput(async (file, content) => {
        el('scriptContent').value = content;
        if (!el('scriptName').value.trim()) el('scriptName').value = fileStem(file.name);
        toast('已读取「' + file.name + '」');
      });
    });
    const delBtn = el('scriptDelete');
    if (delBtn) delBtn.addEventListener('click', async () => {
      list.splice(index, 1);
      closeModal();
      await saveResources();
    });
    el('scriptSave').addEventListener('click', async () => {
      const name = el('scriptName').value.trim();
      const content = el('scriptContent').value;
      const url = (el('scriptUrl').value || '').trim();
      if (!name) { toast('请填写脚本名称'); return; }
      if (!content.trim()) { toast('请填写脚本内容'); return; }
      const btn = el('scriptSave');
      btn.disabled = true;
      try {
        await api('/api/resources/script/check', { method: 'POST', body: JSON.stringify({ content: content }) });
      } catch (e) {
        toast(e.message);
        btn.disabled = false;
        return;
      }
      const item = { name: name, enabled: el('scriptEnabled').checked, content: content, url: url };
      if (editing) list[index] = item; else list.push(item);
      closeModal();
      await saveResources();
    });
  }

  function renderResProxies() {
    const r = state.resources;
    el('view').innerHTML = '<div class="stack">' +
      '<section class="card">' +
        '<div class="card-head"><h2 class="card-title">自定义节点</h2></div>' +
        '<div class="card-note">YAML 列表，追加到 proxies；与订阅里同名的节点会被覆盖。</div>' +
        '<div class="field"><textarea class="textarea" id="resProxies" spellcheck="false" placeholder="proxies:&#10;  - name: 我的节点&#10;    type: socks5&#10;    server: 1.2.3.4&#10;    port: 1080"></textarea></div>' +
      '</section>' +
      '<section class="card">' +
        '<div class="card-head"><h2 class="card-title">自定义代理组</h2></div>' +
        '<div class="card-note">YAML 列表，追加到 proxy-groups；同名代理组会覆盖订阅里的同名组。</div>' +
        '<div class="field"><textarea class="textarea" id="resGroups" spellcheck="false" placeholder="proxy-groups:&#10;  - name: 我的组&#10;    type: select&#10;    proxies:&#10;      - 我的节点&#10;      - DIRECT"></textarea></div>' +
      '</section>' +
      '<button class="btn primary block" id="resProxiesSave">保存</button>' +
      '</div>';
    el('resProxies').value = r.proxies || '';
    el('resGroups').value = r.proxy_groups || '';
    el('resProxiesSave').addEventListener('click', async () => {
      state.resources.proxies = el('resProxies').value;
      state.resources.proxy_groups = el('resGroups').value;
      await saveResources();
    });
  }

  function renderResProviders() {
    const list = state.resources.rule_providers || [];
    let html = '<div class="stack">' +
      '<button class="btn primary block" data-res-add="provider">' + svg('plus') + '添加规则集</button>';
    if (!list.length) {
      html += '<div class="card"><div class="empty">还没有规则集。规则集可在附加规则里通过 RULE-SET,名称,策略 引用。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">';
      list.forEach((rp, i) => {
        const src = rp.type === 'http' ? rp.url : (rp.type === 'file' ? rp.path : '内联 ' + (rp.payload || []).length + ' 条');
        html += '<button class="res-row" data-res-edit="provider" data-index="' + i + '">' +
          '<span class="res-row-main">' +
            '<span class="res-row-title">' + esc(rp.name) +
            ' <span class="pill">' + esc(rp.behavior) + ' / ' + esc(rp.format) + '</span></span>' +
            '<span class="res-row-sub">' + esc(src || '—') + '</span>' +
          '</span>' + svg('edit', 'res-row-edit') +
          '</button>';
      });
      html += '</div></section>';
    }
    html += '</div>';
    el('view').innerHTML = html;
  }

  function openProviderModal(index) {
    const list = state.resources.rule_providers || (state.resources.rule_providers = []);
    const editing = index >= 0 && list[index] ? list[index] : null;
    const current = editing || { name: '', type: 'http', behavior: 'classical', format: 'yaml', url: '', path: '', interval: 86400, payload: [] };
    const options = (values, value) => values.map((v) =>
      '<option value="' + v + '"' + (v === value ? ' selected' : '') + '>' + v + '</option>').join('');
    openModal(editing ? '编辑规则集' : '添加规则集',
      '<div class="field"><label class="field-label">名称</label>' +
      '<input class="input" id="rpName" placeholder="my-rules" value="' + esc(current.name) + '"></div>' +
      '<div class="field"><label class="field-label">类型</label><select class="input" id="rpType">' +
      options(['http', 'file', 'inline'], current.type) + '</select></div>' +
      '<div class="field"><label class="field-label">Behavior</label><select class="input" id="rpBehavior">' +
      options(['classical', 'domain', 'ipcidr'], current.behavior) + '</select></div>' +
      '<div class="field"><label class="field-label">格式</label><select class="input" id="rpFormat">' +
      options(['yaml', 'text', 'mrs'], current.format) + '</select></div>' +
      '<div class="field"><label class="field-label">URL（http 类型必填）</label>' +
      '<input class="input" id="rpUrl" placeholder="https://example.com/rules.yaml" value="' + esc(current.url) + '"></div>' +
      '<div class="field"><label class="field-label">文件路径（file 类型必填）</label>' +
      '<input class="input" id="rpPath" placeholder="./rules/rules.yaml" value="' + esc(current.path) + '"></div>' +
      '<div class="field"><label class="field-label">更新间隔（秒，可选）</label>' +
      '<input class="input" id="rpInterval" type="number" min="0" value="' + (current.interval || '') + '"></div>' +
      '<div class="field"><label class="field-label">内联内容（inline 类型，每行一条）</label>' +
      '<textarea class="textarea" id="rpPayload" spellcheck="false"></textarea></div>' +
      '<div class="modal-actions">' +
      (editing ? '<button class="btn danger" id="rpDelete">删除</button>' : '<button class="btn" id="rpCancel">取消</button>') +
      '<button class="btn primary" id="rpSave">保存</button></div>'
    );
    el('rpPayload').value = (current.payload || []).join('\n');
    const cancelBtn = el('rpCancel');
    if (cancelBtn) cancelBtn.addEventListener('click', closeModal);
    const delBtn = el('rpDelete');
    if (delBtn) delBtn.addEventListener('click', async () => {
      list.splice(index, 1);
      closeModal();
      await saveResources();
    });
    el('rpSave').addEventListener('click', async () => {
      const name = el('rpName').value.trim();
      if (!name) { toast('请填写规则集名称'); return; }
      const item = {
        name: name,
        type: el('rpType').value,
        behavior: el('rpBehavior').value,
        format: el('rpFormat').value,
        url: el('rpUrl').value.trim(),
        path: el('rpPath').value.trim(),
        interval: parseInt(el('rpInterval').value, 10) || 0,
        payload: el('rpPayload').value.split('\n').map((x) => x.trim()).filter(Boolean),
      };
      if (editing) list[index] = item; else list.push(item);
      closeModal();
      await saveResources();
    });
  }

  function renderResFilters() {
    const list = state.resources.filters || [];
    let html = '<div class="stack">' +
      '<button class="btn primary block" data-res-add="filter">' + svg('plus') + '添加筛选</button>';
    if (!list.length) {
      html += '<div class="card"><div class="empty">还没有筛选项。筛选项会显示在「代理」页顶部，点击后只显示名称匹配正则的节点。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">';
      list.forEach((f, i) => {
        html += '<button class="res-row" data-res-edit="filter" data-index="' + i + '">' +
          '<span class="res-row-main">' +
            '<span class="res-row-title">' + esc(f.label) + '</span>' +
            '<span class="res-row-sub mono">' + esc(f.regex) + '</span>' +
          '</span>' + svg('edit', 'res-row-edit') +
          '</button>';
      });
      html += '</div></section>';
    }
    html += '<div class="res-note">正则为 JS 正则，例如 (?i)hk|香港。</div></div>';
    el('view').innerHTML = html;
  }

  function openFilterModal(index) {
    const list = state.resources.filters || (state.resources.filters = []);
    const editing = index >= 0 && list[index] ? list[index] : null;
    const current = editing || { label: '', regex: '' };
    openModal(editing ? '编辑筛选' : '添加筛选',
      '<div class="field"><label class="field-label">名称</label>' +
      '<input class="input" id="filterLabel" placeholder="香港" value="' + esc(current.label) + '"></div>' +
      '<div class="field"><label class="field-label">正则表达式</label>' +
      '<input class="input mono" id="filterRegex" placeholder="(?i)hk|香港" value="' + esc(current.regex) + '"></div>' +
      '<div class="modal-actions">' +
      (editing ? '<button class="btn danger" id="filterDelete">删除</button>' : '<button class="btn" id="filterCancel">取消</button>') +
      '<button class="btn primary" id="filterSave">保存</button></div>'
    );
    const cancelBtn = el('filterCancel');
    if (cancelBtn) cancelBtn.addEventListener('click', closeModal);
    const delBtn = el('filterDelete');
    if (delBtn) delBtn.addEventListener('click', async () => {
      list.splice(index, 1);
      closeModal();
      await saveResources();
    });
    el('filterSave').addEventListener('click', async () => {
      const label = el('filterLabel').value.trim();
      const regex = el('filterRegex').value.trim();
      if (!label || !regex) { toast('请填写名称和正则表达式'); return; }
      try { new RegExp(regex, 'i'); } catch (e) { toast('正则表达式无效'); return; }
      const item = { label: label, regex: regex };
      if (editing) list[index] = item; else list.push(item);
      closeModal();
      await saveResources();
    });
  }

  function renderResIcons() {
    const list = state.resources.icon_sets || [];
    let html = '<div class="stack">' +
      '<button class="btn primary block" data-res-add="icon">' + svg('plus') + '添加图标集</button>';
    if (!list.length) {
      html += '<div class="card"><div class="empty">还没有图标集。添加后，「代理」页里名称匹配的节点会显示对应图标。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">';
      list.forEach((set, i) => {
        const icons = set.icons || [];
        html += '<div class="res-row plain">' +
          '<span class="res-row-main">' +
            '<span class="res-row-title">' + esc(set.name || ('图标集 ' + (i + 1))) + '</span>' +
            '<span class="res-row-sub">' + icons.length + ' 个图标' + (set.url ? ' · ' + esc(set.url) : '') + '</span>' +
          '</span>' +
          '<button class="icon-btn" data-res-del="icon" data-index="' + i + '" title="删除">' + svg('trash') + '</button>' +
          '</div>';
      });
      html += '</div></section>';
    }
    html += '<div class="res-note">图标集使用 Quantumult X 图标集 JSON 格式：{"name": "...", "icons": [{"name": "...", "url": "..."}]}。</div></div>';
    el('view').innerHTML = html;
  }

  function openIconModal() {
    openModal('添加图标集',
      '<div class="field"><label class="field-label">图标集地址</label>' +
      '<input class="input" id="iconUrl" placeholder="https://example.com/icons.json"></div>' +
      '<div class="card-note">会下载并解析图标集 JSON，添加完成后节点按名称匹配显示图标。</div>' +
      '<div class="modal-actions"><button class="btn" id="iconCancel">取消</button>' +
      '<button class="btn primary" id="iconFetch">获取并添加</button></div>'
    );
    el('iconCancel').addEventListener('click', closeModal);
    el('iconFetch').addEventListener('click', async () => {
      const url = el('iconUrl').value.trim();
      if (!url) { toast('请填写图标集地址'); return; }
      const btn = el('iconFetch');
      btn.disabled = true;
      btn.textContent = '获取中…';
      try {
        const data = await api('/api/resources/icons/fetch', { method: 'POST', body: JSON.stringify({ url: url }) });
        (state.resources.icon_sets || (state.resources.icon_sets = [])).push({
          name: data.name || '图标集',
          url: url,
          icons: data.icons || [],
        });
        closeModal();
        await saveResources();
      } catch (e) {
        toast(e.message);
        btn.disabled = false;
        btn.textContent = '获取并添加';
      }
    });
  }

  function init() {
    applyTheme();
    if (DARK_MEDIA) {
      const onSystemTheme = () => {
        if (state.themeMode !== 'auto') return;
        applyTheme();
        if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      };
      if (DARK_MEDIA.addEventListener) DARK_MEDIA.addEventListener('change', onSystemTheme);
      else if (DARK_MEDIA.addListener) DARK_MEDIA.addListener(onSystemTheme);
    }
    $('#modalClose').addEventListener('click', closeModal);
    $('#modal').addEventListener('click', (ev) => {
      if (ev.target && ev.target.id === 'modal') closeModal();
    });
    document.addEventListener('keydown', (ev) => {
      if (ev.key === 'Escape') { closeProfileMenu(); closeModal(); }
    });
    window.addEventListener('scroll', () => {
      if (state.menu && Date.now() - state.menu.at > 150) closeProfileMenu();
    }, true);
    window.addEventListener('resize', () => { closeProfileMenu(); });
    try {
      const stored = JSON.parse(localStorage.getItem('mihomo-unfold') || '[]');
      if (Array.isArray(stored)) state.unfold = new Set(stored.map(String));
    } catch (e) { /* ignore */ }
    go('home');
    // 首页卡片自定义拖动排序（仅在“编辑首页布局”模式下生效）
    let dragInfo = null;
    document.addEventListener('pointerdown', (e) => {
      if (!state.homeEdit) return;
      if (e.pointerType === 'mouse' && e.button !== 0) return;
      const card = e.target && e.target.closest ? e.target.closest('.bb-grid > [data-home-card]') : null;
      if (!card) return;
      e.preventDefault();
      dragInfo = { card: card, grid: card.parentElement, pid: e.pointerId };
      card.classList.add('dragging');
      try { card.setPointerCapture(e.pointerId); } catch (err) { /* ignore */ }
    }, { passive: false });
    document.addEventListener('pointermove', (e) => {
      if (!dragInfo) return;
      const card = dragInfo.card;
      const grid = dragInfo.grid;
      const hit = document.elementFromPoint(e.clientX, e.clientY);
      const target = hit && hit.closest ? hit.closest('[data-home-card]') : null;
      if (!target || target === card || target.parentElement !== grid) return;
      const r = target.getBoundingClientRect();
      // 仅指针进入目标卡中央 60% 区域时交换，避免拖动路过时连续换位
      if (e.clientX < r.left + r.width * 0.2 || e.clientX > r.left + r.width * 0.8 ||
          e.clientY < r.top + r.height * 0.2 || e.clientY > r.top + r.height * 0.8) return;
      try {
        // 交换两张卡片位置，保持网格紧凑
        const marker = document.createComment('swap');
        grid.insertBefore(marker, card);
        grid.insertBefore(card, target);
        grid.insertBefore(target, marker);
        marker.remove();
      } catch (err) { /* ignore */ }
    }, { passive: true });
    const endCardDrag = () => {
      if (!dragInfo) return;
      dragInfo.card.classList.remove('dragging');
      try { dragInfo.card.releasePointerCapture(dragInfo.pid); } catch (err) { /* ignore */ }
      dragInfo = null;
    };
    document.addEventListener('pointerup', endCardDrag);
    document.addEventListener('pointercancel', endCardDrag);
    let ticks = 0;
    setInterval(() => {
      if (document.hidden) return;
      ticks += 1;
      if (state.tab === 'home') {
        refreshOverview();
        loadHomeConns();
        if (!state.homeLogPaused) loadLogs(true);
      } else if (state.tab === 'tools' && state.toolsTab === 'logs') {
        loadLogs(true);
      }
    }, 2000);
  }

  init();
})();
