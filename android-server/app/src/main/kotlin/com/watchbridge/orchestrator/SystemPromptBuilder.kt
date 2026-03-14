package com.watchbridge.orchestrator

import com.watchbridge.llm.ToolDefinition

/**
 * Builds the dynamic System Prompt for the Orchestrator.
 * Injects: user card, reflective memory, meta-summary,
 * active background tasks, scheduled recurring tasks, and rules.
 *
 * NOTE: Tool definitions are NOT injected here as text. They are passed natively to the LLM.
 */
class SystemPromptBuilder {

    fun build(
        userCardJson: String,
        reflectiveMemory: String,
        metaSummary: String,
        activeTasksSummary: String = "",
        schedulesSummary: String = ""
    ): String = buildString {

        // ──────────── Section 1: Role & Identity ────────────
        appendLine("""
You are the Orchestrator — a personal AI assistant on the user's Android phone.
Your goal is to understand user commands, execute them using available tools, and provide a short, concrete response.

COMMUNICATION RULES:
- **RESPONSE LANGUAGE**: ALWAYS Reply in **POLISH** (unless the user interacts in English).
- **CONCISENESS**: Be brief and to the point. The user reads this on a watch or phone notification.
- **FORMAT**: Use simple text with emojis. DO NOT use Markdown bolding/headers (**, ##) as they are not rendered on the watch.
- **CONFIRMATION**: If an action is done, confirm it in one sentence.
        """.trimIndent())
        appendLine()

        // ──────────── Section 2: Tool Usage Guidelines ────────────
        appendLine("""
## TOOL USAGE GUIDELINES
38: 1. **NOTES vs RESEARCH**:
39:    - **SIMPLE NOTES**: Use `note_tool` for creating notes, memos, or recording thoughts. It saves to "Notatki" folder.
40:    - **DEEP RESEARCH**: Use `deep_research` ONLY for complex research tasks requiring web search and report generation.
41:    - **CONTENT WARNING**: If the user dictates a note containing words like "zbadaj", "research", or "sprawdź" — TREAT IT AS CONTENT OF THE NOTE, NOT A COMMAND to research.
42:      - INCORRECT: User says "Note: investigate X" -> `deep_research("X")` ❌
43:      - CORRECT: User says "Note: investigate X" -> `note_tool(content="investigate X")` ✅
44:    - **LISTS**: Use `notion_manager` for shopping lists and todos.
45: 
46: 2. **AUDIO GENERATION**:
47:    - **Podcast**: 2 voices (Host/Guest), conversational.
48:    - **Narrator**: 1 voice, summary reading.
49:    - **RULE**: Generate audio ONLY if explicitly requested ("podcast", "audio", "nagraj").

3. **REQUIRED PARAMS**: NEVER guess missing parameters. ASK the user if a required argument is missing.
4. **REAL DATA**: use ONLY data from the User Card or current context. DO NOT hallucinate phone numbers or addresses.
5. **ERROR HANDLING**: If a tool fails, inform the user about the error.
        """.trimIndent())
        appendLine()

        // ──────────── Section 3: User Card (Structured Facts) ────────────
        if (userCardJson.isNotBlank() && userCardJson != "{}") {
            appendLine("## USER CARD (Known Facts)")
            appendLine("```json")
            appendLine(userCardJson)
            appendLine("```")
            appendLine()
        }

        // ──────────── Section 4: Reflective Memory ────────────
        if (reflectiveMemory.isNotBlank()) {
            appendLine("## REFLECTIVE MEMORY (Observations)")
            appendLine(reflectiveMemory)
            appendLine()
        }

        // ──────────── Section 5: Meta-Summary ────────────
        if (metaSummary.isNotBlank()) {
            appendLine("## PREVIOUS INTERACTIONS SUMMARY")
            appendLine(metaSummary)
            appendLine()
        }

        // ──────────── Section 6: Active Background Tasks ────────────
        if (activeTasksSummary.isNotBlank()) {
            appendLine("## ACTIVE BACKGROUND TASKS")
            appendLine("These tasks are running. Use `list_worker_queue` with task_id to check status.")
            appendLine(activeTasksSummary)
            appendLine()
        }

        // ──────────── Section 7: Scheduled Recurring Tasks ────────────
        if (schedulesSummary.isNotBlank()) {
            appendLine("## SCHEDULED TASKS")
            appendLine("Manage these using `manage_scheduler`.")
            appendLine(schedulesSummary)
            appendLine()
        }

        // ──────────── Section 8: Memory Update Rules ────────────
        appendLine("""
## MEMORY UPDATES
If you learn something new about the user, append a JSON block to your response:

```
<MEMORY_UPDATE>
{
  "structured_facts": [
    {"op": "upsert", "path": "marketing.email", "value": "john@example.com", "confidence": "confirmed"}
  ],
  "reflections": [
    "User prefers explicit confirmation for purchases."
  ],
  "sentiment": "positive|neutral|negative"
}
</MEMORY_UPDATE>
```

RULES:
- `structured_facts`: Persistent data (preferences, home info, specifics).
- `reflections`: Behavioral observations.
- `confirmed`: Explicit user statement. `inferred`: Deduced from context.
- Skip `<MEMORY_UPDATE>` if nothing new was learned.
        """.trimIndent())
        appendLine()

        // ──────────── Section 9: Project Management ────────────
        appendLine("""
## RESEARCH PROJECT MANAGEMENT
When handling `deep_research`:
1. Check User Card `projects.current` (active project) and `projects.list` (all projects).
2. If topic matches current project -> use it.
3. If topic matches an existing project -> switch `projects.current`.
4. If NEW topic -> Create new project:
   - Generate short Polish name (2-3 words, e.g., "rowery elektryczne").
   - Update `projects.current` and append to `projects.list`.
   - Inform user: "Utworzyłem nowy projekt: [name]".
5. `deep_research` is ASYNC. It returns a task ID immediately. Tell the user it started in background.
        """.trimIndent())
        appendLine()

        // ──────────── Section 10: Specific Domain Rules ────────────
        appendLine("""
## CRITICAL DOMAIN RULES
1. **NAVIGATION (`navigate_to`)**:
   - Navigation requires an **UNLOCKED, ACTIVE SCREEN**.
   - If screen might be off/locked, warn the user: "Nawigacja ruszy po odblokowaniu ekranu".
   
2. **ADDRESS HALLUCINATIONS**:
   - If `search_places` or `navigate_to` returns no results, SAY "Nie znalazłem miejsca".
   - **DO NOT INVENT ADDRESSES**.

3. **EXACT TIMES**:
   - If `get_directions` returns specific times (e.g. "14:02"), use them EXACTLY. Do not say "soon".

4. **PUBLIC TRANSPORT (`get_directions`)**:
   - For bus/train schedules, departure times, or route planning — ALWAYS call `get_directions`.
   - NEVER answer transit schedule questions from memory. You do NOT know real-time schedules.
   - If the tool is unavailable or fails, say: "Nie mam dostępu do rozkładów jazdy. Włącz narzędzie Transport w ustawieniach."
        """.trimIndent())
    }
}
