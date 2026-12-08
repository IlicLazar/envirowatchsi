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

Ob zagonu aplikacija v ozadju prebere meritve z obstoječih poti
`/api/meteo`, `/api/hydro` in `/api/air-quality`. Na zemljevidu je za vsak
vir prikazano število naloženih meritev ali napaka. Podatki postaj so
pripravljeni za prikaz oznak.

Za lokalni API nastavi osnovni naslov pred zagonom:

```sh
ENVIROWATCHSI_API_URL=http://localhost:3000 ./gradlew run
```
