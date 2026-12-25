function main(config) {
  // ---------- 基础 ----------
  config["mixed-port"] = 7890;
  config["mode"] = "Rule";
  config["bind-address"] = "*";
  config["ipv6"] = true;
  config["allow-lan"] = true;
  config["unified-delay"] = false;
  config["tcp-concurrent"] = true;
  config["log-level"] = "error";
  config["find-process-mode"] = "always";
  config["external-controller"] = "0.0.0.0:9090";
  config["external-ui"] = "./dashboard";
  config["profile"] = {
    "store-selected": true,
    "store-fake-ip": true
  };

  // ---------- 嗅探 ----------
  config["sniffer"] = {
    enable: true,
    "override-destination": false,
    sniff: {
      HTTP: { ports: [80, "8080-8880"], "override-destination": true },
      TLS: { ports: [443, 8443] },
      QUIC: { ports: [443, 8443] }
    }
  };

  // ---------- TUN ----------
  config["tun"] = {
    enable: true,
    device: "meta",
    stack: "smoltcp",
    "dns-hijack": ["any:53", "tcp://any:53"],
    "udp-timeout": 300,
    "auto-route": true,
    "auto-redirect": false,
    "auto-detect-interface": true,
    "strict-route": false
  };

  // ---------- DNS ----------
  // 注意：内核的 fake-ip-filter / nameserver-policy 只认纯域名后缀（不带 *. 或 +.）
  var cnDomains = [
    "cn", "baidu.com", "qq.com", "taobao.com", "tmall.com", "jd.com",
    "aliyun.com", "alibaba.com", "douyin.com", "bilibili.com", "163.com",
    "126.com", "sina.com.cn", "weibo.com", "xiaomi.com", "mi.com",
    "huawei.com", "dingtalk.com", "ctyun.cn", "chinanet.cn"
  ];
  var nameserverPolicy = {};
  for (var i = 0; i < cnDomains.length; i++) {
    nameserverPolicy[cnDomains[i]] = ["223.5.5.5"];
  }

  config["dns"] = {
    enable: true,
    ipv6: true,
    listen: "0.0.0.0:1053",
    "enhanced-mode": "fake-ip",
    "fake-ip-range": "198.18.0.1/16",
    "fake-ip-filter": [
      "localhost", "lan", "local", "home", "internal",
      "msftconnecttest.com", "msftncsi.com"
    ].concat(cnDomains),
    "nameserver-policy": nameserverPolicy,
    nameserver: ["8.8.8.8"],
    fallback: ["223.5.5.5"]
  };

  // ---------- DNS Hijack 出站与订阅节点收集 ----------
  var proxies = config["proxies"] || [];
  var hasDnsHijack = false;
  var names = [];
  for (var j = 0; j < proxies.length; j++) {
    var p = proxies[j];
    if (!p || !p.name) continue;
    var kind = String(p.type || "").toLowerCase();
    if (kind === "dns") {
      if (p.name === "DNS_Hijack") hasDnsHijack = true;
      continue;
    }
    if (p.name !== "DIRECT" && p.name !== "REJECT" && names.indexOf(p.name) < 0) {
      names.push(p.name);
    }
  }
  if (!hasDnsHijack) {
    proxies.push({ name: "DNS_Hijack", type: "dns" });
  }
  config["proxies"] = proxies;
  if (names.length === 0) names.push("DIRECT");

  // ---------- 代理组 ----------
  config["proxy-groups"] = [
    {
      name: "国外代理",
      type: "select",
      proxies: names,
      icon: "https://v6.gh-proxy.org/https://raw.githubusercontent.com/Koolson/Qure/refs/heads/master/IconSet/Color/Proxy.png"
    },
    {
      name: "国内直连",
      type: "select",
      proxies: ["DIRECT"],
      icon: "https://v6.gh-proxy.org/https://raw.githubusercontent.com/Koolson/Qure/refs/heads/master/IconSet/Color/China.png"
    },
    {
      name: "广告出口",
      type: "select",
      proxies: ["REJECT", "PASS"],
      icon: "https://v6.gh-proxy.org/https://raw.githubusercontent.com/Koolson/Qure/refs/heads/master/IconSet/Color/Reject.png"
    },
    {
      name: "漏网之鱼",
      type: "select",
      proxies: ["国外代理", "国内直连"],
      icon: "https://v6.gh-proxy.org/https://raw.githubusercontent.com/Koolson/Qure/refs/heads/master/IconSet/Color/Final.png"
    }
  ];

  // ---------- 规则集 ----------
  config["rule-providers"] = {
    "广告域名": {
      type: "http", behavior: "domain", format: "mrs", interval: 86400,
      path: "./rule_provider/ads.mrs",
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/releases/download/mihomo-ruleset/ads.mrs",
      proxy: "DIRECT"
    },
    "Fake-IP-Filter": {
      type: "http", behavior: "domain", format: "mrs", interval: 86400,
      path: "./rule_provider/Fake-IP-Filter.mrs",
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/raw/refs/heads/mihomo-ruleset/fakeip-filter.mrs",
      proxy: "DIRECT"
    },
    "proxy_domain": {
      type: "http", behavior: "domain", format: "mrs", interval: 86400,
      path: "./rule_provider/proxy_domain.mrs",
      url: "https://v6.gh-proxy.org/https://github.com/DustinWin/ruleset_geodata/raw/refs/heads/mihomo-ruleset/proxy.mrs",
      proxy: "DIRECT"
    },
    "cn_ip": {
      type: "http", behavior: "ipcidr", format: "mrs", interval: 86400,
      path: "./rule_provider/cn_ip.mrs",
      url: "https://v6.gh-proxy.org/https://github.com/MetaCubeX/meta-rules-dat/raw/refs/heads/meta/geo/geoip/cn.mrs",
      proxy: "DIRECT"
    },
    "private_ip": {
      type: "http", behavior: "ipcidr", format: "mrs", interval: 86400,
      path: "./rule_provider/private_ip.mrs",
      url: "https://v6.gh-proxy.org/https://github.com/MetaCubeX/meta-rules-dat/raw/refs/heads/meta/geo/geoip/private.mrs",
      proxy: "DIRECT"
    },
    "cn_domain": {
      type: "http", behavior: "domain", format: "mrs", interval: 86400,
      path: "./rule_provider/cn_domain.mrs",
      url: "https://v6.gh-proxy.org/https://github.com/MetaCubeX/meta-rules-dat/raw/refs/heads/meta/geo/geosite/cn.mrs",
      proxy: "DIRECT"
    },
    "private_domain": {
      type: "http", behavior: "domain", format: "mrs", interval: 86400,
      path: "./rule_provider/private_domain.mrs",
      url: "https://v6.gh-proxy.org/https://github.com/MetaCubeX/meta-rules-dat/raw/refs/heads/meta/geo/geosite/private.mrs",
      proxy: "DIRECT"
    }
  };

  // ---------- 规则 ----------
  config["rules"] = [
    "DST-PORT,53,DNS_Hijack",
    "RULE-SET,广告域名,广告出口",
    "RULE-SET,proxy_domain,国外代理",
    "OR,((RULE-SET,cn_ip),(RULE-SET,cn_domain),(RULE-SET,private_ip),(RULE-SET,private_domain)),国内直连",
    "MATCH,漏网之鱼"
  ];

  return config;
}
