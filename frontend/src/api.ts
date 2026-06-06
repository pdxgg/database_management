import axios from 'axios'

export const api = axios.create({ baseURL: '/api', timeout: 35000 })

api.interceptors.response.use(
  response => response,
  error => Promise.reject(new Error(error.response?.data?.message || error.message || '请求失败'))
)

export const enc = (value: string) => encodeURIComponent(value)
