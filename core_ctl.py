import json
import os
import re
import secrets
import subprocess
import sys
import threading
import time
from collections import deque
from pathlib import Path


def _app_dir():
    if getattr(sys, "frozen", False):
        return Path(sys.executable).resolve().parent
    return Path(__file__).resolve().parent


BASE = _app_dir()
DATA = Path(os.environ.get("MIHOMO_BOX_DATA") or BASE)
CFG = DATA / "config"
PROF = DATA / "profiles"
CFG.mkdir(parents=True, exist_ok=True)
PROF.mkdir(parents=True, exist_ok=True)
ACTIVE = CFG / "active.yaml"
STATE = CFG / "state.json"
INDEX = PROF / "index.json"


def _resolve_bin():
    env_bin = os.environ.get("MIHOMO_BOX_BIN")
    if env_bin:
        return Path(env_bin)
    for candidate in (BASE / "bin" / "mihomo", BASE / "mihomo"):
        if candidate.exists():
            return candidate
    return BASE / "bin" / "mihomo"


BIN = _resolve_bin()

HOST = "127.0.0.1"
CTL_PORT = 19090
CTL = "http://%s:%d" % (HOST, CTL_PORT)
SECRET = secrets.token_urlsafe(18)

LOG_RE = re.compile(r'time="([^"]+)"\s+level=(\w+)\s+msg="(.*)"')


def load_json(path, default):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception:
        return default


def save_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


state = load_json(STATE, {})
meta = load_json(INDEX, {})


class CoreManager:
    def __init__(self):
        self.proc = None
        self.started_at = 0.0
        self.logs = deque(maxlen=1000)
        self.seq = 0
        self.lock = threading.RLock()
        self._cpu_sample = None

    def running(self):
        return self.proc is not None and self.proc.poll() is None

    def add_log(self, level, msg):
        self.seq += 1
        self.logs.append({
            "id": self.seq,
            "time": time.strftime("%H:%M:%S"),
            "level": level,
            "msg": msg,
        })

    def _read(self, proc):
        for raw in iter(proc.stdout.readline, b""):
            line = raw.decode("utf-8", "replace").rstrip()
            if not line:
                continue
            match = LOG_RE.search(line)
            if match:
                self.add_log(match.group(2).lower(), match.group(3))
            else:
                self.add_log("info", line)

    def start(self):
        with self.lock:
            if self.running():
                return True
            command = [
                str(BIN), "-d", str(CFG), "-f", str(ACTIVE),
                "-ext-ctl", "%s:%d" % (HOST, CTL_PORT), "-secret", SECRET,
            ]
            self.add_log("info", "starting mihomo core")
            self.proc = subprocess.Popen(
                command, cwd=str(BASE), stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
            )
            self.started_at = time.time()
            threading.Thread(
                target=self._read, args=(self.proc,), daemon=True
            ).start()
            return True

    def stop(self):
        with self.lock:
            if self.proc is not None and self.proc.poll() is None:
                self.proc.terminate()
                try:
                    self.proc.wait(timeout=4)
                except subprocess.TimeoutExpired:
                    self.proc.kill()
            self.proc = None
            self.started_at = 0.0

    def stats(self):
        proc = self.proc
        if proc is None or proc.poll() is not None:
            self._cpu_sample = None
            return 0.0, 0
        try:
            with open("/proc/%d/stat" % proc.pid, "r") as fh:
                fields = fh.read().split()
            ticks = int(fields[13]) + int(fields[14])
            with open("/proc/%d/status" % proc.pid, "r") as fh:
                rss_kb = 0
                for line in fh:
                    if line.startswith("VmRSS:"):
                        rss_kb = int(line.split()[1])
                        break
        except Exception:
            return 0.0, 0
        now = time.time()
        cpu = 0.0
        if self._cpu_sample:
            last_ticks, last_time = self._cpu_sample
            elapsed = now - last_time
            hz = os.sysconf("SC_CLK_TCK")
            if elapsed > 0.2:
                cpu = max(0.0, (ticks - last_ticks) / hz / elapsed * 100.0)
                self._cpu_sample = (ticks, now)
        else:
            self._cpu_sample = (ticks, now)
        return round(cpu, 1), rss_kb // 1024

    def restart(self):
        self.stop()
        time.sleep(0.3)
        return self.start()


core = CoreManager()
