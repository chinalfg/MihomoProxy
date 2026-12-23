// 适配 dance-rs (Rust) 内核的精简覆写脚本
// 用法：配置 → 长按当前配置 → 扩展 → 脚本 → 新建，粘贴后启用
// 说明：dance-rs 不支持 RULE-SET / rule-providers / include-all / dns 出站，
//       本脚本用内联规则替代，代理组自动列出订阅中的所有节点。
function main(config) {
  config["mixed-port"] = 7890;
  config["mode"] = "rule";
  config["ipv6"] = true;
  config["log-level"] = "info";

  // DNS：dance-rs 识别 enhanced-mode: fake-ip，也识别 fake-ip: true
  config["dns"] = {
    enable: true,
    listen: "127.0.0.1:1053",
    "enhanced-mode": "fake-ip",
    "fake-ip": true,
    "fake-ip-range": "198.18.0.1/16",
    "fake-ip-filter": [
      "*.lan",
      "localhost",
      "*.local",
      "+.msftconnecttest.com",
      "+.msftncsi.com"
    ],
    nameserver: ["223.5.5.5", "119.29.29.29"],
    fallback: ["8.8.8.8", "1.1.1.1"]
  };

  // 只保留 dance-rs 支持的节点（剔除 dns/hysteria2/wireguard/tuic 等）
  var supported = { direct: 1, ss: 1, shadowsocks: 1, socks5: 1, http: 1, vmess: 1, vless: 1, trojan: 1 };
  var proxies = config["proxies"] || [];
  var kept = [];
  var names = [];
  for (var i = 0; i < proxies.length; i++) {
    var p = proxies[i];
    if (p && supported[String(p.type || "").toLowerCase()]) {
      kept.push(p);
      if (p.name) names.push(p.name);
    }
  }
  config["proxies"] = kept;

  config["proxy-groups"] = [
    { name: "国外代理", type: "select", proxies: names },
    { name: "国内直连", type: "select", proxies: ["DIRECT"] },
    { name: "广告出口", type: "select", proxies: ["DIRECT", "REJECT"] },
    { name: "漏网之鱼", type: "select", proxies: ["国外代理", "国内直连"] }
  ];

  config["rules"] = [
    "DOMAIN-SUFFIX,lan,国内直连",
    "DOMAIN-KEYWORD,baidu,国内直连",
    "DOMAIN-KEYWORD,qq.com,国内直连",
    "DOMAIN-SUFFIX,edu.cn,国内直连",
    "DOMAIN-SUFFIX,googletagmanager.com,广告出口",
    "DOMAIN-SUFFIX,doubleclick.net,广告出口",
    "DOMAIN-SUFFIX,googlesyndication.com,广告出口",
    "GEOIP,CN,国内直连",
    "MATCH,漏网之鱼"
  ];

  return config;
}
