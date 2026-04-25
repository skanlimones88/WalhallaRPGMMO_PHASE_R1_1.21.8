import json, urllib.request, urllib.error, time, sys

KEY = open(r"C:\Users\alejandro\walhalla-mmo\tools\.gemini_key").read().strip()
URL = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key={KEY}"
VIDEO = sys.argv[1] if len(sys.argv) > 1 else "https://www.youtube.com/watch?v=fEvVdT8oRlw"

PROMPT = (
    "Analyze this Minecraft plugin tutorial video. Return ONLY a JSON object with keys: "
    "plugins_mentioned (list of plugin names), "
    "yaml_snippets_shown (list of {filename, brief_content}), "
    "key_techniques (list of short strings), "
    "pitfalls_warned (list), "
    "useful_for_mmo_server (object with bool 'value' and string 'reason'). "
    "Be terse. Raw JSON only, no code fences."
)

body = {
    "contents": [{"parts": [
        {"file_data": {"file_uri": VIDEO}},
        {"text": PROMPT},
    ]}],
    "generationConfig": {"temperature": 0.2, "maxOutputTokens": 2000},
}

req = urllib.request.Request(
    URL,
    data=json.dumps(body).encode(),
    headers={"Content-Type": "application/json"},
)

t0 = time.time()
try:
    with urllib.request.urlopen(req, timeout=300) as r:
        data = json.load(r)
    txt = data["candidates"][0]["content"]["parts"][0]["text"]
    usage = data.get("usageMetadata", {})
    print(f"[{time.time()-t0:.1f}s] prompt={usage.get('promptTokenCount')} out={usage.get('candidatesTokenCount')} total={usage.get('totalTokenCount')}")
    print("---")
    print(txt.strip())
except urllib.error.HTTPError as e:
    print("HTTP", e.code)
    print(e.read().decode()[:800])
