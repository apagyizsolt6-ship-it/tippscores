# Tippscores családi szerver

A szerver 20 másodpercenként lekéri a StatPaltól az élő meccseket, és **push-értesítést** küld a család telefonjaira
(gól, gól visszavonva, piros lap, félidő, vége, kezdés). Az értesítés a Google rendszerén (FCM) érkezik, ezért zárolt
kijelzőnél is azonnal átjön. Csak azokat a meccseket figyeli, amelyeket valaki követ.

## Mit tud
- `GET  /health` – állapot (hány eszköz, utolsó sikeres kör, push-mód)
- `POST /v1/register` – eszköz regisztrálása (`token`, opcionális `prefs`)
- `POST /v1/follow` – követett meccsek / csapatok / ligák és értesítés-beállítások megadása
- `POST /v1/unregister` – eszköz törlése
- `POST /v1/test-push` – próba-értesítés egy eszköznek
A `/v1/...` hívásokhoz az `X-Family-Code` fejléc kell (a közös családi kód).

## Beüzemelés (egyszer, kb. 30 perc)
1. **Firebase-projekt:** console.firebase.google.com → Projekt létrehozása → Projektbeállítások → Szolgáltatásfiókok →
   „Új privát kulcs létrehozása”. A letöltött JSON-t nevezd át `firebase.json`-ra, és tedd ide a `server` mappába.
   (Az appos rész – `google-services.json` – külön lépés, azt az app-csomagnál kéred.)
2. **Szerver:** bérelj egy kis Linux gépet (2 GB RAM bőven elég), telepítsd rá a Dockert.
3. **Név:** igényelj ingyenes nevet a duckdns.org-on, és mutasd a szerver IP-címére.
4. Másold a `server` mappát a gépre, majd: `cp .env.example .env`, és töltsd ki (StatPal kulcs, családi kód, domain).
5. Indítás: `docker compose up -d --build`
6. Ellenőrzés: böngészőben nyisd meg `https://a-neved.duckdns.org/health` – `"ok": true` kell.

## Beüzemelés Renderen (nincs szükség SSH-ra és saját gépre)
A szervernek folyamatosan futnia kell, ezért **fizetős (Starter) példány** kell: az ingyenes 15 perc forgalom nélkül
leáll, és a helyi fájlokat (az SQLite adatbázist) is elveszti. A Starter nem áll le, és mellé csatolható tartós lemez.
1. render.com → fiók → **New → Web Service** → kösd össze a GitHub-fiókoddal, és válaszd a projekt tárolóját.
2. **Root Directory:** `server` · **Language / Runtime:** Docker · **Region:** Frankfurt · **Instance Type:** Starter.
3. **Disks → Add Disk:** Mount Path `/data`, 1 GB.
4. **Environment Variables:**
   - `STATPAL_KEY` = a StatPal kulcsod
   - `FAMILY_CODE` = a közös családi kód (hosszú, egyedi)
   - `FCM_SERVICE_ACCOUNT_FILE` = `/etc/secrets/firebase.json`
5. **Secret Files → Add Secret File:** Filename `firebase.json`, a tartalom a Firebase-ből letöltött szolgáltatásfiók-kulcs.
6. **Health Check Path:** `/health`
7. Deploy. A kapott cím (pl. `https://tippscores-server.onrender.com`) az, amit az appba a „Szerver címe” mezőbe írsz.
A DuckDNS és a Caddy ilyenkor nem kell (a Render maga adja a címet és a titkosítást).

## Helyi próba (Docker nélkül)
```
pip install -r requirements.txt
python -m unittest discover -s tests
```

## Biztonság
- A StatPal kulcs csak a szerveren van, az appban nincs.
- A családi kód nélkül egyik hívás sem működik. Ha kiszivárog, cseréld a `.env`-ben, és indítsd újra.
- A `.env` és a `firebase.json` titkos, ne kerüljön fel a GitHubra (a `.gitignore` kizárja).

## Adatforrás cseréje
A `tippserver/provider.py`-ban a `LiveProvider` az egyetlen hely, amely a StatPalt ismeri. Másik szolgáltatónál csak ezt
az osztályt kell megírni; az eseményfelismerés (`detector.py`) és a push változatlan marad.

## Közös StatPal gyorsítótár (proxy)

`GET /statpal/<StatPal útvonal>?<paraméterek>` + `X-Family-Code` fejléc. A szerver adja az `access_key`-t,
a válaszokat útvonal-típus szerinti TTL-lel tárolja (élő 15 mp, napi lista 60 mp, tabella 10 perc, csapat/játékos 6 óra, szezonlista 1 nap),
az egyidejű azonos kéréseket egyesíti, hibát nem tárol, upstream hiba esetén régi választ ad (`X-Cache: STALE`).
A `/health` `proxy` blokkja mutatja a mai upstream hívásszámot és a találati arányt.

Környezeti változók (mind opcionális): `PROXY_ENABLED` (1/0), `PROXY_DAILY_LIMIT` (0 = nincs plafon), `PROXY_CACHE_MB` (40).

## Odds-API.io ellenőrző (Tippmix / TippmixPRO)

A `ODDSAPIIO_KEY` környezeti változóba (Render → Environment) kerül az odds-api.io kulcs; az appban nincs.
`GET /v1/oddsio/check?q=<csapatnév>&n=3` + `X-Family-Code` fejléc: megkeresi a meccseket, és irodánként
(Tippmix, TippmixPRO) összegzi a piacokat (1X2, gólszám, G/G, szöglet, lap, kettős esély). Összesen legfeljebb 1+4 kérés,
10 perces gyorsítótár, 20 mp-es védelem az ismétlés ellen; a kulcs a válaszban nem szerepel.

## Tippmix / TippmixPRO szorzók az appnak (`POST /v1/tippmix`)

Törzs: `{"matches":[{"id":"…","home":"…","away":"…","ts":1797105600}]}` (legfeljebb 60 meccs) + `X-Family-Code`.
Kevés szolgáltatói kéréssel dolgozik (az ingyenes Odds-API.io keret 100/óra, 500/nap):
1. **Eseményindex:** `GET /events?bookmaker=Tippmix` és `…=TippmixPRO` (a következő 72 óra) – 2 kérés, 3 óránként. Csak olyan
   meccs szerepel benne, amelyre van Tippmix szorzó.
2. A szerver az app meccseit (csapatnevek, opcionális kezdési idő ±36 óra) az indexhez párosítja.
3. **Szorzók:** `GET /odds/multi` – 10 meccs 1 kérésből, 3 órán át gyorsítótárban.
A válasz meccsenként: `status` (`ok`, `empty`, `notfound`, `pending`, `budget`, `error`), `event`, `books` (`tippmix`, `pro`:
`x12`, `dnb`, `btts`, `totals`, `combos`, `other`, `names`). Kvótavédelem: óránként 85, naponta 450 kérés; egy hívásban legfeljebb 6
csomagos lekérés. A `/health` `tippmix` blokkja mutatja az index korát és a kvótát. Kulcs: `ODDSAPIIO_KEY` (csak a szerveren).
