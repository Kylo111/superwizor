import json
import re

json_str = """{
  "lines": [
    {
      "speaker": "Host",
      "text": "Tekst przed. \"Super team\" po."
    }
  ]
}"""

# A quick regex to fix unescaped quotes inside JSON strings.
# This finds text inside "text": "..." and escapes any inner quotes.
def escape_nested_quotes(json_string):
    def replacer(match):
        inner = match.group(1).replace('"', '\\"')
        return f'"text": "{inner}"'
    return re.sub(r'"text"\s*:\s*"(.*?)"(?=\s*\}|\s*,)', replacer, json_string, flags=re.DOTALL)

try:
    print(json.loads(json_str))
except Exception as e:
    print("Vanilla failed", e)

try:
    print(json.loads(escape_nested_quotes(json_str)))
except Exception as e:
    print("Fixed failed", e)

