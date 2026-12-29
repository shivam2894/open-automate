#!/bin/bash
set -e

# Stop any running OpenAutomate Local Agent GUI or Java daemon processes before removing package files
pkill -f "openautomate-local-agent-gui" >/dev/null 2>&1 || true
pkill -f "openautomate-local-agent" >/dev/null 2>&1 || true
pkill -f "OpenAutomate Local Agent" >/dev/null 2>&1 || true

exit 0
