# Personal AI Hub - Product Requirements Document

## 1. Streszczenie Wykonawcze

Personal AI Hub to warstwa pośrednicząca (middleware) typu "Agentic Workflow" na Androidzie 15, która zamienia smartfon w inteligentnego asystenta. System odbiera polecenia tekstowe przez HTTP (localhost), przetwarza je przez Orkiestrator z LLM w chmurze, a następnie wykonuje akcje - od prostych SMS-ów po złożone operacje RPA w aplikacjach firm trzecich.

**Kluczowa cecha**: Obsługa dwóch trybów interakcji - Dyskretnego (Superuser) i Głośnego (Senior/Home).

---

## 2. Architektura Systemu

### 2.1. Model Koncepcyjny: "Personal AI OS Layer"

System składa się z czterech głównych komponentów:

#### **Vortex (Odbiornik)**
- Lokalny endpoint HTTP w Foreground Service
- Technologia: Ktor (Netty Engine)
- Nasłuchuje na `http://127.0.0.1:8080/command`
- Przyjmuje POST z JSON: `{ "text": "...", "timestamp": ..., "user_mode": "..." }`

#### **The Brain (Orkiestrator)**
- Model LLM w chmurze (Gemini 1.5 Pro/Flash lub OpenRouter)
- Zarządza planowaniem zadań i dostępem do bazy faktów
- Funkcje:
  - Analiza intencji użytkownika
  - Context Injection (wstrzykiwanie faktów z bazy)
  - Weryfikacja kompletności danych (Strict JSON Schema)
  - Decyzja: uruchomienie Workera LUB dopytanie użytkownika
  - Uczenie się użytkownika przez budowanie pamięci

#### **The Hands (Workery)**
- Izolowane, wyspecjalizowane moduły wykonawcze
- Każdy Worker ma własny "kontrakt" (wymagane pola)
- Typy:
  - **System Workers**: SMS, Alarmy, Kalendarz, Nawigacja (Android Intents/Managers)
  - **RPA Workers**: AccessibilityService dla SkyCash, mPay, komunikatorów
  - **Feedback Worker**: TTS i powiadomienia systemowe

#### **The Sensors (Integracje)**
- Health Connect (dane zdrowotne z zegarka)
- SMS Manager
- GPS/Lokalizacja
- NotificationListenerService (odpowiedzi na komunikatory)
- Kalendarz i Alarmy

#### **AsyncTaskManager (Menedżer Zadań Asynchronicznych)**
- Zarządza długotrwałymi zadaniami w trybie fire-and-forget
- Śledzi status zadań: RUNNING / COMPLETED / FAILED
- Orkiestrator zleca zadanie i natychmiast odpowiada użytkownikowi
- Użytkownik może dopytać o status w dowolnym momencie
- In-memory ConcurrentHashMap — zadania nie przeżywają restartu procesu

#### **SchedulerManager (Menedżer Cyklicznych Zadań)**
- Zarządza powtarzalnymi zadaniami przez Android WorkManager
- Obsługuje: create / list / pause / resume / cancel
- Minimalna częstotliwość: co 15 minut (ograniczenie WorkManager)
- Orkiestrator ustawia schedulery na polecenie użytkownika

---

## 3. Stos Technologiczny

| Warstwa | Technologia | Uzasadnienie |
|---------|-------------|--------------|
| **Język główny** | Kotlin | Natywne API Androida, pełny dostęp do Accessibility Services |
| **HTTP Server** | Ktor (Netty) | Lekki, asynchroniczny, działa wewnątrz Service |
| **Baza danych** | Room Persistence Library | Lokalna baza SQL dla faktów i historii |
| **LLM** | Gemini 1.5 Pro/Flash | Function Calling, wysoka zdolność rozumowania |
| **RPA** | Accessibility Service | Automatyzacja UI zamkniętych aplikacji |
| **Zadania w tle** | WorkManager | Cykliczne workery zgodne z restrykcjami baterii |
| **TTS** | Azure Speech SDK | Wysoka jakość głosów polskich, stabilność |

---

## 4. Persony i Tryby Pracy

System przy pierwszym uruchomieniu wymusza wybór trybu (można zmienić w ustawieniach).

### Tryb A: Superuser (Discreet Mode)

**Cel**: Maksymalna efektywność bez wyciągania telefonu ("Hands-Free")

**Charakterystyka**:
- Odpowiedzi jako powiadomienia systemowe
- TTS wyłączony (chyba że słuchawki BT)
- Dla zadań RPA: wymaga odblokowanego ekranu
- Jeśli ekran zablokowany → powiadomienie: "Odblokuj telefon, aby dokończyć"

**Ograniczenia**:
- AccessibilityService wymaga odblokowanego i włączonego ekranu
- Zadania bez UI (SMS, nawigacja, API) działają przy zablokowanym ekranie
- Zadania RPA (zakup biletu) wymagają wyjęcia telefonu

### Tryb B: Senior/Home (Loud Mode)

**Cel**: Asysta dla osób nietechnicznych/słabowidzących

**Charakterystyka**:
- Telefon jako "Inteligentny Głośnik"
- Automatyczny TTS przez głośnik telefonu
- Wielki interfejs: komunikaty dużą czcionką na ekranie
- Telefon wybudza się i podgłaśnia automatycznie
- Pętla dopytywania przez głośnik

**Przykład interakcji**:
```
Senior (do zegarka): "Kup bilet na pociąg"
Telefon (głośnik): "Nie wiem dokąd. Powiedz nazwę stacji"
Senior (do zegarka): "Do Warszawy"
Telefon (głośnik): "Zrozumiałem. Bilet kupiony"
```

---

## 5. Zarządzanie Pamięcią (Memory System)

### 5.1. Struktura Bazy Danych (Room)

#### Tabela: **UserFacts** (Pamięć Długotrwała)
Przechowuje stałe informacje o użytkowniku:
- `home_address` = "Warszawa, ul. Miła 4"
- `contact_ewelina` = "+48500123456"
- `pref_transport` = "public_transport"
- `discount_type` = "student"

#### Tabela: **TaskBuffer** (Pamięć Krótkotrwała)
Historia ostatnich 5-10 tur rozmowy:
- Utrzymanie kontekstu bieżącej konwersacji
- Łączenie faktów z wielu komunikatów
- Przykład: "Kup bilet" → "Z Radomia" → [połączenie]

#### Tabela: **InteractionHistory**
Pełna historia interakcji dla uczenia się wzorców

### 5.2. Mechanizm Uczenia się Intencji

**Scenariusz: "Napisz do Eweliny"**

1. **Lookup**: Orkiestrator szuka w `UserFacts` → brak danych
2. **LLM Decision**: "Nie znaleziono kontaktu Ewelina"
3. **Clarification**: Powiadomienie: "Nie mam numeru do Eweliny. Podaj go"
4. **Learning**: Użytkownik: "Ewelina to 500 123 456"
5. **Save**: Zapis w bazie: `contact_ewelina` → `+48500123456`
6. **Retry**: Automatyczne ponowienie wysłania SMS

**Scenariusz: "Prowadź do domu"**

Context Injection w prompcie:
```
Znane fakty:
- Adres domowy: [BRAK]
- Adres pracy: Domaniewska 44, Warszawa

Użytkownik: "Prowadź do domu"
Zadanie: Jeśli brakuje danych, zapytaj. Jeśli są, zwróć JSON z akcją NAVIGATION.
```

Za pierwszym razem → zapyta "Gdzie mieszkasz?"
Za drugim razem → uruchomi nawigację

### 5.3. Context Compression

Po przekroczeniu limitu tokenów w pamięci krótkotrwałej:
- Orkiestrator streszcza historię do kluczowych faktów
- Zapisuje w pamięci długotrwałej
- Czyści TaskBuffer

---

## 6. Workery - Specjalizacja i Izolacja

### 6.1. Architektura: Brain & Hands

**Zasada**: Orkiestrator NIE klika w aplikacje - generuje tylko instrukcje dla Workerów

**Zabezpieczenie przed halucynacjami**:
- Strict Schema Validation (JSON Mode)
- Każdy Worker ma "kontrakt" - klasę danych z wymaganymi polami
- Walidacja PRZED uruchomieniem
- Jeśli brakuje danych → Worker rzuca `MissingParameterException`
- Pętla zwrotna do Orkiestratora

### 6.2. Przykładowe Workery

#### **SkyCashTrainWorker**
```kotlin
data class TrainTicketTask(
    val stationFrom: String,  // REQUIRED
    val stationTo: String,    // REQUIRED
    val date: String,         // REQUIRED
    val ticketType: String    // REQUIRED: "normal" | "reduced"
)
```

Jeśli brakuje `stationTo` → błąd → Orkiestrator: "Zrozumiałem, że chcesz bilet do Warszawy, ale nie powiedziałeś z której stacji"

#### **SkyCashBusWorker**
Osobny worker dla biletów autobusowych

#### **ShowTicketWorker**
Szybka ścieżka do wyświetlenia QR kodu ostatniego biletu

#### **SMSWorker**
Wysyłanie SMS przez `SmsManager`

#### **NavigationWorker**
Uruchomienie Google Maps przez Intent

### 6.3. Wzorzec Fire-and-Forget (Długotrwałe Workery)

Workery, które mogą trwać minuty (np. Deep Research), działają w trybie **fire-and-forget**:

1. Orkiestrator wywołuje tool `deep_research`
2. Tool waliduje parametry synchronicznie (< 1s)
3. Tool zleca badanie do `AsyncTaskManager` → dostaje `taskId`
4. Tool zwraca `ToolResult.success("Zlecono badanie, ID: abc123")` natychmiast
5. Orkiestrator odpowiada użytkownikowi: "Badanie zlecone, trwa w tle"
6. Badanie kontynuuje się w tle (5-15 min)
7. Użytkownik może zapytać o status: `list_worker_queue(task_id="abc123")`

**Orkiestrator NIE czeka na wynik** — odpowiada natychmiast.

### 6.4. Status Tracking

Orkiestrator zna status wszystkich zadań dzięki:
- **AsyncTaskManager.buildActiveTasksSummary()** → wstrzykiwane do System Prompt
- **WorkerQueueTool** → narzędzie do odpytywania statusu na żądanie użytkownika
- Każde zadanie: `taskId, workerName, description, status, createdAt, result/error`

### 6.5. Scheduler (Cykliczne Zadania)

Orkiestrator może ustawiać cykliczne uruchamianie workerów:
- **ManageSchedulerTool** → narzędzie LLM do create/list/pause/resume/cancel
- **SchedulerManager** → wrapper na Android WorkManager (PeriodicWorkRequest)
- Minimum co 15 minut (ograniczenie WorkManager)
- Orkiestrator zna listę aktywnych schedulerów (wstrzykiwana w System Prompt)

---

## 7. Accessibility Service (RPA - Computer Use)

### 7.1. Jak działa "Metoda Klikacza"

AccessibilityService ma dostęp do Node Tree (drzewa widoków) aplikacji:
- Widzi strukturę: Button, EditText, ListView
- NIE widzi pikseli - widzi komponenty UI
- Może wykonywać akcje:
  - `ACTION_CLICK` na elemencie
  - `ACTION_SET_TEXT` w polu tekstowym
  - `ACTION_SCROLL_FORWARD` do przewijania

### 7.2. Wybór Aplikacji: SkyCash

**Dlaczego SkyCash?**
- Bardziej konserwatywny UI (stabilność dla RPA)
- Identyfikatory (Resource IDs) rzadziej się zmieniają
- Teksty kotwiczne w tych samych miejscach
- Brak inwazyjnych animacji
- Obsługuje: Koleje Mazowieckie, bilety miejskie, parkingi, autostrady

**Skarbonka (Prepaid)**:
- Doładowanie portfela kwotą (np. 100 zł)
- Agent kupuje bilet bez BLIK/biometrii
- Płatność z wewnętrznego salda aplikacji

### 7.3. Logika Workera RPA

**Przykład dla SkyCash**:
1. Szukaj tekstu: "Koleje"
2. Pobierz rodzica - sprawdź czy klikalny
3. Wpisz stację: znajdź EditText z etykietą "Z:" lub "Do:"
4. Wybór płatności: przeskroluj do "Moje środki"
5. Kliknij "Zapłać"

**Obsługa problemów**:
- Dynamiczne kafelki → szukaj po tekście, nie współrzędnych
- Pop-upy → worker-handler do zamykania ("X", "Zamknij", "Później")
- Wylogowanie → rozpoznanie ekranu logowania

### 7.4. Scenariusze Computer Use

**Możliwe**:
- Zakup biletu w SkyCash/mPay
- Wysyłanie wiadomości na Messenger/WhatsApp
- Uruchomienie własnej aplikacji i kliknięcie konwersacji
- Pokazanie biletu (QR code)

**Ograniczenia**:
- Wymaga odblokowanego ekranu
- Aplikacje bankowe są chronione (ekran czarny dla Accessibility)
- Rozwiązanie: Skarbonka w aplikacji biletowej

---

## 8. Komunikacja z Komunikatorami

### 8.1. SMS
- **Automatyzacja**: 100%
- **Metoda**: `SmsManager.sendTextMessage()`
- **Wymaga**: Uprawnienie `SEND_SMS` (sideload - OK)
- **Działa w tle**: TAK (Foreground Service)

### 8.2. Telegram
- **Automatyzacja**: 100%
- **Metoda 1**: Telegram Bot API (wiadomość od bota)
- **Metoda 2**: TDLib (wiadomość z własnego konta)

### 8.3. WhatsApp/Messenger
- **Odpowiedź**: 100% przez `NotificationListenerService` (RemoteInput)
- **Inicjacja**: Częściowa przez AccessibilityService (wymaga odblokowanego ekranu)
- **Fallback**: Intent z przygotowaną wiadomością (użytkownik klika "Wyślij")

**Strategia hybrydowa**:
- SMS: pełny automat
- Telegram: pełny automat
- WhatsApp/Messenger odpowiedź: pełny automat
- WhatsApp/Messenger inicjacja: AccessibilityService lub fallback do SMS

---

## 9. Wymagania Techniczne (Android 15)

### 9.1. AndroidManifest.xml

```xml
<application android:usesCleartextTraffic="true">
    <service
        android:name=".CoreService"
        android:foregroundServiceType="dataSync|connectedDevice"
        android:exported="false" />
</application>

<uses-permission android:name="android.permission.SEND_SMS" />
<uses-permission android:name="android.permission.ACCESS_BACKGROUND_LOCATION" />
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
```

### 9.2. Kluczowe Konfiguracje

| Komponent | Ustawienie | Uwagi |
|-----------|-----------|-------|
| **Network** | `usesCleartextTraffic="true"` | Wymagane dla localhost HTTP |
| **Service** | Foreground Service | Trwałe powiadomienie |
| **Battery** | `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Whitelista |
| **Accessibility** | `packageNames="com.skycash.polska"` | Tylko docelowe apki |
| **Overlay** | `SYSTEM_ALERT_WINDOW` | Komunikaty nad innymi apkami |

### 9.3. Ominięcie Restrykcji Android 15

**Restricted Settings**:
- Po instalacji APK → opcja Accessibility będzie szara
- Rozwiązanie: Informacje o aplikacji → 3 kropki → "Allow restricted settings"

**Phantom Process Killer**:
- Ciężkie obliczenia LLM → delegacja do chmury
- Wątki z priorytetem `THREAD_PRIORITY_BACKGROUND`

**Background Service Start**:
- Nie można uruchomić Service z tła
- Rozwiązanie: Foreground Service z powiadomieniem

---

## 10. Feedback Loop (Wyjście)

### 10.1. Tryb Dyskretny
- Powiadomienia systemowe
- Krótkie, zwięzłe komunikaty
- Wibracja zegarka

### 10.2. Tryb Głośny (Senior)

**TTS (Text-to-Speech)**:
- Android TTS API (offline, polski pakiet)
- Automatyczne odtwarzanie przez głośnik
- Stream: `STREAM_ALARM` (działa nawet gdy wyciszony)
- Automatyczne podgłośnienie → komunikat → powrót do poprzedniej głośności

**Wielki Interfejs**:
- `Activity.setShowWhenLocked(true)`
- `FLAG_TURN_SCREEN_ON`
- Telefon wybudza się automatycznie
- Wielki, żółty napis na czarnym tle: "BILET KUPIONY"
- Wysoki kontrast, duża czcionka

**PowerManager & WakeLock**:
- Wybudzenie ekranu dla komunikatu
- Automatyczne wygaszenie po czasie

---

## 11. Scenariusze Użycia

### Scenariusz 1: Zakup biletu (Tryb Seniora)

```
1. Senior (do zegarka): "Kup bilet do wnuczka"
2. Orkiestrator: Sprawdza fakty → "Wnuczek = Kraków", brak godziny
3. Telefon (głośnik): "Na którą godzinę bilet do Krakowa?"
4. Ekran wybudza się, pokazuje ikonę zegara
5. Senior (do zegarka): "Na teraz"
6. Orkiestrator: Generuje JSON dla SkyCashWorker
7. Worker: Otwiera SkyCash → Kraków → "Najbliższy" → Płaci ze Skarbonki
8. Telefon (głośnik): "Gotowe. Bilet kupiony"
9. Ekran: wielki napis "GOTOWE"
```

### Scenariusz 2: SMS (Tryb Superuser)

```
1. User (do zegarka): "Napisz do Eweliny, że się spóźnię"
2. Orkiestrator: Znajduje kontakt w UserFacts
3. Orkiestrator: Generuje JSON dla SMSWorker
4. Worker: Wysyła SMS w tle
5. Powiadomienie na zegarek: "Wysłano do: Ewelina"
```

### Scenariusz 3: Nawigacja

```
1. User: "Prowadź do domu"
2. Orkiestrator: Sprawdza UserFacts → home_address
3. Worker: Uruchamia Google Maps Intent
4. Nawigacja startuje automatycznie
```

### Scenariusz 4: Poranny Briefing (Zaawansowany Worker)

**Trigger**: Zegarek wysyła "User Awake" lub heurystyka (pierwsze 50 kroków po 6:00)

**Proces**:
1. WorkManager zbiera dane:
   - Health Connect (sen, tętno)
   - Pogoda (API)
   - RSS (wiadomości lokalne/światowe)
   - Kalendarz (zadania na dziś)
   - Lista TODO
2. Orkiestrator wysyła do LLM: "Stwórz scenariusz rozmowy dwóch osób (podcast)"
3. Azure TTS generuje audio (dwa głosy asynchronicznie)
4. Łączenie w jeden plik MP3/WAV
5. MediaPlaybackService odtwarza przez głośnik (USAGE_ALARM)
6. Telefon działa jak budzik z briefingiem

---

## 12. Ryzyka i Mitygacje

### 12.1. Ekran Blokady (RPA)

**Ryzyko**: AccessibilityService nie działa przy zablokowanym ekranie

**Mitygacja**:
- Wykrycie zablokowanego ekranu
- TTS: "Odblokuj telefon, aby dokończyć zakup"
- Po odblokowaniu → worker rusza automatycznie
- Alternatywa: Smart Lock (Trusted Devices)

### 12.2. Zmiany w UI Aplikacji

**Ryzyko**: Aktualizacja SkyCash zmienia UI

**Mitygacja**:
- Worker ma mechanizm "Self-check"
- Timeout 5 sekund na znalezienie elementu
- Jeśli nie znajdzie → raportuje błąd
- Orkiestrator: "Nie mogę obsłużyć nowej wersji, kup ręcznie"

### 12.3. Halucynacje LLM

**Mitygacja**:
- Strict JSON Schema Validation
- Kontrakt Workera (wymagane pola)
- Walidacja przed uruchomieniem
- Defensive AI: priorytet dopytania nad działaniem
- Clarification Loop

### 12.4. Bateria

**Mitygacja**:
- Foreground Service (optymalizacja energii)
- WorkManager dla cyklicznych zadań
- Accessibility tylko dla docelowych apek
- Whitelista baterii

---

## 13. Plan Wdrożenia (Fazy)

### Phase 1: Skeleton
- ForegroundService + Ktor Server
- Komunikacja HTTP (localhost:8080)
- Podstawowe logowanie

### Phase 2: Brain
- Integracja z LLM API (Gemini/OpenRouter)
- Room Database (UserFacts, TaskBuffer)
- Context Injection

### Phase 3: Hands - Basic
- SMSWorker
- NavigationWorker
- TTS (Tryb Seniora)
- Powiadomienia

### Phase 4: Hands - Advanced
- AccessibilityService dla SkyCash
- RPA Workers (zakup biletu)
- NotificationListenerService (komunikatory)

### Phase 5: Refinement
- UI dla komunikatów Seniora
- Optymalizacja baterii
- Obsługa błędów
- Context Compression

### Phase 6: Advanced Workers
- Poranny Briefing
- Health Connect integration
- Cykliczne workery (OLX scraping)
- SchedulerManager z pełnym dispatch do workerów
- Notyfikacja po zakończeniu long-running task

---

## 14. Kluczowe Wyzwania Projektowe

### 14.1. Synchronizacja Stanu UI
**Problem**: Jak Orkiestrator wie, że SkyCash został otwarty?
**Rozwiązanie**: Monitoring zdarzeń `TYPE_WINDOW_STATE_CHANGED`

### 14.2. Multimodalność
**Pytanie**: Czy system powinien analizować zrzuty ekranu (Vision)?
**Odpowiedź**: Jeśli Accessibility Tree niewystarczające → rozważyć w przyszłości

### 14.3. Zasilanie
**Problem**: Balans między częstotliwością workerów a baterią
**Rozwiązanie**: WorkManager + inteligentne planowanie

---

## 15. Podsumowanie Stosu

**Aplikacja**: Kotlin, Single Activity (konfiguracja), głównie Foreground Service

**Serwer**: Ktor Netty, port 8080, bind do 127.0.0.1

**Cleartext**: Włączony dla localhost

**SMS**: SmsManager (nie Intenty UI)

**Komunikacja**: Loopback (127.0.0.1) - działa na 5G/LTE/WiFi

**Płatności**: Skarbonka SkyCash (Prepaid)

**TTS**: Azure Speech SDK + Android TTS API

**Pamięć**: Room Database (lokalna)

**LLM**: Gemini 1.5 Pro/Flash (chmura)

**RPA**: AccessibilityService (on-device)

---

## 16. Defensive AI - Strategia Bezpieczeństwa

### 16.1. Zasady

1. **Skarbonka z ograniczonymi środkami** (np. 100 zł)
2. **Precyzyjne prompty** w System Prompt
3. **Strict JSON Schema** - brak null w wymaganych polach
4. **Walidacja przed wykonaniem** - Worker sprawdza kompletność
5. **Clarification Loop** - dopytanie zamiast zgadywania
6. **Zero Confirmation** - ale tylko przy pełnych danych

### 16.2. Przykład Defensive AI

```
Użytkownik: "Kup bilet do Warszawy"

Orkiestrator wykrywa:
- Brak stacji początkowej
- Brak daty
- Brak rodzaju biletu

Akcja: ClarificationWorker (NIE SkyCashWorker)
Powiadomienie: "Z której stacji startujesz? (Radom Główny/Potkanów/Gołębiów)"
```

---

## Koniec PRD v1.0
