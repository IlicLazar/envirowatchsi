# SCRUM-48 – vrednotenje

| Množica | N | MAE (o. t.) | Točnost (%) | Čas (ms) |
|---|---:|---:|---:|---:|
| swimseg-test | 159 | 9.78 | 65.41 | 13.08 |

Čas vključuje branje in dekodiranje slike ter izračun napovedi. Ne vključuje omrežja.
Model SHA-256 (kanonični JSON): `758d382588479401c3702343f98ae7d9ebb8159618b3eaea297e59cad9f38900`.
Sistem: Windows-10-10.0.26300-SP0; procesor: AMD64 Family 25 Model 80 Stepping 0, AuthenticAMD; Python 3.11.9.

Lastni posnetki niso vključeni.

## swimseg-test

![Matrika zamenjav](swimseg-test-confusion.svg)

Največje absolutne napake

| ID | Referenca (%) | Napoved (%) | Napaka (o. t.) |
|---|---:|---:|---:|
| 0119 | 64.19 | 10.16 | 54.03 |
| 0118 | 51.36 | 6.00 | 45.35 |
| 0021 | 72.36 | 37.21 | 35.16 |
| 0127 | 61.71 | 94.54 | 32.83 |
| 0125 | 68.34 | 100.00 | 31.66 |
