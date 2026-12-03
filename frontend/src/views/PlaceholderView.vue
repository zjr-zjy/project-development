<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => route.meta.title || '功能模块')
const owner = computed(() => route.meta.owner || '对应角色')
</script>

<template>
  <a-card :bordered="false">
    <a-result status="info" :title="`${title} · 建设中`" :sub-title="`该模块由角色 ${owner} 负责,完成后在此接入页面`" />
  </a-card>
</template>
