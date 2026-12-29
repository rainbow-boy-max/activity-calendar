import { build } from 'esbuild'
import fs from 'node:fs'
import crypto from 'node:crypto'
fs.mkdirSync('dist', { recursive: true })
await build({
  entryPoints: ['src/main.js'], bundle: true, minify: true, format: 'iife', outfile: 'dist/app.js',
  platform: 'browser', alias: { 'vue': 'vue/dist/vue.runtime.esm-bundler.js' },
  define: { __VUE_OPTIONS_API__: 'true', __VUE_PROD_DEVTOOLS__: 'false', __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false' }
})
const hash = (s) => crypto.createHash('sha256').update(fs.readFileSync(s)).digest('hex').slice(0, 10)
const jsName = 'app.' + hash('dist/app.js') + '.js', cssName = 'style.' + hash('src/style.css') + '.css'
fs.copyFileSync('dist/app.js', 'dist/' + jsName)
fs.copyFileSync('src/style.css', 'dist/' + cssName)
const html = fs.readFileSync('src/index.html', 'utf8').replace('/style.css', '/' + cssName).replace('/app.js', '/' + jsName)
fs.writeFileSync('dist/index.html', html)
console.log('HASHED_BUILD_OK', jsName, cssName)