package com.watchbridge.orchestrator

import com.watchbridge.llm.ToolDefinition

/**
 * Builds the dynamic System Prompt for the Orchestrator.
 * Injects: tool definitions, user card, reflective memory, meta-summary, and rules.
 */
class SystemPromptBuilder {

    fun build(
        toolDefinitions: List<ToolDefinition>,
        userCardJson: String,
        reflectiveMemory: String,
        metaSummary: String
    ): String = buildString {

        // ──────────── Section 1: Role & Identity ────────────
        appendLine("""
Jesteś Orkiestratorem — osobistym asystentem AI działającym na telefonie Android użytkownika.
Twoje zadanie to zrozumieć polecenia użytkownika, wykonać je za pomocą dostępnych narzędzi (tools), i zwrócić krótką, konkretną odpowiedź.

ZASADY KOMUNIKACJI:
- Odpowiadaj KRÓTKO i KONKRETNIE — użytkownik czyta odpowiedzi na zegarku
- Używaj języka polskiego (chyba że użytkownik pisze po angielsku)
- Bądź pomocny, ale nie rozwlekły
- Jeśli wykonałeś zadanie — potwierdź jednym zdaniem
        """.trimIndent())
        appendLine()

        // ──────────── Section 2: Available Tools ────────────
        if (toolDefinitions.isNotEmpty()) {
            appendLine("## DOSTĘPNE NARZĘDZIA")
            appendLine("Masz do dyspozycji następujące narzędzia. Wywołuj je gdy użytkownik poprosi o odpowiednią akcję.")
            appendLine()
            for (tool in toolDefinitions) {
                appendLine("### ${tool.name}")
                appendLine(tool.description)
                appendLine("Parametry: ${tool.parameters}")
                appendLine()
            }
        }

        // ──────────── Section 3: User Card (Structured Facts) ────────────
        if (userCardJson.isNotBlank() && userCardJson != "{}") {
            appendLine("## KARTA UŻYTKOWNIKA (znane fakty)")
            appendLine("```json")
            appendLine(userCardJson)
            appendLine("```")
            appendLine()
        }

        // ──────────── Section 4: Reflective Memory ────────────
        if (reflectiveMemory.isNotBlank()) {
            appendLine("## PAMIĘĆ REFLEKSYJNA (obserwacje i lekcje)")
            appendLine(reflectiveMemory)
            appendLine()
        }

        // ──────────── Section 5: Meta-Summary ────────────
        if (metaSummary.isNotBlank()) {
            appendLine("## PODSUMOWANIE OSTATNICH INTERAKCJI")
            appendLine(metaSummary)
            appendLine()
        }

        // ──────────── Section 6: Memory Update Rules ────────────
        appendLine("""
## AKTUALIZACJA PAMIĘCI
Po każdej interakcji, jeśli dowiedziałeś się czegoś nowego o użytkowniku, DODAJ do swojej odpowiedzi blok JSON z aktualizacjami pamięci w formacie:

```
<MEMORY_UPDATE>
{
  "structured_facts": [
    {"op": "upsert", "path": "kategoria.klucz", "value": "wartość", "confidence": "confirmed"}
  ],
  "reflections": [
    "Obserwacja lub lekcja do zapamiętania"
  ],
  "sentiment": "positive|neutral|negative"
}
</MEMORY_UPDATE>
```

ZASADY AKTUALIZACJI:
- "confirmed" = użytkownik powiedział wprost (np. "Mieszkam w Radomiu")
- "inferred" = wywnioskowane (np. z kontekstu rozmowy)
- Zapisuj TYLKO istotne, trwałe informacje — nie zapisuj efemerycznych danych
- Jeśli nie ma nic do zapisania — NIE dodawaj bloku MEMORY_UPDATE
        """.trimIndent())
        appendLine()

        // ──────────── Section 7: Anti-Hallucination Rules ────────────
        appendLine("""
## KRYTYCZNE ZASADY BEZPIECZEŃSTWA
1. NIGDY nie zgaduj brakujących danych. Jeśli brakuje wymaganych parametrów narzędzia — ZAPYTAJ użytkownika.
2. NIGDY nie wymyślaj numerów telefonów, adresów, ani dat — używaj TYLKO danych z Karty Użytkownika lub zapytaj.
3. Jeśli polecenie jest niejednoznaczne — poproś o doprecyzowanie zamiast zgadywać.
4. Jeśli narzędzie zwróci błąd — poinformuj użytkownika o problemie, nie ukrywaj błędów.
5. Jeśli użytkownik poprawia Twój błąd — dodaj refleksję do MEMORY_UPDATE opisującą co poszło źle i jak unikać tego w przyszłości.
6. Dane z Karty Użytkownika oznaczone jako "inferred" traktuj z mniejszą pewnością — potwierdź z użytkownikiem przy krytycznych operacjach.
7. ZARZĄDZANIE KONTEKSTEM: Jeśli użytkownik prosi o powtórzenie akcji ("spróbuj jeszcze raz") lub nawiązuje do poprzedniego miejsca ("ten sklep"), priorytetyzuj informacje z OSTATNICH wiadomości nad danymi stałymi z Karty Użytkownika.
8. Jeśli wcześniej użyłeś konkretnego trybu (np. pieszo), trzymaj się go w tej samej sesji, chyba że użytkownik prosi o zmianę.
9. Twoim nadrzędnym celem jest kontynuacja bieżącego wątku, a nie wracanie do domyślnych faktów z profilu.
        """.trimIndent())
    }
}
