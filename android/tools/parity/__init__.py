"""Parity tooling: capability audit, golden captures, pixel comparison.

Modules:
- ``probe``   - what this machine has and which tracer the binary allows
- ``capture`` - named device screenshots plus provenance sidecars
- ``compare`` - exact per-pixel diff with a measured verdict
- ``scripts`` - parser for the shipped ``*.txt`` layout tables
"""

from __future__ import annotations

__all__ = ["capture", "compare", "probe", "scripts"]
