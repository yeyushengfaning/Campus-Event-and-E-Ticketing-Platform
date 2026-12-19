<template>
  <div class="page page-wide">
    <div class="page-head">
      <div>
        <div class="page-title">活动管理</div>
        <div class="page-sub">创建活动、配置场次与票种，提交运营审核后即可发布</div>
      </div>
      <el-button type="primary" size="large" @click="$router.push('/organizer/events/new')">
        <el-icon><Plus /></el-icon> 创建新活动
      </el-button>
    </div>

    <div class="card card-pad">
      <div class="filters">
        <el-input v-model="query.keyword" placeholder="搜索活动标题" clearable style="width: 240px" :prefix-icon="Search" @keyup.enter="search" @clear="search" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 150px" @change="search">
          <el-option v-for="(m, k) in EVENT_STATUS" :key="k" :label="m.label" :value="k" />
        </el-select>
        <el-button type="primary" plain @click="search">查询</el-button>
      </div>

      <div v-loading="loading" style="min-height: 220px; margin-top: 14px">
        <div v-if="!events.length && !loading" class="empty">
          <div style="font-size: 36px; margin-bottom: 8px">📅</div>
          <div style="margin-bottom: 14px">还没有活动，创建你的第一场校园活动吧</div>
          <el-button type="primary" @click="$router.push('/organizer/events/new')">创建新活动</el-button>
        </div>
        <div class="ev-grid">
          <article v-for="e in events" :key="e.id" class="ev-card" @click="open(e)">
            <div class="ev-top">
              <div class="row wrap" style="gap: 6px">
                <el-tag :type="(EVENT_STATUS[e.status]?.type as any) || 'info'" round effect="light">{{ EVENT_STATUS[e.status]?.label || e.status }}</el-tag>
                <span class="chip gray">{{ e.category }}</span>
              </div>
              <span class="ev-id">#{{ e.id }}</span>
            </div>
            <h3 class="ev-title">{{ e.title }}</h3>
            <div v-if="e.status === 'REJECTED' && e.rejectReason" class="reject-box">
              驳回原因：{{ e.rejectReason }}
            </div>
            <div class="ev-meta">
              <span><el-icon><Clock /></el-icon>{{ e.earliestStart ? fmtRange(e.earliestStart, e.latestEnd) : '尚未配置场次' }}</span>
              <span><el-icon><Location /></el-icon>{{ e.location || '地点待定' }}</span>
              <span><el-icon><Collection /></el-icon>{{ e.sessionCount }} 个场次 · 名额余 {{ e.remainingQuota }} / {{ e.totalQuota }}</span>
            </div>
            <div class="ev-foot" @click.stop>
              <el-button size="small" type="primary" plain @click="open(e)">进入工作台</el-button>
              <el-button v-if="e.status === 'PENDING_REVIEW' || e.status === 'REJECTED' || e.status === 'OFFLINE'" size="small" :loading="busyId === e.id" @click="submit(e)">提交审核</el-button>
              <el-button v-if="e.status === 'PUBLISHED'" size="small" :loading="busyId === e.id" @click="offline(e)">下架活动</el-button>
            </div>
          </article>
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
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search, Clock, Location, Collection } from '@element-plus/icons-vue'
import { organizerApi } from '@/api'
import type { EventListItem } from '@/api/types'
import { EVENT_STATUS, fmtRange } from '@/utils/format'

const router = useRouter()
const events = ref<EventListItem[]>([])
const total = ref(0)
const page = ref(1)
const size = 8
const loading = ref(false)
const busyId = ref<number | null>(null)
const query = reactive({ keyword: '', status: '' })

async function load() {
  loading.value = true
  try {
    const res = await organizerApi.events({
      keyword: query.keyword || undefined,
      status: query.status || undefined,
      page: page.value,
      size
    })
    events.value = res.records
    total.value = res.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载活动失败')
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function onPage(p: number) {
  page.value = p
  load()
}

function open(e: EventListItem) {
  router.push(`/organizer/events/${e.id}`)
}

async function submit(e: EventListItem) {
  busyId.value = e.id
  try {
    await organizerApi.submitEvent(e.id)
    ElMessage.success('已提交运营审核，请等待审核结果')
    await load()
  } catch (err: any) {
    ElMessage.error(err.message || '提交审核失败')
  } finally {
    busyId.value = null
  }
}

async function offline(e: EventListItem) {
  try {
    await ElMessageBox.confirm(`下架「${e.title}」后，已报名用户会收到活动变更通知，且活动将不再展示给参与者。确定下架吗？`, '下架活动', {
      type: 'warning', confirmButtonText: '确定下架', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  busyId.value = e.id
  try {
    await organizerApi.offlineEvent(e.id)
    ElMessage.success('活动已下架，并已通知已报名用户')
    await load()
  } catch (err: any) {
    ElMessage.error(err.message || '下架失败')
  } finally {
    busyId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.filters {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.ev-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(330px, 1fr));
  gap: 16px;
}

.ev-card {
  border: 1px solid rgba(123, 108, 217, 0.1);
  border-radius: 24px;
  padding: 20px;
  background: var(--card);
  box-shadow: var(--shadow);
  cursor: pointer;
  transition: all 0.2s;
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.ev-card:hover {
  border-color: rgba(123, 108, 217, 0.34);
  box-shadow: var(--shadow-lg);
  transform: translateY(-3px);
}

.ev-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.ev-id {
  font-size: 12px;
  color: #a79fb8;
  font-family: Consolas, monospace;
}

.ev-title {
  font-size: 17px;
  font-weight: 700;
  line-height: 1.4;
}

.reject-box {
  background: #fff1f1;
  border: 1px solid #f4cdd0;
  color: #b84a52;
  border-radius: 14px;
  padding: 7px 11px;
  font-size: 12px;
  line-height: 1.6;
}

.ev-meta {
  display: flex;
  flex-direction: column;
  gap: 5px;
  color: var(--ink-2);
  font-size: 13px;
}

.ev-meta span {
  display: flex;
  align-items: center;
  gap: 6px;
}

.ev-meta .el-icon {
  color: var(--brand);
  flex-shrink: 0;
}

.ev-foot {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: auto;
  padding-top: 12px;
  border-top: 1px dashed var(--line);
}

.ev-foot .el-button {
  margin-left: 0;
}
</style>
