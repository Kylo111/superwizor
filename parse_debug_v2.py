import urllib.request
import json
import re

from test_audio_worker_v5 import cfg

prompt = "Hello"

req = urllib.request.Request(
    "https://openrouter.ai/api/v1/chat/completions",
    data=json.dumps({
        "model": cfg.get("model", "google/gemini-2.0-flash-001"), 
        "messages": [
            {"role": "system", "content": "You are a json maker."},
            {"role": "user", "content": "Make a podcast script lines from this text:\n\nPrzenieśmy się teraz na arenę międzynarodową. W Waszyngtonie rusza inauguracyjne posiedzenie Rady Pokoju."}
        ],
        "temperature": 0.5,
        "response_format": {"type": "json_object"}
    }).encode(),
    headers={
        "Authorization": f"Bearer {cfg.get('api_key')}",
        "Content-Type": "application/json"
    }
)

with urllib.request.urlopen(req) as response:
    resp_data = json.loads(response.read().decode())
    script_text = resp_data["choices"][0]["message"]["content"]
    print("GOT:\n", script_text)
