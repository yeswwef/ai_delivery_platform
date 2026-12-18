<template>
  <view class="rider-page">
    <view class="profile-head">
      <view class="between">
        <view class="ph-title">我的</view>
        <text class="pill" :class="isOnline ? 'pill-green' : 'pill-gray'">{{ isOnline ? '在线' : '离线' }}</text>
      </view>
    </view>

    <view class="card prof-card">
      <view class="row">
        <view class="avatar">{{ (rider.name || '骑').slice(0, 1) }}</view>
        <view class="flex1">
          <view class="name">{{ rider.name || '骑手' }}</view>
          <view class="muted small">{{ rider.phone }} · 门店 #{{ rider.storeId }}</view>
        </view>
        <text class="pill" :class="rider.healthCertStatus === 'APPROVED' ? 'pill-green' : 'pill-yellow'">
          {{ rider.healthCertStatus === 'APPROVED' ? '已认证' : (rider.healthCertStatus === 'PENDING' ? '审核中' : '未通过') }}
        </text>
      </view>
      <view class="divider"></view>
      <view class="stat-grid">
        <view class="stat"><view class="stat-num">{{ rider.maxConcurrent || 3 }}</view><view class="muted small">接单上限</view></view>
        <view class="stat"><view class="stat-num">{{ rider.activeTasks || 0 }}</view><view class="muted small">进行中</view></view>
        <view class="stat"><view class="stat-num">¥{{ money(rider.balance) }}</view><view class="muted small">余额</view></view>
      </view>
    </view>

    <view class="card menu">
      <view class="menu-item" @click="go('/pages/income/index')">
        <view class="menu-left"><image class="m-ico" src="/static/home/3d/wallet.png" mode="aspectFit" /><text>收入明细</text></view>
        <text class="arrow">›</text>
      </view>
      <view class="menu-item" @click="go('/pages/exception/index')">
        <view class="menu-left"><image class="m-ico" src="/static/home/3d/chat-bubble.png" mode="aspectFit" /><text>我的异常</text></view>
        <text class="arrow">›</text>
      </view>
      <view class="menu-item" @click="showCert">
        <view class="menu-left"><image class="m-ico" src="/static/home/3d/file.png" mode="aspectFit" /><text>健康证与培训</text></view>
        <text class="arrow">›</text>
      </view>
      <view class="menu-item" @click="switchAccount">
        <view class="menu-left"><image class="m-ico" src="/static/home/3d/setting.png" mode="aspectFit" /><text>切换账号</text></view>
        <text class="arrow">›</text>
      </view>
      <view class="menu-item danger" @click="logout">
        <view class="menu-left"><image class="m-ico" src="/static/home/3d/lock.png" mode="aspectFit" /><text>退出登录</text></view>
        <text class="arrow">›</text>
      </view>
    </view>
    <view class="foot muted small">真香外卖 · 骑手端 v1.0.0（H5 演示）</view>
    <TabBar active="profile" />
  </view>
</template>

<script>
import TabBar from '../../components/TabBar.vue'
import { riderMe, riderOffline } from '../../utils/api'
import { clearRiderLogin } from '../../utils/request'

export default {
  components: { TabBar },
  data() { return { rider: {} } },
  computed: { isOnline() { return this.rider.status === 'ONLINE' } },
  onShow() {
    if (!uni.getStorageSync('riderToken')) { uni.reLaunch({ url: '/pages/login/index' }); return }
    this.load()
  },
  methods: {
    money(v) { return Number(v || 0).toFixed(2) },
    async load() {
      try {
        const res = await riderMe()
        this.rider = res.data || {}
        uni.setStorageSync('riderInfo', this.rider)
      } catch (e) {}
    },
    go(url) { uni.navigateTo({ url }) },
    showCert() {
      uni.showModal({
        title: '健康证与培训',
        content: `健康证状态：${this.rider.healthCertStatus || '-'}，有效期：${this.rider.healthCertExpire || '-'}；线上培训：${this.rider.trainingPassed ? '已通过' : '未完成'}`,
        showCancel: false
      })
    },
    async switchAccount() {
      try { if (this.isOnline) await riderOffline() } catch (e) {}
      clearRiderLogin()
      uni.reLaunch({ url: '/pages/login/index' })
    },
    async logout() {
      try { if (this.isOnline) await riderOffline() } catch (e) {}
      clearRiderLogin()
      uni.reLaunch({ url: '/pages/login/index' })
    }
  }
}
</script>

<style scoped>
.profile-head { background: linear-gradient(180deg, #ffd84d 0%, #ffc200 100%); padding: 34rpx 28rpx 66rpx;
  border-radius: 0 0 32rpx 32rpx; }
.prof-card { margin-top: -40rpx; }
.avatar { width: 96rpx; height: 96rpx; line-height: 96rpx; text-align: center; border-radius: 50%;
  background: #1f2430; color: #ffc200; font-size: 42rpx; font-weight: 900; margin-right: 20rpx; flex-shrink: 0; }
.name { font-size: 34rpx; font-weight: 800; }
.stat-grid { display: flex; justify-content: space-around; text-align: center; }
.stat-num { font-size: 36rpx; font-weight: 800; }
.menu { padding: 4rpx 24rpx; }
.menu-item { display: flex; justify-content: space-between; align-items: center; padding: 26rpx 0;
  border-top: 1rpx solid #f0f1f4; font-size: 28rpx; }
.menu-item:first-child { border-top: none; }
.menu-left { display: flex; align-items: center; gap: 16rpx; }
.m-ico { width: 52rpx; height: 52rpx; }
.arrow { color: #b8bec9; font-size: 34rpx; }
.danger { color: #e5484d; }
.foot { text-align: center; margin-top: 26rpx; font-size: 22rpx; }
</style>
