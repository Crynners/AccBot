package com.accbot.dca.presentation.changelog

// Generated from changelog.json by scripts/generate-changelog.sh
// Do not edit manually — run the generator script after updating changelog.json

object ChangelogData {
    val entries: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            versionCode = 29700,
            version = "2.9.7",
            titles = mapOf(
                "cs" to "Přihlášení ke KuCoinu a Nano",
                "en" to "KuCoin Sign-in & Nano",
            ),
            features = mapOf(
                "cs" to listOf(
                    "KuCoin (experimentální): AccBot nově podepisuje požadavky tak, jak KuCoin vyžaduje. Dosud se klíč ke KuCoinu nejspíš nedal připojit, zkuste to proto prosím znovu. Přihlášení ani nákupy jsme se skutečným účtem nevyzkoušeli, začněte proto s malou částkou.",
                    "Nová mince na KuCoinu: Nano (XNO), za USDT.",
                ),
                "en" to listOf(
                    "KuCoin (experimental): AccBot now signs requests the way KuCoin requires. Until now a KuCoin key most likely could not be connected, so please try it again. We have not tried sign-in or purchases with a real account, so start with a small amount.",
                    "New coin on KuCoin: Nano (XNO), for USDT.",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 29600,
            version = "2.9.6",
            titles = mapOf(
                "cs" to "Starší ceny v grafech, BNB a Nano",
                "en" to "Older Prices in Charts, BNB & Nano",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Důležité pro plány BNB se strategií DCA dle ATH: nově se řídí svým násobičem. Dosud vždy nakupovaly základní částku, takže nákupy mohou být větší i menší. Zkontrolujte si prosím částku plánu.",
                    "Pro BNB se načítají tržní ceny na přehledu, v portfoliu i v grafech.",
                    "Grafy po nové instalaci nebo u nového páru zase ukazují ceny starší než rok.",
                    "Nová mince na Krakenu: Nano (XNO), za EUR a USD.",
                    "Plány na Krakenu kontrolují aktuální minimální objednávku burzy pro danou minci.",
                    "Coinbase (experimentální) podporuje současné API klíče. Uložený starý klíč je potřeba vyměnit, postup je v aplikaci. Import historie načte všechny obchody. Přihlášení, nákupy ani import jsme se skutečným účtem nevyzkoušeli, začněte proto s malou částkou.",
                ),
                "en" to listOf(
                    "Important for BNB plans with the ATH-based strategy: they now follow their multiplier. Until now they always bought the base amount, so your purchases can get larger or smaller. Please check the plan's amount.",
                    "Market prices now load for BNB, on the dashboard, in the portfolio and in charts.",
                    "Charts show prices older than a year again after a new install or for a new pair.",
                    "New coin on Kraken: Nano (XNO), for EUR and USD.",
                    "Kraken plans check the exchange's current minimum order for the coin.",
                    "Coinbase (experimental) supports the current API keys. A saved old key has to be replaced, the steps are in the app. History import loads all trades. We have not tried sign-in, purchases or import with a real account, so start with a small amount.",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 29500,
            version = "2.9.5",
            titles = mapOf(
                "cs" to "Bezpečnější API klíče a celá historie z Krakenu",
                "en" to "Safer API Keys & Full Kraken History",
            ),
            features = mapOf(
                "cs" to listOf(
                    "U existujícího připojení k burze můžete vyměnit API klíč.",
                    "AccBot vás upozorní, když nový API klíč povoluje výběry, pokud to burza umí sdělit. AccBot toto oprávnění nepotřebuje.",
                    "Volba automatického výběru zmizela, protože AccBot nikdy žádné výběry neodesílal.",
                    "Import historie z Krakenu načte všechny nákupy daného páru, ne jen posledních 50 obchodů.",
                    "Export API klíčů vyžaduje otisk prstu, obličej nebo zámek obrazovky.",
                    "„Smazat všechna data“ odstraní i sdílené plány a data ze sandboxu.",
                ),
                "en" to listOf(
                    "You can now replace the API key of an existing exchange connection.",
                    "AccBot tells you when a new API key allows withdrawals, on exchanges that report it. AccBot does not need that permission.",
                    "The automatic withdrawal option was removed, because AccBot never sent any withdrawals.",
                    "Importing history from Kraken now loads all purchases of the pair, not just the latest 50 trades.",
                    "Exporting API keys asks for your fingerprint, face or screen lock.",
                    "\"Delete all data\" now also removes shared plans and sandbox data.",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 29400,
            version = "2.9.4",
            titles = mapOf(
                "cs" to "Plány jen pro prodej a zisk při prodeji",
                "en" to "Sell-Only Plans & Profit When Selling",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Nový plán jen pro prodej pro krypto, které už na účtu burzy máte. Počáteční stav zadáte jako libovolné dvě hodnoty z ceny, množství a zaplacené částky, třetí se dopočítá. S tímto plánem AccBot nikdy nenakupuje.",
                    "Nákupy mimo AccBot můžete do libovolného plánu přidat jako ruční záznamy. Počítají se do průměrné nákupní ceny a statistik, jsou součástí zálohy a import přes API po nich začíná od jejich data.",
                    "Koupit teď nad bezpečnostním limitem už nákup neodmítne. Ukáže, kolikrát a za kolik plán za posledních 24 hodin nakoupil, a požádá o potvrzení. Blokované zůstávají jen automatické nákupy.",
                    "Pole pro částky zobrazují oddělovač tisíců a desetinnou čárku podle jazyka. Vložená čísla v obou formátech se přečtou správně.",
                    "Průvodce prodejem ukazuje zisk v penězích, nejen výnos: u každého příkazu žebříku, v součtu i na potvrzení. Výnos i zisk jsou vždy po poplatcích.",
                    "Ikona u průměrné nákupní ceny vysvětluje, jak se počítá a že dřívější prodeje ubírají nejdřív nejlevnější nákupy.",
                ),
                "en" to listOf(
                    "New sell-only plan for crypto you already hold on the exchange account. Enter the opening position as any two of price, amount and amount paid, the third is calculated. AccBot never buys with this plan.",
                    "Add purchases made outside AccBot to any plan as manual entries. They count in the average buy price and statistics, are included in backups, and an API import after them starts from their date.",
                    "Buy Now above the safety limit no longer refuses to buy. It shows how many times the plan bought in the last 24 hours and for how much, and asks you to confirm. Only automatic buys stay blocked.",
                    "Amount fields show thousands separators and the decimal separator of your language. Pasted numbers in either format are read correctly.",
                    "The sell wizard shows profit in money, not just proceeds: for every order of a ladder, in the total and on the confirmation. Proceeds and profit are always after fees.",
                    "An info icon next to the average buy price explains how it is calculated and that earlier sells use up the cheapest buys first.",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 29300,
            version = "2.9.3",
            titles = mapOf(
                "cs" to "Sdílené plány na přehledu",
                "en" to "Shared Plans on Your Dashboard",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Plán se živými aktualizacemi můžete sdílet jako QR kód. Druhý telefon ho naskenuje v AccBotu, heslo předáte zvlášť.",
                    "Plány sdílené s vámi jsou na přehledu pod vašimi plány a mají vlastní stránku v grafech. Jsou jen pro čtení a nezapočítávají se do vašeho portfolia.",
                    "Historii sdíleného plánu stáhnete stejně jako u vlastních plánů: od posledního nákupu, od data nebo od začátku plánu.",
                    "Sdílené plány se obnoví stažením přehledu dolů a při otevření aplikace po plánovaném nákupu.",
                    "Každé pole s heslem má očíčko, abyste si mohli zkontrolovat, co jste napsali.",
                    "Klávesnice už nezakrývá pole ani tlačítka a dialogy sdílení a hesla už nejde zavřít omylem klepnutím mimo ně.",
                ),
                "en" to listOf(
                    "Share a plan with live updates as a QR code. The other phone scans it in AccBot, the password is given separately.",
                    "Plans shared with you appear on the dashboard below your own plans and have their own chart page. They are read-only and not counted in your portfolio totals.",
                    "Download the history of a shared plan the same way as for your own plans: since the last purchase, from a date, or from the plan start.",
                    "Shared plans refresh when you pull down on the dashboard and when you open the app after a scheduled purchase.",
                    "Every password field has an eye icon to check what you typed.",
                    "The keyboard no longer hides fields and buttons, and the share and password dialogs can no longer be closed by an accidental tap outside them.",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 29200,
            version = "2.9.2",
            titles = mapOf(
                "cs" to "Snazší sdílení a rychlejší import",
                "en" to "Easier Sharing & Faster Import",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Živé sdílení plánu může místo nového klíče použít API klíč plánu, po jasném varování, že příjemce dostane plný přístup. Doporučená výchozí volba zůstává nový klíč jen pro čtení.",
                    "Klíč jen pro čtení pro sdílení zadáte stejným formulářem jako při připojení burzy, včetně skenování QR kódu.",
                    "Import přes API nově ve výchozím stavu začíná od posledního nákupu plánu. Pořád můžete zvolit datum nebo celou historii.",
                ),
                "en" to listOf(
                    "Live plan sharing can now use the plan's own API key instead of a new one, after a clear warning that the recipient gets full access to it. A new read-only key stays the recommended default.",
                    "Enter the read-only key for sharing with the same form as when connecting an exchange, including QR scanning.",
                    "Import via API now starts from the plan's last purchase by default. You can still choose a date or the whole history.",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 29100,
            version = "2.9.1",
            titles = mapOf(
                "cs" to "Sdílení plánů a přehlednější aplikace",
                "en" to "Plan Sharing & a Clearer App",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Nová sekce Vyžaduje pozornost v Přehledu: úkoly zmizí po vyřešení, upozornění jde zavřít. Karta plánu ukazuje poslední nákup a otevřené prodeje.",
                    "Sdílení plánu jen pro čtení: pošlete snímek, nebo živé aktualizace se samostatným klíčem jen pro čtení v souboru chráněném heslem.",
                    "Nepotvrzený nákup zkontrolujete dvěma jasnými volbami, včetně ověření podle čísla příkazu.",
                    "Srozumitelné chybové hlášky, které řeknou, co se stalo a co dělat.",
                    "AccBot hlídá automatické nákupy: úsporu baterie, přesné budíky a oznámení, s tlačítkem Opravit.",
                    "Detail plánu s panelem akcí, jednodušší prodej a nastavení rozdělené do skupin.",
                    "Při výpadku sítě AccBot nákup sám zopakuje a nejisté nákupy dohledá v historii burzy.",
                    "Zálohy zachovávají názvy a pořadí plánů. Obnovené plány zůstávají pozastavené ke kontrole.",
                ),
                "en" to listOf(
                    "New \"Needs attention\" section on the dashboard: tasks disappear once resolved, notices can be dismissed. Plan cards show the last purchase and open sells.",
                    "Share a plan read-only: send a snapshot, or live updates with a separate read-only exchange key in a password-protected file.",
                    "Review an unconfirmed purchase with two clear choices, including verification by order ID.",
                    "Clear error messages that say what happened and what to do.",
                    "Automatic purchases are monitored: battery optimization, exact alarms and notifications, with a Fix button.",
                    "Plan details with an action bar, a simpler sell wizard and settings grouped into sections.",
                    "After a network outage AccBot retries the purchase itself and looks up uncertain purchases in the exchange history.",
                    "Backups keep plan names and order. Restored plans stay paused for review.",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 28000,
            version = "2.8.0",
            titles = mapOf(
                "cs" to "Prodej kryptoměn a zisk portfolia",
                "en" to "Sell Your Crypto & Portfolio P&L",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Prodávejte krypto přímo z aplikace - jednorázový prodej za vaši cílovou cenu, nebo žebříček prodejních příkazů",
                    "Přehled otevřených prodejních příkazů s možností je kdykoliv zrušit",
                    "Portfolio nově zobrazuje realizovaný a celkový zisk/ztrátu",
                    "Filtrování historie transakcí podle plánu",
                    "Přehlednější graf portfolia",
                    "Spolehlivější naplánované i ruční nákupy",
                    "Různé opravy chyb a vylepšení stability",
                ),
                "en" to listOf(
                    "Sell crypto right from the app - a single sell at your target price, or a ladder of sell orders",
                    "Track open sell orders and cancel them anytime",
                    "Portfolio now shows realized and total profit/loss",
                    "Filter transaction history by plan",
                    "Cleaner portfolio chart",
                    "More reliable scheduled and manual purchases",
                    "Various bug fixes and stability improvements",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 27000,
            version = "2.7.0",
            titles = mapOf(
                "cs" to "Spolehlivější nákupy a lepší UX",
                "en" to "Reliable Purchases & Better UX",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Aplikace nyní upozorní, pokud opustíte nastavení plánu bez uložení",
                    "Zmeškané nákupy po výpadku připojení nebo restartu telefonu se automaticky detekují a nabídne se jejich doběhnutí",
                    "Při selhání nákupu kvůli chybějícímu internetu dostanete notifikaci — s tlačítkem pro okamžité spuštění přímo na úvodní obrazovce",
                    "Notifikace o nákupu ukazují zpoždění, pokud proběhl později než bylo naplánováno",
                    "Binance: vylepšené zobrazení částek a informace o velikosti lotu pro každé krypto",
                    "Obrazovka exportu zálohy má nyní tlačítko Hotovo pro zavření",
                    "Různé opravy chyb a vylepšení stability",
                ),
                "en" to listOf(
                    "App now warns you before leaving unsaved changes in plan settings",
                    "Missed purchases are detected and can be recovered after going offline or rebooting",
                    "You'll get notified when a purchase fails due to no internet — with a retry button right on the dashboard",
                    "Purchase notifications show the delay when a buy happened later than scheduled",
                    "Binance: improved amount display and lot size info for each crypto",
                    "Backup export screen now has a Done button to close it",
                    "Various bug fixes and stability improvements",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 26100,
            version = "2.6.1",
            titles = mapOf(
                "cs" to "DRY refaktoring a Binance USDC",
                "en" to "DRY Refactor & Binance USDC",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Sdílený CredentialFormDelegate — méně duplicitního kódu napříč 4 ViewModely",
                    "Sdílený dialog výsledku API importu na 3 obrazovkách",
                    "Jednotný AccBotTopAppBar na 11 obrazovkách",
                    "Binance: přechod z USDT na USDC, minimální objednávka snížena na 5",
                    "Rychlé částky: 5, 10, 25, 50, 100 (dříve 25–500)",
                    "Výchozí částka DCA plánu nastavena na minimum burzy",
                    "Oprava zobrazení minimální částky — bez zbytečných nul",
                    "Extrakce KuCoin signed-request helperu a ROI výpočtu",
                ),
                "en" to listOf(
                    "Shared CredentialFormDelegate — less duplicate code across 4 ViewModels",
                    "Shared API import result dialog across 3 screens",
                    "Unified AccBotTopAppBar across 11 screens",
                    "Binance: switch from USDT to USDC, min order lowered to 5",
                    "Quick amounts: 5, 10, 25, 50, 100 (was 25–500)",
                    "Default DCA plan amount set to exchange minimum",
                    "Fix min order size display — strip trailing zeros",
                    "Extract KuCoin signed-request helper and ROI calculation",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 26000,
            version = "2.6.0",
            titles = mapOf(
                "cs" to "Výkon a chytré obnovování",
                "en" to "Performance & Smart Refresh",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Chytré obnovování — Dashboard a Portfolio načítají data jen když jsou zastaralá (5 min)",
                    "SQL filtrování v historii transakcí — rychlejší s velkým množstvím dat",
                    "Debounce vyhledávání (300ms) — plynulejší psaní v historii",
                    "Cachování Fear & Greed indexu (1h TTL) — méně API volání",
                    "Real-time cena v grafu portfolia — dnešní bod se aktualizuje okamžitě",
                    "Optimalizované pořadí načítání tržních dat — warm-up cache před dotazy na ceny",
                    "Nový DB index na transakcích pro rychlejší filtrované dotazy",
                    "Úklid repositáře — archivace neaktivních .NET, Docker a legacy projektů",
                ),
                "en" to listOf(
                    "Smart refresh — Dashboard and Portfolio only reload when data is stale (5 min)",
                    "SQL-level filtering in transaction history — faster with large datasets",
                    "Search debounce (300ms) — smoother typing in history search",
                    "Fear & Greed index caching (1h TTL) — fewer API calls",
                    "Real-time price in portfolio chart — today's data point updates immediately",
                    "Market data fetch order optimized — cache warm-up before price lookups",
                    "New DB index on transactions for faster filtered queries",
                    "Repository cleanup — archived inactive .NET, Docker and legacy projects",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 25200,
            version = "2.5.2",
            titles = mapOf(
                "cs" to "Oprava grafu a branding",
                "en" to "Chart Fix & Branding",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Oprava pádu grafu portfolia s jedinou transakcí",
                    "Použití ceny transakce jako zálohy, když chybí denní cenová data",
                    "#OwnYourDCA branding v Nastavení",
                ),
                "en" to listOf(
                    "Fix portfolio chart crash with a single transaction",
                    "Use transaction execution price as fallback when daily price data is missing",
                    "#OwnYourDCA branding in Settings",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 25100,
            version = "2.5.1",
            titles = mapOf(
                "cs" to "Own your DCA — Branding a opravy",
                "en" to "Own your DCA — Branding & Bugfixes",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Nový slogan: DCA patří vám, ne burze ani žádné třetí straně",
                    "Aktualizované texty na landing page a uvítací obrazovce",
                    "Drobné opravy: reset časovače, minimum Coinmate EUR, auto-aktivace Market Pulse",
                ),
                "en" to listOf(
                    "New tagline: Own your DCA — your keys, your data, your rules",
                    "Updated landing page and welcome screen messaging",
                    "Minor fixes: timer reset, Coinmate EUR minimum, Market Pulse auto-activation",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 25000,
            version = "2.5.0",
            titles = mapOf(
                "cs" to "Sjednocené UX burz a vylepšení onboardingu",
                "en" to "Unified Exchange UX & Onboarding Improvements",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Experimentální burzy — vyzkoušejte nové burzy a požádejte o chybějící",
                    "Informační list Market Pulse — vysvětlení Fear & Greed a vzdálenosti od ATH",
                    "Onboarding obrazovka oprávnění — přehledné nastavení notifikací a baterie",
                    "Sjednocené UI výběru burzy na všech obrazovkách",
                    "Coinmate paste-only zadávání credentials s API URL dle jazyka",
                    "Plná přesnost satoshi pro částky pod 1 jednotku kryptoměny",
                    "Rychlé částky filtrované dle minimální velikosti objednávky",
                    "Vylepšené instrukce při vytváření plánu a scrollovatelné kroky",
                ),
                "en" to listOf(
                    "Experimental exchanges — try new exchanges and request missing ones",
                    "Market Pulse info sheet — learn what Fear & Greed and ATH distance mean",
                    "Onboarding Permissions screen — guided notification and battery setup",
                    "Unified exchange selection UI across all screens",
                    "Coinmate paste-only credential flow with locale-aware API URL",
                    "Full satoshi precision for sub-1 crypto amounts",
                    "Quick amounts filtered by exchange minimum order size",
                    "Improved plan creation instructions and scrollable steps",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 24200,
            version = "2.4.2",
            titles = mapOf(
                "cs" to "Notifikace reagující na změnu jazyka",
                "en" to "Locale-Aware Notifications",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Notifikace se okamžitě přerenderují při přepnutí jazyka",
                    "Strukturované šablony notifikací (templateArgs) pro jazykově nezávislé ukládání",
                    "Podpora zálohování a obnovy notifikací",
                ),
                "en" to listOf(
                    "Notifications re-render instantly when switching language",
                    "Structured notification templates (templateArgs) for locale-independent storage",
                    "Notification backup & restore support",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 24100,
            version = "2.4.1",
            titles = mapOf(
                "cs" to "Opravy stability a CI",
                "en" to "Stability & CI Fixes",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Oprava R8 obfuskace narušující parsování API odpovědí v release buildech",
                    "Chytré cachování ATH dat — méně zbytečných síťových volání",
                    "Oprava CI pipeline — odstranění závislosti na PAT pro release workflow",
                ),
                "en" to listOf(
                    "Fix R8 obfuscation breaking API JSON parsing in release builds",
                    "Smart ATH caching — reduces redundant network calls",
                    "CI pipeline fix — remove PAT dependency for release workflow",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 24000,
            version = "2.4.0",
            titles = mapOf(
                "cs" to "Market Pulse, adaptivní grafy a čistší UI",
                "en" to "Market Pulse, Adaptive Charts & Cleaner UI",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Market Pulse karta na Dashboard — Fear & Greed ukazatel + vzdálenost od ATH",
                    "Sbalitelný Market Pulse s přepínačem v Nastavení",
                    "Adaptivní granularita grafů — denní, týdenní nebo měsíční dle rozsahu dat",
                    "Průměrná nákupní cena v grafech portfolia",
                    "Filtr data importu — výběr počátečního data pro API importy",
                    "Přehlednější obrazovka detailu plánu",
                    "Přečtené/nepřečtené notifikace se smazáním swipem",
                    "Přeorganizované Nastavení (méně sekcí, WCAG přístupnost)",
                    "Sjednocená 5-úrovňová klasifikace Fear & Greed",
                    "Vylepšení světlého motivu a opravy barev",
                    "Odstraněn CSV import (nahrazen API importem)",
                ),
                "en" to listOf(
                    "Market Pulse dashboard card — Fear & Greed gauge + ATH distance",
                    "Collapsible Market Pulse with settings toggle",
                    "Adaptive chart aggregation — daily, weekly, or monthly based on data span",
                    "Avg buy price line in portfolio charts",
                    "API import date filter — choose start date for imports",
                    "Consolidated plan details screen (cleaner layout)",
                    "Read/unread notifications with swipe-to-delete",
                    "Reorganized Settings (fewer sections, WCAG accessibility)",
                    "Unified Fear & Greed 5-level classification",
                    "Light theme polish and color fixes",
                    "Removed CSV import (replaced by API import)",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 23000,
            version = "2.3.0",
            titles = mapOf(
                "cs" to "Záloha a obnova",
                "en" to "Backup & Restore",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Šifrovaný export a import zálohy",
                    "Režimy obnovy: sloučení nebo nahrazení",
                    "Podpora importu seed phrase",
                ),
                "en" to listOf(
                    "Encrypted backup export and import",
                    "Merge or replace restore modes",
                    "Seed phrase import support",
                ),
            )
        ),
        ChangelogEntry(
            versionCode = 22100,
            version = "2.2.1",
            titles = mapOf(
                "cs" to "Sledování cílů, vyhledávání a motivy",
                "en" to "Goal Tracking, Search & Themes",
            ),
            features = mapOf(
                "cs" to listOf(
                    "Sledování cílů — nastavení cílové částky kryptoměny pro DCA plán",
                    "Výběr motivu — Tmavý, Světlý nebo Podle systému",
                    "Celkové shrnutí portfolia na Dashboard",
                    "Vyhledávání v historii transakcí",
                    "Informace o kanálu oznámení v Nastavení",
                    "Obrazovka Co je nového po aktualizacích",
                ),
                "en" to listOf(
                    "Goal tracking — set a target crypto amount for your DCA plan",
                    "Theme selection — choose Dark, Light, or System",
                    "Total portfolio summary on Dashboard",
                    "Transaction history search",
                    "Notification channel info in Settings",
                    "What's New screen after updates",
                ),
            )
        ),
    )

    fun getNewEntries(lastSeenVersionCode: Int): List<ChangelogEntry> =
        entries.filter { it.versionCode > lastSeenVersionCode }
}
