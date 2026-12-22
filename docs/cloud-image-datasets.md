# Zbiranje posnetkov neba

Za projekt pri predmetu Uvod v računalniški vid zbiramo fotografije neba in pripadajoče oznake za segmentacijo oblakov. Namen je oceniti delež oblakov na fotografiji ter rezultat uporabiti pri določanju razreda oblačnosti.

## SWIMSEG

- **Vir:** [Singapore Whole sky IMaging SEGmentation Database](https://malea.winkler.site/swimseg.html)
- **Vsebina:** 1.013 fotografij delov neba velikosti 600 × 600 slikovnih pik in pripadajoče binarne maske neba in oblakov.
- **Zajem:** Singapur, od oktobra 2013 do julija 2015.
- **Struktura:** mapa `images` vsebuje fotografije, mapa `GTmaps` pa pripadajoče maske; na primer `0001.png` in `0001_GT.png`. Datoteka `metadata.csv` vsebuje podatke o posameznih posnetkih, med drugim datum in čas zajema.
- **Dostop:** navodila za prenos se pridobijo prek obrazca na strani zbirke.
- **Licenca:** [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/) — uporaba zahteva navedbo avtorjev in je omejena na nekomercialne namene.

SWIMSEG je naveden v delovnem načrtu in je predlagan kot osnovna zbirka za pripravo metode. Končna izbira in delitev podatkov za učenje, validacijo in testiranje se določita pri nadaljnjem delu.

Pri uporabi zbirke je treba navesti naslednji vir:

> S. Dev, Y. H. Lee in S. Winkler, »Color-based segmentation of sky/cloud images from ground-based cameras,« IEEE Journal of Selected Topics in Applied Earth Observations and Remote Sensing, let. 10, št. 1, str. 231–242, 2017.

## Dodatna možnost: Almería

- **Vir:** [All-Sky Imager Cloud Segmentation Dataset Almería, različica 1.0.1](https://zenodo.org/records/16647156), DOI: [10.5281/zenodo.16647156](https://doi.org/10.5281/zenodo.16647156).
- **Vsebina:** 818 slik celotnega neba in pripadajočih segmentacijskih mask, velikosti 512 × 512 slikovnih pik; 770 slik je namenjenih učenju in validaciji, 48 pa testiranju.
- **Zajem:** Almería v južni Španiji.
- **Oznake:** maske razlikujejo nebo in nizke, srednje ter visoke oblake. Za binarno segmentacijo lahko tri oznake oblakov združimo; območje zunaj veljavnega vidnega polja je treba izključiti iz izračuna.
- **Licenca:** [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) — pri uporabi je treba navesti avtorje in vir.

Zbirka je dodatna možnost za primerjavo ali nadaljnje delo. Fotografije so zajete s širokokotnimi kamerami, zato se razlikujejo od fotografij s telefona.

## Lastne fotografije in nadaljnja priprava

- Lastne fotografije neba bomo še zbrali s telefonom pri različnih stopnjah oblačnosti in svetlobnih razmerah.
- Lastne fotografije bodo ločene od podatkov za učenje in validacijo ter namenjene praktičnemu testiranju na slikah iz telefona.
- Pri delitvi javnih podatkov je treba upoštevati izvor in čas posnetkov, da se tesno povezani ali zelo podobni posnetki ne znajdejo hkrati v učni in testni množici.
- Za vrednotenje deleža oblačnosti bodo potrebne ustrezne referenčne oznake; način označevanja in natančna delitev podatkov bosta določena pri predobdelavi.

Zbirke slik se hranijo ločeno od repozitorija. V njem so navedeni viri in navodila za pridobitev podatkov.
