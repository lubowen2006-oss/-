import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { getApprovalStats } from '../api/approval'
import { useUserStore } from './user'

function emptyStats() {
  return { pending: 0, overdue: 0, doneToday: 0 }
}

/**
 * WO-10B：审批统计（菜单角标 + 审批中心共用）。
 * 无 approval:act 权限时不发请求；403/异常时静默重置为 0，不打断页面。
 */
export const useApprovalStore = defineStore('approval', () => {
  const stats = ref(emptyStats())
  const loading = ref(false)

  const pending = computed(() => Number(stats.value.pending) || 0)
  const overdue = computed(() => Number(stats.value.overdue) || 0)
  const doneToday = computed(() => Number(stats.value.doneToday) || 0)

  async function fetchStats() {
    const userStore = useUserStore()
    if (!userStore.hasPermission('approval:act')) {
      reset()
      return stats.value
    }
    loading.value = true
    try {
      const res = await getApprovalStats()
      const data = res.data || {}
      stats.value = {
        pending: Number(data.pending) || 0,
        overdue: Number(data.overdue) || 0,
        doneToday: Number(data.doneToday) || 0
      }
    } catch {
      // 403/网络异常：角标归零，不弹额外错误（拦截器已按需提示）
      reset()
    } finally {
      loading.value = false
    }
    return stats.value
  }

  function reset() {
    stats.value = emptyStats()
  }

  return {
    stats,
    loading,
    pending,
    overdue,
    doneToday,
    fetchStats,
    reset
  }
})
