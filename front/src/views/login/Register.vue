<script setup>
import { ref, reactive } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../../stores/user'
import { ElMessage } from 'element-plus'
import { APP_NAME, REGISTER_SLOGAN } from '../../constants/brand'
import { IMAGES } from '../../constants/images'

const router = useRouter()
const userStore = useUserStore()

const registerForm = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  realName: '',
  gender: '',
  phone: '',
  email: ''
})

const loading = ref(false)
const formRef = ref(null)

const highlights = [
  { icon: 'User', text: '员工账号' },
  { icon: 'Calendar', text: '请假 · 考勤' },
  { icon: 'Wallet', text: '工资 · 报销' }
]

const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 20, message: '用户名长度为3-20位', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于6位', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请确认密码', trigger: 'blur' },
    {
      validator: (_, value, callback) => {
        if (value !== registerForm.password) {
          callback(new Error('两次输入的密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1\d{10}$/, message: '手机号格式不正确', trigger: 'blur' }
  ],
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' }
  ]
}

const handleRegister = async () => {
  if (!formRef.value) return

  try {
    await formRef.value.validate()
  } catch {
    return
  }

  loading.value = true
  try {
    const result = await userStore.apiRegister({
      username: registerForm.username,
      password: registerForm.password,
      realName: registerForm.realName,
      gender: registerForm.gender,
      phone: registerForm.phone,
      email: registerForm.email,
      role: 'employee'
    })
    if (result.success) {
      ElMessage.success('注册成功，请登录')
      router.push('/login')
    }
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-shell auth-shell--ready">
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
        <p class="showcase-slogan">{{ REGISTER_SLOGAN }}</p>

        <div class="highlight-row">
          <span v-for="item in highlights" :key="item.text" class="highlight-chip">
            <el-icon><component :is="item.icon" /></el-icon>
            {{ item.text }}
          </span>
        </div>

        <div class="showcase-stats">
          <div class="stat-block">
            <strong>快速开通</strong>
            <span>填写信息即可注册</span>
          </div>
          <div class="stat-block">
            <strong>员工专属</strong>
            <span>自助服务一站式</span>
          </div>
          <div class="stat-block">
            <strong>安全可靠</strong>
            <span>企业级权限管理</span>
          </div>
        </div>
      </div>
    </div>

    <div class="auth-panel">
      <div class="auth-card">
        <div class="form-head">
          <h2>员工注册</h2>
          <p>请填写以下信息完成账号开通</p>
        </div>

        <el-form
          ref="formRef"
          :model="registerForm"
          :rules="rules"
          size="large"
          label-width="0"
          class="auth-form"
        >
          <el-form-item prop="username">
            <el-input v-model="registerForm.username" placeholder="用户名" clearable>
              <template #prefix><el-icon><User /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item prop="realName">
            <el-input v-model="registerForm.realName" placeholder="真实姓名" clearable>
              <template #prefix><el-icon><Postcard /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item prop="gender">
            <el-select v-model="registerForm.gender" placeholder="性别" style="width: 100%;">
              <el-option label="男" value="男" />
              <el-option label="女" value="女" />
            </el-select>
          </el-form-item>
          <el-form-item prop="phone">
            <el-input v-model="registerForm.phone" placeholder="手机号" clearable>
              <template #prefix><el-icon><Phone /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item prop="email">
            <el-input v-model="registerForm.email" placeholder="邮箱" clearable>
              <template #prefix><el-icon><Message /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item prop="password">
            <el-input v-model="registerForm.password" type="password" placeholder="密码" show-password>
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item prop="confirmPassword">
            <el-input v-model="registerForm.confirmPassword" type="password" placeholder="确认密码" show-password>
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item>
            <button type="button" class="submit-btn" :disabled="loading" @click="handleRegister">
              <span v-if="loading" class="btn-loading" />
              {{ loading ? '注册中...' : '完成注册' }}
            </button>
          </el-form-item>
        </el-form>

        <div class="auth-footer">
          已有账号？
          <button type="button" class="link-btn" @click="router.push('/login')">立即登录</button>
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
}

.auth-card {
  width: 100%;
  max-width: 420px;
  margin-left: -48px;
  max-height: calc(100vh - 64px);
  overflow-y: auto;
  padding: 36px 32px 28px;
  border-radius: 24px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  box-shadow: 0 20px 50px rgba(148, 163, 184, 0.18);
  animation: slideUp 0.8s ease 0.15s both;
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

.auth-form :deep(.el-input__wrapper),
.auth-form :deep(.el-select__wrapper) {
  border-radius: 12px;
  box-shadow: 0 0 0 1px #e2e8f0 inset;
  transition: box-shadow 0.25s ease;
}

.auth-form :deep(.el-input__wrapper.is-focus),
.auth-form :deep(.el-select__wrapper.is-focused) {
  box-shadow: 0 0 0 2px var(--accent) inset;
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
  box-shadow: 0 12px 28px var(--accent-soft);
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
    min-height: 240px;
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
