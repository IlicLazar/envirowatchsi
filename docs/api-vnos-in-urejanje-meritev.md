# Vnos in urejanje meritev prek API-ja

API podpira vnos in urejanje meteoroloških, hidroloških in zračnih meritev.
Za pisanje je potreben veljaven JWT uporabnika z vlogo `admin` v glavi
`Authorization: Bearer <token>`. Telo zahtevka je JSON.

| Vrsta | Vnos | Urejanje |
|---|---|---|
| Vreme | `POST /api/meteo` | `PUT /api/meteo/:id` |
| Vode | `POST /api/hydro` | `PUT /api/hydro/:id` |
| Zrak | `POST /api/air-quality` | `PUT /api/air-quality/:id` |

Primer vnosa vremena:

```json
{
  "stationName": "Ljubljana",
  "latitude": 46.06,
  "longitude": 14.51,
  "measuredAt": "2026-12-18T14:00:00Z",
  "temperature": 4.5,
  "humidity": 78
}
```

Pri vnosu so obvezna polja `stationName` ter za vreme `temperature` in
`humidity`, za vode `riverName`, za zrak pa `airQualityIndex` (sprejet je tudi
`aqi`). Dodatna polja za vreme so `windSpeed`, `windDirection` in
`precipitation`, za vode `waterLevel` in `waterFlow`, za zrak pa `pm10`,
`pm2_5`, `o3`, `co` in `so2`.

`measuredAt` je čas ISO 8601 s časovnim pasom. Če ga pri vnosu izpustimo,
baza uporabi trenutni čas. Koordinati pošljemo skupaj. API iz njiju pripravi
GeoJSON lokacijo za prikaz na zemljevidu in iskanje v okolici.

Pri urejanju pošljemo samo polja, ki jih želimo spremeniti, na primer
`{"temperature": 5.2}`. Za spremembo lokacije pošljemo obe koordinati.
Uspešen vnos vrne HTTP 201, urejanje HTTP 200. Neveljavni podatki vrnejo
HTTP 400, manjkajoč zapis HTTP 404. Brez veljavnega žetona API vrne HTTP 401,
brez skrbniške vloge pa HTTP 403.

Po uspešnem zapisu API počisti predpomnilnik ustrezne vrste meritev in objavi
dogodek WebSocket.
