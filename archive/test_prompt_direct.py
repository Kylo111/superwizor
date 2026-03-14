import json
import urllib.request

with open("runner_config.json") as f:
   cfg = json.load(f)

req = urllib.request.Request(
    "https://openrouter.ai/api/v1/chat/completions",
    data=json.dumps({
        "model": cfg.get("model", "google/gemini-2.0-flash-001"), 
        "messages": [
            {"role": "system", "content": "You are a compiler."},
            {"role": "user", "content": "Create a 2-person Polish podcast script based on this report.\nFormat it EXCLUSIVELY AS A VALID JSON OBJECT exactly like this, without markdown:\n{\n  \"lines\": [\n    {\"speaker\": \"Host\", \"text\": \"Dzień dobry!\"},\n    {\"speaker\": \"Guest\", \"text\": \"Witam serdecznie.\"}\n  ]\n}\n\nDo not output anything else. No text before, no text after. No markdown blocks.\n\nReport:\nWczoraj o godzinie 15:00 doszło do niezwykłego zdarzenia..."}
        ],
        "temperature": 0.5
    }).encode(),
    headers={
        "Authorization": "Bearer " + cfg.get("api_key", ""),
        "Content-Type": "application/json"
    }
)

try:
    with urllib.request.urlopen(req) as response:
        resp_data = json.loads(response.read().decode())
        script_text = resp_data["choices"][0]["message"]["content"]
        print("GOT:\n", script_text)
except Exception as e:
    print(e)
