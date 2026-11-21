<script setup>
import { ref, computed, onMounted } from 'vue'
import { useUserStore } from '../../stores/user'
import { useEmployeeStore } from '../../stores/employee'
import { IMAGES } from '../../constants/images'
import { getCurrentMonth, getRecentMonths } from '../../utils/date'

const userStore = useUserStore()
const employeeStore = useEmployeeStore()

const selectedMonth = ref(getCurrentMonth())

const salaryRecords = computed(() => {
  const empId = userStore.userId
  if (!empId) return []
  return employeeStore.getSalaryRecords(empId)
})

const months = computed(() => {
  const fromRecords = salaryRecords.value.map(r => r.month)
  return [...new Set([...getRecentMonths(6), ...fromRecords])].sort().reverse()
})

onMounted(() => {
  employeeStore.fetchSalaryRecords(userStore.userId)
})

const currentSalary = computed(() => {
  return salaryRecords.value.find(r => r.month === selectedMonth.value) || {}
})

const yearlyStats = computed(() => {
  const records = salaryRecords.value.filter(r => r.status === '已发放')
  const totalNet = records.reduce((sum, r) => sum + r.netSalary, 0)
  const avgNet = records.length > 0 ? Math.round(totalNet / records.length) : 0
  const maxNet = records.length > 0 ? Math.max(...records.map(r => r.netSalary)) : 0

  return {
    totalNet,
    avgNet,
    maxNet,
    count: records.length
  }
})
</script>

<template>
  <div class="salary">
    <!-- 年度统计 -->
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="6">
        <div class="stat-card tone-teal">
          <div class="stat-value">{{ yearlyStats.totalNet.toLocaleString() }}</div>
          <div class="stat-label">累计实发工资(元)</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card tone-green">
          <div class="stat-value">{{ yearlyStats.avgNet.toLocaleString() }}</div>
          <div class="stat-label">平均实发工资(元)</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card tone-amber">
          <div class="stat-value">{{ yearlyStats.maxNet.toLocaleString() }}</div>
          <div class="stat-label">最高实发工资(元)</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card tone-violet">
          <div class="stat-value">{{ yearlyStats.count }}</div>
          <div class="stat-label">已发放月数</div>
        </div>
      </el-col>
    </el-row>

    <div class="page-card">
      <div class="page-header">
        <span class="page-title">工资条</span>
        <el-select v-model="selectedMonth" placeholder="选择月份" style="width: 150px;">
          <el-option
            v-for="month in months"
            :key="month"
            :label="month"
            :value="month"
          />
        </el-select>
      </div>

      <!-- 工资详情 -->
      <div v-if="currentSalary.month" class="salary-detail">
        <div class="salary-header">
          <div>
            <h3 style="font-size: 18px; color: #1a2736; margin-bottom: 4px;">
              {{ currentSalary.month }} 工资单
            </h3>
            <p style="color: #718096; font-size: 13px;">
              发放日期：{{ currentSalary.payDate }}
            </p>
          </div>
          <el-tag
            :type="currentSalary.status === '已发放' ? 'success' : 'warning'"
            size="large"
          >
            {{ currentSalary.status }}
          </el-tag>
        </div>

        <el-divider />

        <el-row :gutter="30">
          <!-- 收入明细 -->
          <el-col :span="12">
            <h4 style="color: #38a169; margin-bottom: 16px;">
              <el-icon><Plus /></el-icon> 收入明细
            </h4>
            <div class="salary-items">
              <div class="salary-item">
                <span class="item-label">基本工资</span>
                <span class="item-value">{{ currentSalary.baseSalary.toLocaleString() }}.00</span>
              </div>
              <div class="salary-item">
                <span class="item-label">加班费</span>
                <span class="item-value">{{ currentSalary.overtimePay.toLocaleString() }}.00</span>
              </div>
              <div class="salary-item">
                <span class="item-label">绩效奖金</span>
                <span class="item-value">{{ currentSalary.bonus.toLocaleString() }}.00</span>
              </div>
              <div class="salary-item total">
                <span class="item-label">收入合计</span>
                <span class="item-value" style="color: #38a169;">
                  {{ (currentSalary.baseSalary + currentSalary.overtimePay + currentSalary.bonus).toLocaleString() }}.00
                </span>
              </div>
            </div>
          </el-col>

          <!-- 扣除明细 -->
          <el-col :span="12">
            <h4 style="color: #e53e3e; margin-bottom: 16px;">
              <el-icon><Minus /></el-icon> 扣除明细
            </h4>
            <div class="salary-items">
              <div class="salary-item">
                <span class="item-label">社会保险</span>
                <span class="item-value" style="color: #e53e3e;">-{{ currentSalary.socialInsurance.toLocaleString() }}.00</span>
              </div>
              <div class="salary-item">
                <span class="item-label">住房公积金</span>
                <span class="item-value" style="color: #e53e3e;">-{{ currentSalary.housingFund.toLocaleString() }}.00</span>
              </div>
              <div class="salary-item">
                <span class="item-label">个人所得税</span>
                <span class="item-value" style="color: #e53e3e;">-{{ currentSalary.tax.toLocaleString() }}.00</span>
              </div>
              <div class="salary-item total">
                <span class="item-label">扣除合计</span>
                <span class="item-value" style="color: #e53e3e;">
                  -{{ (currentSalary.socialInsurance + currentSalary.housingFund + currentSalary.tax).toLocaleString() }}.00
                </span>
              </div>
            </div>
          </el-col>
        </el-row>

        <el-divider />

        <!-- 实发工资 -->
        <div class="net-salary">
          <span class="net-label">实发工资</span>
          <span class="net-value">{{ currentSalary.netSalary.toLocaleString() }}.00 元</span>
        </div>
      </div>

      <el-empty
        v-else
        :image="IMAGES.empty.salary"
        description="暂无该月工资记录"
      />
    </div>

    <!-- 历史工资列表 -->
    <div class="page-card">
      <div class="page-header">
        <span class="page-title">历史工资记录</span>
      </div>

      <el-table
        :data="salaryRecords"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="month" label="月份" width="120" />
        <el-table-column prop="baseSalary" label="基本工资" width="120" align="right">
          <template #default="{ row }">
            {{ row.baseSalary.toLocaleString() }}.00
          </template>
        </el-table-column>
        <el-table-column prop="overtimePay" label="加班费" width="100" align="right">
          <template #default="{ row }">
            {{ row.overtimePay.toLocaleString() }}.00
          </template>
        </el-table-column>
        <el-table-column prop="bonus" label="奖金" width="100" align="right">
          <template #default="{ row }">
            {{ row.bonus.toLocaleString() }}.00
          </template>
        </el-table-column>
        <el-table-column label="扣除合计" width="120" align="right">
          <template #default="{ row }">
            <span style="color: #e53e3e;">
              -{{ (row.socialInsurance + row.housingFund + row.tax).toLocaleString() }}.00
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="netSalary" label="实发工资" width="120" align="right">
          <template #default="{ row }">
            <span style="font-weight: 700; color: #38a169;">
              {{ row.netSalary.toLocaleString() }}.00
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '已发放' ? 'success' : 'warning'" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.salary-detail {
  padding: 10px;
}

.salary-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.salary-items {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.salary-item {
  display: flex;
  justify-content: space-between;
  padding: 10px 15px;
  background: #f8fafc;
  border-radius: 6px;
}

.salary-item.total {
  background: #edf2f7;
  font-weight: 600;
}

.item-label {
  color: #4a5568;
  font-size: 14px;
}

.item-value {
  color: #2d3748;
  font-weight: 500;
  font-family: 'Noto Sans SC', monospace;
}

.net-salary {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20px;
  background: linear-gradient(135deg, #f0fdfa, #ecfeff);
  border: 1px solid #99f6e4;
  border-radius: 12px;
  color: #0f172a;
}

.net-label {
  font-size: 16px;
}

.net-value {
  font-size: 28px;
  font-weight: 700;
  color: #0d9488;
}
</style>
