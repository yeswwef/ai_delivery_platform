import json, time, requests

BASE = "http://127.0.0.1:8080"
TOKEN = requests.post(BASE + "/user/user/login/password",
                      json={"username": "demo", "password": "123456"}, timeout=10).json()["data"]["token"]
HEAD = {"authentication": TOKEN}

cases = json.load(open(r"D:\ai_delivery_platform\docs\evals\router-golden-50.json", encoding="utf-8"))
results = []
for c in cases:
    start = time.time()
    rec = {"id": c["id"], "question": c["question"],
           "expectedRoute": c["expectedRoute"], "expectedIntent": c["expectedIntent"]}
    try:
        r = requests.post(BASE + "/user/ai/chat", headers=HEAD,
                          json={"message": c["question"], "storeId": 1}, timeout=40)
        ms = int((time.time() - start) * 1000)
        rec["httpStatus"] = r.status_code
        rec["latencyMs"] = ms
        if r.ok:
            d = r.json().get("data") or {}
            rec["intent"] = d.get("intent")
            rec["aiIntent"] = d.get("aiIntent")
            rec["mode"] = d.get("mode")
            rec["runId"] = d.get("runId")
            rec["tools"] = [x.get("name") for x in (d.get("toolCalls") or [])]
            rec["answer"] = (d.get("answer") or "")[:160]
            rec["products"] = len(d.get("products") or [])
        else:
            rec["error"] = r.text[:200]
    except Exception as e:
        rec["httpStatus"] = 0
        rec["latencyMs"] = int((time.time() - start) * 1000)
        rec["error"] = str(e)[:200]
    results.append(rec)
    print(c["id"], c["question"], rec.get("intent"), rec.get("tools"), rec["latencyMs"], flush=True)

out = r"D:\ai_delivery_platform\docs\evals\router-baseline.json"
json.dump({"generatedAt": time.strftime("%Y-%m-%d %H:%M:%S"),
           "note": "Step 0 baseline: current AiServiceImpl behavior before Router",
           "results": results}, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
print("saved", out, "count", len(results))
