# OpenAutomate — Phase 11B Host node_exporter Installation Report

**Document ID**: `PHASE-11B-NODE-EXPORTER-INSTALLATION-REPORT`  
**Host Target**: `egov-oam.pune.cdac.in` (AlmaLinux 10.2 x86_64)  
**Binary Version**: Prometheus `node_exporter` v1.8.2 (`node_exporter-1.8.2.linux-amd64`)  
**Service Name**: `node_exporter.service`  
**Service User**: `node_exporter` (System account, `/sbin/nologin`)  
**Listen Endpoint**: `http://127.0.0.1:9100/metrics` and `http://172.25.0.1:9100/metrics` (Restricted binding: `--web.listen-address=127.0.0.1:9100 --web.listen-address=172.25.0.1:9100`)  
**Prometheus Job**: `openautomate-node-exporter` (targets: `["172.25.0.1:9100"]`)  
**Status**: INSTALLED, RESTRICTED BINDING APPLIED, ACTIVE & VERIFIED  
**Date**: 2026-11-16  

---

## 1. Installation Overview

To provide comprehensive host observability (CPU, memory, disk I/O, network throughput, and system load) without requiring Docker socket mounting or root privileges inside application containers, Prometheus `node_exporter` v1.8.2 was installed as a hardened systemd daemon directly on AlmaLinux 10.2.

To prevent unnecessary public or institutional exposure of host-level kernel and memory metrics, `node_exporter` is strictly bound to:
1. `127.0.0.1:9100` (host loopback for local metrics inspection and diagnostics)
2. `172.25.0.1:9100` (the Docker `telemetry-storage-net` bridge gateway IP, accessible only to containerized Prometheus)
It is explicitly prohibited from listening on `0.0.0.0:9100` or the physical interface `10.208.210.255`.

---

## 2. Configuration Details

### 2.1 System User and Binary Location
- **Binary Path**: `/usr/local/bin/node_exporter` (Permissions: `0755 root:root`)
- **System User**: `node_exporter` (System user, `UID 980` / `GID 980`, shell `/sbin/nologin`, no home directory access).
- **SELinux Context**: `unconfined_u:object_r:bin_t:s0` (Restored via `restorecon -v /usr/local/bin/node_exporter`).

### 2.2 Systemd Unit Definition (`/etc/systemd/system/node_exporter.service`)
```ini
[Unit]
Description=Prometheus Node Exporter
Documentation=https://github.com/prometheus/node_exporter
After=network-online.target docker.service
Wants=network-online.target docker.service

[Service]
Type=simple
User=node_exporter
Group=node_exporter
ExecStart=/usr/local/bin/node_exporter --web.listen-address=127.0.0.1:9100 --web.listen-address=172.25.0.1:9100
Restart=always
RestartSec=5s

# Process Sandboxing & Hardening
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true

[Install]
WantedBy=multi-user.target
```

---

## 3. SELinux Enforcement and Resolution

Because SELinux is set to `Enforcing` on the AlmaLinux 10 VM, moving the extracted binary from `/tmp` initially assigned the context `unconfined_u:object_r:user_tmp_t:s0`. Under systemd security policy, execution was rejected (`status=203/EXEC Permission denied`).

**Resolution**:
```bash
$ sudo restorecon -v /usr/local/bin/node_exporter
# Relabeled /usr/local/bin/node_exporter from user_tmp_t to bin_t
$ sudo systemctl daemon-reload
$ sudo systemctl restart node_exporter.service
```
This satisfied SELinux policy without requiring any relaxation or permissive mode switches.

---

## 4. Verification Evidence

### 4.1 Systemd Status & Autostart
```bash
$ sudo systemctl is-active node_exporter.service
active

$ sudo systemctl is-enabled node_exporter.service
enabled

$ sudo systemctl status node_exporter --no-pager
● node_exporter.service - Prometheus Node Exporter
     Loaded: loaded (/etc/systemd/system/node_exporter.service; enabled; preset: disabled)
     Active: active (running)
   Main PID: 2353493 (node_exporter)
      Tasks: 5 (limit: 100374)
     Memory: 5.2M
     CGroup: /system.slice/node_exporter.service
             └─2353493 /usr/local/bin/node_exporter --web.listen-address=127.0.0.1:9100 --web.listen-address=172.25.0.1:9100
```

### 4.2 Listening Sockets Verification (`ss -tulpn`)
```bash
$ sudo ss -tulpn | grep 9100
tcp   LISTEN 0      4096      172.25.0.1:9100      0.0.0.0:*    users:(("node_exporter",pid=2353493,fd=7))
tcp   LISTEN 0      4096       127.0.0.1:9100      0.0.0.0:*    users:(("node_exporter",pid=2353493,fd=3))
```

### 4.3 External Interface Exposure Test (Verified Blocked)
```bash
$ curl -m 2 http://10.208.210.255:9100/metrics
curl: (7) Failed to connect to 10.208.210.255 port 9100 after 0 ms: Could not connect to server
# Confirmed: Connection refused on external interface 10.208.210.255.
```

### 4.4 Metrics Verification
Sampling the local HTTP endpoint:
```bash
$ curl -fsS http://127.0.0.1:9100/metrics | grep -E '^node_memory_MemTotal_bytes|^node_cpu_seconds_total|^node_filesystem_avail_bytes' | head -n 5
node_cpu_seconds_total{cpu="0",mode="idle"} 1.69562062e+06
node_cpu_seconds_total{cpu="0",mode="iowait"} 90.52
node_cpu_seconds_total{cpu="0",mode="irq"} 678.87
node_cpu_seconds_total{cpu="0",mode="nice"} 17.71
node_cpu_seconds_total{cpu="0",mode="softirq"} 438.72
```

### 4.5 Prometheus Scrape Target Verification
The canonical Prometheus configuration (`docker/observability/prometheus/prometheus.yml`) targets the bridge gateway IP of `telemetry-storage-net`:
```yaml
  - job_name: "openautomate-node-exporter"
    metrics_path: "/metrics"
    static_configs:
      - targets: ["172.25.0.1:9100"]
        labels:
          instance: "host:9100"
```
Verification from Prometheus inside the Docker network:
```bash
$ sudo docker exec openautomate-prometheus wget -qO- http://localhost:9090/api/v1/targets | grep -B 2 -A 5 "openautomate-node-exporter"
{
  "discoveredLabels": { "__address__": "172.25.0.1:9100", "job": "openautomate-node-exporter" },
  "labels": { "instance": "host:9100", "job": "openautomate-node-exporter" },
  "scrapePool": "openautomate-node-exporter",
  "scrapeUrl": "http://172.25.0.1:9100/metrics",
  "health": "up"
}
```
Target health confirmed **`UP`**. Full host telemetry is actively ingested into Prometheus with zero external exposure.
