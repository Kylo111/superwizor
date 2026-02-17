import requests

# User provided credentials
subscription_key = "De9AWVftHYV8FRGRrS6svcdFjqn39o3H9c6A9sz0AWCM3YQEAKvsJQQJ99CAAC5RqLJXJ3w3AAAYACOGJl2Q"
region = "westeurope"

# Endpoint (Standard TTS)
url = f"https://{region}.tts.speech.microsoft.com/cognitiveservices/v1"

headers = {
    "Ocp-Apim-Subscription-Key": subscription_key,
    "Content-Type": "application/ssml+xml",
    "X-Microsoft-OutputFormat": "audio-16khz-128kbitrate-mono-mp3",
    "User-Agent": "WatchBridgeTest"
}

ssml = """
<speak version='1.0' xml:lang='en-US'>
    <voice xml:lang='en-US' xml:gender='Female' name='en-US-AvaMultilingualNeural'>
        This is a test of the Azure Text to Speech service. 
    </voice>
</speak>
"""

print(f"Testing Azure TTS...")
print(f"Region: {region}")
print(f"Key length: {len(subscription_key)}")

try:
    # Method 1: Subscription Key
    print("\n--- Method 1: Ocp-Apim-Subscription-Key ---")
    headers_key = headers.copy()
    response = requests.post(url, headers=headers_key, data=ssml)
    print(f"Response Code: {response.status_code}")
    if response.status_code == 200:
        print("Success with Subscription Key!")
        with open("test_audio_key.mp3", "wb") as f: f.write(response.content)
    else:
        print(f"Error Body: {response.text}")

    # Method 2: Bearer Token
    print("\n--- Method 2: Authorization Bearer (assuming input is token) ---")
    headers_token = headers.copy()
    del headers_token["Ocp-Apim-Subscription-Key"]
    headers_token["Authorization"] = f"Bearer {subscription_key}"
    
    response = requests.post(url, headers=headers_token, data=ssml)
    print(f"Response Code: {response.status_code}")
    if response.status_code == 200:
         print("Success with Bearer Token!")
         with open("test_audio_token.mp3", "wb") as f: f.write(response.content)
    else:
         print(f"Error Body: {response.text}")

except Exception as e:
    print(f"Exception: {e}")
