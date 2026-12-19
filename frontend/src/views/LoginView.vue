<template>
  <div class="login-page">
    <!-- 左侧品牌区 -->
    <section class="hero">
      <div class="hero-inner">
        <div class="hero-brand">
          <span class="hero-mark">C</span>
          <span><b>CampusPass</b><small>校园活动报名与电子票务平台</small></span>
        </div>
        <h1>一场活动，<br />从发现到入场，只用一个平台。</h1>
        <p class="hero-desc">
          面向校园大型活动的在线报名与电子票务系统：实时余票、排队候补、电子票二维码、现场核验与 AI 报名助手。
        </p>
        <ul class="hero-points">
          <li><span>⚡</span><div><b>名额不超卖</b><small>Redis 预扣 + 数据库条件更新 + 分布式锁</small></div></li>
          <li><span>🎫</span><div><b>电子票二维码</b><small>HMAC 签名防伪，重复核验自动拦截</small></div></li>
          <li><span>🤖</span><div><b>AI 报名助手</b><small>流式推荐活动，确认后才真正报名</small></div></li>
        </ul>
        <div class="hero-foot">© 2026 CampusPass · 软件系统开发实践课程项目</div>
      </div>
    </section>

    <!-- 右侧表单区 -->
    <section class="panel">
      <div class="panel-card">
        <div class="tabs">
          <button type="button" :class="{ active: mode === 'login' }" @click="mode = 'login'">登录</button>
          <button type="button" :class="{ active: mode === 'register' }" @click="mode = 'register'">注册新账号</button>
        </div>

        <!-- 登录 -->
        <el-form v-if="mode === 'login'" ref="loginRef" :model="loginForm" :rules="loginRules" label-position="top" size="large" @submit.prevent="doLogin">
          <el-form-item label="用户名" prop="username">
            <el-input v-model="loginForm.username" placeholder="请输入用户名" autocomplete="username" :prefix-icon="User" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="loginForm.password" type="password" show-password placeholder="请输入密码" autocomplete="current-password" :prefix-icon="Lock" @keyup.enter="doLogin" />
          </el-form-item>
          <el-button type="primary" size="large" class="submit-btn" :loading="submitting" @click="doLogin">登 录</el-button>
        </el-form>

        <!-- 注册 -->
        <el-form v-else ref="regRef" :model="regForm" :rules="regRules" label-position="top" size="large" @submit.prevent="doRegister">
          <div class="form-grid">
            <el-form-item label="用户名" prop="username">
              <el-input v-model="regForm.username" placeholder="3-30 位，登录使用" autocomplete="username" />
            </el-form-item>
            <el-form-item label="昵称" prop="nickname">
              <el-input v-model="regForm.nickname" placeholder="展示给组织者的姓名" maxlength="50" />
            </el-form-item>
            <el-form-item label="密码" prop="password">
              <el-input v-model="regForm.password" type="password" show-password placeholder="6-64 位" autocomplete="new-password" />
            </el-form-item>
            <el-form-item label="确认密码" prop="confirm">
              <el-input v-model="regForm.confirm" type="password" show-password placeholder="再次输入密码" autocomplete="new-password" />
            </el-form-item>
            <el-form-item label="学号" prop="studentNo">
              <el-input v-model="regForm.studentNo" placeholder="选填，用于活动名单" maxlength="30" />
            </el-form-item>
            <el-form-item label="手机号" prop="phone">
              <el-input v-model="regForm.phone" placeholder="选填" maxlength="20" />
            </el-form-item>
          </div>
          <el-form-item label="邮箱" prop="email">
            <el-input v-model="regForm.email" placeholder="选填，name@example.com" maxlength="100" />
          </el-form-item>
          <div class="reg-tip">注册账号默认为「参与者」；组织者、核验员与运营账号由平台管理员在后台创建。</div>
          <el-button type="primary" size="large" class="submit-btn" :loading="submitting" @click="doRegister">注册并登录</el-button>
        </el-form>

        <div class="demo-box" v-if="mode === 'login'">
          <div class="demo-title">演示账号（点击快速填充，密码均为 <code>123456</code>）</div>
          <div class="demo-list">
            <button v-for="d in demoAccounts" :key="d.username" type="button" class="demo-btn" @click="fillDemo(d.username)">
              <span class="demo-role" :style="{ background: d.color }">{{ d.label }}</span>
              <span>{{ d.username }}</span>
            </button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const mode = ref<'login' | 'register'>('login')
const submitting = ref(false)
const loginRef = ref<FormInstance>()
const regRef = ref<FormInstance>()

const demoAccounts = [
  { username: 'student3', label: '参与者', color: '#7b6cd9' },
  { username: 'organizer1', label: '组织者', color: '#2e9c74' },
  { username: 'verifier1', label: '核验员', color: '#c28a2b' },
  { username: 'admin', label: '管理员', color: '#d9636b' }
]

const loginForm = reactive({ username: '', password: '' })
const regForm = reactive({ username: '', nickname: '', password: '', confirm: '', studentNo: '', phone: '', email: '' })

const loginRules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const regRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 30, message: '用户名长度为 3-30 位', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码长度为 6-64 位', trigger: 'blur' }
  ],
  confirm: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_r, v, cb) => (v === regForm.password ? cb() : cb(new Error('两次输入的密码不一致'))),
      trigger: 'blur'
    }
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}

function fillDemo(username: string) {
  loginForm.username = username
  loginForm.password = '123456'
}

function afterLogin() {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
  router.replace(redirect || auth.homePath)
}

async function doLogin() {
  const ok = await loginRef.value?.validate().catch(() => false)
  if (!ok) return
  submitting.value = true
  try {
    const user = await auth.login(loginForm.username.trim(), loginForm.password)
    ElMessage.success(`欢迎回来，${user.nickname || user.username}`)
    afterLogin()
  } catch (e: any) {
    ElMessage.error(e.message || '登录失败')
  } finally {
    submitting.value = false
  }
}

async function doRegister() {
  const ok = await regRef.value?.validate().catch(() => false)
  if (!ok) return
  submitting.value = true
  try {
    const user = await auth.register({
      username: regForm.username.trim(),
      password: regForm.password,
      nickname: regForm.nickname.trim() || undefined,
      studentNo: regForm.studentNo.trim() || undefined,
      phone: regForm.phone.trim() || undefined,
      email: regForm.email.trim() || undefined
    })
    ElMessage.success(`注册成功，欢迎你，${user.nickname || user.username}`)
    afterLogin()
  } catch (e: any) {
    ElMessage.error(e.message || '注册失败')
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  background:
    radial-gradient(900px 500px at 100% 0%, rgba(217, 207, 247, 0.45), transparent 62%),
    radial-gradient(700px 460px at 0% 100%, rgba(255, 201, 184, 0.32), transparent 60%),
    var(--bg);
}

.hero {
  flex: 1.05;
  position: relative;
  overflow: hidden;
  border-radius: 0 42px 42px 0;
  background:
    radial-gradient(520px 320px at 88% 6%, rgba(255, 201, 184, 0.85), transparent 65%),
    radial-gradient(460px 340px at 6% 96%, rgba(189, 229, 211, 0.8), transparent 65%),
    linear-gradient(150deg, #f1ebff 0%, #f7efff 48%, #fff3ec 100%);
  color: var(--ink);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 56px;
}

.hero::after {
  content: '🎓';
  position: absolute;
  right: -18px;
  bottom: -24px;
  font-size: 190px;
  line-height: 1;
  opacity: 0.16;
  transform: rotate(-8deg);
  pointer-events: none;
}

.hero-inner {
  position: relative;
  z-index: 1;
  max-width: 520px;
}

.hero-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 44px;
}

.hero-mark {
  width: 46px;
  height: 46px;
  border-radius: 16px;
  background: linear-gradient(135deg, #8f80e6, #b7a8f5);
  color: #fff;
  display: grid;
  place-items: center;
  font-weight: 800;
  font-size: 23px;
  box-shadow: 0 10px 22px rgba(123, 108, 217, 0.32);
}

.hero-brand b {
  display: block;
  font-size: 19px;
  color: var(--ink);
}

.hero-brand small {
  font-size: 12px;
  color: var(--muted);
}

.hero h1 {
  font-size: 38px;
  font-weight: 800;
  line-height: 1.28;
  letter-spacing: -0.01em;
  color: var(--ink);
}

.hero-desc {
  margin-top: 18px;
  color: var(--ink-2);
  font-size: 15px;
  line-height: 1.8;
}

.hero-points {
  list-style: none;
  padding: 0;
  margin: 34px 0 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.hero-points li {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  background: rgba(255, 255, 255, 0.72);
  border: 1px solid rgba(255, 255, 255, 0.9);
  border-radius: 18px;
  padding: 12px 14px;
  box-shadow: 0 8px 20px rgba(123, 108, 217, 0.08);
}

.hero-points li > span {
  width: 40px;
  height: 40px;
  border-radius: 14px;
  background: var(--brand-soft);
  display: grid;
  place-items: center;
  font-size: 19px;
  flex-shrink: 0;
}

.hero-points li:nth-child(2) > span {
  background: var(--mint-soft);
}

.hero-points li:nth-child(3) > span {
  background: var(--peach-soft);
}

.hero-points b {
  display: block;
  font-size: 14px;
  color: var(--ink);
}

.hero-points small {
  color: var(--muted);
  font-size: 12px;
}

.hero-foot {
  margin-top: 44px;
  font-size: 12px;
  color: var(--muted);
}

.panel {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 36px 24px;
}

.panel-card {
  width: 100%;
  max-width: 470px;
  background: var(--card);
  border: 1px solid rgba(123, 108, 217, 0.08);
  border-radius: 28px;
  box-shadow: var(--shadow-lg);
  padding: 30px 32px 28px;
}

.tabs {
  display: flex;
  background: #f6f2fc;
  border-radius: 999px;
  padding: 4px;
  margin-bottom: 22px;
}

.tabs button {
  flex: 1;
  border: none;
  background: transparent;
  padding: 9px 0;
  border-radius: 999px;
  font-weight: 700;
  font-size: 14px;
  color: var(--muted);
  cursor: pointer;
  transition: all 0.18s;
}

.tabs button.active {
  background: #fff;
  color: var(--brand-dark);
  box-shadow: 0 4px 12px rgba(123, 108, 217, 0.16);
}

.submit-btn {
  width: 100%;
  height: 48px;
  font-size: 15px;
  border-radius: 999px;
  background: linear-gradient(135deg, #8b7ce2, #6d5fd0);
  border: none;
  margin-top: 4px;
  box-shadow: 0 10px 22px rgba(123, 108, 217, 0.3);
}

.submit-btn:hover {
  background: linear-gradient(135deg, #8172dc, #6253c6);
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 14px;
}

.reg-tip {
  font-size: 12px;
  color: var(--ink-2);
  background: var(--brand-soft);
  border-radius: 14px;
  padding: 9px 12px;
  margin-bottom: 14px;
  line-height: 1.6;
}

.demo-box {
  margin-top: 22px;
  border-top: 1px dashed var(--line);
  padding-top: 16px;
}

.demo-title {
  font-size: 12px;
  color: var(--muted);
  margin-bottom: 10px;
}

.demo-title code {
  background: #f6f2fc;
  border-radius: 6px;
  padding: 1px 6px;
  color: var(--ink-2);
}

.demo-list {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.demo-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: #fdfbff;
  cursor: pointer;
  font-size: 12px;
  color: var(--ink-2);
  transition: all 0.16s;
}

.demo-btn:hover {
  border-color: rgba(123, 108, 217, 0.4);
  background: var(--brand-soft);
  transform: translateY(-1px);
}

.demo-role {
  color: #fff;
  border-radius: 999px;
  padding: 2px 8px;
  font-size: 11px;
  font-weight: 700;
}

@media (max-width: 960px) {
  .login-page {
    flex-direction: column;
  }
  .hero {
    border-radius: 0 0 32px 32px;
    padding: 30px 24px;
  }
  .hero::after {
    font-size: 120px;
  }
  .hero h1 {
    font-size: 26px;
  }
  .hero-points,
  .hero-foot {
    display: none;
  }
  .hero-brand {
    margin-bottom: 18px;
  }
  .panel {
    padding: 18px 14px 40px;
  }
  .panel-card {
    padding: 24px 20px;
    border-radius: 24px;
  }
  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
