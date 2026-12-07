# Ruční nákup po potvrzení a plány jen pro prodej - návrh

Datum: 2026-12-07. Android (`accbot-android/`), větev z `main` (66c0248, v2.9.3).
Dvě nezávislé části. Část 1 je malá změna, část 2 je větší projekt.

---

## Část 1: Ruční nákup nad pojistkou po potvrzení

### Záměr a proč
Při velkém propadu uživatel opakovaně mačká „Koupit teď“ (Buy now). Po několika nákupech
appka plán pozastaví s oznámením „Plan paused: an unusually high number of purchases…“.
Nejde o limit na částku, ale o pojistku proti „ujetým“ nákupům (`BuySafetyPolicy.isRunaway`
v `DcaWorker`): počítá všechny dokončené nákupy plánu za 24 h a nad
`max(očekávané*2, očekávané+2)` plán vypne. Ruční běh má povolenku jen `+repeatCount`.

Uživatel chce ručně nakoupit i nad tuto hranici, pokud to vědomě potvrdí. Pojistka má dál
chránit před nechtěnými **automatickými** nákupy (incident: po výpadku sítě worker
opakoval reálné nákupy a vykoupil 2 účty).

Další zjištěný problém: protože se počítají i ruční nákupy, po dni s mnoha ručními nákupy
pojistka pozastaví i následující **plánovaný** automatický nákup.

### Cíle
- Ruční „Koupit teď“ nad hranicí pojistky neskončí pozastavením plánu, ale silnějším
  potvrzením. Po potvrzení proběhne přesně jeden nákup.
- Pojistka pro automatické nákupy počítá jen automatické (plánované) nákupy, ruční ji
  nespustí.
- Jedno potvrzení = nejvýš jeden nákup, i když se úloha na pozadí zopakuje (replay po
  pádu procesu, duplicitní enqueue).

### Ne-cíle / anti-cíle
- Žádný vypínač pojistky v Nastavení.
- Žádný limit na částku.
- Automatické nákupy (plán, dohánění zmeškaných nákupů = catch-up) se nesmí stát
  benevolentnějšími.

### Schválený návrh
1. **Rozlišení ručního a automatického nákupu v datech.** Nový sloupec v `transactions`
   (např. `trigger` = `SCHEDULED` / `MANUAL`, nebo `isManual`), migrace DB 22 -> 23,
   výchozí hodnota pro existující řádky = automatický (konzervativní: stará data se dál
   počítají do pojistky). Ruční = nákup z „Koupit teď“ (detail plánu i „Run now“ na
   přehledu pro vybrané plány). Catch-up zmeškaných nákupů se počítá jako automatický.
2. **Pojistka automatiky** (`countCompletedBuysSinceSync` + `isRunaway`) pro neforsované
   běhy počítá jen automatické nákupy. Chování pro automatiku jinak beze změny.
3. **Ruční nákup:**
   - Před zařazením úlohy ViewModel spočítá nákupy plánu za posledních 24 h (všechny,
     ruční i automatické) a jejich součet ve fiat.
   - Pokud by další nákup překročil hranici pojistky (stejný vzorec jako dnes pro ruční
     běh), ukáže silnější potvrzovací dialog s počtem a částkou, např. „Za posledních
     24 h už jsi tímto plánem koupil 6× za 1 500 Kč. Opravdu koupit znovu?“. Jinak se
     použije dnešní dialog „Koupit teď?“.
   - Po potvrzení nad hranicí se úloha zařadí s příznakem „potvrzeno uživatelem“ a
     jednorázovým tokenem (např. `requestedAt` / UUID). Worker pro takový běh pojistku
     přeskočí, ale provede nejvýš jeden nákup a token si zapamatuje (persistentně), takže
     replay stejné úlohy už nenakoupí.
   - Bez potvrzení nad hranicí (např. starý/duplicitní požadavek) se dál chová jako dnes:
     pojistka zastaví nákup. Ruční běh ale plán **nepozastaví**, jen nákup přeskočí a
     oznámí to (pozastavení zůstává jen pro automatiku).
4. „Run now“ na přehledu pro více plánů: každý plán nad hranicí potvrzuje zvlášť (nebo
   jedno souhrnné potvrzení se seznamem plánů nad hranicí). Volba je na stavitelovi.

### Na staviteli
- Konkrétní tvar sloupce a tokenu, kde se token ukládá (tabulka, preference). Token se
  nezálohuje; může mít omezenou platnost (např. 24 h).
- Texty (cs + en) potvrzovacího dialogu a oznámení.

---

## Část 2: Plány jen pro prodej a srozumitelnější prodej

### Záměr a proč
Uživatel nakupoval BTC na jednom účtu a prodávat je chce na jiném účtu (jiné připojení
k burze), kde má BTC bez historie nákupů v AccBotu. Dnes AccBot dovolí prodat jen to, co
plán sám nakoupil (dostupné množství = nákupy v transakcích plánu minus prodeje a
rezervace, `CalculatePlanCostBasisUseCase`). Na účtu bez historie tedy prodat nejde.

Navíc je zapnutí prodeje neintuitivní:
- Sekce „Prodeje (volitelné)“ v úpravě plánu se vůbec nezobrazí, dokud není v Nastavení
  zapnuté „Povolit prodeje“ (`userPreferences.isTradingEnabled()`).
- Tlačítko Prodat v detailu plánu se ukáže jen při globálním přepínači + `allowSells`
  plánu + burze s limitními prodeji (`supportsLimitSell`, dnes Coinmate a Binance) a je
  neaktivní, když plán nedrží krypto. Proč, appka neříká.

### Cíle
- **Plán „Jen prodej“:** nový typ plánu, který nikdy nenakupuje. Zakládá se v přidání
  plánu volbou typu. Místo částky a rozvrhu se zadá **počáteční stav**: množství krypta,
  průměrná nákupní cena (fiat za 1 jednotku) a datum nabytí.
- **Ruční nákup (počáteční stav):** uloží se jako transakce BUY bez ID objednávky na
  burze, označená jako ruční. Počítá se do dostupného množství k prodeji, do zisku a
  ztráty plánu i do portfolia. Ruční nákup lze přidat (a upravit/smazat) i do běžného
  DCA plánu, např. pro krypto koupené mimo AccBot.
- **Srozumitelný prodej:**
  - Sekce Prodeje je ve formuláři plánu vidět vždy. Zapnutí prodeje u plánu zapne i
    globální „Povolit prodeje“, takže uživatel nemusí do Nastavení.
  - U plánu s povoleným prodejem je tlačítko Prodat vidět vždy. Když prodat nejde, po
    klepnutí (nebo pod tlačítkem) řekne proč a nabídne řešení: plán nedrží krypto ->
    „Přidat počáteční stav / ruční nákup“; burza neumí limitní prodej -> vysvětlení;
    chybí klíč -> odkaz na připojení burzy. Pokud burza umí zjistit oprávnění klíče a klíč
    nesmí obchodovat -> vysvětlení.
- Plán „Jen prodej“ na přehledu i v detailu nemá „Koupit teď“, pauzu/obnovení, další
  nákup ani zmeškané nákupy. Ukazuje držené krypto, průměrnou cenu, zisk a ztrátu,
  cílový zisk (pokud je zadaný) a otevřené prodejní příkazy.

### Ne-cíle / anti-cíle
- Žádný časový test (3 roky) ani daňové výpočty.
- Prodej bez plánu (přímo z účtu) - vyřazeno, prodej je celý postavený na plánech.
- Ověřování počátečního stavu proti zůstatku na burze není nutné (burza příkaz nad
  zůstatek sama odmítne). Pokud je zůstatek k dispozici levně, může se ukázat jako
  informace.
- Plán „Jen prodej“ nesmí nikdy zadat nákup: worker, alarm, dohánění zmeškaných nákupů,
  „Run now“ ani ruční „Koupit teď“.

### Zvolený přístup (A)
Zvažované přístupy:
- **A) Nový typ plánu „Jen prodej“ + ruční nákup jako transakce (zvoleno).** Využije
  existující prodej, výpočet nákladů a portfolio beze změny modelu prodeje.
- B) Jen ruční nákup v pozastaveném DCA plánu. Levnější, ale plán by dál ukazoval
  Obnovit, Koupit teď, zmeškané a další nákupy - matoucí. Zamítnuto.
- C) Prodej z účtu bez plánu. Velká přestavba prodeje. Zamítnuto.

### Rozhodnuté detaily
- Typ plánu je nový sloupec v `dca_plans` (např. `planType` = `DCA` / `SELL_ONLY` nebo
  `sellOnly`), migrace v rámci stejné verze DB jako část 1 (nebo další verze, podle pořadí
  implementace). Plán „Jen prodej“ má `allowSells = true` automaticky.
- Plán „Jen prodej“ má připojení k burze (`connectionId`) a pár (krypto, fiat) stejně jako
  DCA plán; vybírají se při založení. Připojení je účet, na kterém krypto leží a kde se
  bude prodávat.
- *(Volba návrhu)* Nenulové sloupce `amount` a `frequency` zůstávají nenulové; plán
  „Jen prodej“ ukládá zástupné hodnoty (`amount = 0`, výchozí frekvence) a každé místo,
  které ukazuje částku nebo rozvrh, se větví podle typu plánu. Žádná změna nulovosti
  sloupců.
- Pro jistotu se plán „Jen prodej“ ukládá i jako `isEnabled = false` / bez
  `nextExecutionAt`, aby ho existující worker přeskočil, ale UI ho podle typu nikdy
  neukazuje jako pozastavený.
- Ruční nákup: `side = BUY`, `status = COMPLETED`, `exchangeOrderId = null`,
  `fiatAmount = množství * cena`, `fee = 0`, `executedAt` = datum nabytí. Import přes API
  ho nemaže ani neduplikuje (deduplikuje podle `exchangeOrderId`).
- *(Volba návrhu)* **Dva oddělené pojmy, dva sloupce v `transactions`:**
  - `trigger` (část 1): u nákupu, který proběhl na burze, říká, zda ho spustil rozvrh
    (`SCHEDULED`, včetně catch-up) nebo uživatel („Koupit teď“, `MANUAL`).
  - `isManualEntry` (část 2): účetní záznam zadaný uživatelem, bez objednávky na burze.
  Pojistka automatiky počítá jen `trigger = SCHEDULED` a `isManualEntry = false`, takže
  ruční záznamy ji nikdy neovlivní.
- *(Volba návrhu)* **Kde se ruční záznam počítá a kde ne:** počítá se všude, kde se
  počítá pozice (dostupné množství, průměrná cena, zisk a ztráta plánu, portfolio, grafy,
  statistiky plánu, upozornění na výběr podle naakumulovaného množství). Vylučuje se ze
  všeho, co mluví s burzou nebo hodnotí běh rozvrhu: rekonciliace a řešení čekajících
  transakcí, pojistka, výpočet dalšího a zmeškaných nákupů. Stavitel projde všechna místa,
  která čtou `exchangeOrderId`, `status` nebo počítají nákupy, a zařadí je do jedné
  z těchto dvou skupin. V historii a v CSV exportu se ruční záznam zobrazí se štítkem
  „Ruční záznam“.
- **Zadání ručního nákupu:** tři pole - cena za 1 jednotku (fiat), množství krypta a
  zaplacená částka (fiat). Uživatel vyplní libovolná dvě, třetí se dopočítá a zobrazí
  (needitovatelně, dokud uživatel nezmění, které dvě pole vyplňuje). Plus datum nabytí.
- **Export ručních záznamů (požadavek uživatele):** ruční záznamy nejdou obnovit načtením
  historie z burzy. Export zálohy proto má v kroku výběru dat samostatnou položku
  „Ruční záznamy (N)“, oddělenou od běžných transakcí a ve výchozím stavu zapnutou.
  Uživatel tak může zálohovat jen ruční záznamy a zbytek historie znovu načíst z burzy.
  Import zálohy ruční záznamy obnoví a přiřadí ke správným plánům (stejné párování plánů
  jako u transakcí), bez duplicit při opakovaném importu.
- **Import přes API po ručním záznamu (požadavek uživatele):** pokud plán obsahuje ruční
  záznam a po jeho datu nemá žádný nákup z burzy, dialog „Import přes API“ předvyplní
  volbu „Od data“ s datem posledního ručního záznamu. Uživatel datum může změnit.
  Jinak zůstává dnešní výchozí volba (od posledního nákupu).
- Zálohy: nové sloupce plánu i transakce musí být v záložních modelech
  (`BackupModels`, `BackupDataCollector`, `BackupDataRestorer`) - jinak se při
  exportu/importu tiše ztratí (známá past, hlídá `BackupRoundTripTest`).
- Sdílení plánu (`SharedPlanCodec`): ruční nákup se sdílí jako běžný nákup bez ref.
  Typ plánu se ve sdílení nemusí přenášet: sdílené plány jsou u příjemce vždy jen
  snímky pro čtení, nikdy se z nich nestane plán, který nakupuje. Obnova ze zálohy naopak
  typ plánu i oba nové sloupce transakcí zachovává.

### Na staviteli
- Přesné umístění volby typu v přidání plánu (přepínač nahoře, nebo první krok).
- Kde v detailu plánu je „Přidat ruční nákup“ a úprava/smazání ručního nákupu.
- Vzhled karty plánu „Jen prodej“ na přehledu.
- Texty cs + en.
- Zda plán „Jen prodej“ může mít víc ručních nákupů (doporučeno ano, stejný mechanismus).

---

## Globální omezení
- Kotlin, Jetpack Compose, Material 3, Hilt, Room; migrace Room musí mít test.
- Všechny nové texty v `values/strings.xml` i `values-cs/strings.xml`.
- Gson modely (zálohy, sdílení) s `@SerializedName` a v ProGuard keep pravidlech.
- Testy pod Robolectric na JDK 21 (Adoptium), viz poznámky projektu.
