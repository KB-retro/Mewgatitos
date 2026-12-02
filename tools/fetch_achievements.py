#!/usr/bin/env python3
"""Build-time only: put Mewgenics' achievement list into the APK (never into the repository).

  tools/fetch_achievements.py <out.json> [steam language, default spanish]

Reads Steam's public pages once: the community global-achievements page (title, description, icon,
% of players) and GetGlobalAchievementPercentagesForApp (internal names with the same %), pairs them by
percentage order and writes a JSON list the app ships as an asset. The app then shows every achievement
and unlocks them internally - it never connects to Steam. Network errors are not fatal: no list is written
and the build goes on (the app then lists only what was unlocked).
"""
import html
import json
import re
import sys
import urllib.request

APP = "686060"


HEADERS = {"User-Agent": "Mozilla/5.0 (Mewgatitos build)", "Accept-Language": "es-ES,es;q=0.9,en;q=0.5"}
LAST_URL = [""]


def get(url):
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=30) as r:
        LAST_URL[0] = r.geturl()
        return r.read().decode("utf-8", "replace")


def describe(page):
    """Structure only (no game text) for the build log, to adapt the parser."""
    classes = {}
    for c in re.findall(r'class="([^"]+)"', page):
        for w in c.split():
            classes[w] = classes.get(w, 0) + 1
    top = sorted(classes.items(), key=lambda x: -x[1])[:45]
    print(f"achievements: final URL {LAST_URL[0]}, {len(page)} bytes")
    print("achievements: classes " + ", ".join(f"{k}x{v}" for k, v in top))
    hits = sorted(k for k in classes if "achiev" in k.lower())
    print("achievements: achievement-like classes " + ", ".join(hits[:40]))
    for key in ("g_rgAchievements", "data-achievements", "application/ld+json", "data-props", "agecheck", "login"):
        if key in page:
            print(f"achievements: page contains '{key}'")


def clean(s):
    return html.unescape(re.sub(r"(?s)<[^>]*>", "", s)).strip()


def num(s):
    s = re.sub(r"[^0-9.]", "", s.replace(",", "."))
    try:
        return float(s)
    except ValueError:
        return -1.0


def main():
    out = sys.argv[1]
    lang = sys.argv[2] if len(sys.argv) > 2 else "spanish"
    page = ""
    for url in (f"https://steamcommunity.com/stats/{APP}/achievements/?l={lang}",
                f"https://steamcommunity.com/stats/{APP}/achievements?l={lang}",
                f"https://steamcommunity.com/achievements/{APP}?l={lang}"):
        try:
            page = get(url)
        except Exception as e:
            print(f"achievements: {url} -> {e}")
            continue
        if 'class="achieveRow' in page:
            break
    if not page:
        print("achievements: Steam page not available; building without the list")
        return 0
    rows = []
    for chunk in page.split('class="achieveRow')[1:]:
        t = re.search(r"(?s)<h3[^>]*>(.*?)</h3>", chunk)
        if not t:
            continue
        d = re.search(r"(?s)<h5[^>]*>(.*?)</h5>", chunk)
        p = re.search(r'(?s)class="achievePercent">(.*?)</div>', chunk)
        i = re.search(r'<img src="([^"]+)"', chunk)
        rows.append({"api": "", "titulo": clean(t.group(1)), "desc": clean(d.group(1)) if d else "",
                     "icono": i.group(1) if i else "", "pct": num(clean(p.group(1))) if p else 0.0})
    if not rows:
        print("achievements: unexpected page format; building without the list")
        describe(page)
        return 0
    try:
        js = json.loads(get("https://api.steampowered.com/ISteamUserStats/GetGlobalAchievementPercentagesForApp/"
                            f"v0002/?gameid={APP}&format=json"))
        api = [(a["name"], num(str(a["percent"]))) for a in js["achievementpercentages"]["achievements"]]
        api.sort(key=lambda x: -x[1])
        by_pct = sorted(rows, key=lambda r: -r["pct"])
        if len(api) == len(by_pct):
            for r, (name, _) in zip(by_pct, api):
                r["api"] = name
        else:
            print(f"achievements: {len(api)} internal names for {len(rows)} rows; names left out")
    except Exception as e:
        print(f"achievements: internal names not available ({e})")
    with open(out, "w", encoding="utf-8") as f:
        json.dump(rows, f, ensure_ascii=False)
    print(f"achievements: {len(rows)} written to {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
