<template>
  <div class="page page-wide">
    <!-- ================= 数据总览 ================= -->
    <template v-if="tab === 'overview'">
      <div class="page-head">
        <div>
          <div class="page-title">数据总览</div>
          <div class="page-sub">平台用户、活动、报名与核验的关键运营指标</div>
        </div>
        <el-button :loading="overviewLoading" @click="loadOverview">
          <el-icon style="margin-right: 4px"><Refresh /></el-icon>刷新
        </el-button>
      </div>

      <div v-loading="overviewLoading">
        <div class="stat-grid">
          <div class="stat-card indigo">
            <div class="stat-top">
              <span class="stat-ico">👥</span>
              <div class="stat-label">平台用户</div>
            </div>
            <div class="stat-num">{{ overview?.userCount ?? '—' }}</div>
            <div class="stat-sub">参与者 {{ overview?.participantCount ?? 0 }} · 组织者 {{ overview?.organizerCount ?? 0 }} · 核验员 {{ overview?.verifierCount ?? 0 }}</div>
          </div>
          <div class="stat-card emerald">
            <div class="stat-top">
              <span class="stat-ico">📅</span>
              <div class="stat-label">活动总数</div>
            </div>
            <div class="stat-num">{{ overview?.eventCount ?? '—' }}</div>
            <div class="stat-sub">已发布 {{ overview?.publishedEventCount ?? 0 }} 场</div>
          </div>
          <div class="stat-card amber">
            <div class="stat-top">
              <span class="stat-ico">⏳</span>
              <div class="stat-label">待审核活动</div>
            </div>
            <div class="stat-num">{{ overview?.pendingReviewCount ?? '—' }}</div>
            <div class="stat-sub">
              <el-link type="warning" :underline="false" @click="goTab('events')">前往审核 →</el-link>
            </div>
          </div>
          <div class="stat-card rose">
            <div class="stat-top">
              <span class="stat-ico">🎫</span>
              <div class="stat-label">报名总数</div>
            </div>
            <div class="stat-num">{{ overview?.registrationCount ?? '—' }}</div>
            <div class="stat-sub">已核验入场 {{ overview?.checkedInCount ?? 0 }} 人次</div>
          </div>
        </div>

        <div class="card card-pad" style="margin-top: 18px">
          <div class="panel-title" style="margin-bottom: 14px">快捷入口</div>
          <div class="quick-grid">
            <button v-for="q in quickEntries" :key="q.tab" type="button" class="quick-item" @click="goTab(q.tab)">
              <span class="quick-emoji">{{ q.emoji }}</span>
              <span class="quick-name">{{ q.label }}</span>
              <span class="quick-desc">{{ q.desc }}</span>
            </button>
          </div>
        </div>
      </div>
    </template>

    <!-- ================= 活动审核 ================= -->
    <template v-else-if="tab === 'events'">
      <div class="page-head">
        <div>
          <div class="page-title">活动审核</div>
          <div class="page-sub">审核组织者提交的活动；通过后公开展示，可下架违规活动并通知已报名用户</div>
        </div>
      </div>

      <div class="card card-pad">
        <div class="filters">
          <el-input
            v-model="evQuery.keyword"
            placeholder="搜索活动标题"
            clearable
            style="width: 230px"
            :prefix-icon="Search"
            @keyup.enter="searchEvents"
            @clear="searchEvents"
          />
          <el-select v-model="evQuery.status" placeholder="全部状态" clearable style="width: 150px" @change="searchEvents">
            <el-option v-for="(m, k) in EVENT_STATUS" :key="k" :label="m.label" :value="k" />
          </el-select>
          <el-button type="primary" plain @click="searchEvents">查询</el-button>
        </div>

        <el-table v-loading="eventsLoading" :data="events" style="margin-top: 14px" stripe>
          <el-table-column label="ID" prop="id" width="64" />
          <el-table-column label="活动" min-width="230">
            <template #default="{ row }">
              <div class="cell-title">
                <span>{{ row.title }}</span>
                <span class="chip gray">{{ row.category }}</span>
              </div>
              <div class="tiny soft">{{ row.location || '地点待定' }} · {{ row.organizerName || '组织者' }}{{ row.organizerOrgName ? `（${row.organizerOrgName}）` : '' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="活动时间" min-width="180">
            <template #default="{ row }">
              <span class="tiny">{{ row.earliestStart ? fmtRange(row.earliestStart, row.latestEnd) : '未配置场次' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="名额" width="120">
            <template #default="{ row }">
              <span class="tiny">余 {{ row.remainingQuota }} / {{ row.totalQuota }}</span>
              <div class="tiny soft">{{ row.sessionCount }} 个场次</div>
            </template>
          </el-table-column>
          <el-table-column label="状态" min-width="150">
            <template #default="{ row }">
              <el-tag :type="EVENT_STATUS[row.status]?.type || 'info'" round effect="light" size="small">
                {{ EVENT_STATUS[row.status]?.label || row.status }}
              </el-tag>
              <div v-if="row.status === 'REJECTED' && row.rejectReason" class="tiny reject-text">原因：{{ row.rejectReason }}</div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="230" fixed="right">
            <template #default="{ row }">
              <div class="row wrap" style="gap: 6px">
                <el-button size="small" plain @click="openEventDetail(row.id)">查看</el-button>
                <template v-if="row.status === 'PENDING_REVIEW'">
                  <el-button size="small" type="success" :loading="busyEventId === row.id" @click="approveEvent(row)">通过</el-button>
                  <el-button size="small" type="danger" plain :loading="busyEventId === row.id" @click="rejectEvent(row)">驳回</el-button>
                </template>
                <el-button v-if="row.status === 'PUBLISHED'" size="small" type="danger" plain :loading="busyEventId === row.id" @click="offlineEventRow(row)">下架</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="evTotal > evSize"
          layout="total, prev, pager, next"
          :total="evTotal"
          :page-size="evSize"
          :current-page="evPage"
          @current-change="onEventPage"
        />
      </div>
    </template>

    <!-- ================= 用户与角色 ================= -->
    <template v-else-if="tab === 'users'">
      <div class="page-head">
        <div>
          <div class="page-title">用户与角色</div>
          <div class="page-sub">参与者自行注册；组织者、核验员与运营账号由后台创建，可调整角色或禁用账号</div>
        </div>
        <el-button type="primary" size="large" @click="openCreateUser">
          <el-icon style="margin-right: 4px"><Plus /></el-icon>创建后台账号
        </el-button>
      </div>

      <div class="card card-pad">
        <div class="filters">
          <el-input
            v-model="userQuery.keyword"
            placeholder="搜索用户名 / 昵称 / 学号"
            clearable
            style="width: 230px"
            :prefix-icon="Search"
            @keyup.enter="searchUsers"
            @clear="searchUsers"
          />
          <el-select v-model="userQuery.role" placeholder="全部角色" clearable style="width: 160px" @change="searchUsers">
            <el-option v-for="(label, k) in ROLE_LABEL" :key="k" :label="label" :value="k" />
          </el-select>
          <el-button type="primary" plain @click="searchUsers">查询</el-button>
        </div>

        <el-table v-loading="usersLoading" :data="users" style="margin-top: 14px" stripe>
          <el-table-column label="ID" prop="id" width="64" />
          <el-table-column label="用户" min-width="180">
            <template #default="{ row }">
              <div class="cell-title">{{ row.nickname || row.username }}</div>
              <div class="tiny soft">@{{ row.username }} · ID {{ row.id }}</div>
            </template>
          </el-table-column>
          <el-table-column label="角色" width="130">
            <template #default="{ row }">
              <el-tag :type="roleTag(row.role)" effect="light" round size="small">{{ ROLE_LABEL[row.role] || row.role }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="学号" prop="studentNo" min-width="120">
            <template #default="{ row }">{{ row.studentNo || '—' }}</template>
          </el-table-column>
          <el-table-column label="联系方式" min-width="180">
            <template #default="{ row }">
              <div class="tiny">{{ row.phone || '—' }}</div>
              <div class="tiny soft">{{ row.email || '—' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="96">
            <template #default="{ row }">
              <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'danger'" effect="plain" size="small" round>
                {{ row.status === 'ACTIVE' ? '正常' : '已禁用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="190" fixed="right">
            <template #default="{ row }">
              <el-button size="small" plain @click="openRoleDialog(row)">调整角色</el-button>
              <el-button
                size="small"
                :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
                plain
                :loading="busyUserId === row.id"
                @click="toggleUserStatus(row)"
              >
                {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="userTotal > userSize"
          layout="total, prev, pager, next"
          :total="userTotal"
          :page-size="userSize"
          :current-page="userPage"
          @current-change="onUserPage"
        />
      </div>
    </template>

    <!-- ================= 核验员分配 ================= -->
    <template v-else-if="tab === 'staff'">
      <div class="page-head">
        <div>
          <div class="page-title">核验员分配</div>
          <div class="page-sub">将活动场次分配给核验员后，核验员只能核验被分配场次的门票</div>
        </div>
        <el-button type="primary" size="large" @click="openAssignDialog">
          <el-icon style="margin-right: 4px"><Plus /></el-icon>新增分配
        </el-button>
      </div>

      <div class="card card-pad">
        <div class="filters">
          <el-select v-model="staffVerifierId" placeholder="按核验员筛选" clearable style="width: 190px" @change="searchAssignments">
            <el-option v-for="v in verifiers" :key="v.id" :label="`${v.nickname || v.username}（${v.username}）`" :value="v.id" />
          </el-select>
          <el-button type="primary" plain @click="loadAssignments">刷新</el-button>
        </div>

        <el-table v-loading="assignLoading" :data="assignments" style="margin-top: 14px" stripe>
          <el-table-column label="ID" prop="id" width="64" />
          <el-table-column label="核验员" min-width="150">
            <template #default="{ row }">{{ row.verifierName || `#${row.verifierId}` }}</template>
          </el-table-column>
          <el-table-column label="活动" min-width="200">
            <template #default="{ row }">{{ row.eventTitle || '—' }}</template>
          </el-table-column>
          <el-table-column label="场次时间" min-width="180">
            <template #default="{ row }">{{ fmtRange(row.startTime, row.endTime) }}</template>
          </el-table-column>
          <el-table-column label="场地" min-width="130">
            <template #default="{ row }">{{ row.venueName || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="120" fixed="right">
            <template #default="{ row }">
              <el-button size="small" type="danger" plain :loading="busyAssignId === row.id" @click="removeAssignment(row)">取消分配</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="assignTotal > assignSize"
          layout="total, prev, pager, next"
          :total="assignTotal"
          :page-size="assignSize"
          :current-page="assignPage"
          @current-change="onAssignPage"
        />
      </div>
    </template>

    <!-- ================= 场地管理 ================= -->
    <template v-else-if="tab === 'venues'">
      <div class="page-head">
        <div>
          <div class="page-title">场地管理</div>
          <div class="page-sub">维护场地名称、位置与容量；停用后的场地不再对组织者开放选择</div>
        </div>
        <el-button type="primary" size="large" @click="openVenueDialog()">
          <el-icon style="margin-right: 4px"><Plus /></el-icon>新增场地
        </el-button>
      </div>

      <div class="card card-pad">
        <el-table v-loading="venuesLoading" :data="venues" stripe>
          <el-table-column label="ID" prop="id" width="70" />
          <el-table-column label="场地名称" min-width="200">
            <template #default="{ row }">
              <span class="cell-title">{{ row.name }}</span>
            </template>
          </el-table-column>
          <el-table-column label="位置" min-width="200">
            <template #default="{ row }">{{ row.location || '—' }}</template>
          </el-table-column>
          <el-table-column label="容量" width="110">
            <template #default="{ row }">{{ row.capacity }} 人</template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'" effect="plain" size="small" round>
                {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110" fixed="right">
            <template #default="{ row }">
              <el-button size="small" plain @click="openVenueDialog(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </template>

    <!-- ================= 名额审计 ================= -->
    <template v-else-if="tab === 'audits'">
      <div class="page-head">
        <div>
          <div class="page-title">名额审计</div>
          <div class="page-sub">记录所有票种名额调整（原名额 → 新名额、原因与操作人），用于排查超卖与人工改额</div>
        </div>
        <el-button :loading="auditsLoading" @click="loadAudits">
          <el-icon style="margin-right: 4px"><Refresh /></el-icon>刷新
        </el-button>
      </div>

      <div class="card card-pad">
        <el-table v-loading="auditsLoading" :data="audits" stripe>
          <el-table-column label="时间" min-width="160">
            <template #default="{ row }">{{ fmtTimeSec(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column label="活动" min-width="190">
            <template #default="{ row }">{{ row.eventTitle || '—' }}</template>
          </el-table-column>
          <el-table-column label="票种" min-width="140">
            <template #default="{ row }">{{ row.ticketTypeName || `#${row.ticketTypeId}` }}</template>
          </el-table-column>
          <el-table-column label="场次" width="80">
            <template #default="{ row }">#{{ row.sessionId ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="名额变化" width="160">
            <template #default="{ row }">
              <span class="soft">{{ row.oldTotalQuota ?? '—' }}</span>
              <span class="soft"> → </span>
              <b>{{ row.newTotalQuota ?? '—' }}</b>
              <span v-if="row.oldTotalQuota != null && row.newTotalQuota != null" class="delta" :class="row.newTotalQuota >= row.oldTotalQuota ? 'up' : 'down'">
                {{ row.newTotalQuota >= row.oldTotalQuota ? '+' : '' }}{{ row.newTotalQuota - row.oldTotalQuota }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="原因" min-width="180">
            <template #default="{ row }">{{ row.reason || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作人" width="120">
            <template #default="{ row }">{{ row.operatorName || (row.operatorId ? `#${row.operatorId}` : '—') }}</template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="auditTotal > auditSize"
          layout="total, prev, pager, next"
          :total="auditTotal"
          :page-size="auditSize"
          :current-page="auditPage"
          @current-change="onAuditPage"
        />
      </div>
    </template>

    <!-- ================= 活动详情弹窗 ================= -->
    <el-dialog v-model="detailVisible" :title="detail ? `活动详情 · #${detail.id}` : '活动详情'" width="720px" destroy-on-close>
      <div v-loading="detailLoading" style="min-height: 160px">
        <template v-if="detail">
          <div class="row wrap" style="gap: 8px; margin-bottom: 10px">
            <el-tag :type="EVENT_STATUS[detail.status]?.type || 'info'" round effect="dark" size="small">
              {{ EVENT_STATUS[detail.status]?.label || detail.status }}
            </el-tag>
            <span class="chip gray">{{ detail.category }}</span>
            <span v-if="detail.tags" class="tiny soft">标签：{{ detail.tags }}</span>
          </div>
          <h3 class="detail-title">{{ detail.title }}</h3>
          <div class="detail-meta">
            <span>组织者：{{ detail.organizerName || '—' }}{{ detail.organizerOrgName ? `（${detail.organizerOrgName}）` : '' }}</span>
            <span>地点：{{ detail.location || '—' }}</span>
            <span>创建时间：{{ fmtTime(detail.createdAt) }}</span>
          </div>
          <div v-if="detail.status === 'REJECTED' && detail.rejectReason" class="reject-box">驳回原因：{{ detail.rejectReason }}</div>
          <div class="detail-block">
            <div class="detail-label">活动介绍</div>
            <p class="detail-text">{{ detail.description || '暂无介绍' }}</p>
          </div>
          <div v-if="detail.notice" class="detail-block">
            <div class="detail-label">参与须知</div>
            <p class="detail-text">{{ detail.notice }}</p>
          </div>
          <div class="detail-block">
            <div class="detail-label">场次与票种</div>
            <div v-if="detail.sessions.length" class="session-list">
              <div v-for="s in detail.sessions" :key="s.id" class="session-item">
                <div class="row-between wrap" style="gap: 8px">
                  <b class="tiny">{{ fmtRange(s.startTime, s.endTime) }}</b>
                  <span class="tiny soft">{{ s.venueName || '场地待定' }}{{ s.venueLocation ? `（${s.venueLocation}）` : '' }} · 截止 {{ fmtTime(s.registrationDeadline) }}</span>
                </div>
                <div class="ticket-chips">
                  <span v-for="t in s.ticketTypes" :key="t.id" class="chip" :class="t.kind === 'FREE' ? 'green' : 'amber'">
                    {{ t.name }} · {{ money(t.price) }} · 余 {{ t.remainingQuota }}/{{ t.totalQuota }}
                  </span>
                  <span v-if="!s.ticketTypes.length" class="tiny soft">尚未配置票种</span>
                </div>
              </div>
            </div>
            <div v-else class="tiny soft">尚未配置场次</div>
          </div>
        </template>
      </div>
      <template #footer>
        <div class="row" style="justify-content: flex-end; gap: 8px">
          <el-button @click="detailVisible = false">关闭</el-button>
          <template v-if="detail && detail.status === 'PENDING_REVIEW'">
            <el-button type="danger" plain :loading="busyEventId === detail.id" @click="rejectEvent(detail)">驳回</el-button>
            <el-button type="success" :loading="busyEventId === detail.id" @click="approveEvent(detail)">通过并发布</el-button>
          </template>
        </div>
      </template>
    </el-dialog>

    <!-- ================= 创建后台账号弹窗 ================= -->
    <el-dialog v-model="createUserVisible" title="创建后台账号" width="540px" destroy-on-close>
      <el-form ref="createUserFormRef" :model="createUserForm" :rules="createUserRules" label-width="90px">
        <el-form-item label="角色" prop="role">
          <el-select v-model="createUserForm.role" placeholder="选择角色" style="width: 100%">
            <el-option label="活动组织者" value="ORGANIZER" />
            <el-option label="现场核验员" value="VERIFIER" />
            <el-option label="运营管理员" value="ADMIN" />
          </el-select>
        </el-form-item>
        <el-form-item label="用户名" prop="username">
          <el-input v-model="createUserForm.username" placeholder="3-30 位登录用户名" maxlength="30" />
        </el-form-item>
        <el-form-item label="初始密码" prop="password">
          <el-input v-model="createUserForm.password" type="password" show-password placeholder="6-64 位密码" maxlength="64" />
        </el-form-item>
        <el-form-item label="昵称">
          <el-input v-model="createUserForm.nickname" placeholder="显示名称（可选）" maxlength="50" />
        </el-form-item>
        <template v-if="createUserForm.role === 'ORGANIZER'">
          <el-form-item label="组织名称">
            <el-input v-model="createUserForm.orgName" placeholder="如：校学生会" maxlength="100" />
          </el-form-item>
          <el-form-item label="联系方式">
            <el-input v-model="createUserForm.contact" placeholder="电话或邮箱（可选）" maxlength="100" />
          </el-form-item>
        </template>
        <el-form-item label="学号">
          <el-input v-model="createUserForm.studentNo" placeholder="可选" maxlength="30" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="createUserForm.phone" placeholder="可选" maxlength="20" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="createUserForm.email" placeholder="可选，如 name@campus.edu.cn" maxlength="100" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createUserVisible = false">取消</el-button>
        <el-button type="primary" :loading="createUserLoading" @click="submitCreateUser">创建账号</el-button>
      </template>
    </el-dialog>

    <!-- ================= 调整角色弹窗 ================= -->
    <el-dialog v-model="roleVisible" title="调整用户角色" width="420px" destroy-on-close>
      <div class="tiny soft" style="margin-bottom: 12px">
        用户：<b>{{ roleTarget?.nickname || roleTarget?.username }}</b>（@{{ roleTarget?.username }}）
      </div>
      <el-select v-model="roleValue" style="width: 100%">
        <el-option v-for="(label, k) in ROLE_LABEL" :key="k" :label="`${label}（${k}）`" :value="k" />
      </el-select>
      <p class="tiny soft" style="margin-top: 10px">角色变更后，该用户原有登录令牌将失效，需要重新登录。</p>
      <template #footer>
        <el-button @click="roleVisible = false">取消</el-button>
        <el-button type="primary" :loading="roleSaving" @click="submitRole">保存</el-button>
      </template>
    </el-dialog>

    <!-- ================= 新增核验员分配弹窗 ================= -->
    <el-dialog v-model="assignVisible" title="新增核验员分配" width="500px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="核验员" required>
          <el-select v-model="assignForm.verifierId" placeholder="选择核验员" style="width: 100%">
            <el-option v-for="v in verifiers" :key="v.id" :label="`${v.nickname || v.username}（@${v.username}）`" :value="v.id" />
          </el-select>
          <div v-if="!verifiers.length" class="tiny soft" style="margin-top: 6px">暂无核验员账号，请先在「用户与角色」中创建。</div>
        </el-form-item>
        <el-form-item label="活动" required>
          <el-select v-model="assignForm.eventId" placeholder="选择已发布活动" style="width: 100%" @change="onAssignEventChange">
            <el-option v-for="e in assignEvents" :key="e.id" :label="`${e.title}（#${e.id}）`" :value="e.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="场次" required>
          <el-select v-model="assignForm.sessionId" placeholder="选择场次" style="width: 100%" :disabled="!assignForm.eventId">
            <el-option
              v-for="s in assignSessions"
              :key="s.id"
              :label="`#${s.id} · ${fmtRange(s.startTime, s.endTime)} · ${s.venueName || '场地待定'}`"
              :value="s.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="assignVisible = false">取消</el-button>
        <el-button type="primary" :loading="assignSaving" @click="submitAssign">确认分配</el-button>
      </template>
    </el-dialog>

    <!-- ================= 场地新增/编辑弹窗 ================= -->
    <el-dialog v-model="venueVisible" :title="venueEditId ? '编辑场地' : '新增场地'" width="480px" destroy-on-close>
      <el-form ref="venueFormRef" :model="venueForm" :rules="venueRules" label-width="80px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="venueForm.name" placeholder="如：学术报告厅" maxlength="100" />
        </el-form-item>
        <el-form-item label="位置" prop="location">
          <el-input v-model="venueForm.location" placeholder="如：图书馆一楼" maxlength="200" />
        </el-form-item>
        <el-form-item label="容量" prop="capacity">
          <el-input-number v-model="venueForm.capacity" :min="1" :max="100000" style="width: 100%" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="venueForm.status">
            <el-radio value="ACTIVE">启用</el-radio>
            <el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="venueVisible = false">取消</el-button>
        <el-button type="primary" :loading="venueSaving" @click="submitVenue">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { adminApi } from '@/api'
import type {
  AdminOverviewView, EventDetailView, EventListItem, InventoryAuditView, SessionView, StaffAssignmentView, UserView, VenueView
} from '@/api/types'
import { EVENT_STATUS, ROLE_LABEL, fmtRange, fmtTime, fmtTimeSec, money } from '@/utils/format'

const route = useRoute()
const router = useRouter()

const TABS = ['overview', 'events', 'users', 'staff', 'venues', 'audits'] as const
const tab = ref<string>('overview')

const quickEntries = [
  { tab: 'events', emoji: '📋', label: '活动审核', desc: '通过 / 驳回 / 下架活动' },
  { tab: 'users', emoji: '👥', label: '用户与角色', desc: '创建后台账号、禁用用户' },
  { tab: 'staff', emoji: '🎫', label: '核验员分配', desc: '为核验员分配负责场次' },
  { tab: 'venues', emoji: '🏫', label: '场地管理', desc: '维护场地与容量' },
  { tab: 'audits', emoji: '🧾', label: '名额审计', desc: '查看名额调整记录' }
]

function goTab(key: string) {
  router.replace({ path: '/admin', query: { tab: key } })
}

function parseTab(): string {
  const raw = String(route.query.tab || 'overview')
  return (TABS as readonly string[]).includes(raw) ? raw : 'overview'
}

function roleTag(role: string): 'success' | 'warning' | 'danger' | 'info' {
  if (role === 'ORGANIZER') return 'success'
  if (role === 'VERIFIER') return 'warning'
  if (role === 'ADMIN') return 'danger'
  return 'info'
}

// ============================================================ 总览
const overview = ref<AdminOverviewView | null>(null)
const overviewLoading = ref(false)

async function loadOverview() {
  overviewLoading.value = true
  try {
    overview.value = await adminApi.overview()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载数据总览失败')
  } finally {
    overviewLoading.value = false
  }
}

// ============================================================ 活动审核
const events = ref<EventListItem[]>([])
const evTotal = ref(0)
const evPage = ref(1)
const evSize = 10
const eventsLoading = ref(false)
const busyEventId = ref<number | null>(null)
const evQuery = reactive({ status: '', keyword: '' })

async function loadEvents() {
  eventsLoading.value = true
  try {
    const res = await adminApi.events({
      status: evQuery.status || undefined,
      keyword: evQuery.keyword || undefined,
      page: evPage.value,
      size: evSize
    })
    events.value = res.records
    evTotal.value = res.total
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载活动列表失败')
  } finally {
    eventsLoading.value = false
  }
}

function searchEvents() {
  evPage.value = 1
  loadEvents()
}

function onEventPage(p: number) {
  evPage.value = p
  loadEvents()
}

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<EventDetailView | null>(null)

async function openEventDetail(id: number) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await adminApi.eventDetail(id)
  } catch (e: any) {
    ElMessage.error(e?.message || '加载活动详情失败')
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

async function approveEvent(row: { id: number; title?: string }) {
  try {
    await ElMessageBox.confirm(
      `确认通过活动「${row.title || '#' + row.id}」的审核？通过后活动将立即公开展示，学生可查看并报名。`,
      '审核通过',
      { type: 'success', confirmButtonText: '通过并发布', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  busyEventId.value = row.id
  try {
    await adminApi.review(row.id, { approved: true })
    ElMessage.success('审核通过，活动已发布并通知组织者')
    detailVisible.value = false
    await loadEvents()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '审核失败')
  } finally {
    busyEventId.value = null
  }
}

async function rejectEvent(row: { id: number; title?: string }) {
  let reason = ''
  try {
    const res = await ElMessageBox.prompt(
      `请填写活动「${row.title || '#' + row.id}」的驳回原因，组织者将看到该原因并修改后重新提交。`,
      '驳回活动',
      {
        type: 'warning',
        confirmButtonText: '确认驳回',
        cancelButtonText: '取消',
        inputType: 'textarea',
        inputPlaceholder: '驳回原因（必填，最多 500 字）',
        inputValidator: (v: string) => (v && v.trim().length > 0 ? true : '驳回原因不能为空')
      }
    )
    reason = String(res.value || '').trim()
  } catch {
    return
  }
  if (!reason) return
  busyEventId.value = row.id
  try {
    await adminApi.review(row.id, { approved: false, reason })
    ElMessage.success('已驳回活动并通知组织者')
    detailVisible.value = false
    await loadEvents()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '驳回失败')
  } finally {
    busyEventId.value = null
  }
}

async function offlineEventRow(row: { id: number; title?: string }) {
  try {
    await ElMessageBox.confirm(
      `确认下架活动「${row.title || '#' + row.id}」？下架后活动将不再公开展示，并会通知已报名用户。`,
      '下架活动',
      { type: 'warning', confirmButtonText: '确认下架', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  busyEventId.value = row.id
  try {
    await adminApi.offlineEvent(row.id)
    ElMessage.success('活动已下架并通知相关用户')
    await loadEvents()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '下架失败')
  } finally {
    busyEventId.value = null
  }
}

// ============================================================ 用户与角色
const users = ref<UserView[]>([])
const userTotal = ref(0)
const userPage = ref(1)
const userSize = 10
const usersLoading = ref(false)
const busyUserId = ref<number | null>(null)
const userQuery = reactive({ keyword: '', role: '' })

async function loadUsers() {
  usersLoading.value = true
  try {
    const res = await adminApi.users({
      keyword: userQuery.keyword || undefined,
      role: userQuery.role || undefined,
      page: userPage.value,
      size: userSize
    })
    users.value = res.records
    userTotal.value = res.total
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载用户列表失败')
  } finally {
    usersLoading.value = false
  }
}

function searchUsers() {
  userPage.value = 1
  loadUsers()
}

function onUserPage(p: number) {
  userPage.value = p
  loadUsers()
}

const createUserVisible = ref(false)
const createUserLoading = ref(false)
const createUserFormRef = ref<FormInstance>()
const createUserForm = reactive({
  role: 'ORGANIZER',
  username: '',
  password: '',
  nickname: '',
  orgName: '',
  contact: '',
  studentNo: '',
  phone: '',
  email: ''
})

const createUserRules: FormRules = {
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 30, message: '用户名长度为 3-30 位', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码长度为 6-64 位', trigger: 'blur' }
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}

function openCreateUser() {
  createUserForm.role = 'ORGANIZER'
  createUserForm.username = ''
  createUserForm.password = ''
  createUserForm.nickname = ''
  createUserForm.orgName = ''
  createUserForm.contact = ''
  createUserForm.studentNo = ''
  createUserForm.phone = ''
  createUserForm.email = ''
  createUserVisible.value = true
}

async function submitCreateUser() {
  const form = createUserFormRef.value
  if (form) {
    const ok = await form.validate().catch(() => false)
    if (!ok) return
  }
  createUserLoading.value = true
  try {
    const payload: Record<string, any> = {
      role: createUserForm.role,
      username: createUserForm.username.trim(),
      password: createUserForm.password,
      nickname: createUserForm.nickname.trim() || undefined,
      studentNo: createUserForm.studentNo.trim() || undefined,
      phone: createUserForm.phone.trim() || undefined,
      email: createUserForm.email.trim() || undefined
    }
    if (createUserForm.role === 'ORGANIZER') {
      payload.orgName = createUserForm.orgName.trim() || undefined
      payload.contact = createUserForm.contact.trim() || undefined
    }
    const created = await adminApi.createUser(payload)
    ElMessage.success(`账号「${created.username}」创建成功`)
    createUserVisible.value = false
    await loadUsers()
    if (created.role === 'VERIFIER') await loadVerifiers()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '创建账号失败')
  } finally {
    createUserLoading.value = false
  }
}

const roleVisible = ref(false)
const roleSaving = ref(false)
const roleTarget = ref<UserView | null>(null)
const roleValue = ref('')

function openRoleDialog(row: UserView) {
  roleTarget.value = row
  roleValue.value = row.role
  roleVisible.value = true
}

async function submitRole() {
  const target = roleTarget.value
  if (!target) return
  if (roleValue.value === target.role) {
    roleVisible.value = false
    return
  }
  roleSaving.value = true
  try {
    await adminApi.updateRole(target.id, roleValue.value)
    ElMessage.success('角色已更新，该用户需重新登录')
    roleVisible.value = false
    await loadUsers()
    if (roleValue.value === 'VERIFIER' || target.role === 'VERIFIER') await loadVerifiers()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '调整角色失败')
  } finally {
    roleSaving.value = false
  }
}

async function toggleUserStatus(row: UserView) {
  const disabling = row.status === 'ACTIVE'
  try {
    await ElMessageBox.confirm(
      disabling
        ? `确认禁用用户「${row.nickname || row.username}」？禁用后该用户无法登录，已签发的令牌立即失效。`
        : `确认重新启用用户「${row.nickname || row.username}」？`,
      disabling ? '禁用用户' : '启用用户',
      { type: disabling ? 'warning' : 'info', confirmButtonText: disabling ? '确认禁用' : '确认启用', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  busyUserId.value = row.id
  try {
    await adminApi.updateStatus(row.id, disabling ? 'DISABLED' : 'ACTIVE')
    ElMessage.success(disabling ? '用户已禁用' : '用户已启用')
    await loadUsers()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '操作失败')
  } finally {
    busyUserId.value = null
  }
}

// ============================================================ 核验员分配
const assignments = ref<StaffAssignmentView[]>([])
const assignTotal = ref(0)
const assignPage = ref(1)
const assignSize = 10
const assignLoading = ref(false)
const busyAssignId = ref<number | null>(null)
const staffVerifierId = ref<number | undefined>(undefined)
const verifiers = ref<UserView[]>([])

async function loadVerifiers() {
  try {
    const res = await adminApi.users({ role: 'VERIFIER', page: 1, size: 200 })
    verifiers.value = res.records
  } catch {
    /* 忽略：不影响主流程 */
  }
}

async function loadAssignments() {
  assignLoading.value = true
  try {
    const res = await adminApi.assignments({
      verifierId: staffVerifierId.value || undefined,
      page: assignPage.value,
      size: assignSize
    })
    assignments.value = res.records
    assignTotal.value = res.total
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载分配列表失败')
  } finally {
    assignLoading.value = false
  }
}

function searchAssignments() {
  assignPage.value = 1
  loadAssignments()
}

function onAssignPage(p: number) {
  assignPage.value = p
  loadAssignments()
}

const assignVisible = ref(false)
const assignSaving = ref(false)
const assignEvents = ref<EventListItem[]>([])
const assignSessions = ref<SessionView[]>([])
const assignForm = reactive<{ verifierId: number | null; eventId: number | null; sessionId: number | null }>({
  verifierId: null,
  eventId: null,
  sessionId: null
})

async function openAssignDialog() {
  assignForm.verifierId = null
  assignForm.eventId = null
  assignForm.sessionId = null
  assignSessions.value = []
  assignVisible.value = true
  if (!verifiers.value.length) await loadVerifiers()
  try {
    const res = await adminApi.events({ status: 'PUBLISHED', page: 1, size: 100 })
    assignEvents.value = res.records
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载活动列表失败')
  }
}

async function onAssignEventChange(eventId: number | null) {
  assignForm.sessionId = null
  assignSessions.value = []
  if (!eventId) return
  try {
    const d = await adminApi.eventDetail(eventId)
    assignSessions.value = d.sessions || []
    if (assignSessions.value.length === 1) assignForm.sessionId = assignSessions.value[0].id
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载场次失败')
  }
}

async function submitAssign() {
  if (!assignForm.verifierId) {
    ElMessage.warning('请选择核验员')
    return
  }
  if (!assignForm.sessionId) {
    ElMessage.warning('请选择场次')
    return
  }
  assignSaving.value = true
  try {
    await adminApi.assignStaff({ verifierId: assignForm.verifierId, sessionId: assignForm.sessionId })
    ElMessage.success('核验场次分配成功')
    assignVisible.value = false
    await loadAssignments()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '分配失败')
  } finally {
    assignSaving.value = false
  }
}

async function removeAssignment(row: StaffAssignmentView) {
  try {
    await ElMessageBox.confirm(
      `确认取消核验员「${row.verifierName || '#' + row.verifierId}」对活动「${row.eventTitle || '#' + row.eventId}」该场次的核验分配？`,
      '取消分配',
      { type: 'warning', confirmButtonText: '确认取消', cancelButtonText: '保留' }
    )
  } catch {
    return
  }
  busyAssignId.value = row.id
  try {
    await adminApi.removeAssignment(row.id)
    ElMessage.success('已取消该场次分配')
    await loadAssignments()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '取消分配失败')
  } finally {
    busyAssignId.value = null
  }
}

// ============================================================ 场地管理
const venues = ref<VenueView[]>([])
const venuesLoading = ref(false)
const venueVisible = ref(false)
const venueSaving = ref(false)
const venueEditId = ref<number | null>(null)
const venueFormRef = ref<FormInstance>()
const venueForm = reactive({ name: '', location: '', capacity: 100, status: 'ACTIVE' })

const venueRules: FormRules = {
  name: [{ required: true, message: '请输入场地名称', trigger: 'blur' }],
  capacity: [{ required: true, message: '请输入场地容量', trigger: 'blur' }]
}

async function loadVenues() {
  venuesLoading.value = true
  try {
    venues.value = await adminApi.venues()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载场地列表失败')
  } finally {
    venuesLoading.value = false
  }
}

function openVenueDialog(row?: VenueView) {
  if (row) {
    venueEditId.value = row.id
    venueForm.name = row.name
    venueForm.location = row.location || ''
    venueForm.capacity = row.capacity
    venueForm.status = row.status || 'ACTIVE'
  } else {
    venueEditId.value = null
    venueForm.name = ''
    venueForm.location = ''
    venueForm.capacity = 100
    venueForm.status = 'ACTIVE'
  }
  venueVisible.value = true
}

async function submitVenue() {
  const form = venueFormRef.value
  if (form) {
    const ok = await form.validate().catch(() => false)
    if (!ok) return
  }
  venueSaving.value = true
  try {
    const payload = {
      name: venueForm.name.trim(),
      location: venueForm.location.trim() || undefined,
      capacity: venueForm.capacity,
      status: venueForm.status
    }
    if (venueEditId.value) {
      await adminApi.updateVenue(venueEditId.value, payload)
      ElMessage.success('场地已更新')
    } else {
      await adminApi.createVenue(payload)
      ElMessage.success('场地已创建')
    }
    venueVisible.value = false
    await loadVenues()
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '保存场地失败')
  } finally {
    venueSaving.value = false
  }
}

// ============================================================ 名额审计
const audits = ref<InventoryAuditView[]>([])
const auditTotal = ref(0)
const auditPage = ref(1)
const auditSize = 10
const auditsLoading = ref(false)

async function loadAudits() {
  auditsLoading.value = true
  try {
    const res = await adminApi.audits({ page: auditPage.value, size: auditSize })
    audits.value = res.records
    auditTotal.value = res.total
  } catch (e: any) {
    if (e?.code !== 401) ElMessage.error(e?.message || '加载名额审计失败')
  } finally {
    auditsLoading.value = false
  }
}

function onAuditPage(p: number) {
  auditPage.value = p
  loadAudits()
}

// ============================================================ tab 切换
function loadCurrentTab() {
  const t = tab.value
  if (t === 'overview') loadOverview()
  else if (t === 'events') loadEvents()
  else if (t === 'users') loadUsers()
  else if (t === 'staff') {
    loadVerifiers()
    loadAssignments()
  } else if (t === 'venues') loadVenues()
  else if (t === 'audits') loadAudits()
}

watch(
  () => route.query.tab,
  () => {
    const next = parseTab()
    if (next !== tab.value) {
      tab.value = next
    }
    detailVisible.value = false
    loadCurrentTab()
  }
)

onMounted(() => {
  tab.value = parseTab()
  loadCurrentTab()
})
</script>

<style scoped>
.filters {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.panel-title {
  font-weight: 700;
  font-size: 15px;
}

/* ---------------- 总览统计 ---------------- */
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.stat-card {
  border-radius: 24px;
  padding: 20px 22px;
  color: var(--ink);
  box-shadow: var(--shadow);
  border: 1px solid rgba(123, 108, 217, 0.08);
  background: #fff;
  position: relative;
  overflow: hidden;
}

.stat-card.indigo { background: linear-gradient(135deg, #f3efff, #e9e2ff); }
.stat-card.emerald { background: linear-gradient(135deg, #edfaf4, #dff4ea); }
.stat-card.amber { background: linear-gradient(135deg, #fffbee, #fff1d6); }
.stat-card.rose { background: linear-gradient(135deg, #fff3ee, #ffe7e4); }

.stat-top {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.stat-ico {
  width: 38px;
  height: 38px;
  border-radius: 13px;
  background: rgba(255, 255, 255, 0.78);
  display: grid;
  place-items: center;
  font-size: 18px;
  box-shadow: 0 4px 10px rgba(61, 53, 80, 0.06);
  flex: none;
}

.stat-label {
  font-size: 13px;
  color: #6b6382;
  font-weight: 700;
}

.stat-num {
  font-size: 34px;
  font-weight: 800;
  line-height: 1.25;
  margin: 2px 0;
  letter-spacing: -0.02em;
  color: var(--ink);
}

.stat-sub {
  font-size: 12px;
  color: var(--muted);
}

.stat-card :deep(.el-link) {
  color: var(--brand) !important;
  font-size: 12px;
  font-weight: 600;
  text-decoration: none;
}

.quick-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 12px;
}

.quick-item {
  text-align: left;
  border: 1px solid rgba(123, 108, 217, 0.1);
  background: #fdfbff;
  border-radius: 18px;
  padding: 14px 16px;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 3px;
  transition: all 0.18s;
  font-family: inherit;
}

.quick-item:hover {
  border-color: rgba(123, 108, 217, 0.28);
  background: #f8f5ff;
  transform: translateY(-3px);
  box-shadow: 0 12px 26px rgba(123, 108, 217, 0.14);
}

.quick-emoji {
  width: 38px;
  height: 38px;
  border-radius: 13px;
  background: #f4f0ff;
  display: grid;
  place-items: center;
  font-size: 19px;
  margin-bottom: 4px;
}

.quick-item:nth-child(4n + 1) .quick-emoji { background: #fff3ec; }
.quick-item:nth-child(4n + 2) .quick-emoji { background: #e9f8f1; }
.quick-item:nth-child(4n + 3) .quick-emoji { background: #fff8e1; }
.quick-item:nth-child(4n + 4) .quick-emoji { background: #eef4ff; }

.quick-name {
  font-weight: 700;
  color: var(--ink);
  font-size: 14px;
}

.quick-desc {
  font-size: 12px;
  color: var(--muted);
}

/* ---------------- 表格单元 ---------------- */
.cell-title {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-weight: 600;
  color: var(--ink);
}

.reject-text {
  color: #b84a52;
  margin-top: 4px;
  line-height: 1.5;
  word-break: break-word;
}

.reject-box {
  background: #fff1f1;
  border: 1px solid #f4cdd0;
  color: #b84a52;
  border-radius: 14px;
  padding: 8px 12px;
  font-size: 12px;
  margin: 10px 0;
  line-height: 1.6;
}

/* ---------------- 活动详情 ---------------- */
.detail-title {
  font-size: 18px;
  font-weight: 800;
  margin-bottom: 6px;
}

.detail-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 16px;
  font-size: 12px;
  color: var(--muted);
  margin-bottom: 6px;
}

.detail-block {
  margin-top: 14px;
}

.detail-label {
  font-size: 12px;
  font-weight: 700;
  color: var(--muted);
  margin-bottom: 5px;
}

.detail-text {
  font-size: 13px;
  color: var(--ink-2);
  white-space: pre-wrap;
  line-height: 1.7;
  background: #fbf9fe;
  border-radius: 14px;
  padding: 10px 12px;
}

.session-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.session-item {
  border: 1px solid rgba(123, 108, 217, 0.14);
  border-radius: 16px;
  padding: 10px 12px;
  background: #fdfbff;
}

.ticket-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}

/* ---------------- 审计差额 ---------------- */
.delta {
  margin-left: 6px;
  font-weight: 700;
  font-size: 12px;
}

.delta.up { color: var(--ok); }
.delta.down { color: var(--danger); }

@media (max-width: 960px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 560px) {
  .stat-grid {
    grid-template-columns: 1fr;
  }
}
</style>
