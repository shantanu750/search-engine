#!/usr/bin/env python3
"""Logs in as ADMIN_EMAIL / ADMIN_PASSWORD and prints a Bearer JWT token."""
import json, os, sys, urllib.request, urllib.error

BASE = os.environ.get("SEARCH_API_URL", "http://localhost:8082")
EMAIL = os.environ.get("ADMIN_EMAIL", "")
PASSWORD = os.environ.get("ADMIN_PASSWORD", "")

if not EMAIL or not PASSWORD:
    sys.stderr.write("Set ADMIN_EMAIL and ADMIN_PASSWORD environment variables first.\n")
    sys.exit(1)

payload = json.dumps({"email": EMAIL, "password": PASSWORD}).encode("utf-8")
req = urllib.request.Request(
    f"{BASE}/api/v1/auth/login",
    data=payload,
    headers={"Content-Type": "application/json"},
    method="POST",
)
try:
    with urllib.request.urlopen(req, timeout=10) as resp:
        data = json.loads(resp.read().decode("utf-8"))
        if data.get("role") != "ADMIN":
            sys.stderr.write(f"User {EMAIL} has role={data.get('role')}, not ADMIN.\n")
            sys.exit(1)
        print(data["token"])
except urllib.error.HTTPError as e:
    sys.stderr.write(f"Login failed ({e.code}): {e.read().decode('utf-8', 'ignore')}\n")
    sys.exit(1)
