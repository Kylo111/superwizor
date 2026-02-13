# Pamięć Orkiestratora – Analiza Architektury i Rekomendacja

> **Dokument**: Research & Decision  
> **Data**: 2026-02-13  
> **Projekt**: Personal AI Hub  
> **Scope**: Wyłącznie Orkiestrator (Workery bezstanowe)

---

## Spis Treści

1. [Kontekst i Wymagania](#1-kontekst-i-wymagania)
2. [Porównanie Podejść](#2-porównanie-podejść)
3. [Czy Embeddingi Są Potrzebne?](#3-czy-embeddingi-są-potrzebne)
4. [Analiza Mem0 i Alternatyw](#4-analiza-mem0-i-alternatyw)
5. [Model ChatGPT Memory jako Inspiracja](#5-model-chatgpt-memory-jako-inspiracja)
6. [Rekomendowana Architektura](#6-rekomendowana-architektura)
7. [Mechanizmy Obronne](#7-mechanizmy-obronne)
8. [Decyzja Końcowa i Stos Technologiczny](#8-decyzja-końcowa-i-stos-technologiczny)

---

## 1. Kontekst i Wymagania

### Profil użycia Orkiestratora
- **Tryb pracy**: Fire-and-forget (przyjmij → wykonaj → powiadom)
- **Intensywność**: Niska (kilka–kilkanaście interakcji dziennie)
- **Skuteczność**: Musi być wysoka – nie może halucynować, nie może wymyślać brakujących danych
- **Platforma bazy**: Android (Room/SQLite)
- **LLM**: W chmurze (Gemini / OpenRouter) — frontier model
- **Budżet kontekstowy**: Orkiestrator ~50k tokenów (user card + definicje Workerów + bieżąca konwersacja)

### Co Orkiestrator musi pamiętać
| Kategoria | Przykłady | Charakter |
|-----------|-----------|-----------|
| **Fakty tożsamościowe** | Adres domowy, kontakty, zniżki, login SkyCash | Ustrukturyzowane, rzadko się zmieniają |
| **Preferencje użytkownika** | Transport publiczny, ulubione filmy, kuchnia włoska | Pół-strukturyzowane |
| **Ulubione miejsca** | Restauracje, sklepy, adresy bywane | Ustrukturyzowane z kategorią |
| **Styl komunikacji** | Krótkie/szczegółowe odpowiedzi, formalny/nieformalny | Luźne notatki |
| **Doświadczenia (Lessons Learned)** | "Użytkownik poprosił o bilet do Warszawa Centralna ale chodziło o Warszawa Służew" | Narracyjne, kontekstowe |
| **Sentyment i feedback** | "Użytkownik był niezadowolony z raportu o pogodzie – za krótki" | Luźne, narracyjne |
| **Kontekst bieżącej sesji** | Ostatnie 5-10 tur rozmowy | Efemeryczne |
| **Meta-podsumowanie historii** | "Użytkownik głównie używa systemu do biletów i SMS-ów" | Streszczenie |

---

## 2. Porównanie Podejść

### A) Klasyczny Room (ustrukturyzowane tabele SQL)

| ✅ Zalety | ❌ Wady |
|-----------|---------|
| Natywne dla Androida, zero dodatkowych zależności | Sztywna struktura – trudno przechowywać luźne obserwacje |
| Compile-time safety (Room + Kotlin) | Nie nadaje się do przeszukiwania semantycznego |
| Szybkie, deterministyczne zapytania | Skalowanie schemy z nowymi typami wiedzy wymaga migracji |
| Małe zużycie zasobów | Orkiestrator musi znać dokładne klucze, by znaleźć dane |
| ACID — niezawodne transakcje | |

**Werdykt**: Świetne do *faktów strukturyzowanych* (kontakty, adresy, preferencje kategorialne). Niewystarczające samodzielnie dla luźnych obserwacji i nauki z doświadczeń.

### B) Embeddingi + Baza Wektorowa (RAG)

| ✅ Zalety | ❌ Wady |
|-----------|---------|
| Semantyczne wyszukiwanie – "znajdź co wie o Warszawie" | **Wymaga modelu embeddingowego** (w chmurze lub lokalnie) |
| Skaluje się na duże ilości wiedzy | Dodatkowa latencja i koszty API na każdą interakcję |
| Naturalne dla dokumentów/narracji | Na Androidzie brak natywnych lekkich baz wektorowych |
| Standardowy wzorzec RAG | Przy małej bazie (kilkaset faktów) — **overkill** |
| | Opaque – trudno debugować "dlaczego to znalazł/nie znalazł" |
| | Contradictory facts mogą prowadzić do halucynacji |

**Werdykt**: Dla Twojego projektu **nie jest potrzebne**. Przy ~50k kontekstowym i niskiej intensywności użycia, cała wiedza o użytkowniku zmieści się w context window bez RAG.

### C) Graf Wiedzy (Knowledge Graph)

| ✅ Zalety | ❌ Wady |
|-----------|---------|
| Doskonałe dla relacji między encjami | Złożoność implementacji (schema, traversal, update) |
| Multi-hop reasoning (A→B→C) | Brak natywnych lekkich bibliotek na Androida |
| Eksplicytne relacje = mniejsze ryzyko halucynacji | Overkill dla profilu jednego użytkownika |
| Świetne, gdy masz setki encji powiązanych | Wymaga specjalistycznej bazy (Neo4j, Memgraph – serwer) |

**Werdykt**: **Zbyt skomplikowane** dla Twojego przypadku. Graf wiedzy ma sens, gdy masz sieci relacji (np. CRM, social graph). Personal assistant dla jednego użytkownika to nie ten przypadek.

---

## 3. Czy Embeddingi Są Potrzebne?

### Krótka odpowiedź: **NIE**

### Dlaczego:

1. **Objętość danych**: Nawet po roku intensywnego użycia, wiedza o jednym użytkowniku to ~5-15 stron tekstu. Frontier modele (Gemini 1.5 Pro) mają 1M+ tokenów kontekstu, a Ty planujesz ~50k. **Cała User Card zmieści się bezpośrednio w prompcie**.

2. **Charakter zapytań**: Orkiestrator nie przeszukuje bazy dokumentów. On potrzebuje konkretnych faktów ("jaki adres domowy?", "jaki numer Eweliny?"). To klasyczny lookup klucz→wartość, nie semantic search.

3. **Koszty i latencja**: Każdy embedding to dodatkowe API call (latencja ~200-500ms + koszt). Przy fire-and-forget, każda milisekunda opóźnienia to minus do UX.

4. **Ryzyko halucynacji z RAG**: Przy małej bazie, RAG może retrieveować irrelewantny kontekst, co paradoksalnie *zwiększa* halucynacje zamiast je zmniejszać.

5. **Debugowalność**: Gdy Orkiestrator źle zrozumie preferencję, z Room/JSON/MD możesz łatwo zobaczyć *co dokładnie dostał*. Z embeddingami – to czarna skrzynka.

### Kiedy embeddingi miałyby sens (na przyszłość):
- Gdybyś miał **setki stron dokumentów** do przeszukiwania (np. instrukcje workerów, dokumentację)
- Gdyby system obsługiwał **wielu użytkowników** i musiał cross-reference'ować ich dane
- Gdyby historia interakcji wynosiła **miliony wpisów** i nie dałoby się jej streścić

**Dla single-user personal assistanta z frontier LLM — embeddingi to overengineering.**

---

## 4. Analiza Mem0 i Alternatyw

### Mem0

| Aspekt | Ocena dla Twojego projektu |
|--------|---------------------------|
| **Co robi** | Automatycznie wyciąga, konsoliduje i zwraca fakty z konwersacji |
| **Mocne strony** | Model-agnostic, self-improving, 90%+ oszczędność tokenów vs pełny kontekst |
| **Self-hosted** | Tak – wspiera Ollama, SQLite do historii, Qdrant lokalnie do embeddingów |
| **Android** | ❌ Brak SDK na Androida/Kotlin. Python/Node.js only |
| **Wymagania** | Potrzebuje LLM + model embeddingowy (choćby lokalny) |
| **Werdykt** | **Nie nadaje się bezpośrednio**. Koncepcyjnie inspirujący, ale wymaga infrastruktury niekompatybilnej z Android-native |

### MemOS
- Open-source "Memory OS" dla LLM
- Multi-modal memory, tool memory
- ❌ Python-only, preview quality, nie nadaje się na produkcję mobilną

### Letta (dawniej MemGPT)
- Zaawansowany agent framework z wbudowaną pamięcią
- ❌ Ciężki, serwerowy, Python-only
- Koncepcyjnie ciekawy (self-editing memory), ale overengineered dla Twojego use case

### **Wniosek**: Żaden z tych frameworków nie działa natywnie na Androidzie. Ale **ich koncepcje można zaadaptować** i zaimplementować prosto w Kotlin + Room.

---

## 5. Model ChatGPT Memory jako Inspiracja

ChatGPT implementuje pamięć w sposób, który jest **idealną inspiracją** dla Twojego Orkiestratora:

### Jak ChatGPT buduje kontekst (w uproszczeniu):

```
┌─────────────────────────────────────────┐
│           CONTEXT WINDOW LLM            │
│                                         │
│  1. System Prompt (definicje Workerów)  │
│  2. User Memory (persistent facts)   ← KARTA UŻYTKOWNIKA  │
│  3. Recent Conversations Summary      ← META-HISTORIA    │
│  4. Session Metadata                  ← tryb, czas, lokalizacja │
│  5. Current Session Messages          ← bieżąca rozmowa  │
│                                         │
└─────────────────────────────────────────┘
```

### Kluczowe obserwacje:
1. **User Memory = ustrukturyzowane fakty** wstrzykiwane do każdej wiadomości. Nie vector search, nie graf — po prostu lista faktów w prompcie.
2. **Podsumowania historii** zamiast pełnej historii — kompresja kontekstu.
3. **LLM sam decyduje** co zapisać jako nowy fakt — nie developer programuje reguły wyciągania.
4. **Trade-off świadomy**: Szybkość (pre-computed injection) over Precision (complex retrieval).

### To jest dokładnie to, czego potrzebujesz!

---

## 6. Rekomendowana Architektura

### 🏗️ System "Dual Card + Experience Log"

Proponuję architekturę opartą na **trzech filarach pamięci**, wszystkie w Room/SQLite:

---

### Filar 1: **Structured User Card** (JSON w Room)

Ustrukturyzowane fakty — to, co Orkiestrator **wie na pewno**.

```json
{
  "identity": {
    "name": "Krzysztof",
    "home_address": "Radom, ul. Potkanów 12/3",
    "work_address": "Warszawa, Domaniewska 44",
    "discount_type": "student"
  },
  "contacts": {
    "ewelina": { "phone": "+48500123456", "relation": "partnerka", "preferred_channel": "sms" },
    "mama": { "phone": "+48600789012", "relation": "matka", "preferred_channel": "whatsapp" }
  },
  "transport": {
    "preferred_mode": "public_transport",
    "home_station": "Radom Główny",
    "work_station": "Warszawa Służewiec",
    "skycash_balance_approx": 75.00,
    "default_ticket_type": "normalny"
  },
  "places": {
    "restaurants": [
      { "name": "Trattoria Roma", "address": "Radom, Żeromskiego 5", "cuisine": "włoska" }
    ],
    "shops": [
      { "name": "Biedronka", "address": "Radom, Potkanów 15", "type": "spożywczy" }
    ]
  },
  "interests": {
    "movies": ["sci-fi", "thriller"],
    "tv_shows": ["Black Mirror", "Breaking Bad"],
    "hobbies": ["elektronika", "programowanie"],
    "diet": "bez_laktozy"
  },
  "communication_style": {
    "verbosity": "concise",
    "formality": "casual",
    "preferred_language": "pl",
    "humor": true
  }
}
```

**Implementacja w Room**:
- Tabela `UserCard` z kolumną `category` (STRING), `key` (STRING), `value` (TEXT/JSON)
- Lub jedna kolumna `json_blob` (TEXT) z pełnym JSONem
- **Zalecam combo**: tabela Key-Value dla szybkiego lookup + pełny JSON kompilowany przy starcie

**Rozmiar**: ~2-5k tokenów nawet po kilku miesiącach użycia. **Mieści się z zapasem w kontekście.**

---

### Filar 2: **Reflective Memory Card** (Markdown w Room)

Luźne obserwacje, przemyślenia, wyuczone lekcje — to, co Orkiestrator **zaobserwował i wnioskuje**.

```markdown
## Preferencje komunikacji
- Użytkownik preferuje krótkie, konkretne odpowiedzi bez zbędnych wyjaśnień
- Nie lubi powtórzeń — raz wyjaśniony temat nie powinien być tłumaczony ponownie
- Reaguje pozytywnie na humor w odpowiedziach

## Doświadczenia (Lessons Learned)
- [2026-01-15] Bilet "do Warszawy" — użytkownik miał na myśli Warszawa Służew, nie Centralna. ZAWSZE dopytuj o konkretną stację w Warszawie.
- [2026-01-20] Raport pogodowy był za krótki. Użytkownik oczekuje min. 3 zdania z prognozą na dziś + jutro.
- [2026-02-01] Użytkownik prosił o SMS do Eweliny — ale chodziło o Telegram, nie SMS. Ewelina preferuje Telegram.

## Sentyment i uwagi
- Użytkownik denerwuje się, gdy system powtarza pytania o dane, które już podał
- Pozytywnie reaguje na szybkie, bezbłędne wykonanie zadania
- Lubi, gdy system sam domyśla się kontekstu na podstawie historii

## Wzorce zachowań
- Najczęściej korzysta z systemu rano (7-9) i wieczorem (17-19)
- Bilety kolejowe kupuje w piątki (Radom → Warszawa) i niedziele (powrót)
- Listy zakupów zwykle dyktuje w sobotę rano

## Zainteresowania
- Ostatnio zainteresowany kursami IoT (ESP32)
- Regularnie pyta o wyniki Radomienia Radom
- Lubi podcasty o technologii i AI
```

**Implementacja w Room**:
- Tabela `ReflectiveMemory` z kolumną `content` (TEXT) — cały Markdown
- Alternatywnie: osobne rekordy z `category`, `entry`, `timestamp`
- **Zalecam**: Jeden duży blob Markdown, aktualizowany przez LLM po każdej sesji

**Rozmiar**: ~3-10k tokenów. **Mieści się w kontekście.**

---

### Filar 3: **Session Context + Meta-Summary**

```
┌────────────────────────────────────────┐
│        SESSION CONTEXT (TaskBuffer)    │
│                                        │
│  Ostatnie 5-10 tur rozmowy (raw)       │
│  ← Efemeryczne, usuwane po sesji       │
│                                        │
├────────────────────────────────────────┤
│        META-SUMMARY (InteractionLog)   │
│                                        │
│  Podsumowanie ostatnich N sesji:       │
│  "W ostatnim tygodniu:"               │
│  - Kupił 3 bilety kolejowe            │
│  - Wysłał 5 SMS-ów (3x Ewelina)      │
│  - Dodał 2 pozycje do listy zakupów   │
│  - Jeden błąd: źle rozpoznana stacja  │
│                                        │
└────────────────────────────────────────┘
```

**Implementacja w Room**:
- Tabela `TaskBuffer`: sesja bieżąca, FIFO, max 10 rekordów
- Tabela `InteractionHistory`: pełna historia (nie trafia do kontekstu LLM)
- Tabela `MetaSummary`: jedno pole TEXT z rolling summary, aktualizowane co N sesji

---

### 📋 Pełna struktura kontekstu wysyłanego do LLM:

```
SYSTEM PROMPT:
  [Definicje Workerów i ich kontrakty JSON Schema]
  [Reguły bezpieczeństwa: nie halucynuj, dopytuj przy braku danych]
  [Instrukcje aktualizacji pamięci]

USER CARD (JSON):
  [Structured User Card — ~2-5k tokenów]

REFLECTIVE MEMORY (MD):
  [Reflective Memory Card — ~3-10k tokenów]

META-SUMMARY:
  [Podsumowanie ostatnich interakcji — ~500-1k tokenów]

SESSION CONTEXT:
  [Bieżące tury rozmowy — ~1-5k tokenów]

USER MESSAGE:
  [Aktualne polecenie użytkownika]
```

**Łączny rozmiar kontekstu**: ~10-25k tokenów (z zapasem do 50k). ✅

---

### 🔄 Cykl życia pamięci (po każdej sesji):

```
             ┌──────────────────┐
             │  USER MESSAGE    │
             └────────┬─────────┘
                      │
                      ▼
        ┌──────────────────────────┐
        │    ORKIESTRATOR (LLM)    │
        │                          │
        │  Input:                  │
        │  - Structured Card       │
        │  - Reflective Memory     │
        │  - Meta-Summary          │
        │  - Session Context       │
        │  - User Message          │
        │                          │
        │  Output:                 │
        │  1. Akcja (worker/odpowiedź)│
        │  2. Memory Updates:      │
        │     - new_facts: [...]   │  ← nowe fakty do Structured Card
        │     - new_reflections: [...] │  ← nowe obserwacje do Reflective Memory  
        │     - sentiment: "positive" │  ← sentyment interakcji
        │                          │
        └──────────────────────────┘
                      │
                      ▼
        ┌──────────────────────────┐
        │   MEMORY UPDATE LOGIC    │
        │   (Kotlin, nie LLM)      │
        │                          │
        │  1. Merge new_facts      │
        │  2. Append reflections   │
        │  3. Update TaskBuffer    │
        │  4. Periodic:            │
        │     - Compress Meta      │
        │     - Trim Reflective    │
        └──────────────────────────┘
```

### Kluczowy element: **LLM aktualizuje własną pamięć**

W output Orkiestratora (obok akcji workera / odpowiedzi) powinien być **structured JSON z aktualizacjami pamięci**:

```json
{
  "action": {
    "type": "SEND_SMS",
    "worker": "SMSWorker",
    "params": { "to": "+48500123456", "message": "Będę za 15 min" }
  },
  "memory_updates": {
    "structured_facts": [
      { "op": "upsert", "path": "contacts.ewelina.preferred_channel", "value": "sms" }
    ],
    "reflections": [
      "Użytkownik wysyła SMS do Eweliny średnio 2x dziennie — to ważny kontakt"
    ],
    "sentiment": "neutral"
  }
}
```

To pozwala LLM na **samodzielne decydowanie, co jest warte zapamiętania**, bez konieczności programowania reguł ekstrakcji.

---

## 7. Mechanizmy Obronne

### 7.1. Anti-Hallucination dla brakujących danych

**Problem**: Użytkownik: "Kup bilet do Warszawy" — Warszawa ma wiele stacji.

**Rozwiązanie**: System Prompt musi zawierać:
```
CRITICAL RULE: Jeśli jakiekolwiek WYMAGANE pole w kontrakcie Workera jest nieznane 
lub niejednoznaczne, NIE WOLNO CI go zgadywać. MUSISZ wywołać ClarificationWorker 
i dopytać użytkownika.

NIGDY nie wybieraj "domyślnej" opcji bez eksplicytnego potwierdzenia użytkownika,
chyba że ta domyślna opcja jest zapisana w Structured User Card (np. home_station).
```

**Dodatkowe zabezpieczenie**: Walidacja w Kotlinie — Worker sprawdza kompletność JSON **zanim** dotknie UI. `MissingParameterException` wraca do Orkiestratora.

### 7.2. Uczenie się na błędach (Experience Accumulation)

**Problem**: Orkiestrator kupił bilet na Warszawa Centralna, ale użytkownik chciał Służew.

**Mechanizm**:
1. Użytkownik wyraża niezadowolenie: "Nie, nie Centralna! Służew!"
2. LLM wykrywa negatywny sentyment → `sentiment: "negative"`
3. LLM generuje `reflection`:
   - `"[2026-02-13] BŁĄD: Bilet na Warszawa Centralna zamiast Służew. Użytkownik pracuje na Służewcu. ZASADA: Gdy cel=Warszawa i jest dzień roboczy, domyślna stacja = Warszawa Służewiec."`
4. Reflection trafia do Reflective Memory Card
5. **Przy następnym zapytaniu o Warszawę**, Orkiestrator widzi tę refleksję w kontekście i nie powtórzy błędu

### 7.3. Sentyment i feedback loop

**W System Prompt Orkiestratora**:
```
Po każdej interakcji oceń sentyment użytkownika:
- "positive": użytkownik zadowolony, zadanie wykonane poprawnie  
- "neutral": standardowa wymiana, brak emocji
- "negative": niezadowolenie, korekta, frustracja

Gdy sentyment = "negative":
1. Przeproś krótko
2. Wygeneruj reflection opisującą CO poszło źle i JAK unikać tego w przyszłości
3. Jeśli to dotyczy brakujących danych — zaktualizuj Structured Card o nowy fakt
```

### 7.4. Ochrona przed rozrostem pamięci

```
SCHEDULE (co 7 dni lub co 50 sesji):
1. LLM dostaje Reflective Memory + pełną InteractionHistory
2. Prompt: "Streść refleksje, usuń nieaktualne, zachowaj lekcje. 
   Max 3000 tokenów."
3. Wynik zastępuje obecną Reflective Memory
4. InteractionHistory starsze niż 30 dni → kompresja do MetaSummary
```

---

## 8. Decyzja Końcowa i Stos Technologiczny

### ✅ Rekomendacja: **Pure Room (SQLite) + Dual Card + LLM-driven Updates**

| Aspekt | Decyzja | Uzasadnienie |
|--------|---------|-------------|
| **Baza danych** | Room (SQLite) | Natywne, lekkie, ACID, zero dodatkowych zależności |
| **Embeddingi** | ❌ **NIE** | Overkill — cała wiedza mieści się w context window |
| **Graf wiedzy** | ❌ **NIE** | Overengineering dla single-user → seria tabel |
| **Mem0 / MemOS** | ❌ **NIE** (inspiracja) | Brak Android SDK, wymaga embeddingów, zbyt ciężki |
| **Structured Card** | ✅ JSON w Room | Fakty, kontakty, preferencje — deterministyczny lookup |
| **Reflective Memory** | ✅ Markdown w Room | Lekcje, sentyment, luźne obserwacje — narracyjne |
| **Session Buffer** | ✅ Room (FIFO) | Krótkotrwały kontekst rozmowy |
| **Meta-Summary** | ✅ Room (TEXT) | Rolling summary historii |
| **Memory Updates** | LLM-driven | LLM sam decyduje co zapisać po każdej sesji |
| **Kompresja** | Periodyczna (LLM) | Co 7 dni streszczanie Reflective Memory |
| **Model LLM** | Gemini 1.5 Pro/Flash | Duży context window, function calling, JSON mode |

### 📐 Schemat Room Database

```
┌─────────────────────┐
│   UserCard          │  ← Structured facts (JSON Key-Value)
│   - id (PK)         │
│   - category        │  "contacts", "transport", "interests"...
│   - key             │  "ewelina_phone", "home_address"...
│   - value (TEXT)     │  JSON lub plain text
│   - confidence      │  "confirmed" | "inferred"
│   - updated_at      │
└─────────────────────┘

┌─────────────────────┐
│   ReflectiveMemory  │  ← Luźne obserwacje i lekcje (Markdown blob)
│   - id (PK)         │
│   - content (TEXT)   │  Pełny Markdown
│   - version          │  Inkrement przy aktualizacji
│   - compressed_at    │  Kiedy ostatnio LLM streścił
│   - token_count      │  Szacunek tokenów
└─────────────────────┘

┌─────────────────────┐
│   TaskBuffer        │  ← Bieżąca sesja (FIFO)
│   - id (PK)         │
│   - role             │  "user" | "assistant"
│   - content (TEXT)   │
│   - timestamp        │
│   - session_id       │
└─────────────────────┘

┌─────────────────────┐
│   InteractionHistory│  ← Pełna historia (nie trafia do LLM)
│   - id (PK)         │
│   - user_message     │
│   - assistant_action │
│   - worker_used      │
│   - sentiment        │  "positive" | "neutral" | "negative"
│   - success          │  Boolean
│   - timestamp        │
└─────────────────────┘

┌─────────────────────┐
│   MetaSummary       │  ← Rolling summary historii
│   - id (PK)         │
│   - content (TEXT)   │  "W ostatnim miesiącu..."
│   - period_start     │
│   - period_end       │
│   - updated_at       │
└─────────────────────┘
```

### 📦 Zewnętrzne zależności

| Komponent | Biblioteka | Czy wymaga chmury? |
|-----------|-----------|-------------------|
| Baza danych | Room (Android Jetpack) | ❌ Lokalny |
| Serialization | kotlinx.serialization | ❌ Lokalny |
| LLM | Gemini API / OpenRouter | ✅ Chmura |
| Embeddingi | — | **Nie potrzebne** |
| Graf wiedzy | — | **Nie potrzebne** |
| Mem0 / RAG | — | **Nie potrzebne** |

---

## Podsumowanie Kluczowych Decyzji

1. **Embeddingi NIE** — przy ~50k kontekstowym i niskiej intensywności, cała wiedza mieści się directly w prompcie. RAG dodałby złożoność bez wartości.

2. **Graf wiedzy NIE** — overengineering. Relacje (kontakty, miejsca) da się modelować w prostym JSON. Single-user ≠ graf.

3. **Dual Card TAK** — JSON dla faktów (deterministyczny, szybki lookup) + Markdown dla refleksji (naturalny dla LLM, czytelny dla debugowania).

4. **LLM-driven memory TAK** — Model sam decyduje co warte zapamiętania po każdej interakcji. Inspiracja: ChatGPT Memory.

5. **Ochrona przed halucynacją** — triple-layer: (1) System Prompt rules, (2) Worker Contract validation w Kotlin, (3) Reflective Memory z lekcjami z błędów.

6. **Kompresja TAK** — periodyczne streszczanie Reflective Memory + rolling MetaSummary. Zapobiega rozrostowi kontekstu.

> **Architektura jest prosta, natywna, debugowalna i wystarczająca.** Jeśli w przyszłości okaże się, że baza wiedzy rośnie ponad 50k tokenów (mało prawdopodobne dla single-user), wtedy można rozważyć dodanie embeddingów jako warstwa wyszukiwania. Na ten moment — YAGNI (You Ain't Gonna Need It).
