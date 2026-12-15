<template>
  <!-- 全局中文 locale(2026-12-15 走查反馈):日期面板/内置按钮/空状态等 antd 弹层文案统一中文 -->
  <a-config-provider :locale="zhCN">
    <router-view />
  </a-config-provider>
</template>

<script setup>
import zhCN from 'ant-design-vue/es/locale/zh_CN'
</script>
