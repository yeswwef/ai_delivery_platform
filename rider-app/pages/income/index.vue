<template>
  <view class="rider-page no-tab">
    <view class="nav-head">
      <view class="nav-back" @click="back">‹</view>
      <view class="nav-title">收入明细</view>
      <view class="days">
        <text :class="{ on: days === 7 }" @click="setDays(7)">近7天</text>
        <text :class="{ on: days === 30 }" @click="setDays(30)">近30天</text>
      </view>
    </view>

    <view class="balance-card">
      <image class="balance-ico" src="/static/home/3d/wallet.png" mode="aspectFit" />
      <view class="balance-label">可提现余额（模拟）</view>
      <view class="balance">¥{{ money(summary.balance) }}</view>
      <view class="balance-sub">今日收入 ¥{{ money(summary.todayIncome) }} · 近{{ days }}天 ¥{{ money(summary.totalIncome) }}</view>
      <view class="between balance-foot">
        <view class="small">今日完成 <text class="strong">{{ summary.deliveredCount || 0 }}</text> 单</view>
        <view class="withdraw" @click="withdraw">提现（模拟）</view>
      </view>
    </view>

    <view class="card">
      <view class="card-title">收入流水</view>
      <view v-if="ledger.length === 0" class="empty small">暂无流水</view>
      <view v-for="l in ledger" :key="l.id" class="ledger-row">
        <view class="ico-wrap"><image class="ico" src="/static/home/3d/wallet.png" mode="aspectFit" /></view>
        <view class="flex1">
          <view class="small strong">{{ typeLabel(l.type) }}</view>
          <view class="muted small">{{ l.description }}</view>
          <view class="muted small">{{ l.createdAt }}</view>
        </view>
        <view class="amount">+{{ money(l.amount) }}</view>
      </view>
    </view>
  </view>
</template>

<script>
import { riderIncomeSummary, riderIncomeLedger } from '../../utils/api'

export default {
  data() {
    return { days: 7, summary: {}, ledger: [], loading: false }
  },
  onLoad() { this.load() },
  methods: {
    money(v) { return Number(v || 0).toFixed(2) },
    typeLabel(t) {
      if (t === 'DELIVERY_FEE') return '配送费'
      if (t === 'CANCEL_COMPENSATION') return '取消补偿'
      if (t === 'BONUS') return '奖励'
      return t || '其他'
    },
    setDays(d) { this.days = d; this.load() },
    async load() {
      try {
        const [s, l] = await Promise.all([riderIncomeSummary(this.days), riderIncomeLedger(1, 50)])
        this.summary = s.data || {}
        this.ledger = (l.data && l.data.records) || []
      } catch (e) {
        uni.showToast({ title: (e && e.msg) || '加载失败', icon: 'none' })
      }
    },
    withdraw() { uni.showToast({ title: '演示环境提现为模拟操作', icon: 'none' }) },
    back() {
      const pages = getCurrentPages()
      if (pages.length > 1) uni.navigateBack()
      else uni.reLaunch({ url: '/pages/profile/index' })
    }
  }
}
</script>

<style scoped>
.days { display: flex; gap: 10rpx; font-size: 23rpx; }
.days text { padding: 8rpx 18rpx; border-radius: 999rpx; background: rgba(255, 255, 255, 0.55); color: #5b4b00; }
.days text.on { background: #1f2430; color: #ffc200; font-weight: 700; }
.balance-card { position: relative; overflow: hidden; margin: 22rpx 24rpx 18rpx; padding: 30rpx;
  border-radius: 28rpx; background: linear-gradient(135deg, #ffe08a, #ffc200); color: #1f2430;
  box-shadow: 0 14rpx 34rpx rgba(255, 194, 0, 0.28); }
.balance-ico { position: absolute; right: 18rpx; top: 12rpx; width: 140rpx; height: 140rpx; opacity: 0.35; }
.balance-label { font-size: 24rpx; color: #6b5300; }
.balance { font-size: 64rpx; font-weight: 900; margin: 8rpx 0 4rpx; }
.balance-sub { font-size: 24rpx; color: #5b4b00; }
.balance-foot { margin-top: 22rpx; font-size: 26rpx; position: relative; z-index: 1; }
.strong { font-weight: 800; }
.withdraw { background: #1f2430; color: #ffc200; padding: 12rpx 28rpx; border-radius: 999rpx; font-size: 24rpx; font-weight: 700; }
.card-title { margin-bottom: 8rpx; }
.ledger-row { display: flex; align-items: center; padding: 20rpx 0; border-top: 1rpx solid #f0f1f4; }
.ledger-row:first-of-type { border-top: none; }
.ico-wrap { width: 72rpx; height: 72rpx; border-radius: 20rpx; background: #fff7e0; display: flex;
  align-items: center; justify-content: center; margin-right: 18rpx; flex-shrink: 0; }
.ico { width: 52rpx; height: 52rpx; }
.amount { font-size: 32rpx; font-weight: 900; color: #18a058; }
</style>
