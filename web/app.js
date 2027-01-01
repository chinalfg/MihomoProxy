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
    diag: '<path d="M3 12h4l2.5-6 4 12L16 12h5"/>',
    fresh: '<path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1"/><circle cx="12" cy="12" r="3"/>',
    up: '<path d="m6 15 6-6 6 6"/>',
    x: '<path d="m6 6 12 12M18 6 6 18"/>',
    search: '<circle cx="11" cy="11" r="6"/><path d="m15.5 15.5 4.5 4.5"/>',
    warn: '<path d="M12 4 21 20H3z"/><path d="M12 10v4M12 17.5h.01"/>',
    undo: '<path d="M8.5 5.5A8 8 0 1 1 4 13"/><path d="M4 4v5h5"/>',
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
    await api('/api/profiles/import', { method: 'POST', timeoutMs: 60000, body: JSON.stringify(payload) });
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
    traffic: { last: null, hist: [] }, // 首页实时流量卡：/api/traffic-summary 差值
    proxies: null,
    latency: {},
    profiles: (function () {
      try {
        const v = JSON.parse(localStorage.getItem('mihomo-profiles-cache') || 'null');
        return (v && Array.isArray(v.profiles)) ? v : null;
      } catch (e) { return null; }
    })(),
    profilesAt: 0,
    profilesLoading: null,
    overrideData: null, // GET /api/override：{override, builtins, scripts}
    overrideBusy: false,
    toolsTab: 'rules',
    perApp: null, // { mode, selected:Set, apps, query, showSystem, dirty, icons:{} }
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
    proxyShowAll: new Set(), // 展开首显封顶后点「显示全部」的组（与原生壳一致）
    iconCache: {},
    menu: null,
    tunStack: null,
    kernelSettings: null,
    memMode: null,
    cores: null,
    unicom: null,
    unicomOverlay: null,
    telecom: null,
    carrierTab: localStorage.getItem('mihomo-carrier') || 'unicom',
    delayTimeout: (function () {
      try { return Number(localStorage.getItem('mihomo-delay-timeout')) || 5000; }
      catch (e) { return 5000; }
    })(),
    egressFailed: false,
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

  // 直连外网 fetch 带超时，避免按钮永久卡在"检查中/导入中"
  async function fetchTimeout(url, options, timeoutMs) {
    const ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => ctrl.abort(), timeoutMs || 15000) : null;
    try {
      const opts = Object.assign({}, options || {});
      if (ctrl) opts.signal = ctrl.signal;
      return await fetch(url, opts);
    } catch (e) {
      if (e && (e.name === 'AbortError' || /aborted/i.test(e.message || ''))) throw new Error('请求超时，请稍后再试');
      throw e;
    } finally { if (timer) clearTimeout(timer); }
  }

  async function api(path, options) {
    const opts = Object.assign({ headers: { 'Content-Type': 'application/json' } }, options || {});
    delete opts.timeoutMs;
    const ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => ctrl.abort(), (options && options.timeoutMs) || 20000) : null;
    try {
      if (ctrl) opts.signal = ctrl.signal;
      const res = await fetch(path, opts);
      const text = await res.text();
      let data = null;
      try { data = text ? JSON.parse(text) : null; } catch (e) { data = text; }
      if (!res.ok) {
        const detail = data && data.detail ? (typeof data.detail === 'string' ? data.detail : JSON.stringify(data.detail)) : null;
        const err = new Error(detail || ('请求失败 (' + res.status + ')'));
        // structure 保存 400 带 errors[] 逐条原因，表单要逐条展示，别丢。
        if (data && Array.isArray(data.errors)) err.errors = data.errors.map(String);
        err.status = res.status;
        throw err;
      }
      return data;
    } catch (e) {
      if (e && (e.name === 'AbortError' || /aborted/i.test(e.message || ''))) {
        throw new Error('请求超时，后端可能正忙，请稍后再试');
      }
      throw e;
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  // 流量格式两壳统一：B 不带小数，其余固定 2 位小数，单位到 TB。
  function fmtBytes(n) {
    n = Math.max(0, Number(n) || 0);
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    let i = 0;
    while (n >= 1024 && i < units.length - 1) { n /= 1024; i += 1; }
    return n.toFixed(i === 0 ? 0 : 2) + ' ' + units[i];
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

  // 首页模式下拉：点「规则 ▾」胶囊在正下方弹出全局/直连等选项，不再弹底部弹窗。
  function closeHomeModeMenu() {
    const menu = el('homeModeMenu');
    const pill = el('homeModePill');
    if (menu) menu.hidden = true;
    if (pill) { pill.classList.remove('open'); pill.setAttribute('aria-expanded', 'false'); }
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

  // 两壳共享存储：主题/延迟超时/运营商存后端 /api/ui-prefs，后端为准，
  // localStorage 只作缓存。背景图本体不共享（Web dataURL / 原生文件）。
  function saveUiPrefs(patch) {
    api('/api/ui-prefs', { method: 'PUT', body: JSON.stringify(patch) }).catch(() => {});
  }

  async function loadUiPrefs() {
    let remote = null;
    try { remote = await api('/api/ui-prefs'); } catch (e) { return; }
    if (!remote || typeof remote !== 'object') return;
    const seed = {};
    if (['auto', 'light', 'dark'].includes(remote.theme_mode)) state.themeMode = remote.theme_mode;
    else seed.theme_mode = state.themeMode;
    if (/^#[0-9a-fA-F]{6}$/.test(remote.accent || '')) state.accent = remote.accent;
    else seed.accent = state.accent;
    if (typeof remote.pure_black === 'boolean') state.pureBlack = remote.pure_black;
    else seed.pure_black = state.pureBlack;
    if (['sm', 'md', 'lg'].includes(remote.text_scale)) state.textScale = remote.text_scale;
    else seed.text_scale = state.textScale;
    if (typeof remote.bg_opacity === 'number') {
      try { localStorage.setItem('mihomo-bg-opacity', String(Math.min(100, Math.max(20, Math.round(remote.bg_opacity))))); } catch (e) { /* ignore */ }
    } else {
      seed.bg_opacity = Number(localStorage.getItem('mihomo-bg-opacity')) || 78;
    }
    if (typeof remote.delay_timeout === 'number' && remote.delay_timeout >= 1000 && remote.delay_timeout <= 15000) {
      state.delayTimeout = Math.round(remote.delay_timeout);
      try { localStorage.setItem('mihomo-delay-timeout', String(state.delayTimeout)); } catch (e) { /* ignore */ }
    } else {
      seed.delay_timeout = state.delayTimeout;
    }
    // carrier 以 overlay.carrier 为准（loadUnicomOverlay 覆盖），这里只作缓存/种子
    if (remote.carrier === 'unicom' || remote.carrier === 'telecom') {
      state.carrierTab = remote.carrier;
      try { localStorage.setItem('mihomo-carrier', state.carrierTab); } catch (e) { /* ignore */ }
    } else {
      seed.carrier = state.carrierTab === 'telecom' ? 'telecom' : 'unicom';
    }
    applyTheme();
    applyBg();
    if (Object.keys(seed).length) saveUiPrefs(seed);
    if (state.tab === 'tools' && (state.toolsTab === 'theme' || state.toolsTab === 'params')) renderTools();
    if (state.tab === 'unicom') render();
  }

  function applyTheme(sync) {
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
    // 只有用户主动改主题时写后端；启动/跟随系统/拉后端时不回写，避免互相覆盖
    if (sync) {
      saveUiPrefs({
        theme_mode: state.themeMode,
        accent: state.accent,
        pure_black: state.pureBlack,
        text_scale: state.textScale,
      });
    }
  }

  function setTheme(theme) {
    state.themeMode = theme === 'dark' ? 'dark' : 'light';
    applyTheme(true);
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
    if (bgOp) bgOp.addEventListener('input', () => {
      localStorage.setItem('mihomo-bg-opacity', bgOp.value);
      applyBg();
      // 滑杆连续触发，防抖 400ms 再写后端共享存储
      clearTimeout(state.bgOpacityTimer);
      state.bgOpacityTimer = setTimeout(() => saveUiPrefs({ bg_opacity: Number(bgOp.value) || 78 }), 400);
    });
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

  // 顶部副标题跟随当前选中的内核变化，内置内核是 Dance RS。
  function coreStatusText(ov) {
    ov = ov || {};
    const core = ov.core || {};
    const raw = String(ov.version || '').trim();
    let name = core.name ? String(core.name)
      : (core.id && core.id !== 'builtin' ? '外部内核' : 'Dance RS');
    if (/Dance RS/i.test(name)) name = 'Dance RS';
    else if (/Clash RS/i.test(name)) name = 'Clash RS';
    let ver = raw.replace(/^alpha-smart-/, '').replace(/^(dance-rs|clash-rs|Mihomo Meta|mihomo)\s+/i, '').trim();
    return ver && ver !== '—' ? name + ' ' + ver : name;
  }

  // 置顶副标题用内核全名（overview.core.name，如 Dance RS+Smart+钉钉直连），
  // 不截断成 Dance RS；版本去掉与全名/dance-rs 重复的前缀，同原生版。
  function coreFullLabel(ov) {
    ov = ov || {};
    const core = ov.core || {};
    const name = String(core.name || '').trim() || '内核';
    let ver = String(ov.version || '').trim();
    if (ver.toLowerCase().startsWith(name.toLowerCase() + ' ')) ver = ver.slice(name.length).trim();
    else if (/^dance-rs\s+/i.test(ver)) ver = ver.replace(/^dance-rs\s+/i, '').trim();
    return ver ? name + ' ' + ver : name;
  }

  // 置顶分开显示，不挤一行：第一行「内核运行状态 · 内核全名 版本」，
  // 第二行内存、CPU 各自一个（中间留空，不用 · 串）。开启后才显示，
  // 不开启不显示。内存/CPU 是内核子进程的（overview.mem_mib/cpu），
  // refreshOverview 每轮调 updateHeaderSub 刷新，不是死的。
  function headerSubParts() {
    const ov = state.overview || {};
    if (!(state.tab === 'home' && !state.subpage && ov.running)) return null;
    const mem = Math.round(Number(ov.mem_mib) || 0);
    const cpu = (Number(ov.cpu) || 0).toFixed(1);
    return {
      core: '内核运行状态 · ' + coreFullLabel(ov),
      mem: '内存 ' + mem + ' MB',
      cpu: 'CPU ' + cpu + '%'
    };
  }

  function updateHeaderSub() {
    if (state.tab !== 'home' || state.subpage) return;
    const parts = headerSubParts();
    const core = document.querySelector('#pageHead .home-core-sub');
    const row = document.querySelector('#pageHead .home-memcpu');
    if (!core || !row) { if (parts) renderHeader(); return; }
    if (!parts) { core.style.display = 'none'; row.style.display = 'none'; return; }
    core.style.display = '';
    row.style.display = '';
    if (core.textContent !== parts.core) core.textContent = parts.core;
    const mem = row.querySelector('.home-mem');
    const cpu = row.querySelector('.home-cpu');
    if (mem && mem.textContent !== parts.mem) mem.textContent = parts.mem;
    if (cpu && cpu.textContent !== parts.cpu) cpu.textContent = parts.cpu;
  }

  let lastHeaderKey = '';
  function renderHeader() {
    // 模式下拉打开时不重建顶栏，否则轮询每 2 秒把菜单关掉
    const menu = el('homeModeMenu');
    if (menu && !menu.hidden && state.tab === 'home' && !state.subpage) return;
    if (state.subpage) {
      const sub = SUBPAGES[state.subpage] || ['', ''];
      let subTitle = sub[1];
      if (state.subpage === 'resources' && state.resProfile) subTitle = '当前配置 · ' + state.resProfile;
      if (state.subpage === 'extend' && state.resProfile) subTitle = '配置 · ' + state.resProfile;
      lastHeaderKey = '';
      $('#pageHead').innerHTML =
        '<div class="head-with-back">' +
          '<button class="round-btn" data-head="back" title="返回">' + svg('back') + '</button>' +
          '<div><h1 class="page-title small">' + sub[0] + '</h1><p class="page-sub">' + esc(subTitle) + '</p></div>' +
        '</div>';
      return;
    }
    const APP_TITLE = 'Mihomo Proxy';
    const titles = { home: APP_TITLE, proxies: '代理', profiles: '订阅', tools: '设置', unicom: '流量监控' };
    let actions = '';
    if (state.tab === 'profiles') {
      actions += '<button class="round-btn" data-head="resources" title="覆写">' + svg('resource') + '</button>';
      actions += '<button class="round-btn" data-head="diagnose" title="配置节点诊断">' + svg('diag') + '</button>';
      actions += '<button class="round-btn' + (refreshAllBusy ? ' spin' : '') + '" data-head="refreshall" title="全部更新"' +
        (refreshAllBusy ? ' disabled' : '') + '>' + svg('refresh') + '</button>';
      actions += '<button class="round-btn" data-head="addprofile" title="导入订阅">' + svg('plus') + '</button>';
    }
    if (state.tab === 'proxies') {
      actions += '<button class="round-btn" data-head="custom" title="自定义">' + svg('tune') + '</button>';
    }
    if (state.tab === 'tools') {
      actions += '<button class="round-btn" data-head="theme" title="切换深浅色">' + svg('moon') + '</button>';
    }
    const headSub = headerSubParts();
    // 首页：运行模式胶囊（规则/全局/直连）放在 Mihomo Proxy 标题后面，
    // 点小三角在胶囊正下方下拉出全局/直连等选项，点选切换。
    const curHomeMode = (state.overview && state.overview.configs && state.overview.configs.mode) || 'rule';
    const homeMode = state.tab === 'home'
      ? '<span class="home-mode-wrap"><button type="button" class="home-mode-pill" id="homeModePill" title="切换代理模式" aria-haspopup="menu" aria-expanded="false">' +
        '<span id="homeModeLabel">' + esc(modeLabel(curHomeMode)) + '</span><span class="home-mode-caret">▾</span></button>' +
        '<span class="home-mode-menu" id="homeModeMenu" role="menu" hidden>' +
        [['rule', '规则'], ['global', '全局'], ['direct', '直连']].map((m) =>
          '<button type="button" class="home-mode-item' + (m[0] === curHomeMode ? ' active' : '') + '" data-mode="' + m[0] + '" role="menuitem">' +
          '<span>' + m[1] + '</span><span class="home-mode-check">✓</span></button>').join('') +
        '</span></span>'
      : '';
    const headerKey = [state.tab, curHomeMode, refreshAllBusy ? 'refreshall' : '', headSub ? headSub.core + '|' + headSub.mem + '|' + headSub.cpu : ''].join('|');
    if (headerKey === lastHeaderKey && el('homeModePill') === (state.tab === 'home' ? el('homeModePill') : null) && $('#pageHead').innerHTML) {
      // 内容没变不重建，避免打断下拉/动画；但切 tab 时 tab 已在 key 里
      if (state.tab !== 'home' || el('homeModePill')) return;
    }
    lastHeaderKey = headerKey;
    $('#pageHead').innerHTML =
      '<div class="bb-title-wrap"><div><div class="bb-title-row"><h1 class="page-title' + (state.tab === 'home' ? ' bb-pkg' : '') + '">' + (titles[state.tab] || APP_TITLE) + '</h1>' + homeMode + '</div>' +
      (headSub ? '<p class="page-sub home-core-sub">' + esc(headSub.core) + '</p>' +
        '<p class="page-sub home-memcpu"><span class="home-mem">' + esc(headSub.mem) + '</span><span class="home-cpu">' + esc(headSub.cpu) + '</span></p>' : '') + '</div></div>' +
      '<div class="head-actions">' + actions + '</div>';
  }

  function takeoverLabel(v) {
    return v === 'ebpf' ? 'eBPF' : (v === 'tproxy' ? 'TProxy' : 'TUN');
  }

  function tunStackCard() {
    const cur = state.tunStack || 'tun';
    return '<div class="tun-stack">' +
      '<div class="tun-stack-head"><h4>接管方式</h4>' +
      '<span class="pill blue">' + takeoverLabel(cur) + '</span></div>' +
      '<p class="tun-stack-note">TUN 走系统 VPN；eBPF/TProxy 不建 VPN，经 su 以 root 拉起内核（首次弹 Magisk 授权，没 root/未授权会启动失败不再假运行），TProxy 规则由 App 自动下发/清理。分应用代理仅 TUN 生效。切换后会自动重启内核生效。</p>' +
      '<div class="segmented pill-seg">' +
      '<button data-tun-stack="tun" class="' + (cur === 'tun' ? 'active' : '') + '">TUN</button>' +
      '<button data-tun-stack="ebpf" class="' + (cur === 'ebpf' ? 'active' : '') + '">eBPF</button>' +
      '<button data-tun-stack="tproxy" class="' + (cur === 'tproxy' ? 'active' : '') + '">TProxy</button>' +
      '</div></div>';
  }

  // 设置 → 选项：跳过证书验证 / 阻止 QUIC / HTTP/2 走内核设置下发
  // （保存即重启内核）；未信任解密内核没有 MITM，禁用如实标注。
  function optSwitchRow(key, title, desc, on, disabled) {
    return '<div class="bb-opt-row' + (disabled ? ' disabled' : '') + '">' +
      '<span class="bb-opt-main"><span class="bb-opt-name">' + title + '</span>' +
      (desc ? '<span class="bb-opt-desc">' + desc + '</span>' : '') + '</span>' +
      '<button class="switch' + (on ? ' on' : '') + '" data-opt="' + key + '" role="switch" aria-checked="' + (on ? 'true' : 'false') + '"' + (disabled ? ' disabled' : '') + '><i></i></button></div>';
  }

  function renderOptions(box) {
    if (!state.kernelSettings) {
      box.innerHTML = '<div class="card-note" style="margin-top:0">正在读取设置…</div>';
      loadKernelSettings().then(() => {
        if (state.tab === 'tools' && state.toolsTab === 'options') renderTools();
      }).catch((e) => {
        box.innerHTML = '<div class="card-note" style="margin-top:0">' + esc(e.message) + '</div>';
      });
      return;
    }
    const ks = state.kernelSettings;
    box.innerHTML = '<div class="bb-opt-list">' +
      optSwitchRow('opt_skip_cert_verify', '跳过服务器证书验证', '全部节点不校验证书，订阅节点同步', !!ks.opt_skip_cert_verify, false) +
      optSwitchRow('opt_block_quic', '阻止 QUIC', '拒绝 UDP 443，强制走 TCP（规则模式生效）', ks.opt_block_quic !== false, false) +
      optSwitchRow('opt_http2', 'HTTP/2', '全部节点 ALPN 优先 h2', !!ks.opt_http2, false) +
      optSwitchRow('opt_decrypt_untrusted', '本机未信任时也解密', '内核不支持 MITM 解密，此项不可用', false, true) +
      '</div><div class="bb-note" style="padding:8px 2px 0">切换后保存并自动重启内核。</div>';
    box.querySelectorAll('[data-opt]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const key = btn.dataset.opt;
        const next = btn.getAttribute('aria-checked') !== 'true';
        btn.disabled = true;
        try {
          const res = await api('/api/kernel-settings', { method: 'PUT', body: JSON.stringify({ [key]: next }) });
          state.kernelSettings = Object.assign({}, state.kernelSettings, { [key]: next });
          toast(res && res.restarted ? '已保存，内核重启中' : '已保存');
          renderOptions(box);
          setTimeout(async () => { await refreshOverview(); }, 2200);
        } catch (e) {
          toast(e.message);
          btn.disabled = false;
        }
      });
    });
  }

  // 设置 → 常规（启动与后台）：经 AppSettingsBridge 读写安卓侧配置，
  // 自启动/自动运行/按需运行/最小化/隐藏最近任务/通知停止按钮均为真功能。
  function generalBridge() {
    return (typeof window.AppSettingsBridge !== 'undefined' && window.AppSettingsBridge) ? window.AppSettingsBridge : null;
  }

  function renderGeneral(box) {
    const bridge = generalBridge();
    if (!bridge) {
      box.innerHTML = '<div class="card-note" style="margin-top:0">常规设置需要在 App 内使用，浏览器打开没有安卓桥。</div>';
      return;
    }
    let cfg = {};
    try { cfg = JSON.parse(bridge.getConfig() || '{}'); } catch (e) { cfg = {}; }
    const whenLabel = { wifi: '连接 Wi-Fi 时', mobile: '使用移动数据时', any: '任意网络' }[cfg.on_demand_when] || '连接 Wi-Fi 时';
    box.innerHTML = '<div class="bb-opt-sec">启动与后台</div><div class="bb-opt-list">' +
      optSwitchRow('boot', '自启动', '开机后自动启动代理（需已授予 VPN 权限）', !!cfg.boot, false) +
      optSwitchRow('auto_run', '自动运行', '打开应用时启动代理', !!cfg.auto_run, false) +
      '<div class="bb-opt-row" data-general-ondemand role="button"><span class="bb-opt-main">' +
        '<span class="bb-opt-name">按需运行</span>' +
        '<span class="bb-opt-desc">' + (cfg.on_demand ? whenLabel + '自动启动，条件消失自动停止' : '关闭') + '</span></span>' +
        '<span class="bb-chev">›</span></div>' +
      optSwitchRow('minimize_on_exit', '退出时最小化', '返回键退到后台；关闭则关闭界面（代理照常运行）', cfg.minimize_on_exit !== false, false) +
      optSwitchRow('hide_recents', '从最近任务中隐藏', '', !!cfg.hide_recents, false) +
      optSwitchRow('notif_stop', '通知栏显示停止按钮', '', cfg.notif_stop !== false, false) +
      '</div><div class="bb-note" style="padding:8px 2px 0">自动运行会在打开应用时启动代理；按需运行只停它自己启动的那一次，手动启动的不受影响。</div>';
    box.querySelectorAll('[data-opt]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const key = btn.dataset.opt;
        const next = btn.getAttribute('aria-checked') !== 'true';
        let ok = false;
        try { ok = !!bridge.set(key, next); } catch (e) { ok = false; }
        if (!ok) { toast('保存失败'); return; }
        toast('已保存');
        renderGeneral(box);
      });
    });
    const od = box.querySelector('[data-general-ondemand]');
    if (od) od.addEventListener('click', () => {
      const cur = cfg.on_demand_when || 'wifi';
      const opts = [['wifi', '连接 Wi-Fi 时'], ['mobile', '使用移动数据时'], ['any', '任意网络']];
      openModal('按需运行',
        '<div class="bb-opt-list">' +
        optSwitchRow('on_demand', '按需运行', '满足条件自动启动，条件消失自动停止', !!cfg.on_demand, false) +
        opts.map((o) => '<div class="bb-opt-row" data-ondemand-when="' + o[0] + '" role="button">' +
          '<span class="bb-opt-main"><span class="bb-opt-name">' + o[1] + '</span></span>' +
          (cur === o[0] ? '<span class="pill blue">当前</span>' : '<span class="bb-chev">›</span>') + '</div>').join('') +
        '</div><div class="modal-actions"><button class="btn" id="odClose">关闭</button></div>');
      const modal = el('modal');
      if (modal) {
        modal.querySelectorAll('[data-opt]').forEach((btn) => {
          btn.addEventListener('click', () => {
            const next = btn.getAttribute('aria-checked') !== 'true';
            let ok = false;
            try { ok = !!bridge.set('on_demand', next); } catch (e) { ok = false; }
            if (!ok) { toast('保存失败'); return; }
            cfg.on_demand = next;
            btn.classList.toggle('on', next);
            btn.setAttribute('aria-checked', next ? 'true' : 'false');
            renderGeneral(box);
          });
        });
        modal.querySelectorAll('[data-ondemand-when]').forEach((rowEl) => {
          rowEl.addEventListener('click', () => {
            let ok = false;
            try { ok = !!bridge.setOnDemandWhen(rowEl.dataset.ondemandWhen); } catch (e) { ok = false; }
            if (!ok) { toast('保存失败'); return; }
            closeModal();
            toast('已保存');
            renderGeneral(box);
          });
        });
        const close = modal.querySelector('#odClose');
        if (close) close.addEventListener('click', closeModal);
      }
    });
  }

  function renderTunStackType(box) {
    const cur = state.tunStackType || 'mips';
    box.innerHTML = '<div class="tun-stack">' +
      '<div class="tun-stack-head"><h4>TUN 栈</h4>' +
      '<span class="pill blue">' + cur + '</span></div>' +
      '<p class="tun-stack-note">接管方式为 TUN 时生效，切换后会自动重启内核。system：TCP 交手机内核、UDP 直通；mixed：TCP+UDP 都走协议栈；mips：TCP 走协议栈、UDP 直通。</p>' +
      '<div class="segmented pill-seg">' +
      '<button data-tun-stack-type="mips" class="' + (cur === 'mips' ? 'active' : '') + '">mips</button>' +
      '<button data-tun-stack-type="system" class="' + (cur === 'system' ? 'active' : '') + '">system</button>' +
      '<button data-tun-stack-type="mixed" class="' + (cur === 'mixed' ? 'active' : '') + '">mixed</button>' +
      '</div></div>';
  }

  // 分应用代理（web 壳）：经 PerAppBridge 读写与原生页同一份
  // PerAppProxyStore，MihomoVpnService 建 TUN 时应用，改动重启后生效。
  function perAppBridge() {
    return (typeof window.PerAppBridge !== 'undefined' && window.PerAppBridge) ? window.PerAppBridge : null;
  }

  function loadPerApp() {
    if (state.perApp) return state.perApp;
    const bridge = perAppBridge();
    let cfg = { mode: 'all', packages: [] };
    if (bridge) {
      try { cfg = JSON.parse(bridge.getConfig() || '{}'); } catch (e) { /* keep default */ }
    }
    state.perApp = {
      mode: cfg.mode || 'all',
      selected: new Set(Array.isArray(cfg.packages) ? cfg.packages : []),
      apps: null,
      query: '',
      showSystem: false,
      dirty: false,
      icons: {},
    };
    return state.perApp;
  }

  function savePerAppPackages() {
    const bridge = perAppBridge();
    const pa = state.perApp;
    if (!bridge || !pa) return false;
    try { return !!bridge.setPackages(JSON.stringify(Array.from(pa.selected))); } catch (e) { return false; }
  }

  function renderPerApp(box) {
    const bridge = perAppBridge();
    if (!bridge) {
      box.innerHTML = '<div class="card-note" style="margin-top:0">分应用代理需要在 App 内使用，浏览器打开没有应用列表。</div>';
      return;
    }
    const pa = loadPerApp();
    const modes = [
      ['all', '全部代理'],
      ['allow', '仅选中走'],
      ['deny', '选中不走'],
    ];
    const note = pa.mode === 'allow'
      ? '只有勾选的应用走代理，其余直连。没勾选时等同全部代理。'
      : pa.mode === 'deny'
        ? '勾选的应用直连不走代理，其余全部走代理。'
        : '所有应用都走代理，下面的勾选不生效。';
    const running = !!(state.overview && state.overview.running);
    box.innerHTML = '<div class="perapp">' +
      '<div class="segmented pill-seg">' +
      modes.map((m) => '<button data-perapp-mode="' + m[0] + '" class="' + (pa.mode === m[0] ? 'active' : '') + '">' + m[1] + '</button>').join('') +
      '</div>' +
      '<p class="tun-stack-note">' + note + '</p>' +
      (running && pa.dirty
        ? '<div class="row between" style="margin-bottom:12px"><span class="card-note" style="margin-top:0">改动重启后生效</span>' +
          '<button class="btn primary sm" id="perAppRestart">立即重启</button></div>'
        : '') +
      '<div class="row gap-10 perapp-tools">' +
        '<input class="input perapp-search" id="perAppSearch" placeholder="搜索应用" autocomplete="off" value="' + esc(pa.query) + '">' +
        '<label class="perapp-sys"><span>系统应用</span>' +
          '<span class="script-switch"><input type="checkbox" id="perAppSystem"' + (pa.showSystem ? ' checked' : '') + '>' +
          '<span class="switch-track"></span></span></label>' +
      '</div>' +
      '<div class="row between" style="margin:10px 0 6px">' +
        '<span class="card-note" style="margin-top:0" id="perAppCount"></span>' +
        '<button class="btn sm" id="perAppClear">清空</button>' +
      '</div>' +
      '<div id="perAppList"><div class="empty">正在读取应用列表…</div></div>' +
      '</div>';

    box.querySelectorAll('[data-perapp-mode]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const next = btn.dataset.perappMode;
        if (next === pa.mode) return;
        let ok = false;
        try { ok = !!bridge.setMode(next); } catch (e) { ok = false; }
        if (!ok) { toast('保存失败'); return; }
        pa.mode = next;
        pa.dirty = true;
        renderPerApp(box);
      });
    });
    const search = box.querySelector('#perAppSearch');
    if (search) search.addEventListener('input', () => { pa.query = search.value; renderPerAppList(box); });
    const sys = box.querySelector('#perAppSystem');
    if (sys) sys.addEventListener('change', () => { pa.showSystem = sys.checked; renderPerAppList(box); });
    const clear = box.querySelector('#perAppClear');
    if (clear) clear.addEventListener('click', () => {
      if (!pa.selected.size) return;
      pa.selected.clear();
      if (!savePerAppPackages()) { toast('保存失败'); return; }
      pa.dirty = true;
      renderPerApp(box);
    });
    const restart = box.querySelector('#perAppRestart');
    if (restart) restart.addEventListener('click', async () => {
      restart.disabled = true;
      restart.textContent = '重启中…';
      try {
        await api('/api/core/restart', { method: 'POST' });
        pa.dirty = false;
        toast('正在重启…');
        renderPerApp(box);
      } catch (e) {
        toast(e.message);
        restart.disabled = false;
        restart.textContent = '立即重启';
      }
    });

    if (pa.apps) {
      renderPerAppList(box);
    } else {
      // listApps 是同步桥调用，推迟一帧让「正在读取」先画出来。
      setTimeout(() => {
        if (state.tab !== 'tools' || state.toolsTab !== 'perapp') return;
        try { pa.apps = JSON.parse(bridge.listApps() || '[]'); } catch (e) { pa.apps = []; }
        renderPerAppList(box);
      }, 30);
    }
  }

  function renderPerAppList(box) {
    const pa = state.perApp;
    const listBox = box.querySelector('#perAppList');
    if (!pa || !listBox) return;
    const count = box.querySelector('#perAppCount');
    if (count) count.textContent = '已选 ' + pa.selected.size + ' 个';
    const clear = box.querySelector('#perAppClear');
    if (clear) clear.style.visibility = pa.selected.size ? 'visible' : 'hidden';
    if (!pa.apps) return;
    const q = pa.query.trim().toLowerCase();
    const filtered = pa.apps.filter((app) =>
      (pa.showSystem || !app.system || pa.selected.has(app.pkg)) &&
      (!q || app.label.toLowerCase().indexOf(q) >= 0 || app.pkg.toLowerCase().indexOf(q) >= 0)
    ).sort((a, b) => {
      const sa = pa.selected.has(a.pkg) ? 0 : 1;
      const sb = pa.selected.has(b.pkg) ? 0 : 1;
      if (sa !== sb) return sa - sb;
      if (!!a.system !== !!b.system) return a.system ? 1 : -1;
      return a.label.toLowerCase() < b.label.toLowerCase() ? -1 : 1;
    });
    if (!filtered.length) {
      listBox.innerHTML = '<div class="empty">没有匹配的应用</div>';
      return;
    }
    const bridge = perAppBridge();
    listBox.innerHTML = filtered.map((app) => {
      const on = pa.selected.has(app.pkg);
      let icon = pa.icons[app.pkg];
      if (icon === undefined) {
        icon = '';
        if (bridge) { try { icon = bridge.getIcon(app.pkg) || ''; } catch (e) { icon = ''; } }
        pa.icons[app.pkg] = icon;
      }
      const iconHtml = icon
        ? '<img class="perapp-icon" src="' + esc(icon) + '" alt="">'
        : '<span class="perapp-icon perapp-icon-fallback">' + esc(app.label.slice(0, 1)) + '</span>';
      return '<div class="perapp-row" data-perapp-pkg="' + esc(app.pkg) + '" role="button">' +
        iconHtml +
        '<span class="perapp-main"><span class="perapp-name">' + esc(app.label) + '</span>' +
        '<span class="perapp-pkg">' + esc(app.pkg) + (app.system ? ' · 系统' : '') + '</span></span>' +
        '<input type="checkbox" class="perapp-check"' + (on ? ' checked' : '') + ' tabindex="-1">' +
        '</div>';
    }).join('');
    listBox.querySelectorAll('[data-perapp-pkg]').forEach((row) => {
      row.addEventListener('click', () => {
        const pkg = row.dataset.perappPkg;
        if (pa.selected.has(pkg)) pa.selected.delete(pkg); else pa.selected.add(pkg);
        if (!savePerAppPackages()) { toast('保存失败'); return; }
        pa.dirty = true;
        // 整页重绘会丢滚动位置，记下 #view 的 scrollTop 再恢复。
        const view = el('view');
        const top = view ? view.scrollTop : 0;
        renderPerApp(box);
        if (view) view.scrollTop = top;
      });
    });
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
        '<div class="s-row" id="coreSwitchBtn"><span class="s-ic" style="background:#34c759">▣</span><span class="s-main"><span class="s-name">内核管理</span><span class="s-desc">Dance RS / 导入 / 切换内核</span></span><span class="s-chev">›</span></div>' +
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
    const stackLabel = state.tunStack ? takeoverLabel(state.tunStack) : (tun.stack || 'TUN');
    const mem = ov.running ? (ov.mem_mib || 0) + ' MB' : '—';
    const shortcuts = [
      ['unicom', '流量监控', 'globe', 'c-blue'],
      ['host', '自定义 Host', 'bolt', 'c-amber'],
      ['conns', '活跃连接', 'globe', 'c-green'],
      ['logs', '日志', 'rules', 'c-purple'],
    ];
    const shortcutBtn = (it) => {
      const attr = it[0] === 'unicom' ? 'data-go="unicom"' : it[0] === 'host' ? 'id="homeHostCard"' : it[0] === 'conns' ? 'id="activeConnsCard"' : 'id="toolLogBtn"';
      return '<button class="bb-shortcut" ' + attr + '>' +
        '<span class="bb-s-ic ' + it[3] + '">' + svg(it[2]) + '</span><b>' + it[1] + '</b></button>';
    };
    return '<div class="bb-dash">' +
      '<section class="ag-hero">' +
        '<div class="ag-globe-wrap"><canvas id="agGlw" width="660" height="560"></canvas><canvas id="agGlobe" width="660" height="560"></canvas>' +
        '<button class="ag-power' + (ov.running ? '' : ' off') + '" id="agPower" title="启动/停止内核">' + svg('power') + '</button></div>' +
        '<button class="ag-netcheck" id="refreshNet"><span class="ag-ncdot"></span>网络检测<span class="ag-nchev">›</span></button>' +
        '<div class="ag-dual"><span>国内 <b id="egressDirect">—</b></span><span class="ag-sep"></span><span>国外 <b id="egressProxied">—</b></span></div>' +
      '</section>' +
      '<section class="ag-takeover"><span class="ag-tk-label">接管方式</span><div class="ag-tk-seg">' +
        [['tun','TUN'],['ebpf','eBPF'],['tproxy','TProxy']].map((m) =>
          '<button data-tun-stack="' + m[0] + '" class="' + ((state.tunStack || 'tun') === m[0] ? 'active' : '') + '">' + m[1] + '</button>').join('') +
      '</div></section>' +
      '<section class="ag-nodecard ag-trafficcard" id="agTrafficCard">' +
        '<div class="ag-nc-top"><b class="ag-tc-title">实时流量</b><span class="bb-flex"></span>' +
        '<span class="ag-modepill" id="agTrafficConns" role="button">连接 0 ›</span></div>' +
        '<canvas id="agSpark" class="ag-tc-spark"></canvas>' +
        '<div class="ag-tc-rates">' +
          '<div class="ag-tc-rate down"><span>↓ 下载</span><b id="agDownRate">0 B/s</b></div>' +
          '<div class="ag-tc-rate up"><span>↑ 上传</span><b id="agUpRate">0 B/s</b></div>' +
          '<div class="ag-tc-rate total"><span>累计</span><b id="agTrafficTotal">0 B</b></div>' +
        '</div>' +
      '</section>' +
      '<button id="coreToggle" style="display:none">停止</button>' +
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
  let globeTilt = 0;
  let globeZoom = 1;
  let globeDrag = false;
  let globeUserMoved = false;
  let globeGL = null;
  const GLOBE_DAY = 'data:image/jpeg;base64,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';
  const GLOBE_NIGHT = 'data:image/jpeg;base64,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CUtFFMYlLmiii4hKKWii4CUUtFFxiUUtFACUUtFABQTjtx3pKOxGTg0MBd2ce9OpgGAKWkriaHUmaTOaSmFh1FJmigLCk0gNJS0BYXNLg59KRACM+lK75xikFhWI2jnLetNFJRmmAUUUUgCiiimAlFFLQMKKKKVxBRRRQAUUUUAFFFFABRRRQAUUUUAFFFFABRRRQAUUUUAFFFFABRRRQAUUUUAFFFFABRRRQAUUUUAFSW6F5wA4UgZBqOprNEku8SDcuCfyp9UD0TZJdXDyFWCjBXHIxUSswXCHDdTUbvuxn+HvSo+BwRn+dF7hy2VhHySSRjNNpzEsck0lAwFFFFIQlFLSUxhRRRQAUUUtABRRRSEFFFFABRSUUhi0UlFABS0lFAC0UlLQAlFLRQAlFLSUAFFFFABS0lFAC0UlFAC0UlFAC0UlFAC5opKKACiiigAooooAXikoooAKWkooAWikooAWipoRAUYTFlbPBAqJsZO3pninYVxKKSlouMKKSikAtFFJQAtFJRQAtFFFAgoopKAFopKKBi0UUUxBRRRQAUUUUAFFFFABRRRQAUUUlMBaSiloGJS0UUAFFFFK4gowO/SiigLigkAikoNFAwoooouIKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooopAFFFFMAooooAKKKKACiiigAooooAKKKSkAtFJS0DCiiimIKKKKAChJGikV16g9aKOMUMYFPn+Q5B6GpWhAjPzJuTAIB5PvUOSOh4p7zNIMOT7e1SMbRShkI6EGkqriFGO9BIPQYpM0maBC0UmaM0DFoozRmi4goooouAGkpysAegP1oYgn5RgelIBtFFFAwooooAKKKKACiiloASiijNAC0UlLigApKWigBKKWigBKKWigBKKWkoAKKKKACiijNABRRmjNABRRmjNABRSZooAKUHNJRQAtFGaM0AFFJmjNAC0maKKAHEFTgjBpKSlzQAUUZozQAUUZozQAUUZozQAtFFJQAtFJmjNABS0maKAFopKXPvQIKKPxo/GmAUUfjRzQAUUUUhhRRRTEFJS0U7jCiiii4gooopXAKKKKACiiigANJS0lIYUtJRQAtFFFMQUUUUAFFFFABRRSZpALRSZozQMWikzRmgBaKTNJmgB1FNzRmgB1FNzRmgB1FNzRmgB1FNooCw7NJSUUALRSUUALRSUUALmjNJRQAuaMikooAXPtRn2pKKADNGaKKADNFFFAwooooAKKKKACiiigAooooAKKKKAClBpKKBC5ozSUUALn2oz7UlFAC59qMikooAXPtRn2pKKADNFFFAwooooAKKKKADNGaKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAzRmiigAzRmiigQZooooGFGaKKACiiigAzRmiigAzS9aSigQtFJmjNAC0UmaXNACZozRRQAZozRRQAZozRRQMKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiipYLeSckRjOOpJotcTdtyKnrGxAbYSpyAe1aFvpqlMzbt3p0xV2KCKIBVUcdzWkabe5lKtFbGPBbTSqdkYx6txT5rV0XdM+SB0XnFXr+5MCBUxub9KxqJJR0HCUpa9Bz7M/u92P9qm0UVmaBRRRQMKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACiiigAooooAKKKKACigAnoDUqW8jhWCnaf4uwotcWxFRWnHpakZklOf9kU5tKjwdsrZ7ZFX7ORn7aHcyqKsTWU0R4UuPVQTVcgjqDUtNbmiaewUUUUhhRRRQAUUUqIzsFQZY9BQISirsWmzNy5VB+tMbTrgdFDfQ1XJLsTzx7lWitK30z+Kc/wDAQf61O+nQN0Urj0NUqcmS60E7GNRV46bNuONu3tz1pg064L7SAB/ezxU8kuxXtI9yGC3knOEXjux6UtxayW+N3IPcdK244xHGqKOFGKHUOpVlyD1BrX2St5mH1h320OeorUk02NmJRyoPQYyBUTaXJ/A6n68Vm6ckaqrB9ShRVp9PuFI+QHPoamh0zIzM+D6LSUJPoN1IJXuZ9Faw0yHruf8AOiazSOJhDAHY/wB49Kr2cifbRMmipfs0/wDzxf8AKrSWBe3BCss2eQx4NSotlucVuyhRWxDpsSD95l2/IU59Ot26Bl+hqvZyI9vC5i0VrS6apUeQxQ9DnnNRrpX96b8lpezkP20LbmbRWr/ZUeP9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';
  function initGlobeGL() {
    const cv = el('agGlw');
    if (!cv) { globeGL = null; return; }
    if (globeGL && globeGL.cv === cv) return;
    const gl = cv.getContext('webgl');
    if (!gl) return;
    const vs = 'attribute vec2 p;varying vec2 v;void main(){v=p;gl_Position=vec4(p,0,1);}';
    const fs = 'precision highp float;varying vec2 v;uniform sampler2D day;uniform sampler2D night;uniform float rot;uniform float tilt;uniform float zoom;' +
    'void main(){float R=0.85*zoom;vec2 q=v/vec2(R*0.825,R);float r2=dot(q,q);' +
    'if(r2>1.0){float d=sqrt(r2)-1.0;float a=exp(-d*14.0)*0.55;gl_FragColor=vec4(vec3(0.35,0.65,1.0)*a,a);return;}' +
    'float z=sqrt(1.0-r2);vec3 n=vec3(q.x,q.y,z);float ct=cos(tilt),st=sin(tilt);vec3 m=vec3(n.x,n.y*ct+n.z*st,-n.y*st+n.z*ct);float lat=asin(clamp(m.y,-1.0,1.0));' +
    'float lon=atan(m.x,m.z)+rot;vec2 uv=vec2(fract(lon/6.2831853+0.5),0.5-lat/3.14159265);' +
    'vec3 sun=normalize(vec3(-0.75,0.25,0.62));float d=dot(n,sun);float mixv=smoothstep(-0.18,0.32,d);' +
    'vec3 dc=texture2D(day,uv).rgb*(0.35+0.85*max(d,0.0));' +
    'vec3 nc=texture2D(night,uv).rgb*1.25+vec3(0.012,0.02,0.04);' +
    'vec3 col=mix(nc,dc,mixv);float rim=pow(1.0-z,2.6);col+=vec3(0.3,0.6,1.0)*rim*0.55;' +
    'gl_FragColor=vec4(col,1.0);}';
    const sh = (t, src) => { const o = gl.createShader(t); gl.shaderSource(o, src); gl.compileShader(o); return o; };
    const pr = gl.createProgram();
    gl.attachShader(pr, sh(gl.VERTEX_SHADER, vs));
    gl.attachShader(pr, sh(gl.FRAGMENT_SHADER, fs));
    gl.linkProgram(pr); gl.useProgram(pr);
    const buf = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, buf);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1,1,-1,-1,1,1,1]), gl.STATIC_DRAW);
    const loc = gl.getAttribLocation(pr, 'p');
    gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);
    const tex = (unit, src) => {
      const t = gl.createTexture(); const img = new Image();
      img.onload = () => { gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(gl.TEXTURE_2D, t);
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, img);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.REPEAT);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
        gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR); };
      img.src = src;
    };
    tex(0, GLOBE_DAY); tex(1, GLOBE_NIGHT);
    gl.uniform1i(gl.getUniformLocation(pr, 'day'), 0);
    gl.uniform1i(gl.getUniformLocation(pr, 'night'), 1);
    gl.enable(gl.BLEND); gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
    bindGlobeDrag(cv);
    globeGL = { cv: cv, gl: gl, urot: gl.getUniformLocation(pr, 'rot'), utilt: gl.getUniformLocation(pr, 'tilt'), uzoom: gl.getUniformLocation(pr, 'zoom') };
  }
  let globeLoop = false;
  function bindGlobeDrag(cv) {
    const wrap = cv.parentElement;
    if (!wrap || wrap.dataset.dragBound) return;
    wrap.dataset.dragBound = '1';
    wrap.style.touchAction = 'none';
    let sx = 0, sy = 0, sr = 0, st0 = 0, pinch = 0, pz = 1;
    wrap.addEventListener('touchstart', (e) => {
      if (e.touches.length === 2) {
        pinch = Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);
        pz = globeZoom;
      } else {
        globeDrag = true; globeUserMoved = true; sx = e.touches[0].clientX; sy = e.touches[0].clientY; sr = globeRot; st0 = globeTilt;
      }
    }, { passive: true });
    wrap.addEventListener('touchmove', (e) => {
      e.preventDefault();
      if (e.touches.length === 2 && pinch) {
        const d = Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);
        globeZoom = Math.max(0.7, Math.min(1.7, pz * d / pinch));
      } else if (globeDrag) {
        globeRot = sr + (e.touches[0].clientX - sx) * 0.25;
        globeTilt = Math.max(-60, Math.min(60, st0 + (e.touches[0].clientY - sy) * 0.25));
      }
    }, { passive: false });
    const end = () => { globeDrag = false; pinch = 0; };
    wrap.addEventListener('touchend', end);
    wrap.addEventListener('touchcancel', end);
  }
  function drawGlobe() {
    if (globeLoop) return;
    globeLoop = true;
    let lastFrame = 0;
    const frame = (now) => {
    const cv = el('agGlobe');
    if (!cv) { globeLoop = false; return; }
    // 地球不自转、只有光点流动，30fps 足够；满帧重绘 75 城+弧线纯烧 CPU/电量。
    if (now - lastFrame < 33) { requestAnimationFrame(frame); return; }
    lastFrame = now;
    // 一屏布局下地球区高度弹性变化：canvas 必须等比缩放居中，
    // 不能 width/height 都拉满，否则地球被纵向拉成椭圆。
    const wrap = cv.parentElement;
    if (wrap && wrap.clientWidth && wrap.clientHeight) {
      const scale = Math.min(wrap.clientWidth / 660, wrap.clientHeight / 560, 340 / 660);
      const dw = Math.round(660 * scale), dh = Math.round(560 * scale);
      const key = dw + 'x' + dh;
      if (wrap.dataset.globeSize !== key) {
        wrap.dataset.globeSize = key;
        [cv, el('agGlw')].forEach((c) => { if (c) { c.style.width = dw + 'px'; c.style.height = dh + 'px'; } });
        const pw = el('agPower');
        if (pw) pw.style.bottom = Math.max(2, Math.round((wrap.clientHeight - dh) / 2) + 2) + 'px';
      }
    }
    // 地球不自转：只靠手指拖动改变 globeRot/globeTilt（bindGlobeDrag）。
    if (!cv || !cv.getContext) return;
    initGlobeGL();
    if (globeGL) {
      const gl = globeGL.gl;
      gl.uniform1f(globeGL.urot, -globeRot * Math.PI / 180);
      gl.uniform1f(globeGL.utilt, globeTilt * Math.PI / 180);
      gl.uniform1f(globeGL.uzoom, globeZoom);
      gl.viewport(0, 0, 660, 560); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    }
    const ctx = cv.getContext('2d');
    const cx = 330, cy = 280, R = 238 * globeZoom;
    const dark = document.documentElement.dataset.theme === 'dark';
    ctx.clearRect(0, 0, 660, 560);
    if (dark) for (let i = 0; i < 90; i++) {
      ctx.beginPath(); ctx.arc((i * 173) % 660, (i * 97) % 560, (i % 3) * 0.7 + 0.6, 0, 7);
      ctx.fillStyle = 'rgba(255,255,255,' + (0.25 + ((i * 37) % 60) / 100) + ')'; ctx.fill();
    }
    const proj = (lon, lat) => {
      const la = lat * Math.PI / 180, lo = (lon + globeRot) * Math.PI / 180;
      const x = Math.cos(la) * Math.sin(lo), y = Math.sin(la), z = Math.cos(la) * Math.cos(lo);
      const t = globeTilt * Math.PI / 180, ct = Math.cos(t), st = Math.sin(t);
      return [cx + x * R, cy - (y * ct - z * st) * R, y * st + z * ct];
    };
    const arc = (a, b, color, width, liftScale) => {
      const mx = (a[0] + b[0]) / 2, my = (a[1] + b[1]) / 2;
      const dx = mx - cx, dy = my - cy, dl = Math.hypot(dx, dy) || 1;
      const lift = Math.min(170, (Math.hypot(b[0] - a[0], b[1] - a[1]) * 0.42 + 24) * (liftScale || 1));
      const qx = mx + dx / dl * lift, qy = my + dy / dl * lift - 10;
      ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.quadraticCurveTo(qx, qy, b[0], b[1]);
      ctx.strokeStyle = color; ctx.lineWidth = width; ctx.stroke();
      return [qx, qy];
    };
    const pulse = (a, q, b, u, color) => {
      const px = (1-u)*(1-u)*a[0] + 2*(1-u)*u*q[0] + u*u*b[0];
      const py = (1-u)*(1-u)*a[1] + 2*(1-u)*u*q[1] + u*u*b[1];
      ctx.beginPath(); ctx.arc(px, py, 4.5, 0, 7); ctx.fillStyle = color; ctx.fill();
      ctx.beginPath(); ctx.arc(px, py, 9, 0, 7); ctx.fillStyle = color + '33'; ctx.fill();
    };
    // 只画两条抛物线（像截图那种双线）：本机（直连出口）⇄ 代理出口（标签显示地名），
    // 蓝线光点本机→代理、白线光点代理→本机，一去一回。位置用 /api/egress
    // 返回的真实经纬度；还没查到时先用南京/香港占位，查到后自动换成真实位置。
    // 内核没运行时代理出口为空，只画本机一个点、不画线。
    const eg = state.egress || {};
    const coord = (item, fbLon, fbLat) => {
      const lon = item && typeof item.lon === 'number' ? item.lon : fbLon;
      const lat = item && typeof item.lat === 'number' ? item.lat : fbLat;
      return (lon || lat) ? [lon, lat] : [fbLon, fbLat];
    };
    // 地球标签用英文地名：后端 /api/egress 的 country_en / city_en / region_en。
    const placeEn = (item, fallback) => {
      const it = item || {};
      return [it.country_en, it.city_en].filter((v, i, a) => v && a.indexOf(v) === i).join(' · ')
        || it.region_en || fallback;
    };
    const homeLL = coord(eg.direct, 118.8, 32.0);
    const hasProxy = !state.egress || !!eg.proxied;
    const nodeLL = coord(eg.proxied, 114.2, 22.3);
    const home = proj(homeLL[0], homeLL[1]), node = proj(nodeLL[0], nodeLL[1]);
    const t = Date.now() / 1000;
    const samePlace = Math.abs(homeLL[0] - nodeLL[0]) < 0.5 && Math.abs(homeLL[1] - nodeLL[1]) < 0.5;
    if (hasProxy && !samePlace && home[2] > 0.02 && node[2] > 0.02) {
      // 双线：外圈蓝线（本机→代理）、内圈白线（代理→本机），光点反向流动。
      const qOut = arc(home, node, 'rgba(125,211,252,.95)', 3.4, 1.22);
      const qBack = arc(home, node, 'rgba(232,246,255,.9)', 2.6, 0.8);
      pulse(home, qOut, node, (t * 0.4) % 1, '#38bdf8');
      pulse(home, qOut, node, (t * 0.4 + 0.5) % 1, '#38bdf8');
      pulse(node, qBack, home, (t * 0.4 + 0.25) % 1, '#0ea371');
      pulse(node, qBack, home, (t * 0.4 + 0.75) % 1, '#0ea371');
    }
    if (hasProxy && node[2] > 0.02) {
      const pr = 10 + 3 * Math.sin(t * 2.2);
      ctx.beginPath(); ctx.arc(node[0], node[1], pr + 11, 0, 7); ctx.fillStyle = 'rgba(14,163,113,.18)'; ctx.fill();
      ctx.beginPath(); ctx.arc(node[0], node[1], 11, 0, 7); ctx.fillStyle = '#0ea371'; ctx.fill();
      ctx.beginPath(); ctx.arc(node[0], node[1], 11, 0, 7); ctx.strokeStyle = '#fff'; ctx.lineWidth = 3; ctx.stroke();
      ctx.beginPath(); ctx.arc(node[0], node[1], 4, 0, 7); ctx.fillStyle = '#fff'; ctx.fill();
      // 标签显示代理出口的英文地名（如 Japan · Tokyo），不再写死「代理」；
      // 还没查到出口时才暂显 Proxy，查到后自动换成地名。
      const place = placeEn(eg.proxied, 'Proxy');
      ctx.font = '700 23px sans-serif'; ctx.fillStyle = dark ? '#7dd3fc' : '#0369a1';
      const tw = ctx.measureText(place).width;
      const tx = Math.max(6, Math.min(node[0] + 16, 654 - tw));
      ctx.fillText(place, tx, node[1] + 26);
    }
    if (home[2] > 0.02) {
      ctx.beginPath(); ctx.arc(home[0], home[1], 8, 0, 7); ctx.fillStyle = '#22312a'; ctx.fill();
      ctx.beginPath(); ctx.arc(home[0], home[1], 3.4, 0, 7); ctx.fillStyle = '#fff'; ctx.fill();
      // 本机点不写「本机」，显示直连出口 IP 的英文归属地（如 China · Nanjing）；
      // 还没查到出口时暂显 Local，查到后自动换成地名。长地名往左收，不出画布。
      const homePlace = placeEn(eg.direct, 'Local');
      ctx.font = '700 22px sans-serif'; ctx.fillStyle = dark ? '#ffffff' : '#22312a';
      const htw = ctx.measureText(homePlace).width;
      const htx = Math.max(6, Math.min(home[0] + 13, 654 - htw));
      ctx.fillText(homePlace, htx, home[1] - 12);
    }
    ctx.beginPath(); ctx.arc(cx, cy, R - 1, 0, 7);
    ctx.strokeStyle = 'rgba(120,195,255,.85)'; ctx.lineWidth = 2; ctx.stroke();
    requestAnimationFrame(frame);
    };
    frame();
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
    const stack = state.tunStack ? takeoverLabel(state.tunStack) : (tun.stack || 'TUN');
    set('tileStack', String(stack).toUpperCase());
    set('tileModeChip', modeLabel(cfg.mode || 'rule'));
    set('modeChip', modeLabel(cfg.mode || 'rule'));
    set('homeModeLabel', modeLabel(cfg.mode || 'rule'));
    document.querySelectorAll('.home-mode-item').forEach((item) => {
      item.classList.toggle('active', item.dataset.mode === (cfg.mode || 'rule'));
    });
    const tunChip = el('tunChip'); if (tunChip) tunChip.textContent = tun.enable ? 'TUN' : 'TUN 关';
    set('heroNodeLine', currentNodeName());
    set('agStackText', String(stack).toLowerCase());
    const agTun = el('agTunBtn');
    if (agTun) agTun.dataset.tunStack = state.tunStack === 'tun' ? 'ebpf' : (state.tunStack === 'ebpf' ? 'tproxy' : 'tun');
    const agPower = el('agPower');
    if (agPower) agPower.classList.toggle('off', !running);
    if (!running) {
      state.traffic.last = null;
      updateTrafficCard(0, 0, 0, 0, 0);
    }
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
      '<div class="bb-note" id="sessionNote">当前配置：' + esc((state.overview && state.overview.active) || '—') + '</div>' +
      '<div id="homeConns" class="home-conns"><div class="empty">正在读取会话…</div></div>' +
      '<div class="bb-btn-row"><button class="bb-pill-btn sm" id="homeConnsAll">' + (state.homeConnsAll ? '收起' : '查看全部') + '</button></div>'
    );
    loadHomeConns();
  }

  let connsBusy = false;
  async function loadHomeConns() {
    if (connsBusy) return;
    if (state.tab !== 'home' && state.tab !== 'tools') return;
    const box = el('homeConns');
    if (!box) return;
    connsBusy = true;
    try {
      const data = await api('/api/connections', { timeoutMs: 8000 });
      const list = ((data && data.connections) || []).slice()
        .sort((a, b) => (b.download || 0) - (a.download || 0));
      const total = data && typeof data.total === 'number' ? data.total : list.length;
      const sn = el('sessionNote');
      if (sn) sn.textContent = '当前配置：' + ((state.overview && state.overview.active) || '—');
      const box2 = el('homeConns'); if (!box2) return;
      if (el('tileConns')) el('tileConns').textContent = String(total);
      if (el('tileConns2')) el('tileConns2').textContent = String(total);
      if (!list.length) { box2.innerHTML = '<div class="empty">当前没有活动连接</div>'; return; }
      const shown = state.homeConnsAll ? list : list.slice(0, 8);
      box2.innerHTML = shown.map((c) => {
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
      }).join('') + (!state.homeConnsAll && total > 8 ? '<div class="card-note">共 ' + total + ' 个，点「查看全部」</div>' : '');
    } catch (e) {
      const cur = el('homeConns');
      if (cur) cur.innerHTML = '<div class="empty">会话读取失败：' + esc(e.message || e) + '</div>';
    } finally {
      connsBusy = false;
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

  // 首页实时流量卡：每秒拉 /api/traffic-summary（不走 overview 缓存），差值算速率
  function updateTrafficCard(downRate, upRate, downTotal, upTotal, conns) {
    const set = (id, text) => { const n = el(id); if (n) n.textContent = text; };
    set('agDownRate', fmtBytes(downRate) + '/s');
    set('agUpRate', fmtBytes(upRate) + '/s');
    set('agTrafficTotal', fmtBytes((downTotal || 0) + (upTotal || 0)));
    set('agTrafficConns', '连接 ' + (conns || 0) + ' ›');
    drawAgSpark();
  }

  function drawAgSpark() {
    const cv = el('agSpark');
    if (!cv || !cv.getContext) return;
    const w = cv.width = (cv.offsetWidth || 300) * 2;
    const h = cv.height = 96;
    let ctx = null;
    try { ctx = cv.getContext('2d'); } catch (e) { return; }
    if (!ctx) return;
    const data = state.traffic.hist.length > 1 ? state.traffic.hist : [0, 0];
    const max = Math.max.apply(null, data.concat([1024]));
    ctx.clearRect(0, 0, w, h);
    ctx.beginPath();
    data.forEach((v, i) => {
      const x = i / (data.length - 1) * w;
      const y = h - (v / max) * h * 0.8 - 6;
      if (i) ctx.lineTo(x, y); else ctx.moveTo(x, y);
    });
    ctx.strokeStyle = '#12805c';
    ctx.lineWidth = 3.4;
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';
    ctx.stroke();
    ctx.lineTo(w, h);
    ctx.lineTo(0, h);
    ctx.closePath();
    const g = ctx.createLinearGradient(0, 0, 0, h);
    g.addColorStop(0, 'rgba(18,128,92,.26)');
    g.addColorStop(1, 'rgba(18,128,92,0)');
    ctx.fillStyle = g;
    ctx.fill();
  }

  let trafficBusy = false;
  async function pollTraffic() {
    if (trafficBusy || state.tab !== 'home' || !el('agDownRate')) return;
    if (state.overview && !state.overview.running) return; // 停止时 updateHome 已归零
    trafficBusy = true;
    try {
      const data = await api('/api/traffic-summary', { timeoutMs: 5000 });
      const now = Date.now();
      const down = data.downloadTotal || 0;
      const up = data.uploadTotal || 0;
      let downRate = 0;
      let upRate = 0;
      if (state.traffic.last) {
        const dt = (now - state.traffic.last.time) / 1000;
        if (dt > 0.2) {
          downRate = Math.max(0, (down - state.traffic.last.down) / dt);
          upRate = Math.max(0, (up - state.traffic.last.up) / dt);
        }
      }
      state.traffic.last = { time: now, down: down, up: up };
      state.traffic.hist.push(downRate);
      if (state.traffic.hist.length > 40) state.traffic.hist = state.traffic.hist.slice(-40);
      updateTrafficCard(downRate, upRate, down, up, data.connections || 0);
    } catch (e) {
      // 忽略轮询中的临时错误
    } finally {
      trafficBusy = false;
    }
  }

  let overviewBusy = false;
  async function refreshOverview() {
    if (overviewBusy) return;
    overviewBusy = true;
    try {
      const ov = await api('/api/overview', { timeoutMs: 10000 });
      updateSpeeds(ov);
      state.overview = ov;
      updateHeaderSub();
      if (!state.memLoaded) { state.memLoaded = true; api('/api/memory-mode').then((ms) => { state.memMode = ms && ms.mode ? ms.mode : null; if (state.tab === 'home') render(); }).catch(() => {}); }
      if (state.tab === 'home') {
        updateHome();
        renderHeader();
      }
      if (state.tab === 'proxies' && !state.subpage && state.proxies &&
          ((ov.configs && ov.configs.mode) || 'rule') !== state._proxiesMode) {
        renderProxies();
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
      // 出口手动刷新：没查过显示点网络检测获取，失败保持提示到下次成功
      direct.textContent = state.egressHidden ? '已隐藏'
        : (state.egressFailed ? '获取失败，点网络检测重试' : '点网络检测获取');
      proxied.textContent = state.egressHidden ? '已隐藏'
        : (state.egressFailed ? '获取失败' : '点网络检测获取');
      return;
    }
    const fill = (node, item) => {
      if (!item) { node.textContent = '—'; return; }
      const ip = state.egressHidden ? '***.***.***.***' : (item.ip || '—');
      const short = String(item.label || '未知位置').split(' ').slice(0, 3).join(' ');
      node.textContent = short;
      node.title = (item.label || '') + ' (' + ip + ')';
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
    if (state.tab === 'profiles') renderProfiles();
  }
  function loadHostOverride() {
    if (state.hostLoaded) return Promise.resolve(state.hostOverride);
    state.hostLoaded = true;
    return api('/api/host-override').then((d) => {
      state.hostOverride = d;
      updateHomeHost();
      return d;
    }).catch(() => { state.hostLoaded = false; return state.hostOverride; });
  }

  async function loadQuota(force) {
    if (state.quotaLoading) return;
    state.quotaLoading = true;
    const btn = el('quotaRefresh');
    if (btn) btn.classList.add('spin');
    try {
      if (force) await api('/api/quota/refresh', { method: 'POST', timeoutMs: 60000 });
      state.quota = await api('/api/quota', { timeoutMs: 8000 });
      updateQuota();
    } catch (e) {
      if (force) toast(e.message);
      try { state.quota = await api('/api/quota'); updateQuota(); } catch (err) { /* 忽略 */ }
    } finally {
      state.quotaLoading = false;
      if (btn) btn.classList.remove('spin');
    }
  }

  // 出口位置查到后，把地球转到本机/代理中点朝向，保证两条抛物线在正面；
  // 用户手动拖过之后就不再抢方向。
  function centerGlobeOnEgress() {
    if (globeUserMoved || !state.egress) return;
    const pts = [state.egress.direct, state.egress.proxied]
      .filter((i) => i && typeof i.lon === 'number' && (i.lon || i.lat));
    if (!pts.length) return;
    let x = 0, y = 0;
    pts.forEach((i) => { const r = i.lon * Math.PI / 180; x += Math.cos(r); y += Math.sin(r); });
    if (!x && !y) return;
    globeRot = -Math.atan2(y, x) * 180 / Math.PI;
  }

  async function loadEgress(force) {
    if (state.egressLoading) return;
    state.egressLoading = true;
    const btn = el('refreshNet');
    if (btn) btn.classList.add('spin');
    try {
      const data = await api('/api/egress' + (force ? '?refresh=1' : ''), { timeoutMs: 12000 });
      state.egress = data;
      state.egressFailed = false;
      centerGlobeOnEgress();
      renderEgress();
    } catch (e) {
      state.egress = null;
      state.egressFailed = true;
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
    const nowText = typeof delay === 'number' && delay > 0 ? ' · ' + delay + ' ms' : '';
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
    const mode = (state.overview && state.overview.configs && state.overview.configs.mode) || data.mode || 'rule';
    state._proxiesMode = mode;
    const groups = Object.entries(data.proxies || {})
      .filter(([, p]) => Array.isArray(p.all) && p.all.length > 0)
      .filter(([, p]) => ['Selector', 'URLTest', 'Fallback', 'LoadBalance', 'Smart', 'Relay'].includes(p.type))
      // GLOBAL 只在全局模式显示（全局流量走它的选中项），规则/直连模式藏起来不占位。
      .filter(([name]) => name !== 'GLOBAL' || mode === 'global')
      .sort((a, b) => (a[0] === 'GLOBAL' ? -1 : b[0] === 'GLOBAL' ? 1 : 0));
    state.proxyGroups = groups.map(([name, p]) => ({ name: name, now: p.now || '', type: p.type, all: p.all.slice() }));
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
      const dots = g.all.slice(0, 40).map((n) => { // 点阵封顶 40（纯装饰，与原生壳一致）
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
        // 首显封顶：展开 100 个、筛选全展开时每组 50 个，点「显示全部」展开其余（与原生壳一致）
        const cap = activeFilter ? 50 : 100;
        const shownRows = state.proxyShowAll.has(g.name) ? rows : rows.slice(0, cap);
        shownRows.forEach((row) => {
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
        if (rows.length > shownRows.length) {
          html += '<button class="bb-pill-btn sm" data-proxy-show-all="' + gi + '">显示全部 ' + rows.length + ' 个节点</button>';
        }
        html += '</div>';
      }
      html += '</section>';
    });
    html += '</div>';
    view.innerHTML = html;
  }

  async function loadProxies(timeoutMs, attempt) {
    attempt = attempt || 0;
    const membersOf = (d) => {
      if (!d || !d.proxies) return 0;
      return Object.values(d.proxies).reduce((n, p) =>
        n + (Array.isArray(p.all) ? p.all.length : 0), 0);
    };
    const incompleteOf = (d) => !!(d && d.proxies &&
      Object.values(d.proxies).some((p) => Array.isArray(p.all) && p.all.length === 0));
    const hasGroups = (d) => membersOf(d) > 0;
    const shouldRun = !!(state.overview && state.overview.running);
    // 自动续拉：provider 后台填充未补全（组为空/成员缩水）/空结果时
    // 按 0.8/1.5/2.5/4 秒退避最多续拉 4 次，进页一次显示全，
    // 不用手动刷新好几次；缩水结果不覆盖更全的旧数据。
    const followUp = () => {
      if (attempt < 4 && shouldRun) {
        setTimeout(() => loadProxies(timeoutMs, attempt + 1),
          [800, 1500, 2500, 4000][attempt]);
        return true;
      }
      return false;
    };
    try {
      const data = await api('/api/mihomo/proxies', { timeoutMs: timeoutMs || 15000 });
      const shrink = hasGroups(state.proxies) && membersOf(data) < membersOf(state.proxies);
      if ((!hasGroups(data) || shrink) && hasGroups(state.proxies)) {
        followUp();
        return;
      }
      if (!hasGroups(data) && shouldRun && attempt < 4) {
        followUp();
        return;
      }
      state.proxies = data;
      if (state.tab === 'proxies') renderProxies();
      if (state.tab === 'home') updateHome();
      if (incompleteOf(data)) followUp();
    } catch (e) {
      if (!state.proxies && shouldRun && attempt < 4) {
        followUp();
        return;
      }
      if (state.tab === 'proxies' && !state.proxies) {
        el('view').innerHTML = '<div class="card"><div class="empty">' + esc(e.message) + '</div></div>';
      }
    }
  }

  let selectNodeBusy = false;
  async function selectNode(gi, ni) {
    if (selectNodeBusy) return;
    const g = state.proxyGroups[gi];
    if (!g) return;
    selectNodeBusy = true;
    const node = g.all[ni];
    try {
      await api('/api/mihomo/proxies/' + encodeURIComponent(g.name), {
        method: 'PUT',
        body: JSON.stringify({ name: node }),
      });
      toast('已切换到 ' + node);
      state.egress = null; // 节点变了，国外出口作废，下次进首页重查
      await loadProxies();
    } catch (e) {
      toast(e.message);
    } finally {
      selectNodeBusy = false;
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
          const timeoutMs = state.delayTimeout || 5000;
          const url = '/api/mihomo/proxies/' + encodeURIComponent(node) +
            '/delay?timeout=' + timeoutMs + '&url=' + encodeURIComponent('http://1.1.1.1/generate_204');
          const out = await api(url, { timeoutMs: timeoutMs + 3000 });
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

  let setModeBusy = false;
  async function setMode(mode) {
    if (setModeBusy) return;
    setModeBusy = true;
    try {
      await api('/api/mihomo/configs', { method: 'PATCH', body: JSON.stringify({ mode: mode }) });
      if (state.overview && state.overview.running) {
        try { await api('/api/core/restart', { method: 'POST' }); } catch (e2) { /* ignore */ }
      }
      if (state.overview && state.overview.configs) state.overview.configs.mode = mode;
      toast('代理模式已切换为 ' + modeLabel(mode)); closeModal(); if (state.tab === 'home') render();
      state.egress = null;
      renderProxies();
      updateHome();
    } catch (e) {
      toast(e.message);
    } finally {
      setModeBusy = false;
    }
  }


  // 内置配置已删除，订阅/自配原文直接生效。只剩一种情况要提示：
  // 以前自己设的自定义覆写还开着时，订阅页顶部一行可一键关掉。
  function currentOverride() {
    const ov = state.overrideData && state.overrideData.override;
    return (ov && ov.enabled && (ov.has_content || String(ov.content || '').trim())) ? ov : null;
  }


  async function loadOverride() {
    try { state.overrideData = await api('/api/override?lite=1'); } catch (e) { /* 读不到不挡订阅列表 */ }
  }

  async function setOverride(override, msg) {
    if (state.overrideBusy) return;
    state.overrideBusy = true;
    renderProfiles();
    try {
      const res = await api('/api/override', { method: 'PUT', timeoutMs: 60000, body: JSON.stringify({ override: override }) });
      await loadOverride();
      const warn = res && res.warnings && res.warnings.length ? '（' + res.warnings[0] + '）' : '';
      toast(msg + warn);
      await loadProfiles(true);
      await refreshOverview();
    } catch (e) {
      toast(e.message);
      renderProfiles();
    } finally {
      state.overrideBusy = false;
      renderProfiles();
    }
  }

  // 配置节点诊断（订阅页右上角）：后端直查内核 /proxies 与
  // /providers/proxies，状态码/字节/空组/未匹配原样显示，可复制。
  async function openDiagnose() {
    openModal('配置节点诊断', '<div class="empty">正在诊断…</div>');
    let d;
    try {
      d = await api('/api/diagnose', { timeoutMs: 15000 });
    } catch (e) {
      const body = el('modalBody');
      if (body) body.innerHTML = '<div class="empty">诊断失败：' + esc(e.message) + '</div>';
      return;
    }
    const px = d.proxies || {}, pv = d.providers || {}, cfg = d.config || {};
    const lines = [];
    lines.push('内核：' + (d.running ? '运行中' : '未运行') + ' · 当前配置：' + (d.active || '无') +
      (d.override ? ' · 覆写：' + d.override : ''));
    lines.push('代理组 ' + (px.groups || 0) + ' · 节点 ' + (px.nodes || 0) + ' · 未匹配 ' + (px.unmatched || 0));
    lines.push('/proxies 键数量: ' + (px.keys || 0) +
      '（ok=' + !!px.ok + ' HTTP ' + (px.status || 0) + ' 响应字节=' + (px.bytes || 0) + '）');
    if (px.error) lines.push('/proxies 错误: ' + px.error);
    lines.push('provider: ok=' + !!pv.ok + ' 订阅数=' + (pv.count || 0) +
      ' 索引节点=' + (pv.indexed || 0) + ' 响应字节=' + (pv.bytes || 0));
    if (pv.error) lines.push('provider 错误: 请求 /providers/proxies | HTTP ' + (pv.status || 0) +
      ' | 返回 ' + (pv.bytes || 0) + ' 字节 | ' + pv.error);
    (pv.items || []).forEach((it) => {
      lines.push('  · ' + it.name + '（' + (it.vehicle_type || '?') + '）节点 ' + it.proxies +
        (it.updated_at ? ' · 更新 ' + it.updated_at : ''));
    });
    if ((px.empty_groups || []).length) lines.push('空代理组: ' + px.empty_groups.join('、'));
    if ((px.unmatched_names || []).length) lines.push('未匹配名字: ' + px.unmatched_names.join('、'));
    lines.push('生效配置声明: 节点 ' + (cfg.proxies || 0) + ' · 代理组 ' + (cfg.proxy_groups || 0) +
      ' · proxy-providers ' + (cfg.proxy_providers || 0) + ' · rule-providers ' + (cfg.rule_providers || 0) +
      ' · 规则 ' + (cfg.rules || 0));
    if (cfg.error) lines.push('生效配置错误: ' + cfg.error);
    // 一句话结论
    let verdict;
    if (!d.running) verdict = '内核没运行，先启动再诊断。';
    else if (!px.ok) verdict = '内核控制接口 /proxies 报错（见上），代理页读不到组和节点。';
    else if (!pv.ok) verdict = '/providers/proxies 报错，订阅节点索引取不到，provider 节点不会显示。';
    else if ((px.nodes || 0) === 0 && (pv.indexed || 0) === 0) verdict = '内核里一个节点都没有：provider 没拉到或配置里没节点，看空组和生效配置声明。';
    else if ((px.empty_groups || []).length) verdict = '有空代理组，选到空组就没网；多半是对应 provider 还没拉下来。';
    else verdict = '组和节点都正常。';
    const text = lines.join('\n');
    const body = el('modalBody');
    if (!body) return;
    body.innerHTML =
      '<div class="bb-note" style="padding:0 2px 8px">' + esc(verdict) + '</div>' +
      '<pre class="diag-pre">' + esc(text) + '</pre>' +
      '<div class="modal-actions">' +
        '<button class="btn" id="diagAgain">重新诊断</button>' +
        '<button class="btn primary" id="diagCopy">复制结果</button>' +
      '</div>';
    el('diagAgain').addEventListener('click', openDiagnose);
    el('diagCopy').addEventListener('click', () => copyText(text));
  }

  function renderProfiles() {
    if (state.tab !== 'profiles') return;
    const view = el('view');
    if (!state.profiles) {
      view.innerHTML = '<div class="bb-card bb-empty-card"><div class="empty">正在加载配置…</div></div>';
      return;
    }
    const items = state.profiles.profiles || [];
    // 上版（原生）订阅页：剪贴板导入行 + 上传配置，卡片平铺不折叠，
    // 配额直接嵌在每条订阅里（导入即存），不单独成框。
    const ov = currentOverride();
    const hh = state.hostOverride || {};
    const hostVal = hh.host || '';
    const hostOn = !!(hh.enabled && hostVal);
    const hostLine = hostVal
      ? '<div class="bb-host-line"><span class="bb-host-main">自定义 Host <b>' + esc(hostVal) + '</b>' +
        '<span class="bb-host-state">' + (hostOn ? '已启用' + (hh.sync_sni !== false ? ' · 同步 SNI' : '') + ' · 已写入订阅原文' : '已保存，未启用') + '</span></span>' +
        '<span class="bb-flex"></span><button class="bb-text-btn" id="profilesHostBtn">修改</button></div>'
      : '';
    let html = '<div class="bb-page bb-profiles">' +
      '<div class="bb-sub-top">' +
        '<button class="bb-text-btn" id="clipImportBtn">从剪贴板导入</button>' +
        '<span class="bb-flex"></span>' +
        '<button class="bb-text-btn" id="uploadConfigBtn">⬆ 上传配置</button>' +
      '</div>' +
      (ov ? '<div class="bb-sub-top"><span class="bb-sub-hint">自定义覆写「' + esc(ov.name) + '」生效中，当前配置原文被盖住</span>' +
        '<span class="bb-flex"></span><button class="bb-text-btn" id="clearOverrideBtn">关闭覆写</button></div>' : '') +
      hostLine;
    if (!items.length) {
      html += '<div class="bb-card bb-empty-card"><div class="empty">还没有订阅，点右上角 + 从链接导入，或从剪贴板导入。</div></div>';
    }
    items.forEach((p, i) => {
      // Mishka 版式（同原生）：名称+URL、徽标（完整配置/本地修改/使用中）、
      // 结构警告、配额条、底行更新时间+三图标钮（编辑/更新/删除），点卡启用。
      const qFallback = (p.active && state.quota && state.quota.available) ? state.quota : null;
      const qTotal = p.quota_total > 0 ? p.quota_total : (qFallback ? qFallback.total || 0 : 0);
      const qUsed = p.quota_total > 0 ? (p.quota_used || 0) : (qFallback ? qFallback.used || 0 : 0);
      const qExpire = p.quota_total > 0 ? (p.quota_expire || 0) : (qFallback ? qFallback.expire || 0 : 0);
      const busy = profileBusyName === p.name;
      const anyBusy = !!profileBusyName || refreshAllBusy;
      html += '<section class="bb-card bb-profile profile-card' + (p.active ? ' active' : '') +
        '" data-profile-index="' + i + '">' +
        '<div class="bb-profile-head">' +
          '<span class="bb-profile-main">' +
            '<span class="bb-profile-name">' + esc(p.name) + '</span>' +
            (p.source_url ? '<span class="bb-profile-sub">' + esc(p.source_url) + '</span>' : '') +
          '</span>' +
          ((currentOverride() && currentOverride().kind === 'full' && currentOverride().source === 'profile:' + p.name) ? '<em class="bb-tag">完整配置</em>' : '') +
          (p.has_local_edits ? '<em class="bb-tag warn">本地修改</em>' : '') +
          (p.active ? '<em class="bb-tag">使用中</em>' : '') +
        '</div>';
      if (p.structure_warning) {
        html += '<div class="bb-profile-warn">' + esc(p.structure_warning) + '</div>';
      }
      if (qTotal > 0) {
        const pct = Math.min(100, Math.max(0, qUsed / qTotal * 100));
        const parts = ['剩余 ' + fmtBytes(Math.max(0, qTotal - qUsed))];
        if (qExpire > 0) parts.push('到期 ' + fmtDate(qExpire));
        if (p.quota_from === 'manual') parts.push('手动设置');
        html += '<div class="bb-quota">' +
          '<div class="bb-quota-row"><b>' + fmtBytes(qUsed) + '</b><span class="bb-quota-total">/ ' + fmtBytes(qTotal) + '</span>' +
          '<span class="bb-flex"></span><span class="bb-quota-pct">已用 ' + pct.toFixed(1) + '%</span></div>' +
          '<div class="bb-quota-bar"><i style="width:' + pct.toFixed(1) + '%"></i></div>' +
          '<div class="bb-quota-sub">' + esc(parts.join(' · ')) + '</div></div>';
      } else if (p.source_url || p.active) {
        html += '<div class="bb-quota-sub bb-quota-none">' +
          (p.active ? '未获取到配额，可刷新或手动设置' : '未获取到配额，更新订阅后显示') + '</div>';
      }
      const iconBtn = (act, icon, title, disabled, danger) =>
        '<button class="bb-profile-icon' + (danger ? ' danger' : '') + '" data-profile-act="' + act +
        '" data-index="' + i + '" title="' + title + '" aria-label="' + title + '"' +
        (disabled ? ' disabled' : '') + '>' + svg(icon) + '</button>';
      html += '<div class="bb-profile-foot">' +
        '<span class="bb-profile-meta">' +
          (p.updated_at ? '<span>更新于 ' + esc(p.updated_at) + '</span>' : '') +
          (p.update_interval_min > 0 ? '<span>自动更新：每 ' + esc(p.update_interval_min) + ' 分钟</span>' : '') +
          (busy ? '<span class="bb-profile-busy">处理中…</span>' : '') +
        '</span>' +
        iconBtn('edit-profile', 'more', '编辑', anyBusy, false) +
        iconBtn('refresh', 'refresh', '更新订阅', !p.source_url || anyBusy, false) +
        iconBtn('delete', 'trash', '删除', p.active || anyBusy, true) +
        '</div></section>';
    });
    html += '</div>';
    if (html === state.profilesHtml && view.querySelector('.bb-profiles')) return;
    state.profilesHtml = html;
    view.innerHTML = html;
    const clipBtn = el('clipImportBtn');
    if (clipBtn) clipBtn.addEventListener('click', importProfileFromClipboard);
    const uploadBtn = el('uploadConfigBtn');
    if (uploadBtn) uploadBtn.addEventListener('click', pickProfileFile);
    const clearOvBtn = el('clearOverrideBtn');
    if (clearOvBtn) clearOvBtn.addEventListener('click', () => setOverride(null, '已关闭覆写，当前配置原文生效'));
    const hostBtn = el('profilesHostBtn');
    if (hostBtn) hostBtn.addEventListener('click', openHomeHostModal);
  }

  function loadProfiles(force) {
    // 马上加载：本地缓存先画（冷启动也秒开），后台再拉新列表覆盖；
    // 4 秒内刚拉过不重复拉（来回切页不转圈），改动后调用方传 force。
    // 覆写状态走 lite（不拉全文/脚本）；配额只在启用条目没存配额时才补。
    if (state.profiles) renderProfiles();
    if (!force && state.profilesLoading) return state.profilesLoading;
    if (!force && state.profiles && Date.now() - state.profilesAt < 4000) {
      return Promise.resolve();
    }
    const seq = (state.profilesSeq = (state.profilesSeq || 0) + 1);
    const run = (async () => {
      try {
        const data = await api('/api/profiles');
        if (seq !== state.profilesSeq) return; // 已有更新的一趟，旧结果丢弃
        state.profiles = data;
        state.profilesAt = Date.now();
        try { localStorage.setItem('mihomo-profiles-cache', JSON.stringify(state.profiles)); } catch (e) { /* ignore */ }
        renderProfiles();
      } catch (e) {
        if (!state.profiles && state.tab === 'profiles') {
          el('view').innerHTML = '<div class="card"><div class="empty">' + esc(e.message) + '</div></div>';
        }
        return;
      }
      const items = (state.profiles && state.profiles.profiles) || [];
      const needQuota = items.some((it) => it.active && !(it.quota_total > 0));
      Promise.all([
        loadOverride(),
        loadHostOverride(),
        needQuota ? api('/api/quota').then((q) => { state.quota = q; }).catch(() => {}) : Promise.resolve(),
      ]).then(() => renderProfiles());
    })();
    state.profilesLoading = run;
    run.finally(() => { if (state.profilesLoading === run) state.profilesLoading = null; });
    return run;
  }

  function openModal(title, html) {
    $('#modalTitle').textContent = title;
    $('#modalBody').innerHTML = html;
    $('#modal').classList.add('show');
  }

  function closeModal(force) {
    // 编辑订阅弹窗有未保存草稿时，点 ×/遮罩/Esc 先确认丢弃（原生分区页
    // 返回同理）；内部跳转（YAML/Host）传 force，不重复问。
    if (!force && profileEditor && profileEditorDirty()) {
      if (!confirm('有未保存的修改，关闭将丢弃，确定关闭？')) return false;
    }
    if (!force) profileEditor = null;
    const active = document.activeElement;
    if (active && active !== document.body && typeof active.blur === 'function') {
      active.blur();
    }
    $('#modal').classList.remove('show');
    $('#modalBody').innerHTML = '';
    return true;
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
    await loadProfiles(true);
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
          const errs = [];
          for (const line of lines) {
            try { await importProfile({ url: line, content: null }); ok++; }
            catch (e) { errs.push(e.message); }
          }
          await finishProfileImport('已从剪贴板导入 ' + ok + ' 条订阅' +
            (errs.length ? '，失败 ' + errs.length + ' 条：' + errs[0] : ''));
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

  async function openEditModal(name, opts) {
    const returnToEditor = !!(opts && opts.returnToEditor && profileEditor);
    try {
      const data = await api('/api/profiles/' + encodeURIComponent(name) + '/raw');
      await loadHostOverride();
      const hh = state.hostOverride || {};
      const hostBanner = hh.host
        ? '<div class="bb-host-banner">自定义 Host <b>' + esc(hh.host) + '</b> ' +
          (hh.enabled ? '已启用，已写入本订阅原文（下方节点里能看到；更新订阅后自动重新写入）' : '已保存，未启用') + '</div>'
        : '';
      openModal('编辑配置 · ' + name,
        hostBanner +
        '<div class="field"><textarea class="textarea" id="editYaml" spellcheck="false"></textarea></div>' +
        '<div class="modal-actions"><button class="btn" id="editCancel">取消</button>' +
        '<button class="btn primary" id="editSave">保存并应用</button></div>'
      );
      $('#editYaml').value = data.content || '';
      $('#editCancel').addEventListener('click', () => {
        if (returnToEditor) reopenProfileEditor(false);
        else closeModal();
      });
      $('#editSave').addEventListener('click', async () => {
        const btn = $('#editSave');
        btn.disabled = true;
        btn.textContent = '保存中…';
        try {
          const out = await api('/api/profiles/' + encodeURIComponent(name) + '/raw', {
            method: 'PUT',
            body: JSON.stringify({ content: $('#editYaml').value }),
          });
          toast(out && out.restarted ? '已保存并重启内核' : '已保存');
          if (returnToEditor) reopenProfileEditor(true);
          else closeModal();
          await loadProfiles(true);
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
    const panel = el('corePanel');
    if (panel && state.tab === 'tools' && state.toolsTab === 'cores') {
      panel.innerHTML = html;
    } else {
      openModal('内核管理', html);
    }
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
      const modalOpen = !!document.querySelector('#modal.show [data-core-pick]') || !!el('corePanel');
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
      const res = await fetchTimeout('/api/cores/import?name=' + encodeURIComponent(file.name || 'core'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/octet-stream' },
        body: file,
      }, 120000);
      const text = await res.text();
      let data = null;
      try { data = text ? JSON.parse(text) : null; } catch (e) { data = null; }
      if (!res.ok) throw new Error('导入失败：' + ((data && data.detail) || ('请求失败（' + res.status + '）')));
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
    openModal('手动设置配额',
      '<div class="field"><label class="field-label">已用流量 (GB)</label>' +
      '<input class="input" id="quotaUsed" type="number" min="0" step="0.01" placeholder="例如 7.42"></div>' +
      '<div class="field"><label class="field-label">总流量 (GB)</label>' +
      '<input class="input" id="quotaTotalInput" type="number" min="0" step="0.01" placeholder="例如 10"></div>' +
      '<div class="field"><label class="field-label">到期日期 (yyyy-MM-dd，可空)</label>' +
      '<input class="input" id="quotaExpireInput" type="date"></div>' +
      '<div class="modal-actions">' +
      (q.from === 'manual' ? '<button class="btn danger" id="quotaClear">清除手动配额</button>' : '') +
      '<button class="btn" id="quotaCancel">取消</button>' +
      '<button class="btn primary" id="quotaSave">保存</button></div>'
    );
    if (q.total) {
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
        if (state.tab === 'profiles') await loadProfiles(true);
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
        if (state.tab === 'profiles') await loadProfiles(true);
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
        await api('/api/quota/refresh', { method: 'POST', timeoutMs: 60000 });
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
      const hw = state.hostOverride.warnings || [];
      toast(hw.length ? hw[0] : (on ? '已取消 Host，恢复订阅原文，内核重启中' : '自定义 Host 已启用，已写入订阅原文，内核重启中'));
    } catch (e) {
      toast(e.message);
    }
  }

  function openHomeHostModal(onDone) {
    const h = state.hostOverride || {};
    const cur = h.host || '';
    const on = !!(h.enabled && cur);
    const sync = h.sync_sni !== false;
    openModal('自定义 Host',
      '<div class="field"><label class="field-label">Host</label>' +
      '<input class="input" id="hmHostInput" placeholder="example.com" autocomplete="off" value="' + esc(cur) + '"></div>' +
      '<label class="check-line"><input type="checkbox" id="hmHostSync"' + (sync ? ' checked' : '') + '>同步 TLS SNI</label>' +
      '<div class="card-note">保存后直接写进订阅原文：ws/http/h2/xhttp/httpupgrade、http/cns、ss 插件、snell 混淆等有 Host 的节点原本没写也会补上，编辑 YAML 里能看到；同步 SNI 时 grpc/anytls/hy2/tuic/shadow-tls 等 SNI 一并改。取消 Host 恢复节点原来的 Host/SNI。</div>' +
      '<div class="modal-actions">' +
        (onDone ? '<button class="btn" id="hmHostBack">返回</button>' : '') +
        (cur ? '<button class="btn danger" id="hmHostOff">取消 Host</button>' : '') +
        '<button class="btn primary" id="hmHostSave">' + (on ? '保存' : '保存并启用') + '</button>' +
      '</div>'
    );
    const submit = async (payload, msg) => {
      ['#hmHostSave', '#hmHostOff'].forEach((sel) => {
        const b = $(sel); if (b) b.disabled = true;
      });
      try {
        state.hostOverride = await api('/api/host-override', { method: 'PUT', body: JSON.stringify(payload) });
        if (onDone) onDone();
        else closeModal();
        updateHomeHost();
        const hw = state.hostOverride.warnings || [];
        toast(hw.length ? hw[0] : msg);
      } catch (e) {
        toast(e.message);
        ['#hmHostSave', '#hmHostOff'].forEach((sel) => {
          const b = $(sel); if (b) b.disabled = false;
        });
      }
    };
    const backBtn = $('#hmHostBack');
    if (backBtn) backBtn.addEventListener('click', () => onDone());
    $('#hmHostSave').addEventListener('click', () => {
      const v = $('#hmHostInput').value.trim();
      if (!v) { toast('请填写 Host'); return; }
      submit({ host: v, enabled: true, sync_sni: $('#hmHostSync').checked }, '自定义 Host 已设为 ' + v + '，已写入订阅原文，内核重启中');
    });
    const off = $('#hmHostOff');
    if (off) off.addEventListener('click', () => {
      if (on) submit({ host: cur, enabled: false, sync_sni: sync }, '已取消 Host，恢复订阅原文，内核重启中');
      else submit({ host: '', enabled: false, sync_sni: sync }, '已取消 Host，恢复订阅原文，内核重启中');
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

  // 订阅单条操作与全部更新互斥（同原生 busyName/refreshAllBusy）：
  // 卡片图标钮、点卡启用、页头全部更新都看这两个状态禁用。
  let profileBusyName = '';
  let refreshAllBusy = false;
  async function handleProfileAction(act, index) {
    if (profileBusyName || refreshAllBusy) return;
    const p = state.profiles && state.profiles.profiles ? state.profiles.profiles[index] : null;
    if (!p) return;
    if (act === 'edit-profile') { openProfileEditModal(index); return; }
    if (act === 'quota-manual') { openQuotaModal(); return; }
    if (act === 'edit') { openEditModal(p.name); return; }
    if (act === 'delete' && !confirm('确定删除配置「' + p.name + '」吗？')) return;
    if (act === 'as-full' && !confirm('把「' + p.name + '」设为完整配置？\n它的规则、分组、DNS 生效，当前订阅只合并节点进来。\n这是当前内容的快照：之后改这份配置或更新订阅，要再点一次同步。')) return;
    if (act === 'extend') { openExtend(p.name); return; }
    profileBusyName = p.name;
    renderProfiles();
    try {
      if (act === 'activate') {
        await api('/api/profiles/' + encodeURIComponent(p.name) + '/activate', { method: 'POST' });
        toast('已启用 ' + p.name);
        await loadProfiles(true);
        await refreshOverview();
      } else if (act === 'refresh') {
        const out = await api('/api/profiles/' + encodeURIComponent(p.name) + '/refresh', { method: 'POST', timeoutMs: 60000 });
        const warn = out && out.warnings && out.warnings.length ? '（' + out.warnings[0] + '）' : '';
        toast('订阅已更新' + warn);
        await loadProfiles(true);
        await refreshOverview();
      } else if (act === 'quota-refresh') {
        await api('/api/quota/refresh', { method: 'POST', timeoutMs: 60000 });
        toast('配额已刷新');
        await loadProfiles(true);
      } else if (act === 'as-full') {
        const raw = await api('/api/profiles/' + encodeURIComponent(p.name) + '/raw');
        if (!raw || !String(raw.content || '').trim()) { toast('这份配置是空的'); return; }
        await setOverride({ name: p.name, enabled: true, kind: 'full', content: raw.content, source: 'profile:' + p.name },
          '已把「' + p.name + '」设为完整配置');
      } else if (act === 'delete') {
        await api('/api/profiles/' + encodeURIComponent(p.name), { method: 'DELETE' });
        toast('已删除');
        await loadProfiles(true);
      }
    } catch (e) {
      toast(e.message);
    } finally {
      profileBusyName = '';
      renderProfiles();
    }
  }

  // 全部更新：后端逐条刷新有链接的订阅、无链接跳过，汇总弹窗逐条展示
  // （含本地修改重放 warnings），同原生 refreshAll。
  async function refreshAllProfiles() {
    if (refreshAllBusy || profileBusyName) return;
    refreshAllBusy = true;
    renderHeader();
    renderProfiles();
    try {
      const out = await api('/api/profiles/refresh-all', { method: 'POST', timeoutMs: 180000, body: '{}' });
      const lines = ['共 ' + (out.total || 0) + ' 条：成功 ' + (out.success || 0) +
        '，失败 ' + (out.failed || 0) + '，跳过 ' + (out.skipped || 0) + '（无订阅链接）'];
      (out.results || []).forEach((r) => {
        if (r.skipped) lines.push('· ' + r.name + '：跳过（无订阅链接）');
        else if (r.ok) {
          lines.push('· ' + r.name + '：已更新' + (r.restarted ? '（已重启内核）' : ''));
          (r.warnings || []).forEach((w) => lines.push('    ' + w));
        } else {
          lines.push('· ' + r.name + '：失败 ' + (r.error || '未知错误'));
          (r.warnings || []).forEach((w) => lines.push('    ' + w));
        }
      });
      openModal('全部更新完成',
        '<pre class="diag-pre">' + esc(lines.join('\n')) + '</pre>' +
        '<div class="modal-actions"><button class="btn primary" id="refreshAllOk">知道了</button></div>');
      $('#refreshAllOk').addEventListener('click', () => closeModal());
      await loadProfiles(true);
      await refreshOverview();
    } catch (e) {
      toast(e.message);
    } finally {
      refreshAllBusy = false;
      renderHeader();
      renderProfiles();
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
      html += profileMenuItem('sync', 'refresh', '同步', { disabled: !p.source_url });
      html += profileMenuItem('more', 'more', '更多', { chev: 'chev' });
      html += profileMenuItem('delete', 'trash', '删除', { cls: 'danger' });
    } else {
      html += profileMenuItem('back', 'back', '返回', { cls: 'muted' });
      if (!p.active) html += profileMenuItem('activate', 'power', '设为当前配置');
      html += profileMenuItem('yaml', 'code', '编辑 YAML');
      if (p.active) {
        html += profileMenuItem('quota-refresh', 'refresh', '刷新配额');
        html += profileMenuItem('quota-manual', 'edit', '手动设置配额');
      }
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
    if (act === 'quota-refresh' || act === 'quota-manual') { closeProfileMenu(); handleProfileAction(act, idx); return; }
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

  /* ---- 订阅编辑弹窗：基本信息 + 十区配置表单（同原生 ProfileEditor） ----
   * 数据走后端 structure 接口：GET 整份十区，分区草稿模式——改动只落
   * 本地草稿，顶栏「保存」才 PUT 整区提交（null 删区、renames 同步引用）；
   * 校验失败 400 errors[] 逐条展示、草稿不丢；成功 warnings 展示；
   * undo 一步撤销上一次 structure 保存。通用键值编辑器（ObjFields /
   * ValueEditor）十区共用，不每区手写。所有控件真改草稿，没有假开关。 */

  const SECTION_METAS = [
    // global 区是全部非分区顶层键，含 tun/profile/hosts 等非标量键
    { key: 'global', title: '全局', kind: 'obj', commonKeys: ['mixed-port', 'port', 'socks-port', 'redir-port', 'tproxy-port', 'allow-lan', 'bind-address', 'lan-allowed-ips', 'lan-disallowed-ips', 'authentication', 'skip-auth-prefixes', 'mode', 'log-level', 'ipv6', 'external-controller', 'external-controller-tls', 'external-controller-cors', 'secret', 'external-ui', 'external-ui-url', 'interface-name', 'routing-mark', 'global-ua', 'unified-delay', 'tcp-concurrent', 'find-process-mode', 'global-client-fingerprint', 'inbound-tfo', 'inbound-mptcp', 'keep-alive-interval', 'keep-alive-idle', 'disable-keep-alive', 'geodata-mode', 'geodata-loader', 'geo-auto-update', 'geo-update-interval', 'geox-url', 'tun', 'profile', 'ntp', 'tls', 'hosts'] },
    { key: 'dns', title: 'DNS', kind: 'obj', commonKeys: ['enable', 'listen', 'ipv6', 'enhanced-mode', 'fake-ip-range', 'use-hosts', 'use-system-hosts', 'respect-rules', 'default-nameserver', 'nameserver', 'fallback', 'proxy-server-nameserver', 'direct-nameserver', 'fake-ip-filter', 'nameserver-policy', 'fallback-filter', 'proxy-server-nameserver-policy'] },
    { key: 'sniffer', title: '域名嗅探', kind: 'obj', commonKeys: ['enable', 'force-dns-mapping', 'parse-pure-ip', 'override-destination', 'sniff', 'force-domain', 'skip-domain'] },
    { key: 'listeners', title: '入站', kind: 'list', commonKeys: ['name', 'type', 'listen', 'port', 'proxy', 'udp', 'users', 'allow-lan'] },
    { key: 'proxies', title: '出站代理', kind: 'list', commonKeys: ['name', 'type', 'server', 'port', 'uuid', 'password', 'cipher', 'username', 'alterId', 'network', 'tls', 'sni', 'servername', 'flow', 'client-fingerprint', 'public-key', 'short-id', 'reality-opts', 'ws-opts', 'grpc-opts', 'h2-opts', 'http-opts', 'plugin', 'plugin-opts', 'udp', 'skip-cert-verify', 'alpn', 'fingerprint', 'congestion-controller', 'up', 'down', 'dialer-proxy', 'interface-name', 'routing-mark', 'ip-version', 'tfo', 'mptcp'] },
    { key: 'proxy-providers', title: '代理集合', kind: 'map', commonKeys: ['type', 'url', 'path', 'interval', 'proxy', 'health-check', 'override', 'filter', 'exclude-filter', 'exclude-type', 'header', 'size-limit'] },
    { key: 'proxy-groups', title: '代理组', kind: 'list', commonKeys: ['name', 'type', 'proxies', 'use', 'url', 'interval', 'tolerance', 'lazy', 'filter', 'exclude-filter', 'exclude-type', 'icon', 'include-all', 'include-all-proxies', 'include-all-providers', 'empty-fallback', 'disable-udp', 'hidden', 'expected-status', 'max-failed-times', 'timeout'] },
    { key: 'rules', title: '路由规则', kind: 'rules', commonKeys: [] },
    { key: 'rule-providers', title: '规则集合', kind: 'map', commonKeys: ['type', 'behavior', 'format', 'url', 'path', 'interval', 'proxy', 'header', 'size-limit'] },
    { key: 'sub-rules', title: '子规则', kind: 'maprules', commonKeys: [] },
  ];

  // 嵌套对象快捷添加：按父键给常用子键（同原生）；未列出的嵌套对象
  // 仍可经 peObjFields 下方「新增字段」任意加键。header/headers 为
  // 任意键映射，只给 User-Agent 快捷项，其余键名手填。
  const PE_NESTED_COMMON_KEYS = {
    'health-check': ['enable', 'url', 'interval', 'lazy', 'expected-status'],
    'override': ['additional-prefix', 'additional-suffix', 'skip-cert-verify', 'udp', 'tfo', 'mptcp', 'interface-name', 'routing-mark', 'ip-version', 'down', 'up', 'prefer-h3', 'alpn'],
    'header': ['User-Agent'],
    'headers': ['User-Agent'],
    'ws-opts': ['path', 'headers', 'max-early-data', 'early-data-header-name'],
    'grpc-opts': ['grpc-service-name'],
    'reality-opts': ['public-key', 'short-id'],
    'plugin-opts': ['mode', 'host', 'path', 'tls', 'skip-cert-verify', 'mux'],
    'http-opts': ['method', 'path', 'headers'],
    'h2-opts': ['host', 'path'],
    'sniff': ['HTTP', 'TLS', 'QUIC'],
    'HTTP': ['ports'],
    'TLS': ['ports'],
    'QUIC': ['ports'],
    'tun': ['enable', 'device', 'stack', 'auto-route', 'auto-detect-interface', 'strict-route', 'dns-hijack', 'mtu', 'inet4-address', 'inet6-address', 'endpoint-independent-nat', 'udp-timeout', 'route-address', 'route-exclude-address'],
    'profile': ['store-selected', 'store-fake-ip'],
    'ntp': ['enable', 'server', 'port', 'interval', 'write-to-system'],
    'geox-url': ['geoip', 'geosite', 'mmdb', 'asn'],
    'external-controller-cors': ['allow-origins', 'allow-private-network'],
  };

  let profileEditor = null;

  function peMeta(key) { return SECTION_METAS.find((m) => m.key === key) || SECTION_METAS[0]; }
  function peClone(v) { return v == null ? null : JSON.parse(JSON.stringify(v)); }
  function peIsObj(v) { return !!v && typeof v === 'object' && !Array.isArray(v); }
  function pePathKey(path) { return JSON.stringify(path); }
  function peGetAt(root, path) {
    let cur = root;
    for (const k of path) { if (cur == null) return undefined; cur = cur[k]; }
    return cur;
  }
  function peSetAt(path, value) {
    const ed = profileEditor;
    if (!path.length) { ed.draft = value; return; }
    const parent = peGetAt(ed.draft, path.slice(0, -1));
    if (parent != null) parent[path[path.length - 1]] = value;
  }

  function peBasicDirty() {
    const ed = profileEditor;
    if (!ed) return false;
    const intervalRaw = ed.basic.intervalText.trim();
    const interval = intervalRaw === '' ? 0 : (parseInt(intervalRaw, 10) || -1);
    return ed.basic.name.trim() !== ed.saved.name ||
      ed.basic.url.trim() !== ed.saved.url ||
      ed.basic.ua.trim() !== ed.saved.ua ||
      interval !== ed.saved.interval;
  }
  function peSectionDirty() {
    const ed = profileEditor;
    if (!ed || ed.view === 'list' || ed.draft === undefined) return false;
    return JSON.stringify(ed.draft) !== ed.initialJson;
  }
  function profileEditorDirty() { return peBasicDirty() || peSectionDirty(); }

  function peSectionSummary(meta, value, count) {
    if (meta.kind === 'obj') {
      if (value == null) return '未配置';
      if (!peIsObj(value)) return '—';
      if (meta.key === 'global') {
        const parts = [];
        if (value.mode) parts.push('模式 ' + value.mode);
        if (value['mixed-port'] != null) parts.push('mixed-port ' + value['mixed-port']);
        return parts.length ? parts.join(' · ') : count + ' 个键';
      }
      if (meta.key === 'dns') {
        const ns = Array.isArray(value.nameserver) ? value.nameserver.length : 0;
        return (value.enable ? '已启用' : '未启用') + (ns ? ' · nameserver ' + ns + ' 个' : '');
      }
      if (meta.key === 'sniffer') return value.enable ? '已启用' : '未启用';
      return count + ' 个键';
    }
    if (meta.kind === 'list') {
      const names = (Array.isArray(value) ? value : [])
        .map((it) => peIsObj(it) ? String(it.name || '') : '').filter(Boolean);
      if (!count) return '无条目';
      return count + ' 个' + (names.length ? ' · ' + names.slice(0, 2).join('、') + (names.length > 2 ? ' 等' : '') : '');
    }
    if (meta.kind === 'map' || meta.kind === 'maprules') {
      const keys = peIsObj(value) ? Object.keys(value) : [];
      if (!count) return '无条目';
      return count + ' 个' + (keys.length ? ' · ' + keys.slice(0, 2).join('、') + (keys.length > 2 ? ' 等' : '') : '');
    }
    const first = Array.isArray(value) && value.length ? String(value[0]) : '';
    if (!count) return '无规则';
    return count + ' 条' + (first ? ' · 首条 ' + first : '');
  }

  function peEntrySummary(meta, obj) {
    if (!peIsObj(obj)) return '';
    const parts = [];
    if (obj.type) {
      parts.push(meta.key === 'proxies' && peCatalogReady()
        ? peProtocolLabel(String(obj.type)) : String(obj.type));
    }
    if (meta.key === 'proxies') {
      if (obj.server) parts.push(String(obj.server) + (obj.port != null ? ':' + obj.port : ''));
    } else if (meta.key === 'listeners') {
      const addr = [obj.listen, obj.port].filter((x) => x != null && x !== '').join(':');
      if (addr) parts.push(addr);
      if (obj.proxy) parts.push('→ ' + obj.proxy);
    } else if (meta.key === 'proxy-groups') {
      const n = Array.isArray(obj.proxies) ? obj.proxies.length : 0;
      const use = Array.isArray(obj.use) ? obj.use.length : 0;
      if (n) parts.push(n + ' 个节点');
      if (use) parts.push('use ' + use + ' 个集合');
    } else if (meta.key === 'proxy-providers' || meta.key === 'rule-providers') {
      if (obj.url) parts.push(String(obj.url));
      if (obj.behavior) parts.push(String(obj.behavior));
    }
    return parts.join(' · ');
  }

  function peNoticeHtml(lines, danger) {
    if (!lines || !lines.length) return '';
    return '<div class="pe-notice' + (danger ? ' danger' : '') + '">' +
      lines.map((l) => '<div class="pe-notice-line">' + svg('warn') + '<span>' + esc(l) + '</span></div>').join('') +
      '</div>';
  }

  /* ---- 订阅链接同步代理集合「订阅链接」前端呈现 ----
   * 后端约定：基本信息订阅链接保存后，同步 provider 以固定名
   * 「订阅链接」写进原文 proxy-providers，代理组 use 可直接选；
   * 反向在代理集合里改该条目 url 保存回写基本信息，删该条目
   * 保存清空基本信息链接。保存响应 notes 说明同步结果。
   * 条目判定：后端来源标注优先（structure GET 字段名未定，下面
   * 兼容几种 plausible 形态：synced_providers 列表/映射、
   * subscription_provider 名字、provider_sources/entry_sources
   * 等来源映射、条目自身 synced/source 类字段，顶层与 effective
   * 下都认）；无标注时兜底——条目名==「订阅链接」且已保存的
   * 基本信息 url 非空。 */
  const PE_SYNC_PROVIDER_NAME = '订阅链接';

  function peMarkValueSaysSynced(v) {
    // 来源标注值 -> true 同步条目 / false 明确不是 / null 看不懂不臆断
    if (typeof v === 'boolean') return v;
    if (typeof v === 'string') {
      const t = v.trim().toLowerCase();
      if (!t) return null;
      if (/subscription|source_url|source-url|basic|sync|订阅/.test(t)) return true;
      if (/manual|user|custom|local|手动|自建|本地/.test(t)) return false;
      return null;
    }
    if (peIsObj(v)) {
      for (const k of ['synced', 'sync', 'from_subscription', 'subscription_synced', 'is_subscription', 'from_basic']) {
        if (typeof v[k] === 'boolean') return v[k];
      }
      for (const k of ['source', 'from', 'origin', 'synced_from', 'kind', 'type']) {
        const r = peMarkValueSaysSynced(v[k]);
        if (r != null) return r;
      }
    }
    return null;
  }

  function peSyncedProviderMark(key, entryObj) {
    const ed = profileEditor;
    const data = ed && ed.structure;
    const roots = [data, data && data.effective].filter(peIsObj);
    for (const root of roots) {
      // 同步清单类：列了就是、没列就不是（后端标注优先于兜底）
      for (const ck of ['synced_providers', 'syncedProviders', 'synced_entries', 'syncedEntries']) {
        const c = root[ck];
        if (Array.isArray(c)) {
          return c.some((it) => it === key ||
            (peIsObj(it) && (it.name === key || it.key === key) && peMarkValueSaysSynced(it) !== false));
        }
        if (peIsObj(c)) {
          if (!(key in c)) return false;
          const r = peMarkValueSaysSynced(c[key]);
          return r == null ? true : r;
        }
      }
      // 单个同步条目名类
      for (const ck of ['subscription_provider', 'subscriptionProvider', 'synced_provider',
        'syncedProvider', 'subscription_synced_provider']) {
        const c = root[ck];
        if (typeof c === 'string' && c) return c === key;
        if (typeof c === 'boolean') return c && key === PE_SYNC_PROVIDER_NAME;
        if (peIsObj(c) && (c.name || c.key)) {
          if ((c.name || c.key) !== key) return false;
          const r = peMarkValueSaysSynced(c);
          return r == null ? true : r;
        }
      }
      // 来源映射类：可能只标注部分条目，缺席/看不懂不算否定，
      // 继续找其它标注，最后走兜底；明确 manual 类才否定。
      for (const ck of ['provider_sources', 'providerSources', 'entry_sources', 'entrySources',
        'provider_annotations', 'providerAnnotations', 'entry_annotations', 'entryAnnotations']) {
        let c = root[ck];
        if (!peIsObj(c)) continue;
        if (peIsObj(c['proxy-providers'])) c = c['proxy-providers'];
        if (!(key in c)) continue;
        const r = peMarkValueSaysSynced(c[key]);
        if (r != null) return r;
      }
    }
    // 条目自身字段类（后端若把标注写进条目对象）
    if (peIsObj(entryObj)) {
      for (const k of ['synced', '_synced', 'from_subscription', 'subscription_synced', '_from_subscription']) {
        if (typeof entryObj[k] === 'boolean') return entryObj[k];
      }
      for (const k of ['_source', 'synced_from', '_synced_from', 'source', 'origin', '_origin']) {
        const r = peMarkValueSaysSynced(entryObj[k]);
        if (r != null) return r;
      }
    }
    return null;
  }

  function peIsSyncedProvider(key, entryObj) {
    const mark = peSyncedProviderMark(key, entryObj);
    if (mark != null) return mark;
    const ed = profileEditor;
    return key === PE_SYNC_PROVIDER_NAME &&
      !!(ed && ed.saved && ed.saved.url && ed.saved.url.trim());
  }

  /* 保存响应 notes：形态未定，兼容字符串 / 字符串数组 /
   * {分区: 文案} 映射 / [{message|text|detail}]；与 warnings
   * 合并去重展示（后端可能把 notes 同时并进 warnings）。 */
  function peNotesLines(out) {
    if (!out || out.notes == null) return [];
    const flat = (v) => {
      if (typeof v === 'string') return v.trim() ? [v] : [];
      if (Array.isArray(v)) return v.flatMap(flat);
      if (peIsObj(v)) {
        const msg = v.message || v.text || v.detail;
        if (typeof msg === 'string') return flat(msg);
        return Object.values(v).flatMap(flat);
      }
      return [];
    };
    return flat(out.notes);
  }
  function peSaveNoticeLines(out) {
    const lines = [];
    const push = (arr) => (arr || []).forEach((l) => {
      const t = String(l == null ? '' : l).trim();
      if (t && !lines.includes(t)) lines.push(t);
    });
    push(peNotesLines(out));
    if (out && Array.isArray(out.warnings)) push(out.warnings);
    return lines;
  }

  /* 反向同步后基本信息链接已在后端变了：把已保存值对齐过来；
   * 用户正在基本信息框里另改（与旧已保存值不同）时不覆盖输入。 */
  function peApplySavedUrl(ed, url) {
    if (typeof url !== 'string') return;
    if (ed.basic.url === ed.saved.url) ed.basic.url = url;
    ed.saved.url = url;
  }
  function peSyncBasicUrlFromProfiles(ed) {
    const items = (state.profiles && state.profiles.profiles) || [];
    const found = items.find((it) => it && it.name === ed.name);
    if (found && typeof found.source_url === 'string') peApplySavedUrl(ed, found.source_url);
  }

  /* effective：覆写/resources 注入后的生效视图（后端新增字段，旧后端
   * 缺失时全默认空，界面退回原文计数）。只读展示，绝不写进草稿——
   * 用户节点由覆写注入时，原文计数为 0 也能看到生效数与注入清单。 */
  const PE_INJECTED_KEYS = ['proxies', 'proxy-providers', 'proxy-groups', 'rule-providers', 'listeners'];

  function peMemberCount(v) {
    if (typeof v === 'number') return v;
    if (Array.isArray(v)) return v.length;
    return -1;
  }
  function peInjectedItems(v) {
    return (Array.isArray(v) ? v : []).filter(peIsObj).map((o) => ({
      name: String(o.name || ''),
      type: String(o.type || ''),
      members: peMemberCount(o.members),
      includeAll: !!(o.include_all || o['include-all']),
    }));
  }
  function peEffective(data) {
    const rawRules = data && data.counts ? (data.counts.rules || 0) : 0;
    const e = data && peIsObj(data.effective) ? data.effective : null;
    if (!e) {
      return {
        counts: {}, override: { present: false, enabled: false, kind: '', name: '' },
        resourcesPresent: false, warnings: [], injected: {},
        rulesRaw: rawRules, rulesEffective: rawRules,
        runtime: { present: false, nodeCount: 0, nodes: [], groups: [] },
        dnsSource: 'config', dnsEnableForced: false, snifferSource: 'config',
      };
    }
    const counts = {};
    SECTION_METAS.forEach((m) => {
      if (e.counts && typeof e.counts[m.key] === 'number') counts[m.key] = e.counts[m.key];
    });
    const ov = peIsObj(e.override) ? e.override : {};
    const inj = peIsObj(e.injected) ? e.injected : {};
    const injected = {};
    PE_INJECTED_KEYS.forEach((k) => { injected[k] = peInjectedItems(inj[k]); });
    const injRules = peIsObj(inj.rules) ? inj.rules : {};
    const rt = peIsObj(e.runtime) ? e.runtime : {};
    const nodes = (Array.isArray(rt.nodes) ? rt.nodes : []).map(String);
    return {
      counts: counts,
      override: {
        present: !!ov.present, enabled: !!ov.enabled,
        kind: String(ov.kind || ''), name: String(ov.name || ''),
      },
      resourcesPresent: !!e.resources_present,
      warnings: (Array.isArray(e.warnings) ? e.warnings : []).map(String),
      injected: injected,
      rulesRaw: typeof injRules.raw === 'number' ? injRules.raw : rawRules,
      rulesEffective: typeof injRules.effective === 'number' ? injRules.effective
        : (counts.rules != null ? counts.rules : rawRules),
      dnsSource: (peIsObj(e.dns) && e.dns.source) || 'config',
      dnsEnableForced: !!(peIsObj(e.dns) && e.dns.enable_forced),
      snifferSource: (peIsObj(e.sniffer) && e.sniffer.source) || 'config',
      runtime: {
        present: !!rt.present,
        nodeCount: typeof rt.node_count === 'number' ? rt.node_count : nodes.length,
        nodes: nodes,
        groups: (Array.isArray(rt.groups) ? rt.groups : []).filter(peIsObj).map((o) => ({
          name: String(o.name || ''), type: String(o.type || ''),
          members: peMemberCount(o.members),
        })),
      },
    };
  }
  function peInjectedCount(eff, key) {
    return key === 'rules' ? eff.rulesEffective - eff.rulesRaw
      : (eff.injected[key] || []).length;
  }
  function peHasInjection(eff) {
    return PE_INJECTED_KEYS.some((k) => (eff.injected[k] || []).length > 0) ||
      eff.rulesEffective !== eff.rulesRaw;
  }
  function peShowOverrideNotice(eff) {
    return peHasInjection(eff) || eff.resourcesPresent ||
      (eff.override.present && eff.override.enabled) || eff.warnings.length > 0;
  }
  function peOverrideWho(eff) {
    if (eff.override.name && eff.override.kind) return eff.override.name + '·' + eff.override.kind;
    if (eff.override.name) return eff.override.name;
    if (eff.override.kind) return '覆写·' + eff.override.kind;
    if (eff.resourcesPresent && !eff.override.present) return '配置资源';
    return '覆写';
  }
  /* 表单卡顶部说明：有覆写/resources 注入换 NoticeBox + 跳转覆写按钮
   * （复用 jump-resources），无注入保持原文案。 */
  function peEffNoticeHtml(data) {
    const eff = peEffective(data);
    if (!data || !peShowOverrideNotice(eff)) {
      return '<div class="pe-hint">按区可视化编辑订阅原文，改动先落草稿，进分区页点保存才写回；本地改动会在更新订阅后自动重放。</div>';
    }
    return peNoticeHtml(
      ['当前生效配置含覆写注入（' + peOverrideWho(eff) + '）：表单编辑的是订阅原文，注入的节点/集合/组只读显示，去覆写里改']
        .concat(eff.warnings), false) +
      '<button type="button" class="pe-undo-btn pe-eff-jump" data-pe-act="jump-resources">' +
      svg('resource') + '去覆写与扩展</button>';
  }
  /* 分区页列表下方的只读区：覆写注入条目 + proxies 运行时节点
   * （proxy-groups 运行时组）。只展示、不进草稿；搜索框跟着过滤。 */
  function peReadOnlyHtml(meta) {
    const ed = profileEditor;
    const eff = peEffective(ed.structure);
    const q = ed.query.trim().toLowerCase();
    const roRow = (name, sub) =>
      '<div class="pe-ro-row"><span class="pe-entry-name">' + esc(name || '（无名称）') + '</span>' +
      (sub ? '<span class="pe-entry-sub">' + esc(sub) + '</span>' : '') + '</div>';
    let html = '';
    if (meta.key === 'dns' || meta.key === 'sniffer') {
      const src = meta.key === 'dns' ? eff.dnsSource : eff.snifferSource;
      const label = meta.key === 'dns' ? 'DNS' : '嗅探';
      html += peNoticeHtml([
        src === 'app' ? '当前生效：App ' + label + '设置（盖住订阅配置）。在此保存将自动切回跟随配置。'
        : src === 'override' ? '当前生效：覆写' + label + '（盖住订阅配置）。在此保存不会生效，去覆写里改。'
        : '当前生效：跟随配置，保存后重启内核生效。' +
          (meta.key === 'dns' && eff.dnsEnableForced ? '配置 enable:false 已被 TUN 强制开启。' : ''),
      ], false);
    }
    const injected = eff.injected[meta.key] || [];
    if (injected.length) {
      const shown = q ? injected.filter((it) =>
        it.name.toLowerCase().includes(q) || it.type.toLowerCase().includes(q)) : injected;
      html += '<section class="pe-card pe-readonly"><div class="pe-card-title">覆写注入（只读）</div>' +
        '<div class="pe-hint">共 ' + injected.length + ' 个，由覆写注入、表单里改不了，去「覆写与扩展」里修改。</div>' +
        (shown.length
          ? '<div class="pe-ro-list">' + shown.map((it) => roRow(it.name,
            [it.type, it.members >= 0 ? '成员 ' + it.members + ' 个' : '',
              it.includeAll ? 'include-all 展开' : ''].filter(Boolean).join(' · '))).join('') + '</div>'
          : '<div class="pe-hint">没有匹配「' + esc(ed.query.trim()) + '」的注入条目。</div>') +
        '</section>';
    }
    if (meta.key === 'proxies') {
      const rt = eff.runtime;
      if (!rt.present) {
        html += '<section class="pe-card pe-readonly"><div class="pe-card-title">运行时节点（只读）</div>' +
          '<div class="pe-hint">内核未运行/暂无运行时数据，启动后显示实际节点。</div></section>';
      } else {
        const shown = q ? rt.nodes.filter((n) => n.toLowerCase().includes(q)) : rt.nodes;
        let hint = '内核当前实际节点（含覆写注入与集合展开），只读。';
        if (q) hint += '搜索匹配 ' + shown.length + ' 个。';
        if (rt.nodeCount > rt.nodes.length) hint += '仅显示前 ' + rt.nodes.length + ' 个。';
        html += '<section class="pe-card pe-readonly"><div class="pe-card-title">运行时节点（只读，共 ' +
          rt.nodeCount + '）</div><div class="pe-hint">' + esc(hint) + '</div>' +
          (shown.length
            ? '<div class="pe-ro-list">' + shown.map((n) => roRow(n, '')).join('') + '</div>'
            : '<div class="pe-hint">' + (rt.nodes.length
              ? '没有匹配「' + esc(ed.query.trim()) + '」的运行时节点。'
              : '运行时暂无节点。') + '</div>') +
          '</section>';
      }
    }
    if (meta.key === 'proxy-groups' && eff.runtime.present && eff.runtime.groups.length) {
      const groups = eff.runtime.groups;
      const shown = q ? groups.filter((g) =>
        g.name.toLowerCase().includes(q) || g.type.toLowerCase().includes(q)) : groups;
      html += '<section class="pe-card pe-readonly"><div class="pe-card-title">运行时组（只读，共 ' +
        groups.length + '）</div>' +
        '<div class="pe-hint">内核当前实际代理组（含覆写注入），只读。</div>' +
        (shown.length
          ? '<div class="pe-ro-list">' + shown.map((g) => roRow(g.name,
            [g.type, g.members >= 0 ? '成员 ' + g.members + ' 个' : '']
              .filter(Boolean).join(' · '))).join('') + '</div>'
          : '<div class="pe-hint">没有匹配「' + esc(ed.query.trim()) + '」的运行时组。</div>') +
        '</section>';
    }
    return html;
  }

  function peTopBar(title, subtitle, opts) {
    const o = opts || {};
    const ed = profileEditor;
    let trailing = '';
    if (o.undo) {
      trailing += '<button type="button" class="pe-round" data-pe-act="undo" title="撤销上次保存"' +
        (ed.undoBusy ? ' disabled' : '') + '>' + svg('undo') + '</button>';
    }
    if (o.refresh) {
      trailing += '<button type="button" class="pe-round' + (ed.structureBusy ? ' spin' : '') +
        '" data-pe-act="reload" title="重新读取配置"' + (ed.structureBusy ? ' disabled' : '') + '>' +
        svg('refresh') + '</button>';
    }
    if (o.save) {
      const dirty = peSectionDirty();
      trailing += '<button type="button" class="pe-save" data-pe-act="save-section" data-pe-save' +
        (dirty && !ed.saveBusy ? '' : ' disabled') + '>' + (ed.saveBusy ? '保存中…' : '保存') + '</button>';
    }
    return '<div class="pe-topbar">' +
      (o.back ? '<button type="button" class="pe-round" data-pe-act="' + o.back + '" title="返回">' + svg('back') + '</button>' : '') +
      '<span class="pe-top-main"><span class="pe-top-title" data-pe-title>' + esc(title) + '</span>' +
      (subtitle ? '<span class="pe-top-sub" data-pe-subtitle>' + esc(subtitle) + '</span>' : '') + '</span>' +
      trailing + '</div>';
  }

  function peUpdateDirtyUi() {
    const ed = profileEditor;
    if (!ed) return;
    const dirty = peSectionDirty();
    $$('[data-pe-save]').forEach((b) => { b.disabled = !dirty || ed.saveBusy; });
    const basicBtn = el('peBasicSave');
    if (basicBtn) basicBtn.disabled = !peBasicDirty() || ed.basicBusy;
    // 顶栏副标题/条目标题随草稿实时更新（同原生重组），不整页重渲染丢焦点
    const sub = document.querySelector('[data-pe-subtitle]');
    const meta = peMeta(ed.sectionKey);
    if (sub && ed.view === 'section') {
      sub.textContent = ed.name + ' · ' + meta.key + (dirty ? ' · 草稿未保存' : '');
    } else if (sub && (ed.view === 'entry' || ed.view === 'subrules')) {
      sub.textContent = meta.title + ' · 草稿' + (dirty ? '（未保存）' : '');
    }
    const titleEl = document.querySelector('[data-pe-title]');
    if (titleEl && ed.view === 'entry' && ed.entryKey == null && Array.isArray(ed.draft)) {
      const obj = ed.draft[ed.entryIndex];
      if (peIsObj(obj)) titleEl.textContent = String(obj.name || '') || '条目 ' + (ed.entryIndex + 1);
    }
  }

  /* ---- 通用键值编辑器 ---- */

  // path 是当前对象在草稿里的路径（add-common 传）：global 根的 tls
  // 是证书对象、节点里的 tls 是布尔；geox-url 的 geoip 是地址文本、
  // fallback-filter 的 geoip 是布尔，靠 path 区分。
  function peDefaultValueForKey(key, path) {
    const parent = path && path.length ? path[path.length - 1] : '';
    if (key === 'tls' && path && path.length === 0 &&
      profileEditor && profileEditor.sectionKey === 'global') return {};
    if (parent === 'geox-url') return '';
    if (['enable', 'lazy', 'udp', 'tls', 'ipv6', 'allow-lan', 'unified-delay', 'tcp-concurrent',
      'use-hosts', 'use-system-hosts', 'respect-rules', 'force-dns-mapping', 'parse-pure-ip',
      'override-destination', 'skip-cert-verify', 'disable-keep-alive',
      'include-all', 'include-all-proxies', 'include-all-providers', 'disable-udp',
      'hidden', 'tfo', 'mptcp', 'prefer-h3', 'mux', 'inbound-tfo',
      'inbound-mptcp', 'geodata-mode', 'geo-auto-update', 'auto-route',
      'auto-detect-interface', 'strict-route', 'endpoint-independent-nat',
      'store-selected', 'store-fake-ip', 'write-to-system',
      'allow-private-network'].includes(key)) return key === 'enable';
    if (['mixed-port', 'port', 'socks-port', 'redir-port', 'tproxy-port', 'interval',
      'tolerance', 'keep-alive-interval', 'keep-alive-idle',
      'size-limit', 'timeout', 'max-failed-times', 'alterId', 'routing-mark',
      'max-early-data', 'geo-update-interval', 'mtu', 'udp-timeout'].includes(key)) return 0;
    if (['proxies', 'use', 'nameserver', 'fallback', 'default-nameserver',
      'proxy-server-nameserver', 'direct-nameserver', 'fake-ip-filter',
      'force-domain', 'skip-domain',
      'alpn', 'users', 'ports', 'host', 'lan-allowed-ips',
      'lan-disallowed-ips', 'authentication', 'skip-auth-prefixes',
      'dns-hijack', 'inet4-address', 'inet6-address', 'route-address',
      'route-exclude-address', 'allow-origins'].includes(key)) return [];
    if (['health-check', 'override', 'header', 'headers', 'sniff',
      'HTTP', 'TLS', 'QUIC', 'nameserver-policy', 'fallback-filter',
      'proxy-server-nameserver-policy', 'tun', 'profile', 'ntp', 'hosts',
      'geox-url', 'external-controller-cors'].includes(key) || key.endsWith('-opts')) return {};
    // expected-status / down / up 等其余键用文本（可填 "200"、"100 Mbps" 等）
    return '';
  }

  function peNestedCommonKeys(path) {
    const parent = path.length ? path[path.length - 1] : '';
    // global 的 tls 是证书对象；sniffer 的 tls 是嗅探子对象（ports）
    if (parent === 'tls' && path.length === 1 &&
      profileEditor && profileEditor.sectionKey === 'global') {
      return ['certificate', 'private-key', 'ech-key'];
    }
    return PE_NESTED_COMMON_KEYS[parent] || [];
  }

  function peStrListResults(arr, path) {
    const ed = profileEditor;
    const q = (ed.listQuery[pePathKey(path)] || '').trim().toLowerCase();
    const indexed = arr.map((v, i) => [i, String(v == null ? '' : v)]);
    const filtered = q ? indexed.filter((x) => x[1].toLowerCase().includes(q)) : indexed;
    const shown = filtered.slice(0, 100);
    let html = shown.map((x) =>
      '<div class="pe-str-row"><input class="input pe-input" data-pe-input="string" data-pe-path="' +
      esc(pePathKey(path.concat(x[0]))) + '" spellcheck="false" value="' + esc(x[1]) + '">' +
      '<button type="button" class="pe-mini" data-pe-act="del-str" data-pe-path="' +
      esc(pePathKey(path)) + '" data-index="' + x[0] + '" title="删除">' + svg('x') + '</button></div>'
    ).join('');
    if (filtered.length > shown.length) {
      html += '<div class="pe-hint">还有 ' + (filtered.length - shown.length) + ' 条未显示，搜索可定位编辑</div>';
    }
    if (!arr.length) html += '<div class="pe-hint">空列表</div>';
    else if (!filtered.length) html += '<div class="pe-hint">没有匹配的条目</div>';
    return html;
  }

  function peValueEditor(value, path, depth) {
    const pk = esc(pePathKey(path));
    if (typeof value === 'boolean') {
      return '<button type="button" class="switch' + (value ? ' on' : '') + '" data-pe-act="toggle" data-pe-path="' +
        pk + '" role="switch" aria-checked="' + value + '"><i></i></button>';
    }
    if (typeof value === 'number') {
      return '<input class="input pe-input" data-pe-input="number" data-pe-path="' + pk +
        '" inputmode="decimal" spellcheck="false" value="' + esc(value) + '">' +
        '<div class="pe-num-err" data-pe-numerr="' + pk + '" hidden></div>';
    }
    if (typeof value === 'string') {
      if (value.includes('\n')) {
        const rows = Math.min(6, value.split('\n').length + 1);
        return '<textarea class="textarea pe-input" rows="' + rows + '" data-pe-input="string" data-pe-path="' +
          pk + '" spellcheck="false">' + esc(value) + '</textarea>';
      }
      return '<input class="input pe-input" data-pe-input="string" data-pe-path="' + pk +
        '" spellcheck="false" value="' + esc(value) + '">';
    }
    if (value == null) {
      return '<div class="pe-null"><span>null</span>' +
        '<button type="button" class="bb-text-btn" data-pe-act="null-text" data-pe-path="' + pk + '">改为文本</button>' +
        '<button type="button" class="bb-text-btn" data-pe-act="null-obj" data-pe-path="' + pk + '">改为对象</button></div>';
    }
    if (Array.isArray(value)) {
      const allStrings = value.every((it) => typeof it === 'string');
      if (allStrings) {
        const ed = profileEditor;
        const q = ed.listQuery[pePathKey(path)] || '';
        return '<div class="pe-strlist" data-pe-strlist="' + pk + '">' +
          (value.length > 12
            ? '<input class="input pe-input pe-search" data-pe-search="' + pk + '" placeholder="搜索 ' +
              value.length + ' 条…" value="' + esc(q) + '">'
            : '') +
          '<div data-pe-strlist-results>' + peStrListResults(value, path) + '</div>' +
          '<div class="pe-str-row"><input class="input pe-input" data-pe-additem="' + pk +
          '" placeholder="新增一条" spellcheck="false" value="' + esc(ed.addItem[pePathKey(path)] || '') + '">' +
          '<button type="button" class="bb-text-btn" data-pe-act="add-str" data-pe-path="' + pk + '">添加</button></div></div>';
      }
      if (depth > 8) return '<pre class="diag-pre">' + esc(JSON.stringify(value, null, 2)) + '</pre>';
      let html = '<div class="pe-genlist">';
      if (!value.length) html += '<div class="pe-hint">空列表</div>';
      value.forEach((item, i) => {
        html += '<div class="pe-gen-row"><span class="pe-gen-main">' +
          peValueEditor(item, path.concat(i), depth + 1) + '</span>' +
          '<button type="button" class="pe-mini" data-pe-act="del-item" data-pe-path="' + pk +
          '" data-index="' + i + '" title="删除">' + svg('x') + '</button></div>';
      });
      html += '<div class="pe-gen-add">' +
        '<button type="button" class="bb-text-btn" data-pe-act="add-item-obj" data-pe-path="' + pk + '">+ 对象</button>' +
        '<button type="button" class="bb-text-btn" data-pe-act="add-item-text" data-pe-path="' + pk + '">+ 文本</button></div></div>';
      return html;
    }
    if (peIsObj(value)) {
      if (depth > 8) return '<pre class="diag-pre">' + esc(JSON.stringify(value, null, 2)) + '</pre>';
      return '<div class="pe-nested">' + peObjFields(value, path, peNestedCommonKeys(path), depth + 1) + '</div>';
    }
    return '<div class="pe-hint">' + esc(String(value)) + '</div>';
  }

  function peObjFields(obj, path, commonKeys, depth) {
    const ed = profileEditor;
    const present = Object.keys(obj);
    const ordered = commonKeys.filter((k) => present.includes(k))
      .concat(present.filter((k) => !commonKeys.includes(k)));
    let html = '<div class="pe-fields">';
    if (!ordered.length) html += '<div class="pe-hint">暂无字段，用下方添加。</div>';
    ordered.forEach((key) => {
      const value = obj[key];
      const fieldPath = path.concat(key);
      const isBool = typeof value === 'boolean';
      html += '<div class="pe-field"><div class="pe-field-head">' +
        '<span class="pe-field-key' + (commonKeys.includes(key) ? ' common' : '') + '">' + esc(key) + '</span>' +
        (isBool ? peValueEditor(value, fieldPath, depth) : '') +
        '<button type="button" class="pe-mini" data-pe-act="del-key" data-pe-path="' +
        esc(pePathKey(fieldPath)) + '" title="删除字段">' + svg('x') + '</button></div>' +
        (isBool ? '' : '<div class="pe-field-body">' + peValueEditor(value, fieldPath, depth) + '</div>') +
        '</div>';
    });
    // 顶层（depth 0）用分区 commonKeys，嵌套（depth>0）用父键映射的
    // PE_NESTED_COMMON_KEYS；无映射时 commonKeys 为空、不出快捷项。
    const missing = commonKeys.filter((k) => !(k in obj));
    if (missing.length) {
      html += '<div class="pe-add-common"><div class="pe-hint">添加常用字段</div><div class="pe-chips">' +
        missing.map((k) => '<button type="button" class="pe-chip" data-pe-act="add-common" data-pe-path="' +
          esc(pePathKey(path)) + '" data-key="' + esc(k) + '">+ ' + esc(k) + '</button>').join('') +
        '</div></div>';
    }
    const nk = ed.newKey[pePathKey(path)] || { text: '', type: '文本' };
    html += '<div class="pe-newkey"><div class="pe-hint">新增字段</div>' +
      '<div class="pe-str-row"><input class="input pe-input" data-pe-newkey="' + esc(pePathKey(path)) +
      '" placeholder="键名" spellcheck="false" value="' + esc(nk.text) + '">' +
      '<button type="button" class="bb-text-btn" data-pe-act="add-key" data-pe-path="' +
      esc(pePathKey(path)) + '">添加</button></div><div class="pe-chips">' +
      ['文本', '数字', '开关', '字符串列表', '对象'].map((t) =>
        '<button type="button" class="pe-chip' + (nk.type === t ? ' on' : '') +
        '" data-pe-act="newkey-type" data-pe-path="' + esc(pePathKey(path)) + '" data-type="' + t + '">' + t + '</button>'
      ).join('') + '</div></div></div>';
    return html;
  }

  /* ---- 字段目录（GET /api/field-catalog，同原生目录化编辑） ----
   * 目录全应用只缓存一份（peCatalog），打开编辑弹窗时拉取；拉取
   * 失败/目录缺区时明示并回退通用键值表单（peObjFields），草稿/
   * 保存/校验/undo/改名同步/注入只读/同步徽标/DNS 来源/搜索
   * 全部沿用原逻辑，目录只决定字段怎么渲染。
   * Schema：{version, sections:{global:{groups:[{title,fields:
   * [{key,label,desc,type,options:[{value,label}]}]}]}, dns/sniffer/
   * listeners/proxy-providers/proxy-groups/rule-providers 同 global，
   * proxies:{common:{groups},protocols:{ss:{label,groups}}},
   * rules:{types:[{value,label,desc,needsValue}],options:[..]},
   * sub-rules:{ref:'rules'}}}
   * 字段 type：bool3/bool/text/number/select/list/object(带 groups)/
   * map/payload。未设置显示「未设置/默认（不覆写）」点选写入，
   * 已设置可清除回默认（删键）；目录外键进「其他字段」原样保留
   * 可编辑，任意新增键也保留。 */

  let peCatalog = null;
  let peCatalogState = 'idle'; // idle | loading | ready | failed
  let peCatalogError = '';
  let peCatalogPromise = null;

  function peCatalogSections() {
    return peCatalog && peIsObj(peCatalog.sections) ? peCatalog.sections : null;
  }
  function peCatalogReady() { return peCatalogState === 'ready' && !!peCatalogSections(); }

  async function loadFieldCatalog(force) {
    if (peCatalogPromise) return peCatalogPromise;
    if (peCatalogReady() && !force) return peCatalog;
    if (!peCatalogReady()) peCatalogState = 'loading';
    peCatalogPromise = (async () => {
      try {
        const data = await api('/api/field-catalog', { timeoutMs: 15000 });
        const cat = data && peIsObj(data.sections) ? data
          : (data && peIsObj(data.catalog) && peIsObj(data.catalog.sections) ? data.catalog : null);
        if (!cat) throw new Error('字段目录格式异常');
        peCatalog = cat;
        peCatalogState = 'ready';
        peCatalogError = '';
      } catch (e) {
        if (peCatalogReady()) {
          // 已有缓存目录时刷新失败不降级，只提示
          peCatalogState = 'ready';
          toast('字段目录刷新失败，继续用已缓存目录：' + (e.message || ''));
        } else {
          peCatalogState = 'failed';
          peCatalogError = e.message || '加载失败';
        }
      } finally {
        peCatalogPromise = null;
        if (profileEditor) renderProfileEditor();
      }
    })();
    return peCatalogPromise;
  }

  function peCatSection(key) {
    const sections = peCatalogSections();
    return sections && peIsObj(sections[key]) ? sections[key] : null;
  }

  // 目录节点 -> 分组数组：容忍 {groups} / {fields} / 直接数组三种写法
  function peCatGroupsOf(node) {
    if (Array.isArray(node)) return node.filter(peIsObj);
    if (!peIsObj(node)) return [];
    if (Array.isArray(node.groups)) return node.groups.filter(peIsObj);
    if (Array.isArray(node.fields)) return [{ title: '', fields: node.fields }];
    return [];
  }
  function peCatFieldsOf(group) {
    return (Array.isArray(group.fields) ? group.fields : [])
      .filter((f) => peIsObj(f) && f.key);
  }
  function peCatKnownKeys(groups) {
    const known = {};
    (groups || []).forEach((g) => peCatFieldsOf(g).forEach((f) => { known[f.key] = true; }));
    return known;
  }
  // 普通分区的目录分组；proxies 走协议表单、rules 走类型目录，不走这里
  function peCatSectionGroups(key) {
    if (!peCatalogReady() || key === 'proxies' || key === 'rules' || key === 'sub-rules') return null;
    const groups = peCatGroupsOf(peCatSection(key));
    return groups.length ? groups : null;
  }

  function peCatOptions(field) {
    return (Array.isArray(field.options) ? field.options : []).map((o) =>
      peIsObj(o)
        ? { value: o.value, label: String(o.label != null ? o.label : o.value), desc: o.desc || '' }
        : { value: o, label: String(o), desc: '' });
  }

  function peCatDefault(field) {
    if (field && 'default' in field && field.default !== undefined) return peClone(field.default);
    const type = field ? field.type : '';
    if (type === 'bool' || type === 'bool3') {
      const d = peDefaultValueForKey(field.key || '');
      return typeof d === 'boolean' ? d : false;
    }
    if (type === 'number') return 0;
    if (type === 'select') {
      const opts = peCatOptions(field);
      return opts.length ? opts[0].value : '';
    }
    if (type === 'list' || type === 'payload') return [];
    if (type === 'object' || type === 'map') return {};
    return '';
  }

  /* 目录状态横幅：失败/缺区明示回退通用表单；就绪不占地方。 */
  function peCatBannerHtml(sectionKey) {
    if (peCatalogState === 'loading') {
      return '<div class="pe-cat-banner">正在加载字段目录，暂时按通用表单显示…</div>';
    }
    if (peCatalogState === 'failed') {
      return '<div class="pe-cat-banner danger"><span>字段目录加载失败（' +
        esc(peCatalogError) + '），已回退通用表单编辑，改动照常进草稿。</span>' +
        '<button type="button" class="bb-text-btn" data-pe-act="cat-retry">重试目录</button></div>';
    }
    if (peCatalogReady() && sectionKey) {
      const missing = sectionKey === 'proxies'
        ? !peCatSection('proxies')
        : (sectionKey === 'rules' || sectionKey === 'sub-rules')
          ? !peRuleTypes().length
          : !peCatSectionGroups(sectionKey);
      if (missing) {
        return '<div class="pe-cat-banner">字段目录里没有这一区的字段定义，已回退通用表单编辑。</div>';
      }
    }
    return '';
  }

  function peCatFieldQuery() {
    const ed = profileEditor;
    return ed && ed.fieldQuery ? ed.fieldQuery.trim().toLowerCase() : '';
  }
  function peCatFieldMatch(field, q) {
    if (!q) return true;
    return [field.label, field.key, field.desc].some((v) =>
      String(v || '').toLowerCase().includes(q));
  }

  /* 字段卡：中文名 + key + desc + 控件；未设置点选写入、已设置
   * 可清除回默认。opts: {depth, filter, readonlyType, noClearKeys} */
  function peCatFieldCard(field, obj, path, opts) {
    const o = opts || {};
    const depth = o.depth || 0;
    const key = field.key;
    const label = field.label || key;
    const isSet = peIsObj(obj) && key in obj;
    const value = isSet ? obj[key] : undefined;
    const fieldPath = path.concat(key);
    const pk = esc(pePathKey(fieldPath));
    const noClear = field.required || (o.noClearKeys || []).includes(key) ||
      (o.readonlyType && key === 'type');
    let html = '<div class="pe-fcard' + (isSet ? ' set' : ' unset') + '" data-pe-fcard="' + esc(key) + '">' +
      '<div class="pe-fcard-head"><span class="pe-fcard-label">' + esc(label) + '</span>' +
      '<span class="pe-fcard-key">' + esc(key) + '</span>' +
      '<span class="pe-fcard-badge' + (isSet ? ' on' : '') + '">' + (isSet ? '已设置' : '未设置') + '</span>' +
      (isSet && !noClear
        ? '<button type="button" class="pe-fcard-clear" data-pe-act="cat-clear" data-pe-path="' + pk +
          '" title="清除回默认（不覆写）">清除</button>'
        : '') +
      '</div>' +
      (field.desc ? '<div class="pe-fcard-desc">' + esc(field.desc) + '</div>' : '') +
      '<div class="pe-fcard-body">';
    if (o.readonlyType && key === 'type') {
      const protoLabel = peProtocolLabel(String(value == null ? '' : value));
      html += '<div class="pe-fcard-readonly">' + esc(protoLabel) +
        (protoLabel !== String(value) ? '（' + esc(value) + '）' : '') +
        '<span class="pe-hint">协议类型选定后不可改，换协议请删掉重建</span></div>';
    } else if (field.type === 'bool3') {
      // 三态：未设置（不覆写）/ 开启 / 关闭，点选即写草稿
      const seg = (v, text) => '<button type="button" class="pe-seg-btn' +
        ((v === 'unset' ? !isSet : isSet && value === (v === 'true')) ? ' on' : '') +
        '" data-pe-act="cat-bool3" data-pe-path="' + pk + '" data-value="' + v + '">' + text + '</button>';
      html += '<div class="pe-seg">' + seg('unset', '未设置') + seg('true', '开启') + seg('false', '关闭') + '</div>' +
        (!isSet || typeof value === 'boolean' ? ''
          : '<div class="pe-hint">当前值不是布尔，按原值保留；点三态将改写为布尔</div>');
    } else if (!isSet && field.type === 'select') {
      html += peCatSelectHtml(field, undefined, fieldPath, false);
    } else if (!isSet) {
      html += '<button type="button" class="pe-fcard-unset" data-pe-act="cat-set" data-pe-path="' + pk +
        '" data-pe-default="' + esc(JSON.stringify(peCatDefault(field))) +
        '">未设置/默认（不覆写）· 点选写入</button>';
    } else {
      html += peCatControlHtml(field, value, fieldPath, depth);
    }
    html += '</div></div>';
    return html;
  }

  function peCatSelectHtml(field, value, fieldPath, isSet) {
    const opts = peCatOptions(field);
    let html = '<select class="input pe-input pe-select" data-pe-catselect data-pe-path="' +
      esc(pePathKey(fieldPath)) + '">';
    if (!isSet) html += '<option value="__pe_unset__" selected>未设置/默认（不覆写）</option>';
    let matched = false;
    opts.forEach((opt) => {
      const sel = isSet && JSON.stringify(opt.value) === JSON.stringify(value);
      if (sel) matched = true;
      html += '<option value="' + esc(JSON.stringify(opt.value)) + '"' + (sel ? ' selected' : '') + '>' +
        esc(opt.label) + (opt.label !== String(opt.value) ? '（' + esc(opt.value) + '）' : '') + '</option>';
    });
    if (isSet && !matched) {
      html += '<option value="' + esc(JSON.stringify(value)) + '" selected>目录外当前值：' +
        esc(value) + '</option>';
    }
    html += '</select>';
    const cur = opts.find((opt) => JSON.stringify(opt.value) === JSON.stringify(value));
    if (isSet && cur && cur.desc) html += '<div class="pe-hint">' + esc(cur.desc) + '</div>';
    return html;
  }

  // 已设置字段的控件；值形态与目录 type 不符时按原值通用编辑、绝不丢
  function peCatControlHtml(field, value, fieldPath, depth) {
    const pk = esc(pePathKey(fieldPath));
    const mismatch = () => '<div class="pe-hint">当前值形态与目录不一致，按原值编辑保留。</div>' +
      peValueEditor(value, fieldPath, depth);
    switch (field.type) {
      case 'bool':
        return typeof value === 'boolean'
          ? '<button type="button" class="switch' + (value ? ' on' : '') +
            '" data-pe-act="toggle" data-pe-path="' + pk + '" role="switch" aria-checked="' +
            value + '"><i></i></button>'
          : mismatch();
      case 'number':
        return typeof value === 'number'
          ? '<input class="input pe-input" data-pe-input="number" data-pe-path="' + pk +
            '" inputmode="decimal" spellcheck="false" value="' + esc(value) + '">' +
            '<div class="pe-num-err" data-pe-numerr="' + pk + '" hidden></div>'
          : mismatch();
      case 'text':
        if (typeof value !== 'string') return mismatch();
        if (field.multiline || value.includes('\n')) {
          const rows = Math.min(6, value.split('\n').length + 1);
          return '<textarea class="textarea pe-input" rows="' + rows +
            '" data-pe-input="string" data-pe-path="' + pk + '" spellcheck="false"' +
            (field.placeholder ? ' placeholder="' + esc(field.placeholder) + '"' : '') + '>' +
            esc(value) + '</textarea>';
        }
        return '<input class="input pe-input" data-pe-input="string" data-pe-path="' + pk +
          '" spellcheck="false" value="' + esc(value) + '"' +
          (field.placeholder ? ' placeholder="' + esc(field.placeholder) + '"' : '') + '>';
      case 'select':
        return peCatSelectHtml(field, value, fieldPath, true);
      case 'list':
        return Array.isArray(value) ? peCatListHtml(field, value, fieldPath, depth) : mismatch();
      case 'map':
        return peIsObj(value) ? peCatMapHtml(field, value, fieldPath, depth) : mismatch();
      case 'object': {
        if (!peIsObj(value)) return mismatch();
        const groups = peCatGroupsOf(field);
        return groups.length
          ? '<div class="pe-nested">' + peCatGroupsHtml(groups, value, fieldPath, { depth: depth + 1 }) +
            peCatOtherFieldsHtml(value, fieldPath, peCatKnownKeys(groups), depth + 1, {}) + '</div>'
          : peValueEditor(value, fieldPath, depth);
      }
      case 'payload':
        return (Array.isArray(value) || peIsObj(value))
          ? peCatPayloadHtml(field, value, fieldPath, depth) : mismatch();
      default:
        return peValueEditor(value, fieldPath, depth);
    }
  }

  // list 条目/ map 值 / object 子字段共用的嵌套分组（field.groups）
  function peCatNestedGroups(field) {
    const own = peCatGroupsOf(field);
    if (own.length) return own;
    if (peIsObj(field.item)) return peCatGroupsOf(field.item);
    if (peIsObj(field.items)) return peCatGroupsOf(field.items);
    if (peIsObj(field.value)) return peCatGroupsOf(field.value);
    return [];
  }

  function peCatListHtml(field, value, fieldPath, depth) {
    const itemGroups = peCatNestedGroups(field);
    const pk = esc(pePathKey(fieldPath));
    if (itemGroups.length) {
      let html = '<div class="pe-genlist">';
      if (!value.length) html += '<div class="pe-hint">空列表</div>';
      value.forEach((item, i) => {
        html += '<div class="pe-gen-row"><span class="pe-gen-main">';
        if (peIsObj(item)) {
          html += '<div class="pe-nested"><div class="pe-fgroup-title">条目 ' + (i + 1) +
            (item.name ? ' · ' + esc(item.name) : '') + '</div>' +
            peCatGroupsHtml(itemGroups, item, fieldPath.concat(i), { depth: depth + 1 }) +
            peCatOtherFieldsHtml(item, fieldPath.concat(i), peCatKnownKeys(itemGroups), depth + 1, {}) +
            '</div>';
        } else {
          html += peValueEditor(item, fieldPath.concat(i), depth + 1);
        }
        html += '</span><button type="button" class="pe-mini" data-pe-act="del-item" data-pe-path="' + pk +
          '" data-index="' + i + '" title="删除条目">' + svg('x') + '</button></div>';
      });
      html += '<div class="pe-gen-add"><button type="button" class="bb-text-btn" data-pe-act="add-item-obj" ' +
        'data-pe-path="' + pk + '">+ 新增条目</button></div></div>';
      return html;
    }
    if (field.itemType === 'number' || (value.length && value.every((v) => typeof v === 'number'))) {
      let html = '<div class="pe-strlist">';
      if (!value.length) html += '<div class="pe-hint">空列表</div>';
      value.forEach((item, i) => {
        const ipk = esc(pePathKey(fieldPath.concat(i)));
        html += '<div class="pe-str-row"><input class="input pe-input" data-pe-input="number" data-pe-path="' +
          ipk + '" inputmode="decimal" spellcheck="false" value="' + esc(item) + '">' +
          '<button type="button" class="pe-mini" data-pe-act="del-item" data-pe-path="' + pk +
          '" data-index="' + i + '" title="删除">' + svg('x') + '</button></div>' +
          '<div class="pe-num-err" data-pe-numerr="' + ipk + '" hidden></div>';
      });
      html += '<div class="pe-gen-add"><button type="button" class="bb-text-btn" data-pe-act="cat-list-add" ' +
        'data-pe-path="' + pk + '" data-kind="number">+ 新增数字</button></div></div>';
      return html;
    }
    // 字符串列表/混合列表沿用通用编辑器（带搜索、增删、防重复）
    return peValueEditor(value, fieldPath, depth);
  }

  function peCatMapHtml(field, value, fieldPath, depth) {
    const ed = profileEditor;
    const valueGroups = peCatNestedGroups(field);
    const pk = pePathKey(fieldPath);
    const keys = Object.keys(value);
    let html = '<div class="pe-maplist">';
    if (!keys.length) html += '<div class="pe-hint">空映射</div>';
    keys.forEach((k) => {
      const entryPath = fieldPath.concat(k);
      html += '<div class="pe-map-entry"><div class="pe-str-row">' +
        '<input class="input pe-input pe-map-key" data-pe-maprename spellcheck="false" value="' + esc(k) + '">' +
        '<button type="button" class="bb-text-btn" data-pe-act="cat-map-rename" data-pe-path="' +
        esc(pk) + '" data-key="' + esc(k) + '">改名</button>' +
        '<button type="button" class="pe-mini" data-pe-act="del-key" data-pe-path="' +
        esc(pePathKey(entryPath)) + '" title="删除">' + svg('x') + '</button></div>' +
        '<div class="pe-map-value">' +
        (valueGroups.length && peIsObj(value[k])
          ? '<div class="pe-nested">' +
            peCatGroupsHtml(valueGroups, value[k], entryPath, { depth: depth + 1 }) +
            peCatOtherFieldsHtml(value[k], entryPath, peCatKnownKeys(valueGroups), depth + 1, {}) + '</div>'
          : peValueEditor(value[k], entryPath, depth + 1)) +
        '</div></div>';
    });
    const newKey = (ed.mapNewKey && ed.mapNewKey[pk]) || '';
    const valueDefault = valueGroups.length ? {}
      : peCatDefault({ key: '', type: field.valueType || 'text' });
    html += '<div class="pe-str-row"><input class="input pe-input" data-pe-mapnewkey="' + esc(pk) +
      '" placeholder="新增键名" spellcheck="false" value="' + esc(newKey) + '">' +
      '<button type="button" class="bb-text-btn" data-pe-act="cat-map-add" data-pe-path="' + esc(pk) +
      '" data-pe-default="' + esc(JSON.stringify(valueDefault)) + '">添加</button></div></div>';
    return html;
  }

  /* payload：节点条目列表（或单个节点），每条进协议表单编辑。 */
  function peCatPayloadHtml(field, value, fieldPath, depth) {
    const ed = profileEditor;
    const pk = pePathKey(fieldPath);
    if (peIsObj(value)) {
      return '<div class="pe-nested">' + peProxyFieldsHtml(value, fieldPath, { depth: depth + 1 }) + '</div>';
    }
    const protocols = peProxyProtocols();
    const protoKeys = Object.keys(protocols);
    let html = '<div class="pe-payload-list">';
    if (!value.length) html += '<div class="pe-hint">暂无节点条目</div>';
    value.forEach((item, i) => {
      html += '<div class="pe-payload-entry"><div class="pe-fcard-head">' +
        '<span class="pe-fcard-label">' + esc(peIsObj(item) && item.name ? item.name : '节点 ' + (i + 1)) + '</span>' +
        (peIsObj(item) && item.type
          ? '<span class="pe-fcard-key">' + esc(peProtocolLabel(String(item.type))) + '</span>' : '') +
        '<button type="button" class="pe-mini" data-pe-act="cat-payload-del" data-pe-path="' + esc(pk) +
        '" data-index="' + i + '" title="删除节点">' + svg('x') + '</button></div>' +
        (peIsObj(item)
          ? peProxyFieldsHtml(item, fieldPath.concat(i), { depth: depth + 1 })
          : peValueEditor(item, fieldPath.concat(i), depth + 1)) +
        '</div>';
    });
    if (protoKeys.length) {
      const chosen = (ed.payloadProto && ed.payloadProto[pk]) || protoKeys[0];
      html += '<div class="pe-str-row"><select class="input pe-input pe-select" data-pe-payload-proto="' +
        esc(pk) + '">' +
        protoKeys.map((k) => '<option value="' + esc(k) + '"' + (k === chosen ? ' selected' : '') + '>' +
          esc(protocols[k].label || k) + '（' + esc(k) + '）</option>').join('') +
        '</select><button type="button" class="bb-text-btn" data-pe-act="cat-payload-add" data-pe-path="' +
        esc(pk) + '">+ 新增节点</button></div>';
    } else {
      html += '<div class="pe-hint">目录里没有协议表，节点条目按通用表单编辑。</div>' +
        peValueEditor(value, fieldPath, depth);
    }
    html += '</div>';
    return html;
  }

  /* ---- proxies 协议表单：common + 协议字段；未知协议 common + 其他 ---- */
  function peProxyProtocols() {
    const sec = peCatSection('proxies');
    return sec && peIsObj(sec.protocols) ? sec.protocols : {};
  }
  function peProtocolLabel(type) {
    const p = peProxyProtocols()[type];
    return p && p.label ? String(p.label) : String(type || '');
  }
  function peProxyFieldsHtml(obj, path, opts) {
    const o = opts || {};
    const sec = peCatSection('proxies');
    const type = String((obj && obj.type) || '');
    const proto = peProxyProtocols()[type];
    const groups = peCatGroupsOf(sec && sec.common).concat(peCatGroupsOf(proto));
    let html = proto
      ? '<div class="pe-cat-banner">协议：' + esc(proto.label || type) + '（' + esc(type) + '）</div>'
      : '<div class="pe-cat-banner">未知协议「' + esc(type || '（无 type）') +
        '」：按通用字段 + 其他字段编辑，协议专有字段都在「其他字段」里保留。</div>';
    if (!groups.length) {
      return html + peCatOtherFieldsHtml(obj, path, {}, o.depth || 0, o);
    }
    const cardOpts = {
      depth: o.depth || 0, filter: o.filter, readonlyType: true, noClearKeys: ['name', 'type'],
    };
    html += peCatGroupsHtml(groups, obj, path, cardOpts);
    html += peCatOtherFieldsHtml(obj, path, peCatKnownKeys(groups), o.depth || 0, o);
    return html;
  }

  function peCatGroupsHtml(groups, obj, path, opts) {
    const o = opts || {};
    const q = o.filter ? peCatFieldQuery() : '';
    const seen = {};
    let html = '';
    let shown = 0;
    (groups || []).forEach((group) => {
      const titleMatch = q && String(group.title || '').toLowerCase().includes(q);
      const fields = peCatFieldsOf(group).filter((f) => {
        if (seen[f.key]) return false;
        seen[f.key] = true;
        return !q || titleMatch || peCatFieldMatch(f, q);
      });
      if (!fields.length) return;
      shown += fields.length;
      html += '<div class="pe-fgroup">' +
        (group.title ? '<div class="pe-fgroup-title">' + esc(group.title) + '</div>' : '') +
        fields.map((f) => peCatFieldCard(f, obj, path, o)).join('') + '</div>';
    });
    if (q && !shown) {
      html += '<div class="pe-hint">没有匹配「' + esc(profileEditor.fieldQuery.trim()) + '」的目录字段。</div>';
    }
    return html;
  }

  /* 其他字段：目录外键原样保留可编辑 + 任意新增键。 */
  function peCatOtherFieldsHtml(obj, path, knownKeys, depth, opts) {
    const o = opts || {};
    const q = o.filter ? peCatFieldQuery() : '';
    const unknown = peIsObj(obj)
      ? Object.keys(obj).filter((k) => !knownKeys[k] && (!q || k.toLowerCase().includes(q)))
      : [];
    if (q && !unknown.length) return '';
    let html = '<div class="pe-fgroup pe-fgroup-other"><div class="pe-fgroup-title">其他字段</div>' +
      '<div class="pe-hint">目录外字段原样保留、可编辑，保存不会被清掉；也可以任意新增键。</div>';
    unknown.forEach((key) => {
      const fieldPath = path.concat(key);
      const value = obj[key];
      const isBool = typeof value === 'boolean';
      html += '<div class="pe-fcard set" data-pe-fcard="' + esc(key) + '">' +
        '<div class="pe-fcard-head"><span class="pe-fcard-label">' + esc(key) + '</span>' +
        '<span class="pe-fcard-badge">目录外</span>' +
        (isBool ? peValueEditor(value, fieldPath, depth) : '') +
        '<button type="button" class="pe-mini" data-pe-act="del-key" data-pe-path="' +
        esc(pePathKey(fieldPath)) + '" title="删除字段">' + svg('x') + '</button></div>' +
        (isBool ? '' : '<div class="pe-fcard-body">' + peValueEditor(value, fieldPath, depth) + '</div>') +
        '</div>';
    });
    if (!q) html += peCatNewKeyHtml(path);
    html += '</div>';
    return html;
  }

  function peCatNewKeyHtml(path) {
    const ed = profileEditor;
    const nk = ed.newKey[pePathKey(path)] || { text: '', type: '文本' };
    return '<div class="pe-newkey"><div class="pe-hint">新增字段（任意键名）</div>' +
      '<div class="pe-str-row"><input class="input pe-input" data-pe-newkey="' + esc(pePathKey(path)) +
      '" placeholder="键名" spellcheck="false" value="' + esc(nk.text) + '">' +
      '<button type="button" class="bb-text-btn" data-pe-act="add-key" data-pe-path="' +
      esc(pePathKey(path)) + '">添加</button></div><div class="pe-chips">' +
      ['文本', '数字', '开关', '字符串列表', '对象'].map((t) =>
        '<button type="button" class="pe-chip' + (nk.type === t ? ' on' : '') +
        '" data-pe-act="newkey-type" data-pe-path="' + esc(pePathKey(path)) + '" data-type="' + t + '">' + t + '</button>'
      ).join('') + '</div></div>';
  }

  /* 目录表单外壳：字段搜索框 + 可局部重渲染的表单体（搜索不丢焦点）。 */
  function peCatFormWrapHtml(renderInner) {
    const ed = profileEditor;
    ed._catFormRender = renderInner;
    return '<input class="input pe-input pe-search pe-field-search" data-pe-fieldsearch ' +
      'placeholder="搜索字段（中文名 / key / 说明）" value="' + esc(ed.fieldQuery || '') + '">' +
      '<div class="pe-cat-form" data-pe-catbody>' + renderInner() + '</div>';
  }

  /* ---- rules / sub-rules 类型目录 ---- */
  function peRuleCatalog() {
    let sec = peCatSection('rules');
    const sub = peCatSection('sub-rules');
    if (!sec && sub && sub.ref) sec = peCatSection(sub.ref);
    return sec;
  }
  function peRuleTypes() {
    const rc = peRuleCatalog();
    if (!rc || !Array.isArray(rc.types)) return [];
    return rc.types.filter((t) => peIsObj(t) && t.value).map((t) => {
      let needs = null;
      ['needsValue', 'needValue', 'hasValue', 'needsPayload'].forEach((k) => {
        if (needs == null && typeof t[k] === 'boolean') needs = t[k];
      });
      if (needs == null) needs = String(t.value).toUpperCase() !== 'MATCH';
      return {
        value: String(t.value),
        label: String(t.label || t.value),
        desc: t.desc || '',
        needsValue: needs,
      };
    });
  }
  function peRuleOptions() {
    const rc = peRuleCatalog();
    if (!rc || !Array.isArray(rc.options)) return [];
    return rc.options.map((o) => peIsObj(o)
      ? { value: String(o.value), label: String(o.label || o.value), desc: o.desc || '' }
      : { value: String(o), label: String(o), desc: '' }).filter((o) => o.value);
  }
  function peRuleTypeMeta(type) {
    return peRuleTypes().find((t) => t.value === type) || null;
  }

  /* 规则串 <-> 结构化表单。目录外类型/形态异常返回 null，
   * 调用方回退原文编辑，绝不改写看不懂的规则。 */
  function peParseRule(text) {
    const parts = String(text == null ? '' : text).split(',').map((s) => s.trim());
    if (!parts.length || !parts[0]) return null;
    const meta = peRuleTypeMeta(parts[0]);
    if (!meta) return null;
    const optValues = {};
    peRuleOptions().forEach((o) => { optValues[o.value] = true; });
    const rest = parts.slice(1);
    const options = [];
    while (rest.length > (meta.needsValue ? 2 : 1) && optValues[rest[rest.length - 1]]) {
      options.unshift(rest.pop());
    }
    if (meta.needsValue) {
      if (rest.length < 2) return null;
      const target = rest.pop();
      return { type: meta.value, value: rest.join(','), target: target, options: options };
    }
    if (rest.length !== 1) return null;
    return { type: meta.value, value: '', target: rest[0], options: options };
  }
  function peBuildRule(form) {
    const meta = peRuleTypeMeta(form.type);
    if (!meta) return '';
    const parts = [meta.value];
    if (meta.needsValue) parts.push(String(form.value || '').trim());
    parts.push(String(form.target || '').trim());
    (form.options || []).forEach((o) => parts.push(o));
    return parts.join(',');
  }
  function peRuleFormError(form) {
    const meta = peRuleTypeMeta(form.type);
    if (!meta) return '先选规则类型';
    if (meta.needsValue && !String(form.value || '').trim()) return '填匹配值（如域名/IP/集合名）';
    if (!String(form.target || '').trim()) return '填目标（代理组/节点/DIRECT 等）';
    return '';
  }
  function peDefaultRuleForm() {
    const types = peRuleTypes();
    const pick = types.find((t) => t.value === 'DOMAIN-SUFFIX') || types[0];
    return { type: pick ? pick.value : '', value: '', target: 'DIRECT', options: [] };
  }
  function peEnsureRuleForm() {
    const ed = profileEditor;
    if (!ed.ruleForm || !peRuleTypeMeta(ed.ruleForm.type)) ed.ruleForm = peDefaultRuleForm();
    return ed.ruleForm;
  }
  function peRuleTargetSuggestions() {
    const ed = profileEditor;
    const out = ['DIRECT', 'REJECT'];
    const sections = ed.structure && ed.structure.sections ? ed.structure.sections : {};
    const push = (name) => {
      const n = String(name || '').trim();
      if (n && !out.includes(n) && out.length < 200) out.push(n);
    };
    (Array.isArray(sections['proxy-groups']) ? sections['proxy-groups'] : [])
      .forEach((g) => push(peIsObj(g) && g.name));
    (Array.isArray(sections.proxies) ? sections.proxies : [])
      .forEach((p) => push(peIsObj(p) && p.name));
    if (peIsObj(sections['sub-rules'])) Object.keys(sections['sub-rules']).forEach(push);
    return out;
  }

  function peRuleFormHtml(form, mode) {
    const types = peRuleTypes();
    const meta = peRuleTypeMeta(form.type) || types[0];
    if (!meta) return '';
    const options = peRuleOptions();
    const knownOpt = {};
    options.forEach((o) => { knownOpt[o.value] = true; });
    const extraOpts = (form.options || []).filter((o) => !knownOpt[o]);
    let html = '<div class="pe-rule-form">' +
      '<div class="field"><label class="field-label">规则类型</label>' +
      '<select class="input pe-input pe-select" data-pe-ruleform="type" data-mode="' + mode + '">' +
      types.map((t) => '<option value="' + esc(t.value) + '"' +
        (t.value === form.type ? ' selected' : '') + '>' + esc(t.label) +
        (t.label !== t.value ? '（' + esc(t.value) + '）' : '') + '</option>').join('') +
      '</select></div>' +
      (meta.desc ? '<div class="pe-hint">' + esc(meta.desc) + '</div>' : '');
    if (meta.needsValue) {
      html += '<div class="field"><label class="field-label">匹配值</label>' +
        '<input class="input pe-input" data-pe-ruleform="value" data-mode="' + mode +
        '" spellcheck="false" placeholder="如 example.com / 192.168.0.0/16 / 集合名" value="' +
        esc(form.value || '') + '"></div>';
    }
    html += '<div class="field"><label class="field-label">目标（代理组/节点/DIRECT/REJECT）</label>' +
      '<input class="input pe-input" data-pe-ruleform="target" data-mode="' + mode +
      '" list="peRuleTargets" spellcheck="false" value="' + esc(form.target || '') + '"></div>';
    if (options.length || extraOpts.length) {
      html += '<div class="pe-hint">附加选项</div><div class="pe-chips">' +
        options.concat(extraOpts.map((v) => ({ value: v, label: v + '（目录外）' }))).map((o) =>
          '<button type="button" class="pe-chip' +
          ((form.options || []).includes(o.value) ? ' on' : '') +
          '" data-pe-act="rule-opt" data-mode="' + mode + '" data-value="' + esc(o.value) + '">' +
          esc(o.label) + '</button>').join('') + '</div>';
    }
    html += '<div class="pe-rule-preview" data-pe-rulepreview="' + mode + '">' +
      esc(peBuildRule(form) || '（填完类型/匹配值/目标后预览）') + '</div></div>';
    return html;
  }

  /* ---- 条目 / 规则列表 ---- */

  function peRowActions(index, total, searching, kind) {
    const btn = (act, icon, disabled, danger, title) =>
      '<button type="button" class="pe-row-btn' + (danger ? ' danger' : '') + '" data-pe-act="' + act +
      '" data-index="' + index + '" title="' + title + '"' + (disabled ? ' disabled' : '') + '>' + svg(icon) + '</button>';
    return '<span class="pe-row-actions">' +
      btn(kind + '-up', 'up', searching || index <= 0, false, '上移') +
      btn(kind + '-down', 'down', searching || index >= total - 1, false, '下移') +
      btn(kind + '-del', 'trash', false, true, '删除') + '</span>';
  }

  function peListResultsHtml() {
    // 原文条目列表 + 覆写注入/运行时只读区（搜索刷新时一并重渲染过滤）
    return peListResultsBodyHtml() + peReadOnlyHtml(peMeta(profileEditor.sectionKey));
  }

  function peListResultsBodyHtml() {
    const ed = profileEditor;
    const meta = peMeta(ed.sectionKey);
    const q = ed.query.trim().toLowerCase();
    const searching = !!q;
    if (meta.kind === 'list') {
      const arr = Array.isArray(ed.draft) ? ed.draft : [];
      const indexed = arr.map((obj, i) => [i, obj]).filter((x) => {
        if (!q) return true;
        const o = peIsObj(x[1]) ? x[1] : {};
        return [o.name, o.type, o.server].some((v) => String(v || '').toLowerCase().includes(q));
      });
      if (!indexed.length) {
        return '<div class="pe-empty">' + (arr.length ? '没有匹配「' + esc(ed.query.trim()) + '」的条目。' : '暂无条目，点「+ 新增」添加。') + '</div>';
      }
      const shown = indexed.slice(0, 200);
      let html = shown.map((x) => {
        const obj = x[1];
        const name = peIsObj(obj) ? (String(obj.name || '') || '（无名称）') : '（非对象条目）';
        const summary = peEntrySummary(meta, obj);
        return '<div class="pe-entry" data-pe-row="entry" data-index="' + x[0] + '">' +
          '<span class="pe-entry-main"><span class="pe-entry-name">' + esc(name) + '</span>' +
          (summary ? '<span class="pe-entry-sub">' + esc(summary) + '</span>' : '') + '</span>' +
          peRowActions(x[0], arr.length, searching, 'entry') + '</div>';
      }).join('');
      if (indexed.length > shown.length) html += '<div class="pe-hint">还有 ' + (indexed.length - shown.length) + ' 个未显示，搜索可定位编辑</div>';
      return html;
    }
    if (meta.kind === 'map' || meta.kind === 'maprules') {
      const obj = peIsObj(ed.draft) ? ed.draft : {};
      const keys = Object.keys(obj);
      const filtered = q ? keys.filter((k) => k.toLowerCase().includes(q) ||
        (meta.key === 'proxy-providers' && '同步自订阅链接'.includes(q) &&
          peIsSyncedProvider(k, obj[k]))) : keys;
      if (!filtered.length) {
        return '<div class="pe-empty">' + (keys.length ? '没有匹配「' + esc(ed.query.trim()) + '」的条目。' : '暂无条目，点「+ 新增」添加。') + '</div>';
      }
      const shown = filtered.slice(0, 200);
      let html = shown.map((k) => {
        const index = keys.indexOf(k);
        const value = obj[k];
        const summary = meta.kind === 'maprules'
          ? (Array.isArray(value) ? value.length : 0) + ' 条规则'
          : peEntrySummary(meta, value);
        const badge = meta.key === 'proxy-providers' && peIsSyncedProvider(k, value)
          ? '<span class="pe-count">同步自订阅链接</span>' : '';
        return '<div class="pe-entry" data-pe-row="map-entry" data-key="' + esc(k) + '">' +
          '<span class="pe-entry-main"><span class="pe-entry-name">' + esc(k) + '</span>' +
          (summary ? '<span class="pe-entry-sub">' + esc(summary) + '</span>' : '') + '</span>' +
          badge + peRowActions(index, keys.length, searching, 'map') + '</div>';
      }).join('');
      if (filtered.length > shown.length) html += '<div class="pe-hint">还有 ' + (filtered.length - shown.length) + ' 个未显示，搜索可定位编辑</div>';
      return html;
    }
    if (meta.kind === 'rules' || ed.view === 'subrules') {
      const arr = ed.view === 'subrules'
        ? (peIsObj(ed.draft) && Array.isArray(ed.draft[ed.subKey]) ? ed.draft[ed.subKey] : [])
        : (Array.isArray(ed.draft) ? ed.draft : []);
      const indexed = arr.map((v, i) => [i, String(v == null ? '' : v)])
        .filter((x) => {
          if (!q) return true;
          if (x[1].toLowerCase().includes(q)) return true;
          const m = peCatalogReady() ? peRuleTypeMeta(x[1].split(',')[0].trim()) : null;
          return !!m && m.label.toLowerCase().includes(q);
        });
      if (!indexed.length) {
        return '<div class="pe-empty">' + (arr.length ? '没有匹配「' + esc(ed.query.trim()) + '」的规则。' : '暂无规则，在上方添加。') + '</div>';
      }
      const shown = indexed.slice(0, 200);
      let html = shown.map((x) => {
        if (ed.ruleEditIndex === x[0]) {
          const formHtml = ed.ruleEditForm && peRuleTypes().length
            ? peRuleFormHtml(ed.ruleEditForm, 'edit')
            : '<textarea class="textarea pe-input" rows="2" data-pe-ruleedit spellcheck="false">' +
              esc(ed.ruleEditText) + '</textarea>' +
              '<div class="pe-hint">' + (peCatalogReady()
                ? '目录外类型/形态，按原文编辑保留。'
                : '格式：类型,匹配,目标[,no-resolve]，如 DOMAIN-SUFFIX,example.com,DIRECT') + '</div>';
          return '<div class="pe-rule-edit">' + formHtml +
            '<div class="pe-rule-edit-actions">' +
            '<button type="button" class="btn sm" data-pe-act="rule-edit-cancel">取消</button>' +
            '<button type="button" class="btn sm primary" data-pe-act="rule-edit-ok" data-index="' + x[0] + '">确定</button></div></div>';
        }
        const typeMeta = peCatalogReady() ? peRuleTypeMeta(x[1].split(',')[0].trim()) : null;
        return '<div class="pe-rule" data-pe-row="rule" data-index="' + x[0] + '">' +
          '<span class="pe-rule-idx">' + (x[0] + 1) + '</span>' +
          (typeMeta ? '<span class="pe-rule-type">' + esc(typeMeta.label) + '</span>' : '') +
          '<span class="pe-rule-text">' + esc(x[1]) + '</span>' +
          peRowActions(x[0], arr.length, searching, 'rule') + '</div>';
      }).join('');
      if (indexed.length > shown.length) html += '<div class="pe-hint">还有 ' + (indexed.length - shown.length) + ' 条未显示，搜索可定位编辑</div>';
      return html;
    }
    return '';
  }

  function peRefreshListResults() {
    const box = el('peListResults');
    if (box) box.innerHTML = peListResultsHtml();
    const note = el('peSearchingNote');
    if (note) note.hidden = !profileEditor.query.trim();
    peUpdateDirtyUi();
  }

  /* 新增条目的 type 选择：proxies 按协议目录中文选（选定不可改，
   * 可选自定义类型走未知协议）；其它区 type 字段有目录选项时同样
   * 下拉选；无目录回退手填。 */
  function peAddTypeOptions(meta) {
    if (!peCatalogReady()) return [];
    if (meta.key === 'proxies') {
      const protocols = peProxyProtocols();
      return Object.keys(protocols).map((k) => ({
        value: k, label: String(protocols[k].label || k),
      }));
    }
    const groups = peCatSectionGroups(meta.key) || [];
    for (const g of groups) {
      const f = peCatFieldsOf(g).find((x) => x.key === 'type');
      if (f && peCatOptions(f).length) {
        return peCatOptions(f).map((o) => ({ value: String(o.value), label: o.label }));
      }
    }
    return [];
  }
  function peAddTypeFieldHtml(meta) {
    const ed = profileEditor;
    const options = peAddTypeOptions(meta);
    const typeHint = meta.key === 'proxies' ? '协议 type（如 ss/vmess/trojan）'
      : meta.key === 'proxy-groups' ? '类型 type（如 select/url-test）'
      : meta.key === 'rule-providers' ? '类型 type（如 http/file/inline）'
      : meta.key === 'proxy-providers' ? '类型 type（如 http/file）'
      : '类型 type（如 socks/http/mixed）';
    if (!options.length) {
      return '<div class="field"><label class="field-label">' + esc(typeHint) + '</label>' +
        '<input class="input pe-input" data-pe-addform="type" spellcheck="false" value="' +
        esc(ed.addType) + '"></div>';
    }
    if (!ed.addTypeCustom && !options.some((o) => o.value === ed.addType)) {
      ed.addType = options[0].value;
    }
    let html = '<div class="field"><label class="field-label">' +
      (meta.key === 'proxies' ? '协议（选定后不可改）' : '类型 type') + '</label>' +
      '<select class="input pe-input pe-select" data-pe-addtype-select>' +
      options.map((o) => '<option value="' + esc(o.value) + '"' +
        (!ed.addTypeCustom && o.value === ed.addType ? ' selected' : '') + '>' + esc(o.label) +
        (o.label !== o.value ? '（' + esc(o.value) + '）' : '') + '</option>').join('') +
      '<option value="__pe_custom__"' + (ed.addTypeCustom ? ' selected' : '') + '>自定义类型…</option>' +
      '</select></div>';
    if (ed.addTypeCustom) {
      html += '<div class="field"><label class="field-label">自定义' + esc(typeHint) + '</label>' +
        '<input class="input pe-input" data-pe-addform="type" spellcheck="false" value="' +
        esc(ed.addType) + '"></div>' +
        (meta.key === 'proxies'
          ? '<div class="pe-hint">目录外协议按通用字段 + 其他字段编辑。</div>' : '');
    }
    return html;
  }

  function peListHeadHtml(meta) {
    const ed = profileEditor;
    const count = meta.kind === 'rules' || ed.view === 'subrules'
      ? (ed.view === 'subrules'
        ? (peIsObj(ed.draft) && Array.isArray(ed.draft[ed.subKey]) ? ed.draft[ed.subKey].length : 0)
        : (Array.isArray(ed.draft) ? ed.draft.length : 0))
      : meta.kind === 'list'
        ? (Array.isArray(ed.draft) ? ed.draft.length : 0)
        : (peIsObj(ed.draft) ? Object.keys(ed.draft).length : 0);
    const unit = meta.kind === 'rules' || ed.view === 'subrules' ? '条规则' : '个条目';
    let html = '<div class="pe-list-head">' +
      '<input class="input pe-input pe-search" data-pe-listsearch placeholder="搜索 ' + count + ' ' + unit + '…" value="' +
      esc(ed.query) + '">';
    if (meta.kind !== 'rules' && ed.view !== 'subrules') {
      html += '<button type="button" class="pe-add-btn" data-pe-act="add-open">+ 新增</button>';
    }
    html += '</div>';
    if (ed.addOpen && meta.kind !== 'rules' && ed.view !== 'subrules') {
      html += '<div class="pe-add-form">' +
        '<div class="pe-card-title">新增' + esc(meta.title) + '条目</div>' +
        '<div class="field"><label class="field-label">' + (meta.kind === 'list' ? '名称 name' : '条目名称（键名）') + '</label>' +
        '<input class="input pe-input" data-pe-addform="name" spellcheck="false" value="' + esc(ed.addName) + '"></div>' +
        (meta.kind === 'maprules' ? '' : peAddTypeFieldHtml(meta)) +
        '<div class="pe-hint">' + (meta.kind === 'list'
          ? '先建 name+type 最小条目，添加后点进条目补齐其余字段，保存才写回。'
          : '添加后点进条目补齐字段，保存才写回。') + '</div>' +
        '<div class="modal-actions"><button type="button" class="btn" data-pe-act="add-cancel">取消</button>' +
        '<button type="button" class="btn primary" data-pe-act="add-confirm">添加并编辑</button></div></div>';
    }
    if (meta.kind === 'rules' || ed.view === 'subrules') {
      if (peRuleTypes().length) {
        html += '<div class="pe-add-form pe-rule-add-form"><div class="pe-card-title">新增规则</div>' +
          peRuleFormHtml(peEnsureRuleForm(), 'add') +
          '<datalist id="peRuleTargets">' +
          peRuleTargetSuggestions().map((t) => '<option value="' + esc(t) + '"></option>').join('') +
          '</datalist>' +
          '<div class="modal-actions">' +
          '<button type="button" class="btn" data-pe-act="rule-add-top">加到顶部</button>' +
          '<button type="button" class="btn primary" data-pe-act="rule-add-end">加到末尾</button></div></div>';
      } else {
        html += '<div class="pe-str-row pe-rule-add"><input class="input pe-input" data-pe-ruleadd ' +
          'placeholder="新增规则，如 MATCH,DIRECT" spellcheck="false" value="' + esc(ed.ruleAdd) + '">' +
          '<button type="button" class="bb-text-btn" data-pe-act="rule-add-top">加到顶部</button>' +
          '<button type="button" class="bb-text-btn" data-pe-act="rule-add-end">加到末尾</button></div>';
      }
    }
    html += '<div class="pe-hint" id="peSearchingNote"' + (ed.query.trim() ? '' : ' hidden') +
      '>搜索中：排序按钮已停用，清空搜索后可排序' +
      (meta.kind === 'rules' ? '（规则顺序决定匹配优先级）' : '') + '</div>';
    return html;
  }

  /* ---- 三个视图 ---- */

  function peListViewHtml() {
    const ed = profileEditor;
    const data = ed.structure;
    // 弹窗头已是「编辑订阅」，顶栏放配置名（原生整页标题+副标题合并）
    let html = peTopBar(ed.name, data && data.active ? '使用中' : '', { refresh: true });
    html += '<div id="peNotice">';
    if (data && data.local_edits && data.local_edits.present) {
      const titles = (data.local_edits.sections || [])
        .map((k) => (SECTION_METAS.find((m) => m.key === k) || {}).title || k);
      html += peNoticeHtml(['有本地修改（' + titles.join('、') + '），更新订阅后会自动重放，不会被订阅原文覆盖'], false);
    }
    if (data && data.local_edits && data.local_edits.warning) {
      html += peNoticeHtml([data.local_edits.warning], true);
    }
    if (ed.notice) html += peNoticeHtml(ed.notice.lines, ed.notice.danger);
    html += '</div>';
    // 基本信息
    const basicField = (label, field, value, attrs) =>
      '<div class="field"><label class="field-label">' + label + '</label>' +
      '<input class="input pe-input" data-pe-basic="' + field + '" spellcheck="false" value="' +
      esc(value) + '"' + (attrs || '') + '></div>';
    html += '<section class="pe-card"><div class="pe-card-title">基本信息</div>' +
      basicField('配置名称', 'name', ed.basic.name) +
      basicField('订阅链接（URL，留空表示手动配置）', 'url', ed.basic.url, ' placeholder="https://example.com/subscription"') +
      '<div class="pe-hint">保存后自动同步到代理集合「' + PE_SYNC_PROVIDER_NAME + '」，代理组可直接选。</div>' +
      basicField('User-Agent（留空用默认）', 'ua', ed.basic.ua) +
      basicField('自动更新间隔（分钟，0/留空关闭，最小 15）', 'intervalText', ed.basic.intervalText, ' inputmode="numeric"') +
      '<button type="button" class="pe-basic-save" id="peBasicSave" data-pe-act="save-basic"' +
      (peBasicDirty() && !ed.basicBusy ? '' : ' disabled') + '>' +
      (ed.basicBusy ? '保存中…' : '保存基本信息') + '</button></section>';
    // 配置表单十区
    html += '<section class="pe-card"><div class="pe-card-head"><span class="pe-card-title">配置表单</span>' +
      (data && data.local_edits && data.local_edits.undo_available
        ? '<button type="button" class="pe-undo-btn" data-pe-act="undo"' + (ed.undoBusy ? ' disabled' : '') + '>' +
          svg('undo') + (ed.undoBusy ? '撤销中…' : '撤销上次保存') + '</button>'
        : '') + '</div>' + peEffNoticeHtml(data);
    if (!data && ed.structureError) {
      html += '<div class="pe-load-err">配置表单加载失败：' + esc(ed.structureError) + '</div>' +
        '<button type="button" class="bb-text-btn" data-pe-act="reload"' + (ed.structureBusy ? ' disabled' : '') + '>' +
        (ed.structureBusy ? '重试中…' : '重试') + '</button>';
    } else if (!data) {
      html += '<div class="pe-loading">正在读取配置…</div>';
    } else {
      const eff = peEffective(data);
      html += '<div class="pe-sections">' + SECTION_METAS.map((meta) => {
        const count = (data.counts && data.counts[meta.key]) || 0;
        const effCount = eff.counts[meta.key] != null ? eff.counts[meta.key] : count;
        const injN = peInjectedCount(eff, meta.key);
        const summary = peSectionSummary(meta, data.sections ? data.sections[meta.key] : null, count) +
          (injN ? ' · 覆写注入' + injN : '');
        return '<button type="button" class="pe-section-row" data-pe-act="open-section" data-key="' + meta.key + '">' +
          '<span class="pe-entry-main"><span class="pe-entry-name">' + esc(meta.title) + '</span>' +
          '<span class="pe-entry-sub">' + esc(summary) + '</span></span>' +
          '<span class="pe-count">' +
          (effCount !== count ? '原文' + count + '·生效' + effCount : count) +
          '</span>' + svg('chev', 'pe-chev') + '</button>';
      }).join('') + '</div>';
    }
    html += '</section>';
    // 跳转行（标注作用域，不做假开关）
    const jump = (act, icon, title, desc) =>
      '<button type="button" class="pe-jump-row" data-pe-act="' + act + '">' + svg(icon, 'pe-jump-ic') +
      '<span class="pe-entry-main"><span class="pe-entry-name">' + title + '</span>' +
      '<span class="pe-entry-sub">' + desc + '</span></span>' + svg('chev', 'pe-chev') + '</button>';
    html += '<section class="pe-card pe-jumps">' +
      jump('jump-yaml', 'code', '编辑 YAML', '作用域：本订阅原文全文') +
      jump('jump-resources', 'resource', '覆写与扩展', '作用域：本配置的配置资源') +
      jump('jump-host', 'globe', '自定义 Host', '作用域：全局，写入所有订阅原文') +
      '</section>';
    return html;
  }

  function peSectionViewHtml() {
    const ed = profileEditor;
    const meta = peMeta(ed.sectionKey);
    const data = ed.structure || {};
    const dirty = peSectionDirty();
    let html = peTopBar(meta.title,
      ed.name + ' · ' + meta.key + (dirty ? ' · 草稿未保存' : ''),
      { back: 'back-list', save: true, undo: !!(data.local_edits && data.local_edits.undo_available) });
    const note = data.notes && data.notes[meta.key];
    if (note) html += '<div class="pe-hint">' + esc(note) + '</div>';
    html += '<div id="peErrors">' + peNoticeHtml(ed.errors, true) + '</div>';
    if (ed.draft === null) {
      html += '<section class="pe-card"><div class="pe-card-title">' +
        (ed.initialWasNull ? '「' + esc(meta.title) + '」未配置' : '已标记删除整区') + '</div>' +
        '<div class="pe-hint">' + (ed.initialWasNull
          ? '订阅原文里没有 ' + meta.key + ' 区。添加后在草稿里编辑，保存才写回。'
          : '点顶栏保存后，' + meta.key + ' 整区将从订阅原文删除；也可以恢复草稿继续编辑。') + '</div>' +
        '<div class="pe-null-actions">' +
        '<button type="button" class="btn primary" data-pe-act="add-section">' +
        (ed.initialWasNull ? '添加' + esc(meta.title) : '恢复为空区') + '</button>' +
        (ed.initialWasNull ? '' : '<button type="button" class="btn" data-pe-act="restore-section">恢复原草稿</button>') +
        '</div></section>';
      // 原文没这区也可能有覆写注入/运行时节点，只读区照样显示
      html += peReadOnlyHtml(meta);
      return html;
    }
    html += peCatBannerHtml(meta.key);
    if (meta.kind === 'obj' && peIsObj(ed.draft)) {
      const groups = peCatSectionGroups(meta.key);
      html += '<section class="pe-card">' + (groups
        ? peCatFormWrapHtml(() => peCatGroupsHtml(groups, ed.draft, [], { depth: 0, filter: true }) +
            peCatOtherFieldsHtml(ed.draft, [], peCatKnownKeys(groups), 0, { filter: true }))
        : peObjFields(ed.draft, [], meta.commonKeys, 0)) + '</section>';
      html += peReadOnlyHtml(meta);
    } else if (meta.kind === 'list' || meta.kind === 'map' || meta.kind === 'maprules' || meta.kind === 'rules') {
      html += peListHeadHtml(meta) + '<div id="peListResults" class="pe-list-results">' + peListResultsHtml() + '</div>';
    } else {
      html += '<section class="pe-card"><div class="pe-hint">「' + esc(meta.title) +
        '」区数据形态异常，请用编辑 YAML 查看原文。</div></section>';
    }
    html += '<button type="button" class="pe-delete-section" data-pe-act="delete-section">' + svg('trash') +
      '删除「' + esc(meta.title) + '」整区（保存后生效）</button>';
    return html;
  }

  function peEntryViewHtml() {
    const ed = profileEditor;
    const meta = peMeta(ed.sectionKey);
    const isMap = ed.entryKey != null;
    const entryObj = isMap
      ? (peIsObj(ed.draft) ? ed.draft[ed.entryKey] : null)
      : (Array.isArray(ed.draft) ? ed.draft[ed.entryIndex] : null);
    if (!peIsObj(entryObj)) {
      ed.view = 'section';
      ed.entryIndex = null;
      ed.entryKey = null;
      return peSectionViewHtml();
    }
    const title = isMap ? ed.entryKey : (String(entryObj.name || '') || '条目 ' + (ed.entryIndex + 1));
    let html = peTopBar(title,
      meta.title + ' · 草稿' + (peSectionDirty() ? '（未保存）' : ''),
      { back: 'back-section', save: true });
    html += '<div id="peErrors">' + peNoticeHtml(ed.errors, true) + '</div>';
    if (meta.key === 'proxy-providers' && isMap && peIsSyncedProvider(ed.entryKey, entryObj)) {
      html += peNoticeHtml(['此条目同步自基本信息的订阅链接：在此修改 url 并保存，将反向同步到基本信息的订阅链接；' +
        '删除此条目并保存，将清空基本信息的订阅链接。'], false);
    }
    html += peCatBannerHtml(meta.key);
    html += '<section class="pe-card">';
    if (isMap) {
      html += '<div class="pe-field"><div class="pe-field-head"><span class="pe-field-key">条目名称（键名）</span></div>' +
        '<div class="pe-str-row"><input class="input pe-input" data-pe-entrykey spellcheck="false" value="' +
        esc(ed.entryKeyText) + '">' +
        '<button type="button" class="bb-text-btn" data-pe-act="rename-entry">改名</button></div></div>';
    }
    const entryPath = isMap ? [ed.entryKey] : [ed.entryIndex];
    const groups = peCatSectionGroups(meta.key);
    if (meta.key === 'proxies' && peCatalogReady() && peCatSection('proxies')) {
      html += peCatFormWrapHtml(() =>
        peProxyFieldsHtml(entryObj, entryPath, { depth: 0, filter: true }));
    } else if (groups) {
      html += peCatFormWrapHtml(() =>
        peCatGroupsHtml(groups, entryObj, entryPath,
          { depth: 0, filter: true, noClearKeys: ['name', 'type'] }) +
        peCatOtherFieldsHtml(entryObj, entryPath, peCatKnownKeys(groups), 0, { filter: true }));
    } else {
      html += peObjFields(entryObj, entryPath, meta.commonKeys, 0);
    }
    html += '</section>';
    return html;
  }

  function peSubRulesViewHtml() {
    const ed = profileEditor;
    const meta = peMeta(ed.sectionKey);
    const arr = peIsObj(ed.draft) ? ed.draft[ed.subKey] : null;
    if (!Array.isArray(arr)) {
      ed.view = 'section';
      ed.subKey = null;
      return peSectionViewHtml();
    }
    let html = peTopBar(ed.subKey,
      meta.title + ' · 草稿' + (peSectionDirty() ? '（未保存）' : ''),
      { back: 'back-section', save: true });
    html += '<div id="peErrors">' + peNoticeHtml(ed.errors, true) + '</div>';
    html += peCatBannerHtml('sub-rules');
    html += '<section class="pe-card pe-rename-card"><div class="pe-field">' +
      '<div class="pe-field-head"><span class="pe-field-key">条目名称（键名）</span></div>' +
      '<div class="pe-str-row"><input class="input pe-input" data-pe-entrykey spellcheck="false" value="' +
      esc(ed.entryKeyText) + '">' +
      '<button type="button" class="bb-text-btn" data-pe-act="rename-entry">改名</button></div></div></section>';
    html += peListHeadHtml(meta) + '<div id="peListResults" class="pe-list-results">' + peListResultsHtml() + '</div>';
    return html;
  }

  function renderProfileEditor() {
    const ed = profileEditor;
    if (!ed) return;
    $('#modalTitle').textContent = '编辑订阅';
    const body = el('modalBody');
    body.innerHTML = ed.view === 'section' ? peSectionViewHtml()
      : ed.view === 'entry' ? peEntryViewHtml()
      : ed.view === 'subrules' ? peSubRulesViewHtml()
      : peListViewHtml();
    body.onclick = peClick;
    body.oninput = peInput;
    body.onchange = peInput;
  }

  function reopenProfileEditor(reloadStructure) {
    if (!profileEditor) return;
    renderProfileEditor();
    if (reloadStructure) loadProfileStructure();
  }

  async function loadProfileStructure() {
    const ed = profileEditor;
    if (!ed) return;
    if (ed.structureBusy) { ed.structureReloadQueued = true; return; }
    ed.structureBusy = true;
    if (ed.view === 'list') renderProfileEditor();
    try {
      const data = await api('/api/profiles/' + encodeURIComponent(ed.name) + '/structure', { timeoutMs: 15000 });
      if (profileEditor !== ed) return;
      ed.structure = data;
      ed.structureError = '';
      // 后端若在 structure GET 里带基本信息链接（反向同步后），对齐已保存值
      const su = typeof data.source_url === 'string' ? data.source_url
        : (peIsObj(data.basic) && typeof data.basic.url === 'string' ? data.basic.url : null);
      if (su != null) peApplySavedUrl(ed, su);
    } catch (e) {
      if (profileEditor !== ed) return;
      if (!ed.structure) ed.structureError = e.message;
      else toast(e.message);
    } finally {
      ed.structureBusy = false;
      if (profileEditor === ed && ed.view === 'list') renderProfileEditor();
      // 保存基本信息时若正有一趟结构加载在跑，排队补刷一趟，
      // 保证同步出的代理集合条目立即出现、不被旧响应盖住
      if (profileEditor === ed && ed.structureReloadQueued) {
        ed.structureReloadQueued = false;
        loadProfileStructure();
      }
    }
  }

  function peRegisterOrigNames() {
    const ed = profileEditor;
    ed.origNames = new WeakMap();
    const meta = peMeta(ed.sectionKey);
    if (meta.kind === 'list' && Array.isArray(ed.draft)) {
      ed.draft.forEach((obj) => {
        if (peIsObj(obj)) ed.origNames.set(obj, String(obj.name || ''));
      });
    } else if ((meta.kind === 'map' || meta.kind === 'maprules') && peIsObj(ed.draft)) {
      Object.keys(ed.draft).forEach((k) => {
        const v = ed.draft[k];
        if (v && typeof v === 'object') ed.origNames.set(v, k);
      });
    }
  }

  function peComputeRenames() {
    const ed = profileEditor;
    const meta = peMeta(ed.sectionKey);
    const renames = {};
    if (meta.kind === 'list' && Array.isArray(ed.draft)) {
      ed.draft.forEach((obj) => {
        if (!peIsObj(obj)) return;
        const orig = ed.origNames.get(obj);
        const cur = String(obj.name || '');
        if (orig && cur && orig !== cur) renames[orig] = cur;
      });
    } else if ((meta.kind === 'map' || meta.kind === 'maprules') && peIsObj(ed.draft)) {
      Object.keys(ed.draft).forEach((k) => {
        const v = ed.draft[k];
        const orig = v && typeof v === 'object' ? ed.origNames.get(v) : '';
        if (orig && orig !== k) renames[orig] = k;
      });
    }
    return renames;
  }

  function peOpenSection(key) {
    const ed = profileEditor;
    if (!ed.structure) return;
    ed.sectionKey = key;
    const value = ed.structure.sections ? ed.structure.sections[key] : null;
    ed.draft = value == null ? null : peClone(value);
    ed.initialJson = JSON.stringify(ed.draft);
    ed.initialWasNull = ed.draft === null;
    ed.query = '';
    ed.addOpen = false;
    ed.addName = '';
    ed.addType = '';
    ed.ruleAdd = '';
    ed.ruleEditIndex = null;
    ed.ruleForm = null;
    ed.ruleEditForm = null;
    ed.fieldQuery = '';
    ed.addTypeCustom = false;
    ed.errors = [];
    ed.entryIndex = null;
    ed.entryKey = null;
    ed.subKey = null;
    peRegisterOrigNames();
    ed.view = 'section';
    renderProfileEditor();
    const card = document.querySelector('.modal-card');
    if (card) card.scrollTop = 0;
  }

  function peBackToList() {
    const ed = profileEditor;
    if (peSectionDirty() && !confirm('「' + peMeta(ed.sectionKey).title + '」区有未保存的草稿改动，返回将丢弃。')) return;
    ed.view = 'list';
    ed.draft = undefined;
    ed.errors = [];
    ed.entryIndex = null;
    ed.entryKey = null;
    ed.subKey = null;
    renderProfileEditor();
  }

  async function peSaveSection() {
    const ed = profileEditor;
    if (!ed || ed.saveBusy || !peSectionDirty()) return;
    ed.saveBusy = true;
    ed.errors = [];
    const errBox = el('peErrors');
    if (errBox) errBox.innerHTML = '';
    peUpdateDirtyUi();
    $$('[data-pe-save]').forEach((b) => { b.textContent = '保存中…'; });
    try {
      const sections = {};
      sections[ed.sectionKey] = ed.draft;
      const body = { sections: sections };
      const renames = peComputeRenames();
      if (Object.keys(renames).length) body.renames = renames;
      const out = await api('/api/profiles/' + encodeURIComponent(ed.name) + '/structure', {
        method: 'PUT', timeoutMs: 60000, body: JSON.stringify(body),
      });
      if (profileEditor !== ed) return;
      toast(out && out.restarted ? '已保存并重启内核' : '已保存');
      // notes 说明同步结果（如反向同步/清空链接），与 warnings 合并展示
      const lines = peSaveNoticeLines(out);
      ed.notice = lines.length
        ? { lines: ['保存成功，有提示'].concat(lines), danger: false } : null;
      if (out && typeof out.source_url === 'string') peApplySavedUrl(ed, out.source_url);
      ed.view = 'list';
      ed.draft = undefined;
      ed.entryIndex = null;
      ed.entryKey = null;
      ed.subKey = null;
      renderProfileEditor();
      loadProfileStructure();
      // 反向同步可能已改基本信息链接：列表刷新后对齐基本信息框
      loadProfiles(true).then(() => {
        if (profileEditor !== ed) return;
        peSyncBasicUrlFromProfiles(ed);
        if (ed.view === 'list') renderProfileEditor();
      });
      refreshOverview();
    } catch (e) {
      if (profileEditor !== ed) return;
      ed.errors = e.errors && e.errors.length ? e.errors : [e.message || '保存失败'];
      const box = el('peErrors');
      if (box) box.innerHTML = peNoticeHtml(ed.errors, true);
      const card = document.querySelector('.modal-card');
      if (card) card.scrollTop = 0;
    } finally {
      ed.saveBusy = false;
      if (profileEditor === ed) {
        $$('[data-pe-save]').forEach((b) => { b.textContent = '保存'; });
        peUpdateDirtyUi();
      }
    }
  }

  async function peUndo() {
    const ed = profileEditor;
    if (!ed || ed.undoBusy) return;
    if (peSectionDirty() &&
      !confirm('当前草稿有未保存改动，撤销将丢弃草稿，并把原文恢复到上一次表单保存之前。')) return;
    ed.undoBusy = true;
    renderProfileEditor();
    try {
      const out = await api('/api/profiles/' + encodeURIComponent(ed.name) + '/structure/undo', {
        method: 'POST', timeoutMs: 30000, body: '{}',
      });
      if (profileEditor !== ed) return;
      toast(out && out.restarted ? '已撤销并重启内核' : '已撤销上一次保存');
      const lines = peSaveNoticeLines(out);
      ed.notice = lines.length
        ? { lines: ['撤销完成，有提示'].concat(lines), danger: false } : null;
      if (out && typeof out.source_url === 'string') peApplySavedUrl(ed, out.source_url);
      ed.view = 'list';
      ed.draft = undefined;
      ed.errors = [];
      ed.entryIndex = null;
      ed.entryKey = null;
      ed.subKey = null;
      renderProfileEditor();
      loadProfileStructure();
      loadProfiles(true).then(() => {
        if (profileEditor !== ed) return;
        peSyncBasicUrlFromProfiles(ed);
        if (ed.view === 'list') renderProfileEditor();
      });
      refreshOverview();
    } catch (e) {
      toast(e.message);
    } finally {
      ed.undoBusy = false;
      if (profileEditor === ed) renderProfileEditor();
    }
  }

  async function peSaveBasic() {
    const ed = profileEditor;
    if (!ed || ed.basicBusy) return;
    const name = ed.basic.name.trim();
    const url = ed.basic.url.trim();
    const ua = ed.basic.ua.trim();
    const intervalRaw = ed.basic.intervalText.trim();
    if (!name) { toast('配置名称不能为空'); return; }
    const interval = intervalRaw === '' ? 0 : Number(intervalRaw);
    if (!Number.isInteger(interval) || interval < 0) {
      toast('自动更新间隔填分钟数，0 或留空表示关闭');
      return;
    }
    if (interval >= 1 && interval <= 14) {
      toast('自动更新间隔最小 15 分钟，填 0 关闭或填 15 以上');
      return;
    }
    const payload = {};
    if (name !== ed.saved.name) payload.name = name;
    if (url !== ed.saved.url) payload.source_url = url;
    if (ua !== ed.saved.ua) payload.user_agent = ua;
    if (interval !== ed.saved.interval) payload.update_interval_min = interval;
    if (!Object.keys(payload).length) { toast('基本信息没有改动'); return; }
    ed.basicBusy = true;
    renderProfileEditor();
    try {
      const out = await api('/api/profiles/' + encodeURIComponent(ed.name), {
        method: 'PATCH', timeoutMs: 30000, body: JSON.stringify(payload),
      });
      if (profileEditor !== ed) return;
      ed.name = (out && out.name) || name;
      ed.saved = {
        name: ed.name,
        url: out && typeof out.source_url === 'string' ? out.source_url : url,
        ua: out && typeof out.user_agent === 'string' ? out.user_agent : ua,
        interval: out && typeof out.update_interval_min === 'number' ? out.update_interval_min : interval,
      };
      ed.basic = {
        name: ed.saved.name, url: ed.saved.url, ua: ed.saved.ua,
        intervalText: ed.saved.interval > 0 ? String(ed.saved.interval) : '',
      };
      // notes 说明订阅链接同步到代理集合的结果，与 warnings 合并展示
      const lines = peSaveNoticeLines(out);
      ed.notice = lines.length ? { lines: lines, danger: false } : null;
      toast(out && out.restarted ? '已保存并重启内核' : '基本信息已保存');
      renderProfileEditor();
      // 链接保存会同步生成/更新代理集合「订阅链接」条目，总是刷新
      // 结构让条目立即出现（改名时同理）
      loadProfileStructure();
      loadProfiles(true);
      refreshOverview();
    } catch (e) {
      if (profileEditor !== ed) return;
      ed.notice = { lines: e.errors && e.errors.length ? e.errors : [e.message], danger: true };
      renderProfileEditor();
    } finally {
      ed.basicBusy = false;
      if (profileEditor === ed) renderProfileEditor();
    }
  }

  function peRulesArray() {
    const ed = profileEditor;
    if (ed.view === 'subrules') {
      return peIsObj(ed.draft) && Array.isArray(ed.draft[ed.subKey]) ? ed.draft[ed.subKey] : null;
    }
    return Array.isArray(ed.draft) ? ed.draft : null;
  }

  function peClick(ev) {
    const ed = profileEditor;
    if (!ed) return;
    const target = ev.target;
    const btn = target.closest ? target.closest('[data-pe-act]') : null;
    if (!btn) {
      const row = target.closest ? target.closest('[data-pe-row]') : null;
      if (!row) return;
      const kind = row.dataset.peRow;
      if (kind === 'entry') {
        ed.entryIndex = Number(row.dataset.index);
        ed.entryKey = null;
        ed.fieldQuery = '';
        ed.view = 'entry';
        renderProfileEditor();
      } else if (kind === 'map-entry') {
        const key = row.dataset.key;
        if (peMeta(ed.sectionKey).kind === 'maprules') {
          ed.subKey = key;
          ed.entryKeyText = key;
          ed.query = '';
          ed.ruleAdd = '';
          ed.ruleEditIndex = null;
          ed.view = 'subrules';
        } else {
          ed.entryKey = key;
          ed.entryKeyText = key;
          ed.entryIndex = null;
          ed.fieldQuery = '';
          ed.view = 'entry';
        }
        renderProfileEditor();
      } else if (kind === 'rule') {
        const arr = peRulesArray();
        const idx = Number(row.dataset.index);
        if (arr && arr[idx] != null) {
          ed.ruleEditIndex = idx;
          ed.ruleEditText = String(arr[idx]);
          ed.ruleEditForm = peRuleTypes().length ? peParseRule(arr[idx]) : null;
          peRefreshListResults();
        }
      }
      return;
    }
    if (btn.disabled) return;
    const act = btn.dataset.peAct;
    const path = btn.dataset.pePath ? JSON.parse(btn.dataset.pePath) : null;
    const index = btn.dataset.index != null ? Number(btn.dataset.index) : null;
    const meta = peMeta(ed.sectionKey);

    if (act === 'reload') { loadProfileStructure(); return; }
    if (act === 'save-basic') { peSaveBasic(); return; }
    if (act === 'open-section') { peOpenSection(btn.dataset.key); return; }
    if (act === 'back-list') { peBackToList(); return; }
    if (act === 'back-section') {
      ed.view = 'section';
      ed.entryIndex = null;
      ed.entryKey = null;
      ed.subKey = null;
      ed.query = '';
      ed.ruleEditIndex = null;
      renderProfileEditor();
      return;
    }
    if (act === 'save-section') { peSaveSection(); return; }
    if (act === 'undo') { peUndo(); return; }
    if (act === 'jump-yaml') { openEditModal(ed.name, { returnToEditor: true }); return; }
    if (act === 'jump-host') {
      openHomeHostModal(() => reopenProfileEditor(true));
      return;
    }
    if (act === 'jump-resources') {
      if (profileEditorDirty() && !confirm('有未保存的修改，离开将丢弃，确定离开？')) return;
      const name = ed.name;
      profileEditor = null;
      closeModal(true);
      openResources(name);
      return;
    }
    if (act === 'delete-section') {
      const text = meta.key === 'global'
        ? '保存后将删除原文全部非分区顶层键（mode、端口、tun/profile/hosts 等），分区键不受影响。'
        : '保存后将从订阅原文删除 ' + meta.key + ' 整区。';
      if (!confirm('删除「' + meta.title + '」整区？\n' + text)) return;
      ed.draft = null;
      renderProfileEditor();
      return;
    }
    if (act === 'add-section') {
      ed.draft = meta.kind === 'list' || meta.kind === 'rules' ? [] : {};
      peRegisterOrigNames();
      renderProfileEditor();
      return;
    }
    if (act === 'restore-section') {
      ed.draft = peClone(JSON.parse(ed.initialJson));
      peRegisterOrigNames();
      renderProfileEditor();
      return;
    }
    // 字段目录操作
    if (act === 'cat-retry') { loadFieldCatalog(true); return; }
    if (act === 'cat-set') {
      let v = null;
      try { v = JSON.parse(btn.dataset.peDefault || 'null'); } catch (e) { v = ''; }
      peSetAt(path, v);
      renderProfileEditor();
      return;
    }
    if (act === 'cat-clear') {
      const parent = peGetAt(ed.draft, path.slice(0, -1));
      if (peIsObj(parent)) delete parent[path[path.length - 1]];
      renderProfileEditor();
      return;
    }
    if (act === 'cat-bool3') {
      const parent = peGetAt(ed.draft, path.slice(0, -1));
      if (btn.dataset.value === 'unset') {
        if (peIsObj(parent)) delete parent[path[path.length - 1]];
      } else {
        peSetAt(path, btn.dataset.value === 'true');
      }
      renderProfileEditor();
      return;
    }
    if (act === 'cat-list-add') {
      const arr = peGetAt(ed.draft, path);
      if (Array.isArray(arr)) arr.push(btn.dataset.kind === 'number' ? 0 : '');
      renderProfileEditor();
      return;
    }
    if (act === 'cat-map-add') {
      const pk = pePathKey(path);
      const key = ((ed.mapNewKey && ed.mapNewKey[pk]) || '').trim();
      if (!key) { toast('先填键名'); return; }
      const obj = peGetAt(ed.draft, path);
      if (!peIsObj(obj)) return;
      if (key in obj) { toast('键「' + key + '」已存在'); return; }
      let v = '';
      try { v = JSON.parse(btn.dataset.peDefault || '""'); } catch (e) { v = ''; }
      obj[key] = v;
      ed.mapNewKey[pk] = '';
      renderProfileEditor();
      return;
    }
    if (act === 'cat-map-rename') {
      const obj = peGetAt(ed.draft, path);
      const oldKey = btn.dataset.key;
      const wrap = btn.closest ? btn.closest('.pe-map-entry') : null;
      const input = wrap ? wrap.querySelector('[data-pe-maprename]') : null;
      const newKey = input ? input.value.trim() : '';
      if (!peIsObj(obj) || !newKey || newKey === oldKey) return;
      if (newKey in obj) { toast('键「' + newKey + '」已存在'); return; }
      const rebuilt = {};
      Object.keys(obj).forEach((k) => { rebuilt[k === oldKey ? newKey : k] = obj[k]; });
      peSetAt(path, rebuilt);
      renderProfileEditor();
      return;
    }
    if (act === 'cat-payload-add') {
      const arr = peGetAt(ed.draft, path);
      if (!Array.isArray(arr)) return;
      const pk = pePathKey(path);
      const protoKeys = Object.keys(peProxyProtocols());
      const proto = (ed.payloadProto && ed.payloadProto[pk]) || protoKeys[0] || '';
      if (!proto) { toast('目录里没有协议可选'); return; }
      let n = arr.length + 1;
      let name = '节点' + n;
      while (arr.some((it) => peIsObj(it) && String(it.name || '') === name)) {
        n += 1;
        name = '节点' + n;
      }
      arr.push({ name: name, type: proto });
      renderProfileEditor();
      return;
    }
    if (act === 'cat-payload-del') {
      const arr = peGetAt(ed.draft, path);
      if (Array.isArray(arr) && index != null) arr.splice(index, 1);
      renderProfileEditor();
      return;
    }
    if (act === 'rule-opt') {
      const form = btn.dataset.mode === 'edit' ? ed.ruleEditForm : peEnsureRuleForm();
      if (!form) return;
      form.options = form.options || [];
      const v = btn.dataset.value;
      const at = form.options.indexOf(v);
      if (at >= 0) form.options.splice(at, 1);
      else form.options.push(v);
      if (btn.dataset.mode === 'edit') peRefreshListResults();
      else renderProfileEditor();
      return;
    }
    // 通用字段操作
    if (act === 'toggle') {
      const cur = peGetAt(ed.draft, path);
      peSetAt(path, !cur);
      btn.classList.toggle('on', !cur);
      btn.setAttribute('aria-checked', String(!cur));
      peUpdateDirtyUi();
      return;
    }
    if (act === 'del-key') {
      const parent = peGetAt(ed.draft, path.slice(0, -1));
      if (peIsObj(parent)) delete parent[path[path.length - 1]];
      renderProfileEditor();
      return;
    }
    if (act === 'add-common') {
      const obj = peGetAt(ed.draft, path);
      if (peIsObj(obj)) obj[btn.dataset.key] = peDefaultValueForKey(btn.dataset.key, path);
      renderProfileEditor();
      return;
    }
    if (act === 'newkey-type') {
      const pk = pePathKey(path);
      const nk = ed.newKey[pk] || (ed.newKey[pk] = { text: '', type: '文本' });
      nk.type = btn.dataset.type;
      $$('[data-pe-act="newkey-type"]').forEach((b) => {
        if (b.dataset.pePath === btn.dataset.pePath) b.classList.toggle('on', b === btn);
      });
      return;
    }
    if (act === 'add-key') {
      const pk = pePathKey(path);
      const nk = ed.newKey[pk] || { text: '', type: '文本' };
      const key = nk.text.trim();
      if (!key) { toast('先填键名'); return; }
      const obj = peGetAt(ed.draft, path);
      if (!peIsObj(obj)) return;
      if (key in obj) { toast('字段「' + key + '」已存在'); return; }
      obj[key] = nk.type === '数字' ? 0 : nk.type === '开关' ? false
        : nk.type === '字符串列表' ? [] : nk.type === '对象' ? {} : '';
      nk.text = '';
      renderProfileEditor();
      return;
    }
    if (act === 'null-text') { peSetAt(path, ''); renderProfileEditor(); return; }
    if (act === 'null-obj') { peSetAt(path, {}); renderProfileEditor(); return; }
    if (act === 'del-str' || act === 'del-item') {
      const arr = peGetAt(ed.draft, path);
      if (Array.isArray(arr)) arr.splice(index, 1);
      if (act === 'del-str') {
        const box = btn.closest('[data-pe-strlist]');
        const results = box && box.querySelector('[data-pe-strlist-results]');
        if (results && Array.isArray(arr)) results.innerHTML = peStrListResults(arr, path);
        peUpdateDirtyUi();
      } else {
        renderProfileEditor();
      }
      return;
    }
    if (act === 'add-str') {
      const pk = pePathKey(path);
      const v = (ed.addItem[pk] || '').trim();
      if (!v) { toast('先填要新增的内容'); return; }
      const arr = peGetAt(ed.draft, path);
      if (!Array.isArray(arr)) return;
      if (arr.includes(v)) { toast('已存在「' + v + '」'); return; }
      arr.push(v);
      ed.addItem[pk] = '';
      const box = btn.closest('[data-pe-strlist]');
      if (box) {
        const input = box.querySelector('[data-pe-additem]');
        if (input) input.value = '';
        const results = box.querySelector('[data-pe-strlist-results]');
        if (results) results.innerHTML = peStrListResults(arr, path);
      }
      peUpdateDirtyUi();
      return;
    }
    if (act === 'add-item-obj' || act === 'add-item-text') {
      const arr = peGetAt(ed.draft, path);
      if (Array.isArray(arr)) arr.push(act === 'add-item-obj' ? {} : '');
      renderProfileEditor();
      return;
    }
    // 条目新增 / 改名
    if (act === 'add-open') {
      ed.addOpen = true;
      ed.addTypeCustom = false;
      const options = peAddTypeOptions(meta);
      if (options.length) ed.addType = options[0].value;
      renderProfileEditor();
      return;
    }
    if (act === 'add-cancel') { ed.addOpen = false; renderProfileEditor(); return; }
    if (act === 'add-confirm') {
      const name = ed.addName.trim();
      const type = ed.addType.trim();
      if (meta.kind === 'list') {
        if (!name || !type) { toast('名称和类型都要填'); return; }
        if (!Array.isArray(ed.draft)) return;
        if (ed.draft.some((o) => peIsObj(o) && String(o.name || '') === name)) {
          toast('已存在同名条目「' + name + '」');
          return;
        }
        ed.draft.push({ name: name, type: type });
        ed.addOpen = false;
        ed.addName = '';
        ed.addType = '';
        ed.entryIndex = ed.draft.length - 1;
        ed.entryKey = null;
        ed.view = 'entry';
        renderProfileEditor();
      } else {
        if (!name) { toast('条目名称不能为空'); return; }
        if (!peIsObj(ed.draft)) return;
        if (name in ed.draft) { toast('已存在同名条目「' + name + '」'); return; }
        if (meta.kind === 'maprules') {
          ed.draft[name] = [];
          ed.addOpen = false;
          ed.addName = '';
          ed.addType = '';
          ed.subKey = name;
          ed.entryKeyText = name;
          ed.query = '';
          ed.ruleAdd = '';
          ed.view = 'subrules';
        } else {
          if (!type) { toast('类型 type 要填'); return; }
          ed.draft[name] = { type: type };
          ed.addOpen = false;
          ed.addName = '';
          ed.addType = '';
          ed.entryKey = name;
          ed.entryKeyText = name;
          ed.entryIndex = null;
          ed.view = 'entry';
        }
        renderProfileEditor();
      }
      return;
    }
    if (act === 'rename-entry') {
      const newKey = ed.entryKeyText.trim();
      const oldKey = ed.view === 'subrules' ? ed.subKey : ed.entryKey;
      if (!newKey || newKey === oldKey || !peIsObj(ed.draft)) return;
      if (newKey in ed.draft) { toast('已存在同名条目「' + newKey + '」'); return; }
      const rebuilt = {};
      Object.keys(ed.draft).forEach((k) => { rebuilt[k === oldKey ? newKey : k] = ed.draft[k]; });
      ed.draft = rebuilt;
      if (ed.view === 'subrules') ed.subKey = newKey;
      else ed.entryKey = newKey;
      renderProfileEditor();
      return;
    }
    // 条目排序 / 删除
    if (act === 'entry-up' || act === 'entry-down' || act === 'entry-del') {
      const arr = Array.isArray(ed.draft) ? ed.draft : null;
      if (!arr || index == null || !arr[index]) return;
      if (act === 'entry-del') {
        const obj = arr[index];
        const name = peIsObj(obj) ? String(obj.name || '') : '';
        if (!confirm('确定从草稿删除「' + (name || '条目 ' + (index + 1)) + '」吗？保存后生效，引用它的代理组/规则会在保存校验时提示。')) return;
        arr.splice(index, 1);
      } else {
        const j = act === 'entry-up' ? index - 1 : index + 1;
        if (j < 0 || j >= arr.length) return;
        const tmp = arr[j];
        arr[j] = arr[index];
        arr[index] = tmp;
      }
      peRefreshListResults();
      return;
    }
    if (act === 'map-up' || act === 'map-down' || act === 'map-del') {
      if (!peIsObj(ed.draft) || index == null) return;
      const keys = Object.keys(ed.draft);
      const key = keys[index];
      if (key == null) return;
      if (act === 'map-del') {
        const syncNote = meta.key === 'proxy-providers' && peIsSyncedProvider(key, ed.draft[key])
          ? '\n此条目同步自订阅链接，保存后将同时清空基本信息的订阅链接。' : '';
        if (!confirm('确定从草稿删除「' + key + '」吗？保存后生效，引用它的代理组/规则会在保存校验时提示。' + syncNote)) return;
        delete ed.draft[key];
      } else {
        const j = act === 'map-up' ? index - 1 : index + 1;
        if (j < 0 || j >= keys.length) return;
        const tmp = keys[j];
        keys[j] = keys[index];
        keys[index] = tmp;
        const rebuilt = {};
        keys.forEach((k) => { rebuilt[k] = ed.draft[k]; });
        ed.draft = rebuilt;
      }
      peRefreshListResults();
      return;
    }
    // 规则增删改排序
    if (act === 'rule-add-top' || act === 'rule-add-end') {
      const arr = peRulesArray();
      let v = ed.ruleAdd.trim();
      if (peRuleTypes().length) {
        const form = peEnsureRuleForm();
        const err = peRuleFormError(form);
        if (err) { toast(err); return; }
        v = peBuildRule(form);
      }
      if (!arr || !v) { if (!v) toast('先填规则'); return; }
      if (act === 'rule-add-top') arr.unshift(v);
      else arr.push(v);
      ed.ruleAdd = '';
      const input = document.querySelector('[data-pe-ruleadd]');
      if (input) input.value = '';
      peRefreshListResults();
      return;
    }
    if (act === 'rule-edit-cancel') {
      ed.ruleEditIndex = null;
      ed.ruleEditForm = null;
      peRefreshListResults();
      return;
    }
    if (act === 'rule-edit-ok') {
      const arr = peRulesArray();
      let v = ed.ruleEditText.trim();
      if (ed.ruleEditForm && peRuleTypes().length) {
        const err = peRuleFormError(ed.ruleEditForm);
        if (err) { toast(err); return; }
        v = peBuildRule(ed.ruleEditForm);
      }
      if (!arr || index == null || !v) { if (!v) toast('规则不能为空'); return; }
      arr[index] = v;
      ed.ruleEditIndex = null;
      ed.ruleEditForm = null;
      peRefreshListResults();
      return;
    }
    if (act === 'rule-up' || act === 'rule-down' || act === 'rule-del') {
      const arr = peRulesArray();
      if (!arr || index == null || arr[index] == null) return;
      if (act === 'rule-del') {
        if (!confirm('确定从草稿删除这条规则吗？\n' + arr[index])) return;
        arr.splice(index, 1);
        if (ed.ruleEditIndex === index) ed.ruleEditIndex = null;
      } else {
        const j = act === 'rule-up' ? index - 1 : index + 1;
        if (j < 0 || j >= arr.length) return;
        const tmp = arr[j];
        arr[j] = arr[index];
        arr[index] = tmp;
      }
      peRefreshListResults();
      return;
    }
  }

  function peInput(ev) {
    const ed = profileEditor;
    if (!ed) return;
    const target = ev.target;
    if (!target.closest) return;
    const basic = target.closest('[data-pe-basic]');
    if (basic) {
      const field = basic.dataset.peBasic;
      ed.basic[field] = field === 'intervalText'
        ? basic.value.replace(/[^\d]/g, '') : basic.value;
      if (field === 'intervalText' && basic.value !== ed.basic[field]) basic.value = ed.basic[field];
      peUpdateDirtyUi();
      return;
    }
    const listSearch = target.closest('[data-pe-listsearch]');
    if (listSearch) {
      ed.query = listSearch.value;
      peRefreshListResults();
      return;
    }
    const strSearch = target.closest('[data-pe-search]');
    if (strSearch) {
      const path = JSON.parse(strSearch.dataset.peSearch);
      ed.listQuery[pePathKey(path)] = strSearch.value;
      const box = strSearch.closest('[data-pe-strlist]');
      const results = box && box.querySelector('[data-pe-strlist-results]');
      const arr = peGetAt(ed.draft, path);
      if (results && Array.isArray(arr)) results.innerHTML = peStrListResults(arr, path);
      return;
    }
    const addItem = target.closest('[data-pe-additem]');
    if (addItem) {
      ed.addItem[addItem.dataset.peAdditem] = addItem.value;
      return;
    }
    const newKey = target.closest('[data-pe-newkey]');
    if (newKey) {
      const pk = newKey.dataset.peNewkey;
      const nk = ed.newKey[pk] || (ed.newKey[pk] = { text: '', type: '文本' });
      nk.text = newKey.value;
      return;
    }
    const addForm = target.closest('[data-pe-addform]');
    if (addForm) {
      if (addForm.dataset.peAddform === 'name') ed.addName = addForm.value;
      else ed.addType = addForm.value;
      return;
    }
    if (target.closest('[data-pe-ruleadd]')) { ed.ruleAdd = target.value; return; }
    if (target.closest('[data-pe-ruleedit]')) { ed.ruleEditText = target.value; return; }
    if (target.closest('[data-pe-entrykey]')) { ed.entryKeyText = target.value; return; }
    const catSelect = target.closest('[data-pe-catselect]');
    if (catSelect) {
      const path = JSON.parse(catSelect.dataset.pePath);
      if (catSelect.value === '__pe_unset__') {
        const parent = peGetAt(ed.draft, path.slice(0, -1));
        if (peIsObj(parent)) delete parent[path[path.length - 1]];
      } else {
        let v = catSelect.value;
        try { v = JSON.parse(catSelect.value); } catch (e) { /* 原始字符串 */ }
        peSetAt(path, v);
      }
      renderProfileEditor();
      return;
    }
    const fieldSearch = target.closest('[data-pe-fieldsearch]');
    if (fieldSearch) {
      ed.fieldQuery = fieldSearch.value;
      const box = document.querySelector('[data-pe-catbody]');
      if (box && ed._catFormRender) box.innerHTML = ed._catFormRender();
      return;
    }
    const mapNewKey = target.closest('[data-pe-mapnewkey]');
    if (mapNewKey) {
      if (!ed.mapNewKey) ed.mapNewKey = {};
      ed.mapNewKey[mapNewKey.dataset.peMapnewkey] = mapNewKey.value;
      return;
    }
    const payloadProto = target.closest('[data-pe-payload-proto]');
    if (payloadProto) {
      if (!ed.payloadProto) ed.payloadProto = {};
      ed.payloadProto[payloadProto.dataset.pePayloadProto] = payloadProto.value;
      return;
    }
    const addTypeSelect = target.closest('[data-pe-addtype-select]');
    if (addTypeSelect) {
      if (addTypeSelect.value === '__pe_custom__') {
        ed.addTypeCustom = true;
        ed.addType = '';
      } else {
        ed.addTypeCustom = false;
        ed.addType = addTypeSelect.value;
      }
      renderProfileEditor();
      return;
    }
    const ruleFormInput = target.closest('[data-pe-ruleform]');
    if (ruleFormInput) {
      const mode = ruleFormInput.dataset.mode;
      const form = mode === 'edit' ? ed.ruleEditForm : peEnsureRuleForm();
      if (!form) return;
      const field = ruleFormInput.dataset.peRuleform;
      form[field] = ruleFormInput.value;
      if (field === 'type') {
        const m = peRuleTypeMeta(form.type);
        if (m && !m.needsValue) form.value = '';
        if (mode === 'edit') peRefreshListResults();
        else renderProfileEditor();
      } else {
        const preview = document.querySelector('[data-pe-rulepreview="' + mode + '"]');
        if (preview) preview.textContent = peBuildRule(form) || '（填完类型/匹配值/目标后预览）';
      }
      return;
    }
    const input = target.closest('[data-pe-input]');
    if (!input) return;
    const path = JSON.parse(input.dataset.pePath);
    if (input.dataset.peInput === 'number') {
      const raw = input.value.trim();
      const num = Number(raw);
      const errBox = document.querySelector('[data-pe-numerr="' + String(input.dataset.pePath).replace(/"/g, '\\"') + '"]');
      if (raw !== '' && Number.isFinite(num)) {
        peSetAt(path, num);
        input.classList.remove('invalid');
        if (errBox) errBox.hidden = true;
      } else {
        // 无效数字不写草稿（同原生），原值保留并提示
        input.classList.add('invalid');
        if (errBox) {
          errBox.hidden = false;
          errBox.textContent = '不是有效数字，未写入草稿（原值 ' + peGetAt(ed.draft, path) + '）';
        }
      }
    } else {
      peSetAt(path, input.value);
    }
    peUpdateDirtyUi();
  }

  function openProfileEditModal(index) {
    const list = state.profiles && state.profiles.profiles ? state.profiles.profiles : [];
    const p = list[index];
    if (!p) return;
    profileEditor = {
      name: p.name,
      basic: {
        name: p.name || '',
        url: p.source_url || '',
        ua: p.user_agent || '',
        intervalText: p.update_interval_min > 0 ? String(p.update_interval_min) : '',
      },
      saved: {
        name: p.name || '',
        url: p.source_url || '',
        ua: p.user_agent || '',
        interval: p.update_interval_min || 0,
      },
      basicBusy: false,
      structure: null,
      structureError: '',
      structureBusy: false,
      view: 'list',
      sectionKey: '',
      draft: undefined,
      initialJson: '',
      initialWasNull: false,
      entryIndex: null,
      entryKey: null,
      entryKeyText: '',
      subKey: null,
      query: '',
      fieldQuery: '',
      addOpen: false,
      addName: '',
      addType: '',
      addTypeCustom: false,
      ruleAdd: '',
      ruleForm: null,
      ruleEditIndex: null,
      ruleEditText: '',
      ruleEditForm: null,
      mapNewKey: {},
      payloadProto: {},
      errors: [],
      notice: null,
      saveBusy: false,
      undoBusy: false,
      origNames: new WeakMap(),
      listQuery: {},
      addItem: {},
      newKey: {},
    };
    openModal('编辑订阅', '');
    renderProfileEditor();
    loadProfileStructure();
    loadFieldCatalog();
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
    let html = '<div class="tool-list">' + rows.map((r) =>
      '<div class="rule-item"><span class="rule-type">' + esc(r[0]) + '</span>' +
      '<span class="rule-payload">' + esc(r[1] == null ? '—' : r[1]) + '</span></div>').join('');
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
        row('perapp', '分应用代理', '全部 / 仅选中走 / 选中不走，重启后生效', 'providers') +
        row('options', '选项', '跳过证书验证、阻止 QUIC、HTTP/2', 'config') +
        row('cores', '内核管理', 'Dance RS / 导入 / 切换内核', 'tools') +
      '</div>' +
      '<div class="bb-sec-title">常规</div>' +
      '<div class="bb-card bb-tool-group">' +
        row('general', '常规', '自启动、自动运行、按需运行与后台', 'gear') +
        row('tunstack', 'TUN 栈', 'mips / system / mixed，接管方式为 TUN 时生效', 'tune') +
        row('theme', '主题', '背景图、透明度、深浅色', 'moon') +
        row('about', '关于', '版本与免责声明', 'info') +
      '</div>' +
    '</div>';
    renderToolsBody();
  }

  function renderToolsBody() {
    const box = el('toolsBody');
    if (!box) return;
    if (state.toolsTab === 'cores') {
      box.innerHTML = '<div id="corePanel"><div class="empty">正在读取…</div></div>';
      openCoreModal();
      return;
    }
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
      loadLogs(false);
      const btn = el('clearLogView');
      if (btn) btn.addEventListener('click', () => { state.logs = []; renderLogs(); });
    } else if (state.toolsTab === 'unicom') {
      renderUnicom(box);
    } else if (state.toolsTab === 'params') {
      renderParams(box);
    } else if (false) {
    } else if (state.toolsTab === 'perapp') {
      renderPerApp(box);
    } else if (state.toolsTab === 'options') {
      renderOptions(box);
    } else if (state.toolsTab === 'general') {
      renderGeneral(box);
    } else if (state.toolsTab === 'tunstack') {
      renderTunStackType(box);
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
      '<img class="about-avatar" src="data:image/png;base64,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" alt="Mihomo Proxy">' +
      '<h2 class="about-name">Mihomo Proxy</h2>' +
      '<div class="about-pills"><span class="pill blue">' + esc(ov.version || '—') + '</span>' +
      '<span class="pill">专属客户端</span></div>' +
      '<p class="about-desc">基于 Dance RS 内核的代理客户端，简单易用，开源无广告。</p>' +
      '<button class="btn about-update" id="aboutUpdateBtn">↻ 检查更新</button>' +
      '<div class="card-note" id="aboutUpdateNote"></div>' +
      '</section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">免责声明</h2></div>' +
      '<div class="about-text">' +
      '<p>本软件仅为本地代理内核的图形控制工具，本身不提供任何代理节点、订阅或网络服务，节点与订阅由用户自行添加和管理。项目开源，源码与更新见 GitHub：chinalfg/MihomoProxy。</p>' +
      '<p>1. 本软件按「现状」提供，不作任何明示或暗示的担保，包括但不限于适销性、特定用途适用性及不侵权担保。</p>' +
      '<p>2. 使用本软件所产生的全部风险由使用者自行承担。因使用或无法使用本软件导致的任何直接或间接损失（包括数据丢失、网络中断、账号或服务受限等），作者不承担责任。</p>' +
      '<p>3. 使用者应遵守所在国家和地区的法律法规，不得将本软件用于任何违法用途。因使用者行为产生的法律责任由使用者自行承担，与作者无关。</p>' +
      '<p>4. 本软件内置的第三方组件（Dance RS 内核等）遵循其各自的开源许可证，相关权利归原作者所有。</p>' +
      '<p>5. 作者保留随时修改、更新或停止维护本软件的权利，恕不另行通知。继续使用即视为接受本声明。</p>' +
      '</div></section></div>';
    const btn = el('aboutUpdateBtn');
    if (btn) btn.addEventListener('click', async () => {
      const note = el('aboutUpdateNote');
      btn.disabled = true;
      if (note) note.textContent = '正在检查…';
      try {
        const res = await fetchTimeout('https://api.github.com/repos/chinalfg/MihomoProxy/releases/latest', null, 15000);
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
      [svg('doc'), '接管方式', state.tunStack ? takeoverLabel(state.tunStack) : (tun.stack || '—'), 'tun-stack'],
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
      '<span class="bb-param-val">' + esc(String(state.delayTimeout || 5000)) + ' ms ›</span></div>';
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
      html += '<div class="card-note" style="margin-top:0">' + esc(
        ks.dns_source === 'app' ? '当前生效：App DNS 设置（覆盖配置）。点「跟随配置」切回订阅配置；表单保存 DNS 也会自动切回。'
        : ks.dns_source === 'override' ? '当前生效：覆写 DNS（盖住订阅配置）。在此保存改用 App DNS 设置；跟随订阅需先关覆写 dns 段。'
        : '当前生效：跟随配置（订阅 dns 段原样生效）。在此保存将改用 App DNS 设置覆盖配置。') +
        (ks.dns_enable_forced ? '配置 enable:false 已被 TUN 强制开启。' : '') + '</div>' +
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
      html += '<div class="card-note" style="margin-top:0">对 IP 直连的连接嗅探域名。' + esc(
        ks.sniffer_source === 'app' ? '当前生效：App 嗅探设置。点「跟随配置」切回；表单保存嗅探也会自动切回。'
        : ks.sniffer_source === 'override' ? '当前生效：覆写嗅探（盖住订阅配置）。'
        : '当前生效：跟随配置（订阅 sniffer 段原样生效）。') + '</div>' +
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
        payload = {
          dns_enable: chk('#ksDnsEnable'),
          dns_mode: q('#ksDnsMode').value,
          fake_ip_range: q('#ksRange4').value.trim(),
          fake_ip_range6: q('#ksRange6').value.trim(),
          nameserver: lines('#ksNS'),
          fallback: lines('#ksFB'),
          fake_ip_filter: lines('#ksFilter'),
          respect_rules: chk('#ksRespect'),
          nameserver_policy: policy,
        };
      } else {
        payload = {
          sniffer_enable: chk('#ksSnEnable'),
          sniffer_override: chk('#ksSnOverride'),
          sniff_tls: chk('#ksSnTls'),
          sniff_http: chk('#ksSnHttp'),
          sniff_quic: chk('#ksSnQuic'),
        };
      }
      saveBtn.disabled = true;
      saveBtn.textContent = '保存中…';
      try {
        const res = await api('/api/kernel-settings', { method: 'PUT', body: JSON.stringify(payload) });
        state.kernelSettings = Object.assign({}, state.kernelSettings, payload);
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
        const res = await api('/api/kernel-settings', { method: 'PUT', body: JSON.stringify(kind === 'dns' ? { dns_configured: false } : { sniffer_configured: false }) });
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
    const ov = state.unicomOverlay || { enabled: false, template: '时: t2\\n剩: g1\\n耗: c\\n免: f', interval_min: 5 };
    const hasBridge = typeof window.OverlayBridge !== 'undefined' && window.OverlayBridge;
    const running = hasBridge ? !!window.OverlayBridge.running() : false;
    const show = hasBridge ? running : !!ov.enabled;
    const carrierName = state.carrierTab === 'telecom' ? '电信' : '联通';
    let html = '<section class="card uc-overlay"><div class="card-head">' +
      '<h2 class="card-title">流量通知（' + carrierName + '）</h2>' +
      '<span class="pill ' + (show ? 'green' : '') + '" id="ovPill">' + (show ? '运行中' : '未启动') + '</span></div>' +
      '<div class="card-note">显示哪张卡跟随流量页的联通/电信切换，当前：' + carrierName + '。</div>';
    html += '<div class="uc-ov-grid">' +
      '<div class="field"><label class="field-label">查询间隔（分钟）</label>' +
      '<input class="input" id="ovInterval" type="number" step="1" min="1" max="1440" value="' + esc(ov.interval_min != null ? ov.interval_min : 5) + '"></div>' +
      '</div>' +
      '<div class="field"><label class="field-label">显示内容模板</label>' +
      '<textarea class="input uc-ov-tpl" id="ovTpl" rows="3" spellcheck="false">' + esc(ov.template) + '</textarea>' +
      '<div class="card-note">联通电信同一套占位符，选联通显示联通、选电信显示电信：<code>卡名</code>运营商 <code>t1</code>日期 <code>t2</code>时间 <code>g1</code>通用剩余 <code>g2</code>通用总量 <code>c</code>通用已用 <code>f</code>定向已用 <code>f2</code>定向总量 <code>m</code>余额 <code>p</code>套餐名；<code>\\n</code> 换行。</div></div>';
    html += '<div class="row gap-10">' +
      '<button class="btn sm" id="ovSave">保存</button>' +
      '<button class="btn sm primary" id="ovToggle">' + (show ? '停止' : '启动') + '</button>' +
      '</div>' +
      '<div class="card-note">通知栏只这一条「流量通知」：VPN 运行时停止按钮也在这条上，不再另出「运行中」通知。流量内容横排一行显示。查询仍走本机 Go 后端，不会额外上传凭据。</div>' +
      '</section>';
    return html;
  }

  function carrierToggleHtml() {
    const cur = state.carrierTab === 'telecom' ? 'telecom' : 'unicom';
    return '<select class="btn sm" id="carrierToggle" title="切换运营商" style="appearance:auto">' +
      '<option value="unicom"' + (cur === 'unicom' ? ' selected' : '') + '>联通</option>' +
      '<option value="telecom"' + (cur === 'telecom' ? ' selected' : '') + '>电信</option></select>';
  }
  function bindCarrierToggle() {
    const b = el('carrierToggle');
    if (b) b.addEventListener('change', () => {
      state.carrierTab = b.value === 'telecom' ? 'telecom' : 'unicom';
      localStorage.setItem('mihomo-carrier', state.carrierTab);
      // 运营商两壳共享：overlay.carrier 为准，同时同步 ui-prefs.carrier
      saveUiPrefs({ carrier: state.carrierTab });
      // 流量通知显示哪张卡跟随切换（与原生版一致），失败不挡页面切换
      api('/api/unicom/overlay', { method: 'PUT', body: JSON.stringify({ carrier: state.carrierTab }) })
        .then((r) => { state.unicomOverlay = r; }).catch(() => {});
      render();
    });
  }
  function renderTelecom(box) {
    const d = state.telecom;
    if (!d) {
      box.innerHTML = '<div class="empty">正在读取…</div>';
      loadTelecom();
      return;
    }
    const cur = d.current || null;
    const queried = ucTime(d.queried_at);
    let html = '<div class="stack">' +
      '<section class="card"><div class="card-head uc-head">' +
        '<div class="uc-head-main"><h2 class="card-title">电信流量监控</h2>' +
        '<div class="card-note" style="margin-top:2px">' + (queried ? '上次查询 ' + esc(queried) : '尚未查询') + '</div></div>' +
        '<div class="row gap-10">' + carrierToggleHtml() +
          '<button class="btn sm primary" id="tcQuery">查询</button>' +
          '<button class="btn sm" id="tcReset">重置</button>' +
        '</div></div>' +
      (d.error ? '<div class="uc-err">' + esc(d.error) + '</div>' : '') +
      '</section>';
    const genSub = cur && cur.general_total > 0
      ? '总量 ' + ucFmt(cur.general_total) + ' · 剩余 ' + ucFmt(Math.max(0, cur.general_total - cur.general_used)) : '';
    const freeSub = cur && cur.free_total > 0
      ? '总量 ' + ucFmt(cur.free_total) + ' · 剩余 ' + ucFmt(Math.max(0, cur.free_total - cur.free_used)) : '';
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
      (d.voice_total ? '<div class="uc-balance">语音：已用 ' + esc(d.voice_used) + ' / ' + esc(d.voice_total) + ' 分钟</div>' : '') +
      '</section>';
    html += '<section class="card"><div class="card-head" id="tcCredToggle" style="cursor:pointer"><h2 class="card-title">电信账号</h2>' +
      '<span class="pill ' + (d.configured ? 'green' : '') + '">' + (d.configured ? '已配置' : '未配置') + '</span><span class="acc-caret">' + (state.tcCredOpen ? '▾' : '▸') + '</span></div>' +
      (state.tcCredOpen ? '' : '<div style="display:none">') +
      '<div class="card-note">填写电信手机号与服务密码（6 位数字，网上营业厅查询密码），仅保存在本机，直接向中国电信官方接口登录查询，不经第三方。</div>' +
      '<div class="field"><label class="field-label">手机号' + (d.phone ? '（当前 ' + esc(d.phone) + '）' : '') + '</label>' +
      '<input class="input" id="tcPhone" inputmode="numeric" maxlength="11" placeholder="11 位电信手机号" autocomplete="off"></div>' +
      '<div class="field"><label class="field-label">服务密码' + (d.configured ? '（已保存，留空不修改）' : '') + '</label>' +
      '<input class="input" id="tcPassword" type="password" inputmode="numeric" maxlength="6" placeholder="6 位服务密码" autocomplete="off"></div>' +
      '<div class="row gap-10"><button class="btn primary" id="tcSave">保存并查询</button></div>' +
      '<div class="card-note" style="margin-top:14px">服务密码登录报「设备未信任」时用短信登录：先点「发送验证码」（自动过滑块），收到短信后填验证码登录。</div>' +
      '<div class="field"><label class="field-label">短信验证码</label>' +
      '<div class="uc-appid-row"><input class="input" id="tcCode" inputmode="numeric" maxlength="6" placeholder="6 位验证码" autocomplete="off">' +
      '<button class="btn sm" id="tcSendSms">发送验证码</button></div></div>' +
      '<div class="row gap-10"><button class="btn primary" id="tcSmsLogin">短信登录并查询</button></div>' +
      '</section>' + (state.tcCredOpen ? '' : '</div>') +
      '<button id="ucFab" title="流量通知设置" style="position:fixed;right:18px;bottom:110px;width:58px;height:58px;border:none;border-radius:18px;background:var(--blue);color:#fff;font-size:26px;box-shadow:0 10px 28px rgba(0,137,123,.38);z-index:60;cursor:pointer;display:grid;place-items:center"><span style="display:block;width:26px;height:26px">' + svg('gear') + '</span></button></div>';
    box.innerHTML = html;
    bindCarrierToggle();
    const tcFab = el('ucFab'); if (tcFab) tcFab.addEventListener('click', () => { openModal('流量通知', overlayCardHtml()); bindOverlayControls(); });
    const tcT = el('tcCredToggle'); if (tcT) tcT.addEventListener('click', () => { state.tcCredOpen = !state.tcCredOpen; render(); });
    const qb = el('tcQuery');
    if (qb) qb.addEventListener('click', () => runTelecomQuery(qb));
    const rb = el('tcReset');
    if (rb) rb.addEventListener('click', async () => {
      try { state.telecom = await api('/api/telecom/reset', { method: 'POST' }); } catch (e) { toast(e.message); }
      render();
    });
    const sendBtn = el('tcSendSms');
    if (sendBtn) sendBtn.addEventListener('click', async () => {
      sendBtn.disabled = true; sendBtn.textContent = '发送中…';
      try {
        await api('/api/telecom/sms/send', { method: 'POST', timeoutMs: 90000, body: JSON.stringify({ phone: el('tcPhone').value.trim() }) });
        toast('验证码已发送');
      } catch (e) { toast(e.message); }
      sendBtn.disabled = false; sendBtn.textContent = '发送验证码';
    });
    const smsBtn = el('tcSmsLogin');
    if (smsBtn) smsBtn.addEventListener('click', async () => {
      smsBtn.disabled = true; smsBtn.textContent = '登录中…';
      try {
        state.telecom = await api('/api/telecom/sms/login', { method: 'POST', timeoutMs: 90000, body: JSON.stringify({
          phone: el('tcPhone').value.trim(), code: el('tcCode').value.trim() }) });
        toast('登录并查询完成');
      } catch (e) {
        toast(e.message);
        try { state.telecom = await api('/api/telecom'); } catch (err) {}
      }
      render();
    });
    const sb = el('tcSave');
    if (sb) sb.addEventListener('click', async () => {
      sb.disabled = true;
      try {
        state.telecom = await api('/api/telecom', { method: 'PUT', body: JSON.stringify({
          phone: el('tcPhone').value.trim(), password: el('tcPassword').value.trim() }) });
        await runTelecomQuery(sb);
      } catch (e) { toast(e.message); sb.disabled = false; }
    });
  }
  async function loadTelecom() {
    try { state.telecom = await api('/api/telecom'); }
    catch (e) { state.telecom = { configured: false }; }
    if (state.tab === 'unicom') render();
  }
  async function runTelecomQuery(btn) {
    if (btn) { btn.disabled = true; btn.textContent = '查询中…'; }
    try {
      state.telecom = await api('/api/telecom/query', { method: 'POST' });
      toast('查询完成');
    } catch (e) {
      toast(e.message);
      try { state.telecom = await api('/api/telecom'); } catch (err) {}
    }
    if (state.tab === 'unicom') render();
  }

  function renderUnicom(box) {
    if (state.carrierTab === 'telecom') { renderTelecom(box); return; }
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
        '<div class="row gap-10">' + carrierToggleHtml() +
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

    html += '<section class="card"><div class="card-head" id="ucLoginToggle" style="cursor:pointer"><h2 class="card-title">本地登录</h2>' +
      '<span class="pill ' + (d.configured ? 'green' : '') + '">' + (d.configured ? '已登录' : '未登录') + '</span><span class="acc-caret">' + (state.ucLoginOpen ? '▾' : '▸') + '</span></div>' +
      (state.ucLoginOpen ? '' : '<div style="display:none">') +
      '<div class="card-note">手机号 + 服务密码（或短信验证码）直连联通官方接口登录，凭据只保存在本机，不经任何第三方服务器。AppID 由本机自动生成并固定复用，登录成功后自动填写并保存 AppID 与 token_online，无需手动填写；Cookie 过期后自动刷新。官方要求图形验证时会在这里弹出联通官方验证页，完成验证后自动继续登录。</div>' +
      '<div class="card-note">AppID：' + (d.has_appid ? '已自动填写（' + esc(d.appid) + '）' : '登录后自动生成') +
      ' · token_online：' + (d.has_token ? '已保存（自动填写）' : '登录后自动保存') +
      (d.phone ? ' · 手机号 ' + esc(d.phone) : '') +
      (d.cookie_fresh ? ' · 登录态有效' : (d.has_token ? ' · 下次查询会自动登录' : '')) + '</div>' +
      '<div class="field"><label class="field-label">手机号</label>' +
      '<input class="input" id="ucLoginMobile" inputmode="numeric" maxlength="11" placeholder="11 位联通手机号" autocomplete="off"></div>' +
      '<div class="field"><label class="field-label">服务密码</label>' +
      '<input class="input" id="ucLoginPassword" type="password" placeholder="联通服务密码（不保存）" autocomplete="off"></div>' +
      '<div class="row gap-10"><button class="btn primary" id="ucPwdLogin">服务密码登录并查询</button></div>' +
      '<div class="field"><label class="field-label">短信验证码</label>' +
      '<div class="uc-appid-row"><input class="input" id="ucLoginCode" inputmode="numeric" maxlength="8" placeholder="6 位验证码" autocomplete="off">' +
      '<button class="btn sm" id="ucSmsSend">发送验证码</button></div></div>' +
      '<div class="row gap-10"><button class="btn" id="ucSmsLogin">短信验证码登录并查询</button></div>' +
      (state.ucVerify ?
        '<div style="margin-top:14px"><div class="row gap-10" style="justify-content:space-between;align-items:center">' +
        '<b>联通官方身份验证</b><button class="btn sm" id="ucVerifyCancel">取消验证</button></div>' +
        '<div class="card-note">此区域由中国联通提供，请按页面提示完成图形验证；验证信息直接提交给联通。</div>' +
        '<iframe id="ucVerifyFrame" title="联通官方身份验证" src="' + esc(state.ucVerify.url) + '" ' +
        'sandbox="allow-scripts allow-forms allow-same-origin allow-popups" referrerpolicy="no-referrer" ' +
        'style="width:100%;height:min(65vh,560px);min-height:320px;border:0;border-radius:12px;background:#fff"></iframe></div>' : '') +
      '</section>' + (state.ucLoginOpen ? '' : '</div>');


    html += '<button id="ucFab" title="流量通知设置" style="position:fixed;right:18px;bottom:110px;width:58px;height:58px;border:none;border-radius:18px;background:var(--blue);color:#fff;font-size:26px;box-shadow:0 10px 28px rgba(0,137,123,.38);z-index:60;cursor:pointer;display:grid;place-items:center"><span style="display:block;width:26px;height:26px">' + svg('gear') + '</span></button></div>';
    box.innerHTML = html;

    const ot = el('ucLoginToggle'); if (ot) ot.addEventListener('click', () => { state.ucLoginOpen = !state.ucLoginOpen; render(); });
    const fab = el('ucFab'); if (fab) fab.addEventListener('click', () => { openModal('流量通知', overlayCardHtml()); bindOverlayControls(); });
    bindCarrierToggle();
    const queryBtn = el('ucQuery');
    if (queryBtn) queryBtn.addEventListener('click', () => runUnicomQuery(queryBtn));
    // 联通官方图形/身份验证：后端回 need_verification 时内嵌官方
    // loginRisk 验证页，把完整上下文 postMessage 给它，用户完成验证后
    // 页面回 resultToken，再带 verification_id 重发原请求（不传密码）。
    function ucShowVerify(res, action, mobile, rounds) {
      if (!res || !res.need_verification) return false;
      if (rounds >= 2) { toast('联通仍要求身份验证，请先在「中国联通」App 完成验证再试'); return true; }
      state.ucVerify = Object.assign({}, res.verification, { action: action, mobile: mobile, rounds: rounds + 1 });
      state.ucLoginOpen = true;
      toast('请完成联通官方图形验证');
      render();
      return true;
    }
    async function ucVerifyRetry(resultToken) {
      const v = state.ucVerify;
      if (!v) return;
      state.ucVerify = null;
      const endpoint = v.action === 'send' ? '/api/unicom/login/sms/send'
        : v.action === 'sms' ? '/api/unicom/login/sms' : '/api/unicom/login/password';
      try {
        const res = await api(endpoint, {
          method: 'POST',
          body: JSON.stringify({ mobile: v.mobile, verification_id: v.id, result_token: resultToken }),
        });
        if (ucShowVerify(res, v.action, v.mobile, v.rounds)) return;
        if (v.action === 'send') {
          toast((res && res.message) || '验证码已发送');
        } else {
          state.unicom = res;
          toast('登录成功');
        }
        render();
      } catch (e) {
        toast(e.message);
        render();
      }
    }
    if (!window.__ucVerifyListener) {
      window.__ucVerifyListener = true;
      window.addEventListener('message', (event) => {
        const frame = el('ucVerifyFrame');
        if (!frame || !state.ucVerify) return;
        if (event.origin !== 'https://img.client.10010.com' || event.source !== frame.contentWindow) return;
        const data = event.data;
        if (!data || typeof data !== 'object') return;
        if (data.code === 'myLoad') {
          frame.contentWindow.postMessage(state.ucVerify.context, 'https://img.client.10010.com');
        } else if (data.code === '0001') {
          state.ucVerify = null;
          toast('已取消联通身份验证');
          render();
        } else if (data.code === '0000' && typeof data.resultToken === 'string' && data.resultToken) {
          ucVerifyRetry(data.resultToken);
        }
      });
    }
    const ucVerifyFrame = el('ucVerifyFrame');
    if (ucVerifyFrame && state.ucVerify) {
      ucVerifyFrame.addEventListener('load', () => {
        if (state.ucVerify && ucVerifyFrame.contentWindow) {
          ucVerifyFrame.contentWindow.postMessage(state.ucVerify.context, 'https://img.client.10010.com');
        }
      });
    }
    const ucVerifyCancel = el('ucVerifyCancel');
    if (ucVerifyCancel) ucVerifyCancel.addEventListener('click', () => {
      state.ucVerify = null;
      toast('已取消联通身份验证');
      render();
    });
    const pwdBtn = el('ucPwdLogin');
    if (pwdBtn) pwdBtn.addEventListener('click', async () => {
      const mobile = ((el('ucLoginMobile') || {}).value || '').trim();
      const password = ((el('ucLoginPassword') || {}).value || '').trim();
      if (mobile.length !== 11 || !password) { toast('请填写 11 位手机号和服务密码'); return; }
      pwdBtn.disabled = true;
      pwdBtn.textContent = '登录中…';
      try {
        const res = await api('/api/unicom/login/password', {
          method: 'POST',
          body: JSON.stringify({ mobile: mobile, password: password }),
        });
        if (ucShowVerify(res, 'password', mobile, 0)) return;
        state.unicom = res;
        const inp = el('ucLoginPassword'); if (inp) inp.value = '';
        toast('登录成功');
        render();
      } catch (e) {
        toast(e.message);
        pwdBtn.disabled = false;
        pwdBtn.textContent = '服务密码登录并查询';
      }
    });
    const smsSendBtn = el('ucSmsSend');
    if (smsSendBtn) smsSendBtn.addEventListener('click', async () => {
      const mobile = ((el('ucLoginMobile') || {}).value || '').trim();
      if (mobile.length !== 11) { toast('请先填写 11 位手机号'); return; }
      smsSendBtn.disabled = true;
      smsSendBtn.textContent = '发送中…';
      try {
        const res = await api('/api/unicom/login/sms/send', {
          method: 'POST',
          body: JSON.stringify({ mobile: mobile }),
        });
        if (ucShowVerify(res, 'send', mobile, 0)) return;
        toast((res && res.message) || '验证码已发送');
      } catch (e) {
        toast(e.message);
      } finally {
        smsSendBtn.disabled = false;
        smsSendBtn.textContent = '发送验证码';
      }
    });
    const smsBtn = el('ucSmsLogin');
    if (smsBtn) smsBtn.addEventListener('click', async () => {
      const mobile = ((el('ucLoginMobile') || {}).value || '').trim();
      const code = ((el('ucLoginCode') || {}).value || '').trim();
      if (mobile.length !== 11 || !code) { toast('请填写 11 位手机号和短信验证码'); return; }
      smsBtn.disabled = true;
      smsBtn.textContent = '登录中…';
      try {
        const res = await api('/api/unicom/login/sms', {
          method: 'POST',
          body: JSON.stringify({ mobile: mobile, code: code }),
        });
        if (ucShowVerify(res, 'sms', mobile, 0)) return;
        state.unicom = res;
        const inp = el('ucLoginCode'); if (inp) inp.value = '';
        toast('登录成功');
        render();
      } catch (e) {
        toast(e.message);
        smsBtn.disabled = false;
        smsBtn.textContent = '短信验证码登录并查询';
      }
    });
    const resetBtn = el('ucReset');
    if (resetBtn) resetBtn.addEventListener('click', async () => {
      if (!confirm('重置后「本次 / 首次查询的流量」基准会清空，确定吗？')) return;
      try {
        state.unicom = await api('/api/unicom/reset', { method: 'POST' });
        render();
        toast('已重置流量基准');
      } catch (e) { toast(e.message); }
    });
  }

  function overlayFormValues() {
    const num = (id) => {
      const v = parseFloat((el(id) || {}).value);
      return isNaN(v) ? null : v;
    };
    return {
      interval_min: num('ovInterval'),
      template: ((el('ovTpl') || {}).value || ''),
    };
  }

  async function saveOverlaySettings(showToast) {
    const v = overlayFormValues();
    const body = {};
    if (v.interval_min != null) body.interval_min = v.interval_min;
    if (v.template) body.template = v.template.replace(/\\n/g, '\n');
    body.carrier = state.carrierTab === 'telecom' ? 'telecom' : 'unicom';
    state.unicomOverlay = await api('/api/unicom/overlay', { method: 'PUT', body: JSON.stringify(body) });
    if (showToast) toast('流量通知设置已保存');
    return state.unicomOverlay;
  }

  function bindOverlayControls() {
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
          toast('流量通知已停止');
          toggleBtn.textContent = '启动';
          const pillOff = el('ovPill');
          if (pillOff) { pillOff.textContent = '未启动'; pillOff.classList.remove('green'); }
        } else {
          // starting
          await saveOverlaySettings(false);
          try { await api('/api/unicom/overlay/toggle', { method: 'POST', body: JSON.stringify({ enabled: true }) }); } catch (e) {}
          let ok = false;
          if (hasBridge) {
            ok = window.OverlayBridge.start();
          }
          if (!hasBridge || !ok) {
            // 启动失败回滚 enabled，避免下次进来误报运行中
            try { await api('/api/unicom/overlay/toggle', { method: 'POST', body: JSON.stringify({ enabled: false }) }); } catch (e) {}
            await loadUnicomOverlay();
            toast('流量通知服务启动失败');
          } else {
            await loadUnicomOverlay();
            toast('流量通知已启动');
            toggleBtn.textContent = '停止';
            const pillOn = el('ovPill');
            if (pillOn) { pillOn.textContent = '运行中'; pillOn.classList.add('green'); }
          }
        }
        toggleBtn.disabled = false;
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
      // 运营商以后端 overlay.carrier 为准，覆盖本地缓存并回写 ui-prefs
      const remote = state.unicomOverlay && state.unicomOverlay.carrier;
      if (remote === 'unicom' || remote === 'telecom') {
        const changed = state.carrierTab !== remote;
        state.carrierTab = remote;
        try { localStorage.setItem('mihomo-carrier', remote); } catch (e) { /* ignore */ }
        saveUiPrefs({ carrier: remote });
        if (changed && (state.tab === 'unicom' || (state.tab === 'tools' && state.toolsTab === 'unicom'))) {
          if (remote === 'telecom' && !state.telecom) loadTelecom();
          render();
        }
      }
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
      ['接管方式', state.tunStack ? takeoverLabel(state.tunStack) : (tun.stack || '—'), 'tun-stack'],
    ];
    let html = '<div class="stack">';
    html += '<div class="empty">暂无设置项</div></div>';
    box.innerHTML = html;
  }

  function logBoxNearBottom(box) {
    return box.scrollHeight - box.scrollTop - box.clientHeight < 60;
  }

  function renderLogs() {
    const box = el('logList');
    if (!box) return;
    const follow = logBoxNearBottom(box);
    if (!state.logs.length) { box.innerHTML = '<div class="empty">暂无日志</div>'; return; }
    box.innerHTML = state.logs.slice(-300).map((l) => {
      const lv = ['debug', 'info', 'warning', 'error'].includes(l.level) ? l.level : 'info';
      return '<div class="log-line"><span class="log-time">' + esc(l.time) + '</span>' +
        '<span class="log-level ' + lv + '">' + esc(lv.toUpperCase()) + '</span>' +
        '<span class="log-msg">' + esc(l.msg) + '</span></div>';
    }).join('');
    if (follow) box.scrollTop = box.scrollHeight;
  }

  let logsBusy = false;
  async function loadLogs(append) {
    if (logsBusy) return;
    if (!el('logList') && !el('homeLogs')) return; // 没日志 DOM 不白拉
    logsBusy = true;
    try {
      const lastId = state.logs.length ? state.logs[state.logs.length - 1].id : 0;
      const data = await api('/api/logs?after=' + (append ? lastId : 0), { timeoutMs: 6000 });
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
    } finally {
      logsBusy = false;
    }
  }

  function renderHomeLogs() {
    const box = el('homeLogs');
    if (!box) return;
    const follow = logBoxNearBottom(box);
    if (!state.logs.length) { box.innerHTML = '<div class="empty">暂无日志</div>'; return; }
    box.innerHTML = state.logs.slice(-80).map((l) => {
      const lv = ['debug', 'info', 'warning', 'error'].includes(l.level) ? l.level : 'info';
      return '<div class="log-line"><span class="log-time">' + esc(l.time) + '</span>' +
        '<span class="log-level ' + lv + '">' + esc(lv.toUpperCase()) + '</span>' +
        '<span class="log-msg">' + esc(l.msg) + '</span></div>';
    }).join('');
    if (follow) box.scrollTop = box.scrollHeight;
  }

  async function loadTunStack() {
    try {
      const ts = await api('/api/tun-stack');
      state.tunStack = ts && (ts.stack === 'ebpf' || ts.stack === 'tproxy') ? ts.stack : (ts && ts.stack ? 'tun' : null);
      state.tunStackType = ts && ts.tun_stack === 'gvisor' ? 'system' : (ts && (ts.tun_stack === 'mixed' || ts.tun_stack === 'system') ? ts.tun_stack : 'mips');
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
      const res = await fetchTimeout('https://api.github.com/repos/chinalfg/MihomoProxy/releases/latest', null, 15000);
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
          state.tunStack = ts && (ts.stack === 'ebpf' || ts.stack === 'tproxy') ? ts.stack : (ts && ts.stack ? 'tun' : null);
      state.tunStackType = ts && ts.tun_stack === 'gvisor' ? 'system' : (ts && (ts.tun_stack === 'mixed' || ts.tun_stack === 'system') ? ts.tun_stack : 'mips');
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
      loadProxies(7000);
      // 出口改手动刷新：进首页不自动查，点「网络检测」才查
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
    if (!(target && target.closest && target.closest('.home-mode-wrap'))) closeHomeModeMenu();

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
        const suffix = (state.tunStack !== 'tun' ? '（需要 root）' : '') +
          (res && res.restarted ? '，内核重启中' : '');
        toast('接管方式已切换为 ' + takeoverLabel(state.tunStack) + suffix);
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

    const tunTypeBtn = target.closest('[data-tun-stack-type]');
    if (tunTypeBtn) {
      const next = tunTypeBtn.dataset.tunStackType;
      if (next === state.tunStackType || tunTypeBtn.disabled) return;
      tunTypeBtn.disabled = true;
      try {
        const res = await api('/api/tun-stack', { method: 'PUT', body: JSON.stringify({ tun_stack: next }) });
        state.tunStackType = res && res.tun_stack ? res.tun_stack : next;
        toast('TUN 栈已切换为 ' + state.tunStackType + (res && res.restarted ? '，内核重启中' : ''));
        renderTools();
      } catch (e) {
        toast(e.message);
        tunTypeBtn.disabled = false;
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
      applyTheme(true);
      if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      return;
    }

    const accentBtn = target.closest('[data-accent]');
    if (accentBtn) {
      state.accent = accentBtn.dataset.accent;
      applyTheme(true);
      if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      return;
    }

    if (target.closest('[data-pure-black]')) {
      state.pureBlack = !state.pureBlack;
      applyTheme(true);
      if (state.tab === 'tools' && state.toolsTab === 'theme') renderTools();
      return;
    }

    const scaleBtn = target.closest('[data-text-scale]');
    if (scaleBtn) {
      state.textScale = scaleBtn.dataset.textScale;
      applyTheme(true);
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
      if (act === 'diagnose') { openDiagnose(); return; }
      if (act === 'resources') { openResources(); return; }
      if (act === 'refreshall') { refreshAllProfiles(); return; }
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
      loadLogs(false);
      const cb = el('clearLogView');
      if (cb) cb.addEventListener('click', () => { state.logs = []; renderLogs(); });
      return;
    }
    const goBtn = target.closest('[data-go]');
    if (goBtn) { go(goBtn.dataset.go); return; }
    const homeModeItem = target.closest('#homeModeMenu [data-mode]');
    if (homeModeItem) {
      closeHomeModeMenu();
      setMode(homeModeItem.dataset.mode);
      return;
    }
    if (target.closest('#homeModePill')) {
      const menu = el('homeModeMenu');
      const pill = el('homeModePill');
      if (menu && pill) {
        const open = menu.hidden;
        menu.hidden = !open;
        pill.classList.toggle('open', open);
        pill.setAttribute('aria-expanded', open ? 'true' : 'false');
      }
      return;
    }
    if (target.closest('#mkModeCard')) {
      openModal('切换代理模式', '<div class="mk-sheet">' +
        [['rule','Rule'],['global','Global'],['direct','Direct']].map((m) =>
          '<button class="mk-sheet-row" data-mode="' + m[0] + '">' + m[1] + '</button>').join('') +
        '</div><button class="mk-sheet-cancel" id="mkSheetCancel">取消</button>');
      return;
    }
    if (target.closest('#mkTunCard')) {
      openModal('切换接管方式', '<div class="mk-sheet">' +
        '<button class="mk-sheet-row" data-tun-stack="tun">TUN</button>' +
        '<button class="mk-sheet-row" data-tun-stack="ebpf">eBPF</button>' +
        '<button class="mk-sheet-row" data-tun-stack="tproxy">TProxy</button>' +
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
    if (target.closest('#agTrafficConns')) { openConnsModal(); return; }
    if (target.closest('#coreToggle')) {
      if (state.coreToggling) return;
      const running = !!(state.overview && state.overview.running);
      state.coreToggling = true;
      toast(running ? '正在停止…' : '正在启动…');
      try {
        await api('/api/core/' + (running ? 'stop' : 'start'), { method: 'POST' });
        let done = false;
        for (let i = 0; i < 80; i++) {
          await new Promise((r) => setTimeout(r, 500));
          await refreshOverview();
          renderHeader();
          if (!!(state.overview && state.overview.running) !== running) { done = true; break; }
        }
        // 与原生版统一：超时不误报已启动/已停止
        toast(done
          ? (running ? '内核已停止' : '内核已启动')
          : (running ? '停止超时，请查看日志' : '启动超时，请查看日志'));
      } catch (e) {
        toast(e.message);
      } finally {
        state.coreToggling = false;
        render();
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
        const input = prompt('延迟测试超时（毫秒，1000-15000）', String(state.delayTimeout || 5000));
        if (input === null) return;
        const v = Number(input);
        if (!Number.isFinite(v) || v < 1000 || v > 15000) { toast('超时需在 1000-15000 毫秒之间'); return; }
        state.delayTimeout = Math.round(v);
        try { localStorage.setItem('mihomo-delay-timeout', String(state.delayTimeout)); } catch (e) {}
        saveUiPrefs({ delay_timeout: state.delayTimeout });
        toast('延迟测试超时已设为 ' + state.delayTimeout + ' ms');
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
      else if (key === 'tun-stack') { const next = state.tunStack === 'tun' ? 'ebpf' : (state.tunStack === 'ebpf' ? 'tproxy' : 'tun'); try { const res = await api('/api/tun-stack', { method: 'PUT', body: JSON.stringify({ stack: next }) }); state.tunStack = (res && res.stack) || next; toast('接管方式已切换为 ' + takeoverLabel(state.tunStack) + (state.tunStack !== 'tun' ? '（需要 root）' : '') + (res && res.restarted ? '，内核重启中' : '')); renderTools(); } catch (e) { toast(e.message); } return; }
      else { const input = prompt('新端口（1-65535，不能为 0，保存后重启内核）', String(cfg[key] || '')); if (input === null) return; val = Number(input); if (!Number.isInteger(val) || val < 1 || val > 65535) { toast('端口无效（不能为 0，需 1-65535）'); return; } }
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

    const showAllBtn = target.closest('[data-proxy-show-all]');
    if (showAllBtn) {
      const g = state.proxyGroups[Number(showAllBtn.dataset.proxyShowAll)];
      if (g) { state.proxyShowAll.add(g.name); renderProxies(); }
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

    // Mishka 版式：点卡启用，使用中/忙碌时无操作；卡内图标钮已在上面
    // 消费，长按后的 suppressClick 在入口已拦，不会误启用。
    const profileCard = target.closest('.profile-card');
    if (profileCard && !target.closest('button, input, textarea, select, a')) {
      const idx = Number(profileCard.dataset.profileIndex);
      const item = state.profiles && (state.profiles.profiles || [])[idx];
      if (item && !item.active && !profileBusyName && !refreshAllBusy) {
        handleProfileAction('activate', idx);
      }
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
      state.resourcesSaved = JSON.parse(JSON.stringify(state.resources));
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
      renderSubpage();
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
      state.resourcesSaved = JSON.parse(JSON.stringify(state.resources));
      state.proxyRes = state.resources;
      state.iconCache = {};
      if (out.warnings && out.warnings.length) toast(out.warnings.join('；'));
      else toast(out.restarted ? '已保存并重启内核' : '已保存');
      renderSubpage();
      return true;
    } catch (e) {
      // 保存失败回滚到上次成功状态，界面不能显示假的已切换/已删除
      if (state.resourcesSaved) {
        state.resources = JSON.parse(JSON.stringify(state.resourcesSaved));
        state.proxyRes = state.resources;
      }
      toast(e.message);
      renderSubpage();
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
        const data = await api('/api/resources/icons/fetch', { method: 'POST', timeoutMs: 90000, body: JSON.stringify({ url: url }) });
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
    loadUiPrefs();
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
      if (ev.key === 'Escape') { closeProfileMenu(); closeModal(); closeHomeModeMenu(); }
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
    // 订阅列表后台预拉：点进订阅页直接有数据，不等请求
    setTimeout(() => { if (state.tab !== 'profiles') loadProfiles(); }, 1200);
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
    // 心跳供安卓侧回前台自检探活；回前台立刻刷新，不等下一轮轮询
    window.__mbHeartbeat = Date.now();
    setInterval(() => { window.__mbHeartbeat = Date.now(); }, 1000);
    document.addEventListener('visibilitychange', () => {
      if (document.hidden) return;
      window.__mbHeartbeat = Date.now();
      try { refreshOverview(); pollTraffic(); } catch (e) { /* ignore */ }
    });
    // 安卓回前台通知：心跳复位、数据刷新、地球重绘（rAF 后台被停时重启）
    window.addEventListener('mb-resume', () => {
      window.__mbHeartbeat = Date.now();
      try { refreshOverview(); pollTraffic(); } catch (e) { /* ignore */ }
      try { if (state.tab === 'home') drawGlobe(); } catch (e) { /* ignore */ }
    });
    // WebGL 上下文后台被回收时地球会白：标记失效，回前台 drawGlobe 重建
    document.addEventListener('webglcontextlost', (e) => {
      e.preventDefault();
      globeGL = null;
    }, true);
    setInterval(() => {
      if (document.hidden) return;
      pollTraffic();
    }, 1000);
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
