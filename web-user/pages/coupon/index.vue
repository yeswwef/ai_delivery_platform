<template>
	<view class="cp-screen">
		<view class="nav">
			<text class="back" @click="back">‹</text>
			<text class="title">优惠券</text>
			<text class="mine-btn" @click="goMine">我的券</text>
		</view>

		<scroll-view class="tabs" scroll-x :show-scrollbar="false">
			<view v-for="(t, i) in tabs" :key="t.key" class="tab" :class="{ on: i === tabIndex }" @click="changeTab(i)">
				{{ t.name }}
			</view>
		</scroll-view>

		<view class="daily">
			<text>{{ activeTab.key === 'platform' ? '全平台通用券，每天 0 点限量' : activeTab.name + '专享券，每天 0 点限量' }}</text>
			<text class="count">距下一批 {{ countdown }}</text>
		</view>

		<view v-if="!currentCoupons.length" class="empty">当前栏目暂无可用优惠券</view>
		<view class="cp-card" v-for="t in currentCoupons" :key="t.id">
			<view class="amount"><text class="rmb">¥</text>{{ t.amount }}</view>
			<view class="info">
				<text class="name">{{ t.name }}<text class="scope">{{ scopeText(t) }}</text></text>
				<text class="rule">满 {{ t.minAmount }} 可用 · 领取后 {{ t.validDays }} 天有效</text>
				<text class="stock">剩余 {{ t.remain }} / {{ t.dailyLimit }}</text>
			</view>
			<button class="grab" :disabled="grabbing" @click="grab(t)">立即抢</button>
		</view>
	</view>
</template>

<script>
	import { getCouponTemplates, grabCoupon, getStoreList } from '../../pages/api/api'
	export default {
		data() {
			return {
				tabs: [],
				groups: {},
				tabIndex: 0,
				grabbing: false,
				countdown: '',
				timer: null
			}
		},
		computed: {
			activeTab() {
				return this.tabs[this.tabIndex] || { key: 'platform', name: '通用券', storeId: 1 }
			},
			currentCoupons() {
				return this.groups[this.activeTab.key] || []
			}
		},
		onShow() { this.load() },
		onHide() { this.clearTimer() },
		onUnload() { this.clearTimer() },
		methods: {
			changeTab(i) { this.tabIndex = i },
			shortName(name) {
				return String(name || '').replace('真香小馆·', '').replace('真香小馆', '') || '门店'
			},
			scopeText(t) {
				const s = String((t && t.scope) || '')
				return s === 'PLATFORM' || s === 'ALL' ? '全店通用' : '本店'
			},
			async load() {
				try {
					const storeRes = await getStoreList()
					let stores = storeRes.data || []
					if (!stores.length) {
						stores = [{ id: 1, name: '金山店' }, { id: 2, name: '台江店' }, { id: 3, name: '仓山万达店' }]
					}
					const result = await Promise.all(stores.map(s => getCouponTemplates(s.id)))
					const groups = { platform: [] }
					stores.forEach((s, i) => {
						const list = (result[i] && result[i].data) || []
						if (!groups.platform.length) {
							groups.platform = list.filter(t => ['PLATFORM', 'ALL'].includes(String(t.scope || '')))
						}
						groups['s' + s.id] = list.filter(t =>
							String(t.scope || '') === 'STORE' && Number(t.storeId) === Number(s.id))
					})
					this.groups = groups
					this.tabs = [
						{ key: 'platform', name: '通用券', storeId: 1 },
						...stores.map(s => ({ key: 's' + s.id, name: this.shortName(s.name), storeId: s.id }))
					]
					if (this.tabIndex >= this.tabs.length) this.tabIndex = 0
				} catch (e) {
					this.tabs = [{ key: 'platform', name: '通用券', storeId: 1 }]
					this.groups = {}
				}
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
					await grabCoupon(t.id, this.activeTab.storeId)
					uni.showToast({ title: '抢到了', icon: 'success' })
					setTimeout(() => this.goMine(), 500)
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '没抢到', icon: 'none' })
				} finally { this.grabbing = false }
			},
			back() { uni.navigateBack({ delta: 1 }) },
			goMine() { uni.navigateTo({ url: '/pages/coupon/mine' }) }
		}
	}
</script>

<style lang="scss">
	.cp-screen { min-height: 100vh; background: #f6f7f9; padding-bottom: 30rpx; }
	.nav { height: 96rpx; display: flex; align-items: center; justify-content: space-between; padding: 0 30rpx; background: #fff; }
	.nav .back { font-size: 50rpx; width: 60rpx; }
	.nav .title { font-size: 34rpx; font-weight: 700; }
	.nav .mine-btn { font-size: 26rpx; color: #b45309; }
	.tabs { white-space: nowrap; background: #fff; padding: 0 16rpx 10rpx; }
	.tab { display: inline-block; padding: 20rpx 22rpx 16rpx; font-size: 27rpx; color: #6b7280; }
	.tab.on { color: #111827; font-weight: 700; border-bottom: 4rpx solid #f5a623; }
	.daily { display: flex; justify-content: space-between; margin: 20rpx 24rpx; font-size: 23rpx; color: #92400e; background: #fef3c7; padding: 18rpx 22rpx; border-radius: 14rpx; }
	.daily .count { font-weight: 700; }
	.cp-card, .my-card { display: flex; align-items: center; background: #fff; margin: 18rpx 24rpx; border-radius: 18rpx; padding: 24rpx; }
	.amount { width: 130rpx; font-size: 52rpx; font-weight: 800; color: #dc2626; }
	.amount .rmb { font-size: 24rpx; }
	.info { flex: 1; }
	.name { font-size: 30rpx; font-weight: 700; display: block; }
	.scope { font-size: 20rpx; font-weight: 400; color: #b45309; background: #fef3c7; border-radius: 8rpx; padding: 2rpx 10rpx; margin-left: 10rpx; }
	.rule { font-size: 22rpx; color: #9ca3af; display: block; margin-top: 6rpx; }
	.stock { font-size: 22rpx; color: #b45309; display: block; margin-top: 6rpx; }
	.grab { width: 140rpx; height: 64rpx; line-height: 64rpx; border-radius: 32rpx; background: #f5a623; color: #1f2937; font-size: 26rpx; font-weight: 700; border: none; padding: 0; }
	.empty { text-align: center; color: #9ca3af; font-size: 26rpx; padding: 80rpx 0; }
</style>
