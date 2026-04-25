"""
YouTube plugin-research pipeline.

Flow:
  1. yt-dlp search for each query, collect top-N video metadata
  2. For each video, call Gemini 2.5 Flash with file_data(youtube URL)
  3. Extract structured JSON per video, dedupe against prior runs
  4. Append to WalhallaMMO/research/yt-knowledge-base.md

Usage:
  python -B -X utf8 yt_research.py [--limit N] [--model flash|pro]

Quota handling: rotates through all keys in .gemini_keys on 429 / RESOURCE_EXHAUSTED.
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(r"C:\Users\alejandro\walhalla-mmo")
KEYS_FILE = ROOT / "tools" / ".gemini_keys"
KB_DIR = ROOT / "WalhallaMMO" / "research"
KB_FILE = KB_DIR / "yt-knowledge-base.md"
SEEN_FILE = KB_DIR / ".yt-seen.json"

QUERIES = [
    ("mythicmobs skills tutorial", "en"),
    ("mythicmobs custom boss tutorial", "en"),
    ("mythicmobs advanced skills", "en"),
    ("mythiccrucible tutorial", "en"),
    ("modelengine rigging tutorial", "en"),
    ("modelengine mythicmobs integration", "en"),
    ("modelengine animation tutorial", "en"),
    ("mmoitems plugin tutorial", "en"),
    ("mmocore plugin tutorial", "en"),
    ("mythiclib tutorial", "en"),
    ("auraskills plugin tutorial", "en"),
    ("valhallammo plugin tutorial", "en"),
    ("mcmmo plugin tutorial", "en"),
    ("itemsadder plugin tutorial", "en"),
    ("oraxen plugin tutorial", "en"),
    ("eco plugin minecraft", "en"),
    ("ecoenchants plugin tutorial", "en"),
    ("worldguard regions plugin", "en"),
    ("placeholderapi tutorial", "en"),
    ("denizen script tutorial", "en"),
    ("custom weapons plugin minecraft java", "en"),
    ("custom skills plugin minecraft java", "en"),
    ("paper plugin development custom mob", "en"),
    ("mythicmobs tutorial", "ru"),
    ("mythicmobs скриллы урок", "ru"),
    ("modelengine установка", "ru"),
    ("mythicmobs guia completa", "es"),
    ("mythicmobs jefes personalizados", "es"),
    ("modelengine tutorial completo", "es"),
    ("mmoitems tutorial español", "es"),
    ("mythicmobs tutorial français", "fr"),
    ("mythicmobs tutorial deutsch", "de"),
    ("mythicmobs 自定义怪物", "zh"),
    ("modelengine 教程", "zh"),
    ("mythicmobs tutorial português", "pt"),
]

TITLE_BLOCKLIST = (
    "let's play", "lets play", "hermitcraft", "survival episode", "minecraft but",
    "smp ep", "speedrun", "worlds smallest", "world's smallest", "reaction",
    "funny moments", "vanilla survival", "1.21 updates explained",
)

MIN_PLUGINS_MENTIONED = 1

MODEL_FLASH = "gemini-2.5-flash"
MODEL_PRO = "gemini-2.5-pro"

EXTRACT_PROMPT = (
    "You are extracting Minecraft plugin research from this tutorial video. "
    "Return ONLY a JSON object (no code fences, no prose) with these keys:\n"
    "- plugins_mentioned: list[str] — every plugin name said or shown\n"
    "- yaml_snippets_shown: list of {filename, content_summary} — any YAML/config shown on screen\n"
    "- key_techniques: list[str] — concrete techniques, patterns, tricks (short phrases)\n"
    "- pitfalls_warned: list[str] — mistakes the presenter tells you to avoid\n"
    "- useful_for_walhalla_mmo: {value: bool, reason: str} — is this applicable to a custom Java "
    "Paper 1.21 MMO plugin suite with custom branches/skills/weapons? 1-sentence reason.\n"
    "- noise_or_junk: bool — true if the video is clickbait/empty/off-topic\n"
    "Be terse. Skip anything you didn't actually see or hear."
)


def load_keys() -> list[str]:
    return [k.strip() for k in KEYS_FILE.read_text().splitlines() if k.strip()]


def search_videos(query: str, lang: str, limit: int) -> list[dict]:
    """Use yt-dlp to search and return basic metadata."""
    cmd = [
        "yt-dlp",
        "--flat-playlist",
        "--print", "%(id)s|%(title)s|%(duration)s|%(view_count)s|%(channel)s",
        f"ytsearch{limit}:{query}",
    ]
    try:
        out = subprocess.check_output(cmd, stderr=subprocess.DEVNULL, timeout=60).decode("utf-8", errors="replace")
    except subprocess.CalledProcessError:
        return []
    videos = []
    for line in out.strip().split("\n"):
        parts = line.split("|", 4)
        if len(parts) != 5:
            continue
        vid, title, dur, views, channel = parts
        try:
            dur_i = int(float(dur)) if dur and dur != "NA" else 0
            views_i = int(views) if views and views != "NA" else 0
        except ValueError:
            dur_i, views_i = 0, 0
        if dur_i > 0 and dur_i < 120:
            continue
        if dur_i > 3600:
            continue
        tl = title.lower()
        if any(b in tl for b in TITLE_BLOCKLIST):
            continue
        videos.append({
            "id": vid,
            "title": title,
            "duration_s": dur_i,
            "views": views_i,
            "channel": channel,
            "url": f"https://www.youtube.com/watch?v={vid}",
            "query": query,
            "lang": lang,
        })
    return videos


def call_gemini(video_url: str, keys: list[str], model: str) -> tuple[dict | None, dict]:
    """Call Gemini with rotation on quota errors. Returns (parsed_json, usage)."""
    body = {
        "contents": [{"parts": [
            {"file_data": {"file_uri": video_url}},
            {"text": EXTRACT_PROMPT},
        ]}],
        "generationConfig": {"temperature": 0.2, "maxOutputTokens": 8192, "responseMimeType": "application/json"},
    }
    data_bytes = json.dumps(body).encode()
    last_err = None
    for key in keys:
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={key}"
        req = urllib.request.Request(url, data=data_bytes, headers={"Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                data = json.load(r)
            parts = data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
            if not parts:
                return None, data.get("usageMetadata", {})
            txt = parts[0].get("text", "").strip()
            txt = re.sub(r"^```(?:json)?\s*|\s*```$", "", txt)
            try:
                return json.loads(txt), data.get("usageMetadata", {})
            except json.JSONDecodeError:
                return {"_raw": txt[:2000]}, data.get("usageMetadata", {})
        except urllib.error.HTTPError as e:
            last_err = e
            body_err = e.read().decode("utf-8", errors="replace")[:400]
            if e.code in (429, 403) and "RESOURCE_EXHAUSTED" in body_err.upper() or e.code == 429:
                sys.stderr.write(f"  key rotated: {e.code}\n")
                continue
            sys.stderr.write(f"  HTTP {e.code}: {body_err}\n")
            return None, {}
        except Exception as e:
            last_err = e
            sys.stderr.write(f"  err: {e}\n")
            continue
    sys.stderr.write(f"  all keys exhausted: {last_err}\n")
    return None, {}


def render_entry(vid: dict, extracted: dict) -> str:
    head = f"### [{vid['title']}]({vid['url']})\n"
    meta = f"- **channel:** {vid['channel']} · **duration:** {vid['duration_s']//60}m{vid['duration_s']%60:02d}s · **views:** {vid['views']:,} · **lang:** {vid['lang']} · **query:** `{vid['query']}`\n\n"
    if extracted.get("noise_or_junk"):
        return head + meta + "> **skipped** — flagged noise/off-topic\n\n"
    u = extracted.get("useful_for_walhalla_mmo") or {}
    rel = "✅" if u.get("value") else "⚠️"
    rel_line = f"- **Walhalla-applicable:** {rel} {u.get('reason','')}\n"
    plugs = extracted.get("plugins_mentioned") or []
    plug_line = f"- **Plugins:** {', '.join(plugs) if plugs else '—'}\n"
    techs = extracted.get("key_techniques") or []
    tech_block = "**Techniques:**\n" + "\n".join(f"  - {t}" for t in techs) + "\n" if techs else ""
    pits = extracted.get("pitfalls_warned") or []
    pit_block = "**Pitfalls:**\n" + "\n".join(f"  - {p}" for p in pits) + "\n" if pits else ""
    yamls = extracted.get("yaml_snippets_shown") or []
    yaml_block = ""
    if yamls:
        yaml_block = "**YAML shown:**\n"
        for y in yamls:
            fn = y.get("filename") or "?"
            cs = y.get("content_summary") or ""
            yaml_block += f"  - `{fn}` — {cs}\n"
    return head + meta + rel_line + plug_line + tech_block + pit_block + yaml_block + "\n"


def main() -> None:
    limit = 10
    model = MODEL_FLASH
    if "--limit" in sys.argv:
        limit = int(sys.argv[sys.argv.index("--limit") + 1])
    if "--model" in sys.argv:
        model = {"flash": MODEL_FLASH, "pro": MODEL_PRO}[sys.argv[sys.argv.index("--model") + 1]]

    KB_DIR.mkdir(parents=True, exist_ok=True)
    keys = load_keys()
    seen = json.loads(SEEN_FILE.read_text()) if SEEN_FILE.exists() else {}
    sys.stderr.write(f"model={model} keys={len(keys)} seen={len(seen)} limit={limit}\n")

    candidates: list[dict] = []
    per_query = max(1, limit // len(QUERIES) + 1)
    for q, lang in QUERIES:
        sys.stderr.write(f"search[{lang}]: {q}\n")
        vids = search_videos(q, lang, per_query)
        candidates.extend(vids)

    dedup: dict[str, dict] = {}
    for v in candidates:
        if v["id"] in seen:
            continue
        existing = dedup.get(v["id"])
        if existing is None or v["views"] > existing["views"]:
            dedup[v["id"]] = v
    fresh = list(dedup.values())
    fresh.sort(key=lambda v: v["views"], reverse=True)
    fresh = fresh[:limit]
    sys.stderr.write(f"selected {len(fresh)} fresh videos\n")

    if not KB_FILE.exists():
        KB_FILE.write_text(
            "# WalhallaMMO YouTube Research Knowledge Base\n\n"
            "Auto-generated by `tools/yt_research.py`. Each entry = one tutorial video analyzed by "
            "Gemini 2.5 Flash (full video ingestion, not just transcript).\n\n"
        )

    total_in = total_out = 0
    appended = 0
    for i, vid in enumerate(fresh, 1):
        sys.stderr.write(f"[{i}/{len(fresh)}] {vid['lang']} {vid['id']} · {vid['title'][:60]}\n")
        t0 = time.time()
        extracted, usage = call_gemini(vid["url"], keys, model)
        if extracted is None:
            seen[vid["id"]] = {"status": "error", "at": int(time.time())}
            continue
        total_in += usage.get("promptTokenCount", 0)
        total_out += usage.get("candidatesTokenCount", 0)
        plugs = extracted.get("plugins_mentioned") or []
        u = extracted.get("useful_for_walhalla_mmo") or {}
        noise = bool(extracted.get("noise_or_junk"))
        useful = bool(u.get("value"))
        if noise or not useful or len(plugs) < MIN_PLUGINS_MENTIONED:
            reason = "noise" if noise else ("not_useful" if not useful else "no_plugins")
            seen[vid["id"]] = {"status": f"skipped_{reason}", "at": int(time.time()), "title": vid["title"]}
            SEEN_FILE.write_text(json.dumps(seen, ensure_ascii=False, indent=2))
            sys.stderr.write(f"  skipped ({reason}) in {time.time()-t0:.0f}s · tokens {usage.get('totalTokenCount',0):,}\n")
            continue
        entry = render_entry(vid, extracted)
        with KB_FILE.open("a", encoding="utf-8") as f:
            f.write(entry)
        seen[vid["id"]] = {"status": "ok", "at": int(time.time()), "title": vid["title"]}
        SEEN_FILE.write_text(json.dumps(seen, ensure_ascii=False, indent=2))
        appended += 1
        sys.stderr.write(f"  ok in {time.time()-t0:.0f}s · tokens {usage.get('totalTokenCount',0):,}\n")

    cost = total_in * 0.075e-6 + total_out * 0.30e-6
    sys.stderr.write(f"\nappended {appended} entries · input={total_in:,} output={total_out:,} · approx cost ${cost:.4f}\n")
    sys.stderr.write(f"kb -> {KB_FILE}\n")


if __name__ == "__main__":
    main()
