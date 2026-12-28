import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';

export default defineConfig({
  plugins: [
    sveltekit({
      adapter: adapter({ strict: true }),
      prerender: {
        handleHttpError: 'fail'
      },
      // Written into each prerendered page as a <meta> tag, with hashes of its inline scripts.
      // Framing is forbidden by X-Frame-Options in static/_headers (not possible in <meta>).
      csp: {
        mode: 'hash',
        directives: {
          'default-src': ['self'],
          'script-src': ['self'],
          'style-src': ['self', 'unsafe-inline', 'https://fonts.googleapis.com'],
          'font-src': ['self', 'https://fonts.gstatic.com'],
          'img-src': ['self', 'data:'],
          // Price history and rates for the strategy comparison (src/lib/compare.js)
          'connect-src': [
            'self',
            'https://www.bitstamp.net',
            'https://data-api.binance.vision',
            'https://api.frankfurter.dev'
          ],
          'object-src': ['none'],
          'base-uri': ['self'],
          'form-action': ['self']
        }
      }
    })
  ]
});
