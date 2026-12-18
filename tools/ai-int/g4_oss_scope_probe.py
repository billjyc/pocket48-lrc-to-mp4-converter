#!/usr/bin/env python3
"""Non-destructive OSS permission-scope probe for AI-INT (#50). Prints results only.

Usage (backend venv, so oss2 is available):
  python tools/ai-int/g4_oss_scope_probe.py <env-file>

The env file must define ALIYUN_ACCESS_KEY_ID, ALIYUN_ACCESS_KEY_SECRET, ALIYUN_OSS_ENDPOINT,
ALIYUN_OSS_BUCKET and MOBILE_OSS_REGION. Nothing is written, read or deleted: every object
operation is a HEAD of a random key that does not exist, so a 404 means "GetObject is allowed
here" and a 403 means "denied". PutObject and DeleteObject scope cannot be probed without writing
or deleting, so they are verified from the RAM policy document instead. Bucket-level calls (list, ACL, info) are made with max_keys=1 under the
mobile prefix only. Also calls STS GetCallerIdentity to show whether the key is a RAM identity.
No key, secret, signature, account id or object name is printed.
"""
from __future__ import annotations

import base64
import datetime
import hashlib
import hmac
import json
import sys
import urllib.parse
import urllib.request
import uuid

import oss2

MOBILE = "mobile/v1/audio/"
OTHER = ("pocket48-summarizer/", "pocket48-clips/", "")


def parse(path):
    out = {}
    for line in open(path, encoding="utf-8"):
        if "=" in line and not line.startswith("#"):
            k, _, v = line.rstrip("\n").partition("=")
            out[k.strip()] = v.strip().strip('"').strip("'")
    return out


def status(fn):
    try:
        fn()
        return "allowed(200)"
    except oss2.exceptions.NoSuchKey:
        return "allowed(404-no-such-key)"
    except oss2.exceptions.OssError as exc:
        return f"{'denied' if exc.status == 403 else 'error'}({exc.status} {exc.code})"


def caller_identity(ak, sk):
    params = {
        "Action": "GetCallerIdentity",
        "Version": "2015-04-01",
        "Format": "JSON",
        "AccessKeyId": ak,
        "SignatureMethod": "HMAC-SHA1",
        "SignatureVersion": "1.0",
        "SignatureNonce": uuid.uuid4().hex,
        "Timestamp": datetime.datetime.now(datetime.UTC).strftime("%Y-%m-%dT%H:%M:%SZ"),
    }
    q = lambda s: urllib.parse.quote(str(s), safe="-_.~")
    canonical = "&".join(f"{q(k)}={q(v)}" for k, v in sorted(params.items()))
    to_sign = "GET&%2F&" + q(canonical)
    sig = base64.b64encode(hmac.new((sk + "&").encode(), to_sign.encode(), hashlib.sha1).digest()).decode()
    url = "https://sts.aliyuncs.com/?" + canonical + "&Signature=" + q(sig)
    try:
        with urllib.request.urlopen(url, timeout=20) as r:
            data = json.loads(r.read())
    except urllib.error.HTTPError as exc:
        return {"error": exc.code}
    identity_type = data.get("IdentityType")
    arn = data.get("Arn", "")
    return {
        "identity_type": identity_type,
        "is_root_account": identity_type == "Account" or arn.endswith(":root"),
        "is_ram_user": identity_type == "RAMUser",
    }


def main() -> int:
    env = parse(sys.argv[1])
    ak, sk = env["ALIYUN_ACCESS_KEY_ID"], env["ALIYUN_ACCESS_KEY_SECRET"]
    bucket = oss2.Bucket(
        oss2.AuthV4(ak, sk), env["ALIYUN_OSS_ENDPOINT"], env["ALIYUN_OSS_BUCKET"],
        region=env["MOBILE_OSS_REGION"], connect_timeout=10,
    )
    probe = "__ai_int_scope_probe_" + uuid.uuid4().hex
    result = {"caller": caller_identity(ak, sk), "object_head": {}}
    for prefix in (MOBILE, *OTHER):
        key = prefix + probe
        label = prefix or "<bucket root>"
        result["object_head"][label] = status(lambda: bucket.head_object(key))
    result["list_mobile_prefix_max1"] = status(
        lambda: bucket.list_objects_v2(prefix=MOBILE, max_keys=1)
    )
    result["get_bucket_acl"] = status(bucket.get_bucket_acl)
    result["get_bucket_info"] = status(bucket.get_bucket_info)
    print(json.dumps(result, ensure_ascii=False, indent=1))
    return 0


if __name__ == "__main__":
    sys.exit(main())
