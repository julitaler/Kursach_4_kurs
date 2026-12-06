#!/usr/bin/env python3
"""Create a consistent SQLite backup using SQLite's online backup API."""
from __future__ import annotations

import argparse
import os
import sqlite3
from datetime import datetime, timedelta
from pathlib import Path


def main() -> int:
    parser = argparse.ArgumentParser(description="Резервная копия базы FitClub")
    parser.add_argument("--db", default="data/fitclub.db", help="Путь к SQLite-файлу")
    parser.add_argument("--output-dir", default="backups", help="Каталог резервных копий")
    parser.add_argument("--keep-days", type=int, default=30, help="Сколько дней хранить копии")
    args = parser.parse_args()

    source = Path(args.db).expanduser().resolve()
    if not source.is_file():
        parser.error(f"Файл базы не найден: {source}")
    if args.keep_days < 1:
        parser.error("--keep-days должен быть не меньше 1")

    output_dir = Path(args.output_dir).expanduser().resolve()
    output_dir.mkdir(parents=True, exist_ok=True)
    target = output_dir / f"fitclub-{datetime.now().strftime('%Y%m%d-%H%M%S')}.db"

    try:
        with sqlite3.connect(f"file:{source.as_posix()}?mode=ro", uri=True, timeout=30) as src:
            with sqlite3.connect(target, timeout=30) as dst:
                src.backup(dst)
                result = dst.execute("PRAGMA integrity_check").fetchone()
                if not result or result[0] != "ok":
                    raise RuntimeError(f"Проверка резервной копии не пройдена: {result}")
        os.chmod(target, 0o600)
    except Exception:
        target.unlink(missing_ok=True)
        raise

    cutoff = datetime.now() - timedelta(days=args.keep_days)
    removed = 0
    for old in output_dir.glob("fitclub-*.db"):
        try:
            if datetime.fromtimestamp(old.stat().st_mtime) < cutoff and old != target:
                old.unlink()
                removed += 1
        except OSError:
            pass

    print(f"Резервная копия создана: {target}")
    print(f"Старых копий удалено: {removed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
