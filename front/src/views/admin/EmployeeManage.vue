<script setup>
import { ref, computed, reactive, onMounted } from 'vue'
import { useEmployeeStore } from '../../stores/employee'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../../api/request'
import UserAvatar from '../../components/UserAvatar.vue'
import ImageUpload from '../../components/ImageUpload.vue'
import PageBanner from '../../components/PageBanner.vue'
import { IMAGES } from '../../constants/images'

const employeeStore = useEmployeeStore()

onMounted(async () => {
  await employeeStore.fetchDepartments()
  await employeeStore.fetchEmployees()
})

const searchKeyword = ref('')
const filterDepartment = ref('')
const filterStatus = ref('')

const filteredEmployees = computed(() => {
  let result = employeeStore.employees

  if (searchKeyword.value) {
    result = result.filter(e =>
      e.name.includes(searchKeyword.value) ||
      e.username.includes(searchKeyword.value) ||
      e.position.includes(searchKeyword.value) ||
      e.email.includes(searchKeyword.value)
    )
  }

  if (filterDepartment.value) {
    result = result.filter(e => e.department === filterDepartment.value)
  }

  if (filterStatus.value) {
    result = result.filter(e => e.status === filterStatus.value)
  }

  return result
})

const showAddDialog = ref(false)
const showEditDialog = ref(false)
const currentEmployee = ref(null)
const newEmployee = reactive({
  username: '',
  name: '',
  gender: '',
  departmentId: null,
  position: '',
  email: '',
  phone: '',
  role: 'employee',
  password: '123456',
  joinDate: '',
  avatar: ''
})

const resetForm = () => {
  newEmployee.username = ''
  newEmployee.name = ''
  newEmployee.gender = ''
  newEmployee.departmentId = null
  newEmployee.position = ''
  newEmployee.email = ''
  newEmployee.phone = ''
  newEmployee.role = 'employee'
  newEmployee.password = '123456'
  newEmployee.joinDate = ''
  newEmployee.avatar = ''
}

const addEmployee = () => {
  if (!newEmployee.username || !newEmployee.name || !newEmployee.departmentId || !newEmployee.position) {
    ElMessage.warning('请填写完整信息')
    return
  }

  ElMessageBox.confirm('确定要添加员工吗？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'info'
  }).then(async () => {
    await request.post('/user/add', {
      username: newEmployee.username,
      realName: newEmployee.name,
      password: newEmployee.password || '123456',
      role: newEmployee.role,
      gender: newEmployee.gender,
      email: newEmployee.email,
      phone: newEmployee.phone,
      departmentId: newEmployee.departmentId,
      position: newEmployee.position,
      avatar: newEmployee.avatar || null
    })
    ElMessage.success('员工添加成功')
    showAddDialog.value = false
    resetForm()
    employeeStore.fetchEmployees()
  }).catch(() => {})
}

const editEmployee = (employee) => {
  currentEmployee.value = {
    ...employee,
    departmentId: employee.departmentId || employeeStore.departments.find(d => d.name === employee.department)?.id || null,
    statusCode: employee.statusCode ?? (employee.status === '在职' ? 1 : 0),
    password: ''
  }
  showEditDialog.value = true
}

const saveEdit = () => {
  ElMessageBox.confirm('确定要保存修改吗？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'info'
  }).then(async () => {
    const payload = {
      id: currentEmployee.value.id,
      username: currentEmployee.value.username,
      realName: currentEmployee.value.name,
      gender: currentEmployee.value.gender,
      email: currentEmployee.value.email,
      phone: currentEmployee.value.phone,
      departmentId: currentEmployee.value.departmentId,
      position: currentEmployee.value.position,
      role: currentEmployee.value.role,
      avatar: currentEmployee.value.avatar || null,
      status: currentEmployee.value.statusCode
    }
    if (currentEmployee.value.password) {
      payload.password = currentEmployee.value.password
    }
    await request.put('/user/update', payload)
    ElMessage.success('保存成功')
    showEditDialog.value = false
    employeeStore.fetchEmployees()
  }).catch(() => {})
}

const deleteEmployee = (employee) => {
  ElMessageBox.confirm(`确定要删除员工 ${employee.name} 吗？`, '警告', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    await request.delete(`/user/delete/${employee.id}`)
    ElMessage.success('删除成功')
    employeeStore.fetchEmployees()
  }).catch(() => {})
}
</script>

<template>
  <div class="employee-manage">
    <PageBanner title="员工管理" :image="IMAGES.quickEntry.employee">
      <el-button type="primary" @click="showAddDialog = true">
        <el-icon><Plus /></el-icon> 添加员工
      </el-button>
    </PageBanner>

    <div class="page-card">
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="searchKeyword"
            placeholder="搜索员工姓名、用户名、职位或邮箱"
            clearable
            style="width: 280px;"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="filterDepartment" placeholder="选择部门" clearable style="width: 150px;">
            <el-option
              v-for="dept in employeeStore.departments"
              :key="dept.id"
              :label="dept.name"
              :value="dept.name"
            />
          </el-select>
          <el-select v-model="filterStatus" placeholder="员工状态" clearable style="width: 120px;">
            <el-option label="在职" value="在职" />
            <el-option label="离职" value="离职" />
          </el-select>
        </div>
        <div class="toolbar-right">
          <el-tag type="info">共 {{ filteredEmployees.length }} 人</el-tag>
        </div>
      </div>

      <el-table :data="filteredEmployees" stripe style="width: 100%;">
        <el-table-column label="员工" min-width="200">
          <template #default="{ row }">
            <div style="display: flex; align-items: center; gap: 10px;">
              <UserAvatar :name="row.name" :src="row.avatar" :size="36" />
              <div>
                <div style="font-weight: 600; color: #1a2736;">{{ row.name }}</div>
                <div style="font-size: 12px; color: #718096;">{{ row.username }} · {{ row.email }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="department" label="部门" width="120" />
        <el-table-column prop="position" label="职位" width="140" />
        <el-table-column prop="gender" label="性别" width="70" />
        <el-table-column prop="phone" label="手机" width="120" />
        <el-table-column prop="role" label="角色" width="90">
          <template #default="{ row }">
            <el-tag :type="row.role === 'admin' ? 'danger' : 'info'" size="small">
              {{ row.role === 'admin' ? '管理员' : '员工' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="joinDate" label="入职日期" width="120" />
        <el-table-column prop="status" label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '在职' ? 'success' : 'danger'" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" align="center">
          <template #default="{ row }">
            <el-button type="primary" link @click="editEmployee(row)">编辑</el-button>
            <el-button type="danger" link @click="deleteEmployee(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="showAddDialog" title="添加员工" width="560px" destroy-on-close>
      <el-form :model="newEmployee" label-width="90px">
        <el-form-item label="用户名" required>
          <el-input v-model="newEmployee.username" placeholder="登录用户名" />
        </el-form-item>
        <el-form-item label="姓名" required>
          <el-input v-model="newEmployee.name" placeholder="真实姓名" />
        </el-form-item>
        <el-form-item label="性别">
          <el-select v-model="newEmployee.gender" placeholder="请选择" style="width: 100%;">
            <el-option label="男" value="男" />
            <el-option label="女" value="女" />
          </el-select>
        </el-form-item>
        <el-form-item label="部门" required>
          <el-select v-model="newEmployee.departmentId" placeholder="请选择部门" style="width: 100%;">
            <el-option v-for="dept in employeeStore.departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="职位" required>
          <el-input v-model="newEmployee.position" placeholder="请输入职位" />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="newEmployee.role" style="width: 100%;">
            <el-option label="员工" value="employee" />
            <el-option label="管理员" value="admin" />
          </el-select>
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="newEmployee.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="手机">
          <el-input v-model="newEmployee.phone" placeholder="请输入手机号" />
        </el-form-item>
        <el-form-item label="头像">
          <ImageUpload v-model="newEmployee.avatar" :name="newEmployee.name || '员工'" :size="72" />
        </el-form-item>
        <el-form-item label="初始密码">
          <el-input v-model="newEmployee.password" placeholder="默认 123456" />
        </el-form-item>
        <el-form-item label="入职日期">
          <el-date-picker v-model="newEmployee.joinDate" type="date" placeholder="选择入职日期" style="width: 100%;" value-format="YYYY-MM-DD" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showAddDialog = false">取消</el-button>
        <el-button type="primary" @click="addEmployee">确定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="showEditDialog" title="编辑员工" width="560px" destroy-on-close>
      <el-form v-if="currentEmployee" :model="currentEmployee" label-width="90px">
        <el-form-item label="用户名">
          <el-input v-model="currentEmployee.username" />
        </el-form-item>
        <el-form-item label="姓名">
          <el-input v-model="currentEmployee.name" />
        </el-form-item>
        <el-form-item label="性别">
          <el-select v-model="currentEmployee.gender" style="width: 100%;">
            <el-option label="男" value="男" />
            <el-option label="女" value="女" />
          </el-select>
        </el-form-item>
        <el-form-item label="部门">
          <el-select v-model="currentEmployee.departmentId" style="width: 100%;">
            <el-option v-for="dept in employeeStore.departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="职位">
          <el-input v-model="currentEmployee.position" />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="currentEmployee.role" style="width: 100%;">
            <el-option label="员工" value="employee" />
            <el-option label="管理员" value="admin" />
          </el-select>
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="currentEmployee.email" />
        </el-form-item>
        <el-form-item label="手机">
          <el-input v-model="currentEmployee.phone" />
        </el-form-item>
        <el-form-item label="头像">
          <ImageUpload
            v-model="currentEmployee.avatar"
            :name="currentEmployee.name"
            :size="72"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="currentEmployee.statusCode" style="width: 100%;">
            <el-option label="在职" :value="1" />
            <el-option label="离职" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="currentEmployee.password" type="password" placeholder="不修改请留空" show-password />
        </el-form-item>
        <el-form-item label="入职日期">
          <el-input v-model="currentEmployee.joinDate" disabled />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showEditDialog = false">取消</el-button>
        <el-button type="primary" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
