#!/usr/bin/env python3
"""Install prepared server-side VIP phone files after a confirmed shutdown."""
import json
import os
from pathlib import Path
import stat
import subprocess
import sys
import tempfile


def replace(path, data, mode):
    fd, name = tempfile.mkstemp(prefix=".vip-phone-", dir=path.parent)
    try:
        with os.fdopen(fd, "wb") as out:
            out.write(data); out.flush(); os.fsync(out.fileno()); os.fchmod(out.fileno(), mode)
        os.replace(name, path)
    finally:
        if os.path.exists(name): os.unlink(name)


def main():
    root, stage = (Path(value).resolve(strict=True) for value in sys.argv[1:3])
    if subprocess.run(["tmux", "-S", "/tmp/tmux_shared", "has-session", "-t", "=bigmoncraft"],
                      stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode == 0:
        raise RuntimeError("O backend ainda está em execução")
    items = [(root / "mods/easyvip-fabric-1.6.1.jar", stage / "easyvip-antes.jar", stage / "easyvip-depois.jar"),
             (root / "config/bigminecraftaddons/phone.json", stage / "phone-antes.json", stage / "phone-depois-v2.json")]
    original = []
    for target, before, after in items:
        if target.is_symlink() or not target.is_file() or target.read_bytes() != before.read_bytes() or not after.is_file():
            raise ValueError("Arquivo mudou desde a preparação: " + str(target))
        original.append((target.read_bytes(), stat.S_IMODE(target.stat().st_mode)))
    try:
        for (target, _, after), (_, mode) in zip(items, original): replace(target, after.read_bytes(), mode)
    except BaseException:
        for (target, _, _), (contents, mode) in zip(items, original): replace(target, contents, mode)
        raise
    (stage / "installed.json").write_text(json.dumps({"files": [str(i[0].relative_to(root)) for i in items]}, indent=2) + "\n")
    print("Menu e ponte do celular atualizados; cópias anteriores preservadas.")


if __name__ == "__main__":
    os.umask(0o077)
    main()
