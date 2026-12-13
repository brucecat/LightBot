# -*- coding: utf-8 -*-
"""保存 6 个场景工作流草稿到已创建的 Agent（复用 created_agent_ids.json）。"""
import json, urllib.request, urllib.error

BASE = "http://localhost:8081"
TOKEN = json.load(open("admin_login.tmp.json", encoding="utf-8"))["data"]["token"]
HEADERS = {"Authorization": TOKEN, "Content-Type": "application/json"}

def api(method, path, body=None):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=HEADERS, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return json.loads(e.read().decode("utf-8"))

scenarios = json.load(open("workflow_scenarios.json", encoding="utf-8"))
created = json.load(open("created_agent_ids.json"))

for s, aid in zip(scenarios, created):
    payload = {
        "nodes": s["graph"]["nodes"],
        "edges": s["graph"]["edges"],
        "globalConfig": s["graph"]["globalConfig"],
    }
    # 1) 存草稿（跳过校验）
    dr = api("POST", f"/api/agents/{aid}/workflow/draft", payload)
    print(f"[DRAFT] {s['name']}: code={dr.get('code')} {dr.get('message')}")
    # 2) 尝试发布（校验严格，失败不影响草稿）
    pr = api("POST", f"/api/agents/{aid}/workflow/publish",
             {**payload, "publishDescription": "RAG+DAG 场景骨架"})
    ok = pr.get("code") == 200
    print(f"[PUBLISH] {s['name']}: {'OK' if ok else 'SKIP(' + str(pr.get('data'))[:120] + ')'}")
