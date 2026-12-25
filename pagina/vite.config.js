// How Vite builds the page: which HTML files go into dist, and where the images outside this folder may be read from. The icon and
// the security headers are in public/, and end up in dist as they are.
import { defineConfig } from 'vite';

export default defineConfig({
  server: { fs: { allow: ['..'] } },   // the screenshots on the home page are the README's, in docs/immagini
  build: {
    rollupOptions: { input: ['en.html', 'it.html', 'trip.html', 'privacy.html'] },   // home page in both languages, a trip, privacy policy
    license: { fileName: 'licences.md' },   // the libraries' licences ask to be included with them
    chunkSizeWarningLimit: 1200,           // MapLibre alone weighs about 1 MB
  },
});
