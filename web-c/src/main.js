import { createApp, ref, reactive, computed, onMounted, onUnmounted, nextTick, watch, h } from "vue"
import { sm2 } from "sm-crypto"
import DOMPurify from "dompurify"
import { buildShareUrl, renderPoster } from "./poster.js"
const e = (t, p, ...k) => h(t, p || {}, k.flat(Infinity).filter((x) => x !== null && x !== undefined && x !== false))
const hexToB64 = (hex) => { const clean = hex.startsWith("0x") ? hex.slice(2) : hex; const b = new Uint8Array(clean.length / 2); for (let i = 0; i < b.length; i++) b[i] = parseInt(clean.substr(i * 2, 2), 16); let s = ""; for (let i = 0; i < b.length; i++) s += String.fromCharCode(b[i]); return btoa(s) }
const pad = (n) => String(n).padStart(2, "0")
const fmt = (ms) => { if (!ms) return "待定"; const d = new Date(Number(ms)); if (isNaN(d.getTime())) return "待定"; return d.getFullYear() + "-" + pad(d.getMonth()+1) + "-" + pad(d.getDate()) + " " + pad(d.getHours()) + ":" + pad(d.getMinutes()) + ":" + pad(d.getSeconds()) }
const durStr = (ms) => { const s = Math.max(0, Math.floor(ms / 1000)); const d = Math.floor(s / 86400), hh = Math.floor((s % 86400) / 3600), m = Math.floor((s % 3600) / 60), sc = s % 60; return (d > 0 ? d + "天 " : "") + pad(hh) + ":" + pad(m) + ":" + pad(sc) }
function isQuotaFullOf(a) {
  if (!a) return false
  if (a.quota_left !== undefined && a.quota_left !== null) return Number(a.quota_left) <= 0
  const total = Number(a.quota_total || 0), used = Number(a.quota_used || 0)
  return total <= 0 || used >= total
}
function isActNotEndedC(a, now) {
  if (!a) return false
  if (a.status && a.status !== "PUBLISHED") return false
  const t = a.end_at !== undefined && a.end_at !== null ? (Number(a.end_at) || new Date(a.end_at).getTime()) : 0
  const n = now || Date.now()
  return t > 0 ? t > n : true
}
function isQuotaFullOpenAct(a) { return isQuotaFullOf(a) && isActNotEndedC(a) }
function pwStrength(pw) {
  const v = String(pw || "")
  const lenOk = v.length >= 8, upper = /[A-Z]/.test(v), lower = /[a-z]/.test(v), digit = /\d/.test(v), special = /[^A-Za-z0-9]/.test(v)
  const types = (upper ? 1 : 0) + (lower ? 1 : 0) + (digit ? 1 : 0) + (special ? 1 : 0)
  const ok = lenOk && types >= 3
  const level = !v ? 0 : types <= 1 ? 1 : types
  const labels = ["未输入", "弱（建议补充更多字符类型）", "中（建议至少 3 类字符）", "强（已达标）", "非常强（已达标）"]
  const colors = ["#D1D5DB", "#DC2626", "#D97706", "#16A34A", "#15803D"]
  return { lenOk, upper, lower, digit, special, types, ok, level, label: labels[level], color: colors[level] } }
function genStrongPw() {
  const up = "ABCDEFGHJKLMNPQRSTUVWXYZ", lo = "abcdefghijkmnopqrstuvwxyz", dg = "23456789", sp = "!@#$%&*"
  const pick = (s, n) => { let out = ""; const a = new Uint32Array(n); crypto.getRandomValues(a); for (let i = 0; i < n; i++) out += s[a[i] % s.length]; return out }
  return pick(up, 2) + pick(lo, 3) + pick(dg, 3) + pick(sp, 2) }
const NOTICE_SECTIONS = [
  ["一、信息收集与使用范围", "为完成活动报名、身份核验、入场签到及必要的联络通知，本活动将在您主动填写并提交的前提下收集以下信息：真实姓名、联系手机号以及您在报名表单中主动填写的其他信息。我们绝不收集与本次活动无关的通讯录、相册或设备定位信息。"],
  ["二、国密加密与存储安全", "本平台采用国密算法保护您的个人信息：敏感字段在浏览器端使用 SM2 椭圆曲线公钥加密后传输，服务端结合国密 SM4 分组密码算法进行字段级加密存储，并配合独立盲索引支持精确检索。您的手机号等高敏感字段在管理后台默认掩码展示，每一次明文查看都会被写入防篡改审计日志。"],
  ["三、信息保存期限", "您的报名信息仅在本次活动组织、结算、售后争议处理及法律法规要求的最短必要期限内保存。活动结束后，超出法定留存期的敏感信息将按既定数据销毁策略清除或匿名化处理。"],
  ["四、信息共享与对外提供", "除为执行本场活动签到与现场核验所必需的主办方工作人员外，我们承诺不向任何第三方出售、出租或非法提供您的个人信息。"],
  ["五、您的权利：查询、更正与取消", "报名成功后页面将展示专属「报名取回码」，请妥善保存。您可随时返回本站「查报名」页面凭取回码与手机号后 4 位查询、更正或取消报名。取消后名额立即释放回名额池。"],
  ["六、活动参与注意事项与风险告知", "1）请按页面标注的时间安排行程，报名截止后无法提交或修改；2）部分活动需审核，审核通过后方可视为确认席位；3）户外或运动类活动请根据自身健康状况量力而行并服从现场指引；4）若活动包含报名专属资料或要求提交活动凭证，请仅在官方页面提交，注意保护个人隐私。"],
  ["七、未成年人保护", "不满十四周岁的未成年人应在监护人陪同与明确同意下提交报名信息，监护人应履行风险告知与监护职责。"],
  ["八、单独同意的效力与撤回", "勾选同意本注意事项属于您对处理敏感个人信息作出的「单独同意」。您可以拒绝勾选，拒绝后无法提交报名，但仍可正常浏览公开活动信息。"],
  ["九、咨询与联系渠道", "如对本说明或报名权益有任何疑问，可通过活动详情页载明的主办方联系方式与我们联系。"],
]

const C_REG_ST = { PENDING: "待审核", APPROVED: "已通过", REJECTED: "已驳回", WAITLIST: "候补", CANCELLED: "已取消", CHECKED_IN: "已签到" }
const App = {
  setup() {
    const view = ref("list"), list = ref([]), filter = ref("all"), current = ref(null), formFields = ref([])
    const catNodes = ref([]), selL1 = ref("ALL"), selL2 = ref("ALL"), selL3 = ref("ALL")
    const formLoading = ref(false), formState = ref("ok"), formError = ref("")
    const formVals = reactive({}), editVals = reactive({}), regExtra = reactive({}), vVals = reactive({})
    const addressRegions = ref(null), ship = reactive({ receiver: "", phone: "", province: "", city: "", district: "", detail: "", postalCode: "" })
    const consent = ref(false), consentRead = ref(false), consentOpen = ref(false), readDone = ref(false), readPct = ref(0), consentBox = ref(null)
    const submitting = ref(false), success = ref(null), msg = ref(""), nowTick = ref(Date.now()), drift = ref(0), sseOn = ref(false)
    const qCode = ref(""), qTail = ref(""), qResult = ref(null), editing = ref(false), pubKey = ref("")
    const token = ref(localStorage.getItem("acUserToken") || ""), profile = ref(null)
    const myRewards = ref([]), myRewardsLoading = ref(false), myRewardsMsg = ref("")
    const siteInfo = ref({ siteName: "活动中心", logoUrl: "", tagline: "发现值得参与的活动", footerText: "" })
    const sites = ref([]), regExtraFields = ref([]), authTab = ref("login"), backAfterAuth = ref("")
    const loginIdf = ref(""), loginPw = ref(""), regPhone = ref(""), regEmail = ref(""), regPw = ref("")
    const regPw2 = ref(""), agreeUser = ref(false), agreePrivacy = ref(false), userRead = ref(false), privacyRead = ref(false), consentTopic = ref("REG_NOTICE"), policies = ref({})
    const oldPw = ref(""), chgPw = ref(""), chgPw2 = ref(""), chgMsg = ref(""), chgErr = ref(""), chgBusy = ref(false)
    const POLICY_VER_KEY = "acPolicyReadVer"
    function readPolicyVerMap() { try { return JSON.parse(localStorage.getItem(POLICY_VER_KEY) || "{}") || {} } catch (e) { return {} } }
    function markPolicyReadVersion(key, ver) { try { const m = readPolicyVerMap(); m[key] = Number(ver || 1); localStorage.setItem(POLICY_VER_KEY, JSON.stringify(m)) } catch (e) {} }
    function isPolicyVerRead(key) { const doc = policies.value && policies.value[key]; if (!doc) return false; return Number(readPolicyVerMap()[key] || 0) >= Number(doc.version || 1) }
    const regRows = ref([{ siteId: "", externalUid: "", showGuide: false }]), authErr = ref(""), authBusy = ref(false)
    const nsSiteId = ref(""), nsUid = ref(""), nsGuide = ref(false)
    const elig = ref(null), memberDocCount = ref(0), unlockedDocs = ref(null), docOpenId = ref(""), docRCode = ref(""), docTail4 = ref(""), docErr = ref("")
    const voucher = ref({ enabled: false, fields: [] }), vEdit = ref({ canEdit: true, editHint: "" }), vCred = ref(null), vStatus = ref("NONE"), vNote = ref(""), vErr = ref(""), vMsg = ref(""), vUploading = ref({})
    const vQueryCode = ref(""), vQueryTail = ref("")
    const verifyCfg = ref({ emailEnabled: true, smsEnabled: true, regNeedCode: false, loginNeedCode: false, resetEnabled: true, mockMode: true, codeTtlSeconds: 300, loginPwdEnabled: true, loginCodeEnabled: true })
    const loginCode = ref(""), regCode = ref(""), regCodeChannel = ref("SMS"), resetIdf = ref(""), resetCode = ref(""), resetPw = ref("")
    const loginMode = ref("pwd"), regMode = ref("phone")
    const nicknameDraft = ref(""), profileBusy = ref(false), nickMsg = ref(""), nickErr = ref("")
    const bindPhoneVal = ref(""), bindPhonePw = ref(""), bindEmailVal = ref(""), bindEmailPw = ref(""), bindBusy = ref(false), bindMsg = ref(""), bindErr = ref("")
    const cdEndAt = ref(0), cdKey = ref(""), mockHint = ref(""), authOk = ref("")
    const myRegs = ref([]), myLoading = ref(false), myMsg = ref(""), editMineId = ref(""), editMineVals = reactive({}), backView = ref("")
    // 注册草稿：移动端切到邮箱/短信 App 查验证码再回来时，浏览器可能重载页面；把已填的非密码信息与验证码倒计时存本地草稿，回来自动恢复，避免反复重填
    const REG_DRAFT_KEY = "acRegDraft", REG_DRAFT_TTL = 2 * 60 * 60 * 1000
    let authDraftRestored = false
    function clearRegDraft() { try { localStorage.removeItem(REG_DRAFT_KEY) } catch (e) {} }
    function saveRegDraft() {
      try {
        if (token.value || view.value !== "auth" || authTab.value !== "register") { localStorage.removeItem(REG_DRAFT_KEY); return }
        localStorage.setItem(REG_DRAFT_KEY, JSON.stringify({
          savedAt: Date.now(), regMode: regMode.value, regPhone: regPhone.value, regEmail: regEmail.value,
          regRows: regRows.value.map((r) => ({ siteId: r.siteId, externalUid: r.externalUid })),
          regExtra: Object.assign({}, regExtra), agreeUser: agreeUser.value, agreePrivacy: agreePrivacy.value,
          cdKey: cdKey.value, cdEndAt: cdEndAt.value, mockHint: mockHint.value,
          backAfterAuth: backAfterAuth.value, backView: backView.value, authOk: authOk.value,
        }))
      } catch (e) {} }
    function restoreRegDraft() {
      if (token.value) { clearRegDraft(); return }
      let d = null
      try { d = JSON.parse(localStorage.getItem(REG_DRAFT_KEY) || "null") } catch (e) { d = null }
      if (!d || !d.savedAt || Date.now() - Number(d.savedAt) > REG_DRAFT_TTL) { clearRegDraft(); return }
      authDraftRestored = true
      view.value = "auth"; authTab.value = "register"
      regMode.value = d.regMode === "email" ? "email" : "phone"
      regPhone.value = typeof d.regPhone === "string" ? d.regPhone : ""
      regEmail.value = typeof d.regEmail === "string" ? d.regEmail : ""
      if (Array.isArray(d.regRows) && d.regRows.length) regRows.value = d.regRows.map((r) => ({ siteId: r && r.siteId != null ? String(r.siteId) : "", externalUid: r && r.externalUid != null ? String(r.externalUid) : "", showGuide: false }))
      if (d.regExtra && typeof d.regExtra === "object") { for (const k in regExtra) delete regExtra[k]; Object.assign(regExtra, d.regExtra) }
      agreeUser.value = !!d.agreeUser; agreePrivacy.value = !!d.agreePrivacy
      if (d.cdKey && Number(d.cdEndAt) > Date.now()) { cdKey.value = String(d.cdKey); cdEndAt.value = Number(d.cdEndAt) } else { cdKey.value = ""; cdEndAt.value = 0 }
      mockHint.value = typeof d.mockHint === "string" ? d.mockHint : ""
      backAfterAuth.value = typeof d.backAfterAuth === "string" ? d.backAfterAuth : ""
      backView.value = typeof d.backView === "string" ? d.backView : ""
      authOk.value = typeof d.authOk === "string" ? d.authOk : ""
      const hasInfo = !!(d.regPhone || d.regEmail || (Array.isArray(d.regRows) && d.regRows.some((r) => r && (r.siteId || r.externalUid))))
      if (hasInfo) authOk.value = (authOk.value ? authOk.value + "；" : "") + "已恢复您刚才填写的注册信息（出于安全考虑，密码与验证码需重新输入），请继续完成注册"
    }
    restoreRegDraft()
    watch([view, authTab, regMode, regPhone, regEmail, regRows, agreeUser, agreePrivacy, cdKey, cdEndAt, mockHint, backAfterAuth, backView, authOk, () => JSON.stringify(regExtra)], () => { saveRegDraft() }, { deep: true })
    let timer = null, es = null, poll = null

    async function api(path, method = "GET", body = null, auth = true) {
      try {
        const headers = {}
        if (body !== null && body !== undefined) headers["Content-Type"] = "application/json"
        if (auth && token.value) headers["Authorization"] = "Bearer " + token.value
        const r = await fetch(path, { method, headers, body: body !== null && body !== undefined ? JSON.stringify(body) : undefined })
        const text = await r.text()
        try { return JSON.parse(text) } catch (x) { return { code: -1, message: "服务响应异常（HTTP " + r.status + "）" } }
      } catch (x) { return { code: -1, message: "网络连接不稳定，请稍后重试" } } }
    async function uploadFile(file) { const fd = new FormData(); fd.append("file", file); const r = await fetch("/api/c/media/upload", { method: "POST", body: fd }); return r.json() }

    async function loadSiteInfo() {
      const r = await api("/api/c/site-info", "GET", null, false)
      if (r.code === 0 && r.data) {
        const d = r.data
        siteInfo.value = { siteName: d.siteName || "活动中心", logoUrl: d.logoUrl || "", tagline: d.tagline || "", footerText: d.footerText || "" }
        try { document.title = siteInfo.value.siteName + (siteInfo.value.tagline ? " · " + siteInfo.value.tagline : "") } catch (e) {}
      } }
    async function loadPub() { const r = await api("/api/c/crypto/bootstrap", "GET", null, false); if (r.code === 0) pubKey.value = r.data.publicKeyHex }
    async function loadList() { const r = await api("/api/c/activities?size=50", "GET", null, false); if (r.code === 0) { list.value = r.data || []; for (const a of list.value) fetchCd(a) } }
    async function fetchCd(a) { const r = await api("/api/c/activities/" + a.code + "/countdown", "GET", null, false); if (r.code === 0) { a._cd = r.data; drift.value = r.data.serverNow - Date.now() } }
    async function loadCats() { const r = await api("/api/c/categories/nodes", "GET", null, false); if (r.code === 0) catNodes.value = r.data || [] }
    async function loadSites() { const r = await api("/api/c/sites", "GET", null, false); if (r.code === 0) sites.value = r.data || [] }
    async function loadRegForm() { const r = await api("/api/c/account/reg-form", "GET", null, false); if (r.code === 0 && r.data) regExtraFields.value = r.data.fields || [] }
    async function loadProfile() {
      if (!token.value) { profile.value = null; return }
      const r = await api("/api/c/account/me")
      if (r.code === 0) { profile.value = r.data; nicknameDraft.value = (r.data && r.data.nickname) || ""; applyProfilePrefill() } else { token.value = ""; localStorage.removeItem("acUserToken"); profile.value = null } }
    function siteUidOf(p, siteId) {
      if (!p || !p.sites || !siteId) return ""
      const hit = p.sites.find((x) => String(x.site_id) === String(siteId))
      return hit ? String(hit.external_uid || "") : "" }
    function applyProfilePrefill() {
      const p = profile.value
      if (!p) return
      if (p.phoneSelf) {
        const pf = formFields.value.find((f) => f.type === "phone")
        if (pf && (!formVals[pf.key] || String(formVals[pf.key]).trim() === "")) formVals[pf.key] = p.phoneSelf
        if (!ship.phone) ship.phone = p.phoneSelf
      }
      // 站点用户ID 专用字段：自动带入当前登录用户在该站点绑定的用户ID（已有内容不覆盖，用户可手动修改）
      for (const f of formFields.value) {
        if (f.type !== "site_uid" || !f.siteId) continue
        const cur = formVals[f.key]
        if (cur === undefined || String(cur).trim() === "") { const v = siteUidOf(p, f.siteId); if (v !== "") formVals[f.key] = v }
      }
      for (const f of (voucher.value.fields || [])) {
        if (f.type !== "site_uid" || !f.siteId) continue
        const cur = vVals[f.key]
        if (cur === undefined || String(cur).trim() === "") { const v = siteUidOf(p, f.siteId); if (v !== "") vVals[f.key] = v }
      }
    }

    function setToken(t, p) { token.value = t; profile.value = p || null; if (p) { nicknameDraft.value = p.nickname || ""; applyProfilePrefill() } if (t) { localStorage.setItem("acUserToken", t); clearRegDraft(); authDraftRestored = false } else localStorage.removeItem("acUserToken") }
    function logout() { setToken("", null); view.value = "list" }
    function openAuth(tab, backCode) { authTab.value = tab || "login"; backAfterAuth.value = backCode || ""; authErr.value = ""; view.value = "auth"; window.scrollTo(0, 0) }
    function goAccount() { if (!token.value) { openAuth("login"); return } loadProfile(); view.value = "account"; window.scrollTo(0, 0) }
    async function loadAddressRegions() {
      if (addressRegions.value) return addressRegions.value
      try { const cached = sessionStorage.getItem("acCnAddrRegions"); if (cached) { addressRegions.value = JSON.parse(cached); return addressRegions.value } } catch (e) {}
      const r = await api("/api/c/address/regions", "GET", null, false)
      if (r.code === 0 && Array.isArray(r.data)) { addressRegions.value = r.data; try { sessionStorage.setItem("acCnAddrRegions", JSON.stringify(r.data)) } catch (e) {} return r.data }
      return null }
    async function loadMyRewards() {
      if (!token.value) { myRewards.value = []; return }
      myRewardsLoading.value = true; myRewardsMsg.value = ""
      const r = await api("/api/c/rewards/mine", "GET", null, true)
      myRewardsLoading.value = false
      if (r.code === 0 && Array.isArray(r.data)) myRewards.value = r.data
      else myRewardsMsg.value = r.message || "奖励加载失败" }
    async function openMyRewards() { if (!token.value) { openAuth("login"); return } view.value = "myrewards"; window.scrollTo(0, 0); await loadMyRewards() }
    function copyRewardTrack(code) { try { if (navigator.clipboard) navigator.clipboard.writeText(String(code || "")) } catch (e) {} myRewardsMsg.value = "快递单号已复制：" + code }

    async function doLogin() {
      authErr.value = ""; authOk.value = ""
      if (!agreeUser.value || !agreePrivacy.value) { authErr.value = "请先完整阅读并勾选同意《用户服务协议》和《隐私政策》"; return }
      if (verifyCfg.value.loginPwdEnabled === false) { authErr.value = "密码登录方式已关闭，请切换到「验证码登录」"; return }
      if (!loginIdf.value.trim() || !loginPw.value) { authErr.value = "请输入手机号或邮箱及登录密码"; return }
      if (verifyCfg.value.loginNeedCode && !loginCode.value.trim()) { authErr.value = "后台已开启高安全模式：密码登录还需填写登录验证码"; return }
      authBusy.value = true
      const r = await api("/api/c/account/login", "POST", { identifier: loginIdf.value.trim(), password: loginPw.value, code: loginCode.value.trim(), agreeUser: true, agreePrivacy: true }, false)
      authBusy.value = false
      if (r.code !== 0) { authErr.value = r.message || "登录失败"; return }
      setToken(r.data.token, r.data.profile); loginPw.value = ""; loginCode.value = ""; mockHint.value = ""
      if (backView.value === "myregs") { backView.value = ""; await goMyRegs() }
      else if (backAfterAuth.value) { openDetail({ code: backAfterAuth.value }); backAfterAuth.value = "" } else goAccount() }
    async function doLoginByCode() {
      authErr.value = ""; authOk.value = ""
      if (!agreeUser.value || !agreePrivacy.value) { authErr.value = "请先完整阅读并勾选同意《用户服务协议》和《隐私政策》"; return }
      if (verifyCfg.value.loginCodeEnabled === false) { authErr.value = "验证码登录方式已关闭，请切换到「密码登录」"; return }
      const idf = loginIdf.value.trim()
      if (!idf) { authErr.value = "请先填写手机号或邮箱"; return }
      if (!loginCode.value.trim()) { authErr.value = "请填写登录验证码"; return }
      const isEmail = idf.includes("@")
      if (isEmail && verifyCfg.value.emailEnabled === false) { authErr.value = "邮箱验证码通道未开启，请改用手机号短信验证码登录或密码登录"; return }
      if (!isEmail && verifyCfg.value.smsEnabled === false) { authErr.value = "短信验证码通道未开启，请改用邮箱验证码登录或密码登录"; return }
      authBusy.value = true
      const r = await api("/api/c/account/login-code", "POST", { identifier: idf, code: loginCode.value.trim(), agreeUser: true, agreePrivacy: true }, false)
      authBusy.value = false
      if (r.code !== 0) { authErr.value = r.message || "验证码登录失败"; return }
      setToken(r.data.token, r.data.profile); loginCode.value = ""; loginPw.value = ""; mockHint.value = ""
      if (backView.value === "myregs") { backView.value = ""; await goMyRegs() }
      else if (backAfterAuth.value) { openDetail({ code: backAfterAuth.value }); backAfterAuth.value = "" } else goAccount() }
    function addRegRow() { if (regRows.value.length < Math.max(1, sites.value.length)) regRows.value.push({ siteId: "", externalUid: "", showGuide: false }) }
    function delRegRow(i) { if (regRows.value.length > 1) regRows.value.splice(i, 1) }
    async function doRegister() {
      authErr.value = ""
      const ps = pwStrength(regPw.value)
      if (!ps.ok) { authErr.value = "密码强度未达标：需至少 8 位，且大写字母、小写字母、数字、特殊符号至少包含其中 3 类"; return }
      if (regPw.value !== regPw2.value) { authErr.value = "两次输入的密码不一致，请核对确认密码栏"; return }
      if (!agreeUser.value || !agreePrivacy.value) { authErr.value = "请先完整阅读并勾选同意《用户服务协议》和《隐私政策》后再注册"; return }
      const isPhoneReg = regMode.value !== "email"
      const phoneV = regPhone.value.trim(), emailV = regEmail.value.trim().toLowerCase()
      if (isPhoneReg) { if (!/^1\d{10}$/.test(phoneV)) { authErr.value = "请输入正确的 11 位手机号"; return } }
      else if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(emailV)) { authErr.value = "请输入正确的邮箱地址"; return }
      if (!regRows.value.length) { authErr.value = "请至少选择一个站点并填写站点用户 ID"; return }
      for (const r of regRows.value) { if (!r.siteId || !r.externalUid.trim()) { authErr.value = "请为每个已选站点填写对应用户 ID（或删除多余行）"; return } }
      const ids = regRows.value.map((r) => String(r.siteId))
      if (new Set(ids).size !== ids.length) { authErr.value = "同一个站点只能选择一个并填写一个用户 ID"; return }
      if (verifyCfg.value.regNeedCode) {
        if (isPhoneReg && verifyCfg.value.smsEnabled === false) { authErr.value = "短信验证码通道未开启，暂无法使用手机号注册；请切换到「邮箱注册」或改用密码登录/验证码登录（邮箱或手机号均可）"; return }
        if (!isPhoneReg && verifyCfg.value.emailEnabled === false) { authErr.value = "邮箱验证码通道未开启，暂无法使用邮箱注册；请切换到「手机号注册」"; return }
        if (!regCode.value.trim()) { authErr.value = "已开启注册验证码校验，请填写" + (isPhoneReg ? "手机短信" : "邮箱") + "验证码"; return }
      }
      authBusy.value = true
      const payload = { phone: isPhoneReg ? phoneV : "", email: isPhoneReg ? "" : emailV, password: regPw.value, confirmPassword: regPw2.value, agreeUser: true, agreePrivacy: true, code: verifyCfg.value.regNeedCode ? regCode.value.trim() : "", codeTarget: verifyCfg.value.regNeedCode ? (isPhoneReg ? phoneV : emailV) : "", siteBindings: regRows.value.map((r) => ({ siteId: String(r.siteId), externalUid: r.externalUid.trim() })), extra: Object.assign({}, regExtra) }
      const r = await api("/api/c/account/register", "POST", payload, false)
      authBusy.value = false
      if (r.code !== 0) { authErr.value = r.message || "注册失败"; return }
      setToken(r.data.token, r.data.profile); regPw.value = ""; regPw2.value = ""; regCode.value = ""; mockHint.value = ""
      if (backView.value === "myregs") { backView.value = ""; await goMyRegs() }
      else if (backAfterAuth.value) { openDetail({ code: backAfterAuth.value }); backAfterAuth.value = "" } else goAccount() }
    async function changeMyPassword() {
      chgMsg.value = ""; chgErr.value = ""
      const ps = pwStrength(chgPw.value)
      if (!oldPw.value) { chgErr.value = "请输入当前登录密码"; return }
      if (!ps.ok) { chgErr.value = "新密码不符合要求：至少 8 位，且大写字母、小写字母、数字、特殊符号至少包含 3 类"; return }
      if (chgPw.value !== chgPw2.value) { chgErr.value = "两次输入的新密码不一致"; return }
      if (oldPw.value === chgPw.value) { chgErr.value = "新密码不能与当前密码相同"; return }
      chgBusy.value = true
      const r = await api("/api/c/account/change-password", "POST", { oldPassword: oldPw.value, newPassword: chgPw.value, confirmPassword: chgPw2.value }, true)
      chgBusy.value = false
      if (r.code === 0) { chgMsg.value = (r.data && r.data.message) || "登录密码已修改"; oldPw.value = ""; chgPw.value = ""; chgPw2.value = "" }
      else chgErr.value = r.message || "修改失败" }
    function fillStrongChgPw() { const v = genStrongPw(); chgPw.value = v; chgPw2.value = v; chgMsg.value = "已生成高强度随机密码并填入两栏，请妥善保存" }
    async function copyUserId() {
      const p = profile.value || {}; const id = String(p.userId || p.id || ""); if (!id) return
      let ok = false
      try { if (navigator.clipboard && navigator.clipboard.writeText) { await navigator.clipboard.writeText(id); ok = true } } catch (e) {}
      if (!ok) { try { const ta = document.createElement("textarea"); ta.value = id; ta.style.position = "fixed"; ta.style.opacity = "0"; document.body.appendChild(ta); ta.focus(); ta.select(); ok = document.execCommand("copy"); document.body.removeChild(ta) } catch (e) {} }
      nickMsg.value = ok ? ("用户 ID 已复制：" + id) : ("复制失败，请长按手动复制：" + id) }
    async function updateNickname() {
      nickMsg.value = ""; nickErr.value = ""
      const nick = String(nicknameDraft.value || "").trim()
      if (nick.length > 24) { nickErr.value = "昵称最多 24 个字"; return }
      profileBusy.value = true
      const r = await api("/api/c/account/nickname", "POST", { nickname: nick }, true)
      profileBusy.value = false
      if (r.code !== 0) { nickErr.value = r.message || "昵称保存失败"; return }
      profile.value = r.data; nicknameDraft.value = (r.data && r.data.nickname) || ""; nickMsg.value = nick ? "昵称已更新为「" + nick + "」" : "昵称已清空" }
    async function bindContact(type) {
      bindMsg.value = ""; bindErr.value = ""
      const isPhone = type === "phone"
      const val = (isPhone ? bindPhoneVal.value : bindEmailVal.value).trim()
      const pw = isPhone ? bindPhonePw.value : bindEmailPw.value
      if (isPhone ? !/^1\d{10}$/.test(val) : !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(val)) { bindErr.value = isPhone ? "请输入正确的 11 位手机号" : "请输入正确的邮箱地址"; return }
      if (!pw) { bindErr.value = "请输入当前登录密码以确认身份"; return }
      bindBusy.value = true
      const r = await api("/api/c/account/bind-contact", "POST", { type: isPhone ? "phone" : "email", value: val, password: pw }, true)
      bindBusy.value = false
      if (r.code !== 0) { bindErr.value = r.message || (isPhone ? "手机号绑定失败" : "邮箱绑定失败"); return }
      profile.value = r.data
      if (isPhone) { bindPhoneVal.value = ""; bindPhonePw.value = ""; bindMsg.value = "手机号已绑定，现在可以使用手机号 + 密码 / 手机号 + 短信验证码登录" }
      else { bindEmailVal.value = ""; bindEmailPw.value = ""; bindMsg.value = "邮箱已绑定，现在可以使用邮箱 + 密码 / 邮箱 + 邮箱验证码登录" } }
    const posterOpen = ref(false), posterBusy = ref(false), posterErr = ref(""), posterUrl = ref(""), posterTip = ref(""), posterCode = ref("")
    const EXT_DOC_HOSTS = ["yuque.com", "feishu.cn", "larksuite.com", "kdocs.cn", "wps.cn", "wps.com", "docs.qq.com", "shimo.im", "notion.so", "notion.site", "docs.google.com", "dingtalk.com"]
    const extDocOpen = ref(false), extDocUrl = ref(""), extDocTitle = ref(""), extDocPlatform = ref(""), extDocMode = ref("read"), extDocRead = ref(null), extDocBusy = ref(false), extDocErr = ref(""), extDocEmbedKey = ref(0)
    function extHostOf(u) { try { return new URL(u, location.href).hostname.toLowerCase() } catch (e) { return "" } }
    function isDocHost(host) { return EXT_DOC_HOSTS.some((d) => host === d || host.endsWith("." + d)) }
    function docPlatformOf(u) { const h = extHostOf(u); if (h.endsWith("yuque.com")) return "语雀"; if (h.endsWith("feishu.cn") || h.endsWith("larksuite.com")) return "飞书"; if (h.endsWith("kdocs.cn") || h.endsWith("wps.cn") || h.endsWith("wps.com")) return "WPS 文档"; if (h.endsWith("docs.qq.com")) return "腾讯文档"; if (h.endsWith("shimo.im")) return "石墨文档"; if (h.endsWith("notion.so") || h.endsWith("notion.site")) return "Notion"; if (h.endsWith("docs.google.com")) return "Google 文档"; if (h.endsWith("dingtalk.com")) return "钉钉文档"; return "外部文档" }
    async function loadExtDocRead() {
      if (!extDocUrl.value) return
      extDocBusy.value = true; extDocErr.value = ""
      const r = await api("/api/c/ext-doc/read?url=" + encodeURIComponent(extDocUrl.value), "GET", null, false)
      extDocBusy.value = false
      if (r.code === 0 && r.data) { extDocRead.value = r.data; if (r.data.title && (!extDocTitle.value || extDocTitle.value === (extDocPlatform.value + "文档"))) extDocTitle.value = r.data.title }
      else { extDocErr.value = r.message || "读取文档内容失败"; extDocRead.value = null } }
    function openExtDoc(url, title, platform) {
      if (!/^https?:\/\//i.test(String(url || ""))) return
      extDocUrl.value = url; extDocPlatform.value = platform || docPlatformOf(url); extDocTitle.value = title || (extDocPlatform.value + "文档")
      extDocRead.value = null; extDocErr.value = ""; extDocBusy.value = false; extDocOpen.value = true
      if (isDocHost(extHostOf(url))) { extDocMode.value = "read"; loadExtDocRead() }
      else { extDocMode.value = "embed"; extDocEmbedKey.value++; extDocRead.value = { unsupported: true } } }
    function switchExtDoc(mode) {
      if (mode === "embed") { extDocMode.value = "embed"; extDocEmbedKey.value++; return }
      extDocMode.value = "read"
      if (!isDocHost(extHostOf(extDocUrl.value))) { extDocErr.value = "该网站暂不支持自动提取正文，请使用「嵌入原网页」或「新窗口打开」"; extDocRead.value = null; return }
      if (!extDocRead.value || extDocErr.value) loadExtDocRead() }
    function closeExtDoc() { extDocOpen.value = false; extDocBusy.value = false; extDocErr.value = "" }
    function onExtDocClick(ev) {
      // 阅读器弹窗内的「新窗口打开」等链接必须走浏览器默认行为，不能再被文档级拦截器吞掉
      if (ev.target && ev.target.closest && ev.target.closest(".ext-doc-modal")) return
      const a = ev.target && ev.target.closest ? ev.target.closest("a") : null
      if (!a) return
      const href = a.getAttribute("href") || ""
      if (!/^https?:\/\//i.test(href)) return
      const host = extHostOf(href)
      if (!a.classList.contains("ext-doc-link") && !isDocHost(host)) return
      ev.preventDefault()
      const t = a.getAttribute("data-ext-title") || (a.textContent || "").replace(/^📄\s*/, "").replace(/（点击在当前页面查看）\s*$/, "").trim()
      openExtDoc(href, t, a.getAttribute("data-ext-platform") || docPlatformOf(href)) }
    function onExtDocKey(ev) { if (ev.key === "Escape" && extDocOpen.value) closeExtDoc() }
    async function openPoster() {
      const c = current.value; if (!c || !c.code) return
      posterOpen.value = true; posterBusy.value = true; posterErr.value = ""; posterTip.value = ""; posterUrl.value = ""; posterCode.value = c.code
      try {
        const shareUrl = buildShareUrl(c.code)
        const data = { code: c.code, title: c.title, summary: c.summary, cover: c.cover, category: c.category, siteName: siteInfo.value.siteName, tagline: siteInfo.value.tagline, logoUrl: siteInfo.value.logoUrl, siteHost: (typeof location !== "undefined" ? location.host : ""), startAt: c.start_at, endAt: c.end_at, regStartAt: c.reg_start_at, regEndAt: c.reg_end_at, isRecur: c.recurEnabled === 1, periodLabel: c.periodLabel || "", perCycleReg: c.per_cycle_reg === 1, shareUrl }
        let url = ""
        try {
          const canvas = document.createElement("canvas")
          await renderPoster(canvas, data)
          url = canvas.toDataURL("image/png")
        } catch (e1) {
          const canvas2 = document.createElement("canvas")
          await renderPoster(canvas2, data, { skipCover: true })
          url = canvas2.toDataURL("image/png")
        }
        posterUrl.value = url
      } catch (e) { posterErr.value = "海报生成失败：当前浏览器不支持 Canvas 海报绘制，请升级浏览器后重试" }
      posterBusy.value = false
    }
    async function sharePosterNow() {
      const c = current.value || {}; const shareUrl = buildShareUrl(c.code)
      try {
        if (posterUrl.value && navigator.share) {
          const blob = await (await fetch(posterUrl.value)).blob()
          const file = new File([blob], "activity-poster-" + c.code + ".png", { type: "image/png" })
          if (navigator.canShare && navigator.canShare({ files: [file] })) { await navigator.share({ files: [file], title: c.title || "活动分享", text: (c.summary || "") + " " + shareUrl }); posterTip.value = "已调起系统分享"; return }
          await navigator.share({ title: c.title || "活动分享", text: c.summary || "", url: shareUrl }); posterTip.value = "已调起系统分享"; return
        }
      } catch (e) { if (e && e.name === "AbortError") return }
      posterTip.value = "当前浏览器不支持一键分享，请长按上方海报图片保存到相册，再发送给好友"
    }
    function downloadPosterNow() {
      if (!posterUrl.value) return
      try { const a = document.createElement("a"); a.href = posterUrl.value; a.download = "活动海报-" + (posterCode.value || "activity") + ".png"; document.body.appendChild(a); a.click(); a.remove(); posterTip.value = "如未自动下载，请长按海报图片保存到相册" }
      catch (e) { posterTip.value = "请长按海报图片保存到相册" }
    }
    async function copyShareLink() {
      const url = buildShareUrl(posterCode.value || (current.value && current.value.code))
      try { await navigator.clipboard.writeText(url); posterTip.value = "活动链接已复制：" + url } catch (e) { posterTip.value = "复制失败，请手动复制：" + url }
    }
    function closePoster() { posterOpen.value = false }
    async function addMySite() {
      if (!nsSiteId.value || !nsUid.value.trim()) { alert("请选择站点并填写站点用户 ID"); return }
      const r = await api("/api/c/account/sites", "POST", { siteId: String(nsSiteId.value), externalUid: nsUid.value.trim() })
      if (r.code === 0) { profile.value = r.data; nsSiteId.value = ""; nsUid.value = ""; nsGuide.value = false; alert("站点绑定成功，相关站点专属活动将自动识别匹配") }
      else alert(r.message || "绑定失败") }
    function siteMatchesOf(a, prof) {
      if (!prof || !prof.sites || a.scope_type !== "SITE") return false
      let arr = []
      try { arr = JSON.parse(a.site_ids_json || "[]") } catch (x) { arr = [] }
      const uids = prof.sites.map((s) => String(s.site_id))
      return arr.some((id) => uids.includes(String(id))) }

    async function openDetail(a) {
      view.value = "detail"; current.value = Object.assign({}, a); success.value = null; msg.value = ""
      consent.value = false; consentRead.value = false; consentOpen.value = false
      unlockedDocs.value = null; docErr.value = ""; vCred.value = null; vStatus.value = "NONE"; vNote.value = ""; vErr.value = ""; vMsg.value = ""
      for (const k in formVals) delete formVals[k]
      for (const k in vVals) delete vVals[k]
      Object.assign(ship, { receiver: "", phone: (profile.value && profile.value.phoneSelf) || "", province: "", city: "", district: "", detail: "", postalCode: "" })
      window.scrollTo(0, 0)
      await loadDetail(a.code) }
    async function loadDetail(code) {
      const r = await api("/api/c/activities/" + code, "GET", null, false)
      if (r.code !== 0) { msg.value = r.message; return }
      current.value = Object.assign({}, r.data)
      if (Number(current.value.reward_enabled || 0) === 1 && current.value.reward_type === "PHYSICAL") loadAddressRegions()
      memberDocCount.value = Number(r.data.member_doc_count || 0)
      const c = await api("/api/c/activities/" + code + "/countdown", "GET", null, false)
      if (c.code === 0 && c.data) { current.value._cd = c.data; drift.value = c.data.serverNow - Date.now() }
      await Promise.all([loadForm(code), loadElig(code), loadVoucherMeta(code)])
      if (token.value) {
        await loadMyRegs()
        if (activeRegForCode(code)) {
          const ur = await api("/api/c/activities/" + code + "/member-docs", "POST", {}, true)
          if (ur.code === 0 && ur.data) { unlockedDocs.value = ur.data.docs || []; docOpenId.value = unlockedDocs.value.length ? String(unlockedDocs.value[0].id) : "" }
          await loadVoucherByAccount(code)
        } else { unlockedDocs.value = null }
      }
      try {
        const saved = sessionStorage.getItem("acMdoc_" + code)
        if (saved) { const cr = JSON.parse(saved); docRCode.value = cr.r; docTail4.value = cr.t; await unlockMemberDocs(false); await loadVoucherView(cr.r, cr.t, true) }
      } catch (x) {} }
    async function loadElig(code) { const r = await api("/api/c/activities/" + code + "/eligibility", "GET", null, true); if (r.code === 0) elig.value = r.data }
    async function loadForm(code) {
      formLoading.value = true; formError.value = ""; formState.value = "ok"; formFields.value = []
      const f = await api("/api/c/activities/" + code + "/form", "GET", null, false)
      formLoading.value = false
      if (f.code === 0 && f.data && Array.isArray(f.data.fields)) { formFields.value = f.data.fields; applyProfilePrefill() }
      else if (f.code === 4001) { formState.value = "closed"; formError.value = f.message || "该活动暂未开放报名表单" }
      else { formState.value = "error"; formError.value = f.message || "报名表加载失败" } }
    async function loadVoucherMeta(code) {
      const r = await api("/api/c/activities/" + code + "/voucher-form", "GET", null, false)
      if (r.code === 0) { voucher.value = r.data || { enabled: false, fields: [] }; applyProfilePrefill() } }
    async function unlockMemberDocs(saveCred = true) {
      docErr.value = ""
      const r = await api("/api/c/activities/" + current.value.code + "/member-docs", "POST", { retrieveCode: docRCode.value.trim(), phoneTail4: docTail4.value.trim() }, false)
      if (r.code === 0) {
        unlockedDocs.value = (r.data && r.data.docs) || []
        docOpenId.value = unlockedDocs.value.length ? String(unlockedDocs.value[0].id) : ""
        if (saveCred) { try { sessionStorage.setItem("acMdoc_" + current.value.code, JSON.stringify({ r: docRCode.value.trim(), t: docTail4.value.trim() })) } catch (x) {} }
      } else if (saveCred) docErr.value = r.message || "验证失败，请检查取回码与手机号后 4 位"
      return r.code === 0 }
    async function loadVoucherView(rCode, tail, silent) {
      const r = await api("/api/c/vouchers/view", "POST", { activityCode: current.value.code, retrieveCode: rCode.trim(), phoneTail4: tail.trim() }, false)
      if (r.code === 0) {
        vCred.value = { r: rCode.trim(), t: tail.trim() }; vStatus.value = r.data.status; vNote.value = r.data.reviewNote || ""; vErr.value = ""
        vEdit.value = { canEdit: r.data.canEdit !== false, editHint: r.data.editHint || "", editRemaining: r.data.editRemaining, editMax: r.data.editMax }
        for (const k in vVals) { delete vVals[k] }
        if (r.data.data) Object.assign(vVals, r.data.data)
        return true }
      if (!silent) vErr.value = r.message || "凭据核验失败"
      return false }

    async function loadVoucherByAccount(code) {
      const r = await api("/api/c/vouchers/view", "POST", { activityCode: code }, true)
      if (r.code === 0) { vCred.value = { byAccount: true }; vStatus.value = r.data.status; vNote.value = r.data.reviewNote || ""; vErr.value = ""; vEdit.value = { canEdit: r.data.canEdit !== false, editHint: r.data.editHint || "", editRemaining: r.data.editRemaining, editMax: r.data.editMax }; for (const k in vVals) { delete vVals[k] } if (r.data.data) Object.assign(vVals, r.data.data) }
      return r }
    function goQuery() { return goMyRegs() }
    async function loadMyRegs() {
      if (!token.value) { myRegs.value = []; return }
      myLoading.value = true
      const r = await api("/api/c/account/registrations", "GET")
      myLoading.value = false
      if (r.code === 0 && Array.isArray(r.data)) myRegs.value = r.data
    }
    async function goMyRegs() {
      if (!token.value) { backView.value = "myregs"; openAuth("login"); return }
      view.value = "myregs"; current.value = null; myMsg.value = ""; editMineId.value = ""; window.scrollTo(0, 0)
      await loadMyRegs() }
    function activeRegForCode(code) {
      return myRegs.value.find(r => r.code === code && r.status !== "CANCELLED" && r.status !== "REJECTED") || null }
    function toggleEditMine(r) {
      if (editMineId.value === String(r.id)) { editMineId.value = ""; return }
      if (r && r.canEdit === false) { myMsg.value = r.editReason || "当前不可修改报名信息"; return }
      editMineId.value = String(r.id); for (const k in editMineVals) delete editMineVals[k] }
    async function saveEditMine(r) {
      myMsg.value = ""
      const r2 = await api("/api/c/account/registrations/" + r.id, "PUT", { answers: Object.assign({}, editMineVals) })
      if (r2.code === 0) { editMineId.value = ""; myMsg.value = "报名信息已更新，需管理员再次审核后生效"; await loadMyRegs(); if (current.value && view.value === "detail") await loadDetail(current.value.code) }
      else myMsg.value = r2.message || "修改失败" }
    async function cancelMineByUser(r) {
      if (!confirm("确定取消「" + r.title + "」的报名吗？取消后名额立即释放。")) return
      myMsg.value = ""
      const r2 = await api("/api/c/account/registrations/" + r.id + "/cancel", "POST", {})
      if (r2.code === 0) { myMsg.value = r2.data && r2.data.message || "已取消报名"; editMineId.value = ""; await loadMyRegs(); if (current.value && view.value === "detail") await loadDetail(current.value.code) }
      else myMsg.value = r2.message || "取消失败" }
    function goList() { view.value = "list"; current.value = null; loadList() }
    function cdOf(a) {
      nowTick.value; const cd = a && a._cd
      if (!cd) return { label: "实时同步", text: "查看详情", warm: false, phase: "BEFORE", sub: "" }
      const n = Date.now() + drift.value
      if (cd.ended || cd.phase === "ENDED") return { label: "已结束", text: "已结束", warm: false, phase: "ENDED", sub: "" }
      const target = Number(cd.targetAt || 0)
      const text = target > n ? durStr(target - n) : (cd.label || "进行中")
      const warm = target > n && (target - n) < 3600000
      const phase = cd.inSession ? "RUNNING" : "BEFORE"
      let sub = ""
      const regEndEff = Number(cd.regEffectiveEndAt || 0)
      if (cd.regOpen && cd.targetKind !== "REG_END" && regEndEff > n) sub = "报名中 · 距报名截止 " + durStr(regEndEff - n)
      else if (cd.regOpen && cd.inSession) sub = "当前仍可继续报名"
      return { label: cd.label || "倒计时", text, warm, phase, sub } }
    function catChildren(pid) { return catNodes.value.filter((c) => String(c.parentId || "") === String(pid)).sort((a, b) => Number(a.sort || 0) - Number(b.sort || 0)) }
    const l1Cats = computed(() => catChildren(""))
    const l2Cats = computed(() => selL1.value === "ALL" ? [] : catChildren(selL1.value))
    const l3Cats = computed(() => selL2.value === "ALL" ? [] : catChildren(selL2.value))
    function descIdSet(id) {
      const s = new Set([String(id)]), q = [String(id)]
      while (q.length) { const cur = q.shift(); for (const n of catNodes.value) if (String(n.parentId || "") === cur && !s.has(String(n.id))) { s.add(String(n.id)); q.push(String(n.id)) } }
      return s }
    const activeCatKey = computed(() => selL3.value !== "ALL" ? selL3.value : selL2.value !== "ALL" ? selL2.value : selL1.value)
    const filtered = computed(() => {
      const key = activeCatKey.value
      const allow = key === "ALL" ? null : descIdSet(key)
      return list.value.filter((a) =>
        (!allow || (a.category_id != null && allow.has(String(a.category_id)))) &&
        (filter.value === "all" || (filter.value === "open" ? (isQuotaFullOpenAct(a) || cdOf(a).phase !== "ENDED") : (cdOf(a).phase === "ENDED" && !isQuotaFullOpenAct(a))))) })

    function isSens(f) { return (f.sensitiveLevel && f.sensitiveLevel !== "GENERAL") || f.type === "phone" || f.type === "idcard" }
    function fieldControl(f, target) {
      if (f.type === "image" || f.type === "video" || f.type === "file") return mediaFieldWidget(f, target, msg)
      const v = target[f.key] === undefined ? "" : target[f.key]
      const set = (val) => { target[f.key] = val }
      if (f.type === "textarea") return e("textarea", { value: v, onInput: (ev) => set(ev.target.value), placeholder: f.placeholder || ("请填写" + f.label) })
      if (f.type === "select") return e("select", { value: v, onChange: (ev) => set(ev.target.value) }, e("option", { value: "" }, "请选择"), (f.options || []).map((o) => e("option", { value: o }, o)))
      if (f.type === "radio" || f.type === "checkbox") return e("div", { class: "radios" }, (f.options || []).map((o) => e("span", { class: "ropt" + (v === o ? " on" : ""), onClick: () => set(o) }, o)))
      const t = f.type === "number" ? "number" : f.type === "date" ? "date" : f.type === "time" ? "time" : f.type === "phone" ? "tel" : "text"
      const ph = f.placeholder || (f.type === "site_uid" ? ("自动带入" + (f.siteName || "站点") + "用户ID，可手动修改") : ("请输入" + f.label))
      return e("input", { type: t, value: v, onInput: (ev) => set(ev.target.value), placeholder: ph }) }

    function mediaRuleOf(f) {
      const defExts = f.type === "image" ? ["jpg","jpeg","png","webp","gif"] : f.type === "video" ? ["mp4","mov","m4v","webm"] : ["pdf","doc","docx","xls","xlsx","ppt","pptx","zip","rar","txt"]
      const exts = Array.isArray(f.acceptExts) && f.acceptExts.length ? f.acceptExts.map((x) => String(x).toLowerCase()) : defExts
      return { maxCount: Math.max(1, Math.min(9, Number(f.maxCount) || 1)), minCount: Math.max(0, Math.min(9, Number(f.minCount) || 0)), maxSizeMB: Math.max(1, Math.min(20, Number(f.maxSizeMB) || (f.type === "video" ? 20 : 10))), exts }
    }
    function mediaValueList(target, key) { return String(target[key] || "").split(",").map((x) => x.trim()).filter(Boolean) }
    async function uploadMediaFiles(f, fileList, target, errSink) {
      const rule = mediaRuleOf(f)
      let list = mediaValueList(target, f.key)
      const files = Array.from(fileList || [])
      for (const file of files) {
        if (list.length >= rule.maxCount) { errSink.value = "「" + (f.label || f.key) + "」最多上传 " + rule.maxCount + " 个文件，已超出上限"; break }
        const ext = (String(file.name || "").split(".").pop() || "").toLowerCase()
        if (!rule.exts.includes(ext)) { errSink.value = "「" + (f.label || f.key) + "」不支持 ." + ext + " 文件，仅允许：" + rule.exts.join(" / "); continue }
        if (file.size > rule.maxSizeMB * 1024 * 1024) { errSink.value = "「" + (f.label || f.key) + "」单个文件不能超过 " + rule.maxSizeMB + "MB（当前 " + (file.size / 1024 / 1024).toFixed(1) + "MB）"; continue }
        try {
          const r = await uploadFile(file)
          if (r.code === 0 && r.data && r.data.url) { list = list.concat([r.data.url]); target[f.key] = list.join(",") }
          else errSink.value = r.message || "文件上传失败"
        } catch (x) { errSink.value = "上传异常，请重试" }
      }
    }
    function removeMediaItem(f, target, idx, errSink) {
      const list = mediaValueList(target, f.key); list.splice(idx, 1); target[f.key] = list.join(",")
      if (errSink) errSink.value = ""
    }
    function mediaFieldWidget(f, target, errSink) {
      const rule = mediaRuleOf(f)
      const list = mediaValueList(target, f.key)
      const accept = rule.exts.map((x) => "." + x).join(",")
      const uploading = vUploading.value[f.key] || false
      const preview = (url, idx) => {
        const ext = (url.split(".").pop() || "").toLowerCase()
        const isVid = f.type === "video" || ["mp4","mov","m4v","webm"].includes(ext)
        const isImg = f.type === "image" || ["jpg","jpeg","png","webp","gif","bmp"].includes(ext)
        return e("div", { class: "media-item", key: "m_" + idx }, [
          isImg ? e("img", { src: url, class: "v-prev-img m-prev-img" }) : isVid ? e("video", { src: url, controls: true, class: "v-prev-video m-prev-video" }) : e("a", { href: url, target: "_blank", class: "media-file-link" }, "📎 查看附件 " + (idx + 1) + " ↗"),
          e("button", { type: "button", class: "media-remove-btn", onClick: () => removeMediaItem(f, target, idx, errSink) }, "移除"),
        ])
      }
      return e("div", { class: "media-field-box" }, [
        e("div", { class: "media-rule-hint" }, "最多 " + rule.maxCount + " 个" + (rule.minCount > 0 ? "（至少 " + rule.minCount + " 个）" : "") + " · 单个 ≤ " + rule.maxSizeMB + "MB · 支持：" + rule.exts.join(" / ")),
        list.length ? e("div", { class: "media-list" }, list.map((u, i) => preview(u, i))) : null,
        list.length < rule.maxCount ? e("label", { class: "v-file-btn media-upload-btn" }, uploading ? "上传中…" : ("选择" + (f.type === "image" ? "图片" : f.type === "video" ? "视频" : "附件") + "上传" + (rule.maxCount > 1 ? "（可多选）" : "") + " " + list.length + "/" + rule.maxCount),
          e("input", { type: "file", class: "v-file-input media-file-input", accept, multiple: rule.maxCount > 1, style: "display:none", disabled: uploading, onChange: async (ev) => {
            const files = ev.target.files; if (!files || !files.length) return
            vUploading.value[f.key] = true; if (errSink) errSink.value = ""
            await uploadMediaFiles(f, files, target, errSink || msg)
            vUploading.value[f.key] = false; try { ev.target.value = "" } catch (x) {}
          } })) : e("div", { class: "media-full-hint" }, "已达最多上传数量 " + rule.maxCount + " 个，可移除后重新上传"),
      ])
    }
    function voucherFieldControl(f) {
      if (f.type === "image" || f.type === "video" || f.type === "file") return mediaFieldWidget(f, vVals, vErr)
      return fieldControl(f, vVals) }
    async function submitReg() {
      msg.value = ""
      if (isQuotaFullOpenAct(current.value)) { msg.value = "名额已满，活动未结束，请等待管理员补充名额或提前结束活动"; return }
      if (current.value.scope_type === "SITE" && (!token.value || (elig.value && !elig.value.matched))) { msg.value = "请先登录且确保账号绑定的站点符合本活动要求后再报名"; return }
      const needShip = Number(current.value.reward_enabled || 0) === 1 && current.value.reward_type === "PHYSICAL"
      if (needShip) {
        if (!String(ship.receiver || "").trim()) { msg.value = "请填写实物奖励收件人姓名"; return }
        if (!/^1\d{10}$/.test(String(ship.phone || "").trim())) { msg.value = "请填写正确的收件手机号（11 位）"; return }
        if (!ship.province || !ship.city || !ship.district) { msg.value = "请选择完整的省 / 市 / 区县收件地址"; return }
        if (!String(ship.detail || "").trim() || String(ship.detail).trim().length < 5) { msg.value = "请填写详细收件地址（至少 5 个字）"; return }
        if (!/^\d{6}$/.test(String(ship.postalCode || "").trim())) { msg.value = "请填写 6 位邮编（选择区县后已自动匹配，可修改）"; return }
      }
      if (!consent.value || !consentRead.value) { msg.value = "请先阅读至底部并同意注意事项"; return }
      if (!pubKey.value) await loadPub()
      submitting.value = true
      try {
        const out = {}
        for (const f of formFields.value) {
          const v = formVals[f.key]
          if (v === undefined || v === "") continue
          if (isSens(f) && pubKey.value) out[f.key] = { cipher: hexToB64("04" + sm2.doEncrypt(String(v), pubKey.value, 1)) }
          else out[f.key] = v }
        const r = await api("/api/c/registrations", "POST", { activityCode: current.value.code, answers: out, shipping: needShip ? { receiver: String(ship.receiver).trim(), phone: String(ship.phone).trim(), province: ship.province, city: ship.city, district: ship.district, detail: String(ship.detail).trim(), postalCode: String(ship.postalCode).trim() } : null }, true)
        if (r.code === 0) {
          success.value = r.data; consent.value = false; consentRead.value = false;
          const phoneKey = (formFields.value.find((f) => f.type === "phone") || {}).key
          const pv = phoneKey && formVals[phoneKey] ? String(formVals[phoneKey]) : ""
          if (pv.length >= 4 && r.data.retrieveCode) {
            docRCode.value = r.data.retrieveCode; docTail4.value = pv.slice(-4)
            vQueryCode.value = r.data.retrieveCode; vQueryTail.value = pv.slice(-4)
            await unlockMemberDocs(true)
            await loadVoucherView(r.data.retrieveCode, pv.slice(-4), true) }
          const c = await api("/api/c/activities/" + current.value.code + "/countdown", "GET", null, false)
          if (c.code === 0) current.value = Object.assign({}, current.value, { quota_left: Math.max(0, Number(current.value.quota_left) - 1), _cd: c.data })
        } else msg.value = r.message
      } catch (x) { msg.value = "提交异常，请重试（已填内容已保留）" } finally { submitting.value = false } }

    async function submitVoucher() {
      vErr.value = ""; vMsg.value = ""
      if (!token.value && !vCred.value) { vErr.value = "请先登录并报名本活动"; return }
      const data = {}
      for (const k in vVals) { const v = vVals[k]; if (v !== undefined && v !== null && String(v).trim() !== "") data[k] = v }
      const byAccount = !!token.value
      const payload = { activityCode: current.value.code, data }
      if (!byAccount) { payload.retrieveCode = vCred.value.r; payload.phoneTail4 = vCred.value.t }
      const r = await api("/api/c/vouchers", "POST", payload, byAccount)
      if (r.code === 0) {
        vMsg.value = r.data.message || "凭证已提交"
        if (byAccount) await loadVoucherByAccount(current.value.code)
        else await loadVoucherView(vCred.value.r, vCred.value.t, true)
      } else vErr.value = r.message || "提交失败" }
    function copyCode() { if (navigator.clipboard) navigator.clipboard.writeText(success.value.retrieveCode); msg.value = "取回码已复制" }
    async function doQuery() {
      msg.value = ""; editing.value = false
      const r = await api("/api/c/registrations/by-code?retrieveCode=" + encodeURIComponent(qCode.value.trim()) + "&phoneTail4=" + encodeURIComponent(qTail.value.trim()), "GET", null, false)
      if (r.code === 0) qResult.value = r.data; else { qResult.value = null; msg.value = r.message } }
    function startEdit() { editing.value = true; msg.value = ""; for (const k in editVals) delete editVals[k] }
    async function saveEdit() {
      msg.value = ""
      const r = await api("/api/c/registrations/by-code", "PUT", { retrieveCode: qCode.value.trim(), phoneTail4: qTail.value.trim(), answers: editVals }, false)
      if (r.code === 0) { qResult.value = r.data; editing.value = false; msg.value = "报名信息已更新" } else msg.value = r.message }
    async function cancelReg() {
      if (!confirm("确定取消本次报名吗？取消后名额将被释放。")) return
      const r = await api("/api/c/registrations/by-code/cancel", "POST", { retrieveCode: qCode.value.trim(), phoneTail4: qTail.value.trim() }, false)
      if (r.code === 0) { msg.value = "报名已取消"; await doQuery() } else msg.value = r.message }

    function checkConsentBottom() {
      const el = consentBox.value
      if (!el) return
      const sh = el.scrollHeight || 0, ch = el.clientHeight || 0, st = el.scrollTop || 0
      const p = sh > 0 && sh <= ch + 4 ? 100 : Math.min(100, Math.max(1, Math.round((st + ch) / Math.max(1, sh) * 100)))
      readPct.value = p
      if ((sh > 0 && sh - (st + ch) <= 24) || (sh === 0 && st > 0)) readDone.value = true }
    function onConsentScroll() { checkConsentBottom() }
    async function loadPolicies() {
      const r = await api("/api/c/policies", "GET", null, false)
      if (r.code === 0 && Array.isArray(r.data)) {
        const m = {}; for (const d of r.data) m[d.key] = d; policies.value = m
        if (isPolicyVerRead("USER_AGREEMENT")) userRead.value = true
        if (isPolicyVerRead("PRIVACY_POLICY")) privacyRead.value = true
      } }
    loadPolicies()
    async function openConsentModal(topic) {
      const t = topic || "REG_NOTICE"; consentTopic.value = t
      let done = false
      if (t === "USER_AGREEMENT") done = isPolicyVerRead("USER_AGREEMENT")
      else if (t === "PRIVACY_POLICY") done = isPolicyVerRead("PRIVACY_POLICY")
      else done = false
      consentOpen.value = true; readDone.value = done; readPct.value = done ? 100 : 1
      await nextTick(); setTimeout(checkConsentBottom, 80) }
    function onConsentBoxChange(ev) {
      if (ev.target.checked) { ev.target.checked = false; consent.value = false; openConsentModal("REG_NOTICE") }
      else consent.value = false }
    function onPolicyBoxChange(which, ev) {
      const readOk = which === "user" ? userRead.value : privacyRead.value
      if (ev.target.checked && !readOk) { ev.target.checked = false; openConsentModal(which === "user" ? "USER_AGREEMENT" : "PRIVACY_POLICY") }
      else if (which === "user") agreeUser.value = ev.target.checked; else agreePrivacy.value = ev.target.checked }
    function fillStrongPw() { const v = genStrongPw(); regPw.value = v; regPw2.value = v; authOk.value = "已生成高强度随机密码并填入两栏，请妥善复制保存" }
    function agreeConsent() {
      if (!readDone.value) return
      const t = consentTopic.value
      const curDoc = policies.value && policies.value[t]
      if (t === "USER_AGREEMENT") { userRead.value = true; agreeUser.value = true; if (curDoc) markPolicyReadVersion(t, curDoc.version) }
      else if (t === "PRIVACY_POLICY") { privacyRead.value = true; agreePrivacy.value = true; if (curDoc) markPolicyReadVersion(t, curDoc.version) }
      else { consentRead.value = true; consent.value = true }
      consentOpen.value = false }

    async function loadVerifyCfg() { const r = await api("/api/c/auth/verify-switches", "GET", null, false); if (r.code === 0 && r.data) verifyCfg.value = r.data }
    const cdLeft = computed(() => Math.max(0, Math.ceil((cdEndAt.value - nowTick.value) / 1000)))
    async function sendVerifyCode(scene, channel, targetIn) {
      const target = (targetIn || "").trim()
      mockHint.value = ""; authErr.value = ""; authOk.value = ""
      if (!target) { authErr.value = channel === "SMS" ? "请先填写要接收验证码的手机号" : "请先填写要接收验证码的邮箱"; return }
      const r = await api("/api/c/auth/send-code", "POST", { scene, channel, target }, false)
      if (r.code === 0 && r.data) {
        cdKey.value = scene; cdEndAt.value = Date.now() + Number(r.data.cooldownSeconds || 60) * 1000
        mockHint.value = r.data.mock ? ("【模拟发送模式】本次验证码是 " + r.data.mockCode + "（正式上线关闭模拟模式后不会直接显示）") : (r.data.message || "验证码已发送")
      } else {
        const m = (r.message || "").match(/请\s*(\d+)\s*秒/)
        if (m) { cdKey.value = scene; cdEndAt.value = Date.now() + Number(m[1]) * 1000 }
        authErr.value = r.message || "验证码发送失败"
      } }
    async function doResetPassword() {
      authErr.value = ""; authOk.value = ""
      if (!resetIdf.value.trim() || !resetCode.value.trim()) { authErr.value = "请填写手机号/邮箱及验证码"; return }
      if (resetPw.value.length < 8) { authErr.value = "新密码长度至少 8 位"; return }
      const r = await api("/api/c/account/reset-password", "POST", { identifier: resetIdf.value.trim(), code: resetCode.value.trim(), newPassword: resetPw.value }, false)
      if (r.code === 0) { authTab.value = "login"; loginIdf.value = resetIdf.value.trim(); loginPw.value = ""; resetPw.value = ""; resetCode.value = ""; mockHint.value = ""; authOk.value = "密码已重置成功，请使用新密码登录" }
      else authErr.value = r.message || "密码重置失败" }

    function connectSse() {
      try { es = new EventSource("/api/c/sse/activities")
        es.onopen = () => { sseOn.value = true }
        es.addEventListener("activity", (ev) => { if (ev.data === "changed") { if (view.value === "list") loadList(); else if (current.value) loadDetail(current.value.code) } })
        es.onerror = () => { sseOn.value = false }
      } catch (x) { sseOn.value = false } }
    onMounted(async () => {
      document.addEventListener("click", onExtDocClick); document.addEventListener("keydown", onExtDocKey)
      loadSiteInfo(); loadPub(); loadCats(); loadSites(); loadRegForm(); loadVerifyCfg(); loadProfile(); await loadList()
      if (!authDraftRestored) {
        const hm = location.hash.match(/^#(?:activity|act)=([A-Za-z0-9_-]+)/)
        if (hm) { await openDetail({ code: decodeURIComponent(hm[1]) }) }
        else if (location.hash === "#my") { if (token.value) view.value = "myregs"; }
        else if (location.hash === "#myrewards") { openMyRewards() }
      }
      timer = setInterval(() => { nowTick.value = Date.now() }, 1000)
      poll = setInterval(() => { if (view.value === "list") loadList() }, 30000)
      connectSse() })
    onUnmounted(() => { clearInterval(timer); clearInterval(poll); if (es) es.close(); document.removeEventListener("click", onExtDocClick); document.removeEventListener("keydown", onExtDocKey) })
    const myMatchedActs = computed(() => profile.value ? list.value.filter((a) => a.scope_type === "SITE" && siteMatchesOf(a, profile.value)) : [])

    return { view, list, filter, current, formFields, catNodes, selL1, selL2, selL3, l1Cats, l2Cats, l3Cats, activeCatKey,
      formLoading, formState, formError, formVals, editVals, regExtra, vVals, consent, consentOpen, readDone, readPct, consentBox,
      submitting, success, msg, sseOn, qCode, qTail, qResult, editing, token, profile, siteInfo, myRewards, myRewardsLoading, myRewardsMsg, loadMyRewards, openMyRewards, copyRewardTrack, addressRegions, ship, sites, regExtraFields,
      authTab, loginMode, regMode, loginIdf, loginPw, regPhone, regEmail, regPw, regRows, authErr, authBusy, nsSiteId, nsUid, nsGuide,
      elig, memberDocCount, unlockedDocs, docOpenId, docRCode, docTail4, docErr, voucher, vEdit, vCred, vStatus, vNote, vErr, vMsg, vUploading,
      vQueryCode, vQueryTail, myMatchedActs, filtered, cdOf, loadDetail, fmt, fieldControl, voucherFieldControl, openAuth, goAccount, logout,
      doLogin, doLoginByCode, addRegRow, delRegRow, doRegister, siteUidOf, nicknameDraft, profileBusy, nickMsg, nickErr, bindPhoneVal, bindPhonePw, bindEmailVal, bindEmailPw, bindBusy, bindMsg, bindErr, copyUserId, updateNickname, bindContact, addMySite, openDetail, goList, goQuery, unlockMemberDocs, loadVoucherView,
      submitReg, submitVoucher, copyCode, doQuery, startEdit, saveEdit, cancelReg,
      onConsentScroll, openConsentModal, onConsentBoxChange, onPolicyBoxChange, fillStrongPw, agreeConsent, regPw2, agreeUser, agreePrivacy, userRead, privacyRead, consentTopic, policies, catChildren, myRegs, myLoading, myMsg, editMineId, editMineVals, loadMyRegs, goMyRegs, activeRegForCode, toggleEditMine, saveEditMine, cancelMineByUser, verifyCfg, loginCode, regCode, regCodeChannel, resetIdf, resetCode, resetPw, cdKey, cdLeft, mockHint, authOk, sendVerifyCode, doResetPassword, oldPw, chgPw, chgPw2, chgMsg, chgErr, chgBusy, changeMyPassword, fillStrongChgPw, posterOpen, posterBusy, posterErr, posterUrl, posterTip, openPoster, sharePosterNow, downloadPosterNow, copyShareLink, closePoster, extDocOpen, extDocUrl, extDocTitle, extDocPlatform, extDocMode, extDocRead, extDocBusy, extDocErr, extDocEmbedKey, openExtDoc, closeExtDoc, switchExtDoc }
  },
  render() {
    const vm = this
    let main
    if (vm.view === "list") main = renderCList(vm)
    else if (vm.view === "detail" && vm.current) main = renderCDetail(vm)
    else if (vm.view === "my" || vm.view === "myregs") main = renderCMyRegs(vm)
    else if (vm.view === "auth") main = renderCAuth(vm)
    else if (vm.view === "myrewards") main = renderCMyRewards(vm)
    else main = renderCAccount(vm)
    return e("div", {}, renderCHeader(vm), main, renderCFooter(vm), vm.consentOpen ? renderCConsent(vm) : null, vm.posterOpen ? renderPosterModal(vm) : null, vm.extDocOpen ? renderExtDocModal(vm) : null)
  }
}

function siteRowOpts(rows, rowIdx, sites, curVal) {
  return [e("option", { value: "" }, "请选择站点")].concat(sites.map((s) => {
    const taken = rows.some((r, idx) => idx !== rowIdx && String(r.siteId) === String(s.id))
    return e("option", { value: String(s.id), disabled: taken, key: s.id }, s.name + (taken ? "（已选）" : "")) }))
}
function renderCFooter(vm) {
  const si = vm.siteInfo || {}
  const txt = si.footerText || ((si.siteName || "活动中心") + (si.tagline ? " · " + si.tagline : ""))
  return e("footer", { class: "site-footer" }, e("div", { class: "wrap" }, txt)) }
function renderCHeader(vm) {
  return e("header", { class: "topbar" }, e("div", { class: "wrap topbar-in" },
    e("div", { class: "logo", style: "cursor:pointer", onClick: vm.goList }, vm.siteInfo && vm.siteInfo.logoUrl ? e("img", { class: "logo-img", src: vm.siteInfo.logoUrl, alt: "logo" }) : e("div", { class: "logo-dot" }, String((vm.siteInfo && vm.siteInfo.siteName) || "活").trim().slice(0, 1) || "活"), e("span", { class: "logo-name" }, (vm.siteInfo && vm.siteInfo.siteName) || "活动中心"),
      e("span", { class: "live" }, e("i", { class: "dot" + (vm.sseOn ? "" : " poll") }), e("span", { class: "live-txt" }, vm.sseOn ? "实时同步中" : "自动同步"))),
    e("nav", { class: "nav" },
      e("button", { class: vm.view === "list" ? "on" : "", onClick: vm.goList }, e("span", { class: "nav-full" }, "全部活动"), e("span", { class: "nav-mini" }, "活动")),
      e("button", { class: (vm.view === "myregs" || vm.view === "my") ? "on" : "", onClick: vm.goQuery }, e("span", { class: "nav-full" }, "我的报名"), e("span", { class: "nav-mini" }, "报名")),
      e("button", { class: (vm.view === "account" || vm.view === "auth" || vm.view === "myrewards") ? "on nav-user-btn" : "nav-user-btn", onClick: () => vm.token ? vm.goAccount() : vm.openAuth("login") },
        e("span", { class: "nav-full" }, vm.token ? "我的账号" : "登录 / 注册"), e("span", { class: "nav-mini" }, vm.token ? "我的" : "登录")))))
}
function renderCList(vm) {
  const catChip = (label, on, fn, cls) => e("button", { class: (cls || "cat-chip") + (on ? " on" : ""), onClick: fn }, label)
  const kidsRow = (label, kids, sel, onSel, extraCls) => e("div", { class: "subcat-row " + extraCls }, [
    e("span", { class: "subcat-lbl" }, label),
    catChip("全部" + label.replace("分类", "").replace("二级", "二级分类"), sel === "ALL", () => onSel("ALL"), "subcat-chip"),
    kids.map((c) => catChip(c.name, String(sel) === String(c.id), () => onSel(String(c.id)), "subcat-chip")),
  ].flat())
  const blocks = [e("div", { class: "cat-bar l1-bar", "aria-label": "一级活动分类" },
    catChip("全部类型", vm.selL1 === "ALL", () => { vm.selL1 = "ALL"; vm.selL2 = "ALL"; vm.selL3 = "ALL" }),
    vm.l1Cats.map((c) => catChip(c.name, String(vm.selL1) === String(c.id), () => { vm.selL1 = String(c.id); vm.selL2 = "ALL"; vm.selL3 = "ALL" })))]
  if (vm.l2Cats.length) blocks.push(kidsRow("二级分类", vm.l2Cats, vm.selL2, (id) => { vm.selL2 = id; vm.selL3 = "ALL" }, "l2-bar"))
  if (vm.l3Cats.length) blocks.push(kidsRow("三级分类", vm.l3Cats, vm.selL3, (id) => { vm.selL3 = id }, "l3-bar"))
  const cards = vm.filtered.map((a) => {
    const cd = vm.cdOf(a), left = Number(a.quota_left || 0), total = Number(a.quota_total || 100)
    const fullOpen = isQuotaFullOpenAct(a)
    const pct = Math.min(100, Math.max(4, (total - left) * 100 / Math.max(1, total)))
    const cover = a.cover ? e("img", { class: "cover-photo", src: a.cover, alt: a.title }) :
      e("div", { class: "cover" }, e("span", { class: "badge" + (fullOpen || cd.phase === "BEFORE" ? " hot" : "") }, fullOpen ? "名额已满" : (cd.phase === "ENDED" ? "已结束" : (a.regNotStarted ? "报名未开始" : a.regClosed ? "报名截止" : "火热报名"))),
        e("div", { class: "date-chip" }, e("b", {}, a.start_at ? new Date(Number(a.start_at)).getDate() : "--"), e("span", {}, a.start_at ? (new Date(Number(a.start_at)).getMonth() + 1) + "月" : "")))
    return e("article", { class: "card", onClick: () => vm.openDetail(a) }, cover,
      e("div", { class: "cbody" },
        e("div", { style: "display:flex;gap:6px;flex-wrap:wrap;align-items:center" }, e("span", { class: "cat-pill" }, a.category || "其他"),
          fullOpen ? e("span", { class: "full-pill" }, "名额已满 · 活动未结束") : null,
          Number(a.reward_enabled || 0) === 1 ? e("span", { class: "reward-pill" }, "🎁 奖励：" + (a.reward_name || "活动好礼")) : null,
          a.scope_type === "SITE" ? e("span", { class: "site-pill" }, "站点专属: " + (a.site_names || "")) : null,
          a.recurEnabled === 1 ? e("span", { class: "recur-pill" }, "周期活动") : null,
          Number(a.limit_enabled || 0) === 1 ? e("span", { class: "limit-pill" }, "限报 " + a.limit_max + " 次") : null,
          Number(a.member_doc_count || 0) > 0 ? e("span", { class: "doc-mini-pill" }, "含专属资料") : null),
        e("h3", { style: "margin-top:8px" }, a.title), e("p", { class: "csum" }, a.summary || "精彩活动，欢迎报名参加。"),
        a.location ? e("div", { class: "cmeta" }, "📍 " + a.location) : null,
        e("div", { class: "cmeta" }, a.per_cycle_reg === 1 ? ("报名：每期独立截止（" + (a.cur_reg_cutoff ? "当前截止 " + vm.fmt(a.cur_reg_cutoff) : "每期开场前截止") + "）") : ("报名时间 " + (a.reg_start_at ? vm.fmt(a.reg_start_at) : "不限开始") + " 至 " + (a.reg_end_at ? vm.fmt(a.reg_end_at) : "活动结束"))),
        e("div", { class: "cmeta" }, (a.recurEnabled === 1 ? "整场区间 " : "活动时间 ") + vm.fmt(a.start_at) + " 至 " + vm.fmt(a.end_at)),
        e("div", { class: "qbar" }, e("i", { class: left <= 5 ? "low" : "", style: "width:" + pct + "%" })),
        e("div", { class: "qtext" }, e("span", {}, "剩余名额"), e("span", { style: left <= 5 ? "color:#D64F22" : "" }, left <= 0 ? ("0 / " + total + " 席（已满）") : (left + " / " + total + " 席"))),
        fullOpen ? e("div", { class: "card-full-banner" }, "名额已满，活动未结束，等待管理员是否补充名额或提前结束活动") : null,
        e("div", { class: "cfoot" }, e("div", { class: "cd" }, e("small", {}, fullOpen ? "名额已满 · 活动未结束" : cd.label), fullOpen ? e("div", { class: "full-cd-text" }, "待管理员处理") : cd.text, fullOpen ? e("div", { style: "font-size:11px;color:#B45309;margin-top:3px;max-width:240px;line-height:1.35" }, "补充名额、提前结束或到期自动结束") : (cd.sub ? e("div", { style: "font-size:11px;color:#059669;margin-top:3px;max-width:220px;line-height:1.35" }, cd.sub) : null)), e("span", { class: "btn ghost" }, "查看详情")))) })
  blocks.push(e("div", { class: "filters" },
    e("button", { class: "chip" + (vm.filter === "all" ? " on" : ""), onClick: () => vm.filter = "all" }, "全部状态"),
    e("button", { class: "chip" + (vm.filter === "open" ? " on" : ""), onClick: () => vm.filter = "open" }, "进行中 / 未开始"),
    e("button", { class: "chip" + (vm.filter === "ended" ? " on" : ""), onClick: () => vm.filter = "ended" }, "已结束")))
  blocks.push(vm.filtered.length ? e("div", { class: "grid" }, cards) : e("div", { class: "empty" }, "该分类下暂无符合条件的活动"))
  return e("main", { class: "wrap" }, e("section", { class: "hero" }, e("h1", {}, (vm.siteInfo && vm.siteInfo.tagline) || "发现值得参与的活动"), e("p", {}, "实时发布 · 分类清晰 · 国密加密报名")), blocks)
}

function renderMemberDocs(vm) {
  if (!(vm.memberDocCount > 0)) return null
  let body
  if (vm.unlockedDocs) {
    body = e("div", { class: "mdoc-list" }, [
      e("div", { class: "ok-mini", style: "margin-bottom:10px" }, "✓ 已识别您的报名记录，自动解锁 " + vm.unlockedDocs.length + " 篇专属资料"),
      vm.unlockedDocs.map((d) => e("div", { class: "mdoc-item", key: d.id }, [
        e("button", { class: "mdoc-title-btn", onClick: () => vm.docOpenId = (vm.docOpenId === String(d.id) ? "" : String(d.id)) },
          [d.categoryName ? e("span", { class: "mdoc-cat-tag" }, d.categoryName) : null, ((vm.docOpenId === String(d.id) ? "▾ " : "▸ ") + d.title)]),
        vm.docOpenId === String(d.id) || vm.unlockedDocs.length === 1 ? e("div", { class: "rich-body mdoc-body", innerHTML: DOMPurify.sanitize(d.contentHtml) }) : null,
      ])),
    ])
  } else if (!vm.token) {
    body = e("div", { class: "mdoc-lock-box" }, [
      e("p", { class: "mdoc-tip" }, "🔒 本活动有 " + vm.memberDocCount + " 篇报名专属资料。登录账号报名后将自动为您解锁，无需记取回码。"),
      e("button", { class: "btn ghost mdoc-login-btn", onClick: () => vm.openAuth("login", vm.current.code) }, "登录 / 注册后查看"),
    ])
  } else if (vm.activeRegForCode(vm.current.code)) {
    body = e("div", {}, [e("p", { class: "mdoc-tip" }, "正在加载您的专属资料…")])
  } else {
    body = e("div", { class: "mdoc-lock-box" }, [
      e("p", { class: "mdoc-tip" }, "🔒 报名后可自动解锁 " + vm.memberDocCount + " 篇专属资料（与您的登录账号绑定，无需取回码）。您当前报名可点击下方报名表单提交。"),
    ])
  }
  return e("div", { class: "panel member-docs" }, e("h2", {}, "报名专属资料"), body)
}

function renderVoucherPanel(vm) {
  if (!vm.voucher || !vm.voucher.enabled) return null
  const stLabel = { NONE: "未提交", PENDING: "待审核", APPROVED: "已通过", REJECTED: "已驳回" }[vm.vStatus] || vm.vStatus
  const myReg = vm.activeRegForCode(vm.current.code)
  let body
  if (!vm.token || !myReg) {
    body = e("p", { style: "font-size:13.5px;color:#5A5F6B;margin:0;line-height:1.7" },
      !vm.token ? "登录并报名本活动后，可直接在此提交活动凭证（文字、图片、视频），无需输入取回码。" : "请先完成下方活动报名，报名后此处将直接开放凭证上传入口。")
  } else {
    const needApBlock = !!vm.voucher.needApproved && (!myReg || myReg.status !== "APPROVED")
    const winBlock = vm.voucher.windowOpen === false
    const hasVoucher = vm.vStatus !== "NONE"
    const reEditAllowed = !!(vm.vEdit && vm.vEdit.canEdit)
    const editBlock = hasVoucher && vm.vStatus !== "REJECTED" && !reEditAllowed
    const approvedLocked = vm.vStatus === "APPROVED" && !reEditAllowed
    const blocked = needApBlock || winBlock || editBlock || approvedLocked
    const kids = [
      e("div", { style: "margin-bottom:12px;display:flex;align-items:center;gap:10px;flex-wrap:wrap" }, [
        e("span", { class: "status-pill" }, "凭证状态：" + stLabel),
        vm.vStatus === "APPROVED" ? e("span", { class: "ok-mini" }, "✓ 已审核通过") : null,
      ]),
      e("p", { style: "font-size:12.5px;color:#5A5F6B;background:#F8FAFF;padding:9px 11px;border-radius:8px;margin:0 0 10px;line-height:1.6" }, vm.voucher.windowHint || "报名成功后即可提交活动凭证。"),
      vm.vEdit && vm.vEdit.editHint && hasVoucher ? e("p", { class: "v-edit-hint", style: "font-size:12.5px;color:#1E40AF;background:#EEF4FF;padding:9px 11px;border-radius:8px;margin:0 0 10px;line-height:1.6" }, vm.vEdit.editHint) : null,
      needApBlock && vm.vStatus !== "APPROVED" ? e("div", { class: "retry-box", style: "margin-bottom:10px" }, "当前报名状态为「" + (myReg.status === "PENDING" ? "待审核" : myReg.status) + "」，需报名审核通过后才能提交凭证，请稍候或联系管理员。") : null,
      vm.vStatus === "REJECTED" ? e("div", { class: "retry-box", style: "margin-bottom:12px" }, "驳回原因：" + (vm.vNote || "材料不符合要求") + "（请修改后重新提交）") : null,
      !blocked ? vm.voucher.fields.map((f) => e("div", { class: "fitem", key: f.key }, [
        e("label", {}, f.label, f.required ? e("span", { class: "req" }, "*") : null), vm.voucherFieldControl(f),
        f.type === "site_uid" ? e("div", { class: "site-uid-hint", style: "font-size:12px;color:" + (vm.siteUidOf(vm.profile, f.siteId) ? "#15803D" : "#B45309") + ";margin-top:5px;line-height:1.6" }, vm.siteUidOf(vm.profile, f.siteId) ? ("✓ 已自动带入您账号绑定的「" + (f.siteName || "对应站点") + "」用户ID（" + vm.siteUidOf(vm.profile, f.siteId) + "），如有误可直接修改") : ("未在账号中找到已绑定的「" + (f.siteName || "对应站点") + "」用户ID，请手动填写（可到个人中心绑定该站点）")) : null,
      ])) : (vm.vStatus === "APPROVED" && approvedLocked ? e("p", { style: "color:#16A34A" }, "凭证已审核通过并锁定。") : null),
      vm.vErr ? e("div", { class: "err", style: "margin-bottom:10px" }, vm.vErr) : null,
      vm.vMsg ? e("div", { class: "ok-mini", style: "margin-bottom:10px" }, "✓ " + vm.vMsg) : null,
      !blocked ? e("button", { class: "btn v-submit-btn", style: "width:100%;padding:12px", onClick: vm.submitVoucher }, vm.vStatus === "NONE" ? "提交活动凭证" : "保存修改并重新提交审核") : null,
    ]
    body = e("div", { class: "v-body" }, kids)
  }
  return e("div", { class: "panel voucher-panel" }, e("h2", {}, "活动凭证"), body)
}

function renderCDetail(vm) {
  const c = vm.current, cd = vm.cdOf(c)
  if (!c || !c.title) return e("main", { class: "detail" }, [
    e("button", { class: "back", onClick: vm.goList }, "← 返回活动列表"),
    e("div", { class: "panel empty" }, e("h2", { style: "margin-top:0" }, "活动不存在或已下架"), e("p", { style: "color:#5A5F6B;font-size:14px;margin:0 0 14px" }, vm.msg || "该活动可能已结束、已下架，或链接有误。"), e("button", { class: "btn", onClick: vm.goList }, "查看全部活动")),
  ])
  const banner = c.cover ? e("img", { class: "banner-img", src: c.cover, alt: c.title }) : e("div", { class: "banner-ph" }, e("span", { class: "badge" }, "官方活动"))
  const richPanel = e("div", { class: "panel" }, e("h2", {}, "活动详情介绍"),
    c.content ? e("div", { class: "rich-body", innerHTML: DOMPurify.sanitize(c.content) }) : e("p", { class: "rich-body", style: "color:#5A5F6B" }, c.summary || "主办方暂未填写更多图文介绍。"))
  const isSite = c.scope_type === "SITE"
  const myAct = vm.activeRegForCode(c.code)
  const fullOpen = isQuotaFullOpenAct(c), qTotal = Number(c.quota_total || 0), qLeft = Math.max(0, Number(c.quota_left || 0)), qUsed = Math.max(0, qTotal - qLeft)
  const fullBanner = fullOpen ? e("div", { class: "panel quota-full-banner" }, [
    e("div", { class: "qfb-title" }, "名额已满 · 活动未结束"),
    e("p", { class: "qfb-desc" }, "名额已满，活动未结束，等待管理员是否补充名额或提前结束活动"),
    e("div", { class: "qfb-meta" }, "当前名额 " + qUsed + " / " + qTotal + "（剩余 0 席）" + (c.end_at ? " · 原定结束：" + vm.fmt(c.end_at) : "") + " · 管理员补充名额后本页将实时恢复报名"),
  ]) : null
  const needShip = Number(c.reward_enabled || 0) === 1 && c.reward_type === "PHYSICAL"
  const rewardBanner = Number(c.reward_enabled || 0) === 1 ? e("div", { class: "panel reward-detail-banner" }, [
    e("div", { class: "rdb-text" }, [
      e("div", { class: "rdb-title" }, "🎁 活动奖励：" + (c.reward_name || "惊喜好礼")),
      e("div", { class: "rdb-desc" }, (c.reward_type === "PHYSICAL" ? "实物奖励 · 报名时需填写收件人、电话与省市区详细地址（邮编自动匹配）" : "虚拟奖励 · 发放后可在「我的奖励」中查看奖励内容") + " · 符合发放条件即可获得"),
    ]),
    e("button", { class: "btn sm line reward-mine-link", onClick: vm.openMyRewards }, "我的奖励 →"),
  ]) : null
  const siteIneligible = isSite && (!vm.token || (vm.elig && !vm.elig.matched))
  let siteBanner = null
  if (isSite) {
    const names = (vm.elig && vm.elig.siteNames || (c.site_names ? c.site_names.split("、") : [])).join("、")
    if (!vm.token) siteBanner = e("div", { class: "site-banner warn" }, [e("span", {}, "站点专属活动：限「" + names + "」用户报名。")])
    else if (vm.elig && vm.elig.matched) siteBanner = e("div", { class: "site-banner ok" }, "✓ 站点匹配成功：您的账号绑定站点符合本活动要求")
    else siteBanner = e("div", { class: "site-banner warn" }, [
      e("span", {}, "✗ 站点不一致：本活动仅限「" + names + "」用户参与。请先绑定对应站点账号后再报名。"),
      e("button", { class: "btn sm site-bind-btn", onClick: vm.goAccount }, "去绑定站点"),
    ])
  }

  let bodyPanel
  if (vm.success) {
    bodyPanel = e("div", { class: "panel tokcard" }, [
      e("h2", {}, "🎉 报名提交成功"),
      e("p", { style: "color:#5A5F6B;font-size:14px;line-height:1.8" }, "本次报名已与您的账号绑定，无需记取回码。您可随时在右上角「我的报名」查看、修改或取消本次报名；专属资料与凭证已为您自动解锁。"),
      e("div", { style: "display:flex;gap:12px;justify-content:center;flex-wrap:wrap;margin-top:14px" }, [
        e("button", { class: "btn go-myregs-btn", onClick: vm.goMyRegs }, "查看我的报名"),
      ]),
    ])
  } else if (myAct) {
    const stTxt = C_REG_ST[myAct.status] || myAct.status
    const kids = [
      e("h2", {}, "我的报名状态"),
      e("div", { style: "margin-bottom:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap" }, [
        e("span", { class: "status-pill" }, "状态：" + stTxt),
        e("span", { style: "font-size:13px;color:#6B7280" }, "提交于 " + vm.fmt(myAct.createdAt)),
      ]),
    ]
    Object.keys(myAct.answers || {}).forEach((k) => kids.push(e("div", { class: "kv" }, [e("span", {}, (myAct.fieldLabels && myAct.fieldLabels[k]) || k), e("b", {}, myAct.answers[k])])))
    if (vm.editMineId === String(myAct.id)) {
      kids.push(e("div", { style: "margin-top:14px;background:#F8FAFF;padding:12px;border-radius:10px" }, [
        e("div", { style: "font-size:13px;color:#5A5F6B;margin-bottom:8px" }, "修改报名信息（手机号不可更改；留空的字段保持原值）："),
        (myAct.editableFields || []).map((f) => e("div", { class: "fitem", key: f.key }, [e("label", {}, f.label), vm.fieldControl(f, vm.editMineVals)])),
        e("div", { style: "display:flex;gap:10px" }, [
          e("button", { class: "btn save-mine-btn", onClick: () => vm.saveEditMine(myAct) }, "保存修改"),
          e("button", { class: "btn line", onClick: () => vm.toggleEditMine(myAct) }, "收起"),
        ]),
      ]))
    }
    kids.push(e("div", { style: "margin-top:16px;display:flex;gap:10px;flex-wrap:wrap" }, [
      myAct.status !== "CANCELLED" ? e("button", { class: "btn ghost edit-mine-btn", disabled: myAct.canEdit === false, style: myAct.canEdit === false ? "opacity:.45;cursor:not-allowed" : "", onClick: () => vm.toggleEditMine(myAct) }, vm.editMineId === String(myAct.id) ? "收起修改" : "修改报名信息") : null,
      myAct.status !== "CANCELLED" ? e("button", { class: "btn line", style: "color:#DC2626", onClick: () => vm.cancelMineByUser(myAct) }, "取消报名") : null,
      e("button", { class: "btn line", onClick: vm.goMyRegs }, "去「我的报名」"),
    ]))
    kids.push(e("div", { class: "my-edit-hint", style: "margin-top:10px;font-size:12.5px;color:" + (myAct.canEdit === false ? "#DC2626" : "#6B7280") }, myAct.canEdit === false ? (myAct.editReason || "当前不可修改报名信息") : ("修改后需管理员再次审核" + (myAct.editRemaining != null ? " · 还可修改 " + myAct.editRemaining + " 次" : ""))))
    if (vm.myMsg) kids.push(e("div", { class: "auth-ok", style: "margin-top:10px" }, vm.myMsg))
    bodyPanel = e("div", { class: "panel mine-reg-panel" }, kids)
  } else if (fullOpen) {
    bodyPanel = e("div", { class: "panel quota-full-panel" }, [
      e("h2", {}, "名额已满 · 暂不可报名"),
      e("div", { class: "full-notice-box" }, "名额已满，活动未结束，等待管理员是否补充名额或提前结束活动"),
      e("p", { style: "font-size:13.5px;color:#5A5F6B;line-height:1.8;margin:8px 0 0" }, "管理员可补充名额、提前结束活动，或暂不处理等原定结束时间自动结束。当前不展示报名表单；若管理员后续补充名额，本页会通过实时同步自动刷新恢复报名，也可点击下方刷新。"),
      e("div", { style: "display:flex;gap:10px;flex-wrap:wrap;margin-top:14px" }, [
        e("button", { class: "btn line refresh-quota-btn", onClick: () => vm.loadDetail(c.code) }, "刷新名额状态"),
        e("button", { class: "btn ghost", onClick: vm.goList }, "返回活动列表"),
      ]),
    ])
  } else if (!vm.token) {
    bodyPanel = e("div", { class: "panel login-gate-panel" }, [
      e("h2", {}, "立即报名"),
      siteBanner,
      (c.regClosed || c.regNotStarted) ? e("p", { style: "font-size:14px;color:#B45309;background:#FFFBEB;padding:10px 12px;border-radius:8px;margin:6px 0 12px" }, c.regNotStarted ? ("报名尚未开始（开始时间：" + (c.reg_start_at ? vm.fmt(c.reg_start_at) : "待定") + "），可先登录关注") : "本活动报名已截止") : null,
      e("p", { style: "font-size:14.5px;color:#374151;line-height:1.8;margin:6px 0 16px" }, "报名活动需先登录 / 注册账号。登录后您的报名记录、专属资料与凭证全部与账号绑定，随时可查可改，无需记取回码。"),
      e("div", { style: "display:flex;gap:12px;flex-wrap:wrap" }, [
        e("button", { class: "btn reg-gate-login", style: "flex:1;padding:13px", onClick: () => vm.openAuth("login", c.code) }, "登录后报名"),
        e("button", { class: "btn ghost reg-gate-reg", style: "flex:1;padding:13px", onClick: () => vm.openAuth("register", c.code) }, "注册新账号"),
      ]),
    ])
  } else {
    let formBody
    if (vm.formLoading) formBody = e("p", { style: "color:#8A90A0" }, "正在加载报名表单…")
    else if (vm.formState === "closed") formBody = e("div", { class: "form-closed" }, "🔒 " + (vm.formError || "该活动暂未开放报名表单"))
    else if (vm.formState === "error") formBody = e("div", { class: "retry-box" }, [e("span", {}, vm.formError), e("button", { class: "btn sm ghost", onClick: () => location.reload() }, "重新加载")])
    else formBody = vm.formFields.map((f) => e("div", { class: "fitem", key: f.key }, [
      e("label", {}, f.label, f.required ? e("span", { class: "req" }, "*") : null, ((f.sensitiveLevel && f.sensitiveLevel !== "GENERAL") || f.type === "phone") ? e("span", { class: "lock" }, "🔒 加密保护") : null),
      vm.fieldControl(f, vm.formVals),
        f.type === "phone" && vm.profile && vm.profile.phoneSelf ? e("div", { class: "phone-prefill-hint", style: "font-size:12px;color:#15803D;margin-top:5px" }, "✓ 已自动填入您账号绑定的手机号，如本次联系号码不同可修改") : null,
        f.type === "site_uid" ? e("div", { class: "site-uid-hint", style: "font-size:12px;color:" + (vm.siteUidOf(vm.profile, f.siteId) ? "#15803D" : "#B45309") + ";margin-top:5px;line-height:1.6" }, vm.siteUidOf(vm.profile, f.siteId) ? ("✓ 已自动带入您账号绑定的「" + (f.siteName || "对应站点") + "」用户ID（" + vm.siteUidOf(vm.profile, f.siteId) + "），如有误可直接修改") : ("未在账号中找到已绑定的「" + (f.siteName || "对应站点") + "」用户ID，请手动填写（可到个人中心绑定该站点）")) : null,
    ]))
    const regClosedNow = !!c.regClosed, regNotStartedNow = !!c.regNotStarted
    const provs = vm.addressRegions || []
    const pItem = provs.find((p) => p[0] === vm.ship.province)
    const cityList = pItem ? (pItem[1] || []) : []
    const cItem = cityList.find((c2) => c2[0] === vm.ship.city)
    const distList = cItem ? (cItem[1] || []) : []
    const optArr = (list, cur, placeholder) => [e("option", { value: "", key: "e_" + placeholder }, placeholder)].concat(list.map((item) => e("option", { value: String(item[0]), key: String(item[0]) }, String(item[0]))))
    const shipWidget = needShip ? e("div", { class: "ship-block" }, [
      e("h3", { style: "margin:14px 0 6px;font-size:15.5px" }, "收件信息（实物奖励必填）"),
      e("p", { style: "font-size:12px;color:#6B7280;margin:0 0 10px;line-height:1.65" }, "用于实物奖励邮寄，敏感字段国密加密存储；邮编根据所选区县自动匹配，如有出入可手动修改。"),
      e("div", { class: "fitem" }, [e("label", {}, "收件人姓名 *"), e("input", { class: "inp ship-receiver", value: vm.ship.receiver, onInput: (ev) => vm.ship.receiver = ev.target.value, placeholder: "请输入收件人姓名" })]),
      e("div", { class: "fitem" }, [e("label", {}, "收件电话 *"), e("input", { class: "inp ship-phone", type: "tel", value: vm.ship.phone, onInput: (ev) => vm.ship.phone = ev.target.value, placeholder: "11 位收件手机号" })]),
      e("div", { class: "fitem" }, [
        e("label", {}, "省 / 市 / 区县 *"),
        e("div", { class: "ship-3cols", style: "display:grid;grid-template-columns:1fr 1fr 1fr;gap:8px" }, [
          e("select", { class: "inp ship-province", value: vm.ship.province, onChange: (ev) => { vm.ship.province = ev.target.value; vm.ship.city = ""; vm.ship.district = ""; vm.ship.postalCode = "" } }, optArr(provs, vm.ship.province, "省/直辖市")),
          e("select", { class: "inp ship-city", value: vm.ship.city, disabled: !vm.ship.province, onChange: (ev) => { vm.ship.city = ev.target.value; vm.ship.district = ""; vm.ship.postalCode = "" } }, optArr(cityList, vm.ship.city, "市")),
          e("select", { class: "inp ship-district", value: vm.ship.district, disabled: !vm.ship.city, onChange: (ev) => { const dn = ev.target.value; vm.ship.district = dn; const hit = distList.find((d) => d[0] === dn); vm.ship.postalCode = hit ? String(hit[1]) : "" } }, optArr(distList, vm.ship.district, "区/县")),
        ]),
      ]),
      e("div", { class: "fitem" }, [e("label", {}, "详细地址 *（街道、门牌号等）"), e("input", { class: "inp ship-detail", value: vm.ship.detail, onInput: (ev) => vm.ship.detail = ev.target.value, placeholder: "如：XX 街道 XX 路 XX 号 XX 室" })]),
      e("div", { class: "fitem" }, [e("label", {}, "邮政编码 *（已按区县自动匹配，可修改）"), e("input", { class: "inp ship-postal", maxlength: 6, value: vm.ship.postalCode, onInput: (ev) => vm.ship.postalCode = ev.target.value.replace(/\D/g, ""), placeholder: "6 位邮编" })]),
    ]) : null
    const canSubmit = !fullOpen && vm.formFields.length > 0 && vm.formState === "ok" && !siteIneligible && !regClosedNow && !regNotStartedNow
    const regWinNotice = (regClosedNow || regNotStartedNow) ? e("div", { class: "retry-box", style: "margin-bottom:12px" }, regNotStartedNow ? ("报名尚未开始，报名开始时间为 " + (c.reg_start_at ? vm.fmt(c.reg_start_at) : "待定")) : "报名已截止（截止时间 " + (c.reg_end_at ? vm.fmt(c.reg_end_at) : "—") + "）") : e("div", { style: "font-size:12.5px;color:#059669;background:#ECFDF5;border-radius:8px;padding:8px 10px;margin-bottom:10px" }, "报名开放中（距报名截止可在上方倒计时查看），报名成功后即可按规则提交凭证")
    const kids = [e("h2", {}, "立即报名"), siteBanner, regWinNotice, canSubmit ? formBody : null, canSubmit && needShip ? shipWidget : null]
    if (canSubmit) {
      kids.push(e("div", { class: "consent-box" },
        e("div", { class: "consent-row" }, [
          e("input", { type: "checkbox", class: "consent-cb", checked: vm.consent, onChange: vm.onConsentBoxChange }),
          e("div", { class: "consent-txt" }, ["我已阅读并单独同意 ", e("button", { type: "button", class: "notice-link", onClick: vm.openConsentModal }, "《个人信息收集与报名注意事项》"), e("div", { class: "consent-hint" + (vm.consent ? " done" : "") }, vm.consent ? "✓ 已阅读同意" : "点击查看全文并阅读至底部")]),
        ])))
    }
    if (vm.msg) kids.push(e("div", { class: "err", style: "margin-bottom:12px" }, vm.msg))
    if (canSubmit) kids.push(e("button", { class: "btn submit-reg-btn", style: "width:100%;padding:14px;font-size:16px", disabled: vm.submitting || regClosedNow || regNotStartedNow, onClick: vm.submitReg }, vm.submitting ? "加密提交中…" : "确认提交报名"))
    bodyPanel = e("div", { class: "panel reg-panel" }, kids)
  }

  const metaDiv = e("div", { class: "meta-grid" }, [
    e("div", { class: "meta-item" }, ["报名开始", e("b", {}, c.reg_start_at ? vm.fmt(c.reg_start_at) : "不限（开放中）")]),
    e("div", { class: "meta-item" }, [c.per_cycle_reg === 1 ? "本期报名截止" : "报名截止", e("b", {}, c.per_cycle_reg === 1 ? (c.cur_reg_cutoff ? vm.fmt(c.cur_reg_cutoff) + "（每期开场前）" : "每期开场前") : (c.reg_end_at ? vm.fmt(c.reg_end_at) : "活动结束前"))]),
    e("div", { class: "meta-item" }, [c.recurEnabled === 1 ? "整场活动区间" : "正式活动开始", e("b", {}, vm.fmt(c.start_at))]),
    e("div", { class: "meta-item" }, [c.recurEnabled === 1 ? "第 " + (c.cycle_no || 1) + " 期时段" : "正式活动结束", e("b", {}, c.recurEnabled === 1 ? (vm.fmt(c.cur_session_start) + " ~ " + vm.fmt(c.cur_session_end)) : vm.fmt(c.end_at))]),
  ])
  const infoChips = (c.recurEnabled === 1 || Number(c.limit_enabled || 0) === 1) ? e("div", { class: "limit-hint", style: "margin-top:12px;font-size:13px;color:#1E40AF;background:#F0F5FF;border-radius:10px;padding:10px 12px" },
    [c.recurEnabled === 1 ? "周期活动（" + (c.periodLabel || "按固定周期重复") + "，共最多 " + (c.total_cycles || 1) + " 期" + (c.per_cycle_reg === 1 ? " · 每期独立报名截止" : " · 统一报名窗口") + "）" : null, Number(c.limit_enabled || 0) === 1 ? " ｜ 参与次数限制：" + (c.recurEnabled === 1 && c.limit_scope !== "TOTAL" ? "每场" : "累计") + "最多参与 " + c.limit_max + " 次" : null]) : null
  const dhero = e("div", { class: "dhero" }, [
    e("div", {}, [
      e("span", { class: "cat-pill" }, c.category || "其他"),
      isSite ? e("span", { class: "site-pill", style: "margin-left:6px" }, "站点专属活动") : e("span", { class: "tag-plain-pill", style: "margin-left:6px" }, "无站点公开活动"),
    ]),
    e("div", { style: "display:flex;justify-content:space-between;align-items:flex-start;gap:10px" }, [e("h1", { style: "margin-top:10px;flex:1" }, c.title), e("button", { class: "btn sm line share-poster-btn", style: "flex-shrink:0;margin-top:10px", onClick: vm.openPoster }, "分享海报 ↗")]), e("p", {}, c.summary || ""),
    c.location ? e("div", { class: "loc-tag" }, "📍 " + c.location) : null,
    e("div", { class: "cd-hero", style: "margin-top:20px" }, [
      e("div", {}, [e("div", { class: "cd-label" }, cd.label), e("div", { class: "cd-big" + (cd.warm ? " warm" : "") }, cd.text)]),
      e("div", { style: "text-align:right;font-size:13px;color:#5A5F6B" }, [
        e("div", {}, ["剩余名额 ", e("b", { style: "font-size:22px;color:#1A1B1E" }, c.quota_left), " 席"]),
        e("div", {}, fullOpen ? "名额已满 · 活动未结束" : (c.regClosed ? "报名已截止" : "报名进行中")),
      ]),
    ]),
    metaDiv, infoChips,
  ])
  return e("main", { class: "detail" }, [
    e("button", { class: "back", onClick: vm.goList }, "← 返回活动列表"), banner, dhero, rewardBanner, fullBanner, richPanel, renderMemberDocs(vm), renderVoucherPanel(vm), bodyPanel,
  ])
}

function renderCMyRewards(vm) {
  const list = vm.myRewards || []
  const head = e("div", { class: "panel" }, [
    e("h2", { style: "margin-top:0" }, "🎁 我的奖励（" + list.length + "）"),
    e("p", { style: "font-size:12.5px;color:#6B7280;margin:0;line-height:1.7" }, "展示您获得的虚拟奖励内容与实物奖励快递单号；有绑定邮箱的用户同时会收到邮件通知。在这里可查看您的专属兑换码与物流进度。"),
    vm.myRewardsLoading ? e("p", { style: "color:#6B7280;margin:10px 0 0" }, "正在加载奖励…") : null,
    vm.myRewardsMsg ? e("div", { class: "auth-ok", style: "margin-top:10px" }, "✓ " + vm.myRewardsMsg) : null,
    !list.length && !vm.myRewardsLoading ? e("p", { style: "color:#8A90A0;text-align:center;padding:24px 0;margin:0" }, "您还没有获得奖励，参与带有「🎁 奖励」标识的活动并符合条件后，奖励会出现在这里。") : null,
  ])
  const cards = list.map((r) => {
    const st = r.status === "SHIPPED" ? "已发货" : (r.status === "PENDING_SHIP" ? "待发货" : "已发放")
    const kids = [
      e("div", { style: "display:flex;justify-content:space-between;align-items:flex-start;gap:8px;flex-wrap:wrap;margin-bottom:10px" }, [
        e("div", {}, [e("div", { style: "font-size:16px;font-weight:700;color:#111827" }, "🎁 " + (r.rewardName || "奖励")), e("div", { style: "font-size:12.5px;color:#6B7280;margin-top:4px" }, "来源活动：" + (r.activityTitle || ""))]),
        e("div", { style: "display:flex;gap:6px;align-items:center;flex-wrap:wrap" }, [e("span", { class: "reward-type-tag" }, r.rewardType === "PHYSICAL" ? "实物奖励" : "虚拟奖励"), e("span", { class: "status-pill" }, st)]),
      ]),
    ]
    if (r.rewardType === "PHYSICAL") {
      kids.push(e("div", { class: "my-track-box" }, r.trackingNo ? [e("span", {}, "快递单号："), e("b", { class: "mono reward-track-no" }, r.trackingNo), e("button", { class: "btn sm line copy-track-btn", style: "margin-left:8px", onClick: () => vm.copyRewardTrack(r.trackingNo) }, "复制")] : "快递单号：待管理员发货（发货后此处自动显示单号）"))
      if (r.shippedAt) kids.push(e("div", { style: "font-size:12px;color:#6B7280;margin-top:6px" }, "发货时间：" + new Date(r.shippedAt).toLocaleString()))
    } else {
      kids.push(e("div", { class: "my-virtual-body rich-body", innerHTML: DOMPurify.sanitize(r.contentHtml || "<p>请查看奖励说明</p>") }))
    }
    kids.push(e("div", { style: "margin-top:12px;display:flex;gap:8px;flex-wrap:wrap" }, [
      r.activityCode ? e("button", { class: "btn sm line", onClick: () => vm.openDetail({ code: r.activityCode }) }, "查看活动详情") : null,
    ]))
    return e("div", { class: "panel my-reward-card", key: "mr_" + r.id }, kids)
  })
  return e("main", { class: "detail my-rewards-page", style: "max-width:880px" }, [
    e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:12px;flex-wrap:wrap" }, [
      e("button", { class: "back", style: "margin:0", onClick: vm.goAccount }, "← 返回个人中心"),
      e("button", { class: "btn sm line", onClick: vm.loadMyRewards }, "刷新奖励"),
    ]),
    head,
    ...cards,
  ]) }

function renderCMyRegs(vm) {
  const kids = [
    e("div", { class: "panel" }, [
      e("div", { class: "panel-h", style: "display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px" }, [
        e("h2", { style: "margin:0" }, "我的报名"),
        e("button", { class: "btn sm line", onClick: vm.loadMyRegs }, "刷新"),
      ]),
      e("p", { style: "font-size:13px;color:#5A5F6B;margin:4px 0 0" }, "以下报名均已与您的登录账号绑定，无需取回码即可查询、修改或取消。"),
      vm.myMsg ? e("div", { class: "auth-ok", style: "margin-top:10px" }, vm.myMsg) : null,
    ]),
  ]
  if (vm.myLoading) kids.push(e("div", { class: "panel", style: "color:#8A90A0" }, "正在加载您的报名记录…"))
  else if (!vm.myRegs.length) {
    kids.push(e("div", { class: "panel", style: "text-align:center;padding:36px 20px" }, [
      e("p", { style: "color:#6B7280;margin:0 0 16px" }, "您还没有报名记录"),
      e("button", { class: "btn", onClick: vm.goList }, "去首页看看活动"),
    ]))
  } else {
    vm.myRegs.forEach((r) => {
      const stTxt = C_REG_ST[r.status] || r.status
      const cardKids = [
        e("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:8px" }, [
          e("h3", { style: "margin:0;font-size:16px" }, r.title),
          e("span", { class: "status-pill" }, stTxt),
        ]),
        e("div", { style: "font-size:12.5px;color:#6B7280;margin-bottom:10px" }, "报名时间：" + (r.createdAt ? vm.fmt(new Date(r.createdAt).getTime()) : "—")),
      ]
      Object.keys(r.answers || {}).forEach((k) => cardKids.push(e("div", { class: "kv" }, [e("span", {}, (r.fieldLabels && r.fieldLabels[k]) || k), e("b", {}, r.answers[k])])))
      if (vm.editMineId === String(r.id)) {
        cardKids.push(e("div", { style: "margin-top:12px;background:#F8FAFF;padding:12px;border-radius:10px" }, [
          (r.editableFields || []).map((f) => e("div", { class: "fitem", key: f.key }, [e("label", {}, f.label + "（留空保持不变）"), vm.fieldControl(f, vm.editMineVals)])),
          e("div", { style: "display:flex;gap:10px;margin-top:10px" }, [
            e("button", { class: "btn save-mine-btn", onClick: () => vm.saveEditMine(r) }, "保存修改"),
            e("button", { class: "btn line", onClick: () => vm.toggleEditMine(r) }, "取消编辑"),
          ]),
        ]))
      }
      cardKids.push(e("div", { style: "margin-top:14px;display:flex;gap:10px;flex-wrap:wrap" }, [
        e("button", { class: "btn sm ghost", onClick: () => vm.openDetail({ code: r.code }) }, "查看详情 / 专属资料"),
        r.status !== "CANCELLED" ? e("button", { class: "btn sm line edit-mine-btn", disabled: r.canEdit === false, style: r.canEdit === false ? "opacity:.45;cursor:not-allowed" : "", onClick: () => vm.toggleEditMine(r) }, "修改信息") : null,
        r.status !== "CANCELLED" ? e("button", { class: "btn sm line", style: "color:#DC2626", onClick: () => vm.cancelMineByUser(r) }, "取消报名") : null,
      ]))
      if (r.status !== "CANCELLED") cardKids.push(e("div", { class: "my-edit-hint", style: "margin-top:8px;font-size:12.5px;color:" + (r.canEdit === false ? "#DC2626" : "#6B7280") }, r.canEdit === false ? (r.editReason || "当前不可修改报名信息") : ("修改后需管理员再次审核" + (r.editRemaining != null ? " · 还可修改 " + r.editRemaining + " 次" : ""))))
      kids.push(e("div", { class: "panel my-reg-card", key: r.id }, cardKids))
    })
  }
  return e("main", { class: "detail", style: "max-width:760px" }, kids)
}

function renderCMyOldRemoved(vm) { return null }
function renderCMyUnused(vm) {
  const qr = vm.qResult, labels = (qr && qr.fieldLabels) || {}
  return e("main", { class: "detail", style: "max-width:680px" }, e("h1", { style: "font-size:26px" }, "报名查询 / 修改"),
    e("div", { class: "panel" },
      e("p", { style: "color:#5A5F6B;font-size:14px;margin-top:0" }, "输入报名成功时的取回码，以及预留手机号后 4 位进行核验。"),
      e("div", { class: "fitem" }, e("label", {}, "报名取回码"), e("input", { type: "text", value: vm.qCode, onInput: (ev) => vm.qCode = ev.target.value, placeholder: "输入 10 位取回码" })),
      e("div", { class: "fitem" }, e("label", {}, "手机号后 4 位"), e("input", { type: "tel", value: vm.qTail, maxlength: 4, onInput: (ev) => vm.qTail = ev.target.value, placeholder: "4 位数字" })),
      e("button", { class: "btn", onClick: vm.doQuery }, "查询我的报名"),
      vm.msg ? e("div", { class: "err", style: "margin-top:12px" }, vm.msg) : null),
    qr ? e("div", { class: "panel" }, e("h2", {}, qr.title), e("span", { class: "status-pill", style: "margin-left:10px" }, qr.status),
      Object.keys(qr.answers || {}).map((k) => e("div", { class: "kv", key: k }, e("span", {}, labels[k] || k), e("b", {}, qr.answers[k]))),
      !vm.editing ? e("div", { style: "margin-top:20px;display:flex;gap:12px;flex-wrap:wrap" },
        e("button", { class: "btn ghost", onClick: vm.startEdit }, "修改报名信息"),
        qr.status !== "CANCELLED" ? e("button", { class: "btn line", style: "color:#DC2626", onClick: vm.cancelReg }, "取消报名") : null,
        qr.code ? e("button", { class: "btn line", onClick: () => vm.openDetail({ code: qr.code }) }, "进活动看专属资料/凭证") : null) :
        e("div", {}, e("h3", { style: "font-size:15px;margin:22px 0 12px;color:#5A5F6B" }, "修改非手机号字段（留空保持原值）"),
          (qr.editableFields || []).map((f) => e("div", { class: "fitem", key: f.key }, e("label", {}, f.label), vm.fieldControl(f, vm.editVals))),
          e("div", { style: "display:flex;gap:10px" }, e("button", { class: "btn", onClick: vm.saveEdit }, "保存修改"), e("button", { class: "btn line", onClick: () => vm.editing = false }, "取消")))) : null)
}

function renderCAuth(vm) {
  const vc = vm.verifyCfg
  const tabBtn = (k, label) => e("button", { class: "chip" + (vm.authTab === k ? " on" : ""), onClick: () => { vm.authTab = k; vm.mockHint = ""; vm.authErr = ""; } }, label)
  const topTabs = [tabBtn("login", "账号登录"), tabBtn("register", "新用户注册")]
  if (vc.resetEnabled || vm.authTab === "reset") topTabs.push(tabBtn("reset", "找回密码"))
  const tabs = e("div", { class: "capsules auth-tabs", style: "margin-bottom:16px;display:flex;gap:8px;flex-wrap:wrap" }, topTabs)
  const codeRow = (clsIn, clsBtn, val, onVal, onSend, enabled) => e("div", { class: "code-send-row" }, [
    e("input", { class: "inp " + clsIn, value: val, onInput: (ev) => onVal(ev.target.value), placeholder: "6 位验证码" }),
    e("button", { type: "button", class: "btn line send-code-btn " + clsBtn, disabled: !enabled || (vm.cdKey !== "" && vm.cdLeft > 0), onClick: onSend },
      vm.cdKey !== "" && vm.cdLeft > 0 ? vm.cdLeft + " 秒后重发" : "获取验证码"),
  ])
  const mockBox = vm.mockHint ? e("div", { class: "mock-code-hint" }, vm.mockHint) : null
  const errBox = vm.authErr ? e("div", { class: "err auth-err-box" }, vm.authErr) : null
  const okBox = vm.authOk ? e("div", { class: "auth-ok auth-ok-box" }, vm.authOk) : null
  let body
  if (vm.authTab === "login") {
    const mode = vm.loginMode || "pwd"
    const idfStr = String(vm.loginIdf || "").trim()
    const isEmail = idfStr.includes("@")
    const tabs2 = e("div", { class: "auth-mode-tabs login-mode-tabs" }, [
      e("button", { type: "button", class: "auth-mode-tab login-mode-pwd" + (mode === "pwd" ? " on" : ""), onClick: () => { vm.loginMode = "pwd"; vm.authErr = "" } }, "密码登录"),
      e("button", { type: "button", class: "auth-mode-tab login-mode-code" + (mode === "code" ? " on" : ""), onClick: () => { vm.loginMode = "code"; vm.authErr = "" } }, "验证码登录"),
    ])
    const idfRow = e("div", { class: "fitem" }, [e("label", {}, mode === "pwd" ? "邮箱 / 手机号" : "邮箱 / 手机号（接收登录验证码）"), e("input", { class: "inp login-idf", value: vm.loginIdf, onInput: (ev) => vm.loginIdf = ev.target.value, placeholder: "邮箱或 11 位手机号（自动识别）", autocomplete: "username" })])
    const kids = [tabs2, idfRow]
    if (mode === "pwd") {
      if (vc.loginPwdEnabled === false) {
        kids.push(e("div", { class: "err auth-mode-off" }, "密码登录方式已关闭，请切换到「验证码登录」。"))
      } else {
        kids.push(e("div", { class: "fitem" }, [e("label", {}, "登录密码"), e("input", { class: "inp login-pw", type: "password", value: vm.loginPw, onInput: (ev) => vm.loginPw = ev.target.value, placeholder: "输入登录密码", autocomplete: "current-password" })]))
        kids.push(e("div", { class: "auth-mode-hint", style: "font-size:12.5px;color:#5A5F6B;margin-bottom:8px" }, "支持：邮箱 + 密码 / 手机号 + 密码；也支持切换到「验证码登录」使用 邮箱 + 邮箱验证码 / 手机号 + 短信验证码。"))
        if (vc.loginNeedCode) {
          kids.push(e("div", { class: "fitem" }, [e("label", {}, "登录验证码（后台已开启「密码登录额外验证码」高安全模式）"), codeRow("login-code", "login-code-btn", vm.loginCode, (v) => vm.loginCode = v, () => vm.sendVerifyCode("LOGIN", isEmail ? "EMAIL" : "SMS", vm.loginIdf), isEmail ? vc.emailEnabled !== false : vc.smsEnabled !== false)]))
          if (mockBox) kids.push(mockBox)
          kids.push(e("div", { style: "font-size:12px;color:#6B7280;margin-bottom:8px" }, "提示：点击获取验证码后 60 秒内不可重复点击"))
        }
        kids.push(renderPolicyBoxes(vm), errBox, okBox, e("button", { class: "btn login-submit", style: "width:100%;padding:13px", disabled: vm.authBusy, onClick: vm.doLogin }, vm.authBusy ? "登录中…" : "登 录"))
      }
    } else {
      if (vc.loginCodeEnabled === false) {
        kids.push(e("div", { class: "err auth-mode-off" }, "验证码登录方式已关闭，请切换到「密码登录」。"))
      } else {
        const channelOk = isEmail ? vc.emailEnabled !== false : vc.smsEnabled !== false
        kids.push(e("div", { class: "auth-mode-hint login-code-hint", style: "font-size:12.5px;color:#5A5F6B;margin-bottom:8px" }, isEmail ? "邮箱 + 邮箱验证码：验证码将发送到上方填写的邮箱。" : (idfStr ? "手机号 + 短信验证码：验证码将以短信发送到上方填写的手机号。" : "支持 邮箱 + 邮箱验证码 / 手机号 + 短信验证码 两种方式：填写邮箱将发送邮箱验证码，填写手机号将发送短信验证码。")))
        if (!channelOk) kids.push(e("div", { class: "err login-channel-off" }, isEmail ? "邮箱验证码通道未开启，暂无法使用邮箱验证码登录；请改用手机号短信验证码登录或密码登录。" : "短信验证码通道未开启，暂无法使用手机号短信验证码登录；请改用邮箱验证码登录或密码登录。"))
        kids.push(e("div", { class: "fitem" }, [e("label", {}, "登录验证码"), codeRow("login-code", "login-code-btn", vm.loginCode, (v) => vm.loginCode = v, () => vm.sendVerifyCode("LOGIN", isEmail ? "EMAIL" : "SMS", vm.loginIdf), channelOk)]))
        if (mockBox) kids.push(mockBox)
        kids.push(renderPolicyBoxes(vm), errBox, okBox, e("button", { class: "btn login-code-submit", style: "width:100%;padding:13px", disabled: vm.authBusy, onClick: vm.doLoginByCode }, vm.authBusy ? "登录中…" : "验证码登录"))
      }
    }
    if (vc.resetEnabled) kids.push(e("div", { style: "margin-top:12px;text-align:right" }, [e("button", { class: "notice-link go-reset-btn", onClick: () => { vm.authTab = "reset"; vm.authErr = "" } }, "忘记密码？找回密码")]))
    body = e("div", {}, kids)
  } else if (vm.authTab === "register") {
    const siteBlocks = vm.regRows.map((row, idx) => {
      const site = vm.sites.find((s) => String(s.id) === String(row.siteId))
      const guide = row.showGuide ? e("div", { class: "site-guide-box", "data-idx": idx }, [
        e("p", { style: "margin:0 0 8px;font-size:13px;color:#374151" }, site ? (site.guide_text || "请先前往该站点完成账号注册。") : "请先选择站点查看注册引导"),
        site && site.site_url ? e("a", { class: "site-reg-link", href: site.site_url, target: "_blank", rel: "noopener noreferrer" }, "前往「" + site.name + "」注册页（新窗口打开）↗") : e("div", { style: "font-size:12px;color:#B45309" }, "该站点暂未配置直达链接，请联系主办方获取注册入口。"),
        e("div", { style: "margin-top:8px" }, [e("button", { class: "btn sm line guide-done-btn", onClick: () => row.showGuide = false }, "我已完成站点注册，继续填写 ID")]),
      ]) : null
      return e("div", { class: "reg-site-card", key: idx }, [
        e("div", { class: "rs-head" }, [e("b", {}, "站点绑定 " + (idx + 1)), vm.regRows.length > 1 ? e("button", { class: "btn sm danger rs-del", onClick: () => vm.delRegRow(idx) }, "移除") : null]),
        e("div", { class: "fitem" }, [e("label", {}, "选择站点 *"), e("select", { class: "inp rsite-sel", value: row.siteId, onChange: (ev) => { row.siteId = ev.target.value } }, siteRowOpts(vm.regRows, idx, vm.sites, row.siteId))]),
        e("div", { class: "fitem" }, [e("label", {}, "您在「该站点」的用户 ID *"), e("input", { class: "inp rsite-uid", value: row.externalUid, onInput: (ev) => row.externalUid = ev.target.value, placeholder: "填写您在对应站点上的用户 ID" })]),
        e("div", { style: "margin-bottom:8px" }, [e("button", { type: "button", class: "notice-link not-reg-btn", onClick: () => row.showGuide = !row.showGuide }, row.showGuide ? "收起注册引导" : "暂未注册该站点？查看引导")]),
        guide,
      ])
    })
    const kids = [
      e("div", { class: "auth-mode-tabs reg-mode-tabs" }, [
        e("button", { type: "button", class: "auth-mode-tab reg-mode-phone" + ((vm.regMode || "phone") === "phone" ? " on" : ""), onClick: () => { vm.regMode = "phone"; vm.authErr = "" } }, "手机号注册"),
        e("button", { type: "button", class: "auth-mode-tab reg-mode-email" + (vm.regMode === "email" ? " on" : ""), onClick: () => { vm.regMode = "email"; vm.authErr = "" } }, "邮箱注册"),
      ]),
      (vm.regMode || "phone") === "phone"
        ? e("div", { class: "fitem" }, [e("label", {}, "手机号 *"), e("input", { type: "tel", class: "inp reg-phone", value: vm.regPhone, onInput: (ev) => vm.regPhone = ev.target.value, placeholder: "11 位手机号" })])
        : e("div", { class: "fitem" }, [e("label", {}, "邮箱 *"), e("input", { type: "email", class: "inp reg-email", value: vm.regEmail, onInput: (ev) => vm.regEmail = ev.target.value, placeholder: "name@example.com" })]),
      e("div", { class: "auth-mode-hint reg-mode-hint", style: "font-size:12.5px;color:#5A5F6B;margin-bottom:8px" }, (vm.regMode || "phone") === "phone" ? "使用手机号注册（只需填写手机号）；注册后可在「个人中心」绑定邮箱，之后邮箱也能用于登录/找回密码。" : "使用邮箱注册（只需填写邮箱）；注册后可在「个人中心」绑定手机号，之后手机号也能用于登录/找回密码。"),
      e("div", { class: "fitem" }, [
        e("div", { style: "display:flex;justify-content:space-between;align-items:center;margin-bottom:8px" }, [
          e("label", { style: "margin:0" }, "设置登录密码 *（至少 8 位，4 类字符含 3 类）"),
          e("button", { type: "button", class: "notice-link gen-pw-btn", onClick: vm.fillStrongPw }, "⚡ 生成强密码"),
        ]),
        e("input", { type: "password", class: "inp reg-pw", value: vm.regPw, onInput: (ev) => vm.regPw = ev.target.value, placeholder: "设置登录密码（如 Abc123!@）", autocomplete: "new-password" }),
        pwMeterWidget(vm.regPw),
      ]),
      e("div", { class: "fitem" }, [
        e("label", {}, "确认登录密码 *（再次输入相同密码）"),
        e("input", { type: "password", class: "inp reg-pw2", value: vm.regPw2, onInput: (ev) => vm.regPw2 = ev.target.value, placeholder: "再次输入登录密码", autocomplete: "new-password" }),
        vm.regPw2 ? e("div", { class: "pw2-check " + (vm.regPw === vm.regPw2 ? "ok" : "bad") }, vm.regPw === vm.regPw2 ? "✓ 两次输入密码一致" : "✕ 两次输入的密码不一致") : null,
      ]),
    ]
    const regIsPhone = (vm.regMode || "phone") !== "email"
    if (vc.regNeedCode) {
      const needCh = regIsPhone ? "SMS" : "EMAIL"
      const chOk = regIsPhone ? !!vc.smsEnabled : !!vc.emailEnabled
      const regTarget = regIsPhone ? vm.regPhone : vm.regEmail
      kids.push(e("div", { class: "reg-code-panel" }, [
        e("div", { style: "font-size:12.5px;color:#B45309;margin-bottom:8px;font-weight:500" }, "后台已开启注册验证码校验：" + (regIsPhone ? "将向所填手机号发送短信验证码，验证通过后才能完成注册" : "将向所填邮箱发送邮箱验证码，验证通过后才能完成注册")),
        !chOk ? e("div", { class: "err reg-channel-off", style: "margin-bottom:8px" }, regIsPhone ? "短信验证码通道未开启，暂无法用手机号注册；请切换到「邮箱注册」，或联系管理员开启短信通道。" : "邮箱验证码通道未开启，暂无法用邮箱注册；请切换到「手机号注册」。") : null,
        e("div", { style: "font-size:12px;color:#5A5F6B;margin-bottom:6px" }, "接收验证码目标：" + (regTarget ? regTarget : (regIsPhone ? "（请先填写上方手机号）" : "（请先填写上方邮箱）"))),
        codeRow("reg-code", "reg-code-btn", vm.regCode, (v) => vm.regCode = v, () => vm.sendVerifyCode("REGISTER", needCh, regTarget), chOk),
        mockBox,
      ]))
    } else {
      kids.push(e("div", { class: "reg-no-code-hint", style: "font-size:12.5px;color:#15803D;margin-bottom:10px" }, "当前未开启注册验证码：手机号/邮箱格式正确、密码强度达标并完成下方协议确认即可注册（仍须绑定至少 1 个站点）"))
    }
    kids.push(
      e("div", { class: "reg-sites-wrap" }, [
        e("h4", { style: "margin:16px 0 8px" }, "绑定站点用户 ID *（可多选站点，一个站点只能填一个对应 ID）"),
        siteBlocks,
        e("button", { class: "btn sm line reg-add-site", disabled: vm.regRows.length >= Math.max(1, vm.sites.length), onClick: vm.addRegRow }, "+ 再绑定一个站点"),
      ]),
      vm.regExtraFields.length ? e("div", { style: "margin-top:16px" }, [e("h4", { style: "margin:0 0 10px" }, "补充资料（由管理员配置）"), vm.regExtraFields.map((f) => e("div", { class: "fitem", key: f.key }, [e("label", {}, f.label, f.required ? " *" : ""), vm.fieldControl(f, vm.regExtra)]))]) : null,
      renderPolicyBoxes(vm), errBox, okBox,
      e("button", { class: "btn reg-submit", style: "width:100%;padding:13px;margin-top:14px", disabled: vm.authBusy, onClick: vm.doRegister }, vm.authBusy ? "注册中…" : "注册并绑定站点")
    )
    body = e("div", {}, kids)
  } else {
    const kids = [
      e("p", { style: "font-size:13px;color:#5A5F6B;margin-top:0" }, "输入注册时使用的手机号或邮箱，获取重置验证码后设置新密码。验证码验证通过后原密码立即失效。"),
      e("div", { class: "fitem" }, [e("label", {}, "注册手机号或邮箱 *"), e("input", { class: "reset-idf", value: vm.resetIdf, onInput: (ev) => vm.resetIdf = ev.target.value, placeholder: "11 位手机号或邮箱地址" })]),
      e("div", { class: "fitem" }, [e("label", {}, "重置密码验证码 *"), codeRow("reset-code", "reset-code-btn", vm.resetCode, (v) => vm.resetCode = v, () => vm.sendVerifyCode("RESET_PWD", null, vm.resetIdf), vc.emailEnabled || vc.smsEnabled)]),
      e("div", { class: "fitem" }, [e("label", {}, "新登录密码 *（至少 8 位）"), e("input", { type: "password", class: "inp reset-pw", value: vm.resetPw, onInput: (ev) => vm.resetPw = ev.target.value, placeholder: "设置新密码" })]),
      mockBox, errBox, okBox,
      e("button", { class: "btn reset-submit", style: "width:100%;padding:13px", onClick: vm.doResetPassword }, "确认重置密码"),
    ]
    body = e("div", {}, kids)
  }
  return e("main", { class: "detail", style: "max-width:640px" },
    e("div", { class: "panel" }, [tabs, e("h2", { style: "margin-top:0" }, vm.authTab === "login" ? "用户登录" : vm.authTab === "register" ? "用户注册（手机号或邮箱）" : "找回密码"), body]))
}

function renderCAccount(vm) {
  const p = vm.profile
  const nsSite = vm.sites.find((s) => String(s.id) === String(vm.nsSiteId))
  const boundIds = p && p.sites ? p.sites.map((s) => String(s.site_id)) : []
  const availSites = vm.sites.filter((s) => !boundIds.includes(String(s.id)))
  return e("main", { class: "detail", style: "max-width:720px" },
    e("div", { class: "panel" },
      e("div", { class: "panel-h", style: "display:flex;justify-content:space-between;align-items:center" }, e("h2", { style: "margin:0" }, "我的账号"), e("div", { style: "display:flex;gap:8px;align-items:center" }, [e("button", { class: "btn sm line my-rewards-entry", onClick: vm.openMyRewards }, "🎁 我的奖励"), e("button", { class: "btn sm line", onClick: vm.logout }, "退出登录")])),
      !p ? e("p", {}, "正在加载账号信息…") : e("div", {},
        e("div", { class: "kv" }, e("span", {}, "登录手机号"), e("b", {}, p.phone || "未填写")),
        e("div", { class: "kv" }, e("span", {}, "登录邮箱"), e("b", {}, p.email || "未填写")))),
    p ? e("div", { class: "panel profile-panel" },
      e("h3", { style: "margin-top:0" }, "个人资料"),
      e("div", { class: "kv profile-uid-row" }, [
        e("span", {}, "用户 ID"),
        e("div", { style: "display:flex;align-items:center;gap:8px;flex-wrap:wrap" }, [
          e("b", { class: "mono my-user-id" }, p.userId || p.id || ""),
          e("button", { type: "button", class: "btn sm line copy-uid-btn", onClick: vm.copyUserId }, "复制用户 ID"),
        ]),
      ]),
      e("div", { class: "kv profile-nick-row" }, [
        e("span", {}, "当前昵称"),
        e("b", { class: "my-nickname" }, p.nickname || "未设置"),
      ]),
      e("div", { class: "fitem", style: "margin-top:8px" }, [
        e("label", {}, "修改昵称（最多 24 个字，留空保存即清除昵称）"),
        e("div", { style: "display:flex;gap:8px;flex-wrap:wrap" }, [
          e("input", { class: "inp nick-input", style: "flex:1;min-width:150px", maxlength: 24, value: vm.nicknameDraft, onInput: (ev) => vm.nicknameDraft = ev.target.value, placeholder: "输入新昵称" }),
          e("button", { type: "button", class: "btn sm nick-save-btn", disabled: !!vm.profileBusy, onClick: vm.updateNickname }, vm.profileBusy ? "保存中…" : "保存昵称"),
        ]),
      ]),
      vm.nickErr ? e("div", { class: "err nick-err" }, vm.nickErr) : null,
      vm.nickMsg ? e("div", { class: "auth-ok nick-msg" }, "✓ " + vm.nickMsg) : null,
    ) : null,
    p ? e("div", { class: "panel bind-contact-panel" },
      e("h3", { style: "margin-top:0" }, "绑定 / 更换联系方式"),
      e("p", { style: "font-size:12.5px;color:#5A5F6B;margin:0 0 10px;line-height:1.7" }, "邮箱注册的账号可在此绑定手机号；手机号注册的账号可在此绑定邮箱。绑定后，邮箱和手机号都能用于登录（密码或验证码）与找回密码。绑定/更换需验证当前登录密码。"),
      e("div", { class: "bind-row bind-phone-row" }, [
        e("div", { class: "kv" }, [e("span", {}, "当前手机号"), e("b", { class: "my-phone-val" }, p.phoneSelf || p.phone || "未绑定")]),
        e("div", { class: "fitem" }, [e("label", {}, (p.phoneSelf || p.phone ? "更换手机号" : "绑定手机号") + " *"), e("input", { type: "tel", class: "inp bind-phone-inp", value: vm.bindPhoneVal, onInput: (ev) => vm.bindPhoneVal = ev.target.value, placeholder: "11 位手机号" })]),
        e("div", { class: "fitem" }, [e("label", {}, "当前登录密码（验证身份）*"), e("input", { type: "password", class: "inp bind-phone-pw", value: vm.bindPhonePw, onInput: (ev) => vm.bindPhonePw = ev.target.value, placeholder: "输入当前登录密码", autocomplete: "current-password" })]),
        e("button", { type: "button", class: "btn sm bind-phone-btn", disabled: !!vm.bindBusy, onClick: () => vm.bindContact("phone") }, vm.bindPhonePw && vm.bindPhoneVal ? "确认绑定手机号" : "绑定手机号"),
      ]),
      e("div", { class: "bind-row bind-email-row" }, [
        e("div", { class: "kv" }, [e("span", {}, "当前邮箱"), e("b", { class: "my-email-val" }, p.email || "未绑定")]),
        e("div", { class: "fitem" }, [e("label", {}, (p.email ? "更换邮箱" : "绑定邮箱") + " *"), e("input", { type: "email", class: "inp bind-email-inp", value: vm.bindEmailVal, onInput: (ev) => vm.bindEmailVal = ev.target.value, placeholder: "name@example.com" })]),
        e("div", { class: "fitem" }, [e("label", {}, "当前登录密码（验证身份）*"), e("input", { type: "password", class: "inp bind-email-pw", value: vm.bindEmailPw, onInput: (ev) => vm.bindEmailPw = ev.target.value, placeholder: "输入当前登录密码", autocomplete: "current-password" })]),
        e("button", { type: "button", class: "btn sm bind-email-btn", disabled: !!vm.bindBusy, onClick: () => vm.bindContact("email") }, vm.bindEmailPw && vm.bindEmailVal ? "确认绑定邮箱" : "绑定邮箱"),
      ]),
      vm.bindErr ? e("div", { class: "err bind-err" }, vm.bindErr) : null,
      vm.bindMsg ? e("div", { class: "auth-ok bind-msg" }, "✓ " + vm.bindMsg) : null,
    ) : null,
    p ? e("div", { class: "panel chg-pw-panel" },
      e("h3", { style: "margin-top:0" }, "修改登录密码"),
      e("p", { style: "font-size:12.5px;color:#6B7280;margin:0 0 10px" }, "需先验证当前登录密码；新密码要求至少 8 位，且大写字母、小写字母、数字、特殊符号至少含 3 类。修改后下次登录使用新密码。"),
      e("div", { class: "fitem" }, [e("label", {}, "当前登录密码 *"), e("input", { type: "password", class: "inp chg-old-pw", value: vm.oldPw, onInput: (ev) => vm.oldPw = ev.target.value, placeholder: "输入当前登录密码", autocomplete: "current-password" })]),
      e("div", { class: "fitem" }, [
        e("div", { style: "display:flex;justify-content:space-between;align-items:center;margin-bottom:8px" }, [
          e("label", { style: "margin:0" }, "新密码 *"),
          e("button", { type: "button", class: "notice-link gen-chgpw-btn", onClick: vm.fillStrongChgPw }, "⚡ 生成强密码"),
        ]),
        e("input", { type: "password", class: "inp chg-new-pw", value: vm.chgPw, onInput: (ev) => vm.chgPw = ev.target.value, placeholder: "输入新密码", autocomplete: "new-password" }),
        pwMeterWidget(vm.chgPw),
      ]),
      e("div", { class: "fitem" }, [
        e("label", {}, "确认新密码 *"),
        e("input", { type: "password", class: "inp chg-new-pw2", value: vm.chgPw2, onInput: (ev) => vm.chgPw2 = ev.target.value, placeholder: "再次输入新密码", autocomplete: "new-password" }),
        vm.chgPw2 ? e("div", { class: "pw2-check " + (vm.chgPw === vm.chgPw2 ? "ok" : "bad") }, vm.chgPw === vm.chgPw2 ? "✓ 两次输入的新密码一致" : "✕ 两次输入的新密码不一致") : null,
      ]),
      vm.chgErr ? e("div", { class: "err", style: "margin-bottom:10px" }, vm.chgErr) : null,
      vm.chgMsg ? e("div", { class: "auth-ok", style: "margin-bottom:10px" }, "✓ " + vm.chgMsg) : null,
      e("button", { class: "btn chg-pw-btn", style: "width:100%;padding:12px", disabled: vm.chgBusy, onClick: vm.changeMyPassword }, vm.chgBusy ? "提交中…" : "确认修改密码")) : null,
    p ? e("div", { class: "panel" },
      e("h3", { style: "margin-top:0" }, "已绑定的站点与站点用户 ID"),
      p.sites.length ? p.sites.map((s, i) => e("div", { class: "kv my-site-row", key: i }, e("span", {}, s.site_name), e("b", { class: "mono" }, s.external_uid))) : e("p", { style: "color:#8A90A0" }, "尚未绑定站点"),
      availSites.length ? e("div", { style: "margin-top:16px;border-top:1px solid #EEF0F4;padding-top:12px" },
        e("h4", { style: "margin:0 0 10px" }, "追加绑定其他站点"),
        e("div", { class: "fitem" }, e("select", { class: "inp ns-sel", value: vm.nsSiteId, onChange: (ev) => vm.nsSiteId = ev.target.value }, e("option", { value: "" }, "选择要绑定的站点"), availSites.map((s) => e("option", { value: String(s.id), key: s.id }, s.name)))),
        e("div", { class: "fitem" }, e("input", { class: "inp ns-uid", value: vm.nsUid, onInput: (ev) => vm.nsUid = ev.target.value, placeholder: "该站点的用户 ID" })),
        vm.nsSiteId ? e("button", { class: "notice-link", style: "margin-bottom:8px", onClick: () => vm.nsGuide = !vm.nsGuide }, "暂未注册该站点？") : null,
        vm.nsGuide && nsSite ? e("div", { class: "site-guide-box" }, e("p", { style: "margin:0 0 6px;font-size:13px" }, nsSite.guide_text), nsSite.site_url ? e("a", { href: nsSite.site_url, target: "_blank", rel: "noopener noreferrer", class: "ns-guide-link" }, "前往站点注册 ↗") : null) : null,
        e("div", {}, e("button", { class: "btn ns-bind-btn", onClick: vm.addMySite }, "绑定该站点"))) : null) : null,
    p ? e("div", { class: "panel match-acts" },
      e("h3", { style: "margin-top:0" }, "与您站点匹配的专属活动"),
      e("p", { style: "font-size:12.5px;color:#5A5F6B" }, "根据您绑定的站点自动匹配，站点一致即可报名："),
      vm.myMatchedActs.length ? vm.myMatchedActs.map((a) => e("div", { class: "kv match-act-item", key: a.code, style: "cursor:pointer", onClick: () => vm.openDetail(a) }, e("span", {}, a.title), e("b", { style: "color:#2F5BEA" }, "去报名 →"))) : e("div", { style: "color:#8A90A0;font-size:13px" }, "当前暂无与您绑定站点匹配的站点专属活动")) : null)
}

function pwMeterWidget(pw) {
  const ps = pwStrength(pw)
  const bars = [1, 2, 3, 4].map((i) => e("i", { key: "seg" + i, class: "pw-seg", style: "flex:1;height:6px;border-radius:4px;background:" + (i <= ps.level ? ps.color : "#E5E7EB") }))
  const chips = [[ps.lenOk, "长度≥8位"], [ps.upper, "大写字母 A-Z"], [ps.lower, "小写字母 a-z"], [ps.digit, "数字 0-9"], [ps.special, "特殊符号 !@#"]]
  return e("div", { class: "pw-meter-box" }, [
    e("div", { style: "display:flex;gap:6px;margin-top:8px" }, bars),
    e("div", { style: "font-size:12.5px;margin:6px 0 6px;color:" + (pw ? ps.color : "#8A90A0") },
      (pw ? "强度：" + ps.label : "密码强度实时检测") + (ps.lenOk ? "" : "（当前 " + String(pw || "").length + " 位，还差 " + Math.max(0, 8 - String(pw || "").length) + " 位）")),
    e("div", { class: "pw-chips" }, chips.map(([ok, label], idx) => e("span", { key: "pc" + idx, class: "pw-chip" + (ok ? " ok" : "") }, (ok ? "✓ " : "○ ") + label))),
    e("div", { style: "font-size:12px;margin-top:6px;color:" + (ps.ok ? "#16A34A" : "#6B7280") }, ps.ok ? "✓ 密码强度已达标" : "达标条件：长度 ≥ 8 位，且下方字符类型满足 ≥ 3 类"),
  ]) }
function renderPolicyBoxes(vm) {
  const ua = vm.policies ? vm.policies.USER_AGREEMENT : null, pp = vm.policies ? vm.policies.PRIVACY_POLICY : null
  const row = (which, checked, readOk, title, doc) => e("label", { class: "pol-check-row", style: "display:flex;align-items:flex-start;gap:10px;padding:8px 0;cursor:pointer;font-size:13.5px;line-height:1.55" }, [
    e("input", { type: "checkbox", class: "pol-cb " + (which === "user" ? "agree-user-cb" : "agree-privacy-cb"), style: "width:20px!important;height:20px;min-width:20px;margin:1px 0 0;accent-color:#2F5BEA", checked, onChange: (ev) => vm.onPolicyBoxChange(which, ev) }),
    e("span", {}, [
      e("span", {}, "我已阅读并同意 "),
      e("button", { type: "button", class: "notice-link pol-link-btn", style: "font-size:13.5px;padding:0", onClick: (ev) => { ev.preventDefault(); ev.stopPropagation(); vm.openConsentModal(which === "user" ? "USER_AGREEMENT" : "PRIVACY_POLICY") } }, "《" + (doc && doc.title ? doc.title : title) + "》"),
      e("div", { style: "font-size:12px;color:" + (checked ? "#16A34A" : readOk ? "#2F5BEA" : "#D97706") }, checked ? "✓ 已阅读并勾选同意" : readOk ? "已阅读过当前版本，可直接勾选" : "须点开阅读至底部确认后勾选（点击链接可阅读）"),
    ]),
  ])
  return e("div", { class: "auth-policy-box" }, [
    row("user", vm.agreeUser, vm.userRead, "用户服务协议", ua),
    row("privacy", vm.agreePrivacy, vm.privacyRead, "隐私政策", pp),
  ]) }
function renderExtDocModal(vm) {
  let content
  if (vm.extDocMode === "embed") {
    content = e("div", { class: "ext-doc-embed-wrap" }, [
      e("iframe", { key: "edf" + vm.extDocEmbedKey, class: "ext-doc-frame", src: vm.extDocUrl, title: vm.extDocTitle || "外部文档", sandbox: "allow-scripts allow-same-origin allow-forms allow-popups allow-popups-to-escape-sandbox", referrerpolicy: "no-referrer" }),
      e("div", { class: "ext-doc-embed-tip" }, "若上方空白或提示拒绝连接，说明该文档站点禁止被嵌入（如飞书部分页面）；请切回「阅读视图」或点击「新窗口打开 ↗」。"),
    ])
  } else if (vm.extDocBusy) {
    content = e("div", { class: "ext-doc-loading" }, "正在提取文档正文，请稍候…")
  } else if (vm.extDocErr) {
    content = e("div", { class: "ext-doc-error" }, [
      e("p", { class: "ext-doc-err-text" }, vm.extDocErr),
      e("div", { class: "ext-doc-err-actions" }, [
        e("button", { type: "button", class: "btn sm", onClick: () => vm.switchExtDoc("embed") }, "嵌入原网页"),
        e("a", { class: "btn sm line", href: vm.extDocUrl, target: "_blank", rel: "noopener noreferrer" }, "新窗口打开 ↗"),
      ]),
    ])
  } else {
    const r = vm.extDocRead || {}
    const body = r.contentHtml ? e("div", { class: "ext-doc-read rich-body", innerHTML: DOMPurify.sanitize(r.contentHtml) })
      : e("div", { class: "ext-doc-empty" }, [
          e("p", { style: "margin:0 0 8px;font-weight:600;color:#374151" }, "该页面由浏览器脚本动态渲染，未能提取到文字正文"),
          r.description ? e("p", { class: "ext-doc-desc" }, "页面摘要：" + r.description) : null,
          e("p", { style: "margin:8px 0 0;color:#6B7280;font-size:13px;line-height:1.7" }, "已尝试在当前页面直接嵌入原网页（下方区域）；若该站点禁止被嵌入，下方可能空白或提示拒绝连接，可点击「新窗口打开」。"),
          e("div", { class: "ext-doc-inline-embed-wrap" }, [
            e("iframe", { key: "edi" + vm.extDocEmbedKey, class: "ext-doc-frame ext-doc-frame-inline", src: vm.extDocUrl, title: vm.extDocTitle || "外部文档", sandbox: "allow-scripts allow-same-origin allow-forms allow-popups allow-popups-to-escape-sandbox", referrerpolicy: "no-referrer" }),
          ]),
          e("div", { class: "ext-doc-err-actions" }, [
            e("a", { class: "btn sm line", href: vm.extDocUrl, target: "_blank", rel: "noopener noreferrer" }, "新窗口打开 ↗"),
          ]),
        ])
    content = e("div", { class: "ext-doc-read-wrap" }, [
      body,
      r.contentHtml ? e("div", { class: "ext-doc-foot" }, "以上为系统自动提取的阅读视图，排版可能与原文略有差异" + (r.truncated ? "（内容较长已截断）" : "") + "；如需完整样式，可切换「嵌入原网页」或「新窗口打开」。") : null,
    ])
  }
  return e("div", { class: "notice-mask ext-doc-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.closeExtDoc() } },
    e("div", { class: "ext-doc-modal", role: "dialog", "aria-label": "外部文档阅读器" }, [
      e("div", { class: "ext-doc-head" }, [
        e("div", { class: "ext-doc-title-wrap" }, [
          e("span", { class: "ext-doc-badge" }, vm.extDocPlatform || "文档"),
          e("b", { class: "ext-doc-title" }, vm.extDocTitle || "外部文档"),
        ]),
        e("div", { class: "ext-doc-actions" }, [
          e("button", { type: "button", class: "ext-doc-tab ext-doc-tab-read" + (vm.extDocMode === "read" ? " on" : ""), onClick: () => vm.switchExtDoc("read") }, "阅读视图"),
          e("button", { type: "button", class: "ext-doc-tab ext-doc-tab-embed" + (vm.extDocMode === "embed" ? " on" : ""), onClick: () => vm.switchExtDoc("embed") }, "嵌入原网页"),
          e("a", { class: "ext-doc-newtab", href: vm.extDocUrl, target: "_blank", rel: "noopener noreferrer" }, "新窗口打开 ↗"),
          e("button", { type: "button", class: "ext-doc-close", "aria-label": "关闭", onClick: vm.closeExtDoc }, "✕"),
        ]),
      ]),
      e("div", { class: "ext-doc-url-line" }, vm.extDocUrl),
      e("div", { class: "ext-doc-body" }, content),
    ]))
}

function renderPosterModal(vm) {
  const c = vm.current || {}
  return e("div", { class: "notice-mask poster-mask", onClick: (ev) => { if (ev.target === ev.currentTarget) vm.closePoster() } },
    e("div", { class: "poster-modal", role: "dialog" }, [
      e("div", { class: "poster-head" }, [
        e("h3", {}, "分享活动海报"),
        e("button", { class: "poster-close", onClick: vm.closePoster }, "×"),
      ]),
      vm.posterBusy ? e("div", { class: "poster-loading" }, "正在生成海报…") : null,
      vm.posterErr ? e("div", { class: "poster-err" }, [
        e("p", {}, vm.posterErr),
        e("button", { class: "btn sm line", onClick: vm.openPoster }, "重新生成"),
      ]) : null,
      vm.posterUrl ? e("div", { class: "poster-img-wrap" }, e("img", { class: "poster-img", src: vm.posterUrl, alt: "活动分享海报 · " + (c.title || ""), draggable: "false" })) : null,
      vm.posterTip ? e("div", { class: "poster-tip" }, vm.posterTip) : null,
      e("p", { class: "poster-hint", style: "font-size:12px;color:#8A90A0;margin:8px 0 0;line-height:1.6" }, "海报由活动头图、标题、活动时间、摘要与直达二维码自动生成。手机可长按图片保存到相册；好友扫码或打开链接可直接进入本活动详情页。"),
      e("div", { class: "poster-ops" }, [
        e("button", { class: "btn sm poster-save-btn", onClick: vm.downloadPosterNow }, "保存海报"),
        e("button", { class: "btn sm line poster-share-btn", onClick: vm.sharePosterNow }, "发给好友 / 分享"),
        e("button", { class: "btn sm line poster-copy-btn", onClick: vm.copyShareLink }, "复制活动链接"),
      ]),
    ])) }
function renderCConsent(vm) {
  const doc = vm.policies ? vm.policies[vm.consentTopic] : null
  const fallbackTitle = vm.consentTopic === "USER_AGREEMENT" ? "用户服务协议" : vm.consentTopic === "PRIVACY_POLICY" ? "隐私政策" : "个人信息收集与报名注意事项"
  return e("div", { class: "notice-mask" },
    e("div", { class: "notice-modal", role: "dialog" },
      e("div", { class: "notice-head" }, e("h3", {}, (doc && doc.title) || fallbackTitle), e("button", { class: "notice-close", onClick: () => vm.consentOpen = false }, "×"),
        e("div", { class: "notice-bar" }, e("i", { style: "width:" + vm.readPct + "%" }))),
      e("div", { class: "notice-scroll", ref: (el) => vm.consentBox = el, onScroll: vm.onConsentScroll },
        e("p", { class: "notice-lead" }, "请完整阅读以下全部条款" + (doc ? "（当前版本 v" + doc.version + "）" : "") + "，滑至底部后「我已阅读并同意」按钮自动解锁。"),
        doc && doc.contentHtml ? e("div", { class: "policy-body", innerHTML: doc.contentHtml }) : NOTICE_SECTIONS.map((sec) => e("div", { class: "notice-sec", key: sec[0] }, e("h4", {}, sec[0]), e("p", {}, sec[1]))),
        e("div", { class: "notice-end" }, vm.readDone ? "—— 已阅读至末尾 ——" : "继续下滑阅读…")),
      e("div", { class: "notice-foot" },
        e("div", { class: "notice-pct" }, vm.readDone ? "已完成阅读（100%）" : "进度 " + vm.readPct + "%"),
        e("button", { class: "btn notice-agree", disabled: !vm.readDone, onClick: vm.agreeConsent }, vm.readDone ? "我已阅读并同意" : "请下滑阅读至底部后点击同意"))))
}
createApp(App).mount("#app")
