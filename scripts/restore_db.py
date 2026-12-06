#!/usr/bin/env python3
"""Restore SQLite database from a verified FitClub backup."""
from __future__ import annotations

import argparse
import os
import sqlite3
from pathlib import Path


def integrity_check(path: Path) -> None:
    with sqlite3.connect(f"file:{path.as_posix()}?mode=ro", uri=True, timeout=30) as con:
        result = con.execute("PRAGMA integrity_check").fetchone()
        if not result or result[0] != "ok":
            raise RuntimeError(f"Резервная копия повреждена: {result}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Восстановление базы FitClub из резервной копии")
    parser.add_argument("backup", help="Путь к файлу резервной копии")
    parser.add_argument("--db", default="data/fitclub.db", help="Файл базы, который требуется восстановить")
    args = parser.parse_args()

    backup = Path(args.backup).expanduser().resolve()
    target = Path(args.db).expanduser().resolve()
    if not backup.is_file():
        parser.error(f"Файл резервной копии не найден: {backup}")
    if backup == target:
        parser.error("Путь резервной копии совпадает с целевой базой")

    integrity_check(backup)
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_name(target.name + ".restore-tmp")
    temporary.unlink(missing_ok=True)
    try:
        with sqlite3.connect(f"file:{backup.as_posix()}?mode=ro", uri=True, timeout=30) as src:
            with sqlite3.connect(temporary, timeout=30) as dst:
                src.backup(dst)
                dst.execute("PRAGMA integrity_check")
        integrity_check(temporary)
        # Восстановление производится после остановки приложения, чтобы не было открытых соединений.
        for suffix in ("-wal", "-shm"):
            Path(str(target) + suffix).unlink(missing_ok=True)
        os.replace(temporary, target)
        os.chmod(target, 0o600)
    except Exception:
        temporary.unlink(missing_ok=True)
        raise

    print(f"База восстановлена из копии: {backup} -> {target}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
