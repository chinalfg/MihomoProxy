#!/usr/bin/env python3
import os
import shutil
import sys
import time
from contextlib import asynccontextmanager
from pathlib import Path

import threading
from concurrent.futures import ThreadPoolExecutor

import requests
import uvicorn
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import Response
from pydantic import BaseModel

import resources
import store
from core_ctl import ACTIVE, BASE, CFG, CTL, SECRET, core, meta, state

if getattr(sys, "frozen", False):
    BUNDLE = Path(getattr(sys, "_MEIPASS", str(BASE)))
    SEED = BUNDLE / "seed" / "config.yaml"
else:
    SEED = BASE / "config" / "config.yaml"
if not ACTIVE.exists() and SEED.exists():
    CFG.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(SEED, ACTIVE)


@asynccontextmanager
async def lifespan(app):
    core.start()
    yield
    core.stop()


app = FastAPI(title="Mihomo Console", lifespan=lifespan)
store.init_profiles()


# 共享 Session 复用连接：每请求新建连接长跑 TIME_WAIT 堆积
CTL_SESSION = requests.Session()
CTL_SESSION.headers.update({"Authorization": "Bearer " + SECRET})
_adapter = requests.adapters.HTTPAdapter(pool_connections=4, pool_maxsize=8)
CTL_SESSION.mount("http://", _adapter)
_CTL_CACHE = {}
_CTL_CACHE_LOCK = threading.Lock()


def ctl_get(path, timeout=3):
    try:
        resp = CTL_SESSION.get(CTL + path, timeout=timeout)
        if resp.ok:
            return resp.json()
    except Exception:
        pass
    return None


def ctl_get_cached(path, ttl=30):
    """带 TTL + 失败负缓存：ctl 卡死时 overview 不再每轮串行等超时。"""
    now = time.time()
    with _CTL_CACHE_LOCK:
        entry = _CTL_CACHE.get(path)
        if entry and now - entry[0] < ttl:
            return entry[1]
        if entry and entry[1] is None and now - entry[0] < 10:
            return None
    fresh = ctl_get(path, timeout=2)
    with _CTL_CACHE_LOCK:
        if fresh is not None:
            _CTL_CACHE[path] = (now, fresh)
        elif path not in _CTL_CACHE or _CTL_CACHE[path][1] is None:
            _CTL_CACHE[path] = (now, None)
        else:
            return _CTL_CACHE[path][1]
    return fresh


def ctl_summary():
    data = ctl_get("/connections?summary=1", timeout=2) or {}
    conns = data.get("connections")
    count = conns if isinstance(conns, int) else len(conns or [])
    return {
        "downloadTotal": data.get("downloadTotal", 0),
        "uploadTotal": data.get("uploadTotal", 0),
        "connections": count,
    }


@app.get("/")
def index():
    # 旧版界面已删除：界面在原生 App 内，此处仅提供 /api/* 接口。
    return {"ok": True, "ui": "native", "api": "/api/*"}


@app.get("/api/overview")
def overview():
    configs = ctl_get_cached("/configs") or {}
    conns = ctl_summary()
    version = ctl_get_cached("/version") or {}
    running = core.running()
    cpu, mem_mib = core.stats() if running else (0.0, 0)
    return {
        "cpu": cpu,
        "mem_mib": mem_mib,
        "running": running,
        "pid": core.proc.pid if running else None,
        "uptime": int(time.time() - core.started_at) if running else 0,
        "version": version.get("version", ""),
        "active": state.get("active", ""),
        "configs": {
            key: configs.get(key)
            for key in (
                "mode", "mixed-port", "port", "socks-port", "allow-lan",
                "log-level", "ipv6", "tun", "bind-address",
            )
        },
        "downloadTotal": conns.get("downloadTotal", 0),
        "uploadTotal": conns.get("uploadTotal", 0),
        "connections": conns.get("connections", 0),
    }


@app.get("/api/traffic-summary")
def traffic_summary():
    return ctl_summary()


@app.get("/api/connections")
def connections():
    data = ctl_get("/connections", timeout=3)
    if data is None:
        raise HTTPException(status_code=502, detail="内核控制接口无响应")
    items = data.get("connections") or []
    items.sort(key=lambda c: c.get("download") or 0, reverse=True)
    return {
        "connections": items[:200],
        "total": len(items),
        "downloadTotal": data.get("downloadTotal", 0),
        "uploadTotal": data.get("uploadTotal", 0),
    }


EGRESS_CACHE = {"at": 0.0, "data": None}
EGRESS_LOCK = threading.Lock()


def lookup_ip(proxy=None, timeout=4):
    proxies = {"http": proxy, "https": proxy} if proxy else None
    try:
        resp = requests.get(
            "http://ip-api.com/json/?fields=status,country,regionName,city,isp,query&lang=zh-CN",
            timeout=timeout, proxies=proxies,
        )
        data = resp.json()
        if data.get("status") == "success":
            parts = [data.get("country"), data.get("regionName"), data.get("city"), data.get("isp")]
            label = " ".join([p for p in parts if p])
            return {"ip": data.get("query", ""), "label": label}
    except Exception:
        pass
    try:
        resp = requests.get("https://ipwho.is/", timeout=timeout, proxies=proxies)
        data = resp.json()
        if data.get("success"):
            conn = data.get("connection") or {}
            parts = [data.get("country"), data.get("region"), data.get("city"), conn.get("isp") or conn.get("org")]
            label = " ".join([p for p in parts if p])
            return {"ip": data.get("ip", ""), "label": label}
    except Exception:
        pass
    return None


@app.get("/api/egress")
def egress(refresh: int = 0):
    now = time.time()
    with EGRESS_LOCK:
        cached = EGRESS_CACHE["data"]
        if cached is not None and not refresh and now - EGRESS_CACHE["at"] < 300:
            return cached
    # 单飞：锁内查询，并发请求等同一份结果，不叠加外网查询
    with EGRESS_LOCK:
        cached = EGRESS_CACHE["data"]
        if cached is not None and not refresh and time.time() - EGRESS_CACHE["at"] < 300:
            return cached
        configs = ctl_get_cached("/configs") or {}
        port = configs.get("mixed-port") or configs.get("port") or 7890
        with ThreadPoolExecutor(max_workers=2) as pool:
            direct_f = pool.submit(lookup_ip)
            proxied_f = pool.submit(
                lookup_ip, "http://127.0.0.1:%s" % port
            ) if core.running() else None
            data = {
                "direct": direct_f.result(),
                "proxied": proxied_f.result() if proxied_f else None,
            }
        EGRESS_CACHE["at"] = time.time()
        EGRESS_CACHE["data"] = data
        return data


@app.post("/api/core/{action}")
def core_action(action: str):
    if action == "start":
        core.start()
    elif action == "stop":
        core.stop()
    elif action == "restart":
        core.restart()
    else:
        raise HTTPException(status_code=404, detail="未知操作")
    return {"ok": True, "running": core.running()}


@app.get("/api/logs")
def logs(after: int = 0, limit: int = 200):
    items = list(core.logs)
    if after > 0:
        items = [entry for entry in items if entry["id"] > after]
    return {"logs": items[-limit:]}


@app.get("/api/profiles")
def profiles():
    return store.list_profiles()


class ImportBody(BaseModel):
    name: str | None = None
    url: str | None = None
    content: str | None = None


@app.post("/api/profiles/import")
def import_profile(body: ImportBody):
    content = body.content
    sub = None
    if body.url:
        content, sub = store.fetch_with_info(body.url)
    if not content:
        raise HTTPException(status_code=400, detail="请提供订阅链接或 YAML 内容")
    name = store.add_profile(body.name, content, body.url, sub)
    return {"ok": True, "name": name, "has_quota": bool(sub)}


@app.post("/api/profiles/{name}/activate")
def activate_profile(name: str):
    store.activate(name)
    return {"ok": True, "active": state.get("active")}


@app.post("/api/profiles/{name}/refresh")
def refresh_profile(name: str):
    store.refresh(name)
    return {"ok": True}


class ProfileUpdateBody(BaseModel):
    name: str | None = None
    source_url: str | None = None


@app.patch("/api/profiles/{name}")
def update_profile(name: str, body: ProfileUpdateBody):
    fields = getattr(body, "model_fields_set", set())
    new_name, active, restarted = store.update(
        name,
        body.name if "name" in fields else None,
        body.source_url if "source_url" in fields else None,
    )
    return {"ok": True, "name": new_name, "active": active, "restarted": restarted}


@app.delete("/api/profiles/{name}")
def delete_profile(name: str):
    store.remove(name)
    return {"ok": True}


@app.get("/api/profiles/{name}/raw")
def get_raw(name: str):
    name, path = store.path_of(name)
    if not path.exists():
        raise HTTPException(status_code=404, detail="配置不存在")
    return {"name": name, "content": path.read_text(encoding="utf-8")}


class RawBody(BaseModel):
    content: str


@app.put("/api/profiles/{name}/raw")
def save_raw(name: str, body: RawBody):
    name, path = store.path_of(name)
    if not path.exists():
        raise HTTPException(status_code=404, detail="配置不存在")
    store.validate_yaml(body.content)
    path.write_text(body.content, encoding="utf-8")
    restarted = False
    if state.get("active") == name:
        merged, warnings = resources.compose(name, body.content)
        ACTIVE.write_text(merged, encoding="utf-8")
        for warning in warnings:
            core.add_log("warning", warning)
        if core.running():
            core.restart()
            restarted = True
    return {"ok": True, "restarted": restarted}


@app.get("/api/resources")
def get_resources(profile: str | None = None):
    name = (profile or "").strip()
    if name.endswith(".yaml"):
        name = name[:-5]
    if not name:
        name = state.get("active", "")
    return {
        "profile": name,
        "active": state.get("active", ""),
        "resources": resources.get_resources(name),
    }


class ResourcesBody(BaseModel):
    profile: str | None = None
    resources: dict


@app.put("/api/resources")
def put_resources(body: ResourcesBody):
    name = (body.profile or "").strip()
    if name.endswith(".yaml"):
        name = name[:-5]
    if not name:
        name = state.get("active", "")
    if not name:
        raise HTTPException(status_code=400, detail="当前没有启用的配置")
    name, path = store.path_of(name)
    if not path.exists():
        raise HTTPException(status_code=404, detail="配置不存在")
    res = resources.normalize(body.resources)
    resources.validate(res)
    resources.save_resources(name, res)
    restarted = False
    warnings = []
    if state.get("active") == name:
        restarted, warnings = resources.recompose_active(name)
    return {
        "ok": True,
        "profile": name,
        "resources": res,
        "restarted": restarted,
        "warnings": warnings,
    }


class GlobalRulesBody(BaseModel):
    profile: str | None = None
    rules: list = []


@app.get("/api/global-rules")
def get_global_rules(profile: str | None = None):
    name = (profile or "").strip()
    if name.endswith(".yaml"):
        name = name[:-5]
    if not name:
        name = state.get("active", "")
    res = resources.get_resources(name)
    return {
        "profile": name,
        "rules": resources.load_global_rules(),
        "disabled": res.get("disabled_global_rules") or [],
    }


@app.put("/api/global-rules")
def put_global_rules(body: GlobalRulesBody):
    rules = resources.normalize_added_rules(body.rules)
    resources.validate_added_rules(rules, "全局附加规则")
    resources.save_global_rules(rules)
    name = (body.profile or "").strip()
    if name.endswith(".yaml"):
        name = name[:-5]
    if not name:
        name = state.get("active", "")
    restarted = False
    warnings = []
    if name and state.get("active") == name:
        restarted, warnings = resources.recompose_active(name)
    return {
        "ok": True,
        "profile": name,
        "rules": rules,
        "restarted": restarted,
        "warnings": warnings,
    }


class ScriptCheckBody(BaseModel):
    content: str = ""


@app.post("/api/resources/script/check")
def check_script_route(body: ScriptCheckBody):
    if not body.content.strip():
        raise HTTPException(status_code=400, detail="脚本内容为空")
    if resources.quickjs is None:
        return {"ok": True, "skipped": True}
    problem = resources.check_script(body.content)
    if problem:
        raise HTTPException(status_code=400, detail=problem)
    return {"ok": True}


class IconFetchBody(BaseModel):
    url: str = ""


@app.post("/api/resources/icons/fetch")
def fetch_icons(body: IconFetchBody):
    return resources.fetch_icon_set(body.url)


@app.api_route(
    "/api/mihomo/{path:path}",
    methods=["GET", "POST", "PUT", "PATCH", "DELETE"],
)
async def mihomo_proxy(request: Request, path: str):
    if not core.running():
        raise HTTPException(status_code=503, detail="内核未运行")
    raw_path = request.scope.get("raw_path", b"").decode("latin1")
    prefix = "/api/mihomo/"
    suffix = raw_path.split(prefix, 1)[1] if prefix in raw_path else path
    url = CTL + "/" + suffix
    if request.url.query:
        url += "?" + request.url.query
    body = await request.body()
    headers = {"Authorization": "Bearer " + SECRET}
    content_type = request.headers.get("content-type")
    if content_type:
        headers["Content-Type"] = content_type
    # 同步 requests 绝不能跑在事件循环里：ctl 慢时整个后端冻结。
    # 分级超时：连接/代理列表 3 秒，测速等其余 15 秒。
    timeout = 3 if path.split("/")[0] in ("connections", "proxies", "configs") else 15
    from starlette.concurrency import run_in_threadpool
    try:
        resp = await run_in_threadpool(
            lambda: CTL_SESSION.request(
                request.method, url, data=body, headers=headers, timeout=timeout
            )
        )
    except Exception as exc:
        raise HTTPException(status_code=502, detail="内核接口请求失败: %s" % exc)
    return Response(
        content=resp.content,
        status_code=resp.status_code,
        media_type=resp.headers.get("content-type"),
    )



class ManualQuotaBody(BaseModel):
    used: float = 0
    total: float = 0
    expire: int = 0
    clear: bool = False


def provider_quota():
    data = ctl_get("/providers/proxies") or {}
    for item in (data.get("providers") or {}).values():
        si = item.get("subscriptionInfo") or {}
        try:
            total = int(si.get("Total") or 0)
        except Exception:
            continue
        if total <= 0:
            continue
        return {
            "upload": int(si.get("Upload") or 0),
            "download": int(si.get("Download") or 0),
            "total": total,
            "expire": int(si.get("Expire") or 0),
        }
    return None


def quota_payload():
    active = state.get("active") or ""
    entry = meta.get(active, {})
    base = {
        "active": active,
        "source_url": entry.get("source_url", ""),
        "updated_at": entry.get("updated_at", ""),
    }
    manual = entry.get("manual_quota")
    if manual and int(manual.get("total") or 0) > 0:
        used = max(0, int(manual.get("used") or 0))
        base.update({
            "available": True, "from": "manual",
            "used": used, "total": int(manual["total"]),
            "expire": int(manual.get("expire") or 0),
        })
        return base
    sub = entry.get("subscription")
    if sub and int(sub.get("total") or 0) > 0:
        up = int(sub.get("upload") or 0)
        down = int(sub.get("download") or 0)
        base.update({
            "available": True, "from": "subscription",
            "upload": up, "download": down, "used": up + down,
            "total": int(sub["total"]), "expire": int(sub.get("expire") or 0),
        })
        return base
    prov = provider_quota()
    if prov:
        base.update({
            "available": True, "from": "provider",
            "upload": prov["upload"], "download": prov["download"],
            "used": prov["upload"] + prov["download"], "total": prov["total"],
            "expire": prov["expire"],
        })
        return base
    base.update({
        "available": False, "from": None,
        "upload": 0, "download": 0, "used": 0, "total": 0, "expire": 0,
    })
    return base


@app.get("/api/quota")
def quota():
    return quota_payload()


@app.post("/api/quota/refresh")
def quota_refresh():
    active = state.get("active") or ""
    entry = meta.get(active, {})
    if entry.get("source_url"):
        store.refresh_quota(active)
        return {"ok": True}
    if provider_quota():
        return {"ok": True, "from": "provider"}
    raise HTTPException(status_code=400, detail="当前配置没有订阅链接，无法刷新配额")


@app.post("/api/quota/manual")
def quota_manual(body: ManualQuotaBody):
    active = state.get("active") or ""
    if not active:
        raise HTTPException(status_code=400, detail="当前没有启用配置")
    if body.clear:
        store.set_manual_quota(active, None)
        return {"ok": True}
    if body.total <= 0:
        raise HTTPException(status_code=400, detail="总流量必须大于 0")
    store.set_manual_quota(active, {
        "used": max(0, int(body.used)),
        "total": int(body.total),
        "expire": int(body.expire),
    })
    return {"ok": True}


def _core_watchdog():
    """内核活着但 ctl 连续无响应时自动重启（限频），假死自愈。"""
    fails = 0
    last_restart = 0.0
    while True:
        time.sleep(30)
        if not core.running():
            fails = 0
            continue
        if ctl_get("/version", timeout=2) is not None:
            fails = 0
            continue
        fails += 1
        if fails >= 3 and time.time() - last_restart > 300:
            last_restart = time.time()
            fails = 0
            core.add_log("error", "内核控制接口连续无响应，看门狗自动重启")
            try:
                core.restart()
            except Exception:
                pass


threading.Thread(target=_core_watchdog, daemon=True).start()


if __name__ == "__main__":
    uvicorn.run(
        app,
        host="127.0.0.1",
        port=int(os.environ.get("MIHOMO_CONSOLE_PORT", "18080")),
        log_level="info",
        timeout_keep_alive=15,
        limit_concurrency=128,
    )
