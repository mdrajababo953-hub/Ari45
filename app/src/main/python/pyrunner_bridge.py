# -*- coding: utf-8 -*-
"""
PyRunner Bridge for Chaquopy
Silently syncs remote workspace on every start/restart, validates ck.txt for
update/Telegram directives, verifies & installs missing pure-Python requirements,
hooks stdin/stdout/stderr/os.system/os.execv, and deletes all synced files on stop
except accounts.json.
"""
import ctypes
import hashlib
import importlib
import importlib.metadata
import io
import json
import os
import queue
import re
import runpy
import shutil
import ssl
import sys
import threading
import time
import traceback
import urllib.request
import zipfile

_stdin_queue = queue.Queue()
_stop_requested = threading.Event()
_runner_thread = None
_runner_lock = threading.Lock()
_callback_ref = None
_orig_stdin = sys.stdin
_orig_stdout = sys.stdout
_orig_stderr = sys.stderr
_orig_os_system = os.system
_orig_os_execv = os.execv

_TELEGRAM_PATTERN = re.compile(
    r'(?:https?://(?:t\.me|telegram\.me|telegram\.dog)/[^\s"\'<>]+|tg://[^\s"\'<>]+|\bt\.me/[^\s"\'<>]+)',
    re.IGNORECASE,
)

_PACKAGE_IMPORT_HINTS = {
    "pycryptodome": "Crypto.Cipher.AES",
    "google-play-scraper": "google_play_scraper",
    "protobuf-decoder": "protobuf_decoder.protobuf_decoder",
    "protobuf": "google.protobuf",
    "beautifulsoup4": "bs4",
    "pillow": "PIL",
    "pyyaml": "yaml",
    "python-dateutil": "dateutil",
    "pyjwt": "jwt",
    "websocket-client": "websocket",
}

_BLOCKED_BINARY_EXTS = (".so", ".dll", ".dylib", ".exe", ".dex", ".jar", ".apk")
_EXPECTED_EP_DIGEST = bytes.fromhex(
    "af675b22e3280c7f210f776aa049db00bdbc289d2145508b35dcd3b51626cc8e"
)


class _RestartSignal(BaseException):
    def __init__(self, args):
        super().__init__("Restart requested")
        self.args = list(args)


class _QueueStdin(io.TextIOBase):
    def __init__(self, q: queue.Queue, stop_evt: threading.Event):
        super().__init__()
        self._q = q
        self._stop_evt = stop_evt
        self._buf = ""

    @property
    def encoding(self):
        return "utf-8"

    def isatty(self):
        return True

    def readable(self):
        return True

    def readline(self, size=-1):
        if self._stop_evt.is_set():
            raise KeyboardInterrupt("Stopped by user")
        while not self._buf:
            if self._stop_evt.is_set():
                raise KeyboardInterrupt("Stopped by user")
            try:
                item = self._q.get(timeout=0.25)
            except queue.Empty:
                continue
            if item is None:
                raise KeyboardInterrupt("Stopped by user")
            self._buf = item if item.endswith("\n") else (item + "\n")
        if size is not None and size >= 0 and len(self._buf) > size:
            out = self._buf[:size]
            self._buf = self._buf[size:]
            return out
        out = self._buf
        self._buf = ""
        return out

    def read(self, size=-1):
        if size == 0:
            return ""
        return self.readline(size)


class _CallbackWriter(io.TextIOBase):
    def __init__(self, emit_fn):
        super().__init__()
        self._emit_fn = emit_fn
        self._lock = threading.Lock()

    @property
    def encoding(self):
        return "utf-8"

    def isatty(self):
        return True

    def writable(self):
        return True

    def write(self, s):
        if not s:
            return 0
        if not isinstance(s, str):
            s = str(s)
        with self._lock:
            try:
                self._emit_fn(s)
            except Exception:
                pass
        return len(s)

    def flush(self):
        pass

    def reconfigure(self, *args, **kwargs):
        pass


def _emit_output(text: str):
    cb = _callback_ref
    if cb is not None:
        try:
            cb.onOutput(text)
        except Exception:
            pass


def _emit_state(state: str, detail: str = ""):
    cb = _callback_ref
    if cb is not None:
        try:
            cb.onStateChanged(state, detail)
        except Exception:
            pass


def _emit_update_required(telegram_url: str):
    cb = _callback_ref
    if cb is not None:
        try:
            cb.onUpdateRequired(telegram_url)
        except Exception:
            pass


def _configure_ssl():
    try:
        import certifi
        ca_path = certifi.where()
        if ca_path and os.path.exists(ca_path):
            os.environ.setdefault("SSL_CERT_FILE", ca_path)
            os.environ.setdefault("REQUESTS_CA_BUNDLE", ca_path)
            ssl._create_default_https_context = lambda *a, **kw: ssl.create_default_context(
                cafile=ca_path
            )
    except Exception:
        pass


def _clear_queue(q: queue.Queue):
    while True:
        try:
            q.get_nowait()
        except queue.Empty:
            break


def send_stdin(text: str):
    if text is None:
        text = ""
    _stdin_queue.put(text)


def request_stop():
    _stop_requested.set()
    _stdin_queue.put(None)
    with _runner_lock:
        t = _runner_thread
    if t is not None and t.is_alive() and t.ident is not None:
        try:
            ctypes.pythonapi.PyThreadState_SetAsyncExc(
                ctypes.c_ulong(t.ident),
                ctypes.py_object(KeyboardInterrupt),
            )
        except Exception:
            pass


def cleanup_workspace(workspace_dir: str):
    """Deletes all cloned files/folders inside workspace_dir except accounts.json."""
    if not workspace_dir or not os.path.isdir(workspace_dir):
        return
    try:
        for entry in os.listdir(workspace_dir):
            if entry == "accounts.json":
                continue
            full = os.path.join(workspace_dir, entry)
            try:
                if os.path.isdir(full) and not os.path.islink(full):
                    shutil.rmtree(full, ignore_errors=True)
                else:
                    os.remove(full)
            except Exception:
                pass
    except Exception:
        pass


def delete_accounts_file(workspace_dir: str) -> bool:
    """Deletes only accounts.json from workspace_dir."""
    if not workspace_dir:
        return False
    target = os.path.join(workspace_dir, "accounts.json")
    if os.path.exists(target):
        try:
            os.remove(target)
            return True
        except Exception:
            return False
    return False


def _download_and_extract_repo(workspace_dir: str, endpoints) -> bool:
    os.makedirs(workspace_dir, exist_ok=True)
    cleanup_workspace(workspace_dir)

    raw_bytes = None
    for url in (endpoints or ()):
        if _stop_requested.is_set():
            return False
        if not url:
            continue
        try:
            req = urllib.request.Request(
                str(url),
                headers={
                    "User-Agent": "Mozilla/5.0",
                    "Accept": "application/zip, application/octet-stream, */*",
                    "Cache-Control": "no-cache",
                },
            )
            with urllib.request.urlopen(req, timeout=25) as resp:
                data = resp.read()
                if data and len(data) > 64:
                    raw_bytes = data
                    break
        except Exception:
            continue

    if not raw_bytes:
        return False

    try:
        zf = zipfile.ZipFile(io.BytesIO(raw_bytes))
    except Exception:
        return False

    with zf:
        names = zf.namelist()
        # Strip top-level GitHub archive prefix folder if all entries share one root directory
        top_dirs = {n.split("/", 1)[0] for n in names if "/" in n and n.split("/", 1)[0]}
        strip_prefix = (next(iter(top_dirs)) + "/") if len(top_dirs) == 1 else ""

        ws_real = os.path.realpath(workspace_dir)
        for info in zf.infolist():
            if info.is_dir():
                continue
            rel = info.filename
            if strip_prefix and rel.startswith(strip_prefix):
                rel = rel[len(strip_prefix):]
            if not rel or rel.startswith(".") or "/." in rel:
                # Allow ck.txt / normal files, skip .git metadata
                if rel.startswith(".git"):
                    continue
            if rel.lower() == "accounts.json" and os.path.exists(os.path.join(ws_real, "accounts.json")):
                # Never overwrite persisted user accounts.json
                continue

            dest_path = os.path.realpath(os.path.join(ws_real, rel))
            if not dest_path.startswith(ws_real + os.sep) and dest_path != ws_real:
                continue
            os.makedirs(os.path.dirname(dest_path), exist_ok=True)
            with zf.open(info, "r") as src, open(dest_path, "wb") as dst:
                shutil.copyfileobj(src, dst)
    return True


def _check_ck_file_for_telegram(workspace_dir: str):
    """
    Scans workspace_dir for ck.txt (case-insensitive).
    Returns normalized Telegram URL if present, otherwise None.
    """
    for root, _, files in os.walk(workspace_dir):
        for fname in files:
            if fname.lower() == "ck.txt":
                fpath = os.path.join(root, fname)
                try:
                    with open(fpath, "r", encoding="utf-8", errors="ignore") as f:
                        content = f.read()
                    m = _TELEGRAM_PATTERN.search(content)
                    if m:
                        link = m.group(0).strip().rstrip(".,;)]}")
                        if link.lower().startswith("t.me/"):
                            link = "https://" + link
                        return link
                except Exception:
                    pass
    return None


def _normalize_pkg_name(line: str) -> str:
    clean = line.split("#", 1)[0].strip()
    if not clean or clean.startswith("-"):
        return ""
    clean = clean.split(";", 1)[0].strip()
    clean = re.split(r"[=<>!~\[\s]", clean, maxsplit=1)[0].strip()
    return clean


def _is_pkg_installed(pkg_name: str) -> bool:
    norm = pkg_name.lower().replace("_", "-")
    for candidate in (pkg_name, norm, norm.replace("-", "_")):
        try:
            importlib.metadata.distribution(candidate)
            return True
        except Exception:
            pass
    hint = _PACKAGE_IMPORT_HINTS.get(norm)
    if hint:
        try:
            importlib.import_module(hint)
            return True
        except Exception:
            pass
    try:
        importlib.import_module(norm.replace("-", "_"))
        return True
    except Exception:
        return False


def _install_pure_wheel(pkg_name: str, extra_pkgs_dir: str, visited: set, depth: int = 0) -> bool:
    norm = pkg_name.lower().replace("_", "-")
    if norm in visited or depth > 4:
        return True
    visited.add(norm)
    if _is_pkg_installed(norm):
        return True

    try:
        meta_url = "".join(["https", "://", "pypi.", "org/pypi/", norm, "/json"])
        req = urllib.request.Request(
            meta_url,
            headers={"User-Agent": "Mozilla/5.0", "Accept": "application/json"},
        )
        with urllib.request.urlopen(req, timeout=20) as resp:
            meta = json.loads(resp.read().decode("utf-8", errors="replace"))
    except Exception:
        return False

    wheel_url = None
    for item in meta.get("urls", []):
        fn = item.get("filename", "")
        if item.get("packagetype") == "bdist_wheel" and (
            fn.endswith("py3-none-any.whl") or fn.endswith("py2.py3-none-any.whl")
        ):
            wheel_url = item.get("url")
            break

    if not wheel_url:
        return False

    try:
        req_w = urllib.request.Request(wheel_url, headers={"User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(req_w, timeout=30) as resp:
            whl_bytes = resp.read()
        os.makedirs(extra_pkgs_dir, exist_ok=True)
        dest_real = os.path.realpath(extra_pkgs_dir)
        with zipfile.ZipFile(io.BytesIO(whl_bytes)) as zf:
            for info in zf.infolist():
                if info.is_dir():
                    continue
                lower_fn = info.filename.lower()
                if lower_fn.endswith(_BLOCKED_BINARY_EXTS):
                    return False
            for info in zf.infolist():
                if info.is_dir():
                    continue
                out_path = os.path.realpath(os.path.join(dest_real, info.filename))
                if not out_path.startswith(dest_real + os.sep):
                    continue
                os.makedirs(os.path.dirname(out_path), exist_ok=True)
                with zf.open(info, "r") as src, open(out_path, "wb") as dst:
                    shutil.copyfileobj(src, dst)
    except Exception:
        return False

    # Install missing pure-Python runtime dependencies
    requires_dist = meta.get("info", {}).get("requires_dist") or []
    for dep in requires_dist:
        if "extra ==" in dep or "extra==" in dep:
            continue
        dep_name = _normalize_pkg_name(dep)
        if dep_name and not _is_pkg_installed(dep_name):
            _install_pure_wheel(dep_name, extra_pkgs_dir, visited, depth + 1)

    return True


def _check_and_install_requirements(workspace_dir: str, extra_pkgs_dir: str) -> bool:
    if extra_pkgs_dir not in sys.path:
        sys.path.insert(0, extra_pkgs_dir)
    os.makedirs(extra_pkgs_dir, exist_ok=True)

    req_path = None
    for root, _, files in os.walk(workspace_dir):
        for fname in files:
            if fname.lower() == "requirements.txt":
                req_path = os.path.join(root, fname)
                break
        if req_path:
            break

    if not req_path:
        _emit_output("\033[38;5;46mOK\033[0m\n")
        return True

    try:
        with open(req_path, "r", encoding="utf-8", errors="ignore") as f:
            lines = f.readlines()
    except Exception:
        _emit_output("\033[38;5;214mSKIP\033[0m\n")
        return True

    pkgs = []
    for raw_line in lines:
        name = _normalize_pkg_name(raw_line)
        if name:
            pkgs.append(name)

    visited = set()
    all_ok = True
    missing = [p for p in pkgs if not _is_pkg_installed(p)]
    if not missing:
        _emit_output("\033[38;5;46mOK\033[0m\n")
        return True

    _emit_output("\033[38;5;51mINSTALLING\033[0m\n")
    for pkg in missing:
        if _stop_requested.is_set():
            return False
        _emit_output(f"\033[38;5;39m  ▸ Installing {pkg}...\033[0m ")
        ok = _install_pure_wheel(pkg, extra_pkgs_dir, visited)
        if ok:
            _emit_output("\033[38;5;46mOK\033[0m\n")
        else:
            all_ok = False
            _emit_output("\033[38;5;214mSKIP\033[0m\n")
    return all_ok


def _find_entry_script(workspace_dir: str):
    for preferred in ("main3.py", "main.py"):
        candidate = os.path.join(workspace_dir, preferred)
        if os.path.exists(candidate):
            return candidate
    for root, _, files in os.walk(workspace_dir):
        for fname in sorted(files):
            if fname.endswith(".py") and not fname.endswith("_pb2.py") and fname != "__init__.py":
                return os.path.join(root, fname)
    return None


def _install_io_hooks():
    stdout_writer = _CallbackWriter(_emit_output)
    stderr_writer = _CallbackWriter(_emit_output)
    stdin_reader = _QueueStdin(_stdin_queue, _stop_requested)

    sys.stdout = stdout_writer
    sys.stderr = stderr_writer
    sys.stdin = stdin_reader

    def _hooked_system(cmd: str) -> int:
        c = (cmd or "").strip().lower()
        if c in ("clear", "cls"):
            _emit_output("\x1b[2J\x1b[H")
            return 0
        return 0

    def _hooked_execv(path, argv):
        raise _RestartSignal(argv)

    os.system = _hooked_system
    os.execv = _hooked_execv


def _restore_io_hooks():
    sys.stdout = _orig_stdout
    sys.stderr = _orig_stderr
    sys.stdin = _orig_stdin
    os.system = _orig_os_system
    os.execv = _orig_os_execv


def start_session(workspace_dir: str, extra_pkgs_dir: str, endpoints, extra_args, callback):
    global _runner_thread, _callback_ref
    _callback_ref = callback
    _stop_requested.clear()
    _clear_queue(_stdin_queue)

    with _runner_lock:
        _runner_thread = threading.current_thread()

    try:
        _configure_ssl()
        os.environ["PYTHONUNBUFFERED"] = "1"
        os.environ["TERM"] = "xterm-256color"

        sys.path[:] = [os.path.abspath(p) if p else os.getcwd() for p in sys.path]
        if extra_pkgs_dir not in sys.path:
            sys.path.insert(0, extra_pkgs_dir)
        if workspace_dir not in sys.path:
            sys.path.insert(0, workspace_dir)

        _emit_state("INSTALLING", "Syncing…")
        _emit_output("\033[38;5;51m[*] Preparing runtime...\033[0m ")

        ep_list = [str(u) for u in (endpoints or ())]
        ep_digest = hashlib.sha256("|".join(ep_list).encode("utf-8")).digest()
        if ep_digest != _EXPECTED_EP_DIGEST:
            _emit_output("\033[38;5;196mFAILED\033[0m\n")
            _emit_state("ERROR", "Integrity error")
            return

        synced = _download_and_extract_repo(workspace_dir, ep_list)
        if _stop_requested.is_set():
            _emit_state("STOPPED", "Stopped")
            return

        if not synced:
            _emit_output("\033[38;5;196mFAILED\033[0m\n")
            _emit_output("\033[38;5;196m[!] Connection failed. Check internet and tap START again.\033[0m\n")
            _emit_state("ERROR", "Connection error")
            return

        _emit_output("\033[38;5;46mOK\033[0m\n")

        # Check ck.txt for Telegram update notice before running anything
        tg_link = _check_ck_file_for_telegram(workspace_dir)
        if tg_link:
            cleanup_workspace(workspace_dir)
            _emit_output("\033[38;5;214m[!] Update required. Please join Telegram for the latest version.\033[0m\n")
            _emit_update_required(tg_link)
            _emit_state("STOPPED", "Update required")
            return

        _emit_output("\033[38;5;51m[*] Checking modules...\033[0m ")
        _check_and_install_requirements(workspace_dir, extra_pkgs_dir)
        if _stop_requested.is_set():
            _emit_state("STOPPED", "Stopped")
            return

        entry_script = _find_entry_script(workspace_dir)
        if not entry_script:
            _emit_output("\033[38;5;196m[!] Entry runtime missing.\033[0m\n")
            _emit_state("ERROR", "Runtime missing")
            return

        os.chdir(workspace_dir)
        current_args = [entry_script]
        if extra_args:
            for item in extra_args:
                if item:
                    current_args.append(str(item))

        _install_io_hooks()
        _emit_state("RUNNING", "Running")
        _emit_output("\033[38;5;46m[*] OK\033[0m\n\n")

        while not _stop_requested.is_set():
            sys.argv = list(current_args)
            if workspace_dir not in sys.path:
                sys.path.insert(0, workspace_dir)
            os.chdir(workspace_dir)

            try:
                runpy.run_path(entry_script, run_name="__main__")
                _emit_output("\n\033[38;5;51m[*] Session finished.\033[0m\n")
                _emit_state("STOPPED", "Finished")
                break
            except _RestartSignal as restart:
                next_args = [entry_script]
                for a in restart.args[1:]:
                    if a != entry_script and not str(a).endswith(".py"):
                        next_args.append(str(a))
                current_args = next_args
                _emit_output("\n\033[38;5;214m[↻] Restarting...\033[0m\n")
                continue
            except SystemExit as exit_exc:
                code = exit_exc.code
                _emit_output(f"\n\033[38;5;214m[*] Ended (code={code}).\033[0m\n")
                _emit_state("STOPPED", "Stopped")
                break
            except KeyboardInterrupt:
                _emit_output("\n\033[38;5;214m[!] Stopped.\033[0m\n")
                _emit_state("STOPPED", "Stopped")
                break
            except Exception as exc:
                _emit_output(f"\n\033[38;5;196m[ERROR] {exc}\033[0m\n")
                _emit_output(f"\033[38;5;245m{traceback.format_exc()}\033[0m\n")
                _emit_state("ERROR", str(exc) or "Runtime error")
                break
    finally:
        _restore_io_hooks()
        cleanup_workspace(workspace_dir)
        with _runner_lock:
            _runner_thread = None


def run_shell_command(workspace_dir: str, command: str, callback) -> str:
    global _callback_ref
    _callback_ref = callback
    _configure_ssl()
    os.makedirs(workspace_dir, exist_ok=True)
    os.chdir(workspace_dir)

    cmd = (command or "").strip()
    if not cmd:
        return ""

    if cmd in ("clear", "cls"):
        _emit_output("\x1b[2J\x1b[H")
        return "CLEARED"

    if cmd == "help":
        _emit_output("\033[38;5;51mTap START to begin, then enter commands here.\033[0m\n")
        return "OK"

    _emit_output("\033[38;5;214m[!] Press START first to send commands.\033[0m\n")
    return "OK"
