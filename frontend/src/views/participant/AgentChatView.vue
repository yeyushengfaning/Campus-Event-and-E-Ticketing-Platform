<template>
  <div class="agent">
    <!-- 左侧会话列表（桌面端） -->
    <aside class="conv-side card">
      <AgentConversationList
        :conversations="conversations"
        :active-id="activeId"
        @create="createNew"
        @select="selectConversation"
        @remove="removeConversation"
      />
    </aside>

    <!-- 聊天主区 -->
    <section class="chat card">
      <header class="chat-head">
        <button type="button" class="conv-toggle" @click="convDrawer = true">
          <el-icon><Expand /></el-icon>
        </button>
        <div class="bot-avatar"><el-icon><MagicStick /></el-icon></div>
        <div class="grow">
          <div class="bot-name">AI 活动报名助手</div>
          <div class="bot-sub">基于真实活动数据回答问题 · 所有报名都需你二次确认</div>
        </div>
        <el-button size="small" @click="openToolLogs">
          <el-icon><Memo /></el-icon> 工具调用日志
        </el-button>
      </header>

      <!-- 消息区 -->
      <div ref="bodyRef" class="chat-body" @scroll="onScroll">
        <!-- 欢迎页 -->
        <div v-if="!messages.length" class="welcome">
          <div class="welcome-ico"><el-icon><MagicStick /></el-icon></div>
          <h2>你好，{{ auth.displayName }}！我是你的活动报名助手</h2>
          <p class="soft">我只会根据平台里真实的活动、场次、票种与余票信息来回答，不会编造数据；推荐多个活动时会帮你避开时间冲突。</p>
          <div class="suggest">
            <button v-for="s in suggestions" :key="s" type="button" class="suggest-btn" @click="send(s)">
              <span>{{ s }}</span>
              <el-icon><ArrowRight /></el-icon>
            </button>
          </div>
          <div class="welcome-note">
            <b>安全机制：</b>当你让我报名时，我只会生成一条「待确认报名」；你核对场次、票种、价格与名额后点击「确认报名」，系统才会在锁保护下真正为你报名出票。
          </div>
        </div>

        <!-- 消息列表 -->
        <div v-for="m in messages" :key="m.id" class="msg-row" :class="m.role">
          <div class="msg-avatar" v-if="m.role === 'assistant'"><el-icon><MagicStick /></el-icon></div>
          <div class="msg-bubble" :class="{ error: m.error }">
            <template v-if="m.role === 'user'">
              <div class="user-text">{{ m.content }}</div>
            </template>
            <template v-else>
              <div class="md" v-html="renderMd(m.content)"></div>
              <span v-if="m.streaming && !m.content" class="typing"><i /><i /><i /></span>
              <span v-if="m.streaming && m.content" class="cursor" />
              <div v-if="m.toolsUsed && m.toolsUsed.length" class="tools-used">
                <span v-for="t in m.toolsUsed" :key="t" class="tool-chip">
                  <el-icon><Connection /></el-icon>{{ TOOL_LABEL[t] || t }}
                </span>
              </div>
            </template>
          </div>
        </div>
      </div>

      <!-- 待确认操作面板 -->
      <transition name="fade">
        <div v-if="pending.length" class="pending-dock">
          <div class="pending-title">
            <span class="chip amber">🔔 待确认报名</span>
            <span class="soft tiny">共 {{ pending.length }} 项 · 确认前不会占用你的报名名额</span>
          </div>
          <div v-for="p in pending" :key="p.id" class="pending-card">
            <div class="grow">
              <div class="row wrap" style="gap: 8px">
                <b>{{ p.eventTitle || '活动' }}</b>
                <span class="chip" :class="p.kind === 'PAID' ? 'amber' : 'green'">{{ p.kind === 'PAID' ? `付费票 ${money(p.price)}` : '免费票' }}</span>
                <span v-if="isPendingExpired(p)" class="chip red">已过期</span>
              </div>
              <div class="pending-meta">
                <span>📅 {{ fmtRange(p.startTime, p.endTime) }}</span>
                <span>📍 {{ p.venueName || '场地待定' }}</span>
                <span>🎟️ {{ p.ticketTypeName }}</span>
                <span>余量 {{ p.remainingQuota ?? '—' }}</span>
              </div>
              <div class="soft tiny" style="margin-top: 4px">请在 {{ fmtTime(p.expiresAt) }} 前确认，逾期自动失效</div>
            </div>
            <div class="pending-actions">
              <el-button type="primary" :loading="confirmingId === p.id" :disabled="!!confirmingId || isPendingExpired(p)" @click="confirmPending(p)">确认报名</el-button>
              <el-button :disabled="confirmingId === p.id" @click="cancelPending(p)">取消</el-button>
            </div>
          </div>
        </div>
      </transition>

      <!-- 输入区 -->
      <footer class="composer">
        <div class="composer-box">
          <el-input
            ref="inputRef"
            v-model="input"
            type="textarea"
            :autosize="{ minRows: 1, maxRows: 4 }"
            resize="none"
            placeholder="告诉我你想参加什么活动，例如：推荐这周的讲座并帮我报名……（Enter 发送，Shift+Enter 换行）"
            @keydown="onKeydown"
          />
          <el-button v-if="streaming" class="send-btn stop" circle @click="stop">
            <span class="stop-ico" />
          </el-button>
          <el-button v-else type="primary" class="send-btn" circle :disabled="!input.trim()" @click="send()">
            <el-icon><Promotion /></el-icon>
          </el-button>
        </div>
        <div class="composer-tip">AI 生成内容可能存在疏漏，报名结果以系统记录为准；请勿在对话中输入密码等敏感信息。</div>
      </footer>
    </section>

    <!-- 移动端会话抽屉 -->
    <el-drawer v-model="convDrawer" direction="ltr" size="80%" :with-header="false">
      <AgentConversationList
        :conversations="conversations"
        :active-id="activeId"
        @create="createNew"
        @select="selectConversation"
        @remove="removeConversation"
      />
    </el-drawer>

    <!-- 工具日志抽屉 -->
    <el-drawer v-model="logs.visible" title="工具调用日志" size="620px" @open="loadLogs">
      <div class="soft tiny" style="margin-bottom: 10px">每次工具调用都会记录参数摘要与结果摘要（手机号等敏感信息已脱敏），仅本人可见。</div>
      <el-table :data="logs.records" size="small" v-loading="logs.loading" style="width: 100%">
        <el-table-column label="时间" width="116">
          <template #default="{ row }">{{ fmtTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="工具" width="118">
          <template #default="{ row }">{{ TOOL_LABEL[row.toolName] || row.toolName }}</template>
        </el-table-column>
        <el-table-column label="参数摘要" min-width="130">
          <template #default="{ row }"><span class="log-text">{{ row.argumentsSummary || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="结果摘要" min-width="160">
          <template #default="{ row }">
            <el-tooltip :content="row.resultSummary" placement="top" :show-after="300">
              <span class="log-text">{{ row.resultSummary || '—' }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="64" align="center">
          <template #default="{ row }">
            <el-tag :type="row.success ? 'success' : 'danger'" size="small" round>{{ row.success ? '成功' : '失败' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="68" align="right">
          <template #default="{ row }">{{ row.durationMs }}ms</template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-if="logs.total > logs.size"
        small
        layout="prev, pager, next"
        :total="logs.total"
        :page-size="logs.size"
        :current-page="logs.page"
        @current-change="onLogPage"
      />
    </el-drawer>

    <!-- 确认结果：电子票 -->
    <el-dialog v-model="ticket.visible" title="报名成功 · 电子票" width="440px">
      <div class="ticket-result">
        <div class="success-ring">✓</div>
        <div class="result-title">{{ ticket.eventTitle }}</div>
        <div class="soft tiny">{{ ticket.ticketTypeName }} · {{ ticket.timeText }} · {{ ticket.venueName }}</div>
        <div class="qr-box" v-if="ticket.qrImageBase64"><img :src="ticket.qrImageBase64" alt="电子票二维码" /></div>
        <div class="ticket-no">{{ ticket.ticketNo }}</div>
        <div class="soft tiny" style="margin-top: 8px">请凭二维码或票号按时入场核验，电子票已同步到「我的报名」。</div>
      </div>
      <template #footer>
        <el-button @click="ticket.visible = false">留在对话</el-button>
        <el-button type="primary" @click="goMy">查看我的报名</el-button>
      </template>
    </el-dialog>

    <!-- 确认结果：待支付订单 -->
    <el-dialog v-model="order.visible" title="报名已锁定名额 · 待支付" width="430px">
      <div class="order-result">
        <div class="result-title">{{ order.eventTitle }}</div>
        <div class="soft tiny" style="margin-bottom: 14px">{{ order.ticketTypeName }} · {{ order.timeText }}</div>
        <div class="row-between" style="margin-bottom: 8px"><span class="soft">订单号</span><b class="mono">{{ order.orderNo }}</b></div>
        <div class="row-between" style="margin-bottom: 8px"><span class="soft">应付金额</span><b style="color: #d97757; font-size: 20px">{{ money(order.amount) }}</b></div>
        <div class="row-between"><span class="soft">支付截止</span><b style="color: #c28a2b">{{ fmtTime(order.expireAt) }}</b></div>
        <div class="soft tiny" style="margin-top: 14px">名额已暂时为你锁定，请前往「我的报名」在截止时间前完成模拟支付，超时将自动取消并释放名额。</div>
      </div>
      <template #footer>
        <el-button @click="order.visible = false">留在对话</el-button>
        <el-button type="primary" @click="goMy">去我的报名支付</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { MagicStick, Expand, Memo, Promotion, ArrowRight, Connection } from '@element-plus/icons-vue'
import { agentApi, streamChat } from '@/api'
import type { ConversationView, PendingActionView, ToolLogView } from '@/api/types'
import { useAuthStore } from '@/stores/auth'
import { fmtRange, fmtTime, money, uid } from '@/utils/format'
import AgentConversationList from '@/components/AgentConversationList.vue'

marked.setOptions({ breaks: true, gfm: true })

interface UiMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  toolsUsed?: string[]
  streaming?: boolean
  error?: boolean
}

const TOOL_LABEL: Record<string, string> = {
  searchEvents: '搜索活动',
  getEventDetails: '查看活动详情',
  checkTicketAvailability: '检查余票',
  getMyRegistrations: '查询我的报名',
  createRegistration: '生成待确认报名'
}

const suggestions = [
  '最近有哪些适合我参加的活动？',
  '帮我看看我报名的活动有没有时间冲突',
  '我想报名「Java 后端开发实战讲座」，名额还够吗？'
]

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const conversations = ref<ConversationView[]>([])
const activeId = ref<number | null>(null)
const messages = ref<UiMessage[]>([])
const pending = ref<PendingActionView[]>([])
const input = ref('')
const streaming = ref(false)
const confirmingId = ref<number | null>(null)
const convDrawer = ref(false)
const bodyRef = ref<HTMLElement>()
const inputRef = ref<any>()
let controller: AbortController | null = null
let stickBottom = true

const ticket = reactive({ visible: false, eventTitle: '', ticketTypeName: '', timeText: '', venueName: '', ticketNo: '', qrImageBase64: '' })
const order = reactive({ visible: false, eventTitle: '', ticketTypeName: '', timeText: '', orderNo: '', amount: 0, expireAt: '' })
const logs = reactive({ visible: false, loading: false, records: [] as ToolLogView[], total: 0, page: 1, size: 10 })

function renderMd(text: string): string {
  if (!text) return ''
  const html = marked.parse(text) as string
  return DOMPurify.sanitize(html)
}

function onScroll() {
  const el = bodyRef.value
  if (!el) return
  stickBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 140
}

function scrollBottom(force = false) {
  nextTick(() => {
    const el = bodyRef.value
    if (!el) return
    if (force || stickBottom) el.scrollTop = el.scrollHeight
  })
}

function isPendingExpired(p: PendingActionView) {
  if (!p.expiresAt) return false
  return Date.now() > new Date(String(p.expiresAt).replace(' ', 'T')).getTime()
}

function upsertPending(a: PendingActionView) {
  const idx = pending.value.findIndex((x) => x.id === a.id)
  if (idx >= 0) pending.value.splice(idx, 1, a)
  else pending.value.unshift(a)
}

async function loadConversations() {
  try {
    conversations.value = await agentApi.conversations()
  } catch { /* 静默 */ }
}

async function refreshPending() {
  try {
    // 保留正在确认中的乐观状态不需要，直接以服务端为准
    pending.value = await agentApi.pendingActions()
  } catch { /* 静默 */ }
}

async function selectConversation(id: number) {
  if (streaming.value) {
    ElMessage.warning('AI 正在回复中，请稍候再切换会话')
    return
  }
  try {
    const list = await agentApi.messages(id)
    activeId.value = id
    messages.value = list.map((m) => ({
      id: `m-${m.id}`,
      role: m.role === 'assistant' ? 'assistant' : 'user',
      content: m.content,
      toolsUsed: []
    }))
    convDrawer.value = false
    stickBottom = true
    scrollBottom(true)
  } catch (e: any) {
    ElMessage.error(e.message || '加载会话失败')
    await loadConversations()
  }
}

function createNew() {
  if (streaming.value) {
    ElMessage.warning('AI 正在回复中，请稍候再新建会话')
    return
  }
  activeId.value = null
  messages.value = []
  input.value = ''
  convDrawer.value = false
  nextTick(() => inputRef.value?.focus?.())
}

async function removeConversation(c: ConversationView) {
  if (streaming.value) {
    ElMessage.warning('AI 正在回复中，请稍候再删除会话')
    return
  }
  try {
    await ElMessageBox.confirm(`确定删除会话「${c.title || '新对话'}」吗？会话中的聊天记录将一并删除。`, '删除会话', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '保留'
    })
  } catch {
    return
  }
  try {
    await agentApi.deleteConversation(c.id)
    ElMessage.success('会话已删除')
    if (activeId.value === c.id) {
      activeId.value = null
      messages.value = []
    }
    await loadConversations()
  } catch (e: any) {
    ElMessage.error(e.message || '删除失败')
  }
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault()
    send()
  }
}

async function send(text?: string) {
  const msg = (text ?? input.value).trim()
  if (!msg || streaming.value) return
  if (msg.length > 2000) {
    ElMessage.warning('消息最长 2000 字，请精简后发送')
    return
  }
  input.value = ''
  messages.value.push({ id: uid('u'), role: 'user', content: msg })
  // 必须用 reactive 包一层：直接 push 普通对象后修改局部变量不会触发响应式更新，token 会攒到结束才一次性渲染
  const placeholder = reactive<UiMessage>({ id: uid('a'), role: 'assistant', content: '', toolsUsed: [], streaming: true })
  messages.value.push(placeholder)
  streaming.value = true
  stickBottom = true
  scrollBottom(true)
  controller = new AbortController()

  try {
    await streamChat(
      { conversationId: activeId.value, message: msg },
      {
        onToken(c) {
          placeholder.content += c
          scrollBottom()
        },
        onMessage(res) {
          placeholder.content = res.content
          placeholder.toolsUsed = res.toolsUsed || []
          if (res.conversationId && !activeId.value) activeId.value = res.conversationId
        },
        onPendingAction(a) {
          upsertPending(a)
        },
        onError(err) {
          if (!placeholder.content) {
            placeholder.error = true
            placeholder.content = `⚠️ ${err.message || 'AI 服务暂时不可用，请稍后重试'}`
          } else {
            placeholder.content += `\n\n> ⚠️ ${err.message || 'AI 服务中断'}`
          }
        },
        onDone(done) {
          if (done?.conversationId && !activeId.value) activeId.value = done.conversationId
          placeholder.streaming = false
        }
      },
      controller.signal
    )
  } catch (e: any) {
    if (!placeholder.content) {
      placeholder.error = true
      placeholder.content = `⚠️ ${e.message || '发送失败，请稍后重试'}`
    }
  } finally {
    placeholder.streaming = false
    streaming.value = false
    controller = null
    scrollBottom()
    await Promise.all([loadConversations(), refreshPending()])
  }
}

function stop() {
  controller?.abort()
  controller = null
  streaming.value = false
  const last = messages.value[messages.value.length - 1]
  if (last && last.streaming) {
    last.streaming = false
    if (!last.content) {
      last.content = '（已停止生成）'
    } else {
      last.content += '\n\n> （已停止生成）'
    }
  }
  loadConversations()
}

async function confirmPending(p: PendingActionView) {
  if (confirmingId.value) return
  confirmingId.value = p.id
  try {
    const res = await agentApi.confirm(p.id)
    pending.value = pending.value.filter((x) => x.id !== p.id)
    const timeText = fmtRange(p.startTime, p.endTime)
    if (res.registrationStatus === 'PENDING_PAYMENT') {
      order.eventTitle = p.eventTitle || ''
      order.ticketTypeName = p.ticketTypeName || ''
      order.timeText = timeText
      order.orderNo = res.orderNo || ''
      order.amount = Number(res.orderAmount || 0)
      order.expireAt = res.orderExpireAt || ''
      order.visible = true
      ElMessage.success('已为你锁定名额，请尽快完成支付')
    } else {
      ticket.eventTitle = p.eventTitle || ''
      ticket.ticketTypeName = p.ticketTypeName || ''
      ticket.timeText = timeText
      ticket.venueName = p.venueName || ''
      ticket.ticketNo = res.ticketNo || ''
      ticket.qrImageBase64 = res.qrImageBase64 || ''
      ticket.visible = true
      ElMessage.success('报名成功，电子票已生成')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '确认报名失败')
    await refreshPending()
  } finally {
    confirmingId.value = null
  }
}

async function cancelPending(p: PendingActionView) {
  try {
    await agentApi.cancelConfirmation(p.id)
    pending.value = pending.value.filter((x) => x.id !== p.id)
    ElMessage.success('已取消该待确认报名')
  } catch (e: any) {
    ElMessage.error(e.message || '取消失败')
    await refreshPending()
  }
}

function openToolLogs() {
  logs.visible = true
}

async function loadLogs() {
  logs.loading = true
  try {
    const res = await agentApi.toolLogs({ page: logs.page, size: logs.size })
    logs.records = res.records
    logs.total = res.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载工具日志失败')
  } finally {
    logs.loading = false
  }
}

function onLogPage(p: number) {
  logs.page = p
  loadLogs()
}

function goMy() {
  ticket.visible = false
  order.visible = false
  router.push('/my/registrations')
}

onMounted(async () => {
  const q = typeof route.query.q === 'string' ? route.query.q : ''
  if (q) input.value = q.slice(0, 200)
  await Promise.all([loadConversations(), refreshPending()])
  if (q) nextTick(() => inputRef.value?.focus?.())
})

onBeforeUnmount(() => {
  controller?.abort()
  controller = null
})
</script>

<style scoped>
.agent {
  max-width: 1240px;
  margin: 0 auto;
  padding: 20px 24px 24px;
  height: calc(100vh - 66px);
  display: flex;
  gap: 16px;
  min-height: 520px;
}

.conv-side {
  width: 262px;
  flex-shrink: 0;
  overflow: hidden;
  padding: 0;
}

.chat {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.chat-head {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 13px 18px;
  border-bottom: 1px solid var(--line);
  background: linear-gradient(180deg, #fdfbff, #fff);
}

.conv-toggle {
  display: none;
  border: none;
  background: #f6f3fa;
  width: 34px;
  height: 34px;
  border-radius: 12px;
  cursor: pointer;
  color: var(--ink-2);
  flex-shrink: 0;
}

.bot-avatar {
  width: 40px;
  height: 40px;
  border-radius: 14px;
  background: linear-gradient(135deg, #9c90e6, #e08b7a);
  color: #fff;
  display: grid;
  place-items: center;
  font-size: 18px;
  flex-shrink: 0;
  box-shadow: 0 8px 18px rgba(123, 108, 217, 0.28);
}

.bot-name {
  font-weight: 800;
  font-size: 15px;
}

.bot-sub {
  font-size: 12px;
  color: var(--muted);
}

.chat-body {
  flex: 1;
  overflow-y: auto;
  padding: 22px 22px 10px;
  background:
    radial-gradient(640px 260px at 100% 0%, rgba(217, 207, 247, 0.4), transparent 70%),
    radial-gradient(520px 240px at 0% 100%, rgba(255, 201, 184, 0.24), transparent 70%),
    #fdfbff;
}

.welcome {
  max-width: 640px;
  margin: 14px auto 0;
  text-align: center;
}

.welcome-ico {
  width: 60px;
  height: 60px;
  margin: 0 auto 14px;
  border-radius: 20px;
  background: linear-gradient(135deg, #9c90e6, #e08b7a);
  color: #fff;
  display: grid;
  place-items: center;
  font-size: 27px;
  box-shadow: 0 14px 28px rgba(123, 108, 217, 0.26);
}

.welcome h2 {
  font-size: 21px;
  font-weight: 800;
}

.welcome p {
  margin-top: 8px;
  line-height: 1.8;
  font-size: 13px;
}

.suggest {
  display: flex;
  flex-direction: column;
  gap: 9px;
  margin-top: 20px;
}

.suggest-btn {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  border: 1px solid var(--line);
  background: #fff;
  padding: 13px 17px;
  border-radius: 16px;
  cursor: pointer;
  font-size: 13px;
  color: var(--ink-2);
  text-align: left;
  transition: all 0.16s;
  box-shadow: 0 4px 14px rgba(123, 108, 217, 0.06);
}

.suggest-btn:hover {
  border-color: rgba(123, 108, 217, 0.45);
  background: var(--brand-soft);
  color: var(--brand-dark);
  transform: translateY(-1px);
  box-shadow: 0 8px 20px rgba(123, 108, 217, 0.14);
}

.welcome-note {
  margin-top: 18px;
  background: var(--butter-soft);
  border: 1px solid #f7e3ad;
  color: #8a6220;
  border-radius: 16px;
  padding: 11px 14px;
  font-size: 12px;
  line-height: 1.75;
  text-align: left;
}

.msg-row {
  display: flex;
  gap: 10px;
  margin-bottom: 18px;
  align-items: flex-start;
}

.msg-row.user {
  justify-content: flex-end;
}

.msg-avatar {
  width: 34px;
  height: 34px;
  border-radius: 12px;
  background: linear-gradient(135deg, #9c90e6, #e08b7a);
  color: #fff;
  display: grid;
  place-items: center;
  font-size: 15px;
  flex-shrink: 0;
  margin-top: 2px;
}

.msg-bubble {
  max-width: 76%;
  font-size: 14px;
  line-height: 1.75;
  word-break: break-word;
}

.msg-row.user .msg-bubble {
  background: linear-gradient(135deg, #8b7ce2, #7b6cd9);
  color: #fff;
  padding: 10px 16px;
  border-radius: 20px 20px 6px 20px;
  box-shadow: 0 8px 18px rgba(123, 108, 217, 0.24);
}

.user-text {
  white-space: pre-wrap;
}

.msg-row.assistant .msg-bubble {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px 20px 20px 6px;
  padding: 12px 16px;
  box-shadow: 0 6px 16px rgba(123, 108, 217, 0.08);
  flex: 1;
  min-width: 0;
}

.msg-bubble.error {
  border-color: #f4cdd0 !important;
  background: #fff1f1 !important;
  color: #b84a52;
}

.md :deep(p) {
  margin: 0 0 8px;
}

.md :deep(p:last-child) {
  margin-bottom: 0;
}

.md :deep(ul),
.md :deep(ol) {
  margin: 4px 0 8px;
  padding-left: 20px;
}

.md :deep(li) {
  margin: 3px 0;
}

.md :deep(h1),
.md :deep(h2),
.md :deep(h3),
.md :deep(h4) {
  font-size: 15px;
  margin: 8px 0 6px;
}

.md :deep(code) {
  background: #f5f1fb;
  border-radius: 6px;
  padding: 1px 6px;
  font-size: 12.5px;
  font-family: Consolas, monospace;
  color: #5f51bd;
}

.md :deep(pre) {
  background: #3d3550;
  color: #f1edff;
  border-radius: 14px;
  padding: 11px 13px;
  overflow-x: auto;
  margin: 8px 0;
}

.md :deep(pre code) {
  background: transparent;
  padding: 0;
  color: inherit;
}

.md :deep(table) {
  border-collapse: collapse;
  margin: 8px 0;
  width: 100%;
  font-size: 13px;
}

.md :deep(th),
.md :deep(td) {
  border: 1px solid var(--line);
  padding: 6px 9px;
  text-align: left;
}

.md :deep(th) {
  background: #faf7ff;
}

.md :deep(blockquote) {
  margin: 6px 0;
  padding: 5px 11px;
  border-left: 3px solid #b7adee;
  color: var(--muted);
  background: #faf8ff;
  border-radius: 8px;
}

.md :deep(a) {
  color: var(--brand);
  text-decoration: underline;
}

.tools-used {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
  padding-top: 8px;
  border-top: 1px dashed var(--line);
}

.tool-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  font-weight: 600;
  color: #5f51bd;
  background: var(--brand-soft);
  border-radius: 999px;
  padding: 2px 10px;
}

.typing {
  display: inline-flex;
  gap: 4px;
  padding: 4px 0;
}

.typing i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #b7adee;
  animation: blink 1.2s infinite ease-in-out;
}

.typing i:nth-child(2) {
  animation-delay: 0.2s;
}

.typing i:nth-child(3) {
  animation-delay: 0.4s;
}

.cursor {
  display: inline-block;
  width: 7px;
  height: 14px;
  background: var(--brand);
  vertical-align: -2px;
  margin-left: 2px;
  border-radius: 2px;
  animation: blink 0.9s infinite;
}

@keyframes blink {
  0%,
  100% {
    opacity: 0.25;
  }
  50% {
    opacity: 1;
  }
}

.pending-dock {
  border-top: 1px solid #f7e3ad;
  background: linear-gradient(180deg, #fffdf8, var(--butter-soft));
  padding: 12px 16px;
  max-height: 230px;
  overflow-y: auto;
  flex-shrink: 0;
}

.pending-title {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.pending-card {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #fff;
  border: 1px solid #f7e3ad;
  border-radius: 18px;
  padding: 12px 15px;
  margin-bottom: 8px;
  box-shadow: 0 6px 16px rgba(194, 138, 43, 0.08);
}

.pending-card:last-child {
  margin-bottom: 0;
}

.pending-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  margin-top: 5px;
  font-size: 12.5px;
  color: var(--ink-2);
}

.pending-actions {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex-shrink: 0;
}

.pending-actions .el-button {
  margin-left: 0;
}

.composer {
  border-top: 1px solid var(--line);
  padding: 12px 16px 10px;
  background: #fff;
  flex-shrink: 0;
}

.composer-box {
  display: flex;
  align-items: flex-end;
  gap: 9px;
  background: #faf7fd;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 8px 10px 8px 16px;
  transition: border-color 0.18s, box-shadow 0.18s;
}

.composer-box:focus-within {
  border-color: rgba(123, 108, 217, 0.5);
  box-shadow: 0 0 0 4px rgba(123, 108, 217, 0.12);
  background: #fff;
}

.composer-box :deep(.el-textarea__inner) {
  background: transparent;
  box-shadow: none;
  padding: 4px 0;
  border: none;
  font-size: 14px;
  line-height: 1.6;
}

.send-btn {
  width: 38px;
  height: 38px;
  border: none;
  background: linear-gradient(135deg, #8b7ce2, #6d5fd0);
  color: #fff;
  flex-shrink: 0;
  box-shadow: 0 8px 16px rgba(123, 108, 217, 0.26);
}

.send-btn:disabled {
  background: #d3ccf0;
  color: #fff;
  box-shadow: none;
}

.send-btn.stop {
  background: #4a4260;
  box-shadow: none;
}

.stop-ico {
  width: 11px;
  height: 11px;
  border-radius: 3px;
  background: #fff;
  display: block;
}

.composer-tip {
  text-align: center;
  font-size: 11px;
  color: #a79fb8;
  margin-top: 7px;
}

/* 结果弹窗 */
.ticket-result {
  text-align: center;
}

.success-ring {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: var(--mint-soft);
  color: var(--ok);
  display: grid;
  place-items: center;
  font-size: 26px;
  font-weight: 800;
  margin: 0 auto 10px;
}

.result-title {
  font-size: 17px;
  font-weight: 800;
}

.qr-box {
  width: 190px;
  height: 190px;
  margin: 14px auto 8px;
  padding: 9px;
  border: 1px dashed rgba(123, 108, 217, 0.4);
  border-radius: 20px;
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

.order-result {
  background: #fbf9fe;
  border: 1px dashed rgba(123, 108, 217, 0.24);
  border-radius: 18px;
  padding: 16px 18px;
}

.mono {
  font-family: Consolas, monospace;
}

.log-text {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 12px;
  word-break: break-all;
  font-family: Consolas, monospace;
}

@media (max-width: 900px) {
  .agent {
    padding: 10px 10px 14px;
    height: calc(100vh - 66px);
  }
  .conv-side {
    display: none;
  }
  .conv-toggle {
    display: grid;
    place-items: center;
  }
  .chat-head {
    padding: 10px 12px;
  }
  .bot-sub {
    display: none;
  }
  .msg-bubble {
    max-width: 88%;
  }
  .pending-card {
    flex-wrap: wrap;
  }
  .pending-actions {
    flex-direction: row;
    width: 100%;
  }
  .pending-actions .el-button {
    flex: 1;
  }
}
</style>
