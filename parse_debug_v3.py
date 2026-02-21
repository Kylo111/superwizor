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
    
    with open("android-server/app/src/main/kotlin/com/watchbridge/tools/impl/AudioWorkerTool.kt", "r") as f:
        aw_code = f.read()
    
    match = re.search(r'generatePodcastScript.*?val prompt = """(.*?)""".trimIndent\(\)', aw_code, re.DOTALL)
    raw_prompt_template = match.group(1) if match else ""
    prompt = re.sub(r'\$\{report.*?\}', rep[:25000], raw_prompt_template)

    # Wymuszamy JSON mode
    req = urllib.request.Request(
        "https://openrouter.ai/api/v1/chat/completions",
        data=json.dumps({
            "model": model,
            "messages": [
                {"role": "system", "content": "You are a JSON compiler. You only output valid JSON code blocks."},
                {"role": "user", "content": prompt}
            ],
            "temperature": 0.5,
            "response_format": {"type": "json_object"}
        }).encode(),
        headers={
            "Authorization": "Bearer " + api_key,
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
