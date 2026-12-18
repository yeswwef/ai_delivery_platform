<template>
  <view class="rider-page">
    <view class="page-head">
      <view class="ph-title">我的任务</view>
      <view class="ph-sub">进行中 {{ counts.active }} · 已完成 {{ counts.done }} · 已取消 {{ counts.cancelled }}</view>
    </view>
    <view class="tabs">
      <view class="tab" :class="{ on: tab === 'active' }" @click="tab = 'active'">进行中</view>
      <view class="tab" :class="{ on: tab === 'done' }" @click="tab = 'done'">已完成</view>
      <view class="tab" :class="{ on: tab === 'cancelled' }" @click="tab = 'cancelled'">已取消</view>
    </view>

    <view v-if="list.length === 0" class="empty">暂无任务</view>
    <view v-for="t in list" :key="t.id" class="card task-card" @click="goDetail(t)">
      <view class="between">
        <view class="order">订单 {{ t.orderNumber }}</view>
        <text class="pill" :class="pillClass(t.status)">{{ t.statusText }}</text>
      </view>
      <view class="addr"><text class="mini-pin yellow">取</text><text class="addr-text">{{ t.storeName || t.pickupAddr }}</text></view>
      <view class="addr"><text class="mini-pin blue">送</text><text class="addr-text">{{ t.dropAddr }}</text></view>
      <view class="between mt">
        <view class="muted small">预计 {{ t.etaMinutes }} 分钟送达 · 配送费 ¥{{ money(t.deliveryFee) }}</view>
        <button class="btn-primary btn-sm">{{ t.status === 'DELIVERED' || t.status === 'CANCELLED' ? '查看' : '继续配送' }}</button>
      </view>
    </view>
    <TabBar active="tasks" />
  </view>
</template>

<script>
import TabBar from '../../components/TabBar.vue'
import { riderMyTasks } from '../../utils/api'

export default {
  components: { TabBar },
  data() {
    return { tab: 'active', all: [] }
  },
  computed: {
    counts() {
      return {
        active: this.all.filter(t => ['ACCEPTED', 'ARRIVED_STORE', 'DELIVERING'].includes(t.status)).length,
        done: this.all.filter(t => t.status === 'DELIVERED').length,
        cancelled: this.all.filter(t => t.status === 'CANCELLED').length
      }
    },
    list() {
      if (this.tab === 'active') return this.all.filter(t => ['ACCEPTED', 'ARRIVED_STORE', 'DELIVERING'].includes(t.status))
      if (this.tab === 'done') return this.all.filter(t => t.status === 'DELIVERED')
      return this.all.filter(t => t.status === 'CANCELLED')
    }
  },
  onShow() {
    if (!uni.getStorageSync('riderToken')) { uni.reLaunch({ url: '/pages/login/index' }); return }
    this.load()
  },
  onPullDownRefresh() { this.load().finally(() => uni.stopPullDownRefresh()) },
  methods: {
    money(v) { return Number(v || 0).toFixed(2) },
    pillClass(s) {
      if (s === 'DELIVERED') return 'pill-green'
      if (s === 'CANCELLED') return 'pill-gray'
      return 'pill-yellow'
    },
    async load() {
      try {
        const res = await riderMyTasks()
        this.all = res.data || []
      } catch (e) {
        uni.showToast({ title: (e && e.msg) || '加载失败', icon: 'none' })
      }
    },
    goDetail(t) { uni.navigateTo({ url: `/pages/task-detail/index?id=${t.id}` }) }
  }
}
</script>

<style scoped>
.task-card { margin-top: 12rpx; }
.order { font-size: 26rpx; color: #6b7280; }
.addr { font-size: 26rpx; margin-top: 14rpx; color: #1f2430; display: flex; align-items: flex-start; }
.mini-pin { width: 32rpx; height: 32rpx; line-height: 32rpx; text-align: center; border-radius: 10rpx;
  font-size: 20rpx; margin-right: 10rpx; flex-shrink: 0; font-weight: 700; }
.mini-pin.yellow { background: #fff4d1; color: #8a6a00; }
.mini-pin.blue { background: #eaf2ff; color: #2563eb; }
.addr-text { line-height: 1.4; }
</style>
