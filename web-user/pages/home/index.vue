<template>
	<view class="page">
		<view class="status" :style="{ height: statusBarHeight + 'px' }"></view>

		<view class="head">
			<view class="loc-row" @click="notReady('切换地址')">
				<text class="pin">📍</text>
				<text class="loc">福建农林大学(金山校区)</text>
				<text class="arrow">▾</text>
				<view class="head-icons">
					<text @click.stop="notReady('扫一扫')">▦</text>
					<text @click.stop="notReady('消息')">💬</text>
				</view>
			</view>
			<view class="search-row">
				<view class="search-box">
					<text class="search-ic">⌕</text>
					<input
						v-model="keyword"
						class="search-input"
						placeholder="搜索商家、菜品、服务"
						placeholder-class="ph"
						confirm-type="search"
						@confirm="onSearch"
					/>
				</view>
				<view class="ai-btn" @click="goAI">
					<image class="search-spark" src="/static/home/icons/tab-ai-white.png" mode="aspectFit" />
					<text>AI</text>
				</view>
			</view>
		</view>

		<view class="content">
			<view class="ai-hero" @click="goAI">
				<view class="hero-tag">
					<image class="hero-spark" src="/static/home/icons/tab-ai-white.png" mode="aspectFit" />
					<text>真香 AI 管家</text>
				</view>
				<view class="hero-title">说一句，帮你安排一顿饭</view>
				<view class="hero-sub">按人数、预算、口味配餐，还能帮你拼单</view>
				<view class="hero-foot">
					<view class="hero-chips">
						<text>3人 · 100元 · 不吃辣</text>
						<text>减脂晚餐</text>
						<text>附近优惠</text>
					</view>
					<view class="hero-go">开始对话 →</view>
				</view>
			</view>

			<view class="service-card">
				<view
					v-for="item in services"
					:key="item.key"
					class="service"
					@click="onService(item)"
				>
					<view class="bubble">
						<image class="ico-img" :src="item.icon" mode="aspectFit" />
						<text v-if="item.badge" class="badge">{{ item.badge }}</text>
					</view>
					<text class="service-label">{{ item.label }}</text>
				</view>
			</view>

			<view class="duo">
				<view class="duo-card" @click="goSoon('live', '平台直播')">
					<view class="duo-head">平台直播 <text class="red">9468 观看</text></view>
					<view class="duo-img duo-live">🥗</view>
					<view class="duo-title">轻食研究所 · 低卡轻食碗</view>
					<view class="duo-price">¥18 <text class="del">¥26</text></view>
				</view>
				<view class="duo-card" @click="goSoon('group', '特价团')">
					<view class="duo-head">特价团 <text class="red">天天低价</text></view>
					<view class="duo-img duo-tea">☕</view>
					<view class="duo-title">晨光咖啡 · 生椰拿铁</view>
					<view class="duo-price">¥15.9 <text class="del">¥18</text></view>
				</view>
			</view>

			<view class="sec-head">
				<text class="sec-title">今天怎么吃</text>
				<text class="sec-more" @click="goAI">AI 场景 →</text>
			</view>
			<view class="scenes">
				<view v-for="scene in scenes" :key="scene.name" class="scene" @click="goAI">
					<text class="scene-e">{{ scene.icon }}</text>
					<text class="scene-name">{{ scene.name }}</text>
					<text class="scene-sub">{{ scene.sub }}</text>
				</view>
			</view>

			<view class="sec-head">
				<text class="sec-title">附近好店</text>
				<text class="sec-more" @click="goDelivery">{{ stores.length ? stores.length + ' 家 · 全部 →' : '全部 →' }}</text>
			</view>
			<scroll-view v-if="storeTypes.length > 1" class="type-scroll" scroll-x>
				<view class="type-chips">
					<view
						v-for="t in storeTypes"
						:key="t"
						class="type-chip"
						:class="{ active: activeType === t }"
						@click="activeType = t"
					>
						{{ t }}
					</view>
				</view>
			</scroll-view>
			<view v-if="!hasToken" class="store-empty">登录后查看附近好店</view>
			<view v-else-if="storeLoading" class="store-empty">正在发现附近门店…</view>
			<view v-else-if="!filteredStores.length" class="store-empty">当前业态暂无营业门店</view>
			<view v-for="s in filteredStores" :key="s.id" class="store" @click="chooseStore(s)">
				<view class="store-thumb" :style="{ background: storeBg(s) }">{{ storeIcon(s) }}</view>
				<view class="store-info">
					<view class="store-name-row">
						<text class="store-name">{{ s.name }}</text>
						<text class="store-biz" :class="s.businessStatus === 1 ? 'open' : 'closed'">
							{{ s.businessStatus === 1 ? '营业中' : '休息中' }}
						</text>
					</view>
					<view class="store-meta">{{ s.storeType || '附近门店' }} · {{ s.merchantName || '独立商户' }}</view>
					<view class="store-desc">{{ s.description || s.address }}</view>
					<view class="store-tags">
						<text>起送 ¥{{ s.minDeliveryAmount || 0 }}</text>
						<text>配送 ¥{{ s.deliveryFee || 0 }}</text>
						<text>{{ s.openTime || '10:00' }}-{{ s.closeTime || '22:00' }}</text>
					</view>
				</view>
			</view>

			<view class="promo" @click="goCoupon">
				<text class="promo-ic">🎫</text>
				<text class="promo-text">周三会员日 满 30 减 8</text>
				<text class="promo-sub">新客再减 5</text>
				<text class="promo-go">领券 →</text>
			</view>

			<view class="review-card" @click="goReviews">
				<view class="review-top">
					<view class="avatar">林</view>
					<text class="review-name">林小满</text>
					<text class="review-stars">★★★★★</text>
					<text class="review-time">2 小时前</text>
				</view>
				<view class="review-text">牛蛙很嫩，微辣刚好；AI 推荐的三人套餐量很足，人均 45。</view>
			</view>

			<view class="sec-head">
				<text class="sec-title">猜你喜欢</text>
				<text class="sec-more" @click="goDelivery">更多 →</text>
			</view>
			<view class="guess-grid">
				<view v-for="(s, i) in guessStores" :key="s.id" class="guess-card" @click="chooseStore(s)">
					<view class="guess-img" :class="i % 2 === 0 ? 'guess-a' : 'guess-b'">{{ storeIcon(s) }}</view>
					<view class="guess-name">{{ s.name }}</view>
					<view class="guess-meta">{{ s.storeType || '门店' }} · {{ s.merchantName || '独立商户' }}</view>
					<view class="guess-price">¥{{ s.minDeliveryAmount || 0 }} 起送</view>
				</view>
			</view>

			<view class="bottom-space"></view>
		</view>

		<TabBar :active="0" />
	</view>
</template>

<script>
	import TabBar from '@/components/TabBar.vue'
	import { request } from '@/utils/request.js'

	export default {
		components: { TabBar },
		data() {
			return {
				statusBarHeight: 0,
				keyword: '',
				hasToken: false,
				storeLoading: false,
				stores: [],
				activeType: '全部',
				services: [
					{ key: 'delivery', icon: '/static/home/3d/takeaway-cup.png', label: '外卖' },
					{ key: 'group', icon: '/static/home/3d/gift.png', label: '团购', badge: '券' },
					{ key: 'review', icon: '/static/home/3d/star.png', label: '点评' },
					{ key: 'ai', icon: '/static/home/3d/chat-bubble.png', label: 'AI问答', badge: 'AI' },
					{ key: 'errand', icon: '/static/home/3d/rocket.png', label: '跑腿' },
					{ key: 'instore', icon: '/static/home/3d/map-pin.png', label: '到店' },
					{ key: 'vip', icon: '/static/home/3d/trophy.png', label: '会员' },
					{ key: 'coupon', icon: '/static/home/3d/card.png', label: '优惠券' },
					{ key: 'live', icon: '/static/home/3d/video-camera.png', label: '直播' },
					{ key: 'more', icon: '/static/home/3d/plus.png', label: '更多' }
				],
				scenes: [
					{ icon: '🍱', name: '一人食', sub: '20 元吃好' },
					{ icon: '👥', name: '三人拼单', sub: '各点各的' },
					{ icon: '🌙', name: '深夜食堂', sub: '30 分钟达' },
					{ icon: '🥗', name: '减脂餐', sub: '高蛋白' }
				]
			}
		},
		computed: {
			storeTypes() {
				const types = []
				this.stores.forEach((s) => {
					if (s.storeType && types.indexOf(s.storeType) < 0) types.push(s.storeType)
				})
				return ['全部'].concat(types)
			},
			filteredStores() {
				if (this.activeType === '全部') return this.stores
				return this.stores.filter((s) => s.storeType === this.activeType)
			},
			guessStores() {
				const multi = this.stores.filter((s) => s.merchantName && s.merchantName !== '真香餐饮管理有限公司')
				const picked = multi.length ? multi : this.stores
				return picked.slice(0, 4)
			}
		},
		onLoad() {
			const info = uni.getSystemInfoSync()
			this.statusBarHeight = info.statusBarHeight || 0
		},
		onShow() {
			this.hasToken = !!uni.getStorageSync('token')
			if (this.hasToken) this.loadStores()
			else {
				this.stores = []
				this.storeLoading = false
			}
		},
		methods: {
			async loadStores() {
				this.storeLoading = true
				try {
					const res = await request({ url: '/user/store/list', method: 'GET' })
					this.stores = (res && res.data) || []
					if (this.activeType !== '全部' && !this.storeTypes.includes(this.activeType)) {
						this.activeType = '全部'
					}
				} catch (e) {
					this.stores = []
				} finally {
					this.storeLoading = false
				}
			},
			storeIcon(s) {
				const t = (s.storeType || '') + (s.name || '')
				if (/咖啡/.test(t)) return '☕'
				if (/茶|奶茶/.test(t)) return '🧋'
				if (/水果|鲜果/.test(t)) return '🍉'
				if (/便利/.test(t)) return '🏪'
				if (/汉堡|快餐/.test(t)) return '🍔'
				if (/轻食|沙拉/.test(t)) return '🥗'
				return '🍲'
			},
			storeBg(s) {
				const t = (s.storeType || '') + (s.name || '')
				if (/咖啡/.test(t)) return 'linear-gradient(135deg, #e8d5c4, #bf8f6a)'
				if (/茶|奶茶/.test(t)) return 'linear-gradient(135deg, #ffe0c2, #ffad7a)'
				if (/水果|鲜果/.test(t)) return 'linear-gradient(135deg, #ffd7d7, #ff9b9b)'
				if (/便利/.test(t)) return 'linear-gradient(135deg, #d7e9ff, #8fbdf2)'
				if (/汉堡|快餐/.test(t)) return 'linear-gradient(135deg, #ffe0b5, #ff9d5c)'
				if (/轻食|沙拉/.test(t)) return 'linear-gradient(135deg, #dff3e4, #a9dfbd)'
				return 'linear-gradient(135deg, #ffd9a8, #ff9d5c)'
			},
			async chooseStore(s) {
				if (!uni.getStorageSync('token')) {
					uni.navigateTo({ url: '/pages/login/index' })
					return
				}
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
						// 旧购物车读取失败时不阻塞切换
					}
				}
				uni.setStorageSync('currentStoreId', s.id)
				uni.setStorageSync('currentStoreName', s.name)
				uni.setStorageSync('currentStoreData', s)
				uni.reLaunch({ url: `/pages/index/index?storeId=${s.id}` })
			},
			goReviews() {
				uni.navigateTo({ url: '/pages/review/feed' })
			},
			goDelivery() {
				uni.navigateTo({ url: '/pages/store/list' })
			},
			goAI() {
				uni.navigateTo({ url: '/pages/ai/index' })
			},
			goCoupon() {
				uni.navigateTo({ url: '/pages/coupon/index' })
			},
			goSoon(type, title) {
				if (type === 'group') {
					uni.navigateTo({ url: '/pages/group/index' })
					return
				}
				uni.navigateTo({
					url: `/pages/home/soon?type=${type}&title=${encodeURIComponent(title || '')}`
				})
			},
			onService(item) {
				if (item.key === 'delivery') {
					this.goDelivery()
					return
				}
				if (item.key === 'group') return uni.navigateTo({ url: '/pages/group/index' })
				if (item.key === 'review') return this.goReviews()
				if (item.key === 'ai') return uni.navigateTo({ url: '/pages/ai/index' })
				if (item.key === 'vip') return uni.navigateTo({ url: '/pages/membership/index' })
				if (item.key === 'coupon') return uni.navigateTo({ url: '/pages/coupon/index' })
				this.notReady(item.label)
			},
			onSearch() {
				if (!this.keyword) return
				uni.showToast({ title: '搜索功能 P1 暂未接入', icon: 'none' })
			},
			notReady(name) {
				uni.showToast({ title: `${name} · P1 先做入口`, icon: 'none' })
			}
		}
	}
</script>

<style lang="scss" scoped>
	.page {
		min-height: 100vh;
		background: #f5f6f8;
		color: #1f2430;
		padding-bottom: 140rpx;
	}
	.status {
		background: #ffd84d;
	}
	.head {
		background: linear-gradient(180deg, #ffd84d, #ffc200);
		padding: 12rpx 24rpx 22rpx;
		border-radius: 0 0 28rpx 28rpx;
	}
	.loc-row {
		display: flex;
		align-items: center;
		height: 56rpx;
		font-size: 28rpx;
		font-weight: 800;
	}
	.pin { font-size: 28rpx; margin-right: 4rpx; }
	.loc { max-width: 470rpx; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
	.arrow { font-size: 20rpx; margin-left: 6rpx; color: #6b5300; }
	.head-icons {
		margin-left: auto;
		display: flex;
		gap: 22rpx;
		font-size: 30rpx;
	}
	.search-row {
		display: flex;
		align-items: center;
		gap: 14rpx;
		margin-top: 14rpx;
	}
	.search-box {
		flex: 1;
		height: 78rpx;
		background: #fff;
		border-radius: 40rpx;
		display: flex;
		align-items: center;
		padding: 0 22rpx;
	}
	.search-ic { font-size: 30rpx; color: #8a909c; margin-right: 8rpx; }
	.search-input { flex: 1; font-size: 26rpx; height: 78rpx; }
	.ph { color: #9aa0aa; }
	.ai-btn {
		height: 78rpx;
		min-width: 112rpx;
		border-radius: 40rpx;
		background: #1f2430;
		color: #ffc200;
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 25rpx;
		font-weight: 800;
	}
	.search-spark { width: 24rpx; height: 24rpx; margin-right: 6rpx; }
	.content { padding: 18rpx 24rpx 0; }
	.ai-hero {
		border-radius: 30rpx;
		padding: 24rpx 26rpx;
		color: #fff;
		background: radial-gradient(360rpx 200rpx at 100% 0%, #8b7cff 0%, transparent 62%), linear-gradient(135deg, #3f3fb3, #5b4fe0 55%, #4338ca);
		box-shadow: 0 14rpx 32rpx rgba(67, 56, 202, .26);
		margin-bottom: 18rpx;
	}
	.hero-tag { font-size: 20rpx; color: #d5d0ff; letter-spacing: 2rpx; display: flex; align-items: center; }
	.hero-spark { width: 22rpx; height: 22rpx; margin-right: 6rpx; }
	.hero-title { font-size: 38rpx; font-weight: 900; margin: 8rpx 0 6rpx; }
	.hero-sub { font-size: 22rpx; color: #e0ddff; }
	.hero-foot {
		display: flex;
		align-items: flex-end;
		margin-top: 18rpx;
	}
	.hero-chips { display: flex; flex-wrap: wrap; gap: 8rpx; flex: 1; }
	.hero-chips text {
		font-size: 19rpx;
		color: #e6e2ff;
		border: 1rpx solid rgba(255, 255, 255, .3);
		border-radius: 20rpx;
		padding: 5rpx 12rpx;
	}
	.hero-go {
		flex: none;
		background: #ffc200;
		color: #1f2430;
		font-size: 21rpx;
		font-weight: 800;
		border-radius: 26rpx;
		padding: 10rpx 18rpx;
		margin-left: 10rpx;
	}
	.service-card {
		background: #fff;
		border-radius: 26rpx;
		padding: 18rpx 8rpx 12rpx;
		display: flex;
		flex-wrap: wrap;
		margin-bottom: 18rpx;
	}
	.service {
		width: 20%;
		display: flex;
		flex-direction: column;
		align-items: center;
		position: relative;
		padding-bottom: 10rpx;
	}
	.bubble {
		width: 96rpx;
		height: 96rpx;
		border-radius: 24rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		position: relative;
	}
	.ico-img { width: 92rpx; height: 92rpx; filter: saturate(.86) brightness(1.04) contrast(.96) drop-shadow(0 4rpx 4rpx rgba(30,20,0,.12)); }
	.badge {
		position: absolute;
		top: -4rpx;
		right: -6rpx;
		background: #ff7a00;
		color: #fff;
		font-size: 16rpx;
		line-height: 1;
		padding: 4rpx 6rpx;
		border-radius: 8rpx;
	}
	.service-label { font-size: 21rpx; margin-top: 2rpx; color: #3c414d; }
	.duo { display: flex; gap: 14rpx; margin-bottom: 18rpx; }
	.duo-card {
		flex: 1;
		background: #fff;
		border-radius: 24rpx;
		padding: 16rpx;
	}
	.duo-head { font-size: 21rpx; font-weight: 800; display: flex; align-items: center; }
	.duo-head .red { color: #ff4d4f; font-size: 17rpx; font-weight: 500; margin-left: auto; }
	.duo-img {
		height: 108rpx;
		border-radius: 18rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 50rpx;
		margin: 10rpx 0;
	}
	.duo-live { background: linear-gradient(135deg, #ffe0b5, #ffb26b); }
	.duo-tea { background: linear-gradient(135deg, #ffd6de, #ff9db1); }
	.duo-title { font-size: 22rpx; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
	.duo-price { color: #ff4d4f; font-size: 28rpx; font-weight: 900; margin-top: 4rpx; }
	.del { color: #b2b6bf; font-size: 18rpx; font-weight: 400; margin-left: 4rpx; text-decoration: line-through; }
	.sec-head { display: flex; align-items: center; margin: 8rpx 0 14rpx; }
	.sec-title { font-size: 32rpx; font-weight: 900; }
	.sec-more { margin-left: auto; font-size: 21rpx; color: #9aa0aa; }
	.scenes { display: flex; gap: 12rpx; margin-bottom: 20rpx; }
	.scene {
		flex: 1;
		background: #fff;
		border-radius: 20rpx;
		padding: 14rpx 10rpx;
		display: flex;
		flex-direction: column;
	}
	.scene-e { font-size: 34rpx; }
	.scene-name { font-size: 23rpx; font-weight: 800; margin-top: 6rpx; }
	.scene-sub { font-size: 18rpx; color: #9aa0aa; margin-top: 4rpx; }
	.type-scroll { white-space: nowrap; margin-bottom: 14rpx; }
	.type-scroll ::-webkit-scrollbar { display: none; }
	.type-chips { display: flex; gap: 12rpx; }
	.type-chip {
		display: inline-block;
		padding: 10rpx 24rpx;
		border-radius: 999rpx;
		background: #fff;
		color: #6b7280;
		font-size: 22rpx;
		font-weight: 700;
		flex: none;
	}
	.type-chip.active { background: #ffc200; color: #1f2430; }
	.store-empty {
		background: #fff;
		border-radius: 24rpx;
		padding: 56rpx 0;
		text-align: center;
		color: #9aa0aa;
		font-size: 22rpx;
		margin-bottom: 14rpx;
	}
	.store {
		background: #fff;
		border-radius: 24rpx;
		padding: 18rpx;
		display: flex;
		gap: 16rpx;
		margin-bottom: 14rpx;
	}
	.store-thumb {
		width: 126rpx;
		height: 126rpx;
		border-radius: 20rpx;
		background: linear-gradient(135deg, #ffd9a8, #ff9d5c);
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 54rpx;
		flex: none;
	}
	.store-info { flex: 1; min-width: 0; }
	.store-name-row { display: flex; align-items: center; gap: 12rpx; }
	.store-name { font-size: 27rpx; font-weight: 900; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.store-biz {
		font-size: 17rpx;
		padding: 3rpx 10rpx;
		border-radius: 999rpx;
		flex: none;
		font-weight: 700;
	}
	.store-biz.open { color: #0e9f6e; background: #e6f8f0; }
	.store-biz.closed { color: #9aa0aa; background: #f1f2f5; }
	.score { color: #ff7a00; font-size: 24rpx; margin-left: 6rpx; }
	.store-meta { font-size: 20rpx; color: #7b8190; margin-top: 7rpx; }
	.store-desc {
		font-size: 20rpx;
		color: #6b7280;
		margin-top: 6rpx;
		overflow: hidden;
		white-space: nowrap;
		text-overflow: ellipsis;
	}
	.store-review { color: #c47b00; margin-left: 12rpx; }
	.store-tags { display: flex; flex-wrap: wrap; gap: 8rpx; margin-top: 9rpx; }
	.store-tags text {
		font-size: 17rpx;
		color: #8a5a00;
		background: #fff5d9;
		border-radius: 6rpx;
		padding: 3rpx 7rpx;
	}
	.store-tags .purple { color: #5b4fe0; background: #f0edff; }
	.promo {
		background: #fff7e0;
		border-radius: 18rpx;
		padding: 14rpx 18rpx;
		display: flex;
		align-items: center;
		font-size: 21rpx;
		margin-bottom: 14rpx;
	}
	.promo-ic { margin-right: 8rpx; }
	.promo-text { font-weight: 800; }
	.promo-sub { color: #9b7a2f; font-size: 18rpx; margin-left: 8rpx; }
	.promo-go { margin-left: auto; color: #ff7a00; font-size: 20rpx; }
	.review-card {
		background: #fff;
		border-radius: 22rpx;
		padding: 16rpx 18rpx;
		margin-bottom: 18rpx;
	}
	.review-top { display: flex; align-items: center; font-size: 21rpx; }
	.avatar {
		width: 40rpx;
		height: 40rpx;
		border-radius: 50%;
		background: #ffe0b2;
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 19rpx;
		font-weight: 800;
		margin-right: 8rpx;
	}
	.review-name { font-weight: 800; }
	.review-stars { color: #ffb300; font-size: 17rpx; margin-left: 8rpx; }
	.review-time { margin-left: auto; color: #b2b6bf; font-size: 17rpx; }
	.review-text { font-size: 21rpx; color: #5b6170; line-height: 1.6; margin-top: 8rpx; }
	.guess-grid { display: flex; flex-wrap: wrap; gap: 14rpx; }
	.guess-card { width: calc(50% - 7rpx); background: #fff; border-radius: 22rpx; padding: 12rpx; box-sizing: border-box; }
	.guess-img {
		height: 120rpx;
		border-radius: 16rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 50rpx;
		margin-bottom: 8rpx;
	}
	.guess-a { background: linear-gradient(135deg, #ffe3c2, #ffc078); }
	.guess-b { background: linear-gradient(135deg, #dff3e4, #a9dfbd); }
	.guess-name { font-size: 22rpx; font-weight: 800; }
	.guess-meta { font-size: 17rpx; color: #9aa0aa; margin-top: 4rpx; }
	.guess-price { color: #ff4d4f; font-size: 24rpx; font-weight: 900; margin-top: 4rpx; }
	.bottom-space { height: 40rpx; }
</style>
