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
    gear: '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M4.2 4.2l2.1 2.1M17.7 17.7l2.1 2.1M2 12h3M19 12h3M4.2 19.8l2.1-2.1M17.7 6.3l2.1-2.1"/>',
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
  };

  function svg(name, cls) {
    return '<svg class="' + (cls || '') + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">' + ICONS[name] + '</svg>';
  }

  function esc(value) {
    return String(value == null ? '' : value)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  const state = {
    tab: 'home',
    theme: localStorage.getItem('mihomo-theme') || 'light',
    overview: null,
    egress: null,
    egressLoading: false,
    quota: null,
    quotaLoading: false,
    speeds: { down: 0, up: 0, last: null },
    proxies: null,
    latency: {},
    profiles: null,
    toolsTab: 'rules',
    homeConnsOpen: localStorage.getItem('mihomo-home-conns-open') !== '0',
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
    egressHidden: localStorage.getItem('mihomo-egress-hidden') === '1',
    homeLogPaused: false,
  };

  async function api(path, options) {
    const opts = Object.assign({ headers: { 'Content-Type': 'application/json' } }, options || {});
    const res = await fetch(path, opts);
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch (e) { data = text; }
    if (!res.ok) {
      const detail = data && data.detail ? (typeof data.detail === 'string' ? data.detail : JSON.stringify(data.detail)) : null;
      throw new Error(detail || ('请求失败 (' + res.status + ')'));
    }
    return data;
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

  function setTheme(theme) {
    state.theme = theme;
    document.documentElement.setAttribute('data-theme', theme);
    localStorage.setItem('mihomo-theme', theme);
  }

  const TABS = [
    { id: 'home', label: '主页', icon: 'home' },
    { id: 'proxies', label: '代理', icon: 'proxy' },
    { id: 'profiles', label: '配置', icon: 'config' },
    { id: 'tools', label: '工具', icon: 'tools' },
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
    const titles = { home: '主页', proxies: '代理', profiles: '配置', tools: '工具', substore: 'Sub' };
    const ov = state.overview || {};
    const ver = 'alpha-smart 内核 ' + String(ov.version || '—').replace(/^alpha-smart-/, '');
    const sub = state.tab === 'home' ? '内核运行状态 · ' + ver
      : state.tab === 'substore' ? 'Sub-Store 订阅管理'
      : ver;
    let actions = '';
    if (state.tab === 'profiles') {
      actions += '<button class="round-btn" data-head="resources" title="配置资源">' + svg('resource') + '</button>';
    }
    if (state.tab === 'proxies') {
      actions += '<button class="round-btn" data-head="custom" title="自定义">' + svg('tune') + '</button>';
    }
    actions += '<button class="round-btn" data-head="theme" title="切换主题">' + svg('moon') + '</button>' +
      '<button class="round-btn" data-head="settings" title="设置">' + svg('gear') + '</button>';
    $('#pageHead').innerHTML =
      '<div><h1 class="page-title">' + (titles[state.tab] || '主页') + '</h1>' +
      '<p class="page-sub">' + esc(sub) + '</p></div>' +
      '<div class="head-actions">' + actions + '</div>';
  }

  function tunStackCard() {
    if (!state.tunStack) return '';
    const cur = state.tunStack;
    return '<div class="tun-stack">' +
      '<div class="tun-stack-head"><h4>TUN 栈</h4>' +
      '<span class="pill blue">' + (cur === 'mips' ? 'Mips' : 'gVisor') + '</span></div>' +
      '<p class="tun-stack-note">gVisor 兼容稳定；Mips 是内核默认的高性能栈，内存占用更低、吞吐更高。切换后会自动重启内核生效。</p>' +
      '<div class="segmented pill-seg">' +
      '<button data-tun-stack="gvisor" class="' + (cur === 'gvisor' ? 'active' : '') + '">gVisor</button>' +
      '<button data-tun-stack="mips" class="' + (cur === 'mips' ? 'active' : '') + '">Mips</button>' +
      '</div></div>';
  }

  function renderHome() {
    const ov = state.overview || {};
    const cfg = ov.configs || {};
    const mode = cfg.mode || 'rule';
    const acc = state.homeAcc;
    const tun = cfg.tun && typeof cfg.tun === 'object' ? cfg.tun : {};
    const stackLabel = state.tunStack ? (state.tunStack === 'mips' ? 'Mips' : 'gVisor') : (tun.stack || 'TUN');
    return '' +
      '<div class="stack">' +
        '<section class="card status-card">' +
          '<div class="status-row">' +
            '<span class="status-pill" id="coreStatusPill"><span class="dot"></span><span id="coreStatusText">连接中</span></span>' +
            '<button class="gear-power" id="coreToggle" title="启动 / 停止内核">' + svg('pause') + '</button>' +
          '</div>' +
          '<div class="mini-pills">' +
            '<span class="mini-pill" id="pillPid">PID —</span>' +
            '<span class="mini-pill" id="pillCpu">CPU —</span>' +
            '<span class="mini-pill" id="pillMem">MEM —</span>' +
          '</div>' +
          '<div class="tiles-3">' +
            '<div class="tile"><div class="tile-label">运行时长</div><div class="tile-value" id="tileUptime">00:00:00</div></div>' +
            '<div class="tile"><div class="tile-label">混合端口</div><div class="tile-value" id="tilePort">—</div></div>' +
            '<div class="tile"><div class="tile-label">代理模式</div><div class="tile-value" id="tileStack">' + esc(stackLabel) + '</div></div>' +
          '</div>' +
          '<div class="card-note" id="heroNodeLine">当前节点：—</div>' +
        '</section>' +

        '<section class="card egress-card">' +
          '<div class="eg-head"><h3>国内出口</h3>' +
            '<span class="eg-acts">' +
              '<button class="eg-act" id="egressToggle" title="隐藏 / 显示出口">' + svg('eyeoff') + '</button>' +
              '<button class="eg-act" id="refreshNet" title="刷新出口">' + svg('refresh') + '</button>' +
            '</span></div>' +
          '<p class="eg-line" id="egressDirect">正在获取…</p>' +
          '<div class="eg-head"><h3>国外出口</h3></div>' +
          '<p class="eg-line" id="egressProxied">正在获取…</p>' +
        '</section>' +

        '<section class="card traffic-card">' +
          '<div class="traffic-top"><h3>实时流量</h3><button class="conn-pill" id="connToggle" title="实时会话">连接 <span id="tileConns">0</span> ' + (acc.conns ? '▾' : '▸') + '</button></div>' +
          '<div class="traffic-speeds">' +
            '<span class="sp-down"><b id="tileDownSpeed">0</b><small id="tileDownUnit">B/s</small></span>' +
            '<span class="sp-up"><b id="tileUpSpeed">0</b><small id="tileUpUnit">B/s</small></span>' +
            '<canvas class="traffic-spark" id="spark"></canvas>' +
          '</div>' +
          '<div class="traffic-chips">' +
            '<span>累计 <span id="tileTotal">0 B</span></span>' +
            '<span>下载 <span id="tileDownTotal">0 B</span></span>' +
            '<span>上传 <span id="tileUpTotal">0 B</span></span>' +
          '</div>' +
          (acc.conns ?
            '<div class="traffic-conns">' +
              '<div class="card-note" id="sessionNote">当前配置：—</div>' +
              '<div id="homeConns" class="home-conns"><div class="empty">正在读取会话…</div></div>' +
              '<div class="acc-actions"><button class="btn sm" id="homeConnsAll">' + (state.homeConnsAll ? '收起' : '查看全部') + '</button></div>' +
            '</div>' : '') +
        '</section>' +

        '<section class="card mode-card">' +
          '<div class="mode-row"><label>运行模式</label>' +
            '<div class="mode-seg" id="modeSeg">' +
            ['rule', 'global', 'direct'].map((m) =>
              '<button data-mode="' + m + '" class="' + (mode === m ? 'on' : '') + '">' + modeLabel(m) + '</button>'
            ).join('') +
            '</div></div>' +
          tunStackCard() +
        '</section>' +

        '<section class="card quick-card">' +
          '<button data-quick="restart"><i>↻</i>重启</button>' +
          '<button data-quick="validate"><i>🛡</i>校验</button>' +
          '<button data-quick="refresh-sub"><i>↓</i>订阅</button>' +
          '<button data-quick="sub"><i>🔗</i>Sub</button>' +
        '</section>' +

        '<div class="acc">' +
          '<section class="acc-item' + (acc.quota ? ' open' : '') + '">' +
            accHead('◔', '通用流量', '<span id="quotaSummary">—</span>', acc.quota, 'home-quota') +
            (acc.quota ?
              '<div class="acc-body quota-card">' +
                '<div class="quota-line"><span class="quota-used" id="quotaText">—</span>' +
                '<span class="quota-total" id="quotaTotal"></span></div>' +
                '<div class="bar"><i id="quotaBar" style="width:0%"></i></div>' +
                '<div class="bar-foot"><span id="quotaLeft">—</span><span id="quotaExpire"></span></div>' +
                '<div class="card-note" id="quotaNote">正在读取订阅流量信息…</div>' +
                '<div class="acc-actions">' +
                  '<button class="btn sm" id="quotaEdit">' + svg('edit') + '设置配额</button>' +
                  '<button class="btn sm" id="quotaRefresh">' + svg('refresh') + '刷新配额</button>' +
                '</div>' +
              '</div>' : '') +
          '</section>' +

        '</div>' +

        '<section class="card log-card">' +
          '<div class="log-head"><h3>mihomo 输出</h3>' +
            '<span class="log-acts">' +
              '<button class="btn sm" id="homeLogCopy">复制</button>' +
              '<button class="btn sm" id="homeLogPause">' + (state.homeLogPaused ? '继续' : '暂停') + '</button>' +
              '<button class="btn sm" id="homeLogClear">清空</button>' +
            '</span></div>' +
          '<div class="home-logs" id="homeLogs"><div class="empty">暂无日志</div></div>' +
        '</section>' +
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

  function drawSpark() {
    const cv = el('spark');
    if (!cv || !cv.getContext) return;
    const w = cv.width = (cv.offsetWidth || 300) * 2;
    const h = cv.height = 104;
    let ctx = null;
    try { ctx = cv.getContext('2d'); } catch (e) { return; }
    if (!ctx) return;
    const data = state.speedHist.length > 1 ? state.speedHist : [0, 0];
    const max = Math.max.apply(null, data.concat([1024]));
    ctx.clearRect(0, 0, w, h);
    ctx.beginPath();
    data.forEach((v, i) => {
      const x = i / (data.length - 1) * w;
      const y = h - (v / max) * h * 0.85 - 6;
      if (i) ctx.lineTo(x, y); else ctx.moveTo(x, y);
    });
    ctx.strokeStyle = '#2f6bff';
    ctx.lineWidth = 3.4;
    ctx.lineJoin = 'round';
    ctx.stroke();
    ctx.lineTo(w, h);
    ctx.lineTo(0, h);
    ctx.closePath();
    const g = ctx.createLinearGradient(0, 0, 0, h);
    g.addColorStop(0, 'rgba(47,107,255,.28)');
    g.addColorStop(1, 'rgba(47,107,255,0)');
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
    const toggle = el('coreToggle');
    if (toggle) toggle.innerHTML = running ? svg('pause') : svg('play');
    set('pillPid', 'PID ' + (ov.pid || '—'));
    set('pillCpu', 'CPU ' + (running ? (ov.cpu || 0).toFixed(1) + '%' : '—'));
    set('pillMem', 'MEM ' + (running ? (ov.mem_mib || 0) + ' MiB' : '—'));
    set('tileUptime', fmtUptime(ov.uptime));
    set('tilePort', String(cfg['mixed-port'] || cfg.port || '—'));
    const tun = cfg.tun && typeof cfg.tun === 'object' ? cfg.tun : {};
    set('tileStack', state.tunStack ? (state.tunStack === 'mips' ? 'Mips' : 'gVisor') : (tun.stack || 'TUN'));
    set('heroNodeLine', '当前节点：' + currentNodeName());
    const ds = splitSpeed(state.speeds.down);
    const us = splitSpeed(state.speeds.up);
    set('tileDownSpeed', ds.num); set('tileDownUnit', ds.unit);
    set('tileUpSpeed', us.num); set('tileUpUnit', us.unit);
    set('tileTotal', fmtBytes((ov.downloadTotal || 0) + (ov.uploadTotal || 0)));
    set('tileDownTotal', fmtBytes(ov.downloadTotal));
    set('tileUpTotal', fmtBytes(ov.uploadTotal));
    set('tileConns', String(ov.connections || 0));
    set('tileConns2', String(ov.connections || 0));
    set('sessionNote', '当前配置：' + (ov.active || '—'));
    $$('#modeSeg button').forEach((b) => b.classList.toggle('on', b.dataset.mode === (cfg.mode || 'rule')));
    drawSpark();
  }

  async function loadHomeConns() {
    if (state.tab !== 'home') return;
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

  async function refreshOverview() {
    try {
      const ov = await api('/api/overview');
      updateSpeeds(ov);
      state.overview = ov;
      if (state.tab === 'home') {
        updateHome();
        renderHeader();
      }
    } catch (e) {
      // 忽略轮询中的临时错误
    }
  }

  function renderEgress() {
    if (state.tab !== 'home') return;
    const data = state.egress;
    const direct = el('egressDirect');
    const proxied = el('egressProxied');
    if (!direct || !proxied) return;
    if (!data) {
      direct.textContent = '正在获取…';
      proxied.textContent = '正在获取…';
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
    if (state.tab !== 'home') return;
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

  function renderProxies() {
    if (state.tab !== 'proxies' || state.subpage) return;
    const view = el('view');
    if (!state.proxies) {
      view.innerHTML = '<div class="card"><div class="empty">正在加载代理组…</div></div>';
      return;
    }
    const data = state.proxies;
    const groups = Object.entries(data.proxies || {})
      .filter(([, p]) => Array.isArray(p.all) && p.all.length > 0)
      .filter(([, p]) => ['Selector', 'URLTest', 'Fallback', 'LoadBalance', 'Relay'].includes(p.type));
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
    const accCls = 'acc proxy-view style-' + pv.style + ' layout-' + pv.layout + ' size-' + pv.size +
      (pv.icons === 'off' ? ' no-icons' : '');
    let html = '<div class="stack">';
    if (filters.length) {
      html += '<div class="filter-bar">' +
        '<button class="filter-chip ' + (state.proxyFilter === '' ? 'active' : '') + '" data-proxy-filter="">全部</button>' +
        filters.map((f, i) =>
          '<button class="filter-chip ' + (state.proxyFilter === String(i) ? 'active' : '') + '" data-proxy-filter="' + i + '">' +
          esc(f.label) + '</button>'
        ).join('') +
        '</div>';
    }
    html += '<div class="' + accCls + '">';
    if (!state.proxyGroups.length) {
      html += '<div class="card"><div class="empty">当前配置没有代理组，导入包含节点的订阅后即可在这里切换。</div></div>';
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
      const latText = typeof nowLat === 'number' && nowLat > 0 ? ' · ' + nowLat + 'ms' : '';
      html += '<section class="acc-item group-card' + (expanded ? ' open' : '') + '" data-group="' + gi + '">' +
        '<div class="acc-head" data-group-toggle="' + gi + '" role="button">' +
          '<span class="acc-ic">' + svg('proxy') + '</span>' +
          '<span class="acc-title">' + esc(g.name) + '</span>' +
          '<span class="acc-sub">' + esc(g.now || '未选择') + latText + '</span>' +
          '<button class="btn sm" data-test-group="' + gi + '">' + svg('bolt') + '测速</button>' +
          '<span class="acc-caret">' + (expanded ? '▾' : '▸') + '</span>' +
        '</div>';
      if (expanded) {
        html += '<div class="acc-body"><div class="node-list">';
        if (!rows.length) {
          html += '<div class="empty">没有匹配的节点</div>';
        }
        rows.forEach((row) => {
          const node = row.node;
          const ni = row.ni;
          const lat = state.latency[node];
          let latHtml = '';
          if (typeof lat === 'number') {
            if (lat === -1) latHtml = '<span class="pill">测试中</span>';
            else if (lat === 0) latHtml = '<span class="pill red">超时</span>';
            else if (lat < 200) latHtml = '<span class="pill green">' + lat + ' ms</span>';
            else if (lat < 500) latHtml = '<span class="pill amber">' + lat + ' ms</span>';
            else latHtml = '<span class="pill red">' + lat + ' ms</span>';
          }
          const iconUrl = iconForNode(node);
          html += '<button class="node-row ' + (g.now === node ? 'selected' : '') + '" data-node="' + gi + ':' + ni + '">' +
            (iconUrl ? '<img class="node-icon" src="' + esc(iconUrl) + '" loading="lazy" onerror="this.remove()">' : '') +
            '<span class="node-name">' + esc(node) + '</span>' + latHtml +
            (g.now === node ? svg('check', 'check') : '') +
            '</button>';
        });
        html += '</div></div>';
      }
      html += '</section>';
    });
    html += '</div></div>';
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
    if (!g) return;
    const skip = ['DIRECT', 'REJECT', 'REJECT-DROP', 'PASS', 'COMPATIBLE'];
    const nodes = g.all.filter((n) => !skip.includes(n));
    if (!nodes.length) { toast('没有可测试的节点'); return; }
    nodes.forEach((n) => { state.latency[n] = -1; });
    renderProxies();
    const queue = nodes.slice();
    const worker = async () => {
      while (queue.length) {
        const node = queue.shift();
        let delay = 0;
        try {
          const url = '/api/mihomo/proxies/' + encodeURIComponent(node) +
            '/delay?timeout=3000&url=' + encodeURIComponent('https://www.gstatic.com/generate_204');
          const out = await api(url);
          delay = out && out.delay ? out.delay : 0;
        } catch (e) {
          delay = 0;
        }
        state.latency[node] = delay;
        renderProxies();
      }
    };
    await Promise.all([worker(), worker(), worker(), worker()]);
    toast('测速完成');
  }

  async function setMode(mode) {
    try {
      await api('/api/mihomo/configs', { method: 'PATCH', body: JSON.stringify({ mode: mode }) });
      if (state.overview && state.overview.configs) state.overview.configs.mode = mode;
      toast('代理模式已切换为 ' + modeLabel(mode));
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
      view.innerHTML = '<div class="card"><div class="empty">正在加载配置…</div></div>';
      return;
    }
    const items = state.profiles.profiles || [];
    let html = '<div class="stack">';
    html += '<button class="btn primary block" id="importBtn">' + svg('plus') + '导入配置</button>';
    if (!items.length) {
      html += '<div class="card"><div class="empty">还没有配置，点击上方按钮导入订阅链接或 YAML。</div></div>';
    }
    html += '<div class="acc">';
    items.forEach((p, i) => {
      const open = state.profileOpen === p.name || (state.profileOpen === null && p.active);
      const summary = (p.active ? '使用中 · ' : '') + fmtBytes(p.size);
      html += '<section class="acc-item profile-card' + (open ? ' open' : '') + '" data-profile-index="' + i + '">' +
        accHead('▤', esc(p.name), esc(summary), open, 'profile-' + i);
      if (open) {
        html += '<div class="acc-body">' +
          '<div class="tool-list">' +
            '<div class="tool-row"><span class="k">来源</span><span class="mono" style="word-break:break-all;text-align:right">' +
              esc(p.source_url || '本地文件') + '</span></div>' +
            '<div class="tool-row"><span class="k">大小</span><span class="mono">' + fmtBytes(p.size) + '</span></div>' +
            '<div class="tool-row"><span class="k">更新于</span><span class="mono">' + esc(p.updated_at || '—') + '</span></div>' +
            '<div class="tool-row"><span class="k">状态</span><span>' + (p.active ? '使用中' : '未启用') + '</span></div>' +
          '</div>' +
          '<div class="profile-actions">' +
            (p.active ? '' : '<button class="btn sm primary" data-profile-act="activate" data-index="' + i + '">启用</button>') +
            (p.source_url ? '<button class="btn sm" data-profile-act="refresh" data-index="' + i + '">更新订阅</button>' : '') +
            '<button class="btn sm" data-profile-act="edit" data-index="' + i + '">' + svg('edit') + '编辑 YAML</button>' +
            (p.active ? '' : '<button class="btn sm danger" data-profile-act="delete" data-index="' + i + '">' + svg('trash') + '删除</button>') +
          '</div></div>';
      }
      html += '</section>';
    });
    html += '</div></div>';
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

  function openImportModal() {
    openModal('导入配置',
      '<div class="field"><label class="field-label">配置名称</label>' +
      '<input class="input" id="importName" placeholder="留空自动生成"></div>' +
      '<div class="field"><label class="field-label">订阅链接（URL）</label>' +
      '<input class="input" id="importUrl" placeholder="https://example.com/subscription"></div>' +
      '<div class="field"><label class="field-label">或粘贴 YAML 内容</label>' +
      '<textarea class="textarea" id="importYaml" placeholder="proxies: ..."></textarea></div>' +
      '<div class="modal-actions"><button class="btn" id="importCancel">取消</button>' +
      '<button class="btn primary" id="importSubmit">导入</button></div>'
    );
    $('#importCancel').addEventListener('click', closeModal);
    $('#importSubmit').addEventListener('click', async () => {
      const name = $('#importName').value.trim();
      const url = $('#importUrl').value.trim();
      const content = $('#importYaml').value;
      if (!url && !content.trim()) { toast('请填写订阅链接或 YAML 内容'); return; }
      const btn = $('#importSubmit');
      btn.disabled = true;
      btn.textContent = '导入中…';
      try {
        await api('/api/profiles/import', {
          method: 'POST',
          body: JSON.stringify({ name: name || null, url: url || null, content: url ? null : content }),
        });
        closeModal();
        toast('配置已导入');
        await loadProfiles();
        await refreshOverview();
      } catch (e) {
        toast(e.message);
        btn.disabled = false;
        btn.textContent = '导入';
      }
    });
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
    rows.forEach((r) => {
      html += '<div class="tool-row"><span class="k">' + esc(r[0]) + '</span>' +
        '<span class="v" style="word-break:break-all;text-align:right">' + esc(r[1]) + '</span></div>';
    });
    html += '</div><div class="modal-actions"><button class="btn" id="piOk">关闭</button></div>';
    openModal('配置详情', html);
    $('#piOk').addEventListener('click', closeModal);
  }

  const TOOL_SECTIONS = [
    { id: 'rules', label: '规则', icon: '▦' },
    { id: 'logs', label: '日志', icon: '☰' },
    { id: 'settings', label: '设置', icon: '⚙' },
    { id: 'about', label: '关于', icon: 'ⓘ' },
  ];

  function renderTools() {
    if (state.tab !== 'tools') return;
    if (!TOOL_SECTIONS.some((t) => t.id === state.toolsTab)) state.toolsTab = 'rules';
    const summaries = {
      rules: (state.tools.rules ? state.tools.rules.length + ' 条' : '—'),
      logs: '实时',
      settings: '内核更新',
      about: '免责声明',
    };
    el('view').innerHTML = '<div class="acc">' + TOOL_SECTIONS.map((t) => {
      const open = state.toolsTab === t.id;
      return '<section class="acc-item' + (open ? ' open' : '') + '">' +
        accHead(t.icon, t.label, summaries[t.id], open, 'tools-' + t.id) +
        (open ? '<div class="acc-body" id="toolsBody"></div>' : '') +
        '</section>';
    }).join('') + '</div>';
    renderToolsBody();
  }

  function renderToolsBody() {
    const box = el('toolsBody');
    if (!box) return;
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
    } else if (state.toolsTab === 'about') {
      renderAbout(box);
    } else {
      renderSettings(box);
    }
  }

  function renderAbout(box) {
    const ov = state.overview || {};
    box.innerHTML = '<div class="stack">' +
      '<section class="card"><div class="card-head"><h2 class="card-title">Mihomo Box</h2>' +
      '<span class="pill blue">' + esc(ov.version || '—') + '</span></div>' +
      '<div class="about-text">' +
      '<p>基于 jieluojun/mihomo（alpha-smart 内核）的轻量控制面板，提供 Android 完整 VPN 版与 Linux 桌面版。项目开源，源码与更新见 GitHub：chinalfg/mihomobox。</p>' +
      '<p>本软件仅为本地代理内核的图形控制工具，本身不提供任何代理节点、订阅或网络服务。节点与订阅由用户自行添加和管理。</p>' +
      '</div></section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">免责声明</h2></div>' +
      '<div class="about-text">' +
      '<p>1. 本软件按「现状」提供，不作任何明示或暗示的担保，包括但不限于适销性、特定用途适用性及不侵权担保。</p>' +
      '<p>2. 使用本软件所产生的全部风险由使用者自行承担。因使用或无法使用本软件导致的任何直接或间接损失（包括数据丢失、网络中断、账号或服务受限等），作者不承担责任。</p>' +
      '<p>3. 使用者应遵守所在国家和地区的法律法规，不得将本软件用于任何违法用途。因使用者行为产生的法律责任由使用者自行承担，与作者无关。</p>' +
      '<p>4. 本软件内置的第三方组件（mihomo 内核等）遵循其各自的开源许可证，相关权利归原作者所有。</p>' +
      '<p>5. 作者保留随时修改、更新或停止维护本软件的权利，恕不另行通知。继续使用即视为接受本声明。</p>' +
      '</div></section></div>';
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
      if (state.tab === 'tools' && state.toolsTab === 'logs') renderLogs();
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

  function renderSettings(box) {
    const ov = state.overview || {};
    const cfg = ov.configs || {};
    const tun = cfg.tun && typeof cfg.tun === 'object' ? cfg.tun : {};
    const running = !!ov.running;
    const rows = [
      ['混合端口', cfg['mixed-port'] != null ? cfg['mixed-port'] : '—'],
      ['SOCKS 端口', cfg['socks-port'] != null ? cfg['socks-port'] : '—'],
      ['HTTP 端口', cfg['port'] != null ? cfg['port'] : '—'],
      ['允许局域网', cfg['allow-lan'] ? '开启' : '关闭'],
      ['IPv6', cfg['ipv6'] ? '开启' : '关闭'],
      ['日志等级', cfg['log-level'] || '—'],
      ['TUN 模式', tun.enable ? '开启' : '关闭'],
      ['TUN 栈', state.tunStack ? (state.tunStack === 'mips' ? 'Mips' : 'gVisor') : (tun.stack || '—')],
    ];
    let html = '<div class="stack">' +
      '<section class="card"><div class="card-head"><h2 class="card-title">内核控制</h2>' +
      '<span class="pill ' + (running ? 'green' : '') + '">' + (running ? '运行中' : '已停止') + '</span></div>' +
      '<div class="row gap-10 mt-14">' +
      '<button class="btn" data-core-action="restart">' + svg('refresh') + '重启</button>' +
      (running ? '<button class="btn danger" data-core-action="stop">' + svg('power') + '停止</button>'
               : '<button class="btn primary" data-core-action="start">' + svg('play') + '启动</button>') +
      '<button class="btn" data-core-action="refresh">刷新信息</button>' +
      '</div></section>' +
      '<section class="card"><div class="card-head"><h2 class="card-title">运行参数</h2></div><div class="tool-list">';
    rows.forEach((r) => {
      html += '<div class="tool-row"><span class="k">' + r[0] + '</span><span class="mono">' + esc(String(r[1])) + '</span></div>';
    });
    html += '</div><div class="card-note">更多参数可在「配置」页编辑当前 YAML。</div></section>';
    html += '<section class="card"><div class="card-head"><h2 class="card-title">内核更新</h2>' +
      '<span class="pill blue">' + esc(ov.version || '—') + '</span></div>' +
      '<div class="card-note">内核随 App 打包，更新内核即更新 App。点下面按钮检查 GitHub 上的最新版本。</div>' +
      '<div class="row gap-10 mt-14"><button class="btn primary" id="kernelUpdateBtn">检查更新</button>' +
      '<span class="card-note" id="kernelUpdateNote" style="margin-top:0"></span></div></section></div>';
    box.innerHTML = html;
  }

  async function loadToolsData() {
    const tab = state.toolsTab;
    try {
      if (tab === 'rules') {
        const data = await api('/api/mihomo/rules');
        state.tools.rules = (data && data.rules) || [];
      } else if (tab === 'logs') {
        await loadLogs(false);
      } else {
        await refreshOverview();
        try {
          const ts = await api('/api/tun-stack');
          state.tunStack = ts && ts.stack === 'mips' ? 'mips' : (ts && ts.stack ? 'gvisor' : null);
        } catch (e) {
          state.tunStack = null;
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
      renderHomeLogs();
    } else if (state.tab === 'proxies') {
      renderProxies();
    } else if (state.tab === 'profiles') {
      renderProfiles();
    } else if (state.tab === 'tools') {
      renderTools();
    } else if (state.tab === 'substore') {
      el('view').innerHTML = '<div class="card substore-card">' +
        '<iframe class="substore-frame" src="https://123.subzz.cc.cd/" title="Sub-Store"></iframe></div>';
    }
  }

  function go(tab) {
    closeProfileMenu();
    state.tab = tab;
    state.subpage = null;
    state.subpageParent = null;
    state.subpageStack = [];
    window.scrollTo(0, 0);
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

    const tabBtn = target.closest('[data-tab]');
    if (tabBtn) { closeProfileMenu(); go(tabBtn.dataset.tab); return; }

    const headBtn = target.closest('[data-head]');
    if (headBtn) {
      const act = headBtn.dataset.head;
      if (act === 'theme') { setTheme(state.theme === 'dark' ? 'light' : 'dark'); return; }
      if (act === 'logs') { state.toolsTab = 'logs'; go('tools'); return; }
      if (act === 'settings') { state.toolsTab = 'settings'; go('tools'); return; }
      if (act === 'resources') { openResources(); return; }
      if (act === 'custom') { openProxyMenu(); return; }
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
      else if (kind === 'provider') openProviderModal(-1);
      else if (kind === 'filter') openFilterModal(-1);
      else if (kind === 'icon') openIconModal();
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

    const quickBtn = target.closest('[data-quick]');
    if (quickBtn) {
      const act = quickBtn.dataset.quick;
      if (act === 'sub') { go('substore'); return; }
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
      return;
    }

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
        state.toolsTab = key.slice(6);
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
      '<button class="btn primary" id="pickManage">管理脚本</button></div>';
    openModal('扩展脚本', html);
    el('pickCancel').addEventListener('click', closeModal);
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

  function renderResScripts() {
    const list = state.resources.scripts || [];
    let html = '<div class="stack">' +
      '<button class="btn primary block" data-res-add="script">' + svg('plus') + '添加脚本</button>';
    if (!list.length) {
      html += '<div class="card"><div class="empty">还没有脚本。脚本用 JS 编写，内核加载配置前会依次执行 main(config)。</div></div>';
    } else {
      html += '<section class="card"><div class="tool-list">';
      list.forEach((sc, i) => {
        html += '<button class="res-row" data-res-edit="script" data-index="' + i + '">' +
          '<span class="res-row-main">' +
            '<span class="res-row-title">' + esc(sc.name || ('脚本 ' + (i + 1))) + '</span>' +
            '<span class="res-row-sub">' + (sc.enabled ? '已启用' : '未启用') + ' · ' + ((sc.content || '').length) + ' 字符</span>' +
          '</span>' + svg('edit', 'res-row-edit') +
          '</button>';
      });
      html += '</div></section>';
    }
    html += '<div class="res-note">示例：function main(config) { config["mixed-port"] = 7890; return config; }</div></div>';
    el('view').innerHTML = html;
  }

  function openScriptModal(index) {
    const list = state.resources.scripts || (state.resources.scripts = []);
    const editing = index >= 0 && list[index] ? list[index] : null;
    const current = editing || { name: '', enabled: true, content: '' };
    openModal(editing ? '编辑脚本' : '添加脚本',
      '<div class="field"><label class="field-label">名称</label>' +
      '<input class="input" id="scriptName" placeholder="例如：改写端口" value="' + esc(current.name) + '"></div>' +
      '<label class="check-line"><input type="checkbox" id="scriptEnabled"' + (current.enabled ? ' checked' : '') + '>启用</label>' +
      '<div class="field"><label class="field-label">脚本内容（JS）</label>' +
      '<textarea class="textarea" id="scriptContent" spellcheck="false" placeholder="function main(config) { return config; }"></textarea></div>' +
      '<div class="modal-actions">' +
      (editing ? '<button class="btn danger" id="scriptDelete">删除</button>' : '<button class="btn" id="scriptCancel">取消</button>') +
      '<button class="btn primary" id="scriptSave">保存</button></div>'
    );
    el('scriptContent').value = current.content || '';
    const cancelBtn = el('scriptCancel');
    if (cancelBtn) cancelBtn.addEventListener('click', closeModal);
    const delBtn = el('scriptDelete');
    if (delBtn) delBtn.addEventListener('click', async () => {
      list.splice(index, 1);
      closeModal();
      await saveResources();
    });
    el('scriptSave').addEventListener('click', async () => {
      const name = el('scriptName').value.trim();
      const content = el('scriptContent').value;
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
      const item = { name: name, enabled: el('scriptEnabled').checked, content: content };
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
    setTheme(state.theme);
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
    }, 1600);
  }

  init();
})();
