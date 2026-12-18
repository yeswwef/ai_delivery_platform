import { baseUrl } from './env'

function getToken() {
  return uni.getStorageSync('riderToken') || ''
}

export function clearRiderLogin() {
  uni.removeStorageSync('riderToken')
  uni.removeStorageSync('riderInfo')
}

export function request({ url = '', params = {}, method = 'GET' }) {
  const header = {
    'Accept': 'application/json',
    'Content-Type': 'application/json',
    'rider-token': getToken()
  }
  return new Promise((resolve, reject) => {
    uni.request({
      url: baseUrl + url,
      data: params,
      header,
      method,
      success: (res) => {
        const data = res.data || {}
        if (res.statusCode === 401 || data.code === 401 || data.code === 0 && /登录已失效/.test(data.msg || '')) {
          clearRiderLogin()
          uni.reLaunch({ url: '/pages/login/index' })
          reject(data || { code: 401, msg: '登录已失效' })
          return
        }
        if (data.code === 1 || data.code === 200) {
          resolve(data)
        } else {
          reject(data && data.msg ? data : { msg: '请求失败' })
        }
      },
      fail: (err) => {
        reject({ msg: '网络异常，请稍后重试' })
      }
    })
  })
}
