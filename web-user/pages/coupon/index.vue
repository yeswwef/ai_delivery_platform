<template>
	<view class="cp-screen">
		<view class="nav">
			<text class="back" @click="back">‹</text>
			<text class="title">优惠券</text>
			<text class="mine-btn" @click="goMine">我的券</text>
		</view>

		<view class="daily">
			<text>每天 0 点限量 50 张</text>
			<text class="count">距下一批 {{ countdown }}</text>
		</view>
		<view class="cp-card" v-for="t in templates" :key="t.id">
			<view class="amount"><text class="rmb">¥</text>{{ t.amount }}</view>
			<view class="info">
				<text class="name">{{ t.name }}</text>
				<text class="rule">满 {{ t.minAmount }} 可用 · 领取后 {{ t.validDays }} 天有效</text>
				<text class="stock">剩余 {{ t.remain }} / {{ t.dailyLimit }}</text>
			</view>
			<button class="grab" :disabled="grabbing" @click="grab(t)">立即抢</button>
		</view>
	</view>
</template>

<script>
	import { getCouponTemplates, grabCoupon } from '../../pages/api/api'
	export default {
		data() {
			return { templates: [], grabbing: false, countdown: '', timer: null }
		},
		onShow() { this.load() },
		onHide() { this.clearTimer() },
		onUnload() { this.clearTimer() },
		methods: {
			back() { uni.navigateBack({ delta: 1 }) },
			goMine() { uni.navigateTo({ url: '/pages/coupon/mine' }) },
			async load() {
				try {
					const r = await getCouponTemplates()
					this.templates = r.data || []
				} catch (e) {}
				this.startCountdown()
			},
			startCountdown() {
				this.clearTimer()
				const tick = () => {
					const now = new Date()
					const next = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1, 0, 0, 0)
					let s = Math.max(0, Math.floor((next - now) / 1000))
					const h = String(Math.floor(s / 3600)).padStart(2, '0')
					const m = String(Math.floor((s % 3600) / 60)).padStart(2, '0')
					const ss = String(s % 60).padStart(2, '0')
					this.countdown = `${h}:${m}:${ss}`
				}
				tick()
				this.timer = setInterval(tick, 1000)
			},
			clearTimer() { if (this.timer) { clearInterval(this.timer); this.timer = null } },
			async grab(t) {
				if (this.grabbing) return
				this.grabbing = true
				try {
					await grabCoupon(t.id)
					uni.showToast({ title: '抢到了', icon: 'success' })
					setTimeout(() => this.goMine(), 500)
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '没抢到', icon: 'none' })
				} finally { this.grabbing = false }
			}
		}
	}
</script>

<style lang="scss">
	.cp-screen { min-height: 100vh; background: #f6f7f9; padding-bottom: 30rpx; }
	.nav { height: 96rpx; display: flex; align-items: center; justify-content: space-between; padding: 0 30rpx; background: #fff; }
	.nav .back { font-size: 50rpx; width: 60rpx; }
	.nav .title { font-size: 34rpx; font-weight: 700; }
	.nav .mine-btn { font-size: 26rpx; color: #b45309; }
	.tabs { display: flex; background: #fff; margin-bottom: 18rpx; }
	.tab { flex: 1; text-align: center; padding: 24rpx; font-size: 28rpx; color: #6b7280; }
	.tab.on { color: #111827; font-weight: 700; border-bottom: 4rpx solid #f5a623; }
	.daily { display: flex; justify-content: space-between; margin: 20rpx 24rpx; font-size: 24rpx; color: #92400e; background: #fef3c7; padding: 18rpx 22rpx; border-radius: 14rpx; }
	.daily .count { font-weight: 700; }
	.cp-card, .my-card { display: flex; align-items: center; background: #fff; margin: 18rpx 24rpx; border-radius: 18rpx; padding: 24rpx; }
	.amount { width: 130rpx; font-size: 52rpx; font-weight: 800; color: #dc2626; }
	.amount .rmb { font-size: 24rpx; }
	.info { flex: 1; }
	.name { font-size: 30rpx; font-weight: 700; display: block; }
	.rule { font-size: 22rpx; color: #9ca3af; display: block; margin-top: 6rpx; }
	.stock { font-size: 22rpx; color: #b45309; display: block; margin-top: 6rpx; }
	.grab { width: 140rpx; height: 64rpx; line-height: 64rpx; border-radius: 32rpx; background: #f5a623; color: #1f2937; font-size: 26rpx; font-weight: 700; border: none; padding: 0; }
	.state { font-size: 24rpx; color: #9ca3af; }
	.state.UNUSED { color: #16a34a; }
	.state.EXPIRED { color: #9ca3af; }
	.empty { text-align: center; color: #9ca3af; font-size: 26rpx; padding: 80rpx 0; }
</style>
