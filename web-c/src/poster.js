import qrcode from "./qrcode.js"

const FONT_STACK = '"PingFang SC","Hiragino Sans GB","Microsoft YaHei","Noto Sans SC",-apple-system,"Helvetica Neue",sans-serif'
const BRAND = "#2F5BEA", INK = "#111827", SUB = "#5A5F6B", MUTED = "#8A90A0"

export function buildShareUrl(code) {
  const origin = (typeof location !== "undefined" && location.origin) ? location.origin : "https://activity.example.com"
  return origin + "/#activity=" + encodeURIComponent(String(code || ""))
}

function fmtShort(ms) {
  if (!ms) return "待定"
  const d = new Date(Number(ms))
  if (isNaN(d.getTime())) return "待定"
  const p = (n) => String(n).padStart(2, "0")
  return d.getFullYear() + "-" + p(d.getMonth() + 1) + "-" + p(d.getDate()) + " " + p(d.getHours()) + ":" + p(d.getMinutes())
}

function roundRect(ctx, x, y, w, h, r) {
  const rr = Math.min(r, w / 2, h / 2)
  ctx.beginPath()
  ctx.moveTo(x + rr, y)
  ctx.arcTo(x + w, y, x + w, y + h, rr)
  ctx.arcTo(x + w, y + h, x, y + h, rr)
  ctx.arcTo(x, y + h, x, y, rr)
  ctx.arcTo(x, y, x + w, y, rr)
  ctx.closePath()
}

function wrapLines(ctx, text, maxWidth, maxLines) {
  const t = String(text || "").trim()
  if (!t) return []
  const lines = []
  let cur = ""
  for (const ch of t) {
    if (ch === "\n") { lines.push(cur); cur = ""; if (lines.length >= maxLines) break; continue }
    const probe = cur + ch
    if (ctx.measureText(probe).width > maxWidth && cur) {
      lines.push(cur); cur = ch
      if (lines.length >= maxLines) break
    } else cur = probe
  }
  if (lines.length < maxLines && cur) lines.push(cur)
  if (lines.length === maxLines) {
    // 若还有剩余内容则末行加省略号
    const consumed = lines.join("").length
    if (consumed < t.replace(/\n/g, "").length) {
      let last = lines[maxLines - 1]
      while (last && ctx.measureText(last + "…").width > maxWidth) last = last.slice(0, -1)
      lines[maxLines - 1] = last + "…"
    }
  }
  return lines
}

function loadImage(src) {
  return new Promise((resolve) => {
    if (!src || typeof Image === "undefined") return resolve(null)
    const img = new Image()
    let done = false
    const finish = (v) => { if (!done) { done = true; resolve(v) } }
    try { img.crossOrigin = "anonymous" } catch (e) {}
    img.onload = () => finish(img)
    img.onerror = () => finish(null)
    setTimeout(() => finish(null), 4500)
    try { img.src = src } catch (e) { finish(null) }
  })
}

function drawQr(ctx, url, x, y, size) {
  const qr = qrcode(0, "M")
  qr.addData(String(url))
  qr.make()
  const n = qr.getModuleCount()
  const cell = Math.floor(size / (n + 8))
  const real = cell * (n + 8)
  const ox = x + Math.floor((size - real) / 2), oy = y + Math.floor((size - real) / 2)
  ctx.fillStyle = "#FFFFFF"
  ctx.fillRect(ox, oy, real, real)
  ctx.fillStyle = "#111827"
  for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) {
    if (qr.isDark(r, c)) ctx.fillRect(ox + (c + 4) * cell, oy + (r + 4) * cell, cell, cell)
  }
}

/** 在给定 canvas 上绘制分享海报（1080×1620） */
export async function renderPoster(canvas, data, opts) {
  const W = 1080, H = 1620
  canvas.width = W; canvas.height = H
  const ctx = canvas.getContext("2d")
  if (!ctx) throw new Error("CANVAS_UNSUPPORTED")
  const skipCover = !!(opts && opts.skipCover)

  // 背景
  const bg = ctx.createLinearGradient(0, 0, 0, H)
  bg.addColorStop(0, "#EAF1FF"); bg.addColorStop(0.45, "#F7FAFF"); bg.addColorStop(1, "#FFFFFF")
  ctx.fillStyle = bg; ctx.fillRect(0, 0, W, H)
  ctx.fillStyle = "rgba(47,91,234,0.07)"; ctx.beginPath(); ctx.arc(980, 40, 220, 0, Math.PI * 2); ctx.fill()
  ctx.beginPath(); ctx.arc(60, 620, 180, 0, Math.PI * 2); ctx.fill()

  // 品牌行
  ctx.textBaseline = "middle"
  roundRect(ctx, 60, 56, 66, 66, 18); ctx.fillStyle = BRAND; ctx.fill()
  ctx.fillStyle = "#fff"; ctx.font = "700 38px " + FONT_STACK; ctx.textAlign = "center"; ctx.fillText("活", 93, 91)
  ctx.textAlign = "left"; ctx.fillStyle = INK; ctx.font = "700 40px " + FONT_STACK; ctx.fillText("活动日历", 146, 91)
  ctx.textAlign = "right"; ctx.fillStyle = MUTED; ctx.font = "500 24px " + FONT_STACK; ctx.fillText("activity.example.com", 1020, 91)

  // 头图
  const cx = 60, cy = 150, cw = 960, ch = 500
  ctx.save(); roundRect(ctx, cx, cy, cw, ch, 40); ctx.clip()
  const img = skipCover ? null : await loadImage(data.cover)
  if (img) {
    const ir = img.width / img.height, tr = cw / ch
    let sw, sh, sx, sy
    if (ir > tr) { sh = img.height; sw = sh * tr; sx = (img.width - sw) / 2; sy = 0 }
    else { sw = img.width; sh = sw / tr; sx = 0; sy = (img.height - sh) / 2 }
    ctx.drawImage(img, sx, sy, sw, sh, cx, cy, cw, ch)
  } else {
    const cg = ctx.createLinearGradient(cx, cy, cx + cw, cy + ch)
    cg.addColorStop(0, "#2F5BEA"); cg.addColorStop(1, "#7C9CFF")
    ctx.fillStyle = cg; ctx.fillRect(cx, cy, cw, ch)
    ctx.fillStyle = "rgba(255,255,255,0.92)"; ctx.textAlign = "center"; ctx.font = "800 150px " + FONT_STACK
    const t0 = String(data.title || "活动").trim().slice(0, 1) || "活"
    ctx.fillText(t0, cx + cw / 2, cy + ch / 2 - 10)
  }
  // 头图底部渐变 + 分类胶囊
  const ov = ctx.createLinearGradient(0, cy + ch - 160, 0, cy + ch)
  ov.addColorStop(0, "rgba(0,0,0,0)"); ov.addColorStop(1, "rgba(0,0,0,0.42)")
  ctx.fillStyle = ov; ctx.fillRect(cx, cy + ch - 160, cw, 160)
  ctx.restore()
  const catTxt = String(data.category || "活动").slice(0, 12)
  ctx.font = "600 28px " + FONT_STACK
  const catW = Math.min(360, ctx.measureText(catTxt).width + 44)
  roundRect(ctx, cx + 30, cy + ch - 72, catW, 48, 24); ctx.fillStyle = "rgba(255,255,255,0.92)"; ctx.fill()
  ctx.fillStyle = BRAND; ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText(catTxt, cx + 30 + catW / 2, cy + ch - 47)

  // 标题（最多 2 行）
  let y = 690
  ctx.textAlign = "left"; ctx.textBaseline = "alphabetic"; ctx.fillStyle = INK; ctx.font = "700 58px " + FONT_STACK
  const titleLines = wrapLines(ctx, data.title || "未命名活动", 960, 2)
  for (const line of titleLines) { ctx.fillText(line, 60, y); y += 74 }
  y += 6
  // 摘要（最多 2 行）
  ctx.fillStyle = SUB; ctx.font = "400 31px " + FONT_STACK
  const sumLines = wrapLines(ctx, data.summary || "", 960, 2)
  for (const line of sumLines) { ctx.fillText(line, 60, y); y += 46 }
  if (!sumLines.length) y -= 20

  // 时间卡片
  const hasPeriod = !!(data.isRecur && data.periodLabel)
  const tY = Math.max(y + 12, 1008), tH = hasPeriod ? 192 : 150
  roundRect(ctx, 60, tY, 960, tH, 30); ctx.fillStyle = "rgba(47,91,234,0.07)"; ctx.fill()
  ctx.strokeStyle = "rgba(47,91,234,0.16)"; ctx.lineWidth = 2; ctx.stroke()
  const labelW = 148, valX = 60 + 32 + labelW, valMax = 960 - 64 - labelW
  ctx.textBaseline = "middle"
  ctx.font = "700 27px " + FONT_STACK; ctx.fillStyle = BRAND
  ctx.fillText("报名时间", 92, tY + 48)
  ctx.fillText(hasPeriod ? "整场时间" : "活动时间", 92, tY + 104)
  ctx.font = "500 27px " + FONT_STACK; ctx.fillStyle = "#1F2937"
  const regVal = (data.regStartAt ? fmtShort(data.regStartAt) : "不限开始") + " 至 " + (data.regEndAt ? fmtShort(data.regEndAt) : "活动结束")
  const rlines = wrapLines(ctx, regVal, valMax, 1)
  ctx.fillText(rlines[0] || regVal, valX, tY + 48)
  const actVal = fmtShort(data.startAt) + " 至 " + fmtShort(data.endAt)
  ctx.fillText(actVal, valX, tY + 104)
  if (hasPeriod) {
    ctx.font = "500 23px " + FONT_STACK; ctx.fillStyle = SUB
    const pl = wrapLines(ctx, "周期说明：" + data.periodLabel, valMax, 1)
    ctx.fillText(pl[0] || ("周期说明：" + data.periodLabel), valX, tY + 154)
    ctx.fillStyle = MUTED; ctx.font = "500 23px " + FONT_STACK
    ctx.fillText("报名方式：" + (data.perCycleReg ? "每期独立截止" : "全周期统一报名"), 92, tY + 154)
  }

  // 二维码卡片
  const qY = 1215, qH = 320
  ctx.save()
  ctx.shadowColor = "rgba(17,24,39,0.10)"; ctx.shadowBlur = 30; ctx.shadowOffsetY = 10
  roundRect(ctx, 60, qY, 960, qH, 40); ctx.fillStyle = "#FFFFFF"; ctx.fill()
  ctx.restore()
  ctx.strokeStyle = "rgba(17,24,39,0.06)"; ctx.lineWidth = 2; roundRect(ctx, 60, qY, 960, qH, 40); ctx.stroke()
  drawQr(ctx, data.shareUrl, 100, qY + 28, 264)
  ctx.textAlign = "left"; ctx.textBaseline = "alphabetic"
  ctx.fillStyle = INK; ctx.font = "700 42px " + FONT_STACK
  ctx.fillText("长按识别二维码", 404, qY + 108)
  ctx.fillStyle = SUB; ctx.font = "500 30px " + FONT_STACK
  ctx.fillText("查看活动详情 · 立即报名", 404, qY + 162)
  ctx.fillStyle = MUTED; ctx.font = "400 23px " + FONT_STACK
  const urlLines = wrapLines(ctx, String(data.shareUrl || ""), 590, 2)
  let uy = qY + 222
  for (const l of urlLines) { ctx.fillText(l, 404, uy); uy += 34 }

  // 页脚
  ctx.textAlign = "center"; ctx.fillStyle = MUTED; ctx.font = "500 25px " + FONT_STACK
  ctx.fillText("活动日历 · 发现值得参与的活动", W / 2, 1582)
  return canvas
}
