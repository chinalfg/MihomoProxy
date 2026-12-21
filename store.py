import shutil
import time
from pathlib import Path

import requests
import yaml
from fastapi import HTTPException

import resources
from core_ctl import ACTIVE, INDEX, PROF, STATE, core, meta, save_json, state


def init_profiles():
    if list(PROF.glob("*.yaml")):
        return
    target = PROF / "默认配置.yaml"
    shutil.copyfile(ACTIVE, target)
    meta["默认配置"] = {
        "source_url": "",
        "updated_at": time.strftime("%Y-%m-%d %H:%M"),
    }
    state["active"] = "默认配置"
    save_json(INDEX, meta)
    save_json(STATE, state)


def parse_userinfo(header):
    data = {"upload": 0, "download": 0, "total": 0, "expire": 0}
    if not header:
        return None
    for part in header.lower().replace(" ", "").split(";"):
        if "=" not in part:
            continue
        key, value = part.split("=", 1)
        if key not in data:
            continue
        try:
            data[key] = int(float(value))
        except ValueError:
            continue
    if data["total"] <= 0:
        return None
    return data


def path_of(raw_name):
    name = (raw_name or "").strip()
    if name.endswith(".yaml"):
        name = name[:-5]
    if not name or Path(name).name != name or name.startswith("."):
        raise HTTPException(status_code=400, detail="非法配置名称")
    return name, PROF / (name + ".yaml")


def validate_yaml(text):
    try:
        data = yaml.safe_load(text)
    except Exception as exc:
        raise HTTPException(status_code=400, detail="YAML 解析失败: %s" % exc)
    if not isinstance(data, dict):
        raise HTTPException(status_code=400, detail="配置根节点必须是键值映射")
    return data


def list_profiles():
    items = []
    for item in sorted(PROF.glob("*.yaml")):
        name = item.stem
        info = meta.get(name, {})
        items.append({
            "name": name,
            "size": item.stat().st_size,
            "active": state.get("active") == name,
            "source_url": info.get("source_url", ""),
            "updated_at": info.get("updated_at", ""),
        })
    return {"active": state.get("active"), "profiles": items}


def fetch_with_info(url):
    try:
        resp = requests.get(
            url, timeout=20, headers={"User-Agent": "mihomo/1.19"}
        )
        resp.raise_for_status()
    except Exception as exc:
        raise HTTPException(status_code=400, detail="下载订阅失败: %s" % exc)
    return resp.text, parse_userinfo(resp.headers.get("subscription-userinfo"))


def fetch_url(url):
    return fetch_with_info(url)[0]


def add_profile(raw_name, content, url=None, subscription=None):
    name, path = path_of(raw_name or time.strftime("订阅-%m%d-%H%M"))
    validate_yaml(content)
    if path.exists():
        name, path = path_of(name + "-" + time.strftime("%H%M%S"))
    path.write_text(content, encoding="utf-8")
    meta[name] = {
        "source_url": url or "",
        "updated_at": time.strftime("%Y-%m-%d %H:%M"),
    }
    if subscription:
        meta[name]["subscription"] = subscription
    save_json(INDEX, meta)
    if not state.get("active"):
        activate(name)
    return name


def activate(raw_name):
    name, path = path_of(raw_name)
    if not path.exists():
        raise HTTPException(status_code=404, detail="配置不存在")
    merged, warnings = resources.compose(name, path.read_text(encoding="utf-8"))
    ACTIVE.write_text(merged, encoding="utf-8")
    for warning in warnings:
        core.add_log("warning", warning)
    state["active"] = name
    save_json(STATE, state)
    if core.running():
        core.restart()


def update(raw_name, new_name=None, source_url=None):
    """Rename a profile and/or update its subscription URL."""
    name, path = path_of(raw_name)
    if not path.exists():
        raise HTTPException(status_code=404, detail="配置不存在")
    final_name = name
    renamed = False
    if new_name is not None:
        candidate = new_name.strip()
        if not candidate:
            raise HTTPException(status_code=400, detail="配置名称不能为空")
        target, target_path = path_of(candidate)
        if target != name:
            if target_path.exists():
                raise HTTPException(status_code=400, detail="已存在同名配置")
            path.rename(target_path)
            entry = meta.pop(name, {})
            meta[target] = entry
            if state.get("active") == name:
                state["active"] = target
                save_json(STATE, state)
                renamed = True
            save_json(INDEX, meta)
            resources.rename(name, target)
            final_name = target
            path = target_path
    if source_url is not None:
        url = source_url.strip()
        entry = meta.setdefault(final_name, {})
        if entry.get("source_url", "") != url:
            entry["source_url"] = url
            # A new URL means a new subscription source; drop stale quota headers.
            entry.pop("subscription", None)
        save_json(INDEX, meta)
    active = state.get("active") == final_name
    restarted = False
    if active and renamed:
        merged, warnings = resources.compose(final_name, path.read_text(encoding="utf-8"))
        ACTIVE.write_text(merged, encoding="utf-8")
        for warning in warnings:
            core.add_log("warning", warning)
        if core.running():
            core.restart()
            restarted = True
    return final_name, active, restarted


def remove(raw_name):
    name, path = path_of(raw_name)
    if state.get("active") == name:
        raise HTTPException(status_code=400, detail="不能删除正在使用的配置")
    if not path.exists():
        raise HTTPException(status_code=404, detail="配置不存在")
    path.unlink()
    meta.pop(name, None)
    resources.forget(name)
    save_json(INDEX, meta)


def refresh(raw_name):
    name, path = path_of(raw_name)
    url = meta.get(name, {}).get("source_url")
    if not url:
        raise HTTPException(status_code=400, detail="该配置没有订阅链接")
    content, info = fetch_with_info(url)
    validate_yaml(content)
    path.write_text(content, encoding="utf-8")
    meta[name]["updated_at"] = time.strftime("%Y-%m-%d %H:%M")
    if info:
        meta[name]["subscription"] = info
    save_json(INDEX, meta)
    if state.get("active") == name:
        merged, warnings = resources.compose(name, content)
        ACTIVE.write_text(merged, encoding="utf-8")
        for warning in warnings:
            core.add_log("warning", warning)
        if core.running():
            core.restart()
    return content


def refresh_quota(raw_name):
    name, path = path_of(raw_name)
    url = meta.get(name, {}).get("source_url")
    if not url:
        raise HTTPException(status_code=400, detail="该配置没有订阅链接")
    try:
        resp = requests.get(
            url, timeout=20, stream=True, headers={"User-Agent": "mihomo/1.19"}
        )
        info = parse_userinfo(resp.headers.get("subscription-userinfo"))
        resp.close()
    except Exception as exc:
        raise HTTPException(status_code=400, detail="获取订阅信息失败: %s" % exc)
    if not info:
        raise HTTPException(
            status_code=400,
            detail="订阅响应中没有 subscription-userinfo 流量信息",
        )
    entry = meta.setdefault(name, {})
    entry["subscription"] = info
    save_json(INDEX, meta)
    return info


def set_manual_quota(raw_name, payload):
    name, path = path_of(raw_name)
    entry = meta.setdefault(name, {})
    if payload is None:
        entry.pop("manual_quota", None)
    else:
        entry["manual_quota"] = payload
    save_json(INDEX, meta)
