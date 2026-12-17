#!/usr/bin/env python3
"""Збирає справжні пости каналів у out/<канал>.jsonl для прикладів і тестів розбору."""
import html, json, os, re, sys, time, urllib.request
CH = sys.argv[2].split(",") if len(sys.argv) > 2 else ["kpszsu", "dnipro_alerts", "dnipromonitor", "air_alert_ua"]
PAGES = int(sys.argv[1]) if len(sys.argv) > 1 else 25
UA = {"User-Agent": "Mozilla/5.0 (Linux; Android 14) tryvoha", "Accept-Language": "uk"}

def get(u):
    with urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=30) as r:
        return r.status, r.geturl(), r.read().decode("utf-8", "replace")

def posts(page):
    for b in re.split(r'(?=<div class="tgme_widget_message_wrap)', page)[1:]:
        i = re.search(r'data-post="[^"/]+/(\d+)"', b)
        if not i: continue
        t = re.search(r'<div class="tgme_widget_message_text js-message_text[^>]*>(.*?)</div>', b, re.S)
        d = re.search(r'<time datetime="([^"]+)" class="time"', b) or re.search(r'<time[^>]*datetime="([^"]+)"', b)
        s = t.group(1) if t else ""
        s = html.unescape(re.sub(r"<[^>]+>", "", re.sub(r"<br\s*/?>", "\n", s))).strip()
        yield {"id": int(i.group(1)), "t": d.group(1) if d else None, "text": s,
               "reply": "tgme_widget_message_reply" in b, "edited": "edited" in b,
               "media": bool(re.search(r"message_(photo|video)", b))}

os.makedirs("out", exist_ok=True)
log = open("out/log.txt", "w")
def say(*a): print(*a); print(*a, file=log)
for c in CH:
    got, before = {}, None
    for n in range(PAGES):
        try: st, url, p = get(f"https://t.me/s/{c}" + (f"?before={before}" if before else ""))
        except Exception as e: say(c, "помилка", e); break
        if n == 0:
            open(f"out/{c}.html", "w").write(p); m = re.search(r'og:title" content="([^"]*)', p)
            say(c, st, url, m and html.unescape(m.group(1)))
        new = {x["id"]: x for x in posts(p) if x["id"] not in got}
        if not new: break
        got.update(new); before = min(got); time.sleep(0.7)
    with open(f"out/{c}.jsonl", "w") as f:
        for k in sorted(got): f.write(json.dumps(got[k], ensure_ascii=False) + "\n")
    if got: say(c, len(got), "постів", got[min(got)]["t"], "…", got[max(got)]["t"])
for u in ["https://vadimklimenko.com/map/statuses.json", "https://emapa.fra1.cdn.digitaloceanspaces.com/statuses.json",
          "https://ubilling.net.ua/aerialalerts/", "https://siren.pp.ua/api/v3/alerts", "https://alerts.com.ua/api/states"]:
    try:
        st, _, p = get(u); say(u, st, len(p)); open("out/src_" + u.split("/")[2] + ".json", "w").write(p)
    except Exception as e: say(u, "помилка", e)
for c in CH:
    last = json.loads(open(f"out/{c}.jsonl").readlines()[-1])["id"] if os.path.getsize(f"out/{c}.jsonl") else 0
    for a in (last - 5, last, last + 50):
        try: st, url, p = get(f"https://t.me/s/{c}?after={a}"); say("after", c, a - last, st, len(p), [x["id"] - last for x in posts(p)])
        except Exception as e: say("after", c, "помилка", e)
