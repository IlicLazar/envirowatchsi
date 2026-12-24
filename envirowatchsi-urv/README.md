# Storitev za analizo oblačnosti

Iz te mape zaženi:

```sh
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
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
slike. Dokler model ni priključen, je `status` enak `model_pending`, polji
`cloud_percentage` in `cloud_class` pa sta `null`. Storitev slik in odgovorov
ne shranjuje.

Model poveži z `create_app(predict_cloud_cover=napovej)`. Funkcija `napovej`
prejme dekodirano sliko Pillow v RGB z upoštevano orientacijo EXIF in vrne
odstotek od 0 do 100. Storitev nato vrne `status: analyzed` ter določi
enega od [petih razredov oblačnosti](../docs/izbirametrik.md).

## Začetni model oblačnosti

Model je logistična regresija na barvnih značilkah slikovnih pik.
Namenjen je fotografijam, na katerih kader zajema nebo. Pikslov z zgradbami
ali drevesi model posebej ne izloča.

```sh
pip install -r requirements-model.txt
python train_cloud_model.py ~/Downloads/swimseg
```

Skript uporabi pare iz map `images` in `GTmaps`. Bele pike maske pomenijo
oblak. Za začetni preizkus razdeli slike po dnevih zajema z začetnim semenom
46. Rezultate izračuna na validacijski množici. Testna množica ostane
ločena, lastni telefonski posnetki pa niso vključeni. To delitev je treba
uskladiti s končno pripravo podatkov pri SCRUM-44.

V `artifacts/` se shranijo delitev, uteži in validacijske metrike.
`cloud_model.load_predictor` naloži uteži in vrne funkcijo za
`create_app(predict_cloud_cover=...)`.

Vir zbirke SWIMSEG je S. Dev, Y. H. Lee in S. Winkler,
*Color-based segmentation of sky/cloud images from ground-based cameras*,
IEEE JSTARS, 2017.
