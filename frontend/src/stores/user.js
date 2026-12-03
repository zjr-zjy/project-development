import { defineStore } from 'pinia'
import { getMe, login as apiLogin, logout as apiLogout } from '../api/auth'

const HOME_BY_ROLE = {
  ADMIN: '/admin/users',
  TEACHER: '/my-courses',
  STUDENT: '/my-courses',
}

export const useUserStore = defineStore('user', {
  state: () => ({
    user: null,
    menus: [],
  }),
  getters: {
    isLoggedIn: (state) => !!state.user,
    homePath: (state) => (state.user ? HOME_BY_ROLE[state.user.role] || '/my-courses' : '/login'),
  },
  actions: {
    async login(payload) {
      const data = await apiLogin(payload)
      this.user = data
      this.menus = data.menus || []
      return data
    },
    async fetchMe() {
      const data = await getMe()
      this.user = data
      this.menus = data.menus || []
      return data
    },
    async logout() {
      try {
        await apiLogout()
      } finally {
        this.clear()
      }
    },
    clear() {
      this.user = null
      this.menus = []
    },
  },
})
