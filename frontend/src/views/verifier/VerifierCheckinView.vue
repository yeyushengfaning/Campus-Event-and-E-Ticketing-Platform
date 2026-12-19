<template>
  <div class="page page-wide">
    <div class="page-head">
      <div>
        <div class="page-title">现场核验</div>
        <div class="page-sub">扫描电子票二维码完成入场核验；重复核验会被拦截并提示首次核验时间</div>
      </div>
      <el-button :loading="loading" @click="loadSessions(true)">
        <el-icon style="margin-right: 4px"><Refresh /></el-icon>刷新场次
      </el-button>
    </div>

    <!-- 场次选择与进度 -->
    <div class="card card-pad session-bar">
      <template v-if="sessions.length">
        <div class="session-pick">
          <div class="field-label">当前核验场次</div>
          <el-select
            v-model="selectedSessionId"
            placeholder="请选择被分配的场次"
            style="width: 100%"
            :disabled="scanning"
          >
            <el-option
              v-for="s in sessions"
              :key="s.sessionId"
              :label="`${s.eventTitle || '未命名活动'} · ${fmtRange(s.startTime, s.endTime)} · ${s.venueName || '场地待定'}`"
              :value="s.sessionId"
            />
          </el-select>
        </div>
        <div v-if="currentSession" class="session-meta">
          <div class="meta-main">
            <span class="chip">{{ categoryEmoji(currentSession.eventCategory) }} {{ currentSession.eventCategory || '活动' }}</span>
            <b class="meta-title">{{ currentSession.eventTitle }}</b>
          </div>
          <div class="meta-sub">
            <span>{{ fmtRange(currentSession.startTime, currentSession.endTime) }}</span>
            <span>·</span>
            <span>{{ currentSession.venueName || '场地待定' }}{{ currentSession.venueLocation ? `（${currentSession.venueLocation}）` : '' }}</span>
          </div>
          <div class="progress-row">
            <div class="progress-text">
              已核验 <b>{{ currentSession.checkedInCount }}</b> / 已报名 <b>{{ currentSession.confirmedCount }}</b>
              <span class="soft tiny">（待入场 {{ Math.max(currentSession.confirmedCount - currentSession.checkedInCount, 0) }} 人）</span>
            </div>
            <el-progress
              :percentage="progressPct"
              :stroke-width="10"
              :show-text="false"
              :status="currentSession.checkedInCount >= currentSession.confirmedCount && currentSession.confirmedCount > 0 ? 'success' : undefined"
            />
          </div>
        </div>
      </template>
      <el-empty v-else :image-size="72" description="暂未分配核验场次，请联系运营管理员在后台为你分配场次">
        <el-button type="primary" plain @click="loadSessions(true)">重新加载</el-button>
      </el-empty>
    </div>

    <div v-if="sessions.length" class="verify-grid">
      <!-- 左：扫码区 -->
      <div class="card card-pad scan-card">
        <div class="panel-head">
          <div class="panel-title">
            <el-icon><VideoCamera /></el-icon>
            <span>摄像头扫码</span>
          </div>
          <el-tag v-if="scanning" type="success" effect="dark" round size="small">扫描中</el-tag>
          <el-tag v-else type="info" effect="plain" round size="small">未开启</el-tag>
        </div>

        <div class="video-wrap" :class="{ active: scanning, blocked: !selectedSessionId }">
          <video ref="videoRef" class="video-el" muted playsinline />
          <!-- 取景框 -->
          <template v-if="scanning">
            <div class="scan-frame">
              <span class="corner tl" /><span class="corner tr" /><span class="corner bl" /><span class="corner br" />
              <span class="scan-line" />
            </div>
            <div class="video-hint">将电子票二维码对准取景框</div>
          </template>
          <div v-else class="video-placeholder">
            <template v-if="!selectedSessionId">
              <div class="ph-icon">🎯</div>
              <p>请先在上方选择核验场次</p>
            </template>
            <template v-else-if="cameraError">
              <div class="ph-icon">📷</div>
              <p class="ph-error">{{ cameraError }}</p>
              <p class="tiny soft">可改用下方「手动输入票号」完成应急核验</p>
            </template>
            <template v-else>
              <div class="ph-icon">📷</div>
              <p>点击下方按钮开启摄像头扫码</p>
              <p class="tiny soft">仅识别电子票二维码，不采集与保存人脸画面</p>
            </template>
          </div>
        </div>

        <div class="scan-actions">
          <el-button
            v-if="!scanning"
            type="primary"
            size="large"
            :disabled="!selectedSessionId"
            :loading="starting"
            @click="startScan"
          >
            <el-icon style="margin-right: 6px"><VideoCamera /></el-icon>
            {{ cameraError ? '重新开启摄像头' : '开启摄像头扫码' }}
          </el-button>
          <el-button v-else type="danger" plain size="large" @click="stopScan">停止扫码</el-button>
          <el-button v-if="result" size="large" :disabled="scanning" @click="result = null">清空当前结果</el-button>
        </div>

        <!-- 隐藏的手动票号兜底 -->
        <div class="fallback">
          <button type="button" class="fallback-toggle" @click="manualOpen = !manualOpen">
            {{ manualOpen ? '收起手动输入' : '手动输入票号（扫码异常备用）' }}
          </button>
          <div v-if="manualOpen" class="fallback-body">
            <el-input
              v-model="manualInput"
              placeholder="输入票号（如 TK26121800000001）或粘贴完整二维码内容"
              clearable
              :disabled="busy"
              @keyup.enter="submitManual"
            />
            <el-button type="warning" :disabled="!manualInput.trim()" :loading="busy" @click="submitManual">核验</el-button>
          </div>
          <p v-if="manualOpen" class="tiny soft fallback-tip">兜底入口仅用于摄像头不可用或二维码破损时；每次核验都会记录操作日志。</p>
        </div>
      </div>

      <!-- 右：核验结果 + 最近记录 -->
      <div class="right-col">
        <div class="card card-pad result-card">
          <div class="panel-head">
            <div class="panel-title">
              <el-icon><Stamp /></el-icon>
              <span>核验结果</span>
            </div>
          </div>

          <template v-if="result">
            <div class="result-banner" :class="result.kind">
              <div class="result-icon">
                {{ result.kind === 'success' ? '✓' : result.kind === 'duplicate' ? '!' : '✕' }}
              </div>
              <div class="grow">
                <div class="result-title">{{ resultTitle }}</div>
                <div class="result-msg">{{ result.message }}</div>
              </div>
            </div>

            <!-- 成功：票务详情 -->
            <div v-if="result.kind === 'success' && result.data" class="detail-list">
              <div class="detail-row"><span class="k">电子票号</span><span class="v mono">{{ result.data.ticketNo || '—' }}</span></div>
              <div class="detail-row"><span class="k">活动</span><span class="v">{{ result.data.eventTitle || '—' }}</span></div>
              <div class="detail-row"><span class="k">场次时间</span><span class="v">{{ fmtTime(result.data.sessionStartTime) }}</span></div>
              <div class="detail-row"><span class="k">场地</span><span class="v">{{ result.data.venueName || '—' }}</span></div>
              <div class="detail-row"><span class="k">票种</span><span class="v">{{ result.data.ticketTypeName || '—' }}</span></div>
              <div class="detail-row"><span class="k">持票人</span><span class="v">{{ result.data.participantName || '—' }}</span></div>
              <div class="detail-row">
                <span class="k">支付金额</span>
                <span class="v">{{ result.data.paidAmount != null ? money(result.data.paidAmount) : '免费票' }}</span>
              </div>
              <div class="detail-row"><span class="k">核验时间</span><span class="v">{{ fmtTimeSec(result.data.checkedInAt) }}</span></div>
            </div>

            <!-- 重复核验 -->
            <div v-else-if="result.kind === 'duplicate'" class="detail-list">
              <div class="detail-row"><span class="k">电子票号</span><span class="v mono">{{ result.data?.ticketNo || '—' }}</span></div>
              <div class="detail-row">
                <span class="k">首次核验时间</span>
                <span class="v danger-text">{{ fmtTimeSec(result.data?.firstCheckedInAt) }}</span>
              </div>
              <div class="dup-tip">该票已完成核验，请勿重复放行；如持票人坚持入场，请联系现场负责人处理。</div>
            </div>

            <!-- 错误 -->
            <div v-else class="detail-list">
              <div class="detail-row">
                <span class="k">错误码</span><span class="v mono">{{ result.code ?? '—' }}</span>
              </div>
              <template v-if="result.data?.ticketNo">
                <div class="detail-row"><span class="k">电子票号</span><span class="v mono">{{ result.data.ticketNo }}</span></div>
              </template>
              <template v-if="result.data?.ticketEventTitle">
                <div class="detail-row"><span class="k">实际所属活动</span><span class="v">{{ result.data.ticketEventTitle }}</span></div>
              </template>
              <template v-if="result.data?.ticketSessionStartTime">
                <div class="detail-row"><span class="k">实际场次时间</span><span class="v">{{ fmtTime(result.data.ticketSessionStartTime) }}</span></div>
              </template>
              <div class="dup-tip error-tip">
                {{ result.code === 1008
                  ? '该票属于其他活动/场次，禁止在本场次入场。请引导持票人前往正确场次核验。'
                  : result.code === 1007
                    ? '未找到有效门票：请确认二维码来源是否为官方电子票，或核对票号后重试。'
                    : '核验未通过，请核对场次选择与票据信息后重试。' }}
              </div>
            </div>
          </template>
          <div v-else class="result-empty">
            <div class="empty-orb">🎫</div>
            <p>等待扫码…</p>
            <p class="tiny soft">核验结果会在这里清晰展示，便于现场快速放行</p>
          </div>
        </div>

        <div class="card card-pad recent-card">
          <div class="panel-head">
            <div class="panel-title">
              <el-icon><Clock /></el-icon>
              <span>本次会话核验记录</span>
            </div>
            <span class="tiny soft">共 {{ recent.length }} 条</span>
          </div>
          <div v-if="recent.length" class="recent-list">
            <div v-for="r in recent" :key="r.id" class="recent-item" :class="r.kind">
              <span class="dot" />
              <div class="grow">
                <div class="recent-top">
                  <b class="mono">{{ r.ticketNo || '—' }}</b>
                  <span class="tiny soft">{{ r.time }}</span>
                </div>
                <div class="tiny soft">{{ r.text }}</div>
              </div>
              <span class="chip" :class="r.kind === 'success' ? 'green' : r.kind === 'duplicate' ? 'amber' : 'red'">
                {{ r.kind === 'success' ? '核验成功' : r.kind === 'duplicate' ? '重复核验' : '核验失败' }}
              </span>
            </div>
          </div>
          <el-empty v-else :image-size="56" description="本次操作尚未产生核验记录" />
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { VideoCamera, Refresh, Stamp, Clock } from '@element-plus/icons-vue'
import { BrowserMultiFormatReader, BarcodeFormat, type IScannerControls } from '@zxing/browser'
import { verifierApi } from '@/api'
import { BizError } from '@/api/http'
import type { VerifierSessionView } from '@/api/types'
import { categoryEmoji, fmtRange, fmtTime, fmtTimeSec, money, uid } from '@/utils/format'

const STORAGE_KEY = 'campus_verifier_session'

interface CheckinData {
  result?: string
  message?: string
  ticketNo?: string
  ticketId?: number
  eventId?: number
  eventTitle?: string
  sessionId?: number
  venueId?: number
  venueName?: string
  sessionStartTime?: string
  ticketTypeName?: string
  participantName?: string
  orderId?: number
  paidAmount?: number
  checkedInAt?: string
  firstCheckedInAt?: string
  ticketEventId?: number
  ticketEventTitle?: string
  ticketSessionStartTime?: string
}

interface Outcome {
  kind: 'success' | 'duplicate' | 'error'
  code?: number
  message: string
  data?: CheckinData | null
}

interface RecentItem {
  id: string
  kind: 'success' | 'duplicate' | 'error'
  time: string
  ticketNo: string
  text: string
}

const loading = ref(false)
const sessions = ref<VerifierSessionView[]>([])
const selectedSessionId = ref<number | null>(null)
const currentSession = computed(() => sessions.value.find((s) => s.sessionId === selectedSessionId.value) || null)

const progressPct = computed(() => {
  const s = currentSession.value
  if (!s || s.confirmedCount <= 0) return 0
  return Math.min(100, Math.round((s.checkedInCount / s.confirmedCount) * 100))
})

const videoRef = ref<HTMLVideoElement | null>(null)
const scanning = ref(false)
const starting = ref(false)
const busy = ref(false)
const cameraError = ref('')
const result = ref<Outcome | null>(null)
const recent = ref<RecentItem[]>([])

const manualOpen = ref(false)
const manualInput = ref('')

let reader: BrowserMultiFormatReader | null = null
let controls: IScannerControls | null = null
let lastDecoded = { text: '', at: 0 }
let errorCooldownUntil = 0

const resultTitle = computed(() => {
  if (!result.value) return ''
  if (result.value.kind === 'success') return '核验成功 · 允许入场'
  if (result.value.kind === 'duplicate') return '重复核验 · 禁止再次入场'
  return '核验未通过'
})

function nowTime(): string {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  return `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

function deviceInfo(kind: 'camera' | 'manual'): string {
  if (kind === 'manual') return 'manual-fallback'
  return `web-camera ${navigator.userAgent}`.slice(0, 200)
}

async function loadSessions(manual = false) {
  loading.value = true
  try {
    const list = await verifierApi.sessions()
    sessions.value = list
    const saved = Number(localStorage.getItem(STORAGE_KEY) || 0)
    if (selectedSessionId.value == null || !list.some((s) => s.sessionId === selectedSessionId.value)) {
      selectedSessionId.value = list.some((s) => s.sessionId === saved) ? saved : (list[0]?.sessionId ?? null)
    }
    if (manual) ElMessage.success('场次信息已刷新')
  } catch (e: any) {
    if (!(e instanceof BizError && e.code === 401)) ElMessage.error(e?.message || '加载核验场次失败')
  } finally {
    loading.value = false
  }
}

watch(selectedSessionId, (v) => {
  if (v != null) localStorage.setItem(STORAGE_KEY, String(v))
  stopScan()
  result.value = null
  cameraError.value = ''
  // 切换场次后最近记录仅保留当前场次级上下文，直接清空避免混淆
  recent.value = []
})

function describeCameraError(e: any): string {
  const name = String(e?.name || '')
  if (name === 'NotAllowedError' || name === 'SecurityError') {
    return '摄像头权限被拒绝，请在浏览器地址栏允许摄像头访问后重试'
  }
  if (name === 'NotFoundError' || name === 'DevicesNotFoundError' || name === 'OverconstrainedError') {
    return '未检测到可用摄像头，请连接摄像头或使用手动票号核验'
  }
  if (name === 'NotReadableError' || name === 'TrackStartError') {
    return '摄像头正被其他程序占用，请关闭占用程序后重试'
  }
  if (!window.isSecureContext) {
    return '摄像头仅支持 HTTPS 或 localhost 环境访问，请检查访问地址'
  }
  return e?.message || '无法启动摄像头，请检查设备与浏览器权限'
}

async function startScan() {
  if (!selectedSessionId.value) {
    ElMessage.warning('请先选择核验场次')
    return
  }
  if (scanning.value || starting.value) return
  cameraError.value = ''
  result.value = null
  starting.value = true
  try {
    if (!navigator.mediaDevices?.getUserMedia) {
      throw Object.assign(new Error('当前浏览器不支持摄像头访问'), { name: 'UnsupportedError' })
    }
    const video = videoRef.value
    if (!video) throw new Error('视频预览区域未就绪，请稍后重试')
    if (!reader) {
      reader = new BrowserMultiFormatReader()
      // 仅识别二维码，提升现场扫码速度
      reader.possibleFormats = [BarcodeFormat.QR_CODE]
    }
    scanning.value = true
    await nextTick()
    const ctrl = await reader.decodeFromVideoDevice(undefined, video, (res, _err, c) => {
      controls = c
      if (res) handleDecoded(res.getText())
    })
    // 若启动过程中已被停止（用户点击停止/组件卸载），立即释放
    if (!scanning.value) {
      try { ctrl.stop() } catch { /* ignore */ }
    } else {
      controls = ctrl
    }
  } catch (e: any) {
    scanning.value = false
    controls = null
    cameraError.value = describeCameraError(e)
    ElMessage.warning(cameraError.value)
  } finally {
    starting.value = false
  }
}

function stopScan() {
  scanning.value = false
  try { controls?.stop() } catch { /* ignore */ }
  controls = null
  const v = videoRef.value
  const stream = (v?.srcObject as MediaStream | null) || null
  if (stream && typeof stream.getTracks === 'function') {
    stream.getTracks().forEach((t) => t.stop())
  }
  if (v) v.srcObject = null
}

function handleDecoded(text: string) {
  if (!text || busy.value || !scanning.value) return
  const now = Date.now()
  if (now < errorCooldownUntil) return
  if (lastDecoded.text === text && now - lastDecoded.at < 3000) return
  lastDecoded = { text, at: now }
  submitCheckin({ qrContent: text }, 'camera')
}

function submitManual() {
  const raw = manualInput.value.trim()
  if (!raw) return
  if (!selectedSessionId.value) {
    ElMessage.warning('请先选择核验场次')
    return
  }
  if (busy.value) return
  const payload = raw.startsWith('CAMPUS-TICKET:') ? { qrContent: raw } : { ticketNo: raw }
  submitCheckin(payload, 'manual')
}

async function submitCheckin(payload: { qrContent?: string; ticketNo?: string }, source: 'camera' | 'manual') {
  const sessionId = selectedSessionId.value
  if (!sessionId || busy.value) return
  busy.value = true
  try {
    const data = (await verifierApi.checkin({
      sessionId,
      ...payload,
      deviceInfo: deviceInfo(source)
    })) as CheckinData
    if (source === 'camera') stopScan()
    result.value = { kind: 'success', message: data.message || '核验成功，请入场', data }
    if (currentSession.value) currentSession.value.checkedInCount += 1
    recent.value.unshift({
      id: uid('ck'),
      kind: 'success',
      time: nowTime(),
      ticketNo: data.ticketNo || '',
      text: `${data.eventTitle || '活动'} · ${data.ticketTypeName || '票种'} · ${data.participantName || '持票人'}`
    })
    if (recent.value.length > 15) recent.value.length = 15
    if (source === 'manual') manualInput.value = ''
    ElMessage.success('核验成功，允许入场')
  } catch (e: any) {
    if (e instanceof BizError) {
      if (e.code === 1006) {
        if (source === 'camera') stopScan()
        const dup = (e.data || {}) as CheckinData
        result.value = { kind: 'duplicate', code: e.code, message: e.message, data: dup }
        recent.value.unshift({
          id: uid('ck'),
          kind: 'duplicate',
          time: nowTime(),
          ticketNo: dup.ticketNo || '',
          text: `重复核验，首次核验时间 ${fmtTimeSec(dup.firstCheckedInAt)}`
        })
        if (recent.value.length > 15) recent.value.length = 15
        if (source === 'manual') manualInput.value = ''
        ElMessage.warning('该票已核验，不能重复入场')
      } else if (e.code === 1007 || e.code === 1008) {
        const errData = (e.data || null) as CheckinData | null
        result.value = { kind: 'error', code: e.code, message: e.message, data: errData }
        recent.value.unshift({
          id: uid('ck'),
          kind: 'error',
          time: nowTime(),
          ticketNo: errData?.ticketNo || '',
          text: e.message
        })
        if (recent.value.length > 15) recent.value.length = 15
        if (source === 'manual') manualInput.value = ''
        // 摄像头模式下对同一错误码短暂冷却，避免连续刷屏；继续扫描下一张
        if (source === 'camera') errorCooldownUntil = Date.now() + 2200
        ElMessage.error(e.message || '核验未通过')
      } else if (e.code === 401) {
        // 由全局拦截器跳转登录
      } else {
        ElMessage.error(e.message || '核验失败')
      }
    } else {
      ElMessage.error(e?.message || '核验请求失败，请检查网络')
    }
  } finally {
    busy.value = false
  }
}

onMounted(() => {
  loadSessions()
})

onBeforeUnmount(() => {
  stopScan()
  reader = null
})
</script>

<style scoped>
.session-bar {
  margin-bottom: 18px;
}

.session-pick {
  max-width: 640px;
}

.field-label {
  font-size: 12px;
  font-weight: 700;
  color: var(--muted);
  margin-bottom: 6px;
}

.session-meta {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px dashed var(--line);
}

.meta-main {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.meta-title {
  font-size: 16px;
}

.meta-sub {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  color: var(--muted);
  font-size: 13px;
  margin-top: 4px;
}

.progress-row {
  margin-top: 12px;
  max-width: 560px;
}

.progress-text {
  font-size: 13px;
  margin-bottom: 6px;
}

.verify-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
  gap: 18px;
  align-items: start;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 14px;
}

.panel-title {
  display: flex;
  align-items: center;
  gap: 7px;
  font-weight: 700;
  font-size: 15px;
}

/* ---------------- 扫码区 ---------------- */
.video-wrap {
  position: relative;
  width: 100%;
  aspect-ratio: 4 / 3;
  border-radius: 22px;
  overflow: hidden;
  background: radial-gradient(circle at 30% 20%, #4b4360, #2b2438 70%);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.08);
}

.video-el {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.video-placeholder {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  color: #cbd5e1;
  text-align: center;
  padding: 20px;
}

.ph-icon {
  font-size: 40px;
  filter: drop-shadow(0 6px 16px rgba(0, 0, 0, 0.4));
}

.ph-error {
  color: #fca5a5;
  max-width: 360px;
  font-weight: 600;
}

.scan-frame {
  position: absolute;
  width: 58%;
  aspect-ratio: 1;
  border-radius: 18px;
  box-shadow: 0 0 0 9999px rgba(7, 11, 24, 0.45);
  pointer-events: none;
}

.corner {
  position: absolute;
  width: 26px;
  height: 26px;
  border: 3px solid #d9cff7;
}

.corner.tl { top: -2px; left: -2px; border-right: none; border-bottom: none; border-top-left-radius: 10px; }
.corner.tr { top: -2px; right: -2px; border-left: none; border-bottom: none; border-top-right-radius: 10px; }
.corner.bl { bottom: -2px; left: -2px; border-right: none; border-top: none; border-bottom-left-radius: 10px; }
.corner.br { bottom: -2px; right: -2px; border-left: none; border-top: none; border-bottom-right-radius: 10px; }

.scan-line {
  position: absolute;
  left: 8%;
  right: 8%;
  height: 2px;
  background: linear-gradient(90deg, transparent, #b7adee, #ffc9b8, #b7adee, transparent);
  box-shadow: 0 0 12px rgba(183, 173, 238, 0.9);
  animation: scanMove 2s ease-in-out infinite alternate;
}

@keyframes scanMove {
  from { top: 6%; }
  to { top: 94%; }
}

.video-hint {
  position: absolute;
  bottom: 14px;
  left: 50%;
  transform: translateX(-50%);
  background: rgba(61, 53, 80, 0.72);
  color: #f1edff;
  padding: 4px 14px;
  border-radius: 999px;
  font-size: 12px;
  white-space: nowrap;
}

.scan-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 16px;
}

.fallback {
  margin-top: 14px;
  border-top: 1px dashed var(--line);
  padding-top: 10px;
}

.fallback-toggle {
  border: none;
  background: none;
  padding: 0;
  color: #a79fb8;
  font-size: 12px;
  cursor: pointer;
  text-decoration: underline dotted;
  opacity: 0.8;
}

.fallback-toggle:hover {
  color: var(--brand);
  opacity: 1;
}

.fallback-body {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.fallback-tip {
  margin-top: 6px;
}

/* ---------------- 结果区 ---------------- */
.right-col {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.result-banner {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 16px;
  border-radius: 20px;
}

.result-banner.success {
  background: linear-gradient(135deg, var(--mint-soft), #dcf3e7);
  border: 1px solid #c5ead9;
}

.result-banner.duplicate {
  background: linear-gradient(135deg, var(--butter-soft), #fff1d3);
  border: 1px solid #f7e3ad;
}

.result-banner.error {
  background: linear-gradient(135deg, #fff1f1, #ffe4e5);
  border: 1px solid #f4cdd0;
}

.result-icon {
  width: 50px;
  height: 50px;
  border-radius: 18px;
  display: grid;
  place-items: center;
  font-size: 24px;
  font-weight: 800;
  color: #fff;
  flex-shrink: 0;
  box-shadow: 0 8px 18px rgba(61, 53, 80, 0.12);
}

.result-banner.success .result-icon { background: #3bae86; }
.result-banner.duplicate .result-icon { background: #e0a43b; }
.result-banner.error .result-icon { background: #e07078; }

.result-title {
  font-weight: 800;
  font-size: 16px;
}

.result-banner.success .result-title { color: #1f7a5b; }
.result-banner.duplicate .result-title { color: #8a6220; }
.result-banner.error .result-title { color: #b84a52; }

.result-msg {
  font-size: 13px;
  color: var(--ink-2);
  margin-top: 2px;
  word-break: break-word;
}

.detail-list {
  margin-top: 14px;
}

.detail-row {
  display: flex;
  justify-content: space-between;
  gap: 14px;
  padding: 9px 2px;
  border-bottom: 1px dashed #f0ecf7;
  font-size: 13px;
}

.detail-row:last-child {
  border-bottom: none;
}

.detail-row .k {
  color: var(--muted);
  flex-shrink: 0;
}

.detail-row .v {
  font-weight: 600;
  text-align: right;
  word-break: break-all;
}

.mono {
  font-family: 'JetBrains Mono', 'Consolas', 'Menlo', monospace;
  letter-spacing: 0.02em;
}

.danger-text {
  color: var(--danger);
}

.dup-tip {
  margin-top: 10px;
  padding: 10px 13px;
  border-radius: 14px;
  background: var(--butter-soft);
  color: #8a6220;
  font-size: 12px;
  line-height: 1.6;
}

.error-tip {
  background: #fff1f1;
  color: #b84a52;
}

.result-empty {
  text-align: center;
  padding: 34px 10px 26px;
  color: var(--muted);
}

.empty-orb {
  width: 72px;
  height: 72px;
  margin: 0 auto 10px;
  border-radius: 24px;
  background: var(--brand-soft);
  display: grid;
  place-items: center;
  font-size: 34px;
  opacity: 0.95;
}

/* ---------------- 最近记录 ---------------- */
.recent-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 6px;
  border-bottom: 1px dashed #f0ecf7;
  border-radius: 12px;
}

.recent-item:last-child {
  border-bottom: none;
}

.recent-item:hover {
  background: #fbf9ff;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.recent-item.success .dot { background: #3bae86; }
.recent-item.duplicate .dot { background: #e0a43b; }
.recent-item.error .dot { background: #e07078; }

.recent-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

@media (max-width: 960px) {
  .verify-grid {
    grid-template-columns: 1fr;
  }
}
</style>
