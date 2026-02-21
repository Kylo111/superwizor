import sys
import json
import re

import sys
import json
import re

# Need to run in venv
import os
import subprocess

def run_test():
    with open("runner_config.json", "r") as f:
        cfg = json.load(f)
        
    api_key = cfg.get("api_key")
    if not api_key:
        print("Missing API key")
        sys.exit(1)
        
    with open("sample_report.txt", "r") as f:
        source_text = f.read()
        
    # Get prompt manually
    with open("android-server/app/src/main/kotlin/com/watchbridge/tools/impl/AudioWorkerTool.kt", "r") as f:
        aw_code = f.read()
    
    match = re.search(r'generatePodcastScript.*?val prompt = """(.*?)""".trimIndent\(\)', aw_code, re.DOTALL)
    raw_prompt_template = match.group(1) if match else ""
    
    prompt = re.sub(r'\$\{report.*?\}', source_text[:25000], raw_prompt_template)
    
    # We force system prompt instructions
    system_prompt = "You are a machine that strictly outputs JSON. You must ONLY output a valid JSON object starting with { and ending with }. ANY TEXT BEFORE OR AFTER THE JSON IS A FAILURE. Do NOT use markdown code blocks (```json)."

    print("Calling API directly with strict JSON system prompt...")
    
    import urllib.request
    req = urllib.request.Request(
        "https://openrouter.ai/api/v1/chat/completions",
        data=json.dumps({
            "model": cfg.get("model", "google/gemini-2.0-flash-001"), # UZYWAMY MODELU Z CONFIGA
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": prompt}
            ],
            "temperature": 0.5,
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

    json_str = "{}"
    match = re.search(r'(\{.*\})', script_text, re.DOTALL)
    if match:
        json_str = match.group(1)

    script_json = {}
    try:
        script_json = json.loads(json_str)
    except json.JSONDecodeError as e:
        print(f"Standard parse failed: {e}")
        def replacer(m):
            inner = m.group(1).replace('"', '\\"')  
            return f'"text": "{inner}"'
        fixed_json_str = re.sub(r'"text"\s*:\s*"(.*?)"(?=\s*\}|\s*,)', replacer, json_str, flags=re.DOTALL)
        try:
            script_json = json.loads(fixed_json_str)
            print("Auto-Fix succeeded!")
        except json.JSONDecodeError as e2:
             print(f"Failed to auto-fix: {e2}")
             sys.exit(1)

    lines = script_json.get("lines", [])
    if not lines:
         print("No lines found in parsed JSON.")
         sys.exit(1)

    print(f"Successfully parsed {len(lines)} lines.")
    for idx, line in enumerate(lines):
        speaker = line.get("speaker", "Host")
        text = line.get("text", "")
        print(f"Line {idx+1}: [{speaker}] {text[:60]}...")

if __name__ == "__main__":
    run_test()
