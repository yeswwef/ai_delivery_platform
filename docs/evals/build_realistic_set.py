import json, hashlib

SRC = r"D:\ai_delivery_platform\docs\evals\router-golden-50.json"
OUT = r"D:\ai_delivery_platform\docs\evals\router-realistic-300.json"
DEV = r"D:\ai_delivery_platform\docs\evals\router-dev-150.json"
TEST = r"D:\ai_delivery_platform\docs\evals\router-test-150.json"

prefixes = [
    "",
    "\u8bf7\u95ee\uff0c",
    "\u9ebb\u70e6\u95ee\u4e00\u4e0b\uff0c",
    "\u6211\u60f3\u54a8\u8be2\uff0c",
    "\u60f3\u95ee\u4e0b\uff0c",
    "\u54a8\u8be2\u4e00\u4e0b\uff0c",
]

base = json.load(open(SRC, encoding="utf-8"))
cases = []
for item in base:
    for p in prefixes:
        cases.append({
            "id": len(cases) + 1001,
            "baseId": item["id"],
            "question": p + item["question"],
            "expectedRoute": item["expectedRoute"],
            "expectedIntent": item.get("expectedIntent"),
            "source": "golden-50 + neutral-prefix-variant",
        })

dev, test = [], []
for c in cases:
    h = int(hashlib.md5(str(c["baseId"]).encode()).hexdigest(), 16)
    (dev if h % 2 == 0 else test).append(c)

json.dump(cases, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
json.dump(dev, open(DEV, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
json.dump(test, open(TEST, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
print("total", len(cases), "dev", len(dev), "test", len(test))
from collections import Counter
print(Counter(c["expectedRoute"] for c in cases))
