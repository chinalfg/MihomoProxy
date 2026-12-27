import json
from pathlib import Path

import requests
import yaml
from fastapi import HTTPException

from core_ctl import CFG, core

RES = CFG / "resources.json"

NO_RESOLVE_TYPES = {"IP-CIDR", "IP-CIDR6", "IP-ASN", "GEOIP", "RULE-SET"}

try:  # scripts need a JS engine; the desktop bundle ships quickjs when available
    import quickjs
except Exception:  # pragma: no cover
    quickjs = None


def empty_resources():
    return {
        "added_rules": [],
        "scripts": [],
        "proxies": "",
        "proxy_groups": "",
        "rule_providers": [],
        "filters": [],
        "icon_sets": [],
        "disabled_global_rules": [],
    }


def _empty_file():
    return {"version": 1, "profiles": {}, "global_rules": []}


def load_file():
    try:
        data = json.loads(RES.read_text(encoding="utf-8"))
        if not isinstance(data, dict):
            return _empty_file()
        if not isinstance(data.get("profiles"), dict):
            data["profiles"] = {}
        if not isinstance(data.get("global_rules"), list):
            data["global_rules"] = []
        data.setdefault("version", 1)
        return data
    except Exception:
        return _empty_file()


def save_file(data):
    RES.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def get_resources(name):
    data = load_file()
    raw = data["profiles"].get(name) or {}
    out = empty_resources()
    if isinstance(raw, dict):
        for key in out:
            if key in raw:
                out[key] = raw[key]
    return normalize(out)


def save_resources(name, res):
    data = load_file()
    if is_empty(res):
        data["profiles"].pop(name, None)
    else:
        data["profiles"][name] = res
    save_file(data)


def rename(old_name, new_name):
    if not old_name or not new_name or old_name == new_name:
        return
    data = load_file()
    if old_name not in data["profiles"]:
        return
    data["profiles"][new_name] = data["profiles"].pop(old_name)
    save_file(data)


def forget(name):
    data = load_file()
    if name in data["profiles"]:
        data["profiles"].pop(name, None)
        save_file(data)


def is_empty(res):
    return (
        not res.get("added_rules")
        and not res.get("scripts")
        and not (res.get("proxies") or "").strip()
        and not (res.get("proxy_groups") or "").strip()
        and not res.get("rule_providers")
        and not res.get("filters")
        and not res.get("icon_sets")
        and not res.get("disabled_global_rules")
    )


def normalize_added_rules(rules):
    out = []
    for rule in rules or []:
        if not isinstance(rule, dict):
            continue
        pos = str(rule.get("position") or "prepend").strip().lower()
        if pos not in ("prepend", "append"):
            pos = "prepend"
        out.append({
            "type": str(rule.get("type") or "").strip().upper(),
            "value": str(rule.get("value") or "").strip(),
            "target": str(rule.get("target") or "").strip(),
            "no_resolve": bool(rule.get("no_resolve")),
            "position": pos,
        })
    return out


def validate_added_rules(rules, label="附加规则"):
    # Values may contain commas so logic rules like AND,((NETWORK,UDP),...)
    # are accepted; types and targets stay comma-free.
    for i, rule in enumerate(rules):
        if not rule["type"] or not rule["value"] or not rule["target"]:
            raise HTTPException(status_code=400, detail="第 %d 条%s缺少类型、内容或目标" % (i + 1, label))
        if "," in rule["type"] + rule["target"] or "\n" in rule["type"] + rule["target"]:
            raise HTTPException(status_code=400, detail="第 %d 条%s的类型和目标不能包含逗号或换行" % (i + 1, label))
        if "\n" in rule["value"] or "\r" in rule["value"]:
            raise HTTPException(status_code=400, detail="第 %d 条%s的内容不能包含换行" % (i + 1, label))


def load_global_rules():
    data = load_file()
    return normalize_added_rules(data.get("global_rules"))


def save_global_rules(rules):
    data = load_file()
    data["global_rules"] = rules
    save_file(data)


def load_global_override():
    ov = load_file().get("global_override")
    return ov if isinstance(ov, dict) else None


def save_global_override(ov):
    data = load_file()
    if isinstance(ov, dict):
        data["global_override"] = ov
    else:
        data.pop("global_override", None)
    save_file(data)


def builtin_overrides():
    """桌面版不随包分发免流/不免流完整配置。"""
    return []


def available_override_scripts():
    data = load_file()
    out, seen = [], set()
    for pr in (data.get("profiles") or {}).values():
        if not isinstance(pr, dict):
            continue
        for script in pr.get("scripts") or []:
            if not isinstance(script, dict):
                continue
            name = str(script.get("name") or "").strip()
            content = str(script.get("content") or "")
            key = (name, content)
            if key in seen:
                continue
            seen.add(key)
            out.append({
                "name": name,
                "enabled": bool(script.get("enabled", True)),
                "content": content,
            })
    return out


def enabled_global_rules(disabled):
    skip = set(disabled or [])
    return [rule for i, rule in enumerate(load_global_rules()) if i not in skip]


def normalize(res):
    out = empty_resources()
    if not isinstance(res, dict):
        return out
    out["added_rules"] = normalize_added_rules(res.get("added_rules"))
    for idx in res.get("disabled_global_rules") or []:
        try:
            out["disabled_global_rules"].append(int(idx))
        except (TypeError, ValueError):
            continue
    for item in res.get("scripts") or []:
        if not isinstance(item, dict):
            continue
        out["scripts"].append({
            "name": str(item.get("name") or "").strip(),
            "enabled": bool(item.get("enabled", True)),
            "content": str(item.get("content") or ""),
        })
    out["proxies"] = str(res.get("proxies") or "").strip()
    out["proxy_groups"] = str(res.get("proxy_groups") or "").strip()
    for item in res.get("rule_providers") or []:
        if not isinstance(item, dict):
            continue
        out["rule_providers"].append({
            "name": str(item.get("name") or "").strip(),
            "type": (str(item.get("type") or "http").strip().lower()),
            "behavior": (str(item.get("behavior") or "classical").strip().lower()),
            "format": (str(item.get("format") or "yaml").strip().lower()),
            "url": str(item.get("url") or "").strip(),
            "path": str(item.get("path") or "").strip(),
            "interval": int(item.get("interval") or 0),
            "payload": [str(line) for line in (item.get("payload") or [])],
        })
    for item in res.get("filters") or []:
        if not isinstance(item, dict):
            continue
        out["filters"].append({
            "label": str(item.get("label") or "").strip(),
            "regex": str(item.get("regex") or "").strip(),
        })
    for item in res.get("icon_sets") or []:
        if not isinstance(item, dict):
            continue
        icons = []
        for icon in item.get("icons") or []:
            if not isinstance(icon, dict):
                continue
            icons.append({
                "name": str(icon.get("name") or "").strip(),
                "url": str(icon.get("url") or "").strip(),
            })
        out["icon_sets"].append({
            "name": str(item.get("name") or "").strip(),
            "url": str(item.get("url") or "").strip(),
            "icons": icons,
        })
    return out


def validate(res):
    validate_added_rules(res.get("added_rules") or [], "附加规则")
    if res.get("proxies"):
        parse_items("proxies", res["proxies"], "自定义代理")
    if res.get("proxy_groups"):
        parse_items("proxy-groups", res["proxy_groups"], "自定义代理组")
    seen = set()
    for i, rp in enumerate(res.get("rule_providers") or []):
        if not rp["name"]:
            raise HTTPException(status_code=400, detail="第 %d 个规则集缺少名称" % (i + 1))
        if "," in rp["name"] or "\n" in rp["name"]:
            raise HTTPException(status_code=400, detail="规则集名称「%s」不能包含逗号或换行" % rp["name"])
        if rp["name"] in seen:
            raise HTTPException(status_code=400, detail="规则集名称「%s」重复" % rp["name"])
        seen.add(rp["name"])
        if rp["type"] == "http" and not rp["url"]:
            raise HTTPException(status_code=400, detail="规则集「%s」缺少 URL" % rp["name"])
        if rp["type"] == "file" and not rp["path"]:
            raise HTTPException(status_code=400, detail="规则集「%s」缺少文件路径" % rp["name"])
        if rp["type"] == "inline" and not rp["payload"]:
            raise HTTPException(status_code=400, detail="规则集「%s」缺少内联内容" % rp["name"])
        if rp["type"] not in ("http", "file", "inline"):
            raise HTTPException(status_code=400, detail="规则集「%s」的类型只支持 http / file / inline" % rp["name"])
        if rp["behavior"] not in ("classical", "domain", "ipcidr"):
            raise HTTPException(status_code=400, detail="规则集「%s」的 behavior 只支持 classical / domain / ipcidr" % rp["name"])
        if rp["format"] not in ("yaml", "text", "mrs"):
            raise HTTPException(status_code=400, detail="规则集「%s」的格式只支持 yaml / text / mrs" % rp["name"])
    for i, f in enumerate(res.get("filters") or []):
        if not f["label"] or not f["regex"]:
            raise HTTPException(status_code=400, detail="第 %d 个筛选项缺少名称或正则表达式" % (i + 1))
    for i, icon_set in enumerate(res.get("icon_sets") or []):
        if not icon_set["name"]:
            raise HTTPException(status_code=400, detail="第 %d 个图标集缺少名称" % (i + 1))
        if not icon_set["icons"]:
            raise HTTPException(status_code=400, detail="图标集「%s」没有可用图标" % icon_set["name"])
        for icon in icon_set["icons"]:
            if not icon["name"] or not icon["url"]:
                raise HTTPException(status_code=400, detail="图标集「%s」里有图标缺少名称或地址" % icon_set["name"])
    for i, script in enumerate(res.get("scripts") or []):
        if not script["name"]:
            raise HTTPException(status_code=400, detail="第 %d 个脚本缺少名称" % (i + 1))
        if not script["content"].strip():
            raise HTTPException(status_code=400, detail="脚本「%s」内容为空" % script["name"])
        if quickjs is not None:
            problem = check_script(script["content"])
            if problem:
                raise HTTPException(status_code=400, detail="脚本「%s」: %s" % (script["name"], problem))


def parse_items(key, text, label):
    try:
        doc = yaml.safe_load(text)
    except Exception as exc:
        raise HTTPException(status_code=400, detail="%s: YAML 解析失败: %s" % (label, exc))
    if doc is None:
        return []
    if isinstance(doc, dict):
        if key not in doc:
            raise HTTPException(status_code=400, detail="%s: 需要直接写列表，或以 %s: 开头" % (label, key))
        doc = doc[key]
    if not isinstance(doc, list):
        raise HTTPException(status_code=400, detail="%s: 需要是列表形式" % label)
    for i, item in enumerate(doc):
        if not isinstance(item, dict) or not str(item.get("name") or "").strip():
            raise HTTPException(status_code=400, detail="%s: 第 %d 项缺少 name" % (label, i + 1))
    return doc


def _item_name(item):
    if isinstance(item, dict):
        return str(item.get("name") or "")
    return ""


def merge_named_items(existing, items):
    merged = list(existing) if isinstance(existing, list) else []
    for item in items:
        name = _item_name(item)
        replaced = False
        for i, old in enumerate(merged):
            if _item_name(old) == name:
                merged[i] = item
                replaced = True
                break
        if not replaced:
            merged.append(item)
    return merged


def default_provider_path(name, fmt):
    ext = "mrs" if fmt == "mrs" else ("yaml" if fmt == "yaml" else "txt")
    return "./ruleset/%s.%s" % (name, ext)


def merge_subscription_nodes(full_text, raw_text):
    """Merge subscription proxies/providers into a full config.

    Entries already present in the full config win. When nothing is merged the
    full config is returned verbatim.
    """
    try:
        sub = yaml.safe_load(raw_text) if raw_text else None
    except Exception:
        sub = None
    if not isinstance(sub, dict):
        return full_text, []
    sub_proxies = sub.get("proxies") if isinstance(sub.get("proxies"), list) else []
    sub_providers = sub.get("proxy-providers") if isinstance(sub.get("proxy-providers"), dict) else {}
    if not sub_proxies and not sub_providers:
        return full_text, []
    try:
        doc = yaml.safe_load(full_text)
    except Exception:
        doc = None
    if not isinstance(doc, dict):
        return full_text, ["完整配置不是有效的 YAML，订阅节点未合并"]
    changed = False
    if sub_proxies:
        existing = doc.get("proxies") if isinstance(doc.get("proxies"), list) else []
        names = {str(item.get("name") or "") for item in existing if isinstance(item, dict)}
        for item in sub_proxies:
            name = str(item.get("name") or "") if isinstance(item, dict) else ""
            if name and name not in names:
                existing.append(item)
                names.add(name)
                changed = True
        if changed:
            doc["proxies"] = existing
    if sub_providers:
        providers = doc.get("proxy-providers") if isinstance(doc.get("proxy-providers"), dict) else {}
        for name, definition in sub_providers.items():
            if name not in providers:
                providers[name] = definition
                changed = True
        doc["proxy-providers"] = providers
    if not changed:
        return full_text, []
    try:
        text = yaml.safe_dump(doc, allow_unicode=True, sort_keys=False, default_flow_style=False)
    except Exception as exc:
        return full_text, ["合并订阅节点后配置无法序列化: %s" % exc]
    return text, []


def compose(profile_name, raw_text):
    """Merge stored resources and the global override into the raw profile YAML.

    Returns (merged_text, warnings).
    """
    res = get_resources(profile_name)
    global_rules = enabled_global_rules(res.get("disabled_global_rules"))
    override = load_global_override()
    has_override = bool(
        isinstance(override, dict)
        and override.get("enabled")
        and str(override.get("content") or "").strip()
    )
    if has_override and str(override.get("kind") or "").lower() == "full":
        return merge_subscription_nodes(str(override.get("content") or ""), raw_text)
    if is_empty(res) and not global_rules and not has_override:
        return raw_text, []
    try:
        doc = yaml.safe_load(raw_text)
    except Exception as exc:
        return raw_text, ["配置不是有效的 YAML，跳过配置资源: %s" % exc]
    if not isinstance(doc, dict):
        return raw_text, ["配置根节点不是键值映射，跳过配置资源"]
    warnings = []

    if res.get("rule_providers"):
        providers = doc.get("rule-providers")
        if not isinstance(providers, dict):
            providers = {}
        for rp in res["rule_providers"]:
            definition = {"type": rp["type"], "behavior": rp["behavior"]}
            if rp["type"] == "http":
                definition["format"] = rp["format"]
                definition["url"] = rp["url"]
                definition["path"] = rp["path"] or default_provider_path(rp["name"], rp["format"])
                if rp["interval"] > 0:
                    definition["interval"] = rp["interval"]
            elif rp["type"] == "file":
                definition["format"] = rp["format"]
                definition["path"] = rp["path"]
            else:
                definition["payload"] = list(rp["payload"])
            providers[rp["name"]] = definition
        doc["rule-providers"] = providers

    if res.get("proxies"):
        try:
            items = parse_items("proxies", res["proxies"], "自定义代理")
            if items:
                doc["proxies"] = merge_named_items(doc.get("proxies"), items)
        except HTTPException as exc:
            warnings.append("自定义代理解析失败: %s" % exc.detail)

    if res.get("proxy_groups"):
        try:
            items = parse_items("proxy-groups", res["proxy_groups"], "自定义代理组")
            if items:
                doc["proxy-groups"] = merge_named_items(doc.get("proxy-groups"), items)
        except HTTPException as exc:
            warnings.append("自定义代理组解析失败: %s" % exc.detail)

    if res.get("added_rules") or global_rules:
        prepend, append = [], []
        for rule in res.get("added_rules") or []:
            line = "%s,%s,%s" % (rule["type"], rule["value"], rule["target"])
            if rule.get("no_resolve") and rule["type"] in NO_RESOLVE_TYPES:
                line += ",no-resolve"
            if rule.get("position") == "append":
                append.append(line)
            else:
                prepend.append(line)
        for rule in global_rules:
            line = "%s,%s,%s" % (rule["type"], rule["value"], rule["target"])
            if rule.get("no_resolve") and rule["type"] in NO_RESOLVE_TYPES:
                line += ",no-resolve"
            prepend.append(line)
        existing = doc.get("rules")
        if not isinstance(existing, list):
            existing = []
        doc["rules"] = prepend + existing + append

    for i, script in enumerate(res.get("scripts") or []):
        if not script.get("enabled") or not (script.get("content") or "").strip():
            continue
        label = script.get("name") or ("脚本 %d" % (i + 1))
        merged, problem = run_js_config(script["content"], doc)
        if problem:
            warnings.append("脚本「%s」执行失败: %s" % (label, problem))
            continue
        doc = merged

    if has_override:
        label = str(override.get("name") or "").strip() or "全局覆写"
        if str(override.get("kind") or "").lower() == "yaml":
            try:
                patch = yaml.safe_load(override.get("content") or "")
            except Exception as exc:
                warnings.append("全局覆写「%s」YAML 解析失败: %s" % (label, exc))
            else:
                if isinstance(patch, dict):
                    doc.update(patch)
                else:
                    warnings.append("全局覆写「%s」YAML 需要是键值映射" % label)
        else:
            merged, problem = run_js_config(str(override.get("content") or ""), doc)
            if problem:
                warnings.append("全局覆写「%s」执行失败: %s" % (label, problem))
            else:
                doc = merged

    try:
        text = yaml.safe_dump(doc, allow_unicode=True, sort_keys=False, default_flow_style=False)
    except Exception as exc:
        return raw_text, warnings + ["合并后的配置无法序列化: %s" % exc]
    return text, warnings


def _new_js_context():
    if quickjs is None:
        return None
    ctx = quickjs.Context()
    try:
        ctx.set_time_limit(5)
        ctx.set_memory_limit(64 * 1024 * 1024)
    except Exception:
        pass
    return ctx


def check_script(content):
    """Return an error string when the script has no usable main(config)."""
    if quickjs is None:
        return "当前环境没有可用的脚本引擎（quickjs），已跳过语法检查"
    ctx = _new_js_context()
    try:
        ctx.eval(content)
        result = ctx.eval("typeof main")
    except Exception as exc:
        return str(exc).strip().splitlines()[0]
    if result != "function":
        return "脚本需要定义 main(config) 函数"
    return None


def run_js_config(content, config):
    """Execute main(config) and return (new_config, error)."""
    if quickjs is None:
        return config, "当前环境没有可用的脚本引擎（quickjs）"
    ctx = _new_js_context()
    try:
        ctx.eval(content)
        if ctx.eval("typeof main") != "function":
            return config, "脚本需要定义 main(config) 函数"
        raw = ctx.eval("JSON.stringify(main(" + json.dumps(config, ensure_ascii=False) + "))")
    except Exception as exc:
        return config, str(exc).strip().splitlines()[0]
    if not isinstance(raw, str):
        return config, "main(config) 需要返回配置对象"
    try:
        merged = json.loads(raw)
    except Exception:
        return config, "main(config) 返回的内容不是合法配置对象"
    if not isinstance(merged, dict):
        return config, "main(config) 需要返回配置对象"
    return merged, None


def fetch_icon_set(url):
    url = (url or "").strip()
    if not url:
        raise HTTPException(status_code=400, detail="请填写图标集地址")
    try:
        resp = requests.get(url, timeout=20, headers={"User-Agent": "mihomo/1.19"})
        resp.raise_for_status()
    except Exception as exc:
        raise HTTPException(status_code=400, detail="下载图标集失败: %s" % exc)
    try:
        doc = resp.json()
    except Exception:
        raise HTTPException(status_code=400, detail="图标集格式错误：需要 Quantumult X 图标集 JSON")
    if not isinstance(doc, dict) or not isinstance(doc.get("icons"), list):
        raise HTTPException(status_code=400, detail="图标集格式错误：缺少 icons 列表")
    seen = set()
    icons = []
    for item in doc["icons"]:
        if not isinstance(item, dict):
            continue
        link = str(item.get("url") or "").strip()
        if not link or link in seen or not link.startswith(("http://", "https://")):
            continue
        name = str(item.get("name") or "").strip()
        if not name:
            name = link.rsplit("/", 1)[-1].rsplit(".", 1)[0]
        if not name:
            continue
        seen.add(link)
        icons.append({"name": name, "url": link})
    if not icons:
        raise HTTPException(status_code=400, detail="图标集中没有可用的图标")
    name = str(doc.get("name") or "").strip()
    if not name:
        name = url.rstrip("/").rsplit("/", 1)[-1].rsplit(".", 1)[0] or "图标集"
    return {"name": name, "url": url, "icons": icons}


def profile_path_checked(raw_name):
    name = (raw_name or "").strip()
    if name.endswith(".yaml"):
        name = name[:-5]
    if not name or Path(name).name != name or name.startswith("."):
        raise HTTPException(status_code=400, detail="非法配置名称")
    return name, CFG.parent / "profiles" / (name + ".yaml")


def recompose_active(profile_name):
    """Rewrite active.yaml with the resources applied and restart the core."""
    _, path = profile_path_checked(profile_name)
    if not path.exists():
        return False, []
    raw = path.read_text(encoding="utf-8")
    merged, warnings = compose(profile_name, raw)
    active = CFG / "active.yaml"
    active.write_text(merged, encoding="utf-8")
    for warning in warnings:
        core.add_log("warning", warning)
    restarted = False
    if core.running():
        core.restart()
        restarted = True
    return restarted, warnings
