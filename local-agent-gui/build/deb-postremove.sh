#!/bin/bash
set -e

# Ensure no orphaned daemon processes remain after package removal
pkill -f "openautomate-local-agent" >/dev/null 2>&1 || true
pkill -f "OpenAutomate Local Agent" >/dev/null 2>&1 || true

exit 0
