# EnviroWatchSI za Android

V Android Studiu odpri mapo `envirowatchsi-pora` kot samostojen projekt.
Namesti Android SDK Platform 37 in zaženi konfiguracijo `app` na emulatorju
ali napravi z Androidom 8.0 ali novejšim.

Za sestavljanje iz te mape nastavi `ANDROID_HOME` na svoj Android SDK in zaženi:

```sh
./gradlew :app:assembleDebug
```

Na začetnem zaslonu so povezave do zajema podatkov, simulacije in objave
dogodkov. Posamezne funkcije se dodajo v naslednjih nalogah.

## Zajem s kamero (SCRUM-29)

Na začetnem zaslonu izberi **Zajem podatkov** in dovoli dostop do kamere in
lokacije. Usmeri kamero proti nebu. Ko sta predogled in sveža lokacija na voljo,
lahko izbereš **Fotografiraj** ali nastaviš interval v sekundah ter zaženeš
periodični zajem. Zajem se ustavi ob zaprtju ali zapustitvi zaslona.

Vsak zajem se shrani v zasebno mapo aplikacije `files/captures` kot JPEG in
pripadajoča datoteka JSON. Vsebuje temo `weather/sky-image`, absolutni čas UTC
ter zemljepisno širino in dolžino. Za zajem je potrebna lokacija, stara največ
dve minuti. V emulatorju nastavi lokacijo prek **Extended controls → Location**
in preveri, da je kamera omogočena v nastavitvah virtualne naprave.

Za pošiljanje na strežnik je na voljo odjemalec iz SCRUM-30. Zaslon zajema
fotografije trenutno shrani lokalno.

## Pošiljanje meritev (SCRUM-30)

`MeasurementUploadClient` pošilja podatke v ozadju prek OkHttp. Kot naslov
sprejme celotni URL prejemne poti. Zajem kamere pokliče `uploadPhoto` z
datoteko JPEG, simulacija pa `uploadSimulation` s številčno vrednostjo.
Povratni klic vrne status HTTP, telo odgovora in morebitno napako povezave.

Strežnik sprejema meritve na `POST /api/mobile/measurements`.
Oba zahtevka uporabljata `multipart/form-data` in vsebujeta `topic`,
`timestamp` (ISO 8601), `latitude` in `longitude` (decimalni stopinji).
Fotografija vsebuje še datoteko `image` in `simulated=false`. Simulirana
meritev vsebuje `value` in `simulated=true`. Uspešen sprejem vrne status 2xx.

V debug različici lahko na zaslonu **Simulacija** s tipko **Pošlji testno
meritev** preveriš pošiljanje brez senzorja. Aplikacija uporabi
`http://127.0.0.1:3000/api/mobile/measurements` in pričakuje lokalni EnviroWatchSI API na vratih 3000.
Pred preizkusom posreduj vrata aktivne naprave do lokalnega strežnika:

```sh
adb reverse tcp:3000 tcp:3000
```

API shrani fotografije JPEG (do 5 MiB) in simulirane meritve v MongoDB.
Namizna aplikacija libGDX zadnjih 200 objav prikaže v sloju **Android**.
Za lokalni prikaz jo zaženi z `ENVIROWATCHSI_API_URL=http://127.0.0.1:3000`.
Pri fotografiji je prikazana lokacija zajema, rezultat analize oblačnosti pa nastane v ločeni storitvi.

## Samodejna objava ekstremnih dogodkov (SCRUM-37)

Ob sprejemu številčne meritve s temo `weather/clouds` API pri oblačnosti
**90 % ali več** samodejno zabeleži dogodek `weather/event/extreme-cloud-cover`.
Dogodek je shranjen skupaj z meritvijo. Ponovno pošiljanje iste meritve
ne ustvari dodatnega dogodka.

`GET /api/mobile/measurements/events` vrne do 200 zadnjih samodejnih
dogodkov s temo, absolutnim časom meritve, koordinatami, vrednostjo,
pragom in oznako `simulated`. Za preizkus pošlji simulirano meritev
(`simulated=true`) s temo `weather/clouds` in vrednostjo `95` na
`POST /api/mobile/measurements`, nato preberi seznam dogodkov.
