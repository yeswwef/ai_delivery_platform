<template>
  <view class="rider-page no-tab detail-page">
    <view class="detail-head">
      <view class="nav-row">
        <view class="back" @click="back">‹</view>
        <view class="detail-title">任务详情</view>
        <view class="order-no" v-if="task">#{{ task.orderNumber }}</view>
      </view>
      <view class="head-status" v-if="task">
        <text class="pill" :class="pillClass(task.status)">{{ task.statusText }}</text>
        <text class="eta" v-if="task.etaMinutes !== undefined">预计 {{ task.etaMinutes }} 分钟</text>
      </view>
    </view>

    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="!task" class="empty">任务不存在</view>
    <template v-else>
      <view class="card steps-card">
        <view class="timeline" v-if="task.status !== 'CANCELLED'">
          <view v-for="(label, idx) in steps" :key="label" class="tl-step"
                :class="{ done: idx < activeIndex, active: idx === activeIndex }">
            <view class="tl-dot">{{ idx < activeIndex ? '✓' : idx + 1 }}</view>
            <text>{{ label }}</text>
          </view>
        </view>
        <view v-else class="cancel-text">任务已取消{{ task.cancelReason ? '：' + task.cancelReason : '' }}</view>
      </view>

      <view class="card">
        <view class="row-between">
          <view class="card-title">取餐点</view>
          <text class="pill pill-green" v-if="task.status === 'ARRIVED_STORE' || task.status === 'DELIVERING' || task.status === 'DELIVERED'">已取餐</text>
        </view>
        <view class="place">{{ task.storeName || ('门店 #' + task.storeId) }} · {{ task.pickupAddr }}</view>
        <view class="row gap" v-if="task.storePhone">
          <text class="muted small">商家电话：{{ task.storePhone }}</text>
          <button class="btn-plain btn-sm" @click="call(task.storePhone)">联系商家</button>
        </view>
      </view>

      <view class="card">
        <view class="between">
          <view class="card-title">送达地址</view>
          <text class="pill pill-blue" v-if="task.dropLat">距离 {{ distanceText }}</text>
        </view>
        <view class="place">{{ task.dropAddr }}</view>
        <view v-if="task.customerName" class="muted small mt">
          {{ task.customerName }} {{ task.customerPhone }} <text v-if="task.remark">· 备注：{{ task.remark }}</text>
        </view>
        <view class="items" v-if="task.itemsSummary">{{ task.itemsSummary }}</view>
        <view class="row gap" v-if="task.dropAddr">
          <button class="btn-plain btn-sm" @click="copy(task.dropAddr)">复制地址</button>
          <button class="btn-plain btn-sm" @click="openNav">打开导航</button>
          <button class="btn-plain btn-sm" v-if="task.customerPhone" @click="call(task.customerPhone)">联系顾客</button>
        </view>
      </view>

      <view class="card">
        <view class="between">
          <view>
            <view class="muted small">配送费</view>
            <view class="fee">¥{{ money(task.deliveryFee) }}</view>
          </view>
          <view class="right-info">
            <view class="muted small">下单时间</view>
            <view class="small">{{ task.createdAt || '-' }}</view>
          </view>
        </view>
      </view>

      <view class="action-bar">
        <button class="btn-plain btn-sm" v-if="canException" @click="goException">异常上报</button>
        <button v-if="task.status === 'PENDING'" class="btn-primary btn-main" :loading="acting" @click="doAct('accept')">立即抢单</button>
        <button v-else-if="task.status === 'ACCEPTED'" class="btn-primary btn-main" :loading="acting" @click="doAct('arrive')">已到店</button>
        <button v-else-if="task.status === 'ARRIVED_STORE'" class="btn-primary btn-main" :loading="acting" @click="doAct('pickup')">确认取餐并出发</button>
        <button v-else-if="task.status === 'DELIVERING'" class="btn-dark btn-main" :loading="acting" @click="confirmDeliver">滑动确认送达</button>
      </view>
    </template>
  </view>
</template>

<script>
import { riderTaskDetail, riderAccept, riderArrive, riderPickup, riderDeliver } from '../../utils/api'

export default {
  data() {
    return { id: null, task: null, loading: true, acting: false, steps: ['已接单', '已到店', '配送中', '已送达'] }
  },
  computed: {
    activeIndex() {
      const s = this.task && this.task.status
      if (s === 'PENDING') return -1
      return { ACCEPTED: 0, ARRIVED_STORE: 1, DELIVERING: 2, DELIVERED: 3 }[s] ?? -1
    },
    canException() {
      return this.task && ['ACCEPTED', 'ARRIVED_STORE', 'DELIVERING'].includes(this.task.status)
    },
    distanceText() {
      const m = Number(this.task && this.task.distanceM || 0)
      return m >= 1000 ? (m / 1000).toFixed(1) + ' km' : m + ' m'
    }
  },
  onLoad(query) {
    this.id = query.id
    this.load()
  },
  onShow() {
    if (this.id) this.load()
  },
  methods: {
    money(v) { return Number(v || 0).toFixed(2) },
    pillClass(s) {
      if (s === 'DELIVERING' || s === 'DELIVERED') return 'pill-green'
      if (s === 'CANCELLED') return 'pill-gray'
      return 'pill-yellow'
    },
    async load() {
      this.loading = true
      try {
        const res = await riderTaskDetail(this.id)
        this.task = res.data || null
      } catch (e) {
        this.task = null
        uni.showToast({ title: (e && e.msg) || '加载失败', icon: 'none' })
      } finally {
        this.loading = false
      }
    },
    async run(fn, successMsg) {
      this.acting = true
      try {
        const res = await fn(this.id)
        if (res && res.data) this.task = { ...this.task, ...res.data }
        uni.showToast({ title: successMsg, icon: 'success' })
        setTimeout(() => this.load(), 500)
      } catch (e) {
        uni.showToast({ title: (e && e.msg) || '操作失败', icon: 'none' })
        this.load()
      } finally {
        this.acting = false
      }
    },
    doAct(type) {
      if (type === 'accept') return this.run(riderAccept, '抢单成功')
      if (type === 'arrive') return this.run(riderArrive, '已到店')
      if (type === 'pickup') return this.run(riderPickup, '取餐成功，开始配送')
    },
    confirmDeliver() {
      uni.showModal({
        title: '确认送达',
        content: '确认已将订单送达顾客？',
        success: (r) => { if (r.confirm) this.run(riderDeliver, '已送达') }
      })
    },
    back() {
      const pages = getCurrentPages()
      if (pages.length > 1) uni.navigateBack()
      else uni.reLaunch({ url: '/pages/workbench/index' })
    },
    goException() {
      uni.navigateTo({ url: `/pages/exception/index?taskId=${this.id}&orderNumber=${this.task.orderNumber || ''}` })
    },
    call(phone) {
      if (!phone) return uni.showToast({ title: '暂无联系方式', icon: 'none' })
      uni.makePhoneCall({ phoneNumber: phone })
    },
    copy(text) {
      uni.setClipboardData({ data: text || '', success: () => uni.showToast({ title: '地址已复制', icon: 'none' }) })
    },
    openNav() {
      uni.showToast({ title: '演示环境未接入地图导航', icon: 'none' })
    }
  }
}
</script>

<style scoped>
.detail-page { padding-bottom: 170rpx; }
.detail-head { background: linear-gradient(180deg, #ffd84d 0%, #ffc200 100%); padding: 26rpx 24rpx 54rpx;
  border-radius: 0 0 32rpx 32rpx; }
.nav-row { display: flex; align-items: center; gap: 14rpx; }
.back { width: 58rpx; height: 58rpx; line-height: 50rpx; text-align: center; border-radius: 50%;
  background: rgba(255, 255, 255, 0.55); font-size: 44rpx; color: #1f2430; flex-shrink: 0; }
.detail-title { font-size: 34rpx; font-weight: 900; flex: 1; color: #1f2430; }
.order-no { font-size: 22rpx; color: #5b4b00; }
.head-status { display: flex; justify-content: space-between; align-items: center; margin-top: 18rpx; }
.eta { font-size: 23rpx; color: #5b4b00; }
.steps-card { margin-top: -28rpx; position: relative; z-index: 1; }
.timeline { display: flex; justify-content: space-between; padding: 8rpx 0 2rpx; }
.tl-step { flex: 1; text-align: center; font-size: 22rpx; color: #9aa1ad; }
.tl-dot { width: 34rpx; height: 34rpx; line-height: 34rpx; border-radius: 50%; margin: 0 auto 10rpx;
  background: #eef0f3; color: #9aa1ad; font-size: 20rpx; }
.tl-step.done .tl-dot { background: #ffc200; color: #1f2430; }
.tl-step.done { color: #1f2430; }
.tl-step.active .tl-dot { background: #1f2430; color: #ffc200; box-shadow: 0 0 0 8rpx rgba(255, 194, 0, 0.25); }
.tl-step.active { color: #1f2430; font-weight: 700; }
.cancel-text { color: #e5484d; font-size: 26rpx; padding: 6rpx 0; }
.card-title { font-size: 30rpx; font-weight: 800; }
.place { font-size: 28rpx; margin-top: 14rpx; color: #1f2430; line-height: 1.45; }
.row-between { display: flex; justify-content: space-between; align-items: center; }
.gap { gap: 14rpx; margin-top: 14rpx; flex-wrap: wrap; }
.mt { margin-top: 14rpx; }
.items { margin-top: 14rpx; padding: 16rpx 18rpx; background: #f7f8fa; border-radius: 16rpx;
  font-size: 25rpx; color: #4b5563; }
.fee { font-size: 42rpx; font-weight: 900; color: #e5484d; margin-top: 4rpx; }
.right-info { text-align: right; }
.action-bar { position: fixed; left: 0; right: 0; bottom: 0; display: flex; align-items: center; gap: 18rpx;
  padding: 16rpx 24rpx calc(16rpx + env(safe-area-inset-bottom)); background: #ffffff; z-index: 50;
  box-shadow: 0 -6rpx 24rpx rgba(31, 36, 48, 0.06); }
.btn-main { flex: 1; }
@media screen and (min-width: 481px) { .action-bar { max-width: 390px; margin: 0 auto; } }
</style>
