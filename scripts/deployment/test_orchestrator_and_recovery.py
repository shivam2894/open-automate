#!/usr/bin/env python3
"""
Genuine Real-Workflow Regression Suite for OpenAutomate Phase 10:
- Release bundle assembly, symlink containment, strict digests & Compose mapping
- End-to-end orchestrator (Stages 1..7) & actual Window 1 subordinate rollback under set -e
- Window 1 & Window 2 crash reconciliation, pointer boundaries & Option B recovery
- Real TLS X.509 certificate & hostname validation across all HTTPS checks
- Credential lifecycle, permissions, redaction & post-reboot reconciler auth
- Concurrency locking races & lockout clearance invariants
- System-call instrumented durability (write -> fsync -> replace -> dir fsync)
- Actual Jenkinsfile structural verification & Stage 10/post script execution
"""

import os
import re
import sys
import ssl
import json
import time
import fcntl
import shutil
import hashlib
import tempfile
import datetime
import threading
import subprocess
import unittest
from http.server import HTTPServer, BaseHTTPRequestHandler

# Valid SHA-256 constants (64 lowercase hex chars)
CP_HASH_A = "1" * 64
WK_HASH_A = "2" * 64
CP_HASH_B = "3" * 64
WK_HASH_B = "4" * 64
CP_DIGEST_A = f"registry.cdac.in/openautomate/control-plane@sha256:{CP_HASH_A}"
WK_DIGEST_A = f"registry.cdac.in/openautomate/worker@sha256:{WK_HASH_A}"
CP_DIGEST_B = f"registry.cdac.in/openautomate/control-plane@sha256:{CP_HASH_B}"
WK_DIGEST_B = f"registry.cdac.in/openautomate/worker@sha256:{WK_HASH_B}"

REL_A = "release-20261110-aaa1111-b1"
REL_B = "release-20261111-bbb2222-b2"
REL_Z = "release-20261109-zzz0000-b0"

CANONICAL_COMPOSE_YAML = """version: '3.8'
services:
  openautomate-nginx:
    image: nginx:1.27-alpine
    container_name: openautomate-nginx
  openautomate-control-plane:
    image: registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT
    container_name: openautomate-control-plane
  openautomate-worker-1:
    image: registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT
    container_name: openautomate-worker-1
  openautomate-worker-2:
    image: registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT
    container_name: openautomate-worker-2
  openautomate-worker-3:
    image: registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT
    container_name: openautomate-worker-3
"""


def generate_tls_fixtures(out_dir):
    ca_key = os.path.join(out_dir, "ca.key")
    ca_crt = os.path.join(out_dir, "ca.crt")
    other_key = os.path.join(out_dir, "other_ca.key")
    other_crt = os.path.join(out_dir, "other_ca.crt")
    ext_valid = os.path.join(out_dir, "ext_valid.cnf")
    ext_mismatch = os.path.join(out_dir, "ext_mismatch.cnf")

    with open(ext_valid, "w") as f:
        f.write("basicConstraints=CA:FALSE\nkeyUsage=digitalSignature,keyEncipherment\nsubjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid,issuer\nsubjectAltName=DNS:localhost,IP:127.0.0.1\n")
    with open(ext_mismatch, "w") as f:
        f.write("basicConstraints=CA:FALSE\nkeyUsage=digitalSignature,keyEncipherment\nsubjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid,issuer\nsubjectAltName=DNS:wrong-host.example.invalid\n")

    for k, c, cn in ((ca_key, ca_crt, "OpenAutomate-Test-CA"), (other_key, other_crt, "Untrusted-CA")):
        subprocess.run(
            ["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
             "-keyout", k, "-out", c, "-days", "30", "-subj", f"/CN={cn}",
             "-addext", "basicConstraints=critical,CA:TRUE",
             "-addext", "keyUsage=critical,keyCertSign,cRLSign",
             "-addext", "subjectKeyIdentifier=hash"],
            check=True, capture_output=True
        )

    def sign_leaf(name, ck, cc, cn, ext_file, start_end=None):
        key = os.path.join(out_dir, f"{name}.key")
        csr = os.path.join(out_dir, f"{name}.csr")
        crt = os.path.join(out_dir, f"{name}.crt")
        subprocess.run(
            ["openssl", "req", "-newkey", "rsa:2048", "-nodes",
             "-keyout", key, "-out", csr, "-subj", f"/CN={cn}"],
            check=True, capture_output=True
        )
        if start_end:
            ca_cnf = os.path.join(out_dir, f"{name}_ca.cnf")
            idx = os.path.join(out_dir, f"{name}_index.txt")
            ser = os.path.join(out_dir, f"{name}_serial")
            open(idx, "w").close()
            with open(ser, "w") as sf:
                sf.write("01\n")
            with open(ca_cnf, "w") as cf:
                cf.write(f"""[ ca ]
default_ca = CA_default
[ CA_default ]
database = {idx}
serial = {ser}
new_certs_dir = {out_dir}
default_md = sha256
policy = policy_anything
[ policy_anything ]
commonName = supplied
""")
            subprocess.run(
                ["openssl", "ca", "-batch", "-config", ca_cnf, "-cert", cc, "-keyfile", ck,
                 "-startdate", start_end[0], "-enddate", start_end[1],
                 "-in", csr, "-out", crt, "-notext", "-extfile", ext_file],
                check=True, capture_output=True
            )
        else:
            subprocess.run(
                ["openssl", "x509", "-req", "-in", csr, "-CA", cc, "-CAkey", ck,
                 "-CAcreateserial", "-out", crt, "-days", "30", "-extfile", ext_file],
                check=True, capture_output=True
            )
        return key, crt

    corrupt_ca = os.path.join(out_dir, "corrupt_ca.crt")
    with open(corrupt_ca, "w") as f:
        f.write("CORRUPT PEM DATA\n")

    return {
        "ca_crt": ca_crt,
        "corrupt_ca": corrupt_ca,
        "valid": sign_leaf("valid", ca_key, ca_crt, "localhost", ext_valid),
        "untrusted": sign_leaf("untrusted", other_key, other_crt, "localhost", ext_valid),
        "mismatch": sign_leaf("mismatch", ca_key, ca_crt, "wrong-host.example.invalid", ext_mismatch),
        "expired": sign_leaf("expired", ca_key, ca_crt, "localhost", ext_valid, ("20200101000000Z", "20200102000000Z")),
    }


class MockEndpointHandler(BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        pass

    def do_GET(self):
        now_sec = time.time()
        now_ns = int(now_sec * 1e9)
        now_iso = datetime.datetime.now(datetime.timezone.utc).isoformat()
        server = self.server

        # Dynamic readiness control
        if getattr(server, "readiness_fail", False) and self.path.startswith("/actuator/health/readiness"):
            self.send_response(503)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(b'{"status":"DOWN"}')
            return

        if self.path.startswith("/actuator/health/readiness"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(b'{"status":"UP"}')

        elif self.path == "/" or self.path == "/index.html":
            self.send_response(200)
            self.send_header("Content-Type", "text/html")
            self.end_headers()
            self.wfile.write(b"<!DOCTYPE html><html><body>OpenAutomate Ingress</body></html>")

        elif self.path.startswith("/api/v1/targets"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({
                "status": "success",
                "data": {"activeTargets": [
                    {"scrapePool": "openautomate-control-plane", "health": "up"},
                    {"scrapePool": "openautomate-rabbitmq", "health": "up"},
                    {"scrapePool": "openautomate-postgres-exporter", "health": "up"},
                    {"scrapePool": "openautomate-alloy", "health": "up"},
                    {"scrapePool": "openautomate-node-exporter", "health": "up"},
                ]}
            }).encode("utf-8"))

        elif self.path.startswith("/api/v1/admin/workers_missing"):
            self._send_workers([
                {"workerId": "worker-node-01", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-02", "workerIncarnationId": "22222222-2222-2222-2222-222222222222", "status": "ONLINE", "lastHeartbeatAt": now_iso},
            ])
        elif self.path.startswith("/api/v1/admin/workers_duplicate"):
            self._send_workers([
                {"workerId": "worker-node-01", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-02", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-03", "workerIncarnationId": "33333333-3333-3333-3333-333333333333", "status": "ONLINE", "lastHeartbeatAt": now_iso},
            ])
        elif self.path.startswith("/api/v1/admin/workers_stale"):
            stale = (datetime.datetime.now(datetime.timezone.utc) - datetime.timedelta(seconds=60)).isoformat()
            self._send_workers([
                {"workerId": "worker-node-01", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "ONLINE", "lastHeartbeatAt": stale},
                {"workerId": "worker-node-02", "workerIncarnationId": "22222222-2222-2222-2222-222222222222", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-03", "workerIncarnationId": "33333333-3333-3333-3333-333333333333", "status": "ONLINE", "lastHeartbeatAt": now_iso},
            ])
        elif self.path.startswith("/api/v1/admin/workers_draining"):
            self._send_workers([
                {"workerId": "worker-node-01", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "DRAINING", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-02", "workerIncarnationId": "22222222-2222-2222-2222-222222222222", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-03", "workerIncarnationId": "33333333-3333-3333-3333-333333333333", "status": "ONLINE", "lastHeartbeatAt": now_iso},
            ])
        elif self.path.startswith("/api/v1/admin/workers_non_canonical"):
            self._send_workers([
                {"workerId": "worker-node-01", "workerIncarnationId": "aabbccdd-1111-2222-3333-444455556666".upper(), "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-02", "workerIncarnationId": "22222222-2222-2222-2222-222222222222", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-03", "workerIncarnationId": "33333333-3333-3333-3333-333333333333", "status": "ONLINE", "lastHeartbeatAt": now_iso},
            ])
        elif self.path.startswith("/api/v1/admin/workers"):
            auth = self.headers.get("Authorization", "")
            if auth != "Bearer valid-deployer-pat-token":
                self.send_response(401)
                self.end_headers()
                return
            self._send_workers([
                {"workerId": "worker-node-01", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-02", "workerIncarnationId": "22222222-2222-2222-2222-222222222222", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-03", "workerIncarnationId": "33333333-3333-3333-3333-333333333333", "status": "ONLINE", "lastHeartbeatAt": now_iso},
            ])

        elif self.path.startswith("/loki/api/v1/query_range"):
            # Echo matching release ID from query param for realistic gate pass on any release
            m = re.search(r"(release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+)", self.path)
            rid = m.group(1) if m else REL_A
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"data": {"result": [{"values": [[str(now_ns), f"Started {rid}"]]}]}}).encode("utf-8"))

        elif self.path.startswith("/api/traces"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"traces": [{"traceID": "4bf92f3577b34da6a3ce929d0e0e4736", "rootServiceName": "openautomate-control-plane", "startTimeUnixNano": str(now_ns)}]}).encode("utf-8"))

        else:
            self.send_response(404)
            self.end_headers()

    def _send_workers(self, workers):
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        self.wfile.write(json.dumps(workers).encode("utf-8"))


class TestOrchestratorAndRecovery(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        cls.cls_dir = tempfile.mkdtemp(prefix="oa_orch_cls_")
        cls.certs = generate_tls_fixtures(cls.cls_dir)

        cls.http_server = HTTPServer(("127.0.0.1", 0), MockEndpointHandler)
        cls.http_port = cls.http_server.server_port
        threading.Thread(target=cls.http_server.serve_forever, daemon=True).start()

        cls.https_servers = {}
        for mode in ("valid", "untrusted", "expired", "mismatch"):
            srv = HTTPServer(("127.0.0.1", 0), MockEndpointHandler)
            ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            k, c = cls.certs[mode]
            ctx.load_cert_chain(certfile=c, keyfile=k)
            srv.socket = ctx.wrap_socket(srv.socket, server_side=True)
            threading.Thread(target=srv.serve_forever, daemon=True).start()
            cls.https_servers[mode] = (srv, srv.server_port)

        # Create sitecustomize instrumentation package for syscall tracking & fault injection
        cls.instr_dir = os.path.join(cls.cls_dir, "instr")
        os.makedirs(cls.instr_dir, exist_ok=True)
        with open(os.path.join(cls.instr_dir, "sitecustomize.py"), "w") as f:
            f.write("""import os, glob, stat

_log = os.environ.get("INSTR_LOG")
_fail_op = os.environ.get("INSTR_FAIL_OP", "")
_fail_path = os.environ.get("INSTR_FAIL_PATH_SUBSTR", "")
_fail_state_spec = os.environ.get("INSTR_FAIL_WHEN_STATE", "")
_fail_content_sub = os.environ.get("INSTR_FAIL_WHEN_CONTENT_CONTAINS", "")
_fail_rules_raw = os.environ.get("INSTR_FAIL_RULES", "")
_hit_file = os.environ.get("INSTR_HIT_FILE", "")

_orig_fsync = os.fsync
_orig_replace = os.replace
_orig_open = open
_orig_os_open = os.open
_orig_os_close = os.close
_orig_unlink = os.unlink
_orig_remove = os.remove
_fd_paths = {}
_rule_hits = {}

def _next_hit(key):
    if _hit_file:
        import json, fcntl
        lock_p = _hit_file + ".lock"
        lfd = _orig_os_open(lock_p, os.O_CREAT | os.O_RDWR, 0o600)
        try:
            fcntl.flock(lfd, fcntl.LOCK_EX)
            try:
                with _orig_open(_hit_file, "r", encoding="utf-8") as hf:
                    data = json.load(hf)
            except Exception:
                data = {}
            val = data.get(key, 0) + 1
            data[key] = val
            with _orig_open(_hit_file, "w", encoding="utf-8") as hf:
                json.dump(data, hf)
            return val
        finally:
            fcntl.flock(lfd, fcntl.LOCK_UN)
            _orig_os_close(lfd)
    val = _rule_hits.get(key, 0) + 1
    _rule_hits[key] = val
    return val

def _parse_rules():
    rules = []
    if _fail_rules_raw:
        for item in _fail_rules_raw.split(";"):
            item = item.strip()
            if not item:
                continue
            parts = item.split(":")
            op = parts[0]
            sub = parts[1] if len(parts) > 1 else ""
            mode = parts[2] if len(parts) > 2 else ""
            if mode == "once":
                target_hit = 1
            elif mode.isdigit():
                target_hit = int(mode)
            else:
                target_hit = 0
            rules.append((item, op, sub, target_hit))
    return rules

_rules = _parse_rules()

def _rule_matches(op, pstr):
    norm_base = os.path.basename(os.path.normpath(pstr)) if pstr else ""
    for key, rop, rsub, target_hit in _rules:
        if rop != op:
            continue
        if rsub:
            if rsub.startswith("="):
                if norm_base != rsub[1:]:
                    continue
            elif rsub not in pstr:
                continue
        hit = _next_hit(key)
        if target_hit == 0 or hit == target_hit:
            return True
    return False

def _state_matches():
    if not _fail_state_spec:
        return True
    tx_dir, want = _fail_state_spec.split(":", 1)
    for p in glob.glob(os.path.join(tx_dir, "*.json")):
        try:
            with _orig_open(p, "r", encoding="utf-8") as fp:
                if want in fp.read():
                    return True
        except Exception:
            pass
    return False

def _record(msg):
    if _log:
        with _orig_open(_log, "a", encoding="utf-8") as lf:
            lf.write(msg + "\\n")

if _log or _fail_op or _rules:
    import builtins
    _fd_contents = {}

    def wrapped_open(file, mode="r", *args, **kwargs):
        fp = _orig_open(file, mode, *args, **kwargs)
        pstr = str(file)
        if any(m in mode for m in ("w", "a", "x", "+")):
            try:
                _fd_paths[fp.fileno()] = pstr
            except Exception:
                pass
            if ((_fail_op == "write" and _fail_path in pstr and _state_matches()) or _rule_matches("write", pstr)):
                fp.close()
                raise OSError(5, "Injected write failure")
            if _fail_content_sub:
                orig_write = fp.write
                def tracked_write(data):
                    _fd_contents[fp.fileno()] = _fd_contents.get(fp.fileno(), "") + str(data)
                    return orig_write(data)
                fp.write = tracked_write
        return fp

    def wrapped_os_open(path, flags, *args, **kwargs):
        pstr = str(path)
        if os.path.isdir(pstr) and ((flags & 3) == os.O_RDONLY):
            _record(f"dir_open:{pstr}")
            if (_fail_op == "dir_open" and _fail_path in pstr and _state_matches()) or _rule_matches("dir_open", pstr):
                raise OSError(13, f"Injected dir_open failure on {pstr}")
        fd = _orig_os_open(path, flags, *args, **kwargs)
        _fd_paths[fd] = pstr
        return fd

    def wrapped_os_close(fd):
        _fd_paths.pop(fd, None)
        _fd_contents.pop(fd, None)
        return _orig_os_close(fd)

    def wrapped_unlink(path, *args, **kwargs):
        pstr = str(path)
        _record(f"unlink:{pstr}")
        if (_fail_op == "unlink" and _fail_path in pstr and _state_matches()) or _rule_matches("unlink", pstr):
            raise OSError(1, f"Injected unlink failure on {pstr}")
        return _orig_unlink(path, *args, **kwargs)

    def wrapped_fsync(fd):
        pstr = _fd_paths.get(fd, f"fd:{fd}")
        try:
            is_dir = stat.S_ISDIR(os.fstat(fd).st_mode)
        except Exception:
            is_dir = fd not in _fd_paths
        kind = "dir_fsync" if is_dir else "file_fsync"
        _record(f"{kind}:{pstr}")
        if (_fail_op == kind and (_fail_path in pstr or kind == "dir_fsync") and _state_matches()) or _rule_matches(kind, pstr):
            if not _fail_content_sub or _fail_content_sub in _fd_contents.get(fd, ""):
                raise OSError(5, f"Injected {kind} I/O error")
        return _orig_fsync(fd)

    def wrapped_replace(src, dst):
        sstr, dstr = str(src), str(dst)
        _record(f"replace:{sstr}->{dstr}")
        content_ok = True
        if _fail_content_sub:
            try:
                with _orig_open(sstr, "r", encoding="utf-8") as sf:
                    content_ok = _fail_content_sub in sf.read()
            except Exception:
                content_ok = False
        if ((_fail_op == "replace" and _fail_path in dstr and _state_matches() and content_ok) or _rule_matches("replace", dstr)):
            raise OSError(5, f"Injected replace failure on {dstr}")
        return _orig_replace(src, dst)

    builtins.open = wrapped_open
    os.open = wrapped_os_open
    os.close = wrapped_os_close
    os.unlink = wrapped_unlink
    os.remove = wrapped_unlink
    os.fsync = wrapped_fsync
    os.replace = wrapped_replace
""")

    @classmethod
    def tearDownClass(cls):
        cls.http_server.shutdown()
        cls.http_server.server_close()
        for srv, _ in cls.https_servers.values():
            srv.shutdown()
            srv.server_close()
        shutil.rmtree(cls.cls_dir, ignore_errors=True)

    def setUp(self):
        self.test_dir = tempfile.mkdtemp(prefix="oa_test_")
        self.deploy_base = os.path.join(self.test_dir, "data")
        os.makedirs(self.deploy_base, exist_ok=True)
        self.repo_dir = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
        self.orchestrate_sh = os.path.join(self.repo_dir, "scripts", "deployment", "orchestrate_deploy.sh")
        self.reconcile_sh = os.path.join(self.repo_dir, "scripts", "deployment", "crash_reconcile.sh")
        self.assemble_sh = os.path.join(self.repo_dir, "scripts", "deployment", "assemble_release_bundle.sh")
        self.verify_py = os.path.join(self.repo_dir, "scripts", "deployment", "verify_gates.py")

        self.bin_dir = os.path.join(self.test_dir, "bin")
        os.makedirs(self.bin_dir, exist_ok=True)

        # flock CLI shim wrapping real OS fcntl.flock for macOS
        flock_shim = os.path.join(self.bin_dir, "flock")
        with open(flock_shim, "w") as f:
            f.write("""#!/usr/bin/env python3
import sys, os, fcntl
args = sys.argv[1:]
non_blocking, exclusive, unlock, i = False, True, False, 0
while i < len(args) and args[i].startswith("-"):
    opt = args[i]
    if "n" in opt: non_blocking = True
    if "u" in opt: unlock = True
    if "s" in opt: exclusive = False
    if "x" in opt: exclusive = True
    if "w" in opt: i += 1
    i += 1
target = args[i]
try:
    fd = int(target)
except ValueError:
    fd = os.open(target, os.O_CREAT | os.O_RDWR)
op = fcntl.LOCK_UN if unlock else (fcntl.LOCK_EX if exclusive else fcntl.LOCK_SH)
if non_blocking: op |= fcntl.LOCK_NB
try:
    fcntl.flock(fd, op)
except Exception:
    sys.exit(1)
""")
        os.chmod(flock_shim, 0o755)

        # fast sleep shim
        sleep_shim = os.path.join(self.bin_dir, "sleep")
        with open(sleep_shim, "w") as f:
            f.write("#!/usr/bin/env python3\nimport sys\nsys.exit(0)\n")
        os.chmod(sleep_shim, 0o755)

        # Controllable Docker CLI double (supports stateful compose up image tracking)
        docker_shim = os.path.join(self.bin_dir, "docker")
        with open(docker_shim, "w") as f:
            f.write("""#!/usr/bin/env python3
import sys, os, glob, json, re

args = sys.argv[1:]
deploy_base = os.environ.get("DEPLOY_BASE_PATH", "/tmp")
tx_dir = os.path.join(deploy_base, "transactions")
state_file = os.path.join(deploy_base, ".mock_running_images.json")

def current_tx_has(state):
    for p in glob.glob(os.path.join(tx_dir, "*.json")):
        try:
            if f'"{state}"' in open(p).read():
                return True
        except Exception:
            pass
    return False

fail_spec = os.environ.get("MOCK_DOCKER_FAIL_ON", "")
# Supports both direct 'up' and state-conditioned 'ROLLING_BACK:up'
def should_fail(action):
    if not fail_spec:
        return False
    if ":" in fail_spec:
        st, act = fail_spec.split(":", 1)
        return act == action and current_tx_has(st)
    return fail_spec == action

if "inspect" in args:
    target = args[-1]
    cp_img = os.environ.get("MOCK_DOCKER_CP_IMAGE", "")
    w_img = os.environ.get("MOCK_DOCKER_WORKER_IMAGE", "")
    if os.environ.get("MOCK_DOCKER_USE_STATE") == "1" and os.path.isfile(state_file):
        try:
            st = json.load(open(state_file))
            cp_img = st.get("controlPlane", cp_img)
            w_img = st.get("worker", w_img)
        except Exception:
            pass
    if "openautomate-control-plane" in target:
        if should_fail("inspect_cp"):
            sys.exit(1)
        print(cp_img)
    else:
        if should_fail("inspect_worker"):
            sys.exit(1)
        print(w_img)
    sys.exit(0)

if "pull" in args:
    sys.exit(1 if should_fail("pull") else 0)

if "compose" in args:
    if "config" in args:
        sys.exit(1 if should_fail("config") else 0)
    if "ps" in args:
        if os.environ.get("MOCK_DOCKER_PS_NGINX") == "1":
            print("mock-openautomate-nginx-cid")
        sys.exit(0)
    if "stop" in args:
        sys.exit(1 if should_fail("bootstrap_stop") else 0)
    if "rm" in args:
        sys.exit(1 if should_fail("bootstrap_rm") else 0)
    if "up" in args:
        if should_fail("up"):
            sys.exit(1)
        if os.environ.get("MOCK_DOCKER_USE_STATE") == "1" and "-f" in args:
            f_idx = args.index("-f") + 1
            if f_idx < len(args) and os.path.isfile(args[f_idx]):
                txt = open(args[f_idx], "r", encoding="utf-8").read()
                m_cp = re.search(r"openautomate-control-plane:[\\s\\S]*?image:\\s*(\\S+)", txt)
                m_wk = re.search(r"openautomate-worker-1:[\\s\\S]*?image:\\s*(\\S+)", txt)
                with open(state_file, "w", encoding="utf-8") as sf:
                    json.dump({
                        "controlPlane": m_cp.group(1) if m_cp else "",
                        "worker": m_wk.group(1) if m_wk else "",
                    }, sf)
        sys.exit(0)
    if "exec" in args:
        cmd_str = " ".join(args)
        if "preact-" in cmd_str:
            sys.exit(1 if should_fail("nginx_preact") else 0)
        if "nginx -t" in cmd_str:
            sys.exit(1 if should_fail("nginx_t") else 0)
        if "nginx -s reload" in cmd_str:
            sys.exit(1 if should_fail("nginx_reload") else 0)

sys.exit(0)
""")
        os.chmod(docker_shim, 0o755)

        self.token_file = os.path.join(self.test_dir, "deployer.token")
        with open(self.token_file, "w") as f:
            f.write("valid-deployer-pat-token\n")
        os.chmod(self.token_file, 0o600)

        _, tls_port = self.https_servers["valid"]
        self.valid_tls_port = tls_port

        self.env = os.environ.copy()
        self.env["PATH"] = f"{self.bin_dir}:{self.env.get('PATH', '')}"
        self.env["DEPLOY_BASE_PATH"] = self.deploy_base
        self.env["CA_CERT"] = self.certs["ca_crt"]
        self.env["TARGET_HOST"] = f"localhost:{tls_port}"
        self.env["DEVADMIN_TOKEN_FILE"] = self.token_file
        self.env["PROM_URL"] = f"http://127.0.0.1:{self.http_port}"
        self.env["LOKI_URL"] = f"http://127.0.0.1:{self.http_port}"
        self.env["TEMPO_URL"] = f"http://127.0.0.1:{self.http_port}"
        self.env["CONTROL_PLANE_OVERRIDE_URL"] = f"https://localhost:{tls_port}/actuator/health/readiness"
        self.env["WORKERS_OVERRIDE_URL"] = f"https://localhost:{tls_port}/api/v1/admin/workers"
        self.env["READINESS_OVERRIDE_URL"] = f"https://localhost:{tls_port}/actuator/health/readiness"
        self.env["FRONTEND_OVERRIDE_URL"] = f"https://localhost:{tls_port}/"
        self.env["MOCK_DOCKER_CP_IMAGE"] = CP_DIGEST_A
        self.env["MOCK_DOCKER_WORKER_IMAGE"] = WK_DIGEST_A

    def tearDown(self):
        self.https_servers["valid"][0].readiness_fail = False
        shutil.rmtree(self.test_dir, ignore_errors=True)

    # -------------------------------------------------------------------------
    # Workspace & Bundle Construction Helpers (Uses actual production repo code!)
    # -------------------------------------------------------------------------
    def _prepare_build_workspace(self, name, release_id, cp_digest, wk_digest, compose_yaml=CANONICAL_COMPOSE_YAML):
        work_dir = os.path.join(self.test_dir, f"ws_{name}")
        os.makedirs(os.path.join(work_dir, "frontend", "dist", "assets"), exist_ok=True)
        with open(os.path.join(work_dir, "frontend", "dist", "index.html"), "w") as f:
            f.write(f"<!DOCTYPE html><html><body>{release_id}</body></html>")
        with open(os.path.join(work_dir, "frontend", "dist", "assets", "app.js"), "w") as f:
            f.write(f"console.log('{release_id}');")
        with open(os.path.join(work_dir, "frontend", "dist", ".hidden_meta"), "w") as f:
            f.write("dotfile-present\n")

        os.makedirs(os.path.join(work_dir, "docker", "nginx", "conf.d"), exist_ok=True)
        shutil.copy(
            os.path.join(self.repo_dir, "docker", "nginx", "conf.d", "default.conf"),
            os.path.join(work_dir, "docker", "nginx", "conf.d", "default.conf")
        )
        os.makedirs(os.path.join(work_dir, "scripts", "deployment"), exist_ok=True)
        for s in ("assemble_release_bundle.sh", "orchestrate_deploy.sh", "verify_gates.py", "crash_reconcile.sh"):
            shutil.copy(
                os.path.join(self.repo_dir, "scripts", "deployment", s),
                os.path.join(work_dir, "scripts", "deployment", s)
            )
            os.chmod(os.path.join(work_dir, "scripts", "deployment", s), 0o750)

        with open(os.path.join(work_dir, "docker-compose.release.yml"), "w") as f:
            f.write(compose_yaml)

        with open(os.path.join(work_dir, "build.digests"), "w") as f:
            f.write(f"CP_DIGEST={cp_digest}\nWORKER_DIGEST={wk_digest}\nRELEASE_ID={release_id}\n")

        return work_dir

    def _assemble_into_staging(self, name, release_id, cp_digest, wk_digest, env=None):
        tag = release_id.split("-", 2)[2]
        ws = self._prepare_build_workspace(name, release_id, cp_digest, wk_digest)
        res = subprocess.run(
            ["bash", os.path.join(ws, "scripts", "deployment", "assemble_release_bundle.sh"), release_id, tag],
            cwd=ws, capture_output=True, text=True, env=env or self.env
        )
        self.assertEqual(res.returncode, 0, f"Assembly failed:\nSTDOUT:{res.stdout}\nSTDERR:{res.stderr}")
        staging_dst = os.path.join(self.deploy_base, "staging", release_id)
        if os.path.exists(staging_dst):
            shutil.rmtree(staging_dst)
        os.makedirs(os.path.dirname(staging_dst), exist_ok=True)
        shutil.copytree(os.path.join(ws, "target", "staging_bundle"), staging_dst, symlinks=True)
        return staging_dst

    def _fresh_token(self, val="valid-deployer-pat-token\n"):
        p = os.path.join(self.test_dir, f"tok_{time.time_ns()}.token")
        with open(p, "w") as f:
            f.write(val)
        os.chmod(p, 0o600)
        return p

    def _deploy_release_e2e(self, release_id, cp_digest, wk_digest, extra_env=None):
        self._assemble_into_staging(f"deploy_{release_id}", release_id, cp_digest, wk_digest)
        env = self.env.copy()
        env["DEVADMIN_TOKEN_FILE"] = self._fresh_token()
        env["MOCK_DOCKER_CP_IMAGE"] = cp_digest
        env["MOCK_DOCKER_WORKER_IMAGE"] = wk_digest
        if extra_env:
            env.update(extra_env)
        staged_orch = os.path.join(self.deploy_base, "staging", release_id, "orchestrate_deploy.sh")
        return subprocess.run(["bash", staged_orch, release_id], capture_output=True, text=True, env=env)

    # =========================================================================
    # 1. Strict Bundle Assembly, Symlink Containment & Digest/Compose Tests
    # =========================================================================
    def test_assemble_missing_frontend_dist_fails(self):
        work_dir = os.path.join(self.test_dir, "missing_fe")
        os.makedirs(work_dir, exist_ok=True)
        res = subprocess.run(["bash", self.assemble_sh, REL_A, "aaa1111-b1"], cwd=work_dir, capture_output=True, text=True, env=self.env)
        self.assertEqual(res.returncode, 1)
        self.assertIn("frontend/dist is missing", res.stderr)

    def test_assemble_missing_nginx_conf_fails(self):
        work_dir = os.path.join(self.test_dir, "missing_ngx")
        os.makedirs(os.path.join(work_dir, "frontend", "dist"), exist_ok=True)
        with open(os.path.join(work_dir, "frontend", "dist", "index.html"), "w") as f:
            f.write("<html></html>")
        res = subprocess.run(["bash", self.assemble_sh, REL_A, "aaa1111-b1"], cwd=work_dir, capture_output=True, text=True, env=self.env)
        self.assertEqual(res.returncode, 1)
        self.assertIn("Approved canonical Nginx configuration", res.stderr)

    def test_assemble_nginx_security_headers_and_braces_enforced(self):
        ws = self._prepare_build_workspace("ngx_bad_hdr", REL_A, CP_DIGEST_A, WK_DIGEST_A)
        conf = os.path.join(ws, "docker", "nginx", "conf.d", "default.conf")
        txt = open(conf).read()
        open(conf, "w").write(txt.replace("Strict-Transport-Security", "X-Removed-Header"))
        res = subprocess.run(["bash", os.path.join(ws, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws, capture_output=True, text=True, env=self.env)
        self.assertEqual(res.returncode, 1)
        self.assertIn("missing mandatory Phase 09 token/security header", res.stderr)

        # Unbalanced brace check
        open(conf, "w").write(txt + "\n}\n")
        res2 = subprocess.run(["bash", os.path.join(ws, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws, capture_output=True, text=True, env=self.env)
        self.assertEqual(res2.returncode, 1)
        self.assertIn("Unbalanced closing brace", res2.stderr)

    def test_assemble_symlink_containment_matrix(self):
        """Test all 9 symlink containment cases across Nginx & Frontend bundle trees (Defect 7)."""
        # 1. Valid internal Nginx & Frontend symlinks succeed
        ws_ok = self._prepare_build_workspace("sym_ok", REL_A, CP_DIGEST_A, WK_DIGEST_A)
        os.symlink("default.conf", os.path.join(ws_ok, "docker", "nginx", "conf.d", "site.conf"))
        os.symlink("index.html", os.path.join(ws_ok, "frontend", "dist", "home.html"))
        res_ok = subprocess.run(["bash", os.path.join(ws_ok, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws_ok, capture_output=True, text=True, env=self.env)
        self.assertEqual(res_ok.returncode, 0, res_ok.stderr)

        # Prepare sibling-prefix outside target/staging_bundle: target/staging_bundle_evil/
        ws_sib = self._prepare_build_workspace("sym_sib", REL_A, CP_DIGEST_A, WK_DIGEST_A)
        sib_dir = os.path.join(ws_sib, "target", "staging_bundle_evil")
        os.makedirs(sib_dir, exist_ok=True)
        with open(os.path.join(sib_dir, "evil.conf"), "w") as f:
            f.write("server {}")
        os.symlink("../../../staging_bundle_evil/evil.conf", os.path.join(ws_sib, "docker", "nginx", "conf.d", "evil.conf"))
        res_sib = subprocess.run(["bash", os.path.join(ws_sib, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws_sib, capture_output=True, text=True, env=self.env)
        self.assertNotEqual(res_sib.returncode, 0)
        self.assertIn("Escaping symlink detected", res_sib.stderr)

        # Bad symlink matrix
        bad_cases = [
            ("abs_ext", ("docker", "nginx", "conf.d", "bad.conf"), "/etc/passwd"),
            ("rel_trav", ("docker", "nginx", "conf.d", "bad.conf"), "../../../../etc/passwd"),
            ("nested_trav", ("docker", "nginx", "conf.d", "sub", "bad.conf"), "../../../../../etc/passwd"),
            ("broken_link", ("docker", "nginx", "conf.d", "broken.conf"), "nonexistent_target.conf"),
            ("fe_escape", ("frontend", "dist", "leak.html"), "/etc/passwd"),
        ]
        for label, rel_parts, target in bad_cases:
            ws = self._prepare_build_workspace(f"sym_{label}", REL_A, CP_DIGEST_A, WK_DIGEST_A)
            link_path = os.path.join(ws, *rel_parts)
            os.makedirs(os.path.dirname(link_path), exist_ok=True)
            os.symlink(target, link_path)
            res = subprocess.run(["bash", os.path.join(ws, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws, capture_output=True, text=True, env=self.env)
            self.assertNotEqual(res.returncode, 0, f"Case {label} unexpectedly passed!")

        # Symlink chain escaping bundle root: link1 -> link2 -> /etc/passwd
        ws_chain = self._prepare_build_workspace("sym_chain", REL_A, CP_DIGEST_A, WK_DIGEST_A)
        os.symlink("/etc/passwd", os.path.join(ws_chain, "docker", "nginx", "conf.d", "hop2.conf"))
        os.symlink("hop2.conf", os.path.join(ws_chain, "docker", "nginx", "conf.d", "hop1.conf"))
        res_chain = subprocess.run(["bash", os.path.join(ws_chain, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws_chain, capture_output=True, text=True, env=self.env)
        self.assertNotEqual(res_chain.returncode, 0)
        self.assertIn("Escaping symlink detected", res_chain.stderr)

    def test_assemble_strict_build_digests_validation(self):
        """build.digests rejects malformed, unknown, duplicate, mutable, mismatched, or missing digests (Defect 12)."""
        bad_digests = [
            ("malformed", "NO_EQUALS_LINE\n"),
            ("unknown_key", f"CP_DIGEST={CP_DIGEST_A}\nWORKER_DIGEST={WK_DIGEST_A}\nROGUE_KEY=1\n"),
            ("duplicate_key", f"CP_DIGEST={CP_DIGEST_A}\nCP_DIGEST={CP_DIGEST_B}\nWORKER_DIGEST={WK_DIGEST_A}\n"),
            ("missing_worker", f"CP_DIGEST={CP_DIGEST_A}\n"),
            ("mutable_tag", f"CP_DIGEST=registry.cdac.in/openautomate/control-plane:v1.0.0\nWORKER_DIGEST={WK_DIGEST_A}\n"),
            ("tag_plus_digest", f"CP_DIGEST=registry.cdac.in/openautomate/control-plane:latest@sha256:{CP_HASH_A}\nWORKER_DIGEST={WK_DIGEST_A}\n"),
            ("swapped_service", f"CP_DIGEST={WK_DIGEST_A}\nWORKER_DIGEST={CP_DIGEST_A}\n"),
            ("mismatched_rel", f"CP_DIGEST={CP_DIGEST_A}\nWORKER_DIGEST={WK_DIGEST_A}\nRELEASE_ID={REL_Z}\n"),
        ]
        for label, content in bad_digests:
            ws = self._prepare_build_workspace(f"bd_{label}", REL_A, CP_DIGEST_A, WK_DIGEST_A)
            open(os.path.join(ws, "build.digests"), "w").write(content)
            res = subprocess.run(["bash", os.path.join(ws, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws, capture_output=True, text=True, env=self.env)
            self.assertNotEqual(res.returncode, 0, f"build.digests case {label} should have failed!")

    def test_assemble_compose_mapping_and_hidden_files(self):
        """Enforces exact Phase 09 Compose mapping, rejects build:/mutable tags, preserves dotfiles & verifies checksums."""
        # Legacy compose missing Phase 09 services must fail
        legacy_compose = "services:\n  control-plane:\n    image: x/control-plane:0.1\n  worker-chromium:\n    image: x/worker:0.1\n"
        ws_leg = self._prepare_build_workspace("cmp_leg", REL_A, CP_DIGEST_A, WK_DIGEST_A, compose_yaml=legacy_compose)
        r_leg = subprocess.run(["bash", os.path.join(ws_leg, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws_leg, capture_output=True, text=True, env=self.env)
        self.assertNotEqual(r_leg.returncode, 0)

        # Compose with build: directive must fail
        build_compose = CANONICAL_COMPOSE_YAML.replace("container_name: openautomate-control-plane", "container_name: openautomate-control-plane\n    build: .")
        ws_bld = self._prepare_build_workspace("cmp_bld", REL_A, CP_DIGEST_A, WK_DIGEST_A, compose_yaml=build_compose)
        r_bld = subprocess.run(["bash", os.path.join(ws_bld, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws_bld, capture_output=True, text=True, env=self.env)
        self.assertNotEqual(r_bld.returncode, 0)
        self.assertIn("forbids runtime build:", r_bld.stderr)

        # Compose with worker-2 pointing to control-plane family must fail
        bad_w2 = CANONICAL_COMPOSE_YAML.replace("worker-2:\n    image: registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT", "worker-2:\n    image: registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT")
        ws_w2 = self._prepare_build_workspace("cmp_w2", REL_A, CP_DIGEST_A, WK_DIGEST_A, compose_yaml=bad_w2)
        r_w2 = subprocess.run(["bash", os.path.join(ws_w2, "scripts", "deployment", "assemble_release_bundle.sh"), REL_A, "aaa1111-b1"], cwd=ws_w2, capture_output=True, text=True, env=self.env)
        self.assertNotEqual(r_w2.returncode, 0)
        self.assertIn("openautomate-worker-2 base image mismatch", r_w2.stderr)

        # Hidden dotfile & full bundle verification on success
        staging_a = self._assemble_into_staging("cmp_ok", REL_A, CP_DIGEST_A, WK_DIGEST_A)
        self.assertTrue(os.path.isfile(os.path.join(staging_a, "frontend", ".hidden_meta")))
        csum_txt = open(os.path.join(staging_a, "checksums.sha256")).read()
        self.assertIn("./frontend/.hidden_meta", csum_txt)
        comp_txt = open(os.path.join(staging_a, "docker-compose.release.yml")).read()
        self.assertEqual(comp_txt.count(CP_DIGEST_A), 1)
        self.assertEqual(comp_txt.count(WK_DIGEST_A), 3)

    # =========================================================================
    # 2. Locking, Lockout Races & Lockout Clearance Tests (Defect 6)
    # =========================================================================
    def test_missing_flock_executable_fails_closed(self):
        clean_env = self.env.copy()
        clean_env["PATH"] = "/usr/bin:/bin"
        r1 = subprocess.run(["bash", self.orchestrate_sh, REL_A], capture_output=True, text=True, env=clean_env)
        self.assertEqual(r1.returncode, 1)
        self.assertIn("Required locking utility 'flock' is missing from PATH", r1.stderr)
        r2 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=clean_env)
        self.assertEqual(r2.returncode, 1)
        self.assertIn("Required locking utility 'flock' is missing from PATH", r2.stderr)

    def test_concurrent_deploy_and_reconcile_mutual_exclusion(self):
        """Real concurrent lock contention between deployment and reconciliation."""
        lock_file = os.path.join(self.deploy_base, ".deploy.lock")
        fd = open(lock_file, "w")
        fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        try:
            r1 = subprocess.run(["bash", self.orchestrate_sh, REL_A], capture_output=True, text=True, env=self.env)
            self.assertEqual(r1.returncode, 1)
            self.assertIn("Another deployment or reconciliation process is currently active", r1.stderr)
            r2 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=self.env)
            self.assertEqual(r2.returncode, 1)
            self.assertIn("Another deployment or reconciliation process is currently active", r2.stderr)
        finally:
            fcntl.flock(fd, fcntl.LOCK_UN)
            fd.close()

    def test_lockout_created_before_and_post_lock_race(self):
        """Detects lockout both before deploy and created in pre-lock race window."""
        lockout = os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")
        with open(lockout, "w") as f:
            f.write('{"reason":"PRE_EXISTING"}')
        r1 = subprocess.run(["bash", self.orchestrate_sh, REL_A], capture_output=True, text=True, env=self.env)
        self.assertEqual(r1.returncode, 2)
        os.remove(lockout)

        # Simulate lockout appearing AFTER initial check inside flock wait via racing flock binary
        race_bin = os.path.join(self.test_dir, "race_bin")
        shutil.copytree(self.bin_dir, race_bin)
        with open(os.path.join(race_bin, "flock"), "w") as f:
            f.write(f"""#!/usr/bin/env python3
import os, json
open("{lockout}", "w").write(json.dumps({{"reason":"RACE_CREATED_BEFORE_LOCK"}}))
""")
        os.chmod(os.path.join(race_bin, "flock"), 0o755)
        env = self.env.copy()
        env["PATH"] = f"{race_bin}:{os.environ.get('PATH', '')}"
        r2 = subprocess.run(["bash", self.orchestrate_sh, REL_A], capture_output=True, text=True, env=env)
        self.assertEqual(r2.returncode, 2)
        self.assertIn("engaged before lock acquisition", r2.stderr)
        self.assertFalse(os.path.exists(os.path.join(self.deploy_base, "transactions", f"tx-{REL_A}.json")))

    def test_clear_lockout_normal_and_emergency_override_contract(self):
        """Tests normal --clear-lockout, rejection of bare --force/automation/active/corrupt TX, and audited --emergency-override."""
        lockout = os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")
        tx_dir = os.path.join(self.deploy_base, "transactions")
        os.makedirs(tx_dir, exist_ok=True)
        with open(lockout, "w") as f:
            f.write('{"reason":"TEST_LOCKOUT","txId":"tx-release-20261111-bbb2222-b2"}')

        # 1. Undocumented bare --force MUST be rejected with exit 40!
        r_force = subprocess.run(["bash", self.reconcile_sh, "--clear-lockout", "--force"], capture_output=True, text=True, env=self.env)
        self.assertEqual(r_force.returncode, 40)
        self.assertIn("Bare --force lockout bypass is disabled", r_force.stderr)
        self.assertTrue(os.path.exists(lockout))

        # 2. --emergency-override requires valid --operator and >=10-char --reason, and blocks Jenkins/systemd automation!
        for bad_args, extra_env in (
            (["--clear-lockout", "--emergency-override"], {}),
            (["--clear-lockout", "--emergency-override", "--operator", "sre.oncall"], {}),
            (["--clear-lockout", "--emergency-override", "--operator", "jenkins", "--reason", "Manual check done cleanly"], {}),
            (["--clear-lockout", "--emergency-override", "--operator", "sre.oncall", "--reason", "short"], {}),
            (["--clear-lockout", "--emergency-override", "--operator", "sre.oncall", "--reason", "Automated attempt"], {"JENKINS_URL": "http://jenkins.local"}),
            (["--clear-lockout", "--emergency-override", "--operator", "sre.oncall", "--reason", "Systemd attempt"], {"INVOCATION_ID": "abc123"}),
            (["--reconcile", "--emergency-override", "--operator", "sre.oncall", "--reason", "Not valid on reconcile"], {}),
        ):
            e = self.env.copy()
            e.update(extra_env)
            r_bad = subprocess.run(["bash", self.reconcile_sh] + bad_args, capture_output=True, text=True, env=e)
            self.assertEqual(r_bad.returncode, 40, f"Expected exit 40 for {bad_args}, got {r_bad.returncode}: {r_bad.stderr}")
            self.assertTrue(os.path.exists(lockout))

        # 3. Active transaction AND corrupt transaction block BOTH normal AND valid --emergency-override!
        tx_path = os.path.join(tx_dir, f"tx-{REL_B}.json")
        with open(tx_path, "w") as f:
            json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "ACTIVATING"}, f)
        r_act = subprocess.run(
            ["bash", self.reconcile_sh, "--clear-lockout", "--emergency-override", "--operator", "sre.oncall", "--reason", "Attempt while transaction still activating"],
            capture_output=True, text=True, env=self.env,
        )
        self.assertNotEqual(r_act.returncode, 0)
        self.assertIn("Active/incomplete transaction", r_act.stderr)
        self.assertTrue(os.path.exists(lockout))

        with open(tx_path, "w") as f:
            f.write("{corrupt json")
        r_cor = subprocess.run(
            ["bash", self.reconcile_sh, "--clear-lockout", "--emergency-override", "--operator", "sre.oncall", "--reason", "Attempt while transaction record corrupt"],
            capture_output=True, text=True, env=self.env,
        )
        self.assertNotEqual(r_cor.returncode, 0)
        self.assertIn("Corrupt transaction record blocks lockout clearance", r_cor.stderr)
        self.assertTrue(os.path.exists(lockout))

        # 4. Normal --clear-lockout refuses unhealthy containers / HTTPS, and succeeds once verified
        with open(tx_path, "w") as f:
            json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "RECOVERY_REQUIRED"}, f)
        with open(os.path.join(self.deploy_base, "current_release.json"), "w") as f:
            json.dump({"releaseId": REL_A, "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)

        bad_env = self.env.copy()
        bad_env["MOCK_DOCKER_CP_IMAGE"] = CP_DIGEST_B
        r_unhealthy = subprocess.run(["bash", self.reconcile_sh, "--clear-lockout"], capture_output=True, text=True, env=bad_env)
        self.assertNotEqual(r_unhealthy.returncode, 0)
        self.assertTrue(os.path.exists(lockout))

        r_ok = subprocess.run(["bash", self.reconcile_sh, "--clear-lockout"], capture_output=True, text=True, env=self.env)
        self.assertEqual(r_ok.returncode, 0, r_ok.stderr)
        self.assertFalse(os.path.exists(lockout))
        with open(tx_path, "r") as f:
            tx_norm = json.load(f)
        self.assertEqual(tx_norm["state"], "ROLLED_BACK")
        self.assertEqual(tx_norm["reason"], "OPERATOR_VERIFIED_RECOVERY")

        # 5. Valid audited --emergency-override succeeds when CP/TLS down & records durable audit + unverified metadata
        with open(lockout, "w") as f:
            f.write('{"reason":"POST_CRASH_MAINTENANCE","txId":"tx-release-20261111-bbb2222-b2"}')
        with open(tx_path, "w") as f:
            json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "ROLLBACK_FAILED"}, f)
        bad_env["READINESS_OVERRIDE_URL"] = "https://localhost:59999/actuator/health/readiness"
        r_emg = subprocess.run(
            ["bash", self.reconcile_sh, "--clear-lockout", "--emergency-override", "--operator", "sre.oncall@cdac.in", "--reason", "Emergency manual host rebuild completed with CP intentionally stopped"],
            capture_output=True, text=True, env=bad_env,
        )
        self.assertEqual(r_emg.returncode, 0, r_emg.stderr)
        self.assertFalse(os.path.exists(lockout))
        self.assertIn("Bypassed checks:", r_emg.stderr)
        audit_dir = os.path.join(self.deploy_base, "audit")
        audit_files = sorted(f for f in os.listdir(audit_dir) if f.startswith("lockout-override-") and f.endswith(".json"))
        self.assertEqual(len(audit_files), 1)
        with open(os.path.join(audit_dir, audit_files[0]), "r") as af:
            audit_doc = json.load(af)
        self.assertEqual(audit_doc["mode"], "EMERGENCY_LOCKOUT_OVERRIDE")
        self.assertEqual(audit_doc["operator"], "sre.oncall@cdac.in")
        self.assertIn("Emergency manual host rebuild", audit_doc["reason"])
        self.assertEqual(audit_doc["verificationStatus"], "BYPASSED_BY_OPERATOR_EMERGENCY_OVERRIDE")
        self.assertIn("container_image_digest_verification", audit_doc["bypassedChecks"])
        self.assertIn("strict_tls_control_plane_readiness", audit_doc["bypassedChecks"])
        self.assertEqual(audit_doc["lockoutSnapshot"]["reason"], "POST_CRASH_MAINTENANCE")
        with open(tx_path, "r") as tf:
            tx_emg = json.load(tf)
        self.assertEqual(tx_emg["state"], "ROLLED_BACK")
        self.assertEqual(tx_emg["reason"], "EMERGENCY_LOCKOUT_OVERRIDE")
        self.assertTrue(tx_emg["emergencyOverride"]["verificationBypassed"])

    # =========================================================================
    # 3. Full End-to-End Lifecycle, Upgrade & Crash Reconciler Installation
    # =========================================================================
    def test_real_e2e_bootstrap_and_upgrade_commit_with_reconciler_install(self):
        """Real Stage 1->7 bootstrap (REL_A) then upgrade (REL_B), verifying reconciler install & Stage 7 metadata."""
        res_a = self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A)
        self.assertEqual(res_a.returncode, 0, f"Bootstrap A failed:\n{res_a.stdout}\n{res_a.stderr}")
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "transactions", f"tx-{REL_A}.json")))["state"], "COMMITTED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "bin", "crash_reconcile.sh")))
        self.assertTrue(os.access(os.path.join(self.deploy_base, "bin", "crash_reconcile.sh"), os.X_OK))
        self.assertFalse(os.path.exists(os.path.join(self.deploy_base, "staging", REL_A)))

        res_b = self._deploy_release_e2e(REL_B, CP_DIGEST_B, WK_DIGEST_B)
        self.assertEqual(res_b.returncode, 0, f"Upgrade B failed:\n{res_b.stdout}\n{res_b.stderr}")

        cur = json.load(open(os.path.join(self.deploy_base, "current_release.json")))
        self.assertEqual(cur["releaseId"], REL_B)
        self.assertEqual(cur["previousReleaseId"], REL_A)
        self.assertEqual(cur["commitBoundary"]["stage"], "STAGE_7_COMMIT")
        self.assertEqual(cur["commitBoundary"]["txId"], f"tx-{REL_B}")
        prev_bytes = open(os.path.join(self.deploy_base, "current_release.json.prev"), "rb").read()
        self.assertEqual(cur["previousManifestSha256"], hashlib.sha256(prev_bytes).hexdigest())
        self.assertFalse(os.path.exists(os.path.join(self.deploy_base, ".committed_release.snapshot")))

    def test_reconciler_version_consistency_and_install_failure(self):
        """Detects contract version drift & prevents partial reconciler update on install failure (Defect 8)."""
        res_a = self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A)
        self.assertEqual(res_a.returncode, 0)
        bin_reconciler = os.path.join(self.deploy_base, "bin", "crash_reconcile.sh")
        orig_hash = hashlib.sha256(open(bin_reconciler, "rb").read()).hexdigest()

        # Prepare staging for REL_B and break reconciler version in staging + re-checksum
        staging_b = self._assemble_into_staging("ver_bad", REL_B, CP_DIGEST_B, WK_DIGEST_B)
        rec_b = os.path.join(staging_b, "crash_reconcile.sh")
        open(rec_b, "w").write(open(rec_b).read().replace('PHASE10_CONTRACT_VERSION="10F.2"', 'PHASE10_CONTRACT_VERSION="99Z.0"'))
        subprocess.run(
            f'cd "{staging_b}" && find . -type f ! -name checksums.sha256 -exec sha256sum {{}} + | sort -k 2 > checksums.sha256',
            shell=True, check=True
        )
        env = self.env.copy()
        env["DEVADMIN_TOKEN_FILE"] = self._fresh_token()
        r_ver = subprocess.run(["bash", os.path.join(staging_b, "orchestrate_deploy.sh"), REL_B], capture_output=True, text=True, env=env)
        self.assertEqual(r_ver.returncode, 1)
        self.assertIn("Version consistency check failed", r_ver.stderr)
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")))["state"], "ABORTED")
        self.assertEqual(hashlib.sha256(open(bin_reconciler, "rb").read()).hexdigest(), orig_hash)

        # Install write failure leaves zero partial files and preserves existing binary
        staging_b2 = self._assemble_into_staging("inst_fail", REL_B, CP_DIGEST_B, WK_DIGEST_B)
        os.chmod(os.path.join(self.deploy_base, "bin"), 0o555)
        env2 = self.env.copy()
        env2["DEVADMIN_TOKEN_FILE"] = self._fresh_token()
        r_inst = subprocess.run(["bash", os.path.join(staging_b2, "orchestrate_deploy.sh"), REL_B], capture_output=True, text=True, env=env2)
        os.chmod(os.path.join(self.deploy_base, "bin"), 0o755)
        self.assertEqual(r_inst.returncode, 1)
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")))["reason"], "RECONCILER_INSTALL_FAILED")
        self.assertEqual(hashlib.sha256(open(bin_reconciler, "rb").read()).hexdigest(), orig_hash)

    # =========================================================================
    # 4. Real E2E Window 1 Rollback & Pointer Semantics (Defect 1 & Defect 2 Cases 1-4)
    # =========================================================================
    def test_real_e2e_rollback_window1_preserves_pointer_and_ignores_stale_prev(self):
        """Real Stage 1->6->execute_rollback(): Stage 6 failure reverts B->A even with stale Z in .prev."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        # Put stale Release Z in .prev (Case 1)
        prev_file = os.path.join(self.deploy_base, "current_release.json.prev")
        with open(prev_file, "w") as f:
            json.dump({"releaseId": REL_Z, "status": "COMMITTED", "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)

        # Deploy REL_B configured so Stage 6 Gate 3 fails, and mock docker switches back to A once ROLLING_BACK
        self._assemble_into_staging("rb_w1", REL_B, CP_DIGEST_B, WK_DIGEST_B)
        # Custom docker shim that switches running inspect output to B on first up, then A once ROLLING_BACK
        dyn_bin = os.path.join(self.test_dir, "dyn_bin_w1")
        shutil.copytree(self.bin_dir, dyn_bin)
        marker = os.path.join(self.test_dir, "active_release_marker")
        open(marker, "w").write(REL_A)
        with open(os.path.join(dyn_bin, "docker"), "w") as df:
            df.write(f"""#!/usr/bin/env python3
import sys, os
args = sys.argv[1:]
mpath = {marker!r}
if "compose" in args and "up" in args:
    f_arg = next((args[i+1] for i,a in enumerate(args) if a=="-f"), "")
    open(mpath, "w").write({REL_B!r} if {REL_B!r} in f_arg else {REL_A!r})
    sys.exit(0)
if "inspect" in args:
    rel = open(mpath).read().strip()
    is_cp = "control-plane" in args[-1]
    if rel == {REL_B!r}:
        print({CP_DIGEST_B!r} if is_cp else {WK_DIGEST_B!r})
    else:
        print({CP_DIGEST_A!r} if is_cp else {WK_DIGEST_A!r})
    sys.exit(0)
sys.exit(0)
""")
        os.chmod(os.path.join(dyn_bin, "docker"), 0o755)

        env = self.env.copy()
        env["PATH"] = f"{dyn_bin}:{os.environ.get('PATH', '')}"
        env["DEVADMIN_TOKEN_FILE"] = self._fresh_token()
        # Gate 3 fails on REL_B using workers_missing, Wait: rollback Comp 2 needs workers! Use readiness or Gate 4 failing on Loki!
        # Let Gate 3 succeed for rollback, and fail Gate 4 cleanly by pointing LOKI_URL to failing path via non-matching port or bad response!
        env["LOKI_URL"] = f"http://127.0.0.1:{self.http_port}/nonexistent_loki"

        r_b = subprocess.run(
            ["bash", os.path.join(self.deploy_base, "staging", REL_B, "orchestrate_deploy.sh"), REL_B],
            capture_output=True, text=True, env=env
        )
        self.assertEqual(r_b.returncode, 1, f"Expected exit 1 ROLLED_BACK:\nSTDOUT:{r_b.stdout}\nSTDERR:{r_b.stderr}")
        tx = json.load(open(os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")))
        self.assertEqual(tx["state"], "ROLLED_BACK")
        self.assertIn("ACCEPTANCE_GATE_FAILED_EXIT_13", tx["reason"])
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "current_release.json")))["releaseId"], REL_A)
        self.assertEqual(json.load(open(prev_file))["releaseId"], REL_Z)
        self.assertEqual(os.readlink(os.path.join(self.deploy_base, "frontend", "current")), f"releases/{REL_A}")
        self.assertEqual(os.readlink(os.path.join(self.deploy_base, "nginx", "conf.d", "default.conf")), f"releases/{REL_A}/default.conf")
        self.assertFalse(os.path.exists(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

    def test_rollback_window1_pointer_edge_cases(self):
        """Window 1 Cases 2, 3, 4: missing current+snapshot passes; missing snapshot+stale .prev fails; mismatched current fails."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        cur_p = os.path.join(self.deploy_base, "current_release.json")
        snap_p = os.path.join(self.deploy_base, ".committed_release.snapshot")
        prev_p = os.path.join(self.deploy_base, "current_release.json.prev")
        shutil.copy(cur_p, snap_p)

        # Case 2: Missing current_release.json + valid snapshot -> restored from snapshot cleanly!
        os.remove(cur_p)
        def run_comp_case():
            tok = self._fresh_token()
            sc = f'''
source "{self.orchestrate_sh}"
export CA_CERT="{self.certs['ca_crt']}" TARGET_HOST="localhost:{self.valid_tls_port}"
export DEPLOY_BASE_PATH="{self.deploy_base}" DEVADMIN_TOKEN_FILE="{tok}"
export READINESS_OVERRIDE_URL="https://localhost:{self.valid_tls_port}/actuator/health/readiness"
export WORKERS_OVERRIDE_URL="https://localhost:{self.valid_tls_port}/api/v1/admin/workers"
export FRONTEND_OVERRIDE_URL="https://localhost:{self.valid_tls_port}/"
verify_rollback_five_components "{REL_A}" "{CP_DIGEST_A}" "{WK_DIGEST_A}"
'''
            return subprocess.run(["bash", "-c", sc], capture_output=True, text=True, env=self.env)

        r2 = run_comp_case()
        self.assertEqual(r2.returncode, 0, r2.stderr)
        self.assertEqual(json.load(open(cur_p))["releaseId"], REL_A)

        # Case 3: Missing snapshot + stale .prev (with current missing) -> MUST FAIL CLOSED, NEVER use stale .prev!
        os.remove(cur_p)
        os.remove(snap_p)
        with open(prev_p, "w") as f:
            json.dump({"releaseId": REL_Z, "status": "COMMITTED", "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)
        r3 = run_comp_case()
        self.assertNotEqual(r3.returncode, 0)
        self.assertIn("snapshot", r3.stderr.lower())
        self.assertFalse(os.path.exists(cur_p))

        # Case 4: Mismatched current pointer (points to REL_Z while PREV_RELEASE_ID is REL_A) + valid snapshot -> MUST FAIL CLOSED!
        with open(snap_p, "w") as f:
            json.dump({"releaseId": REL_A, "status": "COMMITTED", "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)
        with open(cur_p, "w") as f:
            json.dump({"releaseId": REL_Z, "status": "COMMITTED", "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)
        r4 = run_comp_case()
        self.assertNotEqual(r4.returncode, 0)
        self.assertIn("mismatched", r4.stderr.lower())

    # =========================================================================
    # 5. Defect 1 Explicit Failure Injection at Every Rollback Command Under set -e
    # =========================================================================
    def _run_e2e_failing_during_rollback(self, extra_env=None, chmod_target=None):
        """Bootstrap REL_A, then run REL_B failing Stage 6 Gate 4 so execute_rollback() runs with injected fault."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        self._assemble_into_staging(f"rb_fail_{time.time_ns()}", REL_B, CP_DIGEST_B, WK_DIGEST_B)
        env = self.env.copy()
        env["DEVADMIN_TOKEN_FILE"] = self._fresh_token()
        env["LOKI_URL"] = f"http://127.0.0.1:{self.http_port}/fail_loki"
        if extra_env:
            env.update(extra_env)
        return subprocess.run(
            ["bash", os.path.join(self.deploy_base, "staging", REL_B, "orchestrate_deploy.sh"), REL_B],
            capture_output=True, text=True, env=env
        )

    def test_rollback_failure_docker_up_nginx_test_reload_and_digest_under_set_e(self):
        """Inject failures at docker up, nginx -t, nginx -s reload, and inspect during actual ROLLING_BACK."""
        for fail_mode in ("ROLLING_BACK:up", "ROLLING_BACK:nginx_t", "ROLLING_BACK:nginx_reload", "ROLLING_BACK:inspect_cp"):
            # Re-clean deploy_base for isolated subtest
            shutil.rmtree(self.deploy_base)
            os.makedirs(self.deploy_base, exist_ok=True)
            res = self._run_e2e_failing_during_rollback({"MOCK_DOCKER_FAIL_ON": fail_mode})
            self.assertEqual(res.returncode, 2, f"Expected exit 2 for {fail_mode}\nSTDERR:{res.stderr}")
            tx = json.load(open(os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")))
            self.assertEqual(tx["state"], "ROLLBACK_FAILED", f"Mode {fail_mode} failed state check")
            self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")), f"Lockout missing for {fail_mode}")

    def test_rollback_failure_symlinks_tx_write_and_lockout_write_under_set_e(self):
        """Inject failures at Nginx symlink, Frontend symlink, tx ROLLED_BACK write, and MAINTENANCE_LOCKOUT write."""
        tx_dir = os.path.join(self.deploy_base, "transactions")

        # 1. Nginx symlink replace failure during ROLLING_BACK
        res_n = self._run_e2e_failing_during_rollback({
            "PYTHONPATH": self.instr_dir,
            "INSTR_FAIL_OP": "replace",
            "INSTR_FAIL_PATH_SUBSTR": "nginx/conf.d/default.conf",
            "INSTR_FAIL_WHEN_STATE": f"{tx_dir}:ROLLING_BACK",
        })
        self.assertEqual(res_n.returncode, 2, res_n.stderr)
        self.assertEqual(json.load(open(os.path.join(tx_dir, f"tx-{REL_B}.json")))["state"], "ROLLBACK_FAILED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 2. Frontend symlink replace failure during ROLLING_BACK
        shutil.rmtree(self.deploy_base); os.makedirs(self.deploy_base, exist_ok=True)
        res_f = self._run_e2e_failing_during_rollback({
            "PYTHONPATH": self.instr_dir,
            "INSTR_FAIL_OP": "replace",
            "INSTR_FAIL_PATH_SUBSTR": "frontend/current",
            "INSTR_FAIL_WHEN_STATE": f"{tx_dir}:ROLLING_BACK",
        })
        self.assertEqual(res_f.returncode, 2, res_f.stderr)
        self.assertEqual(json.load(open(os.path.join(tx_dir, f"tx-{REL_B}.json")))["state"], "ROLLBACK_FAILED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 3. Readiness failure during ROLLING_BACK
        shutil.rmtree(self.deploy_base); os.makedirs(self.deploy_base, exist_ok=True)
        res_r = self._run_e2e_failing_during_rollback({"READINESS_OVERRIDE_URL": "https://localhost:59999/actuator/health/readiness"})
        self.assertEqual(res_r.returncode, 2, res_r.stderr)
        self.assertEqual(json.load(open(os.path.join(tx_dir, f"tx-{REL_B}.json")))["state"], "ROLLBACK_FAILED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 4. TX ROLLED_BACK write failure -> MAINTENANCE_LOCKOUT must STILL engage & exit 2!
        shutil.rmtree(self.deploy_base); os.makedirs(self.deploy_base, exist_ok=True)
        res_tx = self._run_e2e_failing_during_rollback({
            "PYTHONPATH": self.instr_dir,
            "INSTR_FAIL_OP": "replace",
            "INSTR_FAIL_PATH_SUBSTR": f"tx-{REL_B}.json",
            "INSTR_FAIL_WHEN_STATE": f"{tx_dir}:ROLLING_BACK",
            "INSTR_FAIL_WHEN_CONTENT_CONTAINS": '"ROLLED_BACK"',
        })
        self.assertEqual(res_tx.returncode, 2, res_tx.stderr)
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 5. MAINTENANCE_LOCKOUT write failure -> still exits 2 with loud FATAL diagnostic!
        shutil.rmtree(self.deploy_base); os.makedirs(self.deploy_base, exist_ok=True)
        res_lk = self._run_e2e_failing_during_rollback({
            "MOCK_DOCKER_FAIL_ON": "ROLLING_BACK:up",
            "PYTHONPATH": self.instr_dir,
            "INSTR_FAIL_OP": "replace",
            "INSTR_FAIL_PATH_SUBSTR": "MAINTENANCE_LOCKOUT",
            "INSTR_FAIL_WHEN_STATE": f"{tx_dir}:",
        })
        self.assertEqual(res_lk.returncode, 2, res_lk.stderr)
        self.assertIn("FATAL", res_lk.stderr)

    def test_reconcile_window1_injected_docker_and_nginx_failures(self):
        """Window 1 crash_reconcile.sh must enter ROLLBACK_FAILED + MAINTENANCE_LOCKOUT if docker or nginx fails."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        tx_path = os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")
        with open(tx_path, "w") as f:
            json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "VERIFYING"}, f)

        for mode in ("up", "nginx_reload"):
            lockout = os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")
            if os.path.exists(lockout):
                os.remove(lockout)
            with open(tx_path, "w") as f:
                json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "VERIFYING"}, f)
            env = self.env.copy()
            env["MOCK_DOCKER_FAIL_ON"] = mode
            res = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
            self.assertEqual(res.returncode, 2)
            self.assertEqual(json.load(open(tx_path))["state"], "ROLLBACK_FAILED")
            self.assertTrue(os.path.isfile(lockout))

    # =========================================================================
    # 6. Defect 4, 5, 10: Real TLS Matrix, Mandatory Digests, Exact Symlinks & Workers
    # =========================================================================
    def test_rollback_tls_validation_matrix(self):
        """Verifies real TLS validation rejects untrusted, expired, hostname-mismatch, missing/corrupt CA."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        shutil.copy(os.path.join(self.deploy_base, "current_release.json"), os.path.join(self.deploy_base, ".committed_release.snapshot"))

        # Trusted passes
        def call_v5(ca, url):
            sc = f'''
source "{self.orchestrate_sh}"
export CA_CERT="{ca}" TARGET_HOST="localhost:{self.valid_tls_port}"
export DEPLOY_BASE_PATH="{self.deploy_base}" DEVADMIN_TOKEN_FILE="{self.token_file}"
export READINESS_OVERRIDE_URL="{url}/actuator/health/readiness"
export WORKERS_OVERRIDE_URL="{url}/api/v1/admin/workers"
export FRONTEND_OVERRIDE_URL="{url}/"
verify_rollback_five_components "{REL_A}" "{CP_DIGEST_A}" "{WK_DIGEST_A}"
'''
            return subprocess.run(["bash", "-c", sc], capture_output=True, text=True, env=self.env)

        self.assertEqual(call_v5(self.certs["ca_crt"], f"https://localhost:{self.valid_tls_port}").returncode, 0)
        for bad_mode in ("untrusted", "expired", "mismatch"):
            _, bp = self.https_servers[bad_mode]
            self.assertNotEqual(call_v5(self.certs["ca_crt"], f"https://localhost:{bp}").returncode, 0, f"{bad_mode} should fail TLS")
        self.assertNotEqual(call_v5("/nonexistent/ca.crt", f"https://localhost:{self.valid_tls_port}").returncode, 0)
        self.assertNotEqual(call_v5(self.certs["corrupt_ca"], f"https://localhost:{self.valid_tls_port}").returncode, 0)

    def test_rollback_mandatory_digests_and_checksum_matrix(self):
        """Verifies empty/missing/malformed/mismatched digests & previous manifest checksum mismatch fail closed (Defect 5)."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        shutil.copy(os.path.join(self.deploy_base, "current_release.json"), os.path.join(self.deploy_base, ".committed_release.snapshot"))

        for cp_d, w_d in (("", WK_DIGEST_A), (CP_DIGEST_A, ""), ("registry/control-plane:v1", WK_DIGEST_A), (CP_DIGEST_B, WK_DIGEST_A)):
            sc = f'''
source "{self.orchestrate_sh}"
export CA_CERT="{self.certs['ca_crt']}" TARGET_HOST="localhost:{self.valid_tls_port}"
export DEPLOY_BASE_PATH="{self.deploy_base}" DEVADMIN_TOKEN_FILE="{self.token_file}"
verify_rollback_five_components "{REL_A}" "{cp_d}" "{w_d}"
'''
            res = subprocess.run(["bash", "-c", sc], capture_output=True, text=True, env=self.env)
            self.assertNotEqual(res.returncode, 0)

        # Previous manifest checksum tampering must cause execute_rollback -> ROLLBACK_FAILED + lockout!
        mf = os.path.join(self.deploy_base, "releases", REL_A, "release-manifest.json")
        d = json.load(open(mf))
        d["gitCommit"] = "tampered-commit"
        json.dump(d, open(mf, "w"))
        res_tamp = self._run_e2e_failing_during_rollback_without_redeploy()
        self.assertEqual(res_tamp.returncode, 2)
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")))["reason"], "PREVIOUS_MANIFEST_CHECKSUM_MISMATCH")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

    def _run_e2e_failing_during_rollback_without_redeploy(self):
        self._assemble_into_staging("tamper_b", REL_B, CP_DIGEST_B, WK_DIGEST_B)
        env = self.env.copy()
        env["DEVADMIN_TOKEN_FILE"] = self._fresh_token()
        env["LOKI_URL"] = f"http://127.0.0.1:{self.http_port}/fail_loki"
        return subprocess.run(
            ["bash", os.path.join(self.deploy_base, "staging", REL_B, "orchestrate_deploy.sh"), REL_B],
            capture_output=True, text=True, env=env
        )

    def test_rollback_exact_frontend_and_nginx_symlinks(self):
        """Comp 3 & Comp 4 reject sibling-prefix, traversal, missing/regular .conf, and unexpected rogue.conf (Defect 10)."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        shutil.copy(os.path.join(self.deploy_base, "current_release.json"), os.path.join(self.deploy_base, ".committed_release.snapshot"))

        def run_comp():
            tok = self._fresh_token()
            sc = f'''
source "{self.orchestrate_sh}"
export CA_CERT="{self.certs['ca_crt']}" TARGET_HOST="localhost:{self.valid_tls_port}"
export DEPLOY_BASE_PATH="{self.deploy_base}" DEVADMIN_TOKEN_FILE="{tok}"
verify_rollback_five_components "{REL_A}" "{CP_DIGEST_A}" "{WK_DIGEST_A}"
'''
            return subprocess.run(["bash", "-c", sc], capture_output=True, text=True, env=self.env)

        # Sibling-prefix frontend symlink
        evil_fe = os.path.join(self.deploy_base, "frontend", "releases", f"{REL_A}_evil")
        os.makedirs(evil_fe, exist_ok=True)
        open(os.path.join(evil_fe, "index.html"), "w").write("<html>evil</html>")
        fe_cur = os.path.join(self.deploy_base, "frontend", "current")
        os.remove(fe_cur)
        os.symlink(f"releases/{REL_A}_evil", fe_cur)
        self.assertIn("Comp 3", run_comp().stderr)
        os.remove(fe_cur)
        os.symlink(f"releases/{REL_A}", fe_cur)

        # Unexpected rogue.conf in nginx/conf.d
        rogue = os.path.join(self.deploy_base, "nginx", "conf.d", "rogue.conf")
        open(rogue, "w").write("server {}")
        self.assertIn("inventory mismatch", run_comp().stderr)
        os.remove(rogue)

        # Non-symlink regular default.conf
        ngx_def = os.path.join(self.deploy_base, "nginx", "conf.d", "default.conf")
        os.remove(ngx_def)
        shutil.copy(os.path.join(self.deploy_base, "nginx", "conf.d", "releases", REL_A, "default.conf"), ngx_def)
        self.assertIn("not a symlink", run_comp().stderr)

    def test_worker_grid_rollback_validation_matrix(self):
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        for suffix, expect_err in (
            ("workers_missing", "Worker set mismatch"),
            ("workers_duplicate", "Duplicate incarnation UUID"),
            ("workers_stale", "heartbeat is stale"),
            ("workers_draining", "expected ONLINE"),
            ("workers_non_canonical", "is non-canonical"),
        ):
            tok = self._fresh_token()
            sc = f'''
source "{self.orchestrate_sh}"
export CA_CERT="{self.certs['ca_crt']}" TARGET_HOST="localhost:{self.valid_tls_port}"
export WORKERS_OVERRIDE_URL="https://localhost:{self.valid_tls_port}/api/v1/admin/{suffix}"
export DEPLOY_BASE_PATH="{self.deploy_base}" DEVADMIN_TOKEN_FILE="{tok}"
verify_rollback_five_components "{REL_A}" "{CP_DIGEST_A}" "{WK_DIGEST_A}"
'''
            res = subprocess.run(["bash", "-c", sc], capture_output=True, text=True, env=self.env)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(expect_err, res.stderr)

    # =========================================================================
    # 7. Crash Reconciler Terminal Verification & Window 2 (Defects 2, 3, 9)
    # =========================================================================
    def test_reconcile_terminal_state_verification_matrix(self):
        tx_dir = os.path.join(self.deploy_base, "transactions")
        os.makedirs(tx_dir, exist_ok=True)
        tx_path = os.path.join(tx_dir, f"tx-{REL_A}.json")
        cur_path = os.path.join(self.deploy_base, "current_release.json")

        with open(tx_path, "w") as f:
            json.dump({"txId": f"tx-{REL_A}", "releaseId": REL_A, "state": "COMMITTED"}, f)
        with open(cur_path, "w") as f:
            json.dump({"releaseId": REL_A, "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)

        self.assertEqual(subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=self.env).returncode, 0)

        # CP & Worker mismatch
        for k, v, reason in (
            ("MOCK_DOCKER_CP_IMAGE", CP_DIGEST_B, "CONTROL_PLANE_IMAGE_MISMATCH"),
            ("MOCK_DOCKER_WORKER_IMAGE", WK_DIGEST_B, "WORKER_IMAGE_MISMATCH"),
        ):
            lkt = os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")
            if os.path.exists(lkt): os.remove(lkt)
            with open(tx_path, "w") as f:
                json.dump({"txId": f"tx-{REL_A}", "releaseId": REL_A, "state": "COMMITTED"}, f)
            env = self.env.copy(); env[k] = v
            r = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
            self.assertEqual(r.returncode, 2)
            self.assertEqual(json.load(open(tx_path))["reason"], reason)
            self.assertTrue(os.path.isfile(lkt))

    def test_reconcile_window2_post_reboot_credentials_and_commit(self):
        """Window 2 resolves persistent post-reboot secret, passes --devadmin-token-file to verify_gates.py, and commits (Defect 3)."""
        self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
        self.assertEqual(self._deploy_release_e2e(REL_B, CP_DIGEST_B, WK_DIGEST_B).returncode, 0)

        # Simulate crash right after Stage 7b updated current_release.json, before tx updated to COMMITTED
        tx_path = os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")
        with open(tx_path, "w") as f:
            json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "previousReleaseId": REL_A, "state": "VERIFYING"}, f)

        # Provision post-reboot persistent secret (no volatile token, unset DEVADMIN_TOKEN_FILE)
        sec_dir = os.path.join(self.deploy_base, "secrets")
        os.makedirs(sec_dir, exist_ok=True)
        pers_tok = os.path.join(sec_dir, "reconcile-devadmin.token")
        open(pers_tok, "w").write("valid-deployer-pat-token\n")
        os.chmod(pers_tok, 0o600)

        env = self.env.copy()
        env.pop("DEVADMIN_TOKEN_FILE", None)
        env["MOCK_DOCKER_CP_IMAGE"] = CP_DIGEST_B
        env["MOCK_DOCKER_WORKER_IMAGE"] = WK_DIGEST_B

        r_ok = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r_ok.returncode, 0, f"Window 2 failed:\n{r_ok.stdout}\n{r_ok.stderr}")
        self.assertEqual(json.load(open(tx_path))["state"], "COMMITTED")
        self.assertNotIn("valid-deployer-pat-token", r_ok.stdout + r_ok.stderr)

        # Missing/permissive/wrong token must ALL fail closed with RECOVERY_REQUIRED + MAINTENANCE_LOCKOUT + exit 2
        for setup_fn in (
            lambda: os.remove(pers_tok),
            lambda: (open(pers_tok, "w").write("secret-should-not-leak\n"), os.chmod(pers_tok, 0o644)),
            lambda: (open(pers_tok, "w").write("invalid-token-should-401\n"), os.chmod(pers_tok, 0o600)),
        ):
            lkt = os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")
            if os.path.exists(lkt): os.remove(lkt)
            with open(tx_path, "w") as f:
                json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "previousReleaseId": REL_A, "state": "VERIFYING"}, f)
            setup_fn()
            r_bad = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
            self.assertEqual(r_bad.returncode, 2)
            self.assertEqual(json.load(open(tx_path))["state"], "RECOVERY_REQUIRED")
            self.assertTrue(os.path.isfile(lkt))
            self.assertNotIn("secret-should-not-leak", r_bad.stdout + r_bad.stderr)
            self.assertNotIn("invalid-token-should-401", r_bad.stdout + r_bad.stderr)

    def test_reconcile_window2_failed_gates_and_prev_pointer_matrix(self):
        """Window 2 Cases 5, 6, 7, 8 & Defect 9 Option B semantics."""
        def setup_win2():
            shutil.rmtree(self.deploy_base); os.makedirs(self.deploy_base, exist_ok=True)
            self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
            self.assertEqual(self._deploy_release_e2e(REL_B, CP_DIGEST_B, WK_DIGEST_B).returncode, 0)
            tx_path = os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")
            with open(tx_path, "w") as f:
                json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "previousReleaseId": REL_A, "state": "VERIFYING"}, f)
            env = self.env.copy()
            env["MOCK_DOCKER_CP_IMAGE"] = CP_DIGEST_B
            env["MOCK_DOCKER_WORKER_IMAGE"] = WK_DIGEST_B
            env["LOKI_URL"] = f"http://127.0.0.1:{self.http_port}/fail_loki"  # Force Gate 4 failure in Window 2
            return env, tx_path

        # Case 5 (Valid .prev): restores current_release.json to A, locks RECOVERY_REQUIRED + MAINTENANCE_LOCKOUT, no container rollback claimed
        env, tx_p = setup_win2()
        r5 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r5.returncode, 2)
        self.assertIn("Automated container rollback is NOT performed", r5.stderr)
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "current_release.json")))["releaseId"], REL_A)
        self.assertEqual(json.load(open(tx_p))["state"], "RECOVERY_REQUIRED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # Case 6 (Missing .prev): refuses overwrite of current_release.json, locks
        env, tx_p = setup_win2()
        os.remove(os.path.join(self.deploy_base, "current_release.json.prev"))
        r6 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r6.returncode, 2)
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "current_release.json")))["releaseId"], REL_B)
        self.assertEqual(json.load(open(tx_p))["reason"], "WINDOW2_MISSING_PREV_POINTER")

        # Case 7 (Corrupt .prev): refuses overwrite, locks
        env, tx_p = setup_win2()
        open(os.path.join(self.deploy_base, "current_release.json.prev"), "w").write("{corrupt json")
        r7 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r7.returncode, 2)
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "current_release.json")))["releaseId"], REL_B)
        self.assertEqual(json.load(open(tx_p))["reason"], "WINDOW2_INVALID_PREV_POINTER")

        # Case 8a (Checksum tampering on .prev): refuses overwrite, locks
        env, tx_p = setup_win2()
        prev_p = os.path.join(self.deploy_base, "current_release.json.prev")
        with open(prev_p, "r") as pf:
            bad_prev = json.load(pf)
        bad_prev["releaseId"] = REL_Z
        with open(prev_p, "w") as pf:
            json.dump(bad_prev, pf)
        r8a = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r8a.returncode, 2)
        self.assertEqual(json.load(open(os.path.join(self.deploy_base, "current_release.json")))["releaseId"], REL_B)
        self.assertEqual(json.load(open(tx_p))["reason"], "WINDOW2_INVALID_PREV_POINTER")

        # Case 8b (Matching previousManifestSha256 + mismatched releaseId in .prev): independently rejects identity mismatch
        env, tx_p = setup_win2()
        prev_p = os.path.join(self.deploy_base, "current_release.json.prev")
        cur_p = os.path.join(self.deploy_base, "current_release.json")
        with open(prev_p, "r") as pf:
            bad_prev = json.load(pf)
        bad_prev["releaseId"] = REL_Z
        with open(prev_p, "w") as pf:
            json.dump(bad_prev, pf)
        new_sha = hashlib.sha256(open(prev_p, "rb").read()).hexdigest()
        with open(cur_p, "r") as cf:
            cur_doc = json.load(cf)
        cur_doc["previousManifestSha256"] = new_sha
        with open(cur_p, "w") as cf:
            json.dump(cur_doc, cf)
        r8b = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r8b.returncode, 2)
        self.assertIn("!= Stage 7 previousReleaseId", r8b.stderr)
        self.assertEqual(json.load(open(cur_p))["releaseId"], REL_B)
        self.assertEqual(json.load(open(tx_p))["reason"], "WINDOW2_INVALID_PREV_POINTER")

    # =========================================================================
    # 8. Instrumented Power-Loss Durability Tests (Defect 11)
    # =========================================================================
    def test_durability_syscall_order_and_injected_failures(self):
        """Instruments actual atomic_durable_write verifying write->file_fsync->replace->dir_fsync and all 4 failures."""
        log_path = os.path.join(self.test_dir, "fs_calls.log")
        target_f = os.path.join(self.deploy_base, "durable_state.json")
        env = self.env.copy()
        env["PYTHONPATH"] = self.instr_dir
        env["INSTR_LOG"] = log_path

        sc = f'source "{self.orchestrate_sh}"\natomic_durable_write "{target_f}" "{{\\"ok\\":true}}"\n'
        r_ok = subprocess.run(["bash", "-c", sc], capture_output=True, text=True, env=env)
        self.assertEqual(r_ok.returncode, 0, r_ok.stderr)
        events = [l.strip() for l in open(log_path).readlines() if "durable_state.json" in l or l.startswith("dir_fsync:")]
        # Verify exact ordering: file_fsync -> replace -> dir_fsync
        idx_file = next(i for i, e in enumerate(events) if e.startswith("file_fsync:"))
        idx_rep = next(i for i, e in enumerate(events) if e.startswith("replace:"))
        idx_dir = next(i for i, e in enumerate(events) if e.startswith("dir_fsync:"))
        self.assertLess(idx_file, idx_rep)
        self.assertLess(idx_rep, idx_dir)

        for op in ("write", "file_fsync", "replace", "dir_fsync"):
            fail_env = self.env.copy()
            fail_env["PYTHONPATH"] = self.instr_dir
            fail_env["INSTR_FAIL_OP"] = op
            fail_env["INSTR_FAIL_PATH_SUBSTR"] = "fail_durable.json"
            target_bad = os.path.join(self.deploy_base, "fail_durable.json")
            r_fail = subprocess.run(
                ["bash", "-c", f'source "{self.orchestrate_sh}"\natomic_durable_write "{target_bad}" "payload"\n'],
                capture_output=True, text=True, env=fail_env
            )
            self.assertNotEqual(r_fail.returncode, 0, f"Op {op} failure was masked!")
            if op != "dir_fsync":
                self.assertFalse(os.path.exists(target_bad))

    # =========================================================================
    # 9. Genuine Jenkinsfile Structural Validation & Stage 10 Execution (Defect 11 & 14)
    # =========================================================================
    def test_jenkinsfile_actual_structure_stage10_execution_and_post_cleanup(self):
        """Parses actual repo Jenkinsfile and executes extracted Stage 10 + post bash blocks against mock ssh."""
        jf_text = open(os.path.join(self.repo_dir, "Jenkinsfile"), "r", encoding="utf-8").read()

        # Structural alignment assertions against Phase 10F & Defect 14
        self.assertIn("AlmaLinux 10 Hardened Host", jf_text)
        self.assertNotIn("AlmaLinux 9.4", jf_text)
        self.assertIn("catchError(buildResult: 'UNSTABLE', stageResult: 'FAILURE')", jf_text)
        self.assertIn("crash_reconcile.sh", jf_text)

        # Extract Stage 10 main sh ''' ... ''' block and post { always { sh ''' ... ''' } } block directly from Jenkinsfile
        st10_match = re.search(
            r"stage\('Transactional Deployment & Telemetry Gates'\).*?sh '''(.*?)'''\s*\}\s*\}\s*\}\s*post\s*\{\s*always\s*\{.*?sh '''(.*?)'''",
            jf_text, re.S
        )
        self.assertIsNotNone(st10_match, "Failed extracting Stage 10 shell blocks from Jenkinsfile")
        stage10_sh = st10_match.group(1)
        post_always_sh = st10_match.group(2)

        # Build mock ssh command logging every remote invocation cleanly
        ssh_bin = os.path.join(self.test_dir, "ssh_bin")
        os.makedirs(ssh_bin, exist_ok=True)
        shutil.copytree(self.bin_dir, ssh_bin, dirs_exist_ok=True)
        ssh_log = os.path.join(self.test_dir, "ssh_calls.log")
        remote_run_dir = os.path.join(self.test_dir, "remote_run")
        os.makedirs(remote_run_dir, exist_ok=True)

        with open(os.path.join(ssh_bin, "ssh"), "w") as sf:
            sf.write(f"""#!/usr/bin/env python3
import sys, os
log = {ssh_log!r}
args = sys.argv[1:]
cmd = args[-1]
stdin_data = ""
if "TOKEN_DIR=" in cmd:
    stdin_data = sys.stdin.read()
with open(log, "a") as lf:
    lf.write(cmd.replace("\\n", " ") + "\\n")

mode = os.environ.get("MOCK_SSH_MODE", "NEW_DEPLOY")
if mode == "INIT_SSH_FAIL" and "transactions/" in cmd:
    sys.exit(255)
if mode == "TX_COMMITTED" and "NOT_EXISTS" in cmd:
    print("COMMITTED"); sys.exit(0)
if mode == "TX_ROLLED_BACK" and "NOT_EXISTS" in cmd:
    print("ROLLED_BACK"); sys.exit(0)
if mode == "TX_RECOVERY_REQUIRED" and "NOT_EXISTS" in cmd:
    print("RECOVERY_REQUIRED"); sys.exit(0)
if mode == "ACTIVE_ATTACH":
    if "NOT_EXISTS" in cmd:
        print("VERIFYING"); sys.exit(0)
    if "cat " in cmd:
        print('{{"state":"COMMITTED"}}'); sys.exit(0)
if mode == "NEW_DEPLOY_POLL_RETRY":
    if "NOT_EXISTS" in cmd:
        print("NOT_EXISTS"); sys.exit(0)
    if "TOKEN_DIR=" in cmd:
        if "secret-token-xyz" not in stdin_data: sys.exit(9)
        open(os.path.join({remote_run_dir!r}, "token_written"), "w").write("1")
        sys.exit(0)
    if "systemd-run" in cmd:
        sys.exit(0)
    if "cat " in cmd:
        cnt_f = os.path.join({self.test_dir!r}, "poll_cnt")
        cnt = int(open(cnt_f).read()) + 1 if os.path.exists(cnt_f) else 1
        open(cnt_f, "w").write(str(cnt))
        if cnt <= 2: sys.exit(255)  # Transient SSH drops
        print('{{"state":"COMMITTED"}}'); sys.exit(0)
if mode == "SIX_SSH_DROPS":
    if "NOT_EXISTS" in cmd: print("NOT_EXISTS"); sys.exit(0)
    if "TOKEN_DIR=" in cmd or "systemd-run" in cmd: sys.exit(0)
    if "cat " in cmd: sys.exit(255)
if "rm -f" in cmd:
    if os.environ.get("MOCK_POST_UNREACHABLE") == "1": sys.exit(255)
    t = os.path.join({remote_run_dir!r}, "token_written")
    if os.path.exists(t): os.remove(t)
    sys.exit(0)
sys.exit(0)
""")
        os.chmod(os.path.join(ssh_bin, "ssh"), 0o755)

        base_jenv = os.environ.copy()
        base_jenv.update({
            "PATH": f"{ssh_bin}:/usr/bin:/bin",
            "SSH_KNOWN_HOSTS": "/dev/null",
            "DEPLOY_USER": "deployer",
            "TARGET_HOST": "egov-oam.pune.cdac.in",
            "DEPLOY_BASE_PATH": self.deploy_base,
            "RELEASE_ID": REL_A,
            "TX_ID": f"tx-{REL_A}",
            "DEVADMIN_TOKEN": "secret-token-xyz",
        })

        # 1. COMMITTED tx -> exit 0, ZERO token transfer & ZERO systemd-run!
        open(ssh_log, "w").close()
        e_com = base_jenv.copy(); e_com["MOCK_SSH_MODE"] = "TX_COMMITTED"
        r_com = subprocess.run(["bash", "-e", "-c", stage10_sh], capture_output=True, text=True, env=e_com)
        self.assertEqual(r_com.returncode, 0, r_com.stderr)
        logged = open(ssh_log).read()
        self.assertNotIn("systemd-run", logged)
        self.assertNotIn("TOKEN_DIR=", logged)

        # 2. ROLLED_BACK -> exit 1 without systemd-run; RECOVERY_REQUIRED -> exit 2; INIT_SSH_FAIL -> exit 1
        for m, rc in (("TX_ROLLED_BACK", 1), ("TX_RECOVERY_REQUIRED", 2), ("INIT_SSH_FAIL", 1)):
            e = base_jenv.copy(); e["MOCK_SSH_MODE"] = m
            r = subprocess.run(["bash", "-e", "-c", stage10_sh], capture_output=True, text=True, env=e)
            self.assertEqual(r.returncode, rc, f"Mode {m}: {r.stdout}\n{r.stderr}")

        # 3. Active attach does not relaunch systemd-run, polls to COMMITTED
        open(ssh_log, "w").close()
        e_att = base_jenv.copy(); e_att["MOCK_SSH_MODE"] = "ACTIVE_ATTACH"
        r_att = subprocess.run(["bash", "-e", "-c", stage10_sh], capture_output=True, text=True, env=e_att)
        self.assertEqual(r_att.returncode, 0, r_att.stderr)
        self.assertNotIn("systemd-run", open(ssh_log).read())

        # 4. New deploy transfers token via stdin, calls systemd-run, survives 2 transient SSH errors -> COMMITTED!
        open(ssh_log, "w").close()
        e_new = base_jenv.copy(); e_new["MOCK_SSH_MODE"] = "NEW_DEPLOY_POLL_RETRY"
        r_new = subprocess.run(["bash", "-e", "-c", stage10_sh], capture_output=True, text=True, env=e_new)
        self.assertEqual(r_new.returncode, 0, f"{r_new.stdout}\n{r_new.stderr}")
        self.assertNotIn("secret-token-xyz", r_new.stdout + r_new.stderr + open(ssh_log).read())
        self.assertTrue(os.path.exists(os.path.join(remote_run_dir, "token_written")))

        # 5. 6 consecutive SSH transport drops -> exits 1
        e_drop = base_jenv.copy(); e_drop["MOCK_SSH_MODE"] = "SIX_SSH_DROPS"
        r_drop = subprocess.run(["bash", "-e", "-c", stage10_sh], capture_output=True, text=True, env=e_drop)
        self.assertEqual(r_drop.returncode, 1)

        # 6. Extracted Stage 10 post { always } cleanup removes token when reachable & warns cleanly when unreachable
        r_post_ok = subprocess.run(["bash", "-e", "-c", post_always_sh], capture_output=True, text=True, env=base_jenv)
        self.assertEqual(r_post_ok.returncode, 0)
        self.assertFalse(os.path.exists(os.path.join(remote_run_dir, "token_written")))

        e_unreach = base_jenv.copy(); e_unreach["MOCK_POST_UNREACHABLE"] = "1"
        r_post_un = subprocess.run(["bash", "-e", "-c", post_always_sh], capture_output=True, text=True, env=e_unreach)
        self.assertEqual(r_post_un.returncode, 0)
        self.assertIn("relies on remote reaper/tmpfs TTL", r_post_un.stdout)

    # =========================================================================
    # 10. Phase 10.2 Final Recovery Edge Cases (Findings 1 & 3)
    # =========================================================================
    def test_reconcile_window1_missing_current_release_and_snapshot_matrix(self):
        """Finding 1: Covers all 7 Window 1 missing current_release.json + .committed_release.snapshot scenarios."""
        def setup_crashed_win1():
            shutil.rmtree(self.deploy_base, ignore_errors=True)
            os.makedirs(self.deploy_base, exist_ok=True)
            self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)

            # Prepare REL_B assets and simulate Window 1 crash where symlinks/containers moved to REL_B & current_release.json is missing
            self._assemble_into_staging(f"win1_snap_{time.time_ns()}", REL_B, CP_DIGEST_B, WK_DIGEST_B)
            fe_b = os.path.join(self.deploy_base, "frontend", "releases", REL_B)
            ngx_b = os.path.join(self.deploy_base, "nginx", "conf.d", "releases", REL_B)
            os.makedirs(fe_b, exist_ok=True)
            os.makedirs(ngx_b, exist_ok=True)
            with open(os.path.join(fe_b, "index.html"), "w") as f:
                f.write("<html>REL_B</html>")
            shutil.copy(
                os.path.join(self.deploy_base, "staging", REL_B, "nginx", "conf.d", "default.conf"),
                os.path.join(ngx_b, "default.conf"),
            )
            fe_cur = os.path.join(self.deploy_base, "frontend", "current")
            if os.path.islink(fe_cur) or os.path.exists(fe_cur):
                os.unlink(fe_cur)
            os.symlink(f"releases/{REL_B}", fe_cur)
            ngx_cur = os.path.join(self.deploy_base, "nginx", "conf.d", "default.conf")
            if os.path.islink(ngx_cur) or os.path.exists(ngx_cur):
                os.unlink(ngx_cur)
            os.symlink(f"releases/{REL_B}/default.conf", ngx_cur)

            # Record containers running REL_B digests prior to recovery
            with open(os.path.join(self.deploy_base, ".mock_running_images.json"), "w") as mf:
                json.dump({"controlPlane": CP_DIGEST_B, "worker": WK_DIGEST_B}, mf)

            # Move current_release.json -> .committed_release.snapshot cleanly, leaving current_release.json missing
            cur_p = os.path.join(self.deploy_base, "current_release.json")
            snap_p = os.path.join(self.deploy_base, ".committed_release.snapshot")
            shutil.copy2(cur_p, snap_p)
            os.remove(cur_p)

            tx_p = os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")
            with open(tx_p, "w") as tf:
                json.dump({
                    "txId": f"tx-{REL_B}",
                    "releaseId": REL_B,
                    "previousReleaseId": REL_A,
                    "state": "ACTIVATING",
                    "updatedAt": "2026-11-11T12:00:00Z",
                }, tf)

            pers_tok = os.path.join(self.deploy_base, "secrets", "reconcile-devadmin.token")
            os.makedirs(os.path.dirname(pers_tok), exist_ok=True)
            with open(pers_tok, "w") as pf:
                pf.write("valid-deployer-pat-token\n")
            os.chmod(pers_tok, 0o600)

            env = self.env.copy()
            env.pop("DEVADMIN_TOKEN_FILE", None)
            env["MOCK_DOCKER_USE_STATE"] = "1"
            return env, cur_p, snap_p, tx_p

        # 1. Missing current pointer + valid snapshot -> complete Window 1 recovery
        env, cur_p, snap_p, tx_p = setup_crashed_win1()
        r1 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r1.returncode, 0, f"Case 1 failed:\n{r1.stdout}\n{r1.stderr}")
        with open(cur_p) as cf:
            cur_doc = json.load(cf)
        self.assertEqual(cur_doc["releaseId"], REL_A)
        self.assertEqual(cur_doc["images"]["controlPlane"], CP_DIGEST_A)
        self.assertEqual(cur_doc["images"]["worker"], WK_DIGEST_A)
        cp_running = subprocess.check_output(
            ["docker", "inspect", "--format={{.Config.Image}}", "openautomate-control-plane"],
            text=True, env=env,
        ).strip()
        wk_running = subprocess.check_output(
            ["docker", "inspect", "--format={{.Config.Image}}", "openautomate-worker-1"],
            text=True, env=env,
        ).strip()
        self.assertEqual(cp_running, CP_DIGEST_A)
        self.assertEqual(wk_running, WK_DIGEST_A)
        self.assertEqual(os.readlink(os.path.join(self.deploy_base, "frontend", "current")), f"releases/{REL_A}")
        self.assertEqual(os.readlink(os.path.join(self.deploy_base, "nginx", "conf.d", "default.conf")), f"releases/{REL_A}/default.conf")
        self.assertEqual(json.load(open(tx_p))["state"], "ROLLED_BACK")
        self.assertFalse(os.path.exists(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 2. Missing current pointer + missing snapshot -> fail closed
        env, cur_p, snap_p, tx_p = setup_crashed_win1()
        os.remove(snap_p)
        r2 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r2.returncode, 2)
        self.assertFalse(os.path.exists(cur_p))
        self.assertEqual(json.load(open(tx_p))["state"], "RECOVERY_REQUIRED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 3. Missing current pointer + corrupted snapshot -> fail closed
        env, cur_p, snap_p, tx_p = setup_crashed_win1()
        with open(snap_p, "w") as sf:
            sf.write("{not valid json")
        r3 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r3.returncode, 2)
        self.assertFalse(os.path.exists(cur_p))
        self.assertEqual(json.load(open(tx_p))["state"], "RECOVERY_REQUIRED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 4. Missing current pointer + malformed / tampered snapshot -> fail closed across variants
        def mutate_bad_status(sp):
            d = json.load(open(sp)); d["status"] = "STAGED"; json.dump(d, open(sp, "w"))
        def mutate_missing_imgs(sp):
            d = json.load(open(sp)); d.pop("images", None); json.dump(d, open(sp, "w"))
        def mutate_symlink_snap(sp):
            os.remove(sp); os.symlink(os.path.join(self.deploy_base, "releases", REL_A, "release-manifest.json"), sp)
        def mutate_checksum_mismatch(sp):
            mf_a = os.path.join(self.deploy_base, "releases", REL_A, "release-manifest.json")
            d = json.load(open(mf_a)); d["tampered"] = True; json.dump(d, open(mf_a, "w"))

        for label, mutator in (
            ("bad_status", mutate_bad_status),
            ("missing_images", mutate_missing_imgs),
            ("symlink_snapshot", mutate_symlink_snap),
            ("checksum_mismatch", mutate_checksum_mismatch),
        ):
            env, cur_p, snap_p, tx_p = setup_crashed_win1()
            mutator(snap_p)
            r4 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
            self.assertEqual(r4.returncode, 2, f"Malformed snapshot case {label} failed: {r4.stderr}")
            self.assertFalse(os.path.exists(cur_p), f"Pointer restored unexpectedly in {label}")
            self.assertEqual(json.load(open(tx_p))["state"], "RECOVERY_REQUIRED")
            self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 5. Missing current pointer + stale .prev but NO snapshot -> fail closed (.prev NEVER used!)
        env, cur_p, snap_p, tx_p = setup_crashed_win1()
        os.remove(snap_p)
        with open(os.path.join(self.deploy_base, "current_release.json.prev"), "w") as pf:
            json.dump({"releaseId": REL_Z, "status": "COMMITTED", "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, pf)
        r5 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r5.returncode, 2)
        self.assertFalse(os.path.exists(cur_p))
        self.assertEqual(json.load(open(tx_p))["state"], "RECOVERY_REQUIRED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 6. Missing current pointer + valid snapshot + Docker restoration failure -> ROLLBACK_FAILED & lockout
        env, cur_p, snap_p, tx_p = setup_crashed_win1()
        env["MOCK_DOCKER_FAIL_ON"] = "up"
        r6 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r6.returncode, 2)
        self.assertEqual(json.load(open(cur_p))["releaseId"], REL_A)
        cp_still_b = subprocess.check_output(
            ["docker", "inspect", "--format={{.Config.Image}}", "openautomate-control-plane"],
            text=True, env=env,
        ).strip()
        self.assertEqual(cp_still_b, CP_DIGEST_B)
        self.assertEqual(json.load(open(tx_p))["state"], "ROLLBACK_FAILED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 7. Missing current pointer + valid snapshot + Nginx reload failure -> ROLLBACK_FAILED & lockout
        env, cur_p, snap_p, tx_p = setup_crashed_win1()
        env["MOCK_DOCKER_FAIL_ON"] = "nginx_reload"
        r7 = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r7.returncode, 2)
        self.assertEqual(json.load(open(tx_p))["state"], "ROLLBACK_FAILED")
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

    def test_clear_lockout_dir_fsync_and_restoration_failures(self):
        """Finding 3: Fault-injects unlink, dir open, dir fsync, and lockout restoration failures in clear_lockout."""
        lockout = os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")
        tx_dir = os.path.join(self.deploy_base, "transactions")
        os.makedirs(tx_dir, exist_ok=True)
        orig_lockout_bytes = b'{"reason":"ROLLBACK_FAILED","txId":"tx-release-20261111-bbb2222-b2"}\n'

        def setup_clear_env(rules):
            with open(os.path.join(self.deploy_base, "current_release.json"), "w") as f:
                json.dump({"releaseId": REL_A, "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)
            tx_path = os.path.join(tx_dir, f"tx-{REL_B}.json")
            with open(tx_path, "w") as f:
                json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "RECOVERY_REQUIRED"}, f)
            with open(lockout, "wb") as lf:
                lf.write(orig_lockout_bytes)
            env = self.env.copy()
            env["PYTHONPATH"] = self.instr_dir
            env["INSTR_FAIL_RULES"] = rules
            env["INSTR_HIT_FILE"] = os.path.join(self.test_dir, f"hits_{time.time_ns()}.json")
            return env, tx_path

        # 1. Lockout marker unlink failure
        e1, tx1 = setup_clear_env("unlink:MAINTENANCE_LOCKOUT")
        r1 = subprocess.run(["bash", self.reconcile_sh, "--clear-lockout"], capture_output=True, text=True, env=e1)
        self.assertNotEqual(r1.returncode, 0)
        self.assertNotIn("SUCCESS:", r1.stdout)
        self.assertTrue(os.path.isfile(lockout))
        self.assertEqual(open(lockout, "rb").read(), orig_lockout_bytes)
        self.assertEqual(json.load(open(tx1))["state"], "RECOVERY_REQUIRED")

        # 2. Parent directory open failure -> durable lockout restoration, failure exit
        e2, tx2 = setup_clear_env(f"dir_open:={os.path.basename(self.deploy_base)}:1")
        r2 = subprocess.run(["bash", self.reconcile_sh, "--clear-lockout"], capture_output=True, text=True, env=e2)
        self.assertNotEqual(r2.returncode, 0)
        self.assertNotIn("SUCCESS:", r2.stdout)
        self.assertIn("MAINTENANCE LOCKOUT RESTORED", r2.stderr)
        self.assertTrue(os.path.isfile(lockout))
        self.assertEqual(open(lockout, "rb").read(), orig_lockout_bytes)
        self.assertEqual(json.load(open(tx2))["state"], "RECOVERY_REQUIRED")

        # 3. Parent directory fsync failure after marker removal -> durable lockout restoration, failure exit
        e3, tx3 = setup_clear_env(f"dir_fsync:={os.path.basename(self.deploy_base)}:1")
        r3 = subprocess.run(["bash", self.reconcile_sh, "--clear-lockout"], capture_output=True, text=True, env=e3)
        self.assertNotEqual(r3.returncode, 0)
        self.assertNotIn("SUCCESS:", r3.stdout)
        self.assertIn("MAINTENANCE LOCKOUT RESTORED", r3.stderr)
        self.assertTrue(os.path.isfile(lockout))
        self.assertEqual(open(lockout, "rb").read(), orig_lockout_bytes)
        self.assertEqual(json.load(open(tx3))["state"], "RECOVERY_REQUIRED")

        # 4. Parent directory fsync failure AND lockout restoration failure -> critical exit 2, never success
        e4, tx4 = setup_clear_env(f"dir_fsync:={os.path.basename(self.deploy_base)}:1;replace:MAINTENANCE_LOCKOUT")
        r4 = subprocess.run(["bash", self.reconcile_sh, "--clear-lockout"], capture_output=True, text=True, env=e4)
        self.assertEqual(r4.returncode, 2)
        self.assertNotIn("SUCCESS:", r4.stdout)
        self.assertIn("CRITICAL: Failed durably restoring maintenance lockout", r4.stderr)
        self.assertEqual(json.load(open(tx4))["state"], "RECOVERY_REQUIRED")

    # =========================================================================
    # 11. Final Consistency Audit Tests (Findings 1 & 2)
    # =========================================================================
    def test_reconcile_window1_snapshot_requires_valid_interrupted_tx_matrix(self):
        """Audit Finding 1: Missing current_release.json + valid snapshot rejects missing, terminal, or mismatched TX."""
        def prepare_snapshot_state():
            shutil.rmtree(self.deploy_base, ignore_errors=True)
            os.makedirs(self.deploy_base, exist_ok=True)
            self.assertEqual(self._deploy_release_e2e(REL_A, CP_DIGEST_A, WK_DIGEST_A).returncode, 0)
            self._assemble_into_staging(f"win1_tx_{time.time_ns()}", REL_B, CP_DIGEST_B, WK_DIGEST_B)

            # Set up drifted B state for frontend, Nginx, and running containers
            fe_b = os.path.join(self.deploy_base, "frontend", "releases", REL_B)
            ngx_b = os.path.join(self.deploy_base, "nginx", "conf.d", "releases", REL_B)
            os.makedirs(fe_b, exist_ok=True)
            os.makedirs(ngx_b, exist_ok=True)
            with open(os.path.join(fe_b, "index.html"), "w") as f:
                f.write("<html>REL_B</html>")
            shutil.copy(
                os.path.join(self.deploy_base, "staging", REL_B, "nginx", "conf.d", "default.conf"),
                os.path.join(ngx_b, "default.conf"),
            )
            fe_cur = os.path.join(self.deploy_base, "frontend", "current")
            if os.path.islink(fe_cur) or os.path.exists(fe_cur):
                os.unlink(fe_cur)
            os.symlink(f"releases/{REL_B}", fe_cur)
            ngx_cur = os.path.join(self.deploy_base, "nginx", "conf.d", "default.conf")
            if os.path.islink(ngx_cur) or os.path.exists(ngx_cur):
                os.unlink(ngx_cur)
            os.symlink(f"releases/{REL_B}/default.conf", ngx_cur)
            with open(os.path.join(self.deploy_base, ".mock_running_images.json"), "w") as mf:
                json.dump({"controlPlane": CP_DIGEST_B, "worker": WK_DIGEST_B}, mf)

            cur_p = os.path.join(self.deploy_base, "current_release.json")
            snap_p = os.path.join(self.deploy_base, ".committed_release.snapshot")
            shutil.copy2(cur_p, snap_p)
            os.remove(cur_p)

            pers_tok = os.path.join(self.deploy_base, "secrets", "reconcile-devadmin.token")
            os.makedirs(os.path.dirname(pers_tok), exist_ok=True)
            with open(pers_tok, "w") as pf:
                pf.write("valid-deployer-pat-token\n")
            os.chmod(pers_tok, 0o600)

            env = self.env.copy()
            env.pop("DEVADMIN_TOKEN_FILE", None)
            env["MOCK_DOCKER_USE_STATE"] = "1"
            return env, cur_p, snap_p, pers_tok

        # 0. Clean virgin host (no current_release.json, no snapshot, no prior state) still exits 0 cleanly
        shutil.rmtree(self.deploy_base, ignore_errors=True)
        os.makedirs(self.deploy_base, exist_ok=True)
        r_clean = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=self.env)
        self.assertEqual(r_clean.returncode, 0, r_clean.stderr)
        self.assertFalse(os.path.exists(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 1. Missing current pointer + valid snapshot + NO transaction record -> FAIL CLOSED (exit 2)
        env, cur_p, _, _ = prepare_snapshot_state()
        tx_dir = os.path.join(self.deploy_base, "transactions")
        shutil.rmtree(tx_dir)
        os.makedirs(tx_dir, exist_ok=True)
        r_notx = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r_notx.returncode, 2)
        self.assertFalse(os.path.exists(cur_p))
        self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))
        self.assertEqual(os.readlink(os.path.join(self.deploy_base, "frontend", "current")), f"releases/{REL_B}")

        # 2, 3, 4. Missing current pointer + valid snapshot + terminal COMMITTED / ROLLED_BACK / ABORTED tx -> FAIL CLOSED (exit 2)
        for term_state, tx_rel, prev_rel in (
            ("COMMITTED", REL_A, ""),
            ("COMMITTED", REL_B, REL_A),
            ("ROLLED_BACK", REL_B, REL_A),
            ("ABORTED", REL_B, REL_A),
        ):
            env, cur_p, _, _ = prepare_snapshot_state()
            tx_dir = os.path.join(self.deploy_base, "transactions")
            shutil.rmtree(tx_dir); os.makedirs(tx_dir, exist_ok=True)
            tx_p = os.path.join(tx_dir, f"tx-{tx_rel}.json")
            tx_obj = {"txId": f"tx-{tx_rel}", "releaseId": tx_rel, "state": term_state}
            if prev_rel:
                tx_obj["previousReleaseId"] = prev_rel
            with open(tx_p, "w") as tf:
                json.dump(tx_obj, tf)
            r_term = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
            self.assertEqual(r_term.returncode, 2, f"Terminal state {term_state}/{tx_rel} should fail closed!")
            self.assertFalse(os.path.exists(cur_p))
            self.assertEqual(json.load(open(tx_p))["state"], "RECOVERY_REQUIRED")
            self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 5. Missing current pointer + valid snapshot + tx previousReleaseId mismatch / missing / bad txId -> FAIL CLOSED (exit 2)
        for label, bad_tx in (
            ("prev_mismatch", {"txId": f"tx-{REL_B}", "releaseId": REL_B, "previousReleaseId": REL_Z, "state": "VERIFYING"}),
            ("prev_missing", {"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "VERIFYING"}),
            ("txid_mismatch", {"txId": f"tx-{REL_Z}", "releaseId": REL_B, "previousReleaseId": REL_A, "state": "VERIFYING"}),
            ("same_rel", {"txId": f"tx-{REL_A}", "releaseId": REL_A, "previousReleaseId": REL_A, "state": "VERIFYING"}),
        ):
            env, cur_p, _, _ = prepare_snapshot_state()
            tx_dir = os.path.join(self.deploy_base, "transactions")
            shutil.rmtree(tx_dir); os.makedirs(tx_dir, exist_ok=True)
            tx_p = os.path.join(tx_dir, f"tx-{REL_B}.json")
            with open(tx_p, "w") as tf:
                json.dump(bad_tx, tf)
            r_mis = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
            self.assertEqual(r_mis.returncode, 2, f"Mismatch case {label} failed: {r_mis.stderr}")
            self.assertFalse(os.path.exists(cur_p))
            self.assertEqual(json.load(open(tx_p))["state"], "RECOVERY_REQUIRED")
            self.assertTrue(os.path.isfile(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

        # 6. Missing current pointer + valid snapshot + valid interrupted Window 1 tx -> complete recovery (exit 0)
        env, cur_p, _, _ = prepare_snapshot_state()
        tx_p = os.path.join(self.deploy_base, "transactions", f"tx-{REL_B}.json")
        with open(tx_p, "w") as tf:
            json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "previousReleaseId": REL_A, "state": "VERIFYING"}, tf)
        r_ok = subprocess.run(["bash", self.reconcile_sh, "--reconcile"], capture_output=True, text=True, env=env)
        self.assertEqual(r_ok.returncode, 0, f"Valid Window 1 failed:\n{r_ok.stdout}\n{r_ok.stderr}")
        self.assertEqual(json.load(open(cur_p))["releaseId"], REL_A)
        self.assertEqual(subprocess.check_output(["docker", "inspect", "--format={{.Config.Image}}", "openautomate-control-plane"], text=True, env=env).strip(), CP_DIGEST_A)
        self.assertEqual(subprocess.check_output(["docker", "inspect", "--format={{.Config.Image}}", "openautomate-worker-1"], text=True, env=env).strip(), WK_DIGEST_A)
        self.assertEqual(os.readlink(os.path.join(self.deploy_base, "frontend", "current")), f"releases/{REL_A}")
        self.assertEqual(os.readlink(os.path.join(self.deploy_base, "nginx", "conf.d", "default.conf")), f"releases/{REL_A}/default.conf")
        self.assertEqual(json.load(open(tx_p))["state"], "ROLLED_BACK")
        self.assertFalse(os.path.exists(os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")))

    def test_clear_lockout_tx_resolution_failure_and_restore_fault_matrix(self):
        """Audit Finding 2: tx-resolution failure removes || true and verifies every lockout restoration step."""
        lockout = os.path.join(self.deploy_base, "MAINTENANCE_LOCKOUT")
        tx_dir = os.path.join(self.deploy_base, "transactions")
        audit_dir = os.path.join(self.deploy_base, "audit")
        orig_bytes = b'{"reason":"RECOVERY_REQUIRED","txId":"tx-release-20261111-bbb2222-b2"}\n'

        def setup_tx_fail(rules):
            shutil.rmtree(self.deploy_base, ignore_errors=True)
            os.makedirs(tx_dir, exist_ok=True)
            with open(os.path.join(self.deploy_base, "current_release.json"), "w") as f:
                json.dump({"releaseId": REL_A, "images": {"controlPlane": CP_DIGEST_A, "worker": WK_DIGEST_A}}, f)
            tx_p = os.path.join(tx_dir, f"tx-{REL_B}.json")
            with open(tx_p, "w") as f:
                json.dump({"txId": f"tx-{REL_B}", "releaseId": REL_B, "state": "RECOVERY_REQUIRED"}, f)
            with open(lockout, "wb") as lf:
                lf.write(orig_bytes)
            env = self.env.copy()
            env["PYTHONPATH"] = self.instr_dir
            env["INSTR_FAIL_RULES"] = rules
            env["INSTR_HIT_FILE"] = os.path.join(self.test_dir, f"hits_tx_{time.time_ns()}.json")
            return env, tx_p

        emg_args = [
            "bash", self.reconcile_sh, "--clear-lockout",
            "--emergency-override", "--operator", "sre.lead",
            "--reason", "Investigating tx write vs lockout restore atomicity",
        ]

        # 1. tx record write failure; lockout restoration succeeds (normal AND audited emergency override)
        e1, tx1 = setup_tx_fail(f"replace:tx-{REL_B}.json")
        r1 = subprocess.run(emg_args, capture_output=True, text=True, env=e1)
        self.assertEqual(r1.returncode, 1, r1.stderr)
        self.assertNotIn("SUCCESS:", r1.stdout)
        self.assertIn("MAINTENANCE LOCKOUT RESTORED", r1.stderr)
        self.assertTrue(os.path.isfile(lockout))
        self.assertEqual(open(lockout, "rb").read(), orig_bytes)
        self.assertEqual(json.load(open(tx1))["state"], "RECOVERY_REQUIRED")
        audit_files = [f for f in os.listdir(audit_dir) if f.startswith("lockout-override-")]
        self.assertEqual(len(audit_files), 1)
        self.assertEqual(json.load(open(os.path.join(audit_dir, audit_files[0])))["operator"], "sre.lead")

        # 2. tx record write failure; temporary lockout file write fails
        e2, tx2 = setup_tx_fail(f"replace:tx-{REL_B}.json;write:MAINTENANCE_LOCKOUT.restore.")
        r2 = subprocess.run(emg_args, capture_output=True, text=True, env=e2)
        self.assertEqual(r2.returncode, 2, r2.stderr)
        self.assertNotIn("SUCCESS:", r2.stdout)
        self.assertNotIn("MAINTENANCE LOCKOUT RESTORED", r2.stderr)
        self.assertIn("CRITICAL: Failed durably restoring maintenance lockout", r2.stderr)
        self.assertFalse(os.path.exists(lockout))
        self.assertEqual(json.load(open(tx2))["state"], "RECOVERY_REQUIRED")

        # 3. tx record write failure; lockout os.replace fails
        e3, tx3 = setup_tx_fail(f"replace:tx-{REL_B}.json;replace:MAINTENANCE_LOCKOUT")
        r3 = subprocess.run(emg_args, capture_output=True, text=True, env=e3)
        self.assertEqual(r3.returncode, 2, r3.stderr)
        self.assertNotIn("SUCCESS:", r3.stdout)
        self.assertNotIn("MAINTENANCE LOCKOUT RESTORED", r3.stderr)
        self.assertIn("CRITICAL: Failed durably restoring maintenance lockout", r3.stderr)
        self.assertFalse(os.path.exists(lockout))
        self.assertEqual(json.load(open(tx3))["state"], "RECOVERY_REQUIRED")

        # 4. tx record write failure; restoration directory fsync fails (hit #2 on =data dir)
        e4, tx4 = setup_tx_fail(f"replace:tx-{REL_B}.json;dir_fsync:={os.path.basename(self.deploy_base)}:2")
        r4 = subprocess.run(emg_args, capture_output=True, text=True, env=e4)
        self.assertEqual(r4.returncode, 2, r4.stderr)
        self.assertNotIn("SUCCESS:", r4.stdout)
        self.assertNotIn("MAINTENANCE LOCKOUT RESTORED", r4.stderr)
        self.assertIn("CRITICAL: Failed durably restoring maintenance lockout", r4.stderr)
        self.assertEqual(json.load(open(tx4))["state"], "RECOVERY_REQUIRED")


if __name__ == "__main__":
    unittest.main()
