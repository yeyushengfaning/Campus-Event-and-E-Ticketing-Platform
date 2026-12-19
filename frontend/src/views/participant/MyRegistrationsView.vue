<template>
  <div class="page">
    <div class="page-head">
      <div>
        <div class="page-title">我的报名</div>
        <div class="page-sub">电子票、待支付订单、候补排队与退票都在这里管理</div>
      </div>
      <el-button @click="$router.push('/')"><el-icon><Compass /></el-icon> 去发现更多活动</el-button>
    </div>

    <div class="card card-pad">
      <div class="tabs-row">
        <button v-for="t in tabs" :key="t.value" type="button" class="stab" :class="{ active: status === t.value }" @click="switchTab(t.value)">
          {{ t.label }}
        </button>
      </div>

      <div v-loading="loading" style="min-height: 180px">
        <div v-if="!items.length && !loading" class="empty">
          <div style="font-size: 36px; margin-bottom: 8px">🎟️</div>
          <div style="margin-bottom: 14px">{{ status ? '该状态下暂无报名记录' : '你还没有报名任何活动' }}</div>
          <el-button type="primary" @click="$router.push('/')">去发现活动</el-button>
        </div>

        <div v-for="r in items" :key="r.id" class="reg-card" :class="{ muted: ['CANCELLED', 'REFUNDED', 'EXPIRED'].includes(r.status) }">
          <div class="reg-date">
            <b>{{ r.startTime ? fmtTime(r.startTime).slice(5, 10) : '--' }}</b>
            <small>{{ r.startTime ? fmtTime(r.startTime).slice(11) : '待定' }}</small>
          </div>

          <div class="grow reg-main">
            <div class="row wrap" style="gap: 8px">
              <el-tag :type="(REG_STATUS[r.status]?.type as any) || 'info'" effect="light" round>{{ REG_STATUS[r.status]?.label || r.status }}</el-tag>
              <span class="chip gray">{{ r.kind === 'PAID' ? `付费票 ${money(r.price)}` : '免费票' }}</span>
              <span v-if="r.ticketStatus" class="chip" :class="r.ticketStatus === 'USED' ? 'blue' : r.ticketStatus === 'VALID' ? 'green' : 'gray'">
                电子票：{{ TICKET_STATUS[r.ticketStatus]?.label || r.ticketStatus }}
              </span>
              <span class="reg-no">NO. {{ r.registrationNo }}</span>
            </div>
            <h3 class="reg-title" @click="goEvent(r)">{{ r.eventTitle || '活动' }}</h3>
            <div class="reg-meta">
              <span><el-icon><Clock /></el-icon>{{ fmtRange(r.startTime, r.endTime) }}</span>
              <span><el-icon><Location /></el-icon>{{ r.venueName || '场地待定' }}</span>
              <span><el-icon><Ticket /></el-icon>{{ r.ticketTypeName }}</span>
            </div>

            <!-- 状态相关说明 -->
            <div v-if="r.status === 'PENDING_PAYMENT'" class="state-box warn">
              <span>订单号 <b class="mono">{{ r.orderNo }}</b> · 应付 <b>{{ money(r.orderAmount) }}</b></span>
              <span v-if="!isExpired(r)">请在 <b>{{ fmtTime(r.orderExpireAt) }}</b> 前完成支付，超时自动取消</span>
              <span v-else style="color: #c95d66">订单已超时，将很快自动取消并释放名额</span>
            </div>
            <div v-else-if="r.status === 'CONFIRMED'" class="state-box ok">
              <span>票号 <b class="mono">{{ r.ticketNo }}</b></span>
              <span v-if="r.checkedInAt">已于 {{ fmtTimeSec(r.checkedInAt) }} 核验入场</span>
              <span v-else>尚未核验，请凭电子票二维码入场</span>
            </div>
            <div v-else-if="r.status === 'WAITLISTED'" class="state-box info">
              <span>⏳ 候补排队中：该票种当前满额。名额释放后系统会通过站内消息通知你，届时请尽快重新报名（候补不锁定名额，先到先得）。</span>
            </div>
            <div v-else-if="r.status === 'CANCELLED'" class="state-box plain">报名已取消，名额已释放。</div>
            <div v-else-if="r.status === 'REFUNDED'" class="state-box plain">已退票，款项已模拟原路退回。</div>
            <div v-else-if="r.status === 'EXPIRED'" class="state-box plain">订单超时未支付，报名已过期。</div>
          </div>

          <div class="reg-actions">
            <template v-if="r.status === 'PENDING_PAYMENT'">
              <el-button type="primary" :disabled="isExpired(r)" @click="openPay(r)">立即支付 {{ money(r.orderAmount) }}</el-button>
              <el-button v-if="r.cancellable" :loading="busyId === r.id" @click="onCancel(r)">取消报名</el-button>
              <el-button link @click="goEvent(r)">查看活动</el-button>
            </template>
            <template v-else-if="r.status === 'CONFIRMED'">
              <el-button type="primary" @click="openTicket(r)"><el-icon><Ticket /></el-icon> 查看电子票</el-button>
              <el-button v-if="r.refundable" :loading="busyId === r.id" @click="onRefund(r)">申请退票</el-button>
              <el-button v-if="r.cancellable" :loading="busyId === r.id" @click="onCancel(r)">取消报名</el-button>
              <el-button link @click="goEvent(r)">查看活动</el-button>
            </template>
            <template v-else-if="r.status === 'WAITLISTED'">
              <el-button v-if="r.waitlistId" :loading="busyId === r.id" @click="onCancelWaitlist(r)">取消候补</el-button>
              <el-button link @click="goEvent(r)">查看活动</el-button>
            </template>
            <template v-else>
              <el-button @click="goEvent(r)">重新报名</el-button>
            </template>
          </div>
        </div>
      </div>

      <el-pagination
        v-if="total > size"
        layout="prev, pager, next"
        :total="total"
        :page-size="size"
        :current-page="page"
        @current-change="onPage"
      />
    </div>

    <!-- 电子票弹窗 -->
    <el-dialog v-model="ticket.visible" title="电子票" width="440px">
      <div class="ticket-box">
        <div class="ticket-event">{{ ticket.eventTitle }}</div>
        <div class="soft tiny">{{ ticket.ticketTypeName }} · {{ ticket.sessionText }}</div>
        <div class="qr-box" v-if="ticket.qrImageBase64">
          <img :src="ticket.qrImageBase64" alt="电子票二维码" />
        </div>
        <div v-else class="qr-missing">当前电子票不可用（已核验或已作废）</div>
        <div class="ticket-no">{{ ticket.ticketNo || '—' }}</div>
        <div class="note-box">
          <div>📍 {{ ticket.venueName }}</div>
          <div>🎟️ 报名号 {{ ticket.registrationNo }}</div>
          <div v-if="ticket.checkedInAt">✅ 核验时间 {{ fmtTimeSec(ticket.checkedInAt) }}</div>
          <div v-else class="soft">请提前到场，向核验员出示二维码；二维码仅用于本次入场核验，不包含个人隐私信息。</div>
        </div>
      </div>
      <template #footer>
        <el-button @click="ticket.visible = false">关闭</el-button>
        <el-button type="primary" plain :disabled="!ticket.qrContent" @click="copyQr">复制票码</el-button>
      </template>
    </el-dialog>

    <!-- 支付确认弹窗 -->
    <el-dialog v-model="pay.visible" title="确认支付" width="420px" :close-on-click-modal="false">
      <div class="pay-box">
        <div class="pay-amount">{{ money(pay.amount) }}</div>
        <div class="soft tiny">模拟支付 · 点击确认后立即出票</div>
        <div class="divider" />
        <div class="row-between" style="margin-bottom: 8px"><span class="soft">活动</span><b>{{ pay.eventTitle }}</b></div>
        <div class="row-between" style="margin-bottom: 8px"><span class="soft">票种</span><b>{{ pay.ticketTypeName }}</b></div>
        <div class="row-between" style="margin-bottom: 8px"><span class="soft">订单号</span><b class="mono">{{ pay.orderNo }}</b></div>
        <div class="row-between"><span class="soft">支付截止</span><b style="color: #c28a2b">{{ fmtTime(pay.orderExpireAt) }}</b></div>
      </div>
      <template #footer>
        <el-button @click="pay.visible = false">稍后支付</el-button>
        <el-button type="primary" :loading="pay.paying" @click="confirmPay">确认支付 {{ money(pay.amount) }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Compass, Clock, Location, Ticket } from '@element-plus/icons-vue'
import { regApi } from '@/api'
import type { RegistrationView } from '@/api/types'
import { REG_STATUS, TICKET_STATUS, fmtRange, fmtTime, fmtTimeSec, money, uid } from '@/utils/format'

const router = useRouter()

const tabs = [
  { label: '全部', value: '' },
  { label: '待支付', value: 'PENDING_PAYMENT' },
  { label: '已报名', value: 'CONFIRMED' },
  { label: '候补中', value: 'WAITLISTED' }
]

const status = ref('')
const items = ref<RegistrationView[]>([])
const total = ref(0)
const page = ref(1)
const size = 6
const loading = ref(false)
const busyId = ref<number | null>(null)

const ticket = reactive({
  visible: false, eventTitle: '', ticketTypeName: '', sessionText: '', venueName: '',
  registrationNo: '', ticketNo: '', qrImageBase64: '', qrContent: '', checkedInAt: ''
})

const pay = reactive({
  visible: false, paying: false, item: null as RegistrationView | null,
  eventTitle: '', ticketTypeName: '', orderNo: '', amount: 0, orderExpireAt: ''
})

function isExpired(r: RegistrationView) {
  if (!r.orderExpireAt) return false
  return Date.now() > new Date(String(r.orderExpireAt).replace(' ', 'T')).getTime()
}

async function load() {
  loading.value = true
  try {
    const res = await regApi.my({ status: status.value || undefined, page: page.value, size })
    items.value = res.records
    total.value = res.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载报名记录失败')
  } finally {
    loading.value = false
  }
}

function switchTab(v: string) {
  status.value = v
  page.value = 1
  load()
}

function onPage(p: number) {
  page.value = p
  load()
}

function goEvent(r: RegistrationView) {
  router.push(`/events/${r.eventId}`)
}

async function openTicket(r: RegistrationView) {
  try {
    const fresh = await regApi.detail(r.id)
    ticket.eventTitle = fresh.eventTitle || ''
    ticket.ticketTypeName = fresh.ticketTypeName || ''
    ticket.sessionText = fmtRange(fresh.startTime, fresh.endTime)
    ticket.venueName = fresh.venueName || '场地待定'
    ticket.registrationNo = fresh.registrationNo
    ticket.ticketNo = fresh.ticketNo || ''
    ticket.qrImageBase64 = fresh.qrImageBase64 || ''
    ticket.qrContent = fresh.qrContent || ''
    ticket.checkedInAt = fresh.checkedInAt || ''
    ticket.visible = true
  } catch (e: any) {
    ElMessage.error(e.message || '获取电子票失败')
  }
}

async function copyQr() {
  if (!ticket.qrContent) return
  try {
    await navigator.clipboard.writeText(ticket.qrContent)
    ElMessage.success('票码已复制')
  } catch {
    ElMessage.warning('复制失败，请手动长按选择复制')
  }
}

function openPay(r: RegistrationView) {
  pay.item = r
  pay.eventTitle = r.eventTitle || ''
  pay.ticketTypeName = r.ticketTypeName || ''
  pay.orderNo = r.orderNo || ''
  pay.amount = Number(r.orderAmount || 0)
  pay.orderExpireAt = r.orderExpireAt || ''
  pay.visible = true
}

async function confirmPay() {
  if (!pay.item || !pay.orderNo) return
  pay.paying = true
  try {
    const res = await regApi.pay(pay.orderNo, uid('pay'))
    pay.visible = false
    ElMessage.success('支付成功，电子票已生成')
    await load()
    const fresh = await regApi.detail(pay.item.id)
    Object.assign(ticket, {
      visible: true,
      eventTitle: fresh.eventTitle || '',
      ticketTypeName: fresh.ticketTypeName || '',
      sessionText: fmtRange(fresh.startTime, fresh.endTime),
      venueName: fresh.venueName || '场地待定',
      registrationNo: fresh.registrationNo,
      ticketNo: res.ticketNo || fresh.ticketNo || '',
      qrImageBase64: res.qrImageBase64 || fresh.qrImageBase64 || '',
      qrContent: res.qrContent || fresh.qrContent || '',
      checkedInAt: ''
    })
  } catch (e: any) {
    ElMessage.error(e.message || '支付失败')
    await load()
  } finally {
    pay.paying = false
  }
}

async function onCancel(r: RegistrationView) {
  try {
    await ElMessageBox.confirm(
      `确定要取消「${r.eventTitle}」的报名吗？取消后名额将立即释放给其他同学${r.status === 'PENDING_PAYMENT' ? '，待支付订单会一并关闭' : ''}。`,
      '取消报名',
      { type: 'warning', confirmButtonText: '确定取消', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  busyId.value = r.id
  try {
    await regApi.cancel(r.id)
    ElMessage.success('已取消报名，名额已释放')
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '取消失败')
  } finally {
    busyId.value = null
  }
}

async function onCancelWaitlist(r: RegistrationView) {
  if (!r.waitlistId) return
  try {
    await ElMessageBox.confirm('确定要取消候补吗？取消后需要重新排队。', '取消候补', {
      type: 'warning', confirmButtonText: '确定取消', cancelButtonText: '继续等待'
    })
  } catch {
    return
  }
  busyId.value = r.id
  try {
    await regApi.cancelWaitlist(r.waitlistId)
    ElMessage.success('已取消候补')
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '取消候补失败')
  } finally {
    busyId.value = null
  }
}

async function onRefund(r: RegistrationView) {
  let reason = ''
  try {
    const res = await ElMessageBox.prompt(
      `将退回 ${money(r.orderAmount)}，退票后电子票立即作废、名额释放，且不可恢复。请填写退票原因（选填）：`,
      '申请退票',
      {
        confirmButtonText: '确认退票',
        cancelButtonText: '暂不退票',
        inputPlaceholder: '例如：行程冲突',
        inputValue: '',
        inputValidator: () => true
      }
    )
    reason = (res as any).value || ''
  } catch {
    return
  }
  busyId.value = r.id
  try {
    const res = await regApi.refund(r.id, reason || '个人原因')
    ElMessage.success(res.message || `退票成功，已退款 ${money(res.amount)}`)
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '退票失败')
  } finally {
    busyId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.tabs-row {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.stab {
  border: 1px solid var(--line);
  background: #fff;
  padding: 7px 18px;
  border-radius: 999px;
  font-weight: 600;
  font-size: 13px;
  color: var(--ink-2);
  cursor: pointer;
  transition: all 0.16s;
}

.stab:hover {
  border-color: rgba(123, 108, 217, 0.45);
  color: var(--brand);
  background: var(--brand-soft);
}

.stab.active {
  background: var(--brand);
  border-color: var(--brand);
  color: #fff;
  box-shadow: 0 6px 14px rgba(123, 108, 217, 0.26);
}

.reg-card {
  display: flex;
  gap: 16px;
  padding: 20px;
  border-radius: 24px;
  border: 1px solid rgba(123, 108, 217, 0.08);
  background: var(--card);
  box-shadow: var(--shadow);
  margin-bottom: 14px;
  transition: box-shadow 0.18s, border-color 0.18s, transform 0.18s;
  align-items: flex-start;
}

.reg-card:hover {
  border-color: rgba(123, 108, 217, 0.3);
  box-shadow: var(--shadow-lg);
  transform: translateY(-2px);
}

.reg-card.muted {
  background: #fbf9fe;
  box-shadow: none;
}

.reg-card.muted:hover {
  transform: none;
  box-shadow: var(--shadow);
}

.reg-card.muted .reg-title,
.reg-card.muted .reg-date b {
  color: var(--muted);
}

.reg-date {
  width: 66px;
  height: 66px;
  border-radius: 20px;
  background: linear-gradient(135deg, var(--brand-soft), #f7efff);
  color: var(--brand-dark);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  line-height: 1.3;
}

.reg-date b {
  font-size: 16px;
}

.reg-date small {
  font-size: 12px;
}

.reg-main {
  min-width: 0;
}

.reg-no {
  font-size: 11px;
  color: #a79fb8;
  font-family: Consolas, monospace;
  background: #f8f5fd;
  padding: 2px 8px;
  border-radius: 999px;
}

.reg-title {
  font-size: 17px;
  font-weight: 700;
  margin-top: 8px;
  cursor: pointer;
}

.reg-title:hover {
  color: var(--brand);
}

.reg-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 18px;
  color: var(--ink-2);
  font-size: 13px;
  margin-top: 6px;
}

.reg-meta span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.reg-meta .el-icon {
  color: var(--brand);
}

.state-box {
  margin-top: 10px;
  padding: 9px 13px;
  border-radius: 14px;
  font-size: 12px;
  line-height: 1.7;
  display: flex;
  flex-wrap: wrap;
  gap: 4px 16px;
}

.state-box.warn {
  background: var(--butter-soft);
  color: #9a6b1f;
}

.state-box.ok {
  background: var(--mint-soft);
  color: #1f7a5b;
}

.state-box.info {
  background: var(--lilac-soft);
  color: #5a4aae;
}

.state-box.plain {
  background: #f6f3fa;
  color: #6f6785;
}

.mono {
  font-family: Consolas, monospace;
}

.reg-actions {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  flex-shrink: 0;
  min-width: 132px;
}

.reg-actions .el-button {
  margin-left: 0;
}

/* 弹窗 */
.ticket-box {
  text-align: center;
}

.ticket-event {
  font-size: 17px;
  font-weight: 800;
}

.qr-box {
  width: 196px;
  height: 196px;
  margin: 14px auto 8px;
  padding: 10px;
  border-radius: 20px;
  border: 1px dashed rgba(123, 108, 217, 0.4);
  background: var(--brand-soft);
  box-shadow: 0 10px 22px rgba(123, 108, 217, 0.12);
}

.qr-box img {
  width: 100%;
  height: 100%;
  display: block;
  border-radius: 12px;
  background: #fff;
}

.qr-missing {
  margin: 20px auto;
  padding: 26px 12px;
  border-radius: 18px;
  background: #f6f3fa;
  color: var(--muted);
  max-width: 260px;
}

.ticket-no {
  font-family: Consolas, monospace;
  font-weight: 700;
  letter-spacing: 0.08em;
  display: inline-block;
  padding: 3px 12px;
  border-radius: 999px;
  background: var(--brand-soft);
  color: var(--brand-dark);
}

.note-box {
  margin-top: 12px;
  text-align: left;
  background: #fbf9fe;
  border: 1px dashed rgba(123, 108, 217, 0.24);
  border-radius: 16px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
  color: var(--ink-2);
}

.pay-box {
  background: #fbf9fe;
  border-radius: 20px;
  padding: 18px;
}

.pay-amount {
  font-size: 30px;
  font-weight: 800;
  color: #d97757;
  text-align: center;
  line-height: 1.2;
}

.pay-box > .soft.tiny {
  text-align: center;
  margin-top: 4px;
}

@media (max-width: 860px) {
  .reg-card {
    flex-wrap: wrap;
  }
  .reg-actions {
    flex-direction: row;
    flex-wrap: wrap;
    width: 100%;
  }
}
</style>
