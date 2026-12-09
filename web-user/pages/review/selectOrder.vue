<template>
	<view class="page">
		<view class="nav">
			<text class="back" @click="goBack">‹</text>
			<text class="title">选择要评价的订单</text>
		</view>

		<view class="tip">只显示已完成且未评价的订单</view>

		<view class="order" v-for="o in orders" :key="o.id" @click="goReview(o.id)">
			<view class="row">
				<text class="no">{{ o.number }}</text>
				<text class="amount">¥{{ Number(o.amount || 0).toFixed(2) }}</text>
			</view>
			<view class="row sub">
				<text>{{ formatTime(o.orderTime) }}</text>
				<text>已完成 · 点击评价</text>
			</view>
			<view class="go">去评价 ›</view>
		</view>

		<view class="empty" v-if="!loading && !orders.length">暂无待评价订单</view>
	</view>
</template>

<script>
	import { baseUrl } from '@/utils/env.js'

	export default {
		data() {
			return {
				orders: [],
				loading: false
			}
		},
		onShow() {
			this.load()
		},
		methods: {
			load() {
				this.loading = true
				const token = uni.getStorageSync('token') || ''
				uni.request({
					url: baseUrl + '/user/review/pending-orders',
					header: { authentication: token },
					success: res => {
						if (res.data && res.data.code === 1) {
							this.orders = res.data.data || []
						}
					},
					complete: () => { this.loading = false }
				})
			},
			goBack() {
				uni.navigateBack()
			},
			goReview(id) {
				uni.navigateTo({ url: '/pages/review/index?orderId=' + id })
			},
			formatTime(t) {
				if (!t) return ''
				if (Array.isArray(t)) {
					const [y, m, d, hh, mm] = t
					return `${y}-${String(m).padStart(2,'0')}-${String(d).padStart(2,'0')} ${String(hh||0).padStart(2,'0')}:${String(mm||0).padStart(2,'0')}`
				}
				return String(t).replace('T', ' ').slice(0, 16)
			}
		}
	}
</script>

<style lang="scss" scoped>
	.page { min-height: 100vh; background: #f6f6f6; }
	.nav { height: 96rpx; display: flex; align-items: center; justify-content: center; position: relative; background: #fff; }
	.back { position: absolute; left: 24rpx; font-size: 52rpx; color: #333; }
	.title { font-size: 32rpx; font-weight: 700; }
	.tip { padding: 24rpx 28rpx 8rpx; color: #999; font-size: 24rpx; }
	.order { margin: 18rpx 24rpx; padding: 24rpx; background: #fff; border-radius: 18rpx; }
	.row { display: flex; align-items: center; justify-content: space-between; }
	.no { font-size: 28rpx; color: #333; font-weight: 600; }
	.amount { font-size: 30rpx; color: #e54d42; font-weight: 700; }
	.sub { margin-top: 12rpx; color: #999; font-size: 23rpx; }
	.go { margin-top: 20rpx; text-align: right; color: #f5a623; font-size: 25rpx; }
	.empty { padding: 120rpx 0; text-align: center; color: #999; font-size: 26rpx; }
</style>
