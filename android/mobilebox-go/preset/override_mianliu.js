// Mihomo 覆写脚本（2026-12-25 全量版）
// 用法：在 Mihomo Proxy / Clash 客户端的「覆写脚本」里导入本文件（从文件读取），
// 对订阅启用后更新订阅即可。脚本保留订阅自带 proxies，只追加 DNS_Hijack / 直连出口
// 两个内置节点，其余顶层字段（端口、DNS、嗅探、TUN、代理组、规则集、规则等）
// 全部按本脚本覆写。
// 注意：proxy-providers 里「非免订阅」的 url 原配置为空，导入前请填上你的订阅链接。

function main(config) {
  const providersBase = {
    interval: 3600,
    proxy: "订阅出口",
    "health-check": {
      enable: true,
      url: "https://www.gstatic.com/generate_204",
      interval: 86400,
      timeout: 2000,
    },
  };
  // 国内免流直连节点走国内运营商出口，连不到 gstatic，健康检查改用百度。
  const cnHealthCheck = {
    enable: true,
    url: "https://www.baidu.com",
    interval: 86400,
    timeout: 2000,
  };
  const hostOverride = {
    "override-expr": [
      '.servername = "v.qq.com"',
      ".sni = .servername",
      '(select(.network == "ws") | .["ws-opts"].headers.Host) = .servername',
      '(select(.network == "http") | .["http-opts"].headers.Host) = [.servername]',
      '(select(.network == "h2") | .["h2-opts"].headers.Host) = [.servername]',
      '(select(.network == "xhttp") | .["xhttp-opts"].headers.Host) = .servername',
      '(select(.type == "cns") | .headers.Host) = .servername',
    ],
  };
  const domainBase = {
    type: "http",
    interval: 86400,
    proxy: "订阅出口",
    behavior: "domain",
    format: "mrs",
  };
  const ipcidrBase = {
    type: "http",
    interval: 86400,
    proxy: "订阅出口",
    behavior: "ipcidr",
    format: "mrs",
  };

  config["mixed-port"] = 7890;
  config["tproxy-port"] = 7893;
  config["bind-address"] = "*";
  config["mode"] = "rule";
  config["log-level"] = "silent";
  config["find-process-mode"] = "strict";
  config["ipv6"] = true;
  config["allow-lan"] = true;
  config["unified-delay"] = true;
  config["tcp-concurrent"] = true;

  config["keep-alive-interval"] = 30;
  config["keep-alive-idle"] = 15;
  config["disable-keep-alive"] = false;

  config["external-controller"] = "0.0.0.0:9090";
  config["secret"] = "";
  config["external-ui"] = "ui";
  config["external-ui-url"] =
    "https://v6.gh-proxy.org/https://github.com/Zephyruso/zashboard/archive/refs/heads/gh-pages-no-fonts.zip";

  config["lgbm-auto-update"] = true;
  config["lgbm-update-interval"] = 72;
  config["lgbm-url"] =
    "https://v6.gh-proxy.org/https://github.com/vernesong/mihomo/releases/download/LightGBM-Model/Model-large.bin";

  config["geo-auto-update"] = true;
  config["geo-update-interval"] = 24;
  config["geox-url"] = {
    geoip: "https://testingcf.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/geoip.dat",
    geosite: "https://testingcf.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/geosite.dat",
    mmdb: "https://testingcf.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/country.mmdb",
    asn: "https://testingcf.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/GeoLite2-ASN.mmdb",
  };

  config["profile"] = {
    "store-selected": true,
    "store-fake-ip": true,
  };

  config["sniffer"] = {
    enable: true,
    sniff: {
      HTTP: { ports: [80, "8080-8880"] },
      TLS: { ports: [443, 8443] },
      QUIC: { ports: [443, 8443] },
    },
  };

  config["tun"] = {
    enable: true,
    mtu: 9000,
    device: "mihomo",
    stack: "mixed",
    "dns-hijack": ["any:53", "tcp://any:53"],
    "auto-route": true,
    "strict-route": true,
    "auto-redirect": false,
    "auto-detect-interface": true,
  };

  config["listeners"] = [
    {
      name: "ebpf-in",
      type: "ebpf",
      local: {
        enable: false,
        ipv6: true,
        "bypass-private-address": false,
      },
      shared: {
        enable: false,
        interface: ["wlan2", "br-lan", "br0"],
        ipv6: true,
        "bypass-private-address": false,
      },
    },
  ];

  config["dns"] = {
    enable: true,
    listen: "0.0.0.0:1053",
    ipv6: true,
    "respect-rules": true,
    "enhanced-mode": "fake-ip",
    "fake-ip-range": "198.18.0.1/16",
    "fake-ip-range6": "fc00::/18",
    "fake-ip-filter": ["rule-set:排除域名", "rule-set:大陆域名"],
    "nameserver-policy": {
      "rule-set:海外域名": ["https://8.8.8.8/dns-query"],
      "rule-set:大陆域名": ["https://223.5.5.5/dns-query"],
    },
    nameserver: ["https://1.1.1.1/dns-query"],
    "proxy-server-nameserver": ["https://1.12.12.12/dns-query#DNS出口"],
    "direct-nameserver": ["https://223.5.5.5/dns-query"],
  };

  config["hosts"] = {
    // 将国内镜像域名 CNAME 到 googleapis.com，修复 Google Play 下载失败问题
    "services.googleapis.cn": ["services.googleapis.com"],
  };

  // 保留订阅 proxies，只追加两个内置节点（重名先删旧的）
  const builtin = [
    { name: "DNS_Hijack", type: "dns" },
    { name: "直连出口", type: "direct" },
  ];
  const builtinNames = new Set(builtin.map((p) => p.name));
  config.proxies = (config.proxies || []).filter((p) => !builtinNames.has(p.name));
  config.proxies.push(...builtin);

  config["proxy-providers"] = {
    "百度直连": {
      type: "http",
      ...providersBase,
      "health-check": cnHealthCheck,
      url: "https://gist.githubusercontent.com/jieluojun/d4b528ee3418740112357a80e940d912/raw/BaiduDirect",
      override: { "additional-prefix": "百度直连/" },
    },
    "钉钉直连": {
      type: "http",
      ...providersBase,
      "health-check": cnHealthCheck,
      url: "https://gist.githubusercontent.com/jieluojun/d4b528ee3418740112357a80e940d912/raw/DingTalkDirect",
      override: {
        "additional-prefix": "钉钉直连/",
        "override-expr": [
          '.path = "gw.alicdn.com"',
          '(select(.type == "http") | .path) = ("@" + .path)',
        ],
      },
    },
    "CNS订阅": {
      type: "http",
      ...providersBase,
      "health-check": cnHealthCheck,
      url: "https://gist.githubusercontent.com/jieluojun/d4b528ee3418740112357a80e940d912/raw/cns",
      override: { "additional-prefix": "CNS订阅/", ...hostOverride },
    },
    "免流订阅": {
      type: "http",
      ...providersBase,
      "health-check": cnHealthCheck,
      url: "https://gist.githubusercontent.com/jieluojun/d4b528ee3418740112357a80e940d912/raw/MLSub",
      override: { "additional-prefix": "免流订阅/", ...hostOverride },
    },
    "免流节点": {
      type: "file",
      ...providersBase,
      "health-check": cnHealthCheck,
      path: "./proxies/免流节点.yaml",
      override: { "additional-prefix": "免流节点/", ...hostOverride },
    },
    "非免订阅": {
      type: "http",
      ...providersBase,
      url: "", // 原配置为空，需用户填订阅链接
      override: { "additional-prefix": "非免订阅/", "dialer-proxy": "链式代理" },
    },
    "非免节点": {
      type: "file",
      ...providersBase,
      path: "./proxies/非免节点.txt",
      override: { "additional-prefix": "非免节点/", "dialer-proxy": "链式代理" },
    },
  };

  const cnFilter =
    "江苏|浙江|杭州|常州|南京|北京|上海|广东|广州|苏州|杭州|福州|扬州|贵州|兰州|徐州|郑州|广西|河南|河北|重庆|南宁|宿迁|沈阳|四川|安徽|深圳|辽宁|济南|九江|长沙|昆明|武汉|陕西|西宁|芜湖|天津|南昌|成都|山西|太原|保定|湖南|湖北|德阳|山东|十堰|青岛|合肥|云南|西安|内蒙古|青海";

  config["proxy-groups"] = [
    {
      name: "国外出口",
      type: "select",
      proxies: ["香港", "台湾", "日本", "韩国", "新加坡", "美国", "其它"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/Global.png",
    },
    {
      name: "国内出口",
      type: "select",
      proxies: ["百度直连", "钉钉直连", "中国", "直连出口"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/China.png",
    },
    {
      name: "百度直连",
      type: "select",
      use: ["百度直连"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/baidu.png",
    },
    {
      name: "钉钉直连",
      type: "select",
      use: ["钉钉直连"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/dingtalk.png",
    },
    {
      name: "游戏UDP",
      type: "select",
      proxies: ["中国", "直连出口"],
      use: ["CNS订阅"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/GAME.png",
    },
    {
      name: "全部UDP",
      type: "select",
      proxies: ["PASS", "中国", "直连出口"],
      use: ["CNS订阅"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/Kache.png",
    },
    {
      name: "链式代理",
      type: "select",
      use: ["免流订阅"],
      proxies: ["百度直连", "钉钉直连"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/Final.png",
    },
    {
      name: "订阅出口",
      type: "select",
      proxies: ["国外出口", "国内出口", "直连出口"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/Skicat.png",
    },
    {
      name: "DNS出口",
      type: "select",
      proxies: ["百度直连", "钉钉直连"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/Static.png",
    },
    {
      name: "广告出口",
      type: "select",
      proxies: ["PASS", "REJECT"],
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/Adblock.png",
    },
    {
      name: "中国",
      type: "select",
      "include-all": true,
      "exclude-type": "direct|Http|Cns",
      filter: cnFilter,
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/CN.png",
    },
    {
      name: "香港",
      type: "select",
      "include-all": true,
      "exclude-type": "direct",
      filter: "(?i)港|hk|hongkong|hong kong",
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/HK.png",
    },
    {
      name: "台湾",
      type: "select",
      "include-all": true,
      "exclude-type": "direct",
      filter: "(?i)台|tw|taiwan",
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/TW.png",
    },
    {
      name: "日本",
      type: "select",
      "include-all": true,
      "exclude-type": "direct",
      filter: "(?i)日|jp|japan",
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/JP.png",
    },
    {
      name: "韩国",
      type: "select",
      "include-all": true,
      "exclude-type": "direct",
      filter: "(?i)韩|kr|korea",
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/KR.png",
    },
    {
      name: "新加坡",
      type: "select",
      "include-all": true,
      "exclude-type": "direct",
      filter: "(?i)新|sg|singapore",
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/SG.png",
    },
    {
      name: "美国",
      type: "select",
      "include-all": true,
      "exclude-type": "direct",
      filter: "(?i)美|us|unitedstates|united states",
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/US.png",
    },
    {
      name: "其它",
      type: "select",
      "include-all": true,
      "exclude-type": "direct|dns",
      "exclude-filter":
        "(?i)🇭🇰|🇨🇳|🇯🇵|🇰🇷|🇸🇬|🇺🇸|港|hk|hongkong|台|tw|taiwan|日|jp|japan|韩|kr|korea|新|sg|singapore|美|us|unitedstates|" +
        cnFilter,
      icon: "https://fastly.jsdelivr.net/gh/Orz-3/mini@master/Color/XD.png",
    },
  ];

  config["rule-providers"] = {
    "排除域名": {
      ...domainBase,
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/releases/download/mihomo-ruleset/fakeip-filter.mrs",
    },
    "广告域名": {
      ...domainBase,
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/releases/download/mihomo-ruleset/ads.mrs",
    },
    "谷歌FCM": {
      ...domainBase,
      url: "https://v6.gh-proxy.org/https://github.com/MetaCubeX/meta-rules-dat/raw/meta/geo/geosite/googlefcm.mrs",
    },
    "海外域名": {
      ...domainBase,
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/releases/download/mihomo-ruleset/proxy.mrs",
    },
    "大陆域名": {
      ...domainBase,
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/releases/download/mihomo-ruleset/cn.mrs",
    },
    "本机地址": {
      ...ipcidrBase,
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/releases/download/mihomo-ruleset/privateip.mrs",
    },
    "大陆地址": {
      ...ipcidrBase,
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/releases/download/mihomo-ruleset/cnip.mrs",
    },
  };

  config["rules"] = [
    "DST-PORT,53,DNS_Hijack",
    "AND,(NETWORK,UDP),(OR,(DST-PORT,443/3478/5349/19302),(RULE-SET,本机地址)),REJECT",
    "DOMAIN-REGEX,(wswup.cdn.huya.com)|(cdnws.api.huya.com)|(p2p)|(stun)|(pcdn)|(mcdn)|(torrent)|(tracker)|(httpdns),REJECT-DROP",
    "RULE-SET,广告域名,广告出口",
    "RULE-SET,海外域名,国外出口",
    "AND,(NETWORK,UDP),(PROCESS-NAME-REGEX,(com.tencent.tmgp.sgame)|(com.tencent.tmgp.cf)),游戏UDP",
    "NETWORK,UDP,全部UDP",
    "RULE-SET,大陆域名,国内出口",
    "RULE-SET,大陆地址,国内出口",
    "RULE-SET,本机地址,直连出口",
    "MATCH,国外出口",
    "MATCH,REJECT",
  ];

  return config;
}
