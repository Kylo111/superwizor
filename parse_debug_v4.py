import json
import urllib.request
import re

def run():
    with open("runner_config.json", "r") as f:
        cfg = json.load(f)
    api_key = cfg.get("api_key")
    model = cfg.get("model")
    
    with open("sample_report.txt", "r") as f:
        rep = f.read()

    # The issue here is the model is COMPLETELY ignoring instructions.
    # Let's try forcing openrouter json mode if we are on gemini 2.0.
    
    prompt = f"""You are a data extraction API. Your ONLY purpose is to take the text below and return a valid JSON object matching the format.
DO NOT use markdown formatting.
DO NOT include any text before or after the JSON.
You will output ONLY JSON.

FORMAT:
{{
  "lines": [
    {{"speaker": "Host", "text": "Cześć!"}},
    {{"speaker": "Guest", "text": "Witaj!"}}
  ]
}}

TEXT:
{rep[:5000]}
"""

    req = urllib.request.Request(
        "https://openrouter.ai/api/v1/chat/completions",
        data=json.dumps({
            "model": model,
            "messages": [{"role": "system", "content": "You output JSON only. No text. No markdown."},
                         {"role": "user", "content": prompt}],
            "temperature": 0.2,
            "response_format": {"type": "json_object"}
        }).encode(),
        headers={
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json"
        }
    )
    
    with urllib.request.urlopen(req) as response:
        resp_data = json.loads(response.read().decode())
        script_text = resp_data["choices"][0]["message"]["content"]
        
    print("\n--- LLM RAW OUTPUT ---")
    print(script_text)
    print("----------------------\n")

run()
