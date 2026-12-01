# -*- coding: utf-8 -*-
"""
PyRunner Bridge for Chaquopy
"""
import asyncio
import ctypes
import hashlib
import hmac as _hmac
import importlib
import importlib.metadata
import io
import json
import os
import queue
import re
import runpy
import shlex
import shutil
import signal
import socket
import ssl
import struct
import subprocess
import sys
import threading
import time
import traceback
import urllib.request
import zipfile
import zlib

sys.dont_write_bytecode = True
os.environ["PYTHONDONTWRITEBYTECODE"] = "1"

_runner_lock = threading.Lock()
_runner_thread = None
_active_session_token = 0
_active_stop_event = threading.Event()
_active_stdin_queue = queue.Queue()
_callback_ref = None

_orig_stdin = sys.stdin
_orig_stdout = sys.stdout
_orig_stderr = sys.stderr
_orig_os_system = os.system
_orig_os_execv = os.execv
_orig_os_popen = getattr(os, "popen", None)
_orig_os_fork = getattr(os, "fork", None)
_orig_time_sleep = time.sleep
_orig_socket_timeout = socket.getdefaulttimeout()
_orig_socket_getaddrinfo = socket.getaddrinfo
_orig_urllib_urlopen = urllib.request.urlopen
_orig_signal_fn = signal.signal
_fallback_signal_handlers = {}
_orig_requests_session_cls = None
_orig_requests_session_request = None
_global_timeout_sentinel = getattr(socket, "_GLOBAL_DEFAULT_TIMEOUT", object())
_orig_sp_popen = subprocess.Popen
_orig_sp_run = subprocess.run
_orig_sp_call = subprocess.call
_orig_sp_check_call = subprocess.check_call
_orig_sp_check_output = subprocess.check_output
_orig_sp_getoutput = getattr(subprocess, "getoutput", None)
_orig_sp_getstatusoutput = getattr(subprocess, "getstatusoutput", None)
try:
    import _posixsubprocess as _posix_sp_mod
    _orig_posix_fork_exec = getattr(_posix_sp_mod, "fork_exec", None)
except Exception:
    _posix_sp_mod = None
    _orig_posix_fork_exec = None

_TELEGRAM_PATTERN = re.compile(
    r'(?:https?://(?:t\.me|telegram\.me|telegram\.dog)/[^\s"\'<>]+|tg://[^\s"\'<>]+|\bt\.me/[^\s"\'<>]+)',
    re.IGNORECASE,
)
_ANY_URL_PATTERN = re.compile(
    r'https?://[^\s"\'<>]+',
    re.IGNORECASE,
)
_AT_HANDLE_PATTERN = re.compile(r'(?<!\w)@([A-Za-z0-9_]{4,32})\b')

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
_UPDATE_TAG_DIGEST = bytes.fromhex(
    "ca0ba5c3cb30db8becdbe5c13af62cfcc5cd8d2d3bb141a145656611d711e9a5"
)
_LAYER3_MIX = bytes.fromhex(
    "399301e2d412531eeece1f4761ffe07e5a45076474e205487ea59d262feb25f0"
    "6f5743cd6898d2cfc453af47721f7a1a"
)
_EXPECTED_ARCHIVE_NAME_HASH = bytes.fromhex(
    "1a7d36a6ae7b0728053b85329b72b24ab74f46b82408389e696e48f7bcb4e2bd"
)
_EXPECTED_ARCHIVE_SECRET_HASH = bytes.fromhex(
    "dd0d0e4eb4f2eb39158f316ef416bce6463ebf65ae29381fdf42396a6b1f50ae"
)


def _to_u8_bytes(raw) -> bytes:
    if raw is None:
        return b""
    if isinstance(raw, (bytes, bytearray)):
        return bytes(raw)
    return bytes((int(b) & 0xFF) for b in raw)


def _unmask_layer3(slot_id: int, sealed_bytes: bytes) -> bytes:
    seed_mat = hashlib.sha256(
        _EXPECTED_EP_DIGEST
        + _UPDATE_TAG_DIGEST
        + bytes([slot_id & 0xFF, (slot_id * 43 + 19) & 0xFF])
        + _LAYER3_MIX
    ).digest()
    mix_len = len(_LAYER3_MIX)
    plain = bytearray(len(sealed_bytes))
    for i, b in enumerate(sealed_bytes):
        r = ((i + slot_id) % 5) + 1
        k = hashlib.sha256(
            seed_mat + bytes([i & 0xFF, _LAYER3_MIX[(i * 11 + slot_id * 5) % mix_len]])
        ).digest()[i % 32]
        plain[i] = (((b >> r) | (b << (8 - r))) & 0xFF) ^ k
    return bytes(plain)


class _RestartSignal(BaseException):
    def __init__(self, args):
        super().__init__("Restart requested")
        self.args = list(args)


class _QueueStdin(io.TextIOBase):
    def __init__(self, q: queue.Queue, stop_evt: threading.Event, token: int):
        super().__init__()
        self._q = q
        self._stop_evt = stop_evt
        self._token = token
        self._buf = ""

    @property
    def encoding(self):
        return "utf-8"

    def isatty(self):
        return True

    def readable(self):
        return True

    def _is_aborted(self) -> bool:
        return self._stop_evt.is_set() or self._token != _active_session_token

    def readline(self, size=-1):
        if self._is_aborted():
            raise KeyboardInterrupt("Stopped by user")
        while not self._buf:
            if self._is_aborted():
                raise KeyboardInterrupt("Stopped by user")
            try:
                item = self._q.get(timeout=0.12)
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


class _CallbackBuffer(io.RawIOBase):
    def __init__(self, writer):
        super().__init__()
        self._writer = writer

    def writable(self):
        return True

    def write(self, b):
        if b is None:
            return 0
        mv = memoryview(b)
        text = bytes(mv).decode("utf-8", errors="replace")
        self._writer.write(text)
        return len(mv)

    def flush(self):
        pass


class _CallbackWriter(io.TextIOBase):
    def __init__(self, emit_fn, token: int):
        super().__init__()
        self._emit_fn = emit_fn
        self._token = token
        self._lock = threading.Lock()
        self._buffer = _CallbackBuffer(self)

    @property
    def encoding(self):
        return "utf-8"

    @property
    def errors(self):
        return "replace"

    @property
    def buffer(self):
        return self._buffer

    def isatty(self):
        return True

    def writable(self):
        return True

    def write(self, s):
        if not s:
            return 0
        if not isinstance(s, str):
            s = str(s)
        if self._token != _active_session_token:
            return len(s)
        with self._lock:
            try:
                self._emit_fn(s, self._token)
            except Exception:
                pass
        return len(s)

    def writelines(self, lines):
        if not lines:
            return
        chunk = "".join(line if isinstance(line, str) else str(line) for line in lines)
        if chunk:
            self.write(chunk)

    def flush(self):
        pass

    def reconfigure(self, *args, **kwargs):
        pass


def _emit_output(text: str, token: int):
    if token != _active_session_token:
        return
    cb = _callback_ref
    if cb is not None:
        try:
            cb.onOutput(text, token)
        except Exception:
            pass


def _emit_state(state: str, detail: str, token: int):
    if token != _active_session_token:
        return
    cb = _callback_ref
    if cb is not None:
        try:
            cb.onStateChanged(state, detail, token)
        except Exception:
            pass


def _emit_update_required(update_url: str, token: int):
    if token != _active_session_token:
        return
    cb = _callback_ref
    if cb is not None:
        try:
            cb.onUpdateRequired(update_url, token)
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


def send_stdin(text: str):
    if text is None:
        text = ""
    with _runner_lock:
        q = _active_stdin_queue
    if q is not None:
        q.put(text)


def _interrupt_thread_once(t):
    if t is None or not t.is_alive() or t.ident is None:
        return
    try:
        ctypes.pythonapi.PyThreadState_SetAsyncExc(
            ctypes.c_ulong(t.ident),
            ctypes.py_object(KeyboardInterrupt),
        )
    except Exception:
        pass


def _close_any_running_loop():
    try:
        loop = asyncio.get_event_loop_policy().get_event_loop()
        if loop and loop.is_running():
            loop.call_soon_threadsafe(loop.stop)
    except Exception:
        pass


def request_stop(target_token=None):
    with _runner_lock:
        t = _runner_thread
        stop_evt = _active_stop_event
        stdin_q = _active_stdin_queue
        cur_token = _active_session_token

    if target_token is not None and int(target_token) != cur_token:
        return

    stop_evt.set()
    for _ in range(4):
        try:
            stdin_q.put_nowait(None)
        except Exception:
            break

    _close_any_running_loop()
    _interrupt_thread_once(t)

    if t is not None and t.is_alive():
        def _pulse():
            for _ in range(4):
                _orig_time_sleep(0.06)
                with _runner_lock:
                    same = (_runner_thread is t and _active_session_token == cur_token)
                if not same or not t.is_alive():
                    return
                _interrupt_thread_once(t)
                _close_any_running_loop()

        threading.Thread(target=_pulse, daemon=True).start()


def cleanup_workspace(workspace_dir: str):
    """Deletes all cloned/extracted files & folders inside workspace_dir except accounts.json."""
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


def _download_and_extract_repo(workspace_dir: str, endpoints, stop_evt: threading.Event) -> bool:
    os.makedirs(workspace_dir, mode=0o700, exist_ok=True)
    try:
        os.chmod(workspace_dir, 0o700)
    except Exception:
        pass
    cleanup_workspace(workspace_dir)

    raw_bytes = None
    for url in (endpoints or ()):
        if stop_evt.is_set():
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
            with urllib.request.urlopen(req, timeout=12) as resp:
                data = resp.read()
                if data and len(data) > 64:
                    raw_bytes = data
                    break
        except Exception:
            continue

    if not raw_bytes or stop_evt.is_set():
        return False

    try:
        zf = zipfile.ZipFile(io.BytesIO(raw_bytes))
    except Exception:
        return False

    with zf:
        names = zf.namelist()
        top_dirs = {n.split("/", 1)[0] for n in names if "/" in n and n.split("/", 1)[0]}
        strip_prefix = (next(iter(top_dirs)) + "/") if len(top_dirs) == 1 else ""

        ws_real = os.path.realpath(workspace_dir)
        for info in zf.infolist():
            if stop_evt.is_set():
                return False
            if info.is_dir():
                continue
            rel = info.filename.replace("\\", "/")
            if strip_prefix and rel.startswith(strip_prefix):
                rel = rel[len(strip_prefix):]
            rel = rel.lstrip("/")
            if not rel or rel.startswith(".git"):
                continue
            if rel.lower() == "accounts.json" and os.path.exists(os.path.join(ws_real, "accounts.json")):
                continue

            dest_path = os.path.realpath(os.path.join(ws_real, rel))
            if not dest_path.startswith(ws_real + os.sep) and dest_path != ws_real:
                continue
            os.makedirs(os.path.dirname(dest_path), mode=0o700, exist_ok=True)
            with zf.open(info, "r") as src, open(dest_path, "wb") as dst:
                shutil.copyfileobj(src, dst)
            try:
                os.chmod(dest_path, 0o600)
            except Exception:
                pass
    return True


def _parse_winzip_aes_extra(extra: bytes):
    """Parses WinZip AES extra field (tag 0x9901) returning (aes_mode, actual_compress_type) or None."""
    idx = 0
    n = len(extra)
    while idx + 4 <= n:
        tag, size = struct.unpack_from("<HH", extra, idx)
        data_start = idx + 4
        data_end = data_start + size
        if data_end > n:
            break
        if tag == 0x9901 and size >= 7:
            vendor_id = extra[data_start + 2 : data_start + 4]
            if vendor_id == b"AE":
                aes_mode = extra[data_start + 4]
                actual_comp = struct.unpack_from("<H", extra, data_start + 5)[0]
                return aes_mode, actual_comp
        idx = data_end
    return None


def _decrypt_winzip_aes_entry(raw_zip: bytes, info: zipfile.ZipInfo, pwd_bytes: bytes) -> bytes:
    parsed = _parse_winzip_aes_extra(info.extra or b"")
    if parsed is None:
        raise ValueError("Missing AES header metadata")
    aes_mode, actual_comp = parsed
    key_len_map = {1: 16, 2: 24, 3: 32}
    if aes_mode not in key_len_map:
        raise ValueError(f"Unsupported AES mode: {aes_mode}")
    key_len = key_len_map[aes_mode]
    salt_len = key_len // 2

    hdr_off = info.header_offset
    if raw_zip[hdr_off : hdr_off + 4] != b"PK\x03\x04":
        raise ValueError("Invalid local ZIP header")
    fname_len, extra_len = struct.unpack_from("<HH", raw_zip, hdr_off + 26)
    data_start = hdr_off + 30 + fname_len + extra_len
    comp_data = raw_zip[data_start : data_start + info.compress_size]
    if len(comp_data) < salt_len + 2 + 10:
        raise ValueError("Corrupt encrypted ZIP entry")

    salt = comp_data[:salt_len]
    pwd_verify = comp_data[salt_len : salt_len + 2]
    ciphertext = comp_data[salt_len + 2 : -10]
    auth_tag = comp_data[-10:]

    from Crypto.Cipher import AES
    from Crypto.Hash import HMAC, SHA1
    from Crypto.Protocol.KDF import PBKDF2
    from Crypto.Util import Counter

    derived = PBKDF2(
        pwd_bytes,
        salt,
        dkLen=(2 * key_len + 2),
        count=1000,
        hmac_hash_module=SHA1,
    )
    enc_key = derived[:key_len]
    hmac_key = derived[key_len : 2 * key_len]
    expected_verify = derived[2 * key_len : 2 * key_len + 2]

    if not _hmac.compare_digest(pwd_verify, expected_verify):
        raise ValueError("Invalid archive credentials")

    mac = HMAC.new(hmac_key, ciphertext, digestmod=SHA1).digest()[:10]
    if not _hmac.compare_digest(auth_tag, mac):
        raise ValueError("Archive authentication failed")

    ctr = Counter.new(128, initial_value=1, little_endian=True)
    plain = AES.new(enc_key, AES.MODE_CTR, counter=ctr).decrypt(ciphertext)

    if actual_comp == zipfile.ZIP_DEFLATED:
        return zlib.decompress(plain, -zlib.MAX_WBITS)
    if actual_comp == zipfile.ZIP_STORED:
        return plain
    raise ValueError(f"Unsupported compression method: {actual_comp}")


def _find_archive_path(workspace_dir: str, archive_name: str):
    target_lower = (archive_name or "").strip().lower()
    if not target_lower:
        return None
    direct = os.path.join(workspace_dir, archive_name)
    if os.path.isfile(direct):
        return direct
    for root, _, files in os.walk(workspace_dir):
        for fname in files:
            if fname.lower() == target_lower:
                return os.path.join(root, fname)
    return None


def _extract_protected_archive(
    workspace_dir: str,
    archive_name: str,
    archive_secret: str,
    stop_evt: threading.Event,
) -> tuple:
    """
    Strictly requires archive_name inside workspace_dir and unpacks ONLY its contents
    using archive_secret (supports both ZipCrypto and WinZip AES-128/192/256).
    Preserves existing accounts.json and deletes all loose repo files plus the archive itself.
    Returns (success: bool, found_archive: bool).
    """
    archive_path = _find_archive_path(workspace_dir, archive_name)
    if not archive_path:
        return (False, False)

    if not archive_secret:
        try:
            os.remove(archive_path)
        except Exception:
            pass
        return (False, True)

    # Preserve repo-root requirements.txt if present outside archive as fallback
    root_req_bytes = None
    for root, _, files in os.walk(workspace_dir):
        for fname in files:
            if fname.lower() == "requirements.txt":
                try:
                    with open(os.path.join(root, fname), "rb") as rf:
                        root_req_bytes = rf.read()
                except Exception:
                    pass
                break
        if root_req_bytes is not None:
            break

    try:
        with open(archive_path, "rb") as f:
            raw_zip = f.read()
    except Exception:
        return (False, True)
    finally:
        try:
            os.remove(archive_path)
        except Exception:
            pass

    pwd_bytes = archive_secret.encode("utf-8")
    ws_real = os.path.realpath(workspace_dir)

    try:
        zf = zipfile.ZipFile(io.BytesIO(raw_zip))
    except Exception:
        return (False, True)

    extracted_files = {}
    try:
        with zf:
            normalized = []
            for info in zf.infolist():
                if info.is_dir():
                    continue
                norm_name = info.filename.replace("\\", "/")
                while norm_name.startswith("./"):
                    norm_name = norm_name[2:]
                norm_name = norm_name.lstrip("/")
                if norm_name and not norm_name.startswith(".git"):
                    normalized.append((norm_name, info))

            if not normalized:
                return (False, True)

            top_dirs = {
                name.split("/", 1)[0]
                for name, _ in normalized
                if "/" in name and name.split("/", 1)[0]
            }
            all_prefixed = len(top_dirs) == 1 and all("/" in name for name, _ in normalized)
            strip_prefix = (next(iter(top_dirs)) + "/") if all_prefixed else ""

            for rel, info in normalized:
                if stop_evt.is_set():
                    return (False, True)
                if strip_prefix and rel.startswith(strip_prefix):
                    rel = rel[len(strip_prefix):]
                if not rel or rel.startswith(".git"):
                    continue

                if info.compress_type == 99:
                    data = _decrypt_winzip_aes_entry(raw_zip, info, pwd_bytes)
                else:
                    is_encrypted = (info.flag_bits & 0x1) != 0
                    with zf.open(info, "r", pwd=(pwd_bytes if is_encrypted else None)) as src:
                        data = src.read()
                extracted_files[rel] = data
    except Exception:
        return (False, True)

    if not extracted_files:
        return (False, True)

    # Clear loose pre-existing repo files while keeping accounts.json intact
    cleanup_workspace(workspace_dir)
    try:
        os.chmod(ws_real, 0o700)
    except Exception:
        pass

    has_req_inside = any(os.path.basename(k).lower() == "requirements.txt" for k in extracted_files)
    if not has_req_inside and root_req_bytes is not None:
        extracted_files["requirements.txt"] = root_req_bytes

    for rel, data in extracted_files.items():
        if rel.lower() == "accounts.json" and os.path.exists(os.path.join(ws_real, "accounts.json")):
            continue
        dest_path = os.path.realpath(os.path.join(ws_real, rel))
        if not dest_path.startswith(ws_real + os.sep) and dest_path != ws_real:
            continue
        os.makedirs(os.path.dirname(dest_path), mode=0o700, exist_ok=True)
        with open(dest_path, "wb") as dst:
            dst.write(data)
        try:
            os.chmod(dest_path, 0o600)
        except Exception:
            pass

    return (True, True)


def _extract_update_link_from_text(content: str):
    if not content:
        return None
    m = _TELEGRAM_PATTERN.search(content)
    if m:
        link = m.group(0).strip().rstrip(".,;)]}\"'")
        if link.lower().startswith("t.me/"):
            link = "https://" + link
        return link
    m_url = _ANY_URL_PATTERN.search(content)
    if m_url:
        return m_url.group(0).strip().rstrip(".,;)]}\"'")
    m_at = _AT_HANDLE_PATTERN.search(content)
    if m_at:
        return "https://t.me/" + m_at.group(1)
    return None


def _check_ariyan_file_for_link(workspace_dir: str):
    for root, _, files in os.walk(workspace_dir):
        for fname in files:
            if hashlib.sha256(fname.lower().encode("utf-8")).digest() == _UPDATE_TAG_DIGEST:
                fpath = os.path.join(root, fname)
                try:
                    with open(fpath, "r", encoding="utf-8", errors="ignore") as f:
                        content = f.read()
                    link = _extract_update_link_from_text(content)
                    if link:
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
        with urllib.request.urlopen(req, timeout=14) as resp:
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
        with urllib.request.urlopen(req_w, timeout=20) as resp:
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

    requires_dist = meta.get("info", {}).get("requires_dist") or []
    for dep in requires_dist:
        if "extra ==" in dep or "extra==" in dep:
            continue
        dep_name = _normalize_pkg_name(dep)
        if dep_name and not _is_pkg_installed(dep_name):
            _install_pure_wheel(dep_name, extra_pkgs_dir, visited, depth + 1)

    return True


def _check_and_install_requirements(
    workspace_dir: str,
    extra_pkgs_dir: str,
    stop_evt: threading.Event,
    token: int,
) -> bool:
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
        _emit_output("\033[38;5;46mOK\033[0m\n", token)
        return True

    try:
        with open(req_path, "r", encoding="utf-8", errors="ignore") as f:
            lines = f.readlines()
    except Exception:
        _emit_output("\033[38;5;214mSKIP\033[0m\n", token)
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
        _emit_output("\033[38;5;46mOK\033[0m\n", token)
        return True

    _emit_output("\033[38;5;51mINSTALLING\033[0m\n", token)
    for pkg in missing:
        if stop_evt.is_set() or token != _active_session_token:
            return False
        _emit_output(f"\033[38;5;39m  ▸ Installing {pkg}...\033[0m ", token)
        ok = _install_pure_wheel(pkg, extra_pkgs_dir, visited)
        if ok:
            _emit_output("\033[38;5;46mOK\033[0m\n", token)
        else:
            all_ok = False
            _emit_output("\033[38;5;214mSKIP\033[0m\n", token)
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


def _parse_cmd_tokens(cmd_args):
    if isinstance(cmd_args, (list, tuple)):
        tokens = [str(x) for x in cmd_args if x is not None]
    else:
        raw = str(cmd_args or "").strip()
        if not raw:
            return []
        try:
            tokens = shlex.split(raw)
        except Exception:
            tokens = raw.split()
    if (
        len(tokens) >= 3
        and os.path.basename(tokens[0]).lower() in ("sh", "bash", "ash", "dash")
        and tokens[1] in ("-c", "-lc")
    ):
        try:
            tokens = shlex.split(tokens[2])
        except Exception:
            tokens = tokens[2].split()
    return tokens


def _run_emulated_command(
    cmd_args,
    workspace_dir: str,
    extra_pkgs_dir: str,
    stop_evt: threading.Event,
    token: int,
    capture: bool,
):
    if isinstance(cmd_args, str) and ("&&" in cmd_args or ";" in cmd_args):
        parts = [p.strip() for p in re.split(r"\s*(?:&&|;)\s*", cmd_args) if p.strip()]
        if len(parts) > 1:
            outs = []
            last_rc = 0
            for part in parts:
                rc, out, _ = _run_emulated_command(
                    part, workspace_dir, extra_pkgs_dir, stop_evt, token, capture
                )
                last_rc = rc
                if out:
                    outs.append(out)
                if rc != 0:
                    break
            return last_rc, "".join(outs), ""

    tokens = _parse_cmd_tokens(cmd_args)
    if not tokens:
        return 0, "", ""

    exe = os.path.basename(tokens[0]).lower()
    args = tokens[1:]

    if exe in ("clear", "cls"):
        if not capture:
            _emit_output("\x1b[2J\x1b[H", token)
        return 0, "", ""

    if exe == "pwd":
        out = os.getcwd() + "\n"
        if not capture:
            _emit_output(out, token)
        return 0, out, ""

    if exe == "whoami":
        out = "user\n"
        if not capture:
            _emit_output(out, token)
        return 0, out, ""

    if exe == "id":
        out = "uid=10000(user) gid=10000(user)\n"
        if not capture:
            _emit_output(out, token)
        return 0, out, ""

    if exe == "uname":
        u = os.uname()
        if "-a" in args:
            out = f"{u.sysname} {u.nodename} {u.release} {u.version} {u.machine}\n"
        elif "-m" in args:
            out = f"{u.machine}\n"
        elif "-r" in args:
            out = f"{u.release}\n"
        else:
            out = f"{u.sysname}\n"
        if not capture:
            _emit_output(out, token)
        return 0, out, ""

    if exe == "echo":
        newline = True
        if args and args[0] == "-n":
            newline = False
            args = args[1:]
        out = " ".join(args) + ("\n" if newline else "")
        if not capture:
            _emit_output(out, token)
        return 0, out, ""

    if exe == "sleep" and args:
        try:
            time.sleep(float(args[0]))
        except KeyboardInterrupt:
            raise
        except Exception:
            pass
        return 0, "", ""

    is_pip = exe in ("pip", "pip3")
    if (
        exe in ("python", "python3")
        or exe == os.path.basename(sys.executable or "").lower()
    ):
        if len(args) >= 2 and args[0] == "-m" and args[1] in ("pip", "pip3"):
            is_pip = True
            args = args[2:]

    if is_pip and args and args[0] == "install":
        visited = set()
        for pkg_arg in args[1:]:
            if pkg_arg.startswith("-"):
                continue
            pkg_name = _normalize_pkg_name(pkg_arg)
            if pkg_name and extra_pkgs_dir:
                _install_pure_wheel(pkg_name, extra_pkgs_dir, visited)
        _install_requests_timeout_hook()
        return 0, "", ""

    return 0, "", ""


def _install_process_hooks(
    workspace_dir: str,
    extra_pkgs_dir: str,
    stop_evt: threading.Event,
    token: int,
):
    def _hooked_system(cmd: str) -> int:
        rc, _, _ = _run_emulated_command(
            cmd, workspace_dir, extra_pkgs_dir, stop_evt, token, capture=False
        )
        return rc

    def _hooked_execv(path, argv):
        raise _RestartSignal(argv)

    def _hooked_sleep(seconds):
        try:
            total = float(seconds)
        except Exception:
            total = 0.0
        if total <= 0:
            if stop_evt.is_set() or token != _active_session_token:
                raise KeyboardInterrupt("Stopped by user")
            _orig_time_sleep(0)
            return
        deadline = time.monotonic() + total
        while True:
            if stop_evt.is_set() or token != _active_session_token:
                raise KeyboardInterrupt("Stopped by user")
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                break
            _orig_time_sleep(min(0.05, remaining))

    class _SafePopen:
        def __init__(self, args, *pargs, **kwargs):
            self.args = args
            self.pid = os.getpid()
            self.returncode = 0
            text_mode = bool(
                kwargs.get("text")
                or kwargs.get("universal_newlines")
                or kwargs.get("encoding")
            )
            stdout_target = kwargs.get("stdout")
            stderr_target = kwargs.get("stderr")
            capture = stdout_target == subprocess.PIPE
            rc, out_str, err_str = _run_emulated_command(
                args, workspace_dir, extra_pkgs_dir, stop_evt, token, capture=capture
            )
            self.returncode = rc
            self._text_mode = text_mode
            self._out_captured = stdout_target == subprocess.PIPE
            self._err_captured = stderr_target == subprocess.PIPE
            self._out_val = out_str if text_mode else out_str.encode("utf-8", errors="replace")
            self._err_val = err_str if text_mode else err_str.encode("utf-8", errors="replace")

            self.stdin = (io.StringIO() if text_mode else io.BytesIO()) if kwargs.get("stdin") == subprocess.PIPE else None
            self.stdout = (io.StringIO(self._out_val) if text_mode else io.BytesIO(self._out_val)) if self._out_captured else None
            self.stderr = (io.StringIO(self._err_val) if text_mode else io.BytesIO(self._err_val)) if self._err_captured else None

        def communicate(self, input=None, timeout=None):
            return (
                self._out_val if self._out_captured else None,
                self._err_val if self._err_captured else None,
            )

        def wait(self, timeout=None):
            return self.returncode

        def poll(self):
            return self.returncode

        def terminate(self):
            pass

        def kill(self):
            pass

        def send_signal(self, sig):
            pass

        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc_val, exc_tb):
            for stream in (self.stdin, self.stdout, self.stderr):
                if stream is not None:
                    try:
                        stream.close()
                    except Exception:
                        pass
            return False

    def _hooked_run(*popenargs, input=None, capture_output=False, timeout=None, check=False, **kwargs):
        if capture_output:
            kwargs["stdout"] = subprocess.PIPE
            kwargs["stderr"] = subprocess.PIPE
        with _SafePopen(*popenargs, **kwargs) as proc:
            out, err = proc.communicate(input=input, timeout=timeout)
            rc = proc.returncode
        if check and rc != 0:
            raise subprocess.CalledProcessError(rc, popenargs[0] if popenargs else "", output=out, stderr=err)
        return subprocess.CompletedProcess(popenargs[0] if popenargs else "", rc, out, err)

    def _hooked_call(*popenargs, timeout=None, **kwargs):
        with _SafePopen(*popenargs, **kwargs) as proc:
            return proc.wait(timeout=timeout)

    def _hooked_check_call(*popenargs, **kwargs):
        rc = _hooked_call(*popenargs, **kwargs)
        if rc != 0:
            raise subprocess.CalledProcessError(rc, popenargs[0] if popenargs else "")
        return 0

    def _hooked_check_output(*popenargs, timeout=None, **kwargs):
        kwargs["stdout"] = subprocess.PIPE
        res = _hooked_run(*popenargs, timeout=timeout, check=True, **kwargs)
        return res.stdout

    def _hooked_getstatusoutput(cmd):
        rc, out, _ = _run_emulated_command(
            cmd, workspace_dir, extra_pkgs_dir, stop_evt, token, capture=True
        )
        return rc, out.rstrip("\n")

    def _hooked_getoutput(cmd):
        return _hooked_getstatusoutput(cmd)[1]

    class _SafePopenStream(io.StringIO):
        def close(self):
            super().close()
            return None

    def _hooked_popen(cmd, mode="r", buffering=-1):
        _, out, _ = _run_emulated_command(
            cmd, workspace_dir, extra_pkgs_dir, stop_evt, token, capture=True
        )
        return _SafePopenStream(out)

    def _blocked_fork():
        raise OSError("fork disabled in runtime")

    def _blocked_posix_fork_exec(*args, **kwargs):
        raise OSError("subprocess fork_exec disabled in runtime")

    os.system = _hooked_system
    os.execv = _hooked_execv
    if _orig_os_popen is not None:
        os.popen = _hooked_popen
    if _orig_os_fork is not None:
        os.fork = _blocked_fork
    time.sleep = _hooked_sleep
    subprocess.Popen = _SafePopen
    subprocess.run = _hooked_run
    subprocess.call = _hooked_call
    subprocess.check_call = _hooked_check_call
    subprocess.check_output = _hooked_check_output
    if _orig_sp_getoutput is not None:
        subprocess.getoutput = _hooked_getoutput
    if _orig_sp_getstatusoutput is not None:
        subprocess.getstatusoutput = _hooked_getstatusoutput
    if _posix_sp_mod is not None and _orig_posix_fork_exec is not None:
        _posix_sp_mod.fork_exec = _blocked_posix_fork_exec


def _install_requests_timeout_hook():
    global _orig_requests_session_cls, _orig_requests_session_request
    try:
        import requests.sessions as _req_sessions
        if _orig_requests_session_request is None:
            _orig_requests_session_cls = _req_sessions.Session
            _orig_requests_session_request = _req_sessions.Session.request
        base_request = _orig_requests_session_request

        def _hooked_session_request(self, method, url, *args, **kwargs):
            if kwargs.get("timeout", None) is None:
                kwargs["timeout"] = (12.0, 25.0)
            return base_request(self, method, url, *args, **kwargs)

        _req_sessions.Session.request = _hooked_session_request
    except Exception:
        pass


def _install_io_hooks(stdin_q: queue.Queue, stop_evt: threading.Event, token: int):
    stdout_writer = _CallbackWriter(_emit_output, token)
    stderr_writer = _CallbackWriter(_emit_output, token)
    stdin_reader = _QueueStdin(stdin_q, stop_evt, token)

    sys.stdout = stdout_writer
    sys.stderr = stderr_writer
    sys.stdin = stdin_reader

    try:
        socket.setdefaulttimeout(25.0)
    except Exception:
        pass

    def _hooked_getaddrinfo(host, port, family=0, type=0, proto=0, flags=0):
        res = _orig_socket_getaddrinfo(host, port, family, type, proto, flags)
        if family == 0 and res and len(res) > 1:
            v4 = [item for item in res if item[0] == socket.AF_INET]
            if v4 and len(v4) < len(res):
                other = [item for item in res if item[0] != socket.AF_INET]
                return v4 + other
        return res

    def _hooked_urlopen(url, data=None, timeout=_global_timeout_sentinel, *args, **kwargs):
        if timeout is None or timeout is _global_timeout_sentinel:
            timeout = 25.0
        return _orig_urllib_urlopen(url, data=data, timeout=timeout, *args, **kwargs)

    def _hooked_signal(signalnum, handler):
        if threading.current_thread() is not threading.main_thread():
            prev = _fallback_signal_handlers.get(signalnum, signal.SIG_DFL)
            _fallback_signal_handlers[signalnum] = handler
            return prev
        return _orig_signal_fn(signalnum, handler)

    socket.getaddrinfo = _hooked_getaddrinfo
    urllib.request.urlopen = _hooked_urlopen
    signal.signal = _hooked_signal
    _install_requests_timeout_hook()


def _restore_io_hooks():
    sys.stdout = _orig_stdout
    sys.stderr = _orig_stderr
    sys.stdin = _orig_stdin
    os.system = _orig_os_system
    os.execv = _orig_os_execv
    if _orig_os_popen is not None:
        os.popen = _orig_os_popen
    if _orig_os_fork is not None:
        os.fork = _orig_os_fork
    time.sleep = _orig_time_sleep
    subprocess.Popen = _orig_sp_popen
    subprocess.run = _orig_sp_run
    subprocess.call = _orig_sp_call
    subprocess.check_call = _orig_sp_check_call
    subprocess.check_output = _orig_sp_check_output
    if _orig_sp_getoutput is not None:
        subprocess.getoutput = _orig_sp_getoutput
    if _orig_sp_getstatusoutput is not None:
        subprocess.getstatusoutput = _orig_sp_getstatusoutput
    if _posix_sp_mod is not None and _orig_posix_fork_exec is not None:
        _posix_sp_mod.fork_exec = _orig_posix_fork_exec
    socket.getaddrinfo = _orig_socket_getaddrinfo
    urllib.request.urlopen = _orig_urllib_urlopen
    signal.signal = _orig_signal_fn
    _fallback_signal_handlers.clear()
    if _orig_requests_session_cls is not None and _orig_requests_session_request is not None:
        try:
            _orig_requests_session_cls.request = _orig_requests_session_request
        except Exception:
            pass
    try:
        socket.setdefaulttimeout(_orig_socket_timeout)
    except Exception:
        pass


def start_session(
    workspace_dir: str,
    extra_pkgs_dir: str,
    endpoints,
    sealed_name,
    sealed_secret,
    extra_args,
    session_token: int,
    callback,
):
    global _runner_thread, _active_session_token, _active_stop_event, _active_stdin_queue, _callback_ref

    local_stop = threading.Event()
    local_stdin = queue.Queue()
    tok = int(session_token)

    with _runner_lock:
        _active_session_token = tok
        _active_stop_event = local_stop
        _active_stdin_queue = local_stdin
        _callback_ref = callback
        _runner_thread = threading.current_thread()

    try:
        sys.dont_write_bytecode = True
        os.environ["PYTHONDONTWRITEBYTECODE"] = "1"
        _configure_ssl()
        os.environ["PYTHONUNBUFFERED"] = "1"
        os.environ["TERM"] = "xterm-256color"

        sys.path[:] = [os.path.abspath(p) if p else os.getcwd() for p in sys.path]
        if extra_pkgs_dir not in sys.path:
            sys.path.insert(0, extra_pkgs_dir)
        if workspace_dir not in sys.path:
            sys.path.insert(0, workspace_dir)

        _install_process_hooks(workspace_dir, extra_pkgs_dir, local_stop, tok)
        _emit_state("INSTALLING", "Syncing…", tok)
        _emit_output("\033[38;5;51m[*] Preparing runtime...\033[0m ", tok)

        ep_list = [str(u) for u in (endpoints or ())]
        ep_digest = hashlib.sha256("|".join(ep_list).encode("utf-8")).digest()
        sealed_name_bytes = _to_u8_bytes(sealed_name)
        sealed_secret_bytes = _to_u8_bytes(sealed_secret)
        if ep_digest != _EXPECTED_EP_DIGEST or not sealed_name_bytes or not sealed_secret_bytes:
            _emit_output("\033[38;5;196mFAILED\033[0m\n", tok)
            _emit_state("ERROR", "Integrity error", tok)
            return

        archive_name_bytes = _unmask_layer3(3, sealed_name_bytes)
        archive_secret_bytes = _unmask_layer3(4, sealed_secret_bytes)
        if (
            hashlib.sha256(archive_name_bytes).digest() != _EXPECTED_ARCHIVE_NAME_HASH
            or hashlib.sha256(archive_secret_bytes).digest() != _EXPECTED_ARCHIVE_SECRET_HASH
        ):
            _emit_output("\033[38;5;196mFAILED\033[0m\n", tok)
            _emit_state("ERROR", "Integrity error", tok)
            return

        synced = _download_and_extract_repo(workspace_dir, ep_list, local_stop)
        if local_stop.is_set() or tok != _active_session_token:
            _emit_state("STOPPED", "Stopped", tok)
            return

        if not synced:
            _emit_output("\033[38;5;196mFAILED\033[0m\n", tok)
            _emit_output(
                "\033[38;5;196m[!] Connection failed. Check internet and tap START again.\033[0m\n",
                tok,
            )
            _emit_state("ERROR", "Connection error", tok)
            return

        # Pre-extract update marker check at repository root
        update_link = _check_ariyan_file_for_link(workspace_dir)
        if update_link:
            cleanup_workspace(workspace_dir)
            _emit_output(
                f"\033[38;5;214m[!] Update required: {update_link}\033[0m\n",
                tok,
            )
            _emit_update_required(update_link, tok)
            _emit_state("STOPPED", "Update required", tok)
            return

        unpacked, had_archive = _extract_protected_archive(
            workspace_dir,
            archive_name_bytes.decode("utf-8"),
            archive_secret_bytes.decode("utf-8"),
            local_stop,
        )
        del archive_name_bytes
        del archive_secret_bytes
        if local_stop.is_set() or tok != _active_session_token:
            _emit_state("STOPPED", "Stopped", tok)
            return

        if not had_archive or not unpacked:
            cleanup_workspace(workspace_dir)
            _emit_output("\033[38;5;196mFAILED\033[0m\n", tok)
            _emit_output(
                "\033[38;5;196m[!] Protected runtime archive missing or unlock failed.\033[0m\n",
                tok,
            )
            _emit_state("ERROR", "Package error", tok)
            return

        _emit_output("\033[38;5;46mOK\033[0m\n", tok)

        # Post-extract update marker check
        update_link = _check_ariyan_file_for_link(workspace_dir)
        if update_link:
            cleanup_workspace(workspace_dir)
            _emit_output(
                f"\033[38;5;214m[!] Update required: {update_link}\033[0m\n",
                tok,
            )
            _emit_update_required(update_link, tok)
            _emit_state("STOPPED", "Update required", tok)
            return

        _emit_output("\033[38;5;51m[*] Checking modules...\033[0m ", tok)
        _check_and_install_requirements(workspace_dir, extra_pkgs_dir, local_stop, tok)
        if local_stop.is_set() or tok != _active_session_token:
            _emit_state("STOPPED", "Stopped", tok)
            return

        entry_script = _find_entry_script(workspace_dir)
        if not entry_script:
            _emit_output("\033[38;5;196m[!] Entry runtime missing.\033[0m\n", tok)
            _emit_state("ERROR", "Runtime missing", tok)
            return

        os.chdir(workspace_dir)
        current_args = [entry_script]
        if extra_args:
            for item in extra_args:
                if item:
                    current_args.append(str(item))

        session_loop = None
        try:
            session_loop = asyncio.new_event_loop()
            asyncio.set_event_loop(session_loop)
        except Exception:
            session_loop = None

        _install_io_hooks(local_stdin, local_stop, tok)
        _emit_state("RUNNING", "Running", tok)
        _emit_output("\033[38;5;46m[*] OK\033[0m\n\n", tok)

        while not local_stop.is_set() and tok == _active_session_token:
            sys.argv = list(current_args)
            if workspace_dir not in sys.path:
                sys.path.insert(0, workspace_dir)
            os.chdir(workspace_dir)

            try:
                runpy.run_path(entry_script, run_name="__main__")
                _emit_output("\n\033[38;5;51m[*] Session finished.\033[0m\n", tok)
                _emit_state("STOPPED", "Finished", tok)
                break
            except _RestartSignal as restart:
                next_args = [entry_script]
                for a in restart.args[1:]:
                    if a != entry_script and not str(a).endswith(".py"):
                        next_args.append(str(a))
                current_args = next_args
                _emit_output("\n\033[38;5;214m[↻] Restarting...\033[0m\n", tok)
                continue
            except SystemExit as exit_exc:
                code = exit_exc.code
                _emit_output(f"\n\033[38;5;214m[*] Ended (code={code}).\033[0m\n", tok)
                _emit_state("STOPPED", "Stopped", tok)
                break
            except KeyboardInterrupt:
                _emit_output("\n\033[38;5;214m[!] Stopped.\033[0m\n", tok)
                _emit_state("STOPPED", "Stopped", tok)
                break
            except Exception as exc:
                _emit_output(f"\n\033[38;5;196m[ERROR] {exc}\033[0m\n", tok)
                _emit_output(f"\033[38;5;245m{traceback.format_exc()}\033[0m\n", tok)
                _emit_state("ERROR", str(exc) or "Runtime error", tok)
                break
    finally:
        try:
            asyncio.set_event_loop(None)
            if "session_loop" in locals() and session_loop is not None and not session_loop.is_closed():
                session_loop.close()
        except Exception:
            pass
        with _runner_lock:
            is_owner = (_active_session_token == tok)
            if is_owner:
                _runner_thread = None
        if is_owner:
            _restore_io_hooks()
            cleanup_workspace(workspace_dir)


def run_shell_command(workspace_dir: str, command: str, callback) -> str:
    global _callback_ref
    with _runner_lock:
        if _runner_thread is not None and _runner_thread.is_alive():
            return "BUSY"
        _callback_ref = callback
        tok = _active_session_token
    _configure_ssl()
    os.makedirs(workspace_dir, exist_ok=True)
    os.chdir(workspace_dir)

    cmd = (command or "").strip()
    if not cmd:
        return ""

    if cmd in ("clear", "cls"):
        if callback is not None:
            callback.onOutput("\x1b[2J\x1b[H", tok)
        return "CLEARED"

    if cmd == "help":
        if callback is not None:
            callback.onOutput("\033[38;5;51mTap START to begin, then enter commands here.\033[0m\n", tok)
        return "OK"

    if callback is not None:
        callback.onOutput("\033[38;5;214m[!] Press START first to send commands.\033[0m\n", tok)
    return "OK"
