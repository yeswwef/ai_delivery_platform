<template>
	<view class="page">
		<view class="nav" :style="{ paddingTop: statusBarHeight + 'px' }">
			<view class="nav-inner">
				<view class="back" @click="goBack">‹</view>
				<text class="nav-title">选择门店</text>
				<view class="nav-right"></view>
			</view>
		</view>

		<view class="tip">
			<text>平台已接入多家商户，请选择要下单的门店</text>
		</view>

		<view v-if="loading" class="empty">门店加载中…</view>
		<view v-else-if="!stores.length" class="empty">暂无营业门店</view>

		<view v-else class="store-list">
			<view v-for="s in stores" :key="s.id" class="store-card" @click="choose(s)">
				<view class="store-top">
					<view class="store-name-row">
						<text class="store-name">{{ s.name }}</text>
						<text class="biz-tag" :class="s.businessStatus === 1 ? 'open' : 'closed'">
							{{ s.businessStatus === 1 ? '营业中' : '休息中' }}
						</text>
					</view>
				</view>
				<view class="biz-line">{{ s.storeType || '附近门店' }} · {{ s.merchantName || '独立商户' }}</view>
				<text class="addr">{{ s.description || s.address }}</text>
				<view class="store-meta">
					<text>起送 ¥{{ s.minDeliveryAmount || 0 }}</text>
					<text>配送 ¥{{ s.deliveryFee || 0 }}</text>
				</view>
				<view class="store-foot">
					<text class="hours">{{ s.openTime || '10:00' }} - {{ s.closeTime || '22:00' }}</text>
					<view class="enter">进店选购 ›</view>
				</view>
			</view>
		</view>

		<view class="footer-tip">同一门店的菜单、购物车、订单会保持一致</view>
	</view>
</template>

<script>
	import { request } from '@/utils/request.js'

	export default {
		data() {
			return {
				statusBarHeight: 0,
				loading: true,
				stores: []
			}
		},
		onLoad() {
			if (!uni.getStorageSync('token')) {
				uni.reLaunch({ url: '/pages/login/index' })
				return
			}
			const info = uni.getSystemInfoSync()
			this.statusBarHeight = info.statusBarHeight || 0
			this.loadStores()
		},
		methods: {
			goBack() {
				uni.navigateBack({ delta: 1 })
			},
			async loadStores() {
				this.loading = true
				try {
					const res = await request({
						url: '/user/store/list',
						method: 'GET'
					})
					this.stores = (res && res.data) || []
				} catch (e) {
					uni.showToast({ title: '门店加载失败', icon: 'none' })
				} finally {
					this.loading = false
				}
			},
			async choose(s) {
				const oldStoreId = uni.getStorageSync('currentStoreId')
				if (oldStoreId && Number(oldStoreId) !== Number(s.id)) {
					try {
						const res = await request({
							url: '/user/shoppingCart/list',
							method: 'GET',
							params: { storeId: oldStoreId }
						})
						const items = (res && res.data) || []
						if (items.length) {
							const confirm = await new Promise((resolve) => {
								uni.showModal({
									title: '切换门店',
									content: `购物车里还有 ${items.length} 件商品，属于当前门店。切换后只显示新门店购物车，原门店购物车仍会保留。`,
									confirmText: '继续切换',
									cancelText: '留在本店',
									success: (r) => resolve(r.confirm),
									fail: () => resolve(false)
								})
							})
							if (!confirm) return
						}
					} catch (e) {
						// 读取旧购物车失败时不阻塞切换
					}
				}
				uni.setStorageSync('currentStoreId', s.id)
				uni.setStorageSync('currentStoreName', s.name)
				uni.setStorageSync('currentStoreData', s)
				uni.reLaunch({
					url: `/pages/index/index?storeId=${s.id}`
				})
			}
		}
	}
</script>

<style lang="scss">
	.page {
		min-height: 100vh;
		background: #f4f5f7;
		padding-bottom: 40rpx;
	}
	.nav {
		background: #f5a623;
		color: #1f2937;
	}
	.nav-inner {
		height: 88rpx;
		display: flex;
		align-items: center;
		justify-content: space-between;
		padding: 0 24rpx;
	}
	.back {
		width: 60rpx;
		font-size: 52rpx;
		line-height: 1;
	}
	.nav-title {
		font-size: 34rpx;
		font-weight: 800;
	}
	.nav-right {
		width: 60rpx;
	}
	.loc-card {
		margin: 24rpx;
		padding: 26rpx;
		background: #fff;
		border-radius: 24rpx;
		display: flex;
		align-items: center;
		justify-content: space-between;
		box-shadow: 0 8rpx 24rpx rgba(15, 23, 42, 0.05);
	}
	.loc-main {
		display: flex;
		flex-direction: column;
		gap: 8rpx;
	}
	.loc-label {
		font-size: 22rpx;
		color: #9ca3af;
	}
	.loc-value {
		font-size: 26rpx;
		color: #111827;
		font-weight: 600;
	}
	.loc-btn {
		font-size: 24rpx;
		color: #b45309;
		background: #ffedcc;
		padding: 12rpx 24rpx;
		border-radius: 999rpx;
		white-space: nowrap;
		flex-shrink: 0;
	}
	.tip {
		margin: 0 28rpx 16rpx;
		font-size: 22rpx;
		color: #9ca3af;
	}
	.empty {
		margin: 120rpx 0;
		text-align: center;
		color: #9ca3af;
		font-size: 26rpx;
	}
	.store-list {
		padding: 0 24rpx;
		display: flex;
		flex-direction: column;
		gap: 20rpx;
	}
	.store-card {
		background: #fff;
		border-radius: 24rpx;
		padding: 26rpx;
		box-shadow: 0 8rpx 24rpx rgba(15, 23, 42, 0.05);
	}
	.store-top {
		display: flex;
		align-items: flex-start;
		justify-content: space-between;
	}
	.store-name-row {
		display: flex;
		align-items: center;
		gap: 12rpx;
	}
	.store-name {
		font-size: 32rpx;
		font-weight: 800;
		color: #111827;
	}
	.biz-tag {
		font-size: 20rpx;
		padding: 4rpx 10rpx;
		border-radius: 8rpx;
	}
	.biz-tag.open {
		background: #e8f8ee;
		color: #16a34a;
	}
	.biz-tag.closed {
		background: #f3f4f6;
		color: #9ca3af;
	}
	.distance {
		font-size: 24rpx;
		color: #f5a623;
		font-weight: 700;
	}
	.biz-line { font-size: 21rpx; color: #8a5a00; margin-top: 8rpx; font-weight: 700; }
	.addr {
		display: block;
		margin-top: 12rpx;
		font-size: 24rpx;
		color: #6b7280;
	}
	.store-meta {
		display: flex;
		flex-wrap: wrap;
		gap: 16rpx;
		margin-top: 16rpx;
		font-size: 22rpx;
		color: #6b7280;
	}
	.ok {
		color: #16a34a;
	}
	.warn {
		color: #dc2626;
	}
	.store-foot {
		margin-top: 20rpx;
		padding-top: 18rpx;
		border-top: 1rpx solid #f3f4f6;
		display: flex;
		align-items: center;
		justify-content: space-between;
	}
	.hours {
		font-size: 22rpx;
		color: #9ca3af;
	}
	.enter {
		font-size: 26rpx;
		color: #b45309;
		font-weight: 600;
	}
	.footer-tip {
		margin-top: 30rpx;
		text-align: center;
		font-size: 20rpx;
		color: #c0c4cc;
	}
</style>
