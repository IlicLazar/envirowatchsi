# EnviroWatchSI za Android

V Android Studiu odpri mapo `envirowatchsi-pora` kot samostojen projekt.
Namesti Android SDK Platform 37 in zaženi konfiguracijo `app` na emulatorju
ali napravi z Androidom 8.0 ali novejšim.

Za sestavljanje iz te mape nastavi `ANDROID_HOME` na svoj Android SDK in zaženi:

```sh
./gradlew :app:assembleDebug
```

Na začetnem zaslonu so povezave do zajema podatkov, simulacije in objave
dogodkov. Objava dogodkov je še v pripravi.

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

## Pošiljanje posnetkov v analizo (SCRUM-52)

Po lokalnem shranjevanju aplikacija pošlje JPEG, čas in koordinate na
`POST /api/sky-analysis`. Na zaslonu prikaže odstotek in razred oblačnosti ali
napako. Ob neuspehu posnetek ostane lokalno shranjen. Storitev rezultat shrani
prek API-ja v MongoDB, če je model naložen.

Za lokalni preizkus zaženi API (`npm start` v `envirowatchsi-api`) in storitev
analize po navodilih v [README storitve](../envirowatchsi-urv/README.md).
Za izračun potrebuješ uteži modela SCRUM-44. Brez njih storitev vrne
`model_pending` in aplikacija prikaže obvestilo. Nato v PowerShell za napravo
ali emulator izvedi:

```powershell
adb reverse tcp:5001 tcp:5001
```

Debug aplikacija privzeto uporablja `http://127.0.0.1:5001/api/sky-analysis`.
Za drug naslov ob gradnji nastavi `-PskyAnalysisUrl=https://.../api/sky-analysis`.
Za release je naslov obvezen in mora uporabljati HTTPS.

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

V debug različici je privzeti naslov strežnika
`http://127.0.0.1:3000/api/mobile/measurements`. Pred preizkusom z lokalnim
strežnikom posreduj vrata aktivne naprave do računalnika:

```sh
adb reverse tcp:3000 tcp:3000
```

API shrani fotografije JPEG (do 5 MiB) in simulirane meritve v MongoDB.
Namizna aplikacija libGDX zadnjih 200 objav prikaže v sloju **Android**.
Za lokalni prikaz jo zaženi z `ENVIROWATCHSI_API_URL=http://127.0.0.1:3000`.
Pri fotografiji je prikazana lokacija zajema, rezultat analize oblačnosti pa nastane v ločeni storitvi.

## Simulacija podatkov (SCRUM-32)

Na začetnem zaslonu izberi **Simulacija**, nato nastavi vrsto podatka, najnižjo
in najvišjo vrednost, interval v sekundah ter lokacijo v decimalnih stopinjah.
Izbereš lahko oblačnost (`weather/clouds`, %), temperaturo
(`weather/temperature`, °C) ali vlažnost (`weather/humidity`, %). Pri odstotkih
je dovoljeni razpon od 0 do 100; pri temperaturi od −1000 do 1000 °C.

Z **Pošlji eno meritev** pošlješ eno naključno vrednost iz nastavljenega razpona.
Z **Začni simulacijo** začneš periodično pošiljanje, z **Ustavi simulacijo** pa
ga ustaviš. Prva meritev se pošlje takoj; interval lahko nastaviš od 1 do 86400
sekund. Če prejšnji zahtevek še čaka na odgovor, se naslednje pošiljanje
preskoči. Simulacija se ustavi tudi ob zapustitvi zaslona ali aplikacije.

Vsak zahtevek vsebuje izbrano temo, številčno vrednost, absolutni čas, vneseno
lokacijo in oznako `simulated=true`. Na zaslonu sta vidna uspeh ali napaka
pošiljanja. Naslov API-ja lahko vneseš na zaslonu; za različico, ki ni debug,
mora uporabljati HTTPS.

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
