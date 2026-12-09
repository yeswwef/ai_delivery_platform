<template>
	<view class="page">
		<view class="status" :style="{ height: statusBarHeight + 'px' }"></view>
		<view class="nav">
			<text class="back" @click="goBack">‹</text>
			<text class="title">{{ title }}</text>
			<text class="placeholder"></text>
		</view>

		<view class="hero" :class="type">
			<view class="hero-icon">{{ meta.icon }}</view>
			<view class="hero-title">{{ meta.headline }}</view>
			<view class="hero-desc">{{ meta.desc }}</view>
		</view>

		<view class="card">
			<view class="card-title">当前阶段</view>
			<view class="step" v-for="(item, i) in meta.steps" :key="i">
				<view class="dot" :class="{ done: item.done }">{{ item.done ? '✓' : i + 1 }}</view>
				<view class="step-text">
					<view class="step-name">{{ item.name }}</view>
					<view class="step-sub">{{ item.sub }}</view>
				</view>
				<text class="step-state">{{ item.done ? '已完成' : '待开发' }}</text>
			</view>
		</view>

		<view class="actions">
			<view class="btn primary" @click="goHome">回首页</view>
			<view class="btn ghost" @click="goDelivery">去点外卖</view>
		</view>

		<TabBar :active="active" />
	</view>
</template>

<script>
	import TabBar from '@/components/TabBar.vue'

	const META = {
		group: {
			active: 1,
			title: '团购',
			icon: '🎫',
			headline: '团购 · P2 建设中',
			desc: '复用现有套餐表，把外卖套餐合并为团购套餐，不再维护两份商品。',
			steps: [
				{ name: 'setmeal 扩展', sub: 'channel / valid_days / use_rules / stock', done: false },
				{ name: '团购列表与详情', sub: '外卖套餐 / 到店套餐 / 代金券', done: false },
				{ name: '下单与券码', sub: '复用 orders，支付后发券、核销', done: false }
			]
		},
		ai: {
			active: 2,
			title: 'AI 管家',
			icon: '✦',
			headline: 'AI 管家 · P3 建设中',
			desc: '问答、推荐、配餐，最后一步只“加入购物车”，下单必须用户确认。',
			steps: [
				{ name: '对话与推荐', sub: '人数 / 预算 / 口味', done: false },
				{ name: '配餐计划', sub: '结构化菜品与价格', done: false },
				{ name: '加入购物车', sub: '写入现有购物车，跳确认页', done: false }
			]
		},
		review: {
			active: 3,
			title: '点评',
			icon: '★',
			headline: '点评 · P4 建设中',
			desc: '评分、晒图、商家回复；评价内容反哺 AI 推荐依据。',
			steps: [
				{ name: '评价列表', sub: '评分分项 / 标签 / 晒图', done: false },
				{ name: '写评价', sub: '关联订单、图片上传', done: false },
				{ name: '商家回复', sub: '商家端回复与申诉', done: false }
			]
		},
		my: {
			active: 4,
			title: '我的',
			icon: '☺',
			headline: '我的 · P1 占位',
			desc: '先放账户入口；订单、地址、优惠券沿用现有个人中心。',
			steps: [
				{ name: '首页与 5 Tab', sub: 'P1 已完成', done: true },
				{ name: '个人中心接入', sub: '复用 pages/my/my', done: false },
				{ name: '会员与设置', sub: '后续迭代', done: false }
			]
		}
	}

	export default {
		components: { TabBar },
		data() {
			return {
				statusBarHeight: 0,
				type: 'group',
				title: '团购',
				active: 1,
				meta: META.group
			}
		},
		onLoad(options) {
			const info = uni.getSystemInfoSync()
			this.statusBarHeight = info.statusBarHeight || 0
			const type = options && META[options.type] ? options.type : 'group'
			this.type = type
			this.meta = META[type]
			this.active = META[type].active
			this.title = (options && options.title) ? decodeURIComponent(options.title) : META[type].title
		},
		methods: {
			goBack() {
				const pages = getCurrentPages()
				if (pages.length > 1) {
					uni.navigateBack()
				} else {
					uni.reLaunch({ url: '/pages/home/index' })
				}
			},
			goHome() {
				uni.reLaunch({ url: '/pages/home/index' })
			},
			goDelivery() {
				uni.navigateTo({ url: '/pages/index/index' })
			}
		}
	}
</script>

<style lang="scss" scoped>
	.page {
		min-height: 100vh;
		background: #f5f6f8;
		color: #1f2430;
		padding-bottom: 150rpx;
	}
	.status { background: #fff; }
	.nav {
		height: 96rpx;
		display: flex;
		align-items: center;
		padding: 0 24rpx;
		background: #fff;
	}
	.back { font-size: 52rpx; line-height: 1; width: 60rpx; color: #1f2430; }
	.title { flex: 1; text-align: center; font-size: 30rpx; font-weight: 800; }
	.placeholder { width: 60rpx; }
	.hero {
		margin: 22rpx 24rpx;
		border-radius: 28rpx;
		padding: 28rpx;
		color: #fff;
		background: linear-gradient(135deg, #5b4fe0, #7c6cff);
		box-shadow: 0 14rpx 30rpx rgba(91, 79, 224, .24);
	}
	.hero.group { background: linear-gradient(135deg, #ff9d2e, #ffc200); color: #3a2a00; }
	.hero.review { background: linear-gradient(135deg, #ff9a3c, #ffc200); color: #3a2a00; }
	.hero.my { background: linear-gradient(135deg, #1f2430, #3a4150); }
	.hero-icon { font-size: 52rpx; line-height: 1; }
	.hero-title { font-size: 34rpx; font-weight: 900; margin: 14rpx 0 8rpx; }
	.hero-desc { font-size: 22rpx; line-height: 1.7; opacity: .9; }
	.card {
		background: #fff;
		margin: 0 24rpx 22rpx;
		border-radius: 24rpx;
		padding: 22rpx;
	}
	.card-title { font-size: 26rpx; font-weight: 900; margin-bottom: 14rpx; }
	.step { display: flex; align-items: flex-start; padding: 12rpx 0; border-bottom: 1rpx solid #f1f2f5; }
	.step:last-child { border-bottom: 0; }
	.dot {
		width: 40rpx;
		height: 40rpx;
		border-radius: 50%;
		background: #eef0f4;
		color: #8a909c;
		font-size: 20rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		flex: none;
		margin-right: 14rpx;
	}
	.dot.done { background: #e8f8ee; color: #16a34a; }
	.step-text { flex: 1; }
	.step-name { font-size: 24rpx; font-weight: 800; }
	.step-sub { font-size: 19rpx; color: #8a909c; margin-top: 4rpx; line-height: 1.5; }
	.step-state { font-size: 18rpx; color: #9aa0aa; margin-left: 10rpx; }
	.actions { display: flex; gap: 16rpx; margin: 0 24rpx; }
	.btn { flex: 1; text-align: center; border-radius: 18rpx; padding: 20rpx 0; font-size: 24rpx; font-weight: 800; }
	.primary { background: #ffc200; color: #1f2430; }
	.ghost { background: #fff; color: #3c414d; border: 1rpx solid #e6e8ec; }
</style>
