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
