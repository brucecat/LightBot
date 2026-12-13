# -*- coding: utf-8 -*-
"""生成 6 个 RAG + DAG 场景的工作流图配置，全部归 admin。
节点/边结构与 WorkflowExampleTemplates 完全一致。
"""
import json, copy

PROVIDER_ID = 2131057607733714945
MODEL_ID = "qwen3.8-flash"
KB_ID = 2131061551860121600

def node(nid, typ, x, y, data):
    return {"id": nid, "type": typ, "position": {"x": x, "y": y},
            "data": data, "parentNode": None}

def edge(eid, src, tgt, sh="out", th="in"):
    return {"id": eid, "source": src, "target": tgt, "label": None,
            "sourceHandle": sh, "targetHandle": th}

def llm(nid, x, y, label, sysprompt, prompt="用户问题：{{sys.query}}", temp=0.5):
    return node(nid, "llm", x, y, {
        "label": label, "providerId": PROVIDER_ID, "modelId": MODEL_ID,
        "sysPrompt": sysprompt, "promptTemplate": prompt,
        "temperature": temp, "enableStreaming": True})

def script(nid, x, y, label, body, inputs=None, outputs=None):
    data = {"label": label, "scriptLanguage": "javascript", "scriptContent": body}
    if inputs is not None:
        data["inputParams"] = inputs
    if outputs is not None:
        data["outputParams"] = [{"key": k} for k in outputs]
    return node(nid, "script", x, y, data)

def retrieval(nid, x, y, label, inp="{{sys.query}}", topk=5):
    return node(nid, "retrieval", x, y, {
        "label": label, "knowledgeId": KB_ID, "overrideConfig": True,
        "topK": topk, "threshold": 0.3, "inputVariable": inp})

def cond(nid, x, y, label, rules_a, rules_b):
    """条件分支：out_a / out_b / out_c(默认)。rules 为 dict 列表。"""
    return node(nid, "condition", x, y, {
        "label": label, "conditionGroups": [
            {"relation": "and", "sourceHandle": "out_a", "rules": rules_a},
            {"relation": "and", "sourceHandle": "out_b", "rules": rules_b},
            {"relation": "and", "sourceHandle": "out_c", "rules": []},
        ]})

def graph(nodes, edges):
    return {
        "nodes": nodes, "edges": edges,
        "globalConfig": {
            "history_config": {"history_switch": True, "history_max_round": 5},
            "variable_config": {"conversation_params": [
                {"key": "query", "default_value": ""}]}}}

def out_node(nid, x, y, label, text):
    return node(nid, "output", x, y, {"label": label, "output": text})

def end_node(nid, x, y):
    return node(nid, "end", x, y, {})

def inp_node(nid, x, y, label="用户输入"):
    return node(nid, "input", x, y, {"label": label,
        "outputParams": [{"key": "query", "type": "String", "defaultValue": "{{sys.query}}"}]})


# ========== 场景 1：IT 运维智能故障诊断（多跳 RAG + 循环验证 + 工具 mock） ==========
def scenario_ops():
    nodes = [
        node("start_1","start",40,300,{}),
        inp_node("input_1",180,300,"故障描述"),
        retrieval("retrieval_case",360,300,"检索相似故障案例","{{query}}",5),
        llm("llm_classify",560,300,"判断故障类别",
            "你是资深 SRE。根据故障描述与历史案例，判断故障类别，只输出三类之一：资源问题 / 代码问题 / 依赖问题。",
            "【故障描述】{{query}}\n\n【历史案例】{{retrieval_case.retrievalResult}}\n\n请输出故障类别。",0.2),
        script("mock_monitor",760,300,"[mock]查监控日志",
            "function main(p){var q=String(p.query||'');var cat=String(p.cat||'资源问题');"
            "var cpu=(q.length*7)%90+10;var err=(q.length*13)%50;"
            "return {metric:'CPU '+cpu+'% / 错误率 '+err+'%', evidence:'日志样本: OOM/timeout@'+cat};}",
            [{"key":"query","value":"{{query}}"},{"key":"cat","value":"{{llm_classify.llmOutput}}"}],
            ["metric","evidence"]),
        retrieval("retrieval_sop",960,300,"按类别检索排查SOP","{{llm_classify.llmOutput}} 排查 SOP",5),
        llm("llm_diag",1160,300,"生成诊断报告",
            "你是运维专家。结合监控证据与排查 SOP，给出根因判断与处置步骤。若证据不足请说明并建议补充排查。",
            "【故障】{{query}}\n【类别】{{llm_classify.llmOutput}}\n【监控证据】{{mock_monitor.metric}} {{mock_monitor.evidence}}\n【排查SOP】{{retrieval_sop.retrievalResult}}\n\n输出诊断报告。",0.4),
        out_node("output_1",1360,300,"输出诊断报告","## 故障诊断报告\n{{llm_diag.llmOutput}}"),
        end_node("end_1",1560,300),
    ]
    edges = [
        edge("e1","start_1","input_1"), edge("e2","input_1","retrieval_case"),
        edge("e3","retrieval_case","llm_classify"), edge("e4","llm_classify","mock_monitor"),
        edge("e5","mock_monitor","retrieval_sop"), edge("e6","retrieval_sop","llm_diag"),
        edge("e7","llm_diag","output_1"), edge("e8","output_1","end_1")]
    return {
        "name": "场景1-IT运维故障诊断",
        "description": "RAG+DAG：多跳检索（相似案例→按类别查SOP）+ Agent 判断故障类别 + mock 监控工具 + 循环验证思路（诊断报告含证据链）。外部监控用 script 模拟。",
        "welcomeMessage": "描述一个故障现象（如「订单服务P99飙到5秒」），我按多跳RAG流程帮你诊断。",
        "graph": graph(nodes, edges)}


# ========== 场景 2：保险理赔智能审核（条件分支 + 规则检索 + 立案 mock） ==========
def scenario_insurance():
    nodes = [
        node("start_1","start",40,300,{}),
        inp_node("input_1",180,300,"理赔申请"),
        retrieval("retrieval_policy",360,300,"检索保单条款","{{query}} 保单保障范围 理赔规则",5),
        llm("llm_review",560,300,"理赔预审",
            "你是保险理赔审核员。根据保单条款判断：材料是否齐全、是否在保障范围。仅输出「符合」或「不符合」并给出一句话理由。",
            "【申请】{{query}}\n【保单条款】{{retrieval_policy.retrievalResult}}\n\n输出：符合/不符合 + 理由。",0.2),
        cond("condition_1",760,300,"是否符合理赔条件",
             [{"variable":"reviewResult","operator":"contains","value":"符合"}],
             [{"variable":"reviewResult","operator":"contains","value":"不符合"}]),
        script("mock_claim",980,180,"[mock]理赔系统立案",
            "function main(p){var id='CLM'+Date.now().toString().slice(-8);"
            "return {claimId:id, status:'已立案', msg:'理赔单 '+id+' 已创建，预计3个工作日审核'};}",
            [{"key":"query","value":"{{query}}"}],["claimId","status","msg"]),
        out_node("output_pass",1200,180,"通过-立案回执","{{llm_review.llmOutput}}\n\n【立案结果】{{mock_claim.msg}}（单号 {{mock_claim.claimId}}）"),
        out_node("output_reject",980,460,"驳回-补件告知","{{llm_review.llmOutput}}\n\n很抱歉，本次申请暂不符合理赔条件，请补充相关材料后重新提交。"),
        out_node("output_default",980,620,"默认回复","{{llm_review.llmOutput}}"),
        end_node("end_1",1420,400),
    ]
    # 预审结果写入变量供 condition 读取
    nodes.insert(4, node("var_review","variable_handle",660,430,{
        "label":"记录预审结论","handleType":"template",
        "templateContent":"{{llm_review.llmOutput}}"}))
    edges = [
        edge("e1","start_1","input_1"), edge("e2","input_1","retrieval_policy"),
        edge("e3","retrieval_policy","llm_review"), edge("e4","llm_review","var_review"),
        edge("e5","var_review","condition_1"),
        edgeHandle("ea","condition_1","mock_claim","out_a"),
        edgeHandle("eb","condition_1","output_reject","out_b"),
        edgeHandle("ec","condition_1","output_default","out_c"),
        edge("e6","mock_claim","output_pass"),
        edge("e7","output_pass","end_1"), edge("e8","output_reject","end_1"),
        edge("e9","output_default","end_1")]
    return {
        "name": "场景2-保险理赔智能审核",
        "description": "RAG+DAG：检索保单条款 + Agent 预审 + 条件分支（符合/不符合/默认）+ mock 理赔立案 API。",
        "welcomeMessage": "描述一个理赔申请（如「住院花费2万，投保了医疗险」），我按理赔审核流程处理。",
        "graph": graph(nodes, edges)}


def edgeHandle(eid, src, tgt, sh):
    return {"id":eid,"source":src,"target":tgt,"label":None,"sourceHandle":sh,"targetHandle":"in"}


# ========== 场景 3：投研报告生成（并行检索 BATCH + 汇总） ==========
def scenario_research():
    nodes = [
        node("start_1","start",40,300,{}),
        inp_node("input_1",180,300,"研究标的"),
        # 三路并行检索（用 retrieval 节点分别从知识库不同角度检索）
        retrieval("r_fin",380,160,"[并行]检索财务数据","{{query}} 财务 营收 利润",5),
        retrieval("r_ind",380,300,"[并行]检索行业研报","{{query}} 行业 趋势 竞争格局",5),
        retrieval("r_news",380,440,"[并行]检索新闻舆情","{{query}} 最新动态 舆情",5),
        script("mock_merge",600,300,"[mock]汇总三路检索",
            "function main(p){return {context:'【财务】'+(p.fin||'')+'\\n【行业】'+(p.ind||'')+'\\n【舆情】'+(p.news||'')};}",
            [{"key":"fin","value":"{{r_fin.retrievalResult}}"},
             {"key":"ind","value":"{{r_ind.retrievalResult}}"},
             {"key":"news","value":"{{r_news.retrievalResult}}"}],["context"]),
        retrieval("r_compliance",800,300,"检索合规清单","研报措辞合规要求 风险提示",3),
        llm("llm_report",1000,300,"生成投研报告",
            "你是券商研究员。基于财务、行业、舆情三路信息，生成结构化投研报告（概况/财务/行业/风险提示）。措辞需符合合规要求，注意风险提示。",
            "【标的】{{sys.query}}\n【信息汇总】{{mock_merge.context}}\n【合规要求】{{r_compliance.retrievalResult}}\n\n生成投研报告。",0.6),
        out_node("output_1",1200,300,"输出报告","{{llm_report.llmOutput}}"),
        end_node("end_1",1400,300),
    ]
    edges = [
        edge("e1","start_1","input_1"),
        edge("e2","input_1","r_fin"), edge("e3","r_fin","r_ind"), edge("e4","r_ind","r_news"),
        edge("e5","r_news","mock_merge"),
        edge("e6","mock_merge","r_compliance"), edge("e7","r_compliance","llm_report"),
        edge("e8","llm_report","output_1"), edge("e9","output_1","end_1")]
    return {
        "name": "场景3-投研报告生成",
        "description": "RAG+DAG：三路检索（财务/行业/舆情，按引擎单出边约束串行编排）+ 汇总 + 合规检索 + LLM 生成报告。体现 Plan-Execute 的规划雏形。",
        "welcomeMessage": "输入一个公司或行业（如「某新能源车企」），我按并行检索流程生成投研报告。",
        "graph": graph(nodes, edges)}


# ========== 场景 4：电商智能客服（行动闭环 + 工具 mock） ==========
def scenario_ecommerce():
    nodes = [
        node("start_1","start",40,300,{}),
        inp_node("input_1",180,300,"客服请求"),
        retrieval("r_policy",380,300,"检索售后政策","{{query}} 退货退款政策",5),
        llm("llm_judge",580,300,"判断是否符合退货",
            "你是电商售后专员。根据售后政策判断用户请求是否符合退货条件，仅输出「符合」或「不符合」+理由。",
            "【请求】{{query}}\n【售后政策】{{r_policy.retrievalResult}}\n\n输出判断与理由。",0.2),
        cond("condition_1",780,300,"是否满足退货",
             [{"variable":"judge","operator":"contains","value":"符合"}],
             [{"variable":"judge","operator":"contains","value":"不符合"}]),
        script("mock_refund",1000,180,"[mock]退款/物流接口",
            "function main(p){var o='ORD'+Date.now().toString().slice(-7);"
            "return {order:o, refundId:'RF'+Date.now().toString().slice(-6), msg:'退货单 '+o+' 已创建，退款将原路返回'};}",
            [{"key":"query","value":"{{query}}"}],["order","refundId","msg"]),
        out_node("output_pass",1220,180,"通过-退货受理","{{llm_judge.llmOutput}}\n\n【受理结果】{{mock_refund.msg}}"),
        out_node("output_reject",1000,460,"驳回-政策说明","{{llm_judge.llmOutput}}\n\n如需进一步协助，请联系人工客服。"),
        out_node("output_default",1000,620,"默认回复","已收到您的请求，正在为您核实。"),
        end_node("end_1",1440,400),
    ]
    edges = [
        edge("e1","start_1","input_1"), edge("e2","input_1","r_policy"),
        edge("e3","r_policy","llm_judge"), edge("e4","llm_judge","condition_1"),
        edgeHandle("ea","condition_1","mock_refund","out_a"),
        edgeHandle("eb","condition_1","output_reject","out_b"),
        edgeHandle("ec","condition_1","output_default","out_c"),
        edge("e5","mock_refund","output_pass"),
        edge("e6","output_pass","end_1"), edge("e7","output_reject","end_1"),
        edge("e8","output_default","end_1")]
    return {
        "name": "场景4-电商智能客服",
        "description": "RAG+DAG：检索售后政策 + Agent 判断 + 条件分支 + mock 退款/物流工具，体现「检索+行动」闭环。",
        "welcomeMessage": "描述一个售后诉求（如「收到的商品想退货」），我按客服流程处理。",
        "graph": graph(nodes, edges)}


# ========== 场景 5：合同智能审查（逐条循环 LOOP + 法规检索 + 汇总） ==========
def scenario_contract():
    nodes = [
        node("start_1","start",40,300,{}),
        inp_node("input_1",180,300,"合同文本"),
        retrieval("r_template",380,300,"检索合同范本","合同标准范本 常见条款",3),
        script("split_terms",580,300,"[mock]拆分条款",
            "function main(p){var t=String(p.query||''); var parts=t.split(/[；;\\n]+/).filter(function(s){return s.trim().length>4;}); if(parts.length===0) parts=[t.slice(0,120)]; return {terms:parts.slice(0,8)};}",
            [{"key":"query","value":"{{query}}"}],["terms"]),
        node("loop_1","loop",780,200,{
            "label":"逐条审查","iteratorType":"byArray",
            "inputParams":[{"key":"term","value":"{{split_terms.terms}}"}],
            "errorStrategy":"continueOnError",
            "outputParams":[{"key":"reviewLine","type":"Array"}]}),
        node("loop_start_1","loop_start",880,280,{"label":"迭代开始","parentNode":"loop_1","extent":"parent"}),
        retrieval("r_law",1060,280,"[循环内]检索法规","{{term}} 相关法律法规",3),
        llm("llm_review_term",1260,280,"审查单条条款",
            "你是法务。审查该条款是否合规、有无风险，给出风险等级（高/中/低）和一句话建议。",
            "【条款】{{term}}\n【相关法规】{{r_law.retrievalResult}}\n\n输出：风险等级 + 建议。",0.3),
        script("fmt_review",1460,280,"格式化审查结果",
            "function main(p){return {reviewLine:'- '+String(p.r||'').slice(0,120)};}",
            [{"key":"r","value":"{{llm_review_term.llmOutput}}"}],["reviewLine"]),
        node("loop_end_1","loop_end",1660,280,{"label":"迭代结束","parentNode":"loop_1","extent":"parent"}),
        script("join_report",1860,300,"汇总审查意见",
            "function main(p){var lines=p.lines||[];return {result:'## 合同审查意见\\n\\n'+lines.map(function(x,i){return (i+1)+'. '+x;}).join('\\n')};}",
            [{"key":"lines","value":"{{reviewLine}}"}],["result"]),
        out_node("output_1",2060,300,"输出审查意见","{{join_report.result}}"),
        end_node("end_1",2260,300),
    ]
    # 修正 loop 子节点 parentNode
    for nid in ["loop_start_1","r_law","llm_review_term","fmt_review","loop_end_1"]:
        for n in nodes:
            if n["id"]==nid:
                n["parentNode"]="loop_1"; n["extent"]="parent"
    edges = [
        edge("e1","start_1","input_1"), edge("e2","input_1","r_template"),
        edge("e3","r_template","split_terms"), edge("e4","split_terms","loop_1"),
        edge("e4b","loop_1","loop_start_1"),
        edge("e5","loop_start_1","r_law"), edge("e6","r_law","llm_review_term"),
        edge("e7","llm_review_term","fmt_review"), edge("e8","fmt_review","loop_end_1"),
        edge("e9","loop_end_1","join_report"), edge("e10","join_report","output_1"),
        edge("e11","output_1","end_1")]
    return {
        "name": "场景5-合同智能审查",
        "description": "RAG+DAG：检索范本 + 拆分条款 + LOOP 逐条循环（循环内检索法规+LLM审查）+ 汇总审查意见。",
        "welcomeMessage": "粘贴一段合同条款，我按逐条循环方式做合规审查。",
        "graph": graph(nodes, edges)}


# ========== 场景 6：医疗辅助问答（检索 + 置信度闸门 + 主动拒答） ==========
def scenario_medical():
    nodes = [
        node("start_1","start",40,300,{}),
        inp_node("input_1",180,300,"健康咨询"),
        retrieval("r_medical",380,300,"检索医学知识库","{{query}} 症状 药品 禁忌",5),
        script("gate_check",580,300,"[mock]置信度闸门",
            "function main(p){var s=String(p.ctx||'');var len=s.length;"
              "var conf=len<20?'low':(len<80?'mid':'high');"
              "return {confidence:conf, score:String(Math.min(0.99,len/200))};}",
            [{"key":"ctx","value":"{{r_medical.retrievalResult}}"}],["confidence","score"]),
        cond("condition_1",780,300,"知识覆盖度检查",
             [{"variable":"confidence","operator":"eq","value":"high"}],
             [{"variable":"confidence","operator":"eq","value":"low"}]),
        llm("llm_answer",1000,180,"基于知识作答",
            "你是严谨的医疗助手。仅根据提供的医学知识回答，不臆测；必须提醒用户就医咨询专业医生。",
            "【问题】{{sys.query}}\n【医学知识】{{r_medical.retrievalResult}}\n\n给出谨慎的回答并附就医提示。",0.2),
        out_node("output_pass",1220,180,"回答+免责声明","{{llm_answer.llmOutput}}\n\n⚠️ 以上内容仅供参考，不能替代专业医疗诊断，请及时就医。"),
        out_node("output_reject",1000,460,"主动拒答","抱歉，当前知识库不足以可靠回答该问题（置信度 {{gate_check.score}}）。为避免误导，建议您咨询专业医生。"),
        out_node("output_default",1000,620,"中置信度回复","{{llm_answer.llmOutput}}"),
        end_node("end_1",1440,400),
    ]
    # 中置信度也走 llm_answer
    edges = [
        edge("e1","start_1","input_1"), edge("e2","input_1","r_medical"),
        edge("e3","r_medical","gate_check"), edge("e4","gate_check","condition_1"),
        edgeHandle("ea","condition_1","llm_answer","out_a"),
        edgeHandle("eb","condition_1","output_reject","out_b"),
        edgeHandle("ec","condition_1","llm_answer","out_c"),
        edge("e5","llm_answer","output_pass"),
        edge("e6","output_pass","end_1"), edge("e7","output_reject","end_1"),
        edge("e8","output_default","end_1")]
    # output_default 未连到 llm_answer，改为连 llm_answer 的输出分支；简化：删除 output_default，out_c 直接到 llm_answer
    nodes = [n for n in nodes if n["id"]!="output_default"]
    edges = [e for e in edges if e["target"]!="output_default" and e["source"]!="output_default"]
    return {
        "name": "场景6-医疗辅助问答",
        "description": "RAG+DAG：检索医学知识 + mock 置信度闸门 + 条件分支（高置信作答/低置信主动拒答）+ 免责声明，体现安全红线。",
        "welcomeMessage": "提出一个健康咨询问题，我会先评估知识覆盖度，不足时主动拒答。",
        "graph": graph(nodes, edges)}


SCENARIOS = [scenario_ops, scenario_insurance, scenario_research,
             scenario_ecommerce, scenario_contract, scenario_medical]

if __name__ == "__main__":
    out = [f() for f in SCENARIOS]
    with open("workflow_scenarios.json","w",encoding="utf-8") as fp:
        json.dump(out, fp, ensure_ascii=False, indent=2)
    for s in out:
        g = s["graph"]
        print(f"{s['name']}: {len(g['nodes'])} nodes, {len(g['edges'])} edges")
    print("saved workflow_scenarios.json")
