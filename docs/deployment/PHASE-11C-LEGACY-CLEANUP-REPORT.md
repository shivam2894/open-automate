# OpenAutomate — Phase 11C Legacy Infrastructure Cleanup Report

**Document ID**: `PHASE-11C-LEGACY-CLEANUP-REPORT`  
**Host Target**: `egov-oam.pune.cdac.in` (AlmaLinux 10.2 x86_64)  
**Execution Identity**: User `egov` with passwordless `sudo`  
**Status**: COMPLETED & VERIFIED  
**Date**: 2026-11-16  

---

## 1. Executive Summary

In accordance with explicit user authorization in Phase 11B/11C ("Targeted Legacy Infrastructure Cleanup"), all obsolete legacy infrastructure components from prior iterations of OpenAutomate were safely and permanently decommissioned from `egov-oam.pune.cdac.in`.

OpenAutomate is under active development; the deployment target is a clean development VM, and legacy containers, databases, logs, war files, and temporary artifacts were confirmed disposable.

All operations were executed with strict isolation safeguards. Crucial host infrastructure and security services (`sentinelone.service`, `auditd.service`, `chronyd.service`, `sshd.service`, `docker.service`) remained fully operational and untouched throughout.

---

## 2. Pre-Cleanup Inventory

A complete pre-cleanup audit was captured prior to executing any destructive operations:

### 2.1 Legacy Docker Containers
| Container ID | Container Name | Image | Status | Associated Network |
| :--- | :--- | :--- | :--- | :--- |
| `d0cba54d70b4` | `openautomate-worker-webkit` | `openautomate-worker:0.1.0` | Up 9 days | `openautomate_openautomate-net` |
| `afda3c44bfe3` | `openautomate-worker-chromium` | `openautomate-worker:0.1.0` | Up 9 days | `openautomate_openautomate-net` |
| `4a30c2ccc4fa` | `openautomate-worker-firefox` | `openautomate-worker:0.1.0` | Up 9 days | `openautomate_openautomate-net` |
| `b21e6367fd87` | `openautomate-control-plane` | `openautomate-control-plane:0.1.0` | Up 9 days | `openautomate_openautomate-net` |
| `9ae7f57be715` | `gallant_perlman` | `3d0ced958f69` | Up 10 days | `openautomate_openautomate-net` |
| `81be36efc734` | `openautomate-postgres` | `postgres:16-alpine` | Up 10 days | `openautomate_openautomate-net` |

### 2.2 Host-Level Services and Daemons
- **PostgreSQL 18 Service**: `postgresql-18.service` active and running (PID `88978`), listening on `127.0.0.1:5432` / `[::1]:5432`, data dir `/var/lib/pgsql/18/data/` (66 MiB).
- **Tomcat Services**: `tomcat.service` inactive/stopped; `tomcat9.service` failed (`status=203/EXEC`).
- **Host Nginx Config**: `/etc/nginx/conf.d/openautomate.conf` reverse proxying port `8080` and `/var/www/openautomate/frontend`.
- **War Deployments**: `/var/lib/tomcat/webapps/ROOT.war` (253 MiB), `/var/lib/tomcat/webapps/ROOT/`.

### 2.3 Legacy Application Directory Structure (`/data/open-automate/`)
- `/data/open-automate/artifacts` (19 MiB)
- `/data/open-automate/data` (0 B)
- `/data/open-automate/downloads` (56 KiB)
- `/data/open-automate/logs` (41 MiB)
- `/data/open-automate/playwright-browsers` (2.4 GiB)
- `/data/open-automate/playwright-node` (19 MiB)
- `/data/open-automate/postgres` (66 MiB)
- `/data/open-automate/workspaces` (808 KiB)
- Total legacy disk utilization: ~2.6 GiB

---

## 3. Targeted Cleanup Execution Ledger

### Step 1: Docker Compose Teardown and Container Removal
```bash
$ sudo docker compose -f /opt/openautomate/docker-compose.yml down -v --remove-orphans
# Containers stopped and removed:
# - openautomate-worker-webkit
# - openautomate-worker-firefox
# - openautomate-worker-chromium
# - openautomate-control-plane
# - openautomate-postgres
# - network openautomate_openautomate-net

$ sudo docker rm -f gallant_perlman
# gallant_perlman removed

$ sudo docker network rm openautomate_openautomate-net
# openautomate_openautomate-net removed
```

### Step 2: Host PostgreSQL 18 Service Decommissioning
```bash
$ sudo systemctl stop postgresql-18
$ sudo systemctl disable postgresql-18
# Removed symlink /etc/systemd/system/multi-user.target.wants/postgresql-18.service

$ sudo rm -rf /var/lib/pgsql/18/data/
```

### Step 3: Legacy Tomcat and Host Nginx Deletion
```bash
$ sudo systemctl stop tomcat 2>/dev/null || true
$ sudo systemctl disable tomcat 2>/dev/null || true
$ sudo systemctl stop tomcat9 2>/dev/null || true
$ sudo systemctl disable tomcat9 2>/dev/null || true
$ sudo rm -f /etc/systemd/system/tomcat9.service
$ sudo rm -rf /etc/systemd/system/tomcat.service.d/
$ sudo systemctl daemon-reload

$ sudo rm -rf /var/lib/tomcat/webapps/ROOT /var/lib/tomcat/webapps/ROOT.war
$ sudo rm -rf /var/www/openautomate/frontend
$ sudo rm -f /etc/nginx/conf.d/openautomate.conf
```

### Step 4: Obsolete Application Directories Removal
```bash
$ sudo rm -rf /data/open-automate/{artifacts,data,downloads,logs,playwright-browsers,playwright-node,postgres,workspaces}
$ sudo rm -rf /opt/openautomate
```

---

## 4. Post-Cleanup Verification and Compliance

### 4.1 Application Port Verification (Pre-Deployment Cleanup State)
Command using exact word-boundary port matching (preventing `:80` from false-positive prefix matching `:8080`):
```bash
$ sudo ss -tulpn | grep -E ":(80|443|8080|5432|6379|6380|5672|9100)\b"
```
Result: **Zero listening processes.** All target application, database, and telemetry ports (`80`, `443`, `8080`, `5432`, `6379`, `6380`, `5672`, `9100`) were completely unallocated prior to canonical Docker Compose provisioning.

> [!NOTE]
> **Post-Deployment Port State**: After canonical Compose deployment (Phase 11E), only `openautomate-nginx` publishes ports `80` and `443` externally, while `node_exporter` is restricted to `127.0.0.1:9100` and `172.25.0.1:9100`. All backend datastore and messaging ports (`5432`, `6379`, `6380`, `5672`, `8080`) operate with zero published host ports, isolated within internal Docker bridge networks.

### 4.2 Container Inventory Verification
Command:
```bash
$ sudo docker ps -a
```
Result: **Zero containers running or stopped.**

### 4.3 Protected Host Services Verification
Command:
```bash
$ sudo systemctl is-active sentinelone auditd chronyd sshd docker
```
Result:
- `sentinelone.service`: **active**
- `auditd.service`: **active**
- `chronyd.service`: **active**
- `sshd.service`: **active**
- `docker.service`: **active**

### 4.4 Filesystem Space Recovery
Root filesystem `/` available space expanded from `196 GiB` to **`201 GiB`** (8% utilization on `/dev/sda4`).
Directory `/data/open-automate` is empty and ready for canonical directory provisioning.
