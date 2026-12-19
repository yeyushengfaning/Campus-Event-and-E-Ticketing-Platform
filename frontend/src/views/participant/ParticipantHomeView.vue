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
import { categoryEmoji, fmtRange } from '@/utils/format'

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
  if (e.remainingQuota <= 0) return '#d9636b'
  if (remainPct(e) <= 20) return '#d99a3a'
  return '#2e9c74'
}

const COVER_PALETTES: Record<string, string> = {
  讲座: 'linear-gradient(135deg, #c9e9f7, #bde5d3)',
  演出: 'linear-gradient(135deg, #ffd9c9, #ffb9a8 55%, #ffe7a8)',
  竞赛: 'linear-gradient(135deg, #d9cff7, #ffc9b8)',
  社团: 'linear-gradient(135deg, #ffe7a8, #ffd9c9)',
  体育: 'linear-gradient(135deg, #bde5d3, #c9e9f7)'
}

function coverStyle(e: EventListItem) {
  return { background: COVER_PALETTES[e.category] || 'linear-gradient(135deg, #e9e2f8, #f6e7df)' }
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
  position: relative;
  overflow: hidden;
  width: calc(100% - 48px);
  max-width: 1132px;
  margin: 20px auto 0;
  border-radius: 30px;
  background: linear-gradient(120deg, #fff1e6 0%, #f3ecff 55%, #e9f8f1 100%);
  border: 1px solid rgba(255, 255, 255, 0.85);
  box-shadow: 0 18px 42px rgba(123, 108, 217, 0.13);
  color: var(--ink);
}

.hero::before,
.hero::after {
  content: '';
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
}

.hero::before {
  width: 230px;
  height: 230px;
  right: -50px;
  top: -90px;
  background: radial-gradient(circle, rgba(255, 231, 168, 0.92), rgba(255, 231, 168, 0) 70%);
}

.hero::after {
  width: 190px;
  height: 190px;
  right: 200px;
  bottom: -100px;
  background: radial-gradient(circle, rgba(189, 229, 211, 0.9), rgba(189, 229, 211, 0) 70%);
}

.hero-inner {
  position: relative;
  z-index: 1;
  max-width: none;
  margin: 0 auto;
  padding: 40px 34px 36px;
}

.hero-chip {
  display: inline-block;
  padding: 5px 14px;
  border-radius: 999px;
  background: #ffffff;
  color: var(--brand);
  font-size: 12px;
  font-weight: 700;
  margin-bottom: 15px;
  box-shadow: 0 4px 12px rgba(123, 108, 217, 0.13);
}

.hero-greet h1 {
  font-size: 36px;
  font-weight: 800;
  letter-spacing: -0.01em;
  color: var(--ink);
}

.hero-greet p {
  color: #7a7191;
  margin-top: 8px;
}

.hero-search {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 24px;
  max-width: 680px;
  padding: 6px 8px 6px 18px;
  background: #ffffff;
  border: 1.5px solid rgba(123, 108, 217, 0.16);
  border-radius: 999px;
  box-shadow: 0 10px 26px rgba(123, 108, 217, 0.13);
}

.hero-search :deep(.el-input__wrapper) {
  border-radius: 999px;
  box-shadow: none;
  height: 44px;
  background: transparent;
  padding-left: 4px;
}

.hero-search :deep(.el-input__wrapper.is-focus) {
  box-shadow: none;
}

.hero-btn {
  height: 46px;
  border-radius: 999px;
  padding: 0 26px;
  background: var(--brand);
  color: #ffffff;
  border: none;
  font-weight: 700;
  box-shadow: 0 8px 18px rgba(123, 108, 217, 0.35);
}

.hero-btn:hover {
  background: #6b5bcf;
  color: #ffffff;
}

.hero-quick {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 15px;
}

.hero-quick .soft {
  color: #8a819e;
}

.quick-tag {
  border: 1px solid rgba(123, 108, 217, 0.14);
  background: #ffffff;
  color: #6b5fc7;
  border-radius: 999px;
  padding: 2px 12px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.16s;
}

.quick-tag:hover {
  background: #f4f0ff;
  border-color: rgba(123, 108, 217, 0.3);
}

.hero-ai {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #e08b7a;
  font-weight: 700;
  font-size: 13px;
}

.filter {
  margin-top: -18px;
  position: relative;
  z-index: 2;
  display: flex;
  flex-direction: column;
  gap: 14px;
  background: rgba(255, 255, 255, 0.84);
  backdrop-filter: blur(8px);
  border: 1px solid rgba(123, 108, 217, 0.1);
  box-shadow: 0 10px 26px rgba(123, 108, 217, 0.09);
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
  border: 1px solid transparent;
  background: #f4f0ff;
  padding: 5px 14px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  color: #6b5fc7;
  cursor: pointer;
  transition: all 0.16s;
}

.fchip:hover {
  background: #ece6ff;
  color: var(--brand-dark);
}

.fchip.active {
  background: var(--brand);
  border-color: var(--brand);
  color: #ffffff;
  box-shadow: 0 6px 14px rgba(123, 108, 217, 0.3);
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
  transition: transform 0.22s, box-shadow 0.22s;
  display: flex;
  flex-direction: column;
  border-radius: 24px;
  border: 1px solid rgba(123, 108, 217, 0.08);
  box-shadow: 0 12px 30px rgba(123, 108, 217, 0.11);
}

.event-card:hover {
  transform: translateY(-5px);
  box-shadow: 0 22px 46px rgba(123, 108, 217, 0.18);
}

.cover {
  height: 152px;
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
  width: 74px;
  height: 74px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 36px;
  background: rgba(255, 255, 255, 0.58);
  backdrop-filter: blur(6px);
  box-shadow: 0 8px 18px rgba(61, 53, 80, 0.1);
}

.cover-cat {
  position: absolute;
  left: 14px;
  top: 14px;
  color: #6b5fc7;
  font-weight: 700;
  font-size: 12px;
  background: rgba(255, 255, 255, 0.84);
  padding: 3px 12px;
  border-radius: 999px;
  backdrop-filter: blur(6px);
  box-shadow: 0 4px 10px rgba(61, 53, 80, 0.08);
}

.cover-price {
  position: absolute;
  right: 14px;
  bottom: 12px;
  background: #ffffff;
  color: var(--ink);
  padding: 4px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  box-shadow: 0 6px 14px rgba(61, 53, 80, 0.12);
}

.cover-price.free {
  background: #e4f7ee;
  color: #2e9c74;
}

.card-body {
  padding: 18px 18px 16px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
}

.event-title {
  font-size: 17px;
  font-weight: 700;
  color: var(--ink);
  display: -webkit-box;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.event-desc {
  color: var(--muted);
  font-size: 13px;
  line-height: 1.65;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 43px;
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
  color: var(--muted);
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
  height: 8px;
  border-radius: 999px;
  background: #f1edf9;
  overflow: hidden;
  margin-top: 6px;
}

.bar i {
  display: block;
  height: 100%;
  border-radius: 999px;
  transition: width 0.3s;
  background-image: linear-gradient(135deg, rgba(255, 255, 255, 0.35), rgba(255, 255, 255, 0));
}

.foot {
  margin-top: auto;
  padding-top: 11px;
  border-top: 1px solid #f1edf9;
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
  .hero {
    width: calc(100% - 28px);
    margin-top: 12px;
    border-radius: 24px;
  }
  .hero-inner {
    padding: 28px 18px 26px;
  }
  .hero-greet h1 {
    font-size: 23px;
  }
  .hero-search {
    flex-direction: column;
    align-items: stretch;
    border-radius: 24px;
    padding: 10px;
    background: transparent;
    border: none;
    box-shadow: none;
  }
  .hero-search :deep(.el-input__wrapper) {
    background: #ffffff;
    border-radius: 999px;
    padding-left: 16px;
    box-shadow: 0 6px 18px rgba(123, 108, 217, 0.12);
  }
  .hero-ai {
    margin-left: 0;
  }
  .filter-label {
    width: auto;
  }
}
</style>
