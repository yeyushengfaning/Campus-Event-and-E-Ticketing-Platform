<template>
  <el-dropdown trigger="click" @command="onCommand">
    <button class="user-btn" type="button">
      <img v-if="auth.user?.avatarUrl" :src="auth.user.avatarUrl" class="avatar-img" alt="头像" />
      <span v-else class="avatar-fallback">{{ initials(auth.displayName) }}</span>
      <span class="user-meta">
        <b>{{ auth.displayName }}</b>
        <small>{{ ROLE_LABEL[auth.role] }}</small>
      </span>
      <el-icon class="caret"><ArrowDown /></el-icon>
    </button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item command="profile">
          <el-icon><User /></el-icon>个人资料
        </el-dropdown-item>
        <el-dropdown-item command="notifications" v-if="auth.role !== 'PARTICIPANT'">
          <el-icon><Bell /></el-icon>消息通知
        </el-dropdown-item>
        <el-dropdown-item divided command="logout">
          <el-icon><SwitchButton /></el-icon>退出登录
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>

  <el-dialog v-model="visible" title="个人资料" width="480px" :close-on-click-modal="false" append-to-body>
    <div class="profile-top">
      <div class="avatar-wrap">
        <img v-if="auth.user?.avatarUrl" :src="auth.user.avatarUrl" class="avatar-big" alt="头像" />
        <span v-else class="avatar-big avatar-fallback-big">{{ initials(auth.displayName) }}</span>
      </div>
      <div class="grow">
        <div class="profile-name">{{ auth.displayName }}</div>
        <div class="row" style="margin-top: 6px; gap: 8px">
          <span class="chip">{{ ROLE_LABEL[auth.role] }}</span>
          <span class="chip gray">@{{ auth.user?.username }}</span>
        </div>
        <el-upload
          class="avatar-upload"
          :show-file-list="false"
          accept="image/png,image/jpeg,image/webp,image/gif"
          :http-request="doUpload"
        >
          <el-button size="small" :loading="uploading" style="margin-top: 10px">更换头像</el-button>
        </el-upload>
      </div>
    </div>
    <div class="divider" />
    <el-form label-width="78px" label-position="left">
      <el-form-item label="昵称">
        <el-input v-model="form.nickname" maxlength="50" placeholder="请输入昵称" />
      </el-form-item>
      <el-form-item label="学号" v-if="auth.role === 'PARTICIPANT'">
        <el-input v-model="form.studentNo" maxlength="30" placeholder="请输入学号" />
      </el-form-item>
      <el-form-item label="手机号">
        <el-input v-model="form.phone" maxlength="20" placeholder="请输入手机号" />
      </el-form-item>
      <el-form-item label="邮箱">
        <el-input v-model="form.email" maxlength="100" placeholder="name@example.com" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存修改</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowDown, User, Bell, SwitchButton } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useNotifyStore } from '@/stores/notify'
import { authApi } from '@/api'
import { ROLE_LABEL, initials } from '@/utils/format'

const auth = useAuthStore()
const notify = useNotifyStore()
const router = useRouter()

const visible = ref(false)
const saving = ref(false)
const uploading = ref(false)
const form = reactive({ nickname: '', studentNo: '', phone: '', email: '' })

function onCommand(cmd: string) {
  if (cmd === 'profile') openProfile()
  else if (cmd === 'notifications') router.push('/notifications')
  else if (cmd === 'logout') doLogout()
}

function openProfile() {
  form.nickname = auth.user?.nickname || ''
  form.studentNo = auth.user?.studentNo || ''
  form.phone = auth.user?.phone || ''
  form.email = auth.user?.email || ''
  visible.value = true
}

async function save() {
  if (form.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email)) {
    ElMessage.warning('邮箱格式不正确')
    return
  }
  saving.value = true
  try {
    const user = await authApi.updateProfile({ ...form })
    auth.setUser(user)
    ElMessage.success('资料已更新')
    visible.value = false
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function doUpload(options: any) {
  const file: File = options.file
  if (!file) return
  if (!['image/jpeg', 'image/png', 'image/webp', 'image/gif'].includes(file.type)) {
    ElMessage.warning('仅支持 jpg / png / webp / gif 图片')
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.warning('图片不能超过 5MB')
    return
  }
  uploading.value = true
  try {
    const user = await authApi.uploadAvatar(file)
    auth.setUser(user)
    ElMessage.success('头像已更新')
  } catch (e: any) {
    ElMessage.error(e.message || '头像上传失败')
  } finally {
    uploading.value = false
  }
}

async function doLogout() {
  await auth.logout()
  notify.reset()
  ElMessage.success('已退出登录')
  router.replace('/login')
}
</script>

<style scoped>
.user-btn {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 4px 10px 4px 5px;
  border-radius: 999px;
  border: 1px solid rgba(123, 108, 217, 0.14);
  background: rgba(255, 255, 255, 0.86);
  cursor: pointer;
  transition: all 0.18s;
}

.user-btn:hover {
  border-color: rgba(123, 108, 217, 0.32);
  box-shadow: 0 6px 16px rgba(123, 108, 217, 0.14);
}

.avatar-img,
.avatar-fallback {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  object-fit: cover;
  flex-shrink: 0;
}

.avatar-fallback {
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #ffc9b8, #d9cff7);
  color: #4a3c6b;
  font-weight: 700;
  font-size: 13px;
}

.user-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.25;
  max-width: 110px;
}

.user-meta b {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 110px;
}

.user-meta small {
  font-size: 11px;
  color: var(--muted);
}

.caret {
  color: var(--muted);
  font-size: 12px;
}

.profile-top {
  display: flex;
  align-items: center;
  gap: 16px;
}

.avatar-wrap {
  flex-shrink: 0;
}

.avatar-big {
  width: 70px;
  height: 70px;
  border-radius: 24px;
  object-fit: cover;
  display: block;
}

.avatar-fallback-big {
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #ffc9b8, #d9cff7);
  color: #4a3c6b;
  font-size: 28px;
  font-weight: 800;
}

.profile-name {
  font-size: 17px;
  font-weight: 700;
}

@media (max-width: 720px) {
  .user-meta,
  .caret {
    display: none;
  }
  .user-btn {
    padding: 4px;
    border: none;
  }
}
</style>
