# Formát částek v polích a zisk v průvodci prodejem - implementační plán

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pole pro částky zobrazují čísla podle jazyka (oddělovač tisíců + desetinný oddělovač) a průvodce prodejem ukazuje zisk ve fiat i u žebříku, čistého výnosu a potvrzení.

**Architecture:** Jedna sdílená `VisualTransformation` + normalizace vstupu (`,` -> `.`) v `presentation/components/DecimalInput.kt`; surová hodnota ve stavu zůstává s `.`, ViewModely se nemění. Zisk se počítá čistou funkcí v `SellCalculatorMath`/`LadderGenerator` a jen se zobrazuje v `SellWizardBottomSheet`.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Robolectric 4.14.1 (JDK 21), JUnit.

**Spec:** `docs/superpowers/specs/2026-12-07-amount-input-format-and-sell-profit-design.md`

## Global Constraints

- Nové texty v `values/strings.xml` i `values-cs/strings.xml`, čeština s diakritikou, bez dlouhé pomlčky (U+2014).
- Surová hodnota v UI stavu (`String`) obsahuje jen číslice a nejvýš jednu `.`; ViewModely a parsování (`toBigDecimalOrNull`) se nemění.
- Formátování podle `Locale.getDefault()` (`DecimalFormatSymbols`): CS skupiny = nezlomitelná mezera, desetinná čárka; EN `,` a `.`.
- Zisk = čistý výnos po poplatcích - množství × průměrná nákupní cena; bez průměru se nezobrazuje (`-`).
- Commit končí řádkem `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

- Kurzor při psaní uprostřed čísla s oddělovači (offset mapping) nesmí skákat ani padat (IndexOutOfBounds).
- Vložení „1 234,5“ ze schránky nebo psaní čárky na české klávesnici dá surově `1234.5`.
- Druhý desetinný oddělovač se ignoruje (`1.2.3` nevznikne).
- Záporný zisk (prodej pod průměrem) se zobrazí se znaménkem minus a chybovou barvou, ne „+-“.
- Prázdné pole a samotná „.“ nespadnou ani se nezobrazí nesmyslně.

---

### Task 1: Sdílené formátování vstupu částek

**Files:**
- Create: `accbot-android/app/src/main/java/com/accbot/dca/presentation/components/DecimalInput.kt`
- Modify: `accbot-android/app/src/main/java/com/accbot/dca/presentation/screens/plans/sell/SellWizardBottomSheet.kt` (odstranit privátní `ThousandSeparator` a `formatThousands`, použít nové API)
- Test: `accbot-android/app/src/test/java/com/accbot/dca/presentation/components/DecimalInputTest.kt`

**Interfaces:**
- Produces:
  - `fun normalizeDecimalInput(input: String): String` - odstraní mezery (vč. U+00A0, U+202F) a znaky seskupení, `,` převede na `.`, ponechá jen číslice a první `.` (další oddělovače zahodí).
  - `fun formatDecimalForDisplay(raw: String, groupingSeparator: Char, decimalSeparator: Char): String` - seskupí celou část po 3 číslicích, `.` nahradí `decimalSeparator`.
  - `class LocaleDecimalTransformation(groupingSeparator: Char = <locale>, decimalSeparator: Char = <locale>) : VisualTransformation` s korektním `OffsetMapping`.
  - `val AmountVisualTransformation: VisualTransformation` (instance podle aktuální locale) - pro použití v polích.

- [ ] **Krok 1: Failing testy** (`DecimalInputTest`, čisté JUnit bez Robolectricu):
  - `normalizeDecimalInput("1 234,5") == "1234.5"`, `("1 234.50") == "1234.50"`, `("1.2.3") == "1.23"` (první `.` zůstane, další oddělovače se zahodí), `(",5") == ".5"`, `("") == ""`, `("abc12") == "12"`.
  - `formatDecimalForDisplay("1234567.5", ' ', ',') == "1 234 567,5"`, `("1000", ',', '.') == "1,000"`, `("999", ' ', ',') == "999"`, `(".5", ' ', ',') == ",5"`, `("", ' ', ',') == ""`, `("1234.", ' ', ',') == "1 234,"`.
  - OffsetMapping (přes `LocaleDecimalTransformation(' ', ',').filter(AnnotatedString("1234567.5"))`): `originalToTransformed(0)==0`, `(1)==1`, `(2)==3` („1 2“), `(9)==11` (konec), `transformedToOriginal(11)==9`, `transformedToOriginal(2)==1`; pro každé `o in 0..raw.length` platí `transformedToOriginal(originalToTransformed(o)) == o`.
- [ ] **Krok 2:** Spusť test, ověř FAIL (kompilace).
- [ ] **Krok 3:** Implementuj `DecimalInput.kt`; v `SellWizardBottomSheet` nahraď `ThousandSeparator` za `AmountVisualTransformation` a smaž starý kód.
- [ ] **Krok 4:** `./gradlew testDebugUnitTest --tests "*DecimalInputTest*"` -> PASS.
- [ ] **Krok 5:** Commit `feat(ui): locale-aware decimal input formatting`.

### Task 2: Nasazení na všechna pole částek

**Files:**
- Modify: `presentation/components/CommonComponents.kt` (pole částky ~734), `presentation/plan/PlanFormContent.kt` (cílová částka ~270, cíl zisku ~330), `presentation/components/ManualEntryFields.kt` (cena, zaplaceno, množství krypta), `presentation/screens/plans/sell/SellWizardBottomSheet.kt` (pole ~382, ~418, ~507, ~557 a od/do žebříku v režimu ceny ~985/995)
- Modify: `presentation/plan/PlanFormDelegate.kt:206` - natvrdo „Zadej platne cislo“ nahradit string resource (EN „Enter a valid number“, CS „Zadej platné číslo“).
- Test: `accbot-android/app/src/test/java/com/accbot/dca/presentation/components/ManualEntryFieldsTest.kt` (rozšířit)

**Interfaces:**
- Consumes: `normalizeDecimalInput`, `AmountVisualTransformation` z Task 1.
- Každé dotčené pole: `onValueChange = { onX(normalizeDecimalInput(it)) }`, `visualTransformation = AmountVisualTransformation`, `KeyboardType.Decimal`. Pole procent (žebřík v režimu „zisk %“) a počet příkazů zůstávají bez seskupení, ale normalizace čárky platí i pro ně.

- [ ] **Krok 1: Failing test** v `ManualEntryFieldsTest`: zadání `"30000"` do ceny zobrazí v uzlu text `"30 000"` (s locale CS nastaveným v testu přes `Locale.setDefault(Locale("cs","CZ"))` a obnovou v `@After`; porovnávej po nahrazení U+00A0 obyčejnou mezerou) a zadání `"0,5"` do množství uloží surovou hodnotu `0.5` (dopočtené zaplaceno = 15 000).
- [ ] **Krok 2:** FAIL.
- [ ] **Krok 3:** Nasaď na pole výše; doplň string resource pro chybu platného čísla.
- [ ] **Krok 4:** `--tests "*ManualEntryFieldsTest*" --tests "*PlanFormStateTest*" --tests "*DecimalInputTest*"` -> PASS.
- [ ] **Krok 5:** Commit `feat(ui): grouped amount inputs across plan, manual entry and sell forms`.

### Task 3: Zisk v průvodci prodejem

**Files:**
- Modify: `presentation/screens/plans/sell/LadderGenerator.kt` nebo `SellCalculatorMath.kt` - čistá funkce zisku.
- Modify: `presentation/screens/plans/sell/SellWizardBottomSheet.kt` - `LadderPreviewTable` (~1052), pole čistého výnosu (~507), potvrzení jednoho příkazu (~786).
- Modify: oba `strings.xml`.
- Test: `accbot-android/app/src/test/java/com/accbot/dca/presentation/screens/plans/sell/SellProfitTest.kt`

**Interfaces:**
- Produces: `object SellProfit { fun net(cryptoAmount: BigDecimal, price: BigDecimal, feeRate: BigDecimal): BigDecimal; fun profit(cryptoAmount: BigDecimal, netProceeds: BigDecimal, avgBuyPrice: BigDecimal?): BigDecimal?; fun profitPct(cryptoAmount: BigDecimal, profit: BigDecimal?, avgBuyPrice: BigDecimal?): BigDecimal? }` (pct jako procenta, 1 desetinné místo, HALF_UP; null když avg null nebo <= 0).
- Nové stringy: `sell_wizard_ladder_total_with_profit` = EN „If fully filled: proceeds %1$s %3$s · profit %2$s %3$s (%4$s)“ / CS „Při plném vyplnění: výnos %1$s %3$s · zisk %2$s %3$s (%4$s)“; `sell_wizard_net_profit_line` = EN „= profit %1$s %2$s (%3$s)“ / CS „= zisk %1$s %2$s (%3$s)“; `sell_wizard_confirm_profit` = EN „Profit (after fees):“ / CS „Zisk (po poplatcích):“. Stávající `sell_wizard_ladder_preview_total` použij, když průměr chybí.

- [ ] **Krok 1: Failing testy** `SellProfitTest`: příklad ze spec - `profit(0.001, net=60, avg=30000) == 30.00`, `profitPct(0.001, 30, 30000) == 100.0`; poplatek: `net(0.001, 60000, 0.001) == 59.94`; ztráta: `profit(0.001, 25, 30000) == -5.00`, `profitPct == -16.7`; `profit(…, avg=null) == null`, `profitPct(…, avg=0) == null`.
- [ ] **Krok 2:** FAIL.
- [ ] **Krok 3:** Implementuj `SellProfit`; v `LadderPreviewTable` ve sloupci „Zisk“ zobraz fiat zisk řádku (`NumberFormatters.fiat`, znaménko `+`/`-`, barva úspěch/chyba) a pod ním menší % formátované podle locale (`NumberFormat` s 1 des. místem, ne `toPlainString`); souhrn pod tabulkou se ziskem; pod polem čistého výnosu živý řádek zisku; v potvrzení jednoho příkazu řádek zisku. Bez průměru „-“ a souhrn jen s výnosem.
- [ ] **Krok 4:** `--tests "*SellProfitTest*"` + kompilace -> PASS.
- [ ] **Krok 5:** Commit `feat(sell): show fiat profit in ladder, net field and confirmation`.
