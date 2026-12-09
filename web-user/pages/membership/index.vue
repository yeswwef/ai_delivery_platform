<template>
	<view class="mem-screen">
		<view class="nav">
			<text class="back" @click="back">‹</text>
			<text class="title">会员中心</text>
			<text class="placeholder"></text>
		</view>
		<view class="hero">
			<text class="hero-title">{{ mine ? levelName(mine.level) : '还不是会员' }}</text>
			<text class="hero-sub" v-if="mine">有效期至 {{ fmt(mine.endTime) }}</text>
			<text class="hero-sub" v-else>开通会员，享受每日优惠券与专属权益</text>
		</view>
		<view class="cards">
			<view v-for="p in plans" :key="p.level" class="card" :class="{ hot: p.level === 'GOLD' }">
				<view class="card-top">
					<text class="card-name">{{ p.name }}</text>
					<text class="badge" v-if="p.level === 'GOLD'">推荐</text>
				</view>
				<view class="price"><text class="rmb">¥</text>{{ p.price }}<text class="days">/{{ p.days }}天</text></view>
				<text class="benefit">{{ p.benefit }}</text>
				<button class="buy" :disabled="buying" @click="buy(p)">{{ mine && mine.level === p.level ? '续费' : '立即开通' }}</button>
			</view>
		</view>
		<view class="tips">演示环境为模拟支付：点击开通直接写入会员记录，不扣真实金额。</view>
	</view>
</template>

<script>
	import { getMembershipPlans, getMyMembership, buyMembership } from '../../pages/api/api'
	export default {
		data() {
			return { plans: [], mine: null, buying: false }
		},
		onShow() { this.load() },
		methods: {
			back() { uni.navigateBack({ delta: 1 }) },
			async load() {
				try {
					const [a, b] = await Promise.all([getMembershipPlans(), getMyMembership()])
					this.plans = a.data || []
					this.mine = b.data || null
				} catch (e) {}
			},
			levelName(v) {
				return ({ BRONZE: '青铜会员', SILVER: '白银会员', GOLD: '黄金会员', SUPREME: '至尊会员' })[v] || v
			},
			fmt(t) {
				if (Array.isArray(t)) return `${t[0]}-${String(t[1]).padStart(2, '0')}-${String(t[2]).padStart(2, '0')}`
				return t ? String(t).replace('T', ' ').slice(0, 10) : ''
			},
			buy(p) {
				if (this.buying) return
				uni.showModal({
					title: '开通' + p.name,
					content: '模拟支付 ¥' + p.price + '，有效期 ' + p.days + ' 天',
					success: async (r) => {
						if (!r.confirm) return
						this.buying = true
						try {
							await buyMembership(p.level)
							uni.showToast({ title: '开通成功', icon: 'success' })
							this.load()
						} catch (e) {
							uni.showToast({ title: (e && e.msg) || '开通失败', icon: 'none' })
						} finally { this.buying = false }
					}
				})
			}
		}
	}
</script>

<style lang="scss">
	.mem-screen { min-height: 100vh; background: #f6f7f9; padding-bottom: 40rpx; }
	.nav { height: 96rpx; display: flex; align-items: center; justify-content: space-between; padding: 0 30rpx; background: #fff; }
	.nav .back { font-size: 50rpx; width: 60rpx; }
	.nav .title { font-size: 34rpx; font-weight: 700; }
	.nav .placeholder { width: 60rpx; }
	.hero { margin: 24rpx; padding: 38rpx 34rpx; border-radius: 24rpx; background: linear-gradient(135deg,#1f2937,#374151); color: #fff; }
	.hero-title { font-size: 42rpx; font-weight: 800; display: block; }
	.hero-sub { font-size: 24rpx; color: #fcd34d; margin-top: 12rpx; display: block; }
	.cards { padding: 0 24rpx; }
	.card { background: #fff; border-radius: 20rpx; padding: 28rpx; margin-bottom: 20rpx; border: 2rpx solid transparent; }
	.card.hot { border-color: #f5a623; box-shadow: 0 8rpx 24rpx rgba(245,166,35,.18); }
	.card-top { display: flex; justify-content: space-between; align-items: center; }
	.card-name { font-size: 32rpx; font-weight: 700; }
	.badge { font-size: 20rpx; color: #92400e; background: #fef3c7; padding: 4rpx 12rpx; border-radius: 20rpx; }
	.price { margin: 16rpx 0 8rpx; font-size: 48rpx; color: #b45309; font-weight: 800; }
	.price .rmb { font-size: 24rpx; }
	.price .days { font-size: 22rpx; color: #9ca3af; font-weight: 400; margin-left: 6rpx; }
	.benefit { font-size: 24rpx; color: #6b7280; display: block; margin-bottom: 18rpx; }
	.buy { background: #f5a623; color: #1f2937; border-radius: 40rpx; font-size: 28rpx; font-weight: 700; border: none; }
	.tips { text-align: center; font-size: 22rpx; color: #9ca3af; padding: 20rpx 40rpx; }
</style>
