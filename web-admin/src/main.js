import { createApp, ref, reactive, computed, onMounted, onUnmounted, watch, nextTick, h } from "vue"
import QRCode from "qrcode"
import { marked } from "marked"
import DOMPurify from "dompurify"
import TurndownService from "turndown"
import { createEditor, createToolbar, i18nChangeLanguage } from "@wangeditor/editor"
i18nChangeLanguage("zh-CN")
const e = (t, p, ...k) => h(t, p || {}, k.flat(Infinity).filter((x) => x !== null && x !== undefined && x !== false))
function tokCookieGet() { try { const m = document.cookie.split("; ").find(x => x.indexOf("acAdmTok=") === 0); return m ? decodeURIComponent(m.slice(9)) : "" } catch (e) { return "" } }
function tokCookieSet(t) { try { let maxAge = 21600; try { const p = JSON.parse(atob(t.split(".")[1].replace(/-/g, "+").replace(/_/g, "/"))); if (p.exp) maxAge = Math.max(0, p.exp - Math.floor(Date.now()/1000)) } catch (x) {} document.cookie = "acAdmTok=" + encodeURIComponent(t) + "; path=/admin; max-age=" + maxAge + "; SameSite=Lax; Secure" } catch (e) {} }
function tokCookieClear() { try { document.cookie = "acAdmTok=; path=/admin; max-age=0; SameSite=Lax; Secure" } catch (e) {} }
function readTok() { try { const ls = localStorage.getItem("acToken"), ck = tokCookieGet(), ss = sessionStorage.getItem("acToken"); const t = ls || ck || ss || ""; if (t && !ls) { try { localStorage.setItem("acToken", t) } catch (x) {} } return t } catch (e) { return tokCookieGet() } }
function saveTok(t) { try { localStorage.setItem("acToken", t) } catch (e) {} try { sessionStorage.setItem("acToken", t) } catch (e) {} tokCookieSet(t) }
function clearTok() { try { localStorage.removeItem("acToken") } catch (e) {} try { sessionStorage.removeItem("acToken") } catch (e) {} tokCookieClear() }
const pad = (n) => String(n).padStart(2, "0")
const fmtLocal = (iso) => { if (!iso) return "—"; const d = new Date(iso); if (isNaN(d.getTime())) return String(iso); return d.getFullYear() + "-" + pad(d.getMonth()+1) + "-" + pad(d.getDate()) + " " + pad(d.getHours()) + ":" + pad(d.getMinutes()) + ":" + pad(d.getSeconds()) }
const toLocalInput = (iso) => { if (!iso) return ""; const d = new Date(iso); if (isNaN(d.getTime())) return ""; return d.getFullYear() + "-" + pad(d.getMonth()+1) + "-" + pad(d.getDate()) + "T" + pad(d.getHours()) + ":" + pad(d.getMinutes()) + ":" + pad(d.getSeconds()) }
function splitMinToValUnit(m, defVal) { const v = Number(m || 0); if (v > 0 && v % 1440 === 0) return { val: v / 1440, unit: "DAY" }; if (v > 0 && v % 60 === 0) return { val: v / 60, unit: "HOUR" }; return v > 0 ? { val: v, unit: "MIN" } : { val: defVal, unit: "DAY" } }
const fromLocalInput = (v) => v ? new Date(v).toISOString() : null
const STATUS_LABEL = { DRAFT: "草稿", PENDING: "待审核", PUBLISHED: "已发布", UNPUBLISHED: "已下架", ENDED: "已结束", ARCHIVED: "已归档" }
const REG_STATUS = { PENDING: "待审核", APPROVED: "已通过", REJECTED: "已驳回", WAITLIST: "候补", CANCELLED: "已取消", CHECKED_IN: "已签到" }
const EXP_STATUS = { PENDING: "待审批", APPROVED: "已通过", REJECTED: "已驳回" }

async function uploadImageFile(file) {
  const fd = new FormData(); fd.append("file", file, (file && file.name) || ("paste-" + Date.now() + "." + ((file && file.type && file.type.split("/")[1]) || "png").split("+")[0]))
  const r = await fetch("/api/b/media/upload", { method: "POST", headers: { Authorization: "Bearer " + readTok(), "X-AC-Admin": "1" }, body: fd })
  const j = await r.json()
  if (j.code !== 0) throw new Error(j.message || "图片上传失败")
  return j.data.url
}
function triggerPickImage(cb) {
  const inp = document.createElement("input"); inp.type = "file"; inp.accept = "image/*"
  inp.onchange = async () => { if (!inp.files || !inp.files[0]) return; try { cb(await uploadImageFile(inp.files[0])) } catch (err) { alert(err.message) } }
  inp.click()
}

const tdService = new TurndownService({ headingStyle: "atx", hr: "---", bulletListMarker: "-", codeBlockStyle: "fenced", emDelimiter: "*" })
const WE_TOOLBAR_KEYS = [
  "headerSelect", "|", "fontSize", "fontFamily", "|", "color", "bgColor", "|",
  "bold", "italic", "underline", "through", "|",
  "justifyLeft", "justifyCenter", "justifyRight", "|",
  "bulletedList", "numberedList", "lineHeight", "blockquote", "|",
  "insertLink", "uploadImage", "insertImage", "insertTable", "divider", "|",
  "clearStyle", "undo", "redo", "fullScreen",
]
const DOC_HOST_LIST = ["yuque.com", "feishu.cn", "larksuite.com", "kdocs.cn", "wps.cn", "wps.com", "docs.qq.com", "shimo.im", "notion.so", "notion.site", "docs.google.com", "dingtalk.com"]
function docPlatformName(u) {
  try { const h = new URL(u).hostname.toLowerCase()
    if (h.endsWith("yuque.com")) return "语雀"
    if (h.endsWith("feishu.cn") || h.endsWith("larksuite.com")) return "飞书"
    if (h.endsWith("kdocs.cn") || h.endsWith("wps.cn") || h.endsWith("wps.com")) return "WPS 文档"
    if (h.endsWith("docs.qq.com")) return "腾讯文档"
    if (h.endsWith("shimo.im")) return "石墨文档"
    if (h.endsWith("notion.so") || h.endsWith("notion.site")) return "Notion"
    if (h.endsWith("docs.google.com")) return "Google 文档"
    if (h.endsWith("dingtalk.com")) return "钉钉文档"
    return h || "外部文档"
  } catch (e) { return "外部文档" } }
function isDocPlatformUrl(u) { try { const h = new URL(u).hostname.toLowerCase(); return DOC_HOST_LIST.some((d) => h === d || h.endsWith("." + d)) } catch (e) { return false } }
function mdToHtml(md) { return marked.parse(md || "", { gfm: true, breaks: true }) }
function htmlToMd(html) { try { return tdService.turndown(html || "") } catch (e) { return "" } }
function highlightPhForPreview(html) {
  return String(html || "").replace(/(\{\{[a-zA-Z0-9_]+\}\})/g, '<span style="background-color:#FEF3C7;color:#B45309;border-radius:4px;padding:0 3px;font-weight:700;">$1</span>')
}
function escapeAttrLocal(s) { return String(s == null ? "" : s).replace(/&/g, "&amp;").replace(/"/g, "&quot;").replace(/</g, "&lt;").replace(/>/g, "&gt;") }

const WE_FONT_SIZES = ["12px", "13px", "14px", "15px", "16px", "18px", "19px", "20px", "22px", "24px", "26px", "28px", "30px", "32px", "36px", "40px", "48px"]
const WE_FONT_FAMILIES = ["微软雅黑", "宋体", "黑体", "楷体", "仿宋", "Arial", "Tahoma", "Verdana", "Times New Roman", "Courier New", "Georgia", "Impact"]
const WE_LINE_HEIGHTS = ["1", "1.2", "1.5", "1.8", "2", "2.5", "3"]
function snapSizePx(val) {
  if (!val) return ""
  let px = 0
  const m = String(val).trim().match(/^(\d+(?:\.\d+)?)(px|pt)?$/i)
  if (m) { px = Number(m[1]) * (m[2] && m[2].toLowerCase() === "pt" ? 96 / 72 : 1) } else return ""
  if (!(px > 0)) return ""
  let best = WE_FONT_SIZES[0], bestDiff = 1e9
  for (const s of WE_FONT_SIZES) { const n = parseFloat(s), d = Math.abs(n - px); if (d < bestDiff) { bestDiff = d; best = s } }
  return best
}
function mapFontFamily(val) {
  if (!val) return ""
  const first = String(val).split(",")[0].trim().replace(/^['"]|['"]$/g, "")
  const map = { "microsoft yahei": "微软雅黑", "pingfang sc": "微软雅黑", "simsun": "宋体", "simhei": "黑体", "kaiti": "楷体", "stkaiti": "楷体", "fangsong": "仿宋", "times": "Times New Roman" }
  const k = map[first.toLowerCase()] || first
  return WE_FONT_FAMILIES.includes(k) ? k : (WE_FONT_FAMILIES.includes(first) ? first : "")
}
function normalizeHtmlForWang(html) {
  try {
    const doc = new DOMParser().parseFromString(String(html || ""), "text/html")
    // 1) Block-level text styles (color/font-size/font-family on p/h2 etc. with inline-only content) -> inner span style
    doc.querySelectorAll("p, h1, h2, h3, h4, h5, h6, div, li, blockquote").forEach((el) => {
      const st = el.getAttribute("style") || ""
      if (!st || el.querySelector("p, div, h1, h2, h3, h4, h5, h6, ul, ol, li, table, blockquote, pre, hr")) return
      const keep = [], textProps = []
      for (const part of st.split(";")) {
        const i = part.indexOf(":")
        if (i <= 0) continue
        const k = part.slice(0, i).trim().toLowerCase(), v = part.slice(i + 1).trim()
        if (k === "color" || k === "font-size" || k === "font-family") {
          let nv = v
          if (k === "font-size") nv = snapSizePx(v)
          if (k === "font-family") nv = mapFontFamily(v)
          if (nv) textProps.push(k + ": " + nv)
        } else if (k && v) keep.push(k + ": " + v)
      }
      if (keep.length) el.setAttribute("style", keep.join("; ")); else el.removeAttribute("style")
      if (textProps.length) {
        const span = doc.createElement("span")
        span.setAttribute("style", textProps.join("; "))
        while (el.firstChild) span.appendChild(el.firstChild)
        el.appendChild(span)
      }
    })
    // 2) Inline span font-size / font-family / line-height normalization
    doc.querySelectorAll("[style]").forEach((el) => {
      const st = el.getAttribute("style") || ""
      const out = []
      let hasDecoUnderline = false, hasDecoLine = false
      for (const part of st.split(";")) {
        const i = part.indexOf(":")
        if (i <= 0) continue
        const k = part.slice(0, i).trim().toLowerCase(), v = part.slice(i + 1).trim()
        if (k === "font-size") { const nv = snapSizePx(v); if (nv) out.push("font-size: " + nv) }
        else if (k === "font-family") { const nv = mapFontFamily(v); if (nv) out.push("font-family: " + nv) }
        else if (k === "line-height") { const num = parseFloat(v); const unit = v.includes("%") ? "%" : ""; if (!isNaN(num) && unit !== "%") { let best = WE_LINE_HEIGHTS[0], bd = 1e9; for (const lh of WE_LINE_HEIGHTS) { const d = Math.abs(parseFloat(lh) - num); if (d < bd) { bd = d; best = lh } } out.push("line-height: " + best) } }
        else if (k === "text-decoration" || k === "text-decoration-line") { if (v.indexOf("underline") >= 0) hasDecoUnderline = true; if (v.indexOf("line-through") >= 0) hasDecoLine = true }
        else if (k && v) out.push(k + ": " + v)
      }
      if (out.length) el.setAttribute("style", out.join("; ")); else el.removeAttribute("style")
      if (hasDecoUnderline || hasDecoLine) {
        if (hasDecoUnderline && el.tagName !== "U" && el.tagName !== "A") {
          const u = doc.createElement("u"); while (el.firstChild) u.appendChild(el.firstChild); el.appendChild(u)
        } else if (hasDecoUnderline && el.tagName === "A") {
          // keep link underline naturally
        }
        if (hasDecoLine && el.tagName !== "S") {
          const s = doc.createElement("s"); while (el.firstChild) s.appendChild(el.firstChild); el.appendChild(s)
        }
      }
    })
    return doc.body.innerHTML
  } catch (e) { return html || "" }
}

const RichEditor = {
  props: { modelValue: { type: String, default: "" }, height: { type: Number, default: 320 }, showPreview: { type: Boolean, default: true }, placeholder: { type: String, default: "请输入正文内容…" } },
  emits: ["update:modelValue"],
  setup(props, { emit }) {
    const hasPreview = props.showPreview !== false
    const mode = ref("visual"), previewOn = ref(hasPreview), pvMobile = ref(false)
    const mdText = ref(""), htmlText = ref("")
    const editorEl = ref(null), toolbarEl = ref(null), pasteMsg = ref("")
    const imgUrlOpen = ref(false), imgUrlVal = ref(""), imgUrlErr = ref("")
    const docLinkOpen = ref(false), docUrlVal = ref(""), docTitleVal = ref(""), docLinkErr = ref("")
    let ed = null, initDone = false, lastEmittedHtml = props.modelValue || ""
    const docMetaMap = new Map()

    function cleanOutHtml(html) {
      try {
        const doc = new DOMParser().parseFromString(String(html || ""), "text/html")
        doc.querySelectorAll("a[href]").forEach((a) => {
          const u = a.getAttribute("href") || ""
          const meta = docMetaMap.get(u)
          if (meta || isDocPlatformUrl(u)) {
            const plat = meta ? meta.platform : docPlatformName(u)
            const t = (meta && meta.title) || ((a.textContent || "").replace(/^📄\s*/, "").split("（点击在当前页面查看）")[0].trim()) || (plat + "文档")
            a.classList.add("ext-doc-link")
            a.setAttribute("data-ext-doc", "1")
            a.setAttribute("data-ext-title", t)
            a.setAttribute("data-ext-platform", plat)
            a.setAttribute("target", "_blank")
            a.setAttribute("rel", "noopener noreferrer")
          }
        })
        return doc.body.innerHTML
      } catch (e) { return html || "" }
    }
    function emitHtml(raw) { const h = cleanOutHtml(raw); lastEmittedHtml = h; emit("update:modelValue", h) }

    function onMdInput(ev) {
      mdText.value = ev.target.value
      const h = cleanOutHtml(mdToHtml(mdText.value))
      lastEmittedHtml = h; emit("update:modelValue", h)
    }
    function onHtmlInput(ev) {
      htmlText.value = ev.target.value
      lastEmittedHtml = htmlText.value
      emit("update:modelValue", htmlText.value)
    }
    function switchMode(m) {
      if (m === mode.value) return
      if (mode.value === "visual" && ed) { const cur = cleanOutHtml(ed.getHtml()); lastEmittedHtml = cur; emit("update:modelValue", cur) }
      const baseHtml = props.modelValue || ""
      if (m === "md") mdText.value = htmlToMd(baseHtml)
      else if (m === "html") htmlText.value = baseHtml
      mode.value = m
      if (m === "visual") nextTick(() => { if (ed) { try { ed.setHtml(normalizeHtmlForWang(props.modelValue) || "<p></p>") } catch (e) {} } })
    }

    watch(() => props.modelValue, (val) => {
      const nv = val || ""
      if (nv === lastEmittedHtml) return
      lastEmittedHtml = nv
      if (mode.value === "visual" && ed) { nextTick(() => { if (ed) { try { ed.setHtml(normalizeHtmlForWang(nv) || "<p></p>") } catch (e) {} } }) }
      else if (mode.value === "md") mdText.value = htmlToMd(nv)
      else if (mode.value === "html") htmlText.value = nv
    })

    const previewHtml = computed(() => {
      const raw = mode.value === "md" ? mdToHtml(mdText.value) : mode.value === "html" ? htmlText.value : (props.modelValue || "")
      const clean = DOMPurify.sanitize(highlightPhForPreview(raw), { ADD_ATTR: ["target"], FORBID_TAGS: ["style", "script", "iframe", "form"] })
      return clean || '<p style="color:#9CA3AF;margin:0">实时预览区：输入内容后此处即时显示效果</p>'
    })

    function insertImgUrl() {
      imgUrlErr.value = ""
      const u = String(imgUrlVal.value || "").trim()
      if (!/^https:\/\/[^\s"'<>]+$/i.test(u)) { imgUrlErr.value = "请输入 https:// 开头的图床图片直链（如 https://xxx.com/img.png）"; return }
      if (mode.value === "visual") {
        if (!ed) { imgUrlErr.value = "编辑器尚未就绪，请稍后再试"; return }
        try { ed.focus(); ed.dangerouslyInsertHtml('<img src="' + escapeAttrLocal(u) + '" alt="图片">'); emitHtml(ed.getHtml()) } catch (e) { imgUrlErr.value = "插入失败：" + ((e && e.message) || e); return }
      } else if (mode.value === "md") {
        const next = (mdText.value || "") + (mdText.value && !mdText.value.endsWith("\n") ? "\n\n" : "") + "![图片](" + u + ")"
        onMdInput({ target: { value: next } })
      } else {
        onHtmlInput({ target: { value: (htmlText.value || "") + '<img src="' + escapeAttrLocal(u) + '" alt="图片">' } })
      }
      imgUrlOpen.value = false; imgUrlVal.value = ""
      pasteMsg.value = "✓ 已插入图床图片链接"
      setTimeout(() => { if (pasteMsg.value.indexOf("图床") >= 0) pasteMsg.value = "" }, 3000)
    }
    function insertDocLink() {
      docLinkErr.value = ""
      const u = String(docUrlVal.value || "").trim()
      if (!/^https:\/\/[^\s"'<>]+$/i.test(u)) { docLinkErr.value = "请输入 https:// 开头的文档链接（语雀 / 飞书 / WPS / 腾讯文档 / 石墨 / Notion 等）"; return }
      const plat = docPlatformName(u), t = String(docTitleVal.value || "").trim() || (plat + "文档")
      docMetaMap.set(u, { title: t, platform: plat })
      const aHtml = '<a href="' + escapeAttrLocal(u) + '" target="_blank" rel="noopener noreferrer" class="ext-doc-link" data-ext-doc="1" data-ext-title="' + escapeAttrLocal(t) + '" data-ext-platform="' + escapeAttrLocal(plat) + '">📄 ' + escapeAttrLocal(t) + '（点击在当前页面查看）</a>'
      if (mode.value === "visual") {
        if (!ed) { docLinkErr.value = "编辑器尚未就绪，请稍后再试"; return }
        try { ed.focus(); ed.dangerouslyInsertHtml("<p>" + aHtml + "</p>"); emitHtml(ed.getHtml()) } catch (e) { docLinkErr.value = "插入失败：" + ((e && e.message) || e); return }
      } else if (mode.value === "md") {
        const next = (mdText.value || "") + (mdText.value && !mdText.value.endsWith("\n") ? "\n\n" : "") + "[📄 " + t + "](" + u + ")"
        onMdInput({ target: { value: next } })
      } else {
        onHtmlInput({ target: { value: (htmlText.value || "") + "<p>" + aHtml + "</p>" } })
      }
      docLinkOpen.value = false; docUrlVal.value = ""; docTitleVal.value = ""
      pasteMsg.value = "✓ 已插入「" + plat + "」文档链接（C 端点击将在当前页打开阅读视图）"
      setTimeout(() => { if (pasteMsg.value.indexOf("文档链接") >= 0) pasteMsg.value = "" }, 3500)
    }

    onMounted(() => {
      i18nChangeLanguage("zh-CN")
      ed = createEditor({
        selector: editorEl.value,
        mode: "default",
        html: normalizeHtmlForWang(props.modelValue) || "<p></p>",
        config: {
          placeholder: props.placeholder,
          autoFocus: false,
          scroll: true,
          onChange(editor) { if (!initDone) return; emitHtml(editor.getHtml()) },
          onError() {},
          MENU_CONF: {
            fontSize: { fontSizeList: WE_FONT_SIZES },
            fontFamily: { fontFamilyList: WE_FONT_FAMILIES },
            lineHeight: { lineHeightList: WE_LINE_HEIGHTS },
            uploadImage: {
              base64LimitSize: 0,
              customUpload(file, insertFn) {
                pasteMsg.value = "正在上传图片…"
                uploadImageFile(file).then((url) => {
                  insertFn(url, (file && file.name) || "图片", url)
                  pasteMsg.value = "✓ 图片已上传并插入正文"
                  setTimeout(() => { pasteMsg.value = "" }, 2500)
                }).catch((err) => { pasteMsg.value = "图片上传失败：" + ((err && err.message) || "请重试") })
              },
            },
          },
        },
      })
      createToolbar({ editor: ed, selector: toolbarEl.value, mode: "default", config: { toolbarKeys: WE_TOOLBAR_KEYS } })
      setTimeout(() => { initDone = true }, 0)
    })
    onUnmounted(() => { initDone = false; if (ed) { try { ed.destroy() } catch (e) {} ed = null } })

    return () => {
      const showPv = hasPreview && previewOn.value
      const modeBtn = (label, m, cls) => e("button", { type: "button", class: "capsule re-mode-btn " + (cls || "") + (mode.value === m ? " on" : ""), "data-mode": m, onMousedown: (ev) => ev.preventDefault(), onClick: () => switchMode(m) }, label)
      const bar = e("div", { class: "re-topbar" }, [
        e("div", { class: "re-extra-btns" }, [
          e("button", { type: "button", class: "btn sm line rt-img-url-btn", onMousedown: (ev) => ev.preventDefault(), onClick: () => { imgUrlOpen.value = !imgUrlOpen.value; docLinkOpen.value = false; imgUrlErr.value = "" } }, "图床图片链接"),
          e("button", { type: "button", class: "btn sm line rt-doc-link-btn", onMousedown: (ev) => ev.preventDefault(), onClick: () => { docLinkOpen.value = !docLinkOpen.value; imgUrlOpen.value = false; docLinkErr.value = "" } }, "插入文档链接"),
        ]),
        e("div", { class: "re-mode-group" }, [
          modeBtn("可视化富文本", "visual", "re-mode-visual"),
          modeBtn("Markdown", "md", "re-mode-md"),
          modeBtn("HTML", "html", "re-mode-html"),
          hasPreview ? e("button", { type: "button", class: "btn sm line re-toggle-pv-btn", onClick: () => { previewOn.value = !previewOn.value } }, previewOn.value ? "收起预览" : "展开预览") : null,
        ]),
      ])
      const imgUrlPanel = e("div", { class: "rt-url-panel rt-img-url-panel", style: imgUrlOpen.value ? "" : "display:none" }, [
        e("div", { class: "rt-url-title" }, "插入图床图片链接（外链图片，无需上传，不占本站存储）"),
        e("div", { class: "rt-url-row" }, [
          e("input", { class: "inp rt-img-url-inp", value: imgUrlVal.value, onInput: (ev) => { imgUrlVal.value = ev.target.value; imgUrlErr.value = "" }, placeholder: "粘贴图床图片直链 https://…", onKeydown: (ev) => { if (ev.key === "Enter") { ev.preventDefault(); insertImgUrl() } } }),
          e("button", { type: "button", class: "btn sm rt-img-url-ok", onClick: insertImgUrl }, "插入图片"),
          e("button", { type: "button", class: "btn sm line rt-img-url-cancel", onClick: () => { imgUrlOpen.value = false; imgUrlErr.value = "" } }, "取消"),
        ]),
        imgUrlErr.value ? e("div", { class: "rt-url-err" }, imgUrlErr.value) : null,
      ])
      const docLinkPanel = e("div", { class: "rt-url-panel rt-doc-link-panel", style: docLinkOpen.value ? "" : "display:none" }, [
        e("div", { class: "rt-url-title" }, "插入外部文档链接（语雀 / 飞书 / WPS / 腾讯文档 / 石墨 / Notion 等）—— 读者点击后在当前页面查看内容"),
        e("div", { class: "rt-url-row" }, [
          e("input", { class: "inp rt-doc-url-inp", value: docUrlVal.value, onInput: (ev) => { docUrlVal.value = ev.target.value; docLinkErr.value = "" }, placeholder: "粘贴文档链接 https://…" }),
          e("input", { class: "inp rt-doc-title-inp", style: "max-width:240px", value: docTitleVal.value, onInput: (ev) => { docTitleVal.value = ev.target.value; docLinkErr.value = "" }, placeholder: "链接标题（选填，留空自动识别）" }),
          e("button", { type: "button", class: "btn sm rt-doc-link-ok", onClick: insertDocLink }, "插入文档链接"),
          e("button", { type: "button", class: "btn sm line rt-doc-link-cancel", onClick: () => { docLinkOpen.value = false; docLinkErr.value = "" } }, "取消"),
        ]),
        docLinkErr.value ? e("div", { class: "rt-url-err" }, docLinkErr.value) : null,
      ])
      const tipText = pasteMsg.value || (mode.value === "visual"
        ? "可设正文/标题、字体、字号、颜色、背景色、下划线等；可直接 Ctrl+V 粘贴或拖拽截图自动上传。右侧实时预览当前排版。"
        : mode.value === "md"
          ? "Markdown 实时解析为 HTML 并自动同步（无需点击转换按钮），右侧实时预览；切回「可视化富文本」即可继续可视化编辑。"
          : "直接编辑 HTML 源码，右侧实时预览效果并自动同步到内容。")
      const tip = e("div", { class: "re-tip", style: "font-size:12px;color:" + (pasteMsg.value.indexOf("失败") >= 0 ? "#DC2626" : "#6B7280") + ";margin:6px 0 8px" }, tipText)

      const visualPane = e("div", { class: "re-visual-pane", style: mode.value === "visual" ? "" : "display:none" }, [
        e("div", { ref: toolbarEl, class: "re-we-toolbar" }),
        e("div", { ref: editorEl, class: "re-we-editor", style: { height: (props.height || 320) + "px", overflowY: "hidden" } }),
      ])
      const mdPane = e("textarea", { class: "inp re-src-ta re-md-ta", rows: Math.round((props.height || 320) / 22) + 5, style: { height: ((props.height || 320) + 44) + "px", display: mode.value === "md" ? "block" : "none", fontFamily: "monospace", fontSize: "13px", lineHeight: "1.7" }, value: mdText.value, onInput: onMdInput, placeholder: "输入 Markdown 文本…（支持 # 标题、**粗体**、列表、链接、图片等）" })
      const htmlPane = e("textarea", { class: "inp re-src-ta re-html-ta", rows: Math.round((props.height || 320) / 22) + 5, style: { height: ((props.height || 320) + 44) + "px", display: mode.value === "html" ? "block" : "none", fontFamily: "monospace", fontSize: "13px", lineHeight: "1.7" }, value: htmlText.value, onInput: onHtmlInput, placeholder: "输入 HTML 源码…" })

      const leftCol = e("div", { class: "re-left-col" }, [visualPane, mdPane, htmlPane])
      const children = [leftCol]
      if (showPv) {
        children.push(e("div", { class: "re-preview-col" }, [
          e("div", { class: "re-preview-hd" }, [
            e("span", { class: "re-preview-title" }, "实时预览（已自动同步）"),
            e("div", { style: "display:flex;gap:6px" }, [
              e("button", { type: "button", class: "btn sm line re-pv-desktop" + (!pvMobile.value ? " on" : ""), style: !pvMobile.value ? "background:#EFF6FF;color:#1D4ED8;border-color:#BFDBFE" : "", onClick: () => { pvMobile.value = false } }, "桌面宽度"),
              e("button", { type: "button", class: "btn sm line re-pv-mobile", style: pvMobile.value ? "background:#EFF6FF;color:#1D4ED8;border-color:#BFDBFE" : "", onClick: () => { pvMobile.value = true } }, "手机宽度"),
            ]),
          ]),
          e("div", { class: "re-preview-body-wrap" },
            e("div", { class: "rich-body re-preview-body", style: { maxWidth: pvMobile.value ? "390px" : "100%", margin: "0 auto" }, innerHTML: previewHtml.value })),
        ]))
      }
      const mainRow = e("div", { class: "re-main-row" + (showPv ? " has-pv" : ""), style: { display: "grid", gridTemplateColumns: showPv ? "minmax(0,1fr) minmax(0,1fr)" : "minmax(0,1fr)", gap: "12px", alignItems: "start" } }, children)
      return e("div", { class: "rt-editor-v2" }, [bar, imgUrlPanel, docLinkPanel, tip, mainRow])
    }
  }
}

const REWARD_PRESETS = [
  {
    key: "code_card_blue", withCode: true, name: "蓝紫专属兑换卡", tag: "带 {{code}} · 一人一码",
    desc: "蓝紫高亮大号码框 + 居中标题，简洁大气",
    html: '<p style="text-align: center;"><span style="color: #6D28D9; font-size: 14px;">✦ 恭喜您获得专属奖励 ✦</span></p>'
      + '<h3 style="text-align: center;">您的专属兑换码</h3>'
      + '<p style="text-align: center;"><span style="background-color: #EEF2FF; color: #3730A3; font-size: 28px;"><strong>&nbsp;&nbsp;{{code}}&nbsp;&nbsp;</strong></span></p>'
      + '<hr>'
      + '<p><strong>使用说明：</strong>请复制上方兑换码前往对应页面兑换使用，每个兑换码仅限使用一次。</p>'
      + '<p><span style="color: #6B7280; font-size: 13px;">温馨提示：兑换时请核对账号信息，如有疑问请保留本页面截图并联系活动管理员。</span></p>',
  },
  {
    key: "code_steps_green", withCode: true, name: "三步兑换指引卡", tag: "带 {{code}} · 步骤清晰",
    desc: "蓝色高亮码框 + 1/2/3 步兑换流程，适合新手用户",
    html: '<h3><span style="color: #1D4ED8;">您的专属兑换码已送达</span></h3>'
      + '<p><span style="color: #475569; font-size: 14px;">以下为本账号专属卡密，请妥善保管，切勿分享给他人使用：</span></p>'
      + '<p><span style="background-color: #DBEAFE; color: #1E40AF; font-size: 26px;"><strong>&nbsp;&nbsp;{{code}}&nbsp;&nbsp;</strong></span></p>'
      + '<hr>'
      + '<p><strong><span style="color: #1D4ED8;">第 1 步：</span></strong>复制上方您的专属兑换码。</p>'
      + '<p><strong><span style="color: #1D4ED8;">第 2 步：</span></strong>打开指定的兑换页面并登录您的账号。</p>'
      + '<p><strong><span style="color: #1D4ED8;">第 3 步：</span></strong>粘贴兑换码并提交，稍后刷新即可查看到账。</p>'
      + '<p><span style="color: #6B7280; font-size: 13px;">提示：本码一码一用，请通过官方入口兑换，谨防假冒网站。</span></p>',
  },
  {
    key: "code_dark_gold", withCode: true, name: "琥珀金高级激活码", tag: "带 {{code}} · 质感金调",
    desc: "金棕琥珀高亮码卡，适合会员激活码、稀有卡密",
    html: '<p style="text-align: center;"><span style="color: #B45309; font-size: 13px;"><strong>VIP MEMBER CARD · 专属会员凭证</strong></span></p>'
      + '<h3 style="text-align: center;"><span style="color: #78350F;">会员激活码</span></h3>'
      + '<p style="text-align: center;"><span style="background-color: #FEF3C7; color: #92400E; font-size: 26px;"><strong>&nbsp;&nbsp;{{code}}&nbsp;&nbsp;</strong></span></p>'
      + '<hr>'
      + '<p style="text-align: center;">复制激活码 → 进入会员激活页面 → 粘贴提交完成开通。</p>'
      + '<p><span style="color: #78716C; font-size: 13px;">温馨提示：激活码一经使用不可重复激活，请在有效期内完成激活。</span></p>',
  },
  {
    key: "gift_bundle_blue", withCode: false, name: "福利资料包领取卡", tag: "不带 {{code}} · 链接领取",
    desc: "适合资料包、课程链接、网盘资源统一发放",
    html: '<h3><span style="color: #0369A1;">您的专属福利资料包已送达</span></h3>'
      + '<p>感谢您参与本次活动！为您准备的专属资料与福利已全部整理完成，可按下方说明直接领取。</p>'
      + '<p><span style="background-color: #E0F2FE; color: #075985; font-size: 14px;"><strong>&nbsp;资料包含内容&nbsp;</strong></span></p>'
      + '<ul><li>核心学习资料与精选整理合集</li><li>配套使用指南与实操参考文档</li><li>后续内容更新同步说明</li></ul>'
      + '<p><strong>领取入口：</strong><a href="https://example.com" target="_blank" rel="noopener noreferrer"><u>点击这里立即领取福利资料（管理员可修改链接）</u></a></p>'
      + '<hr>'
      + '<p><span style="color: #64748B; font-size: 13px;">提示：请尽快保存或下载资料，领取过程中遇到问题请联系活动管理员。</span></p>',
  },
  {
    key: "privilege_purple", withCode: false, name: "会员权益开通说明", tag: "不带 {{code}} · 权益说明",
    desc: "适合资格开通、会员体验、名额权益类奖励",
    html: '<p><span style="color: #7C3AED; font-size: 13px;"><strong>专属权益通知</strong></span></p>'
      + '<h3>恭喜您已获得本期专属权益</h3>'
      + '<p><span style="background-color: #F3E8FF; color: #6B21A8; font-size: 14px;">&nbsp;权益类型：无需兑换码 · 按账号直接开通&nbsp;</span></p>'
      + '<ul><li><strong>专属权益资格：</strong>按活动配置直接为您的账号开通</li><li><strong>专属查看权限：</strong>可查看本期专属内容与通道</li><li><strong>优先参与资格：</strong>后续相关活动可优先参与</li></ul>'
      + '<p><strong>开通方式：</strong>管理员将统一为获奖账号开通，预计 24 小时内生效；也可访问 <a href="https://example.com" target="_blank" rel="noopener noreferrer"><u>权益查看入口</u></a> 查询进度。</p>',
  },
  {
    key: "warm_orange_thanks", withCode: false, name: "暖橙通用感谢福利卡", tag: "不带 {{code}} · 通用百搭",
    desc: "通用奖励说明，适合口令、优惠福利与活动回馈",
    html: '<h3><span style="color: #C2410C;">🎁 您的专属奖励已到账</span></h3>'
      + '<p>感谢您的支持与参与！这份小心意已为您备好，请查看下方的奖励说明与使用方式。</p>'
      + '<p><span style="background-color: #FFEDD5; color: #9A3412; font-size: 14px;"><strong>&nbsp;奖励使用说明&nbsp;</strong></span></p>'
      + '<ol><li>奖励有效期以活动规则为准，请在有效期内及时使用。</li><li>使用时请登录参与本次活动的原账号，按活动页面指引操作。</li><li>如需指定入口使用，请访问 <a href="https://example.com" target="_blank" rel="noopener noreferrer"><u>前往使用入口</u></a>（链接可修改）。</li></ol>'
      + '<p><span style="color: #B45309; font-size: 13px;">温馨提示：奖励仅限本人账号使用，如有任何疑问欢迎联系活动管理员协助处理。</span></p>',
  },
]

async function api(path, method = "GET", body = null, extraHeaders = {}) {
  const headers = { ...extraHeaders }
  if (method !== "GET") headers["X-AC-Admin"] = "1"
  const tok = readTok()
  if (tok) headers["Authorization"] = "Bearer " + tok
  if (body !== null && body !== undefined) headers["Content-Type"] = "application/json"
  try {
    const r = await fetch(path, { method, headers, body: body !== null && body !== undefined ? JSON.stringify(body) : undefined })
    let j = {}; try { j = await r.json() } catch (x) { j = { code: -1, message: "HTTP " + r.status } }
    return { status: r.status, json: j }
  } catch (x) { return { status: 0, json: { code: -1, message: "网络连接失败，请稍后重试" } } }
}
const MENU_ICONS = {
  dashboard: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/></svg>',
  activities: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="16" rx="2.5"/><path d="M8 3v4M16 3v4M3 10h18"/><path d="M8 14h3M8 17h6"/></svg>',
  registrations: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="4" width="14" height="17" rx="2.5"/><path d="M9 4V3h6v1M8.5 10h7M8.5 14h7M8.5 18h4"/></svg>',
  formDesign: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h6"/><path d="M8 8h6M8 12h4"/><path d="M16.5 13.5l4 4-3 3-4-4v-3h3z"/></svg>',
  vouchers: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="14" rx="2.5"/><path d="M8 12.5l2.6 2.6L16 9.5"/></svg>',
  docs: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H20v16.5A1.5 1.5 0 0 1 18.5 21H6.5A2.5 2.5 0 0 1 4 18.5z"/><path d="M4 18.5A2.5 2.5 0 0 1 6.5 16H20M8 7h8M8 11h5"/></svg>',
  users: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="9" cy="8" r="3.2"/><path d="M3.5 20c.6-3.2 2.8-5 5.5-5s4.9 1.8 5.5 5"/><path d="M16 5.5a3 3 0 0 1 0 5.6M17.5 15.2c1.7.7 2.8 2.2 3.2 4.3"/></svg>',
  siteInfo: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c2.7 2.6 4 5.6 4 9s-1.3 6.4-4 9c-2.7-2.6-4-5.6-4-9s1.3-6.4 4-9z"/></svg>',
  authConfig: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l7 3v5c0 4.6-2.7 8.2-7 10-4.3-1.8-7-5.4-7-10V6z"/><path d="M9.2 12.2l2 2 3.6-4"/></svg>',
  msgSettings: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="14" rx="2.5"/><path d="M4 7l8 6 8-6"/></svg>',
  policies: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z"/><path d="M9 8h6M9 12h6M9 16h4"/></svg>',
  exports: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v11M8 10l4 4 4-4"/><path d="M4 15v4a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-4"/></svg>',
  oss: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M7 18h10a4 4 0 0 0 .6-7.95A5.5 5.5 0 0 0 7 10.2 4 4 0 0 0 7 18z"/></svg>',
  audit: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.2 2"/></svg>',
  rewards: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="8" width="18" height="4" rx="1"/><path d="M5 12v8a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-8M12 8v13"/><path d="M12 8c-1.5-3.5-4-4.5-5.2-3.3C5.6 6 7.2 8 12 8zM12 8c1.5-3.5 4-4.5 5.2-3.3C18.4 6 16.8 8 12 8z"/></svg>',
  notices: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 3L10.5 13.5M21 3l-6.5 18-4-8-8-4z"/></svg>',
}
const MENU_GROUPS = [
  { label: "概览", items: [{ key: "dashboard", label: "工作台概览" }] },
  { label: "活动运营", items: [{ key: "activities", label: "活动管理" }, { key: "registrations", label: "报名管理" }, { key: "formDesign", label: "表单库管理" }, { key: "vouchers", label: "活动凭证审核" }, { key: "rewards", label: "活动奖励发放" }, { key: "docs", label: "专属文档库" }, { key: "notices", label: "通知发送" }] },
  { label: "用户与站点", items: [{ key: "users", label: "用户与站点" }] },
  { label: "系统设置", items: [{ key: "siteInfo", label: "网站信息" }, { key: "authConfig", label: "登录态设置" }, { key: "msgSettings", label: "消息与验证" }, { key: "policies", label: "协议政策管理" }, { key: "oss", label: "存储与 OSS" }] },
  { label: "数据与安全", items: [{ key: "exports", label: "导出与审批" }, { key: "audit", label: "审计日志" }] },
]
const ACT_STATUS_LABEL = { DRAFT: "草稿", PENDING: "待审核", PUBLISHED: "已发布", UNPUBLISHED: "已下线", ENDED: "已结束", ARCHIVED: "已归档" }
function actStatusLabel(st, deleted) { return deleted ? "已删除" : (ACT_STATUS_LABEL[st] || st || "未知状态") }
function isFullActiveAct(a) {
  if (!a || a.status !== "PUBLISHED" || Number(a.deleted || 0) === 1) return false
  const total = Number(a.quota_total || 0), used = Number(a.quota_used || 0)
  const full = total <= 0 || used >= total
  if (!full) return false
  const end = actEndMs(a)
  return end <= 0 || Date.now() < end
}
function parseBoundActs(f) { try { const v = f && f.bound_acts; const a = typeof v === "string" ? JSON.parse(v) : v; return Array.isArray(a) ? a : [] } catch (e) { return [] } }
const FIELD_PRESETS = [
  { type: "text", label: "单行文本", icon: "T" }, { type: "textarea", label: "多行文本", icon: "¶" },
  { type: "number", label: "数字", icon: "#" }, { type: "radio", label: "单选框", icon: "◉" },
  { type: "select", label: "下拉选择", icon: "▾" }, { type: "date", label: "日期", icon: "日" },
  { type: "time", label: "时间", icon: "时" }, { type: "text", label: "姓名(敏感)", icon: "名", presetLabel: "姓名", level: "SENSITIVE" },
  { type: "phone", label: "手机号(敏感)", icon: "机", presetLabel: "联系手机号", level: "SENSITIVE" },
  { type: "idcard", label: "身份证(高敏)", icon: "证", presetLabel: "身份证号", level: "TOP" },
  { type: "image", label: "图片材料", icon: "图", presetLabel: "图片凭证", level: "SENSITIVE" },
  { type: "video", label: "视频材料", icon: "影", presetLabel: "视频凭证", level: "SENSITIVE" },
  { type: "file", label: "附件材料", icon: "附", presetLabel: "附件材料", level: "SENSITIVE" },
]
function newField(preset, idx) {
  const type = preset.type
  const label = preset.presetLabel || preset.label
  let key = preset.presetLabel === "姓名" ? "name" : type + "_" + (idx + 1)
  const baseKey = key; let k = 2
  while (false) break
  const f = { key: key + "_" + Math.random().toString(36).slice(2, 5), label: label, type: type, required: type === "phone" || preset.presetLabel === "姓名", placeholder: "", sensitiveLevel: preset.level || ((type === "phone" || type === "idcard") ? "SENSITIVE" : "GENERAL") }
  if (type === "phone") f.key = "phone" + (idx > 0 ? "_" + Math.random().toString(36).slice(2,4) : "")
  if (type === "radio" || type === "select") f.options = ["选项一", "选项二"]
  if (type === "image") { f.maxCount = 1; f.minCount = 0; f.acceptExts = ["jpg", "jpeg", "png", "webp", "gif"]; f.maxSizeMB = 10 }
  if (type === "video") { f.maxCount = 1; f.minCount = 0; f.acceptExts = ["mp4", "mov"]; f.maxSizeMB = 20 }
  if (type === "file") { f.maxCount = 1; f.minCount = 0; f.acceptExts = ["pdf", "doc", "docx", "xls", "xlsx", "zip"]; f.maxSizeMB = 10 }
  if (type === "site_uid") {
    f.siteId = String(preset.siteId || ""); f.siteName = preset.siteName || ""
    f.key = "site_uid_" + f.siteId.slice(-6) + "_" + Math.random().toString(36).slice(2, 5)
    f.sensitiveLevel = "GENERAL"
    f.placeholder = "自动带入账号绑定的" + (f.siteName || "站点") + "用户ID，可手动修改"
  }
  return f
}
const MEDIA_EXT_POOLS = {
  image: ["jpg", "jpeg", "png", "webp", "gif", "bmp"],
  video: ["mp4", "mov", "m4v", "webm"],
  file: ["pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "zip", "rar", "txt"],
}
function mediaExtsOf(f) {
  if (Array.isArray(f.acceptExts) && f.acceptExts.length) return f.acceptExts
  return (MEDIA_EXT_POOLS[f.type] || [])
}
function fieldInputPreview(f) {
  const p = { class: "inp", disabled: true, placeholder: f.placeholder || ("请输入" + f.label) }
  if (f.type === "site_uid") return e("input", { class: "inp", disabled: true, placeholder: "自动带入账号绑定的「" + (f.siteName || "对应站点") + "」用户ID（可手动修改）" })
  if (f.type === "image" || f.type === "video" || f.type === "file") { const mx = f.maxCount || 1, mb = f.maxSizeMB || (f.type === "video" ? 20 : 10), exts = mediaExtsOf(f); return e("div", { class: "upload-box", style: "padding:12px;font-size:12px;color:#5A5F6B;line-height:1.6" }, ["用户在此上传" + f.label, e("div", { style: "color:#8A90A0" }, "最多 " + mx + " 个 · 单个≤" + mb + "MB · " + exts.join("/"))]) }
  if (f.type === "textarea") return e("textarea", { class: "inp", rows: 2, disabled: true, placeholder: "多行文本输入…" })
  if (f.type === "select") return e("select", { class: "inp", disabled: true }, (f.options || []).map((o) => e("option", {}, o)))
  if (f.type === "radio") return e("div", { style: "display:flex;gap:10px;flex-wrap:wrap" }, (f.options || []).map((o) => e("span", { class: "tag", style: "padding:5px 12px;background:#fff;border:1px solid #ddd" }, "◯ " + o)))
  return e("input", { class: "inp", type: f.type === "number" ? "number" : f.type === "date" ? "date" : f.type === "time" ? "time" : "text", disabled: true, placeholder: p.placeholder })
}
const FormDesigner = {
  props: ["targetId", "mode", "backLabel", "categories"], emits: ["saved", "toast", "back"],
  setup(props, { emit }) {
    const fields = ref([]), selected = ref(0), previewMode = ref(false), saving = ref(false), loading = ref(false), msg = ref(""), categoryId = ref("")
    const formName = ref(""), usedCount = ref(0), formVersion = ref(1), loadedFor = ref(null), mobileTab = ref("canvas")
    const siteList = ref([]), boundActs = ref([])
    async function loadFieldSites() { try { const r = await api("/api/b/sites", "GET"); if (r.json && r.json.code === 0) siteList.value = r.json.data || [] } catch (e) {} }
    async function load() {
      if (props.mode === "regform") {
        loading.value = true; msg.value = ""
        try {
          const rr = await api("/api/b/user-reg-form", "GET")
          if (rr.json && rr.json.code === 0) {
            const d = rr.json.data || {}
            formName.value = "用户注册附加字段（手机号/邮箱/密码/站点绑定为系统内置项）"
            formVersion.value = d.version || 1; usedCount.value = 0
            const s = typeof d.schema === "string" ? JSON.parse(d.schema) : d.schema
            fields.value = ((s && s.fields) || []).map((f) => ({ ...f }))
            selected.value = fields.value.length ? 0 : -1
          } else msg.value = (rr.json && rr.json.message) || "注册表单加载失败"
        } catch (x) { msg.value = "注册表单加载异常" } finally { loading.value = false }
        return }
      if (!props.targetId) return
      loading.value = true; msg.value = ""
      try {
        const r = await api("/api/b/form-lib/" + props.targetId, "GET")
        if (r.json && r.json.code === 0 && r.json.data) {
          const d = r.json.data
          formName.value = d.name || ""
          categoryId.value = d.category_id ? String(d.category_id) : ""
          usedCount.value = Number(d.used_count || 0)
          boundActs.value = parseBoundActs(d)
          formVersion.value = d.version || 1
          const s = typeof d.schema === "string" ? JSON.parse(d.schema) : d.schema
          fields.value = ((s && s.fields) || []).map((f) => ({ ...f }))
          selected.value = fields.value.length ? 0 : -1
          loadedFor.value = String(props.targetId)
        } else msg.value = (r.json && r.json.message) || "表单加载失败"
      } catch (x) { msg.value = "表单加载异常" } finally { loading.value = false }
    }
    function resetBase() {
      fields.value.splice(0, fields.value.length,
        { key: "name", label: "真实姓名", type: "text", sensitiveLevel: "SENSITIVE", required: true },
        { key: "phone", label: "联系手机号", type: "phone", sensitiveLevel: "SENSITIVE", required: true })
      selected.value = 0 }
    function addByPreset(p, dropIndex) {
      const f = newField(p, fields.value.length)
      if (p.presetLabel === "姓名" || p.presetLabel === "真实姓名") f.key = "name"
      if (p.type === "phone") f.key = "phone"
      if (p.type === "idcard") f.key = "idcard"
      if (fields.value.some((x) => x.key === f.key)) f.key = f.key + "_" + Math.floor(Math.random()*90+10)
      const at = dropIndex === undefined ? fields.value.length : dropIndex
      fields.value.splice(at, 0, f); selected.value = at; mobileTab.value = "canvas"
    }
    function move(from, to) {
      if (to < 0 || to >= fields.value.length || from === to) return
      const item = fields.value.splice(from, 1)[0]; fields.value.splice(to, 0, item); selected.value = to
    }
    function dup(i) { const c = JSON.parse(JSON.stringify(fields.value[i])); c.key = (c.key + "_cp").slice(0, 24) + Math.floor(Math.random()*100); fields.value.splice(i + 1, 0, c); selected.value = i + 1 }
    function del(i) { fields.value.splice(i, 1); selected.value = Math.min(fields.value.length - 1, i - 1) }
    async function save() {
      if (props.mode === "regform") {
        saving.value = true; msg.value = ""
        const r2 = await api("/api/b/user-reg-form", "PUT", { schema: JSON.stringify({ fields: fields.value }) })
        saving.value = false
        if (r2.json && r2.json.code === 0) { formVersion.value = r2.json.data.version; emit("toast", "用户注册表单已保存并立即生效"); emit("saved") }
        else msg.value = (r2.json && r2.json.message) || "保存失败"
        return }
      if (!props.targetId) { msg.value = "请先选择表单"; return }
      if (!formName.value.trim()) { msg.value = "请填写表单名称"; return }
      if (!fields.value.length) { msg.value = "请至少添加一个表单字段"; return }
      saving.value = true; msg.value = ""
      const body = { name: formName.value.trim(), schema: JSON.stringify({ fields: fields.value }), categoryId: categoryId.value || null }
      const r = await api("/api/b/form-lib/" + props.targetId, "PUT", body)
      saving.value = false
      if (r.json && r.json.code === 0) {
        formVersion.value = r.json.data.version
        emit("toast", "表单已保存（v" + r.json.data.version + "），" + usedCount.value + " 个绑定活动已全部同步生效")
        emit("saved")
      } else msg.value = (r.json && r.json.message) || "保存失败"
    }
    watch(() => props.targetId, () => { if (props.targetId && String(props.targetId) !== loadedFor.value) load() })
    onMounted(() => { load(); loadFieldSites() })
    const dragFieldIndex = ref(null), dragOverIdx = ref(-1)
    return { fields, selected, previewMode, saving, loading, msg, formName, categoryId, usedCount, formVersion, mobileTab, load, resetBase, addByPreset, move, dup, del, save, dragFieldIndex, dragOverIdx, siteList, boundActs }
  },
  render() {
    const vm = this, sel = vm.fields[vm.selected]
    const input = (attrs) => e("input", { class: "inp", ...attrs })
    const isReg = vm.$props.mode === "regform"
    const head = e("div", { class: "panel" },
      e("div", { class: "fd-head-row" },
        !isReg ? e("button", { class: "btn line sm fd-back-btn", onClick: () => vm.$emit("back") }, vm.$props.backLabel || "← 返回表单库") : null,
        isReg ? e("b", { style: "font-size:15px" }, vm.formName) : e("input", { class: "inp fname-inp", value: vm.formName, onInput: (ev) => vm.formName = ev.target.value, placeholder: "表单名称" }),
        e("span", { class: "tag lock" }, isReg ? "注册附加字段 · v" + vm.formVersion : "已被 " + vm.usedCount + " 个活动绑定 · v" + vm.formVersion)),
      e("p", { class: "fd-sub" }, "修改保存后，所有绑定此表单的活动将立即同步使用最新字段（1 个表单可被多个活动共享）。"),
      !isReg ? e("p", { class: "fd-bound-acts", style: "font-size:12.5px;color:#5A5F6B;margin:2px 0 0;line-height:1.7" }, (vm.boundActs && vm.boundActs.length) ? ("关联活动：" + vm.boundActs.map((a) => a.title + "（" + actStatusLabel(a.status, a.deleted) + "）").join("、")) : "关联活动：暂未被任何活动绑定") : null,
      vm.msg ? e("div", { class: "err-msg" }, vm.msg) : null,
      !isReg ? e("div", { style: "display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-top:8px" }, [
        e("span", { style: "font-size:12.5px;color:#6B7280" }, "表单分类："),
        e("select", { class: "inp fd-cat-sel", style: "width:220px;max-width:100%;padding:7px 10px", value: vm.categoryId || "", onChange: (ev) => vm.categoryId = ev.target.value }, (() => {
          const out = [e("option", { value: "" }, "未分类")]
          const list = vm.$props.categories || []
          const walk = (pid, prefix) => { list.filter((c) => String(c.parentId || "") === String(pid || "")).sort((a, b) => Number(a.sort || 0) - Number(b.sort || 0)).forEach((c) => { out.push(e("option", { value: String(c.id), key: c.id }, prefix + c.name)); walk(c.id, prefix + "　└ ") }) }
          walk(null, ""); return out })()),
      ]) : null,
      e("div", { class: "capsules", style: "margin-top:10px" },
        e("button", { class: "capsule", onClick: vm.resetBase }, "恢复基础模板"),
        e("button", { class: "capsule blue" + (vm.previewMode ? " on" : ""), onClick: () => vm.previewMode = !vm.previewMode }, vm.previewMode ? "返回画布" : "预览表单"),
        e("button", { class: "capsule blue m-only-capsule", onClick: () => vm.mobileTab = "props" }, "当前字段属性"),
        e("button", { class: "btn", disabled: vm.saving, onClick: vm.save }, vm.saving ? "保存中…" : (isReg ? "保存注册表单" : "保存表单（同步全部绑定活动）"))))
    if (vm.previewMode) return e("div", {}, head, e("div", { class: "panel", style: "max-width:720px;margin:0 auto" },
      e("h3", { style: "margin-top:0" }, vm.formName + " · 实时预览"),
      vm.fields.map((f) => e("div", { class: "fld" },
        e("label", { class: "lbl", style: "margin-top:0" }, f.label, f.required ? " *" : ""), fieldInputPreview(f)))))
    const sitePresets = !isReg ? (vm.siteList || []).filter((x) => Number(x.status || 1) === 1).map((x) => ({ type: "site_uid", label: String(x.name || "站点").replace(/\s+/g, "") + "用户ID（自动带入）", presetLabel: String(x.name || "站点").replace(/\s+/g, "") + "用户ID", icon: "ID", siteId: String(x.id), siteName: x.name || "站点" })) : []
    const paletteItems = FIELD_PRESETS.concat(sitePresets)
    const paletteInner = e("div", { class: "panel", style: "padding:16px" },
      e("div", { style: "font-weight:600;margin-bottom:10px;font-size:13px" }, "字段组件库（点击或拖入）"),
      paletteItems.map((p) => e("div", { class: "palette-item" + (p.type === "site_uid" ? " site-uid-preset" : ""), draggable: "true", "data-site-id": p.siteId || "",
        onDragstart: (ev) => { ev.dataTransfer.setData("text/preset", JSON.stringify(p)); ev.dataTransfer.effectAllowed = "copy" },
        onClick: () => vm.addByPreset(p) }, e("span", {}, p.label), e("b", { style: "color:#8A90A0" }, "+"))))
    const palette = e("div", { class: "d-wrap" + (vm.mobileTab !== "palette" ? " m-hide" : "") }, paletteInner)
    const canvas = e("div", { class: "d-wrap" + (vm.mobileTab !== "canvas" ? " m-hide" : "") },
      e("div", { class: "canvas-box" + (vm.dragOverIdx === -2 ? " over" : ""),
        onDragover: (ev) => { ev.preventDefault(); if (vm.dragOverIdx === -1) vm.dragOverIdx = -2 },
        onDragleave: () => { if (vm.dragOverIdx === -2) vm.dragOverIdx = -1 },
        onDrop: (ev) => { ev.preventDefault(); vm.dragOverIdx = -1; const ps = ev.dataTransfer.getData("text/preset");
          if (ps) vm.addByPreset(JSON.parse(ps)); else if (vm.dragFieldIndex !== null && vm.dragFieldIndex !== undefined) vm.move(vm.dragFieldIndex, vm.fields.length) } },
        vm.fields.length === 0 ? e("div", { class: "empty" }, "点击组件胶囊添加字段") : null,
        vm.fields.map((f, i) => e("div", { class: "fcard" + (vm.selected === i ? " sel" : ""), draggable: "true", key: f.key + "_" + i,
          onClick: () => { vm.selected = i },
          onDragstart: (ev) => { vm.dragFieldIndex = i; ev.dataTransfer.effectAllowed = "move" },
          onDragover: (ev) => { ev.preventDefault(); ev.stopPropagation() },
          onDrop: (ev) => { ev.preventDefault(); ev.stopPropagation(); const ps = ev.dataTransfer.getData("text/preset");
            if (ps) vm.addByPreset(JSON.parse(ps), i); else if (vm.dragFieldIndex !== null && vm.dragFieldIndex !== undefined) vm.move(vm.dragFieldIndex, i); vm.dragFieldIndex = null } },
          e("div", { class: "fcard-top" },
            e("div", { class: "fcard-title" }, e("span", { style: "color:#8A90A0;margin-right:6px" }, "⠿"), f.label, f.required ? e("span", { style: "color:#DC2626" }, "*") : null,
            e("div", { class: "ops", onClick: (ev) => ev.stopPropagation() },
              e("button", { class: "btn sm line", onClick: () => vm.move(i, i - 1) }, "↑"),
              e("button", { class: "btn sm line", onClick: () => vm.move(i, i + 1) }, "↓"),
              e("button", { class: "btn sm line", onClick: () => { vm.selected = i; vm.mobileTab = "props" } }, "属性"),
              e("button", { class: "btn sm line", onClick: () => vm.dup(i) }, "复制"),
              e("button", { class: "btn sm danger", onClick: () => vm.del(i) }, "删"))),
          e("div", { class: "fcard-meta" }, e("span", { class: "tag" }, f.type), e("span", { class: "mono" }, "key: " + f.key),
            f.sensitiveLevel && f.sensitiveLevel !== "GENERAL" ? e("span", { class: "tag lock" }, "🔒 加密") : e("span", { class: "tag" }, "普通")))))))
    let propsInner
    if (sel) {
      const setF = (k, v) => { vm.fields[vm.selected][k] = v }
      const lockedLevel = sel.type === "phone" || sel.type === "idcard" || sel.key === "name" || sel.type === "image" || sel.type === "video" || sel.type === "file"
      propsInner = e("div", { class: "panel", style: "padding:18px" },
        e("div", { style: "display:flex;justify-content:space-between;align-items:center;margin-bottom:10px" },
          e("b", {}, "字段属性"), e("button", { class: "btn sm line m-only-btn", onClick: () => vm.mobileTab = "canvas" }, "← 返回画布")),
        e("label", { class: "lbl" }, "显示标题"), input({ value: sel.label, onInput: (ev) => setF("label", ev.target.value) }),
        e("label", { class: "lbl" }, "字段标识 key"), input({ class: "inp mono", value: sel.key, onInput: (ev) => setF("key", ev.target.value.replace(/[^a-z0-9_]/g, "")) }),
        e("label", { class: "lbl" }, "输入提示"), input({ value: sel.placeholder || "", onInput: (ev) => setF("placeholder", ev.target.value) }),
        e("label", { class: "req-check" }, e("input", { type: "checkbox", checked: !!sel.required, onChange: (ev) => setF("required", ev.target.checked) }), "必填项"),
        (sel.type === "image" || sel.type === "video" || sel.type === "file") ? (() => {
          const pool = MEDIA_EXT_POOLS[sel.type] || []
          const cur = mediaExtsOf(sel)
          const setExts = (arr) => { vm.fields[vm.selected].acceptExts = arr }
          const toggleExt = (ex) => { setExts(cur.includes(ex) ? cur.filter((x) => x !== ex) : cur.concat([ex])) }
          const custom = cur.filter((x) => !pool.includes(x))
          return e("div", { class: "media-rule-box", style: "background:#F8FAFF;border:1px solid rgba(47,91,234,.14);border-radius:10px;padding:10px;margin:8px 0" }, [
            e("label", { class: "lbl", style: "margin-top:0" }, "最多上传数量（1-9）"),
            e("input", { type: "number", min: 1, max: 9, class: "inp media-maxcount-inp", style: "margin-bottom:6px", value: sel.maxCount || 1, onInput: (ev) => vm.fields[vm.selected].maxCount = Math.max(1, Math.min(9, Number(ev.target.value) || 1)) }),
            e("label", { class: "lbl" }, "最少上传数量（0-9，0 表示不限制下限）"),
            e("input", { type: "number", min: 0, max: 9, class: "inp media-mincount-inp", style: "margin-bottom:6px", value: sel.minCount || 0, onInput: (ev) => vm.fields[vm.selected].minCount = Math.max(0, Math.min(9, Number(ev.target.value) || 0)) }),
            e("label", { class: "lbl" }, "单个文件大小上限（MB，1-20）"),
            e("input", { type: "number", min: 1, max: 20, class: "inp media-maxsize-inp", style: "margin-bottom:6px", value: sel.maxSizeMB || (sel.type === "video" ? 20 : 10), onInput: (ev) => vm.fields[vm.selected].maxSizeMB = Math.max(1, Math.min(20, Number(ev.target.value) || 1)) }),
            e("label", { class: "lbl" }, "允许的文件后缀（多选，至少选 1 个）"),
            e("div", { class: "media-ext-chips", style: "display:flex;flex-wrap:wrap;gap:6px;margin-bottom:6px" }, pool.map((ex) => e("button", { type: "button", class: "capsule media-ext-chip" + (cur.includes(ex) ? " on" : ""), key: ex, onClick: () => toggleExt(ex) }, "." + ex))),
            e("input", { class: "inp media-ext-custom", placeholder: "其他后缀（逗号分隔，不含点，如 heic,7z）", value: custom.join(","), onInput: (ev) => {
              const extra = ev.target.value.split(",").map((x) => x.trim().toLowerCase().replace(/[^a-z0-9]/g, "")).filter(Boolean)
              setExts(pool.filter((x) => cur.includes(x)).concat(extra))
            } }),
            e("div", { style: "font-size:12px;color:#6B7280;margin-top:6px" }, "当前允许：" + (cur.length ? cur.join(" / ") : "（未选择，将使用默认）")),
          ]) })() : null,
        sel.type === "radio" || sel.type === "select" || sel.type === "checkbox" ? e("div", {},
          e("label", { class: "lbl" }, "选项列表（每行一项）"),
          e("textarea", { class: "inp", rows: 4, value: (sel.options || []).join("\n"), onInput: (ev) => setF("options", ev.target.value.split("\n").map((x) => x.trim()).filter(Boolean)) })) : null,
        sel.type === "site_uid" ? e("div", { class: "site-uid-prop", style: "background:#F0F7FF;border:1px solid #D6E4FF;border-radius:10px;padding:10px;margin:8px 0;font-size:12.5px;color:#1E40AF;line-height:1.7" }, [
          e("b", {}, "站点用户ID专用字段"), e("div", {}, "站点：" + (sel.siteName || sel.siteId || "—")),
          e("div", {}, "C 端会自动识别当前登录用户在该站点绑定的用户ID 并填入，用户可手动修改后提交。"),
        ]) : null,
        e("label", { class: "lbl" }, "数据敏感级"),
        lockedLevel ? e("div", { class: "tag lock", style: "display:block;padding:8px 10px" }, "🔒 敏感信息，强制 SM4 加密存储") :
          e("select", { class: "inp", value: sel.sensitiveLevel || "GENERAL", onChange: (ev) => setF("sensitiveLevel", ev.target.value) }, e("option", { value: "GENERAL" }, "普通信息"), e("option", { value: "SENSITIVE" }, "敏感信息（SM4 加密）")))
    } else propsInner = e("div", { class: "panel", style: "padding:18px;color:#8A90A0;font-size:13px" }, "点击画布中的字段卡片配置属性。")
    const propsPanel = e("div", { class: "d-wrap" + (vm.mobileTab !== "props" ? " m-hide" : "") }, propsInner)
    const mTabs = e("div", { class: "m-designer-tabs" },
      [["palette", "组件库"], ["canvas", "画布(" + vm.fields.length + ")"], ["props", "属性"]].map(([k, l]) =>
        e("button", { class: "capsule" + (vm.mobileTab === k ? " on" : ""), onClick: () => vm.mobileTab = k }, l)))
    return e("div", {}, head, mTabs, e("div", { class: "designer" }, palette, canvas, propsPanel))
  }
}
const App = {
  setup() {
    const authed = ref(false), step = ref("login"), token = ref(readTok()), bootChecking = ref(!!readTok())
    const username = ref(""), password = ref(""), otp = ref(""), challenge = ref("")
    const oldPw = ref(""), newPw = ref(""), mustChange = ref(false), mustEnroll = ref(false)
    const mfaSecret = ref(""), mfaUri = ref(""), qrSvg = ref(""), needChangeAfterEnroll = ref(false)
    const busy = ref(false), authMsg = ref(""), me = reactive({ userId: "", role: "" })
    const menu = ref("dashboard"), toastMsg = ref(""), modal = ref(null), modalData = ref(null), autoRefreshAt = ref(""), autoRefreshRemain = ref(30)
    const siteInfo = reactive({ siteName: "活动中心", logoUrl: "", tagline: "发现值得参与的活动", footerText: "" })
    const siteForm = reactive({ siteName: "活动中心", logoUrl: "", tagline: "发现值得参与的活动", footerText: "" })
    const siteSaving = ref("")
    const menuCollapsed = ref((() => { try { return JSON.parse(localStorage.getItem("acMenuCollapsed") || "{}") || {} } catch (e) { return {} } })())
    function toggleMenuGroup(label) { const cur = Object.assign({}, menuCollapsed.value); cur[label] = !cur[label]; menuCollapsed.value = cur; try { localStorage.setItem("acMenuCollapsed", JSON.stringify(cur)) } catch (e) {} }
    function applySiteInfo(d) {
      if (!d) return
      siteInfo.siteName = d.siteName || "活动中心"; siteInfo.logoUrl = d.logoUrl || ""; siteInfo.tagline = d.tagline || ""; siteInfo.footerText = d.footerText || ""
      siteForm.siteName = siteInfo.siteName; siteForm.logoUrl = siteInfo.logoUrl; siteForm.tagline = siteInfo.tagline; siteForm.footerText = siteInfo.footerText
      try { document.title = siteInfo.siteName + " 管理后台" } catch (e) {} }
    async function loadSiteInfo() { try { const r = await api("/api/c/site-info", "GET"); if (r.json && r.json.code === 0 && r.json.data) applySiteInfo(r.json.data) } catch (e) {} }
    async function saveSiteInfo() {
      siteSaving.value = "1"
      const r = await api("/api/b/site-info", "PUT", { siteName: siteForm.siteName, logoUrl: siteForm.logoUrl, tagline: siteForm.tagline, footerText: siteForm.footerText })
      siteSaving.value = ""
      if (r.json.code === 0) { applySiteInfo(r.json.data); toast("网站信息已保存，全站立即生效") }
      else toast(r.json.message || "保存失败") }
    function uploadSiteLogo() { triggerPickImage((url) => { siteForm.logoUrl = url }) }
    let toastTimer = null
    function toast(t) { toastMsg.value = t; clearTimeout(toastTimer); toastTimer = setTimeout(() => toastMsg.value = "", 3600) }
    async function fetchMe(retryLeft = 2) {
      const r = await api("/api/b/auth/me", "GET")
      if (r.status === 200 && r.json && r.json.code === 0) {
        me.userId = r.json.data.userId; me.role = r.json.data.role; authed.value = true; bootChecking.value = false
        mustChange.value = !!r.json.data.mustChangePassword; mustEnroll.value = !!r.json.data.mustEnrollMfa
        if (mustChange.value) { step.value = "password"; authed.value = false }
        else if (mustEnroll.value) { await startEnrollFlow(false); authed.value = false }
        else { step.value = "done"; authed.value = true; loadAll() }
      } else if (r.status !== 401 && r.status !== 403 && r.json && r.json.code !== 2001 && retryLeft > 0) {
        setTimeout(() => fetchMe(retryLeft - 1), 1800)
      } else {
        if (r.status === 401 || (r.json && r.json.code === 2001)) { clearTok(); token.value = "" }
        authed.value = false; bootChecking.value = false
      }
    }
    async function doLogin() {
      busy.value = true; authMsg.value = ""
      const r = await api("/api/b/auth/login", "POST", { username: username.value, password: password.value })
      busy.value = false; const d = r.json.data || {}
      if (r.json.code !== 0) { authMsg.value = r.json.message || "登录失败"; return }
      if (d.mfaRequired) { challenge.value = d.challenge; step.value = "mfa" }
      else { token.value = d.token; saveTok(token.value); password.value = ""; await routeAfterAuth(d.mustChangePassword, d.mustEnrollMfa) }
    }
    async function routeAfterAuth(mc, me2) {
      const r = await api("/api/b/auth/me", "GET")
      const j = (r.json && r.json.data) || {}
      me.userId = j.userId || ""; me.role = j.role || ""
      if (mc || j.mustChangePassword) step.value = "password"
      else if (me2 || j.mustEnrollMfa) await startEnrollFlow(true)
      else { authed.value = true; step.value = "done"; loadAll() }
    }
    async function doMfa() {
      busy.value = true; authMsg.value = ""
      const r = await api("/api/b/auth/mfa", "POST", { challenge: challenge.value, code: otp.value })
      busy.value = false; const d = r.json.data || {}
      if (r.json.code !== 0) { authMsg.value = r.json.message || "动态码错误"; return }
      token.value = d.token; saveTok(token.value); otp.value = ""
      await routeAfterAuth(d.mustChangePassword, false)
    }
    async function doChangePw() {
      busy.value = true; authMsg.value = ""
      const r = await api("/api/b/auth/password", "POST", { oldPassword: oldPw.value, newPassword: newPw.value })
      busy.value = false
      if (r.json.code !== 0) { authMsg.value = r.json.message || "修改失败"; return }
      token.value = r.json.data.token; saveTok(token.value); oldPw.value = ""; newPw.value = ""
      if (r.json.data.mustEnrollMfa) await startEnrollFlow(true)
      else { authed.value = true; step.value = "done"; loadAll() }
    }
    async function startEnrollFlow(afterPw) {
      needChangeAfterEnroll.value = false
      const r = await api("/api/b/auth/mfa/enroll", "POST")
      if (r.json.code !== 0) { authMsg.value = r.json.message; return }
      mfaSecret.value = r.json.data.totpSecretOnce; mfaUri.value = r.json.data.otpauth
      qrSvg.value = await QRCode.toString(mfaUri.value, { type: "svg", width: 240, margin: 2 })
      step.value = "enroll"
    }
    async function doActivateMfa() {
      busy.value = true; authMsg.value = ""
      const r = await api("/api/b/auth/mfa/activate", "POST", { code: otp.value })
      busy.value = false
      if (r.json.code !== 0) { authMsg.value = r.json.message || "绑定失败"; return }
      token.value = r.json.data.token; saveTok(token.value); otp.value = "";
      if (needChangeAfterEnroll.value) step.value = "password"
      else { authed.value = true; step.value = "done"; loadAll() }
    }
    async function doLogout() {
      await api("/api/b/auth/logout", "POST"); clearTok(); token.value = ""; authed.value = false; step.value = "login"
    }
    // ---------- 业务数据 ----------
    const activities = ref([]), regs = ref([]), regLoading = ref(false), exportsList = ref([]), auditLogs = ref([]), ossCfg = reactive({ provider: "LOCAL", endpoint: "", bucket: "", region: "", publicUrl: "", accessKey: "", secretKey: "", enabled: false, hasSecretKey: false })
    const actFilter = ref("ALL"), actSearch = ref(""), regFilter = ref("ALL"), regActId = ref(""), regShowDeleted = ref(false)
    const editingAct = ref(null), savingAct = ref(""), actMsg = ref("")
    const ossTesting = ref(false), ossTestResult = ref(""), ossTestOk = ref(true)
    const uploadCoverBusy = ref(false), expForm = reactive({ activityId: "", plaintext: false, reason: "" })
    const formLibs = ref([]), editingFormId = ref(""), drawerOpen = ref(false), actCatFilter = ref("ALL"), formActFilter = ref("ALL")
    const bindAct = ref(null), bindFormId = ref(""), categories = ref([]), catNew = ref(""), catParentId = ref("")
    const catModalOpen = ref(false), catScope = ref("ACTIVITY"), docCats = ref([]), formCats = ref([]), formCatFilter = ref("ALL"), docCatFilter = ref("ALL"), docSearch = ref(""), docEditFilterCat = ref("ALL"), docQuickTitle = ref(""), docQuickCat = ref(""), inlineDoc = ref(null), docBindModal = ref(null), docBindActIds = ref([])
    const sites = ref([]), siteEditing = ref(null), cusers = ref([]), docLibs = ref([]), docDraft = ref(null)
    const userTab = ref("list"), vouchers = ref([]), vFilterStatus = ref("ALL"), vFilterAct = ref(""), vShowDeleted = ref(false), editingFormBack = ref("")
    async function loadActivities() { const r = await api("/api/b/activities", "GET"); if (r.json.code === 0) activities.value = r.json.data }
    const fullIgnored = ref((() => { try { return JSON.parse(sessionStorage.getItem("acFullIgnore") || "{}") || {} } catch (e) { return {} } })())
    const quotaModal = ref(null), quotaBusy = ref("")
    const fullVisibleList = computed(() => activities.value.filter((a) => isFullActiveAct(a) && !fullIgnored.value[String(a.id)]))
    function persistFullIgnored() { try { sessionStorage.setItem("acFullIgnore", JSON.stringify(fullIgnored.value)) } catch (e) {} }
    function openQuotaModal(a) { quotaModal.value = { act: a, amount: 10 } }
    function closeQuotaModal() { quotaModal.value = null }
    async function submitQuotaModal() {
      const m = quotaModal.value; if (!m || quotaBusy.value) return
      const n = Number(m.amount)
      if (!Number.isInteger(n) || n < 1 || n > 100000) { toast("请输入 1-100000 的整数名额"); return }
      quotaBusy.value = "1"
      const r = await api("/api/b/activities/" + m.act.id + "/quota", "POST", { addQuota: n })
      quotaBusy.value = ""
      if (r.json.code === 0) {
        const ni = Object.assign({}, fullIgnored.value); delete ni[String(m.act.id)]; fullIgnored.value = ni; persistFullIgnored()
        quotaModal.value = null; await loadActivities()
        toast("已补充 " + n + " 个名额，活动名额已恢复可用")
      } else toast(r.json.message || "补充名额失败") }
    function confirmEndAct(a) {
      if (!confirm("确定将活动「" + a.title + "」提前结束吗？结束后将停止报名并同步到 C 端。")) return
      transitionAct(a, "end") }
    function ignoreFull(a) {
      fullIgnored.value = Object.assign({}, fullIgnored.value, { [String(a.id)]: true }); persistFullIgnored()
      toast("已选择暂不处理：活动将按原结束时间自动结束（可点「恢复已忽略提醒」找回提示）") }
    function restoreFullIgnored() { fullIgnored.value = {}; persistFullIgnored() }
    // ===== 活动奖励发放 =====
    const rewardActivityId = ref(""), rewardSource = ref("REG_APPROVED"), rewardCand = ref([]), rewardGrants = ref([]), rewardSel = ref([]), rewardActMeta = ref(null)
    const rewardTpl = ref(""), rewardCodes = ref(""), rewardBusy = ref(""), rewardMsg = ref(""), rewardShipping = ref(null)
    function rewardEligibleActs() { return (activities.value || []).filter((a) => Number(a.reward_enabled || 0) === 1) }
    async function loadRewardData(opts) {
      const silent = !!(opts && opts.silent === true)
      if (!silent) { rewardShipping.value = null; rewardSel.value = [] }
      if (!rewardActivityId.value) { rewardCand.value = []; rewardGrants.value = []; rewardActMeta.value = null; return }
      try {
        rewardActMeta.value = (activities.value || []).find((x) => String(x.id) === String(rewardActivityId.value)) || null
        const [c, g] = await Promise.all([
          api("/api/b/rewards/candidates?activityId=" + encodeURIComponent(rewardActivityId.value) + "&source=" + encodeURIComponent(rewardSource.value), "GET"),
          api("/api/b/rewards/list?activityId=" + encodeURIComponent(rewardActivityId.value), "GET") ])
        if (c.json.code === 0) {
          rewardCand.value = c.json.data.candidates || []
          rewardActMeta.value = Object.assign({}, rewardActMeta.value || {}, { rewardType: c.json.data.rewardType, rewardName: c.json.data.rewardName })
          if (silent) {
            const meta = rewardActMeta.value || {}
            const avail = new Set(rewardCand.value.filter((x) => !x.granted && (meta.rewardType !== "PHYSICAL" || x.hasShipping)).map((x) => String(x.userId)))
            rewardSel.value = rewardSel.value.filter((id) => avail.has(String(id)))
          }
        } else if (!silent) { rewardCand.value = []; toast(c.json.message || "加载待发放用户失败") }
        if (g.json.code === 0) rewardGrants.value = g.json.data || []
        else if (!silent) rewardGrants.value = []
      } catch (e) { if (!silent) throw e } finally { if (!silent) resetAutoRefreshClock() }
    }
    function toggleRewardUser(uid) { const id = String(uid); rewardSel.value = rewardSel.value.includes(id) ? rewardSel.value.filter((x) => x !== id) : rewardSel.value.concat([id]) }
    function toggleAllRewardUsers() {
      const meta = rewardActMeta.value || {}, avail = rewardCand.value.filter((c) => !c.granted && (meta.rewardType !== "PHYSICAL" || c.hasShipping)).map((c) => String(c.userId))
      rewardSel.value = avail.length && avail.every((id) => rewardSel.value.includes(id)) ? [] : avail
    }
    async function grantRewards() {
      const meta = rewardActMeta.value || {}
      const orderedIds = rewardCand.value.filter((c) => rewardSel.value.includes(String(c.userId))).map((c) => String(c.userId))
      if (!orderedIds.length) { toast("请先勾选要发放的用户"); return }
      if (meta.rewardType === "VIRTUAL" && !String(rewardTpl.value || "").trim()) { toast("请使用富文本填写虚拟奖励内容"); return }
      rewardBusy.value = "1"; rewardMsg.value = ""
      const r = await api("/api/b/rewards/grant", "POST", { activityId: rewardActivityId.value, source: rewardSource.value, userIds: orderedIds, contentTemplate: rewardTpl.value, codesText: rewardCodes.value })
      rewardBusy.value = ""
      if (r.json.code === 0) { rewardMsg.value = r.json.data.message || "发放完成"; toast(rewardMsg.value); rewardCodes.value = ""; await loadRewardData() }
      else toast(r.json.message || "发放失败")
    }
    async function saveRewardTracking(g) {
      const tr = prompt("请输入实物奖励快递单号（保存后将自动发送发货邮件通知）：", g.trackingNo || "")
      if (tr === null) return
      if (!tr.trim()) { toast("请输入快递单号"); return }
      const r = await api("/api/b/rewards/tracking", "POST", { grantId: g.id, trackingNo: tr.trim() })
      toast(r.json.code === 0 ? (r.json.data.message || "已保存") : (r.json.message || "保存失败"))
      if (r.json.code === 0) await loadRewardData()
    }
    async function resendRewardNotice(g) {
      const r = await api("/api/b/rewards/notify", "POST", { grantId: g.id })
      toast(r.json.code === 0 ? (r.json.data.message || "奖励通知已重新发送") : (r.json.message || "重发失败"))
      if (r.json.code === 0) await loadRewardData()
    }
    async function revealRewardShipping() {
      if (!rewardSel.value.length) { toast("请先勾选要查看收件信息的用户"); return }
      const r = await api("/api/b/rewards/shipping", "POST", { activityId: rewardActivityId.value, userIds: rewardSel.value })
      if (r.json.code === 0) rewardShipping.value = r.json.data
      else toast(r.json.message || "获取收件信息失败")
    }
    function closeRewardShipping() { rewardShipping.value = null }
    function copyRewardShipText(it) {
      const txt = (it.receiver || "") + " " + (it.phone || "") + " " + (it.address || "") + " " + (it.postalCode || "")
      try { if (navigator.clipboard) navigator.clipboard.writeText(txt) } catch (e) {}
      toast("已复制收件信息：" + txt)
    }
    // ===== 公告类通知手动发送 =====
    const noticeScene = ref("NEW_ACTIVITY"), noticeActId = ref(""), noticeAudience = ref("SELECTED"), noticeUserSel = ref([]), noticePreview = ref(null), noticeBusy = ref(""), noticeMsg = ref("")
    function noticeSceneChanged(sc) { noticeScene.value = sc; noticeAudience.value = sc === "NEW_ACTIVITY" ? "SELECTED" : "ACTIVITY_VALID"; noticePreview.value = null; noticeMsg.value = ""; noticeUserSel.value = [] }
    function noticeAudienceChanged(v) { noticeAudience.value = v; noticePreview.value = null; noticeMsg.value = "" }
    function toggleNoticeUser(uid) { const id = String(uid); noticeUserSel.value = noticeUserSel.value.includes(id) ? noticeUserSel.value.filter((x) => x !== id) : noticeUserSel.value.concat([id]); noticePreview.value = null }
    function noticeEligibleUsers() { return (cusers.value || []).filter((u) => Number(u.status || 0) === 1 && u.email) }
    function toggleAllNoticeUsers() { const avail = noticeEligibleUsers().map((u) => String(u.id)); noticeUserSel.value = avail.length && avail.every((id) => noticeUserSel.value.includes(id)) ? [] : avail; noticePreview.value = null }
    async function previewNotice() {
      if (!noticeActId.value) { toast("请先选择活动"); return }
      if (noticeScene.value === "NEW_ACTIVITY" && !noticeUserSel.value.length) { toast("新活动通知请先勾选已绑定邮箱的用户"); return }
      if (noticeAudience.value === "SELECTED" && !noticeUserSel.value.length) { toast("请先勾选要通知的用户"); return }
      noticeMsg.value = ""
      const r = await api("/api/b/notices/preview", "POST", { scene: noticeScene.value, activityId: noticeActId.value, audience: noticeAudience.value, userIds: noticeUserSel.value })
      if (r.json.code === 0) noticePreview.value = r.json.data
      else { noticePreview.value = null; toast(r.json.message || "预览失败") }
    }
    async function sendNoticeNow() {
      if (!noticePreview.value) await previewNotice()
      if (!noticePreview.value) return
      if (!confirm("确认向 " + noticePreview.value.withEmail + " 位已绑定邮箱用户发送「" + noticePreview.value.subject + "」？未绑定邮箱的 " + noticePreview.value.noEmail + " 人将自动跳过。")) return
      noticeBusy.value = "1"
      const r = await api("/api/b/notices/send", "POST", { scene: noticeScene.value, activityId: noticeActId.value, audience: noticeAudience.value, userIds: noticeUserSel.value })
      noticeBusy.value = ""
      if (r.json.code === 0) { noticeMsg.value = r.json.data.message || "发送完成"; toast(noticeMsg.value); await previewNotice() }
      else toast(r.json.message || "发送失败")
    }
    async function loadFormLibs() { const r = await api("/api/b/form-lib", "GET"); if (r.json.code === 0) formLibs.value = r.json.data || [] }
    function formActOptions() {
      const map = new Map()
      for (const f of formLibs.value || []) for (const a of parseBoundActs(f)) if (a && a.id != null) map.set(String(a.id), a)
      const arr = Array.from(map.values()).sort((a, b) => (a.deleted ? 1 : 0) - (b.deleted ? 1 : 0) || String(a.title || "").localeCompare(String(b.title || "")))
      return [{ value: "ALL", label: "全部活动" }, { value: "NONE", label: "未关联活动" }].concat(arr.map((a) => ({ value: String(a.id), label: (a.title || "未命名活动") + "（" + actStatusLabel(a.status, a.deleted) + "）" })))
    }
    async function loadCategories() { const r = await api("/api/b/categories?scope=ACTIVITY", "GET"); if (r.json.code === 0) categories.value = r.json.data || [] }
    const regSel = ref([]), voucherSel = ref([]), mediaPreview = ref(null), bulkBusy = ref("")
    function toggleRegSel(id) { const s = String(id); regSel.value = regSel.value.includes(s) ? regSel.value.filter((x) => x !== s) : regSel.value.concat([s]) }
    function toggleAllRegs() { const ids = filteredRegs.value.map((r) => String(r.id)); regSel.value = ids.length && ids.every((id) => regSel.value.includes(id)) ? [] : ids }
    async function bulkReviewRegs(approve) {
      if (bulkBusy.value) return
      const ids = regSel.value.slice(); if (!ids.length) { toast("请先勾选需要审核的报名记录"); return }
      let reason = ""
      if (!approve) { reason = prompt("请输入批量驳回原因（将展示给报名用户）：") || ""; if (!reason.trim()) return }
      bulkBusy.value = "reg"
      const r = await api("/api/b/registrations/review-batch", "POST", { ids, approve, reason: reason.trim() })
      bulkBusy.value = ""
      if (r.json.code === 0) { toast("已批量" + (approve ? "通过" : "驳回") + " " + r.json.data.updated + " 条（已选 " + ids.length + " 条）"); regSel.value = []; await loadRegs() }
      else toast(r.json.message || "批量审核失败") }
    function toggleVoucherSel(id) { const s = String(id); voucherSel.value = voucherSel.value.includes(s) ? voucherSel.value.filter((x) => x !== s) : voucherSel.value.concat([s]) }
    function toggleAllVouchers() { const ids = filteredVouchers.value.map((v) => String(v.id)); voucherSel.value = ids.length && ids.every((id) => voucherSel.value.includes(id)) ? [] : ids }
    async function bulkReviewVouchers(approve) {
      if (bulkBusy.value) return
      const ids = voucherSel.value.slice(); if (!ids.length) { toast("请先勾选需要审核的凭证"); return }
      let reason = ""
      if (!approve) { reason = prompt("请输入批量驳回原因（将展示给用户）：") || ""; if (!reason.trim()) return }
      bulkBusy.value = "voucher"
      const r = await api("/api/b/vouchers/review-batch", "POST", { ids, approve, reason: reason.trim() })
      bulkBusy.value = ""
      if (r.json.code === 0) { toast("已批量" + (approve ? "通过" : "驳回") + " " + r.json.data.updated + " 条（已选 " + ids.length + " 条）"); voucherSel.value = []; await loadVouchers() }
      else toast(r.json.message || "批量审核失败") }
    function openMediaPreview(url, type, label) { mediaPreview.value = { url: url, type: type || "file", label: label || "材料预览" } }
    function closeMediaPreview() { mediaPreview.value = null }
    async function loadRegs(opts) {
      const silent = !!(opts && opts.silent === true)
      if (!silent) regLoading.value = true
      try {
        const qs = []
        if (regActId.value) qs.push("activityId=" + encodeURIComponent(regActId.value))
        if (regShowDeleted.value) qs.push("includeDeleted=true")
        const r = await api("/api/b/registrations" + (qs.length ? "?" + qs.join("&") : ""), "GET")
        if (r.json.code === 0) {
          regs.value = r.json.data || []
          if (silent) { const ids = new Set(regs.value.map((x) => String(x.id))); regSel.value = regSel.value.filter((id) => ids.has(String(id))) }
          else regSel.value = []
        }
      } finally { if (!silent) { regLoading.value = false; resetAutoRefreshClock() } } }
    async function loadExports() { const r = await api("/api/b/registrations/export", "GET"); if (r.json.code === 0) exportsList.value = r.json.data }
    const auditQuery = ref(""), auditMsg = ref("")
    async function loadAudit() {
      auditMsg.value = ""
      const q = auditQuery.value.trim()
      const r = await api("/api/b/audit/ops" + (q ? "?q=" + encodeURIComponent(q) : ""), "GET")
      if (r.json.code === 0) auditLogs.value = r.json.data || []
      else { auditLogs.value = []; auditMsg.value = r.json.message || ("加载审计日志失败（HTTP " + r.status + "）") } }
    async function loadOss() { const r = await api("/api/b/oss/config", "GET"); if (r.json.code === 0) { Object.assign(ossCfg, r.json.data); ossCfg.accessKey = ""; ossCfg.secretKey = "" } }
    function loadAll() { loadSiteInfo(); loadActivities(); loadRegs(); loadExports(); loadAudit(); loadOss(); loadFormLibs(); loadCategories(); loadDocCats(); loadFormCats(); loadSites(); loadDocLibs(); loadVouchers(); loadCusers() }
        async function loadDocCats() { const r = await api("/api/b/categories?scope=DOC", "GET"); if (r.json.code === 0) docCats.value = r.json.data || [] }
    async function loadFormCats() { const r = await api("/api/b/categories?scope=FORM", "GET"); if (r.json.code === 0) formCats.value = r.json.data || [] }
    function loadSites() { return api("/api/b/sites", "GET").then((r) => { if (r.json.code === 0) sites.value = r.json.data || [] }) }
    function loadCusers() { return api("/api/b/cusers", "GET").then((r) => { if (r.json.code === 0) cusers.value = r.json.data || [] }) }
    function loadDocLibs() { return api("/api/b/doc-lib", "GET").then((r) => { if (r.json.code === 0) docLibs.value = r.json.data || [] }) }
    async function loadVouchers(opts) {
      const silent = !!(opts && opts.silent === true)
      try {
        const r = await api("/api/b/vouchers" + (vShowDeleted.value ? "?includeDeleted=true" : ""), "GET")
        if (r.json.code === 0) {
          vouchers.value = r.json.data || []
          if (silent) { const ids = new Set(vouchers.value.map((x) => String(x.id))); voucherSel.value = voucherSel.value.filter((id) => ids.has(String(id))) }
          else voucherSel.value = []
        }
      } catch (e) { if (!silent) throw e } finally { if (!silent) resetAutoRefreshClock() } }
    function switchMenu(m) {
      menu.value = m; drawerOpen.value = false
      if (m !== "formDesign") editingFormId.value = ""
      if (m === "registrations") loadActivities().then(() => { if (regActId.value && !activities.value.some((a) => String(a.id) === String(regActId.value))) regActId.value = ""; return loadRegs() })
      if (m === "exports") loadExports()
      if (m === "audit") loadAudit()
      if (m === "activities") loadActivities()
      if (m === "oss") loadOss()
      if (m === "formDesign") { loadFormLibs(); loadActivities(); loadFormCats() }
      if (m === "users") { loadCusers(); loadSites(); loadCategories() }
      if (m === "docs") { loadDocLibs(); loadDocCats() }
      if (m === "vouchers") { loadVouchers(); loadActivities() }
      if (m === "rewards") loadActivities().then(() => { const list = (activities.value || []).filter((a) => Number(a.reward_enabled || 0) === 1); if (!rewardActivityId.value || !list.some((a) => String(a.id) === String(rewardActivityId.value))) rewardActivityId.value = list.length ? String(list[0].id) : ""; loadRewardData() })
      if (m === "notices") { loadActivities(); loadCusers(); noticePreview.value = null; noticeMsg.value = "" }
      if (m === "authConfig") loadAuthCfg()
      if (m === "msgSettings") { loadMsgCfg(); loadMsgTpls(); loadMsgTplMeta() }
      if (m === "policies") loadPolicies()
    }
    function parseSiteIdsArr(raw) { try { const arr = JSON.parse(raw || "[]"); return Array.isArray(arr) ? arr.map((x) => String(x)) : [] } catch (e) { return [] } }
    function newActivity() {
      editingAct.value = { id: null, title: "", summary: "", categoryId: "", category: "其他", scopeType: "", siteIds: [], voucherEnabled: false, voucherFormId: null, voucherWindow: "AFTER_REG", voucherNeedApproved: false, voucherFormOpen: false, rewardEnabled: false, rewardType: "VIRTUAL", rewardName: "", docIds: [], coverUrl: "", location: "", contentHtml: "", quota: 100, startAt: "", endAt: "", regStartAt: "", regEndAt: "", regEditEnabled: true, regEditMax: 1, voucherEditEnabled: true, voucherEditMax: 1, recurEnabled: false, cycleRegMode: "UNIFIED", sessionVal: 7, sessionUnit: "DAY", restVal: 0, restUnit: "DAY", recurInterval: 1, recurUnit: "DAY", autoNext: true, recurUntil: "", limitEnabled: false, limitMax: 1, limitScope: "CYCLE", field_count: 0, form_template_id: null, form_name: "" }
      menu.value = "activityEdit"; drawerOpen.value = false; loadFormLibs(); loadCategories(); loadDocCats(); loadSites(); loadDocLibs()
    }
    function editActivity(a) {
      editingAct.value = { id: a.id, title: a.title, summary: a.summary || "", categoryId: a.category_id ? String(a.category_id) : "", category: a.category || "其他", scopeType: a.scope_type || "PUBLIC", siteIds: parseSiteIdsArr(a.site_ids_json), voucherEnabled: Number(a.voucher_enabled || 0) === 1, rewardEnabled: Number(a.reward_enabled || 0) === 1, rewardType: a.reward_type || "VIRTUAL", rewardName: a.reward_name || "", voucherFormId: a.voucher_form_id ? String(a.voucher_form_id) : null, docIds: [], coverUrl: a.cover_url || "", location: a.location || "", contentHtml: a.content_html || "", quota: a.quota_total, startAt: toLocalInput(a.start_at), endAt: toLocalInput(a.end_at), regStartAt: toLocalInput(a.reg_start_at), regEndAt: toLocalInput(a.reg_end_at), voucherWindow: a.voucher_window || "AFTER_REG", voucherNeedApproved: Number(a.voucher_need_approved || 0) === 1, voucherFormOpen: false, regEditEnabled: Number(a.reg_edit_enabled == null ? 1 : a.reg_edit_enabled) === 1, regEditMax: Number(a.reg_edit_max || 1), voucherEditEnabled: Number(a.voucher_edit_enabled == null ? 1 : a.voucher_edit_enabled) === 1, voucherEditMax: Number(a.voucher_edit_max || 1), cycleRegMode: a.cycle_reg_mode || "UNIFIED", sessionVal: splitMinToValUnit(a.session_minutes, 7).val, sessionUnit: splitMinToValUnit(a.session_minutes, 7).unit, restVal: Number(a.rest_minutes || 0) / (splitMinToValUnit(a.rest_minutes, 1).unit === "DAY" ? 1440 : 60), restUnit: a.rest_minutes ? splitMinToValUnit(a.rest_minutes, 1).unit : "DAY", recurEnabled: Number(a.recur_enabled || 0) === 1, recurInterval: Number(a.recur_interval || 1), recurUnit: a.recur_unit || "DAY", autoNext: Number(a.auto_next == null ? 1 : a.auto_next) === 1, recurUntil: toLocalInput(a.recur_until), limitEnabled: Number(a.limit_enabled || 0) === 1, limitMax: Number(a.limit_max || 1), limitScope: a.limit_scope || "CYCLE", field_count: Number(a.field_count || 0), form_template_id: a.form_template_id ? String(a.form_template_id) : null, form_name: a.form_name || "" }
      menu.value = "activityEdit"; drawerOpen.value = false
      loadFormLibs(); loadCategories(); loadDocCats(); loadSites(); loadDocLibs()
      api("/api/b/activities/" + a.id + "/member-docs", "GET").then((r) => { if (r.json.code === 0 && editingAct.value && String(editingAct.value.id) === String(a.id)) editingAct.value.docIds = (r.json.data || []).map((d) => String(d.id)) })
    }
    async function saveActivity(publishAfter) {
      const a = editingAct.value; actMsg.value = ""; savingAct.value = "1"
      if (!a.title || !a.title.trim()) { actMsg.value = "请填写活动标题"; savingAct.value = ""; return }
      if (!a.scopeType) { actMsg.value = "请先选择是否为站点专属活动（无站点活动或站点专属活动）"; savingAct.value = ""; return }
      if (a.scopeType === "SITE" && (!a.siteIds || !a.siteIds.length)) { actMsg.value = "站点专属活动请至少勾选一个绑定站点"; savingAct.value = ""; return }
      if (!a.startAt || !a.endAt) { actMsg.value = "请选择活动开始时间与结束时间"; savingAct.value = ""; return }
      if (new Date(a.endAt).getTime() <= new Date(a.startAt).getTime()) { actMsg.value = "活动结束时间必须晚于活动开始时间"; savingAct.value = ""; return }
      if (a.regStartAt && a.regEndAt && new Date(a.regEndAt).getTime() < new Date(a.regStartAt).getTime()) { actMsg.value = "报名截止时间不能早于报名开始时间"; savingAct.value = ""; return }
      if (a.regEndAt && new Date(a.regEndAt).getTime() > new Date(a.endAt).getTime()) { actMsg.value = "报名截止时间不能晚于活动结束时间"; savingAct.value = ""; return }
      const sessMin = Math.round(Number(a.sessionVal || 0) * unitMinutes(a.sessionUnit)), restMin = Math.round(Number(a.restVal || 0) * unitMinutes(a.restUnit))
      if (a.recurEnabled) {
        if (sessMin < 1) { actMsg.value = "请填写大于 0 的单场持续时长"; savingAct.value = ""; return }
        if (restMin < 0) { actMsg.value = "场间休息时长不能为负数"; savingAct.value = ""; return }
        const cp = cyclePreview(a)
        if (cp.n < 1) { actMsg.value = "当前整场时间区间内连 1 个完整单场都排不下，请延长活动结束时间或缩短单场持续时长"; savingAct.value = ""; return } }
      if (a.limitEnabled) { const lm = Number(a.limitMax); if (!(lm >= 1 && lm <= 1000)) { actMsg.value = "参与次数上限需为 1-1000 的整数"; savingAct.value = ""; return } }
      if (!(Number(a.regEditMax) >= 1 && Number(a.regEditMax) <= 20)) { actMsg.value = "报名信息最多可修改次数需为 1-20 的整数"; savingAct.value = ""; return }
      if (!(Number(a.voucherEditMax) >= 1 && Number(a.voucherEditMax) <= 20)) { actMsg.value = "凭证最多可修改次数需为 1-20 的整数"; savingAct.value = ""; return }
      if (a.rewardEnabled && (!a.rewardName || !String(a.rewardName).trim())) { actMsg.value = "已开启在本系统发放奖励，请填写奖励名称"; savingAct.value = ""; return }
      if (a.rewardEnabled && String(a.rewardName || "").trim().length > 64) { actMsg.value = "奖励名称最多 64 个字"; savingAct.value = ""; return }
      const payload = { title: a.title, summary: a.summary, categoryId: a.categoryId || null, category: a.category || "其他", scopeType: a.scopeType, siteIds: a.siteIds || [], voucherEnabled: !!a.voucherEnabled, voucherFormId: a.voucherFormId || null, formTemplateId: a.form_template_id || null, voucherWindow: a.voucherWindow || "AFTER_REG", voucherNeedApproved: !!a.voucherNeedApproved, rewardEnabled: !!a.rewardEnabled, rewardType: a.rewardType || "VIRTUAL", rewardName: String(a.rewardName || "").trim(), coverUrl: a.coverUrl, location: a.location, contentHtml: a.contentHtml, quota: Number(a.quota) || 1, startAt: fromLocalInput(a.startAt), endAt: fromLocalInput(a.endAt), regStartAt: fromLocalInput(a.regStartAt), regEndAt: fromLocalInput(a.regEndAt), recurEnabled: !!a.recurEnabled, cycleRegMode: a.recurEnabled ? (a.cycleRegMode || "UNIFIED") : "UNIFIED", sessionMinutes: sessMin || 60, restMinutes: restMin, autoNext: a.autoNext !== false, regEditEnabled: a.regEditEnabled !== false, regEditMax: Number(a.regEditMax) || 1, voucherEditEnabled: a.voucherEditEnabled !== false, voucherEditMax: Number(a.voucherEditMax) || 1, recurUntil: null, limitEnabled: !!a.limitEnabled, limitMax: Number(a.limitMax) || 1, limitScope: a.limitScope || "CYCLE" }
      const r = a.id ? await api("/api/b/activities/" + a.id, "PUT", payload) : await api("/api/b/activities", "POST", payload)
      if (r.json.code !== 0) { actMsg.value = r.json.message || "保存失败"; savingAct.value = ""; return }
      const saved = r.json.data
      editingAct.value.id = saved.id; a.field_count = Number(saved.field_count || 0); a.form_template_id = saved.form_template_id ? String(saved.form_template_id) : null; a.form_name = saved.form_name || ""; a.voucherFormId = saved.voucher_form_id ? String(saved.voucher_form_id) : null
      if (a.docIds && saved.id) await api("/api/b/activities/" + saved.id + "/member-docs", "PUT", { docIds: a.docIds })
      if (publishAfter && saved.status !== "PUBLISHED") {
        const p = await api("/api/b/activities/" + saved.id + "/publish", "POST")
        if (p.json.code !== 0) { actMsg.value = "已保存草稿，但发布失败：" + p.json.message; savingAct.value = ""; await loadActivities(); return }
      }
      await loadActivities(); await loadFormLibs(); savingAct.value = ""
      if (publishAfter) { toast("活动已保存并发布上线，C 端实时可见"); menu.value = "activities" }
      else toast("活动已保存")
    }
    function toggleSiteId(sid) { const a = editingAct.value; const id = String(sid); a.siteIds = a.siteIds || []; if (a.siteIds.includes(id)) a.siteIds = a.siteIds.filter((x) => x !== id); else a.siteIds.push(id) }
    function toggleDocSel(did) { const a = editingAct.value; const id = String(did); a.docIds = a.docIds || []; if (a.docIds.includes(id)) a.docIds = a.docIds.filter((x) => x !== id); else if (a.docIds.length < 5) a.docIds.push(id) }
    function editVoucherForm(fid) { if (!fid) return; editingFormBack.value = "activityEdit"; editingFormId.value = String(fid); menu.value = "formDesign" }
    async function createEditorVoucherForm(openAfter) {
      const ea = editingAct.value; if (!ea) return
      const nm = ("凭证表单-" + (ea.title || "新活动")).slice(0, 110)
      const defSchema = JSON.stringify({ fields: [
        { key: "v_desc", label: "凭证文字说明", type: "textarea", sensitiveLevel: "GENERAL", required: true },
        { key: "v_image", label: "凭证图片", type: "image", sensitiveLevel: "SENSITIVE", required: false },
        { key: "v_video", label: "凭证视频", type: "video", sensitiveLevel: "SENSITIVE", required: false },
      ] })
      const r = await api("/api/b/form-lib", "POST", { name: nm, schema: defSchema, kind: "VOUCHER" })
      if (r.json.code !== 0 || !r.json.data) { toast(r.json.message || "新建凭证表单失败"); return }
      ea.voucherEnabled = true; ea.voucherFormId = String(r.json.data.id)
      if (openAfter) ea.voucherFormOpen = true
      await loadFormLibs()
      toast("已创建默认凭证表单「" + nm + "」并选中绑定，可直接在下方设计字段") }
    function sortedFrom(list, pid) { return list.filter((c) => String(c.parentId || "") === String(pid || "")).sort((a, b) => Number(a.sort || 0) - Number(b.sort || 0)) }
    function optsFromList(list) {
      const out = []
      function walk(pid, prefix) { for (const c of sortedFrom(list, pid)) { out.push({ id: String(c.id), label: prefix + c.name, depth: c.depth || 1 }); walk(c.id, prefix + "　└ ") } }
      walk(null, "")
      return out }
    function descFromList(list, idStr) {
      const set = new Set([String(idStr)]), q = [String(idStr)]
      while (q.length) { const cur = q.shift(); for (const c of list) { if (String(c.parentId || "") === cur && !set.has(String(c.id))) { set.add(String(c.id)); q.push(String(c.id)) } } }
      return set }
    function catSorted(pid) { return sortedFrom(categories.value, pid) }
    function catOptionsIndented() { return optsFromList(categories.value) }
    function catsFor(scope) { return scope === "DOC" ? docCats.value : (scope === "FORM" ? formCats.value : categories.value) }
    function catOptionsModal() { return optsFromList(catsFor(catScope.value)) }
    function catRowsModal() { return catsFor(catScope.value) }
    function docCatOptions() { return optsFromList(docCats.value) }
    function formCatOptions() { return optsFromList(formCats.value) }
    function catDescIds(idStr) { return descFromList(categories.value, idStr) }
    function docCatDescIds(idStr) { return descFromList(docCats.value, idStr) }
    function formCatDescIds(idStr) { return descFromList(formCats.value, idStr) }
    function writeScopeCats(scope, data) { if (scope === "DOC") docCats.value = data || []; else if (scope === "FORM") formCats.value = data || []; else categories.value = data || [] }
    async function addCategory(parentIdOpt) {
      const pid = parentIdOpt !== undefined && parentIdOpt !== null && typeof parentIdOpt === "string" ? (parentIdOpt || null) : (catParentId.value || null)
      const nm = catNew.value.trim()
      if (!nm) { toast("请输入新分类名称"); return }
      const r = await api("/api/b/categories", "POST", { name: nm, parentId: pid, scope: catScope.value })
      if (r.json.code === 0) { writeScopeCats(catScope.value, r.json.data); catNew.value = ""; toast("分类已新增"); if (catScope.value === "ACTIVITY") await loadActivities() }
      else toast(r.json.message || "新增失败") }
    async function quickAddChild(c) {
      const nm = prompt("为「" + c.name + "」新增下级分类名称（三级封顶）：")
      if (!nm || !nm.trim()) return
      const r = await api("/api/b/categories", "POST", { name: nm.trim(), parentId: String(c.id), scope: catScope.value })
      toast(r.json.code === 0 ? "子分类已添加" : (r.json.message || "添加失败"))
      if (r.json.code === 0) writeScopeCats(catScope.value, r.json.data) }
    async function renameCategoryNode(c) {
      const nm = prompt("修改分类名称", c.name)
      if (!nm || !nm.trim() || nm.trim() === c.name) return
      const r = await api("/api/b/categories/" + c.id, "PUT", { name: nm.trim(), scope: catScope.value })
      toast(r.json.code === 0 ? "分类名称已更新" : (r.json.message || "修改失败"))
      if (r.json.code === 0) writeScopeCats(catScope.value, r.json.data) }
    async function moveCategoryToRoot(c) {
      const r = await api("/api/b/categories/" + c.id, "PUT", { parentId: null, scope: catScope.value })
      toast(r.json.code === 0 ? "已移动为一级分类" : (r.json.message || "移动失败"))
      if (r.json.code === 0) writeScopeCats(catScope.value, r.json.data) }
    async function delCategoryNode(c) {
      if (!confirm("确定删除分类「" + c.name + "」吗？")) return
      const r = await api("/api/b/categories/" + c.id + "?scope=" + catScope.value, "DELETE")
      toast(r.json.code === 0 ? "分类已删除" : (r.json.message || "删除失败"))
      if (r.json.code === 0) { writeScopeCats(catScope.value, r.json.data); if (catScope.value === "ACTIVITY") loadActivities() } }
    function startSiteNew() { siteEditing.value = { id: null, name: "", siteUrl: "", guideText: "", status: 1 } }
    function startSiteEdit(s) { siteEditing.value = { id: String(s.id), name: s.name, siteUrl: s.site_url || "", guideText: s.guide_text || "", status: Number(s.status || 1) } }
    async function saveSiteForm() {
      const f = siteEditing.value; if (!f) return
      if (!f.name.trim()) { toast("请填写站点名称"); return }
      const body = { name: f.name.trim(), siteUrl: f.siteUrl, guideText: f.guideText, status: f.status }
      const r = f.id ? await api("/api/b/sites/" + f.id, "PUT", body) : await api("/api/b/sites", "POST", body)
      if (r.json.code === 0) { toast("站点已保存"); siteEditing.value = null; await loadSites() } else toast(r.json.message || "保存失败") }
    async function delSite(s) {
      if (!confirm("确定删除站点「" + s.name + "」吗？有关联用户或活动的站点建议改为停用。")) return
      const r = await api("/api/b/sites/" + s.id, "DELETE")
      toast(r.json.code === 0 ? "站点已删除" : (r.json.message || "删除失败")); if (r.json.code === 0) await loadSites() }
    async function toggleCuser(u) {
      const r = await api("/api/b/cusers/" + u.id + "/status", "POST", { status: Number(u.status) === 1 ? 0 : 1 })
      if (r.json.code === 0) { toast("用户状态已更新"); await loadCusers() } }
    function newDoc() { docDraft.value = { id: null, title: "", categoryId: "", contentHtml: "" } }
    function editDoc(d) { docDraft.value = { id: String(d.id), title: d.title, categoryId: d.category_id ? String(d.category_id) : "", contentHtml: d.content_html || "" } }
    async function saveDoc() {
      const d = docDraft.value; if (!d) return
      if (!d.title.trim()) { toast("请填写文档标题"); return }
      const r = d.id ? await api("/api/b/doc-lib/" + d.id, "PUT", { title: d.title, contentHtml: d.contentHtml, categoryId: d.categoryId || null }) : await api("/api/b/doc-lib", "POST", { title: d.title, contentHtml: d.contentHtml, categoryId: d.categoryId || null })
      if (r.json.code === 0) { toast("专属文档已保存，绑定它的所有活动自动同步"); docDraft.value = null; await loadDocLibs() }
      else toast(r.json.message || "保存失败") }
    async function delDoc(d) {
      if (!confirm("确定删除文档「" + d.title + "」吗？")) return
      const r = await api("/api/b/doc-lib/" + d.id, "DELETE")
      toast(r.json.code === 0 ? "文档已删除" : (r.json.message || "删除失败")); if (r.json.code === 0) { await loadDocLibs(); await loadActivities() } }
    async function copyDoc(d) {
      const r = await api("/api/b/doc-lib", "POST", { title: (d.title + "（副本）").slice(0, 195), contentHtml: d.content_html || "", categoryId: d.category_id || null })
      toast(r.json.code === 0 ? "已复制新文档副本" : (r.json.message || "复制失败")); if (r.json.code === 0) await loadDocLibs() }
    const filteredDocLibs = computed(() => {
      const allow = docCatFilter.value === "ALL" ? null : docCatDescIds(docCatFilter.value)
      return docLibs.value.filter((x) => (!allow || (x.category_id != null && allow.has(String(x.category_id)))) && (!docSearch.value.trim() || String(x.title).toLowerCase().includes(docSearch.value.trim().toLowerCase()))) })
    const actDocOptionsForFilter = computed(() => {
      const allow = docEditFilterCat.value === "ALL" ? null : docCatDescIds(docEditFilterCat.value)
      return docLibs.value.filter((x) => !allow || (x.category_id != null && allow.has(String(x.category_id)))) })
    function openInlineDoc(d) { inlineDoc.value = { id: String(d.id), title: d.title, categoryId: d.category_id ? String(d.category_id) : "", contentHtml: d.content_html || "" } }
    async function saveInlineDoc() {
      const d = inlineDoc.value; if (!d) return
      if (!d.title.trim()) { toast("请填写文档标题"); return }
      const r = await api("/api/b/doc-lib/" + d.id, "PUT", { title: d.title, contentHtml: d.contentHtml, categoryId: d.categoryId || null })
      if (r.json.code === 0) { toast("文档正文已保存并同步到绑定活动"); inlineDoc.value = null; await loadDocLibs() }
      else toast(r.json.message || "保存失败") }
    async function quickCreateAndBindDoc() {
      const a = editingAct.value; if (!a) return
      const title = docQuickTitle.value.trim()
      if (!title) { toast("请先输入新文档标题"); return }
      const ids = (a.docIds || []).slice()
      if (ids.length >= 5) { toast("该活动已绑定满 5 个文档，请先解绑其他文档"); return }
      const r = await api("/api/b/doc-lib", "POST", { title, contentHtml: "<p>请输入专属文档正文内容…</p>", categoryId: docQuickCat.value || null })
      if (r.json.code !== 0 || !r.json.data) { toast(r.json.message || "新建文档失败"); return }
      const newId = String(r.json.data.id)
      a.docIds = ids.concat([newId]); docQuickTitle.value = ""
      await loadDocLibs(); await loadActivities()
      if (a.id) await api("/api/b/activities/" + a.id + "/member-docs", "PUT", { docIds: a.docIds })
      toast("已新建并" + (a.id ? "自动绑定" : "加入待绑定（保存活动时生效）") + "「" + title + "」，请顺手完善正文")
      openInlineDoc({ id: newId, title, content_html: "<p></p>", category_id: docQuickCat.value }) }
    function openDocBindActivities(d) {
      let bound = []
      try { bound = JSON.parse(d.bound_act_ids_json || "[]").map((x) => String(x)) } catch (e) { bound = [] }
      docBindModal.value = d; docBindActIds.value = bound }
    async function saveDocBindActivities() {
      if (!docBindModal.value) return
      const r = await api("/api/b/doc-lib/" + docBindModal.value.id + "/bind-activities", "PUT", { activityIds: docBindActIds.value })
      if (r.json.code === 0) { toast("活动绑定已更新（每个活动最多 5 个文档）"); docBindModal.value = null; await loadDocLibs(); await loadActivities() }
      else toast(r.json.message || "绑定失败，可能已超过活动 5 篇上限") }
    const filteredVouchers = computed(() => vouchers.value.filter((v) => (vFilterStatus.value === "ALL" || v.status === vFilterStatus.value) && (!vFilterAct.value || String(v.activity_id) === String(vFilterAct.value))))
    async function reviewVoucher(v, approve) {
      let reason = ""
      if (!approve) { reason = prompt("请输入驳回原因（将展示给用户）：") || ""; if (!reason.trim()) return }
      const r = await api("/api/b/vouchers/" + v.id + "/review", "POST", { approve, reason })
      toast(r.json.code === 0 ? (approve ? "凭证审核已通过" : "已驳回并记录原因") : (r.json.message || "操作失败")); await loadVouchers() }
    function goFormDesign(act) { openBindForm(act) }
    async function transitionAct(a, action) { const r = await api("/api/b/activities/" + a.id + "/" + action, "POST"); toast(r.json.message || (action === "publish" ? "已发布" : "操作完成")); await loadActivities() }
    function openBindForm(a) { loadFormLibs(); bindAct.value = a; bindFormId.value = a.form_template_id ? String(a.form_template_id) : "" }
    async function saveBindForm() { if (!bindAct.value) return; const r = await api("/api/b/activities/" + bindAct.value.id + "/bind-form", "PUT", { formId: bindFormId.value || null }); if (r.json.code === 0) { toast(bindFormId.value ? "绑定成功（该活动同一时刻仅使用这一个表单）" : "已解绑表单"); bindAct.value = null; await loadActivities(); await loadFormLibs() } else toast(r.json.message || "绑定失败") }
    async function bindCurrentEditorForm(fid) { if (!editingAct.value || !editingAct.value.id) { toast("请先保存活动再更换表单"); return } const r = await api("/api/b/activities/" + editingAct.value.id + "/bind-form", "PUT", { formId: fid || null }); if (r.json.code === 0) { toast("已更新绑定表单"); await loadActivities(); editActivity(r.json.data) } else toast(r.json.message || "绑定失败") }
    async function createFormLib() { const r = await api("/api/b/form-lib", "POST", { name: "新报名表单", schema: "" }); if (r.json.code === 0) { editingFormBack.value = ""; editingFormId.value = String(r.json.data.id); menu.value = "formDesign"; await loadFormLibs() } else toast(r.json.message || "创建失败") }
    async function setFormCategory(f, catId) {
      const r = await api("/api/b/form-lib/" + f.id, "PUT", { categoryId: catId || null })
      if (r.json.code === 0) {
        const nm = catId ? ((formCats.value.find((c) => String(c.id) === String(catId)) || {}).name || "已选分类") : "未分类"
        toast("表单「" + (f.name || "") + "」已归入：" + nm); await loadFormLibs(); await loadFormCats()
      } else toast(r.json.message || "修改表单分类失败") }
    function editFormLib(id) { editingFormId.value = String(id); menu.value = "formDesign"; drawerOpen.value = false }
    async function copyFormLib(f) { const schema = typeof f.schema === "string" ? f.schema : JSON.stringify(f.schema); const r = await api("/api/b/form-lib", "POST", { name: (f.name + "（副本）").slice(0, 120), schema }); toast(r.json.code === 0 ? "已复制为新表单，可独立编辑" : (r.json.message || "复制失败")); await loadFormLibs() }
    async function delFormLib(f) { if (!confirm("确定删除表单「" + f.name + "」吗？")) return; const r = await api("/api/b/form-lib/" + f.id, "DELETE"); toast(r.json.code === 0 ? "表单已删除" : (r.json.message || "删除失败")); await loadFormLibs() }
    async function transitionAct(a, action) { const r = await api("/api/b/activities/" + a.id + "/" + action, "POST"); toast(r.json.message || (action === "publish" ? "已发布" : "操作完成")); await loadActivities() }
    async function reviewReg(rg, approve) {
      let reason = ""
      if (!approve) { reason = prompt("请输入驳回原因：") || ""; if (!reason) return }
      const r = await api("/api/b/registrations/" + rg.id + "/review", "POST", { approve, reason })
      toast(r.json.code === 0 ? (approve ? "已通过审核" : "已驳回") : (r.json.message || "操作失败（需审核权限）")); await loadRegs()
    }
    const revealForm = reactive({ password: "", reason: "" }), revealResult = ref(null)
    function openReveal(rg) { modal.value = "reveal"; modalData.value = rg; revealForm.password = ""; revealForm.reason = ""; revealResult.value = null }
    async function submitReveal() {
      const r = await api("/api/b/registrations/" + modalData.value.id + "/reveal?fieldKeys=all&password=" + encodeURIComponent(revealForm.password) + "&reason=" + encodeURIComponent(revealForm.reason), "GET")
      if (r.json.code === 0) revealResult.value = r.json.data; else toast(r.json.message || "查看被拒绝")
    }
    async function applyExport() {
      const r = await api("/api/b/registrations/export/apply", "POST", { activityId: expForm.activityId ? Number(expForm.activityId) : null, plaintext: expForm.plaintext, reason: expForm.reason })
      if (r.json.code === 0) { toast("导出申请已提交（单号 #" + r.json.data.exportId + "）"); expForm.reason = ""; await loadExports() }
      else toast(r.json.message || "申请失败")
    }
    async function approveExport(ex, approve) { const r = await api("/api/b/registrations/export/" + ex.id + "/approve", "POST", { approve }); toast(r.json.code === 0 ? "审批已处理" : r.json.message); await loadExports() }
    async function downloadExport(ex) {
      const r = await fetch("/api/b/registrations/export/" + ex.id + "/download", { headers: { Authorization: "Bearer " + token.value } })
      if (!r.ok) { const t = await r.text(); toast("下载失败：" + t.slice(0, 80)); await loadExports(); return }
      const blob = await r.blob(), url = URL.createObjectURL(blob), a = document.createElement("a")
      a.href = url; a.download = "export_" + ex.id + ".csv"; a.click(); URL.revokeObjectURL(url)
      toast("文件已开始下载"); await loadExports()
    }
    async function saveOss() { const r = await api("/api/b/oss/config", "PUT", { provider: ossCfg.provider, endpoint: ossCfg.endpoint, bucket: ossCfg.bucket, region: ossCfg.region, publicUrl: ossCfg.publicUrl, accessKey: ossCfg.accessKey, secretKey: ossCfg.secretKey, enabled: ossCfg.enabled }); toast(r.json.code === 0 ? "存储配置已保存（密钥已加密存储）" : r.json.message); await loadOss() }
    async function testOss() { ossTesting.value = true; ossTestResult.value = ""; const r = await api("/api/b/oss/test", "POST"); ossTesting.value = false; ossTestOk.value = r.json.code === 0; ossTestResult.value = r.json.data ? r.json.data.result : r.json.message }

    const filteredActs = computed(() => activities.value.filter((a) =>
      (actFilter.value === "FULL" ? isFullActiveAct(a) : (actFilter.value === "ALL" || a.status === actFilter.value)) &&
      (actCatFilter.value === "ALL" || (a.category_id != null && catDescIds(actCatFilter.value).has(String(a.category_id)))) &&
      (!actSearch.value || a.title.toLowerCase().includes(actSearch.value.toLowerCase()) || a.code.toLowerCase().includes(actSearch.value.toLowerCase()))))
    const filteredRegs = computed(() => regs.value.filter((r) => regFilter.value === "ALL" || r.status === regFilter.value))
    const stats = computed(() => ({ total: activities.value.length, published: activities.value.filter((a) => a.status === "PUBLISHED").length, regs: regs.value.length, quotaLeft: activities.value.filter((a) => a.status === "PUBLISHED").reduce((s, a) => s + (a.quota_total - a.quota_used), 0) }))

    const authCfg = ref({ cTtlSeconds: 86400, bTtlSeconds: 21600, minSeconds: 300, maxSeconds: 2592000 })
    const authCfgForm = reactive({ cH: 24, bH: 6 }), authCfgSaving = ref("")
    async function loadAuthCfg() {
      const r = await api("/api/b/auth-config", "GET")
      if (r.json.code === 0 && r.json.data) {
        authCfg.value = r.json.data
        authCfgForm.cH = Number((Number(r.json.data.cTtlSeconds) / 3600).toFixed(2))
        authCfgForm.bH = Number((Number(r.json.data.bTtlSeconds) / 3600).toFixed(2)) } }
    async function saveAuthCfg() {
      const cS = Math.round(Number(authCfgForm.cH) * 3600), bS = Math.round(Number(authCfgForm.bH) * 3600)
      if (!isFinite(cS) || !isFinite(bS) || cS <= 0 || bS <= 0) { toast("请填写有效的小时数值"); return }
      authCfgSaving.value = "1"
      const r = await api("/api/b/auth-config", "PUT", { cTtlSeconds: cS, bTtlSeconds: bS })
      authCfgSaving.value = ""
      if (r.json.code === 0) { toast("登录态有效期已保存（C 端 " + (cS/3600) + " 小时，管理端 " + (bS/3600) + " 小时），对新登录立即生效"); await loadAuthCfg() }
      else toast(r.json.message || "保存失败") }
    const policyList = ref([]), policyDraft = ref(null), policySaving = ref("")
    async function loadPolicies() { const r = await api("/api/b/policies", "GET"); if (r.json.code === 0) policyList.value = r.json.data || []; else toast(r.json.message || "协议加载失败") }
    function editPolicy(d) { policyDraft.value = { key: d.policy_key, title: d.title, contentHtml: d.content_html, version: d.version } }
    async function savePolicy() {
      const d = policyDraft.value; if (!d) return
      policySaving.value = "1"
      const r = await api("/api/b/policies/" + d.key, "PUT", { title: d.title, contentHtml: d.contentHtml })
      policySaving.value = ""
      if (r.json.code === 0) { toast("已保存并发布新版本（v" + r.json.data.version + "），C 端立即生效"); policyDraft.value = null; await loadPolicies() }
      else toast(r.json.message || "保存失败") }
    const msgTab = ref("channels")
    const msgCfg = reactive({ smtpHost: "", smtpPort: 465, smtpUser: "", smtpPassword: "", smtpFromName: "", smtpSsl: true, smtpEnabled: false, smtpPassSet: false, smsAccessKey: "", smsSecret: "", smsAkMasked: "", smsSkSet: false, smsSignName: "", smsRegion: "cn-hangzhou", smsEnabled: false, mockMode: true, emailChannelEnabled: true, smsChannelEnabled: true, regNeedCode: false, loginNeedCode: false, resetEnabled: true, loginPwdEnabled: true, loginCodeEnabled: true, codeTtlSeconds: 300 })
    const msgTestEmail = ref(""), msgTestPhone = ref(""), msgTestTplCode = ref(""), msgTestResult = ref(""), msgTestOk = ref(true), msgSaving = ref("")
    const msgTpls = ref([]), msgTplScene = ref("REGISTER"), msgTplMeta = ref([]), tplMode = ref("visual")
    const tplPreview = ref({ subject: "", html: "", loading: false, err: "" }), tplTestEmail = ref(""), tplTestBusy = ref("")
    let tplPreviewTimer = null, tplPreviewSeq = 0
    function fillMsgCfg(d) {
      Object.assign(msgCfg, { smtpHost: d.smtpHost || "", smtpPort: Number(d.smtpPort || 465), smtpUser: d.smtpUser || "", smtpPassword: "", smtpFromName: d.smtpFromName || "", smtpSsl: !!d.smtpSsl, smtpEnabled: !!d.smtpEnabled, smtpPassSet: !!d.smtpPassSet, smsAccessKey: "", smsSecret: "", smsAkMasked: d.smsAkMasked || "", smsSkSet: !!d.smsSkSet, smsSignName: d.smsSignName || "", smsRegion: d.smsRegion || "cn-hangzhou", smsEnabled: !!d.smsEnabled, mockMode: !!d.mockMode, emailChannelEnabled: d.emailChannelEnabled !== false, smsChannelEnabled: d.smsChannelEnabled !== false, regNeedCode: !!d.regNeedCode, loginNeedCode: !!d.loginNeedCode, resetEnabled: d.resetEnabled !== false, loginPwdEnabled: d.loginPwdEnabled !== false, loginCodeEnabled: d.loginCodeEnabled !== false, codeTtlSeconds: Number(d.codeTtlSeconds || 300) }) }
    async function loadMsgCfg() { const r = await api("/api/b/msg/config", "GET"); if (r.json.code === 0 && r.json.data) fillMsgCfg(r.json.data) }
    async function saveMsgCfg() {
      msgSaving.value = "1"
      const body = { smtpHost: msgCfg.smtpHost, smtpPort: Number(msgCfg.smtpPort || 465), smtpUser: msgCfg.smtpUser, smtpPassword: msgCfg.smtpPassword || "", smtpFromName: msgCfg.smtpFromName, smtpSsl: !!msgCfg.smtpSsl, smtpEnabled: !!msgCfg.smtpEnabled,
        smsAccessKey: msgCfg.smsAccessKey || "", smsSecret: msgCfg.smsSecret || "", smsSignName: msgCfg.smsSignName, smsRegion: msgCfg.smsRegion || "cn-hangzhou", smsEnabled: !!msgCfg.smsEnabled, mockMode: !!msgCfg.mockMode,
        emailChannelEnabled: !!msgCfg.emailChannelEnabled, smsChannelEnabled: !!msgCfg.smsChannelEnabled, regNeedCode: !!msgCfg.regNeedCode, loginNeedCode: !!msgCfg.loginNeedCode, resetEnabled: !!msgCfg.resetEnabled, loginPwdEnabled: !!msgCfg.loginPwdEnabled, loginCodeEnabled: !!msgCfg.loginCodeEnabled, codeTtlSeconds: Number(msgCfg.codeTtlSeconds || 300) }
      const r = await api("/api/b/msg/config", "PUT", body)
      msgSaving.value = ""
      if (r.json.code === 0) { if (r.json.data) fillMsgCfg(r.json.data); toast("消息与验证配置已保存并立即生效") }
      else toast(r.json.message || "保存失败") }
    async function testSmtp() { const r = await api("/api/b/msg/config/test-smtp", "POST", { toEmail: msgTestEmail.value }); msgTestOk.value = r.json.code === 0; msgTestResult.value = r.json.code === 0 ? (r.json.data && r.json.data.result || "测试邮件已发送") : (r.json.message || "发送失败") }
    async function testSms() { const r = await api("/api/b/msg/config/test-sms", "POST", { phone: msgTestPhone.value, templateCode: msgTestTplCode.value }); msgTestOk.value = r.json.code === 0; msgTestResult.value = r.json.code === 0 ? (r.json.data && r.json.data.result || "测试短信已发送") : (r.json.message || "发送失败") }
    async function loadMsgTpls() { const r = await api("/api/b/msg/templates", "GET"); if (r.json.code === 0) { msgTpls.value = r.json.data || []; scheduleTplPreview() } }
    async function loadMsgTplMeta() {
      const r = await api("/api/b/msg/templates/meta", "GET")
      if (r.json.code === 0) {
        msgTplMeta.value = r.json.data || []
        if (msgTplMeta.value.length && !msgTplMeta.value.some((x) => x.code === msgTplScene.value)) msgTplScene.value = msgTplMeta.value[0].code
        scheduleTplPreview()
      } }
    function tplMetaOf(sc) { return (msgTplMeta.value || []).find((x) => x.code === sc) || null }
    function tplDefaultSubject(sc) { return (tplMetaOf(sc) || {}).defaultSubject || "" }
    function tplDefaultBody(sc) { return (tplMetaOf(sc) || {}).defaultBody || "" }
    function openTplScene(sc) { msgTplScene.value = sc; tplPreview.value = { subject: "", html: "", loading: true, err: "" }; scheduleTplPreview() }
    function resetMsgTpl(t) {
      if (!t) return
      const meta = tplMetaOf(t.scene); if (!meta) return
      if (!confirm("将当前「" + meta.label + "」邮件模板恢复为精美默认模板？未保存前不会覆盖线上模板。")) return
      t.subject = meta.defaultSubject; t.content = meta.defaultBody; t._k = (t._k || 0) + 1
      scheduleTplPreview(); toast("已填入精美默认模板，请点击「保存邮件模板」使其生效") }
    function scheduleTplPreview() { if (tplPreviewTimer) clearTimeout(tplPreviewTimer); tplPreviewTimer = setTimeout(() => { previewMsgTpl() }, 300) }
    async function previewMsgTpl() {
      const sc = msgTplScene.value, t = tplOf(sc, "EMAIL"); if (!t) return
      const seq = ++tplPreviewSeq
      tplPreview.value = { subject: (tplPreview.value && tplPreview.value.subject) || "", html: (tplPreview.value && tplPreview.value.html) || "", loading: true, err: "" }
      const r = await api("/api/b/msg/templates/preview", "POST", { scene: sc, subject: t.subject || "", content: t.content || "" })
      if (seq !== tplPreviewSeq) return
      if (r.json.code === 0 && r.json.data) tplPreview.value = { subject: r.json.data.subject || "", html: r.json.data.html || "", loading: false, err: "" }
      else tplPreview.value = { subject: "", html: "", loading: false, err: r.json.message || "预览生成失败" } }
    async function sendTestMsgTpl(t) {
      if (!t || tplTestBusy.value) return
      const to = String(tplTestEmail.value || "").trim()
      if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(to)) { toast("请先填写有效的测试收件邮箱"); return }
      tplTestBusy.value = "1"
      const r = await api("/api/b/msg/templates/test", "POST", { toEmail: to, scene: t.scene, subject: t.subject || "", content: t.content || "" })
      tplTestBusy.value = ""
      toast(r.json.code === 0 ? ((r.json.data && r.json.data.message) || "测试邮件已发送") : (r.json.message || "测试发送失败")) }
    function copyTplPh(ph) {
      try { if (navigator.clipboard) navigator.clipboard.writeText("{{" + ph + "}}") } catch (e) {}
      toast("已复制占位符 {{" + ph + "}}，可粘贴到标题或正文中") }
    function tplOf(scene, channel) { return msgTpls.value.find((t) => t.scene === scene && t.channel === channel) || null }
    async function saveMsgTpl(t) { if (!t) return; const r = await api("/api/b/msg/templates/" + t.id, "PUT", { subject: t.subject || "", content: t.content, smsTemplateCode: t.sms_template_code || "", smsParamKey: t.sms_param_key || "code" }); toast(r.json.code === 0 ? "模板已保存" : (r.json.message || "保存失败")); if (r.json.code === 0) { await loadMsgTpls(); scheduleTplPreview() } }
    async function deleteAct(a) {
      if (!confirm("确定删除活动「" + a.title + "」吗？删除后将从活动管理中移除（报名审计记录保留）。")) return
      const r = await api("/api/b/activities/" + a.id, "DELETE")
      toast(r.json.code === 0 ? "活动已删除" : (r.json.message || "删除失败"))
      if (r.json.code === 0) { await loadActivities(); await loadFormLibs() } }
    let autoRefreshTimer = null, autoRefreshing = false, autoRefreshNextAt = Date.now() + 30000
    function resetAutoRefreshClock() { autoRefreshNextAt = Date.now() + 30000; autoRefreshRemain.value = 30 }
    async function autoRefreshTick() {
      if (!authed.value || typeof document === "undefined" || document.visibilityState !== "visible" || autoRefreshing) return
      if (bulkBusy.value || rewardBusy.value) return
      const m = menu.value
      if (m !== "registrations" && m !== "vouchers" && m !== "rewards") return
      autoRefreshing = true
      try {
        if (m === "registrations") await loadRegs({ silent: true })
        else if (m === "vouchers") await loadVouchers({ silent: true })
        else if (m === "rewards") await loadRewardData({ silent: true })
        const d = new Date(); autoRefreshAt.value = pad(d.getHours()) + ":" + pad(d.getMinutes()) + ":" + pad(d.getSeconds())
      } catch (e) {} finally { autoRefreshing = false; resetAutoRefreshClock() }
    }
    function autoRefreshSecondTick() {
      autoRefreshRemain.value = Math.max(0, Math.ceil((autoRefreshNextAt - Date.now()) / 1000))
      if (Date.now() >= autoRefreshNextAt) autoRefreshTick()
    }
    function onAutoVisChange() { if (typeof document !== "undefined" && document.visibilityState === "visible") autoRefreshTick() }
    onMounted(() => {
      if (token.value) fetchMe()
      resetAutoRefreshClock()
      autoRefreshTimer = setInterval(autoRefreshSecondTick, 1000)
      if (typeof document !== "undefined") document.addEventListener("visibilitychange", onAutoVisChange)
    })
    onUnmounted(() => {
      if (autoRefreshTimer) { clearInterval(autoRefreshTimer); autoRefreshTimer = null }
      if (typeof document !== "undefined") document.removeEventListener("visibilitychange", onAutoVisChange)
    })
    loadSiteInfo()
    return { authed, rewardActivityId, rewardSource, rewardCand, rewardGrants, rewardSel, rewardActMeta, rewardTpl, rewardCodes, rewardBusy, rewardMsg, rewardShipping, rewardEligibleActs, loadRewardData, toggleRewardUser, toggleAllRewardUsers, grantRewards, saveRewardTracking, resendRewardNotice, revealRewardShipping, closeRewardShipping, copyRewardShipText, noticeScene, noticeActId, noticeAudience, noticeUserSel, noticePreview, noticeBusy, noticeMsg, noticeSceneChanged, noticeAudienceChanged, toggleNoticeUser, noticeEligibleUsers, toggleAllNoticeUsers, previewNotice, sendNoticeNow, fullIgnored, fullVisibleList, quotaModal, quotaBusy, openQuotaModal, closeQuotaModal, submitQuotaModal, confirmEndAct, ignoreFull, restoreFullIgnored, siteInfo, siteForm, siteSaving, loadSiteInfo, saveSiteInfo, uploadSiteLogo, menuCollapsed, toggleMenuGroup, step, username, password, otp, oldPw, newPw, mustChange, mfaSecret, mfaUri, qrSvg, busy, authMsg, me, menu, toastMsg, modal, toast,
      doLogin, doMfa, doChangePw, doActivateMfa, doLogout, startEnrollFlow, switchMenu, autoRefreshAt, autoRefreshRemain, activities, filteredActs, actFilter, actCatFilter, categories, catNew, addCategory, actSearch, actMsg, savingAct, editingAct,
      newActivity, editActivity, saveActivity, goFormDesign, transitionAct, regs, regLoading, filteredRegs, regFilter, regActId, regShowDeleted, loadRegs, reviewReg, openReveal, modalData, revealForm, revealResult, submitReveal,
      formLibs, editingFormId, drawerOpen, bindAct, bindFormId, openBindForm, saveBindForm, bindCurrentEditorForm, createFormLib, editFormLib, copyFormLib, delFormLib, loadFormLibs, catModalOpen, catParentId, catOptionsIndented, catSorted, catDescIds, quickAddChild, renameCategoryNode, moveCategoryToRoot, delCategoryNode, sites, siteEditing, startSiteNew, startSiteEdit, saveSiteForm, delSite, cusers, loadCusers, loadSites, toggleCuser, userTab, docLibs, docDraft, newDoc, editDoc, saveDoc, delDoc, vouchers, filteredVouchers, vFilterStatus, vFilterAct, vShowDeleted, loadVouchers, reviewVoucher, toggleSiteId, toggleDocSel, editVoucherForm, editingFormBack,
      exportsList, expForm, applyExport, approveExport, downloadExport, ossCfg, ossTesting, ossTestResult, ossTestOk, saveOss, testOss, uploadCoverBusy, auditLogs, stats, loadActivities, loadCategories, loadExports, loadAudit, authCfg, authCfgForm, authCfgSaving, loadAuthCfg, saveAuthCfg, msgTab, msgCfg, msgTestEmail, msgTestPhone, msgTestTplCode, msgTestResult, msgTestOk, msgSaving, msgTpls, msgTplMeta, tplMode, tplPreview, tplTestEmail, tplTestBusy, loadMsgTplMeta, tplMetaOf, tplDefaultSubject, tplDefaultBody, openTplScene, resetMsgTpl, scheduleTplPreview, previewMsgTpl, sendTestMsgTpl, copyTplPh, msgTplScene, loadMsgCfg, saveMsgCfg, testSmtp, testSms, loadMsgTpls, tplOf, saveMsgTpl, docCats, catScope, catOptionsModal, catRowsModal, docCatOptions, docCatDescIds, docCatFilter, docSearch, docEditFilterCat, filteredDocLibs, actDocOptionsForFilter, docQuickTitle, docQuickCat, inlineDoc, openInlineDoc, saveInlineDoc, docBindModal, docBindActIds, openDocBindActivities, saveDocBindActivities, copyDoc, quickCreateAndBindDoc, loadDocCats, deleteAct, auditQuery, auditMsg, createEditorVoucherForm, policyList, policyDraft, policySaving, loadPolicies, editPolicy, savePolicy, formCats, formCatFilter, formActFilter, loadFormCats, formCatOptions, formActOptions, formCatDescIds, setFormCategory, regSel, voucherSel, mediaPreview, bulkBusy, toggleRegSel, toggleAllRegs, bulkReviewRegs, toggleVoucherSel, toggleAllVouchers, bulkReviewVouchers, openMediaPreview, closeMediaPreview }
  },
  render() { if (this.bootChecking) return e("div", { class: "auth-bg" }, e("div", { class: "auth-card", style: "text-align:center;padding:44px" }, "正在恢复登录状态…")); return this.authed ? renderShell(this) : renderAuth(this) }
}
function renderAuth(vm) {  const input = (props) => e("input", { class: "inp", ...props })
  let body
  if (vm.step === "login") {
    body = e("div", {}, e("h2", {}, "管理员登录"), e("p", { class: "auth-tip" }, "使用账号口令登录，支持 TOTP 双因子安全保护"),
      e("label", { class: "lbl" }, "用户名"), input({ value: vm.username, onInput: (ev) => vm.username = ev.target.value, placeholder: "请输入管理员用户名", autocomplete: "username" }),
      e("label", { class: "lbl" }, "登录口令"), input({ type: "password", value: vm.password, onInput: (ev) => vm.password = ev.target.value, placeholder: "请输入口令", autocomplete: "current-password" }),
      e("button", { class: "btn full", disabled: vm.busy, onClick: vm.doLogin }, vm.busy ? "登录中…" : "登 录"),
      vm.authMsg ? e("div", { class: "err-msg" }, vm.authMsg) : null)
  } else if (vm.step === "mfa") {
    body = e("div", {}, e("h2", {}, "双因子验证"), e("p", { class: "auth-tip" }, "口令验证已通过，请输入验证器 App 当前显示的 6 位动态码。"),
      e("label", { class: "lbl" }, "6 位动态码"), input({ value: vm.otp, maxlength: 6, inputmode: "numeric", style: "font-size:22px;letter-spacing:8px;text-align:center;font-family:monospace", onInput: (ev) => vm.otp = ev.target.value.replace(/\D/g, "") }),
      e("button", { class: "btn full", disabled: vm.busy, onClick: vm.doMfa }, "验证并登录"),
      e("div", { style: "text-align:center;margin-top:14px" }, e("a", { style: "font-size:13px;color:#5A5F6B;cursor:pointer", onClick: () => { vm.step = "login"; vm.authMsg = "" } }, "← 返回重新输入账号口令")),
      vm.authMsg ? e("div", { class: "err-msg" }, vm.authMsg) : null)
  } else if (vm.step === "password") {
    body = e("div", {}, e("h2", {}, "修改初始口令"), e("p", { class: "auth-tip" }, "安全要求：首次登录或管理员重置后必须设置新口令（至少 10 位，含字母与数字）。"),
      e("label", { class: "lbl" }, "当前口令"), input({ type: "password", value: vm.oldPw, onInput: (ev) => vm.oldPw = ev.target.value }),
      e("label", { class: "lbl" }, "新口令"), input({ type: "password", value: vm.newPw, onInput: (ev) => vm.newPw = ev.target.value, placeholder: "至少 10 位，含字母与数字" }),
      e("button", { class: "btn full", disabled: vm.busy, onClick: vm.doChangePw }, "确认修改口令"),
      vm.authMsg ? e("div", { class: "err-msg" }, vm.authMsg) : null)
  } else {
    body = e("div", {}, e("h2", {}, "绑定双因子认证"), e("p", { class: "auth-tip" }, "打开手机上的验证器 App 扫描下方二维码，输入生成的 6 位动态码完成绑定。"),
      e("div", { class: "qr-box" }, e("div", { class: "qr-svg-wrap", innerHTML: vm.qrSvg }),
        e("div", { style: "font-size:12px;color:#5A5F6B" }, "支持 Google / Microsoft Authenticator、1Password 等标准 TOTP 验证器")),
      e("div", { style: "font-size:12px;color:#8A90A0;margin:8px 0 4px" }, "无法扫码？手动输入密钥："),
      e("div", { class: "key-chip" }, vm.mfaSecret),
      e("label", { class: "lbl" }, "输入 6 位动态码激活"), input({ value: vm.otp, maxlength: 6, inputmode: "numeric", style: "font-size:20px;letter-spacing:6px;text-align:center;font-family:monospace", onInput: (ev) => vm.otp = ev.target.value.replace(/\D/g, "") }),
      e("button", { class: "btn full", disabled: vm.busy, onClick: vm.doActivateMfa }, "完成绑定并进入后台"),
      vm.authMsg ? e("div", { class: "err-msg" }, vm.authMsg) : null)
  }
  return e("div", { class: "auth-bg" }, e("div", { class: "auth-card" },
    e("div", { class: "brand-row" }, e("div", { class: "brand-logo" }, vm.siteInfo && vm.siteInfo.logoUrl ? e("img", { src: vm.siteInfo.logoUrl, alt: "logo" }) : (String((vm.siteInfo && vm.siteInfo.siteName) || "活").trim().slice(0, 1) || "活")), e("div", {}, e("div", { class: "brand-title" }, ((vm.siteInfo && vm.siteInfo.siteName) || "活动中心") + " 管理后台"), e("div", { class: "brand-sub" }, (vm.siteInfo && vm.siteInfo.tagline) || "等保三级对齐 · 国密字段加密 · 操作全审计"))), body))
}

function roleLabelText(r) {
  const m = { SUPER_ADMIN: "超级管理员", SYS_ADMIN: "系统管理员", SEC_ADMIN: "安全管理员", AUD_ADMIN: "审计管理员", ACT_EDITOR: "活动编辑", REG_REVIEWER: "报名审核", DATA_ANALYST: "数据查看" }
  return String(r || "").split(",").filter(Boolean).map(x => m[x.trim()] || x).join("、") }
function renderSiteInfo(vm) {
  const f = vm.siteForm, info = vm.siteInfo
  const logoChar = String(f.siteName || "活").trim().slice(0, 1) || "活"
  const logoBox = (size, cls) => e("span", { class: cls, style: "width:" + size + "px;height:" + size + "px;border-radius:" + Math.round(size * 0.26) + "px;overflow:hidden;background:linear-gradient(135deg,#2F5BEA,#6A9BFF);display:inline-grid;place-items:center;color:#fff;font-weight:700;font-size:" + Math.round(size * 0.46) + "px;flex-shrink:0" }, f.logoUrl ? e("img", { src: f.logoUrl, alt: "Logo", style: "width:100%;height:100%;object-fit:cover;display:block" }) : logoChar)
  return e("div", {}, [
    e("div", { class: "panel site-info-edit" }, [
      e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "网站信息管理"), e("button", { class: "btn sm line site-reload-btn", onClick: vm.loadSiteInfo }, "重新加载")]),
      e("p", { style: "font-size:12.5px;color:#5A5F6B;margin:0 0 14px;line-height:1.75" }, "统一管理全站品牌信息：网站名称、Logo、标语与页脚文案。保存后 C 端（顶栏 Logo、首页大标题、页脚、浏览器标题、分享海报）与管理端（登录页、侧边栏、浏览器标题）立即生效，无需重新打包。"),
      e("div", { style: "display:flex;gap:22px;flex-wrap:wrap;align-items:flex-start" }, [
        e("div", { style: "flex:1;min-width:260px" }, [
          e("label", { class: "lbl" }, "网站名称 *"),
          e("input", { class: "inp site-name-inp", maxlength: 32, value: f.siteName, onInput: (ev) => f.siteName = ev.target.value, placeholder: "例如：活动中心" }),
          e("div", { style: "font-size:11.5px;color:#8A90A0;margin:4px 0 10px" }, "1-32 个字，显示在 C 端顶栏、管理端登录页/侧边栏/浏览器标题与分享海报。"),
          e("label", { class: "lbl" }, "网站标语"),
          e("input", { class: "inp site-tagline-inp", maxlength: 80, value: f.tagline, onInput: (ev) => f.tagline = ev.target.value, placeholder: "例如：发现值得参与的活动" }),
          e("div", { style: "font-size:11.5px;color:#8A90A0;margin:4px 0 10px" }, "显示在 C 端首页大标题、分享海报页脚与管理端登录页副标题。"),
          e("label", { class: "lbl" }, "页脚文案"),
          e("input", { class: "inp site-footer-inp", maxlength: 160, value: f.footerText, onInput: (ev) => f.footerText = ev.target.value, placeholder: "例如：活动中心 · 发现值得参与的活动" }),
          e("div", { style: "font-size:11.5px;color:#8A90A0;margin-top:4px" }, "显示在 C 端页面底部；留空则默认显示「网站名称 · 标语」。"),
        ]),
        e("div", { style: "width:300px;max-width:100%" }, [
          e("label", { class: "lbl" }, "Logo 图片"),
          e("div", { style: "display:flex;align-items:center;gap:12px;margin-bottom:10px" }, [
            logoBox(76, "site-logo-prev"),
            e("div", { style: "display:flex;gap:6px;flex-wrap:wrap" }, [
              e("button", { type: "button", class: "btn sm site-logo-upload-btn", onClick: vm.uploadSiteLogo }, "上传 Logo"),
              e("button", { type: "button", class: "btn sm line site-logo-clear-btn", onClick: () => f.logoUrl = "" }, "清除 Logo"),
            ]),
          ]),
          e("input", { class: "inp site-logo-url-inp", value: f.logoUrl, onInput: (ev) => f.logoUrl = ev.target.value, placeholder: "或粘贴 Logo 图片直链 https://…" }),
          e("div", { style: "font-size:11.5px;color:#8A90A0;margin-top:4px;line-height:1.7" }, "建议方形 Logo（≥128×128，PNG/WebP）。留空则使用网站名称首字作为图形标识；也可上传到本站或填写 https 图片直链。"),
        ]),
      ]),
      e("div", { style: "margin-top:16px;display:flex;gap:10px;align-items:center;flex-wrap:wrap" }, [
        e("button", { class: "btn site-save-btn", disabled: !!vm.siteSaving, onClick: vm.saveSiteInfo }, vm.siteSaving ? "保存中…" : "保存网站信息"),
        e("button", { class: "btn line site-reset-btn", onClick: () => { vm.siteForm.siteName = info.siteName; vm.siteForm.logoUrl = info.logoUrl; vm.siteForm.tagline = info.tagline; vm.siteForm.footerText = info.footerText } }, "重置为当前生效值"),
      ]),
    ]),
    e("div", { class: "panel site-preview-panel" }, [
      e("h3", { style: "margin-top:0" }, "效果预览（保存后全站生效）"),
      e("div", { class: "site-preview-bar", style: "display:flex;align-items:center;gap:10px;flex-wrap:wrap;padding:14px 16px;border:1px solid #EEF0F4;border-radius:12px;background:#F8FAFF" }, [
        logoBox(34, "site-preview-logo"),
        e("b", { style: "font-size:16px" }, f.siteName || "网站名称"),
        e("span", { style: "color:#6B7280;font-size:13px" }, f.tagline || ""),
        e("span", { style: "margin-left:auto;color:#8A90A0;font-size:12px" }, "页脚：" + (f.footerText || ((f.siteName || "活动中心") + " · " + (f.tagline || "")))),
      ]),
    ]),
  ]) }

function renderShell(vm) {
  const titles = { dashboard: "工作台概览", siteInfo: "网站信息", rewards: "活动奖励发放", notices: "通知发送", activities: "活动管理", activityEdit: vm.editingAct && vm.editingAct.id ? "编辑活动" : "新建活动", registrations: "报名管理", formDesign: vm.editingFormId ? "编辑共享表单" : "表单库管理", users: "用户管理与站点配置", docs: "报名专属文档库", vouchers: "活动凭证收集与审核", exports: "数据导出与双人复核", oss: "对象存储（OSS）配置", authConfig: "登录态有效期设置", msgSettings: "消息通道、模板与验证设置", policies: "协议政策管理（用户协议 / 隐私政策 / 报名协议）", audit: "安全审计日志" }
  let view
  switch (vm.menu) {
    case "dashboard": view = renderDashboard(vm); break
    case "siteInfo": view = renderSiteInfo(vm); break
    case "activities": view = renderActivities(vm); break
    case "activityEdit": view = renderActivityEdit(vm); break
    case "registrations": view = renderRegistrations(vm); break
    case "formDesign":
      view = vm.editingFormId
        ? h(FormDesigner, { key: vm.editingFormId, targetId: vm.editingFormId, categories: vm.formCats, onSaved: () => { vm.loadFormLibs(); vm.loadActivities() }, onBack: () => { const backTo = vm.editingFormBack; vm.editingFormBack = ""; if (backTo === "activityEdit") vm.menu = "activityEdit"; else { vm.editingFormId = ""; vm.loadFormLibs() } }, onToast: (t) => vm.toast(t) })
        : renderFormLibList(vm)
      break
    case "users": view = renderUsersView(vm); break
    case "docs": view = renderDocsView(vm); break
    case "vouchers": view = renderVouchersAdminView(vm); break
    case "authConfig": view = renderAuthConfig(vm); break
    case "msgSettings": view = renderMsgSettings(vm); break
    case "policies": view = renderPoliciesAdmin(vm); break
    case "exports": view = renderExports(vm); break
    case "oss": view = renderOss(vm); break
    case "rewards": view = renderRewardsAdmin(vm); break
    case "notices": view = renderNoticesAdmin(vm); break
    case "audit": view = renderAudit(vm); break
  }
  const menuItem = (it) => {
    const active = vm.menu === it.key || (it.key === "activities" && vm.menu === "activityEdit")
    return e("div", { class: "menu-item" + (active ? " on" : ""), "data-menu-key": it.key, onClick: () => vm.switchMenu(it.key) }, [
      e("span", { class: "menu-ico", innerHTML: MENU_ICONS[it.key] || "" }),
      e("span", { class: "menu-txt" }, it.label),
    ])
  }
  const menuDom = []
  for (const g of MENU_GROUPS) {
    const collapsed = !!(vm.menuCollapsed && vm.menuCollapsed[g.label])
    menuDom.push(e("div", { class: "menu-group-title" + (collapsed ? " collapsed" : ""), key: "g_" + g.label, onClick: () => vm.toggleMenuGroup(g.label) }, [
      e("span", {}, g.label), e("span", { class: "menu-group-caret" }, collapsed ? "▸" : "▾"),
    ]))
    if (!collapsed) for (const it of g.items) menuDom.push(menuItem(it))
  }
  return e("div", { class: "app-shell" },
    vm.drawerOpen ? e("div", { class: "side-mask", onClick: () => vm.drawerOpen = false }) : null,
    e("aside", { class: "sidebar" + (vm.drawerOpen ? " open" : "") }, [
      e("div", { class: "side-logo" }, e("div", { class: "brand-logo", style: "width:32px;height:32px;font-size:16px;border-radius:9px" }, vm.siteInfo.logoUrl ? e("img", { src: vm.siteInfo.logoUrl, alt: "logo" }) : (String(vm.siteInfo.siteName || "活").trim().slice(0, 1) || "活")), e("span", { class: "side-brand-name" }, (vm.siteInfo.siteName || "活动中心") + " 管理后台")),
      e("div", { class: "side-menu" }, menuDom.flat()),
      e("div", { class: "side-foot" }, "SM2 / SM4 国密保护已开启"),
    ].flat()),
    e("div", { class: "main-col" },
      e("header", { class: "topbar" },
        e("div", { class: "top-left" },
          e("button", { class: "burger btn sm line", onClick: () => vm.drawerOpen = !vm.drawerOpen, "aria-label": "菜单" }, "☰"),
          e("div", { class: "top-title" }, titles[vm.menu] || "后台")),
        e("div", { class: "top-right" },
          e("span", { class: "role-tag" }, roleLabelText(vm.me.role)),
          e("a", { href: "/", target: "_blank", class: "btn sm line" }, "C 端"),
          e("button", { class: "btn sm line", onClick: vm.doLogout }, "退出"))),
      e("div", { class: "content" }, view)),
    vm.toastMsg ? e("div", { class: "toast" }, vm.toastMsg) : null,
    vm.modal === "reveal" ? renderRevealModal(vm) : null,
    vm.quotaModal ? renderQuotaModal(vm) : null,
    vm.bindAct ? renderBindModal(vm) : null,
    vm.catModalOpen ? renderCategoryModal(vm) : null,
    vm.inlineDoc ? renderInlineDocModal(vm) : null,
    vm.docBindModal ? renderDocBindModal(vm) : null,
    vm.mediaPreview ? renderMediaPreviewModal(vm) : null)
}

function actEndMs(a) { return a.end_at ? new Date(a.end_at).getTime() : 0 }
function actStartMs(a) { return a.start_at ? new Date(a.start_at).getTime() : 0 }
function unitMinutes(u) { return u === "MIN" ? 1 : u === "HOUR" ? 60 : 1440 }
function cyclePreview(a) {
  const sMs = new Date(a.startAt).getTime(), eMs = new Date(a.endAt).getTime()
  const D = Math.round(Number(a.sessionVal || 0) * unitMinutes(a.sessionUnit)), R = Math.round(Number(a.restVal || 0) * unitMinutes(a.restUnit))
  const Lmin = D + R, spanMin = (eMs - sMs) / 60000
  const n = (D > 0 && Lmin > 0 && spanMin >= D) ? (Math.floor((spanMin - D) / Lmin) + 1) : 0
  const effN = (a.autoNext === false && n > 1) ? 1 : n
  const sessions = []
  for (let k = 0; k < Math.min(3, effN); k++) { const st = sMs + k * Lmin * 60000; sessions.push({ no: k + 1, s: fmtLocal(st), e: fmtLocal(st + D * 60000) }) }
  const lastEnd = effN > 0 ? sMs + (effN - 1) * Lmin * 60000 + D * 60000 : sMs
  const leftMin = Math.max(0, Math.round((eMs - lastEnd) / 60000))
  return { D, R, Lmin, n: effN, rawN: n, sessions, leftMin } }
/** 与后端 ActivityCycle.compute 同口径的前端状态推导（管理端列表卡片/分组/倒计时共用） */
function timeStateOf(a) {
  const now = Date.now(), s0 = actStartMs(a), e0 = actEndMs(a)
  const st = a.status
  const regS = a.reg_start_at ? new Date(a.reg_start_at).getTime() : 0, regE = a.reg_end_at ? new Date(a.reg_end_at).getTime() : e0
  const recur = Number(a.recur_enabled || 0) === 1
  const D = (Number(a.session_minutes) > 0 ? Number(a.session_minutes) : Math.max(1, (e0 - s0) / 60000)) * 60000
  const L = (D + Math.max(0, Number(a.rest_minutes || 0)) * 60000) || D
  const N0 = L > 0 && e0 - s0 >= D ? Math.floor((e0 - s0 - D) / L) + 1 : 0
  const N = Number(a.auto_next == null ? 1 : a.auto_next) === 1 ? N0 : Math.min(1, N0)
  let curS = s0, curE = e0, idx = 0, inS = now >= s0 && now < e0, rest = false, ended = now >= e0
  if (recur) {
    if (N === 0 || now >= e0) { ended = true; idx = Math.max(0, N - 1); curS = s0 + idx * L; curE = Math.min(e0, curS + D); inS = false }
    else if (now < s0) { curS = s0; curE = s0 + D; inS = false; ended = false }
    else { const k = Math.floor((now - s0) / L); if (k >= N) { ended = true; idx = N - 1; curS = s0 + idx * L; curE = curS + D; inS = false } else if (now < s0 + k * L + D) { idx = k; curS = s0 + k * L; curE = curS + D; inS = true } else if (k + 1 < N) { idx = k + 1; curS = s0 + (k + 1) * L; curE = curS + D; rest = true; inS = false } else { ended = true; idx = k; curS = s0 + k * L; curE = curS + D; inS = false } }
  }
  const regNS = !ended && regS > 0 && now < regS, regClosed = ended || now >= regE, regOpen = !ended && !regNS && !regClosed
  let phase = "REG_CLOSED_WAIT"
  if (ended) phase = "ENDED"; else if (inS) phase = "RUNNING"; else if (rest) phase = "RESTING"; else if (regNS) phase = "REG_NOT_STARTED"; else if (regOpen) phase = "REG_OPEN"
  let group = "done", pill = "已结束"
  if (st === "DRAFT" || st === "PENDING" || st === "ARCHIVED") { group = "draft"; pill = "草稿" }
  else if (st === "UNPUBLISHED") { group = "unpub"; pill = "已下架" }
  else if (ended || st === "ENDED") { group = "done"; pill = "已结束" }
  else if (inS) {
    group = (e0 - now) < 7 * 86400000 ? "soon" : "ongoing"
    pill = group === "soon" ? "即将完结" : "进行中"
    if (recur) pill = group === "soon" ? "本期将完结" : "本期进行中"
    if (regOpen) pill += "·可报名"
  } else if (rest) { group = "ongoing"; pill = regOpen ? "休息期·可报名" : "场间休息" }
  else { group = "upcoming"; pill = regOpen ? "报名中" : regNS ? "报名未开始" : "报名已截止·待开始" }
  return { group, pill, phase, now, curS, curE, regS, regE, regOpen, regNS, regClosed, ended, rest, inS, recur, N } }
function durText(ms) { const m = Math.max(0, Math.floor(ms / 60000)), d = Math.floor(m / 1440), h = Math.floor((m % 1440) / 60), mm = m % 60; return (d > 0 ? d + " 天 " : "") + (h > 0 ? h + " 小时 " : "") + mm + " 分钟" }
function classifyAct(a) { return timeStateOf(a).group }
function actPill(a) { return timeStateOf(a).pill }
function remainInfo(a) {
  const t = timeStateOf(a), g = t.group
  if (g === "soon" || g === "ongoing") {
    if (t.rest) return { text: (t.recur ? "距下期开始 " : "距开始 ") + durText(t.curS - t.now), cls: "color:#2F5BEA;font-weight:500", sub: t.regOpen ? ("报名进行中 · 距报名截止 " + durText(t.regE - t.now)) : "" }
    return { text: (t.recur ? "距本场结束 " : "距结束还剩 ") + durText(t.curE - t.now), cls: g === "soon" ? "color:#DC2626;font-weight:600" : "color:#D97706;font-weight:500", sub: t.regOpen && t.regE < t.curE ? ("报名开放中 · 距报名截止 " + durText(t.regE - t.now)) : (t.regOpen ? "当前仍可继续报名" : "") } }
  if (g === "upcoming") {
    if (t.regNS) return { text: "距报名开始 " + durText(t.regS - t.now), cls: "color:#6B7280", sub: "报名时间 " + fmtLocal(new Date(t.regS).toISOString()) }
    if (t.regOpen) return { text: "距报名截止 " + durText(t.regE - t.now), cls: "color:#059669;font-weight:600", sub: "距活动/首期开始 " + durText(t.curS - t.now) }
    return { text: "报名已截止 · 距开始 " + durText(t.curS - t.now), cls: "color:#2F5BEA", sub: "" } }
  if (g === "done") return { text: "活动已于 " + fmtLocal(a.end_at) + " 结束", cls: "color:#6B7280", sub: "" }
  if (g === "unpub") return { text: "已下架 · 前台暂不展示", cls: "color:#6B7280", sub: "" }
  return { text: "草稿未上线", cls: "color:#B45309", sub: "" } }
function canDeleteAct(a) { return classifyAct(a) !== "soon" && classifyAct(a) !== "ongoing" && classifyAct(a) !== "upcoming" }

function fullActActions(vm, a) {
  return [
    e("button", { class: "btn sm line full-add-btn", onClick: () => vm.openQuotaModal(a) }, "补充名额"),
    e("button", { class: "btn sm danger full-end-btn", onClick: () => vm.confirmEndAct(a) }, "提前结束活动"),
    e("button", { class: "btn sm ghost full-ignore-btn", onClick: () => vm.ignoreFull(a) }, "暂不处理（到期自动结束）"),
  ]
}
function renderFullRemindBox(vm, list, isDash) {
  const ignoredCnt = Object.keys(vm.fullIgnored || {}).length
  if (!list.length && !ignoredCnt) return null
  return e("div", { class: "panel full-remind-panel" + (isDash ? " dash-full-panel" : "") }, [
    e("div", { class: "panel-h" }, [
      e("h3", { style: "margin:0;color:#B45309" }, "⚠ 名额已满提醒（活动未结束）" + (list.length ? " · " + list.length + " 个" : "")),
      e("div", { style: "display:flex;gap:8px;flex-wrap:wrap" }, [
        ignoredCnt ? e("button", { class: "btn sm line full-restore-btn", onClick: vm.restoreFullIgnored }, "恢复已忽略提醒（" + ignoredCnt + "）") : null,
        isDash ? e("button", { class: "btn sm line", onClick: () => { vm.actFilter = "FULL"; vm.switchMenu("activities") } }, "查看全部名额已满 →") : e("button", { class: "btn sm line full-reload-btn", onClick: vm.loadActivities }, "刷新"),
      ]),
    ]),
    list.length ? e("p", { style: "font-size:12.5px;color:#7C4A03;margin:0 0 10px;line-height:1.7" }, "以下活动报名名额已满，但活动尚未结束。请决定是否补充名额、提前结束活动，或暂不处理让其到原定结束时间自动结束。") : e("p", { style: "font-size:12.5px;color:#6B7280;margin:0" }, "当前提醒已暂时忽略；点击「恢复已忽略提醒」可重新显示。"),
    list.map((a) => {
      const endMs = actEndMs(a), leftMs = endMs - Date.now()
      const remDays = Math.floor(leftMs / 86400000), remHours = Math.max(1, Math.round(leftMs / 3600000))
      const remTxt = leftMs > 0 ? (remDays >= 1 ? remDays + " 天" : remHours + " 小时") : ""
      const endTxt = endMs > 0 ? ("预计结束：" + fmtLocal(a.end_at) + (remTxt ? "（剩余约 " + remTxt + "）" : "")) : "结束时间待定"
      return e("div", { class: "full-remind-item", key: "fr_" + String(a.id), "data-act-id": String(a.id) }, [
        e("div", { class: "full-remind-info" }, [
          e("div", { class: "full-remind-title" }, [e("b", {}, a.title), e("span", { class: "full-mini-badge" }, "名额已满 · 活动未结束")]),
          e("div", { class: "full-remind-meta" }, "已用名额 " + a.quota_used + " / " + a.quota_total + " · " + endTxt),
        ]),
        e("div", { class: "full-remind-ops" }, fullActActions(vm, a)),
      ])
    }),
  ]) }
function renderQuotaModal(vm) {
  const m = vm.quotaModal; if (!m) return null
  const a = m.act || {}, left = Math.max(0, Number(a.quota_total || 0) - Number(a.quota_used || 0))
  return e("div", { class: "modal-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.closeQuotaModal() } },
    e("div", { class: "modal quota-modal", style: "max-width:480px" }, [
      e("h3", { style: "margin-top:0" }, "补充活动名额"),
      e("p", { style: "font-size:14px;color:#111827;margin:0 0 8px;font-weight:600" }, a.title || ""),
      e("p", { style: "font-size:13px;color:#5A5F6B;margin:0 0 12px" }, "当前名额：" + Number(a.quota_used || 0) + " / " + Number(a.quota_total || 0) + "（剩余 " + left + " 席）"),
      e("label", { class: "lbl" }, "本次增加的名额数量（1-100000）"),
      e("input", { type: "number", min: 1, max: 100000, class: "inp quota-add-inp", value: m.amount, onInput: (ev) => m.amount = ev.target.value }),
      e("p", { style: "font-size:12px;color:#6B7280;line-height:1.7;margin:8px 0 0" }, "补充后 total 名额立即增加；C 端通过实时同步（约 2 秒）自动刷新，若未结束且未到报名截止即可重新报名。写入操作审计。"),
      e("div", { style: "display:flex;gap:10px;margin-top:18px" }, [
        e("button", { class: "btn quota-add-submit", disabled: !!vm.quotaBusy, onClick: vm.submitQuotaModal }, vm.quotaBusy ? "提交中…" : "确认补充名额"),
        e("button", { class: "btn line quota-add-cancel", onClick: vm.closeQuotaModal }, "取消"),
      ]),
    ]))
}
function autoRefreshHint(vm) {
  return e("span", { class: "auto-refresh-hint", style: "font-size:11.5px;color:#8A90A0;white-space:nowrap" }, [
    "每 30 秒自动刷新 · 下次 ",
    e("b", { class: "auto-refresh-remain", style: "color:#2F5BEA" }, String(vm.autoRefreshRemain)),
    " 秒",
    vm.autoRefreshAt ? " · 上次 " + vm.autoRefreshAt : "",
  ])
}
function renderRewardsAdmin(vm) {
  const acts = vm.rewardEligibleActs ? vm.rewardEligibleActs() : []
  const meta = vm.rewardActMeta || {}
  const isPhys = meta.rewardType === "PHYSICAL"
  const sel = vm.rewardSel || []
  const cand = vm.rewardCand || []
  const grants = vm.rewardGrants || []
  const available = cand.filter((c) => !c.granted && (!isPhys || c.hasShipping))
  const allSelected = available.length > 0 && available.every((c) => sel.includes(String(c.userId)))
  return e("div", { class: "reward-admin-root" }, [
    e("div", { class: "panel" }, [
      e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "活动奖励发放"), e("div", { style: "display:flex;gap:8px;align-items:center;flex-wrap:wrap" }, [e("button", { class: "btn sm line", onClick: vm.loadRewardData }, "刷新"), autoRefreshHint(vm)])]),
      e("p", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.75;margin:0 0 10px" }, "从「报名审核通过」或「凭证审核通过」的用户中选择发放对象。虚拟奖励用富文本编辑内容（支持 {{code}} 占位 + 批量粘贴一人一码，每行一个按勾选顺序对应）；实物奖励展示并复制收件信息（查看写审计），发货时只需填写快递单号，用户端「我的奖励」可查看物流单号。发放成功会自动发送奖励通知邮件（用户未绑定邮箱或通道关闭则跳过）。"),
      e("div", { style: "display:flex;gap:10px;align-items:center;flex-wrap:wrap" }, [
        e("span", { style: "font-size:12.5px;color:#6B7280" }, "选择活动（已开启奖励）："),
        e("select", { class: "inp reward-act-sel", style: "width:auto;max-width:380px;padding:7px 10px", value: vm.rewardActivityId || "", onChange: (ev) => { vm.rewardActivityId = ev.target.value; vm.loadRewardData() } },
          [e("option", { value: "" }, "请选择活动")].concat(acts.map((a) => e("option", { value: String(a.id), key: String(a.id) }, a.title + "（" + (a.reward_type === "PHYSICAL" ? "实物奖励" : "虚拟奖励") + "：" + (a.reward_name || "") + "）")))),
        e("span", { style: "font-size:12.5px;color:#6B7280" }, "发放对象来源："),
        e("select", { class: "inp reward-source-sel", style: "width:auto;padding:7px 10px", value: vm.rewardSource, onChange: (ev) => { vm.rewardSource = ev.target.value; vm.loadRewardData() } }, [
          e("option", { value: "REG_APPROVED" }, "报名审核通过的用户"),
          e("option", { value: "VOUCHER_APPROVED" }, "凭证审核通过的用户"),
        ]),
      ]),
      !acts.length ? e("div", { class: "empty", style: "margin-top:12px" }, "还没有开启奖励的活动。请先到「活动管理 → 编辑活动 → 活动奖励设置」中勾选「在本系统发放奖励」，选择虚拟或实物奖励并填写奖励名称。") : null,
    ]),
    ...(vm.rewardActivityId && meta && meta.id ? [
      e("div", { class: "panel reward-meta-panel" }, [
        e("div", { style: "display:flex;gap:8px;align-items:center;flex-wrap:wrap" }, [
          e("b", { style: "font-size:15px" }, meta.title || ""),
          e("span", { class: "reward-type-pill " + (isPhys ? "phys" : "virt") }, (isPhys ? "实物奖励" : "虚拟奖励") + "：" + (meta.rewardName || "")),
          e("span", { class: "ag-sub" }, "待发放 " + available.length + " 人 · 已发放 " + grants.length + " 人"),
        ]),
      ]),
      e("div", { class: "panel reward-cand-panel" }, [
        e("div", { class: "panel-h" }, [
          e("h3", { style: "margin:0" }, "可发放用户（" + (vm.rewardSource === "VOUCHER_APPROVED" ? "凭证审核通过" : "报名审核通过") + "）"),
          e("div", { class: "ops", style: "display:flex;gap:8px;flex-wrap:wrap;align-items:center" }, [
            e("label", { style: "display:flex;align-items:center;gap:5px;font-size:12.5px;cursor:pointer" }, [e("input", { type: "checkbox", class: "reward-all-cb", checked: allSelected, disabled: !available.length, onChange: vm.toggleAllRewardUsers }), " 全选可发放（" + available.length + "）"]),
            isPhys ? e("button", { type: "button", class: "btn sm line reward-reveal-ship-btn", disabled: !sel.length, onClick: vm.revealRewardShipping }, "查看/复制收件信息（写审计）") : null,
          ]),
        ]),
        cand.length ? e("div", { class: "reward-cand-list" }, cand.map((c) => {
          const id = String(c.userId)
          const disabled = c.granted || (isPhys && !c.hasShipping)
          return e("label", { class: "reward-cand-row" + (c.granted ? " granted" : "") + (sel.includes(id) ? " selected" : ""), key: "r_c_" + id, "data-user-id": id }, [
            e("input", { type: "checkbox", class: "rw-cand-cb", checked: sel.includes(id), disabled, onChange: () => vm.toggleRewardUser(id) }),
            e("div", { class: "reward-cand-main" }, [
              e("div", {}, [e("b", {}, c.name || "用户"), e("span", { class: "ag-sub", style: "margin-left:8px" }, c.phone || ""), e("span", { class: "ag-sub", style: "margin-left:8px" }, c.emailMasked || "未绑定邮箱")]),
              isPhys ? e("div", { class: "reward-cand-sub" }, c.hasShipping ? ("收件：" + c.shippingBrief) : "未填写收件信息（无法发放实物奖励）") : null,
            ]),
            e("div", { class: "reward-cand-state" }, c.granted ? e("span", { class: "pill APPROVED" }, "已发放" + (c.trackingNo ? " · " + c.trackingNo : "")) : e("span", { class: "pill PENDING" }, "待发放")),
          ])
        })) : e("div", { class: "empty" }, vm.rewardSource === "VOUCHER_APPROVED" ? "该活动暂无凭证审核通过的用户" : "该活动暂无报名审核通过的用户"),
      ]),
      e("div", { class: "panel reward-grant-panel" }, [
        e("h3", { style: "margin-top:0" }, isPhys ? "发放实物奖励" : "编辑并发放虚拟奖励"),
        isPhys ? e("p", { style: "font-size:13px;color:#5A5F6B;line-height:1.8;margin:0 0 10px" }, "勾选上方用户后点击「发放奖励」即创建实物奖励发放记录（待发货），系统会标记已获得实物奖励并发送奖励通知邮件；随后在下方已发放列表中填写快递单号，保存后自动标记已发货并发送含单号的发货邮件。发货前请先点击上方「查看/复制收件信息（写审计）」获取收件人、电话与地址。")
        : e("div", {}, [
            e("p", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.75;margin:0 0 8px" }, "富文本内容会按每位用户单独保存并显示在 C 端「我的奖励」中；如需一人一码，请在内容中加入 {{code}} 占位符，并在下方按上方勾选顺序每行粘贴一个兑换码（人数需一致）；不加 {{code}} 则所有人收到同一份内容。"),
            e("div", { class: "reward-preset-wrap" }, [
              e("div", { class: "reward-preset-hd" }, [
                e("strong", { style: "font-size:13.5px;color:#1F2937" }, "快捷模板库（点击卡片一键套用，套用后仍可自由修改字体/颜色/排版）"),
                e("span", { class: "rp-code-flag " + ((vm.rewardTpl || "").indexOf("{{code}}") >= 0 ? "has-code" : "no-code") }, (vm.rewardTpl || "").indexOf("{{code}}") >= 0 ? "含 {{code}} · 一人一码（下方需填兑换码）" : "不含 {{code}} · 统一内容"),
              ]),
              e("div", { class: "reward-preset-group-lbl" }, "带 {{code}} 模板（每位用户收到自己的专属码）"),
              e("div", { class: "reward-preset-grid" }, REWARD_PRESETS.filter((rp) => rp.withCode).map((rp) => e("button", { type: "button", class: "reward-preset-card code-card-preset", "data-preset-key": rp.key, onClick: () => { vm.rewardTpl = rp.html; vm.rewardMsg = ""; toast("已套用「" + rp.name + "」模板，请在下方填入对应数量的兑换码后发放") } }, [
                e("div", { class: "rp-card-top" }, [e("strong", { class: "rp-card-name" }, rp.name), e("span", { class: "rp-card-badge code" }, "{{code}}")]),
                e("div", { class: "rp-card-desc" }, rp.desc),
              ]))),
              e("div", { class: "reward-preset-group-lbl" }, "不带 {{code}} 模板（所有人收到相同的统一内容/链接说明）"),
              e("div", { class: "reward-preset-grid" }, REWARD_PRESETS.filter((rp) => !rp.withCode).map((rp) => e("button", { type: "button", class: "reward-preset-card plain-card-preset", "data-preset-key": rp.key, onClick: () => { vm.rewardTpl = rp.html; vm.rewardMsg = ""; toast("已套用「" + rp.name + "」模板（统一内容），确认后即可勾选用户发放") } }, [
                e("div", { class: "rp-card-top" }, [e("strong", { class: "rp-card-name" }, rp.name), e("span", { class: "rp-card-badge plain" }, "统一内容")]),
                e("div", { class: "rp-card-desc" }, rp.desc),
              ]))),
            ]),
            h(RichEditor, { key: "reward_tpl_editor", modelValue: vm.rewardTpl, "onUpdate:modelValue": (v) => { vm.rewardTpl = v } }),
            e("div", { style: "margin-top:10px" }, [
              e("label", { class: "lbl" }, "一人一码兑换码（选填；仅当模板包含 {{code}} 时填写）"),
              e("textarea", { class: "inp reward-codes-ta", rows: 4, style: "font-family:monospace", value: vm.rewardCodes, onInput: (ev) => vm.rewardCodes = ev.target.value, placeholder: "每行一个兑换码，按上方勾选顺序一一对应；例如：\nACCAFE-0001\nACCAFE-0002" }),
            ]),
          ]),
        e("div", { style: "margin-top:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap" }, [
          e("button", { type: "button", class: "btn reward-grant-btn", disabled: !!vm.rewardBusy || !sel.length, onClick: vm.grantRewards }, vm.rewardBusy ? "发放中…" : "发放奖励给选中用户（" + sel.length + "）"),
          vm.rewardMsg ? e("span", { class: "auth-ok reward-msg", style: "font-size:12.5px;color:#15803D" }, "✓ " + vm.rewardMsg) : null,
        ]),
      ]),
      vm.rewardShipping ? e("div", { class: "panel reward-shipping-panel" }, [
        e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "收件信息（已写入审计日志）"), e("button", { type: "button", class: "btn sm line reward-ship-close-btn", onClick: vm.closeRewardShipping }, "关闭")]),
        e("p", { style: "font-size:12.5px;color:#6B7280;margin:0 0 8px" }, "以下为本次查看的完整收件信息（敏感信息，请勿外传）；可逐条复制后粘贴到快递下单页面。"),
        (vm.rewardShipping.items || []).map((it) => e("div", { class: "reward-ship-item", key: "rsh_" + it.userId }, [
          e("div", { class: "reward-ship-info" }, [
            e("div", {}, [e("b", {}, it.receiver || "—"), e("span", { style: "margin-left:10px;font-family:monospace" }, it.phone || "")]),
            e("div", { style: "font-size:13px;color:#4B5563;line-height:1.7" }, (it.address || "") + "　邮编：" + (it.postalCode || "")),
          ]),
          e("button", { type: "button", class: "btn sm line reward-ship-copy-btn", onClick: () => vm.copyRewardShipText(it) }, "复制收件信息"),
        ])),
      ]) : null,
      e("div", { class: "panel reward-grants-panel" }, [
        e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "已发放列表（" + grants.length + "）"), e("button", { class: "btn sm line", onClick: vm.loadRewardData }, "刷新")]),
        grants.length ? e("div", { class: "tbl-wrap" }, e("table", { class: "tbl reward-grants-table" }, [
          e("thead", {}, e("tr", {}, ["用户", "联系方式", "奖励", "虚拟内容/快递单号", "状态", "邮件", "操作"].map((h) => e("th", { key: h }, h)))),
          e("tbody", {}, grants.map((g) => e("tr", { key: "rg_" + g.id, class: "reward-grant-row", "data-grant-id": String(g.id) }, [
            e("td", {}, g.userName || "用户"),
            e("td", { style: "font-size:12px" }, g.emailMasked || "—"),
            e("td", {}, (g.rewardType === "PHYSICAL" ? "实物 · " : "虚拟 · ") + (g.rewardName || "")),
            e("td", {}, g.rewardType === "VIRTUAL"
              ? e("div", {}, [e("span", { class: "mono", style: "font-size:12px;color:#5B21B6" }, g.code ? ("兑换码 " + g.code) : "统一内容已发放")])
              : e("div", { style: "display:flex;gap:6px;align-items:center;flex-wrap:wrap" }, [
                  e("input", { class: "inp rw-tracking-inp", style: "width:180px;padding:5px 8px;font-size:12px", value: g.trackingNo || "", placeholder: "填写快递单号", onInput: (ev) => g.trackingNo = ev.target.value }),
                  e("button", { type: "button", class: "btn sm line rw-tracking-save-btn", onClick: () => vm.saveRewardTracking(g) }, g.trackingNo ? "更新单号" : "保存单号"),
                ])),
            e("td", {}, e("span", { class: "pill " + (g.status === "SHIPPED" ? "APPROVED" : "PENDING") }, g.status === "SHIPPED" ? "已发货" : (g.status === "PENDING_SHIP" ? "待发货" : "已发放"))),
            e("td", { style: "font-size:12px;color:" + (g.emailed ? "#16A34A" : "#9CA3AF") }, g.emailed ? "已发送" : "未发送"),
            e("td", {}, e("button", { type: "button", class: "btn sm line rw-resend-btn", onClick: () => vm.resendRewardNotice(g) }, "重发通知")),
          ]))),
        ])) : e("div", { class: "empty" }, "该活动还没有发放过奖励"),
      ]),
    ] : [])
  ]) }

function renderNoticesAdmin(vm) {
  const scenes = [["NEW_ACTIVITY", "新活动上线"], ["QUOTA_ADDED", "名额补充"], ["ACTIVITY_END", "活动结束"], ["ACTIVITY_START", "活动开始（手动补发）"]]
  const sc = vm.noticeScene || "NEW_ACTIVITY"
  const needUsers = sc === "NEW_ACTIVITY" || vm.noticeAudience === "SELECTED"
  const users = vm.noticeEligibleUsers ? vm.noticeEligibleUsers() : []
  const usel = vm.noticeUserSel || []
  const pv = vm.noticePreview
  const audOpts = sc === "NEW_ACTIVITY" ? [["SELECTED", "手动选择已绑定邮箱的用户"]]
    : sc === "QUOTA_ADDED" ? [["ACTIVITY_VALID", "该活动有效报名用户（排除已取消/已驳回）"], ["ACTIVITY_CANCELLED", "该活动曾取消 / 被驳回的报名用户（可通知重新报名）"], ["SELECTED", "手动选择已绑定邮箱的用户"]]
    : [["ACTIVITY_VALID", "该活动有效报名用户（排除已取消/已驳回）"], ["SELECTED", "手动选择已绑定邮箱的用户"]]
  return e("div", { class: "notice-admin-root" }, [
    e("div", { class: "panel" }, [
      e("h3", { style: "margin-top:0" }, "公告类通知发送（手动触发）"),
      e("p", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.8;margin:0 0 10px" }, "报名审核、凭证审核、活动开始、奖励发放已自动发送邮件；本页用于新活动上线、名额补充、活动结束等公告类通知。先预览收件人与邮件效果，确认后再发送；每次发送都会写入通知发送记录。模板可在「消息与验证 → 消息模板管理」中编辑。"),
      e("div", { class: "capsules notice-scene-btns" }, scenes.map(([k, l]) => e("button", { class: "capsule notice-scene-btn" + (sc === k ? " on" : ""), key: "nsc_" + k, onClick: () => vm.noticeSceneChanged(k) }, l))),
      e("div", { style: "display:flex;gap:10px;align-items:center;flex-wrap:wrap;margin:10px 0" }, [
        e("span", { style: "font-size:12.5px;color:#6B7280" }, "选择活动："),
        e("select", { class: "inp notice-act-sel", style: "width:auto;max-width:360px;padding:7px 10px", value: vm.noticeActId || "", onChange: (ev) => { vm.noticeActId = ev.target.value; vm.noticePreview = null } },
          [e("option", { value: "" }, "请选择活动")].concat((vm.activities || []).map((a) => e("option", { value: String(a.id), key: String(a.id) }, a.title + "（" + actStatusLabel(a.status, false) + "）")))),
        e("span", { style: "font-size:12.5px;color:#6B7280" }, "收件人范围："),
        e("select", { class: "inp notice-audience-sel", style: "width:auto;max-width:340px;padding:7px 10px", value: vm.noticeAudience, disabled: sc === "NEW_ACTIVITY", onChange: (ev) => vm.noticeAudienceChanged(ev.target.value) }, audOpts.map(([v, l]) => e("option", { value: v, key: v }, l))),
      ]),
      needUsers ? e("div", { class: "notice-user-picker" }, [
        e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;margin-bottom:6px" }, [
          e("span", { style: "font-size:12.5px;color:#374151;font-weight:600" }, "勾选已绑定邮箱的用户（" + users.length + " 人可选，已选 " + usel.length + " 人）"),
          e("label", { style: "display:flex;align-items:center;gap:5px;font-size:12.5px;cursor:pointer" }, [e("input", { type: "checkbox", class: "notice-all-users-cb", checked: users.length > 0 && users.every((u) => usel.includes(String(u.id))), disabled: !users.length, onChange: vm.toggleAllNoticeUsers }), " 全选/取消"]),
        ]),
        users.length ? e("div", { class: "notice-user-list" }, users.map((u) => {
          const id = String(u.id)
          const nm = (u.extra && u.extra.nickname) || ("用户 " + id.slice(-6))
          return e("label", { class: "notice-user-row", key: "nu_" + id, "data-user-id": id }, [
            e("input", { type: "checkbox", class: "notice-user-cb", checked: usel.includes(id), onChange: () => vm.toggleNoticeUser(id) }),
            e("span", {}, nm), e("span", { class: "ag-sub", style: "margin-left:6px" }, u.email || ""), e("span", { class: "ag-sub", style: "margin-left:6px" }, u.phone || ""),
          ])
        })) : e("div", { class: "empty" }, "暂无已绑定邮箱的用户（可先加载或让用户绑定邮箱）"),
      ]) : null,
      e("div", { style: "margin-top:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap" }, [
        e("button", { type: "button", class: "btn line notice-preview-btn", onClick: vm.previewNotice }, "预览收件人与邮件效果"),
        e("button", { type: "button", class: "btn notice-send-btn", disabled: !!vm.noticeBusy || !vm.noticeActId, onClick: vm.sendNoticeNow }, vm.noticeBusy ? "发送中…" : "确认并发送通知"),
        vm.noticeMsg ? e("span", { class: "notice-msg", style: "font-size:12.5px;color:#15803D" }, "✓ " + vm.noticeMsg) : null,
      ]),
    ]),
    pv ? e("div", { class: "panel notice-preview-panel" }, [
      e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "邮件预览 · " + (scenes.find((x) => x[0] === pv.scene) || ["", pv.scene])[1]), e("span", { class: "ag-sub" }, "收件人 " + pv.total + " 人 · 有邮箱 " + pv.withEmail + " 人 · 无邮箱将跳过 " + pv.noEmail + " 人")]),
      e("div", { class: "tpl-preview-subject" }, "邮件标题：" + (pv.subject || "")),
      pv.recipients && pv.recipients.length ? e("div", { class: "notice-recipients-chips" }, pv.recipients.slice(0, 60).map((r) => e("span", { class: "notice-recipient-chip" + (r.hasEmail ? "" : " no-mail"), key: "nr_" + r.userId }, r.name + (r.hasEmail ? "（" + r.emailMasked + "）" : "（无邮箱，将跳过）"))).concat(pv.recipients.length > 60 ? [e("span", { class: "ag-sub" }, "… 共 " + pv.recipients.length + " 人")] : [])) : null,
      e("div", { class: "tpl-email-preview-wrap" }, e("div", { class: "tpl-email-preview notice-preview-html", innerHTML: pv.html || "" })),
    ]) : null,
  ]) }

function renderDashboard(vm) {
  const acts = vm.activities || [], regs = vm.regs || [], vs = vm.vouchers || []
  const gCount = { soon: 0, ongoing: 0, upcoming: 0, done: 0, unpub: 0, draft: 0 }
  for (let i = 0; i < acts.length; i++) { const k = classifyAct(acts[i]); gCount[k] = (gCount[k] || 0) + 1 }
  const activeRegs = [], pendRegsArr = [], pendVArr = []
  for (let i = 0; i < regs.length; i++) { const r = regs[i]; if (r.status !== "CANCELLED") activeRegs.push(r); if (r.status === "PENDING") pendRegsArr.push(r) }
  for (let j = 0; j < vs.length; j++) if (vs[j].status === "PENDING") pendVArr.push(vs[j])
  const nowD = new Date(); nowD.setHours(0, 0, 0, 0)
  const buckets = []
  for (let i = 13; i >= 0; i--) { const d = new Date(nowD.getTime() - i * 86400000); buckets.push({ t: d.getTime(), label: (d.getMonth() + 1) + "/" + d.getDate(), count: 0 }) }
  for (let k = 0; k < activeRegs.length; k++) {
    const r = activeRegs[k], t = r.createdAt ? new Date(r.createdAt).getTime() : 0
    if (!t) continue
    const d = new Date(t); d.setHours(0, 0, 0, 0)
    for (let bi = 0; bi < buckets.length; bi++) { if (buckets[bi].t === d.getTime()) { buckets[bi].count++; break } }
  }
  let maxV = 1
  for (let bi = 0; bi < buckets.length; bi++) if (buckets[bi].count > maxV) maxV = buckets[bi].count
  const bars = []
  for (let bi = 0; bi < buckets.length; bi++) {
    const b = buckets[bi], pctH = b.count > 0 ? Math.max(12, Math.round(b.count / maxV * 100)) : 4
    bars.push(e("div", { class: "css-bar-col", key: "day_" + bi, title: b.label + " 报名 " + b.count },
      e("div", { class: "css-bar-val" }, b.count > 0 ? String(b.count) : ""),
      e("div", { class: "css-bar-track" }, e("i", { class: "css-bar-i" + (b.count > 0 ? "" : " zero"), style: "height:" + pctH + "%" })),
      e("div", { class: "css-bar-lbl" }, b.label)))
  }
  const trendChart = e("div", { class: "css-bar-chart" }, bars)
  const segs = [["进行中/未开始", gCount.soon + gCount.ongoing + gCount.upcoming, "#2F5BEA"], ["已完成", gCount.done, "#10B981"], ["已下架", gCount.unpub, "#9CA3AF"], ["草稿", gCount.draft, "#F59E0B"]]
  const totalA = acts.length || 1
  const barParts = []
  for (let i = 0; i < segs.length; i++) if (segs[i][1] > 0) barParts.push(e("i", { key: "seg_" + i, style: "width:" + (segs[i][1] / totalA * 100) + "%;background:" + segs[i][2] }))
  const legend = []
  for (let i = 0; i < segs.length; i++) legend.push(e("span", { class: "tag dash-leg", key: "leg_" + i }, e("i", { class: "dash-dot", style: "background:" + segs[i][2] }), segs[i][0] + " " + segs[i][1]))
  const catMap = {}
  for (let i = 0; i < acts.length; i++) { const k = acts[i].category || "其他"; catMap[k] = (catMap[k] || 0) + 1 }
  const catEntries = Object.keys(catMap).map((k) => [k, catMap[k]]).sort((x, y) => y[1] - x[1]).slice(0, 5)
  let catMax = 1
  for (let i = 0; i < catEntries.length; i++) if (catEntries[i][1] > catMax) catMax = catEntries[i][1]
  const catRows = []
  for (let i = 0; i < catEntries.length; i++) {
    const [k, n] = catEntries[i]
    catRows.push(e("div", { class: "dash-cat-row", key: "dc_" + i },
      e("div", { class: "dash-cat-h" }, e("span", {}, k), e("b", {}, n + " 场")),
      e("div", { class: "dash-cat-track" }, e("i", { style: "width:" + Math.round(n / catMax * 100) + "%" }))))
  }
  const soonAll = []
  for (let i = 0; i < acts.length; i++) if (classifyAct(acts[i]) === "soon") soonAll.push(acts[i])
  soonAll.sort((x, y) => actEndMs(x) - actEndMs(y))
  const soonList = []
  for (let i = 0; i < Math.min(5, soonAll.length); i++) {
    const a = soonAll[i]
    soonList.push(e("div", { class: "kv", key: "soon_" + String(a.id), style: "cursor:pointer", onClick: () => vm.editActivity(a) }, e("span", { style: "font-size:13px" }, a.title), e("b", { style: "color:#D97706;font-size:12px;white-space:nowrap" }, remainInfo(a).text)))
  }
  const fullList = vm.fullVisibleList || [], fullIgnoredCnt = Object.keys(vm.fullIgnored || {}).length
  return e("div", { class: "dash-root" },
    renderFullRemindBox(vm, fullList, true),
    fullIgnoredCnt && !fullList.length ? e("div", { style: "margin:0 0 12px;font-size:12.5px;color:#6B7280" }, "有 " + fullIgnoredCnt + " 条名额已满提醒已被暂时忽略（到期自动结束） ", e("button", { class: "btn sm line full-restore-inline", onClick: vm.restoreFullIgnored }, "恢复提醒")) : null,
    e("div", { class: "kpi-grid" },
      e("div", { class: "kpi", onClick: () => vm.switchMenu("activities") }, e("div", { class: "l" }, "活动总数"), e("div", { class: "n" }, acts.length)),
      e("div", { class: "kpi", onClick: () => { vm.actFilter = "ALL"; vm.switchMenu("activities") } }, e("div", { class: "l" }, "即将完结（<7天）"), e("div", { class: "n", style: "color:#D97706" }, gCount.soon)),
      e("div", { class: "kpi", onClick: () => vm.switchMenu("registrations") }, e("div", { class: "l" }, "有效报名人次"), e("div", { class: "n", style: "color:#2F5BEA" }, activeRegs.length)),
      e("div", { class: "kpi", onClick: () => { vm.vFilterStatus = "PENDING"; vm.switchMenu("vouchers") } }, e("div", { class: "l" }, "待审核凭证"), e("div", { class: "n", style: "color:#DC2626" }, pendVArr.length))),
    e("div", { class: "panel" },
      e("div", { class: "panel-h" }, e("h3", {}, "待办与快捷操作"), e("button", { class: "btn sm", onClick: vm.newActivity }, "+ 新建活动")),
      e("div", { class: "capsules" },
        e("button", { class: "capsule blue", onClick: () => { vm.regFilter = "PENDING"; vm.switchMenu("registrations") } }, "待审核报名 " + pendRegsArr.length + " 条 →"),
        e("button", { class: "capsule blue", onClick: () => { vm.vFilterStatus = "PENDING"; vm.switchMenu("vouchers") } }, "待审核凭证 " + pendVArr.length + " 条 →"),
        e("button", { class: "capsule blue", onClick: () => vm.switchMenu("activities") }, "即将完结活动 " + gCount.soon + " 个 →"),
        (fullList.length || fullIgnoredCnt) ? e("button", { class: "capsule blue full-pending-capsule", style: "background:#FFFBEB;color:#B45309;font-weight:600", onClick: () => { vm.actFilter = "FULL"; vm.switchMenu("activities") } }, "名额已满（未结束）" + fullList.length + " 个 →") : null)),
    e("div", { class: "panel" }, e("div", { class: "panel-h" }, e("h3", {}, "近 14 天报名趋势"), e("span", { class: "ag-sub" }, "按报名创建日期统计")), trendChart),
    e("div", { class: "grid-edit dash-two-col" },
      e("div", { class: "panel" }, e("h3", { style: "margin-top:0" }, "活动状态与类型分布"),
        e("div", { class: "dash-seg-bar" }, barParts), e("div", { class: "capsules" }, legend),
        e("div", { class: "dash-sub-h" }, "活动类型分布 Top 5"), catRows.length ? e("div", {}, catRows) : e("div", { class: "ag-sub" }, "暂无活动")),
      e("div", { class: "panel" }, e("div", { class: "panel-h" }, e("h3", { style: "margin:0" }, "即将完结提醒"), e("button", { class: "btn sm line", onClick: () => vm.switchMenu("activities") }, "全部活动 →")),
        soonList.length ? e("div", {}, soonList) : e("div", { class: "ag-sub" }, "当前没有 7 天内即将结束的活动"))))
}
function renderActivities(vm) {
  const now = Date.now()
  const groupDefs = [
    { k: "soon", t: "① 即将完结的活动", sub: "剩余小于 7 天，越快结束越靠前" },
    { k: "ongoing", t: "② 正在进行的活动", sub: "已开始且剩余 7 天以上" },
    { k: "upcoming", t: "③ 还未开始的活动", sub: "按开始时间先后排序" },
    { k: "done", t: "④ 已完成的活动", sub: "已结束或已过期，可直接删除清理" },
    { k: "unpub", t: "⑤ 已下架活动", sub: "前台不可见，可重新编辑或删除" },
    { k: "draft", t: "⑥ 草稿箱活动", sub: "草稿 / 待审核 / 归档" },
  ]
  const buckets = { soon: [], ongoing: [], upcoming: [], done: [], unpub: [], draft: [] }
  const list = vm.filteredActs
  for (let i = 0; i < list.length; i++) { const item = list[i]; buckets[classifyAct(item)].push(item) }
  buckets.soon.sort((x, y) => actEndMs(x) - actEndMs(y))
  buckets.ongoing.sort((x, y) => actEndMs(x) - actEndMs(y))
  buckets.upcoming.sort((x, y) => actStartMs(x) - actStartMs(y))
  buckets.done.sort((x, y) => actEndMs(y) - actEndMs(x))

  const statusButtons = []
  const sc = [["ALL","全部状态"],["PUBLISHED","已发布"],["FULL","名额已满(未结束)"],["DRAFT","草稿"],["UNPUBLISHED","已下架"],["ENDED","已结束"]]
  for (let i = 0; i < sc.length; i++) statusButtons.push(e("button", { class: "capsule" + (vm.actFilter === sc[i][0] ? " on" : ""), key: "st_" + sc[i][0], onClick: (ev) => { vm.actFilter = sc[i][0] } }, sc[i][1]))

  const catButtons = [e("button", { class: "capsule blue" + (vm.actCatFilter === "ALL" ? " on" : ""), key: "cat_all", onClick: () => { vm.actCatFilter = "ALL" } }, "全部类型")]
  const cats = vm.catOptionsIndented()
  for (let i = 0; i < cats.length; i++) catButtons.push(e("button", { class: "capsule blue" + (String(vm.actCatFilter) === String(cats[i].id) ? " on" : ""), key: "cat_" + cats[i].id, onClick: () => { vm.actCatFilter = cats[i].id } }, cats[i].label))

  const panels = []
  for (let gi = 0; gi < groupDefs.length; gi++) {
    const gd = groupDefs[gi], items = buckets[gd.k]
    if (!items.length) continue
    const cards = []
    for (let ci = 0; ci < items.length; ci++) {
      const a = items[ci]
      const stKey = "crd_" + String(a.id)
      const stText = actPill(a)
      const ri = remainInfo(a)
      const canPub = (a.status === "DRAFT" || a.status === "PENDING" || a.status === "UNPUBLISHED") && actEndMs(a) > now
      const canUnpub = a.status === "PUBLISHED" && actEndMs(a) > now
      const delBtn = canDeleteAct(a) ? e("button", { class: "btn sm danger act-del-btn", onClick: () => vm.deleteAct(a) }, "删除") : null
      const thumb = a.cover_url ? e("img", { class: "agc-thumb", src: a.cover_url }) : e("div", { class: "agc-thumb" })
      const topRow = e("div", { class: "agc-top" }, thumb, e("div", { class: "agc-title-wrap" }, e("div", { class: "agc-title" }, a.title), e("div", { class: "agc-tags" }, e("span", { class: "cat-mini" }, a.category || "其他"), isFullActiveAct(a) ? e("span", { class: "tag-full-mini" }, "名额已满·未结束") : null)), e("span", { class: "pill " + a.status }, stText))
      const opsRow = e("div", { class: "ops", style: "margin-top:10px" },
        e("button", { class: "btn sm line", onClick: () => vm.editActivity(a) }, "编辑"),
        e("button", { class: "btn sm ghost", onClick: () => vm.openBindForm(a) }, "表单(" + Number(a.field_count || 0) + ")"),
        e("button", { class: "btn sm line", onClick: () => { vm.regActId = String(a.id); vm.switchMenu("registrations") } }, "报名"),
        canPub ? e("button", { class: "btn sm okb", onClick: () => vm.transitionAct(a, "publish") }, "发布") : null,
        canUnpub ? e("button", { class: "btn sm line", onClick: () => vm.transitionAct(a, "unpublish") }, "下架") : null,
        delBtn)
      const tsX = timeStateOf(a)
      const perMsX = Math.max(60000, (Number(a.session_minutes || 1) + Number(a.rest_minutes || 0)) * 60000)
      const noX = tsX.recur ? (Math.floor((tsX.curS - actStartMs(a)) / perMsX) + 1) : 1
      cards.push(e("div", { class: "act-gcard", key: stKey }, topRow, [
        e("div", { class: "agc-meta agc-time-line" }, "报名时间：" + (a.reg_start_at ? fmtLocal(a.reg_start_at) : "不限开始") + " 至 " + (a.reg_end_at ? fmtLocal(a.reg_end_at) : "活动结束")),
        e("div", { class: "agc-meta agc-time-line" }, (tsX.recur ? "整场区间：" : "活动时间：") + fmtLocal(a.start_at) + " 至 " + (a.end_at ? fmtLocal(a.end_at) : "—")),
        tsX.recur ? e("div", { class: "agc-meta", style: "color:#2F5BEA" }, "第 " + noX + " 期时段：" + fmtLocal(new Date(tsX.curS).toISOString()) + " 至 " + fmtLocal(new Date(tsX.curE).toISOString())) : null,
        e("div", { class: "agc-meta", style: isFullActiveAct(a) ? "color:#D97706;font-weight:600" : "" }, "名额：" + a.quota_used + "/" + a.quota_total + (isFullActiveAct(a) ? "（已满）" : "")),
        Number(a.reward_enabled || 0) === 1 ? e("div", { class: "agc-meta", style: "color:#7C3AED;font-weight:600" }, "🎁 奖励：" + (a.reward_name || "未命名") + "（" + (a.reward_type === "PHYSICAL" ? "实物" : "虚拟") + "）") : null,
        e("div", { class: "agc-remain", style: ri.cls }, ri.text),
        ri.sub ? e("div", { class: "agc-meta", style: "color:#059669;font-size:12px" }, ri.sub) : null,
        isFullActiveAct(a) ? (vm.fullIgnored && vm.fullIgnored[String(a.id)]
          ? e("div", { class: "act-full-ignored-tip", style: "margin-top:8px;font-size:12px;color:#6B7280;display:flex;align-items:center;gap:6px;flex-wrap:wrap" }, [ e("span", {}, "名额已满（已选择暂不处理）"), e("button", { class: "btn sm line full-card-restore-btn", onClick: () => vm.restoreFullIgnored() }, "恢复提醒") ])
          : e("div", { class: "act-full-card-box" }, [
              e("div", { class: "full-card-tip" }, "名额已满且活动未结束，请决定补充名额、提前结束或到期自动结束："),
              e("div", { class: "full-card-ops" }, fullActActions(vm, a)),
            ])) : null,
        opsRow]))
    }
    panels.push(e("div", { class: "act-group-block", key: "grp_" + gd.k },
      e("div", { class: "act-group-head" }, e("b", {}, gd.t), e("span", { class: "ag-count" }, items.length), e("span", { class: "ag-sub" }, gd.sub)),
      e("div", { class: "act-group-grid" }, cards)))
  }

  const headerPanel = e("div", { class: "panel" },
    e("div", { class: "panel-h" },
      e("h3", { style: "margin:0" }, "活动管理（按优先级分组排序）"),
      e("div", { class: "act-search-row" },
        e("input", { class: "inp search-inp", placeholder: "搜索标题 / 编码", value: vm.actSearch, onInput: (ev) => vm.actSearch = ev.target.value }),
        e("button", { class: "btn line cat-mgr-btn", onClick: () => { vm.catScope = "ACTIVITY"; vm.catModalOpen = true; vm.loadCategories() } }, "分类管理"),
        e("button", { class: "btn new-act-btn", onClick: vm.newActivity }, "+ 新建活动"))),
    e("div", { class: "act-cat-row" }, e("span", { class: "row-lbl" }, "活动类型"), e("div", { class: "capsules cat-scroll" }, catButtons)),
    e("div", { class: "act-cat-row" }, e("span", { class: "row-lbl" }, "状态筛选"), e("div", { class: "capsules cat-scroll" }, statusButtons)))

  const result = [headerPanel]
  const fbox = renderFullRemindBox(vm, vm.fullVisibleList || [], false)
  if (fbox) result.push(fbox)
  if (!panels.length) result.push(e("div", { class: "panel empty" }, "暂无符合条件的活动"))
  else for (let i = 0; i < panels.length; i++) result.push(panels[i])
  return e("div", { class: "act-root" }, result)
}

// 自定义日期时间选择器（替代原生 datetime-local：修复原生弹层超出屏幕底部无法下滑/翻页的问题；支持时/分/秒独立滚动列、步进按钮、直接输入、视口内自动翻转定位）
function parseDtLocal(v) {
  if (!v) return null
  const m = String(v).trim().replace("T", " ").match(/^(\d{4})-(\d{1,2})-(\d{1,2})(?:\s+(\d{1,2}):(\d{1,2})(?::(\d{1,2}))?)?$/)
  if (!m) return null
  const y = Number(m[1]), mo = Number(m[2]), d = Number(m[3]), h = Number(m[4] || 0), mi = Number(m[5] || 0), sec = Number(m[6] || 0)
  if (mo < 1 || mo > 12 || d < 1 || d > 31 || h > 23 || mi > 59 || sec > 59) return null
  const dt = new Date(y, mo - 1, d, h, mi, sec)
  if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) return null
  return { y, m: mo, d, h, mi, s: sec }
}
const DateTimePicker = {
  props: { modelValue: { type: String, default: "" }, inputClass: { type: String, default: "" }, placeholder: { type: String, default: "YYYY-MM-DD HH:mm:ss" } },
  emits: ["update:modelValue"],
  setup(props, { emit }) {
    const rootEl = ref(null), popEl = ref(null), open = ref(false), textVal = ref(""), editingText = ref(false)
    const init = new Date()
    const viewY = ref(init.getFullYear()), viewM = ref(init.getMonth() + 1)
    const cur = reactive({ y: init.getFullYear(), m: init.getMonth() + 1, d: init.getDate(), h: 9, mi: 0, s: 0 })
    const pos = reactive({ top: 0, left: 0, maxH: 460 })
    let hourColEl = null, minColEl = null, secColEl = null, rafId = 0

    const fmtCanon = (o) => (o.y + "-" + pad(o.m) + "-" + pad(o.d) + "T" + pad(o.h) + ":" + pad(o.mi) + ":" + pad(o.s))
    const fmtDisp = (o) => (o.y + "-" + pad(o.m) + "-" + pad(o.d) + " " + pad(o.h) + ":" + pad(o.mi) + ":" + pad(o.s))
    function syncFromProp() {
      const p = parseDtLocal(props.modelValue)
      textVal.value = p ? fmtDisp(p) : (props.modelValue || "")
      if (p) { Object.assign(cur, p); viewY.value = p.y; viewM.value = p.m }
    }
    watch(() => props.modelValue, () => { if (!editingText.value) syncFromProp() }, { immediate: true })

    function emitCur() { textVal.value = fmtDisp(cur); emit("update:modelValue", fmtCanon(cur)) }

    function updatePos() {
      if (!open.value || !rootEl.value) return
      const r = rootEl.value.getBoundingClientRect()
      const vw = window.innerWidth || document.documentElement.clientWidth || 1024
      const vh = window.innerHeight || document.documentElement.clientHeight || 768
      const W = Math.min(316, Math.max(260, vw - 16))
      pos.maxH = Math.max(220, vh - 16)
      pos.left = Math.max(8, Math.min(r.left, vw - W - 8))
      const popH = (popEl.value && popEl.value.offsetHeight) || 432
      const effH = Math.min(popH, pos.maxH)
      let top = r.bottom + 6
      if (r.bottom + 6 + effH > vh - 8) {
        top = (r.top - 6 - effH >= 8) ? (r.top - 6 - effH) : 8
      }
      pos.top = Math.max(8, Math.min(top, Math.max(8, vh - 8 - effH)))
    }
    function schedulePos() {
      if (!open.value) return
      if (rafId) cancelAnimationFrame(rafId)
      rafId = requestAnimationFrame(() => { rafId = 0; updatePos() })
    }
    function scrollColsToCur() {
      const pairs = [[hourColEl, cur.h], [minColEl, cur.mi], [secColEl, cur.s]]
      for (const [el, idx] of pairs) {
        if (el) { const ch = el.clientHeight || 126; el.scrollTop = Math.max(0, idx * 28 - ch / 2 + 14) }
      }
    }
    async function openPop() {
      if (open.value) return
      const p = parseDtLocal(props.modelValue)
      if (p) { Object.assign(cur, p); viewY.value = p.y; viewM.value = p.m }
      else { const n = new Date(); Object.assign(cur, { y: n.getFullYear(), m: n.getMonth() + 1, d: n.getDate(), h: n.getHours(), mi: n.getMinutes(), s: n.getSeconds() }); viewY.value = cur.y; viewM.value = cur.m }
      open.value = true
      updatePos()
      await nextTick()
      updatePos()
      scrollColsToCur()
    }
    function closePop() { open.value = false; editingText.value = false }

    function pickDay(dObj) {
      cur.y = dObj.y; cur.m = dObj.m; cur.d = dObj.d
      viewY.value = dObj.y; viewM.value = dObj.m
      emitCur()
    }
    function pickTime(part, val, closeAfter) {
      cur[part] = val
      emitCur()
      if (closeAfter) closePop()
    }
    function shiftMonth(delta) {
      const d = new Date(viewY.value, viewM.value - 1 + delta, 1)
      viewY.value = d.getFullYear(); viewM.value = d.getMonth() + 1
    }
    function stepTime(part, delta) {
      const max = part === "h" ? 24 : 60
      cur[part] = (cur[part] + delta + max) % max
      emitCur()
    }
    function setNow() {
      const n = new Date()
      Object.assign(cur, { y: n.getFullYear(), m: n.getMonth() + 1, d: n.getDate(), h: n.getHours(), mi: n.getMinutes(), s: n.getSeconds() })
      viewY.value = cur.y; viewM.value = cur.m
      emitCur(); scrollColsToCur()
    }
    function clearVal() { textVal.value = ""; emit("update:modelValue", ""); closePop() }

    function commitText() {
      const raw = String(textVal.value || "").trim()
      if (!raw) { if (props.modelValue) emit("update:modelValue", ""); return }
      const p = parseDtLocal(raw)
      if (p) { Object.assign(cur, p); viewY.value = p.y; viewM.value = p.m; textVal.value = fmtDisp(cur); if (fmtCanon(cur) !== props.modelValue) emit("update:modelValue", fmtCanon(cur)) }
      else { const old = parseDtLocal(props.modelValue); textVal.value = old ? fmtDisp(old) : "" }
    }
    function onInpInput(ev) {
      editingText.value = true
      textVal.value = ev.target.value
      const p = parseDtLocal(textVal.value)
      if (p) { Object.assign(cur, p); viewY.value = p.y; viewM.value = p.m; emit("update:modelValue", fmtCanon(cur)) }
    }

    const calDays = computed(() => {
      const y = viewY.value, m = viewM.value
      const first = new Date(y, m - 1, 1)
      const start = new Date(y, m - 1, 1 - ((first.getDay() + 6) % 7))
      const nowD = new Date()
      const out = []
      for (let i = 0; i < 42; i++) {
        const d = new Date(start.getFullYear(), start.getMonth(), start.getDate() + i)
        out.push({ y: d.getFullYear(), m: d.getMonth() + 1, d: d.getDate(), inMonth: d.getMonth() === m - 1, today: d.getFullYear() === nowD.getFullYear() && d.getMonth() === nowD.getMonth() && d.getDate() === nowD.getDate(), sel: d.getFullYear() === cur.y && d.getMonth() + 1 === cur.m && d.getDate() === cur.d })
      }
      return out
    })
    const years = computed(() => {
      const base = new Date().getFullYear(), set = new Set()
      for (let y = base - 3; y <= base + 5; y++) set.add(y)
      set.add(cur.y)
      return Array.from(set).sort((a, b) => a - b)
    })

    function onDocDown(ev) {
      if (open.value && rootEl.value && !rootEl.value.contains(ev.target)) { commitText(); closePop() }
    }
    function onDocKey(ev) {
      if (!open.value) return
      if (ev.key === "Escape") { ev.stopPropagation(); commitText(); closePop() }
    }
    function onWinScroll(ev) {
      if (!open.value) return
      if (popEl.value && ev.target && ev.target !== document && popEl.value.contains(ev.target)) return
      schedulePos()
    }

    onMounted(() => {
      document.addEventListener("mousedown", onDocDown)
      document.addEventListener("keydown", onDocKey)
      window.addEventListener("resize", schedulePos)
      window.addEventListener("scroll", onWinScroll, true)
    })
    onUnmounted(() => {
      if (rafId) cancelAnimationFrame(rafId)
      document.removeEventListener("mousedown", onDocDown)
      document.removeEventListener("keydown", onDocKey)
      window.removeEventListener("resize", schedulePos)
      window.removeEventListener("scroll", onWinScroll, true)
    })

    const timeCol = (part, label, max, elSetter) => e("div", { class: "dtp-col dtp-col-" + part }, [
      e("div", { class: "dtp-col-head" }, [
        e("button", { type: "button", class: "dtp-step-btn dtp-step-up", title: label + "加一", onMousedown: (ev) => ev.preventDefault(), onClick: (ev) => { ev.stopPropagation(); stepTime(part, 1); scrollColsToCur() } }, "▲"),
        e("span", {}, label),
        e("button", { type: "button", class: "dtp-step-btn dtp-step-down", title: label + "减一", onMousedown: (ev) => ev.preventDefault(), onClick: (ev) => { ev.stopPropagation(); stepTime(part, -1); scrollColsToCur() } }, "▼"),
      ]),
      e("div", { class: "dtp-col-list", ref: (el) => elSetter(el), onWheel: (ev) => ev.stopPropagation() },
        Array.from({ length: max }, (_, i) => e("div", {
          class: "dtp-ti" + (cur[part] === i ? " on" : ""), key: part + "_" + i, "data-val": String(i),
          onMousedown: (ev) => ev.preventDefault(),
          onClick: (ev) => { ev.stopPropagation(); pickTime(part, i, false) },
          onDblclick: (ev) => { ev.stopPropagation(); pickTime(part, i, true) },
        }, pad(i)))),
    ])

    return () => e("div", { class: "dtp-root", ref: rootEl }, [
      e("div", { class: "dtp-input-wrap" }, [
        e("input", {
          type: "text", class: "inp dtp-input " + (props.inputClass || ""), value: textVal.value,
          placeholder: props.placeholder, autocomplete: "off", "aria-label": "日期时间",
          onFocus: () => { openPop() },
          onClick: () => { openPop() },
          onInput: onInpInput,
          onBlur: () => { editingText.value = false; commitText() },
          onKeydown: (ev) => { if (ev.key === "Enter") { ev.preventDefault(); commitText(); closePop() } else if (ev.key === "Escape") { closePop() } else if (ev.key === "ArrowDown") { ev.preventDefault(); openPop() } },
        }),
        e("button", { type: "button", class: "dtp-icon-btn dtp-cal-btn", title: "打开日期时间选择器", tabindex: "-1", onMousedown: (ev) => ev.preventDefault(), onClick: (ev) => { ev.stopPropagation(); open.value ? closePop() : openPop() } },
          e("svg", { viewBox: "0 0 24 24", width: 16, height: 16, fill: "none", stroke: "currentColor", "stroke-width": 1.8, "stroke-linecap": "round", "stroke-linejoin": "round" }, [e("rect", { x: 3, y: 5, width: 18, height: 16, rx: 2 }), e("path", { d: "M16 3v4M8 3v4M3 11h18" })])),
      ]),
      open.value ? e("div", { class: "dtp-pop", ref: popEl, style: { top: pos.top + "px", left: pos.left + "px", maxHeight: pos.maxH + "px" }, onClick: (ev) => ev.stopPropagation() }, [
        e("div", { class: "dtp-hd" }, [
          e("button", { type: "button", class: "dtp-hd-btn dtp-prev-m", title: "上个月", onClick: () => shiftMonth(-1) }, "‹"),
          e("div", { class: "dtp-hd-title" }, [
            e("select", { class: "dtp-sel dtp-year-sel", value: viewY.value, onChange: (ev) => { viewY.value = Number(ev.target.value) } }, years.value.map((y) => e("option", { value: y, key: "y" + y }, y + "年"))),
            e("select", { class: "dtp-sel dtp-month-sel", value: viewM.value, onChange: (ev) => { viewM.value = Number(ev.target.value) } }, Array.from({ length: 12 }, (_, i) => e("option", { value: i + 1, key: "m" + i }, (i + 1) + "月"))),
          ]),
          e("button", { type: "button", class: "dtp-hd-btn dtp-next-m", title: "下个月", onClick: () => shiftMonth(1) }, "›"),
        ]),
        e("div", { class: "dtp-week" }, ["一", "二", "三", "四", "五", "六", "日"].map((w) => e("span", { key: "w" + w }, w))),
        e("div", { class: "dtp-grid" }, calDays.value.map((d) => e("div", {
          class: "dtp-day" + (d.inMonth ? "" : " muted") + (d.today ? " today" : "") + (d.sel ? " sel" : ""), key: d.y + "_" + d.m + "_" + d.d, onClick: () => pickDay(d),
        }, String(d.d)))),
        e("div", { class: "dtp-time-wrap" }, [
          e("div", { class: "dtp-cols" }, [
            timeCol("h", "时", 24, (el) => { hourColEl = el }),
            timeCol("mi", "分", 60, (el) => { minColEl = el }),
            timeCol("s", "秒", 60, (el) => { secColEl = el }),
          ]),
          e("div", { class: "dtp-hint" }, "时 / 分 / 秒 列可上下滚动，或用 ▲▼ 微调；双击时间项直接选定"),
        ]),
        e("div", { class: "dtp-ft" }, [
          e("button", { type: "button", class: "dtp-ft-btn dtp-now-btn", onClick: setNow }, "此刻"),
          e("button", { type: "button", class: "dtp-ft-btn dtp-clear-btn", onClick: clearVal }, "清空"),
          e("button", { type: "button", class: "dtp-ft-btn primary dtp-ok-btn", onClick: () => { commitText(); emitCur(); closePop() } }, "确定"),
        ]),
      ]) : null,
    ])
  }
}

function renderActivityEdit(vm) {
  const a = vm.editingAct
  if (!a) return e("div", {})
  const dt = (label, key, cls) => e("div", { class: "fld" }, e("label", { class: "lbl", style: "margin-top:0" }, label), h(DateTimePicker, { modelValue: a[key] || "", "onUpdate:modelValue": (v) => { a[key] = v }, inputClass: cls || "", placeholder: "点击选择，或直接输入日期时间" }))
  const uploadCover = () => { vm.uploadCoverBusy = true; triggerPickImage((url) => { a.coverUrl = url; vm.uploadCoverBusy = false; vm.toast("封面已上传") }) }
  const applyCoverUrl = () => { const u = String(a.coverUrl || "").trim(); if (!u) { vm.toast("请先填写图床图片链接"); return } if (!/^https:\/\/[^\s"'<>]+$/i.test(u)) { vm.toast("图床图片链接需以 https:// 开头"); return } a.coverUrl = u; vm.toast("已使用图床链接作为头图，保存活动后生效") }
  const catSelect = e("div", { class: "fld" }, e("label", { class: "lbl", style: "margin-top:0" }, "活动分类（来自分类树，最多三级）"),
    e("select", { class: "inp act-cat-sel", value: a.categoryId || "", onChange: (ev) => { a.categoryId = ev.target.value; const found = vm.categories.find((c) => String(c.id) === ev.target.value); a.category = found ? found.name : a.category } },
      e("option", { value: "" }, "请选择分类…"),
      vm.catOptionsIndented().map((o) => e("option", { value: o.id, key: o.id }, o.label))))
  const scopeCard = e("div", { class: "panel" },
    e("h3", { style: "margin-top:0" }, "站点活动范围（必选项）"),
    e("p", { style: "font-size:12.5px;color:#5A5F6B;margin:0 0 10px" }, "无站点活动向所有人开放；站点专属活动仅限绑定了对应站点账号的用户报名（系统自动校验站点一致性）。"),
    e("label", { class: "scope-opt" }, e("input", { type: "radio", name: "scopeRadio", class: "scope-pub", checked: a.scopeType === "PUBLIC", onChange: () => a.scopeType = "PUBLIC" }), " 无站点活动（公开活动）"),
    e("label", { class: "scope-opt" }, e("input", { type: "radio", name: "scopeRadio", class: "scope-site", checked: a.scopeType === "SITE", onChange: () => a.scopeType = "SITE" }), " 站点专属活动"),
    a.scopeType === "SITE" ? e("div", { class: "site-checks" },
      vm.sites.length ? vm.sites.filter((s) => Number(s.status) === 1).map((s) => e("label", { class: "site-cb-label", key: s.id },
        e("input", { type: "checkbox", class: "site-cb", value: String(s.id), checked: (a.siteIds || []).includes(String(s.id)), onChange: () => vm.toggleSiteId(s.id) }), " " + s.name)) : e("div", { style: "font-size:12.5px;color:#D97706;padding:8px 0" }, "暂无可用站点，请先在左侧「用户与站点 → 站点管理」新增站点。")) : null)
  const voucherCard = e("div", { class: "panel" }, [
    e("div", { class: "panel-h" }, [
      e("h3", { style: "margin:0" }, "活动凭证与凭证表单"),
      e("span", { class: "tag" + (a.voucherEnabled ? " lock" : "") }, a.voucherEnabled ? "已开启" : "未开启"),
    ]),
    e("label", { class: "voucher-lbl" },
      e("input", { type: "checkbox", class: "voucher-toggle", checked: !!a.voucherEnabled, onChange: (ev) => a.voucherEnabled = ev.target.checked }),
      " 此活动需要用户上传活动凭证（文字、图片、视频等）"),
    a.voucherEnabled ? (() => {
      const vForms = (vm.formLibs || []).filter((f) => f.kind === "VOUCHER")
      const curF = vForms.find((f) => String(f.id) === String(a.voucherFormId || ""))
      return e("div", { class: "voucher-bind-box", style: "background:#F8FAFF;border:1px solid rgba(47,91,234,.16);border-radius:12px;padding:12px;margin-bottom:12px" }, [
        e("label", { class: "lbl", style: "margin-top:0" }, "绑定凭证表单（1 个活动对应 1 套凭证字段，表单可被多活动共用）"),
        e("select", { class: "inp voucher-form-bind-sel", style: "margin-bottom:8px", value: a.voucherFormId || "", onChange: (ev) => { a.voucherFormId = ev.target.value || null; a.voucherFormOpen = false } }, [
          e("option", { value: "" }, "暂不指定（保存活动时自动创建默认凭证表单）"),
        ].concat(vForms.map((f) => e("option", { value: String(f.id), key: String(f.id) }, f.name + "（v" + (f.version || 1) + "）")))),
        e("div", { style: "font-size:12.5px;margin-bottom:10px;color:" + (curF ? "#059669" : "#B45309") },
          curF ? ("当前已选凭证表单：" + curF.name + "（" + vForms.length + " 套凭证表单可选）") : "当前尚未指定具体凭证表单，可点击下方「新建并设计」立即生成并选字段，或保存活动时自动生成。"),
        e("div", { style: "display:flex;gap:8px;flex-wrap:wrap;margin-bottom:10px" }, [
          e("button", { type: "button", class: "btn sm line voucher-new-form-btn", onClick: () => vm.createEditorVoucherForm(true) }, "+ 新建凭证表单并设计"),
          a.voucherFormId ? e("button", { type: "button", class: "btn sm voucher-design-toggle-btn", onClick: () => a.voucherFormOpen = !a.voucherFormOpen }, a.voucherFormOpen ? "收起凭证设计器" : "就地设计凭证字段 →") : null,
        ]),
        a.voucherFormOpen && a.voucherFormId ? e("div", { class: "voucher-inline-designer" }, [
          h(FormDesigner, { key: "vf_inline_" + a.voucherFormId, targetId: a.voucherFormId, backLabel: "← 收起凭证设计器", onSaved: () => { vm.loadFormLibs() }, onBack: () => a.voucherFormOpen = false, onToast: (t) => vm.toast(t) }),
        ]) : null,
        e("p", { style: "font-size:11.5px;color:#6B7280;margin:4px 0 12px;line-height:1.55" }, "提示：上方设计器里点「保存表单」会立即保存该凭证表单字段；「绑定关系 + 下方窗口/审核规则」请点击页面最顶部「保存草稿」或「保存并发布」写入活动。"),
        e("label", { class: "lbl", style: "margin-top:4px" }, "凭证提交时间窗口"),
        e("select", { class: "inp voucher-window-sel", value: a.voucherWindow || "AFTER_REG", onChange: (ev) => a.voucherWindow = ev.target.value }, [
          e("option", { value: "AFTER_REG" }, "报名成功后至活动结束均可提交（报名后即可交）"),
          e("option", { value: "ACTIVITY_TIME" }, "仅限正式活动时间窗口内提交（与活动时间一致）"),
        ]),
        e("label", { class: "voucher-lbl", style: "margin-top:10px" }, [
          e("input", { type: "checkbox", class: "voucher-need-ap-cb", checked: !!a.voucherNeedApproved, onChange: (ev) => a.voucherNeedApproved = ev.target.checked }),
          " 须报名审核通过后才允许提交凭证（不勾则报名成功即可交）",
        ]),
      ]) })() : e("p", { style: "font-size:12px;color:#6B7280;margin:6px 0 0" }, "勾选上方开关后，这里会显示凭证表单选择、新建与内嵌字段设计器。"),
  ])
  const editRuleCard = e("div", { class: "panel" }, [
    e("h3", { style: "margin-top:0" }, "提交后修改规则（二次审核）"),
    e("p", { style: "font-size:12.5px;color:#5A5F6B;margin:0 0 10px;line-height:1.65" }, "控制用户报名/提交凭证后是否还能修改、允许修改几次。修改成功后状态会自动回到「待审核」，需管理员再次审核；被驳回的报名/凭证可修改重提（不占凭证修改次数）。"),
    e("label", { class: "voucher-lbl", style: "display:block;margin-bottom:4px" }, [
      e("input", { type: "checkbox", class: "reg-edit-enabled-cb", checked: a.regEditEnabled !== false, onChange: (ev) => a.regEditEnabled = ev.target.checked }),
      " 允许用户修改报名信息（提交后）",
    ]),
    a.regEditEnabled !== false ? e("div", { class: "fld", style: "margin-bottom:6px" }, [
      e("label", { class: "lbl", style: "margin-top:0" }, "报名信息最多可修改次数（1-20）"),
      e("input", { type: "number", min: 1, max: 20, class: "inp reg-edit-max-inp", value: a.regEditMax, onInput: (ev) => a.regEditMax = ev.target.value }),
    ]) : null,
    e("p", { style: "font-size:11.5px;color:#8A90A0;margin:2px 0 12px;line-height:1.6" }, "报名信息修改截止：报名截止时间前（未设置报名截止则至活动结束前）。每次保存修改计 1 次。"),
    e("div", { style: "border-top:1px dashed #E5E7EB;margin:10px 0 10px;padding-top:10px" }),
    e("label", { class: "voucher-lbl", style: "display:block;margin-bottom:4px" }, [
      e("input", { type: "checkbox", class: "voucher-edit-enabled-cb", checked: a.voucherEditEnabled !== false, onChange: (ev) => a.voucherEditEnabled = ev.target.checked }),
      " 允许用户修改已上传的活动凭证（提交后）",
    ]),
    a.voucherEditEnabled !== false ? e("div", { class: "fld", style: "margin-bottom:6px" }, [
      e("label", { class: "lbl", style: "margin-top:0" }, "凭证最多可修改次数（1-20）"),
      e("input", { type: "number", min: 1, max: 20, class: "inp voucher-edit-max-inp", value: a.voucherEditMax, onInput: (ev) => a.voucherEditMax = ev.target.value }),
    ]) : null,
    e("p", { style: "font-size:11.5px;color:#8A90A0;margin:2px 0 0;line-height:1.6" }, "凭证修改截止：凭证收集结束（活动结束 / 当前场次结束）前。每次修改提交计 1 次并回到「待审核」。被驳回的凭证可修改后重提，不占修改次数。"),
  ])
  const docList = (a.docIds || [])
  const editCatOpts = [e("option", { value: "ALL" }, "全部文档分类")].concat(vm.docCatOptions().map((o) => e("option", { value: o.id, key: o.id }, o.label)))
  const qCatOpts = [e("option", { value: "" }, "归入分类（可选）")].concat(vm.docCatOptions().map((o) => e("option", { value: o.id, key: o.id }, o.label)))
  const docRowsToShow = vm.actDocOptionsForFilter
  const docCard = e("div", { class: "panel act-doc-card" }, [
    e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "报名专属富文文档"), e("span", { class: "tag lock" }, "已选 " + docList.length + " / 5")]),
    e("p", { style: "font-size:12px;color:#6B7280;margin:0 0 10px" }, "绑定后只有报名用户可见；最多 5 个。可直接在下方新建并当场写正文，无需切换菜单。"),
    e("div", { style: "background:#F8FAFF;border:1px dashed rgba(47,91,234,.25);border-radius:10px;padding:10px;margin-bottom:10px" }, [
      e("div", { style: "font-size:12.5px;font-weight:600;color:#2F5BEA;margin-bottom:6px" }, "+ 就地新建并绑定到此活动"),
      e("input", { class: "inp doc-quick-title", style: "margin-bottom:6px;padding:8px 10px", placeholder: "输入新专属文档标题", value: vm.docQuickTitle, onInput: (ev) => vm.docQuickTitle = ev.target.value }),
      e("div", { style: "display:flex;gap:6px;flex-wrap:wrap" }, [
        e("select", { class: "inp doc-quick-cat", style: "flex:1;min-width:130px;padding:8px", value: vm.docQuickCat, onChange: (ev) => vm.docQuickCat = ev.target.value }, qCatOpts),
        e("button", { class: "btn sm doc-quick-create", disabled: docList.length >= 5, onClick: vm.quickCreateAndBindDoc }, "新建并自动绑定"),
      ]),
    ]),
    e("select", { class: "inp doc-edit-cat-filter", style: "padding:7px 10px;margin-bottom:8px;font-size:12.5px", value: vm.docEditFilterCat, onChange: (ev) => vm.docEditFilterCat = ev.target.value }, editCatOpts),
    docRowsToShow.length ? docRowsToShow.map((d) => e("div", { class: "doc-cb-row", key: d.id, style: "display:flex;align-items:center;justify-content:space-between;gap:8px" }, [
      e("label", { style: "display:flex;align-items:center;gap:6px;flex:1;cursor:pointer;font-size:13px" }, [
        e("input", { type: "checkbox", class: "mdoc-cb", checked: docList.includes(String(d.id)), disabled: !docList.includes(String(d.id)) && docList.length >= 5, onChange: () => vm.toggleDocSel(d.id) }),
        e("span", {}, d.title + (d.category_name ? "（" + d.category_name + "）" : "")),
      ]),
      e("button", { class: "btn sm line doc-inline-edit", onClick: () => vm.openInlineDoc(d) }, "编辑正文"),
    ])) : e("div", { style: "font-size:12.5px;color:#8A90A0;padding:6px 0" }, "该分类下暂无文档，可用上方就地新建。"),
  ])
  const formOpts = [e("option", { value: "" }, a.id ? "不绑定（暂不开放报名）" : "自动创建基础报名表单（默认）")].concat(
    vm.formLibs.filter((f) => (f.kind || "REGISTER") === "REGISTER").map((f) => e("option", { value: String(f.id), key: f.id }, f.name + "（" + Number(f.field_count || 0) + " 个字段 · 被 " + Number(f.used_count || 0) + " 活动使用）")))
  const formCard = e("div", { class: "panel act-form-card" },
    e("div", { class: "panel-h" }, e("h3", {}, "绑定的报名表单"),
      e("button", { class: "btn sm ghost", disabled: !a.form_template_id, onClick: () => vm.editFormLib(a.form_template_id) }, a.form_template_id ? "编辑字段 →" : (a.id ? "未绑定" : "尚未选择"))),
    e("p", { style: "font-size:13px;color:#5A5F6B;margin:0 0 10px;line-height:1.7" }, a.id ? ("当前表单：" + (a.form_name || "未命名") + " · " + Number(a.field_count || 0) + " 个字段") : (a.form_template_id ? ("已选表单：" + (a.form_name || "未命名") + " · " + Number(a.field_count || 0) + " 个字段；保存活动后绑定该表单") : "可从表单库中手动选择已有报名表单进行绑定；不选择则保存时自动创建并绑定基础报名表单。")),
    e("select", { class: "inp act-form-sel", value: a.form_template_id || "", onChange: (ev) => {
      const fid = ev.target.value
      if (a.id) { vm.bindCurrentEditorForm(fid); return }
      a.form_template_id = fid || null
      const f = (vm.formLibs || []).find((x) => String(x.id) === String(fid))
      a.form_name = f ? f.name : ""; a.field_count = f ? Number(f.field_count || 0) : 0
    } }, formOpts),
    e("div", { style: "font-size:12px;color:#8A90A0;margin-top:6px;line-height:1.6" }, a.id ? "更换后立即生效；同一表单可被多个活动共用，需要独立字段请先在表单库复制一份。" : "同一个表单可被多个活动共用；需要独立字段时可先保存活动，再到「表单库管理」复制表单。"))
  const rewardCard = e("div", { class: "panel reward-config-card" }, [
    e("h3", { style: "margin-top:0" }, "活动奖励设置"),
    e("p", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.7;margin:0 0 10px" }, "开启后奖励名称会显示在活动首页卡片与活动详情页；奖励发放请到后台「活动奖励发放」中操作。"),
    e("label", { class: "scope-opt" }, [
      e("input", { type: "checkbox", class: "reward-enabled-cb", checked: !!a.rewardEnabled, onChange: (ev) => a.rewardEnabled = ev.target.checked }),
      e("b", {}, "在本系统发放奖励"),
    ]),
    a.rewardEnabled ? e("div", { style: "margin-top:8px" }, [
      e("label", { class: "lbl" }, "奖励类型"),
      e("select", { class: "inp reward-type-sel", value: a.rewardType || "VIRTUAL", onChange: (ev) => a.rewardType = ev.target.value }, [
        e("option", { value: "VIRTUAL" }, "虚拟奖励（后台用富文本编辑内容，可设置一人一码 {{code}}）"),
        e("option", { value: "PHYSICAL" }, "实物奖励（报名时必填收件信息，后台发货只需上传快递单号）"),
      ]),
      e("label", { class: "lbl" }, "奖励名称 *（显示在活动首页卡片与活动详情）"),
      e("input", { class: "inp reward-name-inp", maxlength: 64, value: a.rewardName || "", onInput: (ev) => a.rewardName = ev.target.value, placeholder: "例如：春日限定咖啡礼盒 / 5 元额度卡" }),
      e("div", { style: "font-size:12px;color:#8A90A0;margin-top:6px;line-height:1.7" }, a.rewardType === "PHYSICAL" ? "选择实物奖励后，C 端报名页会自动增加必填「收件信息」区块（收件人、收件电话、省市区县三级联动、详细地址、邮编自动匹配可修改）；收件信息加密存储，后台发货时填写快递单号即可，用户可在「我的奖励」查看物流单号。" : "选择虚拟奖励后，在「活动奖励发放」中可用富文本撰写奖励内容；支持 {{code}} 占位符 + 批量粘贴一人一码（每行一个，按勾选顺序对应）；用户可在个人中心「我的奖励」查看，并会收到奖励发放邮件。"),
    ]) : null,
  ])
  const ruleCard = e("div", { class: "panel" }, [
    e("h3", { style: "margin-top:0" }, "周期活动与参与次数限制"),
    e("label", { class: "scope-opt" }, [
      e("input", { type: "checkbox", class: "recur-enabled-cb", checked: !!a.recurEnabled, onChange: (ev) => a.recurEnabled = ev.target.checked }),
      e("b", {}, "周期活动（按固定周期重复开展）"),
    ]),
    a.recurEnabled ? (() => {
      const cp = cyclePreview(a)
      const uSel = (uk) => e("select", { class: "inp " + uk + "-unit", style: "width:auto;padding:7px 8px", value: a[uk + "Unit"] || "DAY", onChange: (ev) => a[uk + "Unit"] = ev.target.value }, [e("option", { value: "DAY" }, "天"), e("option", { value: "HOUR" }, "小时"), e("option", { value: "MIN" }, "分钟")])
      const nInp = (vk, cls) => e("input", { type: "number", min: 0, step: "any", class: "inp " + cls, style: "width:80px;padding:7px 10px", value: a[vk], onInput: (ev) => a[vk] = ev.target.value })
      return e("div", { class: "recur-box", style: "background:#F8FAFF;padding:12px;border-radius:10px;margin-bottom:10px" }, [
        e("div", { style: "font-size:12.5px;color:#5A5F6B;margin-bottom:8px" }, "整场总区间取上方「活动开始 ~ 活动结束」（第 1 期从活动开始时刻起算）；周期步长 L = 单场持续 + 场间休息，不足一整期的零头不排残期。"),
        e("div", { style: "display:flex;gap:6px;align-items:center;flex-wrap:wrap;margin-bottom:8px" }, [
          e("span", { style: "font-size:13px;font-weight:600" }, "单场持续"), nInp("sessionVal", "sess-val"), uSel("session"),
          e("span", { style: "font-size:13px;margin-left:8px;font-weight:600" }, "场间休息"), nInp("restVal", "rest-val"), uSel("rest"),
          e("span", { style: "font-size:12px;color:#6B7280" }, "（0 = 不休息）"),
        ]),
        e("label", { class: "lbl", style: "margin-top:4px" }, "周期报名方式（每期截止规则）"),
        e("select", { class: "inp cycle-reg-mode-sel", style: "margin-bottom:8px", value: a.cycleRegMode || "UNIFIED", onChange: (ev) => a.cycleRegMode = ev.target.value }, [
          e("option", { value: "UNIFIED" }, "全周期统一报名窗口（报一次名，共用上方报名时间）"),
          e("option", { value: "PER_CYCLE" }, "每期独立报名截止（每期在当期开场前自动截止，进行中可报下一期）"),
        ]),
        e("label", { class: "req-check", style: "margin:4px 0 8px" }, [
          e("input", { type: "checkbox", class: "auto-next-cb", checked: a.autoNext !== false, onChange: (ev) => a.autoNext = ev.target.checked }),
          "上一场结束后自动接续下一场（不勾则只执行第 1 期）",
        ]),
        e("div", { class: "cycle-calc-box", style: "background:#fff;border:1px solid rgba(47,91,234,.18);border-radius:8px;padding:10px;font-size:12.5px;line-height:1.7" }, [
          e("div", { style: "font-weight:700;color:#2F5BEA;font-size:13.5px" }, "该区间内最多可完整进行 " + cp.n + " 期活动"),
          e("div", { style: "color:#4B5563" }, "周期步长 L = " + (cp.Lmin / 1440).toFixed(2).replace(/\.00$/, "") + " 天（" + cp.Lmin + " 分钟）"),
          cp.n > 0 ? e("div", { style: "color:#4B5563" }, cp.sessions.map(x => "第" + x.no + "期 " + x.s.slice(5, 16) + " ~ " + x.e.slice(5, 16)).join(" ；") + (cp.n > 3 ? " …" : "")) : e("div", { style: "color:#DC2626" }, "请调整活动起止时间或缩短单场持续时长"),
          cp.n > 0 ? e("div", { style: "color:#8A90A0;font-size:12px" }, "末场结束后整场剩余约 " + (cp.leftMin / 1440).toFixed(1) + " 天（不足一整期不排残期）") : null,
          e("div", { style: "color:#6B7280;font-size:12px" }, (a.cycleRegMode === "PER_CYCLE")
            ? "报名方式：每期独立截止 —— 每期报名截止 = 当期场次开始时刻（若另填了报名截止时间，则取两者较早值作为所有期最终截止）；当前场次进行中或休息期报名会自动指向下一未开场期。"
            : "报名方式：全周期共用上方统一报名时间窗口（报一次名）。"),
        ]),
      ]) })() : null,
    e("div", { style: "border-top:1px dashed #E5E7EB;margin:10px 0;padding-top:8px" }, [
      e("label", { class: "scope-opt", style: "margin-bottom:6px" }, [
        e("input", { type: "checkbox", class: "limit-enabled-cb", checked: !!a.limitEnabled, onChange: (ev) => a.limitEnabled = ev.target.checked }),
        e("b", {}, "开启限制参与次数（非周期活动也可开启）"),
      ]),
      a.limitEnabled ? e("div", { class: "limit-box" }, [
        e("div", { style: "display:flex;gap:8px;align-items:center;margin:8px 0" }, [
          e("span", { style: "font-size:13px" }, "每个账号（按用户 ID）最多可参与"),
          e("input", { type: "number", min: 1, max: 1000, class: "inp limit-max", style: "width:86px;padding:7px 10px", value: a.limitMax, onInput: (ev) => a.limitMax = ev.target.value }),
          e("span", { style: "font-size:13px" }, "次"),
        ]),
        a.recurEnabled ? e("select", { class: "inp limit-scope", style: "margin-top:4px", value: a.limitScope || "CYCLE", onChange: (ev) => a.limitScope = ev.target.value }, [
          e("option", { value: "CYCLE" }, "限制范围：每一场（每周期）最多参与上述次数"),
          e("option", { value: "TOTAL" }, "限制范围：整个活动累计最多参与上述次数"),
        ]) : e("div", { style: "font-size:12px;color:#6B7280" }, "非周期活动：按整个活动累计限制每个账号（用户 ID）参与次数"),
      ]) : e("div", { style: "font-size:12px;color:#6B7280;padding:4px 2px" }, "未开启时默认规则：非周期活动同一账号（用户 ID）限报 1 次；周期活动同一账号每期（每场）限报 1 次。已取消/驳回的报名不占用次数。"),
    ]),
  ])
  return e("div", {},
    e("div", { class: "edit-toolbar" },
      e("button", { class: "btn line", onClick: () => vm.switchMenu("activities") }, "← 返回列表"),
      e("div", { class: "capsules" },
        e("button", { class: "btn line save-draft-btn", disabled: !!vm.savingAct, onClick: () => vm.saveActivity(false) }, "保存草稿"),
        e("button", { class: "btn save-pub-btn", disabled: !!vm.savingAct, onClick: () => vm.saveActivity(true) }, vm.savingAct ? "提交中…" : (a.status === "PUBLISHED" ? "保存并同步" : "保存并发布")))),
    vm.actMsg ? e("div", { class: "err-msg act-err", style: "margin-bottom:12px" }, vm.actMsg) : null,
    e("div", { class: "grid-edit" },
      e("div", {},
        e("div", { class: "panel" },
          e("h3", { style: "margin-top:0" }, "基础与图文介绍"),
          e("label", { class: "lbl" }, "活动标题 *"), e("input", { class: "inp act-title-inp", style: "font-size:16px;padding:11px 14px", value: a.title, onInput: (ev) => a.title = ev.target.value, placeholder: "输入活动标题" }),
          catSelect,
          e("label", { class: "lbl" }, "活动摘要"), e("textarea", { class: "inp", rows: 2, value: a.summary, onInput: (ev) => a.summary = ev.target.value }),
          e("label", { class: "lbl" }, "头图（封面大图）"),
          a.coverUrl ? e("div", { class: "upload-prev" }, e("img", { src: a.coverUrl })) : null,
          e("div", { class: "upload-box", onClick: uploadCover }, vm.uploadCoverBusy ? "图片上传中…" : (a.coverUrl ? "点击更换头图" : "点击上传封面头图")),
          e("div", { class: "cover-url-row" }, [
            e("input", { class: "inp cover-url-inp", value: a.coverUrl && !String(a.coverUrl).startsWith("/api/c/media/item/") ? a.coverUrl : "", onInput: (ev) => a.coverUrl = ev.target.value.trim(), placeholder: "或粘贴图床图片直链 https://…（外链图片，不用上传、不占本站存储）" }),
            e("button", { type: "button", class: "btn sm line cover-url-btn", onClick: applyCoverUrl }, "使用图床链接"),
          ]),
          e("div", { class: "upload-hint" }, "建议头图尺寸：1200 × 675 px（16:9 横版，宽高比约 1.78:1），最小建议 800 × 450 px；支持 JPG / PNG / WebP，文件 ≤ 10MB。列表卡片与详情页顶部按横版裁切展示，请把主体放在画面中央并适当留白，文字不要贴边以免被裁切。"),
          e("div", { class: "upload-hint", style: "margin-top:-4px" }, "想更快？也可以使用图床/对象存储的 https 图片直链（如阿里云 OSS、腾讯云 COS、sm.ms 等）：把链接粘贴到上方输入框后点「使用图床链接」，C 端会直接加载这张外链图片，无需上传大文件。"),
          e("label", { class: "lbl" }, "活动公开图文介绍（富文本，支持直接粘贴图片）"),
          h(RichEditor, { modelValue: a.contentHtml, "onUpdate:modelValue": (v) => a.contentHtml = v })),
        voucherCard, rewardCard, editRuleCard, docCard, formCard),
      e("div", {},
        scopeCard, ruleCard,
        e("div", { class: "panel" },
          e("h3", { style: "margin-top:0" }, "报名与时间安排"),
          e("div", { class: "fld" }, e("label", { class: "lbl" }, "总名额"), e("input", { type: "number", min: 1, class: "inp", value: a.quota, onInput: (ev) => a.quota = ev.target.value })),
          e("div", { class: "fld" }, e("label", { class: "lbl" }, "活动地点"), e("input", { class: "inp", value: a.location, onInput: (ev) => a.location = ev.target.value })),
          e("div", { class: "time-sub-box" }, [
            e("div", { class: "time-sub-title" }, "① 报名时间窗口（独立于活动时间）"),
            dt(a.recurEnabled ? "报名开始时间（全周期统一）" : "报名开始时间（选填，不填即开放）", "regStartAt", "reg-start-inp"),
            dt("报名截止时间（选填，不填至活动结束）", "regEndAt", "reg-end-inp"),
            e("p", { style: "font-size:12px;color:#6B7280;margin:4px 0 0" }, "规则：报名开始 ≤ 报名截止 ≤ 活动结束；支持活动进行中继续报名。所有时间精确到秒。" + (a.recurEnabled && a.cycleRegMode === "PER_CYCLE" ? "（每期独立截止模式：报名截止选填，若填了则作为全部期次共同的最终截止）" : "")),
          ]),
          e("div", { class: "time-sub-box", style: "margin-top:10px;border-color:rgba(47,91,234,.22);background:#F8FAFF" }, [
            e("div", { class: "time-sub-title", style: "color:#2F5BEA" }, "② " + (a.recurEnabled ? "整场活动延续区间（周期排期总范围）" : "正式活动时间区间")),
            dt(a.recurEnabled ? "活动总开始时间（第 1 期开始）*" : "正式活动开始时间 *", "startAt", "act-start-inp"),
            dt(a.recurEnabled ? "活动总结束时间（整场截止）*" : "正式活动结束时间 *", "endAt", "act-end-inp"),
          ])))))
}

function renderRegistrations(vm) {
  const caps = [["ALL","全部"],["PENDING","待审核"],["APPROVED","已通过"],["REJECTED","已驳回"],["CANCELLED","已取消"]]
  const list = vm.filteredRegs || []
  const sel = vm.regSel || []
  const visibleIds = list.map((r) => String(r.id))
  const allSelected = visibleIds.length > 0 && visibleIds.every((id) => sel.includes(id))
  const pendingSelected = visibleIds.filter((id) => sel.includes(id) && (list.find((r) => String(r.id) === id) || {}).status === "PENDING")
  const rows = list.map((r) => {
    const stText = (typeof REG_STATUS !== "undefined" && REG_STATUS[r.status]) || r.status
    const actSt = r.activityTitle ? actStatusLabel(r.activityStatus, r.activityDeleted) : ""
    const answers = Array.isArray(r.answers) ? r.answers : []
    const nonSensCount = answers.filter((a) => !a.sensitive).length
    return e("div", { class: "fl-card reg-card" + (sel.includes(String(r.id)) ? " selected" : ""), key: String(r.id) }, [
      e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:6px" }, [
        e("label", { style: "display:flex;align-items:center;gap:8px;cursor:pointer;font-size:15px" }, [
          e("input", { type: "checkbox", class: "reg-cb", checked: sel.includes(String(r.id)), onChange: () => vm.toggleRegSel(r.id) }),
          e("b", {}, r.name || "—"),
        ]),
        e("span", { class: "pill " + r.status }, stText),
      ]),
      e("div", { style: "font-size:14px;font-family:monospace;color:#1F2937;margin-bottom:4px" }, r.phone || "—"),
      e("div", { style: "font-size:12px;color:#8A90A0;margin-bottom:4px" }, "提交：" + fmtLocal(r.createdAt)),
      e("div", { class: "reg-act-line", style: "font-size:12px;color:#4B5563;margin-bottom:8px;line-height:1.6" }, [
        "所属活动：", e("b", { style: "color:#1F2937" }, r.activityTitle || "（活动记录不存在）"),
        actSt ? e("span", { class: "tag reg-act-status" + ((r.activityDeleted || r.activityStatus === "UNPUBLISHED" || r.activityStatus === "ARCHIVED" || r.activityStatus === "ENDED") ? " lock" : ""), style: "margin-left:5px;font-size:11px" }, actSt) : null,
      ]),
      answers.length ? e("div", { class: "reg-answers", style: "background:#F8FAFC;border:1px solid #EEF0F4;border-radius:8px;padding:8px 10px;margin-bottom:10px;display:flex;flex-direction:column;gap:5px" },
        answers.map((a) => e("div", { class: "reg-ans-row" + (a.sensitive ? " sens" : " plain"), key: a.key, style: "display:flex;gap:6px;font-size:13px;line-height:1.55;flex-wrap:wrap;align-items:baseline" }, [
          e("span", { class: "reg-ans-label", style: "color:#6B7280;flex-shrink:0" }, (a.label || a.key) + "："),
          e("b", { class: "reg-ans-val", style: "font-weight:600;word-break:break-all;color:" + (a.sensitive ? "#6B7280" : "#111827") }, (a.value === null || a.value === undefined || a.value === "") ? "—" : String(a.value)),
          a.sensitive ? e("span", { class: "tag lock reg-ans-masked", style: "font-size:10px;padding:1px 5px" }, "敏感·已掩码") : null,
        ]))) : e("div", { class: "reg-answers-empty", style: "font-size:12px;color:#9CA3AF;margin-bottom:10px" }, "该报名暂无表单字段内容"),
      e("div", { class: "ops", style: "display:flex;gap:8px;flex-wrap:wrap;align-items:center" }, [
        r.status === "PENDING" ? e("button", { class: "btn sm okb reg-approve-btn", style: "white-space:nowrap", onClick: () => vm.reviewReg(r, true) }, "通过") : null,
        r.status === "PENDING" ? e("button", { class: "btn sm danger reg-reject-btn", style: "white-space:nowrap", onClick: () => vm.reviewReg(r, false) }, "驳回") : null,
        e("button", { class: "btn sm line reg-reveal-btn", style: "white-space:nowrap", onClick: () => vm.openReveal(r) }, "查看明文"),
        nonSensCount ? e("span", { style: "font-size:11px;color:#8A90A0" }, "非敏感字段 " + nonSensCount + " 项已直接展示") : null,
      ]),
    ]) })
  return e("div", {}, [
    e("div", { class: "panel" }, [
      e("div", { style: "display:flex;justify-content:space-between;gap:10px;flex-wrap:wrap;margin-bottom:10px" }, [
        e("div", { class: "capsules" }, caps.map(([k, l]) => e("button", { class: "capsule" + (vm.regFilter === k ? " on" : ""), key: "rc_" + k, onClick: () => { vm.regFilter = k; vm.regSel = [] } }, l))),
        e("div", { style: "display:flex;gap:8px;align-items:center;flex-wrap:wrap" }, [
          e("select", { class: "inp reg-act-sel", style: "width:230px;max-width:100%;padding:7px 10px", value: vm.regActId, onChange: (ev) => { vm.regActId = ev.target.value; vm.loadRegs() } },
            [e("option", { value: "" }, "全部活动（不含已删除）")].concat(vm.activities.map((x) => e("option", { value: String(x.id), key: String(x.id) }, x.title + "（" + actStatusLabel(x.status, false) + "）")))),
          e("button", { type: "button", class: "btn sm line reg-refresh-btn", disabled: !!vm.regLoading, title: "重新拉取最新报名记录", onClick: () => vm.loadRegs() }, vm.regLoading ? "刷新中…" : "刷新"),
          autoRefreshHint(vm),
        ]),
      ]),
      e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap" }, [
        e("div", { style: "font-size:12px;color:#6B7280" }, "当前筛选共 " + list.length + " 条报名记录（非敏感字段直接展示，姓名/手机号等敏感项默认掩码；点「查看明文」验证登录口令后可查看全部字段明文并记入审计）"),
        e("div", { class: "bulk-bar" }, [
          e("label", { class: "bulk-all-label" }, [e("input", { type: "checkbox", class: "bulk-all-reg-cb", checked: allSelected, disabled: !list.length, onChange: vm.toggleAllRegs }), " 全选当前 " + list.length + " 条"]),
          e("span", { class: "bulk-count" }, "已选 " + sel.length + " 条" + (sel.length !== pendingSelected.length ? "（其中待审核 " + pendingSelected.length + " 条）" : "")),
          e("button", { class: "btn sm okb bulk-reg-approve-btn", disabled: !sel.length || !!vm.bulkBusy, onClick: () => vm.bulkReviewRegs(true) }, vm.bulkBusy === "reg" ? "处理中…" : "批量通过"),
          e("button", { class: "btn sm danger bulk-reg-reject-btn", disabled: !sel.length || !!vm.bulkBusy, onClick: () => vm.bulkReviewRegs(false) }, "批量驳回"),
          sel.length ? e("button", { class: "btn sm line bulk-reg-clear-btn", onClick: () => vm.regSel = [] }, "清空选择") : null,
        ]),
      ]),
      e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;margin-top:6px" }, [
        e("div", { style: "font-size:11.5px;color:#8A90A0;line-height:1.6" }, "提示：批量通过/驳回只作用于所选记录中状态为「待审核」的报名；非待审核记录会被自动跳过。驳回原因将展示给用户。默认隐藏已删除活动的历史报名，避免已下线/删除的活动记录混淆当前活动。"),
        e("label", { class: "reg-show-deleted-label", style: "display:flex;align-items:center;gap:4px;font-size:12px;color:#4B5563;cursor:pointer;white-space:nowrap" }, [
          e("input", { type: "checkbox", class: "reg-show-deleted-cb", checked: !!vm.regShowDeleted, onChange: (ev) => { vm.regShowDeleted = ev.target.checked; vm.loadRegs() } }),
          "显示已删除活动的历史报名",
        ]),
      ]),
    ]),
    rows.length ? e("div", { class: "fl-grid" }, rows) : e("div", { class: "panel empty" }, "暂无报名记录"),
  ]) }

function renderRevealModal(vm) {
  const rr = vm.revealResult || {}
  const ans = Array.isArray(rr.answers) ? rr.answers : []
  return e("div", { class: "modal-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) { vm.modal = null } } },
    e("div", { class: "modal", style: "max-width:720px;max-height:86vh;overflow:auto" }, e("h3", {}, "查看敏感信息明文（全程审计）"),
      e("p", { style: "font-size:13px;color:#5A5F6B;margin-top:0" }, "出于个人信息保护要求，每次查看明文均需验证您的登录口令并填写用途，操作将写入不可篡改的审计链。验证通过后可查看该报名全部字段的明文。"),
      !vm.revealResult ? e("div", {},
        e("label", { class: "lbl" }, "当前登录口令"), e("input", { type: "password", class: "inp reveal-pw-inp", value: vm.revealForm.password, onInput: (ev) => vm.revealForm.password = ev.target.value }),
        e("label", { class: "lbl" }, "查看用途（至少 8 个字）"), e("input", { class: "inp reveal-reason-inp", value: vm.revealForm.reason, onInput: (ev) => vm.revealForm.reason = ev.target.value, placeholder: "例如：核对奖励发放名单与用户站点ID" }),
        e("div", { style: "display:flex;gap:10px;margin-top:18px" }, e("button", { class: "btn reveal-submit-btn", onClick: vm.submitReveal }, "验证并查看"), e("button", { class: "btn line", onClick: () => vm.modal = null }, "取消"))) :
        e("div", { class: "reveal-result" },
          rr.phone ? e("div", { class: "kv reveal-answer-row", style: "display:flex;justify-content:space-between;gap:12px;padding:10px 0;border-bottom:1px solid #eee;font-size:14.5px" }, [e("span", { class: "reveal-answer-label", style: "color:#5A5F6B" }, "联系手机号"), e("b", { class: "reveal-answer-val", style: "font-family:monospace;font-size:16px" }, rr.phone)]) : null,
          rr.name ? e("div", { class: "kv reveal-answer-row", style: "display:flex;justify-content:space-between;gap:12px;padding:10px 0;border-bottom:1px solid #eee;font-size:14.5px" }, [e("span", { class: "reveal-answer-label", style: "color:#5A5F6B" }, "报名姓名"), e("b", { class: "reveal-answer-val", style: "font-family:monospace;font-size:16px" }, rr.name)]) : null,
          ans.length ? e("div", { class: "reveal-answers", style: "margin-top:6px" }, ans.map((a) => e("div", { class: "kv reveal-answer-row", key: a.key, style: "display:flex;justify-content:space-between;gap:12px;padding:10px 0;border-bottom:1px solid #eee;font-size:14.5px" }, [
            e("span", { class: "reveal-answer-label", style: "color:#5A5F6B;flex-shrink:0" }, a.label || a.key),
            e("b", { class: "reveal-answer-val", style: "font-family:monospace;font-size:14.5px;text-align:right;word-break:break-all" }, (a.value === null || a.value === undefined || a.value === "") ? "—" : String(a.value)),
          ]))) : null,
          e("div", { style: "display:flex;gap:10px;margin-top:18px;flex-wrap:wrap" }, [
            e("button", { class: "btn line reveal-copy-btn", onClick: () => { if (navigator.clipboard) navigator.clipboard.writeText(JSON.stringify(vm.revealResult)) ; vm.toast("已复制") } }, "复制内容"),
            e("button", { class: "btn reveal-close-btn", onClick: () => vm.modal = null }, "我已知悉，关闭"),
          ]))))
}

function renderExports(vm) {
  return e("div", {},
    e("div", { class: "panel" },
      e("div", { class: "panel-h" }, e("h3", {}, "申请数据导出")),
      e("div", { class: "fld" }, e("label", { class: "lbl" }, "数据模式"),
        e("div", { class: "capsules" },
          e("button", { class: "capsule" + (!vm.expForm.plaintext ? " on" : ""), onClick: () => vm.expForm.plaintext = false }, "脱敏导出（手机号/姓名自动打码，直接下载）"),
          e("button", { class: "capsule" + (vm.expForm.plaintext ? " on" : ""), onClick: () => vm.expForm.plaintext = true }, "明文导出（需安全管理员审批，一次性下载）"))),
      e("label", { class: "lbl" }, "导出用途说明（至少 8 个字，写入审计与水印）"), e("input", { class: "inp", value: vm.expForm.reason, onInput: (ev) => vm.expForm.reason = ev.target.value, placeholder: "例如：核对本期活动未签到名单以便电话通知" }),
      e("div", { style: "margin-top:14px;display:flex;gap:10px;align-items:center;flex-wrap:wrap" },
        e("select", { class: "inp", style: "width:250px", value: vm.expForm.activityId, onChange: (ev) => vm.expForm.activityId = ev.target.value }, e("option", { value: "" }, "全部活动"), vm.activities.map((a) => e("option", { value: String(a.id), key: a.id }, a.title))),
        e("button", { class: "btn", onClick: vm.applyExport }, "提交导出申请"))),
    e("div", { class: "panel" },
      e("div", { class: "panel-h" }, e("h3", {}, "导出申请与审批记录"), e("button", { class: "btn sm line", onClick: vm.loadExports }, "刷新")),
      vm.exportsList.length ? e("table", { class: "tbl" }, e("thead", {}, e("tr", {}, e("th", {}, "单号"), e("th", {}, "模式"), e("th", {}, "状态"), e("th", {}, "用途"), e("th", {}, "申请人 / 审批人"), e("th", {}, "操作"))), e("tbody", {},
        vm.exportsList.map((x) => e("tr", { key: x.id },
          e("td", { class: "mono" }, "#" + x.id, e("div", { style: "font-size:11px;color:#8A90A0" }, x.watermark)),
          e("td", {}, e("span", { class: "tag" + (x.plaintext ? "" : " lock"), style: x.plaintext ? "background:#FEE2E2;color:#DC2626" : "" }, x.plaintext ? "明文" : "脱敏")),
          e("td", {}, e("span", { class: "pill " + x.status }, EXP_STATUS[x.status] || x.status)),
          e("td", { style: "max-width:200px;font-size:12px" }, x.reason),
          e("td", { style: "font-size:12px" }, e("div", {}, String(x.applicantName)), e("div", { style: "color:#8A90A0" }, x.approverName ? "批: " + x.approverName : "—")),
          e("td", {}, e("div", { class: "ops" },
            x.status === "PENDING" && !x.mine ? e("button", { class: "btn sm okb", onClick: () => vm.approveExport(x, true) }, "审批通过") : null,
            x.mine ? e("button", { class: "btn sm line", disabled: (x.plaintext && (x.status !== "APPROVED" || x.downloaded_at)) || x.status === "REJECTED", onClick: () => vm.downloadExport(x) }, x.plaintext ? (x.downloaded_at ? "已下载(单次)" : x.status === "APPROVED" ? "下载明文" : "待审批") : "下载 CSV") : null)))))) : e("div", { class: "empty" }, "暂无导出记录")))
}

function renderOss(vm) {
  const providers = [["LOCAL","本地内置存储"],["COS","腾讯云 COS"],["OSS","阿里云 OSS"],["QINIU","七牛云 Kodo"],["S3","通用 S3 / MinIO"]]
  const hints = { LOCAL: "默认模式：文件保存在 NAS 本地持久化卷，由系统接口直接提供图片访问，无需任何云密钥即可使用。", COS: "腾讯云 COS 兼容 S3 接口。示例：Endpoint = https://cos.ap-shanghai.myqcloud.com，Region = ap-shanghai，Bucket 需带 APPID 后缀。", OSS: "阿里云 OSS 兼容 S3 接口。示例：Endpoint = https://oss-cn-shanghai.aliyuncs.com，Region = cn-shanghai。", QINIU: "七牛云 Kodo S3 兼容地址（例如 https://s3-cn-east-1.qiniucs.com，以控制台提供的 S3 Endpoint 为准）。", S3: "支持 MinIO 或任意兼容 S3 协议的存储服务。" }
  return e("div", {},
    e("div", { class: "panel" },
      e("div", { class: "panel-h" }, e("h3", {}, "存储引擎选择"), e("span", { class: "tag lock" }, "SecretKey 国密加密存储，永不回显")),
      e("div", { class: "capsules", style: "margin-bottom:18px" }, providers.map(([k, l]) => e("button", { class: "capsule blue" + (vm.ossCfg.provider === k ? " on" : ""), onClick: () => { vm.ossCfg.provider = k; if (k === "LOCAL") vm.ossCfg.enabled = false; else vm.ossCfg.enabled = true } }, l))),
      e("div", { style: "background:#F8FAFF;border-radius:10px;padding:12px 14px;font-size:13px;color:#5A5F6B;margin-bottom:16px" }, hints[vm.ossCfg.provider]),
      vm.ossCfg.provider !== "LOCAL" ? e("div", { style: "display:grid;grid-template-columns:1fr 1fr;gap:16px" },
        e("div", {}, e("label", { class: "lbl" }, "Endpoint（服务地址）"), e("input", { class: "inp", value: vm.ossCfg.endpoint || "", onInput: (ev) => vm.ossCfg.endpoint = ev.target.value, placeholder: "https://…" }),
          e("label", { class: "lbl" }, "Bucket（存储桶）"), e("input", { class: "inp", value: vm.ossCfg.bucket || "", onInput: (ev) => vm.ossCfg.bucket = ev.target.value }),
          e("label", { class: "lbl" }, "Region（地域，如 ap-shanghai / cn-hangzhou）"), e("input", { class: "inp", value: vm.ossCfg.region || "", onInput: (ev) => vm.ossCfg.region = ev.target.value }),
          e("label", { class: "lbl" }, "自定义 CDN / 公开域名（选填）"), e("input", { class: "inp", value: vm.ossCfg.publicUrl || "", onInput: (ev) => vm.ossCfg.publicUrl = ev.target.value, placeholder: "填了则直接拼公开链接，不填用签名 URL" })),
        e("div", {},
          e("label", { class: "lbl" }, "AccessKey"), e("input", { class: "inp", value: vm.ossCfg.accessKey || "", onInput: (ev) => vm.ossCfg.accessKey = ev.target.value, placeholder: vm.ossCfg.accessKey ? "" : "已存掩码：" + (vm.ossCfg.accessKey || "未配置") + "（留空则不修改）" }),
          e("label", { class: "lbl" }, "SecretKey"), e("input", { type: "password", class: "inp", value: vm.ossCfg.secretKey || "", onInput: (ev) => vm.ossCfg.secretKey = ev.target.value, placeholder: vm.ossCfg.hasSecretKey ? "已加密保存（留空则不修改）" : "请输入 SecretKey" }),
          e("label", { style: "display:flex;gap:8px;align-items:center;margin-top:18px;font-size:14px" }, e("input", { type: "checkbox", checked: !!vm.ossCfg.enabled, onChange: (ev) => vm.ossCfg.enabled = ev.target.checked }), "启用云端对象存储（关闭则回退本地存储）"))) : null,
      e("div", { style: "margin-top:20px;display:flex;gap:12px;flex-wrap:wrap" },
        e("button", { class: "btn", onClick: vm.saveOss }, "保存配置"),
        e("button", { class: "btn line", disabled: vm.ossTesting, onClick: vm.testOss }, vm.ossTesting ? "测试中…" : "测试当前已保存配置连接")),
      vm.ossTestResult ? e("div", { style: "margin-top:14px;padding:12px 14px;border-radius:10px;font-size:13px;background:" + (vm.ossTestOk ? "#ECFDF5;color:#16A34A" : "#FEF2F2;color:#DC2626") }, vm.ossTestResult) : null),
    e("div", { class: "panel" }, e("div", { class: "panel-h" }, e("h3", {}, "上传链路实测")),
      e("p", { style: "font-size:13px;color:#5A5F6B;margin:0 0 12px" }, "点下方按钮上传一张图片，验证当前存储配置是否真实可写、C 端是否可读："),
      e("button", { class: "btn ghost", onClick: () => triggerPickImage((url) => { modalPreviewSrc(url); vm.toast("上传成功：" + url) }) }, "选择图片测试上传")))
}
function modalPreviewSrc(url) { const w = window.open(url, "_blank"); }

function auditActionLabel(a) {
  const m = {
    "activity:create": "新建活动", "activity:update": "编辑活动", "activity:delete": "删除活动",
    "activity:publish": "发布活动", "activity:unpublish": "下架活动", "activity:end": "结束活动", "activity:archive": "归档活动",
    "activity:bind_form": "绑定报名表单", "activity:bind_docs": "绑定专属文档", "activity:voucher_config": "设置活动凭证",
    "category:create": "新增分类", "category:update": "修改分类", "category:delete": "删除分类",
    "doc:create": "新建文档", "doc:update": "编辑文档", "doc:delete": "删除文档", "doc:bind_activities": "文档绑定活动",
    "form_lib:create": "新建表单", "form_lib:update": "编辑表单", "form_lib:delete": "删除表单", "form:save": "设计报名表单",
    "voucher:review": "审核活动凭证", "notify:config:save": "保存消息通道配置", "notify:template:save": "修改消息模板",
    "auth_ttl:update": "修改登录态有效期", "oss:config:save": "保存 OSS 配置", "media:upload": "上传图片",
    "site:create": "新建站点", "site:update": "编辑站点", "site:delete": "删除站点",
    "cuser:status": "启用/停用注册用户", "user_reg_form:update": "修改用户注册表单",
    "user:create": "新建管理员", "user:password-reset": "重置管理员密码", "reg:review": "审核报名", "reg:cancel": "取消报名",
    "export:apply": "申请数据导出", "export:approve": "审批数据导出",
  }
  return m[a] || a }
function renderAudit(vm) {
  const logs = vm.auditLogs || []
  const cards = []
  for (let i = 0; i < logs.length; i++) {
    const r = logs[i], ts = typeof r.ts === "number" ? r.ts : (r.ts ? new Date(r.ts).getTime() : 0)
    cards.push(e("div", { class: "audit-card", key: i }, [
      e("div", { class: "ac-top" }, [
        e("span", { class: "ac-time" }, fmtLocal(ts)),
        e("span", { class: "pill " + (r.result === 0 ? "APPROVED" : "REJECTED") }, r.result === 0 ? "成功" : "失败"),
      ]),
      e("div", { class: "ac-action" }, auditActionLabel(r.action), e("span", { class: "mono ac-raw" }, r.action)),
      e("div", { class: "ac-meta" }, "操作角色：" + (r.actor_role || "—") + " · 对象：" + (r.target_type || "—") + ":" + String(r.target_id || "—") + " · IP：" + (r.ip || "—")),
    ]))
  }
  return e("div", { class: "panel" }, [
    e("div", { class: "panel-h" }, [
      e("h3", { style: "margin:0" }, "操作审计记录"),
      e("button", { class: "btn sm line", onClick: vm.loadAudit }, "刷新"),
    ]),
    e("p", { style: "font-size:12px;color:#6B7280;margin:0 0 10px" }, "数据源自等保防篡改审计表 sec_audit_log（仅追加、链式哈希，记录不可修改删除）。表中完整安全审计（登录/授权/密钥类）按三权分立由安全管理员或审计管理员角色查看。"),
    e("div", { class: "audit-toolbar" }, [
      e("input", { class: "inp audit-search-inp", placeholder: "搜索动作 / 对象 / 角色（如 activity、voucher、SYS_ADMIN）", value: vm.auditQuery, onInput: (ev) => vm.auditQuery = ev.target.value, onChange: vm.loadAudit }),
      e("button", { class: "btn sm audit-search-btn", onClick: vm.loadAudit }, "查询"),
      e("span", { class: "tag lock" }, "共 " + logs.length + " 条记录"),
    ]),
    vm.auditMsg ? e("div", { class: "err-msg" }, vm.auditMsg) : null,
    cards.length ? e("div", { class: "audit-list" }, cards) : e("div", { class: "empty" }, vm.auditMsg ? "审计记录加载失败" : "暂无匹配的操作审计记录"),
  ])
}

function renderFormLibList(vm) {
  const kindLabel = (f) => ((f.kind || "REGISTER") === "VOUCHER" ? "凭证表单" : "报名表单")
  const cats = vm.formCatOptions ? vm.formCatOptions() : []
  const flt = vm.formCatFilter || "ALL"
  const af = vm.formActFilter || "ALL"
  const allow = flt === "ALL" ? null : (vm.formCatDescIds ? vm.formCatDescIds(flt) : null)
  const actOpts = vm.formActOptions ? vm.formActOptions() : [{ value: "ALL", label: "全部活动" }]
  const list = (vm.formLibs || []).filter((f) => {
    const acts = parseBoundActs(f)
    if (af === "NONE" && acts.length) return false
    if (af !== "ALL" && af !== "NONE" && !acts.some((a) => String(a.id) === String(af))) return false
    return !allow || (f.category_id != null && allow.has(String(f.category_id)))
  })
  const rows = list.map((f) => {
    const kind = f.kind || "REGISTER"
    const catName = f.category_name || "未分类"
    const acts = parseBoundActs(f)
    const actsText = acts.length ? acts.map((a) => (a.title || "未命名活动") + "（" + actStatusLabel(a.status, a.deleted) + "）").join("、") : "未被任何活动使用（可删除或绑定到新活动）"
    return e("div", { class: "fl-card form-lib-card", key: String(f.id), "data-category-id": f.category_id ? String(f.category_id) : "" }, [
      e("div", { class: "fl-h" }, [
        e("b", { style: "font-size:14.5px" }, f.name || "未命名表单"),
        e("span", { class: "tag" + (kind === "VOUCHER" ? " lock" : ""), style: "margin-left:8px" }, kind === "VOUCHER" ? "凭证表单" : "报名表单"),
        e("span", { class: "tag form-cat-badge", style: "margin-left:6px" }, "分类：" + catName),
      ]),
      e("div", { style: "font-size:12.5px;color:#6B7280;margin:6px 0 4px" }, "版本 v" + (f.version || 1) + " · 已被 " + Number(f.used_count || 0) + " 个活动绑定使用"),
      e("div", { class: "form-bound-acts", style: "font-size:12px;color:" + (acts.length && acts.every((a) => a.deleted) ? "#B45309" : "#5A5F6B") + ";margin:0 0 8px;line-height:1.6" }, "关联活动：" + actsText),
      e("div", { style: "display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-bottom:10px" }, [
        e("span", { style: "font-size:12px;color:#8A90A0" }, "归入分类："),
        e("select", { class: "inp form-cat-quick", style: "width:auto;max-width:220px;padding:6px 8px;font-size:12.5px", value: f.category_id ? String(f.category_id) : "", onChange: (ev) => vm.setFormCategory(f, ev.target.value) },
          [e("option", { value: "" }, "未分类")].concat(cats.map((o) => e("option", { value: o.id, key: o.id }, o.label)))),
      ]),
      e("div", { class: "ops" }, [
        e("button", { class: "btn sm", onClick: () => vm.editFormLib(f.id) }, "设计字段"),
        e("button", { class: "btn sm line", onClick: () => vm.copyFormLib(f) }, "复制副本"),
        e("button", { class: "btn sm danger", onClick: () => vm.delFormLib(f) }, "删除"),
      ]),
    ]) })
  return e("div", { class: "panel" }, [
    e("div", { class: "panel-h" }, [
      e("h3", { style: "margin:0" }, "共享表单库"),
      e("div", { class: "ops" }, [
        e("button", { class: "btn sm line form-cat-mgr-btn", onClick: () => { vm.catScope = "FORM"; vm.catModalOpen = true; vm.loadFormCats() } }, "表单分类管理"),
        e("button", { class: "btn sm form-new-btn", onClick: vm.createFormLib }, "+ 新建表单"),
      ]),
    ]),
    e("p", { style: "font-size:12.5px;color:#5A5F6B;margin:0 0 10px;line-height:1.6" }, "一个表单可绑定给多个活动，一个活动仅绑定一个报名表单。表单卡片会显示关联的活动及其状态（已发布 / 已下线 / 已删除）；修改字段保存后所有绑定活动同步生效。支持三级表单分类与按活动筛选。"),
    e("div", { style: "display:flex;gap:10px;align-items:center;flex-wrap:wrap;margin-bottom:12px" }, [
      e("span", { style: "font-size:12.5px;color:#6B7280" }, "按分类筛选："),
      e("select", { class: "inp form-cat-filter", style: "width:auto;max-width:260px;padding:7px 10px", value: flt, onChange: (ev) => vm.formCatFilter = ev.target.value },
        [e("option", { value: "ALL" }, "全部表单分类")].concat(cats.map((o) => e("option", { value: o.id, key: o.id }, o.label)))),
      e("span", { style: "font-size:12.5px;color:#6B7280;margin-left:6px" }, "按活动筛选："),
      e("select", { class: "inp form-act-filter", style: "width:auto;max-width:280px;padding:7px 10px", value: af, onChange: (ev) => vm.formActFilter = ev.target.value },
        actOpts.map((o) => e("option", { value: o.value, key: o.value }, o.label))),
      e("span", { style: "font-size:12px;color:#8A90A0" }, "共 " + list.length + " 个表单" + (flt !== "ALL" ? "（含子分类）" : "")),
    ]),
    rows.length ? e("div", { class: "fl-grid" }, rows) : e("div", { class: "empty" }, (vm.formLibs || []).length ? "当前筛选条件下暂无表单，可切换分类/活动筛选" : "表单库为空，点击右上角「+ 新建表单」创建"),
  ]) }
function renderCategoryModal(vm) {
  const scope = vm.catScope || "ACTIVITY"
  const all = vm.catRowsModal() || [], opts = vm.catOptionsModal() || []
  const byId = {}; for (const c of all) byId[String(c.id)] = c
  const rows = opts.map((o) => {
    const c = byId[String(o.id)] || { id: o.id, name: o.label }
    return e("div", { class: "cat-node-row", key: String(o.id), style: "display:flex;justify-content:space-between;align-items:center;gap:8px;padding:10px 8px;border-bottom:1px solid #F0F1F5;flex-wrap:wrap" }, [
      e("div", { style: "padding-left:" + ((o.depth || 1) - 1) * 18 + "px;font-size:13.5px;font-weight:" + ((o.depth || 1) === 1 ? "600" : "400") }, (o.depth > 1 ? "└ " : "") + c.name),
      e("div", { class: "ops", style: "flex-wrap:wrap" }, [
        (o.depth || 1) < 3 ? e("button", { class: "btn sm ghost cat-add-child-btn", onClick: () => vm.quickAddChild(c) }, "+子类") : null,
        e("button", { class: "btn sm line", onClick: () => vm.renameCategoryNode(c) }, "改名"),
        (c.parentId || (o.depth || 1) > 1) ? e("button", { class: "btn sm line", onClick: () => vm.moveCategoryToRoot(c) }, "升一级") : null,
        e("button", { class: "btn sm danger cat-del-btn", onClick: () => vm.delCategoryNode(c) }, "删除"),
      ]),
    ]) })
  const switchScope = (sc) => { vm.catScope = sc; if (sc === "DOC") vm.loadDocCats(); else if (sc === "FORM") vm.loadFormCats(); else vm.loadCategories() }
  return e("div", { class: "modal-mask cat-modal-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.catModalOpen = false } },
    e("div", { class: "modal" }, [
      e("div", { style: "display:flex;justify-content:space-between;align-items:center;margin-bottom:14px" }, [
        e("h3", { style: "margin:0" }, scope === "DOC" ? "文档分类管理" : (scope === "FORM" ? "表单分类管理" : "活动分类管理")),
        e("button", { class: "btn sm line cat-close-x", onClick: () => vm.catModalOpen = false }, "✕ 关闭"),
      ]),
      e("div", { class: "capsules", style: "margin-bottom:12px" }, [
        e("button", { class: "capsule" + (scope === "ACTIVITY" ? " on" : ""), onClick: () => switchScope("ACTIVITY") }, "活动分类"),
        e("button", { class: "capsule" + (scope === "DOC" ? " on" : ""), onClick: () => switchScope("DOC") }, "文档分类"),
        e("button", { class: "capsule" + (scope === "FORM" ? " on" : ""), onClick: () => switchScope("FORM") }, "表单分类"),
      ]),
      e("div", { style: "display:flex;gap:8px;margin-bottom:12px" }, [
        e("input", { class: "inp cat-new-inp", style: "flex:1", placeholder: "输入一级分类名称（最多支持三级树）…", value: vm.catNew || "", onInput: (ev) => vm.catNew = ev.target.value }),
        e("button", { class: "btn sm cat-add-root-btn", onClick: () => vm.addCategory("") }, "新增"),
      ]),
      e("p", { style: "font-size:12px;color:#8A90A0;margin:0 0 8px" }, scope === "FORM" ? "表单分类用于表单库归类（支持三级）；归入分类后可在表单库表单卡片上随时调整归属。删除非空父分类或仍被表单使用的分类会被系统拦截。" : "点「+子类」可在该分类下直接添加下级；最多三级。删除非空父分类或已被占用的分类会被系统拦截提示。"),
      rows.length ? e("div", { class: "cat-tree-list" }, rows) : e("div", { class: "empty" }, "暂无分类，先用上方输入框新增"),
    ])) }

function renderBindModal(vm) {
  const a = vm.bindAct; if (!a) return e("div", {})
  const regForms = (vm.formLibs || []).filter((f) => (f.kind || "REGISTER") === "REGISTER")
  return e("div", { class: "modal-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.bindAct = null } },
    e("div", { class: "modal" }, [
      e("h3", {}, "绑定报名表单"),
      e("p", { style: "font-size:13px;color:#4B5563;margin-top:0" }, "活动：" + (a.title || "")),
      e("label", { class: "lbl" }, "选择报名表单（1 个活动绑定 1 个表单）"),
      e("select", { class: "inp bind-form-sel", value: vm.bindFormId || "", onChange: (ev) => vm.bindFormId = ev.target.value },
        [e("option", { value: "" }, "不绑定（暂不开放报名）")].concat(regForms.map((f) => e("option", { value: String(f.id), key: String(f.id) }, f.name + "（v" + (f.version || 1) + "）")))),
      e("p", { style: "font-size:12px;color:#6B7280;line-height:1.6" }, "同一报名表单可被多个活动共用；需要独立字段时请先在「表单库管理」复制一份再绑定。"),
      e("div", { style: "display:flex;gap:10px;margin-top:16px" }, [
        e("button", { class: "btn bind-save-btn", onClick: vm.saveBindForm }, "保存绑定"),
        e("button", { class: "btn line", onClick: () => vm.bindAct = null }, "取消"),
      ]),
    ])) }

function renderUsersView(vm) {
  const tab = vm.userTab || "list"
  const tabs = [["list", "注册用户"], ["sites", "站点管理"], ["regForm", "用户注册表单"]]
  let body
  if (tab === "regForm") {
    body = h(FormDesigner, { key: "user-reg-form-designer", mode: "regform", onToast: (t) => vm.toast(t) }) }
  else if (tab === "sites") {
    const se = vm.siteEditing
    const editBox = se ? e("div", { class: "panel site-edit-panel", style: "border:1px solid rgba(47,91,234,.25)" }, [
      e("h4", { style: "margin:0 0 10px" }, se.id ? "编辑站点" : "新建站点"),
      e("input", { class: "inp site-name-inp", style: "margin-bottom:8px", placeholder: "站点名称（如：淘宝店铺 / 小红书站点）", value: se.name || "", onInput: (ev) => se.name = ev.target.value }),
      e("input", { class: "inp", style: "margin-bottom:8px", placeholder: "站点链接（选填）", value: se.siteUrl || "", onInput: (ev) => se.siteUrl = ev.target.value }),
      e("textarea", { class: "inp", rows: 2, style: "margin-bottom:8px", placeholder: "绑定指引文案（展示给用户填写站点 ID 时参考）", value: se.guideText || "", onInput: (ev) => se.guideText = ev.target.value }),
      e("select", { class: "inp", style: "margin-bottom:10px", value: String(se.status || 1), onChange: (ev) => se.status = Number(ev.target.value) }, [e("option", { value: "1" }, "启用"), e("option", { value: "0" }, "停用")]),
      e("div", { style: "display:flex;gap:8px" }, [e("button", { class: "btn sm site-save-btn", onClick: vm.saveSiteForm }, "保存站点"), e("button", { class: "btn sm line", onClick: () => vm.siteEditing = null }, "取消")]),
    ]) : null
    body = [editBox, e("div", { class: "panel" }, [
      e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "外部站点（用于站点专属活动准入与账号绑定）"), e("button", { class: "btn sm site-new-btn", onClick: vm.startSiteNew }, "+ 新建站点")]),
      (vm.sites || []).length ? e("div", { class: "fl-grid" }, vm.sites.map((s) => e("div", { class: "fl-card", key: String(s.id) }, [
        e("div", { style: "display:flex;justify-content:space-between;align-items:center" }, [e("b", {}, s.name), e("span", { class: "pill " + (Number(s.status) === 1 ? "APPROVED" : "CANCELLED") }, Number(s.status) === 1 ? "启用" : "停用")]),
        s.site_url ? e("div", { style: "font-size:12px;color:#6B7280;margin-top:4px;word-break:break-all" }, s.site_url) : null,
        e("div", { style: "font-size:12px;color:#6B7280;margin:6px 0" }, "已绑定用户数：" + (s.boundUsers != null ? s.boundUsers : "—") + " · 排序 " + (s.sort || 0)),
        s.guide_text ? e("div", { style: "font-size:12px;color:#5A5F6B;margin-bottom:8px" }, "指引：" + s.guide_text) : null,
        e("div", { class: "ops" }, [e("button", { class: "btn sm line", onClick: () => vm.startSiteEdit(s) }, "编辑"), e("button", { class: "btn sm danger", onClick: () => vm.delSite(s) }, "删除")]),
      ]))) : e("div", { class: "empty" }, "暂无站点，点右上角「+ 新建站点」添加"),
    ])]
  } else {
    body = e("div", { class: "panel" }, [
      e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "C 端注册用户（共 " + (vm.cusers || []).length + " 人）"), e("button", { class: "btn sm line", onClick: vm.loadCusers }, "刷新")]),
      (vm.cusers || []).length ? e("div", { class: "fl-grid" }, vm.cusers.map((u) => e("div", { class: "fl-card", key: String(u.id) }, [
        e("div", { style: "display:flex;justify-content:space-between;align-items:center" }, [e("b", {}, u.phone || "未填手机号"), e("span", { class: "pill " + (Number(u.status) === 1 ? "APPROVED" : "CANCELLED") }, Number(u.status) === 1 ? "正常" : "已停用")]),
        u.email ? e("div", { style: "font-size:12.5px;color:#6B7280;margin-top:4px" }, "邮箱：" + u.email) : null,
        e("div", { style: "font-size:12px;color:#6B7280;margin:6px 0" }, "绑定站点：" + ((u.sites || []).length ? u.sites.map((s) => (s.site_name || s.site_id) + (s.external_uid ? "(" + s.external_uid + ")" : "")).join("、") : "无")),
        e("button", { class: "btn sm line", onClick: () => vm.toggleCuser(u) }, Number(u.status) === 1 ? "停用账号" : "恢复启用"),
      ]))) : e("div", { class: "empty" }, "暂无注册用户"),
    ])
  }
  return e("div", {}, e("div", { class: "panel" }, e("div", { class: "capsules" }, tabs.map(([k, l]) => e("button", { class: "capsule" + (tab === k ? " on" : ""), key: "ut_" + k, onClick: () => { vm.userTab = k; if (k === "list") vm.loadCusers() } }, l)))), body) }

function renderDocsView(vm) {
  const catOpts = vm.docCatOptions() || []
  const draft = vm.docDraft
  const editPanel = draft ? e("div", { class: "panel doc-draft-panel" }, [
    e("h3", { style: "margin-top:0" }, draft.id ? "编辑专属文档" : "新建专属文档"),
    e("input", { class: "inp doc-draft-title", style: "margin-bottom:8px", placeholder: "文档标题", value: draft.title || "", onInput: (ev) => draft.title = ev.target.value }),
    e("select", { class: "inp", style: "margin-bottom:10px", value: draft.categoryId || "", onChange: (ev) => draft.categoryId = ev.target.value },
      [e("option", { value: "" }, "未归入文档分类")].concat(catOpts.map((o) => e("option", { value: o.id, key: o.id }, o.label)))),
    h(RichEditor, { modelValue: draft.contentHtml || "", "onUpdate:modelValue": (v) => { draft.contentHtml = v } }),
    e("div", { style: "display:flex;gap:8px;margin-top:12px" }, [e("button", { class: "btn doc-draft-save-btn", onClick: vm.saveDoc }, "保存并同步"), e("button", { class: "btn line", onClick: () => vm.docDraft = null }, "取消")]),
  ]) : null
  const rows = (vm.filteredDocLibs || []).map((d) => e("div", { class: "fl-card doc-lib-card", key: String(d.id) }, [
    e("b", { style: "font-size:14px" }, d.title),
    d.category_name ? e("div", { style: "font-size:12px;color:#6B7280;margin-top:4px" }, "分类：" + d.category_name + " · v" + (d.version || 1)) : e("div", { style: "font-size:12px;color:#8A90A0;margin-top:4px" }, "未分类 · v" + (d.version || 1)),
    e("div", { class: "ops", style: "margin-top:10px;flex-wrap:wrap" }, [
      e("button", { class: "btn sm line", onClick: () => vm.editDoc(d) }, "编辑"),
      e("button", { class: "btn sm ghost doc-bind-act-btn", onClick: () => vm.openDocBindActivities(d) }, "绑定活动"),
      e("button", { class: "btn sm line", onClick: () => vm.copyDoc(d) }, "复制"),
      e("button", { class: "btn sm danger", onClick: () => vm.delDoc(d) }, "删除"),
    ]),
  ]))
  return e("div", {}, [editPanel, e("div", { class: "panel" }, [
    e("div", { class: "panel-h" }, [
      e("h3", { style: "margin:0" }, "专属文档库（报名后可见）"),
      e("div", { class: "ops" }, [e("button", { class: "btn sm line", onClick: () => { vm.catScope = "DOC"; vm.catModalOpen = true; vm.loadDocCats() } }, "文档分类"), e("button", { class: "btn sm doc-new-btn", onClick: vm.newDoc }, "+ 新建文档")]),
    ]),
    e("div", { style: "display:flex;gap:8px;flex-wrap:wrap;margin-bottom:12px" }, [
      e("select", { class: "inp doc-list-cat-filter", style: "width:auto;max-width:200px;padding:7px 10px", value: vm.docCatFilter || "ALL", onChange: (ev) => vm.docCatFilter = ev.target.value },
        [e("option", { value: "ALL" }, "全部文档分类")].concat(catOpts.map((o) => e("option", { value: o.id, key: o.id }, o.label)))),
      e("input", { class: "inp", style: "flex:1;min-width:150px;padding:7px 10px", placeholder: "搜索文档标题…", value: vm.docSearch || "", onInput: (ev) => vm.docSearch = ev.target.value }),
    ]),
    rows.length ? e("div", { class: "fl-grid" }, rows) : e("div", { class: "empty" }, "暂无文档"),
  ])]) }

function renderInlineDocModal(vm) {
  const d = vm.inlineDoc; if (!d) return e("div", {})
  return e("div", { class: "modal-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.inlineDoc = null } },
    e("div", { class: "modal inline-doc-modal" }, [
      e("h3", {}, "编辑专属文档正文"),
      e("input", { class: "inp inline-doc-title", style: "margin-bottom:10px", value: d.title || "", onInput: (ev) => d.title = ev.target.value, placeholder: "文档标题" }),
      h(RichEditor, { modelValue: d.contentHtml || "", "onUpdate:modelValue": (v) => { d.contentHtml = v } }),
      e("div", { style: "display:flex;gap:10px;margin-top:14px" }, [e("button", { class: "btn inline-doc-save-btn", onClick: vm.saveInlineDoc }, "保存并同步到绑定活动"), e("button", { class: "btn line", onClick: () => vm.inlineDoc = null }, "关闭")]),
    ])) }

function renderDocBindModal(vm) {
  const doc = vm.docBindModal; if (!doc) return e("div", {})
  const selected = vm.docBindActIds || []
  const toggle = (id) => { const s = String(id); vm.docBindActIds = selected.includes(s) ? selected.filter((x) => x !== s) : selected.concat([s]) }
  return e("div", { class: "modal-mask doc-bind-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.docBindModal = null } },
    e("div", { class: "modal" }, [
      e("h3", {}, "绑定活动：" + (doc.title || "")),
      e("p", { style: "font-size:12.5px;color:#6B7280;margin-top:0" }, "勾选可见本文档的活动。每个活动最多绑定 5 篇专属文档；已绑定满 5 篇的活动需先解绑其他文档。"),
      e("div", { style: "max-height:45vh;overflow:auto;border:1px solid #EEF0F4;border-radius:10px;padding:4px 10px;margin-bottom:10px" },
        (vm.activities || []).length ? vm.activities.map((a) => e("label", { class: "doc-bind-act-row", key: String(a.id), style: "display:flex;gap:8px;align-items:center;padding:8px 0;border-bottom:1px solid #F4F5F8;font-size:13px;cursor:pointer" }, [
          e("input", { type: "checkbox", class: "doc-bind-cb", checked: selected.includes(String(a.id)), onChange: () => toggle(a.id) }),
          e("span", {}, a.title + "（" + (a.status || "") + "）"),
        ])) : e("div", { style: "padding:14px;color:#8A90A0" }, "暂无活动")),
      e("div", { style: "font-size:12.5px;color:#2F5BEA;margin-bottom:12px" }, "已勾选 " + selected.length + " 个活动"),
      e("div", { style: "display:flex;gap:10px" }, [e("button", { class: "btn doc-bind-save-btn", onClick: vm.saveDocBindActivities }, "保存绑定"), e("button", { class: "btn line", onClick: () => vm.docBindModal = null }, "取消")]),
    ])) }

function voucherFieldLabel(k) {
  const m = { v_desc: "凭证文字说明", v_text: "凭证文字说明", v_image: "凭证图片", v_video: "凭证视频", v_file: "凭证附件" }
  if (m[k]) return m[k]
  if (/^v_image/i.test(k)) return "凭证图片"; if (/^v_video/i.test(k)) return "凭证视频"; if (/^v_file/i.test(k)) return "凭证附件"; if (/^v_desc/i.test(k)) return "凭证文字说明"
  return k }
function renderVouchersAdminView(vm) {
  const stCaps = [["ALL", "全部"], ["PENDING", "待审核"], ["APPROVED", "已通过"], ["REJECTED", "已驳回"]]
  const stLabel = { PENDING: "待审核", APPROVED: "已通过", REJECTED: "已驳回", NONE: "未提交" }
  const list = vm.filteredVouchers || []
  const sel = vm.voucherSel || []
  const visibleIds = list.map((v) => String(v.id))
  const allSelected = visibleIds.length > 0 && visibleIds.every((id) => sel.includes(id))
  const selRows = list.filter((v) => sel.includes(String(v.id)))
  const rows = list.map((v) => {
    const mediaNode = (k, label, parts) => {
      return e("div", { class: "kv v-field-row", key: k, style: "flex-wrap:wrap;gap:8px;align-items:center;width:100%" }, [
        e("span", {}, label + "（" + parts.length + " 个文件）："),
        ...parts.map((u, idx) => {
          const mt = (v.mediaTypes && v.mediaTypes[u]) || (v.fieldTypes && v.fieldTypes[k]) || "file"
          if (mt === "image") return e("img", { key: k + "_" + idx, src: u, class: "v-thumb", title: "点击快速预览图片", onClick: () => vm.openMediaPreview(u, "image", label + " " + (idx + 1)) })
          if (mt === "video") return e("button", { key: k + "_" + idx, type: "button", class: "v-thumb v-thumb-video", title: "点击快速预览视频", onClick: () => vm.openMediaPreview(u, "video", label + " " + (idx + 1)) }, "▶ 播放视频" + (parts.length > 1 ? " " + (idx + 1) : ""))
          return e("button", { key: k + "_" + idx, type: "button", class: "v-media-link", onClick: () => vm.openMediaPreview(u, "file", label + " " + (idx + 1)) }, "📎 预览附件" + (idx + 1))
        }),
      ])
    }
    return e("div", { class: "fl-card voucher-admin-card" + (sel.includes(String(v.id)) ? " selected" : ""), key: String(v.id) }, [
      e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap" }, [
        e("label", { style: "display:flex;align-items:center;gap:8px;cursor:pointer" }, [
          e("input", { type: "checkbox", class: "voucher-cb", checked: sel.includes(String(v.id)), onChange: () => vm.toggleVoucherSel(v.id) }),
          e("b", { style: "font-size:14px" }, v.activity_title || ("活动 " + v.activity_id)),
        ]),
        e("span", { class: "pill " + v.status }, stLabel[v.status] || v.status),
      ]),
      e("div", { style: "font-size:12px;color:#8A90A0;margin:4px 0 8px" }, "更新时间：" + fmtLocal(v.updated_at || v.created_at) + " · 报名 #" + String(v.registration_id)),
      e("div", { style: "background:#F8FAFC;border-radius:8px;padding:8px 10px;margin-bottom:10px;font-size:13px" },
        Object.keys(v.data || {}).length ? Object.keys(v.data).map((k) => {
          const raw = String(v.data[k] == null ? "" : v.data[k])
          const label = (v.fieldLabels && v.fieldLabels[k]) || voucherFieldLabel(k)
          const parts = raw.split(",").map((x) => x.trim()).filter(Boolean)
          if (parts.length && parts.every((x) => x.startsWith("/api/c/media/item/"))) return mediaNode(k, label, parts)
          return e("div", { class: "kv v-field-row", key: k }, label + "：" + (raw || "—")) }) : e("span", { style: "color:#8A90A0" }, "无文本内容")),
      v.review_note ? e("div", { style: "font-size:12px;color:#B45309;margin-bottom:8px" }, "审核备注：" + v.review_note) : null,
      v.status !== "APPROVED" ? e("div", { class: "ops" }, [
        e("button", { class: "btn sm okb voucher-pass-btn", onClick: () => vm.reviewVoucher(v, true) }, "审核通过"),
        e("button", { class: "btn sm danger", onClick: () => vm.reviewVoucher(v, false) }, "驳回"),
      ]) : e("div", { class: "ok-mini", style: "color:#16A34A;font-size:12.5px" }, "✓ 已通过审核"),
    ]) })
  return e("div", { class: "panel" }, [
    e("div", { class: "panel-h" }, [
      e("div", { class: "capsules" }, stCaps.map(([k, l]) => e("button", { class: "capsule" + (vm.vFilterStatus === k ? " on" : ""), key: "vs_" + k, onClick: () => { vm.vFilterStatus = k; vm.voucherSel = [] } }, l))),
      e("div", { class: "ops" }, [
        e("select", { class: "inp", style: "width:210px;max-width:100%;padding:7px 10px", value: vm.vFilterAct || "", onChange: (ev) => { vm.vFilterAct = ev.target.value; vm.voucherSel = [] } },
          [e("option", { value: "" }, "全部活动")].concat((vm.activities || []).map((a) => e("option", { value: String(a.id), key: String(a.id) }, a.title)))),
        e("label", { class: "v-show-deleted-label", style: "display:flex;align-items:center;gap:4px;font-size:12px;color:#4B5563;cursor:pointer;white-space:nowrap" }, [
          e("input", { type: "checkbox", class: "v-show-deleted-cb", checked: !!vm.vShowDeleted, onChange: (ev) => { vm.vShowDeleted = ev.target.checked; vm.loadVouchers() } }),
          "显示已删除活动的凭证",
        ]),
        e("button", { class: "btn sm line", onClick: vm.loadVouchers }, "刷新"),
        autoRefreshHint(vm),
      ]),
    ]),
    e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;margin-bottom:10px" }, [
      e("div", { style: "font-size:12px;color:#6B7280" }, "当前筛选 " + list.length + " 条凭证（图片/视频点击缩略图可直接在页内预览，无需跳转新标签页）"),
      e("div", { class: "bulk-bar" }, [
        e("label", { class: "bulk-all-label" }, [e("input", { type: "checkbox", class: "bulk-all-voucher-cb", checked: allSelected, disabled: !list.length, onChange: vm.toggleAllVouchers }), " 全选当前 " + list.length + " 条"]),
        e("span", { class: "bulk-count" }, "已选 " + sel.length + " 条"),
        e("button", { class: "btn sm okb bulk-voucher-approve-btn", disabled: !sel.length || !!vm.bulkBusy, onClick: () => vm.bulkReviewVouchers(true) }, vm.bulkBusy === "voucher" ? "处理中…" : "批量通过"),
        e("button", { class: "btn sm danger bulk-voucher-reject-btn", disabled: !sel.length || !!vm.bulkBusy, onClick: () => vm.bulkReviewVouchers(false) }, "批量驳回"),
        sel.length ? e("button", { class: "btn sm line bulk-voucher-clear-btn", onClick: () => vm.voucherSel = [] }, "清空选择") : null,
      ]),
    ]),
    rows.length ? e("div", { class: "fl-grid" }, rows) : e("div", { class: "empty" }, "当前筛选条件下暂无凭证提交"),
  ]) }

function renderMediaPreviewModal(vm) {
  const p = vm.mediaPreview; if (!p) return null
  return e("div", { class: "modal-mask media-preview-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.closeMediaPreview() } },
    e("div", { class: "media-preview-modal", role: "dialog" }, [
      e("div", { class: "media-preview-head" }, [
        e("b", {}, p.label || "材料预览"),
        e("div", { class: "ops" }, [
          e("a", { class: "btn sm line", href: p.url, target: "_blank", rel: "noopener" }, "新窗口打开 ↗"),
          e("button", { class: "btn sm line media-preview-close", onClick: vm.closeMediaPreview }, "✕ 关闭"),
        ]),
      ]),
      p.type === "video" ? e("video", { class: "media-preview-body", src: p.url, controls: true, playsinline: true }) : null,
      p.type === "image" ? e("img", { class: "media-preview-body", src: p.url, alt: p.label || "图片预览" }) : null,
      p.type !== "image" && p.type !== "video" ? e("div", { class: "media-preview-file" }, [
        e("p", { style: "color:#4B5563;font-size:13.5px;line-height:1.7;margin:0 0 12px" }, "该类型附件暂不支持页内直接预览，可点击下方按钮在新窗口查看或下载。"),
        e("a", { class: "btn", href: p.url, target: "_blank", rel: "noopener" }, "打开附件 ↗"),
      ]) : null,
    ])) }

function renderAuthConfig(vm) {
  const c = vm.authCfg || {}
  return e("div", { class: "panel", style: "max-width:680px" }, [
    e("h3", { style: "margin-top:0" }, "登录态有效期设置"),
    e("p", { style: "font-size:13px;color:#5A5F6B;line-height:1.7" }, "当前生效：C 端用户 " + ((Number(c.cTtlSeconds || 86400)) / 3600) + " 小时 · 管理后台 " + ((Number(c.bTtlSeconds || 21600)) / 3600) + " 小时。修改保存后对新登录（及新签发的令牌）立即生效，已签发的旧令牌在其原到期时间前仍有效。"),
    e("label", { class: "lbl" }, "C 端用户登录有效期（小时）"),
    e("input", { type: "number", min: 0.1, step: "0.5", class: "inp auth-c-h", value: vm.authCfgForm.cH, onInput: (ev) => vm.authCfgForm.cH = ev.target.value }),
    e("label", { class: "lbl" }, "管理后台登录有效期（小时）"),
    e("input", { type: "number", min: 0.1, step: "0.5", class: "inp auth-b-h", value: vm.authCfgForm.bH, onInput: (ev) => vm.authCfgForm.bH = ev.target.value }),
    e("p", { style: "font-size:12px;color:#8A90A0" }, "允许范围：300 秒（5 分钟）~ 2592000 秒（30 天）。"),
    e("button", { class: "btn auth-save-btn", disabled: !!vm.authCfgSaving, onClick: vm.saveAuthCfg }, vm.authCfgSaving ? "保存中…" : "保存登录态配置"),
  ]) }

function renderMsgSettings(vm) {
  const m = vm.msgCfg, tab = vm.msgTab || "channels"
  let body
  if (tab === "templates") {
    const metaList = vm.msgTplMeta || []
    const sc = vm.msgTplScene || "REGISTER"
    const meta = vm.tplMetaOf ? vm.tplMetaOf(sc) : null
    const tEmail = vm.tplOf(sc, "EMAIL")
    const tSms = vm.tplOf(sc, "SMS")
    const groups = [{ g: "CODE", title: "验证码类（支持邮件 + 短信）" }, { g: "BIZ", title: "业务通知类（邮件）" }]
    const sceneButtons = []
    for (const grp of groups) {
      const list = metaList.filter((x) => x.group === grp.g)
      if (!list.length) continue
      sceneButtons.push(e("div", { class: "tpl-scene-group", key: grp.g }, [
        e("div", { class: "tpl-scene-group-title" }, grp.title),
        e("div", { class: "capsules tpl-scene-btns" }, list.map((x) => e("button", { class: "capsule tpl-scene-btn" + (sc === x.code ? " on" : ""), key: "tpl_sc_" + x.code, onClick: () => vm.openTplScene(x.code) }, x.label))),
      ]))
    }
    if (!metaList.length) {
      body = [e("div", { class: "panel" }, [e("p", { style: "color:#8A90A0" }, "正在加载模板场景信息…"), e("button", { class: "btn sm line", onClick: () => { vm.loadMsgTpls(); vm.loadMsgTplMeta() } }, "重新加载")])]
    } else {
      const emailCard = tEmail ? e("div", { class: "panel tpl-edit-card" }, [
        e("div", { class: "panel-h" }, [
          e("h4", { style: "margin:0" }, "邮件模板 · " + (meta ? meta.label : sc)),
          e("div", { class: "ops" }, [
            e("button", { type: "button", class: "btn sm line tpl-reset-default-btn", onClick: () => vm.resetMsgTpl(tEmail) }, "恢复精美默认模板"),
            e("button", { type: "button", class: "btn sm tpl-save-btn", onClick: () => vm.saveMsgTpl(tEmail) }, "保存邮件模板"),
          ]),
        ]),
        e("p", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.7;margin:0 0 10px" }, "邮件发送时会自动套用统一精美外壳（站点品牌头部、强调色条、白色卡片、移动端适配与页脚）；下方只需编辑正文内容区。支持占位符（点击复制）："),
        e("div", { class: "tpl-ph-list" }, (meta ? meta.placeholders : []).map((ph) => e("button", { type: "button", class: "tpl-ph-chip", key: "ph_" + ph, title: "点击复制占位符", onClick: () => vm.copyTplPh(ph) }, "{{" + ph + "}}"))),
        e("label", { class: "lbl" }, "邮件标题（支持占位符，如 【{{site_name}}】通知标题）"),
        e("input", { class: "inp tpl-subj", maxlength: 200, value: tEmail.subject || "", onInput: (ev) => { tEmail.subject = ev.target.value; vm.scheduleTplPreview() }, placeholder: "【{{site_name}}】邮件标题" }),
        e("div", { class: "tpl-editor-bar" }, [
          e("span", { style: "font-size:12.5px;color:#6B7280;font-weight:600" }, "正文编辑（富文本 / Markdown / HTML 三模式实时同步右侧邮件预览）"),
        ]),
        e(RichEditor, { key: "tpl_rt_" + String(tEmail.id) + "_" + sc + "_" + String(tEmail._k || 0), modelValue: tEmail.content || "", showPreview: false, height: 460, "onUpdate:modelValue": (val) => { tEmail.content = val; vm.scheduleTplPreview() } }),
        e("div", { class: "tpl-test-row" }, [
          e("input", { class: "inp tpl-test-email", type: "email", value: vm.tplTestEmail, onInput: (ev) => vm.tplTestEmail = ev.target.value, placeholder: "填写接收测试邮件的邮箱地址" }),
          e("button", { type: "button", class: "btn sm line tpl-test-send-btn", disabled: !!vm.tplTestBusy, onClick: () => vm.sendTestMsgTpl(tEmail) }, vm.tplTestBusy ? "发送中…" : "发送测试邮件"),
          e("span", { style: "font-size:11.5px;color:#8A90A0" }, "使用示例变量渲染后真实发送（不会保存未保存的修改）"),
        ]),
      ]) : e("div", { class: "panel" }, "邮件模板尚未加载")
      const previewCard = e("div", { class: "panel tpl-preview-panel" }, [
        e("div", { class: "panel-h" }, [
          e("h4", { style: "margin:0" }, "实时效果预览"),
          e("div", { class: "ops" }, [e("button", { type: "button", class: "btn sm line tpl-preview-refresh-btn", onClick: () => vm.previewMsgTpl() }, "刷新预览")]),
        ]),
        e("div", { class: "tpl-preview-subject" }, "邮件标题：" + ((vm.tplPreview && vm.tplPreview.subject) || "（将使用默认标题）")),
        vm.tplPreview && vm.tplPreview.err ? e("div", { class: "err" }, vm.tplPreview.err) : null,
        e("div", { class: "tpl-email-preview-wrap" }, [
          vm.tplPreview && vm.tplPreview.loading ? e("div", { class: "tpl-preview-loading" }, "正在生成预览…") : null,
          e("div", { class: "tpl-email-preview", innerHTML: (vm.tplPreview && vm.tplPreview.html) || "" }),
        ]),
      ])
      const cards = [e("div", { class: "tpl-grid" }, [emailCard, previewCard])]
      if (meta && meta.sms && tSms) {
        cards.push(e("div", { class: "panel tpl-edit-card tpl-sms-card" }, [
          e("h4", { style: "margin:0 0 8px" }, "短信模板（同场景短信验证码）"),
          e("label", { class: "lbl" }, "短信签名/说明标题"),
          e("input", { class: "inp tpl-subj", value: tSms.subject || "", onInput: (ev) => tSms.subject = ev.target.value }),
          e("label", { class: "lbl" }, "短信正文（含 {{code}} 占位符）"),
          e("textarea", { class: "inp tpl-content", rows: 3, value: tSms.content || "", onInput: (ev) => tSms.content = ev.target.value }),
          e("div", { style: "display:flex;gap:8px;margin-top:8px;flex-wrap:wrap" }, [
            e("input", { class: "inp tpl-scode", placeholder: "阿里云模板 Code（选填）", value: tSms.sms_template_code || "", onInput: (ev) => tSms.sms_template_code = ev.target.value }),
            e("input", { class: "inp tpl-pkey", style: "max-width:150px", placeholder: "参数名 code", value: tSms.sms_param_key || "code", onInput: (ev) => tSms.sms_param_key = ev.target.value }),
          ]),
          e("button", { class: "btn sm tpl-save-btn", style: "margin-top:10px", onClick: () => vm.saveMsgTpl(tSms) }, "保存短信模板"),
        ]))
      }
      body = [e("div", { class: "panel tpl-scene-picker" }, sceneButtons), cards]
    }
  } else {
    const cb = (label, key, cls) => e("label", { class: "voucher-lbl", style: "display:block;margin:8px 0" }, [e("input", { type: "checkbox", class: cls || "", checked: !!m[key], onChange: (ev) => m[key] = ev.target.checked }), " " + label])
    body = e("div", {}, [
      vm.msgTestResult ? e("div", { class: "panel", style: "margin-bottom:12px;color:" + (vm.msgTestOk ? "#16A34A" : "#DC2626") }, vm.msgTestResult) : null,
      e("div", { class: "panel" }, [
        e("h3", { style: "margin-top:0" }, "邮件 SMTP 通道"),
        e("div", { style: "display:flex;gap:8px;flex-wrap:wrap" }, [
          e("input", { class: "inp", style: "flex:2;min-width:150px", placeholder: "SMTP 主机（如 smtp.qq.com）", value: m.smtpHost, onInput: (ev) => m.smtpHost = ev.target.value }),
          e("input", { class: "inp", style: "width:100px", type: "number", placeholder: "端口", value: m.smtpPort, onInput: (ev) => m.smtpPort = ev.target.value }),
        ]),
        e("input", { class: "inp", style: "margin-top:8px", placeholder: "SMTP 账号", value: m.smtpUser, onInput: (ev) => m.smtpUser = ev.target.value }),
        e("input", { class: "inp", type: "password", style: "margin-top:8px", placeholder: m.smtpPassSet ? "已设置授权码（留空保持不变）" : "输入 SMTP 授权码", value: m.smtpPassword, onInput: (ev) => m.smtpPassword = ev.target.value }),
        e("input", { class: "inp", style: "margin-top:8px", placeholder: "发件人名称", value: m.smtpFromName, onInput: (ev) => m.smtpFromName = ev.target.value }),
        cb("启用 SSL", "smtpSsl"), cb("启用 SMTP 发件", "smtpEnabled"),
        e("div", { style: "display:flex;gap:8px;flex-wrap:wrap;margin-top:6px" }, [
          e("input", { class: "inp", style: "flex:1;min-width:160px", placeholder: "接收测试邮件的邮箱地址", value: vm.msgTestEmail, onInput: (ev) => vm.msgTestEmail = ev.target.value }),
          e("button", { class: "btn sm line", onClick: vm.testSmtp }, "发送测试邮件"),
        ]),
      ]),
      e("div", { class: "panel" }, [
        e("h3", { style: "margin-top:0" }, "阿里云短信通道"),
        e("div", { style: "display:flex;gap:8px;flex-wrap:wrap" }, [
          e("input", { class: "inp", style: "flex:1;min-width:130px", placeholder: "短信签名名称", value: m.smsSignName, onInput: (ev) => m.smsSignName = ev.target.value }),
          e("input", { class: "inp", style: "width:150px", placeholder: "地域 cn-hangzhou", value: m.smsRegion, onInput: (ev) => m.smsRegion = ev.target.value }),
        ]),
        e("input", { class: "inp", style: "margin-top:8px", placeholder: "AccessKey ID" + (m.smsAkMasked ? "（当前：" + m.smsAkMasked + "）" : ""), value: m.smsAccessKey, onInput: (ev) => m.smsAccessKey = ev.target.value }),
        e("input", { class: "inp", type: "password", style: "margin-top:8px", placeholder: m.smsSkSet ? "AccessKey Secret（已设置，留空不变）" : "AccessKey Secret", value: m.smsSecret, onInput: (ev) => m.smsSecret = ev.target.value }),
        cb("启用短信发送", "smsEnabled"),
        e("div", { style: "display:flex;gap:8px;flex-wrap:wrap;margin-top:6px" }, [
          e("input", { class: "inp", style: "flex:1;min-width:140px", placeholder: "测试手机号", value: vm.msgTestPhone, onInput: (ev) => vm.msgTestPhone = ev.target.value }),
          e("button", { class: "btn sm line", onClick: vm.testSms }, "发送测试短信"),
        ]),
      ]),
      e("div", { class: "panel" }, [
        e("h3", { style: "margin-top:0" }, "登录方式开关（四种登录方式）"),
        e("p", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.7;margin:0 0 8px" }, "C 端登录页提供四种方式：邮箱 + 密码、邮箱 + 邮箱验证码、手机号 + 密码、手机号 + 短信验证码。下面两个开关分别控制「密码登录」与「验证码登录」整组方式的开放；邮箱验证码依赖「允许邮件通道发送」，短信验证码依赖「允许短信通道发送」。" ),
        cb("允许【密码登录】方式（邮箱 / 手机号 + 密码）", "loginPwdEnabled", "msg-login-pwd-cb"),
        cb("允许【验证码登录】方式（邮箱 + 邮箱验证码 / 手机号 + 短信验证码）", "loginCodeEnabled", "msg-login-code-cb"),
        e("div", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.7;margin:8px 0 0" }, "当前通道状态：" + (m.emailChannelEnabled ? "邮件通道已开启" : "邮件通道已关闭") + "；" + (m.smsChannelEnabled ? "短信通道已开启" : "短信通道未开启（手机号 + 短信验证码暂不可用）")),
      ]),
      e("div", { class: "panel" }, [
        e("h3", { style: "margin-top:0" }, "验证码安全与模拟开关"),
        cb("模拟发送模式（开启后不真实扣费发送，直接返回 mockCode 便于联调）", "mockMode"),
        cb("允许邮件通道发送", "emailChannelEnabled"), cb("允许短信通道发送（手机号 + 短信验证码需要开启）", "smsChannelEnabled"),
        cb("注册时必须填写验证码（邮箱注册走邮箱验证码 / 手机号注册走短信验证码）", "regNeedCode"),
        cb("高安全可选：密码登录时额外再要求输入一次验证码（默认不勾；勾选后密码登录还要再收一次验证码）", "loginNeedCode"),
        cb("开放忘记密码重置功能", "resetEnabled"),
        e("label", { class: "lbl" }, "验证码有效期（秒）"),
        e("input", { type: "number", class: "inp", value: m.codeTtlSeconds, onInput: (ev) => m.codeTtlSeconds = ev.target.value }),
        e("div", { style: "margin-top:14px" }, e("button", { class: "btn msg-save-btn", disabled: !!vm.msgSaving, onClick: vm.saveMsgCfg }, vm.msgSaving ? "保存中…" : "保存全部消息与验证配置")),
      ]),
    ])
  }
  return e("div", {}, [e("div", { class: "panel" }, e("div", { class: "capsules" }, [
    e("button", { class: "capsule" + (tab === "channels" ? " on" : ""), onClick: () => vm.msgTab = "channels" }, "发送通道与开关"),
    e("button", { class: "capsule" + (tab === "templates" ? " on" : ""), onClick: () => { vm.msgTab = "templates"; vm.loadMsgTpls(); vm.loadMsgTplMeta() } }, "消息模板管理"),
  ]))].concat(Array.isArray(body) ? body : [body])) }


function renderPoliciesAdmin(vm) {
  const list = vm.policyList || [], draft = vm.policyDraft
  const descs = { USER_AGREEMENT: "用于 C 端登录页与注册页的《用户服务协议》强制阅读勾选确认。", PRIVACY_POLICY: "用于 C 端登录页与注册页的《隐私政策》强制阅读勾选确认；用户在账号上留有同意版本与时间记录。", REG_NOTICE: "用于 C 端活动详情报名表单处的《个人信息收集与报名注意事项》阅读确认弹窗。" }
  return e("div", { class: "panel" }, [
    e("div", { class: "panel-h" }, [e("h3", { style: "margin:0" }, "协议与政策文档管理"), e("button", { class: "btn sm line", onClick: vm.loadPolicies }, "刷新")]),
    e("p", { style: "font-size:12.5px;color:#5A5F6B;line-height:1.7;margin:0 0 12px" }, "三份协议/政策统一存储在数据库中，修改保存后版本号自动 +1 并写入防篡改审计日志，C 端无需重新打包立即读取最新正文。富文本支持加粗、标题、列表与链接。"),
    list.map((d) => {
      const isEd = draft && draft.key === d.policy_key
      return e("div", { class: "panel pol-card", key: d.policy_key, style: "background:#FAFBFD;margin-bottom:12px;border:1px solid rgba(17,24,39,.07)" }, [
        e("div", { style: "display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px" }, [
          e("div", {}, [e("b", { style: "font-size:15px" }, d.title), e("span", { class: "tag lock", style: "margin-left:8px" }, "v" + d.version), e("span", { style: "font-size:12px;color:#8A90A0;margin-left:8px" }, d.policy_key)]),
          e("button", { class: "btn sm pol-edit-btn", onClick: () => isEd ? vm.policyDraft = null : vm.editPolicy(d) }, isEd ? "收起编辑" : "编辑标题与正文"),
        ]),
        e("div", { style: "font-size:12px;color:#6B7280;margin:6px 0 4px" }, descs[d.policy_key] || ""),
        isEd ? e("div", { class: "pol-edit-box", style: "margin-top:12px;background:#fff;padding:12px;border-radius:10px" }, [
          e("label", { class: "lbl", style: "margin-top:0" }, "协议显示标题"),
          e("input", { class: "inp pol-title-inp", style: "margin-bottom:10px", value: draft.title, onInput: (ev) => draft.title = ev.target.value }),
          e("label", { class: "lbl" }, "协议正文（富文本）"),
          h(RichEditor, { modelValue: draft.contentHtml, "onUpdate:modelValue": (v) => draft.contentHtml = v }),
          e("div", { style: "display:flex;gap:8px;margin-top:12px" }, [
            e("button", { class: "btn sm pol-save-btn", disabled: !!vm.policySaving, onClick: vm.savePolicy }, vm.policySaving ? "发布中…" : "保存并发布新版本"),
            e("button", { class: "btn sm line", onClick: () => vm.policyDraft = null }, "取消"),
          ]),
        ]) : e("div", { class: "pol-preview", style: "font-size:12.5px;color:#4B5563;max-height:92px;overflow:hidden;line-height:1.6;border-top:1px dashed #E5E7EB;padding-top:8px" }, String(d.content_html || "").replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").slice(0, 180) + "…"),
      ]) })
  ]) }

createApp(App).mount("#app")
