#!/usr/bin/env python3
"""
Unit, TLS/Auth Security, and Subprocess CLI Exit-Code Test Suite
for OpenAutomate verify_gates.py (Phase 10 Revision 10F).
"""

import sys
import os
import json
import time
import datetime
import uuid
import copy
import ssl
import shutil
import tempfile
import subprocess
import threading
import unittest
from http.server import HTTPServer, BaseHTTPRequestHandler
from unittest.mock import patch, MagicMock

# Add deployment scripts directory to path
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import verify_gates


def generate_tls_fixtures(out_dir):
    """Generate real X.509 CA + trusted/expired/mismatch/untrusted leaf certs with openssl."""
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

    # Root CA (RFC 5280 compliant X.509v3 for OpenSSL 4.0)
    subprocess.run(
        ["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
         "-keyout", ca_key, "-out", ca_crt, "-days", "30",
         "-subj", "/CN=OpenAutomate-Test-CA",
         "-addext", "basicConstraints=critical,CA:TRUE",
         "-addext", "keyUsage=critical,keyCertSign,cRLSign",
         "-addext", "subjectKeyIdentifier=hash"],
        check=True, capture_output=True
    )
    # Untrusted CA
    subprocess.run(
        ["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
         "-keyout", other_key, "-out", other_crt, "-days", "30",
         "-subj", "/CN=Untrusted-CA",
         "-addext", "basicConstraints=critical,CA:TRUE",
         "-addext", "keyUsage=critical,keyCertSign,cRLSign",
         "-addext", "subjectKeyIdentifier=hash"],
        check=True, capture_output=True
    )

    def sign_leaf(name, ca_k, ca_c, cn, ext_file=None, start_end=None):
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
            cmd = [
                "openssl", "ca", "-batch", "-config", ca_cnf,
                "-cert", ca_c, "-keyfile", ca_k,
                "-startdate", start_end[0], "-enddate", start_end[1],
                "-in", csr, "-out", crt, "-notext"
            ]
            if ext_file:
                cmd.extend(["-extfile", ext_file])
            subprocess.run(cmd, check=True, capture_output=True)
        else:
            cmd = [
                "openssl", "x509", "-req", "-in", csr, "-CA", ca_c, "-CAkey", ca_k,
                "-CAcreateserial", "-out", crt, "-days", "30"
            ]
            if ext_file:
                cmd.extend(["-extfile", ext_file])
            subprocess.run(cmd, check=True, capture_output=True)
        return key, crt

    valid_k, valid_c = sign_leaf("valid", ca_key, ca_crt, "localhost", ext_valid)
    untrusted_k, untrusted_c = sign_leaf("untrusted", other_key, other_crt, "localhost", ext_valid)
    mismatch_k, mismatch_c = sign_leaf("mismatch", ca_key, ca_crt, "wrong-host.example.invalid", ext_mismatch)
    expired_k, expired_c = sign_leaf(
        "expired", ca_key, ca_crt, "localhost", ext_valid,
        start_end=("20200101000000Z", "20200102000000Z")
    )
    corrupt_ca = os.path.join(out_dir, "corrupt_ca.crt")
    with open(corrupt_ca, "w") as f:
        f.write("NOT A VALID PEM CERTIFICATE\n")
    empty_ca = os.path.join(out_dir, "empty_ca.crt")
    open(empty_ca, "w").close()

    return {
        "ca_crt": ca_crt,
        "corrupt_ca": corrupt_ca,
        "empty_ca": empty_ca,
        "valid": (valid_k, valid_c),
        "untrusted": (untrusted_k, untrusted_c),
        "mismatch": (mismatch_k, mismatch_c),
        "expired": (expired_k, expired_c),
    }


class TestVerifyGates(unittest.TestCase):

    def setUp(self):
        self.tmp_dir = tempfile.mkdtemp(prefix="oa_vg_unit_")
        self.token_file = os.path.join(self.tmp_dir, "pat.token")
        with open(self.token_file, "w") as f:
            f.write("test-pat-token-secret-xyz")
        os.chmod(self.token_file, 0o600)

        self.now = datetime.datetime.now(datetime.timezone.utc)
        self.now_iso = self.now.isoformat()
        self.valid_workers = [
            {
                "workerId": "worker-node-01",
                "workerIncarnationId": "11111111-1111-1111-1111-111111111111",
                "status": "ONLINE",
                "lastHeartbeatAt": self.now_iso,
                "hostname": "openautomate-worker-1",
                "ipAddress": "172.22.0.11"
            },
            {
                "workerId": "worker-node-02",
                "workerIncarnationId": "22222222-2222-2222-2222-222222222222",
                "status": "ONLINE",
                "lastHeartbeatAt": self.now_iso,
                "hostname": "openautomate-worker-2",
                "ipAddress": "172.22.0.12"
            },
            {
                "workerId": "worker-node-03",
                "workerIncarnationId": "33333333-3333-3333-3333-333333333333",
                "status": "ONLINE",
                "lastHeartbeatAt": self.now_iso,
                "hostname": "openautomate-worker-3",
                "ipAddress": "172.22.0.13"
            }
        ]

    def tearDown(self):
        shutil.rmtree(self.tmp_dir, ignore_errors=True)

    def get_workers(self):
        return copy.deepcopy(self.valid_workers)

    # =========================================================================
    # Gate 1: Control Plane Readiness Tests (using http:// mock + patched urlopen)
    # =========================================================================
    @patch("urllib.request.urlopen")
    def test_gate_1_success(self, mock_urlopen):
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps({"status": "UP"}).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res

        self.assertTrue(
            verify_gates.run_gate_1_control_plane(
                "127.0.0.1", "egov-oam.pune.cdac.in", "",
                timeout=2, custom_url="http://127.0.0.1/actuator/health/readiness"
            )
        )

    @patch("urllib.request.urlopen")
    def test_gate_1_non_up_status(self, mock_urlopen):
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps({"status": "DOWN"}).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res

        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_1_control_plane(
                "127.0.0.1", "egov-oam.pune.cdac.in", "",
                timeout=1, custom_url="http://127.0.0.1/actuator/health/readiness"
            )
        self.assertEqual(cm.exception.code, 10)

    @patch("urllib.request.urlopen")
    def test_gate_1_malformed_json(self, mock_urlopen):
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = b"<html>Service Unavailable</html>"
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res

        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_1_control_plane(
                "127.0.0.1", "egov-oam.pune.cdac.in", "",
                timeout=1, custom_url="http://127.0.0.1/actuator/health/readiness"
            )
        self.assertEqual(cm.exception.code, 10)

    # =========================================================================
    # Gate 2: Prometheus Scrapes Tests
    # =========================================================================
    @patch("urllib.request.urlopen")
    def test_gate_2_success(self, mock_urlopen):
        payload = {
            "status": "success",
            "data": {
                "activeTargets": [
                    {"scrapePool": "openautomate-control-plane", "health": "up"},
                    {"scrapePool": "openautomate-rabbitmq", "health": "up"},
                    {"scrapePool": "openautomate-postgres-exporter", "health": "up"},
                    {"scrapePool": "openautomate-alloy", "health": "up"},
                    {"scrapePool": "openautomate-node-exporter", "health": "up"}
                ]
            }
        }
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps(payload).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res

        self.assertTrue(verify_gates.run_gate_2_prometheus())

    @patch("urllib.request.urlopen")
    def test_gate_2_missing_core_job(self, mock_urlopen):
        payload = {
            "status": "success",
            "data": {
                "activeTargets": [
                    {"scrapePool": "openautomate-control-plane", "health": "up"},
                    {"scrapePool": "openautomate-rabbitmq", "health": "up"}
                ]
            }
        }
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps(payload).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res

        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_2_prometheus()
        self.assertEqual(cm.exception.code, 11)

    # =========================================================================
    # Gate 3: Worker Registry Tests (All 12 Scenarios + token_file validation)
    # =========================================================================
    def _mock_workers_call(self, mock_urlopen, workers_payload):
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps(workers_payload).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res

    @patch("urllib.request.urlopen")
    def test_gate_3_success(self, mock_urlopen):
        self._mock_workers_call(mock_urlopen, self.valid_workers)
        self.assertTrue(verify_gates.run_gate_3_workers(
            "127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file,
            custom_url="http://127.0.0.1/api/v1/admin/workers"
        ))

    @patch("urllib.request.urlopen")
    def test_gate_3_neg1_duplicate_worker_id(self, mock_urlopen):
        workers = self.get_workers()
        workers[1]["workerId"] = "worker-node-01"
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg2_duplicate_incarnation_uuid(self, mock_urlopen):
        workers = self.get_workers()
        workers[1]["workerIncarnationId"] = workers[0]["workerIncarnationId"]
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg3_missing_worker(self, mock_urlopen):
        self._mock_workers_call(mock_urlopen, self.valid_workers[:2])
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg4_unexpected_worker(self, mock_urlopen):
        workers = self.get_workers()
        workers[2]["workerId"] = "worker-node-99"
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg5_invalid_uuid(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["workerIncarnationId"] = "not-a-valid-uuid"
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg6_noncanonical_uuid(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["workerIncarnationId"] = "aabbccdd-1122-3344-5566-778899aabbcc".upper()
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg7_naive_timestamp(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["lastHeartbeatAt"] = "2026-11-11T12:00:00"
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg8_malformed_timestamp(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["lastHeartbeatAt"] = "invalid-date-format"
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg9_future_heartbeat(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["lastHeartbeatAt"] = (self.now + datetime.timedelta(seconds=20)).isoformat()
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg10_stale_heartbeat(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["lastHeartbeatAt"] = (self.now - datetime.timedelta(seconds=45)).isoformat()
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg11_fenced_worker(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["status"] = "TERMINATED"
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    @patch("urllib.request.urlopen")
    def test_gate_3_neg12_draining_worker(self, mock_urlopen):
        workers = self.get_workers()
        workers[0]["status"] = "DRAINING"
        self._mock_workers_call(mock_urlopen, workers)
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_3_workers("127.0.0.1", "egov-oam.pune.cdac.in", "", self.token_file, custom_url="http://127.0.0.1/w")
        self.assertEqual(cm.exception.code, 12)

    # =========================================================================
    # Gate 4 & Gate 5 Tests
    # =========================================================================
    @patch("urllib.request.urlopen")
    def test_gate_4_success(self, mock_urlopen):
        release_id = "release-20261111-a1b2c3d-b42"
        now_ns = str(int(time.time() * 1e9))
        payload = {"status": "success", "data": {"result": [{"values": [[now_ns, f"Started {release_id}"]]}]}}
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps(payload).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res
        self.assertTrue(verify_gates.run_gate_4_loki(release_id, time.time() - 30))

    @patch("urllib.request.urlopen")
    def test_gate_4_missing_release_id_in_log(self, mock_urlopen):
        release_id = "release-20261111-a1b2c3d-b42"
        now_ns = str(int(time.time() * 1e9))
        payload = {"status": "success", "data": {"result": [{"values": [[now_ns, "Generic log"]]}]}}
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps(payload).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_4_loki(release_id, time.time() - 30)
        self.assertEqual(cm.exception.code, 13)

    @patch("urllib.request.urlopen")
    def test_gate_5_success(self, mock_urlopen):
        release_id = "release-20261111-a1b2c3d-b42"
        now_ns = int(time.time() * 1e9)
        payload = {"traces": [{"traceID": "4bf92f3577b34da6a3ce929d0e0e4736", "rootServiceName": "openautomate-control-plane", "startTimeUnixNano": str(now_ns)}]}
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps(payload).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res
        self.assertTrue(verify_gates.run_gate_5_tempo(release_id, time.time() - 30))

    @patch("urllib.request.urlopen")
    def test_gate_5_no_matching_traces(self, mock_urlopen):
        release_id = "release-20261111-a1b2c3d-b42"
        payload = {"traces": []}
        mock_res = MagicMock()
        mock_res.status = 200
        mock_res.read.return_value = json.dumps(payload).encode("utf-8")
        mock_res.__enter__.return_value = mock_res
        mock_urlopen.return_value = mock_res
        with self.assertRaises(SystemExit) as cm:
            verify_gates.run_gate_5_tempo(release_id, time.time() - 30)
        self.assertEqual(cm.exception.code, 14)


class MockAcceptanceHTTPHandler(BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        pass

    def do_GET(self):
        now_sec = time.time()
        now_ns = int(now_sec * 1e9)
        now_iso = datetime.datetime.now(datetime.timezone.utc).isoformat()

        if self.path.startswith("/actuator/health/readiness_fail"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"status": "DOWN"}).encode("utf-8"))

        elif self.path.startswith("/prom_fail/api/v1/targets"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"status": "success", "data": {"activeTargets": []}}).encode("utf-8"))

        elif self.path.startswith("/workers_fail"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            workers = [{"workerId": "worker-node-01", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "ONLINE", "lastHeartbeatAt": now_iso}]
            self.wfile.write(json.dumps(workers).encode("utf-8"))

        elif self.path.startswith("/loki_fail/loki/api/v1/query_range"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"data": {"result": []}}).encode("utf-8"))

        elif self.path.startswith("/tempo_fail/api/traces"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"traces": []}).encode("utf-8"))

        elif self.path.startswith("/auth_401"):
            self.send_response(401)
            self.end_headers()

        elif self.path.startswith("/actuator/health/readiness"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(json.dumps({"status": "UP"}).encode("utf-8"))

        elif self.path.startswith("/api/v1/targets"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            payload = {
                "status": "success",
                "data": {
                    "activeTargets": [
                        {"scrapePool": "openautomate-control-plane", "health": "up"},
                        {"scrapePool": "openautomate-rabbitmq", "health": "up"},
                        {"scrapePool": "openautomate-postgres-exporter", "health": "up"},
                        {"scrapePool": "openautomate-alloy", "health": "up"},
                        {"scrapePool": "openautomate-node-exporter", "health": "up"}
                    ]
                }
            }
            self.wfile.write(json.dumps(payload).encode("utf-8"))

        elif self.path.startswith("/api/v1/admin/workers"):
            auth_header = self.headers.get("Authorization", "")
            if auth_header != "Bearer valid-deployer-pat-token":
                self.send_response(401)
                self.end_headers()
                return

            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            workers = [
                {"workerId": "worker-node-01", "workerIncarnationId": "11111111-1111-1111-1111-111111111111", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-02", "workerIncarnationId": "22222222-2222-2222-2222-222222222222", "status": "ONLINE", "lastHeartbeatAt": now_iso},
                {"workerId": "worker-node-03", "workerIncarnationId": "33333333-3333-3333-3333-333333333333", "status": "ONLINE", "lastHeartbeatAt": now_iso}
            ]
            self.wfile.write(json.dumps(workers).encode("utf-8"))

        elif self.path.startswith("/loki/api/v1/query_range"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            payload = {"data": {"result": [{"values": [[str(now_ns), "Started release-20261111-a1b2c3d-b42 successfully"]]}]}}
            self.wfile.write(json.dumps(payload).encode("utf-8"))

        elif self.path.startswith("/api/traces"):
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            payload = {"traces": [{"traceID": "4bf92f3577b34da6a3ce929d0e0e4736", "rootServiceName": "openautomate-control-plane", "startTimeUnixNano": str(now_ns)}]}
            self.wfile.write(json.dumps(payload).encode("utf-8"))
        else:
            self.send_response(404)
            self.end_headers()


class TestVerifyGatesCLI(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tls_dir = tempfile.mkdtemp(prefix="oa_tls_vg_")
        cls.certs = generate_tls_fixtures(cls.tls_dir)

        cls.server = HTTPServer(("127.0.0.1", 0), MockAcceptanceHTTPHandler)
        cls.port = cls.server.server_port
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

        # Start 4 real TLS servers (trusted, untrusted, expired, mismatch)
        cls.https_servers = {}
        for mode in ("valid", "untrusted", "expired", "mismatch"):
            srv = HTTPServer(("127.0.0.1", 0), MockAcceptanceHTTPHandler)
            ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            k, c = cls.certs[mode]
            ctx.load_cert_chain(certfile=c, keyfile=k)
            srv.socket = ctx.wrap_socket(srv.socket, server_side=True)
            t = threading.Thread(target=srv.serve_forever, daemon=True)
            t.start()
            cls.https_servers[mode] = (srv, srv.server_port)

        cls.script_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "verify_gates.py")

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        for srv, _ in cls.https_servers.values():
            srv.shutdown()
            srv.server_close()
        shutil.rmtree(cls.tls_dir, ignore_errors=True)

    def _make_token(self, content="valid-deployer-pat-token\n", mode=0o600):
        tf = tempfile.NamedTemporaryFile("w", delete=False, dir=self.tls_dir)
        tf.write(content)
        tf.close()
        os.chmod(tf.name, mode)
        return tf.name

    def test_cli_missing_args_exit_40(self):
        res = subprocess.run([sys.executable, self.script_path], capture_output=True, text=True)
        self.assertEqual(res.returncode, 40)
        self.assertIn("CLI Configuration Error", res.stderr)

    def test_cli_malformed_release_id_exit_40(self):
        """Canonical release ID format is enforced across CLI invocations."""
        for bad_id in ("test-rel", "release-123-abc-b1", "release-20261111-bad/id-b1", "../evil", "  "):
            res = subprocess.run(
                [sys.executable, self.script_path, "--release-id", bad_id],
                capture_output=True, text=True
            )
            self.assertEqual(res.returncode, 40, f"Expected exit 40 for bad release-id {bad_id!r}")
            self.assertIn("CLI Configuration Error", res.stderr)

    def test_cli_token_val_arg_rejected_exit_40(self):
        """Production CLI must reject direct --token-val secret arguments."""
        res = subprocess.run(
            [sys.executable, self.script_path, "--release-id", "release-20261111-a1b2c3d-b42", "--token-val", "secret"],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 40)
        self.assertIn("CLI Configuration Error", res.stderr)

    def test_cli_invalid_start_epoch_exit_40(self):
        res = subprocess.run(
            [sys.executable, self.script_path, "--release-id", "release-20261111-a1b2c3d-b42", "--start-epoch", "-100"],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 40)

    def test_cli_missing_token_file_exit_20(self):
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--devadmin-token-file", "/non/existent/path/token.token",
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 20)

    def test_cli_permissive_token_file_exit_20(self):
        """Token file with mode 0644 must be rejected cleanly with exit 20."""
        tok = self._make_token("super-secret-value", mode=0o644)
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--devadmin-token-file", tok,
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 20)
        self.assertNotIn("super-secret-value", res.stderr)
        self.assertNotIn("super-secret-value", res.stdout)

    def test_cli_auth_invalid_token_401_exit_20_redacted(self):
        """HTTP 401 with bad token exits 20 and never leaks token to diagnostics."""
        tok = self._make_token("wrong-secret-token-999", mode=0o600)
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--devadmin-token-file", tok,
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}",
                "--workers-url", f"http://127.0.0.1:{self.port}/api/v1/admin/workers"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 20)
        self.assertNotIn("wrong-secret-token-999", res.stderr)
        self.assertNotIn("wrong-secret-token-999", res.stdout)

    def test_cli_gate1_down_status_exit_10(self):
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness_fail",
                "--timeout-gate1", "1"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 10)

    def test_cli_gate2_prom_failure_exit_11(self):
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}/prom_fail"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 11)

    def test_cli_gate3_workers_failure_exit_12(self):
        tok = self._make_token()
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--devadmin-token-file", tok,
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}",
                "--workers-url", f"http://127.0.0.1:{self.port}/workers_fail"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 12)

    def test_cli_gate4_loki_failure_exit_13(self):
        tok = self._make_token()
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--devadmin-token-file", tok,
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}",
                "--workers-url", f"http://127.0.0.1:{self.port}/api/v1/admin/workers",
                "--loki-url", f"http://127.0.0.1:{self.port}/loki_fail"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 13)

    def test_cli_gate5_tempo_failure_exit_14(self):
        tok = self._make_token()
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--devadmin-token-file", tok,
                "--control-plane-url", f"http://127.0.0.1:{self.port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}",
                "--workers-url", f"http://127.0.0.1:{self.port}/api/v1/admin/workers",
                "--loki-url", f"http://127.0.0.1:{self.port}",
                "--tempo-url", f"http://127.0.0.1:{self.port}/tempo_fail"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 14)

    def test_cli_gate1_retries_exhausted_exit_30(self):
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--control-plane-url", "http://127.0.0.1:59998/unreachable",
                "--timeout-gate1", "1"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 30)

    # =========================================================================
    # Strict Real-TLS Certificate & Hostname Validation Tests (Defect 4)
    # =========================================================================
    def test_tls_trusted_cert_success(self):
        """Full 5-gate run succeeds over real HTTPS with valid CA and SAN match."""
        tok = self._make_token()
        _, tls_port = self.https_servers["valid"]
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--start-epoch", str(time.time() - 30.0),
                "--target-host", "localhost",
                "--ca-cert", self.certs["ca_crt"],
                "--devadmin-token-file", tok,
                "--control-plane-url", f"https://localhost:{tls_port}/actuator/health/readiness",
                "--prom-url", f"http://127.0.0.1:{self.port}",
                "--workers-url", f"https://localhost:{tls_port}/api/v1/admin/workers",
                "--loki-url", f"http://127.0.0.1:{self.port}",
                "--tempo-url", f"http://127.0.0.1:{self.port}"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 0, f"STDOUT: {res.stdout}\nSTDERR: {res.stderr}")
        self.assertIn("ALL FIVE TELEMETRY ACCEPTANCE GATES PASSED SUCCESSFULLY", res.stdout)

    def test_tls_untrusted_cert_fails_exit_21(self):
        tok = self._make_token()
        _, tls_port = self.https_servers["untrusted"]
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--target-host", "localhost",
                "--ca-cert", self.certs["ca_crt"],
                "--devadmin-token-file", tok,
                "--control-plane-url", f"https://localhost:{tls_port}/actuator/health/readiness",
                "--timeout-gate1", "2"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 21)

    def test_tls_expired_cert_fails_exit_21(self):
        tok = self._make_token()
        _, tls_port = self.https_servers["expired"]
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--target-host", "localhost",
                "--ca-cert", self.certs["ca_crt"],
                "--devadmin-token-file", tok,
                "--control-plane-url", f"https://localhost:{tls_port}/actuator/health/readiness",
                "--timeout-gate1", "2"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 21)

    def test_tls_hostname_mismatch_fails_exit_21(self):
        tok = self._make_token()
        _, tls_port = self.https_servers["mismatch"]
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--target-host", "localhost",
                "--ca-cert", self.certs["ca_crt"],
                "--devadmin-token-file", tok,
                "--control-plane-url", f"https://localhost:{tls_port}/actuator/health/readiness",
                "--timeout-gate1", "2"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 21)

    def test_tls_missing_ca_file_fails_exit_21(self):
        tok = self._make_token()
        _, tls_port = self.https_servers["valid"]
        res = subprocess.run(
            [
                sys.executable, self.script_path,
                "--release-id", "release-20261111-a1b2c3d-b42",
                "--ca-cert", "/nonexistent/ca/cert.crt",
                "--devadmin-token-file", tok,
                "--control-plane-url", f"https://localhost:{tls_port}/actuator/health/readiness",
                "--timeout-gate1", "2"
            ],
            capture_output=True, text=True
        )
        self.assertEqual(res.returncode, 21)

    def test_tls_invalid_or_empty_ca_file_fails_exit_21(self):
        tok = self._make_token()
        _, tls_port = self.https_servers["valid"]
        for bad_ca in (self.certs["corrupt_ca"], self.certs["empty_ca"]):
            res = subprocess.run(
                [
                    sys.executable, self.script_path,
                    "--release-id", "release-20261111-a1b2c3d-b42",
                    "--ca-cert", bad_ca,
                    "--devadmin-token-file", tok,
                    "--control-plane-url", f"https://localhost:{tls_port}/actuator/health/readiness",
                    "--timeout-gate1", "2"
                ],
                capture_output=True, text=True
            )
            self.assertEqual(res.returncode, 21, f"Expected exit 21 for bad CA {bad_ca}")


if __name__ == "__main__":
    unittest.main()
