#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 rag_kb 下的知识文档导入真香外卖 RAG 知识库。

用法：
    python import_to_db.py
    python import_to_db.py --base http://127.0.0.1:8080 --user admin --password 123456

依赖：requests
"""

import argparse
import json
import sys
from datetime import datetime
from pathlib import Path

import requests

BASE_DIR = Path(__file__).resolve().parent.parent
MANIFEST = BASE_DIR / "manifest.json"


def login(base: str, user: str, password: str) -> str:
    r = requests.post(
        f"{base}/admin/employee/login",
        json={"username": user, "password": password},
        timeout=15,
    )
    r.raise_for_status()
    body = r.json()
    if body.get("code") != 1:
        raise RuntimeError(f"管理员登录失败: {body}")
    return body["data"]["token"]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://127.0.0.1:8080")
    parser.add_argument("--user", default="admin")
    parser.add_argument("--password", default="123456")
    parser.add_argument("--keep-test-doc", action="store_true", help="保留已存在的 rag-test.md")
    args = parser.parse_args()

    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    token = login(args.base, args.user, args.password)
    headers = {"token": token}

    # 清理测试文档（如果存在）
    if not args.keep_test_doc:
        docs = requests.get(f"{args.base}/admin/rag/docs", headers=headers, timeout=15).json()
        for d in docs.get("data") or []:
            if (d.get("filename") or "").startswith("rag-test"):
                requests.delete(
                    f"{args.base}/admin/rag/docs/{d['id']}", headers=headers, timeout=15
                )
                print(f"deleted test doc: {d['id']} {d.get('filename')}")

    imported = []
    for doc in manifest["documents"]:
        path = BASE_DIR / doc["txt"]
        title = path.stem
        with path.open("rb") as f:
            files = {"file": (path.name, f, "text/plain; charset=utf-8")}
            r = requests.post(
                f"{args.base}/admin/rag/docs",
                headers=headers,
                files=files,
                data={"title": title},
                timeout=120,
            )
        body = r.json()
        if body.get("code") != 1:
            print(f"FAILED {doc['txt']}: {body}", file=sys.stderr)
            return 1
        imported.append({"txt": doc["txt"], "docId": body["data"]})
        print(f"imported {doc['txt']} -> docId={body['data']}")

    # 重建向量索引
    r = requests.post(f"{args.base}/admin/rag/rebuild", headers=headers, timeout=180)
    print("rebuild:", r.status_code, r.text[:300])

    stats = requests.get(f"{args.base}/admin/rag/stats", headers=headers, timeout=15).json()
    print("stats:", json.dumps(stats.get("data"), ensure_ascii=False))

    manifest["ingested"] = True
    manifest["ingested_at"] = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    manifest["imported_documents"] = imported
    MANIFEST.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(f"updated {MANIFEST}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
