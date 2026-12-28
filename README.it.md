<p align="center"><img src="docs/immagini/icona.svg" width="112" alt="Icona di Termovago: un termometro piegato come una strada, dal blu al rosso"></p>

<h1 align="center">Termovago</h1>

<p align="center"><a href="README.md">English</a> · <b>Italiano</b> · <a href="https://termovago.tomita.it/it">Sito</a></p>

<p align="center">Il tuo giro, colorato dalla temperatura.</p>

Termovago è un'app Android che legge un termometro Bluetooth mentre cammini o pedali, e disegna il percorso dal blu al rosso su una mappa
topografica. Non serve a niente, ma è divertente.

Parla inglese e italiano, secondo la lingua del telefono. Non è ancora sul Play Store per tutti: per ora si
[compila e si installa](#compilare-e-installare) da un PC.

| In cammino | Al ritorno | Segnare una sensazione | Il grafico |
|---|---|---|---|
| <img src="docs/immagini/in-cammino.webp" width="190" alt="La schermata durante la registrazione: 3,7 gradi, il grafico degli ultimi 30 minuti, la mappa piccola, umidità e temperatura percepita"> | <img src="docs/immagini/mappa.webp" width="190" alt="La mappa di un giro: il percorso è blu sul lato in ombra e giallo al sole; un cerchio viola segna dove è stato sentito più freddo"> | <img src="docs/immagini/sensazione.webp" width="190" alt="Il pannello con quattro pulsanti pronti e un campo per scrivere parole proprie"> | <img src="docs/immagini/grafico.webp" width="190" alt="Il grafico della temperatura lungo il giro, con tre righe viola dove sono state segnate le sensazioni"> |

Le schermate mostrano un'uscita inventata.

## Perché si chiama così

*Termo*, come in termometro. *Girovago*, chi va in giro di qua e di là senza una meta precisa. Termovago è un termometro che fa la stessa cosa.

## Che cosa fa

- **Registra** temperatura e umidità ogni 2 secondi insieme alla posizione, anche a schermo spento e con il telefono in tasca. La
  temperatura si legge nella notifica e nel widget.
- **Al polso**: con un orologio Wear OS, un riquadro e il quadrante mostrano la temperatura mentre il telefono registra. È una novità, non
  ancora provata su un orologio vero.
- **Mostra** la temperatura, quella percepita, il grafico degli ultimi 30 minuti e una mappa piccola di dove sei.
- **Segna una sensazione**: un tocco dove si sente più freddo, o tira vento. Poi si confronta con ciò che ha misurato il termometro.
- **Funziona senza rete**: prima di partire si scarica la mappa della zona.
- **Al ritorno**, la mappa del percorso a colori, con il punto più freddo e il più caldo, e il grafico di temperatura, percepita e umidità.
  Accanto c'è il meteo della zona alla partenza e all'arrivo.
- **Manda un'uscita con un link**: una pagina web con mappa e grafico, senza installare nulla. Dura 30 giorni, si può eliminare prima, e i
  200 metri intorno alla prima e all'ultima posizione GPS affidabile non vengono mai inviati.
- **Esporta** tutte le registrazioni in un solo file, e le reimporta. Ogni registrazione è un CSV che si apre con un foglio di calcolo
  ([formato, in inglese](docs/data-format.md)).

## Quali termometri

L'app legge i termometri **SwitchBot** Meter, Meter Plus, Outdoor Meter, Meter Pro e Meter Pro CO2. È stato provato solo l'Outdoor Meter; gli
altri usano lo stesso formato, che è pubblico. Non serve abbinarli: l'app ascolta ciò che il termometro trasmette.

Potrebbe funzionare anche un termometro di un'altra marca, se trasmette i dati nello stesso formato. Per ora non se ne conosce nessuno. Per
aggiungere un formato diverso si parte da `Reading.java` e dal filtro Bluetooth in `RecordingService.java`.

## Che cosa sapere prima

- Serve un telefono con **Android 13** o successivo e processore ARM a 64 bit.
- Il termometro è lento: impiega decine di secondi a seguire l'aria, e anche un quarto d'ora o più quando esce da una casa riscaldata. Quei primi minuti
  sono in grigio.
- La temperatura percepita non tiene conto del vento.
- Il risparmio energetico va spento prima di partire, altrimenti a schermo spento il telefono può fermare il GPS. L'app avvisa.

## I tuoi dati

Nessun account, nessuna pubblicità, nessuna statistica. Le registrazioni restano sul telefono ed escono solo quando si condividono, si
esportano o si crea un link. [OpenTopoMap](https://opentopomap.org) vede quali parti della mappa si guardano,
[OpenFreeMap](https://openfreemap.org) quali zone si scaricano, e [Open-Meteo](https://open-meteo.com) riceve la zona, arrotondata a circa un
chilometro, all'inizio e alla fine di ogni registrazione. I link li tiene il server in `pagina/server/`, su Cloudflare: chiunque abbia il
link può vedere l'uscita. Un orologio Wear OS abbinato riceve temperatura, percepita e umidità, mai la posizione, tramite Google Play
Services: via Bluetooth o, quando telefono e orologio sono lontani, attraverso i server di Google.

## Compilare e installare

Servono JDK 17 e l'SDK di Android con la piattaforma 37, indicati da `JAVA_HOME` e `ANDROID_HOME`. Dalla cartella `android/` (su Windows,
`.\gradlew.bat`):

```
./gradlew test assembleRelease
```

Con il debug USB o wireless acceso sul telefono (`adb` sta in `platform-tools`, nella cartella dell'SDK):

```
adb install -r app/build/outputs/apk/release/app-release.apk
```

Lo stesso `./gradlew test assembleRelease` compila anche l'app per l'orologio. Con il debug wireless acceso sull'orologio (Wear OS 4 o successivo) si installa con
`adb -s <orologio> install -r wear/build/outputs/apk/release/wear-release.apk`: parla solo con un'app del telefono compilata sullo stesso PC.

Per lo sviluppo, `assembleDebug` compila «Termovago prova», un'app separata con registrazioni sue. La variante `play` è quella che l'autore
carica sul Play Store: senza il file della chiave (`segreti/`, non nel repository) non si può firmare. La versione `release` è firmata con la
chiave di sviluppo del PC su cui è compilata: da un altro PC non si aggiorna senza disinstallarla, e questo **cancella le registrazioni**.
Prima vanno esportate.

Chi pubblica una propria versione deve usare un proprio server: l'indirizzo è `PAGE` in `android/app/build.gradle.kts`.

## La pagina web

In `pagina/` ci sono il sito, la pagina di un'uscita e il piccolo server che tiene i link. Serve Node 24 o successivo:

```
npm ci
npm test
npm run dev
```

Per provare i link sul proprio PC: `npm run build` e `npx wrangler dev --port 8797`, poi l'app compilata con
`./gradlew assembleDebug -PtestPage=http://localhost:8797` e `adb reverse tcp:8797 tcp:8797`. Per pubblicare una propria pagina si compila
`wrangler.jsonc`: il commento in testa dice come.

## Traduzioni

Le frasi dell'app sono in `android/app/src/main/res/values/strings.xml` (inglese britannico, usato per ogni lingua senza traduzione) e
`values-it/strings.xml` (italiano). Per aggiungere una lingua si copia `values-it/strings.xml` in `values-<codice>/strings.xml` (per esempio
`values-fr`), si scrive lo stesso codice nella frase `language` e si traduce il resto, lasciando i segnaposto come `%1$s`. Le frasi della
pagina di un'uscita sono in `pagina/src/texts.js`, quelle dell'orologio in `android/wear/src/main/res/`. Le prove
controllano che non manchi nulla. Una frase che suona naturale vale più di una traduzione alla lettera.

## Contribuire

Segnalazioni e pull request sono benvenute. Prima di mandare una modifica vanno lanciati `./gradlew test` e, per la pagina, `npm test`. Le
regole su letture, colori e temperatura percepita stanno sia nell'app sia in `pagina/src/`: si cambiano insieme. Il codice è in inglese;
alcuni nomi di file e colonne sono in italiano apposta, perché li usano le registrazioni già fatte. Come è diviso il codice lo dice il
[README inglese](README.md#how-it-is-made).

## Licenza

Il codice è rilasciato con [licenza MIT](LICENSE). Ciò che mostra o contiene mantiene la propria: mappe © [OpenStreetMap
contributors](https://www.openstreetmap.org/copyright), SRTM, © [OpenTopoMap](https://opentopomap.org) (CC-BY-SA);
[OpenFreeMap](https://openfreemap.org) © [OpenMapTiles](https://www.openmaptiles.org/); dati meteo di
[Open-Meteo.com](https://open-meteo.com) (CC BY 4.0); carattere Noto Sans ([OFL](android/app/src/main/assets/fonts/OFL.txt)). Termovago è un
progetto personale di Marco Preti, non legato a SwitchBot.
