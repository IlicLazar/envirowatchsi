# Izbira primera uporabe in metrik

## 1. Opis primera uporabe

V projektu EnviroWatchSI smo izbrali primer uporabe ocene oblačnosti s fotografije neba.

Namen je omogočiti uporabniku, da z Android aplikacijo fotografira nebo in pridobi oceno deleža oblakov. Rezultat se shrani skupaj s časom in lokacijo zajema ter se prikaže na zemljevidu EnviroWatchSI.

## 2. Vhodni in izhodni podatki

### Vhodni podatki

- Fotografija neba.
- Čas zajema fotografije.
- Lokacija zajema fotografije.

### Izhodni podatki

Model vrne delež oblakov v odstotkih in razred oblačnosti.

| Razred | Delež oblakov |
|--------|---------------|
| Jasno | 0–10 % |
| Malo oblačno | Nad 10 % do vključno 40 % |
| Delno oblačno | Nad 40 % do vključno 70 % |
| Pretežno oblačno | Nad 70 % in manj kot 90 % |
| Oblačno | 90–100 % |

Delež oblakov se izračuna iz razmerja med številom slikovnih pik, ki predstavljajo oblake, in številom vseh slikovnih pik vidnega neba.

Rezultat opažanja vsebuje delež oblakov, razred oblačnosti, čas in lokacijo zajema.

## 3. Viri podatkov

Za pripravo metode bomo uporabili javno zbirko SWIMSEG, ki vsebuje fotografije neba in pripadajoče maske oblakov.

Za praktični preizkus bomo zbrali tudi lastne fotografije neba pri različnih stopnjah oblačnosti in osvetlitve. Fotografije bomo ročno označili.

Lastne testne fotografije bomo hranili ločeno od učnih podatkov.

## 4. Metrike vrednotenja

### 4.1 Povprečna absolutna napaka deleža oblakov (MAE)

MAE meri povprečno absolutno razliko med napovedanim in referenčnim deležem oblakov.

Formula

MAE = (1 / N) × Σ |napovedani delež − referenčni delež|

N predstavlja število testnih fotografij.

Napaka se izrazi v odstotnih točkah. Manjša vrednost pomeni natančnejšo oceno.

Primer

Če model napove 60 % oblačnosti, ročna oznaka pa znaša 70 %, je absolutna napaka 10 odstotnih točk.

### 4.2 Delež pravilno razvrščenih fotografij

Točnost razvrščanja meri, kolikšen delež fotografij je model pravilno uvrstil v enega od petih razredov oblačnosti.

Formula

Točnost = (število pravilnih razvrstitev / število vseh razvrstitev) × 100 %

Višja vrednost pomeni boljšo točnost razvrščanja.

### 4.3 Čas obdelave

Čas obdelave meri čas, ki ga strežnik potrebuje za pripravo slike in izračun rezultata modela.

Čas bomo merili v milisekundah za posamezno fotografijo in izračunali povprečje vseh meritev.

Za primerljivost bomo zabeležili tudi uporabljeno strojno opremo in nastavitve modela.

## 5. Način vrednotenja

Napovedi bomo primerjali z referenčnimi oznakami na ločenih testnih podatkih in lastnih fotografijah.

Za vsak testni primer bomo zabeležili

- referenčni delež oblakov,
- napovedani delež oblakov,
- referenčni in napovedani razred,
- čas obdelave.

Na podlagi meritev bomo izračunali MAE, točnost razvrščanja in povprečni čas obdelave.

Z matriko zamenjav bomo prikazali, med katerimi razredi se model najpogosteje zmoti.

## 6. Vključitev v EnviroWatchSI

Android aplikacija pošlje fotografijo, čas in lokacijo zajema spletni storitvi za analizo.

Storitev vrne oceno deleža oblakov in razred oblačnosti. Rezultat se prek obstoječega backenda shrani v podatkovno bazo.

V EnviroWatchSI bo opažanje prikazano na zemljevidu ob vremenskih podatkih.