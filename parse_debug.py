import json
import re

json_str = """
{
  "lines": [
    {
      "speaker": "Host",
      "text": "W dzisiejszym Porannym Briefingu Piotr i Anna rozmawiają o skrajnościach pogodowych w Polsce, od arktycznego jęzora po wiosenne ocieplenie."
    },
    {
      "speaker": "Guest",
      "text": "Premier zapowiada turbo przyspieszenie inwestycji o 10 procent, a polscy sportowcy brylowali na igrzyskach: Kacper Tomasiak zdobył srebro, podobnie jak Władimir Semirunny."
    },
    {
      "speaker": "Host",
      "text": "W Waszyngtonie rusza Rada Pokoju z planem przekazania pięciu miliardów dolarów na odbudowę Strefy Gazy, mimo obaw o luki w planach rozbrojenia."
    },
    {
      "speaker": "Guest",
      "text": "Sztuczna inteligencja zyskuje fizyczne formy, a roboty uczą się bez ręcznego programowania, masowo trafiając do logistyki."
    },
    {
      "speaker": "Host",
      "text": "ONZ na Szczycie Wpływu AI apeluje o miliardowy fundusz, ostrzegając przed jeszcze większymi globalnymi nierównościami."
    }
  ]
}
"""

try:
    print("Trying load")
    parsed = json.loads(json_str)
    print("Success load", parsed.keys())
except Exception as e:
    print("Failed load", e)

