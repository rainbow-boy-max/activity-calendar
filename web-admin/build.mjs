import { build } from 'esbuild'
import fs from 'node:fs'
import crypto from 'node:crypto'
fs.mkdirSync('dist', { recursive: true })
for (const f of fs.readdirSync('dist')) if (/^(app|style)\..+\.(js|css)$/.test(f)) fs.rmSync('dist/' + f, { force: true })
await build({
  entryPoints: ['src/main.js'], bundle: true, minify: true, format: 'iife', outfile: 'dist/app.js',
  platform: 'browser', alias: { 'vue': 'vue/dist/vue.runtime.esm-bundler.js' },
  define: { __VUE_OPTIONS_API__: 'true', __VUE_PROD_DEVTOOLS__: 'false', __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false' }
})
const hash = (s) => crypto.createHash('sha256').update(fs.readFileSync(s)).digest('hex').slice(0, 10)
// 合并开源富文本编辑器 wangEditor 的样式（MIT，无外部字体 url）与应用样式，保持单 CSS 严格 CSP
const wangCss = fs.readFileSync('node_modules/@wangeditor/editor/dist/css/style.css', 'utf8')
fs.writeFileSync('dist/style.bundle.css', '/*! wangEditor CSS (MIT) */\n' + wangCss + '\n' + fs.readFileSync('src/style.css', 'utf8'))
const jsName = 'app.' + hash('dist/app.js') + '.js', cssName = 'style.' + hash('dist/style.bundle.css') + '.css'
fs.copyFileSync('dist/app.js', 'dist/' + jsName)
fs.copyFileSync('dist/style.bundle.css', 'dist/' + cssName)
fs.rmSync('dist/style.bundle.css', { force: true })
const html = fs.readFileSync('src/index.html', 'utf8').replace('/style.css', '/' + cssName).replace('/app.js', '/' + jsName)
fs.writeFileSync('dist/index.html', html)
console.log('HASHED_BUILD_OK', jsName, cssName)
