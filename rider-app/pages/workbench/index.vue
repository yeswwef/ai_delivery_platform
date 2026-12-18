<template>
  <view class="rider-page">
    <view class="home-head">
      <view class="head-top">
        <view>
          <view class="brand-title">真香外卖</view>
          <view class="rider-sub">{{ rider.name || '骑手' }} · {{ rider.phone || '' }}</view>
        </view>
        <view class="online-btn" :class="{ online: isOnline }" @click="toggleOnline">
          <text class="dot"></text>{{ isOnline ? '在线' : '离线' }}
        </view>
      </view>
    </view>

    <view class="card wb-card">
      <view class="between">
        <view>
          <view class="muted small">上班状态</view>
          <view class="status-text" :class="{ off: !isOnline }">{{ isOnline ? '接单中' : '已下线' }}</view>
        </view>
        <button class="btn-plain btn-sm" @click="toggleOnline">{{ isOnline ? '下线' : '上线' }}</button>
      </view>
      <view class="divider"></view>
      <view class="row stat-row">
        <view class="stat">
          <view class="muted small">今日收入</view>
          <view class="stat-num">¥{{ money(summary.todayIncome || 0) }}</view>
        </view>
        <view class="stat right">
          <view class="muted small">今日完成</view>
          <view class="stat-num">{{ summary.deliveredCount || 0 }}<text class="unit">单</text></view>
        </view>
      </view>
      <view class="muted small mt">进行中 {{ rider.activeTasks || 0 }} 单 · 接单上限 {{ rider.maxConcurrent || 3 }} 单</view>
    </view>

    <view class="card current-card" v-if="activeTask">
      <view class="between">
        <view class="card-title">进行中任务</view>
        <text class="pill" :class="statusPill(activeTask.status)">{{ activeTask.statusText }}</text>
      </view>
      <view class="addr-line"><text class="pin-tag yellow">取</text><text class="addr-text">{{ activeTask.storeName || activeTask.pickupAddr }}</text></view>
      <view class="addr-line"><text class="pin-tag blue">送</text><text class="addr-text">{{ activeTask.dropAddr }}</text></view>
      <view class="between mt">
        <view class="muted small">订单 {{ activeTask.orderNumber }} · 预计 {{ activeTask.etaMinutes }} 分钟送达</view>
        <button class="btn-primary btn-sm" @click="goDetail(activeTask.id)">查看详情</button>
      </view>
    </view>

    <view class="card quick-card">
      <view class="card-title">快捷入口</view>
      <view class="quick-grid">
        <view class="quick" @click="go('/pages/hall/index')">
          <image class="q-ico" src="/static/home/3d/rocket.png" mode="aspectFit" /><text>抢单大厅</text>
        </view>
        <view class="quick" @click="go('/pages/my-tasks/index')">
          <image class="q-ico" src="/static/home/3d/notebook.png" mode="aspectFit" /><text>我的任务</text>
        </view>
        <view class="quick" @click="go('/pages/exception/index')">
          <image class="q-ico" src="/static/home/3d/chat-bubble.png" mode="aspectFit" /><text>异常上报</text>
        </view>
        <view class="quick" @click="go('/pages/income/index')">
          <image class="q-ico" src="/static/home/3d/wallet.png" mode="aspectFit" /><text>收入明细</text>
        </view>
      </view>
    </view>

    <view class="promo" @click="go('/pages/hall/index')">
      <image class="promo-ico" src="/static/home/3d/rocket.png" mode="aspectFit" />
      <view class="flex1">
        <view class="promo-title">附近有新任务</view>
        <view class="promo-sub">{{ availableTotal > 0 ? `当前可抢 ${availableTotal} 单` : '暂无可抢任务' }}</view>
      </view>
      <view class="promo-btn">去抢单 →</view>
    </view>

    <TabBar active="workbench" />
  </view>
</template>

<script>
import TabBar from '../../components/TabBar.vue'
import { riderMe, riderOnline, riderOffline, riderMyTasks, riderAvailable, riderIncomeSummary, riderLocationReport } from '../../utils/api'
import { createRiderSocket } from '../../utils/ws'

export default {
  components: { TabBar },
  data() {
    return {
      rider: {},
      summary: {},
      activeTask: null,
      availableTotal: 0,
      timer: null,
      socket: null,
      locationTimer: null
    }
  },
  computed: {
    isOnline() { return this.rider.status === 'ONLINE' }
  },
  onShow() {
    if (!uni.getStorageSync('riderToken')) {
      uni.reLaunch({ url: '/pages/login/index' })
      return
    }
    this.loadAll()
    this.timer = setInterval(() => this.refreshCounts(), 15000)
    this.connectSocket()
    this.reportLocation()
    this.locationTimer = setInterval(() => this.reportLocation(), 60000)
  },
  onHide() {
    this.clearTimers()
  },
  onUnload() {
    this.clearTimers()
  },
  onPullDownRefresh() {
    this.loadAll().finally(() => uni.stopPullDownRefresh())
  },
  methods: {
    money(v) { return Number(v || 0).toFixed(2) },
    clearTimers() {
      if (this.timer) clearInterval(this.timer)
      if (this.locationTimer) clearInterval(this.locationTimer)
      this.timer = null
      this.locationTimer = null
      if (this.socket) this.socket.close()
      this.socket = null
    },
    connectSocket() {
      if (this.socket) this.socket.close()
      const riderId = this.rider.id || (uni.getStorageSync('riderInfo') || {}).id
      if (!riderId) return
      this.socket = createRiderSocket(riderId, (msg) => {
        if (msg.type === 'NEW_TASK') {
          uni.showToast({ title: '附近有新任务', icon: 'none' })
          this.refreshCounts()
        } else if (msg.type === 'ORDER_URGE') {
          uni.showToast({ title: msg.content || '订单催单提醒', icon: 'none', duration: 3000 })
        } else if (msg.type === 'TASK_CANCELLED') {
          const comp = Number(msg.compensation || 0)
          uni.showToast({
            title: comp > 0 ? `订单已取消，补偿 ¥${comp.toFixed(2)} 已入账` : '订单已取消',
            icon: 'none', duration: 3000
          })
          this.loadAll()
        }
      })
    },
    async loadAll() {
      try {
        const meRes = await riderMe()
        this.rider = meRes.data || {}
        uni.setStorageSync('riderInfo', this.rider)
        const [sumRes, mineRes, availRes] = await Promise.all([
          riderIncomeSummary(1),
          riderMyTasks(),
          riderAvailable({ page: 1, pageSize: 1 })
        ])
        this.summary = sumRes.data || {}
        const mine = mineRes.data || []
        this.activeTask = mine.find(t => ['ACCEPTED', 'ARRIVED_STORE', 'DELIVERING'].includes(t.status)) || null
        this.availableTotal = (availRes.data && availRes.data.total) || 0
      } catch (e) {
        uni.showToast({ title: (e && e.msg) || '加载失败', icon: 'none' })
      }
    },
    async refreshCounts() {
      try {
        const [mineRes, availRes] = await Promise.all([riderMyTasks(), riderAvailable({ page: 1, pageSize: 1 })])
        const mine = mineRes.data || []
        this.activeTask = mine.find(t => ['ACCEPTED', 'ARRIVED_STORE', 'DELIVERING'].includes(t.status)) || null
        this.availableTotal = (availRes.data && availRes.data.total) || 0
      } catch (e) {}
    },
    async toggleOnline() {
      try {
        const res = this.isOnline ? await riderOffline() : await riderOnline()
        this.rider = { ...this.rider, ...(res.data || {}), status: this.isOnline ? 'OFFLINE' : 'ONLINE' }
        uni.setStorageSync('riderInfo', this.rider)
        uni.showToast({ title: this.isOnline ? '已上线，开始接单' : '已下线', icon: 'none' })
        this.loadAll()
      } catch (e) {
        uni.showToast({ title: (e && e.msg) || '操作失败', icon: 'none' })
      }
    },
    reportLocation() {
      uni.getLocation({
        type: 'gcj02',
        success: async (pos) => {
          try { await riderLocationReport({ lat: pos.latitude, lng: pos.longitude }) } catch (e) {}
        },
        fail: () => {}
      })
    },
    statusPill(status) {
      if (status === 'DELIVERING') return 'pill-green'
      if (status === 'CANCELLED') return 'pill-gray'
      return 'pill-yellow'
    },
    goDetail(id) { uni.navigateTo({ url: `/pages/task-detail/index?id=${id}` }) },
    go(url) { uni.reLaunch({ url }) }
  }
}
</script>

<style scoped>
.home-head { background: linear-gradient(180deg, #ffd84d 0%, #ffc200 100%); padding: 30rpx 28rpx 72rpx;
  border-radius: 0 0 32rpx 32rpx; }
.head-top { display: flex; justify-content: space-between; align-items: center; }
.brand-title { font-size: 42rpx; font-weight: 900; color: #1f2430; letter-spacing: 1rpx; }
.rider-sub { font-size: 23rpx; color: #5b4b00; margin-top: 8rpx; }
.online-btn { display: flex; align-items: center; padding: 12rpx 26rpx; border-radius: 999rpx;
  background: #1f2430; color: #ffffff; font-size: 25rpx; font-weight: 600; }
.online-btn .dot { width: 14rpx; height: 14rpx; border-radius: 50%; background: #9aa1ad; margin-right: 10rpx; }
.online-btn.online .dot { background: #3ddc97; }
.wb-card { margin-top: -42rpx; }
.status-text { font-size: 42rpx; font-weight: 800; color: #18a058; margin-top: 6rpx; }
.status-text.off { color: #8b93a1; }
.stat-row { justify-content: space-between; }
.stat-num { font-size: 46rpx; font-weight: 900; margin-top: 4rpx; }
.stat.right { text-align: right; }
.unit { font-size: 24rpx; font-weight: 500; color: #6b7280; margin-left: 6rpx; }
.current-card { border: 2rpx solid rgba(255, 194, 0, 0.55); }
.addr-line { display: flex; align-items: flex-start; margin-top: 16rpx; }
.pin-tag { width: 34rpx; height: 34rpx; line-height: 34rpx; border-radius: 10rpx; text-align: center;
  font-size: 20rpx; margin-right: 12rpx; flex-shrink: 0; font-weight: 700; }
.pin-tag.yellow { background: #fff4d1; color: #8a6a00; }
.pin-tag.blue { background: #eaf2ff; color: #2563eb; }
.addr-text { font-size: 27rpx; color: #1f2430; line-height: 1.4; }
.quick-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10rpx; margin-top: 22rpx; }
.quick { background: #f8f9fb; border-radius: 22rpx; padding: 20rpx 0 16rpx; text-align: center;
  font-size: 23rpx; font-weight: 600; display: flex; flex-direction: column; align-items: center;
  gap: 10rpx; color: #1f2430; }
.q-ico { width: 84rpx; height: 84rpx; }
.promo { margin: 0 24rpx 24rpx; background: linear-gradient(135deg, #fff7df, #ffeab0); border-radius: 24rpx;
  padding: 24rpx; display: flex; align-items: center; gap: 16rpx; }
.promo-ico { width: 76rpx; height: 76rpx; }
.promo-title { font-size: 30rpx; font-weight: 800; color: #1f2430; }
.promo-sub { font-size: 23rpx; color: #7a5a00; margin-top: 6rpx; }
.promo-btn { background: #1f2430; color: #ffc200; font-size: 24rpx; font-weight: 700;
  padding: 14rpx 26rpx; border-radius: 999rpx; white-space: nowrap; }
</style>
