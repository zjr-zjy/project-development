<script setup>
import { computed, ref } from 'vue'
import { message } from 'ant-design-vue'
import { DownloadOutlined, PaperClipOutlined, UploadOutlined } from '@ant-design/icons-vue'
import { importStudents } from '../../api/student'
import request from '../../utils/request'

const props = defineProps({
  open: { type: Boolean, default: false },
})
const emit = defineEmits(['update:open', 'imported'])

const errorColumns = [
  { title: '行号', key: 'row', width: 90 },
  { title: '列', dataIndex: 'column', width: 110 },
  { title: '原因', dataIndex: 'message' },
]

const fileList = ref([])
const importing = ref(false)
const result = ref(null)
const errorMessage = ref('')

const canSubmit = computed(() => fileList.value.length === 1)

function beforeUpload(file) {
  const ok = /\.(xlsx|csv)$/i.test(file.name)
  if (!ok) {
    message.error('仅支持 CSV 或 XLSX 文件')
    return false
  }
  if (file.size > 10 * 1024 * 1024) {
    message.error('文件超过 10MB 限制')
    return false
  }
  return false // 阻止自动上传,提交时手动上传
}

async function downloadTemplate() {
  try {
    const blob = await request.get('/students/import-template', { responseType: 'blob' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = '学生导入模板.xlsx'
    link.click()
    URL.revokeObjectURL(url)
  } catch {
    // 拦截器统一提示
  }
}

async function submit() {
  if (!canSubmit.value) {
    message.warning('请先选择导入文件')
    return
  }
  importing.value = true
  result.value = null
  errorMessage.value = ''
  try {
    const formData = new FormData()
    formData.append('file', fileList.value[0])
    const data = await importStudents(formData)
    message.success(`导入成功:${data.successCount} 名学生已创建`)
    fileList.value = []
    result.value = null
    emit('imported')
  } catch (error) {
    // code=2006:展示行级错误清单;其他业务错误(如 1008 账户冲突,后端 message 带学号定位)原文展示
    if (error.code === 2006 && error.data) {
      result.value = error.data
    } else if (error.message) {
      errorMessage.value = error.message
    }
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <a-modal :open="open" title="学生批量导入" :width="720" :footer="null" @cancel="emit('update:open', false)">
    <a-alert type="info" show-icon class="tip"
      message="先全量校验后写入:任何一行有错误则整批不导入,并返回行级错误清单。文件支持 CSV/XLSX,≤10MB,≤2000 行。学号须为 14 位(S+学院号2位+专业号4位+入学年份4位+流水3位),初始密码统一为 12345678a。" />
    <div class="actions">
      <a-button @click="downloadTemplate">
        <template #icon><DownloadOutlined /></template>
        下载导入模板
      </a-button>
      <a-upload v-model:file-list="fileList" :before-upload="beforeUpload" :max-count="1" accept=".csv,.xlsx"
        :show-upload-list="false">
        <a-button>
          <template #icon><UploadOutlined /></template>
          选择文件
        </a-button>
      </a-upload>
      <a-button type="primary" :loading="importing" :disabled="!canSubmit" @click="submit">
        开始导入
      </a-button>
    </div>
    <div v-if="fileList.length" class="selected-file">
      <PaperClipOutlined class="file-icon" />
      <span class="file-name">已选文件：{{ fileList[0].name }}</span>
    </div>

    <template v-if="errorMessage">
      <a-divider />
      <a-alert type="error" show-icon class="tip" :message="errorMessage" />
    </template>

    <template v-if="result">
      <a-divider />
      <a-alert type="error" show-icon class="tip"
        :message="`导入未执行:存在 ${result.failureCount} 处校验错误,未写入任何数据,请修正后重新上传。`" />
      <a-table v-if="result.errors && result.errors.length" :columns="errorColumns" :data-source="result.errors"
        :row-key="(r) => `${r.row}-${r.column}`" size="small" :pagination="{ pageSize: 8 }">
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'row'">第 {{ record.row }} 行</template>
        </template>
      </a-table>
    </template>
  </a-modal>
</template>

<style scoped>
.tip {
  margin-bottom: 16px;
}

.actions {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}

.selected-file {
  margin-top: 12px;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: #f6f8fa;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
}

.selected-file .file-icon {
  color: #8a8f99;
}

.selected-file .file-name {
  color: #4b5563;
  font-size: 13px;
  word-break: break-all;
}
</style>
