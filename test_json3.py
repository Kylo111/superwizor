import json

def clean_json_quotes(text):
    import re
    # Match the content of the text field: "text": "..."
    # We want to replace quotes inside the "..." with single quotes
    
    def replace_inner_quotes(match):
        inner_content = match.group(1)
        # Assuming there are unescaped double quotes inside
        # We replace any " with ' (or escape them \")
        cleaned_content = inner_content.replace('"', '\\"')
        return f'"text": "{cleaned_content}"'
        
    # This regex is tricky, let's try a simpler approach if the LLM output is bad.
    return text

import json5
# Use a more tolerant parser if available? No, not standard. Let's fix the prompt.

