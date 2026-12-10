import axios from 'axios'
import { message } from 'ant-design-vue'

/**
 * 统一 axios 实例:
 * - baseURL /api,携带 Session Cookie
 * - 自动读取 XSRF-TOKEN Cookie 并写入 X-XSRF-TOKEN 请求头(Spring Security CSRF)
 * - 解包 { code, message, data };code !== 0 统一提示
 * - 401 清登录态回登录页;403 只提示不跳转
 */
const request = axios.create({
  baseURL: '/api',
  timeout: 15000,
  withCredentials: true,
  xsrfCookieName: 'XSRF-TOKEN',
  xsrfHeaderName: 'X-XSRF-TOKEN',
})

request.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body.code === 'number') {
      if (body.code === 0) {
        return body.data
      }
      if (body.code !== 1004) {
        // 参数校验失败(9000)时 data 为字段级明细对象,拼接展示帮助用户定位
        const detail = body.data && typeof body.data === 'object' && !Array.isArray(body.data)
          ? Object.values(body.data).filter(Boolean).map(String).join('; ')
          : ''
        message.error(detail
          ? `${body.message || '请求失败'}: ${detail}`
          : (body.message || '请求失败'))
      }
      const error = new Error(body.message || '请求失败')
      error.code = body.code
      error.data = body.data
      return Promise.reject(error)
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    if (status === 401) {
      redirectToLogin()
    } else if (status === 403) {
      message.error('无权限访问')
    } else {
      const text = error.response?.data?.message || '网络异常,请稍后重试'
      message.error(text)
    }
    return Promise.reject(error)
  },
)

function redirectToLogin() {
  if (window.location.pathname !== '/login') {
    const redirect = encodeURIComponent(window.location.pathname + window.location.search)
    window.location.assign(`/login?redirect=${redirect}`)
  }
}

export default request
