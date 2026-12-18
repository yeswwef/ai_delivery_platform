import json, sys, time
import pymysql, requests

BASE = "http://127.0.0.1:8080"
SRC = sys.argv[1]
OUT = sys.argv[2]

token = requests.post(BASE + "/user/user/login/password", json={"username": "demo", "password": "123456"}, timeout=15).json()["data"]["token"]
headers = {"authentication": token}
conn = pymysql.connect(autocommit=True, host="192.168.40.133", port=3306, user="root", password="1234", database="sky_take_out", charset="utf8mb4")
cur = conn.cursor()
cases = json.load(open(SRC, encoding="utf-8"))
results = []
for index, case in enumerate(cases, 1):
    started = time.time()
    response = requests.post(BASE + "/user/ai/chat", headers=headers, json={"message": case["question"], "storeId": case.get("storeId", 1)}, timeout=90)
    elapsed = int((time.time() - started) * 1000)
    data = response.json().get("data") or {}
    route = confidence = handler = reason = None
    if data.get("runId") is not None:
        cur.execute("select route, route_confidence, handler, route_reason from ai_run where id=%s", (data["runId"],))
        row = cur.fetchone()
        if row:
            route, confidence, handler, reason = row
    expected = case.get("expectedRoute")
    results.append({
        "id": case.get("id"), "baseId": case.get("baseId"), "message": case["question"],
        "expectedRoute": expected, "actualRoute": route, "routeMatches": route == expected,
        "expectedIntent": case.get("expectedIntent"), "actualIntent": data.get("intent"),
        "confidence": float(confidence) if confidence is not None else None,
        "handler": handler, "reason": reason, "latencyMs": elapsed, "status": response.status_code,
    })
    print(index, case.get("id"), expected, route, elapsed, flush=True)

matched = sum(1 for r in results if r["routeMatches"])
latencies = sorted(r["latencyMs"] for r in results)
p95 = latencies[min(len(latencies) - 1, int(len(latencies) * 0.95))]
summary = {"total": len(results), "routeMatched": matched, "routeAccuracy": round(matched / len(results) * 100, 2),
           "avgLatencyMs": round(sum(latencies) / len(latencies)), "p95LatencyMs": p95,
           "maxLatencyMs": max(latencies), "generatedAt": time.strftime("%Y-%m-%d %H:%M:%S")}
json.dump({"summary": summary, "results": results}, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
print(json.dumps(summary, ensure_ascii=False))
