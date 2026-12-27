# dpmbinfo-fixxed – DPMBinfo nativní (Rust core + Kotlin Views)

Minimalistická nativní verze aplikace DPMBinfo (nativní rewrite původní Flutter aplikace,
Rust core + Kotlin Views). Vzhled a chování vychází z původní
Flutter aplikace (barvy, fonty OpenSans, ikonový font DpmbIcons, rozložení obrazovek),
ale běh je čistě nativní: síť, cache a vyhledávání v Rustu (`libdpmb_core.so`),
UI v Kotlinu (Android Views) a mapy přes Google Maps SDK.

## Výsledek

| Soubor | ABI | Velikost |
|---|---|---|
| `../build/DPMBinfo-native-arm64.apk` (a kopie `../DPMBinfo-native.apk`) | arm64-v8a | ~4,5 MB |
| `../build/DPMBinfo-native.apk` | arm64-v8a + x86_64 (emulátor) | ~6,3 MB |

Oba APK jsou podepsané debug klíčem (`assembleRelease` se `signingConfig = debug`),
minifikované R8 + shrinkResources.

Start na emulátoru (x86_64 s překladačem): cold start ~0,7–1,0 s (i offline),
na telefonu je to ještě rychlejší. Offline se aplikace otevře normálně bez
hlášky; chyba se ukáže až při hledání spojení / načítání dat.

## Co aplikace umí

- **Spodní navigace (4 záložky):** Domů, Vyhledat, Šalinkarta, Více.
- **Domů:** aktuality (výstrahy) z `/alerts`, formulář hledání spojení (Odkud/Kam,
  čas odjezdu/příjezdu, prohození). Bez loga, bez „Buy ticket“, bez „Moje jízdenky“,
  bez draka/onboardingu.
- **Vyhledat:** stejný formulář + Pokročilé vyhledávání (bezbariérové, vozíčkáři,
  jen přímé spojení, průjezdní zastávka „Přes“). Výběr zastávky s našeptávačem
  přesně podle původní appky: jen veřejné zastávky ze serveru (`isPublic`), hledání
  po počátečních písmenech slov bez diakritiky („nem b“ = slovo začínající Nem
  a další začínající B), „Moje poloha“, oblíbené a seznam podle vzdálenosti.
  Nastavení času je spodní bottom sheet s kolečky (Datum / hodina / minuta) a
  přepínačem Odjezd/Příjezd jako v originále. Výsledky spojů vypadají jako v
  originále („Nalezené spojení“, karty s odpočtem „Za N min“, čas/ vzdálenost,
  mapa, řádek linky s dopravním ikonou, „Poloha“, obsazenost, nízkopodlažnost,
  barevná časová osa zastávek, Včas/zpoždění, automatické načítání dalších spojů
  při scrollu, stažení dřívějších spojů potáhnutím dolů na začátku seznamu,
  horizontálním swipem na kartě jde měnit úsek spoje na předchozí/následující
  odjezd (bez otevření detailu), a když už dnes žádný spoj není, nabídne se
  další den se štítkem „Zítřejší spoje“; karta „Nenalezeno žádné spojení“
  s tlačítkem „Vyhledat znovu“).
  Detail („Detail cesty“) zobrazuje celou trasu linky se zastávkami, časy,
  zónami, značkami zastávek a zvýrazněným úsekem cesty; mezi spoji se dá
  swipovat vlevo/vpravo (další/předchozí spoj, případně se dotáhnou další z API)
  (při swipu za poslední dnešní spoj se načte i první spoj dalšího dne)
  a trasa jde otevřít na Google mapě (polyline).
- **Šalinkarta (Travel card):** Brno iD přihlášení (e-mail/heslo, přepínání
  viditelnosti hesla), uložení účtů, přehled šalinkaret z `tickets_per_carrier`
  rozdělený na platné / před platností / neplatné se stavem a odpočtem,
  offline cache posledních jízdenek, detail s QR kódem (`eocjmk://` + token)
  včetně zvětšení/zmenšení, mazání účtů. Přihlašovací údaje i cache jízdenek jsou
  šifrované přes Android Keystore (AES-GCM), zobrazené jízdenky lze ukládat jen
  do zařízení. Aplikace denně upozorní na šalinkartu, která vyprší dnes nebo zítra
  (notifikace vyžaduje oprávnění na Androidu 13+).
- **Více:** Aktuální odjezdy (kompletní seznam zastávek, výběr zastávky + odjezdy
  podle stanovišť, oblíbené zastávky a skupiny oblíbených zastávek až po 3
  zastávky, ikony klimatizace/nízkopodlažnosti/obsazenosti, auto-refresh 30 s),
  Poloha vozidel (Google mapa, **šipkové značky podle směru jízdy**, filtr podle typu
  vozidla / čísel linek / nízkopodlažnosti a přepínače zobrazení zpoždění+konečné,
  čísla kurzu a čísla vozu, info panel, detail vozidla, refresh 10 s),
  Seznam vozidel (hledání vozidla/kurzu včetně historie a hlášky „nikdy nebyl
  zaznamenán“, filtr typu/linky/nízkopodlažnosti, řazení podle linky/čísla vozu/
  konečné/zpoždění vzestupně i sestupně, detail vozidla včetně fotky, technických
  dat a historie s názvem zastávky a poslední známou polohou),
  Mimořádné události a Změny v dopravě (formátovaný HTML text, kliknutím na kartu
  mapa místa), Nastavení (jazyk Čeština/English, typ mapy, vymazat cache).
- **Jazyk:** čeština/angličtina (výchozí podle jazyka systému, přepínatelné v Nastavení).

## Optimalizace dat

- Zastávky a linky (`/stops`, `/lines`, `/linealiases`) se stáhnou jednou a uloží se
  jako kompaktní TSV cache (`filesDir/stops.tsv`, `lines.tsv`) na 7 dní; vyhledávání
  a vzdálenosti se počítají v Rustu, do Kotlinu jde jen omezený počet výsledků.
- `pathToNextStop` (trasa pro mapu) je v odpovědi API jen ~600 kB; mapa se proto
  otevírá na vyžádání a polyline se skládá z dostupných bodů trasy, případně ze
  souřadnic zastávek. Běžné hledání spojení nestahuje zbytečné trasy.
- Živá poloha vozidel se stahuje jen když je otevřená obrazovka mapy/seznamu.
- Evidence vozidel je cachovaná 24 h.

## Struktura

```
native/
  core/                   Rust cdylib (JNI)
    src/lib.rs            HTTP klient (ureq + rustls + gzip), cache zastávek, hledání,
                          Brno iD auth, JNI exporty pro cz.dpmb.nativeapp.Core
  app/                    Android aplikace (Kotlin, Android Views)
    src/main/java/cz/dpmb/nativeapp/
      App.kt              prefs, účty, oblíbené, jazyky, barvy linek
      Core.kt / Api.kt    JNI obal + background executor + JSON chyby
      Models.kt           modely a parsery API
      Ui.kt               barvy, fonty, ikony (DpmbIcons), helpery, insety
      MainActivity.kt     spodní navigace + 4 fragmenty
      Fragments.kt        Domů / Vyhledat / Šalinkarta / Více
      SearchFormView.kt   formulář hledání spojení
      StopPickerActivity.kt, ConnectionResultsActivity.kt,
      ConnectionDetailActivity.kt, ConnectionMapActivity.kt
      DeparturesActivity.kt, VehicleMapActivity.kt, VehicleListActivity.kt,
      VehicleDetailDialog.kt
      EventsActivity.kt, DiversionsActivity.kt, SettingsActivity.kt
      BrnoActivities.kt   Brno iD přihlášení, přehled šalinkaret, QR dialog
    src/main/res/         fonty (OpenSans, DpmbIcons), ikony aplikace, motiv
    src/main/assets/      zmenšené obrázky vozidel, Brno iD logo
    src/main/jniLibs/     libdpmb_core.so (generuje scripts/build-rust.sh)
  scripts/
    build-rust.sh         cross-compile Rust core (NDK 30, Android 26)
    build-native.sh       build APK: `all` (arm64+x86_64) nebo `arm64` (nejmenší)
```

## Build

Požadavky: Android SDK (platform 36, build-tools), NDK 30.0.16248370,
Rust (targets `aarch64-linux-android`, `x86_64-linux-android`), Gradle 9.9.4
(v `../tools/gradle`), JDK 17+.

```bash
cd native
./scripts/build-native.sh all      # build/DPMBinfo-native.apk (arm64 + x86_64)
./scripts/build-native.sh arm64    # build/DPMBinfo-native-arm64.apk (jen arm64)
```

Instalace na telefon (arm64):

```bash
adb install -r build/DPMBinfo-native-arm64.apk   # cesta ../build/...
```

Test v emulátoru (stejný AVD jako u patchované Flutter verze):

```bash
cd ..
./scripts/run-emulator.sh --headless --apk build/DPMBinfo-native.apk --fresh
```

(Pro emulátor použij `all` build, obsahuje x86_64 knihovnu; arm64 APK na
emulátoru funguje jen přes překladač ARM→x86_64.)

## Poznámky / omezení

- Přihlašovací údaje Brno iD a offline cache jízdenek jsou uložené v
  `SharedPreferences` zašifrované AES-GCM klíčem v Android Keystore (`SecureStore.kt`);
  staré nešifrované záznamy se při načtení automaticky přešifrují a smažou.
- QR kód šalinkarty kóduje `eocjmk://` + `carrier_token` (odvozeno z modelu
  `TicketPerCarrierModel` v původní aplikaci); bez reálného účtu nebylo možné
  ověřit obsah QR na straně DPMB.
- Při nedostupnosti `pathToNextStop` z API (některé odpovědi vracejí prázdné
  pole) se trasa na mapě vykreslí jako spojnice zastávek ze souřadnic v cache.
- Záměrně neobsahuje: onboarding, nákup jízdenek, zákaznický chat, on-demand
  dopravu, novinky, tarify, schémata linek, P+R, kontakty, „O aplikaci“.
- Oproti původní Flutter appce zatím chybí především plná rich-html úprava textů
  (obrázky a speciální zvýrazněné odkazy) – základní formátování a odkazy jsou
  podporované přes `Html.fromHtml`.
- Native knihovna používá `ureq` + `rustls` (gzip), takže nepotřebuje
  platformní TLS; velikost `libdpmb_core.so` (arm64) je ~1,5 MB.
