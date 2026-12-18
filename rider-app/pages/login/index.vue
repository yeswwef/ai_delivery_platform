<template>
  <view class="login-screen">
    <view class="brand">
      <view class="logo">真</view>
      <view class="brand-title">真香外卖</view>
      <view class="brand-sub">骑手端 · 接单配送</view>
    </view>
    <view class="login-card">
      <view class="field">
        <text class="label">手机号</text>
        <input class="input" v-model="phone" type="number" maxlength="11" placeholder="请输入手机号" />
      </view>
      <view class="field">
        <text class="label">密码</text>
        <input class="input" v-model="password" password placeholder="请输入密码" />
      </view>
      <button class="submit" :loading="loading" @click="submit">登录并上线</button>
      <view class="demo">演示账号：13800005678 / 123456</view>
    </view>
    <view class="footer">登录即表示同意《骑手服务协议》 · 演示环境采用模拟支付</view>
  </view>
</template>

<script>
import { riderLogin, riderOnline } from '../../utils/api'

export default {
  data() {
    return { phone: '', password: '', loading: false }
  },
  onLoad() {
    if (uni.getStorageSync('riderToken')) {
      uni.reLaunch({ url: '/pages/workbench/index' })
    }
  },
  methods: {
    async submit() {
      const phone = (this.phone || '').trim()
      const password = this.password || ''
      if (!/^1\d{10}$/.test(phone)) return uni.showToast({ title: '请输入正确手机号', icon: 'none' })
      if (!password) return uni.showToast({ title: '请输入密码', icon: 'none' })
      this.loading = true
      try {
        const res = await riderLogin({ phone, password })
        const data = res.data || {}
        if (!data.token) throw new Error('登录失败')
        uni.setStorageSync('riderToken', data.token)
        uni.setStorageSync('riderInfo', data.rider || {})
        try {
          const onlineRes = await riderOnline()
          const rider = { ...(data.rider || {}), ...(onlineRes.data || {}), status: 'ONLINE' }
          uni.setStorageSync('riderInfo', rider)
        } catch (e) {
          uni.showToast({ title: (e && e.msg) || '上线失败，可在工作台重试', icon: 'none' })
        }
        uni.reLaunch({ url: '/pages/workbench/index' })
      } catch (e) {
        uni.showToast({ title: (e && (e.msg || e.message)) || '登录失败', icon: 'none' })
      } finally {
        this.loading = false
      }
    }
  }
}
</script>

<style scoped>
.login-screen { min-height: 100vh; padding: 120rpx 44rpx 40rpx; box-sizing: border-box;
  background: linear-gradient(165deg, #ffd54a 0%, #ffc200 42%, #f7f8fa 42%, #f7f8fa 100%); }
.brand { text-align: center; }
.logo { width: 108rpx; height: 108rpx; line-height: 108rpx; margin: 0 auto 22rpx; border-radius: 30rpx;
  background: #1f2937; color: #ffc200; font-size: 58rpx; font-weight: 900; }
.brand-title { font-size: 48rpx; font-weight: 900; color: #1f2430; letter-spacing: 2rpx; }
.brand-sub { font-size: 24rpx; color: #5b4b00; margin-top: 8rpx; }
.login-card { margin-top: 64rpx; background: #ffffff; border-radius: 30rpx; padding: 38rpx 34rpx 30rpx;
  box-shadow: 0 20rpx 50rpx rgba(31, 36, 48, 0.12); }
.field { margin-bottom: 24rpx; }
.label { display: block; font-size: 22rpx; color: #6b7280; margin-bottom: 10rpx; }
.input { height: 88rpx; line-height: 88rpx; background: #f6f7f9; border-radius: 18rpx; padding: 0 24rpx;
  font-size: 27rpx; color: #1f2937; }
.submit { margin-top: 12rpx; height: 90rpx; line-height: 90rpx; border-radius: 45rpx; background: #ffc200;
  color: #1f2937; font-size: 30rpx; font-weight: 800; text-align: center; border: none; }
.demo { text-align: center; font-size: 22rpx; color: #9aa1ad; margin-top: 26rpx; }
.footer { text-align: center; font-size: 22rpx; color: #8b93a1; margin-top: 70rpx; line-height: 1.7; padding: 0 20rpx; }
</style>
