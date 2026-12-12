<template>
  <a-card title="审计日志" sub-title="操作埋点只读记录(仅管理员)">
    <a-space style="margin-bottom: 12px" wrap>
      <a-input v-model:value="query.action" placeholder="动作,如 TEACHER_CREATE" style="width: 220px" allowClear @press-enter="search" />
      <a-input v-model:value="query.objectType" placeholder="对象类型,如 TEACHER" style="width: 180px" allowClear @press-enter="search" />
      <a-button type="primary" @click="search">查询</a-button>
      <a-button @click="reset">重置</a-button>
    </a-space>
    <a-table
      :columns="columns"
      :data-source="data.items"
      :loading="loading"
      row-key="id"
      :pagination="pagination"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'result'">
          <a-tag :color="record.result === 'SUCCESS' ? 'green' : 'red'">{{ record.result }}</a-tag>
        </template>
        <template v-else-if="column.key === 'operatedAt'">{{ formatTime(record.operatedAt) }}</template>
        <template v-else-if="column.key === 'detail'">
          <span class="detail-cell">{{ record.detail || '-' }}</span>
        </template>
      </template>
    </a-table>
  </a-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { listAuditLogs } from '../../api/audit'

const columns = [
  { title: 'ID', dataIndex: 'id', width: 80 },
  { title: '动作', dataIndex: 'action', width: 200 },
  { title: '对象类型', dataIndex: 'objectType', width: 140 },
  { title: '对象ID', dataIndex: 'objectId', width: 100 },
  { title: '结果', key: 'result', width: 100 },
  { title: '操作人', dataIndex: 'operatorId', width: 90 },
  { title: 'IP', dataIndex: 'ip', width: 130 },
  { title: '明细', key: 'detail', ellipsis: true },
  { title: '操作时间', key: 'operatedAt', width: 170 },
]

const query = reactive({ action: '', objectType: '', page: 1, size: 20 })
const data = ref({ items: [], total: 0, page: 1, size: 20 })
const loading = ref(false)

const pagination = computed(() => ({
  current: data.value.page,
  pageSize: data.value.size,
  total: data.value.total,
  showSizeChanger: false,
}))

function formatTime(v) { return v ? String(v).replace('T', ' ').slice(0, 19) : '-' }

async function load() {
  loading.value = true
  try {
    const params = { page: query.page, size: query.size }
    if (query.action) params.action = query.action
    if (query.objectType) params.objectType = query.objectType
    data.value = await listAuditLogs(params)
  } catch {
    // 统一拦截器已提示
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  query.action = ''
  query.objectType = ''
  query.page = 1
  load()
}

function onTableChange(pag) {
  query.page = pag.current
  load()
}

onMounted(load)
</script>

<style scoped>
.detail-cell {
  white-space: normal;
  word-break: break-all;
  font-size: 12px;
  color: #555;
}
</style>
