# EnviroWatchSI – namizni modul libGDX

V Android Studiu odpri mapo `envirowatchsi-rri` kot projekt Gradle. Za zagon
potrebuješ JDK 17. V terminalu iz te mape zaženi:

```sh
./gradlew run
```

V sistemu Windows uporabi `gradlew.bat run`. Odpre se namizno okno
EnviroWatchSI. Razred `MapScreen` je začetni zaslon, kamor dodamo izris
zemljevida in upravljanje kamere.

## Podatki o meritvah

Aplikacija v ozadju prebere meritve z obstoječih poti
`/api/meteo`, `/api/hydro` in `/api/air-quality` ter jih osveži vsakih
30 sekund. Ko se vrednosti zadnje meritve spremenijo, se oznaka postaje
za kratek čas poveča. Ob napaki ostanejo na zemljevidu zadnje uspešno
naložene meritve.

Za lokalni API nastavi osnovni naslov pred zagonom:

```sh
ENVIROWATCHSI_API_URL=http://localhost:3000 ./gradlew run
```

## Predpomnjenje zemljevida

Prenesene ploščice OpenStreetMap se shranijo v uporabnikovo mapo
`.envirowatchsi/map-tiles`, ločeno po stopnji povečave in koordinatah ploščice.
Ob ponovnem prikazu ali zagonu aplikacije se veljavne ploščice preberejo s
diska. Po poteku veljavnosti aplikacija preveri, ali je na voljo novejša različica.
Če povezava ni na voljo, uporabi shranjeno ploščico, kadar ta obstaja.

## Uporabniške nastavitve zemljevida

Aplikacija si zapomni zadnji položaj zemljevida, povečavo in vklopljene sloje
meritev. Nastavitve se shranijo lokalno za trenutnega uporabnika in se ob
naslednjem zagonu obnovijo. Ob prvem zagonu so vklopljeni vsi sloji.

## Svetli in temni način

Z gumbom v spodnjem desnem kotu uporabnik preklopi med svetlim in temnim
načinom. V temnem načinu se potemnijo zemljevid in uporabniški elementi,
oznake pa ohranijo berljiv kontrast. Izbira se shrani za naslednji zagon.

## Prikaz podatkov iz DSL

Za prikaz postaj in območij iz datoteke `.irl` iz te mape zaženi:

```sh
ENVIROWATCHSI_DSL_FILE=../envirowatchsi-dsl/examples/map-overlay.irl ./gradlew run
```

Aplikacija uporabi obstoječi DSL modul za razčlenjevanje, validacijo in
pretvorbo v GeoJSON. Vijolični kvadrati označujejo postaje, vijolične črte
pa meje območij. Primer prikazuje podatke v Ljubljani in se naloži
neodvisno od povezave z API-jem za meritve.

## Simulacija oblačnosti

Na zemljevidu klikni **Simuliraj oblake**. Prikaže se označena simulirana
meritev v Ljubljani. Z gumbom **Naslednji primer** preizkusi vseh pet razredov
oblačnosti, z gumbom **Končaj simulacijo** pa odstrani meritev.
Simulacija deluje lokalno in podatkov ne pošilja na strežnik.

## Dnevnik dogodkov in napak

Namizna aplikacija zapisuje zagon, pomembne dogodke in napake v
`~/.envirowatchsi/logs/desktop-0.log`. Zapisi vsebujejo čas, raven in opis
dogodka. Datoteke se izmenjujejo pri približno 1 MiB, hranijo pa se največ
tri datoteke na zagnani primerek aplikacije. Zapisi so vidni tudi v terminalu.

## Scenarij meritev

Klikni **Scenarij meritev**. S klikom na posamezno vrstico izberi začetno
oblačnost, ciljno oblačnost in trajanje. **Zaženi scenarij** prikaže
postopno spremembo oblačnosti v Ljubljani in ob koncu izpiše odstotek ter
razred. **Ustavi scenarij** ohrani zadnjo prikazano vrednost.
Scenarij teče lokalno, v sloju **Simulacija**.
