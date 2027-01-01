"""Run the pinned Aurora coordinator against the Heartbeat checkout."""
from pathlib import Path
import os
import sys

ROOT = Path(__file__).resolve().parents[1]
AURORA = ROOT / "vendor" / "aurora_compose"
sys.path.insert(0, str(AURORA / "scripts"))

import coord

# Hot Reload commands must use the same database as the sandbox proxy.
action = sys.argv[1] if len(sys.argv) > 1 else None
sandbox = action in {"ui-acquire", "ui-release", "prepare-hot"} or (
    action == "gradle" and any(task in {"runAurora", ":runAurora"} for task in sys.argv[2:])
)
if not sandbox:
    # Bind before coord_mail and setup_coord import these paths.
    coord.ROOT = ROOT
    coord.STATE = ROOT / ".gradle" / "aurora-coord"

# Agent Mail needs writable SQLite staging space in sandboxed sessions.
if action in {"setup", "hook"}:
    staging = coord.STATE / "tmp"
    staging.mkdir(parents=True, exist_ok=True)
    os.environ.update(TMP=str(staging), TEMP=str(staging), TMPDIR=str(staging))


def setup():
    import subprocess
    import tomllib
    import docktor
    import setup_coord

    config = ROOT / ".codex" / "config.toml"
    subprocess.run(["git", "check-ignore", "-q", ".codex/config.toml"], cwd=ROOT, check=True)
    lib = Path.home() / ".local/share/compose-render" / docktor.DIST / "lib"
    if not (lib / f"{docktor.DIST}.jar").exists():
        docktor.install_preview(lib.parent)
    config.parent.mkdir(exist_ok=True)
    original = config.read_bytes() if config.exists() else b""
    servers = tomllib.loads(original.decode("utf-8-sig")).get("mcp_servers", {})
    sdk = docktor.find_sdk()
    if docktor.HOT not in servers:
        # Only the Aurora sandbox provides :desktopApp:hotMcpServer.
        with config.open("r+b" if config.exists() else "x+b") as out:
            if out.read() != original:
                raise ValueError("Configuration changed during setup")
            out.write(("\n" + docktor.hot_server(AURORA, sdk, os.name == "nt") + "\n").encode())
    docktor.add_servers(config, ROOT, sdk, lib, 64342)
    setup_coord.setup(None)


if __name__ == "__main__":
    if sys.argv[1:] == ["setup"]:
        setup()
    else:
        sys.exit(coord.main())
