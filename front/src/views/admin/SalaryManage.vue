<script setup>
import { ref, computed, onMounted, nextTick } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getCurrentMonth, getRecentMonths } from '../../utils/date'

const employeeStore = useEmployeeStore()

onMounted(() => {
  employeeStore.fetchEmployees()
  employeeStore.fetchSalaryRecords()
})

const selectedMonth = ref(getCurrentMonth())

// Dialog state
const dialogVisible = ref(false)
const dialogTitle = ref('添加工资')
const isEdit = ref(false)
const editId = ref(null)
const formLoading = ref(false)

const defaultForm = () => ({
  userId: null,
  month: getCurrentMonth(),
  baseSalary: 0,
  overtimePay: 0,
  bonus: 0,
  socialInsurance: 0,
  housingFund: 0,
  tax: 0,
  netSalary: 0,
  status: 'pending'
})

const salaryForm = ref(defaultForm())

const allSalaryRecords = computed(() => {
  const records = []
  employeeStore.employees.forEach(emp => {
    employeeStore.getSalaryRecords(emp.id).forEach(record => {
      records.push({
        ...record,
        employeeName: emp.name,
        department: emp.department
      })
    })
  })
  return records
})

const months = computed(() => {
  const fromRecords = allSalaryRecords.value.map(r => r.month)
  return [...new Set([...getRecentMonths(6), ...fromRecords])].sort().reverse()
})

const salaryRecords = computed(() =>
  allSalaryRecords.value.filter(r => r.month === selectedMonth.value)
)

const salaryStats = computed(() => {
  const records = salaryRecords.value
  const totalNet = records.reduce((sum, r) => sum + r.netSalary, 0)
  const totalTax = records.reduce((sum, r) => sum + r.tax, 0)
  const totalInsurance = records.reduce((sum, r) => sum + r.socialInsurance + r.housingFund, 0)
  const avgNet = records.length > 0 ? Math.round(totalNet / records.length) : 0

  return {
    total: records.length,
    totalNet,
    totalTax,
    totalInsurance,
    avgNet
  }
})

const handleOpenAdd = () => {
  isEdit.value = false
  editId.value = null
  dialogTitle.value = '添加工资'
  salaryForm.value = defaultForm()
  dialogVisible.value = true
}

const handleOpenEdit = (row) => {
  isEdit.value = true
  editId.value = row.id
  dialogTitle.value = '编辑工资'
  salaryForm.value = {
    userId: row.employeeId,
    month: row.month,
    baseSalary: row.baseSalary,
    overtimePay: row.overtimePay,
    bonus: row.bonus,
    socialInsurance: row.socialInsurance,
    housingFund: row.housingFund,
    tax: row.tax,
    netSalary: row.netSalary,
    status: row.status === '已发放' ? 'paid' : 'pending'
  }
  dialogVisible.value = true
}

const handleDialogClose = () => {
  dialogVisible.value = false
  salaryForm.value = defaultForm()
}

const handleSubmit = async () => {
  if (!salaryForm.value.userId) {
    ElMessage.warning('请选择员工')
    return
  }
  if (!salaryForm.value.month) {
    ElMessage.warning('请选择月份')
    return
  }

  formLoading.value = true
  try {
    if (isEdit.value) {
      await employeeStore.updateSalary(editId.value, salaryForm.value)
      ElMessage.success('更新成功')
    } else {
      await employeeStore.addSalary(salaryForm.value)
      ElMessage.success('添加成功')
    }
    dialogVisible.value = false
  } catch (e) {
    ElMessage.error((isEdit.value ? '更新' : '添加') + '失败：' + (e.message || '网络错误'))
  } finally {
    formLoading.value = false
  }
}

const handleDelete = async (row) => {
  try {
    await ElMessageBox.confirm(
      `确定要删除 ${row.employeeName} 在 ${row.month} 的工资记录吗？`,
      '删除确认',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    await employeeStore.deleteSalary(row.id)
    ElMessage.success('删除成功')
  } catch (e) {
    if (e !== 'cancel' && e?.message !== 'cancel') {
      ElMessage.error('删除失败：' + (e.message || '网络错误'))
    }
  }
}

const handlePayAll = async () => {
  const pendingRecords = salaryRecords.value.filter(r => r.status === '待发放')
  if (pendingRecords.length === 0) {
    ElMessage.warning('没有待发放的工资记录')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定要批量发放 ${pendingRecords.length} 条工资记录吗？`,
      '批量发放确认',
      {
        confirmButtonText: '确定发放',
        cancelButtonText: '取消',
        type: 'info'
      }
    )
    for (const record of pendingRecords) {
      await employeeStore.updateSalary(record.id, { status: 'paid' })
    }
    ElMessage.success(`已成功发放 ${pendingRecords.length} 条工资`)
  } catch (e) {
    if (e !== 'cancel' && e?.message !== 'cancel') {
      ElMessage.error('发放失败：' + (e.message || '网络错误'))
    }
  }
}
</script>

<template>
  <div class="salary-manage">
    <!-- 统计卡片 -->
    <el-row :gutter="20" style="margin-bottom: 20px;">
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-value">{{ salaryStats.total }}</div>
          <div class="stat-label">发放人数</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #38a169, #48bb78);">
          <div class="stat-value">{{ (salaryStats.totalNet / 10000).toFixed(1) }}万</div>
          <div class="stat-label">实发总额</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #d69e2e, #ecc94b);">
          <div class="stat-value">{{ (salaryStats.totalTax / 10000).toFixed(1) }}万</div>
          <div class="stat-label">个税总额</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card" style="background: linear-gradient(135deg, #805ad5, #9f7aea);">
          <div class="stat-value">{{ salaryStats.avgNet.toLocaleString() }}</div>
          <div class="stat-label">平均工资</div>
        </div>
      </el-col>
    </el-row>

    <div class="page-card">
      <div class="page-header">
        <span class="page-title">工资管理</span>
        <div style="display: flex; gap: 10px;">
          <el-select v-model="selectedMonth" placeholder="选择月份" style="width: 150px;">
            <el-option
              v-for="month in months"
              :key="month"
              :label="month"
              :value="month"
            />
          </el-select>
          <el-button type="primary" @click="handleOpenAdd">
            <el-icon><Plus /></el-icon> 添加工资
          </el-button>
          <el-button type="success" @click="handlePayAll">
            <el-icon><Wallet /></el-icon> 批量发放
          </el-button>
        </div>
      </div>

      <!-- 工资表格 -->
      <el-table
        :data="salaryRecords"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="employeeName" label="员工姓名" width="100" />
        <el-table-column prop="department" label="部门" width="130" />
        <el-table-column prop="baseSalary" label="基本工资" width="100" align="right">
          <template #default="{ row }">{{ row.baseSalary.toLocaleString() }}</template>
        </el-table-column>
        <el-table-column prop="overtimePay" label="加班费" width="90" align="right">
          <template #default="{ row }">{{ row.overtimePay.toLocaleString() }}</template>
        </el-table-column>
        <el-table-column prop="bonus" label="奖金" width="80" align="right">
          <template #default="{ row }">{{ row.bonus.toLocaleString() }}</template>
        </el-table-column>
        <el-table-column label="社保公积金" width="110" align="right">
          <template #default="{ row }">
            <span style="color: #e53e3e;">-{{ (row.socialInsurance + row.housingFund).toLocaleString() }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="tax" label="个税" width="80" align="right">
          <template #default="{ row }">
            <span style="color: #e53e3e;">-{{ row.tax.toLocaleString() }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="netSalary" label="实发工资" width="100" align="right">
          <template #default="{ row }">
            <span style="font-weight: 700; color: #38a169;">
              {{ row.netSalary.toLocaleString() }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '已发放' ? 'success' : 'warning'" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" size="small" link @click="handleOpenEdit(row)">
              编辑
            </el-button>
            <el-button type="danger" size="small" link @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 添加/编辑工资对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="600px"
      :close-on-click-modal="false"
      @close="handleDialogClose"
    >
      <el-form
        ref="salaryFormRef"
        :model="salaryForm"
        label-width="100px"
        label-position="right"
      >
        <el-form-item label="员工" required>
          <el-select
            v-model="salaryForm.userId"
            placeholder="请选择员工"
            style="width: 100%;"
            :disabled="isEdit"
          >
            <el-option
              v-for="emp in employeeStore.employees"
              :key="emp.id"
              :label="emp.name"
              :value="emp.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="月份" required>
          <el-select v-model="salaryForm.month" placeholder="选择月份" style="width: 100%;">
            <el-option
              v-for="month in months"
              :key="month"
              :label="month"
              :value="month"
            />
          </el-select>
        </el-form-item>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="基本工资">
              <el-input-number
                v-model="salaryForm.baseSalary"
                :min="0"
                :precision="0"
                style="width: 100%;"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="加班费">
              <el-input-number
                v-model="salaryForm.overtimePay"
                :min="0"
                :precision="0"
                style="width: 100%;"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="奖金">
              <el-input-number
                v-model="salaryForm.bonus"
                :min="0"
                :precision="0"
                style="width: 100%;"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="社保">
              <el-input-number
                v-model="salaryForm.socialInsurance"
                :min="0"
                :precision="0"
                style="width: 100%;"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="公积金">
              <el-input-number
                v-model="salaryForm.housingFund"
                :min="0"
                :precision="0"
                style="width: 100%;"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="个税">
              <el-input-number
                v-model="salaryForm.tax"
                :min="0"
                :precision="0"
                style="width: 100%;"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="实发工资">
              <el-input-number
                v-model="salaryForm.netSalary"
                :min="0"
                :precision="0"
                style="width: 100%;"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-select v-model="salaryForm.status" style="width: 100%;">
                <el-option label="待发放" value="pending" />
                <el-option label="已发放" value="paid" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="formLoading" @click="handleSubmit">
          {{ isEdit ? '更新' : '添加' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>
