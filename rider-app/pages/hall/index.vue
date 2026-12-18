<template>
  <view class="rider-page">
    <view class="page-head">
      <view class="between">
        <view>
          <view class="ph-title">抢单大厅</view>
          <view class="ph-sub">当前 {{ tasks.length }} 单可抢</view>
        </view>
        <button class="btn-plain btn-sm" @click="load">刷新</button>
      </view>
    </view>

    <view class="card offline-tip" v-if="!isOnline">
      <view class="between">
        <text>当前已下线，上线后才能抢单</text>
        <button class="btn-primary btn-sm" @click="goOnline">去上线</button>
      </view>
    </view>

    <view v-if="tasks.length === 0" class="empty">暂无待抢任务，下拉刷新试试</view>
    <view v-for="t in tasks" :key="t.id" class="card task-card">
      <view class="between">
        <view class="task-tag"><text class="dot-y"></text>{{ t.storeName || ('门店 #' + t.storeId) }}</view>
        <text class="pill" :class="t.status === 'PENDING' ? 'pill-green' : 'pill-yellow'">{{ t.statusText }}</text>
      </view>
      <view class="addr pickup"><text class="mini-pin yellow">取</text><text class="addr-text">{{ t.pickupAddr }}</text></view>
      <view class="addr drop"><text class="mini-pin blue">送</text><text class="addr-text">{{ t.dropAddr }}</text></view>
      <view class="between mt">
        <view>
          <view class="fee">¥{{ money(t.deliveryFee) }}</view>
          <view class="muted small">{{ distanceText(t.distanceM) }} · 约 {{ t.etaMinutes }} 分钟</view>
        </view>
        <button class="btn-primary btn-sm" :disabled="accepting === t.id" @click="accept(t)">抢单</button>
      </view>
    </view>

    <TabBar active="hall" />
  </view>
</template>

<script>
import TabBar from '../../components/TabBar.vue'
import { riderMe, riderAvailable, riderAccept } from '../../utils/api'
import { createRiderSocket } from '../../utils/ws'

export default {
  components: { TabBar },
  data() {
    return { tasks: [], rider: {}, accepting: null, timer: null, socket: null }
  },
  computed: {
    isOnline() { return this.rider.status === 'ONLINE' }
  },
  onShow() {
    if (!uni.getStorageSync('riderToken')) { uni.reLaunch({ url: '/pages/login/index' }); return }
    this.loadAll()
    this.timer = setInterval(() => this.loadTasks(), 15000)
    this.connectSocket()
  },
  onHide() { this.clear() },
  onUnload() { this.clear() },
  onPullDownRefresh() { this.loadAll().finally(() => uni.stopPullDownRefresh()) },
  methods: {
    money(v) { return Number(v || 0).toFixed(2) },
    distanceText(m) { const n = Number(m || 0); return n >= 1000 ? (n / 1000).toFixed(1) + ' km' : n + ' m' },
    clear() {
      if (this.timer) clearInterval(this.timer)
      if (this.socket) this.socket.close()
      this.timer = null; this.socket = null
    },
    connectSocket() {
      const rid = (uni.getStorageSync('riderInfo') || {}).id
      if (!rid) return
      this.socket = createRiderSocket(rid, (msg) => {
        if (msg.type === 'NEW_TASK' || msg.type === 'TASK_CANCELLED') {
          uni.showToast({ title: msg.type === 'NEW_TASK' ? '有新任务可抢' : '任务有变动', icon: 'none' })
          this.loadTasks()
        }
      })
    },
    async loadAll() {
      try {
        const me = await riderMe()
        this.rider = me.data || {}
        uni.setStorageSync('riderInfo', this.rider)
        await this.loadTasks()
      } catch (e) {}
    },
    async loadTasks() {
      try {
        const res = await riderAvailable({ page: 1, pageSize: 20 })
        this.tasks = (res.data && res.data.records) || []
      } catch (e) {}
    },
    goOnline() { uni.reLaunch({ url: '/pages/workbench/index' }) },
    async accept(t) {
      if (!this.isOnline) return uni.showToast({ title: '请先在工作台点击上线', icon: 'none' })
      this.accepting = t.id
      try {
        const res = await riderAccept(t.id)
        uni.showToast({ title: '抢单成功', icon: 'success' })
        const id = (res.data && res.data.id) || t.id
        setTimeout(() => uni.navigateTo({ url: `/pages/task-detail/index?id=${id}` }), 400)
        this.loadTasks()
      } catch (e) {
        uni.showToast({ title: (e && e.msg) || '抢单失败', icon: 'none' })
        this.loadTasks()
      } finally {
        this.accepting = null
      }
    }
  }
}
</script>

<style scoped>
.offline-tip { margin-top: 20rpx; background: #fff9e6; border: 2rpx solid #ffe08a; font-size: 26rpx; }
.task-card { margin-top: 18rpx; }
.task-tag { font-size: 30rpx; font-weight: 800; display: flex; align-items: center; }
.dot-y { width: 12rpx; height: 12rpx; border-radius: 50%; background: #ffc200; margin-right: 10rpx; }
.addr { font-size: 26rpx; margin-top: 14rpx; color: #4b5563; display: flex; align-items: flex-start; }
.mini-pin { width: 32rpx; height: 32rpx; line-height: 32rpx; text-align: center; border-radius: 10rpx;
  font-size: 20rpx; margin-right: 10rpx; flex-shrink: 0; font-weight: 700; }
.mini-pin.yellow { background: #fff4d1; color: #8a6a00; }
.mini-pin.blue { background: #eaf2ff; color: #2563eb; }
.addr-text { line-height: 1.4; }
.fee { font-size: 40rpx; font-weight: 900; color: #e5484d; }
</style>
