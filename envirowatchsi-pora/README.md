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
