# -*- coding: utf-8 -*-
"""
PyRunner Runtime Bridge for Chaquopy
Silently prepares internal modules, verifies dependencies without exposing
internal file names, hooks stdin/stdout/stderr/os.system/os.execv cleanly,
and executes the bundled engine inside an Android Foreground Service.
"""
import ctypes
import importlib
import importlib.metadata
import io
import os
import queue
import runpy
import ssl
import sys
import threading
import time
import traceback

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


class _RestartSignal(BaseException):
    """Raised when os.execv is called to restart inside the same process."""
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


def prepare_environment(workspace_dir: str) -> bool:
    """
    Prepares runtime packages and internal modules silently without exposing file names.
    Never calls importlib.reload on protobuf *_pb2 modules so restarts remain error-free.
    """
    _configure_ssl()
    os.environ["PYTHONUNBUFFERED"] = "1"
    os.environ["TERM"] = "xterm-256color"

    sys.path[:] = [os.path.abspath(p) if p else os.getcwd() for p in sys.path]
    if workspace_dir not in sys.path:
        sys.path.insert(0, workspace_dir)
    os.chdir(workspace_dir)

    _emit_state("INSTALLING", "Installing modules…")
    _emit_output("\033[38;5;51m[*] Initializing environment & verifying modules...\033[0m\n")

    pip_specs = [
        ("httpx", "httpx"),
        ("google-play-scraper", "google_play_scraper"),
        ("pycryptodome", "Crypto.Cipher.AES"),
        ("protobuf-decoder", "protobuf_decoder.protobuf_decoder"),
        ("protobuf", "google.protobuf"),
        ("requests", "requests"),
        ("aiohttp", "aiohttp"),
        ("flask", "flask"),
    ]

    all_ok = True
    for dist_name, import_name in pip_specs:
        if _stop_requested.is_set():
            return False
        _emit_output(f"\033[38;5;39m  ▸ {dist_name}...\033[0m ")
        try:
            mod = importlib.import_module(import_name)
            try:
                ver = importlib.metadata.version(dist_name)
            except Exception:
                ver = "ready" if dist_name == "flask" else getattr(mod, "__version__", "ready")
            _emit_output(f"\033[38;5;46mOK ({ver})\033[0m\n")
        except Exception as exc:
            all_ok = False
            _emit_output(f"\033[38;5;196mERR ({exc})\033[0m\n")
        time.sleep(0.05)

    # Pre-verify internal modules once without calling reload (protobuf pools cannot re-add same proto)
    internal_modules = (
        "homor_rudp",
        "message_ids",
        "data_pb2",
        "StartMatch_pb2",
        "thunderFF_pb2",
    )
    for mod_name in internal_modules:
        if _stop_requested.is_set():
            return False
        try:
            if mod_name not in sys.modules:
                importlib.import_module(mod_name)
        except Exception as exc:
            all_ok = False
            _emit_output(f"\033[38;5;196m[!] Runtime module check failed: {exc}\033[0m\n")

    if all_ok:
        _emit_output("\033[38;5;46m[✔] All modules ready. Launching terminal session...\033[0m\n\n")
    else:
        _emit_output("\033[38;5;214m[!] Environment initialized with warnings.\033[0m\n\n")
    return all_ok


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


def start_session(workspace_dir: str, extra_args, callback):
    global _runner_thread, _callback_ref
    _callback_ref = callback
    _stop_requested.clear()
    _clear_queue(_stdin_queue)

    with _runner_lock:
        _runner_thread = threading.current_thread()

    try:
        prepare_environment(workspace_dir)
        if _stop_requested.is_set():
            _emit_state("STOPPED", "Stopped")
            return

        main_script = os.path.join(workspace_dir, "main3.py")
        if not os.path.exists(main_script):
            _emit_output("\033[38;5;196m[ERROR] Runtime payload missing.\033[0m\n")
            _emit_state("ERROR", "Runtime missing")
            return

        current_args = [main_script]
        if extra_args:
            for item in extra_args:
                if item:
                    current_args.append(str(item))

        _install_io_hooks()
        _emit_state("RUNNING", "Running in background")

        while not _stop_requested.is_set():
            sys.argv = list(current_args)
            if workspace_dir not in sys.path:
                sys.path.insert(0, workspace_dir)
            os.chdir(workspace_dir)

            try:
                runpy.run_path(main_script, run_name="__main__")
                _emit_output("\n\033[38;5;51m[*] Session finished.\033[0m\n")
                _emit_state("STOPPED", "Finished")
                break
            except _RestartSignal as restart:
                next_args = [main_script]
                for a in restart.args[1:]:
                    if a != main_script and not str(a).endswith("main3.py"):
                        next_args.append(str(a))
                current_args = next_args
                _emit_output("\n\033[38;5;214m[↻] Restarting session...\033[0m\n")
                continue
            except SystemExit as exit_exc:
                code = exit_exc.code
                _emit_output(f"\n\033[38;5;214m[*] Session ended (code={code}).\033[0m\n")
                _emit_state("STOPPED", "Stopped")
                break
            except KeyboardInterrupt:
                _emit_output("\n\033[38;5;214m[!] Stopped by user.\033[0m\n")
                _emit_state("STOPPED", "Stopped")
                break
            except Exception as exc:
                _emit_output(f"\n\033[38;5;196m[ERROR] {exc}\033[0m\n")
                _emit_output(f"\033[38;5;245m{traceback.format_exc()}\033[0m\n")
                _emit_state("ERROR", str(exc) or "Runtime error")
                break
    finally:
        _restore_io_hooks()
        with _runner_lock:
            _runner_thread = None


def run_shell_command(workspace_dir: str, command: str, callback) -> str:
    """
    Executes terminal commands when idle without exposing hidden workspace files.
    """
    global _callback_ref
    _callback_ref = callback
    _configure_ssl()
    sys.path[:] = [os.path.abspath(p) if p else os.getcwd() for p in sys.path]
    if workspace_dir not in sys.path:
        sys.path.insert(0, workspace_dir)
    os.chdir(workspace_dir)

    cmd = (command or "").strip()
    if not cmd:
        return ""

    if cmd in ("clear", "cls"):
        _emit_output("\x1b[2J\x1b[H")
        return "CLEARED"

    if cmd == "help":
        _emit_output(
            "\033[38;5;51mTerminal Ready:\033[0m Tap \033[38;5;46mSTART\033[0m or type "
            "\033[38;5;46mstart\033[0m / \033[38;5;46mclear\033[0m.\n"
        )
        return "OK"

    _install_io_hooks()
    try:
        ns = {"__name__": "__main__", "os": os, "sys": sys}
        try:
            val = eval(compile(cmd, "<terminal>", "eval"), ns)
            if val is not None:
                _emit_output(repr(val) + "\n")
        except SyntaxError:
            exec(compile(cmd, "<terminal>", "exec"), ns)
    except Exception:
        _emit_output(f"\033[38;5;196m{traceback.format_exc()}\033[0m\n")
    finally:
        _restore_io_hooks()
    return "OK"
