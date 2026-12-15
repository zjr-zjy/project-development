import { createApp } from 'vue'
import { createPinia } from 'pinia'
import Antd from 'ant-design-vue'
import 'ant-design-vue/dist/reset.css'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import './style.css'
import App from './App.vue'
import router from './router'

// 日期组件中文:antd ConfigProvider 管组件文案(placeholder/按钮),日历格子(月份/星期)由 dayjs locale 决定
dayjs.locale('zh-cn')

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(Antd)
app.mount('#app')
