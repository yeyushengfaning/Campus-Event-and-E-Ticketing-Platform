<template>
  <div class="page" v-loading="loading">
    <div class="back-row">
      <el-button link @click="$router.push('/')"><el-icon><ArrowLeft /></el-icon> 返回活动列表</el-button>
    </div>

    <template v-if="event">
      <!-- 头图 -->
      <section class="banner card" :class="{ 'has-cover': !!event.coverUrl }" :style="bannerStyle">
        <img v-if="event.coverUrl" :src="event.coverUrl" class="banner-img" :alt="event.title" />
        <div class="banner-inner">
          <div class="row wrap" style="gap: 8px">
            <span class="banner-chip">{{ categoryEmoji(event.category) }} {{ event.category }}</span>
            <span v-if="event.status === 'OFFLINE'" class="banner-chip danger">已下架</span>
            <span v-else-if="event.status === 'FINISHED'" class="banner-chip dark">已结束</span>
          </div>
          <h1>{{ event.title }}</h1>
          <div class="banner-meta">
            <span><el-icon><User /></el-icon>{{ event.organizerOrgName || event.organizerName || '校园组织' }}</span>
            <span v-if="event.organizerContact"><el-icon><Phone /></el-icon>{{ event.organizerContact }}</span>
            <span v-if="event.location"><el-icon><Location /></el-icon>{{ event.location }}</span>
          </div>
          <div class="row wrap" style="gap: 6px; margin-top: 12px" v-if="tagsOf(event.tags).length">
            <span v-for="t in tagsOf(event.tags)" :key="t" class="banner-tag"># {{ t }}</span>
          </div>
        </div>
      </section>

      <div class="layout">
        <div class="main-col">
          <!-- 活动介绍 -->
          <section class="card card-pad">
            <h2 class="sec-title">活动介绍</h2>
            <p class="text-block">{{ event.description || '主办方暂未填写活动介绍。' }}</p>
            <template v-if="event.notice">
              <div class="divider" />
              <h2 class="sec-title">参与须知</h2>
              <p class="text-block notice">{{ event.notice }}</p>
            </template>
          </section>

          <!-- 场次与票种 -->
          <section class="card card-pad">
            <div class="row-between">
              <h2 class="sec-title" style="margin-bottom: 0">场次与票种</h2>
              <span class="soft tiny">名额实时更新 · 每人每票种限购</span>
            </div>
            <div v-if="!event.sessions.length" class="empty">主办方暂未公布场次，敬请期待</div>
            <div v-for="s in event.sessions" :key="s.id" class="session">
              <div class="session-head">
                <div class="date-badge">
                  <b>{{ fmtTime(s.startTime).slice(5, 10) }}</b>
                  <small>{{ weekday(s.startTime) }}</small>
                </div>
                <div class="grow">
                  <div class="session-time">{{ fmtRange(s.startTime, s.endTime) }}</div>
                  <div class="soft tiny" style="margin-top: 3px">
                    <el-icon style="vertical-align: -2px"><Location /></el-icon>
                    {{ s.venueName }}<template v-if="s.venueLocation"> · {{ s.venueLocation }}</template>
                  </div>
                </div>
                <div class="session-tags">
                  <span v-if="deadlinePassed(s)" class="chip gray">报名已截止</span>
                  <span v-else class="chip green">报名截止 {{ fmtTime(s.registrationDeadline) }}</span>
                </div>
              </div>

              <div class="ticket-list">
                <div v-for="t in s.ticketTypes" :key="t.id" class="ticket-row">
                  <div class="grow">
                    <div class="row wrap" style="gap: 8px">
                      <b class="ticket-name">{{ t.name }}</b>
                      <span class="chip" :class="t.kind === 'PAID' ? 'amber' : 'green'">{{ t.kind === 'PAID' ? '付费票' : '免费票' }}</span>
                      <span v-if="t.remainingQuota <= 0" class="chip red">已满额</span>
                      <span v-else-if="t.remainingQuota / t.totalQuota <= 0.15" class="chip amber">名额紧张</span>
                    </div>
                    <div class="soft tiny" style="margin-top: 6px">
                      每人限购 {{ t.maxPerUser }} 张 · 剩余 <b :style="{ color: t.remainingQuota > 0 ? '#2e9c74' : '#d9636b' }">{{ Math.max(t.remainingQuota, 0) }}</b> / {{ t.totalQuota }}
                    </div>
                    <div class="mini-bar"><i :style="{ width: Math.max(0, Math.round(t.remainingQuota / t.totalQuota * 100)) + '%' }" :class="{ low: t.remainingQuota / t.totalQuota <= 0.15 }" /></div>
                  </div>
                  <div class="ticket-right">
                    <div class="ticket-price" :class="{ free: t.kind === 'FREE' || Number(t.price) === 0 }">{{ money(t.price) }}</div>
                    <template v-if="event.status === 'PUBLISHED' && !deadlinePassed(s)">
                      <el-button
                        v-if="t.remainingQuota > 0"
                        type="primary"
                        :loading="busyKey === `reg-${t.id}`"
                        :disabled="!!busyKey"
                        @click="onRegister(s, t)"
                      >{{ t.kind === 'PAID' ? '立即报名 · 选座付费' : '立即报名' }}</el-button>
                      <el-button
                        v-else
                        type="warning"
                        plain
                        :loading="busyKey === `wl-${t.id}`"
                        :disabled="!!busyKey"
                        @click="onWaitlist(s, t)"
                      >名额已满 · 加入候补</el-button>
                    </template>
                    <el-button v-else disabled>{{ event.status !== 'PUBLISHED' ? '暂不可报名' : '报名已截止' }}</el-button>
                  </div>
                </div>
              </div>
            </div>
          </section>
        </div>

        <!-- 右侧提示 -->
        <aside class="side-col">
          <section class="card card-pad side-card">
            <h3 class="side-title">🎫 报名流程</h3>
            <ol class="steps">
              <li><b>选择场次票种</b><span>免费票报名成功立即出票；付费票先锁定名额再支付</span></li>
              <li><b>获取电子票</b><span>在「我的报名」查看二维码与票号</span></li>
              <li><b>现场核验入场</b><span>凭电子票二维码或票号由核验员扫码入场</span></li>
            </ol>
            <div class="divider" />
            <div class="side-tip">
              <b>报名冲突提醒：</b>同一时间段只能报名一场活动，重复报名同一场次会被拦截；满额后可加入候补，名额释放会通过站内消息通知。
            </div>
          </section>

          <section class="card card-pad ai-card">
            <div class="row" style="gap: 10px">
              <span class="ai-ico"><el-icon><MagicStick /></el-icon></span>
              <div>
                <b>让 AI 帮你规划</b>
                <div class="tiny soft">推荐不冲突的活动组合，对话式完成报名</div>
              </div>
            </div>
            <el-button style="width: 100%; margin-top: 14px" @click="$router.push({ path: '/agent', query: { q: `我想了解「${event.title}」并报名` } })">打开 AI 报名助手</el-button>
          </section>

          <section class="card card-pad side-card">
            <div class="row-between">
              <span class="soft">已报名？</span>
              <el-button link type="primary" @click="$router.push('/my/registrations')">前往我的报名 →</el-button>
            </div>
          </section>
        </aside>
      </div>
    </template>

    <div v-else-if="!loading" class="card empty">
      <div style="font-size: 36px; margin-bottom: 8px">🔍</div>
      <div>{{ errorMsg || '活动不存在或尚未发布' }}</div>
      <el-button style="margin-top: 14px" @click="$router.push('/')">返回活动列表</el-button>
    </div>

    <!-- 结果弹窗 -->
    <el-dialog v-model="result.visible" :title="resultTitle" width="460px" :close-on-click-modal="false" @closed="onResultClosed">
      <!-- 出票成功 -->
      <template v-if="result.kind === 'ticket'">
        <div class="ticket-success">
          <div class="success-ring">✓</div>
          <div class="success-title">报名成功，电子票已生成</div>
          <div class="success-sub">{{ result.title }}</div>
          <div class="qr-box" v-if="result.qrImageBase64">
            <img :src="result.qrImageBase64" alt="电子票二维码" />
          </div>
          <div class="ticket-no">{{ result.ticketNo }}</div>
          <div class="note-box">
            <div>🎟️ {{ result.ticketTypeName }}</div>
            <div>📅 {{ result.timeText }}</div>
            <div>📍 {{ result.venueName }}</div>
          </div>
          <div class="soft tiny" style="margin-top: 12px">请提前到场，向核验员出示二维码或票号入场；一人一票，核验后不可重复入场。</div>
        </div>
      </template>

      <!-- 待支付订单 -->
      <template v-else-if="result.kind === 'order'">
        <div class="order-box">
          <div class="row-between">
            <span class="soft">报名场次</span>
            <b>{{ result.timeText }}</b>
          </div>
          <div class="row-between">
            <span class="soft">票种</span>
            <b>{{ result.ticketTypeName }}</b>
          </div>
          <div class="row-between">
            <span class="soft">订单号</span>
            <b class="mono">{{ result.orderNo }}</b>
          </div>
          <div class="row-between">
            <span class="soft">应付金额</span>
            <b class="amount">{{ money(result.orderAmount) }}</b>
          </div>
          <div class="row-between">
            <span class="soft">支付截止</span>
            <b style="color: #c28a2b">{{ fmtTime(result.orderExpireAt) }}</b>
          </div>
        </div>
        <div class="soft tiny" style="margin-top: 12px">名额已为你暂时锁定，请在截止时间前完成支付；超时订单将自动取消并释放名额。</div>
      </template>

      <!-- 候补成功 -->
      <template v-else-if="result.kind === 'waitlist'">
        <div class="ticket-success">
          <div class="success-ring amber">⏳</div>
          <div class="success-title">已加入候补队列</div>
          <div class="success-sub">{{ result.title }}</div>
          <div class="waitlist-pos">当前排在第 <b>{{ result.position }}</b> 位</div>
          <div class="soft tiny" style="margin-top: 8px; line-height: 1.8">
            有报名取消或退票释放名额时，系统会按候补顺序通过站内消息通知你，届时请尽快回到活动页报名。候补不锁定名额，先到先得。
          </div>
        </div>
      </template>

      <template #footer>
        <template v-if="result.kind === 'order'">
          <el-button @click="result.visible = false">稍后支付</el-button>
          <el-button type="primary" :loading="result.paying" @click="payNow">立即支付 {{ money(result.orderAmount) }}</el-button>
        </template>
        <template v-else-if="result.kind === 'ticket'">
          <el-button @click="result.visible = false">继续浏览</el-button>
          <el-button type="primary" @click="goMy">查看我的报名</el-button>
        </template>
        <template v-else>
          <el-button @click="result.visible = false">知道了</el-button>
          <el-button type="primary" @click="goMy">查看我的报名</el-button>
        </template>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, User, Phone, Location, MagicStick } from '@element-plus/icons-vue'
import { eventApi, regApi } from '@/api'
import type { EventDetailView, SessionView, TicketTypeView } from '@/api/types'
import { categoryEmoji, fmtRange, fmtTime, money, tagsOf, uid } from '@/utils/format'

const route = useRoute()
const router = useRouter()

const event = ref<EventDetailView | null>(null)
const loading = ref(true)
const errorMsg = ref('')
const busyKey = ref('')

interface ResultState {
  visible: boolean
  kind: 'ticket' | 'order' | 'waitlist'
  title: string
  timeText: string
  venueName: string
  ticketTypeName: string
  ticketNo: string
  qrImageBase64: string
  orderNo: string
  orderAmount: number
  orderExpireAt: string
  registrationId: number | null
  position: number
  paying: boolean
}

const result = reactive<ResultState>({
  visible: false, kind: 'ticket', title: '', timeText: '', venueName: '', ticketTypeName: '',
  ticketNo: '', qrImageBase64: '', orderNo: '', orderAmount: 0, orderExpireAt: '',
  registrationId: null, position: 0, paying: false
})

const BANNER_PALETTES: Record<string, string> = {
  讲座: 'linear-gradient(120deg, #e6f4fb, #e5f7ef)',
  演出: 'linear-gradient(120deg, #fff1e6, #ffe4dc 55%, #fff4d9)',
  竞赛: 'linear-gradient(120deg, #f1ecff, #ffebe4)',
  社团: 'linear-gradient(120deg, #fff8e1, #ffefe6)',
  体育: 'linear-gradient(120deg, #e9f8f1, #e6f4fb)'
}

const bannerStyle = computed(() => ({
  background: event.value?.coverUrl
    ? '#4a3c6b'
    : (BANNER_PALETTES[event.value?.category || ''] || 'linear-gradient(120deg, #f1ecff, #fff1e6)')
}))
const resultTitle = computed(() => {
  if (result.kind === 'ticket') return '电子票'
  if (result.kind === 'order') return '确认订单'
  return '候补排队'
})

function weekday(v?: string) {
  if (!v) return ''
  const d = new Date(String(v).replace(' ', 'T'))
  if (Number.isNaN(d.getTime())) return ''
  return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()]
}

function deadlinePassed(s: SessionView) {
  if (!s.registrationDeadline) return false
  const t = new Date(String(s.registrationDeadline).replace(' ', 'T')).getTime()
  return Date.now() > t
}

async function load() {
  loading.value = true
  errorMsg.value = ''
  try {
    event.value = await eventApi.detail(String(route.params.id))
  } catch (e: any) {
    event.value = null
    errorMsg.value = e.message || '加载活动失败'
  } finally {
    loading.value = false
  }
}

function sessionText(s: SessionView) {
  return fmtRange(s.startTime, s.endTime)
}

async function onRegister(s: SessionView, t: TicketTypeView) {
  busyKey.value = `reg-${t.id}`
  try {
    const res = await regApi.register({ sessionId: s.id, ticketTypeId: t.id, idempotencyKey: uid('reg') })
    await load()
    result.title = event.value?.title || ''
    result.timeText = sessionText(s)
    result.venueName = s.venueName || ''
    result.ticketTypeName = t.name
    result.registrationId = res.registrationId
    if (res.status === 'CONFIRMED') {
      result.kind = 'ticket'
      result.ticketNo = res.ticketNo || ''
      result.qrImageBase64 = res.qrImageBase64 || ''
      result.visible = true
      ElMessage.success('报名成功，电子票已生成')
    } else if (res.status === 'PENDING_PAYMENT') {
      result.kind = 'order'
      result.orderNo = res.orderNo || ''
      result.orderAmount = Number(res.orderAmount || 0)
      result.orderExpireAt = res.orderExpireAt || ''
      result.visible = true
    } else {
      ElMessage.warning(res.message || '报名请求已受理')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '报名失败')
  } finally {
    busyKey.value = ''
  }
}

async function payNow() {
  if (!result.orderNo) return
  result.paying = true
  try {
    const pay = await regApi.pay(result.orderNo, uid('pay'))
    result.kind = 'ticket'
    result.ticketNo = pay.ticketNo || ''
    result.qrImageBase64 = pay.qrImageBase64 || ''
    ElMessage.success('支付成功，电子票已生成')
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '支付失败')
    await load()
  } finally {
    result.paying = false
  }
}

async function onWaitlist(s: SessionView, t: TicketTypeView) {
  busyKey.value = `wl-${t.id}`
  try {
    const res = await regApi.joinWaitlist({ sessionId: s.id, ticketTypeId: t.id })
    result.kind = 'waitlist'
    result.title = event.value?.title || ''
    result.timeText = sessionText(s)
    result.venueName = s.venueName || ''
    result.ticketTypeName = t.name
    result.position = res.position
    result.registrationId = res.registrationId ?? null
    result.visible = true
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '加入候补失败')
  } finally {
    busyKey.value = ''
  }
}

function goMy() {
  result.visible = false
  router.push('/my/registrations')
}

function onResultClosed() {
  result.paying = false
}

onMounted(load)
</script>

<style scoped>
.back-row {
  margin-bottom: 14px;
}

.banner {
  position: relative;
  overflow: hidden;
  color: var(--ink);
  min-height: 200px;
  border-radius: 28px;
  border: 1px solid rgba(255, 255, 255, 0.85);
  box-shadow: 0 18px 42px rgba(123, 108, 217, 0.14);
}

.banner.has-cover {
  color: #ffffff;
}

.banner-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0.45;
}

.banner-inner {
  position: relative;
  padding: 34px 34px 30px;
  background: transparent;
}

.banner.has-cover .banner-inner {
  background: linear-gradient(180deg, rgba(36, 30, 68, 0.25), rgba(36, 30, 68, 0.62));
}

.banner-chip {
  display: inline-block;
  padding: 4px 13px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.82);
  color: #6b5fc7;
  font-size: 12px;
  font-weight: 700;
  box-shadow: 0 4px 12px rgba(61, 53, 80, 0.08);
}

.banner-chip.danger {
  background: #ffe9ea;
  color: #c95d66;
}

.banner-chip.dark {
  background: rgba(61, 53, 80, 0.72);
  color: #ffffff;
}

.banner.has-cover .banner-chip {
  background: rgba(255, 255, 255, 0.2);
  color: #ffffff;
  box-shadow: none;
  backdrop-filter: blur(4px);
}

.banner h1 {
  font-size: 32px;
  font-weight: 800;
  margin-top: 14px;
  max-width: 820px;
  color: inherit;
}

.banner.has-cover h1 {
  text-shadow: 0 2px 12px rgba(0, 0, 0, 0.2);
}

.banner-meta {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  margin-top: 14px;
  font-size: 13px;
  color: #6b6382;
}

.banner.has-cover .banner-meta {
  color: rgba(255, 255, 255, 0.9);
}

.banner-meta span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.banner-tag {
  font-size: 12px;
  background: rgba(255, 255, 255, 0.72);
  color: #6b5fc7;
  padding: 3px 11px;
  border-radius: 999px;
  font-weight: 600;
}

.banner.has-cover .banner-tag {
  background: rgba(255, 255, 255, 0.16);
  color: #ffffff;
}

.layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 20px;
  margin-top: 20px;
  align-items: start;
}

.main-col {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.side-col {
  display: flex;
  flex-direction: column;
  gap: 16px;
  position: sticky;
  top: 86px;
}

.sec-title {
  font-size: 18px;
  font-weight: 800;
  color: var(--ink);
  margin-bottom: 12px;
}

.text-block {
  color: var(--ink-2);
  line-height: 1.85;
  white-space: pre-wrap;
}

.text-block.notice {
  background: var(--butter-soft);
  border: 1px solid var(--butter);
  border-radius: 16px;
  padding: 12px 14px;
  color: #8a6420;
  font-size: 13px;
}

.session {
  border: 1px solid #f0ebf8;
  border-radius: 22px;
  padding: 18px;
  margin-top: 14px;
  background: #fdfbff;
}

.session-head {
  display: flex;
  align-items: center;
  gap: 14px;
  padding-bottom: 12px;
  border-bottom: 1px dashed #e7e1f2;
}

.date-badge {
  width: 56px;
  height: 56px;
  border-radius: 16px;
  background: linear-gradient(135deg, #efe9ff, #fff1e6);
  color: #6b5fc7;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  line-height: 1.2;
  flex-shrink: 0;
}

.date-badge b {
  font-size: 15px;
}

.date-badge small {
  font-size: 11px;
}

.session-time {
  font-weight: 700;
  font-size: 15px;
  color: var(--ink);
}

.ticket-list {
  display: flex;
  flex-direction: column;
}

.ticket-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 4px 12px;
  border-bottom: 1px solid #f4f0fa;
}

.ticket-row:last-child {
  border-bottom: none;
  padding-bottom: 2px;
}

.ticket-name {
  font-size: 15px;
  color: var(--ink);
}

.mini-bar {
  height: 7px;
  border-radius: 999px;
  background: #f1edf9;
  overflow: hidden;
  margin-top: 8px;
  max-width: 280px;
}

.mini-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #b8a9f0, #7b6cd9);
  border-radius: 999px;
}

.mini-bar i.low {
  background: linear-gradient(90deg, #ffd9a8, #e0a43b);
}

.ticket-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 8px;
  flex-shrink: 0;
}

.ticket-price {
  font-size: 19px;
  font-weight: 800;
  color: #c28a2b;
  line-height: 1.1;
}

.ticket-price.free {
  color: #2e9c74;
  font-size: 16px;
}

.side-title {
  font-size: 15px;
  font-weight: 800;
  color: var(--ink);
  margin-bottom: 12px;
}

.steps {
  margin: 0;
  padding-left: 18px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.steps li b {
  display: block;
  font-size: 13px;
  color: var(--ink);
}

.steps li span {
  color: var(--muted);
  font-size: 12px;
  line-height: 1.6;
}

.side-tip {
  font-size: 12px;
  color: var(--muted);
  line-height: 1.75;
}

.ai-card {
  background: linear-gradient(135deg, #f3eeff, #fff4ec);
  border: 1px solid rgba(123, 108, 217, 0.12);
}

.ai-ico {
  width: 40px;
  height: 40px;
  border-radius: 14px;
  background: linear-gradient(135deg, #ffc9b8, #d9cff7);
  color: #4a3c6b;
  display: grid;
  place-items: center;
  font-size: 19px;
  flex-shrink: 0;
}

/* 弹窗 */
.ticket-success {
  text-align: center;
  padding: 4px 6px 0;
}

.success-ring {
  width: 58px;
  height: 58px;
  border-radius: 50%;
  background: #e4f7ee;
  color: #2e9c74;
  display: grid;
  place-items: center;
  font-size: 28px;
  font-weight: 800;
  margin: 0 auto 12px;
}

.success-ring.amber {
  background: #fff3d9;
  color: #c28a2b;
}

.success-title {
  font-size: 18px;
  font-weight: 800;
  color: var(--ink);
}

.success-sub {
  color: var(--muted);
  margin-top: 4px;
  font-size: 13px;
}

/* 轻微票根暗示：二维码区用虚线边框 + 淡紫底，不做齿孔 */
.qr-box {
  width: 196px;
  height: 196px;
  margin: 16px auto 8px;
  padding: 10px;
  border-radius: 22px;
  border: 1.5px dashed rgba(123, 108, 217, 0.35);
  background: linear-gradient(180deg, #fbf9ff, #fff8f3);
  box-shadow: inset 0 0 0 6px #ffffff, 0 10px 24px rgba(123, 108, 217, 0.12);
}

.qr-box img {
  width: 100%;
  height: 100%;
  display: block;
  border-radius: 12px;
}

.ticket-no {
  font-family: 'SFMono-Regular', Consolas, monospace;
  font-weight: 700;
  letter-spacing: 0.1em;
  font-size: 15px;
  color: var(--ink);
  padding-top: 6px;
}

.note-box {
  margin-top: 14px;
  text-align: left;
  background: #faf7ff;
  border: 1px dashed rgba(123, 108, 217, 0.28);
  border-radius: 16px;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
  color: var(--ink-2);
}

.order-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #faf7ff;
  border: 1px dashed rgba(123, 108, 217, 0.24);
  border-radius: 18px;
  padding: 16px 18px;
}

.order-box .amount {
  color: #c28a2b;
  font-size: 20px;
}

.mono {
  font-family: Consolas, monospace;
}

.waitlist-pos {
  margin-top: 16px;
  font-size: 15px;
}

.waitlist-pos b {
  font-size: 26px;
  color: #c28a2b;
  margin: 0 2px;
}

@media (max-width: 980px) {
  .layout {
    grid-template-columns: 1fr;
  }
  .side-col {
    position: static;
  }
  .banner h1 {
    font-size: 23px;
  }
  .banner-inner {
    padding: 22px 20px;
  }
  .ticket-row {
    flex-wrap: wrap;
  }
  .ticket-right {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
    width: 100%;
  }
}
</style>
