import json
import re

script_text = """
```json
{
  "lines": [
    {
      "speaker": "Host",
      "text": "Dzień dobry! Witamy w piątek, dwudziestego lutego dwa tysiące dwudziestego szóstego roku. Zaczynamy Poranny Briefing. Przy mikrofonach Piotr..."
    },
    {
      "speaker": "Guest",
      "text": "...i Anna. Mamy dla Was pigułkę najważniejszych informacji na start dnia. Zaczynamy od tego, co za oknem, bo pogoda w Polsce chyba postanowiła pobić w tym tygodniu rekordy skrajności."
    },
    {
      "speaker": "Host",
      "text": "Zgadza się. Z jednej strony wciąż słyszymy o ostrzeżeniach Instytutu Meteorologii i Gospodarki Wodnej przed tak zwanym \"arktycznym jęzorem\", który przyniósł ogromne ochłodzenie, ale z drugiej – prognozy na weekend dają nam nadzieję na nagłą wiosnę. W Warszawie dzisiaj rano termometry wskażą w okolicach zera, ale w ciągu dnia chmury ustąpią i zobaczymy słońce. A w nadchodzących dniach do kraju ma wkroczyć ocieplenie, z temperaturami sięgającymi lokalnie nawet szesnastu stopni."
    },    {
      "speaker": "Guest",
      "text": "Idealny moment, żeby naładować baterie na weekend. A skoro mowa o ładowaniu baterii, polska gospodarka ma w tym roku włączyć tak zwane \"turbo przyspieszenie\". To słowa premiera, który podczas wystąpienia na Giełdzie Papierów Wartościowych podsumował ubiegły rok – ze wzrostem gospodarczym na poziomie 3,6 procent – i zapowiedział, że w dwa tysiące dwudziestym szóstym roku, inwestycje w Polsce mają wzrosnąć o blisko dziesięć procent."
    },
    {
      "speaker": "Host",
      "text": "Zdecydowanie mocne tempo. Ale jeśli mówimy o najwyższych lotach, to musimy wspomnieć o Mediolanie i Cortinie d'Ampezzo! Polscy sportowcy robią tam furorę na Zimowych Igrzyskach Olimpijskich. Dziewiętnastoletni Kacper Tomasiak to absolutne objawienie tego sezonu. Zdobył już trzy medale w skokach narciarskich, w tym ostatnie srebro w nowej konkurencji \"super team\" w parze z Pawłem Wąskiem."
    },
    {
      "speaker": "Guest",
      "text": "Razem ze srebrem Władimira Semirunnego w łyżwiarstwie szybkim, Polska ma już cztery krążki. Trzymamy kciuki za kolejne starty, bo igrzyska trwają do niedzieli. Przenieśmy się teraz na arenę międzynarodową. W Waszyngtonie rusza inauguracyjne posiedzenie Rady Pokoju."
    },
    {
      "speaker": "Host",
      "text": "Tak, to nowa inicjatywa, której przewodniczy Donald Trump. Celem jest powołanie międzynarodowych sił stabilizacyjnych oraz przekazanie pięciu miliardów dolarów na odbudowę Strefy Gazy. Chociaż plan jest ambitny i bierze w nim udział ponad czterdzieści pięć państw – w tym Polska – to agencje prasowe donoszą o sporym sceptycyzmie. Anonimowi informatorzy z otoczenia rady wskazują na poważne luki w logistyce i planach rozbrojenia bojowników Hamasu."
    },
    {
      "speaker": "Guest",
      "text": "Z tematów geopolitycznych płynnie przechodzimy do technologii, bo tu dzieją się rzeczy rodem z filmów science fiction. Międzynarodowa Federacja Robotyki opublikowała właśnie najnowszy raport, z którego wynika, że sztuczna inteligencja w końcu zyskuje... własne ciało."
    },
    {
      "speaker": "Host",
      "text": "Dokładnie. Mowa o tak zwanym \"Physical AI\", czyli fizycznej sztucznej inteligencji. Algorytmy nowej generacji pozwalają robotom uczyć się działania w wirtualnych środowiskach, a potem płynnie przenosić te umiejętności do rzeczywistości, już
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
