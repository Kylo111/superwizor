import json
import re

script_text = """
```json
{
  "lines": [
    {"speaker": "Host", "text": "Witajcie!"},
    {"speaker": "Guest", "text": "Dzień dobry!"}
  ]
}
```
To jest świetny podcast nawiasem mówiąc!
"""

json_str = "{}"
match = re.search(r'(\{.*\})', script_text, re.DOTALL)
if match:
    json_str = match.group(1)

print("Extracted:", repr(json_str))
try:
    print("Parsed:", json.loads(json_str))
except Exception as e:
    print("Error:", e)
