import json, time, requests

BASE = "http://127.0.0.1:8080"
SRC = r"D:\ai_delivery_platform\docs\evals\router-realistic-300.json"
OUT = r"D:\ai_delivery_platform\docs\evals\router-tool-compare-50.json"

admin = requests.post(BASE + "/admin/employee/login", json={"username": "admin", "password": "123456"}, timeout=15).json()["data"]["token"]
headers = {"token": admin}

cases = [c for c in json.load(open(SRC, encoding="utf-8")) if c.get("expectedRoute") == "TOOL"][:50]
rows = []
for c in cases:
    started = time.time()
    r = requests.get(BASE + "/admin/router/classify", headers=headers,
                     params={"message": c["question"]}, timeout=60).json()
    d = r.get("data") or {}
    rows.append({
        "id": c.get("id"),
        "question": c["question"],
        "expectedRoute": "TOOL",
        "actualRoute": d.get("route"),
        "intent": d.get("intent"),
        "confidence": d.get("confidence"),
        "pass": d.get("route") == "TOOL",
        "latencyMs": int((time.time() - started) * 1000),
    })

matched = sum(1 for x in rows if x["pass"])
summary = {"total": len(rows), "matched": matched, "accuracy": round(matched / len(rows) * 100, 2),
           "avgLatencyMs": round(sum(x["latencyMs"] for x in rows) / len(rows))}
json.dump({"summary": summary, "results": rows}, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
print(json.dumps(summary, ensure_ascii=False))
for x in rows:
    if not x["pass"]:
        print(x["id"], x["actualRoute"], x["intent"], x["question"])
