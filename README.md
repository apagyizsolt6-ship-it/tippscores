# ⚽ TippScores

**Élő eredmények, okos tippek, tudatos fogadáskövetés – egyetlen Android appban.**

A TippScores egy magyar nyelvű focis kísérőalkalmazás: valós idejű meccsadatokat mutat, és mellé adatalapú segítséget ad a tippeléshez – a kockázat és a bankroll szem előtt tartásával. Az adatokat a StatPal V2 szolgáltatja.

## Mit tud?

- **Élő eredmények és meccslista** – gyors, folyamatosan frissülő lista ligák szerint, élő állással, kezdési időkkel, kedvencekkel.
- **Meccsoldal** – összeállítások, események, statisztikák, egymás elleni mérleg, sérültek, oddsok.
- **Csapat-, edző- és játékosprofilok**, tabellák, naptár.
- **Esélyes fül (Pro)** – a „valódi ajánlás" motor:
  - Monte Carlo szimuláció a végeredmény-eloszláshoz,
  - érték (value) számítás a piaci oddsokhoz képest,
  - tört Kelly-tét a kockázat- és bankrollkezeléshez,
  - Napi ajánlat (Top 3–5), profi tippkártyák,
  - a korábbi ajánlások naplózása és teljesítményelemzése.
- **Szelvények** – tippek követése, nyitott szelvények és kockázatuk, kezdőképernyő-widgetek.
- **Értesítések** – gólok, piros lapok, meccs előtti emlékeztetők, összeállítás-hírek, szelvény-odds változás, reggeli ajánlás; opcionális valós idejű gólkövetés.
- **Magyarított csapatnevek** (pl. Ferencváros, Zalaegerszeg) – a megjelenítésben, az adatazonosítás érintetlen marad.
- **Világos / sötét téma**, offline jelzés, beépített frissítés-ellenőrzés.
- **Indító animáció** (~12 mp, koppintásra átugorható, a Beállításokban kikapcsolható).

## Tervezési elvek

- **Stabilitás és gyors görgetés**: a nehéz számítások a főszálon kívül futnak, gyorsítótárak (memo), nincs felesleges animáció a listasorokban.
- **Kíméletes API-használat**: napi kvóták, tartós gyorsítótár, hogy kevés lekérés is elég legyen.

## Technikai háttér

Kotlin · Jetpack Compose (Material 3) · Gson · SharedPreferences · WorkManager · StatPal V2 API  
minSdk 24 · compileSdk 35 · a buildet GitHub Actions végzi (`.github/workflows/android_build.yml`).

## Fontos

Az app **tájékoztató jellegű**: a szimuláció és az ajánlások nem garantálnak nyereséget. Fogadni csak felelősséggel, a saját keretedből – 18 éven felül.
