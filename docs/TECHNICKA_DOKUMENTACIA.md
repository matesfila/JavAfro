# Technická dokumentácia JavAfro

Dokument je určený programátorovi, ktorý potrebuje pochopiť súčasnú implementáciu,
nájsť miesto pre zmenu alebo rozšíriť prehrávač. Popisuje Java desktopovú aj
webovú verziu. Cesty v dokumente sú relatívne ku koreňu repozitára; odkazy sú
relatívne k tomuto súboru. Používateľský formát YAML a ovládanie podrobnejšie
opisuje [hlavné README](../README.md), webové spustenie [web/README.md](../web/README.md).

## 1. Architektúra a adresáre

JavAfro má dva samostatné prehrávače. Desktop používa Java/Swing a Java Sound;
web používa React/TypeScript, CodeMirror a Web Audio API. Web nepotrebuje Java
backend. Implementácie zdieľajú súbory rytmov, konfiguráciu a manifest samplov,
nie spustené Java objekty ani spoločný sekvencer.

| Cesta | Obsah a zodpovednosť |
| --- | --- |
| `src/main/java/picosoft/javafro` | Java aplikácia, doménový model, parser, UI a audio engine. |
| `src/main/resources/samples` | WAV súbory, manifest `afroplayer-samples.yaml` a informácie o pôvode samplov. |
| `src/main/resources/icons` | Ikony desktopovej aj webovej aplikácie. |
| `src/main/resources/app-info.properties` | Šablóna metadát filtrovaná Mavenom. |
| `rhythms` | Knižnica YAML rytmov vrátane importov a šablóny nového rytmu. |
| `javafro.yaml` | Spoločné predvolené nastavenia aplikácie. |
| `web/src` | Webové UI, parser, plánovanie úderov a audio engine. |
| `web/scripts` | Synchronizácia dát, offline build, lokálny HTTPS server a obfuskácia. |
| `src/test/java`, `web/src/*.test.ts` | Automatické testy oboch implementácií. |
| `tools` | Importy rytmov, príprava samplov a kontrola obfuskovaného JAR. |
| `docs/tasks` | Evidencia úloh; neobsahuje aplikačný kód. |

```mermaid
flowchart LR
    Y["YAML rytmov"] --> JL["Java: RhythmLoader"]
    Y --> WP["Web: rhythm.ts"]
    JL --> JM["Rhythm / Track / Instrument"]
    JM --> JS["BeepSequencer"]
    JU["Swing UI"] --> JL
    JU --> PS["PlaybackSettings"]
    PS --> JS
    JS --> PCM["Java Sound / PCM"]
    WU["React UI"] --> WP
    WP --> WM["Rhythm / Track"]
    WM --> WE["AudioEngine + planBeat"]
    WU --> WC["Controls + mix"]
    WC --> WE
    WE --> WA["Web Audio API"]
    S["WAV + manifest samplov"] --> JS
    S --> WE
```

## 2. Objektová štruktúra Java

Základný balík je `picosoft.javafro`. Dátový model je v `base`, konkrétne
prehrávanie v `sequencer`, zvukové zdroje v `instruments`, načítanie v `io`
a Swing komponenty v `ui`.

```mermaid
classDiagram
    class Rhythm {
        String name
        List tracks
        int bpm
        TimeSignature timeSignature
        int stepsPerBeat
        Dialect dialect
    }
    class Track {
        <<interface>>
        pattern()
        instrument()
        variations()
    }
    class BeepTrack {
        String pattern
        Instrument instrument
        List variations
        withVariation(index)
    }
    class Instrument {
        <<interface>>
        supportsNote(note)
        voice(note, humanize)
        sample(sampleIndex)
        lengthSamples(pulseSamples)
        envelope(sampleIndex, lengthSamples)
    }
    class Sequencer {
        <<interface>>
        playRhythm()
        playPattern()
        playTracks()
    }
    class BeepSequencer {
        playContinuously(rhythm, settings)
        stop()
    }
    Rhythm "1" --> "1..*" Track : tracks
    Rhythm --> TimeSignature
    Rhythm --> Dialect
    Track <|.. BeepTrack
    BeepTrack --> Instrument
    Instrument <|.. BeepInstrument
    Instrument <|.. WavInstrument
    Instrument <|.. WavSampleInstrument
    Instrument <|.. AfroSampleInstrument
    Instrument <|.. DrumInstrument
    DrumInstrument --> Instrument : drum / bell
    Sequencer <|.. BeepSequencer
    BeepSequencer --> Rhythm
    BeepSequencer --> PlaybackSettings
    RhythmPlayerPanel --> RhythmLoader
    RhythmPlayerPanel --> BeepSequencer
    RhythmPlayerPanel --> PlaybackSettings
```

### Doménový model: `base`

| Typ | Zodpovednosť a dôležité pravidlá |
| --- | --- |
| `Rhythm` | Record s názvom, trackmi, BPM, metrom, delením doby a dialectom. Validuje povinné hodnoty a dĺžky základných aj variačných patternov. Ukladá nemennú kópiu zoznamu trackov. Neobsahuje stav prehrávania ani mixer. |
| `Track` | Rozhranie jednej rytmickej stopy: `pattern()`, `instrument()` a voliteľné `variations()`. |
| `Instrument` | Kontrakt zdroja zvuku. Pozná podporované noty, vytvára zvuk konkrétneho úderu a poskytuje jeho vzorky, dĺžku a obálku. Má aj pomocné blokujúce `playTone()`. |
| `Sequencer` | Rozhranie konečného prehrávania rytmu, patternu alebo viacerých stôp. Preťaženia dopĺňajú predvolené opakovanie a humanizáciu. Nepretržité prehrávanie poskytuje konkrétny `BeepSequencer`. |
| `TimeSignature` | Record metra. Parsuje napr. `4/4` alebo `12/8`, počíta kroky na takt a predvolené delenie doby. `expandPattern()` zdvojí presne polovičný zápis taktu; každý úsek oddelený `\|` posudzuje samostatne. |
| `Dialect` | Record nemenného zoznamu nezávislých posunov pulzov −1 až +1. Hodnota ±1 znamená polovicu rovného kroku. `minimumGap()` vypočíta najkratšiu medzeru vrátane prechodu do ďalšej doby. |
| `AudioConstants` | Spoločný Java audio formát a konštanty časovania. Výstup je 44 100 Hz, signed PCM, 16 bitov, mono, little-endian. `putSample()` aplikuje master gain, oreže amplitúdu a zapíše PCM. |
| `BeepInstrument` | Jednoduchý sínusový nástroj s nastaviteľnou frekvenciou a krátkou obálkou. Slúži aj ako základ syntetických bubnov. |

Zdrojové súbory: [base](../src/main/java/picosoft/javafro/base).

### Prehrávanie: `sequencer`

| Typ | Zodpovednosť |
| --- | --- |
| `BeepTrack` | Implementácia `Track` ako record. Overuje syntax a podporu nôt nástrojom, uchováva nemenný zoznam variácií. `withVariation(index)` explicitne vyberie variáciu ako nový základný pattern. |
| `BeepSequencer` | Plánuje údery, vytvára ich hlasy, mieša prekrývajúce sa dozvuky a zapisuje PCM do `SourceDataLine`. Podporuje konečné aj nepretržité prehrávanie, tempo, dialect, humanizáciu, mixer a master. |
| `PlaybackSettings` | Bezpečne zdieľané živé nastavenia medzi UI a audio vláknom. Nahrádza snapshot tempa/humanizácie/dialectu, uchováva pravdepodobnosť humanizácie, master a mix jednotlivých trackov. |
| `PlaybackSettings.Values` | Nemenný snapshot `bpm`, `humanize` a `dialect`; aktuálna referencia je `volatile`. Settery snapshotu sú synchronizované. |
| `PlaybackSettings.TrackMix` | Nemenná dvojica interná hlasitosť 0–200 a mute. `gain()` vracia 0 pri mute, inak `volume / 100.0`. Záznamy sú v `ConcurrentHashMap` podľa indexu tracku. |
| `BeepSequencer.Voice` | Súkromný record jedného naplánovaného úderu: jeho `Instrument`, začiatok, dĺžka a index tracku. |
| `BeepSequencer.LineFactory` | Balíkové rozhranie pre vytvorenie audio linky; testy môžu dosadiť falošný výstup bez fyzickej zvukovej karty. |

Zdrojové súbory: [sequencer](../src/main/java/picosoft/javafro/sequencer).

`playContinuously()` blokuje volajúce vlákno. `stop()` je definitívny pre danú
inštanciu sekvencera: zastaví, vyprázdni a zatvorí aktívnu audio linku. Na ďalšie
prehrávanie sa vytvára nový `BeepSequencer`.

### Načítanie, konfigurácia a štart

| Trieda | Zodpovednosť |
| --- | --- |
| [`AfroJavaPlayer`](../src/main/java/picosoft/javafro/AfroJavaPlayer.java) | Vstupný bod. Na Swing EDT nastaví vzhľad, načíta konfiguráciu a voliteľný YAML z argumentu (inak predvolený rytmus z knižnice cez `startWithFile()`) a vytvorí okno. Pri zatváraní chráni neuloženú prácu a zastaví prehrávanie. |
| [`AppInfo`](../src/main/java/picosoft/javafro/AppInfo.java) | Sprístupňuje verziu a autorstvo z resource `app-info.properties`. |
| [`config.AppConfig`](../src/main/java/picosoft/javafro/config/AppConfig.java) | Record predvolených nastavení; načítanie a striktná validácia `javafro.yaml`, doplnenie chýbajúcich hodnôt a vyriešenie adresára knižnice. |
| [`io.RhythmLoader`](../src/main/java/picosoft/javafro/io/RhythmLoader.java) | Parsuje YAML cez SnakeYAML `SafeConstructor`, odmieta duplicitné kľúče a neznáme polia definície, vytvára `Rhythm`, `BeepTrack` a konkrétne nástroje. `load()` vracia mapu v poradí dokumentu; `atCaret()` vyberá rytmus podľa kurzora; `entries()` validuje každý rytmus samostatne (chyba so správou a rozsahmi na podčiarknutie) a `valid()` vráti len platné rytmy. |
| `io.EditorDocument` | Stav editora v jednom okamihu: text, cesta k súboru, kurzor, posledná otvorená/uložená verzia a živé BPM/dialect (`Controls`), ktoré ešte nie sú v texte. `dirty()` hovorí, či sú zmeny neuložené; `Controls` používa aj `RhythmExport`. Nič neukladá na disk. |
| `io.RhythmExport` | Pri platnom vybranom rytme (aj keď je iný rytmus chybný) upraví jeho BPM/dialect cez SnakeYAML uzly so zachovaním komentárov. Neplatný alebo prázdny dokument vracia bezo zmeny. |

`AppConfig.load()` hľadá konfiguráciu v pracovnom priečinku, vedľa JAR,
pri balení cez jpackage aj vedľa spúšťača, potom v resources. Bez resource použije
`defaults()`. Relatívna `library.directory` sa odvodí od umiestnenia externého
konfiguračného súboru; pri pribalenej konfigurácii od pracovného priečinka.
Konfigurácia sa pri pohybe posuvníkov neprepisuje.

### Swing UI: `ui`

| Trieda alebo vnorený typ | Zodpovednosť |
| --- | --- |
| `RhythmPlayerPanel` | Hlavný panel a koordinátor desktopu, rozložený ako web: hlavička (logo, `HeaderStatus` so správami editora, menu Súbor so skupinami Súbory a Pomoc; samostatné tlačidlo Otvoriť nemá), vľavo karta editora (názov súboru s `*` pri neuložených zmenách, prepínač klávesnice nôt `keyboardButton` vľavo od popupu Editor s Undo/Redo (`undoLastAction()`/`redoLastAction()`, skratky Ctrl+Z/Ctrl+Y sú vlastné skratky RSyntaxTextArea, povolenie podľa `canUndo()`/`canRedo()` v `updateEditMenu()` pri otvorení popupu), Rozbaliť/Zbaliť všetko cez `setAllFolds()` a podponukami Riadok/Rytmus (Duplikovať, Zakomentovať cez `RhythmEdit`, skratky Ctrl+D, Ctrl+/, Ctrl+Shift+D, Ctrl+Shift+/ v input mape editora namiesto vlastných skratiek RSyntaxTextArea), šípky presunu rytmu, YAML editor, klávesnica nôt), vpravo karta prehrávania (názov rytmu, Play/Stop, tempo, rozbaľovacie sekcie Mixer, Dialect a Humanize). Rieši aj výber rytmu pod kurzorom, synchronizáciu ovládania a chyby: všetky chyby (prehrávanie, otvorenie, uloženie, pomoc) hlási jediná metóda `showError()` v chybovom dialógu „Chyba“ (testy ju nahradia cez `setErrorReporter()`); pod Play/Stop sa nezobrazujú žiadne správy. |
| `RhythmPlayerPanel.PlaybackSession` | Balíková abstrakcia životného cyklu prehrávania (`play`, `queue`, `cancelQueued`, `stop`, `isStopped`). Produkčne obaluje sekvencer, testy môžu vložiť vlastnú session cez factory. |
| `RhythmPlayerPanel.PlaybackRequest` | Súkromný record rytmu a nastavení pre konkrétne spustenie. Pri reštartoch sa uchováva iba posledná čakajúca požiadavka. |
| `MixerPanel` | Zostavuje ovládanie hlasitosti, Mute a Solo podľa trackov (Solo = jediný nestlmený track), uchováva master a prepája hodnoty s aktuálnym `PlaybackSettings` cez `bind()`. `reset()` obnovuje tracky pri načítaní súboru. Je priamo v karte prehrávania, nie v samostatnom okne. |
| `DialectControls` | Jeden nezávislý posuvník na pulz pod sebou a tlačidlo Vynulovať (`reset()`). Drží aktuálny `Dialect` a cez callback oznamuje zmeny. |
| `DisclosurePanel` | Rozbaľovacia sekcia ako webový `<details>`: nadpis so šípkou, oddeľovacia čiara. Zbalenie skryje existujúci obsah, nevytvára nové ovládače a nemaže ich stav. |
| `NotePad` | Klávesnica nôt (tlačidlo klávesnice vľavo od ponuky Editor): noty nástroja pod kurzorom (`RhythmLoader.instrumentAtCaret()` a `notesFor()`), `.`, `|`, medzera, Enter, Backspace a šípky. Obe strany majú rovnakú mriežku (web `.note-pad` v `style.css`, desktop `GridBagLayout` s konštantami `KEY_WIDTH`/`KEY_HEIGHT`/`GAP`): noty vľavo v toľkých stĺpcoch, koľko sa zmestí (najviac dva riadky, potom posúvanie; desktop `NotePad.NoteKeys`), vpravo päť stĺpcov kláves: × nad Backspace, Prepisovanie (`noteOverwrite`, `setOverwrite()`; na desktope kláves Insert volá `toggleOverwrite()`) a pod ním ␣ ↑ ↵ a `. \| ← ↓ →`. Tlačidlo × skryje klávesnicu a vypne tlačidlo klávesnice (web `close` → `onCloseNotes` → režim `surface`; desktop `noteClose` → `onClose()` → `keyboardButton`). Na webe navyše pri dotykovom ovládaní (`viewport.touchInput`) vedľa neho nad Prepisovaním rovnako vysoké tlačidlo **Sys. keyb.** (`systemKeyboard` → `onSystemKeyboard` → `changeInputMode('keyboard')` priamo v ťuknutí, aby iOS otvoril systémovú klávesnicu). Tlačidlá neberú fokus; každé stlačenie je samostatný krok späť. Rešpektuje prepisovanie; balafon vkladá tokeny oddelené medzerou. Port webových `NotePad.tsx` a `note-input.ts`. |
| `AboutDialog` | Okno O aplikácii (logo, verzia, autor, pomocník pri vývoji, pôvod sample) podľa webového `AboutDialog.tsx`, bez tlačidla aktualizácie. |
| `HelpDocuments` | Súbor → Dokumentácia / Obrázkový návod: PDF pribalené z `web/public` (cez `pom.xml` do `docs/`) skopíruje do dočasného súboru a otvorí systémovým prehliadačom. Otvárač sa dá v testoch nahradiť. |
| `UiIcons` | Malé vektorové ikony (Play, Stop, priečinok, uloženie, nový, obnoviť, dokument, info, šípky hore/dole, zbaliť/rozbaliť) kreslené ako webové SVG, vo farbe popredia tlačidla; logo djembe pre hlavičku a O aplikácii. |
| `RhythmFoldParser` | Určuje zbaliteľné bloky hlavných YAML definícií pre RSyntaxTextArea podľa YAML uzlov. Rozpracovaný chybný text necháva editovateľný. |
| `RhythmEdit` | Príkazy ponuky Editor → Riadok/Rytmus (port web `rhythm-edit.ts`): duplikovanie a prepínanie komentára riadkov a celého rytmu, kópia rytmu s názvom „… - kópia“. Pracuje s textom, nie s YAML, aby našiel aj zakomentovaný rytmus (`# názov:` so zakomentovanými odsadenými riadkami). Vracia jednu náhradu textu; panel ju použije ako jednu úpravu pre krok späť. |
| `RhythmMove` | Vymení hlavnú YAML definíciu pod kurzorom so susednou (port web `rhythm-move.ts`). Rytmus siaha od riadka svojho kľúča po ďalší kľúč, takže komentáre pod ním sa presúvajú s ním. Panel ho volá šípkami ↑/↓ ako jednu úpravu pre krok späť a znovu zbalí zbalené rytmy. |
| `EditorFoldIcon` | Vykresľuje vlastnú ikonu rozbalenia/zbalenia v editore. |
| `HeaderStatus` | Pevné miesto pre správy v hlavičke medzi logom a tlačidlami (port webového `HeaderStatus.tsx`): chyby YAML, „Upravené · stlač Play“ (slot `EDITOR`). Preferovaná výška sú vždy dva riadky a šírka 0, takže v `BorderLayout.CENTER` zaberie voľné miesto a správa nikdy nemení rozloženie (`setMessage()` iba prekreslí). Text sa zalomí na najviac dva riadky s „…“, chyby sú červené na svetlom pozadí. Kliknutie otvorí celú správu v `JPopupMenu` pod hlavičkou; zavrie ho kliknutie mimo, Escape (dočasný `KeyEventDispatcher`, fokus ostáva v editore) alebo nová správa. |
| `YamlFileTransferHandler` | Prijíma presunutie jedného YAML súboru, aj počas prehrávania; kontroluje typ vstupu. Bežné textové operácie deleguje pôvodnému transfer handleru. Presunutý aj otvorený súbor ide cez `RhythmPlayerPanel.openFile()`; Nový rytmus a otvorenie počas prehrávania zastavia prehrávanie a dokument nahradia až po skončení workera (`replaceStoppingPlayback()`, `afterPlayback` v `done()`). |
| `DropOverlay` | Prekrytie karty editora pri ťahaní súboru (ako web `.drop-overlay`): prerušovaný rámček, ikona priečinka, „Pusti sem YAML súbor“. Leží nad editorom v `OverlayLayout`, preto má vlastný `YamlFileTransferHandler`. `track()` pridá listener na `DropTarget` panelu, editora, scroll panelu, viewportu a prekrytia: zobrazí ho len pri ťahaní súborov (nie textu v editore), skryje hneď pri pustení a pri odchode až po `HIDE_DELAY_MS` (zruší ho ďalší `dragEnter`/`dragOver`). Zobrazené prekrytie zakryje editor, ten ohlási odchod ťahania; okamžité skrytie by editor znova odkrylo a prekrytie by blikalo. |
| `SandTheme` | Nastavuje vzhľad FlatLaf Light s paletou webu (`web/src/style.css`): pozadie, papierové karty, hnedý akcent, zaoblenia. Pomocníci `card()`, `accent()`, `key()` a `heading()` štýlujú karty a tlačidlá; fungujú aj bez nainštalovaného FlatLaf (testy). Z `AppConfig.EditorStyle` (sekcia `editor` v `javafro.yaml`) vytvára písmo editora a písmo reťazcov (tučné, rozostup písmen cez `TextAttribute.TRACKING`). |
| `SpacedSyntaxTextArea` | RSyntaxTextArea s nastaviteľnou výškou riadka (`editor.lineHeight`). RSTA nemá nastavenie riadkovania, preto trieda pripočíta medzeru k výške riadka a text vycentruje. |
| `EditorZoom` | Ctrl + koliesko myši mení veľkosť písma editora (8–72) a ponechá riadok pod myšou na mieste. Obalí pôvodné listenery kolieska `RTextScrollPane`, takže koliesko bez Ctrl ďalej posúva. Písmo nastavuje `RhythmPlayerPanel.setEditorFont()`, ktoré po `setFont()` znova nastaví štýl reťazcov (RSTA by inak stratil rozostup písmen) a cez `setSyntaxScheme()` obnoví metriky písma v RSTA (inak by kurzor, koniec riadka a prekresľovanie počítali reťazce bez rozostupu písmen, issue #38). |
| `TempoDial` | Kruhové vykreslenie nad modelom `JSlider`, relatívne ťahanie, klávesnicové ovládanie, tlačidlá ±1 BPM a synchronizovaný číselný vstup. |
| `TouchSliders` | Spoločné väčšie úchyty bežných sliderov pre humanize, dialect a mixer vo farbách webového `input[type=range]` (vyplnená časť od minima, pri dialecte od nuly). |
| `DocumentGuard` | Rozhodnutie zrušiť/uložiť/zahodiť pred výmenou alebo zatvorením neuloženej práce; neúspešné uloženie výmenu nepovolí. |

Zdrojové súbory: [ui](../src/main/java/picosoft/javafro/ui).

Swing komponenty sa obsluhujú na **EDT**, blokujúce audio prehrávanie beží
v `SwingWorker.doInBackground()`. `done()` spracuje ukončenie na EDT a prípadne
spustí poslednú čakajúcu požiadavku. Starý worker si ponecháva vlastné nastavenia,
kým sa zastaví. Stop ruší aj čakajúci reštart.

### Nástroje a sample

| Trieda/balík | Zodpovednosť |
| --- | --- |
| `instruments.DrumInstrument` | Spoločný obal pre jednosamplové a syntetické bubny. Prijíma iba vlastné `D/d`, `S/s` alebo `K/k`; `x` vyberie samostatný hlas príslušného zvonca. |
| `instruments.sample.WavInstrument` | Jednorazovo načíta súbor alebo resource URL, prevedie ho do výstupného PCM formátu a uloží dekódované `double[]`. Vracia vzorky a celú dĺžku nahrávky bez skracujúcej obálky. |
| `instruments.sample.WavSampleInstrument` | Abstraktný obal nad WAV resource. Statická cache zdieľa dekódovaný `WavInstrument` podľa cesty medzi inštanciami. |
| `instruments.sample.matesamples.AfroSampleInstrument` | Abstraktný manifestom riadený nástroj. Vyberá multisample, pravdepodobnosť noty, gain, rate a automatický zvonec; vytvára stabilné hlasy jednotlivých úderov. |
| `matesamples.DjembeInstrument`, `Djembe2Instrument` | Konkrétne identifikátory dvoch djembe sád v manifeste. |
| `matesamples.DundunInstrument`, `SangbanInstrument`, `KensereniInstrument` | Konkrétne basové bubny z pôvodného AfroPlayer vrátane automatických zvoncov podľa manifestu. |
| `matesamples.DundunBellInstrument`, `SangbanBellInstrument`, `KensereniBellInstrument` | Samostatné zvonce bez ďalšieho automatického zvonca. |
| `instruments.sample.jimmijames.DundunInstrument`, `SangbanInstrument`, `KensereniInstrument` | Jednosamplové Freesound varianty cez `DrumInstrument`, ktoré používajú cache `WavSampleInstrument`; YAML názvy majú príponu `_freesound`. |
| `instruments.synth.DundunInstrument`, `SangbanInstrument`, `KensereniInstrument` | Syntetické varianty cez `DrumInstrument`, ktoré obaľujú `BeepInstrument` s vlastnou frekvenciou. Dostupné cez Java API; bežné YAML názvy smerujú na `matesamples`. |

V riadkoch označených `matesamples.*` ide o podbalík
`picosoft.javafro.instruments.sample.matesamples`. Zdrojové súbory sú
v [instruments](../src/main/java/picosoft/javafro/instruments).

`AfroSampleInstrument` interne používa records `Bank`, `Note`, `Definition`
a `Manifest` na reprezentáciu YAML manifestu; vnorená `Resources` zabezpečuje
jeho lenivé načítanie. Cache bánk zdieľa dekódované nahrávky.

Rozdiel medzi **nástrojom a hlasom úderu** je podstatný: sekvencer zavolá
`instrument.voice(note, humanize)` raz pre úder. Výsledok má stabilný sample,
gain a rate počas celého doznievania; `null` znamená pravdepodobnostne vynechaný
úder. Samotný `AfroSampleInstrument` nepodporuje priame `sample()`,
`lengthSamples()` ani `playTone()` bez predchádzajúceho výberu hlasu.

## 3. Hlavný tok desktopového prehrávania

1. Používateľ otvorí UTF-8 YAML. Panel pred nahradením chráni neuložené zmeny;
   neplatný text ponechá editovateľný. Ovládanie nastaví podľa prvého platného rytmu.
2. Play zavolá `RhythmLoader.atCaret()`. Vyberie posledný hlavný YAML kľúč pred
   kurzorom; pred prvým kľúčom sa vyberie prvý rytmus. Každý rytmus sa validuje
   samostatne (`RhythmLoader.entries()`), takže chyba v inom rytme Play neblokuje.
   Chyba vybraného rytmu sa ukáže v chybovom dialógu; ak práve hrá iný rytmus,
   prehrávanie sa najprv zastaví.
3. Panel vytvorí `PlaybackSettings`, pripojí mixer a cez session spustí
   `BeepSequencer.playContinuously()` na pracovnom vlákne.
   Ďalšie Play použije `queueRhythm()` s oddelenými nastaveniami. Najnovšia
   požiadavka nahradí čakajúcu; aktuálny worker aj `SourceDataLine` pokračujú.
4. Sekvencer rozvinie polovičné takty, odstráni oddeľovače taktov a počíta pulzy
   vo vzorkách. Kratšie stopy cyklí v rámci najdlhšej stopy.
5. Pre každú notu vyberie použitie humanizácie a hlas nástroja. Vypočíta čas
   začiatku podľa rovnej pozície, dialectu a náhodnej odchýlky.
6. Renderer zmieša aktívne hlasy s ich obálkami, track gainom a masterom,
   zapíše PCM bloky do audio linky a vyradí doznené hlasy.
   Na konci celého patternu prevezme čakajúci rytmus, pričom zachová vzorkovú
   pozíciu a zlomkový zvyšok. Hlasy si uchovávajú vlastné nastavenia a počet
   trackov, takže pri zmene mixu a počtu nástrojov pôvodné údery prirodzene doznejú.
   UI pripojí nové ovládanie na EDT po vyrenderovaní hranice prechodu; už pripravené
   dáta audio linky sa neflushujú. Zmena sa prejaví na najbližšej ešte negenerovanej
   hranici patternu.
7. Stop zahodí čakajúcu požiadavku a zastaví sekvencer. Po ukončení workera
   panel obnoví dostupnosť otvorenia súboru.

Sekvencer zachováva zvyšky zlomkov vzoriek, aby zaokrúhľovanie neposúvalo tempo.
Pre skoré údery pripravuje zvuk s predstihom. Tempo a intenzitu číta pred
ďalším krokom, dialect aplikuje spolu na hranici doby, mix a master pri renderovaní
blokov. Preto živá zmena môže mať krátke oneskorenie podľa pripraveného audia.

## 4. Webová štruktúra

Web používa funkčné komponenty a moduly; hlavnou stavovou triedou je `AudioEngine`.

| Súbor / typ | Zodpovednosť |
| --- | --- |
| `main.tsx` | Pripojí React `App`, štýly a inicializuje offline podporu. |
| `App.tsx` / `App` | Koordinuje zdrojový YAML, kurzor, vybraný a prehrávaný rytmus, validáciu, súbory, uloženie, živé ovládanie a mix. Počítadlá požiadaviek chránia stav pred oneskorenými výsledkami otvorenia a Play. Všetky chyby (prehrávanie, otvorenie, uloženie, prerušenie zvuku) hlási jediná funkcia `showError()`; pod Play ani v Živom hraní sa nezobrazujú žiadne správy. |
| `ErrorDialog.tsx` / `ErrorDialog` | Jediné miesto na zobrazenie chýb: modálny `dialog` (`role="alertdialog"`) s nadpisom Chyba, textom a tlačidlom OK. Je vykreslený za `LiveView`, takže sa otvorí aj nad Živým hraním. Chyby konceptu ostávajú ako trvalý stav v `HeaderStatus`. |
| `SettingsPanel.tsx` / `SettingsPanel` | Zobrazuje jednu sadu ovládačov ako desktopový `details` alebo mobilné tlačidlo a natívny modálny `dialog`. Riadi otvorenie a zatvorenie; hodnoty drží nadradený `App`, takže zatvorenie ani zmena rozloženia nastavenia nemaže. |
| `MenuDropdown.tsx` / `MenuDropdown` | Tlačidlo s rozbaľovacou ponukou (ponuka Editor v lište editora: Undo/Redo, oddeľovač, Rozbaliť/Zbaliť všetko, oddeľovač a podponuky Riadok/Rytmus cez `MenuSubmenu`, ktorá sa rozbalí priamo v ponuke; režim zápisu prepína samostatné tlačidlo klávesnice vľavo od nej). Panel je `position: fixed`, aby ho neorezala karta editora s `overflow: hidden`. Zatvorí sa Escape, kliknutím mimo, zmenou veľkosti okna a kliknutím na položku bez `data-keep-open`. |
| `HeaderStatus.tsx` / `HeaderStatus` | Správy editora („Upravené · stlač Play“, chyby konceptu; chyby rytmov sa len podčiarknu v editore) v hlavičke medzi logom a ponukou Súbor. Miesto má vždy rovnakú veľkosť (`flex: 1 1 0`), takže správa nemení rozloženie; text sa oreže na dva riadky a ťuknutie ho otvorí celý ako prekrytie pod hlavičkou (zavrie ho ťuknutie mimo, Escape alebo nová správa). Tlačidlo neberie fokus editoru. |
| `useViewport.ts` / `useViewport()` | Sleduje breakpoint a výšku `visualViewport` vrátane mobilnej klávesnice. Poskytuje dostupnú výšku, kompaktný režim a príznak `keyboard`; `App` podľa neho prepne režim `keyboard` na `notes` (zobrazí klávesnicu nôt, tlačidlo klávesnice ostane zapnuté, issue #28), keď sa zobrazená systémová klávesnica skryje. Keď sa klávesnica skryje a stránka ostala priblížená, na 500 ms pridá do meta `viewport` `maximum-scale=1`, čím iOS vráti mierku 1 (rovnako pri otočení); jeho media query musí zodpovedať pravidlám v `style.css`. |
| `Editor.tsx` / `YamlEditor` | Integrácia CodeMirror do Reactu: text, kurzor, YAML diagnostika, folding (`foldAll()`/`unfoldAll()` pre ponuku Editor), Undo/Redo (`undo()`/`redo()` z `@codemirror/commands`; `onHistoryChange` hlási podľa `undoDepth()`/`redoDepth()`, či sa dá vrátiť alebo zopakovať, a App tým povoľuje položky ponuky) a režim prepisovania. Ťuknutie prstom na pattern (`onFingerTap()`, `patternBarStart()` v `note-context.ts`) presunie kurzor na začiatok taktu a zavolá `onPatternTap`; `App` zapne Prepisovanie a režim `notes` (okrem režimu `keyboard` so systémovou klávesnicou). Filter `patternBarSnap()` ešte 600 ms udrží na začiatku taktu aj kurzor, ktorý prehliadač po ťuknutí umiestni sám. Zbalený rytmus rozbalí len šípka vľavo: značka „…“ (`codeFolding()` v `editor-setup.ts`) nemá klik a ťuknutie na skrytý text vpravo od názvu rytmu (`tappedBarStart()`) sa ignoruje. |
| `editor-setup.ts` | Spoločná konfigurácia rozšírení a klávesových skratiek editora. |
| `overwrite.ts` | CodeMirror stav, efekt a vstupná logika Insert/Overwrite. |
| `rhythm-folding.ts` | Vytvára efekty zbalenia hlavných YAML definícií. |
| `rhythm-edit.ts` | Príkazy Editor → Riadok/Rytmus (Duplikovať, Zakomentovať) ako čisté funkcie nad textom; `YamlEditorHandle.edit()` a klávesy Mod-d, Mod-/, Mod-Shift-d, Mod-Shift-/ (najvyššia priorita, prekryjú skratky CodeMirroru) ich použijú ako jednu transakciu. Java port `RhythmEdit`. |
| `rhythm-move.ts` | Vymení hlavnú YAML definíciu pod kurzorom so susednou; `YamlEditorHandle.moveRhythm()` to použije pre šípky ↑/↓ v lište editora a zachová zbalenie. |
| `rhythm-navigation.ts` | Poradie rytmov pre ďalší/predchádzajúci: `RhythmEntry` (id, názov, offset v zdroji), `neighborIndex()` a `rhythmNeighbors()` s obtáčaním na koncoch, `entryAtCaret()` (synchrónny rytmus pod kurzorom) a `caretAtSourceOffset()` (prevod YAML offsetu na kurzor CodeMirror pri CRLF). |
| `LiveView.tsx` / `LiveView` | Pohľad **Živé hranie**: natívny celoobrazovkový `dialog` s jediným veľkým tlačidlom Play/Stop (otvára ho tlačidlo **Live!** v hlavičke vedľa Súbor; potiahnutím → / ← prepína rytmy, ↑ / ↓ mení tempo o ±2 BPM), riadkom `predchádzajúci ← aktuálny → nasledujúci` a tlačidlom ×. Nemá vlastný stav prehrávania; obsluhu dostáva z `App`. Dole je nízke tlačidlo Mixer na celú šírku (kompaktný `SettingsPanel`); `App` mu cez prop `mixer` posiela `renderMixer('live-')`, teda tie isté ovládače mixu s prefixom id, iba keď je Živé hranie otvorené. `onClose` reaguje len na zatvorenie vlastného dialógu, lebo React posiela `close` vnoreného dialógu Mixer aj rodičovi. |
| `icons.tsx` | Spoločné inline SVG ikony (Play, priečinok, uloženie, šípky, nový, obnoviť, dokument, info, zbaliť/rozbaliť, celá obrazovka, zavrieť). |
| `rhythm-diagnostics.ts` | CodeMirror rozšírenie: chvíľu po písaní podčiarkne vlnovkou chybný riadok a meno každého chybného rytmu (`rhythmErrorRanges()`). Žiadnu správu neukazuje. |
| `rhythm.ts` | Typy `Rhythm`, `Track`, `Instrument`, `CatalogEntry`, validácia a parsovanie definícií. `parseRhythm()` a `parseRhythmEntries()` validujú celý dokument striktne (testy, knižnica). `readRhythmEntries()` validuje každý rytmus samostatne a pri chybe vráti správu a rozsahy na podčiarknutie; `parseRhythmAtCaret()` podľa kurzora hodí chybu len pre vybraný rytmus. |
| `timing.ts` | Typy `Controls` a `Hit`, validácia živých hodnôt, `minimumGap()` a `planBeat()`. Vypočíta údery doby, ďalšiu pozíciu a koniec doby; náhodu možno vložiť cez parameter na testovanie. |
| `sounds.ts` | Mapuje symboly na banky a konkrétne sample. `selectSounds()` rieši multisample, pravdepodobnosť, gain, rate, pan a automatický zvonec. `samplesForInstrument()` poskytuje zoznam na prednačítanie. |
| `audio.ts` / `AudioEngine` | Vlastní `AudioContext`, cache bufferov, prebiehajúce načítania, plánovací timer, aktívne zdroje a gain uzly. Spúšťa, zastavuje a uvoľňuje audio; aplikuje živý mix a master. |
| `audio-constants.ts` | Spoločné hodnoty časovania a audia webu vrátane predstihu plánovania a parametrov zastavenia. |
| `config-schema.ts`, `config.ts` | Validácia a sprístupnenie spoločného `javafro.yaml` importovaného počas vývoja/buildovania. |
| `app-info.ts`, `AboutDialog.tsx` | Metadáta dodané Vite z `pom.xml` a okno O aplikácii. |
| `pwa.ts` | Registrácia service workera, stav offline stiahnutia, komunikácia s workerom a odber zmien stavu. |

Zdrojové súbory: [web/src](../web/src).

Mobilný workspace má pevnú dostupnú výšku, dve rovnako veľké časti a vnorené
scrollovanie iba v editore a telách dialógov. V landscape sú časti vedľa seba.
Pri softvérovej klávesnici sa prehrávanie zúži na základné ovládanie, aby zostal
priestor na editovanie. Natívny `dialog.showModal()` zabezpečuje modalitu a fokus;
zatvorenie dialógu nevolá audio `stop()` ani nevytvára nový editor.

V širokom rozložení (opak kompaktného dotazu z `useViewport.ts`) má karta
prehrávania výšku editora (`contain: size`) a vlastný scrollbar. Otvorený Mixer,
Dialect alebo Humanize preto nezväčší stránku a scrollovanie v pravom paneli
neposúva editor. Desktop má pravý panel v `JScrollPane` (`RhythmPlayerPanel`).

### Typy a audio tok webu

Webový `Rhythm` obsahuje aj odvodené `stepsPerBar` a `length`; `Track` nesie
identifikátor nástroja a pattern `base`, nie Java objekt `Instrument`.
Parser už rozvíja polovičné takty. `Sound` opisuje vybraný sample, gain, rate
a voliteľný pan; `Hit` pridáva čas, nástroj a index tracku.

Play parsuje rytmus pod kurzorom a zavolá `AudioEngine.start()`. Engine obnoví
`AudioContext` priamo z používateľského gesta a prednačíta potrebné WAV buffery.
Kontext, ktorý iOS nechal v stave `interrupted` (napr. po dialógu Uložiť alebo
Otvoriť), zahodí a vytvorí nový. Ak sa `resume()` nedokončí do 2 s, kontext zahodí
a Play skončí chybou, takže ďalšie Play začne s novým kontextom namiesto ticha.
Generačné počítadlo zneplatní oneskorený štart po Stop alebo novom Play.
Počas načítania nového rytmu pôvodný plánovač pokračuje so svojím nastavením
a mixom. Po pripravení bufferov sa nový rytmus zaradí na najbližší koniec
aktuálneho patternu (`rhythm.length` krokov). Plánovač odovzdá jeho presný čas
novému rytmu, bez pôvodnej štartovacej pauzy. Nové Play nahradí čakajúcu voľbu;
ak look-ahead už naplánoval ďalší cyklus, jeho budúce údery sa nahradia na rovnakej
hranici. Krátke metrá sa rozdelia na hranici patternu so zachovaním fázy beatu.
Budúce údery nahradeného cyklu sa zrušia; už znejúce údery
si ponechajú svoj gain graf a prirodzene doznejú. Graf sa odpojí po poslednom
`onended`. Stop stíši aktívny graf aj všetky doznievajúce grafy a zneplatní
rozpracované požiadavky. Chyba parsovania alebo načítania nového rytmu
zachová pôvodné prehrávanie.
Timer pravidelne dopĺňa plán dopredu cez `planBeat()`, presný začiatok zvuku
určuje `AudioBufferSourceNode.start()` podľa hodín `AudioContext`, nie UI timer.

**Ďalší a predchádzajúci rytmus.** `App` drží `playingRhythm` (hraný) a `pendingRhythm`
(požadovaný, kým sa nenačíta alebo nezačne na hranici patternu). Hlavné tlačidlo je
vždy Play a volá `play()` (rytmus pod kurzorom). Susedný rytmus zaradí potiahnutie cez
`playNeighbor(±1, anchorId)`. Obe cesty končia v `startRhythm()`, takže zaradenie,
synchronizácia tempa/dialectu a ochrana počítadlom `playRequest` sú rovnaké.
`playNeighbor()` presunie kurzor cez `YamlEditorHandle.setCaret()` (bez fokusu, aby sa
na mobile neotvorila klávesnica). Tlačidlá majú `touch-action: manipulation`, aby
rýchle ťuknutia nezoomovali.

**Stop** (hlavný pohľad aj Živé hranie) volá `stop()`, ktoré hranie zastaví okamžite
(`AudioEngine.stop()`) a zvýšením `playRequest` zahodí aj práve načítavaný alebo zaradený rytmus.

**Živé hranie** má jediné tlačidlo; `toggleLive()` ho prepína medzi Play (`play()`)
a Stop (`stop()`). Dvojťuk tu nie je; ťuknutie do `DOUBLE_TAP_MS` po predchádzajúcom
(`liveToggledAt`) sa ignoruje, aby nervózne dvojité stlačenie rytmus nezastavilo
a hneď nespustilo. Rytmy sa tu prepínajú iba potiahnutím. Riadok
`predchádzajúci ← aktuálny → nasledujúci` sa počíta od `pendingRhythm ?? playingRhythm`,
lebo `AudioEngine.start()` počas hrania skončí až na konci patternu; potiahnutie po Stop
sa tak na obrazovke prejaví hneď, nie až po dohraní patternu.

**Potiahnutie po Play.** `useSwipe.ts` rozpozná vodorovné potiahnutie (aspoň
`SWIPE_MIN_PX`, prevažne vodorovne) cez pointer udalosti s `setPointerCapture`
a potlačí klik, ktorý prehliadač pošle na konci potiahnutia (`consumeClick()`).
`swipeRhythm()` v `App` počas hrania volá `playNeighbor()` hneď,
relatívne k `pendingRhythm ?? playingRhythm`; v pokoji iba presunie kurzor (`cueTo()`).
Hlavné tlačidlo dostáva `primaryProps` (klik = `play()`), Stop v hlavnom pohľade
`stopProps` (klik = `stop()`) a `LiveView` `liveProps` (klik = Play/Stop); vodorovné
potiahnutie je vo všetkých rovnaké. `LiveView` má vlastnú inštanciu `liveSwipe =
useSwipe(swipeRhythm, swipeTempo)`: druhý callback zapne aj zvislé potiahnutie (hore = 1,
dole = −1), ktoré `swipeTempo()` mení tempo o `LIVE_TEMPO_STEP` (2) BPM cez `editTempo()`,
orezané na `playback.tempo` limity rovnako ako otočný ovládač. Engine číta `controlsRef`,
takže zmena platí hneď aj počas hrania. Aktuálne BPM zobrazuje `.live-bpm` v hlavičke.
Aby prehliadač gesto neprevzal na posun, majú `.transport .play` a `.transport .stop`
`touch-action: pan-y` (zvislé potiahnutie tam ostáva posunom stránky) a `.live-primary`
`touch-action: none`.

Signál ide cez gain konkrétneho úderu, voliteľný stereo panner, gain tracku
a spoločný master do výstupu. Každý úder má vlastný source node; dekódované
`AudioBuffer` sa zdieľajú. Stop zruší plánovací timer a naplánované zdroje
s krátkym stíšením; `dispose()` navyše zatvorí kontext.

Web aj desktop načítajú chybný dokument ako editovateľný text. Každý hlavný rytmus
sa validuje samostatne (web `readRhythmEntries()`, Java `RhythmLoader.entries()`):
platné rytmy hrajú normálne aj vedľa chybného. Pri chybe syntaxe YAML alebo
duplicitnom kľúči sa text rozdelí podľa riadkov hlavných kľúčov a každá časť sa
parsuje zvlášť. Miesto chyby sa nájde opakovanou validáciou častí rytmu (metadáta,
jednotlivé tracky, `base` a položky `variations`). Editor podčiarkne vlnovkou
chybný riadok aj riadok s menom rytmu (viditeľné aj pri zbalenom rytme): web
`rhythm-diagnostics.ts`, desktop `ui/RhythmErrorHighlighter.java`. Text chyby sa
v hlavičke neukazuje; zobrazí sa až pri prehraní chybného rytmu (web aj desktop
v chybovom dialógu). Potiahnutie alebo Play na chybný rytmus počas hrania
prehrávanie zastaví a ukáže chybu. Pevné miesto hlavičky vedľa loga (desktop
`HeaderStatus.java`, web `HeaderStatus.tsx`) ukazuje už len „Upravené · stlač Play“
a na webe aj chyby konceptu. Webové Uložiť používa YAML dokumentový model: zachová celý súbor
a zapíše BPM a dialect vybraného, počas hrania prehrávaného rytmu. Mixer,
master a humanizáciu do rytmu neukladá. Java výstup je mono, web podporuje aj pan
z manifestu.

Desktop pracuje iba so skutočnými súbormi používateľa a koncept neukladá (web áno).
Launcher volá `startWithFile()`: súbor z argumentu, inak externý `AppConfig.initialRhythmFile()`
(chýbajúci súbor nechá prázdny editor bez chyby). Stav editora (text, súbor, kurzor, uložená
verzia, živé BPM/dialect) vracia `snapshotDocument()` ako `io.EditorDocument`; `dirty()` rozhoduje
o otázke na uloženie (`DocumentGuard`) pri Nový/Otvoriť/zatvorení. `saveTo()`
zapíše súbor cez dočasný súbor; pôvodný editor a uložená základná verzia sa aktualizujú
až po úspechu. `requestClose()` pri zrušení alebo neúspešnom uložení ponechá okno otvorené.

## 5. Dátový formát a pravidlá pri zmenách

```yaml
Ukazka:
  bpm: 116
  timeSignature: "4/4"
  stepsPerBeat: 4
  dialect: [0, 0, 0, 0]
  tracks:
    djembe:
      base: "b...t...s...t..."
      variations:
        - "b...t...s...tt.."
    sangban_withBell: "....S.......S..."
```

Hlavný kľúč je názov/identifikátor rytmu. Súbor môže obsahovať viac definícií.
Povinné sú `tracks`; chýbajúce BPM preberá aplikačné tempo, metrum je `4/4`,
delenie vychádza z metra a dialect je nulový. Pre štvrtinové a jednoduché osminové
metrá je predvolené delenie 2, pre zložené osminové metrá ako `6/8` alebo `12/8`
je 3. Šestnástinové delenie v `4/4` preto vyžaduje explicitné `stepsPerBeat: 4`.

`.` je pauza a `|` oddeľuje takty bez pridania času. Každý takt musí mať celý
počet krokov podľa metra alebo presne polovicu, ktorá sa zopakuje. Podporované
písmená nôt určuje nástroj: `D/d` iba dundun, `S/s` sangban a `K/k` kensereni;
`x` je iba zvonec. Djembe aj djembe2 používajú `B/b` pre bas, `T/t` pre tón
a `S/s` pre slap. Veľké písmená djembe sú akcenty, malé majú gain 0,7.
Pôvodné `D/d/x` djembe parser odmieta; pri importe sa prevádzajú na `B/b/S`. Variácie sa validujú a uchovávajú, počas bežného
prehrávania sa automaticky nevyberajú. `legacy` je archívna mapa pôvodných dát,
neovláda sekvencer.

Humanizácia má oddelenú intenzitu a pravdepodobnosť použitia. Jedno rozhodnutie
pre notu zahŕňa časovanie, dynamiku a ladenie spolu; automatický zvonec ho zdieľa.
Časový rozsah obmedzuje konfigurovaný limit a štvrtina najkratšej dialectovej
medzery. Pravdepodobnosť zahratia noty z manifestu a náhodný multisample zostávajú
samostatné aj pri intenzite humanizácie 0.

Pozor na stupnicu mixera: **UI a konfigurácia tracku používajú 0–100,
interný engine 0–200**. UI hodnota sa násobí dvoma; zobrazených 50 % znamená
gain 1, 100 % gain 2. Master používa priamo 0–100, gain `master / 100`
a predvolene 25 % (`playback.defaultMasterVolume`; predvolená hlasitosť trackov je `playback.defaultTrackVolume`). Mix sa delí celkovým počtom trackov, aj stlmených;
mute teda nezosilňuje ostatné stopy.

Manifest [afroplayer-samples.yaml](../src/main/resources/samples/afroplayer-samples.yaml)
je spoločným zdrojom mapovania nôt, bánk a ich parametrov. Java a TypeScript
implementujú parser a časovanie samostatne; pri zmene formátu treba upraviť
a otestovať obe strany. Pôvod a konverzie nahrávok opisujú
[AFROPLAYER.md](../src/main/resources/samples/AFROPLAYER.md)
a [README samplov](../src/main/resources/samples/README.md).

## 6. Build, spustenie a overenie

Java projekt aktuálne cieli na **JDK 25** podľa `pom.xml`. Z koreňa repozitára:

```powershell
mvn test
mvn package
java -jar target/JavAfro.jar "rhythms/basicRhythms.yaml"
```

Maven Shade vytvorí JAR so závislosťami, následne ProGuard vytvorí
`target/JavAfro-obfuscated.jar` a mapping. Pravidlá sú v `proguard.pro`;
distribučné balenie Windows zabezpečuje `build-windows.ps1`.
`tools/ObfuscationSmokeCheck.java` obsahuje kontrolu distribučného JAR.

Pre web použi Node.js podľa [webového návodu](../web/README.md#spustenie):

```powershell
cd web
npm ci
npm test
npm run dev
```

Produkčné zostavenie: `npm run build`, voliteľne `npm run build:obfuscated`.
`build` zahŕňa TypeScript kontrolu a Vite, výstup je `web/dist`.
Verzia a autorstvo vychádzajú z `pom.xml`; pri vydaní sa aktualizuje aj
`web/package.json` a jeho lock súbor podľa webového README.

`scripts/sync-assets.mjs` beží cez `predev`/`prebuild`: kopíruje zdrojové sample,
ikony a YAML knižnicu do `web/public/generated`, zostavuje `rhythms.json`
a odstraňuje generované YAML, ktorých zdroj už neexistuje. Úpravy preto rob
v zdrojových adresároch, nie v generovaných kópiách.
`scripts/build-offline.mjs` pripravuje offline výstup po builde;
`scripts/service-worker.js` implementuje cache. `npm run phone` zostaví web
a spustí lokálny HTTPS server cez `scripts/phone-server.mjs`.

### Kde hľadať testy

| Oblasť | Existujúce testy |
| --- | --- |
| Konfigurácia a YAML | Java `AppConfigTest`, `RhythmLoaderTest`, `ImportedRhythmsTest`; web `config.test.ts`, `rhythm.test.ts`, `rhythm-document.test.ts`. |
| Časovanie a živé ovládanie | Java `LivePlaybackTest`, `DialectPlaybackTest`, `MixerPlaybackTest`; web `timing.test.ts`, `audio.test.ts`. |
| Nástroje, multisample a hlasitosť | Java `WavSampleInstrumentTest`, `DjembeInstrumentTest`, `AfroSampleInstrumentTest`, `AudioHeadroomTest`; web `sounds.test.ts`, `afro-instruments.test.ts`. |
| Editor a životný cyklus UI | Java `PlaybackRestartTest`, `YamlFileTransferHandlerTest`, `YamlFoldingTest`, `DialectControlsTest`, `MixerPanelTest`, `EditorModeTest`, `DesktopLayoutTest`, `AfroJavaPlayerTest`, `RhythmMoveTest`, `RhythmEditTest`; web `rhythm-folding.test.ts`, `rhythm-move.test.ts`, `rhythm-edit.test.ts`, `rhythm-navigation.test.ts`, `overwrite.test.ts`, `App.test.ts` (aj ďalší/predchádzajúci a Živé hranie). |
| Klávesnica nôt | Java `NoteContextTest` (nástroj pod kurzorom, zoznam nôt), `NotePadTest`; web `note-context.test.ts`, `note-input.test.ts`, `Editor.test.ts` (ťuknutie na pattern), `App.test.ts` (zatvorenie panela, Sys. keyb.). |
| Distribúcia a offline | Web `offline-worker.test.ts`, `obfuscation.test.ts`; importný nástroj `tools/import-afroplayer.test.cjs`. |

Pri zmene plánovania používaj existujúce falošné audio výstupy a vloženú náhodu;
test nemusí skutočne prehrávať zvuk. Pri zmene zdieľaného formátu alebo manifestu
spusti Java aj webové testy. Vizuálne zmeny a skutočný audio výstup over navyše
manuálnym spustením príslušnej aplikácie.

## 7. Kam zasiahnuť pri rozšírení

| Požadovaná zmena | Miesta, ktoré treba preveriť |
| --- | --- |
| Nové pole rytmu | Java `RhythmLoader` a príslušný model; web `rhythm.ts`; obidve sady parserových testov a ukážkové YAML. Pri ukladaní aj `App.tsx`. |
| Nové globálne nastavenie | `javafro.yaml`, Java `AppConfig`, web `config-schema.ts`, odberateľ hodnoty v UI/engine a konfiguračné testy. |
| Nový samplový nástroj | Manifest a WAV resources, konkrétna trieda `matesamples`, Java mapovanie v `RhythmLoader.instrument()`, webový zoznam `instruments` v `rhythm.ts`, testy a synchronizácia assetov. |
| Zmena časovania/humanizácie | Java `BeepSequencer`, `Dialect`, `PlaybackSettings`; web `timing.ts`, `audio.ts`, prípadne `sounds.ts`; príslušné audio konštanty. |
| Zmena hlasitosti/mute | Java `MixerPanel`, `PlaybackSettings`, renderer a `AudioConstants`; web `App.tsx` a `AudioEngine`. Zachovať prevod medzi UI a internou stupnicou. |
| Zmena editora | Java `RhythmPlayerPanel`, `HeaderStatus`, `RhythmFoldParser`, `RhythmMove`, `RhythmEdit`, `EditorFoldIcon`, `SandTheme`, `SpacedSyntaxTextArea`, `EditorZoom`; web `Editor.tsx`, `editor-setup.ts`, `overwrite.ts`, `rhythm-folding.ts`, `rhythm-move.ts`, `rhythm-edit.ts`. |
| Vzhľad desktopu | `SandTheme` (FlatLaf kľúče a paleta), `UiIcons`, kreslenie `TempoDial`/`TouchSliders`/`DisclosurePanel`; webová predloha je `web/src/style.css`. FlatLaf potrebuje v `proguard.pro` pravidlo `-keep class com.formdev.flatlaf.**` a natívny prístup (`Enable-Native-Access` v manifeste, `--enable-native-access` v `build-windows.ps1`). |
| Prepínanie rytmov počas hrania (potiahnutie, Živé hranie) | Web `App.tsx` (`swipeRhythm()`, `playNeighbor()`, `startRhythm()`, `DOUBLE_TAP_MS`), `rhythm-navigation.ts`, `LiveView.tsx`, `useSwipe.ts` (potiahnutie), `Editor.tsx` (`setCaret()`), štýly `.live-*` v `style.css`. Desktop to zatiaľ nemá. |
| Klávesnica nôt | Java `NotePad`, `RhythmLoader.instrumentAtCaret()`/`notesFor()`, `Instrument.notes()`; web `NotePad.tsx`, `note-input.ts`, `note-context.ts`, `sounds.ts`. Poradie nôt je poradie v manifeste na oboch stranách. |
| Nové alebo vymenené nahrávky | `src/main/resources/samples`, manifest, dokumentácia pôvodu a konverzné nástroje; potom nový webový build a overenie offline cache. |

Pri aktualizácii architektúry udržuj tento dokument spolu s kódom, predovšetkým
tabuľky zodpovedností, mapovanie nástrojov a rozdiely medzi Java a webovou verziou.
