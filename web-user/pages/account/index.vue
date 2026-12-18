<template>
	<view class="account-screen">
		<view class="acc-hero">
			<view class="acc-top">
				<text class="acc-title">我的</text>
				<text class="acc-setting" @click="goSettings">设置</text>
			</view>
			<view class="acc-user">
				<image v-if="avatarUrl" class="acc-avatar" :src="avatarUrl" mode="aspectFill"></image>
				<view v-else class="acc-avatar">{{ initial }}</view>
				<view class="acc-info">
					<view class="acc-name">{{ user.nickName || user.username || '真香用户' }}</view>
					<view class="acc-phone">{{ user.phone || '未绑定手机号' }}</view>
					<view class="acc-id">账号：{{ user.username || '-' }} · ID {{ userId || '-' }}</view>
				</view>
			</view>
		</view>

		<view class="member-card" @click="goMembership">
			<view>
				<view class="member-title">真香会员</view>
				<view class="member-sub">下单攒积分 · 每周会员券</view>
			</view>
			<view class="member-btn">查看权益</view>
		</view>

		<view class="acc-stats">
			<view class="stat" @click="goOrders()">
				<text class="stat-num">{{ orderCount }}</text>
				<text class="stat-label">我的订单</text>
			</view>
			<view class="stat" @click="goVouchers">
				<text class="stat-num">{{ voucherCount }}</text>
				<text class="stat-label">优惠券</text>
			</view>
			<view class="stat" @click="goGroup">
				<text class="stat-num">{{ groupCount }}</text>
				<text class="stat-label">团购订单</text>
			</view>
		</view>

		<view class="acc-card">
			<view class="acc-card-head">
				<text class="acc-card-title">我的订单</text>
				<text class="acc-card-more" @click="goOrders()">全部订单 ›</text>
			</view>
			<view class="order-row">
				<view class="order-item" @click="goOrders('all')"><image class="oi-img" src="/static/home/3d/notebook.png" mode="aspectFit" /><text>全部</text></view>
				<view class="order-item" @click="goOrders('unpaid')"><image class="oi-img" src="/static/home/3d/card.png" mode="aspectFit" /><text>待付款</text></view>
				<view class="order-item" @click="goOrders('received')"><image class="oi-img" src="/static/home/3d/rocket.png" mode="aspectFit" /><text>待收货</text></view>
				<view class="order-item" @click="goOrders('comment')"><image class="oi-img" src="/static/home/3d/star.png" mode="aspectFit" /><text>待评价</text></view>
				<view class="order-item" @click="goOrders('refund')"><image class="oi-img" src="/static/home/3d/file.png" mode="aspectFit" /><text>退款/售后</text></view>
			</view>
		</view>

		<view class="acc-card">
			<view class="acc-card-head"><text class="acc-card-title">常用功能</text></view>
			<view class="grid">
				<view class="grid-item" @click="goVouchers"><image class="gi-img" src="/static/home/3d/card.png" mode="aspectFit" /><text>优惠券</text></view>
				<view class="grid-item" @click="goGroup"><image class="gi-img" src="/static/home/3d/gift.png" mode="aspectFit" /><text>团购记录</text></view>
				<view class="grid-item" @click="soon('购买记录')"><image class="gi-img" src="/static/home/3d/file.png" mode="aspectFit" /><text>购买记录</text></view>
				<view class="grid-item" @click="goBrowse"><image class="gi-img" src="/static/home/3d/clock.png" mode="aspectFit" /><text>浏览记录</text></view>
				<view class="grid-item" @click="goAddress"><image class="gi-img" src="/static/home/3d/map-pin.png" mode="aspectFit" /><text>收货地址</text></view>
				<view class="grid-item" @click="goAgent"><image class="gi-img" src="/static/home/3d/target.png" mode="aspectFit" /><text>任务管家</text></view>
				<view class="grid-item" @click="soon('我的钱包')"><image class="gi-img" src="/static/home/3d/wallet.png" mode="aspectFit" /><text>我的钱包</text></view>
				<view class="grid-item" @click="goAI"><image class="gi-img" src="/static/home/3d/headphone.png" mode="aspectFit" /><text>客服</text></view>
			</view>
		</view>

		<view class="acc-card">
			<view class="acc-menu" @click="goSettings"><image class="menu-img" src="/static/home/3d/setting.png" mode="aspectFit" /><text class="menu-text">设置</text><text class="menu-arrow">›</text></view>
			<view class="acc-menu" @click="soon('关于真香外卖')"><image class="menu-img" src="/static/home/3d/file.png" mode="aspectFit" /><text class="menu-text">关于真香外卖</text><text class="menu-arrow">›</text></view>
			<view class="acc-menu" @click="logout"><image class="menu-img" src="/static/home/3d/lock.png" mode="aspectFit" /><text class="menu-text danger">退出登录</text><text class="menu-arrow">›</text></view>
		</view>

		<view class="acc-note">订单、优惠券、团购券和 AI 对话均按账号保存。</view>
		<TabBar active="my" />
	</view>
</template>

<script>
	import TabBar from '../../components/TabBar.vue'
	import { getOrderPage, myVouchers, getGroupOrderCount, userGetProfile } from '../api/api'
	import { fileBaseUrl } from '../../utils/env'

	export default {
		components: { TabBar },
		data() {
			return {
				user: {},
				userId: null,
				orderCount: 0,
				voucherCount: 0,
				groupCount: 0
			}
		},
		computed: {
			avatarUrl() {
				const a = this.user.avatar || ''
				return a ? (/^https?:\/\//.test(a) ? a : (fileBaseUrl + a)) : ''
			},
			initial() {
				const name = this.user.nickName || this.user.username || '真香'
				return name.slice(0, 1)
			}
		},
		onShow() {
			if (!this.$store.state.token) {
				uni.reLaunch({ url: '/pages/login/index' })
				return
			}
			this.user = this.$store.state.baseUserInfo || {}
			this.userId = this.$store.state.userId || this.user.id
			this.loadProfile()
			this.loadStats()
		},
		methods: {
			async loadProfile() {
				try {
					const res = await userGetProfile()
					if (res && res.data) {
						this.user = res.data
						this.userId = res.data.id || this.userId
						this.$store.commit('setBaseUserInfo', res.data)
					}
				} catch (e) { /* 保留本地登录态，不阻塞页面 */ }
			},
			async loadStats() {
				try {
					const res = await getOrderPage({ page: 1, pageSize: 1 })
					this.orderCount = Number((res && res.data && res.data.total) || 0)
				} catch (e) { this.orderCount = 0 }
				try {
					const res = await myVouchers()
					this.voucherCount = ((res && res.data) || []).length
				} catch (e) { this.voucherCount = 0 }
				try {
					const res = await getGroupOrderCount()
					this.groupCount = Number((res && res.data) || 0)
				} catch (e) { this.groupCount = 0 }
			},
			goOrders(status) {
				if (status === 'comment') {
					uni.navigateTo({ url: '/pages/review/index' })
					return
				}
				const suffix = status && status !== 'all' ? ('?status=' + status) : ''
				uni.navigateTo({ url: '/pages/historyOrder/historyOrder' + suffix })
			},
			goVouchers() {
				uni.navigateTo({ url: '/pages/coupon/index' })
			},
			goGroup() {
				uni.navigateTo({ url: '/pages/group/index' })
			},
			goMembership() {
				uni.navigateTo({ url: '/pages/membership/index' })
			},
			goBrowse() {
				uni.navigateTo({ url: '/pages/browse/index' })
			},
			goAI() {
				uni.navigateTo({ url: '/pages/ai/index' })
			},
			goAddress() {
				this.$store.commit('setAddressBackUrl', '/pages/account/index')
				uni.navigateTo({ url: '/pages/address/address' })
			},
			goAgent() {
				uni.navigateTo({ url: '/pages/agent/index' })
			},
			goSettings() {
				uni.navigateTo({ url: '/pages/settings/index' })
			},
			soon(name) {
				uni.showToast({ title: name + ' 待开发', icon: 'none' })
			},
			logout() {
				uni.showModal({
					title: '退出登录',
					content: '退出后订单、优惠券和 AI 对话仍保存在当前账号。',
					success: (r) => {
						if (!r.confirm) return
						this.$store.commit('setToken', '')
						this.$store.commit('setBaseUserInfo', {})
						this.$store.commit('setUserId', null)
						uni.reLaunch({ url: '/pages/login/index' })
					}
				})
			}
		}
	}
</script>

<style lang="scss">
	.account-screen { min-height: 100vh; background: #f5f6f8; padding-bottom: 120rpx; }
	.acc-hero { background: linear-gradient(135deg, #ffd54a 0%, #ffc200 100%); padding: 48rpx 32rpx 46rpx; border-radius: 0 0 36rpx 36rpx; }
	.acc-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 24rpx; }
	.acc-title { font-size: 38rpx; font-weight: 800; color: #1f2937; }
	.acc-setting { font-size: 22rpx; color: #6b5a20; }
	.acc-user { display: flex; align-items: center; }
	.acc-avatar { width: 112rpx; height: 112rpx; border-radius: 50%; background: #1f2937; color: #ffc200; font-size: 46rpx; font-weight: 800; display: flex; align-items: center; justify-content: center; margin-right: 22rpx; }
	.acc-info { flex: 1; }
	.acc-name { font-size: 34rpx; font-weight: 700; color: #1f2937; }
	.acc-phone { font-size: 22rpx; color: #6b5a20; margin-top: 6rpx; }
	.acc-id { font-size: 20rpx; color: #8a7420; margin-top: 4rpx; }
	.member-card { margin: 22rpx 24rpx 0; background: linear-gradient(135deg, #1f2937, #374151); border-radius: 24rpx; padding: 26rpx 28rpx; display: flex; align-items: center; justify-content: space-between; box-shadow: 0 10rpx 28rpx rgba(31,41,55,.18); }
	.member-title { color: #ffd54a; font-size: 28rpx; font-weight: 800; }
	.member-sub { color: #d1d5db; font-size: 20rpx; margin-top: 6rpx; }
	.member-btn { background: #ffc200; color: #1f2937; font-size: 21rpx; font-weight: 700; padding: 10rpx 18rpx; border-radius: 24rpx; }
	.acc-stats { margin: 22rpx 24rpx 0; background: #fff; border-radius: 24rpx; display: flex; padding: 24rpx 0; box-shadow: 0 8rpx 24rpx rgba(31,41,55,.06); }
	.stat { flex: 1; text-align: center; border-right: 1px solid #f2f3f5; }
	.stat:last-child { border-right: none; }
	.stat-num { display: block; font-size: 34rpx; font-weight: 800; color: #1f2937; }
	.stat-label { display: block; font-size: 21rpx; color: #9ca3af; margin-top: 4rpx; }
	.acc-card { margin: 22rpx 24rpx 0; background: #fff; border-radius: 24rpx; padding: 24rpx; box-shadow: 0 8rpx 24rpx rgba(31,41,55,.05); }
	.acc-card-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8rpx; }
	.acc-card-title { font-size: 28rpx; font-weight: 700; color: #1f2937; }
	.acc-card-more { font-size: 21rpx; color: #b88600; }
	.order-row { display: flex; padding-top: 14rpx; }
	.order-item { flex: 1; text-align: center; font-size: 19rpx; color: #4b5563; }
	.order-item text { display: block; white-space: nowrap; font-size: 19rpx; }
	.oi-img { width: 44rpx; height: 44rpx; margin-bottom: 6rpx; filter: saturate(.86) brightness(1.04) contrast(.96) drop-shadow(0 3rpx 3rpx rgba(30,20,0,.10)); }
	.gi-img { width: 52rpx; height: 52rpx; margin-bottom: 8rpx; filter: saturate(.86) brightness(1.04) contrast(.96) drop-shadow(0 3rpx 3rpx rgba(30,20,0,.10)); }
	.menu-img { width: 40rpx; height: 40rpx; margin-right: 14rpx; filter: saturate(.86) brightness(1.04) contrast(.96); }
	.oi { display: block; font-size: 38rpx; margin-bottom: 6rpx; }
	.grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 26rpx 10rpx; padding-top: 18rpx; }
	.grid-item { text-align: center; font-size: 20rpx; color: #4b5563; }
	.gi { display: block; font-size: 38rpx; margin-bottom: 6rpx; }
	.acc-menu { display: flex; align-items: center; padding: 22rpx 0; border-bottom: 1px solid #f4f5f7; }
	.acc-menu:last-child { border-bottom: none; }
	.menu-ico { width: 48rpx; font-size: 28rpx; }
	.menu-text { flex: 1; font-size: 25rpx; color: #374151; }
	.menu-text.danger { color: #ef4444; }
	.menu-arrow { color: #c4c8ce; font-size: 30rpx; }
	.acc-note { margin: 24rpx 32rpx 0; font-size: 19rpx; color: #9ca3af; line-height: 1.6; }
</style>
