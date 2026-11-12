#!/usr/bin/env python3
"""
OpenAutomate Phase 10 Acceptance Gate Engine (verify_gates.py)
Governed by: migration/PHASE-10-JENKINS-CICD-INTEGRATION.md (Revision 10F)

Canonical CLI Contract:
  --release-id <ID>           : Canonical release identifier (release-YYYYMMDD-<sha>-b<num>)
  --start-epoch <FLOAT>       : Deployment start timestamp in epoch seconds (optional, defaults to now - window)
  --window-seconds <INT>      : Acceptance time window in seconds (default: 900)
  --target-host <HOST>        : Target host address/domain (default: egov-oam.pune.cdac.in; alias: --host, --domain)
  --devadmin-token-file <PATH>: Path to deployer token file (mode 0600/0400, alias: --token-file)
  --ca-cert <PATH>            : Path to internal root CA certificate (default: /data/open-automate/nginx/certs/ca.crt)

Exit Codes:
   0: All gates passed.
  10: Control Plane readiness failure.
  11: Prometheus core scrape targets failure.
  12: Worker Grid registry failure.
  13: Loki log ingestion failure.
  14: Tempo trace retrieval failure.
  20: Authentication or token-file failure.
  21: TLS or network ingress failure.
  30: Timeout or retries exhausted.
  40: CLI configuration error.
"""

import sys
import os
import json
import time
import datetime
import uuid
import argparse
import stat
import urllib.request
import urllib.parse
import urllib.error
import ssl
import re

PHASE10_CONTRACT_VERSION = "10F.2"
RELEASE_ID_REGEX = re.compile(r"^release-[0-9]{8}-[a-zA-Z0-9]+-b[0-9]+$")
EXPECTED_WORKER_IDS = {"worker-node-01", "worker-node-02", "worker-node-03"}
REQUIRED_SCRAPE_JOBS = {
    "openautomate-control-plane",
    "openautomate-rabbitmq",
    "openautomate-postgres-exporter",
    "openautomate-alloy",
    "openautomate-node-exporter"
}


def redact_secret(text, secret):
    """Ensure sensitive token material never appears in diagnostics or stderr."""
    msg = str(text)
    if secret:
        msg = msg.replace(secret, "[REDACTED]")
    return msg


def is_tls_error(err):
    """Detect if an exception is a TLS/SSL handshake, CA, hostname, or certificate failure."""
    if isinstance(err, (ssl.SSLError, ssl.CertificateError)):
        return True
    if isinstance(err, urllib.error.URLError):
        reason = getattr(err, "reason", None)
        if isinstance(reason, (ssl.SSLError, ssl.CertificateError)):
            return True
        r_str = str(reason).lower()
        if any(k in r_str for k in ("ssl", "certificate", "cert", "handshake", "tls", "verify failed", "hostname")):
            return True
    err_str = str(err).lower()
    if any(k in err_str for k in ("certificate verify failed", "ssl: certificate", "tlsv1", "handshake_failure", "ca certificate", "hostname mismatch")):
        return True
    return False


def is_auth_error(err):
    """Detect HTTP 401 or 403 authentication failures."""
    if isinstance(err, urllib.error.HTTPError):
        if err.code in (401, 403):
            return True
    return False


def create_ssl_context(ca_cert_path):
    """
    Create a strict TLS SSLContext validating certificate chains, hostnames,
    and requiring a valid, non-empty X.509 CA certificate file.
    """
    if not ca_cert_path or not isinstance(ca_cert_path, str) or not ca_cert_path.strip():
        raise ssl.SSLError("Required TLS CA certificate path is empty or unset")
    if not os.path.isfile(ca_cert_path):
        raise ssl.SSLError(f"Required TLS CA certificate file missing or unreadable: {ca_cert_path}")
    if os.path.getsize(ca_cert_path) <= 0:
        raise ssl.SSLError(f"Required TLS CA certificate file is empty: {ca_cert_path}")

    ctx = ssl.create_default_context(cafile=ca_cert_path)
    ctx.check_hostname = True
    ctx.verify_mode = ssl.CERT_REQUIRED
    if not ctx.get_ca_certs():
        raise ssl.SSLError(f"No valid X.509 CA certificates loaded from: {ca_cert_path}")
    return ctx


def validate_and_read_token_file(token_file):
    """
    Validate credential file existence, regular-file type, ownership,
    restrictive POSIX permissions (0600/0400, zero group/world bits), and read token.
    """
    if not token_file:
        print("Gate 3 Auth Error: --devadmin-token-file argument is required.", file=sys.stderr)
        sys.exit(20)

    try:
        st = os.lstat(token_file)
    except OSError as e:
        print(f"Gate 3 Auth Error: Token file missing or inaccessible ({token_file}): {e}", file=sys.stderr)
        sys.exit(20)

    if not stat.S_ISREG(st.st_mode):
        print(f"Gate 3 Auth Error: Token file must be a regular file (symlinks/directories rejected): {token_file}", file=sys.stderr)
        sys.exit(20)

    if (st.st_mode & 0o077) != 0:
        perms = oct(stat.S_IMODE(st.st_mode))
        print(f"Gate 3 Auth Error: Token file '{token_file}' has insecure permissions {perms}; expected owner-only (0600/0400).", file=sys.stderr)
        sys.exit(20)

    if st.st_uid not in (os.geteuid(), 0):
        print(f"Gate 3 Auth Error: Token file '{token_file}' ownership invalid (uid={st.st_uid}).", file=sys.stderr)
        sys.exit(20)

    try:
        with open(token_file, "r", encoding="utf-8") as f:
            token = f.read().strip()
    except Exception as e:
        print(f"Gate 3 Auth Error: Error reading token file '{token_file}': {e}", file=sys.stderr)
        sys.exit(20)

    if not token:
        print(f"Gate 3 Auth Error: Deployment authentication token file '{token_file}' is empty.", file=sys.stderr)
        sys.exit(20)

    return token


def open_url(req, ca_cert=None, timeout=10):
    """Open URL with mandatory strict TLS validation for all https:// endpoints."""
    url = req.full_url if hasattr(req, "full_url") else ""
    if url.startswith("https://"):
        ctx = create_ssl_context(ca_cert)
        return urllib.request.urlopen(req, context=ctx, timeout=timeout)
    return urllib.request.urlopen(req, timeout=timeout)


def run_gate_1_control_plane(host, domain, ca_cert, timeout=90, custom_url=None):
    url = custom_url or f"https://{domain}/actuator/health/readiness"
    start = time.time()
    last_err = None

    while time.time() - start < timeout:
        try:
            req = urllib.request.Request(url, headers={"Host": domain, "User-Agent": "OpenAutomate-Acceptance/1.0"})
            with open_url(req, ca_cert=ca_cert, timeout=5) as res:
                if res.status == 200:
                    body_raw = res.read().decode("utf-8")
                    try:
                        body = json.loads(body_raw)
                        if body.get("status") == "UP":
                            print("Gate 1 Passed: Control Plane readiness verified (HTTP 200, status=UP).")
                            return True
                        else:
                            last_err = f"Non-UP status: {body.get('status')}"
                    except json.JSONDecodeError as jde:
                        last_err = f"Malformed JSON: {jde}"
                else:
                    last_err = f"HTTP status: {res.status}"
        except Exception as e:
            if is_tls_error(e):
                print(f"Gate 1 TLS Error: {e}", file=sys.stderr)
                sys.exit(21)
            if is_auth_error(e):
                print(f"Gate 1 Authentication Error: {e}", file=sys.stderr)
                sys.exit(20)
            last_err = str(e)

        time.sleep(2)

    if last_err and ("Non-UP status" in last_err or "Malformed JSON" in last_err or "HTTP status" in last_err):
        print(f"Gate 1 Failed: Control Plane readiness probe rejected ({last_err})", file=sys.stderr)
        sys.exit(10)
    else:
        print(f"Gate 1 Failed: Control Plane readiness retries/timeout exhausted after {timeout}s ({last_err})", file=sys.stderr)
        sys.exit(30)


def run_gate_2_prometheus(prom_url="http://localhost:9090", custom_url=None, ca_cert=None):
    url = custom_url or f"{prom_url}/api/v1/targets"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "OpenAutomate-Acceptance/1.0"})
        with open_url(req, ca_cert=ca_cert, timeout=10) as res:
            if res.status != 200:
                print(f"Gate 2 Failed: Prometheus returned HTTP {res.status}", file=sys.stderr)
                sys.exit(11)
            raw = res.read().decode("utf-8")
            data = json.loads(raw)
            if data.get("status") != "success":
                print(f"Gate 2 Failed: Prometheus API status is '{data.get('status')}'", file=sys.stderr)
                sys.exit(11)
            active = data.get("data", {}).get("activeTargets", [])
            healthy_jobs = {t.get("scrapePool") for t in active if t.get("health") == "up"}
            missing = REQUIRED_SCRAPE_JOBS - healthy_jobs
            if missing:
                print(f"Gate 2 Failed: Required scrape jobs missing or unhealthy: {sorted(list(missing))}", file=sys.stderr)
                sys.exit(11)
            print("Gate 2 Passed: All 5 core Prometheus scrape targets are HEALTHY.")
            return True
    except Exception as e:
        if is_tls_error(e):
            print(f"Gate 2 TLS Error: {e}", file=sys.stderr)
            sys.exit(21)
        if is_auth_error(e):
            print(f"Gate 2 Authentication Error: {e}", file=sys.stderr)
            sys.exit(20)
        print(f"Gate 2 Exception: {e}", file=sys.stderr)
        sys.exit(11)


def run_gate_3_workers(host, domain, ca_cert, token_file, custom_url=None):
    token = validate_and_read_token_file(token_file)

    url = custom_url or f"https://{domain}/api/v1/admin/workers"
    req = urllib.request.Request(
        url,
        headers={
            "Host": domain,
            "Authorization": f"Bearer {token}",
            "User-Agent": "OpenAutomate-Acceptance/1.0"
        }
    )

    try:
        with open_url(req, ca_cert=ca_cert, timeout=10) as res:
            if res.status != 200:
                print(f"Gate 3 Failed: API returned HTTP {res.status}", file=sys.stderr)
                sys.exit(12)
            raw = res.read().decode("utf-8")
            workers = json.loads(raw)
    except Exception as e:
        safe_err = redact_secret(e, token)
        if is_tls_error(e):
            print(f"Gate 3 TLS Error: {safe_err}", file=sys.stderr)
            sys.exit(21)
        if is_auth_error(e):
            print(f"Gate 3 Authentication Error: {safe_err}", file=sys.stderr)
            sys.exit(20)
        print(f"Gate 3 Request Failed: {safe_err}", file=sys.stderr)
        sys.exit(12)
    finally:
        token = None

    if not isinstance(workers, list):
        print(f"Gate 3 Failed: Expected JSON list, received {type(workers).__name__}", file=sys.stderr)
        sys.exit(12)

    actual_ids = set()
    normalized_uuids = set()
    now = datetime.datetime.now(datetime.timezone.utc)

    for w in workers:
        if not isinstance(w, dict):
            print("Gate 3 Failed: Worker element is not an object", file=sys.stderr)
            sys.exit(12)

        wid = w.get("workerId")
        status = w.get("status")
        heartbeat_str = w.get("lastHeartbeatAt")
        inc_str = w.get("workerIncarnationId")

        if not wid or not status or not heartbeat_str or not inc_str:
            print(f"Gate 3 Failed: Worker missing required fields: {w}", file=sys.stderr)
            sys.exit(12)

        if wid in actual_ids:
            print(f"Gate 3 Failed: Duplicate worker ID detected: {wid}", file=sys.stderr)
            sys.exit(12)
        actual_ids.add(wid)

        if status != "ONLINE":
            print(f"Gate 3 Failed: Worker '{wid}' status is '{status}', expected 'ONLINE'", file=sys.stderr)
            sys.exit(12)

        try:
            parsed_uuid = uuid.UUID(str(inc_str))
            canonical_uuid = str(parsed_uuid)
            if str(inc_str) != canonical_uuid:
                print(f"Gate 3 Failed: Worker '{wid}' incarnation '{inc_str}' is non-canonical (expected '{canonical_uuid}')", file=sys.stderr)
                sys.exit(12)
        except ValueError as ve:
            print(f"Gate 3 Failed: Worker '{wid}' has non-UUID incarnation '{inc_str}': {ve}", file=sys.stderr)
            sys.exit(12)

        if canonical_uuid in normalized_uuids:
            print(f"Gate 3 Failed: Duplicate incarnation UUID detected: {canonical_uuid}", file=sys.stderr)
            sys.exit(12)
        normalized_uuids.add(canonical_uuid)

        try:
            hb_clean = heartbeat_str.replace("Z", "+00:00")
            dt = datetime.datetime.fromisoformat(hb_clean)
            if dt.tzinfo is None:
                print(f"Gate 3 Failed: Worker '{wid}' timestamp is timezone-naive", file=sys.stderr)
                sys.exit(12)
            age = (now - dt).total_seconds()
            if age < -5.0:
                print(f"Gate 3 Failed: Worker '{wid}' heartbeat is in the future by {-age:.1f}s", file=sys.stderr)
                sys.exit(12)
            if age > 30.0:
                print(f"Gate 3 Failed: Worker '{wid}' heartbeat is stale ({age:.1f}s old, max 30.0s)", file=sys.stderr)
                sys.exit(12)
        except ValueError as ve:
            print(f"Gate 3 Failed: Worker '{wid}' timestamp malformed: {ve}", file=sys.stderr)
            sys.exit(12)

    if actual_ids != EXPECTED_WORKER_IDS:
        print(f"Gate 3 Failed: Worker set mismatch. Expected: {sorted(list(EXPECTED_WORKER_IDS))}, Got: {sorted(list(actual_ids))}", file=sys.stderr)
        sys.exit(12)

    print("Gate 3 Passed: Exactly 3 workers online with valid canonical UUID incarnations and fresh heartbeats (<30s).")
    return True


def run_gate_4_loki(release_id, start_epoch, loki_url="http://localhost:3100", custom_url=None, ca_cert=None):
    if custom_url:
        url = custom_url
    else:
        query = urllib.parse.quote(f'{{container="openautomate-control-plane"}} |= "{release_id}"')
        start_ns = int((float(start_epoch) - 30.0) * 1e9)
        now_ns = int((time.time() + 10.0) * 1e9)
        url = f"{loki_url}/loki/api/v1/query_range?query={query}&start={start_ns}&end={now_ns}&limit=10"

    req = urllib.request.Request(url, headers={"User-Agent": "OpenAutomate-Acceptance/1.0"})

    try:
        with open_url(req, ca_cert=ca_cert, timeout=10) as res:
            if res.status != 200:
                print(f"Gate 4 Failed: Loki returned HTTP {res.status}", file=sys.stderr)
                sys.exit(13)
            raw = res.read().decode("utf-8")
            data = json.loads(raw)
            streams = data.get("data", {}).get("result", [])
            if not streams:
                print(f"Gate 4 Failed: No log lines found in Loki for release {release_id}", file=sys.stderr)
                sys.exit(13)

            matched_entry = None
            for s in streams:
                values = s.get("values", [])
                for v in values:
                    if len(v) >= 2 and release_id in v[1]:
                        matched_entry = v
                        break
                if matched_entry:
                    break

            if not matched_entry:
                print(f"Gate 4 Failed: No matching log line found for release {release_id}", file=sys.stderr)
                sys.exit(13)

            entry_ns = int(matched_entry[0])
            entry_sec = entry_ns / 1e9
            entry_text = matched_entry[1]

            now_sec = time.time()
            if entry_sec > now_sec + 5.0:
                print(f"Gate 4 Failed: Log entry has future timestamp ({entry_sec - now_sec:.1f}s)", file=sys.stderr)
                sys.exit(13)

            if entry_sec < float(start_epoch) - 60.0:
                print(f"Gate 4 Failed: Log entry predates deployment start ({entry_sec} < {start_epoch})", file=sys.stderr)
                sys.exit(13)

            if release_id not in entry_text:
                print(f"Gate 4 Failed: Log entry does not contain release ID '{release_id}'", file=sys.stderr)
                sys.exit(13)

            print(f"Gate 4 Passed: Loki live log ingestion verified for release {release_id}.")
            return True
    except Exception as e:
        if is_tls_error(e):
            print(f"Gate 4 TLS Error: {e}", file=sys.stderr)
            sys.exit(21)
        if is_auth_error(e):
            print(f"Gate 4 Authentication Error: {e}", file=sys.stderr)
            sys.exit(20)
        print(f"Gate 4 Exception: {e}", file=sys.stderr)
        sys.exit(13)


def run_gate_5_tempo(release_id, start_epoch, tempo_url="http://localhost:3200", custom_url=None, ca_cert=None):
    if custom_url:
        url = custom_url
    else:
        query_param = urllib.parse.quote(f'openautomate.release_id="{release_id}"')
        url = f"{tempo_url}/api/traces?tags={query_param}"

    req = urllib.request.Request(url, headers={"User-Agent": "OpenAutomate-Acceptance/1.0"})

    try:
        with open_url(req, ca_cert=ca_cert, timeout=10) as res:
            if res.status != 200:
                print(f"Gate 5 Failed: Tempo API returned HTTP {res.status}", file=sys.stderr)
                sys.exit(14)
            raw = res.read().decode("utf-8")
            data = json.loads(raw)
            traces = data.get("traces", [])
            if not traces:
                print(f"Gate 5 Failed: No traces found in Tempo for release {release_id}", file=sys.stderr)
                sys.exit(14)

            matched_trace = None
            for t in traces:
                span_sec = float(t.get("startTimeUnixNano", 0)) / 1e9
                if span_sec >= (float(start_epoch) - 60.0) and span_sec <= (time.time() + 5.0):
                    root_service = t.get("rootServiceName")
                    if root_service and root_service != "openautomate-control-plane":
                        continue
                    matched_trace = t
                    break

            if not matched_trace:
                print(f"Gate 5 Failed: Traces found but none within deployment window [{start_epoch}, now]", file=sys.stderr)
                sys.exit(14)

            print(f"Gate 5 Passed: Tempo trace '{matched_trace.get('traceID')}' verified for release {release_id}.")
            return True
    except Exception as e:
        if is_tls_error(e):
            print(f"Gate 5 TLS Error: {e}", file=sys.stderr)
            sys.exit(21)
        if is_auth_error(e):
            print(f"Gate 5 Authentication Error: {e}", file=sys.stderr)
            sys.exit(20)
        print(f"Gate 5 Exception: {e}", file=sys.stderr)
        sys.exit(14)


class CanonicalArgumentParser(argparse.ArgumentParser):
    """Enforces exit code 40 on command line syntax or parsing errors."""
    def error(self, message):
        print(f"CLI Configuration Error: {message}", file=sys.stderr)
        sys.exit(40)


def parse_args():
    p = CanonicalArgumentParser(description="OpenAutomate Phase 10 Telemetry Acceptance Engine")
    p.add_argument("--release-id", required=True, help="Canonical release identifier (release-YYYYMMDD-<sha>-b<num>)")
    p.add_argument("--start-epoch", type=float, default=None, help="Deployment start timestamp in epoch seconds")
    p.add_argument("--window-seconds", type=int, default=900, help="Acceptance time window in seconds")
    p.add_argument("--target-host", default="egov-oam.pune.cdac.in", help="Target host domain/address")
    p.add_argument("--host", default=None, help="Alias for --target-host")
    p.add_argument("--domain", default=None, help="Alias for --target-host")
    p.add_argument("--devadmin-token-file", default=None, help="Path to deployer PAT token file")
    p.add_argument("--token-file", default=None, help="Alias for --devadmin-token-file")
    p.add_argument("--ca-cert", default="/data/open-automate/nginx/certs/ca.crt", help="Path to internal root CA certificate")
    p.add_argument("--prom-url", default="http://localhost:9090", help="Prometheus base URL")
    p.add_argument("--loki-url", default="http://localhost:3100", help="Loki base URL")
    p.add_argument("--tempo-url", default="http://localhost:3200", help="Tempo base URL")
    p.add_argument("--control-plane-url", default=None, help="Override Control Plane health URL")
    p.add_argument("--workers-url", default=None, help="Override Worker Registry URL")
    p.add_argument("--loki-override-url", default=None, help="Override Loki query URL")
    p.add_argument("--tempo-override-url", default=None, help="Override Tempo query URL")
    p.add_argument("--timeout-gate1", type=int, default=90, help="Gate 1 timeout in seconds")

    args = p.parse_args()

    effective_host = args.target_host
    if args.domain:
        effective_host = args.domain
    elif args.host:
        effective_host = args.host
    args.target_host = effective_host

    effective_token = args.devadmin_token_file or args.token_file
    args.devadmin_token_file = effective_token

    # Enforce strict canonical release ID format
    if not args.release_id or not RELEASE_ID_REGEX.fullmatch(args.release_id.strip()):
        print(
            f"CLI Configuration Error: Invalid --release-id '{args.release_id}'. "
            "Expected canonical format 'release-YYYYMMDD-<sha>-b<num>'.",
            file=sys.stderr
        )
        sys.exit(40)
    args.release_id = args.release_id.strip()

    if args.window_seconds <= 0:
        print("CLI Configuration Error: window-seconds must be a positive integer", file=sys.stderr)
        sys.exit(40)

    if args.start_epoch is None:
        args.start_epoch = time.time() - float(args.window_seconds)
    elif args.start_epoch <= 0:
        print("CLI Configuration Error: start-epoch must be a positive number", file=sys.stderr)
        sys.exit(40)

    return args


def main():
    args = parse_args()

    print(f"[ACCEPTANCE] Starting acceptance verification for release: {args.release_id} (window: {args.window_seconds}s, start: {args.start_epoch})")

    # Gate 1: Control Plane Readiness
    run_gate_1_control_plane(
        args.target_host, args.target_host, args.ca_cert,
        timeout=args.timeout_gate1,
        custom_url=args.control_plane_url
    )

    # Gate 2: Prometheus Scrapes
    run_gate_2_prometheus(
        prom_url=args.prom_url,
        custom_url=None,
        ca_cert=args.ca_cert
    )

    # Gate 3: Worker Registry
    run_gate_3_workers(
        args.target_host, args.target_host, args.ca_cert,
        args.devadmin_token_file,
        custom_url=args.workers_url
    )

    # Gate 4: Loki Log Ingestion
    run_gate_4_loki(
        args.release_id, args.start_epoch,
        loki_url=args.loki_url,
        custom_url=args.loki_override_url,
        ca_cert=args.ca_cert
    )

    # Gate 5: Tempo Trace Retrieval
    run_gate_5_tempo(
        args.release_id, args.start_epoch,
        tempo_url=args.tempo_url,
        custom_url=args.tempo_override_url,
        ca_cert=args.ca_cert
    )

    print("[ACCEPTANCE] ALL FIVE TELEMETRY ACCEPTANCE GATES PASSED SUCCESSFULLY.")
    sys.exit(0)


if __name__ == "__main__":
    main()
