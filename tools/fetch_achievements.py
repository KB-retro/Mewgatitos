#!/usr/bin/env python3
"""Build-time only: put Mewgenics' achievement list into the APK (never into the repository).

  tools/fetch_achievements.py <out.json> [steam language, default spanish]

Reads Steam's public Web API once (IPlayerService/GetGameAchievements, no key needed): for every
achievement its internal name (the one the game passes to SetAchievement), localized name and description,
% of players and whether it is hidden. The app ships the JSON as an asset, lists every achievement and marks
the ones the game unlocked - it never connects to Steam itself. Network errors are not fatal: no list is
written and the build goes on (the app then lists only what was unlocked).
"""
import json
import sys
import urllib.request

APP = "686060"


def main():
    out = sys.argv[1]
    lang = sys.argv[2] if len(sys.argv) > 2 else "spanish"
    url = f"https://api.steampowered.com/IPlayerService/GetGameAchievements/v1/?appid={APP}&language={lang}"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mewgatitos build"})
        with urllib.request.urlopen(req, timeout=30) as r:
            data = json.loads(r.read().decode("utf-8"))
    except Exception as e:
        print(f"achievements: Steam Web API not available ({e}); building without the list")
        return 0
    items = data.get("response", {}).get("achievements", [])
    rows = []
    for a in items:
        if a.get("archived"):
            continue
        try:
            pct = float(str(a.get("player_percent_unlocked", "0")).replace(",", "."))
        except ValueError:
            pct = 0.0
        rows.append({"api": a.get("internal_name", ""), "titulo": a.get("localized_name", ""),
                     "desc": a.get("localized_desc", ""), "pct": pct, "oculto": bool(a.get("hidden"))})
    if not rows:
        print("achievements: empty answer from the Steam Web API; building without the list")
        return 0
    rows.sort(key=lambda r: -r["pct"])
    with open(out, "w", encoding="utf-8") as f:
        json.dump(rows, f, ensure_ascii=False)
    print(f"achievements: {len(rows)} written to {out} ({sum(r['oculto'] for r in rows)} hidden)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
