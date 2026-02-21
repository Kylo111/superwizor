# Product Context

Personal AI Hub (Watch Bridge) to middleware na Androidzie 15 zamieniający smartfon w inteligentnego asystenta. System odbiera polecenia tekstowe przez HTTP (localhost), przetwarza je przez Orkiestrator z LLM w chmurze, a następnie wykonuje akcje - od prostych SMS-ów po złożone operacje RPA w aplikacjach firm trzecich.

## Kluczowe Koncepcje

**Vortex (Odbiornik)**: Lokalny endpoint HTTP w Foreground Service na porcie 8080

**The Brain (Orkiestrator)**: Model LLM w chmurze (Gemini/OpenRouter) zarządzający planowaniem zadań i dostępem do bazy faktów. Orkiestrator to one-shot sesja - odpowiada w sekundach i kończy działanie po odpowiedzi.

**The Hands (Workery)**: Izolowane moduły wykonawcze. Lekkie workery (SMS, alarmy, kalendarz) działają synchronicznie. Ciężkie workery (deep research) działają fire-and-forget przez AsyncTaskManager.

**AsyncTaskManager**: Kolejka in-memory dla długotrwałych zadań w tle. Zadania nie przeżywają restartu procesu.

**SchedulerManager**: Wrapper na Android WorkManager dla cyklicznych zadań (minimum co 15 minut).

## Zasady Defensive AI

- Strict JSON Schema Validation - brak null w wymaganych polach
- Walidacja przed wykonaniem - Worker sprawdza kompletność
- Clarification Loop - dopytanie zamiast zgadywania
- Orkiestrator NIE czeka na długotrwałe zadania - odpowiada natychmiast z task ID

## Pamięć (Memory System)

**UserFacts**: Pamięć długotrwała (adres domowy, kontakty, preferencje)
**TaskBuffer**: Pamięć krótkotrwała (ostatnie 5-10 tur rozmowy)
**InteractionHistory**: Pełna historia dla uczenia się wzorców

System uczy się przez Context Injection - jeśli brakuje danych, pyta użytkownika i zapisuje w bazie.
