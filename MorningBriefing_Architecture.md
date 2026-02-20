# Architektura Porannego Briefingu AI (Projekt audycji radiowej)

## 1. Koncepcja i Cel
Celem systemu jest dostarczenie w pełni zautomatyzowanego, wysoce spersonalizowanego i jakościowego "porannego briefingu" w formie osobistej audycji radiowej (podcastu). Całość jest uruchamiana bezobsługowo w momencie fizycznego przebudzenia użytkownika (wykrytego przez smartwatch). Jakość narracji i trafność informacji mają absolutny priorytet nad czasem generowania czy kosztami API.

## 2. Architektura Systemu i Delegacja Zadań

### Dylemat: Orkiestrator główny czy dedykowany Worker?
Zdecydowanie rekomendowane jest stworzenie **dedykowanego `MorningBriefingWorker`**. 
* **Dlaczego nie Orkiestrator?** Główny Orkiestrator musi pozostać zwinny. Ma za zadanie analizować intencje i zarządzać narzędziami. Wrzucenie do jego "system promptu" całego, skomplikowanego kontekstu porannego briefingu (jak ma się witać, z jakiej perspektywy mówić o pogodzie, jak analizować sen itp.) sprawi, że Orkiestrator stanie się powolny i podatny na halucynacje.
* **MorningBriefingWorker jako "Sub-Orkiestrator":** Ten worker będzie miał jeden cel. Główy Orkiestrator na hasło "użytkownik wstał" uruchomi instancję `MorningBriefingWorker`, a ten samodzielnie odpyta kalendarz, pobierze pogodę, zleci research i na końcu wyśle gotowy pakiet do `AudioWorker`a.

## 3. Strategia pozyskiwania informacji (Wbudowany Klient RSS + Tłumaczenie + Deep Research)

Aby zachować niezależność od serwerów zewnętrznych (brak VPS i płatnych czytników) oraz najwyższą jakość informacji, architektura bazuje na **Kliencie RSS wbudowanym bezpośrednio w aplikację Android**:

1. **Lokalny Agregator RSS (`RssWorkerTool`):**
   * Zamiast zewnętrznych serwisów, aplikacja na Androida posiada własny moduł działający w tle (np. z wykorzystaniem `Retrofit` i parsujący pliki XML).
   * **Zarządzanie przez Chat UI:** Użytkownik nie musi przechodzić przez skomplikowane ustawienia. Wystarczy, że wpadnie mu w oko ciekawy serwis, wkleja link w okno Chatu z dopiskiem: *"Orkiestrator, dorzuć ten kanał do moich porannych wiadomości"*, a system sam w locie dodaje go do bazy (Room / SharedPreferences) obsługiwanych RSS-ów.
   * **Działanie i Pamięć:** Przy generowaniu briefingu worker wykonuje szybkie żądania `GET` i ściąga świeży XML. Przeczytane linki/ID są zapisywane w lokalnej bazie, więc Orkiestrator nie będzie wielokrotnie dublował tego samego posta.
2. **Moduł Tłumaczenia i Redakcji:**
   * Lista surowych zagranicznych i polskich nagłówków przekazywana jest do Modelu Językowego LLM z poleceniem wybrania 3 najważniejszych, odrzucenia śmieci, przetłumaczenia na polski i zrobienia z nich ciekawych anegdot do opowiedzenia w radiu.
3. **Deep Research Worker (Głębokie nurkowanie):**
   * Jeśli agregator wyłapie nagłówek, który potężnie rezonuje z pasjami użytkownika, `MorningBriefingWorker` deleguje zadanie do `DeepResearchTool`, by przyniósł głęboką historię i kontekst z wolnego internetu, znacząco wzbogacając audycję.

## 4. Moduły Danych (Data Sources)

Modułowa budowa pozwala `MorningBriefingWorker`owi na asynchroniczne odpytanie wielu narzędzi i zebranie kontekstu:

* **Moduł Danych Biometrycznych & Treningowych (Zepp OS):** 
  * *Zegarek:* Wykrywa wybudzenie, kompiluje JSON z oceną snu. Jeśli wczoraj był trening, dorzuca parametry. Czysta analityka regeneracji.
* **Moduł Dietetyczny (Dziennik Posilków):**
  * Sprawdzenie np. przypisanego tagu dla dnia ("dzień diety", "cheat day"), by spersonalizować rekomendacje.
* **Moduł Lokalnych Wiadomości i Pogody (API / Google Maps):**
  * Wykorzystując koordynaty z telefonu (lub zaszytą na sztywno lokację), system pobiera informacje o pogodzie z komentarzem pod audycję radiową ("pamiętaj o parasolu").
  * **Wydarzenia lokalne i utrudnienia:** Narzędzie z wykorzystaniem Google Places / API map może również wygenerować raport drogowy: *"Zanim wsiądziesz w auto, uważaj na korki na drodze wylotowej przez wypadek"*.
* **Moduł Kalendarza i To-Do:**
  * Worker na podstawie pobranych zadań reorganizuje cały dzień, np. dopasowując układ sił do stanu snu.

## 5. Pamięć i Personalizacja (Long-Term Memory)

By audycja była naturalna, systemowi potrzebna jest pamięć operacyjna:
* **Profil Zainteresowań:** JSON w pamięci trwałej określający co interesuje użytkownika.
* **Shadow Buffer (Ostatnie Edycje):** `MorningBriefingWorker` musi mieć możliwość odczytu np. 3 ostatnich briefingów. Dzięki temu:
  * Nie powtórzy dwa razy tego samego newsa, jeśli "afera" ciągnie się od wczoraj. Może powiedzieć *"Wracając do wczorajszego tematu..."*.
  * Może monitorować ciągłość ("Wczoraj miałeś ten ważny projekt do zamknięcia, widzę w To-Do że odhaczone, dobra robota!").

## 6. Generowanie Scenariusza i Flow Audio

To jest klucz do uzyskania jakości "osobistej audycji":
1. Zebrany potężny JSON ze wszystkimi danymi (kalendarz, pogoda polemika, newsy długie i krótkie, sen) trafia do **Modelu Językowego (LLM) z potężnym promptem "Prezentera Radiowego"**.
2. LLM zamienia suche dane na jednolity, płynny skrypt audycji (z naturalnymi przejściami, np. *"A skoro mowa o produktywności, to po zarwanej nocy, o czym świadczy twój sen..."*).
3. Skrypt (pozbawiony markdowna - ustrukturyzowany pod TTS) przekazywany jest do `AudioWorkerTool`.
4. `AudioWorker` odpala syntezę mowy, renderuje plik audio i wysyła komendę przez `WatchBridgeService` do aplikacji Android, która *automatycznie* inicjuje odtwarzanie dźwięku w telefonie z podłączonym głośnikiem.

## 7. Podsumowanie Workflow (Krok po Kroku)

1. **Aplikacja Zepp OS** wykrywa event wybudzenia. Skrypt uruchamia się w tle, pobiera `sleep_score` i robi żądanie fetch na `localhost:8080/api/hook/morning`.
2. **Localhost Server** przyjmuje request i budzi **Orkiestratora**, przekazując dane snu.
3. Orkiestrator zleca zadanie do nowego narzędzia: `MorningBriefingWorkerTool`.
4. `MorningBriefingWorkerTool` (wewnętrznie odpytując LLMa lub poprzez kod):
   - Uruchamia `RSS/News Tool` po nagłówki.
   - Uruchamia `CalendarTool` i `ToDoTool`.
   - Uruchamia `WeatherTool`.
   - Czyta poprzednie raporty.
5. Worker łączy całość, w razie potrzeby odpala `DeepResearchTool` na jeden wybrany gorący temat, aby uzyskać detaliczny raport.
6. Worker wysyła skompletowany ładunek tekstowy przez specjalny prompt formatujący do postaci **Skryptu Radiowego**.
7. Skrypt trafia do `AudioWorkerTool`, który czyści tekst, generuje mp3.
8. `AudioWorkerTool` automatycznie triggeruje Android Playback Service - briefing zaczyna grać w sypialni.
