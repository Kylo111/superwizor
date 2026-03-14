import os
import json
import requests

azure_api_key = ""
azure_region = ""

with open("runner_config.json", "r") as f:
    cfg = json.load(f)
    azure_api_key = cfg.get("azure_tts_key", "")
    azure_region = cfg.get("azure_tts_region", "eastus")

def synthesize(text, voice_name):
    # build ssml
    escaped_text = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;").replace("'", "&apos;")
    ssml = f"""<speak version='1.0' xml:lang='en-US' xmlns:mstts='https://www.w3.org/2001/mstts'>
        <voice xml:lang='en-US' xml:gender='Female' name='{voice_name}'>
            {escaped_text}
        </voice>
    </speak>"""
    
    url = f"https://{azure_region}.tts.speech.microsoft.com/cognitiveservices/v1"
    headers = {
        "Ocp-Apim-Subscription-Key": azure_api_key,
        "X-Microsoft-OutputFormat": "audio-16khz-128kbitrate-mono-mp3",
        "User-Agent": "WatchBridgeTestRunner",
        "Content-Type": "application/ssml+xml"
    }
    response = requests.post(url, headers=headers, data=ssml.encode("utf-8"), timeout=15)
    if response.status_code == 200:
        return response.content
    else:
        print(f"Error {response.status_code}: {response.text}")
        return None

podcast_script = {
    "lines": [
        {"speaker": "Host", "text": "Cześć! Dzisiaj porozmawiamy o szkołach na warszawskiej Pradze dla osób z autyzmem."},
        {"speaker": "Guest", "text": "Dokładnie. Jak wynika z raportu, kluczowe jest orzeczenie o potrzebie kształcenia specjalnego."},
        {"speaker": "Host", "text": "Która szkoła oferuje najlepsze warunki dla elektroników?"},
        {"speaker": "Guest", "text": "Prywatnie to Cosinus Plus, a ze szkół publicznych Technikum Łączności imienia profesora Groszkowskiego."}
    ]
}

print("Synthesizing podcast lines...")
with open("test_podcast.mp3", "wb") as out_file:
    for i, line in enumerate(podcast_script["lines"]):
        print(f"Line {i+1}/{len(podcast_script['lines'])}: {line['speaker']}")
        voice = "pl-PL-MarekNeural" if line["speaker"] == "Host" else "pl-PL-ZofiaNeural"
        audio_bytes = synthesize(line["text"], voice)
        if audio_bytes:
            out_file.write(audio_bytes)
            # Add short silence inside mp3 by writing padding? 
            # MP3 doesn't typically take raw zeros nicely, but concatenating consecutive valid MP3 frames works in theory.
print("Saved to test_podcast.mp3")
