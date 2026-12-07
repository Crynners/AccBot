# Ruční nákup po potvrzení a plány jen pro prodej - plán implementace

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Cíl:** Ruční „Koupit teď“ nad pojistkou proběhne po silnějším potvrzení (pojistka hlídá jen automatiku) a přibude plán „Jen prodej“ s ručně zadaným počátečním stavem a srozumitelnějším prodejem.

**Architektura:** Migrace Room 22 -> 23 přidá `transactions.trigger`, `transactions.isManualEntry` a `dca_plans.planType`. Pojistka v `DcaWorker` počítá jen automatické nákupy; ruční nákup nad hranicí nese jednorázový token. Ruční záznam je transakce BUY/COMPLETED bez ID objednávky, takže ho stávající výpočty pozice (cost basis, PnL, portfolio) započtou bez změny; plán „Jen prodej“ je běžný plán s `planType = SELL_ONLY`, `isEnabled = false`, bez rozvrhu.

**Tech stack:** Kotlin, Jetpack Compose (Material 3), Hilt, Room, WorkManager, Gson, Robolectric 4.14.1.

**Spec:** `docs/superpowers/specs/2026-12-07-manual-buy-confirm-and-sell-only-plans-design.md`

Cesty níže: `M/` = `accbot-android/app/src/main/java/com/accbot/dca/`, `T/` = `accbot-android/app/src/test/java/com/accbot/dca/`, `R/` = `accbot-android/app/src/main/res/`.

## Global Constraints

- Všechny nové texty v `R/values/strings.xml` i `R/values-cs/strings.xml`; v textech nepoužívat dlouhou pomlčku (—).
- Migrace Room musí mít test (vzor `T/data/local/Migration21To22Test.kt`, in-memory DB `T/testing/InMemoryDb.kt`).
- Nová pole záloh (`M/domain/model/BackupModels.kt`) jsou nullable s výchozí hodnotou a mají `@SerializedName`; stará záloha bez nich se obnoví jako DCA plán a automatické, neruční transakce.
- Každý nový sloupec entity se promítne do 4 mapperů v `M/data/local/EntityMappers.kt`, do `BackupDataCollector.toBackup()` a `BackupDataRestorer.toEntity()`.
- Plán `SELL_ONLY` nesmí nikdy zadat nákup (worker, alarm, catch-up, „Run now“, „Koupit teď“).
- Ruční nákup nad hranicí = nejvýš jeden nákup na jedno potvrzení, i při opakování úlohy WorkManageru.
- Testy: JDK 21 Adoptium, ne JBR (Robolectric na JDK 25 nejede):
  `export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-21.0.13.9-hotspot"; cd accbot-android && ./gradlew testDebugUnitTest "-Dorg.gradle.java.home=$JAVA_HOME" --tests "<filtr>"`
- Během úkolu pouštět jen cílené testy; celou sadu jednou na konci.

## Review Focus

1. **Opakované spuštění potvrzené ruční úlohy** (WorkManager retry / replay po pádu procesu) -> nakoupí nejvýš jednou. Test v Úkolu 2.
2. **Upgrade ze staré DB:** existující nákupy mají `trigger = SCHEDULED`, takže pojistka automatiky po aktualizaci dál chrání. Test v Úkolu 1.
3. **„Run now“ pro všechny plány na přehledu a „Koupit teď“ u plánu `SELL_ONLY`** -> žádný nákup ani transakce. Test v Úkolu 4.
4. **Ruční záznam s méně než dvěma vyplněnými poli, nulou nebo zápornou hodnotou, datem v budoucnosti** -> nejde uložit, appka řekne proč. Test v Úkolu 5.
5. **Dvojí obnova téže zálohy s ručními záznamy** -> žádné duplicitní ruční záznamy. Test v Úkolu 9.

---

### Úkol 1: Datový model a migrace DB 22 -> 23

**Soubory:**
- Modify: `M/data/local/Entities.kt` (`DcaPlanEntity`, `TransactionEntity`), `M/data/local/DcaDatabase.kt` (verze, `MIGRATION_22_23`, registrace v `buildDatabase()`), konvertory enumů (tam, kde je `TransactionSide`), `M/data/local/EntityMappers.kt`, `M/domain/model/Models.kt` (`DcaPlan`, `Transaction`), `M/domain/model/BackupModels.kt` (`BackupPlan`, `BackupTransaction`), `M/data/local/BackupDataCollector.kt`, `M/data/local/BackupDataRestorer.kt`
- Create: `M/domain/model/PlanType.kt`, `M/domain/model/PurchaseTrigger.kt`, `T/data/local/Migration22To23Test.kt`
- Test: `T/data/local/BackupPlanRoundTripTest.kt` (nový test)

**Rozhraní:**
- Produces: `enum class PlanType { DCA, SELL_ONLY }`, `enum class PurchaseTrigger { SCHEDULED, MANUAL }`.
- Produces: `DcaPlanEntity.planType: PlanType = PlanType.DCA` (`@ColumnInfo(defaultValue = "DCA")`), `TransactionEntity.trigger: PurchaseTrigger = PurchaseTrigger.SCHEDULED` (`@ColumnInfo(defaultValue = "SCHEDULED")`), `TransactionEntity.isManualEntry: Boolean = false` (`@ColumnInfo(defaultValue = "0")`); stejná pole v `DcaPlan` a `Transaction`.
- Produces: `internal val MIGRATION_22_23` v `DcaDatabase` companion.
- Produces: `BackupPlan.planType: String? = null`, `BackupTransaction.trigger: String? = null`, `BackupTransaction.isManualEntry: Boolean? = null` (s `@SerializedName` stejného jména).

- [ ] **Krok 1: Napiš padající testy**
  - `Migration22To23Test.migration adds columns with defaults to existing rows`: otevři čistou SQLite DB přes `FrameworkSQLiteOpenHelperFactory` (in-memory, Robolectric), vytvoř ručně zjednodušené tabulky ve tvaru v22 (`CREATE TABLE dca_plans (id INTEGER PRIMARY KEY NOT NULL, crypto TEXT NOT NULL)` a `CREATE TABLE transactions (id INTEGER PRIMARY KEY NOT NULL, planId INTEGER NOT NULL)`), vlož po jednom řádku, zavolej `DcaDatabase.MIGRATION_22_23.migrate(db)` a ověř: `SELECT planType FROM dca_plans` = `'DCA'`, `SELECT trigger, isManualEntry FROM transactions` = `'SCHEDULED'`, `0`.
  - `Migration22To23Test.latest schema opens`: `buildInMemoryDb()` + vložení plánu a transakce přes DAO s výchozími hodnotami -> `planType == DCA`, `trigger == SCHEDULED`, `isManualEntry == false`.
  - `BackupPlanRoundTripTest.backup preserves plan type, trigger and manual entry flag`: plán `SELL_ONLY` + transakce `trigger = MANUAL` + transakce `isManualEntry = true` -> záloha -> obnova do prázdné DB -> hodnoty stejné.
  - `BackupPlanRoundTripTest.old backup without new fields restores as DCA and scheduled`: `BackupPlan(planType = null)`, `BackupTransaction(trigger = null, isManualEntry = null)` -> `DCA`, `SCHEDULED`, `false`.
- [ ] **Krok 2: Spusť testy, musí selhat** (`--tests "*Migration22To23Test" --tests "*BackupPlanRoundTripTest"`), chyba překladu / chybějící pole.
- [ ] **Krok 3: Implementuj** sloupce, enumy (uložené jako jméno enumu přes stávající konvertor), migraci (`version = 23`, `.addMigrations(..., MIGRATION_22_23)`), mappery, záložní modely, collector a restorer. Vygeneruje se `app/schemas/.../23.json` - commitni ho.
- [ ] **Krok 4: Spusť testy, musí projít.**
- [ ] **Krok 5: Commit** `feat(db): plan type, purchase trigger and manual entry columns (v23)`

---

### Úkol 2: Pojistka jen pro automatiku a potvrzený ruční nákup ve workeru

**Soubory:**
- Modify: `M/domain/usecase/BuySafetyPolicy.kt`, `M/data/local/Daos.kt` (`TransactionDao`), `M/worker/DcaWorker.kt`
- Create: `M/data/local/ManualBuyTokenStore.kt`
- Test: `T/domain/usecase/BuySafetyPolicyTest.kt` (vytvoř, pokud neexistuje), `T/data/local/ManualBuyTokenStoreTest.kt`, `T/data/local/TransactionDaoBuyCountTest.kt`

**Rozhraní:**
- Consumes: `PurchaseTrigger`, `TransactionEntity.trigger`, `isManualEntry` (Úkol 1).
- Produces: `BuySafetyPolicy.manualBuyNeedsConfirmation(buysLast24h: Int, expectedBuysPerDay: Int): Boolean` = `isRunaway(buysLast24h, expectedBuysPerDay + 1)` (stejná hranice, jakou dnes worker používá pro ruční běh jednoho nákupu).
- Produces DAO:
  - `countCompletedScheduledBuysSinceSync(planId: Long, since: Instant): Int` - jako `countCompletedBuysSinceSync`, navíc `AND trigger = 'SCHEDULED' AND isManualEntry = 0`.
  - `countCompletedBuysSince(planId: Long, since: Instant): Int` (suspend) a `sumCompletedBuysFiatSince(planId: Long, since: Instant): BigDecimal?` (suspend) - všechny nákupy na burze (ruční i automatické), `isManualEntry = 0`.
  - Stávající `countCompletedBuysSinceSync` dostane `AND isManualEntry = 0`.
- Produces: `class ManualBuyTokenStore(context: Context)` (SharedPreferences, nezálohuje se): `fun consume(token: String, now: Instant = Instant.now()): Boolean` - vrátí `true` jen při prvním použití tokenu mladšího než 24 h, zapamatuje si ho a smaže záznamy starší než 24 h.
- Produces: `DcaWorker.runPlan(context: Context, planId: Long, confirmToken: String? = null)`; nový klíč `KEY_CONFIRM_TOKEN = "confirmToken"`.

Chování workeru (nahrazuje blok pojistky, `DcaWorker.kt` ~236-255):
- **Automatický běh** (`!forceRun`) a **catch-up** (`isCatchUp`): počet = `countCompletedScheduledBuysSinceSync`; hranice jako dnes (`expected`, resp. `expected + repeatCount`); při překročení plán vypnout + dnešní oznámení. Transakce dostane `trigger = SCHEDULED`.
- **Ruční běh** (`forceRun && !isCatchUp`, i `runNow` pro všechny plány): transakce dostane `trigger = MANUAL`.
  - S `confirmToken`: pokud `tokenStore.consume(token)` vrátí `true`, pojistka se přeskočí a proběhne jeden nákup; pokud `false` (replay), nákup se přeskočí bez oznámení. Token se spotřebuje **před** odesláním objednávky.
  - Bez tokenu: počet = `countCompletedBuysSinceSync` (všechny nákupy na burze), hranice `expected + repeatCount`; při překročení se nákup **přeskočí** a ukáže se oznámení `notification_manual_buy_skipped`, plán se **nevypne**.

- [ ] **Krok 1: Napiš padající testy**
  - `BuySafetyPolicyTest`: `manualBuyNeedsConfirmation(buysLast24h = 4, expectedBuysPerDay = 1) == true`, `(3, 1) == false`, `(9, 6) == false`, `(15, 6) == true` (hranice `max(2*(e+1), e+3)`).
  - `ManualBuyTokenStoreTest`: `consume("a", t0) == true`, `consume("a", t0 + 1h) == false`; po vypršení se záznam smaže: `consume("b", t0) == true`, `consume("b", t0 + 25h) == true`. (Replay úlohy přijde vždy během minut, 24 h stačí.)
  - `TransactionDaoBuyCountTest`: v DB 2 nákupy `SCHEDULED`, 3 `MANUAL`, 1 `isManualEntry = true`, 1 FAILED -> `countCompletedScheduledBuysSinceSync == 2`, `countCompletedBuysSinceSync == 5`, `countCompletedBuysSince == 5`, `sumCompletedBuysFiatSince` = součet těch 5.
  - Pokud v `T/` existuje test `DcaWorker` (hledej `TestListenableWorkerBuilder` / `DcaWorkerTest`), přidej: ruční běh s tokenem nad hranicí koupí jednou, druhé spuštění téže `inputData` nekoupí; automatický běh po 5 ručních nákupech plán nevypne. Pokud harness neexistuje, nezakládej ho: logiku rozhodnutí vytáhni do čisté funkce `BuySafetyPolicy.decide(...)` a otestuj ji místo workeru:
    `fun decide(isAutomatic: Boolean, tokenAccepted: Boolean?, scheduledBuys24h: Int, allBuys24h: Int, expectedPerDay: Int, repeatCount: Int): BuyGate` kde `enum class BuyGate { PROCEED, SKIP_SILENTLY, SKIP_AND_NOTIFY, DISABLE_PLAN }` (`tokenAccepted = null` = bez tokenu).
- [ ] **Krok 2: Spusť testy, musí selhat.**
- [ ] **Krok 3: Implementuj** DAO dotazy, `ManualBuyTokenStore`, `BuySafetyPolicy` doplňky, změny ve workeru a `runPlan`. Texty: `notification_manual_buy_skipped` (en: „Purchase skipped: this plan already bought unusually often in the last 24 hours. Use Buy now and confirm to buy anyway.“; cs: „Nákup přeskočen: tento plán za posledních 24 hodin nakoupil neobvykle často. Pokud chceš přesto koupit, použij Koupit teď a potvrď to.“).
- [ ] **Krok 4: Spusť testy, musí projít.**
- [ ] **Krok 5: Commit** `feat(buy): safety breaker counts scheduled buys only, confirmed manual buys`

---

### Úkol 3: Potvrzovací dialog ručního nákupu (detail plánu a přehled)

**Soubory:**
- Create: `M/domain/usecase/CheckManualBuyAllowanceUseCase.kt`
- Modify: `M/presentation/screens/plans/PlanDetailsViewModel.kt`, `M/presentation/screens/plans/PlanDetailsScreen.kt` (dialog ~245-270), `M/presentation/screens/DashboardViewModel.kt` (`runSelectedPlans`), `M/presentation/screens/DashboardScreen.kt` (`RunNowBottomSheet` potvrzení), `R/values*/strings.xml`
- Test: `T/domain/usecase/CheckManualBuyAllowanceUseCaseTest.kt`, `T/presentation/screens/plans/PlanDetailsBuyNowTest.kt` (ViewModel, pokud jde sestavit podobně jako jiné VM testy; jinak jen use case)

**Rozhraní:**
- Consumes: `countCompletedBuysSince`, `sumCompletedBuysFiatSince`, `BuySafetyPolicy.manualBuyNeedsConfirmation`, `DcaWorker.runPlan(context, planId, confirmToken)` (Úkol 2).
- Produces: `data class ManualBuyCheck(val needsConfirmation: Boolean, val buysLast24h: Int, val spentLast24h: BigDecimal, val fiat: String)`; `class CheckManualBuyAllowanceUseCase @Inject constructor(database: DcaDatabase) { suspend operator fun invoke(planId: Long, now: Instant = Instant.now()): ManualBuyCheck }` (očekávaný počet přes `BuySafetyPolicy.expectedBuysPerDay` se stejným intervalem jako worker - vytáhni `effectiveIntervalMinutes(plan)` z workeru do sdíleného místa).
- PlanDetails: `PlanDetailsUiState.buyNowConfirm: ManualBuyCheck?`; `fun requestBuyNow()` (spočítá check a otevře dialog), `fun confirmBuyNow()` (`needsConfirmation` -> `runPlan(..., confirmToken = UUID.randomUUID().toString())`, jinak `runPlan(...)`), `fun dismissBuyNow()`.
- Dashboard: `fun runSelectedPlans(planIds: List<Long>)` nejdřív spočítá check pro každý plán; pokud aspoň jeden `needsConfirmation`, nastaví `DashboardUiState.runNowConfirm: List<Pair<String, ManualBuyCheck>>` (jméno plánu + check) a čeká na `confirmRunSelected()`; potvrzené plány nad hranicí dostanou token, ostatní ne. `DcaWorker.runNow` se použije jen když jsou vybrány všechny plány a žádný není nad hranicí.

- [ ] **Krok 1: Napiš padající testy** - `CheckManualBuyAllowanceUseCaseTest`: denní plán, 3 nákupy za 24 h (1 ruční záznam se nepočítá) -> `needsConfirmation == false`, `buysLast24h == 3`; 4 nákupy -> `true`, `spentLast24h` = součet; nákup starší než 24 h se nepočítá.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj.** Dialog nad hranicí: titulek `buy_now_over_limit_title` (en „Buy again?“ / cs „Koupit znovu?“), text `buy_now_over_limit_message` s argumenty počet, částka a fiat (en „In the last 24 hours this plan already bought %1$d× for %2$s %3$s. Do you really want to buy again?“ / cs „Za posledních 24 hodin už jsi tímto plánem koupil %1$d× za %2$s %3$s. Opravdu koupit znovu?“), potvrzovací tlačítko `buy_now_over_limit_confirm` (en „Buy anyway“ / cs „Přesto koupit“). Pod hranicí zůstává dnešní dialog. Přehled: jedno souhrnné potvrzení se seznamem plánů nad hranicí (jméno, počet, částka).
- [ ] **Krok 4: Spusť testy, musí projít.**
- [ ] **Krok 5: Commit** `feat(buy): confirm manual buys above the safety limit`

---

### Úkol 4: Plán `SELL_ONLY` nikdy nenakupuje

**Soubory:**
- Modify: `M/data/local/Daos.kt` (`getEnabledPlans`, `getEarliestNextExecution`), `M/worker/DcaWorker.kt` (výběr plánů ~101-105), `M/presentation/screens/DashboardViewModel.kt` (missed purchases ~418-426, run-now seznam), `M/presentation/screens/plans/PlanDetailsViewModel.kt` (`buyNow`/`requestBuyNow`)
- Test: `T/data/local/SellOnlyPlanSchedulingTest.kt`

**Rozhraní:**
- Consumes: `PlanType` (Úkol 1).
- Produces: `fun DcaPlanEntity.canBuy(): Boolean = planType == PlanType.DCA` a stejné pro `DcaPlan` (v `M/domain/model/PlanType.kt`).

- [ ] **Krok 1: Napiš padající testy** - plán `SELL_ONLY` s `isEnabled = true` a `nextExecutionAt` v minulosti (záměrně porušená data) -> `getEnabledPlans()` ho nevrátí, `getEarliestNextExecution()` vrátí null; `canBuy()` false pro `SELL_ONLY`, true pro `DCA`. Pokud existuje harness workeru (viz Úkol 2), přidej: `runPlan` i `runNow` nad `SELL_ONLY` nevloží žádnou transakci.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj** filtr `planType = 'DCA'` v obou dotazech, kontrolu `canBuy()` ve workeru i pro `forcePlanId`, vyřazení `SELL_ONLY` z missed purchases, z `RunNowBottomSheet` a z `buyNow`.
- [ ] **Krok 4: Spusť testy, musí projít.**
- [ ] **Krok 5: Commit** `feat(plans): sell-only plans are never bought`

---

### Úkol 5: Ruční záznam - doména, historie a CSV

**Soubory:**
- Create: `M/domain/usecase/ManualEntryUseCases.kt`, `M/domain/usecase/ManualEntryMath.kt`
- Modify: `M/data/local/Daos.kt` (`getManualEntriesForPlan`, `observeManualEntriesForPlan`), `M/presentation/screens/HistoryScreen.kt` (`TransactionCard` štítek), `M/domain/usecase/ExportTransactionsToCsvUseCase.kt`, `R/values*/strings.xml`
- Test: `T/domain/usecase/ManualEntryMathTest.kt`, `T/domain/usecase/ManualEntryUseCasesTest.kt`, `T/domain/usecase/ExportTransactionsToCsvUseCaseTest.kt` (vytvoř nebo rozšiř)

**Rozhraní:**
- Produces:
  - `object ManualEntryMath { fun complete(price: BigDecimal?, cryptoAmount: BigDecimal?, fiatAmount: BigDecimal?): ManualEntryValues? }` - z právě dvou kladných hodnot dopočítá třetí (`fiat = crypto * price`, `crypto = fiat / price` na 8 desetinných míst HALF_DOWN, `price = fiat / crypto` na 8 míst HALF_UP); jinak null.
  - `data class ManualEntryValues(val price: BigDecimal, val cryptoAmount: BigDecimal, val fiatAmount: BigDecimal)`
  - `sealed interface ManualEntryError { NotTwoValues; NotPositive; FutureDate; PlanNotFound }`
  - `class AddManualEntryUseCase @Inject constructor(database: DcaDatabase) { suspend operator fun invoke(planId: Long, values: ManualEntryValues, acquiredAt: Instant, now: Instant = Instant.now()): Result<Long> }` - vloží `TransactionEntity(side = BUY, status = COMPLETED, exchangeOrderId = null, fee = 0, isManualEntry = true, trigger = SCHEDULED, executedAt = acquiredAt, connectionId = plan.connectionId, exchange/crypto/fiat z plánu)`. Chyby jako `Result.failure(ManualEntryException(error))`.
  - `UpdateManualEntryUseCase(transactionId, values, acquiredAt)` a `DeleteManualEntryUseCase(transactionId)` - odmítnou transakci s `isManualEntry = false`.
- CSV: nový poslední sloupec `Manual Entry` (`true`/`false`). Historie: u ručního záznamu štítek `transaction_manual_entry_badge` (en „Manual entry“ / cs „Ruční záznam“).

- [ ] **Krok 1: Napiš padající testy**
  - `ManualEntryMathTest`: `complete(price = 2_000_000, crypto = 0.5, fiat = null)` -> fiat `1000000`; `complete(price = 2_000_000, null, fiat = 1000)` -> crypto `0.00050000`; `complete(null, 0.5, 1_000_000)` -> price `2000000`; všechna tři vyplněná -> null; jen jedno -> null; nula nebo záporné -> null.
  - `ManualEntryUseCasesTest`: přidání uloží transakci s `isManualEntry = true`, `exchangeOrderId == null`, `status == COMPLETED`; `CalculatePlanCostBasisUseCase(planId).available == 0.5` a `weightedAvgPrice == 2000000`; datum v budoucnosti -> `FutureDate`; úprava/smazání běžné transakce -> selže; smazání ručního záznamu ho odstraní.
  - CSV: hlavička končí `,Side,Manual Entry`, ruční záznam má `true`.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj.**
- [ ] **Krok 4: Spusť testy, musí projít.**
- [ ] **Krok 5: Commit** `feat(plans): manual entries for opening positions`

---

### Úkol 6: Ruční záznamy v detailu plánu a plán „Jen prodej“ v detailu a na přehledu

**Soubory:**
- Create: `M/presentation/components/ManualEntryFields.kt`, `M/presentation/screens/plans/ManualEntryDialog.kt`
- Modify: `M/presentation/screens/plans/PlanDetailsViewModel.kt`, `M/presentation/screens/plans/PlanDetailsScreen.kt` (`PlanActionBar`, nová sekce), `M/presentation/screens/DashboardScreen.kt` (`DcaPlanCard`), `R/values*/strings.xml`
- Test: `T/presentation/components/ManualEntryFieldsTest.kt` (Compose, vzor `PasswordTextFieldTest`)

**Rozhraní:**
- Consumes: `ManualEntryMath`, `AddManualEntryUseCase`, `UpdateManualEntryUseCase`, `DeleteManualEntryUseCase`, `observeManualEntriesForPlan` (Úkol 5), `canBuy()` (Úkol 4).
- Produces: `@Composable fun ManualEntryFields(state: ManualEntryFormState, onPriceChange: (String) -> Unit, onCryptoChange: (String) -> Unit, onFiatChange: (String) -> Unit, onDateChange: (Long) -> Unit, crypto: String, fiat: String, modifier: Modifier = Modifier)` a `data class ManualEntryFormState(price: String, cryptoAmount: String, fiatAmount: String, acquiredAtMillis: Long?, lastEdited: List<Field>)` s `fun computed(): ManualEntryValues?` a `fun derivedField(): Field?` - dopočítané je pole, které uživatel upravil nejdříve z trojice (dvě naposledy upravená jsou vstup), zobrazí se jen pro čtení, dokud uživatel nezačne psát do něj.
- PlanDetails: sekce „Ruční záznamy“ (seznam: datum, množství, cena, částka; klepnutí = úprava/smazání), tlačítko „Přidat ruční záznam“ (u DCA i `SELL_ONLY`). Pro `SELL_ONLY`: `PlanActionBar` bez Pozastavit/Obnovit a Koupit teď, jen Prodat; žádné „další nákup“.
- Dashboard `DcaPlanCard` pro `SELL_ONLY`: místo „Next: …“ a přepínače štítek `plan_type_sell_only_badge` (en „Sell only“ / cs „Jen prodej“), držené krypto a počet otevřených prodejů.

- [ ] **Krok 1: Napiš padající test** `ManualEntryFieldsTest`: zadej cenu 2000000 a množství 0.5 -> pole částky ukazuje `1000000` a není editovatelné; přepiš částku -> dopočítává se množství.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj** komponentu, dialog, sekci v detailu, úpravy `PlanActionBar` a karty.
- [ ] **Krok 4: Spusť test, musí projít.** Ověř ručně v emulátoru (viz `CLAUDE.md` a seed `ScreenshotSetupTest`): detail DCA plánu - přidání a smazání ručního záznamu; přehled - karta.
- [ ] **Krok 5: Commit** `feat(plans): manual entries in plan detail, sell-only plan screens`

---

### Úkol 7: Založení plánu „Jen prodej“

**Soubory:**
- Modify: `M/presentation/plan/PlanFormDelegate.kt` (`PlanFormState.planType`, `manualEntry: ManualEntryFormState`), `M/presentation/plan/PlanFormContent.kt`, `M/presentation/screens/AddPlanScreen.kt`, `M/presentation/screens/AddPlanViewModel.kt` (`createPlan`), `M/domain/usecase/CreateDcaPlanUseCase.kt`, `R/values*/strings.xml`
- Test: `T/domain/usecase/CreateSellOnlyPlanTest.kt`, `T/presentation/plan/PlanFormStateTest.kt`

**Rozhraní:**
- Consumes: `ManualEntryFields`, `ManualEntryFormState` (Úkol 6), `AddManualEntryUseCase` (Úkol 5), `PlanType` (Úkol 1).
- Produces: `CreateDcaPlanUseCase.execute(..., planType: PlanType = PlanType.DCA)` - pro `SELL_ONLY` uloží `amount = 0`, `frequency = DcaFrequency.DAILY`, `cronExpression = null`, `isEnabled = false`, `nextExecutionAt = null`, `allowSells = true`, `withdrawalEnabled = false`.
- Produces: `PlanFormState.isFormValid` pro `SELL_ONLY` = pár vybraný a `manualEntry.computed() != null` a datum vyplněné (částka/rozvrh se neověřují).
- `AddPlanViewModel.createPlan()` pro `SELL_ONLY`: vytvoří plán, zavolá `AddManualEntryUseCase`, nastaví `userPreferences.setTradingEnabled(true)`; neotevírá import dialog po založení automaticky (uživatel ho může spustit z detailu).
- UI: na začátku formuláře volba typu (segmentové tlačítko) `plan_type_dca` (en „DCA plan“ / cs „DCA plán“) a `plan_type_sell_only` (en „Sell only“ / cs „Jen prodej“) s vysvětlivkou `plan_type_sell_only_hint` (en „For crypto you already hold on this account. AccBot never buys with this plan.“ / cs „Pro krypto, které už na tomto účtu máš. AccBot s tímto plánem nikdy nenakupuje.“). Pro `SELL_ONLY` se skryje částka, frekvence, strategie, výběr a cílová částka; zobrazí se `ManualEntryFields` (titulek „Počáteční stav“) a pole cílového zisku. Výběr burzy, připojení a páru zůstává.

- [ ] **Krok 1: Napiš padající testy** - `CreateSellOnlyPlanTest`: `execute(planType = SELL_ONLY, ...)` uloží plán s hodnotami výše; `PlanFormStateTest`: `SELL_ONLY` bez ručního stavu není validní, s cenou a množstvím a datem je validní i s prázdnou částkou.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj.**
- [ ] **Krok 4: Spusť testy, musí projít.** Ověř v emulátoru založení plánu „Jen prodej“ na Coinmate s počátečním stavem; detail ukazuje drženo a tlačítko Prodat.
- [ ] **Krok 5: Commit** `feat(plans): create sell-only plans with an opening position`

---

### Úkol 8: Srozumitelné zapnutí prodeje

**Soubory:**
- Create: `M/domain/usecase/SellAvailability.kt`
- Modify: `M/presentation/plan/PlanFormContent.kt` (sekce prodeje vždy), `M/presentation/screens/AddPlanScreen.kt`, `M/presentation/screens/plans/EditPlanScreen.kt` (`showSellSection = true`), `M/presentation/screens/AddPlanViewModel.kt` a `M/presentation/screens/plans/EditPlanViewModel.kt` (uložení), `M/presentation/screens/plans/PlanDetailsViewModel.kt` (`computeSellUiVisible` -> dostupnost), `M/presentation/screens/plans/PlanDetailsScreen.kt` (`PlanActionBar`, dialog s důvodem), `R/values*/strings.xml`
- Test: `T/domain/usecase/SellAvailabilityTest.kt`, `T/presentation/screens/plans/EditPlanSellsTest.kt` (pokud VM jde sestavit; jinak test čisté funkce uložení)

**Rozhraní:**
- Produces: `sealed interface SellAvailability { Available; NoHoldings; TradingDisabled; MissingCredentials; ExchangeUnsupported }` a čistá `fun sellAvailability(allowSells: Boolean, tradingEnabled: Boolean, hasCredentials: Boolean, supportsLimitSell: Boolean, held: BigDecimal): SellAvailability?` (null = plán prodej nemá povolený, tlačítko se neukáže). Pořadí kontrol: `MissingCredentials`, `ExchangeUnsupported`, `TradingDisabled`, `NoHoldings`, jinak `Available`.
- PlanDetails: `PlanDetailsUiState.sellAvailability: SellAvailability?` nahrazuje `_sellUiVisible`. Tlačítko Prodat je vidět vždy, když není null; při jiném stavu než `Available` klepnutí otevře dialog s důvodem a akcí: `NoHoldings` -> „Přidat ruční záznam“ (otevře dialog z Úkolu 6); `TradingDisabled` -> „Zapnout prodeje“ (`setTradingEnabled(true)`); `MissingCredentials` -> přechod na připojení burzy; `ExchangeUnsupported` -> jen vysvětlení.
- Uložení plánu (Add i Edit): `allowSells = form.allowSells` (bez podmínky na globální přepínač); když `allowSells` je true, zavolá se `userPreferences.setTradingEnabled(true)`.
- Kontrola oprávnění klíče k obchodování je mimo rozsah (spec ji podmiňuje tím, že to burza umí zjistit; dnes to appka spolehlivě neumí).

- [ ] **Krok 1: Napiš padající testy** - `SellAvailabilityTest` pro každou kombinaci (bez povolení -> null; bez klíče -> `MissingCredentials`; ...; vše OK -> `Available`); uložení plánu s `allowSells = true` při vypnutém globálním přepínači -> plán má `allowSells = true` a přepínač je zapnutý.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj.** Texty důvodů: `sell_unavailable_no_holdings` (en „This plan holds no %1$s. Add a manual entry with what you hold on this account.“ / cs „Tento plán nedrží žádné %1$s. Přidej ruční záznam s tím, co na tomto účtu máš.“), `sell_unavailable_trading_disabled`, `sell_unavailable_missing_credentials`, `sell_unavailable_exchange_unsupported` (formulace na implementátorovi, stejný styl).
- [ ] **Krok 4: Spusť testy, musí projít.**
- [ ] **Krok 5: Commit** `feat(sell): sells section always visible, sell button explains why it is unavailable`

---

### Úkol 9: Export a obnova ručních záznamů

**Soubory:**
- Modify: `M/domain/model/BackupModels.kt` (`BackupExportOptions.includeManualEntries: Boolean = true`, `BackupDataCounts`), `M/data/local/BackupDataCollector.kt` (`collect`, `getDataCounts`), `M/data/local/BackupDataRestorer.kt` (deduplikace), `M/data/local/Daos.kt` (`findManualEntry`), `M/presentation/screens/backup/BackupExportViewModel.kt`, `M/presentation/screens/backup/BackupExportScreen.kt` (`SelectDataStep`), `R/values*/strings.xml`
- Test: `T/data/local/BackupPlanRoundTripTest.kt`

**Rozhraní:**
- Collector: transakce do zálohy = (`includeTransactions` ? všechny neruční : žádné) + (`includeManualEntries` ? ruční : žádné). `BackupDataCounts.manualEntries: Int`.
- Restorer: ruční záznam (`isManualEntry == true`) se přeskočí, pokud v cílovém (přemapovaném) plánu existuje ruční záznam se stejným `executedAt` a stejným `cryptoAmount` a `price` (porovnání `compareTo == 0`). DAO: `suspend fun findManualEntries(planId: Long, executedAt: Instant): List<TransactionEntity>`.
- UI: v kroku „Vybrat data“ nová karta `backup_include_manual_entries` (en „Manual entries (%1$d)“ / cs „Ruční záznamy (%1$d)“) s popisem `backup_include_manual_entries_hint` (en „Opening positions you entered by hand. They cannot be reloaded from the exchange.“ / cs „Počáteční stavy zadané ručně. Z burzy je znovu načíst nejde.“), ve výchozím stavu zapnutá.

- [ ] **Krok 1: Napiš padající testy**
  - `backup with only manual entries`: `includeTransactions = false`, `includeManualEntries = true` -> záloha obsahuje jen ruční záznam.
  - `restoring the same backup twice does not duplicate manual entries`: obnova 2× v režimu Merge -> jeden ruční záznam.
  - `manual entries off excludes them`: `includeTransactions = true`, `includeManualEntries = false` -> v záloze nejsou.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj.**
- [ ] **Krok 4: Spusť testy, musí projít.**
- [ ] **Krok 5: Commit** `feat(backup): export and restore manual entries`

---

### Úkol 10: Výchozí datum importu přes API po ručním záznamu

**Soubory:**
- Modify: `M/domain/usecase/ImportTradeHistoryUseCase.kt`, `M/presentation/screens/plans/PlanDetailsViewModel.kt` (`showImportDialog` ~418)
- Test: `T/domain/usecase/DefaultImportRangeTest.kt`

**Rozhraní:**
- Produces: `fun defaultImportRange(transactions: List<TransactionEntity>): ImportRange` v `ImportTradeHistoryUseCase.kt` (companion nebo top-level): vezme vyplněné nákupy (`side == BUY && status.hasFilledPortion`); pokud žádné -> `AllHistory`; pokud nejnovější je ruční záznam -> `SinceDate(jeho executedAt.toEpochMilli())`; jinak `SinceLastPurchase`.
- `showImportDialog()` použije `defaultImportRange` místo dnešního `if (lastPurchase != null) SinceLastPurchase else AllHistory`.

- [ ] **Krok 1: Napiš padající test** - prázdný seznam -> `AllHistory`; jen ruční záznam z 1. 3. -> `SinceDate(1. 3.)`; ruční záznam 1. 3. + nákup z burzy 5. 3. -> `SinceLastPurchase`; ruční záznam 1. 3. + FAILED nákup 5. 3. -> `SinceDate(1. 3.)`.
- [ ] **Krok 2: Spusť, musí selhat.**
- [ ] **Krok 3: Implementuj.**
- [ ] **Krok 4: Spusť test, musí projít.**
- [ ] **Krok 5: Commit** `feat(import): default import date after a manual entry`

---

### Úkol 11: Závěrečné ověření

- [ ] **Krok 1:** Celá sada testů jednou (`./gradlew testDebugUnitTest`), očekávané 0 selhání.
- [ ] **Krok 2:** `lintDebug` - žádné nové chyby oproti `main` (14 existujících chyb je známých).
- [ ] **Krok 3:** Release build s R8 (`assembleRelease`; podepisování lokálně chybí, ověř jen, že R8 projde a nové Gson modely zálohy nejsou přejmenované - `app/build/outputs/mapping/release/mapping.txt`).
- [ ] **Krok 4:** Emulátor (seed `ScreenshotSetupTest`, viz `CLAUDE.md`): 5× „Koupit teď“ u denního plánu -> od 4. nákupu silnější dialog, plán zůstane aktivní; založení plánu „Jen prodej“ s počátečním stavem; tlačítko Prodat a jeho vysvětlení; export zálohy s „Ruční záznamy“. Reálné nákupy jen v sandboxu.
