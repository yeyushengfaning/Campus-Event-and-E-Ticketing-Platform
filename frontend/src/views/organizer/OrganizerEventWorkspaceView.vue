<template>
  <div class="page page-wide" v-loading="loading">
    <div class="back-row">
      <el-button link @click="$router.push('/organizer')"><el-icon><ArrowLeft /></el-icon> 返回活动列表</el-button>
    </div>

    <!-- ============ 新建活动 ============ -->
    <template v-if="isNew">
      <div class="card card-pad">
        <div class="page-head" style="margin-bottom: 14px">
          <div>
            <div class="page-title">创建新活动</div>
            <div class="page-sub">先填写活动基本信息，创建后即可配置场次、票种并提交审核</div>
          </div>
        </div>
        <EventBasicForm v-model="form" />
        <div class="form-foot">
          <el-button @click="$router.push('/organizer')">取消</el-button>
          <el-button type="primary" :loading="saving" @click="saveBasic">创建活动并继续配置</el-button>
        </div>
      </div>
    </template>

    <!-- ============ 活动工作台 ============ -->
    <template v-else-if="event">
      <div class="ws-head card card-pad">
        <div class="grow">
          <div class="row wrap" style="gap: 8px">
            <el-tag :type="(EVENT_STATUS[event.status]?.type as any) || 'info'" round effect="dark">{{ EVENT_STATUS[event.status]?.label || event.status }}</el-tag>
            <span class="chip">{{ event.category }}</span>
            <span class="chip gray">活动 #{{ event.id }}</span>
          </div>
          <h1 class="ws-title">{{ event.title }}</h1>
          <div class="soft tiny">{{ event.organizerOrgName || event.organizerName }} · 创建于 {{ fmtTime(event.createdAt) }} · 最近更新 {{ fmtTime(event.updatedAt) }}</div>
        </div>
        <div class="ws-actions">
          <el-button v-if="event.status === 'PENDING_REVIEW' || event.status === 'REJECTED' || event.status === 'OFFLINE'" type="primary" :loading="acting" @click="submitEvent">
            <el-icon><Promotion /></el-icon> 提交运营审核
          </el-button>
          <el-button v-if="event.status === 'PUBLISHED'" :loading="acting" @click="openNotify">
            <el-icon><Bell /></el-icon> 发送变更通知
          </el-button>
          <el-button v-if="event.status === 'PUBLISHED'" type="danger" plain :loading="acting" @click="offline">下架活动</el-button>
          <el-button v-if="!isNew" @click="$router.push(`/events/${event.id}`)" target="_blank">预览活动页</el-button>
        </div>
      </div>

      <el-alert v-if="event.status === 'REJECTED'" type="error" show-icon :closable="false" style="margin-top: 14px"
        :title="`审核未通过：${event.rejectReason || '未填写驳回原因'}`"
        description="请根据驳回原因修改活动信息后，重新点击「提交运营审核」。" />
      <el-alert v-if="event.status === 'PENDING_REVIEW'" type="warning" show-icon :closable="false" style="margin-top: 14px"
        title="活动正在等待运营审核" description="审核通过后活动才会公开展示给参与者；审核期间你仍可以继续完善场次与票种。" />

      <div class="card card-pad" style="margin-top: 16px">
        <el-tabs v-model="activeTab" @tab-change="onTabChange">
          <!-- 基本信息 -->
          <el-tab-pane label="基本信息" name="basic">
            <EventBasicForm v-model="form" />
            <div class="form-foot">
              <el-button @click="syncForm">重置为已保存内容</el-button>
              <el-button type="primary" :loading="saving" @click="saveBasic">保存基本信息</el-button>
            </div>
          </el-tab-pane>

          <!-- 场次与票种 -->
          <el-tab-pane :label="`场次与票种（${event.sessions.length}）`" name="sessions">
            <div class="row-between" style="margin-bottom: 14px">
              <div class="soft tiny">每个场次可配置多个票种；修改已发布活动的场次时间会自动通知已报名用户。</div>
              <el-button type="primary" @click="openSessionDialog()"><el-icon><Plus /></el-icon> 新增场次</el-button>
            </div>
            <div v-if="!event.sessions.length" class="empty">
              <div style="font-size: 34px; margin-bottom: 8px">🗓️</div>
              <div style="margin-bottom: 12px">还没有场次，先添加一个场次并配置票种吧</div>
              <el-button type="primary" @click="openSessionDialog()">新增场次</el-button>
            </div>

            <div v-for="s in event.sessions" :key="s.id" class="sess-card">
              <div class="sess-head">
                <div class="date-badge">
                  <b>{{ fmtTime(s.startTime).slice(5, 10) }}</b>
                  <small>{{ fmtTime(s.startTime).slice(11) }}</small>
                </div>
                <div class="grow">
                  <div class="sess-time">{{ fmtRange(s.startTime, s.endTime) }} <span class="chip gray" style="margin-left: 6px">场次 #{{ s.id }}</span></div>
                  <div class="soft tiny" style="margin-top: 4px">
                    <el-icon style="vertical-align: -2px"><Location /></el-icon>
                    {{ s.venueName }}（容纳 {{ s.venueCapacity }} 人）· {{ s.venueLocation }}
                  </div>
                  <div class="soft tiny" style="margin-top: 3px">报名截止：{{ fmtTime(s.registrationDeadline) }} · 状态：{{ s.status === 'ACTIVE' ? '启用' : s.status }}</div>
                </div>
                <div class="sess-ops">
                  <el-button size="small" @click="openSessionDialog(s)">编辑场次</el-button>
                  <el-button size="small" type="danger" plain @click="deleteSession(s)">删除场次</el-button>
                  <el-button size="small" type="primary" plain @click="openTicketDialog(s.id)">添加票种</el-button>
                </div>
              </div>

              <div v-if="!s.ticketTypes.length" class="no-ticket">该场次还没有票种，请点击「添加票种」；活动提交审核前至少需要配置 1 个票种。</div>
              <div v-else class="tt-list">
                <div class="tt-row tt-header">
                  <span>票种名称</span>
                  <span>类型</span>
                  <span>票价</span>
                  <span>剩余 / 总名额</span>
                  <span>每人限购</span>
                  <span>操作</span>
                </div>
                <div v-for="t in s.ticketTypes" :key="t.id" class="tt-row">
                  <span class="tt-name">{{ t.name }} <small class="soft">#{{ t.id }}</small></span>
                  <span><span class="chip" :class="t.kind === 'PAID' ? 'amber' : 'green'">{{ t.kind === 'PAID' ? '付费票' : '免费票' }}</span></span>
                  <span class="tt-price" :class="{ free: Number(t.price) === 0 }">{{ money(t.price) }}</span>
                  <span>
                    <b :style="{ color: t.remainingQuota > 0 ? '#2e9c74' : '#d9636b' }">{{ t.remainingQuota }}</b>
                    <span class="soft"> / {{ t.totalQuota }}</span>
                  </span>
                  <span>{{ t.maxPerUser }} 张</span>
                  <span class="tt-ops">
                    <el-button link type="primary" size="small" @click="openTicketDialog(undefined, t)">编辑</el-button>
                    <el-button link type="danger" size="small" @click="deleteTicket(t)">删除</el-button>
                  </span>
                </div>
              </div>
            </div>
          </el-tab-pane>

          <!-- 报名名单 -->
          <el-tab-pane label="报名名单" name="registrations">
            <div class="row-between wrap" style="margin-bottom: 12px; gap: 10px">
              <div class="row wrap" style="gap: 10px">
                <el-select v-model="regQuery.status" placeholder="全部报名状态" clearable style="width: 150px" @change="searchRegs">
                  <el-option v-for="(m, k) in REG_STATUS" :key="k" :label="m.label" :value="k" />
                </el-select>
                <el-select v-model="regQuery.sessionId" placeholder="全部场次" clearable style="width: 240px" @change="searchRegs">
                  <el-option v-for="s in event.sessions" :key="s.id" :label="`${s.venueName} ${fmtTime(s.startTime)}`" :value="s.id" />
                </el-select>
                <el-button @click="loadRegistrations">刷新</el-button>
              </div>
              <el-button type="primary" plain :loading="exporting" @click="exportCsv"><el-icon><Download /></el-icon> 导出 CSV（脱敏）</el-button>
            </div>
            <el-table :data="regs" v-loading="regLoading" style="width: 100%" size="small" empty-text="暂无报名记录">
              <el-table-column label="报名号" width="170" fixed>
                <template #default="{ row }"><span class="mono">{{ row.registrationNo }}</span></template>
              </el-table-column>
              <el-table-column label="姓名" width="90">
                <template #default="{ row }">{{ row.nickname || '—' }}</template>
              </el-table-column>
              <el-table-column label="学号（脱敏）" width="120">
                <template #default="{ row }">{{ row.studentNoMasked || '—' }}</template>
              </el-table-column>
              <el-table-column label="手机号（脱敏）" width="130">
                <template #default="{ row }">{{ row.phoneMasked || '—' }}</template>
              </el-table-column>
              <el-table-column label="场次时间" width="180">
                <template #default="{ row }">{{ fmtRange(row.sessionStartTime, row.sessionEndTime) }}</template>
              </el-table-column>
              <el-table-column label="场地" prop="venueName" width="150" show-overflow-tooltip />
              <el-table-column label="票种" prop="ticketTypeName" width="140" show-overflow-tooltip />
              <el-table-column label="报名状态" width="96">
                <template #default="{ row }">
                  <el-tag :type="(REG_STATUS[row.status]?.type as any) || 'info'" size="small" round>{{ REG_STATUS[row.status]?.label || row.status }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="电子票" width="170">
                <template #default="{ row }">
                  <template v-if="row.ticketNo">
                    <span class="mono tiny">{{ row.ticketNo }}</span>
                    <span class="chip" :class="row.ticketStatus === 'USED' ? 'blue' : row.ticketStatus === 'VALID' ? 'green' : 'gray'" style="margin-left: 4px">{{ TICKET_STATUS[row.ticketStatus]?.label || row.ticketStatus }}</span>
                  </template>
                  <span v-else class="soft">—</span>
                </template>
              </el-table-column>
              <el-table-column label="核验时间" width="150">
                <template #default="{ row }">{{ fmtTimeSec(row.checkedInAt) }}</template>
              </el-table-column>
              <el-table-column label="订单" width="190">
                <template #default="{ row }">
                  <template v-if="row.orderNo">
                    <div class="mono tiny">{{ row.orderNo }}</div>
                    <div class="tiny soft">{{ ORDER_STATUS[row.orderStatus]?.label || row.orderStatus }} · {{ money(row.orderAmount) }}</div>
                  </template>
                  <span v-else class="soft">—</span>
                </template>
              </el-table-column>
              <el-table-column label="报名时间" width="150">
                <template #default="{ row }">{{ fmtTime(row.createdAt) }}</template>
              </el-table-column>
            </el-table>
            <el-pagination
              v-if="regTotal > regQuery.size"
              layout="total, prev, pager, next"
              :total="regTotal"
              :page-size="regQuery.size"
              :current-page="regQuery.page"
              @current-change="onRegPage"
            />
          </el-tab-pane>

          <!-- 数据统计 -->
          <el-tab-pane label="数据统计" name="stats">
            <div class="row-between" style="margin-bottom: 14px">
              <div class="soft tiny">统计实时计算：报名数、核验数、到场率与各场次/票种分布</div>
              <el-button @click="loadStats">刷新数据</el-button>
            </div>
            <div v-if="stats" v-loading="statsLoading">
              <div class="stat-grid">
                <div class="stat-card">
                  <div class="stat-label">已确认报名</div>
                  <div class="stat-num" style="color: #7b6cd9">{{ stats.confirmedCount }}</div>
                  <div class="stat-sub">当前有效报名人数</div>
                </div>
                <div class="stat-card">
                  <div class="stat-label">已核验入场</div>
                  <div class="stat-num" style="color: #2e9c74">{{ stats.checkedInCount }}</div>
                  <div class="stat-sub">现场扫码 / 票号核验成功</div>
                </div>
                <div class="stat-card">
                  <div class="stat-label">到场率</div>
                  <div class="stat-num" style="color: #c28a2b">{{ pct(stats.attendanceRate) }}</div>
                  <div class="stat-sub">核验数 / 已确认报名数</div>
                </div>
                <div class="stat-card">
                  <div class="stat-label">候补人数</div>
                  <div class="stat-num" style="color: #5b8fc9">{{ stats.waitlistCount }}</div>
                  <div class="stat-sub">正在候补队列中的同学</div>
                </div>
                <div class="stat-card">
                  <div class="stat-label">总名额 / 剩余</div>
                  <div class="stat-num" style="color: #3d3550">{{ stats.totalQuota }} <small style="font-size: 15px; color: #8a819e">/ {{ stats.remainingQuota }}</small></div>
                  <div class="stat-sub">全部票种名额汇总</div>
                </div>
              </div>

              <h4 class="stat-sec">各场次统计</h4>
              <el-table :data="stats.sessions" size="small" style="width: 100%">
                <el-table-column label="场次" width="70">
                  <template #default="{ row }">#{{ row.sessionId }}</template>
                </el-table-column>
                <el-table-column label="时间" width="190">
                  <template #default="{ row }">{{ fmtRange(row.startTime, row.endTime) }}</template>
                </el-table-column>
                <el-table-column label="场地" prop="venueName" min-width="140" />
                <el-table-column label="已确认报名" width="100" align="center" prop="confirmedCount" />
                <el-table-column label="已核验" width="90" align="center" prop="checkedInCount" />
                <el-table-column label="核验进度" min-width="180">
                  <template #default="{ row }">
                    <el-progress :percentage="row.confirmedCount ? Math.min(100, Math.round(row.checkedInCount / row.confirmedCount * 100)) : 0" :stroke-width="10" />
                  </template>
                </el-table-column>
              </el-table>

              <h4 class="stat-sec">各票种统计</h4>
              <el-table :data="stats.ticketTypes" size="small" style="width: 100%">
                <el-table-column label="票种" prop="ticketTypeName" min-width="150" />
                <el-table-column label="类型" width="90">
                  <template #default="{ row }">
                    <span class="chip" :class="row.kind === 'PAID' ? 'amber' : 'green'">{{ row.kind === 'PAID' ? '付费票' : '免费票' }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="已确认报名" width="100" align="center" prop="confirmedCount" />
                <el-table-column label="总名额" width="90" align="center" prop="totalQuota" />
                <el-table-column label="剩余名额" width="90" align="center" prop="remainingQuota" />
                <el-table-column label="名额占用率" min-width="190">
                  <template #default="{ row }">
                    <el-progress :percentage="row.totalQuota ? Math.min(100, Math.round((row.totalQuota - row.remainingQuota) / row.totalQuota * 100)) : 0" :stroke-width="10" />
                  </template>
                </el-table-column>
              </el-table>
            </div>
            <div v-else class="empty">加载统计数据中…</div>
          </el-tab-pane>

          <!-- 名额审计 -->
          <el-tab-pane label="名额审计" name="audits">
            <div class="soft tiny" style="margin-bottom: 12px">每次调整票种总名额都会留下不可篡改的审计记录（原名额 → 新名额、操作人与时间）。</div>
            <el-table :data="audits" v-loading="auditLoading" size="small" style="width: 100%" empty-text="暂无名额调整记录">
              <el-table-column label="时间" width="160">
                <template #default="{ row }">{{ fmtTimeSec(row.createdAt) }}</template>
              </el-table-column>
              <el-table-column label="活动" prop="eventTitle" min-width="150" show-overflow-tooltip />
              <el-table-column label="票种" prop="ticketTypeName" min-width="130" show-overflow-tooltip />
              <el-table-column label="场次" width="70">
                <template #default="{ row }">#{{ row.sessionId }}</template>
              </el-table-column>
              <el-table-column label="原名额" width="80" align="center" prop="oldTotalQuota" />
              <el-table-column label="新名额" width="80" align="center">
                <template #default="{ row }">
                  <b :style="{ color: row.newTotalQuota > row.oldTotalQuota ? '#2e9c74' : '#d9636b' }">{{ row.newTotalQuota }}</b>
                </template>
              </el-table-column>
              <el-table-column label="差额" width="80" align="center">
                <template #default="{ row }">
                  {{ row.newTotalQuota - row.oldTotalQuota > 0 ? '+' : '' }}{{ row.newTotalQuota - row.oldTotalQuota }}
                </template>
              </el-table-column>
              <el-table-column label="原因" prop="reason" min-width="140" show-overflow-tooltip />
              <el-table-column label="操作人" prop="operatorName" width="110" />
            </el-table>
            <el-pagination
              v-if="auditTotal > 10"
              layout="prev, pager, next"
              :total="auditTotal"
              :page-size="10"
              :current-page="auditPage"
              @current-change="onAuditPage"
            />
          </el-tab-pane>
        </el-tabs>
      </div>
    </template>

    <!-- ============ 场次弹窗 ============ -->
    <el-dialog v-model="sessionDialog.visible" :title="sessionDialog.editingId ? '编辑场次' : '新增场次'" width="500px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="场地" required>
          <el-select v-model="sessionDialog.form.venueId" placeholder="请选择场地" style="width: 100%">
            <el-option v-for="v in venues" :key="v.id" :label="`${v.name}（容纳 ${v.capacity} 人）· ${v.location}`" :value="v.id" />
          </el-select>
          <div v-if="!venues.length" class="soft tiny" style="margin-top: 4px">暂无启用场地，请联系运营管理员在后台添加。</div>
        </el-form-item>
        <el-form-item label="开始时间" required>
          <el-date-picker v-model="sessionDialog.form.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm" placeholder="选择开始时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="结束时间" required>
          <el-date-picker v-model="sessionDialog.form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm" placeholder="选择结束时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="报名截止时间" required>
          <el-date-picker v-model="sessionDialog.form.registrationDeadline" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm" placeholder="不晚于开始时间" style="width: 100%" />
        </el-form-item>
        <div class="soft tiny">系统会校验结束时间晚于开始时间、报名截止不晚于开始时间，并检查所选场地在该时间段是否被其他场次占用。</div>
      </el-form>
      <template #footer>
        <el-button @click="sessionDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="sessionDialog.saving" @click="saveSession">保存场次</el-button>
      </template>
    </el-dialog>

    <!-- ============ 票种弹窗 ============ -->
    <el-dialog v-model="ticketDialog.visible" :title="ticketDialog.editingId ? '编辑票种' : '添加票种'" width="480px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="票种名称" required>
          <el-input v-model="ticketDialog.form.name" maxlength="100" placeholder="例如：VIP 前排票 / 免费观众票" />
        </el-form-item>
        <el-form-item label="票种类型" required>
          <el-radio-group v-model="ticketDialog.form.kind" :disabled="!!ticketDialog.editingId">
            <el-radio-button value="FREE">免费票</el-radio-button>
            <el-radio-button value="PAID">付费票</el-radio-button>
          </el-radio-group>
          <div class="soft tiny" style="margin-top: 4px">票种类型创建后不可修改；免费票票价固定为 0。</div>
        </el-form-item>
        <el-form-item label="票价（元）" required>
          <el-input-number v-model="ticketDialog.form.price" :min="0" :max="99999" :precision="2" :step="5" :disabled="ticketDialog.form.kind === 'FREE'" style="width: 100%" />
        </el-form-item>
        <div class="grid-2">
          <el-form-item label="总名额" required>
            <el-input-number v-model="ticketDialog.form.totalQuota" :min="1" :max="100000" :step="10" style="width: 100%" />
          </el-form-item>
          <el-form-item label="每人限购" required>
            <el-input-number v-model="ticketDialog.form.maxPerUser" :min="1" :max="20" style="width: 100%" />
          </el-form-item>
        </div>
        <div v-if="ticketDialog.editingId" class="soft tiny">调高总名额会自动通知候补队列中的同学；调低时新名额不得低于已占用名额。每次调整总名额都会记录审计日志。</div>
      </el-form>
      <template #footer>
        <el-button @click="ticketDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="ticketDialog.saving" @click="saveTicket">保存票种</el-button>
      </template>
    </el-dialog>

    <!-- ============ 发送变更通知 ============ -->
    <el-dialog v-model="notifyDialog.visible" title="向已报名用户发送变更通知" width="500px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="通知标题" required>
          <el-input v-model="notifyDialog.form.title" maxlength="150" placeholder="例如：关于活动时间调整的通知" />
        </el-form-item>
        <el-form-item label="通知内容" required>
          <el-input v-model="notifyDialog.form.content" type="textarea" :autosize="{ minRows: 4, maxRows: 8 }" maxlength="1000" show-word-limit placeholder="将发送给所有已确认报名的参与者（站内消息）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="notifyDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="notifyDialog.sending" @click="sendNotify">发送通知</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Plus, Location, Promotion, Bell, Download } from '@element-plus/icons-vue'
import { eventApi, organizerApi } from '@/api'
import type {
  EventDetailView, EventStatsView, InventoryAuditView, OrganizerRegistrationView, SessionView, TicketTypeView, VenueView
} from '@/api/types'
import {
  EVENT_STATUS, ORDER_STATUS, REG_STATUS, TICKET_STATUS, fmtRange, fmtTime, fmtTimeSec, money, pct
} from '@/utils/format'
import EventBasicForm from '@/components/EventBasicForm.vue'

const route = useRoute()
const router = useRouter()

const eventId = computed<number | null>(() => (route.params.id ? Number(route.params.id) : null))
const isNew = computed(() => eventId.value === null)

const loading = ref(false)
const saving = ref(false)
const acting = ref(false)
const event = ref<EventDetailView | null>(null)
const venues = ref<VenueView[]>([])
const activeTab = ref('basic')

const form = reactive({ title: '', category: '', tags: '', location: '', coverUrl: '', description: '', notice: '' })

function syncForm() {
  const e = event.value
  form.title = e?.title || ''
  form.category = e?.category || ''
  form.tags = e?.tags || ''
  form.location = e?.location || ''
  form.coverUrl = e?.coverUrl || ''
  form.description = e?.description || ''
  form.notice = e?.notice || ''
}

async function loadEvent() {
  if (isNew.value) return
  loading.value = true
  try {
    event.value = await organizerApi.eventDetail(eventId.value!)
    syncForm()
  } catch (e: any) {
    ElMessage.error(e.message || '加载活动失败')
    router.replace('/organizer')
  } finally {
    loading.value = false
  }
}

async function loadVenues() {
  try {
    venues.value = await eventApi.venues(true)
  } catch { /* 静默 */ }
}

async function saveBasic() {
  if (!form.title.trim()) {
    ElMessage.warning('请填写活动标题')
    return
  }
  if (!form.category) {
    ElMessage.warning('请选择活动分类')
    return
  }
  const payload = {
    title: form.title.trim(), category: form.category, tags: form.tags.trim(), location: form.location.trim(),
    coverUrl: form.coverUrl.trim(), description: form.description, notice: form.notice
  }
  saving.value = true
  try {
    if (isNew.value) {
      const created = await organizerApi.createEvent(payload)
      ElMessage.success('活动已创建，请继续配置场次与票种')
      router.replace(`/organizer/events/${created.id}`)
    } else {
      event.value = await organizerApi.updateEvent(eventId.value!, payload)
      syncForm()
      ElMessage.success('活动信息已保存')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function submitEvent() {
  try {
    await ElMessageBox.confirm('提交后活动进入待审核状态，由运营管理员审核通过后才会公开展示。确定提交吗？', '提交运营审核', {
      type: 'info', confirmButtonText: '提交审核', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  acting.value = true
  try {
    event.value = await organizerApi.submitEvent(eventId.value!)
    ElMessage.success('已提交运营审核，请耐心等待审核结果')
  } catch (e: any) {
    ElMessage.error(e.message || '提交审核失败')
  } finally {
    acting.value = false
  }
}

async function offline() {
  try {
    await ElMessageBox.confirm('下架后活动不再对参与者展示，已报名用户会收到变更通知，且无法恢复为已发布（需重新提交审核）。确定下架吗？', '下架活动', {
      type: 'warning', confirmButtonText: '确定下架', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  acting.value = true
  try {
    event.value = await organizerApi.offlineEvent(eventId.value!)
    ElMessage.success('活动已下架，并已通知已报名用户')
  } catch (e: any) {
    ElMessage.error(e.message || '下架失败')
  } finally {
    acting.value = false
  }
}

// ------------------------------------------------------------------ 场次
const sessionDialog = reactive({
  visible: false, saving: false, editingId: null as number | null,
  form: { venueId: undefined as number | undefined, startTime: '', endTime: '', registrationDeadline: '' }
})

function openSessionDialog(s?: SessionView) {
  sessionDialog.editingId = s ? s.id : null
  sessionDialog.form.venueId = s ? s.venueId : venues.value[0]?.id
  sessionDialog.form.startTime = s ? String(s.startTime).replace(' ', 'T') : ''
  sessionDialog.form.endTime = s ? String(s.endTime).replace(' ', 'T') : ''
  sessionDialog.form.registrationDeadline = s ? String(s.registrationDeadline).replace(' ', 'T') : ''
  sessionDialog.visible = true
}

async function saveSession() {
  const f = sessionDialog.form
  if (!f.venueId || !f.startTime || !f.endTime || !f.registrationDeadline) {
    ElMessage.warning('请完整填写场地、开始时间、结束时间与报名截止时间')
    return
  }
  sessionDialog.saving = true
  try {
    const payload = { venueId: f.venueId, startTime: f.startTime, endTime: f.endTime, registrationDeadline: f.registrationDeadline }
    if (sessionDialog.editingId) {
      await organizerApi.updateSession(sessionDialog.editingId, payload)
      ElMessage.success('场次已更新')
    } else {
      await organizerApi.createSession(eventId.value!, payload)
      ElMessage.success('场次已新增，请继续为它添加票种')
    }
    sessionDialog.visible = false
    await loadEvent()
  } catch (e: any) {
    ElMessage.error(e.message || '保存场次失败')
  } finally {
    sessionDialog.saving = false
  }
}

async function deleteSession(s: SessionView) {
  try {
    await ElMessageBox.confirm(`确定删除场次 #${s.id}（${fmtRange(s.startTime, s.endTime)}）吗？该场次下的票种也会一并删除；若已有报名或候补记录将被系统拒绝。`, '删除场次', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await organizerApi.deleteSession(s.id)
    ElMessage.success('场次已删除')
    await loadEvent()
  } catch (e: any) {
    ElMessage.error(e.message || '删除场次失败')
  }
}

// ------------------------------------------------------------------ 票种
const ticketDialog = reactive({
  visible: false, saving: false, editingId: null as number | null, sessionId: null as number | null,
  form: { name: '', kind: 'FREE' as 'FREE' | 'PAID', price: 0, totalQuota: 100, maxPerUser: 1 }
})

function openTicketDialog(sessionId?: number, t?: TicketTypeView) {
  ticketDialog.editingId = t ? t.id : null
  ticketDialog.sessionId = t ? t.sessionId : sessionId ?? null
  ticketDialog.form.name = t ? t.name : ''
  ticketDialog.form.kind = t ? (t.kind as 'FREE' | 'PAID') : 'FREE'
  ticketDialog.form.price = t ? Number(t.price) : 0
  ticketDialog.form.totalQuota = t ? t.totalQuota : 100
  ticketDialog.form.maxPerUser = t ? t.maxPerUser : 1
  ticketDialog.visible = true
}

async function saveTicket() {
  const f = ticketDialog.form
  if (!f.name.trim()) {
    ElMessage.warning('请填写票种名称')
    return
  }
  if (f.kind === 'PAID' && (!f.price || f.price <= 0)) {
    ElMessage.warning('付费票的票价必须大于 0')
    return
  }
  const price = f.kind === 'FREE' ? 0 : f.price
  ticketDialog.saving = true
  try {
    if (ticketDialog.editingId) {
      await organizerApi.updateTicketType(ticketDialog.editingId, {
        name: f.name.trim(), price, totalQuota: f.totalQuota, maxPerUser: f.maxPerUser
      })
      ElMessage.success('票种已更新（如调整了总名额，已记录审计并在增加名额时通知候补者）')
    } else {
      await organizerApi.createTicketType(ticketDialog.sessionId!, {
        name: f.name.trim(), kind: f.kind, price, totalQuota: f.totalQuota, maxPerUser: f.maxPerUser
      })
      ElMessage.success('票种已添加')
    }
    ticketDialog.visible = false
    await loadEvent()
  } catch (e: any) {
    ElMessage.error(e.message || '保存票种失败')
  } finally {
    ticketDialog.saving = false
  }
}

async function deleteTicket(t: TicketTypeView) {
  try {
    await ElMessageBox.confirm(`确定删除票种「${t.name}」吗？若该票种已有报名或候补记录，系统将拒绝删除。`, '删除票种', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await organizerApi.deleteTicketType(t.id)
    ElMessage.success('票种已删除')
    await loadEvent()
  } catch (e: any) {
    ElMessage.error(e.message || '删除票种失败')
  }
}

// ------------------------------------------------------------------ 变更通知
const notifyDialog = reactive({ visible: false, sending: false, form: { title: '', content: '' } })

function openNotify() {
  notifyDialog.form.title = `关于「${event.value?.title || '活动'}」的变更通知`
  notifyDialog.form.content = ''
  notifyDialog.visible = true
}

async function sendNotify() {
  if (!notifyDialog.form.title.trim() || !notifyDialog.form.content.trim()) {
    ElMessage.warning('请填写通知标题与内容')
    return
  }
  notifyDialog.sending = true
  try {
    const res = await organizerApi.notifyEvent(eventId.value!, {
      title: notifyDialog.form.title.trim(), content: notifyDialog.form.content.trim()
    })
    ElMessage.success(`已向 ${res.notified} 位已报名用户发送站内通知`)
    notifyDialog.visible = false
  } catch (e: any) {
    ElMessage.error(e.message || '发送通知失败')
  } finally {
    notifyDialog.sending = false
  }
}

// ------------------------------------------------------------------ 名单
const regs = ref<OrganizerRegistrationView[]>([])
const regTotal = ref(0)
const regLoading = ref(false)
const exporting = ref(false)
const regQuery = reactive({ status: '', sessionId: undefined as number | undefined, page: 1, size: 10 })

async function loadRegistrations() {
  regLoading.value = true
  try {
    const res = await organizerApi.registrations(eventId.value!, {
      status: regQuery.status || undefined,
      sessionId: regQuery.sessionId || undefined,
      page: regQuery.page,
      size: regQuery.size
    })
    regs.value = res.records
    regTotal.value = res.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载报名名单失败')
  } finally {
    regLoading.value = false
  }
}

function searchRegs() {
  regQuery.page = 1
  loadRegistrations()
}

function onRegPage(p: number) {
  regQuery.page = p
  loadRegistrations()
}

async function exportCsv() {
  exporting.value = true
  try {
    const name = await organizerApi.exportCsv(eventId.value!)
    ElMessage.success(`已导出 ${name}（姓名/学号/手机号已脱敏）`)
  } catch (e: any) {
    ElMessage.error(e.message || '导出失败')
  } finally {
    exporting.value = false
  }
}

// ------------------------------------------------------------------ 统计
const stats = ref<EventStatsView | null>(null)
const statsLoading = ref(false)

async function loadStats() {
  statsLoading.value = true
  try {
    stats.value = await organizerApi.stats(eventId.value!)
  } catch (e: any) {
    ElMessage.error(e.message || '加载统计失败')
  } finally {
    statsLoading.value = false
  }
}

// ------------------------------------------------------------------ 审计
const audits = ref<InventoryAuditView[]>([])
const auditTotal = ref(0)
const auditPage = ref(1)
const auditLoading = ref(false)

async function loadAudits() {
  auditLoading.value = true
  try {
    const res = await organizerApi.audits({ page: auditPage.value, size: 10 })
    audits.value = res.records
    auditTotal.value = res.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载审计记录失败')
  } finally {
    auditLoading.value = false
  }
}

function onAuditPage(p: number) {
  auditPage.value = p
  loadAudits()
}

function onTabChange(name: string | number) {
  if (name === 'registrations') loadRegistrations()
  else if (name === 'stats') loadStats()
  else if (name === 'audits') loadAudits()
}

onMounted(async () => {
  await Promise.all([loadEvent(), loadVenues()])
})
</script>

<style scoped>
.back-row {
  margin-bottom: 12px;
}

.ws-head {
  display: flex;
  align-items: flex-start;
  gap: 18px;
  flex-wrap: wrap;
}

.ws-title {
  font-size: 23px;
  font-weight: 800;
  margin: 10px 0 6px;
}

.ws-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.ws-actions .el-button {
  margin-left: 0;
}

.form-foot {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 8px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
}

.mono {
  font-family: Consolas, monospace;
}

/* 场次 */
.sess-card {
  border: 1px solid rgba(123, 108, 217, 0.1);
  border-radius: 22px;
  margin-bottom: 14px;
  background: #fdfbff;
  overflow: hidden;
  box-shadow: 0 6px 18px rgba(123, 108, 217, 0.06);
}

.sess-head {
  display: flex;
  gap: 14px;
  padding: 16px;
  align-items: center;
  flex-wrap: wrap;
  border-bottom: 1px solid #f4f0fa;
}

.date-badge {
  width: 64px;
  height: 60px;
  border-radius: 18px;
  background: linear-gradient(135deg, var(--brand-soft), #f7efff);
  color: var(--brand-dark);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  line-height: 1.3;
}

.date-badge b {
  font-size: 14px;
}

.date-badge small {
  font-size: 11px;
}

.sess-time {
  font-weight: 700;
  font-size: 15px;
}

.sess-ops {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.sess-ops .el-button {
  margin-left: 0;
}

.no-ticket {
  padding: 16px;
  color: var(--muted);
  font-size: 13px;
}

.tt-list {
  padding: 6px 16px 10px;
}

.tt-row {
  display: grid;
  grid-template-columns: 2fr 0.9fr 0.8fr 1.2fr 0.8fr 1fr;
  gap: 10px;
  align-items: center;
  padding: 10px 4px;
  border-bottom: 1px solid #f4f0fa;
  font-size: 13px;
}

.tt-row:last-child {
  border-bottom: none;
}

.tt-header {
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  padding-top: 8px;
}

.tt-name {
  font-weight: 600;
}

.tt-price {
  font-weight: 700;
  color: #d97757;
}

.tt-price.free {
  color: var(--ok);
}

.tt-ops .el-button {
  margin-left: 0;
  margin-right: 8px;
}

/* 统计 */
.stat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
  gap: 14px;
  margin-bottom: 22px;
}

.stat-card {
  border: 1px solid rgba(123, 108, 217, 0.1);
  border-radius: 20px;
  padding: 16px 18px;
  background: linear-gradient(180deg, #fff, #fbf9ff);
  box-shadow: 0 6px 16px rgba(123, 108, 217, 0.07);
}

.stat-label {
  font-size: 12px;
  color: var(--muted);
  font-weight: 700;
}

.stat-num {
  font-size: 30px;
  font-weight: 800;
  line-height: 1.3;
  margin: 4px 0 2px;
}

.stat-sub {
  font-size: 11px;
  color: #a79fb8;
}

.stat-sec {
  font-size: 14px;
  margin: 20px 0 10px;
}

@media (max-width: 860px) {
  .tt-row {
    grid-template-columns: 1.6fr 0.9fr 0.8fr 1.2fr;
  }
  .tt-row > :nth-child(5),
  .tt-row > :nth-child(6) {
    display: none;
  }
  .tt-header > :nth-child(5),
  .tt-header > :nth-child(6) {
    display: none;
  }
}
</style>
