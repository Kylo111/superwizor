import urllib.request
import json
import ssl

# Keys provided by user
SERPER_KEY = "a2ba26d940418149899c5efb7295dae38cdd9f51"
FIRECRAWL_KEY = "fc-9be5ecf2163d4ecb82ce39597a24a998"

def test_serper():
    print("--- Testing Serper API ---")
    url = "https://google.serper.dev/search"
    headers = {
        "X-API-KEY": SERPER_KEY,
        "Content-Type": "application/json"
    }
    data = json.dumps({"q": "test"}).encode("utf-8")
    
    try:
        req = urllib.request.Request(url, data=data, headers=headers, method="POST")
        # SSL context to ignore cert errors if any (for simple testing)
        ctx = ssl.create_default_context()
        
        with urllib.request.urlopen(req, context=ctx) as response:
            status = response.status
            body = response.read().decode("utf-8")
            print(f"✅ Status: {status}")
            print(f"Response (truncated): {body[:100]}...")
            if status == 200:
                print("Result: Valid!")
            else:
                print("Result: Failed (Non-200)")

    except urllib.error.HTTPError as e:
        print(f"❌ HTTP Error: {e.code} - {e.reason}")
        print(f"Response: {e.read().decode('utf-8')}")
    except Exception as e:
        print(f"❌ Error: {e}")

def test_firecrawl():
    print("\n--- Testing Firecrawl API ---")
    # Using v1 scrape endpoint
    url = "https://api.firecrawl.dev/v1/scrape"
    headers = {
        "Authorization": f"Bearer {FIRECRAWL_KEY}",
        "Content-Type": "application/json"
    }
    data = json.dumps({"url": "https://example.com"}).encode("utf-8")
    
    try:
        req = urllib.request.Request(url, data=data, headers=headers, method="POST")
        ctx = ssl.create_default_context()
        
        with urllib.request.urlopen(req, context=ctx) as response:
            status = response.status
            body = response.read().decode("utf-8")
            print(f"✅ Status: {status}")
            print(f"Response (truncated): {body[:100]}...")
            if status == 200:
                print("Result: Valid!")
            else:
                print("Result: Failed (Non-200)")

    except urllib.error.HTTPError as e:
        print(f"❌ HTTP Error: {e.code} - {e.reason}")
        print(f"Response: {e.read().decode('utf-8')}")
    except Exception as e:
        print(f"❌ Error: {e}")

if __name__ == "__main__":
    test_serper()
    test_firecrawl()
