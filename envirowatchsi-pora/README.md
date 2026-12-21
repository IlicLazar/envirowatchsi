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
