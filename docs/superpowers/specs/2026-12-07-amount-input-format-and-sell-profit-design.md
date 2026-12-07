# Formát částek v polích a zisk v průvodci prodejem - krátký návrh

Schváleno uživatelem 2026-12-07 („ano, pusť se do toho“). Navazuje na
`2026-12-07-manual-buy-confirm-and-sell-only-plans-design.md` (stejná větev, zatím nevydáno).

## Proč

1. Jinde v aplikaci se čísla zobrazují podle jazyka („30 000,00“), ale ve vstupních polích
   je „30000“, případně mix „1 000 000.00“ (mezera + desetinná tečka) v průvodci prodejem.
   Velké částky se tak špatně čtou a zadávání nepůsobí jednotně.
2. Průvodce prodejem ukazuje výnos, ale u žebříku (více příkazů) a na potvrzení ne zisk ve fiat.
   Uživatel si zisk počítá v hlavě (a plete si výnos se ziskem).

## Cíle

- Všechna vstupní pole pro fiat částky a ceny zobrazují číslo podle jazyka aplikace:
  oddělovač tisíců a desetinný oddělovač z aktuální locale (CS „1 000 000,50“, EN „1,000,000.50“).
- Psát jde tečku i čárku jako desetinný oddělovač; uložená (surová) hodnota má vždy `.`, takže
  ViewModely a parsování zůstávají beze změny.
- Žebřík: sloupec „Zisk“ ukazuje zisk ve fiat a pod ním menší %; pod tabulkou souhrn
  „Při plném vyplnění: výnos X · zisk +Y (+Z %) po poplatcích“. Tabulka se používá i na potvrzení.
- Pole „Čistý výnos (po poplatcích)“: pod ním živě „= zisk +Y (+Z %)“.
- Potvrzení jednoho příkazu: k výnosu přibude řádek „Zisk“ (po poplatcích).
- Procenta v tabulce se formátují podle jazyka („+10,0 %“, ne „+10.0 %“).

## Mimo rozsah

- Nastavení vlastního oddělovače tisíců v Nastavení (lze doplnit později; teď se drží jazyka aplikace
  stejně jako zobrazení jinde).
- Pole pro API klíče a čísla, která nejsou částky (počet příkazů, procenta v režimu „zisk %“ žebříku
  mohou zůstat bez seskupení).

## Výpočet zisku

Zisk = čistý výnos po poplatcích - prodané množství × průměrná nákupní cena
(průměr z plánu nebo ručně zadaný v průvodci). % = zisk / (množství × průměr).
Bez známé průměrné ceny se zisk nezobrazuje („-“). Pro žebřík se počítá po řádcích
(net řádku = množství × limit × (1 - feeRate)) a součtem.

## Přístupy

- **A (zvoleno):** sdílená `VisualTransformation` + normalizace vstupu v jednom souboru
  (`presentation/components/DecimalInput.kt`), nasazená na všechna pole částek. Surová hodnota
  zůstává s `.`. Jednotné, bez zásahu do ViewModelů.
- B: formátovat přímo text v `onValueChange` (ukládat „1 000,50“). Zavrženo - musel by se měnit
  každý parser ve ViewModelech a hrozí chyby kurzoru.
- C: nastavitelný oddělovač v Nastavení. Zavrženo pro teď (mimo rozsah, viz výše).

## Na stavitele

Konkrétní seznam polí (plánový formulář, počáteční stav, cíle, průvodce prodejem, ostatní pole
s `KeyboardType.Decimal` pro částky) a umístění textů zisku v UI.
