"""Use the sandbox's existing Hot Reload queue and window leases."""
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "vendor/aurora_compose/scripts"))
from coord_hot import relay

if __name__ == "__main__":
    relay(sys.argv[1:], sys.stdin.buffer, sys.stdout.buffer)
