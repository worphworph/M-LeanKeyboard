# M-LeanKeyboard — projekt i stan prac
Aktualizacja: 2026-12-17. Ten plik jest punktem startowym każdej nowej sesji.
Repozytorium: https://github.com/worphworph/M-LeanKeyboard (publiczny fork, master).
Upstream: https://github.com/yuliskov/LeanKeyboard; MIT — zachować LICENSE i autorstwo.
## Cel i decyzje właściciela
Prywatne użytkowanie na NVIDIA Shield (Android TV, pilot D-pad). Oryginalna klawiatura ma pozostać zainstalowana i niezmieniona. Zachować jej estetykę, rozmiar, motywy, polski i angielski układ, dotychczasowy fokus oraz obsługę pilota. Nie przebudowywać interfejsu na podstawie wymyślonych makiet.
- Krótkie OK na istniejącym przycisku schowka: wklej. Długie OK: historia schowka (lokalna, możliwość wyboru, usunięcia, przypięcia i wyczyszczenia).
- Dodać osobny przycisk kopiowania obok wklejania; identyczna stylistyka. Kopiuj zaznaczenie, bez automatycznego kopiowania całego pola. Ewentualne kopiowanie całości osobnym świadomym wyborem. Faktyczne rozmieszczenie po audycie XML układów PL/EN i symboli; nie ściskać klawiszy przypadkowo.
- Dyktowanie: START, PAUZA, WZNÓW, STOP/wstaw, ANULUJ. Zachować tekst podczas pauzy, doklejać kolejne fragmenty, podgląd tekstu, poprawna interpunkcja i spacje. STOP wstawia tylko raz do bieżącego pola; nie wysyła formularza. Anulowanie nie zmienia treści pola. Panel nad klawiaturą, subtelna animacja amplitudy rzeczywistego mikrofonu, spójna z motywem, tylko podczas dyktowania. PL, EN i docelowo mieszana mowa PL/EN; nie deklarować AUTO przed rzeczywistym testem.
- Keyboard Bridge: niezależny moduł integracji z ChatGPT poprzez Cloudflare; ma działać także poza przeglądarką, w aktualnym polu obsługującym Android InputConnection. Niewielki wskaźnik połączenia. Zwykły schowek i dyktowanie systemowe nie zależą od serwera ani połączenia z ChatGPT.
## Stan potwierdzony
- [x] Fork, uprawnienia zapisu, zachowana licencja MIT.
- [x] applicationId origin: com.worphworph.mleankeyboard; playstore: com.worphworph.mleankeyboard.playstore. Namespace źródeł pozostaje com.liskovsoft.leankeykeyboard. Nazwa M-LeanKeyboard, 6.1.35-m1, versionCode 205.
- [x] Workflow .github/workflows/m-leankeyboard-apk.yml, automatyczny build po zmianach kodu, ręczny dispatch dostępny.
- [x] Build #1 (50156733347) nieudany: sdkmanager: command not found (127). Kod nie był kompilowany.
- [x] Build #2 (50157018543), commit b2d94a00442b7da614d6a97ac40d4dd86883f7c9: SUKCES wszystkich kroków, w tym sprawdzenia identyfikatora pakietu i podpisu. Artefakt 17164217685 M-LeanKeyboard-APK, ZIP 4 398 393 B; zawiera APK i SHA256SUMS.txt. Link https://github.com/worphworph/M-LeanKeyboard/actions/runs/50157018543 .
- [ ] APK nie został jeszcze przesłany ani zainstalowany; brak testu fizycznego Shielda. Build #2 to debug z potencjalnie nietrwałym kluczem CI. Nie traktować go jako podpisanej stabilnie aktualizacji.
- [ ] Stały klucz podpisu, bez publikowania klucza w repozytorium; ustalić bezpieczny sposób przechowywania w sekretach CI i zweryfikować odcisk certyfikatu. Zwiększać versionCode dla kolejnych instalowalnych aktualizacji. Dopiero wtedy wydać bazę do codziennej instalacji.
- [ ] Brak modyfikacji schowka, dyktowania, grafiki i serwera; brak integracji wtyczki.
## Audyt techniczny 2026-12-17
- Gradle wrapper 8.7, AGP 8.5.0, JDK 17, compile/target SDK 35, build-tools 35.0.0, min SDK 14, Java 8. Używać wrappera. Ubuntu 24.04, android-actions/setup-android@v4. Ustawienia już zweryfikowane kompilacją #2.
- Istniejące zależności: androidx.appcompat 1.1.0, androidx.leanback 1.0.0, androidx.constraintlayout 1.1.3, Material 1.0.0, com.algolia.instantsearch:voice 1.1.0, lokalne JAR-y; test JUnit 4.12 i Espresso 2.2.2. Zachować na razie; brak potrzeby dodawania biblioteki animacji, schowka czy bazy danych. Nie podnosić wersji bez przyczyny. Dla nowych API uwzględnić minSdk lub jawnie podjąć decyzję o jego podniesieniu.
- Źródła: leankeykeyboard/src/main/java/com/liskovsoft/leankeyboard/ime/. LeanbackKeyboardView KEYCODE_CLIPBOARD=-10; LeanbackKeyboardController obsługuje klik; LeanbackKeyboardContainer.onClipboardClick czyta systemowy schowek i wstawia przez ENTRY_TYPE_STRING. Obecny przycisk jest WKLEJ, nie KOPIUJ. Obsłużyć brak tekstu/null w schowku; nie przechwytywać haseł.
- root_leanback.xml zawiera suggestions_container nad keyboard; input_leanback.xml zawiera 5x11 widok i istniejący RecognizerView. Dobry punkt osadzenia tymczasowego panelu, bez zmiany zwykłej klawiatury. Zbadać faktyczne układy i nawigację przed modyfikacją.
- LeanbackKeyboardContainer: SpeechRecognizer i RecognizerIntentWrapper (fallback), EXTRA_PARTIAL_RESULTS=true; onResults kończy sesję, onStopRecordingClicked anuluje zamiast finalizować, onError kończy sesję; istniejące SpeechLevelSource i onRmsChanged dostarczają amplitudy. Własny lekki View/Canvas może rysować animację. Nie dodawać silnika audio przed testem pilota.
- UWAGA: LeanbackImeService ENTRY_TYPE_VOICE jest połączone z ENTRY_TYPE_SUGGESTION i może usuwać cały tekst pola! Nowe dyktowanie musi mieć osobną ścieżkę wstawiania, zachować istniejący tekst i kursor. Nie dopuścić do automatycznego submitu przez ENTRY_TYPE_VOICE_DISMISS.
- Systemowy SpeechRecognizer nie gwarantuje ciągłego nasłuchu; sprawdzić restarty po wynikach i ciszy, błędy, opóźnienia, utratę słów. PL/EN przez jawne locale; tryb mieszany na Shieldzie nie jest gwarantowany. W przypadku słabej jakości zbadać alternatywę (Whisper lokalny/zdalny, rozmiar, wydajność, mikrofon BT, koszt, prywatność) przed wyborem.
## Kolejność prac i bramki
1. Wersja bazowa: trwały podpis, instalowalny APK, sprawdzenie równoległej instalacji oryginału, PL/EN, pilota, mikrofonu, wklejania. Nie zaczynać od zmian serwera.
2. Schowek + grafika: audyt XML/motywów i fokusu, dodanie przycisku kopiowania oraz historii; krótkie/długie OK, local-only, nie przechowuj haseł. Testy przycisków, resize, symboli i motywów. Niezależne, małe commity.
3. Dyktowanie: jawna maszyna stanów IDLE/RECORDING/PAUSING/PAUSED/FINALIZING/ERROR; sesje i token generacji, deduplikacja wyników częściowych/końcowych, anulowanie i cleanup na zmianie pola/ukryciu IME. Najpierw działanie PL/EN, potem subtelny panel i automatyczne wznawianie. Przetestować długie dyktowanie, ciszę, pauzę, wznowienie, brak sieci, zmianę pola i odłączenie mikrofonu.
4. Tryb mieszany PL/EN: testy reprezentatywnych zdań i długiego tekstu; wybór silnika dopiero na podstawie wyników.
5. Keyboard Bridge: specyfikacja i lokalny adapter IME najpierw; potem oddzielna usługa/namespace Cloudflare, parowanie i testy, na końcu narzędzia ChatGPT. Nie modyfikować istniejącego TV Bridge ani jego protokołu bez potrzeby.
6. Testy końcowe w przeglądarce, notatniku i innych aplikacjach; raport o rzeczywistym działaniu i ograniczeniach.
## Keyboard Bridge — wymagania projektowe (niezaimplementowane)
Dwukierunkowo tylko po świadomym żądaniu, bez keyloggera, bez automatycznego wysyłania schowka/treści, bez odczytu pól haseł lub wrażliwych. Nie wysyłać danych na publiczne adresy. Parowanie per urządzenie, odwołanie dostępu, uwierzytelnienie i krótkie TTL, idempotentne identyfikatory poleceń i potwierdzenia efektu. Token edytora zmieniany po zmianie pola, sprawdzany przed każdą mutacją; polecenia przeterminowane odrzucać. Status online nie dowodzi dostępności edytora. Bez aktywnego InputConnection nie wykonywać wstawienia. Narzędzia planowane: status, read_selection, read_editor (ograniczony rozmiar i tylko na żądanie), insert_text, replace_selection, clipboard_read/write/history. Hasła i pola wrażliwe wykluczone z odczytu, zapisu zdalnego i historii. Historia lokalna, z limitem i usuwaniem; brak połączenia nie blokuje normalnej klawiatury.
## Procedura pracy / wznawiania sesji
- Najpierw odczytaj ten plik i sprawdź bieżący stan master, ostatnie commity i rzeczywisty status workflow. Nie zakładaj, że poprzednia sesja zakończyła wszystkie zadania.
- Małe, logiczne commity po każdym skończonym fragmencie. Zapisuj postęp często; przed końcem sesji lub przed ryzykowną zmianą uzupełnij ten plik o zmienione ścieżki, identyfikatory commitów, testy, błędy, blokery i dokładny kolejny krok. Nie umieszczaj tokenów, kluczy, danych osobowych ani schowka w publicznym repo.
- Przed kompilacją: sprawdź istniejące API, importy, zasoby XML, zależności i kompatybilność SDK/Shield; uruchom dostępne testy statyczne/jednostkowe. Nową bibliotekę dodawaj wyłącznie z uzasadnieniem, wersją i weryfikacją repozytorium/licencji.
- Grupuj spójne zmiany kodu w jednym commicie (lub gałąź robocza, następnie kontrolowane scalenie), by uniknąć automatycznych kompilacji niekompletnego kodu. Commity dokumentacyjne nie uruchamiają workflow. Jeśli potrzeba, dostosować workflow przed serią zmian, żeby nie marnować kompilacji; nie wyłączać weryfikacji.
- Kompilacja udana != test na Shieldzie. Odczytuj faktyczne logi i wyniki, nie zgaduj. Weryfikuj identyfikator pakietu, podpis, SHA256, versionCode, artefakt i rzeczywiste dostarczenie przed zgłoszeniem sukcesu. Nie instaluj zdalnie bez zgody.
- Najbliższy krok: bezpieczny i powtarzalny podpis APK, dostarczenie wersji bazowej oraz test na Shieldzie; następnie audyt układów przed dodaniem przycisku kopiowania. Jeżeli podpis wymaga działania właściciela, podaj mu jeden konkretny krok.

## Checkpoint — trwały podpis APK
- Commit 1f4ca27e5399020e0a8c209c71129741ea72b0fb: workflow wymaga sekretu repozytorium `M_LEANKEYBOARD_SIGNING` (format: hasło:base64 pliku PKCS12, alias m-leankeyboard). Klucz RSA 3072 został wygenerowany poza repozytorium. Odcisk publicznego certyfikatu SHA-256: `816d1521e95747184c0fe86373a636983e5649c82c3ca28e2827cddf3d7a68a5`.
- Workflow podpisuje APK osobnym krokiem, weryfikuje pakiet i dokładny odcisk, nie publikuje klucza i usuwa tymczasowy plik. Brak sekretu zatrzymuje zadanie przed kompilacją. Same zmiany workflow nie wyzwalają już automatycznego buildu; zmiany źródeł nadal tak.
- **Bloker:** narzędzie GitHub nie pozwala zapisać sekretów; właściciel musi dodać wartość z prywatnie przekazanego pliku do https://github.com/worphworph/M-LeanKeyboard/settings/secrets/actions/new i zachować jego bezpieczną kopię. Nie wpisywać wartości do czatu, publicznego repo ani logów. Repo pozostaje publiczne zgodnie z decyzją właściciela.
- Po potwierdzeniu sekretu: wyzwolić build, zweryfikować certyfikat, przekazać podpisane APK i sprawdzić działanie bazowe na Shieldzie. Nowe podpisywanie nie zostało jeszcze przetestowane w CI. Nie rozpoczynać zmian serwera.

## Checkpoint — pierwsza kompilacja ze stałym podpisem
- Użytkownik zakończył krok konfiguracji sekretu (nie można odczytać jego wartości; weryfikacja nastąpi w CI).
- Commit 6a80cbd81bccd604c7df2377c4eb00eb77895c7d ponownie włącza trigger dla zmian workflow oraz anuluje zastąpione kompilacje. Oczekiwany build ze stałym podpisem; na tym etapie nie potwierdzono wyniku ani dostarczenia APK.
- Następny krok: sprawdzić run dla powyższego SHA (event push), potwierdzić wszystkie kroki, w tym odcisk certyfikatu, i dostarczyć APK na Shield. Nie modyfikować funkcji przed testem bazowym.

## Checkpoint — podpisana baza gotowa
- Build #3 (50162045969), commit 6a80cbd81bccd604c7df2377c4eb00eb77895c7d: SUKCES wszystkich kroków, w tym trwały podpis oraz weryfikacja przypiętego certyfikatu i pakietu. Artefakt 17166571059, M-LeanKeyboard-APK, ZIP 4437740 B.
- Następny krok: dostarczyć podpisany APK na Shield i wykonać test bazowy. Instalacja i działanie na urządzeniu nadal niepotwierdzone.

## Checkpoint — polski układ klawiatury
- Bazowy APK m1: dostarczony na Shield, pobrano wszystkie 5 525 210 B (download ID 48). Użytkownik zgłosił brak polskiego układu w ustawieniach; dalszy test bazowy niepotwierdzony.
- Audyt wykazał brak Polski w additional_languages oraz brak qwerty_pl.xml w upstream. Układ angielski zawierał polskie znaki w wielojęzycznych popupach.
- Gałąź feature/polish-layout: osobny Polski (QWERTY programisty), niezmieniona geometria klawiszy, dedykowane popupy dla a/c/e/l/n/o/s/z, w tym wszystkie 9 znaków małych i wielkich (ą ć ę ł ń ó ś ź ż). Bez nowych zależności. Wersja 6.1.35-m2 / 206, ten sam identyfikator pakietu i podpis. Nie zmieniono dyktowania ani schowka.
- Do zweryfikowania: build m2, rejestracja Polski na liście, nawigacja pilotem, długie OK i wybór małych/wielkich polskich znaków, zachowanie pozostałych układów. Przed wydaniem sprawdzić wynik CI i podpis.

## Checkpoint — kompilacje tylko na żądanie
- Użytkownik chce grupować zmiany i nie kompilować przy każdym commicie. Commit 8b5e896dc78f71d963c01d6237b13ce64a92d1dc usuwa trigger push z głównego workflow APK. Ręczna kompilacja przez workflow_dispatch; jeśli brak narzędzia dispatch, właściciel może kliknąć Run workflow w GitHub Actions. Weryfikacja podpisu pozostaje bez zmian.
- Następny etap: audyt i implementacja lokalnego kopiowania, wklejania i historii schowka z obsługą pilota. Następnie ulepszone dyktowanie PL/EN. Dopiero po zakończeniu większego etapu kontrolowana kompilacja. Nie rozpoczynać Cloudflare ani integracji GPT przed przetestowaniem lokalnych funkcji.

## Checkpoint — lokalny rdzeń schowka (częściowo zaimplementowany)
- 7d7d74231729fd1f55b7db81b714e608eba19c22: ClipboardHistory.java — 30 wpisów, maksymalnie 16384 znaków na wpis, deduplikacja, przypinanie, usuwanie, czyszczenie, wypieranie najstarszego nieprzypiętego; zapis AtomicFile w prywatnym katalogu no-backup (API >=21), starsze API pamięć procesu.
- cff33d91c5df812672e254e4ed0458f6b12c9cb6: LeanbackImeService — jawne kopiowanie zaznaczenia (bez automatycznego select-all), odczyt tekstowego schowka, brak rejestrowania haseł/pól no-personalized-learning i klipów oznaczonych sensitive, zapis historii tylko po świadomej operacji. Brak monitorowania schowka w tle.
- 5b463cb84330f441838fdb4d1c65e2e2fcdc8677: LeanbackKeyboardContainer deleguje istniejące wklejanie do bezpieczniejszej obsługi w IME; naprawiono null getText i pusty klip.
- UWAGA: copySelectedText i akcje historii istnieją w kodzie, ale nie mają jeszcze przycisków/UI. Kolejny krok: oddzielny przycisk kopiowania obok wklejania bez naruszenia geometrii 5x11 (najpierw sprawdzić faktyczny mechanizm nawigacji; nie usuwać klawiszy interpunkcji bez potrzeby), historia po długim OK na wklejaniu, fokus/powrót i anulowanie przy zmianie edytora. Następnie testy. Nie uruchomiono kompilacji.

## Checkpoint — UI schowka, bez kompilacji
- e697bcfacc03be01e2d1457bed2680345079f035: oddzielny przycisk Copy/Kopiuj w prawym panelu obok istniejącego wklejania (zamiast zmieniać sztywną siatkę 5x11). Zachowano wszystkie klawisze i ich rozmiary. f3276bc488fb08402fb88220c71af05220c90101 / 471ae37d7927afa08624d2858aeb79576c364a96: napisy EN/PL.
- 9ca315b73a347ec9af5a06860bb3628aa6bd5815: ClipboardPanel.java, nakładka z przewijanym wyborem trzech widocznych wpisów, góra/dół wybiera tekst, lewo/prawo akcję, OK wykonuje, Back zamyka. Wklej/przypnij/odepnij/usuń/wyczyść nieprzypięte/wyczyść wszystko (potwierdzenie)/zamknij. 
- 23f88c5cbafdd8a5ba9e952831ee92ddeef60292, 552e19b1def6961128cf65568f45a4e44d987e48, 542a9ddfaf2085756e586aa4e3efaa6684ca3b79: podłączenie UI, długie OK na wklejaniu, osobny fokus przycisku kopiowania, wstawienie do aktywnego edytora, zamknięcie nakładki przy zmianie pola/ukryciu IME. 982b6e4cec71aefb464e2c642b51f2894e2ed753, 2ef47d7f023e95ca848ae298b27ac24efc02fea9, 692645a4a5cc5b4bd064c749cf20fe1fa841381e: poprawki obsługi fokusu i zdarzeń.
- Statycznie sprawdzono powiązania zasobów, tłumaczeń, routingu i cyklu życia. Brak kompilacji i testów na Shieldzie; UI nie jest jeszcze zweryfikowane wizualnie, w szczególności szerokość prawego panelu przy powiększeniu klawiatury, obsługa trackpada, Back, długiego OK i zachowanie po zmianie pola. Następny etap: dyktowanie (bezpieczne wstawienie tekstu, wybór języka, sesje, pauza/wznowienie i wizualizacja amplitudy). Następnie wspólna kontrolowana kompilacja i test urządzenia.
