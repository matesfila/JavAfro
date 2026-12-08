# JavAfro

Prehrávač afrických rytmov so Swing GUI, YAML editorom a zvukovými samplami.

Pre programátorov: [technická dokumentácia](docs/TECHNICKA_DOKUMENTACIA.md)
opisuje architektúru, objektovú štruktúru, zodpovednosti tried a modulov,
tok prehrávania a miesta pre rozšírenie Java aj webovej verzie.

## Konfigurácia aplikácie

Predvolené nastavenia sú v [javafro.yaml](javafro.yaml):

| Nastavenie | Význam |
| --- | --- |
| `playback.defaultTrackVolume` | Predvolená hlasitosť každého nástroja (spoločná pre všetky) v mixeri, celé číslo 0–100 %, predvolene 40. Hodnota zodpovedá percentám v UI. |
| `playback.defaultMasterVolume` | Predvolená master hlasitosť v mixeri, celé číslo 0–100 %, predvolene 25. |
| `playback.humanize` | Počiatočná humanizácia 0–100; posuvník ju môže zmeniť počas hrania. |
| `playback.humanizeApplianceProbability` | Pravdepodobnosť použitia humanizácie na každú notu, celé číslo 0–100, predvolene 100. Pri 50 sa pre každú notu nezávisle rozhodne s pravdepodobnosťou 50 %. |
| `playback.humanizeMaxOffsetMs` | Maximálny časový posun ±ms pri humanizácii 100 % (0–1000, predvolene 30). Hodnota 0 vypne časové odchýlky. |
| `playback.humanizeDynamic` | Globálna odchýlka gain samplov pri humanize 100, predvolene ±0,07 ako pôvodné `HUMANIZE_DYNAMIC`. |
| `playback.humanizePitch` | Globálna odchýlka rate samplov pri humanize 100, predvolene ±0,005 ako pôvodné `HUMANIZE_PITCH`. |
| `playback.tempo.initial` | Globálne predvolené BPM; použije sa aj pre rytmus bez `bpm`. |
| `playback.tempo.minimum`, `maximum` | Predvolený rozsah ovládača tempa; rozšíri sa pre rytmus s BPM mimo rozsahu. |
| `library.directory` | Priečinok rytmov pre Java výber súborov a zostavenie webovej knižnice. |
| `library.initialRhythm` | Relatívna cesta prvého rytmu, napr. `imported/Djole.yaml`. Web ho otvorí bez konceptu; Java pri štarte bez argumentu. |
| `editor.fontSize` | Veľkosť písma YAML editora v Java aj webovej verzii. |
| `editor.fontFamily` | Písmo editora, predvolene `Consolas`. Ak nie je nainštalované, použije sa systémové neproporcionálne písmo (na iPhone a Macu napr. SF Mono). Názov smie obsahovať písmená, číslice, medzery, `-` a `_`. |
| `editor.lineHeight` | Výška riadka ako násobok veľkosti písma, 1–3, predvolene 2. |
| `editor.strings.color` | Farba reťazcov v úvodzovkách (patternov) v tvare `"#RRGGBB"`, predvolene `"#6B3A1E"` (tmavohnedá). Úvodzovky sú povinné, inak YAML berie `#` ako začiatok komentára. |
| `editor.strings.bold` | Tučné reťazce, `true` alebo `false`, predvolene `true`. |
| `editor.strings.letterSpacing` | Medzera za každým písmenom reťazca ako násobok veľkosti písma, 0–0,5, predvolene 0,1. |
| `window.width`, `height` | Počiatočná veľkosť Java okna. |

Java načíta konfiguráciu pri štarte: najprv `javafro.yaml` v pracovnom priečinku,
potom vedľa JAR, prípadne vedľa Windows spúšťača. Ak externý súbor nenájde,
použije pribalenú konfiguráciu. `library.directory` sa vyhodnocuje voči priečinku
externého konfiguračného súboru; pri pribalenej konfigurácii voči pracovnému priečinku.
Konfigurácia môže obsahovať iba zmenené položky; ostatné dostanú predvolené hodnoty.
Neznáme nastavenia, duplicitné kľúče, nesprávne typy a hodnoty mimo rozsahu vyvolajú chybu.

Po úprave konfigurácie Java aplikáciu reštartuj. Web preberá rovnaký súbor pri
spustení vývoja alebo zostavení; offline verziu treba znovu zostaviť a aktualizovať.
Konfigurácia sa automaticky neprepisuje pri posúvaní ovládacích prvkov.
Časová odchýlka sa škáluje percentom humanizácie a naďalej sa obmedzuje na štvrtinu
najkratšej medzery medzi pulzmi podľa dialectu. Vypnutie časových odchýlok nemení
humanizáciu hlasitosti a ladenia djembe.
`humanizeApplianceProbability` vyberá raz pre každú notu, či sa na ňu použije
nastavená miera odchýlky Humanize (čas, hlasitosť aj ladenie spolu), alebo Humanize 0.
Pri 100 sa zachová pôvodné správanie, pri 0 sa humanizácia nepoužije.
Automatický zvonček zdieľa rozhodnutie bubna. Dialect, náhodný výber samplov
a pravdepodobnosť zahratia noty zostávajú aktívne aj pri vynechaní humanizácie.
Pravdepodobnosť možno meniť aj počas hrania. V desktopovej aj webovej verzii sú
posuvníky **Miera odchýlky** a **Pravdepodobnosť** spolu v rozbaľovacom paneli **Humanize**.
Samostatne možno rozbaliť aj **Dialect**. Oba panely sú predvolene zbalené;
zbalenie zachová nastavenia aj prehrávanie. Konfigurácia určuje počiatočnú hodnotu;
zmeny posuvníka sa zachovajú pri Stop/Play aj zmene rytmu a neukladajú sa do YAML.
Tempo, metrum, delenie doby a dialect konkrétneho rytmu naďalej patria do jeho YAML.

## Webová verzia

Java aj webový prehrávač majú **Mixer** so zobrazením hlasitosti 0–100 % a prepínačmi
**Mute** a **Solo** pre každý track. V oboch verziách ho rozbalíš ako panel **Mixer**
v pravom stĺpci prehrávania. Zbalenie panela zachová nastavený mix a prehrávanie pokračuje. Zmeny fungujú aj počas hrania; vypnutie mute obnoví
nastavenú hlasitosť. Stlmenie tracku nemení hlasitosť ostatných trackov.
Stop/Play zachová mix aktuálneho rytmu. Nastavenia mixera sa neukladajú do YAML;
otvorenie súboru ich obnoví na `playback.defaultTrackVolume` (predvolene 40 %) bez mute.
Zobrazená hlasitosť je lineárna: 50 % = 1× amplitúda, 100 % = 2× (približne +6 dB).
Konfigurácia `playback.defaultTrackVolume` používa rovnakú stupnicu 0–100 ako UI;
hodnota 35 sa zobrazí ako 35 %. Pri prechode zo starej stupnice 0–200 vydeľ
konfiguračnú hodnotu dvoma, aby sa zachovala zvuková úroveň.
Posuvník **Master** ovláda celý výstup v rozsahu 0–100 %, predvolene 25 % (nastaviteľné cez `playback.defaultMasterVolume`)
(pôvodný násobok 0,25). Master 100 % je štvornásobná amplitúda oproti 25 %,
približne +12 dB. Mix sa naďalej delí počtom trackov; pri hlasných samploch
a prekrývaní úderov môže vzniknúť clipping. Master funguje aj počas hrania,
zachová sa pri Stop/Play aj zmene rytmu alebo súboru a neukladá sa do YAML.

V adresári [web](web/README.md) je React/TypeScript verzia s YAML editorom,
rovnakými rytmami a samplami, nepretržitým prehrávaním, tempom, humanizáciou
a dialectom. Spustenie: `cd web`, `npm ci`, `npm run dev`.
Nepotrebuje Java backend; produkčný build vytvorí statický adresár `web/dist`.

### Ďalší, predchádzajúci rytmus a Živé hranie (web)

Tlačidlo **Play** ostáva Play aj počas hrania: zaradí rytmus pod kurzorom (prípadne
úpravy YAML) na koniec aktuálneho patternu.

**Potiahnutie prstom (alebo myšou) po tlačidle Play alebo Stop** prepína hneď, bez čakania:
doprava = nasledujúci rytmus, doľava = predchádzajúci. Počas hrania ho zaradí na koniec
patternu (opakované potiahnutie pokračuje od už zaradeného rytmu), keď nič nehrá,
rytmus iba vyberie a Play ho spustí (Stop je vtedy neaktívne). Potiahnutie po Stop
hranie nezastaví. Funguje v hlavnom pohľade aj v Živom hraní. Poradie je poradie
hlavných kľúčov v YAML a dookola: po poslednom rytme nasleduje prvý, pred prvým posledný.
Kurzor editora sa presunie na zaradený rytmus.

**Stop** zastaví hranie okamžite, bez čakania na koniec patternu.

Tlačidlo **Live!** v hlavičke (vpravo vedľa **Súbor**) otvorí **Živé hranie**, celú obrazovku s jediným veľkým tlačidlom:
keď nič nehrá, je to **Play** (spustí rytmus), počas hrania **Stop**. Rytmy sa
prepínajú potiahnutím po tlačidle: doprava nasledujúci, doľava predchádzajúci (počas
hrania sa zaradí na koniec patternu, v pokoji sa iba vyberie a Play ho spustí).
Potiahnutie hore zrýchli tempo o 2 BPM, dole ho o 2 BPM spomalí (v rámci limitov
`playback.tempo`, počas hrania sa prejaví hneď); aktuálne BPM je vpravo hore.
Postup na pódiu je teda napr. Stop → potiahnuť → Play. Ťuknutie do 350 ms po
predchádzajúcom sa ignoruje, aby dvojité stlačenie nezastavilo a hneď znova nespustilo
rytmus. Hore je poradie `predchádzajúci ← aktuálny → nasledujúci` a malé tlačidlo ×
na návrat. Zatvorenie pohľadu prehrávanie nezastaví. Desktopová verzia túto funkciu
zatiaľ nemá.

Na stiahnutie offline verzie na iPhone z vlastného PC spusti v `web` príkaz
`npm run phone`. Podrobný postup lokálneho HTTPS, inštalácie certifikátu a
pridania na plochu je v [návode pre telefóny](web/README.md#telefóny).

## Swing prehrávač rytmov

`picosoft.javafro.AfroJavaPlayer` otvorí editor YAML a ovládanie prehrávania:

```powershell
mvn package
& "$env:JAVA_HOME/bin/java.exe" -cp target/JavAfro.jar picosoft.javafro.AfroJavaPlayer "rhythms/basicRhythms.yaml"
```

Voliteľný argument je cesta k jednému YAML súboru na disku (UTF-8).
Bez argumentu sa otvorí externý súbor `library.initialRhythm` z priečinka
`library.directory`, a ak neexistuje, prázdny editor. Rytmy nie sú zabalené v JAR.
Desktop pracuje iba so skutočnými súbormi používateľa; koncept ani zálohu neukladá.
Relatívna cesta sa vyhodnocuje voči pracovnému priečinku. V hlavičke okna je ponuka **Súbor**
(súbor otvoríš cez **Otvoriť YAML…** alebo Ctrl+O). Medzi logom a ponukou je pevné miesto pre správy editora:
chyby YAML a „Upravené · stlač Play“. Správa nikdy neposunie ani nezmení
veľkosť ostatných častí okna. Dlhý text sa oreže na dva riadky; kliknutím sa celá správa
zobrazí pod hlavičkou a zavrie sa kliknutím mimo, klávesom Escape alebo novou správou.

Okno je rozložené ako webová verzia (vzhľad FlatLaf v teplých papierových farbách):
vľavo editor s názvom súboru (`*` pri neuložených zmenách textu, tempa alebo dialectu),
tlačidlom klávesnice, ponukou **Editor** (**Rozbaliť všetko**, **Zbaliť všetko**, **Riadok**, **Rytmus**) a šípkami **↑/↓**; vpravo názov
rytmu pod kurzorom, **Play/Stop**, tempo a rozbaľovacie panely **Mixer**, **Dialect**
(s tlačidlom **Vynulovať**) a **Humanize**. Okno má najmenej 900 × 600 px.
Jeden súbor `.yaml` alebo `.yml` možno tiež presunúť z Prieskumníka priamo do okna
alebo editora. Kým súbor ťaháš nad oknom, editor prekryje prerušovaný rámček
s nápisom „Pusti sem YAML súbor“. Načíta sa jeho obsah, tempo a dialect. Ak práve hrá rytmus,
presunutie súboru prehrávanie zastaví (rovnako ako Otvoriť YAML… a Nový rytmus).
Viac súborov, priečinky a iné prípony sa odmietnu.
Pred nahradením neuloženej práce sa ponúkne zrušenie, uloženie a pokračovanie
alebo pokračovanie bez uloženia. Aj neplatný YAML sa dá otvoriť na opravu.
Bežné kopírovanie a vkladanie textu funguje naďalej.
Editor RSyntaxTextArea zvýrazňuje YAML syntax,
skrýva čísla riadkov a pri stlačení Tab odsádza dvoma medzerami.
Má veľkú plochu s neproporcionálnym
písmom a posuvníkmi pre dlhšie zápisy. **Ctrl + koliesko myši** zväčšuje a zmenšuje
písmo editora (8–72; riadok pod myšou zostane na mieste). Zmena platí do zatvorenia
okna, pri ďalšom spustení sa použije `editor.fontSize` z konfigurácie. Jeden súbor môže obsahovať viac rytmov
ako samostatné hlavné YAML kľúče. Play prehrá rytmus, v ktorého definícii je kurzor.
Text pred prvým kľúčom vyberá prvý rytmus; medzera alebo komentár medzi definíciami
patrí predchádzajúcemu rytmu. Presun kurzora počas hrania neprepína zvuk.
Play zostáva dostupné: ďalšie stlačenie zaradí definíciu pod kurzorom vrátane úprav
YAML na koniec aktuálneho patternu (vrátane všetkých jeho taktov). Nový rytmus
začne od začiatku v tej istej audio linke, bez pridanej pauzy; pôvodné údery
prirodzene doznejú so svojím mixom. Počas čakania ovládanie stále patrí hrajúcemu
rytmu; nové tempo, dialect a mixer sa pripoja pri prepnutí. Pri rýchlych kliknutiach
platí posledný výber; Stop zruší aj čakajúce spustenie. Už pripravený zvuk v bufferoch
sa pri prepínaní nezahadzuje. Súbor z argumentu príkazového riadka
sa iba načíta, s kurzorom na začiatku. Prehrávanie sa spustí až po stlačení Play.

**Play** načíta aktuálny YAML a prehráva základné patterny nepretržite až po **Stop**.
Ovládače **Tempo** a **Humanize** fungujú aj počas prehrávania bez reštartovania
rytmu. Zmena sa použije od ďalšieho generovaného kroku, s malým oneskorením daným
už pripraveným zvukom. Nastavené tempo má pri prehrávaní prednosť pred BPM v editore;
pri otvorení súboru sa ovládač inicializuje jeho BPM. Zmeny YAML sa použijú pri
ďalšom Play. Zatvorenie okna zastaví aj zvuk. Spúšťací JAR teraz otvára rytmický prehrávač.

Tempo sa nastavuje okrúhlym ovládačom: relatívne ťahanie hore/dole mení BPM
bez skoku pri prvom dotyku (4 px na 1 BPM). Tlačidlá **−/+** menia hodnotu
presne o 1 BPM, číslo nad ovládačom umožňuje priamy zápis. Ostatné posuvníky
majú 20 px úchyt a 44 px záchytnú plochu aj pre dotykové displeje.

Šípky **↑/↓** vpravo hore nad editorom presunú rytmus, v ktorom je kurzor, nad predchádzajúci
alebo pod nasledujúci rytmus. Rytmus sa presúva s komentármi a prázdnymi riadkami pod ním,
komentár pred prvým rytmom zostáva na začiatku súboru. Kurzor zostane v presunutom rytme,
zbalené rytmy zostanú zbalené a presun sa vráti jedným krokom späť (Ctrl+Z). Pri prvom
rytme (šípka hore), poslednom rytme (šípka dole) alebo neplatnom YAML sa nič nezmení.

Desktop používa fyzickú klávesnicu na úpravu YAML. Ponuka **Editor** vpravo v lište editora
obsahuje **Undo** / **Redo**, pod oddeľovačom **Rozbaliť všetko** / **Zbaliť všetko**, ktoré
rozbalia alebo zbalia všetky rytmy, a pod ďalším oddeľovačom podponuky **Riadok** a **Rytmus**
(rovnako na webe):

| Položka | Skratka | Čo urobí |
|---|---|---|
| **Undo** | Ctrl+Z | Vráti poslednú zmenu v editore. Sivá, keď nie je čo vrátiť. |
| **Redo** | Ctrl+Y | Zopakuje vrátenú zmenu. Sivá, keď nie je čo zopakovať. Na webe na Macu ⌘Shift+Z. |
| **Riadok → Duplikovať** | Ctrl+D | Skopíruje riadok pod kurzorom (alebo všetky označené riadky) pod neho; kurzor prejde do kópie. |
| **Riadok → Zakomentovať** | Ctrl+/ | Pridá `# ` na začiatok riadku (alebo označených riadkov). Ak sú už všetky zakomentované, komentár odstráni. |
| **Rytmus → Duplikovať** | Ctrl+Shift+D | Vloží pod rytmus pod kurzorom jeho kópiu s názvom `názov - kópia` (ak už existuje, `názov - kópia 2` atď.). |
| **Rytmus → Zakomentovať** | Ctrl+Shift+/ | Zakomentuje všetky riadky rytmu pod kurzorom. Na zakomentovanom rytme ho znova odkomentuje. |

Rytmus siaha od riadka s jeho názvom po posledný odsadený riadok; komentáre a prázdne riadky pod
ním sa nemenia. Každý príkaz sa vráti jedným krokom späť (Ctrl+Z). Na webe na Macu sa namiesto
Ctrl používa ⌘. Ak klávesnica nemá `/` bez Shiftu (napr. slovenská), funguje lomka na numerickej klávesnici.

Tlačidlo s ikonou klávesnice vľavo od ponuky **Editor** zapína a vypína klávesnicu nôt.
Zapnuté tlačidlo zobrazí pod editorom klávesnicu nôt ako na webe: noty nástroja,
v ktorého riadku je kurzor (v poradí podľa manifestu sample), a klávesy `.`, `|`,
medzera, Enter, Backspace, šípky a prepínač **Prepisovanie** (prepína ho aj kláves Insert), rozložené rovnako ako na webe:
noty vľavo (dva riadky, ďalšie sa posúvajú), ovládacie klávesy v piatich stĺpcoch vpravo. Mimo riadku nástroja ukáže „Vyber riadok nástroja“.
Tlačidlo **×** vpravo hore klávesnicu skryje a vypne tlačidlo klávesnice.
Každé stlačenie je samostatný krok späť (Ctrl+Z), prepisovanie platí aj pre klávesnicu
nôt a balafónové noty sa vkladajú ako tokeny oddelené medzerou.

Ponuka **Súbor** má dve skupiny. **Súbory**: **Nový rytmus**, **Otvoriť YAML…**,
**Uložiť** a **Uložiť ako…**. **Pomoc**: PDF **Dokumentácia**
a **Obrázkový návod** (rovnaké ako na webe, otvoria sa v systémovom prehliadači PDF)
a okno **O aplikácii**.
Skratky: Ctrl+N, Ctrl+O, Ctrl+S a Ctrl+Shift+S.
Uložiť funguje aj pre prázdny alebo neplatný YAML, ktorý zapíše presne tak,
ako je v editore. Pri platnom nezmenenom zápise zahrnie upravené BPM/dialect
aktuálneho rytmu a zachová komentáre aj ostatné definície. Zmenený súbor na disku
sa pred prepísaním znovu potvrdzuje. Zápis používa dočasný súbor a následné nahradenie.

Pred zatvorením okna, otvorením iného súboru alebo novým rytmom sa pri neuložených
zmenách (text, tempo alebo dialect) aplikácia spýta, či ich uložiť: **Áno** uloží súbor,
**Nie** zmeny zahodí a **Zrušiť** sa vráti k úpravám. Neuložené zmeny sa nikam inam neukladajú.

Nepretržité prehrávanie možno použiť aj bez GUI (blokuje volajúce vlákno):

```java
PlaybackSettings controls = new PlaybackSettings(rhythm.bpm(), 40);
BeepSequencer sequencer = new BeepSequencer();
// Spusti vo vlastnom vlákne:
sequencer.playContinuously(rhythm, controls);
// Z ovládacieho vlákna: controls.setBpm(140); controls.setHumanize(70);
// Zastavenie: sequencer.stop(); na ďalšie prehrávanie vytvor nový sequencer.
```

Pôvodné metódy s počtom opakovaní zostávajú dostupné.

### Spustenie aktuálneho YAML v IntelliJ IDEA

Zdieľaná run konfigurácia **AfroJavaPlayer - Current YAML** je v
`.run/AfroJavaPlayer - Current YAML.run.xml`. Otvor a ulož YAML súbor, nechaj ho
aktívny v editore a spusti túto konfiguráciu. Makro `"$FilePath$"` odovzdá
absolútnu cestu k aktuálne zvolenému súboru vrátane prípadných medzier.
Konfigurácia používa modul `JavAfro`, hlavný vstup `picosoft.javafro.AfroJavaPlayer`
a pracovný priečinok koreňa projektu. Pred spustením sa vykoná Build.

### Dialect

Každá hodnota `dialect` je nezávislý posun jedného pulzu od rovnej pozície:

```yaml
stepsPerBeat: 4
dialect: [0, -0.4, 0, 0]
```

Počet hodnôt musí byť presne `stepsPerBeat`. Rozsah je −1 až +1; nula znamená
presnú pozíciu, záporné číslo skorší úder a kladné neskorší. Krajné hodnoty
posúvajú pulz o polovicu štandardného kroku. V príklade príde iba druhý pulz
skôr o 20 % kroku; ostatné zostanú na svojich miestach. Pri 120 BPM a štyroch
pulzoch sú pozície 0, 100, 250 a 375 ms. Ďalší beat stále začína v 500 ms.

Neutrálne nastavenie je `[0, 0, 0, 0]`, pri troch pulzoch `[0, 0, 0]`.
Vynechané `dialect` znamená samé nuly. Starý zápis dĺžok medzier sa už nepoužíva.
Medzery sa odvodzujú z pozícií vrátane hranice beatov; neposúva sa BPM ani ostatné
pulzy. Krajné susedné posuny +1 a −1 môžu spojiť dva pulzy v rovnakom čase,
ale neprehodia ich poradie. Prvý úder pred začiatkom prehrávania sa oreže na nulu.

UI má jeden posuvník pre každý pulz (štyri pri Djole, tri pri triolovom delení).
Všetky majú rovnaký pevný rozsah −1 až +1 a krok 0,01. Žiadny nemení hodnotu
ani rozsah iného posuvníka. Zmeny sa používajú od ďalšieho generovaného beatu.
Humanizácia pridáva náhodné odchýlky okolo dialectových pozícií, pričom rešpektuje
najkratšiu odvodenú medzeru. Pri spojených pulzoch je jej rozsah nulový.
Pre skoršie údery si prehrávač pripravuje krátky úsek zvuku dopredu; živé zmeny
preto majú oneskorenie podľa tempa a delenia beatu.

Načítanie súboru alebo zmena YAML a ďalší Play nastavia posuvníky podľa YAML.
Posuvníky nemenia zdrojový YAML počas ťahania; **Uložiť** môže zapísať aktuálny
dialect do platného dokumentu. Bez úpravy YAML zostanú nastavenia zachované aj
po Stop/Play. Dialect je zatiaľ spoločný pre všetky tracky.

## Rhythm

### Zápis nôt

| Track | Všetky podporované noty a ich význam | Samostatný zvonček |
| --- | --- | --- |
| `dundun`, `sangban`, `kensereni` | Rovnaké údery a pravdepodobnosti ako varianty `*_withBell`, ale iba bubon bez zvonca; `x` nie je podporované | nepodporuje |
| `dundun_withBell` | `D/d` otvorený úder; `i/I` uzavretý úder; `A`, `B`, `C` otvorený úder s pravdepodobnosťou 12 %, 40 %, 80 % | `x` |
| `sangban_withBell` | `S/s` otvorený úder; `i/I` uzavretý úder; `A`, `B`, `C` otvorený úder s pravdepodobnosťou 12 %, 40 %, 80 % | `x` |
| `kensereni_withBell` | `K/k` otvorený úder; `i/I` uzavretý úder; `A`, `B`, `C` otvorený úder s pravdepodobnosťou 12 %, 40 %, 80 % | `x` |
| `djembe` | `B/b` bas; `T/t` a `o` tón; `S/s` slap; `i/I` tlmený tón; `c/C` tlmený slap; `a/A` alternatívny slap; `E/p/y` bas/tón/slap s pravdepodobnosťou 60 %; `F/q/z` bas/tón/slap s pravdepodobnosťou 12 % | nepodporuje |
| `djembe2` | `B/b` bas; `T/t` a `o` tón; `S/s` slap; `i/I` uzavretý zvuk; `E/p/y` bas/tón/slap s pravdepodobnosťou 60 %; `F/q/z` bas/tón/slap s pravdepodobnosťou 12 % | nepodporuje |
| `dundunBell`, `sangbanBell`, `kensereniBell` | Iba zvonec: `x` bežný úder, `X` hlasnejší úder (1,5× hlasitosť) | `x`, `X` |

Zápis `D/d` znamená dva povolené znaky `D` a `d`; veľkosť písmen je významná
a povolené sú iba uvedené varianty. Písmená bubnov platia iba pre príslušný
track; `D/d` nie je všeobecný úder. Pri basových bubnoch sú uvedené veľké
a malé varianty rovnocenné. Pri `djembe` a `djembe2` majú `b/t/s` 70 %
hlasitosti akcentov `B/T/S`; pri `djembe` to platí aj pre `c/a` voči `C/A`.
`i` a `I` majú rovnakú hlasitosť, `o` je rovnocenné `T`. Každý úspešný úder
`dundun_withBell`, `sangban_withBell` a `kensereni_withBell` pridá aj zvonec; varianty
`*_freesound` ho k úderu automaticky nepridávajú. `x` hrá vždy iba zvonec.
`.` je pauza a `|` hranica taktu pre všetky tracky.

Úplné mapovanie samplovaných nástrojov určuje
[`afroplayer-samples.yaml`](src/main/resources/samples/afroplayer-samples.yaml).
Varianty `*_freesound` povoľujú iba príslušné písmeno bubna vo veľkom a malom
tvare a `x`, podľa Java `DrumInstrument.supportsNote()` a webového `supportsNote()`
v `web/src/sounds.ts`.

Staré súbory treba previesť podľa tracku: pôvodné `x/X` bubna na `D`, `S`
alebo `K`, pôvodný zvonček `b` na `x`; v djembe `D/d` na `B/b` a pôvodný
slap `x` na `S`. Knižnica v repozitári je už prevedená. Nejde o globálne
nahradenie znakov; `legacy` uchováva pôvodné zdrojové dáta.

### Djembe z AfroPlayer

Nástroj `picosoft.javafro.instruments.sample.matesamples.DjembeInstrument` používa 29 pôvodných
samplov, ktoré nahral Matúš Fila; na svojom djembe hrá Tomáš Marek.
Funguje v Java aj webovom prehrávači; v knižnici je
`rhythms/djembe-demo.yaml` s ukážkou všetkých úderov aj prevedených značiek AfroPlayer.

```yaml
djembe-demo:
  bpm: 100
  timeSignature: "4/4"
  stepsPerBeat: 4
  dialect: [0, 0, 0, 0]
  tracks:
    djembe: "b..t.s..B.tt.S.."
```

`b` = bas, `t` = tón, `s` = slap; `B/T/S` sú akcenty (malé písmená majú 70 %
ich hlasitosti). `i/I` hrá tlmený tón, `c/C` tlmený slap a `a/A` alternatívny slap.
Pôvodné `i` ostáva na pôvodnej hlasitosti. `.` znamená ticho a `|` oddeľuje takty.
Basové bubny prijímajú aj pôvodné otvorené/uzavreté údery a zvonce opísané nižšie.

Pôvodný tón `o` a tlmený tón `i` zostávajú podporované. Bas sa zapisuje `B/b` a slap `S/s`. Znaky `E/p/y` hrajú bas/tón/slap
s pravdepodobnosťou 60 %, `F/q/z` s 12 %; neznamenajú nižšiu hlasitosť.
Každý úder náhodne vyberá jeden multisample. Humanize navyše mení hlasitosť
(pri 100 ±0,07) a ladenie/rýchlosť (±0,5 %); pri 0 sú tieto odchýlky vypnuté.
Výber samplu aj parametre zostávajú nemenné počas celého doznievania úderu.

Zdroje a prevod audio súborov sú zdokumentované v
`src/main/resources/samples/djembe/README.md`. Spoločný manifest `samples/afroplayer-samples.yaml`
riadi mapovanie a hlasitosti v oboch prehrávačoch. Pri používaní nástroja nie je
potrebný AfroPlayer, Sonic Pi ani FFmpeg.

### Ostatné pôvodné nástroje AfroPlayer

Triedy pôvodných nástrojov sú v `picosoft.javafro.instruments.sample.matesamples`:

| YAML nástroj | Java trieda |
| --- | --- |
| `dundun` / `sangban` / `kensereni` | `DundunDrumInstrument` / `SangbanDrumInstrument` / `KensereniDrumInstrument` |
| `dundun_withBell` | `DundunInstrument` |
| `sangban_withBell` | `SangbanInstrument` |
| `kensereni_withBell` | `KensereniInstrument` |
| `djembe2` | `Djembe2Instrument` |
| `dundunBell` / `sangbanBell` / `kensereniBell` | `DundunAccentBellInstrument` / `SangbanAccentBellInstrument` / `KensereniAccentBellInstrument` |

Basové bubny používajú pôvodné multisample: `D/d` je otvorený úder dundunu,
`S/s` sangbanu a `K/k` kensereni. `i/I` je uzavretý úder a `x` samotný zvonec. Každý úspešný úder bubna automaticky
pridá jeho zvonec, rovnako ako AfroPlayer. `A/B/C` sú otvorené údery
s pravdepodobnosťou 12/40/80 %; pri vynechaní úderu nezaznie ani zvonec.
Samostatné zvonce prijímajú `x` a ďalší zvonec už nepridávajú.

`djembe2` používa pôvodné nahrávky `djembe_kontakt`: `B/o/S/i` znamená
bas/tón/slap/uzavretý zvuk; `E/p/y` majú 60 % a `F/q/z` 12 % pravdepodobnosť.
Prijíma aj slabšie `b/t/s` a akcenty `B/T/S`.

Mapovanie, zosilnenia, rýchlosti, pôvodné pan pozície a pravdepodobnosti sú
v [afroplayer-samples.yaml](src/main/resources/samples/afroplayer-samples.yaml). Java prehráva mono;
web aplikuje aj pôvodné stereo pan pozície. Celé dozvuky zostávajú zachované.
Ukážka všetkých nástrojov a pôvodný Djole sú v
[afroplayer-instruments.yaml](rhythms/afroplayer-instruments.yaml).
Zdroj a opakovateľný prevod 54 samplov opisuje
[AFROPLAYER.md](src/main/resources/samples/AFROPLAYER.md).

### Pôvodné Freesound nástroje

Nahraté nástroje `DundunInstrument`, `SangbanInstrument` a `KensereniInstrument`
sú v balíku `picosoft.javafro.instruments.sample`.
Každý nástroj má bezparametrový konštruktor a používa reálnu nahrávku pribalenú
v JAR. Dekódovaný sample sa zdieľa medzi inštanciami a pri údere znie celý,
vrátane dozvuku. Nepotrebuje internet ani externý audio prehrávač.

Tieto varianty používajú rovnaké trackové písmená `D/d`, `S/s`, `K/k`; `x` hrá iba zodpovedajúci zvonec. V YAML ich vyber cez `dundun_freesound`,
`sangban_freesound`, `kensereni_freesound`. Syntetické varianty sú naďalej dostupné
cez Java triedy v balíku `picosoft.javafro.instruments.synth`.

Nahrávky sú od JIMMYJAMES112 na Freesound pod licenciou CC0. Sangban je drevený
bubon; dundunba a kenkeni sú podľa autora repliky zo sudov s hovädzou kožou.
Pribalené PCM WAV sú odvodené z verejných HQ MP3 náhľadov (originálne WAV
vyžadujú prihlásenie). Prevod do WAV nezvyšuje kvalitu pôvodného MP3.
Zdroje a spracovanie sú zaznamenané v `src/main/resources/samples/README.md`.

`Rhythm` z balíka `picosoft.javafro.base` spája názov, tracky a tempo rytmu:

```java
Rhythm rhythm = new Rhythm("Djole", tracks, 116);
new BeepSequencer().playPattern(rhythm, 32, 70);
```

Poradie parametrov je `name, tracks, bpm`, voliteľne aj `TimeSignature` ako štvrtý parameter.
Predvolené metrum je 4/4.
Názov nesmie byť prázdny, zoznam musí obsahovať aspoň jeden nenulový track,
tempo musí byť kladné. Rhythm si uloží nemennú kópiu zoznamu trackov.
Počet opakovaní a humanizácia patria k prehrávaniu. `playPattern(rhythm)` prehrá
rytmus raz bez humanizácie; `playPattern(rhythm, 32)` ho prehrá 32-krát bez humanizácie.

Rytmy možno definovať v YAML (ukážka `rhythms/basicRhythms.yaml`):

```yaml
Djole:
  bpm: 116
  timeSignature: "4/4"
  stepsPerBeat: 4
  tracks:
    dundun_withBell:    "D.......D.D....."
    sangban_withBell:   "....S.......S..."
    kensereni_withBell: "..KK..KK..KK..KK"
```

`RhythmLoader.load(Path)` alebo `RhythmLoader.load(InputStream)` v balíku
`picosoft.javafro.io` vráti mapu rytmov podľa identifikátora.
Každý dodávaný súbor obsahuje jeden rytmus, ktorého hlavný kľúč sa presne zhoduje
s názvom súboru bez prípony `.yaml` (vrátane veľkosti písmen).
Názov rytmu je jeho hlavný YAML kľúč; samostatné pole `name` sa nepoužíva.
Z polí definície je povinné iba `tracks`. Vynechané `bpm` prevezme globálne tempo
z `playback.tempo.initial` v `javafro.yaml`. Vynechaný `dialect` použije samé nuly
(jednu pre každý krok na dobu). Explicitne zadané neplatné hodnoty sa odmietnu;
podporované nástroje zahŕňajú `dundun_withBell`, `sangban_withBell`, `kensereni_withBell`, `djembe`,
`djembe2` a ich samostatné zvonce podľa tabuľky vyššie.
Pattern bez medzier používa jeden znak na krok, napr. `"B.T."`.
Ak pattern obsahuje medzeru, jednotlivé noty oddeľujú medzery: `"B . T ."`
má rovnaké štyri kroky. Viac medzier za sebou ani medzery na začiatku či konci
nepridávajú pulzy. Tabulátory a nové riadky fungujú rovnako ako medzery.
Celý token sa odovzdá nástroju ako jedna nota; napr. `"g0 c1 . h0"` má štyri
kroky, ale vyžaduje nástroj podporujúci tieto názvy nôt. Balafon podporuje tieto viacznakové názvy nôt. `.` je jedna pauza, `|` zostáva hranicou taktu.
V režime s medzerami preto treba oddeliť aj každú pauzu a každú jednoznakovú
notu: `"BT ."` znamená notu `BT` a pauzu, nie dva údery `B`, `T`.
Počítanie krokov aj opakovanie polovice taktu platí rovnako pre oba zápisy
a pre variácie, v Java aj webovej verzii.

`timeSignature` je voliteľné, predvolene `"4/4"`. Podporované sú kladné metrá
s menovateľom 4 alebo 8. Bez `stepsPerBeat` každý znak noty alebo `.` predstavuje osminu;
`|` oddeľuje takty, nezaberá čas a nespúšťa zvuk. Každý takt musí byť úplný:

- `4/4`: 8 znakov na takt, napr. `"x.......|x.x....."`.
- `8/4`: 16 znakov na takt, napr. `"x.......x.x....."`.
- `12/8`: 12 znakov na takt, napr. `"x..x..x..x.."`.

Pri `stepsPerBeat: 4` predstavuje znak šestnástinu: jeden 4/4 takt má 16 znakov,
ako v príklade Djole vyššie. Dĺžka kroku je vždy `60 / (bpm * stepsPerBeat)` sekúnd.
Pipe iba označuje hranicu taktu a nemení rýchlosť. Rovnakých 16 krokov môže byť
jeden 4/4 takt bez pipe alebo dva 2/4 takty s pipe uprostred; pri rovnakých
BPM a `stepsPerBeat: 4` znejú rovnako dlho. Predvolený Djole má pri 116 BPM
cyklus dlhý približne 2,069 sekundy (štyri beaty).

Každý úsek medzi `|` môže obsahovať aj presne polovicu krokov taktu. Vtedy sa
pri prehrávaní zahrá dvakrát za sebou a vyplní celý takt. Napríklad pri `4/4`
a `stepsPerBeat: 4` je `"b.tt..s."` skrátený zápis `"b.tt..s.b.tt..s."`.
Pravidlo platí aj pre variácie; iné zlomky dĺžky taktu nie sú povolené.

V zložených osminových metrách (6/8, 9/8, 12/8 atď.) BPM označuje bodkovanú
štvrťovú dobu: tri osminy na beat. Inde BPM označuje štvrťovú dobu: dve osminy
na beat. Preto 4/4 aj 12/8 majú pri rovnakom BPM štyri beaty na takt.
Tracky môžu mať rôzny počet celých taktov; kratšie sa cyklia.
Pôvodné volania `playPattern(pattern, ...)` a `playPattern(tracks, ...)` zachovávajú
šestnástinové časovanie; aj v nich je `|` iba oddeľovač bez časového trvania.
Neznáme polia, nástroje, duplicitné kľúče a neplatné hodnoty vyvolajú chybu.
Kompletné načítanie zo zdrojov a prehrávanie je v `AfroJavaPlayer`.

### Variácie a import z AfroPlayer

Track môže zostať reťazec alebo obsahovať základ a zoznam variácií:

```yaml
tracks:
  dundun_withBell:
    base: "D.......|D.D....."
    variations:
      - "DD.DDD.D|DD.DD.D."
  sangban_withBell: "....S...|....S..."
  kensereni_withBell: "..KK..KK|..KK..KK"
```

Bežné prehrávanie používa iba `base`. Alternatívy sú dostupné cez
`track.variations()`; `BeepTrack.withVariation(index)` vytvorí track s vybranou
variáciou (index od nuly), ktorý možno vložiť do nového `Rhythm`.

V `rhythms/imported` je 23 YAML súborov z 20 pôvodných Ruby
súborov. Kon Masi, Kon Maja a Soli Masi majú samostatné súbory
`Kon_Masi.yaml`, `Kon_Maja.yaml` a `Soli_Masi.yaml`.
Ručné definície Djole a Soko sú spolu v `rhythms/basicRhythms.yaml`
s kľúčmi `Djole` a `Soko`.
Načítanie napríklad:

```java
try (var input = Files.newInputStream(Path.of("rhythms/imported/Djole.yaml"))) {
    Rhythm rhythm = RhythmLoader.load(input).get("Djole");
    new BeepSequencer().playPattern(rhythm, 32, 40);
}
```

Aktuálny importér prevádza noty podľa tracku na nový zápis a zachováva ich zvuk, zvonce, pravdepodobnosti aj `djembe2`.
Starý `kenken` sa pri importe pomenuje `kensereni_withBell`.
Ručne upravené existujúce rytmy sa pri implementácii nástrojov neprepisovali.
Staršie importy môžu stále obsahovať zjednodušené `x`; úplné pôvodné dáta sú
v `legacy.definition`. Načítavač `legacy` akceptuje ako archív; neovplyvňuje prehrávanie.
Nový import zachová otvorené/uzavreté údery a pravdepodobnosti. Nepodporované
symboly zo zdroja ohlási a nahradí tichom, originál ponechá v archíve.

Voliteľné `stepsPerBeat` určuje počet krokov na beat (predvolene 2, pri zloženom
osminovom metre 3). Hodnota 4 umožní šestnástinové delenie. Import ho spolu
s metrom nastavuje tak, aby zachoval pôvodné BPM a časové pozície úderov;
staré označenie metra preto nemusí byť rovnaké ako nové.
Príklady: staré `8/4` používalo osem šestnástin na úsek, teda nové `2/4`
so `stepsPerBeat: 4`; staré `12/8` zostáva `12/8` s tromi krokmi na beat.

Podrobnosti, upozornenia a pôvodné zdrojové súbory sú v
[správe o importe](docs/afroplayer-import/README.md).
Prevod možno zopakovať príkazom (prepíše generované importy a ich archív):

```powershell
node tools/import-afroplayer.cjs C:/Projects/AfroPlayer/src/rhythms
```

Gambiu s pôvodným djembe groove a štyrmi variáciami možno obnoviť samostatne
bez prepísania ostatných ručne upravených rytmov:

```powershell
node tools/import-gambia.cjs C:/Projects/AfroPlayer/src/rhythms/Gambia.rb
```

Používa 4/4 a 4 kroky na dobu. Groove zachováva pôvodné časovanie; údery v sólach
so 6 a 7 znakmi sa zaokrúhľujú na najbližší krok. Počet aj poradie úderov zostávajú
zachované. Dvojice pôvodných dvojdobých úsekov tvoria jeden takt.
Pôvodné symboly djembe `D/o/x` sa pri importe prevádzajú na `B/o/S`; zvonček `b` sa prevádza na `x`. Archív ostáva v pôvodnom zápise.

## Humanizácia patternov

`BeepSequencer.playPattern` prijíma voliteľný štvrtý parameter `humanize` (celé číslo 0–100),
pre jeden pattern aj zoznam trackov:

```java
new BeepSequencer().playPattern("x...x...x.x.x...", 8, 116, 40);
// Alebo: sequencer.playPattern(tracks, repetitions, bpm, 40);
```

Hodnota `0` zachová presné časovanie a je predvolená pri pôvodnom trojparametrovom volaní.
Každý úder dostane nezávislý náhodný posun dopredu alebo dozadu. Pri `100` je rozsah
predvolene ±30 ms (nastaviteľné cez `playback.humanizeMaxOffsetMs` v aplikácii),
najviac však štvrtina najkratšej medzery medzi pulzmi; nižšie percentá ho úmerne zmenšujú.
Tempo sa nemení ani medzi opakovaniami. Posun pred začiatok nahrávky sa oreže na nulu.
Hlasitosť sa nemení. Hodnoty mimo rozsahu vyvolajú `IllegalArgumentException`.

## Spustiteľný JAR

Na build je potrebný Maven a JDK 25 (`JAVA_HOME` musí ukazovať na JDK 25).

```powershell
mvn package
& "$env:JAVA_HOME/bin/java.exe" -jar target/JavAfro.jar
```

Výsledný `target/JavAfro.jar` možno spustiť bez IntelliJ IDEA.
Na cieľovom počítači musí byť Java 25 alebo novšia; príkaz `java` musí používať túto verziu.
Ak je Java 25 nastavená v `PATH`, stačí `java -jar target/JavAfro.jar`.
Dvojklik na JAR funguje, ak je vo Windows nastavená príslušná asociácia súborov s Javou.

### Obfuskovaná distribúcia

`mvn package` navyše vytvorí **`target/JavAfro-obfuscated.jar`** na distribúciu.
Spustenie vyžaduje Java 25 alebo novšiu:

```powershell
& "$env:JAVA_HOME/bin/java.exe" -jar target/JavAfro-obfuscated.jar
```

ProGuard premenuje aplikačné triedy, metódy a polia a odstráni zdrojové debug
informácie. Vstupná trieda zostáva zachovaná; knižnice RSyntaxTextArea a SnakeYAML
si ponechávajú názvy kvôli reflexii a načítaniu resources. YAML, ikony a zvukové
sample zostávajú čitateľné a nezmenené. Obfuskácia nešifruje reťazce ani dáta.
Odstraňovanie tried a optimalizácie bytecode sú vypnuté.

Pravidlá sú v [proguard.pro](proguard.pro). Použitá verzia ProGuard podporuje
[Java 25](https://www.guardsquare.com/manual/releasenotes).
`target/JavAfro.jar` zostáva vývojovou verziou bez obfuskácie.
Súbor `target/proguard-mapping.txt` uchovaj súkromne ku konkrétnemu vydaniu pre
diagnostiku chýb; nepribaľuj ho k distribúcii. Ďalší build ho prepíše.

Overenie skutočného obfuskovaného JAR (premenené triedy, nezmenené resources,
konfigurácia, načítanie rytmov a samplov, Swing YAML editor a skladanie blokov):

```powershell
& "$env:JAVA_HOME/bin/java.exe" -Djava.awt.headless=true tools/ObfuscationSmokeCheck.java
```

## Windows aplikácia s pribalenou Javou

Na Windows spusti z koreňa projektu:

```powershell
.\build-windows.ps1
```

Skript vykoná `mvn package`, použije obfuskovaný JAR a pomocou nástroja `jpackage` z `JAVA_HOME`
vytvorí `target/windows/JavAfro/JavAfro.exe`.
Potrebné Java moduly určí z výsledného JAR pomocou `jdeps`, vrátane závislostí
knižníc (napríklad `java.logging` pre SnakeYAML). Pred dokončením overí aj
zabalený JAR priamo s pribalenou Javou. Runtime obsahuje `runtime/bin/java.exe`
na diagnostiku prípadných problémov.
Spúšťač otvorí aplikáciu bez konzolového okna.

Vedľa `JavAfro.exe` skopíruje `javafro.yaml` a priečinok `rhythms` ako bežné externé súbory;
rytmy možno upravovať a pridávať bez nového buildu.

Na iný Windows počítač s rovnakou architektúrou skopíruj **celý priečinok
`target/windows/JavAfro`**, vrátane podpriečinkov `app`, `runtime` a `rhythms`.
Používateľ potom spustí `JavAfro.exe`; nemusí mať nainštalovanú Javu ani IntelliJ IDEA.
Samotný EXE súbor nestačí. Toto je prenosná aplikácia, nie inštalátor.

Podrobnosti k baleniu: [oficiálna dokumentácia jpackage](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jpackage.html).

Opakovaný build nahradí vygenerovaný priečinok aplikácie. Pred buildom ju zatvor.
`mvn clean` odstráni všetky výstupy v `target`, vrátane Windows aplikácie.

## Balafon

Track `balafon` používa pôvodné noty AfroPlayera `g0 a0 h0 c1 d1 e1 f1`.
Noty oddeľuj medzerami; každá nota je jeden pulz. `.` aj pôvodná samostatná
`..` sú v zápise s medzerami jedna pauza. Každá výška má tri pôvodné dyn2
samply; gain aj rate sú 1, pan je 0. Humanize funguje rovnako ako pri bubnoch.

```yaml
Balafon:
  bpm: 115
  timeSignature: "12/8"
  tracks:
    balafon: "c1 e1 g0 c1 g0 c1 c1 e1 a0 d1 a0 d1"
```

Melódiu nájdeš v knižnici ako **Balafon - Maane** a ako súčasť **Maane**.
Webová klávesnica nôt ponúka všetkých sedem výšok a automaticky vkladá medzery.
