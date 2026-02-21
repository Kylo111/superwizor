
import streamlit as st
import json
import os
import re
import asyncio
from openai import OpenAI
import google.generativeai as genai

# ==========================================
# CONSTANTS & PATHS
# ==========================================

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
# Adjust path to match user's environment
ANDROID_SRC = os.path.join(BASE_DIR, "android-server/app/src/main/kotlin/com/watchbridge")

PATH_SYSTEM_PROMPT = os.path.join(ANDROID_SRC, "orchestrator/SystemPromptBuilder.kt")
PATH_DEEP_RESEARCH = os.path.join(ANDROID_SRC, "research/pipeline/DeepResearchOrchestrator.kt")
PATH_AUDIO_WORKER = os.path.join(ANDROID_SRC, "tools/impl/AudioWorkerTool.kt")

# ==========================================
# TOOL DEFINITIONS (MOCK REGISTRY)
# ==========================================

TOOLS = [
    {
        "type": "function",
        "function": {
            "name": "note_tool",
            "description": "Saves a simple text note/memo locally and to Notion.",
            "parameters": {
                "type": "object",
                "properties": {
                    "content": {"type": "string", "description": "The content of the note."}
                },
                "required": ["content"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "deep_research",
            "description": "Performs deep internet research on a topic. Uses multiple sources (Perplexity/Jina + Google Search) to gather information, then generates a detailed Markdown report with tables, conclusions, and sources. Report is saved as a .md file.\n\nIMPORTANT: This tool is ASYNCHRONOUS — it immediately returns a task ID. The research runs in the background for 5-15 minutes. Check status using `list_worker_queue`.\n\nIMPORTANT — choose reasoning_effort:\n- \"low\" → lifestyle, comparisons, recipes, entertainment\n- \"high\" → law, medicine, finance, science, security, life decisions\n\nPROJECT: Check User Card `projects.current` and `projects.list`. Use matching project name. If new topic, create new project (short 2-3 word name) and update User Card.",
            "parameters": {
                "type": "object",
                "properties": {
                    "research_prompt": {
                        "type": "string",
                        "description": "Detailed description of the research goal"
                    },
                    "project_name": {
                        "type": "string",
                        "description": "Research project name (2-3 words). Report will be saved in this project folder. Default: 'ogolne'."
                    },
                    "search_recency_filter": {
                        "type": "string",
                        "description": "Recency filter: 'day', 'week', 'month' or 'year'. DO NOT mix with date filters.",
                        "enum": ["day", "week", "month", "year"]
                    },
                    "search_after_date_filter": {
                        "type": "string",
                        "description": "Show results published after this date. Format: MM/DD/YYYY"
                    },
                    "search_before_date_filter": {
                        "type": "string",
                        "description": "Show results published before this date. Format: MM/DD/YYYY"
                    },
                    "last_updated_after_filter": {
                        "type": "string",
                        "description": "Show results updated after this date. Format: MM/DD/YYYY"
                    },
                    "last_updated_before_filter": {
                        "type": "string",
                        "description": "Show results updated before this date. Format: MM/DD/YYYY"
                    },
                    "reasoning_effort": {
                        "type": "string",
                        "description": "Research depth: 'low' for lifestyle, 'high' for complex topics. Default: 'high'.",
                        "enum": ["low", "medium", "high"]
                    },
                    "generate_audio": {
                        "type": "boolean",
                        "description": "If true, generates an audio version (podcast/narrator) after the report is created."
                    },
                    "audio_mode": {
                        "type": "string",
                        "enum": ["narrator", "podcast"],
                        "description": "Audio style: 'narrator' (summary) or 'podcast' (conversation). Default: 'narrator'."
                    }
                },
                "required": ["research_prompt"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "generate_audio",
            "description": "Generates audio from text using Azure TTS. Supports 'narrator' (single voice) and 'podcast' (two voices).",
            "parameters": {
                "type": "object",
                "properties": {
                    "source_text": {"type": "string", "description": "Text content or file path to convert to audio."},
                    "mode": {"type": "string", "enum": ["narrator", "podcast"], "description": "Audio mode."},
                    "project_name": {"type": "string", "description": "Project name for file organization."}
                },
                "required": ["source_text"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "notion_manager",
            "description": "Manages Notion notes and folders. Supports creating, reading, editing, and deleting pages.",
            "parameters": {
                "type": "object",
                "properties": {
                    "action": {
                        "type": "string",
                        "enum": ["list_contents", "read_note", "create_note", "append_to_note", "delete_note"],
                        "description": "Action to perform."
                    },
                    "parent_id": {
                        "type": "string",
                        "description": "Parent page ID (folder). If empty -> uses Root."
                    },
                    "page_id": {
                        "type": "string",
                        "description": "Specific page ID to read/edit/delete."
                    },
                    "title": {
                        "type": "string",
                        "description": "Title of new note or title to search for."
                    },
                    "content": {
                        "type": "string",
                        "description": "Note content (Markdown) or text to append."
                    }
                },
                "required": ["action"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "add_shopping_item",
            "description": "Adds an item to the shopping list.",
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Item name"},
                    "quantity": {"type": "string", "description": "Quantity (e.g. '2 kg', '1 pack')"},
                    "category": {"type": "string", "description": "Category (e.g. dairy, produce, other)"}
                },
                "required": ["name"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "list_shopping",
            "description": "Lists active shopping list items.",
            "parameters": {
                "type": "object",
                "properties": {},
                "required": []
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "mark_bought",
            "description": "Marks a shopping item as bought.",
            "parameters": {
                "type": "object",
                "properties": {
                    "id": {"type": "integer", "description": "Item ID to mark bought"}
                },
                "required": ["id"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "add_calendar_event",
            "description": "Adds an event to the calendar. Requires title, date, and start time.",
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string", "description": "Event title"},
                    "date": {"type": "string", "description": "Date YYYY-MM-DD"},
                    "start_time": {"type": "string", "description": "Start time HH:MM"},
                    "end_time": {"type": "string", "description": "End time HH:MM (optional, default +1h)"},
                    "description": {"type": "string", "description": "Optional description"},
                    "location": {"type": "string", "description": "Optional location"}
                },
                "required": ["title", "date", "start_time"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "list_calendar_events",
            "description": "Lists upcoming calendar events for a date or next days.",
            "parameters": {
                "type": "object",
                "properties": {
                    "date": {"type": "string", "description": "Date YYYY-MM-DD (optional, default today)"},
                    "days": {"type": "integer", "description": "Days to look ahead (default 1)"}
                },
                "required": []
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "navigate_to",
            "description": "Launches Google Maps navigation to the specified destination.",
            "parameters": {
                "type": "object",
                "properties": {
                    "destination": {"type": "string", "description": "Target address or place name"},
                    "mode": {"type": "string", "description": "Mode: driving|walking|bicycling|transit (default: driving)"}
                },
                "required": ["destination"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "get_directions",
            "description": "Gets directions using Google Directions API (useful for public transport logic).",
            "parameters": {
                "type": "object",
                "properties": {
                    "origin": {"type": "string", "description": "Start address or 'current'"},
                    "destination": {"type": "string", "description": "Target address"},
                    "mode": {"type": "string", "description": "Mode: transit|driving|walking|bicycling (default: transit)"},
                    "departure_time": {"type": "string", "description": "Optional: departure time HH:MM (default: now)"}
                },
                "required": ["origin", "destination"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "search_places",
            "description": "Searches for nearby places (restaurants, shops, etc.) using Google Places API.",
            "parameters": {
                "type": "object",
                "properties": {
                    "query": {"type": "string", "description": "Search query e.g. 'pharmacy'"},
                    "location": {"type": "string", "description": "Target location: 'lat,lng' or city name (optional)"},
                    "radius": {"type": "integer", "description": "Search radius in meters (default 5000)"}
                },
                "required": ["query"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "get_weather",
            "description": "Gets weather.",
            "parameters": {
                "type": "object",
                "properties": {
                    "city": {"type": "string"}
                },
                "required": ["city"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "list_worker_queue",
            "description": "Lists background tasks.",
            "parameters": {
                "type": "object",
                "properties": {
                    "task_id": {"type": "string"}
                },
                "required": []
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "manage_scheduler",
            "description": "Manages scheduled tasks.",
            "parameters": {
                "type": "object",
                "properties": {
                    "action": {"type": "string", "enum": ["list", "add", "remove"]}
                },
                "required": ["action"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "send_sms",
            "description": "Sends an SMS message to a contact.",
            "parameters": {
                "type": "object",
                "properties": {
                    "contact_name": {"type": "string", "description": "Name of the contact."},
                    "message": {"type": "string", "description": "Content of the message."}
                },
                "required": ["contact_name", "message"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "list_contacts",
            "description": "Lists contacts matching a query.",
            "parameters": {
                "type": "object",
                "properties": {
                    "query": {"type": "string", "description": "Name fragment to search for."}
                },
                "required": ["query"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "set_alarm",
            "description": "Sets an alarm.",
            "parameters": {
                "type": "object",
                "properties": {
                    "time": {"type": "string", "description": "Time in HH:mm format."}
                },
                "required": ["time"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "calculate",
            "description": "Performs a mathematical calculation.",
            "parameters": {
                "type": "object",
                "properties": {
                    "expression": {"type": "string", "description": "Math expression (e.g. 2 + 2 * 5)."}
                },
                "required": ["expression"]
            }
        }
    }
]

# ==========================================
# PROMPT MANAGER
# ==========================================

class PromptManager:
    @staticmethod
    def read_file(path):
        if not os.path.exists(path):
            return ""
        with open(path, "r", encoding="utf-8") as f:
            return f.read()

    @staticmethod
    def save_file(path, content):
        try:
            with open(path, "w", encoding="utf-8") as f:
                f.write(content)
            return True, "Saved successfully."
        except Exception as e:
            return False, str(e)

    @staticmethod
    def extract_section(code, section_marker):
        # Regex to find: match markers, then find the content inside """ ... """
        # Matches: // Section 1... \n appendLine("""(CONTENT)""".trimIndent())
        pattern = re.escape(section_marker) + r'.*?appendLine\("""(.*?)"""\.trimIndent\(\)\)'
        match = re.search(pattern, code, re.DOTALL)
        if match:
            return match.group(1)
        return ""

    @staticmethod
    def replace_section(code, section_marker, new_content):
        # We need to escape new_content properly for re.sub if it contains special chars
        # But wait, lambda replacement string is literal. So that's safe.
        pattern = re.escape(section_marker) + r'(.*?appendLine\(""")(.*?)("""\.trimIndent\(\)\))'
        
        def replacer(match):
            return f"{match.group(1)}{new_content}{match.group(3)}"
            
        return re.sub(pattern, replacer, code, flags=re.DOTALL)

    @staticmethod
    def extract_deep_research_prompt(code):
        # Look for the triple quoted string inside buildCombinedSynthesisPrompt
        # Pattern: buildCombinedSynthesisPrompt(...) { ... return """(CONTENT)""".trimIndent() }
        # Simplified: find """...""" inside the file that looks like the system prompt.
        # It usually starts with "Jesteś wybitnym analitykiem"
        
        match = re.search(r'return """(.*?)""".trimIndent\(\)', code, re.DOTALL)
        if match:
             return match.group(1)
        return ""

    @staticmethod
    def extract_audio_worker_prompt(code, mode):
        # Extract prompt from AudioWorkerTool.kt based on mode
        import re
        if mode == "narrator":
            match = re.search(r'generateNarratorSummary.*?val prompt = """(.*?)""".trimIndent\(\)', code, re.DOTALL)
        else:
            match = re.search(r'generatePodcastScript.*?val prompt = """(.*?)""".trimIndent\(\)', code, re.DOTALL)
            
        if match:
            return match.group(1)
        return ""

# ==========================================
# LLM CLIENT
# ==========================================

class LLMClient:
    def __init__(self, provider, api_key, model, settings):
        self.provider = provider
        self.api_key = api_key
        self.model = model
        self.settings = settings

    def chat(self, messages, tools=None, require_json=False):
        # Default to OpenAI Compatible (Works for OpenRouter)
        base_url = "https://openrouter.ai/api/v1" if self.provider == "openrouter" else "https://generativelanguage.googleapis.com/v1beta/openai/"
        
        client = OpenAI(base_url=base_url, api_key=self.api_key)
        
        kwargs = {
            "model": self.model,
            "messages": messages,
            "temperature": self.settings["temperature"],
            "max_tokens": self.settings["max_tokens"],
            "top_p": self.settings["top_p"]
        }
        
        if tools:
            kwargs["tools"] = tools
            
        if require_json:
            kwargs["response_format"] = {"type": "json_object"}
            
        if self.settings.get("reasoning_effort") and self.settings.get("reasoning_effort") != "default":
            eff = self.settings["reasoning_effort"]
            reasoning_payload = {"max_tokens": 0} if eff == "none" else {"effort": eff}
            kwargs["extra_body"] = {"reasoning": reasoning_payload}
        
        response = client.chat.completions.create(**kwargs)
        return response

# ==========================================
# ORCHESTRATOR ENGINE
# ==========================================

class OrchestratorEngine:
    def __init__(self, system_prompt_parts, memory_data):
        self.parts = system_prompt_parts  # Dict of sections
        self.memory = memory_data
        
    def build_system_prompt(self):
        # Reconstruct exactly like Kotlin
        prompt = []
        prompt.append(self.parts.get("identity", ""))
        prompt.append("\n\n## TOOL USAGE GUIDELINES")
        prompt.append(self.parts.get("tools", ""))
        
        if self.memory.get("user_card", "{}") != "{}":
            prompt.append("\n\n## USER CARD (Known Facts)")
            prompt.append("```json\n" + self.memory.get("user_card") + "\n```")
            
        if self.memory.get("reflective_memory"):
            prompt.append("\n\n## REFLECTIVE MEMORY (Observations)")
            prompt.append(self.memory.get("reflective_memory"))
            
        if self.memory.get("active_tasks"):
            prompt.append("\n\n## ACTIVE BACKGROUND TASKS")
            prompt.append(self.memory.get("active_tasks"))

        # Schedules
        if self.memory.get("schedules"):
             prompt.append("\n\n## SCHEDULED TASKS")
             prompt.append(self.memory.get("schedules"))

        prompt.append("\n\n## MEMORY UPDATES")
        prompt.append(self.parts.get("memory_rules", ""))
        
        # Project Management & Domain Rules (Often static or less edited)
        prompt.append("\n\n## RESEARCH PROJECT MANAGEMENT")
        prompt.append(self.parts.get("projects", ""))
        
        prompt.append("\n\n## CRITICAL DOMAIN RULES")
        prompt.append(self.parts.get("domain_rules", ""))

        return "".join(prompt)

    def extract_memory_updates(self, text):
        start_tag = "<MEMORY_UPDATE>"
        end_tag = "</MEMORY_UPDATE>"
        
        if start_tag not in text:
            return text, None
            
        start_idx = text.find(start_tag)
        end_idx = text.find(end_tag)
        
        if start_idx == -1 or end_idx == -1:
            return text, None
            
        json_str = text[start_idx + len(start_tag):end_idx].strip()
        clean_text = (text[:start_idx] + text[end_idx + len(end_tag):]).strip()
        return clean_text, json_str

try:
    import tiktoken
except ImportError:
    tiktoken = None

# ... (PromptManager class remains same)

import requests

class AzureTtsTestClient:
    def __init__(self, api_key: str, region: str):
        self.api_key = api_key
        self.region = region
    
    def build_ssml(self, text: str, voice_name: str, style: str = None) -> str:
        escaped_text = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;").replace("'", "&apos;")
        
        content = f'<mstts:express-as style="{style}">{escaped_text}</mstts:express-as>' if style else escaped_text
        
        return f"""
            <speak version='1.0' xml:lang='en-US' xmlns:mstts='https://www.w3.org/2001/mstts'>
                <voice xml:lang='en-US' xml:gender='Female' name='{voice_name}'>
                    {content}
                </voice>
            </speak>
        """.strip()

    def synthesize(self, text: str, voice_name: str, style: str = None) -> bytes:
        if not self.api_key or not self.region:
            raise ValueError("Missing azure_tts_key or azure_tts_region")
            
        ssml = self.build_ssml(text, voice_name, style)
        url = f"https://{self.region}.tts.speech.microsoft.com/cognitiveservices/v1"
        headers = {
            "Ocp-Apim-Subscription-Key": self.api_key,
            "X-Microsoft-OutputFormat": "audio-16khz-128kbitrate-mono-mp3",
            "User-Agent": "WatchBridgeTestRunner",
            "Content-Type": "application/ssml+xml"
        }
        
        response = requests.post(url, headers=headers, data=ssml.encode("utf-8"), timeout=15)
        if response.status_code == 200:
            return response.content
        else:
            raise Exception(f"Azure TTS HTTP {response.status_code}: {response.text}")

# Dynamically fetching OpenRouter Models:
@st.cache_data(ttl=3600)  # Cache models for 1 hour
def fetch_openrouter_models():
    """Fetches available models from OpenRouter API."""
    try:
        response = requests.get("https://openrouter.ai/api/v1/models")
        if response.status_code == 200:
            data = response.json()
            # Sort models: popular/big ones first or just by id
            models = [m["id"] for m in data.get("data", [])]
            # Prioritize some common ones if they exist
            priority = ["google/gemini-2.0-flash-001", "anthropic/claude-3.5-sonnet", "openai/gpt-4o"]
            models = sorted(models, key=lambda x: (x not in priority, x))
            return models
    except Exception:
        pass
    return [
        "google/gemini-2.0-flash-001",
        "anthropic/claude-3-5-sonnet",
        "openai/gpt-4-turbo",
        "mistralai/mistral-large-latest"
    ]

def count_tokens(messages, tools, model="gpt-4"):
    """
    Counts tokens for messages + tools using tiktoken or heuristic.
    """
    encoding = None
    if tiktoken:
        try:
            encoding = tiktoken.encoding_for_model(model)
        except KeyError:
            encoding = tiktoken.get_encoding("cl100k_base")
    
    if encoding:
        num_tokens = 0
        # Text/Messages
        for message in messages:
            num_tokens += 4  # every message follows <im_start>{role/name}\n{content}<im_end>\n
            for key, value in message.items():
                if isinstance(value, str):
                    num_tokens += len(encoding.encode(value))
                if key == "name":  # if there's a name, the role is omitted
                    num_tokens -= 1
        num_tokens += 2  # every reply is primed with <im_start>assistant
        
        # Tools (Approximate)
        if tools:
            tools_json = json.dumps(tools)
            num_tokens += len(encoding.encode(tools_json))
            
        return num_tokens
    else:
        # Fallback: char count / 4
        text = json.dumps(messages) + json.dumps(tools)
        return len(text) // 4

# ... (LLMClient, OrchestratorEngine remain same)

# ==========================================
# APP UI
# ==========================================

import os

CONFIG_FILE = "runner_config.json"

def load_config():
    if os.path.exists(CONFIG_FILE):
        import json
        try:
            with open(CONFIG_FILE, "r") as f:
                return json.load(f)
        except Exception:
            pass
    return {}

def save_config(cfg):
    import json
    with open(CONFIG_FILE, "w") as f:
        json.dump(cfg, f)

def main():
    st.set_page_config(page_title="Orchestrator Test Runner", layout="wide")
    st.title("🤖 Orchestrator Test Runner")

    cfg = load_config()

    # --- SIDEBAR ---
    st.sidebar.header("Configuration")
    provider = st.sidebar.selectbox("Provider", ["openrouter"], index=0)
    api_key = st.sidebar.text_input("API Key", type="password", value=cfg.get("api_key", ""))
    st.sidebar.divider()
    azure_tts_key = st.sidebar.text_input("Azure TTS Key", type="password", value=cfg.get("azure_tts_key", ""))
    azure_tts_region = st.sidebar.text_input("Azure TTS Region", value=cfg.get("azure_tts_region", "eastus"))

    available_models = fetch_openrouter_models()
    default_model_idx = 0
    saved_model = cfg.get("model", "")
    if saved_model in available_models:
        default_model_idx = available_models.index(saved_model)
    model = st.sidebar.selectbox("Model", available_models, index=default_model_idx)
    
    settings = {
        "temperature": st.sidebar.slider("Temperature", 0.0, 1.0, 0.7),
        "max_tokens": st.sidebar.number_input("Max Tokens", 100, 32768, int(cfg.get("max_tokens", 8192))),
        "top_p": st.sidebar.slider("Top P", 0.0, 1.0, 0.95),
        "top_k": st.sidebar.number_input("Top K", 1, 100, 40),
        "reasoning_effort": st.sidebar.selectbox("Reasoning Effort (Disable/Level)", 
                                                 ["default", "none", "low", "medium", "high"], 
                                                 index=["default", "none", "low", "medium", "high"].index(cfg.get("reasoning_effort", "default")))
    }

    if st.sidebar.button("💾 Save Settings"):
        save_config({
            "api_key": api_key,
            "azure_tts_key": azure_tts_key,
            "azure_tts_region": azure_tts_region,
            "model": model,
            "max_tokens": settings["max_tokens"],
            "reasoning_effort": settings["reasoning_effort"]
        })
        st.sidebar.success("Settings saved! They will load automatically on refresh.")

    st.sidebar.divider()
    st.sidebar.subheader("Tools Management")
    
    all_tool_names = [t["function"]["name"] for t in TOOLS]
    enabled_tool_names = st.sidebar.multiselect(
        "Enabled Tools (Input Filtering)",
        all_tool_names,
        default=all_tool_names
    )
    
    # Filter TOOLS based on selection
    active_tools = [t for t in TOOLS if t["function"]["name"] in enabled_tool_names]

    # Load File Content
    sys_prompt_full = PromptManager.read_file(PATH_SYSTEM_PROMPT)
    sec_identity = PromptManager.extract_section(sys_prompt_full, "Section 1")
    sec_tools = PromptManager.extract_section(sys_prompt_full, "Section 2")
    sec_memory = PromptManager.extract_section(sys_prompt_full, "Section 8")
    sec_projects = PromptManager.extract_section(sys_prompt_full, "Section 9")
    sec_rules = PromptManager.extract_section(sys_prompt_full, "Section 10")

    tab_orch, tab_research, tab_audio, tab_scenarios = st.tabs(["Orchestrator", "Deep Research", "Audio Worker", "Scenarios"])

    # --- TAB 1: ORCHESTRATOR ---
    with tab_orch:
        col1, col2 = st.columns([1, 1])
        with col1:
            st.subheader("System Prompt Sections")
            
            with st.expander("🔌 Active Tools (Definitions)", expanded=False):
                st.caption(f"Currently sending {len(active_tools)} tools to LLM.")
                st.json(active_tools)
                
            with st.expander("Identity"):
                new_identity = st.text_area("Identity", sec_identity, height=150)
            with st.expander("Tool Guidelines"):
                new_tools = st.text_area("Tools", sec_tools, height=150)
            with st.expander("Memory Rules"):
                new_memory = st.text_area("Memory", sec_memory, height=100)
            with st.expander("Project Rules"):
                new_projects = st.text_area("Projects", sec_projects, height=100)
            with st.expander("Domain Rules"):
                new_rules = st.text_area("Rules", sec_rules, height=100)

            if st.button("💾 Save System Prompt to Kotlin"):
                code = sys_prompt_full
                code = PromptManager.replace_section(code, "Section 1", new_identity)
                code = PromptManager.replace_section(code, "Section 2", new_tools)
                code = PromptManager.replace_section(code, "Section 8", new_memory)
                code = PromptManager.replace_section(code, "Section 9", new_projects)
                code = PromptManager.replace_section(code, "Section 10", new_rules)
                
                success, msg = PromptManager.save_file(PATH_SYSTEM_PROMPT, code)
                if success:
                    st.toast("Saved successfully!", icon="✅")
                    sys_prompt_full = code 
                else:
                    st.error(msg)
            
            st.divider()
            st.subheader("Memory State")
            user_card = st.text_area("User Card (JSON)", "{}", height=100)
            reflective = st.text_area("Reflective Memory", "", height=80)
            active_task = st.text_area("Active Tasks", "", height=80)

        with col2:
            st.subheader("Chat Interaction")
            if "messages" not in st.session_state:
                st.session_state.messages = []
            
            # --- TOKEN COUNTER ---
            engine_preview = OrchestratorEngine({
                "identity": new_identity, "tools": new_tools, 
                "memory_rules": new_memory, "projects": new_projects, 
                "domain_rules": new_rules
            }, {
                "user_card": user_card, "reflective_memory": reflective, "active_tasks": active_task
            })
            sys_prompt_preview = engine_preview.build_system_prompt()
            msgs_preview = [{"role": "system", "content": sys_prompt_preview}] + [
                {"role": m["role"], "content": m["content"]} for m in st.session_state.messages if m["role"] != "tool" 
            ]
            
            token_col1, token_col2 = st.columns([3, 1])
            with token_col2:
                if st.button("🔄 Refresh Tokens"):
                    pass # just rerun
            with token_col1:
                cnt = count_tokens(msgs_preview, active_tools, model)
                st.info(f"**Total Input Tokens:** {cnt} (approx)")

            st.divider()

            for msg in st.session_state.messages:
                with st.chat_message(msg["role"]):
                    st.write(msg["content"])
                    if "tool_calls" in msg:
                        st.json(msg["tool_calls"])
            
            if prompt := st.chat_input("Command..."):
                if not api_key:
                    st.error("Enter API Key first!")
                    st.stop()
                    
                st.session_state.messages.append({"role": "user", "content": prompt})
                with st.chat_message("user"):
                    st.write(prompt)
                
                # Logic
                engine = OrchestratorEngine({
                    "identity": new_identity, "tools": new_tools, 
                    "memory_rules": new_memory, "projects": new_projects, 
                    "domain_rules": new_rules
                }, {
                    "user_card": user_card, "reflective_memory": reflective, "active_tasks": active_task
                })
                
                sys_prompt = engine.build_system_prompt()
                messages = [{"role": "system", "content": sys_prompt}] + [
                    {"role": m["role"], "content": m["content"]} for m in st.session_state.messages if m["role"] != "tool" 
                ]
                
                client = LLMClient(provider, api_key, model, settings)
                
                with st.spinner("Thinking..."):
                    try:
                        resp = client.chat(messages, active_tools)
                        msg = resp.choices[0].message
                        
                        tool_calls_data = []
                        if msg.tool_calls:
                            for tc in msg.tool_calls:
                                tool_calls_data.append({
                                    "name": tc.function.name,
                                    "arguments": tc.function.arguments
                                })
                        
                        assistant_msg = {
                            "role": "assistant", 
                            "content": msg.content or "",
                            "tool_calls": tool_calls_data if tool_calls_data else None
                        }
                        st.session_state.messages.append(assistant_msg)
                        
                        with st.chat_message("assistant"):
                            if msg.content:
                                st.write(msg.content)
                            if tool_calls_data:
                                st.info("Tool Calls:")
                                st.json(tool_calls_data)
                                
                        # Check memory update
                        if msg.content:
                            _, mem = engine.extract_memory_updates(msg.content)
                            if mem:
                                st.success(f"Memory Update:\n{mem}")
                                
                    except Exception as e:
                        st.error(f"Error: {e}")

    # --- TAB 2: DEEP RESEARCH ---
    with tab_research:
        st.header("Deep Research Worker")
        
        with st.expander("Edit DeepResearchOrchestrator.kt"):
            dr_code_orig = PromptManager.read_file(PATH_DEEP_RESEARCH)
            dr_code_new = st.text_area("Full File Content", dr_code_orig, height=300)
            if st.button("Save Deep Research File"):
                success, msg = PromptManager.save_file(PATH_DEEP_RESEARCH, dr_code_new)
                if success: st.success(msg)
                else: st.error(msg)
        
        st.info("Worker simulation - Using Generic Research Prompt (Actual Prompt is in the file above)")
        
        topic = st.text_input("Research Topic")
        context_docs = st.text_area("Paste Context (Mock Scraped Data)", height=200)
        
        if st.button("Generate Report"):
             if not api_key: st.error("No API Key"); st.stop()
             
             # Extract REAL prompt template from Kotlin file
             real_prompt_template = PromptManager.extract_deep_research_prompt(dr_code_new)
             
             if not real_prompt_template:
                 st.warning("Could not extract prompt from Kotlin file. Using fallback.")
                 prompt = f"""
                 You are a research expert. Write a comprehensive report in Polish about: {topic}.
                 Based on following context:
                 {context_docs[:10000]}
                 """
             else:
                 # Populate the template variables
                 # The Kotlin template uses $originalPrompt, $legacyText, etc.
                 # Python f-strings use {}. We need to replace Kotlin variables with Python values.
                 # Simple hack: replace $variable with value.
                 p = real_prompt_template
                 p = p.replace("$currentDate", "2024-05-20")
                 p = p.replace("$originalPrompt", topic)
                 p = p.replace("$legacyProviderName", "MockProvider")
                 p = p.replace("${legacyText.take(20000)}", context_docs[:5000]) # approximate
                 p = p.replace("${legacySources.joinToString(\"\\n\") { \"- $it\" }}", "- Source 1 (Mock)\n- Source 2 (Mock)")
                 p = p.replace("${modularDocs.mapIndexed { i, doc -> \n    \"Dokument ${i+1}: ${doc.title}\\nURL: ${doc.url}\\nTreść (wycinek):\\n${doc.markdownContent.take(12000)}\\n\" \n}.joinToString(\"\\n\\n\")}", "No Modular Docs in this simple simulation")
                 p = p.replace("$groundingText", "")
                 p = p.replace("${groundingSources.joinToString(\"\\n\") { \"- $it\" }}", "")
                 
                 prompt = p

             client = LLMClient(provider, api_key, model, settings)
             with st.spinner("Writing report..."):
                 try:
                     resp = client.chat([{"role": "user", "content": prompt}])
                     st.markdown(resp.choices[0].message.content)
                 except Exception as e:
                     st.error(f"Error: {e}")

    # --- TAB 3: AUDIO ---
    with tab_audio:
        st.header("Audio Worker")
        
        with st.expander("Edit AudioWorkerTool.kt"):
            aw_code_orig = PromptManager.read_file(PATH_AUDIO_WORKER)
            aw_code_new = st.text_area("Full File Content", aw_code_orig, height=300)
            if st.button("Save Audio Worker File"):
                success, msg = PromptManager.save_file(PATH_AUDIO_WORKER, aw_code_new)
                if success: st.success(msg)
                else: st.error(msg)

        audio_mode = st.radio("Mode", ["narrator", "podcast"])
        source_text = st.text_area("Source Text (Report)", height=200)
        
        if st.button("Generate Audio"):
            if not api_key: st.error("No API Key"); st.stop()
            if not azure_tts_key or not azure_tts_region: st.error("Missing Azure TTS Configuration in sidebar."); st.stop()
            
            client = LLMClient(provider, api_key, model, settings)
            tts_client = AzureTtsTestClient(azure_tts_key, azure_tts_region)
            
            with st.spinner("Generating and synthesizing..."):
                try:
                    raw_prompt_template = PromptManager.extract_audio_worker_prompt(aw_code_new, audio_mode)
                    import re
                    
                    if not raw_prompt_template:
                        st.warning("Could not extract prompt from Kotlin file. Using fallback.")
                        if audio_mode == "narrator":
                            prompt = f"Convert this text to a narrator script (Polish):\n{source_text[:25000]}"
                        else:
                            prompt = f"Convert this text to a 2-person podcast script. Plain text, starting lines with 'Host: ' or 'Guest: ':\n{source_text[:25000]}"
                    else:
                        prompt = re.sub(r'\$\{report.*?\}', source_text[:25000], raw_prompt_template)

                    if audio_mode == "narrator":
                        resp = client.chat([{"role": "user", "content": prompt}])
                        script_text = resp.choices[0].message.content
                        st.text_area("Narrator Script", script_text, height=200)
                        audio_bytes = tts_client.synthesize(script_text, "pl-PL-MarekNeural")
                        st.audio(audio_bytes, format="audio/mp3")
                        
                    else:
                        resp1 = client.chat([{"role": "user", "content": prompt}])
                        script_text = resp1.choices[0].message.content
                        st.text_area("Pass 1 (Creative Script)", script_text, height=200)
                        
                        formatter_prompt = f"""
                        YOU ARE A STRICT DATA FORMATTER. 
                        Twoim JEDYNYM ZADANIEM jest konwersja poniższego tekstu na obiekt JSON.
                        ZAKAZANE JEST generowanie JAKIEGOKOLWIEK TEKSTU przed i po obiekcie JSON.

                        ZASADY:
                        1. Przeanalizuj poniższy tekst i podziel go na wypowiedzi z przypisaniem na przemian do ról "Host" (prowadzący) oraz "Guest" (ekspert).
                        2. BARDZO WAŻNE: Wypowiedzi muszą występować stricte NAPRZEMIENNIE. Pierwszy akapit to "Host", drugi "Guest", trzeci "Host" i tak dalej. Nie przypisuj dwóch akapitów z rzędu tej samej osobie!
                        3. W polach "text" NIE UŻYWAJ ZNAKÓW SPECJALNYCH: Usuń z tekstu wszelkie cudzysłowy ("), gwiazdki, nawiasy, myślniki. Zostaw tylko litery, spacje, kropki i przecinki.
                        4. Zamień WSZYSTKIE LICZBY na słowa, zachowując poprawność fleksyjną i kontekstową (np. zamiast 'nr 1' napisz 'numer jeden', zamiast 'w 2023 roku' napisz 'w dwa tysiące dwudziestym trzecim roku'). ŻADNYCH CYFR ARABSKICH ANI RZYMSKICH w polach text!

                        SZABLON:
                        {{
                          "lines": [
                            {{
                              "speaker": "Host",
                              "text": "Witajcie dzisiaj mamy interesujący raport"
                            }},
                            {{
                              "speaker": "Guest",
                              "text": "Dokładnie tak porozmawiajmy o tym"
                            }}
                          ]
                        }}

                        TEKST DO SFORMATOWANIA:
                        {script_text}
                        """
                        
                        resp2 = client.chat([{"role": "user", "content": formatter_prompt}])
                        json_text = resp2.choices[0].message.content
                        st.text_area("Pass 2 (JSON)", json_text, height=200)
                        
                        lines = []
                        import json
                        import re
                        try:
                            match = re.search(r'(\{.*\})', json_text, re.DOTALL)
                            clean_str = match.group(1) if match else json_text
                            data = json.loads(clean_str)
                            lines = data.get("lines", [])
                        except Exception as e:
                            st.error(f"Failed to parse JSON: {e}")
                        
                        if not lines:
                            st.error("Could not parse podcast lines. See Pass 2 output.")
                        else:
                            progress_text = "Synthesizing audio segments..."
                            my_bar = st.progress(0, text=progress_text)
                            st.info(f"Parsed {len(lines)} lines. Synthesizing...")
                            
                            final_audio = b""
                            for idx, line in enumerate(lines):
                                speaker = line.get("speaker", "Host")
                                text = line.get("text", "")
                                if not text: continue
                                # Be more forgiving with speaker names
                                is_host = speaker.lower() in ["host", "piotr", "prowadzący", "m"]
                                voice = "pl-PL-MarekNeural" if is_host else "pl-PL-ZofiaNeural"
                                
                                # Update progress bar
                                progress = (idx + 1) / len(lines)
                                my_bar.progress(progress, text=f"Synthesizing line {idx+1}/{len(lines)} ({speaker})")
                                
                                final_audio += tts_client.synthesize(text, voice)
                            
                            my_bar.empty()
                            st.audio(final_audio, format="audio/mp3")
                            st.success("Podcast Audio Ready!")

                except Exception as e:
                    st.error(f"Error during audio generation: {e}")

    # --- TAB 4: SCENARIOS ---
    with tab_scenarios:
        st.header("Automated Scenarios")
        
        col_run, col_refresh = st.columns([1, 4])
        run_clicked = col_run.button("Run Scenarios")
        
        if run_clicked:
            if not api_key: st.error("No API Key"); st.stop()
            
            try:
                scenarios = json.load(open("scenarios.json"))
            except:
                st.error("scenarios.json missing")
                st.stop()
                
            results = []
            progress = st.progress(0)
            
            engine = OrchestratorEngine({
                    "identity": new_identity, "tools": new_tools, 
                    "memory_rules": new_memory, "projects": new_projects, 
                    "domain_rules": new_rules
                }, {
                    "user_card": "{}", "reflective_memory": "", "active_tasks": ""
                })
            sys_prompt = engine.build_system_prompt()
            client = LLMClient(provider, api_key, model, settings)
            
            for i, sc in enumerate(scenarios):
                res = {"Name": sc["name"], "Status": "XYZ", "Details": ""}
                try:
                    msgs = [{"role": "system", "content": sys_prompt}, {"role": "user", "content": sc["input"]}]
                    resp = client.chat(msgs, active_tools)
                    msg = resp.choices[0].message
                    
                    expected_tool = sc.get("expected_tool")
                    actual_tools = [t.function.name for t in msg.tool_calls] if msg.tool_calls else []
                    
                    found = False
                    if expected_tool in actual_tools:
                        # CheckArgs
                        found = True
                        if "expected_args_contains" in sc:
                            exp_args = sc["expected_args_contains"]
                            # find tool call args
                            tcal = next(t for t in msg.tool_calls if t.function.name == expected_tool)
                            try:
                                actual_args = json.loads(tcal.function.arguments)
                                for k,v in exp_args.items():
                                    if k not in actual_args or v.lower() not in str(actual_args[k]).lower():
                                        found = False
                                        res["Details"] += f"Arg mismatch {k}. "
                            except:
                                found = False
                                res["Details"] += "JSON parse error. "
                                
                    if found:
                        res["Status"] = "PASS"
                    else:
                        res["Status"] = "FAIL"
                        res["Details"] += f"Exp: {expected_tool} w/ {sc.get('expected_args_contains','')}, Got: {actual_tools}"
                        
                except Exception as e:
                    res["Status"] = "ERROR"
                    res["Details"] = str(e)
                    
                results.append(res)
                progress.progress((i+1)/len(scenarios))
            
            st.dataframe(results)

if __name__ == "__main__":
    main()
