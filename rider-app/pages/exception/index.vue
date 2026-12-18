<template>
  <view class="rider-page no-tab">
    <view class="nav-head">
      <view class="nav-back" @click="back">‹</view>
      <view class="nav-title">异常上报</view>
      <view class="nav-sub" v-if="orderNumber">订单 {{ orderNumber }}</view>
    </view>

    <view class="card" v-if="taskId">
      <view class="card-title">选择异常类型</view>
      <view class="type-grid">
        <view v-for="t in types" :key="t.code" class="type-item"
              :class="{ on: form.type === t.code }" @click="form.type = t.code">{{ t.label }}</view>
      </view>
      <view class="card-title sub-title">补充说明</view>
      <textarea class="remark" v-model="form.remark" maxlength="200" placeholder="例如：商家告知还需 10 分钟出餐，请协助处理。" />
      <view class="tip">提交后将通知平台调度处理，不会自动取消订单；如顾客拒收请备注说明情况。</view>
      <button class="btn-primary submit" :loading="loading" @click="submit">提交异常</button>
    </view>

    <view class="card">
      <view class="between">
        <view class="card-title">我的异常记录</view>
        <button class="btn-plain btn-sm" @click="loadList">刷新</button>
      </view>
      <view v-if="history.length === 0" class="empty small">暂无异常记录</view>
      <view v-for="h in history" :key="h.id" class="hist">
        <view class="between">
          <text class="small strong">{{ typeLabel(h.type) }}</text>
          <text class="pill" :class="h.status === 'OPEN' ? 'pill-yellow' : 'pill-green'">{{ h.status === 'OPEN' ? '待处理' : h.status }}</text>
        </view>
        <view class="muted small hist-line" v-if="h.remark">说明：{{ h.remark }}</view>
        <view class="muted small hist-line">任务 #{{ h.taskId }} · {{ h.createdAt || '' }}</view>
      </view>
    </view>
  </view>
</template>

<script>
import { riderException, riderExceptionList } from '../../utils/api'

const TYPES = [
  { code: 'OUT_OF_STOCK', label: '缺货' },
  { code: 'STORE_CLOSED', label: '门店关闭' },
  { code: 'CUSTOMER_UNREACHABLE', label: '联系不上顾客' },
  { code: 'WRONG_ADDRESS', label: '地址异常' },
  { code: 'CUSTOMER_REFUSED', label: '顾客拒收' },
  { code: 'VEHICLE_BREAKDOWN', label: '车辆故障' },
  { code: 'OTHER', label: '其他' }
]

export default {
  data() {
    return {
      taskId: null,
      orderNumber: '',
      types: TYPES,
      form: { type: 'STORE_CLOSED', remark: '' },
      loading: false,
      history: []
    }
  },
  onLoad(query) {
    this.taskId = query.taskId || null
    this.orderNumber = query.orderNumber || ''
    this.loadList()
  },
  methods: {
    typeLabel(code) {
      const t = TYPES.find(x => x.code === code)
      return t ? t.label : code
    },
    async loadList() {
      try {
        const res = await riderExceptionList()
        this.history = (res.data || []).slice().reverse()
      } catch (e) {}
    },
    back() {
      const pages = getCurrentPages()
      if (pages.length > 1) uni.navigateBack()
      else uni.reLaunch({ url: '/pages/workbench/index' })
    },
    async submit() {
      if (!this.form.type) return uni.showToast({ title: '请选择异常类型', icon: 'none' })
      this.loading = true
      try {
        await riderException(this.taskId, { type: this.form.type, remark: (this.form.remark || '').trim() })
        uni.showToast({ title: '已提交异常', icon: 'success' })
        this.form.remark = ''
        await this.loadList()
        setTimeout(() => this.back(), 700)
      } catch (e) {
        uni.showToast({ title: (e && e.msg) || '提交失败', icon: 'none' })
      } finally {
        this.loading = false
      }
    }
  }
}
</script>

<style scoped>
.card { margin-top: 20rpx; }
.type-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 16rpx; margin-top: 20rpx; }
.type-item { background: #f6f7f9; border: 2rpx solid #f6f7f9; border-radius: 18rpx; padding: 22rpx 10rpx;
  text-align: center; font-size: 26rpx; color: #4b5563; }
.type-item.on { background: #fff4d1; border-color: #ffc200; color: #1f2430; font-weight: 700; }
.remark { width: 100%; min-height: 150rpx; background: #f6f7f9; border-radius: 18rpx; padding: 20rpx;
  font-size: 26rpx; margin-top: 16rpx; box-sizing: border-box; }
.tip { margin-top: 18rpx; background: #fff9e6; border-radius: 16rpx; padding: 16rpx 20rpx;
  color: #8a6a00; font-size: 22rpx; line-height: 1.5; }
.submit { margin-top: 26rpx; width: 100%; }
.hist { border-top: 1rpx solid #f0f1f4; padding: 20rpx 0; font-size: 24rpx; }
.hist:first-of-type { border-top: none; }
.hist-line { margin-top: 6rpx; }
.strong { font-weight: 700; font-size: 26rpx; }
</style>
