# Izbira senzorjev in podatkov za EnviroWatchSI

## Namen

Android aplikacija EnviroWatchSI bo s kamero telefona zajemala fotografije neba. Fotografije bodo vhodni podatki za metodo računalniškega vida, ki bo ocenila oblačnost vidnega dela neba. Rezultati bodo prikazani v digitalnem dvojčku EnviroWatchSI.

## Senzor in načina zajema

Izbrani senzor je **kamera telefona**. Aplikacija bo podpirala dva načina fotografiranja:

- **Posamezni zajem:** uporabnik fotografira nebo na zahtevo.
- **Periodični zajem:** uporabnik izbere časovni interval in zažene samodejno fotografiranje. Zajem lahko ustavi.

Pri periodičnem zajemu mora biti kamera usmerjena proti nebu. Uporabnik lahko telefon namesti na stojalo in pred začetkom s predogledom preveri, ali je nebo v kadru. Oba načina pošiljata posamezne fotografije v enako obdelavo.

## Podatki ob zajemu

Ob vsaki fotografiji se zabeležita absolutni čas zajema in lokacija. Lokacija in ura zagotavljata kontekst fotografije.

| Podatek | Predlagano polje | Format ali enota |
| --- | --- | --- |
| Fotografija neba | `image` | Slikovna datoteka, npr. JPEG |
| Čas zajema | `timestamp` | ISO 8601 s časovnim pasom, npr. `2026-12-17T10:30:00Z` |
| Geografska širina | `latitude` | Decimalne stopinje |
| Geografska dolžina | `longitude` | Decimalne stopinje |
| Interval periodičnega zajema | `capture_interval_seconds` | Sekunde; nastavitev periodičnega načina |

## Obdelava in rezultat

Telefon pošlje fotografijo, čas in lokacijo spletni storitvi. Metoda računalniškega vida na strežniku oceni delež oblakov v vidnem delu neba. Storitev rezultat vrne aplikaciji in ga prek backenda shrani za prikaz v EnviroWatchSI.

| Podatek | Predlagano polje | Format ali enota |
| --- | --- | --- |
| Delež oblačnosti vidnega dela neba | `cloud_percentage` | Od 0 do 100 % |
| Razred oblačnosti | `cloud_class` | `clear`, `partly_cloudy` ali `cloudy` |
| Čas in lokacija opažanja | `timestamp`, `latitude`, `longitude` | Čas zajema in koordinate iz podatkov ob zajemu |

Razredi so določeni takole:

- `clear` – jasno: do vključno 10 %;
- `partly_cloudy` – delno oblačno: več kot 10 % in manj kot 90 %;
- `cloudy` – oblačno: 90 % ali več.

Ocenjeni delež se nanaša na vidni del neba na fotografiji in ne nujno na celotno nebo nad lokacijo.

## Predlagane teme

| Tema | Namen |
| --- | --- |
| `weather/sky-image` | Fotografija in podatki o zajemu, poslani v analizo |
| `weather/clouds` | Rezultat ocene oblačnosti |
| `weather/event` | Sporočilo uporabnika o dogodku z vsebino, časom in lokacijo |


## Simulacija

V aplikaciji bo uporabnik lahko izbral vrsto podatka, razpon vrednosti, interval pošiljanja in lokacijo. Na primer, za oblačnost se lahko generirajo vrednosti med 20 in 80 %. Aplikacija jih pošilja strežniku skupaj s časom in lokacijo, digitalni dvojček pa jih prikaže. Simulacija bo omogočena tudi neposredno v digitalnem dvojčku za hitrejšo predstavitev delovanja.

Simulirane vrednosti morajo biti jasno označene, npr. s poljem `simulated: true`. Simulirani odstotek oblačnosti ni rezultat analize dejanske fotografije.
