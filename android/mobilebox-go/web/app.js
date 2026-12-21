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
    toolsTab: 'connections',
    tools: { connections: null, rules: null },
    logs: [],
    logsLoaded: false,
    proxyGroups: [],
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

  function renderTabbar() {
    $('#tabbar').innerHTML = TABS.map((t) =>
      '<button class="tab-item ' + (state.tab === t.id ? 'active' : '') + '" data-tab="' + t.id + '">' +
      svg(t.icon) + '<span>' + t.label + '</span></button>'
    ).join('');
  }

  function renderHeader() {
    const titles = {
      home: ['主页', '内核运行状态'],
      proxies: ['代理', '切换代理组与节点'],
      profiles: ['配置', '订阅与本地 YAML 配置'],
      tools: ['工具', '连接、规则、日志与内核设置'],
    };
    const info = titles[state.tab] || ['主页', ''];
    const version = state.overview && state.overview.version ? state.overview.version : '—';
    let sub = info[1];
    if (state.tab === 'home') sub = '内核运行状态 · ' + version;
    let actions = '';
    if (state.tab === 'home') {
      actions =
        '<button class="round-btn" data-head="logs" title="日志">' + svg('doc') + '</button>' +
        '<button class="round-btn" data-head="settings" title="设置">' + svg('gear') + '</button>';
    }
    actions += '<button class="round-btn" data-head="theme" title="切换主题">' + svg('moon') + '</button>';
    $('#pageHead').innerHTML =
      '<div><h1 class="page-title">' + info[0] + '</h1><p class="page-sub">' + esc(sub) + '</p></div>' +
      '<div class="head-actions">' + actions + '</div>';
  }

  function renderHome() {
    return '' +
      '<div class="stack">' +
        '<section class="card core-card">' +
          '<div class="core-top">' +
            '<span class="status-pill" id="coreStatus"><span class="dot"></span><span id="coreStatusText">连接中</span></span>' +
            '<button class="gear-btn" id="coreToggle" title="启动 / 停止内核">' + svg('pause') + '</button>' +
          '</div>' +
          '<div class="mini-pills">' +
            '<span class="mini-pill" id="pillPid">PID —</span>' +
            '<span class="mini-pill" id="pillCpu">CPU —</span>' +
            '<span class="mini-pill" id="pillMem">MEM —</span>' +
          '</div>' +
          '<div class="tiles-3">' +
            '<div class="tile"><div class="tile-label">运行时长</div><div class="tile-value" id="tileUptime">00:00:00</div></div>' +
            '<div class="tile"><div class="tile-label">混合端口</div><div class="tile-value" id="tilePort">—</div></div>' +
            '<div class="tile"><div class="tile-label">代理模式</div><div class="tile-value" id="tileMode">—</div></div>' +
          '</div>' +
        '</section>' +

        '<section class="card">' +
          '<div class="card-head">' +
            '<h2 class="card-title">网络状态</h2>' +
            '<button class="sm-round" id="refreshNet" title="刷新">' + svg('refresh') + '</button>' +
          '</div>' +
          '<div class="tiles-2">' +
            '<div class="tile"><div class="tile-label">下载速度</div><div class="tile-value" id="tileDownSpeed">0 B/s</div></div>' +
            '<div class="tile"><div class="tile-label">上传速度</div><div class="tile-value" id="tileUpSpeed">0 B/s</div></div>' +
            '<div class="tile"><div class="tile-label">累计下载</div><div class="tile-value" id="tileDownTotal">0 B</div></div>' +
            '<div class="tile"><div class="tile-label">累计上传</div><div class="tile-value" id="tileUpTotal">0 B</div></div>' +
          '</div>' +
          '<div class="egress" id="egressBox">' +
            '<div class="egress-row"><div class="egress-label">国内出口</div><div class="egress-value" id="egressDirect">正在获取…</div></div>' +
            '<div class="egress-row"><div class="egress-label">国外出口</div><div class="egress-value" id="egressProxied">正在获取…</div></div>' +
          '</div>' +
        '</section>' +

        '<section class="card quota-card">' +
          '<div class="card-head">' +
            '<h2 class="card-title">通用流量</h2>' +
            '<div class="row gap-6">' +
              '<button class="icon-btn" id="quotaEdit" title="设置配额">' + svg('edit') + '</button>' +
              '<button class="sm-round" id="quotaRefresh" title="刷新配额">' + svg('refresh') + '</button>' +
            '</div>' +
          '</div>' +
          '<div class="quota-line"><span class="quota-used" id="quotaText">—</span>' +
          '<span class="quota-total" id="quotaTotal"></span></div>' +
          '<div class="bar"><i id="quotaBar" style="width:0%"></i></div>' +
          '<div class="bar-foot"><span id="quotaLeft">—</span><span id="quotaExpire"></span></div>' +
          '<div class="card-note" id="quotaNote">正在读取订阅流量信息…</div>' +
        '</section>' +

        '<section class="card">' +
          '<div class="card-head"><h2 class="card-title">实时会话</h2></div>' +
          '<div class="session-big"><span class="num" id="tileConns">0</span><span class="unit">个活动连接</span></div>' +
          '<div class="card-note" id="sessionNote">当前配置：—</div>' +
        '</section>' +
      '</div>';
  }

  function el(id) { return document.getElementById(id); }

  function updateHome() {
    const ov = state.overview;
    if (!ov || state.tab !== 'home') return;
    const running = !!ov.running;
    const status = el('coreStatus');
    if (status) {
      status.classList.toggle('off', !running);
      el('coreStatusText').textContent = running ? '运行中' : '已停止';
      el('coreToggle').innerHTML = running ? svg('pause') : svg('play');
    }
    el('pillPid').textContent = 'PID ' + (ov.pid || '—');
    el('pillCpu').textContent = 'CPU ' + (running ? (ov.cpu || 0).toFixed(1) + '%' : '—');
    el('pillMem').textContent = 'MEM ' + (running ? (ov.mem_mib || 0) + ' MiB' : '—');
    el('tileUptime').textContent = fmtUptime(ov.uptime);
    const cfg = ov.configs || {};
    el('tilePort').textContent = String(cfg['mixed-port'] || cfg.port || '—');
    el('tileMode').textContent = modeLabel(cfg.mode);
    el('tileDownSpeed').textContent = fmtSpeed(state.speeds.down);
    el('tileUpSpeed').textContent = fmtSpeed(state.speeds.up);
    el('tileDownTotal').textContent = fmtBytes(ov.downloadTotal);
    el('tileUpTotal').textContent = fmtBytes(ov.uploadTotal);
    el('tileConns').textContent = String(ov.connections || 0);
    el('sessionNote').textContent = '当前配置：' + (ov.active || '—');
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
    const direct = el('egressDirect');
    const proxied = el('egressProxied');
    if (!direct || !proxied) return;
    const data = state.egress;
    if (!data) {
      direct.textContent = '正在获取…';
      proxied.textContent = '正在获取…';
      return;
    }
    const fill = (node, item) => {
      if (!item) { node.innerHTML = '<span class="muted">未获取到出口信息</span>'; return; }
      node.innerHTML = esc(item.label || '未知位置') + '<div class="egress-ip">' + esc(item.ip || '—') + '</div>';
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
    const text = el('quotaText');
    if (!text) return;
    const q = state.quota;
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

  function renderProxies() {
    if (state.tab !== 'proxies') return;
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
    let html = '<div class="stack">';
    html += '<div class="card"><div class="card-head"><h2 class="card-title">代理模式</h2></div>' +
      '<div class="segmented mt-14" id="modeSeg">' +
      ['rule', 'global', 'direct'].map((m) =>
        '<button data-mode="' + m + '" class="' + (mode === m ? 'active' : '') + '">' + modeLabel(m) + '</button>'
      ).join('') +
      '</div></div>';
    if (!state.proxyGroups.length) {
      html += '<div class="card"><div class="empty">当前配置没有代理组，导入包含节点的订阅后即可在这里切换。</div></div>';
    }
    state.proxyGroups.forEach((g, gi) => {
      html += '<section class="card group-card" data-group="' + gi + '">' +
        '<div class="group-head">' +
          '<div class="grow"><div class="group-name">' + esc(g.name) + '</div>' +
          '<div class="group-current">当前：' + esc(g.now || '未选择') + '</div></div>' +
          '<div class="row gap-6"><span class="pill">' + esc(g.type) + '</span>' +
          '<button class="btn sm" data-test-group="' + gi + '">' + svg('bolt') + '测速</button></div>' +
        '</div><div class="node-list">';
      g.all.forEach((node, ni) => {
        const lat = state.latency[node];
        let latHtml = '';
        if (typeof lat === 'number') {
          if (lat === -1) latHtml = '<span class="pill">测试中</span>';
          else if (lat === 0) latHtml = '<span class="pill red">超时</span>';
          else if (lat < 200) latHtml = '<span class="pill green">' + lat + ' ms</span>';
          else if (lat < 500) latHtml = '<span class="pill amber">' + lat + ' ms</span>';
          else latHtml = '<span class="pill red">' + lat + ' ms</span>';
        }
        html += '<button class="node-row ' + (g.now === node ? 'selected' : '') + '" data-node="' + gi + ':' + ni + '">' +
          '<span class="node-name">' + esc(node) + '</span>' + latHtml +
          (g.now === node ? svg('check', 'check') : '') +
          '</button>';
      });
      html += '</div></section>';
    });
    html += '</div>';
    view.innerHTML = html;
  }

  async function loadProxies() {
    try {
      const data = await api('/api/mihomo/proxies');
      state.proxies = data;
      if (state.tab === 'proxies') renderProxies();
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
    items.forEach((p, i) => {
      html += '<section class="card profile-card">' +
        '<div class="row between">' +
          '<div class="grow"><div class="profile-name">' + esc(p.name) + '</div>' +
          '<div class="profile-meta">' + fmtBytes(p.size) + ' · 更新于 ' + esc(p.updated_at || '—') + '</div>' +
          (p.source_url ? '<div class="profile-meta mono">' + esc(p.source_url) + '</div>' : '') +
          '</div>' +
          '<span class="pill ' + (p.active ? 'green' : '') + '">' + (p.active ? '使用中' : '未启用') + '</span>' +
        '</div>' +
        '<div class="profile-actions">' +
          (p.active ? '' : '<button class="btn sm primary" data-profile-act="activate" data-index="' + i + '">启用</button>') +
          (p.source_url ? '<button class="btn sm" data-profile-act="refresh" data-index="' + i + '">更新订阅</button>' : '') +
          '<button class="btn sm" data-profile-act="edit" data-index="' + i + '">' + svg('edit') + '编辑 YAML</button>' +
          (p.active ? '' : '<button class="btn sm danger" data-profile-act="delete" data-index="' + i + '">' + svg('trash') + '删除</button>') +
        '</div></section>';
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

  const TOOL_TABS = [
    { id: 'connections', label: '连接' },
    { id: 'rules', label: '规则' },
    { id: 'logs', label: '日志' },
    { id: 'settings', label: '设置' },
  ];

  function renderTools() {
    if (state.tab !== 'tools') return;
    el('view').innerHTML = '<div class="stack"><div class="card"><div class="segmented" id="toolsSeg">' +
      TOOL_TABS.map((t) =>
        '<button data-toolstab="' + t.id + '" class="' + (state.toolsTab === t.id ? 'active' : '') + '">' + t.label + '</button>'
      ).join('') +
      '</div></div><div id="toolsBody"></div></div>';
    renderToolsBody();
  }

  function renderToolsBody() {
    const box = el('toolsBody');
    if (!box) return;
    if (state.toolsTab === 'connections') {
      const data = state.tools.connections;
      const list = (data && data.connections) || [];
      let html = '<section class="card"><div class="card-head"><h2 class="card-title">活动连接 · ' + list.length + '</h2>' +
        '<button class="btn sm danger" id="closeAllConns">关闭全部</button></div>';
      if (!list.length) html += '<div class="empty">当前没有活动连接</div>';
      list.forEach((c) => {
        const meta = c.metadata || {};
        const host = (meta.host || meta.destinationIP || '—') + (meta.destinationPort ? ':' + meta.destinationPort : '');
        const chain = (c.chains || []).slice().reverse().map((n) => '<span class="chain-node">' + esc(n) + '</span>').join('<span class="arrow">›</span>');
        html += '<div class="conn-item" data-conn-id="' + esc(c.id) + '">' +
          '<div class="conn-host">' + esc(host) + '</div>' +
          '<div class="conn-sub"><span class="pill blue">' + esc(meta.network || 'tcp') + '</span>' +
          '<span>' + esc(c.rule || '') + (c.rulePayload ? ' ' + esc(c.rulePayload) : '') + '</span>' +
          '<span>↓' + fmtBytes(c.download) + ' ↑' + fmtBytes(c.upload) + '</span></div>' +
          (chain ? '<div class="conn-chain">' + chain + '</div>' : '') +
          '</div>';
      });
      html += '</section>';
      box.innerHTML = html;
      const closeAll = el('closeAllConns');
      if (closeAll) closeAll.addEventListener('click', async () => {
        try { await api('/api/mihomo/connections', { method: 'DELETE' }); toast('已关闭全部连接'); await loadToolsData(); }
        catch (e) { toast(e.message); }
      });
    } else if (state.toolsTab === 'rules') {
      const rules = state.tools.rules || [];
      let html = '<section class="card"><div class="card-head"><h2 class="card-title">规则 · ' + rules.length + '</h2></div><div class="tool-list">';
      if (!rules.length) html += '<div class="empty">没有规则数据</div>';
      rules.forEach((r) => {
        html += '<div class="rule-item"><span class="rule-type">' + esc(r.type) + '</span>' +
          '<span class="rule-payload">' + esc(r.payload || '') + '</span>' +
          '<span class="rule-proxy">' + esc(r.proxy || '') + '</span></div>';
      });
      html += '</div></section>';
      box.innerHTML = html;
    } else if (state.toolsTab === 'logs') {
      box.innerHTML = '<section class="card"><div class="card-head"><h2 class="card-title">内核日志</h2>' +
        '<button class="btn sm" id="clearLogView">清空视图</button></div><div class="log-list" id="logList"></div></section>';
      renderLogs();
      const btn = el('clearLogView');
      if (btn) btn.addEventListener('click', () => { state.logs = []; renderLogs(); });
    } else {
      renderSettings(box);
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
      if (state.tab === 'tools' && state.toolsTab === 'logs') renderLogs();
    } catch (e) {
      // 忽略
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
    html += '</div><div class="card-note">更多参数可在「配置」页编辑当前 YAML。</div></section></div>';
    box.innerHTML = html;
  }

  async function loadToolsData() {
    const tab = state.toolsTab;
    try {
      if (tab === 'connections') {
        state.tools.connections = await api('/api/mihomo/connections');
      } else if (tab === 'rules') {
        const data = await api('/api/mihomo/rules');
        state.tools.rules = (data && data.rules) || [];
      } else if (tab === 'logs') {
        await loadLogs(false);
      } else {
        await refreshOverview();
      }
    } catch (e) {
      if (tab === 'connections') state.tools.connections = { connections: [] };
      if (tab === 'rules') state.tools.rules = [];
      if (tab !== 'logs' && tab !== 'settings') toast(e.message);
    }
    if (state.tab === 'tools' && state.toolsTab === tab) renderToolsBody();
  }

  function render() {
    renderTabbar();
    renderHeader();
    if (state.tab === 'home') {
      el('view').innerHTML = renderHome();
      updateHome();
      renderEgress();
      updateQuota();
    } else if (state.tab === 'proxies') {
      renderProxies();
    } else if (state.tab === 'profiles') {
      renderProfiles();
    } else if (state.tab === 'tools') {
      renderTools();
    }
  }

  function go(tab) {
    state.tab = tab;
    window.scrollTo(0, 0);
    render();
    if (tab === 'home') {
      refreshOverview();
      if (!state.egress) loadEgress(false);
      loadQuota(false);
    } else if (tab === 'proxies') {
      refreshOverview();
      loadProxies();
    } else if (tab === 'profiles') {
      loadProfiles();
    } else if (tab === 'tools') {
      loadToolsData();
    }
  }

  document.addEventListener('click', async (ev) => {
    const target = ev.target;
    const tabBtn = target.closest('[data-tab]');
    if (tabBtn) { go(tabBtn.dataset.tab); return; }

    const headBtn = target.closest('[data-head]');
    if (headBtn) {
      const act = headBtn.dataset.head;
      if (act === 'theme') { setTheme(state.theme === 'dark' ? 'light' : 'dark'); return; }
      if (act === 'logs') { state.toolsTab = 'logs'; go('tools'); return; }
      if (act === 'settings') { state.toolsTab = 'settings'; go('tools'); return; }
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

    const testBtn = target.closest('[data-test-group]');
    if (testBtn) { testGroup(Number(testBtn.dataset.testGroup)); return; }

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

    const toolTab = target.closest('[data-toolstab]');
    if (toolTab) {
      state.toolsTab = toolTab.dataset.toolstab;
      renderTools();
      loadToolsData();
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

  function init() {
    setTheme(state.theme);
    $('#modalClose').addEventListener('click', closeModal);
    $('#modal').addEventListener('click', (ev) => {
      if (ev.target && ev.target.id === 'modal') closeModal();
    });
    document.addEventListener('keydown', (ev) => {
      if (ev.key === 'Escape') closeModal();
    });
    go('home');
    let ticks = 0;
    setInterval(() => {
      if (document.hidden) return;
      ticks += 1;
      if (state.tab === 'home') {
        refreshOverview();
      } else if (state.tab === 'tools' && state.toolsTab === 'logs') {
        loadLogs(true);
      } else if (state.tab === 'tools' && state.toolsTab === 'connections') {
        if (ticks % 2 === 0) loadToolsData();
      }
    }, 1600);
  }

  init();
})();
