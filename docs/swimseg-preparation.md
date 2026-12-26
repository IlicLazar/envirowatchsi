# Priprava zbirke SWIMSEG

Ta navodila opisujejo lokalno pripravo javne zbirke za projekt pri predmetu Uvod v računalniški vid. Skripta preveri fotografije, maske in metapodatke ter pripravi ločene množice za učenje, validacijo in testiranje. Vir, licenca in podatki za citiranje so navedeni v [pregledu zbirk](cloud-image-datasets.md).

## Zahteve in zagon

Potrebna sta Python 3.8 ali novejši in knjižnica Pillow:

```powershell
python -m pip install Pillow
```

Preneseno zbirko SWIMSEG razpakiramo tako, da so `images`, `GTmaps` in `metadata.csv` v isti mapi. Iz korena repozitorija lahko skripto zaženemo na primer tako:

```powershell
python scripts/prepare_swimseg.py --source ../dataset/SWIMSEG/swimseg --output ../dataset/SWIMSEG-prepared
```

Poti prilagodimo dejanski lokaciji podatkov. Izhodna mapa še ne sme obstajati; skripta obstoječih podatkov ne prepiše. Izvorna in izhodna mapa morata biti ločeni. Če izvajanje med ustvarjanjem izhodnih datotek ne uspe, izberemo novo izhodno mapo ali ročno preverimo in odstranimo nedokončani izhod.

Slike in pripravljene podatke hranimo zunaj repozitorija. Osebnih fotografij ne dodajamo v vhodno mapo SWIMSEG.

## Kaj skripta naredi

1. Preveri, da ima vsak zapis v metapodatkih natanko eno fotografijo in pripadajočo masko, da ni odvečnih slik ali mask ter da so dimenzije para enake.
2. Preveri, da so maske sivinske in vsebujejo samo vrednosti 0 in 255. Iz pregleda primerov velja **0 = nebo, 255 = oblak**.
3. Shrani kopije fotografij brez spreminjanja velikosti in pripravi maske PNG z vrednostma **0 = nebo in 1 = oblak**. Maske so namenjene modelu in so lahko v običajnem pregledovalniku videti skoraj povsem črne.
4. Iz vsake maske izračuna delež slikovnih pik, označenih kot oblak, in zabeleži predlagani razred oblačnosti. To je delež na fotografiji, ne nujno delež celotne nebesne poloble.
5. Razdeli posnetke po **datumu zajema**: vsi posnetki istega dne so v isti množici. Z določenim naključnim semenom išče približek razmerju 70 % / 15 % / 15 % ter upošteva zastopanost petih razredov. Isti vhod in privzete nastavitve dajo enako razdelitev.

Skripta ne spreminja velikosti slik, ne ustvarja dodatnih slik in ne uči modela. Morebitno spreminjanje velikosti in normalizacijo vhodnih fotografij je treba uskladiti z modelom. Pri spreminjanju velikosti mask je treba uporabiti interpolacijo najbližjega soseda, da se ohranita oznaki 0 in 1.

## Rezultat

Izhod vsebuje podmape `train`, `validation` in `test`, vsaka z mapama `images` in `masks`. Datoteka `manifest.csv` za vsak primer navaja identifikator, množico, datum in čas, relativni poti do fotografije in maske, delež oblakov ter razred. `summary.json` vsebuje število primerov, datume in porazdelitev razredov. Poti v manifestu so relativne glede na izhodno mapo.

Za trenutno preneseno zbirko in privzete nastavitve je rezultat:

| Množica | Fotografije | Delež | Datumi |
|---|---:|---:|---:|
| Učenje | 712 | 70,3 % | 11 |
| Validacija | 142 | 14,0 % | 3 |
| Test | 159 | 15,7 % | 3 |

Pri validaciji je v razredu jasno samo ena fotografija, zato rezultati za ta razred niso zanesljivi. Delitev po datumu zmanjšuje podobnost med množicami, vendar je ne more povsem izključiti. Zbirka vsebuje posnetke z ene lokacije, zato rezultat na njej sam po sebi ne potrjuje uspešnosti na fotografijah telefona.

Razredi za opis deleža oblakov so predlagani: jasno 0–10 %, malo oblačno nad 10–40 %, delno oblačno nad 40–70 %, pretežno oblačno nad 70 % in manj kot 90 %, oblačno 90–100 %. Ti slikovni razredi niso dodatne oznake v maski: maska še vedno vsebuje le nebo in oblak.

## Lastne fotografije

Lastne fotografije s telefonom je treba še zbrati in hraniti v ločeni mapi za dodatno testiranje, brez uporabe pri učenju ali validaciji. Za merjenje natančnosti bodo potrebne tudi ustrezne referenčne oznake; te še niso pripravljene.
