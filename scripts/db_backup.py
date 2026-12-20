#!/usr/bin/env python3
"""Backup and restore the Oracle SEARCH schema using Data Pump (expdp/impdp)."""
import datetime
import pathlib
import subprocess
import sys

CONTAINER = "docker-oracle-1"
HOST_BACKUP_DIR = pathlib.Path.home() / "search-engine" / "backups"
CONTAINER_DP_DIR = "/tmp/dpdump"


def run(cmd, input_text=None):
    r = subprocess.run(cmd, input=input_text, text=True)
    if r.returncode != 0:
        sys.exit(r.returncode)


def ensure_dp_dir():
    run(["docker", "exec", CONTAINER, "mkdir", "-p", CONTAINER_DP_DIR])
    sql = f"""WHENEVER SQLERROR EXIT SQL.SQLCODE
ALTER SESSION SET CONTAINER = XEPDB1;
CREATE OR REPLACE DIRECTORY BACKUP_DIR AS '{CONTAINER_DP_DIR}';
GRANT READ, WRITE ON DIRECTORY BACKUP_DIR TO search;
EXIT;
"""
    run(["docker", "exec", "-i", CONTAINER, "sqlplus", "-s", "/ as sysdba"], input_text=sql)


def backup():
    HOST_BACKUP_DIR.mkdir(parents=True, exist_ok=True)
    ensure_dp_dir()
    ts = datetime.datetime.now().strftime("%Y%m%d_%H%M%S")
    dmp = f"search_{ts}.dmp"
    log = f"search_{ts}.log"
    print(f"Exporting SEARCH schema to {dmp}...")
    run([
        "docker", "exec", CONTAINER,
        "expdp", "search/search123@localhost:1521/XEPDB1",
        "schemas=SEARCH", "directory=BACKUP_DIR",
        f"dumpfile={dmp}", f"logfile={log}", "reuse_dumpfiles=y"
    ])
    dest = HOST_BACKUP_DIR / dmp
    run(["docker", "cp", f"{CONTAINER}:{CONTAINER_DP_DIR}/{dmp}", str(dest)])
    size_mb = dest.stat().st_size / (1024 * 1024)
    print(f"OK: Backup saved to {dest} ({size_mb:.2f} MB)")


def restore(dump_path_str: str):
    dump_path = pathlib.Path(dump_path_str).expanduser().resolve()
    if not dump_path.exists():
        print(f"File not found: {dump_path}")
        sys.exit(1)
    ensure_dp_dir()
    dmp = dump_path.name
    print(f"Copying {dump_path} into {CONTAINER}...")
    run(["docker", "cp", str(dump_path), f"{CONTAINER}:{CONTAINER_DP_DIR}/{dmp}"])
    print(f"Restoring SEARCH schema from {dmp} (TABLE_EXISTS_ACTION=REPLACE)...")
    run([
        "docker", "exec", CONTAINER,
        "impdp", "search/search123@localhost:1521/XEPDB1",
        "schemas=SEARCH", "directory=BACKUP_DIR",
        f"dumpfile={dmp}", f"logfile=restore_{dmp}.log",
        "table_exists_action=replace"
    ])
    print("OK: Restore completed.")


if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] not in ("backup", "restore"):
        print("Usage: python3 scripts/db_backup.py backup | restore <path-to-dmp>")
        sys.exit(1)
    if sys.argv[1] == "backup":
        backup()
    else:
        if len(sys.argv) < 3:
            print("Provide path to .dmp file.")
            sys.exit(1)
        restore(sys.argv[2])
