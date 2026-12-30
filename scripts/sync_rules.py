# -*- coding: utf-8 -*-
"""把 subconverter 自带的规则和模板转换成 App 内置资源。

用法：python scripts/sync_rules.py <subconverter 仓库目录>

产物（整体重新生成，不要手改）：
  app/src/main/assets/catalog.json   模板与规则集目录
  app/src/main/assets/rules/**.list  清洗后的规则，每行 "类型,值[,no-resolve]"
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets"

# mihomo 能识别的类型；USER-AGENT、URL-REGEX 等只有 Surge 系支持，直接丢弃
TYPES = {
    "DOMAIN", "DOMAIN-SUFFIX", "DOMAIN-KEYWORD", "IP-CIDR", "IP-CIDR6",
    "PROCESS-NAME", "GEOIP", "SRC-IP-CIDR", "SRC-PORT", "DST-PORT",
}
# 规则目录 → App 里显示的来源名。以后接入新的规则仓库时在这里加。
SOURCES = [
    ("ACL4SSR/Clash/Ruleset", "ACL4SSR 细分"),
    ("ACL4SSR/Clash", "ACL4SSR 常用"),
    ("DivineEngine/Surge/Ruleset", "DivineEngine"),
    ("lhie1", "lhie1"),
    ("NobyDa", "NobyDa"),
    ("", "subconverter"),
]
ONLINE_PREFIX = "https://raw.githubusercontent.com/ACL4SSR/ACL4SSR/master/"
DEFAULT_TEMPLATE = "ACL4SSR_Online"
TITLE_WORDS = {
    "Mini": "精简", "Full": "完整", "Fallback": "故障转移", "MultiMode": "多模式", "MultiCountry": "多地区",
    "NoAuto": "不自动测速", "NoApple": "无苹果分组", "NoMicrosoft": "无微软分组", "NoReject": "无拦截分组",
    "AdblockPlus": "强力去广告", "BackCN": "回国", "Google": "谷歌细分", "Netflix": "奈飞细分",
    "WithChinaIp": "中国 IP 增强", "WithGFW": "GFW 增强",
}


# 文件里没写说明的常用规则集，补一句中文，方便挑选
NOTES = {
    "Apple": "苹果服务", "BanAD": "常见广告", "BanProgramAD": "应用内广告", "ChinaCompanyIp": "国内大厂的 IP",
    "ChinaDomain": "国内常用网站", "Download": "下载工具", "GoogleCN": "谷歌在国内可直连的服务",
    "LocalAreaNetwork": "局域网和内网地址", "Microsoft": "微软服务", "Netflix": "奈飞", "OneDrive": "微软云盘",
    "ProxyGFWlist": "被屏蔽的网站（完整）", "ProxyLite": "被屏蔽的网站（精简）", "Telegram": "电报",
    "UnBan": "容易被误拦的正常网站", "Xbox": "微软游戏平台",
}


def clean_rules(text):
    out = []
    for line in text.splitlines():
        line = re.sub(r"\s*(//|#).*$", "", line.strip()).strip()
        parts = [p.strip() for p in line.split(",")]
        if len(parts) < 2 or parts[0] not in TYPES or not parts[1]:
            continue
        rule = parts[0] + "," + parts[1]
        if "no-resolve" in parts[2:]:
            rule += ",no-resolve"
        out.append(rule)
    return list(dict.fromkeys(out))


def source_of(rel):
    for prefix, name in SOURCES:
        if not prefix or rel.startswith(prefix + "/"):
            return name


def note_of(text):
    m = re.search(r"^#\s*内容[：:]\s*(.+)$", text, re.M)
    return m.group(1).strip() if m else ""


def parse_member(token):
    if token.startswith("[]"):
        return {"ref": token[2:]}
    return {"filter": token}


def parse_group(value):
    name, kind, *rest = value.split("`")
    group = {"name": name, "type": kind}
    if kind != "select":
        # <成员...>`<测速地址>`<间隔>,<超时>,<容差>
        *rest, url, timing = rest
        interval, _, tolerance = (timing.split(",") + ["", ""])[:3]
        group["url"] = url
        group["interval"] = int(interval)
        if tolerance:
            group["tolerance"] = int(tolerance)
    group["members"] = [parse_member(t) for t in rest if t]
    return group


def title_of(stem):
    words = stem.split("_")[1:]
    online = "Online" in words
    words = [TITLE_WORDS[w] for w in words if w != "Online"] or ["标准"]
    return " · ".join(words) + ("" if online else "（经典版）")


def parse_template(path, known):
    text = path.read_text(encoding="utf-8")
    groups, rulesets, final = [], [], None
    for raw in text.splitlines():
        line = raw.strip()
        if line.startswith("custom_proxy_group="):
            groups.append(parse_group(line.split("=", 1)[1]))
        elif line.startswith("ruleset="):
            policy, target = line.split("=", 1)[1].split(",", 1)
            if target == "[]FINAL":
                final = policy
            elif target.startswith("[]"):
                rulesets.append({"policy": policy, "inline": target[2:]})
            else:
                rel = target.replace(ONLINE_PREFIX, "ACL4SSR/").replace("rules/", "", 1)
                rid = rel[: -len(".list")]
                if rid not in known:
                    sys.exit(f"{path.name}: 找不到规则文件 {target}")
                rulesets.append({"policy": policy, "path": rid})
    if not groups or not final:
        sys.exit(f"{path.name}: 缺少策略组或兜底规则")
    names = {g["name"] for g in groups} | {"DIRECT", "REJECT"}
    for policy in [final] + [r["policy"] for r in rulesets]:
        if policy not in names:
            sys.exit(f"{path.name}: 策略 {policy} 未定义")
    tags = re.findall(r"^;(\S+?)[：:]支持", text, re.M)
    return {"id": path.stem, "title": title_of(path.stem), "tags": tags, "groups": groups, "ruleSets": rulesets, "final": final}


def main():
    base = Path(sys.argv[1]) / "base"
    rules_dir = base / "rules"
    known, entries = set(), []
    for path in sorted(rules_dir.rglob("*.list")):
        rel = path.relative_to(rules_dir).as_posix()
        text = path.read_text(encoding="utf-8-sig")
        rules = clean_rules(text)
        if not rules:
            print("跳过（没有可用规则）:", rel)
            continue
        rid = rel[: -len(".list")]
        dest = ASSETS / "rules" / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(("\n".join(rules) + "\n").encode("utf-8"))
        known.add(rid)
        entries.append({
            "path": rid, "name": path.stem, "source": source_of(rel),
            "count": len(rules), "note": note_of(text) or (NOTES.get(path.stem, "") if rel.count("/") == 2 else ""),
        })
    order = [name for _, name in SOURCES]
    order.insert(0, order.pop(1))  # “常用”排在“细分”前面
    entries.sort(key=lambda e: (order.index(e["source"]), e["name"].lower()))

    templates, seen = [], {}
    paths = sorted((base / "config").glob("ACL4SSR*.ini"), key=lambda p: ("_Online" not in p.stem, p.stem))
    for path in paths:
        t = parse_template(path, known)
        key = json.dumps([t["groups"], t["ruleSets"], t["final"]], ensure_ascii=False)
        if key in seen:  # 在线版与本地版映射到同一份内置规则后内容相同
            print(f"跳过（与 {seen[key]} 相同）:", path.stem)
            continue
        seen[key] = path.stem
        templates.append(t)
    templates.sort(key=lambda t: (t["id"] != DEFAULT_TEMPLATE, "_Online" not in t["id"], t["id"]))
    catalog = json.dumps({"templates": templates, "ruleSets": entries}, ensure_ascii=False, separators=(",", ":"))
    (ASSETS / "catalog.json").write_bytes(catalog.encode("utf-8"))
    print(f"模板 {len(templates)} 个，规则集 {len(entries)} 个，规则 {sum(e['count'] for e in entries)} 条")


if __name__ == "__main__":
    main()
