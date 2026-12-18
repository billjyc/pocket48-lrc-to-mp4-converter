#!/usr/bin/env python3
"""Redact secrets from AI-INT logs. Reads stdin, writes stdout.

Removes bearer tokens, Authorization/Cookie headers, passwords, OSS signed-URL
parameters and generic signed-URL query strings, access-key style ids, and long
opaque token-like strings. Output is safe to attach to a device record.
"""
from __future__ import annotations

import re
import sys

PLACEHOLDER = "[REDACTED]"

_RULES: list[tuple[re.Pattern[str], str]] = [
    (re.compile(r"(?i)(authorization\s*[:=]\s*)(bearer\s+)?[^\s,;\"']+"), r"\1" + PLACEHOLDER),
    (re.compile(r"(?i)\b(bearer\s+)[A-Za-z0-9._~+/=-]{8,}"), r"\1" + PLACEHOLDER),
    (re.compile(r"(?i)((?:set-)?cookie\s*[:=]\s*)[^\r\n]+"), r"\1" + PLACEHOLDER),
    (
        re.compile(
            r"(?i)([\"']?(?:password|passwd|pwd|secret|access_?token|token|api_?key|"
            r"access_?key_?(?:id|secret))[\"']?\s*[:=]\s*[\"']?)[^\s,;&\"'}]+"
        ),
        r"\1" + PLACEHOLDER,
    ),
    (
        re.compile(
            r"(?i)([?&](?:Signature|OSSAccessKeyId|Expires|x-oss-[a-z-]+|security-token|"
            r"x-amz-[a-z-]+|token|sign|sig)=)[^&\s\"']+"
        ),
        r"\1" + PLACEHOLDER,
    ),
    # Anything that still looks like a signed URL: keep scheme and host, drop path and query.
    (
        re.compile(r"(https?://[^/\s\"'?]*aliyuncs\.com)[^\s\"']*", re.IGNORECASE),
        r"\1/" + PLACEHOLDER,
    ),
    (re.compile(r"\bLTAI[A-Za-z0-9]{12,}\b"), PLACEHOLDER),
    (re.compile(r"\bsk-[A-Za-z0-9]{16,}\b"), PLACEHOLDER),
    (re.compile(r"\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b"), PLACEHOLDER),
]


def redact(text: str) -> str:
    for pattern, replacement in _RULES:
        text = pattern.sub(replacement, text)
    return text


def main() -> int:
    for line in sys.stdin:
        sys.stdout.write(redact(line))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
