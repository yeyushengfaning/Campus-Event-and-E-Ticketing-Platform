<template>
  <div class="home">
    <!-- Hero -->
    <section class="hero">
      <div class="hero-inner">
        <div class="hero-greet">
          <span class="hero-chip">校园活动 · 实时余票</span>
          <h1>{{ auth.displayName }}，今天想参加什么活动？</h1>
          <p>讲座、演出、竞赛、社团……在线报名立即出票，满额还能排队候补。</p>
        </div>
        <div class="hero-search">
          <el-input
            v-model="filters.keyword"
            size="large"
            placeholder="搜索活动名称、标签或地点，例如：Java、音乐"
            clearable
            :prefix-icon="Search"
            @keyup.enter="applyFilters"
            @clear="applyFilters"
          />
          <el-button type="primary" size="large" class="hero-btn" @click="applyFilters">搜索活动</el-button>
        </div>
        <div class="hero-quick">
          <span class="soft tiny">热门标签：</span>
          <button v-for="t in hotTags" :key="t" type="button" class="quick-tag" @click="useTag(t)">{{ t }}</button>
          <router-link to="/agent" class="hero-ai">
            <el-icon><MagicStick /></el-icon>不知道选什么？问问 AI 助手
          </router-link>
        </div>
      </div>
    </section>

    <div class="page">
      <!-- 筛选 -->
      <div class="filter card card-pad">
        <div class="filter-row">
          <span class="filter-label">活动分类</span>
          <div class="filter-chips">
            <button type="button" class="fchip" :class="{ active: !filters.category }" @click="setCategory('')">全部</button>
            <button
              v-for="c in categories"
              :key="c"
              type="button"
              class="fchip"
              :class="{ active: filters.category === c }"
              @click="setCategory(c)"
            >{{ categoryEmoji(c) }} {{ c }}</button>
          </div>
        </div>
        <div class="filter-row">
          <span class="filter-label">活动日期</span>
          <div class="row wrap">
            <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" style="max-width: 300px" @change="applyFilters" />
            <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
          </div>
        </div>
      </div>

      <div class="row-between result-head">
        <div>
          <b style="font-size: 17px">共找到 {{ total }} 场活动</b>
          <span v-if="hasFilter" class="soft tiny" style="margin-left: 8px">当前已应用筛选条件</span>
        </div>
        <span class="soft tiny">按发布时间倒序</span>
      </div>

      <!-- 列表 -->
      <div v-if="loading" class="grid cards">
        <div v-for="i in 6" :key="i" class="card card-pad">
          <el-skeleton :rows="4" animated />
        </div>
      </div>
      <div v-else-if="!events.length" class="card empty">
        <div style="font-size: 38px; margin-bottom: 8px">🔍</div>
        <div style="margin-bottom: 12px">没有找到符合条件的活动，换个关键词或分类试试</div>
        <el-button @click="resetFilters">清空筛选条件</el-button>
      </div>
      <div v-else class="grid cards">
        <article v-for="e in events" :key="e.id" class="event-card card" @click="go(e)">
          <div class="cover" :style="coverStyle(e)">
            <img v-if="e.coverUrl" :src="e.coverUrl" :alt="e.title" />
            <template v-else>
              <span class="cover-emoji">{{ categoryEmoji(e.category) }}</span>
              <span class="cover-cat">{{ e.category }}</span>
            </template>
            <span class="cover-price" :class="{ free: !e.minPrice }">{{ e.minPrice ? `¥${Number(e.minPrice).toFixed(2)} 起` : '免费' }}</span>
          </div>
          <div class="card-body">
            <div class="row wrap" style="gap: 6px">
              <span class="chip">{{ e.category }}</span>
              <span v-if="e.sessionCount > 1" class="chip gray">{{ e.sessionCount }} 个场次</span>
            </div>
            <h3 class="event-title">{{ e.title }}</h3>
            <p class="event-desc">{{ e.description || '暂无活动介绍' }}</p>
            <div class="meta">
              <div class="meta-line"><el-icon><Clock /></el-icon><span>{{ e.earliestStart ? fmtRange(e.earliestStart, e.latestEnd) : '时间待定' }}</span></div>
              <div class="meta-line"><el-icon><Location /></el-icon><span>{{ e.location || '地点待定' }}</span></div>
            </div>
            <div class="quota">
              <div class="row-between tiny">
                <span class="soft">名额余量</span>
                <span><b :style="{ color: quotaColor(e) }">{{ e.remainingQuota }}</b> / {{ e.totalQuota }}</span>
              </div>
              <div class="bar"><i :style="{ width: remainPct(e) + '%', background: quotaColor(e) }" /></div>
            </div>
            <div class="row-between foot">
              <span class="soft tiny">{{ e.organizerOrgName || e.organizerName || '校园组织' }}</span>
              <span class="detail-link">查看详情 <el-icon><ArrowRight /></el-icon></span>
            </div>
          </div>
        </article>
      </div>

      <el-pagination
        v-if="total > size"
        layout="prev, pager, next, jumper"
        :total="total"
        :page-size="size"
        :current-page="page"
        @current-change="onPage"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Search, Clock, Location, ArrowRight, MagicStick } from '@element-plus/icons-vue'
import { eventApi } from '@/api'
import type { EventListItem } from '@/api/types'
import { useAuthStore } from '@/stores/auth'
import { categoryColor, categoryEmoji, fmtRange } from '@/utils/format'

const auth = useAuthStore()
const router = useRouter()

const hotTags = ['Java', '音乐', 'AI', '竞赛']
const categories = ref<string[]>([])
const events = ref<EventListItem[]>([])
const total = ref(0)
const page = ref(1)
const size = 9
const loading = ref(false)
const dateRange = ref<[string, string] | null>(null)
const filters = reactive({ keyword: '', category: '', tag: '' })

const hasFilter = computed(() => !!(filters.keyword || filters.category || filters.tag || dateRange.value?.length))

function remainPct(e: EventListItem) {
  if (!e.totalQuota) return 0
  return Math.round((e.remainingQuota / e.totalQuota) * 100)
}

function quotaColor(e: EventListItem) {
  if (e.remainingQuota <= 0) return '#dc2626'
  if (remainPct(e) <= 20) return '#d97706'
  return '#059669'
}

function coverStyle(e: EventListItem) {
  return { background: categoryColor(e.category) }
}

async function load() {
  loading.value = true
  try {
    const res = await eventApi.list({
      keyword: filters.keyword || undefined,
      category: filters.category || undefined,
      tag: filters.tag || undefined,
      dateFrom: dateRange.value?.[0] || undefined,
      dateTo: dateRange.value?.[1] || undefined,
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

async function loadCategories() {
  try {
    categories.value = await eventApi.categories()
  } catch {
    categories.value = []
  }
}

function applyFilters() {
  page.value = 1
  load()
}

function setCategory(c: string) {
  filters.category = c
  applyFilters()
}

function useTag(t: string) {
  filters.tag = filters.tag === t ? '' : t
  applyFilters()
}

function resetFilters() {
  filters.keyword = ''
  filters.category = ''
  filters.tag = ''
  dateRange.value = null
  applyFilters()
}

function onPage(p: number) {
  page.value = p
  load()
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function go(e: EventListItem) {
  router.push(`/events/${e.id}`)
}

onMounted(() => {
  loadCategories()
  load()
})
</script>

<style scoped>
.hero {
  background:
    radial-gradient(800px 380px at 92% -10%, rgba(168, 85, 247, 0.5), transparent 60%),
    radial-gradient(600px 300px at 0% 110%, rgba(56, 189, 248, 0.28), transparent 60%),
    linear-gradient(135deg, #1e1b4b 0%, #312e81 55%, #4338ca 100%);
  color: #fff;
}

.hero-inner {
  max-width: 1180px;
  margin: 0 auto;
  padding: 44px 24px 36px;
}

.hero-chip {
  display: inline-block;
  padding: 3px 12px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.14);
  color: #e0e7ff;
  font-size: 12px;
  font-weight: 600;
  margin-bottom: 14px;
}

.hero-greet h1 {
  font-size: 32px;
  font-weight: 800;
  letter-spacing: -0.01em;
}

.hero-greet p {
  color: #c7d2fe;
  margin-top: 8px;
}

.hero-search {
  display: flex;
  gap: 10px;
  margin-top: 24px;
  max-width: 680px;
}

.hero-search :deep(.el-input__wrapper) {
  border-radius: 14px;
  box-shadow: none;
  height: 46px;
}

.hero-btn {
  height: 46px;
  border-radius: 14px;
  padding: 0 26px;
  background: #fff;
  color: #3730a3;
  border: none;
  font-weight: 700;
}

.hero-btn:hover {
  background: #eef2ff;
  color: #312e81;
}

.hero-quick {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 14px;
}

.hero-quick .soft {
  color: #a5b4fc;
}

.quick-tag {
  border: 1px solid rgba(255, 255, 255, 0.22);
  background: rgba(255, 255, 255, 0.08);
  color: #e0e7ff;
  border-radius: 999px;
  padding: 2px 11px;
  font-size: 12px;
  cursor: pointer;
}

.quick-tag:hover {
  background: rgba(255, 255, 255, 0.2);
}

.hero-ai {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #fde68a;
  font-weight: 600;
  font-size: 13px;
}

.filter {
  margin-top: -10px;
  position: relative;
  z-index: 2;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.filter-row {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.filter-label {
  width: 64px;
  flex-shrink: 0;
  font-weight: 700;
  color: var(--ink-2);
  font-size: 13px;
}

.filter-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.fchip {
  border: 1px solid var(--line);
  background: #fff;
  padding: 5px 14px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
  cursor: pointer;
  transition: all 0.16s;
}

.fchip:hover {
  border-color: #c7d2fe;
  color: var(--brand);
}

.fchip.active {
  background: var(--brand);
  border-color: var(--brand);
  color: #fff;
  box-shadow: 0 6px 14px rgba(79, 70, 229, 0.25);
}

.result-head {
  margin: 22px 2px 14px;
}

.cards {
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
}

.event-card {
  overflow: hidden;
  cursor: pointer;
  transition: transform 0.2s, box-shadow 0.2s;
  display: flex;
  flex-direction: column;
}

.event-card:hover {
  transform: translateY(-4px);
  box-shadow: var(--shadow-lg);
}

.cover {
  height: 148px;
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cover-emoji {
  font-size: 56px;
  filter: drop-shadow(0 6px 12px rgba(0, 0, 0, 0.25));
  opacity: 0.95;
}

.cover-cat {
  position: absolute;
  left: 14px;
  top: 12px;
  color: #fff;
  font-weight: 700;
  font-size: 13px;
  background: rgba(0, 0, 0, 0.22);
  padding: 2px 10px;
  border-radius: 999px;
  backdrop-filter: blur(4px);
}

.cover-price {
  position: absolute;
  right: 12px;
  bottom: 10px;
  background: rgba(17, 24, 39, 0.72);
  color: #fff;
  padding: 3px 11px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  backdrop-filter: blur(4px);
}

.cover-price.free {
  background: #059669;
}

.card-body {
  padding: 16px 18px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
}

.event-title {
  font-size: 17px;
  font-weight: 700;
  display: -webkit-box;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.event-desc {
  color: var(--muted);
  font-size: 13px;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 42px;
}

.meta {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-top: 2px;
}

.meta-line {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--ink-2);
  font-size: 13px;
}

.meta-line .el-icon {
  color: var(--brand);
  flex-shrink: 0;
}

.quota {
  margin-top: 4px;
}

.bar {
  height: 6px;
  border-radius: 999px;
  background: #eef0f5;
  overflow: hidden;
  margin-top: 5px;
}

.bar i {
  display: block;
  height: 100%;
  border-radius: 999px;
  transition: width 0.3s;
}

.foot {
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid #f1f2f6;
}

.detail-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  color: var(--brand);
  font-weight: 700;
  font-size: 13px;
}

@media (max-width: 768px) {
  .hero-greet h1 {
    font-size: 23px;
  }
  .hero-search {
    flex-direction: column;
  }
  .hero-ai {
    margin-left: 0;
  }
  .filter-label {
    width: auto;
  }
}
</style>
