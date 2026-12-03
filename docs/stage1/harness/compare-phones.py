"""Show that two USB-connected phones hold the same MRBEAN records. Read-only; prints no decrypted data.

Usage:  python compare-phones.py            (exactly two phones attached, debug harness installed)
Databases are copied into a temporary folder that is deleted on exit.
"""
import contextlib
import hashlib
import os
import sqlite3
import subprocess
import tempfile

PACKAGE = "org.mrbean.harness"
DB = "databases/phase2-lab-encrypted.sqlite"


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, check=False).stdout


def load(serial, folder):
    path = os.path.join(folder, serial + ".sqlite")
    for suffix in ("", "-journal", "-wal"):
        data = adb("-s", serial, "exec-out", "run-as", PACKAGE, "sh", "-c", f"cat {DB}{suffix} 2>/dev/null")
        if data:
            with open(path + suffix, "wb") as out:
                out.write(data)
    if not os.path.exists(path):
        raise SystemExit(f"No database on {serial}: is the harness installed and used?")
    with contextlib.closing(sqlite3.connect(path)) as db:
        rows = db.execute(
            "select r.id, r.kind, r.sequence, r.payload, r.signature, r.public_key, s.fingerprint "
            "from records r join streams s on r.stream_key = s.stream_key").fetchall()
    return {r[0]: dict(kind=r[1], seq=r[2], digest=hashlib.sha256(r[3] + r[4] + r[5]).hexdigest(), source=r[6])
            for r in rows}


def main():
    serials = [line.split()[0] for line in adb("devices").decode().splitlines()[1:] if line.endswith("device")]
    if len(serials) != 2:
        raise SystemExit(f"Connect exactly two phones (found {len(serials)}).")
    names = [adb("-s", s, "shell", "getprop", "ro.product.model").decode().strip() for s in serials]
    with tempfile.TemporaryDirectory() as folder:
        a, b = (load(s, folder) for s in serials)
    both = a.keys() & b.keys()
    same = sum(a[i]["digest"] == b[i]["digest"] for i in both)
    print(f"{names[0]}: {len(a)} records    {names[1]}: {len(b)} records")
    print(f"Same record ID on both: {len(both)}, of which byte-identical: {same}")
    print("\nSOS records (id, source phone key, sequence, present on)")
    everything = {**a, **b}
    for i in sorted((i for i, r in everything.items() if r["kind"] == "IMPORTANT"),
                    key=lambda i: (everything[i]["source"], everything[i]["seq"])):
        held = " + ".join(name for name, d in zip(names, (a, b)) if i in d)
        print(f"  {i[:12]}  {everything[i]['source'][:12]}  {everything[i]['seq']:>7}  {held}")
    print("\nNewest record per source phone key (sequence held by each phone)")
    for source in sorted({r["source"] for r in everything.values()}):
        newest = [max((r["seq"] for r in d.values() if r["source"] == source), default=None) for d in (a, b)]
        print(f"  {source[:12]}  {names[0]}={newest[0]}  {names[1]}={newest[1]}")


if __name__ == "__main__":
    main()
