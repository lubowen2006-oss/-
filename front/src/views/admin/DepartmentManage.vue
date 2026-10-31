<script setup>
import { ref, computed, reactive, onMounted } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageBanner from '../../components/PageBanner.vue'
import { IMAGES } from '../../constants/images'

const employeeStore = useEmployeeStore()

onMounted(async () => {
  await Promise.all([
    employeeStore.fetchDepartments(),
    employeeStore.fetchEmployees()
  ])
})

const searchKeyword = ref('')

const filteredDepartments = computed(() => {
  if (searchKeyword.value) {
    return employeeStore.departments.filter(d =>
      d.name.includes(searchKeyword.value) ||
      (d.description && d.description.includes(searchKeyword.value))
    )
  }
  return employeeStore.departments
})

const showAddDialog = ref(false)
const showEditDialog = ref(false)
const currentDept = ref(null)
const newDept = reactive({
  name: '',
  description: ''
})

const resetForm = () => {
  newDept.name = ''
  newDept.description = ''
}

const addDepartment = async () => {
  if (!newDept.name) {
    ElMessage.warning('请填写部门名称')
    return
  }

  try {
    await ElMessageBox.confirm('确定要添加部门吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
    await employeeStore.addDepartment({
      name: newDept.name,
      description: newDept.description
    })
    ElMessage.success('部门添加成功')
    showAddDialog.value = false
    resetForm()
  } catch {
    // 取消或失败
  }
}

const editDepartment = (dept) => {
  currentDept.value = { ...dept }
  showEditDialog.value = true
}

const saveEdit = async () => {
  try {
    await ElMessageBox.confirm('确定要保存修改吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
    await employeeStore.updateDepartment(currentDept.value.id, {
      name: currentDept.value.name,
      description: currentDept.value.description
    })
    ElMessage.success('保存成功')
    showEditDialog.value = false
  } catch {
    // 取消或失败
  }
}

const deleteDepartment = async (dept) => {
  if (dept.memberCount > 0) {
    ElMessage.warning('该部门下还有员工，无法删除')
    return
  }

  try {
    await ElMessageBox.confirm(`确定要删除部门 ${dept.name} 吗？`, '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await employeeStore.deleteDepartment(dept.id)
    ElMessage.success('删除成功')
  } catch {
    // 取消或失败
  }
}
</script>

<template>
  <div class="department-manage">
    <PageBanner title="部门管理" :image="IMAGES.quickEntry.department">
      <el-button type="primary" @click="showAddDialog = true">
        <el-icon><Plus /></el-icon> 添加部门
      </el-button>
    </PageBanner>

    <div class="page-card">
      <!-- 搜索 -->
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索部门名称或描述"
            clearable
            style="width: 280px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
        </div>
        <div class="toolbar-right">
          <el-tag type="info">共 {{ filteredDepartments.length }} 个部门</el-tag>
        </div>
      </div>

      <!-- 部门表格 -->
      <el-table
        :data="filteredDepartments"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="name" label="部门名称" width="160">
          <template #default="{ row }">
            <div style="display: flex; align-items: center; gap: 8px;">
              <el-icon :size="18" color="#3182ce"><OfficeBuilding /></el-icon>
              <span style="font-weight: 600; color: #1a2736;">{{ row.name }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="employeeCount" label="部门人数" width="100" align="center">
          <template #default="{ row }">
            <el-tag type="info" size="small">{{ row.memberCount ?? row.employeeCount ?? 0 }}人</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="部门描述" show-overflow-tooltip />
        <el-table-column label="操作" width="150" align="center">
          <template #default="{ row }">
            <el-button type="primary" link @click="editDepartment(row)">编辑</el-button>
            <el-button type="danger" link @click="deleteDepartment(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 添加部门弹窗 -->
    <el-dialog v-model="showAddDialog" title="添加部门" width="500px" destroy-on-close>
      <el-form :model="newDept" label-width="80px">
        <el-form-item label="部门名称">
          <el-input v-model="newDept.name" placeholder="请输入部门名称" />
        </el-form-item>
        <el-form-item label="部门描述">
          <el-input
            v-model="newDept.description"
            type="textarea"
            :rows="3"
            placeholder="请输入部门描述"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showAddDialog = false">取消</el-button>
        <el-button type="primary" @click="addDepartment">确定</el-button>
      </template>
    </el-dialog>

    <!-- 编辑部门弹窗 -->
    <el-dialog v-model="showEditDialog" title="编辑部门" width="500px" destroy-on-close>
      <el-form v-if="currentDept" :model="currentDept" label-width="80px">
        <el-form-item label="部门名称">
          <el-input v-model="currentDept.name" />
        </el-form-item>
        <el-form-item label="部门描述">
          <el-input
            v-model="currentDept.description"
            type="textarea"
            :rows="3"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showEditDialog = false">取消</el-button>
        <el-button type="primary" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
