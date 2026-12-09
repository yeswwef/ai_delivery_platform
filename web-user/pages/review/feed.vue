<template>
	<view class="page">
		<view class="nav">
			<text class="nav-title">点评</text>
			<text class="write" @tap="goWrite">写评价</text>
		</view>

		<view class="shop">
			<view class="shop-name">真香小馆 · 金山店</view>
			<view class="shop-row">
				<text class="score">{{ Number(stats.avgStar || 4.8).toFixed(1) }}</text>
				<text class="unit">分</text>
				<text class="line"></text>
				<text class="count">{{ stats.total || 0 }} 条评价</text>
				<text class="good" v-if="stats.goodRate">好评率 {{ stats.goodRate }}%</text>
			</view>
			<view class="shop-tip">真实评价 · 商家可回复 · 匿名保护</view>
		</view>

		<view class="tabs">
			<text v-for="t in tabs" :key="t.key" class="tab" :class="{ on: filter === t.key }" @tap="filter = t.key">{{ t.label }}</text>
		</view>

		<view class="empty" v-if="!filtered.length && !loading">还没有评价，点右上角「写评价」说说体验</view>
		<view class="review" v-for="r in filtered" :key="r.id">
			<view class="head">
				<image class="avatar" v-if="r.displayAvatar" :src="imgUrl(r.displayAvatar)" mode="aspectFill"></image>
				<view class="avatar txt" v-else>{{ (r.displayName || '匿').slice(0,1) }}</view>
				<view class="who">
					<view class="name">{{ r.displayName || '匿名用户' }}</view>
					<view class="time">{{ formatTime(r.createdAt) }}</view>
				</view>
				<text class="star">{{ '★'.repeat(r.star || 0) }}</text>
			</view>
			<view class="content">{{ r.content || '未填写文字评价' }}</view>
			<view class="imgs" v-if="r.images && r.images.length">
				<image v-for="img in r.images" :key="img" :src="imgUrl(img)" mode="aspectFill" @tap="preview(img, r.images)"></image>
			</view>
			<view class="tags" v-if="r.tags && r.tags.length">
				<text v-for="t in r.tags" :key="t">{{ t }}</text>
			</view>
			<view class="reply" v-if="r.replyContent">
				<text class="rlabel">商家回复：</text>{{ r.replyContent }}
			</view>
		</view>

		<TabBar :active="3" />
	</view>
</template>

<script>
	import TabBar from '../../components/TabBar.vue'
	import { baseUrl, fileBaseUrl } from '../../utils/env'
	export default {
		components: { TabBar },
		data() {
			return {
				tabs: [
					{ key: 'all', label: '全部' },
					{ key: 'image', label: '有图' },
					{ key: 'good', label: '好评' },
					{ key: 'bad', label: '差评' }
				],
				filter: 'all',
				list: [],
				stats: {},
				loading: false
			}
		},
		computed: {
			filtered() {
				if (this.filter === 'image') return this.list.filter(r => r.images && r.images.length)
				if (this.filter === 'good') return this.list.filter(r => (r.star || 0) >= 4)
				if (this.filter === 'bad') return this.list.filter(r => (r.star || 0) <= 2)
				return this.list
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
					url: baseUrl + '/user/review/store?storeId=1&page=1&size=50',
					header: { authentication: token },
					success: res => {
						if (res.data.code === 1) this.list = res.data.data.records || []
					},
					complete: () => { this.loading = false }
				})
				uni.request({
					url: baseUrl + '/user/review/store/stats?storeId=1',
					header: { authentication: token },
					success: res => {
						if (res.data.code === 1) this.stats = res.data.data || {}
					}
				})
			},
			goWrite() {
				uni.navigateTo({ url: '/pages/review/selectOrder' })
			},
			imgUrl(u) {
				if (!u) return ''
				return /^https?:\/\//.test(u) ? u : (fileBaseUrl + u)
			},
			preview(url, urls) {
				uni.previewImage({ current: this.imgUrl(url), urls: urls.map(u => this.imgUrl(u)) })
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
	.page { min-height: 100vh; background: #f6f6f6; padding-bottom: 140rpx; }
	.nav { height: 88rpx; display: flex; align-items: center; padding: 0 26rpx; background: #fff; }
	.nav-title { flex: 1; font-size: 34rpx; font-weight: 700; color: #1f2430; }
	.write { font-size: 25rpx; color: #c47b00; }
	.shop { margin: 20rpx; border-radius: 22rpx; padding: 30rpx; color: #fff;
		background: linear-gradient(135deg, #ffb01f, #ff8a00); box-shadow: 0 12rpx 28rpx rgba(255, 150, 20, .22); }
	.shop-name { font-size: 34rpx; font-weight: 700; }
	.shop-row { display: flex; align-items: baseline; margin-top: 16rpx; gap: 8rpx; }
	.score { font-size: 46rpx; font-weight: 800; }
	.unit { font-size: 22rpx; opacity: .85; }
	.line { width: 2rpx; height: 24rpx; background: rgba(255,255,255,.5); margin: 0 14rpx; }
	.count { font-size: 23rpx; opacity: .9; }
	.good { margin-left: auto; font-size: 22rpx; background: rgba(255,255,255,.18); padding: 6rpx 12rpx; border-radius: 20rpx; }
	.shop-tip { margin-top: 18rpx; font-size: 22rpx; opacity: .82; }
	.tabs { display: flex; gap: 12rpx; padding: 0 20rpx 8rpx; }
	.tab { flex: 1; text-align: center; padding: 16rpx 0; border-radius: 14rpx; background: #fff; color: #666; font-size: 24rpx; }
	.tab.on { background: #fff2d8; color: #c47b00; font-weight: 700; }
	.empty { text-align: center; color: #999; font-size: 25rpx; padding: 90rpx 30rpx; }
	.review { margin: 18rpx 20rpx; background: #fff; border-radius: 20rpx; padding: 24rpx; }
	.head { display: flex; align-items: center; gap: 14rpx; }
	.avatar { width: 62rpx; height: 62rpx; border-radius: 50%; background: #ffc200; }
	.avatar.txt { display: flex; align-items: center; justify-content: center; font-weight: 800; color: #222; }
	.who { flex: 1; }
	.name { font-size: 26rpx; font-weight: 600; color: #222; }
	.time { font-size: 21rpx; color: #999; margin-top: 4rpx; }
	.star { color: #f5a623; font-size: 24rpx; letter-spacing: 1rpx; }
	.content { margin-top: 16rpx; font-size: 27rpx; line-height: 1.65; color: #333; }
	.imgs { display: flex; gap: 10rpx; margin-top: 14rpx; }
	.imgs image { width: 170rpx; height: 170rpx; border-radius: 10rpx; }
	.tags { margin-top: 12rpx; }
	.tags text { display: inline-block; background: #f5f5f5; color: #777; font-size: 21rpx; padding: 5rpx 12rpx; border-radius: 16rpx; margin-right: 8rpx; }
	.reply { margin-top: 14rpx; background: #fafafa; border-radius: 12rpx; padding: 16rpx; font-size: 24rpx; color: #555; line-height: 1.6; }
	.rlabel { color: #c47b00; }
</style>
