// 延迟测速地址设置：内置统一 http://1.1.1.1/generate_204，不分国内外；
// 本脚本只在设置页提供「延迟测试地址」自定义入口（留空恢复内置）。
(function () {
  "use strict";

  function showToast(msg) {
    const el = document.getElementById("toast");
    if (!el) return;
    el.textContent = msg;
    el.classList.add("show");
    setTimeout(() => el.classList.remove("show"), 2400);
  }

  function esc(s) {
    return String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;")
      .replace(/>/g, "&gt;").replace(/"/g, "&quot;");
  }

  let customUrl = "";
  fetch("/api/delay-probe")
    .then((r) => (r.ok ? r.json() : null))
    .then((d) => { if (d) customUrl = String(d.url || ""); })
    .catch(() => {});

  function label() {
    return customUrl || "内置（1.1.1.1）";
  }

  // 在「延迟测试超时」行后注入「延迟测试地址」行（设置页每次重绘都需补回）。
  // 注意：本函数由 MutationObserver 触发，自己改 DOM 必须防自触发——
  // 旧版每次都无条件给已有行的 val 赋 textContent（哪怕值相同也会替换
  // 文本节点产生 mutation），observer 被自己无限唤醒，主线程 100% 空转，
  // 页面点不动、电量狂掉。修复：值没变不写；写 DOM 时先断开 observer。
  let injecting = false;
  function injectSettingRow() {
    if (injecting) return;
    const anchor = document.querySelector('[data-pref="delay-timeout"]');
    if (!anchor || !anchor.parentElement) return;
    const existing = anchor.parentElement.querySelector('[data-pref="delay-url"]');
    if (existing) {
      const val = existing.querySelector(".bb-param-val");
      const text = esc(label()) + " ›";
      if (val && val.textContent !== text) {
        injecting = true;
        observer.disconnect();
        val.textContent = text;
        observer.observe(document.documentElement, { childList: true, subtree: true });
        injecting = false;
      }
      return;
    }
    injecting = true;
    observer.disconnect();
    try {
      const icon = anchor.querySelector(".bb-param-ic");
      const row = document.createElement("div");
      row.className = "bb-param-row";
      row.setAttribute("data-pref", "delay-url");
      row.setAttribute("role", "button");
      row.innerHTML =
        '<span class="bb-param-ic">' + (icon ? icon.innerHTML : "") + "</span>" +
        '<span class="bb-param-name">延迟测试地址</span>' +
        '<span class="bb-param-val">' + esc(label()) + " ›</span>";
      row.addEventListener("click", (e) => {
        e.stopPropagation();
        const input = prompt("延迟测试地址（留空用内置 http://1.1.1.1/generate_204）", customUrl);
        if (input === null) return;
        const v = String(input).trim();
        fetch("/api/delay-probe", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ url: v }),
        })
          .then(async (r) => {
            const d = await r.json().catch(() => ({}));
            if (!r.ok) throw new Error(d.detail || "保存失败");
            customUrl = String(d.url || "");
            const val = row.querySelector(".bb-param-val");
            if (val) val.textContent = esc(label()) + " ›";
            showToast(customUrl ? "测速地址已设为 " + customUrl : "已恢复内置测速地址 1.1.1.1");
          })
          .catch((err) => showToast(err.message || "保存失败"));
      });
      anchor.insertAdjacentElement("afterend", row);
    } finally {
      observer.observe(document.documentElement, { childList: true, subtree: true });
      injecting = false;
    }
  }

  const observer = new MutationObserver(injectSettingRow);
  observer.observe(document.documentElement, { childList: true, subtree: true });
  injectSettingRow();
})();
