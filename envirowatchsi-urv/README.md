# Storitev za analizo oblačnosti

Iz te mape zaženi:

```sh
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements-model.txt
python -m flask --app app run --port 5001
```

Testni obrazec je na `http://127.0.0.1:5001/`. Uporabi fotografijo neba,
čas zajema in decimalne koordinate.

## HTTP vmesnik

`POST /api/sky-analysis` sprejme `multipart/form-data` s polji
`image` (JPEG ali PNG, do 5 MiB in 20 megapikslov), `timestamp`
(ISO 8601 s časovnim pasom), `latitude` in `longitude`.

```sh
curl -F 'image=@nebo.jpg' -F 'timestamp=2026-12-23T12:00:00+01:00' \
  -F 'latitude=46.55' -F 'longitude=15.64' \
  http://127.0.0.1:5001/api/sky-analysis
```

Veljaven zahtevek vrne HTTP 200 s časom v UTC, koordinatami in dimenzijami
slike. Ob zagonu storitev samodejno naloži `artifacts/scrum44/cloud-model.json`.
Za druge uteži nastavi `ENVIROWATCHSI_CLOUD_MODEL` na pot do datoteke pred
zagonom. Če je izrecno navedena datoteka nedostopna, se zagon prekine.

Z naloženim modelom odgovor vsebuje `status: analyzed`, `cloud_percentage`
in enega od [petih razredov oblačnosti](../docs/izbirametrik.md). Če privzeta
datoteka z utežmi še ne obstaja in ni nastavljena druga pot, storitev za
preizkus prenosa vrne `model_pending`; v tem primeru meritve ne shrani.

## Shranjevanje rezultata (SCRUM-49)

Storitev po uspešni analizi pošlje rezultat prek EnviroWatchSI API-ja v MongoDB.
API shrani temo `weather/clouds`, odstotek in razred oblačnosti, čas zajema,
koordinate in oznako `simulated: false`. Fotografije pri tem ne shrani.
Ponovno pošiljanje enakega rezultata ne ustvari podvojenega zapisa.

Shranjeni rezultat je na voljo na `GET /api/mobile/measurements`. Njegov
`stationId` ustreza polju `measurement_id` v odgovoru analize. Če shranjevanje
ne uspe, storitev vrne HTTP 502. Rezultat z oblačnostjo 90 % ali več sproži
obstoječi dogodek, ki je na voljo na `GET /api/mobile/measurements/events`.

Za shranjevanje morata biti zagnana EnviroWatchSI API in MongoDB. API potrebuje
`MONGO_URI`. Privzeti naslov API-ja je `http://127.0.0.1:3000`; za drug naslov
nastavi spremenljivko `ENVIROWATCHSI_API_URL` pred zagonom storitve za analizo.

## Začetni model oblačnosti

Model je logistična regresija na barvnih značilkah slikovnih pik.
Namenjen je fotografijam, na katerih kader zajema nebo. Pikslov z zgradbami
ali drevesi model posebej ne izloča.

```sh
pip install -r requirements-model.txt
python ../scripts/prepare_swimseg.py --source ~/Downloads/swimseg --output ~/Downloads/swimseg-prepared
python train_cloud_model.py ~/Downloads/swimseg-prepared/manifest.csv
```

Trening uporabi poti in razdelitev iz manifesta SCRUM-44 ter pripravljene
maske, v katerih 0 pomeni nebo in 1 oblak. Naključno vzorčenje pikslov
uporablja seme 46. Metrike se izračunajo na validacijski množici. Testne
slike in lastni posnetki ostanejo za ločeno vrednotenje.

V `artifacts/scrum44/` se shranijo delitev, uteži in validacijske metrike.
`cloud_model.load_predictor` naloži uteži in vrne funkcijo za
`create_app(predict_cloud_cover=...)`.

## Vrednotenje (SCRUM-48)

Za ločeno vrednotenje testnih slik, graf matrike zamenjav in primere napak
glej [poročilo in navodila](../docs/scrum-48/README.md).

Vir zbirke SWIMSEG je S. Dev, Y. H. Lee in S. Winkler,
*Color-based segmentation of sky/cloud images from ground-based cameras*,
IEEE JSTARS, 2017.
