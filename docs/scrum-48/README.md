# SCRUM-48 – vrednotenje modela oblačnosti

[Poročilo](report.md) vsebuje meritve na 159 ločenih testnih slikah SWIMSEG,
matriko zamenjav in primere največjih napak. [CSV](swimseg-test-cases.csv)
vsebuje rezultate za vsako sliko. Fotografije in maske so v izvorni zbirki
SWIMSEG. ID v poročilu ustreza stolpcu `id` v pripravljenem manifestu.

Uporabljeni model in ID-ji učne, validacijske ter testne množice so shranjeni v
`cloud-model.json` in `split.json`. Model je bil naučen na učni množici.
Pri vrednotenju so uteži nespremenjene. Kontrolna vsota v poročilu uporablja
kanonično obliko JSON.

## Ponovitev

Pripravi SWIMSEG po [navodilih](../swimseg-preparation.md) in namesti
odvisnosti iz `envirowatchsi-urv/requirements-model.txt`. Iz korena
repozitorija zaženi naslednji ukaz s potjo do pripravljenega manifesta.
Izhodna mapa še ne sme obstajati.

```powershell
python envirowatchsi-urv/evaluate_cloud_model.py --manifest "C:\podatki\swimseg-prepared\manifest.csv" --model docs/scrum-48/cloud-model.json --output "C:\podatki\scrum48-run"
```

Skripta preveri ID-je vseh množic glede na shranjeno delitev. MAE je izražen
v odstotnih točkah, točnost je delež pravilnih razredov. Čas vključuje branje,
dekodiranje in napoved na posamezni sliki. Izključuje omrežje in nalaganje
modela. Čas je odvisen od računalnika in trenutne obremenitve.

## Lastni posnetki

Lastne fotografije z ročno določenim referenčnim deležem oblakov hrani ločeno
od učnih in validacijskih podatkov. Pripravi UTF-8 CSV, na primer

```csv
id,image,cloud_percentage
telefon-01,nebo-01.jpg,35
```

Vrednost 35 je zgolj primer zapisa. Za dejansko meritev vnesi ročno oceno
deleža v odstotkih od 0 do 100. Pot do slike je relativna glede na CSV.
Dodaj `--own-manifest "C:\podatki\lastni\labels.csv"` zgornjemu ukazu.
Rezultati bodo zapisani ločeno. Lastni posnetki v trenutnem poročilu niso
vključeni, ker označeni posnetki niso bili na voljo.
