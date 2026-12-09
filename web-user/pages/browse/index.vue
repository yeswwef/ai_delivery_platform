<template>
	<view class="browse-screen">
		<view class="nav">
			<text class="back" @click="back">‹</text>
			<text class="title">浏览记录</text>
			<text class="placeholder"></text>
		</view>
		<view v-if="!list.length" class="empty">还没有浏览记录，去首页看看门店吧</view>
		<view class="item" v-for="b in list" :key="b.id">
			<image class="cover" :src="b.shopImage || defaultImg" mode="aspectFill"></image>
			<view class="info">
				<text class="name">{{ b.shopName }}</text>
				<text class="time">{{ fmt(b.createTime) }}</text>
			</view>
		</view>
	</view>
</template>

<script>
	import { getBrowseHistory } from '../../pages/api/api'
	export default {
		data() { return { list: [], defaultImg: 'https://java-ai-cjy666.oss-cn-beijing.aliyuncs.com/283ebd1f-5340-4a28-8859-aba66c216031.png' } },
		onShow() { this.load() },
		methods: {
			back() { uni.navigateBack({ delta: 1 }) },
			fmt(t) {
				if (Array.isArray(t)) {
					const p = (n) => String(n).padStart(2, '0')
					return `${t[0]}-${p(t[1])}-${p(t[2])} ${p(t[3] || 0)}:${p(t[4] || 0)}`
				}
				return t ? String(t).replace('T', ' ').slice(0, 16) : ''
			},
			async load() {
				try {
					const r = await getBrowseHistory()
					this.list = r.data || []
				} catch (e) {}
			}
		}
	}
</script>

<style lang="scss">
	.browse-screen { min-height: 100vh; background: #f6f7f9; }
	.nav { height: 96rpx; display: flex; align-items: center; justify-content: space-between; padding: 0 30rpx; background: #fff; }
	.nav .back { font-size: 50rpx; width: 60rpx; }
	.nav .title { font-size: 34rpx; font-weight: 700; }
	.nav .placeholder { width: 60rpx; }
	.item { display: flex; align-items: center; background: #fff; margin: 18rpx 24rpx; border-radius: 18rpx; padding: 20rpx; }
	.cover { width: 120rpx; height: 120rpx; border-radius: 14rpx; background: #eee; }
	.info { margin-left: 20rpx; }
	.name { font-size: 30rpx; font-weight: 700; display: block; }
	.time { font-size: 22rpx; color: #9ca3af; margin-top: 10rpx; display: block; }
	.empty { text-align: center; color: #9ca3af; padding: 100rpx 0; font-size: 26rpx; }
</style>
