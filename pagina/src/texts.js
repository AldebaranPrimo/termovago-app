// The phrases of a trip's page and of the walk on the home page, in English and in Italian. They say the same things as strings.xml in
// the app. To add a language, copy a block and translate it: tests/texts.test.js checks that nothing is missing.
// The texts of the home page are instead in its own pages, en.html and it.html.

export const TEXTS = {
  en: {
    locale: 'en-GB',   // how dates and numbers are written
    description: 'A trip recorded with Termovago: the temperature along the route, on a map and a chart.',
    whatIsIt: 'What is Termovago',
    report: 'Report this page',
    reportSubject: 'Report about a Termovago link',
    loading: 'Loading the recording…',
    notValid: 'This link is no longer valid',
    notValidDetail: 'It has expired, or whoever created it has deleted it. Termovago links last 30 days.',
    notLoaded: 'The recording could not be loaded',
    notLoadedDetail: 'Check your connection and reload the page.',
    empty: 'There are no readings in this link',
    emptyDetail: 'Whoever created it can make a new one from the app.',
    weatherSource: 'Weather data by Open-Meteo.com',
    map: 'Map', chart: 'Chart', details: 'Details', chartDescribed: 'Chart of the recording over time',
    temperature: 'Temperature', feelsLike: 'Feels like', humidity: 'Humidity', seeAll: 'See all',
    zoomIn: 'Zoom in', zoomOut: 'Zoom out', credits: 'Show or hide the credits', mapDescribed: 'Map of the route',
    noPosition: n => `None of the ${n} readings has a reliable position: there is nothing to put on the map.`,
    readings: n => `${n} readings.`,
    partialReadings: (n, all) => `${n} of ${all} readings are on the map, the others have no position.`,
    inPurple: 'Notes are in purple.',
    inGrey: minutes => `The first ${minutes} minutes are in grey: the thermometer was still settling.`,
    howToRead: hasMap => `Point at the chart${hasMap ? ' or the route' : ''} to read them; scroll to zoom in, drag to move.`,
    tapRoute: 'Tap the route to see the temperature at that point.',
    tapChart: 'Tap the chart to see the values at that moment.',
    note: text => `“${text}”`,
    noteAlone: time => `${time}, no reading nearby`,
    reading: (time, degrees, humidity) => `${time}: ${degrees} °C, humidity ${humidity}%`,
    feelsLikeWithoutWind: degrees => `Feels like ${degrees} °C, not counting the wind`,
    notOnMap: 'It has no reliable position, so it is not on the map.',
    start: time => `Start ${time}`, end: time => `End ${time}`, weatherMissing: 'weather not downloaded yet',
    degreesFeelsLike: (degrees, feelsLike) => `${degrees} °C, feels like ${feelsLike} °C`,
    clouds: (sky, clouds) => `${sky} (clouds ${clouds}%)`,
    rain: mm => `rain ${mm} mm`, sun: w => `sun ${w} W/m²`,
    wind: v => `wind ${v} km/h`, windGusts: (v, g) => `wind ${v} km/h, gusts ${g} km/h`,
    sky: {
      clear: 'clear sky', mainlyClear: 'mainly clear', partlyCloudy: 'partly cloudy', overcast: 'overcast', fog: 'fog',
      drizzle: 'drizzle', freezingDrizzle: 'freezing drizzle', rain: 'rain', freezingRain: 'freezing rain', snow: 'snow',
      showers: 'showers', snowShowers: 'snow showers', thunderstorm: 'thunderstorm', thunderstormWithHail: 'thunderstorm with hail',
    },
    otherSky: code => `weather code ${code}`,
    walkNotes: ['Wind', 'Colder', 'Sun at last'],
    moment: (time, note) => note ? `${time}, “${note}”` : `${time}`,
    spokenDegrees: (time, degrees, note) => `${time}, ${degrees} degrees${note ? `, ${note}` : ''}`,
  },
  it: {
    locale: 'it-IT',
    description: 'Un\'uscita registrata con Termovago: la temperatura lungo il percorso, su mappa e grafico.',
    whatIsIt: 'Che cos\'è Termovago',
    report: 'Segnala questa pagina',
    reportSubject: 'Segnalazione su un link di Termovago',
    loading: 'Carico l\'uscita…',
    notValid: 'Questo link non è più valido',
    notValidDetail: 'È scaduto, oppure chi l\'ha creato l\'ha eliminato. I link di Termovago durano 30 giorni.',
    notLoaded: 'Non riesco a caricare l\'uscita',
    notLoadedDetail: 'Controlla la connessione e ricarica la pagina.',
    empty: 'In questo link non c\'è nessuna lettura',
    emptyDetail: 'Chi l\'ha creato può farne un altro dall\'app.',
    weatherSource: 'Dati meteo di Open-Meteo.com',
    map: 'Mappa', chart: 'Grafico', details: 'Dettagli', chartDescribed: 'Grafico nel tempo della registrazione',
    temperature: 'Temperatura', feelsLike: 'Percepita', humidity: 'Umidità', seeAll: 'Vedi tutto',
    zoomIn: 'Ingrandisci', zoomOut: 'Rimpicciolisci', credits: 'Mostra o nascondi i crediti', mapDescribed: 'Mappa del percorso',
    noPosition: n => `Nessuna delle ${n} letture ha una posizione attendibile: non c'è nulla da mettere sulla mappa.`,
    readings: n => `${n} letture.`,
    partialReadings: (n, all) => `${n} letture su ${all} sulla mappa, le altre sono senza posizione.`,
    inPurple: 'In viola le sensazioni segnate.',
    inGrey: minutes => `In grigio i primi ${minutes} minuti: il termometro si stava assestando.`,
    howToRead: hasMap => `Passa il mouse sul grafico${hasMap ? ' o sul percorso' : ''} per leggerle; la rotella ingrandisce, trascinando si scorre.`,
    tapRoute: 'Tocca il percorso per leggere la temperatura in quel punto.',
    tapChart: 'Tocca il grafico per leggere i valori in quel momento.',
    note: text => `«${text}»`,
    noteAlone: time => `Ore ${time}, nessuna lettura vicina`,
    reading: (time, degrees, humidity) => `Ore ${time}: ${degrees} °C, umidità ${humidity}%`,
    feelsLikeWithoutWind: degrees => `Percepita ${degrees} °C, senza contare il vento`,
    notOnMap: 'Senza una posizione attendibile: non è sulla mappa.',
    start: time => `Inizio ${time}`, end: time => `Fine ${time}`, weatherMissing: 'meteo non ancora scaricato',
    degreesFeelsLike: (degrees, feelsLike) => `${degrees} °C, percepita ${feelsLike} °C`,
    clouds: (sky, clouds) => `${sky} (nuvole ${clouds}%)`,
    rain: mm => `pioggia ${mm} mm`, sun: w => `sole ${w} W/m²`,
    wind: v => `vento ${v} km/h`, windGusts: (v, g) => `vento ${v} km/h, raffiche ${g} km/h`,
    sky: {
      clear: 'sereno', mainlyClear: 'quasi sereno', partlyCloudy: 'poco nuvoloso', overcast: 'coperto', fog: 'nebbia',
      drizzle: 'pioviggine', freezingDrizzle: 'pioviggine gelata', rain: 'pioggia', freezingRain: 'pioggia gelata', snow: 'neve',
      showers: 'rovesci', snowShowers: 'rovesci di neve', thunderstorm: 'temporale', thunderstormWithHail: 'temporale con grandine',
    },
    otherSky: code => `codice meteo ${code}`,
    walkNotes: ['Vento', 'Più freddo', 'Finalmente il sole'],
    moment: (time, note) => note ? `Ore ${time}, «${note}»` : `Ore ${time}`,
    spokenDegrees: (time, degrees, note) => `Ore ${time}, ${degrees} gradi${note ? `, ${note}` : ''}`,
  },
};

// The first of the preferred languages that the page knows; otherwise English. For example ['de-DE', 'it'] gives "it".
export function chooseLanguage(preferred) {
  return preferred.map(l => l.slice(0, 2).toLowerCase()).find(l => l in TEXTS) ?? 'en';
}

// The language in use: the one written in the page, if it is a home page, otherwise the browser's. In the tests, Italian.
const page = globalThis.document?.documentElement;
export const language = page ? page.dataset.language ?? chooseLanguage(navigator.languages) : 'it';
export const texts = TEXTS[language];

// Translates the fixed parts of the page: elements with data-text (content) or data-label (aria-label) take the phrase with that
// name.
export function translatePage() {
  page.lang = language;
  for (const e of document.querySelectorAll('[data-text]')) {
    e.textContent = texts[e.dataset.text];
  }
  for (const e of document.querySelectorAll('[data-label]')) {
    e.setAttribute('aria-label', texts[e.dataset.label]);
  }
  document.querySelector('meta[name="description"]').content = texts.description;
}
