<template>
	<view class="mine-screen">
		<view class="nav">
			<text class="back" @click="back">‹</text>
			<text class="title">我的券</text>
			<text class="link" @click="goCenter">领券中心</text>
		</view>

		<view v-if="!list.length" class="empty">还没有优惠券，去领券中心抢一张吧</view>
		<view class="coupon" v-for="c in list" :key="c.id">
			<view class="amount"><text class="rmb">¥</text>{{ c.amount }}</view>
			<view class="info">
				<text class="name">{{ c.name }}<text class="scope">{{ scopeText(c) }}</text></text>
				<text class="rule">满 {{ c.minAmount }} 可用</text>
				<text class="rule">有效期至 {{ fmt(c.expireTime) }}</text>
				<text class="code">券码 {{ c.code }}</text>
			</view>
			<text class="state" :class="c.status">{{ stateText(c.status) }}</text>
		</view>
	</view>
</template>

<script>
	import { getMyCoupons } from '../../pages/api/api'
	export default {
		data() { return { list: [] } },
		onShow() { this.load() },
		methods: {
			scopeText(c) {
				const s = String((c && c.scope) || '')
				if (s === 'PLATFORM' || s === 'ALL') return '全店通用'
				return String((c && c.storeName) || '本店').replace('真香小馆·', '')
			},
			back() { uni.navigateBack({ delta: 1 }) },
			goCenter() { uni.navigateTo({ url: '/pages/coupon/index' }) },
			async load() {
				try {
					const r = await getMyCoupons()
					this.list = r.data || []
				} catch (e) { this.list = [] }
			},
			fmt(t) {
				if (Array.isArray(t)) {
					const p = (n) => String(n).padStart(2, '0')
					return `${t[0]}-${p(t[1])}-${p(t[2])} ${p(t[3] || 0)}:${p(t[4] || 0)}`
				}
				return t ? String(t).replace('T', ' ').slice(0, 16) : ''
			},
			stateText(s) { return ({ UNUSED: '未使用', USED: '已使用', EXPIRED: '已过期' })[s] || s }
		}
	}
</script>

<style lang="scss">
	.mine-screen { min-height: 100vh; background: #f6f7f9; padding-bottom: 30rpx; }
	.nav { height: 96rpx; display: flex; align-items: center; justify-content: space-between; padding: 0 30rpx; background: #fff; }
	.nav .back { font-size: 50rpx; width: 60rpx; }
	.nav .title { font-size: 34rpx; font-weight: 700; }
	.nav .link { width: 120rpx; text-align: right; font-size: 26rpx; color: #b45309; }
	.coupon { display: flex; align-items: center; background: #fff; margin: 18rpx 24rpx; border-radius: 18rpx; padding: 24rpx; }
	.amount { width: 130rpx; font-size: 52rpx; font-weight: 800; color: #dc2626; }
	.amount .rmb { font-size: 24rpx; }
	.info { flex: 1; }
	.name { font-size: 30rpx; font-weight: 700; display: block; }
	.scope { font-size: 20rpx; font-weight: 400; color: #b45309; background: #fef3c7; border-radius: 8rpx; padding: 2rpx 10rpx; margin-left: 10rpx; }
	.rule { font-size: 22rpx; color: #9ca3af; display: block; margin-top: 6rpx; }
	.code { font-size: 20rpx; color: #c4c4c4; display: block; margin-top: 8rpx; }
	.state { font-size: 24rpx; color: #9ca3af; }
	.state.UNUSED { color: #16a34a; }
	.empty { text-align: center; color: #9ca3af; font-size: 26rpx; padding: 100rpx 0; }
</style>
