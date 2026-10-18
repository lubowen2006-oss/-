<script setup>
import { ref, reactive, computed } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'
import { ElMessage } from 'element-plus'
import { APP_NAME, LOGIN_SLOGAN, LOGIN_PORTAL_LABEL } from '../../constants/brand'
import { IMAGES } from '../../constants/images'

const router = useRouter()
const userStore = useUserStore()

const loginRole = ref('employee')

const rolePresets = {
  employee: { username: 'zhangwei', password: '123456' },
  admin: { username: 'wangfang', password: '123456' }
}

const loginForm = reactive({
  username: rolePresets.employee.username,
  password: rolePresets.employee.password,
  remember: false
})

const loading = ref(false)
const formRef = ref(null)

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于6位', trigger: 'blur' }
  ]
}

const roleOptions = [
  { value: 'employee', label: '员工', desc: '自助服务入口', icon: 'User' },
  { value: 'admin', label: '管理员', desc: '后台管控入口', icon: 'Setting' }
]

const highlights = [
  { icon: 'Calendar', text: '请假 · 考勤' },
  { icon: 'Wallet', text: '工资 · 报销' },
  { icon: 'Bell', text: '公告 · 通知' }
]

const loginTitle = computed(() =>
  loginRole.value === 'admin' ? '管理员登录' : '员工登录'
)

const loginSubtitle = computed(() =>
  loginRole.value === 'admin'
    ? '管控台权限验证'
    : '进入你的专属工作台'
)

function switchRole(role) {
  loginRole.value = role
  loginForm.username = rolePresets[role].username
  loginForm.password = rolePresets[role].password
  formRef.value?.clearValidate()
}

const handleLogin = async () => {
  if (!formRef.value) return

  try {
    await formRef.value.validate()
  } catch {
    return
  }

  loading.value = true
  try {
    await userStore.login(loginForm.username, loginForm.password, loginRole.value)
    ElMessage.success('登录成功')

    if (loginRole.value === 'admin') {
      router.push('/admin/dashboard')
    } else {
      router.push('/employee/dashboard')
    }
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div
    class="auth-shell"
    :class="[`auth-shell--${loginRole}`, 'auth-shell--ready']"
  >
    <div class="auth-showcase">
      <div class="orb orb-1" />
      <div class="orb orb-2" />
      <div class="orb orb-3" />
      <div class="grid-overlay" />

      <div class="showcase-inner">
        <div class="brand-badge">
          <img :src="IMAGES.logo" alt="" />
          <span>企业智慧办公</span>
        </div>

        <h1 class="showcase-title">{{ APP_NAME.employee }}</h1>
        <p class="showcase-slogan">{{ LOGIN_SLOGAN }}</p>

        <div class="highlight-row">
          <div v-for="item in highlights" :key="item.text" class="highlight-chip">
            <el-icon><component :is="item.icon" /></el-icon>
            <span>{{ item.text }}</span>
          </div>
        </div>

        <div class="showcase-stats">
          <div class="stat-block">
            <strong>全天候</strong>
            <span>在线服务</span>
          </div>
          <div class="stat-block">
            <strong>一体化</strong>
            <span>人事协同</span>
          </div>
          <div class="stat-block">
            <strong>分角色</strong>
            <span>安全隔离</span>
          </div>
        </div>
      </div>
    </div>

    <div class="auth-panel">
      <div class="auth-card">
        <div class="role-switch">
          <button
            v-for="item in roleOptions"
            :key="item.value"
            type="button"
            class="role-option"
            :class="{ active: loginRole === item.value }"
            @click="switchRole(item.value)"
          >
            <el-icon><component :is="item.icon" /></el-icon>
            <div class="role-option-text">
              <span>{{ item.label }}</span>
              <small>{{ item.desc }}</small>
            </div>
          </button>
          <div class="role-indicator" :class="loginRole" />
        </div>

        <div class="form-head">
          <h2>{{ loginTitle }}</h2>
          <p>{{ loginSubtitle }}</p>
        </div>

        <el-form ref="formRef" :model="loginForm" :rules="rules" size="large" class="auth-form">
          <el-form-item prop="username">
            <el-input
              v-model="loginForm.username"
              :placeholder="loginRole === 'admin' ? '管理员用户名' : '员工用户名'"
              clearable
            >
              <template #prefix><el-icon><User /></el-icon></template>
            </el-input>
          </el-form-item>

          <el-form-item prop="password">
            <el-input
              v-model="loginForm.password"
              type="password"
              placeholder="请输入密码"
              show-password
              @keyup.enter="handleLogin"
            >
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
          </el-form-item>

          <el-form-item>
            <div class="form-options">
              <el-checkbox v-model="loginForm.remember">记住我</el-checkbox>
              <el-link type="primary" :underline="false">忘记密码?</el-link>
            </div>
          </el-form-item>

          <el-form-item>
            <button type="button" class="submit-btn" :disabled="loading" @click="handleLogin">
              <span v-if="loading" class="btn-loading" />
              {{ loading ? '验证中...' : `进入${LOGIN_PORTAL_LABEL[loginRole]}端` }}
            </button>
          </el-form-item>
        </el-form>

        <div v-if="loginRole === 'employee'" class="auth-footer">
          还没有账号？
          <button type="button" class="link-btn" @click="router.push('/register')">立即注册</button>
        </div>
        <div v-else class="auth-footer auth-tip">
          管理员账号由系统分配，如需开通请联系超级管理员
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.auth-shell {
  --accent: #0d9488;
  --accent-glow: rgba(13, 148, 136, 0.25);
  --accent-soft: rgba(13, 148, 136, 0.1);
  min-height: 100vh;
  display: grid;
  grid-template-columns: 1.1fr 0.9fr;
  background: linear-gradient(135deg, #f0f9ff 0%, #ecfdf5 45%, #fffbeb 100%);
}

.auth-shell--admin {
  --accent: #ea580c;
  --accent-glow: rgba(234, 88, 12, 0.22);
  --accent-soft: rgba(234, 88, 12, 0.1);
}

.auth-showcase {
  position: relative;
  overflow: hidden;
  display: flex;
  align-items: center;
  padding: 48px 56px;
  color: #334155;
}

.orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(70px);
  animation: float 12s ease-in-out infinite;
}

.orb-1 {
  width: 360px;
  height: 360px;
  background: rgba(125, 211, 252, 0.55);
  top: -60px;
  left: -40px;
}

.orb-2 {
  width: 280px;
  height: 280px;
  background: rgba(110, 231, 183, 0.45);
  bottom: 8%;
  right: 8%;
  animation-delay: -4s;
}

.orb-3 {
  width: 180px;
  height: 180px;
  background: rgba(253, 186, 116, 0.35);
  top: 42%;
  left: 42%;
  animation-delay: -8s;
}

.grid-overlay {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148, 163, 184, 0.12) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148, 163, 184, 0.12) 1px, transparent 1px);
  background-size: 48px 48px;
  mask-image: radial-gradient(circle at 30% 40%, black, transparent 78%);
}

.showcase-inner {
  position: relative;
  z-index: 1;
  max-width: 520px;
  animation: slideUp 0.8s ease both;
}

.brand-badge {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  padding: 8px 14px 8px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.75);
  border: 1px solid rgba(255, 255, 255, 0.95);
  margin-bottom: 28px;
  font-size: 13px;
  font-weight: 500;
  color: #64748b;
  box-shadow: 0 4px 16px rgba(148, 163, 184, 0.15);
}

.brand-badge img {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  object-fit: cover;
}

.showcase-title {
  font-family: 'Noto Serif SC', serif;
  font-size: clamp(32px, 4vw, 44px);
  font-weight: 700;
  line-height: 1.25;
  margin-bottom: 16px;
  color: #0f172a;
}

.showcase-slogan {
  font-size: 16px;
  line-height: 1.7;
  color: #64748b;
  margin-bottom: 32px;
}

.highlight-row {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 40px;
}

.highlight-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.82);
  border: 1px solid #e2e8f0;
  font-size: 13px;
  color: #475569;
  box-shadow: 0 4px 14px rgba(148, 163, 184, 0.12);
  transition: transform 0.25s ease, border-color 0.25s ease, box-shadow 0.25s ease;
}

.highlight-chip:hover {
  transform: translateY(-2px);
  border-color: var(--accent);
  box-shadow: 0 8px 20px var(--accent-soft);
}

.highlight-chip .el-icon {
  color: var(--accent);
}

.showcase-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

.stat-block {
  padding: 16px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.78);
  border: 1px solid #e2e8f0;
  box-shadow: 0 6px 18px rgba(148, 163, 184, 0.1);
}

.stat-block strong {
  display: block;
  font-size: 18px;
  margin-bottom: 4px;
  color: var(--accent);
}

.stat-block span {
  font-size: 12px;
  color: #94a3b8;
}

.auth-panel {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  padding: 32px 96px 32px 0;
  background: transparent;
}

.auth-card {
  width: 100%;
  max-width: 420px;
  margin-left: -48px;
  padding: 36px 32px 28px;
  border-radius: 24px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  box-shadow: 0 20px 50px rgba(148, 163, 184, 0.18);
  animation: slideUp 0.8s ease 0.15s both;
}

.role-switch {
  position: relative;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  padding: 6px;
  margin-bottom: 28px;
  border-radius: 16px;
  background: #eef2f7;
}

.role-option {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border: none;
  border-radius: 12px;
  background: transparent;
  cursor: pointer;
  text-align: left;
  color: #64748b;
  transition: color 0.25s ease;
}

.role-option.active {
  color: #0f172a;
}

.role-option-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.role-option-text span {
  font-size: 14px;
  font-weight: 600;
}

.role-option-text small {
  font-size: 11px;
  opacity: 0.75;
}

.role-indicator {
  position: absolute;
  top: 6px;
  left: 6px;
  width: calc(50% - 10px);
  height: calc(100% - 12px);
  border-radius: 12px;
  background: #fff;
  box-shadow: 0 4px 16px rgba(15, 23, 42, 0.08);
  transition: transform 0.35s cubic-bezier(0.34, 1.3, 0.64, 1);
}

.role-indicator.admin {
  transform: translateX(calc(100% + 8px));
}

.form-head h2 {
  font-family: 'Noto Serif SC', serif;
  font-size: 24px;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 6px;
}

.form-head p {
  font-size: 14px;
  color: #64748b;
  margin-bottom: 24px;
}

.auth-form :deep(.el-input__wrapper) {
  border-radius: 12px;
  padding: 4px 12px;
  box-shadow: 0 0 0 1px #e2e8f0 inset;
  transition: box-shadow 0.25s ease;
}

.auth-form :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 2px var(--accent) inset;
}

.form-options {
  display: flex;
  justify-content: space-between;
  width: 100%;
}

.submit-btn {
  width: 100%;
  height: 48px;
  border: none;
  border-radius: 14px;
  background: linear-gradient(135deg, var(--accent), color-mix(in srgb, var(--accent) 75%, #ffffff));
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
  position: relative;
  overflow: hidden;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
  box-shadow: 0 12px 28px var(--accent-soft);
}

.submit-btn:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 16px 32px var(--accent-glow);
}

.submit-btn:disabled {
  opacity: 0.75;
  cursor: not-allowed;
}

.btn-loading {
  display: inline-block;
  width: 14px;
  height: 14px;
  margin-right: 8px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
  vertical-align: -2px;
}

.auth-footer {
  margin-top: 8px;
  text-align: center;
  font-size: 14px;
  color: #64748b;
}

.link-btn {
  border: none;
  background: none;
  color: var(--accent);
  font-weight: 600;
  cursor: pointer;
  padding: 0;
}

.auth-tip {
  font-size: 13px;
  line-height: 1.6;
}

@keyframes float {
  0%, 100% { transform: translate(0, 0) scale(1); }
  50% { transform: translate(20px, -24px) scale(1.05); }
}

@keyframes slideUp {
  from { opacity: 0; transform: translateY(24px); }
  to { opacity: 1; transform: translateY(0); }
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

@media (max-width: 960px) {
  .auth-shell {
    grid-template-columns: 1fr;
  }

  .auth-showcase {
    min-height: 280px;
    padding: 32px 24px;
  }

  .showcase-stats {
    display: none;
  }

  .auth-panel {
    padding: 0 20px 32px;
    margin-top: -24px;
  }

  .auth-card {
    margin-left: 0;
  }
}
</style>
